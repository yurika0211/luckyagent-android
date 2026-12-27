import 'dart:async';

// ignore: deprecated_member_use
import 'package:flutter/material.dart';

import 'appearance.dart';
import 'chat_media.dart';
import 'chat_markdown.dart';
import 'clover_mark.dart';
import 'workspace_ui.dart';

class ChatHistory extends StatefulWidget {
  const ChatHistory({
    super.key,
    required this.data,
    required this.action,
    this.thumbnails = const {},
    this.messageFooter,
  });

  final Map data;
  final PageAction action;
  final Map thumbnails;
  final Widget? Function(String body)? messageFooter;

  @override
  State<ChatHistory> createState() => _ChatHistoryState();
}

class _ChatHistoryState extends State<ChatHistory> {
  final controller = ScrollController();
  bool away = false;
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
    if (controller.offset <= 1) scheduleRead();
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

  bool onScrollNotification(ScrollNotification notification) {
    if (notification.depth != 0 || searching) return false;
    final metrics = notification.metrics;
    if (notification is ScrollEndNotification) {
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
        const PopupMenuItem(value: 'historyCopy', child: Text('复制')),
        if (widget.data['canQuote'] != false)
          const PopupMenuItem(value: 'historyQuote', child: Text('引用')),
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
    final colors = theme.colorScheme;
    final appearance = CloverAppearance.of(context);
    final prose = appearance.prose.body.copyWith(
      color: user ? appearance.tones.onUserBubble : colors.onSurface,
    );
    final media = (row['media'] as List? ?? const []).cast<Map>();
    final actionable = !live && (body.isNotEmpty || media.isNotEmpty);
    final full = row['full'] == true || row['native'] == true;
    final formattedPreview =
        row['markdown'] == true && widget.data['formattedPreview'] != false;
    final summary = row['summary'] as String? ?? '';
    final expandedActions = row['actions'] == true;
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
                style: cloverNumeric(theme.textTheme.labelMedium
                    ?.copyWith(color: colors.primary)),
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
                      color: appearance.tones.userBubble.withValues(alpha: .92),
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
                    ChatMarkdown(body, style: prose)
                  else if (body.isNotEmpty)
                    Text(body, style: prose),
                  if (!live && body.isNotEmpty)
                    if (widget.messageFooter?.call(body) case final footer?)
                      footer,
                  if (media.isNotEmpty ||
                      formattedPreview ||
                      row['openUi'] != null)
                    ChatMessageMedia(
                      items: media,
                      openUi: row['openUi'] as String?,
                      thumbnails: widget.thumbnails,
                      count: row['mediaCount'] as int? ?? media.length,
                      markdown: formattedPreview,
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
                    if (widget.data['canQuote'] != false)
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
              onTap: () => widget.action('historyInfo', row['id']),
              child: Padding(
                padding: const EdgeInsets.fromLTRB(4, 6, 4, 0),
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
        if (data['notice'] != null) StateNotice(data['notice']),
        if (loading && !loadingMore && !refreshing)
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
                            key: ValueKey(row['key']),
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
                refreshBanner(context),
              ],
            ),
          ),
        ],
      ),
    );
  }
}
