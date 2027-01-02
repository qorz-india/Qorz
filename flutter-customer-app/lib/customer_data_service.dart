import 'dart:convert';
import 'dart:async';
import 'dart:io';
import 'dart:math';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:http/http.dart' as http;

final http.Client _qorzHttp = http.Client();

class CustomerBooking {
  const CustomerBooking({
    required this.id, required this.code, required this.pickup, required this.dropoff,
    required this.status, required this.createdAt, required this.scheduledAt,
    required this.estimatedFare, required this.paymentAmount, required this.paymentStatus,
    required this.paymentMethod, required this.details, this.assignedDriverId,
    this.finalFare = 0, this.distanceKm = 0, this.pickupLat, this.pickupLng, this.dropLat, this.dropLng,
  });
  final String id, code, pickup, dropoff, status;
  final DateTime? createdAt, scheduledAt;
  final double estimatedFare, paymentAmount;
  final String? paymentStatus, paymentMethod, assignedDriverId;
  final double finalFare, distanceKm;
  final double? pickupLat, pickupLng, dropLat, dropLng;
  double get billAmount => finalFare > 0 ? finalFare : paymentAmount;
  final Map<String, dynamic> details;
  factory CustomerBooking.fromJson(Map<String, dynamic> j) {
    DateTime? date(dynamic value) => value == null ? null : DateTime.tryParse(value.toString())?.toLocal();
    double number(dynamic value) => value is num ? value.toDouble() : double.tryParse(value?.toString() ?? '') ?? 0;
    return CustomerBooking(
      id: j['id']?.toString() ?? '', code: j['booking_code']?.toString() ?? '',
      pickup: j['pickup']?.toString() ?? '', dropoff: j['dropoff']?.toString() ?? '',
      status: j['status']?.toString() ?? 'requested', createdAt: date(j['created_at']),
      scheduledAt: date(j['scheduled_at']), estimatedFare: number(j['estimated_fare']),
      paymentAmount: number(j['payment_amount']), paymentStatus: j['payment_status']?.toString(),
      paymentMethod: j['payment_method']?.toString(),
      assignedDriverId: j['assigned_driver_id']?.toString(),
      finalFare: number(j['final_fare']), distanceKm: number(j['distance_km']),
      pickupLat: j['pickup_lat'] == null ? null : number(j['pickup_lat']),
      pickupLng: j['pickup_lng'] == null ? null : number(j['pickup_lng']),
      dropLat: j['drop_lat'] == null ? null : number(j['drop_lat']),
      dropLng: j['drop_lng'] == null ? null : number(j['drop_lng']),
      details: j['booking_details'] is Map ? Map<String, dynamic>.from(j['booking_details'] as Map) : <String, dynamic>{},
    );
  }
  bool get isCancelled => status.toLowerCase() == 'cancelled';
  bool get isCompleted => status.toLowerCase() == 'completed';
}

class CustomerProfile {
  const CustomerProfile({required this.id, required this.name, required this.gender, required this.dateOfBirth, required this.phone, required this.phoneVerified, required this.email});
  final String id, name, gender, phone;
  final bool phoneVerified;
  final String? dateOfBirth, email;
  factory CustomerProfile.fromJson(Map<String, dynamic> j) => CustomerProfile(
    id: j['id']?.toString() ?? '', name: j['full_name']?.toString() ?? '',
    gender: j['gender']?.toString() ?? '', dateOfBirth: j['date_of_birth']?.toString(),
    phone: j['phone']?.toString() ?? '', phoneVerified: j['phone_verified'] == true,
    email: j['email']?.toString(),
  );
}

class CustomerDataService {
  static const _url = 'https://wuoxlqhjguyvbehfhlot.supabase.co';
  static const _key = 'sb_publishable_Is-BYJsAwfGxafN_tt4vLQ_MjNRX7d-';
  static const _storage = FlutterSecureStorage();

  static Future<String?>? _refreshing;

  /// Booking-scoped Supabase Realtime; REST refresh remains the fallback.
  Future<BookingRealtimeWatch> watchBooking(String bookingId, void Function() onChange) async {
    final token = await _validAccessToken();
    final socket = await WebSocket.connect('wss://wuoxlqhjguyvbehfhlot.supabase.co/realtime/v1/websocket?apikey=$_key&vsn=1.0.0').timeout(const Duration(seconds: 8));
    return BookingRealtimeWatch(socket, bookingId, token, onChange);
  }

  int? _jwtExpiry(String token) {
    try {
      final parts = token.split('.');
      if (parts.length != 3) return null;
      final payload = utf8.decode(base64Url.decode(base64Url.normalize(parts[1])));
      final data = jsonDecode(payload) as Map<String, dynamic>;
      return (data['exp'] as num?)?.toInt();
    } catch (_) {
      return null;
    }
  }

