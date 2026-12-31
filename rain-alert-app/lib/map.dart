import 'package:flutter_map/flutter_map.dart';
import 'package:latlong2/latlong.dart';
import 'package:material_ui/material_ui.dart';

import 'design.dart';
import 'phone.dart';

const _titles = {'home': 'Home', 'work': 'Work', 'here': 'My area', 'via': 'Way to work'};

/// Chooses 'here', 'home', 'work' or 'via' on Google Maps. True when a place was saved.
Future<bool> choosePlace(BuildContext context, String id) async {
  _MapScreenState._lastId = id == 'via' ? 'work' : id; // where a place shared from Google Maps should go
  final mine = await askTwo(context, 'My Google Maps', 'Quick search without account');
  if (mine == null || !context.mounted) return false;
  Map<String, dynamic>? place;
  try {
    place = mine ? await Phone.googleTab(id) : await Phone.googlePick('');
    if (place == null || !context.mounted) return false;
    if (place['other'] != true && place['unsure'] != true) {
      await Phone.savePlace(id, place['name'], (place['lat'] as num).toDouble(), (place['lon'] as num).toDouble());
      if (context.mounted) toast(context, '${_titles[id]} saved${place['name'] == '' ? '' : ': ${place['name']}'}');
      return true;
    }
  } catch (e) {
    if (context.mounted) toast(context, errorText(e));
  }
  if (!context.mounted) return false;
  // Not sure of the exact spot: let the person check the pin.
  final check = place?['unsure'] == true ? place : null;
  return await Navigator.push<bool>(context, MaterialPageRoute(builder: (_) => MapScreen(id: id, place: check))) ?? false;
}

/// Two choices from the bottom of the screen: true for the first, false for the second, null for neither.
Future<bool?> askTwo(BuildContext context, String first, String second) => showModalBottomSheet<bool>(
      context: context,
      showDragHandle: true,
      backgroundColor: Colors.white,
      builder: (context) => SafeArea(
        child: Padding(
          padding: const EdgeInsets.fromLTRB(20, 0, 20, 20),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            spacing: 12,
            children: [
              PillButton(
                label: first,
                background: C.yellow,
                foreground: C.navy,
                onTap: () => Navigator.pop(context, true),
              ),
              OutlinePill(label: second, onTap: () => Navigator.pop(context, false)),
            ],
          ),
        ),
      ),
    );

/// Search, move the map under the pin, or tap a place on Google Maps.
class MapScreen extends StatefulWidget {
  const MapScreen({super.key, this.id, this.place, this.shared = false});

  final String? id;

  /// A place to start from, whose pin should be checked.
  final Map<String, dynamic>? place;

  /// Opened by sharing a place from Google Maps.
  final bool shared;

  @override
  State<MapScreen> createState() => _MapScreenState();
}

class _MapScreenState extends State<MapScreen> {
  final _map = MapController();
  final _search = TextEditingController();
  static String _lastId = 'home'; // so a place shared back from Google Maps lands where it was wanted

  late String _id = widget.id ?? _lastId;
  LatLng? _start;
  String _name = '';
  List<Map<String, dynamic>> _found = [];
  bool _busy = false;
  bool _ready = false;

  @override
  void initState() {
    super.initState();
    _open();
  }

  @override
  void dispose() {
    _map.dispose();
    _search.dispose();
    super.dispose();
  }

  Future<void> _open() async {
    final s = await Phone.state();
    if (!mounted) return;
    final from = s['${_id}_lat'] != null ? _id : 'here';
    setState(() {
      _start = LatLng((s['${from}_lat'] as num).toDouble(), (s['${from}_lon'] as num).toDouble());
      if (from == _id) _name = s[_id];
    });
    if (widget.place != null) {
      _show(widget.place!);
      toast(context, 'Check that the pin is on your place');
    }
    if (!widget.shared) return;
    await _try(() async {
      final place = await Phone.shared();
      if (!mounted) return;
      place == null ? toast(context, 'Could not read that place. Search for it here.') : _show(place);
    });
  }

