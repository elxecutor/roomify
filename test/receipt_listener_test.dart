import 'package:flutter_test/flutter_test.dart';
import 'package:roomify/core/receipt_listener.dart';

void main() {
  group('ReceiptListener', () {
    test('onConfirmed called when own ID present', () {
      var confirmed = false;
      final listener = ReceiptListener(
        myStudentId: 5,
        onConfirmed: () => confirmed = true,
      );
      listener.onLedgerChunkReceived([1, 2, 5]);
      expect(confirmed, isTrue);
    });

    test('onConfirmed not called without own ID', () {
      var confirmed = false;
      final listener = ReceiptListener(
        myStudentId: 5,
        onConfirmed: () => confirmed = true,
      );
      listener.onLedgerChunkReceived([1, 2, 3]);
      expect(confirmed, isFalse);
    });

    test('IDs accumulate across multiple chunks', () {
      var confirmed = false;
      final listener = ReceiptListener(
        myStudentId: 5,
        onConfirmed: () => confirmed = true,
      );
      listener.onLedgerChunkReceived([1, 2]);
      expect(confirmed, isFalse);
      listener.onLedgerChunkReceived([3, 4]);
      expect(confirmed, isFalse);
      listener.onLedgerChunkReceived([5]);
      expect(confirmed, isTrue);
    });
  });
}
