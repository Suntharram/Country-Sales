import 'package:material_ui/material_ui.dart';

import 'design.dart';
import 'phone.dart';

class AiScreen extends StatefulWidget {
  const AiScreen({super.key});

  @override
  State<AiScreen> createState() => _AiScreenState();
}

class _AiScreenState extends State<AiScreen> {
  final _typed = TextEditingController();
  final _scroll = ScrollController();
  final List<({bool me, String text, bool error})> _talk = [];
  bool _thinking = false;

  @override
  void dispose() {
    Phone.stopSaying();
    _typed.dispose();
    _scroll.dispose();
    super.dispose();
  }

  Future<void> _listen() async {
    try {
      final said = await Phone.listen();
      if (said != null) await _ask(said, aloud: true);
    } catch (e) {
      if (mounted) toast(context, errorText(e));
    }
  }

  /// Spoken questions get a spoken answer; typed ones stay silent.
  Future<void> _ask(String question, {bool aloud = false}) async {
    if (question.trim().isEmpty || _thinking || !mounted) return;
    final good = _talk.where((m) => !m.error).toList();
    final before = good
        .skip(good.length > 8 ? good.length - 8 : 0)
        .map((m) => '${m.me ? 'Person' : 'You'}: ${m.text}')
        .join('\n');
    _typed.clear();
    setState(() {
      _talk.add((me: true, text: question, error: false));
      _thinking = true;
    });
    _toEnd();
    var error = false;
    String answer;
    try {
      answer = await Phone.ask(before, question);
    } catch (e) {
      answer = errorText(e);
      error = true;
    }
    if (!mounted) return;
    setState(() {
      _thinking = false;
      _talk.add((me: false, text: answer, error: error));
    });
    _toEnd();
    if (aloud && !error) Phone.say(answer);
  }

  void _toEnd() => WidgetsBinding.instance.addPostFrameCallback((_) {
        if (_scroll.hasClients) {
          _scroll.animateTo(_scroll.position.maxScrollExtent,
              duration: const Duration(milliseconds: 250), curve: Curves.easeOut);
        }
      });

  @override
  Widget build(BuildContext context) => Scaffold(
        body: SafeArea(
          child: Padding(
            padding: const EdgeInsets.fromLTRB(16, 16, 16, 12),
            child: Column(
              children: [
                const PageHeader('Talk to the AI'),
                Expanded(
                  child: ListView(
                    controller: _scroll,
                    padding: const EdgeInsets.symmetric(vertical: 14),
                    children: [
                      if (_talk.isEmpty)
                        for (final q in const [
                          'Can I take my bike at 5 pm?',
                          'When will the rain stop?',
                          'இன்னைக்கு கார் எடுக்கணுமா?',
                        ])
                          Padding(
                            padding: const EdgeInsets.only(bottom: 10),
                            child: AppCard(
                              padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 4),
                              child: SettingRow(title: q, note: 'Tap to ask', onTap: () => _ask(q)),
                            ),
                          ),
                      for (final m in _talk) _bubble(m.text, m.me),
                      if (_thinking) _bubble('Thinking…', false),
                    ],
                  ),
                ),
                PillButton(
                  label: 'Tap and speak',
                  icon: Icons.mic_none_rounded,
                  background: C.yellow,
                  foreground: C.navy,
                  onTap: _thinking ? null : _listen,
                ),
                const SizedBox(height: 10),
                TextField(
                  controller: _typed,
                  textInputAction: TextInputAction.send,
                  onSubmitted: _ask,
                  decoration: InputDecoration(
                    hintText: 'Or type here',
                    filled: true,
                    fillColor: Colors.white,
                    contentPadding: const EdgeInsets.symmetric(horizontal: 20, vertical: 16),
                    border: OutlineInputBorder(borderRadius: BorderRadius.circular(28), borderSide: BorderSide.none),
                    suffixIcon: IconButton(
                      tooltip: 'Send',
                      icon: const Icon(Icons.arrow_upward_rounded),
                      onPressed: () => _ask(_typed.text),
                    ),
                  ),
                ),
              ],
            ),
          ),
        ),
      );

  Widget _bubble(String text, bool me) => Align(
        alignment: me ? Alignment.centerRight : Alignment.centerLeft,
        child: Container(
          constraints: const BoxConstraints(maxWidth: 300),
          margin: const EdgeInsets.only(bottom: 10),
          padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 12),
          decoration: BoxDecoration(color: me ? C.navy : Colors.white, borderRadius: BorderRadius.circular(22)),
          child: Text(text, style: TextStyle(fontSize: 17, height: 1.4, color: me ? Colors.white : C.navy)),
        ),
      );
}

