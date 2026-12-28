import 'dart:io';

// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import 'chat_link.dart';

class ChatLinkCards extends StatefulWidget {
  const ChatLinkCards(this.body, {super.key});

  final String body;

  @override
  State<ChatLinkCards> createState() => _ChatLinkCardsState();
}

class _ChatLinkCardsState extends State<ChatLinkCards> {
  late List<Uri> links = chatLinks(widget.body);

  @override
  void didUpdateWidget(covariant ChatLinkCards oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.body != widget.body) links = chatLinks(widget.body);
  }

  @override
  Widget build(BuildContext context) {
    if (links.isEmpty) return const SizedBox.shrink();
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        for (final link in links) ChatLinkCard(link, key: ValueKey(link)),
      ],
    );
  }
}

class ChatLinkCard extends StatefulWidget {
  const ChatLinkCard(this.link, {super.key, this.load = loadChatLink});

  final Uri link;
  final Future<ChatLinkDetails?> Function(Uri) load;

  @override
  State<ChatLinkCard> createState() => _ChatLinkCardState();
}

class _ChatLinkCardState extends State<ChatLinkCard> {
  bool loading = false;
  bool requested = false;
  ChatLinkDetails? details;

  Future<void> _load() async {
    if (requested) return;
    setState(() {
      requested = true;
      loading = true;
    });
    ChatLinkDetails? result;
    try {
      result = await widget.load(widget.link);
    } on Exception {
      result = null;
    }
    if (!mounted) return;
    setState(() {
      details = result;
      loading = false;
    });
  }

  Future<void> _open() async {
    final opened = await _openBrowser(widget.link);
    if (mounted && !opened) {
      ScaffoldMessenger.of(context)
          .showSnackBar(const SnackBar(content: Text('无法打开此链接')));
    }
  }

  @override
  Widget build(BuildContext context) {
    final provider = chatVideoProvider(widget.link);
    final metadata = details;
    return Card(
      margin: const EdgeInsets.only(top: 6),
      child: Padding(
        padding: const EdgeInsets.fromLTRB(10, 8, 10, 2),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            if (metadata?.image case final image?)
              Center(
                child: Image.memory(
                  image,
                  cacheWidth: 768,
                  height: 135,
                  fit: BoxFit.contain,
                  errorBuilder: (context, error, trace) =>
                      const SizedBox.shrink(),
                ),
              ),
            Text(
              [if (provider != null) provider, widget.link.host].join(' · '),
              style: Theme.of(context).textTheme.labelMedium,
            ),
            if (metadata != null) ...[
              Text(
                metadata.title,
                maxLines: 2,
                overflow: TextOverflow.ellipsis,
              ),
              if (metadata.description.isNotEmpty)
                Text(
                  metadata.description,
                  maxLines: 2,
                  overflow: TextOverflow.ellipsis,
                ),
            ],
            if (loading) const LinearProgressIndicator(),
            if (requested && !loading && metadata == null) const Text('暂无预览'),
            Wrap(
              children: [
                if (!requested)
                  TextButton(
                    onPressed: _load,
                    child: Text(provider == null ? '加载预览' : '加载封面'),
                  ),
                TextButton(
                  onPressed: _open,
                  child: Text(provider == null ? '打开网页' : '前往播放'),
                ),
              ],
            ),
          ],
        ),
      ),
    );
  }
}

Future<bool> _openBrowser(Uri target) async {
  if (chatLink(target.toString()) != target) return false;
  final url = target.toString();
  try {
    if (Platform.isAndroid || Platform.isIOS) {
      return await const MethodChannel('luckyagent.standalone/links')
              .invokeMethod<bool>('openBrowser', url) ??
          false;
    }
    final (command, args) = switch (Platform.operatingSystem) {
      'windows' => ('rundll32.exe', ['url.dll,FileProtocolHandler', url]),
      'macos' => ('open', [url]),
      'linux' => ('xdg-open', [url]),
      _ => ('', <String>[]),
    };
    if (command.isEmpty) return false;
    await Process.start(command, args, mode: ProcessStartMode.detached);
    return true;
  } on Exception {
    return false;
  }
}
