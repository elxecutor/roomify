package com.elxecutor.roomify.pilot

import java.io.ByteArrayOutputStream

/**
 * Reassembles the write values sent by [TransferFrames] for one peer.
 *
 * A transfer starts when [start] is called for the peer, data frames are only
 * accepted after a start, and [complete] consumes the assembled bytes. Values
 * are not synchronized here; [DirectRadio] guards the shared instance.
 */
internal class RecordReassembly {
    private val incoming = mutableMapOf<String, RecordAssembler>()

    fun start(key: String) {
        incoming[key] = RecordAssembler()
    }

    fun append(key: String, value: ByteArray): Boolean {
        val assembler = incoming[key] ?: return false
        return assembler.append(value)
    }

    fun complete(key: String): ByteArray? = incoming.remove(key)?.complete()

    fun remove(key: String) {
        incoming.remove(key)
    }

    fun clear() {
        incoming.clear()
    }

    fun isOpen(key: String): Boolean = incoming.containsKey(key)
}

internal class RecordAssembler {
    private val buffer = ByteArrayOutputStream()

    fun append(value: ByteArray): Boolean {
        if (value.isEmpty() || value[0] != TransferFrames.DATA_FRAME) return false
        if (buffer.size() + value.size - 1 > TransferFrames.MAX_RECORD_BYTES) return false
        if (value.size > 1) buffer.write(value, 1, value.size - 1)
        return true
    }

    fun complete(): ByteArray = buffer.toByteArray()
}
