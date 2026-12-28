import 'dart:convert';

import 'gateway.dart';
import 'models.dart';

class OpenUiPreview {
  const OpenUiPreview({
    required this.attachments,
    required this.nodes,
    required this.tree,
    required this.isDelivery,
    this.media,
    this.liveOwner,
  });

  final List<ChatAttachment> attachments;
  final List<Json> nodes;
  final Json? tree;
  final bool isDelivery;
  final DeliveryMedia? media;
  final String? liveOwner;

  String? get label => isDelivery
      ? '文件交付'
      : nodes.isEmpty
          ? null
          : '查看卡片';
}

const _visibleStates = {'complete', 'waiting_input'};

Json? mergeOpenUiDelta(Json? current, Json update) {
  final id = text(update['tree_id']);
  if (id == null) return current;
  final patch = update['patch'] == true;
  if (patch && current?['tree_id'] != id) return current;
  final priorState = patch ? (current?['state']) : null;
  final state = update['state'] ?? priorState ?? 'streaming';
  if (state != 'streaming' && !_visibleStates.contains(state)) return current;
  final nodes = <String, Json>{
    if (patch)
      for (final item in objects(current?['nodes']))
        if (text(item['id']) case final String nodeId) nodeId: item,
  };
  for (final incoming in objects(update['nodes']).take(24)) {
    final nodeId = text(incoming['id']);
    if (nodeId == null || (nodes.length == 24 && !nodes.containsKey(nodeId))) {
      continue;
    }
    final prior = nodes[nodeId];
    nodes[nodeId] = prior == null
        ? incoming
        : {
            ...prior,
            ...incoming,
            'props': {...object(prior['props']), ...object(incoming['props'])},
          };
  }
  final next = <String, Object?>{
    'tree_id': id,
    'state': state,
    'nodes': nodes.values.toList(growable: false),
  };
  return jsonEncode(next).length <= 256 * 1024 ? next : current;
}

OpenUiPreview previewOpenUi(Json? tree, Gateway gateway,
    {List<ChatAttachment> attachments = const [],
    Iterable<ChatAttachment> deliveryFiles = const [],
    String? liveOwner}) {
  final input = _visibleStates.contains(tree?['state'])
      ? objects(tree?['nodes'])
      : const <Json>[];
  final nodes = [
    for (final (index, node) in input.take(24).indexed)
      if (_documentNode(node, index) case final Json view) view,
  ];
  final initial =
      tree?['state'] == 'complete' ? _deliveryState(tree, input) : null;
  final isDelivery = initial != null &&
      attachments.any(
          (item) => gateway.deliverableId(item) == initial['deliverable_id']);
  return OpenUiPreview(
    attachments: attachments,
    liveOwner: liveOwner,
    nodes: nodes,
    tree: nodes.isEmpty ? null : tree,
    isDelivery: isDelivery,
    media: isDelivery
        ? deliveryFiles
            .where(attachments.contains)
            .map((item) => gateway.bindDelivery(item, initial))
            .whereType<DeliveryMedia>()
            .firstOrNull
        : null,
  );
}

// Display identity only. A bare file_id can refer to multiple extensions,
// and a display name is not a storage identity. Never use this to grant media
// access: playback still requires the original matching successful tool call.
String? _presentedFileKey(ChatAttachment file, Gateway gateway) {
  final url = file.url;
  if (url == null || url.trim().isEmpty) {
    // A legacy result can carry only a stored path. Do not interpret a
    // display name or an arbitrary upload path as a deliverable.
    final path = file.filePath?.replaceAll('\\', '/');
    if (path == null ||
        path.contains('://') ||
        path.split('/').any((part) => part == '.' || part == '..')) {
      return null;
    }
    final match = RegExp(
            r'(?:^|/)(workspace/deliverables/([0-9a-f]{16})\.[A-Za-z0-9]{1,12})$')
        .firstMatch(path);
    if (match == null) return null;
    final id = file.fileId;
    if (id != null && id != match[2] && id != path.split('/').last) return null;
    return 'local:${match[1]}';
  }
  if (gateway.deliverableId(file) == null) return 'url:$url';
  // deliverableId validated the origin and the entire stored path, including
  // its extension. The returned ID alone would lose that extension.
  return 'local:${Uri.parse(url).queryParameters['path']}';
}

