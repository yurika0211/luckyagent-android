import 'dart:async';

// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:task_detail/appearance.dart';

import 'src/client.dart';
import 'src/device_pets.dart';
import 'src/legacy_recovery.dart';
import 'src/screens.dart';
import 'src/storage.dart';

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  runApp(StandaloneApp(
    client: Client(const SecureComputerStore(), const FileConversationStore()),
    recovery:
        LegacyRecovery(const AndroidLegacySource(), const LegacyArchiveStore()),
  ));
}

class StandaloneApp extends StatefulWidget {
  const StandaloneApp({super.key, required this.client, this.recovery});

  final Client client;
  final LegacyRecovery? recovery;

  @override
  State<StandaloneApp> createState() => _StandaloneAppState();
}

class _StandaloneAppState extends State<StandaloneApp> {
  final pets = DevicePets();

  @override
  void initState() {
    super.initState();
    unawaited(pets.restore());
    unawaited(widget.client.restore());
    if (widget.recovery case final LegacyRecovery recovery) {
      unawaited(recovery.start());
    }
  }

  @override
  void dispose() {
    widget.recovery?.dispose();
    pets.dispose();
    widget.client.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final recovery = widget.recovery;
    if (recovery == null) return _app();
    return ListenableBuilder(
        listenable: recovery, builder: (context, _) => _app());
  }

  Widget _app() => PetScope(
      pets: pets,
      child: MaterialApp(
        title: 'LuckyAgent 独立试用',
        theme: cloverTheme(const {}),
        darkTheme: cloverTheme(const {'dark': true}),
        themeMode: switch (widget.recovery?.theme) {
          'light' => ThemeMode.light,
          'dark' => ThemeMode.dark,
          _ => ThemeMode.system,
        },
        home: LuckyHome(client: widget.client, recovery: widget.recovery),
      ));
}
