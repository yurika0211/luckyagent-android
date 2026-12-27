import 'dart:math';

// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import 'models.dart';

class ReadingSection {
  const ReadingSection(this.title, this.content);

  final String title;
  final String content;
}

class ReadingScreen extends StatefulWidget {
  const ReadingScreen({super.key, required this.title, required this.load});

  final String title;
  final Future<List<ReadingSection>> Function() load;

  @override
  State<ReadingScreen> createState() => _ReadingScreenState();
}

class _ReadingScreenState extends State<ReadingScreen> {
  late Future<List<ReadingSection>> _content = widget.load();

  Iterable<String> _segments(String content) sync* {
    var start = 0;
    while (start < content.length) {
      var end = min(start + 4096, content.length);
      if (end < content.length) {
        final newline = content.lastIndexOf('\n', end - 1);
        final last = content.codeUnitAt(end - 1);
        if (newline > start + 2048) {
          end = newline + 1;
        } else if (last >= 0xd800 && last <= 0xdbff) {
          end--;
        }
      }
      yield content.substring(start, end);
      start = end;
    }
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(title: Text(widget.title)),
        body: SafeArea(
          child: FutureBuilder<List<ReadingSection>>(
            future: _content,
            builder: (context, snapshot) {
              if (snapshot.connectionState != ConnectionState.done) {
                return const Center(child: CircularProgressIndicator());
              }
              if (snapshot.hasError) {
                return ListTile(
                  title: Text(displayError(snapshot.error!)),
                  trailing: TextButton(
                    onPressed: () => setState(() => _content = widget.load()),
                    child: const Text('重试'),
                  ),
                );
              }
              final sections = snapshot.requireData;
              final rows = <(ReadingSection, String?)>[
                for (final section in sections) ...[
                  (section, null),
                  for (final segment in _segments(section.content))
                    (section, segment),
                ],
              ];
              return ListView.builder(
                padding: const EdgeInsets.all(16),
                itemCount: rows.length,
                itemBuilder: (context, index) {
                  final (section, segment) = rows[index];
                  if (segment != null) {
                    return SelectableText(segment);
                  }
                  return ListTile(
                    contentPadding: EdgeInsets.zero,
                    title: Text(section.title),
                    trailing: IconButton(
                      tooltip: '复制原文',
                      icon: const Icon(Icons.copy),
                      onPressed: () async {
                        await Clipboard.setData(
                            ClipboardData(text: section.content));
                        if (context.mounted) {
                          ScaffoldMessenger.of(context).showSnackBar(
                              const SnackBar(content: Text('已复制')));
                        }
                      },
                    ),
                  );
                },
              );
            },
          ),
        ),
      );
}
