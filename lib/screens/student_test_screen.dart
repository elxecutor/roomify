import 'dart:async';
import 'dart:typed_data';

import 'package:flutter/material.dart';
import 'package:geolocator/geolocator.dart';

import '../core/attendance_packet.dart';
import '../core/ble_advertiser.dart';
import '../core/ble_scanner.dart';
import '../core/ble_transport_android.dart';
import '../core/constants.dart';
import '../core/receipt_listener.dart';
import '../core/totp_service.dart';

enum TestState { searching, detected, submitted, confirmed }

class StudentTestScreen extends StatefulWidget {
  const StudentTestScreen({super.key});

  @override
  State<StudentTestScreen> createState() => _StudentTestScreenState();
}

class _StudentTestScreenState extends State<StudentTestScreen> {
  BleTransportAndroid? _transport;
  TestState _state = TestState.searching;
  final List<AttendancePacket> _allHeardPackets = [];
  int _detectedCount = 0;
  StreamSubscription<AttendancePacket>? _packetSubscription;
  StreamSubscription<Uint8List>? _receiptSubscription;
  ReceiptListener? _receiptListener;
  String _statusMessage = 'Initializing BLE...';
  bool _bleReady = false;

  static const int _studentId = 1001;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addPostFrameCallback((_) => _initBle());
  }

  Future<void> _initBle() async {
    try {
      final scanner = BleScanner();
      final advertiser = BleAdvertiser();
      _transport = BleTransportAndroid(scanner: scanner, advertiser: advertiser);

      await _transport!.initialize();

      final isOn = await advertiser.isBluetoothOn;
      if (!isOn) {
        setState(() => _statusMessage = 'Enable Bluetooth and try again');
        return;
      }

      await _transport!.startScanning();

      _receiptListener = ReceiptListener(
        myStudentId: _studentId,
        onConfirmed: () {
          if (mounted) {
            setState(() => _state = TestState.confirmed);
          }
        },
      );

      _packetSubscription = _transport!.incomingPackets.listen((packet) {
        setState(() {
          _allHeardPackets.add(packet);

          if (packet.hopScore == 0) {
            if (_state == TestState.searching) {
              _state = TestState.detected;
            }
            _detectedCount++;
          }
        });
      });

      _receiptSubscription = _transport!.rawServiceData.listen((data) {
        if (data.length < 10) return;
        final count = data.buffer.asByteData().getUint16(8, Endian.big);
        if (data.length < 10 + count * 4) return;
        final ids = <int>[];
        for (var i = 0; i < count; i++) {
          ids.add(data.buffer.asByteData().getUint32(10 + i * 4, Endian.big));
        }
        debugPrint('Student: receipt chunk with ${ids.length} IDs');
        _receiptListener?.onLedgerChunkReceived(ids);
      });

      setState(() {
        _bleReady = true;
        _statusMessage = 'Scanning for professor...';
      });
    } catch (e) {
      setState(() => _statusMessage = 'BLE init failed: $e');
    }
  }

  Future<void> submitAttendance() async {
    try {
      final permission = await Geolocator.requestPermission();
      if (permission == LocationPermission.denied ||
          permission == LocationPermission.deniedForever) {
        if (mounted) {
          setState(() => _statusMessage = 'Location permission denied');
        }
        return;
      }

      final position = await Geolocator.getCurrentPosition();
      final totp = TotpService('JBSWY3DPEHPK3PXP');
      final packet = AttendancePacket(
        studentId: _studentId,
        timestamp: DateTime.now().millisecondsSinceEpoch ~/ 1000,
        latitude: position.latitude,
        longitude: position.longitude,
        hopScore: 1,
        totpCode: totp.currentTotpHash(),
      );

      await _transport!.advertise(
        packet,
        maxPower: false,
        serviceUuid: ATTENDANCE_SERVICE_UUID,
      );

      debugPrint(
        'Student advertising: lat=${position.latitude}, '
        'lon=${position.longitude}, totp=${packet.totpCode}',
      );

      if (mounted) {
        setState(() => _state = TestState.submitted);
      }
    } catch (e) {
      debugPrint('submitAttendance error: $e');
      if (mounted) {
        setState(() => _statusMessage = 'Submit failed: $e');
      }
    }
  }

  @override
  void dispose() {
    _packetSubscription?.cancel();
    _receiptSubscription?.cancel();
    _receiptListener = null;
    unawaited(_transport?.dispose());
    super.dispose();
  }

  void _stop() {
    _packetSubscription?.cancel();
    _receiptSubscription?.cancel();
    _receiptListener = null;
    unawaited(_transport?.dispose());
    _transport = null;
    _allHeardPackets.clear();
    _detectedCount = 0;
    _state = TestState.searching;
    _statusMessage = 'Restarting...';
    if (mounted) setState(() {});
    _initBle();
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        title: const Text('Student — BLE Test'),
        actions: [
          IconButton(
            icon: const Icon(Icons.stop),
            onPressed: () => _stop(),
          ),
        ],
      ),
      body: Column(
        children: [
          Padding(
            padding: const EdgeInsets.all(16),
            child: _buildStatusArea(),
          ),
          if (!_bleReady)
            Padding(
              padding: const EdgeInsets.symmetric(horizontal: 16),
              child: Text(_statusMessage,
                  style: const TextStyle(color: Colors.grey)),
            ),
          Expanded(
            child: _buildPacketLog(),
          ),
        ],
      ),
    );
  }

  Widget _buildStatusArea() {
    switch (_state) {
      case TestState.searching:
        return Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Text(_statusMessage, style: const TextStyle(fontSize: 18)),
            const SizedBox(height: 16),
            const CircularProgressIndicator(),
          ],
        );
      case TestState.detected:
        return Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Text(
              'Professor detected! (heard $_detectedCount times)',
              style: const TextStyle(fontSize: 18),
            ),
            const SizedBox(height: 24),
            SizedBox(
              width: double.infinity,
              child: ElevatedButton(
                style: ElevatedButton.styleFrom(
                  padding: const EdgeInsets.symmetric(vertical: 16),
                ),
                onPressed: () => submitAttendance(),
                child: const Text(
                  'Submit Attendance',
                  style: TextStyle(fontSize: 18),
                ),
              ),
            ),
          ],
        );
      case TestState.submitted:
        return Column(
          mainAxisSize: MainAxisSize.min,
          children: const [
            Text(
              'Attendance submitted — waiting for confirmation...',
              style: TextStyle(fontSize: 18),
            ),
            SizedBox(height: 16),
            LinearProgressIndicator(),
          ],
        );
      case TestState.confirmed:
        return Column(
          mainAxisSize: MainAxisSize.min,
          children: const [
            Icon(Icons.check_circle, color: Colors.green, size: 64),
            SizedBox(height: 8),
            Text('Confirmed!', style: TextStyle(fontSize: 24)),
          ],
        );
    }
  }

  Widget _buildPacketLog() {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Padding(
          padding: const EdgeInsets.symmetric(horizontal: 16),
          child: Text(
            'All heard packets (${_allHeardPackets.length})',
            style: Theme.of(context).textTheme.titleMedium,
          ),
        ),
        const SizedBox(height: 8),
        Expanded(
          child: _allHeardPackets.isEmpty
              ? const Center(child: Text('No packets heard yet'))
              : ListView.builder(
                  itemCount: _allHeardPackets.length,
                  itemBuilder: (context, index) {
                    final packet = _allHeardPackets[index];
                    final hex = packet
                        .toBytes()
                        .map((b) => b.toRadixString(16).padLeft(2, '0'))
                        .join();
                    return ListTile(
                      title: Text('Student ID: ${packet.studentId}'),
                      subtitle: Text(
                        'Timestamp: '
                        '${DateTime.fromMillisecondsSinceEpoch(packet.timestamp * 1000)}\n'
                        'Lat: ${packet.latitude.toStringAsFixed(5)} '
                        'Lon: ${packet.longitude.toStringAsFixed(5)}\n'
                        'Hop: ${packet.hopScore} '
                        'TOTP: ${packet.totpCode}\n'
                        'RSSI: ${packet.rssi} dBm\n'
                        'Hex: $hex',
                      ),
                    );
                  },
                ),
        ),
      ],
    );
  }
}
