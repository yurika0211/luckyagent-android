import 'dart:io';
import 'dart:typed_data';

import 'package:file_selector/file_selector.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:luckyagent_standalone/src/device_pets.dart';
import 'package:task_detail/pet/pet_pack.dart';
import 'package:task_detail/pet/pet_settings.dart';

import '../../flutter_task_detail/test/pet_fixture.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  test('cancel, invalid content and oversized imports never open a preview',
      () async {
    expect(await pickPetPack(pick: () async => null), isNull);
    for (final file in [
      XFile.fromData(Uint8List.fromList([137, 80, 78, 71]),
          path: 'art.luckypet'),
      XFile.fromData(Uint8List(PetPackLoader.maxBytes + 1),
          path: 'art.luckypet'),
      XFile.fromData(Uint8List(PetPackLoader.maxBytes + 1),
          path: 'oversize.luckypet', length: 1),
    ]) {
      await expectLater(
          pickPetPack(pick: () async => file), throwsFormatException);
    }
  });

  test(
      'private character selection survives simultaneous drag, resize and restart',
      () async {
    final dir = await Directory.systemTemp.createTemp('device-pets-');
    addTearDown(() => dir.delete(recursive: true));
    final bytes = fixturePack(id: 'demo.blue', blue: true, compress: true);
    final store = DevicePetStore(
        dir,
        () => pickPetPack(
            pick: () async =>
                XFile.fromData(bytes, path: 'provider-cache.bin')));
    expect((await store.read()).enabled, isFalse);
    final candidate = await PetPackLoader().load((await store.pick())!);
    addTearDown(candidate.dispose);
    expect(await store.repository.list(), isEmpty);
    await store.repository.install(candidate);
    await Future.wait([
      store.save(enabled: true, id: candidate.id),
      store.save(size: 72),
      store.save(position: const Offset(.25, .75)),
    ]);
    final restored = DevicePetStore(dir, () async => null);
    final prefs = await restored.read();
    expect(prefs.enabled, isTrue);
    expect(prefs.position, const Offset(.25, .75));
    expect(prefs.size, 72);
    expect(prefs.id, 'demo.blue');
    final pack = await restored.load(prefs.id);
    addTearDown(pack.dispose);
    expect(pack.id, 'demo.blue');
    expect(pack.archive, isNull);
    await expectLater(
        restored.repository.install(candidate), throwsFormatException);
    expect((await restored.repository.list()).single.id, 'demo.blue');
    await restored.save(id: builtinPet);
    await restored.repository.remove('demo.blue', expectedVersion: 1);
    expect((await restored.read()).id, builtinPet);
    expect((await restored.repository.list()), isEmpty);
  });
}
