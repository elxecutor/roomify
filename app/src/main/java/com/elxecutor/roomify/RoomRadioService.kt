package com.elxecutor.roomify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.LocationManager
import android.os.IBinder
import java.security.SecureRandom
import java.util.concurrent.ConcurrentLinkedQueue

class RoomRadioService : Service() {
    private lateinit var radio: BleRadio
    @Volatile private var role: String = ""
    private var studentId = 0
    private var attendanceSubmitted = false
    private var lastAttemptMs = 0L
    private val receipts = ConcurrentLinkedQueue<Int>()
    private val seenStudents = mutableSetOf<Int>()
    private var rotateThread: Thread? = null
    private var hopTest: HopTestController? = null
    private var automaticMesh: AutomaticMeshController? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        radio = BleRadio(this).also { it.onError = ::status }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_PROFESSOR -> {
                stopRadio()
                startProfessor()
            }
            ACTION_START_STUDENT -> {
                stopRadio()
                startStudent()
            }
            ACTION_HOP_PROFESSOR -> startHopTest(HopTestRules.Role.PROFESSOR)
            ACTION_HOP_RELAY -> startHopTest(HopTestRules.Role.RELAY)
            ACTION_HOP_EDGE -> startHopTest(HopTestRules.Role.EDGE)
            ACTION_MESH_PROFESSOR -> startAutomaticMesh(
                true, intent.getBooleanExtra(EXTRA_SIMULATE_GAP, false), intent.getBooleanExtra(EXTRA_LOW_POWER, false),
            )
            ACTION_MESH_STUDENT -> startAutomaticMesh(
                false, intent.getBooleanExtra(EXTRA_SIMULATE_GAP, false), intent.getBooleanExtra(EXTRA_LOW_POWER, false),
            )
            ACTION_STOP -> stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun startAutomaticMesh(professor: Boolean, simulateDirectGap: Boolean, lowPowerTest: Boolean) {
        stopRadio()
        role = "Automatic mesh test"
        val label = if (professor) "professor" else "student"
        startForeground(
            NOTIFICATION_ID,
            notification("Automatic mesh test: $label"),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or
                (if (professor) 0 else ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION),
        )
        automaticMesh = AutomaticMeshController(
            radio, professor, simulateDirectGap, lowPowerTest, getSystemService(LocationManager::class.java), ::status,
        )
            .also { it.start() }
    }

    private fun startHopTest(testRole: HopTestRules.Role) {
        stopRadio()
        role = "Hop test"
        startForeground(
            NOTIFICATION_ID,
            notification("Hop test: ${testRole.name.lowercase()}"),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
        )
        hopTest = HopTestController(radio, testRole, ::status).also { it.start() }
    }

    private fun startProfessor() {
        role = "Professor"
        startForeground(NOTIFICATION_ID, notification("Professor session active"))
        radio.startScan { received ->
            val packet = received.packet
            if (received.kind == Protocol.Kind.ATTENDANCE && seenStudents.add(packet.studentId)) {
                receipts.add(packet.studentId)
                status("Check-in from student ${packet.studentId} at ${packet.latitudeE5 / 100000.0}, ${packet.longitudeE5 / 100000.0} (RSSI ${received.rssi})")
            }
        }
        startRotation()
        status("Session open")
    }

    private fun startStudent() {
        role = "Student"
        attendanceSubmitted = false
        studentId = getSharedPreferences("roomify", Context.MODE_PRIVATE)
            .getInt("student_id", 0).takeIf { it != 0 }
            ?: SecureRandom().nextInt(1, 65536).also {
                getSharedPreferences("roomify", Context.MODE_PRIVATE).edit().putInt("student_id", it).apply()
            }
        startForeground(NOTIFICATION_ID, notification("Student attendance active"))
        radio.startScan { received ->
            when (received.kind) {
                Protocol.Kind.RANK -> {
                    val now = System.currentTimeMillis()
                    if (!attendanceSubmitted && now - lastAttemptMs > 5_000) {
                        attendanceSubmitted = true
                        lastAttemptMs = now
                        submitAttendance(received.rssi)
                    }
                }
                Protocol.Kind.RECEIPT -> if (received.packet.studentId == studentId) {
                    status("Attendance confirmed")
                }
                Protocol.Kind.ATTENDANCE -> Unit
            }
        }
        status("Scanning as student $studentId")
    }

