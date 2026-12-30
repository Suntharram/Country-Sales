import 'dart:math';

import 'package:material_ui/material_ui.dart';

import 'design.dart';
import 'phone.dart';
import 'welcome.dart';

typedef Json = Map<String, dynamic>;

class HomeScreen extends StatefulWidget {
  const HomeScreen({super.key});

  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> with WidgetsBindingObserver {
  Json? _state, _here, _home, _work;
  String? _error;
  bool _testing = false;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    Phone.askNotifications();
    _load();
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) _load();
  }

  Future<void> _load() async {
    final state = await Phone.state();
    if (!mounted) return;
    setState(() => _state = state);
    try {
      final all = await Future.wait([Phone.forecast('here'), _other('home'), _other('work')]);
      if (!mounted) return;
      setState(() {
        _here = all[0];
        _home = all[1];
        _work = all[2];
        _error = null;
      });
    } catch (e) {
      if (mounted) setState(() => _error = errorText(e));
    }
  }

  /// Home and Work must not hide the main forecast when they fail.
  Future<Json?> _other(String id) async {
    try {
      return await Phone.forecast(id);
    } catch (_) {
      return null;
    }
  }

  Future<void> _open(String route) async {
    await Navigator.pushNamed(context, route);
    if (mounted) _load();
  }

  Future<void> _test() async {
    setState(() => _testing = true);
    final ok = await Phone.test();
    if (!mounted) return;
    setState(() => _testing = false);
    ok ? _open('/alert') : toast(context, 'Could not load the forecast. Check your internet.');
  }

  Future<void> _setPlace(String id, String title) async {
    if (await choosePlace(context, id, title) && mounted) _load();
  }

  @override
  Widget build(BuildContext context) {
    final state = _state, here = _here;
    return Scaffold(
      body: Stack(
        children: [
          RefreshIndicator(
            onRefresh: _load,
            child: ListView(
              padding: const EdgeInsets.only(bottom: 120),
              children: [
                _HomeHeader(
                  place: here?['place'] ?? state?['here'] ?? '',
                  forecast: here,
                  error: _error,
                  onPlace: () => _setPlace('here', 'Your area'),
                  onSettings: () => _open('/settings'),
                ),
                Padding(
                  padding: const EdgeInsets.fromLTRB(16, 18, 16, 0),
                  child: Column(
                    spacing: 14,
                    children: [
                      if (state != null && !(state['notifications'] && state['battery']))
                        _FixCard(notifications: state['notifications'], onDone: _load),
                      _TalkCard(onTap: () => _open(state?['hasKey'] == true ? '/ai' : '/ai-setup')),
                      if (here != null) _NextCard(slots: here['next']),
                      if (here != null) _TodayCard(hours: here['hours']),
                      AppCard(
                        padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 6),
                        child: Column(
                          children: [
                            _placeRow('home', 'Home', Icons.home_outlined, _home),
                            divider,
                            _placeRow('work', 'Work', Icons.work_outline_rounded, _work),
                          ],
                        ),
                      ),
                      const Text(
                        'Weather data by Open-Meteo.com, with MET Norway as backup.\nA forecast can miss a sudden shower.',
                        textAlign: TextAlign.center,
                        style: TextStyle(fontSize: 13, color: C.muted),
                      ),
                    ],
                  ),
                ),
              ],
            ),
          ),
          Align(
            alignment: Alignment.bottomCenter,
            child: SafeArea(
              minimum: const EdgeInsets.only(bottom: 20),
              child: _BottomPill(testing: _testing, onTest: _test, onSettings: () => _open('/settings')),
            ),
          ),
        ],
      ),
    );
  }

  Widget _placeRow(String id, String name, IconData icon, Json? forecast) {
    final area = (_state?[id] ?? '') as String;
    final rainy = forecast?['rain'] == true;
    final status = area.isEmpty
        ? 'Add'
        : forecast == null
            ? '…'
            : !rainy
                ? 'Dry today'
                : forecast['minutes'] == 0
                    ? 'Rain now'
                    : 'Rain at ${forecast['start']}';
    return SettingRow(
      icon: icon,
      title: name,
      note: area.isEmpty ? 'Tap to choose the area' : area,
      onTap: () => _setPlace(id, '$name area'),
      end: Text(
        status,
        style: TextStyle(
          fontSize: 15,
          fontWeight: rainy ? FontWeight.w600 : FontWeight.w400,
          color: rainy ? C.navy : C.muted,
        ),
      ),
    );
  }
}

class _HomeHeader extends StatelessWidget {
  const _HomeHeader({
    required this.place,
    required this.forecast,
    required this.error,
    required this.onPlace,
    required this.onSettings,
  });

