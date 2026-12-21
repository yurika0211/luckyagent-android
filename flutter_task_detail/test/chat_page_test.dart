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
}
