package com.elxecutor.roomify

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.CancellationSignal
import android.location.Location
import android.location.LocationManager
import android.util.Log
import java.security.SecureRandom
import kotlin.random.Random

/**
 * Automatic gradient-mesh radio experiment. It carries random test IDs and
 * student-consented GPS coordinates; production security is not enabled.
 */
internal class AutomaticMeshController(
    private val radio: BleRadio,
    private val professor: Boolean,
    private val simulateDirectGap: Boolean,
    private val lowPowerTest: Boolean,
    private val locationManager: LocationManager,
    private val report: (String) -> Unit,
) {
    private data class Queued(
        val kind: Protocol.Kind,
        val packet: Protocol.Packet,
        val dueMs: Long,
    )

    private val handler = Handler(Looper.getMainLooper())
    private val profile = BleRadio.Profile.AUTOMATIC_MESH_TEST
    private val nodeId = if (professor) 0 else SecureRandom().nextInt().let { if (it == 0) 1 else it }
    private val ranks = GradientRankTable(nodeId)
    private val forwardLimiter = ForwardLimiter()
    private val pending = LinkedHashMap<ForwardLimiter.Key, Queued>()
    private val acceptedIds = mutableSetOf<Int>()
    private val lastReceiptMs = mutableMapOf<Int, Long>()
    private var route: GradientRankTable.Route? = null
    private var active = false
    private var confirmed = false
    private var localAttendance: Protocol.Packet? = null
    private var localPacketCreatedMs = 0L
    private var slots = 0
    private var location: Location? = null
    private var locationRequest: CancellationSignal? = null
    private var lastLocationAttemptMs = -LOCATION_RETRY_MS
    private var startedMs = 0L
    private var firstSendMs = 0L

    private val tick = object : Runnable {
        override fun run() {
            if (!active) return
            val now = SystemClock.elapsedRealtime()
            if (!professor && location == null && locationRequest == null &&
                now - lastLocationAttemptMs >= LOCATION_RETRY_MS) requestGps(now)
            updateRoute(now)
            advertiseNext(now)
            handler.postDelayed(this, SLOT_MS)
        }
    }

    fun start() {
        active = true
        startedMs = SystemClock.elapsedRealtime()
        val role = if (professor) "professor" else "student test ID ${idText(nodeId)}"
        val gap = if (simulateDirectGap) "; simulated professor–edge gap enabled" else ""
        val power = if (lowPowerTest) "ultra-low" else "high"
        reportEvent("Started automatic mesh $role$gap; requested $power transmit power")
        radio.startScan(profile) { received ->
            handler.post {
                if (active) handle(received)
            }
        }
        handler.post(tick)
    }

    fun stop() {
        active = false
        locationRequest?.cancel()
        locationRequest = null
        handler.removeCallbacksAndMessages(null)
        radio.stopScan()
        radio.stopAdvertising()
        pending.clear()
    }

    private fun handle(received: BleRadio.Received) {
        val packet = received.packet
        val now = SystemClock.elapsedRealtime()
        if (received.kind == Protocol.Kind.RANK) {
            if (professor || (simulateDirectGap && packet.studentId == 0)) return
            // The rank beacon uses the latitude field for its parent ID, not GPS.
            ranks.observe(packet.studentId, packet.hopScore, packet.latitudeE5, now)
            updateRoute(now)
            return
        }

        updateRoute(now)
        val ownRank = if (professor) 0 else route?.rank
        when (received.kind) {
            Protocol.Kind.ATTENDANCE -> when (GradientRouting.attendance(
                ownRank, packet.hopScore, packet.studentId, nodeId, simulateDirectGap && professor,
            )) {
                GradientRouting.Decision.ACCEPT -> {
                    if (acceptedIds.add(packet.studentId)) {
                        report("Professor received test ID ${idText(packet.studentId)} · GPS " +
                            "${packet.latitudeE5 / 100000.0}, ${packet.longitudeE5 / 100000.0}")
                        Log.i(TAG, "Professor received test ID ${idText(packet.studentId)} with coordinates")
                    }
                    val last = lastReceiptMs[packet.studentId]
                    if (last == null || now - last >= RECEIPT_RETRY_MS) {
                        enqueue(Protocol.Kind.RECEIPT, Protocol.create(packet.studentId, hopScore = 0), now, false)
                        lastReceiptMs[packet.studentId] = now
                    }
                }
                GradientRouting.Decision.FORWARD -> enqueue(received.kind, packet, now, true)
                else -> Unit
            }
            Protocol.Kind.RECEIPT -> when (GradientRouting.receipt(
                ownRank, packet.hopScore, packet.studentId, nodeId, simulateDirectGap && !professor,
            )) {
                GradientRouting.Decision.CONFIRM -> if (!confirmed) {
                    confirmed = true
                    val totalMs = now - startedMs
                    val sendMs = if (firstSendMs != 0L) "; since first send ${now - firstSendMs} ms" else ""
                    reportEvent("PASS: student ${idText(nodeId)} received a receipt at rank $ownRank " +
                        "after $totalMs ms$sendMs")
                }
                GradientRouting.Decision.FORWARD -> enqueue(received.kind, packet, now, true)
                else -> Unit
            }
            Protocol.Kind.RANK -> Unit
        }
    }

    private fun updateRoute(nowMs: Long) {
        if (professor) return
        val next = ranks.route(nowMs)
        if (next == route) return
        route = next
        if (next == null) {
            reportEvent("Student ${idText(nodeId)} lost route to professor")
        } else {
            reportEvent("Student ${idText(nodeId)} discovered rank ${next.rank} via ${idText(next.parentId)} after ${nowMs - startedMs} ms")
        }
    }

    private fun enqueue(kind: Protocol.Kind, packet: Protocol.Packet, nowMs: Long, limit: Boolean) {
        val key = ForwardLimiter.Key(kind.name, packet.studentId, packet.timestamp)
        if (pending.containsKey(key) || pending.size >= MAX_PENDING) return
        if (limit && !forwardLimiter.allow(key, nowMs)) return
        pending[key] = Queued(kind, packet, nowMs + Random.nextLong(50L, 351L))
    }

    private fun advertiseNext(nowMs: Long) {
        val current = route
        val rank = if (professor) 0 else current?.rank
        if (rank == null) {
            radio.stopAdvertising()
            return
        }

        slots++
        // Regular rank beacons are reserved even when traffic is queued.
        if (slots % BEACON_EVERY == 0) {
            advertiseRank(rank, current?.parentId ?: 0)
            return
        }

        val ready = pending.entries.firstOrNull { it.value.dueMs <= nowMs }
        if (ready != null) {
            pending.remove(ready.key)
            val item = ready.value
            val allowed = if (professor) {
                item.kind == Protocol.Kind.RECEIPT
            } else when (item.kind) {
                Protocol.Kind.ATTENDANCE ->
                    GradientRouting.attendance(rank, item.packet.hopScore, item.packet.studentId, nodeId, false) ==
                        GradientRouting.Decision.FORWARD
                Protocol.Kind.RECEIPT ->
                    GradientRouting.receipt(rank, item.packet.hopScore, item.packet.studentId, nodeId, false) ==
                        GradientRouting.Decision.FORWARD
                Protocol.Kind.RANK -> false
            }
            if (allowed) {
                radio.advertise(item.kind, item.packet.copy(hopScore = rank), profile, lowPowerTest)
                if (professor) {
                    reportEvent("Professor sent receipt for test ID ${idText(item.packet.studentId)}")
                } else {
                    reportEvent("Rank $rank forwarded ${item.kind.name.lowercase()} for test ID ${idText(item.packet.studentId)}")
                }
                return
            }
        }

        if (!professor && !confirmed) {
            val fix = location
            if (fix == null) {
                advertiseRank(rank, current?.parentId ?: 0)
                return
            }
            if (localAttendance == null || nowMs - localPacketCreatedMs >= LOCAL_REFRESH_MS) {
                localAttendance = Protocol.create(
                    studentId = nodeId,
                    latitudeE5 = (fix.latitude * 100_000).toInt(),
                    longitudeE5 = (fix.longitude * 100_000).toInt(),
                    hopScore = rank,
                )
                localPacketCreatedMs = nowMs
            }
            if (firstSendMs == 0L) {
                firstSendMs = nowMs
                reportEvent("Sending test packet at rank $rank after ${nowMs - startedMs} ms")
            }
            radio.advertise(Protocol.Kind.ATTENDANCE, localAttendance!!.copy(hopScore = rank), profile, lowPowerTest)
        } else {
            advertiseRank(rank, current?.parentId ?: 0)
        }
    }

    private fun requestGps(nowMs: Long) {
        lastLocationAttemptMs = nowMs
        if (!locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            reportEvent("GPS is off. Enable location and GPS to send the test packet.")
            return
        }
        val cached = try {
            locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
        } catch (error: SecurityException) {
            reportEvent("Location permission is required for GPS.")
            return
        }
        if (cached != null && isFresh(cached)) {
            location = cached
            val ageMs = (SystemClock.elapsedRealtimeNanos() - cached.elapsedRealtimeNanos) / 1_000_000L
            reportEvent("Recent GPS fix reused (age $ageMs ms, accuracy ${cached.accuracy.toInt()} m); ready after ${nowMs - startedMs} ms.")
            return
        }
        val cancellation = CancellationSignal()
        locationRequest = cancellation
        reportEvent("Waiting for a GPS fix; forwarding remains active.")
        try {
            locationManager.getCurrentLocation(
                LocationManager.GPS_PROVIDER, cancellation, { handler.post(it) },
            ) { fix ->
                if (!active || locationRequest !== cancellation) return@getCurrentLocation
                locationRequest = null
                if (fix == null || !isFresh(fix)) {
                    reportEvent("No recent GPS fix yet; retrying.")
                } else {
                    location = fix
                    reportEvent("GPS fix acquired (accuracy ${fix.accuracy.toInt()} m); ready after ${SystemClock.elapsedRealtime() - startedMs} ms.")
                }
            }
            handler.postDelayed({
                if (active && locationRequest === cancellation) {
                    locationRequest = null
                    cancellation.cancel()
                    reportEvent("GPS fix timed out; retrying.")
                }
            }, GPS_TIMEOUT_MS)
        } catch (error: SecurityException) {
            locationRequest = null
            reportEvent("Location permission is required for GPS.")
        } catch (error: IllegalArgumentException) {
            locationRequest = null
            reportEvent("GPS provider unavailable.")
        }
    }

    private fun isFresh(fix: Location): Boolean =
        fix.provider == LocationManager.GPS_PROVIDER &&
            FixFreshness.isRecent(SystemClock.elapsedRealtimeNanos(), fix.elapsedRealtimeNanos, MAX_LOCATION_AGE_MS)

    private fun advertiseRank(rank: Int, parentId: Int) {
        radio.advertise(
            Protocol.Kind.RANK,
            Protocol.create(studentId = nodeId, latitudeE5 = parentId, hopScore = rank),
            profile,
            lowPowerTest,
        )
    }

    private fun reportEvent(message: String) {
        Log.i(TAG, message)
        report(message)
    }

    private fun idText(id: Int): String = Integer.toUnsignedString(id)

    companion object {
        private const val TAG = "RoomifyAutoMesh"
        private const val SLOT_MS = 1_200L
        private const val BEACON_EVERY = 3
        private const val LOCAL_REFRESH_MS = 12_000L
        private const val RECEIPT_RETRY_MS = 3_000L
        private const val MAX_PENDING = 64
        private const val GPS_TIMEOUT_MS = 20_000L
        private const val LOCATION_RETRY_MS = 25_000L
        private const val MAX_LOCATION_AGE_MS = 120_000L
    }
}
