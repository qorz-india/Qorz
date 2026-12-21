import 'package:flutter/material.dart';
import 'splash_screen.dart';
const qorzCream = Color(0xFFFFF8E7);
const qorzOrange = Color(0xFFFF6B00);
const qorzGold = Color(0xFFFFC247);
const qorzRed = Color(0xFFE94B35);
const qorzInk = Color(0xFF29231F);
void main() { WidgetsFlutterBinding.ensureInitialized(); runApp(const QorzApp()); }
class QorzBackdrop extends StatelessWidget {
  const QorzBackdrop({super.key});
  @override
  Widget build(BuildContext context) {
    final height = MediaQuery.sizeOf(context).height;
    return Positioned.fill(
      child: Stack(children: [
        const ColoredBox(color: Color(0xFFFFF8E7)),
        Positioned(
          top: -height * .10, right: -90,
          child: Container(
            width: height * .38, height: height * .38,
            decoration: BoxDecoration(
              shape: BoxShape.circle,
              color: qorzGold.withValues(alpha: .13),
            ),
          ),
        ),
        Positioned(
          left: 0, right: 0, bottom: 0,
          height: height * .40,
          child: DecoratedBox(
            decoration: BoxDecoration(
              gradient: const LinearGradient(
                begin: Alignment.topCenter, end: Alignment.bottomCenter,
                colors: [Color(0xFFFFB15A), Color(0xFFFF6B00)],
              ),
              borderRadius: const BorderRadius.vertical(
                top: Radius.circular(58),
              ),
              boxShadow: [
                BoxShadow(
                  color: qorzOrange.withValues(alpha: .16),
                  blurRadius: 28, offset: const Offset(0, -8),
                ),
              ],
            ),
          ),
        ),
        Positioned(
          left: -90, bottom: height * .12,
          child: Container(
            width: height * .26, height: height * .26,
            decoration: BoxDecoration(
              shape: BoxShape.circle,
              color: Colors.white.withValues(alpha: .10),
            ),
          ),
        ),
      ]),
    );
  }
}
\nclass QorzApp extends StatelessWidget {
  const QorzApp({super.key});
  @override
  Widget build(BuildContext context) => MaterialApp(
    title: 'QORZ', debugShowCheckedModeBanner: false,
    theme: ThemeData(useMaterial3: true, scaffoldBackgroundColor: qorzCream,
      colorScheme: ColorScheme.fromSeed(seedColor: qorzOrange), fontFamily: 'Roboto'),
    home: const SplashScreen(),
  );
}
