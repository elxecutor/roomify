package com.elxecutor.roomify.pilot

/**
 * Persistence boundary for lecturer records. The production implementation
 * stores a JSON array in preferences; tests use an in-memory implementation.
 */
internal interface RecordStorage {
    /**
     * Returns the stored entries, with null placeholders for entries that
     * cannot be parsed, or null when the stored data cannot be read.
     */
    fun load(classId: String): List<Record?>?

    /** Appends a record and returns true only when the write is committed. */
    fun commit(classId: String, record: Record): Boolean
}

internal sealed class SaveResult {
    data class Saved(val record: Record) : SaveResult()
    data object Duplicate : SaveResult()
    data object Rejected : SaveResult()

    val acknowledged: Boolean get() = this !is Rejected
}

internal class RecordStore(private val storage: RecordStorage) {
    fun save(activeClass: String?, record: Record): SaveResult {
        if (record.classId != activeClass) return SaveResult.Rejected
        val stored = storage.load(record.classId) ?: return SaveResult.Rejected
        if (stored.any { it == record }) return SaveResult.Duplicate
        if (stored.size >= MAX_RECORDS) return SaveResult.Rejected
        if (!storage.commit(record.classId, record)) return SaveResult.Rejected
        return SaveResult.Saved(record)
    }

    companion object {
        const val MAX_RECORDS = 5000
    }
}
