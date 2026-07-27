import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter_reactive_ble/flutter_reactive_ble.dart';

import 'attendance_packet.dart';
import 'constants.dart';

class BleScanner {
  final FlutterReactiveBle _ble = FlutterReactiveBle();
  StreamSubscription<DiscoveredDevice>? _scanSubscription;

  final StreamController<AttendancePacket> _packetsController =
      StreamController<AttendancePacket>.broadcast();
  Stream<AttendancePacket> get packets => _packetsController.stream;

  final StreamController<Uint8List> _rawDataController =
      StreamController<Uint8List>.broadcast();
  Stream<Uint8List> get rawServiceData => _rawDataController.stream;

  Future<void> startScanning() async {
    await stopScanning();
    _scanSubscription = _ble
        .scanForDevices(
          withServices: [],
          scanMode: ScanMode.lowLatency,
          requireLocationServicesEnabled: false,
        )
        .listen(_onScanResult, onError: (e) {
          debugPrint('BleScanner error: $e');
        });
  }

  void _onScanResult(DiscoveredDevice result) {
    debugPrint(
        'BleScanner: seen device ${result.id}, '
        'serviceData keys: ${result.serviceData.keys.map((k) => k.toString())}');
    for (final entry in result.serviceData.entries) {
      final uuid = entry.key.toString();
      final data = entry.value;
      try {
        if (uuid == ATTENDANCE_SERVICE_UUID || uuid == RANK_SERVICE_UUID) {
          final packet = AttendancePacket.fromBytes(data, rssi: result.rssi);
          debugPrint('BleScanner: parsed packet studentId=${packet.studentId} '
              'hopScore=${packet.hopScore} rssi=${result.rssi} '
              'hex=${data.map((b) => b.toRadixString(16).padLeft(2, '0')).join()}');
          _packetsController.add(packet);
        } else if (uuid == RECEIPT_SERVICE_UUID) {
          debugPrint('BleScanner: raw receipt data length=${data.length}');
          _rawDataController.add(data);
        }
      } catch (e) {
        debugPrint('BleScanner: parse error for uuid=$uuid: $e');
      }
    }
  }

  Future<void> stopScanning() async {
    await _scanSubscription?.cancel();
    _scanSubscription = null;
  }

  Future<void> dispose() async {
    await stopScanning();
    await _packetsController.close();
    await _rawDataController.close();
  }
}
