# YREL Customer — Native Android (in progress)

Standalone Kotlin/Jetpack Compose application. This project is isolated from the current Next.js/Capacitor Customer WebView app.

- Application ID: `com.yrel.app`
- Min SDK: 26 (Android 8.0)
- Compile/target SDK: 35
- Theme tokens: YREL orange `#FF6B00`, cream `#FFF8F0`

## Implemented in this branch

- Native phone login UI with +91 validation and the existing custom WhatsApp OTP routes.
- Encrypted Supabase session storage and refresh-token renewal.
- Photon place search, GPS current pickup and reverse geocoding.
- OSRM driving route, distance and ETA with OpenStreetMap route map.
- Current YREL City / Outstation cab fare estimates for Auto, Hatchback, Sedan, Ertiga and Crysta.
- Authenticated immediate cab booking, booking history, current booking status polling and cancellation while searching, after Partner acceptance, or after Partner arrival (₹30 arrival cancellation fee).
- Customer live booking map with Partner GPS position when available, and customer-only trip OTP display after Partner arrival.
- Completed trip history with actual GPS distance and final billed fare.
- Native Customer bootstrap, booking and cancellation API endpoints.
- GitHub Actions debug APK build workflow with APK artifact upload.

## Build and test status

- Customer debug APK assemble is still being validated in GitHub Actions.
- No APK has yet been installed or tested on a physical Android device.
- Native Customer API routes are on this isolated branch and must be deployed to a Vercel Preview before end-to-end testing.
- The API base URL is configurable with Gradle property `YREL_API_BASE_URL`; its current default remains `https://aveeswa.in` for existing OTP routes.
- The current native booking screen covers immediate cab booking only; advance bookings, rentals, driver booking, seat sharing, payment, profile editing and full live-trip UX still need to be ported and tested.

## Still required before production testing

1. Confirm the latest CI run and retrieve its APK artifact.
2. Complete the remaining Customer app feature parity.
3. Test OTP, GPS, route accuracy, fares, booking lifecycle, live Partner tracking and cancellation on a real device.

Do not publish this APK or replace the current Customer WebView app. The current WebView remains unchanged until the native app is fully tested and you explicitly approve switching.
