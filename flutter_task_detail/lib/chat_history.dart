import 'dart:async';

// ignore: deprecated_member_use
import 'package:flutter/material.dart';

import 'appearance.dart';
import 'chat_media.dart';
import 'chat_rich_preview.dart';
import 'chat_markdown.dart';
import 'clover_mark.dart';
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
  final expandedUsage = <String>{};
  final viewport = GlobalKey();
  final rowKeys = <String, GlobalKey>{};
  final dateLabel = ValueNotifier<String>('');
  Timer? hideDate;
  bool observingDate = false;
  bool jumping = false;
  String? seenCursor;
  String? lastRead;
  double? searchReturnOffset;
  int scrollRevision = 0;

  // Short timelines are laid out from the top in a shrink-wrapped viewport;
  // longer ones use a lazy, bottom-anchored viewport. The mode is corrected
  // from measured scroll metrics after every layout instead of being guessed
  // from the message count, which laid out every row of most sessions eagerly
  // and flipped mode in the middle of a streaming reply.
  late bool compact;
  bool layoutCheckScheduled = false;

  static const refreshPullThreshold = 72.0;
  static const olderPrefetchExtent = 160.0;
  double refreshPull = 0;
  bool refreshArmed = false;
  Completer<void>? refreshWait;
  Timer? refreshTimer;
  bool refreshAcknowledged = false;
  int refreshTicks = 0;

  // The oldest item sits at maxScrollExtent in the reversed list. Auto-loading
  // one older page there mirrors the native timeline; the key remembers which
  // page was already requested so a failed load does not loop.
  String? olderRequestedKey;

  List<Map> get rows => (widget.data['rows'] as List).cast<Map>();
  bool get searching => isSearching(widget.data);

  bool isSearching(Map data) =>
      data['searching'] == true ||
      (data['searchHit'] as String? ?? '').isNotEmpty;

  bool refreshingIn(Map data) =>
      data['refreshing'] == true ||
      (data['refreshing'] == null && data['loading'] == true);

  @override
  void initState() {
    super.initState();
    // First-frame hint only; the layout check replaces it with the measured
    // answer as soon as the list has been laid out once.
    compact = rows.length <= 12;
    controller.addListener(onScroll);
    scheduleRead();
    scheduleLayoutCheck();
  }

  @override
  void didUpdateWidget(ChatHistory oldWidget) {
    super.didUpdateWidget(oldWidget);
    final data = widget.data;
    final wasSearching = isSearching(oldWidget.data);
    if (oldWidget.data['rows'] != data['rows']) {
      final keys = rows.map((r) => r['key']).whereType<String>().toSet();
      rowKeys.removeWhere((key, _) => !keys.contains(key));
      expandedUsage.retainAll(keys);
    }
    if (searching && !wasSearching && controller.hasClients) {
      searchReturnOffset ??= controller.offset;
    }
    final searchClosed = wasSearching && !searching;
    if (searchClosed ||
        oldWidget.data['window'] != data['window'] ||
        oldWidget.data['searchHit'] != data['searchHit']) {
      repositionAfterLayout(restore: searchClosed);
    }
    if (data['olderKey'] != oldWidget.data['olderKey'] ||
        data['clipped'] != oldWidget.data['clipped'] ||
        data['more'] != oldWidget.data['more']) {
      olderRequestedKey = null;
    }
    if (refreshWait != null && !refreshWait!.isCompleted) {
      refreshTicks++;
      if (refreshingIn(data)) refreshAcknowledged = true;
      if (refreshAcknowledged && !refreshingIn(data)) {
        finishRefresh();
      } else if (!refreshAcknowledged && refreshTicks >= 3) {
        // The host had nothing to refresh, or answered without a loading
        // snapshot; do not keep the indicator waiting.
        finishRefresh();
      }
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
    if (controller.offset <= 1 && !jumping) scheduleRead();
    maybeLoadOlder();
  }

  void scheduleLayoutCheck() {
    if (layoutCheckScheduled) return;
    layoutCheckScheduled = true;
    WidgetsBinding.instance.addPostFrameCallback((_) {
      layoutCheckScheduled = false;
      if (!mounted || !controller.hasClients) return;
      final fits = controller.position.maxScrollExtent <= 0.0;
      if (fits != compact) {
        setState(() => compact = fits);
        return;
      }
      maybeLoadOlder();
    });
  }

  void maybeLoadOlder() {
    if (jumping) return;
    if (!mounted || !controller.hasClients || searching) return;
    final data = widget.data;
    if (data['loading'] == true || rows.isEmpty) return;
    final position = controller.position;
    if (position.maxScrollExtent <= 0.0) return;
    if (position.pixels < position.maxScrollExtent - olderPrefetchExtent) {
      // Only re-arm once the reader has actually left the oldest edge.
      if (position.pixels <
          position.maxScrollExtent - olderPrefetchExtent * 2) {
        olderRequestedKey = null;
      }
      return;
    }
    final olderKey = data['olderKey'] as String? ?? '';
    final clipped = data['clipped'] == true && olderKey.isNotEmpty;
    final more = data['more'] == true;
    if (clipped) {
      if (olderRequestedKey == olderKey) return;
      olderRequestedKey = olderKey;
      widget.action('historyOlder', olderKey);
    } else if (more) {
      if (olderRequestedKey == 'more') return;
      olderRequestedKey = 'more';
      widget.action('historyMore');
    }
  }

  // Measure the mounted rows. Estimated heights drift on long Markdown.
  void updateDate() {
    final box = viewport.currentContext?.findRenderObject() as RenderBox?;
    if (box == null || !box.hasSize) return;
    for (final row in rows) {
      if (row['day'] == null) continue;
      final item =
          rowKeys[row['key']]?.currentContext?.findRenderObject() as RenderBox?;
      if (item == null || !item.hasSize) continue;
      final y = item.localToGlobal(Offset.zero, ancestor: box).dy;
      if (y + item.size.height > 0 && y < box.size.height) {
        dateLabel.value = row['day'];
        return;
      }
    }
    dateLabel.value = '';
  }

  Future<void> jump(int cursorIndex) async {
    if (jumping || !controller.hasClients) return;
    final cursor = widget.data['cursor'] as String?;
    if (cursorIndex < 0 ||
        cursorIndex + 1 >= rows.length ||
        seenCursor == cursor) {
      controller.jumpTo(0);
      return;
    }
    final target = rows[cursorIndex + 1]['key'];
    jumping = true;
    try {
      // Advance a viewport at a time until the lazy list mounts the unread row.
      for (var i = 0;
          i < 160 && mounted && controller.hasClients && jumping;
          i++) {
        if (widget.data['cursor'] != cursor || searching) return;
        final anchor = rowKeys[target]?.currentContext;
        if (anchor != null) {
          seenCursor = cursor;
          await Scrollable.ensureVisible(anchor,
              alignment: 1, duration: const Duration(milliseconds: 180));
          return;
        }
        final first =
            rows.indexWhere((r) => rowKeys[r['key']]?.currentContext != null);
        final index = rows.indexWhere((r) => r['key'] == target);
        if (first < 0 || index < 0) return;
        final pos = controller.position;
        final step = pos.viewportDimension * .85 * (first > index ? 1 : -1);
        final next = (pos.pixels + step).clamp(0.0, pos.maxScrollExtent);
        if (next == pos.pixels) break;
        controller.jumpTo(next);
        await WidgetsBinding.instance.endOfFrame;
      }
    } finally {
      jumping = false;
    }
  }

  bool onScrollNotification(ScrollNotification notification) {
    if (notification.depth != 0 || searching) return false;
    final metrics = notification.metrics;
    if (notification is ScrollStartNotification &&
        notification.dragDetails != null) {
      jumping = false;
      hideDate?.cancel();
      observingDate = true;
    }
    if (observingDate && notification is ScrollUpdateNotification) updateDate();
    if (notification is ScrollEndNotification) {
      observingDate = false;
      hideDate?.cancel();
      hideDate =
          Timer(const Duration(milliseconds: 500), () => dateLabel.value = '');
      final armed = refreshArmed;
      refreshPull = 0;
      if (armed) {
        setState(() => refreshArmed = false);
        unawaited(startRefresh());
      }
      return false;
    }
    if (metrics.axisDirection != AxisDirection.up) return false;
    if (notification is OverscrollNotification) {
      // In the reversed list the oldest message sits at maxScrollExtent and
      // the newest at offset zero. Pulling further down past the oldest edge
      // is the refresh gesture; overscroll at the newest edge is ignored.
      if (metrics.pixels >= metrics.maxScrollExtent &&
          notification.overscroll > 0) {
        pullRefreshBy(notification.overscroll);
      } else if (refreshPull > 0) {
        resetPull();
      }
    } else if (notification is ScrollUpdateNotification &&
        metrics.pixels < metrics.maxScrollExtent &&
        refreshPull > 0) {
      resetPull();
    }
    return false;
  }

  void pullRefreshBy(double distance) {
    if (distance <= 0) return;
    refreshPull += distance;
    if (!refreshArmed && refreshPull >= refreshPullThreshold) {
      setState(() => refreshArmed = true);
    }
  }

  void resetPull() {
    refreshPull = 0;
    if (refreshArmed) setState(() => refreshArmed = false);
  }

  Future<void> startRefresh() {
    final pending = refreshWait;
    if (pending != null) {
      if (!pending.isCompleted) return pending.future;
      refreshWait = null;
    }
    if (searching || widget.data['loading'] == true) return Future.value();
    final waiting = Completer<void>();
    refreshWait = waiting;
    refreshAcknowledged = false;
    refreshTicks = 0;
    setState(() {});
    widget.action('historyRefresh');
    refreshTimer?.cancel();
    refreshTimer = Timer(const Duration(seconds: 12), () {
      if (!mounted || refreshWait != waiting) return;
      setState(finishRefresh);
    });
    return waiting.future;
  }

  void finishRefresh() {
    refreshTimer?.cancel();
    refreshTimer = null;
    final waiting = refreshWait;
    refreshWait = null;
    refreshAcknowledged = false;
    refreshTicks = 0;
    if (waiting != null && !waiting.isCompleted) waiting.complete();
  }

  @override
  void dispose() {
    hideDate?.cancel();
    dateLabel.dispose();
    refreshTimer?.cancel();
    final waiting = refreshWait;
    refreshWait = null;
    if (waiting != null && !waiting.isCompleted) waiting.complete();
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
    final theme = Theme.of(context);
    final colors = theme.colorScheme;
    final appearance = CloverAppearance.of(context);
    return Container(
      decoration: BoxDecoration(
        color: colors.surface.withValues(
          alpha: appearance.wallpaper ? appearance.cardOpacity : 1,
        ),
        borderRadius: BorderRadius.circular(CloverRadii.card),
        border: Border.all(
            color: colors.outlineVariant, width: CloverRadii.hairline),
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
                  style: theme.textTheme.titleSmall
                      ?.copyWith(color: colors.onSurface),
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
                icon:
                    Icon(Icons.close, size: 24, color: colors.onSurfaceVariant),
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
      items: [
        const PopupMenuItem(value: 'historyQuote', child: Text('引用')),
        const PopupMenuItem(value: 'historyCopy', child: Text('复制')),
        if ((row['body'] as String).isNotEmpty)
          const PopupMenuItem(value: 'historyFull', child: Text('选择文字')),
        if (row['markdown'] == true)
          const PopupMenuItem(value: 'historyMedia', child: Text('查看格式化消息')),
        const PopupMenuItem(value: 'historyInfo', child: Text('信息')),
        const PopupMenuItem(value: 'historyDelete', child: Text('删除')),
      ],
    );
    if (mounted && action != null) widget.action(action, row['id']);
  }

  Future<void> retryInterrupted(Map row) async {
    final choice = await showDialog<String>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('重试这条回复'),
        content: const Text('可以整轮重发，也可以把已显示的半截作为上下文继续。'),
        actions: [
          TextButton(
              onPressed: () => Navigator.pop(context), child: const Text('取消')),
          if ((row['body'] as String).trim().isNotEmpty)
            TextButton(
                onPressed: () => Navigator.pop(context, 'historyContinue'),
                child: const Text('从半截继续')),
          TextButton(
              onPressed: () => Navigator.pop(context, 'historyRetry'),
              child: const Text('整轮重发')),
        ],
      ),
    );
    if (mounted &&
        choice != null &&
        rows.any((r) =>
            r['id'] == row['id'] &&
            r['interrupted'] == true &&
            r['body'] == row['body'])) {
      widget.action(choice, row['id']);
    }
  }

  // Keep a visible reader for syntax the inline renderer cannot handle.
  // Simple Markdown remains accessible via the long-press menu.
  static final fullReaderSyntax = RegExp(
    r'^\s*(?:\||~{3}|\x60{3})|\]\(|__|<\w|\$|\|\s*:?-{3}',
    multiLine: true,
  );

  // Keep the cached subtree on its mounted cell, never on the history window.
  // Every visual input outside the row must participate in invalidation.
  Widget messageCell(List<Map> messages, int index, bool unread, bool latest) {
    final row = messages[index];
    final above = index > 0 && messages[index - 1]['role'] == 'user';
    final below =
        index + 1 < messages.length && messages[index + 1]['role'] == 'user';
    return _MessageCell(
      revision: (
        row,
        unread,
        latest,
        above,
        below,
        widget.data['bubbleOpacity'],
        expandedUsage.contains(row['key']),
        widget.thumbnails,
        Theme.of(context),
      ),
      childBuilder: () => message(row, unread, latest, above, below),
    );
  }

  Widget message(Map row, bool unread, bool latest, bool above, bool below) {
    final user = row['role'] == 'user';
    final process = row['role'] == 'process';
    final body = row['body'] as String;
    final live = row['live'] == true;
    final theme = Theme.of(context);
    final colors = theme.colorScheme;
    final appearance = CloverAppearance.of(context);
    final prose = appearance.prose.body.copyWith(
      color: user ? appearance.tones.onUserBubble : colors.onSurface,
      height: 1.5,
    );
    final markdown = row['markdown'] == true;
    final showReader = markdown && (fullReaderSyntax.hasMatch(body) || live);
    final media = (row['media'] as List? ?? const []).cast<Map>();
    final actionable = !live && (body.isNotEmpty || media.isNotEmpty);
    final full = row['full'] == true || row['native'] == true;
    final summary = row['summary'] as String? ?? '';
    final expandedActions = row['actions'] == true;
    final cards = (row['cards'] as List? ?? const []).cast<Map>();
    final usage = row['usage'] as String? ?? '';
    final system = row['role'] == 'system';
    Widget button(
      String label,
      String action,
      IconData icon, {
      double size = 19,
      Color? color,
    }) =>
        SizedBox.square(
          dimension: 36,
          child: IconButton(
            tooltip: label,
            padding: EdgeInsets.zero,
            icon:
                Icon(icon, size: size, color: color ?? colors.onSurfaceVariant),
            onPressed: () => widget.action(action, row['id']),
          ),
        );
    return Column(
      // Compose lays out message bodies at the leading edge. Only the
      // full-width run summary is end-aligned.
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        if ((row['date'] as String?)?.isNotEmpty == true)
          Center(
            child: Padding(
              padding: const EdgeInsets.only(top: 2, bottom: 14.5),
              child: Text(
                row['date'],
                style: cloverNumeric(theme.textTheme.labelMedium
                    ?.copyWith(color: colors.primary)),
              ),
            ),
          ),
        if (unread) const Center(child: StateNotice('以下为未读消息')),
        if (process)
          Padding(
            padding: const EdgeInsets.only(left: 14),
            child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  InkWell(
                    onTap: () => widget.action('historyProcess', row['key']),
                    child: Padding(
                      padding: const EdgeInsets.symmetric(vertical: 6),
                      child: Row(children: [
                        Icon(Icons.circle,
                            size: 12,
                            color: row['working'] == true
                                ? colors.primary
                                : colors.onSurfaceVariant),
                        const SizedBox(width: 8),
                        Expanded(
                            child: Text(body,
                                maxLines: 1,
                                overflow: TextOverflow.ellipsis,
                                style: theme.textTheme.labelMedium)),
                        const Icon(Icons.chevron_right,
                            size: 18, semanticLabel: '查看思考过程'),
                      ]),
                    ),
                  ),
                  if (row['round'] != null) _CurrentRound(text: row['round']),
                ]),
          )
        else ...[
          GestureDetector(
            onLongPressStart: actionable && (!latest || markdown)
                ? (details) => showActions(row, details.globalPosition)
                : null,
            child: Container(
              constraints: const BoxConstraints(maxWidth: 520),
              padding: user
                  ? const EdgeInsets.symmetric(horizontal: 12, vertical: 10)
                  : const EdgeInsets.symmetric(vertical: 4),
              decoration: user
                  ? BoxDecoration(
                      color: appearance.tones.userBubble.withValues(
                          alpha: ((widget.data['bubbleOpacity'] as num? ?? 92) /
                                  100)
                              .clamp(0.0, 1.0)),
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
                  if (row['role'] == 'search')
                    Text('搜索结果', style: theme.textTheme.labelSmall),
                  if (system)
                    Text(body,
                        style: theme.textTheme.bodySmall
                            ?.copyWith(color: colors.onSurfaceVariant))
                  else if (body.isNotEmpty && row['markdown'] == true && !live)
                    ChatMarkdown(body, style: prose)
                  else if (body.isNotEmpty)
                    Text(body, style: prose),
                  for (final card in cards)
                    Padding(
                      padding: const EdgeInsets.only(top: 8),
                      child: ChatInteractiveCard(
                        node: card,
                        action: (name, [value = '']) {
                          final event = switch (name) {
                            'richChoice' => 'inlineChoice',
                            'richCitation' => 'inlineCitation',
                            _ => 'inlineNode',
                          };
                          widget.action(
                              '$event:${row['guard']}:$value', row['id']);
                        },
                      ),
                    ),
                  if (media.isNotEmpty || showReader || row['openUi'] != null)
                    ChatMessageMedia(
                      items: media,
                      openUi:
                          cards.isEmpty ? row['openUi'] as String? : '查看完整卡片',
                      thumbnails: widget.thumbnails,
                      count: row['mediaCount'] as int? ?? media.length,
                      markdown: showReader,
                      onPreview: () => widget.action('historyMedia', row['id']),
                    ),
                  if (row['delivery'] != null)
                    Wrap(
                        crossAxisAlignment: WrapCrossAlignment.center,
                        children: [
                          Text(row['delivery'],
                              style: theme.textTheme.labelSmall
                                  ?.copyWith(color: colors.error)),
                          if (row['failedId'] != null)
                            TextButton(
                                onPressed: () => widget.action(
                                    'queueRetry', row['failedId']),
                                child: const Text('重试')),
                        ]),
                  if (live) const StateNotice('正在回复…'),
                  if (row['interrupted'] == true)
                    Wrap(
                        crossAxisAlignment: WrapCrossAlignment.center,
                        children: [
                          Text('回复中断',
                              style: theme.textTheme.labelSmall
                                  ?.copyWith(color: colors.error)),
                          if (!live && row['retry'] == true)
                            TextButton(
                                onPressed: () => retryInterrupted(row),
                                child: const Text('重试')),
                        ]),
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
                        color: colors.error,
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
              onTap: usage.isEmpty
                  ? () => widget.action('historyInfo', row['id'])
                  : () => setState(() {
                        if (!expandedUsage.remove(row['key']))
                          expandedUsage.add(row['key']);
                      }),
              child: Padding(
                padding: const EdgeInsets.fromLTRB(4, 4, 4, 0),
                child: Align(
                  alignment: Alignment.centerRight,
                  child: Text(
                    '运行详情 · $summary',
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: cloverNumeric(theme.textTheme.labelSmall
                        ?.copyWith(color: colors.onSurfaceVariant)),
                  ),
                ),
              ),
            ),
          if (usage.isNotEmpty && expandedUsage.contains(row['key']))
            Align(
                alignment: Alignment.centerRight,
                child: Text(usage,
                    textAlign: TextAlign.right,
                    style: cloverNumeric(theme.textTheme.labelSmall
                        ?.copyWith(color: colors.onSurfaceVariant)))),
        ],
      ],
    );
  }

  Widget older() {
    final data = widget.data;
    final loading = data['loading'] == true;
    final loadingMore = data['loadingMore'] == true;
    final refreshing = data['refreshing'] == true;
    return Column(
      children: [
        if (data['notice'] != null && rows.isEmpty) StateNotice(data['notice']),
        if (data['initial'] == true)
          _InitialHistoryWait(onRetry: () => widget.action('historyRetryLoad'))
        else if (loading && !loadingMore && !refreshing)
          const Row(
            mainAxisAlignment: MainAxisAlignment.center,
            children: [
              CloverMark(size: 18),
              SizedBox(width: 8),
              StateNotice('正在读取对话…'),
            ],
          )
        else if (!searching && !loading && !refreshing)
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

  Widget refreshBanner(BuildContext context) {
    final data = widget.data;
    final refreshing = data['refreshing'] == true || refreshWait != null;
    final loadingMore = data['loadingMore'] == true;
    final String? label = refreshing
        ? '正在刷新'
        : loadingMore
            ? '正在读取更早的对话'
            : refreshArmed
                ? '松开刷新'
                : null;
    // Keep a positioned child so the enclosing Stack still sizes itself from
    // its constraints instead of from non-positioned children.
    if (label == null) {
      return const Positioned.fill(child: SizedBox.shrink());
    }
    final busy = refreshing || loadingMore;
    final theme = Theme.of(context);
    return Positioned(
      top: 6,
      left: 0,
      right: 0,
      child: IgnorePointer(
        child: Center(
          child: DecoratedBox(
            decoration: BoxDecoration(
              color: theme.colorScheme.surfaceContainerHighest
                  .withValues(alpha: .94),
              borderRadius: BorderRadius.circular(CloverRadii.pill),
            ),
            child: Padding(
              padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 6),
              child: Row(
                mainAxisSize: MainAxisSize.min,
                children: [
                  if (busy) ...[
                    const CloverMark(size: 18),
                    const SizedBox(width: 8),
                  ],
                  Text(label, style: theme.textTheme.labelSmall),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final data = widget.data;
    scheduleLayoutCheck();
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
              key: viewport,
              children: [
                // Older pages append at the far end. This preserves the reader's
                // position while streaming replies naturally stick to offset zero.
                Positioned.fill(
                  child: NotificationListener<ScrollNotification>(
                    onNotification: onScrollNotification,
                    child: Align(
                      alignment: Alignment.topCenter,
                      child: ListView.builder(
                        // Short sessions start at the top once measured; large
                        // timelines keep a lazy viewport.
                        shrinkWrap: compact,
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
                            key: rowKeys.putIfAbsent(
                                row['key'], () => GlobalKey()),
                            child: Container(
                              decoration: data['searchHit'] == row['key']
                                  ? BoxDecoration(
                                      color: Theme.of(context)
                                          .colorScheme
                                          .primaryContainer
                                          .withValues(alpha: .32),
                                      borderRadius: BorderRadius.circular(
                                          CloverRadii.nested),
                                    )
                                  : null,
                              padding: EdgeInsets.only(
                                top: i == 0 ? 2 : 12,
                                bottom: 2,
                              ),
                              child: messageCell(
                                messages,
                                i,
                                unread >= 0 && i == unread + 1,
                                row['actions'] as bool? ??
                                    (i == lastAssistant &&
                                        data['newer'] != true),
                              ),
                            ),
                          );
                        },
                      ),
                    ),
                  ),
                ),
                Positioned(
                    top: 8,
                    left: 0,
                    right: 0,
                    child: IgnorePointer(
                      child: ValueListenableBuilder<String>(
                        valueListenable: dateLabel,
                        builder: (context, label, _) => label.isEmpty
                            ? const SizedBox.shrink()
                            : Center(
                                child: Material(
                                    color: Theme.of(context)
                                        .colorScheme
                                        .surfaceContainerHigh
                                        .withValues(alpha: .94),
                                    borderRadius:
                                        BorderRadius.circular(CloverRadii.pill),
                                    child: Padding(
                                        padding: const EdgeInsets.symmetric(
                                            horizontal: 12, vertical: 4),
                                        child: Text(label,
                                            style: Theme.of(context)
                                                .textTheme
                                                .labelMedium))),
                              ),
                      ),
                    )),
                if (away)
                  Positioned(
                    right: 8,
                    bottom: 8,
                    child: IconButton.filledTonal(
                      tooltip: '回到底部',
                      onPressed: () => jump(unread),
                      icon: Badge.count(
                        isLabelVisible:
                            unread >= 0 && unread + 1 < messages.length,
                        count: messages.length - unread - 1,
                        child: const Icon(Icons.expand_more),
                      ),
                    ),
                  ),
                if (data['notice'] != null && messages.isNotEmpty)
                  Positioned(
                      top: 36,
                      left: 12,
                      right: 12,
                      child: IgnorePointer(
                          child: Center(
                        child: Material(
                            color: Theme.of(context)
                                .colorScheme
                                .surface
                                .withValues(alpha: .94),
                            borderRadius:
                                BorderRadius.circular(CloverRadii.pill),
                            child: Padding(
                                padding: const EdgeInsets.symmetric(
                                    horizontal: 12, vertical: 6),
                                child: Text(data['notice'],
                                    maxLines: 1,
                                    overflow: TextOverflow.ellipsis,
                                    style: Theme.of(context)
                                        .textTheme
                                        .bodySmall))),
                      ))),
                refreshBanner(context),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

class _MessageCell extends StatefulWidget {
  const _MessageCell({required this.revision, required this.childBuilder});

  final Record revision;
  final Widget Function() childBuilder;

  @override
  State<_MessageCell> createState() => _MessageCellState();
}

class _MessageCellState extends State<_MessageCell> {
  Widget? child;

  @override
  void didUpdateWidget(_MessageCell oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.revision != widget.revision) child = null;
  }

  @override
  Widget build(BuildContext context) => child ??= widget.childBuilder();
}

class _InitialHistoryWait extends StatefulWidget {
  const _InitialHistoryWait({required this.onRetry});
  final VoidCallback onRetry;
  @override
  State<_InitialHistoryWait> createState() => _InitialHistoryWaitState();
}

class _InitialHistoryWaitState extends State<_InitialHistoryWait> {
  late final Timer timer;
  bool timedOut = false;

  @override
  void initState() {
    super.initState();
    timer = Timer(
        const Duration(seconds: 8), () => setState(() => timedOut = true));
  }

  @override
  void dispose() {
    timer.cancel();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => Column(children: [
        const CloverMark(size: 42),
        const StateNotice('正在读取这轮对话'),
        const Text('连上后会显示上次的对话'),
        if (timedOut)
          TextButton(onPressed: widget.onRetry, child: const Text('重试')),
      ]);
}

class _CurrentRound extends StatefulWidget {
  const _CurrentRound({required this.text});
  final String text;

  @override
  State<_CurrentRound> createState() => _CurrentRoundState();
}

class _CurrentRoundState extends State<_CurrentRound> {
  final controller = ScrollController();

  @override
  void initState() {
    super.initState();
    follow();
  }

  @override
  void didUpdateWidget(_CurrentRound oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.text != widget.text) follow();
  }

  void follow() {
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted && controller.hasClients)
        controller.jumpTo(controller.position.maxScrollExtent);
    });
  }

  @override
  void dispose() {
    controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => Container(
        constraints: const BoxConstraints(maxHeight: 160),
        decoration: BoxDecoration(
          borderRadius: BorderRadius.circular(12),
          color: Theme.of(context).colorScheme.surfaceContainerHighest,
        ),
        child: Scrollbar(
            controller: controller,
            child: SingleChildScrollView(
              controller: controller,
              padding: const EdgeInsets.all(10),
              child: Text(widget.text,
                  style: CloverAppearance.of(context).prose.compact),
            )),
      );
}
