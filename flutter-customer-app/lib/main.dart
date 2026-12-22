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
        // Preserve the requested cream upper 60% and soft orange lower 40%
        // across Login, OTP and Home screens. The splash uses its own design.
        Positioned(
          left: 0,
          right: 0,
          bottom: 0,
          height: height * .40,
          child: DecoratedBox(
            decoration: BoxDecoration(
              gradient: LinearGradient(
                begin: Alignment.topCenter,
                end: Alignment.bottomCenter,
                colors: [
                  const Color(0xFFFFE1C7).withValues(alpha: .78),
                  const Color(0xFFFFD3B0).withValues(alpha: .88),
                ],
              ),
              borderRadius: const BorderRadius.vertical(
                topLeft: Radius.circular(42),
                topRight: Radius.circular(42),
              ),
            ),
          ),
        ),
      ]),
    );
  }
}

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
