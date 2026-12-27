import 'dart:async';

// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'package:flutter/services.dart' show rootBundle;
import 'package:task_detail/appearance.dart';
import 'package:task_detail/pet/pet_controller.dart';
import 'package:task_detail/pet/pet_overlay.dart';
import 'package:task_detail/pet/pet_pack.dart';

import 'conversation.dart';
import 'models.dart';
import 'storage.dart' show SendState;

class ConversationPet extends StatefulWidget {
  const ConversationPet({
    super.key,
    required this.conversation,
    required this.onTap,
    required this.onHide,
  });

  final Conversation conversation;
  final VoidCallback onTap;
  final VoidCallback onHide;

  @override
  State<ConversationPet> createState() => _ConversationPetState();
}

class _ConversationPetState extends State<ConversationPet> {
  final controller = PetController();
  final loader = PetPackLoader();
  PetPack? pack;
  Offset position = const Offset(.92, .86);
  double size = 88;
  int revision = 0;
  bool unavailable = false;

  @override
  void initState() {
    super.initState();
    widget.conversation.addListener(_sync);
    _sync();
    unawaited(_load());
  }

  @override
  void didUpdateWidget(ConversationPet oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (!identical(oldWidget.conversation, widget.conversation)) {
      oldWidget.conversation.removeListener(_sync);
      widget.conversation.addListener(_sync);
      _sync();
    }
  }

  Future<void> _load() async {
    try {
      final asset = await rootBundle
          .load('packages/task_detail/assets/pet/clover.luckypet');
      final next = await loader.loadBuiltin(
          asset.buffer.asUint8List(asset.offsetInBytes, asset.lengthInBytes));
      if (!mounted) {
        next.dispose();
        return;
      }
      setState(() => pack = next);
    } catch (_) {
      if (mounted) setState(() => unavailable = true);
    }
  }

  void _sync() {
    final conversation = widget.conversation;
    final run = conversation.activity
        .where((row) => row['state'] == 'running')
        .firstOrNull;
    final pending = conversation.pending.firstOrNull;
    final finished = conversation.finished.lastOrNull;
    final running = run != null || pending?.state == SendState.dispatched;
    final waiting = conversation.activity.isNotEmpty || pending != null;
    final state = running
        ? 'running'
        : waiting
            ? 'waiting'
            : finished != null
                ? 'done'
                : 'idle';
    controller.update({
      'version': ++revision,
      'connectionKey': conversation.computerId,
      'sessionId': conversation.sessionId,
      'connected': conversation.link == LinkState.online,
      'phase': state,
      'activeTaskId': text(run?['run_id']) ??
          pending?.targetRun ??
          finished?.request.targetRun ??
          '',
      'eventId': finished?.request.id ?? '',
      'pendingApprovalCount': conversation.approvals.length,
      'visible': true,
    });
  }

  @override
  void dispose() {
    widget.conversation.removeListener(_sync);
    controller.dispose();
    pack?.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final activePack = pack;
    if (activePack == null) {
      return unavailable
          ? Align(
              alignment: Alignment.bottomRight,
              child: TextButton(
                onPressed: widget.onHide,
                child: const Text('无法载入桌宠，关闭'),
              ),
            )
          : const SizedBox.shrink();
    }
    return PetOverlay(
      pack: activePack,
      controller: controller,
      position: position,
      size: size,
      onPositionChanged: (value) => setState(() => position = value),
      onSizeChanged: (value) => setState(() => size = value),
      onHide: widget.onHide,
      onTap: widget.onTap,
      reduceMotion: CloverAppearance.of(context).reduceMotion,
      insets: const EdgeInsets.all(6),
    );
  }
}
