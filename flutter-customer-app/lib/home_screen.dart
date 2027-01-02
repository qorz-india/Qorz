import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:pdf/pdf.dart';
import 'package:pdf/widgets.dart' as pw;
import 'package:file_saver/file_saver.dart';
import 'package:url_launcher/url_launcher.dart';
import 'package:share_plus/share_plus.dart';
import 'package:font_awesome_flutter/font_awesome_flutter.dart';
import 'dart:convert';
import 'dart:async';
import 'dart:math' as math;
import 'package:http/http.dart' as http;
import 'package:geolocator/geolocator.dart';
import 'package:latlong2/latlong.dart';
import 'main.dart';
import 'design_system.dart';
import 'login_screen.dart';
import 'customer_data_service.dart';
import 'customer_startup_cache.dart';
import 'customer_rating_service.dart';
import 'booking_chat_sheet.dart';
import 'chat_unread_service.dart';
import 'customer_push_service.dart';
import 'booking_fare_calculator.dart';
import 'qorz_map_view.dart';

class HomeScreen extends StatefulWidget {
  const HomeScreen({super.key});
  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> with WidgetsBindingObserver {
  static const storage = FlutterSecureStorage();
  String? _routeError;
  final scaffoldKey = GlobalKey<ScaffoldState>();
  final pickup = TextEditingController();
  final destination = TextEditingController();
  final pickupNote = TextEditingController();
  final ScrollController _homeScrollController = ScrollController();
  final FocusNode _pickupFocus = FocusNode();
  final FocusNode _dropFocus = FocusNode();
  bool _pickupFocused = false, _dropFocused = false;
  final PageController _promotionController = PageController(viewportFraction: 1);
  Timer? _promotionTimer;
  Timer? _currentLocationRefreshTimer;
  bool _bookingRefreshQueued = false;
  Future<void> Function()? _activeTrackingRefresh;
  final Map<String, BookingRealtimeWatch> _activeBookingWatches = {};
  final Set<String> _shownCompletedBills = {};
  final Set<String> _cancellingBookings = {};
  bool _autoPickupLocation = true;
  int _promotionIndex = 0;
  Timer? _pickupSearchTimer, _dropSearchTimer;
  int _pickupSearchRequestId = 0, _dropSearchRequestId = 0;
  final Map<String, List<Map<String, dynamic>>> _locationSearchCache = {};
  Position? _cachedSearchPosition;
  List<Map<String, dynamic>> pickupSuggestions = [], dropSuggestions = [];
  bool pickupSearchBusy = false, dropSearchBusy = false;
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
  TimeOfDay? driverStartTime;
  DateTime? driverEndDate;
  DateTime? scheduledAt;
  DateTime? seatShareDepartureAt;
  int seatShareSeats = 1;
  int tab = 0;
  int _homeTabRequest = 0;

  Future<void> _openHomeTab(int index, Future<void> Function() open) async {
    final request = ++_homeTabRequest;
    setState(() => tab = index);
    try {
      await open();
    } finally {
      if (mounted && request == _homeTabRequest) setState(() => tab = 0);
    }
  }
  int? pressedNavIndex;
  final data = CustomerDataService();
  List<Map<String, dynamic>> _autoTariffs = [];
  bool _autoTariffsLoading = true;
  bool bookingBusy = false, tripsBusy = false;
  List<CustomerBooking> bookings = [];
  Map<String, int> _chatUnreadCounts = {};
  bool _chatUnreadRefreshing = false;
  int get _chatUnreadTotal => _chatUnreadCounts.values.fold(0, (total, count) => total + count);
  final Set<String> _shownAdvanceAssignmentBookings = {};
  String? tripsError;
  String profileGender = '';
  CustomerProfile? _drawerProfile;
  bool _drawerProfileLoading = true;
  bool _exitDialogOpen = false;
  List<Map<String, dynamic>> savedLocations = [];
  List<LatLng> routePoints = [];
  bool locationBusy = false;
  bool _locationPermissionPrompted = false;
  bool _profilePromptChecked = false;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    CustomerPushService.instance.initialize(
      onNotificationTap: (payload) {
        if (!mounted) return;
        final bookingId = payload['booking_id']?.toString();
        final isChatMessage = payload['type']?.toString() == 'chat_message';
        // Announcements/offers/coupons have no booking ID; show their message directly.
        if (bookingId == null || bookingId.isEmpty) {
          final title = payload['title']?.toString() ?? 'QORZ update';
          final body = payload['body']?.toString() ?? payload['message']?.toString() ?? '';
          showDialog<void>(
            context: context,
            builder: (dialogContext) => AlertDialog(
              title: Text(title),
              content: Text(body),
              actions: [TextButton(
                onPressed: () => Navigator.of(dialogContext).pop(),
                child: const Text('OK'),
              )],
            ),
          );
          return;
        }
        setState(() => tab = 1);
        _loadBookings().then((_) {
          if (!mounted) return;
          CustomerBooking? target;
          for (final booking in bookings) {
            if (booking.id == bookingId) { target = booking; break; }
          }
          if (target == null) return;
          final bookingTarget = target;
          WidgetsBinding.instance.addPostFrameCallback((_) {
            if (!mounted) return;
            _showLiveTracking(bookingTarget);
            if (isChatMessage && bookingTarget.assignedDriverId != null && bookingTarget.assignedDriverId!.isNotEmpty) {
              Future<void>.delayed(const Duration(milliseconds: 500), () {
                if (!mounted) return;
                showModalBottomSheet<void>(
                  context: context, useRootNavigator: true, isScrollControlled: true,
                  builder: (_) => BookingChatSheet(bookingId: bookingTarget.id),
                ).then((_) => _refreshChatUnreadCounts());
              });
            }
          });
        });
      },
    ).catchError((_) {});
    WidgetsBinding.instance.addPostFrameCallback((_) => _promptForProfileIfNeeded());
    _pickupFocus.addListener(() {
      if (!mounted) return;
      if (!_pickupFocus.hasFocus) _pickupSearchTimer?.cancel();
      setState(() {
        _pickupFocused = _pickupFocus.hasFocus;
        if (!_pickupFocused) pickupSuggestions = [];
      });
    });
    _dropFocus.addListener(() {
      if (!mounted) return;
      if (!_dropFocus.hasFocus) _dropSearchTimer?.cancel();
      setState(() {
        _dropFocused = _dropFocus.hasFocus;
        if (!_dropFocused) dropSuggestions = [];
      });
    });
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted && selectedPickup == null && pickup.text.trim().isEmpty) {
        _useCurrentLocation(true, automatic: true);
      }
    });
    _loadBookings().then((_) {
      if (!mounted) return;
      final active = _activeTrackingBooking();
      if (active != null) {
        WidgetsBinding.instance.addPostFrameCallback((_) {
          if (mounted) _showLiveTracking(active);
        });
      }
    });
    _loadSavedLocations();
    _loadAutoTariffs();
    _loadProfileAvatar();
    _promotionTimer = Timer.periodic(const Duration(seconds: 4), (_) {
      if (!mounted || !_promotionController.hasClients || _pickupFocus.hasFocus || _dropFocus.hasFocus) return;
      _promotionIndex = (_promotionIndex + 1) % 5;
      _promotionController.animateToPage(_promotionIndex, duration: const Duration(milliseconds: 550), curve: Curves.easeInOut);
    });
  }


  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state != AppLifecycleState.resumed || !mounted) return;
    final refreshActiveTracking = _activeTrackingRefresh;
    if (refreshActiveTracking != null) {
      unawaited(refreshActiveTracking());
    } else if (!tripsBusy) {
      _loadBookings();
    }
    if (selectedPickup != null && selectedDrop != null && routeKm == null && !routeLoading) {
      _calculateRoadRoute();
    }
  }

  Future<void> _promptForProfileIfNeeded() async {
    if (_profilePromptChecked || !mounted) return;
    _profilePromptChecked = true;
    try {
      final profile = await data.ensureCustomerProfile();
      if (!mounted) return;
      setState(() { _drawerProfile = profile; profileGender = profile.gender.toLowerCase(); });
      if (profile.name.trim().isNotEmpty && profile.gender.isNotEmpty &&
          (profile.dateOfBirth ?? '').isNotEmpty) return;
      await _showProfileSetup(profile);
    } catch (e) {
      if (mounted) _notice('Could not load your profile. Please open Profile and try again: ${e.toString().replaceFirst('Exception: ', '')}');
    }
  }

  Future<void> _showProfileSetup(CustomerProfile profile) async {
    final name = TextEditingController(text: profile.name);
    final email = TextEditingController(text: profile.email ?? '');
    var gender = profile.gender;
    DateTime? dob = profile.dateOfBirth == null ? null : DateTime.tryParse(profile.dateOfBirth!);
    var saving = false;
    String? validation;
    bool hasAnyDetails() => name.text.trim().isNotEmpty || gender.isNotEmpty || dob != null || email.text.trim().isNotEmpty;
    final saved = await showDialog<bool>(
      context: context,
      barrierDismissible: false,
      builder: (dialogContext) => StatefulBuilder(builder: (dialogContext, refresh) {
        final canSkip = !hasAnyDetails();
        final dobLabel = dob == null ? 'Select date of birth' : '${dob!.day.toString().padLeft(2, '0')}/${dob!.month.toString().padLeft(2, '0')}/${dob!.year}';
        return AlertDialog(
          shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(24)),
          title: const Text('Complete your profile', style: TextStyle(fontWeight: FontWeight.w900, color: qorzInk)),
          content: SingleChildScrollView(child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              const Text('Add your details for a better QORZ experience. You can skip now and complete them later.'),
              const SizedBox(height: 16),
              TextField(controller: name, textCapitalization: TextCapitalization.words,
                decoration: const InputDecoration(labelText: 'Full name', border: OutlineInputBorder()),
                onChanged: (_) => refresh(() => validation = null)),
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
                onPressed: saving ? null : () async {
                  final now = DateTime.now();
                  final picked = await showDatePicker(context: dialogContext,
                    initialDate: dob ?? DateTime(now.year - 25, now.month, now.day),
                    firstDate: DateTime(1900), lastDate: DateTime(now.year, now.month, now.day),
                    helpText: 'SELECT DATE OF BIRTH');
                  if (picked != null) refresh(() { dob = picked; validation = null; });
                },
                icon: const Icon(Icons.calendar_month_rounded, color: qorzOrange),
                label: Text(dobLabel, style: const TextStyle(color: qorzInk)),
              ),
              const SizedBox(height: 12),
              TextField(controller: email, keyboardType: TextInputType.emailAddress,
                decoration: const InputDecoration(labelText: 'Email ID (optional)', border: OutlineInputBorder()),
                onChanged: (_) => refresh(() => validation = null)),
              if (validation != null) Padding(padding: const EdgeInsets.only(top: 10),
                child: Text(validation!, style: const TextStyle(color: qorzRed, fontSize: 12))),
            ],
          )),
          actions: [
            if (canSkip) TextButton(onPressed: saving ? null : () => Navigator.pop(dialogContext, false), child: const Text('SKIP')),
            FilledButton(
              style: FilledButton.styleFrom(backgroundColor: qorzOrange),
              onPressed: saving ? null : () async {
                if (name.text.trim().isEmpty) { refresh(() => validation = 'Enter your name.'); return; }
                if (gender.isEmpty) { refresh(() => validation = 'Select your gender.'); return; }
                if (dob == null) { refresh(() => validation = 'Select your date of birth.'); return; }
                final mail = email.text.trim();
                if (mail.isNotEmpty && (!mail.contains('@') || !mail.contains('.'))) {
                  refresh(() => validation = 'Enter a valid email address or leave it blank.'); return;
                }
                refresh(() { saving = true; validation = null; });
                try {
                  final date = '${dob!.year.toString().padLeft(4, '0')}-${dob!.month.toString().padLeft(2, '0')}-${dob!.day.toString().padLeft(2, '0')}';
                  final updated = await data.saveProfile(name: name.text.trim(), gender: gender,
                    dateOfBirth: date, email: mail.isEmpty ? null : mail);
                  if (!mounted) return;
                  setState(() { _drawerProfile = updated; profileGender = updated.gender.toLowerCase(); });
                  Navigator.pop(dialogContext, true);
                  _notice('Profile saved successfully.');
                } catch (e) {
                  refresh(() { saving = false; validation = e.toString().replaceFirst('Exception: ', ''); });
                }
              },
              child: saving ? const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2, color: Colors.white)) : const Text('CONFIRM'),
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
      final cached = await CustomerStartupCache.takeSavedLocations();
      final rows = cached ?? await data.loadSavedLocations();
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

  Future<void> _useCurrentLocation(bool isPickup, {bool automatic = false}) async {
    if (locationBusy) return;
    setState(() => locationBusy = true);
    try {
      var permission = await Geolocator.checkPermission();
      if (permission == LocationPermission.denied && !_locationPermissionPrompted) {
        _locationPermissionPrompted = true;
        permission = await Geolocator.requestPermission();
      }
      if (permission == LocationPermission.denied || permission == LocationPermission.deniedForever) {
        throw Exception('Allow location permission in Settings to use your current location.');
      }
      if (!await Geolocator.isLocationServiceEnabled()) throw Exception('Turn on device location and try again.');
      Position? pos = _cachedSearchPosition;
      final isFresh = (Position? value) => value != null &&
          DateTime.now().difference(value.timestamp).inMinutes.abs() <= 5;
      if (!isFresh(pos)) pos = await Geolocator.getLastKnownPosition();
      if (!isFresh(pos)) {
        pos = await Geolocator.getCurrentPosition(locationSettings: const LocationSettings(
          accuracy: LocationAccuracy.medium, timeLimit: Duration(seconds: 8),
        ));
      }
      if (pos == null) throw Exception('Current location is unavailable. Please try again.');
      _cachedSearchPosition = pos;
      final place = await _reverseGeocode(pos.latitude, pos.longitude);
      if (!mounted) return;
      if (automatic && !_autoPickupLocation) return;
      if (automatic && (selectedPickup != null && !_autoPickupLocation || pickup.text.trim().isNotEmpty && !_autoPickupLocation || _pickupFocus.hasFocus)) return;
      setState(() {
        if (isPickup) { pickup.text = place['label']; selectedPickup = place; pickupSuggestions = []; dropSuggestions = []; }
        else { destination.text = place['label']; selectedDrop = place; dropSuggestions = []; }
        routeKm = null; routeMinutes = null;
      });
      if (isPickup) {
        _autoPickupLocation = true;
        _startCurrentLocationRefresh();
        if (selectedDrop == null && destination.text.trim().length >= 2) {
          _searchPlaces(destination.text, false, force: true);
        }
      }
      (isPickup ? _pickupFocus : _dropFocus).unfocus();
      await _calculateRoadRoute();
    } catch (e) { if (mounted && !automatic) _notice(e.toString().replaceFirst('Exception: ', ''), error: true); }
    finally { if (mounted) setState(() => locationBusy = false); }
  }

  void _startCurrentLocationRefresh() {
    _currentLocationRefreshTimer?.cancel();
    if (!_autoPickupLocation || !mounted) return;
    _currentLocationRefreshTimer = Timer.periodic(const Duration(minutes: 5), (_) {
      if (!mounted || !_autoPickupLocation || _pickupFocus.hasFocus || locationBusy || pickup.text.trim().isEmpty) return;
      _useCurrentLocation(true, automatic: true);
    });
  }

  void _stopCurrentLocationRefresh() {
    _autoPickupLocation = false;
    _currentLocationRefreshTimer?.cancel();
    _currentLocationRefreshTimer = null;
  }

  Future<void> _chooseMapPin(bool isPickup) async {
    final current = isPickup ? selectedPickup : selectedDrop;
    late LatLng point;
    if (current != null) {
      point = LatLng((current['lat'] as num).toDouble(), (current['lon'] as num).toDouble());
    } else {
      Position? position = _cachedSearchPosition;
      try {
        position ??= await Geolocator.getLastKnownPosition();
        position ??= await Geolocator.getCurrentPosition(locationSettings: const LocationSettings(
          accuracy: LocationAccuracy.medium, timeLimit: Duration(seconds: 8),
        ));
      } catch (_) {
        // Never fall back to a hard-coded city; the user can still type an address.
      }
      if (position == null) {
        _notice('Current location is unavailable. Type the location or enable GPS to choose a map pin.', error: true);
        return;
      }
      _cachedSearchPosition = position;
      point = LatLng(position.latitude, position.longitude);
    }
    var zoomDelta = 0.0;
    var recenterToken = 0;
    final chosen = await showModalBottomSheet<LatLng>(context: context, useRootNavigator: true, isScrollControlled: true, backgroundColor: Colors.white, builder: (ctx) => SizedBox(height: MediaQuery.of(ctx).size.height * .82, child: Column(children: [
      Padding(padding: const EdgeInsets.all(12), child: Text(isPickup ? 'Pin your pickup location' : 'Pin your drop location', style: const TextStyle(fontWeight: FontWeight.w900, fontSize: 16))),
      Expanded(child: StatefulBuilder(builder: (ctx, refresh) => Stack(children: [
        Positioned.fill(child: QorzMapView(center: point, zoom: 14, zoomDelta: zoomDelta, recenterToken: recenterToken,
          onCameraMove: (position) { point = position; },
        )),
        const IgnorePointer(child: Center(child: Icon(Icons.location_pin, size: 46, color: qorzRed))),
        Positioned(right: 12, top: 12, child: Column(children: [
          FloatingActionButton.small(heroTag: 'pin-zoom-in', onPressed: () => refresh(() => zoomDelta += 1), child: const Icon(Icons.add)),
          const SizedBox(height: 8),
          FloatingActionButton.small(heroTag: 'pin-zoom-out', onPressed: () => refresh(() => zoomDelta -= 1), child: const Icon(Icons.remove)),
          const SizedBox(height: 8),
          FloatingActionButton.small(heroTag: 'pin-recenter', onPressed: () async {
            try {
              final position = await Geolocator.getCurrentPosition(locationSettings: const LocationSettings(accuracy: LocationAccuracy.high, timeLimit: Duration(seconds: 8)));
              point = LatLng(position.latitude, position.longitude);
              refresh(() => recenterToken++);
            } catch (_) { _notice('Current location is unavailable. Move the map to choose a pin.', error: true); }
          }, child: const Icon(Icons.my_location_rounded)),
        ])),
        Positioned(left: 12, bottom: 12, child: Container(padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6), decoration: BoxDecoration(color: Colors.white, borderRadius: BorderRadius.circular(10)), child: const Text('Drag map • Pin stays centred', style: TextStyle(fontSize: 11, fontWeight: FontWeight.w700)))),
      ]))),
      SafeArea(child: Padding(padding: const EdgeInsets.all(12), child: SizedBox(width: double.infinity, child: FilledButton(onPressed: () => Navigator.of(ctx).pop(point), child: const Text('USE THIS LOCATION'))))),
    ])));
    if (chosen == null || !mounted) return;
    try {
      final place = await _reverseGeocode(chosen.latitude, chosen.longitude);
      if (isPickup) _stopCurrentLocationRefresh();
      setState(() {
        if (isPickup) { pickup.text = place['label']; selectedPickup = place; dropSuggestions = []; }
        else { destination.text = place['label']; selectedDrop = place; }
        routeKm = null; routeMinutes = null;
      });
      if (isPickup && selectedDrop == null && destination.text.trim().length >= 2) {
        _searchPlaces(destination.text, false, force: true);
      }
      (isPickup ? _pickupFocus : _dropFocus).unfocus();
      await _calculateRoadRoute();
    } catch (e) { _notice(e.toString().replaceFirst('Exception: ', ''), error: true); }
  }
  Future<void> _loadProfileAvatar() async {
    try {
      final profile = await data.loadProfile();
      if (mounted) setState(() { _drawerProfile = profile; profileGender = profile.gender.toLowerCase(); });
    } catch (_) {
      // Keep the neutral fallback icon when profile data is not available.
    } finally {
      if (mounted) setState(() => _drawerProfileLoading = false);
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
    if (!mounted) return;
    if (tripsBusy) { _bookingRefreshQueued = true; return; }
    _bookingRefreshQueued = false;
    final previous = List<CustomerBooking>.from(bookings);
    if (mounted) setState(() { tripsBusy = true; tripsError = null; });
    try {
      final cached = await CustomerStartupCache.takeBookings();
      final rows = cached ?? await data.loadMyBookings();
      if (!mounted) return;
      setState(() => bookings = rows);
      _syncActiveBookingWatches(rows);
      unawaited(_refreshChatUnreadCounts(rows));
      if (_activeTrackingRefresh == null) {
        for (final row in rows) {
          CustomerBooking? before;
          for (final old in previous) {
            if (old.id == row.id) { before = old; break; }
          }
          if (before != null && !before.isCompleted && !before.isCancelled && row.isCompleted &&
              _shownCompletedBills.add(row.id)) {
            Future<void>.microtask(() { if (mounted) _showBill(row, alreadyMarked: true); });
          }
        }
      }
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
      if (mounted && _bookingRefreshQueued) {
        _bookingRefreshQueued = false;
        unawaited(_loadBookings());
      }
    }
  }
  void _syncActiveBookingWatches(List<CustomerBooking> rows) {
    final activeIds = rows.where((booking) =>
      !booking.isCompleted && !booking.isCancelled &&
      const ['accepted', 'assigned', 'driver_assigned', 'driver_arrived', 'arrived', 'trip_started', 'in_progress']
          .contains(booking.status.toLowerCase())
    ).map((booking) => booking.id).toSet();
    for (final entry in _activeBookingWatches.entries.toList()) {
      if (!activeIds.contains(entry.key) || _activeTrackingRefresh != null) {
        _activeBookingWatches.remove(entry.key);
        unawaited(entry.value.close());
      }
    }
    if (_activeTrackingRefresh != null) return;
    for (final id in activeIds) {
      if (_activeBookingWatches.containsKey(id)) continue;
      unawaited(_watchActiveBooking(id));
    }
  }

  Future<void> _watchActiveBooking(String bookingId) async {
    try {
      final watch = await data.watchBooking(bookingId, () {
        if (mounted && _activeTrackingRefresh == null) unawaited(_loadBookings());
      });
      final stillActive = bookings.any((booking) => booking.id == bookingId &&
          !booking.isCompleted && !booking.isCancelled);
      if (!mounted || !stillActive || _activeTrackingRefresh != null) {
        await watch.close();
        return;
      }
      final existing = _activeBookingWatches.putIfAbsent(bookingId, () => watch);
      if (!identical(existing, watch)) await watch.close();
    } catch (_) {
      // Booking status will refresh on the next app resume or active-trip event.
    }
  }

  Future<void> _refreshChatUnreadCounts([List<CustomerBooking>? source]) async {
    if (_chatUnreadRefreshing || !mounted) return;
    _chatUnreadRefreshing = true;
    final chat = ChatUnreadService();
    try {
      final candidates = (source ?? bookings).where((booking) =>
        !booking.isCancelled && booking.assignedDriverId != null && booking.assignedDriverId!.isNotEmpty
      ).toList(growable: false);
      final counts = await Future.wait(candidates.map((booking) async {
        try {
          return MapEntry(booking.id, await chat.unreadCount(booking.id, bookingCreatedAt: booking.createdAt));
        } catch (_) {
          return MapEntry(booking.id, _chatUnreadCounts[booking.id] ?? 0);
        }
      }));
      if (!mounted) return;
      setState(() => _chatUnreadCounts = Map.fromEntries(counts.where((entry) => entry.value > 0)));
    } finally {
      chat.dispose();
      _chatUnreadRefreshing = false;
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
      return driverTripArea == 'city' ? 299.0 : 1300.0 * _driverOutstationDays;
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

  Future<void> _loadAutoTariffs() async {
    try {
      final rows = await data.loadGovernmentAutoTariffs();
      if (mounted) setState(() { _autoTariffs = rows; _autoTariffsLoading = false; });
    } catch (_) {
      if (mounted) setState(() => _autoTariffsLoading = false);
    }
  }

  // Conservative service envelope; replace with authoritative city boundary before production.
  bool _insideBengaluruAuto(Map<String, dynamic> place) {
    final lat = num.tryParse(place['lat']?.toString() ?? '');
    final lon = num.tryParse(place['lon']?.toString() ?? '');
    if (lat == null || lon == null) return false;
    return lat >= 12.80 && lat <= 13.18 && lon >= 77.40 && lon <= 77.80;
  }

  Map<String, dynamic>? _autoTariff() {
    if (selectedPickup == null || selectedDrop == null || !_insideBengaluruAuto(selectedPickup!) || !_insideBengaluruAuto(selectedDrop!)) return null;
    final city = 'bengaluru';
    final state = 'karnataka';
    final date = _autoPickupDate();
    for (final row in _autoTariffs) {
      final effective = DateTime.tryParse(row['effective_from']?.toString() ?? '');
      if (effective == null || date.isBefore(effective) || (row['id'] != 'bengaluru' && row['state'].toString().toLowerCase() != state)) continue;
      final aliases = (row['city_aliases'] as List).map((e) => e.toString().toLowerCase());
      if (aliases.contains(city) || (row['id'] == 'bengaluru' && aliases.contains('*'))) return row;
    }
    return null;
  }

  DateTime _autoPickupDate() => bookingMode == 'advance' && scheduledAt != null ? scheduledAt! : DateTime.now();

  double _autoFare() {
    final tariff = _autoTariff();
    if (tariff == null || routeKm == null || routeKm! <= 0) return 0;
    final minKm = (num.tryParse(tariff['minimum_km'].toString()) ?? 0).toDouble();
    final base = (num.tryParse(tariff['minimum_fare'].toString()) ?? 0).toDouble();
    final rate = (num.tryParse(tariff['per_km'].toString()) ?? 0).toDouble();
    final date = _autoPickupDate();
    final start = (num.tryParse(tariff['night_start'].toString()) ?? 22).toInt(), end = (num.tryParse(tariff['night_end'].toString()) ?? 5).toInt();
    final night = start > end ? date.hour >= start || date.hour < end : date.hour >= start && date.hour < end;
    final multiplier = night ? (num.tryParse(tariff['night_multiplier'].toString()) ?? 1).toDouble() : 1.0;
    return double.parse(((base + math.max(0, routeKm! - minKm) * rate) * multiplier).toStringAsFixed(2));
  }

  double _fareForVehicle(String vehicle) {
    if (routeKm == null || selectedPickup == null || selectedDrop == null) return 0;
    if (service == 'Driver') return driverTripArea == 'city' ? 299.0 : 1300.0 * _driverOutstationDays;
    if (vehicle == 'Auto') return _autoFare();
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

  Widget _choicePill(String label, bool active, VoidCallback onTap, {IconData? icon}) {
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
          child: Center(child: icon == null
              ? Text(label, maxLines: 1, overflow: TextOverflow.ellipsis, textAlign: TextAlign.center,
                  style: TextStyle(color: active ? Colors.white : qorzInk, fontWeight: FontWeight.w900, fontSize: 11))
              : FittedBox(fit: BoxFit.scaleDown, child: Row(mainAxisSize: MainAxisSize.min, children: [
                  Icon(icon, size: 15, color: active ? Colors.white : qorzOrange),
                  const SizedBox(width: 4),
                  Text(label, maxLines: 1, overflow: TextOverflow.ellipsis,
                    style: TextStyle(color: active ? Colors.white : qorzInk, fontWeight: FontWeight.w900, fontSize: 10)),
                ]))),
        ),
      ),
    ));
  }

  Widget _routePreviewCard() {
    if (routePoints.isEmpty || routeKm == null || routeMinutes == null) return const SizedBox.shrink();
    return Container(
      margin: const EdgeInsets.only(top: 12),
      padding: const EdgeInsets.all(10),
      decoration: BoxDecoration(color: const Color(0xFFFFFCF8), borderRadius: BorderRadius.circular(20), border: Border.all(color: const Color(0xFFFFD9B8)), boxShadow: [BoxShadow(color: qorzOrange.withValues(alpha: .10), blurRadius: 16, offset: const Offset(0, 6))]),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        ClipRRect(
          borderRadius: BorderRadius.circular(14),
          child: SizedBox(height: 154, child: QorzMapView(
            center: LatLng((routePoints.first.latitude + routePoints.last.latitude) / 2, (routePoints.first.longitude + routePoints.last.longitude) / 2),
            zoom: 11.5, interactive: false, route: routePoints,
            markers: [QorzMapMarker(id: 'pickup', position: routePoints.first, color: const Color(0xFF23834A)), QorzMapMarker(id: 'drop', position: routePoints.last, color: qorzRed)],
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
    const vehicles = ['Auto', 'Hatchback', 'Sedan', 'Ertiga', 'Crysta'];
    final city = selectedPickup != null && selectedDrop != null && _isCityTrip(selectedPickup!, selectedDrop!);
    final airport = selectedPickup != null && selectedDrop != null && _isAirportRoute(selectedPickup!, selectedDrop!);
    final routeLabel = airport ? (city ? 'AIRPORT • CITY RATE' : 'AIRPORT • OUTSTATION RATE') : city ? 'CITY FARE' : 'OUTSTATION FARE';
    return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
      const SizedBox(height: 14),
      Row(children: [
        const Expanded(child: Text('Choose your cab', style: TextStyle(fontSize: 16, fontWeight: FontWeight.w900, color: qorzInk))),
        Text(routeLabel, style: const TextStyle(fontSize: 9, letterSpacing: .7, fontWeight: FontWeight.w800, color: QorzDesign.orange)),
      ]),
      const SizedBox(height: 5),
      ...vehicles.map((vehicle) {
        final active = selectedVehicle == vehicle;
        final fare = _fareForVehicle(vehicle);
        final subtitle = vehicle == 'Auto' ? 'Auto rickshaw • 3 seats' : vehicle == 'Hatchback' ? 'Compact • 4 seats' : vehicle == 'Sedan' ? 'Comfort • 4 seats' : vehicle == 'Ertiga' ? 'Family • 6 seats' : 'Premium • 6 seats';
        return GestureDetector(
          onTap: () {
            HapticFeedback.selectionClick();
            setState(() { selectedVehicle = vehicle; if (vehicle == 'Auto') rentalPackage = false; });
          },
          child: AnimatedContainer(
            duration: const Duration(milliseconds: 220),
            margin: const EdgeInsets.only(bottom: 8),
            padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
            decoration: BoxDecoration(color: active ? const Color(0xFFFFF5EC) : Colors.white, borderRadius: BorderRadius.circular(20), border: Border.all(color: active ? qorzOrange : QorzDesign.border, width: active ? 1.6 : 1), boxShadow: active ? [BoxShadow(color: qorzOrange.withValues(alpha: .10), blurRadius: 16, offset: const Offset(0, 6))] : const []),
            child: Row(children: [
              SizedBox(width: 96, height: 62, child: vehicle == 'Auto' ? Image.asset('assets/vehicles/autorikshaw_right_side_cutout.png', fit: BoxFit.contain, errorBuilder: (_, __, ___) => const Icon(Icons.electric_rickshaw_rounded, size: 38, color: qorzOrange)) : Image.asset(_vehicleAsset(vehicle), fit: BoxFit.contain, errorBuilder: (_, __, ___) => const Icon(Icons.local_taxi_rounded, size: 38, color: qorzOrange))),
              const SizedBox(width: 9),
              Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Text(BookingFareCalculator.displayName(vehicle), style: const TextStyle(fontWeight: FontWeight.w900, color: qorzInk, fontSize: 13)),
                Text(subtitle, style: const TextStyle(fontSize: 10, color: Color(0xFF786F66))),
              ])),
              Column(crossAxisAlignment: CrossAxisAlignment.end, children: [
                Text(fare > 0 ? '₹' + (vehicle == 'Auto' ? fare.toStringAsFixed(2) : fare.round().toString()) : vehicle == 'Auto' ? (routeKm == null ? 'CALCULATE ROUTE' : _autoTariffsLoading ? 'LOADING' : 'FARE ON REQUEST') : '—', style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w900, color: qorzOrange)),
                Text(active ? 'SELECTED' : 'SELECT', style: TextStyle(fontSize: 8, letterSpacing: .7, fontWeight: FontWeight.w800, color: active ? qorzOrange : QorzDesign.muted)),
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
  Widget _seatSharingBookingOptions() {
    Widget dateTimeTile(String title, String value, IconData icon, VoidCallback onTap) => Expanded(
      child: InkWell(onTap: onTap, borderRadius: BorderRadius.circular(15), child: Container(
        padding: const EdgeInsets.all(13),
        decoration: BoxDecoration(gradient: const LinearGradient(colors: [Colors.white, Color(0xFFFFF2E6)]),
          borderRadius: BorderRadius.circular(15), border: Border.all(color: const Color(0xFFFFD6B5)),
          boxShadow: const [BoxShadow(color: Color(0x16000000), blurRadius: 9, offset: Offset(0, 4))]),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Row(children: [Icon(icon, color: qorzOrange, size: 17), const SizedBox(width: 6), Text(title, style: const TextStyle(fontSize: 9, fontWeight: FontWeight.w900, color: Color(0xFF786F66)))]),
          const SizedBox(height: 7), Text(value, style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w900, color: qorzInk)),
        ]),
      )),
    );
    final departure = seatShareDepartureAt;
    return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
      const SizedBox(height: 14),
      const Text('DEPARTURE DETAILS', style: TextStyle(fontSize: 10, letterSpacing: .9, fontWeight: FontWeight.w900, color: Color(0xFF786F66))),
      const SizedBox(height: 7),
      Row(children: [
        dateTimeTile('DEPARTURE DATE', departure == null ? 'Choose date' : _dateOnly(departure), Icons.calendar_month_rounded, _selectSeatShareDate),
        const SizedBox(width: 8),
        dateTimeTile('DEPARTURE TIME', departure == null ? 'Choose time' : TimeOfDay.fromDateTime(departure).format(context), Icons.schedule_rounded, _selectSeatShareTime),
      ]),
      const SizedBox(height: 12),
      Container(padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
        decoration: BoxDecoration(gradient: const LinearGradient(colors: [Colors.white, Color(0xFFFFEEE0)]),
          borderRadius: BorderRadius.circular(16), border: Border.all(color: const Color(0xFFFFD6B5)),
          boxShadow: const [BoxShadow(color: Color(0x14000000), blurRadius: 8, offset: Offset(0, 3))]),
        child: Row(children: [
          const Expanded(child: Text('SEATS REQUIRED', style: TextStyle(fontSize: 11, fontWeight: FontWeight.w900, color: qorzInk))),
          IconButton(onPressed: seatShareSeats > 1 ? () => setState(() => seatShareSeats--) : null, icon: const Icon(Icons.remove_circle_rounded, color: qorzOrange)),
          Text('$seatShareSeats', style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w900, color: qorzOrange)),
          IconButton(onPressed: seatShareSeats < 6 ? () => setState(() => seatShareSeats++) : null, icon: const Icon(Icons.add_circle_rounded, color: qorzOrange)),
        ]),
      ),
    ]);
  }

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
      Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          const Text('WHEN DO YOU NEED IT?', style: TextStyle(fontSize: 9, letterSpacing: .6, fontWeight: FontWeight.w900, color: Color(0xFF786F66))),
          const SizedBox(height: 7),
          toggle('INSTANT', 'ADVANCE', bookingMode == 'advance', (v) => setState(() { bookingMode = v ? 'advance' : 'instant'; if (!v) scheduledAt = null; })),
        ])),
        const SizedBox(width: 8),
        if (service != 'Seat Sharing') Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          const Text('TRAVEL PREFERENCE', style: TextStyle(fontSize: 9, letterSpacing: .6, fontWeight: FontWeight.w900, color: Color(0xFF786F66))),
          const SizedBox(height: 7),
          toggle('NON-AC', 'AC', acPreference == 'AC', (v) => setState(() => acPreference = v ? 'AC' : 'Non-AC')),
        ])),
      ]),
      if (bookingMode == 'advance' && service != 'Seat Sharing') Padding(padding: const EdgeInsets.only(top: 8), child: OutlinedButton.icon(
        onPressed: _selectAdvanceSchedule, icon: const Icon(Icons.calendar_month_rounded, color: qorzOrange),
        label: Text(scheduledAt == null ? 'Select pickup date & time' : _dateTime(scheduledAt), style: const TextStyle(color: qorzInk, fontWeight: FontWeight.w800)))),
      if (service != 'Seat Sharing') ...[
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

  Future<void> _selectDriverTime() async {
    final picked = await showTimePicker(context: context, initialTime: driverStartTime ?? TimeOfDay.now());
    if (picked != null && mounted) setState(() => driverStartTime = picked);
  }

  Widget _driverSelectButton(String title, String value, IconData icon, VoidCallback onTap) => Expanded(
    child: InkWell(onTap: onTap, borderRadius: BorderRadius.circular(14), child: Container(
      height: 54, padding: const EdgeInsets.symmetric(horizontal: 10),
      decoration: BoxDecoration(gradient: const LinearGradient(colors: [Colors.white, Color(0xFFFFF1E5)]),
        borderRadius: BorderRadius.circular(14), border: Border.all(color: const Color(0xFFFFD6B5)),
        boxShadow: const [BoxShadow(color: Color(0x16000000), blurRadius: 8, offset: Offset(0, 3))]),
      child: Row(children: [
        Icon(icon, color: qorzOrange, size: 18), const SizedBox(width: 7),
        Expanded(child: Column(mainAxisAlignment: MainAxisAlignment.center, crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text(title, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 8, letterSpacing: .4, fontWeight: FontWeight.w900, color: Color(0xFF786F66))),
          Text(value, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w900, color: qorzInk)),
        ])),
        const Icon(Icons.keyboard_arrow_down_rounded, color: qorzOrange, size: 18),
      ]),
    )),
  );

  Future<void> _selectDriverVehicleType() async {
    const options = ['Hatchback', 'Sedan', 'SUV', 'Luxury'];
    final picked = await showModalBottomSheet<String>(
      context: context, backgroundColor: Colors.transparent,
      builder: (ctx) => Container(
        padding: const EdgeInsets.fromLTRB(18, 18, 18, 24),
        decoration: const BoxDecoration(color: Colors.white, borderRadius: BorderRadius.vertical(top: Radius.circular(24))),
        child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          const Text('SELECT VEHICLE TYPE', style: TextStyle(fontWeight: FontWeight.w900, fontSize: 15, color: qorzInk)),
          const SizedBox(height: 10),
          ...options.map((v) => ListTile(
            leading: Icon(v == 'Hatchback' ? Icons.directions_car_filled_rounded : v == 'Sedan' ? Icons.directions_car_rounded : v == 'SUV' ? Icons.airport_shuttle_rounded : Icons.car_rental_rounded, color: qorzOrange),
            title: Text(v, style: const TextStyle(fontWeight: FontWeight.w800)),
            trailing: driverVehicleType == v ? const Icon(Icons.check_circle_rounded, color: qorzOrange) : null,
            onTap: () => Navigator.pop(ctx, v),
          )),
        ]),
      ),
    );
    if (picked != null && mounted) setState(() => driverVehicleType = picked);
  }

  Future<void> _selectDriverTransmission() async {
    const options = ['Manual', 'Automatic'];
    final picked = await showModalBottomSheet<String>(
      context: context, backgroundColor: Colors.transparent,
      builder: (ctx) => Container(
        padding: const EdgeInsets.fromLTRB(18, 18, 18, 24),
        decoration: const BoxDecoration(color: Colors.white, borderRadius: BorderRadius.vertical(top: Radius.circular(24))),
        child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          const Text('SELECT TRANSMISSION', style: TextStyle(fontWeight: FontWeight.w900, fontSize: 15, color: qorzInk)),
          const SizedBox(height: 10),
          ...options.map((v) => ListTile(
            leading: Icon(v == 'Manual' ? Icons.settings_rounded : Icons.auto_mode_rounded, color: qorzOrange),
            title: Text(v, style: const TextStyle(fontWeight: FontWeight.w800)),
            trailing: driverTransmission == v ? const Icon(Icons.check_circle_rounded, color: qorzOrange) : null,
            onTap: () => Navigator.pop(ctx, v),
          )),
        ]),
      ),
    );
    if (picked != null && mounted) setState(() => driverTransmission = picked);
  }

  Widget _driverBookingOptions() {
    Widget toggle(String left, String right, bool rightSelected, ValueChanged<bool> change) => Container(
      padding: const EdgeInsets.all(3),
      decoration: BoxDecoration(color: const Color(0xFFFFEBDD), borderRadius: BorderRadius.circular(22),
        boxShadow: const [BoxShadow(color: Color(0x18000000), blurRadius: 9, offset: Offset(0, 4))]),
      child: Row(children: [
        _choicePill(left, !rightSelected, () => change(false)),
        const SizedBox(width: 4),
        _choicePill(right, rightSelected, () => change(true)),
      ]),
    );
    Widget dateTile(String title, String value, IconData icon, VoidCallback tap) => Expanded(
      child: InkWell(onTap: tap, borderRadius: BorderRadius.circular(15), child: Container(
        padding: const EdgeInsets.all(12),
        decoration: BoxDecoration(gradient: const LinearGradient(colors: [Colors.white, Color(0xFFFFF1E5)]),
          borderRadius: BorderRadius.circular(15), border: Border.all(color: const Color(0xFFFFD6B5)),
          boxShadow: const [BoxShadow(color: Color(0x16000000), blurRadius: 9, offset: Offset(0, 4))]),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Row(children: [Icon(icon, color: qorzOrange, size: 16), const SizedBox(width: 5), Text(title, style: const TextStyle(fontSize: 9, fontWeight: FontWeight.w900, color: Color(0xFF786F66)))]),
          const SizedBox(height: 7), Text(value, style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w900, color: qorzInk)),
        ]),
      )),
    );
    final city = driverTripArea == 'city';
    final roundTrip = driverTripDirection == 'round_trip';
    return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
      const SizedBox(height: 14),
      Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          const Text('TRIP AREA', style: TextStyle(fontSize: 9, letterSpacing: .6, fontWeight: FontWeight.w900, color: Color(0xFF786F66))),
          const SizedBox(height: 6),
          toggle('CITY', 'OUTSTATION', !city, (v) => setState(() { driverTripArea = v ? 'outstation' : 'city'; driverStartDate = null; driverEndDate = null; driverStartTime = null; })),
        ])),
        const SizedBox(width: 8),
        Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          const Text('TRIP TYPE', style: TextStyle(fontSize: 9, letterSpacing: .6, fontWeight: FontWeight.w900, color: Color(0xFF786F66))),
          const SizedBox(height: 6),
          toggle('ONE WAY', 'ROUND TRIP', roundTrip, (v) => setState(() => driverTripDirection = v ? 'round_trip' : 'one_way')),
        ])),
      ]),
      const SizedBox(height: 12),
      Row(children: [
        _driverSelectButton('VEHICLE TYPE', driverVehicleType, Icons.directions_car_rounded, _selectDriverVehicleType),
        const SizedBox(width: 8),
        _driverSelectButton('TRANSMISSION', driverTransmission, Icons.settings_rounded, _selectDriverTransmission),
      ]),
      const SizedBox(height: 13),
      const Text('START SCHEDULE', style: TextStyle(fontSize: 10, letterSpacing: .9, fontWeight: FontWeight.w900, color: Color(0xFF786F66))),
      const SizedBox(height: 7),
      Row(children: [
        dateTile('START DATE', driverStartDate == null ? 'Select date' : _dateOnly(driverStartDate), Icons.calendar_month_rounded, () => _selectDriverDate(true)),
        const SizedBox(width: 8),
        dateTile('START TIME', driverStartTime == null ? 'Select time' : driverStartTime!.format(context), Icons.schedule_rounded, _selectDriverTime),
      ]),
      if (!city && roundTrip) ...[
        const SizedBox(height: 8),
        Row(children: [dateTile('RETURN DATE', driverEndDate == null ? 'Select date' : _dateOnly(driverEndDate), Icons.event_available_rounded, () => _selectDriverDate(false)), const SizedBox(width: 8), const Expanded(child: SizedBox())]),
      ],
      const SizedBox(height: 13),
      const Text('LOCATION DETAILS', style: TextStyle(fontSize: 10, letterSpacing: .9, fontWeight: FontWeight.w900, color: Color(0xFF786F66))),
      const SizedBox(height: 7),
      _locationField('Pickup location', Icons.my_location_rounded, pickup, true),
      const SizedBox(height: 8),
      _locationField(!city && roundTrip ? 'Where are you travelling?' : 'Drop location', Icons.location_on_rounded, destination, false),
      const SizedBox(height: 8),
      TextField(
        controller: pickupNote,
        maxLength: 120,
        textCapitalization: TextCapitalization.sentences,
        decoration: InputDecoration(
          labelText: 'Pickup note / landmark (optional)',
          hintText: 'Add a nearby landmark or pickup instruction',
          prefixIcon: const Icon(Icons.place_outlined),
          counterText: '',
          filled: true,
          fillColor: Colors.white,
          border: OutlineInputBorder(borderRadius: BorderRadius.circular(14)),
        ),
      ),
      if (!city && roundTrip) const Padding(padding: EdgeInsets.only(top: 4), child: Text('Your return drop will be the same as your pickup location.', style: TextStyle(fontSize: 10, color: Color(0xFF786F66)))),
      const SizedBox(height: 12),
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
        .replaceAll(RegExp(r'[^a-z0-9 ]'), ' ').replaceAll(RegExp(r'\\s+'), ' ');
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
        await showDialog<void>(context: context, builder: (ctx) => AlertDialog(
          title: const Text('No trips available'),
          content: const Text('No Hero announcements match your selected route, date and seat requirement right now. Please try another date or check again later.'),
          actions: [TextButton(onPressed: () => Navigator.pop(ctx), child: const Text('CLOSE'))],
        ));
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

  Future<void> _bookOrCalculate() async {
    if (service != 'Seat Sharing') {
      final resolved = await _resolveTypedLocations();
      if (!resolved || !mounted) return;
      await _calculateRoadRoute();
      if (!mounted || routeKm == null || routeKm! <= 0) return;
    }
    await _requestRide();
  }

  Future<void> _requestRide() async {
    if (selectedPickup == null || selectedDrop == null) {
      final resolved = await _resolveTypedLocations();
      if (!resolved || !mounted) return;
      if (service != 'Seat Sharing' && (routeKm == null || routeKm! <= 0)) {
        await _calculateRoadRoute();
        if (!mounted || routeKm == null || routeKm! <= 0) return;
      }
    }
    final from = pickup.text.trim();
    final enteredDestination = destination.text.trim();
    final isDriver = service == 'Driver';
    final isDriverOutstationRound = isDriver && driverTripArea == 'outstation' && driverTripDirection == 'round_trip';
    if (from.isEmpty || enteredDestination.isEmpty) { _notice(isDriverOutstationRound ? 'Enter pickup and the outstation travel destination.' : 'Enter pickup and destination.', error: true); return; }
    if (service == 'Cab' && selectedVehicle == 'Auto' && _autoFare() <= 0) { _notice('Government Auto tariff is not available for this pickup location. Please select another service.', error: true); return; }
    if (from.toLowerCase() == enteredDestination.toLowerCase() && !isDriverOutstationRound) { _notice('Pickup and destination must be different.', error: true); return; }
    final origin = selectedPickup;
    final enteredTarget = selectedDrop;
    if (origin == null || enteredTarget == null) {
      _notice('Select pickup and drop locations from the suggestions.', error: true);
      return;
    }
    final target = isDriverOutstationRound ? origin : enteredTarget;
    final to = isDriverOutstationRound ? from : enteredDestination;
    if (service == 'Seat Sharing') {
      if (!_seatSharingEligible) {
        _notice('Please select a different service. Seat Sharing is available only for Airport and Outstation trips.', error: true);
        return;
      }
      if (seatShareDepartureAt == null) {
        _notice('Select your departure date and time.', error: true);
        return;
      }
      await _findSeatSharingTrips();
      return;
    }
    if (routeKm == null || routeKm! <= 0) {
      _notice('The road route is not ready. Please wait or retry the route calculation.', error: true);
      return;
    }
    if (isDriver && driverStartDate == null) { _notice('Choose the driver booking start date.', error: true); return; }
    if (isDriver && driverStartTime == null) { _notice('Choose the driver booking start time.', error: true); return; }
    if (isDriver && !DateTime(driverStartDate!.year, driverStartDate!.month, driverStartDate!.day, driverStartTime!.hour, driverStartTime!.minute).isAfter(DateTime.now())) { _notice('Choose a future driver pickup date and time.', error: true); return; }
    if (isDriver && isDriverOutstationRound && driverEndDate == null) { _notice('Choose the outstation return date.', error: true); return; }
    if (isDriver && driverEndDate != null && driverEndDate!.isBefore(driverStartDate!)) { _notice('Return date must be on or after the start date.', error: true); return; }
    if (!isDriver && bookingMode == 'advance' && scheduledAt == null) {
      _notice('Choose the advance pickup date and time.', error: true);
      return;
    }
    if (!isDriver && bookingMode == 'advance' && !scheduledAt!.isAfter(DateTime.now())) {
      _notice('Choose a future advance pickup date and time.', error: true);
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
      final cityTrip = isDriver ? driverTripArea == 'city' : _isCityTrip(origin, enteredTarget);
      final area = cityTrip ? 'city' : 'outstation';
      final serviceKey = service == 'Driver' ? 'driver' : rentalPackage && selectedVehicle != 'Auto' ? 'rental' : 'cab';
      final type = serviceKey + '_' + area;
      final hour = isDriver ? (driverStartTime?.hour ?? DateTime.now().hour) : bookingMode == 'advance' && scheduledAt != null ? scheduledAt!.hour : DateTime.now().hour;
      final fare = isDriver ? _estimateFare(cityTrip: cityTrip, km: routeKm!, hour: hour) : selectedVehicle == 'Auto' ? _autoFare() : _estimateFare(cityTrip: cityTrip, km: routeKm!, hour: hour);
      if (fare <= 0 || !fare.isFinite) throw Exception('Fare could not be calculated for this route.');
      final rentalHours = [4, 8, 12][rentalPackageIndex];
      final rentalKm = [40, 80, 120][rentalPackageIndex];
      final airportRoute = _isAirportRoute(origin, target);
      final details = <String, dynamic>{
        'source': 'qorz_flutter_customer',
        if (!isDriver && selectedVehicle == 'Auto') 'government_auto_tariff': {..._autoTariff()!, 'quoted_fare': fare, 'pickup_local_time': _autoPickupDate().toIso8601String()},
        'service': serviceKey,
        'area': area,
        'route_kind': airportRoute ? 'airport' : area,
        'booking_mode': isDriver ? 'scheduled' : bookingMode,
        'booking_schedule': isDriver ? 'scheduled' : bookingMode == 'instant' ? 'now' : 'advance',
        'trip_type': service == 'Driver' ? driverTripDirection.replaceAll('_', '-') : rentalPackage ? 'round-trip' : 'one-way',
        if (service == 'Driver') 'driver_trip_area': driverTripArea,
        if (service == 'Driver') 'driver_vehicle_category': driverVehicleType,
        if (service == 'Driver') 'transmission': driverTransmission,
        if (service == 'Driver' && driverTripArea == 'outstation') 'start_date': _dateOnly(driverStartDate),
        if (service == 'Driver' && driverTripArea == 'outstation') 'end_date': _dateOnly(driverEndDate),
        if (service == 'Driver' && driverTripArea == 'outstation') 'trip_days': _driverOutstationDays,
        if (isDriver) 'driver_start_time': driverStartTime?.format(context),
        if (isDriver && isDriverOutstationRound) 'travel_destination': enteredDestination,
        if (isDriver && isDriverOutstationRound) 'return_to_pickup': true,
        if (isDriver && driverTripDirection == 'round_trip') 'round_trip_return_radius_km': 1,
        if (service == 'Driver' && driverTripDirection == 'round_trip') 'round_trip_fare_condition': 'final_drop_within_1km_of_pickup_else_one_way',
        'distance_km': routeKm,
        'trip_distance_km': routeKm,
        'eta_minutes': routeMinutes,
        'trip_eta_minutes': routeMinutes,
        'pickup_lat': origin['lat'],
        'pickup_lng': origin['lon'],
        'drop_lat': target['lat'],
        'drop_lng': target['lon'],
        if (pickupNote.text.trim().isNotEmpty) 'pickup_note': pickupNote.text.trim(),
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
        pickupLat: (origin['lat'] as num?)?.toDouble(),
        pickupLng: (origin['lon'] as num?)?.toDouble(),
        dropLat: (target['lat'] as num?)?.toDouble(),
        dropLng: (target['lon'] as num?)?.toDouble(),
        distanceKm: routeKm ?? 0,
        scheduledAt: isDriver && driverStartDate != null && driverStartTime != null ? DateTime(driverStartDate!.year, driverStartDate!.month, driverStartDate!.day, driverStartTime!.hour, driverStartTime!.minute) : bookingMode == 'advance' ? scheduledAt : null,
      );
      if (!mounted) return;
      if (isDriver) {
        // Driver Bookings are marketplace requests, not automatic cab dispatches.
        // Notify eligible Heroes immediately while leaving acceptance voluntary.
        unawaited(data.dispatchCustomerBooking(item.id).then<void>((_) {}).catchError((_) {}));
        await showDialog<void>(context: context, barrierDismissible: true, builder: (ctx) => AlertDialog(
          shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(24)),
          title: const Text('Driver Booking request submitted', style: TextStyle(fontWeight: FontWeight.w900, color: qorzInk)),
          content: const Text('Your request is now available to nearby Spare Driver Heroes. They can review it and voluntarily accept it. QORZ will notify you when a Hero accepts.'),
          actions: [FilledButton(onPressed: () => Navigator.pop(ctx), child: const Text('OK'))],
        ));
      } else if (bookingMode == 'instant') {
        final dispatch = data.dispatchCustomerBooking(item.id).catchError((_) => false);
        await _showInstantSearchDialog(item, dispatch: dispatch);
      } else {
        await _showAdvanceAssignmentDialog(item);
      }
      if (!mounted) return;
      _resetBookingHome();
    } catch (e) {
      _notice(e.toString().replaceFirst('Exception: ', ''), error: true);
    } finally {
      if (mounted) setState(() => bookingBusy = false);
    }
  }

  // A booking dialog must never leave Home in the My Bookings tab.
  void _resetBookingHome() {
    if (!mounted) return;
    setState(() {
      _homeTabRequest++;
      tab = 0;
      pickup.clear();
      destination.clear();
      _autoPickupLocation = true;
      pickupNote.clear();
      _currentLocationRefreshTimer?.cancel();
      selectedPickup = null;
      selectedDrop = null;
      routeKm = null;
      routeMinutes = null;
      routePoints = [];
      scheduledAt = null;
      driverStartDate = null;
      driverEndDate = null;
      driverStartTime = null;
      bookingMode = 'instant';
    });
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted) _useCurrentLocation(true, automatic: true);
    });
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

  Future<void> _showInstantSearchDialog(CustomerBooking booking, {Future<bool>? dispatch}) async {
    var searchLanguage = (await storage.read(key: 'customer_language') ?? 'en').toLowerCase();
    if (!const ['en', 'kn', 'ta', 'te', 'hi'].contains(searchLanguage)) searchLanguage = 'en';
    String searchText(String key) {
      const labels = <String, Map<String, String>>{
        'kn': {'Searching for your Hero':'ನಿಮ್ಮ ಹೀರೋ ಹುಡುಕಲಾಗುತ್ತಿದೆ','Searching for nearby Heroes':'ಹತ್ತಿರದ ಹೀರೋಗಳನ್ನು ಹುಡುಕಲಾಗುತ್ತಿದೆ','Booking ID':'ಬುಕಿಂಗ್ ಐಡಿ','Pickup':'ಪಿಕಪ್','Drop':'ಗಮ್ಯಸ್ಥಾನ','CANCEL BOOKING':'ಬುಕಿಂಗ್ ರದ್ದುಮಾಡಿ','Finding nearby Heroes':'ಹತ್ತಿರದ ಹೀರೋಗಳನ್ನು ಹುಡುಕುತ್ತಿದ್ದೇವೆ','Support':'ಸಹಾಯ','Booking Support':'ಬುಕಿಂಗ್ ಸಹಾಯ','Contact QORZ Support':'QORZ ಸಹಾಯ ಸಂಪರ್ಕಿಸಿ','Pickup coordinates are unavailable. Your booking details and cancellation remain available below.':'ಪಿಕಪ್ ಸ್ಥಳದ ನಿರ್ದೇಶಾಂಕಗಳು ಲಭ್ಯವಿಲ್ಲ. ಬುಕಿಂಗ್ ವಿವರಗಳು ಮತ್ತು ರದ್ದತಿ ಆಯ್ಕೆ ಕೆಳಗೆ ಲಭ್ಯವಿದೆ.','Recenter map':'ನಕ್ಷೆಯನ್ನು ಮರುಕೇಂದ್ರಗೊಳಿಸಿ','Searching for':'ಸೆಕೆಂಡುಗಳಿಂದ ಹುಡುಕಲಾಗುತ್ತಿದೆ','Search could not be confirmed':'ಹುಡುಕಾಟವನ್ನು ದೃಢಪಡಿಸಲಾಗಲಿಲ್ಲ','No Hero has accepted yet':'ಇನ್ನೂ ಯಾವುದೇ ಹೀರೋ ಸ್ವೀಕರಿಸಿಲ್ಲ','RETRY':'ಮತ್ತೆ ಪ್ರಯತ್ನಿಸಿ','Cancel booking?':'ಬುಕಿಂಗ್ ರದ್ದುಮಾಡಬೇಕೇ?','Are you sure you want to cancel this booking?':'ಈ ಬುಕಿಂಗ್ ರದ್ದುಮಾಡಲು ಖಚಿತವೇ?','YES, CANCEL':'ಹೌದು, ರದ್ದುಮಾಡಿ','Choose language':'ಭಾಷೆ ಆಯ್ಕೆಮಾಡಿ'},
        'ta': {'Searching for your Hero':'உங்கள் ஹீரோவைத் தேடுகிறது','Searching for nearby Heroes':'அருகிலுள்ள ஹீரோக்களைத் தேடுகிறது','Booking ID':'முன்பதிவு எண்','Pickup':'பிக்கப்','Drop':'இறங்கும் இடம்','CANCEL BOOKING':'முன்பதிவை ரத்து செய்','Finding nearby Heroes':'அருகிலுள்ள ஹீரோக்களைத் தேடுகிறது','Support':'உதவி','Booking Support':'முன்பதிவு உதவி','Contact QORZ Support':'QORZ உதவியைத் தொடர்புகொள்','Pickup coordinates are unavailable. Your booking details and cancellation remain available below.':'பிக்கப் இடத்தின் ஆயத்தொலைவுகள் கிடைக்கவில்லை. உங்கள் முன்பதிவு விவரங்களும் ரத்துசெய்யும் விருப்பமும் கீழே உள்ளன.','Recenter map':'வரைபடத்தை மையப்படுத்து','Searching for':'விநாடிகளாகத் தேடுகிறது','Search could not be confirmed':'தேடலை உறுதிப்படுத்த முடியவில்லை','No Hero has accepted yet':'இன்னும் எந்த ஹீரோவும் ஏற்கவில்லை','RETRY':'மீண்டும் முயற்சி','Cancel booking?':'முன்பதிவை ரத்து செய்யவா?','Are you sure you want to cancel this booking?':'இந்த முன்பதிவை ரத்து செய்ய விரும்புகிறீர்களா?','YES, CANCEL':'ஆம், ரத்து செய்','Choose language':'மொழியைத் தேர்ந்தெடுக்கவும்'},
        'te': {'Searching for your Hero':'మీ హీరో కోసం వెతుకుతున్నాం','Searching for nearby Heroes':'సమీపంలోని హీరోల కోసం వెతుకుతున్నాం','Booking ID':'బుకింగ్ ఐడి','Pickup':'పికప్','Drop':'గమ్యస్థానం','CANCEL BOOKING':'బుకింగ్ రద్దు','Finding nearby Heroes':'సమీపంలోని హీరోల కోసం వెతుకుతున్నాం','Support':'సహాయం','Booking Support':'బుకింగ్ సహాయం','Contact QORZ Support':'QORZ సహాయాన్ని సంప్రదించండి','Pickup coordinates are unavailable. Your booking details and cancellation remain available below.':'పికప్ స్థాన కోఆర్డినేట్లు అందుబాటులో లేవు. మీ బుకింగ్ వివరాలు, రద్దు ఎంపిక క్రింద ఉన్నాయి.','Recenter map':'మ్యాప్‌ను మళ్లీ మధ్యలో ఉంచు','Searching for':'సెకన్లుగా వెతుకుతోంది','Search could not be confirmed':'శోధనను నిర్ధారించలేకపోయాం','No Hero has accepted yet':'ఇంకా ఏ హీరో అంగీకరించలేదు','RETRY':'మళ్లీ ప్రయత్నించండి','Cancel booking?':'బుకింగ్ రద్దు చేయాలా?','Are you sure you want to cancel this booking?':'ఈ బుకింగ్‌ను రద్దు చేయాలనుకుంటున్నారా?','YES, CANCEL':'అవును, రద్దు చేయండి','Choose language':'భాషను ఎంచుకోండి'},
        'hi': {'Searching for your Hero':'आपके हीरो को खोज रहे हैं','Searching for nearby Heroes':'आस-पास के हीरो खोज रहे हैं','Booking ID':'बुकिंग आईडी','Pickup':'पिकअप','Drop':'गंतव्य','CANCEL BOOKING':'बुकिंग रद्द करें','Finding nearby Heroes':'आस-पास के हीरो खोज रहे हैं','Support':'सहायता','Booking Support':'बुकिंग सहायता','Contact QORZ Support':'QORZ सहायता से संपर्क करें','Pickup coordinates are unavailable. Your booking details and cancellation remain available below.':'पिकअप के निर्देशांक उपलब्ध नहीं हैं। बुकिंग विवरण और रद्द करने का विकल्प नीचे उपलब्ध है।','Recenter map':'मैप फिर से केंद्रित करें','Searching for':'सेकंड से खोज जारी','Search could not be confirmed':'खोज की पुष्टि नहीं हो सकी','No Hero has accepted yet':'अभी तक किसी हीरो ने स्वीकार नहीं किया','RETRY':'फिर कोशिश करें','Cancel booking?':'बुकिंग रद्द करें?','Are you sure you want to cancel this booking?':'क्या आप यह बुकिंग रद्द करना चाहते हैं?','YES, CANCEL':'हाँ, रद्द करें','Choose language':'भाषा चुनें'}
      };
      return labels[searchLanguage]?[key] ?? key;
    }
    int elapsed = 0;
    bool timedOut = false;
    bool dispatchFailed = false;
    bool dialogOpen = true;
    bool polling = false;
    CustomerBooking? acceptedBooking;
    CustomerBooking? terminalBooking;
    late StateSetter updateDialog;
    var searchRecenterToken = 0;
    final dialogFuture = Navigator.of(context).push<void>(MaterialPageRoute<void>(
      fullscreenDialog: true,
      builder: (ctx) => StatefulBuilder(builder: (ctx, setDialogState) {
        updateDialog = setDialogState;
        final pickupLat = booking.pickupLat ?? double.tryParse(booking.details['pickup_lat']?.toString() ?? '');
        final pickupLng = booking.pickupLng ?? double.tryParse(booking.details['pickup_lng']?.toString() ?? '');
        final dropLat = booking.dropLat ?? double.tryParse(booking.details['drop_lat']?.toString() ?? '');
        final dropLng = booking.dropLng ?? double.tryParse(booking.details['drop_lng']?.toString() ?? '');
        final hasSearchMap = pickupLat != null && pickupLng != null;
        final searchCenter = hasSearchMap ? LatLng(pickupLat, pickupLng) : const LatLng(0, 0);
        final searchFare = booking.estimatedFare > 0 ? booking.estimatedFare : booking.paymentAmount;
        return Scaffold(
          backgroundColor: Colors.white,
          body: SafeArea(child: Column(children: [
            Padding(padding: const EdgeInsets.fromLTRB(16, 8, 16, 8), child: Row(children: [
              Image.asset('assets/qorz_tm_only_logo.png', width: 132, height: 44, fit: BoxFit.contain),
              const Spacer(),
              PopupMenuButton<String>(tooltip: searchText('Choose language'), icon: const Icon(Icons.language_rounded),
                onSelected: (value) async { searchLanguage = value; await storage.write(key: 'customer_language', value: value); updateDialog(() {}); },
                itemBuilder: (_) => const [PopupMenuItem(value: 'en', child: Text('English')), PopupMenuItem(value: 'kn', child: Text('ಕನ್ನಡ')), PopupMenuItem(value: 'ta', child: Text('தமிழ்')), PopupMenuItem(value: 'te', child: Text('తెలుగు')), PopupMenuItem(value: 'hi', child: Text('हिन्दी'))]),
              OutlinedButton.icon(
                onPressed: () => showModalBottomSheet<void>(context: ctx, builder: (supportContext) => SafeArea(child: Padding(
                  padding: const EdgeInsets.all(20), child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
                    Text(searchText('Booking Support'), style: TextStyle(fontSize: 20, fontWeight: FontWeight.w900)),
                    const SizedBox(height: 8), Text(searchText('Booking ID')),
                    SelectableText(booking.code.isEmpty ? booking.id : booking.code),
                    const SizedBox(height: 12),
                    SizedBox(width: double.infinity, child: FilledButton.icon(
                      onPressed: () => launchUrl(Uri.parse('https://wa.me/918147004744?text=' + Uri.encodeComponent('I need help with booking ' + (booking.code.isEmpty ? booking.id : booking.code))), mode: LaunchMode.externalApplication),
                      icon: const Icon(Icons.support_agent_rounded), label: Text(searchText('Contact QORZ Support')),
                    )),
                  ]),
                ))),
                icon: const Icon(Icons.support_agent_rounded, size: 18), label: Text(searchText('Support')),
              ),
            ])),
            Expanded(flex: 5, child: Stack(children: [
              Positioned.fill(child: hasSearchMap ? QorzMapView(
                center: searchCenter, zoom: 14.5, recenterToken: searchRecenterToken,
                route: dropLat != null && dropLng != null ? [searchCenter, LatLng(dropLat, dropLng)] : const [],
                markers: [
                  QorzMapMarker(id: 'pickup', position: searchCenter, color: const Color(0xFF23834A)),
                  if (dropLat != null && dropLng != null) QorzMapMarker(id: 'drop', position: LatLng(dropLat, dropLng), color: qorzRed),
                ],
              ) : Container(color: const Color(0xFFF4F1ED), alignment: Alignment.center,
                child: Padding(padding: const EdgeInsets.all(20), child: Text(searchText('Pickup coordinates are unavailable. Your booking details and cancellation remain available below.'), textAlign: TextAlign.center)))),
              Positioned(right: 14, bottom: 14, child: Material(color: Colors.white, elevation: 4, shape: const CircleBorder(),
                child: IconButton(tooltip: searchText('Recenter map'), onPressed: () => setDialogState(() => searchRecenterToken++), icon: const Icon(Icons.my_location_rounded)))),
            ])),
            Expanded(flex: 5, child: SingleChildScrollView(child: Padding(
              padding: const EdgeInsets.fromLTRB(18, 14, 18, 24),
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Text(searchText('Searching for nearby Heroes'), style: const TextStyle(fontSize: 19, fontWeight: FontWeight.w900, color: qorzInk)),
                const SizedBox(height: 8),
                LinearProgressIndicator(value: (elapsed / 60).clamp(0.0, 1.0), minHeight: 4),
                const SizedBox(height: 7),
                Row(children: List.generate(4, (index) => Expanded(child: Container(
                  height: 4, margin: EdgeInsets.only(right: index == 3 ? 0 : 4),
                  decoration: BoxDecoration(color: index == 0 ? qorzOrange : const Color(0xFFE8E2DC), borderRadius: BorderRadius.circular(8)),
                )))),
                const SizedBox(height: 8),
                Row(children: [
                  Expanded(child: Text('${math.max(0, 60 - elapsed)} sec remaining', style: const TextStyle(fontWeight: FontWeight.w800, color: qorzOrange))),
                  if (!timedOut) Text(searchText('Finding nearby Heroes'), style: const TextStyle(fontSize: 11, color: Color(0xFF786F66))),
                ]),
                const SizedBox(height: 12),
                Row(mainAxisAlignment: MainAxisAlignment.spaceBetween, children: [
                  Flexible(child: Text(searchText('Booking ID') + '  ' + (booking.code.isEmpty ? booking.id : booking.code), maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 10, color: Color(0xFF786F66)))),
                  if (searchFare > 0) Text('₹' + searchFare.toStringAsFixed(0), style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w900, color: qorzInk)),
                ]),
                const SizedBox(height: 10),
                if ((booking.details['vehicle_type'] ?? booking.details['selected_vehicle']) != null)
                  Text((booking.details['vehicle_type'] ?? booking.details['selected_vehicle']).toString(), style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w800)),
                RichText(text: TextSpan(style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w800, color: qorzInk), children: [TextSpan(text: searchText('Pickup').toUpperCase() + '  ', style: const TextStyle(color: Color(0xFF23834A))), TextSpan(text: booking.pickup)])),
                const SizedBox(height: 5),
                RichText(text: TextSpan(style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w800, color: qorzInk), children: [TextSpan(text: searchText('Drop').toUpperCase() + '  ', style: const TextStyle(color: qorzRed)), TextSpan(text: booking.dropoff)])),
                if (timedOut) Padding(padding: const EdgeInsets.only(top: 10), child: QorzFeedbackPanel(
                  title: dispatchFailed ? searchText('Search could not be confirmed') : searchText('No Hero has accepted yet'),
                  message: dispatchFailed
                    ? 'We could not confirm that the Hero search started. Retry to reconnect to dispatch, or cancel this booking.'
                    : 'We are still looking, but no Hero has accepted yet. You can retry or cancel.',
                  icon: Icons.search_off_rounded, isError: true,
                )),
                const SizedBox(height: 14),
                if (!timedOut) SizedBox(width: double.infinity, child: OutlinedButton(
                  onPressed: () { Navigator.pop(ctx); _cancelBooking(booking); },
                  child: FittedBox(fit: BoxFit.scaleDown, child: Text(searchText('CANCEL BOOKING'))),
                )) else Row(children: [
                  Expanded(child: OutlinedButton(
                    onPressed: () async {
                      setDialogState(() { elapsed = 0; timedOut = false; dispatchFailed = false; });
                      try {
                        await data.restartCustomerSearch(booking);
                        final ok = await data.dispatchCustomerBooking(booking.id);
                        if (!ok && mounted) setDialogState(() { elapsed = 60; timedOut = true; dispatchFailed = true; });
                      } catch (_) {
                        if (mounted) setDialogState(() { elapsed = 60; timedOut = true; dispatchFailed = true; });
                      }
                    },
                    child: Text(searchText('RETRY')),
                  )),
                  const SizedBox(width: 8),
                  Expanded(child: FilledButton(
                    style: FilledButton.styleFrom(backgroundColor: qorzOrange),
                    onPressed: () { Navigator.pop(ctx); _cancelBooking(booking); },
                    child: FittedBox(fit: BoxFit.scaleDown, child: Text(searchText('CANCEL BOOKING'))),
                  )),
                ]),
              ]),
            ))),
          ])),
        );
      }),
    ));

    dispatch?.then((ok) {
      if (!dialogOpen || !mounted || ok) return;
      dispatchFailed = true;
      timedOut = true;
      try { updateDialog(() {}); } catch (_) {}
    });

    late Timer timer;
    BookingRealtimeWatch? realtimeWatch;
    Future<void> pollSearch() async {
      if (!polling && dialogOpen && acceptedBooking == null && terminalBooking == null) {
        polling = true;
        try {
          // Fetch only this booking; loading the customer's full 50-booking history
          // on every search tick adds avoidable database/network work.
          final latest = await data.loadBookingById(booking.id);
          if (latest != null) {
            final status = latest.status.toLowerCase();
            if (['accepted', 'assigned', 'driver_assigned', 'driver_arrived', 'arrived', 'trip_started', 'in_progress', 'trip_completed', 'completed'].contains(status)) {
              acceptedBooking = latest;
              timer.cancel();
              if (mounted && dialogOpen) Navigator.of(context).pop();
            } else if (['cancelled', 'rejected', 'expired'].contains(status)) {
              terminalBooking = latest;
              timer.cancel();
              if (mounted && dialogOpen) Navigator.of(context).pop();
            }
          }
        } catch (_) {
          // A failed refresh does not dismiss the search screen.
        } finally {
          polling = false;
        }
      }
    }
    // Keep checking the server even when realtime delivery is unavailable.
    timer = Timer.periodic(const Duration(seconds: 1), (_) {
      elapsed++;
      if (elapsed >= 60 && acceptedBooking == null && terminalBooking == null) timedOut = true;
      // Keep the visual countdown at one-second precision, but use a targeted
      // booking read every two seconds instead of repeatedly loading all bookings.
      if (elapsed % 2 == 0) unawaited(pollSearch());
      try { updateDialog(() {}); } catch (_) {}
    });
    unawaited(pollSearch());
    // Do not block the accepted-booking navigation on WebSocket connection setup.
    // Supabase socket setup can take several seconds; REST polling is already active.
    unawaited(() async {
      try {
        final watch = await data.watchBooking(booking.id, () => unawaited(pollSearch()));
        if (!dialogOpen) {
          await watch.close();
          return;
        }
        realtimeWatch = watch;
        // Close the small race between the initial status read and realtime subscription.
        unawaited(pollSearch());
      } catch (_) { /* Targeted REST polling remains the fallback. */ }
    }());

    await dialogFuture;
    dialogOpen = false;
    timer.cancel();
    if (realtimeWatch != null) unawaited(realtimeWatch!.close());
    if (!mounted) return;
    if (acceptedBooking != null) {
      final accepted = acceptedBooking!;
      final status = accepted.status.toLowerCase();
      if (status == 'completed' || status == 'trip_completed') {
        await _showBill(accepted);
      } else {
        // Navigate using the accepted row immediately. Do not wait for a second
        // full-history REST query before opening live tracking.
        setState(() => bookings = [...bookings.where((row) => row.id != accepted.id), accepted]);
        await _showLiveTracking(accepted);
        unawaited(_loadBookings());
      }
    } else if (terminalBooking != null) {
      _notice('Booking status: ' + _bookingStatus(terminalBooking!.status), error: true);
      unawaited(_loadBookings());
    } else if (timedOut) {
      _notice('No Hero accepted within 60 seconds. Retry from My Bookings or cancel this booking.', error: true);
    }
  }

  Future<void> _cancelBooking(CustomerBooking booking) async {
    if (!_cancellingBookings.add(booking.id)) return;
    final cancelLanguage = (await storage.read(key: 'customer_language') ?? 'en').toLowerCase();
    String cancelText(String key) {
      const labels = <String, Map<String, String>>{
        'kn': {'Cancel booking?':'ಬುಕಿಂಗ್ ರದ್ದುಮಾಡಬೇಕೇ?','Are you sure you want to cancel this booking?':'ಈ ಬುಕಿಂಗ್ ರದ್ದುಮಾಡಲು ಖಚಿತವೇ?','YES, CANCEL':'ಹೌದು, ರದ್ದುಮಾಡಿ','NO':'ಬೇಡ'},
        'ta': {'Cancel booking?':'முன்பதிவை ரத்து செய்யவா?','Are you sure you want to cancel this booking?':'இந்த முன்பதிவை ரத்து செய்ய விரும்புகிறீர்களா?','YES, CANCEL':'ஆம், ரத்து செய்','NO':'வேண்டாம்'},
        'te': {'Cancel booking?':'బుకింగ్ రద్దు చేయాలా?','Are you sure you want to cancel this booking?':'ఈ బుకింగ్‌ను రద్దు చేయాలనుకుంటున్నారా?','YES, CANCEL':'అవును, రద్దు చేయండి','NO':'వద్దు'},
        'hi': {'Cancel booking?':'बुकिंग रद्द करें?','Are you sure you want to cancel this booking?':'क्या आप यह बुकिंग रद्द करना चाहते हैं?','YES, CANCEL':'हाँ, रद्द करें','NO':'नहीं'}
      };
      return labels[cancelLanguage]?[key] ?? key;
    }
    if (!_bookingCanCancel(booking)) {
      _cancellingBookings.remove(booking.id);
      _notice('This booking can no longer be cancelled in the app.', error: true);
      return;
    }
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(22)),
        title: Text(cancelText('Cancel booking?')),
        content: Text(cancelText('Are you sure you want to cancel this booking?')),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx, false), child: Text(cancelText('NO'))),
          FilledButton(
            onPressed: () => Navigator.pop(ctx, true),
            style: FilledButton.styleFrom(backgroundColor: qorzRed),
            child: Text(cancelText('YES, CANCEL')),
          ),
        ],
      ),
    );
    if (confirmed != true || !mounted) { _cancellingBookings.remove(booking.id); return; }
    try {
      await data.cancelBooking(bookingId: booking.id, reason: '');
      await _loadBookings();
      if (mounted) {
        _resetBookingHome();
        _notice('Booking cancelled successfully.');
      }
    } catch (e) {
      if (mounted) _notice(e.toString().replaceFirst('Exception: ', ''), error: true);
    } finally {
      _cancellingBookings.remove(booking.id);
    }
  }

  bool _bookingCanCancel(CustomerBooking booking) {
    return const ['requested', 'searching', 'accepted', 'assigned', 'driver_assigned'].contains(booking.status.toLowerCase());
  }

  CustomerBooking? _activeTrackingBooking() {
    for (final booking in bookings) {
      if (const ['requested', 'searching', 'accepted', 'assigned', 'driver_assigned', 'driver_arrived', 'arrived', 'trip_started', 'in_progress'].contains(booking.status.toLowerCase())) return booking;
    }
    return null;
  }

  Future<void> _showLiveTracking(CustomerBooking booking) async {
    var current = booking;
    var trackingLanguage = (await storage.read(key: 'customer_language') ?? 'en').toLowerCase();
    if (!const ['en', 'kn', 'ta', 'te', 'hi'].contains(trackingLanguage)) trackingLanguage = 'en';
    String tx(String key) {
      const values = <String, Map<String, String>>{
        'kn': {'Searching for your Hero':'ನಿಮ್ಮ ಹೀರೋ ಹುಡುಕಲಾಗುತ್ತಿದೆ','Searching for nearby Heroes':'ಹತ್ತಿರದ ಹೀರೋಗಳನ್ನು ಹುಡುಕಲಾಗುತ್ತಿದೆ','Hero is on the way':'ಹೀರೋ ನಿಮ್ಮ ಕಡೆ ಬರುತ್ತಿದ್ದಾರೆ','Arriving Soon':'ಶೀಘ್ರದಲ್ಲೇ ಆಗಮಿಸುತ್ತಾರೆ','Arriving':'ಆಗಮಿಸುತ್ತಿದ್ದಾರೆ','Hero Arrived':'ಹೀರೋ ಬಂದಿದ್ದಾರೆ','No ratings yet':'ಇನ್ನೂ ರೇಟಿಂಗ್ ಇಲ್ಲ','Hero has arrived':'ಹೀರೋ ಬಂದಿದ್ದಾರೆ','On Trip':'ಪ್ರಯಾಣದಲ್ಲಿದ್ದೀರಿ','Trip Complete':'ಪ್ರಯಾಣ ಪೂರ್ಣಗೊಂಡಿದೆ','Searching':'ಹುಡುಕಾಟ','On the Way':'ದಾರಿಯಲ್ಲಿ','Arrived':'ಆಗಮಿಸಿದ್ದಾರೆ','Booking ID':'ಬುಕಿಂಗ್ ಐಡಿ','Pickup':'ಪಿಕಪ್','Drop':'ಗಮ್ಯಸ್ಥಾನ','Support':'ಸಹಾಯ','CHAT':'ಚಾಟ್','SHARE TRIP':'ಪ್ರಯಾಣ ಹಂಚಿಕೊಳ್ಳಿ','CALL SUPPORT':'ಸಹಾಯ ಕೇಂದ್ರಕ್ಕೆ ಕರೆ','Expected arrival':'ನಿರೀಕ್ಷಿತ ಆಗಮನ','SAFETY':'ಸುರಕ್ಷತೆ','CANCEL BOOKING':'ಬುಕಿಂಗ್ ರದ್ದುಮಾಡಿ','Share this OTP':'ಈ OTP ಹಂಚಿಕೊಳ್ಳಿ','Waiting time':'ಕಾಯುವ ಸಮಯ','Pickup note':'ಪಿಕಪ್ ಸೂಚನೆ','Distance':'ದೂರ','ETA':'ತಲುಪುವ ಸಮಯ','Internet connection lost. ETA and distance are temporarily hidden until live updates return.':'ಇಂಟರ್ನೆಟ್ ಸಂಪರ್ಕ ಕಡಿತಗೊಂಡಿದೆ. ಲೈವ್ ಮಾಹಿತಿ ಮರಳುವವರೆಗೆ ETA ಮತ್ತು ದೂರವನ್ನು ಮರೆಮಾಡಲಾಗಿದೆ.','Choose language':'ಭಾಷೆ ಆಯ್ಕೆಮಾಡಿ','Booking Support':'ಬುಕಿಂಗ್ ಸಹಾಯ','Copy Booking ID':'ಬುಕಿಂಗ್ ಐಡಿ ನಕಲಿಸಿ','Contact QORZ Support':'QORZ ಸಹಾಯ ಸಂಪರ್ಕಿಸಿ','Recenter map':'ನಕ್ಷೆಯನ್ನು ಮರುಕೇಂದ್ರಗೊಳಿಸಿ','Trip Safety':'ಪ್ರಯಾಣ ಸುರಕ್ಷತೆ','Call Emergency 112':'ತುರ್ತು ಸಹಾಯ 112','SUPPORT':'ಸಹಾಯ','Calculating…':'ಲೆಕ್ಕ ಹಾಕಲಾಗುತ್ತಿದೆ…','Location unavailable':'ಸ್ಥಳ ಲಭ್ಯವಿಲ್ಲ','Hero has confirmed arrival. Please contact QORZ Support for cancellation assistance.':'ಹೀರೋ ಆಗಮನ ದೃಢಪಡಿಸಿದ್ದಾರೆ. ರದ್ದತಿಗೆ QORZ ಸಹಾಯ ಸಂಪರ್ಕಿಸಿ.','Pickup location is unavailable. Map tracking will appear when valid booking coordinates are available.':'ಪಿಕಪ್ ಸ್ಥಳ ಲಭ್ಯವಿಲ್ಲ. ಸರಿಯಾದ ಸ್ಥಳದ ಮಾಹಿತಿ ಬಂದಾಗ ನಕ್ಷೆ ಕಾಣಿಸುತ್ತದೆ.','Searching for':'ಹುಡುಕಲಾಗುತ್ತಿದೆ','min • Still looking for an available Hero':'ನಿಮಿಷ • ಲಭ್ಯವಿರುವ ಹೀರೋಗಾಗಿ ಹುಡುಕುತ್ತಿದ್ದೇವೆ'},
        'ta': {'Searching for your Hero':'உங்கள் ஹீரோவைத் தேடுகிறது','Searching for nearby Heroes':'அருகிலுள்ள ஹீரோக்களைத் தேடுகிறது','Hero is on the way':'ஹீரோ வந்து கொண்டிருக்கிறார்','Arriving Soon':'விரைவில் வந்தடைவார்','Arriving':'வந்து கொண்டிருக்கிறார்','Hero Arrived':'ஹீரோ வந்துவிட்டார்','No ratings yet':'இன்னும் மதிப்பீடுகள் இல்லை','Hero has arrived':'ஹீரோ வந்துவிட்டார்','On Trip':'பயணத்தில்','Trip Complete':'பயணம் முடிந்தது','Searching':'தேடுகிறது','On the Way':'வழியில்','Arrived':'வந்துவிட்டார்','Booking ID':'முன்பதிவு எண்','Pickup':'பிக்கப்','Drop':'இறங்கும் இடம்','Support':'உதவி','CHAT':'அரட்டை','SHARE TRIP':'பயணத்தைப் பகிர்','CALL SUPPORT':'உதவி மையத்தை அழைக்க','Expected arrival':'எதிர்பார்க்கும் வருகை','SAFETY':'பாதுகாப்பு','CANCEL BOOKING':'முன்பதிவை ரத்து செய்','Share this OTP':'இந்த OTP-ஐ பகிரவும்','Waiting time':'காத்திருக்கும் நேரம்','Pickup note':'பிக்கப் குறிப்பு','Distance':'தூரம்','ETA':'வருகை நேரம்','Internet connection lost. ETA and distance are temporarily hidden until live updates return.':'இணைய இணைப்பு துண்டிக்கப்பட்டது. நேரடி தகவல் திரும்பும் வரை ETA மற்றும் தூரம் மறைக்கப்படும்.','Choose language':'மொழியைத் தேர்ந்தெடுக்கவும்','Booking Support':'முன்பதிவு உதவி','Copy Booking ID':'முன்பதிவு எண்ணை நகலெடு','Contact QORZ Support':'QORZ உதவியைத் தொடர்புகொள்','Recenter map':'வரைபடத்தை மையப்படுத்து','Trip Safety':'பயண பாதுகாப்பு','Call Emergency 112':'அவசர உதவி 112','SUPPORT':'உதவி','Calculating…':'கணக்கிடப்படுகிறது…','Location unavailable':'இடம் கிடைக்கவில்லை','Hero has confirmed arrival. Please contact QORZ Support for cancellation assistance.':'ஹீரோ வந்துவிட்டதாக உறுதிப்படுத்தியுள்ளார். ரத்துசெய்ய QORZ உதவியைத் தொடர்புகொள்ளவும்.','Pickup location is unavailable. Map tracking will appear when valid booking coordinates are available.':'பிக்கப் இடம் கிடைக்கவில்லை. சரியான இடத் தகவல் கிடைத்ததும் வரைபடம் தோன்றும்.','Searching for':'தேடுகிறது','min • Still looking for an available Hero':'நிமிடம் • கிடைக்கும் ஹீரோவைத் தேடுகிறோம்'},
        'te': {'Searching for your Hero':'మీ హీరో కోసం వెతుకుతున్నాం','Searching for nearby Heroes':'సమీపంలోని హీరోల కోసం వెతుకుతున్నాం','Hero is on the way':'హీరో మీవైపు వస్తున్నారు','Arriving Soon':'త్వరలో చేరుకుంటారు','Arriving':'చేరుకుంటున్నారు','Hero Arrived':'హీరో వచ్చారు','No ratings yet':'ఇంకా రేటింగ్‌లు లేవు','Hero has arrived':'హీరో వచ్చారు','On Trip':'ప్రయాణంలో ఉన్నారు','Trip Complete':'ప్రయాణం పూర్తయింది','Searching':'వెతుకుతోంది','On the Way':'దారిలో ఉన్నారు','Arrived':'చేరుకున్నారు','Booking ID':'బుకింగ్ ఐడి','Pickup':'పికప్','Drop':'గమ్యస్థానం','Support':'సహాయం','CHAT':'చాట్','SHARE TRIP':'ప్రయాణాన్ని పంచుకోండి','CALL SUPPORT':'సహాయ కేంద్రానికి కాల్','Expected arrival':'అంచనా రాక సమయం','SAFETY':'భద్రత','CANCEL BOOKING':'బుకింగ్ రద్దు','Share this OTP':'இந்த OTP-ஐ பகிரவும்','Waiting time':'వేచి ఉన్న సమయం','Pickup note':'పికప్ గమనిక','Distance':'దూరం','ETA':'చేరుకునే సమయం','Internet connection lost. ETA and distance are temporarily hidden until live updates return.':'ఇంటర్నెట్ కనెక్షన్ పోయింది. ప్రత్యక్ష సమాచారం తిరిగి వచ్చే వరకు ETA మరియు దూరం దాచబడతాయి.','Choose language':'భాషను ఎంచుకోండి','Booking Support':'బుకింగ్ సహాయం','Copy Booking ID':'బుకింగ్ ఐడిని కాపీ చేయండి','Contact QORZ Support':'QORZ సహాయాన్ని సంప్రదించండి','Recenter map':'మ్యాప్‌ను మళ్లీ మధ్యలో ఉంచు','Trip Safety':'ప్రయాణ భద్రత','Call Emergency 112':'అత్యవసర సహాయం 112','SUPPORT':'సహాయం','Calculating…':'లెక్కిస్తోంది…','Location unavailable':'స్థానం అందుబాటులో లేదు','Hero has confirmed arrival. Please contact QORZ Support for cancellation assistance.':'హీరో చేరుకున్నట్లు నిర్ధారించారు. రద్దు సహాయం కోసం QORZను సంప్రదించండి.','Pickup location is unavailable. Map tracking will appear when valid booking coordinates are available.':'పికప్ స్థానం అందుబాటులో లేదు. సరైన స్థాన వివరాలు వచ్చినప్పుడు మ్యాప్ కనిపిస్తుంది.','Searching for':'వెతుకుతోంది','min • Still looking for an available Hero':'నిమిషాలు • అందుబాటులో ఉన్న హీరో కోసం వెతుకుతున్నాం'},
        'hi': {'Searching for your Hero':'आपके हीरो को खोज रहे हैं','Searching for nearby Heroes':'आस-पास के हीरो खोज रहे हैं','Hero is on the way':'हीरो रास्ते में हैं','Arriving Soon':'जल्द पहुँचेंगे','Arriving':'पहुँच रहे हैं','Hero Arrived':'हीरो पहुँच गए','No ratings yet':'अभी तक कोई रेटिंग नहीं','Hero has arrived':'हीरो पहुँच गए हैं','On Trip':'यात्रा जारी है','Trip Complete':'यात्रा पूरी हुई','Searching':'खोज जारी','On the Way':'रास्ते में','Arrived':'पहुँच गए','Booking ID':'बुकिंग आईडी','Pickup':'पिकअप','Drop':'गंतव्य','Support':'सहायता','CHAT':'चैट','SHARE TRIP':'यात्रा साझा करें','CALL SUPPORT':'सहायता केंद्र को कॉल','Expected arrival':'अनुमानित आगमन','SAFETY':'सुरक्षा','CANCEL BOOKING':'बुकिंग रद्द करें','Share this OTP':'यह OTP साझा करें','Waiting time':'प्रतीक्षा समय','Pickup note':'पिकअप नोट','Distance':'दूरी','ETA':'पहुँचने का समय','Internet connection lost. ETA and distance are temporarily hidden until live updates return.':'इंटरनेट कनेक्शन टूट गया है। लाइव अपडेट लौटने तक ETA और दूरी छिपाई गई है.','Choose language':'भाषा चुनें','Booking Support':'बुकिंग सहायता','Copy Booking ID':'बुकिंग आईडी कॉपी करें','Contact QORZ Support':'QORZ सहायता से संपर्क करें','Recenter map':'मैप फिर से केंद्रित करें','Trip Safety':'यात्रा सुरक्षा','Call Emergency 112':'आपातकालीन सहायता 112','SUPPORT':'सहायता','Calculating…':'गणना हो रही है…','Location unavailable':'स्थान उपलब्ध नहीं','Hero has confirmed arrival. Please contact QORZ Support for cancellation assistance.':'हीरो ने पहुँचने की पुष्टि की है। रद्द करने के लिए QORZ सहायता से संपर्क करें।','Pickup location is unavailable. Map tracking will appear when valid booking coordinates are available.':'पिकअप स्थान उपलब्ध नहीं है। सही स्थान मिलने पर नक्शा दिखाई देगा।','Searching for':'खोज रहे हैं','min • Still looking for an available Hero':'मिनट • उपलब्ध हीरो खोज रहे हैं'}
      };
      return values[trackingLanguage]?[key] ?? key;
    }
    String? tripOtp;
    var liveDriver = <String, dynamic>{};
    String? heroPresentationLoadedFor;
    var heroPresentation = <String, dynamic>{};
    var heroRatingLoadedForBooking = false;
    Future<void> loadHeroPresentation(String driverId) async {
      if (heroPresentationLoadedFor == driverId) return;
      try {
        const supabaseUrl = 'https://wuoxlqhjguyvbehfhlot.supabase.co';
        const supabaseKey = 'sb_publishable_Is-BYJsAwfGxafN_tt4vLQ_MjNRX7d-';
        final token = await storage.read(key: 'customer_access_token');
        if (token == null || token.isEmpty) return;
        final headers = {'apikey': supabaseKey, 'Authorization': 'Bearer $token', 'Accept': 'application/json'};
        final uri = Uri.parse('$supabaseUrl/rest/v1/driver_profiles').replace(queryParameters: {
          'select': 'profile_photo_path',
          'user_id': 'eq.$driverId',
          'limit': '1',
        });
        final response = await http.get(uri, headers: headers).timeout(const Duration(seconds: 10));
        if (response.statusCode < 200 || response.statusCode >= 300) return;
        final rows = jsonDecode(response.body) as List<dynamic>;
        if (rows.isEmpty) return;
        final profile = Map<String, dynamic>.from(rows.first as Map);
        final photoPath = profile['profile_photo_path']?.toString().trim() ?? '';
        String? photoUrl;
        if (photoPath.startsWith('https://') || photoPath.startsWith('http://')) {
          photoUrl = photoPath;
        } else if (photoPath.isNotEmpty) {
          final encodedPath = photoPath.split('/').map(Uri.encodeComponent).join('/');
          final signed = await http.post(
            Uri.parse('$supabaseUrl/storage/v1/object/sign/partner-photos/$encodedPath'),
            headers: {...headers, 'Content-Type': 'application/json'},
            body: jsonEncode({'expiresIn': 3600}),
          ).timeout(const Duration(seconds: 10));
          if (signed.statusCode >= 200 && signed.statusCode < 300) {
            final payload = jsonDecode(signed.body) as Map<String, dynamic>;
            final signedUrl = payload['signedURL']?.toString() ?? payload['signedUrl']?.toString();
            if (signedUrl != null && signedUrl.isNotEmpty) {
              photoUrl = signedUrl.startsWith('http')
                  ? signedUrl
                  : '$supabaseUrl/storage/v1${signedUrl.startsWith('/') ? signedUrl : '/$signedUrl'}';
            }
          }
        }
        heroPresentation = {
          if (photoUrl != null) 'profile_photo_url': photoUrl,
        };
        heroPresentationLoadedFor = driverId;
      } catch (_) {
        // Do not block live GPS updates if optional Hero presentation data is unavailable.
      }
    }
    var tripRoute = <LatLng>[];
    double? liveEtaMinutes, liveDistanceKm;
    bool? routingToDrop;
    bool sharingTrip = false;
    bool trackingOffline = false;
    bool trackingClosed = false, pollingTracking = false;
    final trackingStartedAt = DateTime.now();
    int liveUnreadCount = _chatUnreadCounts[booking.id] ?? 0;
    var lastChatUnreadRefresh = DateTime.fromMillisecondsSinceEpoch(0);
    var chatUnreadRefreshing = false;
    var mapRecenterToken = 0;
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
        final driverBearing = number(d['current_bearing'] ?? d['bearing']) ?? 0;
        final pickupLat = current.pickupLat ?? number(d['pickup_lat']);
        final pickupLng = current.pickupLng ?? number(d['pickup_lng']);
        final dropLat = current.dropLat ?? number(d['drop_lat'] ?? d['dropoff_lat']);
        final dropLng = current.dropLng ?? number(d['drop_lng'] ?? d['dropoff_lng']);
        final hasMapCenter = (driverLat != null && driverLng != null) || (pickupLat != null && pickupLng != null);
        final center = driverLat != null && driverLng != null
            ? LatLng(driverLat, driverLng)
            : pickupLat != null && pickupLng != null ? LatLng(pickupLat, pickupLng) : const LatLng(0, 0);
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
        final arrived = ['driver_arrived', 'arrived', 'trip_started', 'in_progress', 'trip_completed', 'completed'].contains(current.status.toLowerCase());
        final normalizedStatus = current.status.toLowerCase();
        final onTrip = normalizedStatus == 'trip_started' || normalizedStatus == 'in_progress';
        final searching = normalizedStatus == 'requested' || normalizedStatus == 'searching';
        // Use the existing live road ETA to pickup; switch the display when five minutes or less remain.
        final arrivingSoon = normalizedStatus == 'arriving_soon' || normalizedStatus == 'near_pickup' || d['arriving_soon'] == true || (liveEtaMinutes != null && liveEtaMinutes! <= 5);
        final stageIndex = normalizedStatus == 'trip_started' || normalizedStatus == 'in_progress' ? 3
            : normalizedStatus == 'driver_arrived' || normalizedStatus == 'arrived' ? 2
            : arrivingSoon || normalizedStatus == 'accepted' || normalizedStatus == 'assigned' || normalizedStatus == 'driver_assigned' ? 1 : 0;
        final stageLabels = [tx('Searching'), tx(arrivingSoon ? 'Arriving' : 'On the Way'), tx('Arrived'), tx('On Trip')];
        final originalFare = current.estimatedFare > 0 ? current.estimatedFare : current.paymentAmount;
        final serviceType = (d['service_type'] ?? d['service'] ?? current.details['service_type'] ?? '').toString();
        final bookedVehicle = (d['vehicle_type'] ?? d['selected_vehicle'] ?? d['driver_vehicle_type'] ?? '').toString();
        
        final isDriverBooking = serviceType.toLowerCase().contains('driver');
        final bookedVehicleName = (isDriverBooking ? d['customer_vehicle_type'] : (d['driver_vehicle_type'] ?? d['vehicle_type']))?.toString();
        final bookedVehiclePlate = (isDriverBooking ? d['customer_vehicle_number'] : (d['vehicle_number'] ?? d['driver_vehicle_number']))?.toString();
        final pickupNote = (d['pickup_note'] ?? d['landmark'] ?? '').toString().trim();
        final etaAt = liveEtaMinutes == null ? null : DateTime.now().add(Duration(minutes: liveEtaMinutes!.ceil()));
        final arrivedAt = DateTime.tryParse(d['driver_arrived_at']?.toString() ?? '')?.toLocal();
        final waitingFor = arrivedAt == null ? null : DateTime.now().difference(arrivedAt);
        final profileDetails = d['profile_details'] is Map ? Map<String, dynamic>.from(d['profile_details'] as Map) : <String, dynamic>{};
        final heroPhoto = (d['profile_photo_url'] ?? d['avatar_url'] ?? d['driver_photo_url'])?.toString();
        final heroRating = d['rating'] ?? profileDetails['rating'] ?? profileDetails['average_rating'] ?? profileDetails['hero_rating'] ?? 5.0;
        final heroTrips = d['total_trips'] ?? profileDetails['total_trips'] ?? profileDetails['rating_count'];
        final displayVehicleName = ((bookedVehicleName?.trim().isNotEmpty == true ? bookedVehicleName : bookedVehicle) ?? '').trim();
        final locationPending = DateTime.now().difference(trackingStartedAt) < const Duration(seconds: 10);
        final locationUpdatedAt = DateTime.tryParse(d['location_updated_at']?.toString() ?? '')?.toLocal();
        final driverLocationFresh = locationUpdatedAt != null && DateTime.now().difference(locationUpdatedAt).abs() <= const Duration(seconds: 45);
        return Dialog(
          insetPadding: EdgeInsets.zero,
          backgroundColor: Colors.white,
          shape: const RoundedRectangleBorder(borderRadius: BorderRadius.zero),
          child: SizedBox(
            width: MediaQuery.of(ctx).size.width,
            height: MediaQuery.of(ctx).size.height,
              child: SafeArea(child: Column(children: [
            Padding(padding: const EdgeInsets.fromLTRB(16, 8, 16, 8), child: Row(children: [
              Image.asset('assets/qorz_customer_icon_v3.png', width: 40, height: 40, fit: BoxFit.contain),
              const Spacer(),
              PopupMenuButton<String>(tooltip: tx('Choose language'), icon: const Icon(Icons.language_rounded),
                onSelected: (value) async { trackingLanguage = value; await storage.write(key: 'customer_language', value: value); refreshDialog(() {}); },
                itemBuilder: (_) => const [PopupMenuItem(value: 'en', child: Text('English')), PopupMenuItem(value: 'kn', child: Text('ಕನ್ನಡ')), PopupMenuItem(value: 'ta', child: Text('தமிழ்')), PopupMenuItem(value: 'te', child: Text('తెలుగు')), PopupMenuItem(value: 'hi', child: Text('हिन्दी'))]),
              OutlinedButton.icon(
                onPressed: () => showModalBottomSheet<void>(
                  context: ctx,
                  isScrollControlled: true,
                  builder: (supportContext) => SafeArea(child: Padding(
                    padding: const EdgeInsets.all(20),
                    child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
                      Text(tx('Booking Support'), style: TextStyle(fontSize: 20, fontWeight: FontWeight.w900)),
                      const SizedBox(height: 8),
                      Text(tx('Booking ID')),
                      SelectableText(current.code.isEmpty ? current.id : current.code, style: const TextStyle(fontWeight: FontWeight.w800)),
                      const SizedBox(height: 12),
                      SizedBox(width: double.infinity, child: OutlinedButton.icon(
                        onPressed: () => Clipboard.setData(ClipboardData(text: current.code.isEmpty ? current.id : current.code)),
                        icon: const Icon(Icons.copy_rounded), label: Text(tx('Copy Booking ID')),
                      )),
                      SizedBox(width: double.infinity, child: FilledButton.icon(
                        onPressed: () => launchUrl(Uri.parse('https://wa.me/918147004744?text=' + Uri.encodeComponent('I need help with booking ' + (current.code.isEmpty ? current.id : current.code))), mode: LaunchMode.externalApplication),
                        icon: const Icon(Icons.support_agent_rounded), label: Text(tx('Contact QORZ Support')),
                      )),
                    ]),
                  )),
                ),
                icon: const Icon(Icons.support_agent_rounded, size: 18),
                label: Text(tx('Support')),
              ),
            ])),
            SizedBox(
              height: MediaQuery.of(ctx).size.height * .27,
              width: double.infinity,
              child: Stack(children: [
                Positioned.fill(child: hasMapCenter ? QorzMapView(
                  center: center, zoom: 14.5, recenterToken: mapRecenterToken,
                  followMarkerId: driverLat != null && driverLng != null ? 'hero' : null,
                  route: route.length > 1 ? route : (pickupLat != null && pickupLng != null && dropLat != null && dropLng != null ? [LatLng(pickupLat, pickupLng), LatLng(dropLat, dropLng)] : const []),
                  markers: [
                    if (pickupLat != null && pickupLng != null) QorzMapMarker(id: 'pickup', position: LatLng(pickupLat, pickupLng), color: const Color(0xFF23834A)),
                    if (dropLat != null && dropLng != null) QorzMapMarker(id: 'drop', position: LatLng(dropLat, dropLng), color: qorzRed),
                    if (driverLat != null && driverLng != null) QorzMapMarker(id: 'hero', position: LatLng(driverLat, driverLng), color: driverLocationFresh ? const Color(0xFFE76523) : const Color(0xFF8A8179), isHero: true, bearing: driverBearing),
                  ],
                ) : Container(color: const Color(0xFFF4F1ED), alignment: Alignment.center,
                  child: Padding(padding: const EdgeInsets.all(20), child: Text(tx('Pickup location is unavailable. Map tracking will appear when valid booking coordinates are available.'), textAlign: TextAlign.center, style: TextStyle(fontWeight: FontWeight.w700, color: Color(0xFF786F66)))))),
                if (!searching)
                  Positioned(left: 14, top: 14, child: Row(children: [
                    Material(
                      color: qorzOrange, elevation: 4, shape: const CircleBorder(),
                      child: IconButton(
                        tooltip: tx('CALL SUPPORT'),
                        onPressed: () => _callNumber('8147004744'),
                        icon: const Icon(Icons.call_rounded, color: Colors.white, size: 21),
                        constraints: const BoxConstraints.tightFor(width: 46, height: 46),
                        padding: EdgeInsets.zero,
                      ),
                    ),
                    if (current.assignedDriverId != null && current.assignedDriverId!.isNotEmpty) ...[
                      const SizedBox(width: 10),
                      Material(
                        color: Colors.white, elevation: 4, shape: const CircleBorder(),
                        child: Stack(clipBehavior: Clip.none, children: [
                          IconButton(
                            tooltip: tx('CHAT'),
                            onPressed: () async {
                              await showModalBottomSheet<void>(
                                context: ctx, useRootNavigator: true, isScrollControlled: true,
                                builder: (_) => BookingChatSheet(bookingId: current.id),
                              );
                              await _refreshChatUnreadCounts();
                              final chat = ChatUnreadService();
                              try {
                                liveUnreadCount = await chat.unreadCount(current.id, bookingCreatedAt: current.createdAt);
                              } catch (_) {
                              } finally {
                                chat.dispose();
                              }
                              if (!trackingClosed) refreshDialog(() {});
                            },
                            icon: const Icon(Icons.chat_bubble_outline_rounded, color: qorzOrange, size: 21),
                            constraints: const BoxConstraints.tightFor(width: 46, height: 46),
                            padding: EdgeInsets.zero,
                          ),
                          if (liveUnreadCount > 0)
                            Positioned(right: -3, top: -3, child: Container(
                              padding: const EdgeInsets.symmetric(horizontal: 5, vertical: 2),
                              decoration: BoxDecoration(color: qorzRed, borderRadius: BorderRadius.circular(10),
                                border: Border.all(color: Colors.white, width: 1.5)),
                              child: Text(liveUnreadCount > 99 ? '99+' : '$liveUnreadCount',
                                style: const TextStyle(color: Colors.white, fontSize: 9, fontWeight: FontWeight.w900)),
                            )),
                        ]),
                      ),
                    ],
                  ])),
                Positioned(right: 14, bottom: 14, child: Material(
                  color: Colors.white, elevation: 4, shape: const CircleBorder(),
                  child: IconButton(tooltip: tx('Recenter map'), onPressed: () => setDialogState(() => mapRecenterToken++), icon: const Icon(Icons.my_location_rounded, color: qorzInk)),
                )),
                if (normalizedStatus == 'driver_arrived' && tripOtp != null)
                  Positioned(left: 12, bottom: 12, child: Container(
                    constraints: BoxConstraints(maxWidth: MediaQuery.of(ctx).size.width * .62),
                    padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
                    decoration: BoxDecoration(color: const Color(0xFFFFF0E2), borderRadius: BorderRadius.circular(15),
                      border: Border.all(color: const Color(0xFFFFD5B0)), boxShadow: const [BoxShadow(color: Color(0x26000000), blurRadius: 10)]),
                    child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
                      Text(tx('Share this OTP'), style: const TextStyle(fontSize: 9, fontWeight: FontWeight.w900, letterSpacing: .8, color: qorzOrange)),
                      Text(tripOtp!, style: const TextStyle(fontSize: 26, letterSpacing: 5, fontWeight: FontWeight.w900, color: qorzRed)),
                    ]),
                  )),
              ]),
            ),
            Expanded(child: Column(children: [
              Expanded(child: SingleChildScrollView(child: Container(
              width: double.infinity,
              padding: const EdgeInsets.fromLTRB(14, 10, 14, 12),
              decoration: const BoxDecoration(color: Colors.white, boxShadow: [BoxShadow(color: Color(0x16000000), blurRadius: 12, offset: Offset(0, -4))]),
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisSize: MainAxisSize.min, children: [
                Text(searching ? tx('Searching for nearby Heroes') : (normalizedStatus == 'driver_arrived' || normalizedStatus == 'arrived') ? tx('Hero Arrived') : arrivingSoon ? tx('Arriving Soon') : tx(_bookingDisplayStatus(current)), style: const TextStyle(fontWeight: FontWeight.w900, color: qorzOrange, fontSize: 17)),
                if (searching) const Padding(padding: EdgeInsets.only(top: 8), child: LinearProgressIndicator(minHeight: 4)),
                if (trackingOffline) Padding(padding: const EdgeInsets.only(top: 6), child: Text(tx('Internet connection lost. ETA and distance are temporarily hidden until live updates return.'), style: const TextStyle(fontSize: 11, color: qorzRed, fontWeight: FontWeight.w700))),
                const SizedBox(height: 9),
                Row(children: List.generate(stageLabels.length, (index) => Expanded(child: Padding(
                  padding: EdgeInsets.only(right: index == stageLabels.length - 1 ? 0 : 5),
                  child: Column(children: [
                    AnimatedContainer(duration: const Duration(milliseconds: 220), height: 5,
                      decoration: BoxDecoration(color: index <= stageIndex ? qorzOrange : const Color(0xFFE8E2DC), borderRadius: BorderRadius.circular(8))),
                    const SizedBox(height: 5),
                    Text(stageLabels[index], maxLines: 1, overflow: TextOverflow.ellipsis,
                      style: TextStyle(fontSize: 9, fontWeight: index == stageIndex ? FontWeight.w900 : FontWeight.w600,
                        color: index == stageIndex ? qorzOrange : const Color(0xFF786F66))),
                  ]),
                )))),
                const SizedBox(height: 10),
                Row(mainAxisAlignment: MainAxisAlignment.spaceBetween, children: [
                  Flexible(child: Text(tx('Booking ID') + '  ' + (current.code.isEmpty ? current.id : current.code), maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 10, color: Color(0xFF786F66)))),
                  if (originalFare > 0) Text('₹' + originalFare.toStringAsFixed(0), style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w900, color: qorzInk)),
                ]),
                const SizedBox(height: 10),
        if (!searching)
          Padding(padding: const EdgeInsets.only(top: 7), child: Row(crossAxisAlignment: CrossAxisAlignment.center, children: [
            Expanded(flex: 6, child: Row(children: [
              ClipOval(child: heroPhoto != null && heroPhoto.startsWith('http')
                ? Image.network(heroPhoto, width: 42, height: 42, fit: BoxFit.cover,
                    errorBuilder: (_, __, ___) => const CircleAvatar(radius: 21, child: Icon(Icons.person_rounded, size: 20)))
                : const CircleAvatar(radius: 21, child: Icon(Icons.person_rounded, size: 20))),
              const SizedBox(width: 8),
              Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Text((d['full_name'] ?? d['driver_name'] ?? 'Hero').toString(), maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 14, fontWeight: FontWeight.w900, color: qorzInk)),
                Text('★ ${heroRating ?? '0.0'}${heroTrips == null ? '' : '  •  $heroTrips trips'}', maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w800, color: qorzOrange)),
              ])),
            ])),
            const SizedBox(width: 8),
            Expanded(flex: 5, child: Column(crossAxisAlignment: CrossAxisAlignment.end, children: [
              Text(displayVehicleName.isEmpty ? bookedVehicle : displayVehicleName, maxLines: 1, overflow: TextOverflow.ellipsis, textAlign: TextAlign.end, style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w900, color: qorzInk)),
              if (bookedVehiclePlate != null && bookedVehiclePlate.trim().isNotEmpty)
                Container(margin: const EdgeInsets.only(top: 3), padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 5), decoration: BoxDecoration(color: const Color(0xFFF7F5F2), border: Border.all(color: const Color(0xFFB7B1A9), width: 1.2), borderRadius: BorderRadius.circular(6)), child: FittedBox(fit: BoxFit.scaleDown, child: Text(bookedVehiclePlate, maxLines: 1, style: const TextStyle(fontSize: 14, letterSpacing: 1.1, fontWeight: FontWeight.w900, color: qorzInk)))),
            ])),
          ])),

                if (current.pickup.isNotEmpty) Padding(padding: const EdgeInsets.only(top: 8), child: Row(children: [
                  const Icon(Icons.trip_origin_rounded, color: Color(0xFF23834A), size: 17),
                  const SizedBox(width: 7),
                  Expanded(child: Text(current.pickup, style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w800, color: qorzInk))),
                ])),
                if (normalizedStatus == 'driver_arrived' && waitingFor != null) Padding(padding: const EdgeInsets.only(top: 5),
                  child: Row(children: [
                    const Icon(Icons.timer_outlined, size: 16, color: qorzOrange),
                    const SizedBox(width: 5),
                    Text(tx('Waiting time'), style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w800, color: qorzInk)),
                    const Spacer(),
                    Text('${waitingFor.inMinutes.toString().padLeft(2, '0')}:${waitingFor.inSeconds.remainder(60).toString().padLeft(2, '0')}',
                      style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w900, color: qorzOrange, fontFeatures: [FontFeature.tabularFigures()])),
                  ])),
                if (!searching && !onTrip && !arrived) Padding(padding: const EdgeInsets.only(top: 5), child: Row(children: [
                  Expanded(child: Text(liveEtaMinutes == null ? (locationPending ? tx('ETA') + '  ' + tx('Calculating…') : tx('ETA') + '  ' + tx('Location unavailable')) : tx('ETA') + '  ${liveEtaMinutes!.ceil()} min', style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w800))),
                  Expanded(child: Text(liveDistanceKm == null ? (locationPending ? tx('Distance') + '  ' + tx('Calculating…') : tx('Distance') + '  ' + tx('Location unavailable')) : tx('Distance') + '  ${liveDistanceKm!.toStringAsFixed(1)} km', textAlign: TextAlign.end, style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w800))),
                ])),
                if (!searching && !onTrip && !arrived && etaAt != null) Padding(padding: const EdgeInsets.only(top: 2),
                  child: Text(tx('Expected arrival') + '  ${TimeOfDay.fromDateTime(etaAt).format(ctx)}', style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w700, color: Color(0xFF786F66)))),

                if (current.dropoff.isNotEmpty) Padding(padding: const EdgeInsets.only(top: 7), child: Row(children: [
                  const Icon(Icons.location_on_rounded, color: qorzRed, size: 18),
                  const SizedBox(width: 6),
                  Expanded(child: Text(current.dropoff, style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w800, color: qorzInk))),
                ])),
                if (!searching && onTrip) Padding(padding: const EdgeInsets.only(top: 5), child: Row(children: [
                  Expanded(child: Text(liveEtaMinutes == null ? (locationPending ? tx('ETA') + '  ' + tx('Calculating…') : tx('ETA') + '  ' + tx('Location unavailable')) : tx('ETA') + '  ${liveEtaMinutes!.ceil()} min', style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w800))),
                  Expanded(child: Text(liveDistanceKm == null ? (locationPending ? tx('Distance') + '  ' + tx('Calculating…') : tx('Distance') + '  ' + tx('Location unavailable')) : tx('Distance') + '  ${liveDistanceKm!.toStringAsFixed(1)} km', textAlign: TextAlign.end, style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w800))),
                ])),
                if (!searching && onTrip && etaAt != null) Padding(padding: const EdgeInsets.only(top: 2), child: Text(tx('Expected arrival') + '  ${TimeOfDay.fromDateTime(etaAt).format(ctx)}', style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w700, color: Color(0xFF786F66)))),

                if (pickupNote.isNotEmpty) Padding(padding: const EdgeInsets.only(top: 8),
                  child: Text(tx('Pickup note') + ': ' + pickupNote, style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w700, color: qorzInk))),
                const SizedBox(height: 7),
