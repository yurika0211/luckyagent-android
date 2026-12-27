import 'dart:typed_data';
import 'package:flutter/gestures.dart';

// Keep the embedded module SDK-only.
// ignore: deprecated_member_use
import 'package:flutter/material.dart';

import 'appearance.dart';
import 'chat_markdown.dart';
import 'workspace_ui.dart';

/// Keeps the reader on the chat navigator while Android publishes the latest
/// download, card selection and streaming state for the selected message.
class ChatRichPreviewHost extends StatefulWidget {
  const ChatRichPreviewHost({
    super.key,
    required this.data,
    required this.action,
    required this.child,
  });

  final Map data;
  final PageAction action;
  final Widget child;

  @override
  State<ChatRichPreviewHost> createState() => _ChatRichPreviewHostState();
}

class _ChatRichPreviewHostState extends State<ChatRichPreviewHost> {
  final preview = ValueNotifier<Map>(const {});
  DialogRoute<void>? route;
  String? ticket;
  bool scheduled = false;

  @override
  void initState() {
    super.initState();
    updatePreview();
  }

  @override
  void didUpdateWidget(covariant ChatRichPreviewHost oldWidget) {
    super.didUpdateWidget(oldWidget);
    updatePreview();
  }

  void updatePreview() {
    if (scheduled) return;
    scheduled = true;
    WidgetsBinding.instance.addPostFrameCallback((_) {
      scheduled = false;
      if (!mounted) return;
      final next = widget.data['richPreview'] as Map? ?? const {};
      final nextTicket = next['ticket'] as String?;
      if (ticket != nextTicket) {
        removeReader();
        ticket = nextTicket;
        if (nextTicket != null) openReader(nextTicket);
      }
      preview.value = next;
    });
  }

  void openReader(String openedTicket) {
    final nextRoute = DialogRoute<void>(
      context: context,
      builder: (context) => ValueListenableBuilder<Map>(
        valueListenable: preview,
        builder: (context, document, _) {
          if (document['ticket'] != openedTicket) {
            return const SizedBox.shrink();
          }
          return _RichMessageDialog(
            document: document,
            thumbnails: widget.data['thumbnails'] as Map? ?? const {},
            action: (name, [payload = '']) {
              if (mounted && ticket == openedTicket) {
                widget.action(
                    name, '$openedTicket:${document['guard']}:$payload');
              }
            },
          );
        },
      ),
    );
    route = nextRoute;
    Navigator.of(context).push(nextRoute).then((_) {
      if (!mounted || route != nextRoute) return;
      route = null;
      widget.action('richClose', openedTicket);
    });
  }

  void removeReader() {
    final previous = route;
    route = null;
    if (previous != null && previous.isActive) {
      previous.navigator?.removeRoute(previous);
    }
  }

  @override
  void dispose() {
    final previous = route;
    route = null;
    if (previous != null && previous.isActive) {
      // Navigator may itself be unmounting along with the embedded engine.
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (previous.isActive) {
          previous.navigator?.removeRoute(previous);
        }
      });
    }
    preview.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => widget.child;
}

class _RichMessageDialog extends StatelessWidget {
  const _RichMessageDialog({
    required this.document,
    required this.thumbnails,
    required this.action,
  });

  final Map document;
  final Map thumbnails;
  final PageAction action;

