import 'dart:typed_data';
import 'package:flutter_test/flutter_test.dart';
import 'package:roomify/core/receipt_ledger.dart';

void main() {
  group('ReceiptLedger', () {
    test('computeHash returns deterministic 32-bit int', () {
      final ledger = ReceiptLedger(
        professorId: 100,
        timestamp: 2000,
        studentIds: [1, 2, 3, 4, 5],
      );
      final hash1 = ledger.computeHash();
      final hash2 = ledger.computeHash();
      expect(hash1, hash2);
      expect(hash1, greaterThanOrEqualTo(0));
      expect(hash1, lessThan(0x100000000));
    });

    test('toChunkedPackets with 25 IDs returns 3 chunks', () {
      final ids = List<int>.generate(25, (i) => i + 1);
      final ledger = ReceiptLedger(
        professorId: 100,
        timestamp: 2000,
        studentIds: ids,
      );
      final chunks = ledger.toChunkedPackets();
      expect(chunks.length, 3);
    });

    test('each chunk has at most 10 IDs', () {
      final ids = List<int>.generate(25, (i) => i + 1);
      final ledger = ReceiptLedger(
        professorId: 100,
        timestamp: 2000,
        studentIds: ids,
      );
      final chunks = ledger.toChunkedPackets();
      for (final chunk in chunks) {
        final reader = ByteData.sublistView(chunk);
        final count = reader.getUint16(8, Endian.big);
        expect(count, lessThanOrEqualTo(10));
      }
    });

    test('last chunk has 5 IDs for 25 total', () {
      final ids = List<int>.generate(25, (i) => i + 1);
      final ledger = ReceiptLedger(
        professorId: 100,
        timestamp: 2000,
        studentIds: ids,
      );
      final chunks = ledger.toChunkedPackets();
      final lastChunk = chunks.last;
      final reader = ByteData.sublistView(lastChunk);
      final count = reader.getUint16(8, Endian.big);
      expect(count, 5);
    });
  });
}
