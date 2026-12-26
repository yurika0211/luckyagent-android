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

  testWidgets('关闭会话搜索恢复较早历史页原来的阅读位置', (tester) async {
    List<Map<String, String>> rows(int begin, int end) => [
          for (var i = begin; i < end; i++)
            {
              'id': 'row-$i',
              'key': 'row-$i',
              'role': 'user',
              'body': '历史消息 $i'
            },
        ];
    final beforeSearch = {
      'rows': rows(0, 80),
      'window': 'older-boundary',
      'newer': true,
      'searching': false,
      'searchHit': '',
    };
    ScrollPosition position() =>
        tester.state<ScrollableState>(find.byType(Scrollable)).position;

    await tester.pumpWidget(page(beforeSearch));
    position().jumpTo(468);
    await tester.pump();

    await tester.pumpWidget(page({...beforeSearch, 'searching': true}));
    await tester.pumpWidget(page({
      ...beforeSearch,
      'rows': rows(0, 38),
      'searching': true,
      'searchHit': 'row-37',
    }));
    expect(position().pixels, 0);
    position().jumpTo(171);
    await tester.pump();
    await tester.pumpWidget(page({
      ...beforeSearch,
      'rows': rows(0, 19),
      'searching': true,
      'searchHit': 'row-18',
    }));
    expect(position().pixels, 0);

    await tester.pumpWidget(page(beforeSearch));
    expect(position().pixels, 468);
    expect(calls.where((call) => call.$1 == 'historyRead'), isEmpty);
  });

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
    expect(find.byTooltip('引用消息'), findsNothing);
    final second = find
        .text('一样的问题')
        .evaluate()
        .map((e) => e.renderObject! as RenderBox)
        .map((box) => box.localToGlobal(box.size.center(Offset.zero)))
        .reduce((a, b) => a.dy > b.dy ? a : b);
    await tester.longPressAt(second);
    await tester.pumpAndSettle();
    await tester.tap(find.text('引用'));
    await tester.pumpAndSettle();
    expect(calls.last, ('historyQuote', 'second'));
  });

  testWidgets('短历史顶部起排，只有最新回复显示操作栏，支持下拉刷新', (tester) async {
    final data = {
      'rows': [
        {'key': 'a', 'id': 'a', 'role': 'assistant', 'body': '上一条'},
        {'key': 'b', 'id': 'b', 'role': 'user', 'body': '问题'},
        {'key': 'c', 'id': 'c', 'role': 'assistant', 'body': '回复'},
      ],
    };
    await tester.pumpWidget(page(data));
    expect(tester.widget<ListView>(find.byType(ListView)).shrinkWrap, isTrue);
    expect(tester.getTopLeft(find.text('上一条')), const Offset(12, 14));
    expect(tester.getTopRight(find.text('问题')).dx,
        tester.getTopRight(find.byType(ChatHistory)).dx - 24);
    expect(find.text('刷新对话'), findsNothing);
    expect(find.byTooltip('引用消息'), findsOneWidget);
    await tester.tap(find.byTooltip('引用消息'));
    expect(calls.last, ('historyQuote', 'c'));
    await tester.drag(find.text('上一条'), const Offset(0, 300));
    await tester.pump();
    expect(calls, contains(('historyRefresh', '')));
    expect(find.text('正在刷新'), findsOneWidget);
    await tester.pumpWidget(page({...data, 'refreshing': true, 'loading': true}));
    expect(find.text('正在刷新'), findsOneWidget);
    await tester.pumpWidget(page({...data, 'refreshing': false, 'loading': false}));
    await tester.pump();
    expect(find.text('正在刷新'), findsNothing);
  });

  testWidgets('日期、运行详情与最新回复操作在窄屏保持原生顺序', (tester) async {
    tester.view.physicalSize = const Size(320, 560);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(
      page({
        'rows': [
          {
            'key': 'u',
            'id': 'u',
            'role': 'user',
            'date': '今天',
            'body': '问题',
            'summary': '13:28',
          },
          {
            'key': 'a',
            'id': 'a',
            'role': 'assistant',
            'body': '回答',
            'actions': true,
          },
        ],
      }),
    );
    expect(tester.getCenter(find.text('今天')).dx, 160);
    expect(tester.getTopRight(find.text('问题')).dx, 320 - 24);
    await tester.tap(find.text('运行详情 · 13:28'));
    expect(calls.last, ('historyInfo', 'u'));
    const actions = ['Copy', 'Speak', 'Retry', 'Quote', 'Info', 'Delete'];
    final labels = ['复制消息', '朗读', '重试', '引用消息', '信息', '删除'];
    for (int i = 0; i < actions.length; i++) {
      final target = find.byTooltip(labels[i]);
      expect(tester.getCenter(target).dx, 30 + 38 * i);
      await tester.tap(target);
      expect(calls.last, ('history${actions[i]}', 'a'));
    }
  });

  testWidgets('流式回复后还有排队消息时只显示一个回复提示', (tester) async {
    await tester.pumpWidget(
      page({
        'responding': true,
        'rows': [
          {'key': 'a', 'role': 'assistant', 'body': '处理中', 'live': true},
          {'key': 'b', 'role': 'user', 'body': '下一条', 'delivery': '待发送'},
        ],
      }),
    );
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
    await tester.tap(find.text('取消'));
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

  testWidgets('长历史保持懒加载，到最早处继续下拉才刷新', (tester) async {
    tester.view.physicalSize = const Size(360, 640);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    final data = <String, dynamic>{
      'rows': [
        for (var i = 0; i < 60; i++)
          {'id': 'm$i', 'key': 'm$i', 'role': 'user', 'body': '第$i条消息'},
      ],
    };
    await tester.pumpWidget(page(data));
    await tester.pump();
    expect(tester.widget<ListView>(find.byType(ListView)).shrinkWrap, isFalse);
    final position =
        tester.state<ScrollableState>(find.byType(Scrollable)).position;
    expect(position.pixels, 0);

    // 在最新消息处向下拖动只是翻看更早消息，不应误触刷新。
    await tester.drag(find.byType(ListView), const Offset(0, 200));
    await tester.pump();
    expect(calls.where((call) => call.$1 == 'historyRefresh'), isEmpty);
    expect(position.pixels, greaterThan(0));

    position.jumpTo(position.maxScrollExtent);
    await tester.pump();
    await tester.drag(find.byType(ListView), const Offset(0, 200));
    await tester.pump();
    expect(calls, contains(('historyRefresh', '')));
    expect(find.text('正在刷新'), findsOneWidget);
    await tester.pumpWidget(page({...data, 'refreshing': true, 'loading': true}));
    expect(find.text('正在刷新'), findsOneWidget);
    await tester.pumpWidget(page({...data, 'refreshing': false, 'loading': false}));
    await tester.pump();
    expect(find.text('正在刷新'), findsNothing);
  });

  testWidgets('短会话内容撑满视口后改用懒加载视口', (tester) async {
    tester.view.physicalSize = const Size(360, 480);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    final long = List.filled(40, '很长的一段回复内容').join('\n');
    Map history(String body) => {
          'rows': [
            for (var i = 0; i < 3; i++)
              {'id': 'm$i', 'key': 'm$i', 'role': 'user', 'body': body},
          ],
        };
    await tester.pumpWidget(page(history('短消息')));
    await tester.pump();
    expect(tester.widget<ListView>(find.byType(ListView)).shrinkWrap, isTrue);
    await tester.pumpWidget(page(history(long)));
    await tester.pump();
    await tester.pump();
    expect(tester.widget<ListView>(find.byType(ListView)).shrinkWrap, isFalse);
    final position =
        tester.state<ScrollableState>(find.byType(Scrollable)).position;
    expect(position.maxScrollExtent, greaterThan(0));
  });

  testWidgets('长历史滑到最早处自动加载更早一页且同一页不重复请求', (tester) async {
    tester.view.physicalSize = const Size(360, 640);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    Map history(String older) => {
          'rows': [
            for (var i = 0; i < 40; i++)
              {'id': 'm$i', 'key': 'm$i', 'role': 'user', 'body': '第$i条消息'},
          ],
          'clipped': true,
          'olderKey': older,
        };
    await tester.pumpWidget(page(history('m0')));
    await tester.pump();
    final position =
        tester.state<ScrollableState>(find.byType(Scrollable)).position;
    expect(calls.where((call) => call.$1 == 'historyOlder'), isEmpty);
    position.jumpTo(position.maxScrollExtent - 80);
    await tester.pump();
    expect(
      calls.where((call) => call.$1 == 'historyOlder').toList(),
      [('historyOlder', 'm0')],
    );
    position.jumpTo(position.maxScrollExtent);
    await tester.pump();
    expect(calls.where((call) => call.$1 == 'historyOlder').length, 1);

    await tester.pumpWidget(page(history('m-20')));
    await tester.pump();
    position.jumpTo(position.maxScrollExtent);
    await tester.pump();
    expect(calls.where((call) => call.$1 == 'historyOlder').length, 2);
  });
}
