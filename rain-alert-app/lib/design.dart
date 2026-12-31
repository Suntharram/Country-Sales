import 'package:material_ui/material_ui.dart';

// ---------------------------------------------------------------- Design tokens

class C {
  static const navy = Color(0xFF17324D);
  static const navyLight = Color(0xFF21466A);
  static const night = Color(0xFF0E2235);
  static const yellow = Color(0xFFFFC83D);
  static const amber = Color(0xFFF2AE12);
  static const blue = Color(0xFF6FA3CC);
  static const rain = Color(0xFF8FC3EA);
  static const cloud = Color(0xFFDCE8F2);
  static const cloudDark = Color(0xFF9DB8CF);
  static const ground = Color(0xFFEEF3F7);
  static const line = Color(0xFFE3EAF0);
  static const muted = Color(0xFF4A6078);
  static const switchOff = Color(0xFF8296A8);
}

const cardTitle = TextStyle(fontSize: 17, fontWeight: FontWeight.w600);
const rowTitle = TextStyle(fontSize: 16, fontWeight: FontWeight.w600, color: C.navy);
const rowNote = TextStyle(fontSize: 14, color: C.muted);

// ---------------------------------------------------------------- Shared widgets

void toast(BuildContext context, String text) => ScaffoldMessenger.of(context)
  ..hideCurrentSnackBar()
  ..showSnackBar(SnackBar(content: Text(text), behavior: SnackBarBehavior.floating));

class AppCard extends StatelessWidget {
  const AppCard({super.key, required this.child, this.padding = const EdgeInsets.all(18)});

  final Widget child;
  final EdgeInsets padding;

  @override
  Widget build(BuildContext context) => Container(
        padding: padding,
        decoration: BoxDecoration(color: Colors.white, borderRadius: BorderRadius.circular(24)),
        child: child,
      );
}

class PillButton extends StatelessWidget {
  const PillButton({
    super.key,
    required this.label,
    required this.background,
    required this.foreground,
    required this.onTap,
    this.icon,
  });

  final String label;
  final Color background;
  final Color foreground;
  final VoidCallback? onTap;
  final IconData? icon;

  @override
  Widget build(BuildContext context) => FilledButton.icon(
        style: FilledButton.styleFrom(
          minimumSize: const Size.fromHeight(58),
          shape: const StadiumBorder(),
          backgroundColor: background,
          foregroundColor: foreground,
        ),
        onPressed: onTap,
        icon: icon == null ? null : Icon(icon),
        label: Text(label, style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w600)),
      );
}

class OutlinePill extends StatelessWidget {
  const OutlinePill({super.key, required this.label, required this.onTap});

  final String label;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) => OutlinedButton(
        style: OutlinedButton.styleFrom(
          minimumSize: const Size.fromHeight(56),
          shape: const StadiumBorder(),
          side: const BorderSide(color: C.navy, width: 2),
          foregroundColor: C.navy,
        ),
        onPressed: onTap,
        child: Text(label, style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w600)),
      );
}

class RoundIconButton extends StatelessWidget {
  const RoundIconButton({
    super.key,
    required this.icon,
    required this.tooltip,
    required this.background,
    required this.foreground,
    required this.onTap,
  });

  final IconData icon;
  final String tooltip;
  final Color background;
  final Color foreground;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) => IconButton(
        tooltip: tooltip,
        style: IconButton.styleFrom(
          fixedSize: const Size(48, 48),
          backgroundColor: background,
          foregroundColor: foreground,
        ),
        icon: Icon(icon),
        onPressed: onTap,
      );
}

/// Page title with a round back button.
class PageHeader extends StatelessWidget {
  const PageHeader(this.title, {super.key});

  final String title;

  @override
  Widget build(BuildContext context) => Row(
        children: [
          RoundIconButton(
            icon: Icons.chevron_left_rounded,
            tooltip: 'Back',
            background: Colors.white,
            foreground: C.navy,
            onTap: () => Navigator.maybePop(context),
          ),
          const SizedBox(width: 12),
          Expanded(child: Text(title, style: const TextStyle(fontSize: 26, fontWeight: FontWeight.w700))),
        ],
      );
}

class ChoiceCard<T> extends StatelessWidget {
  const ChoiceCard({
    super.key,
    required this.title,
    required this.options,
    required this.selected,
    required this.onChanged,
    this.note,
  });

  final String title;
  final Map<T, String> options;
  final T selected;
  final ValueChanged<T> onChanged;
  final String? note;

