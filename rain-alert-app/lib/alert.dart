import 'package:material_ui/material_ui.dart';

import 'design.dart';
import 'logo.dart';
import 'phone.dart';

/// The last alert, full screen. Opens from the notification.
class AlertScreen extends StatefulWidget {
  const AlertScreen({super.key});

  @override
  State<AlertScreen> createState() => _AlertScreenState();
}

class _AlertScreenState extends State<AlertScreen> {
  Map<String, dynamic>? _alert;
  bool _snoozed = false;

  @override
  void initState() {
    super.initState();
    Phone.lastAlert().then((a) {
      if (mounted) setState(() => _alert = a ?? {'title': 'No alert yet', 'body': '', 'rain': false, 'time': ''});
    });
  }

  Future<void> _snooze() async {
    await Phone.snooze();
    if (mounted) setState(() => _snoozed = true);
  }

  @override
  Widget build(BuildContext context) {
    final alert = _alert;
    if (alert == null) return const Scaffold(backgroundColor: C.yellow);
    return Scaffold(
      backgroundColor: C.yellow,
      body: SafeArea(
        child: Padding(
          padding: const EdgeInsets.fromLTRB(24, 16, 24, 20),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Row(
                mainAxisAlignment: MainAxisAlignment.spaceBetween,
                children: [
                  const Row(spacing: 10, children: [UmbrellaLogo(size: 40), Text('Rain alert', style: rowTitle)]),
                  Text(alert['time'], style: rowTitle),
                ],
              ),
              const SizedBox(height: 14),
              Expanded(
                child: LayoutBuilder(
                  builder: (context, box) => SingleChildScrollView(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Center(
                          child: SizedBox(
                            height: (box.maxHeight * .55).clamp(120.0, 290.0),
                            child: FittedBox(
                              child: SizedBox(
                                width: 342,
                                height: 290,
                                child: CustomPaint(
                                  painter: UmbrellaPainter(
                                    canopy: C.navy,
                                    panel: const Color(0xFF2B5A86),
                                    handle: C.navy,
                                    drops: alert['rain'] == true ? C.navy : null,
                                  ),
                                ),
                              ),
                            ),
                          ),
                        ),
                        const SizedBox(height: 18),
                        Text(
                          // The picture already shows the weather, so drop the emoji in front.
                          (alert['title'] as String).replaceFirst(RegExp(r'^(🌧️|☀️)\s*'), ''),
                          style: const TextStyle(fontSize: 36, height: 1.25, fontWeight: FontWeight.w700),
                        ),
                        const SizedBox(height: 12),
                        Text(alert['body'],
                            style: const TextStyle(fontSize: 19, height: 1.4, fontWeight: FontWeight.w500)),
                      ],
                    ),
                  ),
                ),
              ),
              const SizedBox(height: 16),
              PillButton(
                label: 'OK, got it',
                background: C.navy,
                foreground: Colors.white,
                onTap: () {
                  Phone.stopSaying();
                  Navigator.maybePop(context);
                },
              ),
              const SizedBox(height: 12),
              OutlinePill(
                label: _snoozed ? 'Reminder set for 10 min' : 'Remind me in 10 min',
                onTap: _snoozed ? null : _snooze,
              ),
            ],
          ),
        ),
      ),
    );
  }
}
