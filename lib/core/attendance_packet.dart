import 'dart:typed_data';

const int _gpsScale = 100000;

class AttendancePacket {
  final int studentId;
  final int timestamp;
  final double latitude;
  final double longitude;
  final int hopScore;
  final int totpCode;
  final int rssi;

  const AttendancePacket({
    required this.studentId,
    required this.timestamp,
    required this.latitude,
    required this.longitude,
    required this.hopScore,
    required this.totpCode,
    this.rssi = 0,
  });

  Uint8List toBytes() {
    final buffer = ByteData(21);
    buffer.setUint32(0, studentId, Endian.big);
    buffer.setUint32(4, timestamp, Endian.big);
    buffer.setInt32(8, (latitude * _gpsScale).round(), Endian.big);
    buffer.setInt32(12, (longitude * _gpsScale).round(), Endian.big);
    buffer.setUint8(16, hopScore);
    buffer.setUint32(17, totpCode, Endian.big);
    return buffer.buffer.asUint8List();
  }

  factory AttendancePacket.fromBytes(Uint8List bytes, {int rssi = 0}) {
    if (bytes.length != 21) {
      throw ArgumentError('Expected 21-byte packet, got ${bytes.length}');
    }
    final buffer = ByteData.sublistView(bytes);
    return AttendancePacket(
      studentId: buffer.getUint32(0, Endian.big),
      timestamp: buffer.getUint32(4, Endian.big),
      latitude: buffer.getInt32(8, Endian.big) / _gpsScale,
      longitude: buffer.getInt32(12, Endian.big) / _gpsScale,
      hopScore: buffer.getUint8(16),
      totpCode: buffer.getUint32(17, Endian.big),
      rssi: rssi,
    );
  }

  AttendancePacket copyWithHopScore(int newHopScore) => AttendancePacket(
        studentId: studentId,
        timestamp: timestamp,
        latitude: latitude,
        longitude: longitude,
        hopScore: newHopScore,
        totpCode: totpCode,
        rssi: rssi,
      );

  @override
  String toString() =>
      'AttendancePacket(id: $studentId, hop: $hopScore, ts: $timestamp, rssi: $rssi)';
}
