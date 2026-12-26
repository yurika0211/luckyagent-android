import 'dart:typed_data';

// ignore: deprecated_member_use
import 'package:flutter/material.dart';

import 'appearance.dart';

import 'workspace_ui.dart';

class ChatAttachmentMenu extends StatelessWidget {
  const ChatAttachmentMenu({
    super.key,
    required this.standalone,
    required this.canExpand,
    required this.sessionCard,
    required this.luckyAvailable,
    required this.action,
  });

  final bool standalone;
  final bool canExpand;
  final bool sessionCard;
  final bool luckyAvailable;
  final PageAction action;

  @override
  Widget build(BuildContext context) {
    Widget option(String label, IconData icon, VoidCallback? onTap) =>
        TextButton.icon(onPressed: onTap, icon: Icon(icon), label: Text(label));

    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 12),
      child: Wrap(
        spacing: 4,
        children: [
          if (!standalone) ...[
            option('拍照', Icons.photo_camera_outlined, () => action('camera')),
            option('相册', Icons.photo_library_outlined, () => action('photos')),
            option('文件', Icons.attach_file, () => action('files')),
            option('录音', Icons.mic_none, () => action('voice')),
          ],
          option('扩写', Icons.auto_awesome_outlined,
              canExpand ? () => action('expandDraft') : null),
          if (luckyAvailable)
            option('开始收集', Icons.eco_outlined, () => action('startLucky')),
          option(
            sessionCard ? '隐藏会话卡' : '显示会话卡',
            Icons.dashboard_outlined,
            () => action('sessionCard', sessionCard.toString()),
          ),
        ],
      ),
    );
  }
}

class PendingChatMedia extends StatelessWidget {
  const PendingChatMedia({
    super.key,
    required this.items,
    required this.batch,
    required this.thumbnails,
    required this.action,
  });

  final List<Map> items;
  final String batch;
  final Map thumbnails;
  final PageAction action;

  @override
  Widget build(BuildContext context) {
    final style = Theme.of(context).textTheme.labelSmall;
    final original = items.any((item) => item['original'] == true);
    final hasImage =
        items.any((item) => (item['compressible'] ?? item['image']) == true);
    final failed = items.where((item) => (item['error'] ?? '') != '').length;
    final uploading = items.where((item) => item['ready'] != true).length;
    return SingleChildScrollView(
      scrollDirection: Axis.horizontal,
      padding: const EdgeInsets.symmetric(horizontal: 12),
      child: Row(
        children: [
          Text(
              '附件 ${items.length} · ${failed > 0 ? '$failed 个失败' : uploading > 0 ? '$uploading 个上传中' : '已就绪'}',
              style: style),
          const SizedBox(width: 8),
          for (final item in items)
            Padding(
              padding: const EdgeInsets.only(right: 8),
              child: InputChip(
                avatar: thumbnails[item['id']] is Uint8List
                    ? ClipOval(
                        child: Image.memory(
                          thumbnails[item['id']],
                          fit: BoxFit.cover,
                          width: 24,
                          height: 24,
                        ),
                      )
                    : Icon(item['image'] == true
                        ? Icons.image_outlined
                        : Icons.attach_file),
                label: ConstrainedBox(
                  constraints: const BoxConstraints(maxWidth: 150),
                  child: Column(
                    mainAxisSize: MainAxisSize.min,
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(item['name'],
                          maxLines: 1, overflow: TextOverflow.ellipsis),
                      if (item['ready'] != true)
                        Text(
                          (item['error'] as String).isEmpty
                              ? '上传中'
                              : '上传失败 · 点击重试',
                          style: style,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                        ),
                    ],
                  ),
                ),
                tooltip: (item['error'] as String).isNotEmpty
                    ? item['error']
                    : item['name'],
                onPressed: (item['error'] as String).isNotEmpty
                    ? () => action('mediaRetry', item['id'])
                    : item['image'] == true
                        ? () => action('mediaPreview', item['id'])
                        : null,
                deleteButtonTooltipMessage: '移除${item['name']}',
                onDeleted: () => action('mediaRemove', item['id']),
              ),
            ),
          if (hasImage)
            FilterChip(
              label: const Text('原图'),
              selected: original,
              onSelected: (_) => action('mediaOriginal', batch),
            ),
        ],
      ),
    );
  }
}

String recordingTime(Map recording) {
  final seconds = recording['elapsed'] as int;
  return '${seconds ~/ 60}:${(seconds % 60).toString().padLeft(2, '0')}';
}

class ChatRecording extends StatelessWidget {
  const ChatRecording({
    super.key,
    required this.recording,
    required this.action,
  });

  final Map recording;
  final PageAction action;

  @override
  Widget build(BuildContext context) {
    final paused = recording['paused'] == true;
    final time = recordingTime(recording);
    final id = recording['id'] as String;
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 12),
      child: Wrap(
        crossAxisAlignment: WrapCrossAlignment.center,
        spacing: 4,
        children: [
          Text('${paused ? '已暂停' : '录音中'} $time'),
          TextButton(
            onPressed: () => action('voicePause', id),
            child: Text(paused ? '继续' : '暂停'),
          ),
          TextButton(
            onPressed: () => action('voiceCancel', id),
            child: const Text('取消录音'),
          ),
          FilledButton(
            onPressed: () => action('voiceSend', id),
            child: const Text('发送语音'),
          ),
        ],
      ),
    );
  }
}

class ChatMessageMedia extends StatelessWidget {
  const ChatMessageMedia({
    super.key,
    required this.items,
    required this.count,
    required this.markdown,
    required this.openUi,
    required this.thumbnails,
    required this.onPreview,
  });

  final List<Map> items;
  final int count;
  final bool markdown;
  final String? openUi;
  final Map thumbnails;
  final VoidCallback onPreview;

  @override
  Widget build(BuildContext context) {
    return Wrap(
      spacing: 4,
      children: [
        if (markdown)
          TextButton.icon(
            onPressed: onPreview,
            icon: const Icon(Icons.article_outlined),
            label: const Text('查看格式化消息'),
          ),
        if (openUi != null)
          TextButton.icon(
            onPressed: onPreview,
            icon: const Icon(Icons.dashboard_outlined),
            label: Text(openUi!, maxLines: 1, overflow: TextOverflow.ellipsis),
          ),
        for (final item in items)
          if (thumbnails[item['thumbnail']] is Uint8List)
            InkWell(
              onTap: onPreview,
              borderRadius: BorderRadius.circular(CloverRadii.media),
              child: ClipRRect(
                borderRadius: BorderRadius.circular(CloverRadii.media),
                child: Image.memory(
                  thumbnails[item['thumbnail']],
                  semanticLabel: item['name'] == '' ? '图片' : item['name'],
                  width: 112,
                  height: 80,
                  fit: BoxFit.cover,
                ),
              ),
            )
          else
            ActionChip(
              avatar: Icon(switch (item['kind']) {
                'image' => Icons.image_outlined,
                'audio' => Icons.audiotrack_outlined,
                'video' => Icons.video_library_outlined,
                _ => Icons.attach_file,
              }),
              label: Text(
                (item['name'] as String).isNotEmpty
                    ? item['name']
                    : switch (item['kind']) {
                        'image' => '图片',
                        'audio' => '语音',
                        'video' => '视频',
                        _ => '文件',
                      },
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
              ),
              onPressed: onPreview,
            ),
        if (count > items.length)
          TextButton(
            onPressed: onPreview,
            child: Text('还有 ${count - items.length} 个附件'),
          ),
      ],
    );
  }
}
