import 'dart:async';
import 'attendance_packet.dart';
import 'rank_manager.dart';

class PanicShoutController {
  final RankManager rankManager;
  final Future<void> Function(AttendancePacket panicPacket) broadcastMaxPower;
  final void Function(String message) onDeadZoneDetected;

  PanicShoutController({
    required this.rankManager,
    required this.broadcastMaxPower,
    required this.onDeadZoneDetected,
  });

  static const List<Duration> _retrySchedule = [
    Duration.zero,
    Duration(seconds: 5),
    Duration(seconds: 15),
  ];
  static const int panicHopScore = 255;
  static const Duration continuousBurst = Duration(seconds: 10);

  Timer? _burstTimer;
  bool _isTriggering = false;

  Future<void> triggerIfIsolated(AttendancePacket packet) async {
    if (_isTriggering) return;
    if (rankManager.currentRank != null && !rankManager.isRankStale) return;

    _isTriggering = true;
    try {
      for (final wait in _retrySchedule) {
        await Future.delayed(wait);
        await _broadcastForDuration(
          packet.copyWithHopScore(panicHopScore),
          continuousBurst,
        );
      }
      onDeadZoneDetected(
        'Dead zone detected. Please move closer, or submit manually.',
      );
    } finally {
      _isTriggering = false;
    }
  }

  Future<void> _broadcastForDuration(
      AttendancePacket panicPacket, Duration duration) async {
    final completer = Completer<void>();
    _burstTimer = Timer.periodic(const Duration(milliseconds: 250), (_) async {
      await broadcastMaxPower(panicPacket);
    });
    Future.delayed(duration, () {
      _burstTimer?.cancel();
      if (!completer.isCompleted) completer.complete();
    });
    return completer.future;
  }

  void cancel() {
    _burstTimer?.cancel();
    _isTriggering = false;
  }
}
