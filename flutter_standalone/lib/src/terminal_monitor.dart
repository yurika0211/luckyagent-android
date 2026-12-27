import 'dart:convert';

import 'models.dart';

const terminalPageSize = 8192;
const _taskPattern = r'shell-[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}';
final _receipt =
    RegExp('^task_id=($_taskPattern)' r'\nbackground terminal started$');
final _task = RegExp('^$_taskPattern' r'$');

bool validTerminalTask(String id) => _task.hasMatch(id);
bool validTerminalOffset(int value) => value >= 0 && value <= 9007199254740991;

bool _background(Object? args) {
  if (args is String) {
    if (args.length > 256 * 1024) return false;
    try {
      args = jsonDecode(args);
    } on FormatException {
      return false;
    }
  }
  if (args is! Json) return false;
  return const {'true', '1', 'yes'}
      .contains(args['background']?.toString().toLowerCase());
}

String? _started(Object? output) =>
    output is String ? _receipt.firstMatch(output.trim())?.group(1) : null;

/// One instance per Conversation, never shared between computers or sessions.
/// Only the receipt and byte offset survive closing a monitor, never log text.
class TerminalMonitors {
  final _pending = <String>{};
  String? _owner;
  final _live = <String>{};
  final _offsets = <String, int>{};
  Map<Message, String> _history = const {};

  Map<Message, String> get history => _history;
  Iterable<String> get live => _live;
  bool contains(String task) =>
      _live.contains(task) || _history.containsValue(task);
  int cursor(String task) => _offsets[task] ?? 0;

  void remember(String task, int next) {
    if (!contains(task) || !validTerminalOffset(next)) return;
    _offsets.remove(task);
    _offsets[task] = next;
    if (_offsets.length > 128) _offsets.remove(_offsets.keys.first);
  }

  // Called only for events bound to the active request by Conversation.
  void observe(String owner, String type, Json data) {
    if (_owner != owner) {
      _pending.clear();
      _owner = owner;
    }
    final step = text(data['step_id']);
    if (step == null) return;
    final terminal = (data['name'] ?? data['tool']) == 'terminal';
    if (type == 'tool_call' || type == 'tool') {
      _pending.remove(step);
      if (terminal &&
          _background(data['args'] ?? data['display'] ?? data['params'])) {
        _pending.add(step);
        if (_pending.length > 64) _pending.remove(_pending.first);
      }
      return;
    }
    if (type != 'tool_result' ||
        !_pending.remove(step) ||
        !terminal ||
        !const {null, true, 'true'}.contains(data['success']) ||
        !const {null, 'ok'}.contains(data['status'])) {
      return;
    }
    final id = _started(
        data['output'] ?? data['display'] ?? data['content'] ?? data['text']);
    if (id == null || contains(id)) return;
    _live.add(id);
    if (_live.length > 64) _live.remove(_live.first);
  }

  void projectHistory(Iterable<Message> messages) {
    final pending = <String>{};
    final found = <Message, String>{};
    final tasks = <String>{};
    for (final message in messages) {
      if (message.role != 'tool') pending.clear();
      if (message.role == 'assistant') {
        for (final call in message.toolCalls) {
          final fields =
              call['function'] is Json ? object(call['function']) : call;
          final step = text(call['id']);
          if (step != null &&
              fields['name'] == 'terminal' &&
              _background(fields['arguments'])) {
            pending.add(step);
          }
        }
      } else if (message.role == 'tool' &&
          pending.remove(message.toolCallId) &&
          message.toolName == 'terminal' &&
          !message.preview &&
          (message.status == null || message.status == 'ok')) {
        final task = _started(message.body);
        if (task != null && tasks.add(task)) found[message] = task;
      }
    }
    _history = Map.unmodifiable(found);
    _live.removeAll(tasks);
  }
}

class TerminalOutput {
  const TerminalOutput._(
      this.chunk, this.offset, this.next, this.more, this.state, this.exitCode);

  factory TerminalOutput.parse(
      Json value, String session, String task, int from) {
    final offset = value['offset'];
    final next = value['next_offset'];
    final chunk = value['chunk'];
    final total = value['total_bytes'];
    const mismatch = GatewayException('终端响应不匹配，请重试');
    if (value['task_id'] != task ||
        (value.containsKey('session_id') && value['session_id'] != session) ||
        offset is! int ||
        !validTerminalOffset(offset) ||
        offset < from ||
        next is! int ||
        !validTerminalOffset(next) ||
        next < offset ||
        next - offset > terminalPageSize ||
        chunk is! String ||
        chunk.length > terminalPageSize ||
        (chunk.isNotEmpty && next == offset) ||
        (total != null &&
            (total is! int || !validTerminalOffset(total) || total < next))) {
      throw mismatch;
    }
    final more = total is int ? total > next : value['truncated'] == true;
    if (more && next == from) throw mismatch;
    final code = value['exit_code'];
    return TerminalOutput._(chunk, offset, next, more, text(value['state']),
        code is int ? code : null);
  }

  final String chunk;
  final int offset;
  final int next;
  final bool more;
  final String? state;
  final int? exitCode;

  String get status => switch (state) {
        'running' => '运行中',
        'killed' => '已取消',
        'exited' when exitCode != null => exitCode == 0 ? '已完成' : '失败',
        _ => '状态未确认',
      };

  bool get refreshable => more || state == 'running' || status == '状态未确认';

  String appendTo(String log, int from) {
    final gap = offset > from ? '\n[早期日志已移除，跳过 ${offset - from} 字节]\n' : '';
    final combined = '$log$gap$chunk';
    var start = combined.length - 3 * terminalPageSize;
    if (start <= 0) return combined;
    // Do not split a UTF-16 surrogate pair at the rolling window boundary.
    if ((combined.codeUnitAt(start) & 0xfc00) == 0xdc00) start++;
    return combined.substring(start);
  }
}
