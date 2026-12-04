package com.elxecutor.roomify.pilot

/**
 * Splits one record into the write values used by the direct GATT transfer:
 * [START_FRAME], zero or more [DATA_FRAME] values, then [FINAL_FRAME].
 *
 * The wire format is intentionally unchanged: byte 0 is the marker and data
 * frames carry at most `mtu - 4` payload bytes.
 */
internal class TransferFrames(
    private val payload: ByteArray,
    mtu: Int = MIN_MTU,
) {
    var offset = -1
        private set
    var sentFinal = false
        private set
    var mtu = mtu
        private set

    /** Restarts framing for a new connection attempt. */
    fun reset() {
        offset = -1
        sentFinal = false
        mtu = MIN_MTU
    }

    /** The negotiated MTU only applies before the first frame is produced. */
    fun setMtu(value: Int): Boolean {
        if (offset != -1) return false
        mtu = value
        return true
    }

    fun nextFrame(): ByteArray = when {
        offset == -1 -> {
            offset = 0
            byteArrayOf(START_FRAME)
        }
        offset < payload.size -> {
            val end = minOf(offset + (mtu - 4).coerceAtLeast(1), payload.size)
            byteArrayOf(DATA_FRAME) + payload.copyOfRange(offset, end).also { offset = end }
        }
        else -> {
            sentFinal = true
            byteArrayOf(FINAL_FRAME)
        }
    }

    companion object {
        const val MAX_RECORD_BYTES = 1024
        const val MIN_MTU = 23
        const val START_FRAME: Byte = 0
        const val DATA_FRAME: Byte = 1
        const val FINAL_FRAME: Byte = 2
    }
}
