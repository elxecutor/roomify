package com.elxecutor.roomify.pilot

import org.junit.Assert.*
import org.junit.Test

class DiagnosticsTest {
    @Test fun recordsOnlyAllowlistedEventsAndNumbers() {
        var saved = ""
        var now = 1000L
        val log = DiagnosticsLog({ saved }, { saved = it }, { now })
        log.record(DiagnosticsLog.Event.START)
        now += 250
        log.record(DiagnosticsLog.Event.FOUND, -90, 1)
        assertEquals("0 ms START\n250 ms FOUND -90 1", saved)
    }

    @Test fun boundsEventsAndClearRemovesThem() {
        var saved = ""
        val log = DiagnosticsLog({ saved }, { saved = it }, { 1000L })
        repeat(550) { log.record(DiagnosticsLog.Event.CONNECT, it) }
        assertEquals(500, saved.lines().size)
        assertTrue(saved.lines().first().endsWith("CONNECT 50"))
        log.clear()
        assertEquals("", saved)
    }
}
