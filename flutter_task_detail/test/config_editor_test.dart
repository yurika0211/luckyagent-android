// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:task_detail/config_editor.dart';

void main() {
  testWidgets('未明确选值时禁止覆盖布尔和文本配置', (tester) async {
    final events = <String>[];
    await tester.pumpWidget(MaterialApp(
        home: Scaffold(
            body: ConfigEditor(data: {
      'ready': true,
      'revision': 1,
      'report': '',
      'rows': [
        {
          'path': 'enabled',
          'type': 'boolean',
          'secret': false,
          'group': '即时生效'
        },
        {'path': 'name', 'type': 'string', 'secret': false, 'group': '即时生效'},
      ],
    }, action: (name, [value = '']) => events.add(name)))));
    for (final index in [1, 0]) {
      await tester.tap(find.text('编辑').at(index));
      await tester.pumpAndSettle();
      expect(
          tester
              .widget<FilledButton>(find.widgetWithText(FilledButton, '暂存'))
              .onPressed,
          isNull);
      if (index == 1) {
        await tester.tap(find.text('取消'));
      } else {
        await tester.tap(find.text('关闭'));
        await tester.pump();
        await tester.tap(find.text('暂存'));
      }
      await tester.pumpAndSettle();
    }
    expect(events, ['dirty']);
    expect(find.text('暂存值：false'), findsOneWidget);
  });

  testWidgets('窄屏校验、只发送修改字段、失败保留草稿、成功清除', (tester) async {
    tester.view.physicalSize = const Size(320, 800);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    final calls = <(String, String)>[];
    Widget editor({int revision = 1, bool failed = false}) => MaterialApp(
            home: Scaffold(
                body: ConfigEditor(data: {
          'ready': true,
          'revision': revision,
          'report': '',
          'failed': failed,
          'rows': [
            {
              'path': 'port',
              'type': 'integer',
              'secret': false,
              'group': '即时生效'
            },
            {
              'path': 'api_key',
              'type': 'string',
              'secret': true,
              'group': '重启后生效'
            }
          ],
        }, action: (name, [value = '']) => calls.add((name, value)))));
    Future<void> tap(String text) async {
      await tester.pump();
      await tester.ensureVisible(find.text(text));
      await tester.tap(find.text(text));
      await tester.pumpAndSettle();
    }

    await tester.pumpWidget(editor());
    await tap('编辑');
    await tester.enterText(find.byType(TextFormField), '1.2');
    await tap('暂存');
    expect(find.text('请输入整数'), findsOneWidget);
    await tester.enterText(find.byType(TextFormField), '8080');
    await tap('暂存');
    await tap('校验预览');
    expect(calls.last, ('preview', '{"port":"8080"}'));
    await tap('清空密钥');
    await tap('保存');
    await tap('取消');
    expect(calls.where((e) => e.$1 == 'save'), isEmpty);
    await tap('保存');
    await tap('确认');
    expect(calls.last, ('save', '{"port":"8080","api_key":null}'));
    await tester.pumpWidget(editor(failed: true));
    expect(find.text('已暂存 2 项'), findsOneWidget);
    await tester.pumpWidget(editor(revision: 2));
    expect(find.text('已暂存 2 项'), findsNothing);
    expect(tester.takeException(), isNull);
  });
}
