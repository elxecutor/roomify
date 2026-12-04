package com.elxecutor.roomify

/**
 * State and rules for the experimental gradient mesh. Not an authentication
 * mechanism and not a substitute for a Bluetooth Mesh implementation.
 */
internal class GradientRankTable(
    private val selfId: Int,
    private val expiryMs: Long = 12_000L,
    private val maxRank: Int = 8,
    private val maxNeighbors: Int = 64,
) {
    data class Route(val rank: Int, val parentId: Int)
    private data class Neighbor(val rank: Int, val parentId: Int, val heardMs: Long)
    private val neighbors = LinkedHashMap<Int, Neighbor>()

    fun observe(id: Int, rank: Int, parentId: Int, nowMs: Long) {
        if (id == selfId || rank !in 0 until maxRank) return
        if ((id == 0) != (rank == 0)) return
        if (rank > 0 && id == parentId) return
        if (!neighbors.containsKey(id) && neighbors.size >= maxNeighbors) {
            val oldest = neighbors.minByOrNull { it.value.heardMs }?.key
            if (oldest != null) neighbors.remove(oldest)
        }
        neighbors[id] = Neighbor(rank, parentId, nowMs)
    }

    fun route(nowMs: Long): Route? {
        neighbors.entries.removeAll { nowMs - it.value.heardMs >= expiryMs }
        // Split horizon avoids choosing a neighbor that currently routes through us.
        val neighbor = neighbors.entries
            .filter { it.value.rank == 0 || it.value.parentId != selfId }
            .minWithOrNull(compareBy<Map.Entry<Int, Neighbor>> { it.value.rank }.thenBy { it.key })
            ?: return null
        return Route(neighbor.value.rank + 1, neighbor.key)
    }
}

internal object GradientRouting {
    enum class Decision { IGNORE, ACCEPT, FORWARD, CONFIRM }

    fun attendance(
        ownRank: Int?,
        incomingRank: Int,
        originId: Int,
        selfId: Int,
        simulateProfessorGap: Boolean,
    ): Decision {
        if (ownRank == null || incomingRank !in 1..8 || incomingRank <= ownRank || originId == 0) {
            return Decision.IGNORE
        }
        if (ownRank != 0 && originId == selfId) return Decision.IGNORE
        if (simulateProfessorGap && ownRank == 0 && incomingRank > 1) return Decision.IGNORE
        return if (ownRank == 0) Decision.ACCEPT else Decision.FORWARD
    }

    fun receipt(
        ownRank: Int?,
        incomingRank: Int,
        targetId: Int,
        selfId: Int,
        simulateStudentGap: Boolean,
    ): Decision {
        if (ownRank == null || ownRank == 0 || incomingRank !in 0 until ownRank || targetId == 0) {
            return Decision.IGNORE
        }
        if (simulateStudentGap && incomingRank == 0) return Decision.IGNORE
        return if (targetId == selfId) Decision.CONFIRM else Decision.FORWARD
    }
}

/** Bounded duplicate suppression, with limited retries for lossy broadcasts. */
internal class ForwardLimiter(
    private val retryMs: Long = 2_400L,
    private val maxRetries: Int = 3,
    private val expiryMs: Long = 90_000L,
    private val maxEntries: Int = 256,
) {
    data class Key(val kind: String, val id: Int, val timestamp: Int)
    private data class Entry(var lastForwardMs: Long, var count: Int)
    private val entries = LinkedHashMap<Key, Entry>()

    fun allow(key: Key, nowMs: Long): Boolean {
        entries.entries.removeAll { nowMs - it.value.lastForwardMs >= expiryMs }
        val entry = entries[key]
        if (entry != null) {
            if (entry.count >= maxRetries || nowMs - entry.lastForwardMs < retryMs) return false
            entry.lastForwardMs = nowMs
            entry.count++
            return true
        }
        if (entries.size >= maxEntries) {
            val oldest = entries.minByOrNull { it.value.lastForwardMs }?.key
            if (oldest != null) entries.remove(oldest)
        }
        entries[key] = Entry(nowMs, 1)
        return true
    }
}
