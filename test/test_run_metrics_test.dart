import 'package:flutter_test/flutter_test.dart';
import 'package:roomify/core/test_run_metrics.dart';

void main() {
  group('TestRunMetrics', () {
    final base = TestRunMetrics(
      testId: 'test-001',
      timestamp: DateTime(2025, 1, 1),
      numStudents: 100,
      attendanceLogged: 99,
      latenciesSeconds: const [1, 2, 3, 4, 5, 30],
      collisionDetected: 10,
      collisionRecovered: 9,
      deadZoneStudents: 0,
      panicShoutTriggered: 0,
    );

    test('successRate is attendanceLogged / numStudents', () {
      expect(base.successRate, 0.99);
    });

    test('p99Latency correctly computes 99th percentile', () {
      final m = TestRunMetrics(
        testId: '',
        timestamp: DateTime(2025, 1, 1),
        numStudents: 10,
        attendanceLogged: 10,
        latenciesSeconds: const [1, 2, 3, 4, 5, 6, 7, 8, 9, 100],
        collisionDetected: 0,
        collisionRecovered: 0,
        deadZoneStudents: 0,
        panicShoutTriggered: 0,
      );
      final sorted = [1, 2, 3, 4, 5, 6, 7, 8, 9, 100];
      final idx = (sorted.length * 0.99).floor().clamp(0, sorted.length - 1);
      expect(m.p99Latency, sorted[idx]);
    });

    test('passed returns false below 97% threshold', () {
      final low = TestRunMetrics(
        testId: '',
        timestamp: DateTime(2025, 1, 1),
        numStudents: 100,
        attendanceLogged: 96,
        latenciesSeconds: const [1, 2, 3],
        collisionDetected: 0,
        collisionRecovered: 0,
        deadZoneStudents: 0,
        panicShoutTriggered: 0,
      );
      expect(low.passed, isFalse);
    });

    test('toJson contains expected keys', () {
      final json = base.toJson();
      expect(json.keys, containsAll(['testID', 'timestamp', 'environment', 'results']));
      final results = json['results'] as Map<String, dynamic>;
      expect(results.keys, containsAll([
        'attendanceLogged',
        'successRate',
        'averageLatency',
        'p99Latency',
        'collisionDetected',
        'collisionRecovered',
        'deadZoneStudents',
        'panicShoutTriggered',
      ]));
    });
  });
}
