import 'dart:async';

// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:luckyagent_standalone/src/client.dart';
import 'package:luckyagent_standalone/src/gateway.dart';
import 'package:luckyagent_standalone/src/memory.dart';
import 'package:luckyagent_standalone/src/models.dart';
import 'package:luckyagent_standalone/src/screens.dart';
import 'package:task_detail/appearance.dart';

import 'support/isolated_service.dart';

class _MemoryGateway extends Gateway {
  _MemoryGateway()
      : super(Computer(
          id: 'fixture',
          name: '隔离电脑',
          address: Uri.parse('http://127.0.0.1:1'),
          key: 'synthetic',
          bearer: false,
        ));

  final requests = <String>[];
  final totals = <Completer<int?>>[];
  final results = <Completer<List<MemoryEntry>>>[];

  @override
  Future<List<Session>> sessions() async => const [];

  @override
  Future<int?> memoryTotal({ManagementCall? call}) {
    totals.add(Completer<int?>());
    return totals.last.future;
  }

  @override
  Future<List<MemoryEntry>> recallMemory(String query, {ManagementCall? call}) {
    requests.add(query);
    results.add(Completer<List<MemoryEntry>>());
    return results.last.future;
  }
}

Future<Workspace> _open(WidgetTester tester, _MemoryGateway api) async {
  tester.view.devicePixelRatio = 1;
  tester.view.physicalSize = const Size(320, 640);
  addTearDown(tester.view.resetDevicePixelRatio);
  addTearDown(tester.view.resetPhysicalSize);
  final workspace = Workspace(api, MemoryConversations())..activate();
  addTearDown(workspace.dispose);
  await tester.pumpWidget(MaterialApp(
    theme: cloverTheme(const {}),
    home: SessionsScreen(workspace: workspace, onComputers: () {}),
  ));
  await tester.pumpAndSettle();
  await tester.tap(find.byTooltip('管理电脑'));
  await tester.pumpAndSettle();
  await tester.tap(find.text('记忆'));
  await tester.pumpAndSettle();
  expect(find.text('隔离电脑'), findsOneWidget);
  expect(api.requests, isEmpty);
  expect(api.totals, isEmpty);
  return workspace;
}

void main() {
  testWidgets(
      'menu entry, explicit recall, blank fallback, partial failure, retry and back',
      (tester) async {
    final api = _MemoryGateway();
    await _open(tester, api);
    await tester.tap(find.byTooltip('清空'));
    await tester.tap(find.byTooltip('召回'));
    await tester.pump();
    expect(api.requests, ['project']);
    expect(find.byType(LinearProgressIndicator), findsOneWidget);
    api.totals.last.complete(73);
    api.results.last.complete([]);
    await tester.pumpAndSettle();
    expect(find.text('记忆总量 73'), findsOneWidget);
    expect(find.textContaining('没有匹配的记忆'), findsOneWidget);

    await tester.enterText(find.byType(TextField), '  隔离查询  ');
    await tester.testTextInput.receiveAction(TextInputAction.search);
    expect(api.requests, ['project', '隔离查询']);
    api.results.last.completeError(const GatewayException('召回暂不可用'));
    api.totals.last.complete(74);
    await tester.pumpAndSettle();
    expect(find.text('召回暂不可用'), findsOneWidget);
    expect(find.textContaining('没有匹配的记忆'), findsNothing);
    await tester.tap(find.text('重试'));
    api.totals.last.completeError(const GatewayException('统计失败'));
    api.results.last.complete([
      MemoryEntry.fromJson({
        'id': 'sample',
        'content': '合成条目',
        'category': '开发',
        'importance': 0.75,
        'tier': 'long',
        'tags': ['标签'],
        'state_key': 'phase',
        'state_value': 'test',
      }),
    ]);
    await tester.pumpAndSettle();
    expect(api.requests.last, '隔离查询');
    for (final value in [
      '记忆统计不可用 · 统计失败',
      '共 1 条',
      '合成条目',
      '开发',
      '重要度 0.8',
      'long',
      '标签',
      'phase=test'
    ]) {
      expect(find.text(value), findsOneWidget);
    }
    await tester.pageBack();
    await tester.pumpAndSettle();
    expect(find.text('合成条目'), findsNothing);
    expect(find.byTooltip('管理电脑'), findsOneWidget);
    expect(tester.takeException(), isNull);
  });

  testWidgets(
      'newer search wins and switching away then back discards the old route',
      (tester) async {
    final api = _MemoryGateway();
    final workspace = await _open(tester, api);
    await tester.tap(find.byTooltip('召回'));
    await tester.enterText(find.byType(TextField), '新检索');
    await tester.tap(find.byTooltip('召回'));
    expect(api.requests, ['project', '新检索']);
    api.results.last.complete([
      MemoryEntry.fromJson({'content': '当前结果'})
    ]);
    await tester.pumpAndSettle();
    expect(find.text('当前结果'), findsOneWidget);
    api.totals.last.complete(30);
    api.results.first.complete([
      MemoryEntry.fromJson({'content': '过期结果'})
    ]);
    api.totals.first.complete(10);
    await tester.pumpAndSettle();
    expect(find.text('当前结果'), findsOneWidget);
    expect(find.text('过期结果'), findsNothing);
    expect(find.text('记忆总量 30'), findsOneWidget);

    await tester.tap(find.byTooltip('刷新'));
    workspace.deactivate();
    workspace.activate();
    api.totals.last.complete(100);
    api.results.last.complete([
      MemoryEntry.fromJson({'content': '旧电脑迟到结果'})
    ]);
    await tester.pumpAndSettle();
    expect(find.text('电脑已切换，请返回会话列表'), findsOneWidget);
    expect(find.text('旧电脑迟到结果'), findsNothing);
    expect(find.text('记忆总量 100'), findsNothing);
    expect(find.text('新检索'), findsNothing);
    expect(find.byType(TextField), findsNothing);
    expect(tester.takeException(), isNull);
  });

  testWidgets('leaving during a request discards its late error and data',
      (tester) async {
    final api = _MemoryGateway();
    await _open(tester, api);
    await tester.tap(find.byTooltip('召回'));
    await tester.pump();
    await tester.pageBack();
    await tester.pumpAndSettle();
    api.totals.last.complete(1);
    api.results.last.completeError(const GatewayException('迟到错误'));
    await tester.pumpAndSettle();
    expect(tester.takeException(), isNull);
    expect(find.text('迟到错误'), findsNothing);
  });
}
