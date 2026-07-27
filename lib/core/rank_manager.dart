import 'dart:async';

class RankManager {
  int? _myRank;
  DateTime? _lastRankUpdate;

  final _rankController = StreamController<int?>.broadcast();
  Stream<int?> get rankStream => _rankController.stream;

  int? get currentRank => _myRank;

  RankManager();

  RankManager.professor() : _myRank = 0, _lastRankUpdate = DateTime.now();

  static const Duration rankStaleAfter = Duration(seconds: 8);

  void onHeardRank(int peerRank) {
    final candidateRank = peerRank + 1;
    if (_myRank == null || candidateRank < _myRank!) {
      _myRank = candidateRank;
      _lastRankUpdate = DateTime.now();
      _rankController.add(_myRank);
    } else if (candidateRank == _myRank) {
      _lastRankUpdate = DateTime.now();
    }
  }

  bool get isRankStale {
    if (_lastRankUpdate == null) return true;
    return DateTime.now().difference(_lastRankUpdate!) > rankStaleAfter;
  }

  bool shouldAcceptAndForward({required int senderRank}) {
    if (_myRank == null) return false;
    return _myRank! < senderRank;
  }

  void dispose() => _rankController.close();
}
