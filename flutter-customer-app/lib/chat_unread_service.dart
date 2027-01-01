import 'dart:convert';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:http/http.dart' as http;

/// Customer-side read cursor and unread badge queries, kept separate from
/// the protected message send/realtime service.
class ChatUnreadService {
  static const _url = 'https://wuoxlqhjguyvbehfhlot.supabase.co';
  static const _key = 'sb_publishable_Is-BYJsAwfGxafN_tt4vLQ_MjNRX7d-';
  static const _storage = FlutterSecureStorage();
  final http.Client _client = http.Client();

  Future<Map<String, String>> _headers() async {
    final token = await _storage.read(key: 'customer_access_token');
    if (token == null || token.isEmpty) throw Exception('Please sign in again.');
    return {
      'apikey': _key,
      'Authorization': 'Bearer $token',
      'Content-Type': 'application/json',
      'Accept': 'application/json',
    };
  }

  Future<int> unreadCount(String bookingId, {DateTime? bookingCreatedAt}) async {
    final stored = await _storage.read(key: 'customer_chat_read_$bookingId');
    final cursor = DateTime.tryParse(stored ?? '') ?? bookingCreatedAt;
    final params = <String, String>{
      'booking_id': 'eq.$bookingId',
      'sender_type': 'eq.driver',
      'select': 'id',
      'limit': '200',
      if (cursor != null) 'created_at': 'gt.${cursor.toUtc().toIso8601String()}',
    };
    final uri = Uri.parse('$_url/rest/v1/chat_messages').replace(queryParameters: params);
    final response = await _client.get(uri, headers: await _headers()).timeout(const Duration(seconds: 15));
    if (response.statusCode != 200) throw Exception('Unable to refresh chat unread count.');
    return (jsonDecode(response.body) as List).length;
  }

  Future<void> markRead(String bookingId, {DateTime? through}) async {
    final key = 'customer_chat_read_$bookingId';
    final previous = DateTime.tryParse(await _storage.read(key: key) ?? '');
    final candidate = (through ?? DateTime.now()).toUtc();
    final cursor = previous != null && previous.isAfter(candidate) ? previous : candidate;
    await _storage.write(key: key, value: cursor.toIso8601String());
  }

  void dispose() => _client.close();
}
