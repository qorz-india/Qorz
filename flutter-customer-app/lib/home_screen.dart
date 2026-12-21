import 'package:flutter/material.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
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
        child: CustomScrollView(
          slivers: [
            SliverPadding(
              padding: const EdgeInsets.fromLTRB(22, 18, 22, 28),
              sliver: SliverList(delegate: SliverChildListDelegate([
                Row(children: [
                  _headerBubble(
                    icon: Icons.menu_rounded,
                    tooltip: 'Menu',
                    onTap: () => scaffoldKey.currentState?.openDrawer(),
                  ),
                  const SizedBox(width: 12),
                  const Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    Text('QORZ', style: TextStyle(fontSize: 22, fontWeight: FontWeight.w900, letterSpacing: 1.2, color: qorzInk)),
                    Text('YOUR JOURNEY STARTS HERE', style: TextStyle(fontSize: 8, letterSpacing: 1.3, fontWeight: FontWeight.w800, color: qorzOrange)),
                  ])),
                  _headerBubble(
                    icon: Icons.notifications_none_rounded,
                    tooltip: 'Notifications',
                    onTap: _showNotifications,
                  ),
                  const SizedBox(width: 8),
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
                        onPressed: bookingBusy ? null : _requestRide,
                        child: bookingBusy ? const SizedBox(width:22,height:22,child:CircularProgressIndicator(strokeWidth:2,color:Colors.white)) : const Text('REQUEST RIDE', style: TextStyle(fontWeight: FontWeight.w900, letterSpacing: .8)),
                      ),
                    ),
                  ]),
                ),
                const SizedBox(height: 24),
                const Text('Your QORZ journeys', style: TextStyle(color: qorzInk, fontSize: 19, fontWeight: FontWeight.w800)),
                const SizedBox(height: 12),
                Container(
                  padding: const EdgeInsets.all(20),
                  decoration: BoxDecoration(color: Colors.white, borderRadius: BorderRadius.circular(22)),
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
      bottomNavigationBar: SafeArea(
        top: false,
        child: Padding(
          padding: EdgeInsets.fromLTRB(
            MediaQuery.of(context).size.width * .15,
            0,
            MediaQuery.of(context).size.width * .15,
            9,
          ),
          child: Container(
            height: 76,
            padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 7),
            decoration: BoxDecoration(
              color: const Color(0xFFFFD9B8),
              borderRadius: BorderRadius.circular(28),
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
      ),
    );
  }

  Widget _bottomItem(int index, String label, IconData icon, VoidCallback onTap) {
    final selected = tab == index;
    return Expanded(
      child: GestureDetector(
        onTapDown: (_) => setState(() => pressedNavIndex = index),
        onTapUp: (_) {
          setState(() => pressedNavIndex = null);
          onTap();
        },
        onTapCancel: () => setState(() => pressedNavIndex = null),
        child: AnimatedContainer(
          duration: const Duration(milliseconds: 130),
          curve: Curves.easeOutBack,
          transform: Matrix4.identity()..scale(pressedNavIndex == index ? .86 : (selected ? 1.0 : .94)),
          child: Column(
            mainAxisAlignment: MainAxisAlignment.center,
            children: [
              AnimatedContainer(
                duration: const Duration(milliseconds: 150),
                width: selected ? 39 : 35,
                height: selected ? 39 : 35,
                decoration: BoxDecoration(
                  shape: BoxShape.circle,
                  gradient: const LinearGradient(
                    begin: Alignment.topLeft,
                    end: Alignment.bottomRight,
                    colors: [Colors.white, Color(0xFFFFF7F0)],
                  ),
                  border: Border.all(color: Colors.white, width: 1.2),
                  boxShadow: [
                    BoxShadow(color: qorzOrange.withValues(alpha: selected ? .28 : .15), blurRadius: selected ? 10 : 6, offset: const Offset(0, 4)),
                    const BoxShadow(color: Colors.white, blurRadius: 2, offset: Offset(-1, -1)),
                  ],
                ),
                child: Icon(icon, size: 20, color: selected ? qorzOrange : qorzInk),
              ),
              const SizedBox(height: 3),
              Text(
                label,
                maxLines: 1,
                overflow: TextOverflow.clip,
                style: TextStyle(fontSize: 9, fontWeight: selected ? FontWeight.w900 : FontWeight.w700, color: qorzInk),
              ),
            ],
          ),
        ),
      ),
    );
  }

  void _showSupport() {
    showModalBottomSheet<void>(
      context: context,
      backgroundColor: Colors.transparent,
      builder: (ctx) => Container(
        padding: const EdgeInsets.fromLTRB(22, 22, 22, 30),
        decoration: const BoxDecoration(color: Colors.white, borderRadius: BorderRadius.vertical(top: Radius.circular(26))),
        child: const Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text('QORZ Support', style: TextStyle(fontSize: 22, fontWeight: FontWeight.w900, color: qorzInk)),
          SizedBox(height: 12),
          Text('Support options will be available here.', style: TextStyle(color: Color(0xFF786F66))),
        ]),
      ),
    );
  }

  void _showProfile() {
    setState(() => tab = 3);
    showModalBottomSheet<void>(
      context: context,
      backgroundColor: Colors.transparent,
      builder: (ctx) => Container(
        padding: const EdgeInsets.fromLTRB(22, 22, 22, 30),
        decoration: const BoxDecoration(color: Colors.white, borderRadius: BorderRadius.vertical(top: Radius.circular(26))),
        child: const Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text('Profile', style: TextStyle(fontSize: 22, fontWeight: FontWeight.w900, color: qorzInk)),
          SizedBox(height: 12),
          Text('Your customer profile will appear here.', style: TextStyle(color: Color(0xFF786F66))),
        ]),
      ),
    );
  }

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

  Future<void> _showTrips() async {
    await _loadBookings();
    if (!mounted) return;
    showModalBottomSheet<void>(context:context,isScrollControlled:true,backgroundColor:Colors.transparent,builder:(ctx)=>DraggableScrollableSheet(initialChildSize:.65,maxChildSize:.92,minChildSize:.4,builder:(_,scroll)=>Container(decoration:const BoxDecoration(color:Colors.white,borderRadius:BorderRadius.vertical(top:Radius.circular(26))),child:ListView(controller:scroll,padding:const EdgeInsets.all(20),children:[const Text('My Trips',style:TextStyle(fontSize:22,fontWeight:FontWeight.w900,color:qorzInk)),const SizedBox(height:14),if(tripsBusy)const Center(child:CircularProgressIndicator(color:qorzOrange)) else if(tripsError!=null)Text(tripsError!,style:const TextStyle(color:qorzRed)) else if(bookings.isEmpty)const Text('No trips yet. Book your first QORZ ride.') else ...bookings.map((b)=>ListTile(leading:const Icon(Icons.route,color:qorzOrange),title:Text(b.code.isEmpty?'QORZ booking':b.code),subtitle:Text('${b.pickup} → ${b.dropoff}'),trailing:Text(b.status.toUpperCase(),style:const TextStyle(fontSize:9,color:qorzOrange,fontWeight:FontWeight.bold))))]))));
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
