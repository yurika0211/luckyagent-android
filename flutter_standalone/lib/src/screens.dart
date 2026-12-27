import 'dart:async';
import 'dart:convert';

// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:task_detail/chat_approvals.dart';
import 'package:task_detail/chat_markdown.dart';
import 'package:task_detail/clover_mark.dart';
import 'package:task_detail/task_detail.dart';

import 'client.dart';
import 'conversation.dart';
import 'gateway.dart';
import 'models.dart';
import 'reading_screen.dart';
import 'server_management_screen.dart';
import 'storage.dart' show SendState;
import 'tasks_screen.dart';

Future<void> _attempt(
    BuildContext context, Future<void> Function() action) async {
  try {
    await action();
  } on Exception catch (failure) {
    if (!context.mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(content: Text(displayError(failure))),
    );
  }
}

Future<String?> _editTitle(BuildContext context, String title,
    [String initial = '']) async {
  var content = initial;
  return showDialog<String>(
    context: context,
    builder: (context) => AlertDialog(
      title: Text(title),
      content: TextFormField(
        autofocus: true,
        initialValue: initial,
        decoration: const InputDecoration(labelText: '名称'),
        onChanged: (value) => content = value,
        onFieldSubmitted: (_) {
          if (content.trim().isNotEmpty) {
            Navigator.pop(context, content.trim());
          }
        },
      ),
      actions: [
        TextButton(
            onPressed: () => Navigator.pop(context), child: const Text('取消')),
        FilledButton(
            onPressed: () {
              if (content.trim().isNotEmpty) {
                Navigator.pop(context, content.trim());
              }
            },
            child: const Text('保存')),
      ],
    ),
  );
}

class LuckyHome extends StatelessWidget {
  const LuckyHome({super.key, required this.client});
  final Client client;

  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: client,
        builder: (context, _) {
          if (client.restoring) {
            return const Scaffold(
                body: Center(child: CircularProgressIndicator()));
          }
          final workspace = client.current;
          if (workspace == null) return ComputersScreen(client: client);
          return SessionsScreen(
            key: ValueKey(workspace.gateway.computer.id),
            workspace: workspace,
            onComputers: () => Navigator.of(context).push<void>(
              MaterialPageRoute(
                  builder: (_) => ComputersScreen(client: client, modal: true)),
            ),
          );
        },
      );
}

class ComputersScreen extends StatefulWidget {
  const ComputersScreen({super.key, required this.client, this.modal = false});

  final Client client;
  final bool modal;

  @override
  State<ComputersScreen> createState() => _ComputersScreenState();
}

class _ComputersScreenState extends State<ComputersScreen> {
  final address = TextEditingController();
  final key = TextEditingController();
  bool bearer = false;

  @override
  void dispose() {
    address.dispose();
    key.dispose();
    super.dispose();
  }

  void _selected(bool success) {
    if (success && mounted) {
      key.clear();
      if (widget.modal) Navigator.of(context).pop();
    }
  }

