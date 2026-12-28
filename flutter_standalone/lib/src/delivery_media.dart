import 'dart:async';
import 'dart:ui' as ui;

import 'package:flutter/foundation.dart';
// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:uuid/uuid.dart';

import 'conversation.dart';
import 'gateway.dart';

/// Opened only by a tap on a verified file_send card. All networking stays in
/// Dart. The native decoder gets a private callback channel and a byte count.
class DeliveryMediaScreen extends StatefulWidget {
  const DeliveryMediaScreen({
    super.key,
    required this.owner,
    required this.media,
  });

  final Conversation owner;
  final DeliveryMedia media;

  static bool supports(DeliveryMedia media) =>
      media.kind == 'image' || defaultTargetPlatform == TargetPlatform.android;

  @override
  State<DeliveryMediaScreen> createState() => _DeliveryMediaScreenState();
}

class _DeliveryMediaScreenState extends State<DeliveryMediaScreen> {
  static const _player = MethodChannel('luckyagent.standalone/delivery');
  late final AppLifecycleListener lifecycle;
  DeliveryReader? _reader;
  String? _id;
  MethodChannel? _events;
  ui.Image? _image;
  int? _texture;
  double _ratio = 16 / 9;
  int _duration = 0, _position = 0;
  double? _drag;
  bool _playing = false;
  String? _failure;

  @override
  void initState() {
    super.initState();
    widget.owner.addListener(_checkOwner);
    lifecycle = AppLifecycleListener(onHide: _fail, onDetach: _fail);
    unawaited(_open());
  }

  void _checkOwner() {
    if (widget.owner.link != LinkState.online) _fail();
  }

  Future<void> _open() async {
    if (widget.owner.link != LinkState.online) {
      _fail();
      return;
    }
    try {
      final reader = widget.owner.gateway.openDelivery(widget.media);
      _reader = reader;
      if (widget.media.kind == 'image') {
        final image = await _decode(await reader.read(0, widget.media.size));
        reader.close();
        if (!identical(_reader, reader)) {
          image.dispose();
          return;
        }
        setState(() => _image = image);
        return;
      }
      final id = _id = const Uuid().v4();
      _events = MethodChannel('luckyagent.standalone/delivery/$id')
        ..setMethodCallHandler((call) => _receive(reader, call));
      await _player.invokeMethod<void>('open', {
        'id': id,
        'size': widget.media.size,
        'video': widget.media.kind == 'video',
      });
    } on Exception catch (error) {
      if (error is PlatformException &&
          error.code == 'software_video_unsupported' &&
          widget.media.kind == 'video') {
        _fail('软件渲染模式无法显示视频。请返回选择“查看附件”，或关闭软件渲染后重启应用。');
      } else {
        _fail();
      }
    }
  }

  Future<Object?> _receive(DeliveryReader reader, MethodCall call) async {
    if (!identical(reader, _reader)) return null;
    final args = call.arguments as Map?;
    switch (call.method) {
      case 'read':
        final start = args?['start'];
        final length = args?['length'];
        if (start is! int || length is! int) return null;
        try {
          final data = await reader.read(start, length);
          return identical(reader, _reader) ? data : null;
        } on Exception {
          return null;
        }
      case 'progress':
        setState(() {
          _texture = args?['texture'] as int?;
          _duration = args?['duration'] as int? ?? 0;
          _position = args?['position'] as int? ?? 0;
          _playing = args?['playing'] == true;
          final width = args?['width'] as int? ?? 0;
          final height = args?['height'] as int? ?? 0;
          if (height > 0 && width > 0) _ratio = width / height;
        });
      case 'failed':
        _fail();
    }
    return null;
  }

  Future<void> _command(String command, [int? position]) async {
    final id = _id;
    if (id == null) return;
    try {
      await _player.invokeMethod<void>(command, {
        'id': id,
        if (position != null) 'position': position,
      });
    } on Exception {
      if (_id == id) _fail();
    }
  }

