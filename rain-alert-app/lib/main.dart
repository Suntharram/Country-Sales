import 'package:material_ui/material_ui.dart';

import 'ai.dart';
import 'alert.dart';
import 'design.dart';
import 'home.dart';
import 'phone.dart';
import 'settings.dart';
import 'welcome.dart';

final _navigator = GlobalKey<NavigatorState>();

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  final state = await Phone.state();
  Phone.onOpenAlert(() => _navigator.currentState?.pushNamed('/alert'));
  runApp(RainAlertApp(welcomed: state['welcomed'] as bool));
}

class RainAlertApp extends StatelessWidget {
  const RainAlertApp({super.key, required this.welcomed});

  final bool welcomed;

  @override
  Widget build(BuildContext context) => MaterialApp(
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
        // The first route comes from the phone: '/', or '/alert' from a notification.
        routes: {
          '/': (_) => welcomed ? const HomeScreen() : const WelcomeScreen(),
          '/home': (_) => const HomeScreen(),
          '/alert': (_) => const AlertScreen(),
          '/settings': (_) => const SettingsScreen(),
          '/ai': (_) => const AiScreen(),
          '/ai-setup': (_) => const AiSetupScreen(),
        },
      );
}
