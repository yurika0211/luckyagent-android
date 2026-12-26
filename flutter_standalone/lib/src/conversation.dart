import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:flutter/foundation.dart';
import 'package:uuid/uuid.dart';

import 'gateway.dart';
import 'models.dart';
import 'storage.dart';

enum LinkState { offline, connecting, online }

typedef FinishedTurn = ({
  Outbound request,
  String answer,
  int? baseline,
});

class Conversation extends ChangeNotifier {
  Conversation(this.gateway, this.store, this.sessionId);

  final Gateway gateway;
  final ConversationStore store;
  final String sessionId;

  ConversationRecord _record = const ConversationRecord();
  final _seen = <String>{};
  final _finished = <FinishedTurn>[];
  WebSocket? _socket;
  StreamSubscription<Object?>? _inbound;
  Timer? _retry;
  Timer? _replayDeadline;
  Future<void> _operations = Future.value();
  bool _loaded = false;
  bool _enabled = false;
  bool _closed = false;
  int _generation = 0;
  int _attempt = 0;
  int _historyLoad = 0;
  int _nextOffset = 0;
  int? _newestCount;
  bool _checkingActivity = false;
  bool _activityReady = false;
  bool _fetchedHistory = false;
  String _liveCursor = '';
  String? _liveRun;
  String? _stopIssued;
  int? _turnBaseline;
  String? _approvalError;
  int _approvalRevision = 0;
  final _submittingApprovals = <String>{};

  LinkState link = LinkState.offline;
  String? error;
  String partial = '';
  List<Message> history = const [];
  List<Json> activity = const [];
  List<Approval> approvals = const [];
  bool hasOlder = false;
  bool historyBusy = false;
  bool historyPreview = false;

  List<Outbound> get pending => _record.outbox
      .where((item) => item.state != SendState.cancelled)
      .toList();
  List<FinishedTurn> get finished => List.unmodifiable(_finished);
  bool get approvalError => _approvalError != null;
  bool get waitingForReconciliation =>
      _active != null && (_liveRun == null || link != LinkState.online);
  bool get canStop => pending.isNotEmpty || activity.isNotEmpty;

  String get computerId => gateway.computer.id;

  Outbound? get _active => _record.outbox
      .where((item) =>
          item.state == SendState.dispatched ||
          item.state == SendState.stopping)
      .firstOrNull;

  void _changed() {
    if (!_closed) notifyListeners();
  }

  Future<T> _serialize<T>(Future<T> Function() operation) {
    final next = _operations.then((_) => operation());
    _operations = next.then<void>((_) {}, onError: (Object _) {});
    return next;
  }

  Future<void> _load() async {
    if (_loaded) return;
    _record = await store.read(computerId, sessionId);
    _liveCursor = _record.cursor;
    _loaded = true;
  }

  Future<void> _save({List<Outbound>? outbox, String? cursor}) async {
    final next = ConversationRecord(
      cursor: cursor ?? _record.cursor,
      outbox: outbox ?? _record.outbox,
    );
    await store.write(computerId, sessionId, next);
    _record = next;
    _changed();
  }

  void enable() {
    if (_closed || _enabled) return;
    _enabled = true;
    unawaited(reconnect());
  }

  void disable() {
    _enabled = false;
    _closeSocket();
    link = LinkState.offline;
    _changed();
  }

  void _closeSocket() {
    _generation++;
    _checkingActivity = false;
    _activityReady = false;
    _retry?.cancel();
    _replayDeadline?.cancel();
    _stopIssued = null;
    final socket = _socket;
    final inbound = _inbound;
    _socket = null;
    _inbound = null;
    if (inbound != null) unawaited(inbound.cancel());
    if (socket != null) unawaited(socket.close());
  }

  bool _isCurrent(int generation) =>
      !_closed && _enabled && generation == _generation;

