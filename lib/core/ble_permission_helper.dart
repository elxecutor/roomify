import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';

class BlePermissionHelper {
  static const _channel = MethodChannel('com.roomify.roomify/ble_permissions');

  static Future<bool> requestScanPermission() async {
    try {
      final result = await _channel.invokeMethod<bool>('requestScanPermission');
      return result ?? false;
    } catch (e) {
      debugPrint('BlePermissionHelper: requestScanPermission error: $e');
      return false;
    }
  }

  static Future<bool> hasScanPermission() async {
    try {
      final result = await _channel.invokeMethod<bool>('hasScanPermission');
      return result ?? false;
    } catch (e) {
      debugPrint('BlePermissionHelper: hasScanPermission error: $e');
      return false;
    }
  }
}
