import 'dart:async';
import 'dart:math';
import 'attendance_packet.dart';

typedef PacketSender = Future<void> Function(AttendancePacket packet);

class BackoffRelay {
  static const int backoffMinMs = 10;
  static const int backoffMaxMs = 150;
  static const int maxRetries = 3;

  final Random _random = Random();
  final Map<String, Timer> _pendingTimers = {};
  final PacketSender sendPacket;

  BackoffRelay({required this.sendPacket});

  String _packetKey(AttendancePacket p) => '${p.studentId}_${p.timestamp}';

  void scheduleRelay(AttendancePacket packet, {required int myRank}) {
    final key = _packetKey(packet);
    if (_pendingTimers.containsKey(key)) return;

    final jitter = backoffMinMs + _random.nextInt(backoffMaxMs - backoffMinMs);
    final delayMs = jitter + (myRank * 5);

    _pendingTimers[key] = Timer(Duration(milliseconds: delayMs), () async {
      _pendingTimers.remove(key);
      try {
        await sendPacket(packet.copyWithHopScore(myRank));
      } catch (_) {}
    });
  }

  void cancelIfPending(AttendancePacket packet) {
    final key = _packetKey(packet);
    _pendingTimers.remove(key)?.cancel();
  }

  void disposeAll() {
    for (final t in _pendingTimers.values) {
      t.cancel();
    }
    _pendingTimers.clear();
  }
}