/// Stored present_ui calls and file-producing tool results precede the answer.
/// Tool entries override only the visible attachments, never the original row.
Map<Message, OpenUiPreview> projectOpenUi(
    Iterable<Message> messages, Gateway gateway,
    {Map<String, Json> updates = const {}}) {
  final previews = <Message, OpenUiPreview>{};
  final delivered = <Message, bool>{};
  final fileSend = <String, ChatAttachment>{};
  var pageStartsWithResults = true;
  final calls = <String, String?>{};
  Json? tree;
  Json? live;
  String? liveOwner;
  for (final message in messages) {
    switch (message.role) {
      case 'user':
        pageStartsWithResults = false;
        tree = null;
        liveOwner = message.requestId;
        live = updates[liveOwner];
        delivered.clear();
        fileSend.clear();
        calls.clear();
      case 'tool':
        final id = message.toolCallId;
        final name = id == null ? message.toolName : calls.remove(id);
        final source = _successfulFileSend(message, name);
        // An older page can later supply the missing call. A named result at
        // the page boundary is sufficient for display, never for playback.
        if (message.attachments.isEmpty) continue;
        delivered[message] = source ||
            (pageStartsWithResults &&
                _successfulFileSend(message, message.toolName));
        for (final item in message.attachments) {
          if (source) {
            fileSend[item.key] = item;
          } else {
            fileSend.remove(item.key);
          }
        }
      case 'assistant':
        pageStartsWithResults = false;
        calls.clear();
        for (final call in message.toolCalls) {
          final id = text(call['id']);
          final fields =
              call['function'] is Json ? object(call['function']) : call;
          if (id != null) {
            calls[id] = calls.containsKey(id) ? null : text(fields['name']);
          }
          tree = _presentedTree(call) ?? tree;
        }
        if (message.toolCalls.isNotEmpty) continue;
        final files = <Object, ChatAttachment>{
          for (final item in message.attachments)
            (_presentedFileKey(item, gateway) ?? item): item,
        };
        final completed = message.deliveryComplete &&
            const {null, 'ok', 'completed', 'complete', 'success', 'done'}
                .contains(message.status);
        for (final MapEntry(key: step, value: fold) in delivered.entries) {
          if (step.runId != null &&
              message.runId != null &&
              step.runId != message.runId) {
            for (final item in step.attachments) {
              if (identical(fileSend[item.key], item)) {
                fileSend.remove(item.key);
              }
            }
            continue;
          }
          if (!fold) {
            // Other tools keep both their normal promotion and their own details.
            for (final item in step.attachments) {
              files.putIfAbsent(
                  _presentedFileKey(item, gateway) ?? item, () => item);
            }
            continue;
          }
          if (!completed) continue;
          final remaining = <ChatAttachment>[];
          for (final item in step.attachments) {
            final key = _presentedFileKey(item, gateway);
            // Older servers leave all files on the tool. If the answer
            // supplies its own list, keep every unmatched item on the tool.
            if (key != null && message.attachments.isEmpty) files[key] = item;
            if (key == null || !files.containsKey(key)) remaining.add(item);
          }
          if (remaining.length != step.attachments.length) {
            previews[step] =
                previewOpenUi(null, gateway, attachments: remaining);
          }
        }
        final liveVisible = _visibleStates.contains(live?['state']);
        final preview = previewOpenUi(liveVisible ? live : tree, gateway,
            // Some runtimes also persist the attachment on the answer.
            // Match that copy by its storage fields, never by name alone.
            deliveryFiles: completed
                ? files.values
                    .where((file) => _sameDelivery(fileSend[file.key], file))
                : const [],
            attachments: files.values.toList(growable: false),
            liveOwner: liveVisible ? liveOwner : null);
        if ((delivered.isNotEmpty && files.isNotEmpty) ||
            preview.label != null) {
          previews[message] = preview;
        }
        tree = null;
        live = null;
        delivered.clear();
        fileSend.clear();
      default:
        // A system or unknown row separates folds.
        pageStartsWithResults = false;
        delivered.clear();
        fileSend.clear();
        calls.clear();
        tree = null;
        live = null;
    }
  }
  return previews;
}

bool _successfulFileSend(Message row, String? name) {
  if (name != 'file_send' ||
      (row.toolName != null && row.toolName != name) ||
      !row.deliveryComplete ||
      (row.status != null && row.status != 'ok')) {
    return false;
  }
  final result = row.body.trim();
  return !result.startsWith('Error:') &&
      result !=
          'Tool not loaded in this request. Use capability_find and the appropriate loader first.';
}

bool _sameDelivery(ChatAttachment? result, ChatAttachment file) =>
    result != null &&
    result.url == file.url &&
    result.filePath == file.filePath &&
    result.fileId == file.fileId &&
    result.size == file.size &&
    result.mime == file.mime;

Json? _presentedTree(Json call) {
  final function = call['function'] is Json ? object(call['function']) : call;
  if (function['name'] != 'present_ui') return null;
  final arguments = function['arguments'];
  try {
    final decoded =
        object(arguments is String ? jsonDecode(arguments) : arguments);
    final tree = decoded['tree'] is Json ? object(decoded['tree']) : decoded;
    return text(tree['tree_id']) != null &&
            tree['state'] == 'complete' &&
            tree['patch'] != true
        ? tree
        : null;
  } on FormatException {
    return null;
  }
}