  Future<String?> _refreshAccessToken() async {
    final refreshToken = await _storage.read(key: 'customer_refresh_token');
    if (refreshToken == null || refreshToken.isEmpty) return null;
    try {
      final response = await _qorzHttp.post(
        Uri.parse('$_url/auth/v1/token?grant_type=refresh_token'),
        headers: {'apikey': _key, 'Content-Type': 'application/json'},
        body: jsonEncode({'refresh_token': refreshToken}),
      ).timeout(const Duration(seconds: 20));
      if (response.statusCode >= 500 || response.statusCode == 429) {
        throw Exception('Unable to refresh your session right now. Please try again.');
      }
      if (response.statusCode < 200 || response.statusCode >= 300) return null;
      final result = jsonDecode(response.body) as Map<String, dynamic>;
      final access = result['access_token']?.toString();
      final refresh = result['refresh_token']?.toString();
      if (access == null || access.isEmpty) return null;
      await _storage.write(key: 'customer_access_token', value: access);
      if (refresh != null && refresh.isNotEmpty) {
        await _storage.write(key: 'customer_refresh_token', value: refresh);
      }
      return access;
    } on FormatException {
      throw Exception('Unable to refresh your session right now. Please try again.');
    }
  }

  Future<String> _validAccessToken() async {
    var token = await _storage.read(key: 'customer_access_token');
    if (token == null || token.isEmpty) {
      throw Exception('Login session expired. Please log in again.');
    }
    final expiry = _jwtExpiry(token);
    final now = DateTime.now().millisecondsSinceEpoch ~/ 1000;
    if (expiry != null && expiry > now + 60) return token;

    final pending = _refreshing ??= _refreshAccessToken();
    String? refreshed;
    try {
      refreshed = await pending;
    } finally {
      if (identical(_refreshing, pending)) _refreshing = null;
    }
    if (refreshed == null) {
      await _storage.delete(key: 'customer_access_token');
      await _storage.delete(key: 'customer_refresh_token');
      throw Exception('Your login session has expired. Please log in again.');
    }
    token = refreshed;
    return token;
  }

  Future<Map<String, String>> _headers() async {
    final token = await _validAccessToken();
    return {'apikey': _key, 'Authorization': 'Bearer $token', 'Content-Type': 'application/json', 'Accept': 'application/json'};
  }

  Future<CustomerProfile> loadProfile() async {
    final uid = await _storage.read(key: 'customer_user_id');
    if (uid == null || uid.isEmpty) throw Exception('Customer account ID is missing. Please log in again.');
    final uri = Uri.parse('$_url/rest/v1/customers').replace(queryParameters: {
      'select': 'id,full_name,gender,date_of_birth,phone,phone_verified,email', 'id': 'eq.$uid', 'limit': '1',
    });
    final response = await _qorzHttp.get(uri, headers: await _headers()).timeout(const Duration(seconds: 20));
    if (response.statusCode < 200 || response.statusCode >= 300) throw Exception(_error(response));
    final rows = jsonDecode(response.body) as List<dynamic>;
    if (rows.isEmpty) throw Exception('Customer profile was not found.');
    return CustomerProfile.fromJson(Map<String, dynamic>.from(rows.first as Map));
  }

  Future<CustomerProfile> ensureCustomerProfile() async {
    try {
      return await loadProfile();
    } catch (error) {
      if (!error.toString().contains('Customer profile was not found')) rethrow;
    }
    final uid = await _storage.read(key: 'customer_user_id');
    if (uid == null || uid.isEmpty) throw Exception('Customer account ID is missing. Please log in again.');
    final phone = await _storage.read(key: 'customer_phone') ?? '';
    final response = await _qorzHttp.post(
      Uri.parse('$_url/rest/v1/customers?on_conflict=id&select=id,full_name,gender,date_of_birth,phone,phone_verified,email'),
      headers: {...await _headers(), 'Prefer': 'resolution=merge-duplicates,return=representation'},
      body: jsonEncode({'id': uid, 'full_name': '', 'phone': phone.isEmpty ? null : '+91$phone', 'phone_verified': true}),
    ).timeout(const Duration(seconds: 20));
    if (response.statusCode < 200 || response.statusCode >= 300) throw Exception(_error(response));
    final rows = jsonDecode(response.body) as List<dynamic>;
    if (rows.isEmpty) throw Exception('Customer profile could not be created.');
    return CustomerProfile.fromJson(Map<String, dynamic>.from(rows.first as Map));
  }

