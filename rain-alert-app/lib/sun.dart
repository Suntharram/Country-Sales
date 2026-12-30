import 'dart:math';

import 'package:material_ui/material_ui.dart';

import 'design.dart';

/// A cartoon sun over the umbrella. It dances on dry days, and droops when it is raining or cloudy.
class SunScene extends StatefulWidget {
  const SunScene({super.key, required this.happy, required this.raining});

  final bool happy;
  final bool raining;

  static const size = Size(342, 440);

  @override
  State<SunScene> createState() => _SunSceneState();
}

class _SunSceneState extends State<SunScene> with SingleTickerProviderStateMixin {
  late final _clock = AnimationController(vsync: this, duration: const Duration(seconds: 6));

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    // Respect the phone's "remove animations" setting.
    if (MediaQuery.disableAnimationsOf(context)) {
      _clock.value = .04;
    } else if (!_clock.isAnimating) {
      _clock.repeat();
    }
  }

  @override
  void dispose() {
    _clock.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => Semantics(
        container: true,
        image: true,
        label: widget.happy ? 'Happy dancing sun' : (widget.raining ? 'Tired sun in the rain' : 'Tired sun behind a cloud'),
        child: RepaintBoundary(
          child: FittedBox(
            child: CustomPaint(size: SunScene.size, painter: _ScenePainter(_clock, widget.happy, widget.raining)),
          ),
        ),
      );
}

class _ScenePainter extends CustomPainter {
  _ScenePainter(this.clock, this.happy, this.raining) : super(repaint: clock);

  final Animation<double> clock;
  final bool happy;
  final bool raining;

  /// A wave that repeats a whole number of times per loop, so the loop has no jump.
  double _wave(int times, [double shift = 0]) => sin(2 * pi * (clock.value * times + shift));

  Paint _line(Color c, double width) => Paint()
    ..color = c
    ..style = PaintingStyle.stroke
    ..strokeWidth = width
    ..strokeCap = StrokeCap.round;

  @override
  void paint(Canvas canvas, Size size) {
    happy ? _dancing(canvas) : _tired(canvas);
    if (raining) _rain(canvas);
    canvas.save();
    canvas.translate(0, 150);
    const UmbrellaPainter(canopy: C.yellow, panel: C.amber, handle: C.cloud, drops: null)
        .paint(canvas, const Size(342, 290));
    canvas.restore();
    if (raining) _splashes(canvas);
  }

  void _rays(Canvas canvas, Color color, double turn, double length) {
    for (var i = 0; i < 12; i++) {
      final a = turn + i * pi / 6;
      final d = Offset(cos(a), sin(a));
      canvas.drawLine(d * 58, d * (58 + (i.isEven ? length : length * .6)), _line(color, 8));
    }
  }

  void _dancing(Canvas canvas) {
    final sway = _wave(5);
    final hop = _wave(5).abs() * 12;
    canvas.save();
    canvas.translate(171 + sway * 14, 92 - hop);
    canvas.rotate(sway * .2);
    _rays(canvas, C.amber, clock.value * pi / 2, 20 + 4 * _wave(10));

    // Arms wave in turn, legs step on the umbrella.
    final limb = _line(C.amber, 8);
    for (final side in const [-1.0, 1.0]) {
      final up = side * sway * 26;
      canvas.drawPath(
        Path()
          ..moveTo(side * 44, 8)
          ..quadraticBezierTo(side * 74, 20 - up, side * 90, -18 - up),
        limb,
      );
      canvas.drawCircle(Offset(side * 90, -18 - up), 8, Paint()..color = C.yellow);
      final step = max(0.0, side * sway) * 12;
      canvas.drawPath(
        Path()
          ..moveTo(side * 16, 44)
          ..quadraticBezierTo(side * 30, 60 - step, side * 20, 76 - step)
          ..relativeLineTo(side * 14, 0),
        limb,
      );
    }
    canvas.drawCircle(Offset.zero, 50, Paint()..color = C.yellow);

    final ink = _line(C.navy, 5);
    final blink = _wave(2) > .97;
    for (final x in const [-17.0, 17.0]) {
      blink
          ? canvas.drawLine(Offset(x - 6, -8), Offset(x + 6, -8), ink)
          : canvas.drawCircle(Offset(x, -8), 6.5, Paint()..color = C.navy);
      if (!blink) canvas.drawCircle(Offset(x + 2, -10.5), 2.2, Paint()..color = Colors.white);
      canvas.drawCircle(Offset(x * 1.8, 8), 7, Paint()..color = const Color(0x80FF7A59));
    }
    canvas.drawPath(
      Path()
        ..moveTo(-18, 10)
        ..quadraticBezierTo(0, 38, 18, 10)
        ..close(),
      Paint()..color = C.navy,
    );
    canvas.restore();
  }

