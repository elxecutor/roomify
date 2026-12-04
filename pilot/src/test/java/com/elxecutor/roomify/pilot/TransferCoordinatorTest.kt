package com.elxecutor.roomify.pilot

import org.junit.Assert.*
import org.junit.Test

class TransferCoordinatorTest {
    @Test fun connectedAttemptGetsSeparateTransferDeadline() {
        val io = Fake()
        val coordinator = TransferCoordinator(io)
        coordinator.start(byteArrayOf(1))
        io.scans.single().found("lecturer")
        val connection = io.connections.single()
        io.advance(10_000)
        val oldTimer = io.timers.last()
        coordinator.onConnected(connection)
        coordinator.onConnected(connection)
        oldTimer.action()
        io.advance(2_001)
        assertTrue(coordinator.session.active)
        assertTrue(io.closed.isEmpty())
        coordinator.sendNext(connection)
        repeat(3) { coordinator.onWrite(connection, true) }
        assertFalse(coordinator.session.active)
        assertTrue(io.messages.last().contains("received and saved"))
    }

    @Test fun stalledTransferTimesOutAndRetries() {
        val io = Fake()
        val coordinator = TransferCoordinator(io)
        coordinator.start(byteArrayOf(1))
        io.scans.single().found("lecturer")
        val connection = io.connections.single()
        coordinator.onConnected(connection)
        io.advance(14_999)
        assertTrue(io.closed.isEmpty())
        io.advance(1)
        assertEquals(listOf(connection), io.closed)
        assertTrue(io.messages.last().contains("Transfer timed out"))
        io.advance(750)
        assertEquals(2, io.scans.size)
    }

    @Test fun overallDeadlineStillStopsConnectedTransfer() {
        val io = Fake()
        val coordinator = TransferCoordinator(io)
        coordinator.start(byteArrayOf(1))
        io.advance(45_000)
        io.scans.single().found("lecturer")
        val connection = io.connections.single()
        coordinator.onConnected(connection)
        io.advance(5_000)
        assertFalse(coordinator.session.active)
        assertEquals(listOf(connection), io.closed)
        assertTrue(io.messages.last().contains("No confirmation"))
    }

    private class Connection(val peer: String)
    private class Fake : TransferTransport<String, Connection> {
        data class Timer(val due: Long, val action: () -> Unit, var canceled: Boolean = false)
        data class Scan(val found: (String) -> Unit, val failed: (String) -> Unit, var canceled: Boolean = false)
        var now = 0L
        val timers = mutableListOf<Timer>()
        val scans = mutableListOf<Scan>()
        val connections = mutableListOf<Connection>()
        val closed = mutableListOf<Connection>()
        val writes = mutableListOf<Pair<Connection, ByteArray>>()
        val messages = mutableListOf<String>()

        override fun schedule(delay: Long, action: () -> Unit): () -> Unit {
            val timer = Timer(now + delay, action)
            timers.add(timer)
            return { timer.canceled = true }
        }
        override fun scan(found: (String) -> Unit, failed: (String) -> Unit): () -> Unit {
            val scan = Scan(found, failed)
            scans.add(scan)
            return { scan.canceled = true }
        }
        override fun connect(peer: String, attempt: Int, maxAttempts: Int): Connection =
            Connection(peer).also { connections.add(it) }
        override fun close(connection: Connection) { closed.add(connection) }
        override fun write(connection: Connection, frame: ByteArray): Boolean {
            writes.add(connection to frame.copyOf())
            return true
        }
        override fun status(message: String) { messages.add(message) }

        fun advance(ms: Long) {
            val end = now + ms
            while (true) {
                val next = timers.filter { !it.canceled && it.due <= end }.minByOrNull { it.due } ?: break
                now = next.due
                next.canceled = true
                next.action()
            }
            now = end
        }
    }

