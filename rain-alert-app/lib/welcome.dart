import 'package:material_ui/material_ui.dart';

import 'design.dart';
import 'logo.dart';
import 'phone.dart';

class WelcomeScreen extends StatefulWidget {
  const WelcomeScreen({super.key});

  @override
  State<WelcomeScreen> createState() => _WelcomeScreenState();
}

class _WelcomeScreenState extends State<WelcomeScreen> {
  bool _busy = false;

  Future<void> _go(Future<bool> Function() choosePlace) async {
    setState(() => _busy = true);
    final ok = await choosePlace();
    if (!mounted) return;
    setState(() => _busy = false);
    if (!ok) return;
    await Phone.set({'welcomed': true});
    if (mounted) Navigator.pushReplacementNamed(context, '/home');
  }

  Future<bool> _location() async {
    final ok = await Phone.useLocation();
    if (!ok && mounted) toast(context, 'Location not available. Turn it on, or choose an area.');
    return ok;
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: Colors.white,
      body: Column(
        children: [
          const Expanded(
            flex: 11,
            child: SizedBox(
              width: double.infinity,
              child: ClipRect(
                child: FittedBox(
                  fit: BoxFit.cover,
                  alignment: Alignment.bottomCenter,
                  child: SizedBox(width: 390, height: 470, child: CustomPaint(painter: StreetPainter())),
                ),
              ),
            ),
          ),
          Expanded(
            flex: 9,
            child: SafeArea(
              top: false,
              child: LayoutBuilder(
                builder: (context, box) => SingleChildScrollView(
                  child: ConstrainedBox(
                    constraints: BoxConstraints(minHeight: box.maxHeight),
                    child: Padding(
                      padding: const EdgeInsets.fromLTRB(28, 20, 28, 16),
                      child: Column(
                        mainAxisAlignment: MainAxisAlignment.spaceBetween,
                        crossAxisAlignment: CrossAxisAlignment.stretch,
                        children: [
                          const Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              UmbrellaLogo(size: 60),
                              SizedBox(height: 14),
                              Text(
                                'Know before\nit rains',
                                style: TextStyle(
                                    fontSize: 36, height: 1.1, fontWeight: FontWeight.w700, letterSpacing: -.5),
                              ),
                              SizedBox(height: 12),
                              Text(
                                'Get an alert before rain reaches your street, so you can leave in time.',
                                style: TextStyle(fontSize: 17, height: 1.45, color: C.muted),
                              ),
                              SizedBox(height: 20),
                            ],
                          ),
                          Column(
                            crossAxisAlignment: CrossAxisAlignment.stretch,
                            children: [
                              PillButton(
                                label: _busy ? 'One moment…' : 'Use my location',
                                background: C.yellow,
                                foreground: C.navy,
                                onTap: _busy ? null : () => _go(_location),
                              ),
                              const SizedBox(height: 4),
                              TextButton(
                                style: TextButton.styleFrom(
                                    minimumSize: const Size.fromHeight(48), foregroundColor: C.navy),
                                onPressed: _busy ? null : () => _go(() => choosePlace(context, 'here', 'Your area')),
                                child: const Text('Choose an area myself', style: TextStyle(fontSize: 16)),
                              ),
                            ],
                          ),
                        ],
                      ),
                    ),
                  ),
                ),
              ),
            ),
          ),
        ],
      ),
    );
  }
}

/// Asks for an area name and saves it for 'here', 'home' or 'work'. True when it was found.
Future<bool> choosePlace(BuildContext context, String id, String title) async =>
    await showDialog<bool>(context: context, builder: (_) => _PlaceDialog(id: id, title: title)) ?? false;

class _PlaceDialog extends StatefulWidget {
  const _PlaceDialog({required this.id, required this.title});

  final String id;
  final String title;

  @override
  State<_PlaceDialog> createState() => _PlaceDialogState();
}

class _PlaceDialogState extends State<_PlaceDialog> {
  final _name = TextEditingController();
  String? _error;
  bool _busy = false;

  @override
  void dispose() {
    _name.dispose();
    super.dispose();
  }

  Future<void> _save() async {
    final name = _name.text.trim();
    if (name.isEmpty || _busy) return;
    setState(() => _busy = true);
    String? error;
    try {
      if (!await Phone.findPlace(widget.id, name)) error = 'Not found. Try a nearby bigger area.';
    } catch (e) {
      error = errorText(e);
    }
    if (!mounted) return;
    if (error == null) return Navigator.pop(context, true);
    setState(() {
      _busy = false;
      _error = error;
    });
  }

  @override
  Widget build(BuildContext context) => AlertDialog(
        title: Text(widget.title),
        content: TextField(
          controller: _name,
          autofocus: true,
          textCapitalization: TextCapitalization.words,
          onSubmitted: (_) => _save(),
          decoration: InputDecoration(hintText: 'Area name in English', errorText: _error),
        ),
        actions: [
          TextButton(onPressed: () => Navigator.pop(context, false), child: const Text('Cancel')),
          FilledButton(onPressed: _busy ? null : _save, child: Text(_busy ? 'Searching…' : 'Save')),
        ],
      );
}