const SizedBox(height: 10),
                if (normalizedStatus == 'driver_arrived' || normalizedStatus == 'arrived') Text(tx('Hero has confirmed arrival. Please contact QORZ Support for cancellation assistance.'), style: TextStyle(fontSize: 11, color: qorzRed, fontWeight: FontWeight.w700)),
                Row(children: [
                  if (!searching && current.assignedDriverId != null && current.assignedDriverId!.isNotEmpty)
                    Expanded(child: OutlinedButton.icon(
                      onPressed: sharingTrip ? null : () async {
                        if (sharingTrip) return;
                        sharingTrip = true;
                        refreshDialog(() {});
                        try {
                          final token = await storage.read(key: 'customer_access_token');
                          if (token == null || token.isEmpty) throw Exception('Please sign in again to share this trip.');
                          final response = await http.post(
                            Uri.parse('https://customer.qorz.in/api/public/trip-share'),
                            headers: {'Authorization': 'Bearer $token', 'Content-Type': 'application/json'},
                            body: jsonEncode({'bookingId': current.id}),
                          ).timeout(const Duration(seconds: 15));
                          final payload = jsonDecode(response.body) as Map<String, dynamic>;
                          if (response.statusCode < 200 || response.statusCode >= 300 || payload['url'] == null) {
                            throw Exception(payload['error']?.toString() ?? 'Could not create a live trip link.');
                          }
                          await Share.share(payload['url'].toString(), subject: 'QORZ live trip');
                        } catch (e) {
                          _notice(e.toString().replaceFirst('Exception: ', ''), error: true);
                        } finally {
                          sharingTrip = false;
                          if (!trackingClosed) refreshDialog(() {});
                        }
                      },
                      icon: sharingTrip ? const SizedBox(width: 16, height: 16, child: CircularProgressIndicator(strokeWidth: 2)) : const Icon(Icons.share_rounded, size: 17),
                      label: FittedBox(fit: BoxFit.scaleDown, child: Text(tx('SHARE TRIP'), maxLines: 1)),
                      style: OutlinedButton.styleFrom(minimumSize: const Size(0, 44), padding: const EdgeInsets.symmetric(horizontal: 5)),
                    )),
                  const SizedBox(width: 8),
                  if (!searching)
                    Expanded(child: OutlinedButton.icon(
                      onPressed: () => showModalBottomSheet<void>(
                        context: ctx,
                        builder: (safetyContext) => SafeArea(child: Padding(
                          padding: const EdgeInsets.all(20),
                          child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
                            Text(tx('Trip Safety'), style: TextStyle(fontSize: 20, fontWeight: FontWeight.w900)),
                            const SizedBox(height: 8),
                            const Text('Booking ID'),
                            SelectableText(current.code.isEmpty ? current.id : current.code),
                            const SizedBox(height: 12),
                            SizedBox(width: double.infinity, child: FilledButton.icon(
                              onPressed: () => _callNumber('112'),
                              icon: const Icon(Icons.emergency_rounded), label: Text(tx('Call Emergency 112')),
                              style: FilledButton.styleFrom(backgroundColor: qorzRed),
                            )),
                            SizedBox(width: double.infinity, child: OutlinedButton.icon(
                              onPressed: () => launchUrl(
                                Uri.parse('https://wa.me/918147004744?text=' + Uri.encodeComponent('Safety help needed for booking ' + (current.code.isEmpty ? current.id : current.code))),
                                mode: LaunchMode.externalApplication,
                              ),
                              icon: const Icon(Icons.support_agent_rounded), label: Text(tx('Contact QORZ Support')),
                            )),
                          ]),
                        )),
                      ),
                      icon: const Icon(Icons.shield_outlined, size: 17),
                      label: FittedBox(fit: BoxFit.scaleDown, child: Text(tx('SAFETY'), maxLines: 1)),
                      style: OutlinedButton.styleFrom(minimumSize: const Size(0, 44), padding: const EdgeInsets.symmetric(horizontal: 5)),
                    )),
                ]),
              ]),
            ))),
            SafeArea(top: false, child: Container(
              width: double.infinity,
              padding: const EdgeInsets.fromLTRB(10, 4, 10, 6),
              decoration: const BoxDecoration(color: Colors.white, border: Border(top: BorderSide(color: Color(0xFFECE2DC)))),
              child:                 Row(
                  children: [
                    if (!arrived && _bookingCanCancel(current))
                      Expanded(
                        child: Padding(
                          padding: const EdgeInsets.only(right: 4),
                          child: OutlinedButton(
                            onPressed: () { Navigator.pop(ctx); _cancelBooking(current); },
                            style: OutlinedButton.styleFrom(minimumSize: const Size(0, 48), padding: const EdgeInsets.symmetric(horizontal: 4)),
                            child: FittedBox(fit: BoxFit.scaleDown, child: Text(tx('CANCEL BOOKING'), maxLines: 1, softWrap: false)),
                          ),
                        ),
                      ),
                  ],
                ),
            )),
          ])),
        ]))),
        );
      }),
    );

    late Timer timer;
    Future<void> refreshTracking({bool refreshBooking = false}) async {
      if (trackingClosed || pollingTracking) return;
      pollingTracking = true;
      try {
        if (!chatUnreadRefreshing && DateTime.now().difference(lastChatUnreadRefresh) >= const Duration(seconds: 8)) {
          lastChatUnreadRefresh = DateTime.now();
          chatUnreadRefreshing = true;
          unawaited(() async {
            final chat = ChatUnreadService();
            try {
              final count = await chat.unreadCount(booking.id, bookingCreatedAt: booking.createdAt);
              if (!trackingClosed) {
                liveUnreadCount = count;
                refreshDialog(() {});
              }
            } catch (_) {
              // Keep the last visible unread count when the chat endpoint is unavailable.
            } finally {
              chat.dispose();
              chatUnreadRefreshing = false;
            }
          }());
        }
        if (refreshBooking) {
          final rows = await data.loadMyBookings();
          CustomerBooking? latest;
          for (final row in rows) {
            if (row.id == booking.id) { latest = row; break; }
          }
          if (latest == null) return;
          current = latest;
          trackingOffline = false;
          final status = latest.status.toLowerCase();
          final routingPhase = status == 'trip_started' || status == 'in_progress';
          if (routingToDrop != routingPhase) {
            routingToDrop = routingPhase;
            liveEtaMinutes = null;
            liveDistanceKm = null;
          }
          try { refreshDialog(() {}); } catch (_) {}
          if (latest.isCancelled || latest.isCompleted || status == 'trip_completed' || status == 'completed') {
            final completedBooking = latest;
            trackingClosed = true;
            timer.cancel();
            if (mounted) Navigator.of(context, rootNavigator: true).pop();
            unawaited(() async {
              await dialogFuture;
              if (!completedBooking.isCancelled && mounted) await _showBill(completedBooking);
              if (mounted) {
                await _loadBookings();
                if (mounted) _resetBookingHome();
              }
            }());
            return;
          }
          if (status == 'driver_arrived' || status == 'arrived') {
            try { tripOtp = await data.loadTripStartOtp(latest.id); } catch (_) {}
          } else {
            tripOtp = null;
          }
        }
        if (trackingClosed) return;
        final status = current.status.toLowerCase();
        if (current.assignedDriverId != null && current.assignedDriverId!.isNotEmpty) {
          try {
            liveDriver = await data.loadAssignedDriverLocation(current.assignedDriverId!) ?? <String, dynamic>{};
            await loadHeroPresentation(current.assignedDriverId!);
            liveDriver = {...liveDriver, ...heroPresentation};
            if (!heroRatingLoadedForBooking) {
              try {
                final ratingState = await CustomerRatingService().loadBookingRating(current.id);
                liveDriver = {
                  ...liveDriver,
                  'rating': ratingState['rateeAverageRating'] ?? liveDriver['rating'] ?? 5.0,
                  'rating_count': ratingState['rateeRatingCount'] ?? liveDriver['rating_count'] ?? 0,
                };
                heroRatingLoadedForBooking = true;
              } catch (_) {
                heroRatingLoadedForBooking = true;
                liveDriver = {...liveDriver, 'rating': liveDriver['rating'] ?? 5.0};
              }
            }
          } catch (_) {}
        }
        if (status == 'trip_started' || status == 'in_progress') {
          try {
            final points = await data.loadTripLocations(current.id);
            tripRoute = points.map((point) {
              final lat = double.tryParse(point['lat']?.toString() ?? '');
              final lng = double.tryParse(point['lng']?.toString() ?? '');
              return lat == null || lng == null ? null : LatLng(lat, lng);
            }).whereType<LatLng>().toList();
          } catch (_) {}
        } else {
          tripRoute = [];
        }
        final lat = double.tryParse((liveDriver['current_lat'] ?? current.details['driver_latitude'])?.toString() ?? '');
        final lng = double.tryParse((liveDriver['current_lng'] ?? current.details['driver_longitude'])?.toString() ?? '');
        final latestPoint = tripRoute.isNotEmpty ? tripRoute.last : (lat != null && lng != null ? LatLng(lat, lng) : null);
        final started = status == 'trip_started' || status == 'in_progress';
        final targetLat = started
            ? (current.dropLat ?? double.tryParse((current.details['drop_lat'] ?? current.details['dropoff_lat'])?.toString() ?? ''))
            : (current.pickupLat ?? double.tryParse(current.details['pickup_lat']?.toString() ?? ''));
        final targetLng = started
            ? (current.dropLng ?? double.tryParse((current.details['drop_lng'] ?? current.details['dropoff_lng'])?.toString() ?? ''))
            : (current.pickupLng ?? double.tryParse(current.details['pickup_lng']?.toString() ?? ''));
        if (latestPoint != null && targetLat != null && targetLng != null) {
          try {
            final coordinates = '${latestPoint.longitude},${latestPoint.latitude};$targetLng,$targetLat';
            final uri = Uri.https('router.project-osrm.org', '/route/v1/driving/$coordinates', {'overview': 'false', 'steps': 'false'});
            final response = await http.get(uri).timeout(const Duration(seconds: 6));
            final route = (jsonDecode(response.body)['routes'] as List).first as Map;
            liveDistanceKm = (route['distance'] as num).toDouble() / 1000;
            liveEtaMinutes = (route['duration'] as num).toDouble() / 60;
          } catch (_) {
            // Do not present straight-line estimates as a live road ETA when routing is offline.
            liveDistanceKm = null;
            liveEtaMinutes = null;
          }
        } else {
          liveDistanceKm = null;
          liveEtaMinutes = null;
        }
        try { refreshDialog(() {}); } catch (_) {}
      } catch (_) {
        trackingOffline = true;
        liveEtaMinutes = null;
        liveDistanceKm = null;
        try { refreshDialog(() {}); } catch (_) {}
      } finally {
        pollingTracking = false;
      }
    }
    _activeTrackingRefresh = () => refreshTracking(refreshBooking: true);
    final homeWatch = _activeBookingWatches.remove(booking.id);
    if (homeWatch != null) unawaited(homeWatch.close());
    BookingRealtimeWatch? realtimeWatch;
    // Only live map/ETA data refreshes on a short interval. Booking state is event-driven.
    // Poll the persisted booking state as well as GPS so every booking stage advances automatically,
    // including when a realtime event is missed or the socket reconnects.
    timer = Timer.periodic(const Duration(seconds: 3), (_) => refreshTracking(refreshBooking: true));
    // UI-only one-second tick; the backend arrival timestamp remains authoritative.
    final waitingUiTimer = Timer.periodic(const Duration(seconds: 1), (_) {
      if (!trackingClosed && current.status.toLowerCase() == 'driver_arrived') {
        try { refreshDialog(() {}); } catch (_) {}
      }
    });
    unawaited(refreshTracking(refreshBooking: true));
    try {
      final watch = await data.watchBooking(booking.id, () => unawaited(refreshTracking(refreshBooking: true)));
      if (!trackingClosed) realtimeWatch = watch; else await watch.close();
    } catch (_) { /* Map refresh continues; booking state relies on realtime and the next app resume. */ }
    await dialogFuture;
    trackingClosed = true;
    _activeTrackingRefresh = null;
    timer.cancel();
    waitingUiTimer.cancel();
    if (realtimeWatch != null) unawaited(realtimeWatch.close());
  }

  Future<void> _showBill(CustomerBooking b, {bool alreadyMarked = false}) async {
    if (!alreadyMarked && !_shownCompletedBills.add(b.id)) return;
    var billLanguage = (await storage.read(key: 'customer_language') ?? 'en').toLowerCase();
    if (!const ['en', 'kn', 'ta', 'te', 'hi'].contains(billLanguage)) billLanguage = 'en';
    String bt(String key) {
      const labels = <String, Map<String, String>>{
        'kn': {'Trip Completed':'ಪ್ರಯಾಣ ಪೂರ್ಣಗೊಂಡಿದೆ','Total Fare':'ಒಟ್ಟು ದರ','Fare updating':'ದರ ನವೀಕರಿಸಲಾಗುತ್ತಿದೆ','Payment method':'ಪಾವತಿ ವಿಧಾನ','Payment status':'ಪಾವತಿ ಸ್ಥಿತಿ','PAID':'ಪಾವತಿಸಲಾಗಿದೆ','PENDING':'ಬಾಕಿ ಇದೆ','Payment received. Your trip is complete.':'ಪಾವತಿ ಸ್ವೀಕರಿಸಲಾಗಿದೆ. ನಿಮ್ಮ ಪ್ರಯಾಣ ಪೂರ್ಣಗೊಂಡಿದೆ.','Cash of':'ನಗದು ಮೊತ್ತ','is payable to your Hero. This screen updates after the Hero confirms collection.':'ಹೀರೋಗೆ ಪಾವತಿಸಬೇಕು. ಅವರು ಸ್ವೀಕರಿಸಿದ ನಂತರ ಸ್ಥಿತಿ ನವೀಕರಿಸುತ್ತದೆ.','UPI payment is pending. Complete payment to your Hero; this screen updates after the Hero confirms receipt.':'UPI ಪಾವತಿ ಬಾಕಿಯಿದೆ. ಹೀರೋಗೆ ಪಾವತಿಸಿ; ಅವರು ದೃಢಪಡಿಸಿದ ನಂತರ ಸ್ಥಿತಿ ನವೀಕರಿಸುತ್ತದೆ.','Pickup':'ಪಿಕಪ್','Drop':'ಗಮ್ಯಸ್ಥಾನ','Actual distance':'ನಿಜವಾದ ದೂರ','Not recorded':'ದಾಖಲಾಗಿಲ್ಲ','Trip duration':'ಪ್ರಯಾಣದ ಅವಧಿ','Booking ID':'ಬುಕಿಂಗ್ ಐಡಿ','RECEIPT':'ರಸೀದಿ','REPORT ISSUE':'ದೂರು ದಾಖಲಿಸಿ','DONE':'ಮುಗಿಸಿ','WAITING FOR PAYMENT':'ಪಾವತಿಗಾಗಿ ಕಾಯುತ್ತಿದೆ'},
        'ta': {'Trip Completed':'பயணம் முடிந்தது','Total Fare':'மொத்த கட்டணம்','Fare updating':'கட்டணம் புதுப்பிக்கப்படுகிறது','Payment method':'கட்டண முறை','Payment status':'கட்டண நிலை','PAID':'செலுத்தப்பட்டது','PENDING':'நிலுவையில்','Payment received. Your trip is complete.':'கட்டணம் பெறப்பட்டது. உங்கள் பயணம் முடிந்தது.','Cash of':'பணம்','is payable to your Hero. This screen updates after the Hero confirms collection.':'ஹீரோவுக்கு செலுத்த வேண்டும். அவர் பெற்றதை உறுதிப்படுத்தியதும் நிலை புதுப்பிக்கப்படும்.','UPI payment is pending. Complete payment to your Hero; this screen updates after the Hero confirms receipt.':'UPI கட்டணம் நிலுவையில் உள்ளது. ஹீரோவுக்கு செலுத்துங்கள்; அவர் உறுதிப்படுத்தியதும் நிலை புதுப்பிக்கப்படும்.','Pickup':'பிக்கப்','Drop':'இறங்கும் இடம்','Actual distance':'உண்மையான தூரம்','Not recorded':'பதிவு செய்யப்படவில்லை','Trip duration':'பயண நேரம்','Booking ID':'முன்பதிவு எண்','RECEIPT':'ரசீது','REPORT ISSUE':'புகார் அளிக்க','DONE':'முடிந்தது','WAITING FOR PAYMENT':'கட்டணத்திற்காக காத்திருக்கிறது'},
        'te': {'Trip Completed':'ప్రయాణం పూర్తయింది','Total Fare':'మొత్తం ఛార్జీ','Fare updating':'ధర నవీకరిస్తోంది','Payment method':'చెల్లింపు విధానం','Payment status':'చెల్లింపు స్థితి','PAID':'చెల్లించబడింది','PENDING':'పెండింగ్','Payment received. Your trip is complete.':'చెల్లింపు అందింది. మీ ప్రయాణం పూర్తయింది.','Cash of':'నగదు మొత్తం','is payable to your Hero. This screen updates after the Hero confirms collection.':'హీరోకు చెల్లించాలి. వారు స్వీకరించిన తర్వాత స్థితి నవీకరించబడుతుంది.','UPI payment is pending. Complete payment to your Hero; this screen updates after the Hero confirms receipt.':'UPI చెల్లింపు పెండింగ్‌లో ఉంది. హీరోకు చెల్లించండి; వారు నిర్ధారించిన తర్వాత స్థితి మారుతుంది.','Pickup':'పికప్','Drop':'గమ్యస్థానం','Actual distance':'నిజమైన దూరం','Not recorded':'నమోదు కాలేదు','Trip duration':'ప్రయాణ వ్యవధి','Booking ID':'బుకింగ్ ఐడి','RECEIPT':'రసీదు','REPORT ISSUE':'సమస్యను నివేదించండి','DONE':'పూర్తి','WAITING FOR PAYMENT':'చెల్లింపు కోసం వేచి ఉంది'},
        'hi': {'Trip Completed':'यात्रा पूरी हुई','Total Fare':'कुल किराया','Fare updating':'किराया अपडेट हो रहा है','Payment method':'भुगतान का तरीका','Payment status':'भुगतान की स्थिति','PAID':'भुगतान हुआ','PENDING':'बाकी है','Payment received. Your trip is complete.':'भुगतान मिल गया। आपकी यात्रा पूरी हुई।','Cash of':'नकद राशि','is payable to your Hero. This screen updates after the Hero confirms collection.':'हीरो को भुगतान करना है। पुष्टि के बाद स्थिति अपडेट होगी.','UPI payment is pending. Complete payment to your Hero; this screen updates after the Hero confirms receipt.':'UPI भुगतान बाकी है। हीरो को भुगतान करें; पुष्टि के बाद स्थिति अपडेट होगी।','Pickup':'पिकअप','Drop':'गंतव्य','Actual distance':'वास्तविक दूरी','Not recorded':'दर्ज नहीं है','Trip duration':'यात्रा की अवधि','Booking ID':'बुकिंग आईडी','RECEIPT':'रसीद','REPORT ISSUE':'समस्या बताएं','DONE':'पूरा','WAITING FOR PAYMENT':'भुगतान की प्रतीक्षा'}
      };
      return labels[billLanguage]?[key] ?? key;
    }
    var latest = b;
    var donePressed = false;
    Timer? paymentPoll;
    var pollBusy = false;
    try {
      await showDialog<void>(
        context: context,
        useRootNavigator: true,
        barrierDismissible: false,
        builder: (ctx) => StatefulBuilder(builder: (ctx, refreshBill) {
          paymentPoll ??= Timer.periodic(const Duration(seconds: 3), (_) {
            if (pollBusy) return;
            pollBusy = true;
            unawaited(() async {
              try {
                final rows = await data.loadMyBookings();
                for (final row in rows) {
                  if (row.id == b.id && ctx.mounted) {
                    if (row.paymentStatus != latest.paymentStatus) {
                      refreshBill(() => latest = row);
                    }
                    break;
                  }
                }
              } catch (_) {
                // Keep the completed receipt visible while payment status reconnects.
              } finally {
                pollBusy = false;
              }
            }());
          });
          final amount = latest.billAmount;
          final paymentMethod = (latest.paymentMethod ?? latest.details['payment_mode']?.toString() ?? 'Cash').trim();
          final isUpi = paymentMethod.toLowerCase().contains('upi');
          final paid = latest.paymentStatus?.toLowerCase() == 'paid';
          final actualKm = double.tryParse(latest.details['actual_travelled_km']?.toString() ?? '') ?? latest.distanceKm;
          final duration = int.tryParse(latest.details['travel_duration_minutes']?.toString() ?? '') ?? 0;
          final started = DateTime.tryParse(latest.details['trip_started_at']?.toString() ?? '');
          final finished = DateTime.tryParse(latest.details['trip_finished_at']?.toString() ?? '');
          final durationMinutes = duration > 0 ? duration : (started != null && finished != null
              ? finished.difference(started).inMinutes.clamp(0, 100000) : 0);
          return AlertDialog(
            shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(28)),
            title: Text(bt('Trip Completed'), style: TextStyle(fontWeight: FontWeight.w900, color: qorzInk)),
            content: SingleChildScrollView(child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
              Row(crossAxisAlignment: CrossAxisAlignment.center, children: [
                Expanded(child: Text(bt('Booking ID') + '  ·  ${latest.code.isEmpty ? latest.id : latest.code}', maxLines: 2, overflow: TextOverflow.ellipsis,
                  style: const TextStyle(fontSize: 10, color: Color(0xFF786F66)))),
                const SizedBox(width: 8),
                Column(crossAxisAlignment: CrossAxisAlignment.end, children: [
                  Text(bt('Total Fare'), style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w800, color: Color(0xFF786F66))),
                  Text(amount > 0 ? '₹' + amount.toStringAsFixed(0) : bt('Fare updating'),
                    style: const TextStyle(fontSize: 30, fontWeight: FontWeight.w900, color: qorzInk)),
                ]),
              ]),
              const SizedBox(height: 10),
              Text(bt('Payment method') + '  ·  $paymentMethod', style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w700)),
              const SizedBox(height: 4),
              Text(bt('Payment status') + '  ·  ${paid ? bt('PAID') : bt('PENDING')}',
                style: TextStyle(fontSize: 12, fontWeight: FontWeight.w900, color: paid ? const Color(0xFF218653) : qorzOrange)),
              const SizedBox(height: 8),
              Text(paid
                  ? bt('Payment received. Your trip is complete.')
                  : isUpi
                      ? bt('UPI payment is pending. Complete payment to your Hero; this screen updates after the Hero confirms receipt.')
                      : bt('Cash of') + ' ₹${amount.toStringAsFixed(0)} ' + bt('is payable to your Hero. This screen updates after the Hero confirms collection.'),
                style: const TextStyle(fontSize: 12, color: Color(0xFF786F66), height: 1.35)),
              const Divider(height: 22),
              Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
                const Icon(Icons.trip_origin_rounded, color: Color(0xFF23834A), size: 16),
                const SizedBox(width: 7),
                Expanded(child: Text(latest.pickup, style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w800, color: qorzInk))),
              ]),
              const SizedBox(height: 5),
              Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
                const Icon(Icons.location_on_rounded, color: qorzRed, size: 17),
                const SizedBox(width: 6),
                Expanded(child: Text(latest.dropoff, style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w800, color: qorzInk))),
              ]),
              const SizedBox(height: 8),
              Text(actualKm > 0 ? bt('Actual distance') + '  ·  ${actualKm.toStringAsFixed(2)} km' : bt('Actual distance') + '  ·  ' + bt('Not recorded'),
                style: const TextStyle(fontSize: 11, color: Color(0xFF786F66))),
              if (durationMinutes > 0) Padding(padding: const EdgeInsets.only(top: 4),
                child: Text(bt('Trip duration') + '  ·  $durationMinutes min', style: const TextStyle(fontSize: 11, color: Color(0xFF786F66)))),

            ])),
            actions: [
              TextButton.icon(
                onPressed: () => _downloadReceipt(latest),
                icon: const Icon(Icons.receipt_long_rounded, size: 17),
                label: Text(bt('RECEIPT')),
              ),
              TextButton.icon(
                onPressed: () => launchUrl(
                  Uri.parse('https://wa.me/918147004744?text=' + Uri.encodeComponent(
                    'I need help with completed booking ' + (latest.code.isEmpty ? latest.id : latest.code))),
                  mode: LaunchMode.externalApplication),
                icon: const Icon(Icons.report_problem_outlined, size: 17),
                label: Text(bt('REPORT ISSUE')),
              ),
              SizedBox(width: double.infinity, child: FilledButton(
                style: FilledButton.styleFrom(
                  backgroundColor: qorzOrange,
                  disabledBackgroundColor: const Color(0xFFE5DED7),
                  padding: const EdgeInsets.symmetric(vertical: 14),
                  shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14))),
                onPressed: paid && !donePressed ? () { if (donePressed) return; donePressed = true; Navigator.of(ctx, rootNavigator: true).pop(); } : null,
                child: Text(paid ? bt('DONE') : bt('WAITING FOR PAYMENT'), style: const TextStyle(fontWeight: FontWeight.w900)),
              )),
            ],
          );
        }),
      );
    } finally {
      paymentPoll?.cancel();
    }
    if (mounted && latest.paymentStatus?.toLowerCase() == 'paid') {
      await _showCustomerRating(latest);
    }
  }

  Future<void> _showCustomerRating(CustomerBooking booking) async {
    try {
      final state = await CustomerRatingService().loadBookingRating(booking.id);
      if (!mounted || state['eligible'] != true || state['rating'] != null) return;
    } catch (_) {
      return;
    }
    var selectedStars = 5;
    var saving = false;
    var error = '';
    final comment = TextEditingController();
    try {
      await showDialog<void>(
        context: context,
        useRootNavigator: true,
        barrierDismissible: true,
        builder: (dialogContext) => StatefulBuilder(builder: (dialogContext, refresh) => AlertDialog(
          shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(26)),
          title: const Text('Rate your Hero', style: TextStyle(fontWeight: FontWeight.w900, color: qorzInk)),
          content: Column(mainAxisSize: MainAxisSize.min, children: [
            const Text('How was your trip experience?', textAlign: TextAlign.center,
              style: TextStyle(color: Color(0xFF786F66), fontSize: 13)),
            const SizedBox(height: 12),
            Row(mainAxisAlignment: MainAxisAlignment.center, children: List.generate(5, (index) => IconButton(
              onPressed: saving ? null : () => refresh(() => selectedStars = index + 1),
              icon: Icon(index < selectedStars ? Icons.star_rounded : Icons.star_outline_rounded,
                color: qorzOrange, size: 31),
              padding: EdgeInsets.zero,
              constraints: const BoxConstraints(minWidth: 38, minHeight: 42),
            ))),
            Text('$selectedStars / 5', style: const TextStyle(fontWeight: FontWeight.w800, color: qorzInk)),
            const SizedBox(height: 12),
            TextField(controller: comment, enabled: !saving, maxLength: 500, maxLines: 2,
              decoration: const InputDecoration(hintText: 'Add a comment (optional)', border: OutlineInputBorder())),
            if (error.isNotEmpty) Padding(padding: const EdgeInsets.only(top: 8),
              child: Text(error, style: const TextStyle(color: qorzRed, fontSize: 12))),
          ]),
          actions: [
            TextButton(onPressed: saving ? null : () => Navigator.of(dialogContext, rootNavigator: true).pop(), child: const Text('LATER')),
            FilledButton(
              onPressed: saving ? null : () async {
                refresh(() { saving = true; error = ''; });
                try {
                  await CustomerRatingService().submitBookingRating(bookingId: booking.id, rating: selectedStars, comment: comment.text);
                  if (dialogContext.mounted) Navigator.of(dialogContext, rootNavigator: true).pop();
                  if (mounted) _notice('Thank you for rating your Hero.');
                } catch (e) {
                  if (dialogContext.mounted) refresh(() {
                    saving = false;
                    error = e.toString().replaceFirst('Exception: ', '');
                  });
                }
              },
              style: FilledButton.styleFrom(backgroundColor: qorzOrange),
              child: saving
                  ? const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2, color: Colors.white))
                  : const Text('SUBMIT RATING'),
            ),
          ],
        )),
      );
    } finally {
      comment.dispose();
    }
  }

  Future<void> _showSavedLocations() async {
    Navigator.of(context, rootNavigator: true).pop();
    var rows = <Map<String, dynamic>>[];
    var loading = true;
    String? error;
    await showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      isDismissible: false,
      enableDrag: false,
      backgroundColor: Colors.transparent,
      builder: (sheetContext) => PopScope(canPop: false, child: StatefulBuilder(builder: (sheetContext, refresh) {
        Future<void> load() async {
          refresh(() { loading = true; error = null; });
          try { rows = await data.loadSavedLocations(); }
          catch (e) { error = e.toString().replaceFirst('Exception: ', ''); }
          if (sheetContext.mounted) refresh(() => loading = false);
        }
        Future<void> edit([Map<String, dynamic>? row]) async {
          final label = TextEditingController(text: row?['label']?.toString() ?? '');
          final place = TextEditingController(text: row?['place']?.toString() ?? '');
          final formKey = GlobalKey<FormState>();
          final ok = await _qorzMenuDialog<bool>(sheetContext, child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(row == null ? 'Add saved location' : 'Edit saved location'), Form(key: formKey, child: Column(mainAxisSize: MainAxisSize.min, children: [
                TextFormField(controller: label, decoration: const InputDecoration(labelText: 'Label (Home, Work...)'), validator: (v) => v == null || v.trim().isEmpty ? 'Enter a label.' : null),
                const SizedBox(height: 10),
                TextFormField(controller: place, minLines: 2, maxLines: 3, decoration: const InputDecoration(labelText: 'Full address', alignLabelWithHint: true), validator: (v) => v == null || v.trim().isEmpty ? 'Enter an address.' : null),
                Align(alignment: Alignment.centerLeft, child: TextButton.icon(onPressed: () async {
                  final chosen = await showModalBottomSheet<LatLng>(context: context, useRootNavigator: true, isScrollControlled: true, builder: (ctx) { LatLng point = const LatLng(12.9716, 77.5946); return StatefulBuilder(builder: (ctx, refresh) => SizedBox(height: MediaQuery.of(ctx).size.height * .78, child: Column(children: [const Padding(padding: EdgeInsets.all(16), child: Text('Tap the map to pin your location')), Expanded(child: QorzMapView(center: point, zoom: 13, markers: [QorzMapMarker(id: 'pin', position: point, color: qorzRed, radius: 10)], onTap: (position) => refresh(() => point = position))), SafeArea(child: FilledButton(onPressed: () => Navigator.of(ctx).pop(point), child: const Text('USE THIS LOCATION')))]))); });
                  if (chosen == null) return;
                  try { final result = await _reverseGeocode(chosen.latitude, chosen.longitude); if (sheetContext.mounted) place.text = result['label'].toString(); } catch (e) { if (mounted) _notice(e.toString().replaceFirst('Exception: ', ''), error: true); }
                }, icon: const Icon(Icons.map_outlined), label: const Text('PIN ON MAP'))),
              ])) ]), actions: [
                TextButton(onPressed: () => Navigator.of(context, rootNavigator: true).pop(false), child: const Text('CANCEL')),
                FilledButton(onPressed: () {
                  if (formKey.currentState!.validate()) Navigator.of(context, rootNavigator: true).pop(true);
                }, child: const Text('SAVE')),
              ],
          );
          if (ok == true) {
            try {
              await data.saveCustomerLocation(id: row?['id']?.toString(), label: label.text, place: place.text);
              await load();
              if (mounted) _notice('Saved location updated.');
            } catch (e) { if (mounted) _notice(e.toString().replaceFirst('Exception: ', ''), error: true); }
          }
          label.dispose(); place.dispose();
        }
        Future<void> remove(Map<String, dynamic> row) async {
          final yes = await _qorzMenuDialog<bool>(sheetContext, child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
            const Text('Delete saved location?'), Text('Delete "${row['label']}" from your saved locations?') ]), actions: [
              TextButton(onPressed: () => Navigator.of(context, rootNavigator: true).pop(false), child: const Text('NO')),
              FilledButton(onPressed: () => Navigator.of(context, rootNavigator: true).pop(true), child: const Text('YES, DELETE')),
            ],
          );
          if (yes == true) {
            try { await data.deleteCustomerLocation(row['id'].toString()); await load(); }
            catch (e) { if (mounted) _notice(e.toString().replaceFirst('Exception: ', ''), error: true); }
          }
        }
        if (loading && rows.isEmpty && error == null) Future.microtask(load);
        return SafeArea(child: Container(
          height: MediaQuery.of(sheetContext).size.height * .78,
          decoration: const BoxDecoration(color: Colors.white, borderRadius: BorderRadius.vertical(top: Radius.circular(26))),
          child: Column(children: [
            Padding(padding: const EdgeInsets.fromLTRB(20, 20, 12, 12), child: Row(
              crossAxisAlignment: CrossAxisAlignment.center,
              children: [
                const Expanded(child: QorzSectionHeader(
                  title: 'Saved Locations',
                  subtitle: 'Manage your frequent pickup and drop points.',
                )),
                IconButton(onPressed: () => edit(), icon: const Icon(Icons.add_location_alt_rounded, color: qorzOrange), tooltip: 'Add location'),
                IconButton(onPressed: () => Navigator.pop(sheetContext), icon: const Icon(Icons.close_rounded)),
              ],
            )),
            const Divider(height: 1),
            Expanded(child: loading
              ? const Padding(
                  padding: EdgeInsets.all(18),
                  child: Center(child: QorzFeedbackPanel(
                    title: 'Loading saved locations',
                    message: 'Please wait while your places are retrieved.',
                    loading: true,
                  )),
                )
              : error != null
                ? Padding(
                    padding: const EdgeInsets.all(18),
                    child: Center(child: QorzFeedbackPanel(
                      title: 'Saved locations could not be loaded',
                      message: error!,
                      icon: Icons.cloud_off_rounded,
                      isError: true,
                      actionLabel: 'RETRY',
                      onAction: load,
                    )),
                  )
                : rows.isEmpty
                  ? Padding(
                      padding: const EdgeInsets.all(18),
                      child: Center(child: QorzFeedbackPanel(
                        title: 'No saved locations yet',
                        message: 'Add Home, Work or another place for faster booking.',
                        icon: Icons.location_off_outlined,
                        actionLabel: 'ADD LOCATION',
                        onAction: edit,
                      )),
                    )
                  : ListView.separated(
                      padding: const EdgeInsets.all(16),
                      itemCount: rows.length,
                      separatorBuilder: (_, __) => const Divider(height: 1),
                      itemBuilder: (ctx, index) {
                        final row = rows[index];
                        return ListTile(
                          contentPadding: EdgeInsets.zero,
                          leading: const CircleAvatar(backgroundColor: Color(0xFFFFF0E3), child: Icon(Icons.place_rounded, color: qorzOrange)),
                          title: Text(row['label']?.toString() ?? 'Saved location', style: const TextStyle(fontWeight: FontWeight.w800)),
                          subtitle: Text(row['place']?.toString() ?? ''),
                          trailing: PopupMenuButton<String>(
                            onSelected: (v) { if (v == 'edit') edit(row); if (v == 'delete') remove(row); },
                            itemBuilder: (_) => const [
                              PopupMenuItem(value: 'edit', child: Text('Edit')),
                              PopupMenuItem(value: 'delete', child: Text('Delete')),
                            ],
                          ),
                        );
                      },
                    )),
          ]),
        ));
      })),
    );
  }

  // UI only: menu options open like My Profile (bottom sheet).
  // Swipe down, back press and outside tap close it. Return values are unchanged,
  // so Supabase / data.* calls that use the result work exactly as before.
  Future<T?> _qorzMenuDialog<T>(BuildContext ctx, {required Widget child, required List<Widget> actions, bool orange = false}) => showModalBottomSheet<T>(
    context: ctx, isScrollControlled: true, isDismissible: true, enableDrag: true,
    backgroundColor: Colors.transparent,
    builder: (sheetContext) => DraggableScrollableSheet(
      initialChildSize: .8, minChildSize: .45, maxChildSize: .95, expand: false,
      builder: (sheetContext, scroll) => Container(
        decoration: const BoxDecoration(color: Colors.white, borderRadius: BorderRadius.vertical(top: Radius.circular(26))),
        child: ListView(controller: scroll, padding: const EdgeInsets.fromLTRB(22, 10, 22, 26), children: [
          Center(child: Container(width: 44, height: 5, decoration: BoxDecoration(color: const Color(0xFFE3D8CC), borderRadius: BorderRadius.circular(99)))),
          const SizedBox(height: 14),
          Align(
            alignment: Alignment.centerLeft,
            child: Image.asset('assets/qorz_tm_only_logo.png', width: 132, height: 44, fit: BoxFit.contain),
          ),
          const Divider(),
          DefaultTextStyle.merge(style: TextStyle(color: orange ? qorzOrange : Colors.black, height: 1.45), child: child),
          const SizedBox(height: 16),
          Theme(data: Theme.of(sheetContext).copyWith(textButtonTheme: TextButtonThemeData(style: TextButton.styleFrom(foregroundColor: Colors.black)), filledButtonTheme: FilledButtonThemeData(style: FilledButton.styleFrom(backgroundColor: qorzOrange, foregroundColor: Colors.white))), child: Wrap(alignment: WrapAlignment.end, spacing: 8, children: actions)),
        ]),
      ),
    ),
  );
  Future<void> _showPolicyPicker() async {
    final choice = await _qorzMenuDialog<String>(context, child: Column(mainAxisSize: MainAxisSize.min, children: [
      const Text('Policies', style: TextStyle(fontSize: 22, fontWeight: FontWeight.w800)),
      for (final name in ['Cancellation Policy', 'Booking Policy', 'Privacy Policy', 'Refund Policy', 'Safety Policy'])
        ListTile(title: Text(name), trailing: const Icon(Icons.chevron_right), onTap: () => Navigator.of(context, rootNavigator: true).pop(name)),
    ]), actions: [TextButton(onPressed: () => Navigator.of(context, rootNavigator: true).pop(), child: const Text('CLOSE'))]);
    if (!mounted || choice == null) return;
    if (choice == 'Cancellation Policy') { await _showCancellationPolicy(); }
    else if (choice == 'Booking Policy') { await _showBookingPolicy(); }
    else { await _showLegalInfo(choice); }
  }

  Future<void> _showBookingPolicy() async {
    await _qorzMenuDialog<void>(context, child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
      const Text('QORZ Booking Policy', style: TextStyle(fontSize: 22, fontWeight: FontWeight.w800)), const SizedBox(height: 10), const Text(
        'A booking is confirmed only after a Hero accepts your ride.\n\n'
        'Please verify pickup and drop locations, selected service, vehicle option, fare estimate and booking time before confirming.\n\n'
        'Please be ready at the pickup location when the Hero arrives. First 5 minutes waiting is free. After that, waiting charge of Rs.1.5 per minute may apply.\n\n'
        'Please check vehicle number and Hero details before starting the trip. Do not share your trip-start OTP until you are physically with the assigned Hero and ready to begin the trip.\n\n'
        'Extra stops, route change or extra distance may change the final fare. Toll and parking, if any, are extra.\n\n'
        'For seat sharing, pickup and drop points may be shared with other passengers on the same route. For airport rides, please book early and keep extra time for traffic.\n\n'
        'Keep your registered phone reachable for trip updates. Cancellation is subject to the QORZ Cancellation Policy.'
      ) ]), actions: [TextButton(onPressed: () => Navigator.of(context, rootNavigator: true).pop(), child: const Text('CLOSE'))],
    );
  }

  String _legalText(String title) {
    if (title == 'Privacy Policy') return
      'QORZ collects your name, mobile number, email (if added), pickup/drop location and booking details to provide ride service.\n\n'
      'Your live location is used only for booking, pickup, trip tracking and safety.\n\n'
      'Your mobile number may be shared with the assigned Hero only for trip coordination.\n\n'
      'QORZ does not sell your personal data. Booking history is stored to improve service, support and safety.\n\n'
      'You can contact QORZ Support at 8147004744 to update or delete your account details.\n\n'
      'By using QORZ, you agree to receive OTP, booking updates and service messages on call, SMS or WhatsApp.';
    if (title == 'Refund Policy') return
      'Trip payment made directly to the Hero is normally non-refundable after trip completion.\n\n'
      'If any amount is paid through the app and the trip is cancelled by QORZ or the Hero, eligible refund will be processed to the original payment method.\n\n'
      'Refund time may depend on bank / payment provider.\n\n'
      'For payment issues, contact QORZ Support at 8147004744 with booking details.';
    if (title == 'Safety Policy') return
      'Always verify vehicle number before boarding.\n\n'
      'Share trip details with family or friends when needed.\n\n'
      'Do not ask the Hero to break traffic rules or overspeed.\n\n'
      'In emergency, contact local police / emergency services first, then inform QORZ Support at 8147004744.\n\n'
      'Heroes and customers must treat each other with respect.';
    return
      'Welcome to QORZ. By using the QORZ app, you agree to these Terms & Conditions.\n\n'
      'QORZ provides a platform to book cabs, drivers, seat sharing and airport rides.\n\n'
      'You must provide correct name, mobile number and pickup/drop details.\n\n'
      'Ride fare shown in the app is an estimate. Final fare may change based on actual distance, time, toll, parking and waiting.\n\n'
      'Payment for the trip is to be made directly to the Hero/driver unless the app shows another payment option.\n\n'
      'Misbehaviour, damage to vehicle, or illegal activity during the trip is strictly not allowed.\n\n'
      'QORZ may suspend or block an account for misuse, fake bookings or repeated cancellations.\n\n'
      'QORZ is a technology platform connecting customers and Heroes. The trip service is provided by the Hero.\n\n'
      'For support, contact QORZ at 8147004744 or visit qorz.in.';
  }

  Future<void> _showLegalInfo(String title) async {
    await _qorzMenuDialog<void>(context, child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
      Text(title, style: const TextStyle(fontSize: 22, fontWeight: FontWeight.w800)), const SizedBox(height: 10), Text(_legalText(title)) ]), actions: [
        TextButton(onPressed: () => Navigator.of(context, rootNavigator: true).pop(), child: const Text('CLOSE')),
      ],
    );
  }

  Future<void> _confirmLogout() async {
    Navigator.of(context, rootNavigator: true).pop();
    final yes = await _qorzMenuDialog<bool>(context, child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
      const Text('Confirm logout', style: TextStyle(fontSize: 22, fontWeight: FontWeight.w800)), const Text('Are you sure you want to log out of QORZ?') ]), actions: [
        TextButton(onPressed: () => Navigator.of(context, rootNavigator: true).pop(false), child: const Text('NO')),
        FilledButton(style: FilledButton.styleFrom(backgroundColor: qorzRed),
          onPressed: () => Navigator.of(context, rootNavigator: true).pop(true), child: const Text('YES, LOG OUT')),
      ],
    );
    if (yes == true) await logout();
  }

  Future<void> _showWalletUnavailable() async {
    Navigator.of(context, rootNavigator: true).pop();
    await _qorzMenuDialog<void>(context, child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
      const Text('QORZ Wallet', style: TextStyle(fontSize: 22, fontWeight: FontWeight.w800)), const Text('The customer wallet is not connected in this app yet. No wallet balance or payment details are available to display.') ]), actions: [TextButton(onPressed: () => Navigator.of(context, rootNavigator: true).pop(), child: const Text('CLOSE'))],
    );
  }

  Future<void> _showCancellationPolicy() async {
    await _qorzMenuDialog<void>(context, child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
        const Text('QORZ Cancellation Policy', style: TextStyle(fontSize: 22, fontWeight: FontWeight.w800, color: qorzOrange)), const SizedBox(height: 10), const Text('You may cancel a booking in the app before the Hero confirms arrival at your pickup location.\n\nOnce the Hero confirms arrival, the in-app cancellation option is disabled. If cancellation is still necessary, call QORZ Support at 8147004744. Support will record and handle the request.\n\nPlease cancel only if necessary after a Hero accepts. Repeated cancellations may restrict your account.\n\nIf the Hero cancels or does not arrive, you can book again. No charge will apply from your side for that cancelled trip.\n\nQORZ may cancel a booking due to safety, wrong location, unreachable customer or misuse.', style: TextStyle(color: qorzOrange)) ]), actions: [TextButton(onPressed: () => Navigator.pop(context), child: const Text('CLOSE'))], orange: true,
    );
  }

  void _notice(String s,{bool error=false}){if(!mounted)return;ScaffoldMessenger.of(context).showSnackBar(SnackBar(content:Text(s),backgroundColor:error?qorzRed:const Color(0xFF287A43)));}
  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    _homeScrollController.dispose();
    _pickupFocus.dispose();
    _dropFocus.dispose();
    pickup.dispose();
    destination.dispose();
    pickupNote.dispose();
    _promotionTimer?.cancel();
    for (final watch in _activeBookingWatches.values) {
      unawaited(watch.close());
    }
    _activeBookingWatches.clear();
    _currentLocationRefreshTimer?.cancel();
    _pickupSearchTimer?.cancel();
    _dropSearchTimer?.cancel();
    _promotionController.dispose();
    super.dispose();
  }

  Future<void> logout() async {
    // Remove this device's FCM token while the authenticated session is still available.
    try {
      await CustomerPushService.instance.unregisterCurrentToken();
    } catch (error) {
      debugPrint('QORZ Customer push-token logout cleanup failed: $error');
    }
    await storage.delete(key: 'customer_access_token');
    await storage.delete(key: 'customer_refresh_token');
    await storage.delete(key: 'customer_user_id');
    if (!mounted) return;
    Navigator.of(context).pushAndRemoveUntil(
      MaterialPageRoute(builder: (_) => const LoginScreen()),
      (_) => false,
    );
  }

  void _closeDrawer() {
    if (scaffoldKey.currentState?.isDrawerOpen == true) Navigator.of(context).pop();
  }

  Future<void> _confirmExit() async {
    if (!mounted || _exitDialogOpen) return;
    if (scaffoldKey.currentState?.isDrawerOpen == true) { _closeDrawer(); return; }
    _exitDialogOpen = true;
    try {
      final yes = await _qorzMenuDialog<bool>(context,
        child: const Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text('Exit QORZ?', style: TextStyle(fontSize: 22, fontWeight: FontWeight.w800)),
          SizedBox(height: 8),
          Text('Are you sure you want to exit the app?'),
        ]),
        actions: [
          TextButton(onPressed: () => Navigator.of(context, rootNavigator: true).pop(false), child: const Text('NO')),
          FilledButton(style: FilledButton.styleFrom(backgroundColor: qorzOrange),
            onPressed: () => Navigator.of(context, rootNavigator: true).pop(true), child: const Text('YES, EXIT')),
        ]);
      if (yes == true && mounted) await SystemNavigator.pop();
    } finally { _exitDialogOpen = false; }
  }

  Widget _drawerTile(IconData icon, String title, VoidCallback onTap, {bool destructive = false}) => ListTile(
    contentPadding: const EdgeInsets.symmetric(horizontal: 14),
    minLeadingWidth: 0, horizontalTitleGap: 16,
    leading: CircleAvatar(radius: 19, backgroundColor: destructive ? const Color(0xFFFFEEEE) : const Color(0xFFFFEDE0),
      child: Icon(icon, color: destructive ? qorzRed : qorzOrange, size: 21)),
    title: Text(title, style: TextStyle(fontSize: 15, fontWeight: FontWeight.w600, color: destructive ? qorzRed : qorzInk)),
    trailing: destructive ? null : const Icon(Icons.chevron_right_rounded, color: Color(0xFF858585), size: 22),
    onTap: onTap,
  );

  Widget _customerDrawer() {
    final profile = _drawerProfile;
    final customerId = profile?.id ?? '';
    final displayName = profile == null ? (_drawerProfileLoading ? 'Loading profile…' : 'Customer') : profile.name.trim().isEmpty ? 'Customer' : profile.name.trim();
    const line = Divider(height: 1, thickness: 1, color: Color(0xFFE5E5E5));
    BoxDecoration card() => BoxDecoration(color: const Color(0xFFF7F7F7), borderRadius: BorderRadius.circular(18), border: Border.all(color: const Color(0xFFEEEEEE)));
    return Drawer(
      backgroundColor: Colors.white,
      child: SafeArea(child: ListView(padding: const EdgeInsets.fromLTRB(18, 14, 18, 16), children: [
        Row(children: [
          Expanded(child: Row(children: [
            Container(width: 72, height: 72, padding: const EdgeInsets.all(4),
              decoration: BoxDecoration(shape: BoxShape.circle, border: Border.all(color: qorzOrange, width: 2)),
              child: _profileAvatarImage()),
            const SizedBox(width: 14),
            Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(displayName, style: const TextStyle(fontSize: 22, fontWeight: FontWeight.w800, color: qorzInk)),
              const SizedBox(height: 4),
              const Text('Customer ID', style: TextStyle(fontSize: 12, fontWeight: FontWeight.w700, color: QorzDesign.muted)),
              const SizedBox(height: 3),
              Row(
                children: [
                  Expanded(
                    child: Text(
                      customerId.isEmpty
                          ? '—'
                          : '••••••${customerId.length > 6 ? customerId.substring(customerId.length - 6) : customerId}',
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: const TextStyle(fontSize: 13, letterSpacing: .5, fontWeight: FontWeight.w700, color: qorzInk),
                    ),
                  ),
                  if (customerId.isNotEmpty)
                    IconButton(
                      tooltip: 'Copy customer ID',
                      visualDensity: VisualDensity.compact,
                      constraints: const BoxConstraints(minWidth: 36, minHeight: 36),
                      onPressed: () async {
                        await Clipboard.setData(ClipboardData(text: customerId));
                        if (mounted) _notice('Customer ID copied.');
                      },
                      icon: const Icon(Icons.copy_rounded, size: 16, color: qorzOrange),
                    ),
                ],
              ),
              const SizedBox(height: 3),
              Text(profile == null || profile.phone.isEmpty ? 'Phone: —' : profile.phone, style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w600, color: qorzInk)),
            ])),
          ])),
          IconButton(tooltip: 'Close', onPressed: _closeDrawer, icon: const Icon(Icons.close_rounded, color: qorzInk)),
        ]),
        const SizedBox(height: 22),
        Container(decoration: card(), padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 12), child: Row(children: [
          const CircleAvatar(radius: 20, backgroundColor: Color(0xFFFFEDE0), child: Icon(Icons.account_balance_wallet_outlined, color: qorzOrange)),
          const SizedBox(width: 10),
          const Expanded(child: Text('QORZ Wallet', style: TextStyle(fontWeight: FontWeight.w700, color: qorzInk))),
          FilledButton(onPressed: _showWalletUnavailable, style: FilledButton.styleFrom(backgroundColor: qorzOrange), child: const Text('Wallet')),
        ])),
        const SizedBox(height: 18),
        Container(decoration: card(), child: Column(children: [
          _drawerTile(Icons.directions_car_outlined, 'My Trips', () { _closeDrawer(); _showTrips(); }), line,
          _drawerTile(Icons.account_balance_wallet_outlined, 'Wallet', _showWalletUnavailable), line,
          _drawerTile(Icons.bookmark_border_rounded, 'Saved Locations', _showSavedLocations), line,
          _drawerTile(Icons.notifications_none_rounded, 'Notifications', () { _closeDrawer(); _showNotifications(); }), line,
          _drawerTile(Icons.support_agent_rounded, 'Help & Support', () { _closeDrawer(); _showSupport(); }),
        ])),
        const Padding(padding: EdgeInsets.fromLTRB(8, 20, 0, 10), child: Text('ABOUT', style: TextStyle(letterSpacing: 2, color: Color(0xFF777777), fontSize: 12))),
        Container(decoration: card(), child: Column(children: [
          _drawerTile(Icons.policy_outlined, 'Policies', () { _closeDrawer(); _showPolicyPicker(); }), line,
          _drawerTile(Icons.description_outlined, 'Terms & Conditions', () { _closeDrawer(); _showLegalInfo('Terms & Conditions'); }), line,
          _drawerTile(Icons.share_outlined, 'Share QORZ App', () async {
            _closeDrawer();
            await Share.share('Book your rides with QORZ. Download the Customer app: https://customer.qorz.in');
          }),
        ])),
        const SizedBox(height: 24),
        const Center(child: Text('Follow @qorzapp', style: TextStyle(fontSize: 14, fontWeight: FontWeight.w700, color: qorzInk))),
        const SizedBox(height: 12),
        Row(mainAxisAlignment: MainAxisAlignment.center, children: [
          _brandSocialButton('YouTube', const Color(0xFFFF0000), 'https://www.youtube.com/@qorzapp'),
          const SizedBox(width: 20),
          _brandSocialButton('Facebook', const Color(0xFF1877F2), 'https://www.facebook.com/qorzapp'),
          const SizedBox(width: 20),
          _brandSocialButton('Instagram', const Color(0xFFE1306C), 'https://www.instagram.com/qorzapp'),
        ]),
        const SizedBox(height: 18),
        line,
        _drawerTile(Icons.logout_rounded, 'Logout', _confirmLogout, destructive: true),
      ])),
    );
  }

  Widget _brandSocialButton(String name, Color color, String url) {
    final FaIconData brandIcon = name == 'YouTube'
        ? FontAwesomeIcons.youtube
        : name == 'Facebook'
            ? FontAwesomeIcons.facebook
            : FontAwesomeIcons.instagram;
    return Tooltip(
      message: name,
      child: InkWell(
        borderRadius: BorderRadius.circular(12),
        onTap: () => launchUrl(Uri.parse(url), mode: LaunchMode.externalApplication),
        child: SizedBox(
          width: 44,
          height: 44,
          child: Center(child: FaIcon(brandIcon, color: color, size: 30)),
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    return PopScope(
      canPop: false,
      onPopInvokedWithResult: (didPop, result) { if (!didPop) _confirmExit(); },
      child: Scaffold(
      key: scaffoldKey,
      resizeToAvoidBottomInset: true,
      backgroundColor: QorzDesign.canvas,
      drawer: _customerDrawer(),
      body: Stack(children: [
        const QorzBackdrop(),
        SafeArea(
          child: Column(
            children: [
              Padding(
                padding: const EdgeInsets.fromLTRB(24, 12, 24, 8),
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
                            image: AssetImage('assets/qorz_tm_only_logo.png'),
                            height: 100, width: 380, fit: BoxFit.contain,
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
                  controller: _homeScrollController,
                  keyboardDismissBehavior: ScrollViewKeyboardDismissBehavior.manual,
                  padding: const EdgeInsets.fromLTRB(20, 14, 20, 210),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      const QorzSectionHeader(
                        title: 'Where are you going?',
                        subtitle: 'Choose a service and plan your next ride.',
                      ),
                      const SizedBox(height: 18),
                      QorzSurfaceCard(
                        padding: const EdgeInsets.all(18),
                        radius: 24,
                        child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                          const Text('BOOK YOUR RIDE', style: TextStyle(color: qorzInk, fontWeight: FontWeight.w900, fontSize: 16, letterSpacing: .5)),
                          const SizedBox(height: 4),
                          const Text('Choose a service, add your trip locations and review the details before booking.', style: TextStyle(color: Color(0xFF786F66), fontSize: 12, height: 1.4)),
                          const SizedBox(height: 12),
                          _bookingProgressSteps(),
                          const SizedBox(height: 14),
                          Row(children: [
                            _serviceChoice('Cab', Icons.local_taxi_rounded),
                            const SizedBox(width: 8),
                            _serviceChoice('Driver', Icons.person_pin_circle_rounded),
                            const SizedBox(width: 8),
                            _serviceChoice('Seat Sharing', Icons.event_seat_rounded),
                          ]),
                          const SizedBox(height: 14),
                          if (service == 'Driver') ...[
                            _driverBookingOptions(),
                          ] else ...[
                            _locationField('Pickup location', Icons.my_location_rounded, pickup, true),
                            if (service != 'Seat Sharing') Padding(
                              padding: const EdgeInsets.symmetric(vertical: 5),
                              child: Align(alignment: Alignment.centerRight, child: TextButton.icon(
                                style: TextButton.styleFrom(visualDensity: VisualDensity.compact, padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 6)),
                                onPressed: _swapLocations, icon: const Icon(Icons.swap_vert_rounded, size: 18),
                                label: const Text('Swap pickup and drop'))),
                            ),
                            _locationField('Where to?', Icons.location_on_rounded, destination, false),
                            if (service != 'Seat Sharing') Padding(
                              padding: const EdgeInsets.only(top: 8),
                              child: TextField(
                                controller: pickupNote,
                                maxLength: 120,
                                textCapitalization: TextCapitalization.sentences,
                                decoration: InputDecoration(
                                  labelText: 'Pickup note / landmark (optional)',
                                  hintText: 'Add a nearby landmark or pickup instruction',
                                  prefixIcon: const Icon(Icons.place_outlined),
                                  counterText: '',
                                  filled: true,
                                  fillColor: Colors.white,
                                  border: OutlineInputBorder(borderRadius: BorderRadius.circular(14)),
                                ),
                              ),
                            ),
                            if (service != 'Seat Sharing' && routeLoading) const Padding(padding: EdgeInsets.only(top: 8), child: LinearProgressIndicator(minHeight: 2)),
                            if (service != 'Seat Sharing' && _routeError != null) Padding(
                              padding: const EdgeInsets.only(top: 10),
                              child: QorzFeedbackPanel(
                                title: 'Route unavailable',
                                message: 'We could not calculate the road route. Check the locations or connection, then try again.',
                                icon: Icons.map_outlined,
                                isError: true,
                                actionLabel: 'TRY AGAIN',
                                onAction: _calculateRoadRoute,
                              ),
                            ),
                            if (service != 'Seat Sharing' && routeKm != null && selectedPickup != null && selectedDrop != null) ...[_routePreviewCard(), if (service == 'Cab') _sharedBookingOptions()],
                            if (service == 'Seat Sharing') _seatSharingBookingOptions(),
                            if (rentalPackage && routeKm != null && service == 'Cab' && !_isCityTrip(selectedPickup!, selectedDrop!)) _outstationRentalDaysSelector(),
                            if (routeKm != null && service == 'Cab') _vehicleSelectionList(),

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
        if (tab == 0 && _activeTrackingBooking() != null && !(selectedPickup != null && selectedDrop != null && (service == 'Cab' || service == 'Driver' || service == 'Seat Sharing')))
          Positioned(
            left: 16, right: 16, bottom: MediaQuery.of(context).viewInsets.bottom > 0 ? MediaQuery.of(context).viewInsets.bottom + 12 : 84,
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
        else if (tab == 0 && selectedPickup != null && selectedDrop != null && (service == 'Cab' || service == 'Driver' || service == 'Seat Sharing'))
          Positioned(
            left: 16, right: 16, bottom: 84,
            child: SafeArea(top: false, child: Container(
              height: 64, padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
              decoration: BoxDecoration(color: Colors.white, borderRadius: BorderRadius.circular(20),
                border: Border.all(color: QorzDesign.border),
                boxShadow: [BoxShadow(color: QorzDesign.ink.withValues(alpha: .08), blurRadius: 22, offset: const Offset(0, 8))]),
              child: Row(children: [
                if (service != 'Seat Sharing') Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisAlignment: MainAxisAlignment.center, children: [
                  Text(service == 'Driver' ? 'ESTIMATED DRIVER FARE' : 'FINAL ESTIMATED FARE',
                    style: const TextStyle(fontSize: 8, letterSpacing: .7, fontWeight: FontWeight.w900, color: Color(0xFF786F66))),
                  Text(routeKm == null && service == 'Cab'
                    ? (routeLoading ? 'Calculating…' : _routeError != null ? 'Route unavailable' : 'Select route')
                    : service == 'Driver'
                    ? '₹' + (driverTripArea == 'city' ? 299 : 1300 * _driverOutstationDays).toString()
                    : service == 'Cab' && selectedVehicle == 'Auto'
                      ? (_autoFare() > 0 ? '₹' + _autoFare().toStringAsFixed(2) : _autoTariffsLoading ? 'Loading tariff…' : 'Tariff unavailable')
                      : '₹' + _fareForVehicle(selectedVehicle).round().toString(),
                    style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w900, color: qorzInk)),
                ])) else const Expanded(child: Text('Find available Hero trips', style: TextStyle(fontSize: 11, fontWeight: FontWeight.w900, color: qorzInk))),
                SizedBox(height: 46, child: FilledButton(
                  style: FilledButton.styleFrom(backgroundColor: qorzOrange, disabledBackgroundColor: const Color(0xFFE89A62), disabledForegroundColor: Colors.white, padding: const EdgeInsets.symmetric(horizontal: 20),
                    shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14))),
                  onPressed: bookingBusy || (routeLoading && service != 'Seat Sharing') ? null
                    : _bookOrCalculate,
                  child: Row(mainAxisSize: MainAxisSize.min, children: [
                    if (bookingBusy || (routeLoading && service != 'Seat Sharing')) ...[
                      const SizedBox(width: 16, height: 16, child: CircularProgressIndicator(strokeWidth: 2, color: Colors.white)),
                      const SizedBox(width: 8),
                    ],
                    Text(bookingBusy ? 'BOOKING…' : (routeLoading && service != 'Seat Sharing') ? 'CALCULATING…' : service == 'Seat Sharing' ? 'SEARCH' : 'BOOK NOW', style: const TextStyle(fontWeight: FontWeight.w900, letterSpacing: .5)),
                  ]),
                )),
              ]),
            )),
          ),
        if (MediaQuery.of(context).viewInsets.bottom == 0) Positioned(
          left: 22,
          right: 22,
          // Keep the floating navigation anchored to the physical screen
          // bottom when the keyboard resizes the body. The keyboard may
          // cover it while typing; it must not float above the keyboard.
          bottom: 8,
          child: SafeArea(
            top: false,
            child: Container(
              height: 72,
              padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 5),
              decoration: BoxDecoration(
                color: Colors.white,
                borderRadius: BorderRadius.circular(24),
                border: Border.all(color: QorzDesign.border),
                boxShadow: [
                  BoxShadow(color: QorzDesign.ink.withValues(alpha: .09), blurRadius: 24, offset: const Offset(0, 8)),
                ],
              ),
              child: Row(children: [
                _bottomItem(0, 'Home', Icons.home_rounded, () => setState(() { _homeTabRequest++; tab = 0; })),
                _bottomItem(1, 'My Bookings', Icons.receipt_long_rounded, () => _openHomeTab(1, _showTrips)),
                _bottomItem(2, 'Categories', Icons.grid_view_rounded, () => _openHomeTab(2, _showCategories)),
                _bottomItem(3, 'Support', Icons.support_agent_rounded, () => _openHomeTab(3, _showSupport)),
                _bottomItem(4, 'Profile', Icons.person_rounded, () => _openHomeTab(4, _showProfile)),
              ]),
            ),
          ),
        ),
      ]),
      ),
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
      child: ClipRRect(
        borderRadius: BorderRadius.circular(18),
        clipBehavior: Clip.antiAlias,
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
          child: AnimatedScale(
            scale: pressed ? .92 : 1,
            duration: const Duration(milliseconds: 120),
            curve: Curves.easeOutBack,
            child: Column(
              mainAxisAlignment: MainAxisAlignment.center,
              mainAxisSize: MainAxisSize.min,
              children: [
                SizedBox(
                  height: 25,
                  child: Center(
                    child: index == 4
                        ? SizedBox(width: 23, height: 23, child: ClipOval(child: _profileAvatarImage()))
                        : index == 1
                            ? Stack(clipBehavior: Clip.none, children: [
                                Icon(icon, size: 22, color: selected ? qorzOrange : qorzInk),
                                if (_chatUnreadTotal > 0) Positioned(right: -12, top: -8, child: Container(
                                  constraints: const BoxConstraints(minWidth: 17, minHeight: 17),
                                  padding: const EdgeInsets.symmetric(horizontal: 4, vertical: 1),
                                  decoration: const BoxDecoration(color: qorzRed, shape: BoxShape.circle),
                                  child: Text(_chatUnreadTotal > 99 ? '99+' : '$_chatUnreadTotal', textAlign: TextAlign.center, style: const TextStyle(color: Colors.white, fontSize: 9, fontWeight: FontWeight.w900)),
                                )),
                              ])
                            : Icon(icon, size: 22, color: selected ? qorzOrange : qorzInk),
                  ),
                ),
                const SizedBox(height: 2),
                Text(
                  tooltip,
                  maxLines: 1,
                  softWrap: false,
                  overflow: TextOverflow.ellipsis,
                  textAlign: TextAlign.center,
                  style: TextStyle(
                    fontSize: 9,
                    height: 1.1,
                    fontWeight: selected ? FontWeight.w900 : FontWeight.w600,
                    color: selected ? qorzOrange : const Color(0xFF77716B),
                  ),
                ),
              ],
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
    await showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      backgroundColor: Colors.transparent,
      builder: (sheetContext) => StatefulBuilder(
        builder: (context, setSheetState) => DraggableScrollableSheet(
          initialChildSize: .82, maxChildSize: .95, minChildSize: .55,
          builder: (context, controller) => Container(
            decoration: const BoxDecoration(color: Colors.white, borderRadius: BorderRadius.vertical(top: Radius.circular(26))),
            child: ListView(controller: controller, padding: const EdgeInsets.fromLTRB(20, 22, 20, 28), children: [
              const QorzSectionHeader(title: 'QORZ Support', subtitle: 'We are here to help with your ride.'),
              const SizedBox(height: 18),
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

  Widget _supportAction(IconData icon, String title, String subtitle, VoidCallback onTap, {bool danger = false}) => Container(
    margin: const EdgeInsets.only(bottom: 8),
    decoration: BoxDecoration(
      color: danger ? const Color(0xFFFFF7F6) : const Color(0xFFFFFCF8),
      borderRadius: BorderRadius.circular(16),
      border: Border.all(color: danger ? const Color(0xFFF2D5D2) : QorzDesign.border),
    ),
    child: ListTile(
      contentPadding: const EdgeInsets.symmetric(horizontal: 14, vertical: 4),
      leading: CircleAvatar(
        radius: 21,
        backgroundColor: danger ? const Color(0xFFFFEEEE) : const Color(0xFFFFE8D4),
        child: Icon(icon, color: danger ? qorzRed : qorzOrange),
      ),
      title: Text(title, style: const TextStyle(fontWeight: FontWeight.w800, color: qorzInk)),
      subtitle: Text(subtitle, style: const TextStyle(fontSize: 11, color: QorzDesign.muted)),
      trailing: Icon(danger ? Icons.call_rounded : Icons.arrow_forward_ios_rounded, size: 16, color: danger ? qorzRed : qorzOrange),
      onTap: onTap,
    ),
  );

  Future<void> _showProfile() async {
    CustomerProfile? profile;
    String? error;
    try { profile = await data.loadProfile(); }
    catch (e) { error = e.toString().replaceFirst('Exception: ', ''); }
    if (!mounted) return;
    if (profile != null) setState(() { _drawerProfile = profile; profileGender = profile!.gender.toLowerCase(); });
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
              const QorzSectionHeader(title: 'My Profile', subtitle: 'Manage your customer details.'),
              const SizedBox(height: 18),
              if (error != null) Center(child: Padding(
                padding: const EdgeInsets.all(18),
                child: Column(mainAxisSize: MainAxisSize.min, children: [
                  const Icon(Icons.person_off_outlined, size: 40, color: QorzDesign.muted),
                  const SizedBox(height: 10),
                  Text(error, textAlign: TextAlign.center, style: const TextStyle(color: qorzRed)),
                  const SizedBox(height: 12),
                  FilledButton.icon(
                    onPressed: () { Navigator.of(ctx).pop(); _showProfile(); },
                    icon: const Icon(Icons.refresh_rounded),
                    label: const Text('RETRY'),
                  ),
                ]),
              ))
              else if (currentProfile == null) const Center(child: CircularProgressIndicator(color: qorzOrange))
              else ...[
                Center(child: Container(width: 92, height: 92, padding: const EdgeInsets.all(4), decoration: BoxDecoration(shape: BoxShape.circle, color: const Color(0xFFFFF0E2), border: Border.all(color: const Color(0xFFFFD7B7), width: 1.5)), child: ClipOval(
                  child: currentProfile.gender.toLowerCase() == 'male'
                    ? Image.network('https://raw.githubusercontent.com/qorz-india/Qorz/native-android-customer/public/qorz-assets/man_profile_icon.png', fit: BoxFit.contain, errorBuilder: (_, __, ___) => const Icon(Icons.person, size: 52))
                    : currentProfile.gender.toLowerCase() == 'female'
                      ? Image.network('https://raw.githubusercontent.com/qorz-india/Qorz/native-android-customer/public/qorz-assets/woman_profile_icon.png', fit: BoxFit.contain, errorBuilder: (_, __, ___) => const Icon(Icons.person, size: 52))
                      : const Icon(Icons.person, size: 52),
                ))),
                const SizedBox(height: 8),
                Center(child: Text(currentProfile.name.isEmpty ? 'QORZ Customer' : _titleCase(currentProfile.name), style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w800))),
                const SizedBox(height: 16),
                _profileRow('Name', currentProfile.name.isEmpty ? 'Not added' : _titleCase(currentProfile.name), () async {
                  final value = await _profileInput('Edit name', currentProfile.name);
                  if (value == null || value.trim().isEmpty) return;
                  try { final p = await data.updateProfile(name: value.trim(), gender: currentProfile.gender, email: currentProfile.email); refresh(() => profile = p); if (mounted) setState(() { _drawerProfile = p; profileGender = p.gender.toLowerCase(); }); }
                  catch (e) { _notice(e.toString().replaceFirst('Exception: ', ''), error: true); }
                }),
                _profileRow('Gender', currentProfile.gender.isEmpty ? 'Select gender' : _titleCase(currentProfile.gender), () async {
                  final choice = await showModalBottomSheet<String>(context: ctx, builder: (c) => SafeArea(child: Column(mainAxisSize: MainAxisSize.min, children: [
                    ListTile(leading: const Icon(Icons.male), title: const Text('Male'), onTap: () => Navigator.pop(c, 'male')),
                    ListTile(leading: const Icon(Icons.female), title: const Text('Female'), onTap: () => Navigator.pop(c, 'female')),
                  ])));
                  if (choice == null) return;
                  try { final p = await data.updateProfile(name: currentProfile.name, gender: choice, email: currentProfile.email); refresh(() => profile = p); if (mounted) setState(() { _drawerProfile = p; profileGender = p.gender.toLowerCase(); }); }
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
                }, trailing: currentProfile.phoneVerified ? const Text('✓ VERIFIED', style: TextStyle(color: Colors.green, fontWeight: FontWeight.w800)) : const Text('NOT VERIFIED', style: TextStyle(color: qorzRed, fontWeight: FontWeight.w800))),
                _profileRow('Email ID', currentProfile.email ?? 'Not added', () async {
                  final input = await _profileInput('Email address', currentProfile.email ?? '', keyboard: TextInputType.emailAddress);
                  if (input == null) return;
                  final email = input.trim();
                  if (email.isNotEmpty && !RegExp(r'^[^\s@]+@[^\s@]+\.[^\s@]+$').hasMatch(email)) { _notice('Enter a valid email address.', error: true); return; }
                  try { final p = await data.updateProfile(name: currentProfile.name, gender: currentProfile.gender, email: email); refresh(() => profile = p); if (mounted) setState(() => profileGender = p.gender.toLowerCase()); }
                  catch (e) { _notice(e.toString().replaceFirst('Exception: ', ''), error: true); }
                }, actionLabel: (currentProfile.email == null || currentProfile.email!.isEmpty) ? 'ADD' : 'EDIT'),
              ],
            ]),
            );
          },
        ),
      ),
    );
  }

  String _titleCase(String v) => v.trim().split(RegExp(r'\s+')).map((w) => w.isEmpty ? w : w[0].toUpperCase() + w.substring(1).toLowerCase()).join(' ');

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

  Widget _profileRow(String label, String value, VoidCallback edit, {Widget? trailing, String actionLabel = 'EDIT'}) => Container(
    margin: const EdgeInsets.only(bottom: 9),
    padding: const EdgeInsets.fromLTRB(14, 11, 8, 8),
    decoration: BoxDecoration(
      color: const Color(0xFFFFFCF8),
      borderRadius: BorderRadius.circular(15),
      border: Border.all(color: QorzDesign.border),
    ),
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(label, style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w700, color: QorzDesign.muted)),
        const SizedBox(height: 3),
        Row(
          crossAxisAlignment: CrossAxisAlignment.center,
          children: [
            Expanded(
              child: Text(
                value,
                maxLines: 2,
                overflow: TextOverflow.ellipsis,
                style: const TextStyle(fontSize: 14, height: 1.3, fontWeight: FontWeight.w800, color: qorzInk),
              ),
            ),
            if (trailing != null) trailing,
            TextButton(
              onPressed: edit,
              style: TextButton.styleFrom(minimumSize: const Size(48, 40), padding: const EdgeInsets.symmetric(horizontal: 10)),
              child: Text(actionLabel, style: const TextStyle(color: qorzOrange, fontWeight: FontWeight.w900)),
            ),
          ],
        ),
      ],
    ),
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
    await showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      backgroundColor: Colors.transparent,
      builder: (sheetContext) => DraggableScrollableSheet(
        initialChildSize: .62, minChildSize: .4, maxChildSize: .9,
        builder: (context, controller) => Container(
          decoration: const BoxDecoration(color: Colors.white, borderRadius: BorderRadius.vertical(top: Radius.circular(26))),
          child: ListView(controller: controller, padding: const EdgeInsets.fromLTRB(22, 22, 22, 30), children: [
            const QorzSectionHeader(title: 'Notifications', subtitle: 'Your latest ride updates.'),
            const SizedBox(height: 18),
            if (tripsError != null)
              Padding(
                padding: const EdgeInsets.symmetric(vertical: 18, horizontal: 4),
                child: QorzFeedbackPanel(
                  title: 'Notifications could not be loaded',
                  message: tripsError!,
                  icon: Icons.cloud_off_rounded,
                  isError: true,
                  actionLabel: 'RETRY',
                  onAction: () { Navigator.of(sheetContext).pop(); _showNotifications(); },
                ),
              )
            else if (bookings.isEmpty)
              const Padding(
                padding: EdgeInsets.symmetric(vertical: 18),
                child: QorzFeedbackPanel(
                  title: "You're all caught up",
                  message: 'New booking updates will appear here.',
                  icon: Icons.notifications_none_rounded,
                ),
              )
            else
              ...bookings.map((b) => Container(
                margin: const EdgeInsets.only(bottom: 8),
                decoration: BoxDecoration(
                  color: const Color(0xFFFFFCF8),
                  borderRadius: BorderRadius.circular(18),
                  border: Border.all(color: QorzDesign.border),
                ),
                child: ListTile(
                contentPadding: const EdgeInsets.symmetric(horizontal: 12, vertical: 5),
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
              ))),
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
    final status = booking.status.toLowerCase();
    if (booking.details['booking_mode'] == 'advance' && ['requested', 'searching'].contains(status)) {
      return 'ADVANCE • ARRANGING HERO';
    }
    switch (status) {
      case 'accepted':
      case 'assigned':
      case 'driver_assigned':
        return 'Hero is on the way';
      case 'driver_arrived':
      case 'arrived':
        return 'Hero has arrived';
      case 'trip_started':
      case 'in_progress':
        return 'On Trip';
      case 'trip_completed':
      case 'completed':
        return 'Trip Complete';
      default:
        return _bookingStatus(booking.status);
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
            const QorzSectionHeader(title: 'My Bookings', subtitle: 'Select a booking to view its details.'),
            const SizedBox(height: 18),
            if (tripsBusy)
              const QorzFeedbackPanel(
                title: 'Loading your bookings',
                message: 'Please wait while we retrieve your latest QORZ trips.',
                loading: true,
              )
            else if (tripsError != null)
              QorzFeedbackPanel(
                title: 'Bookings could not be loaded',
                message: tripsError!,
                icon: Icons.cloud_off_rounded,
                isError: true,
                actionLabel: 'RETRY',
                onAction: () { Navigator.of(sheetContext).pop(); _showTrips(); },
              )
            else if (bookings.isEmpty)
              const QorzFeedbackPanel(
                title: 'No bookings yet',
                message: 'Your QORZ bookings will appear here.',
                icon: Icons.route_outlined,
              )
            else ...bookings.map((b) => Card(
              elevation: 0, color: const Color(0xFFFFFCF7), margin: const EdgeInsets.only(bottom: 12),
              shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(20), side: const BorderSide(color: QorzDesign.border)),
              child: ListTile(
                leading: Stack(clipBehavior: Clip.none, children: [
                  const CircleAvatar(radius: 23, backgroundColor: Color(0xFFFFE8D4), child: Icon(Icons.route_rounded, color: qorzOrange)),
                  if ((_chatUnreadCounts[b.id] ?? 0) > 0) Positioned(right: -4, top: -4, child: Container(
                    constraints: const BoxConstraints(minWidth: 18, minHeight: 18),
                    padding: const EdgeInsets.symmetric(horizontal: 4, vertical: 1),
                    decoration: const BoxDecoration(color: qorzRed, shape: BoxShape.circle),
                    child: Text((_chatUnreadCounts[b.id] ?? 0) > 99 ? '99+' : '${_chatUnreadCounts[b.id]}', textAlign: TextAlign.center, style: const TextStyle(color: Colors.white, fontSize: 9, fontWeight: FontWeight.w900)),
                  )),
                ]),
                title: Text(b.code.isEmpty ? 'QORZ Booking' : b.code, style: const TextStyle(fontWeight: FontWeight.w800, color: qorzInk)),
                subtitle: Padding(padding: const EdgeInsets.only(top: 5), child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Text(b.pickup, maxLines: 1, overflow: TextOverflow.ellipsis),
                  Text('↓  ' + b.dropoff, maxLines: 1, overflow: TextOverflow.ellipsis),
                  const SizedBox(height: 4),
                  Text(_dateTime(b.createdAt), style: const TextStyle(fontSize: 10)),
                ])),
                trailing: QorzStatusPill(label: _bookingDisplayStatus(b), color: b.isCancelled ? QorzDesign.red : b.isCompleted ? QorzDesign.success : QorzDesign.orange),
                onTap: () { Navigator.of(sheetContext).pop(); _showBookingDetails(b); },
              ),
            )),
          ]),
        ),
      ),
    );
  }

  Future<void> _showBookingDetails(CustomerBooking b) async {
    final d = b.details;
    final cancelled = b.isCancelled;
    final completed = b.isCompleted;
    final distance = d['actual_travelled_km'] ?? d['distance_km'];
    final duration = d['travel_duration_minutes'];
    await showDialog<void>(
      context: context,
      builder: (dialogContext) => Dialog(
        backgroundColor: Colors.white,
        insetPadding: EdgeInsets.zero,
        shape: const RoundedRectangleBorder(borderRadius: BorderRadius.zero),
        child: SizedBox(
          width: MediaQuery.of(dialogContext).size.width,
          height: MediaQuery.of(dialogContext).size.height,
          child: SafeArea(child: SingleChildScrollView(
            padding: const EdgeInsets.fromLTRB(22, 22, 22, 24),
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Row(children: [
                const Expanded(child: QorzSectionHeader(title: 'Booking Details', subtitle: 'Your ride information.')),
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
                _bookingDetailRow('Fare', 'INR ' + (b.billAmount > 0 ? b.billAmount : b.estimatedFare).toStringAsFixed(2)),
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
          )),
        ),
      ),
    );
  }

  Widget _bookingDetailRow(String label, String value) => Padding(
    padding: const EdgeInsets.symmetric(vertical: 7),
    child: LayoutBuilder(builder: (context, constraints) {
      final compact = constraints.maxWidth < 340;
      final labelStyle = const TextStyle(color: QorzDesign.muted, fontSize: 12);
      final valueStyle = const TextStyle(color: qorzInk, fontSize: 12, fontWeight: FontWeight.w700, height: 1.35);
      if (compact) {
        return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text(label, style: labelStyle),
          const SizedBox(height: 3),
          Text(value, style: valueStyle),
        ]);
      }
      return Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Expanded(flex: 5, child: Text(label, style: labelStyle)),
        const SizedBox(width: 10),
        Expanded(flex: 6, child: Text(value, textAlign: TextAlign.right, style: valueStyle)),
      ]);
    }),
  );

  Future<void> _downloadReceipt(CustomerBooking b) async {
    try {
      final d = b.details;
      final pdf = pw.Document();
      final fare = b.billAmount > 0 ? b.billAmount : b.estimatedFare;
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


  void _selectBookingService(String label) {
        if (service != label) {
          HapticFeedback.selectionClick();
          _pickupFocus.unfocus();
          _dropFocus.unfocus();
          _pickupSearchTimer?.cancel();
          _dropSearchTimer?.cancel();
          setState(() {
            service = label;
            // Pickup, drop and route are shared by all booking services.
            _pickupFocused = false; _dropFocused = false;
            if (label != 'Cab') rentalPackage = false;
          });
        }
      
  }

  Future<void> _showCategories() async {
    final selected = await showModalBottomSheet<String>(
      context: context,
      backgroundColor: Colors.transparent,
      builder: (ctx) => Container(
        padding: const EdgeInsets.fromLTRB(20, 20, 20, 28),
        decoration: const BoxDecoration(color: Colors.white, borderRadius: BorderRadius.vertical(top: Radius.circular(26))),
        child: SafeArea(child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
          const QorzSectionHeader(title: 'Categories', subtitle: 'Choose the service you need.'),
          const SizedBox(height: 16),
          ...< (String, String, IconData, bool)>[
            ('Book Cab', 'Cab', Icons.local_taxi_rounded, true),
            ('Book Driver', 'Driver', Icons.person_pin_circle_rounded, true),
            ('Seat Sharing', 'Seat Sharing', Icons.event_seat_rounded, true),
            ('Parcel', 'Parcel', Icons.inventory_2_outlined, false),
            ('Goods Vehicle', 'Goods Vehicle', Icons.local_shipping_outlined, false),
            ('Tourist Vehicle', 'Tourist Vehicle', Icons.airport_shuttle_outlined, false),
            ('Hotels', 'Hotels', Icons.hotel_outlined, false),
          ].map((item) => ListTile(
            leading: CircleAvatar(
              backgroundColor: item.$4 ? const Color(0xFFFFE8D4) : const Color(0xFFF3F0EC),
              child: Icon(item.$3, color: item.$4 ? qorzOrange : QorzDesign.muted),
            ),
            title: Text(item.$1, style: TextStyle(fontWeight: FontWeight.w700, color: item.$4 ? qorzInk : QorzDesign.muted)),
            trailing: item.$4 ? const Icon(Icons.chevron_right_rounded, color: QorzDesign.orange) : const QorzStatusPill(label: 'COMING SOON', color: QorzDesign.muted),
            onTap: () => Navigator.of(ctx).pop(item.$2),
          )),
        ])),
      ),
    );
    if (!mounted || selected == null) return;
    if (selected == 'Cab' || selected == 'Driver' || selected == 'Seat Sharing') {
      _selectBookingService(selected);
    } else {
      _notice('$selected — Coming Soon');
    }
  }

  Widget _serviceChoice(String label, IconData icon) {
    final active = label == 'Cab' ? service == 'Cab' : service == label;
    return Expanded(child: InkWell(
      borderRadius: BorderRadius.circular(16),
      onTap: () => _selectBookingService(label),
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

  Widget _bookingProgressSteps() {
    final step = selectedPickup == null || selectedDrop == null ? 0 : (routeKm == null ? 1 : 2);
    const labels = ['LOCATIONS', 'RIDE OPTIONS', 'REVIEW & BOOK'];
    return Row(children: List.generate(labels.length, (index) {
      final active = index <= step;
      return Expanded(child: Padding(
        padding: EdgeInsets.only(right: index == labels.length - 1 ? 0 : 7),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Row(children: [
            AnimatedContainer(duration: const Duration(milliseconds: 180), width: 22, height: 22,
              decoration: BoxDecoration(shape: BoxShape.circle, color: active ? qorzOrange : const Color(0xFFF1E8DF)),
              child: Center(child: Text('${index + 1}', style: TextStyle(color: active ? Colors.white : QorzDesign.muted, fontSize: 10, fontWeight: FontWeight.w900)))),
            if (index < labels.length - 1) Expanded(child: Container(height: 2, margin: const EdgeInsets.only(left: 5), color: index < step ? qorzOrange : const Color(0xFFECE2D7))),
          ]),
          const SizedBox(height: 5),
          Text(labels[index], maxLines: 1, overflow: TextOverflow.ellipsis,
            style: TextStyle(fontSize: 8, letterSpacing: .35, fontWeight: FontWeight.w900, color: active ? qorzOrange : QorzDesign.muted)),
        ]),
      ));
    }));
  }

  String _locationSuggestionMeta(Map<String, dynamic> place, bool isPickup) {
    final rawType = (place['landmark_type'] ?? '').toString().toLowerCase().replaceAll('_', ' ').trim();
    final isApartment = ['apartment', 'apartments', 'residential', 'building', 'house', 'dormitory']
        .any((value) => rawType.contains(value));
    final isNamedLandmark = rawType.isNotEmpty &&
        !['street', 'road', 'locality', 'suburb', 'neighbourhood', 'place'].contains(rawType);
    final parts = <String>[
      if (place['_same_city'] == true) 'Same city',
      if (isApartment) 'Apartment / building'
      else if (isNamedLandmark) 'Nearby landmark'
      else 'Nearby address',
      if ((place['suburb'] ?? '').toString().trim().isNotEmpty) place['suburb'].toString().trim(),
      if (place['_km'] is num)
        '${(place['_km'] as num).toStringAsFixed(1)} km from ${isPickup ? 'your location' : 'pickup'}',
    ];
    return parts.join(' · ');
  }

  Widget _locationField(String label, IconData icon, TextEditingController controller, bool isPickup) {
    final suggestions = isPickup ? pickupSuggestions : dropSuggestions;
    final focusNode = isPickup ? _pickupFocus : _dropFocus;
    final focused = isPickup ? _pickupFocused : _dropFocused;
    final showInitialActions = focused && controller.text.trim().isEmpty;
    return TextFieldTapRegion(
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
      TextField(
        controller: controller,
        focusNode: focusNode,
        textInputAction: TextInputAction.next,
        // TextFieldTapRegion wraps the field and its suggestion/action lists, so
        // only a true outside tap dismisses focus; internal taps and drags remain safe.
        onTapOutside: (_) => focusNode.unfocus(),
        onTap: () => setState(() {
          if (isPickup) _pickupFocused = true;
          else _dropFocused = true;
        }),
        onChanged: (value) {
          if (isPickup) _stopCurrentLocationRefresh();
          setState(() {
            if (isPickup) {
              selectedPickup = null; _pickupSearchTimer?.cancel(); dropSuggestions = [];
              if (value.trim().length < 2) { pickupSuggestions = []; pickupSearchBusy = false; _pickupSearchRequestId++; }
              else _pickupSearchTimer = Timer(const Duration(milliseconds: 180), () => _searchPlaces(value, true));
            } else {
              selectedDrop = null; _dropSearchTimer?.cancel();
              if (value.trim().length < 2) { dropSuggestions = []; dropSearchBusy = false; _dropSearchRequestId++; }
              else _dropSearchTimer = Timer(const Duration(milliseconds: 180), () => _searchPlaces(value, false));
            }
            routeKm = null;
            routeMinutes = null;
            routeLoading = false;
            routePoints = [];
            _routeError = null;
          });
        },
        decoration: InputDecoration(
          labelText: label,
          prefixIcon: Icon(icon, color: qorzOrange, size: 20),
          suffixIcon: (isPickup ? pickupSearchBusy : dropSearchBusy)
              ? const Padding(padding: EdgeInsets.all(14), child: SizedBox(width: 16, height: 16, child: CircularProgressIndicator(strokeWidth: 2, color: qorzOrange)))
              : IconButton(
                  tooltip: 'Choose location on map',
                  onPressed: () => _chooseMapPin(isPickup),
                  icon: const Icon(Icons.map_outlined, color: qorzOrange, size: 20),
                ),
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
                  if (isPickup) _stopCurrentLocationRefresh();
                  final chosen = {...place, 'label': label}; controller.text = label;
                  setState(() {
                    if (isPickup) { selectedPickup = chosen; pickupSuggestions = []; dropSuggestions = []; }
                    else { selectedDrop = chosen; dropSuggestions = []; }
                    routeKm = null; routeMinutes = null; routePoints = [];
                  });
                  focusNode.unfocus();
                  if (isPickup && selectedDrop == null && destination.text.trim().length >= 2) {
                    _searchPlaces(destination.text, false, force: true);
                  }
                  _calculateRoadRoute();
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
      if (focused && suggestions.isNotEmpty) Container(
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
              subtitle: Text(
                _locationSuggestionMeta(place, isPickup),
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: const TextStyle(fontSize: 10, color: Color(0xFF786F66)),
              ),
              onTap: () {
                if (isPickup) _stopCurrentLocationRefresh();
                controller.text = place['label'] as String;
                setState(() {
                  if (isPickup) { selectedPickup = place; pickupSuggestions = []; dropSuggestions = []; }
                  else { selectedDrop = place; dropSuggestions = []; }
                });
                focusNode.unfocus();
                if (isPickup && selectedDrop == null && destination.text.trim().length >= 2) {
                  _searchPlaces(destination.text, false, force: true);
                }
                _calculateRoadRoute();
              },
            );
          },
        ),
      ),
      ]),
    );
  }

  String _normaliseLocationText(String value) => value.toLowerCase()
      .replaceAll('&', ' and ')
      .replaceAll(RegExp(r'[^a-z0-9 ]'), ' ')
      .replaceAll(RegExp(r'\s+'), ' ')
      .trim();

  String _locationCityKey(String value) {
    final city = _normaliseLocationText(value);
    if (city.contains('bengaluru') || city.contains('bangalore')) return 'bengaluru';
    if (city.contains('mysuru') || city.contains('mysore')) return 'mysuru';
    if (city.contains('mangaluru') || city.contains('mangalore')) return 'mangaluru';
    if (city.contains('thiruvananthapuram') || city.contains('trivandrum')) return 'thiruvananthapuram';
    if (city.contains('kochi') || city.contains('cochin')) return 'kochi';
    if (city.contains('gurugram') || city.contains('gurgaon')) return 'gurugram';
    if (city.contains('prayagraj') || city.contains('allahabad')) return 'prayagraj';
    if (city.contains('kolkata') || city.contains('calcutta')) return 'kolkata';
    if (city.contains('mumbai') || city.contains('bombay')) return 'mumbai';
    if (city.contains('chennai') || city.contains('madras')) return 'chennai';
    if (city.contains('vadodara') || city.contains('baroda')) return 'vadodara';
    if (city.contains('varanasi') || city.contains('banaras')) return 'varanasi';
    return city;
  }

  int _locationEditDistance(String a, String b) {
    if (a == b) return 0;
    if (a.isEmpty) return b.length;
    if (b.isEmpty) return a.length;
    var previous = List<int>.generate(b.length + 1, (i) => i);
    for (var i = 1; i <= a.length; i++) {
      final current = List<int>.filled(b.length + 1, 0)..[0] = i;
      for (var j = 1; j <= b.length; j++) {
        final cost = a.codeUnitAt(i - 1) == b.codeUnitAt(j - 1) ? 0 : 1;
        current[j] = math.min(
          math.min(current[j - 1] + 1, previous[j] + 1),
          previous[j - 1] + cost,
        ).toInt();
      }
      previous = current;
    }
    return previous[b.length];
  }

  int _locationTextScore(String query, Iterable<String> fields) {
    final terms = _normaliseLocationText(query).split(' ').where((v) => v.isNotEmpty).toList();
    final words = fields.expand((v) => _normaliseLocationText(v).split(' '))
        .where((v) => v.length >= 2).toSet().toList();
    if (terms.isEmpty || words.isEmpty) return 999;
    var score = 0;
    for (final term in terms) {
      var best = 999;
      for (final word in words) {
        if (word == term) { best = 0; break; }
        if (word.startsWith(term) || term.startsWith(word)) { best = math.min(best, 1).toInt(); continue; }
        final allowed = term.length >= 7 ? 2 : 1;
        if ((word.length - term.length).abs() <= allowed) {
          best = math.min(best, _locationEditDistance(term, word)).toInt();
        }
      }
      if (best > (term.length >= 7 ? 2 : 1)) return 999;
      score += best;
    }
    return score;
  }

  Future<bool> _resolveTypedLocations() async {
    Future<bool> resolve(bool isPickup) async {
      final controller = isPickup ? pickup : destination;
      if ((isPickup ? selectedPickup : selectedDrop) != null) return true;
      final typed = controller.text.trim();
      if (typed.isEmpty) return false;
      await _searchPlaces(typed, isPickup, force: true);
      if (!mounted) return false;
      final options = isPickup ? pickupSuggestions : dropSuggestions;
      if (options.isEmpty) {
        _notice('Could not confidently match "$typed". Choose a nearby suggestion or adjust the spelling.', error: true);
        return false;
      }
      final best = options.first;
      controller.text = (best['label'] ?? typed).toString();
      setState(() {
        if (isPickup) { selectedPickup = best; pickupSuggestions = []; }
        else { selectedDrop = best; dropSuggestions = []; }
      });
      return true;
    }
    // Resolve pickup first so drop suggestions can be ranked in the same city.
    if (!await resolve(true)) return false;
    if (!await resolve(false)) return false;
    return true;
  }

  Future<void> _searchPlaces(String query, bool isPickup, {bool force = false}) async {
    final search = query.trim().toLowerCase();
    if (search.length < 2 || !mounted) return;
    final requestId = isPickup ? ++_pickupSearchRequestId : ++_dropSearchRequestId;
    final anchorKey = isPickup ? 'device' : '${selectedPickup?['lat']},${selectedPickup?['lon']}';
    final cacheKey = '${isPickup ? 'pickup' : 'drop'}:$search:${isPickup ? 'device' : anchorKey}';
    final cached = _locationSearchCache[cacheKey];
    if (cached != null && cached.isNotEmpty) {
      setState(() {
        if (isPickup && (force || _pickupFocus.hasFocus) && pickup.text.trim().toLowerCase() == search) {
          pickupSuggestions = cached;
          pickupSearchBusy = false;
        }
        if (!isPickup && (force || _dropFocus.hasFocus) && destination.text.trim().toLowerCase() == search) {
          dropSuggestions = cached;
          dropSearchBusy = false;
        }
      });
      return;
    }
    bool isCurrent() => mounted &&
        (isPickup ? requestId == _pickupSearchRequestId && (force || _pickupFocus.hasFocus) && pickup.text.trim().toLowerCase() == search
                   : requestId == _dropSearchRequestId && (force || _dropFocus.hasFocus) && destination.text.trim().toLowerCase() == search);
    setState(() {
      if (isPickup) pickupSearchBusy = true;
      else dropSearchBusy = true;
    });
    try {
      // Reuse the last known device position; do not reverse-geocode on every keystroke.
      _cachedSearchPosition ??= await Geolocator.getLastKnownPosition();
      if (!isCurrent()) return;
      final device = _cachedSearchPosition;
      final anchor = isPickup ? null : selectedPickup;
      // Drop suggestions are centred on the selected pickup first, so nearby
      // same-city apartments, layouts and landmarks outrank distant matches.
      final lat = isPickup
          ? device?.latitude
          : (anchor?['lat'] as num?)?.toDouble() ?? device?.latitude;
      final lon = isPickup
          ? device?.longitude
          : (anchor?['lon'] as num?)?.toDouble() ?? device?.longitude;
      // Never pretend the customer is in Bengaluru when GPS is unavailable.
      // Without a real origin, keep Photon relevance order and omit distance labels.
      final origin = lat != null && lon != null ? LatLng(lat, lon) : null;
      final parameters = <String, String>{
        'q': search, 'limit': '25', 'lang': 'en',
        'bbox': '68.0,6.0,98.0,38.0',
        if (lat != null && lon != null) 'lat': '$lat',
        if (lat != null && lon != null) 'lon': '$lon',
      };
      final uri = Uri.https('photon.komoot.io', '/api/', parameters);
      final response = await http.get(uri, headers: {'Accept': 'application/json', 'User-Agent': 'QORZ-Customer-App/1.0'}).timeout(const Duration(seconds: 6));
      if (!isCurrent()) return;
      if (response.statusCode != 200) throw Exception('Location search unavailable');
      final features = (jsonDecode(response.body) as Map<String, dynamic>)['features'] as List<dynamic>? ?? [];
      final places = <Map<String, dynamic>>[];
      final seen = <String>{};
      final distance = const Distance();
      for (final feature in features) {
        if (feature is! Map) continue;
        final p = Map<String, dynamic>.from(feature['properties'] as Map? ?? {});
        final country = (p['country'] ?? '').toString().trim().toLowerCase();
        final code = (p['countrycode'] ?? '').toString().trim().toLowerCase();
        if (code != 'in' && !(code.isEmpty && country == 'india')) continue;
        final coordinates = (feature['geometry'] as Map?)?['coordinates'] as List<dynamic>?;
        if (coordinates == null || coordinates.length < 2 || coordinates[0] is! num || coordinates[1] is! num) continue;
        final name = (p['name'] ?? p['street'] ?? p['locality'] ?? '').toString().trim();
        final street = (p['street'] ?? '').toString().trim();
        final suburb = (p['suburb'] ?? p['neighbourhood'] ?? p['quarter'] ?? '').toString().trim();
        final city = (p['city'] ?? p['district'] ?? p['county'] ?? '').toString().trim();
        final district = (p['district'] ?? p['county'] ?? '').toString().trim();
        final state = (p['state'] ?? '').toString().trim();
        final landmark = (p['osm_value'] ?? p['type'] ?? '').toString().trim();
        final label = [name, street == name ? '' : street, suburb, city, state]
            .where((v) => v.isNotEmpty).toSet().join(', ');
        if (label.isEmpty) continue;
        final matchScore = _locationTextScore(search, [name, street, suburb, city, district, state, landmark]);
        if (matchScore >= 999) continue;
        final point = LatLng((coordinates[1] as num).toDouble(), (coordinates[0] as num).toDouble());
        final km = origin == null ? null : distance.as(LengthUnit.Kilometer, origin, point);
        final key = '${label.toLowerCase()}:${point.latitude.toStringAsFixed(3)}:${point.longitude.toStringAsFixed(3)}';
        if (!seen.add(key)) continue;
        final pickupCityRaw = (anchor?['city'] ?? '').toString().trim();
        final resultCityRaw = city.trim().isNotEmpty ? city : district;
        final pickupCity = _locationCityKey(
          pickupCityRaw.isNotEmpty ? pickupCityRaw : (anchor?['district'] ?? '').toString(),
        );
        final resultCity = _locationCityKey(resultCityRaw);
        final sameCity = !isPickup && pickupCity.isNotEmpty && resultCity.isNotEmpty &&
            (pickupCity == resultCity || pickupCity.contains(resultCity) || resultCity.contains(pickupCity));
        places.add({
          'label': label, 'name': name, 'lat': point.latitude, 'lon': point.longitude,
          'city': city, 'district': district, 'suburb': suburb, 'state': state,
          'landmark_type': landmark, '_match_score': matchScore, '_same_city': sameCity,
          if (km != null) '_km': km,
        });
      }
      // City match is the first priority for a drop; then spelling relevance;
      // then the nearest surrounding result. Pickup uses GPS proximity.
      places.sort((a, b) {
        if (!isPickup) {
          final cityCompare = ((b['_same_city'] == true) ? 1 : 0)
              .compareTo((a['_same_city'] == true) ? 1 : 0);
          if (cityCompare != 0) return cityCompare;
        }
        // Once a candidate is a credible spelling match, proximity wins.
        // This keeps same-city neighbourhoods and nearby landmarks at the top.
        if (origin != null) {
          final nearbyCompare = (a['_km'] as double).compareTo(b['_km'] as double);
          if (nearbyCompare != 0) return nearbyCompare;
        }
        return (a['_match_score'] as int).compareTo(b['_match_score'] as int);
      });
      if (!isCurrent()) return;
      _locationSearchCache[cacheKey] = places;
      if (_locationSearchCache.length > 80) _locationSearchCache.remove(_locationSearchCache.keys.first);
      setState(() { if (isPickup) pickupSuggestions = places; else dropSuggestions = places; });
    } catch (_) {
      if (isCurrent()) {
        setState(() { if (isPickup) pickupSuggestions = []; else dropSuggestions = []; });
      }
    } finally {
      if (mounted && (isPickup ? requestId == _pickupSearchRequestId : requestId == _dropSearchRequestId)) {
        setState(() {
          if (isPickup) pickupSearchBusy = false;
          else dropSearchBusy = false;
        });
      }
    }
  }

  void _scrollToBookingNextStep() {
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!mounted || !_homeScrollController.hasClients) return;
      _homeScrollController.animateTo(_homeScrollController.position.maxScrollExtent,
        duration: const Duration(milliseconds: 380), curve: Curves.easeOutCubic);
    });
  }

  void _swapLocations() {
    HapticFeedback.selectionClick();
    _stopCurrentLocationRefresh();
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
    await showModalBottomSheet<void>(context: context, isScrollControlled: true, backgroundColor: Colors.white, builder: (ctx) => SizedBox(height: MediaQuery.of(ctx).size.height * .78, child: Column(children: [
      Padding(padding: const EdgeInsets.all(14), child: Text('${routeKm?.toStringAsFixed(1)} km • ${routeMinutes?.round()} min', style: const TextStyle(fontWeight: FontWeight.w900, fontSize: 16))),
      Expanded(child: QorzMapView(
        center: LatLng((routePoints.first.latitude + routePoints.last.latitude) / 2, (routePoints.first.longitude + routePoints.last.longitude) / 2),
        zoom: 11.5, route: routePoints,
        markers: [QorzMapMarker(id: 'pickup', position: routePoints.first, color: const Color(0xFF23834A)), QorzMapMarker(id: 'drop', position: routePoints.last, color: qorzRed)],
      )),
      SafeArea(child: TextButton(onPressed: () => Navigator.pop(ctx), child: const Text('CLOSE'))),
    ])));
  }
  Future<void> _calculateRoadRoute() async {
    final from = selectedPickup; final to = selectedDrop;
    if (from == null || to == null) { if (mounted) setState(() { routeKm = null; routeMinutes = null; routePoints = []; routeLoading = false; }); return; }
    if ((from['lat'] as num?) == null || (from['lon'] as num?) == null || (to['lat'] as num?) == null || (to['lon'] as num?) == null) return;
    final requestId = ++_routeRequestId;
    setState(() { routeLoading = true; routeKm = null; routeMinutes = null; routePoints = []; _routeError = null; });
    try {
      final coordinates = '${from['lon']},${from['lat']};${to['lon']},${to['lat']}';
      Future<Map<String, dynamic>> fetchRoute(Uri uri) async {
        final response = await http.get(uri, headers: {'Accept': 'application/json', 'User-Agent': 'QORZ-Customer-App/1.0'}).timeout(const Duration(seconds: 15));
        final body = jsonDecode(response.body) as Map<String, dynamic>;
        if (response.statusCode != 200 || body['code'] != 'Ok') {
          throw Exception('HTTP ${response.statusCode}: ${body['message'] ?? body['code'] ?? 'routing failed'}');
        }
        final routes = body['routes'] as List<dynamic>? ?? [];
        if (routes.isEmpty) throw Exception('No road route found');
        final route = Map<String, dynamic>.from(routes.first as Map);
        if ((route['distance'] as num?) == null || (route['duration'] as num?) == null || (route['distance'] as num) <= 0 || (route['geometry'] as String?)?.isEmpty != false) throw Exception('Invalid road route');
        return route;
      }
      final params = {'overview': 'full', 'geometries': 'polyline', 'steps': 'false'};
      final route = await fetchRoute(Uri.https('router.project-osrm.org', '/route/v1/driving/$coordinates', params));
      if (!mounted || requestId != _routeRequestId || !identical(from, selectedPickup) || !identical(to, selectedDrop)) return;
      final points = _decodeRoute(route['geometry'] as String);
      if (points.length < 2) throw Exception('Road geometry unavailable');
      setState(() {
        routeKm = (route['distance'] as num).toDouble() / 1000;
        routeMinutes = (route['duration'] as num).toDouble() / 60;
        routePoints = points;
        _routeError = null;
        if (service == 'Cab') {
          driverTripArea = _isCityTrip(from, to) ? 'city' : 'outstation';
          }
      });
      _scrollToBookingNextStep();
    } catch (e) {
      if (mounted && requestId == _routeRequestId) { setState(() => _routeError = e.toString().replaceFirst('Exception: ', '')); _notice('Road route unavailable. Tap BOOK NOW to retry. $_routeError', error: true); }
    } finally {
      if (mounted && requestId == _routeRequestId) setState(() => routeLoading = false);
    }
  }}
