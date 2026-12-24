// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:task_detail/chat_page.dart';

void main() {
  final calls = <(String, String)>[];
  setUp(calls.clear);

  Widget chat({
    List<Map> media = const [],
    List<Map> rows = const [],
    Map recording = const {},
  }) =>
      MaterialApp(
        home: Scaffold(
          body: ChatPage(
            data: {
              'ack': 0,
              'text': '',
              'quote': '',
              'busy': false,
              'queued': 0,
              'activity': '',
              'history': {'rows': rows},
              'media': media,
              'mediaBatch': media.isEmpty ? '' : 'one.0',
              'recording': recording,
            },
            action: (name, [value = '']) => calls.add((name, value)),
          ),
        ),
      );

  testWidgets('上传失败可重试，附件就绪后可单独发送', (tester) async {
    final pending = {
      'id': 'one',
      'name': 'report.pdf',
      'image': false,
      'ready': false,
      'error': '网络异常',
    };
    await tester.pumpWidget(chat(media: [pending]));
    await tester.tap(find.byTooltip('发送'), warnIfMissed: false);
    expect(calls, isEmpty);
    await tester.tap(find.text('report.pdf'));
    expect(calls, [('mediaRetry', 'one')]);

    await tester.pumpWidget(
      chat(media: [
        {...pending, 'ready': true, 'error': ''}
      ]),
    );
    await tester.tap(find.byTooltip('发送'));
    expect(calls.last, ('sendMedia:one.0:', '1\n'));
  });

  testWidgets('窄屏可选文件，录音操作携带当前录音标识', (tester) async {
    tester.view.physicalSize = const Size(320, 480);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(chat());
    await tester.tap(find.byTooltip('附件与语音'));
    await tester.pump();
    await tester.tap(find.text('文件'));
    expect(calls.last, ('files', ''));

    await tester.pumpWidget(
      chat(recording: {'id': '13', 'elapsed': 8, 'paused': true}),
    );
    expect(find.text('已暂停 0:08'), findsOneWidget);
    await tester.tap(find.text('继续'));
    await tester.tap(find.text('发送语音'));
    expect(calls.skip(1), [('voicePause', '13'), ('voiceSend', '13')]);
    expect(tester.takeException(), isNull);
  });

  testWidgets('消息附件打开独立预览', (tester) async {
    await tester.pumpWidget(chat(rows: [
      {
        'key': 'a',
        'id': 'a',
        'role': 'assistant',
        'body': '**附件**',
        'markdown': true,
        'media': [
          {'kind': 'audio', 'name': '片段.m4a'},
        ],
      }
    ]));
    await tester.tap(find.text('片段.m4a'));
    expect(calls.last, ('historyMedia', 'a'));
    expect(find.text('在原版查看'), findsNothing);
  });
}