  Future<void> reconnect() async {
    if (!_enabled || _closed || link == LinkState.connecting) return;
    _closeSocket();
    final generation = _generation;
    link = LinkState.connecting;
    error = null;
    _changed();
    try {
      await _serialize(_load);
      if (!_isCurrent(generation)) return;
      unawaited(refresh());
      final socket = await gateway.socket(sessionId);
      if (!_isCurrent(generation)) {
        await socket.close();
        return;
      }
      _socket = socket;
      _inbound = socket.listen(
        (value) {
          if (_isCurrent(generation)) unawaited(_receive(value, generation));
        },
        onError: (Object _) => _disconnected(generation),
        onDone: () => _disconnected(generation),
      );
      _sendFrame(socket, 'reconnect', {'last_message_id': _liveCursor});
      _replayDeadline = Timer(const Duration(seconds: 35), () {
        _disconnected(generation, '事件回放超时，正在重新连接');
      });
    } on Exception catch (failure) {
      _disconnected(generation, displayError(failure));
    }
  }

  void _disconnected(int generation, [String? message]) {
    if (!_isCurrent(generation)) return;
    _closeSocket();
    link = LinkState.offline;
    error = message ?? '聊天连接中断，正在重试';
    _changed();
    final delay = [1, 2, 4, 8, 15][_attempt.clamp(0, 4)];
    _attempt++;
    _retry = Timer(Duration(seconds: delay), reconnect);
  }

  void _sendFrame(WebSocket socket, String type, Json data,
      {String? id, String? runId}) {
    socket.add(jsonEncode({
      'type': type,
      'session_id': sessionId,
      if (id != null) 'id': id,
      if (runId != null) 'run_id': runId,
      'data': data,
    }));
  }

  Future<void> enqueue(String message) async {
    final trimmed = message.trim();
    if (trimmed.isEmpty) return;
    await _serialize(() async {
      await _load();
      await _save(outbox: [
        ..._record.outbox,
        Outbound(const Uuid().v4(), trimmed, SendState.queued),
      ]);
    });
    unawaited(_drain());
  }

  Future<void> _drain() async {
    try {
      await _serialize(() async {
        final socket = _socket;
        if (!_enabled ||
            socket == null ||
            link != LinkState.online ||
            !_fetchedHistory ||
            !_activityReady ||
            _checkingActivity ||
            _active != null ||
            activity.isNotEmpty) {
          return;
        }
        final queued = _record.outbox
            .where((item) => item.state == SendState.queued)
            .firstOrNull;
        if (queued == null) return;
        await _save(outbox: [
          for (final item in _record.outbox)
            item.id == queued.id ? item.withState(SendState.dispatched) : item,
        ]);
        if (!_enabled || !identical(_socket, socket)) {
          // No frame was written. Make this item eligible on the next socket.
          await _save(outbox: [
            for (final item in _record.outbox)
              item.id == queued.id ? item.withState(SendState.queued) : item,
          ]);
          return;
        }
        partial = '';
        _liveRun = null;
        _turnBaseline = _newestCount;
        _sendFrame(
            socket,
            'chat',
            {
              'message': queued.message,
              'stream': true,
              'max_iterations': 0,
            },
            id: queued.id);
      });
    } on Exception {
      error = '待发消息无法继续，请核对历史后重试';
      _changed();
    }
  }

  Future<void> stop() async {
    await _serialize(() async {
      await _load();
      await _save(outbox: [
        for (final item in _record.outbox)
          switch (item.state) {
            SendState.queued => item.withState(SendState.cancelled),
            SendState.dispatched => item.withState(SendState.stopping),
            _ => item,
          },
      ]);
      _sendStop(includeOtherRun: true);
    });
  }

  void _sendStop({bool includeOtherRun = false}) {
    final socket = _socket;
    final active = _active;
    if (!_enabled || socket == null || link != LinkState.online) return;
    if (active?.state != SendState.stopping &&
        (!includeOtherRun || activity.isEmpty)) {
      return;
    }
    final stopId =
        active == null ? 'cancel-${const Uuid().v4()}' : 'cancel-${active.id}';
    if (_stopIssued == stopId) return;
    _stopIssued = stopId;
    _sendFrame(socket, 'cancel', {'session_id': sessionId},
        id: stopId, runId: active == null ? null : _liveRun);
  }

