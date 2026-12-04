package com.elxecutor.roomify

import com.elxecutor.roomify.GradientRouting.Decision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GradientRoutingTest {
    @Test fun `students derive ranks from the lowest fresh neighbor`() {
        val student = GradientRankTable(selfId = 22)
        assertNull(student.route(0))
        student.observe(id = 11, rank = 1, parentId = 0, nowMs = 100)
        assertEquals(GradientRankTable.Route(rank = 2, parentId = 11), student.route(101))
        student.observe(id = 0, rank = 0, parentId = 0, nowMs = 200)
        assertEquals(GradientRankTable.Route(rank = 1, parentId = 0), student.route(201))
        assertNull(student.route(12_200))
    }

    @Test fun `stale routes fall back to another live neighbor`() {
        val student = GradientRankTable(selfId = 22)
        student.observe(id = 0, rank = 0, parentId = 0, nowMs = 100)
        student.observe(id = 33, rank = 2, parentId = 44, nowMs = 6_000)
        assertEquals(GradientRankTable.Route(rank = 3, parentId = 33), student.route(12_100))
        assertNull(student.route(18_000))
    }

    @Test fun `invalid self and direct two-node loops cannot be routes`() {
        val student = GradientRankTable(selfId = 22)
        student.observe(id = 22, rank = 1, parentId = 0, nowMs = 100)
        student.observe(id = 11, rank = 1, parentId = 22, nowMs = 100)
        student.observe(id = 0, rank = 1, parentId = 0, nowMs = 100)
        student.observe(id = 55, rank = 0, parentId = 0, nowMs = 100)
        student.observe(id = 66, rank = 8, parentId = 0, nowMs = 100)
        assertNull(student.route(101))
    }

    @Test fun `attendance travels toward a lower rank and direct simulated bypass is dropped`() {
        assertEquals(Decision.FORWARD, GradientRouting.attendance(1, 2, 22, 11, false))
        assertEquals(Decision.ACCEPT, GradientRouting.attendance(0, 1, 22, 0, true))
        assertEquals(Decision.IGNORE, GradientRouting.attendance(0, 2, 22, 0, true))
        assertEquals(Decision.IGNORE, GradientRouting.attendance(2, 1, 22, 33, false))
        assertEquals(Decision.IGNORE, GradientRouting.attendance(null, 2, 22, 11, false))
        assertEquals(Decision.IGNORE, GradientRouting.attendance(1, 2, 11, 11, false))
    }

    @Test fun `receipts travel outward and confirm only their target`() {
        assertEquals(Decision.FORWARD, GradientRouting.receipt(1, 0, 22, 11, false))
        assertEquals(Decision.CONFIRM, GradientRouting.receipt(2, 1, 22, 22, true))
        assertEquals(Decision.IGNORE, GradientRouting.receipt(2, 0, 22, 22, true))
        assertEquals(Decision.IGNORE, GradientRouting.receipt(1, 2, 22, 11, false))
        assertEquals(Decision.IGNORE, GradientRouting.receipt(null, 0, 22, 22, false))
    }

    @Test fun `forward retries are bounded and a refreshed packet may retry`() {
        val limiter = ForwardLimiter()
        val key = ForwardLimiter.Key("attendance", 22, 100)
        assertTrue(limiter.allow(key, 0))
        assertFalse(limiter.allow(key, 2_399))
        assertTrue(limiter.allow(key, 2_400))
        assertTrue(limiter.allow(key, 4_800))
        assertFalse(limiter.allow(key, 7_200))
        assertTrue(limiter.allow(key.copy(timestamp = 101), 7_200))
        assertTrue(limiter.allow(key, 95_000))
    }
}
