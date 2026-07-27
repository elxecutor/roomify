import 'dart:async' show StreamSubscription, Timer, unawaited;
import 'dart:math' show pow;

import 'package:flutter/material.dart';

import '../core/attendance_packet.dart';
import '../core/ble_advertiser.dart';
import '../core/ble_scanner.dart';
import '../core/ble_transport_android.dart';
import '../core/constants.dart';
import '../core/receipt_ledger.dart';

class ProfessorTestScreen extends StatefulWidget {
  const ProfessorTestScreen({super.key});

  @override
  State<ProfessorTestScreen> createState() => _ProfessorTestScreenState();
}

class _ProfessorTestScreenState extends State<ProfessorTestScreen> {
  BleTransportAndroid? _transport;
  final List<AttendancePacket> _receivedPackets = [];
  StreamSubscription<AttendancePacket>? _packetSubscription;
  final Set<int> _confirmedIds = {};
  Timer? _receiptReturnTimer;
  String _statusMessage = 'Initializing BLE...';
  bool _bleReady = false;

  static double _rssiToDistance(int rssi) {
    if (rssi >= 0) return -1;
    return pow(10.0, (-59 - rssi) / 20.0).toDouble();
  }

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

      _packetSubscription = _transport!.incomingPackets.listen((packet) {
        setState(() {
          if (!_confirmedIds.contains(packet.studentId)) {
            _confirmedIds.add(packet.studentId);
            _sendReceipt(packet.studentId);
          }
          _receivedPackets.add(packet);
        });
      });

      final packet = AttendancePacket(
        studentId: 0,
        timestamp: DateTime.now().millisecondsSinceEpoch ~/ 1000,
        latitude: 0,
        longitude: 0,
        hopScore: 0,
        totpCode: 0,
      );

      await _transport!.advertise(packet, maxPower: false, serviceUuid: ATTENDANCE_SERVICE_UUID);

      setState(() {
        _bleReady = true;
        _statusMessage = 'Advertising as Professor (Rank 0)';
      });
    } catch (e) {
      setState(() => _statusMessage = 'BLE init failed: $e');
    }
  }

  Future<void> _sendReceipt(int studentId) async {
    try {
      final ledger = ReceiptLedger(
        professorId: 0,
        timestamp: DateTime.now().millisecondsSinceEpoch ~/ 1000,
        studentIds: [studentId],
      );
      for (final chunk in ledger.toChunkedPackets()) {
        await _transport!.advertiseRaw(
          chunk,
          maxPower: false,
          serviceUuid: RECEIPT_SERVICE_UUID,
        );
      }
      debugPrint('Professor: sent receipt for student $studentId');

      _receiptReturnTimer?.cancel();
      _receiptReturnTimer = Timer(const Duration(seconds: 3), () async {
        try {
          final packet = AttendancePacket(
            studentId: 0,
            timestamp: DateTime.now().millisecondsSinceEpoch ~/ 1000,
            latitude: 0,
            longitude: 0,
            hopScore: 0,
            totpCode: 0,
          );
          await _transport!.advertise(packet, maxPower: false, serviceUuid: ATTENDANCE_SERVICE_UUID);
          debugPrint('Professor: returned to ATTENDANCE ad');
        } catch (e) {
          debugPrint('Professor: re-advertise error: $e');
        }
      });
    } catch (e) {
      debugPrint('Professor: sendReceipt error: $e');
    }
  }

  @override
  void dispose() {
    _packetSubscription?.cancel();
    _receiptReturnTimer?.cancel();
    unawaited(_transport?.dispose());
    super.dispose();
  }

  void _stop() {
    _packetSubscription?.cancel();
    _receiptReturnTimer?.cancel();
    _receiptReturnTimer = null;
    unawaited(_transport?.dispose());
    _transport = null;
    _receivedPackets.clear();
    _confirmedIds.clear();
    _bleReady = false;
    _statusMessage = 'Restarting...';
    if (mounted) setState(() {});
    _initBle();
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        title: const Text('Professor — BLE Test'),
        actions: [
          IconButton(
            icon: const Icon(Icons.stop),
            onPressed: _bleReady ? _stop : null,
          ),
        ],
      ),
      body: Column(
        children: [
          Padding(
            padding: const EdgeInsets.all(16),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Row(
                  children: [
                    Container(
                      width: 12,
                      height: 12,
                      decoration: BoxDecoration(
                        shape: BoxShape.circle,
                        color: _bleReady ? Colors.green : Colors.red,
                      ),
                    ),
                    const SizedBox(width: 8),
                    Expanded(child: Text(_statusMessage)),
                  ],
                ),
                if (!_bleReady)
                  Padding(
                    padding: const EdgeInsets.only(top: 12),
                    child: SizedBox(
                      width: double.infinity,
                      child: ElevatedButton(
                        onPressed: _initBle,
                        child: const Text('Start'),
                      ),
                    ),
                  ),
              ],
            ),
          ),
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: 16),
            child: Text(
              'Received: ${_receivedPackets.length} packets',
              style: Theme.of(context).textTheme.titleMedium,
            ),
          ),
          Expanded(
            child: _receivedPackets.isEmpty
                ? const Center(child: Text('No packets received yet'))
                : ListView.builder(
                    itemCount: _receivedPackets.length,
                    itemBuilder: (context, index) {
                      final packet = _receivedPackets[index];
                      final hex = packet
                          .toBytes()
                          .map((b) => b.toRadixString(16).padLeft(2, '0'))
                          .join();
                      final dist = _rssiToDistance(packet.rssi);
                      return ListTile(
                        title: Text('Student ID: ${packet.studentId}'),
                        subtitle: Text(
                          'Timestamp: '
                          '${DateTime.fromMillisecondsSinceEpoch(packet.timestamp * 1000)}\n'
                          'Lat: ${packet.latitude.toStringAsFixed(5)} '
                          'Lon: ${packet.longitude.toStringAsFixed(5)}\n'
                          'Hop: ${packet.hopScore} '
                          'TOTP: ${packet.totpCode}\n'
                          'RSSI: ${packet.rssi} dBm'
                          '${dist > 0 ? '  ~${dist.toStringAsFixed(1)}m' : ''}\n'
                          'Hex: $hex',
                        ),
                      );
                    },
                  ),
          ),
        ],
      ),
    );
  }
}
