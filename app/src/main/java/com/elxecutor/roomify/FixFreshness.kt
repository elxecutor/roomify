package com.elxecutor.roomify

internal object FixFreshness {
    fun isRecent(nowElapsedNanos: Long, fixElapsedNanos: Long, maxAgeMs: Long): Boolean {
        if (fixElapsedNanos <= 0 || nowElapsedNanos < fixElapsedNanos || maxAgeMs < 0) return false
        return (nowElapsedNanos - fixElapsedNanos) / 1_000_000L <= maxAgeMs
    }
}