  Future<void> _receive(Object? raw, int generation) async {
    try {
      if (raw is! String || raw.length > 4 * 1024 * 1024) return;
      final frame = object(jsonDecode(raw));
      if (frame['session_id'] != null && frame['session_id'] != sessionId) {
        return;
      }
      final data = switch (frame['data']) {
        final Json object => object,
        final String content => <String, Object?>{'content': content},
        _ => <String, Object?>{},
      };
      await _serialize(() async {
        if (!_isCurrent(generation)) return;
        final eventId = text(frame['event_id']);
        if (eventId != null && _seen.contains(eventId)) return;
        final replay = data['replay'] == true;
        final cursor = !replay ? eventId ?? _liveCursor : _liveCursor;
        final parent = text(frame['parent_id']) ?? text(data['request_id']);
        final run = text(frame['run_id']);
        final active = _active;
        final ownsRun = active != null &&
            (parent == active.id || (run != null && run == _liveRun));
        final state = data['state'];
        switch (frame['type']) {
          case 'status'
              when state == 'connected' && data['message'] == 'reconnected':
            _replayDeadline?.cancel();
            link = LinkState.online;
            error = null;
            _attempt = 0;
            unawaited(refresh());
          case 'status' when state == 'queued' || state == 'running':
            if (ownsRun && run != null) _liveRun = run;
            if (run != null && !activity.any((item) => item['run_id'] == run)) {
              activity = [
                ...activity,
                {'run_id': run, 'state': state}
              ];
            }
            if (ownsRun && active.state == SendState.stopping) _sendStop();
          case 'stream_chunk' || 'assistant_delta' || 'delta' || 'chunk':
            if (ownsRun && active.state == SendState.dispatched) {
              _liveRun ??= run;
              partial += text(data['content']) ?? text(data['text']) ?? '';
            }
          case 'stream_end' ||
                'assistant_message' ||
                'final' ||
                'done' ||
                'chat_done':
            if (ownsRun) {
              final answer = text(data['full_response']) ??
                  text(data['content']) ??
                  text(data['text']) ??
                  partial;
              await _settle(active, cursor, answer: answer);
            }
            if (run != null) _removeActivity(run);
            unawaited(refresh());
          case 'status' when state == 'cancelled':
            if (ownsRun ||
                (active != null && parent == 'cancel-${active.id}')) {
              await _settle(active, cursor, cancelled: true);
            }
            if (run != null) _removeActivity(run);
            unawaited(refresh());
          case 'status' when state == 'completed' || state == 'failed':
            if (run != null) _removeActivity(run);
            unawaited(refresh());
          case 'error':
            error = data['code'] == 'RECOVERY_FAILED'
                ? '事件回放失败，正在通过活动状态和历史核对'
                : '电脑报告运行失败，请核对活动状态和历史';
            if (ownsRun && run != null) _removeActivity(run);
            unawaited(refresh());
          case 'approval' || 'approval_request' || 'approval_resolved':
            unawaited(refreshApprovals());
        }
        if (eventId != null) {
          _seen.add(eventId);
          if (_seen.length > 2048) _seen.remove(_seen.first);
        }
        _liveCursor = cursor;
        _changed();
      });
    } on Exception {
      error = '聊天事件无法处理，请核对历史后重试';
      _changed();
    }
  }

  Future<void> _settle(Outbound active, String cursor,
      {String? answer, bool cancelled = false}) async {
    final stopped = cancelled || active.state == SendState.stopping;
    await _save(cursor: cursor, outbox: [
      for (final item in _record.outbox)
        if (item.id != active.id)
          item
        else if (stopped)
          item.withState(SendState.cancelled),
    ]);
    if (!stopped && answer != null && answer.isNotEmpty) {
      _finished.add((request: active, answer: answer, baseline: _turnBaseline));
    }
    partial = '';
    _liveRun = null;
    _stopIssued = null;
    _turnBaseline = null;
  }

  void _removeActivity(String run) {
    activity = activity.where((item) => item['run_id'] != run).toList();
  }

