// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:task_detail/chat_markdown.dart';

void main() {
  setUp(() => ChatMarkdown.parseCount = 0);

  testWidgets('同一条回复重建时复用解析结果，正文或样式变化才重新解析', (tester) async {
    Widget page(String body, double fontSize) => MaterialApp(
          home: Scaffold(
            body: ChatMarkdown(body, style: TextStyle(fontSize: fontSize)),
          ),
        );
    await tester.pumpWidget(page('**粗体** 与 `code`', 16));
    expect(ChatMarkdown.parseCount, 1);
    await tester.pumpWidget(page('**粗体** 与 `code`', 16));
    expect(ChatMarkdown.parseCount, 1);
    await tester.pumpWidget(page('**粗体** 与 `code`', 18));
    expect(ChatMarkdown.parseCount, 2);
    await tester.pumpWidget(page('流式新增内容', 18));
    expect(ChatMarkdown.parseCount, 3);
  });
}
