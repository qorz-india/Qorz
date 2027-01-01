import 'dart:convert';
import 'package:firebase_messaging/firebase_messaging.dart';
import 'package:firebase_core/firebase_core.dart';
import 'package:flutter_local_notifications/flutter_local_notifications.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:http/http.dart' as http;

int _qorzStableNotificationId(RemoteMessage message) {
  final data = message.data;
  final type = (data['type'] ?? data['event_type'] ?? '').toString().toLowerCase();
  final bookingId = (data['booking_id'] ?? data['bookingId'] ?? '').toString();
  final status = (data['status'] ?? data['booking_status'] ?? '').toString().toLowerCase();
  final messageId = (data['message_id'] ?? data['chat_message_id'] ?? '').toString();
  final isChat = type.contains('chat');
  final keys = data.keys.toList()..sort();
  final fallback = keys.map((key) => '$key=${data[key]}').join('&');
  final stableKey = isChat && messageId.isNotEmpty
      ? 'chat:$messageId'
      : bookingId.isNotEmpty
          ? 'booking:$bookingId:$type:$status'
          : (message.messageId ?? fallback);
  var hash = 0x811c9dc5;
  for (final unit in stableKey.codeUnits) {
    hash = ((hash ^ unit) * 0x01000193) & 0x7fffffff;
  }
  return hash == 0 ? 1 : hash;
}

@pragma('vm:entry-point')
Future<void> qorzFirebaseMessagingBackgroundHandler(RemoteMessage message) async {
  await Firebase.initializeApp();
  // Notification payloads are displayed by Android automatically while backgrounded.
  // Data-only messages are surfaced through a local notification.
  if (message.notification != null) return;
  final plugin = FlutterLocalNotificationsPlugin();
  await plugin.initialize(settings: const InitializationSettings(
    android: AndroidInitializationSettings('@mipmap/ic_launcher'),
  ));
  final title = message.data['title']?.toString() ?? 'QORZ update';
  final body = message.data['body']?.toString() ??
      message.data['message']?.toString() ??
      'You have a new update.';
  await plugin.show(
    id: _qorzStableNotificationId(message),
    title: title,
    body: body,
    notificationDetails: const NotificationDetails(
      android: AndroidNotificationDetails(
        'qorz_customer_updates',
        'QORZ Booking & Chat Updates',
        channelDescription: 'Booking status, Hero chat and trip updates',
        importance: Importance.max,
        priority: Priority.high,
        playSound: true,
        enableVibration: true,
      ),
    ),
    payload: jsonEncode(message.data),
  );
}

class CustomerPushService {
  CustomerPushService._();
  static final CustomerPushService instance = CustomerPushService._();
  final FlutterLocalNotificationsPlugin _local = FlutterLocalNotificationsPlugin();
  bool _initialized = false;
  bool _tokenListenerAttached = false;
  void Function(Map<String, dynamic>)? _onTap;
  static const _url = 'https://wuoxlqhjguyvbehfhlot.supabase.co';
  static const _key = 'sb_publishable_Is-BYJsAwfGxafN_tt4vLQ_MjNRX7d-';
  static const _storage = FlutterSecureStorage();
  final http.Client _client = http.Client();

  Future<String?> validAccessToken() async {
    final uid = await _storage.read(key: 'customer_user_id');
    if (uid == null || uid.isEmpty) return null;
    var access = await _storage.read(key: 'customer_access_token');
    final expiry = _expiry(access);
    final now = DateTime.now().millisecondsSinceEpoch ~/ 1000;
    if (access == null || expiry == null || expiry <= now + 60) {
      final refresh = await _storage.read(key: 'customer_refresh_token');
      if (refresh == null || refresh.isEmpty) return null;
      final response = await _client.post(Uri.parse('$_url/auth/v1/token?grant_type=refresh_token'),
        headers: {'apikey': _key, 'Content-Type': 'application/json'},
        body: jsonEncode({'refresh_token': refresh}),
      ).timeout(const Duration(seconds: 20));
      if (response.statusCode < 200 || response.statusCode >= 300) return null;
      final result = jsonDecode(response.body) as Map<String, dynamic>;
      access = result['access_token']?.toString();
      final nextRefresh = result['refresh_token']?.toString();
      if (access == null || access.isEmpty) return null;
      await _storage.write(key: 'customer_access_token', value: access);
      if (nextRefresh != null && nextRefresh.isNotEmpty) {
        await _storage.write(key: 'customer_refresh_token', value: nextRefresh);
      }
    }
    return access;
  }

  Future<void> _registerToken(String fcmToken) async {
    final uid = await _storage.read(key: 'customer_user_id');
    if (uid == null || uid.isEmpty) return;
    final access = await validAccessToken();
    if (access == null || access.isEmpty) return;
    final response = await _client.post(Uri.parse('$_url/rest/v1/customer_push_tokens?on_conflict=fcm_token'),
      headers: {'apikey': _key, 'Authorization': 'Bearer $access', 'Content-Type': 'application/json', 'Prefer': 'resolution=merge-duplicates,return=minimal'},
      body: jsonEncode({'user_id': uid, 'fcm_token': fcmToken, 'platform': 'android', 'updated_at': DateTime.now().toUtc().toIso8601String()}),
    ).timeout(const Duration(seconds: 20));
    if (response.statusCode < 200 || response.statusCode >= 300) throw Exception('Customer push token registration failed (${response.statusCode}).');
  }