Json? _documentNode(Json node, int index) {
  if (text(node['id']) == null) return null;
  final props =
      node['props'] is Json ? object(node['props']) : const <String, Object?>{};
  final type = node['type'];
  final values = switch (type) {
    'Markdown' when text(props['text']) != null => {
        'text': _clipped(text(props['text'])!, 16384),
      },
    'Actions' => _choices(text(node['id'])!, props, node['policy']),
    'List' when props['items'] is List => {
        'items': [
          for (final item in (props['items'] as List).take(48))
            if (_listItem(item) case final String label) label,
        ],
      },
    'Table' => _table(props),
    'Citation' => _citation(props),
    _ => null,
  };
  if (values == null) return null;
  return {
    'type': type,
    'index': index,
    'title':
        _clipped(text(props['title']) ?? text(props['heading']) ?? '', 250),
    'caption': _clipped(text(props['caption']) ?? '', 500),
    ...values,
  };
}

Json? _choices(String nodeId, Json props, Object? policy) {
  final items = props['items'];
  if (items is! List) return null;
  final choices = <Json>[];
  final used = <String>{};
  final selected =
      text(props['selected_id'] ?? props['selectedId'] ?? props['selected']);
  for (final (index, item) in items.take(40).indexed) {
    final fields = item is Json ? item : const <String, Object?>{};
    final id = text(fields['id'])?.trim() ?? '$nodeId:$index';
    final label = (text(fields['label'] ?? fields['text'] ?? fields['title']) ??
            text(item) ??
            text(fields['id']))
        ?.trim();
    if (id.isEmpty ||
        id.length > 250 ||
        label == null ||
        label.isEmpty ||
        !used.add(id)) {
      continue;
    }
    choices.add({
      'id': id,
      'label': _clipped(label, 250),
      'hint':
          _clipped(text(fields['description'] ?? fields['detail']) ?? '', 500),
      'selected': id == selected || fields['selected'] == true,
    });
  }
  if (choices.isEmpty) return null;
  return {
    'nodeId': nodeId,
    'prompt': _clipped(text(props['prompt'] ?? props['question']) ?? '', 500),
    'singleUse': props['single_use'] == true ||
        props['singleUse'] == true ||
        props['variant'] == 'quick_reply' ||
        props['style'] == 'quick_reply',
    'readOnly': const {'readonly', 'read_only', 'static', 'none', 'disabled'}
        .contains(text(policy)?.trim().toLowerCase()),
    'choices': choices,
  };
}

String? _listItem(Object? value) {
  final label = value is Json
      ? text(value['label']) ?? text(value['text'])
      : value is String || value is num || value is bool
          ? value.toString()
          : null;
  return label == null ? null : _clipped(label, 500);
}

Json? _citation(Json props) {
  final label =
      text(props['title']) ?? text(props['label']) ?? text(props['source']);
  return label == null ? null : {'label': _clipped(label, 500)};
}

Json? _table(Json props) {
  final columns = props['columns'] is List
      ? (props['columns'] as List).take(12).map(_cell).toList()
      : const <String>[];
  final body = props['rows'] is List ? props['rows'] as List : const [];
  if (columns.isEmpty && body.isEmpty) return null;
  return {
    'header': columns.isNotEmpty,
    'rows': [
      if (columns.isNotEmpty) columns,
      for (final row in body.take(40))
        row is List ? row.take(12).map(_cell).toList() : [_cell(row)],
    ],
  };
}

String _cell(Object? value) => _clipped(
    value == null
        ? ''
        : value is String
            ? value
            : jsonEncode(value),
    320);

String _clipped(String value, int length) => value.length <= length
    ? value
    : String.fromCharCodes(value.runes.take(length));

Json? _deliveryState(Json? tree, List<Json> nodes) {
  if (nodes.length != 1 || tree?['patch'] == true) return null;
  final node = nodes.single;
  if (node['id'] != 'file-send-card' || node['type'] != 'WebWidget') {
    return null;
  }
  final props = node['props'];
  if (props is! Json ||
      const {'readonly', 'read_only', 'static', 'none', 'disabled'}
          .contains(text(node['policy'])?.trim().toLowerCase()) ||
      (props['allow_actions'] ?? props['allowActions'] ?? true) != true ||
      !const ['html', 'markup', 'source', 'content']
          .any((key) => text(props[key])?.trim().isNotEmpty == true)) {
    return null;
  }
  final initial =
      props['initial_state'] ?? props['initialState'] ?? props['state'];
  if (initial is! Json) return null;
  final id = text(initial['deliverable_id']);
  if (id == null ||
      !RegExp(r'^[0-9a-f]{16}$').hasMatch(id) ||
      initial.containsKey('file_url') ||
      tree?['tree_id'] != 'file-send-$id') {
    return null;
  }
  return initial;
}
