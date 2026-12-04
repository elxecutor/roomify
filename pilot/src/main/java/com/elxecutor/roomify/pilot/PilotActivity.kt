package com.elxecutor.roomify.pilot

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class PilotActivity : Activity() {
    private lateinit var radio: DirectRadio
    private lateinit var status: TextView
    private lateinit var classInput: EditText
    private lateinit var matricInput: EditText
    private var pendingStudentCheckIn = false
    @Volatile private var activeClass: String? = null
    private val prefs by lazy { getSharedPreferences("pilot", Context.MODE_PRIVATE) }
    private val diagnostics by lazy {
        DiagnosticsLog(
            load = { prefs.getString("diagnostic_events", "").orEmpty() },
            save = { prefs.edit().putString("diagnostic_events", it).apply() },
            clock = SystemClock::elapsedRealtime,
        )
    }
    private val recordStore by lazy {
        RecordStore(object : RecordStorage {
            override fun load(classId: String): List<Record?>? = runCatching {
                val stored = JSONArray(prefs.getString("records_$classId", "[]"))
                (0 until stored.length()).map { index ->
                    stored.optJSONObject(index)?.let { Record.parse(it.toString()) }
                }
            }.getOrNull()

            override fun commit(classId: String, record: Record): Boolean {
                val key = "records_$classId"
                val stored = runCatching { JSONArray(prefs.getString(key, "[]")) }.getOrElse { return false }
                stored.put(JSONObject(record.json()))
                return prefs.edit().putString(key, stored.toString()).commit()
            }
        })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingStudentCheckIn = savedInstanceState?.getBoolean(STATE_PENDING_CHECK_IN) ?: false
        radio = DirectRadio(this, ::showStatus, ::saveRecord,
            diagnostic = { event, values ->
                if (!BuildConfig.IS_LECTURER && prefs.getBoolean("diagnostics_enabled", false)) {
                    diagnostics.record(event, *values)
                }
            },
            diagnosticsEnabled = { !BuildConfig.IS_LECTURER && prefs.getBoolean("diagnostics_enabled", false) },
        )
        render()
    }

    override fun onResume() {
        super.onResume()
        if (BuildConfig.IS_LECTURER && ::status.isInitialized) showStatus("Ready. Keep this app open during the test.")
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(STATE_PENDING_CHECK_IN, pendingStudentCheckIn)
        super.onSaveInstanceState(outState)
    }

    private fun render() {
        if (!BuildConfig.IS_LECTURER) {
            renderStudent()
            return
        }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 32, 32, 32) }
        fun text(value: String, size: Float = 16f): TextView = TextView(this).apply {
            text = value; textSize = size; setPadding(0, 12, 0, 12)
        }
        fun button(label: String, action: () -> Unit) = Button(this).apply {
            this.text = label; setOnClickListener { action() }
        }
        root.addView(text(if (BuildConfig.IS_LECTURER) "Roomify Lecturer" else "Roomify Student", 26f))
        root.addView(text("BLE pilot. Keep the app open during check-in. Not official attendance."))
        root.addView(text("This prototype does not verify identity or protect data against nearby observers."))
        classInput = EditText(this).apply { hint = "Class ID, e.g. EEG401"; setSingleLine(); setText(prefs.getString("class", "")) }
        root.addView(classInput)
        matricInput = EditText(this).apply { hint = "Matric number, e.g. EEG/2022/010"; setSingleLine(); setText(prefs.getString("matric", "")) }
        if (!BuildConfig.IS_LECTURER) root.addView(matricInput)
        root.addView(button("Grant required permissions") { requestPermissions(requiredPermissions(), PERMISSION_REQUEST) })
        root.addView(button("Bluetooth settings") { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) })
        root.addView(button("Allow unrestricted battery use") {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).setData(Uri.parse("package:$packageName")))
        })
        if (BuildConfig.IS_LECTURER) {
            root.addView(button("Open class") { openClass() })
            root.addView(button("View saved records") { showRecords() })
            root.addView(button("Export records") { exportRecords() })
        } else {
            root.addView(button("Send check-in") { confirmCheckIn() })
        }
        root.addView(button("Stop") { activeClass = null; radio.stop(); showStatus("Stopped.") })
        status = text("Ready.", 16f)
        root.addView(status)
        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun renderStudent() {
        val geist = runCatching { Typeface.createFromAsset(assets, "geist.ttf") }
            .getOrDefault(Typeface.create("sans-serif", Typeface.NORMAL))
        val bold = Typeface.create(geist, Typeface.BOLD)
        val ink = Color.rgb(10, 10, 10)
        val muted = Color.rgb(102, 102, 102)
        val border = Color.rgb(226, 226, 226)
        window.statusBarColor = Color.WHITE
        window.navigationBarColor = Color.WHITE
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR

        fun shape(fill: Int, stroke: Int = Color.TRANSPARENT, radius: Int = 8) = GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radius).toFloat()
            if (stroke != Color.TRANSPARENT) setStroke(dp(1), stroke)
        }
        fun label(value: String, size: Float, color: Int = ink, strong: Boolean = false) = TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            typeface = if (strong) bold else geist
            setLineSpacing(dp(2).toFloat(), 1f)
        }
        fun gap(height: Int) = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(1, dp(height))
        }
        fun action(value: String, primary: Boolean = false, onClick: () -> Unit): Button = Button(this).apply {
            text = value
            isAllCaps = false
            textSize = 14f
            typeface = bold
            setTextColor(if (primary) Color.WHITE else ink)
            background = shape(if (primary) ink else Color.WHITE, if (primary) ink else border)
            elevation = 0f
            stateListAnimator = null
            minHeight = dp(48)
            minimumHeight = dp(48)
            setPadding(dp(16), 0, dp(16), 0)
            setOnClickListener { onClick() }
        }
        fun input(placeholder: String, saved: String) = EditText(this).apply {
            hint = placeholder
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            setText(saved)
            textSize = 15f
            typeface = geist
            setTextColor(ink)
            setHintTextColor(Color.rgb(150, 150, 150))
            background = shape(Color.WHITE, border)
            setPadding(dp(14), 0, dp(14), 0)
            minHeight = dp(52)
        }
        fun addFull(parent: LinearLayout, child: View) {
            parent.addView(child, LinearLayout.LayoutParams(-1, -2))
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(24), dp(24), dp(36))
            setBackgroundColor(Color.WHITE)
        }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val mark = label("R", 14f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            background = shape(ink, radius = 8)
            contentDescription = "Roomify"
        }
        header.addView(mark, LinearLayout.LayoutParams(dp(34), dp(34)))
        header.addView(gap(1).apply { layoutParams = LinearLayout.LayoutParams(dp(10), 1) })
        header.addView(label("roomify", 17f, ink, true), LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(label("STUDENT", 11f, muted, true))
        val menu = TextView(this).apply {
            text = "⋯"
            textSize = 24f
            typeface = geist
            setTextColor(ink)
            gravity = Gravity.CENTER
            contentDescription = "Diagnostics menu"
            isClickable = true
            isFocusable = true
            val selectable = android.util.TypedValue()
            if (theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, selectable, true)) {
                setBackgroundResource(selectable.resourceId)
            }
        }
        menu.setOnClickListener { showDiagnosticsMenu(menu) }
        header.addView(menu, LinearLayout.LayoutParams(dp(48), dp(48)))
        addFull(root, header)
        root.addView(gap(34))
        addFull(root, label("Class check-in", 28f, ink, true))
        root.addView(gap(8))
        addFull(root, label("Enter your details and stay near your lecturer to check in.", 15f, muted))
        root.addView(gap(24))

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            background = shape(Color.WHITE, border, 12)
        }
        addFull(card, label("Class ID", 13f, ink, true))
        card.addView(gap(8))
        classInput = input("e.g. EEE450", prefs.getString("class", "") ?: "").apply {
            contentDescription = "Class ID"
        }
        addFull(card, classInput)
        card.addView(gap(18))
        addFull(card, label("Matric number", 13f, ink, true))
        card.addView(gap(8))
        matricInput = input("e.g. EEG/2022/010", prefs.getString("matric", "") ?: "").apply {
            contentDescription = "Matric number"
        }
        addFull(card, matricInput)
        card.addView(gap(20))
        addFull(card, action("Send check-in", primary = true) { confirmCheckIn() })
        addFull(root, card)
        root.addView(gap(20))
        addFull(root, label("Activity", 14f, ink, true))
        root.addView(gap(8))
        status = label("Ready to check in.", 14f, muted).apply {
            background = shape(Color.rgb(250, 250, 250), border)
            setPadding(dp(14), dp(14), dp(14), dp(14))
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        addFull(root, status)
        root.addView(gap(12))
        addFull(root, action("Stop current attempt") {
            if (prefs.getBoolean("diagnostics_enabled", false)) diagnostics.record(DiagnosticsLog.Event.STOPPED)
            radio.stop(); showStatus("Stopped.")
        })
        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(root)
        })
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != PERMISSION_REQUEST || !pendingStudentCheckIn || BuildConfig.IS_LECTURER) return
        if (requiredPermissions().all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) {
            continueStudentSetup()
        } else {
            pendingStudentCheckIn = false
            showStatus("Nearby-device permissions are required. You can change them in app settings.")
            AlertDialog.Builder(this).setTitle("Nearby devices required")
                .setMessage("Allow the nearby-device permissions in Android settings to use Bluetooth check-in.")
                .setNegativeButton("Not now", null)
                .setPositiveButton("Open settings") { _, _ ->
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(Uri.parse("package:$packageName")))
                }.show()
        }
    }

    @Deprecated("Android activity result callback")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (BuildConfig.IS_LECTURER || !pendingStudentCheckIn) return
        when (requestCode) {
            REQUEST_ENABLE_BLUETOOTH -> {
                if (resultCode != RESULT_OK || getSystemService(BluetoothManager::class.java).adapter?.isEnabled != true) {
                    pendingStudentCheckIn = false
                    showStatus("Bluetooth must be enabled to check in.")
                } else continueStudentSetup()
            }
            REQUEST_BATTERY_EXEMPTION -> {
                if (!getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)) {
                    pendingStudentCheckIn = false
                    showStatus("Unrestricted battery use is required to check in.")
                } else continueStudentSetup()
            }
        }
    }

    private fun continueStudentSetup() {
        if (!pendingStudentCheckIn) return
        if (!requiredPermissions().all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) {
            requestPermissions(requiredPermissions(), PERMISSION_REQUEST)
            return
        }
        val adapter = getSystemService(BluetoothManager::class.java).adapter
        if (adapter == null) {
            pendingStudentCheckIn = false
            showStatus("Bluetooth is unavailable on this phone.")
            return
        }
        try {
            if (!adapter.isEnabled) {
                @Suppress("DEPRECATION")
                startActivityForResult(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), REQUEST_ENABLE_BLUETOOTH)
                return
            }
            if (!getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)) {
                @Suppress("DEPRECATION")
                startActivityForResult(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                        .setData(Uri.parse("package:$packageName")),
                    REQUEST_BATTERY_EXEMPTION,
                )
                return
            }
        } catch (error: Exception) {
            pendingStudentCheckIn = false
            showStatus("Could not open Android setup: ${error.localizedMessage}")
            return
        }
        pendingStudentCheckIn = false
        confirmCheckIn()
    }

    private fun requiredPermissions(): Array<String> = arrayOf(
        Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT,
        Manifest.permission.BLUETOOTH_ADVERTISE,
    )

    private fun ready(): Boolean {
        if (!requiredPermissions().all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) {
            showStatus("Grant all required permissions first."); return false
        }
        if (!getSystemService(BluetoothManager::class.java).adapter.isEnabled) {
            showStatus("Enable Bluetooth first."); return false
        }
        if (!getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)) {
            showStatus("Allow unrestricted battery use first."); return false
        }
        return true
    }

    private fun selectedClass(): String? {
        val value = Record.classId(classInput.text.toString())
        if (!Record.validClass(value)) {
            showStatus("Class ID must be 1–24 letters, digits, underscores or hyphens."); return null
        }
        return value
    }

    private fun openClass() {
        if (!ready()) return
        val id = selectedClass() ?: return
        prefs.edit().putString("class", id).apply()
        activeClass = id
        showStatus("Opening class $id…")
        radio.open()
    }

    private fun confirmCheckIn() {
        if (!BuildConfig.IS_LECTURER) {
            if (!requiredPermissions().all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED } ||
                getSystemService(BluetoothManager::class.java).adapter?.isEnabled != true ||
                !getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)) {
                pendingStudentCheckIn = true
                continueStudentSetup()
                return
            }
        } else if (!ready()) return
        val classId = selectedClass() ?: return
        val matric = Record.matric(matricInput.text.toString())
        if (!Record.validMatric(matric)) { showStatus("Enter a matric number like EEG/2022/010."); return }
        AlertDialog.Builder(this).setTitle("Send check-in?")
            .setMessage("Your matric number, timestamp, class ID and generated app ID will be sent directly to the lecturer over Bluetooth. No location is collected. This prototype is not encrypted or authenticated. Only participate if you agree.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Agree and send") { _, _ -> sendCheckIn(classId, matric) }.show()
    }

    private fun sendCheckIn(classId: String, matric: String) {
        val device = prefs.getString("device", null) ?: UUID.randomUUID().toString().replace("-", "")
            .also { prefs.edit().putString("device", it).commit() }
        prefs.edit().putString("class", classId).putString("matric", matric).apply()
        if (prefs.getBoolean("diagnostics_enabled", false)) diagnostics.record(DiagnosticsLog.Event.START)
        radio.send(Record(matric, classId, device, System.currentTimeMillis()))
    }

    private fun showDiagnosticsMenu(anchor: View) {
        PopupMenu(this, anchor).apply {
            val enabled = prefs.getBoolean("diagnostics_enabled", false)
            menu.add(if (enabled) "Stop diagnostics" else "Enable diagnostics").setOnMenuItemClickListener {
                if (enabled) {
                    prefs.edit().putBoolean("diagnostics_enabled", false).apply()
                    showStatus("Diagnostics stopped.")
                } else {
                    AlertDialog.Builder(this@PilotActivity).setTitle("Enable diagnostics?")
                        .setMessage("Roomify will save up to 500 BLE test events on this phone, including signal, connection outcomes, phone model and Android version in the share preview. Matric number, class ID, app ID and location are not included. You choose whether to share. Disable or clear diagnostics at any time.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Enable") { _, _ ->
                            prefs.edit().putBoolean("diagnostics_enabled", true).apply()
                            showStatus("Diagnostics enabled for future check-ins.")
                        }.show()
                }
                true
            }
            menu.add("Preview and share diagnostics").setOnMenuItemClickListener {
                previewDiagnostics(); true
            }
            menu.add("Clear diagnostics").setOnMenuItemClickListener {
                AlertDialog.Builder(this@PilotActivity).setTitle("Clear diagnostic events?")
                    .setMessage("This removes the saved diagnostic events from this phone.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Clear") { _, _ -> diagnostics.clear(); showStatus("Diagnostics cleared.") }
                    .show()
                true
            }
            show()
        }
    }

    private fun previewDiagnostics() {
        val events = prefs.getString("diagnostic_events", "").orEmpty()
        val capabilities = if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED) {
            runCatching {
                val adapter = getSystemService(BluetoothManager::class.java).adapter
                if (adapter == null) "Bluetooth adapter: unavailable"
                else "Bluetooth enabled: ${adapter.isEnabled}\n" +
                    "LE Coded supported: ${adapter.isLeCodedPhySupported}\n" +
                    "LE 2M supported: ${adapter.isLe2MPhySupported}\n" +
                    "Extended advertising supported: ${adapter.isLeExtendedAdvertisingSupported}"
            }.getOrDefault("Bluetooth capabilities: unavailable")
        } else "Bluetooth capabilities: unavailable (Nearby devices permission not granted)"
        val report = "Roomify student diagnostics\n" +
            "Phone: ${Build.MANUFACTURER} ${Build.MODEL}\n" +
            "Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n" +
            "App: ${BuildConfig.VERSION_NAME}\n" +
            "$capabilities\n" +
            "Events: elapsed milliseconds since START (times reset each check-in). " +
            "FOUND = RSSI dBm, advertising primary PHY; CONNECT = attempt; " +
            "CONNECTION_START_RESULT = started (1/0), requested PHY mask; " +
            "DISCONNECTED/SCAN_FAILED = Android status; PHY and PHY_READ = tx PHY, rx PHY, status; " +
            "PHY_REQUEST = tx mask, rx mask, option; SERVICE_START = started (1/0); " +
            "SERVICE_RESULT = status, channel found (1/0); MTU_REQUEST = requested, started (1/0); " +
            "MTU_RESULT = MTU, status; WRITE_START = frame type, byte count, started (1/0); " +
            "WRITE_RESULT = status. PHY values: 1=1M, 2=2M, 3=Coded; masks differ. " +
            "No PHY_READ or PHY event means no reading was recorded, not that a mode is unsupported.\n\n" +
            events.ifBlank { "No diagnostic events recorded." }
        AlertDialog.Builder(this).setTitle("Preview diagnostics")
            .setMessage(report)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Share") { _, _ ->
                val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_SUBJECT, "Roomify student diagnostics")
                    .putExtra(Intent.EXTRA_TEXT, report)
                startActivity(Intent.createChooser(send, "Share diagnostics"))
            }.show()
    }

    @Synchronized private fun saveRecord(payload: String): Boolean {
        val record = Record.parse(payload) ?: return false
        val result = recordStore.save(activeClass, record)
        if (result is SaveResult.Saved) {
            showStatus("Saved check-in: ${result.record.matric} (class ${result.record.classId}).")
        }
        return result.acknowledged
    }

    private fun showRecords() {
        val id = selectedClass() ?: return
        val records = prefs.getString("records_$id", "[]") ?: "[]"
        AlertDialog.Builder(this).setTitle("Saved records · $id")
            .setMessage(records).setPositiveButton("Close", null).show()
    }

    private fun exportRecords() {
        val id = selectedClass() ?: return
        val records = prefs.getString("records_$id", "[]") ?: "[]"
        AlertDialog.Builder(this).setTitle("Share records?")
            .setMessage("These records include matric numbers and device IDs. Older records may also include location coordinates. Share only with authorised people.")
            .setNegativeButton("Cancel", null).setPositiveButton("Choose app") { _, _ ->
                val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_SUBJECT, "Roomify pilot records $id")
                    .putExtra(Intent.EXTRA_TEXT, records)
                startActivity(Intent.createChooser(send, "Share pilot records"))
            }.show()
    }

    private fun showStatus(message: String) { runOnUiThread { if (::status.isInitialized) status.text = message } }

    override fun onDestroy() {
        radio.stop()
        super.onDestroy()
    }

    companion object {
        private const val PERMISSION_REQUEST = 9
        private const val REQUEST_ENABLE_BLUETOOTH = 10
        private const val REQUEST_BATTERY_EXEMPTION = 11
        private const val STATE_PENDING_CHECK_IN = "pending_student_check_in"
    }
}
