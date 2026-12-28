// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:luckyagent_standalone/src/conversation.dart';
import 'package:luckyagent_standalone/src/gateway.dart';
import 'package:luckyagent_standalone/src/models.dart';
import 'package:luckyagent_standalone/src/open_ui.dart';
import 'package:luckyagent_standalone/src/screens.dart';

import 'support/delivery_fixture.dart';
import 'support/isolated_service.dart';

Gateway _gateway() {
  final gateway = Gateway(Computer(
    id: 'test',
    address: Uri.parse('http://127.0.0.1:1'),
    key: 'fixture',
    bearer: false,
  ));
  addTearDown(gateway.close);
  return gateway;
}

Message _tool({List<Json> files = const [videoFile], Json fields = const {}}) =>
    Message.fromJson({
      'role': 'tool',
      'name': 'file_send',
      'status': 'ok',
      'content': '附件说明仍需保留',
      'attachments': files,
      ...fields,
    }, 2);

Message _answer({List<Json> files = const [], Json fields = const {}}) =>
    Message.fromJson({
      'role': 'assistant',
      'content': '已完成',
      'attachments': files,
      ...fields,
    }, 4);

final _call = Message.fromJson({
  'role': 'assistant',
  'tool_calls': [
    {'id': 'c', 'name': 'file_send', 'arguments': '{}'}
  ],
}, 1);

class _History extends Conversation {
  _History(Gateway gateway) : super(gateway, MemoryConversations(), 'fixture');

  @override
  Future<Message> readFullMessage(Message target) async => target;

  void refreshRows(List<Message> rows) {
    history = rows;
    notifyListeners();
  }
}

