// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:task_detail/chat_history.dart';
import 'package:task_detail/chat_page.dart';
import 'package:task_detail/chat_snapshot.dart';

void main() {
  const rows = [
    {'key': 'a', 'id': 'a', 'role': 'user', 'body': 'one'},
    {'key': 'b', 'id': 'b', 'role': 'assistant', 'body': 'two'},
  ];
  const base = {
    'page': 'chat',
    'version': 1,
    'history': {'rows': rows},
    'thumbnails': {'img': 'old'},
  };
  const edit = {
    'page': 'chat',
    'version': 4,
    'chatBaseVersion': 1,
    'text': 'draft',
    'ack': 1
  };

  test('只允许复用同一引擎已确认的完整或重组快照', () {
    expect(expandChatSnapshot(base, null), same(base));
    expect(() => expandChatSnapshot(edit, null), throwsFormatException);
    expect(() => expandChatSnapshot(edit, {...base, 'version': 2}),
        throwsFormatException);
    expect(() => expandChatSnapshot(edit, {...base, 'page': 'sessions'}),
        throwsFormatException);
    expect(
        () => expandChatSnapshot({
              ...edit,
              'history': {
                'rows': [2]
              }
            }, base),
        throwsFormatException);
    final next = expandChatSnapshot(edit, base);
    expect(next['history'], same(base['history']));
    expect(next['thumbnails'], same(base['thumbnails']));
    expect(next.keys, isNot(contains('chatBaseVersion')));
    final last = expandChatSnapshot({
      'page': 'chat',
      'version': 7,
      'chatBaseVersion': 4,
      'history': {
        'rows': [
          0,
          {'key': 'b', 'body': 'updated'}
        ],
        'loading': true
      },
      'thumbnails': {},
    }, next);
    expect(last['history']['rows'][0], same(rows.first));
    expect(last['history']['rows'][1]['body'], 'updated');
    expect(last['history']['loading'], isTrue);
    expect(last['thumbnails'], isEmpty);
    expect(last.containsKey('text'), isFalse);
    expect(rows.last['body'], 'two');
  });

  test('重新排序只引用上次已确认的行，清空窗口及图片不留下旧数据', () {
    final next = expandChatSnapshot({
      ...edit,
      'history': {
        'rows': [1, 0]
      }
    }, base);
    expect(next['history']['rows'], [same(rows.last), same(rows.first)]);
    final clear = expandChatSnapshot({
      ...edit,
      'history': {'rows': []},
      'thumbnails': {}
    }, base);
    expect(clear['history']['rows'], isEmpty);
    expect(clear['thumbnails'], isEmpty);
  });

  testWidgets('输入回执复用列表，发送仍走最新回调，流式尾行正常刷新', (tester) async {
    final calls = <String>[];
    Widget page(Map data) => MaterialApp(
            home: Scaffold(
                body: ChatPage(
                    data: {
              'quote': '',
              'text': '',
              'ack': 0,
              'activity': '',
              'queued': 0,
              ...data,
            },
                    action: (name, [value = '']) =>
                        calls.add('${data['version']}-$name-$value'))));
    await tester.pumpWidget(page(base));
    await tester.pumpAndSettle();
    final initial = tester.widget<ChatHistory>(find.byType(ChatHistory));
    await tester.enterText(find.byType(TextField), 'draft');
    final update = expandChatSnapshot(edit, base);
    await tester.pumpWidget(page(update));
    expect(tester.widget<ChatHistory>(find.byType(ChatHistory)), same(initial));
    await tester.tap(find.byTooltip('发送'));
    await tester.pump();
    expect(calls, contains('4-send:-2\ndraft'));
    final reply = expandChatSnapshot({
      'page': 'chat',
      'version': 6,
      'chatBaseVersion': 4,
      'history': {
        'rows': [
          0,
          {...rows.last, 'body': 'updated', 'live': true}
        ]
      },
      'text': '',
      'ack': 2,
    }, update);
    await tester.pumpWidget(page(reply));
    expect(find.text('updated'), findsOneWidget);
    expect(find.text('two'), findsNothing);
    expect(find.text('one'), findsOneWidget);
  });
}
