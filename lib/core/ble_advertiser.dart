import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter_ble_peripheral/flutter_ble_peripheral.dart';

class BleAdvertiser {
  final FlutterBlePeripheral _peripheral = FlutterBlePeripheral();
  bool _isAdvertising = false;

  Future<bool> get isBluetoothOn => _peripheral.isBluetoothOn;

  Future<void> advertise(
    Uint8List data, {
    required String serviceUuid,
    required bool maxPower,
  }) async {
    if (_isAdvertising) {
      await stopAdvertising();
    }

    final advertiseData = AdvertiseData(
      serviceUuid: serviceUuid,
      serviceDataUuid: serviceUuid,
      serviceData: data,
      includePowerLevel: maxPower,
    );

    final settings = AdvertiseSettings(
      advertiseSet: false,
      timeout: 0,
      advertiseMode: maxPower
          ? AdvertiseMode.advertiseModeLowLatency
          : AdvertiseMode.advertiseModeLowPower,
      txPowerLevel: maxPower
          ? AdvertiseTxPower.advertiseTxPowerHigh
          : AdvertiseTxPower.advertiseTxPowerLow,
    );

    debugPrint('BleAdvertiser: calling start with advertiseSet=${settings.advertiseSet} '
        'hex=${data.map((b) => b.toRadixString(16).padLeft(2, '0')).join()}');
    await _peripheral.start(
      advertiseData: advertiseData,
      advertiseSettings: settings,
    );

    _isAdvertising = true;
  }

  Future<void> stopAdvertising() async {
    await _peripheral.stop();
    _isAdvertising = false;
  }

  bool get isAdvertising => _isAdvertising;
}
