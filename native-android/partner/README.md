# YREL Partner — Native Android (in progress)

Standalone Kotlin/Jetpack Compose application. This project is isolated from the current Next.js/Capacitor Partner WebView app.

- Application ID: `com.yrel.partner`
- Min SDK: 26 (Android 8.0)
- Compile/target SDK: 35
- Theme tokens: YREL orange `#FF6B00`, cream `#FFF8F0`

## Implemented in this branch

- Native phone login UI with +91 validation.
- WhatsApp OTP send and verify calls to the existing production Partner routes:
  - `/api/partner/whatsapp-otp/send`
  - `/api/partner/whatsapp-otp/verify`
- Supabase access/refresh session stored using AndroidX EncryptedSharedPreferences.
- Sign out clears the stored native session.
- Firebase configuration remains optional and is not committed.

## Build validation

GitHub Actions assembles a debug APK for this module. The CI job installs Android SDK packages explicitly after SDK command-line setup.

## Remaining before production testing

1. Implement and test session refresh / expiry handling.
2. Register FCM tokens against the authenticated `partner_push_tokens` contract.
3. Implement the live booking inbox and Accept/Reject through existing authorized RPCs.
4. Port online foreground location service, permission education, trip navigation, and pre-customer-OTP cancellation.
5. Test on a physical Android device and verify background notification behavior.

The current screen is not yet a complete Partner app. Do not publish this APK or replace the current Partner WebView app.
