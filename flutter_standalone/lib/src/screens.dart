import 'dart:async';
import 'dart:convert';

import 'package:file_selector/file_selector.dart';

// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:task_detail/appearance.dart';
import 'package:task_detail/chat_approvals.dart';
import 'package:task_detail/chat_history.dart';
import 'package:task_detail/chat_rich_preview.dart';
import 'package:task_detail/clover_mark.dart';
import 'package:task_detail/task_detail.dart';

import 'attachment_screen.dart';
import 'chat_link_cards.dart';
import 'client.dart';
import 'conversation.dart';
import 'conversation_pet.dart';
import 'delivery_media.dart';
import 'device_pets.dart';
import 'pet_activity.dart';
import 'gateway.dart';
import 'legacy_recovery.dart';
import 'legacy_screen.dart';
import 'memory_screen.dart';
import 'models.dart';
import 'open_ui.dart';
import 'pairing_code.dart';
import 'pairing_screen.dart';
import 'reading_screen.dart';
import 'recap_screen.dart';
import 'server_management_screen.dart';
import 'storage.dart' show SendState;
import 'tasks_screen.dart';
import 'terminal_screen.dart';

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
  const LuckyHome({super.key, required this.client, this.recovery});
  final Client client;
  final LegacyRecovery? recovery;

  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: client,
        builder: (context, _) {
          if (client.restoring) {
            return const Scaffold(
                body: Center(child: CircularProgressIndicator()));
          }
          final workspace = client.current;
          final legacy = recovery;
          void openLegacy() =>
              Navigator.of(context).push<void>(MaterialPageRoute(
                builder: (_) =>
                    LegacyRecoveryScreen(recovery: legacy!, client: client),
              ));
          final onLegacy = legacy?.visible == true ? openLegacy : null;
          if (workspace == null) {
            return ComputersScreen(client: client, onLegacy: onLegacy);
          }
          return SessionsScreen(
            key: ValueKey(workspace.gateway.computer.id),
            workspace: workspace,
            onLegacy: onLegacy,
            recovery: legacy,
            onComputers: () => Navigator.of(context).push<void>(
              MaterialPageRoute(
                  builder: (_) => ComputersScreen(client: client, modal: true)),
            ),
          );
        },
      );
}

class ComputersScreen extends StatefulWidget {
  const ComputersScreen(
      {super.key, required this.client, this.modal = false, this.onLegacy});

  final Client client;
  final bool modal;
  final VoidCallback? onLegacy;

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

  Future<void> _pairWithCode() async {
    final code = await showDialog<PairingCode>(
      context: context,
      builder: (_) => const PairingCodeDialog(),
    );
    if (!mounted || code == null || widget.client.pairing) return;
    _selected(await widget.client.pair(
      code.address.toString(),
      code.token,
      bearer: false,
      name: code.name,
    ));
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
                      title: Text(computer.name ?? computer.address.toString()),
                      subtitle: computer.name == null
                          ? null
                          : Text(computer.address.toString()),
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
                  if (client.storageReady)
                    OutlinedButton.icon(
                      onPressed: client.pairing ? null : _pairWithCode,
                      icon: const Icon(Icons.qr_code_scanner),
                      label: const Text('二维码配对'),
                    ),
                  if (widget.onLegacy != null)
                    TextButton(
                        onPressed: widget.onLegacy,
                        child: const Text('恢复旧版数据')),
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
      {super.key,
      required this.workspace,
      required this.onComputers,
      this.onLegacy,
      this.recovery});

  final Workspace workspace;
  final VoidCallback onComputers;
  final VoidCallback? onLegacy;
  final LegacyRecovery? recovery;

