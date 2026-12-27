// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:luckyagent_standalone/src/conversation.dart';
import 'package:luckyagent_standalone/src/delivery_media.dart';
import 'package:luckyagent_standalone/src/gateway.dart';
import 'package:luckyagent_standalone/src/models.dart';
import 'package:luckyagent_standalone/src/screens.dart';

import 'support/delivery_fixture.dart';
import 'support/isolated_service.dart';

void main() {
  const channel = MethodChannel('luckyagent.standalone/delivery');

  testWidgets(
      'chat delivery opens a scoped player, seeks, stops and invalidates on disconnect',
      (tester) async {
    final gateway = Gateway(Computer(
      id: 'fixture',
      address: Uri.parse('http://127.0.0.1:1'),
      key: 'fixture-secret',
      bearer: false,
    ));
    final owner =
        Conversation(gateway, MemoryConversations(), 'fixture-session')
          ..history = deliveryTranscript()
          ..link = LinkState.online;
    final messenger = tester.binding.defaultBinaryMessenger;
    final calls = <MethodCall>[];
    messenger.setMockMethodCallHandler(channel, (call) async {
      calls.add(call);
      return null;
    });
    addTearDown(() {
      messenger.setMockMethodCallHandler(channel, null);
      owner.dispose();
      gateway.close();
    });
    await tester.pumpWidget(MaterialApp(
      home: ConversationScreen(title: '隔离交付会话', conversation: owner),
    ));
    await tester.pumpAndSettle();
    await tester.tap(find.text('文件交付'));
    await tester.pumpAndSettle();
    expect(find.text('fixture.mp4'), findsWidgets);
    expect(calls, isEmpty);
    await tester.tap(find.text('播放'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 400));
    expect(find.byType(DeliveryMediaScreen), findsOneWidget);
    final open = calls.single;
    expect(open.method, 'open');
    final id = open.arguments['id'] as String;
    expect(open.arguments, {'id': id, 'video': true, 'size': 8});
    expect(id, matches(RegExp(r'^[a-f0-9-]{36}$')));

    Future<void> progress(String token) async {
      await messenger.handlePlatformMessage(
        '${channel.name}/$token',
        const StandardMethodCodec()
            .encodeMethodCall(const MethodCall('progress', {
          'position': 2000,
          'duration': 6000,
          'playing': true,
          'width': 640,
          'height': 360,
          'texture': 7,
        })),
        (_) {},
      );
      await tester.pump();
    }

    await progress(id);
    expect(find.text('0:02 / 0:06'), findsOneWidget);
    expect(find.byType(Texture), findsOneWidget);
    await tester.tap(find.byTooltip('暂停'));
    await tester.pump();
    expect(calls.last.method, 'pause');
    await tester.tap(find.byType(Slider));
    await tester.pump();
    expect(calls.last.method, 'seek');
    expect(calls.last.arguments['position'], inInclusiveRange(2920, 3080));
    await tester.tap(find.byTooltip('停止'));
    await tester.pumpAndSettle();
    expect(calls.last.method, 'close');
    expect(calls.last.arguments['id'], id);

    await tester.tap(find.text('播放'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 400));
    final next = calls.last.arguments['id'] as String;
    expect(next, isNot(id));
    await progress(id);
    expect(find.byType(Texture), findsNothing);
    await progress(next);
    expect(find.byType(Texture), findsOneWidget);
    owner.disable();
    await tester.pump();
    expect(find.byType(Texture), findsNothing);
    expect(calls.last.method, 'close');
    expect(calls.last.arguments['id'], next);
    await tester.pageBack();
    await tester.pumpAndSettle();
    expect(find.text('播放'), findsNothing);
    expect(find.text('查看附件'), findsOneWidget);
    expect(tester.takeException(), isNull);
    await tester.pumpWidget(const SizedBox.shrink());
  });
}
