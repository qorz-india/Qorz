# YREL Customer — Native Android (in progress)

Standalone Kotlin/Jetpack Compose application. This project is isolated from the current Next.js/Capacitor Customer app.

- Application ID: `com.yrel.app`
- Min SDK: 26 (Android 8.0)
- Compile/target SDK: 35
- Theme tokens: YREL orange `#FF6B00`, cream `#FFF8F0`

## Implemented in this branch

- Native phone login UI with +91 validation.
- WhatsApp OTP send and verify calls to the existing Customer routes:
  - `/api/auth/whatsapp-verification/send`
  - `/api/auth/whatsapp-verification/verify`
- Supabase access/refresh session stored using AndroidX EncryptedSharedPreferences.
- Sign out clears the stored native session.

## Build validation

GitHub Actions assembles a debug APK for this module. The CI job installs Android SDK packages explicitly after SDK command-line setup.

## Remaining before production testing

1. Implement and test session refresh / expiry handling.
2. Implement Photon place search and GPS pickup selection.
3. Implement OSRM route geometry, distance and ETA.
4. Port the current fare and booking rules without changing production data contracts.
5. Implement booking lifecycle, live trip tracking and cancellation.
6. Test on a physical Android device.

The current screen is not yet a complete Customer app. Do not publish this APK or replace the current Customer WebView app.
