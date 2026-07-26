import 'dart:typed_data';

import 'package:flutter_ble_peripheral/flutter_ble_peripheral.dart';

class BleAdvertiser {
  final FlutterBlePeripheral _peripheral = FlutterBlePeripheral();
  bool _isAdvertising = false;

  Future<void> initialize() async {
    // FlutterBlePeripheral is ready out of the box.
  }

  Future<void> advertise(
    Uint8List data, {
    required String serviceUuid,
    required bool maxPower,
  }) async {
    if (_isAdvertising) {
      await stopAdvertising();
    }

    try {
      final advertiseData = AdvertiseData(
        serviceDataUuid: serviceUuid,
        serviceData: data.toList(),
        includePowerLevel: maxPower,
      );

      final settings = AdvertiseSettings(
        advertiseMode: maxPower
            ? AdvertiseMode.advertiseModeLowLatency
            : AdvertiseMode.advertiseModeLowPower,
        txPowerLevel: maxPower
            ? AdvertiseTxPower.advertiseTxPowerHigh
            : AdvertiseTxPower.advertiseTxPowerLow,
      );

      await _peripheral.start(
        advertiseData: advertiseData,
        advertiseSettings: settings,
      );

      _isAdvertising = true;
    } catch (_) {
      _isAdvertising = false;
      rethrow;
    }
  }

  Future<void> stopAdvertising() async {
    await _peripheral.stop();
    _isAdvertising = false;
  }

  bool get isAdvertising => _isAdvertising;
}