  Future<CustomerProfile> saveProfile({
    required String name, required String gender, required String dateOfBirth, required String? email,
  }) async {
    if (name.trim().isEmpty) throw Exception('Enter your name.');
    if (!['male', 'female', 'prefer_not_to_say'].contains(gender)) throw Exception('Select your gender.');
    if (dateOfBirth.trim().isEmpty) throw Exception('Select your date of birth.');
    final uid = await _storage.read(key: 'customer_user_id');
    if (uid == null || uid.isEmpty) throw Exception('Customer account ID is missing. Please log in again.');
    final response = await _qorzHttp.post(
      Uri.parse('$_url/rest/v1/customers?on_conflict=id&select=id,full_name,gender,date_of_birth,phone,phone_verified,email'),
      headers: {...await _headers(), 'Prefer': 'resolution=merge-duplicates,return=representation'},
      body: jsonEncode({
        'id': uid, 'full_name': name.trim(), 'gender': gender,
        'date_of_birth': dateOfBirth,
        'email': email == null || email.trim().isEmpty ? null : email.trim(),
      }),
    ).timeout(const Duration(seconds: 20));
    if (response.statusCode < 200 || response.statusCode >= 300) throw Exception(_error(response));
    final rows = jsonDecode(response.body) as List<dynamic>;
    if (rows.isEmpty) throw Exception('Profile details were not saved.');
    return CustomerProfile.fromJson(Map<String, dynamic>.from(rows.first as Map));
  }

  Future<CustomerProfile> updateProfile({required String name, required String gender, required String? email, String? dateOfBirth}) async {
    if (name.trim().isEmpty) throw Exception('Name is required.');
    if (!['male', 'female', 'prefer_not_to_say'].contains(gender.toLowerCase())) throw Exception('Please select a valid gender.');
    final uid = await _storage.read(key: 'customer_user_id');
    if (uid == null || uid.isEmpty) throw Exception('Customer account ID is missing. Please log in again.');
    final uri = Uri.parse('$_url/rest/v1/customers').replace(queryParameters: {
      'id': 'eq.$uid', 'select': 'id,full_name,gender,date_of_birth,phone,phone_verified,email',
    });
    final response = await _qorzHttp.patch(uri,
      headers: {...await _headers(), 'Prefer': 'return=representation'},
      body: jsonEncode({'full_name': name.trim(), 'gender': gender.toLowerCase(), 'email': (email == null || email.trim().isEmpty) ? null : email.trim(), if (dateOfBirth != null) 'date_of_birth': dateOfBirth}),
    ).timeout(const Duration(seconds: 20));
    if (response.statusCode < 200 || response.statusCode >= 300) throw Exception(_error(response));
    final rows = jsonDecode(response.body) as List<dynamic>;
    if (rows.isEmpty) throw Exception('Profile was not updated. Check customer permissions.');
    return CustomerProfile.fromJson(Map<String, dynamic>.from(rows.first as Map));
  }

  Future<void> requestPhoneChange(String phoneDigits) async {
    if (!RegExp(r'^[6-9][0-9]{9}$').hasMatch(phoneDigits)) throw Exception('Enter a valid 10-digit Indian mobile number.');
    final response = await _qorzHttp.patch(Uri.parse('$_url/auth/v1/user'),
      headers: await _headers(), body: jsonEncode({'phone': '+91$phoneDigits'}),
    ).timeout(const Duration(seconds: 25));
    if (response.statusCode < 200 || response.statusCode >= 300) throw Exception(_error(response));
  }

  Future<CustomerProfile> verifyPhoneChange({required String phoneDigits, required String otp}) async {
    if (!RegExp(r'^[6-9][0-9]{9}$').hasMatch(phoneDigits) || !RegExp(r'^\d{6}$').hasMatch(otp)) {
      throw Exception('Enter a valid mobile number and 6-digit OTP.');
    }
    final verify = await _qorzHttp.post(Uri.parse('$_url/auth/v1/verify'),
      headers: await _headers(), body: jsonEncode({'type': 'phone_change', 'phone': '+91$phoneDigits', 'token': otp}),
    ).timeout(const Duration(seconds: 25));
    if (verify.statusCode < 200 || verify.statusCode >= 300) throw Exception(_error(verify));
    final authResult = jsonDecode(verify.body) as Map<String, dynamic>;
    if (authResult['access_token'] is String) await _storage.write(key: 'customer_access_token', value: authResult['access_token'] as String);
    if (authResult['refresh_token'] is String) await _storage.write(key: 'customer_refresh_token', value: authResult['refresh_token'] as String);
    final uid = await _storage.read(key: 'customer_user_id');
    if (uid == null || uid.isEmpty) throw Exception('Customer account ID is missing. Please log in again.');
    final patch = await _qorzHttp.patch(Uri.parse('$_url/rest/v1/customers').replace(queryParameters: {
      'id': 'eq.$uid', 'select': 'id,full_name,gender,date_of_birth,phone,phone_verified,email',
    }), headers: {...await _headers(), 'Prefer': 'return=representation'},
      body: jsonEncode({'phone': '+91$phoneDigits', 'phone_verified': true}),
    ).timeout(const Duration(seconds: 20));
    if (patch.statusCode < 200 || patch.statusCode >= 300) throw Exception(_error(patch));
    final rows = jsonDecode(patch.body) as List<dynamic>;
    if (rows.isEmpty) throw Exception('Phone verified, but profile sync failed. Please refresh your profile.');
    return CustomerProfile.fromJson(Map<String, dynamic>.from(rows.first as Map));
  }

