import 'dart:convert';

// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:task_detail/management_page.dart';

void main() {
  final events = <(String, String)>[];
  setUp(events.clear);
  Map row(
    String id,
    String title,
    String status,
    List<String> actions, {
    String group = '默认',
  }) =>
      {
        'id': id,
        'title': title,
        'subtitle': '说明',
        'status': status,
        'group': group,
        'details': ['工具 $id'],
        'actions': actions,
      };
  Widget page(
    String kind,
    List<Map> rows, {
    bool loading = false,
    String error = '',
    String summary = '',
    String primary = '',
    String? history,
    Map? execution,
    Map? inspection,
  }) =>
      MaterialApp(
        home: Scaffold(
          body: ManagementPage(
            data: {
              'kind': kind,
              'loading': loading,
              'error': error,
              'summary': summary,
              'rows': rows,
              'primary': primary,
              'history': history,
              'execution': execution,
              'inspection': inspection,
            },
            action: (name, [value = '']) => events.add((name, value)),
          ),
        ),
      );

  testWidgets('窄屏按分组与工具搜索，展开详情', (tester) async {
    tester.view.physicalSize = const Size(320, 640);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(
      page('Skills', [
        row('abc', '浏览器', '可用', [], group: '网页'),
        row('xyz', '文件', '可用', []),
      ]),
    );
    await tester.tap(find.text('网页').first);
    await tester.pumpAndSettle();
    expect(find.text('文件'), findsNothing);
    await tester.enterText(find.byType(TextField), 'ABC');
    await tester.pump();
    await tester.tap(find.byTooltip('展开详情'));
    await tester.pump();
    expect(find.text('工具 abc'), findsOneWidget);
    expect(events, isEmpty);
    expect(tester.takeException(), isNull);
  });

  testWidgets('执行历史无需确认，暂停仅在明确确认后提交对应任务', (tester) async {
    await tester.pumpWidget(
      page(
          'Cron',
          [
            row('a', '日报', '运行中', ['history', 'pause']),
          ],
          summary: '定时调度已开启'),
    );
    expect(find.text('定时调度已开启'), findsOneWidget);
    await tester.tap(find.text('执行历史'));
    await tester.tap(find.text('暂停'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('取消'));
    await tester.pumpAndSettle();
    expect(events, [('history', 'a')]);
    await tester.tap(find.text('暂停'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('确认暂停'));
    await tester.pumpAndSettle();
    expect(events.last, ('pause', 'a'));
  });

  testWidgets('轮询只更新展示详情时仍可确认定时任务操作', (tester) async {
    Map job() => row('a', '日报', '运行中', ['pause']);
    await tester.pumpWidget(page('Cron', [job()]));
    await tester.tap(find.text('暂停'));
    await tester.pumpAndSettle();
    await tester.pumpWidget(
      page('Cron', [
        job()..['details'] = ['最近执行成功'],
      ]),
    );
    await tester.tap(find.text('确认暂停'));
    await tester.pumpAndSettle();
    expect(events, [('pause', 'a')]);
  });

  testWidgets('展示操作错误时仍允许重试可用操作', (tester) async {
    await tester.pumpWidget(
      page(
          'Gateways',
          [
            row('g', '渠道', '已停止', ['start']),
          ],
          error: '启动失败'),
    );
    expect(find.text('启动失败'), findsOneWidget);
    await tester.tap(find.text('启动'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('确认启动'));
    await tester.pumpAndSettle();
    expect(events, [('start', 'g')]);
  });
  testWidgets('插件刷新后旧确认不能提交', (tester) async {
    await tester.pumpWidget(
      page('Plugins', [
        row('p', '笔记', '已启用', ['disable']),
      ]),
    );
    await tester.tap(find.text('停用'));
    await tester.pumpAndSettle();
    await tester.pumpWidget(
      page('Plugins', [
        row('p', '笔记', '已停用', ['enable']),
      ]),
    );
    await tester.tap(find.text('确认停用'));
    await tester.pumpAndSettle();
    expect(events, isEmpty);
    expect(find.text('列表已更新，请重新选择'), findsOneWidget);
  });

  testWidgets('渠道加载空错态', (tester) async {
    await tester.pumpWidget(page('Gateways', [], loading: true));
    expect(find.byType(LinearProgressIndicator), findsOneWidget);
    await tester.pumpWidget(page('Gateways', [], error: '读取失败'));
    expect(find.text('读取失败'), findsOneWidget);
    await tester.pumpWidget(page('Gateways', []));
    expect(find.text('还没有渠道'), findsOneWidget);
  });

  testWidgets('定时创建要求内容，历史支持查看结果和关闭', (tester) async {
    await tester.pumpWidget(page('Cron', [], primary: 'create'));
    await tester.tap(find.text('新建定时'));
    await tester.pumpAndSettle();
    expect(
      tester
          .widget<FilledButton>(find.widgetWithText(FilledButton, '确认新建定时'))
          .onPressed,
      isNull,
    );
    await tester.enterText(find.byKey(const ValueKey('command')), '日报');
    await tester.pumpAndSettle();
    await tester.tap(find.text('确认新建定时'));
    await tester.pumpAndSettle();
    expect(jsonDecode(events.single.$2), {
      'name': '',
      'schedule': '每天 09:00',
      'command': '日报',
      'description': '',
    });
    await tester.pumpWidget(
      page(
          'Cron',
          [
            row('run', '今天', '成功', ['result']),
          ],
          history: 'a'),
    );
    await tester.tap(find.text('查看结果'));
    await tester.tap(find.text('关闭执行历史'));
    expect(events.skip(1), [('result', 'run'), ('closeHistory', 'a')]);
  });

  testWidgets('Telegram 令牌遮挡且仅确认后发送', (tester) async {
    await tester.pumpWidget(
      page('Gateways', [
        row('telegram', 'Telegram', '已停止', ['telegram']),
      ]),
    );
    await tester.tap(find.text('启动'));
    await tester.pumpAndSettle();
    final token = find.byKey(const ValueKey('token'));
    expect(
      tester
          .widget<TextField>(
            find.descendant(of: token, matching: find.byType(TextField)),
          )
          .obscureText,
      isTrue,
    );
    await tester.enterText(token, 'private');
    expect(events, isEmpty);
    await tester.tap(find.text('确认启动'));
    await tester.pumpAndSettle();
    expect(jsonDecode(events.single.$2), {
      'id': 'telegram',
      'token': 'private',
    });
  });

  testWidgets('通知选中的执行显示完整字段并能返回执行历史', (tester) async {
    await tester.pumpWidget(
      page('Cron', [],
          history: 'daily',
          execution: {
            'title': '定时执行',
            'fields': [
              {'label': '结果', 'value': '执行完成\n已保存日报'},
              {'label': '执行错误', 'value': '部分数据需复查'},
            ],
            'protected': true,
          }),
    );
    expect(find.text('执行完成\n已保存日报'), findsOneWidget);
    expect(find.text('部分数据需复查'), findsOneWidget);
    await tester.tap(find.text('在安全窗口查看原文'));
    await tester.tap(find.text('返回'));
    expect(events, [('originalDetail', ''), ('closeExecution', '')]);
  });

  testWidgets('渠道错误可进入 Flutter 详情', (tester) async {
    await tester.pumpWidget(page('Gateways', [], error: '启动失败'));
    await tester.tap(find.text('查看错误详情'));
    expect(events, [('pageDiagnostic', '')]);
    await tester.pumpWidget(
      page('Gateways', [], inspection: {
        'title': '错误详情',
        'fields': [
          {'label': '操作', 'value': '无法连接'},
        ],
      }),
    );
    expect(find.text('无法连接'), findsOneWidget);
    await tester.tap(find.text('返回'));
    expect(events.last, ('closeInspection', ''));
  });

  testWidgets('更新默认不信任，替换同名插件使旧授权失效', (tester) async {
    Map plugin(String target) =>
        row('abc', 'abc', '已停用', ['update'])..['target'] = target;
    await tester.pumpWidget(page('Plugins', [plugin('v1')]));
    await tester.tap(find.text('更新'));
    await tester.pumpAndSettle();
    expect(tester.widget<Checkbox>(find.byType(Checkbox)).value, isFalse);
    await tester.tap(find.byType(Checkbox));
    await tester.pumpWidget(page('Plugins', [plugin('v2')]));
    await tester.tap(find.text('确认更新'));
    await tester.pumpAndSettle();
    expect(events, isEmpty);
  });
}
