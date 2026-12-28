import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:flutter/foundation.dart';
import 'package:uuid/uuid.dart';

import 'gateway.dart';
import 'inbound_frame.dart';
import 'models.dart';
import 'open_ui.dart';
import 'storage.dart';
import 'terminal_monitor.dart';

enum LinkState { offline, connecting, online }

typedef FinishedTurn = ({
  Outbound request,
  String answer,
  int? baseline,
});

typedef _ChoiceFlight = ({
  String id,
  String owner,
  String tree,
  String node,
  String choice,
});

class Conversation extends ChangeNotifier {
  Conversation(this.gateway, this.store, this.sessionId);

  final Gateway gateway;
  final ConversationStore store;
  final String sessionId;
  final terminals = TerminalMonitors();

  ConversationRecord _record = const ConversationRecord();
  final _seen = <String>{};
  final _finished = <FinishedTurn>[];
  // Ephemeral, never inferred from a durable outbox or historical messages.
  ({String runId, String eventId, bool failed})? _liveResult;
  ({String runId, String eventId, bool failed})? get liveResult => _liveResult;
  Map<String, Json> _openUiUpdates = const {};
  String? _liveUiOwner;
  String? _uncertainUiOwner;
  final _choiceSelection = <(String, String, String), String>{};
  _ChoiceFlight? _choiceFlight;
  Timer? _choiceTimeout;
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
  int _recapRequest = 0;
  int _appliedRecap = 0;
  SessionRecap? _recap;

  SessionRecap? get recap => _recap;
  bool get canReadRecap => _enabled && !_closed;
  bool get replying =>
      _active != null || partial.isNotEmpty || activity.isNotEmpty;
  int _nextOffset = 0;
  int? _newestCount;
  bool _checkingActivity = false;
  bool _activityReady = false;
  int _activityRevision = 0;
  bool _fetchedHistory = false;
  String _liveCursor = '';
  bool _hasLiveCursor = false;
  Timer? _cursorTimer;
  String? _liveRun;
  String? _submittedOnSocket;
  (String, String)? _stopIssued;
  final _externalStops = <String, Timer>{};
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
  Map<String, Json> get openUiUpdates => _openUiUpdates;
  String? get activeRequestId => _active?.id;
  bool get approvalError => _approvalError != null;
  bool get waitingForReconciliation =>
      _active != null && (_liveRun == null || link != LinkState.online);
  bool get canStopLocal =>
      pending.any((item) => item.state != SendState.failed);
  bool get canStop => activity.isNotEmpty || canStopLocal;

  String get computerId => gateway.computer.id;
  String get draft => _record.draft;
  List<ChatAttachment> get draftAttachments =>
      List.unmodifiable(_record.draftAttachments);

  Outbound? get _active =>
      _record.outbox.where((item) => item.inFlight).firstOrNull;

