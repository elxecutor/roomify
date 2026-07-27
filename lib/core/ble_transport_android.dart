import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter_ble_peripheral/flutter_ble_peripheral.dart';

import 'attendance_packet.dart';
import 'ble_permission_helper.dart';
import 'ble_scanner.dart';
import 'ble_advertiser.dart';
import 'ble_transport.dart';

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
  Stream<Uint8List> get rawServiceData => _scanner.rawServiceData;

  @override
  Future<void> advertise(AttendancePacket packet, {required bool maxPower, required String serviceUuid}) async {
    final data = packet.toBytes();
    await _advertiser.advertise(
      data,
      serviceUuid: serviceUuid,
      maxPower: maxPower,
    );
  }

  @override
  Future<void> advertiseRaw(Uint8List data, {required bool maxPower, required String serviceUuid}) async {
    await _advertiser.advertise(
      data,
      serviceUuid: serviceUuid,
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
    final peripheral = FlutterBlePeripheral();
    final status = await peripheral.hasPermission();
    if (status != BluetoothPeripheralState.granted) {
      debugPrint('BLETransport: requesting peripheral permissions');
      await peripheral.requestPermission();
    }

    final scanGranted = await BlePermissionHelper.hasScanPermission();
    if (!scanGranted) {
      debugPrint('BLETransport: requesting scan permission');
      await BlePermissionHelper.requestScanPermission();
    }

    final isOn = await peripheral.isBluetoothOn;
    if (!isOn) {
      throw StateError('Bluetooth is off. Please enable Bluetooth and try again.');
    }
  }

  @override
  Future<void> dispose() async {
    await stopAdvertising();
    await _scanner.dispose();
  }
}