  @override
  Widget build(BuildContext context) {
    final blocks = (document['blocks'] as List? ?? const []).whereType<Map>();
    final nodes = (document['nodes'] as List? ?? const []).whereType<Map>();
    final attachments =
        (document['attachments'] as List? ?? const []).whereType<Map>();
    final bundle = (document['bundleTargets'] as List? ?? const [])
        .whereType<String>()
        .where((id) => id.isNotEmpty)
        .toSet();
    final bundling = document['bundleInFlight'] == true;
    return Dialog(
      insetPadding: const EdgeInsets.symmetric(horizontal: 14, vertical: 24),
      child: ConstrainedBox(
        constraints: BoxConstraints(
          maxWidth: 660,
          maxHeight: MediaQuery.sizeOf(context).height * .88,
        ),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(20, 8, 8, 8),
              child: Row(
                children: [
                  Expanded(
                    child: Text(
                      '消息预览',
                      style: Theme.of(context).textTheme.titleLarge,
                    ),
                  ),
                  IconButton(
                    tooltip: '关闭预览',
                    onPressed: () => Navigator.of(context).pop(),
                    icon: const Icon(Icons.close),
                  ),
                ],
              ),
            ),
            const Divider(height: 1),
            Flexible(
              child: SingleChildScrollView(
                padding: const EdgeInsets.fromLTRB(16, 12, 16, 20),
                child: Column(
                  spacing: 10,
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    if (document['loading'] == true)
                      const LinearProgressIndicator(semanticsLabel: '正在载入消息'),
                    if (document['streaming'] == true) const Text('生成中'),
                    for (final block in blocks)
                      _DocumentBlock(block: block, action: action),
                    for (final node in nodes)
                      ChatInteractiveCard(node: node, action: action),
                    for (final attachment in attachments)
                      _ReaderAttachment(
                        attachment: attachment,
                        image: thumbnails[attachment['thumb']],
                        action: action,
                      ),
                    if (bundle.length >= 2)
                      OutlinedButton.icon(
                        onPressed:
                            bundling ? null : () => action('richBundleZip'),
                        icon: const Icon(Icons.folder_zip_outlined),
                        label: Text(bundling
                            ? '正在打包下载'
                            : '打包下载 ZIP（${bundle.length} 个文件）'),
                      ),
                    if (document['fetchFull'] == true)
                      Align(
                        alignment: Alignment.centerLeft,
                        child: OutlinedButton(
                          onPressed: document['fetching'] == true
                              ? null
                              : () => action('richLoadFull'),
                          child: Text(
                              document['fetching'] == true ? '正在读取全文' : '读取全文'),
                        ),
                      ),
                    if (document['extra'] == true ||
                        (document['fullDocument'] == true &&
                            document['fetchFull'] != true))
                      Align(
                        alignment: Alignment.centerLeft,
                        child: OutlinedButton(
                          onPressed: () => action('richOriginal'),
                          child: const Text('打开完整内容'),
                        ),
                      ),
                  ],
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _DocumentBlock extends StatelessWidget {
  const _DocumentBlock({required this.block, required this.action});

  final Map block;
  final PageAction action;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final text = block['text'] as String? ?? '';
    final appearance = CloverAppearance.of(context);
    final types = appearance.prose;
    final tones = appearance.tones;
    final common = types.compact;
    final spans =
        (block['inline'] as List? ?? const []).whereType<Map>().toList();
    Widget prose(TextStyle style) => spans.isEmpty
        ? ChatMarkdown(text, style: style)
        : _RichInline(
            spans: spans,
            style: style,
            open: (link) => action('richLink', '$link'));
    return switch (block['type']) {
      'heading' => prose(types.heading(block['level'] as int? ?? 1)),
      'listItem' => Row(
          crossAxisAlignment: CrossAxisAlignment.start,
          spacing: 8,
          children: [
            Text('${block['marker']}'),
            Expanded(child: prose(common)),
          ],
        ),
      'code' => DecoratedBox(
          decoration: BoxDecoration(
            borderRadius: BorderRadius.circular(CloverRadii.chip),
            color: tones.codeBg,
            border: Border.all(
                color: tones.codeBorder, width: CloverRadii.hairline),
          ),
          child: Padding(
            padding: const EdgeInsets.all(12),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                if ((block['language'] as String? ?? '').isNotEmpty)
                  Text(block['language'],
                      style: theme.textTheme.labelSmall
                          ?.copyWith(color: tones.codeFg)),
                SelectableText(
                  text,
                  style: types.code.copyWith(color: tones.codeFg),
                ),
              ],
            ),
          ),
        ),
      'rule' => const Divider(),
      'table' => _ReaderTable(rows: block['rows'] as List, header: true),
      'platform' => Align(
          alignment: Alignment.centerLeft,
          child: OutlinedButton.icon(
            onPressed: () => action('richBlock', '${block['index']}'),
            icon: const Icon(Icons.open_in_new),
            label: Text(block['label'] as String),
          ),
        ),
      _ => prose(common),
    };
  }
}

class _RichInline extends StatefulWidget {
  const _RichInline({
    required this.spans,
    required this.style,
    required this.open,
  });

  final List<Map> spans;
  final TextStyle style;
  final ValueChanged<int> open;

  @override
  State<_RichInline> createState() => _RichInlineState();
}

class _RichInlineState extends State<_RichInline> {
  final links = <int, TapGestureRecognizer>{};

  @override
  void didUpdateWidget(covariant _RichInline oldWidget) {
    super.didUpdateWidget(oldWidget);
    final current =
        widget.spans.map((span) => span['link']).whereType<int>().toSet();
    for (final id in links.keys.toList()) {
      if (!current.contains(id)) links.remove(id)?.dispose();
    }
  }

  @override
  void dispose() {
    for (final link in links.values) {
      link.dispose();
    }
    super.dispose();
  }

  TextSpan span(Map part, ColorScheme colors) {
    final tags = part['style'] as List? ?? const [];
    bool styled(Set<String> values) => tags.any(values.contains);
    final id = part['link'] as int?;
    final tap = id == null
        ? null
        : (links.putIfAbsent(id, TapGestureRecognizer.new)
          ..onTap = () => widget.open(id));
    final decorations = [
      if (id != null || tags.contains('u')) TextDecoration.underline,
      if (styled({'del', 's', 'strike'})) TextDecoration.lineThrough,
    ];
    return TextSpan(
      text: part['text'] as String,
      recognizer: tap,
      mouseCursor: tap == null ? null : SystemMouseCursors.click,
      style: TextStyle(
        color: id == null ? null : colors.primary,
        fontWeight: styled({'strong', 'b'}) ? FontWeight.bold : null,
        fontStyle: styled({'em', 'i'}) ? FontStyle.italic : null,
        fontFamily: tags.contains('code') ? 'monospace' : null,
        backgroundColor:
            tags.contains('mark') ? colors.tertiaryContainer : null,
        fontSize:
            tags.contains('small') ? (widget.style.fontSize ?? 14) * .85 : null,
        decoration:
            decorations.isEmpty ? null : TextDecoration.combine(decorations),
      ),
    );
  }

  @override
  Widget build(BuildContext context) => Text.rich(TextSpan(
        style: widget.style,
        children: widget.spans
            .map((part) => span(part, Theme.of(context).colorScheme))
            .toList(),
      ));
}

class ChatInteractiveCard extends StatelessWidget {
  const ChatInteractiveCard(
      {super.key, required this.node, required this.action});

  final Map node;
  final PageAction action;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final index = '${node['index']}';
    final title = node['title'] as String? ?? '';
    final caption = node['caption'] as String? ?? '';
    final prompt = node['prompt'] as String? ?? '';
    final choices =
        (node['choices'] as List? ?? const []).whereType<Map>().toList();
    return Card.outlined(
      margin: EdgeInsets.zero,
      child: Padding(
        padding: const EdgeInsets.all(12),
        child: Column(
          spacing: 8,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            if (title.isNotEmpty)
              Text(title, style: theme.textTheme.titleSmall),
            if (caption.isNotEmpty)
              Text(caption, style: theme.textTheme.bodySmall),
            if (prompt.isNotEmpty && prompt != title && prompt != caption)
              Text(prompt),
            if (node['type'] == 'Actions')
              Wrap(
                spacing: 6,
                runSpacing: 6,
                children: [
                  for (var i = 0; i < choices.length; i++)
                    Tooltip(
                      message: (choices[i]['hint'] as String? ?? '').isEmpty
                          ? choices[i]['label'] as String
                          : choices[i]['hint'] as String,
                      child: ChoiceChip(
                        label: Text(choices[i]['label'] as String),
                        selected: choices[i]['selected'] == true,
                        onSelected: node['enabled'] == true
                            ? (_) => action('richChoice', '$index:$i')
                            : null,
                      ),
                    ),
                ],
              ),
            if (node['type'] == 'Table')
              _ReaderTable(
                key: ValueKey(index),
                rows: node['rows'] as List,
                header: node['header'] == true,
              ),
            if (node['type'] == 'List')
              for (final item in node['items'] as List)
                SelectableText('• $item'),
            if (node['type'] == 'Markdown')
              ChatMarkdown(
                node['text'] as String,
                style: CloverAppearance.of(context).prose.compact,
              ),
            if (node['type'] == 'Citation')
              node['linked'] == true
                  ? TextButton.icon(
                      onPressed: () => action('richCitation', index),
                      icon: const Icon(Icons.link),
                      label: Text(node['label'] as String),
                    )
                  : SelectableText(node['label'] as String),
            if (node['type'] == 'platform' || node['more'] == true)
              OutlinedButton(
                onPressed: () => action('richNode', index),
                child: Text(node['label'] as String? ?? '查看完整卡片'),
              ),
          ],
        ),
      ),
    );
  }
}

