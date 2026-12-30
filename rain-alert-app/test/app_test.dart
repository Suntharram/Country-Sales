import 'dart:convert';
import 'dart:io';
import 'dart:ui' as ui;

import 'package:app/main.dart';
import 'package:flutter/rendering.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

late Map<String, dynamic> state;
late Map<String, dynamic> forecast;
final calls = <MethodCall>[];

Map<String, dynamic> hour(String t, int chance, double mm) =>
    {'time': t, 'chance': chance, 'mm': mm, 'rainy': chance >= 40 || mm >= .5};

void main() {
  setUpAll(() async {
    Future<ByteData> file(String p) async => ByteData.sublistView(File(p).readAsBytesSync());
    final outfit = FontLoader('Outfit');
    for (final w in [400, 500, 600, 700]) {
      outfit.addFont(file('fonts/Outfit-$w.ttf'));
    }
    await outfit.load();
    await (FontLoader('Noto Sans Tamil')..addFont(file('test/fonts/tamil-test.ttf'))).load();
    await (FontLoader('MaterialIcons')..addFont(rootBundle.load('fonts/MaterialIcons-Regular.otf'))).load();
  });

  setUp(() {
    calls.clear();
    state = {
      'welcomed': true, 'hour': 8, 'minute': 0, 'lead': 30, 'level': 'Light', 'language': 'ta', 'speak': true, //
      'quiet': true, 'hasKey': true, 'account': '', 'here': 'Test town', 'home': 'Area A', 'work': '',
      'here_on': true, 'home_on': true, 'work_on': true, 'notifications': true, 'battery': false,
    };
    forecast = {
      'place': 'Test town', 'rain': true, 'minutes': 25, 'start': '3:15 PM', //
      'summary': 'Medium rain until about 5 PM. Take your car.',
      'hours': [hour('2 PM', 10, 0), hour('3 PM', 80, 4), hour('4 PM', 55, 1), hour('5 PM', 20, 0), hour('6 PM', -1, .2)],
      'next': [
        for (final (i, mm) in const [0.0, 0.0, 1.6, 2.4, 1.0, .4, .2, 0.0].indexed)
          {'time': '${2 + (45 + i * 15) ~/ 60}:${((45 + i * 15) % 60).toString().padLeft(2, '0')} PM', 'mm': mm},
      ],
    };
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(const MethodChannel('rain'), (c) async {
      calls.add(c);
      switch (c.method) {
        case 'set':
          state.addAll((c.arguments as Map).cast<String, dynamic>());
          return jsonEncode(state);
        case 'state':
          return jsonEncode(state);
        case 'forecast':
          return c.arguments == 'work' ? null : jsonEncode(forecast);
        case 'lastAlert':
          return jsonEncode({
            'title': '🌧️ 20 நிமிஷத்துல மழை வருது!', 'time': '2:55 PM', 'rain': true, //
            'body': 'Test town: மதியம் 3:15 மணிக்கு மிதமான மழை (80%), மாலை 5 மணி வரை. குடை எடுங்க, இல்ல இப்பவே கிளம்புங்க.',
          });
        case 'test' || 'findPlace' || 'useLocation':
          return true;
        case 'listen':
          return 'Can I take my bike?';
        case 'ask':
          return 'Take the car. Rain is likely from 3:15 PM.';
      }
      return null;
    });
  });

  Future<void> open(WidgetTester t, {bool welcomed = true, double scale = 1}) async {
    t.view.physicalSize = const Size(780, 1688);
    t.view.devicePixelRatio = 2;
    t.platformDispatcher.textScaleFactorTestValue = scale;
    addTearDown(t.view.reset);
    addTearDown(t.platformDispatcher.clearTextScaleFactorTestValue);
    await t.pumpWidget(RepaintBoundary(key: const Key('shot'), child: RainAlertApp(welcomed: welcomed)));
    await t.pumpAndSettle();
  }

  Future<void> shot(WidgetTester t, String name) => t.runAsync(() async {
        final image = await t.renderObject<RenderRepaintBoundary>(find.byKey(const Key('shot'))).toImage(pixelRatio: 2);
        final png = await image.toByteData(format: ui.ImageByteFormat.png);
        File('build/shots/$name.png')
          ..createSync(recursive: true)
          ..writeAsBytesSync(png!.buffer.asUint8List());
      });

  testWidgets('welcome leads to home', (t) async {
    await open(t, welcomed: false);
    await shot(t, '1-welcome');
    await t.tap(find.text('Use my location'));
    await t.pumpAndSettle();
    expect(state['welcomed'], true);
    expect(find.text('Next 2 hours'), findsOneWidget);
  });

  testWidgets('home shows the real forecast', (t) async {
    await open(t);
    await shot(t, '2-home');
    expect(find.textContaining('25', findRichText: true), findsWidgets);
    expect(find.text('Test town'), findsOneWidget);
    await t.drag(find.byType(ListView), const Offset(0, -900));
    await t.pumpAndSettle();
    await shot(t, '3-home-lower');
    expect(find.text('Rain at 3:15 PM'), findsOneWidget);
    expect(find.text('Add'), findsOneWidget);
    expect(find.text('0.2 mm'), findsOneWidget);
  });

  testWidgets('dry day and offline', (t) async {
    forecast.addAll({'rain': false, 'minutes': -1, 'summary': 'Take your bike.'});
    await open(t);
    await shot(t, '4-home-dry');
    expect(find.textContaining('No rain', findRichText: true), findsOneWidget);
  });

  testWidgets('test alert opens the alert and can be repeated', (t) async {
    await open(t);
    await t.tap(find.text('Test alert'));
    await t.pumpAndSettle();
    await shot(t, '5-alert');
    expect(find.text('20 நிமிஷத்துல மழை வருது!'), findsOneWidget);
    await t.tap(find.text('Remind me in 10 min'));
    await t.pumpAndSettle();
    expect(calls.map((c) => c.method), containsAll(['test', 'snooze']));
    await t.tap(find.text('OK, got it'));
    await t.pumpAndSettle();
    expect(find.text('Next 2 hours'), findsOneWidget);
  });

  testWidgets('settings are saved on the phone', (t) async {
    await open(t);
    await t.tap(find.text('Settings'));
    await t.pumpAndSettle();
    await shot(t, '6-settings');
    await t.tap(find.text('1 hour'));
    await t.pumpAndSettle();
    expect(state['lead'], 60);
    await t.scrollUntilVisible(find.text('AI setup'), 200, scrollable: find.byType(Scrollable).first);
    await t.pumpAndSettle();
    await shot(t, '7-settings-lower');
    await t.tap(find.byType(Switch).last);
    await t.pumpAndSettle();
    expect(state['quiet'], false);
  });

  testWidgets('spoken question gets a spoken answer', (t) async {
    await open(t);
    await t.tap(find.text('Talk to the AI'));
    await t.pumpAndSettle();
    await t.tap(find.text('Tap and speak'));
    await t.pumpAndSettle();
    await shot(t, '8-ai');
    expect(find.text('Take the car. Rain is likely from 3:15 PM.'), findsOneWidget);
    expect(calls.any((c) => c.method == 'say'), true);
  });

  testWidgets('without a key, the AI card opens setup', (t) async {
    state['hasKey'] = false;
    await open(t);
    await t.tap(find.text('Talk to the AI'));
    await t.pumpAndSettle();
    await shot(t, '9-ai-setup');
    expect(find.text('Continue with Google'), findsOneWidget);
  });

  testWidgets('large phone text fits', (t) async {
    await open(t, scale: 1.3);
    await t.tap(find.text('Settings'));
    await t.pumpAndSettle();
    expect(t.takeException(), isNull);
  });
}
