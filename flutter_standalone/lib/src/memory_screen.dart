import 'dart:async';

// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:task_detail/workspace_ui.dart';

import 'client.dart';
import 'memory.dart';
import 'models.dart';

class MemoryScreen extends StatefulWidget {
  const MemoryScreen({super.key, required this.workspace});
  final Workspace workspace;

  @override
  State<MemoryScreen> createState() => _MemoryScreenState();
}

class _MemoryScreenState extends State<MemoryScreen> {
  late final Workspace _owner = widget.workspace;
  bool _expired = false;
  int _revision = 0;
  String _draft = MemoryEntry.defaultQuery;
  String? _submitted;
  int? _total;
  List<MemoryEntry>? _entries;
  String? _statsError, _recallError;

  @override
  void initState() {
    super.initState();
    _expired = !_owner.active;
    _owner.addListener(_checkOwner);
  }

  @override
  void dispose() {
    _owner.removeListener(_checkOwner);
    super.dispose();
  }

  void _checkOwner() {
    if (_owner.active || _expired) return;
    setState(() {
      _expired = true;
      _entries = null;
      _submitted = _statsError = _recallError = null;
      _draft = '';
      _total = null;
    });
  }

  bool get _current =>
      !_expired && _owner.active && identical(widget.workspace, _owner);
  bool get _loading =>
      _submitted != null && _entries == null && _recallError == null;

  Future<void> _read<T>(int revision, Future<T> Function() fetch,
      void Function(T? value, String? error) apply) async {
    T? value;
    String? error;
    try {
      value = await fetch();
    } on Exception catch (failure) {
      error = displayError(failure);
    }
    if (!mounted || !_current || revision != _revision) return;
    setState(() => apply(value, error));
  }

  void _submit(String input) {
    if (!_current) return;
    final query = MemoryEntry.normalizeQuery(input);
    if (_loading && query == _submitted) return;
    final revision = ++_revision;
    setState(() {
      _submitted = query;
      _entries = null;
      _total = null;
      _statsError = _recallError = null;
    });

    // A slow or unsupported stats endpoint must not block readable results.
    final gateway = _owner.gateway;
    unawaited(_read<int?>(revision, gateway.memoryTotal, (count, error) {
      _total = count;
      _statsError = error;
    }));
    unawaited(_read(revision, () => gateway.recallMemory(query), (rows, error) {
      _entries = rows;
      _recallError = error;
    }));
  }

  Widget _header(BuildContext context) {
    final source = _owner.gateway.computer;
    final entries = _entries;
    final submitted = _submitted;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Text(source.name ?? source.address.toString(),
            style: Theme.of(context).textTheme.labelMedium),
        const SectionTitle('记忆检索'),
        Row(children: [
          Expanded(
            child: SearchField(
              value: _draft,
              hint: '输入要召回的内容',
              onChanged: (value) => _draft = value,
              onSubmitted: _submit,
            ),
          ),
          IconButton(
            tooltip: '召回',
            icon: const Icon(Icons.search),
            onPressed: () => _submit(_draft),
          ),
        ]),
        const SizedBox(height: 12),
        if (submitted == null)
          const StateNotice('只读检索已连接电脑上的记忆。留空时使用 project。')
        else ...[
          Wrap(spacing: 8, runSpacing: 6, children: [
            StatusPill('记忆总量 ${_total ?? '—'}'),
            if (entries != null) StatusPill('共 ${entries.length} 条'),
          ]),
          const SizedBox(height: 8),
          Text('召回词  $submitted', maxLines: 2, overflow: TextOverflow.ellipsis),
          if (_loading) const LinearProgressIndicator(semanticsLabel: '正在检索记忆'),
          if (_statsError case final error?)
            StateNotice('记忆统计不可用 · $error', error: true),
          if (_recallError case final error?) StateNotice(error, error: true),
          if (_recallError != null || _statsError != null && !_loading)
            Align(
              alignment: Alignment.centerLeft,
              child: OutlinedButton(
                onPressed: () => _submit(submitted),
                child: const Text('重试'),
              ),
            ),
          if (entries != null && entries.isEmpty)
            const StateNotice('没有匹配的记忆，换个召回词再试。'),
        ],
      ],
    );
  }

  @override
  Widget build(BuildContext context) {
    final entries = _entries ?? const <MemoryEntry>[];
    return Scaffold(
      appBar: AppBar(
        title: const Text('记忆'),
        actions: [
          if (_submitted case final query? when _current)
            IconButton(
              tooltip: '刷新',
              icon: const Icon(Icons.refresh),
              onPressed: _loading ? null : () => _submit(query),
            ),
        ],
      ),
      body: SafeArea(
        child: !_current
            ? const Center(child: Text('电脑已切换，请返回会话列表'))
            : ListView.builder(
                padding: const EdgeInsets.all(16),
                keyboardDismissBehavior:
                    ScrollViewKeyboardDismissBehavior.onDrag,
                itemCount: entries.length + 1,
                itemBuilder: (context, index) => index == 0
                    ? _header(context)
                    : _EntryCard(entries[index - 1]),
              ),
      ),
    );
  }
}

class _EntryCard extends StatelessWidget {
  const _EntryCard(this.entry);
  final MemoryEntry entry;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return SectionCard(children: [
      Text(entry.category,
          style: theme.textTheme.labelLarge?.copyWith(
              fontWeight: FontWeight.w600, color: theme.colorScheme.primary)),
      const SizedBox(height: 6),
      SelectableText(entry.content.isEmpty ? '(空内容)' : entry.content,
          style: theme.textTheme.bodyMedium),
      const SizedBox(height: 8),
      Wrap(spacing: 6, runSpacing: 6, children: [
        if (entry.tier case final tier?) StatusPill(tier),
        if (entry.importance case final value?)
          StatusPill('重要度 ${value.toStringAsFixed(1)}'),
        for (final tag in entry.tags) StatusPill(tag),
        if (entry.stateKey case final key?)
          StatusPill('$key=${entry.stateValue ?? '?'}'),
      ]),
      if (entry.id case final id?)
        Text(id,
            style: theme.textTheme.labelSmall,
            maxLines: 1,
            overflow: TextOverflow.ellipsis),
    ]);
  }
}
