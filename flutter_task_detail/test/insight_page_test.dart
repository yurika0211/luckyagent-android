// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:task_detail/insight_page.dart';

void main() {
  late List<String> actions;
  setUp(() => actions = []);
  Widget page(Map data) => MaterialApp(
    home: Scaffold(
      body: InsightPage(
        data: data,
        action: (name, [value = '']) => actions.add('$name=$value'),
      ),
    ),
  );

  testWidgets('轨迹按结果和参数筛选，确认隐藏时传原始记录键', (tester) async {
    tester.view.physicalSize = const Size(320, 900);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(
      page({
        'page': 'trajectory',
        'session': 'alpha',
        'total': 2,
        'success': 1,
        'failure': 1,
        'records': [
          {'key': 'ok', 'name': 'read', 'ok': true, 'args': 'memo'},
          {
            'key': 'page-3-fail-1',
            'name': 'send',
            'ok': false,
            'args': 'memo',
            'error': 'timeout',
          },
        ],
      }),
    );
    await tester.tap(find.text('失败').first);
    await tester.pumpAndSettle();
    expect(find.text('read'), findsNothing);
    await tester.enterText(find.byType(EditableText), 'MEMO');
    await tester.pumpAndSettle();
    expect(find.text('send'), findsOneWidget);
    await tester.tap(find.text('隐藏'));
    await tester.pumpAndSettle();
    expect(actions, ['filter=Failure']);
    await tester.tap(find.text('确认隐藏'));
    await tester.pumpAndSettle();
    expect(actions.last, 'hide=page-3-fail-1');
  });

  testWidgets('缺少会话时不显示上个会话的记录', (tester) async {
    await tester.pumpWidget(
      page({
        'page': 'trajectory',
        'session': '',
        'records': [
          {'name': 'old'},
        ],
      }),
    );
    expect(find.text('old'), findsNothing);
    await tester.tap(find.text('返回聊天'));
    expect(actions, ['chat=']);
  });

  testWidgets('召回追踪支持暂停单步、选取图外结果和重播', (tester) async {
    tester.view.physicalSize = const Size(320, 1400);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(
      page({
        'page': 'memory',
        'session': 'a',
        'nodes': [
          {'id': 'a', 'title': '本地'},
        ],
        'trace': {
          'query': 'test',
          'seeds': [
            {'id': 'a'},
          ],
          'hops': [
            {'depth': 1, 'from': 'a', 'to': 'b'},
          ],
          'results': [
            {'id': 'b', 'ref': '图外', 'content': '召回片段'},
          ],
        },
      }),
    );
    await tester.tap(find.text('暂停'));
    await tester.pump(const Duration(seconds: 1));
    expect(find.text('图外'), findsNothing);
    await tester.tap(find.text('单步'));
    await tester.pump();
    await tester.tap(find.text('图外').first);
    await tester.pump();
    expect(find.text('召回片段'), findsOneWidget);
    await tester.tap(find.text('重置'));
    await tester.pump();
    await tester.tap(find.text('播放'));
    await tester.pump(const Duration(seconds: 1));
    expect(find.text('最终结果'), findsOneWidget);
    await tester.enterText(find.byType(EditableText).first, '新问题');
    await tester.pump();
    await tester.tap(find.text('召回'));
    expect(actions.last, 'trace=新问题');
  });
}
