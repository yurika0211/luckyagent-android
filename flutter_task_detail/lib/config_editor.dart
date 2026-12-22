import 'dart:convert';
// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'workspace_ui.dart';

class ConfigEditor extends StatefulWidget {
  const ConfigEditor({super.key, required this.data, required this.action});
  final Map data;
  final PageAction action;

  @override
  State<ConfigEditor> createState() => _ConfigEditorState();
}

class _ConfigEditorState extends State<ConfigEditor> {
  // Absence means unchanged. Only a deliberate clear of a secret sends null.
  final edits = <String, String?>{};
  String query = '';
  String group = '';
  bool preview = false;

  @override
  void didUpdateWidget(ConfigEditor oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (widget.data['revision'] != oldWidget.data['revision']) {
      edits.clear();
      preview = false;
    }
  }

  void stage(String path, String? value, {bool undo = false}) {
    setState(() {
      if (undo) {
        edits.remove(path);
      } else {
        edits[path] = value;
      }
      preview = false;
    });
    widget.action('dirty', edits.isNotEmpty.toString());
  }

  Future<bool> confirm(String title, String detail) async {
    final version = widget.data;
    final ok = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        scrollable: true,
        title: Text(title),
        content: Text(detail),
        actions: [
          TextButton(
              onPressed: () => Navigator.pop(context), child: const Text('取消')),
          FilledButton(
              onPressed: () => Navigator.pop(context, true),
              child: const Text('确认')),
        ],
      ),
    );
    return mounted && ok == true && widget.data == version;
  }

  Future<void> submit(String name) async {
    if (name == 'save') {
      final changes =
          edits.entries.map((e) => e.value == null ? '清空密钥 ${e.key}' : e.key);
      if (!await confirm('保存到当前电脑？', changes.join('\n'))) return;
    } else if (name == 'reload' || name == 'refresh') {
      if ((name == 'reload' || edits.isNotEmpty) &&
          !await confirm(name == 'reload' ? '从文件重载配置？' : '刷新配置？',
              edits.isEmpty ? '将重新读取电脑上的配置文件。' : '成功后会放弃本页暂存的修改。')) return;
    }
    setState(() => preview = name == 'preview');
    widget.action(name, jsonEncode(edits));
  }

  Future<void> edit(Map row) async {
    final data = widget.data;
    final path = row['path'] as String;
    final result = await showDialog<String>(
      context: context,
      builder: (context) => _FieldEditor(row: row, initial: edits[path] ?? ''),
    );
    if (result != null && mounted && data == widget.data) stage(path, result);
  }

  @override
  Widget build(BuildContext context) {
    final data = widget.data;
    final inspection = data['inspection'] as Map?;
    if (inspection != null) {
      return WorkspaceDetailPage(
        detail: inspection,
        loading: data['loading'] == true,
        onClose: () => widget.action('closeInspection'),
        onOriginal: () => widget.action('originalDetail'),
      );
    }
    final rows = (data['rows'] as List).cast<Map>();
    final busy = data['loading'] == true;
    final ready = !busy && data['ready'] == true;
    final visible = rows
        .where((row) =>
            (group.isEmpty || row['group'] == group) &&
            "${row['path']} ${row['type']} ${row['group']}"
                .toLowerCase()
                .contains(query))
        .toList();
    return ListView.builder(
      padding: const EdgeInsets.all(16),
      itemCount: visible.length + 1,
      itemBuilder: (context, index) {
        if (index == 0) {
          return Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                const Text('修改先暂存，保存后才会影响当前电脑。需要重启的项不会自动重启。'),
                Wrap(spacing: 8, children: [
                  for (final item in const {
                    'refresh': '刷新',
                    'reload': '从文件重载',
                    'preview': '校验预览',
                    'save': '保存'
                  }.entries)
                    OutlinedButton(
                        onPressed: busy ||
                                ((item.key == 'preview' ||
                                        item.key == 'save') &&
                                    (!ready || edits.isEmpty))
                            ? null
                            : () => submit(item.key),
                        child: Text(item.value)),
                ]),
                if (busy) const LinearProgressIndicator(),
                if (data['failed'] == true)
                  const StateNotice('配置操作失败，请核对字段或刷新后重试', error: true),
                if (edits.isNotEmpty) Text('已暂存 ${edits.length} 项'),
                if (preview && data['report'] != '')
                  StateNotice("预览 · ${data['report']}"),
                const SizedBox(height: 12),
                TextField(
                    decoration: const InputDecoration(
                        prefixIcon: Icon(Icons.search),
                        hintText: '搜索配置项或分组',
                        border: OutlineInputBorder()),
                    onChanged: (text) =>
                        setState(() => query = text.trim().toLowerCase())),
                Wrap(spacing: 8, children: [
                  for (final g in {
                    '',
                    for (final row in rows) row['group'] as String
                  })
                    ChoiceChip(
                        label: Text(g.isEmpty ? '全部' : g),
                        selected: group == g,
                        onSelected: (_) => setState(() => group = g)),
                ]),
                if (!busy && visible.isEmpty) const StateNotice('没有匹配的配置项'),
              ]);
        }
        final row = visible[index - 1];
        final path = row['path'] as String;
        final secret = row['secret'] == true;
        final changed = edits.containsKey(path);
        return SectionCard(children: [
          Text(path, style: Theme.of(context).textTheme.titleMedium),
          Text("${row['group']} · ${row['type']}${secret ? ' · 敏感字段' : ''}"),
          if (changed)
            Text(edits[path] == null
                ? '已标记清空'
                : secret
                    ? '已暂存新密钥'
                    : '暂存值：${edits[path]}'),
          Wrap(children: [
            if (!secret)
              TextButton(
                  onPressed:
                      ready ? () => widget.action('inspect', path) : null,
                  child: const Text('当前值')),
            TextButton(
                onPressed: ready ? () => edit(row) : null,
                child: Text(secret ? '替换密钥' : '编辑')),
            if (secret)
              TextButton(
                  onPressed: ready ? () => stage(path, null) : null,
                  child: const Text('清空密钥')),
            if (changed)
              TextButton(
                  onPressed: ready ? () => stage(path, null, undo: true) : null,
                  child: const Text('撤销')),
          ]),
        ]);
      },
    );
  }
}

