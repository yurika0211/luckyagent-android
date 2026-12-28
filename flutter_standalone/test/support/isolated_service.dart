import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'dart:math';

import 'package:luckyagent_standalone/src/models.dart';
import 'package:luckyagent_standalone/src/storage.dart';

class MemoryConversations implements ConversationStore {
  final _records = <(String, String), ConversationRecord>{};

  @override
  Future<ConversationRecord> read(String computer, String session) async =>
      _records[(computer, session)] ?? const ConversationRecord();

  @override
  Future<ConversationRecord> update(String computer, String session,
      ConversationRecord Function(ConversationRecord) change) async {
    final key = (computer, session);
    final next = change(_records[key] ?? const ConversationRecord());
    _records[key] = next;
    return next;
  }
}

class IsolatedService {
  IsolatedService._(this.server) {
    server.listen((request) async {
      try {
        await _handle(request);
      } on Exception {
        request.response.statusCode = 500;
        await request.response.close();
      }
    });
  }

  static Future<IsolatedService> open() async =>
      IsolatedService._(await HttpServer.bind(InternetAddress.loopbackIPv4, 0));

  final HttpServer server;
  final sessions = <String, String>{};
  final messages = <String, List<Json>>{};
  final taskRows = <String, Json>{};
  final pluginRows = <String, Json>{};
  Json config = {'enabled': true, 'labels': [], 'secret_key': 'fixture-secret'};
  int configurationVersion = 1;
  String? configurationEtag;
  Uri? managementRedirect;
  Uri? attachmentRedirect;
  String? uploadForm;
  static const attachmentBytes = 'isolated-attachment-bytes';
  static const attachmentPath = 'uploads/fixture.txt';
  final fullHistoryOffsets = <int>[];
  final calls = <String>[];
  final chatIds = <String>[];
  final chatAttempts = <String>[];
  final stops = <String>[];
  final cancelTargets = <String?>[];
  final otherRuns = <String, List<Json>>{};
  final decisions = <String>[];
  final reconnectCursors = <String>[];
  final _journal = <String, List<Json>>{};
  final _sockets = <WebSocket, String>{};
  final _running = <String, ({String request, String run})>{};
  final _approvals = <String, Json>{};
  final key = 'local-test-key';
  bool cronEnabled = true;
  List<Json> openUiFrames = const [];
  final openUiChoices = <Json>[];
  Completer<void>? choiceReceipt;
  bool dropChoiceReceipt = false;
  bool disconnectNext = false;
  bool dropBeforeAccept = false;
  bool skipReplay = false;
  bool requireApproval = false;
  bool sendClientMessageIds = true;
  String? redirectUpgrade;
  Completer<void>? delaySessions;
  Completer<void>? delayActivity;
  Completer<void>? delayApprovals;
  Completer<void>? delayFullHistory;
  bool previewHistory = false;

  Uri get address => Uri.parse('http://127.0.0.1:${server.port}');

  void seed(String id, String title, {int messageCount = 0}) {
    sessions[id] = title;
    messages[id] = [
      for (var i = 0; i < messageCount; i++)
        {
          'id': 'old-$i',
          'role': i.isEven ? 'user' : 'assistant',
          'content': '消息 $i'
        },
    ];
  }

  void seedRunning(String session, String request, String run) {
    _running[session] = (request: request, run: run);
  }

  Future<Json> _body(HttpRequest request) async =>
      object(jsonDecode(await utf8.decoder.bind(request).join()));

  Future<void> _json(HttpRequest request, Object response,
      [int status = 200]) async {
    request.response.statusCode = status;
    request.response.headers.contentType = ContentType.json;
    request.response.write(jsonEncode(response));
    await request.response.close();
  }

