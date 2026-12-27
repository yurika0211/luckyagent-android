import 'dart:async';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:luckyagent_standalone/src/gateway.dart';
import 'package:luckyagent_standalone/src/models.dart';
import 'package:luckyagent_standalone/src/open_ui.dart';

import 'support/delivery_fixture.dart';

Gateway _gateway(int port, {bool bearer = false}) {
  final gateway = Gateway(Computer(
    id: 'fixture',
    address: Uri.parse('http://127.0.0.1:$port/agent'),
    key: 'fixture-key',
    bearer: bearer,
  ));
  addTearDown(gateway.close);
  return gateway;
}

DeliveryMedia? _bind(Gateway gateway, List<Message> messages) =>
    projectOpenUi(messages, gateway)[messages.last]?.media;

Future<HttpServer> _server() async {
  final server = await HttpServer.bind(InternetAddress.loopbackIPv4, 0);
  addTearDown(() => server.close(force: true));
  return server;
}

void main() {
  test(
      'requires completed file_send in this turn and matching delivery metadata',
      () {
    final gateway = _gateway(1);
    final media = _bind(gateway, deliveryTranscript())!;
    expect(media.kind, 'video');
    final promoted = deliveryTranscript();
    promoted[3] = Message.fromJson({
      'role': 'assistant',
      'attachments': [videoFile],
    }, 3);
    expect(_bind(gateway, promoted)?.kind, 'video');
    final paired = deliveryTranscript();
    paired[1] = Message.fromJson({
      'role': 'assistant',
      'tool_calls': [
        ...paired[1].toolCalls,
        {'name': 'file_send', 'id': 'receipt'},
      ],
    }, 1);
    paired[2] = Message.fromJson({
      'role': 'tool',
      'tool_call_id': 'receipt',
      'status': 'ok',
      'attachments': [videoFile],
    }, 2);
    expect(_bind(gateway, paired)?.kind, 'video');
    expect(() => _gateway(2).openDelivery(media),
        throwsA(isA<GatewayException>()));
    for (final rows in [
      deliveryTranscript(tool: 'other'),
      deliveryTranscript(interrupted: true),
      deliveryTranscript(success: false),
      for (final fields in [
        {'status': 'error'},
        {'content': 'Error: rejected'},
        {'tool_call_id': 'other-tool'},
      ])
        deliveryTranscript()
          ..[2] = Message.fromJson({
            'role': 'tool',
            'name': 'file_send',
            ...fields,
            'attachments': [videoFile],
          }, 2),
      deliveryTranscript(enabled: false),
      deliveryTranscript(state: {...initial, 'preview_kind': 'audio'}),
      deliveryTranscript(state: {...initial, 'file_size': 0}),
      deliveryTranscript(state: {...initial, 'file_size': 7}),
      deliveryTranscript(state: {...initial, 'file_url': artifact}),
      deliveryTranscript(file: {...videoFile, 'mime_type': 'text/html'}),
      deliveryTranscript(file: {...videoFile, 'file_id': 'wrong'}),
      deliveryTranscript(
          file: {...videoFile, 'file_path': '../$deliveryId.mp4'}),
      for (final path in [
        'file:///a.mp4',
        'content://a',
        'https://example.invalid$artifact',
        'http://127.0.0.1:2$artifact',
        '$artifact&path=bad',
        '$artifact%2F..%2Fclip.mp4',
        '$artifact.m3u8',
      ])
        deliveryTranscript(file: {...videoFile, 'file_url': path}),
      deliveryTranscript()..insert(3, Message.fromJson({'role': 'user'}, 3)),
    ]) {
      expect(_bind(gateway, rows), isNull);
    }
    for (final (mime, kind, ext, size, accepted) in [
      ('audio/wav', 'audio', 'wav', 8, true),
      ('audio/mpeg', 'audio', 'mp3', 8, true),
      ('image/png', 'image', 'png', 8, true),
      ('image/png', 'image', 'png', 13 * 1024 * 1024, false),
      ('image/svg+xml', 'image', 'svg', 8, false),
      ('video/mp4', 'video', 'webm', 8, false),
    ]) {
      final fields = {'mime_type': mime, 'file_size': size};
      final media = _bind(
          gateway,
          deliveryTranscript(
            file: {
              ...videoFile,
              ...fields,
              'file_url': artifact.replaceAll('.mp4', '.$ext')
            },
            state: {...initial, ...fields, 'preview_kind': kind},
          ));
      expect(media != null, accepted);
    }
  });

  test('authenticated exact ranges use the paired prefix and cannot redirect',
      () async {
    final server = await _server();
    final gateway = _gateway(server.port, bearer: true);
    final media = _bind(gateway, deliveryTranscript())!;
    var calls = 0;
    server.listen((request) async {
      expect(request.uri.path, '/agent/api/v1/artifacts');
      expect(request.uri.queryParameters,
          {'path': 'workspace/deliverables/$deliveryId.mp4'});
      expect(request.headers.value('authorization'), 'Bearer fixture-key');
      expect(request.headers.value('x-api-key'), isNull);
      expect(request.headers.value('accept-encoding'), 'identity');
      expect(request.headers.value('range'), 'bytes=4-7');
      final response = request.response;
      response.statusCode = 206;
      response.headers.set('Content-Type', 'video/mp4; charset=binary');
      response.headers.set('Content-Range', 'bytes 4-7/8');
      switch (calls++) {
        case 1:
          response.statusCode = 302;
          response.headers.set('Location', '/untrusted');
        case 2:
          response.headers.set('Content-Range', 'bytes 4-7/9');
        case 3:
          response.statusCode = 200;
        case 4:
          response.headers.set('Content-Type', 'text/html');
        case 5:
          response.headers.set('Content-Encoding', 'gzip');
        case 6:
          response.statusCode = 403;
      }
      final body = calls == 8 ? 'bad' : 'test';
      response.contentLength = body.length;
      response.write(body);
      await response.close();
    });
    final reader = gateway.openDelivery(media);
    expect(await reader.read(4, 4), 'test'.codeUnits);
    reader.close();
    final failed = throwsA(isA<GatewayException>());
    await expectLater(reader.read(4, 4), failed);
    for (var i = 0; i < 7; i++) {
      await expectLater(gateway.openDelivery(media).read(4, 4), failed);
    }
    expect(calls, 8);
  });

  test('close cancels outstanding reads without affecting another connection',
      () async {
    final server = await _server();
    final gateway = _gateway(server.port);
    final other = _gateway(server.port);
    final started = Completer<void>();
    server.listen((request) async {
      expect(request.headers.value('x-api-key'), 'fixture-key');
      expect(request.headers.value('authorization'), isNull);
      if (!started.isCompleted) {
        started.complete();
        return;
      }
      final response = request.response;
      response.headers.set('Content-Type', 'video/mp4');
      response.contentLength = 8;
      response.write('01234567');
      await response.close();
    });
    final reader = gateway.openDelivery(_bind(gateway, deliveryTranscript())!);
    for (final (start, length) in [(-1, 1), (8, 1), (4, 5), (1, 0)]) {
      await expectLater(
          reader.read(start, length), throwsA(isA<GatewayException>()));
    }
    final pending =
        expectLater(reader.read(0, 8), throwsA(isA<GatewayException>()));
    await started.future;
    gateway.close();
    await pending.timeout(const Duration(seconds: 3));
    final second = other.openDelivery(_bind(other, deliveryTranscript())!);
    expect(await second.read(0, 8), '01234567'.codeUnits);
    second.close();
  });
}
