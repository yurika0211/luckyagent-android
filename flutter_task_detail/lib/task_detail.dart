// Keep the embedded module SDK-only.
// ignore: deprecated_member_use
import 'package:flutter/material.dart';

import 'workspace_ui.dart';

typedef TaskEvent = ({String title, String body, String time, Map detail});

class TaskSnapshot {
  final int version, running, done, failed;
  final String title,
      id,
      status,
      mode,
      source,
      role,
      action,
      input,
      result,
      error;
  final bool canOpen, canCancel, cancelling, legacy, sequential;
  final List<Map> children, blackboard, messages;
  final Map planner;
  final double progress;
  final List<TaskEvent> events;

  TaskSnapshot(Map data)
      : version = data['version'] as int,
        running = data['running'] as int,
        done = data['done'] as int,
        failed = data['failed'] as int,
        title = data['title'] as String,
        id = data['id'] as String,
        status = data['status'] as String,
        mode = data['mode'] as String,
        source = data['source'] as String,
        role = data['role'] as String,
        action = data['action'] as String,
        input = data['input'] as String,
        result = data['result'] as String,
        error = data['error'] as String,
        canOpen = data['canOpen'] as bool,
        canCancel = data['canCancel'] == true,
        cancelling = data['cancelling'] == true,
        legacy = data['legacy'] == true,
        sequential = data['sequential'] == true,
        children = _rows(data['children']),
        blackboard = _rows(data['blackboard']),
        messages = _rows(data['messages']),
        planner = data['planner'] as Map? ?? const {},
        progress = data['progress'] as double,
        events = [
          for (final event in (data['events'] as List).cast<Map>())
            (
              title: event['title'] as String,
              body: event['body'] as String,
              time: event['time'] as String,
              detail: event,
            ),
        ] {
    if (!progress.isFinite ||
        progress < 0 ||
        progress > 1 ||
        id.trim().isEmpty) {
      throw const FormatException();
    }
  }
}

class TaskDetailBody extends StatefulWidget {
  const TaskDetailBody({
    super.key,
    required this.data,
    required this.onOpen,
    required this.action,
  });

  final TaskSnapshot data;
  final VoidCallback onOpen;
  final PageAction action;

  @override
  State<TaskDetailBody> createState() => _TaskDetailBodyState();
}

class _TaskDetailBodyState extends State<TaskDetailBody> {
  final expanded = <Object>{};

  Iterable<Widget> tree(List<Map> nodes, [int depth = 0]) sync* {
    for (final node in nodes) {
      final key = node['id'] ?? node['key'];
      final children = _rows(node['children']);
      final open = expanded.contains(key);
      yield _TaskNode(
        key: ValueKey(key),
        node: node,
        action: widget.action,
        depth: depth,
        expanded: open,
        childCount: children.length,
        toggle: () => setState(() {
          if (open) {
            expanded.remove(key);
          } else {
            expanded.add(key);
          }
        }),
      );
      if (open) yield* tree(children, depth + 1);
    }
  }