  Future<String?> pendingBookingRequestId(String userId) async {
    if (userId.isEmpty) return null;
    return _storage.read(key: 'customer_pending_booking_request_id_$userId');
  }

  Future<bool> hasActiveBooking({String? userId, String? excludeRequestId}) async {
    final uid = userId ?? await _storage.read(key: 'customer_user_id');
    if (uid == null || uid.isEmpty) throw Exception('Customer account ID is missing. Please log in again.');
    final filters = <String, String>{
      'select': 'id',
      'user_id': 'eq.$uid',
      'status': 'not.in.(cancelled,completed)',
      'limit': '1',
      if (excludeRequestId != null && excludeRequestId.isNotEmpty)
        'or': '(booking_request_id.is.null,booking_request_id.neq.$excludeRequestId)',
    };
    final uri = Uri.parse('$_url/rest/v1/bookings').replace(queryParameters: filters);
    final response = await _qorzHttp.get(uri, headers: await _headers()).timeout(const Duration(seconds: 10));
    if (response.statusCode < 200 || response.statusCode >= 300) throw Exception(_error(response));
    final rows = jsonDecode(response.body) as List<dynamic>;
    return rows.isNotEmpty;
  }

  String _newBookingRequestId() {
    final random = Random.secure();
    final bytes = List<int>.generate(16, (_) => random.nextInt(256));
    bytes[6] = (bytes[6] & 0x0f) | 0x40;
    bytes[8] = (bytes[8] & 0x3f) | 0x80;
    final hex = bytes.map((b) => b.toRadixString(16).padLeft(2, '0')).join();
    return '${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-${hex.substring(16, 20)}-${hex.substring(20)}';
  }

  // Fingerprint compares retry payloads only; the UUID is the unique server key.
  String _bookingPayloadFingerprint(String payload) {
    var hash = 0x811c9dc5;
    for (final byte in utf8.encode(payload)) {
      hash = ((hash ^ byte) * 0x01000193) & 0xffffffff;
    }
    return hash.toRadixString(16).padLeft(8, '0');
  }

  Future<CustomerBooking?> _findBookingByRequestId(String userId, String requestId) async {
    final uri = Uri.parse('$_url/rest/v1/bookings').replace(queryParameters: {
      'select': 'id,booking_code,pickup,dropoff,status,created_at,scheduled_at,estimated_fare,payment_amount,payment_status,payment_method,assigned_driver_id,booking_details,final_fare,distance_km,pickup_lat,pickup_lng,drop_lat,drop_lng',
      'user_id': 'eq.$userId',
      'booking_request_id': 'eq.$requestId',
      'limit': '1',
    });
    final response = await _qorzHttp.get(uri, headers: await _headers()).timeout(const Duration(seconds: 10));
    // Only a successful empty result means "not found". Treat auth, RLS,
    // schema and transient server failures as lookup errors; otherwise a retry
    // could mistake an unavailable reconciliation endpoint for absence.
    if (response.statusCode < 200 || response.statusCode >= 300) {
      throw Exception(_error(response));
    }
    final rows = jsonDecode(response.body) as List<dynamic>;
    if (rows.isEmpty) return null;
    return CustomerBooking.fromJson(Map<String, dynamic>.from(rows.first as Map));
  }

  Future<void> clearPendingBookingRequest(String userId, String requestId) async {
    final requestKey = 'customer_pending_booking_request_id_$userId';
    final fingerprintKey = 'customer_pending_booking_payload_fingerprint_$userId';
    try {
      final current = await _storage.read(key: requestKey);
      if (current != requestId) return;
      await _storage.delete(key: requestKey);
      await _storage.delete(key: fingerprintKey);
    } catch (_) {
      // Cleanup is best-effort; a committed booking must still be returned.
    }
  }

