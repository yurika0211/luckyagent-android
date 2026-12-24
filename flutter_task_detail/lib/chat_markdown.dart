// ignore: deprecated_member_use
import 'package:flutter/material.dart';

/// Local formatting for the chat timeline. The full reader handles tables,
/// formulas, diagrams, interactive cards and media actions.
///
/// Parsing is cached per mounted row. Streaming snapshots rebuild the whole
/// timeline for every delta; without the cache every visible answer was
/// re-scanned on each rebuild even though only the streaming row had changed.
class ChatMarkdown extends StatefulWidget {
  const ChatMarkdown(this.body, {super.key, required this.style});

  final String body;
  final TextStyle style;

  @override
  State<ChatMarkdown> createState() => _ChatMarkdownState();

  /// Number of times the body was actually parsed. Test-only observation.
  @visibleForTesting
  static int parseCount = 0;
}

class _ChatMarkdownState extends State<ChatMarkdown> {
  static final _heading = RegExp(r'^(#{1,6})\s+(.+)$');
  static final _bullet = RegExp(r'^\s*[-*+]\s+(.+)$');
  static final _quoted = RegExp(r'^\s*>\s?(.*)$');
  static final _htmlBlock = RegExp(
    r'^\s*<(?:div|img|svg|table|p|pre|blockquote|details)\b',
    caseSensitive: false,
  );
  static final _inline = RegExp(r'`([^`\n]+)`|\*\*([^*\n]+)\*\*');

  String? _source;
  TextStyle? _style;
  ColorScheme? _colors;
  List<Widget>? _blocks;

  List<InlineSpan> _spans(String text) {
    final parts = <InlineSpan>[];
    var previous = 0;
    for (final match in _inline.allMatches(text)) {
      parts.add(TextSpan(text: text.substring(previous, match.start)));
      final code = match[1];
      parts.add(TextSpan(
        text: code ?? match[2],
        style: code == null
            ? const TextStyle(fontWeight: FontWeight.w700)
            : const TextStyle(fontFamily: 'monospace'),
      ));
      previous = match.end;
    }
    parts.add(TextSpan(text: text.substring(previous)));
    return parts;
  }

  List<Widget> _parse(String body, TextStyle style, ColorScheme colors) {
    ChatMarkdown.parseCount++;
    if (_htmlBlock.hasMatch(body)) {
      return <Widget>[
        Text('HTML 内容', style: style.copyWith(color: colors.onSurfaceVariant)),
      ];
    }
    final blocks = <Widget>[];
    final lines = body.split('\n');
    final paragraph = <String>[];
    final code = <String>[];
    var inCode = false;

    Widget line(String text, [TextStyle? extra]) => Text.rich(
          TextSpan(children: _spans(text)),
          style: style.merge(extra),
        );
    void flushParagraph() {
      if (paragraph.isEmpty) return;
      blocks.add(line(paragraph.join('\n')));
      paragraph.clear();
    }

    void flushCode() {
      if (code.isEmpty) return;
      blocks.add(Container(
        width: double.infinity,
        padding: const EdgeInsets.all(8),
        decoration: BoxDecoration(
          color: colors.surfaceContainerHighest,
          borderRadius: BorderRadius.circular(8),
        ),
        child: Text(code.join('\n'),
            style: style.copyWith(fontFamily: 'monospace', fontSize: 13)),
      ));
      code.clear();
    }

    for (final raw in lines) {
      final text = raw.trimRight();
      if (text.trimLeft().startsWith('```')) {
        flushParagraph();
        if (inCode) flushCode();
        inCode = !inCode;
      } else if (inCode) {
        code.add(text);
      } else if (text.isEmpty) {
        flushParagraph();
      } else if (_heading.firstMatch(text) case final heading?) {
        flushParagraph();
        blocks.add(line(
            heading[2]!,
            TextStyle(
              fontSize:
                  (style.fontSize ?? 16) + (heading[1]!.length <= 2 ? 3 : 1),
              fontWeight: FontWeight.w700,
            )));
      } else if (_bullet.firstMatch(text) case final bullet?) {
        flushParagraph();
        blocks.add(line('• ${bullet[1]}'));
      } else if (_quoted.firstMatch(text) case final quote?) {
        flushParagraph();
        blocks.add(
            line('│ ${quote[1]}', TextStyle(color: colors.onSurfaceVariant)));
      } else {
        paragraph.add(text);
      }
    }
    flushParagraph();
    flushCode();
    return blocks;
  }

  @override
  Widget build(BuildContext context) {
    final colors = Theme.of(context).colorScheme;
    if (_blocks == null ||
        _source != widget.body ||
        _style != widget.style ||
        _colors != colors) {
      _blocks = _parse(widget.body, widget.style, colors);
      _source = widget.body;
      _style = widget.style;
      _colors = colors;
    }
    return Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.start,
      spacing: 4,
      children: _blocks!,
    );
  }
}
