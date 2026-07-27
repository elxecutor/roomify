import 'dart:typed_data';
import 'package:flutter_test/flutter_test.dart';
import 'package:roomify/core/receipt_ledger.dart';

void main() {
  group('ReceiptLedger', () {
    test('toChunkedPackets with 25 IDs and chunkSize=10 returns 3 chunks', () {
      final ids = List<int>.generate(25, (i) => i + 1);
      final ledger = ReceiptLedger(
        professorId: 100,
        timestamp: 2000,
        studentIds: ids,
      );
      final chunks = ledger.toChunkedPackets(chunkSize: 10);
      expect(chunks.length, 3);
    });

    test('each chunk has at most chunkSize IDs', () {
      final ids = List<int>.generate(25, (i) => i + 1);
      final ledger = ReceiptLedger(
        professorId: 100,
        timestamp: 2000,
        studentIds: ids,
      );
      final chunks = ledger.toChunkedPackets(chunkSize: 10);
      for (final chunk in chunks) {
        final reader = ByteData.sublistView(chunk);
        final count = reader.getUint16(8, Endian.big);
        expect(count, lessThanOrEqualTo(10));
      }
    });

    test('last chunk has 5 IDs for 25 total with chunkSize=10', () {
      final ids = List<int>.generate(25, (i) => i + 1);
      final ledger = ReceiptLedger(
        professorId: 100,
        timestamp: 2000,
        studentIds: ids,
      );
      final chunks = ledger.toChunkedPackets(chunkSize: 10);
      final lastChunk = chunks.last;
      final reader = ByteData.sublistView(lastChunk);
      final count = reader.getUint16(8, Endian.big);
      expect(count, 5);
    });

    test('default chunking respects BLE budget', () {
      final ids = List<int>.generate(25, (i) => i + 1);
      final ledger = ReceiptLedger(
        professorId: 100,
        timestamp: 2000,
        studentIds: ids,
      );
      final chunks = ledger.toChunkedPackets();
      for (final chunk in chunks) {
        expect(chunk.length, lessThanOrEqualTo(21));
      }
    });
  });
}
