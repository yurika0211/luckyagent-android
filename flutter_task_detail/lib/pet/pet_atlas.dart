import 'dart:async';
import 'dart:ui' as ui;

import 'package:flutter/widgets.dart';

import 'pet_pack.dart';

/// All clips borrow the already decoded image in [PetPack]. No per-frame
/// images, streams, or codecs are kept by the renderer.
extension PetAtlas on PetPack {
  PetAnimation clip(String action, int direction) {
    if (action == 'look' || action == 'neutral') {
      final frame = action == 'look' && look.isNotEmpty
          ? look[direction % look.length]
          : neutral ?? animation('idle').frames.first;
      return PetAnimation(frames: [frame], fps: 1, loop: false);
    }
    return animation(action);
  }
}

class PetPainter extends CustomPainter {
  PetPainter(this.image, this.frames, this.index) : super(repaint: index);

  final ui.Image image;
  final List<Rect> frames;
  final ValueNotifier<int> index;

  @override
  void paint(Canvas canvas, Size size) {
    final source = frames[index.value];
    final fit = applyBoxFit(BoxFit.contain, source.size, size);
    final destination =
        Alignment.center.inscribe(fit.destination, Offset.zero & size);
    canvas.drawImageRect(
        image, source, destination, Paint()..filterQuality = FilterQuality.low);
  }

  @override
  bool shouldRepaint(PetPainter oldDelegate) =>
      image != oldDelegate.image ||
      frames != oldDelegate.frames ||
      index != oldDelegate.index;
}

/// A sprite shared by the interactive overlay and the pack preview. Only
/// changes of the frame number invalidate the isolated custom painter.
class PetSprite extends StatefulWidget {
  const PetSprite({
    super.key,
    required this.pack,
    required this.action,
    this.size = 96,
    this.direction = 0,
    this.preview = false,
    this.reduceMotion = false,
    this.onCompleted,
  });

  final PetPack pack;
  final String action;
  final int direction;
  final double size;
  final bool preview;
  final bool reduceMotion;
  final VoidCallback? onCompleted;

  @override
  State<PetSprite> createState() => _PetSpriteState();
}

class _PetSpriteState extends State<PetSprite> with WidgetsBindingObserver {
  final _frame = ValueNotifier(0);
  Timer? _timer;
  late PetAnimation _clip;
  bool? _animate;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    _sync();
  }

  @override
  void didUpdateWidget(PetSprite oldWidget) {
    super.didUpdateWidget(oldWidget);
    _sync(
        restart: oldWidget.pack != widget.pack ||
            oldWidget.action != widget.action ||
            oldWidget.direction != widget.direction ||
            oldWidget.preview != widget.preview);
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (mounted) setState(_sync);
  }

  void _sync({bool restart = false}) {
    final foreground =
        WidgetsBinding.instance.lifecycleState == AppLifecycleState.resumed;
    final animate = foreground &&
        !widget.reduceMotion &&
        !MediaQuery.disableAnimationsOf(context) &&
        TickerMode.valuesOf(context).enabled &&
        (ModalRoute.isCurrentOf(context) ?? true);
    if (_animate == animate && !restart) return;
    _timer?.cancel();
    _animate = animate;
    _frame.value = 0;
    _clip =
        widget.pack.clip(animate ? widget.action : 'neutral', widget.direction);
    if (!animate) return;
    final once = !widget.preview &&
        const {'waving', 'jumping', 'failed'}.contains(widget.action);
    final loop = widget.preview || (!once && _clip.loop);
    if (_clip.frames.length == 1 && (!once || widget.onCompleted == null))
      return;
    _timer =
        Timer.periodic(Duration(microseconds: 1000000 ~/ _clip.fps), (timer) {
      if (_frame.value + 1 < _clip.frames.length) {
        _frame.value++;
      } else if (loop) {
        _frame.value = 0;
      } else {
        timer.cancel();
        if (once) widget.onCompleted?.call();
      }
    });
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    _timer?.cancel();
    _frame.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => RepaintBoundary(
        child: CustomPaint(
          size: Size.square(widget.size),
          painter: PetPainter(widget.pack.atlas, _clip.frames, _frame),
        ),
      );
}
