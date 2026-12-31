import 'dart:convert';
import 'dart:io';
import 'dart:ui' as ui;

import 'package:app/main.dart';
import 'package:app/road_map.dart';
import 'package:app/sun.dart';
import 'package:flutter/rendering.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

late Map<String, dynamic> state;
late Map<String, dynamic> forecast;
Map<String, dynamic>? trip, otherRoad;
final calls = <MethodCall>[];
String located = 'ok';
Map<String, dynamic>? picked, tab;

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
    await SunImages.load();
    await (FontLoader('Noto Sans Tamil')..addFont(file('test/fonts/tamil-test.ttf'))).load();
    await (FontLoader('MaterialIcons')..addFont(rootBundle.load('fonts/MaterialIcons-Regular.otf'))).load();
  });

  setUp(() {
    calls.clear();
    located = 'ok';
    picked = {'other': true};
    tab = {'other': true};
    state = {
      'welcomed': true, 'hour': 8, 'minute': 0, 'lead': 30, 'level': 'Light', 'language': 'ta', 'speak': true, //
      'quiet': true, 'hasKey': true, 'account': '', 'here': 'Test town', 'home': 'Area A', 'work': '',
      'here_on': true, 'home_on': true, 'work_on': true, 'from': 8, 'until': 21, 'cloudy_car': true,
      'here_lat': 13.08, 'here_lon': 80.27, 'home_lat': 13.01, 'home_lon': 80.22, 'notifications': true, 'battery': false,
    };
    trip = otherRoad = null;
    forecast = {
      'place': 'Test town', 'rain': true, 'minutes': 25, 'start': '3:15 PM', //
      'line': 'Medium rain until about 5 PM.', 'vehicle': 'Take your car.',
      'hours': [hour('2 PM', 10, 0), hour('3 PM', 80, 4), hour('4 PM', 55, 1), hour('5 PM', 20, 0), hour('6 PM', -1, .2)],
      'next': [
        for (final (i, mm) in const [0.0, 0.0, 1.6, 2.4, 1.0, .4, .2, 0.0, 0.0, .3, .1, 0.0].indexed)
          {'time': '${2 + (45 + i * 15) ~/ 60}:${((45 + i * 15) % 60).toString().padLeft(2, '0')} PM', 'mm': mm},
      ],
    };
    // The map keeps its pictures in the phone's cache folder.
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(
        const MethodChannel('plugins.flutter.io/path_provider'), (_) async => Directory.systemTemp.path);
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
        case 'test':
          return true;
        case 'followLocation':
          return false;
        case 'useLocation':
          if (located == 'ok') state[c.arguments] = 'Phone Area';
          return located;
        case 'swap':
          final from = state['home'];
          state['home'] = state['work'];
          state['work'] = from;
          return null;
        case 'trip':
          return trip == null
              ? null
              : jsonEncode({
                  'chosen': 0,
                  'routes': [
                    {...trip!, 'minutes': 56, 'km': 17, 'via': 'Middle Town', 'line': [[13.0, 80.24], [12.95, 80.2], [12.92, 80.13]]},
                    if (otherRoad != null) {...otherRoad!, 'minutes': 58, 'km': 18, 'via': 'Other Town', 'line': [[13.0, 80.24], [12.98, 80.17], [12.92, 80.13]]},
                  ],
                });
        case 'googleTab':
          return tab == null ? null : jsonEncode(tab);
        case 'googlePick':
          return jsonEncode(c.arguments == 'nothing' ? {'name': 'Google Office', 'lat': 12.97, 'lon': 80.23} : picked);
        case 'search' when c.arguments == 'nothing':
          return '[]';
        case 'search':
          return jsonEncode([
            {'name': 'Test Office', 'area': 'Test Office, Main Road, Test town', 'lat': 12.99, 'lon': 80.25},
          ]);
        case 'shared':
          return jsonEncode({'name': 'Shared Office', 'lat': 12.98, 'lon': 80.24});
        case 'savePlace':
          state[c.arguments['id']] = c.arguments['name'];
          return null;
        case 'listen':
          return 'Can I take my bike?';
        case 'ask':
          return 'Take the car. Rain is likely from 3:15 PM.';
      }
      return null;
    });
  });

  Future<void> open(WidgetTester t, {bool welcomed = true, double scale = 1, bool still = true}) async {
    t.view.physicalSize = const Size(780, 1688);
    t.view.devicePixelRatio = 2;
    t.platformDispatcher.textScaleFactorTestValue = scale;
    // The sun never stops moving, so most tests use the phone's "remove animations" setting.
    t.platformDispatcher.accessibilityFeaturesTestValue = FakeAccessibilityFeatures(disableAnimations: still);
    addTearDown(t.platformDispatcher.clearAccessibilityFeaturesTestValue);
    addTearDown(t.view.reset);
    addTearDown(t.platformDispatcher.clearTextScaleFactorTestValue);
    await t.pumpWidget(RepaintBoundary(key: const Key('shot'), child: RainAlertApp(welcomed: welcomed)));
    still ? await t.pumpAndSettle() : await t.pump(const Duration(milliseconds: 100));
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
    expect(find.text('Next 3 hours'), findsOneWidget);
  });

  testWidgets('home shows the real forecast', (t) async {
    await open(t);
    await shot(t, '2-home');
    expect(find.textContaining('25', findRichText: true), findsWidgets);
    expect(find.text('Test town'), findsOneWidget);
    expect(find.text('From  Rain at 3:15 PM', findRichText: true), findsOneWidget);
    expect(find.text('Search for a place'), findsOneWidget);
    await t.drag(find.byType(ListView), const Offset(0, -2000));
    await t.pumpAndSettle();
    await shot(t, '3-home-lower');
    expect(find.text('0.2 mm'), findsOneWidget);
  });

  testWidgets('dry day and offline', (t) async {
    forecast.addAll({'rain': false, 'minutes': -1, 'line': '', 'vehicle': 'Take your bike.'});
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
    expect(find.text('Next 3 hours'), findsOneWidget);
  });

  testWidgets('settings are saved on the phone', (t) async {
    await open(t);
    await t.tap(find.text('Settings'));
    await t.pumpAndSettle();
    await shot(t, '6-settings');
    await t.scrollUntilVisible(find.text('Alert language'), 200, scrollable: find.byType(Scrollable).first);
    await t.pumpAndSettle();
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

  Map<String, dynamic> stop(String name, int km, int state, [String time = '', int chance = 10]) =>
      {'name': name, 'km': km, 'state': state, 'time': time, 'chance': chance, 'lat': 13.0 - km / 220, 'lon': 80.24 - km / 160};

  testWidgets('trip says car when the road is wet, even if home is dry', (t) async {
    forecast.addAll({'rain': false, 'minutes': -1, 'line': '', 'vehicle': 'Take your bike.'});
    trip = {
      'car': true, 'state': 2, 'tomorrow': false, 'title': '', 'vehicle': 'Take your car.', //
      'stops': [
        stop('Start Area', 0, 0), stop('Middle Town', 5, 2, '3 PM', 60), stop('', 10, 1, '2 PM'), stop('Area B', 15, 0), //
      ],
    };
    await open(t);
    await shot(t, '10-trip-car');
    expect(find.text('Take your car'), findsOneWidget);
    expect(find.text('Rain on your trip. Take your car.'), findsOneWidget); // the top of the screen agrees
    expect(find.text('Wet 3 PM, 60%'), findsOneWidget);
    expect(find.text('On the way, 10 km'), findsOneWidget);
    expect(find.bySemanticsLabel('Rain falling on an umbrella, dull sun behind a cloud'), findsOneWidget);
  });

  testWidgets('another road can be chosen', (t) async {
    forecast.addAll({'rain': false, 'minutes': -1, 'line': '', 'vehicle': 'Take your bike.'});
    trip = {
      'car': true, 'state': 2, 'tomorrow': false, 'title': '', 'vehicle': 'Take your car.', //
      'stops': [stop('Area A', 0, 0), stop('Middle Town', 5, 2, '3 PM', 60), stop('Area B', 17, 0)],
    };
    otherRoad = {
      'car': false, 'state': 0, 'tomorrow': false, 'title': '', 'vehicle': 'Take your bike.', //
      'stops': [stop('Area A', 0, 0), stop('Other Town', 6, 0), stop('Area B', 18, 0)],
    };
    await open(t);
    await shot(t, '15-roads');
    expect(find.bySemanticsLabel('Map of your roads'), findsOneWidget);
    expect(find.text('Take your car'), findsOneWidget);
    await t.ensureVisible(find.text('Via Other Town'));
    await t.pumpAndSettle();
    await t.tap(find.text('Via Other Town'));
    await t.pumpAndSettle();
    await shot(t, '19-road-chosen');
    expect(state['route'], 1);
    expect(find.text('Take your bike'), findsOneWidget);
    expect(find.text('Other Town'), findsOneWidget);
  });

  Future<void> openTo(WidgetTester t) async {
    await open(t);
    await t.tap(find.text('Search for a place'));
    await t.pumpAndSettle();
  }

  testWidgets('a place tapped on Google Maps is saved at once', (t) async {
    picked = {'name': 'Tapped Office', 'lat': 12.97, 'lon': 80.23};
    await openTo(t);
    await shot(t, '20-to');
    await t.tap(find.text('Search on Google Maps'));
    await t.pumpAndSettle();
    expect(state['work'], 'Tapped Office');
    expect(find.text('Tapped Office'), findsOneWidget); // back on the main screen
    expect(find.text('Next 3 hours'), findsOneWidget);
  });

  testWidgets('From takes the phone location, and From and To can be swapped', (t) async {
    state['work'] = 'Area B';
    state['recent'] = [
      {'name': 'Old Place', 'lat': 12.9, 'lon': 80.1},
    ];
    await open(t);
    await t.tap(find.text('Area A'));
    await t.pumpAndSettle();
    await shot(t, '21-from');
    expect(find.text('Old Place'), findsOneWidget);
    await t.tap(find.text('My location'));
    await t.pumpAndSettle();
    expect(calls.lastWhere((c) => c.method == 'useLocation').arguments, 'home');
    expect(find.text('Phone Area'), findsOneWidget);
    await t.tap(find.byTooltip('Swap From and To'));
    await t.pumpAndSettle();
    expect(state['home'], 'Area B');
    expect(t.getCenter(find.text('Area B')).dy, lessThan(t.getCenter(find.text('Phone Area')).dy));
  });

  testWidgets('a recent place is chosen with one tap', (t) async {
    state['recent'] = [
      {'name': 'Old Place', 'lat': 12.9, 'lon': 80.1},
    ];
    await openTo(t);
    await t.tap(find.text('Old Place'));
    await t.pumpAndSettle();
    expect(state['work'], 'Old Place');
  });

  testWidgets('Home and Work at the same place do not freeze the app', (t) async {
    trip = {
      'car': false, 'state': 0, 'tomorrow': false, 'title': '', 'vehicle': 'Take your bike.', //
      'stops': [stop('Area A', 0, 0), stop('Area A', 0, 0)],
    };
    await open(t);
    expect(find.textContaining('are the same place'), findsOneWidget);
    expect(find.bySemanticsLabel('Map of your roads'), findsNothing);
    // The map itself also survives a road without length.
    const p = [12.94, 80.24];
    final end = {'lat': p[0], 'lon': p[1], 'state': 0};
    await t.pumpWidget(MaterialApp(
      home: RoadMap(routes: [
        {'line': [p, p], 'stops': [end, end]},
      ], chosen: 0),
    ));
    await t.pumpAndSettle();
    expect(t.takeException(), isNull);
  });

  testWidgets('an unsure spot is checked on the map before saving', (t) async {
    tab = {'name': 'Near Office', 'lat': 12.97, 'lon': 80.23, 'unsure': true};
    await openTo(t);
    await t.tap(find.text('My saved places'));
    await t.pumpAndSettle();
    expect(state['work'], '');
    expect(find.text('Near Office'), findsOneWidget);
    await t.tap(find.text('Use this place'));
    await t.pumpAndSettle();
    expect(state['work'], 'Near Office');
    expect(find.text('Next 3 hours'), findsOneWidget);
  });

  testWidgets('my location says what to do when it fails', (t) async {
    located = 'off';
    await open(t);
    await t.tap(find.text('Test town'));
    await t.pumpAndSettle();
    await shot(t, '17-location');
    await t.tap(find.text('My location'));
    await t.pumpAndSettle();
    expect(find.textContaining('Location is off'), findsOneWidget);
  });

  testWidgets('dry hours show suns in boxes', (t) async {
    for (final s in forecast['next']) {
      s['mm'] = 0.0;
    }
    await open(t);
    await t.scrollUntilVisible(find.text('Rest of today'), 200, scrollable: find.byType(Scrollable).first);
    await t.pumpAndSettle();
    await shot(t, '18-suns');
    expect(find.text('No rain'), findsOneWidget);
    expect(find.text('Rain strength'), findsNothing);
  });

  testWidgets('a name the search does not know opens Google Maps', (t) async {
    await openTo(t);
    await t.enterText(find.byType(TextField), 'nothing');
    await t.testTextInput.receiveAction(TextInputAction.search);
    await t.pumpAndSettle();
    expect(calls.lastWhere((c) => c.method == 'googlePick').arguments, 'nothing');
    expect(state['work'], 'Google Office');
    expect(find.text('Next 3 hours'), findsOneWidget);
  });

  testWidgets('the sun dances when dry and droops in rain', (t) async {
    forecast.addAll({'rain': false, 'minutes': -1, 'line': '', 'vehicle': 'Take your bike.'});
    trip = {
      'car': false, 'state': 0, 'tomorrow': false, 'title': '', 'vehicle': 'Take your bike.', //
      'stops': [stop('Area A', 0, 0), stop('Middle Town', 5, 0), stop('Area B', 10, 0)],
    };
    await open(t, still: false);
    await t.pump(const Duration(milliseconds: 100));
    expect(find.bySemanticsLabel('Bright sun dancing on an umbrella'), findsOneWidget);
    expect(find.text('Take your bike'), findsOneWidget);
    for (var i = 0; i < 4; i++) {
      await t.pump(const Duration(milliseconds: 300));
      await shot(t, 'sun-dry-$i');
    }
    await t.pumpWidget(const SizedBox());
    forecast['rain'] = true;
    await open(t, still: false);
    await t.pump(const Duration(milliseconds: 100));
    expect(find.bySemanticsLabel('Rain falling on an umbrella, dull sun behind a cloud'), findsOneWidget);
    for (var i = 0; i < 2; i++) {
      await t.pump(const Duration(milliseconds: 700));
      await shot(t, 'sun-rain-$i');
    }
  });

  testWidgets('To is found by name, and From with a pin on the map', (t) async {
    await openTo(t);
    await t.enterText(find.byType(TextField), 'office');
    await t.testTextInput.receiveAction(TextInputAction.search);
    await t.pumpAndSettle();
    await shot(t, '12-search');
    await t.tap(find.text('Test Office'));
    await t.pumpAndSettle();
    final saved = calls.lastWhere((c) => c.method == 'savePlace').arguments as Map;
    expect(saved, {'id': 'work', 'name': 'Test Office', 'lat': 12.99, 'lon': 80.25});
    expect(find.text('Test Office'), findsOneWidget);

    await t.tap(find.text('Settings'));
    await t.pumpAndSettle();
    await t.scrollUntilVisible(find.text('Travel hours'), 200, scrollable: find.byType(Scrollable).first);
    await t.pumpAndSettle();
    await t.ensureVisible(find.text('From'));
    await t.pumpAndSettle();
    await shot(t, '11-settings-trip');
    await t.tap(find.text('From'));
    await t.pumpAndSettle();
    await t.tap(find.text('Put a pin on the map'));
    await t.pumpAndSettle();
    await shot(t, '13-map-pin');
    await t.tap(find.text('Use this place'));
    await t.pumpAndSettle();
    final pin = calls.lastWhere((c) => c.method == 'savePlace').arguments as Map;
    expect(pin['id'], 'home');
    expect(pin['lat'], closeTo(13.01, .001));
  });

  testWidgets('a place shared from Google Maps can be saved as From', (t) async {
    await open(t);
    await TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.handlePlatformMessage(
        'rain', const StandardMethodCodec().encodeMethodCall(const MethodCall('open', '/shared')), (_) {});
    await t.pumpAndSettle();
    expect(find.text('Shared Office'), findsOneWidget);
    await t.tap(find.widgetWithText(ChoiceChip, 'From'));
    await t.pumpAndSettle();
    await shot(t, '14-map-shared');
    await t.tap(find.text('Use this place'));
    await t.pumpAndSettle();
    expect(state['home'], 'Shared Office');
    expect(find.text('Next 3 hours'), findsOneWidget);
  });

  testWidgets('spoken question gets a spoken answer', (t) async {
    await open(t);
    await t.ensureVisible(find.text('Talk to the AI'));
    await t.pumpAndSettle();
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
    await t.ensureVisible(find.text('Talk to the AI'));
    await t.pumpAndSettle();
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
