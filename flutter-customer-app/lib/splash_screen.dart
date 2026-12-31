import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'main.dart';
import 'login_screen.dart';
import 'home_screen.dart';
import 'customer_data_service.dart';

class SplashScreen extends StatefulWidget {
  const SplashScreen({super.key});
  @override
  State<SplashScreen> createState() => _SplashScreenState();
}
class _SplashScreenState extends State<SplashScreen> with SingleTickerProviderStateMixin {
  late final AnimationController intro = AnimationController(vsync: this, duration: const Duration(milliseconds: 1250))..forward();
  late final Animation<double> scale = CurvedAnimation(parent: intro, curve: Curves.easeOutCubic);
  late final Animation<double> fade = CurvedAnimation(parent: intro, curve: Curves.easeInOut);
  @override
  void initState() {
    super.initState();
    unawaited(_preloadSignedInCustomer());
    SystemChrome.setSystemUIOverlayStyle(const SystemUiOverlayStyle(statusBarColor: qorzCream,
      statusBarIconBrightness: Brightness.dark, systemNavigationBarColor: qorzCream,
      systemNavigationBarIconBrightness: Brightness.dark));
    Timer(const Duration(milliseconds: 3800), () async {
      if (!mounted) return;
      const storage = FlutterSecureStorage();
      var hasSession = false;
      try {
        final access = await storage.read(key: 'customer_access_token');
        final refresh = await storage.read(key: 'customer_refresh_token');
        final userId = await storage.read(key: 'customer_user_id');
        hasSession = (access?.isNotEmpty ?? false) &&
            (refresh?.isNotEmpty ?? false) &&
            (userId?.isNotEmpty ?? false);
      } catch (_) {
        hasSession = false;
      }
      if (!mounted) return;
      Navigator.of(context).pushReplacement(PageRouteBuilder(
        pageBuilder: (_, animation, __) => hasSession ? const HomeScreen() : const LoginScreen(),
        transitionsBuilder: (_, animation, __, child) => FadeTransition(opacity: animation, child: child),
        transitionDuration: const Duration(milliseconds: 550)));
    });
  }
  Future<void> _preloadSignedInCustomer() async {
    try {
      const storage = FlutterSecureStorage();
      final access = await storage.read(key: 'customer_access_token');
      final refresh = await storage.read(key: 'customer_refresh_token');
      final userId = await storage.read(key: 'customer_user_id');
      if ((access?.isNotEmpty ?? false) &&
          (refresh?.isNotEmpty ?? false) &&
          (userId?.isNotEmpty ?? false)) {
        await CustomerDataService().preloadForStartup();
      }
    } catch (_) {
      // Home performs its normal first-load path if startup preloading is unavailable.
    }
  }

  @override
  void dispose() { intro.dispose(); super.dispose(); }
  @override
  Widget build(BuildContext context) {
    return Scaffold(
      body: Stack(
        children: [
          const Positioned.fill(
            child: DecoratedBox(
              decoration: BoxDecoration(
                gradient: LinearGradient(
                  begin: Alignment.topLeft,
                  end: Alignment.bottomRight,
                  colors: [Color(0xFFFFFDF7), qorzCream, Color(0xFFFFEAD2)],
                ),
              ),
            ),
          ),
          Positioned(
            top: -110,
            right: -90,
            child: Container(width: 280, height: 280,
              decoration: BoxDecoration(shape: BoxShape.circle, color: qorzGold.withValues(alpha: .22),
                boxShadow: [BoxShadow(color: qorzGold.withValues(alpha: .22), blurRadius: 70, spreadRadius: 20)])),
          ),
          Positioned(
            bottom: -130,
            left: -100,
            child: Container(width: 310, height: 310,
              decoration: BoxDecoration(shape: BoxShape.circle, color: qorzRed.withValues(alpha: .10),
                boxShadow: [BoxShadow(color: qorzRed.withValues(alpha: .10), blurRadius: 70, spreadRadius: 20)])),
          ),
          Center(
            child: AnimatedBuilder(
              animation: intro,
              builder: (context, _) {
                final progress = scale.value;
                return Opacity(
                  opacity: fade.value,
                  child: Transform.translate(
                    offset: Offset(0, 18 * (1 - progress)),
                    child: Transform.scale(
                      scale: .94 + (.06 * progress),
                      child: Column(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          Image.asset(
                            'assets/qorz_tm_only_logo.png',
                            width: double.infinity,
                            height: 276,
                            fit: BoxFit.contain,
                            errorBuilder: (_, __, ___) => const Text(
                              'QORZ',
                              style: TextStyle(fontSize: 48, fontWeight: FontWeight.w900, color: qorzOrange),
                            ),
                          ),
                          const SizedBox(height: 12),
                          const Text(
                            'Your Ride Your Fun, Just QORZ It',
                            style: TextStyle(
                              color: qorzInk,
                              fontSize: 14,
                              letterSpacing: .35,
                              fontWeight: FontWeight.w600,
                            ),
                          ),
                          const SizedBox(height: 34),
                          SizedBox(
                            width: 34,
                            height: 3,
                            child: ClipRRect(
                              borderRadius: BorderRadius.circular(5),
                              child: const LinearProgressIndicator(
                                color: qorzOrange,
                                backgroundColor: Color(0xFFFFE1C5),
                              ),
                            ),
                          ),
                        ],
                      ),
                    ),
                  ),
                );
              },
            ),
          ),
        ],
      ),
    );
  }
}
