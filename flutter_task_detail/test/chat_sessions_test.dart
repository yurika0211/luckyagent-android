// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:task_detail/chat_sessions.dart';

void main() {
  final events = <String>[];
  Widget page(List<Map> groups) => MaterialApp(
    home: Scaffold(
      body: ChatSessions(
        data: {'groups': groups, 'query': '', 'error': '', 'loading': false},
        action: (name, [value = '']) => events.add('$name/$value'),
      ),
    ),
  );
  setUp(events.clear);
  testWidgets('相同分组名称按稳定键区分，操作使用原始会话 ID', (tester) async {
    tester.view.physicalSize = const Size(304, 680);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(
      page([
        for (final key in ['fixed:worker', 'project:Worker'])
          {
            'name': 'Worker',
            'key': key,
            'canCreate': false,
            'rows': [
              {
                'id': 'id-$key',
                'title': '同名',
                'summary': '草稿',
                'meta': '10:30',
                'working': true,
                'unread': true,
              },
            ],
          },
      ]),
    );
    expect(find.text('草稿'), findsNothing);
    expect(tester.getTopLeft(find.text('Worker').first).dx, 56);
    expect(tester.getSize(find.byIcon(Icons.search)).width, 20);
    await tester.tap(find.text('Worker').last);
    await tester.pumpAndSettle();
    expect(find.text('草稿'), findsOneWidget);
    expect(tester.getTopLeft(find.text('同名')).dx, 28);
    expect(
      tester.getCenter(find.text('Working')).dy,
      closeTo(tester.getCenter(find.text('同名')).dy, 0.1),
    );
    expect(tester.takeException(), isNull);
    expect(find.text('未读'), findsOneWidget);
    expect(find.text('Working'), findsOneWidget);
    expect(find.byTooltip('组内新建会话'), findsNothing);
    await tester.longPress(find.text('同名'));
    await tester.tap(find.text('同名'));
    expect(events, ['manage/id-project:Worker', 'select/id-project:Worker']);
  });
  testWidgets('空列表新建和提交搜索', (tester) async {
    await tester.pumpWidget(page([]));
    await tester.tap(find.text('新建会话'));
    await tester.enterText(find.byType(EditableText), '项目');
    await tester.testTextInput.receiveAction(TextInputAction.search);
    expect(events, ['create/', 'query/项目', 'search/项目']);
    await tester.pump();
    await tester.tap(find.byTooltip('清空'));
    await tester.pump();
    expect(events.last, 'search/');
    expect(find.byTooltip('清空'), findsNothing);
  });
}