class _FieldEditor extends StatefulWidget {
  const _FieldEditor({required this.row, required this.initial});
  final Map row;
  final String initial;
  @override
  State<_FieldEditor> createState() => _FieldEditorState();
}

class _FieldEditorState extends State<_FieldEditor> {
  final form = GlobalKey<FormState>();
  late String value = widget.initial;
  bool edited = false;

  String? validate(String? raw) {
    final text = raw ?? '';
    if (widget.row['secret'] == true && text.trim().isEmpty)
      return '请输入新密钥，取消可保留原值';
    final type = widget.row['type'];
    if (type == 'integer' && int.tryParse(text, radix: 10) == null)
      return '请输入整数';
    if (type == 'number' && double.tryParse(text)?.isFinite != true)
      return '请输入有限数字';
    if (type == 'array' || type == 'object') {
      Object? obj;
      try {
        obj = jsonDecode(text);
      } on FormatException {
        return 'JSON 格式错误';
      }
      if (type == 'array' ? obj is! List : obj is! Map) return '应为 $type 类型';
    }
    return null;
  }

  @override
  Widget build(BuildContext context) {
    final type = widget.row['type'];
    final secret = widget.row['secret'] == true;
    return AlertDialog(
      title: Text(widget.row['path']),
      scrollable: true,
      content: Form(
          key: form,
          child: type == 'boolean'
              ? Wrap(spacing: 8, children: [
                  for (final entry
                      in const {'true': '开启', 'false': '关闭'}.entries)
                    ChoiceChip(
                        label: Text(entry.value),
                        selected: value == entry.key,
                        onSelected: (_) => setState(() {
                              edited = true;
                              value = entry.key;
                            })),
                ])
              : TextFormField(
                  initialValue: value,
                  obscureText: secret,
                  enableSuggestions: false,
                  autocorrect: false,
                  keyboardType: secret ? TextInputType.visiblePassword : null,
                  maxLines:
                      !secret && (type == 'array' || type == 'object') ? 5 : 1,
                  decoration: InputDecoration(labelText: '新值 · $type'),
                  validator: validate,
                  onChanged: (text) => setState(() {
                        value = text;
                        edited = true;
                      }))),
      actions: [
        TextButton(
            onPressed: () => Navigator.pop(context), child: const Text('取消')),
        FilledButton(
            onPressed: !edited
                ? null
                : () {
                    if (form.currentState!.validate())
                      Navigator.pop(context, value);
                  },
            child: const Text('暂存')),
      ],
    );
  }
}
