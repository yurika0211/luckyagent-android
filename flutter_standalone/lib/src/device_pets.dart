import 'dart:io';
import 'dart:typed_data' show BytesBuilder;

import 'package:file_selector/file_selector.dart';
// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:path_provider/path_provider.dart';
import 'package:task_detail/appearance.dart';
import 'package:task_detail/pet/pet_manager.dart';
import 'package:task_detail/pet/pet_pack.dart';
import 'package:task_detail/pet/pet_settings.dart';

/// Android document providers can rename a cached .luckypet to .bin.
/// Bound the stream independently of the reported length. The shared loader
/// validates the complete ZIP, manifest and images before preview or install.
Future<Uint8List?> pickPetPack({Future<XFile?> Function()? pick}) async {
  final file = await (pick == null ? openFile() : pick());
  if (file == null) return null;
  const tooLarge = FormatException('角色包超过 8 MiB');
  if (await file.length() > PetPackLoader.maxBytes) throw tooLarge;
  final data = BytesBuilder(copy: false);
  await for (final bytes in file.openRead()) {
    if (bytes.length > PetPackLoader.maxBytes - data.length) throw tooLarge;
    data.add(bytes);
  }
  final bytes = data.takeBytes();
  if (bytes.length < 4 ||
      ByteData.sublistView(bytes).getUint32(0) != 0x504b0304) {
    throw const FormatException('请选择有效的 .luckypet 角色包');
  }
  return bytes;
}

/// No conversation data is stored with local art or given to the picker.
class DevicePetStore extends PetStore {
  DevicePetStore(super.root, super.pick);

  static Future<DevicePetStore> create() async {
    final directory = await getApplicationSupportDirectory();
    return DevicePetStore(
        Directory('${directory.path}/standalone-pets'), pickPetPack);
  }

  @override
  Future<PetSettings> read() async {
    if (!await File('${root.path}/settings.json').exists()) {
      return const PetSettings(enabled: false);
    }
    return super.read();
  }

  @override
  Future<PetPack> load(String id) async {
    if (id != builtinPet) return repository.load(id);
    final asset = await rootBundle
        .load('packages/task_detail/assets/pet/clover.luckypet');
    return PetPackLoader().loadBuiltin(Uint8List.sublistView(asset));
  }
}

class DevicePets extends ChangeNotifier {
  DevicePets({Future<PetStore> Function() open = DevicePetStore.create})
      : _open = open;
  final Future<PetStore> Function() _open;
  Future<PetStore>? _opening;
  PetSettings settings = const PetSettings(enabled: false);
  int generation = 0;
  int _revision = 0;
  bool _closed = false;

  Future<PetStore> store() => _opening ??= _open().catchError((Object error) {
        _opening = null;
        throw error;
      });

  Future<void> restore() async {
    final revision = ++_revision;
    try {
      final value = await (await store()).read();
      if (!_closed && revision == _revision) {
        settings = value;
        // A confirmed upgrade can keep the same ID.
        generation++;
        notifyListeners();
      }
    } catch (_) {
      // Optional art never blocks pairing. The manager offers storage retry.
    }
  }

  Future<void> change(BuildContext context,
      {bool? enabled, Offset? position, double? size}) async {
    if (_closed) return;
    final revision = ++_revision;
    settings =
        settings.copyWith(enabled: enabled, position: position, size: size);
    notifyListeners();
    try {
      final saved = await (await store())
          .save(enabled: enabled, position: position, size: size);
      if (!_closed && revision == _revision && saved.id != settings.id) {
        settings = saved;
        notifyListeners();
      }
    } catch (_) {
      if (!_closed && revision == _revision && context.mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
            const SnackBar(content: Text('桌宠设置仅在本次使用中生效，请检查存储空间')));
      }
    }
  }

  Future<void> manage(BuildContext context) async {
    final route = MaterialPageRoute<void>(
        builder: (context) => PetManager(
              open: store,
              reduceMotion: CloverAppearance.of(context).reduceMotion,
            ));
    await Navigator.of(context).push<void>(route);
    if (!_closed) await restore();
  }

  @override
  void dispose() {
    _closed = true;
    super.dispose();
  }
}

class PetScope extends InheritedNotifier<DevicePets> {
  const PetScope({super.key, required DevicePets pets, required super.child})
      : super(notifier: pets);

  static DevicePets? of(BuildContext context) =>
      context.dependOnInheritedWidgetOfExactType<PetScope>()?.notifier;
}
