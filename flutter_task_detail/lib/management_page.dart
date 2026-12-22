import 'dart:convert';

import 'package:flutter/foundation.dart' show listEquals;
// ignore: deprecated_member_use
import 'package:flutter/material.dart';

import 'workspace_ui.dart';

const _pages = {
  'Cron': ('搜索定时任务或执行计划', '还没有定时任务'),
  'Gateways': ('搜索渠道或状态', '还没有渠道'),
  'Skills': ('搜索技能或工具', '还没有技能'),
  'Plugins': ('搜索插件名称或说明', '还没有插件'),
};

const _labels = {
  'create': '新建定时',
  'install': '安装插件',
  'update': '更新',
  'remove': '卸载',
  'delete': '删除',
  'telegram': '启动',
  'result': '查看结果',
  'diagnostic': '查看异常',
  'metadata': '安装详情',
  'history': '执行历史',
  'pause': '暂停',
  'resume': '恢复',
  'start': '启动',
  'stop': '停止',
  'enable': '启用',
  'disable': '停用',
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
    if (widget.data['kind'] != oldWidget.data['kind'] ||
        widget.data['history'] != oldWidget.data['history']) {
      query = selected = '';
      expanded = null;
    }
  }

  Future<void> invoke(Map? row, String name) async {
    final id = row?['id'] as String? ?? '';
    if (const {
      'result',
      'history',
      'diagnostic',
      'metadata',
    }.contains(name)) {
      widget.action(name, id);
      return;
    }
    final snapshot = widget.data;
    final value = await showDialog<String>(
      context: context,
      builder: (_) => _Confirmation(name: name, row: row),
    );
    if (!mounted || value == null) return;
    final current = widget.data;
    final matches = (current['rows'] as List)
        .cast<Map>()
        .where((item) => item['id'] == id)
        .toList();
    // A cron poll can change counters while a confirmation is open.
    final valid = row == null
        ? current['primary'] == name
        : matches.length == 1 &&
            const [
              'title',
              'subtitle',
              'status',
              'created',
              'target',
              'group',
            ].every((key) => matches.single[key] == row[key]) &&
            listEquals(
              matches.single['actions'] as List,
              row['actions'] as List,
            );
    if (current['kind'] != snapshot['kind'] ||
        current['history'] != snapshot['history'] ||
        current['loading'] == true ||
        !valid) {
      ScaffoldMessenger.of(context)
          .showSnackBar(const SnackBar(content: Text('列表已更新，请重新选择')));
      return;
    }
    widget.action(name, value);
  }

  @override
  Widget build(BuildContext context) {
    final data = widget.data;
    final kind = data['kind'] as String;
    final history = data['history'] as String?;
    final execution = data['execution'] as Map?;
    final inspection = data['inspection'] as Map?;
    if (execution != null || inspection != null) {
      final close = execution == null ? 'closeInspection' : 'closeExecution';
      return WorkspaceDetailPage(
        detail: execution ?? inspection!,
        loading: data['loading'] == true,
        onClose: () => widget.action(close),
        onOriginal: () => widget.action('originalDetail'),
      );
    }
    final primary = data['primary'] as String? ?? '';
    final (hint, empty) =
        history == null ? _pages[kind]! : ('搜索执行时间或状态', '还没有执行记录');
    final rows = (data['rows'] as List).cast<Map>();
    final loading = data['loading'] == true;
    final error = data['error'] as String;
    final summary = data['summary'] as String? ?? '';
    final filterBy = kind == 'Skills' ? 'group' : 'status';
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
      key: ValueKey((kind, history)),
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
            if (primary.isNotEmpty)
              FilledButton(
                onPressed: loading ? null : () => invoke(null, primary),
                child: Text(_labels[primary]!),
              ),
            if (history != null)
              TextButton(
                onPressed: () => widget.action('closeHistory', history),
                child: const Text('关闭执行历史'),
              ),
            if (loading) const LinearProgressIndicator(),
            if (error.isNotEmpty) ...[
              StateNotice(error, error: true),
              Align(
                alignment: Alignment.centerLeft,
                child: TextButton(
                  onPressed: () => widget.action('pageDiagnostic'),
                  child: const Text('查看错误详情'),
                ),
              ),
            ] else if (!loading && visible.isEmpty)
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
                    onPressed: busy ? null : () => invoke(row, name),
                    child: Text(_labels[name]!),
                  ),
            ],
          ),
      ],
    );
  }
}

