package com.elxecutor.roomify.pilot

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.util.Log
import java.util.UUID

/** One direct GATT connection per submission; no packet forwarding. */
@SuppressLint("MissingPermission")
internal class DirectRadio(
    private val context: Context,
    private val status: (String) -> Unit,
    private val accept: (String) -> Boolean,
    private val diagnostic: (DiagnosticsLog.Event, IntArray) -> Unit = { _, _ -> },
    private val diagnosticsEnabled: () -> Boolean = { false },
) {
    private val manager = context.getSystemService(BluetoothManager::class.java)
    private val adapter = manager.adapter
    private val handler = Handler(Looper.getMainLooper())
    private var server: BluetoothGattServer? = null
    private val coordinator: TransferCoordinator<ScanResult, BluetoothGatt> = TransferCoordinator(transport())
    private val transfer: TransferSession<BluetoothGatt> get() = coordinator.session
    private var advertising = false
    private var codedAdvertising: AdvertisingSetCallback? = null
    private var connectPhy = BluetoothDevice.PHY_LE_1M_MASK
    private val incoming = RecordReassembly()

    private fun say(message: String) { handler.post { status(message) } }

    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings) { say("Class open. Waiting for nearby students.") }
        override fun onStartFailure(errorCode: Int) { say("Could not advertise BLE ($errorCode).") }
    }

    private val serverCallback = object : BluetoothGattServerCallback() {
        override fun onServiceAdded(status: Int, service: BluetoothGattService) {
            if (status != BluetoothGatt.GATT_SUCCESS) { say("Could not open BLE service ($status)."); return }
            val advertiser = adapter.bluetoothLeAdvertiser
            if (advertiser == null) { say("This phone cannot advertise BLE."); return }
            val settings = AdvertiseSettings.Builder().setConnectable(true)
                .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH).build()
            val data = AdvertiseData.Builder().addServiceUuid(ParcelUuid(SERVICE)).build()
            advertising = true
            advertiser.startAdvertising(settings, data, advertiseCallback)
            startCodedAdvertising(advertiser, data)
        }

        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_DISCONNECTED) synchronized(incoming) { incoming.remove(device.address) }
        }

        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice, requestId: Int, characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean, responseNeeded: Boolean, offset: Int, value: ByteArray,
        ) {
            var result = BluetoothGatt.GATT_FAILURE
            if (characteristic.uuid == DATA && !preparedWrite && offset == 0 && value.isNotEmpty()) {
                synchronized(incoming) {
                    val key = device.address
                    when (value[0]) {
                        TransferFrames.START_FRAME -> {
                            incoming.start(key)
                            result = BluetoothGatt.GATT_SUCCESS
                        }
                        TransferFrames.DATA_FRAME -> {
                            if (incoming.append(key, value)) result = BluetoothGatt.GATT_SUCCESS
                        }
                        TransferFrames.FINAL_FRAME -> {
                            val bytes = incoming.complete(key)
                            if (bytes != null && accept(bytes.toString(Charsets.UTF_8))) result = BluetoothGatt.GATT_SUCCESS
                        }
                    }
                }
            }
            if (responseNeeded) server?.sendResponse(device, requestId, result, 0, null)
        }
    }

    private fun startCodedAdvertising(advertiser: BluetoothLeAdvertiser, data: AdvertiseData) {
        if (!adapter.isLeCodedPhySupported || !adapter.isLeExtendedAdvertisingSupported) return
        val callback = object : AdvertisingSetCallback() {
            override fun onAdvertisingSetStarted(set: AdvertisingSet?, txPower: Int, status: Int) {
                Log.i(TAG, "Coded advertising start status=$status")
            }
        }
        codedAdvertising = callback
        val parameters = AdvertisingSetParameters.Builder()
            .setLegacyMode(false)
            .setConnectable(true)
            .setPrimaryPhy(BluetoothDevice.PHY_LE_CODED)
            .setSecondaryPhy(BluetoothDevice.PHY_LE_CODED)
            .setInterval(AdvertisingSetParameters.INTERVAL_LOW)
            .setTxPowerLevel(AdvertisingSetParameters.TX_POWER_HIGH)
            .build()
        try {
            advertiser.startAdvertisingSet(parameters, data, null, null, null, callback)
        } catch (error: IllegalArgumentException) {
            codedAdvertising = null
            Log.w(TAG, "Coded advertising unavailable; using legacy advertising", error)
        } catch (error: IllegalStateException) {
            codedAdvertising = null
            Log.w(TAG, "Coded advertising could not start", error)
        }
    }

    fun open() {
        stop()
        val gattServer = manager.openGattServer(context, serverCallback)
        if (gattServer == null) { say("Could not open BLE server."); return }
        server = gattServer
        val service = BluetoothGattService(SERVICE, BluetoothGattService.SERVICE_TYPE_PRIMARY)
        service.addCharacteristic(BluetoothGattCharacteristic(DATA,
            BluetoothGattCharacteristic.PROPERTY_WRITE, BluetoothGattCharacteristic.PERMISSION_WRITE))
        if (!gattServer.addService(service)) say("Could not register BLE service.")
    }

    private fun transport(): TransferTransport<ScanResult, BluetoothGatt> = object : TransferTransport<ScanResult, BluetoothGatt> {
        override fun schedule(delay: Long, action: () -> Unit): () -> Unit {
            val runnable = Runnable(action)
            handler.postDelayed(runnable, delay)
            return { handler.removeCallbacks(runnable) }
        }

        override fun scan(found: (ScanResult) -> Unit, failed: (String) -> Unit): () -> Unit {
            diagnostic(DiagnosticsLog.Event.SCAN, intArrayOf())
            val scanner = adapter.bluetoothLeScanner
            if (scanner == null) {
                diagnostic(DiagnosticsLog.Event.SCANNER_UNAVAILABLE, intArrayOf())
                val runnable = Runnable { failed("Bluetooth scanning is unavailable.") }
                handler.post(runnable)
                return { handler.removeCallbacks(runnable) }
            }
            val callback = object : ScanCallback() {
                override fun onScanResult(callbackType: Int, result: ScanResult) { found(result) }
                override fun onScanFailed(errorCode: Int) {
                    diagnostic(DiagnosticsLog.Event.SCAN_FAILED, intArrayOf(errorCode))
                    failed("BLE scan failed ($errorCode).")
                }
            }
            val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            if (adapter.isLeCodedPhySupported && adapter.isLeExtendedAdvertisingSupported) {
                settings.setLegacy(false).setPhy(ScanSettings.PHY_LE_ALL_SUPPORTED)
            }
            scanner.startScan(listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(SERVICE)).build()),
                settings.build(), callback)
            return { scanner.stopScan(callback) }
        }

        override fun connect(peer: ScanResult, attempt: Int, maxAttempts: Int): BluetoothGatt? {
            diagnostic(DiagnosticsLog.Event.FOUND, intArrayOf(peer.rssi, peer.primaryPhy))
            diagnostic(DiagnosticsLog.Event.CONNECT, intArrayOf(attempt))
            connectPhy = if (peer.primaryPhy == BluetoothDevice.PHY_LE_CODED && adapter.isLeCodedPhySupported) {
                BluetoothDevice.PHY_LE_CODED_MASK
            } else BluetoothDevice.PHY_LE_1M_MASK
            Log.i(TAG, "Lecturer advertisement RSSI=${peer.rssi}, PHY=${peer.primaryPhy}")
            say("Lecturer found. Connecting directly ($attempt/$maxAttempts)…")
            val connection = peer.device.connectGatt(context, false, clientCallback, BluetoothDevice.TRANSPORT_LE, connectPhy, handler)
            diagnostic(DiagnosticsLog.Event.CONNECTION_START_RESULT, intArrayOf(if (connection != null) 1 else 0, connectPhy))
            return connection
        }

        override fun close(connection: BluetoothGatt) {
            connection.disconnect()
            connection.close()
        }

        @Suppress("DEPRECATION")
        override fun write(connection: BluetoothGatt, frame: ByteArray): Boolean {
            val characteristic = connection.getService(SERVICE)?.getCharacteristic(DATA)
            if (characteristic == null) {
                coordinator.fail("BLE service missing.")
                return true
            }
            characteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            characteristic.value = frame
            val started = connection.writeCharacteristic(characteristic)
            diagnostic(DiagnosticsLog.Event.WRITE_START, intArrayOf(frame[0].toInt(), frame.size, if (started) 1 else 0))
            return started
        }

        override fun status(message: String) {
            val reason = when {
                message.startsWith("Connection timed out") -> DiagnosticsLog.Event.FAILURE_CONNECTION_TIMEOUT
                message.startsWith("Transfer timed out") -> DiagnosticsLog.Event.FAILURE_TRANSFER_TIMEOUT
                message.startsWith("No confirmation") -> DiagnosticsLog.Event.FAILURE_TIMEOUT
                message.startsWith("BLE scan failed") || message.startsWith("Bluetooth scanning") -> DiagnosticsLog.Event.FAILURE_SCAN
                message.contains("service", ignoreCase = true) -> DiagnosticsLog.Event.FAILURE_SERVICE
                message.startsWith("Could not send") || message.startsWith("Check-in rejected") -> DiagnosticsLog.Event.FAILURE_WRITE
                else -> DiagnosticsLog.Event.FAILURE_OTHER
            }
            when {
                message == "Check-in received and saved by the lecturer." ->
                    diagnostic(DiagnosticsLog.Event.SUCCESS, intArrayOf())
                message.endsWith("Retrying…") -> {
                    diagnostic(reason, intArrayOf())
                    diagnostic(DiagnosticsLog.Event.RETRY, intArrayOf())
                }
                message != "Looking for a nearby lecturer…" -> {
                    diagnostic(reason, intArrayOf())
                    diagnostic(DiagnosticsLog.Event.FAILURE, intArrayOf())
                }
            }
            say(message)
        }
    }

    private val clientCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (!transfer.isCurrent(gatt)) return
            if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                coordinator.onConnected(gatt)
                diagnostic(DiagnosticsLog.Event.CONNECTED, intArrayOf())
                say("Connected. Preparing check-in…")
                if (diagnosticsEnabled()) {
                    diagnostic(DiagnosticsLog.Event.PHY_READ_REQUEST, intArrayOf())
                    gatt.readPhy()
                }
                if (adapter.isLeCodedPhySupported) {
                    val preferred = if (transfer.attempts == 1 || connectPhy == BluetoothDevice.PHY_LE_CODED_MASK) {
                        BluetoothDevice.PHY_LE_CODED_MASK
                    } else BluetoothDevice.PHY_LE_1M_MASK
                    diagnostic(DiagnosticsLog.Event.PHY_REQUEST, intArrayOf(preferred, preferred, BluetoothDevice.PHY_OPTION_S8))
                    gatt.setPreferredPhy(preferred, preferred, BluetoothDevice.PHY_OPTION_S8)
                }
                val started = gatt.discoverServices()
                diagnostic(DiagnosticsLog.Event.SERVICE_START, intArrayOf(if (started) 1 else 0))
                if (!started) coordinator.retry("Could not discover lecturer service")
            } else if (status != BluetoothGatt.GATT_SUCCESS || newState == BluetoothProfile.STATE_DISCONNECTED) {
                diagnostic(DiagnosticsLog.Event.DISCONNECTED, intArrayOf(status))
                coordinator.retry("Disconnected before confirmation (BLE $status)")
            }
        }
        override fun onPhyUpdate(gatt: BluetoothGatt, txPhy: Int, rxPhy: Int, status: Int) {
            if (gatt === transfer.connection) {
                diagnostic(DiagnosticsLog.Event.PHY, intArrayOf(txPhy, rxPhy, status))
                Log.i(TAG, "Connection PHY tx=$txPhy rx=$rxPhy status=$status")
            }
        }
        override fun onPhyRead(gatt: BluetoothGatt, txPhy: Int, rxPhy: Int, status: Int) {
            if (transfer.isCurrent(gatt)) diagnostic(DiagnosticsLog.Event.PHY_READ, intArrayOf(txPhy, rxPhy, status))
        }
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (!transfer.isCurrent(gatt)) return
            diagnostic(DiagnosticsLog.Event.SERVICE_RESULT, intArrayOf(status, if (gatt.getService(SERVICE)?.getCharacteristic(DATA) != null) 1 else 0))
            if (status != BluetoothGatt.GATT_SUCCESS || gatt.getService(SERVICE)?.getCharacteristic(DATA) == null) {
                coordinator.retry("Lecturer service unavailable"); return
            }
            val started = gatt.requestMtu(247)
            diagnostic(DiagnosticsLog.Event.MTU_REQUEST, intArrayOf(247, if (started) 1 else 0))
            if (!started) { transfer.setMtu(TransferFrames.MIN_MTU); coordinator.sendNext(gatt) }
        }
        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            if (!transfer.isCurrent(gatt) || transfer.offset != -1) return
            diagnostic(DiagnosticsLog.Event.MTU_RESULT, intArrayOf(mtu, status))
            transfer.setMtu(if (status == BluetoothGatt.GATT_SUCCESS) mtu else TransferFrames.MIN_MTU)
            coordinator.sendNext(gatt)
        }
        override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            if (!transfer.isCurrent(gatt) || characteristic.uuid != DATA) return
            diagnostic(DiagnosticsLog.Event.WRITE_RESULT, intArrayOf(status))
            coordinator.onWrite(gatt, status == BluetoothGatt.GATT_SUCCESS)
        }
    }

    fun send(record: Record) {
        stop()
        val bytes = record.json().toByteArray(Charsets.UTF_8)
        coordinator.start(bytes)
    }

    fun stop() {
        coordinator.stop()
        if (advertising) adapter.bluetoothLeAdvertiser?.stopAdvertising(advertiseCallback)
        codedAdvertising?.let { adapter.bluetoothLeAdvertiser?.stopAdvertisingSet(it) }
        codedAdvertising = null
        advertising = false
        server?.close()
        server = null
        synchronized(incoming) { incoming.clear() }
    }

    companion object {
        // Different UUIDs isolate this location-free protocol from older APKs.
        private val SERVICE = UUID.fromString("b08f0003-8dd2-4b2a-983c-cdcb39e61a00")
        private val DATA = UUID.fromString("b08f0004-8dd2-4b2a-983c-cdcb39e61a00")
        private const val TAG = "RoomifyDirectBle"
    }
}
