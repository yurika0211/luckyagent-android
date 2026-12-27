import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:path_provider/path_provider.dart';
import 'package:uuid/uuid.dart';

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

enum SendState { queued, dispatched, stopping, cancelled, failed }

class Outbound {
  const Outbound(this.id, this.message, this.state,
      {this.runId, this.attachments = const []});

  Outbound.fromJson(Json value)
      : id = requiredString(value, 'id'),
        message = value['message'] as String,
        attachments = ChatAttachment.list(value['attachments']),
        state = SendState.values.byName(value['state'] as String),
        runId = text(value['run_id']);

  final String id;
  final String message;
  final SendState state;
  final String? runId;
  final List<ChatAttachment> attachments;

  // LuckyAgent uses the client request ID as the chat run ID.
  String get targetRun => runId ?? id;

  bool get inFlight =>
      state == SendState.dispatched || state == SendState.stopping;

  Outbound withState(SendState state) =>
      Outbound(id, message, state, runId: runId, attachments: attachments);

  Outbound withRun(String runId) =>
      Outbound(id, message, state, runId: runId, attachments: attachments);

  Json toJson() => {
        'id': id,
        'message': message,
        'state': state.name,
        if (runId != null) 'run_id': runId,
        if (attachments.isNotEmpty)
          'attachments': attachments.map((item) => item.toJson()).toList(),
      };
}

class ConversationRecord {
  const ConversationRecord({
    this.cursor = '',
    this.outbox = const [],
    this.draft = '',
    this.draftAttachments = const [],
  });
  factory ConversationRecord.fromJson(Json value) => ConversationRecord(
        cursor: text(value['cursor']) ?? '',
        outbox: objects(value['outbox']).map(Outbound.fromJson).toList(),
        draft: text(value['draft']) ?? '',
        draftAttachments: ChatAttachment.list(value['draft_attachments']),
      );

  final String cursor;
  final List<Outbound> outbox;
  final String draft;
  final List<ChatAttachment> draftAttachments;

  Json toJson() => {
        'cursor': cursor,
        'outbox': outbox.map((item) => item.toJson()).toList(),
        if (draft.isNotEmpty) 'draft': draft,
        if (draftAttachments.isNotEmpty)
          'draft_attachments':
              draftAttachments.map((item) => item.toJson()).toList(),
      };
}

abstract interface class ConversationStore {
  Future<ConversationRecord> read(String computer, String session);

  /// Applies a change to the latest committed record for this endpoint/session.
  Future<ConversationRecord> update(String computer, String session,
      ConversationRecord Function(ConversationRecord) change);
}

class FileConversationStore implements ConversationStore {
  const FileConversationStore(
      {Future<Directory> Function() directory = getApplicationSupportDirectory})
      : _directory = directory;

  final Future<Directory> Function() _directory;
  static final _writers = <String, Future<void>>{};

  Future<File> _file(String computer, String session) async {
    final root = await _directory();
    final name = base64Url.encode(utf8.encode(jsonEncode([computer, session])));
    return File('${root.absolute.path}/conversations/$name.json');
  }

  Future<ConversationRecord> _read(File file) async {
    if (!await file.exists()) return const ConversationRecord();
    return ConversationRecord.fromJson(
        object(jsonDecode(await file.readAsString())));
  }

  @override
  Future<ConversationRecord> read(String computer, String session) async =>
      _read(await _file(computer, session));

  @override
  Future<ConversationRecord> update(String computer, String session,
      ConversationRecord Function(ConversationRecord) change) async {
    final file = await _file(computer, session);
    final predecessor = _writers[file.path];
    final complete = Completer<void>();
    _writers[file.path] = complete.future;
    try {
      if (predecessor != null) await predecessor;
      await file.parent.create(recursive: true);
      // The in-isolate queue also covers multiple store instances. Lock a
      // separate file so replacing the record does not replace the lock.
      final lock = await File('${file.path}.lock').open(mode: FileMode.append);
      try {
        await lock.lock(FileLock.blockingExclusive);
        final current = await _read(file);
        final next = change(current);
        if (!identical(current, next)) {
          final temp = File('${file.path}.${const Uuid().v4()}.tmp');
          try {
            await temp.writeAsString(jsonEncode(next.toJson()), flush: true);
            await temp.rename(file.path);
          } finally {
            if (await temp.exists()) await temp.delete();
          }
        }
        return next;
      } finally {
        await lock.close();
      }
    } finally {
      complete.complete();
      if (identical(_writers[file.path], complete.future)) {
        _writers.remove(file.path);
      }
    }
  }
}
