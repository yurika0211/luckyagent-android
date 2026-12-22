// ignore: deprecated_member_use
import 'package:flutter/material.dart';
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
  int sequence = 0;
  int? sending;
  bool attachmentMenu = false;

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
  }

  @override
  void dispose() {
    input.dispose();
    super.dispose();
  }

  void historyAction(String name, [String value = '']) {
    if (name == 'historyRetry') {
      final data = widget.data;
      final drafting = input.text.isNotEmpty ||
          (data['quote'] as String).isNotEmpty ||
          (data['quoteId'] as String? ?? '').isNotEmpty ||
          (data['media'] as List? ?? const []).isNotEmpty;
      if (drafting || sending != null || data['busy'] == true) {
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
  Widget build(BuildContext context) {
    final data = widget.data;
    final quote = data['quote'] as String;
    final busy = data['busy'] == true;
    final queued = data['queued'] as int;
    final colors = Theme.of(context).colorScheme;
    final activity = data['activity'] as String;
    final media = (data['media'] as List? ?? const []).cast<Map>();
    final recording = data['recording'] as Map? ?? const {};
    final standalone = data['standalone'] == true;
    final captureHint = data['captureHint'] as String? ?? '';
    return Column(children: [
      Expanded(
          child: ChatHistory(
        data: data['history'] as Map,
        action: historyAction,
        thumbnails: data['thumbnails'] as Map? ?? const {},
      )),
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
                  data['notice'] == ''
                      ? '独立聊天 · 约 ' + data['tokens'].toString() + ' token'
                      : data['notice'],
                  maxLines: 2,
                  overflow: TextOverflow.ellipsis)),
          TextButton(
              onPressed: busy ? null : () => widget.action('compact'),
              child: const Text('压缩')),
        ]),
      if (quote.isNotEmpty)
        Row(children: [
          const SizedBox(width: 16),
          Icon(Icons.format_quote, color: colors.primary, size: 18),
          const SizedBox(width: 8),
          Expanded(
              child: Text(quote, maxLines: 2, overflow: TextOverflow.ellipsis)),
          IconButton(
              tooltip: '取消引用',
              onPressed: () => widget.action('clearQuote', data['quoteId']),
              icon: const Icon(Icons.close)),
        ]),
      if (queued > 0 || (!busy && activity.isNotEmpty))
        Padding(
            padding: const EdgeInsets.symmetric(horizontal: 16),
            child: Row(children: [
              Expanded(
                  child: Text(busy ? '' : activity,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: const TextStyle(
                          fontSize: 11,
                          height: 14 / 11,
                          color: muted,
                          fontWeight: FontWeight.w500))),
              if (queued > 0)
                TextButton(
                    onPressed: () => widget.action('native'),
                    child: Text('待发 $queued')),
            ])),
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
            canExpand: text.text.trim().isNotEmpty,
            sessionCard: data['sessionCard'] == true,
            luckyAvailable: data['luckyAvailable'] == true,
            action: (name, [value = '']) {
              setState(() => attachmentMenu = false);
              widget.action(name, value);
            },
          ),
        ),
      if (recording.isNotEmpty)
        ChatRecording(recording: recording, action: widget.action),
      Padding(
        padding: const EdgeInsets.fromLTRB(12, 8, 12, 8),
        child: Container(
          constraints: const BoxConstraints(minHeight: 52),
          padding: const EdgeInsets.fromLTRB(2, 2, 4, 2),
          decoration: BoxDecoration(
            color: Colors.white.withValues(
                alpha: ((data['composerOpacity'] as num? ?? 78) / 100)
                    .clamp(0.0, 1.0)),
            borderRadius: BorderRadius.circular(28),
          ),
          foregroundDecoration: BoxDecoration(
            borderRadius: BorderRadius.circular(28),
            border: Border.all(color: const Color(0x66e0e5d2)),
          ),
          child: Row(children: [
            control(
                '附件与语音',
                attachmentMenu ? Icons.close : Icons.add,
                recording.isEmpty
                    ? () => setState(() => attachmentMenu = !attachmentMenu)
                    : null),
            Expanded(
              child: TextField(
                controller: input,
                minLines: 1,
                maxLines: 5,
                style: const TextStyle(
                    fontSize: 16,
                    height: 1.5,
                    color: Color(0xff161811),
                    letterSpacing: 0),
                cursorColor: accent,
                keyboardType: TextInputType.multiline,
                textInputAction: TextInputAction.newline,
                onChanged: (text) =>
                    widget.action('edit', '${++sequence}\n$text'),
                decoration: InputDecoration(
                  isDense: true,
                  contentPadding:
                      const EdgeInsets.symmetric(horizontal: 2, vertical: 12),
                  hintText: data['standalone'] == true
                      ? '直接问模型，/search 搜索'
                      : '问 LuckyAgent',
                  hintMaxLines: 1,
                  hintStyle: const TextStyle(
                      color: muted, overflow: TextOverflow.ellipsis),
                  border: InputBorder.none,
                ),
              ),
            ),
            if (data['contextVisible'] == true && !busy) usage(data),
            if (busy)
              control('停止回复', Icons.stop_circle_outlined,
                  () => widget.action('stop', data['run'] ?? ''))
            else if (!standalone && recording.isEmpty)
              control('录音', Icons.mic, () => widget.action('voice'), size: 42),
            ValueListenableBuilder(
              valueListenable: input,
              builder: (context, value, _) {
                final enabled = sending == null &&
                    recording.isEmpty &&
                    media.every((item) => item['ready'] == true) &&
                    (value.text.trim().isNotEmpty ||
                        quote.isNotEmpty ||
                        (media.isNotEmpty && !standalone));
                return SizedBox.square(
                    dimension: 44,
                    child: IconButton.filled(
                      tooltip: '发送',
                      style: IconButton.styleFrom(
                        backgroundColor: accent,
                        foregroundColor: Colors.white,
                        disabledBackgroundColor: const Color(0xfff0f3e7),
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
    ]);
  }

  static const accent = Color(0xff3f8a37);
  static const muted = Color(0xff737866);

  Widget control(String label, IconData icon, VoidCallback? onTap,
          {double size = 44}) =>
      SizedBox.square(
          dimension: size,
          child: IconButton(
            tooltip: label,
            onPressed: onTap,
            icon: Icon(icon, color: const Color(0xff565a4b)),
          ));

  Widget usage(Map data) {
    final ratio = (data['contextRatio'] as num).toDouble();
    final color = data['contextError'] == true || ratio >= 0.9
        ? const Color(0xffbf4d4d)
        : ratio >= 0.75
            ? const Color(0xffad7618)
            : accent;
    return Tooltip(
        message: '上下文用量',
        child: InkWell(
          onTap: () => widget.action('context'),
          borderRadius: BorderRadius.circular(24),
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
                      style: TextStyle(
                          fontSize: 11, height: 14 / 11, color: color))),
            ]),
          ),
        ));
  }
}