  Future<void> _try(Future<void> Function() work) async {
    setState(() => _busy = true);
    try {
      await work();
    } catch (e) {
      if (mounted) toast(context, errorText(e));
    }
    if (mounted) setState(() => _busy = false);
  }

  void _show(Map<String, dynamic> place) {
    final at = LatLng((place['lat'] as num).toDouble(), (place['lon'] as num).toDouble());
    setState(() {
      _found = [];
      _name = place['name'];
      _start = at;
    });
    if (_ready) _map.move(at, 16);
    FocusScope.of(context).unfocus();
  }

  Future<void> _find() async {
    final q = _search.text.trim();
    if (q.isEmpty) return;
    FocusScope.of(context).unfocus();
    await _try(() async {
      final found = await Phone.search(q);
      if (!mounted) return;
      setState(() => _found = found);
      if (found.isEmpty) await _pick(); // Google knows more offices and shops
    });
  }

  /// Google Maps inside the app: tapping a place there puts the pin on it.
  Future<void> _pick() async {
    final place = await Phone.googlePick(_search.text.trim());
    if (mounted && place != null && place['other'] != true) _show(place);
  }

  Future<void> _locate() => _try(() async {
        final at = await Phone.whereAmI();
        if (!mounted) return;
        at == null
            ? toast(context, 'Location not found. Allow it for Rain alert and turn it on.')
            : _show({'name': '', 'lat': at[0], 'lon': at[1]});
      });

  Future<void> _save() => _try(() async {
        final at = _map.camera.center;
        await Phone.savePlace(_id, _name, at.latitude, at.longitude);
        if (!mounted) return;
        // Opened from a share there may be nothing useful underneath, so go to a fresh home screen.
        widget.shared
            ? Navigator.pushNamedAndRemoveUntil(context, '/home', (_) => false)
            : Navigator.pop(context, true);
      });

