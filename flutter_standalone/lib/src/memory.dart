import 'models.dart';

/// A server recall result. These entries and queries are never persisted.
class MemoryEntry {
  MemoryEntry.fromJson(Json row)
      : id = text(row['id']),
        category = text(row['category']) ?? '默认分类',
        content = text(row['content'])?.trim() ?? '',
        tier = text(row['tier']),
        importance = switch (row['importance']) {
          final num n when n.isFinite => n,
          _ => null,
        },
        tags = switch (row['tags']) {
          final List tags => tags.whereType<String>().toList(growable: false),
          _ => const [],
        },
        stateKey = text(row['state_key']),
        stateValue = text(row['state_value']);

  final String? id, tier, stateKey, stateValue;
  final String category, content;
  final num? importance;
  final List<String> tags;

  static const defaultQuery = 'project';
  static String normalizeQuery(String input) =>
      input.trim().isEmpty ? defaultQuery : input.trim();

  static List<MemoryEntry> fromResponse(Json response) {
    // The Android client prefers non-empty results, then legacy entries.
    for (final name in ['results', 'entries']) {
      final rows = response[name];
      if (rows == null) continue;
      if (rows is! List) throw const GatewayException('无法读取记忆条目');
      if (rows.isNotEmpty) {
        return rows
            .map((row) => MemoryEntry.fromJson(object(row)))
            .toList(growable: false);
      }
    }
    return const [];
  }
}
