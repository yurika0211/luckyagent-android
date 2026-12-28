typedef Json = Map<String, Object?>;

Json object(Object? value) =>
    value is Map<String, Object?> ? value : throw const FormatException();

List<Json> objects(Object? value) =>
    value is List ? value.map(object).toList(growable: false) : const [];

String? text(Object? value) =>
    value is String && value.isNotEmpty ? value : null;

String requiredString(Json value, String field) =>
    text(value[field]) ?? (throw const FormatException());

class Computer {
  Computer({
    required this.id,
    required this.address,
    required this.key,
    required this.bearer,
    this.name,
  });

  factory Computer.fromJson(Json value) => Computer(
        id: idValue(value),
        address: parseAddress(requiredString(value, 'address')),
        key: requiredString(value, 'key'),
        bearer: value['bearer'] == true,
        name: text(value['name']),
      );

  static String idValue(Json value) {
    final result = requiredString(value, 'id');
    if (!RegExp(r'^[a-zA-Z0-9_-]+$').hasMatch(result)) {
      throw const FormatException();
    }
    return result;
  }

  final String id;
  final Uri address;
  final String key;
  final bool bearer;
  final String? name;

  static Uri parseAddress(String input) {
    final uri = Uri.tryParse(input.trim());
    if (uri == null ||
        (uri.scheme != 'https' && uri.scheme != 'http') ||
        uri.host.isEmpty ||
        uri.userInfo.isNotEmpty ||
        uri.hasQuery ||
        uri.hasFragment) {
      throw const FormatException('请输入完整的 HTTP 或 HTTPS 服务地址');
    }
    return uri.replace(path: uri.path.replaceFirst(RegExp(r'/+$'), ''));
  }

  Uri endpoint(List<String> path, [Map<String, String>? query]) =>
      address.replace(
          pathSegments: [...address.pathSegments, ...path],
          queryParameters: query);

  bool hasSameCredentials(Uri other, String secret, bool useBearer) =>
      address == other && key == secret && bearer == useBearer;

  Json toJson() => {
        'id': id,
        'address': address.toString(),
        'key': key,
        'bearer': bearer,
        if (name != null) 'name': name,
      };
}

class SessionRecap {
  const SessionRecap(this.body, this.updatedAt);

  final String body;
  final DateTime? updatedAt;

  static SessionRecap? fromJson(Json value) {
    final body = text(value['recap'])?.trim();
    if (body == null || body.isEmpty) return null;
    final stamp = text(value['recap_updated_at']);
    return SessionRecap(body, stamp == null ? null : DateTime.tryParse(stamp));
  }

  String get label {
    if (RegExp(r'[\u3040-\u30ff]').hasMatch(body)) return '振り返り';
    if (RegExp(r'[\uac00-\ud7af]').hasMatch(body)) return '돌아보기';
    if (RegExp(r'[\u4e00-\u9fff]').hasMatch(body)) return '回顾';
    return 'Recap';
  }

  String get firstLine {
    final end = body.indexOf(RegExp(r'[\r\n]'));
    return end < 0 ? body : body.substring(0, end).trimRight();
  }
}

class Session {
  Session.fromJson(Json value)
      : id = text(value['id']) ?? (throw const FormatException()),
        title = text(value['title']) ?? '未命名会话',
        recap = SessionRecap.fromJson(value);

  final String id;
  final String title;
  final SessionRecap? recap;
}

class ChatAttachment {
  ChatAttachment.fromJson(Json value)
      : type = text(value['type']) ?? 'file',
        name = text(value['file_name']) ?? '附件',
        fileId = text(value['file_id']),
        filePath = text(value['file_path']),
        url = text(value['file_url']),
        mime = text(value['mime_type']),
        size = value['file_size'] is int ? value['file_size'] as int : null;

  final String type, name;
  final String? fileId, filePath, url, mime;
  final int? size;

  String get key => fileId ?? filePath ?? url ?? name;
  bool get canSend => fileId != null || filePath != null;

  static List<ChatAttachment> list(Object? value) => value is List
      ? value
          .whereType<Json>()
          .map(ChatAttachment.fromJson)
          .toList(growable: false)
      : const [];

  Json toJson() => {
        'type': type,
        'file_name': name,
        if (fileId != null) 'file_id': fileId,
        if (filePath != null) 'file_path': filePath,
        if (url != null) 'file_url': url,
        if (mime != null) 'mime_type': mime,
        if (size != null) 'file_size': size,
      };
}