  Future<void> _open(BuildContext context, Session session) async {
    final conversation = workspace.open(session);
    await Navigator.of(context).push<void>(
      MaterialPageRoute(
          builder: (_) => ConversationScreen(
                title: session.title,
                conversation: conversation,
                recovery: recovery,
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
              onSelected: (value) {
                if (value == 'pets') {
                  unawaited(PetScope.of(context)?.manage(context));
                  return;
                }
                Navigator.of(context).push<void>(
                  MaterialPageRoute(
                      builder: (_) => switch (value) {
                            'memory' => MemoryScreen(workspace: workspace),
                            'config' =>
                              RuntimeConfigScreen(workspace: workspace),
                            _ => PluginsScreen(workspace: workspace),
                          }),
                );
              },
              itemBuilder: (_) => const [
                PopupMenuItem(value: 'config', child: Text('服务器配置')),
                PopupMenuItem(value: 'plugins', child: Text('插件')),
                PopupMenuItem(value: 'memory', child: Text('记忆')),
                PopupMenuItem(value: 'pets', child: Text('桌宠管理')),
              ],
            ),
            if (onLegacy != null)
              IconButton(
                tooltip: '旧版数据',
                icon: const Icon(Icons.restore_page_outlined),
                onPressed: onLegacy,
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
                    subtitle: session.recap == null
                        ? null
                        : Text(session.recap!.firstLine,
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
      {super.key,
      required this.title,
      required this.conversation,
      this.recovery});

  final String title;
  final Conversation conversation;
  final LegacyRecovery? recovery;

  @override
  State<ConversationScreen> createState() => _ConversationScreenState();
}

class _ConversationScreenState extends State<ConversationScreen> {
  final composer = TextEditingController();
  bool saving = false;
  bool pickingAttachment = false;
  int edits = 0;
  bool get _canSend =>
      !saving &&
      !pickingAttachment &&
      (composer.text.trim().isNotEmpty ||
          conversation.draftAttachments.isNotEmpty);
  String? pendingDraft;
  Timer? draftTimer;
  late final AppLifecycleListener lifecycle;
  List<Message>? projectedHistory;
  Map<Message, OpenUiPreview> previews = const {};
  Map<String, Json> projectedUpdates = const {};
  Map<String, OpenUiPreview> livePreviews = const {};

  Conversation get conversation => widget.conversation;

  @override
  void initState() {
    super.initState();
    lifecycle = AppLifecycleListener(
      onPause: _flushDraft,
      onDetach: _flushDraft,
      onRestart: _refreshRecap,
    );
    unawaited(_restoreDraft());
  }

  Future<void> _refreshRecap() async {
    if (!conversation.canReadRecap || ModalRoute.isCurrentOf(context) != true) {
      return;
    }
    try {
      await conversation.readRecap();
    } on Exception {
      // Keep the last preview. Opening the detail explicitly offers retry.
    }
  }

  Future<void> _restoreDraft() => _attempt(context, () async {
        final value = await conversation.readDraft();
        if (!mounted) return;
        setState(() {
          if (edits != 0) return;
          composer.value = TextEditingValue(
            text: value,
            selection: TextSelection.collapsed(offset: value.length),
          );
        });
      });

  List<Json> get _oldDrafts =>
      widget.recovery
          ?.draftOptions(conversation.computerId, conversation.sessionId) ??
      const [];

  Future<void> _recoverDraft() async {
    final options = _oldDrafts;
    final chosen = await showDialog<Json>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('认领旧版草稿'),
        content: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            for (final draft in options)
              ListTile(
                title: Text(requiredString(draft, 'text'),
                    maxLines: 3, overflow: TextOverflow.ellipsis),
                subtitle: Text(draft['unassigned'] == true
                    ? '归属未确认 · 认领到当前会话'
                    : '当前电脑的旧版草稿'),
                onTap: () => Navigator.pop(context, draft),
              ),
          ],
        ),
        actions: [
          TextButton(
              onPressed: () => Navigator.pop(context), child: const Text('取消')),
        ],
      ),
    );
    if (!mounted || chosen == null) return;
    await _attempt(context, () async {
      final previousEdit = edits;
      final value = requiredString(chosen, 'text');
      if (composer.text.isNotEmpty || !await conversation.recoverDraft(value)) {
        throw const GatewayException('当前会话已有草稿');
      }
      if (mounted && previousEdit == edits) {
        composer.value = TextEditingValue(
          text: value,
          selection: TextSelection.collapsed(offset: value.length),
        );
      }
    });
  }

