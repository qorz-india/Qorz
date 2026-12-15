# QORZ Hero — Native Android

This is a separate Kotlin + Jetpack Compose Android application. It does not replace or modify the Next.js Partner website.

## Project
- Application ID: `com.qorz.hero` (Firebase Android registration: `qorz_hero`)
- Source website: `app/partner/page.tsx` and `app/partner/partner.css`
- Backend: existing QORZ Supabase project and existing Partner WhatsApp OTP endpoints.
- Production web app remains on `main`; this project is developed on `native-android-partner`.

## Build
Open this folder in Android Studio (JDK 17, Android SDK 35), then sync Gradle and build the app.

## Conversion status
Initial native project scaffold and first Splash/Login Compose screens are in place. The Login button is intentionally not wired to authentication yet. The existing website uses `/api/auth/phone-lookup`, `/api/partner/whatsapp-otp/send`, and `/api/partner/whatsapp-otp/verify`; these must be integrated and tested before login is considered complete. The remaining Partner screens and native background/booking services are still to be ported.


## Home map and launcher icon
- The native Partner Home packages the existing QORZ Leaflet/OpenStreetMap live map, uses device location while the Home screen is visible, and provides recenter and refresh controls.
- The launcher uses the QORZ transparent Hero icon through an Android adaptive-icon resource for modern Android launchers.
- Wallet payment gateway integration remains a separate next phase after map verification.


## Native booking notifications
- Native Hero registers its Firebase Cloud Messaging token against the signed-in Partner account using `/api/partner/native-push`.
- Native online/offline status and current GPS are synchronized to the existing `driver_profiles` record so the existing booking dispatch target function can select this same Partner account.
- High-priority data messages display a booking notification with Accept and Reject actions. Both actions call the existing QORZ Partner booking RPCs through the authenticated native endpoint.
- Customer booking creation and the existing web Partner realtime booking flow are unchanged.

## Branch isolation and native API routes
This branch contains the QORZ Hero native Android application only (`in.qorz.hero`, `com.qorz.hero`). The Hero native API routes used by the app are kept on this branch and synchronized from the latest `main` implementations where applicable. Customer native Kotlin code belongs only to `native-android-customer`.
