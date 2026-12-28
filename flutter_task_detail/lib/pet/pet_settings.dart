import 'dart:convert';
import 'dart:io';

import 'package:flutter/services.dart';

import 'pet_pack.dart';
import 'pet_repository.dart';

const builtinPet = 'builtin';
const defaultPosition = Offset(1, 1);

class PetSettings {
  const PetSettings(
      {this.enabled = true,
      this.id = builtinPet,
      this.position = defaultPosition,
      this.size = 84});

  final bool enabled;
  final String id;
  final Offset position;
  final double size;

  PetSettings copyWith(
          {bool? enabled, String? id, Offset? position, double? size}) =>
      PetSettings(
          enabled: enabled ?? this.enabled,
          id: id ?? this.id,
          position: position ?? this.position,
          size: size ?? this.size);

  static PetSettings fromJson(Map json) => PetSettings(
        enabled: json['enabled'] == true,
        id: json['id'] as String? ?? builtinPet,
        position: Offset((json['x'] as num? ?? 1).clamp(0, 1).toDouble(),
            (json['y'] as num? ?? 1).clamp(0, 1).toDouble()),
        size: (json['size'] as num? ?? 84).clamp(72, 96).toDouble(),
      );

  Map<String, Object> toJson() => {
        'enabled': enabled,
        'id': id,
        'x': position.dx,
        'y': position.dy,
        'size': size
      };
}

/// One store per visible host. Engines share the app-private directory.
/// Persist only the edited fields, so a late drag cannot change the selected pack.
class PetStore {
  PetStore(this.root, this.pick)
      : repository = PetRepository(Directory('${root.path}/packs'));

  static Future<PetStore> open(MethodChannel channel) async {
    final path = await channel.invokeMethod<String>('petDirectory');
    if (path == null || path.isEmpty) throw const FileSystemException();
    return PetStore(
        Directory(path), () => channel.invokeMethod<Uint8List>('petPick'));
  }

  final Directory root;
  final PetRepository repository;
  final Future<Uint8List?> Function() pick;
  File get _file => File('${root.path}/settings.json');

  Future<PetPack> load(String id) async {
    if (id != builtinPet) return repository.load(id);
    final asset = await rootBundle.load('assets/pet/clover.luckypet');
    return PetPackLoader().loadBuiltin(
        asset.buffer.asUint8List(asset.offsetInBytes, asset.lengthInBytes));
  }

  Future<PetSettings> read() async {
    if (!await _file.exists()) return const PetSettings();
    try {
      return PetSettings.fromJson(
          jsonDecode(await _file.readAsString()) as Map);
    } on FormatException {
      return const PetSettings();
    } on TypeError {
      return const PetSettings();
    }
  }

  Future<void> _last = Future.value();
  Future<PetSettings> save(
      {bool? enabled, String? id, Offset? position, double? size}) {
    final next = _last.then((_) async {
      await root.create(recursive: true);
      final value = (await read())
          .copyWith(enabled: enabled, id: id, position: position, size: size);
      final tmp = await root.createTemp('save-');
      try {
        final file = File('${tmp.path}/prefs');
        await file.writeAsString(jsonEncode(value.toJson()), flush: true);
        await file.rename(_file.path);
      } finally {
        await tmp.delete(recursive: true);
      }
      return value;
    });
    _last = next.then<void>((_) {}, onError: (Object _) {});
    return next;
  }
}
