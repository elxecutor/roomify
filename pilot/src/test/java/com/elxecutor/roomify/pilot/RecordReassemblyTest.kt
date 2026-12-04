package com.elxecutor.roomify.pilot

import org.junit.Assert.*
import org.junit.Test

class RecordReassemblyTest {
    private fun data(vararg bytes: Int): ByteArray =
        byteArrayOf(TransferFrames.DATA_FRAME) + ByteArray(bytes.size) { bytes[it].toByte() }

    @Test fun reconstructsExactBytesAcrossChunks() {
        val reassembly = RecordReassembly()
        val first = byteArrayOf(1, 2, 3, 4, 5)
        val second = byteArrayOf(0, -1, 127, -128)

        reassembly.start("student")
        assertTrue(reassembly.append("student", byteArrayOf(TransferFrames.DATA_FRAME) + first))
        assertTrue(reassembly.append("student", byteArrayOf(TransferFrames.DATA_FRAME) + second))

        assertArrayEquals(first + second, reassembly.complete("student"))
        assertFalse(reassembly.isOpen("student"))
    }

    @Test fun rejectsDataBeforeStart() {
        val reassembly = RecordReassembly()
        assertFalse(reassembly.append("student", data(1)))
        assertFalse(reassembly.isOpen("student"))
    }

    @Test fun rejectsFinalBeforeStart() {
        val reassembly = RecordReassembly()
        assertNull(reassembly.complete("student"))
    }

    @Test fun startDiscardsPartialTransfer() {
        val reassembly = RecordReassembly()
        reassembly.start("student")
        assertTrue(reassembly.append("student", data(1, 2, 3)))

        reassembly.start("student")
        assertTrue(reassembly.append("student", data(9)))
        assertArrayEquals(byteArrayOf(9), reassembly.complete("student"))
    }

    @Test fun rejectsReadPastRecordLimitWithoutDroppingData() {
        val reassembly = RecordReassembly()
        val nearLimit = ByteArray(1000) { 7 }
        reassembly.start("student")

        assertTrue(reassembly.append("student", byteArrayOf(TransferFrames.DATA_FRAME) + nearLimit))
        assertFalse(reassembly.append("student", data(*IntArray(25) { 8 })))
        assertEquals(1000, reassembly.complete("student")!!.size)

        reassembly.start("student")
        assertTrue(reassembly.append("student", byteArrayOf(TransferFrames.DATA_FRAME) + nearLimit))
        assertTrue(reassembly.append("student", data(*IntArray(24) { 8 })))
        val complete = reassembly.complete("student")!!
        assertEquals(TransferFrames.MAX_RECORD_BYTES, complete.size)
        assertArrayEquals(nearLimit, complete.copyOfRange(0, 1000))
    }

    @Test fun acceptsExactlyMaximumPayload() {
        val reassembly = RecordReassembly()
        reassembly.start("student")
        assertTrue(reassembly.append("student", byteArrayOf(TransferFrames.DATA_FRAME) + ByteArray(1024)))
        assertEquals(TransferFrames.MAX_RECORD_BYTES, reassembly.complete("student")!!.size)
    }

    @Test fun emptyPayloadCompletesAsEmptyBytes() {
        val reassembly = RecordReassembly()
        reassembly.start("student")
        assertArrayEquals(ByteArray(0), reassembly.complete("student"))
    }

    @Test fun completionConsumesTransfer() {
        val reassembly = RecordReassembly()
        reassembly.start("student")
        reassembly.complete("student")

        assertFalse(reassembly.append("student", data(1)))
        assertNull(reassembly.complete("student"))
    }

    @Test fun removeDropsPartialTransfer() {
        val reassembly = RecordReassembly()
        reassembly.start("student")
        assertTrue(reassembly.append("student", data(1)))
        reassembly.remove("student")

        assertFalse(reassembly.append("student", data(2)))
        assertNull(reassembly.complete("student"))
    }

    @Test fun reassemblyRejectsNonDataMarker() {
        val reassembly = RecordReassembly()
        reassembly.start("student")
        assertFalse(reassembly.append("student", byteArrayOf(TransferFrames.START_FRAME, 1)))
        assertFalse(reassembly.append("student", byteArrayOf(TransferFrames.FINAL_FRAME)))
        assertArrayEquals(ByteArray(0), reassembly.complete("student"))
    }

    @Test fun clearDropsAllTransfers() {
        val reassembly = RecordReassembly()
        reassembly.start("one")
        reassembly.start("two")
        reassembly.clear()

        assertFalse(reassembly.isOpen("one"))
        assertFalse(reassembly.isOpen("two"))
        assertNull(reassembly.complete("one"))
    }
}
