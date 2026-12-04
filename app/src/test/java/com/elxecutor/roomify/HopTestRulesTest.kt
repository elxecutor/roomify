package com.elxecutor.roomify

import com.elxecutor.roomify.HopTestRules.Action
import com.elxecutor.roomify.HopTestRules.Message
import com.elxecutor.roomify.HopTestRules.Role
import org.junit.Assert.assertEquals
import org.junit.Test

class HopTestRulesTest {
    private val id = 1234

    @Test fun `edge only starts after relayed rank`() {
        assertEquals(Action.IGNORE, HopTestRules.decide(Role.EDGE, Message.RANK, 0, 0))
        assertEquals(Action.SEND_ATTENDANCE, HopTestRules.decide(Role.EDGE, Message.RANK, 1, 0))
        assertEquals(Action.IGNORE, HopTestRules.decide(Role.EDGE, Message.RANK, 1, 0, edgeStarted = true))
    }

    @Test fun `relay needs an upstream professor before forwarding attendance`() {
        assertEquals(Action.SEE_PROFESSOR, HopTestRules.decide(Role.RELAY, Message.RANK, 0, 0))
        assertEquals(Action.IGNORE, HopTestRules.decide(Role.RELAY, Message.ATTENDANCE, 2, id))
        assertEquals(Action.FORWARD_ATTENDANCE, HopTestRules.decide(Role.RELAY, Message.ATTENDANCE, 2, id, relayReady = true))
        assertEquals(Action.IGNORE, HopTestRules.decide(Role.RELAY, Message.ATTENDANCE, 1, id, relayReady = true))
    }

    @Test fun `professor ignores the direct edge packet`() {
        assertEquals(Action.IGNORE, HopTestRules.decide(Role.PROFESSOR, Message.ATTENDANCE, 2, id))
        assertEquals(Action.ACCEPT_ATTENDANCE, HopTestRules.decide(Role.PROFESSOR, Message.ATTENDANCE, 1, id))
        assertEquals(Action.IGNORE, HopTestRules.decide(Role.PROFESSOR, Message.ATTENDANCE, 1, 0))
    }

    @Test fun `only the relayed receipt for the correct test id confirms`() {
        assertEquals(Action.IGNORE, HopTestRules.decide(Role.RELAY, Message.RECEIPT, 0, id, expectedId = 0))
        assertEquals(Action.FORWARD_RECEIPT, HopTestRules.decide(Role.RELAY, Message.RECEIPT, 0, id, expectedId = id))
        assertEquals(Action.IGNORE, HopTestRules.decide(Role.EDGE, Message.RECEIPT, 0, id, expectedId = id, edgeStarted = true))
        assertEquals(Action.IGNORE, HopTestRules.decide(Role.EDGE, Message.RECEIPT, 1, id + 1, expectedId = id, edgeStarted = true))
        assertEquals(Action.IGNORE, HopTestRules.decide(Role.EDGE, Message.RECEIPT, 1, id, expectedId = id))
        assertEquals(Action.CONFIRM, HopTestRules.decide(Role.EDGE, Message.RECEIPT, 1, id, expectedId = id, edgeStarted = true))
    }
}
