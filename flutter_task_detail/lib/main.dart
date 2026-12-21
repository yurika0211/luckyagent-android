import 'dart:async';
import 'package:flutter/foundation.dart';
// Keep the embedded module SDK-only.
// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'task_detail.dart';

const channel = MethodChannel('luckyagent/task_detail/v1');

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  runApp(const TaskDetailHost());
}

class TaskDetailHost extends StatefulWidget {
  const TaskDetailHost({super.key});

  @override
  State<TaskDetailHost> createState() => _TaskDetailHostState();
}

class _TaskDetailHostState extends State<TaskDetailHost> {
  TaskSnapshot? current;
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

  Future<void> send(String method, [int? version]) async {
    try {
      await channel.invokeMethod<void>(method, version);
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
      if (call.method != 'snapshot') throw const FormatException();
      final next = TaskSnapshot(call.arguments as Map);
      if (current != null && next.version <= current!.version) return;
      setState(() => current = next);
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (mounted && !failed && current == next) {
          unawaited(send('rendered', next.version));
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

  @override
  Widget build(BuildContext context) {
    final data = current;
    return MaterialApp(
      debugShowCheckedModeBanner: false,
      theme: ThemeData(colorSchemeSeed: const Color(0xff3f8a37)),
      builder: (context, _) => Material(
        color: const Color(0xfff9faf4),
        child: data == null
            ? null
            : TaskDetailBody(
                data: data,
                onOpen: () {
                  if (mounted && !failed && current == data) {
                    unawaited(send('openResult', data.version));
                  }
                },
              ),
      ),
    );
  }
}
