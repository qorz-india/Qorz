# YREL Partner — Native Android (in progress)

Standalone Kotlin/Jetpack Compose application. This project is isolated from the current Next.js/Capacitor Partner WebView app.

- Application ID: `com.yrel.partner`
- Min SDK: 26 (Android 8.0)
- Compile/target SDK: 35
- Theme tokens: YREL orange `#FF6B00`, cream `#FFF8F0`

## Implemented in this branch

- Native phone login UI with +91 validation and the existing custom WhatsApp OTP routes.
- Encrypted Supabase session storage and refresh-token renewal.
- Partner dashboard with approval state, wallet balance, online/offline state, incoming bookings and assigned trips.
- Authenticated booking accept/reject, arrival, customer OTP verification, pre-OTP cancellation and trip completion API calls.
- FCM token registration and high-priority booking notification with Accept/Reject actions.
- Android location permission requests and a foreground service for online Partner GPS updates.
- Live trip GPS writes to the existing `trip_locations` table and active booking location fields.
- Actual-distance billing from recorded GPS points, city/outstation per-km rules, waiting charges and final trip bill summary.
- OpenStreetMap route display, OSRM turn instructions, fixed navigation map, route refresh and external navigation fallback.
- Precise + background location guidance and Android battery optimization settings shortcut.
- GitHub Actions debug APK build workflow with APK artifact upload.

## Build and test status

- A Partner debug APK assemble step has completed successfully in an earlier CI run.
- Later code changes and artifact-upload workflow changes are being rebuilt.
- No APK has yet been installed or tested on a physical Android device.
- Firebase runtime push delivery requires the YREL Firebase project's matching `google-services.json`, supplied privately at `app/google-services.json`. Do not commit it.
- Native API routes and the Partner decline RPC wrapper are on this isolated branch. They must be deployed to a Vercel Preview and the SQL migration `20261204123000_public_partner_decline_rpc_wrapper.sql` must be applied to a non-production test database before end-to-end testing.
- The API base URL is configurable with Gradle property `YREL_API_BASE_URL`; its current default remains `https://aveeswa.in` for existing OTP routes.

## Still required before production testing

1. Confirm the latest CI run and retrieve its APK artifact.
2. Add the Firebase config privately and verify FCM delivery/action handling on a real device.
3. Test WhatsApp OTP, GPS permissions, background/foreground behavior, wallet restrictions, booking race handling, navigation and customer OTP on real devices.
4. Verify battery optimization and Android 13–15 notification/location permission behavior.
5. Complete visual and feature parity with the existing Partner app.

Do not publish this APK or replace the current Partner WebView app. The current WebView remains unchanged until the native app is fully tested and you explicitly approve switching.
