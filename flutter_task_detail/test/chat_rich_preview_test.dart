// Keep the embedded module SDK-only.
// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:task_detail/chat_rich_preview.dart';

void main() {
  testWidgets('rich reader keeps the selected message and renders live state', (
    tester,
  ) async {
    final actions = <String>[];
    final data = ValueNotifier<Map>({
      'richPreview': {
        'ticket': '7',
        'guard': '21',
        'blocks': [
          {
            'type': 'table',
            'rows': [
              ['环境', '状态'],
              ['安卓', '通过'],
            ],
          },
          {'type': 'platform', 'index': 3, 'label': '公式'},
          {
            'type': 'paragraph',
            'index': 4,
            'inline': [
              {'text': '操作说明', 'link': 2},
            ],
          },
        ],
        'nodes': [
          {
            'type': 'Actions',
            'index': 2,
            'title': '请选择',
            'choices': [
              {'label': '继续', 'hint': '查看报告'},
            ],
            'enabled': true,
          },
        ],
        'attachments': [
          {'index': 0, 'name': '报告.pdf', 'kind': 'file', 'phase': 'Idle'},
        ],
      },
    });
    await tester.pumpWidget(
      MaterialApp(
        home: ValueListenableBuilder<Map>(
          valueListenable: data,
          builder: (context, value, _) => ChatRichPreviewHost(
            data: value,
            action: (name, [payload = '']) => actions.add('$name:$payload'),
            child: const Scaffold(body: Text('聊天正文')),
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();
    expect(find.text('消息预览'), findsOneWidget);
    expect(find.text('安卓'), findsOneWidget);
    expect(find.text('分享链接'), findsNothing);
    expect(find.textContaining('打包下载'), findsNothing);
    await tester.tap(find.text('公式'));
    final linkTop = tester.getTopLeft(find.text('操作说明'));
    await tester.tapAt(linkTop + const Offset(12, 8));
    await tester.tap(find.text('继续'));
    await tester.ensureVisible(find.text('下载'));
    await tester.tap(find.text('下载'));
    expect(actions, [
      'richBlock:7:21:3',
      'richLink:7:21:2',
      'richChoice:7:21:2:0',
      'richDownload:7:21:0',
    ]);

    final reader = data.value['richPreview'] as Map;
    data.value = {
      'richPreview': {
        ...reader,
        'attachments': [
          {
            'index': 0,
            'name': '报告.pdf',
            'kind': 'file',
            'phase': 'Running',
            'progress': 50,
          },
        ],
      },
    };
    await tester.pumpAndSettle();
    expect(find.bySemanticsLabel('附件下载进度'), findsOneWidget);
    await tester.ensureVisible(find.text('取消下载'));
    await tester.tap(find.text('取消下载'));
    expect(actions.last, 'richCancelDownload:7:21:0');
    await tester.tap(find.byTooltip('关闭预览'));
    await tester.pumpAndSettle();
    expect(actions.last, 'richClose:7');
    expect(find.text('聊天正文'), findsOneWidget);
  });

  testWidgets('ordinary documents open native sharing and bundle by ticket', (
    tester,
  ) async {
    tester.view.devicePixelRatio = 1;
    tester.view.physicalSize = const Size(320, 640);
    addTearDown(tester.view.resetDevicePixelRatio);
    addTearDown(tester.view.resetPhysicalSize);
    final actions = <String>[];
    await tester.pumpWidget(
      MaterialApp(
        home: ChatRichPreviewHost(
          data: const {
            'richPreview': {
              'ticket': '8',
              'guard': '24',
              'attachments': [
                {
                  'index': 0,
                  'name': '报告.pdf',
                  'kind': 'document',
                  'deliverableId': 'a.pdf',
                },
                {
                  'index': 1,
                  'name': '明细.csv',
                  'kind': 'document',
                  'deliverableId': 'b.csv',
                },
              ],
              'bundleTargets': ['a.pdf', 'b.csv'],
            },
          },
          action: (name, [payload = '']) => actions.add('$name:$payload'),
          child: const Scaffold(),
        ),
      ),
    );
    await tester.pumpAndSettle();
    expect(find.text('打开完整内容'), findsNothing);
    expect(find.text('分享链接'), findsNWidgets(2));
    await tester.tap(find.text('分享链接').first);
    await tester.tap(find.text('分享链接').last);
    final zip = find.text('打包下载 ZIP（2 个文件）');
    await tester.ensureVisible(zip);
    await tester.tap(zip);
    expect(actions, [
      'richAttachment:8:24:0',
      'richAttachment:8:24:1',
      'richBundleZip:8:24:',
    ]);
    expect(tester.takeException(), isNull);
  });

  testWidgets('ZIP stays disabled until Android reports completion', (
    tester,
  ) async {
    final actions = <String>[];
    final busy = ValueNotifier(false);
    addTearDown(busy.dispose);
    await tester.pumpWidget(
      MaterialApp(
        home: ValueListenableBuilder<bool>(
          valueListenable: busy,
          builder: (context, value, _) => ChatRichPreviewHost(
            data: {
              'richPreview': {
                'ticket': '8',
                'guard': '24',
                'bundleTargets': ['a.pdf', 'b.csv'],
                'bundleInFlight': value,
              },
            },
            action: (name, [payload = '']) => actions.add('$name:$payload'),
            child: const Scaffold(),
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();
    final zip = find.text('打包下载 ZIP（2 个文件）');
    await tester.tap(zip);
    busy.value = true;
    await tester.pumpAndSettle();
    final disabled = find.text('正在打包下载');
    expect(disabled, findsOneWidget);
    await tester.tap(disabled, warnIfMissed: false);
    expect(actions, ['richBundleZip:8:24:']);
    busy.value = false;
    await tester.pumpAndSettle();
    await tester.tap(zip);
    expect(actions, ['richBundleZip:8:24:', 'richBundleZip:8:24:']);
  });

  testWidgets('html sandbox platform card renders fallback label and dispatches richNode', (
    tester,
  ) async {
    final actions = <String>[];
    final data = <String, Object>{
      'richPreview': {
        'ticket': '9',
        'guard': '31',
        'blocks': const [],
        'nodes': [
          {
            'type': 'platform',
            'index': 0,
            'title': '二分查找交互演示',
            'caption': '点击打开完整页面体验',
            'label': '查看互动演示',
          },
        ],
        'attachments': const [],
      },
    };
    await tester.pumpWidget(
      MaterialApp(
        home: ChatRichPreviewHost(
          data: data,
          action: (name, [payload = '']) => actions.add('$name:$payload'),
          child: const Scaffold(body: Text('聊天正文')),
        ),
      ),
    );
    await tester.pumpAndSettle();
    expect(find.text('二分查找交互演示'), findsOneWidget);
    expect(find.text('查看互动演示'), findsOneWidget);
    await tester.tap(find.text('查看互动演示'));
    expect(actions, ['richNode:9:31:0']);
  });
}
