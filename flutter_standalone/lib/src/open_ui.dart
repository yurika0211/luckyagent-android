import 'dart:convert';

import 'gateway.dart';
import 'models.dart';

class OpenUiPreview {
  const OpenUiPreview({
    required this.attachments,
    required this.nodes,
    required this.tree,
    required this.isDelivery,
  });

  final List<ChatAttachment> attachments;
  final List<Json> nodes;
  final Json? tree;
  final bool isDelivery;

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
    {List<ChatAttachment> attachments = const []}) {
  final input = _visibleStates.contains(tree?['state'])
      ? objects(tree?['nodes'])
      : const <Json>[];
  final nodes = [
    for (final (index, node) in input.take(24).indexed)
      if (_documentNode(node, index) case final Json view) view,
  ];
  return OpenUiPreview(
    attachments: attachments,
    nodes: nodes,
    tree: nodes.isEmpty ? null : tree,
    isDelivery: tree?['state'] == 'complete' &&
        _matchesDelivery(tree, input, attachments, gateway),
  );
}

/// Stored present_ui calls and file-producing tool results precede the answer.
Map<Message, OpenUiPreview> projectOpenUi(
    Iterable<Message> messages, Gateway gateway,
    {Map<String, Json> updates = const {}}) {
  final previews = <Message, OpenUiPreview>{};
  final delivered = <String, ChatAttachment>{};
  Json? tree;
  Json? live;
  for (final message in messages) {
    switch (message.role) {
      case 'user':
        tree = null;
        live = updates[message.requestId];
        delivered.clear();
      case 'tool':
        for (final item in message.attachments) {
          delivered[item.key] = item;
        }
      case 'assistant':
        for (final call in message.toolCalls) {
          tree = _presentedTree(call) ?? tree;
        }
        if (message.toolCalls.isNotEmpty) continue;
        final files = {
          ...delivered,
          for (final item in message.attachments) item.key: item,
        }.values.toList(growable: false);
        final selected = _visibleStates.contains(live?['state']) ? live : tree;
        final preview = previewOpenUi(selected, gateway, attachments: files);
        if (delivered.isNotEmpty || preview.label != null) {
          previews[message] = preview;
        }
        tree = null;
        live = null;
        delivered.clear();
    }
  }
  return previews;
}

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
  final props = object(node['props']);
  final type = node['type'];
  final values = switch (type) {
    'Markdown' when text(props['text']) != null => {
        'text': _clipped(text(props['text'])!, 16384),
      },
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

bool _matchesDelivery(
    Json? tree, List<Json> nodes, List<ChatAttachment> files, Gateway gateway) {
  if (nodes.length != 1) return false;
  final node = nodes.single;
  if (node['id'] != 'file-send-card' || node['type'] != 'WebWidget') {
    return false;
  }
  final props = object(node['props']);
  final initial =
      object(props['initial_state'] ?? props['initialState'] ?? props['state']);
  final id = text(initial['deliverable_id']);
  if (id == null ||
      initial.containsKey('file_url') ||
      tree?['tree_id'] != 'file-send-$id') {
    return false;
  }
  return files.any((item) => gateway.deliverableId(item) == id);
}
