import 'dart:async';
import 'attendance_packet.dart';
import 'ble_scanner.dart';
import 'ble_advertiser.dart';
import 'ble_transport.dart';
import 'constants.dart';

class BleTransportAndroid implements BleTransport {
  final BleScanner _scanner;
  final BleAdvertiser _advertiser;

  BleTransportAndroid({
    required BleScanner scanner,
    required BleAdvertiser advertiser,
  })  : _scanner = scanner,
        _advertiser = advertiser;

  @override
  Stream<AttendancePacket> get incomingPackets => _scanner.packets;

  @override
  Future<void> advertise(AttendancePacket packet, {required bool maxPower}) async {
    final data = packet.toBytes();
    await _advertiser.advertise(
      data,
      serviceUuid: ATTENDANCE_SERVICE_UUID,
      maxPower: maxPower,
    );
  }

  @override
  Future<void> stopAdvertising() async {
    await _advertiser.stopAdvertising();
  }

  @override
  Future<void> startScanning() async {
    await _scanner.startScanning();
  }

  @override
  Future<void> stopScanning() async {
    await _scanner.stopScanning();
  }

  Future<void> initialize() async {
    // BleScanner needs no init; BleAdvertiser is ready on construction
  }

  void dispose() {
    _scanner.dispose();
    stopAdvertising();
  }
}