class Message {
  Message.fromJson(Json value, this.position)
      : stableId = text(value['id']),
        requestId = text(value['client_message_id']),
        runId = text(value['run_id']),
        role = text(value['role']) ?? '',
        body = text(value['content']) ?? '',
        blobHash = text(value['blob_hash']),
        toolCalls = objects(value['tool_calls']),
        attachments = ChatAttachment.list(value['attachments']),
        toolName = text(value['name']),
        toolCallId = text(value['tool_call_id']),
        status = text(value['status']),
        deliveryComplete = value['streaming'] != true &&
            value['interrupted'] != true &&
            value['success'] != false &&
            value['tool_success'] != false,
        preview = value['content_truncated'] == true ||
            value['blob_hash'] != null ||
            _truncation.hasMatch(text(value['content']) ?? '');

  final int position;
  final String? stableId;
  final String? requestId;
  final String? runId;
  final String role;
  final String body;
  final String? blobHash;
  final String? toolName;
  final String? toolCallId;
  final String? status;
  final bool deliveryComplete;
  final List<Json> toolCalls;
  final List<ChatAttachment> attachments;
  final bool preview;

  bool get isFinalAssistant =>
      role == 'assistant' &&
      toolCalls.isEmpty &&
      deliveryComplete &&
      const <String?>{null, 'ok', 'completed'}.contains(status?.toLowerCase());

  static final _truncation = RegExp(
      r'\n\n\.\.\.\[truncated \d+ chars; pass include=full for complete body\]\.\.\.$');

  bool get opensReader =>
      preview ||
      body.length > 3000 ||
      body.contains('\n|') ||
      toolCalls.isNotEmpty ||
      role == 'tool';

  bool matchesFull(Message full) {
    if (role != full.role) return false;
    if (stableId != null) return stableId == full.stableId;
    if (blobHash != null && full.blobHash != null) {
      return blobHash == full.blobHash;
    }
    if (position != full.position) return false;
    final prefix = body.replaceFirst(_truncation, '');
    return preview && prefix.isNotEmpty
        ? full.body.startsWith(prefix)
        : full.body == body;
  }
}

class HistoryPage {
  HistoryPage.fromJson(Json value, {required this.offset, required int limit})
      : recap = SessionRecap.fromJson(value) {
    final rows = objects(value['messages']);
    final count = value['message_count'];
    final before = count is int ? count - offset - rows.length : null;
    // The wire offset counts backwards from the newest end. Keep chronological
    // positions for older servers whose history rows do not include message IDs.
    total = count is int ? count : null;
    messages = [
      for (var i = 0; i < rows.length; i++)
        Message.fromJson(rows[i], (before ?? -offset - rows.length) + i),
    ];
    hasMore = rows.isNotEmpty &&
        switch (value['has_more']) {
          final bool more => more,
          _ => before == null ? rows.length == limit : before > 0,
        };
    truncated = value['content_truncated'] == true;
  }

  final int offset;
  final SessionRecap? recap;
  late final int? total;
  late final List<Message> messages;
  late final bool hasMore;
  late final bool truncated;

  int get nextOffset => offset + messages.length;
}

class Approval {
  Approval.fromJson(Json value)
      : id = text(value['id']) ??
            text(value['request_id']) ??
            (throw const FormatException()),
        provider = text(value['provider']) ?? 'runtime',
        sessionId = text(value['session_id']) ?? text(value['thread_id']),
        summary = text(value['summary']) ?? text(value['reason']) ?? '等待确认',
        method = text(value['method']),
        options = [
          for (final option in objects(value['options']))
            if (text(option['id']) != null && text(option['label']) != null)
              option,
        ];

  final String id;
  final String provider;
  final String? sessionId;
  final String summary;
  final String? method;
  final List<Json> options;

  String get token => '$provider:$id';
  bool get needsSecureInput => method == 'credential';

  Json get view => {
        'token': token,
        'title': '审批',
        'summary': summary,
        'session': sessionId ?? '',
        'secure': false,
        'options': [
          if (!needsSecureInput)
            for (final option in options)
              {
                'id': option['id'],
                'label': option['label'],
                'declines':
                    option['kind'] == 'decline' || option['kind'] == 'cancel',
                'requiresInput':
                    option['kind'] == 'submit' || option['id'] == 'submit',
              },
        ],
        'input': method == 'input' ||
            options
                .any((opt) => opt['kind'] == 'submit' || opt['id'] == 'submit'),
      };
}

class CronJob {
  CronJob.fromJson(Json value)
      : id = text(value['id']) ?? (throw const FormatException()),
        name = text(value['name']) ?? text(value['title']) ?? '定时任务',
        enabled = value['enabled'] == true ||
            const {'idle', 'active', 'scheduled', 'running'}
                .contains(value['status']);

  final String id;
  final String name;
  final bool enabled;
}

class GatewayException implements Exception {
  const GatewayException(this.message);

  final String message;

  @override
  String toString() => message;
}

String displayError(Object error) =>
    error is GatewayException ? error.message : '操作失败，请检查连接或稍后重试';
