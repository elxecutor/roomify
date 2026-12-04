package com.elxecutor.roomify.pilot

import org.junit.Assert.*
import org.junit.Test

class TransferFramesTest {
    private fun frames(payload: ByteArray, mtu: Int = TransferFrames.MIN_MTU): List<ByteArray> {
        val transfer = TransferFrames(payload, mtu)
        val result = mutableListOf<ByteArray>()
        while (true) {
            result.add(transfer.nextFrame())
            if (transfer.sentFinal) return result
        }
    }

    private fun data(frames: List<ByteArray>): List<ByteArray> =
        frames.filter { it[0] == TransferFrames.DATA_FRAME }

    private fun payloadOf(frames: List<ByteArray>): ByteArray = data(frames).fold(ByteArray(0)) { bytes, frame ->
        bytes + frame.copyOfRange(1, frame.size)
    }

    @Test fun emptyPayloadSendsStartThenFinal() {
        val frames = frames(ByteArray(0))
        assertEquals(2, frames.size)
        assertArrayEquals(byteArrayOf(TransferFrames.START_FRAME), frames[0])
        assertArrayEquals(byteArrayOf(TransferFrames.FINAL_FRAME), frames[1])
    }

    @Test fun maximumPayloadUsesNineteenByteChunksAtMtu23() {
        val payload = ByteArray(1024) { (it % 251).toByte() }
        val frames = frames(payload)
        assertEquals(TransferFrames.START_FRAME, frames.first()[0])
        assertEquals(TransferFrames.FINAL_FRAME, frames.last()[0])

        val chunks = data(frames)
        assertEquals(54, chunks.size)
        assertTrue(chunks.dropLast(1).all { it.size == 20 })
        assertEquals(18, chunks.last().size)
        assertArrayEquals(payload, payloadOf(frames))
    }

    @Test fun largerMtuUsesLargerDataChunks() {
        val payload = ByteArray(500) { it.toByte() }
        val frames = frames(payload, 247)
        val chunks = data(frames)
        assertEquals(3, chunks.size)
        assertEquals(244, chunks[0].size)
        assertEquals(244, chunks[1].size)
        assertEquals(15, chunks[2].size)
        assertArrayEquals(payload, payloadOf(frames))
    }

    @Test fun chunksPreserveExactBytes() {
        val payload = byteArrayOf(0, 1, 2, 3, -1, -2, -128, 127)
        val frames = frames(payload, 12)
        assertArrayEquals(payload, payloadOf(frames))
        assertEquals(TransferFrames.FINAL_FRAME, frames.last()[0])
    }

    @Test fun mtuCanOnlyChangeBeforeFramingStarts() {
        val transfer = TransferFrames(ByteArray(10))
        assertTrue(transfer.setMtu(185))
        assertEquals(185, transfer.mtu)
        transfer.nextFrame()
        assertFalse(transfer.setMtu(247))
        assertEquals(185, transfer.mtu)
    }

    @Test fun resetRestartsFramingAtStartAndDefaultMtu() {
        val transfer = TransferFrames(ByteArray(30))
        transfer.nextFrame()
        transfer.nextFrame()
        assertTrue(transfer.offset > 0)

        transfer.reset()
        assertEquals(-1, transfer.offset)
        assertFalse(transfer.sentFinal)
        assertEquals(TransferFrames.MIN_MTU, transfer.mtu)
        assertArrayEquals(byteArrayOf(TransferFrames.START_FRAME), transfer.nextFrame())
    }
}
