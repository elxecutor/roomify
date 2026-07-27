import 'dart:typed_data';
import 'package:flutter_test/flutter_test.dart';
import 'package:roomify/core/attendance_packet.dart';

void main() {
  group('AttendancePacket', () {
    test('round-trip toBytes/fromBytes preserves all fields', () {
      const packet = AttendancePacket(
        studentId: 12345,
        timestamp: 1000000,
        latitude: 35.68123,
        longitude: 139.76713,
        hopScore: 3,
        totpCode: 987654,
      );
      final bytes = packet.toBytes();
      final restored = AttendancePacket.fromBytes(bytes);
      expect(restored.studentId, packet.studentId);
      expect(restored.timestamp, packet.timestamp);
      expect(restored.latitude, closeTo(packet.latitude, 0.00001));
      expect(restored.longitude, closeTo(packet.longitude, 0.00001));
      expect(restored.hopScore, packet.hopScore);
      expect(restored.totpCode, packet.totpCode);
    });

    test('fromBytes throws ArgumentError for invalid length', () {
      expect(
        () => AttendancePacket.fromBytes(Uint8List(20)),
        throwsArgumentError,
      );
    });

    test('GPS precision is maintained through round-trip', () {
      const lat = 35.68950;
      const lon = 139.69170;
      const packet = AttendancePacket(
        studentId: 1,
        timestamp: 0,
        latitude: lat,
        longitude: lon,
        hopScore: 0,
        totpCode: 0,
      );
      final bytes = packet.toBytes();
      final restored = AttendancePacket.fromBytes(bytes);
      expect(restored.latitude, closeTo(lat, 0.00001));
      expect(restored.longitude, closeTo(lon, 0.00001));
    });

    test('hopScore is stored at byte position 16', () {
      const packet = AttendancePacket(
        studentId: 0,
        timestamp: 0,
        latitude: 0,
        longitude: 0,
        hopScore: 127,
        totpCode: 0,
      );
      final bytes = packet.toBytes();
      expect(bytes[16], 127);
    });

    test('copyWithHopScore produces correct hop score', () {
      const packet = AttendancePacket(
        studentId: 1,
        timestamp: 100,
        latitude: 10,
        longitude: 20,
        hopScore: 2,
        totpCode: 123,
      );
      final updated = packet.copyWithHopScore(5);
      expect(updated.hopScore, 5);
      expect(updated.studentId, packet.studentId);
    });
  });
}
