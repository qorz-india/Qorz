import 'dart:convert';
import 'package:firebase_messaging/firebase_messaging.dart';
import 'package:firebase_core/firebase_core.dart';
import 'package:flutter_local_notifications/flutter_local_notifications.dart';
import 'package:flutter/foundation.dart';

@pragma('vm:entry-point')
Future<void> qorzFirebaseMessagingBackgroundHandler(RemoteMessage message) async {\n  await Firebase.initializeApp();
  // Notification payloads are displayed by Android automatically while backgrounded.
  // Data-only messages are surfaced through a local notification.
  if (message.notification != null) return;
  final plugin = FlutterLocalNotificationsPlugin();
  await plugin.initialize(const InitializationSettings(
    android: AndroidInitializationSettings('@mipmap/ic_launcher'),
  ));
  final title = message.data['title']?.toString() ?? 'QORZ update';
  final body = message.data['body']?.toString() ??
      message.data['message']?.toString() ??
      'You have a new update.';
  await plugin.show(
    message.messageId?.hashCode ?? DateTime.now().millisecondsSinceEpoch ~/ 1000,
    title,
    body,
    const NotificationDetails(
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
  void Function(Map<String, dynamic>)? _onTap;

  Future<void> initialize({
    required Future<void> Function(String token) registerToken,
    required void Function(Map<String, dynamic> data) onNotificationTap,
  }) async {
    _onTap = onNotificationTap;
    if (!_initialized) {
      await _local.initialize(
        const InitializationSettings(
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
      _initialized = true;
    }

    final messaging = FirebaseMessaging.instance;
    final settings = await messaging.requestPermission(
      alert: true, badge: true, sound: true, provisional: false,
    );
    if (settings.authorizationStatus == AuthorizationStatus.denied) return;

    final token = await messaging.getToken();
    if (token != null && token.isNotEmpty) await registerToken(token);
    messaging.onTokenRefresh.listen((token) {
      if (token.isNotEmpty) registerToken(token);
    });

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
      message.messageId?.hashCode ?? DateTime.now().millisecondsSinceEpoch ~/ 1000,
      title,
      body,
      const NotificationDetails(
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
