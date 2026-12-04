package com.elxecutor.roomify

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.view.ViewGroup
import android.view.View
import android.graphics.Color
import android.graphics.Typeface
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var output: TextView
    private lateinit var currentStatus: TextView
    private var simulateGapSelected = false
    private var lowPowerSelected = false
    private var showAdvanced = false
    private var showLog = false
    private var exportSnapshot: String? = null
    private val statusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            output.text = SessionLog.snapshot().ifEmpty { "No events yet." }
            currentStatus.text = SessionLog.latest() ?: "Ready to start."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        simulateGapSelected = savedInstanceState?.getBoolean(STATE_SIMULATE_GAP) ?: false
        lowPowerSelected = savedInstanceState?.getBoolean(STATE_LOW_POWER) ?: false
        exportSnapshot = savedInstanceState?.getString(STATE_EXPORT_SNAPSHOT)
        output = TextView(this).apply { textSize = 14f; setPadding(32, 24, 32, 24) }
        currentStatus = TextView(this)
        render()
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(RoomRadioService.ACTION_STATUS)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(statusReceiver, filter, RECEIVER_NOT_EXPORTED)
        else @Suppress("DEPRECATION") registerReceiver(statusReceiver, filter)
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onStop() {
        unregisterReceiver(statusReceiver)
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(STATE_SIMULATE_GAP, simulateGapSelected)
        outState.putBoolean(STATE_LOW_POWER, lowPowerSelected)
        outState.putString(STATE_EXPORT_SNAPSHOT, exportSnapshot)
        super.onSaveInstanceState(outState)
    }

    private fun render() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 48)
            setBackgroundColor(Color.rgb(246, 248, 252))
        }
        fun heading(title: String, size: Float = 18f) = TextView(this).apply {
            text = title
            textSize = size
            setTextColor(Color.rgb(24, 42, 68))
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 22, 0, 8)
        }
        fun note(textValue: String) = TextView(this).apply {
            text = textValue
            textSize = 14f
            setTextColor(Color.rgb(63, 76, 94))
            setPadding(0, 4, 0, 12)
        }
        layout.addView(heading("Roomify", 30f))
        layout.addView(note("Classroom BLE pilot · test only, not official attendance"))
        if (!setupComplete()) {
            layout.addView(heading("Before you begin"))
            layout.addView(note("Complete all requirements to use Roomify.\n\n" +
                "${if (permissionsGranted()) "✓" else "•"} Nearby devices, location and notifications\n" +
                "${if (bluetoothEnabled()) "✓" else "•"} Bluetooth enabled\n" +
                "${if (batteryExempt()) "✓" else "•"} Unrestricted battery use"))
            layout.addView(Button(this).apply {
                text = "Grant required permissions"
                setOnClickListener { requestPermissions(requiredPermissions(), REQUEST_PERMISSIONS) }
            })
            layout.addView(Button(this).apply {
                text = "Enable Bluetooth"
                setOnClickListener { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
            })
            layout.addView(Button(this).apply {
                text = "Allow unrestricted battery use"
                setOnClickListener {
                    startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                        .setData(Uri.parse("package:$packageName")))
                }
            })
        } else {
            layout.addView(heading("Start classroom pilot"))
            layout.addView(note("Students relay automatically. Student test packets include GPS; IDs are random and attendance is not recorded."))
            if (simulateGapSelected || lowPowerSelected) {
                layout.addView(note("Test settings active: " + listOfNotNull(
                    "simulated gap".takeIf { simulateGapSelected },
                    "ultra-low power".takeIf { lowPowerSelected },
                ).joinToString(", ")))
            }
            val simulateGap = CheckBox(this).apply {
                text = "Simulate professor–edge gap"
                isChecked = simulateGapSelected
                setOnCheckedChangeListener { _, checked -> simulateGapSelected = checked }
            }
            val lowPower = CheckBox(this).apply {
                text = "Request ultra-low BLE power"
                isChecked = lowPowerSelected
                setOnCheckedChangeListener { _, checked -> lowPowerSelected = checked }
            }
            layout.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                listOf(
                    "Start as lecturer" to RoomRadioService.ACTION_MESH_PROFESSOR,
                    "Join as student" to RoomRadioService.ACTION_MESH_STUDENT,
                ).forEach { (label, action) ->
                    addView(Button(this@MainActivity).apply {
                        text = label
                        setOnClickListener {
                            if (action == RoomRadioService.ACTION_MESH_STUDENT) {
                                AlertDialog.Builder(this@MainActivity)
                                    .setTitle("Share GPS for this pilot?")
                                    .setMessage("Your GPS coordinates and a random test ID will be broadcast over Bluetooth, forwarded by nearby phones and shown to the lecturer. Packets are not encrypted or securely authenticated. GPS can take time indoors. This is not official attendance.")
                                    .setNegativeButton("Cancel", null)
                                    .setPositiveButton("Share and join") { _, _ ->
                                        startRoomService(action, simulateGap.isChecked, lowPower.isChecked)
                                    }
                                    .show()
                            } else {
                                startRoomService(action, simulateGap.isChecked, lowPower.isChecked)
                            }
                        }
                    }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                }
            })
            layout.addView(Button(this).apply {
                text = "Stop session"
                setOnClickListener { startService(Intent(this@MainActivity, RoomRadioService::class.java).setAction(RoomRadioService.ACTION_STOP)) }
            })
            layout.addView(heading("Status"))
            (currentStatus.parent as? ViewGroup)?.removeView(currentStatus)
            currentStatus.text = SessionLog.latest() ?: "Ready to start."
            currentStatus.textSize = 15f
            currentStatus.setTextColor(Color.rgb(31, 46, 66))
            layout.addView(currentStatus)
            layout.addView(Button(this).apply {
                text = if (showAdvanced) "Hide test settings" else "Test settings"
                setOnClickListener { showAdvanced = !showAdvanced; render() }
            })
            val advanced = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            advanced.visibility = if (showAdvanced) View.VISIBLE else View.GONE
            advanced.addView(note("Options apply when a mesh session starts. Simulated gap is not a physical range test."))
            advanced.addView(simulateGap)
            advanced.addView(lowPower)
            advanced.addView(heading("Direct-only prototype"))
            advanced.addView(note("Uses location and an unverified local ID. Does not relay."))
            advanced.addView(Button(this).apply {
                text = "Lecturer · direct test"
                setOnClickListener { startRoomService(RoomRadioService.ACTION_START_PROFESSOR) }
            })
            advanced.addView(Button(this).apply {
                text = "Student · direct test"
                setOnClickListener { startRoomService(RoomRadioService.ACTION_START_STUDENT) }
            })
            advanced.addView(heading("Manual hop test · direct path filtered"))
            advanced.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                listOf(
                    "Professor" to RoomRadioService.ACTION_HOP_PROFESSOR,
                    "Relay" to RoomRadioService.ACTION_HOP_RELAY,
                    "Edge" to RoomRadioService.ACTION_HOP_EDGE,
                ).forEach { (label, action) ->
                    addView(Button(this@MainActivity).apply {
                        text = label
                        setOnClickListener { startRoomService(action) }
                    }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                }
            })
            layout.addView(advanced)
        }
        layout.addView(Button(this).apply {
            text = if (showLog) "Hide activity log" else "Activity log"
            setOnClickListener { showLog = !showLog; render() }
        })
        if (showLog) layout.addView(note("On this device only, until the app process ends. Logs may contain IDs and location; share carefully."))
        (output.parent as? ViewGroup)?.removeView(output)
        output.text = SessionLog.snapshot().ifEmpty { "No events yet." }
        output.visibility = if (showLog) View.VISIBLE else View.GONE
        output.setTextColor(Color.rgb(31, 46, 66))
        layout.addView(output)
        layout.addView(Button(this).apply {
            text = "Export log"
            visibility = if (showLog) View.VISIBLE else View.GONE
            setOnClickListener { confirmLogExport() }
        })
        layout.addView(Button(this).apply {
            text = "Clear log on this device"
            visibility = if (showLog) View.VISIBLE else View.GONE
            setOnClickListener { SessionLog.clear(); output.text = "No events yet." }
        })
        setContentView(ScrollView(this).apply { addView(layout) })
    }

    private fun confirmLogExport() {
        val snapshot = SessionLog.snapshot()
        if (snapshot.isEmpty()) {
            Toast.makeText(this, "There are no events to export.", Toast.LENGTH_LONG).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Export activity log?")
            .setMessage("Review the activity log first. It may include test IDs, timestamps and GPS coordinates. Choose where to save it; nothing is uploaded or shared automatically. If Google Drive is available in the picker, you can save there and then share it.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Choose destination") { _, _ ->
                exportSnapshot = "Roomify classroom pilot activity log\n" +
                    "Experimental diagnostic events; not an attendance record.\n\n$snapshot\n"
                val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TITLE, "roomify-log-$stamp.txt")
                }
                try {
                    @Suppress("DEPRECATION")
                    startActivityForResult(intent, REQUEST_EXPORT_LOG)
                } catch (error: android.content.ActivityNotFoundException) {
                    exportSnapshot = null
                    Toast.makeText(this, "No file picker is available.", Toast.LENGTH_LONG).show()
                }
            }
            .show()
    }

    @Deprecated("Android activity result callback")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_EXPORT_LOG) return
        val snapshot = exportSnapshot
        exportSnapshot = null
        if (resultCode != RESULT_OK) return
        val uri = data?.data
        if (uri == null || snapshot == null) {
            Toast.makeText(this, "Log could not be saved. Please try again.", Toast.LENGTH_LONG).show()
            return
        }
        try {
            val stream = contentResolver.openOutputStream(uri)
                ?: throw java.io.IOException("File provider did not open the destination")
            stream.bufferedWriter(Charsets.UTF_8).use { it.write(snapshot) }
            Toast.makeText(this, "Log saved. Share the file with your organiser.", Toast.LENGTH_LONG).show()
        } catch (error: Exception) {
            Toast.makeText(this, "Could not save log: ${error.localizedMessage ?: "file error"}", Toast.LENGTH_LONG).show()
        }
    }

    private fun startRoomService(action: String, simulateGap: Boolean = false, lowPower: Boolean = false) {
        if (!setupComplete()) {
            output.text = "Finish the mandatory setup first."
            return
        }
        startForegroundService(
            Intent(this, RoomRadioService::class.java).setAction(action)
                .putExtra(RoomRadioService.EXTRA_SIMULATE_GAP, simulateGap)
                .putExtra(RoomRadioService.EXTRA_LOW_POWER, lowPower)
        )
    }

    private fun requiredPermissions(): Array<String> = buildList {
        add(Manifest.permission.BLUETOOTH_SCAN)
        add(Manifest.permission.BLUETOOTH_ADVERTISE)
        add(Manifest.permission.BLUETOOTH_CONNECT)
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
    }.toTypedArray()

    private fun permissionsGranted(): Boolean = requiredPermissions().all {
        checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
    }

    private fun bluetoothEnabled(): Boolean = getSystemService(BluetoothManager::class.java).adapter.isEnabled

    private fun batteryExempt(): Boolean = getSystemService(PowerManager::class.java)
        .isIgnoringBatteryOptimizations(packageName)

    private fun setupComplete(): Boolean = permissionsGranted() && bluetoothEnabled() && batteryExempt()

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, results)
        if (requestCode == REQUEST_PERMISSIONS) render()
    }

    companion object {
        private const val REQUEST_PERMISSIONS = 9
        private const val REQUEST_EXPORT_LOG = 10
        private const val STATE_SIMULATE_GAP = "simulate_gap_selected"
        private const val STATE_LOW_POWER = "low_power_selected"
        private const val STATE_EXPORT_SNAPSHOT = "export_snapshot"
    }
}