    @Test fun retryBacksOffRescansAndResendsOriginalBytes() {
        val io = Fake()
        val coordinator = TransferCoordinator(io)
        coordinator.start(ByteArray(30) { it.toByte() })
        io.scans[0].found("first")
        val first = io.connections.single()
        coordinator.sendNext(first)
        coordinator.onWrite(first, true)
        coordinator.onWrite(first, true)
        coordinator.onWrite(first, true)
        val original = io.writes.map { it.second }
        coordinator.retry("disconnected")
        assertEquals(listOf(first), io.closed)
        io.advance(749)
        assertEquals(1, io.scans.size)
        io.advance(1)
        assertEquals(2, io.scans.size)
        assertTrue(io.scans[0].canceled)
        io.scans[0].found("stale")
        assertEquals(1, io.connections.size)
        io.scans[1].found("second")
        val second = io.connections.last()
        assertEquals("second", second.peer)
        coordinator.sendNext(second)
        repeat(3) { coordinator.onWrite(second, true) }
        val retransmitted = io.writes.drop(original.size).map { it.second }
        assertEquals(original.size, retransmitted.size)
        original.zip(retransmitted).forEach { (a, b) -> assertArrayEquals(a, b) }
        assertTrue(coordinator.session.active)
        coordinator.onWrite(second, true)
        assertFalse(coordinator.session.active)
        assertTrue(io.messages.last().contains("received and saved"))
    }

    @Test fun noResultTimesOutAndCleansUpScanAndTimers() {
        val io = Fake()
        val coordinator = TransferCoordinator(io)
        coordinator.start(byteArrayOf(1))
        io.advance(49_999)
        assertTrue(coordinator.session.active)
        io.advance(1)
        assertFalse(coordinator.session.active)
        assertTrue(io.scans.single().canceled)
        assertTrue(io.timers.all { it.canceled })
        assertTrue(io.messages.last().contains("No confirmation"))
        io.scans.single().found("late")
        assertTrue(io.connections.isEmpty())
    }

    @Test fun stoppedAndReplacedSubmissionsIgnoreStaleScansConnectionsAndTimers() {
        val io = Fake()
        val coordinator = TransferCoordinator(io)
        coordinator.start(byteArrayOf(1))
        val oldScan = io.scans.single()
        oldScan.found("old")
        val oldConnection = io.connections.single()
        coordinator.retry("lost")
        val staleTimers = io.timers.toList()
        coordinator.stop()
        coordinator.start(byteArrayOf(2))
        val newScan = io.scans.last()
        oldScan.found("late")
        oldScan.failed("late")
        staleTimers.forEach { it.action() }
        coordinator.onWrite(oldConnection, true)
        assertEquals(1, io.connections.size)
        assertEquals(2, io.scans.size)
        assertFalse(newScan.canceled)
        assertTrue(coordinator.session.active)
        newScan.found("new")
        assertEquals("new", io.connections.last().peer)
    }

    @Test fun threeConnectionTimeoutsExhaustAttemptsWithoutFourthScan() {
        val io = Fake()
        val coordinator = TransferCoordinator(io)
        coordinator.start(byteArrayOf(1))
        io.scans[0].found("one")
        io.advance(12_000)
        io.advance(750)
        io.scans[1].found("two")
        io.advance(12_000)
        io.advance(1_500)
        io.scans[2].found("three")
        io.advance(12_000)
        assertEquals(3, io.connections.size)
        assertEquals(3, io.scans.size)
        assertEquals(3, io.closed.size)
        assertFalse(coordinator.session.active)
        assertTrue(io.messages.last().contains("Move closer"))
        io.advance(50_000)
        assertEquals(3, io.scans.size)
    }

    @Test fun rejectedWriteIsTerminalAndFinalAckAloneCompletes() {
        val io = Fake()
        val coordinator = TransferCoordinator(io)
        coordinator.start(byteArrayOf(1))
        io.scans.last().found("one")
        val first = io.connections.last()
        coordinator.sendNext(first)
        coordinator.onWrite(first, false)
        assertFalse(coordinator.session.active)
        assertTrue(io.messages.last().contains("rejected"))
        io.advance(50_000)
        assertEquals(1, io.scans.size)

        coordinator.start(byteArrayOf(1))
        io.scans.last().found("two")
        val second = io.connections.last()
        coordinator.sendNext(second)
        coordinator.onWrite(second, true)
        coordinator.onWrite(second, true)
        assertArrayEquals(byteArrayOf(TransferFrames.FINAL_FRAME), io.writes.last().second)
        assertTrue(coordinator.session.active)
        coordinator.onWrite(second, true)
        assertFalse(coordinator.session.active)
        assertTrue(io.messages.last().contains("received and saved"))
        assertTrue(io.closed.contains(second))
    }
}
