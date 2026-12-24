// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:task_detail/chat_page.dart';

void main() {
  final calls = <(String, String)>[];
  setUp(calls.clear);
  Widget page(int ack, String text, {bool busy = false}) => MaterialApp(
          home: Scaffold(
              body: ChatPage(data: {
        'ack': ack,
        'text': text,
        'quote': '',
        'busy': busy,
        'queued': 0,
        'activity': '',
        'history': {'rows': [], 'responding': busy}
      }, action: (name, [value = '']) => calls.add((name, value)))));
  testWidgets('流式更新不会吞输入，回执不能抹掉下一条草稿', (tester) async {
    tester.view.physicalSize = const Size(320, 480);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(page(0, '草稿'));
    final field = find.byType(TextField);
    await tester.enterText(field, '下一行\n文字');
    await tester.pumpWidget(page(0, '草稿', busy: true));
    expect(find.text('下一行\n文字'), findsOneWidget);
    expect(find.text('正在回复…'), findsOneWidget);
    await tester.tap(find.byTooltip('发送'));
    await tester.pump();
    await tester.tap(find.byTooltip('发送'));
    expect(tester.widget<TextField>(field).controller!.text, isEmpty);
    await tester.enterText(field, '继续');
    await tester.pumpWidget(page(2, '', busy: true));
    expect(find.text('继续'), findsOneWidget);
    await tester.tap(find.byTooltip('停止回复'));
    expect(calls, [
      ('edit', '1\n下一行\n文字'),
      ('send:', '2\n下一行\n文字'),
      ('edit', '3\n继续'),
      ('stop', '')
    ]);
  });
  testWidgets('原生尺寸输入栏可查看上下文、录音和发送', (tester) async {
    tester.view.physicalSize = const Size(320, 480);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(MaterialApp(
        home: Scaffold(
            body: ChatPage(data: {
      'ack': 0,
      'text': '',
      'quote': '',
      'busy': false,
      'queued': 0,
      'activity': '已读到这轮对话',
      'history': {'rows': []},
      'contextVisible': true,
      'contextLabel': '128K',
      'contextRatio': 0.65,
    }, action: (name, [value = '']) => calls.add((name, value))))));
    expect(tester.getSize(find.byTooltip('发送')).width, 44);
    expect(tester.getTopLeft(find.byType(TextField)).dx, 58);
    await tester.tap(find.byTooltip('上下文用量'));
    await tester.tap(find.byTooltip('录音'));
    await tester.tap(find.byTooltip('发送'));
    expect(calls, [('context', ''), ('voice', '')]);
    await tester.enterText(find.byType(TextField), '你好');
    await tester.pump();
    await tester.tap(find.byTooltip('发送'));
    expect(calls.last, ('send:', '2\n你好'));
  });

  testWidgets('两次相同文本对应两个独立发送意图', (tester) async {
    await tester.pumpWidget(page(0, ''));
    for (var i = 1; i <= 2; i++) {
      await tester.enterText(find.byType(TextField), 'same');
      await tester.pump();
      await tester.tap(find.byTooltip('发送'));
      await tester.pumpWidget(page(i * 2, '', busy: true));
      expect(find.text('same'), findsNothing);
    }
    expect(calls.where((c) => c.$1 == 'send:'),
        [('send:', '2\nsame'), ('send:', '4\nsame')]);
  });
  testWidgets('重试不会覆盖本地草稿、引用或未完成的发送', (tester) async {
    Widget withReply(int ack, {String quote = '', bool busy = false}) =>
        MaterialApp(
            home: Scaffold(
                body: ChatPage(data: {
          'ack': ack,
          'text': '',
          'quote': quote,
          'busy': busy,
          'queued': 0,
          'activity': '',
          'history': {
            'rows': [
              {
                'key': 'a',
                'id': 'a',
                'role': 'assistant',
                'body': '回答',
                'actions': true
              }
            ]
          },
        }, action: (name, [value = '']) => calls.add((name, value)))));
    final retry = find.byTooltip('重试');
    await tester.pumpWidget(withReply(0));
    await tester.enterText(find.byType(TextField), '本地草稿');
    await tester.pump();
    await tester.tap(retry);
    await tester.pumpAndSettle();
    expect(find.text('本地草稿'), findsOneWidget);
    expect(find.text('请先处理草稿或引用，再重试'), findsOneWidget);
    await tester.pump(const Duration(seconds: 3));
    await tester.pumpAndSettle();
    await tester.tap(find.byTooltip('发送'));
    await tester.pump();
    await tester.tap(retry);
    await tester.pumpWidget(withReply(2, quote: '引用'));
    await tester.tap(retry);
    await tester.pumpWidget(withReply(2, busy: true));
    await tester.tap(retry);
    expect(calls.where((event) => event.$1 == 'historyRetry'), isEmpty);
    await tester.pumpWidget(withReply(2));
    await tester.tap(retry);
    expect(calls.last, ('historyRetry', 'a'));
  });
}
