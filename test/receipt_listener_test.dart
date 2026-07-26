import 'package:flutter_test/flutter_test.dart';
import 'package:roomify/core/receipt_listener.dart';

void main() {
  group('ReceiptListener', () {
    test('onConfirmed called when own ID present and hash matches', () {
      var confirmed = false;
      final listener = ReceiptListener(
        myStudentId: 5,
        onConfirmed: () => confirmed = true,
      );
      listener.onLedgerChunkReceived([1, 2, 5], 42, 42);
      expect(confirmed, isTrue);
    });

    test('onConfirmed not called without own ID', () {
      var confirmed = false;
      final listener = ReceiptListener(
        myStudentId: 5,
        onConfirmed: () => confirmed = true,
      );
      listener.onLedgerChunkReceived([1, 2, 3], 42, 42);
      expect(confirmed, isFalse);
    });

    test('onConfirmed not called on hash mismatch', () {
      var confirmed = false;
      final listener = ReceiptListener(
        myStudentId: 5,
        onConfirmed: () => confirmed = true,
      );
      listener.onLedgerChunkReceived([1, 2, 5], 42, 99);
      expect(confirmed, isFalse);
    });

    test('IDs accumulate across multiple chunks', () {
      var confirmed = false;
      final listener = ReceiptListener(
        myStudentId: 5,
        onConfirmed: () => confirmed = true,
      );
      listener.onLedgerChunkReceived([1, 2], 42, 42);
      expect(confirmed, isFalse);
      listener.onLedgerChunkReceived([3, 4], 42, 42);
      expect(confirmed, isFalse);
      listener.onLedgerChunkReceived([5], 42, 42);
      expect(confirmed, isTrue);
    });
  });
}
