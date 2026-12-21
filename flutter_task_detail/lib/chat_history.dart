// ignore: deprecated_member_use
import 'package:flutter/material.dart';

import 'workspace_ui.dart';

class ChatHistory extends StatefulWidget {
  const ChatHistory({super.key, required this.data, required this.action});

  final Map data;
  final PageAction action;

  @override
  State<ChatHistory> createState() => _ChatHistoryState();
}

class _ChatHistoryState extends State<ChatHistory> {
  final controller = ScrollController();
  bool away = false;
  String? lastRead;

  List<Map> get rows => (widget.data['rows'] as List).cast<Map>();

  @override
  void initState() {
    super.initState();
    controller.addListener(onScroll);
    scheduleRead();
  }

  @override
  void didUpdateWidget(ChatHistory oldWidget) {
    super.didUpdateWidget(oldWidget);
    scheduleRead();
  }

  void scheduleRead() {
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!mounted ||
          !controller.hasClients ||
          controller.offset > 1 ||
          rows.isEmpty ||
          widget.data['loading'] == true) return;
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
        borderRadius: BorderRadius.circular(14),
        border: Border.all(color: const Color(0xffdce6d7)),
      ),
      padding: const EdgeInsets.only(left: 12, right: 4),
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
                  style: Theme.of(context).textTheme.titleSmall,
                ),
              ),
              IconButton(
                tooltip: '关闭卡片',
                onPressed: () => widget.action(intent('Close'), id),
                icon: const Icon(Icons.close, size: 19),
              ),
            ],
          ),
          if (progress != null)
            Padding(
              padding: const EdgeInsets.only(right: 8),
              child: LinearProgressIndicator(value: progress, minHeight: 3),
            ),
          Wrap(
            crossAxisAlignment: WrapCrossAlignment.center,
            spacing: 2,
            children: [
              StatusPill(
                [
                  card['status'],
                  if (progress != null) '${(progress * 100).round()}%',
                ].join(' · '),
              ),
              if (card['cancel'] == true)
                TextButton(
                  onPressed: () =>
                      confirm('取消任务？', title, '确认取消', intent('Cancel'), id),
                  child: const Text('取消任务'),
                ),
              if (card['result'] == true)
                TextButton(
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

  Widget message(Map row, bool unread) {
    final user = row['role'] == 'user';
    final process = row['role'] == 'process';
    final body = row['body'] as String;
    final live = row['live'] == true;
    final theme = Theme.of(context);
    return Column(
      crossAxisAlignment:
          user ? CrossAxisAlignment.end : CrossAxisAlignment.start,
      children: [
        if (unread) const Center(child: StateNotice('以下为未读消息')),
        if (process)
          TextButton.icon(
            onPressed: () => widget.action('native'),
            icon: const Icon(Icons.expand_more),
            label: Text(body),
          )
        else ...[
          Container(
            margin: EdgeInsets.only(
              top: 10,
              left: user ? 34 : 0,
              right: user ? 0 : 8,
            ),
            padding: user
                ? const EdgeInsets.symmetric(horizontal: 14, vertical: 10)
                : null,
            decoration: user
                ? BoxDecoration(
                    color: const Color(0xffe8f1db),
                    borderRadius: BorderRadius.circular(16),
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
                if (body.isNotEmpty)
                  Text(
                    body,
                    style: theme.textTheme.bodyLarge?.copyWith(height: 1.48),
                  ),
                if (row['delivery'] != null)
                  Text(row['delivery'], style: theme.textTheme.labelSmall),
                if (live) const StateNotice('正在回复…'),
                if (row['interrupted'] == true)
                  const StateNotice('回复已中断', error: true),
              ],
            ),
          ),
          Wrap(
            crossAxisAlignment: WrapCrossAlignment.center,
            children: [
              if (!live && body.isNotEmpty) ...[
                IconButton(
                  tooltip: '复制消息',
                  onPressed: () => widget.action('historyCopy', row['id']),
                  icon: const Icon(Icons.copy_outlined, size: 16),
                ),
                IconButton(
                  tooltip: '引用消息',
                  onPressed: () => widget.action('historyQuote', row['id']),
                  icon: const Icon(Icons.format_quote_outlined, size: 20),
                ),
              ],
              if (row['native'] == true || row['interrupted'] == true)
                TextButton(
                  onPressed: () => widget.action('native'),
                  child: const Text('在原版查看'),
                ),
            ],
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
        else
          Wrap(
            children: [
              if (data['clipped'] == true)
                TextButton(
                  onPressed: () => widget.action('native'),
                  child: const Text('在原版查看更早消息'),
                )
              else if (data['more'] == true)
                TextButton(
                  onPressed: () => widget.action('historyMore'),
                  child: const Text('加载更早消息'),
                ),
              TextButton(
                onPressed: () => widget.action('historyRefresh'),
                child: const Text('刷新对话'),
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
        !messages.any((message) => message['live'] == true);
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
                  vertical: 4,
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
                ListView.builder(
                  reverse: true,
                  controller: controller,
                  padding: const EdgeInsets.symmetric(
                    horizontal: 16,
                    vertical: 8,
                  ),
                  itemCount: messages.length + 2,
                  itemBuilder: (context, index) {
                    if (index == 0)
                      return pending
                          ? const StateNotice('正在回复…')
                          : const SizedBox.shrink();
                    if (index > messages.length) return older();
                    final i = messages.length - index;
                    final row = messages[i];
                    return KeyedSubtree(
                      key: ValueKey(row['key']),
                      child: message(row, unread >= 0 && i == unread + 1),
                    );
                  },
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
