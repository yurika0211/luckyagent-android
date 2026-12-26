import 'dart:convert';

// ignore: deprecated_member_use
import 'package:flutter/material.dart';

import 'appearance.dart';
import 'clover_mark.dart';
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
  ThemeData get theme => Theme.of(context);
  ColorScheme get colors => theme.colorScheme;
  TextStyle get body =>
      theme.textTheme.bodyMedium!.copyWith(color: colors.onSurface);
  TextStyle get label =>
      theme.textTheme.labelSmall!.copyWith(color: colors.onSurfaceVariant);

  late final controller = TextEditingController(text: widget.data['query']);
  String get query => controller.text;

  @override
  void dispose() {
    controller.dispose();
    super.dispose();
  }

  void search(String text) => widget.action('search', text);

  void submit(String name, String target, String original, [String text = '']) {
    if (!mounted) return;
    widget.action(
      name,
      jsonEncode({'target': target, 'text': text.trim(), 'original': original}),
    );
  }

  Future<void> create([Map? group]) async {
    final project = group?['newProject'] ?? '';
    final title = await showDialog<String>(
      context: context,
      builder: (_) => _SessionEditor(
        title: project == '' ? '新建会话' : '在「$project」新建',
        create: true,
      ),
    );
    if (title != null)
      submit('create', group?['key'] ?? '', group?['name'] ?? '', title);
  }

  Future<void> manage(Map row) async {
    final String id = row['id'];
    final String title = row['editTitle'] ?? row['title'];
    final pinned = row['pinned'] == true;
    final choice = await showDialog<String>(
      context: context,
      builder: (ctx) => AlertDialog(
        scrollable: true,
        insetPadding: const EdgeInsets.all(12),
        title: Text(title, maxLines: 3, overflow: TextOverflow.ellipsis),
        content: Column(
          children: [
            for (final option in {
              'pin': pinned ? '取消置顶' : '置顶',
              if (row['fixedRole'] != true) 'project': '项目分类',
              'rename': '修改名称',
              'delete': '删除会话',
            }.entries)
              TextButton(
                onPressed: () => Navigator.pop(ctx, option.key),
                child: Text(option.value),
              ),
          ],
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(ctx),
            child: const Text('取消'),
          ),
        ],
      ),
    );
    if (!mounted || choice == null) return;
    if (choice == 'pin') {
      submit(choice, id, pinned.toString());
      return;
    }
    if (choice == 'delete') {
      final confirmed = await showDialog<bool>(
        context: context,
        builder: (ctx) => AlertDialog(
          scrollable: true,
          insetPadding: const EdgeInsets.all(12),
          title: const Text('删除会话'),
          content: Text('删除「$title」后，服务端记录和本地缓存都会去掉。'),
          actions: [
            TextButton(
              onPressed: () => Navigator.pop(ctx),
              child: const Text('取消'),
            ),
            TextButton(
              onPressed: () => Navigator.pop(ctx, true),
              child: const Text('删除'),
            ),
          ],
        ),
      );
      if (confirmed == true) submit(choice, id, title);
      return;
    }
    final project = choice == 'project';
    final String original = project ? row['project'] ?? '' : title;
    final text = await showDialog<String>(
      context: context,
      builder: (_) => _SessionEditor(
        title: project ? '项目分类' : '修改名称',
        original: original,
        projects: project
            ? (widget.data['projects'] as List? ?? []).cast<String>()
            : null,
      ),
    );
    if (text != null) submit(choice, id, original, text);
  }

  Widget searchBox(bool loading) => Container(
        margin: const EdgeInsets.symmetric(horizontal: 12, vertical: 4),
        padding: const EdgeInsets.only(left: 12),
        constraints: const BoxConstraints(minHeight: 48),
        decoration: BoxDecoration(
          color: Theme.of(context).colorScheme.surface,
          borderRadius: BorderRadius.circular(CloverRadii.segmentedInner),
        ),
        foregroundDecoration: BoxDecoration(
          border: Border.all(
              color: colors.outlineVariant, width: CloverRadii.hairline),
          borderRadius: BorderRadius.circular(CloverRadii.segmentedInner),
        ),
        child: Row(
          children: [
            Icon(Icons.search, size: 20, color: colors.onSurfaceVariant),
            const SizedBox(width: 8),
            Expanded(
              child: TextField(
                controller: controller,
                textInputAction: TextInputAction.search,
                cursorColor: colors.primary,
                style: body,
                decoration: InputDecoration.collapsed(
                  hintText: '搜索会话',
                  hintStyle: TextStyle(color: colors.onSurfaceVariant),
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
                      icon: Icon(Icons.close,
                          size: 18, color: colors.onSurfaceVariant),
                      onPressed: clearSearch,
                    ),
            ),
            IconButton(
              tooltip: '新建会话',
              onPressed: create,
              icon: const Icon(Icons.add),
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
        if (loading)
          const Padding(
            padding: EdgeInsets.symmetric(horizontal: 12, vertical: 4),
            child: Row(
              children: [
                CloverMark(size: 18),
                SizedBox(width: 8),
                StateNotice('正在读取会话'),
              ],
            ),
          ),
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
                        TextButton(onPressed: create, child: const Text('新建会话'))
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
              borderRadius: BorderRadius.circular(CloverRadii.segmentedInner),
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
                      color: colors.onSurfaceVariant,
                      semanticLabel: open ? '收起分组' : '展开分组',
                    ),
                    const SizedBox(width: 4),
                    Icon(Icons.folder_outlined,
                        size: 16, color: colors.primary),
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
                      style: cloverNumeric(label),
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
                icon: Icon(Icons.add, size: 16, color: colors.onSurfaceVariant),
                onPressed: () => create(group),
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
    final colors = Theme.of(context).colorScheme;
    final appearance = CloverAppearance.of(context);
    final border = current
        ? colors.primary
        : working
            ? colors.primary.withValues(alpha: .45)
            : colors.outlineVariant;
    final radius = BorderRadius.circular(CloverRadii.chip);
    return Padding(
      key: ValueKey(('session', id)),
      padding: const EdgeInsets.only(left: 10, bottom: 2),
      child: Material(
        color: (current ? colors.primaryContainer : colors.surface).withValues(
            alpha: appearance.wallpaper ? appearance.drawerOpacity : 1),
        shape: RoundedRectangleBorder(
          borderRadius: radius,
          side: BorderSide(color: border, width: CloverRadii.hairline),
        ),
        child: InkWell(
          borderRadius: radius,
          onTap: () => widget.action('select', id),
          onLongPress: () => manage(row),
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
                      Icon(
                        Icons.push_pin_outlined,
                        size: 14,
                        color: colors.primary,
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
                      Text('未读', style: label.copyWith(color: colors.primary)),
                    if (working) ...[
                      const SizedBox(width: 6),
                      Container(
                        decoration: ShapeDecoration(
                          shape: const StadiumBorder(),
                          color: colors.primaryContainer,
                        ),
                        padding: const EdgeInsets.symmetric(
                          horizontal: 7,
                          vertical: 2,
                        ),
                        child: Row(
                          mainAxisSize: MainAxisSize.min,
                          children: [
                            SizedBox.square(
                              dimension: 6,
                              child: DecoratedBox(
                                decoration: BoxDecoration(
                                  shape: BoxShape.circle,
                                  color: colors.primary,
                                ),
                              ),
                            ),
                            const SizedBox(width: 4),
                            Text(
                              'Working',
                              maxLines: 1,
                              style: label.copyWith(
                                  color: colors.onPrimaryContainer),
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
                    style: theme.textTheme.bodySmall
                        ?.copyWith(color: colors.onSurfaceVariant),
                  ),
                if (row['meta'] != '')
                  Text(
                    row['meta'],
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: cloverNumeric(label),
                  ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

class _SessionEditor extends StatefulWidget {
  const _SessionEditor({
    required this.title,
    this.create = false,
    this.original = '',
    this.projects,
  });
  final String title;
  final String original;
  final bool create;
  final List<String>? projects;

  @override
  State<_SessionEditor> createState() => _SessionEditorState();
}

class _SessionEditorState extends State<_SessionEditor> {
  late final input = TextEditingController(text: widget.original);

  @override
  void dispose() {
    input.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final project = widget.projects != null;
    return AlertDialog(
      scrollable: true,
      insetPadding: const EdgeInsets.all(12),
      title: Text(widget.title),
      content: Column(
        children: [
          TextField(
            controller: input,
            autofocus: true,
            decoration: InputDecoration(labelText: project ? '项目名' : '会话标题'),
          ),
          for (final name in widget.projects ?? const <String>[])
            TextButton(onPressed: () => input.text = name, child: Text(name)),
        ],
      ),
      actions: [
        TextButton(
          onPressed: () => Navigator.pop(context),
          child: const Text('取消'),
        ),
        if (project)
          TextButton(
            onPressed: () => Navigator.pop(context, ''),
            child: const Text('清除'),
          ),
        ValueListenableBuilder(
          valueListenable: input,
          builder: (context, value, _) => TextButton(
            onPressed: project || value.text.trim().isNotEmpty
                ? () {
                    final text = input.text;
                    if (project || text.trim().isNotEmpty)
                      Navigator.pop(context, text);
                  }
                : null,
            child: Text(widget.create ? '创建' : '保存'),
          ),
        ),
      ],
    );
  }
}
