// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:luckyagent_standalone/src/conversation.dart';
import 'package:luckyagent_standalone/src/gateway.dart';
import 'package:luckyagent_standalone/src/models.dart';
import 'package:luckyagent_standalone/src/screens.dart';
import 'package:task_detail/appearance.dart';
import 'package:task_detail/chat_history.dart';

import 'support/isolated_service.dart';

class _ExternalRuns extends Conversation {
  _ExternalRuns(Gateway gateway)
      : super(gateway, MemoryConversations(), 'shared') {
    activity = [
      {'run_id': 'keep', 'state': 'running'},
      {'run_id': 'chosen', 'state': 'queued'},
    ];
  }

  final selected = <String>[];

  @override
  bool canStopRun(Json row) => activity.contains(row);

  @override
  Future<void> stopRun(Json row) async {
    selected.add(row['run_id'] as String);
  }
}

void main() {
  testWidgets('a narrow chat explicitly confirms just one external run',
      (tester) async {
    tester.view.devicePixelRatio = 1;
    tester.view.physicalSize = const Size(320, 640);
    addTearDown(tester.view.resetDevicePixelRatio);
    addTearDown(tester.view.resetPhysicalSize);
    final api = Gateway(Computer(
      id: 'test',
      address: Uri.parse('http://127.0.0.1:1'),
      key: 'fixture',
      bearer: false,
    ));
    final conversation = _ExternalRuns(api);
    addTearDown(() {
      conversation.dispose();
      api.close();
    });

    await tester.pumpWidget(MaterialApp(
      theme: cloverTheme(const {}),
      home: ConversationScreen(title: '共享会话', conversation: conversation),
    ));
    await tester.pump();
    expect(find.byTooltip('停止'), findsNothing);
    expect(find.byTooltip('停止运行 keep'), findsOneWidget);
    final button = find.byTooltip('停止运行 chosen');
    await tester.tap(button);
    await tester.pumpAndSettle();
    expect(find.textContaining('运行 ID  chosen'), findsOneWidget);
    await tester.tap(find.text('返回'));
    await tester.pumpAndSettle();
    expect(conversation.selected, isEmpty);
    await tester.tap(button);
    await tester.pumpAndSettle();
    await tester.tap(find.text('停止运行'));
    await tester.pumpAndSettle();
    expect(conversation.selected, ['chosen']);
    expect(tester.takeException(), isNull);
    await tester.pumpWidget(const SizedBox.shrink());
  });

  testWidgets(
      'the independent conversation uses shared history and reopens its draft',
      (tester) async {
    tester.view.devicePixelRatio = 1;
    tester.view.physicalSize = const Size(320, 640);
    addTearDown(tester.view.resetDevicePixelRatio);
    addTearDown(tester.view.resetPhysicalSize);
    final store = MemoryConversations();
    final endpoint = Gateway(Computer(
      id: 'fixture',
      address: Uri.parse('http://127.0.0.1:1'),
      key: 'fixture-key',
      bearer: false,
    ));
    final first = Conversation(endpoint, store, 'chat');
    final restored = Conversation(endpoint, store, 'chat');
    addTearDown(() {
      first.dispose();
      restored.dispose();
      endpoint.close();
    });
    Widget open(Conversation conversation) => MaterialApp(
          theme: cloverTheme(const {}),
          home: ConversationScreen(title: '隔离会话', conversation: conversation),
        );

    await tester.pumpWidget(open(first));
    await tester.pump();
    expect(find.byType(ChatHistory), findsOneWidget);
    await tester.enterText(find.byType(TextField), '保留这一份草稿');
    await tester.pump(const Duration(milliseconds: 350));
    await tester.pump();
    expect((await store.read('fixture', 'chat')).draft, '保留这一份草稿');
    await first.addDraftAttachment(ChatAttachment.fromJson({
      'file_name': 'restored-note.txt',
      'file_path': 'uploads/restored-note.txt',
    }));

    await tester.pumpWidget(const SizedBox.shrink());
    await tester.pumpWidget(open(restored));
    await tester.pump();
    expect(tester.widget<TextField>(find.byType(TextField)).controller?.text,
        '保留这一份草稿');
    expect(find.widgetWithText(InputChip, 'restored-note.txt'), findsOneWidget);
    expect(tester.takeException(), isNull);

    await tester.pumpWidget(const SizedBox.shrink());
  });
}
