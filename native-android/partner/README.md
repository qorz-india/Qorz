# YREL Partner — Native Android (foundation)

This is a standalone Kotlin/Jetpack Compose Android application. It is intentionally isolated from the current Next.js/Capacitor WebView apps.

- Application ID: `com.yrel.partner`
- Min SDK: 26 (Android 8.0)
- Compile/target SDK: 35
- Theme tokens: YREL orange `#FF6B00`, cream `#FFF8F0`
- Push transport: Firebase Cloud Messaging; the existing Edge Function sends data-only `new_booking` messages.

## Open and build

Open this directory in Android Studio (JDK 17 and Android SDK 35 required), allow Gradle sync, then build the `:app` debug variant.

Firebase setup is deliberately not committed. Add the Partner app's own `google-services.json` under `app/` from the Firebase project. Do not commit service-account JSON, Supabase service-role keys, OTP provider secrets, or signing keys.

## Not wired yet

The current screen is a safe native shell, not a production-ready driver app. The following require the live contract audit before implementation:

1. Confirm the currently active phone OTP provider and verification flow.
2. Confirm partner session persistence and token refresh strategy.
3. Register FCM tokens against the existing authenticated `partner_push_tokens` contract.
4. Implement booking Accept/Reject through the existing authorized, idempotent backend flow.
5. Port online foreground location service, permission education, trip navigation, and pre-customer-OTP cancellation.
6. Add notification actions only after the authenticated action path is in place.

Do not publish this foundation APK or replace the existing Partner WebView app.
