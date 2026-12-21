import 'package:flutter/material.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:pdf/pdf.dart';
import 'package:pdf/widgets.dart' as pw;
import 'package:file_saver/file_saver.dart';
import 'package:url_launcher/url_launcher.dart';
import 'dart:convert';
import 'main.dart';
import 'login_screen.dart';
import 'customer_data_service.dart';

class HomeScreen extends StatefulWidget {
  const HomeScreen({super.key});
  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> {
  static const storage = FlutterSecureStorage();
  final scaffoldKey = GlobalKey<ScaffoldState>();
  final pickup = TextEditingController();
  final destination = TextEditingController();
  String service = 'Cab';
  int tab = 0;
  int? pressedNavIndex;
  final data = CustomerDataService();
  bool bookingBusy = false, tripsBusy = false;
  List<CustomerBooking> bookings = [];
  String? tripsError;

  @override
  void initState() { super.initState(); _loadBookings(); }
  Future<void> _loadBookings() async {
    setState(() { tripsBusy = true; tripsError = null; });
    try { final rows = await data.loadMyBookings(); if (mounted) setState(() => bookings = rows); }
    catch (e) { if (mounted) setState(() => tripsError = e.toString().replaceFirst('Exception: ', '')); }
    finally { if (mounted) setState(() => tripsBusy = false); }
  }
  Future<void> _requestRide() async {
    final from=pickup.text.trim(), to=destination.text.trim();
    if(from.isEmpty||to.isEmpty){_notice('Enter pickup and destination.',error:true);return;}
    if(from.toLowerCase()==to.toLowerCase()){_notice('Pickup and destination must be different.',error:true);return;}
    setState(()=>bookingBusy=true);
    try {
      final uid=await storage.read(key:'customer_user_id'); if(uid==null||uid.isEmpty) throw Exception('Customer session is missing. Please log in again.');
      final type=service=='Driver'?'driver_city':service=='Rental'?'rental_city':'cab_city';
      final item=await data.createBooking(userId:uid,serviceType:type,pickup:from,dropoff:to);
      pickup.clear();destination.clear();await _loadBookings();if(!mounted)return;setState(()=>tab=1);
      _notice('Ride request ${item.code.isEmpty?'submitted':item.code} successfully.');
    } catch(e){_notice(e.toString().replaceFirst('Exception: ',''),error:true);} finally{if(mounted)setState(()=>bookingBusy=false);}
  }
  void _notice(String s,{bool error=false}){if(!mounted)return;ScaffoldMessenger.of(context).showSnackBar(SnackBar(content:Text(s),backgroundColor:error?qorzRed:const Color(0xFF287A43)));}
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
      key: scaffoldKey,
      backgroundColor: qorzCream,
      drawer: Drawer(
        backgroundColor: Colors.white,
        child: SafeArea(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Padding(
                padding: const EdgeInsets.fromLTRB(22, 24, 22, 28),
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  const Text('QORZ', style: TextStyle(fontSize: 26, fontWeight: FontWeight.w900, color: qorzInk, letterSpacing: 1.2)),
                  const SizedBox(height: 4),
                  const Text('YOUR JOURNEY STARTS HERE', style: TextStyle(fontSize: 9, fontWeight: FontWeight.w800, letterSpacing: 1.2, color: qorzOrange)),
                ]),
              ),
              const Divider(height: 1),
              ListTile(
                leading: const Icon(Icons.home_rounded, color: qorzOrange),
                title: const Text('Home'),
                onTap: () { Navigator.pop(context); setState(() => tab = 0); },
              ),
              ListTile(
                leading: const Icon(Icons.receipt_long_rounded, color: qorzOrange),
                title: const Text('My Trips'),
                onTap: () { Navigator.pop(context); setState(() => tab = 1); _showTrips(); },
              ),
              ListTile(
                leading: const Icon(Icons.person_outline_rounded, color: qorzOrange),
                title: const Text('Account'),
                onTap: () { Navigator.pop(context); setState(() => tab = 2); },
              ),
              const Spacer(),
              const Divider(height: 1),
              ListTile(
                leading: const Icon(Icons.logout_rounded, color: qorzRed),
                title: const Text('Logout'),
                onTap: logout,
              ),
            ],
          ),
        ),
      ),
      body: Stack(children: [
        const QorzBackdrop(),
        SafeArea(
          child: Padding(
            padding: const EdgeInsets.fromLTRB(22, 18, 22, 0),
            child: Align(
              alignment: Alignment.topCenter,
              child: SizedBox(
                height: 46,
                child: Row(children: [
                  _headerBubble(
                    icon: Icons.menu_rounded,
                    tooltip: 'Menu',
                    onTap: () => scaffoldKey.currentState?.openDrawer(),
                  ),
                  const SizedBox(width: 12),
                  const Expanded(
                    child: Padding(
                      padding: EdgeInsets.only(left: 2, right: 8),
                      child: Align(
                        alignment: Alignment.centerLeft,
                        child: Image(
                          image: AssetImage('assets/qorz_uploaded_logo.png'),
                          height: 48,
                          width: 205,
                          fit: BoxFit.contain,
                          alignment: Alignment.centerLeft,
                        ),
                      ),
                    ),
                  ),
                  _headerBubble(
                    icon: Icons.notifications_none_rounded,
                    tooltip: 'Notifications',
                    onTap: _showNotifications,
                  ),
                ]),
              ),
            ),
          ),
        ),
        SafeArea(
          child: CustomScrollView(
          slivers: [
            SliverPadding(
              padding: const EdgeInsets.fromLTRB(22, 94, 22, 112),
              sliver: SliverList(delegate: SliverChildListDelegate([
                const Text('Hello there,', style: TextStyle(color: Color(0xFF786F66), fontSize: 15)),
                const Text('Where are you going?', style: TextStyle(color: qorzInk, fontSize: 27, fontWeight: FontWeight.w900)),
                const SizedBox(height: 24),
                Container(
                  padding: const EdgeInsets.all(20),
                  decoration: BoxDecoration(
                    color: Colors.white,
                    borderRadius: BorderRadius.circular(26),
                    boxShadow: [BoxShadow(color: qorzOrange.withValues(alpha: .10), blurRadius: 26, offset: const Offset(0, 12))],
                  ),
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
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
                        onPressed: bookingBusy ? null : _requestRide,
                        child: bookingBusy ? const SizedBox(width:22,height:22,child:CircularProgressIndicator(strokeWidth:2,color:Colors.white)) : const Text('REQUEST RIDE', style: TextStyle(fontWeight: FontWeight.w900, letterSpacing: .8)),
                      ),
                    ),
                  ]),
                ),
              ])),
            ),
          ],
        ),
        ),
        Positioned(
          left: MediaQuery.of(context).size.width * .05,
          right: MediaQuery.of(context).size.width * .05,
          bottom: MediaQuery.of(context).padding.bottom + 8,
          child: Container(
            height: 70,
            padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 7),
            decoration: BoxDecoration(
              color: const Color(0xFFFFD9B8),
              borderRadius: BorderRadius.circular(30),
              border: Border.all(color: Colors.white.withValues(alpha: .9), width: 1.2),
              boxShadow: [
                BoxShadow(color: qorzOrange.withValues(alpha: .22), blurRadius: 20, offset: const Offset(0, 8)),
                const BoxShadow(color: Colors.white, blurRadius: 4, offset: Offset(-2, -2)),
              ],
            ),
            child: Row(children: [
              _bottomItem(0, 'Home', Icons.home_rounded, () => setState(() => tab = 0)),
              _bottomItem(1, 'Bookings', Icons.receipt_long_rounded, () {
                setState(() => tab = 1);
                _showTrips();
              }),
              _bottomItem(2, 'Support', Icons.support_agent_rounded, _showSupport),
              _bottomItem(3, 'Profile', Icons.person_rounded, _showProfile),
            ]),
          ),
        ),
      ]),
    );
  }

  Widget _bottomItem(int index, String tooltip, IconData icon, VoidCallback onTap) {
    final selected = tab == index;
    final pressed = pressedNavIndex == index;
    return Expanded(
      child: Tooltip(
        message: tooltip,
        child: GestureDetector(
          behavior: HitTestBehavior.opaque,
          onTapDown: (_) => setState(() => pressedNavIndex = index),
          onTapUp: (_) {
            setState(() => pressedNavIndex = null);
            onTap();
          },
          onTapCancel: () => setState(() => pressedNavIndex = null),
          child: Center(
            child: AnimatedScale(
              scale: pressed ? .82 : 1,
              duration: const Duration(milliseconds: 120),
              curve: Curves.easeOutBack,
              child: AnimatedContainer(
                duration: const Duration(milliseconds: 160),
                width: 43,
                height: 43,
                decoration: BoxDecoration(
                  shape: BoxShape.circle,
                  gradient: const LinearGradient(
                    begin: Alignment.topLeft,
                    end: Alignment.bottomRight,
                    colors: [Colors.white, Color(0xFFFFF7F0)],
                  ),
                  border: Border.all(color: Colors.white, width: 1.2),
                  boxShadow: [
                    BoxShadow(
                      color: qorzOrange.withValues(alpha: selected ? .30 : .16),
                      blurRadius: selected ? 10 : 6,
                      offset: const Offset(0, 4),
                    ),
                    const BoxShadow(color: Colors.white, blurRadius: 2, offset: Offset(-1, -1)),
                  ],
                ),
                child: Icon(icon, size: 21, color: selected ? qorzOrange : qorzInk),
              ),
            ),
          ),
        ),
      ),
    );
  }

  Future<List<Map<String, String>>> _readFamilyContacts() async {
    final raw = await storage.read(key: 'qorz_family_contacts');
    if (raw == null || raw.isEmpty) return [];
    try {
      return (jsonDecode(raw) as List).map((item) => Map<String, String>.from(item as Map)).toList();
    } catch (_) {
      return [];
    }
  }

  Future<void> _saveFamilyContacts(List<Map<String, String>> contacts) async {
    await storage.write(key: 'qorz_family_contacts', value: jsonEncode(contacts));
  }

  Future<void> _callNumber(String number) async {
    final uri = Uri(scheme: 'tel', path: number);
    if (!await launchUrl(uri)) _notice('Unable to open the phone app.', error: true);
  }

  Future<void> _showSupport() async {
    final contacts = await _readFamilyContacts();
    if (!mounted) return;
    showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      backgroundColor: Colors.transparent,
      builder: (sheetContext) => StatefulBuilder(
        builder: (context, setSheetState) => DraggableScrollableSheet(
          initialChildSize: .82, maxChildSize: .95, minChildSize: .55,
          builder: (context, controller) => Container(
            decoration: const BoxDecoration(color: Colors.white, borderRadius: BorderRadius.vertical(top: Radius.circular(26))),
            child: ListView(controller: controller, padding: const EdgeInsets.fromLTRB(20, 22, 20, 28), children: [
              const Text('QORZ Support', style: TextStyle(fontSize: 22, fontWeight: FontWeight.w900, color: qorzInk)),
              const SizedBox(height: 14),
              const Text('CONTACT SUPPORT', style: TextStyle(color: qorzOrange, fontSize: 11, fontWeight: FontWeight.w900, letterSpacing: 1.2)),
              _supportAction(Icons.chat_bubble_outline_rounded, 'Chat', 'Contact QORZ support', () async {
                await launchUrl(Uri.parse('https://qorz.in'), mode: LaunchMode.externalApplication);
              }),
              _supportAction(Icons.email_outlined, 'Email', 'support@qorz.in', () async {
                await launchUrl(Uri(scheme: 'mailto', path: 'support@qorz.in'));
              }),
              _supportAction(Icons.chat_rounded, 'WhatsApp', '8147004744', () async {
                await launchUrl(Uri.parse('https://wa.me/918147004744'), mode: LaunchMode.externalApplication);
              }),
              _supportAction(Icons.call_outlined, 'Call QORZ', '8147004744', () => _callNumber('8147004744')),
              const Divider(height: 26),
              const Text('EMERGENCY CONTACTS', style: TextStyle(color: qorzRed, fontSize: 11, fontWeight: FontWeight.w900, letterSpacing: 1.2)),
              _supportAction(Icons.emergency_rounded, 'Emergency', '112', () => _callNumber('112'), danger: true),
              _supportAction(Icons.local_hospital_rounded, 'Ambulance', '108', () => _callNumber('108'), danger: true),
              _supportAction(Icons.medical_services_rounded, 'Ambulance service', '102', () => _callNumber('102'), danger: true),
              const Divider(height: 26),
              Row(children: [
                const Expanded(child: Text('FAMILY CONTACTS', style: TextStyle(color: qorzOrange, fontSize: 11, fontWeight: FontWeight.w900, letterSpacing: 1.2))),
                TextButton.icon(
                  onPressed: () async {
                    final name = TextEditingController();
                    final phone = TextEditingController();
                    final added = await showDialog<bool>(
                      context: sheetContext,
                      builder: (dialogContext) => AlertDialog(
                        title: const Text('Add family contact'),
                        content: Column(mainAxisSize: MainAxisSize.min, children: [
                          TextField(controller: name, textCapitalization: TextCapitalization.words, decoration: const InputDecoration(labelText: 'Name')),
                          TextField(controller: phone, keyboardType: TextInputType.phone, decoration: const InputDecoration(labelText: 'Phone number')),
                        ]),
                        actions: [
                          TextButton(onPressed: () => Navigator.pop(dialogContext, false), child: const Text('Cancel')),
                          FilledButton(onPressed: () => Navigator.pop(dialogContext, true), child: const Text('Save')),
                        ],
                      ),
                    );
                    final n = name.text.trim();
                    final p = phone.text.trim();
                    name.dispose();
                    phone.dispose();
                    if (added == true && n.isNotEmpty && RegExp(r'^\+?[0-9]{10,15}$').hasMatch(p)) {
                      contacts.add({'name': n, 'phone': p});
                      await _saveFamilyContacts(contacts);
                      setSheetState(() {});
                    } else if (added == true && mounted) {
                      _notice('Enter a name and valid phone number.', error: true);
                    }
                  },
                  icon: const Icon(Icons.add_circle_outline_rounded),
                  label: const Text('Add'),
                ),
              ]),
              if (contacts.isEmpty)
                const Padding(padding: EdgeInsets.symmetric(vertical: 14), child: Text('Save trusted family numbers here for one-tap calls.', style: TextStyle(color: Color(0xFF786F66), fontSize: 12)))
              else
                ...contacts.asMap().entries.map((entry) => ListTile(
                  contentPadding: EdgeInsets.zero,
                  leading: const CircleAvatar(backgroundColor: Color(0xFFFFE8D4), child: Icon(Icons.person_rounded, color: qorzOrange)),
                  title: Text(entry.value['name'] ?? ''),
                  subtitle: Text(entry.value['phone'] ?? ''),
                  trailing: Row(mainAxisSize: MainAxisSize.min, children: [
                    IconButton(onPressed: () => _callNumber(entry.value['phone'] ?? ''), icon: const Icon(Icons.call_rounded, color: Color(0xFF23834A))),
                    IconButton(onPressed: () async {
                      contacts.removeAt(entry.key);
                      await _saveFamilyContacts(contacts);
                      setSheetState(() {});
                    }, icon: const Icon(Icons.delete_outline_rounded, color: qorzRed)),
                  ]),
                )),
            ]),
          ),
        ),
      ),
    );
  }

  Widget _supportAction(IconData icon, String title, String subtitle, VoidCallback onTap, {bool danger = false}) => ListTile(
    contentPadding: EdgeInsets.zero,
    leading: CircleAvatar(
      backgroundColor: danger ? const Color(0xFFFFEEEE) : const Color(0xFFFFE8D4),
      child: Icon(icon, color: danger ? qorzRed : qorzOrange),
    ),
    title: Text(title, style: const TextStyle(fontWeight: FontWeight.w700, color: qorzInk)),
    subtitle: Text(subtitle, style: const TextStyle(fontSize: 11)),
    trailing: Icon(danger ? Icons.call_rounded : Icons.arrow_forward_ios_rounded, size: 17, color: danger ? qorzRed : qorzOrange),
    onTap: onTap,
  );

  Future<void> _showProfile() async {
    setState(() => tab = 3);
    CustomerProfile? profile;
    String? loadError;
    try { profile = await data.loadProfile(); }
    catch (e) { loadError = e.toString().replaceFirst('Exception: ', ''); }
    if (!mounted) return;

    await showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      backgroundColor: Colors.transparent,
      builder: (sheetContext) => StatefulBuilder(
        builder: (context, setSheetState) => DraggableScrollableSheet(
          initialChildSize: .78, minChildSize: .55, maxChildSize: .95,
          builder: (context, controller) => Container(
            decoration: const BoxDecoration(color: Colors.white, borderRadius: BorderRadius.vertical(top: Radius.circular(26))),
            child: ListView(controller: controller, padding: const EdgeInsets.fromLTRB(22, 22, 22, 34), children: [
              const Text('My Profile', style: TextStyle(fontSize: 23, fontWeight: FontWeight.w900, color: qorzInk)),
              const SizedBox(height: 18),
              if (loadError != null)
                Text(loadError, style: const TextStyle(color: qorzRed))
              else if (profile == null)
                const Center(child: CircularProgressIndicator(color: qorzOrange))
              else ...[
                Center(child: SizedBox(
                  width: 88, height: 88,
                  child: ClipOval(
                    child: profile!.gender.toLowerCase() == 'male'
                      ? Image.network('https://raw.githubusercontent.com/qorz-india/Qorz/native-android-customer/public/qorz-assets/man_profile_icon.png', fit: BoxFit.contain,
                          errorBuilder: (_, __, ___) => const Icon(Icons.person, size: 54, color: qorzOrange))
                      : profile!.gender.toLowerCase() == 'female'
                        ? Image.network('https://raw.githubusercontent.com/qorz-india/Qorz/native-android-customer/public/qorz-assets/woman_profile_icon.png', fit: BoxFit.contain,
                            errorBuilder: (_, __, ___) => const Icon(Icons.person, size: 54, color: qorzOrange))
                        : const Icon(Icons.person, size: 54, color: qorzOrange),
                  ),
                )),
                const SizedBox(height: 10),
                Center(child: Text(profile!.name.isEmpty ? 'QORZ Customer' : profile!.name, style: const TextStyle(fontSize: 19, fontWeight: FontWeight.w800, color: qorzInk))),
                const SizedBox(height: 18),
                _profileRow('Name', profile!.name.isEmpty ? 'Not added' : profile!.name, () async {
                  final value = await _profileTextDialog(context, 'Edit name', profile!.name);
                  if (value == null) return;
                  if (value.trim().isEmpty) { _notice('Name is required.', error: true); return; }
                  try {
                    final updated = await data.updateProfile(name: value.trim(), gender: profile!.gender, email: profile!.email);
                    setSheetState(() => profile = updated);
                  } catch (e) { _notice(e.toString().replaceFirst('Exception: ', ''), error: true); }
                }),
                _profileRow('Gender', profile!.gender.isEmpty ? 'Required — not selected' : profile!.gender[0].toUpperCase() + profile!.gender.substring(1), () async {
                  final selected = await showModalBottomSheet<String>(
                    context: context, backgroundColor: Colors.white,
                    builder: (ctx) => SafeArea(child: Column(mainAxisSize: MainAxisSize.min, children: [
                      ListTile(leading: const Icon(Icons.male, color: qorzOrange), title: const Text('Male'), onTap: () => Navigator.pop(ctx, 'male')),
                      ListTile(leading: const Icon(Icons.female, color: qorzOrange), title: const Text('Female'), onTap: () => Navigator.pop(ctx, 'female')),
                    ])),
                  );
                  if (selected == null) return;
                  try {
                    final updated = await data.updateProfile(name: profile!.name, gender: selected, email: profile!.email);
                    setSheetState(() => profile = updated);
                  } catch (e) { _notice(e.toString().replaceFirst('Exception: ', ''), error: true); }
                }),
                _profileRow(
                  'Phone number',
                  profile!.phone,
                  () async {
                    final current = profile!.phone.replaceAll(RegExp(r'\D'), '');
                    final initial = current.length >= 10 ? current.substring(current.length - 10) : '';
                    final value = await _profileTextDialog(context, 'Change phone number', initial, keyboard: TextInputType.phone, hint: '10-digit mobile number');
                    if (value == null) return;
                    final digits = value.replaceAll(RegExp(r'\D'), '');
                    if (!RegExp(r'^[6-9][0-9]{9}$').hasMatch(digits)) { _notice('Enter a valid 10-digit Indian mobile number.', error: true); return; }
                    if (digits == initial) { _notice('This is already your registered number.'); return; }
                    try {
                      await data.requestPhoneChange(digits);
                      if (!mounted) return;
                      final otp = await _profileTextDialog(context, 'Enter OTP sent to +91 $digits', '', keyboard: TextInputType.number, hint: '6-digit OTP');
                      if (otp == null) return;
                      final updated = await data.verifyPhoneChange(phoneDigits: digits, otp: otp.trim());
                      setSheetState(() => profile = updated);
                      _notice('Mobile number verified successfully.');
                    } catch (e) { _notice(e.toString().replaceFirst('Exception: ', ''), error: true); }
                  },
                  trailing: profile!.phoneVerified
                    ? const Text('✓ VERIFIED', style: TextStyle(color: Color(0xFF23834A), fontSize: 10, fontWeight: FontWeight.w900))
                    : const Text('NOT VERIFIED', style: TextStyle(color: qorzRed, fontSize: 10, fontWeight: FontWeight.w900)),
                ),
                _profileRow('Email ID', (profile!.email == null || profile!.email!.isEmpty || profile!.email == 'null') ? 'Not added' : profile!.email!, () async {
                  final value = await _profileTextDialog(context, 'Edit email ID', profile!.email == 'null' ? '' : profile!.email ?? '', keyboard: TextInputType.emailAddress, hint: 'name@example.com', allowEmpty: true);
                  if (value == null) return;
                  final email = value.trim();
                  if (email.isNotEmpty && !RegExp(r'^[^\s@]+@[^\s@]+\.[^\s@]+).hasMatch(email)) { _notice('Enter a valid email address.', error: true); return; }
                  try {
                    final updated = await data.updateProfile(name: profile!.name, gender: profile!.gender, email: email);
                    setSheetState(() => profile = updated);
                  } catch (e) { _notice(e.toString().replaceFirst('Exception: ', ''), error: true); }
                }),
              ],
            ]),
          ),
        ),
      ),
    );
  }

  Future<String?> _profileTextDialog(BuildContext context, String title, String initial, {TextInputType keyboard = TextInputType.text, String? hint, bool allowEmpty = false}) async {
    final controller = TextEditingController(text: initial);
    final value = await showDialog<String>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        title: Text(title),
        content: TextField(controller: controller, autofocus: true, keyboardType: keyboard, decoration: InputDecoration(hintText: hint, border: const OutlineInputBorder())),
        actions: [
          TextButton(onPressed: () => Navigator.pop(dialogContext), child: const Text('Cancel')),
          FilledButton(onPressed: () => Navigator.pop(dialogContext, controller.text), child: const Text('Continue')),
        ],
      ),
    );
    controller.dispose();
    return value;
  }

  Widget _profileRow(String label, String value, VoidCallback onEdit, {Widget? trailing}) => Padding(
    padding: const EdgeInsets.symmetric(vertical: 9),
    child: Row(children: [
      Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Text(label, style: const TextStyle(fontSize: 11, color: Color(0xFF786F66), fontWeight: FontWeight.w700)),
        const SizedBox(height: 4),
        Text(value, style: const TextStyle(fontSize: 15, color: qorzInk, fontWeight: FontWeight.w600)),
      ])),
      if (trailing != null) trailing,
      TextButton(onPressed: onEdit, child: const Text('Edit', style: TextStyle(color: qorzOrange, fontWeight: FontWeight.w800))),
    ]),
  );

  Widget _headerBubble({required IconData icon, required String tooltip, required VoidCallback onTap}) {
    return Tooltip(
      message: tooltip,
      child: Material(
        color: Colors.transparent,
        child: InkWell(
          onTap: onTap,
          customBorder: const CircleBorder(),
          child: Container(
            width: 46,
            height: 46,
            decoration: BoxDecoration(
              shape: BoxShape.circle,
              gradient: const LinearGradient(
                begin: Alignment.topLeft,
                end: Alignment.bottomRight,
                colors: [Colors.white, Color(0xFFFFE6CF), Color(0xFFF5A45D)],
              ),
              border: Border.all(color: Colors.white.withValues(alpha: .95), width: 1.4),
              boxShadow: [
                BoxShadow(color: qorzOrange.withValues(alpha: .28), blurRadius: 13, offset: const Offset(0, 6)),
                const BoxShadow(color: Colors.white, blurRadius: 3, offset: Offset(-2, -2)),
              ],
            ),
            child: Icon(icon, color: qorzInk, size: 23),
          ),
        ),
      ),
    );
  }

  void _showNotifications() {
    showModalBottomSheet<void>(
      context: context,
      backgroundColor: Colors.transparent,
      builder: (ctx) => Container(
        padding: const EdgeInsets.fromLTRB(22, 22, 22, 30),
        decoration: const BoxDecoration(
          color: Colors.white,
          borderRadius: BorderRadius.vertical(top: Radius.circular(26)),
        ),
        child: const Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text('Notifications', style: TextStyle(fontSize: 22, fontWeight: FontWeight.w900, color: qorzInk)),
            SizedBox(height: 18),
            Center(
              child: Padding(
                padding: EdgeInsets.symmetric(vertical: 22),
                child: Column(children: [
                  Icon(Icons.notifications_none_rounded, size: 42, color: qorzOrange),
                  SizedBox(height: 10),
                  Text("You're all caught up", style: TextStyle(color: qorzInk, fontWeight: FontWeight.w700)),
                  SizedBox(height: 4),
                  Text('New ride updates and alerts will appear here.', textAlign: TextAlign.center, style: TextStyle(color: Color(0xFF786F66), fontSize: 12)),
                ]),
              ),
            ),
          ],
        ),
      ),
    );
  }

  String _dateTime(DateTime? value) {
    if (value == null) return 'Not recorded';
    final d = value.toLocal();
    final date = d.day.toString().padLeft(2, '0') + '/' + d.month.toString().padLeft(2, '0') + '/' + d.year.toString();
    final hour = d.hour % 12 == 0 ? 12 : d.hour % 12;
    final time = hour.toString() + ':' + d.minute.toString().padLeft(2, '0') + (d.hour >= 12 ? ' PM' : ' AM');
    return date + ' • ' + time;
  }

  String _detailTime(dynamic value) {
    if (value == null) return 'Not recorded';
    final parsed = DateTime.tryParse(value.toString());
    return parsed == null ? 'Not recorded' : _dateTime(parsed);
  }

  String _bookingStatus(String status) {
    switch (status.toLowerCase()) {
      case 'cancelled': return 'CANCELLED';
      case 'completed': return 'COMPLETED';
      case 'requested': return 'REQUESTED';
      case 'searching': return 'FINDING HERO';
      case 'assigned': return 'HERO ASSIGNED';
      case 'accepted': return 'ACCEPTED';
      case 'arrived': return 'HERO ARRIVED';
      case 'in_progress': return 'IN PROGRESS';
      default: return status.replaceAll('_', ' ').toUpperCase();
    }
  }

  Future<void> _showTrips() async {
    await _loadBookings();
    if (!mounted) return;
    showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      backgroundColor: Colors.transparent,
      builder: (sheetContext) => DraggableScrollableSheet(
        initialChildSize: .72, maxChildSize: .94, minChildSize: .45,
        builder: (context, controller) => Container(
          decoration: const BoxDecoration(color: Colors.white, borderRadius: BorderRadius.vertical(top: Radius.circular(26))),
          child: ListView(controller: controller, padding: const EdgeInsets.fromLTRB(20, 22, 20, 30), children: [
            const Text('My Bookings', style: TextStyle(fontSize: 22, fontWeight: FontWeight.w900, color: qorzInk)),
            const SizedBox(height: 5),
            const Text('Select a booking to view its details.', style: TextStyle(color: Color(0xFF786F66), fontSize: 12)),
            const SizedBox(height: 16),
            if (tripsBusy) const Center(child: Padding(padding: EdgeInsets.all(24), child: CircularProgressIndicator(color: qorzOrange)))
            else if (tripsError != null) Text(tripsError!, style: const TextStyle(color: qorzRed))
            else if (bookings.isEmpty) const Padding(padding: EdgeInsets.symmetric(vertical: 34), child: Center(child: Text('No bookings yet. Your QORZ bookings will appear here.', textAlign: TextAlign.center)))
            else ...bookings.map((b) => Card(
              elevation: 1, color: const Color(0xFFFFFCF7), margin: const EdgeInsets.only(bottom: 10),
              shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(16)),
              child: ListTile(
                leading: const CircleAvatar(backgroundColor: Color(0xFFFFE8D4), child: Icon(Icons.route_rounded, color: qorzOrange)),
                title: Text(b.code.isEmpty ? 'QORZ Booking' : b.code, style: const TextStyle(fontWeight: FontWeight.w800, color: qorzInk)),
                subtitle: Padding(padding: const EdgeInsets.only(top: 5), child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Text(b.pickup, maxLines: 1, overflow: TextOverflow.ellipsis),
                  Text('↓  ' + b.dropoff, maxLines: 1, overflow: TextOverflow.ellipsis),
                  const SizedBox(height: 4),
                  Text(_dateTime(b.createdAt), style: const TextStyle(fontSize: 10)),
                ])),
                trailing: Text(_bookingStatus(b.status), style: TextStyle(fontSize: 9, fontWeight: FontWeight.w900, color: b.isCancelled ? qorzRed : b.isCompleted ? const Color(0xFF23834A) : qorzOrange)),
                onTap: () { Navigator.of(sheetContext).pop(); _showBookingDetails(b); },
              ),
            )),
          ]),
        ),
      ),
    );
  }

  void _showBookingDetails(CustomerBooking b) {
    final d = b.details;
    final cancelled = b.isCancelled;
    final completed = b.isCompleted;
    final distance = d['actual_travelled_km'] ?? d['distance_km'];
    final duration = d['travel_duration_minutes'];
    showDialog<void>(
      context: context,
      builder: (dialogContext) => Dialog(
        backgroundColor: Colors.white,
        insetPadding: const EdgeInsets.symmetric(horizontal: 18, vertical: 24),
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(24)),
        child: ConstrainedBox(
          constraints: BoxConstraints(maxHeight: MediaQuery.of(context).size.height * .82),
          child: SingleChildScrollView(
            padding: const EdgeInsets.fromLTRB(22, 22, 22, 24),
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Row(children: [
                const Expanded(child: Text('Booking Details', style: TextStyle(fontSize: 21, fontWeight: FontWeight.w900, color: qorzInk))),
                IconButton(onPressed: () => Navigator.pop(dialogContext), icon: const Icon(Icons.close_rounded)),
              ]),
              Container(
                width: double.infinity, padding: const EdgeInsets.all(13),
                decoration: BoxDecoration(color: cancelled ? const Color(0xFFFFEEEE) : completed ? const Color(0xFFEAF7EF) : const Color(0xFFFFF1E4), borderRadius: BorderRadius.circular(14)),
                child: Text(_bookingStatus(b.status), style: TextStyle(fontWeight: FontWeight.w900, color: cancelled ? qorzRed : completed ? const Color(0xFF23834A) : qorzOrange)),
              ),
              const SizedBox(height: 12),
              _bookingDetailRow('Booking ID', b.code.isEmpty ? b.id : b.code),
              _bookingDetailRow('Booking date & time', _dateTime(b.createdAt)),
              _bookingDetailRow('Pickup location', b.pickup),
              _bookingDetailRow('Drop location', b.dropoff),
              if (completed) ...[
                const Divider(height: 24),
                const Text('TRIP DETAILS', style: TextStyle(color: qorzOrange, fontSize: 11, fontWeight: FontWeight.w900, letterSpacing: 1.2)),
                _bookingDetailRow('Distance travelled', distance == null ? 'Not recorded' : distance.toString() + ' km'),
                _bookingDetailRow('Travel duration', duration == null ? 'Not recorded' : duration.toString() + ' minutes'),
                _bookingDetailRow('Pickup time', _detailTime(d['trip_started_at'])),
                _bookingDetailRow('Drop time', _detailTime(d['trip_finished_at'])),
                _bookingDetailRow('Scheduled pickup', _dateTime(b.scheduledAt)),
                _bookingDetailRow('Fare', 'INR ' + (b.paymentAmount > 0 ? b.paymentAmount : b.estimatedFare).toStringAsFixed(2)),
                _bookingDetailRow('Payment status', b.paymentStatus ?? 'Not recorded'),
                _bookingDetailRow('Payment method', b.paymentMethod ?? d['payment_mode']?.toString() ?? 'Not recorded'),
                const SizedBox(height: 18),
                SizedBox(width: double.infinity, child: FilledButton.icon(
                  style: FilledButton.styleFrom(backgroundColor: qorzOrange, padding: const EdgeInsets.symmetric(vertical: 14), shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14))),
                  onPressed: () => _downloadReceipt(b),
                  icon: const Icon(Icons.download_rounded),
                  label: const Text('DOWNLOAD RECEIPT', style: TextStyle(fontWeight: FontWeight.w900)),
                )),
              ],
            ]),
          ),
        ),
      ),
    );
  }

  Widget _bookingDetailRow(String label, String value) => Padding(
    padding: const EdgeInsets.symmetric(vertical: 7),
    child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
      Expanded(flex: 5, child: Text(label, style: const TextStyle(color: Color(0xFF786F66), fontSize: 12))),
      const SizedBox(width: 10),
      Expanded(flex: 6, child: Text(value, textAlign: TextAlign.right, style: const TextStyle(color: qorzInk, fontSize: 12, fontWeight: FontWeight.w700))),
    ]),
  );

  Future<void> _downloadReceipt(CustomerBooking b) async {
    try {
      final d = b.details;
      final pdf = pw.Document();
      final fare = b.paymentAmount > 0 ? b.paymentAmount : b.estimatedFare;
      pdf.addPage(pw.Page(
        pageFormat: PdfPageFormat.a4,
        margin: const pw.EdgeInsets.all(36),
        build: (context) => pw.Column(crossAxisAlignment: pw.CrossAxisAlignment.start, children: [
          pw.Text('QORZ', style: pw.TextStyle(fontSize: 26, fontWeight: pw.FontWeight.bold)),
          pw.Text('RIDE RECEIPT', style: const pw.TextStyle(fontSize: 12, letterSpacing: 2)),
          pw.SizedBox(height: 22),
          pw.Text('Booking ID: ' + (b.code.isEmpty ? b.id : b.code)),
          pw.Text('Booking date: ' + _dateTime(b.createdAt)),
          pw.Divider(),
          pw.Text('PICKUP', style: pw.TextStyle(fontWeight: pw.FontWeight.bold)),
          pw.Text(b.pickup),
          pw.Text('Pickup time: ' + _detailTime(d['trip_started_at'])),
          pw.SizedBox(height: 12),
          pw.Text('DROP', style: pw.TextStyle(fontWeight: pw.FontWeight.bold)),
          pw.Text(b.dropoff),
          pw.Text('Drop time: ' + _detailTime(d['trip_finished_at'])),
          pw.Divider(),
          pw.Text('Distance: ' + (d['actual_travelled_km'] ?? d['distance_km'] ?? 'Not recorded').toString() + ' km'),
          pw.Text('Duration: ' + (d['travel_duration_minutes'] ?? 'Not recorded').toString() + ' minutes'),
          pw.Text('Payment: ' + (b.paymentMethod ?? d['payment_mode']?.toString() ?? 'Not recorded')),
          pw.Text('Payment status: ' + (b.paymentStatus ?? 'Not recorded')),
          pw.SizedBox(height: 18),
          pw.Text('Total: INR ' + fare.toStringAsFixed(2), style: pw.TextStyle(fontSize: 18, fontWeight: pw.FontWeight.bold)),
          pw.Spacer(),
          pw.Divider(),
          pw.Text('Thank you for travelling with QORZ.', style: const pw.TextStyle(fontSize: 10)),
        ]),
      ));
      final bytes = await pdf.save();
      final code = (b.code.isEmpty ? b.id : b.code).replaceAll(RegExp(r'[^A-Za-z0-9_-]'), '_');
      await FileSaver.instance.saveFile(name: 'QORZ_Receipt_' + code, bytes: bytes, fileExtension: 'pdf', mimeType: MimeType.pdf);
      if (mounted) _notice('Receipt PDF saved successfully.');
    } catch (e) {
      if (mounted) _notice('Could not save receipt: ' + e.toString(), error: true);
    }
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
          color: Colors.white,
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
        fillColor: Colors.white,
        border: OutlineInputBorder(borderRadius: BorderRadius.circular(15), borderSide: const BorderSide(color: Color(0xFFECE2D7))),
        enabledBorder: OutlineInputBorder(borderRadius: BorderRadius.circular(15), borderSide: const BorderSide(color: Color(0xFFECE2D7))),
        focusedBorder: OutlineInputBorder(borderRadius: BorderRadius.circular(15), borderSide: const BorderSide(color: qorzOrange, width: 1.5)),
      ),
    );
  }
}
).hasMatch(email)){_notice('Enter a valid email address.',error:true);return;}
                  try { final updated=await data.updateProfile(name:profile!.name,gender:profile!.gender,email:email); setSheetState(()=>profile=updated); }
                  catch(e){_notice(e.toString().replaceFirst('Exception: ',''),error:true);}
                }),
              ],
            ]),
          ),
        ),
      ),
    );
  }

  Future<String?> _profileEditDialog(BuildContext context,String title,TextEditingController controller,{TextInputType keyboard=TextInputType.text,bool allowEmpty=false}) async {
    final result=await showDialog<String>(context:context,builder:(dialogContext)=>AlertDialog(
      title:Text(title),
      content:TextField(controller:controller,keyboardType:keyboard,autofocus:true,decoration:const InputDecoration(border:OutlineInputBorder())),
      actions:[
        TextButton(onPressed:()=>Navigator.pop(dialogContext),child:const Text('Cancel')),
        FilledButton(onPressed:()=>Navigator.pop(dialogContext,controller.text),child:const Text('Save')),
      ],
    ));
    controller.dispose();
    return result;
  }

  Widget _profileRow(String label,String value,VoidCallback onEdit,{Widget? trailing}) => Padding(
    padding: const EdgeInsets.symmetric(vertical: 7),
    child: Row(children:[
      Expanded(child:Column(crossAxisAlignment:CrossAxisAlignment.start,children:[
        Text(label,style:const TextStyle(fontSize:11,color:Color(0xFF786F66),fontWeight:FontWeight.w700)),
        const SizedBox(height:4),
        Text(value,style:const TextStyle(fontSize:15,color:qorzInk,fontWeight:FontWeight.w600)),
      ])),
      if(trailing!=null) trailing,
      TextButton(onPressed:onEdit,child:const Text('Edit',style:TextStyle(color:qorzOrange,fontWeight:FontWeight.w800))),
    ]),
  );

  Widget _headerBubble({required IconData icon, required String tooltip, required VoidCallback onTap}) {
    return Tooltip(
      message: tooltip,
      child: Material(
        color: Colors.transparent,
        child: InkWell(
          onTap: onTap,
          customBorder: const CircleBorder(),
          child: Container(
            width: 46,
            height: 46,
            decoration: BoxDecoration(
              shape: BoxShape.circle,
              gradient: const LinearGradient(
                begin: Alignment.topLeft,
                end: Alignment.bottomRight,
                colors: [Colors.white, Color(0xFFFFE6CF), Color(0xFFF5A45D)],
              ),
              border: Border.all(color: Colors.white.withValues(alpha: .95), width: 1.4),
              boxShadow: [
                BoxShadow(color: qorzOrange.withValues(alpha: .28), blurRadius: 13, offset: const Offset(0, 6)),
                const BoxShadow(color: Colors.white, blurRadius: 3, offset: Offset(-2, -2)),
              ],
            ),
            child: Icon(icon, color: qorzInk, size: 23),
          ),
        ),
      ),
    );
  }

  void _showNotifications() {
    showModalBottomSheet<void>(
      context: context,
      backgroundColor: Colors.transparent,
      builder: (ctx) => Container(
        padding: const EdgeInsets.fromLTRB(22, 22, 22, 30),
        decoration: const BoxDecoration(
          color: Colors.white,
          borderRadius: BorderRadius.vertical(top: Radius.circular(26)),
        ),
        child: const Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text('Notifications', style: TextStyle(fontSize: 22, fontWeight: FontWeight.w900, color: qorzInk)),
            SizedBox(height: 18),
            Center(
              child: Padding(
                padding: EdgeInsets.symmetric(vertical: 22),
                child: Column(children: [
                  Icon(Icons.notifications_none_rounded, size: 42, color: qorzOrange),
                  SizedBox(height: 10),
                  Text("You're all caught up", style: TextStyle(color: qorzInk, fontWeight: FontWeight.w700)),
                  SizedBox(height: 4),
                  Text('New ride updates and alerts will appear here.', textAlign: TextAlign.center, style: TextStyle(color: Color(0xFF786F66), fontSize: 12)),
                ]),
              ),
            ),
          ],
        ),
      ),
    );
  }

  String _dateTime(DateTime? value) {
    if (value == null) return 'Not recorded';
    final d = value.toLocal();
    final date = d.day.toString().padLeft(2, '0') + '/' + d.month.toString().padLeft(2, '0') + '/' + d.year.toString();
    final hour = d.hour % 12 == 0 ? 12 : d.hour % 12;
    final time = hour.toString() + ':' + d.minute.toString().padLeft(2, '0') + (d.hour >= 12 ? ' PM' : ' AM');
    return date + ' • ' + time;
  }

  String _detailTime(dynamic value) {
    if (value == null) return 'Not recorded';
    final parsed = DateTime.tryParse(value.toString());
    return parsed == null ? 'Not recorded' : _dateTime(parsed);
  }

  String _bookingStatus(String status) {
    switch (status.toLowerCase()) {
      case 'cancelled': return 'CANCELLED';
      case 'completed': return 'COMPLETED';
      case 'requested': return 'REQUESTED';
      case 'searching': return 'FINDING HERO';
      case 'assigned': return 'HERO ASSIGNED';
      case 'accepted': return 'ACCEPTED';
      case 'arrived': return 'HERO ARRIVED';
      case 'in_progress': return 'IN PROGRESS';
      default: return status.replaceAll('_', ' ').toUpperCase();
    }
  }

  Future<void> _showTrips() async {
    await _loadBookings();
    if (!mounted) return;
    showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      backgroundColor: Colors.transparent,
      builder: (sheetContext) => DraggableScrollableSheet(
        initialChildSize: .72, maxChildSize: .94, minChildSize: .45,
        builder: (context, controller) => Container(
          decoration: const BoxDecoration(color: Colors.white, borderRadius: BorderRadius.vertical(top: Radius.circular(26))),
          child: ListView(controller: controller, padding: const EdgeInsets.fromLTRB(20, 22, 20, 30), children: [
            const Text('My Bookings', style: TextStyle(fontSize: 22, fontWeight: FontWeight.w900, color: qorzInk)),
            const SizedBox(height: 5),
            const Text('Select a booking to view its details.', style: TextStyle(color: Color(0xFF786F66), fontSize: 12)),
            const SizedBox(height: 16),
            if (tripsBusy) const Center(child: Padding(padding: EdgeInsets.all(24), child: CircularProgressIndicator(color: qorzOrange)))
            else if (tripsError != null) Text(tripsError!, style: const TextStyle(color: qorzRed))
            else if (bookings.isEmpty) const Padding(padding: EdgeInsets.symmetric(vertical: 34), child: Center(child: Text('No bookings yet. Your QORZ bookings will appear here.', textAlign: TextAlign.center)))
            else ...bookings.map((b) => Card(
              elevation: 1, color: const Color(0xFFFFFCF7), margin: const EdgeInsets.only(bottom: 10),
              shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(16)),
              child: ListTile(
                leading: const CircleAvatar(backgroundColor: Color(0xFFFFE8D4), child: Icon(Icons.route_rounded, color: qorzOrange)),
                title: Text(b.code.isEmpty ? 'QORZ Booking' : b.code, style: const TextStyle(fontWeight: FontWeight.w800, color: qorzInk)),
                subtitle: Padding(padding: const EdgeInsets.only(top: 5), child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Text(b.pickup, maxLines: 1, overflow: TextOverflow.ellipsis),
                  Text('↓  ' + b.dropoff, maxLines: 1, overflow: TextOverflow.ellipsis),
                  const SizedBox(height: 4),
                  Text(_dateTime(b.createdAt), style: const TextStyle(fontSize: 10)),
                ])),
                trailing: Text(_bookingStatus(b.status), style: TextStyle(fontSize: 9, fontWeight: FontWeight.w900, color: b.isCancelled ? qorzRed : b.isCompleted ? const Color(0xFF23834A) : qorzOrange)),
                onTap: () { Navigator.of(sheetContext).pop(); _showBookingDetails(b); },
              ),
            )),
          ]),
        ),
      ),
    );
  }

  void _showBookingDetails(CustomerBooking b) {
    final d = b.details;
    final cancelled = b.isCancelled;
    final completed = b.isCompleted;
    final distance = d['actual_travelled_km'] ?? d['distance_km'];
    final duration = d['travel_duration_minutes'];
    showDialog<void>(
      context: context,
      builder: (dialogContext) => Dialog(
        backgroundColor: Colors.white,
        insetPadding: const EdgeInsets.symmetric(horizontal: 18, vertical: 24),
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(24)),
        child: ConstrainedBox(
          constraints: BoxConstraints(maxHeight: MediaQuery.of(context).size.height * .82),
          child: SingleChildScrollView(
            padding: const EdgeInsets.fromLTRB(22, 22, 22, 24),
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Row(children: [
                const Expanded(child: Text('Booking Details', style: TextStyle(fontSize: 21, fontWeight: FontWeight.w900, color: qorzInk))),
                IconButton(onPressed: () => Navigator.pop(dialogContext), icon: const Icon(Icons.close_rounded)),
              ]),
              Container(
                width: double.infinity, padding: const EdgeInsets.all(13),
                decoration: BoxDecoration(color: cancelled ? const Color(0xFFFFEEEE) : completed ? const Color(0xFFEAF7EF) : const Color(0xFFFFF1E4), borderRadius: BorderRadius.circular(14)),
                child: Text(_bookingStatus(b.status), style: TextStyle(fontWeight: FontWeight.w900, color: cancelled ? qorzRed : completed ? const Color(0xFF23834A) : qorzOrange)),
              ),
              const SizedBox(height: 12),
              _bookingDetailRow('Booking ID', b.code.isEmpty ? b.id : b.code),
              _bookingDetailRow('Booking date & time', _dateTime(b.createdAt)),
              _bookingDetailRow('Pickup location', b.pickup),
              _bookingDetailRow('Drop location', b.dropoff),
              if (completed) ...[
                const Divider(height: 24),
                const Text('TRIP DETAILS', style: TextStyle(color: qorzOrange, fontSize: 11, fontWeight: FontWeight.w900, letterSpacing: 1.2)),
                _bookingDetailRow('Distance travelled', distance == null ? 'Not recorded' : distance.toString() + ' km'),
                _bookingDetailRow('Travel duration', duration == null ? 'Not recorded' : duration.toString() + ' minutes'),
                _bookingDetailRow('Pickup time', _detailTime(d['trip_started_at'])),
                _bookingDetailRow('Drop time', _detailTime(d['trip_finished_at'])),
                _bookingDetailRow('Scheduled pickup', _dateTime(b.scheduledAt)),
                _bookingDetailRow('Fare', 'INR ' + (b.paymentAmount > 0 ? b.paymentAmount : b.estimatedFare).toStringAsFixed(2)),
                _bookingDetailRow('Payment status', b.paymentStatus ?? 'Not recorded'),
                _bookingDetailRow('Payment method', b.paymentMethod ?? d['payment_mode']?.toString() ?? 'Not recorded'),
                const SizedBox(height: 18),
                SizedBox(width: double.infinity, child: FilledButton.icon(
                  style: FilledButton.styleFrom(backgroundColor: qorzOrange, padding: const EdgeInsets.symmetric(vertical: 14), shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14))),
                  onPressed: () => _downloadReceipt(b),
                  icon: const Icon(Icons.download_rounded),
                  label: const Text('DOWNLOAD RECEIPT', style: TextStyle(fontWeight: FontWeight.w900)),
                )),
              ],
            ]),
          ),
        ),
      ),
    );
  }

  Widget _bookingDetailRow(String label, String value) => Padding(
    padding: const EdgeInsets.symmetric(vertical: 7),
    child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
      Expanded(flex: 5, child: Text(label, style: const TextStyle(color: Color(0xFF786F66), fontSize: 12))),
      const SizedBox(width: 10),
      Expanded(flex: 6, child: Text(value, textAlign: TextAlign.right, style: const TextStyle(color: qorzInk, fontSize: 12, fontWeight: FontWeight.w700))),
    ]),
  );

  Future<void> _downloadReceipt(CustomerBooking b) async {
    try {
      final d = b.details;
      final pdf = pw.Document();
      final fare = b.paymentAmount > 0 ? b.paymentAmount : b.estimatedFare;
      pdf.addPage(pw.Page(
        pageFormat: PdfPageFormat.a4,
        margin: const pw.EdgeInsets.all(36),
        build: (context) => pw.Column(crossAxisAlignment: pw.CrossAxisAlignment.start, children: [
          pw.Text('QORZ', style: pw.TextStyle(fontSize: 26, fontWeight: pw.FontWeight.bold)),
          pw.Text('RIDE RECEIPT', style: const pw.TextStyle(fontSize: 12, letterSpacing: 2)),
          pw.SizedBox(height: 22),
          pw.Text('Booking ID: ' + (b.code.isEmpty ? b.id : b.code)),
          pw.Text('Booking date: ' + _dateTime(b.createdAt)),
          pw.Divider(),
          pw.Text('PICKUP', style: pw.TextStyle(fontWeight: pw.FontWeight.bold)),
          pw.Text(b.pickup),
          pw.Text('Pickup time: ' + _detailTime(d['trip_started_at'])),
          pw.SizedBox(height: 12),
          pw.Text('DROP', style: pw.TextStyle(fontWeight: pw.FontWeight.bold)),
          pw.Text(b.dropoff),
          pw.Text('Drop time: ' + _detailTime(d['trip_finished_at'])),
          pw.Divider(),
          pw.Text('Distance: ' + (d['actual_travelled_km'] ?? d['distance_km'] ?? 'Not recorded').toString() + ' km'),
          pw.Text('Duration: ' + (d['travel_duration_minutes'] ?? 'Not recorded').toString() + ' minutes'),
          pw.Text('Payment: ' + (b.paymentMethod ?? d['payment_mode']?.toString() ?? 'Not recorded')),
          pw.Text('Payment status: ' + (b.paymentStatus ?? 'Not recorded')),
          pw.SizedBox(height: 18),
          pw.Text('Total: INR ' + fare.toStringAsFixed(2), style: pw.TextStyle(fontSize: 18, fontWeight: pw.FontWeight.bold)),
          pw.Spacer(),
          pw.Divider(),
          pw.Text('Thank you for travelling with QORZ.', style: const pw.TextStyle(fontSize: 10)),
        ]),
      ));
      final bytes = await pdf.save();
      final code = (b.code.isEmpty ? b.id : b.code).replaceAll(RegExp(r'[^A-Za-z0-9_-]'), '_');
      await FileSaver.instance.saveFile(name: 'QORZ_Receipt_' + code, bytes: bytes, fileExtension: 'pdf', mimeType: MimeType.pdf);
      if (mounted) _notice('Receipt PDF saved successfully.');
    } catch (e) {
      if (mounted) _notice('Could not save receipt: ' + e.toString(), error: true);
    }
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
          color: Colors.white,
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
        fillColor: Colors.white,
        border: OutlineInputBorder(borderRadius: BorderRadius.circular(15), borderSide: const BorderSide(color: Color(0xFFECE2D7))),
        enabledBorder: OutlineInputBorder(borderRadius: BorderRadius.circular(15), borderSide: const BorderSide(color: Color(0xFFECE2D7))),
        focusedBorder: OutlineInputBorder(borderRadius: BorderRadius.circular(15), borderSide: const BorderSide(color: qorzOrange, width: 1.5)),
      ),
    );
  }
}
).hasMatch(email)) { _notice('Enter a valid email address.', error: true); return; }
                  try {
                    final updated = await data.updateProfile(name: profile!.name, gender: profile!.gender, email: email);
                    setSheetState(() => profile = updated);
                  } catch (e) { _notice(e.toString().replaceFirst('Exception: ', ''), error: true); }
                }),
              ],
            ]),
          ),
        ),
      ),
    );
  }

  Future<String?> _profileTextDialog(BuildContext context, String title, String initial, {TextInputType keyboard = TextInputType.text, String? hint, bool allowEmpty = false}) async {
    final controller = TextEditingController(text: initial);
    final value = await showDialog<String>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        title: Text(title),
        content: TextField(controller: controller, autofocus: true, keyboardType: keyboard, decoration: InputDecoration(hintText: hint, border: const OutlineInputBorder())),
        actions: [
          TextButton(onPressed: () => Navigator.pop(dialogContext), child: const Text('Cancel')),
          FilledButton(onPressed: () => Navigator.pop(dialogContext, controller.text), child: const Text('Continue')),
        ],
      ),
    );
    controller.dispose();
    return value;
  }

  Widget _profileRow(String label, String value, VoidCallback onEdit, {Widget? trailing}) => Padding(
    padding: const EdgeInsets.symmetric(vertical: 9),
    child: Row(children: [
      Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Text(label, style: const TextStyle(fontSize: 11, color: Color(0xFF786F66), fontWeight: FontWeight.w700)),
        const SizedBox(height: 4),
        Text(value, style: const TextStyle(fontSize: 15, color: qorzInk, fontWeight: FontWeight.w600)),
      ])),
      if (trailing != null) trailing,
      TextButton(onPressed: onEdit, child: const Text('Edit', style: TextStyle(color: qorzOrange, fontWeight: FontWeight.w800))),
    ]),
  );

  Widget _headerBubble({required IconData icon, required String tooltip, required VoidCallback onTap}) {
    return Tooltip(
      message: tooltip,
      child: Material(
        color: Colors.transparent,
        child: InkWell(
          onTap: onTap,
          customBorder: const CircleBorder(),
          child: Container(
            width: 46,
            height: 46,
            decoration: BoxDecoration(
              shape: BoxShape.circle,
              gradient: const LinearGradient(
                begin: Alignment.topLeft,
                end: Alignment.bottomRight,
                colors: [Colors.white, Color(0xFFFFE6CF), Color(0xFFF5A45D)],
              ),
              border: Border.all(color: Colors.white.withValues(alpha: .95), width: 1.4),
              boxShadow: [
                BoxShadow(color: qorzOrange.withValues(alpha: .28), blurRadius: 13, offset: const Offset(0, 6)),
                const BoxShadow(color: Colors.white, blurRadius: 3, offset: Offset(-2, -2)),
              ],
            ),
            child: Icon(icon, color: qorzInk, size: 23),
          ),
        ),
      ),
    );
  }

  void _showNotifications() {
    showModalBottomSheet<void>(
      context: context,
      backgroundColor: Colors.transparent,
      builder: (ctx) => Container(
        padding: const EdgeInsets.fromLTRB(22, 22, 22, 30),
        decoration: const BoxDecoration(
          color: Colors.white,
          borderRadius: BorderRadius.vertical(top: Radius.circular(26)),
        ),
        child: const Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text('Notifications', style: TextStyle(fontSize: 22, fontWeight: FontWeight.w900, color: qorzInk)),
            SizedBox(height: 18),
            Center(
              child: Padding(
                padding: EdgeInsets.symmetric(vertical: 22),
                child: Column(children: [
                  Icon(Icons.notifications_none_rounded, size: 42, color: qorzOrange),
                  SizedBox(height: 10),
                  Text("You're all caught up", style: TextStyle(color: qorzInk, fontWeight: FontWeight.w700)),
                  SizedBox(height: 4),
                  Text('New ride updates and alerts will appear here.', textAlign: TextAlign.center, style: TextStyle(color: Color(0xFF786F66), fontSize: 12)),
                ]),
              ),
            ),
          ],
        ),
      ),
    );
  }

  String _dateTime(DateTime? value) {
    if (value == null) return 'Not recorded';
    final d = value.toLocal();
    final date = d.day.toString().padLeft(2, '0') + '/' + d.month.toString().padLeft(2, '0') + '/' + d.year.toString();
    final hour = d.hour % 12 == 0 ? 12 : d.hour % 12;
    final time = hour.toString() + ':' + d.minute.toString().padLeft(2, '0') + (d.hour >= 12 ? ' PM' : ' AM');
    return date + ' • ' + time;
  }

  String _detailTime(dynamic value) {
    if (value == null) return 'Not recorded';
    final parsed = DateTime.tryParse(value.toString());
    return parsed == null ? 'Not recorded' : _dateTime(parsed);
  }

  String _bookingStatus(String status) {
    switch (status.toLowerCase()) {
      case 'cancelled': return 'CANCELLED';
      case 'completed': return 'COMPLETED';
      case 'requested': return 'REQUESTED';
      case 'searching': return 'FINDING HERO';
      case 'assigned': return 'HERO ASSIGNED';
      case 'accepted': return 'ACCEPTED';
      case 'arrived': return 'HERO ARRIVED';
      case 'in_progress': return 'IN PROGRESS';
      default: return status.replaceAll('_', ' ').toUpperCase();
    }
  }

  Future<void> _showTrips() async {
    await _loadBookings();
    if (!mounted) return;
    showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      backgroundColor: Colors.transparent,
      builder: (sheetContext) => DraggableScrollableSheet(
        initialChildSize: .72, maxChildSize: .94, minChildSize: .45,
        builder: (context, controller) => Container(
          decoration: const BoxDecoration(color: Colors.white, borderRadius: BorderRadius.vertical(top: Radius.circular(26))),
          child: ListView(controller: controller, padding: const EdgeInsets.fromLTRB(20, 22, 20, 30), children: [
            const Text('My Bookings', style: TextStyle(fontSize: 22, fontWeight: FontWeight.w900, color: qorzInk)),
            const SizedBox(height: 5),
            const Text('Select a booking to view its details.', style: TextStyle(color: Color(0xFF786F66), fontSize: 12)),
            const SizedBox(height: 16),
            if (tripsBusy) const Center(child: Padding(padding: EdgeInsets.all(24), child: CircularProgressIndicator(color: qorzOrange)))
            else if (tripsError != null) Text(tripsError!, style: const TextStyle(color: qorzRed))
            else if (bookings.isEmpty) const Padding(padding: EdgeInsets.symmetric(vertical: 34), child: Center(child: Text('No bookings yet. Your QORZ bookings will appear here.', textAlign: TextAlign.center)))
            else ...bookings.map((b) => Card(
              elevation: 1, color: const Color(0xFFFFFCF7), margin: const EdgeInsets.only(bottom: 10),
              shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(16)),
              child: ListTile(
                leading: const CircleAvatar(backgroundColor: Color(0xFFFFE8D4), child: Icon(Icons.route_rounded, color: qorzOrange)),
                title: Text(b.code.isEmpty ? 'QORZ Booking' : b.code, style: const TextStyle(fontWeight: FontWeight.w800, color: qorzInk)),
                subtitle: Padding(padding: const EdgeInsets.only(top: 5), child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Text(b.pickup, maxLines: 1, overflow: TextOverflow.ellipsis),
                  Text('↓  ' + b.dropoff, maxLines: 1, overflow: TextOverflow.ellipsis),
                  const SizedBox(height: 4),
                  Text(_dateTime(b.createdAt), style: const TextStyle(fontSize: 10)),
                ])),
                trailing: Text(_bookingStatus(b.status), style: TextStyle(fontSize: 9, fontWeight: FontWeight.w900, color: b.isCancelled ? qorzRed : b.isCompleted ? const Color(0xFF23834A) : qorzOrange)),
                onTap: () { Navigator.of(sheetContext).pop(); _showBookingDetails(b); },
              ),
            )),
          ]),
        ),
      ),
    );
  }

  void _showBookingDetails(CustomerBooking b) {
    final d = b.details;
    final cancelled = b.isCancelled;
    final completed = b.isCompleted;
    final distance = d['actual_travelled_km'] ?? d['distance_km'];
    final duration = d['travel_duration_minutes'];
    showDialog<void>(
      context: context,
      builder: (dialogContext) => Dialog(
        backgroundColor: Colors.white,
        insetPadding: const EdgeInsets.symmetric(horizontal: 18, vertical: 24),
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(24)),
        child: ConstrainedBox(
          constraints: BoxConstraints(maxHeight: MediaQuery.of(context).size.height * .82),
          child: SingleChildScrollView(
            padding: const EdgeInsets.fromLTRB(22, 22, 22, 24),
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Row(children: [
                const Expanded(child: Text('Booking Details', style: TextStyle(fontSize: 21, fontWeight: FontWeight.w900, color: qorzInk))),
                IconButton(onPressed: () => Navigator.pop(dialogContext), icon: const Icon(Icons.close_rounded)),
              ]),
              Container(
                width: double.infinity, padding: const EdgeInsets.all(13),
                decoration: BoxDecoration(color: cancelled ? const Color(0xFFFFEEEE) : completed ? const Color(0xFFEAF7EF) : const Color(0xFFFFF1E4), borderRadius: BorderRadius.circular(14)),
                child: Text(_bookingStatus(b.status), style: TextStyle(fontWeight: FontWeight.w900, color: cancelled ? qorzRed : completed ? const Color(0xFF23834A) : qorzOrange)),
              ),
              const SizedBox(height: 12),
              _bookingDetailRow('Booking ID', b.code.isEmpty ? b.id : b.code),
              _bookingDetailRow('Booking date & time', _dateTime(b.createdAt)),
              _bookingDetailRow('Pickup location', b.pickup),
              _bookingDetailRow('Drop location', b.dropoff),
              if (completed) ...[
                const Divider(height: 24),
                const Text('TRIP DETAILS', style: TextStyle(color: qorzOrange, fontSize: 11, fontWeight: FontWeight.w900, letterSpacing: 1.2)),
                _bookingDetailRow('Distance travelled', distance == null ? 'Not recorded' : distance.toString() + ' km'),
                _bookingDetailRow('Travel duration', duration == null ? 'Not recorded' : duration.toString() + ' minutes'),
                _bookingDetailRow('Pickup time', _detailTime(d['trip_started_at'])),
                _bookingDetailRow('Drop time', _detailTime(d['trip_finished_at'])),
                _bookingDetailRow('Scheduled pickup', _dateTime(b.scheduledAt)),
                _bookingDetailRow('Fare', 'INR ' + (b.paymentAmount > 0 ? b.paymentAmount : b.estimatedFare).toStringAsFixed(2)),
                _bookingDetailRow('Payment status', b.paymentStatus ?? 'Not recorded'),
                _bookingDetailRow('Payment method', b.paymentMethod ?? d['payment_mode']?.toString() ?? 'Not recorded'),
                const SizedBox(height: 18),
                SizedBox(width: double.infinity, child: FilledButton.icon(
                  style: FilledButton.styleFrom(backgroundColor: qorzOrange, padding: const EdgeInsets.symmetric(vertical: 14), shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14))),
                  onPressed: () => _downloadReceipt(b),
                  icon: const Icon(Icons.download_rounded),
                  label: const Text('DOWNLOAD RECEIPT', style: TextStyle(fontWeight: FontWeight.w900)),
                )),
              ],
            ]),
          ),
        ),
      ),
    );
  }

  Widget _bookingDetailRow(String label, String value) => Padding(
    padding: const EdgeInsets.symmetric(vertical: 7),
    child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
      Expanded(flex: 5, child: Text(label, style: const TextStyle(color: Color(0xFF786F66), fontSize: 12))),
      const SizedBox(width: 10),
      Expanded(flex: 6, child: Text(value, textAlign: TextAlign.right, style: const TextStyle(color: qorzInk, fontSize: 12, fontWeight: FontWeight.w700))),
    ]),
  );

  Future<void> _downloadReceipt(CustomerBooking b) async {
    try {
      final d = b.details;
      final pdf = pw.Document();
      final fare = b.paymentAmount > 0 ? b.paymentAmount : b.estimatedFare;
      pdf.addPage(pw.Page(
        pageFormat: PdfPageFormat.a4,
        margin: const pw.EdgeInsets.all(36),
        build: (context) => pw.Column(crossAxisAlignment: pw.CrossAxisAlignment.start, children: [
          pw.Text('QORZ', style: pw.TextStyle(fontSize: 26, fontWeight: pw.FontWeight.bold)),
          pw.Text('RIDE RECEIPT', style: const pw.TextStyle(fontSize: 12, letterSpacing: 2)),
          pw.SizedBox(height: 22),
          pw.Text('Booking ID: ' + (b.code.isEmpty ? b.id : b.code)),
          pw.Text('Booking date: ' + _dateTime(b.createdAt)),
          pw.Divider(),
          pw.Text('PICKUP', style: pw.TextStyle(fontWeight: pw.FontWeight.bold)),
          pw.Text(b.pickup),
          pw.Text('Pickup time: ' + _detailTime(d['trip_started_at'])),
          pw.SizedBox(height: 12),
          pw.Text('DROP', style: pw.TextStyle(fontWeight: pw.FontWeight.bold)),
          pw.Text(b.dropoff),
          pw.Text('Drop time: ' + _detailTime(d['trip_finished_at'])),
          pw.Divider(),
          pw.Text('Distance: ' + (d['actual_travelled_km'] ?? d['distance_km'] ?? 'Not recorded').toString() + ' km'),
          pw.Text('Duration: ' + (d['travel_duration_minutes'] ?? 'Not recorded').toString() + ' minutes'),
          pw.Text('Payment: ' + (b.paymentMethod ?? d['payment_mode']?.toString() ?? 'Not recorded')),
          pw.Text('Payment status: ' + (b.paymentStatus ?? 'Not recorded')),
          pw.SizedBox(height: 18),
          pw.Text('Total: INR ' + fare.toStringAsFixed(2), style: pw.TextStyle(fontSize: 18, fontWeight: pw.FontWeight.bold)),
          pw.Spacer(),
          pw.Divider(),
          pw.Text('Thank you for travelling with QORZ.', style: const pw.TextStyle(fontSize: 10)),
        ]),
      ));
      final bytes = await pdf.save();
      final code = (b.code.isEmpty ? b.id : b.code).replaceAll(RegExp(r'[^A-Za-z0-9_-]'), '_');
      await FileSaver.instance.saveFile(name: 'QORZ_Receipt_' + code, bytes: bytes, fileExtension: 'pdf', mimeType: MimeType.pdf);
      if (mounted) _notice('Receipt PDF saved successfully.');
    } catch (e) {
      if (mounted) _notice('Could not save receipt: ' + e.toString(), error: true);
    }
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
          color: Colors.white,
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
        fillColor: Colors.white,
        border: OutlineInputBorder(borderRadius: BorderRadius.circular(15), borderSide: const BorderSide(color: Color(0xFFECE2D7))),
        enabledBorder: OutlineInputBorder(borderRadius: BorderRadius.circular(15), borderSide: const BorderSide(color: Color(0xFFECE2D7))),
        focusedBorder: OutlineInputBorder(borderRadius: BorderRadius.circular(15), borderSide: const BorderSide(color: qorzOrange, width: 1.5)),
      ),
    );
  }
}
).hasMatch(email)){_notice('Enter a valid email address.',error:true);return;}
                  try { final updated=await data.updateProfile(name:profile!.name,gender:profile!.gender,email:email); setSheetState(()=>profile=updated); }
                  catch(e){_notice(e.toString().replaceFirst('Exception: ',''),error:true);}
                }),
              ],
            ]),
          ),
        ),
      ),
    );
  }

  Future<String?> _profileEditDialog(BuildContext context,String title,TextEditingController controller,{TextInputType keyboard=TextInputType.text,bool allowEmpty=false}) async {
    final result=await showDialog<String>(context:context,builder:(dialogContext)=>AlertDialog(
      title:Text(title),
      content:TextField(controller:controller,keyboardType:keyboard,autofocus:true,decoration:const InputDecoration(border:OutlineInputBorder())),
      actions:[
        TextButton(onPressed:()=>Navigator.pop(dialogContext),child:const Text('Cancel')),
        FilledButton(onPressed:()=>Navigator.pop(dialogContext,controller.text),child:const Text('Save')),
      ],
    ));
    controller.dispose();
    return result;
  }

  Widget _profileRow(String label,String value,VoidCallback onEdit,{Widget? trailing}) => Padding(
    padding: const EdgeInsets.symmetric(vertical: 7),
    child: Row(children:[
      Expanded(child:Column(crossAxisAlignment:CrossAxisAlignment.start,children:[
        Text(label,style:const TextStyle(fontSize:11,color:Color(0xFF786F66),fontWeight:FontWeight.w700)),
        const SizedBox(height:4),
        Text(value,style:const TextStyle(fontSize:15,color:qorzInk,fontWeight:FontWeight.w600)),
      ])),
      if(trailing!=null) trailing,
      TextButton(onPressed:onEdit,child:const Text('Edit',style:TextStyle(color:qorzOrange,fontWeight:FontWeight.w800))),
    ]),
  );

  Widget _headerBubble({required IconData icon, required String tooltip, required VoidCallback onTap}) {
    return Tooltip(
      message: tooltip,
      child: Material(
        color: Colors.transparent,
        child: InkWell(
          onTap: onTap,
          customBorder: const CircleBorder(),
          child: Container(
            width: 46,
            height: 46,
            decoration: BoxDecoration(
              shape: BoxShape.circle,
              gradient: const LinearGradient(
                begin: Alignment.topLeft,
                end: Alignment.bottomRight,
                colors: [Colors.white, Color(0xFFFFE6CF), Color(0xFFF5A45D)],
              ),
              border: Border.all(color: Colors.white.withValues(alpha: .95), width: 1.4),
              boxShadow: [
                BoxShadow(color: qorzOrange.withValues(alpha: .28), blurRadius: 13, offset: const Offset(0, 6)),
                const BoxShadow(color: Colors.white, blurRadius: 3, offset: Offset(-2, -2)),
              ],
            ),
            child: Icon(icon, color: qorzInk, size: 23),
          ),
        ),
      ),
    );
  }

  void _showNotifications() {
    showModalBottomSheet<void>(
      context: context,
      backgroundColor: Colors.transparent,
      builder: (ctx) => Container(
        padding: const EdgeInsets.fromLTRB(22, 22, 22, 30),
        decoration: const BoxDecoration(
          color: Colors.white,
          borderRadius: BorderRadius.vertical(top: Radius.circular(26)),
        ),
        child: const Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text('Notifications', style: TextStyle(fontSize: 22, fontWeight: FontWeight.w900, color: qorzInk)),
            SizedBox(height: 18),
            Center(
              child: Padding(
                padding: EdgeInsets.symmetric(vertical: 22),
                child: Column(children: [
                  Icon(Icons.notifications_none_rounded, size: 42, color: qorzOrange),
                  SizedBox(height: 10),
                  Text("You're all caught up", style: TextStyle(color: qorzInk, fontWeight: FontWeight.w700)),
                  SizedBox(height: 4),
                  Text('New ride updates and alerts will appear here.', textAlign: TextAlign.center, style: TextStyle(color: Color(0xFF786F66), fontSize: 12)),
                ]),
              ),
            ),
          ],
        ),
      ),
    );
  }

  String _dateTime(DateTime? value) {
    if (value == null) return 'Not recorded';
    final d = value.toLocal();
    final date = d.day.toString().padLeft(2, '0') + '/' + d.month.toString().padLeft(2, '0') + '/' + d.year.toString();
    final hour = d.hour % 12 == 0 ? 12 : d.hour % 12;
    final time = hour.toString() + ':' + d.minute.toString().padLeft(2, '0') + (d.hour >= 12 ? ' PM' : ' AM');
    return date + ' • ' + time;
  }

  String _detailTime(dynamic value) {
    if (value == null) return 'Not recorded';
    final parsed = DateTime.tryParse(value.toString());
    return parsed == null ? 'Not recorded' : _dateTime(parsed);
  }

  String _bookingStatus(String status) {
    switch (status.toLowerCase()) {
      case 'cancelled': return 'CANCELLED';
      case 'completed': return 'COMPLETED';
      case 'requested': return 'REQUESTED';
      case 'searching': return 'FINDING HERO';
      case 'assigned': return 'HERO ASSIGNED';
      case 'accepted': return 'ACCEPTED';
      case 'arrived': return 'HERO ARRIVED';
      case 'in_progress': return 'IN PROGRESS';
      default: return status.replaceAll('_', ' ').toUpperCase();
    }
  }

  Future<void> _showTrips() async {
    await _loadBookings();
    if (!mounted) return;
    showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      backgroundColor: Colors.transparent,
      builder: (sheetContext) => DraggableScrollableSheet(
        initialChildSize: .72, maxChildSize: .94, minChildSize: .45,
        builder: (context, controller) => Container(
          decoration: const BoxDecoration(color: Colors.white, borderRadius: BorderRadius.vertical(top: Radius.circular(26))),
          child: ListView(controller: controller, padding: const EdgeInsets.fromLTRB(20, 22, 20, 30), children: [
            const Text('My Bookings', style: TextStyle(fontSize: 22, fontWeight: FontWeight.w900, color: qorzInk)),
            const SizedBox(height: 5),
            const Text('Select a booking to view its details.', style: TextStyle(color: Color(0xFF786F66), fontSize: 12)),
            const SizedBox(height: 16),
            if (tripsBusy) const Center(child: Padding(padding: EdgeInsets.all(24), child: CircularProgressIndicator(color: qorzOrange)))
            else if (tripsError != null) Text(tripsError!, style: const TextStyle(color: qorzRed))
            else if (bookings.isEmpty) const Padding(padding: EdgeInsets.symmetric(vertical: 34), child: Center(child: Text('No bookings yet. Your QORZ bookings will appear here.', textAlign: TextAlign.center)))
            else ...bookings.map((b) => Card(
              elevation: 1, color: const Color(0xFFFFFCF7), margin: const EdgeInsets.only(bottom: 10),
              shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(16)),
              child: ListTile(
                leading: const CircleAvatar(backgroundColor: Color(0xFFFFE8D4), child: Icon(Icons.route_rounded, color: qorzOrange)),
                title: Text(b.code.isEmpty ? 'QORZ Booking' : b.code, style: const TextStyle(fontWeight: FontWeight.w800, color: qorzInk)),
                subtitle: Padding(padding: const EdgeInsets.only(top: 5), child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Text(b.pickup, maxLines: 1, overflow: TextOverflow.ellipsis),
                  Text('↓  ' + b.dropoff, maxLines: 1, overflow: TextOverflow.ellipsis),
                  const SizedBox(height: 4),
                  Text(_dateTime(b.createdAt), style: const TextStyle(fontSize: 10)),
                ])),
                trailing: Text(_bookingStatus(b.status), style: TextStyle(fontSize: 9, fontWeight: FontWeight.w900, color: b.isCancelled ? qorzRed : b.isCompleted ? const Color(0xFF23834A) : qorzOrange)),
                onTap: () { Navigator.of(sheetContext).pop(); _showBookingDetails(b); },
              ),
            )),
          ]),
        ),
      ),
    );
  }

  void _showBookingDetails(CustomerBooking b) {
    final d = b.details;
    final cancelled = b.isCancelled;
    final completed = b.isCompleted;
    final distance = d['actual_travelled_km'] ?? d['distance_km'];
    final duration = d['travel_duration_minutes'];
    showDialog<void>(
      context: context,
      builder: (dialogContext) => Dialog(
        backgroundColor: Colors.white,
        insetPadding: const EdgeInsets.symmetric(horizontal: 18, vertical: 24),
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(24)),
        child: ConstrainedBox(
          constraints: BoxConstraints(maxHeight: MediaQuery.of(context).size.height * .82),
          child: SingleChildScrollView(
            padding: const EdgeInsets.fromLTRB(22, 22, 22, 24),
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Row(children: [
                const Expanded(child: Text('Booking Details', style: TextStyle(fontSize: 21, fontWeight: FontWeight.w900, color: qorzInk))),
                IconButton(onPressed: () => Navigator.pop(dialogContext), icon: const Icon(Icons.close_rounded)),
              ]),
              Container(
                width: double.infinity, padding: const EdgeInsets.all(13),
                decoration: BoxDecoration(color: cancelled ? const Color(0xFFFFEEEE) : completed ? const Color(0xFFEAF7EF) : const Color(0xFFFFF1E4), borderRadius: BorderRadius.circular(14)),
                child: Text(_bookingStatus(b.status), style: TextStyle(fontWeight: FontWeight.w900, color: cancelled ? qorzRed : completed ? const Color(0xFF23834A) : qorzOrange)),
              ),
              const SizedBox(height: 12),
              _bookingDetailRow('Booking ID', b.code.isEmpty ? b.id : b.code),
              _bookingDetailRow('Booking date & time', _dateTime(b.createdAt)),
              _bookingDetailRow('Pickup location', b.pickup),
              _bookingDetailRow('Drop location', b.dropoff),
              if (completed) ...[
                const Divider(height: 24),
                const Text('TRIP DETAILS', style: TextStyle(color: qorzOrange, fontSize: 11, fontWeight: FontWeight.w900, letterSpacing: 1.2)),
                _bookingDetailRow('Distance travelled', distance == null ? 'Not recorded' : distance.toString() + ' km'),
                _bookingDetailRow('Travel duration', duration == null ? 'Not recorded' : duration.toString() + ' minutes'),
                _bookingDetailRow('Pickup time', _detailTime(d['trip_started_at'])),
                _bookingDetailRow('Drop time', _detailTime(d['trip_finished_at'])),
                _bookingDetailRow('Scheduled pickup', _dateTime(b.scheduledAt)),
                _bookingDetailRow('Fare', 'INR ' + (b.paymentAmount > 0 ? b.paymentAmount : b.estimatedFare).toStringAsFixed(2)),
                _bookingDetailRow('Payment status', b.paymentStatus ?? 'Not recorded'),
                _bookingDetailRow('Payment method', b.paymentMethod ?? d['payment_mode']?.toString() ?? 'Not recorded'),
                const SizedBox(height: 18),
                SizedBox(width: double.infinity, child: FilledButton.icon(
                  style: FilledButton.styleFrom(backgroundColor: qorzOrange, padding: const EdgeInsets.symmetric(vertical: 14), shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14))),
                  onPressed: () => _downloadReceipt(b),
                  icon: const Icon(Icons.download_rounded),
                  label: const Text('DOWNLOAD RECEIPT', style: TextStyle(fontWeight: FontWeight.w900)),
                )),
              ],
            ]),
          ),
        ),
      ),
    );
  }

  Widget _bookingDetailRow(String label, String value) => Padding(
    padding: const EdgeInsets.symmetric(vertical: 7),
    child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
      Expanded(flex: 5, child: Text(label, style: const TextStyle(color: Color(0xFF786F66), fontSize: 12))),
      const SizedBox(width: 10),
      Expanded(flex: 6, child: Text(value, textAlign: TextAlign.right, style: const TextStyle(color: qorzInk, fontSize: 12, fontWeight: FontWeight.w700))),
    ]),
  );

  Future<void> _downloadReceipt(CustomerBooking b) async {
    try {
      final d = b.details;
      final pdf = pw.Document();
      final fare = b.paymentAmount > 0 ? b.paymentAmount : b.estimatedFare;
      pdf.addPage(pw.Page(
        pageFormat: PdfPageFormat.a4,
        margin: const pw.EdgeInsets.all(36),
        build: (context) => pw.Column(crossAxisAlignment: pw.CrossAxisAlignment.start, children: [
          pw.Text('QORZ', style: pw.TextStyle(fontSize: 26, fontWeight: pw.FontWeight.bold)),
          pw.Text('RIDE RECEIPT', style: const pw.TextStyle(fontSize: 12, letterSpacing: 2)),
          pw.SizedBox(height: 22),
          pw.Text('Booking ID: ' + (b.code.isEmpty ? b.id : b.code)),
          pw.Text('Booking date: ' + _dateTime(b.createdAt)),
          pw.Divider(),
          pw.Text('PICKUP', style: pw.TextStyle(fontWeight: pw.FontWeight.bold)),
          pw.Text(b.pickup),
          pw.Text('Pickup time: ' + _detailTime(d['trip_started_at'])),
          pw.SizedBox(height: 12),
          pw.Text('DROP', style: pw.TextStyle(fontWeight: pw.FontWeight.bold)),
          pw.Text(b.dropoff),
          pw.Text('Drop time: ' + _detailTime(d['trip_finished_at'])),
          pw.Divider(),
          pw.Text('Distance: ' + (d['actual_travelled_km'] ?? d['distance_km'] ?? 'Not recorded').toString() + ' km'),
          pw.Text('Duration: ' + (d['travel_duration_minutes'] ?? 'Not recorded').toString() + ' minutes'),
          pw.Text('Payment: ' + (b.paymentMethod ?? d['payment_mode']?.toString() ?? 'Not recorded')),
          pw.Text('Payment status: ' + (b.paymentStatus ?? 'Not recorded')),
          pw.SizedBox(height: 18),
          pw.Text('Total: INR ' + fare.toStringAsFixed(2), style: pw.TextStyle(fontSize: 18, fontWeight: pw.FontWeight.bold)),
          pw.Spacer(),
          pw.Divider(),
          pw.Text('Thank you for travelling with QORZ.', style: const pw.TextStyle(fontSize: 10)),
        ]),
      ));
      final bytes = await pdf.save();
      final code = (b.code.isEmpty ? b.id : b.code).replaceAll(RegExp(r'[^A-Za-z0-9_-]'), '_');
      await FileSaver.instance.saveFile(name: 'QORZ_Receipt_' + code, bytes: bytes, fileExtension: 'pdf', mimeType: MimeType.pdf);
      if (mounted) _notice('Receipt PDF saved successfully.');
    } catch (e) {
      if (mounted) _notice('Could not save receipt: ' + e.toString(), error: true);
    }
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
          color: Colors.white,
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
        fillColor: Colors.white,
        border: OutlineInputBorder(borderRadius: BorderRadius.circular(15), borderSide: const BorderSide(color: Color(0xFFECE2D7))),
        enabledBorder: OutlineInputBorder(borderRadius: BorderRadius.circular(15), borderSide: const BorderSide(color: Color(0xFFECE2D7))),
        focusedBorder: OutlineInputBorder(borderRadius: BorderRadius.circular(15), borderSide: const BorderSide(color: qorzOrange, width: 1.5)),
      ),
    );
  }
}
