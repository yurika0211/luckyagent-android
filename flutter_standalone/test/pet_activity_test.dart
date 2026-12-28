import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:luckyagent_standalone/src/conversation.dart';
import 'package:luckyagent_standalone/src/gateway.dart';
import 'package:luckyagent_standalone/src/models.dart';
import 'package:luckyagent_standalone/src/pet_activity.dart';
import 'package:luckyagent_standalone/src/storage.dart';
import 'package:task_detail/pet/pet_controller.dart';

import 'support/isolated_service.dart';

Future<void> _until(FutureOr<bool> Function() ready) async {
  final deadline = DateTime.now().add(const Duration(seconds: 8));
  while (!await ready()) {
    if (DateTime.now().isAfter(deadline)) {
      fail('Timed out waiting for pet state');
    }
    await Future<void>.delayed(const Duration(milliseconds: 10));
  }
}

class _Watch {
  _Watch(Uri address, String key)
      : gateway = Gateway(Computer(
            id: 'test-peer', address: address, key: key, bearer: false)) {
    chat = Conversation(gateway, store, 'chat');
    chat.addListener(() {
      pet.update(petActivity(chat, ++revision));
      if (phases.lastOrNull != pet.phase) phases.add(pet.phase);
      if (pet.feedbackVersion > 0) feedback.add(pet.feedbackVersion);
    });
    chat.enable();
    addTearDown(() {
      chat.dispose();
      pet.dispose();
      gateway.close();
    });
  }

  final Gateway gateway;
  final store = MemoryConversations();
  late final Conversation chat;
  final pet = PetController();
  int revision = 0;
  final phases = <String>[];
  final feedback = <int>{};
}

Future<(_Watch, IsolatedService)> _isolated() async {
  final service = await IsolatedService.open();
  addTearDown(service.close);
  service.seed('chat', 'Pet');
  return (_Watch(service.address, service.key), service);
}

// Keep the production Gateway and Conversation on real HTTP/WS sockets.
// This peer lets the test control only the incoming frame sequence.
Future<(_Watch, void Function(Json))> _running({bool bind = true}) async {
  final server = await HttpServer.bind(InternetAddress.loopbackIPv4, 0);
  final watch = _Watch(Uri.parse('http://127.0.0.1:${server.port}'), 'test');
  WebSocket? socket;
  String? requestId;
  addTearDown(() async {
    await socket?.close();
    await server.close(force: true);
  });
  server.listen((request) async {
    if (request.uri.pathSegments.last == 'ws') {
      final peer = await WebSocketTransformer.upgrade(request);
      socket = peer;
      peer.listen((raw) {
        final frame = object(jsonDecode(raw as String));
        if (frame['type'] == 'reconnect') {
          peer.add(
              '{"type":"status","data":{"state":"connected","message":"reconnected"}}');
        }
        if (frame['type'] == 'chat') requestId = requiredString(frame, 'id');
      });
    } else {
      request.response.headers.contentType = ContentType.json;
      request.response.write('{"messages":[],"approvals":[],"runs":[]}');
      await request.response.close();
    }
  });
  void send(Json fields) => socket!.add(jsonEncode({
        'type': 'status',
        'session_id': 'chat',
        'parent_id': requestId,
        'run_id': 'live',
        ...fields,
      }));
  await watch.chat.enqueue('go');
  await _until(() => requestId != null);
  if (bind) {
    send({
      'data': {'state': 'running'}
    });
    await _until(() => watch.pet.taskId == 'live');
  }
  return (watch, send);
}

