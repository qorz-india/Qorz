import 'package:flutter_secure_storage/flutter_secure_storage.dart';

import 'customer_data_service.dart';

class CustomerStartupCache {
  static Future<void>? _pending;
  static List<CustomerBooking>? _bookings;
  static List<Map<String, dynamic>>? _savedLocations;

  static Future<void> preload() => _pending ??= _load();

  static Future<void> _load() async {
    try {
      const storage = FlutterSecureStorage();
      final userId = await storage.read(key: 'customer_user_id');
      if (userId == null || userId.isEmpty) return;
      final service = CustomerDataService();
      await Future.wait([
        service.loadMyBookings().then((rows) { _bookings = rows; }).catchError((_) {}),
        service.loadSavedLocations().then((rows) { _savedLocations = rows; }).catchError((_) {}),
      ]);
    } catch (_) {
      // The regular Home first-load path remains available if secure storage is unavailable.
    }
  }

  static Future<List<CustomerBooking>?> takeBookings() async {
    final pending = _pending;
    if (pending != null) await pending;
    final value = _bookings;
    _bookings = null;
    return value;
  }

  static Future<List<Map<String, dynamic>>?> takeSavedLocations() async {
    final pending = _pending;
    if (pending != null) await pending;
    final value = _savedLocations;
    _savedLocations = null;
    return value;
  }
}
