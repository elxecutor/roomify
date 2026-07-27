class TestRunMetrics {
  final String testId;
  final DateTime timestamp;
  final int numStudents;
  final int attendanceLogged;
  final List<double> latenciesSeconds;
  final int collisionDetected;
  final int collisionRecovered;
  final int deadZoneStudents;
  final int panicShoutTriggered;

  const TestRunMetrics({
    required this.testId,
    required this.timestamp,
    required this.numStudents,
    required this.attendanceLogged,
    required this.latenciesSeconds,
    required this.collisionDetected,
    required this.collisionRecovered,
    required this.deadZoneStudents,
    required this.panicShoutTriggered,
  });

  double get successRate => numStudents == 0 ? 0 : attendanceLogged / numStudents;

  double get averageLatency => latenciesSeconds.isEmpty
      ? 0
      : latenciesSeconds.reduce((a, b) => a + b) / latenciesSeconds.length;

  double get p99Latency {
    if (latenciesSeconds.isEmpty) return 0;
    final sorted = [...latenciesSeconds]..sort();
    final idx = (sorted.length * 0.99).floor().clamp(0, sorted.length - 1);
    return sorted[idx];
  }

  double get collisionRecoveryRate =>
      collisionDetected == 0 ? 1.0 : collisionRecovered / collisionDetected;

  bool get passed =>
      successRate >= 0.97 && p99Latency <= 30 && collisionRecoveryRate >= 0.95;

  Map<String, dynamic> toJson() => {
        'testID': testId,
        'timestamp': timestamp.toIso8601String(),
        'environment': {'numStudents': numStudents},
        'results': {
          'attendanceLogged': attendanceLogged,
          'successRate': successRate,
          'averageLatency': averageLatency,
          'p99Latency': p99Latency,
          'collisionDetected': collisionDetected,
          'collisionRecovered': collisionRecovered,
          'deadZoneStudents': deadZoneStudents,
          'panicShoutTriggered': panicShoutTriggered,
        },
      };
}