class _Confirmation extends StatefulWidget {
  const _Confirmation({required this.name, required this.row});
  final String name;
  final Map? row;
  @override
  State<_Confirmation> createState() => _ConfirmationState();
}

class _ConfirmationState extends State<_Confirmation> {
  bool trust = false;
  late final fields = switch (widget.name) {
    'create' => {
        'name': '',
        'schedule': '每天 09:00',
        'command': '',
        'description': '',
      },
    'install' => {'source': '', 'ref': '', 'subdir': ''},
    'telegram' => {'token': ''},
    _ => <String, String>{},
  };

  Widget field(String key, String label, {bool secret = false}) =>
      TextFormField(
        key: ValueKey(key),
        initialValue: fields[key],
        obscureText: secret,
        enableSuggestions: !secret,
        autocorrect: !secret,
        enableIMEPersonalizedLearning: !secret,
        maxLines: key == 'command' ? 4 : 1,
        decoration: InputDecoration(labelText: label),
        onChanged: (v) => setState(() => fields[key] = v),
      );

  @override
  Widget build(BuildContext context) {
    final name = widget.name;
    final label = _labels[name]!;
    final row = widget.row;
    final id = row?['id'] as String? ?? '';
    final granting = name == 'install' || name == 'update';
    final valid = const [
      'source',
      'command',
      'schedule',
    ].every((k) => fields[k]?.trim().isNotEmpty ?? true);
    String payload() => switch (name) {
          'create' => jsonEncode(fields),
          'telegram' => jsonEncode({'id': id, ...fields}),
          'install' => jsonEncode({...fields, 'trust': trust}),
          'update' => jsonEncode({
              'id': id,
              'target': row?['target'],
              'trust': trust,
            }),
          _ => id,
        };
    return AlertDialog(
      scrollable: true,
      title: Text(row == null ? label : '确认$label？'),
      content: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        mainAxisSize: MainAxisSize.min,
        children: [
          if (row != null) ...[
            Text(row['title']),
            if (row['subtitle'] != '') Text(row['subtitle']),
          ],
          if (name == 'create') ...[
            const Text('任务在已连接的电脑上运行。电脑关机或服务停止时不会执行。'),
            field('name', '名称（可选）'),
            field('schedule', '何时发生'),
            field('command', '要做的事'),
            field('description', '备注（可选）'),
          ],
          if (name == 'delete') const Text('删除后将不再执行，无法撤销。'),
          if (name == 'telegram') ...[
            const Text('令牌只发给已连接的电脑，手机不保存。留空使用电脑上的配置。'),
            field('token', '机器人令牌', secret: true),
          ],
          if (name == 'install') ...[
            field('source', 'Git 仓库或电脑端目录'),
            field('ref', '版本或分支（可选）'),
            field('subdir', '仓库内子目录（可选）'),
          ],
          if (name == 'remove') const Text('重启服务后停止加载，已有会话保留。'),
          if (name == 'update') const Text('从原来源重新安装。新版本需要重新授权，停用设置会保留。'),
          if (granting) ...[
            CheckboxListTile(
              contentPadding: EdgeInsets.zero,
              value: trust,
              onChanged: (v) => setState(() => trust = v == true),
              title: const Text('信任本次安装版本的执行组件'),
            ),
            const Text(
              '勾选后允许 MCP、钩子及脚本按电脑端服务权限运行。未勾选时，含 MCP 或钩子的插件将保存为停用。重启服务后变更生效。',
            ),
          ],
        ],
      ),
      actions: [
        TextButton(
          onPressed: () => Navigator.pop(context),
          child: const Text('取消'),
        ),
        FilledButton(
          onPressed: valid ? () => Navigator.pop(context, payload()) : null,
          child: Text('确认$label'),
        ),
      ],
    );
  }
}
