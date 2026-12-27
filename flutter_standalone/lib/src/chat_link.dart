import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';
import 'dart:ui' as ui;

import 'package:html/parser.dart' as html;

final _hostLabel = RegExp(r'^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$');
final _numeric = RegExp(r'^[0-9]+$');
final _fence = RegExp(r'^[ \t]{0,3}(\x60{3,}|~{3,})');
final _inlineCode = RegExp(r'\x60+[^\x60\r\n]*\x60+');
final _linkedImage = RegExp(r'!\[[^\]\n]*\]\([^\n)]*\)');
final _hiddenHtml = RegExp(
  r'<(code|pre|script|style)\b[^>]*>.*?</\1\s*>|<(img|audio|video|source)\b[^>]*>',
  caseSensitive: false,
  dotAll: true,
);
final _links = RegExp(
  r'''https://[^\s<>"'，。！？；、（）【】]+''',
  caseSensitive: false,
);
final _punctuation = RegExp(r'[.,;!?)\]}\x60]+$');

Uri? chatLink(String input) {
  final raw = input.trim();
  if (raw.length > 2048 ||
      !raw.toLowerCase().startsWith('https://') ||
      RegExp(r'[\x00-\x20\x7f\\]').hasMatch(raw) ||
      raw.substring(8).split(RegExp(r'[/#?]')).first.contains('@')) {
    return null;
  }
  final uri = Uri.tryParse(raw);
  if (uri == null || uri.port != 443 || uri.userInfo.isNotEmpty) return null;
  final labels = uri.host.split('.');
  if (uri.host.length > 253 ||
      labels.length < 2 ||
      labels.any((label) => !_hostLabel.hasMatch(label)) ||
      _numeric.hasMatch(labels.last) ||
      const {
        'local',
        'internal',
        'localhost',
        'lan',
        'home',
        'arpa',
        'onion',
      }.contains(labels.last)) {
    return null;
  }
  return uri;
}

List<Uri> chatLinks(String body) {
  if (!body.toLowerCase().contains('https://')) return const [];
  final prefix = body.length <= 16384 ? body : body.substring(0, 16384);
  final result = <Uri, Uri>{};
  String? fence;
  for (final line in const LineSplitter().convert(
    prefix.replaceAll(_hiddenHtml, ''),
  )) {
    final marker = _fence.firstMatch(line);
    if (marker != null) {
      final opening = marker[1]!;
      if (fence == null) {
        fence = opening;
      } else if (opening[0] == fence[0] &&
          opening.length >= fence.length &&
          line.substring(marker.end).trim().isEmpty) {
        fence = null;
      }
      continue;
    }
    if (fence != null || line.startsWith('    ') || line.startsWith('\t')) {
      continue;
    }
    final visible =
        line.replaceAll(_inlineCode, '').replaceAll(_linkedImage, '');
    for (final value in _links.allMatches(visible)) {
      final uri = chatLink(value[0]!.replaceFirst(_punctuation, ''));
      if (uri != null) result.putIfAbsent(uri.removeFragment(), () => uri);
      if (result.length == 3) return result.values.toList(growable: false);
    }
  }
  return result.values.toList(growable: false);
}

String? chatVideoProvider(Uri uri) {
  if (const {
        'www.bilibili.com',
        'm.bilibili.com',
        'bilibili.com',
      }.contains(uri.host) &&
      RegExp(r'^/video/(BV[A-Za-z0-9]{10}|av[0-9]+)/?$').hasMatch(uri.path)) {
    return '哔哩哔哩';
  }
  final videoId = RegExp(r'^[A-Za-z0-9_-]{11}$');
  if ((uri.host == 'youtu.be' &&
          uri.pathSegments.length == 1 &&
          videoId.hasMatch(uri.pathSegments.single)) ||
      (const {
            'www.youtube.com',
            'youtube.com',
            'm.youtube.com',
          }.contains(uri.host) &&
          uri.path == '/watch' &&
          videoId.hasMatch(uri.queryParameters['v'] ?? ''))) {
    return 'YouTube';
  }
  return null;
}

bool publicChatAddress(InternetAddress ip) {
  final bytes = ip.rawAddress;
  final [a, b, c, d, ...] = bytes;
  if (ip.type == InternetAddressType.IPv6) {
    return a >= 0x20 &&
        a <= 0x3f &&
        !(a == 0x20 &&
            (b == 2 || b == 1 && (c < 2 || c == 0x0d && d == 0xb8))) &&
        !(a == 0x3f && b == 0xff);
  }
  return a >= 1 &&
      a <= 223 &&
      a != 10 &&
      a != 127 &&
      !(a == 100 && b >= 64 && b <= 127) &&
      !(a == 169 && b == 254) &&
      !(a == 172 && b >= 16 && b <= 31) &&
      !(a == 192 && (b == 0 || b == 168 || b == 88 && c == 99)) &&
      !(a == 198 && (b == 18 || b == 19 || b == 51 && c == 100)) &&
      !(a == 203 && b == 0 && c == 113);
}

