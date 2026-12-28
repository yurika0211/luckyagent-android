// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:luckyagent_standalone/src/conversation.dart';
import 'package:luckyagent_standalone/src/gateway.dart';
import 'package:luckyagent_standalone/src/models.dart';
import 'package:luckyagent_standalone/src/open_ui.dart';
import 'package:luckyagent_standalone/src/screens.dart';

import 'support/isolated_service.dart';

Gateway fixtureGateway() => Gateway(Computer(
    id: 'openui-fixture',
    address: Uri.parse('http://127.0.0.1:1'),
    key: 'fixture-key',
    bearer: false));

List<Message> transcript(Json tree, {Json? attachment}) => [
      Message.fromJson({'role': 'user', 'id': 'user', 'content': '显示结果'}, 0),
      Message.fromJson({
        'role': 'assistant',
        'id': 'call',
        'tool_calls': [
          {
            'function': {
              'name': 'present_ui',
              'arguments': {'tree': tree}
            }
          },
        ],
      }, 1),
      if (attachment != null)
        Message.fromJson({
          'role': 'tool',
          'id': 'tool',
          'name': 'file_send',
          'attachments': [attachment],
        }, 2),
      Message.fromJson(
          {'role': 'assistant', 'id': 'answer', 'content': '处理完成'}, 3),
    ];

void main() {
  test(
      'file delivery binds to its matching attachment on the captured computer',
      () {
    final gateway = fixtureGateway();
    addTearDown(gateway.close);
    const id = 'bcab48198129a170';
    const artifact =
        '/api/v1/artifacts?path=workspace%2Fdeliverables%2F$id.txt';
    final tree = <String, Object?>{
      'tree_id': 'file-send-$id',
      'state': 'complete',
      'nodes': [
        {
          'id': 'file-send-card',
          'type': 'WebWidget',
          'props': {
            'html': '<section>fixture markup</section>',
            'initialState': {'deliverable_id': id},
          },
        }
      ],
    };
    final file = <String, Object?>{
      'file_name': 'sample-report.txt',
      'file_path': 'workspace/deliverables/$id.txt',
      'file_url': artifact,
      'file_id': id,
    };
    var rows = transcript(tree, attachment: file);
    var preview = projectOpenUi(rows, gateway)[rows.last]!;
    expect(preview.label, '文件交付');
    expect(preview.attachments.single.name, 'sample-report.txt');
    expect(preview.nodes, isEmpty);

    rows = transcript(tree,
        attachment: {...file, 'file_url': 'http://127.0.0.1:2$artifact'});
    preview = projectOpenUi(rows, gateway)[rows.last]!;
    expect(preview.label, isNull);
    rows = transcript({...tree, 'state': 'streaming'}, attachment: file);
    expect(projectOpenUi(rows, gateway)[rows.last]!.label, isNull);
  });

  testWidgets('a restored OpenUI table opens from the independent chat history',
      (tester) async {
    final gateway = fixtureGateway();
    final conversation = Conversation(gateway, MemoryConversations(), 'openui');
    addTearDown(() {
      conversation.dispose();
      gateway.close();
    });
    conversation.history = transcript({
      'tree_id': 'sample-table',
      'state': 'complete',
      'nodes': [
        {
          'id': 'totals',
          'type': 'Table',
          'props': {
            'title': '汇总结果',
            'columns': ['名称', '数量'],
            'rows': [
              ['独立测试', 23]
            ],
          },
        }
      ],
    });
    await tester.pumpWidget(
      MaterialApp(
          home: ConversationScreen(
              title: 'OpenUI 会话', conversation: conversation)),
    );
    await tester.pumpAndSettle();
    await tester.tap(find.text('查看卡片'));
    await tester.pumpAndSettle();
    expect(find.text('汇总结果'), findsOneWidget);
    expect(find.text('数量'), findsOneWidget);
    expect(find.text('23'), findsOneWidget);
    expect(tester.takeException(), isNull);
    await tester.pumpWidget(const SizedBox.shrink());
  });
}
