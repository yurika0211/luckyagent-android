// ignore: deprecated_member_use
import 'package:flutter/material.dart';

import 'appearance.dart';
import 'chat_advanced.dart';
import 'chat_approvals.dart';
import 'chat_history.dart';
import 'chat_media.dart';
import 'workspace_ui.dart';

class ChatPage extends StatefulWidget {
  const ChatPage({super.key, required this.data, required this.action});
  final Map data;
  final PageAction action;

  @override
  State<ChatPage> createState() => _ChatPageState();
}

class _ChatPageState extends State<ChatPage> {
  late final input = TextEditingController(text: widget.data['text']);
  late final sheetData = ValueNotifier<Map>(widget.data);
  int sequence = 0;
  int? sending;
  bool attachmentMenu = false;
  ChatHistory? _history;

  // ChatHistory holds its own scroll/read state. A draft acknowledgement
  // reuses both maps and must not rebuild the visible timeline. historyAction
  // reads the current widget at invocation, including after a host update.
  ChatHistory history(Map data) {
    final rows = data['history'] as Map;
    final images = data['thumbnails'] as Map? ?? const {};
    final cached = _history;
    if (cached != null &&
        identical(cached.data, rows) &&
        identical(cached.thumbnails, images)) {
      return cached;
    }
    return _history = ChatHistory(
      data: rows,
      action: historyAction,
      thumbnails: images,
    );
  }

