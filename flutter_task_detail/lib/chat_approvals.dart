import 'dart:convert';

// ignore: deprecated_member_use
import 'package:flutter/material.dart';

import 'workspace_ui.dart';

class ChatApprovals extends StatefulWidget {
  const ChatApprovals({
    super.key,
    required this.rows,
    required this.hasError,
    required this.action,
  });

  final List rows;
  final bool hasError;
  final PageAction action;

  @override
  State<ChatApprovals> createState() => _ChatApprovalsState();
}

class _ChatApprovalsState extends State<ChatApprovals> {
  Future<void> decide(Map row, Map option) async {
    final token = row['token'] as String;
    final input = await showDialog<String>(
      context: context,
      builder: (context) => _DecisionDialog(row: row, option: option),
    );
    if (!mounted || input == null) return;
    if (!widget.rows.any((item) => item['token'] == token)) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('审批已变化，请重新确认')),
      );
      return;
    }
    widget.action(
      'approval:$token',
      jsonEncode({'option': option['id'], 'input': input}),
    );
  }

  @override
  Widget build(BuildContext context) {
    if (widget.rows.isEmpty && !widget.hasError) {
      return const SizedBox.shrink();
    }
    final colors = Theme.of(context).colorScheme;
    return ConstrainedBox(
      constraints: BoxConstraints(
        maxHeight: (MediaQuery.sizeOf(context).height * .35)
            .clamp(72.0, 240.0)
            .toDouble(),
      ),
      child: ListView(
        shrinkWrap: true,
        primary: false,
        padding: const EdgeInsets.symmetric(horizontal: 12),
        children: [
          if (widget.rows.length > 2)
            Padding(
                padding: const EdgeInsets.symmetric(vertical: 6),
                child: Text(
                    '共 ${widget.rows.length} 条待审批，还有 ${widget.rows.length - 2} 条在下面',
                    style: Theme.of(context)
                        .textTheme
                        .labelMedium
                        ?.copyWith(color: colors.primary))),
          if (widget.hasError)
            Row(
              children: [
                Expanded(
                  child:
                      Text('审批读取或处理失败', style: TextStyle(color: colors.error)),
                ),
                TextButton(
                  onPressed: () => widget.action('approvalRetry'),
                  child: const Text('重试'),
                ),
              ],
            ),
          for (final row in widget.rows.cast<Map>())
            SectionCard(children: [
              Text(row['title'] as String,
                  style: Theme.of(context).textTheme.titleSmall),
              Text(row['summary'] as String,
                  maxLines: 3, overflow: TextOverflow.ellipsis),
              if (row['session'] != '')
                Text('会话 · ${row['session']}',
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: Theme.of(context).textTheme.bodySmall),
              Wrap(
                spacing: 4,
                children: [
                  if (row['details'] == true)
                    TextButton(
                      onPressed: () =>
                          widget.action('approvalDetails', row['token']),
                      child: const Text('参数详情'),
                    ),
                  if (row['secure'] == true)
                    FilledButton.tonal(
                      onPressed: () =>
                          widget.action('approvalSecure', row['token']),
                      child: const Text('打开安全窗口'),
                    ),
                  for (final option in (row['options'] as List).cast<Map>())
                    TextButton(
                      onPressed: () => decide(row, option),
                      child: Text(option['label'] as String),
                    ),
                ],
              ),
              if (row['secure'] != true && (row['options'] as List).isEmpty)
                const Text('没有可用的审批选项'),
            ]),
        ],
      ),
    );
  }
}

class _DecisionDialog extends StatefulWidget {
  const _DecisionDialog({required this.row, required this.option});
  final Map row;
  final Map option;

  @override
  State<_DecisionDialog> createState() => _DecisionDialogState();
}

class _DecisionDialogState extends State<_DecisionDialog> {
  String input = '';

  @override
  Widget build(BuildContext context) {
    final acceptsInput =
        widget.row['input'] == true && widget.option['declines'] != true;
    return AlertDialog(
      scrollable: true,
      title: Text('确认${widget.option['label']}？'),
      content: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text(widget.row['summary'] as String),
          if (widget.row['session'] != '')
            Text('会话 · ${widget.row['session']}'),
          if (acceptsInput)
            TextField(
              decoration: const InputDecoration(labelText: '补充信息'),
              maxLength: 12000,
              minLines: 2,
              maxLines: 4,
              onChanged: (value) => setState(() => input = value),
            ),
        ],
      ),
      actions: [
        TextButton(
          onPressed: () => Navigator.pop(context),
          child: const Text('返回'),
        ),
        FilledButton(
          onPressed:
              widget.option['requiresInput'] == true && input.trim().isEmpty
                  ? null
                  : () => Navigator.pop(context, input),
          child: const Text('确认'),
        ),
      ],
    );
  }
}