  @override
  Widget build(BuildContext context) => AppCard(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(title, style: cardTitle),
            const SizedBox(height: 12),
            Row(
              children: [
                for (final (i, option) in options.entries.indexed) ...[
                  if (i > 0) const SizedBox(width: 8),
                  Expanded(child: _chip(option.key, option.value)),
                ],
              ],
            ),
            if (note != null) ...[const SizedBox(height: 10), Text(note!, style: rowNote)],
          ],
        ),
      );

  Widget _chip(T value, String label) {
    final on = value == selected;
    return Semantics(
      selected: on,
      child: TextButton(
        style: TextButton.styleFrom(
          minimumSize: const Size.fromHeight(48),
          padding: EdgeInsets.zero,
          shape: const StadiumBorder(),
          backgroundColor: on ? C.yellow : C.ground,
          foregroundColor: C.navy,
        ),
        onPressed: () => onChanged(value),
        child: Text(label, style: TextStyle(fontSize: 15, fontWeight: on ? FontWeight.w600 : FontWeight.w500)),
      ),
    );
  }
}

/// A settings row: an optional tap on the text, and a switch, icon or label at the end.
class SettingRow extends StatelessWidget {
  const SettingRow({super.key, required this.title, required this.note, this.end, this.onTap, this.icon});

  final String title;
  final String note;
  final Widget? end;
  final VoidCallback? onTap;
  final IconData? icon;

  @override
  Widget build(BuildContext context) => InkWell(
        onTap: onTap,
        child: Padding(
          padding: const EdgeInsets.symmetric(vertical: 12),
          child: Row(
            children: [
              if (icon != null) ...[Icon(icon, color: C.navy), const SizedBox(width: 14)],
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [Text(title, style: rowTitle), if (note.isNotEmpty) Text(note, style: rowNote)],
                ),
              ),
              const SizedBox(width: 8),
              end ?? const Icon(Icons.chevron_right_rounded, color: C.muted),
            ],
          ),
        ),
      );
}

class AppSwitch extends StatelessWidget {
  const AppSwitch({super.key, required this.value, required this.onChanged});

  final bool value;
  final ValueChanged<bool>? onChanged;

  @override
  Widget build(BuildContext context) => Switch(
        value: value,
        onChanged: onChanged,
        thumbColor: const WidgetStatePropertyAll(Colors.white),
        trackOutlineColor: const WidgetStatePropertyAll(Colors.transparent),
        trackColor: WidgetStateProperty.resolveWith(
          (states) => states.contains(WidgetState.selected) ? C.navy : C.switchOff,
        ),
      );
}

const divider = Divider(height: 1, color: C.line);

// ---------------------------------------------------------------- Drawings

/// Umbrella in the rain. Drawn on a 342 x 290 area.
class UmbrellaPainter extends CustomPainter {
  const UmbrellaPainter({required this.canopy, required this.panel, required this.handle, required this.drops});

  final Color canopy;
  final Color panel;
  final Color handle;

  /// Null draws no rain.
  final Color? drops;

  @override
  void paint(Canvas canvas, Size size) {
    if (drops != null) {
      final drop = _stroke(drops!, 5);
      const starts = [
        Offset(40, 20), Offset(96, 6), Offset(160, 2), Offset(226, 6), //
        Offset(290, 14), Offset(326, 62), Offset(20, 96), Offset(36, 180),
        Offset(322, 170), Offset(60, 236), Offset(296, 236),
      ];
      for (final s in starts) {
        canvas.drawLine(s, s + const Offset(-10, 32), drop);
      }
    }

    final dome = Path()
      ..moveTo(51, 172)
      ..arcToPoint(const Offset(291, 172), radius: const Radius.circular(120));
    for (var x = 291.0; x > 51; x -= 40) {
      dome.quadraticBezierTo(x - 20, 148, x - 40, 172);
    }
    dome.close();
    canvas.drawPath(dome, Paint()..color = canopy);

    final middle = Path()
      ..moveTo(131, 172)
      ..quadraticBezierTo(131, 88, 171, 52)
      ..quadraticBezierTo(211, 88, 211, 172)
      ..quadraticBezierTo(191, 148, 171, 172)
      ..quadraticBezierTo(151, 148, 131, 172)
      ..close();
    canvas.drawPath(middle, Paint()..color = panel);

    final stick = Path()
      ..moveTo(171, 52)
      ..lineTo(171, 36)
      ..moveTo(171, 166)
      ..lineTo(171, 252)
      ..arcToPoint(const Offset(131, 252), radius: const Radius.circular(20));
    canvas.drawPath(stick, _stroke(handle, 8));
  }

  @override
  bool shouldRepaint(UmbrellaPainter old) =>
      old.canopy != canopy || old.panel != panel || old.handle != handle || old.drops != drops;
}

/// Yellow van on a rainy street. Drawn on a 390 x 470 area.
class StreetPainter extends CustomPainter {
  const StreetPainter();

