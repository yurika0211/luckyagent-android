import 'dart:convert';
import 'dart:io';

// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:luckyagent_standalone/main.dart';
import 'package:luckyagent_standalone/src/client.dart';
import 'package:luckyagent_standalone/src/conversation.dart';
import 'package:luckyagent_standalone/src/gateway.dart';
import 'package:luckyagent_standalone/src/legacy_recovery.dart';
import 'package:luckyagent_standalone/src/models.dart';
import 'package:luckyagent_standalone/src/storage.dart';

import 'support/isolated_service.dart';

class _Computers implements ComputerStore {
  List<Computer> computers = [];
  String? active;
  int writes = 0;

  @override
  Future<({List<Computer> computers, String? activeId})> read() async =>
      (computers: computers, activeId: active);

  @override
  Future<void> write(List<Computer> computers, String? activeId) async {
    writes++;
    this.computers = computers;
    active = activeId;
  }
}

class _FixtureSource implements LegacySource {
  const _FixtureSource(this.encoded);
  final String encoded;
  @override
  Future<bool> available() async => true;
  @override
  Future<String> snapshot() async => encoded;
}

class _InterruptedArchive extends LegacyArchiveStore {
  _InterruptedArchive(Directory root) : super(directory: () async => root);
  bool interrupt = true;
  @override
  Future<void> write(Json value) async {
    if (interrupt) {
      interrupt = false;
      throw const FileSystemException('synthetic disk interruption');
    }
    await super.write(value);
  }
}

class _MemoryArchive extends LegacyArchiveStore {
  Json? value;
  @override
  Future<Json?> read() async => value;
  @override
  Future<void> write(Json value) async {
    this.value = value;
  }
}

Json localSession() => {
      'id': 'legacy-local',
      'title': '旧版手机独立会话',
      'messages': [
        {'role': 'user', 'content': '合成第一条'},
        {'role': 'assistant', 'content': '合成第二条'},
      ],
    };

