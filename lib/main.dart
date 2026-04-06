import 'package:flutter/material.dart';

import 'src/app.dart';
import 'src/di/injection.dart';
import 'src/presentation/screens/welcome/welcome_screen.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  await configureDependencies();

  runApp(
    MaterialApp(
      debugShowCheckedModeBanner: false,
      title: 'Smart Threat Detection',
      theme: ThemeData(
        brightness: Brightness.dark,
        scaffoldBackgroundColor: Colors.black,
        useMaterial3: true,
        colorScheme: const ColorScheme.dark(
          primary: Colors.red,
          secondary: Colors.redAccent,
        ),
      ),
      home: const WelcomeScreen(),
    ),
  );
}
