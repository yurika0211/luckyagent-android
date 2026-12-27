import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:luckyagent_standalone/src/conversation.dart';
import 'package:luckyagent_standalone/src/gateway.dart';
import 'package:luckyagent_standalone/src/models.dart';
import 'package:luckyagent_standalone/src/terminal_monitor.dart';

import 'support/isolated_service.dart';

const task = 'shell-12345678-1234-1234-1234-123456789abc';
const receipt = 'task_id=$task\nbackground terminal started';
const session = '本地 session&other=true';
const call = {
  'step_id': 's',
  'name': 'terminal',
  'args': '{"background":true}'
};
const result = {
  'step_id': 's',
  'name': 'terminal',
  'output': receipt,
  'success': true
};

List<Message> history(
        {Object args = '{"background":true}', Json overrides = const {}}) =>
    [
      Message.fromJson({
        'role': 'assistant',
        'tool_calls': [
          {'id': 's', 'name': 'terminal', 'arguments': args}
        ],
      }, 0),
      Message.fromJson({
        'role': 'tool',
        'name': 'terminal',
        'tool_call_id': 's',
        'content': receipt,
        'status': 'ok',
        ...overrides,
      }, 1),
    ];

Json page([Json fields = const {}]) => {
      'task_id': task,
      'offset': 2,
      'next_offset': 5,
      'chunk': '雪',
      'state': 'running',
      ...fields,
    };

Future<void> waitFor(bool Function() ready) async {
  final end = DateTime.now().add(const Duration(seconds: 6));
  while (!ready()) {
    if (DateTime.now().isAfter(end)) fail('Timed out awaiting local WS event');
    await Future<void>.delayed(const Duration(milliseconds: 15));
  }
}

