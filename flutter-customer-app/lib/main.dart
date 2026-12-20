import 'package:flutter/material.dart';
import 'splash_screen.dart';
const qorzCream = Color(0xFFFFF8E7);
const qorzOrange = Color(0xFFFF6B00);
const qorzGold = Color(0xFFFFC247);
const qorzRed = Color(0xFFE94B35);
const qorzInk = Color(0xFF29231F);
void main() { WidgetsFlutterBinding.ensureInitialized(); runApp(const QorzApp()); }
class QorzApp extends StatelessWidget {
  const QorzApp({super.key});
  @override
  Widget build(BuildContext context) => MaterialApp(
    title: 'QORZ', debugShowCheckedModeBanner: false,
    theme: ThemeData(useMaterial3: true, scaffoldBackgroundColor: qorzCream,
      colorScheme: ColorScheme.fromSeed(seedColor: qorzOrange), fontFamily: 'Roboto'),
    home: const SplashScreen(),
  );
}
