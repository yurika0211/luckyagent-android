import 'dart:async';

// ignore: deprecated_member_use
import 'package:flutter/material.dart';

import 'conversation.dart';
import 'models.dart';
import 'terminal_monitor.dart';

class TerminalScreen extends StatefulWidget {
  const TerminalScreen(
      {super.key, required this.conversation, required this.task});
  final Conversation conversation;
  final String task;

  @override
  State<TerminalScreen> createState() => _TerminalScreenState();
}

class _TerminalScreenState extends State<TerminalScreen> {
  final _scroll = ScrollController();
  late int _offset;
  TerminalOutput? _page;
  String _log = '';
  String? _error;
  bool _busy = false;

  @override
  void initState() {
    super.initState();
    _offset = widget.conversation.terminals.cursor(widget.task);
    // The only route here is an explicit tap on the local progress card.
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted && ModalRoute.of(context)?.isCurrent == true) {
        unawaited(_read());
      }
    });
  }

  @override
  void dispose() {
    _scroll.dispose();
    super.dispose();
  }

  Future<void> _read({bool restart = false}) async {
    if (_busy) return;
    final origin = widget.conversation;
    final task = widget.task;
    final from = restart ? 0 : _offset;
    setState(() => _busy = true);
    bool current() =>
        mounted &&
        identical(origin, widget.conversation) &&
        task == widget.task &&
        ModalRoute.of(context)?.isCurrent == true;
    try {
      final page = await origin.readTerminal(task, from);
      if (!current()) return;
      setState(() {
        _page = page;
        _log = page.appendTo(restart ? '' : _log, from);
        _offset = page.next;
        _error = null;
        origin.terminals.remember(task, _offset);
      });
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (mounted && _scroll.hasClients) {
          _scroll.jumpTo(_scroll.position.maxScrollExtent);
        }
      });
    } on Exception catch (failure) {
      if (current()) setState(() => _error = displayError(failure));
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final page = _page;
    final error = _error;
    final state = error != null ? '状态未确认' : page?.status ?? '尚未读取';
    final note = error != null
        ? '$error · 保留读取位置'
        : page == null
            ? '正在读取'
            : page.more
                ? '还有日志'
                : page.refreshable
                    ? '可手动刷新'
                    : '产物请以已核实的附件为准';
    return Scaffold(
      appBar: AppBar(title: const Text('后台终端')),
      body: SafeArea(
        child: ListView(
          padding: const EdgeInsets.all(16),
          children: [
            Semantics(
              liveRegion: true,
              child: Text(
                error == null && page?.exitCode != null
                    ? '$state · 退出码 ${page!.exitCode}'
                    : state,
                style: theme.textTheme.titleMedium,
              ),
            ),
            const SizedBox(height: 6),
            SelectableText(widget.task, style: theme.textTheme.bodySmall),
            const SizedBox(height: 12),
            if (_log.isNotEmpty)
              Container(
                padding: const EdgeInsets.all(12),
                constraints: const BoxConstraints(maxHeight: 240),
                decoration: BoxDecoration(
                  color: const Color(0xff14202a),
                  borderRadius: BorderRadius.circular(12),
                ),
                child: Scrollbar(
                    controller: _scroll,
                    child: SingleChildScrollView(
                      controller: _scroll,
                      child: SelectableText(_log,
                          style: const TextStyle(
                              fontFamily: 'monospace',
                              fontSize: 12,
                              height: 1.5,
                              color: Color(0xffd1eade))),
                    )),
              )
            else if (page != null)
              const Text('暂无新日志'),
            const SizedBox(height: 12),
            if (_busy) const LinearProgressIndicator(),
            Semantics(
                liveRegion: true,
                child: Text('已读至 $_offset 字节 · $note',
                    style: theme.textTheme.bodySmall)),
            const SizedBox(height: 8),
            Wrap(spacing: 8, children: [
              if (error != null || page == null || page.refreshable)
                FilledButton(
                  onPressed: _busy ? null : _read,
                  child: Text(error != null
                      ? '重试读取'
                      : page?.more == true
                          ? '继续读取'
                          : '刷新'),
                ),
              if (_offset > 0)
                TextButton(
                  onPressed: _busy ? null : () => _read(restart: true),
                  child: const Text('从头读取'),
                ),
            ]),
            const SizedBox(height: 8),
            Text('按需读取日志，关闭页面不会停止任务。', style: theme.textTheme.bodySmall),
          ],
        ),
      ),
    );
  }
}
