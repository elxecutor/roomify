@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package roomify

import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.CoreBluetooth.*
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSTimer
import platform.Foundation.create
import platform.darwin.NSObject
import platform.posix.memcpy

private val serviceUuid = CBUUID.UUIDWithString(SERVICE_ID)
private val dataUuid = CBUUID.UUIDWithString(DATA_ID)

internal fun ByteArray.toData(): NSData = usePinned {
    NSData.create(bytes = it.addressOf(0), length = size.toULong())
}

internal fun NSData.toBytes(): ByteArray = ByteArray(length.toInt()).also { result ->
    if (result.isNotEmpty()) result.usePinned { memcpy(it.addressOf(0), bytes, length) }
}

internal class StudentBluetooth(private val status: (String) -> Unit) :
    NSObject(), CBCentralManagerDelegateProtocol, CBPeripheralDelegateProtocol {
    private val manager by lazy { CBCentralManager(delegate = this, queue = null) }
    private var peer: CBPeripheral? = null
    private var characteristic: CBCharacteristic? = null
    private var payload: ByteArray? = null
    private var timeout: NSTimer? = null
    private var offset = -1
    private var finishing = false

    fun send(record: CheckIn) {
        if (payload != null) return
        payload = record.encode()
        offset = -1
        finishing = false
        status("Looking for a nearby lecturer…")
        timeout = NSTimer.scheduledTimerWithTimeInterval(45.0, repeats = false) {
            finish("No confirmation. Move closer and try again.")
        }
        scanIfReady(manager)
    }

    fun stop() {
        if (payload == null) return
        payload = null
        timeout?.invalidate()
        timeout = null
        if (manager.state == CBManagerStatePoweredOn) {
            manager.stopScan()
            peer?.let(manager::cancelPeripheralConnection)
        }
        peer = null
        characteristic = null
    }

    private fun finish(message: String) {
        stop()
        status(message)
    }

    private fun scanIfReady(central: CBCentralManager) {
        if (payload == null) return
        when (central.state) {
            CBManagerStatePoweredOn -> if (peer == null && !central.isScanning) {
                central.scanForPeripheralsWithServices(listOf(serviceUuid), options = null)
            }
            CBManagerStatePoweredOff -> finish("Turn on Bluetooth and try again.")
            CBManagerStateUnauthorized -> finish("Allow Bluetooth for Roomify in Settings.")
            CBManagerStateUnsupported -> finish("Bluetooth LE is unavailable on this device.")
            else -> Unit
        }
    }

    override fun centralManagerDidUpdateState(central: CBCentralManager) = scanIfReady(central)

    override fun centralManager(
        central: CBCentralManager, didDiscoverPeripheral: CBPeripheral,
        advertisementData: Map<Any?, *>, RSSI: platform.Foundation.NSNumber,
    ) {
        if (payload == null || peer != null) return
        central.stopScan()
        peer = didDiscoverPeripheral
        didDiscoverPeripheral.delegate = this
        status("Lecturer found. Connecting directly…")
        central.connectPeripheral(didDiscoverPeripheral, options = null)
    }

    override fun centralManager(central: CBCentralManager, didConnectPeripheral: CBPeripheral) {
        if (didConnectPeripheral == peer) didConnectPeripheral.discoverServices(listOf(serviceUuid))
    }

    @ObjCSignatureOverride
    override fun centralManager(
        central: CBCentralManager, didFailToConnectPeripheral: CBPeripheral, error: NSError?,
    ) {
        if (didFailToConnectPeripheral == peer) finish("Could not connect. Move closer and try again.")
    }

    @ObjCSignatureOverride
    override fun centralManager(
        central: CBCentralManager, didDisconnectPeripheral: CBPeripheral, error: NSError?,
    ) {
        if (didDisconnectPeripheral == peer) finish("Disconnected before confirmation. Try again.")
    }

    override fun peripheral(peripheral: CBPeripheral, didDiscoverServices: NSError?) {
        if (peripheral != peer) return
        val service = peripheral.services?.filterIsInstance<CBService>()?.firstOrNull { it.UUID == serviceUuid }
        if (didDiscoverServices != null || service == null) {
            finish("Lecturer service unavailable.")
            return
        }
        peripheral.discoverCharacteristics(listOf(dataUuid), forService = service)
    }

    @ObjCSignatureOverride
    override fun peripheral(peripheral: CBPeripheral, didDiscoverCharacteristicsForService: CBService, error: NSError?) {
        if (peripheral != peer) return
        characteristic = didDiscoverCharacteristicsForService.characteristics
            ?.filterIsInstance<CBCharacteristic>()?.firstOrNull { it.UUID == dataUuid }
        if (error != null || characteristic == null) {
            finish("Lecturer check-in channel unavailable.")
            return
        }
        status("Sending check-in…")
        writeNext(peripheral)
    }

    @ObjCSignatureOverride
    override fun peripheral(peripheral: CBPeripheral, didWriteValueForCharacteristic: CBCharacteristic, error: NSError?) {
        if (peripheral != peer || characteristic != didWriteValueForCharacteristic) return
        when {
            error != null -> finish("Check-in not confirmed. Check the class ID and try again.")
            finishing -> finish("Check-in received and saved by the lecturer.")
            else -> writeNext(peripheral)
        }
    }

    private fun writeNext(peripheral: CBPeripheral) {
        val bytes = payload ?: return
        val channel = characteristic ?: return
        val packet = when {
            offset == -1 -> {
                offset = 0
                byteArrayOf(0)
            }
            offset < bytes.size -> {
                // Fit the default ATT MTU, including the one-byte frame type.
                val end = minOf(offset + 19, bytes.size)
                val chunk = byteArrayOf(1) + bytes.copyOfRange(offset, end)
                offset = end
                chunk
            }
            else -> {
                finishing = true
                byteArrayOf(2)
            }
        }
        peripheral.writeValue(packet.toData(), forCharacteristic = channel, type = CBCharacteristicWriteWithResponse)
    }
}