  final String place;
  final Json? forecast;
  final String? error;
  final VoidCallback onPlace;
  final VoidCallback onSettings;

  /// Small line above, big text, and unit.
  (String, String, String) get _headline {
    final f = forecast;
    if (f == null) return error == null ? ('Checking the sky', '…', '') : ('No forecast yet', 'Offline', '');
    final minutes = f['minutes'] as int;
    if (f['rain'] != true) return ('Rest of today', 'No rain', '');
    if (minutes == 0) return ('Rain expected', 'Now', '');
    if (minutes <= 120) return ('Rain starts in', '$minutes', 'min');
    return ('Rain starts at about', f['start'], '');
  }

  @override
  Widget build(BuildContext context) {
    final top = MediaQuery.paddingOf(context).top;
    final (above, big, unit) = _headline;
    final raining = forecast?['rain'] == true;
    return Container(
      decoration: const BoxDecoration(
        color: C.navy,
        borderRadius: BorderRadius.vertical(bottom: Radius.circular(36)),
      ),
      child: Stack(
        children: [
          Positioned(
            right: 12,
            bottom: 26,
            width: 176,
            height: 176,
            child: FittedBox(
              child: SizedBox(
                width: 342,
                height: 290,
                child: CustomPaint(
                  painter: UmbrellaPainter(
                    canopy: C.yellow,
                    panel: C.amber,
                    handle: C.cloud,
                    drops: raining ? const Color(0xFF3E6B92) : null,
                  ),
                ),
              ),
            ),
          ),
          Padding(
            padding: EdgeInsets.fromLTRB(24, top + 16, 16, 34),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Row(
                  children: [
                    Expanded(
                      child: Semantics(
                        button: true,
                        child: GestureDetector(
                          behavior: HitTestBehavior.opaque,
                          onTap: onPlace,
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              const Text('Your location (tap to change)',
                                  style: TextStyle(fontSize: 14, color: Color(0xFFB9CDDE))),
                              Text(
                                place,
                                maxLines: 1,
                                overflow: TextOverflow.ellipsis,
                                style: const TextStyle(
                                    fontSize: 19, fontWeight: FontWeight.w600, color: Colors.white),
                              ),
                            ],
                          ),
                        ),
                      ),
                    ),
                    RoundIconButton(
                      icon: Icons.notifications_none_rounded,
                      tooltip: 'Alert settings',
                      background: C.navyLight,
                      foreground: Colors.white,
                      onTap: onSettings,
                    ),
                  ],
                ),
                const SizedBox(height: 34),
                Text(above, style: const TextStyle(fontSize: 18, color: C.cloud)),
                Text.rich(
                  TextSpan(
                    text: big,
                    style: TextStyle(
                      fontSize: big.length <= 3 ? 88 : 50,
                      height: big.length <= 3 ? 1.05 : 1.3,
                      fontWeight: FontWeight.w700,
                      letterSpacing: big.length <= 3 ? -3 : -1,
                      color: C.yellow,
                    ),
                    children: [
                      if (unit.isNotEmpty)
                        TextSpan(
                          text: '  $unit',
                          style: const TextStyle(
                              fontSize: 24, fontWeight: FontWeight.w600, letterSpacing: 0, color: Colors.white),
                        ),
                    ],
                  ),
                ),
                const SizedBox(height: 4),
                SizedBox(
                  width: 180,
                  child: Text(
                    forecast?['summary'] ?? error ?? '',
                    style: const TextStyle(fontSize: 16, height: 1.4, color: C.cloud),
                  ),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

/// Shown until the phone lets alerts through.
class _FixCard extends StatelessWidget {
  const _FixCard({required this.notifications, required this.onDone});

  final bool notifications;
  final VoidCallback onDone;

  @override
  Widget build(BuildContext context) => AppCard(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(notifications ? 'Your phone may stop the alerts' : 'Notifications are turned off', style: cardTitle),
            const SizedBox(height: 4),
            Text(
              notifications
                  ? 'Let Rain alert work while the phone sleeps, so the alert comes on time.'
                  : 'No alert can reach you until you turn them on.',
              style: rowNote,
            ),
            const SizedBox(height: 12),
            PillButton(
              label: 'Fix now',
              background: C.yellow,
              foreground: C.navy,
              onTap: () => Phone.fix(notifications ? 'battery' : 'notifications'),
            ),
          ],
        ),
      );
}

class _TalkCard extends StatelessWidget {
  const _TalkCard({required this.onTap});

  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) => AppCard(
        padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 4),
        child: SettingRow(
          title: 'Talk to the AI',
          note: '"Can I take my bike at 5 pm?"',
          onTap: onTap,
          end: const CircleAvatar(
            radius: 26,
            backgroundColor: C.yellow,
            foregroundColor: C.navy,
            child: Icon(Icons.mic_none_rounded, size: 28),
          ),
        ),
      );
}

class _NextCard extends StatelessWidget {
  const _NextCard({required this.slots});

