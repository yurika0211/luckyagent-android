// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:task_detail/chat_advanced.dart';

Widget host(Widget content) => MaterialApp(home: Scaffold(body: content));

void main() {
  testWidgets('conversation search sends category and next/previous actions',
      (tester) async {
    final actions = <(String, String)>[];
    await tester.pumpWidget(host(FlutterChatChrome(
      data: const {
        'search': {
          'query': '发布',
          'tab': 'Messages',
          'label': '发布说明',
          'count': 2,
          'position': 1,
          'status': '2 条（已搜完）',
        }
      },
      action: (name, [value = '']) => actions.add((name, value)),
      openModels: () {},
    )));
    await tester.tap(find.byTooltip('下一条'));
    await tester.tap(find.text('图片和文件'));
    await tester.tap(find.byTooltip('关闭搜索'));
    expect(actions, [
      ('searchStep', '1'),
      ('searchTab', 'Media'),
      ('searchClose', ''),
    ]);
  });

  testWidgets('model sheet selects the advertised model and effort',
      (tester) async {
    final actions = <(String, String)>[];
    await tester.pumpWidget(host(ChatModelSheet(
      data: const {
        'sections': [
          {
            'label': '会话',
            'chat': true,
            'models': [
              {'key': 'provider/model', 'label': '模型一'},
            ],
          }
        ],
        'effortSupported': true,
        'effort': 'auto',
        'effortOptions': ['auto', 'high'],
      },
      action: (name, [value = '']) => actions.add((name, value)),
    )));
    await tester.tap(find.text('模型一'));
    await tester.tap(find.text('推理强度'));
    await tester.pump();
    await tester.tap(find.text('high'));
    expect(actions, [
      ('modelSelect', 'provider/model'),
      ('effortSelect', 'high'),
    ]);
  });

  testWidgets('press, hold and slide send coordinates to the recorder',
      (tester) async {
    final actions = <(String, String)>[];
    await tester.pumpWidget(host(Center(
      child: ChatHoldMic(
        active: false,
        action: (name, [value = '']) => actions.add((name, value)),
      ),
    )));
    final mic = find.byTooltip('录音');
    final first = await tester.startGesture(tester.getCenter(mic));
    await tester.pump(const Duration(milliseconds: 520));
    await first.moveBy(const Offset(-80, 0));
    await first.up();
    expect(actions, [
      ('voiceHold', '0.0,0.0'),
      ('voiceHold', '-80.0,0.0'),
      ('voiceRelease', '-80.0,0.0'),
    ]);
    actions.clear();
    await tester.tap(mic);
    expect(actions, [('voice', '')]);
  });

  testWidgets('removing the mic cancels only a hold that has started',
      (tester) async {
    final actions = <(String, String)>[];
    Widget mic() => host(Center(
          child: ChatHoldMic(
            active: false,
            action: (name, [value = '']) => actions.add((name, value)),
          ),
        ));
    final control = find.byTooltip('录音');

    await tester.pumpWidget(mic());
    final held = await tester.startGesture(tester.getCenter(control));
    await tester.pump(const Duration(milliseconds: 520));
    await tester.pumpWidget(host(const SizedBox.shrink()));
    await held.up();
    expect(actions, [('voiceHold', '0.0,0.0'), ('voiceHoldCancel', '0.0,0.0')]);

    actions.clear();
    await tester.pumpWidget(mic());
    final waiting = await tester.startGesture(tester.getCenter(control));
    await tester.pumpWidget(host(const SizedBox.shrink()));
    await tester.pump(const Duration(milliseconds: 520));
    await waiting.up();
    expect(actions, isEmpty);

    await tester.pumpWidget(mic());
    await tester.tap(control);
    await tester.pumpWidget(host(const SizedBox.shrink()));
    expect(actions, [('voice', '')]);
  });
}
