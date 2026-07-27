import 'dart:async';
import 'dart:typed_data';
import 'attendance_packet.dart';
import 'ble_transport.dart';

class BleTransportMock implements BleTransport {
  final StreamController<AttendancePacket> _packetsController =
      StreamController<AttendancePacket>.broadcast();
  final StreamController<Uint8List> _rawController =
      StreamController<Uint8List>.broadcast();
  AttendancePacket? lastAdvertisedPacket;
  Uint8List? lastAdvertisedRaw;

  /// Simulates receiving a packet from the mesh (used by tests).
  void emitPacket(AttendancePacket packet) {
    _packetsController.add(packet);
  }

  void emitRawServiceData(Uint8List data) {
    _rawController.add(data);
  }

  @override
  Stream<AttendancePacket> get incomingPackets => _packetsController.stream;

  @override
  Stream<Uint8List> get rawServiceData => _rawController.stream;

  @override
  Future<void> advertise(AttendancePacket packet, {required bool maxPower, required String serviceUuid}) async {
    lastAdvertisedPacket = packet;
  }

  @override
  Future<void> advertiseRaw(Uint8List data, {required bool maxPower, required String serviceUuid}) async {
    lastAdvertisedRaw = data;
  }

  @override
  Future<void> stopAdvertising() async {
    lastAdvertisedPacket = null;
    lastAdvertisedRaw = null;
  }

  @override
  Future<void> startScanning() async {
    // no-op
  }

  @override
  Future<void> stopScanning() async {
    // no-op
  }

  @override
  Future<void> dispose() async {
    await _packetsController.close();
    await _rawController.close();
  }
}