    private fun startRotation() {
        rotateThread?.interrupt()
        rotateThread = Thread {
            while (!Thread.currentThread().isInterrupted && role == "Professor") {
                val student = receipts.poll()
                val kind: Protocol.Kind
                val packet: Protocol.Packet
                if (student == null) {
                    kind = Protocol.Kind.RANK
                    packet = Protocol.create(studentId = 0)
                } else {
                    kind = Protocol.Kind.RECEIPT
                    packet = Protocol.create(studentId = student)
                }
                radio.advertise(kind, packet)
                try {
                    Thread.sleep(if (student == null) 900 else 250)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }.also { it.start() }
    }

    private fun submitAttendance(rssi: Int) {
        val locationManager = getSystemService(LocationManager::class.java)
        val lastKnown = bestLastKnown(locationManager)
        if (lastKnown != null && System.currentTimeMillis() - lastKnown.time < 10 * 60_000) {
            sendAttendance(lastKnown)
            return
        }
        requestCurrent(locationManager, LocationManager.FUSED_PROVIDER, 4_000) { fused ->
            if (fused != null) {
                sendAttendance(fused)
            } else {
                requestCurrent(locationManager, LocationManager.NETWORK_PROVIDER, 4_000) { network ->
                    if (network != null) {
                        sendAttendance(network)
                    } else {
                        requestCurrent(locationManager, LocationManager.GPS_PROVIDER, 6_000) { gps ->
                            val fallback = gps ?: lastKnown
                            if (fallback == null) {
                                attendanceSubmitted = false
                                status("Professor found (RSSI $rssi), but no location is available yet")
                            } else {
                                sendAttendance(fallback)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun bestLastKnown(manager: LocationManager): android.location.Location? =
        listOf(
            LocationManager.FUSED_PROVIDER,
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
        ).mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }

    private fun requestCurrent(
        manager: LocationManager,
        provider: String,
        timeoutMs: Long,
        callback: (android.location.Location?) -> Unit,
    ) {
        try {
            val cancellation = android.os.CancellationSignal()
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ cancellation.cancel() }, timeoutMs)
            manager.getCurrentLocation(provider, cancellation, mainExecutor, callback)
        } catch (error: SecurityException) {
            attendanceSubmitted = false
            status("Location permission is required: ${error.message}")
        } catch (error: Exception) {
            callback(null)
        }
    }

    private fun sendAttendance(location: android.location.Location) {
        if (role != "Student") return
        val packet = Protocol.create(
            studentId = studentId,
            latitudeE5 = (location.latitude * 100_000).toInt(),
            longitudeE5 = (location.longitude * 100_000).toInt(),
            hopScore = 1,
        )
        radio.advertise(Protocol.Kind.ATTENDANCE, packet)
        status("Location captured (${"%.5f".format(location.latitude)}, ${"%.5f".format(location.longitude)}); check-in sent")
    }

    private fun status(message: String) {
        SessionLog.add(message)
        sendBroadcast(Intent(ACTION_STATUS).setPackage(packageName).putExtra(EXTRA_STATUS, message))
    }

    private fun stopRadio() {
        role = ""
        rotateThread?.interrupt()
        rotateThread = null
        hopTest?.stop()
        hopTest = null
        automaticMesh?.stop()
        automaticMesh = null
        radio.stopAdvertising()
        radio.stopScan()
        receipts.clear()
        seenStudents.clear()
    }

    override fun onDestroy() {
        stopRadio()
        status("Session stopped")
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createChannel() {
        val channel = NotificationChannel(CHANNEL_ID, "Roomify attendance", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun notification(text: String): Notification = Notification.Builder(this, CHANNEL_ID)
        .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
        .setContentTitle("Roomify")
        .setContentText(text)
        .setOngoing(true)
        .build()

    companion object {
        const val ACTION_START_PROFESSOR = "com.elxecutor.roomify.START_PROFESSOR"
        const val ACTION_START_STUDENT = "com.elxecutor.roomify.START_STUDENT"
        const val ACTION_HOP_PROFESSOR = "com.elxecutor.roomify.HOP_PROFESSOR"
        const val ACTION_HOP_RELAY = "com.elxecutor.roomify.HOP_RELAY"
        const val ACTION_HOP_EDGE = "com.elxecutor.roomify.HOP_EDGE"
        const val ACTION_MESH_PROFESSOR = "com.elxecutor.roomify.MESH_PROFESSOR"
        const val ACTION_MESH_STUDENT = "com.elxecutor.roomify.MESH_STUDENT"
        const val EXTRA_SIMULATE_GAP = "simulate_direct_gap"
        const val EXTRA_LOW_POWER = "low_power_test"
        const val ACTION_STOP = "com.elxecutor.roomify.STOP"
        const val ACTION_STATUS = "com.elxecutor.roomify.STATUS"
        const val EXTRA_STATUS = "status"
        private const val CHANNEL_ID = "roomify_attendance"
        private const val NOTIFICATION_ID = 1
    }
}
