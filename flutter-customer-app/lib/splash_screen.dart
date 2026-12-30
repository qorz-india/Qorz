import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'main.dart';
import 'design_system.dart';
import 'login_screen.dart';
import 'home_screen.dart';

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
    SystemChrome.setSystemUIOverlayStyle(const SystemUiOverlayStyle(statusBarColor: qorzCream,
      statusBarIconBrightness: Brightness.dark, systemNavigationBarColor: qorzCream,
      systemNavigationBarIconBrightness: Brightness.dark));
    Timer(const Duration(milliseconds: 2600), () async {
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
  @override
  void dispose() { intro.dispose(); super.dispose(); }
  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: QorzDesign.canvas,
      body: Stack(
        children: [
          Positioned(
            top: -115,
            right: -105,
            child: Container(
              width: 300,
              height: 300,
              decoration: BoxDecoration(
                shape: BoxShape.circle,
                color: QorzDesign.gold.withValues(alpha: .13),
              ),
            ),
          ),
          Positioned(
            bottom: -145,
            left: -110,
            child: Container(
              width: 330,
              height: 330,
              decoration: BoxDecoration(
                shape: BoxShape.circle,
                color: QorzDesign.orange.withValues(alpha: .07),
              ),
            ),
          ),
          SafeArea(
            child: Center(
              child: AnimatedBuilder(
                animation: intro,
                builder: (context, _) {
                  final progress = scale.value;
                  return Opacity(
                    opacity: fade.value,
                    child: Transform.translate(
                      offset: Offset(0, 14 * (1 - progress)),
                      child: Transform.scale(
                        scale: .97 + (.03 * progress),
                        child: Padding(
                          padding: const EdgeInsets.symmetric(horizontal: 32),
                          child: Column(
                            mainAxisSize: MainAxisSize.min,
                            children: [
                              Container(
                                width: 184,
                                height: 184,
                                padding: const EdgeInsets.all(18),
                                decoration: BoxDecoration(
                                  color: Colors.white,
                                  borderRadius: BorderRadius.circular(38),
                                  border: Border.all(color: QorzDesign.border),
                                  boxShadow: [
                                    BoxShadow(
                                      color: QorzDesign.ink.withValues(alpha: .06),
                                      blurRadius: 34,
                                      offset: const Offset(0, 16),
                                    ),
                                  ],
                                ),
                                child: Image.asset(
                                  'assets/qorz_tm_only_logo.png',
                                  fit: BoxFit.contain,
                                  errorBuilder: (_, __, ___) => const Center(
                                    child: Text(
                                      'QORZ',
                                      style: TextStyle(
                                        fontSize: 42,
                                        fontWeight: FontWeight.w900,
                                        color: QorzDesign.orange,
                                      ),
                                    ),
                                  ),
                                ),
                              ),
                              const SizedBox(height: 28),
                              const Text(
                                'Your Ride Your Fun, Just QORZ It',
                                textAlign: TextAlign.center,
                                style: TextStyle(
                                  color: QorzDesign.ink,
                                  fontSize: 15,
                                  letterSpacing: .1,
                                  fontWeight: FontWeight.w700,
                                ),
                              ),
                              const SizedBox(height: 9),
                              const Text(
                                'Move better with QORZ',
                                style: TextStyle(
                                  color: QorzDesign.muted,
                                  fontSize: 13,
                                  fontWeight: FontWeight.w500,
                                ),
                              ),
                              const SizedBox(height: 42),
                              SizedBox(
                                width: 42,
                                height: 3,
                                child: ClipRRect(
                                  borderRadius: BorderRadius.circular(5),
                                  child: const LinearProgressIndicator(
                                    color: QorzDesign.orange,
                                    backgroundColor: Color(0xFFFFE8D6),
                                  ),
                                ),
                              ),
                            ],
                          ),
                        ),
                      ),
                    ),
                  );
                },
              ),
            ),
          ),
        ],
      ),
    );
  }
}