class _ReaderTable extends StatefulWidget {
  const _ReaderTable({super.key, required this.rows, required this.header});

  final List rows;
  final bool header;

  @override
  State<_ReaderTable> createState() => _ReaderTableState();
}

class _ReaderTableState extends State<_ReaderTable> {
  int? sortColumn;
  bool ascending = true;

  @override
  Widget build(BuildContext context) {
    final grid = widget.rows.whereType<List>().toList();
    if (grid.isEmpty) return const SizedBox.shrink();
    final columns = grid.fold<int>(
      0,
      (count, row) => row.length > count ? row.length : count,
    );
    if (columns == 0) return const SizedBox.shrink();

    String get(List row, int column) =>
        column < row.length ? '${row[column]}' : '';
    final rows = grid.skip(widget.header ? 1 : 0).toList();
    if (sortColumn case final column?) {
      if (column < columns) {
        rows.sort((a, b) {
          final left = get(a, column);
          final right = get(b, column);
          final x = num.tryParse(left);
          final y = num.tryParse(right);
          final result = x != null && y != null
              ? x.compareTo(y)
              : left.toLowerCase().compareTo(right.toLowerCase());
          return ascending ? result : -result;
        });
      }
    }
    return SingleChildScrollView(
      scrollDirection: Axis.horizontal,
      child: DataTable(
        sortColumnIndex:
            sortColumn != null && sortColumn! < columns ? sortColumn : null,
        sortAscending: ascending,
        dataRowMinHeight: 40,
        dataRowMaxHeight: 100,
        columns: [
          for (var i = 0; i < columns; i++)
            DataColumn(
              label: Text(widget.header ? get(grid.first, i) : '${i + 1}'),
              onSort: (column, direction) => setState(() {
                sortColumn = column;
                ascending = direction;
              }),
            ),
        ],
        rows: [
          for (final row in rows)
            DataRow(
              cells: [
                for (var i = 0; i < columns; i++)
                  DataCell(
                    ConstrainedBox(
                      constraints: const BoxConstraints(maxWidth: 320),
                      child: ChatMarkdown(
                        get(row, i),
                        style: CloverAppearance.of(context).prose.compact,
                      ),
                    ),
                  ),
              ],
            ),
        ],
      ),
    );
  }
}

