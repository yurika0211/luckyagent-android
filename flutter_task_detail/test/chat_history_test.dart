// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:task_detail/chat_history.dart';

void main() {
  final calls = <(String, String)>[];
  setUp(calls.clear);
  Widget page(Map data) => MaterialApp(
        home: Scaffold(
          body: ChatHistory(
            data: data,
            action: (name, [value = '']) => calls.add((name, value)),
          ),
        ),
      );

  testWidgets('连续同文消息不合并，流式更新替换原行，引用对应消息', (tester) async {
    tester.view.physicalSize = const Size(320, 800);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    Map history(String answer) => {
          'rows': [
            for (final id in ['first', 'second'])
              {'id': id, 'key': id, 'role': 'user', 'body': '一样的问题'},
            {
              'id': 'reply',
              'key': 'reply',
              'role': 'assistant',
              'body': answer,
              'live': true,
            },
          ],
        };
    await tester.pumpWidget(page(history('初稿')));
    await tester.pumpWidget(page(history('完整回复')));
    expect(find.text('一样的问题'), findsNWidgets(2));
    expect(find.text('初稿'), findsNothing);
    expect(find.text('完整回复'), findsOneWidget);
    expect(find.text('正在回复…'), findsOneWidget);
    await tester.tap(find.byTooltip('引用消息').first);
    expect(calls.last, ('historyQuote', 'second'));
  });

  testWidgets('流式回复后还有排队消息时只显示一个回复提示', (tester) async {
    await tester.pumpWidget(page({
      'responding': true,
      'rows': [
        {'key': 'a', 'role': 'assistant', 'body': '处理中', 'live': true},
        {'key': 'b', 'role': 'user', 'body': '下一条', 'delivery': '待发送'},
      ],
    }));
    expect(find.text('待发送'), findsOneWidget);
    expect(find.text('正在回复…'), findsOneWidget);
  });

  testWidgets('任务卡取消、隐藏、详情与会话入口独立，轮询后仍确认原任务', (tester) async {
    tester.view.physicalSize = const Size(320, 560);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    Map history(double progress) => {
          'rows': [],
          'more': true,
          'work': {
            'kind': 'Task',
            'id': 'a',
            'title': '生成周报',
            'status': '进行中',
            'cancel': true,
            'progress': progress,
          },
          'panel': [
            {'kind': 'Memory', 'id': 'page'},
          ],
        };
    await tester.pumpWidget(page(history(.46)));
    expect(find.textContaining('46%'), findsOneWidget);
    await tester.tap(find.text('打开详情'));
    await tester.tap(find.byTooltip('关闭卡片'));
    await tester.tap(find.text('记忆'));
    await tester.tap(find.text('加载更早消息'));
    await tester.tap(find.text('取消任务'));
    await tester.pumpAndSettle();
    await tester.pumpWidget(page(history(.75)));
    await tester.tap(find.text('确认取消'));
    await tester.pumpAndSettle();
    expect(calls, [
      ('historyWorkDetail:Task', 'a'),
      ('historyWorkClose:Task', 'a'),
      ('historyLinkOpen:Memory', 'page'),
      ('historyMore', ''),
      ('historyWorkCancel:Task', 'a'),
    ]);
  });

  testWidgets('阅读旧消息时流式更新不会跳回底部', (tester) async {
    Map history(String reply) => {
          'rows': [
            for (int i = 0; i < 40; i++)
              {'id': 'm$i', 'key': 'm$i', 'role': 'user', 'body': '第$i条'},
            {
              'id': 'last',
              'key': 'last',
              'role': 'assistant',
              'body': reply,
              'live': true,
            },
          ],
        };
    await tester.pumpWidget(page(history('第一段')));
    await tester.drag(find.byType(ListView), const Offset(0, 500));
    await tester.pumpAndSettle();
    await tester.pumpWidget(page(history('第二段')));
    expect(find.byTooltip('回到底部'), findsOneWidget);
    await tester.tap(find.byTooltip('回到底部'));
    await tester.pumpAndSettle();
    expect(find.text('第二段'), findsOneWidget);
  });
}
