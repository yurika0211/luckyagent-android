import 'dart:async';

import 'package:flutter/foundation.dart';
// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:task_detail/pet/pet_layer.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:task_detail/appearance.dart';
import 'package:task_detail/clover_mark.dart';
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

  testWidgets('只有聊天与任务列表加载桌宠，旧快照不替换当前会话', (tester) async {
    final messenger =
        TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
    final calls = <String>[];
    messenger.setMockMethodCallHandler(channel, (call) async {
      calls.add(call.method);
      return null;
    });
    addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
    await tester.pumpWidget(const TaskDetailHost());
    Future<void> send(Map data) async {
      await messenger.handlePlatformMessage(
        channel.name,
        channel.codec.encodeMethodCall(MethodCall('snapshot', data)),
        null,
      );
      await tester.pump();
      await tester.pump();
    }

    await send({...navigation, 'page': 'navigation', 'version': 1, 'pet': {}});
    expect(calls, isNot(contains('petDirectory')));
    const chat = {
      'page': 'chat',
      'ack': 0,
      'text': '',
      'quote': '',
      'busy': false,
      'queued': 0,
      'activity': '',
      'history': {'rows': [], 'responding': false},
      'pet': {'connected': true, 'visible': true, 'phase': 'running'},
    };
    await send({...chat, 'version': 2});
    await send({...chat, 'version': 3});
    await send({...navigation, 'page': 'navigation', 'version': 2});
    expect(find.byType(PetLayer), findsOneWidget);
    expect(calls.where((c) => c == 'petDirectory'), hasLength(1));
    await send({...navigation, 'page': 'navigation', 'version': 4});
    expect(find.byType(PetLayer), findsNothing);
    expect(calls, isNot(contains('fallback')));
    expect(calls, isNot(contains('action')));
    await tester.pumpWidget(const SizedBox());
  });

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
    tester.binding.platformDispatcher.platformBrightnessTestValue =
        Brightness.light;
    addTearDown(
        tester.binding.platformDispatcher.clearPlatformBrightnessTestValue);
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
            'surfaceContainerHigh': 0xff2b2c26,
            'outlineVariant': 0xff3c3e35,
          },
        }),
      ),
      null,
    );
    await tester.pump();
    final context = tester.element(find.text('LuckyAgent'));
    final theme = Theme.of(context);
    expect(theme.brightness, Brightness.dark);
    expect(theme.textTheme.bodyMedium?.fontFamily, cloverSans);
    expect(CloverAppearance.of(context).prose.body.fontFamily, 'serif');
    expect(theme.colorScheme.surfaceContainerHigh, const Color(0xff2b2c26));
    expect(theme.colorScheme.outlineVariant, const Color(0xff3c3e35));
    expect((theme.cardTheme.shape as RoundedRectangleBorder).borderRadius,
        BorderRadius.circular(CloverRadii.card));
    expect((theme.dialogTheme.shape as RoundedRectangleBorder).borderRadius,
        BorderRadius.circular(CloverRadii.sheet));
    expect(MediaQuery.textScalerOf(context).scale(12), 15);
    expect(Theme.of(context).colorScheme.primary, const Color(0xff9fce53));
    expect(CloverAppearance.of(context).drawerOpacity, .47);
    await tester.pumpWidget(const SizedBox());
  });
  test('默认文楷界面和正文沿用原生排印，并打包字体许可', () async {
    final license = await rootBundle.loadString(
      'packages/luckyagent_android_fonts/assets/licenses/LXGW_WENKAI_OFL.txt',
    );
    expect(license, contains('SIL OPEN FONT LICENSE'));

    for (final appearance in [
      const <String, Object?>{},
      const {'fontFamily': ' WENKAI '},
      const {'fontFamily': 'unknown'},
    ]) {
      final theme = cloverTheme(appearance);
      final text = theme.textTheme;
      final prose = theme.extension<CloverAppearance>()!.prose;
      expect(text.bodyMedium?.fontFamily, cloverWenKai);
      expect(text.headlineSmall?.height, 36 / 28);
      expect(text.headlineSmall?.letterSpacing, 0);
      expect(text.titleLarge?.height, 25 / 18);
      expect(text.titleLarge?.letterSpacing, .1);
      expect(text.titleMedium?.height, 23 / 16);
      expect(text.titleMedium?.letterSpacing, .1);
      expect(text.bodyLarge?.height, 25 / 16);
      expect(text.bodyLarge?.letterSpacing, .15);
      expect(text.bodyMedium?.height, 21 / 14);
      expect(text.bodyMedium?.letterSpacing, .15);
      expect(prose.body.fontFamily, cloverWenKai);
      expect(prose.body.height, 26.5 / 16);
      expect(prose.body.letterSpacing, .2);
      expect(prose.compact.height, 22 / 14);
      expect(prose.compact.letterSpacing, .15);
      expect(prose.heading(1).height, 29 / 20);
      expect(prose.heading(1).letterSpacing, .1);
      expect(prose.heading(2).height, 25 / 17);
      expect(prose.heading(2).letterSpacing, .1);
      expect(prose.heading(3).height, 22 / 15);
      expect(prose.heading(3).letterSpacing, 0);
      expect(prose.code.fontFamily, 'monospace');
      expect(prose.code.height, 20 / 13);
    }

    for (final entry in {
      'sans': cloverSans,
      'serif': 'serif',
      'mono': 'monospace',
    }.entries) {
      final theme = cloverTheme({'fontFamily': entry.key});
      final prose = theme.extension<CloverAppearance>()!.prose;
      expect(theme.textTheme.bodyMedium?.fontFamily, cloverSans);
      expect(theme.textTheme.bodyMedium?.height, 20 / 14);
      expect(prose.body.fontFamily, entry.value);
      expect(prose.body.height, 25 / 16);
    }
  });

  testWidgets('等待原生字体时仅应用最新页面快照', (tester) async {
    final previousTarget = debugDefaultTargetPlatformOverride;
    debugDefaultTargetPlatformOverride = TargetPlatform.android;
    addTearDown(() => debugDefaultTargetPlatformOverride = previousTarget);
    final messenger =
        TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
    final nativeFonts = Completer<Object?>();
    final calls = <String>[];
    messenger.setMockMethodCallHandler(channel, (call) async {
      calls.add(call.method);
      if (call.method == 'wenKaiFonts') return nativeFonts.future;
      return null;
    });
    addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
    await tester.pumpWidget(const TaskDetailHost());

    Future<void> snapshot(int version, String font, String computer) async {
      await messenger.handlePlatformMessage(
        channel.name,
        channel.codec.encodeMethodCall(MethodCall('snapshot', {
          ...navigation,
          'page': 'navigation',
          'version': version,
          'computer': computer,
          'appearance': {'fontFamily': font},
        })),
        null,
      );
    }

    final waiting = snapshot(1, 'wenkai', 'waiting');
    await tester.pump();
    expect(calls, contains('wenKaiFonts'));
    expect(find.text('waiting'), findsNothing);

    await snapshot(2, 'sans', 'latest');
    await tester.pump();
    expect(find.text('latest'), findsOneWidget);
    nativeFonts.completeError(PlatformException(code: 'unavailable'));
    await waiting;
    await tester.pump();
    expect(find.text('waiting'), findsNothing);
    expect(find.text('latest'), findsOneWidget);
    await tester.pumpWidget(const SizedBox());
  });

  testWidgets('四叶草在允许动效时呼吸，宿主或设备减少动效时停住', (tester) async {
    Widget page({bool system = false, bool host = false}) => MaterialApp(
          themeAnimationDuration: Duration.zero,
          theme: cloverTheme({'reduceMotion': host}),
          home: MediaQuery(
            data: MediaQueryData(disableAnimations: system),
            child: const Center(child: CloverMark(size: 42, label: '正在连接')),
          ),
        );
    await tester.pumpWidget(page());
    expect(tester.hasRunningAnimations, isTrue);
    await tester.pump(const Duration(milliseconds: 450));
    await tester.pumpWidget(page(system: true));
    expect(tester.hasRunningAnimations, isFalse);
    expect(find.bySemanticsLabel('正在连接'), findsOneWidget);
    await tester.pumpWidget(page());
    expect(tester.hasRunningAnimations, isTrue);
    await tester.pumpWidget(page(host: true));
    expect(tester.hasRunningAnimations, isFalse);
  });
}
