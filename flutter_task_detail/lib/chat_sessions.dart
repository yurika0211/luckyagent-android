// ignore: deprecated_member_use
import 'package:flutter/material.dart';

import 'workspace_ui.dart';

class ChatSessions extends StatefulWidget {
  const ChatSessions({super.key, required this.data, required this.action});
  final Map data;
  final PageAction action;

  @override
  State<ChatSessions> createState() => _ChatSessionsState();
}

class _ChatSessionsState extends State<ChatSessions> {
  final expanded = <String>{};
  static const accent = Color(0xff3f8a37);
  static const line = Color(0xffe0e5d2);
  static const secondary = Color(0xff565a4b);
  static const muted = Color(0xff737866);
  static const body = TextStyle(
    fontSize: 14,
    height: 20 / 14,
    color: Color(0xff161811),
    letterSpacing: 0,
  );
  static const label = TextStyle(
    fontSize: 11,
    height: 14 / 11,
    fontWeight: FontWeight.w500,
    letterSpacing: 0.2,
    color: muted,
  );

  late final controller = TextEditingController(text: widget.data['query']);
  String get query => controller.text;

  @override
  void dispose() {
    controller.dispose();
    super.dispose();
  }

  void search(String text) => widget.action('search', text);

  Widget searchBox(bool loading) => Container(
    margin: const EdgeInsets.symmetric(horizontal: 12, vertical: 4),
    padding: const EdgeInsets.only(left: 12),
    constraints: const BoxConstraints(minHeight: 48),
    decoration: BoxDecoration(
      color: Colors.white,
      borderRadius: BorderRadius.circular(10),
    ),
    foregroundDecoration: BoxDecoration(
      border: Border.all(color: line),
      borderRadius: BorderRadius.circular(10),
    ),
    child: Row(
      children: [
        const Icon(Icons.search, size: 20, color: secondary),
        const SizedBox(width: 8),
        Expanded(
          child: TextField(
            controller: controller,
            textInputAction: TextInputAction.search,
            cursorColor: accent,
            style: body,
            decoration: const InputDecoration.collapsed(
              hintText: '搜索会话',
              hintStyle: TextStyle(color: muted),
            ),
            onChanged: (text) =>
                text.isEmpty ? search('') : widget.action('query', text),
            onSubmitted: search,
          ),
        ),
        ValueListenableBuilder(
          valueListenable: controller,
          builder: (context, value, _) => value.text.isEmpty
              ? const SizedBox.shrink()
              : IconButton(
                  tooltip: '清空',
                  icon: const Icon(Icons.close, size: 18, color: secondary),
                  onPressed: clearSearch,
                ),
        ),
        IconButton(
          tooltip: '刷新会话',
          onPressed: loading ? null : () => search(query),
          icon: const Icon(Icons.refresh, size: 24),
        ),
      ],
    ),
  );

  void clearSearch() {
    controller.clear();
    setState(() {});
    search('');
  }

