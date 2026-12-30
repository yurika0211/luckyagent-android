import 'dart:math' as math;
import 'dart:ui' as ui;

// ignore: deprecated_member_use
import 'package:flutter/material.dart';

import 'appearance.dart';

/// The Android CloverBrand heart silhouette and its phase-staggered breath.
class CloverMark extends StatefulWidget {
  const CloverMark({
    super.key,
    this.size = 28,
    this.label,
    this.animate = true,
  });

  final double size;
  final String? label;
  final bool animate;

  @override
  State<CloverMark> createState() => _CloverMarkState();
}

class _CloverMarkState extends State<CloverMark>
    with SingleTickerProviderStateMixin {
  late final _motion = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 1800),
  );

  bool get _animated =>
      widget.animate &&
      !MediaQuery.disableAnimationsOf(context) &&
      !CloverAppearance.of(context).reduceMotion;

  void _updateMotion() {
    if (_animated) {
      if (!_motion.isAnimating) _motion.repeat();
    } else {
      _motion.stop();
    }
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    _updateMotion();
  }

  @override
  void didUpdateWidget(CloverMark oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.animate != widget.animate) _updateMotion();
  }

  @override
  void dispose() {
    _motion.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final appearance = CloverAppearance.of(context);
    final tones = appearance.tones;
    final dark = theme.brightness == Brightness.dark;
    final artwork = RepaintBoundary(
      child: CustomPaint(
        size: Size.square(widget.size),
        painter: _CloverPainter(
          motion: _animated ? _motion : null,
          radialGlow: appearance.radialGlow,
          main: dark ? const Color(0xff4f8e2a) : theme.colorScheme.primary,
          signature: dark ? const Color(0xffc8ee72) : tones.leaf,
          stem: dark ? const Color(0xff3e7820) : tones.accentHover,
        ),
      ),
    );
    final label = widget.label;
    return label == null
        ? artwork
        : Semantics(label: label, image: true, child: artwork);
  }
}

class _CloverPainter extends CustomPainter {
  _CloverPainter({
    required this.motion,
    required this.radialGlow,
    required this.main,
    required this.signature,
    required this.stem,
  }) : super(repaint: motion);

  final Animation<double>? motion;
  final bool radialGlow;
  final Color main;
  final Color signature;
  final Color stem;

  static const _angles = [-45.0, 40.0, 135.0, -135.0];
  static const _glowStops = [0.0, .125, .25, .375, .5, .625, .75, .875, 1.0];
  static final _stem = Path()
    ..moveTo(54, 54)
    ..quadraticBezierTo(54, 69, 58.5, 83);
  static final _leaf = Path()
    ..moveTo(0, -2.2)
    ..cubicTo(-2.6, -7.5, -12.4, -11.5, -12, -19.5)
    ..cubicTo(-11.6, -25, -5.4, -27.4, 0, -22.2)
    ..cubicTo(5.4, -27.4, 11.6, -25, 12, -19.5)
    ..cubicTo(12.4, -11.5, 2.6, -7.5, 0, -2.2)
    ..close();

  double _intensity(double phase) => (1 - math.cos(phase)) / 2;

  Color _shade(Color base, Color glow, double phase, double distance) {
    final radial = (1 - distance * .72).clamp(0.0, 1.0);
    final wave = .5 + .5 * math.cos(phase - distance * 1.35);
    return Color.lerp(base, glow, radial * wave * .45)!;
  }

  @override
  void paint(Canvas canvas, Size size) {
    final side = size.shortestSide;
    final animation = motion;
    final phase = (animation?.value ?? 0) * math.pi * 2;
    final whole = _intensity(phase);
    canvas.save();
    canvas.translate((size.width - side) / 2, (size.height - side) / 2);
    canvas.scale(side / 108);
    canvas.drawPath(
      _stem,
      Paint()
        ..color = animation == null
            ? stem
            : stem.withValues(alpha: stem.a * (.88 + .12 * whole))
        ..style = PaintingStyle.stroke
        ..strokeWidth = 4.2
        ..strokeCap = StrokeCap.round,
    );
    final leafPaint = Paint();
    for (var i = 0; i < _angles.length; i++) {
      final isSignature = i == 1;
      final base = isSignature ? signature : main;
      var scale = isSignature ? 1.05 : 1.0;
      leafPaint.color = base;
      if (animation != null) {
        final leafPhase = phase - i * math.pi / 2;
        final intensity = _intensity(leafPhase);
        final glow = isSignature
            ? Color.lerp(signature, Colors.white, radialGlow ? .25 : .20)!
            : signature;
        if (radialGlow) {
          // Sample the same radial cosine field used by CloverBrand's AGSL shader.
          scale *= .96 + .06 * intensity;
          final shadedBase =
              base.withValues(alpha: base.a * (.86 + .14 * intensity));
          leafPaint.shader = ui.Gradient.radial(
            const Offset(0, -15),
            26,
            [
              for (final stop in _glowStops)
                _shade(shadedBase, glow, leafPhase, stop)
            ],
            _glowStops,
          );
        } else {
          leafPaint.color = Color.lerp(base, glow, intensity * .28)!
              .withValues(alpha: base.a * (.86 + .14 * intensity));
          scale *= (.97 + .05 * whole) * (.98 + .04 * intensity);
        }
      }
      canvas.save();
      canvas.translate(54, 51);
      canvas.rotate(_angles[i] * math.pi / 180);
      canvas.scale(scale);
      canvas.drawPath(_leaf, leafPaint);
      canvas.restore();
    }
    canvas.restore();
  }

  @override
  bool shouldRepaint(_CloverPainter oldDelegate) =>
      oldDelegate.motion != motion ||
      oldDelegate.radialGlow != radialGlow ||
      oldDelegate.main != main ||
      oldDelegate.signature != signature ||
      oldDelegate.stem != stem;
}
