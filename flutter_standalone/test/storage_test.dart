import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:luckyagent_standalone/src/conversation.dart';
import 'package:luckyagent_standalone/src/gateway.dart';
import 'package:luckyagent_standalone/src/models.dart';
import 'package:luckyagent_standalone/src/storage.dart';

void main() {
  test('concurrent instances preserve a legacy outbox and the newest cursor',
      () async {
    final root =
        await Directory.systemTemp.createTemp('luckyagent-outbox-test-');
    addTearDown(() => root.delete(recursive: true));
    final first = FileConversationStore(directory: () async => root);
    final second = FileConversationStore(directory: () async => root);
    const computer = 'computer-one';
    const session = 'shared-session';

    final name = base64Url.encode(utf8.encode(jsonEncode([computer, session])));
    final file = File('${root.path}/conversations/$name.json');
    await file.parent.create();
    await file.writeAsString(jsonEncode({
      'cursor': 'legacy-cursor',
      'outbox': [
        {'id': 'old-stop', 'message': 'old message', 'state': 'cancelled'},
      ],
    }));
    await File('${file.path}.tmp').writeAsString('unfinished old write');

    final gateway = Gateway(Computer(
        id: computer,
        address: Uri.parse('http://127.0.0.1:1'),
        key: 'test-only',
        bearer: false));
    final left = Conversation(gateway, first, session);
    final right = Conversation(gateway, second, session);
    addTearDown(() {
      left.dispose();
      right.dispose();
      gateway.close();
    });

    await expectLater(
        first.update(computer, session, (_) => throw StateError('aborted')),
        throwsStateError);
    expect((await second.read(computer, session)).cursor, 'legacy-cursor');

    await Future.wait([
      for (var index = 0; index < 8; index++) ...[
        left.enqueue('left $index'),
        right.enqueue('right $index'),
      ],
      second.update(
          computer,
          session,
          (current) =>
              ConversationRecord(cursor: 'checkpoint', outbox: current.outbox)),
      second.update('computer-two', session,
          (_) => const ConversationRecord(cursor: 'other checkpoint')),
    ]);

    final reopened = await first.read(computer, session);
    expect(reopened.cursor, 'checkpoint');
    expect(reopened.outbox.first.state, SendState.cancelled);
    expect(reopened.outbox.map((item) => item.id).toSet(), hasLength(17));
    expect(
        reopened.outbox.skip(1).map((item) => item.message),
        unorderedEquals([
          for (var index = 0; index < 8; index++) ...[
            'left $index',
            'right $index'
          ],
        ]));
    expect(
        (await first.read('computer-two', session)).cursor, 'other checkpoint');
    expect((await first.read('computer-two', session)).outbox, isEmpty);
  });
}
