import 'dart:async';
import 'dart:convert';
import 'dart:io';

// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:luckyagent_standalone/src/client.dart';
import 'package:luckyagent_standalone/src/gateway.dart';
import 'package:luckyagent_standalone/src/models.dart';
import 'package:luckyagent_standalone/src/screens.dart';
import 'package:luckyagent_standalone/src/storage.dart';

import 'support/isolated_service.dart';

// Use real dart:io clients for the loopback transport instead of the widget
// binding's HTTP 400 stub. All addresses and credentials are synthetic.
class _LoopbackHttp extends HttpOverrides {}

class _Computers implements ComputerStore {
  @override
  Future<({List<Computer> computers, String? activeId})> read() async =>
      (computers: const <Computer>[], activeId: null);

  @override
  Future<void> write(List<Computer> computers, String? activeId) async {}
}

class _Peer {
  _Peer(this.server) {
    server.listen(_serve);
  }

  static Future<_Peer> open() async =>
      _Peer(await HttpServer.bind(InternetAddress.loopbackIPv4, 0));

  final HttpServer server;
  final calls = <String>[];
  final hold = <String, bool>{};
  final pending = <Socket>{};
  final sockets = <WebSocket>{};
  Completer<void>? release;
  int started = 0;
  int closed = 0;

  Computer computer([String id = 'A']) => Computer(
      id: id,
      address: Uri.parse('http://127.0.0.1:${server.port}'),
      key: 'fixture',
      bearer: false);

  Future<void> _serve(HttpRequest request) async {
    if (request.headers.value('x-api-key') != 'fixture') {
      request.response.statusCode = HttpStatus.forbidden;
      await request.response.close();
      return;
    }
    final path = request.uri.pathSegments.skip(2).join('/');
    final key = '${request.method} $path';
    calls.add(key);
    if (path == 'ws') {
      final socket = await WebSocketTransformer.upgrade(request);
      sockets.add(socket);
      socket.listen(socket.add, onDone: () => sockets.remove(socket));
      return;
    }
    await request.drain<void>();
    if (path == 'sessions' || path == 'memory') await release?.future;
    final body = hold.remove(key);
    if (body != null) {
      // Observe the remote close on the TCP socket, not just a discarded
      // result in the widget. No server-side timeout releases these calls.
      final socket = await request.response.detachSocket(writeHeaders: false);
      pending.add(socket);
      void done() {
        if (pending.remove(socket)) closed++;
        socket.destroy();
      }

      socket.listen((_) {}, onDone: done, onError: (Object _) => done());
      if (body) {
        socket.write('HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n'
            'Content-Length: 512\r\n\r\n{"partial":');
        await socket.flush();
      }
      started++;
      return;
    }
    request.response.headers.contentType = ContentType.json;
    request.response.write(jsonEncode(switch (path) {
      'sessions' => {'sessions': []},
      'config/schema' => {'fields': []},
      'plugins' => {
          'plugins': [
            {'name': 'demo', 'enabled': true}
          ]
        },
      'memory' => {
          'stats': {'total': 1}
        },
      'memory/recall' => {
          'results': [
            {'content': 'new result'}
          ]
        },
      _ => {},
    }));
    await request.response.close();
  }

  Future<void> dispose() async {
    for (final socket in pending.toList()) {
      socket.destroy();
    }
    for (final socket in sockets.toList()) {
      await socket.close();
    }
    await server.close(force: true);
  }
}

Future<void> _until(WidgetTester tester, bool Function() ready,
    {Duration limit = const Duration(seconds: 6)}) async {
  final watch = Stopwatch()..start();
  while (!ready()) {
    if (watch.elapsed >= limit) {
      fail('Loopback condition timed out after $limit');
    }
    await tester
        .runAsync(() => Future<void>.delayed(const Duration(milliseconds: 10)));
    await tester.pump(const Duration(milliseconds: 10));
  }
}

Future<void> _aborted(WidgetTester tester, _Peer peer, int count) async {
  await _until(tester, () => peer.closed == count,
      limit: const Duration(milliseconds: 1500));
  expect(tester.takeException(), isNull);
}

Future<(_Peer, Client)> _open(
    WidgetTester tester, String page, Map<String, bool> held) async {
  final peer = (await tester.runAsync(_Peer.open))!;
  peer.hold.addAll(held);
  final client = Client(_Computers(), MemoryConversations());
  addTearDown(() async {
    client.dispose();
    await peer.dispose();
  });
  await client.restore();
  expect(await client.select(peer.computer()), isTrue);
  final workspace = client.current!;
  await tester.pumpWidget(MaterialApp(
    home: SessionsScreen(workspace: workspace, onComputers: () {}),
  ));
  await _until(tester, () => !workspace.busy);
  expect(workspace.error, isNull);
  await tester.tap(find.byTooltip('管理电脑'));
  await tester.pumpAndSettle();
  await tester.tap(find.text(page));
  await tester.pump();
  await tester.pump(const Duration(milliseconds: 500));
  return (peer, client);
}

