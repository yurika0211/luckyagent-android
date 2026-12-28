import 'dart:async';

// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:task_detail/appearance.dart';
import 'package:task_detail/pet/pet_controller.dart';
import 'package:task_detail/pet/pet_overlay.dart';
import 'package:task_detail/pet/pet_pack.dart';
import 'package:task_detail/pet/pet_settings.dart';

import 'device_pets.dart';

class DevicePet extends StatefulWidget {
  const DevicePet(
      {super.key,
      required this.pets,
      required this.activity,
      required this.onTap});

  final DevicePets pets;
  final Map<String, Object?> Function(int) activity;
  final VoidCallback onTap;

  @override
  State<DevicePet> createState() => _DevicePetState();
}

class _DevicePetState extends State<DevicePet> {
  final controller = PetController();
  PetPack? pack;
  int revision = 0;
  bool unavailable = false;
  int request = 0;
  late (String, int) loaded;

  @override
  void initState() {
    super.initState();
    _sync();
  }

  @override
  void didUpdateWidget(DevicePet oldWidget) {
    super.didUpdateWidget(oldWidget);
    _sync();
  }

  void _sync() {
    controller.update(widget.activity(++revision));
    final source = (widget.pets.settings.id, widget.pets.generation);
    if (request == 0 || source != loaded) {
      loaded = source;
      unawaited(_load(++request, source.$1));
    }
  }

  Future<void> _load(int ticket, String id) async {
    try {
      final store = await widget.pets.store();
      PetPack next;
      try {
        next = await store.load(id);
      } catch (_) {
        if (id == builtinPet) rethrow;
        next = await store.load(builtinPet);
      }
      if (!mounted || ticket != request) {
        next.dispose();
        return;
      }
      final previous = pack;
      setState(() {
        pack = next;
        unavailable = false;
      });
      if (previous != null) {
        WidgetsBinding.instance.addPostFrameCallback((_) => previous.dispose());
      }
    } catch (_) {
      if (mounted && ticket == request) setState(() => unavailable = true);
    }
  }

  @override
  void dispose() {
    controller.dispose();
    pack?.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final pets = widget.pets;
    final activePack = pack;
    void hide() => unawaited(pets.change(context, enabled: false));
    if (unavailable) {
      return Align(
        alignment: Alignment.bottomRight,
        child: TextButton(onPressed: hide, child: const Text('无法载入桌宠，关闭')),
      );
    }
    if (activePack == null) return const SizedBox.shrink();
    return PetOverlay(
      pack: activePack,
      controller: controller,
      position: pets.settings.position,
      size: pets.settings.size,
      onPositionChanged: (value) => pets.change(context, position: value),
      onSizeChanged: (value) => pets.change(context, size: value),
      onHide: hide,
      onTap: widget.onTap,
      reduceMotion: CloverAppearance.of(context).reduceMotion,
      insets: const EdgeInsets.all(6),
    );
  }
}