class ChatLinkDetails {
  const ChatLinkDetails(this.title, this.description, {this.cover, this.image});

  final String title;
  final String description;
  final Uri? cover;
  final Uint8List? image;

  static ChatLinkDetails? parse(Uri page, String source) {
    final doc = html.parse(source);
    String? meta(String name) => doc
        .querySelector('meta[property="$name"],meta[name="$name"]')
        ?.attributes['content'];

    String clean(String? value, int limit) => String.fromCharCodes(
          (value ?? '')
              .replaceAll(
                RegExp(r'[\x00-\x1f\u007f\u202a-\u202e\u2066-\u2069]'),
                ' ',
              )
              .trim()
              .runes
              .take(limit),
        );
    final heading = clean(meta('og:title'), 160);
    final title = heading.isEmpty
        ? clean(doc.querySelector('title')?.text, 160)
        : heading;
    if (title.isEmpty) return null;
    final caption = clean(meta('og:description'), 240);
    final description =
        caption.isEmpty ? clean(meta('description'), 240) : caption;
    final hostnames = switch (chatVideoProvider(page)) {
      'YouTube' => const {'i.ytimg.com'},
      '哔哩哔哩' => const {'i0.hdslb.com', 'i1.hdslb.com', 'i2.hdslb.com'},
      _ => const <String>{},
    };
    final candidate = Uri.tryParse(meta('og:image')?.trim() ?? '');
    final cover = candidate == null
        ? null
        : chatLink(page.resolveUri(candidate).toString());
    return ChatLinkDetails(
      title,
      description,
      cover: cover != null && hostnames.contains(cover.host) ? cover : null,
    );
  }
}

Future<ChatLinkDetails?> loadChatLink(Uri page) async {
  final bytes = await _readPublicPage(page, image: false);
  if (bytes == null) return null;
  final details = ChatLinkDetails.parse(
    page,
    utf8.decode(bytes, allowMalformed: true),
  );
  final cover = details?.cover;
  if (cover == null || details == null) return details;
  final image = await _readPublicPage(cover, image: true);
  if (image == null || !await _boundedImage(image)) return details;
  return ChatLinkDetails(
    details.title,
    details.description,
    cover: cover,
    image: image,
  );
}

Future<bool> _boundedImage(Uint8List contents) async {
  final buffer = await ui.ImmutableBuffer.fromUint8List(contents);
  try {
    final descriptor = await ui.ImageDescriptor.encoded(buffer);
    try {
      return descriptor.width <= 4096 && descriptor.height <= 4096;
    } finally {
      descriptor.dispose();
    }
  } catch (_) {
    return false;
  } finally {
    buffer.dispose();
  }
}

Future<Uint8List?> _readPublicPage(Uri page, {required bool image}) async {
  if (chatLink(page.toString()) != page) return null;
  final client = HttpClient()..connectionTimeout = const Duration(seconds: 4);
  var closed = false;
  client.findProxy = (_) => 'DIRECT';
  client.connectionFactory = (uri, proxyHost, proxyPort) async {
    final addresses = await InternetAddress.lookup(uri.host);
    if (closed || addresses.isEmpty || !addresses.every(publicChatAddress)) {
      throw const SocketException('Unavailable public link destination');
    }
    // Pin the dialed address to the validated lookup. HttpClient still uses
    // the original HTTPS hostname for TLS.
    return Socket.startConnect(addresses.first, uri.port);
  };
  final accepted = image
      ? const {'image/jpeg', 'image/png', 'image/webp'}
      : const {'text/html', 'application/xhtml+xml'};
  final limit = image ? 1024 * 1024 : 128 * 1024;
  try {
    return await (() async {
      final request = await client.getUrl(page.removeFragment());
      request.followRedirects = false;
      request.headers.set(HttpHeaders.acceptHeader, accepted.join(','));
      final response = await request.close();
      if (response.statusCode != HttpStatus.ok ||
          !accepted.contains(response.headers.contentType?.mimeType) ||
          image && response.contentLength > limit) {
        return null;
      }
      final contents = BytesBuilder(copy: false);
      await for (final chunk in response) {
        final space = limit - contents.length;
        if (chunk.length > space) {
          if (image) return null;
          contents.add(
            Uint8List.sublistView(Uint8List.fromList(chunk), 0, space),
          );
          break;
        }
        contents.add(chunk);
      }
      return contents.takeBytes();
    })()
        .timeout(const Duration(seconds: 6));
  } on Exception {
    return null;
  } finally {
    closed = true;
    client.close(force: true);
  }
}
