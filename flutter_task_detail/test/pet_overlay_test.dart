import 'dart:typed_data';
import 'dart:ui' as ui;

// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:task_detail/pet/pet_atlas.dart';
import 'package:task_detail/pet/pet_controller.dart';
import 'package:task_detail/pet/pet_overlay.dart';
import 'package:task_detail/pet/pet_pack.dart';

Map snapshot(
  int version,
  String phase, {
  String connection = 'host',
  String session = 'chat',
  String task = 'current',
  int pending = 0,
  bool connected = true,
  bool visible = true,
}) =>
    {
      'connectionKey': connection,
      'sessionId': session,
      'activeTaskId': task,
      'phase': phase,
      'version': version,
      'pendingApprovalCount': pending,
      'eventId': 'event-$phase',
      'connected': connected,
      'visible': visible,
    };

PetPack fixture() {
  final recorder = ui.PictureRecorder();
  final canvas = Canvas(recorder);
  const a = Rect.fromLTWH(0, 0, 10, 10);
  const b = Rect.fromLTWH(10, 0, 10, 10);
  canvas.drawRect(a, Paint()..color = Colors.blue);
  canvas.drawRect(b, Paint()..color = Colors.green);
  final picture = recorder.endRecording();
  final image = picture.toImageSync(20, 10);
  picture.dispose();
  return PetPack(
    id: 'demo',
    displayName: '圆点',
    version: 1,
    icon: Uint8List(0),
    source: 'test',
    license: 'test',
    atlas: image,
    animations: const {
      'idle': PetAnimation(frames: [a, b], fps: 5, loop: true),
      'jumping': PetAnimation(frames: [b, a], fps: 5, loop: true),
    },
    neutral: b,
    look: const [a, b],
  );
}

void main() {
  test('priority, stale events, session change and reconnection', () {
    final controller = PetController();
    addTearDown(controller.dispose);
    controller.update(snapshot(1, 'running', pending: 1, connected: false));
    expect(controller.phase, 'offline');
    expect(controller.taskId, isEmpty);
    controller.update(snapshot(2, 'running', pending: 1));
    expect(controller.phase, 'waiting');
    controller.update(snapshot(3, 'review'));
    expect(controller.action, 'review');
    controller.update(snapshot(4, 'done'));
    expect(controller.feedbackVersion, 4);
    controller.update(snapshot(5, 'running'));
    controller.update(snapshot(6, 'done'));
    expect(controller.feedbackVersion, 0);
    controller.update(snapshot(7, 'running', session: 'next'));
    controller.update(snapshot(6, 'failed'));
    expect(controller.phase, 'running');
    controller.update(snapshot(8, 'failed', session: 'next', task: 'other'));
    expect(controller.feedbackVersion, 0);
    controller.update(snapshot(9, 'running'));
    controller.update(snapshot(10, 'failed', connection: 'new'));
    expect(controller.feedbackVersion, 0);
    controller.update(snapshot(11, 'running'));
    controller.update(snapshot(12, 'offline'));
    controller.update(snapshot(13, 'failed'));
    expect(controller.feedbackVersion, 0);
    controller.update(snapshot(14, 'waiting', task: 'new'));
    controller.update(snapshot(15, 'failed', task: 'new'));
    expect(controller.feedbackVersion, 15);
  });

  testWidgets('same atlas survives snapshots, one-shot and reduced motion',
      (tester) async {
    final controller = PetController()..update(snapshot(1, 'running'));
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.resumed);
    final pack = fixture();
    addTearDown(controller.dispose);
    addTearDown(pack.dispose);
    expect(pack.clip('look', -1).frames.single, pack.neutral);
    Future<void> show({bool reduced = false}) => tester.pumpWidget(MaterialApp(
          home: PetOverlay(
            pack: pack,
            controller: controller,
            position: const Offset(1, 1),
            size: 84,
            onPositionChanged: (_) {},
            onSizeChanged: (_) {},
            onHide: () {},
            onTap: () {},
            reduceMotion: reduced,
          ),
        ));
    PetPainter painter() => tester
        .widget<CustomPaint>(find.descendant(
          of: find.byType(PetSprite),
          matching: find.byType(CustomPaint),
        ))
        .painter! as PetPainter;
    String action() => tester.widget<PetSprite>(find.byType(PetSprite)).action;
    await show();
    expect(action(), 'running');
    final before = painter();
    await tester.pump(const Duration(milliseconds: 201));
    expect(painter(), same(before));
    expect(painter().index.value, 1);
    for (var i = 2; i < 100; i++) {
      controller.update(snapshot(i, 'running'));
    }
    await tester.pump();
    expect(painter().image, same(pack.atlas));
    expect(painter().index.value, 1);
    controller.update(snapshot(100, 'done'));
    await tester.pump();
    expect(action(), 'jumping');
    await tester.pump(const Duration(milliseconds: 410));
    expect(action(), 'idle');
    controller.update(snapshot(101, 'done'));
    await tester.pump();
    expect(action(), 'idle');
    await show(reduced: true);
    expect(painter().frames.single, pack.neutral);
    await tester.pump(const Duration(seconds: 1));
    expect(painter().index.value, 0);
    await tester.pumpWidget(const SizedBox());
  });

  testWidgets(
      'tap and drag stay local, snap in safe area, avoid IME and modals',
      (tester) async {
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.resumed);
    final pack = fixture();
    final controller = PetController()..update(snapshot(1, 'waiting'));
    addTearDown(controller.dispose);
    addTearDown(pack.dispose);
    Offset? saved;
    var taps = 0;
    var hides = 0;
    Future<void> show({double keyboard = 0}) => tester.pumpWidget(MaterialApp(
          home: Scaffold(
              body: MediaQuery(
            data: MediaQueryData(viewInsets: EdgeInsets.only(bottom: keyboard)),
            child: SizedBox(
                width: 280,
                height: 300,
                child: PetOverlay(
                  pack: pack,
                  controller: controller,
                  position: saved ?? const Offset(1, 1),
                  size: 84,
                  onPositionChanged: (p) => saved = p,
                  onSizeChanged: (_) {},
                  onHide: () => hides++,
                  onTap: () => taps++,
                )),
          )),
        ));
    await show();
    final sprite = find.byType(PetSprite);
    await tester.tap(sprite);
    await tester.pump();
    expect(taps, 1);
    expect(controller.phase, 'waiting');
    await tester.drag(sprite, const Offset(-170, -80));
    await tester.pump();
    expect(saved!.dx, 0);
    expect(saved!.dy, inExclusiveRange(0, 1));
    expect(tester.getTopLeft(sprite).dx, 8);
    expect(taps, 1);
    expect(controller.phase, 'waiting');
    await show(keyboard: 200);
    expect(sprite, findsNothing);
    await show();
    expect(tester.getTopLeft(sprite).dx, 8);
    await tester.longPress(sprite);
    await tester.pumpAndSettle();
    expect(sprite, findsNothing);
    await tester.tap(find.text('隐藏桌宠'));
    await tester.pumpAndSettle();
    expect(hides, 1);
    expect(taps, 1);
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.inactive);
    await tester.pump();
    expect(sprite, findsNothing);
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.paused);
    await tester.pump(const Duration(seconds: 2));
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.resumed);
    await tester.pump();
    expect(sprite, findsOneWidget);
    controller.update(snapshot(2, 'running', visible: false));
    await tester.pump();
    expect(sprite, findsNothing);
  });
}