  Future<void> refresh({bool older = false}) async {
    if (_closed || (older && (historyBusy || !hasOlder))) return;
    final request = ++_historyLoad;
    historyBusy = true;
    _changed();
    try {
      final page =
          await gateway.history(sessionId, offset: older ? _nextOffset : 0);
      if (_closed || request != _historyLoad) return;
      final changedCount = older &&
          _newestCount != null &&
          page.total != null &&
          page.total != _newestCount;
      if (changedCount) {
        await refresh();
        return;
      }

      // A fresh head with a known absolute offset can extend the loaded
      // history window without replacing already-read older pages.
      final keepOlder = !older &&
          page.total != null &&
          _newestCount != null &&
          page.total! >= _newestCount! &&
          page.messages.isNotEmpty &&
          history.isNotEmpty &&
          page.messages.first.position <= history.last.position + 1;
      final retained = older || keepOlder ? history : const <Message>[];
      final byPosition = <int, Message>{
        for (final message in retained) message.position: message,
        for (final message in page.messages) message.position: message,
      };
      final sorted = byPosition.values.toList()
        ..sort((a, b) => a.position.compareTo(b.position));
      final ids = <String>{};
      history = sorted.where((item) {
        final id = item.stableId;
        return id == null || ids.add(id);
      }).toList(growable: false);
      _nextOffset = keepOlder && history.isNotEmpty
          ? page.total! - history.first.position
          : page.nextOffset;
      _newestCount = page.total;
      _fetchedHistory = true;
      hasOlder = keepOlder ? history.first.position > 0 : page.hasMore;
      historyPreview = page.truncated || (keepOlder && historyPreview);
      _finished.removeWhere((turn) => _historyShows(turn.request,
          answer: turn.answer, baseline: turn.baseline));
      if (!older) {
        error = null;
        await _reconcile();
      }
    } on Exception catch (failure) {
      if (request == _historyLoad) error = displayError(failure);
    } finally {
      if (request == _historyLoad) {
        historyBusy = false;
        _changed();
      }
    }
  }

  bool hasRecordedUserMessage(Outbound request, {int? baseline}) {
    final position =
        baseline ?? (request.id == _active?.id ? _turnBaseline : null);
    return history
        .any((message) => _matchesUserHistory(message, request, position));
  }

  bool _matchesUserHistory(Message message, Outbound request, int? baseline) =>
      message.role == 'user' &&
      (message.requestId == request.id ||
          (message.requestId == null &&
              baseline != null &&
              message.position >= baseline &&
              message.body == request.message));

  bool _historyShows(Outbound request, {String? answer, int? baseline}) {
    for (var i = 0; i < history.length; i++) {
      final current = history[i];
      if (!_matchesUserHistory(
          current, request, answer == null ? null : baseline)) {
        continue;
      }
      if (answer == null) return true;
      for (final reply in history.skip(i + 1)) {
        if (reply.role == 'user') break;
        if (reply.role == 'assistant' &&
            (reply.body == answer ||
                (reply.preview && answer.startsWith(reply.body)))) {
          return true;
        }
      }
    }
    return false;
  }

  Future<void> _reconcile() async {
    if (_checkingActivity || link != LinkState.online) return;
    final generation = _generation;
    _checkingActivity = true;
    try {
      final runs = await gateway.activity(sessionId);
      await _serialize(() async {
        if (!_isCurrent(generation)) return;
        activity = runs;
        _activityReady = true;
        final active = _active;
        if (active != null && runs.isEmpty && _historyShows(active)) {
          await _settle(active, _liveCursor);
        }
        _sendStop();
      });
    } on Exception catch (failure) {
      if (_isCurrent(generation)) error = displayError(failure);
    } finally {
      if (generation == _generation) _checkingActivity = false;
    }
    if (!_isCurrent(generation)) return;
    unawaited(refreshApprovals());
    unawaited(_drain());
  }

  Future<void> refreshApprovals() async {
    if (_closed || !_enabled) return;
    final revision = ++_approvalRevision;
    try {
      final result = await gateway.approvals();
      if (_closed || revision != _approvalRevision) return;
      approvals = result
          .where((item) =>
              item.sessionId == sessionId &&
              !_submittingApprovals.contains(item.token))
          .toList(growable: false);
      _approvalError = null;
    } on Exception {
      if (revision == _approvalRevision) _approvalError = '审批读取失败';
    }
    _changed();
  }

  Future<void> resolve(String token, String decision, String input) async {
    final approval = approvals.where((item) => item.token == token).firstOrNull;
    if (!_enabled ||
        approval == null ||
        approval.needsSecureInput ||
        !approval.options.any((option) => option['id'] == decision) ||
        !_submittingApprovals.add(token)) {
      return;
    }
    try {
      await gateway.resolve(approval, decision, input);
      approvals = approvals.where((item) => item.token != token).toList();
      await refreshApprovals();
    } on Exception {
      _approvalError = '审批处理失败';
    } finally {
      _submittingApprovals.remove(token);
      _changed();
    }
  }

  @override
  void dispose() {
    _closed = true;
    disable();
    super.dispose();
  }
}
