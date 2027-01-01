import 'dart:async';
import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:http/http.dart' as http;
import 'customer_push_notifications.dart';

const qorzOrange = Color(0xFFFF6B00);
const qorzCream = Color(0xFFFFF8F0);
const qorzInk = Color(0xFF252525);
const qorzMuted = Color(0xFF5A5A5A);
const apiBase = 'https://qorz.in';
const supabaseUrl = 'https://wuoxlqhjguyvbehfhlot.supabase.co';
const supabaseKey = 'sb_publishable_Is-BYJsAwfGxafN_tt4vLQ_MjNRX7d-';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  await CustomerPushNotifications.initialize();
  runApp(const QorzCustomerApp());
}

class QorzCustomerApp extends StatelessWidget {
  const QorzCustomerApp({super.key});

  @override
  Widget build(BuildContext context) => MaterialApp(
        title: 'QORZ Customer',
        debugShowCheckedModeBanner: false,
        theme: ThemeData(
          useMaterial3: true,
          scaffoldBackgroundColor: qorzCream,
          colorScheme: ColorScheme.fromSeed(seedColor: qorzOrange),
          appBarTheme: const AppBarTheme(
            backgroundColor: Colors.white,
            foregroundColor: qorzInk,
            elevation: 0,
            centerTitle: false,
          ),
          inputDecorationTheme: InputDecorationTheme(
            filled: true,
            fillColor: Colors.white,
            border: OutlineInputBorder(
              borderRadius: BorderRadius.circular(14),
              borderSide: const BorderSide(color: Color(0xFFF1E2D5)),
            ),
            enabledBorder: OutlineInputBorder(
              borderRadius: BorderRadius.circular(14),
              borderSide: const BorderSide(color: Color(0xFFF1E2D5)),
            ),
          ),
        ),
        home: const SessionGate(),
      );
}

class CustomerSession {
  CustomerSession._();
  static const storage = FlutterSecureStorage();
  static const accessKey = 'customer_access_token';
  static const refreshKey = 'customer_refresh_token';
  static const userKey = 'customer_user_id';

  static Future<String?> accessToken() => storage.read(key: accessKey);
  static Future<String?> userId() => storage.read(key: userKey);

  static Future<bool> save(Map<String, dynamic> session, String userId) async {
    final access = session['access_token']?.toString() ?? '';
    final refresh = session['refresh_token']?.toString() ?? '';
    if (access.isEmpty || refresh.isEmpty || userId.isEmpty) return false;
    await storage.write(key: accessKey, value: access);
    await storage.write(key: refreshKey, value: refresh);
    await storage.write(key: userKey, value: userId);
    return true;
  }

  static Future<void> clear() async {
    await storage.delete(key: accessKey);
    await storage.delete(key: refreshKey);
    await storage.delete(key: userKey);
  }
}

class QorzApi {
  static Future<Map<String, dynamic>> authPost(
      String path, Map<String, dynamic> body) async {
    final response = await http
        .post(
          Uri.parse('$apiBase$path'),
          headers: const {'Content-Type': 'application/json', 'Accept': 'application/json'},
          body: jsonEncode(body),
        )
        .timeout(const Duration(seconds: 100));
    final decoded = _decode(response.body);
    if (response.statusCode < 200 || response.statusCode >= 300) {
      throw Exception(decoded['error']?.toString() ??
          decoded['message']?.toString() ??
          'Request failed (${response.statusCode}).');
    }
    return decoded;
  }

  static Future<List<Map<String, dynamic>>> restGet(String path) async {
    final token = await CustomerSession.accessToken();
    if (token == null || token.isEmpty) throw Exception('Please sign in again.');
    final response = await http.get(
      Uri.parse('$supabaseUrl/rest/v1/$path'),
      headers: {
        'apikey': supabaseKey,
        'Authorization': 'Bearer $token',
        'Accept': 'application/json',
      },
    ).timeout(const Duration(seconds: 30));
    if (response.statusCode < 200 || response.statusCode >= 300) {
      throw Exception('QORZ data request failed (${response.statusCode}).');
    }
    final decoded = jsonDecode(response.body);
    if (decoded is List) {
      return decoded.whereType<Map>().map((e) => Map<String, dynamic>.from(e)).toList();
    }
    return [];
  }