  @override
  void didUpdateWidget(ChatPage oldWidget) {
    super.didUpdateWidget(oldWidget);
    final ack = widget.data['ack'] as int;
    if (sending != null && ack >= sending!) sending = null;
    // Never replace newer local input (including an IME composing range)
    // with a snapshot generated while a previous keystroke was in flight.
    final text = widget.data['text'] as String;
    if (ack >= sequence && input.text != text) {
      input.value = TextEditingValue(
          text: text, selection: TextSelection.collapsed(offset: text.length));
    }
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted) sheetData.value = widget.data;
    });
  }

  @override
  void dispose() {
    sheetData.dispose();
    input.dispose();
    super.dispose();
  }

  void historyAction(String name, [String value = '']) {
    if (name == 'historyFull' || name == 'historyProcess') {
      openSheet(name, value);
      return;
    }
    if (name == 'historyRetry' || name == 'historyContinue') {
      final data = widget.data;
      final drafting = input.text.isNotEmpty ||
          (data['quote'] as String).isNotEmpty ||
          (data['quoteId'] as String? ?? '').isNotEmpty ||
          (data['media'] as List? ?? const []).isNotEmpty;
      if (drafting ||
          sending != null ||
          data['busy'] == true ||
          (data['recording'] as Map? ?? const {}).isNotEmpty ||
          data['composerStatus']?['executing'] == true ||
          data['composerStatus']?['expand'] == true) {
        ScaffoldMessenger.of(context)
          ..clearSnackBars()
          ..showSnackBar(SnackBar(
            content: Text(drafting ? '请先处理草稿或引用，再重试' : '请等当前消息处理完成后再重试'),
            duration: const Duration(seconds: 2),
          ));
        return;
      }
    }
    widget.action(name, value);
  }

  Future<void> openSheet(String action, [String value = '']) async {
    widget.action(action, value);
    await showModalBottomSheet<void>(
      context: context,
      useSafeArea: true,
      isScrollControlled: true,
      showDragHandle: true,
      builder: (context) => FractionallySizedBox(
        heightFactor: .82,
        child: ValueListenableBuilder<Map>(
          valueListenable: sheetData,
          builder: (context, data, _) {
            void send(String name, [String value = '']) {
              widget.action(name, value);
              if (name == 'modelSelect') Navigator.pop(context);
            }

            return switch (action) {
              'modelOpen' => ChatModelSheet(
                  data: data['models'] as Map? ?? const {}, action: send),
              'historyProcess' => ChatProcessSheet(
                  data: data['process'] as Map? ?? const {}, action: send),
              _ => Column(children: [
                  const ChatSheetTitle('消息全文'),
                  Expanded(
                      child: ChatDetailReading(
                          data: data['fullMessage'] as Map? ?? const {},
                          action: send)),
                ]),
            };
          },
        ),
      ),
    );
    if (mounted)
      widget.action(action == 'modelOpen' ? 'modelDismiss' : 'detailDismiss');
  }

  void submit() {
    if (sending != null) return;
    setState(() => sending = ++sequence);
    final text = input.text;
    input.clear();
    final quote = widget.data['quoteId'] ?? '';
    final batch = widget.data['mediaBatch'] as String? ?? '';
    final action = batch.isEmpty ? 'send:$quote' : 'sendMedia:$batch:$quote';
    widget.action(action, '$sequence\n$text');
  }

  @override
  Widget build(BuildContext context) => LayoutBuilder(builder: buildPage);

  Widget buildPage(BuildContext context, BoxConstraints bounds) {
    final data = widget.data;
    final quote = data['quote'] as String;
    final busy = data['busy'] == true;
    final queued = data['queued'] as int;
    final theme = Theme.of(context);
    final colors = theme.colorScheme;
    final muted = colors.onSurfaceVariant;
    final activity = data['activity'] as String;
    final media = (data['media'] as List? ?? const []).cast<Map>();
    final recording = data['recording'] as Map? ?? const {};
    final standalone = data['standalone'] == true;
    final captureHint = data['captureHint'] as String? ?? '';
    final composerStatus = data['composerStatus'] as Map? ?? const {};
    final lockedVoice =
        data['voiceLocked'] == true || !data.containsKey('voiceLocked');
    final chrome = data['chrome'] as Map?;
    final searching = (chrome?['search'] as Map? ?? const {}).isNotEmpty;
    final banner = data['banner'] as Map? ?? const {};
    final recap = data['recap'] as Map? ?? const {};
    final activityMode = composerStatus['activity'];
    final executing = activityMode == 'Executing';
    final working = executing || activityMode == 'Generating';
    return Column(children: [
      if (chrome != null)
        FlutterChatChrome(
            data: chrome,
            action: widget.action,
            openModels: () => openSheet('modelOpen')),
      if (banner.isNotEmpty && !searching)
        Card(
          margin: const EdgeInsets.fromLTRB(12, 6, 12, 4),
          child: Padding(
            padding: const EdgeInsets.fromLTRB(12, 8, 12, 0),
            child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  Text(banner['title'] == '' ? '主动研究推荐' : banner['title'],
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: Theme.of(context).textTheme.titleSmall),
                  if (banner['summary'] != '')
                    Text(banner['summary'],
                        maxLines: 2, overflow: TextOverflow.ellipsis),
                  Wrap(children: [
                    TextButton(
                        onPressed: () =>
                            widget.action('bannerOpen', banner['id']),
                        child: const Text('打开会话')),
                    TextButton(
                        onPressed: () =>
                            widget.action('bannerDismiss', banner['id']),
                        child: const Text('关闭')),
                  ]),
                ]),
          ),
        ),
      Expanded(child: history(data)),
      if (!searching) ...[
        // Leave the editor reachable with the IME up, even if a recap,
        // approvals and multiple attachments arrive in the same snapshot.
        ConstrainedBox(
            constraints: BoxConstraints(
                maxHeight:
                    (bounds.maxHeight - 160).clamp(0.0, bounds.maxHeight * .6)),
            child: SingleChildScrollView(
                reverse: true,
                primary: false,
                child: Column(mainAxisSize: MainAxisSize.min, children: [
                  if (recap.isNotEmpty)
                    ChatRecap(data: recap, action: widget.action),
                  ChatApprovals(
                    rows: data['approvals'] as List? ?? const [],
                    hasError: data['approvalsError'] == true,
                    action: widget.action,
                  ),
                  if (data['standalone'] == true)
                    Row(children: [
                      const SizedBox(width: 16),
                      Expanded(
                          child: Text(
                              '独立聊天 · 约 ' +
                                  data['tokens'].toString() +
                                  ' token',
                              maxLines: 2,
                              overflow: TextOverflow.ellipsis)),
                      TextButton(
                          onPressed:
                              busy ? null : () => widget.action('compact'),
                          child: const Text('压缩')),
                    ]),
                  if (standalone && (data['notice'] ?? '') != '')
                    Text(data['notice'], style: theme.textTheme.labelSmall),
                  if (quote.isNotEmpty || (data['quoteId'] ?? '') != '')
                    Row(children: [
                      const SizedBox(width: 16),
                      Icon(Icons.format_quote, color: colors.primary, size: 18),
                      const SizedBox(width: 8),
                      Expanded(
                          child: Text(quote,
                              maxLines: 2, overflow: TextOverflow.ellipsis)),
                      IconButton(
                          tooltip: '取消引用',
                          onPressed: () =>
                              widget.action('clearQuote', data['quoteId']),
                          icon: const Icon(Icons.close)),
                    ]),
                  if (queued > 0 ||
                      working ||
                      (!busy && activity.isNotEmpty && recording.isEmpty))
                    Padding(
                        padding: const EdgeInsets.symmetric(horizontal: 16),
                        child: Row(children: [
                          if (working) ...[
                            const SizedBox.square(
                                dimension: 12,
                                child:
                                    CircularProgressIndicator(strokeWidth: 2)),
                            const SizedBox(width: 7),
                          ],
                          Expanded(
                              child: Text(
                                  working
                                      ? (executing ? '执行中' : '生成中')
                                      : busy || recording.isNotEmpty
                                          ? ''
                                          : activity,
                                  maxLines: 1,
                                  overflow: TextOverflow.ellipsis,
                                  style: cloverNumeric(
                                      theme.textTheme.labelSmall?.copyWith(
                                          color: !working &&
                                                  composerStatus[
                                                          'activityFailed'] ==
                                                      true
                                              ? colors.error
                                              : muted)))),
                          if (queued > 0)
                            Text('待发 $queued',
                                style:
                                    cloverNumeric(theme.textTheme.bodyMedium)),
                        ])),
                  ChatComposerStatus(
                      data: composerStatus, action: widget.action),
                  if (captureHint.isNotEmpty) StateNotice(captureHint),
                  if (media.isNotEmpty)
                    PendingChatMedia(
                      items: media,
                      thumbnails: data['thumbnails'] as Map? ?? const {},
                      batch: data['mediaBatch'] as String? ?? '',
                      action: widget.action,
                    ),
                  if (attachmentMenu && recording.isEmpty)
                    ValueListenableBuilder(
                      valueListenable: input,
                      builder: (context, text, _) => ChatAttachmentMenu(
                        standalone: standalone,
                        canExpand: !standalone &&
                            text.text.trim().isNotEmpty &&
                            composerStatus['expand'] != true,
                        sessionCard: data['sessionCard'] == true,
                        luckyAvailable: data['luckyAvailable'] == true &&
                            composerStatus['collecting'] != true,
                        action: (name, [value = '']) {
                          setState(() => attachmentMenu = false);
                          widget.action(name, value);
                        },
                      ),
                    ),
                  if (recording.isNotEmpty && lockedVoice) ...[
                    if (recording['paused'] == true &&
                        data['pauseHint'] == true)
                      const Text('暂停后可继续'),
                    ChatRecording(recording: recording, action: widget.action),
                  ],
                  if (recording.isNotEmpty && !lockedVoice)
                    Column(children: [
                      Text(
                          '${data['voicePhase'] == 'CancelArmed' ? '松手取消' : '松开即发送 · 左滑取消'} ${recordingTime(recording)}'),
                      if (data['lockHint'] == true) const Text('上滑可锁定'),
                      LinearProgressIndicator(
                          value: (data['voiceLockProgress'] as num? ?? 0)
                              .toDouble()
                              .clamp(0, 1)),
                    ]),
                ]))),
        Padding(
          padding: const EdgeInsets.fromLTRB(12, 8, 12, 8),
          child: Container(
            constraints: const BoxConstraints(minHeight: 52),
            padding: const EdgeInsets.fromLTRB(2, 2, 4, 2),
            decoration: BoxDecoration(
              color: colors.surface.withValues(
                  alpha: ((data['composerOpacity'] as num? ?? 78) / 100)
                      .clamp(0.0, 1.0)),
              borderRadius: BorderRadius.circular(CloverRadii.composerPill),
            ),
            foregroundDecoration: BoxDecoration(
              borderRadius: BorderRadius.circular(CloverRadii.composerPill),
              border: Border.all(
                  color: colors.outlineVariant.withValues(alpha: .45),
                  width: CloverRadii.hairline),
            ),
            child: Row(children: [
              control(
                  attachmentMenu ? '关闭附件选项' : '附件与语音',
                  attachmentMenu ? Icons.close : Icons.add,
                  recording.isEmpty
                      ? () => setState(() => attachmentMenu = !attachmentMenu)
                      : null),
              Expanded(
                child: TextField(
                  controller: input,
                  minLines: 1,
                  maxLines: 5,
                  style: theme.textTheme.bodyLarge
                      ?.copyWith(color: colors.onSurface),
                  cursorColor: colors.primary,
                  keyboardType: TextInputType.multiline,
                  textInputAction: TextInputAction.newline,
                  onChanged: (text) =>
                      widget.action('edit', '${++sequence}\n$text'),
                  decoration: InputDecoration(
                    isDense: true,
                    contentPadding:
                        const EdgeInsets.symmetric(horizontal: 2, vertical: 12),
                    hintText: composerStatus['collecting'] == true
                        ? '继续添加，提交时一起发给电脑'
                        : data['standalone'] == true
                            ? '直接问模型，/search 搜索'
                            : '问 LuckyAgent',
                    hintMaxLines: 1,
                    hintStyle: TextStyle(
                        color: muted, overflow: TextOverflow.ellipsis),
                    border: InputBorder.none,
                  ),
                ),
              ),
              if (data['contextVisible'] == true) usage(data),
              if (recording.isNotEmpty && lockedVoice)
                control('停止录音', Icons.stop_circle_outlined,
                    () => widget.action('voiceSend', recording['id']))
              else if (busy && recording.isEmpty)
                control('停止回复', Icons.stop_circle_outlined,
                    () => widget.action('stop', data['run'] ?? ''))
              else if (!standalone && (recording.isEmpty || !lockedVoice))
                ChatHoldMic(
                    active: recording.isNotEmpty, action: widget.action),
              if (executing)
                const SizedBox.square(
                    dimension: 44,
                    child: Center(
                        child: SizedBox.square(
                            dimension: 18,
                            child: CircularProgressIndicator(strokeWidth: 2))))
              else
                ValueListenableBuilder(
                  valueListenable: input,
                  builder: (context, value, _) {
                    final enabled = sending == null &&
                        recording.isEmpty &&
                        composerStatus['executing'] != true &&
                        composerStatus['expand'] != true &&
                        media.every((item) => item['ready'] == true) &&
                        (value.text.trim().isNotEmpty ||
                            quote.isNotEmpty ||
                            (data['quoteId'] ?? '') != '' ||
                            (media.isNotEmpty && !standalone));
                    return SizedBox.square(
                        dimension: 44,
                        child: IconButton.filled(
                          tooltip: '发送',
                          style: IconButton.styleFrom(
                            backgroundColor: colors.primary,
                            foregroundColor: colors.onPrimary,
                            disabledBackgroundColor: colors.surfaceContainer,
                            disabledForegroundColor: muted,
                          ),
                          onPressed: enabled ? submit : null,
                          icon: const Icon(Icons.send_outlined),
                        ));
                  },
                ),
            ]),
          ),
        ),
      ],
    ]);
  }

  Widget control(String label, IconData icon, VoidCallback? onTap,
          {double size = 44}) =>
      SizedBox.square(
          dimension: size,
          child: IconButton(
            tooltip: label,
            onPressed: onTap,
            icon: Icon(icon,
                color: Theme.of(context).colorScheme.onSurfaceVariant),
          ));

  Widget usage(Map data) {
    final ratio = (data['contextRatio'] as num).toDouble();
    final theme = Theme.of(context);
    final color = data['contextError'] == true || ratio >= 0.9
        ? theme.colorScheme.error
        : ratio >= 0.75
            ? CloverAppearance.of(context).tones.warning
            : theme.colorScheme.primary;
    return Tooltip(
        message: '上下文用量',
        child: InkWell(
          onTap: () => widget.action('context'),
          borderRadius: BorderRadius.circular(CloverRadii.pill),
          child: Padding(
            padding: const EdgeInsets.symmetric(horizontal: 4, vertical: 12),
            child: Row(children: [
              SizedBox.square(
                  dimension: 22,
                  child: Center(
                      child: SizedBox.square(
                    dimension: 16,
                    child: CircularProgressIndicator(
                      strokeWidth: 2,
                      color: color,
                      backgroundColor: color.withValues(alpha: 0.2),
                      value: data['contextLoading'] == true
                          ? null
                          : ratio.clamp(0.0, 1.0),
                    ),
                  ))),
              const SizedBox(width: 3),
              ConstrainedBox(
                  constraints: const BoxConstraints(maxWidth: 42),
                  child: Text(data['contextLabel'],
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: cloverNumeric(
                          theme.textTheme.labelSmall?.copyWith(color: color)))),
            ]),
          ),
        ));
  }
}

