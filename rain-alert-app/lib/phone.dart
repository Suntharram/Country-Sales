import 'dart:convert';

import 'package:flutter/services.dart';

/// Everything the phone side does: settings, forecast, alarms, voice and AI.
class Phone {
  static const _channel = MethodChannel('rain');

  /// Called with a route when a notification is tapped, or a place is shared, while the app is open.
  static void onOpen(void Function(String route) open) => _channel.setMethodCallHandler((call) async {
        if (call.method == 'open') open(call.arguments as String);
      });

  static Future<Map<String, dynamic>> _state(String method, [Object? args]) async =>
      jsonDecode((await _channel.invokeMethod<String>(method, args))!) as Map<String, dynamic>;

  static Future<Map<String, dynamic>> state() => _state('state');
  static Future<Map<String, dynamic>> set(Map<String, Object> values) => _state('set', values);
  static Future<Map<String, dynamic>> removeKey() => _state('removeKey');

  /// Forecast for 'here', 'home' or 'work'; null if that place is not chosen.
  static Future<Map<String, dynamic>?> forecast(String place) async {
    final s = await _channel.invokeMethod<String>('forecast', place);
    return s == null ? null : jsonDecode(s) as Map<String, dynamic>;
  }

  static Future<Map<String, dynamic>?> lastAlert() async {
    final s = await _channel.invokeMethod<String>('lastAlert');
    return s == null ? null : jsonDecode(s) as Map<String, dynamic>;
  }

  /// Every road from Home to Work with its weather: {chosen, routes}; null until both are chosen.
  static Future<Map<String, dynamic>?> trip() async {
    final s = await _channel.invokeMethod<String>('trip');
    return s == null ? null : jsonDecode(s) as Map<String, dynamic>;
  }

  static Future<List<Map<String, dynamic>>> search(String name) async =>
      (jsonDecode((await _channel.invokeMethod<String>('search', name))!) as List).cast<Map<String, dynamic>>();

  /// The place that was shared from Google Maps.
  static Future<Map<String, dynamic>?> shared() async {
    final s = await _channel.invokeMethod<String>('shared');
    return s == null ? null : jsonDecode(s) as Map<String, dynamic>;
  }

  static Future<void> savePlace(String id, String name, double lat, double lon) =>
      _channel.invokeMethod('savePlace', {'id': id, 'name': name, 'lat': lat, 'lon': lon});
  static Future<List<double>?> whereAmI() async =>
      (await _channel.invokeMethod<List<Object?>>('whereAmI'))?.cast<double>();
  /// Google Maps inside the app; the place that was tapped there, or null.
  static Future<Map<String, dynamic>?> googlePick(String query) async {
    final s = await _channel.invokeMethod<String>('googlePick', query);
    return s == null ? null : jsonDecode(s) as Map<String, dynamic>;
  }

  static Future<void> openGoogleMaps(String query) => _channel.invokeMethod('openGoogleMaps', query);
  static Future<bool> useLocation() async => await _channel.invokeMethod<bool>('useLocation') ?? false;
  static Future<bool> test() async => await _channel.invokeMethod<bool>('test') ?? false;
  static Future<void> testAlarm() => _channel.invokeMethod('testAlarm');
  static Future<void> snooze() => _channel.invokeMethod('snooze');
  static Future<void> askNotifications() => _channel.invokeMethod('askNotifications');
  static Future<void> fix(String what) => _channel.invokeMethod('fix', what);
  static Future<String?> listen() => _channel.invokeMethod<String>('listen');
  static Future<String> ask(String before, String question) async =>
      (await _channel.invokeMethod<String>('ask', {'before': before, 'question': question}))!;
  static Future<void> say(String text) => _channel.invokeMethod('say', text);
  static Future<void> stopSaying() => _channel.invokeMethod('stopSaying');
  static Future<void> google() => _channel.invokeMethod('google');
  static Future<void> pasteKey(String typed) => _channel.invokeMethod('pasteKey', typed);
}

String errorText(Object e) =>
    e is PlatformException ? e.message ?? 'Something went wrong.' : 'Something went wrong.';
