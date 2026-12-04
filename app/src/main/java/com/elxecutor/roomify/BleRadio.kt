package com.elxecutor.roomify

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import android.util.Log

class BleRadio(context: Context) {
    enum class Profile { ATTENDANCE, HOP_TEST, AUTOMATIC_MESH_TEST }

    private val adapter = context.getSystemService(BluetoothManager::class.java).adapter
    private var scanCallback: ScanCallback? = null
    var onError: (String) -> Unit = {}
    private var rawResultCount = 0
    private var matchedResultCount = 0

    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings) {
            Log.i(TAG, "advertising started (Android power setting ${settingsInEffect.txPowerLevel}; not a dBm measurement)")
        }

        override fun onStartFailure(errorCode: Int) {
            Log.e(TAG, "advertising failed: $errorCode")
            onError("Advertising failed: $errorCode")
        }
    }

    data class Received(val kind: Protocol.Kind, val packet: Protocol.Packet, val rssi: Int)

    @SuppressLint("MissingPermission")
    fun advertise(
        kind: Protocol.Kind,
        packet: Protocol.Packet,
        profile: Profile = Profile.ATTENDANCE,
        lowPowerTest: Boolean = false,
    ) {
        require(!lowPowerTest || profile == Profile.AUTOMATIC_MESH_TEST)
        val advertiser = adapter.bluetoothLeAdvertiser ?: run {
            onError("This phone cannot advertise BLE")
            return
        }
        advertiser.stopAdvertising(advertiseCallback)
        val payload = Protocol.encode(packet)
        Log.i(TAG, "advertise kind=$kind bytes=${payload.size}")
        val data = AdvertiseData.Builder().setIncludeDeviceName(false)
            .addServiceData(serviceUuid(profile, kind), payload).build()
        advertiser.startAdvertising(AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setTxPowerLevel(
                if (lowPowerTest) AdvertiseSettings.ADVERTISE_TX_POWER_ULTRA_LOW
                else AdvertiseSettings.ADVERTISE_TX_POWER_HIGH
            )
            .setConnectable(false).build(), data, advertiseCallback)
    }

    @SuppressLint("MissingPermission")
    fun stopAdvertising() { adapter.bluetoothLeAdvertiser?.stopAdvertising(advertiseCallback) }

    @SuppressLint("MissingPermission")
    fun startScan(profile: Profile = Profile.ATTENDANCE, onPacket: (Received) -> Unit) {
        val scanner = adapter.bluetoothLeScanner ?: run { onError("Bluetooth scanning is unavailable"); return }
        stopScan()
        rawResultCount = 0
        matchedResultCount = 0
        scanCallback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                rawResultCount++
                if (rawResultCount <= 5) {
                    val uuids = result.scanRecord?.serviceData?.keys?.joinToString() ?: "none"
                    Log.i(TAG, "raw scan #$rawResultCount rssi=${result.rssi} serviceData=$uuids")
                }
                val record = result.scanRecord ?: return
                Protocol.Kind.entries.forEach { kind ->
                    val bytes = record.getServiceData(serviceUuid(profile, kind)) ?: return@forEach
                    val decoded = Protocol.decode(bytes)
                    if (matchedResultCount++ < 5) {
                        Log.i(TAG, "matched $kind decoded=${decoded != null} rssi=${result.rssi}")
                    }
                    decoded?.let { onPacket(Received(kind, it, result.rssi)) }
                }
            }

            override fun onScanFailed(errorCode: Int) {
                Log.e(TAG, "scan failed: $errorCode")
                onError("Scanning failed: $errorCode")
            }
        }
        // Diagnostic: no hardware filter, so we can see whether the radio receives
        // Roomify service data at all. Add ScanFilters back once delivery is proven.
        Log.i(TAG, "scan started, unfiltered")
        scanner.startScan(emptyList(), ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), scanCallback)
    }

    @SuppressLint("MissingPermission")
    fun stopScan() { scanCallback?.let { adapter.bluetoothLeScanner?.stopScan(it) }; scanCallback = null }

    companion object {
        private const val TAG = "RoomifyBle"
        private val hopTestUuids = testUuids(0xff10)
        private val automaticMeshTestUuids = testUuids(0xff20)

        private fun serviceUuid(profile: Profile, kind: Protocol.Kind): ParcelUuid {
            return when (profile) {
                Profile.ATTENDANCE -> kind.uuid
                Profile.HOP_TEST -> hopTestUuids.getValue(kind)
                Profile.AUTOMATIC_MESH_TEST -> automaticMeshTestUuids.getValue(kind)
            }
        }

        private fun testUuids(base: Int): Map<Protocol.Kind, ParcelUuid> =
            Protocol.Kind.entries.associateWith { kind ->
                val offset = when (kind) {
                    Protocol.Kind.ATTENDANCE -> 0
                    Protocol.Kind.RANK -> 1
                    Protocol.Kind.RECEIPT -> 2
                }
                ParcelUuid.fromString("0000${(base + offset).toString(16)}-0000-1000-8000-00805f9b34fb")
            }
    }
}
