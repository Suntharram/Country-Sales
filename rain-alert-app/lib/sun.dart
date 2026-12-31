import 'dart:math';
import 'dart:ui' as ui;

import 'package:flutter/scheduler.dart';
import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';

import 'design.dart';

/// The 3D pictures, decoded once for the whole app.
class SunImages {
  static Map<String, ui.Image>? all;

  static Future<void> load() async {
    if (all != null) return;
    final out = <String, ui.Image>{};
    for (final n in const ['sun_body', 'sun_body_dull', 'sun_rays', 'sun_rays_dull', 'umbrella', 'cloud']) {
      final data = await rootBundle.load('images/$n.webp');
      final codec = await ui.instantiateImageCodec(data.buffer.asUint8List(data.offsetInBytes, data.lengthInBytes));
      out[n] = (await codec.getNextFrame()).image;
    }
    all = out;
  }
}

void _picture(Canvas canvas, String name, Rect at, [double opacity = 1]) {
  final image = SunImages.all![name]!;
  canvas.drawImageRect(
    image,
    Offset.zero & Size(image.width.toDouble(), image.height.toDouble()),
    at,
    Paint()
      ..filterQuality = FilterQuality.medium
      ..color = Color.fromRGBO(0, 0, 0, opacity),
  );
}

/// A clock for the drawings. It stands still when the phone's "remove animations" setting is on.
mixin _Moving<T extends StatefulWidget> on State<T>, SingleTickerProviderStateMixin<T> {
  final time = ValueNotifier<double>(.45);
  late final Ticker _ticker = createTicker(_tick);
  Duration _last = Duration.zero;
  bool still = false;

  void _tick(Duration now) {
    final dt = min(.05, (now - _last).inMicroseconds / 1e6);
    _last = now;
    step(dt);
    time.value += dt;
  }

  void step(double seconds) {}

  @override
  void initState() {
    super.initState();
    if (SunImages.all == null) {
      SunImages.load().then((_) {
        if (mounted) setState(() {});
      }, onError: (Object _) {}); // the forecast matters more than the picture
    }
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    still = MediaQuery.disableAnimationsOf(context);
    if (still) {
      _ticker.stop();
    } else if (!_ticker.isActive) {
      _last = Duration.zero;
      _ticker.start();
    }
  }

  @override
  void dispose() {
    _ticker.dispose();
    time.dispose();
    super.dispose();
  }
}

/// A 3D sun dancing on an umbrella. It turns dull behind a cloud when the trip is not dry,
/// and rain falls on the umbrella when it rains.
class SunScene extends StatefulWidget {
  const SunScene({super.key, required this.happy, required this.raining});

  final bool happy;
  final bool raining;

  static const size = Size(360, 490);

  @override
  State<SunScene> createState() => _SunSceneState();
}

class _SunSceneState extends State<SunScene> with SingleTickerProviderStateMixin, _Moving {
  // 0 to 1, in between while the weather changes.
  late double _dull = widget.happy ? 0 : 1;
  late double _rain = widget.raining ? 1 : 0;

  @override
  void step(double seconds) {
    final s = seconds / 1.1;
    _dull += ((widget.happy ? 0 : 1) - _dull).clamp(-s, s);
    _rain += ((widget.raining ? 1 : 0) - _rain).clamp(-s, s);
  }

  static double _smooth(double v) => v * v * (3 - 2 * v);

  @override
  Widget build(BuildContext context) {
    if (still) {
      _dull = widget.happy ? 0 : 1;
      _rain = widget.raining ? 1 : 0;
    }
    return Semantics(
      container: true,
      image: true,
      label: widget.happy
          ? 'Bright sun dancing on an umbrella'
          : (widget.raining ? 'Rain falling on an umbrella, dull sun behind a cloud' : 'Dull sun behind a cloud'),
      child: RepaintBoundary(
        child: FittedBox(
          child: SunImages.all == null
              ? SizedBox.fromSize(size: SunScene.size)
              : CustomPaint(
                  size: SunScene.size,
                  painter: _ScenePainter(time, () => _smooth(_dull), () => _smooth(_rain)),
                ),
        ),
      ),
    );
  }
}

class _ScenePainter extends CustomPainter {
  _ScenePainter(this.time, this.dull, this.rain) : super(repaint: time);

  final ValueNotifier<double> time;
  final double Function() dull, rain;

