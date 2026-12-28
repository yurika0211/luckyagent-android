import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:luckyagent_standalone/src/conversation.dart';
import 'package:luckyagent_standalone/src/gateway.dart';
import 'package:luckyagent_standalone/src/inbound_frame.dart';
import 'package:luckyagent_standalone/src/models.dart';
import 'package:luckyagent_standalone/src/storage.dart';

import 'support/isolated_service.dart';

class _Store extends MemoryConversations {
  Completer<void>? delay;
  final waiting = Completer<void>();
  String last = '';
  int writes = 0;

  @override
  Future<ConversationRecord> update(String computer, String session,
      ConversationRecord Function(ConversationRecord) change) async {
    final gate = delay;
    if (gate != null) {
      delay = null;
      waiting.complete();
      await gate.future;
    }
    final record = await super.update(computer, session, change);
    if (last != record.cursor) writes++;
    last = record.cursor;
    return record;
  }
}

Future<void> _until(bool Function() ready) async {
  final end = DateTime.now().add(const Duration(seconds: 8));
  while (!ready()) {
    if (DateTime.now().isAfter(end)) fail('Timed out waiting for test socket');
    await Future<void>.delayed(const Duration(milliseconds: 15));
  }
}

void main() {
  test(
      'normal headers prefer a nonblank event and only recognize direct replay',
      () {
    InboundHeader? read(Json value) =>
        InboundHeader.decoded({'type': 'delta', ...value}, 'chat');
    expect(read({'event_id': 'event', 'id': 'id'})?.checkpoint(true), 'event');
    expect(read({'event_id': ' ', 'id': 'id'})?.checkpoint(true), 'id');
    expect(
        read({
          'data': {'id': 'nested'}
        })?.checkpoint(false),
        isNull);
    expect(read({'id': 'id', 'session_id': 'another'}), isNull);
    for (final replay in [true, 'true']) {
      final header = read({
        'id': 'recovered',
        'data': {'replay': replay}
      })!;
      expect(header.checkpoint(false), 'recovered');
      expect(header.checkpoint(true), isNull);
    }
    expect(
        read({
          'id': 'live',
          'data': {
            'nested': {'replay': true}
          }
        })?.checkpoint(true),
        'live');
  });

  test('discarded frame scanner validates depth, scope and escaped identifiers',
      () {
    InboundHeader? read(String raw) => InboundHeader.oversized(raw, 'chat');
    const nested =
        r'{"data":{"event_id":"bad","rows":[{"id":"wrong","replay":true}],"quoted":"\"id\":\"bad\""},"id":"outer"}';
    expect(read(nested)?.checkpoint(true), 'outer');
    expect(read(r'{"event_id":"bad\"tail","id":"fallback"}')?.checkpoint(true),
        'fallback');
    expect(
        read('{"id":"old","data":{"body":"${'x' * 20000}","replay":"true"},"event_id":"tail"}')
            ?.checkpoint(false),
        'tail');
    expect(
        read('{"data":{"replay":true},"id":"old"}')?.checkpoint(true), isNull);
    for (final bad in [
      '{"id":null,"data":{"id":"nested"}}',
      '{"id":"truncated","data":[{}',
      '{"id":"bad","data":[1,]}',
      '{"id":"bad","data":false} extra',
      '{"id":"bad","session_id":"another"}',
      r'{"id":"bad","sess\u0069on_id":"another"}',
      '{"id":"one","id":"two"}',
      '{"id":"${'a' * 513}"}',
      '{"id":"bad","rows":${'[' * 130}1${']' * 130}}',
    ]) {
      expect(read(bad)?.checkpoint(false), isNull);
    }
  });

  test('resumes by endpoint and session after a concurrent draft recovery',
      () async {
    final store = MemoryConversations();
    final first = await IsolatedService.open();
    final second = await IsolatedService.open();
    first.seed('shared', 'one');
    first.seed('neighbor', 'another');
    second.seed('shared', 'two');
    Gateway gateway(IsolatedService service, String id) => Gateway(Computer(
        id: id, address: service.address, key: service.key, bearer: false));
    final a = gateway(first, 'a');
    final b = gateway(second, 'b');
    final chat = Conversation(a, store, 'shared');
    final neighbor = Conversation(a, store, 'neighbor');
    final other = Conversation(b, store, 'shared');
    addTearDown(() async {
      for (final conversation in [chat, neighbor, other]) {
        conversation.dispose();
      }
      a.close();
      b.close();
      await first.close();
      await second.close();
    });

    Future<void> checkpoint(String computer, String session, String token) =>
        store.update(
            computer, session, (_) => ConversationRecord(cursor: token));
    await checkpoint('a', 'shared', 'a-old');
    await checkpoint('a', 'neighbor', 'a-neighbor');
    await checkpoint('b', 'shared', 'b-shared');
    chat.enable();
    await _until(() => chat.link == LinkState.online);
    neighbor.enable();
    other.enable();
    await _until(() =>
        neighbor.link == LinkState.online && other.link == LinkState.online);
    expect(first.reconnectCursors, ['a-old', 'a-neighbor']);
    expect(second.reconnectCursors, ['b-shared']);

    // Another writer has advanced this session since chat loaded its draft.
    await checkpoint('a', 'shared', 'a-new');
    expect(await chat.recoverDraft('recovered'), isTrue);
    await chat.saveDraft('edited');
    expect((await store.read('a', 'shared')).cursor, 'a-new');
    await chat.reconnect();
    await _until(() => chat.link == LinkState.online);
    expect(first.reconnectCursors.last, 'a-new');
    expect((await store.read('a', 'neighbor')).cursor, 'a-neighbor');
    expect((await store.read('b', 'shared')).cursor, 'b-shared');
  });

  test(
      'loopback reconnect persists replay, repeated ids stream, oversized final only reconciles',
      () async {
    final server = await HttpServer.bind(InternetAddress.loopbackIPv4, 0);
    final gateway = Gateway(Computer(
      id: 'local',
      address: Uri.parse('http://127.0.0.1:${server.port}'),
      key: 'local-key',
      bearer: false,
    ));
    final store = _Store();
    final chat = Conversation(gateway, store, 'chat');
    final sockets = <WebSocket>[];
    final resumes = <String>[];
    final blocked = Completer<void>();
    String? requestId;
    var historyReads = 0;
    var activityReads = 0;
    addTearDown(() async {
      if (!blocked.isCompleted) blocked.complete();
      chat.dispose();
      gateway.close();
      for (final socket in sockets) {
        await socket.close();
      }
      await server.close(force: true);
    });
    server.listen((request) async {
      final path = request.uri.pathSegments.last;
      if (path == 'ws') {
        final socket = await WebSocketTransformer.upgrade(request);
        sockets.add(socket);
        socket.listen((raw) {
          final frame = object(jsonDecode(raw as String));
          if (frame['type'] == 'reconnect') {
            resumes.add(object(frame['data'])['last_message_id'] as String);
            socket.add(
                '{"type":"status","data":{"state":"connected","message":"reconnected"}}');
          } else if (frame['type'] == 'chat') {
            requestId = requiredString(frame, 'id');
          }
        });
        return;
      }
      if (path == 'chat') historyReads++;
      if (path == 'activity') activityReads++;
      request.response.headers.contentType = ContentType.json;
      request.response.write(jsonEncode({
        'messages': [],
        'approvals': [],
        'runs': [
          if (requestId != null) {'run_id': 'run', 'state': 'running'}
        ],
      }));
      await request.response.close();
    });
    void send(Json fields) => sockets.last.add(jsonEncode({
          'session_id': 'chat',
          'type': 'delta',
          if (requestId != null) 'parent_id': requestId,
          if (requestId != null) 'run_id': 'run',
          ...fields,
        }));

    chat.enable();
    await _until(() => chat.link == LinkState.online);
    send({
      'event_id': 'initial',
      'data': {'replay': true}
    });
    await _until(() => store.last == 'initial');
    send({'id': 'fallback'});
    await _until(() => store.last == 'fallback');
    send({'event_id': 'live', 'id': 'other'});
    await _until(() => store.last == 'live');
    send({
      'event_id': 'late',
      'data': {'replay': true}
    });
    send({'event_id': 'wrong', 'session_id': 'another'});
    send({
      'type': 'status',
      'run_id': 'observed',
      'data': {'state': 'queued'}
    });
    await _until(() => chat.activity.any((row) => row['run_id'] == 'observed'));
    await chat.reconnect();
    await _until(() => chat.link == LinkState.online);
    expect(resumes, ['', 'live']);
    send({
      'event_id': 'next-batch',
      'data': {'replay': 'true'}
    });
    await _until(() => store.last == 'next-batch');

    store.delay = blocked;
    send({'event_id': 'stale'});
    await store.waiting.future.timeout(const Duration(seconds: 5));
    chat.disable();
    blocked.complete();
    await chat.readDraft(); // Wait for the cancelled generation's queued save.
    expect(store.last, 'next-batch');
    chat.enable();
    await _until(() => chat.link == LinkState.online);
    expect(resumes.last, 'stale'); // In-memory resume is ahead of disk.

    await chat.enqueue('test');
    await _until(() => requestId != null);
    for (final chunk in ['a', 'b']) {
      send({
        'id': 'same-request',
        'data': {'content': chunk}
      });
    }
    await _until(() => chat.partial == 'ab');
    expect(store.last, 'same-request');
    final writesBefore = store.writes;
    final elapsed = Stopwatch()..start();
    for (var i = 0; i < 64; i++) {
      send({
        'event_id': 'chunk-$i',
        'data': {'content': 'x'}
      });
    }
    final streamed = 'ab${'x' * 64}';
    await _until(() => chat.partial == streamed);
    await chat.saveDraft('preserved');
    expect(store.last, 'chunk-63');
    expect(store.writes - writesBefore,
        lessThanOrEqualTo(2 + elapsed.elapsedMilliseconds ~/ 250));
    expect(store.writes - writesBefore, lessThan(64));
    final beforeHistory = historyReads;
    final beforeActivity = activityReads;
    final large = 'x' * maxInboundChars;
    send({
      'type': 'final',
      'data': {'event_id': 'forged', 'full_response': large},
      'event_id': 'skipped'
    });
    await _until(() =>
        store.last == 'skipped' &&
        historyReads > beforeHistory &&
        activityReads > beforeActivity);
    expect(chat.activeRequestId, requestId);
    expect(chat.partial, streamed);
    expect(chat.finished, isEmpty);
    send({
      'type': 'final',
      'event_id': 'ended',
      'data': {'full_response': 'done'}
    });
    await _until(() => chat.pending.isEmpty);
    expect(store.last, 'ended');
    expect((await store.read('local', 'chat')).draft, 'preserved');
    expect((await store.read('local', 'other')).cursor, isEmpty);
    expect((await store.read('other', 'chat')).cursor, isEmpty);
  });
}
