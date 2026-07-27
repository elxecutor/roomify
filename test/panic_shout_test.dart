import 'package:flutter_test/flutter_test.dart';
import 'package:roomify/core/attendance_packet.dart';
import 'package:roomify/core/panic_shout_controller.dart';
import 'package:roomify/core/rank_manager.dart';

void main() {
  group('PanicShoutController', () {
    test('constructor stores references correctly', () {
      final rankManager = RankManager();
      final controller = PanicShoutController(
        rankManager: rankManager,
        broadcastMaxPower: (_) async {},
        onDeadZoneDetected: (_) {},
      );
      expect(controller.rankManager, rankManager);
    });

    test('does not broadcast when rank is valid and not stale', () async {
      final rankManager = RankManager();
      rankManager.onHeardRank(0);
      var broadcasted = false;
      final controller = PanicShoutController(
        rankManager: rankManager,
        broadcastMaxPower: (_) async => broadcasted = true,
        onDeadZoneDetected: (_) {},
      );
      const packet = AttendancePacket(
        studentId: 1,
        timestamp: 0,
        latitude: 0,
        longitude: 0,
        hopScore: 0,
        totpCode: 0,
      );
      await controller.triggerIfIsolated(packet);
      expect(broadcasted, isFalse);
    });
  });
}
