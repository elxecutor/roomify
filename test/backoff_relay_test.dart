import 'package:flutter_test/flutter_test.dart';
import 'package:roomify/core/attendance_packet.dart';
import 'package:roomify/core/backoff_relay.dart';

void main() {
  group('BackoffRelay', () {
    const packet = AttendancePacket(
      studentId: 42,
      timestamp: 5000,
      latitude: 0,
      longitude: 0,
      hopScore: 1,
      totpHash: 123,
    );

    test('scheduleRelay calls sendPacket after delay', () async {
      final calls = <AttendancePacket>[];
      final relay = BackoffRelay(
        sendPacket: (p) async => calls.add(p),
      );
      relay.scheduleRelay(packet, myRank: 0);
      await Future.delayed(const Duration(milliseconds: 200));
      expect(calls.length, 1);
      expect(calls.first.hopScore, 0);
      relay.disposeAll();
    });

    test('same packet scheduled twice only calls sendPacket once', () async {
      final calls = <AttendancePacket>[];
      final relay = BackoffRelay(
        sendPacket: (p) async => calls.add(p),
      );
      relay.scheduleRelay(packet, myRank: 0);
      relay.scheduleRelay(packet, myRank: 0);
      await Future.delayed(const Duration(milliseconds: 200));
      expect(calls.length, 1);
      relay.disposeAll();
    });

    test('cancelIfPending stops pending timer', () async {
      final calls = <AttendancePacket>[];
      final relay = BackoffRelay(
        sendPacket: (p) async => calls.add(p),
      );
      relay.scheduleRelay(packet, myRank: 0);
      relay.cancelIfPending(packet);
      await Future.delayed(const Duration(milliseconds: 200));
      expect(calls, isEmpty);
      relay.disposeAll();
    });

    test('disposeAll cancels all timers', () async {
      final calls = <AttendancePacket>[];
      final relay = BackoffRelay(
        sendPacket: (p) async => calls.add(p),
      );
      relay.scheduleRelay(packet, myRank: 0);
      relay.disposeAll();
      await Future.delayed(const Duration(milliseconds: 200));
      expect(calls, isEmpty);
    });
  });
}