  void _draftChanged(String value) {
    edits++;
    pendingDraft = value;
    draftTimer?.cancel();
    draftTimer = Timer(const Duration(milliseconds: 300), _flushDraft);
  }

  void _flushDraft() {
    draftTimer?.cancel();
    final value = pendingDraft;
    if (value == null) return;
    pendingDraft = null;
    final savedEdit = edits;
    unawaited(conversation.saveDraft(value).catchError((Object error) {
      if (edits != savedEdit || saving) return;
      pendingDraft ??= value;
      if (mounted) {
        ScaffoldMessenger.of(context)
            .showSnackBar(const SnackBar(content: Text('草稿保存失败，请稍后重试')));
      }
    }));
  }

  @override
  void dispose() {
    _flushDraft();
    lifecycle.dispose();
    composer.dispose();
    super.dispose();
  }

  Future<void> _pickAttachment() async {
    if (pickingAttachment || saving) return;
    final target = conversation;
    setState(() => pickingAttachment = true);
    await _attempt(context, () async {
      final file = await openFile();
      if (file == null || !mounted || !identical(conversation, target)) return;
      final size = await file.length();
      if (!mounted || !identical(conversation, target)) return;
      final item =
          await target.gateway.uploadFile(file.name, size, file.openRead());
      if (mounted && identical(conversation, target)) {
        await target.addDraftAttachment(item);
      }
    });
    if (mounted) setState(() => pickingAttachment = false);
  }

