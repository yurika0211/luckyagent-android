import 'dart:convert';
import 'dart:io';
import 'dart:isolate';
import 'dart:typed_data';
import 'dart:ui' as ui;

class PetInfo {
  const PetInfo(
      {required this.id,
      required this.displayName,
      required this.version,
      required this.license,
      required this.source,
      required this.icon});
  final String id, displayName, license, source;
  final int version;
  final Uint8List icon;
}

class PetAnimation {
  const PetAnimation(
      {required this.frames, required this.fps, required this.loop});
  final List<ui.Rect> frames;
  final int fps;
  final bool loop;
}

final class PetPack extends PetInfo {
  PetPack(
      {required super.id,
      required super.displayName,
      required super.version,
      required super.license,
      required super.source,
      required super.icon,
      required this.atlas,
      required this.animations,
      this.look = const [],
      this.neutral});
  final ui.Image atlas;
  final Map<String, PetAnimation> animations;
  final List<ui.Rect> look;
  final ui.Rect? neutral;
  PetAnimation animation(String name) =>
      animations[name] ?? animations['idle']!;
  void dispose() => atlas.dispose();

  // Only a validated preview can supply installation bytes.
  Uint8List? _archive;
  Uint8List? get archive => _archive;
}

void _require(bool condition, [String reason = '角色包格式无效']) {
  if (!condition) throw FormatException(reason);
}

class PetPackLoader {
  static const maxBytes = 8 * 1024 * 1024;
  static bool validId(String id) =>
      id.length <= 64 &&
      id != 'builtin' &&
      RegExp(r'^[a-z][a-z0-9_-]*(?:\.[a-z0-9_-]+)*$').hasMatch(id);

  // Parse and inflate off the UI isolate. Keep the original, immutable bytes
  // only until the preview is installed; active packs need just the atlas.
  Future<PetPack> loadBuiltin(Uint8List bytes) => _load(bytes, true, false);
  Future<PetPack> load(Uint8List bytes, {bool retainArchive = true}) =>
      _load(bytes, false, retainArchive);

  Future<PetPack> _load(
      Uint8List bytes, bool builtin, bool retainArchive) async {
    _require(bytes.length <= maxBytes, '角色包超过 8 MiB');
    final archive =
        retainArchive ? Uint8List.fromList(bytes).asUnmodifiableView() : bytes;
    final parsed = await Isolate.run(() => _parse(archive, builtin: builtin));
    final info = parsed.info;
    (await _decode(info.icon)).dispose();
    final image = await _decode(parsed.sheet);
    return PetPack(
        id: info.id,
        displayName: info.displayName,
        version: info.version,
        license: info.license,
        source: info.source,
        icon: info.icon,
        atlas: image,
        animations: parsed.animations,
        look: parsed.look,
        neutral: parsed.neutral)
      .._archive = retainArchive ? archive : null;
  }

  // Listing installed packs must not instantiate every atlas.
  Future<PetInfo> readInfo(Uint8List bytes) =>
      Isolate.run(() => _parse(bytes, metadataOnly: true).info);

  Future<ui.Image> _decode(Uint8List png) async {
    ui.Codec? codec;
    ui.Image? image;
    try {
      codec = await ui.instantiateImageCodec(png);
      _require(codec.frameCount == 1, '不支持动态 PNG');
      image = (await codec.getNextFrame()).image;
      final pixels = await image.toByteData(format: ui.ImageByteFormat.rawRgba);
      bool clear = false, visible = false;
      if (pixels != null) {
        for (int i = 3; i < pixels.lengthInBytes; i += 4) {
          final alpha = pixels.getUint8(i);
          clear = clear || alpha < 255;
          visible = visible || alpha > 0;
          if (clear && visible) break;
        }
      }
      _require(clear && visible, 'PNG 需要透明背景和可见像素');
      return image;
    } catch (e) {
      image?.dispose();
      if (e is FormatException) rethrow;
      throw const FormatException('无法解码 PNG');
    } finally {
      codec?.dispose();
    }
  }
}

