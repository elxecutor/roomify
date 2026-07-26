import 'dart:async';
import 'attendance_packet.dart';

abstract class BleTransport {
  Stream<AttendancePacket> get incomingPackets;
  Future<void> advertise(AttendancePacket packet, {required bool maxPower});
  Future<void> stopAdvertising();
  Future<void> startScanning();
  Future<void> stopScanning();
}
