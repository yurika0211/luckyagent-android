// Keep the embedded module SDK-only.
// ignore: deprecated_member_use
import 'package:flutter/material.dart';

typedef TaskEvent = ({String title, String body, String time});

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
  final bool canOpen;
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
        progress = data['progress'] as double,
        events = [
          for (final event in (data['events'] as List).cast<Map>())
            (
              title: event['title'] as String,
              body: event['body'] as String,
              time: event['time'] as String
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

class TaskDetailBody extends StatelessWidget {
  const TaskDetailBody({super.key, required this.data, required this.onOpen});

  final TaskSnapshot data;
  final VoidCallback onOpen;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final small = theme.textTheme.bodySmall
        ?.copyWith(color: theme.colorScheme.onSurfaceVariant);
    final heading = theme.textTheme.titleMedium;
    Widget section(List<Widget> content) => Card(
          elevation: 0,
          color: Colors.white,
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
          Wrap(spacing: 10, runSpacing: 4, children: [
            Text(data.status,
                style: heading?.copyWith(color: theme.colorScheme.primary)),
            for (final label in [data.mode, data.source, data.role])
              if (label.isNotEmpty) Text(label),
          ]),
          if (data.canOpen)
            TextButton(onPressed: onOpen, child: const Text('打开结果'))
          else
            Text('还没有关联的对话', style: small),
          if (data.action.isNotEmpty) Text(data.action),
          LinearProgressIndicator(value: data.progress),
          Wrap(spacing: 14, runSpacing: 4, children: [
            Text('进度 ${(data.progress * 100).toInt()}%'),
            Text('进行中 ${data.running}'),
            Text('已完成 ${data.done}'),
            Text('失败 ${data.failed}'),
          ]),
        ]),
        if (data.input.isNotEmpty)
          section([Text('输入', style: heading), Text(data.input)]),
        if (data.result.isNotEmpty)
          section([Text('结果', style: heading), Text(data.result)]),
        if (data.error.isNotEmpty)
          section([
            Text('错误', style: heading),
            Text(data.error, style: TextStyle(color: theme.colorScheme.error))
          ]),
        if (data.events.isNotEmpty)
          Padding(
              padding: const EdgeInsets.only(bottom: 8),
              child: Text('事件时间线', style: heading)),
        for (final event in data.events)
          section([
            Wrap(spacing: 12, children: [
              Text(event.title, style: heading),
              Text(event.time, style: small)
            ]),
            if (event.body.isNotEmpty) Text(event.body),
          ]),
      ],
    );
  }
}