  @override
  void paint(Canvas canvas, Size size) {
    final t = time.value, k = dull(), wet = rain();
    canvas.translate(0, 30); // room above for the hop and the glow
    final dance = 1 - k;

    // Dance: sway left and right, hop, squash on landing.
    final beat = t * pi * 2 / 1.9;
    final sway = sin(beat), hop = sway.abs();
    final squash = pow(1 - hop, 4) * .10 * dance;
    final sunX = 180 + 20 * sway * dance + 84 * k;
    final footY = 216 - 18 * hop * dance - 70 * k + 2 * sin(t * 1.1) * k;
    final tilt = .24 * sway * dance + .03 * sin(t * 1.1) * k;
    final big = 204 - 26 * k;

    // Glow behind the bright sun.
    if (dance > .01) {
      final center = Offset(sunX, footY - big * .46);
      final r = 130 + 4 * sin(beat * 2);
      canvas.drawCircle(
        center,
        r,
        Paint()
          ..shader = ui.Gradient.radial(center, r, [
            Color.fromRGBO(255, 214, 90, .75 * dance),
            Color.fromRGBO(255, 190, 60, .28 * dance),
            const Color.fromRGBO(255, 190, 60, 0),
          ], [30 / r, .5 + 15 / r, 1]),
      );
    }

    // Sun: the rays turn slowly, the body tilts with the dance.
    canvas.save();
    canvas.translate(sunX, footY);
    canvas.rotate(tilt);
    canvas.scale(1 + squash, 1 - squash);
    canvas.translate(0, -big * .46);
    canvas.save();
    canvas.rotate(t * (.35 * dance + .05));
    _blend(canvas, 'sun_rays', big * (1 + .035 * sin(beat * 2) * dance), k);
    canvas.restore();
    _blend(canvas, 'sun_body', big * .576, k);
    canvas.restore();

    // Umbrella: rocks with the dance, trembles in the rain.
    canvas.save();
    canvas.translate(180, 440);
    canvas.rotate(-.028 * sway * dance + .007 * sin(t * 17) * wet);
    _picture(canvas, 'umbrella', const Rect.fromLTWH(-145, -275, 290, 290));
    canvas.restore();

    if (wet > .01) _drawRain(canvas, t, wet);
    if (k > .01) _picture(canvas, 'cloud', Rect.fromLTWH(38 + 4 * sin(t * .8) - 60 * dance, -38, 270, 270), k);
  }

  static void _blend(Canvas canvas, String name, double size, double k) {
    final at = Rect.fromCenter(center: Offset.zero, width: size, height: size);
    _picture(canvas, name, at);
    if (k > 0) _picture(canvas, '${name}_dull', at, k);
  }

  /// Height of the umbrella's cloth at x, or the ground outside it.
  static double _surface(double x) {
    final d = (x - 180).abs() / 111;
    return d < 1 ? 306 - 82 * sqrt(1 - d * d) : 436;
  }

  static void _drawRain(Canvas canvas, double t, double k) {
    const top = 136.0;
    for (var i = 0; i < 54; i++) {
      final baseX = 58 + 236 * ((i * .618034) % 1);
      final fall = (_surface(baseX) - top) / 430;
      final period = fall + .30;
      final cycle = t / period + (i * .754878) % 1;
      final at = (cycle % 1) * period;
      final x = baseX + 5 * sin(cycle.floor() * 12.9898 + i);
      final end = _surface(x);
      if (at < fall) {
        final y = top + (end - top) * (at / fall);
        canvas.drawLine(
          Offset(x, max(top, y - 20)),
          Offset(x, y),
          Paint()
            ..strokeWidth = 3.2
            ..strokeCap = StrokeCap.round
            ..shader = ui.Gradient.linear(Offset(x, y - 20), Offset(x, y),
                [const Color.fromRGBO(214, 236, 255, 0), Color.fromRGBO(226, 242, 255, .95 * k)]),
        );
      } else {
        final p = (at - fall) / .30; // splash, 0 to 1
        final paint = Paint()..color = Color.fromRGBO(226, 242, 255, (.95 * (1 - p) * k).clamp(0, 1));
        for (final side in const [-.7, .35, 1.2]) {
          canvas.drawCircle(
            Offset(x + (x < 180 ? -1 : 1) * side * 13 * p, end - 26 * p * (1 - p) * (1.3 - side.abs() * .4) * 1.6 + 3 * p),
            2.5 * (1 - .5 * p),
            paint,
          );
        }
      }
    }
  }

  @override
  bool shouldRepaint(_ScenePainter old) => true;
}

/// The same sun, small, with open eyes that look around and blink.
class SunFace extends StatefulWidget {
  const SunFace({super.key, this.size = 40, this.shift = 0});

  final double size;

  /// 0 to 1, so that a row of suns does not blink all at once.
  final double shift;

  @override
  State<SunFace> createState() => _SunFaceState();
}

class _SunFaceState extends State<SunFace> with SingleTickerProviderStateMixin, _Moving {
  @override
  Widget build(BuildContext context) => RepaintBoundary(
        child: SunImages.all == null
            ? SizedBox.square(dimension: widget.size)
            : CustomPaint(size: Size.square(widget.size), painter: _FacePainter(time, widget.shift)),
      );
}

class _FacePainter extends CustomPainter {
  _FacePainter(this.time, this.shift) : super(repaint: time);

  final ValueNotifier<double> time;
  final double shift;

  @override
  void paint(Canvas canvas, Size size) {
    canvas.translate(size.width / 2, size.height / 2);
    canvas.scale(size.width / 100);
    canvas.save();
    canvas.rotate(time.value * .3);
    _picture(canvas, 'sun_rays', Rect.fromCenter(center: Offset.zero, width: 106, height: 106));
    canvas.restore();
    _picture(canvas, 'sun_body', Rect.fromCenter(center: Offset.zero, width: 62, height: 62));
    final t = (time.value / 5 + shift) % 1;
    // Eyes stay open, except for a slow blink near the end of each round.
    final open = t > .86 ? (1 - sin((t - .86) / .14 * pi)).clamp(.08, 1.0) : 1.0;
    final look = sin(2 * pi * t) * 2;
    for (final x in const [-9.5, 9.5]) {
      final eye = Rect.fromCenter(center: Offset(x, -4), width: 14, height: 16 * open);
      canvas.drawOval(eye, Paint()..color = Colors.white);
      canvas.save();
      canvas.clipPath(Path()..addOval(eye));
      canvas.drawCircle(Offset(x + look, -3), 4.5, Paint()..color = C.navy);
      canvas.restore();
    }
    canvas.drawArc(
      const Rect.fromLTRB(-10, 1, 10, 16),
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