  static Future<void> upsertCustomerPushToken(String fcmToken) async {
    final access = await CustomerSession.accessToken();
    final userId = await CustomerSession.userId();
    if (access == null || access.isEmpty || userId == null || userId.isEmpty) {
      throw Exception('Customer session is unavailable for push registration.');
    }
    final uri = Uri.parse('$supabaseUrl/rest/v1/customer_push_tokens')
        .replace(queryParameters: {'on_conflict': 'fcm_token'});
    final response = await http.post(
      uri,
      headers: {
        'apikey': supabaseKey,
        'Authorization': 'Bearer $access',
        'Content-Type': 'application/json',
        'Prefer': 'resolution=merge-duplicates,return=minimal',
      },
      body: jsonEncode({
        'user_id': userId,
        'fcm_token': fcmToken,
        'platform': 'android',
        'updated_at': DateTime.now().toUtc().toIso8601String(),
      }),
    ).timeout(const Duration(seconds: 20));
    if (response.statusCode < 200 || response.statusCode >= 300) {
      throw Exception('Customer push token registration failed (${response.statusCode}).');
    }
  }

  static Future<void> removeCustomerPushToken(String fcmToken) async {
    final access = await CustomerSession.accessToken();
    final userId = await CustomerSession.userId();
    if (access == null || access.isEmpty || userId == null || userId.isEmpty) return;
    final uri = Uri.parse('$supabaseUrl/rest/v1/customer_push_tokens').replace(
      queryParameters: {
        'user_id': 'eq.$userId',
        'fcm_token': 'eq.$fcmToken',
      },
    );
    final response = await http.delete(uri, headers: {
      'apikey': supabaseKey,
      'Authorization': 'Bearer $access',
      'Accept': 'application/json',
    }).timeout(const Duration(seconds: 20));
    if (response.statusCode < 200 || response.statusCode >= 300) {
      throw Exception('Customer push token cleanup failed (${response.statusCode}).');
    }
  }

  static Map<String, dynamic> _decode(String raw) {
    try {
      final value = jsonDecode(raw);
      if (value is Map<String, dynamic>) return value;
      return {};
    } catch (_) {
      return {};
    }
  }
}

class SessionGate extends StatefulWidget {
  const SessionGate({super.key});
  @override
  State<SessionGate> createState() => _SessionGateState();
}

class _SessionGateState extends State<SessionGate> {
  bool loading = true;
  bool signedIn = false;

  @override
  void initState() {
    super.initState();
    _check();
  }

  Future<void> _check() async {
    final token = await CustomerSession.accessToken();
    final hasSession = token != null && token.isNotEmpty;
    if (hasSession) {
      unawaited(CustomerPushNotifications.registerForUser(
        saveToken: QorzApi.upsertCustomerPushToken,
      ));
    }
    if (!mounted) return;
    setState(() {
      signedIn = hasSession;
      loading = false;
    });
  }

  @override
  Widget build(BuildContext context) {
    if (loading) {
      return const Scaffold(
        body: Center(child: CircularProgressIndicator(color: qorzOrange)),
      );
    }
    return signedIn
        ? CustomerShell(onLogout: () async {
            await CustomerPushNotifications.unregisterForUser(
              removeToken: QorzApi.removeCustomerPushToken,
            );
            await CustomerSession.clear();
            if (mounted) setState(() => signedIn = false);
          })
        : CustomerLoginScreen(onSuccess: () {
            if (mounted) setState(() => signedIn = true);
          });
  }
}

class CustomerLoginScreen extends StatefulWidget {
  const CustomerLoginScreen({super.key, required this.onSuccess});
  final VoidCallback onSuccess;
  @override
  State<CustomerLoginScreen> createState() => _CustomerLoginScreenState();
}

class _CustomerLoginScreenState extends State<CustomerLoginScreen> {
  final phoneController = TextEditingController();
  final otpController = TextEditingController();
  bool otpSent = false;
  bool busy = false;
  String message = '';
  String error = '';

  @override
  void dispose() {
    phoneController.dispose();
    otpController.dispose();
    super.dispose();
  }