void main() {
  test('promoted and legacy deliveries keep one answer file across page joins',
      () {
    final gateway = _gateway();
    for (final promoted in [true, false]) {
      final tool = _tool(fields: {'tool_call_id': 'c'});
      final answer = _answer(files: promoted ? [videoFile] : []);
      for (final page in [
        [tool, answer],
        [_call, tool, answer],
        [
          _call,
          tool,
          Message.fromJson(
              {'role': 'tool', 'name': 'other', 'content': 'notes'}, 3),
          answer
        ],
      ]) {
        final views = projectOpenUi(page, gateway);
        expect(views[tool]!.attachments, isEmpty);
        expect(views[answer]!.attachments.single.url, artifact);
        expect(tool.attachments.single.name, 'fixture.mp4');
        expect(tool.body, '附件说明仍需保留');
        expect(answer.attachments.length, promoted ? 1 : 0);
      }
    }
  });

  test(
      'only exact URLs or validated complete local names fold, never display names or stems',
      () {
    final gateway = _gateway();
    final pdf = {...videoFile, 'file_url': artifact.replaceAll('.mp4', '.pdf')};
    final remote = {
      ...videoFile,
      'file_url': 'https://example.invalid/a/fixture.mp4'
    };
    final other = {
      ...videoFile,
      'file_url': 'https://example.invalid/b/fixture.mp4'
    };
    const named = {'file_name': 'fixture.mp4'};
    final tool = _tool(files: [videoFile, pdf, remote, other, named]);
    final answer = _answer(files: [
      {...videoFile, 'file_url': 'http://127.0.0.1:1$artifact'},
      remote,
      named,
    ]);
    final views = projectOpenUi([tool, answer], gateway);
    expect(views[tool]!.attachments,
        [tool.attachments[1], tool.attachments[3], tool.attachments[4]]);
    expect(views[answer]!.attachments, answer.attachments);
    expect(tool.attachments, hasLength(5));
    final pathOnly = _tool(files: [
      {'file_path': 'workspace/deliverables/$deliveryId.mp4'},
      {'file_path': '../workspace/deliverables/$deliveryId.mp4'},
    ]);
    expect(projectOpenUi([pathOnly, answer], gateway)[pathOnly]!.attachments,
        [pathOnly.attachments.last]);
  });

  test(
      'failed, unrelated, unfinished and nonadjacent results retain their attachments',
      () {
    final gateway = _gateway();
    final answer = _answer(files: [videoFile]);
    for (final fields in <Json>[
      {'success': false},
      {'tool_success': false},
      {'status': 'error'},
      {'content': 'Error: failed'},
      {'name': 'another_tool'},
      {'tool_call_id': 'different'},
    ]) {
      final tool = _tool(fields: fields);
      expect(projectOpenUi([_call, tool, answer], gateway)[tool], isNull);
    }
    final tool = _tool(fields: {'run_id': 'one'});
    for (final tail in <List<Message>>[
      [],
      [_call],
      [
        Message.fromJson({'role': 'user'}, 3),
        answer
      ],
      [
        Message.fromJson({'role': 'system'}, 3),
        answer
      ],
      for (final fields in <Json>[
        {'streaming': true},
        {'interrupted': true},
        {'status': 'error'},
        {'run_id': 'two'},
      ])
        [
          _answer(files: [videoFile], fields: fields)
        ],
    ]) {
      expect(projectOpenUi([tool, ...tail], gateway)[tool], isNull);
    }
  });

  test('file folding and final text agree on completed history states', () {
    final gateway = _gateway();
    final tool = _tool();
    for (final status in [
      'COMPLETED',
      'ok',
      'pending',
      'unknown',
      'cancelled'
    ]) {
      final answer = _answer(files: [videoFile], fields: {'status': status});
      final views = projectOpenUi([tool, answer], gateway);
      expect(views[tool]?.attachments.isEmpty ?? false,
          status == 'COMPLETED' || status == 'ok');
    }
  });

  test('a named orphan result can fold without authorizing playback', () {
    final gateway = _gateway();
    final rows = deliveryTranscript();
    final orphan = _tool(fields: {'tool_call_id': 'c'});
    final restored = projectOpenUi([orphan, rows[1], rows.last], gateway);
    expect(restored[orphan]!.attachments, isEmpty);
    expect(restored[rows.last]!.media, isNull);
    final joined = projectOpenUi([_call, orphan, rows[1], rows.last], gateway);
    expect(joined[orphan]!.attachments, isEmpty);
    expect(joined[rows.last]!.media, isNotNull);
  });

  testWidgets(
      'chat refresh and reopen preserve tool text and route only remaining files',
      (tester) async {
    tester.view.devicePixelRatio = 1;
    tester.view.physicalSize = const Size(500, 1200);
    addTearDown(tester.view.resetDevicePixelRatio);
    addTearDown(tester.view.resetPhysicalSize);
    final owner = _History(_gateway());
    addTearDown(owner.dispose);
    final first = _tool(fields: {'tool_call_id': 'c'});
    owner.history = [first, _answer()];
    Widget chat() => MaterialApp(
        home: ConversationScreen(title: '隔离会话', conversation: owner));
    await tester.pumpWidget(chat());
    await tester.pumpAndSettle();
    expect(find.text('fixture.mp4'), findsOneWidget);
    await tester.tap(find.text('查看全文'));
    await tester.pumpAndSettle();
    expect(find.text('工具原文'), findsOneWidget);
    expect(find.text('附件说明仍需保留'), findsOneWidget);
    owner.refreshRows([
      _call,
      _tool(fields: {
        'tool_call_id': 'c'
      }, files: [
        videoFile,
        {'file_name': '附件甲', 'file_url': '/a'},
        {'file_name': '附件乙', 'file_url': '/b'},
      ]),
      _answer(files: [videoFile]),
    ]);
    await tester.pageBack();
    await tester.pumpAndSettle();
    for (final reopen in [false, true]) {
      if (reopen) {
        await tester.pumpWidget(const SizedBox.shrink());
        await tester.pumpWidget(chat());
        await tester.pumpAndSettle();
      }
      expect(find.text('fixture.mp4'), findsOneWidget);
      await tester.tap(find.widgetWithText(ActionChip, '附件甲'));
      await tester.pumpAndSettle();
      expect(find.widgetWithText(ListTile, '附件甲'), findsOneWidget);
      expect(find.widgetWithText(ListTile, '附件乙'), findsOneWidget);
      expect(find.widgetWithText(ListTile, 'fixture.mp4'), findsNothing);
      Navigator.of(tester.element(find.widgetWithText(ListTile, '附件甲'))).pop();
      await tester.pumpAndSettle();
    }
    await tester.pumpWidget(const SizedBox.shrink());
  });
}