  Future<void> _handle(HttpRequest request) async {
    calls.add('${request.method} ${request.uri.path}');
    if (request.headers.value('x-api-key') != key &&
        request.headers.value('authorization') != 'Bearer $key') {
      await _json(request, {'error': 'unauthorized'}, 401);
      return;
    }
    final path = request.uri.pathSegments.skip(2).toList();
    if (managementRedirect case final Uri redirect
        when request.method == 'POST' && path.firstOrNull == 'plugins') {
      await request.response
          .redirect(redirect, status: HttpStatus.temporaryRedirect);
      return;
    }
    if (path.isEmpty) {
      await _json(request, {}, 404);
      return;
    }
    switch (path.first) {
      case 'uploads' when path.length == 1 && request.method == 'POST':
        uploadForm = await latin1.decoder.bind(request).join();
        if (request.headers.contentType?.mimeType != 'multipart/form-data' ||
            !uploadForm!.contains('name="file"') ||
            !uploadForm!.contains(attachmentBytes)) {
          await _json(request, {'error': 'invalid fixture upload'}, 400);
          return;
        }
        await _json(request, {
          'attachments': [
            {
              'type': 'file',
              'file_name': 'fixture.txt',
              'file_path': attachmentPath,
              'file_url': Uri(path: '/api/v1/artifacts', queryParameters: {
                'path': attachmentPath,
              }).toString(),
              'mime_type': 'text/plain',
              'file_size': attachmentBytes.length,
            }
          ],
        });
      case 'artifacts' when path.length == 1 && request.method == 'GET':
        if (attachmentRedirect case final Uri redirect) {
          await request.response.redirect(redirect);
        } else if (request.uri.queryParameters['path'] == attachmentPath) {
          request.response.headers.contentType = ContentType.text;
          request.response.write(attachmentBytes);
          await request.response.close();
        } else {
          await _json(request, {}, HttpStatus.notFound);
        }
      case 'ws':
        if (redirectUpgrade case final String redirect) {
          await request.response.redirect(Uri.parse(redirect));
          return;
        }
        final session = request.uri.queryParameters['session']!;
        final socket = await WebSocketTransformer.upgrade(request);
        _sockets[socket] = session;
        socket.listen(
          (raw) => unawaited(
              _frame(socket, session, object(jsonDecode(raw as String)))),
          onDone: () => _sockets.remove(socket),
          onError: (Object _) => _sockets.remove(socket),
        );
      case 'sessions' when path.length == 1 && request.method == 'GET':
        await delaySessions?.future;
        final offset =
            int.tryParse(request.uri.queryParameters['offset'] ?? '') ?? 0;
        final limit =
            int.tryParse(request.uri.queryParameters['limit'] ?? '') ?? 50;
        await _json(request, {
          'sessions': [
            for (final item in sessions.entries.skip(offset).take(limit))
              {'id': item.key, 'title': item.value},
          ],
          'total': sessions.length,
          'has_more': offset + limit < sessions.length,
        });
      case 'sessions' when path.length == 1 && request.method == 'POST':
        final title = (await _body(request))['title'] as String;
        final session = 'session-${sessions.length + 1}';
        seed(session, title);
        await _json(request, {'id': session, 'title': title}, 201);
      case 'sessions' when path.length == 3 && path.last == 'activity':
        final run = _running[path[1]];
        final extra = [...?otherRuns[path[1]]];
        final delay = delayActivity;
        delayActivity = null;
        await delay?.future;
        await _json(request, {
          'session_id': path[1],
          'runs': [
            if (run != null) {'run_id': run.run, 'state': 'running'},
            ...extra,
          ],
        });
      case 'sessions' when path.length == 2:
        final session = path[1];
        if (request.method == 'PATCH') {
          sessions[session] = (await _body(request))['title'] as String;
          await _json(request, {'id': session, 'title': sessions[session]});
          return;
        }
        final rows = messages[session]!;
        final full = request.uri.queryParameters['include'] == 'full';
        if (full) {
          fullHistoryOffsets.add(
              int.tryParse(request.uri.queryParameters['offset'] ?? '') ?? 0);
          final delay = delayFullHistory;
          delayFullHistory = null;
          await delay?.future;
        }
        final end = max(
            0,
            rows.length -
                (int.tryParse(request.uri.queryParameters['offset'] ?? '') ??
                    0));
        final limit =
            int.tryParse(request.uri.queryParameters['limit'] ?? '') ?? 40;
        final start = max(0, end - limit);
        await _json(request, {
          'id': session,
          'message_count': rows.length,
          'messages': [
            for (final row in rows.sublist(start, end))
              if (row['content'] case final String body
                  when !full && previewHistory && body.length > 12)
                {
                  ...row,
                  'content': '${body.substring(0, 12)}\n\n'
                      '...[truncated ${body.length - 12} chars; pass include=full for complete body]...',
                }
              else
                row,
          ],
          'has_more': start > 0,
        });
      case 'config' when path.last == 'schema':
        await _json(request, {
          'version': 1,
          'fields': [
            {'path': 'client.enabled', 'type': 'boolean', 'apply': 'hot'},
            {'path': 'client.labels', 'type': 'array', 'apply': 'restart'},
            {'path': 'client.secret_key', 'type': 'string', 'secret': true},
          ],
        });
      case 'config' when request.method == 'GET':
        request.response.headers.set(HttpHeaders.etagHeader,
            configurationEtag ?? '"cfg-$configurationVersion"');
        await _json(request, {
          'client': {...config, 'secret_key': 'redacted'}
        });
      case 'config' when request.method == 'PATCH':
        final payload = await _body(request);
        if (payload['if_match'] != '"cfg-$configurationVersion"') {
          await _json(request, {}, 409);
          return;
        }
        final patch = object(payload['patch']);
        final updated = {
          ...config,
          ...object(patch['client'] ?? const <String, Object?>{})
        };
        if ((payload['clear_secrets'] as List).contains('client.secret_key')) {
          updated.remove('secret_key');
        }
        final preview = payload['dry_run'] == true;
        if (!preview) {
          config = updated;
          configurationVersion++;
        }
        await _json(request, {
          'config': {
            'client': {
              ...updated,
              if (updated.containsKey('secret_key')) 'secret_key': 'redacted'
            }
          },
          'dry_run': preview,
          'persisted': !preview,
          'version': 'cfg-$configurationVersion',
        });
      case 'plugins' when path.length == 1 && request.method == 'GET':
        await _json(request, {'plugins': pluginRows.values.toList()});
      case 'plugins' when path.length == 3 && request.method == 'POST':
        final plugin = pluginRows[path[1]];
        if (plugin == null) {
          await _json(request, {}, 404);
          return;
        }
        if (path.last == 'enable' || path.last == 'disable') {
          plugin['enabled'] = path.last == 'enable';
        }
        await _json(request, {'runtime_restart_required': true});
      case 'tasks' when path.length == 1 && request.method == 'GET':
        await _json(request, {'tasks': taskRows.values.toList()});
      case 'tasks' when path.length == 3:
        final target = taskRows[path[1]];
        if (target == null) {
          await _json(request, {}, 404);
          return;
        }
        switch (path.last) {
          case 'tree':
            await _json(request, {
              'task': target,
              'observation': {
                'progress': target['status'] == 'cancelled' ? 1.0 : 0.5,
              },
              'children': const [],
              'result': target['status'] == 'completed' ? '任务结果' : '',
            });
          case 'events':
            await _json(request, {
              'task_id': path[1],
              'events': [
                {
                  'type': target['status'],
                  'task_id': path[1],
                  'message': target['description']
                },
              ],
            });
          case 'cancel' when request.method == 'POST':
            final body = await _body(request);
            if (body['reason'] != 'cancelled by user') {
              await _json(request, {}, 400);
              return;
            }
            target['status'] = 'cancelled';
            await _json(request, target);
          default:
            await _json(request, {}, 404);
        }
      case 'approvals' when request.method == 'GET':
        final approvals = _approvals.values.toList();
        final delay = delayApprovals;
        delayApprovals = null;
        await delay?.future;
        await _json(request, {'approvals': approvals});
      case 'approvals' when request.method == 'POST':
        final payload = await _body(request);
        final approval = _approvals.remove(payload['approval_id']);
        if (approval == null) {
          await _json(request, {'error': 'gone'}, 409);
          return;
        }
        final decision = payload['decision'] as String;
        decisions.add(decision);
        final session = approval['session_id'] as String;
        final run = _running[session];
        await _json(request, {'ok': true});
        if (run != null) {
          _complete(session, run, decision == 'allow' ? '审批已通过' : '审批已结束');
        }
      case 'cron' when request.method == 'GET':
        await _json(request, {
          'jobs': [
            {
              'id': 'cron-1',
              'name': '测试定时',
              'status': cronEnabled ? 'idle' : 'paused'
            },
          ],
        });
      case 'cron' when request.method == 'PATCH' && path.last == 'cron-1':
        cronEnabled = (await _body(request))['action'] == 'resume';
        await _json(request,
            {'id': 'cron-1', 'status': cronEnabled ? 'idle' : 'paused'});
      default:
        await _json(request, {'error': 'unknown route'}, 404);
    }
  }

