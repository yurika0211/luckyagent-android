import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';

// Deliberately small, independent ZIP/PNG writer for malformed record tests.
List<int> _u16(int value) => [value & 255, (value >> 8) & 255];
List<int> _u32(int value) => [..._u16(value), ..._u16(value >> 16)];
int _crc(List<int> bytes) {
  int crc = 0xffffffff;
  for (final b in bytes) {
    crc ^= b;
    for (int bit = 0; bit < 8; bit++) {
      crc = (crc >> 1) ^ (crc.isOdd ? 0xedb88320 : 0);
    }
  }
  return crc ^ 0xffffffff;
}

List<int> _png(
    {bool blue = false,
    bool opaque = false,
    bool blank = false,
    bool bad = false}) {
  List<int> chunk(String tag, List<int> bytes) {
    final payload = [...ascii.encode(tag), ...bytes];
    return [
      ..._u32(bytes.length).reversed,
      ...payload,
      ..._u32(_crc(payload)).reversed
    ];
  }

  return [
    137,
    80,
    78,
    71,
    13,
    10,
    26,
    10,
    ...chunk('IHDR', [0, 0, 0, 2, 0, 0, 0, 1, 8, 6, 0, 0, 0]),
    ...chunk(
        'IDAT',
        bad
            ? [1, 2]
            : zlib.encode([
                0,
                0,
                0,
                0,
                opaque ? 255 : 0,
                blue ? 0 : 255,
                0,
                blue ? 255 : 0,
                blank ? 0 : 255
              ])),
    ...chunk('IEND', [])
  ];
}

Uint8List fixturePack(
    {String id = 'demo.red',
    int version = 1,
    int schema = 1,
    String source = 'test',
    int width = 2,
    int frame = 1,
    int fps = 5,
    String name = 'icon.png',
    bool blue = false,
    bool opaque = false,
    bool blank = false,
    bool badPng = false,
    bool duplicateKey = false,
    bool unexpected = false,
    bool link = false,
    bool extra = false,
    bool badLocalName = false,
    bool badCrc = false,
    bool overrun = false,
    bool compress = false,
    bool tooLarge = false}) {
  final header = jsonEncode({
    'id': id,
    'version': version,
    'schemaVersion': schema,
    'displayName': '示例',
    'source': source,
    'license': 'CC0',
    'atlas': {'width': width, 'height': 1},
    'frames': [
      [0, 0, 1, 1],
      [frame, 0, 1, 1]
    ],
    'animations': {
      'idle': {
        'frames': [0, 1],
        'loop': true,
        'fps': fps
      }
    },
    'neutral': 0,
    'look': [0, 1],
    if (unexpected) 'script': 'evil.js'
  });
  final files = <(String, List<int>)>[
    (
      'manifest.json',
      utf8.encode(
          duplicateKey ? header.replaceFirst('{', '{"id":"x",') : header)
    ),
    (
      'spritesheet.png',
      _png(blue: blue, opaque: opaque, blank: blank, bad: badPng)
    ),
    (name, overrun ? List.filled(100000, 0) : _png(blue: blue)),
    if (extra) ('extra', [1])
  ];
  final local = <int>[], central = <int>[];
  for (final (filename, raw) in files) {
    final path = ascii.encode(filename);
    final data = compress ? ZLibEncoder(raw: true).convert(raw) : raw;
    final size = filename == name && overrun
        ? 8
        : tooLarge
            ? 10000000
            : raw.length;
    final fields = [
      20,
      0,
      0,
      0,
      compress ? 8 : 0,
      0,
      0,
      0,
      0,
      0,
      ..._u32(_crc(raw) ^ (badCrc ? 1 : 0)),
      ..._u32(data.length),
      ..._u32(size),
      ..._u16(path.length),
      0,
      0
    ];
    central.addAll([
      80,
      75,
      1,
      2,
      20,
      3,
      ...fields,
      0,
      0,
      0,
      0,
      0,
      0,
      ..._u32(link ? 0xa1ff0000 : 0),
      ..._u32(local.length),
      ...path
    ]);
    local.addAll([
      80,
      75,
      3,
      4,
      ...fields,
      ...(badLocalName ? List.filled(path.length, 88) : path),
      ...data
    ]);
  }
  return Uint8List.fromList([
    ...local,
    ...central,
    80,
    75,
    5,
    6,
    0,
    0,
    0,
    0,
    ..._u16(files.length),
    ..._u16(files.length),
    ..._u32(central.length),
    ..._u32(local.length),
    0,
    0
  ]);
}
