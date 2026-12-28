import 'dart:async';
import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:luckyagent_standalone/src/client.dart';
import 'package:luckyagent_standalone/src/conversation.dart';
import 'package:luckyagent_standalone/src/gateway.dart';
import 'package:luckyagent_standalone/src/models.dart';
import 'package:luckyagent_standalone/src/open_ui.dart';
import 'package:luckyagent_standalone/src/storage.dart';

import 'support/isolated_service.dart';

class _Computers implements ComputerStore {
  List<Computer> saved = const [];
  String? active;
  Future<void> Function()? beforeWrite;

  @override
  Future<({List<Computer> computers, String? activeId})> read() async =>
      (computers: saved, activeId: active);

  @override
  Future<void> write(List<Computer> computers, String? activeId) async {
    await beforeWrite?.call();
    saved = List.of(computers);
    active = activeId;
  }
}

Gateway gateway(IsolatedService service, String label, {String? key}) =>
    Gateway(Computer(
        id: label,
        address: service.address,
        key: key ?? service.key,
        bearer: false));

Future<void> until(bool Function() condition) async {
  final deadline = DateTime.now().add(const Duration(seconds: 8));
  while (!condition()) {
    if (DateTime.now().isAfter(deadline)) fail('Condition timed out');
    await Future<void>.delayed(const Duration(milliseconds: 20));
  }
}

