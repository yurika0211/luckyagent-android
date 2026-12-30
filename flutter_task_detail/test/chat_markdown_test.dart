// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:task_detail/appearance.dart';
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
  testWidgets('阅读字体改变时重建标记样式，标题和代码沿用原生排印', (tester) async {
    Widget page(String family) => MaterialApp(
          theme: cloverTheme({'fontFamily': family}),
          themeAnimationDuration: Duration.zero,
          home: const Scaffold(
            body: ChatMarkdown(
              '# Heading\nParagraph\n```\nfinal count = 2;\n```',
              style: TextStyle(fontSize: 16),
            ),
          ),
        );
    await tester.pumpWidget(page('sans'));
    TextStyle? textStyle(String value) =>
        tester.widget<Text>(find.text(value)).style;
    expect(textStyle('Paragraph')?.fontFamily, cloverSans);
    expect(textStyle('Heading')?.fontSize, 20);
    expect(textStyle('Heading')?.height, 27 / 20);
    expect(textStyle('final count = 2;')?.fontFamily, 'monospace');
    expect(textStyle('final count = 2;')?.fontSize, 13);
    await tester.pumpWidget(page('serif'));
    expect(textStyle('Paragraph')?.fontFamily, 'serif');
    await tester.pumpWidget(page('mono'));
    expect(textStyle('Paragraph')?.fontFamily, 'monospace');
    expect(ChatMarkdown.parseCount, 3);
  });
}
