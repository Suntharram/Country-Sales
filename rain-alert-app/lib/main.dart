import 'package:material_ui/material_ui.dart';

import 'ai.dart';
import 'alert.dart';
import 'design.dart';
import 'home.dart';
import 'map.dart';
import 'phone.dart';
import 'settings.dart';
import 'welcome.dart';

final _navigator = GlobalKey<NavigatorState>();

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  var welcomed = true;
  try {
    welcomed = (await Phone.state().timeout(const Duration(seconds: 5)))['welcomed'] as bool;
  } catch (_) {} // open anyway rather than stay on an empty screen
  runApp(RainAlertApp(welcomed: welcomed));
}

class RainAlertApp extends StatelessWidget {
  const RainAlertApp({super.key, required this.welcomed});

  final bool welcomed;

  @override
  Widget build(BuildContext context) {
    Phone.onOpen((route) => _navigator.currentState?.pushNamed(route));
    return MaterialApp(
        title: 'Rain alert',
        debugShowCheckedModeBanner: false,
        navigatorKey: _navigator,
        theme: ThemeData(
          useMaterial3: true,
          fontFamily: 'Outfit',
          fontFamilyFallback: const ['Noto Sans Tamil'],
          scaffoldBackgroundColor: C.ground,
          colorScheme: ColorScheme.fromSeed(seedColor: C.navy, primary: C.navy, secondary: C.yellow),
          textTheme: ThemeData.light()
              .textTheme
              .apply(fontFamily: 'Outfit', bodyColor: C.navy, displayColor: C.navy),
        ),
        // The first route comes from the phone: '/', '/alert' from a notification or '/shared' from Google Maps.
        routes: {
          '/': (_) => welcomed ? const HomeScreen() : const WelcomeScreen(),
          '/home': (_) => const HomeScreen(),
          '/alert': (_) => const AlertScreen(),
          '/shared': (_) => const MapScreen(shared: true),
          '/settings': (_) => const SettingsScreen(),
          '/ai': (_) => const AiScreen(),
          '/ai-setup': (_) => const AiSetupScreen(),
        },
      );
  }
}