/// Google account, then a key from AI Studio. The key is never shown.
class AiSetupScreen extends StatefulWidget {
  const AiSetupScreen({super.key});

  @override
  State<AiSetupScreen> createState() => _AiSetupScreenState();
}

class _AiSetupScreenState extends State<AiSetupScreen> {
  final _key = TextEditingController();
  Map<String, dynamic>? _state;
  bool _busy = false;

  @override
  void initState() {
    super.initState();
    Phone.state().then(_show);
  }

  @override
  void dispose() {
    _key.dispose();
    super.dispose();
  }

  void _show(Map<String, dynamic> s) {
    if (mounted) setState(() => _state = s);
  }

  Future<void> _google() async {
    await Phone.google();
    _show(await Phone.state());
  }

  Future<void> _paste() async {
    setState(() => _busy = true);
    try {
      await Phone.pasteKey(_key.text);
      if (!mounted) return;
      toast(context, 'AI is ready');
      Navigator.pop(context);
    } catch (e) {
      if (!mounted) return;
      setState(() => _busy = false);
      toast(context, errorText(e));
    }
  }

  @override
  Widget build(BuildContext context) {
    final s = _state;
    if (s == null) return const Scaffold();
    final account = s['account'] as String;
    return Scaffold(
      body: SafeArea(
        child: ListView(
          padding: const EdgeInsets.all(16),
          children: [
            Column(
              spacing: 14,
              children: [
                const PageHeader('AI setup'),
                _step(
                  '1. Your Google account',
                  account.isEmpty ? 'Choose your account. Google AI Studio then opens.' : account,
                  PillButton(
                    label: 'Continue with Google',
                    background: C.navy,
                    foreground: Colors.white,
                    onTap: _google,
                  ),
                ),
                _step('2. Create a key', 'In AI Studio, sign in if asked, tap Create API key, then copy it.', null),
                _step(
                  '3. Paste the key',
                  s['hasKey']
                      ? 'A key is already saved and hidden. Paste a new one to replace it.'
                      : 'It stays hidden, and is saved only on this phone.',
                  Column(
                    children: [
                      PillButton(
                        label: _busy ? 'Checking…' : 'Paste key and finish',
                        background: C.yellow,
                        foreground: C.navy,
                        onTap: _busy ? null : _paste,
                      ),
                      TextField(
                        controller: _key,
                        obscureText: true,
                        enableSuggestions: false,
                        autocorrect: false,
                        decoration: const InputDecoration(hintText: 'Or paste it here (hidden)'),
                      ),
                      if (s['hasKey'])
                        TextButton(
                          onPressed: () async => _show(await Phone.removeKey()),
                          child: const Text('Remove saved key'),
                        ),
                    ],
                  ),
                ),
                const Text('Rain alerts work without a key. Only the AI needs it.', style: rowNote),
              ],
            ),
          ],
        ),
      ),
    );
  }

  Widget _step(String title, String note, Widget? action) => AppCard(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text(title, style: cardTitle),
            const SizedBox(height: 4),
            Text(note, style: rowNote),
            if (action != null) ...[const SizedBox(height: 12), action],
          ],
        ),
      );
}