  Future<CustomerBooking> createBooking({required String userId, required String serviceType, required String pickup, required String dropoff, required double estimatedFare, required String vehicleType, required Map<String,dynamic> bookingDetails, DateTime? scheduledAt, double? pickupLat, double? pickupLng, double? dropLat, double? dropLng, double distanceKm = 0}) async {
    final payload = <String, dynamic>{
      'user_id': userId,
      'service_type': serviceType,
      'vehicle_type': vehicleType,
      'pickup': pickup.trim(),
      'dropoff': dropoff.trim(),
      'scheduled_at': scheduledAt?.toUtc().toIso8601String(),
      'estimated_fare': estimatedFare,
      'status': 'requested',
      'booking_details': bookingDetails,
      'pickup_lat': pickupLat,
      'pickup_lng': pickupLng,
      'drop_lat': dropLat,
      'drop_lng': dropLng,
      'distance_km': distanceKm,
    };
    final fingerprintPayload = Map<String, dynamic>.from(payload);
    final fingerprintDetails = Map<String, dynamic>.from(bookingDetails);
    // These timestamps are regenerated by the UI when the same booking intent
    // is retried after an ambiguous network timeout; they are not user choices.
    fingerprintDetails.remove('search_started_at');
    fingerprintDetails.remove('search_retry_count');
    fingerprintPayload['booking_details'] = fingerprintDetails;
    final fingerprint = _bookingPayloadFingerprint(jsonEncode(fingerprintPayload));
    final requestKey = 'customer_pending_booking_request_id_$userId';
    final fingerprintKey = 'customer_pending_booking_payload_fingerprint_$userId';
    var requestId = await _storage.read(key: requestKey);
    final savedFingerprint = await _storage.read(key: fingerprintKey);
    if (requestId != null && requestId.isNotEmpty) {
      // A process can stop after the server commits but before secure-storage
      // cleanup. Reconcile any leftover key even when the payload is identical,
      // otherwise a later legitimate repeat booking could return an old trip.
      final previousBooking = await _findBookingByRequestId(userId, requestId);
      if (previousBooking != null) {
        await clearPendingBookingRequest(userId, requestId);
        if (!previousBooking.isCancelled && !previousBooking.isCompleted) {
          return previousBooking;
        }
        // Completed/cancelled rows are terminal; a new user booking intent gets
        // a fresh request UUID rather than colliding with the stale key.
        requestId = null;
      } else if (savedFingerprint != fingerprint) {
        // The previous request has no visible server row and its outcome is
        // still ambiguous. Never attach a different booking payload to the
        // same idempotency UUID: that could silently return the wrong trip if
        // the earlier POST commits after this check. Keep the original UUID
        // and fingerprint so the original intent can be retried/reconciled.
        throw Exception(
          'A previous booking request is still being confirmed. Please retry that booking before starting a different one.',
        );
      }
    }
    if (requestId == null || requestId.isEmpty) {
      requestId = _newBookingRequestId();
      await _storage.write(key: fingerprintKey, value: fingerprint);
      await _storage.write(key: requestKey, value: requestId);
    }

    final requestPayload = <String, dynamic>{...payload, 'booking_request_id': requestId};
    final uri = Uri.parse('$_url/rest/v1/bookings?select=id,booking_code,pickup,dropoff,status,created_at,scheduled_at,estimated_fare,payment_amount,payment_status,payment_method,assigned_driver_id,booking_details,final_fare,distance_km,pickup_lat,pickup_lng,drop_lat,drop_lng');
    try {
      final response = await _qorzHttp.post(uri,
        headers: {...await _headers(), 'Prefer': 'return=representation'},
        body: jsonEncode(requestPayload),
      ).timeout(const Duration(seconds: 25));
      if (response.statusCode >= 200 && response.statusCode < 300) {
        final rows = jsonDecode(response.body) as List<dynamic>;
        if (rows.isEmpty) throw Exception('Server did not return the new booking.');
        final booking = CustomerBooking.fromJson(Map<String, dynamic>.from(rows.first as Map));
        return booking;
      }
      // A duplicate key means an earlier attempt may already have committed.
      if (response.statusCode == 409 || response.statusCode >= 500) {
        final existing = await _findBookingByRequestId(userId, requestId);
        if (existing != null) {
          return existing;
        }
      }
      if (response.statusCode >= 400 && response.statusCode < 500 && response.statusCode != 409) {
        // A definite client rejection cannot have created the booking.
        await clearPendingBookingRequest(userId, requestId);
      }
      throw Exception(_error(response));
    } catch (error) {
      // A timeout/connection loss can happen after Postgres committed the row.
      // Reconcile by the same server-enforced request UUID before surfacing error.
      try {
        final existing = await _findBookingByRequestId(userId, requestId);
        if (existing != null) {
          await clearPendingBookingRequest(userId, requestId);
          return existing;
        }
      } catch (_) {
        // Preserve the original request error; the stored UUID remains for retry.
      }
      rethrow;
    }
  }

  Future<Map<String, dynamic>?> loadAssignedDriverLocation(String driverId) async {
    final uri = Uri.parse('$_url/rest/v1/driver_profiles').replace(queryParameters: {
      'select': 'current_lat,current_lng,current_bearing,location_updated_at,full_name,phone,vehicle_type,vehicle_number',
      'user_id': 'eq.' + driverId,
      'limit': '1',
    });
    final response = await _qorzHttp.get(uri, headers: await _headers()).timeout(const Duration(seconds: 15));
    if (response.statusCode < 200 || response.statusCode >= 300) throw Exception(_error(response));
    final rows = jsonDecode(response.body) as List<dynamic>;
    if (rows.isEmpty) return null;
    return Map<String, dynamic>.from(rows.first as Map);
  }

