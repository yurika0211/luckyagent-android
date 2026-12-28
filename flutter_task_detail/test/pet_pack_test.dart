import 'dart:io';
import 'dart:typed_data';

import 'package:flutter_test/flutter_test.dart';
import 'package:task_detail/pet/pet_pack.dart';
import 'package:task_detail/pet/pet_repository.dart';

import 'pet_fixture.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  final loader = PetPackLoader();

  Future<PetPack> preview(Uint8List bytes) async {
    final pack = await loader.load(bytes);
    addTearDown(pack.dispose);
    return pack;
  }

  test('built-in is loadable but never importable', () async {
    final bytes = await File('assets/pet/clover.luckypet').readAsBytes();
    final builtin = await loader.loadBuiltin(bytes);
    addTearDown(builtin.dispose);
    expect(builtin.id, 'builtin');
    expect(builtin.animations, hasLength(9));
    expect(builtin.archive, isNull);
    await expectLater(loader.load(bytes), throwsFormatException);
    await expectLater(loader.loadBuiltin(fixturePack()), throwsFormatException);
  });

  test(
      'two distinct previews, explicit upgrade, restart, stale writes and removal',
      () async {
    final root = await Directory.systemTemp.createTemp('pet-repository-');
    addTearDown(() => root.delete(recursive: true));
    final repo = PetRepository(root);
    final bytes = fixturePack();
    final first = await preview(bytes);
    bytes.fillRange(0, bytes.length, 0); // preview owns installation bytes
    expect(first.atlas.width, 2);
    expect(first.animation('failed'), same(first.animation('idle')));
    expect(first.look.last.left, 1);
    expect(first.neutral!.left, 0);
    final second =
        await preview(fixturePack(id: 'demo.blue', blue: true, compress: true));
    expect(second.icon, isNot(equals(first.icon)));
    expect(await repo.list(), isEmpty);
    await repo.install(first);
    await repo.install(second);
    await expectLater(
        repo.install(first, replacingVersion: 1), throwsFormatException);
    final updated = await preview(fixturePack(version: 2));
    await expectLater(repo.install(updated), throwsFormatException);
    await expectLater(
        repo.install(updated, replacingVersion: 5), throwsFormatException);
    expect((await repo.list()).map((i) => i.version), [1, 1]);
    // A failed stage must leave the existing file intact.
    final blocker =
        await Directory('${root.path}/pet-demo.red.luckypet.tmp').create();
    await expectLater(repo.install(updated, replacingVersion: 1),
        throwsA(isA<FileSystemException>()));
    await blocker.delete();
    final prior = await repo.load(first.id);
    addTearDown(prior.dispose);
    expect(prior.version, 1);
    await repo.install(updated, replacingVersion: 1);
    final reopened = PetRepository(root);
    await expectLater(
        reopened.install(first, replacingVersion: 2), throwsFormatException);
    final selected = await reopened.load(second.id);
    addTearDown(selected.dispose);
    expect(selected.id, 'demo.blue');
    final restored = await reopened.load(first.id);
    addTearDown(restored.dispose);
    expect(restored.version, 2);
    expect(restored.archive, isNull);
    await expectLater(
        reopened.remove(first.id, expectedVersion: 1), throwsFormatException);
    await reopened.remove(first.id, expectedVersion: 2);
    expect((await repo.list()).single.id, second.id);
    await expectLater(repo.remove('../demo.blue'), throwsFormatException);
    await expectLater(repo.remove('builtin'), throwsFormatException);
  });

  test(
      'rejects malformed, duplicate, oversized, misdirected or unsafe ZIP entries',
      () async {
    for (final bad in [
      Uint8List(0),
      Uint8List(PetPackLoader.maxBytes + 1),
      fixturePack(name: '../icon.png'),
      fixturePack(name: r'..\icon.png'),
      fixturePack(name: '/icon.png'),
      fixturePack(name: 'manifest.json'),
      fixturePack(link: true),
      fixturePack(extra: true),
      fixturePack(badLocalName: true),
      fixturePack(badCrc: true),
      fixturePack(overrun: true, compress: true),
      fixturePack(tooLarge: true),
    ]) {
      await expectLater(loader.load(bad), throwsFormatException);
    }
  });

  test(
      'rejects incompatible schema, unsafe IDs, executable references, bad frame data and PNGs',
      () async {
    for (final bad in [
      fixturePack(id: '../red'),
      fixturePack(id: 'builtin'),
      fixturePack(version: 0),
      fixturePack(schema: 2),
      fixturePack(duplicateKey: true),
      fixturePack(source: 'https://example.com'),
      fixturePack(unexpected: true),
      fixturePack(width: 3),
      fixturePack(width: 5000),
      fixturePack(frame: 2),
      fixturePack(fps: 13),
      fixturePack(opaque: true),
      fixturePack(blank: true),
      fixturePack(badPng: true),
    ]) {
      await expectLater(loader.load(bad), throwsFormatException);
    }
  });
}
