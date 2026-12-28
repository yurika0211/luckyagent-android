import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:luckyagent_standalone/src/gateway.dart';
import 'package:luckyagent_standalone/src/memory.dart';
import 'package:luckyagent_standalone/src/models.dart';

void main() {
  test(
      'recall prefers results, falls back to entries and rejects malformed lists',
      () {
    final alias = [
      {'content': '旧协议'}
    ];
    expect(
        MemoryEntry.fromResponse({'results': [], 'entries': alias})
            .single
            .content,
        '旧协议');
    expect(
        MemoryEntry.fromResponse({'entries': alias}).single.category, '默认分类');
    expect(MemoryEntry.fromResponse({'results': []}), isEmpty);
    expect(() => MemoryEntry.fromResponse({'results': 'unexpected'}),
        throwsA(isA<GatewayException>()));
  });

  test(
      'only authenticated GETs reach the loopback API, with the original base path and encoded query',
      () async {
    final server = await HttpServer.bind(InternetAddress.loopbackIPv4, 0);
    final calls = <String>[];
    final searches = <Map<String, String>>[];
    const query = '项目 + & ?#/分支';
    server.listen((request) async {
      final path = request.uri.path;
      final response = request.response;
      calls.add('${request.method} $path');
      response.headers.contentType = ContentType.json;
      if (request.headers.value('x-api-key') != 'fixture' &&
          request.headers.value('authorization') != 'Bearer fixture') {
        response.statusCode = 403;
        response.write('private error should not appear');
      } else if (path == '/base/api/v1/memory') {
        response.write(jsonEncode({
          'stats': {'total': 81},
          'count': 0
        }));
      } else if (path == '/base/api/v1/memory/recall') {
        searches.add(request.uri.queryParameters);
        if (request.uri.queryParameters['q'] == 'redirect') {
          await response.redirect(
              Uri.parse('http://127.0.0.1:${server.port}/unexpected'));
          return;
        }
        response.write(jsonEncode({
          'results': [
            {
              'id': 'entry1',
              'content': '合成结果',
              'category': '测试',
              'tier': 'long',
              'importance': 0.89,
              'tags': ['示例'],
              'state_key': 'phase',
              'state_value': 'ok',
            }
          ],
          'entries': [
            {'content': '备用数据'}
          ],
        }));
      } else {
        response.statusCode = 404;
      }
      await response.close();
    });

    Gateway connect(String key, {bool bearer = false}) => Gateway(Computer(
          id: 'fixture',
          address: Uri.parse('http://127.0.0.1:${server.port}/base'),
          key: key,
          bearer: bearer,
        ));
    final api = connect('fixture');
    final bearer = connect('fixture', bearer: true);
    final denied = connect('bad-key');
    addTearDown(() async {
      for (final gateway in [api, bearer, denied]) {
        gateway.close();
      }
      await server.close(force: true);
    });

    expect(await api.memoryTotal(), 81);
    final row = (await api.recallMemory('  $query  ')).single;
    expect(row.content, '合成结果');
    expect(row.tags, ['示例']);
    expect(row.importance, 0.89);
    expect(row.tier, 'long');
    expect(row.stateKey, 'phase');
    expect(row.stateValue, 'ok');
    await bearer.recallMemory('  ');
    await expectLater(
        api.recallMemory('redirect'), throwsA(isA<GatewayException>()));
    await expectLater(
        denied.recallMemory('hidden'),
        throwsA(isA<GatewayException>()
            .having((e) => e.message, 'safe message', '电脑拒绝了请求，请检查连接密钥和权限')));
    expect(searches, [
      {'q': query, 'limit': '50'},
      {'q': 'project', 'limit': '50'},
      {'q': 'redirect', 'limit': '50'},
    ]);
    expect(calls, [
      'GET /base/api/v1/memory',
      ...List.filled(4, 'GET /base/api/v1/memory/recall'),
    ]);
  });
}
