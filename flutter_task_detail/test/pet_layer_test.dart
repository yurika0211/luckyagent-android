import 'dart:io';

// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:task_detail/chat_page.dart';
import 'package:task_detail/pet/pet_atlas.dart';
import 'package:task_detail/pet/pet_settings.dart';
import 'package:task_detail/appearance.dart';

void main() {
  testWidgets(
      'chat reserves the composer and routes only the current task and approval',
      (tester) async {
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.resumed);
    await tester.binding.setSurfaceSize(const Size(360, 700));
    addTearDown(() => tester.binding.setSurfaceSize(null));
    await tester.runAsync(() async {
      final home = await Directory.systemTemp.createTemp('pet-visit-');
      addTearDown(() => home.delete(recursive: true));
      final store = PetStore(home, () async => null);
      await store.save(position: const Offset(0, .5), size: 72);
      const bridge = MethodChannel('pet-test');
      final messenger =
          TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
      final calls = <(String, String)>[];
      var opens = 0;
      messenger.setMockMethodCallHandler(bridge, (method) async {
        expect(method.method, 'petDirectory');
        opens++;
        return home.path;
      });
      addTearDown(() => messenger.setMockMethodCallHandler(bridge, null));
      Future<void> snapshot(int version, {bool waiting = false}) async {
        await tester.pumpWidget(MaterialApp(
            theme: cloverTheme(const {}),
            home: Scaffold(
                body: ChatPage(
                    petChannel: bridge,
                    action: (name, [value = '']) => calls.add((name, value)),
                    data: {
                  'version': version,
                  'ack': 0,
                  'text': '',
                  'quote': '',
                  'busy': false,
                  'queued': 0,
                  'activity': '',
                  'history': {'rows': [], 'responding': false},
                  'appearance': {'reduceMotion': true},
                  'pet': {
                    'sessionId': 's',
                    'connected': true,
                    'connectionKey': 'c',
                    'visible': true,
                    'activeTaskId': 'task:t',
                    'phase': waiting ? 'waiting' : 'running',
                    'target': waiting ? 'approvals' : 'task:t',
                    if (waiting) 'approvalToken': 'current',
                  },
                  'approvals': [
                    if (waiting)
                      for (final token in ['other', 'current'])
                        {
                          'token': token,
                          'title': token,
                          'summary': 'Review',
                          'session': 's',
                          'options': [],
                          'secure': false
                        },
                  ],
                }))));
        await tester.pump();
      }

      await snapshot(1);
      final sprite = find.byType(PetSprite);
      for (int i = 0; i < 200 && sprite.evaluate().isEmpty; i++) {
        await Future<void>.delayed(const Duration(milliseconds: 20));
        await tester.pump();
      }
      expect(sprite, findsOneWidget);
      expect(tester.getSize(sprite).width, 72);
      expect(tester.getCenter(sprite).dx, lessThan(100));
      expect(tester.getBottomLeft(sprite).dy,
          lessThan(tester.getTopLeft(find.byType(TextField)).dy));
      await tester.tap(sprite);
      expect(calls, [('petOpen', 'task:t')]);
      final atlas = tester.widget<PetSprite>(sprite).pack.atlas;
      await snapshot(2, waiting: true);
      expect(tester.widget<PetSprite>(sprite).pack.atlas, same(atlas));
      await tester.tap(sprite);
      await tester.pumpAndSettle();
      expect(sprite, findsNothing);
      final sheet = find.byType(BottomSheet);
      expect(find.descendant(of: sheet, matching: find.text('current')),
          findsOneWidget);
      expect(find.descendant(of: sheet, matching: find.text('other')),
          findsNothing);
      await snapshot(3);
      await tester.pump();
      expect(find.text('审批已变化，请返回聊天查看'), findsOneWidget);
      expect(calls, [('petOpen', 'task:t')]);
      expect(opens, 1);
      await tester.pumpWidget(const SizedBox());
    });
  });
}