void main() {
  test('only bound, successful background receipts create local cards', () {
    final monitors = TerminalMonitors();
    for (final invalid in [
      history(args: '{"background":false}'),
      history(args: '{}'),
      history(args: 'malformed'),
      history(overrides: {'name': 'other'}),
      history(overrides: {'status': 'timeout'}),
      history(overrides: {'status': 'error'}),
      history(overrides: {'content_truncated': true}),
      history(overrides: {'tool_call_id': 'other'}),
      history(overrides: {'content': 'prefix $receipt'}),
      history(overrides: {'content': receipt.replaceFirst(task, 'shell-1')}),
      [
        history().first,
        Message.fromJson({'role': 'user'}, 1),
        history().last
      ],
    ]) {
      monitors.projectHistory(invalid);
      expect(monitors.history, isEmpty);
    }
    monitors.observe('a', 'tool_call', call);
    monitors.observe('other', 'tool_result', result);
    monitors.observe('b', 'tool_call', call);
    monitors.observe('b', 'tool_result', {...result, 'success': false});
    expect(monitors.live, isEmpty);
    monitors.observe('b', 'tool', call);
    monitors.observe('b', 'tool_result', result);
    expect(monitors.live, [task]);
    monitors.remember(task, 29);
    monitors.projectHistory([
      ...history(args: {'background': 'yes'}),
      ...history()
    ]);
    expect(monitors.history.values, [task]);
    expect(monitors.live, isEmpty);
    expect(monitors.cursor(task), 29);
    expect((TerminalMonitors()..projectHistory(history())).cursor(task), 0);
  });

  test('enforces byte cursors, response scope, window size and status', () {
    TerminalOutput parse(Json fields) =>
        TerminalOutput.parse(page(fields), session, task, 2);
    for (final invalid in <Json>[
      {'session_id': 'other'},
      {'task_id': 'other'},
      {'offset': 1},
      {'offset': 4, 'next_offset': 3},
      {'next_offset': 2},
      {'next_offset': 3.5},
      {'next_offset': 8195},
      {'total_bytes': 4},
      {'chunk': null},
      {'chunk': 'x' * 8193},
      {'offset': 9007199254740992, 'next_offset': 9007199254740993},
    ]) {
      expect(() => parse(invalid), throwsA(isA<GatewayException>()));
    }
    final first =
        TerminalOutput.parse(page({'total_bytes': 6}), session, task, 0);
    expect(first.appendTo('', 0), '\n[早期日志已移除，跳过 2 字节]\n雪');
    expect(first.more, isTrue);
    expect(first.status, '运行中');
    expect(first.next, 5);
    final ended = parse({
      'state': 'exited',
      'exit_code': 0,
      'total_bytes': 5,
      'truncated': true
    });
    expect(ended.status, '已完成');
    expect(ended.refreshable, isFalse);
    expect(parse({'truncated': true}).more, isTrue);
    expect(parse({'state': 'exited', 'exit_code': 17}).status, '失败');
    expect(parse({'state': 'killed'}).status, '已取消');
    expect(parse({'state': 'exited'}).status, '状态未确认');
    final filler = 'x' * (3 * terminalPageSize - 2);
    final window = ended.appendTo('😀$filler', 2);
    expect(window.runes.first, 'x'.codeUnitAt(0));
    expect(window.length, lessThanOrEqualTo(3 * terminalPageSize));
  });

  test(
      'loopback chat binds output to the active run and rejects stale reads after reconnect',
      () async {
    final server = await HttpServer.bind(InternetAddress.loopbackIPv4, 0);
    final gateway = Gateway(Computer(
      id: 'isolated',
      address: Uri.parse('http://127.0.0.1:${server.port}/base'),
      key: 'fixture-key',
      bearer: true,
    ));
    final conversation = Conversation(gateway, MemoryConversations(), session);
    final sockets = <WebSocket>[];
    final reads = <Uri>[];
    final hold = Completer<void>();
    addTearDown(() async {
      if (!hold.isCompleted) hold.complete();
      conversation.dispose();
      gateway.close();
      for (final socket in sockets) {
        await socket.close();
      }
      await server.close(force: true);
    });
    server.listen((request) async {
      expect(request.headers.value('authorization'), 'Bearer fixture-key');
      expect(request.method, 'GET');
      final uri = request.uri;
      if (uri.path.endsWith('/ws')) {
        expect(uri.queryParameters['session'], session);
        final socket = await WebSocketTransformer.upgrade(request);
        sockets.add(socket);
        socket.listen((raw) {
          final frame = object(jsonDecode(raw as String));
          void send(String type, Json data,
              {String scope = session, String run = 'active'}) {
            socket.add(jsonEncode({
              'type': type,
              'parent_id': frame['id'],
              'session_id': scope,
              'run_id': run,
              'data': data,
            }));
          }

          if (frame['type'] == 'reconnect') {
            send('status', {'state': 'connected', 'message': 'reconnected'});
          } else if (frame['type'] == 'chat') {
            send('status', {'state': 'running'});
            send('tool_call', call);
            send('tool_result', result, scope: 'other');
            send('tool_result', result, run: 'other');
            send('stream_chunk', {'content': 'running'});
          }
        });
        return;
      }
      Json response = {'messages': [], 'runs': [], 'approvals': []};
      if (uri.path.contains('/terminal/')) {
        expect(uri.path, '/base/api/v1/terminal/tasks/$task/output');
        reads.add(uri);
        if (reads.length == 2) await hold.future;
        response = reads.length == 1
            ? page()
            : page({
                'offset': 5,
                'next_offset': 6,
                'chunk': '!',
                'session_id': session
              });
        if (reads.length == 4) response['chunk'] = 'X' * 70000;
      }
      request.response.headers.contentType = ContentType.json;
      request.response.write(jsonEncode(response));
      await request.response.close();
    });
    conversation.enable();
    await conversation.enqueue('isolated');
    await waitFor(() => conversation.partial == 'running');
    expect(conversation.terminals.live, isEmpty);
    await expectLater(
        conversation.readTerminal(task, 0), throwsA(isA<GatewayException>()));
    sockets.first.add(jsonEncode({
      'type': 'tool_result',
      'run_id': 'active',
      'session_id': session,
      'data': result,
    }));
    await waitFor(() => conversation.terminals.live.isNotEmpty);
    expect(reads, isEmpty);
    final first = await conversation.readTerminal(task, 0);
    expect(reads.single.queryParameters,
        {'session_id': session, 'offset': '0', 'limit': '8192'});
    conversation.terminals.remember(task, first.next);
    final pending = conversation.readTerminal(task, first.next);
    await waitFor(() => reads.length == 2);
    await conversation.reconnect();
    await waitFor(() => conversation.link == LinkState.online);
    hold.complete();
    await expectLater(pending, throwsA(isA<GatewayException>()));
    expect(conversation.terminals.cursor(task), 5);
    expect(reads, hasLength(2));
    final resumed = await conversation.readTerminal(
        task, conversation.terminals.cursor(task));
    expect(reads.last.queryParameters['offset'], '5');
    expect(resumed.next, 6);
    await expectLater(
        gateway.terminalOutput(session, task, 5),
        throwsA(isA<GatewayException>()
            .having((e) => e.message, 'message', '响应超过读取上限')));
    await expectLater(gateway.terminalOutput(session, '../x', 0),
        throwsA(isA<GatewayException>()));
    expect(reads, hasLength(4));
  });
}
