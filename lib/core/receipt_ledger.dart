import 'dart:convert';
import 'dart:typed_data';
import 'package:crypto/crypto.dart';

class ReceiptLedger {
  final int professorId;
  final int timestamp;
  final List<int> studentIds;

  const ReceiptLedger({
    required this.professorId,
    required this.timestamp,
    required this.studentIds,
  });

  int computeHash() {
    final sorted = [...studentIds]..sort();
    final builder = BytesBuilder();
    final header = ByteData(8)
      ..setUint32(0, professorId, Endian.big)
      ..setUint32(4, timestamp, Endian.big);
    builder.add(header.buffer.asUint8List());
    for (final id in sorted) {
      final idBytes = ByteData(4)..setUint32(0, id, Endian.big);
      builder.add(idBytes.buffer.asUint8List());
    }
    final digest = sha256.convert(builder.toBytes());
    final full = BigInt.parse(digest.toString(), radix: 16);
    return (full % BigInt.from(0x100000000)).toInt();
  }

  List<Uint8List> toChunkedPackets({int chunkSize = 10}) {
    final hash = computeHash();
    final packets = <Uint8List>[];
    for (var i = 0; i < studentIds.length; i += chunkSize) {
      final chunk = studentIds.sublist(
        i,
        (i + chunkSize > studentIds.length) ? studentIds.length : i + chunkSize,
      );
      final buffer = ByteData(4 + 4 + 2 + chunk.length * 2 + 4);
      var offset = 0;
      buffer.setUint32(offset, professorId, Endian.big); offset += 4;
      buffer.setUint32(offset, timestamp, Endian.big); offset += 4;
      buffer.setUint16(offset, chunk.length, Endian.big); offset += 2;
      for (final id in chunk) {
        buffer.setUint16(offset, id & 0xFFFF, Endian.big);
        offset += 2;
      }
      buffer.setUint32(offset, hash, Endian.big);
      packets.add(buffer.buffer.asUint8List());
    }
    return packets;
  }
}
