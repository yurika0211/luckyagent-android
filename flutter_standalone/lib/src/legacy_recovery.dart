import 'dart:convert';
import 'dart:io';

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:path_provider/path_provider.dart';
import 'package:uuid/uuid.dart';

import 'client.dart';
import 'models.dart';

abstract interface class LegacySource {
  Future<bool> available();
  Future<String?> snapshot();
}

class AndroidLegacySource implements LegacySource {
  const AndroidLegacySource();
  static const _bridge = MethodChannel('luckyagent.standalone/legacy');

  @override
  Future<bool> available() async =>
      Platform.isAndroid &&
      (await _bridge.invokeMethod<bool>('available')) == true;

  @override
  Future<String?> snapshot() => _bridge.invokeMethod<String>('snapshot');
}

class LegacyArchiveStore {
  const LegacyArchiveStore(
      {Future<Directory> Function() directory = getApplicationSupportDirectory})
      : _directory = directory;

  final Future<Directory> Function() _directory;

  Future<File> _file() async =>
      File('${(await _directory()).path}/legacy/android-v1.json');

  Future<Json?> read() async {
    final file = await _file();
    if (!await file.exists()) return null;
    final decoded = object(jsonDecode(await file.readAsString()));
    if (decoded['version'] != 1) throw const FormatException();
    return decoded;
  }

  Future<void> write(Json value) async {
    final file = await _file();
    await file.parent.create(recursive: true);
    final temporary = File('${file.path}.${const Uuid().v4()}.tmp');
    try {
      await temporary.writeAsString(jsonEncode(value), flush: true);
      await temporary.rename(file.path);
    } finally {
      if (await temporary.exists()) await temporary.delete();
    }
  }

  Future<void> remove() async {
    final file = await _file();
    if (await file.exists()) await file.delete();
  }
}

/// The old application's private data is input only. The archive contains no
/// pairing credentials and is never an outbound queue.
class LegacySnapshot {
  LegacySnapshot.parse(String encoded) : _source = object(jsonDecode(encoded)) {
    if (_source['version'] != 1) throw const FormatException();
    final ids = <String>{};
    for (final scope in scopes) {
      if (!ids.add(requiredString(scope, 'id'))) throw const FormatException();
    }
  }

  final Json _source;

  List<Json> get scopes => objects(_source['scopes']);
  String? get activeId => text(_source['active']);
  List<Json> get local => objects(_source['local']);
  List<Json> get localDrafts => objects(_source['localDrafts']);
  List<Json> get unassigned => objects(_source['unassigned']);

  Map<String, Computer> get computers => {
        for (final scope in scopes)
          if (_pairing(scope) case final Computer computer)
            requiredString(scope, 'id'): computer,
      };

  Computer? _pairing(Json scope) {
    final address = text(scope['address']);
    final key = text(scope['key'])?.trim();
    if (address == null ||
        key == null ||
        key.isEmpty ||
        key.length > 8192 ||
        RegExp(r'[\r\n]').hasMatch(key)) {
      return null;
    }
    try {
      final parsed = Computer.parseAddress(address);
      final socket = text(scope['socket']);
      if (socket != null) {
        final normal = parsed.replace(
          scheme: parsed.scheme == 'https' ? 'wss' : 'ws',
          pathSegments: [...parsed.pathSegments, 'api', 'v1', 'ws'],
        );
        if (Uri.tryParse(socket) != normal) return null;
      }
      return Computer(
        id: 'legacy',
        address: parsed,
        key: key,
        bearer: scope['bearer'] == true,
      );
    } on FormatException {
      return null;
    }
  }

  Json archive(Map<String, String> mappings) => {
        'version': 1,
        'complete': true,
        'theme': switch (_source['theme']) {
          'light' => 'light',
          'dark' => 'dark',
          _ => 'system',
        },
        'scopes': [
          for (final scope in scopes)
            {
              'source': scope['id'],
              'computer': mappings[scope['id']],
              'name': scope['name'],
              'address': _safeAddress(scope['address']),
              'drafts': objects(scope['drafts']),
              'sessions': objects(scope['sessions']),
              'outbox': objects(scope['outbox']),
            },
        ],
        'local': local,
        if (localDrafts.isNotEmpty) 'localDrafts': localDrafts,
        'unassigned': unassigned,
      };

  String _safeAddress(Object? value) {
    if (value is! String) return '';
    try {
      return Computer.parseAddress(value).toString();
    } on Exception {
      return '';
    }
  }
}

class LegacyRecovery extends ChangeNotifier {
  LegacyRecovery(this.source, this.store);

  final LegacySource source;
  final LegacyArchiveStore store;
  Json? archive;
  bool detected = false;
  bool working = false;
  bool _disposed = false;
  String? error;

  bool get visible => detected || archive != null || error != null;
  String get theme => text(archive?['theme']) ?? 'system';
  List<Json> get scopes => objects(archive?['scopes']);
  List<Json> get local => objects(archive?['local']);
  // A direct-model draft never belongs to a paired computer. Even identical
  // session IDs must not offer it for adoption by an outbound conversation.
  List<Json> get localDrafts => objects(archive?['localDrafts']);
  List<Json> get unassigned => objects(archive?['unassigned']);

  void _changed() {
    if (!_disposed) notifyListeners();
  }

  Future<void> start() async {
    try {
      archive = await store.read();
      detected = await source.available();
    } on Exception {
      error = '无法读取旧版恢复状态';
    }
    _changed();
  }

  Future<LegacySnapshot?> preview() async {
    if (working) return null;
    working = true;
    error = null;
    _changed();
    try {
      final value = await source.snapshot();
      if (value == null) throw const FormatException();
      if (value.length > 4 * 1024 * 1024) throw const FormatException();
      return LegacySnapshot.parse(value);
    } on Exception {
      error = '无法读取旧版数据。请保留原应用数据后重试。';
      return null;
    } finally {
      working = false;
      _changed();
    }
  }

  Future<bool> restore(LegacySnapshot snapshot, Client client) async {
    if (working) return false;
    working = true;
    error = null;
    _changed();
    try {
      final computers = snapshot.computers;
      final mappings =
          await client.recoverComputers(computers, snapshot.activeId);
      final next = snapshot.archive(mappings);
      await store.write(next);
      archive = next;
      return true;
    } on Exception {
      error = '未完成恢复，可重新运行。旧版数据仍可用于回退。';
      return false;
    } finally {
      working = false;
      _changed();
    }
  }

  Future<void> removeArchive() async {
    if (working) return;
    working = true;
    error = null;
    _changed();
    try {
      await store.remove();
      archive = null;
    } on Exception {
      error = '无法移除恢复的本地档案';
    } finally {
      working = false;
      _changed();
    }
  }

  List<Json> draftOptions(String computer, String session) => [
        for (final scope in scopes)
          if (scope['computer'] == computer)
            for (final draft in objects(scope['drafts']))
              if (draft['session'] == session && text(draft['text']) != null)
                draft,
        for (final draft in unassigned)
          if (draft['session'] == session && text(draft['text']) != null)
            {...draft, 'unassigned': true},
      ];

  @override
  void dispose() {
    _disposed = true;
    super.dispose();
  }
}
