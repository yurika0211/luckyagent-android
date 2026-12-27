import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';

import 'package:file_selector/file_selector.dart';
// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter/services.dart' show MethodChannel;

import 'gateway.dart';
import 'models.dart';

class AttachmentScreen extends StatefulWidget {
  const AttachmentScreen({
    super.key,
    required this.attachment,
    required this.gateway,
  });

  final ChatAttachment attachment;
  final Gateway gateway;

  @override
  State<AttachmentScreen> createState() => _AttachmentScreenState();
}

class _AttachmentScreenState extends State<AttachmentScreen> {
  late Future<Uint8List> content;
  bool saving = false;

  @override
  void initState() {
    super.initState();
    content = widget.gateway.readAttachment(widget.attachment);
  }

  static const _files = MethodChannel('luckyagent.standalone/files');

  bool get _canExport =>
      Platform.isAndroid ||
      Platform.isWindows ||
      Platform.isMacOS ||
      Platform.isLinux;

  Future<void> _save(Uint8List bytes) async {
    if (saving) return;
    final label = widget.attachment.name
        .replaceAll(RegExp(r'[<>:"/\\|?*\x00-\x1f]'), '_')
        .replaceAll(RegExp(r'[. ]+$'), '');
    setState(() => saving = true);
    try {
      final name = label.isEmpty ? 'attachment' : label;
      if (Platform.isAndroid) {
        final exportName = String.fromCharCodes(name.runes.take(90));
        final saved = await _files.invokeMethod<bool>('saveAttachment', {
          'bytes': bytes,
          'name': exportName,
        });
        if (saved != true) return;
      } else {
        final location = await getSaveLocation(suggestedName: name);
        if (location == null || !mounted) return;
        await XFile.fromData(bytes).saveTo(location.path);
      }
      if (mounted) {
        ScaffoldMessenger.of(context)
            .showSnackBar(const SnackBar(content: Text('已保存副本')));
      }
    } on Exception catch (error) {
      if (mounted) {
        ScaffoldMessenger.of(context)
            .showSnackBar(SnackBar(content: Text(displayError(error))));
      }
    } finally {
      if (mounted) setState(() => saving = false);
    }
  }

  Widget _preview(Uint8List bytes) {
    final mime = widget.attachment.mime?.split(';').first.toLowerCase() ?? '';
    if (const {'image/png', 'image/jpeg', 'image/webp', 'image/gif'}
        .contains(mime)) {
      return Center(
        child: Image.memory(
          bytes,
          cacheWidth: 1600,
          fit: BoxFit.contain,
          errorBuilder: (context, error, stackTrace) => const Text('无法预览这张图片'),
        ),
      );
    }
    if (mime.startsWith('text/') ||
        const {'application/json', 'application/xml'}.contains(mime)) {
      const limit = 256 * 1024;
      final prefix = bytes.length <= limit
          ? bytes
          : Uint8List.sublistView(bytes, 0, limit);
      return SingleChildScrollView(
        padding: const EdgeInsets.all(16),
        child: SelectableText(
          utf8.decode(prefix, allowMalformed: true) +
              (bytes.length > limit ? '\n\n（其余内容见完整文件）' : ''),
        ),
      );
    }
    return Center(child: Text('文件大小 ${bytes.length} 字节'));
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(title: Text(widget.attachment.name)),
        body: SafeArea(
          child: FutureBuilder<Uint8List>(
            future: content,
            builder: (context, snapshot) {
              if (snapshot.hasError) {
                return Center(
                  child: Padding(
                    padding: const EdgeInsets.all(16),
                    child: Column(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        Text(displayError(snapshot.error!)),
                        TextButton(
                          onPressed: () => setState(() {
                            content = widget.gateway
                                .readAttachment(widget.attachment);
                          }),
                          child: const Text('重试'),
                        ),
                      ],
                    ),
                  ),
                );
              }
              final bytes = snapshot.data;
              if (bytes == null) {
                return const Center(child: CircularProgressIndicator());
              }
              return Column(
                children: [
                  Expanded(child: _preview(bytes)),
                  if (_canExport)
                    Padding(
                      padding: const EdgeInsets.all(8),
                      child: FilledButton.icon(
                        onPressed: saving ? null : () => _save(bytes),
                        icon: const Icon(Icons.save_alt),
                        label: const Text('保存副本'),
                      ),
                    ),
                ],
              );
            },
          ),
        ),
      );
}