  void _fail([String message = '无法预览或播放已停止，请返回后重试或下载附件']) {
    if (!mounted || _failure != null) return;
    _release();
    setState(() => _failure = message);
  }

  void _release() {
    _events?.setMethodCallHandler(null);
    _events = null;
    _reader?.close();
    _reader = null;
    _image?.dispose();
    _image = null;
    unawaited(_command('close'));
    _id = null;
  }

  @override
  void dispose() {
    lifecycle.dispose();
    widget.owner.removeListener(_checkOwner);
    _release();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        title: Text(widget.media.file.name, overflow: TextOverflow.ellipsis),
        actions: [
          if (widget.media.kind != 'image' && _failure == null)
            IconButton(
              tooltip: '停止',
              onPressed: () {
                _release();
                Navigator.pop(context);
              },
              icon: const Icon(Icons.stop_circle_outlined),
            ),
        ],
      ),
      body: SafeArea(child: _preview()),
    );
  }

  Widget _preview() {
    if (_failure case final message?) {
      return Center(
        child: Padding(
          padding: const EdgeInsets.all(24),
          child: Text(message, textAlign: TextAlign.center),
        ),
      );
    }
    if (_image != null) {
      return Center(
        child: InteractiveViewer(
          maxScale: 5,
          child: Semantics(
            image: true,
            label: widget.media.file.name,
            child: RawImage(image: _image, fit: BoxFit.contain),
          ),
        ),
      );
    }
    if (_duration <= 0) {
      return const Center(
        child: CircularProgressIndicator(semanticsLabel: '正在载入交付文件'),
      );
    }
    final position =
        (_drag ?? _position.toDouble()).clamp(0.0, _duration.toDouble());
    return Column(children: [
      Expanded(
        child: _texture == null
            ? const Center(child: Icon(Icons.audiotrack_outlined, size: 72))
            : ColoredBox(
                color: Colors.black,
                child: Center(
                  child: AspectRatio(
                    aspectRatio: _ratio,
                    child: Texture(textureId: _texture!),
                  ),
                ),
              ),
      ),
      Padding(
        padding: const EdgeInsets.all(8),
        child: Row(children: [
          IconButton(
            tooltip: _playing ? '暂停' : '播放',
            onPressed: () => _command(_playing ? 'pause' : 'play'),
            icon: Icon(_playing ? Icons.pause : Icons.play_arrow),
          ),
          Expanded(
            child: Slider(
              value: position,
              max: _duration.toDouble(),
              semanticFormatterCallback: (v) => _clock(v.round()),
              onChanged: (v) => setState(() => _drag = v),
              onChangeEnd: (v) {
                setState(() {
                  _position = v.round();
                  _drag = null;
                });
                unawaited(_command('seek', _position));
              },
            ),
          ),
          Text('${_clock(position.round())} / ${_clock(_duration)}'),
        ]),
      ),
    ]);
  }
}

String _clock(int ms) =>
    '${ms ~/ 60000}:${(ms ~/ 1000 % 60).toString().padLeft(2, '0')}';

Future<ui.Image> _decode(Uint8List bytes) async {
  final buffer = await ui.ImmutableBuffer.fromUint8List(bytes);
  try {
    final descriptor = await ui.ImageDescriptor.encoded(buffer);
    try {
      final w = descriptor.width, h = descriptor.height;
      if (w < 1 || h < 1 || w * h > 50000000) {
        throw const FormatException();
      }
      final codec = await descriptor.instantiateCodec(
        targetWidth: w >= h && w > 2048 ? 2048 : null,
        targetHeight: h > w && h > 2048 ? 2048 : null,
      );
      try {
        return (await codec.getNextFrame()).image;
      } finally {
        codec.dispose();
      }
    } finally {
      descriptor.dispose();
    }
  } finally {
    buffer.dispose();
  }
}
