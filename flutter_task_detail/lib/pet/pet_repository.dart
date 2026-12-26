import 'dart:io';
import 'dart:isolate';
import 'dart:typed_data';
import 'dart:ui' show IsolateNameServer;

import 'pet_pack.dart';

/// Private app storage. A pack is one validated archive, never a directory of
/// extracted, user-named files. A rename publishes the whole version at once.
class PetRepository {
  PetRepository(this.root);
  final Directory root;
  final _loader = PetPackLoader();

  File _file(String id) {
    if (!PetPackLoader.validId(id)) throw const FormatException('角色 ID 无效');
    return File('${root.path}/pet-$id.luckypet');
  }

  Future<Uint8List> _read(File file) async {
    if (await FileSystemEntity.type(file.path, followLinks: false) !=
            FileSystemEntityType.file ||
        await file.length() > PetPackLoader.maxBytes) {
      throw const FormatException('无效的角色包文件');
    }
    return file.readAsBytes();
  }

  Future<List<PetInfo>> list() async {
    final result = <PetInfo>[];
    if (!await root.exists()) return result;
    await for (final entry in root.list(followLinks: false)) {
      if (entry is! File) continue;
      final name = entry.uri.pathSegments.last;
      if (!name.startsWith('pet-') || !name.endsWith('.luckypet')) continue;
      try {
        final info = await _loader.readInfo(await _read(entry));
        if (name == 'pet-${info.id}.luckypet') result.add(info);
      } on FormatException {
        continue; // One damaged pack must not hide the others.
      } on FileSystemException {
        continue; // Another engine may just have removed this pack.
      }
    }
    return result..sort((a, b) => a.id.compareTo(b.id));
  }

  Future<PetPack> load(String id) async {
    final pack =
        await _loader.load(await _read(_file(id)), retainArchive: false);
    if (pack.id != id) {
      pack.dispose();
      throw const FormatException('角色 ID 与文件不匹配');
    }
    return pack;
  }

  // All Flutter engines in the host process share the name server. Reject
  // competing writes instead of letting two confirmations race on one ID.
  Future<void> _write(Future<void> Function() operation) async {
    await root.create(recursive: true);
    final key = 'luckyagent.pet.write:${await root.resolveSymbolicLinks()}';
    final port = ReceivePort();
    if (!IsolateNameServer.registerPortWithName(port.sendPort, key)) {
      port.close();
      throw const FormatException('正在更新角色，请重试');
    }
    try {
      await operation();
    } finally {
      IsolateNameServer.removePortNameMapping(key);
      port.close();
    }
  }

  Future<void> install(PetPack pack, {int? replacingVersion}) =>
      _write(() async {
        final bytes = pack.archive;
        if (bytes == null) throw const FormatException('请先验证导入文件');
        final file = _file(pack.id);
        if (await file.exists()) {
          final current = await _loader.readInfo(await _read(file));
          if (current.id != pack.id || current.version >= pack.version) {
            throw const FormatException('同 ID 角色已安装相同或更高版本');
          }
          if (current.version != replacingVersion) {
            throw const FormatException('请确认替换当前版本');
          }
        } else if (replacingVersion != null) {
          throw const FormatException('原角色已移除，请刷新列表');
        }
        final stage = File('${file.path}.tmp');
        if (await FileSystemEntity.type(stage.path, followLinks: false) !=
            FileSystemEntityType.notFound) {
          await stage.delete();
        }
        try {
          await stage.writeAsBytes(bytes, flush: true);
          await stage.rename(file.path);
        } finally {
          if (await stage.exists()) await stage.delete();
        }
      });

  Future<void> remove(String id, {int? expectedVersion}) => _write(() async {
        final file = _file(id);
        if (!await file.exists()) return;
        if (expectedVersion != null) {
          final current = await _loader.readInfo(await _read(file));
          if (current.id != id || current.version != expectedVersion) {
            throw const FormatException('角色已更新，请重新确认');
          }
        }
        await file.delete();
      });
}