  Future<void> _sendOtp() async {
    final phone = phoneController.text.replaceAll(RegExp(r'\D'), '');
    if (!RegExp(r'^[6-9][0-9]{9}$').hasMatch(phone)) {
      setState(() => error = 'Enter a valid 10-digit Indian mobile number.');
      return;
    }
    setState(() { busy = true; error = ''; message = ''; });
    try {
      await QorzApi.authPost('/api/auth/whatsapp-verification/send', {'phone': phone});
      if (!mounted) return;
      setState(() { otpSent = true; message = 'WhatsApp OTP sent. Check your WhatsApp.'; });
    } catch (e) {
      if (mounted) setState(() => error = e.toString().replaceFirst('Exception: ', ''));
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  Future<void> _verify() async {
    final phone = phoneController.text.replaceAll(RegExp(r'\D'), '');
    final otp = otpController.text.replaceAll(RegExp(r'\D'), '');
    if (otp.length != 6) {
      setState(() => error = 'Enter the 6-digit OTP.');
      return;
    }
    setState(() { busy = true; error = ''; });
    try {
      final result = await QorzApi.authPost(
        '/api/auth/whatsapp-verification/verify',
        {'phone': phone, 'otp': otp},
      );
      final session = Map<String, dynamic>.from(result['session'] as Map? ?? {});
      final userId = result['userId']?.toString() ?? '';
      final saved = await CustomerSession.save(session, userId);
      if (!saved) throw Exception('Secure sign-in session could not be saved.');
      unawaited(CustomerPushNotifications.registerForUser(
        saveToken: QorzApi.upsertCustomerPushToken,
      ));
      widget.onSuccess();
    } catch (e) {
      if (mounted) setState(() => error = e.toString().replaceFirst('Exception: ', ''));
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        body: SafeArea(
          child: Center(
            child: SingleChildScrollView(
              padding: const EdgeInsets.all(24),
              child: ConstrainedBox(
                constraints: const BoxConstraints(maxWidth: 440),
                child: Card(
                  color: Colors.white,
                  elevation: 3,
                  shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(26)),
                  child: Padding(
                    padding: const EdgeInsets.all(26),
                    child: Column(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        Image.network(
                          'https://qorz.in/qorz_logo_vertical_new.png',
                          height: 100,
                          errorBuilder: (_, __, ___) => const Text(
                            'QORZ',
                            style: TextStyle(fontSize: 38, fontWeight: FontWeight.w900, color: qorzOrange),
                          ),
                        ),
                        const SizedBox(height: 18),
                        const Text('Customer Login',
                            style: TextStyle(fontSize: 27, fontWeight: FontWeight.w800, color: qorzInk)),
                        const SizedBox(height: 8),
                        const Text('Sign in securely using WhatsApp verification.',
                            textAlign: TextAlign.center, style: TextStyle(color: qorzMuted)),
                        const SizedBox(height: 24),
                        TextField(
                          controller: phoneController,
                          enabled: !otpSent && !busy,
                          keyboardType: TextInputType.phone,
                          maxLength: 10,
                          decoration: const InputDecoration(
                            prefixText: '+91  ',
                            labelText: 'Mobile number',
                            counterText: '',
                          ),
                        ),
                        if (otpSent) ...[
                          const SizedBox(height: 12),
                          TextField(
                            controller: otpController,
                            keyboardType: TextInputType.number,
                            maxLength: 6,
                            decoration: const InputDecoration(labelText: '6-digit WhatsApp OTP'),
                          ),
                        ],
                        if (message.isNotEmpty) _notice(message, const Color(0xFF218838)),
                        if (error.isNotEmpty) _notice(error, const Color(0xFFB23A32)),
                        const SizedBox(height: 16),
                        SizedBox(
                          width: double.infinity,
                          height: 54,
                          child: FilledButton(
                            style: FilledButton.styleFrom(backgroundColor: qorzOrange),
                            onPressed: busy ? null : (otpSent ? _verify : _sendOtp),
                            child: busy
                                ? const SizedBox(width: 22, height: 22, child: CircularProgressIndicator(strokeWidth: 2, color: Colors.white))
                                : Text(otpSent ? 'VERIFY & CONTINUE' : 'SEND WHATSAPP OTP'),
                          ),
                        ),
                        if (otpSent)
                          TextButton(
                            onPressed: busy ? null : () => setState(() {
                              otpSent = false;
                              otpController.clear();
                              message = '';
                              error = '';
                            }),
                            child: const Text('Change mobile number'),
                          ),
                      ],
                    ),
                  ),
                ),
              ),
            ),
          ),
        ),
      );
}

Widget _notice(String text, Color color) => Padding(
      padding: const EdgeInsets.only(top: 10),
      child: Align(alignment: Alignment.centerLeft, child: Text(text, style: TextStyle(color: color))),
    );

class CustomerShell extends StatefulWidget {
  const CustomerShell({super.key, required this.onLogout});
  final Future<void> Function() onLogout;
  @override
  State<CustomerShell> createState() => _CustomerShellState();
}

class _CustomerShellState extends State<CustomerShell> {
  int index = customerNotificationTab.value;
  final pages = const [CustomerHomePage(), CustomerBookingsPage(), CustomerHelpPage(), CustomerProfilePage()];

  @override
  void initState() {
    super.initState();
    customerNotificationTab.addListener(_syncNotificationDestination);
  }

