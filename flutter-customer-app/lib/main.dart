import 'dart:async';

import 'package:flutter/material.dart';
import 'package:firebase_core/firebase_core.dart';
import 'package:firebase_messaging/firebase_messaging.dart';
import 'customer_push_service.dart';
import 'splash_screen.dart';
import 'design_system.dart';
import 'customer_startup_cache.dart';
const qorzCream = QorzDesign.cream;
const qorzOrange = QorzDesign.orange;
const qorzGold = QorzDesign.gold;
const qorzRed = QorzDesign.red;
const qorzInk = QorzDesign.ink;
Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  await Firebase.initializeApp();
  FirebaseMessaging.onBackgroundMessage(qorzFirebaseMessagingBackgroundHandler);
  // Begin authenticated data warm-up while the existing splash screen is visible.
  unawaited(CustomerStartupCache.preload());
  runApp(const QorzApp());
}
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
    theme: QorzDesign.lightTheme().copyWith(
      cardTheme: CardThemeData(
        color: Colors.white,
        elevation: 0,
        margin: EdgeInsets.zero,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(20),
          side: const BorderSide(color: QorzDesign.border),
        ),
      ),
      bottomSheetTheme: const BottomSheetThemeData(
        backgroundColor: Colors.white,
        surfaceTintColor: Colors.transparent,
        modalBackgroundColor: Colors.white,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.vertical(top: Radius.circular(24)),
        ),
      ),
      dialogTheme: DialogThemeData(
        backgroundColor: Colors.white,
        surfaceTintColor: Colors.transparent,
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(24)),
      ),
      filledButtonTheme: FilledButtonThemeData(
        style: FilledButton.styleFrom(
          minimumSize: const Size(0, 52),
          shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14)),
          textStyle: const TextStyle(fontWeight: FontWeight.w800),
        ),
      ),
      outlinedButtonTheme: OutlinedButtonThemeData(
        style: OutlinedButton.styleFrom(
          minimumSize: const Size(0, 50),
          shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14)),
          side: const BorderSide(color: QorzDesign.border),
          textStyle: const TextStyle(fontWeight: FontWeight.w700),
        ),
      ),
      textButtonTheme: TextButtonThemeData(
        style: TextButton.styleFrom(
          foregroundColor: QorzDesign.orange,
          minimumSize: const Size(44, 44),
          shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(12)),
          textStyle: const TextStyle(fontWeight: FontWeight.w700),
        ),
      ),
      listTileTheme: const ListTileThemeData(
        iconColor: QorzDesign.muted,
        textColor: QorzDesign.ink,
        minVerticalPadding: 8,
        contentPadding: EdgeInsets.symmetric(horizontal: 16, vertical: 4),
      ),
      dividerTheme: const DividerThemeData(
        color: QorzDesign.border,
        thickness: 1,
        space: 1,
      ),
      progressIndicatorTheme: const ProgressIndicatorThemeData(
        color: QorzDesign.orange,
        linearTrackColor: Color(0xFFFFE8D7),
        circularTrackColor: Color(0xFFFFE8D7),
      ),
      iconTheme: const IconThemeData(color: QorzDesign.ink),
      textSelectionTheme: const TextSelectionThemeData(
        cursorColor: QorzDesign.orange,
        selectionColor: Color(0x55FFC247),
        selectionHandleColor: QorzDesign.orange,
      ),
      bottomNavigationBarTheme: const BottomNavigationBarThemeData(
        type: BottomNavigationBarType.fixed,
        selectedItemColor: QorzDesign.orange,
        unselectedItemColor: QorzDesign.muted,
        showUnselectedLabels: true,
        elevation: 0,
        backgroundColor: Colors.white,
      ),
    ),
    home: const SplashScreen(),
  );
}