  @override
  void paint(Canvas canvas, Size size) {
    Paint fill(Color c) => Paint()..color = c;

    // Sky, with a curved bottom edge.
    canvas.drawPath(
      Path()
        ..lineTo(390, 0)
        ..lineTo(390, 430)
        ..quadraticBezierTo(195, 490, 0, 430)
        ..close(),
      fill(C.navy),
    );

    // Buildings.
    for (final r in const [
      Rect.fromLTWH(0, 210, 74, 190),
      Rect.fromLTWH(84, 250, 62, 150),
      Rect.fromLTWH(236, 230, 66, 170),
      Rect.fromLTWH(312, 180, 78, 220),
    ]) {
      canvas.drawRect(r, fill(C.navyLight));
    }
    canvas.drawPath(
      Path()
        ..addPolygon(const [
          Offset(160, 400), Offset(160, 270), Offset(176, 246), //
          Offset(186, 214), Offset(196, 246), Offset(212, 270),
          Offset(212, 400),
        ], true),
      fill(C.navyLight),
    );

    // Lit windows.
    for (final o in const [
      Offset(16, 232), Offset(42, 266), Offset(100, 272), //
      Offset(254, 254), Offset(330, 206), Offset(358, 240),
    ]) {
      canvas.drawRRect(
        RRect.fromRectAndRadius(o & const Size(12, 16), const Radius.circular(2)),
        fill(const Color(0xBFFFC83D)),
      );
    }

    // Clouds.
    canvas.drawPath(
      Path()
        ..moveTo(66, 128)
        ..relativeArcToPoint(const Offset(6, -59), radius: const Radius.circular(30))
        ..relativeArcToPoint(const Offset(80, -8), radius: const Radius.circular(42))
        ..relativeArcToPoint(const Offset(24, 67), radius: const Radius.circular(34))
        ..close(),
      fill(C.cloud),
    );
    canvas.drawPath(
      Path()
        ..moveTo(248, 156)
        ..relativeArcToPoint(const Offset(4, -43), radius: const Radius.circular(22))
        ..relativeArcToPoint(const Offset(59, -6), radius: const Radius.circular(31))
        ..relativeArcToPoint(const Offset(18, 49), radius: const Radius.circular(25))
        ..close(),
      fill(C.cloudDark),
    );

    // Rain.
    final drop = _stroke(C.rain, 3);
    for (final o in const [
      Offset(84, 148), Offset(116, 150), Offset(150, 148), //
      Offset(66, 190), Offset(130, 196), Offset(264, 176),
      Offset(296, 178), Offset(326, 174), Offset(282, 216),
      Offset(344, 224), Offset(220, 150), Offset(206, 204),
      Offset(30, 158), Offset(366, 150),
    ]) {
      canvas.drawLine(o, o + const Offset(-7, 22), drop);
    }

    // Road.
    canvas.drawPath(
      Path()
        ..moveTo(0, 392)
        ..lineTo(390, 392)
        ..lineTo(390, 430)
        ..quadraticBezierTo(195, 490, 0, 430)
        ..close(),
      fill(C.night),
    );

    // Van body.
    canvas.drawPath(
      Path()
        ..moveTo(104, 390)
        ..lineTo(104, 300)
        ..quadraticBezierTo(106, 262, 146, 260)
        ..lineTo(226, 260)
        ..quadraticBezierTo(250, 262, 262, 300)
        ..lineTo(274, 336)
        ..quadraticBezierTo(292, 340, 294, 364)
        ..lineTo(294, 390)
        ..close(),
      fill(C.yellow),
    );
    final roof = Path()
      ..moveTo(98, 296)
      ..quadraticBezierTo(102, 250, 146, 248)
      ..lineTo(228, 248)
      ..quadraticBezierTo(252, 250, 262, 288)
      ..lineTo(264, 300)
      ..lineTo(100, 300)
      ..close();
    canvas.drawPath(roof, fill(C.navy));
    canvas.drawPath(roof, _stroke(C.yellow, 4));

    // Van windows, stripe, headlight and wheels.
    canvas.drawPath(
      Path()
        ..addPolygon(const [
          Offset(214, 306), Offset(254, 306), //
          Offset(264, 338), Offset(214, 338),
        ], true),
      fill(C.cloud),
    );
    canvas.drawRect(const Rect.fromLTWH(126, 306, 74, 46), fill(C.night));
    canvas.drawLine(const Offset(104, 362), const Offset(294, 362), _stroke(C.navy, 5));
    canvas.drawCircle(const Offset(286, 356), 7, fill(Colors.white));
    for (final o in const [Offset(140, 394), Offset(262, 394)]) {
      canvas.drawCircle(o, 21, fill(const Color(0xFF07131F)));
      canvas.drawCircle(o, 9, fill(C.cloudDark));
    }
  }

  @override
  bool shouldRepaint(StreetPainter old) => false;
}

Paint _stroke(Color color, double width) => Paint()
  ..color = color
  ..style = PaintingStyle.stroke
  ..strokeWidth = width
  ..strokeCap = StrokeCap.round;