  @override
  Widget build(BuildContext context) {
    final data = widget.data;
    final groups = (data['groups'] as List).cast<Map>();
    final loading = data['loading'] == true;
    final error = data['error'] as String;
    final entries = <Map>[
      for (final group in groups) ...[
        group,
        if (expanded.contains(group['key']))
          ...(group['rows'] as List).cast<Map>(),
      ],
    ];
    return Column(
      children: [
        searchBox(loading),
        if (loading) const LinearProgressIndicator(),
        Expanded(
          child: ListView.builder(
            keyboardDismissBehavior: ScrollViewKeyboardDismissBehavior.onDrag,
            padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 4),
            itemCount: entries.length + 1,
            itemBuilder: (context, index) {
              if (index == 0) {
                return Column(
                  children: [
                    if (data['offline'] == true) const StateNotice('离线，显示上次内容'),
                    if (error.isNotEmpty) ...[
                      StateNotice(error, error: true),
                      TextButton(
                        onPressed: () => search(query),
                        child: const Text('重试'),
                      ),
                    ] else if (entries.isEmpty && !loading) ...[
                      const SizedBox(height: 32),
                      StateNotice(query.trim().isEmpty ? '还没有会话' : '没有匹配的会话'),
                      if (query.trim().isEmpty)
                        TextButton(
                          onPressed: () => widget.action('create'),
                          child: const Text('新建会话'),
                        )
                      else
                        TextButton(
                          onPressed: () {
                            FocusScope.of(context).unfocus();
                            clearSearch();
                          },
                          child: const Text('清空搜索'),
                        ),
                    ],
                  ],
                );
              }
              final item = entries[index - 1];
              return item.containsKey('rows')
                  ? groupHeader(item)
                  : sessionRow(context, item);
            },
          ),
        ),
      ],
    );
  }

  Widget groupHeader(Map group) {
    final key = group['key'] as String;
    final open = expanded.contains(key);
    return Padding(
      key: ValueKey(('group', key)),
      padding: const EdgeInsets.fromLTRB(4, 4, 4, 6),
      child: Row(
        children: [
          Expanded(
            child: InkWell(
              borderRadius: BorderRadius.circular(10),
              onTap: () => setState(() {
                if (open) {
                  expanded.remove(key);
                } else {
                  expanded.add(key);
                }
              }),
              child: ConstrainedBox(
                constraints: const BoxConstraints(minHeight: 24),
                child: Row(
                  children: [
                    Icon(
                      open ? Icons.expand_more : Icons.chevron_right,
                      size: 18,
                      color: secondary,
                      semanticLabel: open ? '收起分组' : '展开分组',
                    ),
                    const SizedBox(width: 4),
                    const Icon(Icons.folder_outlined, size: 16, color: accent),
                    const SizedBox(width: 6),
                    Expanded(
                      child: Text(
                        group['name'],
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: body.copyWith(
                          height: 18 / 14,
                          fontWeight: FontWeight.w600,
                        ),
                      ),
                    ),
                    Text(
                      (group['rows'] as List).length.toString(),
                      style: label,
                    ),
                  ],
                ),
              ),
            ),
          ),
          if (group['canCreate'] == true)
            SizedBox.square(
              dimension: 32,
              child: IconButton(
                padding: EdgeInsets.zero,
                tooltip: '组内新建会话',
                icon: const Icon(Icons.add, size: 16, color: secondary),
                onPressed: () => widget.action('createInGroup', key),
              ),
            ),
        ],
      ),
    );
  }

  Widget sessionRow(BuildContext context, Map row) {
    final id = row['id'] as String;
    final current = row['selected'] == true;
    final unread = row['unread'] == true;
    final working = row['working'] == true;
    final border = current
        ? accent
        : working
        ? const Color(0x733f8a37)
        : line;
    final radius = BorderRadius.circular(8);
    return Padding(
      key: ValueKey(('session', id)),
      padding: const EdgeInsets.only(left: 10, bottom: 2),
      child: Material(
        color: current ? const Color(0xffe9efd9) : Colors.white,
        shape: RoundedRectangleBorder(
          borderRadius: radius,
          side: BorderSide(color: border),
        ),
        child: InkWell(
          borderRadius: radius,
          onTap: () => widget.action('select', id),
          onLongPress: () => widget.action('manage', id),
          child: Container(
            constraints: const BoxConstraints(minHeight: 56),
            padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
            child: Column(
              mainAxisAlignment: MainAxisAlignment.center,
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Row(
                  children: [
                    if (row['pinned'] == true) ...[
                      const Icon(
                        Icons.push_pin_outlined,
                        size: 14,
                        color: accent,
                        semanticLabel: '已置顶',
                      ),
                      const SizedBox(width: 4),
                    ],
                    Expanded(
                      child: Text(
                        row['title'],
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: body.copyWith(
                          fontWeight: current || unread
                              ? FontWeight.w600
                              : FontWeight.normal,
                        ),
                      ),
                    ),
                    if (unread)
                      Text('未读', style: label.copyWith(color: accent)),
                    if (working) ...[
                      const SizedBox(width: 6),
                      Container(
                        decoration: const ShapeDecoration(
                          shape: StadiumBorder(),
                          color: Color(0x243f8a37),
                        ),
                        padding: const EdgeInsets.symmetric(
                          horizontal: 7,
                          vertical: 2,
                        ),
                        child: Row(
                          mainAxisSize: MainAxisSize.min,
                          children: [
                            const SizedBox.square(
                              dimension: 6,
                              child: DecoratedBox(
                                decoration: BoxDecoration(
                                  shape: BoxShape.circle,
                                  color: accent,
                                ),
                              ),
                            ),
                            const SizedBox(width: 4),
                            Text(
                              'Working',
                              maxLines: 1,
                              style: label.copyWith(color: accent),
                            ),
                          ],
                        ),
                      ),
                    ],
                  ],
                ),
                if (row['summary'] != '')
                  Text(
                    row['summary'],
                    maxLines: 1,
                    overflow: TextOverflow.clip,
                    style: const TextStyle(
                      fontSize: 12,
                      height: 16 / 12,
                      color: secondary,
                      letterSpacing: 0,
                    ),
                  ),
                if (row['meta'] != '')
                  Text(
                    row['meta'],
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: label,
                  ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}