void main() {
  test('retries an interrupted import without mixing identical session IDs',
      () async {
    final service = await IsolatedService.open();
    final credentials = _Computers();
    final conversations = MemoryConversations();
    final client = Client(credentials, conversations);
    final root = await Directory.systemTemp.createTemp('luckyagent-legacy-');
    final archive = _InterruptedArchive(root);
    addTearDown(() async {
      client.dispose();
      await service.close();
      await root.delete(recursive: true);
    });
    await client.restore();
    Json scope(String id, String key, String draft) => {
          'id': id,
          'name': id,
          'address': service.address.toString(),
          'key': key,
          'bearer': false,
          'drafts': [
            {'session': 'shared', 'text': draft}
          ],
          'sessions': [],
          'outbox': [
            {
              'session': 'shared',
              'id': 'old-$id',
              'status': 'queued',
              'message': 'fixture pending',
              'attachments': []
            },
          ],
        };
    final encoded = jsonEncode({
      'version': 1,
      'active': 'old-a',
      'theme': 'dark',
      'scopes': [
        scope('old-a', service.key, '甲电脑草稿'),
        scope('old-b', 'fixture-second-account-key', '乙电脑草稿'),
      ],
      'local': [localSession()],
      'localDrafts': [
        {'session': 'shared', 'text': '独立模型私有草稿'}
      ],
      'unassigned': [
        {'session': 'shared', 'text': '归属未确认的旧草稿'}
      ],
    });
    final source = _FixtureSource(encoded);
    final recovery = LegacyRecovery(source, archive);
    addTearDown(recovery.dispose);
    await recovery.start();

    expect(
        await recovery.restore((await recovery.preview())!, client), isFalse);
    expect(await archive.read(), isNull);
    expect(credentials.writes, 1);
    final recoveredIds = credentials.computers.map((item) => item.id).toList();
    expect(await recovery.restore((await recovery.preview())!, client), isTrue);
    expect(await recovery.restore((await recovery.preview())!, client), isTrue);
    expect(credentials.writes, 1);
    expect(credentials.computers.map((item) => item.id), recoveredIds);
    expect(recovery.theme, 'dark');
    expect(recovery.localDrafts.single['text'], '独立模型私有草稿');
    expect(
        recovery
            .draftOptions(recoveredIds.first, 'shared')
            .map((d) => d['text']),
        ['甲电脑草稿', '归属未确认的旧草稿']);
    expect(
        recovery
            .draftOptions(recoveredIds.last, 'shared')
            .map((d) => d['text']),
        ['乙电脑草稿', '归属未确认的旧草稿']);

    final persisted = jsonEncode(await archive.read());
    expect(persisted, isNot(contains(service.key)));
    expect(persisted, isNot(contains('fixture-second-account-key')));
    expect(persisted, contains('old-old-a'));
    expect(persisted, contains('合成第二条'));
    expect(persisted, contains('独立模型私有草稿'));
    final api = Gateway(credentials.computers.first);
    final conversation = Conversation(api, conversations, 'shared');
    addTearDown(() {
      conversation.dispose();
      api.close();
    });
    await conversation.saveDraft('新版本已有草稿');
    expect(await conversation.recoverDraft('甲电脑草稿'), isFalse);
    expect(conversation.draft, '新版本已有草稿');
    expect(conversation.pending, isEmpty);
    expect(service.chatAttempts, isEmpty);
    await recovery.removeArchive();
    expect(await source.snapshot(), encoded);
    expect(await archive.read(), isNull);
    expect(credentials.computers.map((item) => item.id), recoveredIds);
  });

  testWidgets('direct-model drafts can only be inspected on the device',
      (tester) async {
    final recovery = LegacyRecovery(
      _FixtureSource(jsonEncode({
        'version': 1,
        'scopes': [],
        'localDrafts': [
          {'session': 'same-id', 'text': '仅限手机的合成草稿', 'quote': '合成引用'}
        ],
      })),
      _MemoryArchive(),
    );
    final client = Client(_Computers(), MemoryConversations());
    await tester.pumpWidget(StandaloneApp(client: client, recovery: recovery));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 400));
    await tester.tap(find.text('恢复旧版数据'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 400));
    await tester.tap(find.text('预览并恢复'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 400));
    expect(find.textContaining('1 份草稿'), findsOneWidget);
    await tester.tap(find.widgetWithText(FilledButton, '恢复'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 400));
    expect(recovery.draftOptions('any-computer', 'same-id'), isEmpty);
    expect(find.text('待认领草稿'), findsNothing);
    await tester.tap(find.text('手机独立模型草稿'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 400));
    await tester.tap(find.text('same-id'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 400));
    expect(find.text('仅限手机的合成草稿'), findsOneWidget);
    expect(find.text('合成引用'), findsOneWidget);
    expect(find.byTooltip('发送'), findsNothing);
    await tester.pumpWidget(const SizedBox.shrink());
  });

  testWidgets('cold entry restores and opens an old local conversation',
      (tester) async {
    final recovery = LegacyRecovery(
      _FixtureSource(jsonEncode({
        'version': 1,
        'theme': 'dark',
        'scopes': [],
        'unassigned': [],
        'local': [localSession()],
      })),
      _MemoryArchive(),
    );
    final client = Client(_Computers(), MemoryConversations());
    await tester.pumpWidget(StandaloneApp(client: client, recovery: recovery));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 350));
    await tester.tap(find.text('恢复旧版数据'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 350));
    await tester.tap(find.text('预览并恢复'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 350));
    await tester.tap(find.widgetWithText(FilledButton, '恢复'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 350));
    expect(find.text('旧版手机独立会话'), findsOneWidget);
    expect(tester.widget<MaterialApp>(find.byType(MaterialApp)).themeMode,
        ThemeMode.dark);
    await tester.tap(find.text('旧版手机独立会话'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 350));
    expect(find.text('合成第一条'), findsOneWidget);
    expect(find.text('合成第二条'), findsOneWidget);
    expect(tester.getTopLeft(find.text('合成第一条')).dy,
        lessThan(tester.getTopLeft(find.text('合成第二条')).dy));
    await tester.pumpWidget(const SizedBox.shrink());
  });
}
