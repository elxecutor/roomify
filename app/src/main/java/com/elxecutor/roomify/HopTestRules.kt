package com.elxecutor.roomify

/** Routing rules for the controlled three-device experiment, not the production mesh. */
internal object HopTestRules {
    enum class Role { PROFESSOR, RELAY, EDGE }
    enum class Message { RANK, ATTENDANCE, RECEIPT }
    enum class Action { IGNORE, SEE_PROFESSOR, SEND_ATTENDANCE, FORWARD_ATTENDANCE, ACCEPT_ATTENDANCE, FORWARD_RECEIPT, CONFIRM }

    fun decide(
        role: Role,
        message: Message,
        hop: Int,
        transactionId: Int,
        expectedId: Int = 0,
        relayReady: Boolean = false,
        edgeStarted: Boolean = false,
    ): Action = when (role) {
        Role.PROFESSOR ->
            if (message == Message.ATTENDANCE && hop == 1 && transactionId != 0) {
                Action.ACCEPT_ATTENDANCE
            } else Action.IGNORE

        Role.RELAY -> when {
            message == Message.RANK && hop == 0 -> Action.SEE_PROFESSOR
            message == Message.ATTENDANCE && hop == 2 && transactionId != 0 && relayReady ->
                Action.FORWARD_ATTENDANCE
            message == Message.RECEIPT && hop == 0 && transactionId != 0 && transactionId == expectedId ->
                Action.FORWARD_RECEIPT
            else -> Action.IGNORE
        }

        Role.EDGE -> when {
            message == Message.RANK && hop == 1 && !edgeStarted -> Action.SEND_ATTENDANCE
            message == Message.RECEIPT && hop == 1 && transactionId != 0 &&
                transactionId == expectedId && edgeStarted -> Action.CONFIRM
            else -> Action.IGNORE
        }
    }
}
