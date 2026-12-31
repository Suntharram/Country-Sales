import 'dart:math';

import 'package:material_ui/material_ui.dart';

import 'design.dart';
import 'phone.dart';
import 'place.dart';
import 'road_map.dart';
import 'sun.dart';

typedef Json = Map<String, dynamic>;

class HomeScreen extends StatefulWidget {
  const HomeScreen({super.key});

  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> with WidgetsBindingObserver {
  Json? _state, _here, _home, _work, _roads;

  /// The weather on the chosen road.
  Json? get _trip => _roads == null ? null : (_roads!['routes'] as List)[_roads!['chosen'] as int];

  String? _error;
  bool _testing = false;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    Phone.askNotifications();
    _load();
    _follow();
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state != AppLifecycleState.resumed) return;
    _load();
    _follow();
  }

  Future<void> _follow() async {
    try {
      if (await Phone.followLocation() && mounted) _load();
    } catch (_) {} // the last known place stays
  }

  Future<void> _load() async {
    final state = await Phone.state();
    if (!mounted) return;
    setState(() => _state = state);
    try {
      final all = await Future.wait([
        Phone.forecast('here'),
        _other(() => Phone.forecast('home')),
        _other(() => Phone.forecast('work')),
        _other(Phone.trip),
      ]);
      if (!mounted) return;
      setState(() {
        _here = all[0];
        _home = all[1];
        _work = all[2];
        _roads = all[3];
        _error = null;
      });
    } catch (e) {
      if (mounted) setState(() => _error = errorText(e));
    }
  }

  Future<void> _takeRoad(int i) async {
    setState(() => _roads!['chosen'] = i);
    await Phone.set({'route': i}); // the alerts follow this road too
  }

  /// From, To and the trip must not hide the main forecast when they fail.
  Future<Json?> _other(Future<Json?> Function() load) async {
    try {
      return await load();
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

  Future<void> _setPlace(String id) async {
    if (!await choosePlace(context, id) || !mounted) return;
    if (id != 'here') setState(() => _roads = null); // the old road no longer fits
    _load();
  }

  Future<void> _swap() async {
    setState(() {
      final from = _home;
      _home = _work;
      _work = from;
      _state!.addAll({'home': _state!['work'], 'work': _state!['home']});
      _roads = null;
    });
    await Phone.swap();
    if (mounted) _load();
  }

  Future<void> _removeVia() async {
    setState(() => _roads = null);
    await Phone.removeVia();
    _load();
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
                  trip: _trip,
                  error: _error,
                  onPlace: () => _setPlace('here'),
                  onSettings: () => _open('/settings'),
                ),
                Padding(
                  padding: const EdgeInsets.fromLTRB(16, 18, 16, 0),
                  child: Column(
                    spacing: 14,
                    children: [
                      if (state != null)
                        _FromTo(
                          from: _placeRow('home', 'From', 'Choose the start', Icons.trip_origin_rounded, _home),
                          to: _placeRow('work', 'To', 'Search for a place', Icons.location_on_rounded, _work),
                          onSwap: state['home'] != '' && state['work'] != '' ? _swap : null,
                        ),
                      if (state != null && !(state['notifications'] && state['battery']))
                        _FixCard(notifications: state['notifications'], onDone: _load),
                      if (state != null)
                        _TripCard(
                          trip: _trip,
                          roads: _roads,
                          onRoad: _takeRoad,
                          onAdd: () => _setPlace('via'),
                          onRemove: _removeVia,
                          chosen: state['home'] != '' && state['work'] != '',
                        ),
                      _TalkCard(onTap: () => _open(state?['hasKey'] == true ? '/ai' : '/ai-setup')),
                      if (here != null) _NextCard(slots: here['next']),
                      if (here != null) _TodayCard(hours: here['hours']),
                      const Text(
                        'Weather data by Open-Meteo.com, with MET Norway as backup.\nMap and places © OpenStreetMap contributors.\nA forecast can miss a sudden shower.',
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

  Widget _placeRow(String id, String label, String hint, IconData icon, Json? forecast) {
    final area = (_state?[id] ?? '') as String;
    final rainy = forecast?['rain'] == true;
    final status = area.isEmpty
        ? ''
        : forecast == null
            ? ''
            : !rainy
                ? 'Dry today'
                : forecast['minutes'] == 0
                    ? 'Rain now'
                    : 'Rain at ${forecast['start']}';
    return _PlaceRow(
      icon: icon,
      label: label,
      place: area.isEmpty ? hint : area,
      status: status,
      chosen: area.isNotEmpty,
      rainy: rainy,
      onTap: () => _setPlace(id),
    );
  }
}

/// Where the trip starts and where it goes, with a button to turn it around.
class _FromTo extends StatelessWidget {
  const _FromTo({required this.from, required this.to, required this.onSwap});

  final Widget from;
  final Widget to;
  final VoidCallback? onSwap;

  @override
  Widget build(BuildContext context) => AppCard(
        padding: const EdgeInsets.fromLTRB(18, 6, 10, 6),
        child: Row(
          children: [
            Expanded(child: Column(children: [from, divider, to])),
            const SizedBox(width: 6),
            RoundIconButton(
              icon: Icons.swap_vert_rounded,
              tooltip: 'Swap From and To',
              background: C.ground,
              foreground: C.navy,
              onTap: onSwap,
            ),
          ],
        ),
      );
}

class _PlaceRow extends StatelessWidget {
  const _PlaceRow({
    required this.icon,
    required this.label,
    required this.place,
    required this.status,
    required this.chosen,
    required this.rainy,
    required this.onTap,
  });

  final IconData icon;
  final String label, place, status;
  final bool chosen, rainy;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) => InkWell(
        onTap: onTap,
        child: Padding(
          padding: const EdgeInsets.symmetric(vertical: 11),
          child: Row(
            children: [
              Icon(icon, color: C.navy, size: 22),
              const SizedBox(width: 12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text.rich(
                      TextSpan(text: label, children: [
                        if (status.isNotEmpty)
                          TextSpan(
                            text: '  $status',
                            style: rainy ? const TextStyle(fontWeight: FontWeight.w600, color: C.navy) : null,
                          ),
                      ]),
                      style: rowNote,
                    ),
                    Text(
                      place,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: TextStyle(
                          fontSize: 17, fontWeight: chosen ? FontWeight.w600 : FontWeight.w400, color: chosen ? C.navy : C.muted),
                    ),
                  ],
                ),
              ),
            ],
          ),
        ),
      );
}

class _HomeHeader extends StatelessWidget {
  const _HomeHeader({
    required this.place,
    required this.forecast,
    required this.trip,
    required this.error,
    required this.onPlace,
    required this.onSettings,
  });

  final String place;
  final Json? forecast;
  final Json? trip;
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

  /// The trip, once known, decides between car and bike. If it differs from the weather here, say why.
  String _advice(bool raining) {
    final line = forecast!['line'] as String;
    if (trip == null || trip!['tomorrow'] == true) return '$line ${forecast!['vehicle']}'.trim();
    final car = trip!['car'] == true;
    if (car && !raining) return '${trip!['state'] == 2 ? 'Rain' : 'Cloudy'} on your trip. Take your car.';
    if (!car && raining) return '$line Your trip looks dry. Take your bike.';
    return '$line ${trip!['vehicle']}'.trim();
  }

  @override
  Widget build(BuildContext context) {
    final top = MediaQuery.paddingOf(context).top;
    final (above, big, unit) = _headline;
    final raining = forecast?['rain'] == true;
    final today = trip?['tomorrow'] == true ? null : trip;
    final happy = !raining && today?['car'] != true;
    return AnimatedContainer(
      duration: const Duration(milliseconds: 1100),
      decoration: BoxDecoration(
        gradient: LinearGradient(
          begin: Alignment.topCenter,
          end: Alignment.bottomCenter,
          colors: happy
              ? const [Color(0xFF1D63D8), Color(0xFF3B8DF0)]
              : const [Color(0xFF26364D), Color(0xFF48607E)],
        ),
        borderRadius: const BorderRadius.vertical(bottom: Radius.circular(36)),
      ),
      child: Stack(
        children: [
          Positioned(
            right: 4,
            bottom: 14,
            width: 182,
            height: 182 * SunScene.size.height / SunScene.size.width,
            child: SunScene(happy: happy, raining: raining || today?['state'] == 2),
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
                                  style: TextStyle(fontSize: 14, color: Colors.white)),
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
                      background: const Color(0x33FFFFFF),
                      foreground: Colors.white,
                      onTap: onSettings,
                    ),
                  ],
                ),
                SizedBox(height: raining ? 74 : 118),
                Text(above, style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w500, color: Colors.white)),
                Text.rich(
                  TextSpan(
                    text: big,
                    style: TextStyle(
                      fontSize: big.length <= 3 ? 88 : 50,
                      height: big.length <= 3 ? 1.05 : 1.3,
                      fontWeight: FontWeight.w700,
                      letterSpacing: big.length <= 3 ? -3 : -1,
                      color: Colors.white,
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
                  width: 172,
                  child: Text(
                    forecast == null ? error ?? '' : _advice(raining),
                    style: const TextStyle(fontSize: 16, height: 1.4, fontWeight: FontWeight.w600, color: Colors.white),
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

/// The whole way, with the car or bike decision.
class _TripCard extends StatelessWidget {
  const _TripCard({
    required this.trip,
    required this.roads,
    required this.onRoad,
    required this.onAdd,
    required this.onRemove,
    required this.chosen,
  });

  final Json? trip;
  final Json? roads;
  final void Function(int) onRoad;
  final VoidCallback onAdd;
  final VoidCallback onRemove;
  final bool chosen;

  static const _looks = [
    (Icons.wb_sunny_rounded, C.amber, 'Dry'),
    (Icons.cloud_rounded, C.cloudDark, 'Cloudy'),
    (Icons.water_drop_rounded, C.blue, 'Wet'),
  ];

  @override
  Widget build(BuildContext context) {
    final t = trip;
    final ends = t?['stops'] as List?;
    // The road between equal places makes no sense, and is most likely a mistake.
    final same = ends != null &&
        ((ends.first['lat'] as num) - (ends.last['lat'] as num)).abs() < .001 &&
        ((ends.first['lon'] as num) - (ends.last['lon'] as num)).abs() < .001;
    if (t == null || same) {
      return AppCard(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            const Text('Car or bike?', style: cardTitle),
            const SizedBox(height: 4),
            Text(
              same
                  ? 'From and To are the same place. Tap one of them above and choose it again.'
                  : chosen
                  ? 'Checking the road between them…'
                  : 'Choose From and To above. The whole way is then checked, to tell you car or bike.',
              style: rowNote,
            ),
          ],
        ),
      );
    }
    final car = t['car'] == true;
    final stops = t['stops'] as List;
    return AppCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            spacing: 14,
            children: [
              CircleAvatar(
                radius: 28,
                backgroundColor: car ? C.navy : C.yellow,
                foregroundColor: car ? C.yellow : C.navy,
                child: Icon(car ? Icons.directions_car_rounded : Icons.two_wheeler_rounded, size: 32),
              ),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      '${car ? 'Take your car' : 'Take your bike'}${t['tomorrow'] == true ? ' tomorrow' : ''}',
                      style: const TextStyle(fontSize: 21, fontWeight: FontWeight.w700),
                    ),
                    Text(
                      switch (t['state']) {
                        2 => 'Rain is likely on your trip',
                        1 => car ? 'It is cloudy, so it may rain' : 'Some cloud, no rain expected',
                        _ => 'Dry all the way',
                      },
                      style: rowNote,
                    ),
                  ],
                ),
              ),
            ],
          ),
          const SizedBox(height: 14),
          RoadMap(routes: roads!['routes'], chosen: roads!['chosen']),
          const SizedBox(height: 14),
          const Text('Which road do you take?', style: rowTitle),
          const SizedBox(height: 8),
          for (final (i, r) in (roads!['routes'] as List).indexed) _road(i, r),
          TextButton.icon(
            onPressed: onAdd,
            style: TextButton.styleFrom(foregroundColor: C.navy),
            icon: const Icon(Icons.add_rounded),
            label: const Text('I go through another place', style: TextStyle(fontSize: 15)),
          ),
          const SizedBox(height: 4),
          for (final (i, s) in stops.indexed) _stop(s, i == 0, i == stops.length - 1),
          const SizedBox(height: 10),
          const OutlinePill(label: 'Live traffic in Google Maps', onTap: Phone.directions),
        ],
      ),
    );
  }

  Widget _road(int i, dynamic r) {
    final on = i == roads!['chosen'];
    final (icon, color, word) = _looks[r['state'] as int];
    final minutes = r['minutes'] as int;
    final via = r['via'] as String;
    return Padding(
      padding: const EdgeInsets.only(bottom: 8),
      child: Material(
        color: on ? C.yellow : C.ground,
        borderRadius: BorderRadius.circular(18),
        child: InkWell(
          borderRadius: BorderRadius.circular(18),
          onTap: on ? null : () => onRoad(i),
          child: Semantics(
            selected: on,
            child: Padding(
              padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
              child: Row(
                children: [
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(via.isEmpty ? 'Road ${i + 1}' : 'Via $via', style: rowTitle),
                        Text(
                          '${minutes > 0 ? 'About $minutes min, ' : ''}${r['km']} km${i == 0 ? ' (quickest)' : ''}',
                          style: TextStyle(fontSize: 14, color: on ? C.navy : C.muted),
                        ),
                      ],
                    ),
                  ),
                  Icon(icon, size: 22, color: on && r['state'] == 0 ? C.navy : (on ? C.navyLight : color)),
                  const SizedBox(width: 6),
                  Text(word, style: const TextStyle(fontSize: 14, fontWeight: FontWeight.w600)),
                  if (r['mine'] == true)
                    IconButton(tooltip: 'Remove this road', onPressed: onRemove, icon: const Icon(Icons.close_rounded, size: 20)),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }

  Widget _stop(dynamic s, bool first, bool last) {
    final (icon, color, word) = _looks[s['state'] as int];
    final name = s['name'] as String;
    final chance = s['chance'] as int;
    final title = name.isEmpty ? 'On the way, ${s['km']} km' : name;
    return IntrinsicHeight(
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          SizedBox(
            width: 28,
            child: Stack(
              alignment: Alignment.center,
              children: [
                Positioned(
                  top: first ? 18 : 0,
                  bottom: last ? 18 : 0,
                  child: Container(width: 3, color: C.line),
                ),
                Container(color: Colors.white, padding: const EdgeInsets.symmetric(vertical: 2), child: Icon(icon, color: color, size: 24)),
              ],
            ),
          ),
          const SizedBox(width: 12),
          Expanded(
            child: Padding(
              padding: const EdgeInsets.symmetric(vertical: 8),
              child: Align(
                alignment: Alignment.centerLeft,
                child: Text(title, style: first || last ? rowTitle : const TextStyle(fontSize: 15)),
              ),
            ),
          ),
          Center(
            child: Text(
              s['state'] == 0 ? word : '$word ${s['time']}${s['state'] == 2 && chance >= 0 ? ', $chance%' : ''}',
              style: TextStyle(fontSize: 14, fontWeight: s['state'] == 0 ? FontWeight.w400 : FontWeight.w600, color: s['state'] == 0 ? C.muted : C.navy),
            ),
          ),
        ],
      ),
    );
  }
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

  /// Half an hour in each box, with a wide-awake sun.
  Widget _sunny() => AppCard(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            const Row(
              mainAxisAlignment: MainAxisAlignment.spaceBetween,
              children: [
                Text('Next 3 hours', style: cardTitle),
                Text('No rain', style: TextStyle(fontSize: 14, color: C.muted)),
              ],
            ),
            const SizedBox(height: 12),
            GridView.count(
              crossAxisCount: 3,
              shrinkWrap: true,
              padding: EdgeInsets.zero,
              physics: const NeverScrollableScrollPhysics(),
              mainAxisSpacing: 8,
              crossAxisSpacing: 8,
              childAspectRatio: 1.05,
              children: [
                for (var i = 0; i < slots.length; i += 2)
                  Container(
                    decoration: BoxDecoration(color: const Color(0xFFFFF4D6), borderRadius: BorderRadius.circular(18)),
                    padding: const EdgeInsets.all(6),
                    child: FittedBox(
                      fit: BoxFit.scaleDown,
                      child: Column(
                        spacing: 4,
                        children: [
                          SunFace(size: 56, shift: i * .13 % 1),
                          Text(slots[i]['time'], style: const TextStyle(fontSize: 14, fontWeight: FontWeight.w600)),
                        ],
                      ),
                    ),
                  ),
              ],
            ),
          ],
        ),
      );

  @override
  Widget build(BuildContext context) => slots.every((s) => (s['mm'] as num) < .05) ? _sunny() : _chart();

  Widget _chart() => AppCard(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            const Row(
              mainAxisAlignment: MainAxisAlignment.spaceBetween,
              children: [
                Text('Next 3 hours', style: cardTitle),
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
                      child: (s['mm'] as num) < .05
                          ? const Center(child: SunFace(size: 24))
                          : Container(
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
                for (var i = 0; i < slots.length; i += 4)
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
