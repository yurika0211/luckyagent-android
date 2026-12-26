// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:integration_test/integration_test.dart';
import 'package:luckyagent_standalone/main.dart';
import 'package:luckyagent_standalone/src/client.dart';
import 'package:luckyagent_standalone/src/storage.dart';
import 'package:uuid/uuid.dart';

import '../test/support/isolated_service.dart';

Future<void> _waitFor(WidgetTester tester, Finder finder) async {
  final deadline = DateTime.now().add(const Duration(seconds: 15));
  while (finder.evaluate().isEmpty) {
    if (DateTime.now().isAfter(deadline)) fail('Timed out waiting for $finder');
    await tester.pump(const Duration(milliseconds: 50));
  }
}

Future<void> _tap(WidgetTester tester, Finder finder) async {
  await _waitFor(tester, finder);
  await tester.ensureVisible(finder.first);
  await tester.tap(finder.first);
  await tester.pump(const Duration(milliseconds: 350));
}

void main() {
  IntegrationTestWidgetsFlutterBinding.ensureInitialized();

  testWidgets(
      'isolated Android entry pairs, chats, opens run details and approves',
      (tester) async {
    final service = await IsolatedService.open();
    final credentials = SecureComputerStore(
      storageKey: 'luckyagent.test.${const Uuid().v4()}',
    );
    addTearDown(() async {
      await credentials.write([], null);
      await service.close();
    });

    Client newClient() => Client(credentials, const FileConversationStore());
    await tester.pumpWidget(StandaloneApp(client: newClient()));
    await _waitFor(tester, find.text('连接电脑'));
    await tester.enterText(
        find.byType(TextField).at(0), service.address.toString());
    await tester.enterText(find.byType(TextField).at(1), service.key);
    FocusManager.instance.primaryFocus?.unfocus();
    await _tap(tester, find.text('连接'));
    await _waitFor(tester, find.text('暂无会话'));
    expect(
        (await credentials.read()).computers.single.address, service.address);

    await _tap(tester, find.byTooltip('新建会话'));
    await tester.enterText(find.byType(TextFormField), '独立试用回归');
    await _tap(tester, find.text('保存'));
    await _waitFor(tester, find.text('消息'));

    service.requireApproval = true;
    await tester.enterText(find.byType(TextField), '进入审批');
    FocusManager.instance.primaryFocus?.unfocus();
    await _tap(tester, find.byTooltip('发送'));
    await _waitFor(tester, find.text('隔离测试审批'));
    await _tap(tester, find.text('运行中'));
    await _waitFor(tester, find.text('运行详情'));
    await tester.pageBack();
    await tester.pump(const Duration(milliseconds: 350));

    await _tap(tester, find.text('同意'));
    await _tap(tester, find.text('返回'));
    expect(service.decisions, isEmpty);
    await _tap(tester, find.text('同意'));
    await _tap(tester, find.text('确认'));
    await _waitFor(tester, find.textContaining('审批已通过', findRichText: true));
    expect(service.decisions, ['allow']);

    await tester.pumpWidget(const SizedBox.shrink());
    await tester.pumpWidget(StandaloneApp(client: newClient()));
    await _waitFor(tester, find.text('独立试用回归'));
    await _tap(tester, find.text('独立试用回归'));
    await _waitFor(tester, find.textContaining('审批已通过', findRichText: true));
  });
}
