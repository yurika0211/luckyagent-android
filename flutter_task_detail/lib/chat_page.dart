// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'chat_history.dart';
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

  void submit() {
    if (sending != null) return;
    setState(() => sending = ++sequence);
    final text = input.text;
    input.clear();
    final quote = widget.data['quoteId'] ?? '';
    widget.action('send:$quote', '$sequence\n$text');
  }

  @override
  Widget build(BuildContext context) {
    final data = widget.data;
    final quote = data['quote'] as String;
    final busy = data['busy'] == true;
    final queued = data['queued'] as int;
    final colors = Theme.of(context).colorScheme;
    final activity = data['activity'] as String;
    return Column(children: [
      Expanded(
          child:
              ChatHistory(data: data['history'] as Map, action: widget.action)),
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
            padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 4),
            child: Row(children: [
              Expanded(
                  child: Text(busy ? '' : activity,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: Theme.of(context)
                          .textTheme
                          .labelMedium
                          ?.copyWith(color: colors.onSurfaceVariant))),
              if (queued > 0)
                TextButton(
                    onPressed: () => widget.action('native'),
                    child: Text('待发 $queued')),
            ])),
      Padding(
        padding: const EdgeInsets.fromLTRB(10, 4, 10, 10),
        child: DecoratedBox(
          decoration: BoxDecoration(
              color: Colors.white,
              borderRadius: BorderRadius.circular(24),
              border: Border.all(color: colors.outlineVariant)),
          child: Row(crossAxisAlignment: CrossAxisAlignment.end, children: [
            IconButton(
                tooltip: '附件与语音',
                onPressed: () => widget.action('attachments'),
                icon: const Icon(Icons.add)),
            Expanded(
                child: TextField(
              controller: input,
              minLines: 1,
              maxLines: 4,
              keyboardType: TextInputType.multiline,
              textInputAction: TextInputAction.newline,
              onChanged: (text) =>
                  widget.action('edit', '${++sequence}\n$text'),
              decoration: const InputDecoration(
                  hintText: '问 LuckyAgent',
                  hintMaxLines: 1,
                  border: InputBorder.none),
            )),
            if (busy)
              IconButton(
                  tooltip: '停止回复',
                  onPressed: () => widget.action('stop', data['run'] ?? ''),
                  icon: const Icon(Icons.stop_circle_outlined)),
            ValueListenableBuilder(
                valueListenable: input,
                builder: (context, value, _) => IconButton.filled(
                      tooltip: '发送',
                      onPressed: sending == null &&
                              (value.text.trim().isNotEmpty || quote.isNotEmpty)
                          ? submit
                          : null,
                      icon: const Icon(Icons.arrow_upward),
                    )),
          ]),
        ),
      ),
    ]);
  }
}
