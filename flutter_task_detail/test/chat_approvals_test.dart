// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:task_detail/chat_approvals.dart';

void main() {
  Map<String, Object> request(String token,
          {bool input = false, bool secure = false}) =>
      {
        'token': token,
        'title': secure ? '填写凭据' : '需要审批',
        'summary': '读取测试报告',
        'session': 'demo',
        'details': !secure,
        'secure': secure,
        'input': input,
        'options': secure
            ? []
            : [
                {
                  'id': 'allow',
                  'label': '允许',
                  'requiresInput': input,
                  'declines': false
                },
                {
                  'id': 'deny',
                  'label': '拒绝',
                  'requiresInput': false,
                  'declines': true
                },
              ],
      };

  Widget page(List rows, List<(String, String)> events, {bool error = false}) =>
      MaterialApp(
          home: Scaffold(
              body: ChatApprovals(
        rows: rows,
        hasError: error,
        action: (name, [value = '']) => events.add((name, value)),
      )));

  testWidgets('确认后发送明确的拒绝，已失效的确认不能提交', (tester) async {
    final events = <(String, String)>[];
    await tester.pumpWidget(page([request('first')], events));
    await tester.tap(find.text('允许'));
    await tester.pumpAndSettle();
    expect(events, isEmpty);
    await tester.pumpWidget(page([request('current')], events));
    await tester.tap(find.text('确认'));
    await tester.pumpAndSettle();
    expect(events, isEmpty);
    await tester.tap(find.text('拒绝'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('确认'));
    await tester.pumpAndSettle();
    expect(events, [('approval:current', '{"option":"deny","input":""}')]);
  });

  testWidgets('补充信息必填，凭据打开安全窗口，失败可刷新', (tester) async {
    final events = <(String, String)>[];
    await tester.pumpWidget(page([request('input', input: true)], events));
    await tester.tap(find.text('允许'));
    await tester.pumpAndSettle();
    expect(
        tester
            .widget<FilledButton>(find.widgetWithText(FilledButton, '确认'))
            .onPressed,
        isNull);
    await tester.enterText(find.byType(TextField), '测试内容');
    await tester.pump();
    await tester.tap(find.text('确认'));
    await tester.pumpAndSettle();
    expect(
        events.single, ('approval:input', '{"option":"allow","input":"测试内容"}'));
    await tester.pumpWidget(page([request('secure', secure: true)], events));
    await tester.tap(find.text('打开安全窗口'));
    expect(events.last, ('approvalSecure', 'secure'));
    expect(find.byType(TextField), findsNothing);
    await tester.pumpWidget(page([], events, error: true));
    await tester.tap(find.text('重试'));
    expect(events.last, ('approvalRetry', ''));
  });
}