  Future<void> _send() async {
    if (!_canSend) return;
    setState(() => saving = true);
    final original = composer.text;
    final files = conversation.draftAttachments;
    final sentEdit = edits;
    final savedDraft = conversation.draft;
    draftTimer?.cancel();
    pendingDraft = null;
    var submitted = false;
    await _attempt(context, () async {
      await conversation.enqueue(original,
          clearDraftIf: savedDraft, attachments: files);
      submitted = true;
      if (mounted && edits == sentEdit) composer.clear();
    });
    if (!submitted && edits == sentEdit) {
      pendingDraft ??= original;
      if (!mounted) _flushDraft();
    }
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

  Widget _approvalPanel() {
    final approvals = conversation.approvals;
    return Column(
      mainAxisSize: MainAxisSize.min,
      children: [
        if (approvals.any((item) => item.needsSecureInput))
          const ListTile(dense: true, title: Text('凭据审批需要安全输入窗口')),
        ChatApprovals(
          rows: [
            for (final approval in approvals)
              if (!approval.needsSecureInput) approval.view,
          ],
          hasError: conversation.approvalError,
          action: _approval,
        ),
      ],
    );
  }

  void _petTapped() {
    if (conversation.link != LinkState.online) {
      unawaited(conversation.reconnect());
      return;
    }
    if (conversation.approvals.isNotEmpty) {
      unawaited(showModalBottomSheet<void>(
        context: context,
        useSafeArea: true,
        isScrollControlled: true,
        builder: (context) => SafeArea(
          child: SingleChildScrollView(
            padding: const EdgeInsets.all(12),
            child: ListenableBuilder(
              listenable: conversation,
              builder: (context, _) => Column(
                mainAxisSize: MainAxisSize.min,
                children: [
                  const ListTile(title: Text('待处理审批')),
                  if (conversation.link != LinkState.online)
                    const ListTile(title: Text('等待重新连接'))
                  else if (conversation.approvals.isEmpty &&
                      !conversation.approvalError)
                    const ListTile(title: Text('当前没有待处理的审批'))
                  else
                    _approvalPanel(),
                ],
              ),
            ),
          ),
        ),
      ));
      return;
    }
    if (conversation.activity.firstOrNull case final Json run) {
      _showRun(context, run);
    }
  }

  Json _historyRow(String id, String role, String body,
          {bool live = false,
          bool full = false,
          String? delivery,
          String? openUi,
          List<ChatAttachment> attachments = const []}) =>
      {
        'key': id,
        'id': id,
        'role': role,
        'body': body,
        'markdown': role == 'assistant',
        'live': live,
        'full': full,
        if (delivery != null) 'delivery': delivery,
        if (openUi != null) 'openUi': openUi,
        if (attachments.isNotEmpty)
          'media': [
            for (final item in attachments)
              {'name': item.name, 'kind': item.type},
          ],
      };

  Json _terminalRow(String task) =>
      _historyRow('terminal-monitor-$task', 'assistant', '后台终端 · 已启动',
          openUi: conversation.terminals.cursor(task) == 0 ? '查看进度' : '继续查看');

  String _historyId(Message message) =>
      'history-${message.stableId ?? message.position}';

  void _historyAction(String action, String id, Map<String, Message> documents,
      Map<String, OpenUiPreview> transientPreviews, List<Json> rows) {
    switch (action) {
      case 'historyRefresh':
        _refresh();
      case 'historyMore':
        unawaited(conversation.refresh(older: true));
      case 'historyFull' || 'historyProcess':
        final message = documents[id];
        if (message != null) _readMessage(message);
      case 'historyMedia':
        const prefix = 'terminal-monitor-';
        if (id.startsWith(prefix)) {
          final task = id.substring(prefix.length);
          final origin = conversation;
          if (origin.terminals.contains(task)) {
            unawaited(Navigator.of(context)
                .push<void>(MaterialPageRoute(
              builder: (_) => TerminalScreen(conversation: origin, task: task),
            ))
                .then((_) {
              if (mounted) setState(() {});
            }));
          }
          return;
        }
        final message = documents[id];
        final preview = previews[message] ?? transientPreviews[id];
        if (preview?.label != null) {
          final body = message?.body ??
              text(rows.where((row) => row['id'] == id).firstOrNull?['body']) ??
              '';
          unawaited(_showOpenUi(body, preview!));
          return;
        }
        final files = preview?.attachments ??
            message?.attachments ??
            conversation.pending
                .where((item) => 'pending-${item.id}' == id)
                .firstOrNull
                ?.attachments ??
            conversation.finished
                .where((turn) => 'sent-${turn.request.id}' == id)
                .firstOrNull
                ?.request
                .attachments;
        if (files != null && files.isNotEmpty) {
          unawaited(_openAttachments(files));
        }
      case 'historyCopy':
        final value = rows.where((row) => row['id'] == id).firstOrNull?['body'];
        if (value is String) {
          unawaited(Clipboard.setData(ClipboardData(text: value)));
        }
    }
  }

  Future<void> _showOpenUi(String original, OpenUiPreview preview) {
    final owner = conversation;
    final gateway = owner.gateway;
    final files = preview.attachments;
    return showDialog<void>(
      context: context,
      builder: (dialogContext) => ListenableBuilder(
        listenable: owner,
        builder: (context, _) {
          final shown = owner.currentOpenUi(preview);
          final media = shown.media;
          final canPlay = media != null &&
              owner.link == LinkState.online &&
              DeliveryMediaScreen.supports(media);
          return ChatRichPreviewDialog(
            document: {
              'nodes': conversation.actionNodes(shown),
              'attachments': [
                for (final (index, file) in files.indexed)
                  {
                    'index': index,
                    'name': file.name,
                    'kind': canPlay && identical(media.file, file)
                        ? media.kind
                        : file.type == 'image' && !shown.isDelivery
                            ? 'image'
                            : 'file',
                    'downloadLabel': '查看附件',
                  },
              ],
              'extra': shown.tree != null,
            },
            action: (action, [String value = '']) {
              if (!mounted ||
                  !identical(conversation, owner) ||
                  !identical(conversation.gateway, gateway)) {
                return;
              }
              switch (action) {
                case 'richChoice':
                  final parts = value.split(':');
                  if (parts.length != 2) return;
                  final node = int.tryParse(parts[0]);
                  final choice = int.tryParse(parts[1]);
                  if (node == null || choice == null) return;
                  unawaited(_attempt(dialogContext,
                      () => conversation.chooseOpenUi(shown, node, choice)));
                case 'richDownload' || 'richAttachment':
                  final index = int.tryParse(value);
                  if (index == null || index < 0 || index >= files.length) {
                    return;
                  }
                  if (action == 'richAttachment' &&
                      canPlay &&
                      identical(media.file, files[index])) {
                    if (owner.link != LinkState.online) return;
                    Navigator.of(dialogContext).push<void>(MaterialPageRoute(
                      builder: (_) => DeliveryMediaScreen(
                        owner: owner,
                        media: media,
                      ),
                    ));
                  } else {
                    unawaited(_openAttachments([files[index]]));
                  }
                case 'richOriginal':
                  Navigator.of(dialogContext).push<void>(MaterialPageRoute(
                    builder: (_) => ReadingScreen(
                      title: '卡片原文',
                      load: () async => [
                        if (original.isNotEmpty) ReadingSection('正文', original),
                        ReadingSection(
                            'OpenUI',
                            const JsonEncoder.withIndent('  ')
                                .convert(shown.tree)),
                      ],
                    ),
                  ));
              }
            },
          );
        },
      ),
    );
  }

  Future<void> _openAttachments(List<ChatAttachment> files) async {
    final gateway = conversation.gateway;
    final item = files.length == 1
        ? files.single
        : await showModalBottomSheet<ChatAttachment>(
            context: context,
            builder: (context) => SafeArea(
              child: ListView(
                shrinkWrap: true,
                children: [
                  for (final file in files)
                    ListTile(
                      leading: const Icon(Icons.description_outlined),
                      title: Text(file.name),
                      onTap: () => Navigator.of(context).pop(file),
                    ),
                ],
              ),
            ),
          );
    if (!mounted || item == null || !identical(gateway, conversation.gateway)) {
      return;
    }
    await Navigator.of(context).push<void>(MaterialPageRoute(
      builder: (_) => AttachmentScreen(attachment: item, gateway: gateway),
    ));
  }

  void _refresh() {
    if (conversation.link == LinkState.offline) {
      unawaited(conversation.reconnect());
    } else {
      unawaited(conversation.refresh());
    }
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

  Future<void> _confirmStopRun(Json run) async {
    final target = conversation;
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        scrollable: true,
        title: const Text('停止这次运行？'),
        content:
            Text("${widget.title}\n运行 ID  ${run['run_id']}\n其他运行和待发消息会保留。"),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context, false),
            child: const Text('返回'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(context, true),
            child: const Text('停止运行'),
          ),
        ],
      ),
    );
    if (confirmed != true || !mounted || !identical(target, conversation)) {
      return;
    }
    await _attempt(context, () => target.stopRun(run));
  }

  Widget _activityRow(Json run) {
    final id = text(run['run_id']);
    final stopping = conversation.stoppingRun(run);
    return ListTile(
      dense: true,
      leading: const Icon(Icons.timelapse),
      title: Text(stopping
          ? '正在停止'
          : run['state'] == 'queued'
              ? '等待执行'
              : '运行中'),
      subtitle: id == null
          ? null
          : Text(id, maxLines: 1, overflow: TextOverflow.ellipsis),
      trailing: conversation.canStopRun(run)
          ? IconButton(
              tooltip: '停止运行 $id',
              onPressed: () => _confirmStopRun(run),
              icon: const Icon(Icons.stop_circle_outlined),
            )
          : const Icon(Icons.chevron_right),
      onTap: id == null ? null : () => _showRun(context, run),
    );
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

  Widget _compose(BuildContext context) {
    final palette = Theme.of(context).colorScheme;
    final files = conversation.draftAttachments;
    return Column(
      mainAxisSize: MainAxisSize.min,
      children: [
        if (files.isNotEmpty)
          SizedBox(
            height: 44,
            child: ListView.separated(
              padding: const EdgeInsets.symmetric(horizontal: 12),
              scrollDirection: Axis.horizontal,
              itemCount: files.length,
              separatorBuilder: (context, index) => const SizedBox(width: 8),
              itemBuilder: (context, index) {
                final file = files[index];
                return InputChip(
                  label: ConstrainedBox(
                    constraints: const BoxConstraints(maxWidth: 140),
                    child: Text(file.name, overflow: TextOverflow.ellipsis),
                  ),
                  onDeleted: saving
                      ? null
                      : () => _attempt(
                            context,
                            () => conversation.removeDraftAttachment(file.key),
                          ),
                );
              },
            ),
          ),
        Padding(
          padding: const EdgeInsets.fromLTRB(12, 8, 12, 12),
          child: DecoratedBox(
            decoration: BoxDecoration(
              color: palette.surfaceContainerLow,
              borderRadius: BorderRadius.circular(CloverRadii.composerPill),
              border: Border.all(
                  color: palette.outlineVariant, width: CloverRadii.hairline),
            ),
            child: Padding(
              padding: const EdgeInsets.fromLTRB(16, 4, 6, 4),
              child: Row(
                crossAxisAlignment: CrossAxisAlignment.end,
                children: [
                  IconButton(
                    tooltip: pickingAttachment ? '正在添加附件' : '添加附件',
                    onPressed:
                        pickingAttachment || saving ? null : _pickAttachment,
                    icon: pickingAttachment
                        ? const SizedBox.square(
                            dimension: 16,
                            child: CircularProgressIndicator(strokeWidth: 2))
                        : const Icon(Icons.attach_file),
                  ),
                  Expanded(
                    child: TextField(
                      controller: composer,
                      onChanged: _draftChanged,
                      decoration: const InputDecoration(
                        hintText: '消息',
                        border: InputBorder.none,
                        filled: false,
                      ),
                      minLines: 1,
                      maxLines: 5,
                    ),
                  ),
                  if (conversation.canStopLocal)
                    IconButton(
                      tooltip: '停止',
                      onPressed: () => _attempt(context, conversation.stop),
                      icon: const Icon(Icons.stop_circle_outlined),
                    ),
                  ListenableBuilder(
                    listenable: composer,
                    builder: (context, _) => IconButton.filled(
                      tooltip: '发送',
                      onPressed: _canSend ? _send : null,
                      icon: const Icon(Icons.arrow_upward),
                    ),
                  ),
                ],
              ),
            ),
          ),
        ),
      ],
    );
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(
          title: Text(widget.title),
          actions: [
            if (PetScope.of(context) case final pets?)
              IconButton(
                tooltip: pets.settings.enabled ? '隐藏桌宠' : '显示桌宠',
                icon: const CloverMark(size: 24, animate: false),
                onPressed: () =>
                    pets.change(context, enabled: !pets.settings.enabled),
                onLongPress: () => pets.manage(context),
              ),
            IconButton(
              tooltip: '会话回顾',
              icon: const Icon(Icons.history_outlined),
              onPressed: () => openRecap(context, conversation, widget.title),
            ),
            if (_oldDrafts.isNotEmpty)
              IconButton(
                tooltip: '认领旧版草稿',
                icon: const Icon(Icons.history_edu_outlined),
                onPressed: _recoverDraft,
              ),
            IconButton(
              tooltip: '同步历史',
              icon: const Icon(Icons.refresh),
              onPressed: _refresh,
            ),
          ],
        ),
        body: SafeArea(
          child: ListenableBuilder(
            listenable: conversation,
            builder: (context, _) {
              final updates = conversation.openUiUpdates;
              final updatesChanged = !identical(projectedUpdates, updates);
              if (updatesChanged) {
                livePreviews = {
                  for (final MapEntry(:key, :value) in updates.entries)
                    key: identical(projectedUpdates[key], value)
                        ? livePreviews[key]!
                        : previewOpenUi(value, conversation.gateway,
                            liveOwner: key),
                };
                projectedUpdates = updates;
              }
              if (updatesChanged ||
                  !identical(projectedHistory, conversation.history)) {
                projectedHistory = conversation.history;
                previews = projectOpenUi(
                    conversation.history, conversation.gateway,
                    updates: updates);
              }
              final runs = conversation.activity;
              final transientPreviews = <String, OpenUiPreview>{
                if (livePreviews[conversation.activeRequestId]
                    case final OpenUiPreview live)
                  'stream': live,
                for (final turn in conversation.finished)
                  if (livePreviews[turn.request.id]
                      case final OpenUiPreview finished)
                    'answer-${turn.request.id}': finished,
              };
              final documents = <String, Message>{
                for (final message in conversation.history)
                  if (const {'user', 'assistant', 'tool'}
                      .contains(message.role))
                    _historyId(message): message,
              };
              final rows = <Json>[
                for (final MapEntry(key: id, value: message)
                    in documents.entries) ...[
                  if (message.role == 'tool' ||
                      (message.body.isEmpty && message.toolCalls.isNotEmpty))
                    _historyRow(
                      id,
                      'assistant',
                      message.toolName ??
                          (message.role == 'tool' ? '工具结果' : '工具参数'),
                      full: true,
                      attachments:
                          previews[message]?.attachments ?? message.attachments,
                    )
                  else if (message.body.isNotEmpty ||
                      message.attachments.isNotEmpty ||
                      previews[message] != null)
                    _historyRow(id, message.role, _bodyPreview(message.body),
                        full: message.opensReader,
                        openUi: previews[message]?.label,
                        attachments: previews[message]?.attachments ??
                            message.attachments),
                  if (conversation.terminals.history[message]
                      case final String task)
                    _terminalRow(task),
                ],
                for (final turn in conversation.finished) ...[
                  if (!conversation.hasRecordedUserMessage(turn.request,
                      baseline: turn.baseline))
                    _historyRow(
                        'sent-${turn.request.id}', 'user', turn.request.message,
                        attachments: turn.request.attachments),
                  _historyRow(
                      'answer-${turn.request.id}', 'assistant', turn.answer,
                      openUi: transientPreviews['answer-${turn.request.id}']
                          ?.label),
                ],
                for (final item in conversation.pending)
                  if (!conversation.hasRecordedUserMessage(item))
                    _historyRow(
                      'pending-${item.id}',
                      'user',
                      item.message,
                      attachments: item.attachments,
                      delivery: switch (item.state) {
                        SendState.queued => '待发送',
                        SendState.dispatched => '等待电脑确认',
                        SendState.stopping => '正在停止',
                        SendState.failed => '处理失败',
                        SendState.cancelled => null,
                      },
                    ),
                for (final task in conversation.terminals.live)
                  _terminalRow(task),
                if (conversation.partial.isNotEmpty ||
                    transientPreviews['stream']?.label != null)
                  _historyRow('stream', 'assistant', conversation.partial,
                      live: true, openUi: transientPreviews['stream']?.label),
              ];
              return Column(
                children: [
                  if (conversation.waitingForReconciliation)
                    const ListTile(dense: true, title: Text('等待电脑确认，刷新可核对历史')),
                  if (runs.isNotEmpty)
                    ConstrainedBox(
                      constraints: const BoxConstraints(maxHeight: 144),
                      child: ListView.builder(
                        primary: false,
                        shrinkWrap: true,
                        itemCount: runs.length,
                        itemBuilder: (_, index) => _activityRow(runs[index]),
                      ),
                    ),
                  Expanded(
                    child: Stack(
                      fit: StackFit.expand,
                      children: [
                        ChatHistory(
                          messageFooter: ChatLinkCards.new,
                          data: {
                            'window': conversation.sessionId,
                            'rows': rows,
                            'loading': conversation.historyBusy,
                            'more': conversation.hasOlder,
                            'canQuote': false,
                            'formattedPreview': false,
                            if (conversation.error != null)
                              'notice': conversation.error,
                          },
                          action: (action, [String id = '']) => _historyAction(
                              action, id, documents, transientPreviews, rows),
                        ),
                        if (PetScope.of(context) case final pets?
                            when pets.settings.enabled)
                          DevicePet(
                            pets: pets,
                            activity: (revision) =>
                                petActivity(conversation, revision),
                            onTap: _petTapped,
                          ),
                      ],
                    ),
                  ),
                  if (conversation.recap case final recap?
                      when !conversation.replying)
                    RecapCard(
                      key: ObjectKey(conversation),
                      recap: recap,
                      onOpen: () =>
                          openRecap(context, conversation, widget.title),
                    ),
                  _approvalPanel(),
                  _compose(context),
                ],
              );
            },
          ),
        ),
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