  void _tired(Canvas canvas) {
    final breath = _wave(2);
    const dull = Color(0xFFD9B25A);
    canvas.save();
    // The head hangs to one side and sinks with every breath.
    canvas.translate(126, 98 + breath * 5);
    canvas.rotate(-.32 + breath * .04);
    _rays(canvas, const Color(0xFFA98F55), .1, 10 + breath * 2);
    final limb = _line(const Color(0xFFA98F55), 8);
    for (final side in const [-1.0, 1.0]) {
      canvas.drawPath(
        Path()
          ..moveTo(side * 42, 22)
          ..quadraticBezierTo(side * 60, 36, side * 54, 66 + breath * 3),
        limb,
      );
    }
    canvas.drawCircle(Offset.zero, 50, Paint()..color = dull);

    final ink = _line(C.navy, 5);
    for (final x in const [-17.0, 17.0]) {
      canvas.drawArc(Rect.fromCenter(center: Offset(x, -2), width: 18, height: 12), 0, pi, false, ink); // sleepy eyes
      canvas.drawLine(Offset(x - 8 * x.sign, -20), Offset(x + 8 * x.sign, -13), _line(C.navy, 4)); // worried brows
    }
    canvas.drawPath(
      Path()
        ..moveTo(-12, 28)
        ..quadraticBezierTo(0, 16, 12, 28),
      ink,
    );
    // A drop of sweat slides down.
    final slide = (clock.value * 2) % 1;
    canvas.drawOval(
      Rect.fromCenter(center: Offset(38, -24 + slide * 34), width: 9, height: 14),
      Paint()..color = C.rain.withValues(alpha: 1 - slide * .8),
    );
    canvas.restore();

    final drift = _wave(1) * 6;
    final cloud = Paint()..color = C.cloudDark;
    for (final (x, y, r) in const [(178.0, 58.0, 30.0), (218.0, 40.0, 40.0), (262.0, 58.0, 30.0)]) {
      canvas.drawCircle(Offset(x + drift, y), r, cloud);
    }
    canvas.drawRRect(
      RRect.fromLTRBR(152 + drift, 50, 290 + drift, 90, const Radius.circular(20)),
      cloud,
    );
  }

  void _rain(Canvas canvas) {
    final drop = _line(C.rain, 5);
    for (var i = 0; i < 16; i++) {
      final x = 22.0 + i * 20;
      final fall = (clock.value * 9 + (i * 7 % 16) / 16) % 1;
      // The umbrella is a half circle around (171, 322): drops above it stop at the cloth.
      final dx = (x - 171).abs();
      final ground = dx < 118 ? 322 - sqrt(120 * 120 - dx * dx) : 420.0;
      final y = 104 + fall * (ground - 104 - 22);
      if (ground - 126 > 10) canvas.drawLine(Offset(x, y), Offset(x - 5, y + 18), drop);
    }
  }

  void _splashes(Canvas canvas) {
    for (var i = 0; i < 5; i++) {
      final t = (clock.value * 9 + i / 5) % 1;
      final a = pi + pi * (i + .8) / 5.6;
      final at = Offset(171 + 122 * cos(a), 322 + 122 * sin(a));
      final paint = _line(C.rain.withValues(alpha: 1 - t), 3.5);
      canvas.drawLine(at + Offset(-4 - 8 * t, -4 - 8 * t), at + Offset(-7 - 10 * t, -7 - 10 * t), paint);
      canvas.drawLine(at + Offset(4 + 8 * t, -4 - 8 * t), at + Offset(7 + 10 * t, -7 - 10 * t), paint);
    }
  }

  @override
  bool shouldRepaint(_ScenePainter old) => old.happy != happy || old.raining != raining;
}

/// A small smiling sun that opens its eyes, looks around and blinks.
class SunFace extends StatefulWidget {
  const SunFace({super.key, this.size = 40, this.shift = 0});

  final double size;

  /// 0 to 1, so that a row of suns does not blink all at once.
  final double shift;

  @override
  State<SunFace> createState() => _SunFaceState();
}

class _SunFaceState extends State<SunFace> with SingleTickerProviderStateMixin {
  late final _clock = AnimationController(vsync: this, duration: const Duration(seconds: 5));

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (MediaQuery.disableAnimationsOf(context)) {
      _clock.stop();
    } else if (!_clock.isAnimating) {
      _clock.repeat();
    }
  }

  @override
  void dispose() {
    _clock.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => RepaintBoundary(
        child: CustomPaint(size: Size.square(widget.size), painter: _FacePainter(_clock, widget.shift)),
      );
}

class _FacePainter extends CustomPainter {
  _FacePainter(this.clock, this.shift) : super(repaint: clock);

  final Animation<double> clock;
  final double shift;

  @override
  void paint(Canvas canvas, Size size) {
    canvas.translate(size.width / 2, size.height / 2);
    canvas.scale(size.width / 100);
    final t = (clock.value + shift) % 1;
    final rays = Paint()
      ..color = C.amber
      ..strokeWidth = 7
      ..strokeCap = StrokeCap.round;
    for (var i = 0; i < 10; i++) {
      final a = i * pi / 5 + clock.value * pi / 5;
      canvas.drawLine(Offset(cos(a), sin(a)) * 37, Offset(cos(a), sin(a)) * 45, rays);
    }
    canvas.drawCircle(Offset.zero, 29, Paint()..color = C.yellow);
    // Eyes stay open, except for a slow blink near the end of each round.
    final open = t > .86 ? (1 - sin((t - .86) / .14 * pi)).clamp(.08, 1.0) : 1.0;
    final look = sin(2 * pi * t) * 2;
    for (final x in const [-10.0, 10.0]) {
      final eye = Rect.fromCenter(center: Offset(x, -5), width: 14, height: 16 * open);
      canvas.drawOval(eye, Paint()..color = Colors.white);
      canvas.save();
      canvas.clipPath(Path()..addOval(eye));
      canvas.drawCircle(Offset(x + look, -4), 4.5, Paint()..color = C.navy);
      canvas.restore();
    }
    canvas.drawArc(
      const Rect.fromLTRB(-11, 1, 11, 17),
      .15,
      pi - .3,
      false,
      Paint()
        ..color = C.navy
        ..style = PaintingStyle.stroke
        ..strokeWidth = 3.5
        ..strokeCap = StrokeCap.round,
    );
  }

  @override
  bool shouldRepaint(_FacePainter old) => old.shift != shift;
}
