// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:task_detail/preferences_page.dart';

void main() {
  final endpoint = {
    'id': 'one',
    'name': '电脑 A',
    'host': 'localhost:9090',
    'active': true,
  };
  final data = {
    'connection': '已连接',
    'auth': 'Bearer',
    'warning': '',
    'session': 'android-main',
    'endpoints': [endpoint],
    'font': '典雅衬线',
    'fontPercent': 100,
    'notifications': 1,
    'currentVersion': '0.1',
    'updatePhase': 'Downloading',
    'progress': 42,
    'diagnostics': false,
    'wifiOnly': true,
    'collecting': false,
  };

  Future<void> render(
    WidgetTester tester,
    Map snapshot,
    List<String> events,
  ) async {
    tester.view.devicePixelRatio = 1;
    tester.view.physicalSize = const Size(320, 600);
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);
    await tester.pumpWidget(
      MaterialApp(
        home: Scaffold(
          body: PreferencesPage(
            data: snapshot,
            action: (name, [value = '']) => events.add('$name/$value'),
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();
  }

  Future<void> tap(WidgetTester tester, String label) async {
    final target = find.text(label);
    await tester.scrollUntilVisible(
      target,
      150,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.pumpAndSettle();
    await tester.tap(target);
    await tester.pumpAndSettle();
  }

  testWidgets(
    'only linked machines can be switched and the last one cannot be removed',
    (tester) async {
      final events = <String>[];
      await render(tester, data, events);
      expect(find.text('删除'), findsNothing);
      expect(find.text('切换'), findsNothing);
      await tap(tester, '编辑');
      await tester.enterText(find.byType(TextFormField), '新电脑');
      await tester.tap(find.text('保存'));
      await tester.pumpAndSettle();
      await tap(tester, '扫码');
      await tap(tester, '复制');
      await tap(tester, '外观');
      await tester.tap(find.text('选择头像'));
      await tester.tap(find.text('完成'));
      await tester.pumpAndSettle();
      await tap(tester, '通知');
      await tester.tap(find.text('对话完成'));
      await tester.pumpAndSettle();
      expect(events, [
        'saveEndpoint/{"id":"one","name":"新电脑","bearer":true}',
        'scan/',
        'copySession/',
        'pickAvatar/',
        'notifyChat/true',
      ]);
    },
  );

  testWidgets('secondary endpoint uses stable id even with duplicate names', (
    tester,
  ) async {
    final events = <String>[];
    await render(
        tester,
        {
          ...data,
          'endpoints': [
            endpoint,
            {...endpoint, 'id': 'two', 'active': false},
          ],
        },
        events);
    await tap(tester, '切换');
    expect(events, ['switch/two']);
  });

  testWidgets('diagnostics require separate consent and start actions', (
    tester,
  ) async {
    final events = <String>[];
    await render(tester, data, events);
    await tap(tester, '允许性能诊断上传');
    expect(find.text('开始诊断采集'), findsNothing);
    await render(tester, {...data, 'diagnostics': true}, events);
    await tap(tester, '仅 Wi-Fi');
    await tap(tester, '开始诊断采集');
    await tap(tester, '应用更新');
    expect(find.text('下载中 42%'), findsOneWidget);
    await tester.tap(find.text('取消下载'));
    await tester.pumpAndSettle();
    expect(events, [
      'diagnostics/true',
      'wifiOnly/false',
      'collecting/true',
      'cancelDownload/',
    ]);
  });
  testWidgets('cancel and save session in Flutter', (tester) async {
    final events = <String>[];
    await render(tester, data, events);
    await tap(tester, '会话 ID');
    await tester.enterText(find.byType(TextFormField), 'ignored');
    await tester.tap(find.text('取消'));
    await tester.pumpAndSettle();
    expect(events, isEmpty);
    await tap(tester, '会话 ID');
    await tester.enterText(find.byType(TextFormField), '  trial-2 ');
    await tester.tap(find.text('保存'));
    await tester.pumpAndSettle();
    expect(events, ['session/trial-2']);
  });

  testWidgets('stale delete confirmation cannot remove another connection', (
    tester,
  ) async {
    final events = <String>[];
    await render(
        tester,
        {
          ...data,
          'endpoints': [
            endpoint,
            {...endpoint, 'id': 'two'},
          ],
        },
        events);
    await tester.tap(find.text('删除').first);
    await tester.pumpAndSettle();
    await render(tester, data, events);
    expect(find.text('连接已变化，请重新打开。'), findsOneWidget);
    expect(
      find.widgetWithText(FilledButton, '删除'),
      findsNothing,
    );
    expect(events, isEmpty);
  });

  testWidgets('standalone model delegates only private fields to host', (
    tester,
  ) async {
    final events = <String>[];
    await render(tester, data, events);
    await tap(tester, '独立聊天');
    await tester.enterText(find.byType(TextFormField), 'example-model');
    await tester.tap(find.text('编辑模型地址与密钥'));
    await tester.pumpAndSettle();
    expect(events, ['modelCredentials/example-model']);
  });
  testWidgets('standalone mode hides computer probes', (tester) async {
    await render(tester, {...data, 'standalone': true}, []);
    expect(find.text('独立聊天模式'), findsOneWidget);
    expect(find.text('检查服务'), findsNothing);
    expect(find.text('重新连接'), findsNothing);
    expect(find.text('服务响应'), findsNothing);
  });

  testWidgets('raw response is only requested through a host action', (
    tester,
  ) async {
    final events = <String>[];
    await render(tester, {...data, 'hasResponse': true}, events);
    await tap(tester, '服务响应');
    await tester.tap(find.text('在本机查看原文'));
    await tester.pumpAndSettle();
    expect(events, ['response/']);
  });
}
