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
      await tap(tester, '扫码');
      await tap(tester, '复制');
      await tap(tester, '外观');
      await tap(tester, '通知');
      expect(events, [
        'edit/one',
        'scan/',
        'copySession/',
        'appearance/',
        'notifications/',
      ]);
    },
  );

  testWidgets('secondary endpoint uses stable id even with duplicate names', (
    tester,
  ) async {
    final events = <String>[];
    await render(tester, {
      ...data,
      'endpoints': [
        endpoint,
        {...endpoint, 'id': 'two', 'active': false},
      ],
    }, events);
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
    expect(find.text('0.1 · 下载中 42%'), findsOneWidget);
    expect(events, [
      'diagnostics/true',
      'wifiOnly/false',
      'collecting/true',
      'update/',
    ]);
  });
}