  final List<dynamic> slots;

  /// 2 mm in 15 minutes is heavy rain and fills the chart; the root keeps light rain visible.
  static double _strength(num mm) => max(.04, min(1, sqrt(mm / 2)));

  static Color _color(double v) => v > .55 ? C.navy : (v > .09 ? C.blue : const Color(0xFFD5E0E9));

  @override
  Widget build(BuildContext context) => AppCard(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            const Row(
              mainAxisAlignment: MainAxisAlignment.spaceBetween,
              children: [
                Text('Next 2 hours', style: cardTitle),
                Text('Rain strength', style: TextStyle(fontSize: 14, color: C.muted)),
              ],
            ),
            const SizedBox(height: 12),
            SizedBox(
              height: 84,
              child: Row(
                crossAxisAlignment: CrossAxisAlignment.end,
                children: [
                  for (final s in slots)
                    Expanded(
                      child: Container(
                        height: 84 * _strength(s['mm']),
                        margin: const EdgeInsets.symmetric(horizontal: 3),
                        decoration: BoxDecoration(
                          color: _color(_strength(s['mm'])),
                          borderRadius: BorderRadius.circular(6),
                        ),
                      ),
                    ),
                ],
              ),
            ),
            const SizedBox(height: 8),
            Row(
              children: [
                for (var i = 0; i < slots.length; i += 2)
                  Expanded(
                    child: Text(slots[i]['time'], style: const TextStyle(fontSize: 13, color: C.muted)),
                  ),
              ],
            ),
          ],
        ),
      );
}

class _TodayCard extends StatelessWidget {
  const _TodayCard({required this.hours});

  final List<dynamic> hours;

  @override
  Widget build(BuildContext context) => AppCard(
        padding: const EdgeInsets.symmetric(vertical: 18),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            const Padding(
              padding: EdgeInsets.symmetric(horizontal: 18),
              child: Text('Rest of today', style: cardTitle),
            ),
            const SizedBox(height: 12),
            SingleChildScrollView(
              scrollDirection: Axis.horizontal,
              padding: const EdgeInsets.symmetric(horizontal: 14),
              child: Row(children: [for (final h in hours) _hour(h)]),
            ),
          ],
        ),
      );

  Widget _hour(dynamic h) {
    final rainy = h['rainy'] as bool;
    final chance = h['chance'] as int;
    final ink = rainy ? Colors.white : C.navy;
    return Container(
      width: 72,
      margin: const EdgeInsets.symmetric(horizontal: 4),
      padding: const EdgeInsets.symmetric(vertical: 12),
      decoration: BoxDecoration(color: rainy ? C.navy : C.ground, borderRadius: BorderRadius.circular(20)),
      child: Column(
        spacing: 6,
        children: [
          Text(h['time'], style: TextStyle(fontSize: 14, color: ink)),
          Icon(rainy ? Icons.umbrella_rounded : Icons.cloud_outlined, color: rainy ? C.yellow : C.blue),
          Text(
            chance < 0 ? '${(h['mm'] as num).toStringAsFixed(1)} mm' : '$chance%',
            style: TextStyle(fontSize: 15, fontWeight: FontWeight.w600, color: ink),
          ),
        ],
      ),
    );
  }
}

class _BottomPill extends StatelessWidget {
  const _BottomPill({required this.testing, required this.onTest, required this.onSettings});

  final bool testing;
  final VoidCallback onTest;
  final VoidCallback onSettings;

  @override
  Widget build(BuildContext context) {
    Widget item(String label, VoidCallback? onTap, {bool active = false}) => TextButton(
          style: TextButton.styleFrom(
            minimumSize: const Size(0, 48),
            padding: const EdgeInsets.symmetric(horizontal: 18),
            shape: const StadiumBorder(),
            backgroundColor: active ? C.yellow : Colors.transparent,
            foregroundColor: active ? C.navy : Colors.white,
            disabledForegroundColor: C.cloudDark,
          ),
          onPressed: onTap,
          child: Text(label, style: TextStyle(fontSize: 15, fontWeight: active ? FontWeight.w600 : FontWeight.w500)),
        );

    return Container(
      padding: const EdgeInsets.all(6),
      decoration: BoxDecoration(color: C.navy, borderRadius: BorderRadius.circular(34)),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        spacing: 4,
        children: [
          item('Home', () {}, active: true),
          item(testing ? 'Sending…' : 'Test alert', testing ? null : onTest),
          item('Settings', onSettings),
        ],
      ),
    );
  }
}
