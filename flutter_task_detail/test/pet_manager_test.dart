import 'dart:io';

// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:task_detail/pet/pet_atlas.dart';
import 'package:task_detail/pet/pet_manager.dart';
import 'package:task_detail/pet/pet_settings.dart';

import 'pet_fixture.dart';

void main() {
  testWidgets('import, preview, install, switch, hide, reopen and remove',
      (tester) async {
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.resumed);
    await tester.binding.setSurfaceSize(const Size(340, 1100));
    addTearDown(() => tester.binding.setSurfaceSize(null));
    // Use the real private store, ZIP loader, decode and file operations.
    // Only the system file picker is replaced.
    await tester.runAsync(() async {
      final directory = await Directory.systemTemp.createTemp('pet-manager-');
      addTearDown(() => directory.delete(recursive: true));
      var selected = fixturePack();
      var picks = 0;
      final store = PetStore(directory, () async {
        picks++;
        return selected;
      });
      Future<void> until(String step, bool Function() ready) async {
        for (var attempt = 0; attempt < 200; attempt++) {
          await tester.pump(const Duration(milliseconds: 50));
          if (ready()) return;
          await Future<void>.delayed(const Duration(milliseconds: 20));
        }
        fail('Timed out at $step');
      }

      Future<void> idle() => until('manager ready', () {
            final toggle = find.byType(SwitchListTile);
            return toggle.evaluate().isNotEmpty &&
                tester.widget<SwitchListTile>(toggle).onChanged != null;
          });
      Future<void> open() async {
        await tester.pumpWidget(MaterialApp(
            home: PetManager(open: () async => store, reduceMotion: true)));
        await idle();
      }

      Future<void> press(Finder target) async {
        await tester.ensureVisible(target);
        await tester.pump();
        await tester.tap(target);
        await tester.pump();
      }

      Future<void> install(String id) async {
        final prior = await store.read();
        await press(find.text('导入文件'));
        await until('preview', () => find.text('预览角色').evaluate().isNotEmpty);
        await tester.pump(const Duration(milliseconds: 500));
        expect(find.text('$id · v1'), findsOneWidget);
        await press(find.text('检查'));
        expect(
            tester.widget<PetSprite>(find.byType(PetSprite)).action, 'review');
        expect((await store.read()).id, prior.id);
        expect((await store.repository.list()).any((p) => p.id == id), isFalse);
        await press(find.text('安装'));
        await idle();
        await tester.pump(const Duration(milliseconds: 500));
        expect((await store.read()).id, prior.id);
        await press(find.descendant(
            of: find.byType(SnackBar), matching: find.text('设为当前角色')));
        await idle();
        await tester.pump(const Duration(milliseconds: 500));
        expect((await store.read()).id, id);
        expect(tester.widget<PetSprite>(find.byType(PetSprite)).pack.id, id);
      }

      await open();
      expect((await store.read()).id, builtinPet);
      await install('demo.red');
      selected = fixturePack(id: 'demo.blue', blue: true, compress: true);
      await install('demo.blue');
      expect(picks, 2);
      await press(find.text('demo.red · v1'));
      await idle();
      expect((await store.read()).id, 'demo.red');
      await press(find.text('显示桌宠'));
      await idle();
      expect((await store.read()).enabled, isFalse);
      await tester.pumpWidget(const SizedBox());
      await open();
      expect(tester.widget<SwitchListTile>(find.byType(SwitchListTile)).value,
          isFalse);
      expect(
          tester.widget<PetSprite>(find.byType(PetSprite)).pack.id, 'demo.red');
      await press(find.text('移除').last);
      await tester.pump(const Duration(milliseconds: 500));
      await press(find.descendant(
          of: find.byType(AlertDialog), matching: find.text('移除')));
      await idle();
      expect((await store.read()).id, builtinPet);
      expect((await store.repository.list()).single.id, 'demo.blue');
      await tester.pumpWidget(const SizedBox());
    });
  });
}
