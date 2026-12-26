import 'dart:async';

// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:task_detail/appearance.dart';

import 'src/client.dart';
import 'src/screens.dart';
import 'src/storage.dart';

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  runApp(StandaloneApp(
    client: Client(const SecureComputerStore(), const FileConversationStore()),
  ));
}

class StandaloneApp extends StatefulWidget {
  const StandaloneApp({super.key, required this.client});

  final Client client;

  @override
  State<StandaloneApp> createState() => _StandaloneAppState();
}

class _StandaloneAppState extends State<StandaloneApp> {
  @override
  void initState() {
    super.initState();
    unawaited(widget.client.restore());
  }

  @override
  void dispose() {
    widget.client.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => MaterialApp(
        title: 'LuckyAgent 独立试用',
        theme: cloverTheme(const {}),
        darkTheme: cloverTheme(const {'dark': true}),
        home: LuckyHome(client: widget.client),
      );
}
