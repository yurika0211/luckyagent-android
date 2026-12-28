import 'dart:async';
import 'dart:convert';

// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:task_detail/task_detail.dart';

import 'client.dart';
import 'conversation_pet.dart';
import 'device_pets.dart';
import 'models.dart';
import 'reading_screen.dart';
import 'server_task.dart';

class TasksScreen extends StatefulWidget {
  const TasksScreen(
      {super.key, required this.workspace, required this.openSession});

  final Workspace workspace;
  final Future<void> Function(BuildContext, Session) openSession;

  @override
  State<TasksScreen> createState() => _TasksScreenState();
}

class _TasksScreenState extends State<TasksScreen> {
  List<ServerTask> tasks = const [];
  bool busy = false;
  String? error;

  @override
  void initState() {
    super.initState();
    unawaited(_refresh());
  }

  Future<void> _refresh() async {
    if (busy || !widget.workspace.active) return;
    setState(() {
      busy = true;
      error = null;
    });
    try {
      final result = await widget.workspace.gateway.tasks();
      if (mounted && widget.workspace.active) tasks = result;
    } on Exception catch (failure) {
      if (mounted && widget.workspace.active) error = displayError(failure);
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  ServerTask? get _currentTask =>
      tasks.where((item) => item.status == 'running').firstOrNull ??
      tasks
          .where((item) => item.status == 'pending' || item.status == 'blocked')
          .firstOrNull;

  Map<String, Object> _activity(int revision) {
    final task = _currentTask;
    return {
      'version': revision,
      'connectionKey': widget.workspace.gateway.computer.id,
      'sessionId': '',
      'connected': widget.workspace.active && error == null,
      'activeTaskId': task?.id ?? '',
      'phase': switch (task?.status) {
        'running' => 'running',
        'pending' || 'blocked' => 'waiting',
        _ => 'idle',
      },
      'visible': true,
    };
  }

  void _petTapped() {
    if (!widget.workspace.active || busy) return;
    final task = _currentTask;
    if (task == null || error != null) {
      unawaited(_refresh());
    } else {
      unawaited(_open(task));
    }
  }

  Future<void> _open(ServerTask task) async {
    if (!widget.workspace.active) return;
    await Navigator.of(context).push<void>(MaterialPageRoute(
      builder: (_) => _TaskDetailsScreen(
        workspace: widget.workspace,
        task: task,
        openSession: widget.openSession,
      ),
    ));
    if (mounted) await _refresh();
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(
          title: const Text('任务'),
          actions: [
            IconButton(
                tooltip: '刷新任务',
                onPressed: busy ? null : _refresh,
                icon: const Icon(Icons.refresh)),
          ],
        ),
        body: Stack(fit: StackFit.expand, children: [
          RefreshIndicator(
            onRefresh: _refresh,
            child: ListView(
              physics: const AlwaysScrollableScrollPhysics(),
              children: [
                if (busy) const LinearProgressIndicator(),
                if (error != null)
                  ListTile(
                      title: Text(error!),
                      trailing: TextButton(
                          onPressed: _refresh, child: const Text('重试'))),
                if (!busy && tasks.isEmpty && error == null)
                  const ListTile(title: Text('暂无任务')),
                for (final task in tasks)
                  ListTile(
                    key: ValueKey(task.id),
                    title: Text(task.title,
                        maxLines: 2, overflow: TextOverflow.ellipsis),
                    subtitle: Text(task.statusLabel),
                    onTap: () => _open(task),
                    trailing: const Icon(Icons.chevron_right),
                  ),
              ],
            ),
          ),
          if (PetScope.of(context) case final pets? when pets.settings.enabled)
            DevicePet(pets: pets, activity: _activity, onTap: _petTapped),
        ]),
      );
}

class _TaskDetailsScreen extends StatefulWidget {
  const _TaskDetailsScreen({
    required this.workspace,
    required this.task,
    required this.openSession,
  });

  final Workspace workspace;
  final ServerTask task;
  final Future<void> Function(BuildContext, Session) openSession;

  @override
  State<_TaskDetailsScreen> createState() => _TaskDetailsScreenState();
}

class _TaskDetailsScreenState extends State<_TaskDetailsScreen> {
  ServerTaskDetails? details;
  Timer? timer;
  bool busy = false;
  bool cancelling = false;
  String? error;

  @override
  void initState() {
    super.initState();
    unawaited(_refresh());
    timer = Timer.periodic(const Duration(seconds: 3), (_) {
      if (ModalRoute.of(context)?.isCurrent == true &&
          (details?.tree.task.live ?? widget.task.live) &&
          !cancelling) {
        unawaited(_refresh(automatic: true));
      }
    });
  }

  @override
  void dispose() {
    timer?.cancel();
    super.dispose();
  }

  Future<void> _refresh({bool automatic = false}) async {
    if (busy || !widget.workspace.active) return;
    busy = true;
    if (!automatic) setState(() {});
    try {
      final result = await widget.workspace.gateway.taskDetails(widget.task.id);
      if (!mounted || !widget.workspace.active) return;
      details = result;
      error = null;
    } on Exception catch (failure) {
      if (mounted && widget.workspace.active) error = displayError(failure);
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  Future<void> _cancel() async {
    final task = details?.tree.task;
    if (busy ||
        cancelling ||
        !widget.workspace.active ||
        task?.canCancel != true) {
      return;
    }
    setState(() => cancelling = true);
    try {
      await widget.workspace.gateway.cancelTask(task!.id);
      if (mounted && widget.workspace.active) await _refresh();
    } on Exception catch (failure) {
      if (mounted && widget.workspace.active) error = displayError(failure);
    } finally {
      if (mounted) setState(() => cancelling = false);
    }
  }

  void _openSession(String? id, String title) {
    if (id == null || !widget.workspace.active) return;
    unawaited(widget.openSession(
        context, Session.fromJson({'id': id, 'title': title})));
  }

  void _read(ServerTaskDetails detail) {
    const encoder = JsonEncoder.withIndent('  ');
    Navigator.of(context).push<void>(MaterialPageRoute(
      builder: (_) => ReadingScreen(
        title: '任务原文',
        load: () async => [
          if (detail.tree.task.input.isNotEmpty)
            ReadingSection('输入', detail.tree.task.input),
          if (detail.tree.result.isNotEmpty)
            ReadingSection('结果', detail.tree.result),
          ReadingSection('任务记录', encoder.convert(detail.rawTree)),
          ReadingSection('事件', encoder.convert(detail.rawEvents)),
        ],
      ),
    ));
  }

  String _preview(String body) =>
      body.length <= 3000 ? body : String.fromCharCodes(body.runes.take(3000));

  Json _node(ServerTaskTree tree, Map<String, ServerTask> nodes) {
    final task = tree.task;
    nodes[task.id] = task;
    return {
      'key': task.id,
      'title': task.title,
      'status': task.statusLabel,
      'agent': task.role,
      'source': task.source,
      'progress': tree.progress,
      'active': task.live,
      'canOpen': task.executionSession != null,
      'result': _preview(tree.result),
      'children': [for (final child in tree.children) _node(child, nodes)],
    };
  }

  Widget _detail(ServerTaskDetails detail) {
    final tree = detail.tree;
    final task = tree.task;
    final nodes = <String, ServerTask>{};
    return TaskDetailBody(
      data: TaskSnapshot({
        'version': 1,
        'id': task.id,
        'title': task.title,
        'status': task.statusLabel,
        'mode': task.mode,
        'source': task.source,
        'role': task.role,
        'action': '',
        'input': _preview(task.input),
        'result': _preview(tree.result),
        'error': '',
        'canOpen': task.executionSession != null,
        'canCancel': task.canCancel && !busy && !cancelling,
        'cancelling': cancelling,
        'running': tree.count('running_children'),
        'done': tree.count('completed_children'),
        'failed': tree.count('failed_children'),
        'progress': tree.progress,
        'children': [for (final child in tree.children) _node(child, nodes)],
        'events': [
          for (final event in detail.events)
            {
              'title': text(event['type']) ?? '任务事件',
              'body': _preview(
                  text(event['message']) ?? text(event['error']) ?? ''),
              'time': text(event['time']) ?? '',
            },
        ],
      }),
      onOpen: () => _openSession(task.executionSession, task.title),
      action: (action, [String id = '']) {
        if (action == 'taskCancel') unawaited(_cancel());
        if (action == 'taskResult') {
          final node = nodes[id];
          if (node == null) return;
          _openSession(node.executionSession, node.title);
        }
      },
    );
  }

  @override
  Widget build(BuildContext context) {
    final detail = details;
    return Scaffold(
      appBar: AppBar(
        title: const Text('任务详情'),
        actions: [
          if (detail != null)
            IconButton(
                tooltip: '任务原文',
                onPressed: () => _read(detail),
                icon: const Icon(Icons.article_outlined)),
          if (detail?.tree.task.parentSession case final String parent)
            IconButton(
                tooltip: '打开来源会话',
                onPressed: () => _openSession(parent, '来源会话'),
                icon: const Icon(Icons.forum_outlined)),
          IconButton(
              tooltip: '刷新任务',
              onPressed: busy ? null : _refresh,
              icon: const Icon(Icons.refresh)),
        ],
      ),
      body: Column(children: [
        if (busy && detail == null) const LinearProgressIndicator(),
        if (error case final String message)
          ListTile(
              title: Text(message),
              trailing:
                  TextButton(onPressed: _refresh, child: const Text('重试'))),
        if (detail != null) Expanded(child: _detail(detail)),
      ]),
    );
  }
}
