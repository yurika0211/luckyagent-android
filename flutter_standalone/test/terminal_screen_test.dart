import 'dart:async';
import 'dart:convert';

// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:luckyagent_standalone/src/conversation.dart';
import 'package:luckyagent_standalone/src/gateway.dart';
import 'package:luckyagent_standalone/src/models.dart';
import 'package:luckyagent_standalone/src/screens.dart';
import 'package:luckyagent_standalone/src/terminal_monitor.dart';
import 'package:task_detail/appearance.dart';

import 'support/isolated_service.dart';

const _id = 'shell-12345678-1234-1234-1234-123456789abc';
const _chunk = '雪 <script>text</script> [link](https://example.invalid)';

class _Chat extends Conversation {
  _Chat(Gateway gateway) : super(gateway, MemoryConversations(), 'local') {
    history = [
      Message.fromJson({
        'role': 'assistant',
        'tool_calls': [
          {'id': 'a', 'name': 'terminal', 'arguments': '{"background":true}'},
        ],
      }, 0),
      Message.fromJson({
        'role': 'tool',
        'tool_call_id': 'a',
        'name': 'terminal',
        'content': 'task_id=$_id\nbackground terminal started',
      }, 1),
    ];
    terminals.projectHistory(history);
  }

  final reads = <int>[];
  final held = Completer<void>();

  @override
  Future<TerminalOutput> readTerminal(String task, int offset) async {
    expect(task, _id);
    reads.add(offset);
    if (reads.length == 2) throw const GatewayException('隔离连接中断');
    if (reads.length == 4) await held.future;
    final chunk = offset == 0 ? _chunk : '!';
    final next = offset + utf8.encode(chunk).length;
    return TerminalOutput.parse({
      'task_id': task,
      'offset': offset,
      'next_offset': next,
      'total_bytes': next + (offset == 0 ? 1 : 0),
      'chunk': chunk,
      'state': offset == 0 ? 'running' : 'exited',
      if (offset != 0) 'exit_code': 17,
    }, sessionId, task, offset);
  }
}

void main() {
  testWidgets(
      'history tap reads once, retries and resumes with no write actions',
      (tester) async {
    tester.view.devicePixelRatio = 1;
    tester.view.physicalSize = const Size(320, 640);
    addTearDown(tester.view.resetDevicePixelRatio);
    addTearDown(tester.view.resetPhysicalSize);
    final gateway = Gateway(Computer(
        id: 'local',
        address: Uri.parse('http://127.0.0.1:1'),
        key: 'fixture',
        bearer: false));
    final chat = _Chat(gateway);
    addTearDown(() {
      if (!chat.held.isCompleted) chat.held.complete();
      chat.dispose();
      gateway.close();
    });
    await tester.pumpWidget(MaterialApp(
      theme: cloverTheme(const {}),
      home: ConversationScreen(title: '隔离会话', conversation: chat),
    ));
    await tester.pumpAndSettle();
    expect(chat.reads, isEmpty);
    expect(find.text('查看进度'), findsOneWidget);
    await tester.ensureVisible(find.text('查看进度'));
    await tester.tap(find.text('查看进度'));
    await tester.pumpAndSettle();
    expect(chat.reads, [0]);
    expect(find.text('运行中'), findsOneWidget);
    expect(
        find.byWidgetPredicate((w) => w is SelectableText && w.data == _chunk),
        findsOneWidget);
    expect(find.text('取消任务'), findsNothing);
    await tester.tap(find.text('继续读取'));
    await tester.pumpAndSettle();
    final cursor = utf8.encode(_chunk).length;
    expect(chat.terminals.cursor(_id), cursor);
    expect(find.textContaining('保留读取位置'), findsOneWidget);
    await tester.tap(find.text('重试读取'));
    await tester.pumpAndSettle();
    expect(chat.reads, [0, cursor, cursor]);
    expect(find.text('失败 · 退出码 17'), findsOneWidget);
    expect(find.text('刷新'), findsNothing);
    await tester.pageBack();
    await tester.pumpAndSettle();
    expect(find.text('继续查看'), findsOneWidget);
    await tester.ensureVisible(find.text('继续查看'));
    await tester.tap(find.text('继续查看'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 500));
    expect(chat.reads.last, cursor + 1);
    await tester.pageBack();
    await tester.pumpAndSettle();
    chat.held.complete();
    await tester.pump();
    expect(chat.terminals.cursor(_id), cursor + 1);
    expect(chat.reads, hasLength(4));
    expect(tester.takeException(), isNull);
    await tester.pumpWidget(const SizedBox.shrink());
  });
}
