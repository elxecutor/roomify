import 'dart:async';
import 'dart:typed_data';
import 'attendance_packet.dart';

abstract class BleTransport {
  Stream<AttendancePacket> get incomingPackets;
  Stream<Uint8List> get rawServiceData;
  Future<void> advertise(AttendancePacket packet, {required bool maxPower, required String serviceUuid});
  Future<void> advertiseRaw(Uint8List data, {required bool maxPower, required String serviceUuid});
  Future<void> stopAdvertising();
  Future<void> startScanning();
  Future<void> stopScanning();
  Future<void> dispose();
}
