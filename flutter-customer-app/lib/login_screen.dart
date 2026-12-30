import 'dart:async';
import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:http/http.dart' as http;
import 'package:sendotp_flutter_sdk/sendotp_flutter_sdk.dart';

import 'main.dart';
import 'design_system.dart';
import 'home_screen.dart';

final http.Client _qorzHttp = http.Client();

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
  bool widgetReady = false;
  String requestId = '', message = '';
  String? pendingSmsCode;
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
          if (!otpVisible || busy || requestId.isEmpty) {
            pendingSmsCode = code;
            return;
          }
          otp.value = TextEditingValue(
            text: code,
            selection: TextSelection.collapsed(offset: code.length),
          );
          await verifyOtp();
        }
      } else if (call.method == 'smsRetrieverTimeout' && mounted && otpVisible) {
        showMessage('Automatic SMS detection timed out. Enter the OTP manually.');
      }
    });
  }

  @override
  void dispose() {
    resendTimer?.cancel();
    phone.dispose();
    otp.dispose();
    channel.setMethodCallHandler(null);
    super.dispose();
  }

  // MSG91 client side: initialize widget once with widgetId + tokenAuth.
  Future<void> ensureWidget() async {
    if (widgetReady) return;
    final res = await _qorzHttp
        .get(Uri.parse('https://customer.qorz.in/api/customer/whatsapp-widget/config'))
        .timeout(const Duration(seconds: 20));
    final data = jsonDecode(res.body) as Map<String, dynamic>;
    final widgetId = data['widgetId']?.toString() ?? '';
    final tokenAuth = data['tokenAuth']?.toString() ?? '';
    if (res.statusCode < 200 || res.statusCode > 299 || widgetId.isEmpty || tokenAuth.isEmpty) {
      throw Exception(data['error']?.toString() ?? 'MSG91 configuration failed.');
    }
    OTPWidget.initializeWidget(widgetId, tokenAuth);
    widgetReady = true;
  }

  String findValue(dynamic value, List<String> keys) {
    if (value is Map) {
      for (final key in keys) {
        final found = value[key]?.toString() ?? '';
        if (found.isNotEmpty) return found;
      }
      for (final entry in value.values) {
        final found = findValue(entry, keys);
        if (found.isNotEmpty) return found;
      }
    }
    return '';
  }

  String findJwt(dynamic value) {
    if (value is String && value.split('.').length == 3 && value.length >= 20) {
      return value;
    }
    if (value is Map) {
      for (final entry in value.values) {
        final found = findJwt(entry);
        if (found.isNotEmpty) return found;
      }
    }
    if (value is List) {
      for (final entry in value) {
        final found = findJwt(entry);
        if (found.isNotEmpty) return found;
      }
    }
    return '';
  }

  Future<void> sendOtp() async {
    final number = phone.text.trim();
    if (!RegExp(r'^[6-9][0-9]{9}$').hasMatch(number)) {
      showMessage('Enter a valid 10-digit mobile number.', error: true);
      return;
    }
    setState(() {
      busy = true;
      message = '';
    });
    requestId = '';
    pendingSmsCode = null;
    try {
      try {
        await channel.invokeMethod('startSmsRetriever').timeout(const Duration(seconds: 10));
      } catch (_) {}
      await ensureWidget();
      // Client side send. Identifier needs country code without +.
      final response = await OTPWidget.sendOTP({'identifier': '91$number'})
          .timeout(const Duration(seconds: 40));
      final type = findValue(response, ['type']);
      var reqId = findValue(response, ['reqId', 'request_id', 'requestId']);
      if (reqId.isEmpty) {
        final msg = findValue(response, ['message']);
        if (msg.length >= 10 && !msg.contains(' ')) reqId = msg;
      }
      if (type.toLowerCase() == 'error' || reqId.isEmpty) {
        throw Exception(findValue(response, ['message', 'error']).isEmpty
            ? 'MSG91 could not send SMS OTP.'
            : findValue(response, ['message', 'error']));
      }
      requestId = reqId;
      setState(() {
        otpVisible = true;
        otp.clear();
      });
      showMessage('4-digit SMS OTP sent to +91 $number');
      startResendTimer();
    } catch (e) {
      showMessage(e.toString().replaceFirst('Exception: ', ''), error: true);
    } finally {
      if (mounted) {
        setState(() => busy = false);
        final code = pendingSmsCode;
        pendingSmsCode = null;
        if (otpVisible && requestId.isNotEmpty && code != null) {
          otp.value = TextEditingValue(text: code, selection: TextSelection.collapsed(offset: code.length));
          await verifyOtp();
        }
      }
    }
  }

  Future<void> verifyOtp() async {
    if (busy || verified || !otpVisible || requestId.isEmpty) return;
    final code = otp.text.replaceAll(RegExp(r'\D'), '');
    if (code.length != 4) return;
    setState(() {
      busy = true;
      message = '';
    });
    try {
      await ensureWidget();
      final response = await OTPWidget.verifyOTP({'reqId': requestId, 'otp': code})
          .timeout(const Duration(seconds: 40));
      final jwt = findJwt(response);
      if (jwt.isEmpty) {
        final msg = findValue(response, ['message', 'error']);
        throw Exception(msg.isEmpty ? 'OTP verification failed.' : msg);
      }
      final res = await _qorzHttp
          .post(
            Uri.parse('https://customer.qorz.in/api/auth/widget-verify'),
            headers: {'Content-Type': 'application/json'},
            body: jsonEncode({
              'phone': phone.text.trim(),
              'accessToken': jwt,
              'accountType': 'customer',
            }),
          )
          .timeout(const Duration(seconds: 30));
      final data = jsonDecode(res.body) as Map<String, dynamic>;
      if (res.statusCode < 200 || res.statusCode > 299) {
        throw Exception(data['error']?.toString() ?? data['message']?.toString() ?? 'QORZ login failed.');
      }
      final session = data['session'] as Map<String, dynamic>?;
      final access = session?['access_token']?.toString() ?? '';
      final refresh = session?['refresh_token']?.toString() ?? '';
      final userId = data['userId']?.toString() ?? '';
      if (access.isEmpty || refresh.isEmpty || userId.isEmpty) {
        throw Exception('QORZ login session is incomplete.');
      }
      await storage.write(key: 'customer_access_token', value: access);
      await storage.write(key: 'customer_refresh_token', value: refresh);
      await storage.write(key: 'customer_user_id', value: userId);
      await storage.write(key: 'customer_phone', value: phone.text.trim());
      verified = true;
      if (mounted) {
        Navigator.of(context).pushAndRemoveUntil(
          MaterialPageRoute(builder: (_) => const HomeScreen()),
          (_) => false,
        );
      }
    } catch (e) {
      showMessage(e.toString().replaceFirst('Exception: ', ''), error: true);
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  void startResendTimer() {
    resendTimer?.cancel();
    setState(() => resendSeconds = 30);
    resendTimer = Timer.periodic(const Duration(seconds: 1), (timer) {
      if (!mounted) {
        timer.cancel();
        return;
      }
      if (resendSeconds <= 1) {
        timer.cancel();
        setState(() => resendSeconds = 0);
      } else {
        setState(() => resendSeconds--);
      }
    });
  }

  void showMessage(String text, {bool error = false}) {
    if (!mounted) return;
    setState(() {
      message = text;
      messageError = error;
    });
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: QorzDesign.canvas,
      body: Stack(
        children: [
          Positioned(
            top: -100,
            right: -105,
            child: Container(
              width: 260,
              height: 260,
              decoration: BoxDecoration(
                shape: BoxShape.circle,
                color: QorzDesign.gold.withValues(alpha: .12),
              ),
            ),
          ),
          Positioned(
            bottom: -150,
            left: -115,
            child: Container(
              width: 300,
              height: 300,
              decoration: BoxDecoration(
                shape: BoxShape.circle,
                color: QorzDesign.orange.withValues(alpha: .07),
              ),
            ),
          ),
          SafeArea(
            child: LayoutBuilder(
              builder: (context, constraints) => SingleChildScrollView(
                padding: const EdgeInsets.symmetric(horizontal: 24, vertical: 28),
                child: ConstrainedBox(
                  constraints: BoxConstraints(minHeight: constraints.maxHeight - 56),
                  child: Center(
                    child: ConstrainedBox(
                      constraints: const BoxConstraints(maxWidth: 440),
                      child: Column(
                        mainAxisAlignment: MainAxisAlignment.center,
                        crossAxisAlignment: CrossAxisAlignment.stretch,
                        children: [
                          Center(
                            child: Image.asset(
                              'assets/qorz_tm_only_logo.png',
                              height: 92,
                              width: 210,
                              fit: BoxFit.contain,
                              errorBuilder: (_, __, ___) => const Text(
                                'QORZ',
                                textAlign: TextAlign.center,
                                style: TextStyle(
                                  fontSize: 34,
                                  fontWeight: FontWeight.w900,
                                  color: QorzDesign.orange,
                                ),
                              ),
                            ),
                          ),
                          const SizedBox(height: 26),
                          Text(
                            otpVisible ? 'Verify your number' : 'Welcome to QORZ',
                            textAlign: TextAlign.center,
                            style: Theme.of(context).textTheme.headlineMedium,
                          ),
                          const SizedBox(height: 8),
                          Text(
                            otpVisible
                                ? 'Enter the 4-digit code sent to your mobile number.'
                                : 'Your next ride starts here. Sign in with your mobile number.',
                            textAlign: TextAlign.center,
                            style: Theme.of(context).textTheme.bodyMedium,
                          ),
                          const SizedBox(height: 26),
                          Container(
                            padding: const EdgeInsets.all(22),
                            decoration: BoxDecoration(
                              color: QorzDesign.surface,
                              borderRadius: BorderRadius.circular(26),
                              border: Border.all(color: QorzDesign.border),
                              boxShadow: [
                                BoxShadow(
                                  color: QorzDesign.ink.withValues(alpha: .055),
                                  blurRadius: 30,
                                  offset: const Offset(0, 12),
                                ),
                              ],
                            ),
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.stretch,
                              children: [
                                const Text(
                                  'Mobile Number',
                                  style: TextStyle(
                                    color: QorzDesign.ink,
                                    fontSize: 13,
                                    fontWeight: FontWeight.w700,
                                  ),
                                ),
                                const SizedBox(height: 9),
                                TextField(
                                  controller: phone,
                                  enabled: !otpVisible && !busy,
                                  keyboardType: TextInputType.phone,
                                  maxLength: 10,
                                  inputFormatters: [
                                    FilteringTextInputFormatter.digitsOnly,
                                    LengthLimitingTextInputFormatter(10),
                                  ],
                                  decoration: _decoration(
                                    '10-digit mobile number',
                                    prefix: '+91',
                                  ),
                                ),
                                AnimatedSize(
                                  duration: const Duration(milliseconds: 300),
                                  curve: Curves.easeOutCubic,
                                  child: otpVisible
                                      ? Column(
                                          crossAxisAlignment: CrossAxisAlignment.stretch,
                                          children: [
                                            const SizedBox(height: 14),
                                            const Text(
                                              '4-Digit SMS OTP',
                                              style: TextStyle(
                                                color: QorzDesign.ink,
                                                fontSize: 13,
                                                fontWeight: FontWeight.w700,
                                              ),
                                            ),
                                            const SizedBox(height: 9),
                                            TextField(
                                              controller: otp,
                                              autofocus: true,
                                              keyboardType: TextInputType.number,
                                              maxLength: 4,
                                              textAlign: TextAlign.center,
                                              textAlignVertical: TextAlignVertical.center,
                                              inputFormatters: [
                                                FilteringTextInputFormatter.digitsOnly,
                                                LengthLimitingTextInputFormatter(4),
                                              ],
                                              onChanged: (value) {
                                                if (value.length == 4) verifyOtp();
                                              },
                                              decoration: _decoration('Enter 4-digit OTP'),
                                              style: const TextStyle(
                                                color: QorzDesign.ink,
                                                fontSize: 23,
                                                fontWeight: FontWeight.w800,
                                                letterSpacing: 10,
                                              ),
                                            ),
                                            Align(
                                              alignment: Alignment.centerRight,
                                              child: TextButton(
                                                onPressed: resendSeconds == 0 && !busy ? sendOtp : null,
                                                style: TextButton.styleFrom(
                                                  foregroundColor: QorzDesign.orange,
                                                  textStyle: const TextStyle(fontWeight: FontWeight.w700),
                                                ),
                                                child: Text(
                                                  resendSeconds == 0
                                                      ? 'Resend OTP'
                                                      : 'Resend in ${resendSeconds}s',
                                                ),
                                              ),
                                            ),
                                          ],
                                        )
                                      : const SizedBox.shrink(),
                                ),
                                if (message.isNotEmpty)
                                  Container(
                                    margin: const EdgeInsets.only(top: 12, bottom: 4),
                                    padding: const EdgeInsets.all(12),
                                    decoration: BoxDecoration(
                                      color: messageError
                                          ? QorzDesign.red.withValues(alpha: .07)
                                          : QorzDesign.success.withValues(alpha: .07),
                                      borderRadius: BorderRadius.circular(12),
                                    ),
                                    child: Text(
                                      message,
                                      textAlign: TextAlign.center,
                                      style: TextStyle(
                                        fontSize: 12,
                                        height: 1.4,
                                        color: messageError ? QorzDesign.red : QorzDesign.success,
                                        fontWeight: FontWeight.w600,
                                      ),
                                    ),
                                  ),
                                const SizedBox(height: 12),
                                QorzPrimaryButton(
                                  label: otpVisible ? 'VERIFY & LOGIN' : 'SEND OTP',
                                  loading: busy,
                                  onPressed: busy ? null : (otpVisible ? verifyOtp : sendOtp),
                                  icon: otpVisible ? Icons.verified_rounded : Icons.arrow_forward_rounded,
                                ),
                                if (otpVisible) ...[
                                  const SizedBox(height: 8),
                                  TextButton(
                                    onPressed: busy ? null : () {
                                      setState(() {
                                        otpVisible = false;
                                        otp.clear();
                                        message = '';
                                        requestId = '';
                                      });
                                    },
                                    child: const Text(
                                      'Change mobile number',
                                      style: TextStyle(
                                        color: QorzDesign.muted,
                                        fontWeight: FontWeight.w600,
                                      ),
                                    ),
                                  ),
                                ],
                              ],
                            ),
                          ),
                          const SizedBox(height: 22),
                          const Text(
                            'By continuing, you agree to Terms & Privacy',
                            textAlign: TextAlign.center,
                            style: TextStyle(
                              fontSize: 11,
                              color: QorzDesign.muted,
                              height: 1.4,
                            ),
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

  InputDecoration _decoration(String label, {String? prefix}) => InputDecoration(
        hintText: label,
        prefixText: prefix == null ? null : '$prefix ',
        filled: true,
        fillColor: const Color(0xFFFFFEFC),
        contentPadding: const EdgeInsets.symmetric(horizontal: 16, vertical: 17),
        border: OutlineInputBorder(
          borderRadius: BorderRadius.circular(QorzDesign.radiusControl),
          borderSide: const BorderSide(color: QorzDesign.border),
        ),
        enabledBorder: OutlineInputBorder(
          borderRadius: BorderRadius.circular(QorzDesign.radiusControl),
          borderSide: const BorderSide(color: QorzDesign.border),
        ),
        focusedBorder: OutlineInputBorder(
          borderRadius: BorderRadius.circular(QorzDesign.radiusControl),
          borderSide: const BorderSide(color: QorzDesign.orange, width: 1.6),
        ),
        counterText: '',
      );
}