  @override
  Widget build(BuildContext context) {
    final data = widget.data;
    final action = widget.action;
    final theme = Theme.of(context);
    final small = theme.textTheme.bodySmall?.copyWith(
      color: theme.colorScheme.onSurfaceVariant,
    );
    final heading = theme.textTheme.titleMedium;
    Widget section(List<Widget> content) => Card(
          elevation: 0,
          color: theme.colorScheme.surface,
          margin: const EdgeInsets.only(bottom: 12),
          child: Padding(
            padding: const EdgeInsets.all(16),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                for (final child in content) ...[
                  if (child != content.first) const SizedBox(height: 8),
                  child,
                ],
              ],
            ),
          ),
        );

    return ListView(
      padding: const EdgeInsets.fromLTRB(16, 12, 16, 24),
      children: [
        section([
          Text(data.title, style: theme.textTheme.titleLarge),
          Text(data.id, style: small),
          Wrap(
            spacing: 10,
            runSpacing: 4,
            children: [
              Text(
                data.status,
                style: heading?.copyWith(color: theme.colorScheme.primary),
              ),
              for (final label in [data.mode, data.source, data.role])
                if (label.isNotEmpty) Text(label),
            ],
          ),
          if (data.canOpen)
            TextButton(onPressed: widget.onOpen, child: const Text('打开结果'))
          else
            Text('还没有关联的对话', style: small),
          if (data.action.isNotEmpty) Text(data.action),
          LinearProgressIndicator(value: data.progress),
          Wrap(
            spacing: 14,
            runSpacing: 4,
            children: [
              Text('进度 ${(data.progress * 100).toInt()}%'),
              Text('进行中 ${data.running}'),
              Text('已完成 ${data.done}'),
              Text('失败 ${data.failed}'),
            ],
          ),
          if (data.canCancel || data.cancelling)
            FilledButton(
              onPressed: data.canCancel ? () => action('taskCancel') : null,
              child: Text(data.cancelling ? '正在取消…' : '取消任务'),
            ),
        ]),
        if (data.input.isNotEmpty)
          section([Text('输入', style: heading), Text(data.input)]),
        if (data.result.isNotEmpty)
          section([Text('结果', style: heading), Text(data.result)]),
        if (data.error.isNotEmpty)
          section([
            Text('错误', style: heading),
            Text(data.error, style: TextStyle(color: theme.colorScheme.error)),
          ]),
        if (data.planner.isNotEmpty) _Planner(data.planner),
        if (data.blackboard.isNotEmpty)
          _Collaboration(
            key: const ValueKey('board'),
            title: '共享黑板',
            rows: data.blackboard,
          ),
        if (data.messages.isNotEmpty)
          _Collaboration(
            key: const ValueKey('messages'),
            title: '代理协作',
            rows: data.messages,
          ),
        if (data.children.isNotEmpty) ...[
          SectionCard(
            children: [
              SectionTitle(data.mode),
              Wrap(
                spacing: 8,
                runSpacing: 4,
                crossAxisAlignment: WrapCrossAlignment.center,
                children: [
                  for (final (index, node) in data.children.indexed) ...[
                    if (index > 0 && data.sequential)
                      const Icon(Icons.arrow_forward, size: 18),
                    ActionChip(
                      label: Text(
                        [
                          _text(node, 'agent').isEmpty
                              ? _text(node, 'title')
                              : _text(node, 'agent'),
                          _text(node, 'status'),
                        ].join(' · '),
                      ),
                      onPressed: node['canOpen'] == true
                          ? () => action('taskResult', _text(node, 'key'))
                          : null,
                    ),
                  ],
                ],
              ),
            ],
          ),
          const SectionTitle('子任务'),
          ...tree(data.children),
        ],
        if (data.events.isNotEmpty)
          const SectionTitle('事件时间线')
        else if (data.legacy)
          section([
            const Text('没有事件记录'),
            const Text('这条旧任务只有步骤和结果，没有保存过程。'),
            TextButton(
              onPressed: () => action('taskChat'),
              child: const Text('回到聊天'),
            ),
          ]),
        for (final event in data.events)
          section([
            Wrap(
              spacing: 12,
              children: [
                Text(event.title, style: heading),
                Text(event.time, style: small),
              ],
            ),
            if (_text(event.detail, 'step').isNotEmpty)
              Text('子任务 ${_text(event.detail, 'step')}', style: small),
            if (event.body.isNotEmpty) Text(event.body),
            if (const [
              'error',
              'evidence',
              'files',
              'tests',
            ].any((key) => _text(event.detail, key).isNotEmpty))
              ExpansionTile(
                tilePadding: EdgeInsets.zero,
                title: const Text('事件详情'),
                expandedCrossAxisAlignment: CrossAxisAlignment.start,
                children: _fields(event.detail, const {
                  'error': '错误',
                  'evidence': '证据',
                  'files': '文件',
                  'tests': '测试',
                }),
              ),
          ]),
      ],
    );
  }
}

String _text(Map data, String key) => data[key] as String? ?? '';
List<Map> _rows(Object? value) => ((value as List?) ?? const []).cast<Map>();

List<Widget> _fields(Map data, Map<String, String> labels) => [
      for (final field in labels.entries)
        if (_text(data, field.key).isNotEmpty)
          Padding(
            padding: const EdgeInsets.only(bottom: 6),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  field.value,
                  style: const TextStyle(fontWeight: FontWeight.w600),
                ),
                SelectableText(_text(data, field.key)),
              ],
            ),
          ),
    ];

class _TaskNode extends StatelessWidget {
  const _TaskNode({
    super.key,
    required this.node,
    required this.action,
    required this.depth,
    required this.expanded,
    required this.childCount,
    required this.toggle,
  });
  final Map node;
  final PageAction action;
  final int depth, childCount;
  final bool expanded;
  final VoidCallback toggle;

  @override
  Widget build(BuildContext context) {
    final progress = node['progress'] as double;
    final scheme = Theme.of(context).colorScheme;
    return Padding(
      padding: EdgeInsetsDirectional.only(
          start: depth.clamp(0, 3) * 10.0, top: 4, bottom: 4),
      child: SectionCard(
        children: [
          SectionTitle(_text(node, 'title')),
          Wrap(
            spacing: 8,
            crossAxisAlignment: WrapCrossAlignment.center,
            children: [
              StatusPill(_text(node, 'status')),
              if (_text(node, 'source').isNotEmpty) Text(_text(node, 'source')),
              if (progress > 0 || node['active'] == true)
                Text('${(progress * 100).toInt()}%'),
            ],
          ),
          if (progress > 0 || node['active'] == true)
            LinearProgressIndicator(
              value: progress,
              color: node['attention'] == true ? scheme.error : null,
            ),
          if (node['canOpen'] == true)
            TextButton(
              onPressed: () => action('taskResult', _text(node, 'key')),
              child: const Text('打开结果'),
            ),
          ..._fields(node, const {'result': '步骤输出', 'error': '错误'}),
          if (childCount > 0)
            TextButton.icon(
              onPressed: toggle,
              icon: Icon(expanded ? Icons.expand_less : Icons.expand_more),
              label: Text('下级步骤 ($childCount)'),
            ),
        ],
      ),
    );
  }
}

