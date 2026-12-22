// ignore: deprecated_member_use
import 'package:flutter/material.dart';

import 'chat_media.dart';
import 'chat_markdown.dart';
import 'workspace_ui.dart';

class ChatHistory extends StatefulWidget {
  const ChatHistory({
    super.key,
    required this.data,
    required this.action,
    this.thumbnails = const {},
  });

  final Map data;
  final PageAction action;
  final Map thumbnails;

  @override
  State<ChatHistory> createState() => _ChatHistoryState();
}

class _ChatHistoryState extends State<ChatHistory> {
  final controller = ScrollController();
  bool away = false;
  String? lastRead;
  double? searchReturnOffset;
  int scrollRevision = 0;

  List<Map> get rows => (widget.data['rows'] as List).cast<Map>();
  bool get searching => isSearching(widget.data);

  bool isSearching(Map data) =>
      data['searching'] == true ||
      (data['searchHit'] as String? ?? '').isNotEmpty;

  @override
  void initState() {
    super.initState();
    controller.addListener(onScroll);
    scheduleRead();
  }

  @override
  void didUpdateWidget(ChatHistory oldWidget) {
    super.didUpdateWidget(oldWidget);
    final data = widget.data;
    final wasSearching = isSearching(oldWidget.data);
    if (searching && !wasSearching && controller.hasClients) {
      searchReturnOffset ??= controller.offset;
    }
    final searchClosed = wasSearching && !searching;
    if (searchClosed ||
        oldWidget.data['window'] != data['window'] ||
        oldWidget.data['searchHit'] != data['searchHit']) {
      repositionAfterLayout(restore: searchClosed);
    }
    scheduleRead();
  }

