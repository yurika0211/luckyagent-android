import 'dart:convert';

import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:luckyagent_standalone/main.dart';
import 'package:luckyagent_standalone/src/client.dart';
import 'package:luckyagent_standalone/src/models.dart';
import 'package:luckyagent_standalone/src/pairing_code.dart';
import 'package:luckyagent_standalone/src/storage.dart';

class _MemoryComputers implements ComputerStore {
  @override
  Future<({List<Computer> computers, String? activeId})> read() async =>
      (computers: const <Computer>[], activeId: null);

  @override
  Future<void> write(List<Computer> computers, String? activeId) async {}
}

class _PairingClient extends Client {
  _PairingClient() : super(_MemoryComputers(), const FileConversationStore());

  ({String url, String token, bool bearer, String? name})? attempt;

  @override
  Future<bool> pair(String address, String key,
      {required bool bearer, String? name}) async {
    attempt = (url: address, token: key, bearer: bearer, name: name);
    return false;
  }
}

void main() {
  final now = DateTime.utc(2030, 1, 1);
  final sample = <String, Object?>{
    'v': 1,
    'url': 'https://unit.example:8443/lucky/',
    'token': 'qr-fixture-key',
    'expires_at': '2030-01-01T01:00:00+00:00',
    'ttl_hours': 1,
    'name': '合成配对电脑',
  };

  test('accepts lh qr v1, keeps the endpoint path, and checks expiry', () {
    final code = PairingCode.parse(jsonEncode(sample), now: now);
    expect(code.address.toString(), 'https://unit.example:8443/lucky');
    expect(code.token, 'qr-fixture-key');
    expect(code.name, '合成配对电脑');
    expect(code.expiredAt(now), isFalse);
    expect(code.expiredAt(now.add(const Duration(hours: 1))), isTrue);
  });

  test('rejects malformed, expired or unsafe data without exposing the key',
      () {
    final cases = [
      'not json qr-fixture-key',
      jsonEncode({...sample, 'v': 2}),
      jsonEncode({...sample, 'url': 'https://user@unit.example'}),
      jsonEncode({...sample, 'url': 'file:///device'}),
      jsonEncode({...sample, 'token': 'qr-fixture-key\nX-Test: inject'}),
      jsonEncode({...sample, 'expires_at': '2030-01-01T01:00:00'}),
      jsonEncode({...sample, 'expires_at': '2030-01-01T00:00:00Z'}),
    ];
    for (final raw in cases) {
      expect(
        () => PairingCode.parse(raw, now: now),
        throwsA(isA<FormatException>().having(
          (e) => e.toString(),
          'safe error',
          isNot(contains('qr-fixture-key')),
        )),
      );
    }
  });

  testWidgets('pairing entry previews the address before sending credentials',
      (tester) async {
    final client = _PairingClient();
    final messenger = tester.binding.defaultBinaryMessenger;
    messenger.setMockMethodCallHandler(SystemChannels.platform, (call) async {
      if (call.method != 'Clipboard.getData') return null;
      return {
        'text': jsonEncode({...sample, 'expires_at': null})
      };
    });
    addTearDown(() =>
        messenger.setMockMethodCallHandler(SystemChannels.platform, null));
    await tester.pumpWidget(StandaloneApp(client: client));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 350));
    await tester.ensureVisible(find.text('二维码配对'));
    await tester.tap(find.text('二维码配对'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 350));
    await tester.tap(find.text('从剪贴板读取配对码'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 350));
    expect(find.text('https://unit.example:8443/lucky'), findsOneWidget);
    expect(find.text('qr-fixture-key'), findsNothing);
    expect(client.attempt, isNull);
    await tester.tap(find.text('确认连接'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 350));
    expect(client.attempt, (
      url: 'https://unit.example:8443/lucky',
      token: 'qr-fixture-key',
      bearer: false,
      name: '合成配对电脑',
    ));
  });
}
