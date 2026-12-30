import 'package:material_ui/material_ui.dart';

import 'design.dart';
import 'logo.dart';
import 'map.dart';
import 'phone.dart';

class SettingsScreen extends StatefulWidget {
  const SettingsScreen({super.key});

  @override
  State<SettingsScreen> createState() => _SettingsScreenState();
}

class _SettingsScreenState extends State<SettingsScreen> with WidgetsBindingObserver {
  Map<String, dynamic>? _state;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    _load();
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  // Coming back from the phone's own settings pages.
  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) _load();
  }

  Future<void> _load() async => _show(await Phone.state());
  Future<void> _set(Map<String, Object> values) async => _show(await Phone.set(values));
  void _show(Map<String, dynamic> s) {
    if (mounted) setState(() => _state = s);
  }

  Future<void> _pickTime(Map<String, dynamic> s) async {
    final t = await showTimePicker(context: context, initialTime: TimeOfDay(hour: s['hour'], minute: s['minute']));
    if (t != null) await _set({'hour': t.hour, 'minute': t.minute});
  }

  Future<void> _place(String id) async {
    if (await choosePlace(context, id)) await _load();
  }

  Future<void> _testAlarm() async {
    await Phone.testAlarm();
    if (mounted) toast(context, 'Lock your phone now. The alert should come in 1 minute.');
  }

  @override
  Widget build(BuildContext context) {
    final s = _state;
    if (s == null) return const Scaffold();
    return Scaffold(
      body: SafeArea(
        child: ListView(
          padding: const EdgeInsets.fromLTRB(16, 16, 16, 24),
          children: [
            Column(
              spacing: 14,
              children: [
                const PageHeader('Alert settings'),
                _card([
                  SettingRow(
                    title: 'Daily alert',
                    note: 'Car or bike for today. Tap to change the time',
                    onTap: () => _pickTime(s),
                    end: Text(
                      TimeOfDay(hour: s['hour'], minute: s['minute']).format(context),
                      style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w700),
                    ),
                  ),
                ]),
                _card([
                  _check('Notifications', s['notifications'], 'On', 'Off. Tap to turn on', 'notifications'),
                  divider,
                  _check('Works while the phone sleeps', s['battery'], 'Allowed', 'Not allowed. Tap to allow', 'battery'),
                  divider,
                  SettingRow(
                    title: 'Autostart',
                    note: 'Turn it on for Rain alert on Xiaomi, Vivo, Oppo or Realme',
                    onTap: () => Phone.fix('autostart'),
                  ),
                  divider,
                  SettingRow(
                    title: 'Test the alarm in 1 minute',
                    note: 'Tap, lock the phone and wait',
                    onTap: _testAlarm,
                    end: const Icon(Icons.alarm_rounded, color: C.navy),
                  ),
                ]),
                _card([
                  _placeRow(s, 'home', 'Home'),
                  divider,
                  _placeRow(s, 'work', 'Work'),
                  divider,
                  _TravelHours(
                    from: s['from'],
                    until: s['until'],
                    onChanged: (from, until) => _set({'from': from, 'until': until}),
                  ),
                  divider,
                  _toggle('Cloudy means car', 'Thick cloud on the way may bring rain', 'cloudy_car', s['cloudy_car']),
                ]),
                ChoiceCard<int>(
                  title: 'Warn me before',
                  options: const {15: '15 min', 30: '30 min', 60: '1 hour'},
                  selected: s['lead'],
                  onChanged: (v) => _set({'lead': v}),
                ),
                ChoiceCard<String>(
                  title: 'Warn me for',
                  options: const {'Light': 'Any rain', 'Medium': 'Medium', 'Heavy': 'Heavy'},
                  selected: s['level'],
                  onChanged: (v) => _set({'level': v}),
                  note: 'The daily alert always tells you about any rain.',
                ),
                ChoiceCard<String>(
                  title: 'Alert language',
                  options: const {'ta': 'தமிழ்', 'en': 'English', 'both': 'Both'},
                  selected: s['language'],
                  onChanged: (v) => _set({'language': v}),
                ),
                _card([
                  _toggle('Speak the alert', 'Reads it aloud, even when locked', 'speak', s['speak']),
                  divider,
                  _toggle('Quiet at night', 'No sound for rain from 11 pm to 6 am', 'quiet', s['quiet']),
                ]),
                _card([
                  SettingRow(
                    title: 'AI setup',
                    note: s['hasKey'] ? 'AI is on' : 'Use your Google account to turn it on',
                    onTap: () async {
                      await Navigator.pushNamed(context, '/ai-setup');
                      await _load();
                    },
                  ),
                ]),
                Text('Rain alert ${s['version'] ?? ''}', style: rowNote),
                const Padding(
                  padding: EdgeInsets.symmetric(vertical: 10),
                  child: Column(spacing: 8, children: [UmbrellaLogo(size: 72), Text('Rain alert', style: rowTitle)]),
                ),
              ],
            ),
          ],
        ),
      ),
    );
  }

  Widget _card(List<Widget> rows) =>
      AppCard(padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 4), child: Column(children: rows));

  Widget _check(String title, bool ok, String good, String bad, String fix) => SettingRow(
        title: title,
        note: ok ? good : bad,
        onTap: ok ? null : () => Phone.fix(fix),
        end: Icon(ok ? Icons.check_circle_rounded : Icons.error_rounded,
            color: ok ? const Color(0xFF2E7D4F) : const Color(0xFFB3372F)),
      );

  Widget _toggle(String title, String note, String key, bool value) => MergeSemantics(
        child: SettingRow(
          title: title,
          note: note,
          end: AppSwitch(value: value, onChanged: (v) => _set({key: v})),
        ),
      );

  Widget _placeRow(Map<String, dynamic> s, String id, String name) {
    final area = s[id] as String;
    return SettingRow(
      title: name,
      note: area.isEmpty ? 'Tap to choose on the map' : area,
      onTap: () => _place(id),
      end: area.isEmpty ? null : AppSwitch(value: s['${id}_on'], onChanged: (v) => _set({'${id}_on': v})),
    );
  }
}

/// The hours in which Home, the road and Work must stay dry.
class _TravelHours extends StatefulWidget {
  const _TravelHours({required this.from, required this.until, required this.onChanged});

  final int from;
  final int until;
  final void Function(int from, int until) onChanged;

  @override
  State<_TravelHours> createState() => _TravelHoursState();
}

class _TravelHoursState extends State<_TravelHours> {
  late var _hours = RangeValues(widget.from.toDouble(), widget.until.toDouble());

  static String _clock(double h) => '${(h + 11) % 12 ~/ 1 + 1} ${h % 24 < 12 ? 'AM' : 'PM'}';

  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.only(top: 12),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            const Text('Travel hours', style: rowTitle),
            Text('Checks the trip from ${_clock(_hours.start)} to ${_clock(_hours.end)}', style: rowNote),
            RangeSlider(
              values: _hours,
              max: 24,
              divisions: 24,
              activeColor: C.navy,
              inactiveColor: C.line,
              labels: RangeLabels(_clock(_hours.start), _clock(_hours.end)),
              onChanged: (v) {
                if (v.end - v.start >= 1) setState(() => _hours = v);
              },
              onChangeEnd: (_) => widget.onChanged(_hours.start.round(), _hours.end.round()),
            ),
          ],
        ),
      );
}
