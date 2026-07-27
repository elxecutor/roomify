class ReceiptListener {
  final int myStudentId;
  final void Function() onConfirmed;

  ReceiptListener({required this.myStudentId, required this.onConfirmed});

  final Set<int> _seenIds = {};

  void onLedgerChunkReceived(List<int> idsInChunk) {
    _seenIds.addAll(idsInChunk);
    if (_seenIds.contains(myStudentId)) {
      onConfirmed();
    }
  }
}
