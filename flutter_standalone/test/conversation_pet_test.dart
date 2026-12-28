import 'dart:io';

// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:luckyagent_standalone/src/conversation.dart';
import 'package:luckyagent_standalone/src/device_pets.dart';
import 'package:luckyagent_standalone/src/gateway.dart';
import 'package:luckyagent_standalone/src/models.dart';
import 'package:luckyagent_standalone/src/screens.dart';
import 'package:task_detail/pet/pet_atlas.dart';
import 'package:task_detail/pet/pet_overlay.dart';
import 'package:task_detail/pet/pet_settings.dart';

import 'support/isolated_service.dart';

// The storage suite exercises real disk I/O. Keep the widget's tap and
// ticker inside the test clock while loading the actual Clover atlas.
class _TestPetStore extends DevicePetStore {
  _TestPetStore(Directory directory) : super(directory, () async => null);

  @override
  Future<PetSettings> save(
          {bool? enabled, String? id, Offset? position, double? size}) async =>
      const PetSettings()
          .copyWith(enabled: enabled, id: id, position: position, size: size);
}

class _Conversation extends Conversation {
  _Conversation(Gateway gateway)
      : super(gateway, MemoryConversations(), 'pet-chat');

  int reconnects = 0;

  @override
  Future<void> reconnect() async => reconnects++;

  void present(LinkState state,
      {List<Json> runs = const [], List<Approval> waiting = const []}) {
    link = state;
    activity = runs;
    approvals = waiting;
    notifyListeners();
  }
}

void main() {
  testWidgets(
      'the Clover pet uses Dart state and opens the conversation approval',
      (tester) async {
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.resumed);

    tester.view.devicePixelRatio = 1;
    tester.view.physicalSize = const Size(320, 640);
    addTearDown(tester.view.resetDevicePixelRatio);
    addTearDown(tester.view.resetPhysicalSize);

    final endpoint = Gateway(Computer(
      id: 'pet-fixture',
      address: Uri.parse('http://127.0.0.1:1'),
      key: 'fixture-key',
      bearer: false,
    ));
    final conversation = _Conversation(endpoint);
    addTearDown(() {
      conversation.dispose();
      endpoint.close();
    });
    conversation.present(LinkState.online, runs: [
      {'run_id': 'isolated-run', 'state': 'running'}
    ]);
    final dir = await tester
        .runAsync(() => Directory.systemTemp.createTemp('standalone-pet-'));
    final store = _TestPetStore(dir!);
    final pets = DevicePets(open: () async => store);
    addTearDown(() async {
      pets.dispose();
      await dir.delete(recursive: true);
    });
    await tester.pumpWidget(PetScope(
        pets: pets,
        child: MaterialApp(
          builder: (context, child) => MediaQuery(
            data: MediaQuery.of(context).copyWith(disableAnimations: true),
            child: child!,
          ),
          home: ConversationScreen(title: '独立桌宠', conversation: conversation),
        )));
    await tester.tap(find.byTooltip('显示桌宠'));
    await tester.pump();
    for (var attempt = 0; attempt < 100; attempt++) {
      if (find.byType(PetOverlay).evaluate().isNotEmpty) break;
      await tester.runAsync(
          () => Future<void>.delayed(const Duration(milliseconds: 25)));
      await tester.pump(const Duration(milliseconds: 16));
    }
    final overlay = find.byType(PetOverlay);
    final sprite = find.byType(PetSprite);
    expect(sprite, findsOneWidget);
    expect(tester.widget<PetOverlay>(overlay).controller.phase, 'running');

    conversation.present(LinkState.offline);
    await tester.pump();
    expect(tester.widget<PetOverlay>(overlay).controller.phase, 'offline');
    await tester.tap(sprite);
    expect(conversation.reconnects, 1);

    conversation.present(LinkState.online, waiting: [
      Approval.fromJson({
        'id': 'isolated-approval',
        'session_id': 'pet-chat',
        'summary': '隔离桌宠审批',
        'options': [
          {'id': 'allow', 'label': '同意'}
        ],
      }),
    ]);
    await tester.pump();
    expect(tester.widget<PetOverlay>(overlay).controller.phase, 'waiting');
    await tester.tap(sprite);
    await tester.pumpAndSettle();
    expect(find.text('待处理审批'), findsOneWidget);
    expect(
        find.descendant(
            of: find.byType(BottomSheet), matching: find.text('隔离桌宠审批')),
        findsOneWidget);
    expect(tester.takeException(), isNull);
    await tester.pumpWidget(const SizedBox.shrink());
  });
}
