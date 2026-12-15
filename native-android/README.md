# QORZ Customer — Native Android

This branch contains the independent QORZ Customer booking app. It is built with Kotlin and Jetpack Compose; it is not the Hero app and must not include Hero-only presence, dispatch acceptance, driver wallet, or floating-bubble services.

## Branch boundary
- Develop this app only on `native-android-customer`.
- Do not merge or cherry-pick these changes into `main` or `native-android-partner` without explicit approval.
- The production QORZ website and Supabase backend are reference/integration dependencies; do not change the Supabase schema as part of ordinary Customer UI work.

## Android project
- Application ID: `com.qorz.customer`
- Kotlin namespace: `in.qorz.customer`.
- UI: Jetpack Compose.
- Map renderer dependency: MapLibre.
- Customer session storage: Android EncryptedSharedPreferences.
- Brand: QORZ Customer.

## Authentication
The native app calls the existing QORZ WhatsApp verification routes:
- POST `/api/auth/whatsapp-verification/send` with `{ phone }`; response confirms delivery and expiry (no widget request ID).
- POST `/api/auth/whatsapp-verification/verify` with `{ phone, otp }`; response includes a Supabase `session` and `userId`.
No request ID is used in this custom-template flow. Session tokens are stored in encrypted Android preferences.

## Current verified implementation status
- Customer splash screen and login UI exist.
- WhatsApp OTP send/verify uses the approved `yrel_otp_auth` template (`en_US`) and the existing Supabase OTP-token/session flow. The native client does not use the MSG91 Widget API.
- The post-login Home is still an early scaffold: pickup/drop are text fields, the map is a placeholder, vehicle selection is local UI state, and the Continue action does not create a real booking.
- My Trips, Profile, and Notifications are placeholders.
- No production booking, dispatch tracking, live map routing, wallet/payment, or receipt flow is claimed complete yet.

## Customer booking delivery sequence
1. Make the Customer app build cleanly and isolate it from Hero-only components.
2. Implement location permission, live customer map, pickup/drop search and map pin selection.
3. Connect service catalogue and server-calculated fare quotes.
4. Create bookings through the existing QORZ customer booking contract; never simulate a successful booking.
5. Track the actual dispatch/assignment and trip lifecycle using existing backend state/realtime contracts.
6. Implement cancellation, trip history, receipts, wallet/payment and customer profile.
7. Add customer-scoped push notifications, accessibility, security and device testing.

## Build
From this folder, use JDK 17 and Android SDK 35:
```bash
gradle --no-daemon clean assembleRelease
```
The Customer GitHub Actions workflow builds only when changes are pushed to `native-android-customer`.

## Branch isolation
This branch contains the QORZ Customer native Android application only (`in.qorz.customer`, `com.qorz.customer`). Hero native Kotlin services and Hero-only `/api/partner/native-*` endpoints belong to `native-android-partner`; they are intentionally not included in this Customer branch. Shared authentication and customer booking backend contracts remain integration dependencies.
