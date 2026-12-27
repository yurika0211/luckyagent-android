// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:task_detail/chat_page.dart';
import 'package:task_detail/chat_markdown.dart';

void main() {
  final calls = <(String, String)>[];
  setUp(calls.clear);
  Widget page(
          {Map recap = const {},
          Map status = const {},
          List rows = const [],
          Map extra = const {},
          Map history = const {}}) =>
      MaterialApp(
          home: Scaffold(
              body: ChatPage(data: {
        'ack': 0,
        'text': '',
        'quote': '',
        'activity': '',
        'queued': 0,
        'composerStatus': status,
        'recap': recap,
        'history': {'rows': rows, ...history},
        ...extra,
      }, action: (name, [value = '']) => calls.add((name, value)))));

  testWidgets('回顾由宿主控制标签、透明度、收起及页码', (tester) async {
    const header = {'label': '振り返り', 'opacity': 48, 'collapsed': true};
    await tester.pumpWidget(page(recap: header));
    final title = find.text('◇  振り返り');
    final surface = find.descendant(
        of: find.byType(ChatRecap), matching: find.byType(Material));
    expect(tester.widget<Material>(surface).color!.a, closeTo(.48, .005));
    expect(tester.getSize(find.byType(ChatRecap)).height, 70);
    await tester.tap(title);
    expect(calls, [('recapToggle', '')]);
    await tester.pumpWidget(page(recap: {
      ...header,
      'collapsed': false,
      'body': '内容',
      'page': 0,
      'pages': 2
    }));
    expect(find.text('内容'), findsOneWidget);
    await tester.tap(find.byTooltip('下一页回顾'));
    expect(calls.last, ('recapPage', '1'));
    await tester.pumpWidget(page(extra: {'busy': true}));
    expect(title, findsNothing);
  });

  testWidgets('命令占用发送位，下载进度与录音停止使用真实状态', (tester) async {
    await tester.pumpWidget(page(status: {
      'activity': 'Executing',
      'executing': true,
      'download': {'percent': 42, 'label': '42%'}
    }));
    expect(find.byTooltip('发送'), findsNothing);
    expect(find.text('执行中'), findsOneWidget);
    expect(
        tester
            .widget<LinearProgressIndicator>(
                find.byType(LinearProgressIndicator))
            .value,
        .42);
    await tester.pumpWidget(page(extra: {
      'voiceLocked': true,
      'pauseHint': true,
      'recording': {'id': 'r1', 'elapsed': 12, 'paused': true}
    }));
    expect(find.text('暂停后可继续'), findsOneWidget);
    await tester.tap(find.byTooltip('停止录音'));
    expect(calls.last, ('voiceSend', 'r1'));
  });

  testWidgets('中断回复可从半截继续，新草稿阻止重发', (tester) async {
    const rows = [
      {
        'key': 'a',
        'id': 'a',
        'role': 'assistant',
        'body': '已回复一半',
        'actions': true,
        'retry': true,
        'interrupted': true
      }
    ];
    await tester.pumpWidget(page(rows: rows));
    await tester.tap(find.text('重试'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('从半截继续'));
    await tester.pumpAndSettle();
    expect(calls.last, ('historyContinue', 'a'));
    await tester.enterText(find.byType(TextField), '新草稿');
    await tester.tap(find.text('重试'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('整轮重发'));
    await tester.pumpAndSettle();
    expect(calls.where((e) => e.$1 == 'historyRetry'), isEmpty);
    expect(find.text('新草稿'), findsOneWidget);
  });

  testWidgets('普通 Markdown 保留长按阅读入口，复杂内容仍显示按钮', (tester) async {
    Map message(String body) => {
          'key': 'm',
          'id': 'm',
          'role': 'assistant',
          'body': body,
          'markdown': true,
          'actions': true,
        };
    await tester.pumpWidget(page(rows: [message('## 标题\n\n`prose-42`')]));
    final rich = tester.widgetList<Text>(find.descendant(
        of: find.byType(ChatMarkdown), matching: find.byType(Text)));
    final code = rich
        .map((text) => text.textSpan as TextSpan)
        .expand((root) => root.children ?? const <InlineSpan>[])
        .whereType<TextSpan>()
        .singleWhere((span) => span.text == 'prose-42')
        .style!;
    final fill = Color.alphaBlend(code.backgroundColor!, Colors.white);
    expect(fill.computeLuminance() - code.color!.computeLuminance(),
        greaterThan(.5));
    expect(find.text('查看格式化消息'), findsNothing);
    await tester.longPress(find.byType(ChatMarkdown));
    await tester.pumpAndSettle();
    await tester.tap(find.text('查看格式化消息'));
    await tester.pumpAndSettle();
    expect(calls, contains(('historyMedia', 'm')));
    await tester.pumpWidget(page(rows: [message('[链接](https://example.org)')]));
    expect(find.text('查看格式化消息'), findsOneWidget);
  });

  testWidgets('旧消息菜单能进入选择文字，运行用量就地展开', (tester) async {
    await tester.pumpWidget(page(rows: [
      {
        'key': 'older',
        'id': 'older',
        'role': 'assistant',
        'body': '旧回答',
        'actions': false,
        'summary': '1K',
        'usage': '输入 480'
      },
    ], history: {
      'newer': true
    }));
    expect(find.byTooltip('复制消息'), findsNothing);
    await tester.tap(find.text('运行详情 · 1K'));
    await tester.pump();
    expect(find.text('输入 480'), findsOneWidget);
    await tester.longPress(find.text('旧回答'));
    await tester.pumpAndSettle();
    expect(find.text('信息'), findsOneWidget);
    expect(find.text('删除'), findsOneWidget);
    await tester.tap(find.text('选择文字'));
    await tester.pump(const Duration(milliseconds: 450));
    await tester.pump();
    expect(calls, contains(('historyFull', 'older')));
  });

  testWidgets('内联操作携带当前行令牌，工作过程可打开，离线提示固定', (tester) async {
    await tester.pumpWidget(page(rows: [
      {
        'key': 'flow',
        'role': 'process',
        'body': '执行中',
        'working': true,
        'round': '检查文件'
      },
      {
        'key': 'a',
        'id': 'a',
        'role': 'assistant',
        'body': '结果',
        'openUi': '选择',
        'guard': 'token',
        'cards': [
          {
            'type': 'Actions',
            'index': 2,
            'enabled': true,
            'choices': [
              {'label': '继续'}
            ]
          }
        ]
      },
    ], history: {
      'notice': '离线缓存'
    }));
    expect(find.text('离线缓存'), findsOneWidget);
    expect(find.text('检查文件'), findsOneWidget);
    await tester.tap(find.text('继续'));
    expect(calls.last, ('inlineChoice:token:2:0', 'a'));
    await tester.tap(find.text('执行中'));
    await tester.pump();
    expect(calls.last, ('historyProcess', 'flow'));
  });

  testWidgets('代码复制保留缩进、行尾空格和空行', (tester) async {
    String? clipboard;
    final messenger =
        TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
    messenger.setMockMethodCallHandler(SystemChannels.platform, (call) async {
      if (call.method == 'Clipboard.setData')
        clipboard = call.arguments['text'];
      return null;
    });
    addTearDown(() =>
        messenger.setMockMethodCallHandler(SystemChannels.platform, null));
    await tester.pumpWidget(const MaterialApp(
        home: Scaffold(
            body:
                ChatMarkdown('```dart\n  a  \n\nb\n```', style: TextStyle()))));
    await tester.tap(find.byTooltip('复制代码'));
    await tester.pump();
    expect(clipboard, '  a  \n\nb');
  });
  testWidgets('空白历史等待八秒后可请求强制重读', (tester) async {
    await tester.pumpWidget(page(history: {'loading': true, 'initial': true}));
    expect(find.text('重试'), findsNothing);
    await tester.pump(const Duration(seconds: 8));
    await tester.tap(find.text('重试'));
    expect(calls.last, ('historyRetryLoad', ''));
  });

  testWidgets('拖动显示日期，未读跳转先定位分隔线再回到底部', (tester) async {
    final rows = List.generate(
        80,
        (i) => {
              'key': 'k$i',
              'id': 'id$i',
              'role': 'user',
              'body': '第 $i 条',
              'day': '昨天',
            });
    await tester.pumpWidget(page(rows: rows, history: {'cursor': 'k39'}));
    await tester.pumpAndSettle();
    final gesture =
        await tester.startGesture(tester.getCenter(find.byType(ListView)));
    await gesture.moveBy(const Offset(0, 100));
    await tester.pump();
    await gesture.moveBy(const Offset(0, 140));
    await tester.pump();
    expect(find.text('昨天'), findsOneWidget);
    await gesture.up();
    await tester.pumpAndSettle();
    await tester.pump(const Duration(milliseconds: 550));
    expect(find.text('昨天'), findsNothing);
    await tester.tap(find.byTooltip('回到底部'));
    await tester.pumpAndSettle();
    expect(find.text('以下为未读消息').hitTestable(), findsOneWidget);
    await tester.tap(find.byTooltip('回到底部'));
    await tester.pumpAndSettle();
    expect(find.text('第 79 条').hitTestable(), findsOneWidget);
  });
}
