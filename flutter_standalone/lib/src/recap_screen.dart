// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:task_detail/appearance.dart';

import 'conversation.dart';
import 'models.dart';

void openRecap(BuildContext context, Conversation conversation, String title) {
  Navigator.of(context).push<void>(MaterialPageRoute(
    builder: (_) => _RecapScreen(conversation, title),
  ));
}

class RecapCard extends StatefulWidget {
  const RecapCard({super.key, required this.recap, required this.onOpen});
  final SessionRecap recap;
  final VoidCallback onOpen;

  @override
  State<RecapCard> createState() => _RecapCardState();
}

class _RecapCardState extends State<RecapCard> {
  bool expanded = false;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colors = theme.colorScheme;
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 4),
      child: Material(
        color: colors.surface,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(CloverRadii.chip),
          side: BorderSide(color: colors.outlineVariant),
        ),
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 6),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Semantics(
                button: true,
                expanded: expanded,
                child: InkWell(
                  onTap: () => setState(() => expanded = !expanded),
                  child: ConstrainedBox(
                    constraints: const BoxConstraints(minHeight: 44),
                    child: Row(children: [
                      Expanded(
                          child: Text('◇  ${widget.recap.label}',
                              style: theme.textTheme.labelMedium
                                  ?.copyWith(color: colors.onSurfaceVariant))),
                      Icon(expanded ? Icons.expand_less : Icons.expand_more,
                          color: colors.onSurfaceVariant),
                    ]),
                  ),
                ),
              ),
              if (expanded)
                Row(
                  children: [
                    Expanded(
                      child: Text(widget.recap.body,
                          maxLines: 3,
                          overflow: TextOverflow.ellipsis,
                          style: theme.textTheme.bodySmall
                              ?.copyWith(color: colors.onSurfaceVariant)),
                    ),
                    TextButton(
                        onPressed: widget.onOpen, child: const Text('完整回顾')),
                  ],
                ),
            ],
          ),
        ),
      ),
    );
  }
}

class _RecapScreen extends StatefulWidget {
  const _RecapScreen(this.conversation, this.title);
  final Conversation conversation;
  final String title;

  @override
  State<_RecapScreen> createState() => _RecapScreenState();
}

class _RecapScreenState extends State<_RecapScreen> {
  late Future<String?> request = _read();

  // Capture even immediate failures before the next frame subscribes.
  Future<String?> _read() async {
    try {
      await widget.conversation.readRecap();
      return null;
    } on Exception catch (error) {
      return displayError(error);
    }
  }

  void _retry() {
    final next = _read();
    setState(() {
      request = next;
    });
  }

  String _timestamp(DateTime? stamp) {
    if (stamp == null) return '未提供更新时间';
    final date = stamp.toLocal();
    String two(int value) => value.toString().padLeft(2, '0');
    return '更新于 ${date.year}-${two(date.month)}-${two(date.day)} '
        '${two(date.hour)}:${two(date.minute)}';
  }

  @override
  Widget build(BuildContext context) {
    final owner = widget.conversation;
    final theme = Theme.of(context);
    return Scaffold(
      appBar: AppBar(title: const Text('会话回顾')),
      body: SafeArea(
        child: ListenableBuilder(
          listenable: owner,
          builder: (context, _) {
            if (!owner.canReadRecap) {
              return const Center(child: Text('会话已切换，请返回会话列表'));
            }
            return FutureBuilder<String?>(
              future: request,
              builder: (context, result) {
                if (result.connectionState != ConnectionState.done) {
                  return const Center(
                      child: CircularProgressIndicator(
                    semanticsLabel: '正在读取回顾',
                  ));
                }
                final recap = owner.recap;
                return ListView(
                  padding: const EdgeInsets.all(16),
                  children: [
                    Text(widget.title, style: theme.textTheme.titleLarge),
                    const SizedBox(height: 12),
                    if (result.data case final error?)
                      Text(error,
                          style: TextStyle(color: theme.colorScheme.error))
                    else if (recap == null)
                      const Text('这个会话还没有回顾。')
                    else ...[
                      Text(_timestamp(recap.updatedAt),
                          style: theme.textTheme.labelMedium),
                      if (owner.replying) const Text('正在回复，回顾可能尚未更新。'),
                      const SizedBox(height: 16),
                      SelectableText(recap.body,
                          style:
                              theme.extension<CloverAppearance>()?.prose.body ??
                                  theme.textTheme.bodyLarge),
                    ],
                    const SizedBox(height: 16),
                    Align(
                      alignment: Alignment.centerLeft,
                      child: OutlinedButton.icon(
                        onPressed: _retry,
                        icon: const Icon(Icons.refresh),
                        label: Text(result.data == null ? '重新读取' : '重试'),
                      ),
                    ),
                  ],
                );
              },
            );
          },
        ),
      ),
    );
  }
}
