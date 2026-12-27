/// Reassemble only against the exact snapshot acknowledged by this engine.
/// Throw on a stale or malformed delta so TaskDetailHost can fall back safely.
Map expandChatSnapshot(Map next, Map? previous) {
  if (!next.containsKey('chatBaseVersion')) return next;
  final base = next['chatBaseVersion'];
  if (base is! int ||
      base <= 0 ||
      next['page'] != 'chat' ||
      previous == null ||
      previous['page'] != 'chat' ||
      previous['version'] != base ||
      (next['version'] as int) <= base) {
    throw const FormatException('Stale chat snapshot');
  }
  final oldHistory = previous['history'] as Map;
  final result = Map.of(next)..remove('chatBaseVersion');
  if (!result.containsKey('thumbnails')) {
    result['thumbnails'] = previous['thumbnails'] as Map;
  }
  if (result.containsKey('history')) {
    final oldRows = oldHistory['rows'] as List;
    final history = result['history'] as Map;
    Map resolve(Object? row) {
      if (row is Map) return row;
      if (row is! int || row < 0 || row >= oldRows.length) {
        throw const FormatException('Invalid chat row reference');
      }
      return oldRows[row] as Map;
    }

    result['history'] = {
      ...history,
      'rows': (history['rows'] as List).map(resolve).toList(growable: false),
    };
  } else {
    result['history'] = oldHistory;
  }
  return result;
}
