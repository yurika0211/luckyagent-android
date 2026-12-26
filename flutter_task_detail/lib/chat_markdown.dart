// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import 'appearance.dart';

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
  CloverTones? _tones;
  List<Widget>? _blocks;

  List<InlineSpan> _spans(String text, CloverProse prose, CloverTones tones) {
    final parts = <InlineSpan>[];
    var previous = 0;
    for (final match in _inline.allMatches(text)) {
      parts.add(TextSpan(text: text.substring(previous, match.start)));
      final code = match[1];
      parts.add(TextSpan(
        text: code ?? match[2],
        style: code == null
            ? const TextStyle(fontWeight: FontWeight.w700)
            : prose.code.copyWith(
                fontSize: 16,
                color: tones.onUserBubble,
                backgroundColor: tones.userBubble.withValues(alpha: .75),
              ),
      ));
      previous = match.end;
    }
    parts.add(TextSpan(text: text.substring(previous)));
    return parts;
  }

  List<Widget> _parse(String body, TextStyle style, ColorScheme colors,
      CloverAppearance appearance) {
    ChatMarkdown.parseCount++;
    if (_htmlBlock.hasMatch(body)) {
      return <Widget>[
        Text('HTML 内容', style: style.copyWith(color: colors.onSurfaceVariant)),
      ];
    }
    final prose = appearance.prose;
    final tones = appearance.tones;
    final blocks = <Widget>[];
    final lines = body.split('\n');
    final paragraph = <String>[];
    final code = <String>[];
    var inCode = false;

    Widget line(String text, [TextStyle? extra]) => Text.rich(
          TextSpan(children: _spans(text, prose, tones)),
          style: style.merge(extra),
        );
    void flushParagraph() {
      if (paragraph.isEmpty) return;
      blocks.add(line(paragraph.join('\n')));
      paragraph.clear();
    }

    void flushCode() {
      if (code.isEmpty) return;
      final source = code.join('\n');
      blocks.add(Container(
        width: double.infinity,
        padding: const EdgeInsets.all(8),
        decoration: BoxDecoration(
          color: tones.codeBg,
          border:
              Border.all(color: tones.codeBorder, width: CloverRadii.hairline),
          borderRadius: BorderRadius.circular(CloverRadii.chip),
        ),
        child:
            Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          Align(
              alignment: Alignment.centerRight,
              child: IconButton(
                tooltip: '复制代码',
                icon: const Icon(Icons.content_copy, size: 18),
                onPressed: () async {
                  await Clipboard.setData(ClipboardData(text: source));
                  if (mounted)
                    ScaffoldMessenger.maybeOf(context)
                        ?.showSnackBar(const SnackBar(content: Text('已复制代码')));
                },
              )),
          SelectionArea(
              child: Text(source,
                  style: prose.code.copyWith(color: tones.codeFg))),
        ]),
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
        code.add(raw);
      } else if (text.isEmpty) {
        flushParagraph();
      } else if (_heading.firstMatch(text) case final heading?) {
        flushParagraph();
        blocks.add(line(heading[2]!, prose.heading(heading[1]!.length)));
      } else if (_bullet.firstMatch(text) case final bullet?) {
        flushParagraph();
        blocks.add(Padding(
          padding: const EdgeInsetsDirectional.only(start: 4),
          child: line('• ${bullet[1]}'),
        ));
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
    final appearance = CloverAppearance.of(context);
    final style = widget.style.copyWith(fontFamily: appearance.prose.family);
    if (_blocks == null ||
        _source != widget.body ||
        _style != style ||
        _colors != colors ||
        _tones != appearance.tones) {
      _blocks = _parse(widget.body, style, colors, appearance);
      _source = widget.body;
      _style = style;
      _colors = colors;
      _tones = appearance.tones;
    }
    return Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.start,
      spacing: 0,
      children: _blocks!,
    );
  }
}
