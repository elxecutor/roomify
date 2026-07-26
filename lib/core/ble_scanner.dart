import 'dart:async';
import 'dart:typed_data';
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
          withServices: [
            Uuid.parse(ATTENDANCE_SERVICE_UUID),
            Uuid.parse(RANK_SERVICE_UUID),
            Uuid.parse(RECEIPT_SERVICE_UUID),
          ],
          scanMode: ScanMode.lowLatency,
        )
        .listen(_onScanResult, onError: (e) {});
  }

  void _onScanResult(DiscoveredDevice result) {
    for (final entry in result.serviceData.entries) {
      final uuid = entry.key.toString();
      final data = entry.value;
      try {
        if (uuid == ATTENDANCE_SERVICE_UUID || uuid == RANK_SERVICE_UUID) {
          _packetsController.add(AttendancePacket.fromBytes(data));
        } else if (uuid == RECEIPT_SERVICE_UUID) {
          _rawDataController.add(data);
        }
      } catch (e) {
        // Malformed packet — log and skip
      }
    }
  }

  Future<void> stopScanning() async {
    await _scanSubscription?.cancel();
    _scanSubscription = null;
  }

  void dispose() {
    stopScanning();
    _packetsController.close();
    _rawDataController.close();
  }
}