void main() {
  setUp(() {
    final previous = HttpOverrides.current;
    HttpOverrides.global = _LoopbackHttp();
    addTearDown(() => HttpOverrides.global = previous);
  });

  test('aborting a read preserves another call, pairing and a live socket',
      () async {
    final peer = await _Peer.open();
    final api = Gateway(peer.computer());
    final other = Gateway(peer.computer('B'));
    final release = peer.release = Completer<void>();
    final call = api.startManagement();
    final sibling = api.startManagement();
    addTearDown(() async {
      if (!release.isCompleted) release.complete();
      api.close();
      other.close();
      await peer.dispose();
    });
    final chat = await api.socket('chat');
    final echo = chat.first;
    peer.hold['GET plugins'] = true;
    final pending =
        expectLater(api.plugins(call: call), throwsA(isA<Exception>()));
    final verification = api.verify();
    final reading = api.memoryTotal(call: sibling);
    await Future.doWhile(() async {
      await Future<void>.delayed(const Duration(milliseconds: 5));
      return peer.started == 0 ||
          !peer.calls.contains('GET sessions') ||
          !peer.calls.contains('GET memory');
    }).timeout(const Duration(seconds: 5));
    call.close();
    await pending.timeout(const Duration(milliseconds: 1500));
    await expectLater(
        other.plugins(call: sibling), throwsA(isA<GatewayException>()));
    await expectLater(
        api.plugins(call: call), throwsA(isA<GatewayException>()));
    release.complete();
    expect(await reading, 1);
    await verification;
    chat.add('ping');
    expect(await echo.timeout(const Duration(seconds: 2)), 'ping');
    await chat.close();
    expect(peer.calls.where((key) => key == 'GET plugins'), hasLength(1));
    expect(peer.closed, 1);
  });

  testWidgets('configuration cancel closes waiting headers and a partial body',
      (tester) async {
    final (peer, _) = await _open(tester, '服务器配置', {
      'GET config/schema': false,
      'GET config': true,
    });
    await _until(tester, () => peer.started == 2);
    await tester.tap(find.byTooltip('取消读取'));
    await _aborted(tester, peer, 2);
    await tester.pumpAndSettle();
    expect(find.text('已取消读取'), findsOneWidget);
    await tester.tap(find.text('刷新'));
    await _until(tester, () => find.text('电脑未返回配置版本').evaluate().isNotEmpty);
    expect(peer.calls.where((key) => key == 'GET config'), hasLength(2));
    expect(peer.calls.where((key) => !key.startsWith('GET')), isEmpty);
  });

  testWidgets('leaving a config reload does not retry or fetch a new snapshot',
      (tester) async {
    final (peer, _) =
        await _open(tester, '服务器配置', {'POST config/reload': false});
    await _until(tester, () => find.text('电脑未返回配置版本').evaluate().isNotEmpty);
    await tester.tap(find.text('从文件重载'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('确认'));
    await _until(tester, () => peer.started == 1);
    await tester.pump(const Duration(milliseconds: 350));
    await tester.pageBack();
    await _aborted(tester, peer, 1);
    await tester.pumpAndSettle();
    expect(
        peer.calls.where((key) => key == 'POST config/reload'), hasLength(1));
    expect(peer.calls.where((key) => key == 'GET config'), hasLength(1));
    expect(peer.calls.where((key) => key == 'GET config/schema'), hasLength(1));
  });

  testWidgets('pop stops both memory reads and a replacement discards old work',
      (tester) async {
    final (peer, _) = await _open(tester, '记忆', {
      'GET memory': true,
      'GET memory/recall': false,
    });
    await tester.tap(find.byTooltip('召回'));
    await _until(tester, () => peer.started == 2);
    await tester.enterText(find.byType(TextField), 'replacement');
    await tester.tap(find.byTooltip('召回'));
    await _aborted(tester, peer, 2);
    await _until(tester, () => find.text('new result').evaluate().isNotEmpty);
    peer.hold.addAll({'GET memory': false, 'GET memory/recall': true});
    await tester.tap(find.byTooltip('刷新'));
    await _until(tester, () => peer.started == 4);
    await tester.pageBack();
    await _aborted(tester, peer, 4);
    await tester.pumpAndSettle();
    expect(find.byTooltip('管理电脑'), findsOneWidget);
    expect(peer.calls.where((key) => key == 'GET memory/recall'), hasLength(3));
  });

  for (final writing in [false, true]) {
    testWidgets(
        writing
            ? 'pop aborts a plugin write without retrying or refreshing afterward'
            : 'switching away and back interrupts plugin verification before POST',
        (tester) async {
      final (peer, client) = await _open(tester, '插件', {});
      final workspace = client.current!;
      await _until(tester, () => find.text('停用').evaluate().isNotEmpty);
      peer.hold[writing ? 'POST plugins/demo/disable' : 'GET plugins'] =
          writing;
      await tester.tap(find.text('停用'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('确认停用'));
      await _until(tester, () => peer.started == 1);
      await tester.pump(const Duration(milliseconds: 350));
      if (writing) {
        await tester.pageBack();
        await _aborted(tester, peer, 1);
      } else {
        final other = (await tester.runAsync(_Peer.open))!;
        addTearDown(other.dispose);
        expect(await client.select(other.computer('B')), isTrue);
        final second = client.current!;
        expect(await client.select(peer.computer()), isTrue);
        expect(client.current, same(workspace));
        await _aborted(tester, peer, 1);
        await _until(tester, () => !second.busy);
        expect(other.calls, ['GET sessions']);
      }
      await _until(tester, () => !workspace.busy);
      await tester.pumpAndSettle();
      if (!writing) {
        expect(find.text('电脑已切换，请返回会话列表'), findsOneWidget);
        expect(find.text('demo'), findsNothing);
      }
      expect(peer.calls.where((key) => key == 'GET plugins'), hasLength(2));
      expect(peer.calls.where((key) => key.startsWith('POST')),
          writing ? ['POST plugins/demo/disable'] : isEmpty);
    });
  }
}