  void repositionAfterLayout({required bool restore}) {
    final revision = ++scrollRevision;
    final searchMode = searching;
    final offset = restore ? searchReturnOffset ?? 0 : 0.0;
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!mounted || revision != scrollRevision || !controller.hasClients) {
        return;
      }
      if (searching != searchMode) return;
      final position = controller.position;
      controller.jumpTo(offset.clamp(
        position.minScrollExtent,
        position.maxScrollExtent,
      ));
      if (restore) searchReturnOffset = null;
    });
  }

  void scheduleRead() {
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!mounted ||
          !controller.hasClients ||
          controller.offset > 1 ||
          rows.isEmpty ||
          widget.data['loading'] == true ||
          widget.data['newer'] == true ||
          searching) return;
      final key = rows.last['key'] as String;
      if (lastRead == key || key == widget.data['cursor']) return;
      lastRead = key;
      widget.action('historyRead', key);
    });
  }

  void onScroll() {
    final next = controller.offset > 64;
    if (next != away) setState(() => away = next);
    if (controller.offset <= 1) scheduleRead();
  }

  @override
  void dispose() {
    controller.dispose();
    super.dispose();
  }

  Future<void> confirm(
    String title,
    String body,
    String label,
    String action,
    String id,
  ) async {
    final approved = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(title),
        content: Text(body),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context, false),
            child: const Text('返回'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(context, true),
            child: Text(label),
          ),
        ],
      ),
    );
    if (approved == true && mounted) widget.action(action, id);
  }

  Widget work(Map card) {
    final id = card['id'] as String;
    String intent(String action) => 'historyWork$action:${card['kind']}';
    final progress = (card['progress'] as num?)?.toDouble();
    final title = card['title'] as String;
    return Container(
      decoration: BoxDecoration(
        color: Colors.white,
        borderRadius: BorderRadius.circular(16),
        border: Border.all(color: const Color(0xffe0e5d2)),
      ),
      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              Expanded(
                child: Text(
                  title,
                  maxLines: 2,
                  overflow: TextOverflow.ellipsis,
                  style: const TextStyle(
                    fontSize: 14,
                    height: 20 / 14,
                    fontWeight: FontWeight.w600,
                    color: Color(0xff161811),
                  ),
                ),
              ),
              ConstrainedBox(
                constraints: const BoxConstraints(maxWidth: 108),
                child: StatusPill(
                  [
                    card['status'],
                    if (progress != null) '${(progress * 100).round()}%',
                  ].join(' · '),
                ),
              ),
              IconButton(
                tooltip: '关闭卡片',
                onPressed: () => widget.action(intent('Close'), id),
                icon: const Icon(
                  Icons.close,
                  size: 24,
                  color: Color(0xff737866),
                ),
              ),
            ],
          ),
          const SizedBox(height: 6),
          Wrap(
            crossAxisAlignment: WrapCrossAlignment.center,
            spacing: 8,
            children: [
              if (card['cancel'] == true)
                OutlinedButton(
                  onPressed: () =>
                      confirm('取消任务？', title, '确认取消', intent('Cancel'), id),
                  child: const Text('取消'),
                ),
              if (card['result'] == true)
                FilledButton(
                  onPressed: () => widget.action(intent('Result'), id),
                  child: const Text('打开结果'),
                ),
              TextButton(
                onPressed: () => widget.action(intent('Detail'), id),
                child: const Text('打开详情'),
              ),
            ],
          ),
        ],
      ),
    );
  }

  Widget panel(List links) {
    const labels = {
      'Task': '任务',
      'Background': '后台',
      'Trace': '轨迹',
      'Memory': '记忆',
    };
    void hide(String label, String intent, String id) {
      confirm('隐藏$label？', '仅影响当前会话，不删除电脑上的记录。', '确认隐藏', intent, id);
    }

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        if (widget.data['panelError'] != null)
          StateNotice(widget.data['panelError'], error: true),
        SingleChildScrollView(
          scrollDirection: Axis.horizontal,
          child: Row(
            children: [
              for (final link in links.cast<Map>()) ...[
                TextButton(
                  onLongPress: link['id'] == '' || link['hidden'] == true
                      ? null
                      : () => hide(
                            labels[link['kind']]!,
                            'historyLinkHide:${link['kind']}',
                            link['id'],
                          ),
                  onPressed: () => widget.action(
                    'historyLinkOpen:${link['kind']}',
                    link['id'],
                  ),
                  child: Text(labels[link['kind']]!),
                ),
              ],
              IconButton(
                tooltip: '隐藏当前会话卡',
                onPressed: () => hide('当前会话卡', 'historyHidePanel', ''),
                icon: const Icon(Icons.close, size: 18),
              ),
            ],
          ),
        ),
      ],
    );
  }

  Future<void> showActions(Map row, Offset position) async {
    final overlay =
        Overlay.of(context).context.findRenderObject()! as RenderBox;
    final action = await showMenu<String>(
      context: context,
      position: RelativeRect.fromRect(
        overlay.globalToLocal(position) & Size.zero,
        Offset.zero & overlay.size,
      ),
      items: const [
        PopupMenuItem(value: 'historyCopy', child: Text('复制')),
        PopupMenuItem(value: 'historyQuote', child: Text('引用')),
      ],
    );
    if (mounted && action != null) widget.action(action, row['id']);
  }

  Widget message(List<Map> messages, int index, bool unread, bool latest) {
    final row = messages[index];
    final user = row['role'] == 'user';
    final process = row['role'] == 'process';
    final body = row['body'] as String;
    final live = row['live'] == true;
    final theme = Theme.of(context);
    final media = (row['media'] as List? ?? const []).cast<Map>();
    final actionable = !live && (body.isNotEmpty || media.isNotEmpty);
    final full = row['full'] == true || row['native'] == true;
    final summary = row['summary'] as String? ?? '';
    final expandedActions = row['actions'] == true;
    Widget button(
      String label,
      String action,
      IconData icon, {
      double size = 19,
      Color color = const Color(0xff565a4b),
    }) =>
        SizedBox.square(
          dimension: 36,
          child: IconButton(
            tooltip: label,
            padding: EdgeInsets.zero,
            icon: Icon(icon, size: size, color: color),
            onPressed: () => widget.action(action, row['id']),
          ),
        );
    final above = index > 0 && messages[index - 1]['role'] == 'user';
    final below =
        index + 1 < messages.length && messages[index + 1]['role'] == 'user';
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        if ((row['date'] as String?)?.isNotEmpty == true)
          Center(
            child: Padding(
              padding: const EdgeInsets.only(top: 2, bottom: 18),
              child: Text(
                row['date'],
                style: const TextStyle(
                  fontSize: 12,
                  height: 16 / 12,
                  fontWeight: FontWeight.w500,
                  color: Color(0xff3f8a37),
                ),
              ),
            ),
          ),
        if (unread) const Center(child: StateNotice('以下为未读消息')),
        if (process)
          TextButton.icon(
            onPressed: () => widget.action('historyProcess', row['key']),
            icon: const Icon(Icons.expand_more),
            label: Text(body),
          )
        else ...[
          GestureDetector(
            onLongPressStart: actionable && !latest
                ? (details) => showActions(row, details.globalPosition)
                : null,
            child: Container(
              constraints: const BoxConstraints(maxWidth: 520),
              padding: user
                  ? const EdgeInsets.symmetric(horizontal: 12, vertical: 12)
                  : const EdgeInsets.symmetric(vertical: 4),
              decoration: user
                  ? BoxDecoration(
                      color: const Color(0xebe9efd9),
                      borderRadius: BorderRadius.circular(18).copyWith(
                        topRight: Radius.circular(above ? 4 : 18),
                        bottomRight: Radius.circular(below ? 4 : 18),
                      ),
                    )
                  : null,
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  if (row['quote'] != null)
                    Padding(
                      padding: const EdgeInsets.only(bottom: 6),
                      child: Text(
                        '引用 · ${row['quote']}',
                        style: theme.textTheme.bodySmall,
                        maxLines: 3,
                        overflow: TextOverflow.ellipsis,
                      ),
                    ),
                  if (body.isNotEmpty && row['markdown'] == true && !live)
                    ChatMarkdown(body,
                        style: const TextStyle(
                          fontSize: 16,
                          height: 1.5,
                          color: Color(0xff161811),
                        ))
                  else if (body.isNotEmpty)
                    Text(
                      body,
                      style: const TextStyle(
                        fontSize: 16,
                        height: 1.5,
                        color: Color(0xff161811),
                        letterSpacing: 0,
                      ),
                    ),
                  if (media.isNotEmpty ||
                      row['markdown'] == true ||
                      row['openUi'] != null)
                    ChatMessageMedia(
                      items: media,
                      openUi: row['openUi'] as String?,
                      thumbnails: widget.thumbnails,
                      count: row['mediaCount'] as int? ?? media.length,
                      markdown: row['markdown'] == true,
                      onPreview: () => widget.action('historyMedia', row['id']),
                    ),
                  if (row['delivery'] != null)
                    Text(row['delivery'], style: theme.textTheme.labelSmall),
                  if (live) const StateNotice('正在回复…'),
                  if (row['interrupted'] == true)
                    const StateNotice('回复已中断', error: true),
                ],
              ),
            ),
          ),
          if ((latest && actionable) || full)
            Padding(
              padding: const EdgeInsets.only(top: 4),
              child: Wrap(
                spacing: 2,
                crossAxisAlignment: WrapCrossAlignment.center,
                children: [
                  if (latest && actionable) ...[
                    button(
                      '复制消息',
                      'historyCopy',
                      Icons.content_copy_outlined,
                      size: 18,
                    ),
                    if (expandedActions) ...[
                      button('朗读', 'historySpeak', Icons.volume_up_outlined),
                      if (row['retry'] != false)
                        button('重试', 'historyRetry', Icons.replay_outlined),
                    ],
                    button('引用消息', 'historyQuote', Icons.reply_outlined),
                    if (expandedActions) ...[
                      button('信息', 'historyInfo', Icons.info_outline),
                      button(
                        '删除',
                        'historyDelete',
                        Icons.delete_outline,
                        color: const Color(0xffbf4d4d),
                      ),
                    ],
                  ],
                  if (full)
                    TextButton(
                      onPressed: () => widget.action('historyFull', row['id']),
                      child: const Text('查看全文'),
                    ),
                ],
              ),
            ),
          if (summary.isNotEmpty)
            InkWell(
              onTap: () => widget.action('historyInfo', row['id']),
              child: Padding(
                padding: const EdgeInsets.fromLTRB(4, 6, 4, 0),
                child: Align(
                  alignment: Alignment.centerRight,
                  child: Text(
                    '运行详情 · $summary',
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: const TextStyle(
                      color: Color(0xff737866),
                      fontSize: 11,
                      height: 14 / 11,
                      fontWeight: FontWeight.w500,
                      letterSpacing: 0.2,
                    ),
                  ),
                ),
              ),
            ),
        ],
      ],
    );
  }

  Widget older() {
    final data = widget.data;
    final loading = data['loading'] == true;
    return Column(
      children: [
        if (data['notice'] != null) StateNotice(data['notice']),
        if (loading)
          const StateNotice('正在读取对话…')
        else if (!searching)
          Wrap(
            children: [
              if (data['clipped'] == true && data['olderKey'] != '')
                TextButton(
                  onPressed: () =>
                      widget.action('historyOlder', data['olderKey'] ?? ''),
                  child: const Text('查看更早消息'),
                )
              else if (data['more'] == true)
                TextButton(
                  onPressed: () => widget.action('historyMore'),
                  child: const Text('加载更早消息'),
                ),
            ],
          ),
        if (rows.isEmpty && !loading) const StateNotice('还没有消息'),
      ],
    );
  }

  @override
  Widget build(BuildContext context) {
    final data = widget.data;
    final messages = rows;
    final pending = data['responding'] == true &&
        data['newer'] != true &&
        !searching &&
        !messages.any((message) => message['live'] == true);
    final lastAssistant = messages.lastIndexWhere(
      (row) => row['role'] == 'assistant' && row['body'] != '',
    );
    final unread = messages.indexWhere((m) => m['key'] == data['cursor']);
    return LayoutBuilder(
      builder: (context, box) => Column(
        children: [
          if (data['work'] != null || data['panel'] != null)
            ConstrainedBox(
              constraints: BoxConstraints(maxHeight: box.maxHeight * .48),
              child: SingleChildScrollView(
                primary: false,
                padding: const EdgeInsets.symmetric(
                  horizontal: 12,
                  vertical: 6,
                ),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    if (data['work'] != null) work(data['work']),
                    if (data['panel'] != null) panel(data['panel']),
                  ],
                ),
              ),
            ),
          Expanded(
            child: Stack(
              children: [
                // Older pages append at the far end. This preserves the reader's
                // position while streaming replies naturally stick to offset zero.
                Positioned.fill(
                  child: RefreshIndicator(
                    onRefresh: () async {
                      if (!searching && data['loading'] != true)
                        widget.action('historyRefresh');
                    },
                    child: Align(
                      alignment: Alignment.topCenter,
                      child: ListView.builder(
                        // Short sessions start at the top. Large timelines keep a lazy viewport.
                        shrinkWrap: messages.length * 14 < box.maxHeight,
                        physics: const AlwaysScrollableScrollPhysics(),
                        reverse: true,
                        controller: controller,
                        padding: const EdgeInsets.symmetric(
                          horizontal: 12,
                          vertical: 8,
                        ),
                        itemCount: messages.length + 2,
                        itemBuilder: (context, index) {
                          if (index == 0) {
                            if (data['newer'] == true && !searching) {
                              return Wrap(
                                  alignment: WrapAlignment.center,
                                  children: [
                                    TextButton(
                                      onPressed: () =>
                                          widget.action('historyNewer'),
                                      child: const Text('查看较新消息'),
                                    ),
                                    TextButton(
                                      onPressed: () =>
                                          widget.action('historyTail'),
                                      child: const Text('回到最新'),
                                    ),
                                  ]);
                            }
                            return pending
                                ? const StateNotice('正在回复…')
                                : const SizedBox.shrink();
                          }
                          if (index > messages.length) return older();
                          final i = messages.length - index;
                          final row = messages[i];
                          return KeyedSubtree(
                            key: ValueKey(row['key']),
                            child: Container(
                              decoration: data['searchHit'] == row['key']
                                  ? BoxDecoration(
                                      color: Theme.of(context)
                                          .colorScheme
                                          .primaryContainer
                                          .withValues(alpha: .32),
                                      borderRadius: BorderRadius.circular(9),
                                    )
                                  : null,
                              padding: EdgeInsets.only(
                                top: i == 0 ? 2 : 12,
                                bottom: 2,
                              ),
                              child: message(
                                messages,
                                i,
                                unread >= 0 && i == unread + 1,
                                i == lastAssistant,
                              ),
                            ),
                          );
                        },
                      ),
                    ),
                  ),
                ),
                if (away)
                  Positioned(
                    right: 8,
                    bottom: 8,
                    child: IconButton.filledTonal(
                      tooltip: '回到底部',
                      onPressed: () => controller.jumpTo(0),
                      icon: const Icon(Icons.arrow_downward),
                    ),
                  ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}