class ChatRecap extends StatelessWidget {
  const ChatRecap({super.key, required this.data, required this.action});

  final Map data;
  final PageAction action;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colors = theme.colorScheme;
    final collapsed = data['collapsed'] == true;
    final page = data['page'] as int? ?? 0;
    final pages = data['pages'] as int? ?? 0;
    final label = data['label'] as String;
    return Padding(
      padding: const EdgeInsets.fromLTRB(12, 4, 12, 10),
      child: Material(
        color: colors.surface.withValues(
            alpha: ((data['opacity'] as num) / 100).clamp(0.0, 1.0)),
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(8),
          side: BorderSide(color: colors.outlineVariant),
        ),
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 6),
          child:
              Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
            Semantics(
              button: true,
              expanded: !collapsed,
              child: InkWell(
                onTap: () => action('recapToggle'),
                child: ConstrainedBox(
                  constraints: const BoxConstraints(minHeight: 44),
                  child: Row(children: [
                    Expanded(
                        child: Text('◇  $label',
                            style: theme.textTheme.labelMedium
                                ?.copyWith(color: colors.onSurfaceVariant))),
                    Icon(collapsed ? Icons.expand_more : Icons.expand_less,
                        color: colors.onSurfaceVariant),
                  ]),
                ),
              ),
            ),
            if (!collapsed) ...[
              ConstrainedBox(
                constraints: const BoxConstraints(maxHeight: 160),
                child: SingleChildScrollView(
                  key: ValueKey(page),
                  primary: false,
                  child: SelectableText(data['body'] as String,
                      style: theme.textTheme.bodySmall
                          ?.copyWith(color: colors.onSurfaceVariant)),
                ),
              ),
              if (pages > 1)
                Row(mainAxisAlignment: MainAxisAlignment.center, children: [
                  IconButton(
                      tooltip: '上一页回顾',
                      onPressed: page > 0
                          ? () => action('recapPage', '${page - 1}')
                          : null,
                      icon: const Icon(Icons.chevron_left)),
                  Text('${page + 1} / $pages'),
                  IconButton(
                      tooltip: '下一页回顾',
                      onPressed: page + 1 < pages
                          ? () => action('recapPage', '${page + 1}')
                          : null,
                      icon: const Icon(Icons.chevron_right)),
                ]),
            ],
          ]),
        ),
      ),
    );
  }
}
