package com.elxecutor.roomify.pilot

import org.junit.Assert.*
import org.junit.Test

class TransferSessionTest {
    @Test fun scanResultsAreClaimedOnlyOnceAndOldScansStayStale() {
        val transfer = TransferSession<Any>()
        transfer.begin(byteArrayOf(1))
        val old = transfer.beginScan()
        assertTrue(transfer.claimScan(old))
        val current = transfer.beginScan()
        assertFalse(transfer.claimScan(old))
        assertTrue(transfer.claimScan(current))
        assertFalse(transfer.claimScan(current))
    }

    @Test fun stoppedSubmissionCannotBeRevivedByOldTokens() {
        val transfer = TransferSession<Any>()
        transfer.begin(byteArrayOf(1))
        val submission = transfer.token()
        val scan = transfer.beginScan()
        transfer.end()
        transfer.reset()
        transfer.begin(byteArrayOf(2))
        transfer.beginScan()
        assertFalse(transfer.isCurrentToken(submission))
        assertFalse(transfer.claimScan(scan))
    }

    @Test fun timeoutWhileScanningInvalidatesScanAndSubmission() {
        val transfer = TransferSession<Any>()
        transfer.begin(byteArrayOf(1))
        val submission = transfer.token()
        val scan = transfer.beginScan()
        assertEquals(0, transfer.attempts)
        assertTrue(transfer.isCurrentToken(submission))
        assertTrue(transfer.end())
        assertFalse(transfer.isCurrentToken(submission))
        assertFalse(transfer.claimScan(scan))
        assertFalse(transfer.end())
    }

    @Test fun retryScanDoesNotConsumeAttemptUntilResultIsSelected() {
        val transfer = TransferSession<Any>()
        transfer.begin(byteArrayOf(1))
        val firstScan = transfer.beginScan()
        assertTrue(transfer.claimScan(firstScan))
        transfer.beginAttempt()
        val oldConnection = Any()
        transfer.attach(oldConnection)
        assertEquals(750L, transfer.planRetry())
        transfer.detach()
        val secondScan = transfer.beginScan()
        assertEquals(1, transfer.attempts)
        assertFalse(transfer.claimScan(firstScan))
        assertFalse(transfer.isCurrent(oldConnection))
        assertTrue(transfer.claimScan(secondScan))
        assertEquals(2, transfer.beginAttempt())
        val newConnection = Any()
        transfer.attach(newConnection)
        assertTrue(transfer.isCurrent(newConnection))
        assertFalse(transfer.isCurrent(oldConnection))
    }

    @Test fun retryResendsIdenticalFramesFromOriginalPayload() {
        val transfer = activeSession(ByteArray(30) { it.toByte() })
        val first = List(4) { transfer.nextFrame()!! }
        transfer.detach()
        assertNotNull(transfer.planRetry())
        transfer.beginScan().also { assertTrue(transfer.claimScan(it)) }
        transfer.beginAttempt()
        transfer.attach("new lecturer")
        val second = List(4) { transfer.nextFrame()!! }
        assertEquals(first.size, second.size)
        first.zip(second).forEach { (a, b) -> assertArrayEquals(a, b) }
    }

    private fun activeSession(payload: ByteArray = ByteArray(30)): TransferSession<String> =
        TransferSession<String>().apply {
            assertTrue(begin(payload))
            beginAttempt()
            attach("lecturer")
        }

    @Test fun retriesStopAfterThreeAttempts() {
        val transfer = TransferSession<String>()
        assertTrue(transfer.begin(ByteArray(10)))
        assertEquals(3, transfer.maxAttempts)

        assertEquals(1, transfer.beginAttempt())
        assertEquals(750L, transfer.planRetry())
        assertEquals(2, transfer.beginAttempt())
        assertEquals(1500L, transfer.planRetry())
        assertEquals(3, transfer.beginAttempt())
        assertNull(transfer.planRetry())
    }

    @Test fun ignoresLateCallbackFromOldConnection() {
        val transfer = TransferSession<String>()
        transfer.begin(ByteArray(10))
        transfer.beginAttempt()
        transfer.attach("old")
        assertTrue(transfer.isCurrent("old"))

        transfer.detach()
        assertFalse(transfer.isCurrent("old"))

        transfer.attach("new")
        assertFalse(transfer.isCurrent("old"))
        assertTrue(transfer.isCurrent("new"))
    }

