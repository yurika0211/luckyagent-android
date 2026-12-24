// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:task_detail/appearance.dart';
import 'package:task_detail/main.dart';
import 'package:task_detail/shell.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  testWidgets('首次连接窄屏显示所有入口并上报操作', (tester) async {
    await tester.binding.setSurfaceSize(const Size(320, 540));
    addTearDown(() => tester.binding.setSurfaceSize(null));
    final calls = <String>[];
    await tester.pumpWidget(
      MaterialApp(
        theme: cloverTheme(const {}),
        home: Scaffold(
          body: PairingPage(
            data: const {'reconnecting': false, 'saved': false},
            action: (name, [value = '']) => calls.add(name),
          ),
        ),
      ),
    );
    const routes = {
      '扫码': 'pairingScan',
      '从相册选择配对码': 'pairingGallery',
      '手动填写': 'pairingManual',
      '不用电脑，直接问模型': 'pairingStandalone',
      '切回原版': 'native',
    };
    for (final entry in routes.entries) {
      final target = find.text(entry.key);
      await tester.scrollUntilVisible(target, 80);
      await tester.tap(target);
      expect(calls.last, entry.value);
    }
    expect(tester.takeException(), isNull);
  });

  testWidgets('冷启动等待后可重试、打开配对表单或退出试用', (tester) async {
    final calls = <String>[];
    await tester.pumpWidget(
      MaterialApp(
        home: Scaffold(
          body: PairingPage(
            data: const {
              'reconnecting': true,
              'saved': true,
              'connecting': true,
              'waitMillis': 8000,
            },
            action: (name, [value = '']) => calls.add(name),
          ),
        ),
      ),
    );
    expect(find.text('连上后会显示上次的会话'), findsOneWidget);
    expect(find.text('改地址或扫码'), findsNothing);
    await tester.pump(const Duration(seconds: 8));
    await tester.tap(find.text('重试'));
    expect(calls.last, 'pairingRetry');
    await tester.tap(find.text('改地址或扫码'));
    await tester.pump();
    expect(find.text('连接电脑'), findsOneWidget);
    expect(calls, ['pairingRetry']);
    await tester.tap(find.text('切回原版'));
    expect(calls.last, 'native');
  });

  const navigation = {
    'selected': 'Chat',
    'items': [
      {'target': 'Chat', 'label': '聊天', 'badge': 0},
      {'target': 'Cron', 'label': '定时', 'badge': 0xffbf4d4d},
      {'target': 'Settings', 'label': '基础设置', 'badge': 0},
    ],
    'connection': '已连接',
    'computer': '10.0.2.2:9090',
    'live': true,
    'resources': ['运行良好'],
  };

  testWidgets('导航窄屏保留电脑状态，选择条目和关闭均交给宿主', (tester) async {
    await tester.binding.setSurfaceSize(const Size(320, 500));
    addTearDown(() => tester.binding.setSurfaceSize(null));
    final calls = <(String, String)>[];
    await tester.pumpWidget(
      MaterialApp(
        home: Scaffold(
          body: ShellNavigation(
            data: navigation,
            action: (name, [value = '']) => calls.add((name, value)),
          ),
        ),
      ),
    );
    expect(find.text('10.0.2.2:9090'), findsOneWidget);
    expect(find.text('运行良好'), findsOneWidget);
    await tester.tap(find.text('定时'));
    await tester.tap(find.byTooltip('关闭导航'));
    await tester.tap(find.byTooltip('切回原版导航'));
    expect(calls, [
      ('navigate', 'Cron'),
      ('closeNavigation', ''),
      ('native', ''),
    ]);
    expect(tester.takeException(), isNull);
  });

  testWidgets('平板侧栏保持窄列，系统字号放大时仍可切换和回退', (tester) async {
    final calls = <(String, String)>[];
    await tester.pumpWidget(
      MaterialApp(
        theme: cloverTheme(const {}),
        home: Scaffold(
          body: MediaQuery(
            data: const MediaQueryData(textScaler: TextScaler.linear(1.35)),
            child: Align(
              alignment: Alignment.topLeft,
              child: SizedBox(
                width: 88,
                height: 420,
                child: ShellNavigation(
                  data: navigation,
                  rail: true,
                  action: (name, [value = '']) => calls.add((name, value)),
                ),
              ),
            ),
          ),
        ),
      ),
    );
    await tester.tap(find.text('基础设置'));
    await tester.tap(find.byTooltip('切回原版导航'));
    expect(calls, [('navigate', 'Settings'), ('native', '')]);
    expect(tester.takeException(), isNull);
  });

  testWidgets('真实页面快照应用宿主字体、字号、颜色和透明度', (tester) async {
    final messenger =
        TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
    messenger.setMockMethodCallHandler(channel, (_) async => null);
    addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
    await tester.pumpWidget(const TaskDetailHost());
    await messenger.handlePlatformMessage(
      channel.name,
      channel.codec.encodeMethodCall(
        const MethodCall('snapshot', {
          'page': 'navigation',
          'version': 1,
          ...navigation,
          'appearance': {
            'fontScale': 1.25,
            'fontFamily': 'serif',
            'drawerOpacity': 47,
            'dark': true,
            'primary': 0xff9fce53,
          },
        }),
      ),
      null,
    );
    await tester.pump();
    final context = tester.element(find.text('LuckyAgent'));
    expect(Theme.of(context).textTheme.bodyMedium?.fontFamily, 'serif');
    expect(MediaQuery.textScalerOf(context).scale(12), 15);
    expect(Theme.of(context).colorScheme.primary, const Color(0xff9fce53));
    expect(CloverAppearance.of(context).drawerOpacity, .47);
    await tester.pumpWidget(const SizedBox());
  });
}
