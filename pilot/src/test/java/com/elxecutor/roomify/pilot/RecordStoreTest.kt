package com.elxecutor.roomify.pilot

import org.junit.Assert.*
import org.junit.Test

class RecordStoreTest {
    private class FakeStorage(
        private var records: List<Record?>? = emptyList(),
        private val commitResult: Boolean = true,
    ) : RecordStorage {
        var loads = 0
            private set
        var commits = 0
            private set
        var lastClass: String? = null
            private set

        override fun load(classId: String): List<Record?>? {
            loads++
            lastClass = classId
            return records
        }

        override fun commit(classId: String, record: Record): Boolean {
            commits++
            lastClass = classId
            if (!commitResult) return false
            records = (records ?: emptyList()) + record
            return true
        }

        fun snapshot(): List<Record?>? = records
    }

    private fun record(
        matric: String = "EEG/2022/010",
        timestamp: Long = 1_000L,
    ) = Record(matric, "EEG401", "0123456789abcdef0123456789abcdef", timestamp)

    @Test fun newRecordIsCommittedAndAcknowledged() {
        val storage = FakeStorage()
        val record = record()

        val result = RecordStore(storage).save("EEG401", record)

        assertEquals(SaveResult.Saved(record), result)
        assertTrue(result.acknowledged)
        assertEquals(1, storage.commits)
        assertEquals(listOf(record), storage.snapshot())
    }

    @Test fun exactDuplicateIsAcknowledgedWithoutCommit() {
        val record = record()
        val storage = FakeStorage(listOf(record))

        val result = RecordStore(storage).save("EEG401", record)

        assertEquals(SaveResult.Duplicate, result)
        assertTrue(result.acknowledged)
        assertEquals(0, storage.commits)
        assertEquals(listOf(record), storage.snapshot())
    }

    @Test fun differentTimestampIsNotADuplicate() {
        val stored = record(timestamp = 1_000L)
        val storage = FakeStorage(listOf(stored))
        val resent = record(timestamp = 2_000L)

        val result = RecordStore(storage).save("EEG401", resent)

        assertEquals(SaveResult.Saved(resent), result)
        assertEquals(1, storage.commits)
        assertEquals(listOf(stored, resent), storage.snapshot())
    }

    @Test fun failedCommitIsRejected() {
        val record = record()
        val storage = FakeStorage(commitResult = false)

        val result = RecordStore(storage).save("EEG401", record)

        assertEquals(SaveResult.Rejected, result)
        assertFalse(result.acknowledged)
        assertEquals(1, storage.commits)
        assertEquals(emptyList<Record>(), storage.snapshot())
    }

    @Test fun unreadableStorageIsRejectedWithoutCommit() {
        val storage = FakeStorage(records = null)

        val result = RecordStore(storage).save("EEG401", record())

        assertEquals(SaveResult.Rejected, result)
        assertEquals(1, storage.loads)
        assertEquals(0, storage.commits)
    }

    @Test fun classMismatchIsRejectedWithoutReadingStorage() {
        val storage = FakeStorage()

        val result = RecordStore(storage).save("OTHER", record())

        assertEquals(SaveResult.Rejected, result)
        assertFalse(result.acknowledged)
        assertEquals(0, storage.loads)
        assertEquals(0, storage.commits)
    }

    @Test fun duplicateCheckIgnoresUnreadableEntries() {
        val record = record()
        val storage = FakeStorage(listOf(null, record))

        val result = RecordStore(storage).save("EEG401", record)

        assertEquals(SaveResult.Duplicate, result)
        assertEquals(0, storage.commits)
    }

    @Test fun fullStorageRejectsWithoutCommit() {
        val storage = FakeStorage(List(RecordStore.MAX_RECORDS) { null })

        val result = RecordStore(storage).save("EEG401", record())

        assertEquals(SaveResult.Rejected, result)
        assertEquals(0, storage.commits)
    }

    @Test fun duplicateIsCheckedBeforeCapacity() {
        val record = record()
        val storage = FakeStorage(List(RecordStore.MAX_RECORDS - 1) { null } + record)

        val result = RecordStore(storage).save("EEG401", record)

        assertEquals(SaveResult.Duplicate, result)
        assertEquals(0, storage.commits)
    }
}
