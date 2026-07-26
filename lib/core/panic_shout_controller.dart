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
  int _attempt = 0;

  Future<void> triggerIfIsolated(AttendancePacket packet) async {
    if (rankManager.currentRank != null && !rankManager.isRankStale) return;

    for (final wait in _retrySchedule) {
      _attempt++;
      await Future.delayed(wait);
      await _broadcastForDuration(
        packet.copyWithHopScore(panicHopScore),
        continuousBurst,
      );
    }
    onDeadZoneDetected(
      'Dead zone detected. Please move closer, or submit manually.',
    );
  }

  Future<void> _broadcastForDuration(
      AttendancePacket panicPacket, Duration duration) async {
    final stopAt = DateTime.now().add(duration);
    while (DateTime.now().isBefore(stopAt)) {
      await broadcastMaxPower(panicPacket);
      await Future.delayed(const Duration(milliseconds: 250));
    }
  }

  void cancel() => _burstTimer?.cancel();
}