  Future<List<Map<String, dynamic>>> loadTripLocations(String bookingId) async {
    final uri = Uri.parse('$_url/rest/v1/trip_locations').replace(queryParameters: {
      'select': 'lat,lng,recorded_at',
      'trip_id': 'eq.' + bookingId,
      'order': 'recorded_at.asc',
      'limit': '2500',
    });
    final response = await _qorzHttp.get(uri, headers: await _headers()).timeout(const Duration(seconds: 20));
    if (response.statusCode < 200 || response.statusCode >= 300) throw Exception(_error(response));
    return (jsonDecode(response.body) as List<dynamic>).map((row) => Map<String, dynamic>.from(row as Map)).toList();
  }

  Future<String?> loadTripStartOtp(String bookingId) async {
    final uri = Uri.parse('$_url/rest/v1/booking_trip_otps').replace(queryParameters: {
      'select': 'otp_code,expires_at,used_at',
      'booking_id': 'eq.' + bookingId,
      'limit': '1',
    });
    final response = await _qorzHttp.get(uri, headers: await _headers()).timeout(const Duration(seconds: 15));
    if (response.statusCode < 200 || response.statusCode >= 300) throw Exception(_error(response));
    final rows = jsonDecode(response.body) as List<dynamic>;
    if (rows.isEmpty) return null;
    final row = Map<String, dynamic>.from(rows.first as Map);
    final expiry = DateTime.tryParse(row['expires_at']?.toString() ?? '');
    if (row['used_at'] != null || expiry == null || !expiry.isAfter(DateTime.now())) return null;
    final code = row['otp_code']?.toString();
    return code == null || code.isEmpty ? null : code;
  }

  Future<void> restartCustomerSearch(CustomerBooking booking) async {
    final uid = await _storage.read(key: 'customer_user_id');
    if (uid == null || uid.isEmpty) throw Exception('Customer account ID is missing. Please log in again.');
    final retries = (booking.details['search_retry_count'] as num?)?.toInt() ?? 0;
    final details = <String, dynamic>{
      ...booking.details,
      'search_started_at': DateTime.now().toUtc().toIso8601String(),
      'search_retry_count': retries + 1,
    };
    final uri = Uri.parse('$_url/rest/v1/bookings').replace(queryParameters: {
      'id': 'eq.' + booking.id,
      'user_id': 'eq.' + uid,
      'status': 'in.(requested,searching)',
      'select': 'id',
    });
    final response = await _qorzHttp.patch(
      uri,
      headers: {...await _headers(), 'Prefer': 'return=representation'},
      body: jsonEncode({'booking_details': details}),
    ).timeout(const Duration(seconds: 20));
    if (response.statusCode < 200 || response.statusCode >= 300) throw Exception(_error(response));
    final rows = jsonDecode(response.body) as List<dynamic>;
    if (rows.isEmpty) throw Exception('This booking can no longer be searched. Refresh My Bookings.');
  }

  Future<void> cancelBooking({required String bookingId, String reason = ''}) async {
    final token = await _validAccessToken();
    final response = await _qorzHttp.post(
      Uri.parse('$_url/rest/v1/rpc/customer_cancel_booking'),
      headers: {...await _headers(), 'Authorization': 'Bearer $token'},
      body: jsonEncode({'p_booking_id': bookingId, 'p_reason': reason.trim().isEmpty ? 'Customer cancelled' : reason.trim()}),
    ).timeout(const Duration(seconds: 25));
    if (response.statusCode < 200 || response.statusCode >= 300) throw Exception(_error(response));
    try {
      await _qorzHttp.post(
        Uri.parse('https://hero.qorz.in/ws/cancel'),
        headers: {'Authorization': 'Bearer $token', 'Content-Type': 'application/json', 'Accept': 'application/json'},
        body: jsonEncode({'booking_id': bookingId}),
      ).timeout(const Duration(seconds: 12));
    } catch (_) {
      // The database status is authoritative; the dispatch service will ignore cancelled bookings.
    }
  }

  Future<List<Map<String, dynamic>>> loadGovernmentAutoTariffs() async {
    final response = await _qorzHttp.get(Uri.parse('$_url/rest/v1/government_auto_tariffs?select=*&active=eq.true'), headers: await _headers()).timeout(const Duration(seconds: 15));
    if (response.statusCode != 200) throw Exception('Government auto tariff unavailable');
    return (jsonDecode(response.body) as List).cast<Map<String, dynamic>>();
  }

  Future<List<Map<String, dynamic>>> loadSavedLocations() async {
    final uid = await _storage.read(key: 'customer_user_id');
    if (uid == null || uid.isEmpty) throw Exception('Customer account ID is missing. Please log in again.');
    final uri = Uri.parse('$_url/rest/v1/customer_saved_locations').replace(queryParameters: {
      'select': 'id,label,place,created_at', 'user_id': 'eq.$uid', 'order': 'created_at.desc', 'limit': '30',
    });
    final response = await _qorzHttp.get(uri, headers: await _headers()).timeout(const Duration(seconds: 20));
    if (response.statusCode < 200 || response.statusCode >= 300) throw Exception(_error(response));
    return (jsonDecode(response.body) as List<dynamic>).map((row) => Map<String, dynamic>.from(row as Map)).toList();
  }

