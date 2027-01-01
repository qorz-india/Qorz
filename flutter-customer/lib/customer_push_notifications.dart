import 'dart:async';
import 'dart:convert';

import 'package:firebase_core/firebase_core.dart';
import 'package:firebase_messaging/firebase_messaging.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_local_notifications/flutter_local_notifications.dart';

/// The Flutter Customer shell currently has Home and Bookings as its
/// notification destinations. Booking/chat notifications open Bookings.
final ValueNotifier<int> customerNotificationTab = ValueNotifier<int>(0);

final FlutterLocalNotificationsPlugin _localNotifications =
    FlutterLocalNotificationsPlugin();

const AndroidNotificationChannel _bookingChannel = AndroidNotificationChannel(
  'qorz_booking_updates',
  'QORZ Booking Updates',
  description: 'Booking status and trip updates from QORZ.',
  importance: Importance.max,
);

const AndroidNotificationChannel _chatChannel = AndroidNotificationChannel(
  'qorz_chat',
  'QORZ Chat',
  description: 'New messages related to your QORZ booking.',
  importance: Importance.max,
);

bool _localNotificationsReady = false;
StreamSubscription<String>? _tokenRefreshSubscription;

/// Firebase invokes this entry point in a background isolate.
@pragma('vm:entry-point')
Future<void> qorzCustomerFirebaseBackgroundHandler(RemoteMessage message) async {
  WidgetsFlutterBinding.ensureInitialized();
  await Firebase.initializeApp();
  await CustomerPushNotifications.initializeLocalNotifications();

  // FCM automatically displays messages that contain a notification payload.
  // Chat and announcement pushes are data-only, so render those locally.
  if (message.notification == null) {
    await CustomerPushNotifications.showRemoteMessage(message);
  }
}

class CustomerPushNotifications {
  CustomerPushNotifications._();

  static bool _firebaseReady = false;

  static Future<void> initialize() async {
    try {
      await Firebase.initializeApp();
      FirebaseMessaging.onBackgroundMessage(
        qorzCustomerFirebaseBackgroundHandler,
      );
      await initializeLocalNotifications();

      await FirebaseMessaging.instance.setForegroundNotificationPresentationOptions(
        alert: false,
        badge: false,
        sound: false,
      );

      FirebaseMessaging.onMessage.listen((message) {
        unawaited(showRemoteMessage(message));
      });
      FirebaseMessaging.onMessageOpenedApp.listen(_openBookings);
      final initialMessage =
          await FirebaseMessaging.instance.getInitialMessage();
      if (initialMessage != null) _openBookings(initialMessage);

      final localLaunch =
          await _localNotifications.getNotificationAppLaunchDetails();
      if (localLaunch?.didNotificationLaunchApp == true) {
        customerNotificationTab.value = 1;
      }
      _firebaseReady = true;
    } catch (error, stackTrace) {
      debugPrint('QORZ Customer Firebase initialization failed: $error');
      debugPrintStack(stackTrace: stackTrace);
    }
  }

  static Future<void> initializeLocalNotifications() async {
    if (_localNotificationsReady) return;

    const settings = InitializationSettings(
      android: AndroidInitializationSettings('@mipmap/ic_launcher'),
      iOS: DarwinInitializationSettings(
        requestAlertPermission: false,
        requestBadgePermission: false,
        requestSoundPermission: false,
      ),
    );

    await _localNotifications.initialize(
      settings: settings,
      onDidReceiveNotificationResponse: (_) {
        customerNotificationTab.value = 1;
      },
    );

    final android = _localNotifications
        .resolvePlatformSpecificImplementation<
            AndroidFlutterLocalNotificationsPlugin>();
    await android?.createNotificationChannel(_bookingChannel);
    await android?.createNotificationChannel(_chatChannel);
    _localNotificationsReady = true;
  }

  /// Requests permission after Customer sign-in, saves the current FCM token,
  /// and keeps the Supabase row current whenever Firebase rotates the token.
  static Future<void> registerForUser({
    required Future<void> Function(String token) saveToken,
  }) async {
    if (!_firebaseReady) {
      debugPrint('QORZ Customer push registration skipped: Firebase unavailable.');
      return;
    }

    try {
      final permission =
          await FirebaseMessaging.instance.requestPermission(
        alert: true,
        badge: true,
        sound: true,
      );
      final allowed =
          permission.authorizationStatus == AuthorizationStatus.authorized ||
          permission.authorizationStatus == AuthorizationStatus.provisional;
      if (!allowed) {
        debugPrint('QORZ Customer notification permission was not granted.');
        return;
      }

      final token = await FirebaseMessaging.instance.getToken();
      if (token != null && token.isNotEmpty) {
        await saveToken(token);
      }

      await _tokenRefreshSubscription?.cancel();
      _tokenRefreshSubscription =
          FirebaseMessaging.instance.onTokenRefresh.listen((newToken) async {
        try {
          await saveToken(newToken);
        } catch (error) {
          debugPrint('QORZ Customer refreshed FCM token save failed: $error');
        }
      }, onError: (Object error) {
        debugPrint('QORZ Customer FCM token refresh failed: $error');
      });
    } catch (error, stackTrace) {
      debugPrint('QORZ Customer FCM registration failed: $error');
      debugPrintStack(stackTrace: stackTrace);
    }
  }

  /// Removes only this device token from the signed-in Customer's row before
  /// logout. The Firebase installation itself is retained for the next login.
  static Future<void> unregisterForUser({
    required Future<void> Function(String token) removeToken,
  }) async {
    await _tokenRefreshSubscription?.cancel();
    _tokenRefreshSubscription = null;
    try {
      final token = await FirebaseMessaging.instance.getToken();
      if (token != null && token.isNotEmpty) {
        await removeToken(token);
      }
    } catch (error) {
      debugPrint('QORZ Customer FCM token cleanup failed: $error');
    }
  }

  static Future<void> showRemoteMessage(RemoteMessage message) async {
    await initializeLocalNotifications();

    final data = message.data;
    final type = data['type']?.toString() ?? '';
    final title = message.notification?.title ??
        data['title']?.toString() ??
        (type == 'chat_message' ? 'New QORZ message' : 'QORZ Update');
    final body = message.notification?.body ??
        data['body']?.toString() ??
        'You have a new QORZ update.';
    final isChat = type == 'chat_message';
    final channel = isChat ? _chatChannel : _bookingChannel;

    await _localNotifications.show(
      id: DateTime.now().microsecondsSinceEpoch.remainder(0x7fffffff),
      title: title,
      body: body,
      notificationDetails: NotificationDetails(
        android: AndroidNotificationDetails(
          channel.id,
          channel.name,
          channelDescription: channel.description,
          importance: Importance.max,
          priority: Priority.high,
          playSound: true,
          icon: '@mipmap/ic_launcher',
        ),
        iOS: const DarwinNotificationDetails(),
      ),
      payload: jsonEncode(data),
    );
  }

  static void _openBookings(RemoteMessage message) {
    customerNotificationTab.value = 1;
  }
}
