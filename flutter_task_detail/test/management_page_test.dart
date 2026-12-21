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
  }) => {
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
  }) => MaterialApp(
    home: Scaffold(
      body: ManagementPage(
        data: {
          'kind': kind,
          'loading': loading,
          'error': error,
          'summary': summary,
          'rows': rows,
        },
        action: (name, [value = '']) => events.add((name, value)),
      ),
    ),
  );

  testWidgets('窄屏按分组与工具搜索，展开详情并回到原版', (tester) async {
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
    await tester.tap(find.text('在原版查看技能'));
    expect(events, [('native', '')]);
    expect(tester.takeException(), isNull);
  });

  testWidgets('执行历史无需确认，暂停仅在明确确认后提交对应任务', (tester) async {
    await tester.pumpWidget(
      page('Cron', [
        row('a', '日报', '运行中', ['history', 'pause']),
      ], summary: '定时调度已开启'),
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
      page('Gateways', [
        row('g', '渠道', '已停止', ['start']),
      ], error: '启动失败'),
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

  testWidgets('渠道加载空错态及配置管理入口', (tester) async {
    await tester.pumpWidget(page('Gateways', [], loading: true));
    expect(find.byType(LinearProgressIndicator), findsOneWidget);
    await tester.pumpWidget(page('Gateways', [], error: '读取失败'));
    expect(find.text('读取失败'), findsOneWidget);
    await tester.pumpWidget(page('Gateways', []));
    expect(find.text('还没有渠道'), findsOneWidget);
    await tester.pumpWidget(
      page('RuntimeConfig', [
        row('model', '模型', '已配置', ['manage']),
      ]),
    );
    await tester.tap(find.text('在原版管理'));
    expect(events, [('manage', 'model')]);
  });
}