typedef _Parsed = ({
  PetInfo info,
  Uint8List sheet,
  Map<String, PetAnimation> animations,
  List<ui.Rect> look,
  ui.Rect? neutral
});

const _actions = {
  'idle',
  'running',
  'running-left',
  'running-right',
  'jumping',
  'waving',
  'failed',
  'waiting',
  'review'
};

_Parsed _parse(Uint8List bytes,
    {bool metadataOnly = false, bool builtin = false}) {
  try {
    final files = _readZip(bytes, metadataOnly);
    final json = utf8.decode(files['manifest.json']!);
    _checkKeys(json);
    final m = jsonDecode(json) as Map<String, dynamic>;
    _require(m['schemaVersion'] is int && m['schemaVersion'] == 1, '不兼容的角色包版本');
    _require(
        const {
          'schemaVersion',
          'id',
          'displayName',
          'version',
          'license',
          'source',
          'atlas',
          'frames',
          'animations',
          'look',
          'neutral'
        }.containsAll(m.keys),
        '未知的角色包字段');
    String label(String key, int max) {
      final value = (m[key] as String).trim();
      _require(
          value.isNotEmpty &&
              value.length <= max &&
              !RegExp(r'[:/\\]|[\x00-\x1f\x7f\u202a-\u202e\u2066-\u2069]')
                  .hasMatch(value),
          '角色信息无效，请使用纯文本');
      return value;
    }

    final id = m['id'] as String;
    _require(
        builtin ? id == 'builtin' : PetPackLoader.validId(id), '角色 ID 无效或已保留');
    final version = m['version'] as int;
    _require(version > 0 && version <= 0x7fffffff, '角色版本无效');
    final icon = files['icon.png']!;
    _png(icon, icon: true);
    final info = PetInfo(
        id: id,
        version: version,
        displayName: label('displayName', 64),
        license: label('license', 256),
        source: label('source', 256),
        icon: icon);
    final size = m['atlas'] as Map;
    final w = size['width'] as int, h = size['height'] as int;
    _require(
        size.length == 2 &&
            w > 0 &&
            h > 0 &&
            w <= 4096 &&
            h <= 4096 &&
            w * h <= 4194304,
        '图集尺寸超限');
    final sheet = files['spritesheet.png'] ?? Uint8List(0);
    if (!metadataOnly) {
      _require(_png(sheet) == (w, h), '图集尺寸与清单不符');
    }
    final frames = m['frames'] as List;
    _require(frames.isNotEmpty && frames.length <= 256);
    final rects = frames.map((v) {
      final f = (v as List).cast<int>();
      _require(
          f.length == 4 &&
              f[0] >= 0 &&
              f[1] >= 0 &&
              f[2] > 0 &&
              f[3] > 0 &&
              f[2] <= w &&
              f[3] <= h &&
              f[0] <= w - f[2] &&
              f[1] <= h - f[3],
          '动画帧超出图集');
      return ui.Rect.fromLTWH(
          f[0].toDouble(), f[1].toDouble(), f[2].toDouble(), f[3].toDouble());
    }).toList();
    List<ui.Rect> sequence(dynamic value, int max) {
      final indices = (value as List).cast<int>();
      _require(indices.isNotEmpty && indices.length <= max, '帧数超限');
      return [for (final i in indices) rects[i]];
    }

    final animations = <String, PetAnimation>{};
    final actions = m['animations'] as Map<String, dynamic>;
    _require(actions.containsKey('idle') && _actions.containsAll(actions.keys),
        '需要 idle 动作且仅支持 v1 动作');
    for (final entry in actions.entries) {
      final action = entry.value as Map;
      final fps = action['fps'] as int;
      _require(action.length == 3 && fps > 0 && fps <= 12, '帧率必须为 1–12');
      animations[entry.key] = PetAnimation(
          frames: sequence(action['frames'], 256),
          fps: fps,
          loop: action['loop'] as bool);
    }
    return (
      info: info,
      sheet: sheet,
      animations: animations,
      look: m.containsKey('look') ? sequence(m['look'], 32) : <ui.Rect>[],
      neutral: m.containsKey('neutral') ? rects[m['neutral'] as int] : null
    );
  } on FormatException {
    rethrow;
  } catch (_) {
    throw const FormatException('角色包数据损坏或字段类型错误');
  }
}