  Future<void> _google() async {
    final go = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('Your saved places'),
        content: const Text(
          '1. Google Maps opens with your own account.\n'
          '2. Tap Saved and open your place.\n'
          '3. Tap Share, then choose Rain alert.\n\n'
          'The place then appears on this map.',
          style: TextStyle(fontSize: 16, height: 1.5),
        ),
        actions: [
          TextButton(onPressed: () => Navigator.pop(context), child: const Text('Cancel')),
          FilledButton(onPressed: () => Navigator.pop(context, true), child: const Text('Open Google Maps')),
        ],
      ),
    );
    if (go == true) await Phone.openGoogleMaps(_search.text.trim());
  }

  @override
  Widget build(BuildContext context) {
    final start = _start;
    return Scaffold(
      resizeToAvoidBottomInset: false,
      body: Stack(
        children: [
          if (start != null) _mapView(start),
          const IgnorePointer(
            child: Center(
              child: Padding(
                padding: EdgeInsets.only(bottom: 48), // the tip of the pin is the exact spot
                child: Icon(Icons.location_on_rounded, size: 52, color: Color(0xFFB3372F)),
              ),
            ),
          ),
          SafeArea(
            child: Padding(
              padding: const EdgeInsets.all(12),
              child: Column(
                children: [
                  _searchBar(),
                  if (_found.isNotEmpty) Flexible(child: _results()),
                  const Spacer(),
                  Align(
                    alignment: Alignment.centerRight,
                    child: RoundIconButton(
                      icon: Icons.my_location_rounded,
                      tooltip: 'My location',
                      background: Colors.white,
                      foreground: C.navy,
                      onTap: _locate,
                    ),
                  ),
                  const SizedBox(height: 10),
                  _saveCard(),
                ],
              ),
            ),
          ),
        ],
      ),
    );
  }

  Widget _mapView(LatLng start) => FlutterMap(
        mapController: _map,
        options: MapOptions(
          initialCenter: start,
          initialZoom: 14,
          minZoom: 4,
          maxZoom: 19,
          interactionOptions: const InteractionOptions(flags: InteractiveFlag.all & ~InteractiveFlag.rotate),
          onMapReady: () {
            _ready = true;
            if (_start != start) _map.move(_start!, 16);
          },
          // Once moved by hand, the old name no longer fits.
          onPositionChanged: (_, byHand) {
            if (byHand && _name.isNotEmpty) setState(() => _name = '');
          },
        ),
        children: [
          TileLayer(
            urlTemplate: 'https://tile.openstreetmap.org/{z}/{x}/{y}.png',
            userAgentPackageName: 'com.rainalert.app',
          ),
        ],
      );

  Widget _searchBar() => Row(
        children: [
          RoundIconButton(
            icon: Icons.chevron_left_rounded,
            tooltip: 'Back',
            background: Colors.white,
            foreground: C.navy,
            onTap: () => Navigator.maybePop(context),
          ),
          const SizedBox(width: 8),
          Expanded(
            child: Material(
              color: Colors.white,
              elevation: 2,
              borderRadius: BorderRadius.circular(28),
              child: TextField(
                controller: _search,
                textInputAction: TextInputAction.search,
                onSubmitted: (_) => _find(),
                decoration: InputDecoration(
                  hintText: 'Office, street or area',
                  border: InputBorder.none,
                  contentPadding: const EdgeInsets.symmetric(horizontal: 20, vertical: 14),
                  suffixIcon: _busy
                      ? const Padding(
                          padding: EdgeInsets.all(14),
                          child: SizedBox.square(dimension: 18, child: CircularProgressIndicator(strokeWidth: 2.5)),
                        )
                      : IconButton(tooltip: 'Search', icon: const Icon(Icons.search_rounded), onPressed: _find),
                ),
              ),
            ),
          ),
        ],
      );

  Widget _results() => Padding(
        padding: const EdgeInsets.only(top: 8),
        child: AppCard(
          padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 4),
          child: ListView.separated(
            shrinkWrap: true,
            padding: EdgeInsets.zero,
            itemCount: _found.length,
            separatorBuilder: (_, _) => divider,
            itemBuilder: (_, i) =>
                SettingRow(title: _found[i]['name'], note: _found[i]['area'], onTap: () => _show(_found[i])),
          ),
        ),
      );

  Widget _saveCard() => AppCard(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            if (widget.shared) ...[
              Row(
                spacing: 8,
                children: [
                  for (final id in const ['home', 'work', 'here'])
                    Expanded(
                      child: ChoiceChip(
                        label: SizedBox(width: double.infinity, child: Text(_titles[id]!, textAlign: TextAlign.center)),
                        showCheckmark: false,
                        selected: _id == id,
                        selectedColor: C.yellow,
                        onSelected: (_) => setState(() => _id = _lastId = id),
                      ),
                    ),
                ],
              ),
              const SizedBox(height: 8),
            ],
            Text(_name.isEmpty ? 'Pinned place' : _name, maxLines: 1, overflow: TextOverflow.ellipsis, style: cardTitle),
            const Text('Move the map to place the pin exactly', style: rowNote),
            const SizedBox(height: 12),
            PillButton(
              label: 'Save as ${_titles[_id]}',
              background: C.yellow,
              foreground: C.navy,
              onTap: _busy || _start == null ? null : _save,
            ),
            const SizedBox(height: 8),
            OutlinePill(label: 'Search on Google Maps', onTap: _busy ? null : () => _try(_pick)),
            TextButton(
              onPressed: _google,
              child: const Text('My saved places in Google Maps', style: TextStyle(fontSize: 16, color: C.navy)),
            ),
            const Text('Map © OpenStreetMap contributors', textAlign: TextAlign.center, style: TextStyle(fontSize: 12, color: C.muted)),
          ],
        ),
      );
}
