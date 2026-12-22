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
    await tester.pumpAndSettle();
    await tester.tap(find.text('取消'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('同名'));
    expect(events, ['select/id-project:Worker']);
  });
  testWidgets('空列表新建和提交搜索', (tester) async {
    await tester.pumpWidget(page([]));
    await tester.tap(find.text('新建会话'));
    await tester.pumpAndSettle();
    await tester.enterText(find.byType(TextField).last, ' 会话 ');
    await tester.pump();
    await tester.tap(find.text('创建'));
    await tester.pumpAndSettle();
    await tester.enterText(find.byType(EditableText), '项目');
    await tester.testTextInput.receiveAction(TextInputAction.search);
    expect(events, [
      'create/{"target":"","text":"会话","original":""}',
      'query/项目',
      'search/项目',
    ]);
    await tester.pump();
    await tester.tap(find.byTooltip('清空'));
    await tester.pump();
    expect(events.last, 'search/');
    expect(find.byTooltip('清空'), findsNothing);
  });

  for (final fixed in [false, true]) {
    testWidgets('组内创建及长按操作 fixed=$fixed', (tester) async {
      tester.view.physicalSize = const Size(304, 680);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.reset);
      await tester.pumpWidget(
        page([
          {
            'name': '组',
            'key': 'g',
            'canCreate': !fixed,
            'newProject': '组',
            'rows': [
              {
                'id': 'abc',
                'title': '短名',
                'editTitle': '完整名称',
                'summary': '',
                'meta': '',
                'project': '组',
                'fixedRole': fixed,
                'pinned': fixed,
              },
            ],
          },
        ]),
      );
      Future<void> tap(String label) async {
        await tester.tap(find.text(label));
        await tester.pumpAndSettle();
      }

      Future<void> menu() async {
        await tester.longPress(find.text('短名'));
        await tester.pumpAndSettle();
        expect(find.text('项目分类'), fixed ? findsNothing : findsOneWidget);
      }

      if (!fixed) {
        await tester.tap(find.byTooltip('组内新建会话'));
        await tester.pumpAndSettle();
        expect(find.text('在「组」新建'), findsOneWidget);
        await tester.enterText(find.byType(TextField).last, '测试');
        await tester.pump();
        await tap('创建');
        expect(
          events.removeLast(),
          'create/{"target":"g","text":"测试","original":"组"}',
        );
      }
      await tap('组');
      await menu();
      await tap(fixed ? '取消置顶' : '置顶');
      expect(
        events.removeLast(),
        'pin/{"target":"abc","text":"","original":"$fixed"}',
      );
      if (!fixed) {
        await menu();
        await tap('项目分类');
        await tap('清除');
        expect(
          events.removeLast(),
          'project/{"target":"abc","text":"","original":"组"}',
        );
      }
      for (final waitForFrame in [false, true]) {
        await menu();
        await tap('修改名称');
        expect(find.text('完整名称'), findsOneWidget);
        await tester.enterText(find.byType(TextField).last, '新名');
        if (waitForFrame) await tester.pump();
        await tap('保存');
        expect(
          events.removeLast(),
          'rename/{"target":"abc","text":"新名","original":"完整名称"}',
        );
      }
      await menu();
      await tap('删除会话');
      await tap('取消');
      expect(events, isEmpty);
      await menu();
      await tap('删除会话');
      await tap('删除');
      expect(
        events.single,
        'delete/{"target":"abc","text":"","original":"完整名称"}',
      );
    });
  }
}