// jsonDecode would silently accept duplicate keys, even escaped spellings.
void _checkKeys(String json) {
  final levels = <Set<String>>[];
  final tokens = RegExp(r'"(?:[^"\\]|\\.)*"\s*:?|[{}\[\]]');
  for (final match in tokens.allMatches(json)) {
    final token = match[0]!;
    if (token == '{' || token == '[') {
      _require(levels.length < 8);
      levels.add({});
    } else if (token == '}' || token == ']') {
      levels.removeLast();
    } else if (token.endsWith(':')) {
      final key = jsonDecode(token.substring(0, token.length - 1)) as String;
      _require(levels.last.add(key), '清单含重复字段');
    }
  }
}

(int, int) _png(Uint8List bytes, {bool icon = false}) {
  final data = ByteData.sublistView(bytes);
  _require(
      data.getUint32(0) == 0x89504e47 &&
          data.getUint32(4) == 0x0d0a1a0a &&
          data.getUint32(8) == 13 &&
          data.getUint32(12) == 0x49484452 &&
          bytes[24] == 8 &&
          bytes[25] == 6 &&
          bytes[26] == 0 &&
          bytes[27] == 0 &&
          bytes[28] == 0,
      '需要非交错 RGBA8 PNG');
  final w = data.getUint32(16), h = data.getUint32(20);
  final limit = icon ? 256 : 4096;
  _require(w > 0 && h > 0 && w <= limit && h <= limit && w * h <= 4194304,
      'PNG 尺寸超限');
  int p = 8;
  bool hasData = false;
  while (p + 12 <= bytes.length) {
    final size = data.getUint32(p);
    final end = p + 8 + size;
    _require(
        end + 4 <= bytes.length &&
            _crc(bytes, p + 4, end) == data.getUint32(end),
        'PNG 数据已损坏');
    final type = ascii.decoder.convert(bytes, p + 4, p + 8);
    if (type == 'IEND') {
      _require(hasData && size == 0 && end + 4 == bytes.length);
      return (w, h);
    }
    // No APNG, compressed metadata or embedded profiles.
    _require(
        p == 8 ||
            const {
              'IDAT',
              'sRGB',
              'gAMA',
              'cHRM',
              'pHYs',
              'sBIT',
              'tEXt',
              'tIME',
              'bKGD'
            }.contains(type),
        '不支持此 PNG 数据块');
    if (type == 'IDAT') hasData = true;
    p = end + 4;
  }
  throw const FormatException('PNG 数据不完整');
}

const _limits = {
  'manifest.json': 65536,
  'spritesheet.png': PetPackLoader.maxBytes,
  'icon.png': 524288
};

