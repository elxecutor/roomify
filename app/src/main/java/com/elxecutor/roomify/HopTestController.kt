package com.elxecutor.roomify

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import java.security.SecureRandom

/**
 * Isolated three-phone experiment. The score filters deliberately suppress direct
 * traffic; they demonstrate forwarding, not physical distance or security.
 */
internal class HopTestController(
    private val radio: BleRadio,
    private val role: HopTestRules.Role,
    private val report: (String) -> Unit,
) {
    private val handler = Handler(Looper.getMainLooper())
    private val profile = BleRadio.Profile.HOP_TEST
    private val testId = if (role == HopTestRules.Role.EDGE) {
        SecureRandom().nextInt().let { if (it == 0) 1 else it }
    } else 0
    private var active = false
    private var edgeStarted = false
    private var confirmed = false
    private var lastProfessorMs = 0L
    private var forwardedId = 0
    private var acceptedId = 0
    private var lastUpMs = 0L
    private var lastDownMs = 0L
    private var pendingUp: Protocol.Packet? = null
    private var pendingDown: Protocol.Packet? = null

    private val tick = object : Runnable {
        override fun run() {
            if (!active) return
            advertiseNext()
            handler.postDelayed(this, SLOT_MS)
        }
    }

    fun start() {
        active = true
        reportEvent("Started ${role.name.lowercase()} hop test; direct path is filtered")
        radio.startScan(profile) { received ->
            handler.post {
                if (active) handle(received)
            }
        }
        handler.post(tick)
    }

    fun stop() {
        active = false
        handler.removeCallbacksAndMessages(null)
        radio.stopScan()
        radio.stopAdvertising()
    }

    private fun handle(received: BleRadio.Received) {
        val packet = received.packet
        val now = SystemClock.elapsedRealtime()
        val expectedId = when (role) {
            HopTestRules.Role.RELAY -> forwardedId
            HopTestRules.Role.EDGE -> testId
            HopTestRules.Role.PROFESSOR -> 0
        }
        val message = when (received.kind) {
            Protocol.Kind.RANK -> HopTestRules.Message.RANK
            Protocol.Kind.ATTENDANCE -> HopTestRules.Message.ATTENDANCE
            Protocol.Kind.RECEIPT -> HopTestRules.Message.RECEIPT
        }
        val action = HopTestRules.decide(
            role = role,
            message = message,
            hop = packet.hopScore,
            transactionId = packet.studentId,
            expectedId = expectedId,
            relayReady = lastProfessorMs != 0L && now - lastProfessorMs < UPSTREAM_TIMEOUT_MS,
            edgeStarted = edgeStarted,
        )

        when (action) {
            HopTestRules.Action.IGNORE -> Unit
            HopTestRules.Action.SEE_PROFESSOR -> {
                if (lastProfessorMs == 0L || now - lastProfessorMs >= UPSTREAM_TIMEOUT_MS) {
                    reportEvent("Relay heard professor rank 0")
                }
                lastProfessorMs = now
            }
            HopTestRules.Action.SEND_ATTENDANCE -> {
                edgeStarted = true
                reportEvent("Edge heard relay rank 1; sending test ID ${idText(testId)}")
                handler.removeCallbacks(tick)
                handler.post(tick)
            }
            HopTestRules.Action.FORWARD_ATTENDANCE -> {
                if (pendingUp == null && now - lastUpMs >= RETRY_MS) pendingUp = packet
            }
            HopTestRules.Action.ACCEPT_ATTENDANCE -> {
                if (acceptedId != packet.studentId) {
                    acceptedId = packet.studentId
                    reportEvent("Professor received relayed test ID ${idText(packet.studentId)}")
                }
                if (pendingDown == null) {
                    pendingDown = Protocol.create(studentId = packet.studentId, hopScore = 0)
                }
            }
            HopTestRules.Action.FORWARD_RECEIPT -> {
                if (pendingDown == null && now - lastDownMs >= RETRY_MS) pendingDown = packet
            }
            HopTestRules.Action.CONFIRM -> {
                if (!confirmed) {
                    confirmed = true
                    radio.stopAdvertising()
                    reportEvent("PASS: edge received relayed receipt for test ID ${idText(testId)}")
                }
            }
        }
    }

    private fun advertiseNext() {
        when (role) {
            HopTestRules.Role.PROFESSOR -> {
                val receipt = pendingDown
                if (receipt != null) {
                    pendingDown = null
                    radio.advertise(Protocol.Kind.RECEIPT, receipt, profile)
                    reportEvent("Professor broadcast receipt for test ID ${idText(receipt.studentId)}")
                } else {
                    radio.advertise(Protocol.Kind.RANK, Protocol.create(studentId = 0, hopScore = 0), profile)
                }
            }
            HopTestRules.Role.RELAY -> {
                val receipt = pendingDown
                val attendance = pendingUp
                when {
                    receipt != null -> {
                        pendingDown = null
                        lastDownMs = SystemClock.elapsedRealtime()
                        radio.advertise(Protocol.Kind.RECEIPT, receipt.copy(hopScore = 1), profile)
                        reportEvent("Relay forwarded receipt for test ID ${idText(receipt.studentId)}")
                    }
                    attendance != null -> {
                        pendingUp = null
                        lastUpMs = SystemClock.elapsedRealtime()
                        forwardedId = attendance.studentId
                        radio.advertise(Protocol.Kind.ATTENDANCE, attendance.copy(hopScore = 1), profile)
                        reportEvent("Relay forwarded test ID ${idText(attendance.studentId)} to professor")
                    }
                    lastProfessorMs != 0L &&
                        SystemClock.elapsedRealtime() - lastProfessorMs < UPSTREAM_TIMEOUT_MS -> {
                        radio.advertise(Protocol.Kind.RANK, Protocol.create(studentId = 0, hopScore = 1), profile)
                    }
                    else -> radio.stopAdvertising()
                }
            }
            HopTestRules.Role.EDGE -> {
                if (edgeStarted && !confirmed) {
                    radio.advertise(Protocol.Kind.ATTENDANCE, Protocol.create(studentId = testId, hopScore = 2), profile)
                }
            }
        }
    }

    private fun reportEvent(message: String) {
        Log.i(TAG, message)
        report(message)
    }

    private fun idText(id: Int): String = Integer.toUnsignedString(id)

    companion object {
        private const val TAG = "RoomifyHop"
        private const val SLOT_MS = 1_200L
        private const val RETRY_MS = 1_200L
        private const val UPSTREAM_TIMEOUT_MS = 15_000L
    }
}
