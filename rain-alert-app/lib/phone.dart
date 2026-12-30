import 'dart:convert';

import 'package:flutter/services.dart';

/// Everything the phone side does: settings, forecast, alarms, voice and AI.
class Phone {
  static const _channel = MethodChannel('rain');

  /// Called when an alert notification is tapped while the app is open.
  static void onOpenAlert(void Function() open) =>
      _channel.setMethodCallHandler((call) async {
        if (call.method == 'openAlert') open();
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

  static Future<bool> findPlace(String id, String name) async =>
      await _channel.invokeMethod<bool>('findPlace', {'id': id, 'name': name}) ?? false;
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
