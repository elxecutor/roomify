package com.elxecutor.roomify.pilot

/**
 * Allowlisted diagnostic events only. Never pass user input, BLE addresses,
 * record payloads or arbitrary exception messages to this class.
 */
internal class DiagnosticsLog(
    private val load: () -> String,
    private val save: (String) -> Unit,
    private val clock: () -> Long,
) {
    enum class Event {
        START, SCAN, FOUND, CONNECT, CONNECTED, DISCONNECTED, SCAN_FAILED,
        PHY, PHY_READ, PHY_REQUEST, PHY_READ_REQUEST, SERVICE_START, SERVICE_RESULT,
        MTU_REQUEST, MTU_RESULT, WRITE_START, WRITE_RESULT, CONNECTION_START_RESULT,
        SUCCESS, FAILURE, RETRY, STOPPED, SCANNER_UNAVAILABLE,
        FAILURE_TIMEOUT, FAILURE_CONNECTION_TIMEOUT, FAILURE_TRANSFER_TIMEOUT, FAILURE_SERVICE,
        FAILURE_WRITE, FAILURE_SCAN, FAILURE_OTHER,
    }

    private var startedAt: Long? = null

    @Synchronized fun record(event: Event, vararg values: Int) {
        val now = clock()
        if (event == Event.START || startedAt == null) startedAt = now
        val elapsed = (now - (startedAt ?: now)).coerceAtLeast(0)
        val line = "$elapsed ms ${event.name}" +
            if (values.isEmpty()) "" else values.joinToString(prefix = " ", separator = " ")
        val lines = load().lineSequence().filter { it.isNotBlank() }.toList()
        save((lines + line).takeLast(MAX_EVENTS).joinToString("\n"))
    }

    @Synchronized fun clear() {
        startedAt = null
        save("")
    }

    companion object {
        const val MAX_EVENTS = 500
    }
}
