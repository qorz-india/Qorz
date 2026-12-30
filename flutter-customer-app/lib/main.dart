import 'package:flutter/material.dart';
import 'splash_screen.dart';
import 'design_system.dart';
const qorzCream = QorzDesign.cream;
const qorzOrange = QorzDesign.orange;
const qorzGold = QorzDesign.gold;
const qorzRed = QorzDesign.red;
const qorzInk = QorzDesign.ink;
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
                  const Color(0xFFFFC99D).withValues(alpha: .88),
                  const Color(0xFFFFBE88).withValues(alpha: .94),
                ],
              ),
              borderRadius: const BorderRadius.only(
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
    theme: QorzDesign.lightTheme(),
    home: const SplashScreen(),
  );
}
