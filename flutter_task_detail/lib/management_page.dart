import 'package:flutter/foundation.dart' show listEquals;
// ignore: deprecated_member_use
import 'package:flutter/material.dart';

import 'workspace_ui.dart';

const _pages = {
  'Cron': ('搜索定时任务或执行计划', '还没有定时任务', '在原版新建或删除任务'),
  'Gateways': ('搜索渠道或状态', '还没有渠道', '在原版管理渠道'),
  'Skills': ('搜索技能或工具', '还没有技能', '在原版查看技能'),
  'Plugins': ('搜索插件名称或说明', '还没有插件', '在原版安装、更新或卸载'),
  'RuntimeConfig': ('搜索配置项或分组', '没有可显示的配置', '在原版编辑配置'),
};

const _labels = {
  'history': '执行历史',
  'pause': '暂停',
  'resume': '恢复',
  'start': '启动',
  'stop': '停止',
  'enable': '启用',
  'disable': '停用',
  'manage': '在原版管理',
};

class ManagementPage extends StatefulWidget {
  const ManagementPage({super.key, required this.data, required this.action});
  final Map data;
  final PageAction action;

  @override
  State<ManagementPage> createState() => _ManagementPageState();
}

class _ManagementPageState extends State<ManagementPage> {
  String query = '';
  String selected = '';
  String? expanded;

  @override
  void didUpdateWidget(ManagementPage oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (widget.data['kind'] != oldWidget.data['kind']) {
      query = selected = '';
      expanded = null;
    }
  }

  Future<void> invoke(Map row, String name) async {
    final id = row['id'] as String;
    final snapshot = widget.data;
    if (name != 'history' && name != 'manage') {
      final label = _labels[name]!;
      final confirmed = await showDialog<bool>(
        context: context,
        builder: (context) => AlertDialog(
          scrollable: true,
          title: Text('确认$label？'),
          content: Text(row['title']),
          actions: [
            TextButton(
              onPressed: () => Navigator.pop(context),
              child: const Text('取消'),
            ),
            FilledButton(
              onPressed: () => Navigator.pop(context, true),
              child: Text('确认$label'),
            ),
          ],
        ),
      );
      if (!mounted || confirmed != true) return;
      // Polling can update presentation details without changing the intent.
      final current = widget.data;
      final matches = (current['rows'] as List)
          .cast<Map>()
          .where((item) => item['id'] == id)
          .toList();
      if (current['kind'] != snapshot['kind'] ||
          current['loading'] == true ||
          matches.length != 1 ||
          matches.single['title'] != row['title'] ||
          matches.single['subtitle'] != row['subtitle'] ||
          matches.single['status'] != row['status'] ||
          !listEquals(
            matches.single['actions'] as List,
            row['actions'] as List,
          )) {
        ScaffoldMessenger.of(context)
            .showSnackBar(const SnackBar(content: Text('列表已更新，请重新选择')));
        return;
      }
    }
    widget.action(name, id);
  }

  @override
  Widget build(BuildContext context) {
    final data = widget.data;
    final kind = data['kind'] as String;
    final (hint, empty, native) = _pages[kind]!;
    final rows = (data['rows'] as List).cast<Map>();
    final loading = data['loading'] == true;
    final error = data['error'] as String;
    final summary = data['summary'] as String? ?? '';
    final filterBy = kind == 'Skills' || kind == 'RuntimeConfig'
        ? 'group'
        : 'status';
    final options = <String, String>{
      '': '全部',
      for (final row in rows)
        if (row[filterBy] != '') row[filterBy]: row[filterBy],
    };
    final filter = options.containsKey(selected) ? selected : '';
    final needle = query.trim().toLowerCase();
    final visible = rows.where((row) {
      if (filter != '' && row[filterBy] != filter) return false;
      return needle.isEmpty ||
          <String>[
            row['title'],
            row['subtitle'],
            row['status'],
            row['group'],
            ...(row['details'] as List).cast<String>(),
          ].any((s) => s.toLowerCase().contains(needle));
    }).toList();
    return ListView.builder(
      key: ValueKey(kind),
      padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
      keyboardDismissBehavior: ScrollViewKeyboardDismissBehavior.onDrag,
      itemCount: visible.length + 1,
      itemBuilder: (context, index) {
        if (index != 0) return card(visible[index - 1], loading);
        return Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            SearchField(
              value: query,
              hint: hint,
              onChanged: (value) => setState(() => query = value),
            ),
            if (options.length > 2 || filter.isNotEmpty)
              FilterBar(
                options: options,
                selected: filter,
                onChanged: (value) => setState(() => selected = value),
              ),
            if (summary.isNotEmpty) StateNotice(summary),
            Align(
              alignment: Alignment.centerLeft,
              child: TextButton(
                onPressed: () => widget.action('native'),
                child: Text(native),
              ),
            ),
            if (loading) const LinearProgressIndicator(),
            if (error.isNotEmpty)
              StateNotice(error, error: true)
            else if (!loading && visible.isEmpty)
              StateNotice(rows.isEmpty ? empty : '没有匹配的结果'),
          ],
        );
      },
    );
  }

  Widget card(Map row, bool busy) {
    final id = row['id'] as String;
    final details = (row['details'] as List).cast<String>();
    final actions = (row['actions'] as List).cast<String>();
    final open = expanded == id;
    return SectionCard(
      key: ValueKey(id),
      children: [
        Row(
          children: [
            Expanded(
              child: Text(
                row['title'],
                style: Theme.of(context).textTheme.titleMedium,
              ),
            ),
            if (details.isNotEmpty)
              IconButton(
                tooltip: open ? '收起详情' : '展开详情',
                onPressed: () => setState(() => expanded = open ? null : id),
                icon: Icon(open ? Icons.expand_less : Icons.expand_more),
              ),
          ],
        ),
        Wrap(
          spacing: 8,
          runSpacing: 4,
          crossAxisAlignment: WrapCrossAlignment.center,
          children: [
            if (row['status'] != '') StatusPill(row['status']),
            if (row['group'] != '' && row['group'] != row['status'])
              Text(row['group'], style: Theme.of(context).textTheme.bodySmall),
          ],
        ),
        if (row['subtitle'] != '')
          Padding(
            padding: const EdgeInsets.only(top: 8),
            child: Text(row['subtitle']),
          ),
        if (open) ...[
          const Divider(height: 24),
          for (final line in details)
            Padding(
              padding: const EdgeInsets.only(bottom: 4),
              child: Text(line),
            ),
        ],
        if (actions.isNotEmpty)
          Wrap(
            spacing: 8,
            children: [
              for (final name in actions)
                if (_labels.containsKey(name))
                  TextButton(
                    onPressed: busy && name != 'manage'
                        ? null
                        : () => invoke(row, name),
                    child: Text(_labels[name]!),
                  ),
            ],
          ),
      ],
    );
  }
}
