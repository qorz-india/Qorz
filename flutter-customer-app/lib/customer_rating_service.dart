import 'dart:convert';

import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:http/http.dart' as http;

class CustomerRatingService {
  static const _supabaseUrl = 'https://wuoxlqhjguyvbehfhlot.supabase.co';
  static const _anonKey = 'sb_publishable_Is-BYJsAwfGxafN_tt4vLQ_MjNRX7d-';
  static const _storage = FlutterSecureStorage();

  Future<String> _accessToken() async {
    final token = await _storage.read(key: 'customer_access_token');
    if (token == null || token.isEmpty) throw Exception('Please sign in again to submit a rating.');
    return token;
  }

  Future<http.Response> _send({required String method, required Uri uri, Map<String, dynamic>? body}) async {
    var token = await _accessToken();
    Future<http.Response> request() {
      final headers = {
        'apikey': _anonKey,
        'Authorization': 'Bearer $token',
        'Content-Type': 'application/json',
      };
      if (method == 'GET') return http.get(uri, headers: headers).timeout(const Duration(seconds: 20));
      return http.post(uri, headers: headers, body: jsonEncode(body ?? {})).timeout(const Duration(seconds: 20));
    }

    var response = await request();
    if (response.statusCode == 401) {
      final refreshToken = await _storage.read(key: 'customer_refresh_token');
      if (refreshToken != null && refreshToken.isNotEmpty) {
        final refreshed = await http.post(
          Uri.parse('$_supabaseUrl/auth/v1/token?grant_type=refresh_token'),
          headers: {'apikey': _anonKey, 'Content-Type': 'application/json'},
          body: jsonEncode({'refresh_token': refreshToken}),
        ).timeout(const Duration(seconds: 20));
        if (refreshed.statusCode >= 200 && refreshed.statusCode < 300) {
          final session = jsonDecode(refreshed.body) as Map<String, dynamic>;
          token = session['access_token']?.toString() ?? token;
          final nextRefresh = session['refresh_token']?.toString();
          await _storage.write(key: 'customer_access_token', value: token);
          if (nextRefresh != null && nextRefresh.isNotEmpty) {
            await _storage.write(key: 'customer_refresh_token', value: nextRefresh);
          }
          response = await request();
        }
      }
    }
    return response;
  }

  String _message(http.Response response) {
    try {
      final json = jsonDecode(response.body) as Map<String, dynamic>;
      return (json['error'] ?? json['message'] ?? 'Rating request failed.').toString();
    } catch (_) {
      return 'Rating request failed. Please try again.';
    }
  }

  Future<Map<String, dynamic>> loadBookingRating(String bookingId) async {
    final uri = Uri.https('customer.qorz.in', '/api/booking-rating', {'bookingId': bookingId});
    final response = await _send(method: 'GET', uri: uri);
    if (response.statusCode < 200 || response.statusCode >= 300) throw Exception(_message(response));
    return Map<String, dynamic>.from(jsonDecode(response.body) as Map);
  }

  Future<void> submitBookingRating({required String bookingId, required int rating, String comment = ''}) async {
    if (rating < 1 || rating > 5) throw Exception('Choose a rating from 1 to 5 stars.');
    final response = await _send(
      method: 'POST',
      uri: Uri.https('customer.qorz.in', '/api/booking-rating'),
      body: {'bookingId': bookingId, 'rating': rating, 'comment': comment.trim()},
    );
    if (response.statusCode < 200 || response.statusCode >= 300) throw Exception(_message(response));
  }
}