  void _syncNotificationDestination() {
    if (!mounted || index == customerNotificationTab.value) return;
    setState(() => index = customerNotificationTab.value);
  }

  @override
  void dispose() {
    customerNotificationTab.removeListener(_syncNotificationDestination);
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        body: SafeArea(child: IndexedStack(index: index, children: pages)),
        bottomNavigationBar: NavigationBar(
          selectedIndex: index,
          indicatorColor: const Color(0xFFFFE2CC),
          onDestinationSelected: (value) {
            customerNotificationTab.value = value;
            setState(() => index = value);
          },
          destinations: const [
            NavigationDestination(icon: Icon(Icons.home_outlined), selectedIcon: Icon(Icons.home), label: 'Home'),
            NavigationDestination(icon: Icon(Icons.history), label: 'Bookings'),
            NavigationDestination(icon: Icon(Icons.support_agent), label: 'Help'),
            NavigationDestination(icon: Icon(Icons.person_outline), selectedIcon: Icon(Icons.person), label: 'Profile'),
          ],
        ),
      );
}

class CustomerHomePage extends StatefulWidget {
  const CustomerHomePage({super.key});
  @override
  State<CustomerHomePage> createState() => _CustomerHomePageState();
}

class _CustomerHomePageState extends State<CustomerHomePage> {
  String service = 'Book a Cab';
  String schedule = 'Instant';
  String ac = 'Non-AC';
  String vehicle = 'Sedan';
  final pickup = TextEditingController();
  final drop = TextEditingController();

  @override
  void dispose() { pickup.dispose(); drop.dispose(); super.dispose(); }

  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(
          title: const Text('QORZ Customer', style: TextStyle(fontWeight: FontWeight.w800)),
          actions: [IconButton(onPressed: () {}, icon: const Icon(Icons.notifications_none, color: qorzOrange))],
        ),
        body: ListView(
          padding: const EdgeInsets.all(16),
          children: [
            const Text('Where would you like to go?', style: TextStyle(fontSize: 23, fontWeight: FontWeight.w800, color: qorzInk)),
            const SizedBox(height: 6),
            const Text('Choose a service and enter your journey details.', style: TextStyle(color: qorzMuted)),
            const SizedBox(height: 18),
            Row(children: [
              _serviceTile('Book a Cab', Icons.local_taxi, service, (v) => setState(() => service = v)),
              const SizedBox(width: 8),
              _serviceTile('Book a Driver', Icons.drive_eta, service, (v) => setState(() => service = v)),
              const SizedBox(width: 8),
              _serviceTile('Cab Rentals', Icons.car_rental, service, (v) => setState(() => service = v)),
            ]),
            const SizedBox(height: 18),
            TextField(controller: pickup, decoration: const InputDecoration(prefixIcon: Icon(Icons.my_location), labelText: 'Pickup location')),
            const SizedBox(height: 10),
            TextField(controller: drop, decoration: const InputDecoration(prefixIcon: Icon(Icons.location_on_outlined), labelText: 'Destination')),
            const SizedBox(height: 14),
            Wrap(spacing: 8, children: [
              ChoiceChip(label: const Text('Instant'), selected: schedule == 'Instant', onSelected: (_) => setState(() => schedule = 'Instant')),
              ChoiceChip(label: const Text('Advance'), selected: schedule == 'Advance', onSelected: (_) => setState(() => schedule = 'Advance')),
              ChoiceChip(label: const Text('AC'), selected: ac == 'AC', onSelected: (_) => setState(() => ac = 'AC')),
              ChoiceChip(label: const Text('Non-AC'), selected: ac == 'Non-AC', onSelected: (_) => setState(() => ac = 'Non-AC')),
            ]),
            const SizedBox(height: 12),
            const Text('Vehicle selection and live fare calculation are being ported from the Kotlin version. Booking submission will be enabled only after the matching route and fare contracts are implemented.'),
            const SizedBox(height: 14),
            FilledButton(
              style: FilledButton.styleFrom(backgroundColor: qorzOrange, padding: const EdgeInsets.symmetric(vertical: 16)),
              onPressed: () => _showMessage(context, 'The booking workflow is the next migration stage. No booking has been submitted.'),
              child: const Text('CONTINUE'),
            ),
            const SizedBox(height: 18),
            const _MigrationNote(),
          ],
        ),
      );
}