  Future<void> saveCustomerLocation({String? id, required String label, required String place}) async {
    final uid = await _storage.read(key: 'customer_user_id');
    if (uid == null || uid.isEmpty) throw Exception('Customer account ID is missing. Please log in again.');
    final editing = id != null && id.isNotEmpty;
    final uri = Uri.parse('$_url/rest/v1/customer_saved_locations').replace(queryParameters: {
      if (editing) 'id': 'eq.$id',
      'select': 'id,label,place',
    });
    final response = editing
        ? await _qorzHttp.patch(uri, headers: {...await _headers(), 'Prefer': 'return=minimal'}, body: jsonEncode({'label': label.trim(), 'place': place.trim()})).timeout(const Duration(seconds: 20))
        : await _qorzHttp.post(uri, headers: {...await _headers(), 'Prefer': 'return=minimal'}, body: jsonEncode({'user_id': uid, 'label': label.trim(), 'place': place.trim()})).timeout(const Duration(seconds: 20));
    if (response.statusCode < 200 || response.statusCode >= 300) throw Exception(_error(response));
  }

  Future<void> deleteCustomerLocation(String id) async {
    final uri = Uri.parse('$_url/rest/v1/customer_saved_locations').replace(queryParameters: {'id': 'eq.$id'});
    final response = await _qorzHttp.delete(uri, headers: {...await _headers(), 'Prefer': 'return=minimal'}).timeout(const Duration(seconds: 20));
    if (response.statusCode < 200 || response.statusCode >= 300) throw Exception(_error(response));
  }

  Future<List<Map<String, dynamic>>> loadSeatShareTrips({
    required DateTime departureDate,
    required String routeKind,
    required int minimumSeats,
  }) async {
    final dayStart = DateTime(departureDate.year, departureDate.month, departureDate.day);
    final dayEnd = dayStart.add(const Duration(days: 1));
    final uri = Uri.parse('$_url/rest/v1/seat_share_trips').replace(queryParameters: {
      'select': 'id,pickup,dropoff,departure_at,arrival_at,total_seats,available_seats,fare_per_seat,status,route_kind,pickup_stops,origin_lat,origin_lng,destination_lat,destination_lng,vehicle_type_snapshot',
      'status': 'eq.published',
      'departure_at': 'gte.${dayStart.toUtc().toIso8601String()}',
      'and': '(departure_at.lt.${dayEnd.toUtc().toIso8601String()},departure_at.gt.${DateTime.now().toUtc().toIso8601String()})',
      'route_kind': 'eq.$routeKind',
      'available_seats': 'gte.$minimumSeats',
      'order': 'departure_at.asc',
      'limit': '100',
    });
    final response = await _qorzHttp.get(uri, headers: await _headers()).timeout(const Duration(seconds: 25));
    if (response.statusCode < 200 || response.statusCode >= 300) throw Exception(_error(response));
    return (jsonDecode(response.body) as List<dynamic>).map((row) => Map<String, dynamic>.from(row as Map)).toList();
  }

  Future<Map<String, dynamic>> bookSeatShareTrip({
    required String tripId,
    required int seats,
    required Map<String, dynamic> pickupStop,
    required Map<String, dynamic> dropoffStop,
  }) async {
    final response = await _qorzHttp.post(Uri.parse('$_url/rest/v1/rpc/book_seat_share_trip'),
      headers: await _headers(),
      body: jsonEncode({'p_trip_id': tripId, 'p_seats': seats, 'p_pickup_stop': pickupStop, 'p_dropoff_stop': dropoffStop}),
    ).timeout(const Duration(seconds: 30));
    if (response.statusCode < 200 || response.statusCode >= 300) {
      try {
        final errorBody = jsonDecode(response.body);
        if (errorBody is Map &&
            errorBody['code']?.toString() == '23505' &&
            (errorBody['message']?.toString().contains('seat_share_bookings_one_confirmed_per_customer_trip_uidx') == true ||
            errorBody['message']?.toString().contains('seat_share_one_active_booking_per_customer_uidx') == true)) {
          throw Exception('You already have a confirmed booking for this trip. Check My Trips.');
        }
      } catch (error) {
        if (error.toString().contains('You already have a confirmed booking for this trip')) rethrow;
      }
      throw Exception(_error(response));
    }
    final decoded = jsonDecode(response.body);
    if (decoded is List && decoded.isNotEmpty) return Map<String, dynamic>.from(decoded.first as Map);
    if (decoded is Map) return Map<String, dynamic>.from(decoded);
    throw Exception('Seat Sharing booking response was empty.');
  }

  Future<void> cancelSeatShareBooking(String bookingId) async {
    final response = await _qorzHttp.post(Uri.parse('$_url/rest/v1/rpc/cancel_seat_share_booking'),
      headers: await _headers(), body: jsonEncode({'p_booking_id': bookingId}),
    ).timeout(const Duration(seconds: 25));
    if (response.statusCode < 200 || response.statusCode >= 300) throw Exception(_error(response));
  }

