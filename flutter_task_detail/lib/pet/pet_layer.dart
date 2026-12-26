// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../workspace_ui.dart';
import 'pet_controller.dart';
import 'pet_overlay.dart';
import 'pet_pack.dart';
import 'pet_settings.dart';

/// Only the current chat history or task list may own an active atlas.
/// Navigation, drawers, pairing, detail previews and other engines never load one.
class PetLayer extends StatefulWidget {
  const PetLayer(
      {super.key,
      required this.data,
      required this.action,
      required this.channel,
      this.onApproval,
      this.visible = true});
  final Map data;
  final PageAction action;
  final MethodChannel channel;
  final ValueChanged<String>? onApproval;
  final bool visible;
  @override
  State<PetLayer> createState() => _PetLayerState();
}

class _PetLayerState extends State<PetLayer> {
  final controller = PetController();
  late PetStore store;
  late PetSettings settings;
  PetPack? pack;

  @override
  void initState() {
    super.initState();
    update();
    load();
  }

  void update() {
    controller.update(
        {...?widget.data['pet'] as Map?, 'version': widget.data['version']});
  }

  @override
  void didUpdateWidget(PetLayer oldWidget) {
    super.didUpdateWidget(oldWidget);
    update();
  }

  Future<void> load() async {
    try {
      store = await PetStore.open(widget.channel);
      settings = await store.read();
      if (!mounted || !settings.enabled) return;
      PetPack next;
      try {
        next = await store.load(settings.id);
      } catch (_) {
        if (settings.id == builtinPet) rethrow;
        next = await store.load(builtinPet);
      }
      if (!mounted) {
        next.dispose();
        return;
      }
      setState(() => pack = next);
    } catch (_) {
      // Optional local art must never bring down the host or trigger its
      // native fallback. The settings page reports storage errors on demand.
    }
  }

  Future<void> change({Offset? position, double? size, bool? enabled}) async {
    if (!mounted) return;
    try {
      final saved =
          await store.save(position: position, size: size, enabled: enabled);
      if (!mounted) return;
      final retired = saved.enabled ? null : pack;
      setState(() {
        settings = saved;
        if (!saved.enabled) pack = null;
      });
      if (retired != null) {
        WidgetsBinding.instance.addPostFrameCallback((_) => retired.dispose());
      }
    } catch (_) {
      if (mounted)
        ScaffoldMessenger.of(context)
            .showSnackBar(const SnackBar(content: Text('桌宠设置未保存，请检查存储空间')));
    }
  }

  void open() {
    final pet = widget.data['pet'] as Map?;
    final target = pet?['target'] as String? ?? '';
    if (target == 'approvals' && widget.onApproval != null) {
      final token = pet?['approvalToken'];
      if (token is String && token.isNotEmpty) widget.onApproval!(token);
    } else if (target.isNotEmpty) {
      widget.action('petOpen', target);
    } else {
      ScaffoldMessenger.of(context)
        ..clearSnackBars()
        ..showSnackBar(SnackBar(content: Text('当前状态 · ${controller.label}')));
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
    if (pack == null || !settings.enabled) return const SizedBox.shrink();
    return PetOverlay(
      pack: pack!,
      controller: controller,
      visible: widget.visible,
      reduceMotion:
          (widget.data['appearance'] as Map?)?['reduceMotion'] == true,
      position: settings.position,
      size: settings.size,
      onPositionChanged: (position) => change(position: position),
      onSizeChanged: (size) => change(size: size),
      onHide: () => change(enabled: false),
      onTap: open,
    );
  }
}