    @Test fun inactiveSessionIgnoresCallbacks() {
        val transfer = activeSession()
        assertTrue(transfer.end())

        assertFalse(transfer.isCurrent("lecturer"))
        assertEquals(WriteDecision.IGNORE, transfer.writeDecision(true))
        assertFalse(transfer.end())
    }

    @Test fun stopDuringRetryCancelsSession() {
        val transfer = activeSession()
        assertNotNull(transfer.planRetry())

        transfer.end()
        transfer.reset()
        assertFalse(transfer.active)
        assertNull(transfer.payload)
        assertEquals(0, transfer.attempts)
        assertNull(transfer.connection)
        assertNull(transfer.planRetry())
    }

    @Test fun completesOnlyAfterFinalWriteSucceeds() {
        val transfer = activeSession(ByteArray(30) { it.toByte() })

        assertEquals(WriteDecision.SEND_NEXT, transfer.writeDecision(true))
        assertArrayEquals(byteArrayOf(TransferFrames.START_FRAME), transfer.nextFrame())
        assertEquals(WriteDecision.SEND_NEXT, transfer.writeDecision(true))
        assertEquals(20, transfer.nextFrame()!!.size)
        assertEquals(WriteDecision.SEND_NEXT, transfer.writeDecision(true))
        assertEquals(12, transfer.nextFrame()!!.size)
        assertFalse(transfer.sentFinal)
        assertEquals(WriteDecision.SEND_NEXT, transfer.writeDecision(true))

        assertArrayEquals(byteArrayOf(TransferFrames.FINAL_FRAME), transfer.nextFrame())
        assertTrue(transfer.sentFinal)
        assertEquals(WriteDecision.COMPLETE, transfer.writeDecision(true))
    }

    @Test fun failedFinalWriteDoesNotComplete() {
        val transfer = activeSession(ByteArray(5))
        transfer.nextFrame()
        transfer.nextFrame()
        transfer.nextFrame()
        assertTrue(transfer.sentFinal)

        assertEquals(WriteDecision.FAIL, transfer.writeDecision(false))
    }

    @Test fun failedWriteBeforeFinalDoesNotComplete() {
        val transfer = activeSession(ByteArray(30))
        transfer.nextFrame()
        transfer.nextFrame()
        assertFalse(transfer.sentFinal)

        assertEquals(WriteDecision.FAIL, transfer.writeDecision(false))
    }

    @Test fun newAttemptResetsFramingAndMtu() {
        val transfer = activeSession(ByteArray(30))
        assertTrue(transfer.setMtu(247))
        assertEquals(247, transfer.mtu)
        transfer.nextFrame()
        transfer.nextFrame()

        assertEquals(2, transfer.beginAttempt())
        assertEquals(-1, transfer.offset)
        assertFalse(transfer.sentFinal)
        assertEquals(TransferFrames.MIN_MTU, transfer.mtu)
        assertArrayEquals(byteArrayOf(TransferFrames.START_FRAME), transfer.nextFrame())
    }

    @Test fun mtuAppliesOnlyBeforeFirstFrame() {
        val transfer = activeSession(ByteArray(10))
        assertTrue(transfer.setMtu(185))
        transfer.nextFrame()
        assertFalse(transfer.setMtu(247))
        assertEquals(185, transfer.mtu)
    }

    @Test fun rejectsPayloadOverRecordLimit() {
        val transfer = TransferSession<String>()
        assertFalse(transfer.begin(ByteArray(1025)))
        assertFalse(transfer.active)
        assertNull(transfer.payload)
    }

    @Test fun completionCleanupClearsTransferState() {
        val transfer = activeSession(ByteArray(5))
        transfer.nextFrame()
        transfer.nextFrame()
        transfer.nextFrame()
        assertEquals(WriteDecision.COMPLETE, transfer.writeDecision(true))

        assertTrue(transfer.end())
        transfer.reset()
        assertFalse(transfer.active)
        assertNull(transfer.payload)
        assertEquals(0, transfer.attempts)
        assertNull(transfer.connection)
        assertNull(transfer.nextFrame())
    }
}
