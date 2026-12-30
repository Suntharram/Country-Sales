import 'package:material_ui/material_ui.dart';

/// Rain alert logo: a yellow umbrella with raindrops below it.
/// The app icon in android/app/src/main/res/drawable/ic_front.xml has the same shapes.
class UmbrellaLogo extends StatelessWidget {
  const UmbrellaLogo({super.key, this.size = 120, this.showBackground = true});

  final double size;
  final bool showBackground;

  @override
  Widget build(BuildContext context) {
    final logo = Semantics(
      label: 'Rain alert logo',
      image: true,
      child: CustomPaint(size: Size.square(size), painter: _UmbrellaLogoPainter(showBackground)),
    );
    if (!showBackground) return logo;
    return ClipRRect(borderRadius: BorderRadius.circular(size * .22), child: logo);
  }
}

class _UmbrellaLogoPainter extends CustomPainter {
  const _UmbrellaLogoPainter(this.showBackground);

  final bool showBackground;

  @override
  void paint(Canvas canvas, Size size) {
    // Everything below is drawn on a 1024 x 1024 area.
    canvas.scale(size.width / 1024, size.height / 1024);

    if (showBackground) {
      const area = Rect.fromLTWH(0, 0, 1024, 1024);
      canvas.drawRect(
        area,
        Paint()
          ..shader = const LinearGradient(
            begin: Alignment.topCenter,
            end: Alignment.bottomCenter,
            colors: [Color(0xFF2F7BF0), Color(0xFF123FA8)],
          ).createShader(area),
      );
    }

    canvas.translate(51.2, 35);
    canvas.scale(.9);

    // Handle and tip.
    final handle = Path()
      ..moveTo(512, 500)
      ..lineTo(512, 806)
      ..arcToPoint(const Offset(384, 806), radius: const Radius.circular(64))
      ..moveTo(512, 128)
      ..lineTo(512, 200);
    canvas.drawPath(
      handle,
      Paint()
        ..color = showBackground ? Colors.white : const Color(0xFF123FA8)
        ..style = PaintingStyle.stroke
        ..strokeWidth = 50
        ..strokeCap = StrokeCap.round,
    );

    // Umbrella.
    final canopy = Path()
      ..moveTo(134, 548)
      ..arcToPoint(const Offset(890, 548), radius: const Radius.circular(378))
      ..quadraticBezierTo(764, 456, 638, 548)
      ..quadraticBezierTo(512, 456, 386, 548)
      ..quadraticBezierTo(260, 456, 134, 548)
      ..close();
    canvas.drawPath(canopy, Paint()..color = const Color(0xFFFFC83D));

    final middle = Path()
      ..moveTo(386, 548)
      ..cubicTo(386, 390, 430, 260, 512, 170)
      ..cubicTo(594, 260, 638, 390, 638, 548)
      ..quadraticBezierTo(512, 456, 386, 548)
      ..close();
    canvas.drawPath(middle, Paint()..color = const Color(0xFFFF9F1C));

    // Raindrops.
    final drop = Path()
      ..cubicTo(18, 34, 44, 58, 44, 92)
      ..arcToPoint(const Offset(-44, 92), radius: const Radius.circular(44))
      ..cubicTo(-44, 58, -18, 34, 0, 0)
      ..close();
    final dropPaint = Paint()..color = showBackground ? const Color(0xFFBFE0FF) : const Color(0xFF2F7BF0);
    for (final position in const [
      Offset(350, 602), Offset(674, 602), Offset(214, 690), //
      Offset(810, 690), Offset(674, 800),
    ]) {
      canvas.drawPath(drop.shift(position), dropPaint);
    }
  }

  @override
  bool shouldRepaint(_UmbrellaLogoPainter old) => old.showBackground != showBackground;
}