class _ReaderAttachment extends StatelessWidget {
  const _ReaderAttachment({
    required this.attachment,
    required this.image,
    required this.action,
  });

  final Map attachment;
  final Object? image;
  final PageAction action;

  @override
  Widget build(BuildContext context) {
    final index = '${attachment['index']}';
    final name = attachment['name'] as String? ?? '';
    final progress = attachment['progress'] as int? ?? -1;
    final phase = attachment['phase'];
    final detail = attachment['detail'] as String? ?? '';
    final kind = attachment['kind'];
    final canPreview =
        kind == 'image' || kind == 'audio' || kind == 'video' || kind == 'html';
    return Card.outlined(
      margin: EdgeInsets.zero,
      child: Padding(
        padding: const EdgeInsets.all(10),
        child: Column(
          spacing: 6,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              spacing: 10,
              children: [
                if (image is Uint8List)
                  ClipRRect(
                    borderRadius: BorderRadius.circular(4),
                    child: Image.memory(
                      image as Uint8List,
                      width: 42,
                      height: 42,
                      fit: BoxFit.cover,
                    ),
                  )
                else
                  Icon(switch (kind) {
                    'image' => Icons.image_outlined,
                    'audio' => Icons.audiotrack_outlined,
                    'video' => Icons.movie_outlined,
                    _ => Icons.attach_file,
                  }),
                Expanded(child: SelectableText(name.isEmpty ? '附件' : name)),
              ],
            ),
            if (phase == 'Running')
              LinearProgressIndicator(
                value: progress < 0
                    ? null
                    : (progress / 100).clamp(0, 1).toDouble(),
                semanticsLabel: '附件下载进度',
              ),
            if (detail.isNotEmpty && phase != 'Idle') Text(detail),
            Wrap(
              spacing: 6,
              children: [
                if (canPreview)
                  TextButton(
                    onPressed: () => action('richAttachment', index),
                    child: Text(
                      kind == 'audio' || kind == 'video' ? '播放' : '预览',
                    ),
                  ),
                if (!canPreview &&
                    (attachment['deliverableId'] as String? ?? '').isNotEmpty)
                  TextButton(
                    onPressed: () => action('richAttachment', index),
                    child: const Text('分享链接'),
                  ),
                if (phase == 'Running')
                  TextButton(
                    onPressed: () => action('richCancelDownload', index),
                    child: const Text('取消下载'),
                  )
                else if (phase == 'Done' && attachment['saved'] != false)
                  TextButton(
                    onPressed: () => action('richOpenFile', index),
                    child: const Text('打开文件'),
                  )
                else if (attachment['downloadable'] != false)
                  TextButton(
                    onPressed: () => action('richDownload', index),
                    child: Text(phase == 'Failed' ? '重试下载' : '下载'),
                  ),
              ],
            ),
          ],
        ),
      ),
    );
  }
}
