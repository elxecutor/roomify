package com.elxecutor.roomify.pilot

/** What [DirectRadio] should do after a characteristic write callback. */
internal enum class WriteDecision { IGNORE, SEND_NEXT, COMPLETE, FAIL }

/**
 * Transport-independent state for one direct transfer: retry count, the active
 * connection, framing and completion. The radio supplies connection objects and
 * performs the actual GATT calls; this class decides what they mean.
 */
internal class TransferSession<T>(val maxAttempts: Int = MAX_ATTEMPTS) {
    private var frames: TransferFrames? = null
    private var generation = 0L
    private var scanGeneration = 0L

    var payload: ByteArray? = null
        private set
    var active = false
        private set
    var attempts = 0
        private set
    var connection: T? = null
        private set

    val offset: Int get() = frames?.offset ?: -1
    val sentFinal: Boolean get() = frames?.sentFinal ?: false
    val mtu: Int get() = frames?.mtu ?: TransferFrames.MIN_MTU

    fun begin(payload: ByteArray): Boolean {
        if (payload.size > TransferFrames.MAX_RECORD_BYTES) return false
        this.payload = payload
        frames = TransferFrames(payload)
        active = true
        generation++
        return true
    }

    fun token(): Long = generation
    fun isCurrentToken(token: Long): Boolean = active && token == generation

    fun beginScan(): Long {
        scanGeneration++
        return scanGeneration
    }

    fun claimScan(token: Long): Boolean {
        if (!active || token != scanGeneration) return false
        scanGeneration++
        return true
    }

    fun cancelScan() { scanGeneration++ }

    fun beginAttempt(): Int {
        attempts++
        frames?.reset()
        return attempts
    }

    fun attach(connection: T?) {
        this.connection = connection
    }

    fun detach(): T? {
        val current = connection
        connection = null
        return current
    }

    fun isCurrent(connection: T?): Boolean =
        active && connection != null && connection === this.connection

    /** Delay before reconnecting, or null when the three-attempt limit is reached. */
    fun planRetry(): Long? =
        if (active && attempts < maxAttempts) attempts * RETRY_STEP_MS else null

    fun setMtu(mtu: Int): Boolean = frames?.setMtu(mtu) ?: false
    fun nextFrame(): ByteArray? = frames?.nextFrame()

    fun writeDecision(status: Boolean): WriteDecision = when {
        !active -> WriteDecision.IGNORE
        !status -> WriteDecision.FAIL
        sentFinal -> WriteDecision.COMPLETE
        else -> WriteDecision.SEND_NEXT
    }

    fun end(): Boolean {
        if (!active) return false
        active = false
        generation++
        cancelScan()
        return true
    }

    fun reset() {
        payload = null
        frames = null
        attempts = 0
        connection = null
    }

    companion object {
        const val MAX_ATTEMPTS = 3
        const val RETRY_STEP_MS = 750L
    }
}

/** Serial event-loop boundaries; callbacks and timers must run on the same thread. */
internal interface TransferTransport<P, C> {
    fun schedule(delay: Long, action: () -> Unit): () -> Unit
    fun scan(found: (P) -> Unit, failed: (String) -> Unit): () -> Unit
    fun connect(peer: P, attempt: Int, maxAttempts: Int): C?
    fun close(connection: C)
    fun write(connection: C, frame: ByteArray): Boolean
    fun status(message: String)
}

/** Owns one submission's scan, timers, connections and write acknowledgements. */
internal class TransferCoordinator<P, C>(private val io: TransferTransport<P, C>) {
    val session = TransferSession<C>()
    private var scanCancel: (() -> Unit)? = null
    private var overallCancel: (() -> Unit)? = null
    private var attemptCancel: (() -> Unit)? = null
    private var retryCancel: (() -> Unit)? = null
    private var retryGeneration = 0L
    private var attemptGeneration = 0L
    private var connected = false

    fun start(payload: ByteArray) {
        stop()
        if (!session.begin(payload)) { io.status("Check-in is too large."); return }
        val generation = session.token()
        overallCancel = io.schedule(50_000) {
            if (session.isCurrentToken(generation)) fail("No confirmation from the lecturer. Move closer and try again.")
        }
        scan()
    }

    private fun scan() {
        if (!session.active) return
        val generation = session.beginScan()
        io.status("Looking for a nearby lecturer…")
        scanCancel = io.scan({ peer ->
            if (session.claimScan(generation)) {
                scanCancel?.invoke()
                scanCancel = null
                connect(peer)
            }
        }, { reason ->
            if (session.claimScan(generation)) {
                scanCancel?.invoke()
                scanCancel = null
                fail(reason)
            }
        })
    }

    private fun connect(peer: P) {
        val attempt = session.beginAttempt()
        connected = false
        val connection = io.connect(peer, attempt, session.maxAttempts)
        session.attach(connection)
        if (connection == null) { retry("Could not start the connection"); return }
        val generation = ++attemptGeneration
        attemptCancel = io.schedule(12_000) {
            if (generation == attemptGeneration && session.isCurrent(connection)) retry("Connection timed out")
        }
    }

    /** Replace the connection deadline with a separate bounded transfer deadline. */
    fun onConnected(connection: C) {
        if (!session.isCurrent(connection) || connected) return
        connected = true
        attemptCancel?.invoke()
        val generation = ++attemptGeneration
        attemptCancel = io.schedule(15_000) {
            if (generation == attemptGeneration && session.isCurrent(connection)) {
                retry("Transfer timed out")
            }
        }
    }

    fun retry(reason: String) {
        if (!session.active) return
        val delay = session.planRetry()
        if (delay == null) { fail("$reason. Move closer and try again."); return }
        closeConnection()
        io.status("$reason. Retrying…")
        val submission = session.token()
        val generation = ++retryGeneration
        retryCancel = io.schedule(delay) {
            if (generation == retryGeneration && session.isCurrentToken(submission)) {
                retryCancel = null
                scan()
            }
        }
    }

    fun sendNext(connection: C) {
        if (!session.isCurrent(connection)) return
        val frame = session.nextFrame() ?: return
        if (!io.write(connection, frame)) retry("Could not send check-in")
    }

    fun onWrite(connection: C, success: Boolean) {
        if (!session.isCurrent(connection)) return
        when (session.writeDecision(success)) {
            WriteDecision.IGNORE -> Unit
            WriteDecision.FAIL -> fail("Check-in rejected or not saved; check the class ID and retry.")
            WriteDecision.COMPLETE -> finish("Check-in received and saved by the lecturer.")
            WriteDecision.SEND_NEXT -> sendNext(connection)
        }
    }

    fun fail(message: String) = finish(message)

    private fun finish(message: String) {
        if (!session.active) return
        stop()
        io.status(message)
    }

    private fun closeConnection() {
        connected = false
        attemptGeneration++
        attemptCancel?.invoke()
        attemptCancel = null
        session.detach()?.let(io::close)
    }

    fun stop() {
        session.end()
        session.cancelScan()
        scanCancel?.invoke()
        scanCancel = null
        retryGeneration++
        retryCancel?.invoke()
        retryCancel = null
        overallCancel?.invoke()
        overallCancel = null
        closeConnection()
        session.reset()
    }
}