  @override
  Widget build(BuildContext context) {
    final client = widget.client;
    return Scaffold(
      appBar: AppBar(title: const Text('连接电脑')),
      body: SafeArea(
        child: Center(
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 520),
            child: ListenableBuilder(
              listenable: client,
              builder: (context, _) => ListView(
                padding: const EdgeInsets.all(20),
                children: [
                  const Center(child: CloverMark(size: 56)),
                  const SizedBox(height: 20),
                  for (final computer in client.computers)
                    ListTile(
                      leading: const Icon(Icons.computer),
                      title: Text(computer.address.toString()),
                      selected:
                          client.current?.gateway.computer.id == computer.id,
                      onTap: client.pairing
                          ? null
                          : () async =>
                              _selected(await client.select(computer)),
                    ),
                  TextField(
                    controller: address,
                    keyboardType: TextInputType.url,
                    autofillHints: const [AutofillHints.url],
                    autocorrect: false,
                    decoration: const InputDecoration(
                      labelText: '电脑地址',
                      hintText: 'http://192.168.1.10:8080',
                    ),
                  ),
                  const SizedBox(height: 12),
                  TextField(
                    controller: key,
                    obscureText: true,
                    enableSuggestions: false,
                    autocorrect: false,
                    decoration: const InputDecoration(labelText: '连接密钥'),
                  ),
                  SwitchListTile(
                    title: const Text('使用 Bearer 鉴权'),
                    value: bearer,
                    onChanged: client.pairing
                        ? null
                        : (value) => setState(() => bearer = value),
                  ),
                  if (client.error case final String error)
                    Text(error,
                        style: TextStyle(
                            color: Theme.of(context).colorScheme.error)),
                  if (client.storageReady)
                    FilledButton(
                      onPressed: client.pairing
                          ? null
                          : () async => _selected(
                                await client.pair(address.text, key.text,
                                    bearer: bearer),
                              ),
                      child: Text(client.pairing ? '正在连接…' : '连接'),
                    )
                  else
                    FilledButton(
                        onPressed: client.restore, child: const Text('重试读取凭据')),
                  if (client.canCancelPairing)
                    TextButton(
                        onPressed: client.cancelPairing,
                        child: const Text('取消连接')),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }
}

class SessionsScreen extends StatelessWidget {
  const SessionsScreen(
      {super.key, required this.workspace, required this.onComputers});

  final Workspace workspace;
  final VoidCallback onComputers;

  Future<void> _open(BuildContext context, Session session) async {
    final conversation = workspace.open(session);
    await Navigator.of(context).push<void>(
      MaterialPageRoute(
          builder: (_) => ConversationScreen(
                title: session.title,
                conversation: conversation,
              )),
    );
    workspace.leave(conversation);
  }

  Future<void> _create(BuildContext context) async {
    final title = await _editTitle(context, '新建会话');
    if (title == null || !context.mounted) return;
    await _attempt(context, () async {
      final session = await workspace.create(title);
      if (context.mounted) await _open(context, session);
    });
  }

  Future<void> _rename(BuildContext context, Session session) async {
    final title = await _editTitle(context, '修改名称', session.title);
    if (title == null || title == session.title || !context.mounted) return;
    await _attempt(context, () => workspace.rename(session, title));
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(
          title: const Text('会话'),
          actions: [
            IconButton(
              tooltip: '任务',
              icon: const Icon(Icons.checklist_outlined),
              onPressed: () => Navigator.of(context).push<void>(
                MaterialPageRoute(
                    builder: (_) =>
                        TasksScreen(workspace: workspace, openSession: _open)),
              ),
            ),
            IconButton(
              tooltip: '定时任务',
              icon: const Icon(Icons.schedule),
              onPressed: () => Navigator.of(context).push<void>(
                MaterialPageRoute(
                    builder: (_) => CronScreen(gateway: workspace.gateway)),
              ),
            ),
            PopupMenuButton<String>(
              tooltip: '管理电脑',
              onSelected: (value) => Navigator.of(context).push<void>(
                MaterialPageRoute(
                    builder: (_) => value == 'config'
                        ? RuntimeConfigScreen(workspace: workspace)
                        : PluginsScreen(workspace: workspace)),
              ),
              itemBuilder: (_) => const [
                PopupMenuItem(value: 'config', child: Text('服务器配置')),
                PopupMenuItem(value: 'plugins', child: Text('插件')),
              ],
            ),
            IconButton(
                tooltip: '切换电脑',
                icon: const Icon(Icons.computer),
                onPressed: onComputers),
          ],
        ),
        floatingActionButton: FloatingActionButton(
          tooltip: '新建会话',
          onPressed: () => _create(context),
          child: const Icon(Icons.add),
        ),
        body: ListenableBuilder(
          listenable: workspace,
          builder: (context, _) => RefreshIndicator(
            onRefresh: workspace.refresh,
            child: ListView(
              physics: const AlwaysScrollableScrollPhysics(),
              padding: const EdgeInsets.only(bottom: 88),
              children: [
                if (workspace.busy) const LinearProgressIndicator(),
                if (workspace.error case final String error)
                  ListTile(
                    title: Text(error),
                    trailing: TextButton(
                        onPressed: workspace.refresh, child: const Text('重试')),
                  ),
                if (workspace.sessions.isEmpty &&
                    !workspace.busy &&
                    workspace.error == null)
                  const ListTile(title: Text('暂无会话')),
                for (final session in workspace.sessions)
                  ListTile(
                    key: ValueKey(session.id),
                    title: Text(session.title,
                        maxLines: 1, overflow: TextOverflow.ellipsis),
                    onTap: () => _open(context, session),
                    trailing: IconButton(
                      tooltip: '修改名称',
                      icon: const Icon(Icons.edit_outlined),
                      onPressed: () => _rename(context, session),
                    ),
                  ),
              ],
            ),
          ),
        ),
      );
}

class ConversationScreen extends StatefulWidget {
  const ConversationScreen(
      {super.key, required this.title, required this.conversation});

  final String title;
  final Conversation conversation;

  @override
  State<ConversationScreen> createState() => _ConversationScreenState();
}

class _ConversationScreenState extends State<ConversationScreen> {
  final composer = TextEditingController();
  bool saving = false;
  Conversation get conversation => widget.conversation;

  @override
  void dispose() {
    composer.dispose();
    super.dispose();
  }

  Future<void> _send() async {
    if (saving || composer.text.trim().isEmpty) return;
    setState(() => saving = true);
    final original = composer.text;
    await _attempt(context, () async {
      await conversation.enqueue(original);
      if (mounted && composer.text == original) composer.clear();
    });
    if (mounted) setState(() => saving = false);
  }

  void _approval(String action, [String value = '']) {
    if (action == 'approvalRetry') {
      unawaited(conversation.refreshApprovals());
    } else if (action.startsWith('approval:')) {
      final choice = object(jsonDecode(value));
      final option = text(choice['option']);
      if (option != null) {
        unawaited(conversation.resolve(
          action.substring('approval:'.length),
          option,
          text(choice['input']) ?? '',
        ));
      }
    }
  }

  Widget _row(BuildContext context, String role, String body,
      {Key? key,
      bool preview = false,
      bool failed = false,
      VoidCallback? open}) {
    final theme = Theme.of(context);
    return Align(
      key: key,
      alignment: role == 'user' ? Alignment.centerRight : Alignment.centerLeft,
      child: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 640),
        child: Card(
          color: role == 'user'
              ? theme.colorScheme.primaryContainer
              : theme.colorScheme.surfaceContainer,
          child: InkWell(
            onLongPress: () => Clipboard.setData(ClipboardData(text: body)),
            child: Padding(
              padding: const EdgeInsets.all(12),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                mainAxisSize: MainAxisSize.min,
                children: [
                  ChatMarkdown(body, style: theme.textTheme.bodyMedium!),
                  if (open != null)
                    TextButton(onPressed: open, child: const Text('读取原文')),
                  if (preview) Text('预览', style: theme.textTheme.labelSmall),
                  if (failed) Text('处理失败', style: theme.textTheme.labelSmall),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }

  String _bodyPreview(String body) =>
      body.length > 3000 ? String.fromCharCodes(body.runes.take(3000)) : body;

  void _readMessage(Message preview) {
    Navigator.of(context).push<void>(MaterialPageRoute(
      builder: (_) => ReadingScreen(
        title: preview.role == 'tool' ? '工具原文' : '消息原文',
        load: () async {
          final message = await conversation.readFullMessage(preview);
          return [
            if (message.body.isNotEmpty)
              ReadingSection(message.toolName ?? '正文', message.body),
            for (final call in message.toolCalls) _toolArguments(call),
          ];
        },
      ),
    ));
  }

  ReadingSection _toolArguments(Json call) {
    final function = call['function'];
    final fields = function is Json ? function : call;
    final name = text(fields['name']) ?? '工具参数';
    final arguments = fields['arguments'];
    return ReadingSection(
        name,
        arguments is String
            ? arguments
            : const JsonEncoder.withIndent('  ').convert(arguments ?? fields));
  }

  void _showRun(BuildContext context, Json run) {
    final runId = text(run['run_id']);
    if (runId == null) return;
    Navigator.of(context).push<void>(
      MaterialPageRoute(
          builder: (_) => Scaffold(
                appBar: AppBar(title: const Text('运行详情')),
                body: TaskDetailBody(
                  data: TaskSnapshot({
                    'version': 1,
                    'id': runId,
                    'title': widget.title,
                    'status': run['state'] == 'queued' ? '等待执行' : '运行中',
                    'mode': '',
                    'source': '',
                    'role': '',
                    'action': '',
                    'input': '',
                    'result': '',
                    'error': '',
                    'canOpen': false,
                    'running': 1,
                    'done': 0,
                    'failed': 0,
                    'progress': 0.0,
                    'events': const [],
                  }),
                  onOpen: () {},
                  action: (_, [String value = '']) {},
                ),
              )),
    );
  }

  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: conversation,
        builder: (context, _) {
          final pending = conversation.pending;
          final visible = <Widget>[
            if (conversation.hasOlder)
              TextButton(
                onPressed: conversation.historyBusy
                    ? null
                    : () => conversation.refresh(older: true),
                child: const Text('加载更早消息'),
              ),
            for (final message in conversation.history)
              if (message.role == 'tool' ||
                  (message.body.isEmpty && message.toolCalls.isNotEmpty))
                ListTile(
                  dense: true,
                  title: Text(message.toolName ??
                      (message.role == 'tool' ? '工具结果' : '工具参数')),
                  trailing: const Icon(Icons.chevron_right),
                  onTap: () => _readMessage(message),
                )
              else if ((message.role == 'user' ||
                      message.role == 'assistant') &&
                  message.body.isNotEmpty)
                _row(context, message.role, _bodyPreview(message.body),
                    preview: message.preview || message.body.length > 3000,
                    open: message.opensReader
                        ? () => _readMessage(message)
                        : null,
                    key: ValueKey(
                        message.stableId ?? 'history-${message.position}')),
            for (final turn in conversation.finished) ...[
              if (!conversation.hasRecordedUserMessage(turn.request,
                  baseline: turn.baseline))
                _row(context, 'user', turn.request.message),
              _row(context, 'assistant', turn.answer),
            ],
            for (final item in pending)
              if (!conversation.hasRecordedUserMessage(item))
                _row(context, 'user', item.message,
                    key: ValueKey(item.id),
                    failed: item.state == SendState.failed),
            if (conversation.partial.isNotEmpty)
              _row(context, 'assistant', conversation.partial,
                  key: const ValueKey('stream')),
          ];
          return Scaffold(
            appBar: AppBar(
              title: Text(widget.title),
              actions: [
                IconButton(
                  tooltip: '同步历史',
                  onPressed: () {
                    if (conversation.link == LinkState.offline) {
                      unawaited(conversation.reconnect());
                    } else {
                      unawaited(conversation.refresh());
                    }
                  },
                  icon: const Icon(Icons.refresh),
                ),
              ],
            ),
            body: SafeArea(
              child: Column(
                children: [
                  if (conversation.historyBusy) const LinearProgressIndicator(),
                  if (conversation.error case final String error)
                    ListTile(dense: true, title: Text(error)),
                  if (conversation.waitingForReconciliation)
                    const ListTile(dense: true, title: Text('等待电脑确认，刷新可核对历史')),
                  for (final run in conversation.activity)
                    ListTile(
                      leading: const Icon(Icons.timelapse),
                      title: Text(run['state'] == 'queued' ? '等待执行' : '运行中'),
                      trailing: const Icon(Icons.chevron_right),
                      onTap: () => _showRun(context, run),
                    ),
                  Expanded(
                    child: ListView.builder(
                      padding: const EdgeInsets.symmetric(
                          horizontal: 12, vertical: 4),
                      reverse: true,
                      itemCount: visible.length,
                      itemBuilder: (context, index) =>
                          visible[visible.length - index - 1],
                    ),
                  ),
                  if (conversation.approvals
                      .any((item) => item.needsSecureInput))
                    const ListTile(dense: true, title: Text('凭据审批需要安全输入窗口')),
                  ChatApprovals(
                    rows: [
                      for (final approval in conversation.approvals)
                        if (!approval.needsSecureInput) approval.view,
                    ],
                    hasError: conversation.approvalError,
                    action: _approval,
                  ),
                  Padding(
                    padding: const EdgeInsets.all(12),
                    child: Row(
                      children: [
                        Expanded(
                            child: TextField(
                          controller: composer,
                          decoration: const InputDecoration(labelText: '消息'),
                          minLines: 1,
                          maxLines: 4,
                        )),
                        if (conversation.canStop)
                          IconButton(
                            tooltip: '停止',
                            onPressed: () =>
                                _attempt(context, conversation.stop),
                            icon: const Icon(Icons.stop_circle_outlined),
                          ),
                        IconButton(
                          tooltip: '发送',
                          onPressed: saving ? null : _send,
                          icon: const Icon(Icons.send),
                        ),
                      ],
                    ),
                  ),
                ],
              ),
            ),
          );
        },
      );
}

class CronScreen extends StatefulWidget {
  const CronScreen({super.key, required this.gateway});

  final Gateway gateway;

  @override
  State<CronScreen> createState() => _CronScreenState();
}

class _CronScreenState extends State<CronScreen> {
  List<CronJob> jobs = const [];
  final writing = <String>{};
  String? error;
  bool loading = false;
  int _revision = 0;

  @override
  void initState() {
    super.initState();
    unawaited(_refresh());
  }

  Future<void> _refresh() async {
    final revision = ++_revision;
    setState(() {
      loading = true;
      error = null;
    });
    try {
      final result = await widget.gateway.cronJobs();
      if (mounted && revision == _revision) setState(() => jobs = result);
    } on Exception catch (failure) {
      if (mounted && revision == _revision) {
        setState(() => error = displayError(failure));
      }
    } finally {
      if (mounted && revision == _revision) setState(() => loading = false);
    }
  }

  Future<void> _toggle(CronJob job) async {
    if (!writing.add(job.id)) return;
    setState(() {});
    await _attempt(context, () async {
      await widget.gateway.setCronEnabled(job.id, !job.enabled);
      if (mounted) await _refresh();
    });
    if (mounted) setState(() => writing.remove(job.id));
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(
          title: const Text('定时任务'),
          actions: [
            IconButton(
                tooltip: '刷新',
                onPressed: _refresh,
                icon: const Icon(Icons.refresh))
          ],
        ),
        body: ListView(
          children: [
            if (loading) const LinearProgressIndicator(),
            if (error case final String message)
              ListTile(
                  title: Text(message),
                  trailing:
                      TextButton(onPressed: _refresh, child: const Text('重试'))),
            if (jobs.isEmpty && !loading && error == null)
              const ListTile(title: Text('暂无定时任务')),
            for (final job in jobs)
              SwitchListTile(
                title: Text(job.name),
                value: job.enabled,
                onChanged:
                    writing.contains(job.id) ? null : (_) => _toggle(job),
              ),
          ],
        ),
      );
}
