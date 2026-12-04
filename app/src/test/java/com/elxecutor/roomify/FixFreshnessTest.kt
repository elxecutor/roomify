package com.elxecutor.roomify

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FixFreshnessTest {
    @Test fun `accepts only recent monotonic fixes`() {
        val now = 130_000_000_000L
        assertTrue(FixFreshness.isRecent(now, 10_000_000_000L, 120_000))
        assertFalse(FixFreshness.isRecent(now, 9_999_000_000L, 120_000))
        assertFalse(FixFreshness.isRecent(now, 0, 120_000))
        assertFalse(FixFreshness.isRecent(now, now + 1, 120_000))
    }
}