class _Planner extends StatelessWidget {
  const _Planner(this.data);
  final Map data;

  @override
  Widget build(BuildContext context) {
    return SectionCard(
      children: [
        ExpansionTile(
          tilePadding: EdgeInsets.zero,
          title: const Text('调度决策'),
          subtitle: Text('已选 ${_text(data, 'selected')}'),
          expandedCrossAxisAlignment: CrossAxisAlignment.start,
          children: [
            ..._fields(data, const {'basis': '决策依据'}),
            for (final candidate in _rows(data['candidates']))
              ListTile(
                contentPadding: EdgeInsets.zero,
                dense: true,
                leading: candidate['selected'] == true
                    ? const Icon(Icons.check)
                    : null,
                title: Text(_text(candidate, 'mode')),
                subtitle: Text(
                  '权重 ${_text(candidate, 'weight')} · Q 值 ${_text(candidate, 'q')}',
                ),
              ),
            ..._fields(data, const {'inputs': '决策输入', 'full': '完整规划轨迹'}),
          ],
        ),
      ],
    );
  }
}

class _Collaboration extends StatelessWidget {
  const _Collaboration({super.key, required this.title, required this.rows});
  final String title;
  final List<Map> rows;

  @override
  Widget build(BuildContext context) {
    return SectionCard(
      children: [
        ExpansionTile(
          tilePadding: EdgeInsets.zero,
          title: Text(title),
          subtitle: Text('${rows.length} 条记录'),
          expandedCrossAxisAlignment: CrossAxisAlignment.start,
          children: [
            for (final row in rows)
              Padding(
                padding: const EdgeInsets.only(bottom: 12),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      _text(row, 'title'),
                      style: Theme.of(context).textTheme.titleSmall,
                    ),
                    if (const [
                      'meta',
                      'time',
                      'thread',
                    ].any((key) => _text(row, key).isNotEmpty))
                      Text(
                        ['meta', 'time', 'thread']
                            .map((key) => _text(row, key))
                            .where((value) => value.isNotEmpty)
                            .join(' · '),
                        style: Theme.of(context).textTheme.bodySmall,
                      ),
                    if (_text(row, 'body').isNotEmpty)
                      SelectableText(_text(row, 'body')),
                  ],
                ),
              ),
          ],
        ),
      ],
    );
  }
}

class BackgroundDetailBody extends StatelessWidget {
  const BackgroundDetailBody({
    super.key,
    required this.data,
    required this.action,
  });
  final Map data;
  final PageAction action;

  @override
  Widget build(BuildContext context) {
    final operations = _rows(data['operations']);
    final metadata = data['metadata'] as Map? ?? const {};
    return ListView(
      padding: const EdgeInsets.all(16),
      children: [
        if (data['loading'] == true) const StateNotice('正在刷新后台任务…'),
        if (_text(data, 'loadError').isNotEmpty)
          StateNotice(_text(data, 'loadError'), error: true),
        SectionCard(
          children: [
            SectionTitle(_text(data, 'title')),
            Text(_text(data, 'id')),
            Wrap(
              spacing: 8,
              crossAxisAlignment: WrapCrossAlignment.center,
              children: [
                StatusPill(_text(data, 'status')),
                Text(_text(data, 'priority')),
                if (_text(data, 'worker').isNotEmpty)
                  Text(_text(data, 'worker')),
                if (data['verified'] == true) const Text('已验证'),
              ],
            ),
            Wrap(
              spacing: 8,
              children: [
                Text('尝试 ${data['attempts']}'),
                Text('重试 ${data['retries']}'),
                Text('继续执行 ${data['continuations']}'),
              ],
            ),
            if (data['canOpen'] == true)
              TextButton(
                onPressed: () => action('backgroundResult'),
                child: const Text('打开结果'),
              )
            else
              const Text('还没有关联的对话'),
          ],
        ),
        const SizedBox(height: 8),
        SectionCard(
          children: _fields(data, const {
            'description': '描述',
            'result': '结果',
            'block': '阻塞原因',
            'error': '错误',
            'criteria': '验收标准',
            'session': '关联会话',
            'activity': '最近活动',
            'checkpoint': '检查点',
            'verification': '验证结果',
          }),
        ),
        if (metadata.isNotEmpty)
          SectionCard(
            children: [
              const SectionTitle('元数据'),
              WorkspaceDetailFields(
                detail: metadata,
                onOriginal: () => action('backgroundMetadata'),
              ),
            ],
          ),
        if (operations.isNotEmpty)
          const Padding(
            padding: EdgeInsets.symmetric(vertical: 8),
            child: SectionTitle('操作记录'),
          ),
        for (final operation in operations)
          Padding(
            padding: const EdgeInsets.only(bottom: 8),
            child: SectionCard(
              children: [
                SectionTitle(_text(operation, 'name')),
                if (operation['name'] != operation['id'])
                  Text(_text(operation, 'id')),
                StatusPill(_text(operation, 'status')),
                ..._fields(operation, const {'resolvedBy': '处理人'}),
              ],
            ),
          ),
      ],
    );
  }
}
