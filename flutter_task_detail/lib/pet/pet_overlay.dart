import 'dart:math' as math;

// ignore: deprecated_member_use
import 'package:flutter/material.dart';

import 'pet_atlas.dart';
import 'pet_controller.dart';
import 'pet_pack.dart';

/// Fill the history/list area only. The composer, approvals and navigation
/// remain separate siblings, even when their heights change while dragging.
class PetOverlay extends StatefulWidget {
  const PetOverlay({
    super.key,
    required this.pack,
    required this.controller,
    required this.position,
    required this.size,
    required this.onPositionChanged,
    required this.onSizeChanged,
    required this.onHide,
    required this.onTap,
    this.visible = true,
    this.reduceMotion = false,
    this.insets = EdgeInsets.zero,
  });

  final PetPack pack;
  final PetController controller;
  final Offset position;
  final double size;
  final ValueChanged<Offset> onPositionChanged;
  final ValueChanged<double> onSizeChanged;
  final VoidCallback onHide;
  final VoidCallback onTap;
  final bool visible;
  final bool reduceMotion;
  final EdgeInsets insets;

  @override
  State<PetOverlay> createState() => _PetOverlayState();
}

class _PetOverlayState extends State<PetOverlay> with WidgetsBindingObserver {
  late Offset _position = widget.position;
  late int _played = widget.controller.feedbackVersion;
  String? _drag;
  bool _waving = false;
  int? _direction;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
  }

  @override
  void didUpdateWidget(PetOverlay oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.position != widget.position && _drag == null) {
      _position = widget.position;
    }
    if (oldWidget.controller != widget.controller ||
        oldWidget.pack != widget.pack) {
      _clearActions();
    }
  }

  void _clearActions() {
    _played = widget.controller.feedbackVersion;
    _drag = null;
    _direction = null;
    _waving = false;
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (mounted) setState(_clearActions);
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  void _showControls() {
    final pet = widget;
    showModalBottomSheet<void>(
      context: context,
      useSafeArea: true,
      showDragHandle: true,
      builder: (context) => SafeArea(
        child: SingleChildScrollView(
          child: Column(mainAxisSize: MainAxisSize.min, children: [
            ListTile(
              title: Text(pet.pack.displayName),
              subtitle: Text(pet.controller.label),
              trailing: DropdownButton<double>(
                hint: Text('${pet.size.round()} dp'),
                items: [
                  for (final size in [72.0, 84.0, 96.0])
                    DropdownMenuItem(
                        value: size, child: Text('${size.round()} dp')),
                ],
                onChanged: (value) {
                  Navigator.pop(context);
                  if (value != null) pet.onSizeChanged(value);
                },
              ),
            ),
            ListTile(
              leading: const Icon(Icons.restart_alt),
              title: const Text('恢复默认位置和大小'),
              onTap: () {
                Navigator.pop(context);
                pet.onSizeChanged(84);
                pet.onPositionChanged(const Offset(1, 1));
              },
            ),
            ListTile(
              leading: const Icon(Icons.visibility_off_outlined),
              title: const Text('隐藏桌宠'),
              onTap: () {
                Navigator.pop(context);
                pet.onHide();
              },
            ),
          ]),
        ),
      ),
    );
  }

  void _move(Offset delta, double dx, double dy) => setState(() {
        _direction = null;
        _waving = false;
        _drag = delta.dx < 0 ? 'running-left' : 'running-right';
        _position = Offset(
          dx <= 0 ? 0 : (_position.dx + delta.dx / dx).clamp(0.0, 1.0),
          dy <= 0 ? 0 : (_position.dy + delta.dy / dy).clamp(0.0, 1.0),
        );
      });

  void _snap() {
    if (!mounted || _drag == null) return;
    setState(() {
      _drag = null;
      _position = Offset(_position.dx < .5 ? 0 : 1, _position.dy);
    });
    widget.onPositionChanged(_position);
  }

  void _look(Offset point, double size) {
    if (widget.pack.look.isEmpty || _drag != null) return;
    final angle = (point - Offset(size / 2, size / 2)).direction;
    final direction = (angle / (2 * math.pi) * widget.pack.look.length).round();
    if (direction != _direction) setState(() => _direction = direction);
  }

  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: widget.controller,
        builder: (context, _) {
          final controller = widget.controller;
          if (!widget.visible ||
              !controller.visible ||
              WidgetsBinding.instance.lifecycleState !=
                  AppLifecycleState.resumed ||
              !TickerMode.valuesOf(context).enabled ||
              !(ModalRoute.isCurrentOf(context) ?? true) ||
              MediaQuery.viewInsetsOf(context).bottom > 0) {
            _clearActions();
            return const SizedBox.shrink();
          }
          final reduced =
              widget.reduceMotion || MediaQuery.disableAnimationsOf(context);
          final size = widget.size.clamp(72.0, 96.0);
          return SafeArea(
            minimum: const EdgeInsets.all(8),
            child: Padding(
              padding: widget.insets,
              child: LayoutBuilder(builder: (context, constraints) {
                final dx = constraints.maxWidth - size;
                final dy = constraints.maxHeight - size;
                if (dx < 0 || dy < 0) {
                  _clearActions();
                  return const SizedBox.shrink();
                }
                return Stack(children: [
                  Positioned(
                    left: dx * _position.dx.clamp(0.0, 1.0),
                    top: dy * _position.dy.clamp(0.0, 1.0),
                    width: size,
                    height: size,
                    child: _pet(size, reduced, dx, dy),
                  ),
                ]);
              }),
            ),
          );
        },
      );

  Widget _pet(double size, bool reduced, double dx, double dy) {
    final controller = widget.controller;
    final feedback = controller.feedbackVersion;
    final terminal = controller.phase == 'done' || controller.phase == 'failed';
    if (reduced || !terminal || feedback == 0) _played = feedback;
    final action = _drag ??
        (_waving
            ? 'waving'
            : _played != feedback
                ? (controller.phase == 'done' ? 'jumping' : 'failed')
                : _direction != null
                    ? 'look'
                    : controller.action);
    void tap() {
      if (!reduced) setState(() => _waving = true);
      widget.onTap();
    }

    final colors = Theme.of(context).colorScheme;
    return Semantics(
      button: true,
      label: '${widget.pack.displayName}，${controller.label}',
      onTap: tap,
      onLongPress: _showControls,
      excludeSemantics: true,
      child: MouseRegion(
        onHover: reduced ? null : (event) => _look(event.localPosition, size),
        onExit: (_) => setState(() => _direction = null),
        child: GestureDetector(
          behavior: HitTestBehavior.opaque,
          onLongPress: _showControls,
          onTap: tap,
          onPanUpdate: (event) => _move(event.delta, dx, dy),
          onPanEnd: (_) => _snap(),
          onPanCancel: _snap,
          child: Stack(alignment: Alignment.center, children: [
            PetSprite(
              pack: widget.pack,
              action: action,
              size: size,
              direction: action == 'look' ? _direction ?? 0 : 0,
              reduceMotion: reduced,
              onCompleted: () => setState(() {
                if (action == 'waving') {
                  _waving = false;
                } else {
                  _played = feedback;
                }
              }),
            ),
            if (controller.phase != 'idle')
              Positioned(
                bottom: 0,
                child: ConstrainedBox(
                  constraints: BoxConstraints(maxWidth: size),
                  child: DecoratedBox(
                    decoration: BoxDecoration(
                      borderRadius: BorderRadius.circular(12),
                      color: controller.phase == 'failed'
                          ? colors.errorContainer
                          : colors.secondaryContainer,
                    ),
                    child: Padding(
                      padding: const EdgeInsets.symmetric(
                          horizontal: 7, vertical: 1),
                      child: FittedBox(
                          fit: BoxFit.scaleDown,
                          child: Text(
                            controller.label,
                            style: TextStyle(
                                fontSize: 11,
                                color: controller.phase == 'failed'
                                    ? colors.onErrorContainer
                                    : colors.onSecondaryContainer),
                          )),
                    ),
                  ),
                ),
              ),
          ]),
        ),
      ),
    );
  }
}
