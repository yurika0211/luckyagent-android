import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:luckyagent_standalone/src/conversation.dart';
import 'package:luckyagent_standalone/src/gateway.dart';
import 'package:luckyagent_standalone/src/models.dart';

import 'support/isolated_service.dart';

// Drive the real Conversation event reducer without starting any server.
class _Socket extends Stream<dynamic> implements WebSocket {
  final _events = StreamController<dynamic>();

  @override
  StreamSubscription<dynamic> listen(void Function(dynamic)? onData,
          {Function? onError, void Function()? onDone, bool? cancelOnError}) =>
      _events.stream.listen(onData,
          onError: onError, onDone: onDone, cancelOnError: cancelOnError);

  @override
  void add(dynamic raw) {
    final frame = object(jsonDecode(raw as String));
    if (frame['type'] == 'reconnect') {
      _events.add(
          '{"type":"status","data":{"state":"connected","message":"reconnected"}}');
    } else if (frame['type'] == 'chat') {
      _events.add(jsonEncode({
        'type': 'stream_end',
        'parent_id': frame['id'],
        'run_id': frame['id'],
        'data': {'full_response': '收到 same'},
      }));
    }
  }

  @override
  Future<void> close([int? code, String? reason]) => _events.close();

  @override
  dynamic noSuchMethod(Invocation invocation) => super.noSuchMethod(invocation);
}

class _History extends Gateway {
  _History()
      : super(Computer(
            id: 'peer',
            address: Uri.parse('http://127.0.0.1:1'),
            key: 'test',
            bearer: false));

  @override
  Future<WebSocket> socket(String session) async => _Socket();

  @override
  Future<List<Json>> activity(String session) async => [];

  @override
  Future<List<Approval>> approvals() async => [];

  List<Json> rows = [];
  bool counted = true;

  @override
  Future<HistoryPage> history(String session,
          {int offset = 0, int limit = 40, bool full = false}) async =>
      HistoryPage.fromJson({
        if (counted) 'message_count': rows.length,
        'messages': rows,
      }, offset: offset, limit: limit);
}

Future<void> _send(Conversation chat) async {
  final count = chat.finished.length;
  await chat.enqueue('same');
  final deadline = DateTime.now().add(const Duration(seconds: 5));
  while (chat.finished.length <= count || chat.historyBusy) {
    if (DateTime.now().isAfter(deadline)) {
      fail('Waiting for the socket reply');
    }
    await Future<void>.delayed(const Duration(milliseconds: 10));
  }
}

void main() {
  late _History api;
  late Conversation chat;
  const user = {'role': 'user', 'content': 'same'};
  const reply = {'role': 'assistant', 'content': '收到 same'};

  setUp(() {
    api = _History();
    chat = Conversation(api, MemoryConversations(), 'chat');
    addTearDown(() {
      chat.dispose();
      api.close();
    });
  });

  test(
      'only the final assistant in the identified turn retires the socket answer',
      () async {
    chat.enable();
    await _send(chat);
    final turn = chat.finished.single;
    final anchor = {...user, 'client_message_id': turn.request.id};
    for (final row in <Json>[
      {'role': 'assistant', 'content': ''},
      {...reply, 'streaming': true},
      {...reply, 'interrupted': true},
      {...reply, 'success': false},
      for (final state in [
        'interrupted',
        'streaming',
        'failed',
        'cancelled',
        'unknown'
      ])
        {...reply, 'status': state},
      {
        ...reply,
        'tool_calls': [
          {'name': 'read'}
        ]
      },
      {...reply, 'run_id': 'other'},
      {...reply, 'client_message_id': 'other'},
    ]) {
      api.rows = [anchor, row, user, reply];
      await chat.refresh();
      expect(chat.finished.single.answer, '收到 same');
      expect(chat.hasRecordedUserMessage(turn.request, baseline: turn.baseline),
          isTrue);
    }
    api.rows = [
      anchor,
      {...reply, 'content': 'reformatted by server', 'status': 'completed'}
    ];
    await chat.refresh();
    expect(chat.finished, isEmpty);
  });

  test(
      'an exact request wins over an earlier legacy turn with identical content',
      () async {
    chat.enable();
    await _send(chat);
    final turn = chat.finished.single;
    api.rows = [
      user,
      reply,
      {...user, 'client_message_id': turn.request.id}
    ];
    await chat.refresh();
    expect(chat.finished, hasLength(1));
    api.rows = [
      {...user, 'run_id': turn.request.targetRun},
      reply
    ];
    await chat.refresh();
    expect(chat.finished, isEmpty);
  });

  test(
      'legacy matching uses the exact ordinal and never consumes a later same-text turn',
      () async {
    chat.enable();
    await _send(chat);
    api.rows = [
      {...user, 'content': 'unrelated'},
      user,
      reply
    ];
    await chat.refresh();
    expect(chat.finished, hasLength(1));
    api.rows = [
      user,
      {...reply, 'content': 'stored rendering'}
    ];
    await chat.refresh();
    expect(chat.finished, isEmpty);
  });

  test(
      'a stale count cannot confirm two adjacent identical sends with one answer',
      () async {
    chat.enable();
    await _send(chat);
    await _send(chat);
    final last = chat.finished.last.request.id;
    api.rows = [user, reply];
    await chat.refresh();
    expect(chat.finished.single.request.id, last);
    api.rows = [
      user,
      reply,
      {...user, 'client_message_id': last},
      reply
    ];
    await chat.refresh();
    expect(chat.finished, isEmpty);
  });

  test('without a count or an ID the local answer is kept', () async {
    api.counted = false;
    chat.enable();
    await _send(chat);
    api.rows = [user, reply];
    await chat.refresh();
    expect(chat.finished, hasLength(1));
    api.rows = [
      {...user, 'client_message_id': chat.finished.single.request.id},
      reply
    ];
    await chat.refresh();
    expect(chat.finished, isEmpty);
  });
}