void main() {
  for (final type in ['status', 'error']) {
    test('a live $type failure feeds back once, then yields to a new run',
        () async {
      final (watch, send) = await _running();
      final chat = watch.chat;
      final pet = watch.pet;
      final frame = {
        'type': type,
        'event_id': 'failure',
        'data': type == 'status' ? {'state': 'failed'} : {'code': 'RUN_FAILED'},
      };
      send(frame);
      send(frame);
      await _until(() => pet.phase == 'failed' && !chat.historyBusy);
      expect(pet.scope, ('test-peer', 'chat', 'live'));
      expect(chat.pending.single.state, SendState.failed);
      expect(watch.feedback, hasLength(1));
      await chat.refresh();
      expect(pet.phase, 'failed');
      expect(watch.feedback, hasLength(1));

      await chat.reconnect();
      await _until(() => chat.link == LinkState.online && !chat.historyBusy);
      expect(chat.pending.single.state, SendState.failed);
      expect(pet.phase, 'idle');
      expect(watch.feedback, hasLength(1));

      await chat.enqueue('next');
      await _until(() => chat.activeRequestId != null);
      expect(pet.phase, 'running');
      expect(pet.taskId, chat.activeRequestId);
      await chat.stop();
      send({
        'run_id': chat.activeRequestId,
        'parent_id': 'cancel-${chat.activeRequestId}',
        'data': {'state': 'cancelled'}
      });
      await _until(() => !chat.canStop);
      expect(pet.phase, 'idle');
      expect(watch.feedback, hasLength(1));
    });
  }

  test(
      'recovery errors, conflicting scopes and replay do not signal live failure',
      () async {
    final (watch, send) = await _running();
    for (final scope in [
      {'session_id': 'different'},
      {'parent_id': 'different'},
      {'run_id': 'different'},
    ]) {
      send({
        ...scope,
        'data': {'state': 'failed'}
      });
    }
    send({
      'type': 'error',
      'data': {'code': 'RECOVERY_FAILED'}
    });
    send({
      'type': 'stream_chunk',
      'data': {'content': 'still live'}
    });
    await _until(() => watch.chat.partial == 'still live');
    expect(watch.pet.phase, 'running');
    send({
      'event_id': 'from-journal',
      'data': {'state': 'failed', 'replay': true}
    });
    await _until(() => watch.chat.pending.single.state == SendState.failed);
    expect(watch.pet.phase, 'idle');
    expect(watch.phases, isNot(contains('failed')));
    expect(watch.feedback, isEmpty);
  });

  test(
      'a real failure before stop acknowledgement stays failed without pet feedback',
      () async {
    final (watch, send) = await _running();
    await watch.chat.stop();
    send({
      'event_id': 'after-stop',
      'data': {'state': 'failed'}
    });
    send({
      'event_id': 'late',
      'data': {'state': 'completed'}
    });
    await _until(() async =>
        (await watch.store.read('test-peer', 'chat')).cursor == 'late');
    final record = await watch.store.read('test-peer', 'chat');
    expect(record.outbox.single.state, SendState.failed);
    expect(watch.pet.phase, 'idle');
    expect(watch.feedback, isEmpty);
    expect(watch.phases, isNot(contains('failed')));
    expect(watch.phases, isNot(contains('done')));
  });

  for (final terminal in ['stream_end', 'status', 'info']) {
    test(
        'a successful $terminal beats an unconfirmed stop and survives stale history',
        () async {
      final (watch, send) = await _running();
      final chat = watch.chat;
      await chat.stop();
      send({
        'type': 'stream_chunk',
        'data': {'content': 'answer'}
      });
      send({
        'type': terminal,
        'data': terminal == 'stream_end'
            ? {'full_response': 'answer'}
            : {'state': terminal == 'status' ? 'completed' : 'idle'},
      });
      send({
        'event_id': 'late-cancel',
        'data': {'state': 'cancelled'}
      });
      await _until(() async =>
          (await watch.store.read('test-peer', 'chat')).cursor ==
          'late-cancel');
      await chat.refresh();
      expect(chat.finished.single.answer, 'answer');
      expect(chat.pending, isEmpty);
      expect((await watch.store.read('test-peer', 'chat')).outbox, isEmpty);
      expect(watch.pet.phase, 'done');
    });
  }

  test(
      'a mismatched run cannot settle an unbound stop or release the next send',
      () async {
    final (watch, send) = await _running(bind: false);
    final chat = watch.chat;
    final id = chat.activeRequestId!;
    await chat.enqueue('queued');
    await chat.stop();
    for (final run in ['unrelated', '  ']) {
      send({
        'run_id': run,
        'data': {'state': 'cancelled'}
      });
      send({
        'run_id': run,
        'type': 'stream_end',
        'data': {'content': 'wrong'}
      });
    }
    send({
      'run_id': null,
      'parent_id': null,
      'data': {'state': 'cancelled', 'request_id': id}
    });
    send({
      'run_id': id,
      'parent_id': 'cancel-$id',
      'type': 'error',
      'data': {'code': 'CANCEL_REFUSED'}
    });
    send({
      'event_id': 'barrier',
      'type': 'noop',
      'run_id': null,
      'parent_id': null
    });
    await _until(() async =>
        (await watch.store.read('test-peer', 'chat')).cursor == 'barrier');
    expect(chat.activeRequestId, id);
    expect(chat.pending.map((item) => item.state),
        [SendState.stopping, SendState.queued]);
    expect(chat.finished, isEmpty);
    send({'type': 'cancelled', 'run_id': null, 'parent_id': id});
    await _until(() => chat.pending.length == 1);
    expect(chat.pending.single.message, 'queued');
  });

  test(
      'named info cancellation ignores another parent and wins over late terminals',
      () async {
    final (watch, send) = await _running();
    await watch.chat.stop();
    send({
      'type': 'info',
      'parent_id': 'another-request',
      'data': {'state': 'CaNcElLeD'}
    });
    send({
      'type': 'error',
      'data': {'code': 'TOO_LATE'}
    });
    send({
      'type': 'stream_end',
      'event_id': 'late-end',
      'data': {'content': 'late'}
    });
    await _until(() async =>
        (await watch.store.read('test-peer', 'chat')).cursor == 'late-end');
    final saved = await watch.store.read('test-peer', 'chat');
    expect(saved.outbox.single.state, SendState.cancelled);
    expect(watch.chat.finished, isEmpty);
    expect(watch.feedback, isEmpty);
    expect(watch.pet.phase, 'idle');
  });

  test('stopping a live chat never rewards or blames the user', () async {
    final (watch, service) = await _isolated();
    service.requireApproval = true;
    await watch.chat.enqueue('hold');
    await _until(() => watch.chat.approvals.isNotEmpty);
    expect(watch.pet.phase, 'waiting');
    await watch.chat.stop();
    await _until(() => watch.pet.phase == 'idle' && watch.chat.pending.isEmpty);
    expect(service.cancelTargets, ['run-1']);
    expect(watch.feedback, isEmpty);
    expect(watch.phases, isNot(contains('failed')));
    expect(watch.phases, isNot(contains('done')));
  });

  test('stopping a queued neighbour keeps the active run visible', () async {
    final (watch, service) = await _isolated();
    service.seedRunning('chat', 'another-client', 'keep');
    service.otherRuns['chat'] = [
      {'run_id': 'chosen', 'state': 'queued'}
    ];
    await _until(() => watch.chat.activity.length == 2);
    expect(watch.pet.phase, 'running');
    expect(watch.pet.taskId, 'keep');
    final start = watch.phases.length;
    await watch.chat.stopRun(watch.chat.activity.last);
    await _until(() => watch.chat.activity.length == 1);
    expect(service.cancelTargets, ['chosen']);
    expect(watch.pet.taskId, 'keep');
    expect(watch.phases.skip(start), isEmpty);
    expect(watch.feedback, isEmpty);
  });

  test('reconnect refetches approval before waiting and never replays success',
      () async {
    final (watch, service) = await _isolated();
    service.requireApproval = true;
    final chat = watch.chat;
    await chat.enqueue('approve');
    await _until(() => chat.approvals.isNotEmpty);
    expect(watch.pet.phase, 'waiting');
    final delay = Completer<void>();
    addTearDown(() {
      if (!delay.isCompleted) delay.complete();
    });
    service.delayApprovals = delay;
    final reconnect = chat.reconnect();
    expect(watch.pet.phase, 'offline');
    expect(watch.pet.taskId, isEmpty);
    expect(chat.approvals, isEmpty);
    await reconnect;
    await _until(
        () => chat.link == LinkState.online && service.delayApprovals == null);
    expect(watch.pet.phase, 'running');
    delay.complete();
    await _until(() => watch.pet.phase == 'waiting');
    await chat.resolve(chat.approvals.single.token, 'allow', '');
    await _until(() => watch.pet.phase == 'done' && !chat.historyBusy);
    expect(service.decisions, ['allow']);
    expect(watch.feedback, hasLength(1));
    await chat.reconnect();
    await _until(() => chat.link == LinkState.online && !chat.historyBusy);
    expect(watch.pet.phase, 'idle');
    expect(watch.feedback, hasLength(1));
    expect(service.chatAttempts, hasLength(1));
  });
}
