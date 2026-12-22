import 'package:flutter/material.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:pdf/pdf.dart';
import 'package:pdf/widgets.dart' as pw;
import 'package:file_saver/file_saver.dart';
import 'package:url_launcher/url_launcher.dart';
import 'dart:convert';
import 'dart:async';
import 'dart:math' as math;
import 'package:http/http.dart' as http;
import 'package:geolocator/geolocator.dart';
import 'package:flutter_map/flutter_map.dart';
import 'package:latlong2/latlong.dart';
import 'main.dart';
import 'login_screen.dart';
import 'customer_data_service.dart';
import 'booking_fare_calculator.dart';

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
  final FocusNode _pickupFocus = FocusNode();
  final FocusNode _dropFocus = FocusNode();
  bool _pickupFocused = false, _dropFocused = false;
  final PageController _promotionController = PageController(viewportFraction: 1);
  Timer? _promotionTimer;
  Timer? _bookingRefreshTimer;
  int _promotionIndex = 0;
  Timer? _pickupSearchTimer, _dropSearchTimer;
  List<Map<String, dynamic>> pickupSuggestions = [], dropSuggestions = [];
  Map<String, dynamic>? selectedPickup, selectedDrop;
  double? routeKm, routeMinutes;
  bool routeLoading = false;
  int _routeRequestId = 0;
  String service = 'Cab';
  bool rentalPackage = false;
  String bookingMode = 'instant';
  String acPreference = 'Non-AC';
  String selectedVehicle = 'Sedan';
  int rentalPackageIndex = 1;
  int rentalDays = 1;
  String driverTripArea = 'city';
  String driverTripDirection = 'one_way';
  String driverVehicleType = 'Sedan';
  String driverTransmission = 'Manual';
  DateTime? driverStartDate;
  DateTime? driverEndDate;
  DateTime? scheduledAt;
  DateTime? seatShareDepartureAt;
  int seatShareSeats = 1;
  int tab = 0;
  int? pressedNavIndex;
  final data = CustomerDataService();
  bool bookingBusy = false, tripsBusy = false;
  List<CustomerBooking> bookings = [];
  final Set<String> _shownAdvanceAssignmentBookings = {};
  String? tripsError;
  String profileGender = '';
  List<Map<String, dynamic>> savedLocations = [];
  List<LatLng> routePoints = [];
  bool locationBusy = false;
  bool _profilePromptChecked = false;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addPostFrameCallback((_) => _promptForProfileIfNeeded());
    _pickupFocus.addListener(() {
      if (mounted) setState(() => _pickupFocused = _pickupFocus.hasFocus);
    });
    _dropFocus.addListener(() {
      if (mounted) setState(() => _dropFocused = _dropFocus.hasFocus);
    });
    _loadBookings();
    _bookingRefreshTimer = Timer.periodic(const Duration(seconds: 5), (_) {
      if (!mounted || tripsBusy || !bookings.any((b) => !b.isCancelled && !b.isCompleted)) return;
      _loadBookings();
    });
    _loadSavedLocations();
    _loadProfileAvatar();
    _promotionTimer = Timer.periodic(const Duration(seconds: 4), (_) {
      if (!mounted || !_promotionController.hasClients || _pickupFocus.hasFocus || _dropFocus.hasFocus) return;
      _promotionIndex = (_promotionIndex + 1) % 5;
      _promotionController.animateToPage(_promotionIndex, duration: const Duration(milliseconds: 550), curve: Curves.easeInOut);
    });
  }

  Future<void> _promptForProfileIfNeeded() async {
    if (_profilePromptChecked || !mounted) return;
    _profilePromptChecked = true;
    try {
      final profile = await data.ensureCustomerProfile();
      if (!mounted) return;
      if (profile.name.trim().isNotEmpty &&
          profile.gender.isNotEmpty &&
          (profile.dateOfBirth ?? '').isNotEmpty) return;
      await _showProfileSetup(profile);
    } catch (e) {
      if (mounted) _notice('Could not load your profile. Open Profile and try again. ' + e.toString().replaceFirst('Exception: ', ''), error: true);
    }
  }

  Future<void> _showProfileSetup(CustomerProfile profile) async {
    final name = TextEditingController(text: profile.name);
    final email = TextEditingController(text: profile.email ?? '');
    var gender = profile.gender;
    DateTime? dob = profile.dateOfBirth == null ? null : DateTime.tryParse(profile.dateOfBirth!);
    var saving = false;
    String? validation;
    bool hasAnyDetails() => name.text.trim().isNotEmpty || gender.isNotEmpty ||
        dob != null || email.text.trim().isNotEmpty;
    final saved = await showDialog<bool>(
      context: context,
      barrierDismissible: false,
      builder: (ctx) => StatefulBuilder(builder: (ctx, refresh) {
        final canSkip = !hasAnyDetails();
        final dobLabel = dob == null
            ? 'Select date of birth'
            : '${dob!.day.toString().padLeft(2, '0')}/${dob!.month.toString().padLeft(2, '0')}/${dob!.year}';
        return AlertDialog(
          shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(26)),
          title: const Text('Complete your profile', style: TextStyle(fontWeight: FontWeight.w900, color: qorzInk)),
          content: SingleChildScrollView(child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              const Text('Add your details for a better QORZ experience. You can skip now and complete them later.',
                style: TextStyle(fontSize: 12, height: 1.4, color: Color(0xFF786F66))),
              const SizedBox(height: 16),
              TextField(
                controller: name,
                textCapitalization: TextCapitalization.words,
                decoration: const InputDecoration(labelText: 'Full name', hintText: 'Enter your name', border: OutlineInputBorder()),
                onChanged: (_) => refresh(() { validation = null; }),
              ),
              const SizedBox(height: 12),
              DropdownButtonFormField<String>(
                value: gender.isEmpty ? null : gender,
                decoration: const InputDecoration(labelText: 'Gender', border: OutlineInputBorder()),
                items: const [
                  DropdownMenuItem(value: 'male', child: Text('Male')),
                  DropdownMenuItem(value: 'female', child: Text('Female')),
                  DropdownMenuItem(value: 'prefer_not_to_say', child: Text('Prefer not to say')),
                ],
                onChanged: (value) => refresh(() { gender = value ?? ''; validation = null; }),
              ),
              const SizedBox(height: 12),
              OutlinedButton.icon(
                style: OutlinedButton.styleFrom(padding: const EdgeInsets.symmetric(vertical: 16), alignment: Alignment.centerLeft),
                onPressed: saving ? null : () async {
                  final now = DateTime.now();
                  final picked = await showDatePicker(
                    context: ctx,
                    initialDate: dob ?? DateTime(now.year - 25, now.month, now.day),
                    firstDate: DateTime(1900),
                    lastDate: DateTime(now.year, now.month, now.day),
                    helpText: 'SELECT DATE OF BIRTH',
                  );
                  if (picked != null) refresh(() { dob = picked; validation = null; });
                },
                icon: const Icon(Icons.calendar_month_rounded, color: qorzOrange),
                label: Text(dobLabel, style: const TextStyle(color: qorzInk)),
              ),
              const SizedBox(height: 12),
              TextField(
                controller: email,
                keyboardType: TextInputType.emailAddress,
                decoration: const InputDecoration(labelText: 'Email ID (optional)', hintText: 'name@example.com', border: OutlineInputBorder()),
                onChanged: (_) => refresh(() { validation = null; }),
              ),
              if (validation != null) Padding(
                padding: const EdgeInsets.only(top: 10),
                child: Text(validation!, style: const TextStyle(color: qorzRed, fontSize: 12)),
              ),
            ],
          )),
          actions: [
            if (canSkip) TextButton(
              onPressed: saving ? null : () => Navigator.pop(ctx, false),
              child: const Text('SKIP'),
            ),
            FilledButton(
              style: FilledButton.styleFrom(backgroundColor: qorzOrange),
              onPressed: saving ? null : () async {
                if (name.text.trim().isEmpty) {
                  refresh(() => validation = 'Enter your name.');
                  return;
                }
                if (gender.isEmpty) {
                  refresh(() => validation = 'Select your gender.');
                  return;
                }
                if (dob == null) {
                  refresh(() => validation = 'Select your date of birth.');
                  return;
                }
                final mail = email.text.trim();
                if (mail.isNotEmpty && !RegExp(r'^[^\s@]+@[^\s@]+\.[^\s@]+
    try {
      final rows = await data.loadSavedLocations();
      if (mounted) setState(() => savedLocations = rows);
    } catch (_) {
      // Saved locations are optional; booking remains available without them.
    }
  }

  Future<Map<String, dynamic>> _reverseGeocode(double lat, double lon) async {
    final uri = Uri.https('photon.komoot.io', '/reverse', {'lat': '$lat', 'lon': '$lon', 'lang': 'en'});
    final response = await http.get(uri, headers: {'User-Agent': 'QORZ-Customer-App/1.0'}).timeout(const Duration(seconds: 15));
    if (response.statusCode != 200) throw Exception('Could not resolve this location.');
    final features = (jsonDecode(response.body) as Map<String, dynamic>)['features'] as List<dynamic>? ?? [];
    if (features.isEmpty) throw Exception('No address found for this location.');
    final props = Map<String, dynamic>.from((features.first as Map)['properties'] as Map? ?? {});
    final name = [props['name'], props['street'], props['city'] ?? props['district'], props['state']].where((v) => v != null && v.toString().trim().isNotEmpty).map((v) => v.toString()).toSet().join(', ');
    return {'label': name.isEmpty ? 'Selected location' : name, 'lat': lat, 'lon': lon, 'city': props['city'] ?? props['district'] ?? '', 'state': props['state'] ?? ''};
  }

  Future<void> _useCurrentLocation(bool isPickup) async {
    if (locationBusy) return;
    setState(() => locationBusy = true);
    try {
      var permission = await Geolocator.checkPermission();
      if (permission == LocationPermission.denied) permission = await Geolocator.requestPermission();
      if (permission == LocationPermission.denied || permission == LocationPermission.deniedForever) throw Exception('Allow location permission to use your current location.');
      if (!await Geolocator.isLocationServiceEnabled()) throw Exception('Turn on device location and try again.');
      final pos = await Geolocator.getCurrentPosition(locationSettings: const LocationSettings(accuracy: LocationAccuracy.high, timeLimit: Duration(seconds: 20)));
      final place = await _reverseGeocode(pos.latitude, pos.longitude);
      if (!mounted) return;
      setState(() {
        if (isPickup) { pickup.text = place['label']; selectedPickup = place; pickupSuggestions = []; }
        else { destination.text = place['label']; selectedDrop = place; dropSuggestions = []; }
        routeKm = null; routeMinutes = null;
      });
      (isPickup ? _pickupFocus : _dropFocus).unfocus();
      await _calculateRoadRoute();
    } catch (e) { if (mounted) _notice(e.toString().replaceFirst('Exception: ', ''), error: true); }
    finally { if (mounted) setState(() => locationBusy = false); }
  }

  Future<void> _chooseMapPin(bool isPickup) async {
    final current = isPickup ? selectedPickup : selectedDrop;
    LatLng point = current == null ? const LatLng(12.9716, 77.5946) : LatLng((current['lat'] as num).toDouble(), (current['lon'] as num).toDouble());
    final controller = MapController();
    final chosen = await showModalBottomSheet<LatLng>(context: context, isScrollControlled: true, backgroundColor: Colors.white, builder: (ctx) => SizedBox(height: MediaQuery.of(ctx).size.height * .78, child: Column(children: [
      const Padding(padding: EdgeInsets.all(12), child: Text('Tap the map to pin your location', style: TextStyle(fontWeight: FontWeight.w800))),
      Expanded(child: StatefulBuilder(builder: (ctx, refresh) => FlutterMap(mapController: controller, options: MapOptions(initialCenter: point, initialZoom: 13, onTap: (tap, pos) { point = pos; refresh(() {}); }), children: [
        TileLayer(urlTemplate: 'https://tile.openstreetmap.org/{z}/{x}/{y}.png', userAgentPackageName: 'in.qorz.customer'),
        MarkerLayer(markers: [Marker(point: point, width: 42, height: 42, child: const Icon(Icons.location_pin, color: qorzRed, size: 40))]),
      ]))),
      SafeArea(child: Padding(padding: const EdgeInsets.all(12), child: SizedBox(width: double.infinity, child: FilledButton(onPressed: () => Navigator.pop(ctx, point), child: const Text('USE THIS LOCATION'))))),
    ])));
    if (chosen == null || !mounted) return;
    try {
      final place = await _reverseGeocode(chosen.latitude, chosen.longitude);
      setState(() {
        if (isPickup) { pickup.text = place['label']; selectedPickup = place; }
        else { destination.text = place['label']; selectedDrop = place; }
        routeKm = null; routeMinutes = null;
      });
      (isPickup ? _pickupFocus : _dropFocus).unfocus();
      await _calculateRoadRoute();
    } catch (e) { _notice(e.toString().replaceFirst('Exception: ', ''), error: true); }
  }
  Future<void> _loadProfileAvatar() async {
    try {
      final profile = await data.loadProfile();
      if (mounted) setState(() => profileGender = profile.gender.toLowerCase());
    } catch (_) {
      // Keep the neutral fallback icon when profile data is not available.
    }
  }

  Widget _profileAvatarImage() {
    final url = profileGender == 'male'
        ? 'https://raw.githubusercontent.com/qorz-india/Qorz/native-android-customer/public/qorz-assets/man_profile_icon.png'
        : profileGender == 'female'
            ? 'https://raw.githubusercontent.com/qorz-india/Qorz/native-android-customer/public/qorz-assets/woman_profile_icon.png'
            : null;
    if (url == null) return const Icon(Icons.person_rounded, size: 21, color: qorzInk);
    return ClipOval(
      child: Image.network(url, width: 27, height: 27, fit: BoxFit.contain,
        errorBuilder: (_, __, ___) => const Icon(Icons.person_rounded, size: 21, color: qorzInk)),
    );
  }
  Future<void> _loadBookings() async {
    final previous = List<CustomerBooking>.from(bookings);
    if (mounted) setState(() { tripsBusy = true; tripsError = null; });
    try {
      final rows = await data.loadMyBookings();
      if (!mounted) return;
      setState(() => bookings = rows);
      if (previous.isNotEmpty) {
        for (final row in rows) {
          final status = row.status.toLowerCase();
          final isAssigned = ['accepted', 'assigned', 'driver_assigned', 'driver_arrived', 'in_progress'].contains(status);
          final wasAssigned = previous.any((old) => old.id == row.id && ['accepted', 'assigned', 'driver_assigned', 'driver_arrived', 'in_progress'].contains(old.status.toLowerCase()));
          if (row.details['booking_mode'] == 'advance' && isAssigned && !wasAssigned && _shownAdvanceAssignmentBookings.add(row.id)) {
            Future<void>.microtask(() { if (mounted) _showBookingDetails(row); });
          }
        }
      }
    } catch (e) {
      if (mounted) setState(() => tripsError = e.toString().replaceFirst('Exception: ', ''));
    } finally {
      if (mounted) setState(() => tripsBusy = false);
    }
  }
  bool _isCityTrip(Map<String, dynamic> from, Map<String, dynamic> to) {
    final pLat=(from['lat'] as num?)?.toDouble(), pLon=(from['lon'] as num?)?.toDouble();
    final dLat=(to['lat'] as num?)?.toDouble(), dLon=(to['lon'] as num?)?.toDouble();
    if(pLat==null||pLon==null||dLat==null||dLon==null) return false;
    String norm(dynamic v)=>v.toString().trim().toLowerCase().replaceAll(RegExp(r'[^a-z0-9 ]'),' ').replaceAll(RegExp(r'\s+'),' ');
    final pState=norm(from['state']), dState=norm(to['state']);
    if(pState.isNotEmpty&&dState.isNotEmpty&&pState!=dState) return false;
    String city(dynamic v) { final x=norm(v); return {'bangalore':'bengaluru','bengaluru urban':'bengaluru','bangalore urban':'bengaluru'}[x]??x; }
    final pCity=city(from['city']), dCity=city(to['city']);
    final bengaluru=pLat>=12.70&&pLat<=13.30&&pLon>=77.25&&pLon<=77.95&&dLat>=12.70&&dLat<=13.30&&dLon>=77.25&&dLon<=77.95;
    if(bengaluru||(pCity=='bengaluru'&&dCity=='bengaluru')) return true;
    if(pCity.isNotEmpty&&dCity.isNotEmpty&&pCity!=dCity) return false;
    const rad=0.017453292519943295;
    final a=(dLat-pLat)*rad, b=(dLon-pLon)*rad;
    final sinLat=math.sin(a/2), sinLon=math.sin(b/2);
    final hav=sinLat*sinLat+math.cos(pLat*rad)*math.cos(dLat*rad)*sinLon*sinLon;
    final straight=6371*2*math.atan2(math.sqrt(hav),math.sqrt(1-hav));
    return straight<=35;
  }

  double _estimateFare({required bool cityTrip, required double km, required int hour}) {
    if (service == 'Driver') {
      final days = driverTripArea == 'outstation' && driverStartDate != null && driverEndDate != null
          ? driverEndDate!.difference(DateTime(driverStartDate!.year, driverStartDate!.month, driverStartDate!.day)).inDays + 1
          : 1;
      return driverTripArea == 'city' ? 299.0 : 1300.0 * days;
    }
    if (rentalPackage) {
      return BookingFareCalculator.rentalFare(
        vehicle: selectedVehicle, distanceKm: km, cityTrip: cityTrip,
        packageIndex: rentalPackageIndex,
        days: rentalDays,
      );
    }
    return BookingFareCalculator.cabFare(
      vehicle: selectedVehicle, distanceKm: km, cityTrip: cityTrip,
      ac: acPreference == 'AC', pickupHour: hour,
    );
  }

  double _fareForVehicle(String vehicle) {
    if (routeKm == null || selectedPickup == null || selectedDrop == null) return 0;
    final city = _isCityTrip(selectedPickup!, selectedDrop!);
    final hour = bookingMode == 'advance' && scheduledAt != null ? scheduledAt!.hour : DateTime.now().hour;
    if (rentalPackage) {
      return BookingFareCalculator.rentalFare(
        vehicle: vehicle, distanceKm: routeKm!, cityTrip: city,
        packageIndex: rentalPackageIndex,
        days: rentalDays,
      );
    }
    return BookingFareCalculator.cabFare(
      vehicle: vehicle, distanceKm: routeKm!, cityTrip: city,
      ac: acPreference == 'AC', pickupHour: hour,
    );
  }

  bool _isAirportRoute(Map<String, dynamic> from, Map<String, dynamic> to) {
    final value = [from['label'], from['name'], to['label'], to['name']]
        .whereType<Object>().join(' ').toLowerCase();
    return value.contains('airport') || value.contains('ವಿಮಾನ ನಿಲ್ದಾಣ') ||
        value.contains('kempegowda international');
  }

  String? _seatShareRouteKind() {
    if (selectedPickup == null || selectedDrop == null) return null;
    if (_isAirportRoute(selectedPickup!, selectedDrop!)) return 'city_airport';
    if (_isCityTrip(selectedPickup!, selectedDrop!)) return null;
    return 'outstation';
  }

  bool get _seatSharingEligible => _seatShareRouteKind() != null;

  Future<void> _selectSeatShareDate() async {
    final now = DateTime.now();
    final current = seatShareDepartureAt ?? now.add(const Duration(hours: 1));
    final date = await showDatePicker(
      context: context,
      initialDate: DateTime(current.year, current.month, current.day),
      firstDate: DateTime(now.year, now.month, now.day),
      lastDate: DateTime(now.year + 1, now.month, now.day),
    );
    if (date == null || !mounted) return;
    final next = DateTime(date.year, date.month, date.day, current.hour, current.minute);
    if (!next.isAfter(DateTime.now())) {
      _notice('Choose a future departure date.', error: true);
      return;
    }
    setState(() => seatShareDepartureAt = next);
  }

  Future<void> _selectSeatShareTime() async {
    final current = seatShareDepartureAt ?? DateTime.now().add(const Duration(hours: 1));
    final time = await showTimePicker(
      context: context,
      initialTime: TimeOfDay.fromDateTime(current),
    );
    if (time == null || !mounted) return;
    final next = DateTime(current.year, current.month, current.day, time.hour, time.minute);
    if (!next.isAfter(DateTime.now())) {
      _notice('Choose a future departure time.', error: true);
      return;
    }
    setState(() => seatShareDepartureAt = next);
  }

  Widget _seatShareScheduleTile({
    required IconData icon,
    required String title,
    required String value,
    required VoidCallback onTap,
  }) => Expanded(
    child: Material(
      color: Colors.white,
      borderRadius: BorderRadius.circular(15),
      child: InkWell(
        borderRadius: BorderRadius.circular(15),
        onTap: onTap,
        child: Container(
          height: 62,
          padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 8),
          decoration: BoxDecoration(
            borderRadius: BorderRadius.circular(15),
            border: Border.all(color: const Color(0xFFE9DCCF)),
            boxShadow: const [
              BoxShadow(color: Color(0x10000000), blurRadius: 8, offset: Offset(0, 3)),
              BoxShadow(color: Colors.white, blurRadius: 2, offset: Offset(-1, -1)),
            ],
          ),
          child: Row(children: [
            Icon(icon, color: qorzOrange, size: 21),
            const SizedBox(width: 8),
            Expanded(child: Column(
              mainAxisAlignment: MainAxisAlignment.center,
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(title.toUpperCase(), maxLines: 1, overflow: TextOverflow.ellipsis,
                  style: const TextStyle(fontSize: 9, letterSpacing: .6, fontWeight: FontWeight.w900, color: Color(0xFF8B8178))),
                const SizedBox(height: 3),
                Text(value, maxLines: 1, overflow: TextOverflow.ellipsis,
                  style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w900, color: qorzInk)),
              ],
            )),
          ]),
        ),
      ),
    ),
  );

  Widget _seatShareOptions() {
    final current = seatShareDepartureAt;
    final dateLabel = current == null ? 'Choose date' : _dateOnly(current);
    final timeLabel = current == null ? 'Choose time' : TimeOfDay.fromDateTime(current).format(context);
    return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
      const SizedBox(height: 12),
      Row(children: [
        _seatShareScheduleTile(
          icon: Icons.calendar_month_rounded,
          title: 'Departure date',
          value: dateLabel,
          onTap: _selectSeatShareDate,
        ),
        const SizedBox(width: 9),
        _seatShareScheduleTile(
          icon: Icons.access_time_rounded,
          title: 'Departure time',
          value: timeLabel,
          onTap: _selectSeatShareTime,
        ),
      ]),
      const SizedBox(height: 10),
      Container(
        height: 58,
        padding: const EdgeInsets.symmetric(horizontal: 14),
        decoration: BoxDecoration(
          gradient: const LinearGradient(begin: Alignment.topLeft, end: Alignment.bottomRight,
            colors: [Color(0xFFFFF8EF), Color(0xFFFFE7D0)]),
          borderRadius: BorderRadius.circular(16),
          border: Border.all(color: const Color(0xFFFFD4AE)),
          boxShadow: const [BoxShadow(color: Color(0x10000000), blurRadius: 8, offset: Offset(0, 3))],
        ),
        child: Row(children: [
          const Expanded(child: Text('SEATS REQUIRED', style: TextStyle(fontSize: 11, letterSpacing: .7, fontWeight: FontWeight.w900, color: qorzInk))),
          _seatCountControl(Icons.remove_rounded, seatShareSeats > 1 ? () => setState(() => seatShareSeats--) : null),
          SizedBox(width: 42, child: Center(child: Text('$seatShareSeats', style: const TextStyle(fontSize: 20, fontWeight: FontWeight.w900, color: qorzOrange)))),
          _seatCountControl(Icons.add_rounded, seatShareSeats < 7 ? () => setState(() => seatShareSeats++) : null),
        ]),
      ),
    ]);
  }

  Widget _seatCountControl(IconData icon, VoidCallback? onTap) => Material(
    color: onTap == null ? const Color(0xFFF0E8DF) : qorzOrange,
    borderRadius: BorderRadius.circular(12),
    child: InkWell(
      borderRadius: BorderRadius.circular(12),
      onTap: onTap,
      child: SizedBox(width: 36, height: 36, child: Icon(icon, size: 19,
        color: onTap == null ? const Color(0xFFB5A99D) : Colors.white)),
    ),
  );

  String _vehicleAsset(String vehicle) {
    switch (vehicle) {
      case 'Hatchback': return 'assets/vehicles/hatchback.png';
      case 'Ertiga': return 'assets/vehicles/ertiga.png';
      case 'Crysta': return 'assets/vehicles/innova.png';
      default: return 'assets/vehicles/sedan.png';
    }
  }

  Widget _choicePill(String label, bool active, VoidCallback onTap) {
    return Expanded(child: Material(
      color: Colors.transparent,
      child: InkWell(
        borderRadius: BorderRadius.circular(14),
        onTap: onTap,
        child: AnimatedContainer(
          duration: const Duration(milliseconds: 200),
          curve: Curves.easeOutCubic,
          height: 48,
          padding: const EdgeInsets.symmetric(horizontal: 6),
          decoration: BoxDecoration(
            gradient: active
                ? const LinearGradient(begin: Alignment.topLeft, end: Alignment.bottomRight,
                    colors: [Color(0xFFFFA43D), Color(0xFFF36B16)])
                : const LinearGradient(begin: Alignment.topLeft, end: Alignment.bottomRight,
                    colors: [Colors.white, Color(0xFFFFF8F0)]),
            borderRadius: BorderRadius.circular(14),
            border: Border.all(color: active ? qorzOrange : const Color(0xFFE8DCCF), width: active ? 1.5 : 1),
            boxShadow: active
                ? [BoxShadow(color: qorzOrange.withValues(alpha: .24), blurRadius: 12, offset: const Offset(0, 4)),
                   const BoxShadow(color: Color(0x22FFFFFF), blurRadius: 2, offset: Offset(-1, -1))]
                : const [BoxShadow(color: Color(0x10000000), blurRadius: 6, offset: Offset(0, 3))],
          ),
          child: Center(child: Text(label, maxLines: 1, overflow: TextOverflow.ellipsis,
            textAlign: TextAlign.center,
            style: TextStyle(color: active ? Colors.white : qorzInk, fontWeight: FontWeight.w900, fontSize: 11))),
        ),
      ),
    ));
  }

  Widget _routePreviewCard() {
    if (routePoints.isEmpty || routeKm == null || routeMinutes == null) return const SizedBox.shrink();
    final bounds = LatLngBounds.fromPoints(routePoints);
    return Container(
      margin: const EdgeInsets.only(top: 12),
      padding: const EdgeInsets.all(10),
      decoration: BoxDecoration(color: const Color(0xFFFFFCF8), borderRadius: BorderRadius.circular(20), border: Border.all(color: const Color(0xFFFFD9B8)), boxShadow: [BoxShadow(color: qorzOrange.withValues(alpha: .10), blurRadius: 16, offset: const Offset(0, 6))]),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        ClipRRect(
          borderRadius: BorderRadius.circular(14),
          child: SizedBox(height: 122, child: FlutterMap(
            options: MapOptions(initialCameraFit: CameraFit.bounds(bounds: bounds, padding: const EdgeInsets.all(28)), initialZoom: 12, interactionOptions: const InteractionOptions(flags: InteractiveFlag.none)),
            children: [
              TileLayer(urlTemplate: 'https://tile.openstreetmap.org/{z}/{x}/{y}.png', userAgentPackageName: 'in.qorz.customer'),
              PolylineLayer(polylines: [Polyline(points: routePoints, strokeWidth: 5, color: qorzOrange)]),
              MarkerLayer(markers: [
                Marker(point: routePoints.first, width: 30, height: 30, child: const Icon(Icons.trip_origin, color: Color(0xFF23834A), size: 25)),
                Marker(point: routePoints.last, width: 34, height: 34, child: const Icon(Icons.location_pin, color: qorzRed, size: 32)),
              ]),
            ],
          )),
        ),
        const SizedBox(height: 10),
        Row(children: [
          const Icon(Icons.route_rounded, color: qorzOrange, size: 18),
          const SizedBox(width: 7),
          Expanded(child: Text(routeKm!.toStringAsFixed(1) + ' km road distance', style: const TextStyle(fontWeight: FontWeight.w900, color: qorzInk))),
          const Icon(Icons.schedule_rounded, color: qorzOrange, size: 17),
          const SizedBox(width: 5),
          Text(routeMinutes!.round().toString() + ' min', style: const TextStyle(fontWeight: FontWeight.w900, color: qorzInk)),
        ]),
        Align(alignment: Alignment.centerRight, child: TextButton.icon(onPressed: _showRouteMap, icon: const Icon(Icons.open_in_full_rounded, size: 15), label: const Text('View route details'))),
      ]),
    );
  }

  Widget _vehicleSelectionList() {
    const vehicles = ['Hatchback', 'Sedan', 'Ertiga', 'Crysta'];
    final city = selectedPickup != null && selectedDrop != null && _isCityTrip(selectedPickup!, selectedDrop!);
    final airport = selectedPickup != null && selectedDrop != null && _isAirportRoute(selectedPickup!, selectedDrop!);
    final routeLabel = airport ? (city ? 'AIRPORT • CITY RATE' : 'AIRPORT • OUTSTATION RATE') : city ? 'CITY FARE' : 'OUTSTATION FARE';
    return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
      const SizedBox(height: 14),
      Row(children: [
        const Expanded(child: Text('Choose your cab', style: TextStyle(fontSize: 16, fontWeight: FontWeight.w900, color: qorzInk))),
        Text(routeLabel, style: const TextStyle(fontSize: 9, letterSpacing: .8, fontWeight: FontWeight.w900, color: qorzOrange)),
      ]),
      const SizedBox(height: 5),
      ...vehicles.map((vehicle) {
        final active = selectedVehicle == vehicle;
        final fare = _fareForVehicle(vehicle);
        final subtitle = vehicle == 'Hatchback' ? 'Compact • 4 seats' : vehicle == 'Sedan' ? 'Comfort • 4 seats' : vehicle == 'Ertiga' ? 'Family • 6 seats' : 'Premium • 6 seats';
        return GestureDetector(
          onTap: () => setState(() => selectedVehicle = vehicle),
          child: AnimatedContainer(
            duration: const Duration(milliseconds: 220),
            margin: const EdgeInsets.only(bottom: 5),
            padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
            decoration: BoxDecoration(color: active ? const Color(0xFFFFF0E2) : Colors.white, borderRadius: BorderRadius.circular(15), border: Border.all(color: active ? qorzOrange : const Color(0xFFEDE1D5), width: active ? 1.7 : 1), boxShadow: active ? [BoxShadow(color: qorzOrange.withValues(alpha: .15), blurRadius: 12, offset: const Offset(0, 4))] : const []),
            child: Row(children: [
              SizedBox(width: 88, height: 42, child: Image.asset(_vehicleAsset(vehicle), fit: BoxFit.contain, errorBuilder: (_, __, ___) => const Icon(Icons.local_taxi_rounded, size: 38, color: qorzOrange))),
              const SizedBox(width: 9),
              Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Text(BookingFareCalculator.displayName(vehicle), style: const TextStyle(fontWeight: FontWeight.w900, color: qorzInk, fontSize: 13)),
                Text(subtitle, style: const TextStyle(fontSize: 10, color: Color(0xFF786F66))),
              ])),
              Column(crossAxisAlignment: CrossAxisAlignment.end, children: [
                Text(fare > 0 ? '₹' + fare.round().toString() : '—', style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w900, color: qorzOrange)),
                Text(active ? 'SELECTED' : 'SELECT', style: TextStyle(fontSize: 8, letterSpacing: .8, fontWeight: FontWeight.w900, color: active ? qorzOrange : const Color(0xFF8B8178))),
              ]),
              const SizedBox(width: 4),
              Icon(active ? Icons.radio_button_checked : Icons.radio_button_off, color: active ? qorzOrange : const Color(0xFFB9AA9C), size: 19),
            ]),
          ),
        );
      }),
    ]);
  }

  Widget _outstationRentalDaysSelector() {
    return Padding(
      padding: const EdgeInsets.only(top: 8),
      child: Row(children: [
        const Expanded(child: Text('OUTSTATION RENTAL DAYS', style: TextStyle(fontSize: 10, fontWeight: FontWeight.w900, letterSpacing: .7, color: Color(0xFF786F66)))),
        IconButton(onPressed: rentalDays > 1 ? () => setState(() => rentalDays--) : null, icon: const Icon(Icons.remove_circle_outline, color: qorzOrange)),
        Text(rentalDays.toString(), style: const TextStyle(fontWeight: FontWeight.w900, fontSize: 16)),
        IconButton(onPressed: rentalDays < 30 ? () => setState(() => rentalDays++) : null, icon: const Icon(Icons.add_circle_outline, color: qorzOrange)),
      ]),
    );
  }

  int get _driverOutstationDays {
    if (driverStartDate == null || driverEndDate == null) return 1;
    return driverEndDate!.difference(DateTime(driverStartDate!.year, driverStartDate!.month, driverStartDate!.day)).inDays + 1;
  }

  String _dateOnly(DateTime? value) {
    if (value == null) return '';
    return value.day.toString().padLeft(2, '0') + '/' + value.month.toString().padLeft(2, '0') + '/' + value.year.toString();
  }

  Future<void> _selectDriverDate(bool isStart) async {
    final now = DateTime.now();
    final current = isStart ? driverStartDate : driverEndDate;
    final initial = current ?? (isStart ? now : (driverStartDate ?? now));
    final picked = await showDatePicker(
      context: context,
      initialDate: DateTime(initial.year, initial.month, initial.day),
      firstDate: DateTime(now.year, now.month, now.day),
      lastDate: DateTime(now.year + 2, now.month, now.day),
    );
    if (picked == null || !mounted) return;
    final date = DateTime(picked.year, picked.month, picked.day);
    if (!isStart && driverStartDate != null && date.isBefore(driverStartDate!)) {
      _notice('End date must be on or after the start date.', error: true);
      return;
    }
    setState(() {
      if (isStart) {
        driverStartDate = date;
        if (driverEndDate != null && driverEndDate!.isBefore(date)) driverEndDate = date;
      } else {
        driverEndDate = date;
      }
    });
  }

  // ignore: unused_element
  Widget _sharedBookingOptions() {
    Widget toggle(String left, String right, bool rightSelected, ValueChanged<bool> change) => Container(
      padding: const EdgeInsets.all(4),
      decoration: BoxDecoration(color: const Color(0xFFF5EDE4), borderRadius: BorderRadius.circular(17),
        boxShadow: const [BoxShadow(color: Color(0x12000000), blurRadius: 8, offset: Offset(0, 3))]),
      child: Row(children: [
        Expanded(child: _choicePill(left, !rightSelected, () => change(false))),
        const SizedBox(width: 5),
        Expanded(child: _choicePill(right, rightSelected, () => change(true))),
      ]),
    );
    final cityTrip = selectedPickup != null && selectedDrop != null && _isCityTrip(selectedPickup!, selectedDrop!);
    return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
      const SizedBox(height: 14),
      const Text('WHEN DO YOU NEED IT?', style: TextStyle(fontSize: 10, letterSpacing: .9, fontWeight: FontWeight.w900, color: Color(0xFF786F66))),
      const SizedBox(height: 7),
      toggle('INSTANT', 'ADVANCE', bookingMode == 'advance', (v) => setState(() { bookingMode = v ? 'advance' : 'instant'; if (!v) scheduledAt = null; })),
      if (bookingMode == 'advance') Padding(padding: const EdgeInsets.only(top: 8), child: OutlinedButton.icon(
        onPressed: _selectAdvanceSchedule, icon: const Icon(Icons.calendar_month_rounded, color: qorzOrange),
        label: Text(scheduledAt == null ? 'Select pickup date & time' : _dateTime(scheduledAt), style: const TextStyle(color: qorzInk, fontWeight: FontWeight.w800)))),
      if (service != 'Seat Sharing') ...[
        const SizedBox(height: 12),
        const Text('TRAVEL PREFERENCE', style: TextStyle(fontSize: 10, letterSpacing: .9, fontWeight: FontWeight.w900, color: Color(0xFF786F66))),
        const SizedBox(height: 7),
        toggle('NON-AC', 'AC', acPreference == 'AC', (v) => setState(() => acPreference = v ? 'AC' : 'Non-AC')),
        const SizedBox(height: 8),
        AnimatedContainer(duration: const Duration(milliseconds: 240),
          decoration: BoxDecoration(gradient: LinearGradient(colors: rentalPackage ? [const Color(0xFFFFE3C7), const Color(0xFFFFF5E9)] : [Colors.white, const Color(0xFFFFF8F0)]),
            borderRadius: BorderRadius.circular(15), border: Border.all(color: rentalPackage ? qorzOrange : const Color(0xFFE8DCCF)),
            boxShadow: const [BoxShadow(color: Color(0x10000000), blurRadius: 7, offset: Offset(0, 3))]),
          child: SwitchListTile.adaptive(value: rentalPackage, onChanged: (v) => setState(() => rentalPackage = v),
            activeColor: qorzOrange, contentPadding: const EdgeInsets.symmetric(horizontal: 12),
            title: const Text('Rentals', style: TextStyle(fontWeight: FontWeight.w900, color: qorzInk)),
            subtitle: const Text('Hourly and package bookings', style: TextStyle(fontSize: 10, color: Color(0xFF786F66))),
            secondary: const Icon(Icons.car_rental_rounded, color: qorzOrange))),
        if (rentalPackage) Padding(padding: const EdgeInsets.only(top: 8), child: Row(children: [
          _choicePill('4 H / 40 KM', rentalPackageIndex == 0, () => setState(() => rentalPackageIndex = 0)),
          const SizedBox(width: 6), _choicePill('8 H / 80 KM', rentalPackageIndex == 1, () => setState(() => rentalPackageIndex = 1)),
          const SizedBox(width: 6), _choicePill('12 H / 120 KM', rentalPackageIndex == 2, () => setState(() => rentalPackageIndex = 2)),
        ])),
      ],
      if (service == 'Driver') ...[
        const SizedBox(height: 10),
        toggle('ONE WAY', 'ROUND TRIP', driverTripDirection == 'round_trip', (v) => setState(() => driverTripDirection = v ? 'round_trip' : 'one_way')),
        if (!cityTrip) Padding(padding: const EdgeInsets.only(top: 8), child: Row(children: [
          Expanded(child: OutlinedButton.icon(onPressed: () => _selectDriverDate(true), icon: const Icon(Icons.calendar_today_rounded, size: 16, color: qorzOrange),
            label: Text(driverStartDate == null ? 'Start date' : _dateOnly(driverStartDate), style: const TextStyle(fontSize: 11, color: qorzInk, fontWeight: FontWeight.w800)))),
          const SizedBox(width: 7),
          Expanded(child: OutlinedButton.icon(onPressed: () => _selectDriverDate(false), icon: const Icon(Icons.event_available_rounded, size: 16, color: qorzOrange),
            label: Text(driverEndDate == null ? 'End date' : _dateOnly(driverEndDate), style: const TextStyle(fontSize: 11, color: qorzInk, fontWeight: FontWeight.w800)))),
        ])),
      ],
      if (service == 'Seat Sharing') _seatShareOptions(),
    ]);
  }

  // ignore: unused_element
  Widget _driverVehicleOptions() {
    const types = ['Hatchback', 'Sedan', 'SUV', 'Luxury'];
    return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
      const SizedBox(height: 14),
      const Text('VEHICLE TYPE', style: TextStyle(fontSize: 10, letterSpacing: .8, fontWeight: FontWeight.w900, color: Color(0xFF786F66))),
      const SizedBox(height: 7),
      Row(children: types.map((type) => _choicePill(type, driverVehicleType == type, () => setState(() => driverVehicleType = type))).toList()),
      const SizedBox(height: 10),
      const Text('TRANSMISSION', style: TextStyle(fontSize: 10, letterSpacing: .8, fontWeight: FontWeight.w900, color: Color(0xFF786F66))),
      const SizedBox(height: 7),
      Row(children: [
        _choicePill('Manual', driverTransmission == 'Manual', () => setState(() => driverTransmission = 'Manual')),
        const SizedBox(width: 8),
        _choicePill('Automatic', driverTransmission == 'Automatic', () => setState(() => driverTransmission = 'Automatic')),
      ]),
      const SizedBox(height: 8),
      Text('Estimated driver fare: Rs. ' + (driverTripArea == 'city' ? 299 : 1300 * _driverOutstationDays).toStringAsFixed(0), style: const TextStyle(fontSize: 14, fontWeight: FontWeight.w900, color: qorzOrange)),
    ]);
  }

  Future<void> _selectAdvanceSchedule() async {
    final now = DateTime.now();
    final initial = scheduledAt ?? now.add(const Duration(hours: 1));
    final date = await showDatePicker(
      context: context,
      initialDate: DateTime(initial.year, initial.month, initial.day),
      firstDate: DateTime(now.year, now.month, now.day),
      lastDate: DateTime(now.year + 1, now.month, now.day),
    );
    if (date == null || !mounted) return;
    final time = await showTimePicker(context: context, initialTime: TimeOfDay.fromDateTime(initial));
    if (time == null || !mounted) return;
    final value = DateTime(date.year, date.month, date.day, time.hour, time.minute);
    if (!value.isAfter(DateTime.now())) {
      _notice('Choose a future pickup date and time.', error: true);
      return;
    }
    setState(() => scheduledAt = value);
  }

  double? _seatShareCoordinate(Map<String, dynamic> row, List<String> keys) {
    for (final key in keys) {
      final value = row[key];
      if (value is num) return value.toDouble();
      if (value is String) {
        final parsed = double.tryParse(value);
        if (parsed != null) return parsed;
      }
    }
    return null;
  }

  bool _seatShareStopMatches(Map<String, dynamic> requested, Map<String, dynamic> announced) {
    String normalize(dynamic value) => value.toString().trim().toLowerCase()
        .replaceAll(RegExp(r'[^a-z0-9 ]'), ' ').replaceAll(RegExp(r'\s+'), ' ');
    final requestedLabel = normalize(requested['label'] ?? requested['name']);
    final announcedLabel = normalize(announced['label'] ?? announced['name'] ?? announced['address']);
    if (requestedLabel.isNotEmpty && announcedLabel.isNotEmpty &&
        (requestedLabel == announcedLabel || requestedLabel.contains(announcedLabel) ||
         announcedLabel.contains(requestedLabel))) return true;
    final userLat = _seatShareCoordinate(requested, ['lat', 'latitude']);
    final userLon = _seatShareCoordinate(requested, ['lon', 'lng', 'longitude']);
    final stopLat = _seatShareCoordinate(announced, ['lat', 'latitude']);
    final stopLon = _seatShareCoordinate(announced, ['lon', 'lng', 'longitude']);
    if (userLat == null || userLon == null || stopLat == null || stopLon == null) return false;
    const rad = 0.017453292519943295;
    final dLat = (stopLat - userLat) * rad;
    final dLon = (stopLon - userLon) * rad;
    final a = math.sin(dLat / 2) * math.sin(dLat / 2) +
        math.cos(userLat * rad) * math.cos(stopLat * rad) *
        math.sin(dLon / 2) * math.sin(dLon / 2);
    final km = 6371 * 2 * math.atan2(math.sqrt(a), math.sqrt(1 - a));
    return km <= 5;
  }

  List<int>? _seatShareMatchingStopIndices(Map<String, dynamic> trip) {
    if (selectedPickup == null || selectedDrop == null) return null;
    final raw = trip['pickup_stops'];
    final stops = raw is List ? raw.whereType<Map>().map((e) => Map<String, dynamic>.from(e)).toList() : <Map<String, dynamic>>[];
    final route = <Map<String, dynamic>>[
      {'kind': 'origin', 'label': trip['pickup'], 'lat': trip['origin_lat'], 'lon': trip['origin_lng']},
      ...stops,
      {'kind': 'destination', 'label': trip['dropoff'], 'lat': trip['destination_lat'], 'lon': trip['destination_lng']},
    ];
    for (var pickupIndex = 0; pickupIndex < route.length - 1; pickupIndex++) {
      if (!_seatShareStopMatches(selectedPickup!, route[pickupIndex])) continue;
      for (var dropIndex = pickupIndex + 1; dropIndex < route.length; dropIndex++) {
        if (_seatShareStopMatches(selectedDrop!, route[dropIndex])) return [pickupIndex, dropIndex];
      }
    }
    return null;
  }

  Future<void> _findSeatSharingTrips() async {
    final requestedAt = seatShareDepartureAt;
    final routeKind = _seatShareRouteKind();
    if (requestedAt == null || routeKind == null) {
      _notice('Select an eligible Airport / Outstation route and departure date/time.', error: true);
      return;
    }
    setState(() => bookingBusy = true);
    try {
      final allTrips = await data.loadSeatShareTrips(
        departureDate: requestedAt,
        routeKind: routeKind,
        minimumSeats: seatShareSeats,
      );
      if (!mounted) return;
      final trips = allTrips.where((trip) {
        final departure = DateTime.tryParse(trip['departure_at']?.toString() ?? '')?.toLocal();
        final available = (trip['available_seats'] as num?)?.toInt() ?? 0;
        if (departure == null || !departure.isAfter(DateTime.now()) || available < seatShareSeats || (trip['route_kind'] ?? 'outstation') != routeKind) return false;
        if (_seatShareMatchingStopIndices(trip) == null) return false;
        return departure.year == requestedAt.year && departure.month == requestedAt.month && departure.day == requestedAt.day;
      }).toList()..sort((a, b) {
        final at = DateTime.parse(a['departure_at'].toString()).toLocal();
        final bt = DateTime.parse(b['departure_at'].toString()).toLocal();
        return at.difference(requestedAt).inMinutes.abs().compareTo(bt.difference(requestedAt).inMinutes.abs());
      });
      if (trips.isEmpty) {
        _notice('No Hero announcements match your selected date, route type and seat requirement.');
        return;
      }
      await showModalBottomSheet<void>(
        context: context, isScrollControlled: true, backgroundColor: Colors.transparent,
        builder: (sheetContext) => DraggableScrollableSheet(
          initialChildSize: .84, minChildSize: .55, maxChildSize: .96,
          builder: (ctx, scroll) => Container(
            decoration: const BoxDecoration(
              gradient: LinearGradient(begin: Alignment.topLeft, end: Alignment.bottomRight,
                colors: [Color(0xFFFFFCF8), Color(0xFFFFF0E2)]),
              borderRadius: BorderRadius.vertical(top: Radius.circular(28))),
            child: ListView(controller: scroll, padding: const EdgeInsets.fromLTRB(18, 22, 18, 30), children: [
              const Text('MATCHED HERO ANNOUNCEMENTS', style: TextStyle(fontSize: 18, letterSpacing: .5, fontWeight: FontWeight.w900, color: qorzInk)),
              const SizedBox(height: 5),
              Text('${_dateOnly(requestedAt)} • Preferred ${TimeOfDay.fromDateTime(requestedAt).format(context)} • $seatShareSeats seat(s)',
                style: const TextStyle(fontSize: 12, color: Color(0xFF786F66), fontWeight: FontWeight.w700)),
              const SizedBox(height: 14),
              ...trips.map((trip) {
                final raw = trip['pickup_stops'];
                final stops = raw is List ? raw.whereType<Map>().map((e) {
                  final row = Map<String, dynamic>.from(e);
                  row['label'] = (row['label'] ?? row['name'] ?? row['address'] ?? '').toString();
                  return row;
                }).toList() : <Map<String, dynamic>>[];
                final origin = <String, dynamic>{'kind':'origin','label':trip['pickup']?.toString() ?? 'Starting point'};
                final destinationStop = <String, dynamic>{'kind':'destination','label':trip['dropoff']?.toString() ?? 'Destination'};
                final routeStops = <Map<String, dynamic>>[origin, ...stops, destinationStop];
                final departure = DateTime.tryParse(trip['departure_at']?.toString() ?? '')?.toLocal();
                final fare = (trip['fare_per_seat'] as num?)?.toDouble() ?? 0;
                final matchedIndices = _seatShareMatchingStopIndices(trip) ?? [0, routeStops.length - 1];
                var pickupStop = routeStops[matchedIndices[0]];
                var dropStop = routeStops[matchedIndices[1]];
                var selected = false;
                return StatefulBuilder(builder: (cardContext, setCardState) {
                  final available = (trip['available_seats'] as num?)?.toInt() ?? 0;
                  return Card(
                    margin: const EdgeInsets.only(bottom: 12), elevation: 3,
                    shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(20),
                      side: BorderSide(color: selected ? qorzOrange : const Color(0xFFFFD9B8))),
                    child: Padding(padding: const EdgeInsets.all(14), child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      Text('${trip['pickup']} → ${trip['dropoff']}', style: const TextStyle(fontWeight: FontWeight.w900, color: qorzInk)),
                      const SizedBox(height: 6),
                      Row(children: [
                        const Icon(Icons.schedule_rounded, size: 15, color: qorzOrange),
                        const SizedBox(width: 5),
                        Expanded(child: Text(departure == null ? 'Departure unavailable' : _dateTime(departure), style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w700))),
                        Text('$available seats left', style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w900, color: Color(0xFF23834A))),
                      ]),
                      const SizedBox(height: 8),
                      SizedBox(width: double.infinity, child: OutlinedButton.icon(
                        onPressed: () => setCardState(() => selected = !selected),
                        icon: Icon(selected ? Icons.check_circle_rounded : Icons.visibility_rounded, color: qorzOrange),
                        label: Text(selected ? 'SELECTED ANNOUNCEMENT' : 'VIEW ANNOUNCEMENT',
                          style: const TextStyle(fontWeight: FontWeight.w900, color: qorzInk)),
                      )),
                      if (selected) ...[
                        const SizedBox(height: 8),
                        DropdownButtonFormField<Map<String, dynamic>>(
                          value: pickupStop, isExpanded: true,
                          decoration: const InputDecoration(labelText: 'Pickup stop', border: OutlineInputBorder()),
                          items: routeStops.take(routeStops.length - 1).map((v) => DropdownMenuItem(value: v, child: Text(v['label'].toString(), overflow: TextOverflow.ellipsis))).toList(),
                          onChanged: (v) { if (v != null) setCardState(() { pickupStop = v; if (routeStops.indexOf(dropStop) <= routeStops.indexOf(v)) dropStop = routeStops.last; }); },
                        ),
                        const SizedBox(height: 8),
                        DropdownButtonFormField<Map<String, dynamic>>(
                          value: dropStop, isExpanded: true,
                          decoration: const InputDecoration(labelText: 'Drop stop', border: OutlineInputBorder()),
                          items: routeStops.skip(routeStops.indexOf(pickupStop) + 1).map((v) => DropdownMenuItem(value: v, child: Text(v['label'].toString(), overflow: TextOverflow.ellipsis))).toList(),
                          onChanged: (v) { if (v != null) setCardState(() => dropStop = v); },
                        ),
                        const SizedBox(height: 10),
                        Text('Hero announced fare: ₹${fare.toStringAsFixed(2)} per seat', style: const TextStyle(fontWeight: FontWeight.w800, color: qorzOrange)),
                        Text('Total for $seatShareSeats seat(s): ₹${(fare * seatShareSeats).toStringAsFixed(2)}',
                          style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w900, color: qorzInk)),
                        const SizedBox(height: 8),
                        SizedBox(width: double.infinity, height: 50, child: FilledButton(
                          style: FilledButton.styleFrom(backgroundColor: qorzOrange, shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(15))),
                          onPressed: available < seatShareSeats ? null : () async {
                            try {
                              final result = await data.bookSeatShareTrip(
                                tripId: trip['id'].toString(), seats: seatShareSeats,
                                pickupStop: pickupStop, dropoffStop: dropStop,
                              );
                              if (!mounted) return;
                              Navigator.of(sheetContext).pop();
                              _notice('Seat Sharing confirmed: ${result['booking_code'] ?? result['booking_id']}');
                              await _loadBookings();
                            } catch (e) {
                              if (mounted) _notice(e.toString().replaceFirst('Exception: ', ''), error: true);
                            }
                          },
                          child: const Text('BOOK NOW', style: TextStyle(fontWeight: FontWeight.w900, letterSpacing: .7)),
                        )),
                      ],
                    ])),
                  );
                });
              }),
            ]),
          ),
        ),
      );
    } catch (e) {
      if (mounted) _notice(e.toString().replaceFirst('Exception: ', ''), error: true);
    } finally {
      if (mounted) setState(() => bookingBusy = false);
    }
  }

  Future<void> _requestRide() async {
    final from = pickup.text.trim();
    final to = destination.text.trim();
    if (from.isEmpty || to.isEmpty) { _notice('Enter pickup and destination.', error: true); return; }
    if (from.toLowerCase() == to.toLowerCase()) { _notice('Pickup and destination must be different.', error: true); return; }
    final origin = selectedPickup;
    final target = selectedDrop;
    if (origin == null || target == null || routeKm == null || routeKm! <= 0) {
      _notice('Select both locations from suggestions and wait for the road route calculation.', error: true);
      return;
    }
    if (service == 'Seat Sharing') {
      if (!_seatSharingEligible) {
        _notice('Please select a different service. Seat Sharing is available only for Airport and Outstation trips.', error: true);
        return;
      }
      if (seatShareDepartureAt == null) {
        _notice('Select your departure date and time.', error: true);
        return;
      }
      _findSeatSharingTrips();
      return;
    }
    if (bookingMode == 'advance' && scheduledAt == null) {
      _notice('Choose the advance pickup date and time.', error: true);
      return;
    }
    if (service == 'Driver' && driverTripArea == 'outstation' && (driverStartDate == null || driverEndDate == null)) {
      _notice('Choose outstation start and end dates.', error: true);
      return;
    }
    if (service == 'Driver' && driverTripArea == 'outstation' && driverEndDate!.isBefore(driverStartDate!)) {
      _notice('End date must be on or after the start date.', error: true);
      return;
    }
    if (service == 'Driver' && driverTripDirection == 'one_way') {
      final confirmed = await showDialog<bool>(
        context: context,
        builder: (ctx) => AlertDialog(
          title: const Text('Confirm locations'),
          content: Text('Pickup: ' + from + '\nDrop: ' + to + '\n\nDo you want the driver service for these locations?'),
          actions: [
            TextButton(onPressed: () => Navigator.pop(ctx, false), child: const Text('EDIT')),
            FilledButton(onPressed: () => Navigator.pop(ctx, true), child: const Text('YES, CONTINUE')),
          ],
        ),
      );
      if (confirmed != true || !mounted) return;
    }
    setState(() => bookingBusy = true);
    try {
      await _loadBookings();
      final active = bookings.where((b) => !b.isCancelled && !b.isCompleted).toList();
      if (active.isNotEmpty) throw Exception('You already have an active booking. Check My Bookings before creating another.');
      final uid = await storage.read(key: 'customer_user_id');
      if (uid == null || uid.isEmpty) throw Exception('Customer session is missing. Please log in again.');
      final cityTrip = service == 'Driver' ? driverTripArea == 'city' : _isCityTrip(origin, target);
      final area = cityTrip ? 'city' : 'outstation';
      final serviceKey = service == 'Driver' ? 'driver' : rentalPackage ? 'rental' : 'cab';
      final type = serviceKey + '_' + area;
      final hour = bookingMode == 'advance' && scheduledAt != null ? scheduledAt!.hour : DateTime.now().hour;
      final fare = _estimateFare(cityTrip: cityTrip, km: routeKm!, hour: hour);
      if (fare <= 0 || !fare.isFinite) throw Exception('Fare could not be calculated for this route.');
      final rentalHours = [4, 8, 12][rentalPackageIndex];
      final rentalKm = [40, 80, 120][rentalPackageIndex];
      final airportRoute = _isAirportRoute(origin, target);
      final details = <String, dynamic>{
        'source': 'qorz_flutter_customer',
        'service': serviceKey,
        'area': area,
        'route_kind': airportRoute ? 'airport' : area,
        'booking_mode': bookingMode,
        'booking_schedule': bookingMode == 'instant' ? 'now' : 'advance',
        'trip_type': service == 'Driver' ? driverTripDirection.replaceAll('_', '-') : rentalPackage ? 'round-trip' : 'one-way',
        if (service == 'Driver') 'driver_trip_area': driverTripArea,
        if (service == 'Driver') 'driver_vehicle_category': driverVehicleType,
        if (service == 'Driver') 'transmission': driverTransmission,
        if (service == 'Driver' && driverTripArea == 'outstation') 'start_date': _dateOnly(driverStartDate),
        if (service == 'Driver' && driverTripArea == 'outstation') 'end_date': _dateOnly(driverEndDate),
        if (service == 'Driver' && driverTripArea == 'outstation') 'trip_days': _driverOutstationDays,
        if (service == 'Driver' && driverTripDirection == 'round_trip') 'round_trip_return_radius_km': 1,
        if (service == 'Driver' && driverTripDirection == 'round_trip') 'round_trip_fare_condition': 'final_drop_within_1km_of_pickup_else_one_way',
        'distance_km': routeKm,
        'eta_minutes': routeMinutes,
        'pickup_lat': origin['lat'],
        'pickup_lng': origin['lon'],
        'drop_lat': target['lat'],
        'drop_lng': target['lon'],
        'route_points': routePoints.map((p) => {'lat': p.latitude, 'lng': p.longitude}).toList(),
        'vehicle_type': serviceKey == 'driver' ? 'Driver (' + driverVehicleType + ')' : selectedVehicle,
        'ac_preference': serviceKey == 'driver' ? null : acPreference,
        'rental_package': rentalPackage ? (cityTrip ? '$rentalHours hours / $rentalKm km' : rentalDays.toString() + ' day(s)') : null,
        'rental_included_hours': rentalPackage && cityTrip ? rentalHours : null,
        'rental_included_km': rentalPackage && cityTrip ? rentalKm : null,
        'rental_extra_km_charge': rentalPackage && cityTrip ? BookingFareCalculator.rentalExtraKmRate(selectedVehicle) : null,
        'rental_extra_hour_charge': rentalPackage && cityTrip ? BookingFareCalculator.rentalExtraHourRate(selectedVehicle) : null,
        'rental_days': rentalPackage && !cityTrip ? rentalDays : null,
        'days': rentalPackage && !cityTrip ? rentalDays : null,
        'note': rentalPackage ? 'AC/Non-AC is a preference only; same fare. Subject to availability.' : null,
        if (bookingMode == 'instant') 'search_started_at': DateTime.now().toUtc().toIso8601String(),
      };
      final item = await data.createBooking(
        userId: uid,
        serviceType: type,
        pickup: from,
        dropoff: to,
        estimatedFare: fare,
        vehicleType: serviceKey == 'driver' ? 'Driver (' + driverVehicleType + ' - ' + driverTransmission + ')' : selectedVehicle,
        bookingDetails: details,
        scheduledAt: bookingMode == 'advance' ? scheduledAt : null,
      );
      await _loadBookings();
      if (!mounted) return;
      setState(() => tab = 1);
      if (bookingMode == 'instant') {
        var dispatchReady = false;
        try {
          dispatchReady = await data.dispatchCustomerBooking(item.id);
        } catch (_) {
          dispatchReady = false;
        }
        if (!mounted) return;
        await _showInstantSearchDialog(item, dispatchReady: dispatchReady);
      } else {
        await _showAdvanceAssignmentDialog(item);
      }
      if (!mounted) return;
      setState(() {
        pickup.clear();
        destination.clear();
        selectedPickup = null;
        selectedDrop = null;
        routeKm = null;
        routeMinutes = null;
        routePoints = [];
        scheduledAt = null;
        bookingMode = 'instant';
      });
    } catch (e) {
      _notice(e.toString().replaceFirst('Exception: ', ''), error: true);
    } finally {
      if (mounted) setState(() => bookingBusy = false);
    }
  }

  Future<void> _showAdvanceAssignmentDialog(CustomerBooking booking) async {
    await showDialog<void>(
      context: context,
      barrierDismissible: true,
      builder: (ctx) => Dialog(
        backgroundColor: Colors.white,
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(28)),
        child: Padding(
          padding: const EdgeInsets.fromLTRB(24, 28, 24, 24),
          child: Column(mainAxisSize: MainAxisSize.min, children: [
            TweenAnimationBuilder<double>(
              tween: Tween(begin: .78, end: 1),
              duration: const Duration(milliseconds: 900),
              curve: Curves.elasticOut,
              builder: (_, scale, child) => Transform.scale(scale: scale, child: child),
              child: Container(
                width: 104, height: 104,
                decoration: BoxDecoration(shape: BoxShape.circle, gradient: const LinearGradient(colors: [Color(0xFFFFE4C8), Color(0xFFFFA23A)]), boxShadow: [BoxShadow(color: qorzOrange.withValues(alpha: .28), blurRadius: 24, spreadRadius: 2)]),
                child: const Icon(Icons.event_available_rounded, color: Colors.white, size: 48),
              ),
            ),
            const SizedBox(height: 20),
            const Text('ARRANGING YOUR CAB', textAlign: TextAlign.center, style: TextStyle(fontSize: 16, fontWeight: FontWeight.w900, color: qorzInk)),
            const SizedBox(height: 8),
            const Text('Your advance booking is saved. We will notify eligible Heroes in the scheduled pickup window. Please wait; no search timeout applies to advance bookings.', textAlign: TextAlign.center, style: TextStyle(fontSize: 12, height: 1.5, color: Color(0xFF786F66))),
            const SizedBox(height: 12),
            Text(_dateTime(booking.scheduledAt), style: const TextStyle(fontWeight: FontWeight.w900, color: qorzOrange)),
            const SizedBox(height: 5),
            Text(booking.code.isEmpty ? booking.id : booking.code, style: const TextStyle(fontSize: 10, color: Color(0xFF786F66))),
            const SizedBox(height: 18),
            SizedBox(width: double.infinity, child: FilledButton(
              style: FilledButton.styleFrom(backgroundColor: qorzOrange, padding: const EdgeInsets.symmetric(vertical: 14)),
              onPressed: () => Navigator.pop(ctx),
              child: const Text('CONTINUE'),
            )),
          ]),
        ),
      ),
    );
  }

  Future<void> _showInstantSearchDialog(CustomerBooking booking, {bool dispatchReady = true}) async {
    int elapsed = dispatchReady ? 0 : 60;
    bool timedOut = !dispatchReady;
    bool dispatchFailed = !dispatchReady;
    bool polling = false;
    CustomerBooking? acceptedBooking;
    CustomerBooking? terminalBooking;
    late StateSetter updateDialog;
    final dialogFuture = Navigator.of(context).push<void>(MaterialPageRoute<void>(
      fullscreenDialog: true,
      builder: (ctx) => StatefulBuilder(builder: (ctx, setDialogState) {
        updateDialog = setDialogState;
        return Scaffold(
          backgroundColor: qorzCream,
          body: SafeArea(
            child: Center(
              child: ConstrainedBox(
                constraints: const BoxConstraints(maxWidth: 520),
                child: Container(
                  width: double.infinity,
                  margin: const EdgeInsets.all(20),
                  padding: const EdgeInsets.fromLTRB(22, 26, 22, 22),
                  decoration: BoxDecoration(
                    color: Colors.white,
                    borderRadius: BorderRadius.circular(28),
                    boxShadow: [BoxShadow(color: qorzOrange.withValues(alpha: .12), blurRadius: 24, offset: const Offset(0, 10))],
                  ),
                  child: Column(mainAxisSize: MainAxisSize.min, children: [
              TweenAnimationBuilder<double>(
                tween: Tween(begin: .75, end: 1),
                duration: const Duration(milliseconds: 850),
                curve: Curves.elasticOut,
                builder: (_, scale, child) => Transform.scale(scale: scale, child: child),
                child: SizedBox(width: 132, height: 132, child: Stack(alignment: Alignment.center, children: [
                  Container(width: 128, height: 128, decoration: BoxDecoration(shape: BoxShape.circle, border: Border.all(color: qorzOrange.withValues(alpha: .22), width: 2))),
                  Container(width: 92, height: 92, decoration: BoxDecoration(shape: BoxShape.circle, color: qorzOrange.withValues(alpha: .10))),
                  Container(width: 58, height: 58, decoration: const BoxDecoration(shape: BoxShape.circle, gradient: LinearGradient(colors: [Color(0xFFFFA23A), Color(0xFFE95B18)]), boxShadow: [BoxShadow(color: Color(0x55F47716), blurRadius: 20)]), child: const Icon(Icons.local_taxi_rounded, color: Colors.white, size: 30)),
                  const Positioned(top: 8, right: 15, child: Icon(Icons.radar_rounded, color: qorzOrange, size: 22)),
                ])),
              ),
              const SizedBox(height: 18),
              const Text('SEARCHING FOR NEARBY HEROES', textAlign: TextAlign.center, style: TextStyle(fontWeight: FontWeight.w900, fontSize: 15, color: qorzInk)),
              const SizedBox(height: 7),
              Text(elapsed.toString() + ' sec', style: const TextStyle(fontSize: 23, fontWeight: FontWeight.w900, color: qorzOrange)),
              const SizedBox(height: 8),
              Text(
                timedOut
                    ? (dispatchFailed
                        ? 'We could not confirm that the Hero search started. Retry to connect to the dispatch service, or cancel this booking.'
                        : 'No eligible Hero has accepted yet. Retry the search or cancel this booking.')
                    : 'Checking eligible Heroes within 5 km of your selected pickup location.',
                textAlign: TextAlign.center,
                style: const TextStyle(fontSize: 12, height: 1.45, color: Color(0xFF786F66)),
              ),
              const SizedBox(height: 10),
              Text(booking.code.isEmpty ? booking.id : 'Booking ' + booking.code, style: const TextStyle(fontSize: 10, color: Color(0xFF8B8178))),
              const SizedBox(height: 16),
              if (!timedOut) SizedBox(width: double.infinity, child: OutlinedButton(
                onPressed: () { Navigator.pop(ctx); _cancelBooking(booking); },
                child: const Text('CANCEL SEARCH'),
              )) else Row(children: [
                Expanded(child: OutlinedButton(
                  onPressed: () async {
                    setDialogState(() { elapsed = 0; timedOut = false; dispatchFailed = false; });
                    try {
                      await data.restartCustomerSearch(booking);
                      final ok = await data.dispatchCustomerBooking(booking.id);
                      if (!ok && mounted) {
                        setDialogState(() { elapsed = 60; timedOut = true; dispatchFailed = true; });
                        _notice('Search retry could not reach the dispatch service. Please try again.', error: true);
                      }
                    } catch (e) {
                      if (mounted) {
                        setDialogState(() { elapsed = 60; timedOut = true; dispatchFailed = true; });
                        _notice(e.toString().replaceFirst('Exception: ', ''), error: true);
                      }
                    }
                  },
                  child: const Text('RETRY'),
                )),
                const SizedBox(width: 8),
                Expanded(child: FilledButton(
                  style: FilledButton.styleFrom(backgroundColor: qorzOrange),
                  onPressed: () { Navigator.pop(ctx); _cancelBooking(booking); },
                  child: const Text('CANCEL'),
                )),
              ]),
                  ]),
                ),
              ),
            ),
          ),
        );
      }),
    ));

    late Timer timer;
    timer = Timer.periodic(const Duration(seconds: 1), (t) async {
      elapsed++;
      if (elapsed % 5 == 0 && !polling && !timedOut) {
        polling = true;
        try {
          final rows = await data.loadMyBookings();
          CustomerBooking? latest;
          for (final row in rows) {
            if (row.id == booking.id) { latest = row; break; }
          }
          if (latest != null) {
            final status = latest.status.toLowerCase();
            if (['accepted', 'assigned', 'driver_assigned', 'driver_arrived', 'in_progress', 'completed'].contains(status)) {
              acceptedBooking = latest;
              t.cancel();
              if (mounted) Navigator.of(context, rootNavigator: true).pop();
            } else if (['cancelled', 'rejected', 'expired'].contains(status)) {
              terminalBooking = latest;
              t.cancel();
              if (mounted) Navigator.of(context, rootNavigator: true).pop();
            }
          }
        } catch (_) {
          // A failed refresh does not dismiss the search screen.
        } finally {
          polling = false;
        }
      }
      if (elapsed >= 60 && acceptedBooking == null && terminalBooking == null) timedOut = true;
      try { updateDialog(() {}); } catch (_) {}
    });

    await dialogFuture;
    timer.cancel();
    await _loadBookings();
    if (!mounted) return;
    if (acceptedBooking != null) {
      _showBookingDetails(acceptedBooking!);
    } else if (terminalBooking != null) {
      _notice('Booking status: ' + _bookingStatus(terminalBooking!.status), error: true);
    } else if (timedOut) {
      _notice('No Hero accepted within 60 seconds. Retry from My Bookings or cancel this booking.', error: true);
    }
  }

  Future<void> _cancelBooking(CustomerBooking booking) async {
    if (!_bookingCanCancel(booking)) {
      _notice('This booking can no longer be cancelled in the app.', error: true);
      return;
    }
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(22)),
        title: const Text('Cancel booking?'),
        content: const Text('Are you sure you want to cancel this booking?'),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx, false), child: const Text('NO')),
          FilledButton(
            onPressed: () => Navigator.pop(ctx, true),
            style: FilledButton.styleFrom(backgroundColor: qorzRed),
            child: const Text('YES, CANCEL'),
          ),
        ],
      ),
    );
    if (confirmed != true || !mounted) return;
    try {
      await data.cancelBooking(bookingId: booking.id, reason: '');
      await _loadBookings();
      if (mounted) _notice('Booking cancelled successfully.');
    } catch (e) {
      if (mounted) _notice(e.toString().replaceFirst('Exception: ', ''), error: true);
    }
  }

  bool _bookingCanCancel(CustomerBooking booking) {
    return const ['requested', 'searching', 'accepted', 'assigned', 'driver_assigned'].contains(booking.status.toLowerCase());
  }

  CustomerBooking? _activeTrackingBooking() {
    for (final booking in bookings) {
      if (const ['accepted', 'assigned', 'driver_assigned', 'driver_arrived', 'in_progress'].contains(booking.status.toLowerCase())) return booking;
    }
    return null;
  }

  Future<void> _showLiveTracking(CustomerBooking booking) async {
    var current = booking;
    String? tripOtp;
    var liveDriver = <String, dynamic>{};
    var tripRoute = <LatLng>[];
    final mapController = MapController();
    late StateSetter refreshDialog;
    final dialogFuture = showDialog<void>(
      context: context,
      barrierDismissible: false,
      builder: (ctx) => StatefulBuilder(builder: (ctx, setDialogState) {
        refreshDialog = setDialogState;
        final d = <String, dynamic>{...current.details, ...liveDriver};
        double? number(dynamic value) => value == null ? null : double.tryParse(value.toString());
        final driverLat = number(d['current_lat'] ?? d['driver_latitude']);
        final driverLng = number(d['current_lng'] ?? d['driver_longitude']);
        final pickupLat = number(d['pickup_lat']);
        final pickupLng = number(d['pickup_lng']);
        final dropLat = number(d['drop_lat']);
        final dropLng = number(d['drop_lng']);
        final center = driverLat != null && driverLng != null
            ? LatLng(driverLat, driverLng)
            : pickupLat != null && pickupLng != null ? LatLng(pickupLat, pickupLng) : const LatLng(12.9716, 77.5946);
        final markers = <Marker>[];
        if (pickupLat != null && pickupLng != null) markers.add(Marker(point: LatLng(pickupLat, pickupLng), width: 34, height: 34, child: const Icon(Icons.trip_origin, color: Color(0xFF23834A), size: 28)));
        if (dropLat != null && dropLng != null) markers.add(Marker(point: LatLng(dropLat, dropLng), width: 34, height: 34, child: const Icon(Icons.location_pin, color: qorzRed, size: 34)));
        if (driverLat != null && driverLng != null) markers.add(Marker(point: LatLng(driverLat, driverLng), width: 44, height: 44, child: Container(decoration: BoxDecoration(color: Colors.white, shape: BoxShape.circle, boxShadow: [BoxShadow(color: qorzOrange.withValues(alpha: .35), blurRadius: 12)]), child: const Icon(Icons.local_taxi_rounded, color: qorzOrange, size: 28))));
        final rawRoute = d['route_points'];
        final route = List<LatLng>.from(tripRoute);
        if (route.isEmpty && rawRoute is List) {
          for (final point in rawRoute) {
            if (point is Map) {
              final lat = number(point['lat']);
              final lng = number(point['lng']);
              if (lat != null && lng != null) route.add(LatLng(lat, lng));
            }
          }
        }
        final arrived = ['driver_arrived', 'arrived', 'in_progress'].contains(current.status.toLowerCase());
        return Dialog(
          insetPadding: const EdgeInsets.symmetric(horizontal: 14, vertical: 24),
          backgroundColor: Colors.white,
          shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(26)),
          child: SizedBox(
            width: double.infinity,
            height: MediaQuery.of(ctx).size.height * .88,
            child: ClipRRect(
              borderRadius: BorderRadius.circular(26),
              child: SafeArea(child: Column(children: [
            Padding(padding: const EdgeInsets.fromLTRB(12, 8, 12, 8), child: Row(children: [
              IconButton(onPressed: () => Navigator.pop(ctx), icon: const Icon(Icons.arrow_back_rounded)),
              Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                const Text('LIVE HERO TRACKING', style: TextStyle(fontWeight: FontWeight.w900, color: qorzInk)),
                Text(current.code.isEmpty ? current.id : current.code, style: const TextStyle(fontSize: 10, color: Color(0xFF786F66))),
              ])),
              const Icon(Icons.circle, color: Color(0xFF23834A), size: 9),
              const SizedBox(width: 5),
              const Text('LIVE', style: TextStyle(fontSize: 10, fontWeight: FontWeight.w900, color: Color(0xFF23834A))),
            ])),
            Expanded(child: FlutterMap(
              mapController: mapController,
              options: MapOptions(initialCenter: center, initialZoom: 14),
              children: [
                TileLayer(urlTemplate: 'https://tile.openstreetmap.org/{z}/{x}/{y}.png', userAgentPackageName: 'in.qorz.customer'),
                if (route.length > 1) PolylineLayer(polylines: [Polyline(points: route, strokeWidth: 4, color: qorzOrange.withValues(alpha: .75))])
                else if (pickupLat != null && pickupLng != null && dropLat != null && dropLng != null)
                  PolylineLayer(polylines: [Polyline(points: [LatLng(pickupLat, pickupLng), LatLng(dropLat, dropLng)], strokeWidth: 4, color: qorzOrange.withValues(alpha: .75))]),
                MarkerLayer(markers: markers),
              ],
            )),
            Container(
              width: double.infinity,
              padding: const EdgeInsets.fromLTRB(18, 14, 18, 18),
              decoration: const BoxDecoration(color: Colors.white, boxShadow: [BoxShadow(color: Color(0x16000000), blurRadius: 12, offset: Offset(0, -4))]),
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisSize: MainAxisSize.min, children: [
                Text(_bookingDisplayStatus(current), style: const TextStyle(fontWeight: FontWeight.w900, color: qorzOrange)),
                const SizedBox(height: 6),
                Text((d['full_name'] ?? d['driver_name'] ?? 'QORZ Hero').toString(), style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w900, color: qorzInk)),
                Text((d['driver_vehicle_type'] ?? d['vehicle_type'] ?? 'Vehicle').toString() + ' • ' + (d['vehicle_number'] ?? d['driver_vehicle_number'] ?? 'Number updating').toString(), style: const TextStyle(fontSize: 12, color: Color(0xFF786F66))),
                const SizedBox(height: 7),
                Row(children: [
                  Expanded(child: Text('ETA  ' + (d['driver_eta_minutes'] ?? 'Updating').toString() + ' min', style: const TextStyle(fontWeight: FontWeight.w800))),
                  Expanded(child: Text('Distance  ' + (d['driver_distance_km'] ?? 'Updating').toString() + ' km', textAlign: TextAlign.end, style: const TextStyle(fontWeight: FontWeight.w800))),
                ]),
                if (current.status.toLowerCase() == 'driver_arrived' && tripOtp != null) Container(
                  width: double.infinity,
                  margin: const EdgeInsets.only(bottom: 10),
                  padding: const EdgeInsets.all(13),
                  decoration: BoxDecoration(color: const Color(0xFFFFF0E2), borderRadius: BorderRadius.circular(14), border: Border.all(color: const Color(0xFFFFD5B0))),
                  child: Column(children: [
                    const Text('YOUR TRIP START OTP', style: TextStyle(fontSize: 10, fontWeight: FontWeight.w900, letterSpacing: 1, color: qorzOrange)),
                    const SizedBox(height: 5),
                    Text(tripOtp!, style: const TextStyle(fontSize: 30, letterSpacing: 9, fontWeight: FontWeight.w900, color: qorzRed)),
                    const Text('Share this code with your Hero to start the trip.', style: TextStyle(fontSize: 10, color: Color(0xFF786F66))),
                  ]),
                ),
                const SizedBox(height: 10),
                if (arrived) const Text('Hero has confirmed arrival. Please contact QORZ Support for cancellation assistance.', style: TextStyle(fontSize: 11, color: qorzRed, fontWeight: FontWeight.w700)),
                Row(children: [
                  if (!arrived && _bookingCanCancel(current)) Expanded(child: OutlinedButton(onPressed: () { Navigator.pop(ctx); _cancelBooking(current); }, child: const Text('CANCEL BOOKING'))),
                  if (arrived) Expanded(child: FilledButton(onPressed: () => _callNumber('8147004744'), style: FilledButton.styleFrom(backgroundColor: qorzOrange), child: const Text('CALL SUPPORT'))),
                  if ((d['phone'] ?? d['driver_phone']) != null) Expanded(child: FilledButton.icon(onPressed: () => _callNumber((d['phone'] ?? d['driver_phone']).toString()), icon: const Icon(Icons.call_rounded, size: 17), label: const Text('CALL HERO'), style: FilledButton.styleFrom(backgroundColor: qorzOrange))),
                ]),
              ]),
            ),
          ]))),
          ),
        );
      }),
    );

    late Timer timer;
    timer = Timer.periodic(const Duration(seconds: 5), (_) async {
      try {
        final rows = await data.loadMyBookings();
        for (final row in rows) {
          if (row.id == booking.id) {
            current = row;
            if (row.assignedDriverId != null && row.assignedDriverId!.isNotEmpty) {
              try { liveDriver = await data.loadAssignedDriverLocation(row.assignedDriverId!) ?? <String, dynamic>{}; } catch (_) {}
            }
            if (row.status.toLowerCase() == 'in_progress') {
              try {
                final points = await data.loadTripLocations(row.id);
                tripRoute = points.map((point) {
                  final lat = double.tryParse(point['lat']?.toString() ?? '');
                  final lng = double.tryParse(point['lng']?.toString() ?? '');
                  return lat == null || lng == null ? null : LatLng(lat, lng);
                }).whereType<LatLng>().toList();
              } catch (_) {}
            } else {
              tripRoute = [];
            }
            final lat = double.tryParse((liveDriver['current_lat'] ?? row.details['driver_latitude'])?.toString() ?? '');
            final lng = double.tryParse((liveDriver['current_lng'] ?? row.details['driver_longitude'])?.toString() ?? '');
            final latestPoint = tripRoute.isNotEmpty ? tripRoute.last : (lat != null && lng != null ? LatLng(lat, lng) : null);
            if (latestPoint != null) { try { mapController.move(latestPoint, 14); } catch (_) {} }
            if (row.status.toLowerCase() == 'driver_arrived') {
              try { tripOtp = await data.loadTripStartOtp(row.id); } catch (_) {}
            } else {
              tripOtp = null;
            }
            try { refreshDialog(() {}); } catch (_) {}
            if (row.isCancelled || row.isCompleted) {
              timer.cancel();
              if (mounted) Navigator.of(context, rootNavigator: true).pop();
              await _loadBookings();
            }
            break;
          }
        }
      } catch (_) {}
    });
    await dialogFuture;
    timer.cancel();
  }

  Future<void> _showCancellationPolicy() async {
    await showDialog<void>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('QORZ Cancellation Policy'),
        content: const Text('You may cancel a booking in the app before the Hero confirms arrival at your pickup location. A cancellation reason is required. Once the Hero confirms arrival, the in-app cancellation option is disabled. If cancellation is still necessary, call QORZ Support at 8147004744 and provide the exact reason. Support will record and handle the request.'),
        actions: [TextButton(onPressed: () => Navigator.pop(ctx), child: const Text('CLOSE'))],
      ),
    );
  }

  void _notice(String s,{bool error=false}){if(!mounted)return;ScaffoldMessenger.of(context).showSnackBar(SnackBar(content:Text(s),backgroundColor:error?qorzRed:const Color(0xFF287A43)));}
  @override
  void dispose() {
    _pickupFocus.dispose();
    _dropFocus.dispose();
    pickup.dispose();
    destination.dispose();
    _promotionTimer?.cancel();
    _bookingRefreshTimer?.cancel();
    _pickupSearchTimer?.cancel();
    _dropSearchTimer?.cancel();
    _promotionController.dispose();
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
      resizeToAvoidBottomInset: true,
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
              ListTile(
                leading: const Icon(Icons.policy_outlined, color: qorzOrange),
                title: const Text('Cancellation Policy'),
                onTap: () { Navigator.pop(context); _showCancellationPolicy(); },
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
          child: Column(
            children: [
              Padding(
                padding: const EdgeInsets.fromLTRB(22, 14, 22, 8),
                child: SizedBox(
                  height: 54,
                  child: Row(children: [
                    _headerBubble(icon: Icons.menu_rounded, tooltip: 'Menu', onTap: () => scaffoldKey.currentState?.openDrawer()),
                    const SizedBox(width: 12),
                    const Expanded(
                      child: Padding(
                        padding: EdgeInsets.only(left: 10, right: 8),
                        child: Align(
                          alignment: Alignment.centerLeft,
                          child: Image(
                            image: AssetImage('assets/qorz_uploaded_logo.png'),
                            height: 38, width: 160, fit: BoxFit.contain,
                            alignment: Alignment.centerLeft,
                          ),
                        ),
                      ),
                    ),
                    _headerBubble(icon: Icons.notifications_none_rounded, tooltip: 'Notifications', onTap: _showNotifications),
                  ]),
                ),
              ),
              Expanded(
                child: SingleChildScrollView(
                  keyboardDismissBehavior: ScrollViewKeyboardDismissBehavior.manual,
                  padding: const EdgeInsets.fromLTRB(16, 10, 16, 190),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      const Text('Hello there,', style: TextStyle(color: Color(0xFF786F66), fontSize: 15)),
                      const Text('Where are you going?', style: TextStyle(color: qorzInk, fontSize: 27, fontWeight: FontWeight.w900)),
                      const SizedBox(height: 18),
                      Container(
                        width: double.infinity,
                        padding: const EdgeInsets.all(14),
                        decoration: BoxDecoration(
                          color: Colors.white,
                          borderRadius: BorderRadius.circular(24),
                          border: Border.all(color: Color(0xFFFFE1C5), width: 1.2),
                          boxShadow: [
                            BoxShadow(color: qorzOrange.withValues(alpha: .16), blurRadius: 28, spreadRadius: 1, offset: const Offset(0, 14)),
                            BoxShadow(color: qorzGold.withValues(alpha: .12), blurRadius: 12, offset: const Offset(-3, -3)),
                            const BoxShadow(color: Color(0x1C764A2A), blurRadius: 10, offset: Offset(0, 6)),
                            const BoxShadow(color: Colors.white, blurRadius: 2, spreadRadius: -1, offset: Offset(-2, -2)),
                          ],
                        ),
                        child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                          const Text('Choose a service', style: TextStyle(color: qorzInk, fontWeight: FontWeight.w700)),
                          const SizedBox(height: 10),
                          Row(children: [
                            _serviceChoice('Cab', Icons.local_taxi_rounded),
                            const SizedBox(width: 8),
                            _serviceChoice('Driver', Icons.person_pin_circle_rounded),
                            const SizedBox(width: 8),
                            _serviceChoice('Seat Sharing', Icons.event_seat_rounded),
                          ]),
                          const SizedBox(height: 14),
                          _locationField('Pickup location', Icons.my_location_rounded, pickup, true),
                          Padding(
                            padding: const EdgeInsets.symmetric(vertical: 5),
                            child: Align(
                              alignment: Alignment.centerRight,
                              child: TextButton.icon(
                                style: TextButton.styleFrom(visualDensity: VisualDensity.compact, padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 6)),
                                onPressed: _swapLocations,
                                icon: const Icon(Icons.swap_vert_rounded, size: 18),
                                label: const Text('Swap pickup and drop'),
                              ),
                            ),
                          ),
                          _locationField('Where to?', Icons.location_on_rounded, destination, false),
                          if (routeLoading) const Padding(padding: EdgeInsets.only(top: 8), child: LinearProgressIndicator(minHeight: 2)),
                          if (routeKm != null && selectedPickup != null && selectedDrop != null) ...[
                            _routePreviewCard(),
                            _sharedBookingOptions(),
                          ],
                          if (rentalPackage && routeKm != null && service == 'Cab' && !_isCityTrip(selectedPickup!, selectedDrop!)) _outstationRentalDaysSelector(),
                          if (routeKm != null && service == 'Cab') _vehicleSelectionList(),
                          if (routeKm != null && service == 'Driver') _driverVehicleOptions(),
                          if (routeKm != null && service != 'Cab') ...[
                            const SizedBox(height: 16),
                            SizedBox(
                              width: double.infinity, height: 54,
                              child: FilledButton(
                                style: FilledButton.styleFrom(backgroundColor: qorzOrange, shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(16))),
                                onPressed: bookingBusy ? null : _requestRide,
                                child: bookingBusy
                                    ? const SizedBox(width: 22, height: 22, child: CircularProgressIndicator(strokeWidth: 2, color: Colors.white))
                                    : Text(service == 'Seat Sharing' ? 'FIND SHARED SEATS' : 'REQUEST RIDE', style: const TextStyle(fontWeight: FontWeight.w900, letterSpacing: .8)),
                              ),
                            ),
                          ]
                        ]),
                      ),
                      if (routeKm == null) ...[
                        const SizedBox(height: 14),
                        _homePromotions(),
                      ],
                    ],
                  ),
                ),
              ),

            ],
          ),
        ),
        if (tab == 0 && _activeTrackingBooking() != null)
          Positioned(
            left: 16, right: 16, bottom: 84,
            child: SafeArea(top: false, child: SizedBox(
              height: 58, width: double.infinity,
              child: FilledButton.icon(
                style: FilledButton.styleFrom(backgroundColor: qorzOrange, shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(18)), elevation: 8),
                onPressed: () { final active = _activeTrackingBooking(); if (active != null) _showLiveTracking(active); },
                icon: const Icon(Icons.location_searching_rounded),
                label: const Text('LIVE TRACKING', style: TextStyle(fontWeight: FontWeight.w900, letterSpacing: .8)),
              ),
            )),
          )
        else if (tab == 0 && service == 'Cab' && routeKm != null && selectedPickup != null && selectedDrop != null)
          Positioned(
            left: 16,
            right: 16,
            bottom: 84,
            child: SafeArea(
              top: false,
              child: Container(
                height: 64,
                padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
                decoration: BoxDecoration(
                  color: Colors.white,
                  borderRadius: BorderRadius.circular(20),
                  border: Border.all(color: const Color(0xFFFFD5B0)),
                  boxShadow: [BoxShadow(color: qorzOrange.withValues(alpha: .22), blurRadius: 20, offset: const Offset(0, 7))],
                ),
                child: Row(children: [
                  Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisAlignment: MainAxisAlignment.center, children: [
                    const Text('FINAL ESTIMATED FARE', style: TextStyle(fontSize: 8, letterSpacing: .8, fontWeight: FontWeight.w900, color: Color(0xFF786F66))),
                    Text('₹' + _fareForVehicle(selectedVehicle).round().toString(), style: const TextStyle(fontSize: 21, fontWeight: FontWeight.w900, color: qorzInk)),
                  ])),
                  SizedBox(
                    height: 46,
                    child: FilledButton(
                      style: FilledButton.styleFrom(backgroundColor: qorzOrange, padding: const EdgeInsets.symmetric(horizontal: 22), shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14))),
                      onPressed: bookingBusy ? null : _requestRide,
                      child: bookingBusy ? const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2, color: Colors.white)) : const Text('BOOK NOW', style: TextStyle(fontWeight: FontWeight.w900, letterSpacing: .5)),
                    ),
                  ),
                ]),
              ),
            ),
          ),
        Positioned(
          left: 22,
          right: 22,
          // Keep the floating navigation anchored to the physical screen
          // bottom when the keyboard resizes the body. The keyboard may
          // cover it while typing; it must not float above the keyboard.
          bottom: 8 - MediaQuery.of(context).viewInsets.bottom,
          child: SafeArea(
            top: false,
            child: Container(
              height: 70,
              padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 7),
              decoration: BoxDecoration(
                color: const Color(0xFFFFD9B8),
                borderRadius: BorderRadius.circular(30),
                border: Border.all(color: Colors.white.withValues(alpha: .9), width: 1.2),
                boxShadow: [
                  BoxShadow(color: qorzOrange.withValues(alpha: .20), blurRadius: 18, offset: const Offset(0, 7)),
                  const BoxShadow(color: Colors.white, blurRadius: 4, offset: Offset(-2, -2)),
                ],
              ),
              child: Row(children: [
                _bottomItem(0, 'Home', Icons.home_rounded, () => setState(() => tab = 0)),
                _bottomItem(1, 'My Bookings', Icons.receipt_long_rounded, () { setState(() => tab = 1); _showTrips(); }),
                _bottomItem(2, 'Support', Icons.support_agent_rounded, _showSupport),
                _bottomItem(3, 'Profile', Icons.person_rounded, _showProfile),
              ]),
            ),
          ),
        ),
      ]),
    );
  }

  Widget _homePromotions() {
    // These are the original 1536x672 promotional artworks. Keep their
    // source aspect ratio and render the complete image without cropping.
    const promotionAssets = <String>[
      'assets/home_promotions/book_a_cab.webp',
      'assets/home_promotions/book_a_driver.webp',
      'assets/home_promotions/seat_sharing.webp',
      'assets/home_promotions/cab_rentals.webp',
      'assets/home_promotions/qorz_across_india.webp',
    ];

    return AspectRatio(
      aspectRatio: 1536 / 672,
      child: PageView.builder(
        controller: _promotionController,
        itemCount: promotionAssets.length,
        itemBuilder: (context, index) => Image.asset(
          promotionAssets[index],
          width: double.infinity,
          height: double.infinity,
          fit: BoxFit.contain,
          alignment: Alignment.center,
          filterQuality: FilterQuality.high,
          errorBuilder: (context, error, stackTrace) => const SizedBox.expand(),
        ),
      ),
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
                    const BoxShadow(color: Colors.white, blurRadius: 3, offset: Offset(-2, -2)),
                  ],
                ),
                child: index == 3 ? _profileAvatarImage() : Icon(icon, size: 21, color: selected ? qorzOrange : qorzInk),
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
    String? error;
    try { profile = await data.ensureCustomerProfile(); }
    catch (e) { error = e.toString().replaceFirst('Exception: ', ''); }
    if (!mounted) return;
    if (profile != null) setState(() => profileGender = profile!.gender.toLowerCase());
    if (profile != null && (profile.name.trim().isEmpty || profile.gender.isEmpty || (profile.dateOfBirth ?? '').isEmpty)) {
      await _showProfileSetup(profile);
      return;
    }
    await showModalBottomSheet<void>(
      context: context, isScrollControlled: true, backgroundColor: Colors.transparent,
      builder: (ctx) => StatefulBuilder(
        builder: (ctx, refresh) => DraggableScrollableSheet(
          initialChildSize: .8, minChildSize: .55, maxChildSize: .95,
          builder: (ctx, scroll) {
            final currentProfile = profile;
            return Container(
            decoration: const BoxDecoration(color: Colors.white, borderRadius: BorderRadius.vertical(top: Radius.circular(26))),
            child: ListView(controller: scroll, padding: const EdgeInsets.all(22), children: [
              const Text('My Profile', style: TextStyle(fontSize: 23, fontWeight: FontWeight.w900, color: qorzInk)),
              const SizedBox(height: 18),
              if (error != null) Text(error, style: const TextStyle(color: qorzRed))
              else if (currentProfile == null) const Center(child: CircularProgressIndicator(color: qorzOrange))
              else ...[
                Center(child: SizedBox(width: 84, height: 84, child: ClipOval(
                  child: currentProfile.gender.toLowerCase() == 'male'
                    ? Image.network('https://raw.githubusercontent.com/qorz-india/Qorz/native-android-customer/public/qorz-assets/man_profile_icon.png', fit: BoxFit.contain, errorBuilder: (_, __, ___) => const Icon(Icons.person, size: 52))
                    : currentProfile.gender.toLowerCase() == 'female'
                      ? Image.network('https://raw.githubusercontent.com/qorz-india/Qorz/native-android-customer/public/qorz-assets/woman_profile_icon.png', fit: BoxFit.contain, errorBuilder: (_, __, ___) => const Icon(Icons.person, size: 52))
                      : const Icon(Icons.person, size: 52),
                ))),
                const SizedBox(height: 8),
                Center(child: Text(currentProfile.name.isEmpty ? 'QORZ Customer' : currentProfile.name, style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w800))),
                const SizedBox(height: 16),
                _profileRow('Name', currentProfile.name.isEmpty ? 'Not added' : currentProfile.name, () async {
                  final value = await _profileInput('Edit name', currentProfile.name);
                  if (value == null || value.trim().isEmpty) return;
                  try { final p = await data.updateProfile(name: value.trim(), gender: currentProfile.gender, email: currentProfile.email, dateOfBirth: currentProfile.dateOfBirth); refresh(() => profile = p); if (mounted) setState(() => profileGender = p.gender.toLowerCase()); }
                  catch (e) { _notice(e.toString().replaceFirst('Exception: ', ''), error: true); }
                }),
                _profileRow('Gender', currentProfile.gender.isEmpty ? 'Select gender' : currentProfile.gender.toUpperCase(), () async {
                  final choice = await showModalBottomSheet<String>(context: ctx, builder: (c) => SafeArea(child: Column(mainAxisSize: MainAxisSize.min, children: [
                    ListTile(leading: const Icon(Icons.male), title: const Text('Male'), onTap: () => Navigator.pop(c, 'male')),
                    ListTile(leading: const Icon(Icons.female), title: const Text('Female'), onTap: () => Navigator.pop(c, 'female')),
                  ])));
                  if (choice == null) return;
                  try { final p = await data.updateProfile(name: currentProfile.name, gender: choice, email: currentProfile.email, dateOfBirth: currentProfile.dateOfBirth); refresh(() => profile = p); if (mounted) setState(() => profileGender = p.gender.toLowerCase()); }
                  catch (e) { _notice(e.toString().replaceFirst('Exception: ', ''), error: true); }
                }),
                _profileRow('Date of birth', currentProfile.dateOfBirth ?? 'Not added', () async {
                  final now = DateTime.now();
                  final initial = currentProfile.dateOfBirth == null ? DateTime(now.year - 25, now.month, now.day) : DateTime.tryParse(currentProfile.dateOfBirth!) ?? DateTime(now.year - 25, now.month, now.day);
                  final picked = await showDatePicker(context: ctx, initialDate: initial, firstDate: DateTime(1900), lastDate: DateTime(now.year, now.month, now.day));
                  if (picked == null) return;
                  try {
                    final date = '${picked.year.toString().padLeft(4, '0')}-${picked.month.toString().padLeft(2, '0')}-${picked.day.toString().padLeft(2, '0')}';
                    final p = await data.updateProfile(name: currentProfile.name, gender: currentProfile.gender, email: currentProfile.email, dateOfBirth: date);
                    refresh(() => profile = p);
                  } catch (e) { _notice(e.toString().replaceFirst('Exception: ', ''), error: true); }
                }),
                _profileRow('Phone number', currentProfile.phone, () async {
                  final old = currentProfile.phone.replaceAll(RegExp(r'\D'), '');
                  final input = await _profileInput('New mobile number', old.length >= 10 ? old.substring(old.length - 10) : '', keyboard: TextInputType.phone);
                  if (input == null) return;
                  final digits = input.replaceAll(RegExp(r'\D'), '');
                  if (!RegExp(r'^[6-9][0-9]{9}$').hasMatch(digits)) { _notice('Enter a valid 10-digit Indian mobile number.', error: true); return; }
                  if (digits == old || (old.length >= 10 && digits == old.substring(old.length - 10))) { _notice('This is already your registered number.'); return; }
                  try {
                    await data.requestPhoneChange(digits);
                    final otp = await _profileInput('Enter 6-digit OTP sent to +91 $digits', '', keyboard: TextInputType.number);
                    if (otp == null) return;
                    final p = await data.verifyPhoneChange(phoneDigits: digits, otp: otp.trim());
                    refresh(() => profile = p); if (mounted) setState(() => profileGender = p.gender.toLowerCase());
                    _notice('Phone number verified successfully.');
                  } catch (e) { _notice(e.toString().replaceFirst('Exception: ', ''), error: true); }
                }, trailing: currentProfile.phoneVerified ? const Text('VERIFIED', style: TextStyle(color: Colors.green, fontWeight: FontWeight.w800)) : const Text('NOT VERIFIED', style: TextStyle(color: qorzRed, fontWeight: FontWeight.w800))),
                _profileRow('Email ID', currentProfile.email ?? 'Not added', () async {
                  final input = await _profileInput('Email address', currentProfile.email ?? '', keyboard: TextInputType.emailAddress);
                  if (input == null) return;
                  final email = input.trim();
                  if (email.isNotEmpty && !RegExp(r'^[^\s@]+@[^\s@]+\.[^\s@]+$').hasMatch(email)) { _notice('Enter a valid email address.', error: true); return; }
                  try { final p = await data.updateProfile(name: currentProfile.name, gender: currentProfile.gender, email: email, dateOfBirth: currentProfile.dateOfBirth); refresh(() => profile = p); if (mounted) setState(() => profileGender = p.gender.toLowerCase()); }
                  catch (e) { _notice(e.toString().replaceFirst('Exception: ', ''), error: true); }
                }),
              ],
            ]),
            );
          },
        ),
      ),
    );
  }

  Future<String?> _profileInput(String title, String initial, {TextInputType keyboard = TextInputType.text}) async {
    final controller = TextEditingController(text: initial);
    final result = await showDialog<String>(context: context, builder: (ctx) => AlertDialog(
      title: Text(title),
      content: TextField(controller: controller, autofocus: true, keyboardType: keyboard, decoration: const InputDecoration(border: OutlineInputBorder())),
      actions: [
        TextButton(onPressed: () => Navigator.pop(ctx), child: const Text('Cancel')),
        FilledButton(onPressed: () => Navigator.pop(ctx, controller.text), child: const Text('Continue')),
      ],
    ));
    controller.dispose();
    return result;
  }

  Widget _profileRow(String label, String value, VoidCallback edit, {Widget? trailing}) => ListTile(
    contentPadding: EdgeInsets.zero,
    title: Text(label, style: const TextStyle(fontSize: 11, color: Color(0xFF786F66))),
    subtitle: Text(value, style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w700, color: qorzInk)),
    trailing: Row(mainAxisSize: MainAxisSize.min, children: [
      if (trailing != null) trailing,
      TextButton(onPressed: edit, child: const Text('EDIT', style: TextStyle(color: qorzOrange))),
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

  Future<void> _showNotifications() async {
    await _loadBookings();
    if (!mounted) return;
    showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      backgroundColor: Colors.transparent,
      builder: (sheetContext) => DraggableScrollableSheet(
        initialChildSize: .62, minChildSize: .4, maxChildSize: .9,
        builder: (context, controller) => Container(
          decoration: const BoxDecoration(color: Colors.white, borderRadius: BorderRadius.vertical(top: Radius.circular(26))),
          child: ListView(controller: controller, padding: const EdgeInsets.fromLTRB(22, 22, 22, 30), children: [
            const Text('Notifications', style: TextStyle(fontSize: 22, fontWeight: FontWeight.w900, color: qorzInk)),
            const SizedBox(height: 6),
            const Text('Your latest ride updates', style: TextStyle(fontSize: 12, color: Color(0xFF786F66))),
            const SizedBox(height: 16),
            if (tripsError != null)
              Text(tripsError!, style: const TextStyle(color: qorzRed))
            else if (bookings.isEmpty)
              const Center(child: Padding(
                padding: EdgeInsets.symmetric(vertical: 28),
                child: Column(children: [
                  Icon(Icons.notifications_none_rounded, size: 42, color: qorzOrange),
                  SizedBox(height: 10),
                  Text("You're all caught up", style: TextStyle(color: qorzInk, fontWeight: FontWeight.w700)),
                  SizedBox(height: 4),
                  Text('New booking updates will appear here.', textAlign: TextAlign.center, style: TextStyle(color: Color(0xFF786F66), fontSize: 12)),
                ]),
              ))
            else
              ...bookings.map((b) => ListTile(
                contentPadding: EdgeInsets.zero,
                leading: CircleAvatar(
                  backgroundColor: b.isCancelled ? const Color(0xFFFFEEEE) : const Color(0xFFFFE8D4),
                  child: Icon(b.isCancelled ? Icons.cancel_outlined : b.isCompleted ? Icons.check_circle_outline : Icons.directions_car_rounded,
                    color: b.isCancelled ? qorzRed : qorzOrange),
                ),
                title: Text('Booking ${b.code.isEmpty ? b.id : b.code} • ${_bookingDisplayStatus(b)}',
                  style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w800, color: qorzInk)),
                subtitle: Text('${b.pickup} → ${b.dropoff}\n${_dateTime(b.createdAt)}',
                  maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 11)),
                onTap: () {
                  Navigator.of(sheetContext).pop();
                  _showBookingDetails(b);
                },
              )),
          ]),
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

  String _bookingDisplayStatus(CustomerBooking booking) {
    if (booking.details['booking_mode'] == 'advance' && ['requested', 'searching'].contains(booking.status.toLowerCase())) {
      return 'ADVANCE • ARRANGING HERO';
    }
    return _bookingStatus(booking.status);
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
                trailing: Text(_bookingDisplayStatus(b), style: TextStyle(fontSize: 9, fontWeight: FontWeight.w900, color: b.isCancelled ? qorzRed : b.isCompleted ? const Color(0xFF23834A) : qorzOrange)),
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
                child: Text(_bookingDisplayStatus(b), style: TextStyle(fontWeight: FontWeight.w900, color: cancelled ? qorzRed : completed ? const Color(0xFF23834A) : qorzOrange)),
              ),
              const SizedBox(height: 12),
              _bookingDetailRow('Booking ID', b.code.isEmpty ? b.id : b.code),
              _bookingDetailRow('Booking date & time', _dateTime(b.createdAt)),
              _bookingDetailRow('Pickup location', b.pickup),
              _bookingDetailRow('Drop location', b.dropoff),
              if (b.scheduledAt != null) _bookingDetailRow('Scheduled pickup', _dateTime(b.scheduledAt)),
              if (!cancelled && !completed) ...[
                const SizedBox(height: 14),
                Row(children: [
                  Expanded(child: FilledButton.icon(
                    onPressed: () { Navigator.pop(dialogContext); _showLiveTracking(b); },
                    icon: const Icon(Icons.location_searching_rounded, size: 17),
                    label: const Text('LIVE TRACKING'),
                    style: FilledButton.styleFrom(backgroundColor: qorzOrange),
                  )),
                  const SizedBox(width: 8),
                  if (_bookingCanCancel(b)) Expanded(child: OutlinedButton(
                    onPressed: () { Navigator.pop(dialogContext); _cancelBooking(b); },
                    child: const Text('CANCEL'),
                  )) else if (['driver_arrived', 'arrived'].contains(b.status.toLowerCase())) Expanded(child: OutlinedButton(
                    onPressed: () => _callNumber('8147004744'),
                    child: const Text('CALL SUPPORT'),
                  )),
                ]),
              ],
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
    final active = label == 'Cab' ? service == 'Cab' : service == label;
    return Expanded(child: InkWell(
      borderRadius: BorderRadius.circular(16),
      onTap: () {
        if (label == 'Seat Sharing' && selectedPickup != null && selectedDrop != null && !_seatSharingEligible) {
          _notice('Please select a different service. Seat Sharing is available only for Airport and Outstation trips.', error: true);
          return;
        }
        setState(() {
          service = label;
          if (label != 'Cab') rentalPackage = false;
        });
      },
      child: AnimatedContainer(
        duration: const Duration(milliseconds: 180),
        padding: const EdgeInsets.symmetric(vertical: 12, horizontal: 4),
        constraints: const BoxConstraints(minHeight: 78),
        decoration: BoxDecoration(
          gradient: LinearGradient(
            begin: Alignment.topCenter,
            end: Alignment.bottomCenter,
            colors: active
                ? [const Color(0xFFFFF4E6), const Color(0xFFFFDDBB)]
                : [Colors.white, const Color(0xFFFFF8EF)],
          ),
          borderRadius: BorderRadius.circular(16),
          border: Border.all(color: active ? qorzOrange : const Color(0xFFE8DCCF), width: active ? 1.7 : 1),
          boxShadow: [
            BoxShadow(color: active ? qorzOrange.withValues(alpha: .16) : const Color(0x12000000), blurRadius: active ? 16 : 9, offset: const Offset(0, 6)),
            const BoxShadow(color: Colors.white, blurRadius: 2, offset: Offset(-1, -1)),
          ],
        ),
        child: Column(children: [
          Icon(icon, color: active ? qorzOrange : const Color(0xFF786F66), size: 23),
          const SizedBox(height: 5),
          Text(label, style: TextStyle(fontSize: 11, fontWeight: FontWeight.w800, color: active ? qorzOrange : qorzInk)),
        ]),
      ),
    ));
  }

  Widget _locationField(String label, IconData icon, TextEditingController controller, bool isPickup) {
    final suggestions = isPickup ? pickupSuggestions : dropSuggestions;
    final focusNode = isPickup ? _pickupFocus : _dropFocus;
    final focused = isPickup ? _pickupFocused : _dropFocused;
    final showInitialActions = focused && controller.text.trim().isEmpty;
    return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
      TextField(
        controller: controller,
        focusNode: focusNode,
        textInputAction: TextInputAction.next,
        onTap: () => setState(() {
          if (isPickup) _pickupFocused = true;
          else _dropFocused = true;
        }),
        onChanged: (value) {
          setState(() {
            if (isPickup) {
              selectedPickup = null; _pickupSearchTimer?.cancel();
              if (value.trim().length < 2) pickupSuggestions = [];
              else _pickupSearchTimer = Timer(const Duration(milliseconds: 300), () => _searchPlaces(value, true));
            } else {
              selectedDrop = null; _dropSearchTimer?.cancel();
              if (value.trim().length < 2) dropSuggestions = [];
              else _dropSearchTimer = Timer(const Duration(milliseconds: 300), () => _searchPlaces(value, false));
            }
            routeKm = null;
            routeMinutes = null;
            routeLoading = false;
            routePoints = [];
          });
        },
        decoration: InputDecoration(
          labelText: label, prefixIcon: Icon(icon, color: qorzOrange, size: 20),
          filled: true, fillColor: Colors.white,
          border: OutlineInputBorder(borderRadius: BorderRadius.circular(15), borderSide: const BorderSide(color: Color(0xFFECE2D7))),
          enabledBorder: OutlineInputBorder(borderRadius: BorderRadius.circular(15), borderSide: const BorderSide(color: Color(0xFFECE2D7))),
          focusedBorder: OutlineInputBorder(borderRadius: BorderRadius.circular(15), borderSide: const BorderSide(color: qorzOrange, width: 1.5)),
        ),
      ),
      if (showInitialActions) Container(
        margin: const EdgeInsets.only(top: 5), padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 5),
        decoration: BoxDecoration(color: Colors.white, borderRadius: BorderRadius.circular(14),
          border: Border.all(color: const Color(0xFFECE2D7)),
          boxShadow: const [BoxShadow(color: Color(0x10000000), blurRadius: 7, offset: Offset(0, 3))]),
        child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          if (savedLocations.isNotEmpty) ...[
            const Padding(padding: EdgeInsets.fromLTRB(5, 4, 5, 2), child: Text('SAVED LOCATIONS', style: TextStyle(fontSize: 9, letterSpacing: .8, fontWeight: FontWeight.w900, color: Color(0xFF8B8178)))),
            ...savedLocations.take(4).map((row) {
              final place = row['place'] is Map ? Map<String, dynamic>.from(row['place'] as Map) : <String, dynamic>{};
              final label = (place['label'] ?? row['label'] ?? place['name'] ?? '').toString();
              if (label.isEmpty) return const SizedBox.shrink();
              return ListTile(dense: true, visualDensity: VisualDensity.compact, contentPadding: const EdgeInsets.symmetric(horizontal: 4),
                leading: const Icon(Icons.bookmark_rounded, color: qorzOrange, size: 18),
                title: Text(label, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w700)),
                onTap: () {
                  final chosen = {...place, 'label': label}; controller.text = label;
                  setState(() {
                    if (isPickup) { selectedPickup = chosen; pickupSuggestions = []; }
                    else { selectedDrop = chosen; dropSuggestions = []; }
                    routeKm = null; routeMinutes = null; routePoints = [];
                  });
                  focusNode.unfocus(); _calculateRoadRoute();
                });
            }),
          ],
          ListTile(dense: true, visualDensity: VisualDensity.compact, contentPadding: const EdgeInsets.symmetric(horizontal: 4),
            leading: const Icon(Icons.my_location_rounded, color: qorzOrange, size: 18),
            title: Text(locationBusy ? 'Getting current location…' : 'Use current location', style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w800)),
            onTap: locationBusy ? null : () => _useCurrentLocation(isPickup)),
          ListTile(dense: true, visualDensity: VisualDensity.compact, contentPadding: const EdgeInsets.symmetric(horizontal: 4),
            leading: const Icon(Icons.map_outlined, color: qorzOrange, size: 18),
            title: const Text('Choose on map', style: TextStyle(fontSize: 11, fontWeight: FontWeight.w800)),
            onTap: () => _chooseMapPin(isPickup)),
        ]),
      ),
      if (suggestions.isNotEmpty) Container(
        margin: const EdgeInsets.only(top: 5), constraints: const BoxConstraints(maxHeight: 180),
        decoration: BoxDecoration(color: Colors.white, borderRadius: BorderRadius.circular(14), border: Border.all(color: const Color(0xFFECE2D7))),
        child: ListView.separated(
          shrinkWrap: true, padding: EdgeInsets.zero, itemCount: suggestions.length,
          separatorBuilder: (_, __) => const Divider(height: 1),
          itemBuilder: (context, index) {
            final place = suggestions[index];
            return ListTile(
              dense: true, leading: const Icon(Icons.location_on_outlined, color: qorzOrange, size: 19),
              title: Text(place['label'] as String, maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w600)),
              onTap: () {
                controller.text = place['label'] as String;
                setState(() {
                  if (isPickup) { selectedPickup = place; pickupSuggestions = []; }
                  else { selectedDrop = place; dropSuggestions = []; }
                });
                focusNode.unfocus();
                _calculateRoadRoute();
              },
            );
          },
        ),
      ),
    ]);
  }

  Future<void> _searchPlaces(String query, bool isPickup) async {
    try {
      final uri = Uri.https('photon.komoot.io', '/api/', {'q': query.trim(), 'limit': '8', 'lang': 'en'});
      final response = await http.get(uri, headers: {'Accept': 'application/json', 'User-Agent': 'QORZ-Customer-App/1.0'}).timeout(const Duration(seconds: 12));
      if (response.statusCode != 200) return;
      final features = (jsonDecode(response.body) as Map<String, dynamic>)['features'] as List<dynamic>? ?? [];
      final places = <Map<String, dynamic>>[];
      for (final feature in features) {
        if (feature is! Map) continue;
        final properties = Map<String, dynamic>.from(feature['properties'] as Map? ?? {});
        final country = (properties['country'] ?? '').toString();
        if (country.isNotEmpty && country.toLowerCase() != 'india') continue;
        final coordinates = (feature['geometry'] as Map?)?['coordinates'] as List<dynamic>?;
        if (coordinates == null || coordinates.length < 2) continue;
        final name = (properties['name'] ?? properties['street'] ?? '').toString();
        final city = (properties['city'] ?? properties['district'] ?? properties['county'] ?? '').toString();
        final state = (properties['state'] ?? '').toString();
        final label = [name, city, state].where((v) => v.trim().isNotEmpty).toSet().join(', ');
        if (label.isEmpty) continue;
        places.add({'label': label, 'lat': (coordinates[1] as num).toDouble(), 'lon': (coordinates[0] as num).toDouble(), 'city': city, 'state': state});
      }
      if (!mounted) return;
      setState(() {
        if (isPickup && pickup.text.trim() == query.trim()) pickupSuggestions = places;
        if (!isPickup && destination.text.trim() == query.trim()) dropSuggestions = places;
      });
    } catch (_) {
      if (!mounted) return;
      setState(() { if (isPickup) pickupSuggestions = []; else dropSuggestions = []; });
    }
  }

  void _swapLocations() {
    final oldPickupText = pickup.text;
    final oldPickup = selectedPickup;
    setState(() {
      pickup.text = destination.text;
      destination.text = oldPickupText;
      selectedPickup = selectedDrop;
      selectedDrop = oldPickup;
      pickupSuggestions = [];
      dropSuggestions = [];
      routeKm = null;
      routeMinutes = null;
    });
    _calculateRoadRoute();
  }

  List<LatLng> _decodeRoute(String encoded) {
    final points = <LatLng>[]; var index = 0, lat = 0, lon = 0;
    while (index < encoded.length) {
      var result = 0, shift = 0, byte = 0;
      do { byte = encoded.codeUnitAt(index++) - 63; result |= (byte & 0x1f) << shift; shift += 5; } while (byte >= 0x20 && index < encoded.length);
      final dLat = (result & 1) != 0 ? ~(result >> 1) : (result >> 1); lat += dLat;
      result = 0; shift = 0;
      do { byte = encoded.codeUnitAt(index++) - 63; result |= (byte & 0x1f) << shift; shift += 5; } while (byte >= 0x20 && index < encoded.length);
      final dLon = (result & 1) != 0 ? ~(result >> 1) : (result >> 1); lon += dLon;
      points.add(LatLng(lat / 1e5, lon / 1e5));
    }
    return points;
  }

  Future<void> _showRouteMap() async {
    if (routePoints.isEmpty) return;
    final bounds = LatLngBounds.fromPoints(routePoints);
    final controller = MapController();
    await showModalBottomSheet<void>(context: context, isScrollControlled: true, backgroundColor: Colors.white, builder: (ctx) => SizedBox(height: MediaQuery.of(ctx).size.height * .78, child: Column(children: [
      Padding(padding: const EdgeInsets.all(14), child: Text('${routeKm?.toStringAsFixed(1)} km • ${routeMinutes?.round()} min', style: const TextStyle(fontWeight: FontWeight.w900, fontSize: 16))),
      Expanded(child: FlutterMap(mapController: controller, options: MapOptions(initialCameraFit: CameraFit.bounds(bounds: bounds, padding: const EdgeInsets.all(35)), initialZoom: 12), children: [
        TileLayer(urlTemplate: 'https://tile.openstreetmap.org/{z}/{x}/{y}.png', userAgentPackageName: 'in.qorz.customer'),
        PolylineLayer(polylines: [Polyline(points: routePoints, strokeWidth: 5, color: qorzOrange)]),
        MarkerLayer(markers: [Marker(point: routePoints.first, width: 34, height: 34, child: const Icon(Icons.trip_origin, color: Colors.green, size: 28)), Marker(point: routePoints.last, width: 34, height: 34, child: const Icon(Icons.location_pin, color: qorzRed, size: 34))]),
      ])),
      SafeArea(child: TextButton(onPressed: () => Navigator.pop(ctx), child: const Text('CLOSE'))),
    ])));
  }
  Future<void> _calculateRoadRoute() async {
    final from = selectedPickup; final to = selectedDrop;
    if (from == null || to == null) { if (mounted) setState(() { routeKm = null; routeMinutes = null; routePoints = []; routeLoading = false; }); return; }
    if ((from['lat'] as num?) == null || (from['lon'] as num?) == null || (to['lat'] as num?) == null || (to['lon'] as num?) == null) return;
    final requestId = ++_routeRequestId;
    setState(() { routeLoading = true; routeKm = null; routeMinutes = null; routePoints = []; });
    try {
      final coordinates = '${from['lon']},${from['lat']};${to['lon']},${to['lat']}';
      final uri = Uri.https('router.project-osrm.org', '/route/v1/driving/$coordinates', {'overview': 'full', 'geometries': 'polyline', 'steps': 'false'});
      final response = await http.get(uri).timeout(const Duration(seconds: 15));
      if (response.statusCode != 200) throw Exception('Route service unavailable');
      final body = jsonDecode(response.body) as Map<String, dynamic>;
      final routes = body['routes'] as List<dynamic>? ?? [];
      if (routes.isEmpty) throw Exception('No road route found');
      final route = routes.first as Map<String, dynamic>;
      if (!mounted || requestId != _routeRequestId || !identical(from, selectedPickup) || !identical(to, selectedDrop)) return;
      setState(() { routeKm = (route['distance'] as num).toDouble() / 1000; routeMinutes = (route['duration'] as num).toDouble() / 60; routePoints = _decodeRoute(route['geometry']?.toString() ?? ''); driverTripArea = _isCityTrip(from, to) ? 'city' : 'outstation'; });
    } catch (_) {
      if (mounted && requestId == _routeRequestId) _notice('Could not calculate the road route. Please try again.', error: true);
    } finally {
      if (mounted && requestId == _routeRequestId) setState(() => routeLoading = false);
    }
  }}
).hasMatch(mail)) {
                  refresh(() => validation = 'Enter a valid email address or leave it blank.');
                  return;
                }
                refresh(() { saving = true; validation = null; });
                try {
                  final p = await data.saveProfile(
                    name: name.text.trim(), gender: gender,
                    dateOfBirth: '${dob!.year.toString().padLeft(4, '0')}-${dob!.month.toString().padLeft(2, '0')}-${dob!.day.toString().padLeft(2, '0')}',
                    email: mail.isEmpty ? null : mail,
                  );
                  if (mounted) {
                    setState(() => profileGender = p.gender.toLowerCase());
                    Navigator.pop(ctx, true);
                    _notice('Profile saved successfully.');
                  }
                } catch (e) {
                  refresh(() { saving = false; validation = e.toString().replaceFirst('Exception: ', ''); });
                }
              },
              child: saving
                  ? const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2, color: Colors.white))
                  : const Text('CONFIRM'),
            ),
          ],
        );
      }),
    );
    name.dispose();
    email.dispose();
    if (saved == false && mounted) _notice('You can complete your profile anytime from Profile.');
  }

  Future<void> _loadSavedLocations() async {
    try {
      final rows = await data.loadSavedLocations();
      if (mounted) setState(() => savedLocations = rows);
    } catch (_) {
      // Saved locations are optional; booking remains available without them.
    }
  }

  Future<Map<String, dynamic>> _reverseGeocode(double lat, double lon) async {
    final uri = Uri.https('photon.komoot.io', '/reverse', {'lat': '$lat', 'lon': '$lon', 'lang': 'en'});
    final response = await http.get(uri, headers: {'User-Agent': 'QORZ-Customer-App/1.0'}).timeout(const Duration(seconds: 15));
    if (response.statusCode != 200) throw Exception('Could not resolve this location.');
    final features = (jsonDecode(response.body) as Map<String, dynamic>)['features'] as List<dynamic>? ?? [];
    if (features.isEmpty) throw Exception('No address found for this location.');
    final props = Map<String, dynamic>.from((features.first as Map)['properties'] as Map? ?? {});
    final name = [props['name'], props['street'], props['city'] ?? props['district'], props['state']].where((v) => v != null && v.toString().trim().isNotEmpty).map((v) => v.toString()).toSet().join(', ');
    return {'label': name.isEmpty ? 'Selected location' : name, 'lat': lat, 'lon': lon, 'city': props['city'] ?? props['district'] ?? '', 'state': props['state'] ?? ''};
  }

  Future<void> _useCurrentLocation(bool isPickup) async {
    if (locationBusy) return;
    setState(() => locationBusy = true);
    try {
      var permission = await Geolocator.checkPermission();
      if (permission == LocationPermission.denied) permission = await Geolocator.requestPermission();
      if (permission == LocationPermission.denied || permission == LocationPermission.deniedForever) throw Exception('Allow location permission to use your current location.');
      if (!await Geolocator.isLocationServiceEnabled()) throw Exception('Turn on device location and try again.');
      final pos = await Geolocator.getCurrentPosition(locationSettings: const LocationSettings(accuracy: LocationAccuracy.high, timeLimit: Duration(seconds: 20)));
      final place = await _reverseGeocode(pos.latitude, pos.longitude);
      if (!mounted) return;
      setState(() {
        if (isPickup) { pickup.text = place['label']; selectedPickup = place; pickupSuggestions = []; }
        else { destination.text = place['label']; selectedDrop = place; dropSuggestions = []; }
        routeKm = null; routeMinutes = null;
      });
      (isPickup ? _pickupFocus : _dropFocus).unfocus();
      await _calculateRoadRoute();
    } catch (e) { if (mounted) _notice(e.toString().replaceFirst('Exception: ', ''), error: true); }
    finally { if (mounted) setState(() => locationBusy = false); }
  }

  Future<void> _chooseMapPin(bool isPickup) async {
    final current = isPickup ? selectedPickup : selectedDrop;
    LatLng point = current == null ? const LatLng(12.9716, 77.5946) : LatLng((current['lat'] as num).toDouble(), (current['lon'] as num).toDouble());
    final controller = MapController();
    final chosen = await showModalBottomSheet<LatLng>(context: context, isScrollControlled: true, backgroundColor: Colors.white, builder: (ctx) => SizedBox(height: MediaQuery.of(ctx).size.height * .78, child: Column(children: [
      const Padding(padding: EdgeInsets.all(12), child: Text('Tap the map to pin your location', style: TextStyle(fontWeight: FontWeight.w800))),
      Expanded(child: StatefulBuilder(builder: (ctx, refresh) => FlutterMap(mapController: controller, options: MapOptions(initialCenter: point, initialZoom: 13, onTap: (tap, pos) { point = pos; refresh(() {}); }), children: [
        TileLayer(urlTemplate: 'https://tile.openstreetmap.org/{z}/{x}/{y}.png', userAgentPackageName: 'in.qorz.customer'),
        MarkerLayer(markers: [Marker(point: point, width: 42, height: 42, child: const Icon(Icons.location_pin, color: qorzRed, size: 40))]),
      ]))),
      SafeArea(child: Padding(padding: const EdgeInsets.all(12), child: SizedBox(width: double.infinity, child: FilledButton(onPressed: () => Navigator.pop(ctx, point), child: const Text('USE THIS LOCATION'))))),
    ])));
    if (chosen == null || !mounted) return;
    try {
      final place = await _reverseGeocode(chosen.latitude, chosen.longitude);
      setState(() {
        if (isPickup) { pickup.text = place['label']; selectedPickup = place; }
        else { destination.text = place['label']; selectedDrop = place; }
        routeKm = null; routeMinutes = null;
      });
      (isPickup ? _pickupFocus : _dropFocus).unfocus();
      await _calculateRoadRoute();
    } catch (e) { _notice(e.toString().replaceFirst('Exception: ', ''), error: true); }
  }
  Future<void> _loadProfileAvatar() async {
    try {
      final profile = await data.loadProfile();
      if (mounted) setState(() => profileGender = profile.gender.toLowerCase());
    } catch (_) {
      // Keep the neutral fallback icon when profile data is not available.
    }
  }

  Widget _profileAvatarImage() {
    final url = profileGender == 'male'
        ? 'https://raw.githubusercontent.com/qorz-india/Qorz/native-android-customer/public/qorz-assets/man_profile_icon.png'
        : profileGender == 'female'
            ? 'https://raw.githubusercontent.com/qorz-india/Qorz/native-android-customer/public/qorz-assets/woman_profile_icon.png'
            : null;
    if (url == null) return const Icon(Icons.person_rounded, size: 21, color: qorzInk);
    return ClipOval(
      child: Image.network(url, width: 27, height: 27, fit: BoxFit.contain,
        errorBuilder: (_, __, ___) => const Icon(Icons.person_rounded, size: 21, color: qorzInk)),
    );
  }
  Future<void> _loadBookings() async {
    final previous = List<CustomerBooking>.from(bookings);
    if (mounted) setState(() { tripsBusy = true; tripsError = null; });
    try {
      final rows = await data.loadMyBookings();
      if (!mounted) return;
      setState(() => bookings = rows);
      if (previous.isNotEmpty) {
        for (final row in rows) {
          final status = row.status.toLowerCase();
          final isAssigned = ['accepted', 'assigned', 'driver_assigned', 'driver_arrived', 'in_progress'].contains(status);
          final wasAssigned = previous.any((old) => old.id == row.id && ['accepted', 'assigned', 'driver_assigned', 'driver_arrived', 'in_progress'].contains(old.status.toLowerCase()));
          if (row.details['booking_mode'] == 'advance' && isAssigned && !wasAssigned && _shownAdvanceAssignmentBookings.add(row.id)) {
            Future<void>.microtask(() { if (mounted) _showBookingDetails(row); });
          }
        }
      }
    } catch (e) {
      if (mounted) setState(() => tripsError = e.toString().replaceFirst('Exception: ', ''));
    } finally {
      if (mounted) setState(() => tripsBusy = false);
    }
  }
  bool _isCityTrip(Map<String, dynamic> from, Map<String, dynamic> to) {
    final pLat=(from['lat'] as num?)?.toDouble(), pLon=(from['lon'] as num?)?.toDouble();
    final dLat=(to['lat'] as num?)?.toDouble(), dLon=(to['lon'] as num?)?.toDouble();
    if(pLat==null||pLon==null||dLat==null||dLon==null) return false;
    String norm(dynamic v)=>v.toString().trim().toLowerCase().replaceAll(RegExp(r'[^a-z0-9 ]'),' ').replaceAll(RegExp(r'\s+'),' ');
    final pState=norm(from['state']), dState=norm(to['state']);
    if(pState.isNotEmpty&&dState.isNotEmpty&&pState!=dState) return false;
    String city(dynamic v) { final x=norm(v); return {'bangalore':'bengaluru','bengaluru urban':'bengaluru','bangalore urban':'bengaluru'}[x]??x; }
    final pCity=city(from['city']), dCity=city(to['city']);
    final bengaluru=pLat>=12.70&&pLat<=13.30&&pLon>=77.25&&pLon<=77.95&&dLat>=12.70&&dLat<=13.30&&dLon>=77.25&&dLon<=77.95;
    if(bengaluru||(pCity=='bengaluru'&&dCity=='bengaluru')) return true;
    if(pCity.isNotEmpty&&dCity.isNotEmpty&&pCity!=dCity) return false;
    const rad=0.017453292519943295;
    final a=(dLat-pLat)*rad, b=(dLon-pLon)*rad;
    final sinLat=math.sin(a/2), sinLon=math.sin(b/2);
    final hav=sinLat*sinLat+math.cos(pLat*rad)*math.cos(dLat*rad)*sinLon*sinLon;
    final straight=6371*2*math.atan2(math.sqrt(hav),math.sqrt(1-hav));
    return straight<=35;
  }

  double _estimateFare({required bool cityTrip, required double km, required int hour}) {
    if (service == 'Driver') {
      final days = driverTripArea == 'outstation' && driverStartDate != null && driverEndDate != null
          ? driverEndDate!.difference(DateTime(driverStartDate!.year, driverStartDate!.month, driverStartDate!.day)).inDays + 1
          : 1;
      return driverTripArea == 'city' ? 299.0 : 1300.0 * days;
    }
    if (rentalPackage) {
      return BookingFareCalculator.rentalFare(
        vehicle: selectedVehicle, distanceKm: km, cityTrip: cityTrip,
        packageIndex: rentalPackageIndex,
        days: rentalDays,
      );
    }
    return BookingFareCalculator.cabFare(
      vehicle: selectedVehicle, distanceKm: km, cityTrip: cityTrip,
      ac: acPreference == 'AC', pickupHour: hour,
    );
  }

  double _fareForVehicle(String vehicle) {
    if (routeKm == null || selectedPickup == null || selectedDrop == null) return 0;
    final city = _isCityTrip(selectedPickup!, selectedDrop!);
    final hour = bookingMode == 'advance' && scheduledAt != null ? scheduledAt!.hour : DateTime.now().hour;
    if (rentalPackage) {
      return BookingFareCalculator.rentalFare(
        vehicle: vehicle, distanceKm: routeKm!, cityTrip: city,
        packageIndex: rentalPackageIndex,
        days: rentalDays,
      );
    }
    return BookingFareCalculator.cabFare(
      vehicle: vehicle, distanceKm: routeKm!, cityTrip: city,
      ac: acPreference == 'AC', pickupHour: hour,
    );
  }

  bool _isAirportRoute(Map<String, dynamic> from, Map<String, dynamic> to) {
    final value = [from['label'], from['name'], to['label'], to['name']]
        .whereType<Object>().join(' ').toLowerCase();
    return value.contains('airport') || value.contains('ವಿಮಾನ ನಿಲ್ದಾಣ') ||
        value.contains('kempegowda international');
  }

  String? _seatShareRouteKind() {
    if (selectedPickup == null || selectedDrop == null) return null;
    if (_isAirportRoute(selectedPickup!, selectedDrop!)) return 'city_airport';
    if (_isCityTrip(selectedPickup!, selectedDrop!)) return null;
    return 'outstation';
  }

  bool get _seatSharingEligible => _seatShareRouteKind() != null;

  Future<void> _selectSeatShareDate() async {
    final now = DateTime.now();
    final current = seatShareDepartureAt ?? now.add(const Duration(hours: 1));
    final date = await showDatePicker(
      context: context,
      initialDate: DateTime(current.year, current.month, current.day),
      firstDate: DateTime(now.year, now.month, now.day),
      lastDate: DateTime(now.year + 1, now.month, now.day),
    );
    if (date == null || !mounted) return;
    final next = DateTime(date.year, date.month, date.day, current.hour, current.minute);
    if (!next.isAfter(DateTime.now())) {
      _notice('Choose a future departure date.', error: true);
      return;
    }
    setState(() => seatShareDepartureAt = next);
  }

  Future<void> _selectSeatShareTime() async {
    final current = seatShareDepartureAt ?? DateTime.now().add(const Duration(hours: 1));
    final time = await showTimePicker(
      context: context,
      initialTime: TimeOfDay.fromDateTime(current),
    );
    if (time == null || !mounted) return;
    final next = DateTime(current.year, current.month, current.day, time.hour, time.minute);
    if (!next.isAfter(DateTime.now())) {
      _notice('Choose a future departure time.', error: true);
      return;
    }
    setState(() => seatShareDepartureAt = next);
  }

  Widget _seatShareScheduleTile({
    required IconData icon,
    required String title,
    required String value,
    required VoidCallback onTap,
  }) => Expanded(
    child: Material(
      color: Colors.white,
      borderRadius: BorderRadius.circular(15),
      child: InkWell(
        borderRadius: BorderRadius.circular(15),
        onTap: onTap,
        child: Container(
          height: 62,
          padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 8),
          decoration: BoxDecoration(
            borderRadius: BorderRadius.circular(15),
            border: Border.all(color: const Color(0xFFE9DCCF)),
            boxShadow: const [
              BoxShadow(color: Color(0x10000000), blurRadius: 8, offset: Offset(0, 3)),
              BoxShadow(color: Colors.white, blurRadius: 2, offset: Offset(-1, -1)),
            ],
          ),
          child: Row(children: [
            Icon(icon, color: qorzOrange, size: 21),
            const SizedBox(width: 8),
            Expanded(child: Column(
              mainAxisAlignment: MainAxisAlignment.center,
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(title.toUpperCase(), maxLines: 1, overflow: TextOverflow.ellipsis,
                  style: const TextStyle(fontSize: 9, letterSpacing: .6, fontWeight: FontWeight.w900, color: Color(0xFF8B8178))),
                const SizedBox(height: 3),
                Text(value, maxLines: 1, overflow: TextOverflow.ellipsis,
                  style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w900, color: qorzInk)),
              ],
            )),
          ]),
        ),
      ),
    ),
  );

  Widget _seatShareOptions() {
    final current = seatShareDepartureAt;
    final dateLabel = current == null ? 'Choose date' : _dateOnly(current);
    final timeLabel = current == null ? 'Choose time' : TimeOfDay.fromDateTime(current).format(context);
    return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
      const SizedBox(height: 12),
      Row(children: [
        _seatShareScheduleTile(
          icon: Icons.calendar_month_rounded,
          title: 'Departure date',
          value: dateLabel,
          onTap: _selectSeatShareDate,
        ),
        const SizedBox(width: 9),
        _seatShareScheduleTile(
          icon: Icons.access_time_rounded,
          title: 'Departure time',
          value: timeLabel,
          onTap: _selectSeatShareTime,
        ),
      ]),
      const SizedBox(height: 10),
      Container(
        height: 58,
        padding: const EdgeInsets.symmetric(horizontal: 14),
        decoration: BoxDecoration(
          gradient: const LinearGradient(begin: Alignment.topLeft, end: Alignment.bottomRight,
            colors: [Color(0xFFFFF8EF), Color(0xFFFFE7D0)]),
          borderRadius: BorderRadius.circular(16),
          border: Border.all(color: const Color(0xFFFFD4AE)),
          boxShadow: const [BoxShadow(color: Color(0x10000000), blurRadius: 8, offset: Offset(0, 3))],
        ),
        child: Row(children: [
          const Expanded(child: Text('SEATS REQUIRED', style: TextStyle(fontSize: 11, letterSpacing: .7, fontWeight: FontWeight.w900, color: qorzInk))),
          _seatCountControl(Icons.remove_rounded, seatShareSeats > 1 ? () => setState(() => seatShareSeats--) : null),
          SizedBox(width: 42, child: Center(child: Text('$seatShareSeats', style: const TextStyle(fontSize: 20, fontWeight: FontWeight.w900, color: qorzOrange)))),
          _seatCountControl(Icons.add_rounded, seatShareSeats < 7 ? () => setState(() => seatShareSeats++) : null),
        ]),
      ),
    ]);
  }

  Widget _seatCountControl(IconData icon, VoidCallback? onTap) => Material(
    color: onTap == null ? const Color(0xFFF0E8DF) : qorzOrange,
    borderRadius: BorderRadius.circular(12),
    child: InkWell(
      borderRadius: BorderRadius.circular(12),
      onTap: onTap,
      child: SizedBox(width: 36, height: 36, child: Icon(icon, size: 19,
        color: onTap == null ? const Color(0xFFB5A99D) : Colors.white)),
    ),
  );

  String _vehicleAsset(String vehicle) {
    switch (vehicle) {
      case 'Hatchback': return 'assets/vehicles/hatchback.png';
      case 'Ertiga': return 'assets/vehicles/ertiga.png';
      case 'Crysta': return 'assets/vehicles/innova.png';
      default: return 'assets/vehicles/sedan.png';
    }
  }

  Widget _choicePill(String label, bool active, VoidCallback onTap) {
    return Expanded(child: Material(
      color: Colors.transparent,
      child: InkWell(
        borderRadius: BorderRadius.circular(14),
        onTap: onTap,
        child: AnimatedContainer(
          duration: const Duration(milliseconds: 200),
          curve: Curves.easeOutCubic,
          height: 48,
          padding: const EdgeInsets.symmetric(horizontal: 6),
          decoration: BoxDecoration(
            gradient: active
                ? const LinearGradient(begin: Alignment.topLeft, end: Alignment.bottomRight,
                    colors: [Color(0xFFFFA43D), Color(0xFFF36B16)])
                : const LinearGradient(begin: Alignment.topLeft, end: Alignment.bottomRight,
                    colors: [Colors.white, Color(0xFFFFF8F0)]),
            borderRadius: BorderRadius.circular(14),
            border: Border.all(color: active ? qorzOrange : const Color(0xFFE8DCCF), width: active ? 1.5 : 1),
            boxShadow: active
                ? [BoxShadow(color: qorzOrange.withValues(alpha: .24), blurRadius: 12, offset: const Offset(0, 4)),
                   const BoxShadow(color: Color(0x22FFFFFF), blurRadius: 2, offset: Offset(-1, -1))]
                : const [BoxShadow(color: Color(0x10000000), blurRadius: 6, offset: Offset(0, 3))],
          ),
          child: Center(child: Text(label, maxLines: 1, overflow: TextOverflow.ellipsis,
            textAlign: TextAlign.center,
            style: TextStyle(color: active ? Colors.white : qorzInk, fontWeight: FontWeight.w900, fontSize: 11))),
        ),
      ),
    ));
  }

  Widget _routePreviewCard() {
    if (routePoints.isEmpty || routeKm == null || routeMinutes == null) return const SizedBox.shrink();
    final bounds = LatLngBounds.fromPoints(routePoints);
    return Container(
      margin: const EdgeInsets.only(top: 12),
      padding: const EdgeInsets.all(10),
      decoration: BoxDecoration(color: const Color(0xFFFFFCF8), borderRadius: BorderRadius.circular(20), border: Border.all(color: const Color(0xFFFFD9B8)), boxShadow: [BoxShadow(color: qorzOrange.withValues(alpha: .10), blurRadius: 16, offset: const Offset(0, 6))]),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        ClipRRect(
          borderRadius: BorderRadius.circular(14),
          child: SizedBox(height: 122, child: FlutterMap(
            options: MapOptions(initialCameraFit: CameraFit.bounds(bounds: bounds, padding: const EdgeInsets.all(28)), initialZoom: 12, interactionOptions: const InteractionOptions(flags: InteractiveFlag.none)),
            children: [
              TileLayer(urlTemplate: 'https://tile.openstreetmap.org/{z}/{x}/{y}.png', userAgentPackageName: 'in.qorz.customer'),
              PolylineLayer(polylines: [Polyline(points: routePoints, strokeWidth: 5, color: qorzOrange)]),
              MarkerLayer(markers: [
                Marker(point: routePoints.first, width: 30, height: 30, child: const Icon(Icons.trip_origin, color: Color(0xFF23834A), size: 25)),
                Marker(point: routePoints.last, width: 34, height: 34, child: const Icon(Icons.location_pin, color: qorzRed, size: 32)),
              ]),
            ],
          )),
        ),
        const SizedBox(height: 10),
        Row(children: [
          const Icon(Icons.route_rounded, color: qorzOrange, size: 18),
          const SizedBox(width: 7),
          Expanded(child: Text(routeKm!.toStringAsFixed(1) + ' km road distance', style: const TextStyle(fontWeight: FontWeight.w900, color: qorzInk))),
          const Icon(Icons.schedule_rounded, color: qorzOrange, size: 17),
          const SizedBox(width: 5),
          Text(routeMinutes!.round().toString() + ' min', style: const TextStyle(fontWeight: FontWeight.w900, color: qorzInk)),
        ]),
        Align(alignment: Alignment.centerRight, child: TextButton.icon(onPressed: _showRouteMap, icon: const Icon(Icons.open_in_full_rounded, size: 15), label: const Text('View route details'))),
      ]),
    );
  }

  Widget _vehicleSelectionList() {
    const vehicles = ['Hatchback', 'Sedan', 'Ertiga', 'Crysta'];
    final city = selectedPickup != null && selectedDrop != null && _isCityTrip(selectedPickup!, selectedDrop!);
    final airport = selectedPickup != null && selectedDrop != null && _isAirportRoute(selectedPickup!, selectedDrop!);
    final routeLabel = airport ? (city ? 'AIRPORT • CITY RATE' : 'AIRPORT • OUTSTATION RATE') : city ? 'CITY FARE' : 'OUTSTATION FARE';
    return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
      const SizedBox(height: 14),
      Row(children: [
        const Expanded(child: Text('Choose your cab', style: TextStyle(fontSize: 16, fontWeight: FontWeight.w900, color: qorzInk))),
        Text(routeLabel, style: const TextStyle(fontSize: 9, letterSpacing: .8, fontWeight: FontWeight.w900, color: qorzOrange)),
      ]),
      const SizedBox(height: 5),
      ...vehicles.map((vehicle) {
        final active = selectedVehicle == vehicle;
        final fare = _fareForVehicle(vehicle);
        final subtitle = vehicle == 'Hatchback' ? 'Compact • 4 seats' : vehicle == 'Sedan' ? 'Comfort • 4 seats' : vehicle == 'Ertiga' ? 'Family • 6 seats' : 'Premium • 6 seats';
        return GestureDetector(
          onTap: () => setState(() => selectedVehicle = vehicle),
          child: AnimatedContainer(
            duration: const Duration(milliseconds: 220),
            margin: const EdgeInsets.only(bottom: 5),
            padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
            decoration: BoxDecoration(color: active ? const Color(0xFFFFF0E2) : Colors.white, borderRadius: BorderRadius.circular(15), border: Border.all(color: active ? qorzOrange : const Color(0xFFEDE1D5), width: active ? 1.7 : 1), boxShadow: active ? [BoxShadow(color: qorzOrange.withValues(alpha: .15), blurRadius: 12, offset: const Offset(0, 4))] : const []),
            child: Row(children: [
              SizedBox(width: 88, height: 42, child: Image.asset(_vehicleAsset(vehicle), fit: BoxFit.contain, errorBuilder: (_, __, ___) => const Icon(Icons.local_taxi_rounded, size: 38, color: qorzOrange))),
              const SizedBox(width: 9),
              Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Text(BookingFareCalculator.displayName(vehicle), style: const TextStyle(fontWeight: FontWeight.w900, color: qorzInk, fontSize: 13)),
                Text(subtitle, style: const TextStyle(fontSize: 10, color: Color(0xFF786F66))),
              ])),
              Column(crossAxisAlignment: CrossAxisAlignment.end, children: [
                Text(fare > 0 ? '₹' + fare.round().toString() : '—', style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w900, color: qorzOrange)),
                Text(active ? 'SELECTED' : 'SELECT', style: TextStyle(fontSize: 8, letterSpacing: .8, fontWeight: FontWeight.w900, color: active ? qorzOrange : const Color(0xFF8B8178))),
              ]),
              const SizedBox(width: 4),
              Icon(active ? Icons.radio_button_checked : Icons.radio_button_off, color: active ? qorzOrange : const Color(0xFFB9AA9C), size: 19),
            ]),
          ),
        );
      }),
    ]);
  }

  Widget _outstationRentalDaysSelector() {
    return Padding(
      padding: const EdgeInsets.only(top: 8),
      child: Row(children: [
        const Expanded(child: Text('OUTSTATION RENTAL DAYS', style: TextStyle(fontSize: 10, fontWeight: FontWeight.w900, letterSpacing: .7, color: Color(0xFF786F66)))),
        IconButton(onPressed: rentalDays > 1 ? () => setState(() => rentalDays--) : null, icon: const Icon(Icons.remove_circle_outline, color: qorzOrange)),
        Text(rentalDays.toString(), style: const TextStyle(fontWeight: FontWeight.w900, fontSize: 16)),
        IconButton(onPressed: rentalDays < 30 ? () => setState(() => rentalDays++) : null, icon: const Icon(Icons.add_circle_outline, color: qorzOrange)),
      ]),
    );
  }

  int get _driverOutstationDays {
    if (driverStartDate == null || driverEndDate == null) return 1;
    return driverEndDate!.difference(DateTime(driverStartDate!.year, driverStartDate!.month, driverStartDate!.day)).inDays + 1;
  }

  String _dateOnly(DateTime? value) {
    if (value == null) return '';
    return value.day.toString().padLeft(2, '0') + '/' + value.month.toString().padLeft(2, '0') + '/' + value.year.toString();
  }

  Future<void> _selectDriverDate(bool isStart) async {
    final now = DateTime.now();
    final current = isStart ? driverStartDate : driverEndDate;
    final initial = current ?? (isStart ? now : (driverStartDate ?? now));
    final picked = await showDatePicker(
      context: context,
      initialDate: DateTime(initial.year, initial.month, initial.day),
      firstDate: DateTime(now.year, now.month, now.day),
      lastDate: DateTime(now.year + 2, now.month, now.day),
    );
    if (picked == null || !mounted) return;
    final date = DateTime(picked.year, picked.month, picked.day);
    if (!isStart && driverStartDate != null && date.isBefore(driverStartDate!)) {
      _notice('End date must be on or after the start date.', error: true);
      return;
    }
    setState(() {
      if (isStart) {
        driverStartDate = date;
        if (driverEndDate != null && driverEndDate!.isBefore(date)) driverEndDate = date;
      } else {
        driverEndDate = date;
      }
    });
  }

  // ignore: unused_element
  Widget _sharedBookingOptions() {
    Widget toggle(String left, String right, bool rightSelected, ValueChanged<bool> change) => Container(
      padding: const EdgeInsets.all(4),
      decoration: BoxDecoration(color: const Color(0xFFF5EDE4), borderRadius: BorderRadius.circular(17),
        boxShadow: const [BoxShadow(color: Color(0x12000000), blurRadius: 8, offset: Offset(0, 3))]),
      child: Row(children: [
        Expanded(child: _choicePill(left, !rightSelected, () => change(false))),
        const SizedBox(width: 5),
        Expanded(child: _choicePill(right, rightSelected, () => change(true))),
      ]),
    );
    final cityTrip = selectedPickup != null && selectedDrop != null && _isCityTrip(selectedPickup!, selectedDrop!);
    return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
      const SizedBox(height: 14),
      const Text('WHEN DO YOU NEED IT?', style: TextStyle(fontSize: 10, letterSpacing: .9, fontWeight: FontWeight.w900, color: Color(0xFF786F66))),
      const SizedBox(height: 7),
      toggle('INSTANT', 'ADVANCE', bookingMode == 'advance', (v) => setState(() { bookingMode = v ? 'advance' : 'instant'; if (!v) scheduledAt = null; })),
      if (bookingMode == 'advance') Padding(padding: const EdgeInsets.only(top: 8), child: OutlinedButton.icon(
        onPressed: _selectAdvanceSchedule, icon: const Icon(Icons.calendar_month_rounded, color: qorzOrange),
        label: Text(scheduledAt == null ? 'Select pickup date & time' : _dateTime(scheduledAt), style: const TextStyle(color: qorzInk, fontWeight: FontWeight.w800)))),
      if (service != 'Seat Sharing') ...[
        const SizedBox(height: 12),
        const Text('TRAVEL PREFERENCE', style: TextStyle(fontSize: 10, letterSpacing: .9, fontWeight: FontWeight.w900, color: Color(0xFF786F66))),
        const SizedBox(height: 7),
        toggle('NON-AC', 'AC', acPreference == 'AC', (v) => setState(() => acPreference = v ? 'AC' : 'Non-AC')),
        const SizedBox(height: 8),
        AnimatedContainer(duration: const Duration(milliseconds: 240),
          decoration: BoxDecoration(gradient: LinearGradient(colors: rentalPackage ? [const Color(0xFFFFE3C7), const Color(0xFFFFF5E9)] : [Colors.white, const Color(0xFFFFF8F0)]),
            borderRadius: BorderRadius.circular(15), border: Border.all(color: rentalPackage ? qorzOrange : const Color(0xFFE8DCCF)),
            boxShadow: const [BoxShadow(color: Color(0x10000000), blurRadius: 7, offset: Offset(0, 3))]),
          child: SwitchListTile.adaptive(value: rentalPackage, onChanged: (v) => setState(() => rentalPackage = v),
            activeColor: qorzOrange, contentPadding: const EdgeInsets.symmetric(horizontal: 12),
            title: const Text('Rentals', style: TextStyle(fontWeight: FontWeight.w900, color: qorzInk)),
            subtitle: const Text('Hourly and package bookings', style: TextStyle(fontSize: 10, color: Color(0xFF786F66))),
            secondary: const Icon(Icons.car_rental_rounded, color: qorzOrange))),
        if (rentalPackage) Padding(padding: const EdgeInsets.only(top: 8), child: Row(children: [
          _choicePill('4 H / 40 KM', rentalPackageIndex == 0, () => setState(() => rentalPackageIndex = 0)),
          const SizedBox(width: 6), _choicePill('8 H / 80 KM', rentalPackageIndex == 1, () => setState(() => rentalPackageIndex = 1)),
          const SizedBox(width: 6), _choicePill('12 H / 120 KM', rentalPackageIndex == 2, () => setState(() => rentalPackageIndex = 2)),
        ])),
      ],
      if (service == 'Driver') ...[
        const SizedBox(height: 10),
        toggle('ONE WAY', 'ROUND TRIP', driverTripDirection == 'round_trip', (v) => setState(() => driverTripDirection = v ? 'round_trip' : 'one_way')),
        if (!cityTrip) Padding(padding: const EdgeInsets.only(top: 8), child: Row(children: [
          Expanded(child: OutlinedButton.icon(onPressed: () => _selectDriverDate(true), icon: const Icon(Icons.calendar_today_rounded, size: 16, color: qorzOrange),
            label: Text(driverStartDate == null ? 'Start date' : _dateOnly(driverStartDate), style: const TextStyle(fontSize: 11, color: qorzInk, fontWeight: FontWeight.w800)))),
          const SizedBox(width: 7),
          Expanded(child: OutlinedButton.icon(onPressed: () => _selectDriverDate(false), icon: const Icon(Icons.event_available_rounded, size: 16, color: qorzOrange),
            label: Text(driverEndDate == null ? 'End date' : _dateOnly(driverEndDate), style: const TextStyle(fontSize: 11, color: qorzInk, fontWeight: FontWeight.w800)))),
        ])),
      ],
      if (service == 'Seat Sharing') _seatShareOptions(),
    ]);
  }

  // ignore: unused_element
  Widget _driverVehicleOptions() {
    const types = ['Hatchback', 'Sedan', 'SUV', 'Luxury'];
    return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
      const SizedBox(height: 14),
      const Text('VEHICLE TYPE', style: TextStyle(fontSize: 10, letterSpacing: .8, fontWeight: FontWeight.w900, color: Color(0xFF786F66))),
      const SizedBox(height: 7),
      Row(children: types.map((type) => _choicePill(type, driverVehicleType == type, () => setState(() => driverVehicleType = type))).toList()),
      const SizedBox(height: 10),
      const Text('TRANSMISSION', style: TextStyle(fontSize: 10, letterSpacing: .8, fontWeight: FontWeight.w900, color: Color(0xFF786F66))),
      const SizedBox(height: 7),
      Row(children: [
        _choicePill('Manual', driverTransmission == 'Manual', () => setState(() => driverTransmission = 'Manual')),
        const SizedBox(width: 8),
        _choicePill('Automatic', driverTransmission == 'Automatic', () => setState(() => driverTransmission = 'Automatic')),
      ]),
      const SizedBox(height: 8),
      Text('Estimated driver fare: Rs. ' + (driverTripArea == 'city' ? 299 : 1300 * _driverOutstationDays).toStringAsFixed(0), style: const TextStyle(fontSize: 14, fontWeight: FontWeight.w900, color: qorzOrange)),
    ]);
  }

  Future<void> _selectAdvanceSchedule() async {
    final now = DateTime.now();
    final initial = scheduledAt ?? now.add(const Duration(hours: 1));
    final date = await showDatePicker(
      context: context,
      initialDate: DateTime(initial.year, initial.month, initial.day),
      firstDate: DateTime(now.year, now.month, now.day),
      lastDate: DateTime(now.year + 1, now.month, now.day),
    );
    if (date == null || !mounted) return;
    final time = await showTimePicker(context: context, initialTime: TimeOfDay.fromDateTime(initial));
    if (time == null || !mounted) return;
    final value = DateTime(date.year, date.month, date.day, time.hour, time.minute);
    if (!value.isAfter(DateTime.now())) {
      _notice('Choose a future pickup date and time.', error: true);
      return;
    }
    setState(() => scheduledAt = value);
  }

  double? _seatShareCoordinate(Map<String, dynamic> row, List<String> keys) {
    for (final key in keys) {
      final value = row[key];
      if (value is num) return value.toDouble();
      if (value is String) {
        final parsed = double.tryParse(value);
        if (parsed != null) return parsed;
      }
    }
    return null;
  }

  bool _seatShareStopMatches(Map<String, dynamic> requested, Map<String, dynamic> announced) {
    String normalize(dynamic value) => value.toString().trim().toLowerCase()
        .replaceAll(RegExp(r'[^a-z0-9 ]'), ' ').replaceAll(RegExp(r'\s+'), ' ');
    final requestedLabel = normalize(requested['label'] ?? requested['name']);
    final announcedLabel = normalize(announced['label'] ?? announced['name'] ?? announced['address']);
    if (requestedLabel.isNotEmpty && announcedLabel.isNotEmpty &&
        (requestedLabel == announcedLabel || requestedLabel.contains(announcedLabel) ||
         announcedLabel.contains(requestedLabel))) return true;
    final userLat = _seatShareCoordinate(requested, ['lat', 'latitude']);
    final userLon = _seatShareCoordinate(requested, ['lon', 'lng', 'longitude']);
    final stopLat = _seatShareCoordinate(announced, ['lat', 'latitude']);
    final stopLon = _seatShareCoordinate(announced, ['lon', 'lng', 'longitude']);
    if (userLat == null || userLon == null || stopLat == null || stopLon == null) return false;
    const rad = 0.017453292519943295;
    final dLat = (stopLat - userLat) * rad;
    final dLon = (stopLon - userLon) * rad;
    final a = math.sin(dLat / 2) * math.sin(dLat / 2) +
        math.cos(userLat * rad) * math.cos(stopLat * rad) *
        math.sin(dLon / 2) * math.sin(dLon / 2);
    final km = 6371 * 2 * math.atan2(math.sqrt(a), math.sqrt(1 - a));
    return km <= 5;
  }

  List<int>? _seatShareMatchingStopIndices(Map<String, dynamic> trip) {
    if (selectedPickup == null || selectedDrop == null) return null;
    final raw = trip['pickup_stops'];
    final stops = raw is List ? raw.whereType<Map>().map((e) => Map<String, dynamic>.from(e)).toList() : <Map<String, dynamic>>[];
    final route = <Map<String, dynamic>>[
      {'kind': 'origin', 'label': trip['pickup'], 'lat': trip['origin_lat'], 'lon': trip['origin_lng']},
      ...stops,
      {'kind': 'destination', 'label': trip['dropoff'], 'lat': trip['destination_lat'], 'lon': trip['destination_lng']},
    ];
    for (var pickupIndex = 0; pickupIndex < route.length - 1; pickupIndex++) {
      if (!_seatShareStopMatches(selectedPickup!, route[pickupIndex])) continue;
      for (var dropIndex = pickupIndex + 1; dropIndex < route.length; dropIndex++) {
        if (_seatShareStopMatches(selectedDrop!, route[dropIndex])) return [pickupIndex, dropIndex];
      }
    }
    return null;
  }

  Future<void> _findSeatSharingTrips() async {
    final requestedAt = seatShareDepartureAt;
    final routeKind = _seatShareRouteKind();
    if (requestedAt == null || routeKind == null) {
      _notice('Select an eligible Airport / Outstation route and departure date/time.', error: true);
      return;
    }
    setState(() => bookingBusy = true);
    try {
      final allTrips = await data.loadSeatShareTrips(
        departureDate: requestedAt,
        routeKind: routeKind,
        minimumSeats: seatShareSeats,
      );
      if (!mounted) return;
      final trips = allTrips.where((trip) {
        final departure = DateTime.tryParse(trip['departure_at']?.toString() ?? '')?.toLocal();
        final available = (trip['available_seats'] as num?)?.toInt() ?? 0;
        if (departure == null || !departure.isAfter(DateTime.now()) || available < seatShareSeats || (trip['route_kind'] ?? 'outstation') != routeKind) return false;
        if (_seatShareMatchingStopIndices(trip) == null) return false;
        return departure.year == requestedAt.year && departure.month == requestedAt.month && departure.day == requestedAt.day;
      }).toList()..sort((a, b) {
        final at = DateTime.parse(a['departure_at'].toString()).toLocal();
        final bt = DateTime.parse(b['departure_at'].toString()).toLocal();
        return at.difference(requestedAt).inMinutes.abs().compareTo(bt.difference(requestedAt).inMinutes.abs());
      });
      if (trips.isEmpty) {
        _notice('No Hero announcements match your selected date, route type and seat requirement.');
        return;
      }
      await showModalBottomSheet<void>(
        context: context, isScrollControlled: true, backgroundColor: Colors.transparent,
        builder: (sheetContext) => DraggableScrollableSheet(
          initialChildSize: .84, minChildSize: .55, maxChildSize: .96,
          builder: (ctx, scroll) => Container(
            decoration: const BoxDecoration(
              gradient: LinearGradient(begin: Alignment.topLeft, end: Alignment.bottomRight,
                colors: [Color(0xFFFFFCF8), Color(0xFFFFF0E2)]),
              borderRadius: BorderRadius.vertical(top: Radius.circular(28))),
            child: ListView(controller: scroll, padding: const EdgeInsets.fromLTRB(18, 22, 18, 30), children: [
              const Text('MATCHED HERO ANNOUNCEMENTS', style: TextStyle(fontSize: 18, letterSpacing: .5, fontWeight: FontWeight.w900, color: qorzInk)),
              const SizedBox(height: 5),
              Text('${_dateOnly(requestedAt)} • Preferred ${TimeOfDay.fromDateTime(requestedAt).format(context)} • $seatShareSeats seat(s)',
                style: const TextStyle(fontSize: 12, color: Color(0xFF786F66), fontWeight: FontWeight.w700)),
              const SizedBox(height: 14),
              ...trips.map((trip) {
                final raw = trip['pickup_stops'];
                final stops = raw is List ? raw.whereType<Map>().map((e) {
                  final row = Map<String, dynamic>.from(e);
                  row['label'] = (row['label'] ?? row['name'] ?? row['address'] ?? '').toString();
                  return row;
                }).toList() : <Map<String, dynamic>>[];
                final origin = <String, dynamic>{'kind':'origin','label':trip['pickup']?.toString() ?? 'Starting point'};
                final destinationStop = <String, dynamic>{'kind':'destination','label':trip['dropoff']?.toString() ?? 'Destination'};
                final routeStops = <Map<String, dynamic>>[origin, ...stops, destinationStop];
                final departure = DateTime.tryParse(trip['departure_at']?.toString() ?? '')?.toLocal();
                final fare = (trip['fare_per_seat'] as num?)?.toDouble() ?? 0;
                final matchedIndices = _seatShareMatchingStopIndices(trip) ?? [0, routeStops.length - 1];
                var pickupStop = routeStops[matchedIndices[0]];
                var dropStop = routeStops[matchedIndices[1]];
                var selected = false;
                return StatefulBuilder(builder: (cardContext, setCardState) {
                  final available = (trip['available_seats'] as num?)?.toInt() ?? 0;
                  return Card(
                    margin: const EdgeInsets.only(bottom: 12), elevation: 3,
                    shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(20),
                      side: BorderSide(color: selected ? qorzOrange : const Color(0xFFFFD9B8))),
                    child: Padding(padding: const EdgeInsets.all(14), child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      Text('${trip['pickup']} → ${trip['dropoff']}', style: const TextStyle(fontWeight: FontWeight.w900, color: qorzInk)),
                      const SizedBox(height: 6),
                      Row(children: [
                        const Icon(Icons.schedule_rounded, size: 15, color: qorzOrange),
                        const SizedBox(width: 5),
                        Expanded(child: Text(departure == null ? 'Departure unavailable' : _dateTime(departure), style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w700))),
                        Text('$available seats left', style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w900, color: Color(0xFF23834A))),
                      ]),
                      const SizedBox(height: 8),
                      SizedBox(width: double.infinity, child: OutlinedButton.icon(
                        onPressed: () => setCardState(() => selected = !selected),
                        icon: Icon(selected ? Icons.check_circle_rounded : Icons.visibility_rounded, color: qorzOrange),
                        label: Text(selected ? 'SELECTED ANNOUNCEMENT' : 'VIEW ANNOUNCEMENT',
                          style: const TextStyle(fontWeight: FontWeight.w900, color: qorzInk)),
                      )),
                      if (selected) ...[
                        const SizedBox(height: 8),
                        DropdownButtonFormField<Map<String, dynamic>>(
                          value: pickupStop, isExpanded: true,
                          decoration: const InputDecoration(labelText: 'Pickup stop', border: OutlineInputBorder()),
                          items: routeStops.take(routeStops.length - 1).map((v) => DropdownMenuItem(value: v, child: Text(v['label'].toString(), overflow: TextOverflow.ellipsis))).toList(),
                          onChanged: (v) { if (v != null) setCardState(() { pickupStop = v; if (routeStops.indexOf(dropStop) <= routeStops.indexOf(v)) dropStop = routeStops.last; }); },
                        ),
                        const SizedBox(height: 8),
                        DropdownButtonFormField<Map<String, dynamic>>(
                          value: dropStop, isExpanded: true,
                          decoration: const InputDecoration(labelText: 'Drop stop', border: OutlineInputBorder()),
                          items: routeStops.skip(routeStops.indexOf(pickupStop) + 1).map((v) => DropdownMenuItem(value: v, child: Text(v['label'].toString(), overflow: TextOverflow.ellipsis))).toList(),
                          onChanged: (v) { if (v != null) setCardState(() => dropStop = v); },
                        ),
                        const SizedBox(height: 10),
                        Text('Hero announced fare: ₹${fare.toStringAsFixed(2)} per seat', style: const TextStyle(fontWeight: FontWeight.w800, color: qorzOrange)),
                        Text('Total for $seatShareSeats seat(s): ₹${(fare * seatShareSeats).toStringAsFixed(2)}',
                          style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w900, color: qorzInk)),
                        const SizedBox(height: 8),
                        SizedBox(width: double.infinity, height: 50, child: FilledButton(
                          style: FilledButton.styleFrom(backgroundColor: qorzOrange, shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(15))),
                          onPressed: available < seatShareSeats ? null : () async {
                            try {
                              final result = await data.bookSeatShareTrip(
                                tripId: trip['id'].toString(), seats: seatShareSeats,
                                pickupStop: pickupStop, dropoffStop: dropStop,
                              );
                              if (!mounted) return;
                              Navigator.of(sheetContext).pop();
                              _notice('Seat Sharing confirmed: ${result['booking_code'] ?? result['booking_id']}');
                              await _loadBookings();
                            } catch (e) {
                              if (mounted) _notice(e.toString().replaceFirst('Exception: ', ''), error: true);
                            }
                          },
                          child: const Text('BOOK NOW', style: TextStyle(fontWeight: FontWeight.w900, letterSpacing: .7)),
                        )),
                      ],
                    ])),
                  );
                });
              }),
            ]),
          ),
        ),
      );
    } catch (e) {
      if (mounted) _notice(e.toString().replaceFirst('Exception: ', ''), error: true);
    } finally {
      if (mounted) setState(() => bookingBusy = false);
    }
  }

  Future<void> _requestRide() async {
    final from = pickup.text.trim();
    final to = destination.text.trim();
    if (from.isEmpty || to.isEmpty) { _notice('Enter pickup and destination.', error: true); return; }
    if (from.toLowerCase() == to.toLowerCase()) { _notice('Pickup and destination must be different.', error: true); return; }
    final origin = selectedPickup;
    final target = selectedDrop;
    if (origin == null || target == null || routeKm == null || routeKm! <= 0) {
      _notice('Select both locations from suggestions and wait for the road route calculation.', error: true);
      return;
    }
    if (service == 'Seat Sharing') {
      if (!_seatSharingEligible) {
        _notice('Please select a different service. Seat Sharing is available only for Airport and Outstation trips.', error: true);
        return;
      }
      if (seatShareDepartureAt == null) {
        _notice('Select your departure date and time.', error: true);
        return;
      }
      _findSeatSharingTrips();
      return;
    }
    if (bookingMode == 'advance' && scheduledAt == null) {
      _notice('Choose the advance pickup date and time.', error: true);
      return;
    }
    if (service == 'Driver' && driverTripArea == 'outstation' && (driverStartDate == null || driverEndDate == null)) {
      _notice('Choose outstation start and end dates.', error: true);
      return;
    }
    if (service == 'Driver' && driverTripArea == 'outstation' && driverEndDate!.isBefore(driverStartDate!)) {
      _notice('End date must be on or after the start date.', error: true);
      return;
    }
    if (service == 'Driver' && driverTripDirection == 'one_way') {
      final confirmed = await showDialog<bool>(
        context: context,
        builder: (ctx) => AlertDialog(
          title: const Text('Confirm locations'),
          content: Text('Pickup: ' + from + '\nDrop: ' + to + '\n\nDo you want the driver service for these locations?'),
          actions: [
            TextButton(onPressed: () => Navigator.pop(ctx, false), child: const Text('EDIT')),
            FilledButton(onPressed: () => Navigator.pop(ctx, true), child: const Text('YES, CONTINUE')),
          ],
        ),
      );
      if (confirmed != true || !mounted) return;
    }
    setState(() => bookingBusy = true);
    try {
      await _loadBookings();
      final active = bookings.where((b) => !b.isCancelled && !b.isCompleted).toList();
      if (active.isNotEmpty) throw Exception('You already have an active booking. Check My Bookings before creating another.');
      final uid = await storage.read(key: 'customer_user_id');
      if (uid == null || uid.isEmpty) throw Exception('Customer session is missing. Please log in again.');
      final cityTrip = service == 'Driver' ? driverTripArea == 'city' : _isCityTrip(origin, target);
      final area = cityTrip ? 'city' : 'outstation';
      final serviceKey = service == 'Driver' ? 'driver' : rentalPackage ? 'rental' : 'cab';
      final type = serviceKey + '_' + area;
      final hour = bookingMode == 'advance' && scheduledAt != null ? scheduledAt!.hour : DateTime.now().hour;
      final fare = _estimateFare(cityTrip: cityTrip, km: routeKm!, hour: hour);
      if (fare <= 0 || !fare.isFinite) throw Exception('Fare could not be calculated for this route.');
      final rentalHours = [4, 8, 12][rentalPackageIndex];
      final rentalKm = [40, 80, 120][rentalPackageIndex];
      final airportRoute = _isAirportRoute(origin, target);
      final details = <String, dynamic>{
        'source': 'qorz_flutter_customer',
        'service': serviceKey,
        'area': area,
        'route_kind': airportRoute ? 'airport' : area,
        'booking_mode': bookingMode,
        'booking_schedule': bookingMode == 'instant' ? 'now' : 'advance',
        'trip_type': service == 'Driver' ? driverTripDirection.replaceAll('_', '-') : rentalPackage ? 'round-trip' : 'one-way',
        if (service == 'Driver') 'driver_trip_area': driverTripArea,
        if (service == 'Driver') 'driver_vehicle_category': driverVehicleType,
        if (service == 'Driver') 'transmission': driverTransmission,
        if (service == 'Driver' && driverTripArea == 'outstation') 'start_date': _dateOnly(driverStartDate),
        if (service == 'Driver' && driverTripArea == 'outstation') 'end_date': _dateOnly(driverEndDate),
        if (service == 'Driver' && driverTripArea == 'outstation') 'trip_days': _driverOutstationDays,
        if (service == 'Driver' && driverTripDirection == 'round_trip') 'round_trip_return_radius_km': 1,
        if (service == 'Driver' && driverTripDirection == 'round_trip') 'round_trip_fare_condition': 'final_drop_within_1km_of_pickup_else_one_way',
        'distance_km': routeKm,
        'eta_minutes': routeMinutes,
        'pickup_lat': origin['lat'],
        'pickup_lng': origin['lon'],
        'drop_lat': target['lat'],
        'drop_lng': target['lon'],
        'route_points': routePoints.map((p) => {'lat': p.latitude, 'lng': p.longitude}).toList(),
        'vehicle_type': serviceKey == 'driver' ? 'Driver (' + driverVehicleType + ')' : selectedVehicle,
        'ac_preference': serviceKey == 'driver' ? null : acPreference,
        'rental_package': rentalPackage ? (cityTrip ? '$rentalHours hours / $rentalKm km' : rentalDays.toString() + ' day(s)') : null,
        'rental_included_hours': rentalPackage && cityTrip ? rentalHours : null,
        'rental_included_km': rentalPackage && cityTrip ? rentalKm : null,
        'rental_extra_km_charge': rentalPackage && cityTrip ? BookingFareCalculator.rentalExtraKmRate(selectedVehicle) : null,
        'rental_extra_hour_charge': rentalPackage && cityTrip ? BookingFareCalculator.rentalExtraHourRate(selectedVehicle) : null,
        'rental_days': rentalPackage && !cityTrip ? rentalDays : null,
        'days': rentalPackage && !cityTrip ? rentalDays : null,
        'note': rentalPackage ? 'AC/Non-AC is a preference only; same fare. Subject to availability.' : null,
        if (bookingMode == 'instant') 'search_started_at': DateTime.now().toUtc().toIso8601String(),
      };
      final item = await data.createBooking(
        userId: uid,
        serviceType: type,
        pickup: from,
        dropoff: to,
        estimatedFare: fare,
        vehicleType: serviceKey == 'driver' ? 'Driver (' + driverVehicleType + ' - ' + driverTransmission + ')' : selectedVehicle,
        bookingDetails: details,
        scheduledAt: bookingMode == 'advance' ? scheduledAt : null,
      );
      await _loadBookings();
      if (!mounted) return;
      setState(() => tab = 1);
      if (bookingMode == 'instant') {
        var dispatchReady = false;
        try {
          dispatchReady = await data.dispatchCustomerBooking(item.id);
        } catch (_) {
          dispatchReady = false;
        }
        if (!mounted) return;
        await _showInstantSearchDialog(item, dispatchReady: dispatchReady);
      } else {
        await _showAdvanceAssignmentDialog(item);
      }
      if (!mounted) return;
      setState(() {
        pickup.clear();
        destination.clear();
        selectedPickup = null;
        selectedDrop = null;
        routeKm = null;
        routeMinutes = null;
        routePoints = [];
        scheduledAt = null;
        bookingMode = 'instant';
      });
    } catch (e) {
      _notice(e.toString().replaceFirst('Exception: ', ''), error: true);
    } finally {
      if (mounted) setState(() => bookingBusy = false);
    }
  }

  Future<void> _showAdvanceAssignmentDialog(CustomerBooking booking) async {
    await showDialog<void>(
      context: context,
      barrierDismissible: true,
      builder: (ctx) => Dialog(
        backgroundColor: Colors.white,
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(28)),
        child: Padding(
          padding: const EdgeInsets.fromLTRB(24, 28, 24, 24),
          child: Column(mainAxisSize: MainAxisSize.min, children: [
            TweenAnimationBuilder<double>(
              tween: Tween(begin: .78, end: 1),
              duration: const Duration(milliseconds: 900),
              curve: Curves.elasticOut,
              builder: (_, scale, child) => Transform.scale(scale: scale, child: child),
              child: Container(
                width: 104, height: 104,
                decoration: BoxDecoration(shape: BoxShape.circle, gradient: const LinearGradient(colors: [Color(0xFFFFE4C8), Color(0xFFFFA23A)]), boxShadow: [BoxShadow(color: qorzOrange.withValues(alpha: .28), blurRadius: 24, spreadRadius: 2)]),
                child: const Icon(Icons.event_available_rounded, color: Colors.white, size: 48),
              ),
            ),
            const SizedBox(height: 20),
            const Text('ARRANGING YOUR CAB', textAlign: TextAlign.center, style: TextStyle(fontSize: 16, fontWeight: FontWeight.w900, color: qorzInk)),
            const SizedBox(height: 8),
            const Text('Your advance booking is saved. We will notify eligible Heroes in the scheduled pickup window. Please wait; no search timeout applies to advance bookings.', textAlign: TextAlign.center, style: TextStyle(fontSize: 12, height: 1.5, color: Color(0xFF786F66))),
            const SizedBox(height: 12),
            Text(_dateTime(booking.scheduledAt), style: const TextStyle(fontWeight: FontWeight.w900, color: qorzOrange)),
            const SizedBox(height: 5),
            Text(booking.code.isEmpty ? booking.id : booking.code, style: const TextStyle(fontSize: 10, color: Color(0xFF786F66))),
            const SizedBox(height: 18),
            SizedBox(width: double.infinity, child: FilledButton(
              style: FilledButton.styleFrom(backgroundColor: qorzOrange, padding: const EdgeInsets.symmetric(vertical: 14)),
              onPressed: () => Navigator.pop(ctx),
              child: const Text('CONTINUE'),
            )),
          ]),
        ),
      ),
    );
  }

  Future<void> _showInstantSearchDialog(CustomerBooking booking, {bool dispatchReady = true}) async {
    int elapsed = dispatchReady ? 0 : 60;
    bool timedOut = !dispatchReady;
    bool dispatchFailed = !dispatchReady;
    bool polling = false;
    CustomerBooking? acceptedBooking;
    CustomerBooking? terminalBooking;
    late StateSetter updateDialog;
    final dialogFuture = Navigator.of(context).push<void>(MaterialPageRoute<void>(
      fullscreenDialog: true,
      builder: (ctx) => StatefulBuilder(builder: (ctx, setDialogState) {
        updateDialog = setDialogState;
        return Scaffold(
          backgroundColor: qorzCream,
          body: SafeArea(
            child: Center(
              child: ConstrainedBox(
                constraints: const BoxConstraints(maxWidth: 520),
                child: Container(
                  width: double.infinity,
                  margin: const EdgeInsets.all(20),
                  padding: const EdgeInsets.fromLTRB(22, 26, 22, 22),
                  decoration: BoxDecoration(
                    color: Colors.white,
                    borderRadius: BorderRadius.circular(28),
                    boxShadow: [BoxShadow(color: qorzOrange.withValues(alpha: .12), blurRadius: 24, offset: const Offset(0, 10))],
                  ),
                  child: Column(mainAxisSize: MainAxisSize.min, children: [
              TweenAnimationBuilder<double>(
                tween: Tween(begin: .75, end: 1),
                duration: const Duration(milliseconds: 850),
                curve: Curves.elasticOut,
                builder: (_, scale, child) => Transform.scale(scale: scale, child: child),
                child: SizedBox(width: 132, height: 132, child: Stack(alignment: Alignment.center, children: [
                  Container(width: 128, height: 128, decoration: BoxDecoration(shape: BoxShape.circle, border: Border.all(color: qorzOrange.withValues(alpha: .22), width: 2))),
                  Container(width: 92, height: 92, decoration: BoxDecoration(shape: BoxShape.circle, color: qorzOrange.withValues(alpha: .10))),
                  Container(width: 58, height: 58, decoration: const BoxDecoration(shape: BoxShape.circle, gradient: LinearGradient(colors: [Color(0xFFFFA23A), Color(0xFFE95B18)]), boxShadow: [BoxShadow(color: Color(0x55F47716), blurRadius: 20)]), child: const Icon(Icons.local_taxi_rounded, color: Colors.white, size: 30)),
                  const Positioned(top: 8, right: 15, child: Icon(Icons.radar_rounded, color: qorzOrange, size: 22)),
                ])),
              ),
              const SizedBox(height: 18),
              const Text('SEARCHING FOR NEARBY HEROES', textAlign: TextAlign.center, style: TextStyle(fontWeight: FontWeight.w900, fontSize: 15, color: qorzInk)),
              const SizedBox(height: 7),
              Text(elapsed.toString() + ' sec', style: const TextStyle(fontSize: 23, fontWeight: FontWeight.w900, color: qorzOrange)),
              const SizedBox(height: 8),
              Text(
                timedOut
                    ? (dispatchFailed
                        ? 'We could not confirm that the Hero search started. Retry to connect to the dispatch service, or cancel this booking.'
                        : 'No eligible Hero has accepted yet. Retry the search or cancel this booking.')
                    : 'Checking eligible Heroes within 5 km of your selected pickup location.',
                textAlign: TextAlign.center,
                style: const TextStyle(fontSize: 12, height: 1.45, color: Color(0xFF786F66)),
              ),
              const SizedBox(height: 10),
              Text(booking.code.isEmpty ? booking.id : 'Booking ' + booking.code, style: const TextStyle(fontSize: 10, color: Color(0xFF8B8178))),
              const SizedBox(height: 16),
              if (!timedOut) SizedBox(width: double.infinity, child: OutlinedButton(
                onPressed: () { Navigator.pop(ctx); _cancelBooking(booking); },
                child: const Text('CANCEL SEARCH'),
              )) else Row(children: [
                Expanded(child: OutlinedButton(
                  onPressed: () async {
                    setDialogState(() { elapsed = 0; timedOut = false; dispatchFailed = false; });
                    try {
                      await data.restartCustomerSearch(booking);
                      final ok = await data.dispatchCustomerBooking(booking.id);
                      if (!ok && mounted) {
                        setDialogState(() { elapsed = 60; timedOut = true; dispatchFailed = true; });
                        _notice('Search retry could not reach the dispatch service. Please try again.', error: true);
                      }
                    } catch (e) {
                      if (mounted) {
                        setDialogState(() { elapsed = 60; timedOut = true; dispatchFailed = true; });
                        _notice(e.toString().replaceFirst('Exception: ', ''), error: true);
                      }
                    }
                  },
                  child: const Text('RETRY'),
                )),
                const SizedBox(width: 8),
                Expanded(child: FilledButton(
                  style: FilledButton.styleFrom(backgroundColor: qorzOrange),
                  onPressed: () { Navigator.pop(ctx); _cancelBooking(booking); },
                  child: const Text('CANCEL'),
                )),
              ]),
                  ]),
                ),
              ),
            ),
          ),
        );
      }),
    ));

    late Timer timer;
    timer = Timer.periodic(const Duration(seconds: 1), (t) async {
      elapsed++;
      if (elapsed % 5 == 0 && !polling && !timedOut) {
        polling = true;
        try {
          final rows = await data.loadMyBookings();
          CustomerBooking? latest;
          for (final row in rows) {
            if (row.id == booking.id) { latest = row; break; }
          }
          if (latest != null) {
            final status = latest.status.toLowerCase();
            if (['accepted', 'assigned', 'driver_assigned', 'driver_arrived', 'in_progress', 'completed'].contains(status)) {
              acceptedBooking = latest;
              t.cancel();
              if (mounted) Navigator.of(context, rootNavigator: true).pop();
            } else if (['cancelled', 'rejected', 'expired'].contains(status)) {
              terminalBooking = latest;
              t.cancel();
              if (mounted) Navigator.of(context, rootNavigator: true).pop();
            }
          }
        } catch (_) {
          // A failed refresh does not dismiss the search screen.
        } finally {
          polling = false;
        }
      }
      if (elapsed >= 60 && acceptedBooking == null && terminalBooking == null) timedOut = true;
      try { updateDialog(() {}); } catch (_) {}
    });

    await dialogFuture;
    timer.cancel();
    await _loadBookings();
    if (!mounted) return;
    if (acceptedBooking != null) {
      _showBookingDetails(acceptedBooking!);
    } else if (terminalBooking != null) {
      _notice('Booking status: ' + _bookingStatus(terminalBooking!.status), error: true);
    } else if (timedOut) {
      _notice('No Hero accepted within 60 seconds. Retry from My Bookings or cancel this booking.', error: true);
    }
  }

  Future<void> _cancelBooking(CustomerBooking booking) async {
    if (!_bookingCanCancel(booking)) {
      _notice('This booking can no longer be cancelled in the app.', error: true);
      return;
    }
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(22)),
        title: const Text('Cancel booking?'),
        content: const Text('Are you sure you want to cancel this booking?'),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx, false), child: const Text('NO')),
          FilledButton(
            onPressed: () => Navigator.pop(ctx, true),
            style: FilledButton.styleFrom(backgroundColor: qorzRed),
            child: const Text('YES, CANCEL'),
          ),
        ],
      ),
    );
    if (confirmed != true || !mounted) return;
    try {
      await data.cancelBooking(bookingId: booking.id, reason: '');
      await _loadBookings();
      if (mounted) _notice('Booking cancelled successfully.');
    } catch (e) {
      if (mounted) _notice(e.toString().replaceFirst('Exception: ', ''), error: true);
    }
  }

  bool _bookingCanCancel(CustomerBooking booking) {
    return const ['requested', 'searching', 'accepted', 'assigned', 'driver_assigned'].contains(booking.status.toLowerCase());
  }

  CustomerBooking? _activeTrackingBooking() {
    for (final booking in bookings) {
      if (const ['accepted', 'assigned', 'driver_assigned', 'driver_arrived', 'in_progress'].contains(booking.status.toLowerCase())) return booking;
    }
    return null;
  }

  Future<void> _showLiveTracking(CustomerBooking booking) async {
    var current = booking;
    String? tripOtp;
    var liveDriver = <String, dynamic>{};
    var tripRoute = <LatLng>[];
    final mapController = MapController();
    late StateSetter refreshDialog;
    final dialogFuture = showDialog<void>(
      context: context,
      barrierDismissible: false,
      builder: (ctx) => StatefulBuilder(builder: (ctx, setDialogState) {
        refreshDialog = setDialogState;
        final d = <String, dynamic>{...current.details, ...liveDriver};
        double? number(dynamic value) => value == null ? null : double.tryParse(value.toString());
        final driverLat = number(d['current_lat'] ?? d['driver_latitude']);
        final driverLng = number(d['current_lng'] ?? d['driver_longitude']);
        final pickupLat = number(d['pickup_lat']);
        final pickupLng = number(d['pickup_lng']);
        final dropLat = number(d['drop_lat']);
        final dropLng = number(d['drop_lng']);
        final center = driverLat != null && driverLng != null
            ? LatLng(driverLat, driverLng)
            : pickupLat != null && pickupLng != null ? LatLng(pickupLat, pickupLng) : const LatLng(12.9716, 77.5946);
        final markers = <Marker>[];
        if (pickupLat != null && pickupLng != null) markers.add(Marker(point: LatLng(pickupLat, pickupLng), width: 34, height: 34, child: const Icon(Icons.trip_origin, color: Color(0xFF23834A), size: 28)));
        if (dropLat != null && dropLng != null) markers.add(Marker(point: LatLng(dropLat, dropLng), width: 34, height: 34, child: const Icon(Icons.location_pin, color: qorzRed, size: 34)));
        if (driverLat != null && driverLng != null) markers.add(Marker(point: LatLng(driverLat, driverLng), width: 44, height: 44, child: Container(decoration: BoxDecoration(color: Colors.white, shape: BoxShape.circle, boxShadow: [BoxShadow(color: qorzOrange.withValues(alpha: .35), blurRadius: 12)]), child: const Icon(Icons.local_taxi_rounded, color: qorzOrange, size: 28))));
        final rawRoute = d['route_points'];
        final route = List<LatLng>.from(tripRoute);
        if (route.isEmpty && rawRoute is List) {
          for (final point in rawRoute) {
            if (point is Map) {
              final lat = number(point['lat']);
              final lng = number(point['lng']);
              if (lat != null && lng != null) route.add(LatLng(lat, lng));
            }
          }
        }
        final arrived = ['driver_arrived', 'arrived', 'in_progress'].contains(current.status.toLowerCase());
        return Dialog(
          insetPadding: const EdgeInsets.symmetric(horizontal: 14, vertical: 24),
          backgroundColor: Colors.white,
          shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(26)),
          child: SizedBox(
            width: double.infinity,
            height: MediaQuery.of(ctx).size.height * .88,
            child: ClipRRect(
              borderRadius: BorderRadius.circular(26),
              child: SafeArea(child: Column(children: [
            Padding(padding: const EdgeInsets.fromLTRB(12, 8, 12, 8), child: Row(children: [
              IconButton(onPressed: () => Navigator.pop(ctx), icon: const Icon(Icons.arrow_back_rounded)),
              Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                const Text('LIVE HERO TRACKING', style: TextStyle(fontWeight: FontWeight.w900, color: qorzInk)),
                Text(current.code.isEmpty ? current.id : current.code, style: const TextStyle(fontSize: 10, color: Color(0xFF786F66))),
              ])),
              const Icon(Icons.circle, color: Color(0xFF23834A), size: 9),
              const SizedBox(width: 5),
              const Text('LIVE', style: TextStyle(fontSize: 10, fontWeight: FontWeight.w900, color: Color(0xFF23834A))),
            ])),
            Expanded(child: FlutterMap(
              mapController: mapController,
              options: MapOptions(initialCenter: center, initialZoom: 14),
              children: [
                TileLayer(urlTemplate: 'https://tile.openstreetmap.org/{z}/{x}/{y}.png', userAgentPackageName: 'in.qorz.customer'),
                if (route.length > 1) PolylineLayer(polylines: [Polyline(points: route, strokeWidth: 4, color: qorzOrange.withValues(alpha: .75))])
                else if (pickupLat != null && pickupLng != null && dropLat != null && dropLng != null)
                  PolylineLayer(polylines: [Polyline(points: [LatLng(pickupLat, pickupLng), LatLng(dropLat, dropLng)], strokeWidth: 4, color: qorzOrange.withValues(alpha: .75))]),
                MarkerLayer(markers: markers),
              ],
            )),
            Container(
              width: double.infinity,
              padding: const EdgeInsets.fromLTRB(18, 14, 18, 18),
              decoration: const BoxDecoration(color: Colors.white, boxShadow: [BoxShadow(color: Color(0x16000000), blurRadius: 12, offset: Offset(0, -4))]),
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisSize: MainAxisSize.min, children: [
                Text(_bookingDisplayStatus(current), style: const TextStyle(fontWeight: FontWeight.w900, color: qorzOrange)),
                const SizedBox(height: 6),
                Text((d['full_name'] ?? d['driver_name'] ?? 'QORZ Hero').toString(), style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w900, color: qorzInk)),
                Text((d['driver_vehicle_type'] ?? d['vehicle_type'] ?? 'Vehicle').toString() + ' • ' + (d['vehicle_number'] ?? d['driver_vehicle_number'] ?? 'Number updating').toString(), style: const TextStyle(fontSize: 12, color: Color(0xFF786F66))),
                const SizedBox(height: 7),
                Row(children: [
                  Expanded(child: Text('ETA  ' + (d['driver_eta_minutes'] ?? 'Updating').toString() + ' min', style: const TextStyle(fontWeight: FontWeight.w800))),
                  Expanded(child: Text('Distance  ' + (d['driver_distance_km'] ?? 'Updating').toString() + ' km', textAlign: TextAlign.end, style: const TextStyle(fontWeight: FontWeight.w800))),
                ]),
                if (current.status.toLowerCase() == 'driver_arrived' && tripOtp != null) Container(
                  width: double.infinity,
                  margin: const EdgeInsets.only(bottom: 10),
                  padding: const EdgeInsets.all(13),
                  decoration: BoxDecoration(color: const Color(0xFFFFF0E2), borderRadius: BorderRadius.circular(14), border: Border.all(color: const Color(0xFFFFD5B0))),
                  child: Column(children: [
                    const Text('YOUR TRIP START OTP', style: TextStyle(fontSize: 10, fontWeight: FontWeight.w900, letterSpacing: 1, color: qorzOrange)),
                    const SizedBox(height: 5),
                    Text(tripOtp!, style: const TextStyle(fontSize: 30, letterSpacing: 9, fontWeight: FontWeight.w900, color: qorzRed)),
                    const Text('Share this code with your Hero to start the trip.', style: TextStyle(fontSize: 10, color: Color(0xFF786F66))),
                  ]),
                ),
                const SizedBox(height: 10),
                if (arrived) const Text('Hero has confirmed arrival. Please contact QORZ Support for cancellation assistance.', style: TextStyle(fontSize: 11, color: qorzRed, fontWeight: FontWeight.w700)),
                Row(children: [
                  if (!arrived && _bookingCanCancel(current)) Expanded(child: OutlinedButton(onPressed: () { Navigator.pop(ctx); _cancelBooking(current); }, child: const Text('CANCEL BOOKING'))),
                  if (arrived) Expanded(child: FilledButton(onPressed: () => _callNumber('8147004744'), style: FilledButton.styleFrom(backgroundColor: qorzOrange), child: const Text('CALL SUPPORT'))),
                  if ((d['phone'] ?? d['driver_phone']) != null) Expanded(child: FilledButton.icon(onPressed: () => _callNumber((d['phone'] ?? d['driver_phone']).toString()), icon: const Icon(Icons.call_rounded, size: 17), label: const Text('CALL HERO'), style: FilledButton.styleFrom(backgroundColor: qorzOrange))),
                ]),
              ]),
            ),
          ]))),
          ),
        );
      }),
    );

    late Timer timer;
    timer = Timer.periodic(const Duration(seconds: 5), (_) async {
      try {
        final rows = await data.loadMyBookings();
        for (final row in rows) {
          if (row.id == booking.id) {
            current = row;
            if (row.assignedDriverId != null && row.assignedDriverId!.isNotEmpty) {
              try { liveDriver = await data.loadAssignedDriverLocation(row.assignedDriverId!) ?? <String, dynamic>{}; } catch (_) {}
            }
            if (row.status.toLowerCase() == 'in_progress') {
              try {
                final points = await data.loadTripLocations(row.id);
                tripRoute = points.map((point) {
                  final lat = double.tryParse(point['lat']?.toString() ?? '');
                  final lng = double.tryParse(point['lng']?.toString() ?? '');
                  return lat == null || lng == null ? null : LatLng(lat, lng);
                }).whereType<LatLng>().toList();
              } catch (_) {}
            } else {
              tripRoute = [];
            }
            final lat = double.tryParse((liveDriver['current_lat'] ?? row.details['driver_latitude'])?.toString() ?? '');
            final lng = double.tryParse((liveDriver['current_lng'] ?? row.details['driver_longitude'])?.toString() ?? '');
            final latestPoint = tripRoute.isNotEmpty ? tripRoute.last : (lat != null && lng != null ? LatLng(lat, lng) : null);
            if (latestPoint != null) { try { mapController.move(latestPoint, 14); } catch (_) {} }
            if (row.status.toLowerCase() == 'driver_arrived') {
              try { tripOtp = await data.loadTripStartOtp(row.id); } catch (_) {}
            } else {
              tripOtp = null;
            }
            try { refreshDialog(() {}); } catch (_) {}
            if (row.isCancelled || row.isCompleted) {
              timer.cancel();
              if (mounted) Navigator.of(context, rootNavigator: true).pop();
              await _loadBookings();
            }
            break;
          }
        }
      } catch (_) {}
    });
    await dialogFuture;
    timer.cancel();
  }

  Future<void> _showCancellationPolicy() async {
    await showDialog<void>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('QORZ Cancellation Policy'),
        content: const Text('You may cancel a booking in the app before the Hero confirms arrival at your pickup location. A cancellation reason is required. Once the Hero confirms arrival, the in-app cancellation option is disabled. If cancellation is still necessary, call QORZ Support at 8147004744 and provide the exact reason. Support will record and handle the request.'),
        actions: [TextButton(onPressed: () => Navigator.pop(ctx), child: const Text('CLOSE'))],
      ),
    );
  }

  void _notice(String s,{bool error=false}){if(!mounted)return;ScaffoldMessenger.of(context).showSnackBar(SnackBar(content:Text(s),backgroundColor:error?qorzRed:const Color(0xFF287A43)));}
  @override
  void dispose() {
    _pickupFocus.dispose();
    _dropFocus.dispose();
    pickup.dispose();
    destination.dispose();
    _promotionTimer?.cancel();
    _bookingRefreshTimer?.cancel();
    _pickupSearchTimer?.cancel();
    _dropSearchTimer?.cancel();
    _promotionController.dispose();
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
      resizeToAvoidBottomInset: true,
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
              ListTile(
                leading: const Icon(Icons.policy_outlined, color: qorzOrange),
                title: const Text('Cancellation Policy'),
                onTap: () { Navigator.pop(context); _showCancellationPolicy(); },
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
          child: Column(
            children: [
              Padding(
                padding: const EdgeInsets.fromLTRB(22, 14, 22, 8),
                child: SizedBox(
                  height: 54,
                  child: Row(children: [
                    _headerBubble(icon: Icons.menu_rounded, tooltip: 'Menu', onTap: () => scaffoldKey.currentState?.openDrawer()),
                    const SizedBox(width: 12),
                    const Expanded(
                      child: Padding(
                        padding: EdgeInsets.only(left: 10, right: 8),
                        child: Align(
                          alignment: Alignment.centerLeft,
                          child: Image(
                            image: AssetImage('assets/qorz_uploaded_logo.png'),
                            height: 38, width: 160, fit: BoxFit.contain,
                            alignment: Alignment.centerLeft,
                          ),
                        ),
                      ),
                    ),
                    _headerBubble(icon: Icons.notifications_none_rounded, tooltip: 'Notifications', onTap: _showNotifications),
                  ]),
                ),
              ),
              Expanded(
                child: SingleChildScrollView(
                  keyboardDismissBehavior: ScrollViewKeyboardDismissBehavior.manual,
                  padding: const EdgeInsets.fromLTRB(16, 10, 16, 190),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      const Text('Hello there,', style: TextStyle(color: Color(0xFF786F66), fontSize: 15)),
                      const Text('Where are you going?', style: TextStyle(color: qorzInk, fontSize: 27, fontWeight: FontWeight.w900)),
                      const SizedBox(height: 18),
                      Container(
                        width: double.infinity,
                        padding: const EdgeInsets.all(14),
                        decoration: BoxDecoration(
                          color: Colors.white,
                          borderRadius: BorderRadius.circular(24),
                          border: Border.all(color: Color(0xFFFFE1C5), width: 1.2),
                          boxShadow: [
                            BoxShadow(color: qorzOrange.withValues(alpha: .16), blurRadius: 28, spreadRadius: 1, offset: const Offset(0, 14)),
                            BoxShadow(color: qorzGold.withValues(alpha: .12), blurRadius: 12, offset: const Offset(-3, -3)),
                            const BoxShadow(color: Color(0x1C764A2A), blurRadius: 10, offset: Offset(0, 6)),
                            const BoxShadow(color: Colors.white, blurRadius: 2, spreadRadius: -1, offset: Offset(-2, -2)),
                          ],
                        ),
                        child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                          const Text('Choose a service', style: TextStyle(color: qorzInk, fontWeight: FontWeight.w700)),
                          const SizedBox(height: 10),
                          Row(children: [
                            _serviceChoice('Cab', Icons.local_taxi_rounded),
                            const SizedBox(width: 8),
                            _serviceChoice('Driver', Icons.person_pin_circle_rounded),
                            const SizedBox(width: 8),
                            _serviceChoice('Seat Sharing', Icons.event_seat_rounded),
                          ]),
                          const SizedBox(height: 14),
                          _locationField('Pickup location', Icons.my_location_rounded, pickup, true),
                          Padding(
                            padding: const EdgeInsets.symmetric(vertical: 5),
                            child: Align(
                              alignment: Alignment.centerRight,
                              child: TextButton.icon(
                                style: TextButton.styleFrom(visualDensity: VisualDensity.compact, padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 6)),
                                onPressed: _swapLocations,
                                icon: const Icon(Icons.swap_vert_rounded, size: 18),
                                label: const Text('Swap pickup and drop'),
                              ),
                            ),
                          ),
                          _locationField('Where to?', Icons.location_on_rounded, destination, false),
                          if (routeLoading) const Padding(padding: EdgeInsets.only(top: 8), child: LinearProgressIndicator(minHeight: 2)),
                          if (routeKm != null && selectedPickup != null && selectedDrop != null) ...[
                            _routePreviewCard(),
                            _sharedBookingOptions(),
                          ],
                          if (rentalPackage && routeKm != null && service == 'Cab' && !_isCityTrip(selectedPickup!, selectedDrop!)) _outstationRentalDaysSelector(),
                          if (routeKm != null && service == 'Cab') _vehicleSelectionList(),
                          if (routeKm != null && service == 'Driver') _driverVehicleOptions(),
                          if (routeKm != null && service != 'Cab') ...[
                            const SizedBox(height: 16),
                            SizedBox(
                              width: double.infinity, height: 54,
                              child: FilledButton(
                                style: FilledButton.styleFrom(backgroundColor: qorzOrange, shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(16))),
                                onPressed: bookingBusy ? null : _requestRide,
                                child: bookingBusy
                                    ? const SizedBox(width: 22, height: 22, child: CircularProgressIndicator(strokeWidth: 2, color: Colors.white))
                                    : Text(service == 'Seat Sharing' ? 'FIND SHARED SEATS' : 'REQUEST RIDE', style: const TextStyle(fontWeight: FontWeight.w900, letterSpacing: .8)),
                              ),
                            ),
                          ]
                        ]),
                      ),
                      if (routeKm == null) ...[
                        const SizedBox(height: 14),
                        _homePromotions(),
                      ],
                    ],
                  ),
                ),
              ),

            ],
          ),
        ),
        if (tab == 0 && _activeTrackingBooking() != null)
          Positioned(
            left: 16, right: 16, bottom: 84,
            child: SafeArea(top: false, child: SizedBox(
              height: 58, width: double.infinity,
              child: FilledButton.icon(
                style: FilledButton.styleFrom(backgroundColor: qorzOrange, shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(18)), elevation: 8),
                onPressed: () { final active = _activeTrackingBooking(); if (active != null) _showLiveTracking(active); },
                icon: const Icon(Icons.location_searching_rounded),
                label: const Text('LIVE TRACKING', style: TextStyle(fontWeight: FontWeight.w900, letterSpacing: .8)),
              ),
            )),
          )
        else if (tab == 0 && service == 'Cab' && routeKm != null && selectedPickup != null && selectedDrop != null)
          Positioned(
            left: 16,
            right: 16,
            bottom: 84,
            child: SafeArea(
              top: false,
              child: Container(
                height: 64,
                padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
                decoration: BoxDecoration(
                  color: Colors.white,
                  borderRadius: BorderRadius.circular(20),
                  border: Border.all(color: const Color(0xFFFFD5B0)),
                  boxShadow: [BoxShadow(color: qorzOrange.withValues(alpha: .22), blurRadius: 20, offset: const Offset(0, 7))],
                ),
                child: Row(children: [
                  Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisAlignment: MainAxisAlignment.center, children: [
                    const Text('FINAL ESTIMATED FARE', style: TextStyle(fontSize: 8, letterSpacing: .8, fontWeight: FontWeight.w900, color: Color(0xFF786F66))),
                    Text('₹' + _fareForVehicle(selectedVehicle).round().toString(), style: const TextStyle(fontSize: 21, fontWeight: FontWeight.w900, color: qorzInk)),
                  ])),
                  SizedBox(
                    height: 46,
                    child: FilledButton(
                      style: FilledButton.styleFrom(backgroundColor: qorzOrange, padding: const EdgeInsets.symmetric(horizontal: 22), shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14))),
                      onPressed: bookingBusy ? null : _requestRide,
                      child: bookingBusy ? const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2, color: Colors.white)) : const Text('BOOK NOW', style: TextStyle(fontWeight: FontWeight.w900, letterSpacing: .5)),
                    ),
                  ),
                ]),
              ),
            ),
          ),
        Positioned(
          left: 22,
          right: 22,
          // Keep the floating navigation anchored to the physical screen
          // bottom when the keyboard resizes the body. The keyboard may
          // cover it while typing; it must not float above the keyboard.
          bottom: 8 - MediaQuery.of(context).viewInsets.bottom,
          child: SafeArea(
            top: false,
            child: Container(
              height: 70,
              padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 7),
              decoration: BoxDecoration(
                color: const Color(0xFFFFD9B8),
                borderRadius: BorderRadius.circular(30),
                border: Border.all(color: Colors.white.withValues(alpha: .9), width: 1.2),
                boxShadow: [
                  BoxShadow(color: qorzOrange.withValues(alpha: .20), blurRadius: 18, offset: const Offset(0, 7)),
                  const BoxShadow(color: Colors.white, blurRadius: 4, offset: Offset(-2, -2)),
                ],
              ),
              child: Row(children: [
                _bottomItem(0, 'Home', Icons.home_rounded, () => setState(() => tab = 0)),
                _bottomItem(1, 'My Bookings', Icons.receipt_long_rounded, () { setState(() => tab = 1); _showTrips(); }),
                _bottomItem(2, 'Support', Icons.support_agent_rounded, _showSupport),
                _bottomItem(3, 'Profile', Icons.person_rounded, _showProfile),
              ]),
            ),
          ),
        ),
      ]),
    );
  }

  Widget _homePromotions() {
    // These are the original 1536x672 promotional artworks. Keep their
    // source aspect ratio and render the complete image without cropping.
    const promotionAssets = <String>[
      'assets/home_promotions/book_a_cab.webp',
      'assets/home_promotions/book_a_driver.webp',
      'assets/home_promotions/seat_sharing.webp',
      'assets/home_promotions/cab_rentals.webp',
      'assets/home_promotions/qorz_across_india.webp',
    ];

    return AspectRatio(
      aspectRatio: 1536 / 672,
      child: PageView.builder(
        controller: _promotionController,
        itemCount: promotionAssets.length,
        itemBuilder: (context, index) => Image.asset(
          promotionAssets[index],
          width: double.infinity,
          height: double.infinity,
          fit: BoxFit.contain,
          alignment: Alignment.center,
          filterQuality: FilterQuality.high,
          errorBuilder: (context, error, stackTrace) => const SizedBox.expand(),
        ),
      ),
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
                    const BoxShadow(color: Colors.white, blurRadius: 3, offset: Offset(-2, -2)),
                  ],
                ),
                child: index == 3 ? _profileAvatarImage() : Icon(icon, size: 21, color: selected ? qorzOrange : qorzInk),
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
    String? error;
    try { profile = await data.loadProfile(); }
    catch (e) { error = e.toString().replaceFirst('Exception: ', ''); }
    if (!mounted) return;
    if (profile != null) setState(() => profileGender = profile!.gender.toLowerCase());
    await showModalBottomSheet<void>(
      context: context, isScrollControlled: true, backgroundColor: Colors.transparent,
      builder: (ctx) => StatefulBuilder(
        builder: (ctx, refresh) => DraggableScrollableSheet(
          initialChildSize: .8, minChildSize: .55, maxChildSize: .95,
          builder: (ctx, scroll) {
            final currentProfile = profile;
            return Container(
            decoration: const BoxDecoration(color: Colors.white, borderRadius: BorderRadius.vertical(top: Radius.circular(26))),
            child: ListView(controller: scroll, padding: const EdgeInsets.all(22), children: [
              const Text('My Profile', style: TextStyle(fontSize: 23, fontWeight: FontWeight.w900, color: qorzInk)),
              const SizedBox(height: 18),
              if (error != null) Text(error, style: const TextStyle(color: qorzRed))
              else if (currentProfile == null) const Center(child: CircularProgressIndicator(color: qorzOrange))
              else ...[
                Center(child: SizedBox(width: 84, height: 84, child: ClipOval(
                  child: currentProfile.gender.toLowerCase() == 'male'
                    ? Image.network('https://raw.githubusercontent.com/qorz-india/Qorz/native-android-customer/public/qorz-assets/man_profile_icon.png', fit: BoxFit.contain, errorBuilder: (_, __, ___) => const Icon(Icons.person, size: 52))
                    : currentProfile.gender.toLowerCase() == 'female'
                      ? Image.network('https://raw.githubusercontent.com/qorz-india/Qorz/native-android-customer/public/qorz-assets/woman_profile_icon.png', fit: BoxFit.contain, errorBuilder: (_, __, ___) => const Icon(Icons.person, size: 52))
                      : const Icon(Icons.person, size: 52),
                ))),
                const SizedBox(height: 8),
                Center(child: Text(currentProfile.name.isEmpty ? 'QORZ Customer' : currentProfile.name, style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w800))),
                const SizedBox(height: 16),
                _profileRow('Name', currentProfile.name.isEmpty ? 'Not added' : currentProfile.name, () async {
                  final value = await _profileInput('Edit name', currentProfile.name);
                  if (value == null || value.trim().isEmpty) return;
                  try { final p = await data.updateProfile(name: value.trim(), gender: currentProfile.gender, email: currentProfile.email); refresh(() => profile = p); if (mounted) setState(() => profileGender = p.gender.toLowerCase()); }
                  catch (e) { _notice(e.toString().replaceFirst('Exception: ', ''), error: true); }
                }),
                _profileRow('Gender', currentProfile.gender.isEmpty ? 'Select gender' : currentProfile.gender.toUpperCase(), () async {
                  final choice = await showModalBottomSheet<String>(context: ctx, builder: (c) => SafeArea(child: Column(mainAxisSize: MainAxisSize.min, children: [
                    ListTile(leading: const Icon(Icons.male), title: const Text('Male'), onTap: () => Navigator.pop(c, 'male')),
                    ListTile(leading: const Icon(Icons.female), title: const Text('Female'), onTap: () => Navigator.pop(c, 'female')),
                  ])));
                  if (choice == null) return;
                  try { final p = await data.updateProfile(name: currentProfile.name, gender: choice, email: currentProfile.email); refresh(() => profile = p); if (mounted) setState(() => profileGender = p.gender.toLowerCase()); }
                  catch (e) { _notice(e.toString().replaceFirst('Exception: ', ''), error: true); }
                }),
                _profileRow('Phone number', currentProfile.phone, () async {
                  final old = currentProfile.phone.replaceAll(RegExp(r'\D'), '');
                  final input = await _profileInput('New mobile number', old.length >= 10 ? old.substring(old.length - 10) : '', keyboard: TextInputType.phone);
                  if (input == null) return;
                  final digits = input.replaceAll(RegExp(r'\D'), '');
                  if (!RegExp(r'^[6-9][0-9]{9}$').hasMatch(digits)) { _notice('Enter a valid 10-digit Indian mobile number.', error: true); return; }
                  if (digits == old || (old.length >= 10 && digits == old.substring(old.length - 10))) { _notice('This is already your registered number.'); return; }
                  try {
                    await data.requestPhoneChange(digits);
                    final otp = await _profileInput('Enter 6-digit OTP sent to +91 $digits', '', keyboard: TextInputType.number);
                    if (otp == null) return;
                    final p = await data.verifyPhoneChange(phoneDigits: digits, otp: otp.trim());
                    refresh(() => profile = p); if (mounted) setState(() => profileGender = p.gender.toLowerCase());
                    _notice('Phone number verified successfully.');
                  } catch (e) { _notice(e.toString().replaceFirst('Exception: ', ''), error: true); }
                }, trailing: currentProfile.phoneVerified ? const Text('VERIFIED', style: TextStyle(color: Colors.green, fontWeight: FontWeight.w800)) : const Text('NOT VERIFIED', style: TextStyle(color: qorzRed, fontWeight: FontWeight.w800))),
                _profileRow('Email ID', currentProfile.email ?? 'Not added', () async {
                  final input = await _profileInput('Email address', currentProfile.email ?? '', keyboard: TextInputType.emailAddress);
                  if (input == null) return;
                  final email = input.trim();
                  if (email.isNotEmpty && !RegExp(r'^[^\s@]+@[^\s@]+\.[^\s@]+$').hasMatch(email)) { _notice('Enter a valid email address.', error: true); return; }
                  try { final p = await data.updateProfile(name: currentProfile.name, gender: currentProfile.gender, email: email); refresh(() => profile = p); if (mounted) setState(() => profileGender = p.gender.toLowerCase()); }
                  catch (e) { _notice(e.toString().replaceFirst('Exception: ', ''), error: true); }
                }),
              ],
            ]),
            );
          },
        ),
      ),
    );
  }

  Future<String?> _profileInput(String title, String initial, {TextInputType keyboard = TextInputType.text}) async {
    final controller = TextEditingController(text: initial);
    final result = await showDialog<String>(context: context, builder: (ctx) => AlertDialog(
      title: Text(title),
      content: TextField(controller: controller, autofocus: true, keyboardType: keyboard, decoration: const InputDecoration(border: OutlineInputBorder())),
      actions: [
        TextButton(onPressed: () => Navigator.pop(ctx), child: const Text('Cancel')),
        FilledButton(onPressed: () => Navigator.pop(ctx, controller.text), child: const Text('Continue')),
      ],
    ));
    controller.dispose();
    return result;
  }

  Widget _profileRow(String label, String value, VoidCallback edit, {Widget? trailing}) => ListTile(
    contentPadding: EdgeInsets.zero,
    title: Text(label, style: const TextStyle(fontSize: 11, color: Color(0xFF786F66))),
    subtitle: Text(value, style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w700, color: qorzInk)),
    trailing: Row(mainAxisSize: MainAxisSize.min, children: [
      if (trailing != null) trailing,
      TextButton(onPressed: edit, child: const Text('EDIT', style: TextStyle(color: qorzOrange))),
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

  Future<void> _showNotifications() async {
    await _loadBookings();
    if (!mounted) return;
    showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      backgroundColor: Colors.transparent,
      builder: (sheetContext) => DraggableScrollableSheet(
        initialChildSize: .62, minChildSize: .4, maxChildSize: .9,
        builder: (context, controller) => Container(
          decoration: const BoxDecoration(color: Colors.white, borderRadius: BorderRadius.vertical(top: Radius.circular(26))),
          child: ListView(controller: controller, padding: const EdgeInsets.fromLTRB(22, 22, 22, 30), children: [
            const Text('Notifications', style: TextStyle(fontSize: 22, fontWeight: FontWeight.w900, color: qorzInk)),
            const SizedBox(height: 6),
            const Text('Your latest ride updates', style: TextStyle(fontSize: 12, color: Color(0xFF786F66))),
            const SizedBox(height: 16),
            if (tripsError != null)
              Text(tripsError!, style: const TextStyle(color: qorzRed))
            else if (bookings.isEmpty)
              const Center(child: Padding(
                padding: EdgeInsets.symmetric(vertical: 28),
                child: Column(children: [
                  Icon(Icons.notifications_none_rounded, size: 42, color: qorzOrange),
                  SizedBox(height: 10),
                  Text("You're all caught up", style: TextStyle(color: qorzInk, fontWeight: FontWeight.w700)),
                  SizedBox(height: 4),
                  Text('New booking updates will appear here.', textAlign: TextAlign.center, style: TextStyle(color: Color(0xFF786F66), fontSize: 12)),
                ]),
              ))
            else
              ...bookings.map((b) => ListTile(
                contentPadding: EdgeInsets.zero,
                leading: CircleAvatar(
                  backgroundColor: b.isCancelled ? const Color(0xFFFFEEEE) : const Color(0xFFFFE8D4),
                  child: Icon(b.isCancelled ? Icons.cancel_outlined : b.isCompleted ? Icons.check_circle_outline : Icons.directions_car_rounded,
                    color: b.isCancelled ? qorzRed : qorzOrange),
                ),
                title: Text('Booking ${b.code.isEmpty ? b.id : b.code} • ${_bookingDisplayStatus(b)}',
                  style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w800, color: qorzInk)),
                subtitle: Text('${b.pickup} → ${b.dropoff}\n${_dateTime(b.createdAt)}',
                  maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 11)),
                onTap: () {
                  Navigator.of(sheetContext).pop();
                  _showBookingDetails(b);
                },
              )),
          ]),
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

  String _bookingDisplayStatus(CustomerBooking booking) {
    if (booking.details['booking_mode'] == 'advance' && ['requested', 'searching'].contains(booking.status.toLowerCase())) {
      return 'ADVANCE • ARRANGING HERO';
    }
    return _bookingStatus(booking.status);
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
                trailing: Text(_bookingDisplayStatus(b), style: TextStyle(fontSize: 9, fontWeight: FontWeight.w900, color: b.isCancelled ? qorzRed : b.isCompleted ? const Color(0xFF23834A) : qorzOrange)),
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
                child: Text(_bookingDisplayStatus(b), style: TextStyle(fontWeight: FontWeight.w900, color: cancelled ? qorzRed : completed ? const Color(0xFF23834A) : qorzOrange)),
              ),
              const SizedBox(height: 12),
              _bookingDetailRow('Booking ID', b.code.isEmpty ? b.id : b.code),
              _bookingDetailRow('Booking date & time', _dateTime(b.createdAt)),
              _bookingDetailRow('Pickup location', b.pickup),
              _bookingDetailRow('Drop location', b.dropoff),
              if (b.scheduledAt != null) _bookingDetailRow('Scheduled pickup', _dateTime(b.scheduledAt)),
              if (!cancelled && !completed) ...[
                const SizedBox(height: 14),
                Row(children: [
                  Expanded(child: FilledButton.icon(
                    onPressed: () { Navigator.pop(dialogContext); _showLiveTracking(b); },
                    icon: const Icon(Icons.location_searching_rounded, size: 17),
                    label: const Text('LIVE TRACKING'),
                    style: FilledButton.styleFrom(backgroundColor: qorzOrange),
                  )),
                  const SizedBox(width: 8),
                  if (_bookingCanCancel(b)) Expanded(child: OutlinedButton(
                    onPressed: () { Navigator.pop(dialogContext); _cancelBooking(b); },
                    child: const Text('CANCEL'),
                  )) else if (['driver_arrived', 'arrived'].contains(b.status.toLowerCase())) Expanded(child: OutlinedButton(
                    onPressed: () => _callNumber('8147004744'),
                    child: const Text('CALL SUPPORT'),
                  )),
                ]),
              ],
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
    final active = label == 'Cab' ? service == 'Cab' : service == label;
    return Expanded(child: InkWell(
      borderRadius: BorderRadius.circular(16),
      onTap: () {
        if (label == 'Seat Sharing' && selectedPickup != null && selectedDrop != null && !_seatSharingEligible) {
          _notice('Please select a different service. Seat Sharing is available only for Airport and Outstation trips.', error: true);
          return;
        }
        setState(() {
          service = label;
          if (label != 'Cab') rentalPackage = false;
        });
      },
      child: AnimatedContainer(
        duration: const Duration(milliseconds: 180),
        padding: const EdgeInsets.symmetric(vertical: 12, horizontal: 4),
        constraints: const BoxConstraints(minHeight: 78),
        decoration: BoxDecoration(
          gradient: LinearGradient(
            begin: Alignment.topCenter,
            end: Alignment.bottomCenter,
            colors: active
                ? [const Color(0xFFFFF4E6), const Color(0xFFFFDDBB)]
                : [Colors.white, const Color(0xFFFFF8EF)],
          ),
          borderRadius: BorderRadius.circular(16),
          border: Border.all(color: active ? qorzOrange : const Color(0xFFE8DCCF), width: active ? 1.7 : 1),
          boxShadow: [
            BoxShadow(color: active ? qorzOrange.withValues(alpha: .16) : const Color(0x12000000), blurRadius: active ? 16 : 9, offset: const Offset(0, 6)),
            const BoxShadow(color: Colors.white, blurRadius: 2, offset: Offset(-1, -1)),
          ],
        ),
        child: Column(children: [
          Icon(icon, color: active ? qorzOrange : const Color(0xFF786F66), size: 23),
          const SizedBox(height: 5),
          Text(label, style: TextStyle(fontSize: 11, fontWeight: FontWeight.w800, color: active ? qorzOrange : qorzInk)),
        ]),
      ),
    ));
  }

  Widget _locationField(String label, IconData icon, TextEditingController controller, bool isPickup) {
    final suggestions = isPickup ? pickupSuggestions : dropSuggestions;
    final focusNode = isPickup ? _pickupFocus : _dropFocus;
    final focused = isPickup ? _pickupFocused : _dropFocused;
    final showInitialActions = focused && controller.text.trim().isEmpty;
    return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
      TextField(
        controller: controller,
        focusNode: focusNode,
        textInputAction: TextInputAction.next,
        onTap: () => setState(() {
          if (isPickup) _pickupFocused = true;
          else _dropFocused = true;
        }),
        onChanged: (value) {
          setState(() {
            if (isPickup) {
              selectedPickup = null; _pickupSearchTimer?.cancel();
              if (value.trim().length < 2) pickupSuggestions = [];
              else _pickupSearchTimer = Timer(const Duration(milliseconds: 300), () => _searchPlaces(value, true));
            } else {
              selectedDrop = null; _dropSearchTimer?.cancel();
              if (value.trim().length < 2) dropSuggestions = [];
              else _dropSearchTimer = Timer(const Duration(milliseconds: 300), () => _searchPlaces(value, false));
            }
            routeKm = null;
            routeMinutes = null;
            routeLoading = false;
            routePoints = [];
          });
        },
        decoration: InputDecoration(
          labelText: label, prefixIcon: Icon(icon, color: qorzOrange, size: 20),
          filled: true, fillColor: Colors.white,
          border: OutlineInputBorder(borderRadius: BorderRadius.circular(15), borderSide: const BorderSide(color: Color(0xFFECE2D7))),
          enabledBorder: OutlineInputBorder(borderRadius: BorderRadius.circular(15), borderSide: const BorderSide(color: Color(0xFFECE2D7))),
          focusedBorder: OutlineInputBorder(borderRadius: BorderRadius.circular(15), borderSide: const BorderSide(color: qorzOrange, width: 1.5)),
        ),
      ),
      if (showInitialActions) Container(
        margin: const EdgeInsets.only(top: 5), padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 5),
        decoration: BoxDecoration(color: Colors.white, borderRadius: BorderRadius.circular(14),
          border: Border.all(color: const Color(0xFFECE2D7)),
          boxShadow: const [BoxShadow(color: Color(0x10000000), blurRadius: 7, offset: Offset(0, 3))]),
        child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          if (savedLocations.isNotEmpty) ...[
            const Padding(padding: EdgeInsets.fromLTRB(5, 4, 5, 2), child: Text('SAVED LOCATIONS', style: TextStyle(fontSize: 9, letterSpacing: .8, fontWeight: FontWeight.w900, color: Color(0xFF8B8178)))),
            ...savedLocations.take(4).map((row) {
              final place = row['place'] is Map ? Map<String, dynamic>.from(row['place'] as Map) : <String, dynamic>{};
              final label = (place['label'] ?? row['label'] ?? place['name'] ?? '').toString();
              if (label.isEmpty) return const SizedBox.shrink();
              return ListTile(dense: true, visualDensity: VisualDensity.compact, contentPadding: const EdgeInsets.symmetric(horizontal: 4),
                leading: const Icon(Icons.bookmark_rounded, color: qorzOrange, size: 18),
                title: Text(label, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w700)),
                onTap: () {
                  final chosen = {...place, 'label': label}; controller.text = label;
                  setState(() {
                    if (isPickup) { selectedPickup = chosen; pickupSuggestions = []; }
                    else { selectedDrop = chosen; dropSuggestions = []; }
                    routeKm = null; routeMinutes = null; routePoints = [];
                  });
                  focusNode.unfocus(); _calculateRoadRoute();
                });
            }),
          ],
          ListTile(dense: true, visualDensity: VisualDensity.compact, contentPadding: const EdgeInsets.symmetric(horizontal: 4),
            leading: const Icon(Icons.my_location_rounded, color: qorzOrange, size: 18),
            title: Text(locationBusy ? 'Getting current location…' : 'Use current location', style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w800)),
            onTap: locationBusy ? null : () => _useCurrentLocation(isPickup)),
          ListTile(dense: true, visualDensity: VisualDensity.compact, contentPadding: const EdgeInsets.symmetric(horizontal: 4),
            leading: const Icon(Icons.map_outlined, color: qorzOrange, size: 18),
            title: const Text('Choose on map', style: TextStyle(fontSize: 11, fontWeight: FontWeight.w800)),
            onTap: () => _chooseMapPin(isPickup)),
        ]),
      ),
      if (suggestions.isNotEmpty) Container(
        margin: const EdgeInsets.only(top: 5), constraints: const BoxConstraints(maxHeight: 180),
        decoration: BoxDecoration(color: Colors.white, borderRadius: BorderRadius.circular(14), border: Border.all(color: const Color(0xFFECE2D7))),
        child: ListView.separated(
          shrinkWrap: true, padding: EdgeInsets.zero, itemCount: suggestions.length,
          separatorBuilder: (_, __) => const Divider(height: 1),
          itemBuilder: (context, index) {
            final place = suggestions[index];
            return ListTile(
              dense: true, leading: const Icon(Icons.location_on_outlined, color: qorzOrange, size: 19),
              title: Text(place['label'] as String, maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w600)),
              onTap: () {
                controller.text = place['label'] as String;
                setState(() {
                  if (isPickup) { selectedPickup = place; pickupSuggestions = []; }
                  else { selectedDrop = place; dropSuggestions = []; }
                });
                focusNode.unfocus();
                _calculateRoadRoute();
              },
            );
          },
        ),
      ),
    ]);
  }

  Future<void> _searchPlaces(String query, bool isPickup) async {
    try {
      final uri = Uri.https('photon.komoot.io', '/api/', {'q': query.trim(), 'limit': '8', 'lang': 'en'});
      final response = await http.get(uri, headers: {'Accept': 'application/json', 'User-Agent': 'QORZ-Customer-App/1.0'}).timeout(const Duration(seconds: 12));
      if (response.statusCode != 200) return;
      final features = (jsonDecode(response.body) as Map<String, dynamic>)['features'] as List<dynamic>? ?? [];
      final places = <Map<String, dynamic>>[];
      for (final feature in features) {
        if (feature is! Map) continue;
        final properties = Map<String, dynamic>.from(feature['properties'] as Map? ?? {});
        final country = (properties['country'] ?? '').toString();
        if (country.isNotEmpty && country.toLowerCase() != 'india') continue;
        final coordinates = (feature['geometry'] as Map?)?['coordinates'] as List<dynamic>?;
        if (coordinates == null || coordinates.length < 2) continue;
        final name = (properties['name'] ?? properties['street'] ?? '').toString();
        final city = (properties['city'] ?? properties['district'] ?? properties['county'] ?? '').toString();
        final state = (properties['state'] ?? '').toString();
        final label = [name, city, state].where((v) => v.trim().isNotEmpty).toSet().join(', ');
        if (label.isEmpty) continue;
        places.add({'label': label, 'lat': (coordinates[1] as num).toDouble(), 'lon': (coordinates[0] as num).toDouble(), 'city': city, 'state': state});
      }
      if (!mounted) return;
      setState(() {
        if (isPickup && pickup.text.trim() == query.trim()) pickupSuggestions = places;
        if (!isPickup && destination.text.trim() == query.trim()) dropSuggestions = places;
      });
    } catch (_) {
      if (!mounted) return;
      setState(() { if (isPickup) pickupSuggestions = []; else dropSuggestions = []; });
    }
  }

  void _swapLocations() {
    final oldPickupText = pickup.text;
    final oldPickup = selectedPickup;
    setState(() {
      pickup.text = destination.text;
      destination.text = oldPickupText;
      selectedPickup = selectedDrop;
      selectedDrop = oldPickup;
      pickupSuggestions = [];
      dropSuggestions = [];
      routeKm = null;
      routeMinutes = null;
    });
    _calculateRoadRoute();
  }

  List<LatLng> _decodeRoute(String encoded) {
    final points = <LatLng>[]; var index = 0, lat = 0, lon = 0;
    while (index < encoded.length) {
      var result = 0, shift = 0, byte = 0;
      do { byte = encoded.codeUnitAt(index++) - 63; result |= (byte & 0x1f) << shift; shift += 5; } while (byte >= 0x20 && index < encoded.length);
      final dLat = (result & 1) != 0 ? ~(result >> 1) : (result >> 1); lat += dLat;
      result = 0; shift = 0;
      do { byte = encoded.codeUnitAt(index++) - 63; result |= (byte & 0x1f) << shift; shift += 5; } while (byte >= 0x20 && index < encoded.length);
      final dLon = (result & 1) != 0 ? ~(result >> 1) : (result >> 1); lon += dLon;
      points.add(LatLng(lat / 1e5, lon / 1e5));
    }
    return points;
  }

  Future<void> _showRouteMap() async {
    if (routePoints.isEmpty) return;
    final bounds = LatLngBounds.fromPoints(routePoints);
    final controller = MapController();
    await showModalBottomSheet<void>(context: context, isScrollControlled: true, backgroundColor: Colors.white, builder: (ctx) => SizedBox(height: MediaQuery.of(ctx).size.height * .78, child: Column(children: [
      Padding(padding: const EdgeInsets.all(14), child: Text('${routeKm?.toStringAsFixed(1)} km • ${routeMinutes?.round()} min', style: const TextStyle(fontWeight: FontWeight.w900, fontSize: 16))),
      Expanded(child: FlutterMap(mapController: controller, options: MapOptions(initialCameraFit: CameraFit.bounds(bounds: bounds, padding: const EdgeInsets.all(35)), initialZoom: 12), children: [
        TileLayer(urlTemplate: 'https://tile.openstreetmap.org/{z}/{x}/{y}.png', userAgentPackageName: 'in.qorz.customer'),
        PolylineLayer(polylines: [Polyline(points: routePoints, strokeWidth: 5, color: qorzOrange)]),
        MarkerLayer(markers: [Marker(point: routePoints.first, width: 34, height: 34, child: const Icon(Icons.trip_origin, color: Colors.green, size: 28)), Marker(point: routePoints.last, width: 34, height: 34, child: const Icon(Icons.location_pin, color: qorzRed, size: 34))]),
      ])),
      SafeArea(child: TextButton(onPressed: () => Navigator.pop(ctx), child: const Text('CLOSE'))),
    ])));
  }
  Future<void> _calculateRoadRoute() async {
    final from = selectedPickup; final to = selectedDrop;
    if (from == null || to == null) { if (mounted) setState(() { routeKm = null; routeMinutes = null; routePoints = []; routeLoading = false; }); return; }
    if ((from['lat'] as num?) == null || (from['lon'] as num?) == null || (to['lat'] as num?) == null || (to['lon'] as num?) == null) return;
    final requestId = ++_routeRequestId;
    setState(() { routeLoading = true; routeKm = null; routeMinutes = null; routePoints = []; });
    try {
      final coordinates = '${from['lon']},${from['lat']};${to['lon']},${to['lat']}';
      final uri = Uri.https('router.project-osrm.org', '/route/v1/driving/$coordinates', {'overview': 'full', 'geometries': 'polyline', 'steps': 'false'});
      final response = await http.get(uri).timeout(const Duration(seconds: 15));
      if (response.statusCode != 200) throw Exception('Route service unavailable');
      final body = jsonDecode(response.body) as Map<String, dynamic>;
      final routes = body['routes'] as List<dynamic>? ?? [];
      if (routes.isEmpty) throw Exception('No road route found');
      final route = routes.first as Map<String, dynamic>;
      if (!mounted || requestId != _routeRequestId || !identical(from, selectedPickup) || !identical(to, selectedDrop)) return;
      setState(() { routeKm = (route['distance'] as num).toDouble() / 1000; routeMinutes = (route['duration'] as num).toDouble() / 60; routePoints = _decodeRoute(route['geometry']?.toString() ?? ''); driverTripArea = _isCityTrip(from, to) ? 'city' : 'outstation'; });
    } catch (_) {
      if (mounted && requestId == _routeRequestId) _notice('Could not calculate the road route. Please try again.', error: true);
    } finally {
      if (mounted && requestId == _routeRequestId) setState(() => routeLoading = false);
    }
  }}