  Future<bool> dispatchCustomerBooking(String bookingId) async {
    final token = await _validAccessToken();
    try {
      // New-booking notifications must pass through Supabase so both live WebSocket and FCM delivery run.
      // The authenticated Edge Function performs both live WebSocket dispatch
      // and FCM delivery, so Heroes still receive new-booking pushes when the
      // app is backgrounded or closed. Do not bypass it with /ws/dispatch.
      final response = await _qorzHttp.post(
        Uri.parse('$_url/functions/v1/notify-partner-booking'),
        headers: {
          'apikey': _key,
          'Authorization': 'Bearer $token',
          'Content-Type': 'application/json',
          'Accept': 'application/json',
        },
        body: jsonEncode({'booking_id': bookingId}),
      ).timeout(const Duration(seconds: 25));
      if (response.statusCode < 200 || response.statusCode >= 300) return false;
      final body = jsonDecode(response.body);
      return body is! Map || (body['ok'] != false && body['success'] != false);
    } catch (_) {
      return false;
    }
  }

  Future<CustomerBooking?> loadBookingById(String bookingId) async {
    final uid = await _storage.read(key: 'customer_user_id');
    if (uid == null || uid.isEmpty) throw Exception('Customer account ID is missing. Please log in again.');
    final uri = Uri.parse('$_url/rest/v1/bookings').replace(queryParameters: {
      'select': 'id,booking_code,pickup,dropoff,status,created_at,scheduled_at,estimated_fare,payment_amount,payment_status,payment_method,assigned_driver_id,booking_details,final_fare,distance_km,pickup_lat,pickup_lng,drop_lat,drop_lng',
      'id': 'eq.$bookingId',
      'user_id': 'eq.$uid',
      'limit': '1',
    });
    final response = await _qorzHttp.get(uri, headers: await _headers()).timeout(const Duration(seconds: 10));
    if (response.statusCode < 200 || response.statusCode >= 300) throw Exception(_error(response));
    final rows = jsonDecode(response.body) as List<dynamic>;
    if (rows.isEmpty) return null;
    return CustomerBooking.fromJson(Map<String, dynamic>.from(rows.first as Map));
  }

  Future<List<CustomerBooking>> loadMyBookings() async {
    final uid = await _storage.read(key: 'customer_user_id');
    if (uid == null || uid.isEmpty) throw Exception('Customer account ID is missing. Please log in again.');
    final uri = Uri.parse('$_url/rest/v1/bookings').replace(queryParameters: {
      'select': 'id,booking_code,pickup,dropoff,status,created_at,scheduled_at,estimated_fare,payment_amount,payment_status,payment_method,assigned_driver_id,booking_details,final_fare,distance_km,pickup_lat,pickup_lng,drop_lat,drop_lng',
      'user_id': 'eq.$uid', 'order': 'created_at.desc', 'limit': '50',
    });
    final response = await _qorzHttp.get(uri, headers: await _headers()).timeout(const Duration(seconds: 20));
    if (response.statusCode < 200 || response.statusCode >= 300) throw Exception(_error(response));
    return (jsonDecode(response.body) as List<dynamic>).map((e) => CustomerBooking.fromJson(Map<String, dynamic>.from(e as Map))).toList();
  }

  String _error(http.Response response) {
    try {
      final data = jsonDecode(response.body);
      if (data is Map) return (data['message'] ?? data['details'] ?? data['hint'] ?? data['error'] ?? 'Request failed').toString();
    } catch (_) {}
    return 'Request failed (' + response.statusCode.toString() + '). Please try again.';
  }
}

class BookingRealtimeWatch {
  BookingRealtimeWatch(this._socket, String bookingId, String token, void Function() onChange) {
    final topic = 'realtime:booking:$bookingId';
    _subscription = _socket.listen((raw) {
      try {
        final msg = jsonDecode(raw.toString()) as Map<String,dynamic>;
        if (msg['event'] == 'postgres_changes') onChange();
      } catch (_) {}
    }, onError: (_) {}, onDone: () {});
    _socket.add(jsonEncode({'topic':topic,'event':'phx_join','payload':{'config':{'broadcast':{'ack':false,'self':false},'presence':{'key':''},'postgres_changes':[{'event':'UPDATE','schema':'public','table':'bookings','filter':'id=eq.$bookingId'}]},'access_token':token},'ref':'1','join_ref':'1'}));
    _heartbeat = Timer.periodic(const Duration(seconds: 25), (_) {
      try { _socket.add(jsonEncode({'topic':'phoenix','event':'heartbeat','payload':{},'ref':(++_ref).toString()})); } catch (_) {}
    });
  }
  final WebSocket _socket;
  late final StreamSubscription<dynamic> _subscription;
  late final Timer _heartbeat;
  int _ref = 1;
  Future<void> close() async { _heartbeat.cancel(); await _subscription.cancel(); await _socket.close(); }
}