  // Delete this device token before local credentials are cleared on logout.
  Future<void> unregisterCurrentToken() async {
    final uid = await _storage.read(key: 'customer_user_id');
    if (uid == null || uid.isEmpty) return;
    final fcmToken = await FirebaseMessaging.instance.getToken();
    if (fcmToken == null || fcmToken.isEmpty) return;
    final access = await validAccessToken();
    if (access == null || access.isEmpty) {
      throw Exception('Customer session is unavailable for push-token cleanup.');
    }
    final uri = Uri.parse('$_url/rest/v1/customer_push_tokens').replace(queryParameters: {
      'user_id': 'eq.$uid',
      'fcm_token': 'eq.$fcmToken',
    });
    final response = await _client.delete(uri, headers: {
      'apikey': _key,
      'Authorization': 'Bearer $access',
      'Prefer': 'return=minimal',
    }).timeout(const Duration(seconds: 20));
    if (response.statusCode < 200 || response.statusCode >= 300) {
      throw Exception('Customer push-token cleanup failed (${response.statusCode}).');
    }
  }

  int? _expiry(String? token) {
    try {
      if (token == null) return null;
      final parts = token.split('.');
      if (parts.length != 3) return null;
      final payload = jsonDecode(utf8.decode(base64Url.decode(base64Url.normalize(parts[1])))) as Map;
      return (payload['exp'] as num?)?.toInt();
    } catch (_) { return null; }
  }

  Future<void> initialize({
    required void Function(Map<String, dynamic> data) onNotificationTap,
  }) async {
    _onTap = onNotificationTap;
    if (!_initialized) {
      await _local.initialize(
        settings: const InitializationSettings(
          android: AndroidInitializationSettings('@mipmap/ic_launcher'),
        ),
        onDidReceiveNotificationResponse: (response) {
          final raw = response.payload;
          if (raw == null || raw.isEmpty) return;
          try {
            final decoded = jsonDecode(raw);
            if (decoded is Map) _onTap?.call(Map<String, dynamic>.from(decoded));
          } catch (_) {}
        },
      );
      FirebaseMessaging.onMessage.listen(_showForeground);
      FirebaseMessaging.onMessageOpenedApp.listen((message) {
        _onTap?.call(message.data);
      });
      final android = _local.resolvePlatformSpecificImplementation<AndroidFlutterLocalNotificationsPlugin>();
      await android?.createNotificationChannel(const AndroidNotificationChannel(
        'qorz_customer_updates',
        'QORZ Booking & Chat Updates',
        description: 'Booking status, Hero chat and trip updates',
        importance: Importance.max,
        playSound: true,
        enableVibration: true,
      ));
      final launch = await _local.getNotificationAppLaunchDetails();
      final payload = launch?.notificationResponse?.payload;
      if (launch?.didNotificationLaunchApp == true && payload != null && payload.isNotEmpty) {
        try {
          final decoded = jsonDecode(payload);
          if (decoded is Map) _onTap?.call(Map<String, dynamic>.from(decoded));
        } catch (_) {}
      }
      _initialized = true;
    }

    final messaging = FirebaseMessaging.instance;
    var settings = await messaging.getNotificationSettings();
    if (settings.authorizationStatus == AuthorizationStatus.notDetermined) {
      settings = await messaging.requestPermission(
        alert: true, badge: true, sound: true, provisional: false,
      );
    }
    // Do not repeatedly prompt after a user has denied notifications.
    if (settings.authorizationStatus == AuthorizationStatus.denied) return;

    final token = await messaging.getToken();
    if (token != null && token.isNotEmpty) await _registerToken(token);
    if (!_tokenListenerAttached) {
      messaging.onTokenRefresh.listen((token) {
        if (token.isNotEmpty) _registerToken(token).catchError((_) {});
      });
      _tokenListenerAttached = true;
    }

    final initial = await messaging.getInitialMessage();
    if (initial != null) _onTap?.call(initial.data);
  }

  Future<void> _showForeground(RemoteMessage message) async {
    final title = message.notification?.title ??
        message.data['title']?.toString() ?? 'QORZ update';
    final body = message.notification?.body ??
        message.data['body']?.toString() ??
        message.data['message']?.toString() ??
        'You have a new update.';
    await _local.show(
      id: _qorzStableNotificationId(message),
      title: title,
      body: body,
      notificationDetails: const NotificationDetails(
        android: AndroidNotificationDetails(
          'qorz_customer_updates',
          'QORZ Booking & Chat Updates',
          channelDescription: 'Booking status, Hero chat and trip updates',
          importance: Importance.max,
          priority: Priority.high,
          playSound: true,
          enableVibration: true,
        ),
      ),
      payload: jsonEncode(message.data),
    );
  }
}