Widget _serviceTile(String title, IconData icon, String selected, ValueChanged<String> onTap) {
  final active = selected == title;
  return Expanded(
    child: InkWell(
      onTap: () => onTap(title),
      borderRadius: BorderRadius.circular(16),
      child: Container(
        padding: const EdgeInsets.symmetric(vertical: 14, horizontal: 5),
        decoration: BoxDecoration(
          color: active ? const Color(0xFFFFE9D9) : Colors.white,
          borderRadius: BorderRadius.circular(16),
          border: Border.all(color: active ? qorzOrange : const Color(0xFFF1E2D5)),
        ),
        child: Column(children: [
          Icon(icon, color: active ? qorzOrange : qorzMuted, size: 27),
          const SizedBox(height: 7),
          Text(title, textAlign: TextAlign.center, style: TextStyle(fontSize: 11, fontWeight: FontWeight.w700, color: active ? qorzOrange : qorzInk)),
        ]),
      ),
    ),
  );
}

class CustomerBookingsPage extends StatefulWidget {
  const CustomerBookingsPage({super.key});
  @override
  State<CustomerBookingsPage> createState() => _CustomerBookingsPageState();
}

class _CustomerBookingsPageState extends State<CustomerBookingsPage> {
  late Future<List<Map<String, dynamic>>> bookings;
  @override
  void initState() { super.initState(); bookings = _load(); }
  Future<List<Map<String, dynamic>>> _load() async {
    final id = await CustomerSession.userId();
    if (id == null) return [];
    return QorzApi.restGet('bookings?select=*&user_id=eq.$id&order=created_at.desc&limit=50');
  }
  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(title: const Text('My Bookings')),
        body: FutureBuilder<List<Map<String, dynamic>>>(
          future: bookings,
          builder: (context, snapshot) {
            if (snapshot.connectionState == ConnectionState.waiting) return const Center(child: CircularProgressIndicator(color: qorzOrange));
            if (snapshot.hasError) return Center(child: Text(snapshot.error.toString()));
            final rows = snapshot.data ?? [];
            if (rows.isEmpty) return const Center(child: Text('No bookings yet.'));
            return RefreshIndicator(
              onRefresh: () async => setState(() => bookings = _load()),
              child: ListView.builder(
                padding: const EdgeInsets.all(16),
                itemCount: rows.length,
                itemBuilder: (context, i) {
                  final row = rows[i];
                  return Card(
                    color: Colors.white,
                    child: ListTile(
                      leading: const CircleAvatar(backgroundColor: Color(0xFFFFE9D9), child: Icon(Icons.local_taxi, color: qorzOrange)),
                      title: Text(row['booking_code']?.toString() ?? 'QORZ Booking'),
                      subtitle: Text('${row['service_type'] ?? 'Service'} · ${row['status'] ?? 'unknown'}'),
                      trailing: Text('₹${row['estimated_fare'] ?? '—'}', style: const TextStyle(fontWeight: FontWeight.bold)),
                    ),
                  );
                },
              ),
            );
          },
        ),
      );
}

class CustomerHelpPage extends StatelessWidget {
  const CustomerHelpPage({super.key});
  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(title: const Text('QORZ Support')),
        body: const Center(child: Padding(
          padding: EdgeInsets.all(24),
          child: Text('QORZ Customer Support\n\nSupport contact and live help integration will be migrated in the support stage.', textAlign: TextAlign.center),
        )),
      );
}

class CustomerProfilePage extends StatelessWidget {
  const CustomerProfilePage({super.key});
  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(title: const Text('My Profile')),
        body: FutureBuilder<String?>(
          future: CustomerSession.userId(),
          builder: (context, snapshot) => Center(
            child: Column(mainAxisSize: MainAxisSize.min, children: [
              const CircleAvatar(radius: 38, backgroundColor: Color(0xFFFFE9D9), child: Icon(Icons.person, size: 42, color: qorzOrange)),
              const SizedBox(height: 12),
              const Text('QORZ Customer', style: TextStyle(fontWeight: FontWeight.bold, fontSize: 20)),
              Text(snapshot.data ?? 'Loading customer ID…', style: const TextStyle(color: qorzMuted)),
            ]),
          ),
        ),
      );
}

class _MigrationNote extends StatelessWidget {
  const _MigrationNote();
  @override
  Widget build(BuildContext context) => Container(
        padding: const EdgeInsets.all(14),
        decoration: BoxDecoration(color: Colors.white, borderRadius: BorderRadius.circular(14)),
        child: const Text('Migration in progress: authentication and session persistence are connected to QORZ. Booking, routing, seat sharing, live trip tracking, profile editing, notifications and payments remain to be ported and tested before release.',
            style: TextStyle(fontSize: 12, color: qorzMuted)),
      );
}

void _showMessage(BuildContext context, String text) {
  ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(text)));
}