  void _changed() {
    if (_liveResult != null && (link != LinkState.online || canStop)) {
      _liveResult = null;
    }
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

  Future<void> _updateRecord(
      ConversationRecord Function(ConversationRecord) change) async {
    final next = await store.update(computerId, sessionId, change);
    // Adopt a newer durable checkpoint even for draft recovery. An unchanged
    // record must not overwrite a pending in-memory checkpoint.
    if (next.cursor != _record.cursor) _liveCursor = next.cursor;
    _record = next;
  }

  Future<void> _save({
    List<Outbound> Function(List<Outbound>)? updateOutbox,
    String? cursor,
    String? draft,
    List<String> clearDrafts = const [],
    List<ChatAttachment> Function(List<ChatAttachment>)? changeAttachments,
  }) async {
    final previousCursor = _record.cursor;
    final generation = _generation;
    await _updateRecord((current) {
      if (cursor != null && !_isCurrent(generation)) return current;
      final items = updateOutbox?.call(current.outbox) ?? current.outbox;
      // The event cursor is opaque. Preserve a checkpoint another writer
      // committed after this instance read its previous checkpoint.
      final nextCursor =
          current.cursor == previousCursor && _isCurrent(generation)
              ? cursor ?? _liveCursor
              : current.cursor;
      final nextDraft =
          draft ?? (clearDrafts.contains(current.draft) ? '' : current.draft);
      final files = changeAttachments?.call(current.draftAttachments) ??
          current.draftAttachments;
      if (identical(items, current.outbox) &&
          identical(files, current.draftAttachments) &&
          nextCursor == current.cursor &&
          nextDraft == current.draft) {
        return current;
      }
      return ConversationRecord(
          cursor: nextCursor,
          outbox: items,
          draft: nextDraft,
          draftAttachments: files);
    });
    // _receive notifies after applying the whole frame. A durable transition
    // alone would expose an intermediate idle state before its result.
    if (cursor == null) _changed();
  }

  // A stream can produce many deltas per frame. Coalesce cursor-only saves,
  // but always include the latest checkpoint in a durable outbox transition.
  void _scheduleCheckpoint(int generation) {
    if (_cursorTimer != null || _liveCursor == _record.cursor) return;
    _cursorTimer = Timer(const Duration(milliseconds: 250), () {
      unawaited(_serialize(() async {
        if (!_isCurrent(generation)) return;
        _cursorTimer = null;
        if (_liveCursor == _record.cursor) return;
        try {
          await _save(cursor: _liveCursor);
        } on Exception {
          if (!_isCurrent(generation)) return;
          error = '无法保存恢复位置，重启后可能回放最近的消息';
          _changed();
        }
      }));
    });
  }

  void enable({SessionRecap? recap}) {
    if (_closed || _enabled) return;
    _recap = recap;
    _enabled = true;
    unawaited(reconnect());
  }

  void disable() {
    _enabled = false;
    _recap = null;
    _closeSocket();
    link = LinkState.offline;
    _changed();
  }

  void _closeSocket() {
    if (_choiceFlight != null) {
      _uncertainUiOwner = _choiceFlight!.owner;
      _settleChoice(false);
    }
    _liveUiOwner = null;
    _generation++;
    _hasLiveCursor = false;
    _cursorTimer?.cancel();
    _cursorTimer = null;
    _approvalRevision++;
    approvals = const [];
    _approvalError = null;
    _checkingActivity = false;
    _activityReady = false;
    historyBusy = false;
    _liveRun = null;
    _submittedOnSocket = null;
    _retry?.cancel();
    _replayDeadline?.cancel();
    _stopIssued = null;
    for (final timeout in _externalStops.values) {
      timeout.cancel();
    }
    _externalStops.clear();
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
    // The previous socket's runs are stale until replay or /activity.
    activity = const [];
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

  Future<String> readDraft() async {
    await _serialize(_load);
    return _record.draft;
  }

  Future<void> saveDraft(String value) => _serialize(() async {
        await _load();
        await _save(draft: value);
      });

  Future<bool> recoverDraft(String proposal) => _serialize(() async {
        await _load();
        var recovered = false;
        await _updateRecord((latest) {
          if (proposal.trim().isEmpty ||
              latest.draft.isNotEmpty ||
              latest.draftAttachments.isNotEmpty) {
            return latest;
          }
          recovered = true;
          return ConversationRecord(
            cursor: latest.cursor,
            outbox: latest.outbox,
            draft: proposal,
          );
        });
        _changed();
        return recovered;
      });

  Future<void> addDraftAttachment(ChatAttachment item) => _serialize(() async {
        await _load();
        await _save(changeAttachments: (items) => [...items, item]);
      });

  Future<void> removeDraftAttachment(String key) => _serialize(() async {
        await _load();
        await _save(
            changeAttachments: (items) =>
                items.where((item) => item.key != key).toList(growable: false));
      });

  Future<void> enqueue(String message,
      {String? clearDraftIf,
      List<ChatAttachment> attachments = const []}) async {
    final trimmed = message.trim();
    if (trimmed.isEmpty && attachments.isEmpty) return;
    if (attachments.any((item) => !item.canSend)) {
      throw const GatewayException('附件尚未完成上传');
    }
    await _serialize(() async {
      await _load();
      final queued = Outbound(const Uuid().v4(), trimmed, SendState.queued,
          attachments: List.unmodifiable(attachments));
      final keys = attachments.map((item) => item.key).toSet();
      await _save(
        updateOutbox: (items) => [...items, queued],
        clearDrafts: [
          if (clearDraftIf != null) ...[clearDraftIf, message]
        ],
        changeAttachments: keys.isEmpty
            ? null
            : (items) =>
                items.where((item) => !keys.contains(item.key)).toList(),
      );
    });
    unawaited(_drain());
  }

  void _sendChat(WebSocket socket, Outbound request) {
    if (_liveUiOwner != request.id) {
      _liveUiOwner = null;
      _choiceSelection.clear();
    }
    _sendFrame(
      socket,
      'chat',
      {
        'message': request.message,
        'stream': true,
        'max_iterations': 0,
        if (request.attachments.isNotEmpty)
          'attachments':
              request.attachments.map((item) => item.toJson()).toList(),
      },
      id: request.id,
    );
    _submittedOnSocket = request.id;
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
            _choiceFlight != null) {
          return;
        }
        final active = _active;
        if (active != null) {
          if (active.state == SendState.stopping) {
            _sendStop();
          } else if (_liveRun == null &&
              _submittedOnSocket != active.id &&
              activity.isEmpty) {
            // A crash can occur on either side of submitting the frame.
            // The service replays an accepted request with the same ID.
            _sendChat(socket, active);
          }
          return;
        }
        if (activity.isNotEmpty ||
            !_record.outbox.any((item) => item.state == SendState.queued)) {
          return;
        }

        Outbound? claimed;
        await _save(updateOutbox: (items) {
          if (items.any((item) => item.inFlight)) return items;
          final queued =
              items.where((item) => item.state == SendState.queued).firstOrNull;
          if (queued == null) return items;
          final request = queued.withState(SendState.dispatched);
          claimed = request;
          return [
            for (final item in items) item.id == queued.id ? request : item,
          ];
        });
        final request = claimed;
        if (request == null || !_enabled || !identical(_socket, socket)) return;
        partial = '';
        _liveRun = null;
        // A stale page can report the same count for consecutive sends.
        // Never let one legacy ordinal confirm two different local turns.
        _turnBaseline = _finished.any((turn) => turn.baseline == _newestCount)
            ? null
            : _newestCount;
        _sendChat(socket, request);
      });
    } on Exception {
      error = '发送前保存失败，请刷新后重试';
      _changed();
    }
  }

  Future<void> stop() async {
    // Pin the row the user saw. A completion can advance the queue while
    // this operation waits behind a storage write.
    final target = _active ??
        pending.where((item) => item.state == SendState.queued).firstOrNull;
    if (target == null) return;
    await _serialize(() async {
      await _save(
          updateOutbox: (items) => [
                for (final item in items)
                  if (item.id != target.id)
                    item
                  else
                    switch (item.state) {
                      SendState.queued => item.withState(SendState.cancelled),
                      SendState.dispatched =>
                        item.withState(SendState.stopping),
                      _ => item,
                    },
              ]);
      if (_active?.id == target.id) _sendStop();
    });
  }

  // A run discovered via /activity may belong to another client. Never infer
  // its target from the position of a row or the absence of a local outbox.
  bool _currentRun(Json row, String id) =>
      _enabled &&
      !_closed &&
      _activityReady &&
      link == LinkState.online &&
      _socket?.readyState == WebSocket.open &&
      (_active == null ||
          (_liveRun != null && _liveRun != id && _active?.id != id)) &&
      id.trim().isNotEmpty &&
      id == id.trim() &&
      const {'queued', 'running'}.contains(row['state']) &&
      identical(
          activity.where((item) => item['run_id'] == id).singleOrNull, row);

  bool stoppingRun(Json row) => _externalStops.containsKey(row['run_id']);

  bool canStopRun(Json row) =>
      !stoppingRun(row) && _currentRun(row, text(row['run_id']) ?? '');

  Future<void> stopRun(Json row) async {
    const stale = GatewayException('运行状态已变化，请刷新后重新选择');
    final id = text(row['run_id']);
    if (id == null || !canStopRun(row)) throw stale;
    final generation = _generation;
    final deadline = Timer(const Duration(seconds: 30), () {
      _externalStops.remove(id);
      error = '停止回执未到，请刷新后核对';
      _changed();
    });
    _externalStops[id] = deadline;
    _changed();
    try {
      // Do not block incoming completions during the lookup. Process all
      // queued events before checking the captured row and sending the frame.
      final runs = await gateway.activity(sessionId);
      final target = runs.where((run) => run['run_id'] == id).singleOrNull;
      await _serialize(() async {
        if (!_isCurrent(generation) ||
            !identical(_externalStops[id], deadline) ||
            !_currentRun(row, id) ||
            target == null ||
            !const {'queued', 'running'}.contains(target['state'])) {
          throw stale;
        }
        if (!_sendCancel('cancel-${const Uuid().v4()}', id)) throw stale;
      });
    } catch (_) {
      if (identical(_externalStops[id], deadline)) {
        _externalStops.remove(id)?.cancel();
        _changed();
      }
      rethrow;
    }
  }

  bool _sendCancel(String id, String run) {
    final socket = _socket;
    if (!_enabled ||
        socket == null ||
        socket.readyState != WebSocket.open ||
        link != LinkState.online ||
        run.trim().isEmpty ||
        run != run.trim()) {
      return false;
    }
    _sendFrame(socket, 'cancel', {'session_id': sessionId}, id: id, runId: run);
    return true;
  }

  void _sendStop() {
    final active = _active;
    if (active == null || active.state != SendState.stopping) return;
    // Fresh chat requests use their ID as the initial run ID. After a
    // reconnect, require fresh evidence before targeting a restored row.
    if (_liveRun != active.targetRun && _submittedOnSocket != active.id) {
      if (!_activityReady) return;
      final row = activity
          .where((item) => item['run_id'] == active.targetRun)
          .singleOrNull;
      if (row == null || !const {'running', 'queued'}.contains(row['state'])) {
        return;
      }
    }
    final id = 'cancel-${active.id}';
    final target = (id, active.targetRun);
    if (_stopIssued != target && _sendCancel(id, active.targetRun)) {
      _stopIssued = target;
    }
  }

  OpenUiPreview currentOpenUi(OpenUiPreview opened) {
    final source = _openUiUpdates[opened.liveOwner];
    if (source == null || source['tree_id'] != opened.tree?['tree_id']) {
      return opened;
    }
    return previewOpenUi(source, gateway,
        attachments: opened.attachments, liveOwner: opened.liveOwner);
  }

  List<Json> actionNodes(OpenUiPreview preview) {
    final owner = preview.liveOwner;
    final tree = text(preview.tree?['tree_id']);
    final live = owner != null &&
        tree != null &&
        owner == _liveUiOwner &&
        identical(_openUiUpdates[owner], preview.tree) &&
        owner != _uncertainUiOwner &&
        _enabled &&
        !_closed &&
        _active?.state != SendState.stopping &&
        link == LinkState.online &&
        _socket != null &&
        _choiceFlight == null;
    return [
      for (final node in preview.nodes)
        if (node['type'] == 'Actions')
          _actionNode(node, owner, tree, live)
        else
          node,
    ];
  }

  Json _actionNode(Json node, String? owner, String? tree, bool live) {
    final nodeId = requiredString(node, 'nodeId');
    final selected = _choiceSelection[(owner ?? '', tree ?? '', nodeId)];
    final choices = [
      for (final choice in objects(node['choices']))
        {
          ...choice,
          'selected': selected == null
              ? choice['selected'] == true
              : choice['id'] == selected,
        },
    ];
    return {
      ...node,
      'enabled': live &&
          node['readOnly'] != true &&
          (node['singleUse'] != true ||
              !choices.any((choice) => choice['selected'] == true)),
      'choices': choices,
    };
  }

  Future<void> chooseOpenUi(
          OpenUiPreview preview, int index, int choiceIndex) =>
      _serialize(() async {
        final nodes = actionNodes(preview);
        final node = nodes.where((node) => node['index'] == index).firstOrNull;
        if (node == null || node['enabled'] != true || _socket == null) {
          throw const GatewayException('此卡片已变化，请重新打开');
        }
        final choices = objects(node['choices']);
        if (choiceIndex < 0 || choiceIndex >= choices.length) {
          throw const GatewayException('此卡片选项已变化');
        }
        final choice = choices[choiceIndex];
        final pending = (
          id: const Uuid().v4(),
          owner: preview.liveOwner!,
          tree: requiredString(preview.tree!, 'tree_id'),
          node: requiredString(node, 'nodeId'),
          choice: requiredString(choice, 'id'),
        );
        _sendFrame(
            _socket!,
            'ui_action',
            {
              'tree_id': pending.tree,
              'widget_id': pending.choice,
              'values': {'label': requiredString(choice, 'label')},
            },
            id: pending.id);
        _choiceFlight = pending;
        _choiceTimeout = Timer(const Duration(seconds: 30), () {
          if (_choiceFlight?.id == pending.id) {
            _uncertainUiOwner = pending.owner;
            _settleChoice(false);
            error = '选项回执未到，请刷新后核对';
            _changed();
            unawaited(_drain());
          }
        });
        _changed();
      });

  void _settleChoice(bool accepted) {
    final current = _choiceFlight;
    if (current == null) return;
    if (accepted) {
      _choiceSelection[(current.owner, current.tree, current.node)] =
          current.choice;
    }
    _choiceTimeout?.cancel();
    _choiceTimeout = null;
    _choiceFlight = null;
  }

  void _acceptOpenUi(String owner, Json data) {
    final prior = _openUiUpdates[owner];
    final tree = mergeOpenUiDelta(prior, data);
    if (tree == null || identical(tree, prior)) return;
    final updates = Map.of(_openUiUpdates)..remove(owner);
    updates[owner] = tree;
    if (updates.length > 12) updates.remove(updates.keys.first);
    _openUiUpdates = Map.unmodifiable(updates);
    _liveUiOwner = owner;
  }

  Future<void> _receive(Object? raw, int generation) async {
    try {
      if (raw is! String || !_isCurrent(generation)) return;
      final length = raw.length;
      final oversized = length > maxInboundChars;
      final frame =
          oversized ? const <String, Object?>{} : object(jsonDecode(raw));
      final header = oversized
          ? InboundHeader.oversized(raw, sessionId)
          : InboundHeader.decoded(frame, sessionId);
      if (header == null) return;
      final data = switch (frame['data']) {
        final Json object => object,
        final String content => <String, Object?>{'content': content},
        _ => <String, Object?>{},
      };
      await _serialize(() async {
        if (!_isCurrent(generation)) return;
        final eventId = header.eventId;
        final checkpoint = header.checkpoint(_hasLiveCursor);
        if (eventId != null && _seen.contains(eventId)) {
          if (!header.replay) _hasLiveCursor = true;
          return;
        }
        final previous = _record.cursor;
        final cursor = checkpoint ?? _liveCursor;
        final wireParent = text(frame['parent_id']);
        final parent = wireParent ?? text(data['request_id']);
        final run = text(frame['run_id']);
        if (frame['run_id'] != null &&
            (run == null || run.trim().isEmpty || run.trim() != run)) {
          return;
        }
        final state = text(data['state'])?.toLowerCase();
        final type = frame['type'];
        final cancellation = type == 'cancel' ||
            type == 'cancelled' ||
            ((type == 'status' || type == 'info') &&
                (state == 'cancelled' || state == 'canceled'));
        // A cancellation can refer to a different parent (the cancel
        // command itself). With a wire run, never fall back to the parent.
        final active = _active;
        final ownsRun = active != null &&
            (cancellation
                ? (run == null
                    ? wireParent == active.id
                    : run == active.targetRun)
                : (parent == active.id || run == active.targetRun));
        final choice = _choiceFlight;
        final ownsChoice = choice != null &&
            (cancellation
                ? (run ?? wireParent) == choice.id
                : (parent == choice.id || run == choice.id));
        // Conflicting scope fields cannot safely settle or rebind a run.
        if (data['session_id'] != null && data['session_id'] != sessionId) {
          return;
        }
        final progressing =
            type == 'status' && (state == 'queued' || state == 'running');
        final chunk = const {
          'stream_chunk',
          'assistant_delta',
          'delta',
          'chunk'
        }.contains(type);
        if (ownsRun &&
            !cancellation &&
            ((parent != null && parent != active.id) ||
                (run != null &&
                    run != active.targetRun &&
                    (active.runId != null || !(progressing || chunk))))) {
          return;
        }
        if (ownsRun && run != null && (progressing || chunk)) {
          if (active.runId != run) {
            await _save(
                cursor: cursor,
                updateOutbox: (items) => [
                      for (final item in items)
                        item.id == active.id && item.inFlight
                            ? item.withRun(run)
                            : item,
                    ]);
            if (!_isCurrent(generation)) return;
          }
          _liveRun = run;
        }
        Future<void> finish({
          String? answer,
          bool failed = false,
          bool cancelled = false,
        }) async {
          final task = run ?? (ownsRun ? active.targetRun : null);
          final current = ownsRun
              ? await _settle(active, cursor,
                  answer: answer, failed: failed, cancelled: cancelled)
              : null;
          if (!_isCurrent(generation)) return;
          if (task != null) {
            final observed = ownsRun
                ? current != null
                : activity.any((row) => row['run_id'] == task);
            _removeActivity(task);
            if (observed &&
                !ownsChoice &&
                !header.replay &&
                link == LinkState.online) {
              _liveResult =
                  cancelled || (failed && current?.state == SendState.stopping)
                      ? null
                      : (runId: task, eventId: eventId ?? task, failed: failed);
            }
          }
          unawaited(refresh());
        }

        switch (frame['type']) {
          case 'status'
              when state == 'connected' && data['message'] == 'reconnected':
            _replayDeadline?.cancel();
            link = LinkState.online;
            error = null;
            _attempt = 0;
            _sendStop();
            unawaited(refresh());
          case 'status' when progressing:
            if (run != null) _updateActivity(run, state);
            if (ownsRun) _sendStop();
          case 'tool_call' || 'tool' || 'tool_result':
            if (ownsRun &&
                active.state == SendState.dispatched &&
                (parent == null || parent == active.id) &&
                (run == null || active.runId == null || run == active.runId) &&
                (data['session_id'] == null ||
                    data['session_id'] == sessionId)) {
              terminals.observe(active.id, type as String, data);
            }
          case 'ui_delta':
            if (length <= 256 * 1024) {
              if (ownsChoice && data['tree_id'] == choice.tree) {
                _acceptOpenUi(choice.owner, data);
              } else if (ownsRun) {
                _acceptOpenUi(active.id, data);
              }
            }
          case 'stream_chunk' || 'assistant_delta' || 'delta' || 'chunk':
            if (ownsRun) {
              partial += text(data['content']) ?? text(data['text']) ?? '';
              if (active.state == SendState.stopping) _sendStop();
            }
          case 'stream_end' ||
                'assistant_message' ||
                'final' ||
                'done' ||
                'chat_done':
            if (ownsChoice) _settleChoice(true);
            await finish(
                answer: text(data['full_response']) ??
                    text(data['content']) ??
                    text(data['text']) ??
                    partial);
          case _ when cancellation:
            if (ownsChoice) _settleChoice(false);
            await finish(cancelled: true);
          case 'status' || 'info' when state == 'idle' || state == 'completed':
            if (ownsChoice) _settleChoice(true);
            await finish(answer: text(data['full_response']) ?? partial);
          case 'status' when state == 'failed' || state == 'error':
            if (ownsChoice) _settleChoice(false);
            await finish(failed: true);
          case 'error':
            if (!ownsRun &&
                !ownsChoice &&
                _record.outbox.any((item) =>
                    item.state == SendState.cancelled &&
                    (run == null
                        ? item.id == wireParent
                        : item.targetRun == run))) {
              break;
            }
            if (ownsChoice) _settleChoice(false);
            error = data['code'] == 'RECOVERY_FAILED'
                ? '事件回放失败，正在通过活动状态和历史核对'
                : '电脑报告运行失败，请核对活动状态和历史';
            if (data['code'] == 'RECOVERY_FAILED' || ownsChoice) {
              unawaited(refresh());
            } else {
              await finish(failed: true);
            }
          case 'approval' || 'approval_request' || 'approval_resolved':
            unawaited(refreshApprovals());
        }
        if (!_isCurrent(generation)) return;
        // Settlement and run binding write their cursor atomically with the
        // outbox. Never overwrite a checkpoint observed from a different writer.
        if (_record.cursor == previous) _liveCursor = cursor;
        _scheduleCheckpoint(generation);
        if (checkpoint != null && !header.replay) _hasLiveCursor = true;
        if (eventId != null) {
          _seen.add(eventId);
          if (_seen.length > 2048) _seen.remove(_seen.first);
        }
        if (oversized) {
          // A discarded body says nothing about whether the run finished.
          error = '聊天事件过大，正在核对历史和活动状态';
          unawaited(refresh());
        }
        _changed();
      });
    } on Exception {
      if (!_isCurrent(generation)) return;
      error = '聊天事件无法处理，请核对历史后重试';
      _changed();
    }
  }

  Future<Outbound?> _settle(Outbound active, String cursor,
      {String? answer, bool cancelled = false, bool failed = false}) async {
    Outbound? settled;
    await _save(
        cursor: cursor,
        updateOutbox: (items) {
          settled = items
              .where((item) => item.id == active.id && item.inFlight)
              .firstOrNull;
          final current = settled;
          if (current == null) return items;
          return [
            for (final item in items)
              if (item.id != current.id)
                item
              else if (cancelled)
                item.withState(SendState.cancelled)
              else if (failed)
                item.withState(SendState.failed),
          ];
        });
    final current = settled;
    if (current != null &&
        (cancelled || failed) &&
        _openUiUpdates.containsKey(current.id)) {
      _openUiUpdates =
          Map.unmodifiable(Map.of(_openUiUpdates)..remove(current.id));
    }
    if (current != null &&
        !cancelled &&
        !failed &&
        answer != null &&
        (answer.isNotEmpty ||
            previewOpenUi(_openUiUpdates[current.id], gateway).label != null)) {
      _finished
          .add((request: current, answer: answer, baseline: _turnBaseline));
    }
    partial = '';
    _liveRun = null;
    _stopIssued = null;
    _turnBaseline = null;
    return current;
  }

  void _updateActivity(String run, Object? state) {
    if (activity
        .any((item) => item['run_id'] == run && item['state'] == state)) {
      return;
    }
    _activityRevision++;
    activity = [
      ...activity.where((item) => item['run_id'] != run),
      {'run_id': run, 'state': state},
    ];
  }

  void _removeActivity(String run) {
    _externalStops.remove(run)?.cancel();
    _activityRevision++;
    activity = activity.where((item) => item['run_id'] != run).toList();
  }

  // Recaps are server metadata. Reading one must never move the chat window,
  // generate a summary or replay a message.
  Future<void> readRecap() async {
    const stale = GatewayException('会话已切换，请重新打开回顾');
    if (!canReadRecap) throw stale;
    final generation = _generation;
    final request = ++_recapRequest;
    final page = await gateway.history(sessionId, limit: 1);
    if (!_isCurrent(generation)) throw stale;
    _applyRecap(page, request);
    _changed();
  }

  void _applyRecap(HistoryPage page, int request) {
    if (request <= _appliedRecap) return;
    _appliedRecap = request;
    _recap = page.recap;
  }

  Future<void> refresh({bool older = false}) async {
    if (!_enabled || _closed || (older && (historyBusy || !hasOlder))) return;
    final generation = _generation;
    final request = ++_historyLoad;
    final recapRequest = older ? null : ++_recapRequest;
    historyBusy = true;
    _changed();
    try {
      final page =
          await gateway.history(sessionId, offset: older ? _nextOffset : 0);
      if (!_isCurrent(generation) || request != _historyLoad) return;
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
      terminals.projectHistory(history);
      _nextOffset = keepOlder && history.isNotEmpty
          ? page.total! - history.first.position
          : page.nextOffset;
      _newestCount = page.total;
      if (recapRequest != null) _applyRecap(page, recapRequest);
      _fetchedHistory = true;
      hasOlder = keepOlder ? history.first.position > 0 : page.hasMore;
      historyPreview = page.truncated || (keepOlder && historyPreview);
      _finished.removeWhere(_historyShows);
      if (!older) {
        error = null;
        await _reconcile();
      }
    } on Exception catch (failure) {
      if (_isCurrent(generation) && request == _historyLoad) {
        error = displayError(failure);
      }
    } finally {
      if (_isCurrent(generation) && request == _historyLoad) {
        historyBusy = false;
        _changed();
      }
    }
  }

  Future<TerminalOutput> readTerminal(String task, int offset) async {
    final generation = _generation;
    bool current() =>
        _isCurrent(generation) &&
        link == LinkState.online &&
        terminals.contains(task);
    if (!current()) throw const GatewayException('请在原会话重新连接后读取');
    final result = await gateway.terminalOutput(sessionId, task, offset);
    if (!current()) throw const GatewayException('连接已变化，请重试');
    return result;
  }

  Future<Message> readFullMessage(Message target) async {
    final generation = _generation;
    var count = _newestCount;
    for (var attempt = 0; attempt < 3 && _isCurrent(generation); attempt++) {
      final offset = target.position < 0
          ? -target.position - 1
          : (count ?? 0) - target.position - 1;
      if (offset < 0) break;
      final page = await gateway.history(sessionId,
          offset: offset, limit: 1, full: true);
      if (!_isCurrent(generation)) break;
      final message = page.messages.where(target.matchesFull).firstOrNull;
      if (message != null) return message;
      if (page.total == count || page.total == null) break;
      count = page.total;
    }
    throw const GatewayException('会话历史已变化，请刷新后重新打开这条消息');
  }

  bool hasRecordedUserMessage(Outbound request, {int? baseline}) {
    final position =
        baseline ?? (request.id == _active?.id ? _turnBaseline : null);
    return _userIndex(request, position) >= 0;
  }

  int _userIndex(Outbound request, int? baseline) {
    var byRun = -1;
    var byOrdinal = -1;
    for (var i = 0; i < history.length; i++) {
      final user = history[i];
      if (user.role != 'user') continue;
      if (user.requestId != null) {
        if (user.requestId == request.id) return i;
      } else if (user.runId != null) {
        if (user.runId == request.targetRun) byRun = i;
      } else if (baseline != null &&
          baseline >= 0 &&
          user.position == baseline &&
          user.body == request.message &&
          listEquals(user.attachments.map((item) => item.key).toList(),
              request.attachments.map((item) => item.key).toList())) {
        // Legacy text and attachments can veto a guessed ordinal. They
        // never identify a turn elsewhere in this page.
        byOrdinal = i;
      }
    }
    return byRun >= 0 ? byRun : byOrdinal;
  }

  bool _historyShows(FinishedTurn turn) {
    final index = _userIndex(turn.request, turn.baseline);
    if (index < 0) return false;
    for (final reply in history.skip(index + 1)) {
      if (reply.role == 'user') break;
      if (!reply.isFinalAssistant ||
          (reply.requestId != null && reply.requestId != turn.request.id) ||
          (reply.runId != null && reply.runId != turn.request.targetRun)) {
        continue;
      }
      // The stored rendering can differ from the final socket payload.
      // Do not retire the only visible answer for an empty placeholder.
      if (reply.body.trim().isNotEmpty ||
          reply.attachments.isNotEmpty ||
          (turn.answer.isEmpty &&
              history[index].requestId == turn.request.id &&
              _openUiUpdates.containsKey(turn.request.id))) {
        return true;
      }
    }
    return false;
  }

  Future<void> _reconcile() async {
    if (_checkingActivity || link != LinkState.online) return;
    final generation = _generation;
    _checkingActivity = true;
    try {
      while (_isCurrent(generation)) {
        final revision = _activityRevision;
        final runs = await gateway.activity(sessionId);
        final applied = await _serialize(() async {
          if (!_isCurrent(generation) || revision != _activityRevision) {
            return false;
          }
          activity = runs;
          _externalStops.removeWhere((id, timeout) {
            if (runs.any((run) => run['run_id'] == id)) return false;
            timeout.cancel();
            return true;
          });
          _activityReady = true;
          _sendStop();
          return true;
        });
        if (applied) break;
      }
    } on Exception catch (failure) {
      if (_isCurrent(generation)) error = displayError(failure);
    } finally {
      if (generation == _generation) _checkingActivity = false;
    }
    if (!_isCurrent(generation)) return;
    _changed();
    unawaited(refreshApprovals());
    unawaited(_drain());
  }

  Future<void> refreshApprovals() async {
    if (_closed || !_enabled) return;
    final revision = ++_approvalRevision;
    try {
      final result = await gateway.approvals();
      if (_closed || !_enabled || revision != _approvalRevision) return;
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
    final generation = _generation;
    try {
      await gateway.resolve(approval, decision, input);
      if (!_isCurrent(generation)) return;
      approvals = approvals.where((item) => item.token != token).toList();
      await refreshApprovals();
    } on Exception {
      if (_isCurrent(generation)) _approvalError = '审批处理失败';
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
