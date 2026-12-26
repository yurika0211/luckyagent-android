import 'dart:async';

import 'package:flutter/foundation.dart';
// Keep the embedded module SDK-only.
// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import 'appearance.dart';
import 'task_detail.dart';
import 'chat_page.dart';
import 'chat_rich_preview.dart';
import 'chat_sessions.dart';
import 'work_page.dart';
import 'insight_page.dart';
import 'preferences_page.dart';
import 'management_page.dart';
import 'config_editor.dart';
import 'shell.dart';

const channel = MethodChannel('luckyagent/task_detail/v1');

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  runApp(const TaskDetailHost());
}

class _OverlayObserver extends NavigatorObserver {
  _OverlayObserver(this.changed);
  final ValueChanged<bool> changed;
  @override
  void didPush(Route<dynamic> route, Route<dynamic>? previousRoute) {
    if (previousRoute != null) changed(true);
  }

  @override
  void didPop(Route<dynamic> route, Route<dynamic>? previousRoute) {
    changed(previousRoute != null && !previousRoute.isFirst);
  }
}

class TaskDetailHost extends StatefulWidget {
  const TaskDetailHost({super.key});

  @override
  State<TaskDetailHost> createState() => _TaskDetailHostState();
}

class _TaskDetailHostState extends State<TaskDetailHost> {
  Map? current;
  Map _themeAppearance = const {};
  ThemeData _theme = cloverTheme(const {});
  late final overlays =
      _OverlayObserver((visible) => unawaited(send('overlay', visible)));
  bool failed = false;
  late final FlutterExceptionHandler? previousErrorHandler;

  @override
  void initState() {
    super.initState();
    previousErrorHandler = FlutterError.onError;
    FlutterError.onError = (error) {
      fallback();
      previousErrorHandler?.call(error);
    };
    channel.setMethodCallHandler(receive);
    unawaited(send('ready'));
  }

  Future<void> send(String method, [Object? payload]) async {
    try {
      await channel.invokeMethod<void>(method, payload);
    } catch (_) {
      if (mounted) fallback();
    }
  }

  void fallback() {
    if (failed) return;
    failed = true;
    unawaited(send('fallback'));
  }

  Future<void> receive(MethodCall call) async {
    if (failed || !mounted) return;
    try {
      if (call.method == 'back') {
        await overlays.navigator?.maybePop();
        return;
      }
      if (call.method != 'snapshot') throw const FormatException();
      final next = call.arguments as Map;
      final version = next['version'] as int;
      if (current != null && version <= (current!['version'] as int)) return;
      if (next['page'] == null || next['page'] == 'taskDetail') {
        TaskSnapshot(next);
      }
      setState(() => current = next);
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (mounted && !failed && current == next) {
          unawaited(send('rendered', version));
        }
      });
    } catch (_) {
      fallback();
    }
  }

  @override
  void dispose() {
    channel.setMethodCallHandler(null);
    FlutterError.onError = previousErrorHandler;
    super.dispose();
  }

  Widget body(Map data) {
    final version = data['version'] as int;
    void action(String name, [String value = '']) {
      if (!mounted || failed || current == null) return;
      // The engine is scoped to one page, connection and session. Confirmation
      // dialogs can outlive their list row. Kotlin rechecks the original ID.
      final confirmed = name == 'workHide' || name == 'hide';
      final chat = data['page'] == 'chat' || data['page'] == 'sessions';
      if (!chat && !confirmed && current != data) return;
      unawaited(send('action',
          {'version': current!['version'], 'name': name, 'value': value}));
    }

    return switch (data['page']) {
      'pairing' => PairingPage(data: data, action: action),
      'navigation' => ShellNavigation(data: data, action: action),
      'navigationRail' => ShellNavigation(
          data: data,
          action: action,
          rail: true,
        ),
      'standaloneComputer' => StandaloneComputerPage(
          title: data['title'] as String,
          showNavigation: data['showNavigation'] == true,
          action: action,
        ),
      'chat' => ChatRichPreviewHost(
          data: data,
          action: action,
          child: ChatPage(data: data, action: action),
        ),
      'sessions' => ChatSessions(data: data, action: action),
      'tasks' || 'background' => WorkPage(data: data, action: action),
      'trajectory' || 'memory' => InsightPage(data: data, action: action),
      'config' => ConfigEditor(data: data, action: action),
      'management' => ManagementPage(data: data, action: action),
      'settings' => PreferencesPage(data: data, action: action),
      'backgroundDetail' => BackgroundDetailBody(data: data, action: action),
      'taskDetail' => TaskDetailBody(
          key: ValueKey(data['id']),
          data: TaskSnapshot(data),
          action: action,
          onOpen: () => action('taskResult')),
      null => TaskDetailBody(
          action: action,
          data: TaskSnapshot(data),
          onOpen: () {
            if (mounted && !failed && current == data)
              unawaited(send('openResult', version));
          }),
      _ => throw const FormatException('Unknown page'),
    };
  }

  @override
  Widget build(BuildContext context) {
    final data = current;
    final appearance = data?['appearance'] as Map? ?? const {};
    if (!mapEquals(_themeAppearance, appearance)) {
      _themeAppearance = appearance;
      _theme = cloverTheme(appearance);
    }
    final theme = _theme;
    final scale =
        (appearance['fontScale'] as num? ?? 1).clamp(.85, 1.35).toDouble();
    final page = data?['page'];
    final backdrop = theme.extension<CloverAppearance>()!;
    return MaterialApp(
      debugShowCheckedModeBanner: false,
      navigatorObservers: [overlays],
      theme: theme,
      themeAnimationDuration: Duration.zero,
      builder: (context, child) {
        final media = MediaQuery.of(context);
        return MediaQuery(
          data: media.copyWith(
            textScaler: CloverTextScaler(media.textScaler, scale),
          ),
          child: child!,
        );
      },
      home: Scaffold(
        backgroundColor: data == null ||
                backdrop.wallpaper ||
                page == 'navigationRail' ||
                page == 'navigation'
            ? Colors.transparent
            : page == 'sessions'
                ? theme.colorScheme.surfaceContainer
                : theme.scaffoldBackgroundColor,
        body: data == null ? null : body(data),
      ),
    );
  }
}
