// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:task_detail/work_page.dart';

void main() {
  const row = {
    'id': 't1',
    'title': '执行构建',
    'status': '运行中',
    'group': '进行中',
    'meta': 'Agent',
    'note': '',
    'progress': .4,
    'metrics': '1/2',
    'session': true,
    'description': '详情',
    'preview': '',
  };
  const tasks = {
    'page': 'tasks',
    'rows': [row],
    'query': '',
    'filter': 'All',
    'error': '',
    'loading': false,
    'empty': false,
  };
  final events = <String>[];
  Future<void> show(WidgetTester tester, Map data) async {
    events.clear();
    tester.view.physicalSize = const Size(320, 780);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(
      MaterialApp(
        home: Scaffold(
          body: WorkPage(
            data: data,
            action: (name, [value = '']) => events.add('$name/$value'),
          ),
        ),
      ),
    );
  }

  testWidgets(
    'task progress, result and hide confirmation stay distinct on narrow screens',
    (tester) async {
      await show(tester, tasks);
      expect(find.textContaining('40%'), findsOneWidget);
      await tester.ensureVisible(find.text('打开结果'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('打开结果'));
      await tester.tap(find.text('隐藏'));
      await tester.pumpAndSettle();
      expect(events, ['workResult/t1']);
      await tester.tap(find.text('确认隐藏'));
      await tester.pumpAndSettle();
      expect(events, ['workResult/t1', 'workHide/t1']);
    },
  );

  testWidgets('search dispatches only the newest query', (tester) async {
    await show(tester, tasks);
    await tester.enterText(find.byType(EditableText), 'a');
    await tester.enterText(find.byType(EditableText), 'ab');
    await tester.pump(const Duration(milliseconds: 200));
    expect(events, ['workQuery/ab']);
  });

  testWidgets('background graph selection opens the correct task', (
    tester,
  ) async {
    const root = {
      'id': 'blackboard',
      'kind': 'Blackboard',
      'title': '共享任务黑板',
      'status': '运行中',
      'subtitle': '统计',
      'x': 144.0,
      'y': 16.0,
      'w': 264.0,
      'h': 148.0,
    };
    await show(tester, {
      ...tasks,
      'page': 'background',
      'pool': '',
      'heartbeat': [],
      'nodes': [
        root,
        {
          ...root,
          'id': 'task:t1',
          'task': 't1',
          'title': '任务节点',
          'kind': 'Task',
          'y': 228.0,
        },
      ],
      'edges': [
        ['blackboard', 'task:t1', true],
      ],
    });
    await tester.tap(find.text('任务节点'));
    await tester.pumpAndSettle();
    await tester.ensureVisible(find.text('查看详情'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('查看详情'));
    expect(events, ['workOpen/t1']);
    await tester.tap(find.text('列表'));
    await tester.pumpAndSettle();
    expect(find.text('任务节点'), findsNothing);
    expect(find.text('执行构建'), findsOneWidget);
  });
}
