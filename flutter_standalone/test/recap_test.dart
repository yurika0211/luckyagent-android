import 'dart:async';
import 'dart:io';

// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:luckyagent_standalone/src/client.dart';
import 'package:luckyagent_standalone/src/conversation.dart';
import 'package:luckyagent_standalone/src/gateway.dart';
import 'package:luckyagent_standalone/src/models.dart';
import 'package:luckyagent_standalone/src/recap_screen.dart';
import 'package:luckyagent_standalone/src/screens.dart';
import 'package:task_detail/appearance.dart';

import 'support/isolated_service.dart';

HistoryPage _page(String? body, {int offset = 0}) => HistoryPage.fromJson({
      'id': 'shared',
      'recap': body,
      'recap_updated_at': '2026-05-23T10:15:00',
      'message_count': 2,
      'messages': [
        {'id': 'm-$offset', 'role': 'assistant', 'content': '消息 $offset'}
      ],
    }, offset: offset, limit: 1);

class _RecapGateway extends Gateway {
  _RecapGateway(String name)
      : super(Computer(
          id: name,
          address: Uri.parse('http://127.0.0.1:1'),
          key: 'fixture',
          bearer: false,
        ));

  int reads = 0;
  bool fail = false;
  String? latest = '聊天回顾';
  Completer<HistoryPage>? delay;

  @override
  Future<List<Session>> sessions() async => [
        Session.fromJson({
          'id': 'shared',
          'title': '隔离会话',
          'recap': ' \n  列表摘要 \n第二行',
        }),
      ];

  @override
  Future<WebSocket> socket(String session) => Completer<WebSocket>().future;

  @override
  Future<HistoryPage> history(
    String session, {
    int offset = 0,
    int limit = 40,
    bool full = false,
  }) async {
    expect(session, 'shared');
    expect(full, isFalse);
    if (limit == 1) {
      expect(offset, 0);
      reads++;
      if (fail) throw const GatewayException('回顾读取失败');
      if (delay case final gate?) return gate.future;
    }
    return _page(offset == 0 ? latest : '上一页旧摘要', offset: offset);
  }
}

