import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:luckyagent_standalone/src/gateway.dart';
import 'package:luckyagent_standalone/src/models.dart';

// Keep loopback transport tests separate from the widget binding's fake HTTP.
void main() {
  test(
      'gateway reads authenticated session metadata and rejects a foreign history',
      () async {
    final server = await HttpServer.bind(InternetAddress.loopbackIPv4, 0);
    final requests = <String>[];
    server.listen((request) async {
      requests.add('${request.method} ${request.uri.path}');
      final listing = request.uri.path == '/api/v1/sessions';
      if (request.headers.value('x-api-key') != 'synthetic' ||
          (!listing &&
              (request.uri.queryParameters['offset'] != '0' ||
                  request.uri.queryParameters['limit'] != '1'))) {
        request.response.statusCode = 403;
      }
      final row = {
        'id': requests.length == 3 ? 'other' : 'shared',
        if (requests.length == 4) 'session_id': 'foreign',
        'recap': listing ? '先前回顾' : '新回顾',
        'recap_updated_at': '2026-05-23T11:28:00Z',
      };
      request.response.headers.contentType = ContentType.json;
      request.response.write(jsonEncode(listing
          ? {
              'sessions': [row]
            }
          : row));
      await request.response.close();
    });
    final api = Gateway(Computer(
      id: 'fixture',
      address: Uri.parse('http://127.0.0.1:${server.port}'),
      key: 'synthetic',
      bearer: false,
    ));
    addTearDown(() async {
      api.close();
      await server.close(force: true);
    });
    final session = (await api.sessions()).single;
    expect(session.recap?.body, '先前回顾');
    final page = await api.history(session.id, limit: 1);
    expect(page.recap?.body, '新回顾');
    expect(page.recap?.updatedAt, DateTime.utc(2026, 5, 23, 11, 28));
    await expectLater(
        api.history(session.id, limit: 1), throwsA(isA<GatewayException>()));
    await expectLater(
        api.history(session.id, limit: 1), throwsA(isA<GatewayException>()));
    expect(requests, [
      'GET /api/v1/sessions',
      'GET /api/v1/sessions/shared',
      'GET /api/v1/sessions/shared',
      'GET /api/v1/sessions/shared',
    ]);
  });
}
