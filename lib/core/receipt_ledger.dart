import 'dart:typed_data';

class ReceiptLedger {
  final int professorId;
  final int timestamp;
  final List<int> studentIds;

  const ReceiptLedger({
    required this.professorId,
    required this.timestamp,
    required this.studentIds,
  });

  static const int _bleMaxPayloadBytes = 21;

  List<Uint8List> toChunkedPackets({int? chunkSize}) {
    const overhead = 4 + 4 + 2;
    final maxIds = chunkSize ?? ((_bleMaxPayloadBytes - overhead) ~/ 4);
    if (maxIds < 1) throw StateError('BLE payload too small for even one ID');

    final packets = <Uint8List>[];
    for (var i = 0; i < studentIds.length; i += maxIds) {
      final chunk = studentIds.sublist(
        i,
        (i + maxIds > studentIds.length) ? studentIds.length : i + maxIds,
      );
      final buffer = ByteData(overhead + chunk.length * 4);
      var offset = 0;
      buffer.setUint32(offset, professorId, Endian.big); offset += 4;
      buffer.setUint32(offset, timestamp, Endian.big); offset += 4;
      buffer.setUint16(offset, chunk.length, Endian.big); offset += 2;
      for (final id in chunk) {
        buffer.setUint32(offset, id, Endian.big);
        offset += 4;
      }
      packets.add(buffer.buffer.asUint8List());
    }
    return packets;
  }
}