// Strict ZIP32 subset. Never join a ZIP name to a filesystem path. The local
// records must exactly tile [0, centralDirectory), including any descriptors.
Map<String, Uint8List> _readZip(Uint8List bytes, bool metadataOnly) {
  final data = ByteData.sublistView(bytes);
  int u16(int p) => data.getUint16(p, Endian.little);
  int u32(int p) => data.getUint32(p, Endian.little);
  final end = bytes.length - 22;
  _require(
      bytes.length <= PetPackLoader.maxBytes &&
          end >= 0 &&
          u32(end) == 0x06054b50 &&
          u32(end + 4) == 0 &&
          u16(end + 8) == 3 &&
          u16(end + 10) == 3 &&
          u16(end + 20) == 0,
      '需要包含三个文件的标准 ZIP');
  final central = u32(end + 16);
  _require(central + u32(end + 12) == end);
  final ranges = <int, int>{};
  final files = <String, Uint8List>{};
  int p = central;
  for (int i = 0; i < 3; i++) {
    _require(u32(p) == 0x02014b50 && u16(p + 34) == 0);
    final flags = u16(p + 8), method = u16(p + 10), crc = u32(p + 16);
    final compressed = u32(p + 20), size = u32(p + 24);
    final length = u16(p + 28), attrs = u32(p + 38), offset = u32(p + 42);
    final name = ascii.decoder.convert(bytes, p + 46, p + 46 + length);
    final limit = _limits[name];
    _require(limit != null && !files.containsKey(name), '文件名不合法或重复');
    final mode = (attrs >> 16) & 0xf000;
    _require(
        (mode == 0 || mode == 0x8000) && (attrs & 0x410) == 0, '禁止符号链接和目录');
    _require(
        (flags & ~0x80e) == 0 && (method == 0 || method == 8), '不支持加密或此压缩方式');
    _require(
        size > 0 &&
            size <= limit! &&
            compressed > 0 &&
            size <= compressed * 200 + 4096,
        '解压大小或压缩比超限');
    _require(u32(offset) == 0x04034b50 &&
        u16(offset + 6) == flags &&
        u16(offset + 8) == method &&
        u16(offset + 26) == length &&
        ascii.decoder.convert(bytes, offset + 30, offset + 30 + length) ==
            name);
    final start = offset + 30 + length + u16(offset + 28);
    int next = start + compressed;
    _require(next <= central);
    if (flags & 8 != 0) {
      if (u32(next) == 0x08074b50) next += 4;
      _require(u32(next) == crc &&
          u32(next + 4) == compressed &&
          u32(next + 8) == size);
      next += 12;
    } else {
      _require(u32(offset + 14) == crc &&
          u32(offset + 18) == compressed &&
          u32(offset + 22) == size);
    }
    ranges[offset] = next;
    if (!metadataOnly || name != 'spritesheet.png') {
      final input = Uint8List.sublistView(bytes, start, start + compressed);
      final output =
          method == 0 ? Uint8List.fromList(input) : _inflate(input, size);
      _require(output.length == size && _crc(output, 0, size) == crc, '文件校验失败');
      files[name] = output;
    } else {
      files[name] = Uint8List(0);
    }
    p += 46 + length + u16(p + 30) + u16(p + 32);
  }
  int offset = 0;
  for (int i = 0; i < 3; i++) {
    offset = ranges[offset]!;
  }
  _require(p == end && offset == central);
  return files;
}

Uint8List _inflate(Uint8List input, int size) {
  final output = _BoundedSink(size);
  final inflater = ZLibDecoder(raw: true).startChunkedConversion(output);
  // Limit each native inflater invocation too, even if headers lie about size.
  for (int start = 0; start < input.length; start += 1024) {
    final end = (start + 1024).clamp(0, input.length);
    inflater.add(Uint8List.sublistView(input, start, end));
  }
  inflater.close();
  _require(output.written == size);
  return output.bytes;
}

class _BoundedSink implements Sink<List<int>> {
  _BoundedSink(int size) : bytes = Uint8List(size);
  final Uint8List bytes;
  int written = 0;
  @override
  void add(List<int> data) {
    _require(written + data.length <= bytes.length, '解压超出声明大小');
    bytes.setRange(written, written + data.length, data);
    written += data.length;
  }

  @override
  void close() {}
}

final _table = List.generate(256, (n) {
  for (int bit = 0; bit < 8; bit++) {
    n = (n >> 1) ^ ((n & 1) == 1 ? 0xedb88320 : 0);
  }
  return n;
});
int _crc(Uint8List data, int start, int end) {
  int result = 0xffffffff;
  for (int i = start; i < end; i++) {
    result = _table[(result ^ data[i]) & 255] ^ (result >> 8);
  }
  return result ^ 0xffffffff;
}
