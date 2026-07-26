import 'package:flutter_test/flutter_test.dart';
import 'package:roomify/core/totp_service.dart';

void main() {
  group('TotpService', () {
    const secret = 'JBSWY3DPEHPK3PXP';
    late TotpService service;

    setUp(() {
      service = const TotpService(secret);
    });

    test('currentTotpHash returns a 6-digit int', () {
      final hash = service.currentTotpHash();
      expect(hash, greaterThanOrEqualTo(0));
      expect(hash, lessThan(1000000));
    });

    test('isValid returns true for the same hash', () {
      final at = DateTime(2025, 6, 1, 12, 0, 0);
      final hash = service.currentTotpHash(at: at);
      expect(service.isValid(hash, at: at), isTrue);
    });

    test('isValid returns false for a random wrong hash', () {
      final at = DateTime(2025, 6, 1, 12, 0, 0);
      expect(service.isValid(999999, at: at), isFalse);
    });

    test('isValid tolerates ±30 second clock skew', () {
      final at = DateTime(2025, 6, 1, 12, 0, 0);
      final hash = service.currentTotpHash(at: at);
      expect(
        service.isValid(hash, at: at.subtract(const Duration(seconds: 25))),
        isTrue,
      );
      expect(
        service.isValid(hash, at: at.add(const Duration(seconds: 25))),
        isTrue,
      );
    });
  });
}