internal class LecturerBluetooth(
    private val status: (String) -> Unit,
    private val save: (CheckIn) -> Boolean,
) : NSObject(), CBPeripheralManagerDelegateProtocol {
    private val manager by lazy { CBPeripheralManager(delegate = this, queue = null) }
    private var classId: String? = null
    private var service: CBMutableService? = null
    private val incoming = mutableMapOf<String, ByteArray>()

    fun open(id: String) {
        stop()
        classId = id
        status("Opening class $id…")
        publishIfReady(manager)
    }

    fun stop() {
        if (classId == null) return
        classId = null
        service = null
        incoming.clear()
        if (manager.state == CBManagerStatePoweredOn) {
            manager.stopAdvertising()
            manager.removeAllServices()
        }
    }

    private fun publishIfReady(peripheral: CBPeripheralManager) {
        if (classId == null) return
        when (peripheral.state) {
            CBManagerStatePoweredOn -> if (service == null) {
                val channel = CBMutableCharacteristic(
                    type = dataUuid, properties = CBCharacteristicPropertyWrite,
                    value = null, permissions = CBAttributePermissionsWriteable,
                )
                val published = CBMutableService(type = serviceUuid, primary = true)
                published.characteristics = listOf(channel)
                service = published
                peripheral.addService(published)
            }
            CBManagerStatePoweredOff, CBManagerStateUnauthorized, CBManagerStateUnsupported -> {
                stop()
                status("Bluetooth is unavailable. Enable or allow it in Settings and reopen the class.")
            }
            else -> Unit
        }
    }

    override fun peripheralManagerDidUpdateState(peripheral: CBPeripheralManager) = publishIfReady(peripheral)

    override fun peripheralManager(peripheral: CBPeripheralManager, didAddService: CBService, error: NSError?) {
        if (classId == null || didAddService != service) return
        if (error == null) peripheral.startAdvertising(mapOf(CBAdvertisementDataServiceUUIDsKey to listOf(serviceUuid)))
        else {
            stop()
            status("Could not publish the lecturer Bluetooth service.")
        }
    }

    override fun peripheralManagerDidStartAdvertising(peripheral: CBPeripheralManager, error: NSError?) {
        if (classId == null) return
        if (error == null) status("Class open. Waiting for nearby students.")
        else {
            stop()
            status("Could not advertise the class over Bluetooth.")
        }
    }

    override fun peripheralManager(peripheral: CBPeripheralManager, didReceiveWriteRequests: List<*>) {
        val requests = didReceiveWriteRequests.filterIsInstance<CBATTRequest>()
        val first = requests.firstOrNull() ?: return
        // Roomify uses individual acknowledged writes, not batched writes.
        val success = requests.size == 1 && receive(first)
        peripheral.respondToRequest(first, withResult = if (success) CBATTErrorSuccess else CBATTErrorUnlikelyError)
    }

    private fun receive(request: CBATTRequest): Boolean {
        val id = classId ?: return false
        if (request.characteristic.UUID != dataUuid || request.offset != 0uL) return false
        val frame = request.value?.takeIf { it.length in 1uL..MAX_RECORD_BYTES.toULong() }?.toBytes() ?: return false
        val sender = request.central.identifier.UUIDString
        return when (frame[0].toInt()) {
            0 -> {
                if (frame.size != 1) return false
                incoming.remove(sender)
                if (incoming.size >= 64) incoming.remove(incoming.keys.first())
                incoming[sender] = byteArrayOf()
                true
            }
            1 -> {
                val previous = incoming[sender] ?: return false
                if (frame.size < 2 || previous.size + frame.size - 1 > MAX_RECORD_BYTES) return false
                incoming[sender] = previous + frame.copyOfRange(1, frame.size)
                true
            }
            2 -> {
                if (frame.size != 1) return false
                val record = incoming.remove(sender)?.let(CheckIn::decode) ?: return false
                record.classId == id && save(record)
            }
            else -> false
        }
    }
}
