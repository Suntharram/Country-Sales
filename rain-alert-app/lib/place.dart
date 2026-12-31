import 'package:material_ui/material_ui.dart';

import 'design.dart';
import 'map.dart';
import 'phone.dart';

/// Chooses 'here', 'home' (From), 'work' (To) or 'via'. True when a place was saved.
Future<bool> choosePlace(BuildContext context, String id) async =>
    await Navigator.push<bool>(context, MaterialPageRoute(builder: (_) => PlaceScreen(id: id))) ?? false;

/// Type a name and tap the result, or use the phone's location, a recent place or a map.
class PlaceScreen extends StatefulWidget {
  const PlaceScreen({super.key, required this.id});

  final String id;

  @override
  State<PlaceScreen> createState() => _PlaceScreenState();
}

class _PlaceScreenState extends State<PlaceScreen> {
  final _search = TextEditingController();
  List<Map<String, dynamic>> _recent = [];
  List<Map<String, dynamic>>? _found;
  String _busy = '';

  static const _headings = {
    'home': 'From where?',
    'work': 'Where to?',
    'here': 'Your area',
    'via': 'Which place do you go through?',
  };

  @override
  void initState() {
    super.initState();
    Phone.state().then((s) {
      if (mounted) setState(() => _recent = ((s['recent'] ?? []) as List).cast<Map<String, dynamic>>());
    }, onError: (Object _) {});
  }

  @override
  void dispose() {
    _search.dispose();
    super.dispose();
  }

  Future<void> _try(String busy, Future<void> Function() work) async {
    if (_busy.isNotEmpty) return;
    FocusScope.of(context).unfocus();
    setState(() => _busy = busy);
    try {
      await work();
    } catch (e) {
      if (mounted) toast(context, errorText(e));
    }
    if (mounted) setState(() => _busy = '');
  }

  Future<void> _save(Map<String, dynamic> p) async {
    await Phone.savePlace(widget.id, p['name'], (p['lat'] as num).toDouble(), (p['lon'] as num).toDouble());
    if (mounted) Navigator.pop(context, true);
  }

  Future<void> _find() async {
    final q = _search.text.trim();
    if (q.isEmpty) return;
    await _try('Searching…', () async {
      final found = await Phone.search(q);
      if (!mounted) return;
      setState(() => _found = found);
      if (found.isEmpty) await _google(() => Phone.googlePick(q)); // Google knows more offices and shops
    });
  }

  /// Google Maps: tapping a place there chooses it.
  Future<void> _google(Future<Map<String, dynamic>?> Function() open) async {
    final place = await open();
    if (place == null || !mounted) return;
    if (place['other'] == true) return _map(null);
    place['unsure'] == true ? await _map(place) : await _save(place);
  }

  /// The small map; with a place whose exact spot is not sure, to check its pin.
  Future<void> _map(Map<String, dynamic>? place) async {
    final saved = await Navigator.push<bool>(
        context, MaterialPageRoute(builder: (_) => MapScreen(id: widget.id, place: place)));
    if (saved == true && mounted) Navigator.pop(context, true);
  }

  Future<void> _mine() => _try('Finding your location…', () async {
        final problem = await Phone.useLocation(widget.id);
        if (!mounted) return;
        problem == null ? Navigator.pop(context, true) : toast(context, problem);
      });

  @override
  Widget build(BuildContext context) {
    final found = _found;
    final q = _search.text.trim();
    return Scaffold(
      body: SafeArea(
        child: ListView(
          padding: const EdgeInsets.fromLTRB(16, 16, 16, 24),
          children: [
            PageHeader(_headings[widget.id]!),
            const SizedBox(height: 14),
            Material(
              color: Colors.white,
              borderRadius: BorderRadius.circular(28),
              child: TextField(
                controller: _search,
                autofocus: widget.id == 'work' || widget.id == 'via',
                textInputAction: TextInputAction.search,
                onSubmitted: (_) => _find(),
                style: const TextStyle(fontSize: 17),
                decoration: InputDecoration(
                  hintText: 'Office, shop, street or area',
                  border: InputBorder.none,
                  contentPadding: const EdgeInsets.symmetric(horizontal: 20, vertical: 16),
                  suffixIcon: IconButton(tooltip: 'Search', icon: const Icon(Icons.search_rounded), onPressed: _find),
                ),
              ),
            ),
            if (_busy.isNotEmpty)
              Padding(
                padding: const EdgeInsets.fromLTRB(20, 14, 20, 0),
                child: Row(
                  spacing: 12,
                  children: [
                    const SizedBox.square(dimension: 18, child: CircularProgressIndicator(strokeWidth: 2.5)),
                    Text(_busy, style: rowNote),
                  ],
                ),
              ),
            const SizedBox(height: 14),
            if (found != null && found.isNotEmpty) ...[
              _card([for (final p in found) _place(p, Icons.location_on_outlined)]),
              const SizedBox(height: 14),
            ],
            _card([
              if (widget.id == 'home' || widget.id == 'here')
                SettingRow(
                  icon: Icons.my_location_rounded,
                  title: 'My location',
                  note: 'Where your phone is now',
                  onTap: _mine,
                ),
              SettingRow(
                icon: Icons.travel_explore_rounded,
                title: found == null || q.isEmpty ? 'Search on Google Maps' : 'Not here? Search on Google Maps',
                note: 'Tap the place there to choose it',
                onTap: () => _try('Opening Google Maps…', () => _google(() => Phone.googlePick(_search.text.trim()))),
              ),
              SettingRow(
                icon: Icons.bookmark_border_rounded,
                title: 'My saved places',
                note: 'In your own Google Maps',
                onTap: () => _try('Opening Google Maps…', () => _google(() => Phone.googleTab(widget.id))),
              ),
              SettingRow(
                icon: Icons.push_pin_outlined,
                title: 'Put a pin on the map',
                note: 'For a place without a name',
                onTap: () => _map(null),
              ),
            ]),
            if (_recent.isNotEmpty && found == null) ...[
              const Padding(padding: EdgeInsets.fromLTRB(18, 20, 18, 8), child: Text('Recent places', style: cardTitle)),
              _card([for (final p in _recent) _place(p, Icons.history_rounded)]),
            ],
          ],
        ),
      ),
    );
  }

  Widget _card(List<Widget> rows) => AppCard(
        padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 4),
        child: Column(
          children: [
            for (final (i, r) in rows.indexed) ...[if (i > 0) divider, r],
          ],
        ),
      );

  Widget _place(Map<String, dynamic> p, IconData icon) => SettingRow(
        icon: icon,
        title: p['name'],
        note: p['area'] ?? '',
        onTap: () => _try('Saving…', () => _save(p)),
      );
}
