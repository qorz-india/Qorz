import 'package:flutter/material.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'main.dart';
import 'login_screen.dart';

class HomeScreen extends StatefulWidget {
  const HomeScreen({super.key});
  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> {
  static const storage = FlutterSecureStorage();
  final pickup = TextEditingController();
  final destination = TextEditingController();
  String service = 'Cab';
  int tab = 0;

  @override
  void dispose() {
    pickup.dispose();
    destination.dispose();
    super.dispose();
  }

  Future<void> logout() async {
    await storage.delete(key: 'customer_access_token');
    await storage.delete(key: 'customer_refresh_token');
    await storage.delete(key: 'customer_user_id');
    if (!mounted) return;
    Navigator.of(context).pushAndRemoveUntil(
      MaterialPageRoute(builder: (_) => const LoginScreen()),
      (_) => false,
    );
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: qorzCream,
      body: Stack(children: [
        const QorzBackdrop(),
        SafeArea(
        child: CustomScrollView(
          slivers: [
            SliverPadding(
              padding: const EdgeInsets.fromLTRB(22, 18, 22, 28),
              sliver: SliverList(delegate: SliverChildListDelegate([
                Row(children: [
                  Container(
                    width: 46, height: 46,
                    decoration: BoxDecoration(color: Colors.white, borderRadius: BorderRadius.circular(15)),
                    child: const Icon(Icons.route_rounded, color: qorzOrange, size: 27),
                  ),
                  const SizedBox(width: 12),
                  const Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    Text('QORZ', style: TextStyle(fontSize: 22, fontWeight: FontWeight.w900, letterSpacing: 1.2, color: qorzInk)),
                    Text('YOUR JOURNEY STARTS HERE', style: TextStyle(fontSize: 8, letterSpacing: 1.3, fontWeight: FontWeight.w800, color: qorzOrange)),
                  ])),
                  IconButton(
                    tooltip: 'Logout',
                    onPressed: logout,
                    icon: const Icon(Icons.logout_rounded, color: qorzInk),
                  ),
                ]),
                const SizedBox(height: 30),
                const Text('Hello there,', style: TextStyle(color: Color(0xFF786F66), fontSize: 15)),
                const Text('Where are you going?', style: TextStyle(color: qorzInk, fontSize: 27, fontWeight: FontWeight.w900)),
                const SizedBox(height: 8),
                const Text('Your next journey is just a few taps away.', style: TextStyle(color: Color(0xFF786F66), fontSize: 13)),
                const SizedBox(height: 24),
                Container(
                  padding: const EdgeInsets.all(20),
                  decoration: BoxDecoration(
                    color: Colors.white,
                    borderRadius: BorderRadius.circular(26),
                    boxShadow: [BoxShadow(color: qorzOrange.withValues(alpha: .10), blurRadius: 26, offset: const Offset(0, 12))],
                  ),
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    const Text('BOOK YOUR RIDE', style: TextStyle(color: qorzOrange, fontSize: 11, letterSpacing: 1.5, fontWeight: FontWeight.w900)),
                    const SizedBox(height: 16),
                    const Text('Choose a service', style: TextStyle(color: qorzInk, fontWeight: FontWeight.w700)),
                    const SizedBox(height: 10),
                    Row(children: [
                      _serviceChoice('Cab', Icons.local_taxi_rounded),
                      const SizedBox(width: 8),
                      _serviceChoice('Driver', Icons.person_pin_circle_rounded),
                      const SizedBox(width: 8),
                      _serviceChoice('Rental', Icons.car_rental_rounded),
                    ]),
                    const SizedBox(height: 20),
                    _locationField('Pickup location', Icons.my_location_rounded, pickup),
                    const SizedBox(height: 12),
                    _locationField('Where to?', Icons.location_on_rounded, destination),
                    const SizedBox(height: 18),
                    SizedBox(
                      width: double.infinity, height: 54,
                      child: FilledButton(
                        style: FilledButton.styleFrom(
                          backgroundColor: qorzOrange,
                          shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(16)),
                        ),
                        onPressed: () => ScaffoldMessenger.of(context).showSnackBar(
                          const SnackBar(content: Text('Ride search will be enabled in the next booking-flow step.')),
                        ),
                        child: const Text('CONTINUE', style: TextStyle(fontWeight: FontWeight.w900, letterSpacing: .8)),
                      ),
                    ),
                  ]),
                ),
                const SizedBox(height: 24),
                const Text('Your QORZ journeys', style: TextStyle(color: qorzInk, fontSize: 19, fontWeight: FontWeight.w800)),
                const SizedBox(height: 12),
                Container(
                  padding: const EdgeInsets.all(20),
                  decoration: BoxDecoration(color: Colors.white.withValues(alpha: .8), borderRadius: BorderRadius.circular(22)),
                  child: const Row(children: [
                    Icon(Icons.receipt_long_rounded, color: qorzOrange, size: 30),
                    SizedBox(width: 14),
                    Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      Text('Your trips will appear here', style: TextStyle(color: qorzInk, fontWeight: FontWeight.w700)),
                      SizedBox(height: 4),
                      Text('Once you book a ride, you can follow its status here.', style: TextStyle(color: Color(0xFF786F66), fontSize: 12)),
                    ])),
                  ]),
                ),
              ])),
            ),
          ],
        ),
      ),
      ]),
      bottomNavigationBar: NavigationBar(
        backgroundColor: Colors.white.withValues(alpha: .96),
        elevation: 14,
        indicatorColor: const Color(0xFFFFE8D4),
        selectedIndex: tab,
        onDestinationSelected: (value) {
          setState(() => tab = value);
          if (value != 0) {
            ScaffoldMessenger.of(context).showSnackBar(
              SnackBar(content: Text(value == 1 ? 'My Trips will be added in the next screen step.' : 'Account settings will be added in the next screen step.')),
            );
          }
        },
        destinations: const [
          NavigationDestination(icon: Icon(Icons.home_outlined), selectedIcon: Icon(Icons.home_rounded), label: 'Home'),
          NavigationDestination(icon: Icon(Icons.receipt_long_outlined), label: 'My Trips'),
          NavigationDestination(icon: Icon(Icons.person_outline_rounded), label: 'Account'),
        ],
      ),
    );
  }

  Widget _serviceChoice(String label, IconData icon) {
    final active = service == label;
    return Expanded(child: InkWell(
      borderRadius: BorderRadius.circular(14),
      onTap: () => setState(() => service = label),
      child: AnimatedContainer(
        duration: const Duration(milliseconds: 180),
        padding: const EdgeInsets.symmetric(vertical: 12, horizontal: 4),
        decoration: BoxDecoration(
          color: active ? const Color(0xFFFFF0E4) : const Color(0xFFF8F5EF),
          borderRadius: BorderRadius.circular(14),
          border: Border.all(color: active ? qorzOrange : const Color(0xFFEDE5DA), width: active ? 1.4 : 1),
        ),
        child: Column(children: [
          Icon(icon, color: active ? qorzOrange : const Color(0xFF786F66), size: 23),
          const SizedBox(height: 5),
          Text(label, style: TextStyle(fontSize: 11, fontWeight: FontWeight.w800, color: active ? qorzOrange : qorzInk)),
        ]),
      ),
    ));
  }

  Widget _locationField(String label, IconData icon, TextEditingController controller) {
    return TextField(
      controller: controller,
      textInputAction: TextInputAction.next,
      decoration: InputDecoration(
        labelText: label,
        prefixIcon: Icon(icon, color: qorzOrange, size: 20),
        filled: true,
        fillColor: const Color(0xFFFFFBF5),
        border: OutlineInputBorder(borderRadius: BorderRadius.circular(15), borderSide: const BorderSide(color: Color(0xFFECE2D7))),
        enabledBorder: OutlineInputBorder(borderRadius: BorderRadius.circular(15), borderSide: const BorderSide(color: Color(0xFFECE2D7))),
        focusedBorder: OutlineInputBorder(borderRadius: BorderRadius.circular(15), borderSide: const BorderSide(color: qorzOrange, width: 1.5)),
      ),
    );
  }
}
