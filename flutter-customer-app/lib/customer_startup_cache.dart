import 'package:flutter_secure_storage/flutter_secure_storage.dart';

import 'customer_data_service.dart';

class CustomerStartupCache {
  static Future<void>? _bookingsPending;
  static Future<void>? _savedLocationsPending;
  static List<CustomerBooking>? _bookings;
  static List<Map<String, dynamic>>? _savedLocations;

  static Future<void> preload() async {
    // Keep independent startup reads independent: a slow optional saved-location
    // request must not hold up the booking list (or vice versa).
    _bookingsPending ??= _loadBookings();
    _savedLocationsPending ??= _loadSavedLocations();
    await Future.wait([_bookingsPending!, _savedLocationsPending!]);
  }

  static Future<void> _loadBookings() async {
    try {
      const storage = FlutterSecureStorage();
      final userId = await storage.read(key: 'customer_user_id');
      if (userId == null || userId.isEmpty) return;
      _bookings = await CustomerDataService().loadMyBookings();
    } catch (_) {
      // The regular Home first-load path remains available if preload fails.
    }
  }

  static Future<void> _loadSavedLocations() async {
    try {
      const storage = FlutterSecureStorage();
      final userId = await storage.read(key: 'customer_user_id');
      if (userId == null || userId.isEmpty) return;
      _savedLocations = await CustomerDataService().loadSavedLocations();
    } catch (_) {
      // Saved locations are optional; booking remains available without them.
    }
  }

  static Future<List<CustomerBooking>?> takeBookings() async {
    final pending = _bookingsPending;
    if (pending != null) await pending;
    final value = _bookings;
    _bookings = null;
    return value;
  }

  static Future<List<Map<String, dynamic>>?> takeSavedLocations() async {
    final pending = _savedLocationsPending;
    if (pending != null) await pending;
    final value = _savedLocations;
    _savedLocations = null;
    return value;
  }
}
