package com.elxecutor.roomify.pilot

import org.junit.Assert.*
import org.junit.Test

class ValidationTest {
    @Test fun matricFormat() {
        assertEquals("EEG/2022/010", Record.matric(" eeg/2022/010 "))
        assertTrue(Record.validMatric("EEG/2022/010"))
        assertFalse(Record.validMatric("EEG-2022-010"))
        assertFalse(Record.validMatric("EEG/22/010"))
    }

    @Test fun classFormat() {
        assertEquals("EEG401", Record.classId(" eeg401 "))
        assertTrue(Record.validClass("EEG_401"))
        assertFalse(Record.validClass("EEG 401"))
        assertFalse(Record.validClass(""))
    }
}
