import 'dart:async';

import 'package:flutter_test/flutter_test.dart';
import 'package:luckyagent_standalone/src/client.dart';
import 'package:luckyagent_standalone/src/conversation.dart';
import 'package:luckyagent_standalone/src/gateway.dart';
import 'package:luckyagent_standalone/src/models.dart';
import 'package:luckyagent_standalone/src/storage.dart';

import 'support/isolated_service.dart';

class _Computers implements ComputerStore {
  List<Computer> saved = const [];
  String? active;

  @override
  Future<({List<Computer> computers, String? activeId})> read() async =>
      (computers: saved, activeId: active);

  @override
  Future<void> write(List<Computer> computers, String? activeId) async {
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

  test('drops queued work on stop and keeps cancellation after restoring',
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
    await conversation.enqueue('不应提交');
    await conversation.stop();
    await until(() => conversation.pending.isEmpty);
    expect(service.stops, [session.id]);
    expect(service.chatIds, hasLength(1));
    conversation.disable();

    restored = Conversation(api, store, session.id)..enable();
    await until(() => restored?.link == LinkState.online);
    expect(restored.pending, isEmpty);
    expect(service.chatIds, hasLength(1));
  });
}
