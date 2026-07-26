import 'package:flutter_test/flutter_test.dart';
import 'package:roomify/core/rank_manager.dart';

void main() {
  group('RankManager', () {
    test('default rank is null', () {
      final rm = RankManager();
      expect(rm.currentRank, isNull);
    });

    test('onHeardRank(0) sets rank to 1', () {
      final rm = RankManager();
      rm.onHeardRank(0);
      expect(rm.currentRank, 1);
    });

    test('onHeardRank(10) when rank is 3 does not lower rank', () {
      final rm = RankManager();
      rm.onHeardRank(2);
      expect(rm.currentRank, 3);
      rm.onHeardRank(10);
      expect(rm.currentRank, 3);
    });

    test('shouldAcceptAndForward returns true when our rank < sender rank', () {
      final rm = RankManager();
      rm.onHeardRank(2);
      expect(rm.currentRank, 3);
      expect(rm.shouldAcceptAndForward(senderRank: 5), isTrue);
    });

    test('shouldAcceptAndForward returns false when our rank >= sender rank',
        () {
      final rm = RankManager();
      rm.onHeardRank(2);
      expect(rm.currentRank, 3);
      expect(rm.shouldAcceptAndForward(senderRank: 1), isFalse);
      expect(rm.shouldAcceptAndForward(senderRank: 3), isFalse);
    });

    test('professor constructor sets rank to 0', () {
      final rm = RankManager.professor();
      expect(rm.currentRank, 0);
    });
  });
}
