import 'package:flutter_test/flutter_test.dart';
import 'package:roomify/core/foreground_enforcer.dart';

void main() {
  group('ForegroundEnforcer', () {
    test('constructor adds observer without throwing', () {
      TestWidgetsFlutterBinding.ensureInitialized();
      final enforcer = ForegroundEnforcer(
        onBackgrounded: () {},
        onForegrounded: () {},
      );
      expect(enforcer, isNotNull);
      enforcer.dispose();
    });

    test('dispose removes observer', () {
      TestWidgetsFlutterBinding.ensureInitialized();
      final enforcer = ForegroundEnforcer(
        onBackgrounded: () {},
        onForegrounded: () {},
      );
      expect(() => enforcer.dispose(), returnsNormally);
    });
  });
}
