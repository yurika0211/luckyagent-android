import 'dart:typed_data';

import 'package:file_selector/file_selector.dart';
import 'package:flutter/foundation.dart';
// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import 'pairing_code.dart';

class PairingCodeDialog extends StatefulWidget {
  const PairingCodeDialog({super.key});

  @override
  State<PairingCodeDialog> createState() => _PairingCodeDialogState();
}

class _PairingCodeDialogState extends State<PairingCodeDialog> {
  static const _scanner = MethodChannel('luckyagent.standalone/pairing');
  static const _maxImageBytes = 16 * 1024 * 1024;
  PairingCode? code;
  String? error;
  bool busy = false;

  bool get _canReadImage =>
      defaultTargetPlatform == TargetPlatform.android ||
      defaultTargetPlatform == TargetPlatform.iOS;

  Future<void> _read(Future<String?> Function() read) async {
    if (busy) return;
    setState(() => busy = true);
    try {
      final raw = await read();
      if (!mounted || raw == null) return;
      final parsed = PairingCode.parse(raw, now: DateTime.now());
      setState(() {
        code = parsed;
        error = null;
      });
    } on FormatException catch (failure) {
      if (mounted) {
        setState(() {
          code = null;
          error = failure.message;
        });
      }
    } on Exception {
      if (mounted) {
        setState(() {
          code = null;
          error = '无法读取配对码';
        });
      }
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  Future<String?> _clipboard() async {
    final raw = (await Clipboard.getData(Clipboard.kTextPlain))?.text;
    if (raw != null && raw.trim().isNotEmpty) return raw;
    throw const FormatException('剪贴板没有配对码');
  }

  Future<String?> _image() async {
    final file = await openFile(acceptedTypeGroups: const [
      XTypeGroup(
        label: '二维码图片',
        mimeTypes: ['image/*'],
        uniformTypeIdentifiers: ['public.image'],
      ),
    ]);
    if (file == null) return null;
    final input = BytesBuilder(copy: false);
    await for (final chunk in file.openRead()) {
      if (chunk.length > _maxImageBytes - input.length) {
        throw const FormatException('请选择小于 16 MB 的图片');
      }
      input.add(chunk);
    }
    final raw =
        await _scanner.invokeMethod<String>('decodeImage', input.takeBytes());
    if (raw != null && raw.isNotEmpty) return raw;
    throw const FormatException('图片里没有可识别的二维码');
  }

  void _confirm(PairingCode candidate) {
    if (candidate.expiredAt(DateTime.now())) {
      setState(() {
        code = null;
        error = '配对码已过期';
      });
      return;
    }
    Navigator.pop(context, candidate);
  }

  @override
  Widget build(BuildContext context) {
    final selected = code;
    final expiry = selected?.expiresAt?.toLocal();
    final localizations = MaterialLocalizations.of(context);
    return AlertDialog(
      title: const Text('二维码配对'),
      scrollable: true,
      content: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        mainAxisSize: MainAxisSize.min,
        children: [
          TextButton.icon(
            onPressed: busy ? null : () => _read(_clipboard),
            icon: const Icon(Icons.content_paste),
            label: const Text('从剪贴板读取配对码'),
          ),
          if (_canReadImage)
            TextButton.icon(
              onPressed: busy ? null : () => _read(_image),
              icon: const Icon(Icons.image_outlined),
              label: const Text('选择二维码图片'),
            ),
          if (busy) const LinearProgressIndicator(),
          if (error case final String message)
            Text(message,
                style: TextStyle(color: Theme.of(context).colorScheme.error)),
          if (selected != null) ...[
            const SizedBox(height: 12),
            if (selected.name case final String name) Text(name),
            SelectableText(selected.address.toString()),
            if (expiry != null)
              Text('有效至 ${localizations.formatShortDate(expiry)} '
                  '${localizations.formatTimeOfDay(TimeOfDay.fromDateTime(expiry))}'),
          ],
        ],
      ),
      actions: [
        TextButton(
          onPressed: () => Navigator.pop(context),
          child: const Text('取消'),
        ),
        if (selected != null)
          FilledButton(
            onPressed: busy ? null : () => _confirm(selected),
            child: const Text('确认连接'),
          ),
      ],
    );
  }
}