void main() {
  test('recap labels match the native precedence and omit absent metadata', () {
    for (final entry in {
      '测试です': '振り返り',
      '漢字와 함께': '돌아보기',
      '中文回顾': '回顾',
      'Today': 'Recap',
    }.entries) {
      final recap = SessionRecap.fromJson({
        'recap': entry.key,
        'recap_updated_at': 'invalid',
      })!;
      expect(recap.label, entry.value);
      expect(recap.updatedAt, isNull);
    }
    expect(SessionRecap.fromJson({'recap': '  \n  '}), isNull);
    expect(SessionRecap.fromJson({}), isNull);
  });

  test('opening and reopening only uses the current computer’s preview',
      () async {
    final api = _RecapGateway('here');
    final workspace = Workspace(api, MemoryConversations())..activate();
    addTearDown(workspace.dispose);
    await Future<void>.delayed(Duration.zero);
    final foreign = Session.fromJson({'id': 'shared', 'recap': '别的电脑'});
    final chat = workspace.open(foreign);
    expect(chat.recap?.firstLine, '列表摘要');
    await Future<void>.delayed(Duration.zero);
    expect(chat.recap?.body, '聊天回顾');
    workspace.leave(chat);
    expect(chat.recap, isNull);
    expect(workspace.open(foreign).recap?.firstLine, '列表摘要');
  });

  test('older pages and delayed reads never replace fresh or switched recaps',
      () async {
    final a = _RecapGateway('a');
    final b = _RecapGateway('b')..latest = '另一台电脑';
    final first = Conversation(a, MemoryConversations(), 'shared')..enable();
    final second = Conversation(b, MemoryConversations(), 'shared')..enable();
    addTearDown(() {
      first.dispose();
      second.dispose();
      a.close();
      b.close();
    });
    await Future<void>.delayed(Duration.zero);
    expect(first.recap?.body, '聊天回顾');
    await first.refresh(older: true);
    expect(first.recap?.body, '聊天回顾');
    final messages = first.history;
    await first.readRecap();
    expect(first.history, same(messages));
    a.delay = Completer<HistoryPage>();
    final previous = first.readRecap();
    a.latest = '更新后的回顾';
    await first.refresh();
    a.delay!.complete(_page('迟到的旧回顾'));
    await previous;
    expect(first.recap?.body, '更新后的回顾');

    a.delay = Completer<HistoryPage>();
    final reply = first.readRecap();
    first.disable();
    a.delay!.complete(_page('旧电脑'));
    await expectLater(reply, throwsA(isA<GatewayException>()));
    expect(first.recap, isNull);
    expect(second.recap?.body, '另一台电脑');
    expect(b.reads, 0);
  });

  testWidgets('session to collapsed recap, detail, retry, back and switch',
      (tester) async {
    tester.view.devicePixelRatio = 1;
    tester.view.physicalSize = const Size(320, 640);
    addTearDown(tester.view.resetDevicePixelRatio);
    addTearDown(tester.view.resetPhysicalSize);
    final api = _RecapGateway('old');
    final workspace = Workspace(api, MemoryConversations())..activate();
    addTearDown(workspace.dispose);
    await tester.pumpWidget(MaterialApp(
      theme: cloverTheme(const {}),
      home: SessionsScreen(workspace: workspace, onComputers: () {}),
    ));
    await tester.pumpAndSettle();
    await tester.tap(find.text('列表摘要'));
    await tester.pumpAndSettle();
    expect(find.byType(RecapCard), findsOneWidget);
    expect(find.text('聊天回顾'), findsNothing);
    await tester.tap(find.text('◇  回顾'));
    await tester.pumpAndSettle();
    expect(find.text('聊天回顾'), findsOneWidget);
    expect(api.reads, 0);

    api.fail = true;
    await tester.tap(find.text('完整回顾'));
    await tester.pumpAndSettle();
    expect(find.text('回顾读取失败'), findsOneWidget);
    await tester.tap(find.text('重试'));
    await tester.pumpAndSettle();
    expect(find.text('回顾读取失败'), findsOneWidget);
    expect(tester.takeException(), isNull);
    api.fail = false;
    api.latest = '明确请求后的回顾';
    await tester.tap(find.text('重试'));
    await tester.pumpAndSettle();
    expect(find.text('更新于 2026-05-23 10:15'), findsOneWidget);
    expect(find.text('明确请求后的回顾'), findsOneWidget);
    await tester.pageBack();
    await tester.pumpAndSettle();
    expect(api.reads, 3);

    final chat = workspace.selected!;
    final history = chat.history;
    api.latest = '前台刷新后的回顾';
    for (final state in [
      AppLifecycleState.inactive,
      AppLifecycleState.hidden,
      AppLifecycleState.paused,
      AppLifecycleState.hidden,
      AppLifecycleState.inactive,
      AppLifecycleState.resumed,
    ]) {
      tester.binding.handleAppLifecycleStateChanged(state);
    }
    await tester.pumpAndSettle();
    expect(api.reads, 4);
    expect(chat.history, same(history));
    expect(find.text('前台刷新后的回顾'), findsOneWidget);
    chat.activity = [
      {'run_id': 'busy', 'state': 'running'}
    ];
    await chat.refresh();
    await tester.pumpAndSettle();
    expect(find.byType(RecapCard), findsNothing);
    api.latest = null;
    await tester.tap(find.byTooltip('会话回顾'));
    await tester.pumpAndSettle();
    expect(find.text('这个会话还没有回顾。'), findsOneWidget);
    api.delay = Completer<HistoryPage>();
    await tester.tap(find.text('重新读取'));
    await tester.pump();
    workspace.deactivate();
    api.delay!.complete(_page('不应显示'));
    await tester.pumpAndSettle();
    expect(find.text('会话已切换，请返回会话列表'), findsOneWidget);
    expect(find.text('不应显示'), findsNothing);
    expect(api.reads, 6);
    expect(tester.takeException(), isNull);
    await tester.pumpWidget(const SizedBox.shrink());
  });
}
