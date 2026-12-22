import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'main.dart';
import 'home_screen.dart';

class LoginScreen extends StatefulWidget {
  const LoginScreen({super.key});
  @override
  State<LoginScreen> createState() => _LoginScreenState();
}
class _LoginScreenState extends State<LoginScreen> {
  static const channel = MethodChannel('in.qorz.customer/auth');
  static const storage = FlutterSecureStorage();
  final phone = TextEditingController();
  final otp = TextEditingController();
  bool otpVisible = false, busy = false, verified = false;
  String requestId = '', message = '';
  bool messageError = false;
  Timer? resendTimer;
  int resendSeconds = 0;
  @override
  void initState() {
    super.initState();
    channel.setMethodCallHandler((call) async {
      if (call.method == 'otpReceived' && call.arguments is String) {
        final code = call.arguments as String;
        if (RegExp(r'^\d{4}$').hasMatch(code) && mounted && !verified) {
          otp.value = TextEditingValue(text: code, selection: TextSelection.collapsed(offset: code.length));
          await verifyOtp();
        }
      } else if (call.method == 'smsRetrieverTimeout' && mounted && otpVisible) {
        showMessage('Automatic SMS detection timed out. Enter the OTP manually.');
      }
    });
  }
  @override
  void dispose() { resendTimer?.cancel(); phone.dispose(); otp.dispose(); super.dispose(); }
  Future<void> sendOtp() async {
    final number = phone.text.trim();
    if (!RegExp(r'^[6-9][0-9]{9}$').hasMatch(number)) { showMessage('Enter a valid 10-digit mobile number.', error: true); return; }
    setState(() { busy = true; message = ''; });
    try {
      await channel.invokeMethod('startSmsRetriever').timeout(const Duration(seconds: 10));
      final result = await channel.invokeMapMethod<String, dynamic>('sendOtp', {'phone': number}).timeout(const Duration(seconds: 40), onTimeout: () => throw TimeoutException('OTP request timed out. Please try again.'));
      if (result == null || result['ok'] != true) throw Exception(result?['message'] ?? 'Unable to send SMS OTP.');
      requestId = result['reqId']?.toString() ?? '';
      if (requestId.isEmpty) throw Exception('MSG91 did not return an OTP request ID.');
      setState(() { otpVisible = true; otp.clear(); });
      showMessage('4-digit SMS OTP sent to +91 $number'); startResendTimer();
    } on PlatformException catch (e) { showMessage(e.message ?? 'SMS auto-detection could not start. Enter OTP manually.', error: true); }
      catch (e) { showMessage(e.toString().replaceFirst('Exception: ', ''), error: true); }
    finally { if (mounted) setState(() => busy = false); }
  }
  Future<void> verifyOtp() async {
    if (busy || verified) return;
    final code = otp.text.replaceAll(RegExp(r'\D'), '');
    if (code.length != 4) return;
    setState(() { busy = true; message = ''; });
    try {
      final result = await channel.invokeMapMethod<String, dynamic>('verifyOtp', {'phone': phone.text.trim(), 'reqId': requestId, 'otp': code}).timeout(const Duration(seconds: 45), onTimeout: () => throw TimeoutException('Login verification is taking too long. Check your connection and tap VERIFY & LOGIN to retry.'));
      if (result == null || result['ok'] != true) throw Exception(result?['message'] ?? 'OTP verification failed.');
      final access = result['accessToken']?.toString() ?? '';
      final refresh = result['refreshToken']?.toString() ?? '';
      final userId = result['userId']?.toString() ?? '';
      if (access.isEmpty || refresh.isEmpty || userId.isEmpty) throw Exception('QORZ login session is incomplete.');
      await storage.write(key: 'customer_access_token', value: access);
      await storage.write(key: 'customer_refresh_token', value: refresh);
      await storage.write(key: 'customer_user_id', value: userId);
      await storage.write(key: 'customer_phone', value: phone.text.trim());
      verified = true;
      if (mounted) Navigator.of(context).pushAndRemoveUntil(MaterialPageRoute(builder: (_) => const HomeScreen()), (_) => false);
    } on PlatformException catch (e) { showMessage(e.message ?? 'OTP verification failed.', error: true); }
      catch (e) { showMessage(e.toString().replaceFirst('Exception: ', ''), error: true); }
    finally { if (mounted) setState(() => busy = false); }
  }
  void startResendTimer() {
    resendTimer?.cancel(); setState(() => resendSeconds = 60);
    resendTimer = Timer.periodic(const Duration(seconds: 1), (timer) {
      if (!mounted) { timer.cancel(); return; }
      if (resendSeconds <= 1) { timer.cancel(); setState(() => resendSeconds = 0); }
      else setState(() => resendSeconds--);
    });
  }
  void showMessage(String text, {bool error = false}) { if (!mounted) return; setState(() { message = text; messageError = error; }); }
  @override
  Widget build(BuildContext context) {
    return Scaffold(
      body: Stack(
        children: [
          const QorzBackdrop(),
          SafeArea(
            child: LayoutBuilder(
              builder: (context, constraints) => SingleChildScrollView(
                padding: const EdgeInsets.symmetric(horizontal: 24, vertical: 20),
                child: ConstrainedBox(
                  constraints: BoxConstraints(minHeight: constraints.maxHeight - 40),
                  child: Center(
                    child: ConstrainedBox(
                      constraints: const BoxConstraints(maxWidth: 440),
                      child: Column(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          Image.asset(
                            'assets/qorz_uploaded_logo.png',
                            height: 42,
                            width: 100,
                            fit: BoxFit.contain,
                            errorBuilder: (_, __, ___) => const Text(
                              'QORZ',
                              style: TextStyle(fontSize: 28, fontWeight: FontWeight.w900, color: qorzOrange),
                            ),
                          ),
                          const SizedBox(height: 22),
                          Container(
                            width: double.infinity,
                            padding: const EdgeInsets.all(24),
                            decoration: BoxDecoration(
                              gradient: const LinearGradient(
                                begin: Alignment.topLeft,
                                end: Alignment.bottomRight,
                                colors: [Colors.white, Color(0xFFFFFEFC), Color(0xFFFFF9F1)],
                              ),
                              borderRadius: BorderRadius.circular(30),
                              border: Border.all(color: const Color(0xFFFFE5CF), width: 1.25),
                              boxShadow: [
                                BoxShadow(color: qorzOrange.withValues(alpha: .20), blurRadius: 38, spreadRadius: 1, offset: const Offset(0, 20)),
                                const BoxShadow(color: Color(0x247A4B2A), blurRadius: 16, offset: Offset(0, 9)),
                                const BoxShadow(color: Colors.white, blurRadius: 3, spreadRadius: -1, offset: Offset(-3, -3)),
                              ],
                            ),
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.stretch,
                              children: [
                                const Text('Mobile Number', style: TextStyle(fontWeight: FontWeight.w700, color: qorzInk)),
                                const SizedBox(height: 10),
                                TextField(
                                  controller: phone,
                                  enabled: !otpVisible && !busy,
                                  keyboardType: TextInputType.phone,
                                  maxLength: 10,
                                  inputFormatters: [FilteringTextInputFormatter.digitsOnly, LengthLimitingTextInputFormatter(10)],
                                  decoration: _decoration('10-digit mobile number', prefix: '+91'),
                                ),
                                AnimatedSize(
                                  duration: const Duration(milliseconds: 420),
                                  curve: Curves.easeOutCubic,
                                  child: otpVisible
                                      ? Column(
                                          children: [
                                            const SizedBox(height: 18),
                                            const Align(
                                              alignment: Alignment.centerLeft,
                                              child: Text('4-Digit SMS OTP', style: TextStyle(fontWeight: FontWeight.w700, color: qorzInk)),
                                            ),
                                            const SizedBox(height: 10),
                                            TextField(
                                              controller: otp,
                                              autofocus: true,
                                              keyboardType: TextInputType.number,
                                              maxLength: 4,
                                              textAlign: TextAlign.center,
                                              textAlignVertical: TextAlignVertical.center,
                                              inputFormatters: [FilteringTextInputFormatter.digitsOnly, LengthLimitingTextInputFormatter(4)],
                                              onChanged: (value) {
                                                if (value.length == 4) verifyOtp();
                                              },
                                              decoration: _decoration('Enter 4-digit OTP'),
                                              style: const TextStyle(fontSize: 22, fontWeight: FontWeight.w800, letterSpacing: 9),
                                            ),
                                            Align(
                                              alignment: Alignment.centerRight,
                                              child: TextButton(
                                                onPressed: resendSeconds == 0 && !busy ? sendOtp : null,
                                                child: Text(
                                                  resendSeconds == 0 ? 'Resend OTP' : 'Resend in ${resendSeconds}s',
                                                  style: const TextStyle(color: qorzOrange, fontWeight: FontWeight.w700),
                                                ),
                                              ),
                                            ),
                                          ],
                                        )
                                      : const SizedBox.shrink(),
                                ),
                                if (message.isNotEmpty)
                                  Padding(
                                    padding: const EdgeInsets.only(top: 12),
                                    child: Text(
                                      message,
                                      textAlign: TextAlign.center,
                                      style: TextStyle(fontSize: 12, color: messageError ? qorzRed : const Color(0xFF27824A)),
                                    ),
                                  ),
                                const SizedBox(height: 14),
                                _LoginButton(
                                  label: otpVisible ? 'VERIFY & LOGIN' : 'LOGIN',
                                  loading: busy,
                                  onPressed: busy ? null : (otpVisible ? verifyOtp : sendOtp),
                                ),
                              ],
                            ),
                          ),
                          const SizedBox(height: 22),
                          const Text(
                            'By continuing, you agree to Terms & Privacy',
                            textAlign: TextAlign.center,
                            style: TextStyle(fontSize: 11, color: Color(0xFF766D65)),
                          ),
                        ],
                      ),
                    ),
                  ),
                ),
              ),
            ),
          ),
        ],
      ),
    );
  }

  InputDecoration _decoration(String label, {String? prefix}) => InputDecoration(labelText: label, prefixText: prefix == null ? null : '$prefix  ', filled: true,
    fillColor: Colors.white, contentPadding: const EdgeInsets.symmetric(horizontal: 16, vertical: 17),
    border: OutlineInputBorder(borderRadius: BorderRadius.circular(16), borderSide: const BorderSide(color: Color(0xFFF0E2D3))),
    enabledBorder: OutlineInputBorder(borderRadius: BorderRadius.circular(16), borderSide: const BorderSide(color: Color(0xFFF0E2D3))),
    focusedBorder: OutlineInputBorder(borderRadius: BorderRadius.circular(16), borderSide: const BorderSide(color: qorzOrange, width: 1.7)), counterText: '');
}
class _LoginButton extends StatefulWidget {
  const _LoginButton({
    required this.label,
    required this.loading,
    required this.onPressed,
  });

