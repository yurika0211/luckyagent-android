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
  late String query = widget.data['query'];

  void search(String text) {
    query = text;
    widget.action('search', text);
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
        Padding(
          padding: const EdgeInsets.fromLTRB(12, 8, 4, 8),
          child: Row(
            children: [
              Expanded(
                child: SearchField(
                  value: query,
                  hint: '搜索会话',
                  onChanged: (text) {
                    query = text;
                    if (text.isEmpty) {
                      search('');
                    } else {
                      widget.action('query', text);
                    }
                  },
                  onSubmitted: search,
                ),
              ),
              IconButton(
                tooltip: '刷新会话',
                onPressed: loading ? null : () => search(query),
                icon: const Icon(Icons.refresh),
              ),
            ],
          ),
        ),
        if (loading) const LinearProgressIndicator(),
        Expanded(
          child: ListView.builder(
            keyboardDismissBehavior: ScrollViewKeyboardDismissBehavior.onDrag,
            padding: const EdgeInsets.symmetric(horizontal: 10),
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
                            setState(() => query = '');
                            search('');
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
    return ListTile(
      key: ValueKey(('group', key)),
      contentPadding: EdgeInsets.zero,
      leading: Icon(open ? Icons.expand_more : Icons.chevron_right),
      title: Row(
        children: [
          Flexible(
            child: Text(
              group['name'],
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
            ),
          ),
          const SizedBox(width: 8),
          Text((group['rows'] as List).length.toString()),
        ],
      ),
      trailing: group['canCreate'] == true
          ? IconButton(
              tooltip: '组内新建会话',
              icon: const Icon(Icons.add),
              onPressed: () => widget.action('createInGroup', key),
            )
          : null,
      onTap: () => setState(() {
        if (open) {
          expanded.remove(key);
        } else {
          expanded.add(key);
        }
      }),
    );
  }

  Widget sessionRow(BuildContext context, Map row) {
    final id = row['id'] as String;
    final current = row['selected'] == true;
    final unread = row['unread'] == true;
    final colors = Theme.of(context).colorScheme;
    final text = Theme.of(context).textTheme;
    return Padding(
      key: ValueKey(('session', id)),
      padding: const EdgeInsets.only(left: 10, bottom: 5),
      child: Material(
        color: current ? colors.primaryContainer : Colors.white,
        borderRadius: BorderRadius.circular(10),
        child: InkWell(
          borderRadius: BorderRadius.circular(10),
          onTap: () => widget.action('select', id),
          onLongPress: () => widget.action('manage', id),
          child: ConstrainedBox(
            constraints: const BoxConstraints(minHeight: 56),
            child: Padding(
              padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 9),
              child: Column(
                mainAxisAlignment: MainAxisAlignment.center,
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    children: [
                      if (row['pinned'] == true)
                        const Icon(
                          Icons.push_pin,
                          size: 15,
                          semanticLabel: '置顶',
                        ),
                      Expanded(
                        child: Text(
                          row['title'],
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: text.titleSmall?.copyWith(
                            fontWeight: current || unread
                                ? FontWeight.bold
                                : FontWeight.normal,
                          ),
                        ),
                      ),
                    ],
                  ),
                  if (row['summary'] != '')
                    Text(
                      row['summary'],
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: text.bodySmall,
                    ),
                  Wrap(
                    spacing: 8,
                    children: [
                      if (unread)
                        Text(
                          '未读',
                          style: text.labelSmall?.copyWith(
                            color: colors.primary,
                          ),
                        ),
                      if (row['working'] == true)
                        Text(
                          '运行中',
                          style: text.labelSmall?.copyWith(
                            color: colors.primary,
                          ),
                        ),
                      if (row['meta'] != '')
                        Text(
                          row['meta'],
                          style: text.labelSmall?.copyWith(
                            color: colors.onSurfaceVariant,
                          ),
                        ),
                    ],
                  ),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }
}