  Future<void> _frame(WebSocket socket, String session, Json frame) async {
    final data = object(frame['data']);
    switch (frame['type']) {
      case 'reconnect':
        final cursor = data['last_message_id'] as String;
        reconnectCursors.add(cursor);
        final events =
            skipReplay ? const <Json>[] : _journal[session] ?? const <Json>[];
        skipReplay = false;
        final index = events.indexWhere((event) => event['event_id'] == cursor);
        for (final event in events.skip(index + 1)) {
          socket.add(jsonEncode({
            ...event,
            'data': {...object(event['data']), 'replay': true}
          }));
        }
        final run = _running[session];
        if (run != null) {
          socket.add(jsonEncode({
            'type': 'status',
            'session_id': session,
            'parent_id': run.request,
            'run_id': run.run,
            'data': {'state': 'running', 'replay': true},
          }));
        }
        socket.add(jsonEncode({
          'type': 'status',
          'session_id': session,
          'data': {'state': 'connected', 'message': 'reconnected'},
        }));
      case 'chat':
        final request = frame['id'] as String;
        chatAttempts.add(request);
        if (dropBeforeAccept) {
          dropBeforeAccept = false;
          _sockets.remove(socket);
          await socket.close(WebSocketStatus.goingAway);
          return;
        }
        if (chatIds.contains(request)) {
          final events = _journal[session] ?? const <Json>[];
          for (final event
              in events.where((item) => item['parent_id'] == request)) {
            socket.add(jsonEncode(event));
          }
          return;
        }
        chatIds.add(request);
        final run = (request: request, run: 'run-${chatIds.length}');
        _running[session] = run;
        messages[session]!.add({
          'role': 'user',
          'content': data['message'],
          if (data.containsKey('attachments'))
            'attachments': data['attachments'],
          if (sendClientMessageIds) 'client_message_id': request,
        });
        _event(session, run, 'status', {'state': 'running'});
        for (final frame in openUiFrames) {
          _event(session, run, 'ui_delta', frame);
        }
        _event(session, run, 'stream_chunk', {'content': '收到'});
        if (requireApproval) {
          requireApproval = false;
          _approvals['approval-$request'] = {
            'provider': 'runtime',
            'id': 'approval-$request',
            'session_id': session,
            'summary': '隔离测试审批',
            'options': [
              {'id': 'allow', 'label': '同意'},
              {'id': 'deny', 'label': '拒绝', 'kind': 'decline'},
              {'id': 'cancel', 'label': '取消审批', 'kind': 'cancel'},
            ],
          };
          _event(session, run, 'approval', {});
          return;
        }
        if (disconnectNext) {
          disconnectNext = false;
          _sockets.remove(socket);
          await socket.close(WebSocketStatus.goingAway);
        }
        if (_running[session] == run) {
          _complete(session, run, '收到 ${data['message']}');
        }
      case 'ui_action':
        openUiChoices.add(frame);
        final response = choiceReceipt;
        await response?.future;
        if (dropChoiceReceipt) {
          await socket.close();
          return;
        }
        if (socket.readyState == WebSocket.open) {
          socket.add(jsonEncode({
            'type': 'status',
            'session_id': session,
            'parent_id': frame['id'],
            'data': {'state': 'completed'},
          }));
        }
      case 'cancel':
        stops.add(session);
        final target = text(frame['run_id']);
        cancelTargets.add(target);
        otherRuns[session]?.removeWhere((row) => row['run_id'] == target);
        final run = _running[session];
        if (run != null && (target == null || target == run.run)) {
          _running.remove(session);
          _approvals.removeWhere((_, value) => value['session_id'] == session);
          _event(session, run, 'status', {'state': 'cancelled'});
        } else {
          socket.add(jsonEncode({
            'type': 'status',
            'session_id': session,
            'parent_id': frame['id'],
            'run_id': target,
            'data': {'state': 'cancelled'},
          }));
        }
    }
  }

  void _complete(
      String session, ({String request, String run}) run, String result) {
    messages[session]!.add({'role': 'assistant', 'content': result});
    _running.remove(session);
    final event = _event(session, run, 'stream_end', {'full_response': result});
    // A real transport may deliver the same event again during recovery.
    for (final socket
        in _sockets.entries.where((item) => item.value == session)) {
      socket.key.add(jsonEncode(event));
    }
  }

  Json _event(String session, ({String request, String run}) run, String type,
      Json data) {
    final journal = _journal.putIfAbsent(session, () => []);
    final event = <String, Object?>{
      'type': type,
      'session_id': session,
      'parent_id': run.request,
      'run_id': run.run,
      'event_id': 'event-${journal.length + 1}',
      'data': data,
    };
    journal.add(event);
    for (final socket
        in _sockets.entries.where((item) => item.value == session)) {
      socket.key.add(jsonEncode(event));
    }
    return event;
  }

  Future<void> close() async {
    final sockets = _sockets.keys.toList(growable: false);
    for (final socket in sockets) {
      await socket.close();
    }
    await server.close(force: true);
  }
}
