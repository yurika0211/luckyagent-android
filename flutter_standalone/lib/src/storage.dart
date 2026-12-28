import 'dart:convert';
import 'dart:io';

import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:path_provider/path_provider.dart';

import 'models.dart';

abstract interface class ComputerStore {
  Future<({List<Computer> computers, String? activeId})> read();
  Future<void> write(List<Computer> computers, String? activeId);
}

class SecureComputerStore implements ComputerStore {
  const SecureComputerStore(
      {this.storageKey = 'luckyagent.standalone.computers.v1'});

  static const _storage = FlutterSecureStorage();
  final String storageKey;

  @override
  Future<({List<Computer> computers, String? activeId})> read() async {
    final encoded = await _storage.read(key: storageKey);
    if (encoded == null) return (computers: const <Computer>[], activeId: null);
    final value = object(jsonDecode(encoded));
    return (
      computers: objects(value['computers']).map(Computer.fromJson).toList(),
      activeId: text(value['active']),
    );
  }

  @override
  Future<void> write(List<Computer> computers, String? activeId) =>
      _storage.write(
          key: storageKey,
          value: jsonEncode({
            'computers':
                computers.map((computer) => computer.toJson()).toList(),
            'active': activeId,
          }));
}

enum SendState { queued, dispatched, stopping, cancelled }

class Outbound {
  const Outbound(this.id, this.message, this.state);

  Outbound.fromJson(Json value)
      : id = text(value['id']) ?? (throw const FormatException()),
        message = text(value['message']) ?? (throw const FormatException()),
        state = SendState.values.byName(value['state'] as String);

  final String id;
  final String message;
  final SendState state;

  Outbound withState(SendState state) => Outbound(id, message, state);

  Json toJson() => {'id': id, 'message': message, 'state': state.name};
}

class ConversationRecord {
  const ConversationRecord({this.cursor = '', this.outbox = const []});
  factory ConversationRecord.fromJson(Json value) => ConversationRecord(
        cursor: text(value['cursor']) ?? '',
        outbox: objects(value['outbox']).map(Outbound.fromJson).toList(),
      );

  final String cursor;
  final List<Outbound> outbox;
  Json toJson() => {
        'cursor': cursor,
        'outbox': outbox.map((item) => item.toJson()).toList()
      };
}

abstract interface class ConversationStore {
  Future<ConversationRecord> read(String computer, String session);
  Future<void> write(String computer, String session, ConversationRecord value);
}

class FileConversationStore implements ConversationStore {
  const FileConversationStore();

  Future<File> _file(String computer, String session) async {
    final root = await getApplicationSupportDirectory();
    final name = base64Url.encode(utf8.encode(jsonEncode([computer, session])));
    return File('${root.path}/conversations/$name.json');
  }

  @override
  Future<ConversationRecord> read(String computer, String session) async {
    final file = await _file(computer, session);
    if (!await file.exists()) return const ConversationRecord();
    return ConversationRecord.fromJson(
        object(jsonDecode(await file.readAsString())));
  }

  @override
  Future<void> write(
      String computer, String session, ConversationRecord value) async {
    final file = await _file(computer, session);
    await file.parent.create(recursive: true);
    final temp = File('${file.path}.tmp');
    await temp.writeAsString(jsonEncode(value.toJson()), flush: true);
    // The session serializes writers. An interruption leaves either the old
    // document or the complete replacement at the committed path.
    await temp.rename(file.path);
  }
}