void main() {
  test('a cancelled slow pairing cannot override a newer computer', () async {
    final slow = await IsolatedService.open();
    final fast = await IsolatedService.open();
    final blocker = Completer<void>();
    slow.delaySessions = blocker;
    final credentials = _Computers();
    final client = Client(credentials, MemoryConversations());
    addTearDown(() async {
      if (!blocker.isCompleted) blocker.complete();
      client.dispose();
      await slow.close();
      await fast.close();
    });

    await client.restore();
    final first = client.pair(slow.address.toString(), slow.key, bearer: false);
    await until(() => slow.calls.contains('GET /api/v1/sessions'));
    expect(await client.pair(fast.address.toString(), fast.key, bearer: true),
        isTrue);
    blocker.complete();
    expect(await first, isFalse);
    expect(client.current?.gateway.computer.address, fast.address);
    expect(credentials.saved.single.address, fast.address);
  });

  test('requires an authenticated API response and never follows WS redirects',
      () async {
    final service = await IsolatedService.open();
    final destination = await IsolatedService.open();
    final good = gateway(service, 'good');
    final bad = gateway(service, 'bad', key: 'bad-fixture-key');
    addTearDown(() async {
      good.close();
      bad.close();
      await service.close();
      await destination.close();
    });

    await good.verify();
    await expectLater(bad.verify(), throwsA(isA<GatewayException>()));
    service.redirectUpgrade = '${destination.address}/api/v1/ws?session=there';
    await expectLater(good.socket('test'), throwsA(isA<GatewayException>()));
    expect(destination.calls, isEmpty);
  });

  test('keeps history, approval, rename, and cron writes with their endpoint',
      () async {
    final a = await IsolatedService.open();
    final b = await IsolatedService.open();
    final left = gateway(a, 'left');
    final right = gateway(b, 'right');
    final store = MemoryConversations();
    a.seed('same', '电脑 A', messageCount: 51);
    b.seed('same', '电脑 B');
    final first = Conversation(left, store, 'same')..enable();
    final second = Conversation(right, store, 'same')..enable();
    addTearDown(() async {
      first.dispose();
      second.dispose();
      left.close();
      right.close();
      await a.close();
      await b.close();
    });

    await until(() =>
        first.history.length == 40 &&
        !first.historyBusy &&
        second.link == LinkState.online);
    await first.refresh(older: true);
    expect(first.history.map((item) => item.position),
        List.generate(51, (i) => i));
    expect(second.history, isEmpty);

    await left.renameSession('same', '改名');
    await right.setCronEnabled('cron-1', false);
    expect((await left.sessions()).single.title, '改名');
    expect((await right.sessions()).single.title, '电脑 B');
    expect(a.cronEnabled, isTrue);
    expect(b.cronEnabled, isFalse);
    expect((await left.cronJobs()).single.enabled, isTrue);
    expect((await right.cronJobs()).single.enabled, isFalse);
    await right.setCronEnabled('cron-1', true);
    expect((await right.cronJobs()).single.enabled, isTrue);

    a.requireApproval = true;
    a.sendClientMessageIds = false;
    await first.enqueue('等审批');
    await until(() => first.approvals.isNotEmpty);
    await first.refresh();
    expect(first.history.last.requestId, isNull);
    expect(first.hasRecordedUserMessage(first.pending.single), isTrue);
    expect(
        first.hasRecordedUserMessage(
            const Outbound('queued', '等审批', SendState.queued)),
        isFalse);
    expect(second.approvals, isEmpty);
    final approval = first.approvals.single;
    await Future.wait([
      first.resolve(approval.token, 'allow', ''),
      first.resolve(approval.token, 'allow', ''),
    ]);
    await until(() => first.history.any((item) => item.body == '审批已通过'));
    expect(a.decisions, ['allow']);
    expect(b.decisions, isEmpty);
  });

  test('converges an interrupted stream and preserves two identical sends',
      () async {
    final service = await IsolatedService.open();
    final api = gateway(service, 'peer');
    final store = MemoryConversations();
    final session = await api.createSession('聊天');
    final conversation = Conversation(api, store, session.id)..enable();
    addTearDown(() async {
      conversation.dispose();
      api.close();
      await service.close();
    });

    service.disconnectNext = true;
    await conversation.enqueue('相同内容');
    await conversation.enqueue('相同内容');
    await until(() =>
        conversation.history.where((item) => item.role == 'assistant').length ==
        2);
    expect(service.chatIds.toSet(), hasLength(2));
    expect(service.reconnectCursors.any((id) => id.isNotEmpty), isTrue);
    expect(conversation.history.map((item) => item.body), [
      '相同内容',
      '收到 相同内容',
      '相同内容',
      '收到 相同内容',
    ]);
    expect(conversation.finished, isEmpty);
  });

  test(
      'stop targets one active request and preserves queued work across restore',
      () async {
    final service = await IsolatedService.open();
    final api = gateway(service, 'stop-peer');
    final store = MemoryConversations();
    final session = await api.createSession('停止测试');
    final conversation = Conversation(api, store, session.id)..enable();
    Conversation? restored;
    addTearDown(() async {
      restored?.dispose();
      conversation.dispose();
      api.close();
      await service.close();
    });

    service.requireApproval = true;
    await conversation.enqueue('阻塞运行');
    await until(() => conversation.approvals.isNotEmpty);
    await conversation.enqueue('下一条');
    await conversation.enqueue('最后一条');
    final ids = conversation.pending.map((item) => item.id).toList();
    await conversation.stop();
    await until(() =>
        conversation.pending.isEmpty &&
        conversation.history.any((row) => row.body == '收到 最后一条'));
    expect(service.stops, [session.id]);
    expect(service.cancelTargets, ['run-1']);
    expect(service.chatIds, ids);
    expect(service.chatAttempts, ids);
    expect((await store.read(api.computer.id, session.id)).outbox.single.state,
        SendState.cancelled);
    conversation.disable();

    restored = Conversation(api, store, session.id)..enable();
    await until(() => restored?.link == LinkState.online);
    expect(restored.pending, isEmpty);
    expect(service.chatAttempts, ids);
  });

  test('one offline stop only cancels the first unsent row', () async {
    final service = await IsolatedService.open();
    final api = gateway(service, 'local-only');
    final store = MemoryConversations();
    final chat = Conversation(api, store, 'offline');
    addTearDown(() async {
      chat.dispose();
      api.close();
      await service.close();
    });
    await store.update(
        'local-only',
        'offline',
        (_) => const ConversationRecord(outbox: [
              Outbound('failed', 'failed', SendState.failed),
              Outbound('first', 'queued', SendState.queued),
              Outbound('last', 'queued', SendState.queued),
            ]));
    await chat.readDraft();
    await Future.wait([chat.stop(), chat.stop()]);
    expect(chat.pending.map((item) => item.id), ['failed', 'last']);
    final saved = await store.read('local-only', 'offline');
    expect(saved.outbox.map((item) => item.state), [
      SendState.failed,
      SendState.cancelled,
      SendState.queued,
    ]);
    expect(service.calls, isEmpty);
  });

  test('a newer failed pairing leaves the committed computer visible',
      () async {
    final firstComputer = await IsolatedService.open();
    final secondComputer = await IsolatedService.open();
    final credentials = _Computers();
    final client = Client(credentials, MemoryConversations());
    final writing = Completer<void>();
    final finishWrite = Completer<void>();
    credentials.beforeWrite = () {
      writing.complete();
      return finishWrite.future;
    };
    addTearDown(() async {
      if (!finishWrite.isCompleted) finishWrite.complete();
      client.dispose();
      await firstComputer.close();
      await secondComputer.close();
    });

    await client.restore();
    final first = client.pair(
        firstComputer.address.toString(), firstComputer.key,
        bearer: false);
    await writing.future;
    expect(
        await client.pair(secondComputer.address.toString(), 'rejected',
            bearer: true),
        isFalse);
    finishWrite.complete();
    expect(await first, isFalse);
    expect(client.current?.gateway.computer.address, firstComputer.address);
    expect(client.current?.gateway.computer.id, credentials.active);
    expect(client.computers.single.address, firstComputer.address);
  });

  for (final accepted in [false, true]) {
    test(
        'retries once with the original ID after disconnect (accepted: $accepted)',
        () async {
      final service = await IsolatedService.open();
      final api = gateway(service, 'retry');
      final session = await api.createSession('断线');
      final conversation = Conversation(api, MemoryConversations(), session.id)
        ..enable();
      addTearDown(() async {
        conversation.dispose();
        api.close();
        await service.close();
      });

      await until(() => conversation.link == LinkState.online);
      service.dropBeforeAccept = !accepted;
      service.disconnectNext = accepted;
      service.skipReplay = accepted;
      await conversation.enqueue('只执行一遍');
      await until(() =>
          service.chatAttempts.length == 2 &&
          conversation.pending.isEmpty &&
          conversation.history.any((item) => item.role == 'assistant'));

      expect(service.chatAttempts,
          [service.chatIds.single, service.chatIds.single]);
      expect(service.messages[session.id]!.map((item) => item['content']),
          ['只执行一遍', '收到 只执行一遍']);
    });
  }

  test(
      'a restored unbound stop waits for a matching handoff, never its neighbour',
      () async {
    final service = await IsolatedService.open();
    final api = gateway(service, 'retry-stop');
    final session = await api.createSession('共享会话');
    service.seedRunning(session.id, 'other-request', 'other-run');
    final store = MemoryConversations();
    await store.update(
        api.computer.id,
        session.id,
        (_) => const ConversationRecord(
            outbox: [Outbound('old-request', '旧请求', SendState.stopping)]));
    final conversation = Conversation(api, store, session.id)..enable();
    addTearDown(() async {
      conversation.dispose();
      api.close();
      await service.close();
    });

    await until(() =>
        conversation.link == LinkState.online &&
        !conversation.historyBusy &&
        conversation.activity.isNotEmpty);
    await conversation.refresh();
    expect(service.cancelTargets, isEmpty);
    expect(conversation.pending.single.state, SendState.stopping);
    expect(service.chatAttempts, isEmpty);
    expect((await api.activity(session.id)).single['run_id'], 'other-run');
    service.seedRunning(session.id, 'old-request', 'handoff');
    await conversation.reconnect();
    await until(() => conversation.pending.isEmpty);
    expect(service.cancelTargets, ['handoff']);
    expect(service.chatAttempts, isEmpty);
    expect((await store.read(api.computer.id, session.id)).outbox.single.state,
        SendState.cancelled);
  });

  test('stop requires a selected external run and preserves its neighbour',
      () async {
    final service = await IsolatedService.open();
    final api = gateway(service, 'external');
    final session = await api.createSession('两个运行');
    service.seedRunning(session.id, 'other-request', 'keep');
    service.otherRuns[session.id] = [
      {'run_id': 'selected', 'state': 'queued'}
    ];
    final conversation = Conversation(api, MemoryConversations(), session.id)
      ..enable();
    final delay = Completer<void>();
    addTearDown(() async {
      if (!delay.isCompleted) delay.complete();
      conversation.dispose();
      api.close();
      await service.close();
    });

    await until(() => conversation.activity.length == 2);
    final selected = conversation.activity.last;
    expect(conversation.canStopLocal, isFalse);
    expect(conversation.canStopRun(selected), isTrue);
    await conversation.stop();
    expect(service.cancelTargets, isEmpty);
    await conversation.enqueue('保留待发');
    expect(conversation.canStopLocal, isTrue);
    service.delayActivity = delay;
    final pending = conversation.stopRun(selected);
    await until(() => service.delayActivity == null);
    expect(conversation.stoppingRun(selected), isTrue);
    await expectLater(
        conversation.stopRun(selected), throwsA(isA<GatewayException>()));
    delay.complete();
    await pending;
    await until(() => conversation.activity.length == 1);
    expect(conversation.activity.single['run_id'], 'keep');
    expect(conversation.pending.single.message, '保留待发');
    expect((await api.activity(session.id)).single['run_id'], 'keep');
    expect(service.stops, [session.id]);
    expect(service.cancelTargets, ['selected']);
    expect(service.chatAttempts, isEmpty);
    await expectLater(
        conversation.stopRun(selected), throwsA(isA<GatewayException>()));
    await conversation.stop();
    expect(conversation.pending, isEmpty);
    expect(service.cancelTargets, ['selected']);
  });

  test(
      'external stops reject stale, ambiguous or foreign targets and a late lookup',
      () async {
    final service = await IsolatedService.open();
    final api = gateway(service, 'pinned');
    final session = await api.createSession('归属校验');
    final run = <String, Object?>{'run_id': 'chosen', 'state': 'running'};
    service.otherRuns[session.id] = [run];
    final conversation = Conversation(api, MemoryConversations(), session.id)
      ..enable();
    final delay = Completer<void>();
    addTearDown(() async {
      if (!delay.isCompleted) delay.complete();
      conversation.dispose();
      api.close();
      await service.close();
    });

    await until(() => conversation.activity.isNotEmpty);
    final row = conversation.activity.single;
    final rejected = throwsA(isA<GatewayException>());
    await expectLater(conversation.stopRun({...row}), rejected);
    for (final rows in <List<Json>>[
      [],
      [run, run],
      [
        {...run, 'state': 'completed'}
      ],
      [
        {...run, 'session_id': 'unrelated'}
      ],
    ]) {
      service.otherRuns[session.id] = rows;
      await expectLater(conversation.stopRun(row), rejected);
      expect(conversation.stoppingRun(row), isFalse);
    }

    service.otherRuns[session.id] = [run];
    service.delayActivity = delay;
    final pending = conversation.stopRun(row);
    await until(() => service.delayActivity == null);
    conversation.disable();
    delay.complete();
    await expectLater(pending, rejected);
    expect(service.stops, isEmpty);
    expect((await api.activity(session.id)).single['run_id'], 'chosen');
  });

  test('an external stop leaves an active local request and approval intact',
      () async {
    final service = await IsolatedService.open();
    final api = gateway(service, 'mixed');
    final session = await api.createSession('本地和外部');
    final conversation = Conversation(api, MemoryConversations(), session.id)
      ..enable();
    addTearDown(() async {
      conversation.dispose();
      api.close();
      await service.close();
    });
    service.requireApproval = true;
    await conversation.enqueue('等待本机审批');
    await until(() => conversation.approvals.isNotEmpty);
    service.otherRuns[session.id] = [
      {'run_id': 'outside', 'state': 'running'}
    ];
    await conversation.refresh();
    final local = conversation.activity.first;
    expect(conversation.canStopRun(local), isFalse);
    await expectLater(
        conversation.stopRun(local), throwsA(isA<GatewayException>()));
    await conversation.stopRun(conversation.activity.last);
    await until(() => conversation.activity.length == 1);
    expect(service.cancelTargets, ['outside']);
    expect(conversation.pending.single.id, service.chatIds.single);
    expect(conversation.activity.single['run_id'], local['run_id']);
    expect(conversation.approvals, hasLength(1));
    await conversation.stop();
    await until(() => conversation.pending.isEmpty);
    expect(service.cancelTargets, ['outside', local['run_id']]);
  });

  test('a stale activity snapshot cannot stall the next send', () async {
    final service = await IsolatedService.open();
    final api = gateway(service, 'activity');
    final session = await api.createSession('活动');
    final conversation = Conversation(api, MemoryConversations(), session.id)
      ..enable();
    final stale = Completer<void>();
    addTearDown(() async {
      if (!stale.isCompleted) stale.complete();
      conversation.dispose();
      api.close();
      await service.close();
    });

    service.requireApproval = true;
    await conversation.enqueue('先审批');
    await until(() => conversation.approvals.isNotEmpty);
    service.delayActivity = stale;
    final refresh = conversation.refresh();
    await until(() => service.delayActivity == null);
    await conversation.enqueue('下一条');
    await conversation.resolve(
        conversation.approvals.single.token, 'allow', '');
    await until(() =>
        conversation.pending.length == 1 &&
        conversation.pending.single.state == SendState.queued);
    stale.complete();
    await refresh;
    await until(
        () => conversation.history.any((item) => item.body == '收到 下一条'));
    expect(service.chatIds, hasLength(2));
  });

  test('a late approval belongs to the workspace that requested it', () async {
    final service = await IsolatedService.open();
    final api = gateway(service, 'approvals');
    final session = await api.createSession('审批');
    final conversation = Conversation(api, MemoryConversations(), session.id)
      ..enable();
    final stale = Completer<void>();
    addTearDown(() async {
      if (!stale.isCompleted) stale.complete();
      conversation.dispose();
      api.close();
      await service.close();
    });

    service.requireApproval = true;
    await conversation.enqueue('等审批');
    await until(() => conversation.approvals.isNotEmpty);
    service.delayApprovals = stale;
    final request = conversation.refreshApprovals();
    await until(() => service.delayApprovals == null);
    conversation.disable();
    stale.complete();
    await request;
    expect(conversation.approvals, isEmpty);
  });

  test('reads only the captured message after the history tail grows',
      () async {
    final service = await IsolatedService.open();
    final api = gateway(service, 'reading');
    final session = await api.createSession('原文');
    final conversation = Conversation(api, MemoryConversations(), session.id);
    final gate = Completer<void>();
    addTearDown(() async {
      if (!gate.isCompleted) gate.complete();
      conversation.dispose();
      api.close();
      await service.close();
    });
    service.previewHistory = true;
    final original = List.filled(2000, '| 第一列 | 第二列 |').join('\n');
    final messages = service.messages[session.id]!;
    messages.add({
      'id': 'selected',
      'role': 'assistant',
      'content': original,
      'tool_calls': [
        {
          'function': {'name': 'inspect', 'arguments': '{"table":"synthetic"}'}
        },
      ],
    });
    conversation.enable();
    // Both opening and the WS handshake refresh history. Wait for the latter
    // before growing the server tail, so only the reader can observe it.
    await until(() =>
        conversation.link == LinkState.online &&
        !conversation.historyBusy &&
        conversation.history.isNotEmpty);
    final preview = conversation.history.single;
    expect(preview.preview, isTrue);
    expect(preview.body.length, lessThan(original.length));
    messages.add({'id': 'newer', 'role': 'assistant', 'content': '后到消息'});
    final full = await conversation.readFullMessage(preview);
    expect(full.stableId, 'selected');
    expect(full.body, original);
    expect(object(full.toolCalls.single['function'])['arguments'],
        '{"table":"synthetic"}');
    expect(service.fullHistoryOffsets, [0, 1]);
    expect(conversation.history.single, same(preview));

    service.delayFullHistory = gate;
    final late = conversation.readFullMessage(preview);
    final checked = expectLater(late, throwsA(isA<GatewayException>()));
    await until(() => service.delayFullHistory == null);
    conversation.disable();
    gate.complete();
    await checked;
  });

  test('task detail, progress, and cancel stay with their original computer',
      () async {
    final first = await IsolatedService.open();
    final second = await IsolatedService.open();
    final left = gateway(first, 'left-tasks');
    final right = gateway(second, 'right-tasks');
    addTearDown(() async {
      left.close();
      right.close();
      await first.close();
      await second.close();
    });
    first.taskRows['same'] = {
      'id': 'same',
      'description': '电脑甲',
      'status': 'running',
      'execution_session_id': '甲的执行会话',
    };
    first.taskRows['unrelated'] = {
      'id': 'unrelated',
      'description': '其他任务',
      'status': 'running',
    };
    second.taskRows['same'] = {
      'id': 'same',
      'description': '电脑乙',
      'status': 'running',
    };

    expect((await left.tasks()).map((task) => task.id), ['same', 'unrelated']);
    final detail = await left.taskDetails('same');
    expect(detail.tree.task.title, '电脑甲');
    expect(detail.tree.task.executionSession, '甲的执行会话');
    expect(detail.tree.progress, 0.5);
    expect(detail.events.single['type'], 'running');

    await left.cancelTask('same');
    expect((await left.taskDetails('same')).tree.task.status, 'cancelled');
    expect((await left.taskDetails('unrelated')).tree.task.status, 'running');
    expect((await right.taskDetails('same')).tree.task.title, '电脑乙');
    expect((await right.taskDetails('same')).tree.task.status, 'running');
    expect(second.calls.where((call) => call.startsWith('POST ')), isEmpty);
  });

  test('configuration checks the captured version and previews without writing',
      () async {
    final service = await IsolatedService.open();
    final api = gateway(service, 'config');
    addTearDown(() async {
      api.close();
      await service.close();
    });
    final before = await api.runtimeConfig();
    expect(before.version, '"cfg-1"');
    expect(before.fieldValue('client.secret_key'), 'redacted');
    final draft = {'client.enabled': 'false', 'client.labels': '["test"]'};
    final preview =
        await api.changeRuntimeConfig(before.patch(draft, preview: true));
    expect(preview['dry_run'], isTrue);
    expect(service.config['enabled'], isTrue);
    expect(service.config['secret_key'], 'fixture-secret');
    final saved =
        await api.changeRuntimeConfig(before.patch(draft, preview: false));
    expect(saved['persisted'], isTrue);
    expect(service.config['enabled'], isFalse);
    expect(service.config['labels'], ['test']);
    expect(service.config['secret_key'], 'fixture-secret');
    await expectLater(
        api.changeRuntimeConfig(before.patch(draft, preview: false)),
        throwsA(isA<GatewayException>()));
    final latest = await api.runtimeConfig();
    final cleared = latest.patch({'client.secret_key': null}, preview: false);
    expect(cleared['clear_secrets'], ['client.secret_key']);
    await api.changeRuntimeConfig(cleared);
    expect(service.config.containsKey('secret_key'), isFalse);
  });

  test('plugin changes stay scoped to the selected computer', () async {
    final first = await IsolatedService.open();
    final second = await IsolatedService.open();
    final left = gateway(first, 'plugin-left');
    final right = gateway(second, 'plugin-right');
    addTearDown(() async {
      left.close();
      right.close();
      await first.close();
      await second.close();
    });
    first.pluginRows['fixture'] = {'name': 'fixture', 'enabled': false};
    second.pluginRows['fixture'] = {'name': 'fixture', 'enabled': false};
    expect(
        objects((await left.plugins())['plugins']).single['enabled'], isFalse);
    final change = await left.changePlugin('enable', {'id': 'fixture'});
    expect(change['runtime_restart_required'], isTrue);
    expect(
        objects((await left.plugins())['plugins']).single['enabled'], isTrue);
    expect(
        objects((await right.plugins())['plugins']).single['enabled'], isFalse);
    expect(second.calls.where((call) => call.startsWith('POST')), isEmpty);
  });

  test('configuration writes require a strong version from their computer',
      () async {
    final service = await IsolatedService.open();
    final api = gateway(service, 'version');
    addTearDown(() async {
      api.close();
      await service.close();
    });
    for (final tag in ['*', '"*"', 'W/"cfg-1"']) {
      service.configurationEtag = tag;
      final snapshot = await api.runtimeConfig();
      expect(snapshot.version, isNull);
      expect(() => snapshot.patch({'client.enabled': 'false'}, preview: false),
          throwsA(isA<GatewayException>()));
      expect(() => api.changeRuntimeConfig({'if_match': tag, 'patch': {}}),
          throwsA(isA<GatewayException>()));
    }
    expect(service.calls.where((call) => call.startsWith('PATCH ')), isEmpty);
  });

  test('a changed plugin revision requires a fresh confirmation', () async {
    final service = await IsolatedService.open();
    final api = gateway(service, 'plugin-revision');
    addTearDown(() async {
      api.close();
      await service.close();
    });
    service.pluginRows['fixture'] = {
      'name': 'fixture',
      'digest': 'first',
      'enabled': false,
      'trusted': false,
    };
    final old = objects((await api.plugins())['plugins']).single;
    final state = Gateway.pluginState(old);
    await api.verifyPluginState('fixture', state);
    service.pluginRows['fixture']!['digest'] = 'new';
    await expectLater(api.verifyPluginState('fixture', state),
        throwsA(isA<GatewayException>()));
    expect(service.calls.where((call) => call.startsWith('POST ')), isEmpty);
  });

  test('a redirected plugin write never leaves the selected computer',
      () async {
    final service = await IsolatedService.open();
    final other = await IsolatedService.open();
    final api = gateway(service, 'plugin-redirect');
    addTearDown(() async {
      api.close();
      await service.close();
      await other.close();
    });
    service.managementRedirect = other.address.resolve('/api/v1/plugins');
    await expectLater(
        api.changePlugin('install', {'source': 'synthetic-fixture'}),
        throwsA(isA<GatewayException>()));
    expect(service.calls, contains('POST /api/v1/plugins'));
    expect(other.calls, isEmpty);
  });

  test('restores and safely retries an attachment-only chat', () async {
    final service = await IsolatedService.open();
    final api = gateway(service, 'attachment-owner');
    final store = MemoryConversations();
    service.seed('files', '附件会话');
    final first = Conversation(api, store, 'files');
    final reopened = Conversation(api, store, 'files');
    addTearDown(() async {
      first.dispose();
      reopened.dispose();
      api.close();
      await service.close();
    });
    final bytes = utf8.encode(IsolatedService.attachmentBytes);
    final file =
        await api.uploadFile('fixture.txt', bytes.length, Stream.value(bytes));
    expect(service.uploadForm, contains('filename="fixture.txt"'));
    expect(await api.readAttachment(file), bytes);
    await first.addDraftAttachment(file);
    await reopened.readDraft();
    expect(reopened.draftAttachments.single.key, file.key);
    expect((await store.read('another-computer', 'files')).draftAttachments,
        isEmpty);

    await reopened.enqueue('', attachments: reopened.draftAttachments);
    final record = ConversationRecord.fromJson(
        (await store.read('attachment-owner', 'files')).toJson());
    expect(record.draftAttachments, isEmpty);
    expect(record.outbox.single.attachments.single.key, file.key);
    expect(record.outbox.single.message, isEmpty);

    service.dropBeforeAccept = true;
    reopened.enable();
    await until(() =>
        service.chatAttempts.length == 2 &&
        reopened.pending.isEmpty &&
        reopened.history.any((item) => item.role == 'user'));
    expect(service.chatIds, [record.outbox.single.id]);
    expect(service.chatAttempts,
        [record.outbox.single.id, record.outbox.single.id]);
    final user = reopened.history.where((item) => item.role == 'user').single;
    expect(user.attachments.single.toJson(), file.toJson());
  });

  test('attachment reads stay on the configured artifact endpoint', () async {
    final service = await IsolatedService.open();
    final other = await IsolatedService.open();
    final api = gateway(service, 'attachment-origin');
    addTearDown(() async {
      api.close();
      await service.close();
      await other.close();
    });
    const route = '/api/v1/artifacts?path=uploads%2Ffixture.txt';
    ChatAttachment attachment(String url) =>
        ChatAttachment.fromJson({'file_url': url});
    await expectLater(
        api.readAttachment(attachment(other.address.resolve(route).toString())),
        throwsA(isA<GatewayException>()));
    await expectLater(
        api.readAttachment(
            attachment('/api/v1/config?path=uploads%2Ffixture.txt')),
        throwsA(isA<GatewayException>()));
    expect(service.calls, isEmpty);

    service.attachmentRedirect = other.address.resolve(route);
    await expectLater(api.readAttachment(attachment(route)),
        throwsA(isA<GatewayException>()));
    expect(service.calls, ['GET /api/v1/artifacts']);
    expect(other.calls, isEmpty);
  });

  test('live OpenUI deltas follow their chat and project onto its history',
      () async {
    final service = await IsolatedService.open();
    final api = gateway(service, 'live-ui');
    final session = await api.createSession('实时卡片');
    final conversation = Conversation(api, MemoryConversations(), session.id);
    addTearDown(() async {
      conversation.dispose();
      api.close();
      await service.close();
    });
    service.openUiFrames = [
      {
        'tree_id': 'table-1',
        'state': 'streaming',
        'nodes': [
          {
            'id': 'totals',
            'type': 'Table',
            'props': {
              'title': '实时汇总',
              'columns': ['数量']
            },
          }
        ],
      },
      {
        'tree_id': 'other-tree',
        'state': 'complete',
        'patch': true,
        'nodes': [
          {
            'id': 'totals',
            'props': {'title': '其他卡片'}
          }
        ],
      },
      {
        'tree_id': 'table-1',
        'patch': true,
        'state': 'complete',
        'nodes': [
          {
            'id': 'totals',
            'props': {
              'rows': [
                [23]
              ]
            }
          }
        ],
      },
    ];
    conversation.enable();
    await until(() => conversation.link == LinkState.online);
    await conversation.enqueue('生成实时汇总');
    await until(
        () => conversation.history.any((row) => row.role == 'assistant'));
    final answer =
        conversation.history.lastWhere((row) => row.role == 'assistant');
    final previews = projectOpenUi(conversation.history, api,
        updates: conversation.openUiUpdates);
    expect(conversation.openUiUpdates.keys, service.chatIds);
    expect(previews[answer]!.nodes.single['title'], '实时汇总');
    expect(previews[answer]!.nodes.single['rows'], [
      ['数量'],
      ['23']
    ]);
  });

  for (final dropReceipt in [false, true]) {
    test(
        'live-only OpenUI choice stays scoped and does not resend ($dropReceipt)',
        () async {
      final service = await IsolatedService.open();
      final api = gateway(service, 'open-ui-choice');
      final session = await api.createSession('选项测试');
      final conversation = Conversation(api, MemoryConversations(), session.id);
      addTearDown(() async {
        conversation.dispose();
        api.close();
        await service.close();
      });
      service.openUiFrames = [
        {
          'tree_id': 'table-choice',
          'state': 'waiting_input',
          'nodes': [
            {
              'id': 'choose',
              'type': 'Actions',
              'props': {
                'variant': 'quick_reply',
                'items': [
                  {'id': 'approve', 'label': '确认本轮'},
                  '取消本轮',
                ],
              }
            },
          ],
        },
      ];
      conversation.enable();
      await until(() => conversation.link == LinkState.online);
      await conversation.enqueue('选一个选项');
      await until(
          () => conversation.history.any((row) => row.role == 'assistant'));
      final owner = service.chatIds.single;
      final live = previewOpenUi(conversation.openUiUpdates[owner], api,
          liveOwner: owner);
      final cached = previewOpenUi(conversation.openUiUpdates[owner], api);
      expect(conversation.actionNodes(cached).single['enabled'], isFalse);
      await expectLater(conversation.chooseOpenUi(cached, 0, 0),
          throwsA(isA<GatewayException>()));
      expect(conversation.actionNodes(live).single['enabled'], isTrue);

      service.choiceReceipt = Completer<void>();
      service.dropChoiceReceipt = dropReceipt;
      await conversation.chooseOpenUi(live, 0, 0);
      await until(() => service.openUiChoices.length == 1);
      expect(service.openUiChoices.single['session_id'], session.id);
      expect(service.openUiChoices.single['data'], {
        'tree_id': 'table-choice',
        'widget_id': 'approve',
        'values': {'label': '确认本轮'},
      });
      await expectLater(conversation.chooseOpenUi(live, 0, 1),
          throwsA(isA<GatewayException>()));
      service.choiceReceipt!.complete();
      if (dropReceipt) {
        await until(() => conversation.link != LinkState.online);
        await until(() => conversation.link == LinkState.online);
        expect(conversation.actionNodes(live).single['enabled'], isFalse);
      } else {
        await until(() =>
            objects(conversation.actionNodes(live).single['choices'])
                .first['selected'] ==
            true);
        expect(conversation.actionNodes(live).single['enabled'], isFalse);
      }
      expect(service.openUiChoices, hasLength(1));
    });
  }

  test('enqueue consumes its own saved draft and preserves a newer edit',
      () async {
    final service = await IsolatedService.open();
    final api = gateway(service, 'draft-peer');
    final store = MemoryConversations();
    final first = Conversation(api, store, 'conversation');
    final reopened = Conversation(api, store, 'conversation');
    addTearDown(() async {
      first.dispose();
      reopened.dispose();
      api.close();
      await service.close();
    });
    await first.saveDraft('第一次编辑');
    expect(await reopened.readDraft(), '第一次编辑');

    await first.saveDraft('发送前最后一句');
    await reopened.enqueue('发送前最后一句', clearDraftIf: '第一次编辑');
    final submitted = await store.read('draft-peer', 'conversation');
    expect(submitted.outbox.single.message, '发送前最后一句');
    expect(submitted.draft, '');

    await first.saveDraft('下一句');
    await reopened.enqueue('较早文本', clearDraftIf: '');
    final saved = await store.read('draft-peer', 'conversation');
    expect(saved.draft, '下一句');
    expect((await store.read('draft-peer', 'other-session')).draft, '');
    expect((await store.read('other-computer', 'conversation')).draft, '');
  });
}