  final String label;
  final bool loading;
  final VoidCallback? onPressed;

  @override
  State<_LoginButton> createState() => _LoginButtonState();
}

class _LoginButtonState extends State<_LoginButton> {
  bool pressed = false;

  @override
  Widget build(BuildContext context) {
    return GestureDetector(
      onTapDown: (_) => setState(() => pressed = true),
      onTapCancel: () => setState(() => pressed = false),
      onTapUp: (_) => setState(() => pressed = false),
      child: AnimatedScale(
        scale: pressed ? 0.975 : 1,
        duration: const Duration(milliseconds: 110),
        child: SizedBox(
          height: 56,
          child: DecoratedBox(
            decoration: BoxDecoration(
              gradient: const LinearGradient(
                colors: [qorzOrange, Color(0xFFFF8A24)],
              ),
              borderRadius: BorderRadius.circular(17),
              boxShadow: [
                BoxShadow(
                  color: qorzOrange.withValues(alpha: 0.28),
                  blurRadius: 16,
                  offset: const Offset(0, 8),
                ),
              ],
            ),
            child: Material(
              color: Colors.transparent,
              child: InkWell(
                borderRadius: BorderRadius.circular(17),
                onTap: widget.onPressed,
                child: Center(
                  child: widget.loading
                      ? const SizedBox(
                          width: 22,
                          height: 22,
                          child: CircularProgressIndicator(
                            strokeWidth: 2,
                            color: Colors.white,
                          ),
                        )
                      : Text(
                          widget.label,
                          style: const TextStyle(
                            color: Colors.white,
                            fontWeight: FontWeight.w900,
                            letterSpacing: 0.8,
                          ),
                        ),
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }
}
