import 'dart:async';
import 'dart:io';

// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:luckyagent_standalone/src/chat_link.dart';
import 'package:luckyagent_standalone/src/chat_link_cards.dart';

void main() {
  test('restricts preview links and actual dial addresses to public HTTPS', () {
    expect(
      chatLink('https://docs.example.org/page#part')?.host,
      'docs.example.org',
    );
    for (final input in [
      'http://docs.example.org/',
      'https://docs.example.org:8443/',
      'https://@docs.example.org/',
      'https://a:b@docs.example.org/',
      'https://127.0.0.1/',
      'https://[::1]/',
      'https://intranet.local/',
      'https://docs.example.org\\bad/',
    ]) {
      expect(chatLink(input), isNull, reason: input);
    }
    expect(publicChatAddress(InternetAddress('1.1.1.1')), isTrue);
    expect(publicChatAddress(InternetAddress('2606:4700::1111')), isTrue);
    for (final ip in [
      '10.0.0.1',
      '127.0.0.1',
      '100.64.0.1',
      '169.254.1.1',
      '192.168.1.1',
      '203.0.113.1',
      '::ffff:127.0.0.1',
      'fc00::1',
      'fe80::1',
      '2001:db8::1',
    ]) {
      expect(publicChatAddress(InternetAddress(ip)), isFalse, reason: ip);
    }
  });

  test(
    'collects three visible links and excludes code, images and duplicates',
    () {
      final source = [
        '~~~text',
        'https://code.example.org/',
        '~~~',
        '`https://inline.example.org/`',
        '![hidden](https://image.example.org/p.png)',
        '<pre>https://html.example.org/</pre>',
        '[文档](https://docs.example.org/p#first)',
        'https://docs.example.org/p#second。',
        'https://youtu.be/AbcD_ef1234',
        'https://www.bilibili.com/video/BV1ABcdEF234',
        'https://extra.example.org/',
      ].join('\n');
      final links = chatLinks(source);
      expect(links.map((link) => link.host), [
        'docs.example.org',
        'youtu.be',
        'www.bilibili.com',
      ]);
      expect(links.first.fragment, 'first');
      expect(chatVideoProvider(links[1]), 'YouTube');
      expect(chatVideoProvider(links[2]), '哔哩哔哩');
    },
  );

  test('uses public metadata and only allows known video image origins', () {
    final page = Uri.parse('https://www.youtube.com/watch?v=AbcD_ef1234');
    const metadata =
        '<title>Fallback</title>'
        '<meta property="og:title" content="真实标题">'
        '<meta name="description" content="普通说明">';
    final entry = ChatLinkDetails.parse(
      page,
      '$metadata<meta property="og:image" content="https://i.ytimg.com/image.jpg">',
    );
    expect(entry?.title, '真实标题');
    expect(entry?.description, '普通说明');
    expect(entry?.cover?.host, 'i.ytimg.com');
    expect(
      ChatLinkDetails.parse(
        page,
        '$metadata<meta property="og:image" content="https://i.ytimg.com.example.org/image.jpg">',
      )?.cover,
      isNull,
    );
  });

  testWidgets('loads metadata only after an explicit action', (tester) async {
    final promise = Completer<ChatLinkDetails?>();
    var requests = 0;
    final link = Uri.parse('https://docs.example.org/');
    await tester.pumpWidget(
      MaterialApp(
        home: Scaffold(
          body: ChatLinkCard(
            link,
            load: (target) {
              expect(target, link);
              requests++;
              return promise.future;
            },
          ),
        ),
      ),
    );
    expect(requests, 0);
    expect(find.text('docs.example.org'), findsOneWidget);
    await tester.tap(find.text('加载预览'));
    await tester.pump();
    expect(requests, 1);
    promise.complete(const ChatLinkDetails('合成页面', '合成说明'));
    await tester.pump();
    expect(find.text('合成页面'), findsOneWidget);
    expect(find.text('加载预览'), findsNothing);
  });
}
