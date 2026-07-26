import 'dart:async';
import 'attendance_packet.dart';
import 'ble_transport.dart';

class BleTransportMock implements BleTransport {
  final StreamController<AttendancePacket> _controller =
      StreamController<AttendancePacket>.broadcast();
  AttendancePacket? lastAdvertisedPacket;

  /// Simulates receiving a packet from the mesh (used by tests).
  void emitPacket(AttendancePacket packet) {
    _controller.add(packet);
  }

  @override
  Stream<AttendancePacket> get incomingPackets => _controller.stream;

  @override
  Future<void> advertise(AttendancePacket packet, {required bool maxPower}) async {
    lastAdvertisedPacket = packet;
  }

  @override
  Future<void> stopAdvertising() async {
    lastAdvertisedPacket = null;
  }

  @override
  Future<void> startScanning() async {
    // no-op
  }

  @override
  Future<void> stopScanning() async {
    // no-op
  }

  void dispose() {
    _controller.close();
  }
}
