# YREL Native Android Migration

## Objective
Gradually add fully native Android Customer and Partner applications while keeping the current Next.js website, Admin Panel, Supabase project, database, and production deployment available. This migration must not replace or modify the production `main` branch until each native app is tested and explicitly approved.

## Architecture
- Customer Android: Native Kotlin application, application ID `com.yrel.app`.
- Partner Android: Native Kotlin application, application ID `com.yrel.partner`.
- Admin: Keep the existing Next.js Admin Panel.
- Website: Keep the existing Next.js website and current Vercel deployment.
- Backend: Reuse the existing Supabase project, authentication, PostgreSQL schema, and server-side API contracts. Do not create a parallel database.
- Maps/routing: Preserve the current OpenStreetMap/Photon/OSRM approach unless a documented technical limitation requires a change.
- Branding: Preserve YREL orange/cream visual identity and existing approved screens.

## Repository audit (2026-12-04)
- The repository is a Next.js 15 / React 19 application with Supabase client/server dependencies.
- Existing web routes include Customer at `app/page.tsx`, Partner at `app/partner/page.tsx`, and Admin at `app/admin/page.tsx`.
- Capacitor 7 dependencies and separate Capacitor configs already exist for Customer, Partner, and Admin.
- A native Partner bridge/service already exists at `native/partner/android/PartnerBackgroundPlugin.java` and `PartnerOnlineService.java`. It includes online foreground-service handling, booking alert actions, tone/vibration handling, and permission/settings helpers.
- `android-twa` is a Trusted Web Activity wrapper, not a full native app. It must not be mistaken for the final native implementation.
- The current repository does not yet contain complete native Kotlin app modules for Customer and Partner. The existing Java service code is a reusable reference, but it needs a proper Android application module, manifest declarations, lifecycle handling, and device testing.
- The Partner Capacitor config currently points at the hosted Partner route. The migration must keep production URLs and app behavior unchanged while native clients are developed separately.

## Delivery phases
1. **Contract and security audit**
   - Map current login/OTP, booking lifecycle, partner availability, live location, notifications, cancellation, wallet, and admin API contracts.
   - Verify Supabase RLS and server-side authorization. Never embed service-role credentials in either app.
   - Document the exact database tables, RPCs, Edge Functions, and API routes used by each flow.
2. **Partner native foundation (first)**
   - Create a standalone Kotlin Android application module with package `com.yrel.partner`.
   - Implement secure session handling, phone OTP flow, permission education, foreground online service, location updates, booking notification actions, and deep links.
   - Reuse and port the behavior of the existing Partner native Java service only after reviewing Android-version restrictions and security.
3. **Customer native foundation**
   - Create a standalone Kotlin Android application module with package `com.yrel.app`.
   - Implement phone login, booking, fare estimate display, pickup/drop search, route display, booking status, live tracking, and cancellation against the existing backend.
4. **Integration and quality**
   - Test Android 10 through current supported Android versions, notification permission denial, approximate/precise location, background restrictions, process death, network loss, duplicate booking events, and stale sessions.
   - Verify booking state transitions server-side; notification Accept/Reject actions must not bypass backend authorization or double-accept a booking.
   - Test on physical devices and produce signed release APK/AAB only after the user supplies/approves signing configuration.
5. **Release**
   - Keep existing web apps and current APKs available during testing.
   - Use internal testing first. Do not replace production downloads or publish to Play Store without explicit approval.

## Acceptance criteria
- Existing production website, Admin Panel, Supabase data, and current app flows remain intact.
- Customer and Partner apps use the same authoritative booking records and status transitions.
- Partner online status and location tracking obey Android foreground-service and location permission rules.
- Booking Accept/Reject actions are authenticated, idempotent, and confirmed by the backend.
- No secrets, service-role keys, signing keys, or OTP provider credentials are committed to Git.
- Both native apps build successfully and pass physical-device regression tests before release.

## Current status
- [x] Repository and existing Android-related code inspected.
- [x] Isolated migration branch created.
- [ ] API/database contract audit.
- [ ] Native Partner Kotlin module.
- [ ] Native Customer Kotlin module.
- [ ] Device testing and release builds.

## Backend integration findings
- The current Supabase schema has evolved beyond the initial `supabase/schema.sql` snapshot. Recent migrations add the current booking lifecycle, partner eligibility/dispatch, partner push tokens, partner declines, arrival OTP, and customer cancellation rules. Native apps must be integrated against the applied migration state and current production API contracts, not by recreating tables from the older schema snapshot.
- The existing `notify-partner-booking` Edge Function authenticates the customer session, verifies booking ownership, resolves eligible partner targets through `yrel_partner_dispatch_targets`, filters prior declines, and sends high-priority data-only FCM messages. Native Partner must register/refresh FCM tokens and process data messages in a native Firebase messaging service.
- Existing booking update guards restrict customer and assigned-partner status transitions. Native UI must call the existing authorized operations and handle rejected transitions; it must not implement privileged status changes locally.
- The public client uses only `NEXT_PUBLIC_SUPABASE_URL` and `NEXT_PUBLIC_SUPABASE_ANON_KEY`. Native builds must use the publishable/anon key only; service-role and Firebase service-account credentials remain server-side.
- The current Partner native Java service is a Capacitor bridge implementation and is not a complete Kotlin app. Its notification action intents currently launch the app with action extras; the native app must forward those actions through authenticated, idempotent backend calls and then stop the alert only after the server response.
- Before implementing native login, resolve the canonical production phone OTP path: the repository contains multiple historical OTP routes (SMS, WhatsApp, MSG91 widget). The native apps should use the currently active production provider/route rather than duplicating or guessing the OTP provider flow.

## Updated status
- [x] Repository and existing Android-related code inspected.
- [x] Isolated migration branch and migration plan committed.
- [x] Initial Supabase schema, recent booking lifecycle migration, and partner push Edge Function inspected.
- [ ] Confirm canonical active OTP route and exact live database contract.
- [x] Create isolated native Partner Kotlin application foundation (Compose shell, Android manifest, Gradle project, FCM service entry point).
- [x] Create isolated native Customer Kotlin application foundation (Compose shell, Android manifest, standalone Gradle project).
- [ ] Device testing and release builds.


## Native Partner foundation added (2026-12-04)
- Added a standalone Gradle/Kotlin/Jetpack Compose project at `native-android/partner/`, application ID `com.yrel.partner`.
- Added Android 8.0+ baseline, Android 15 target, YREL orange/cream shell, manifest permissions, and an FCM messaging service entry point.
- The FCM handler intentionally does not execute booking actions yet. Token registration and notification Accept/Reject must be connected to an authenticated session and the existing backend first.
- Firebase project configuration (`google-services.json`) is intentionally not committed. Android Studio build/device verification remains pending.

## Confirmed backend contracts
- Partner acceptance is implemented by the authenticated Postgres RPC `public.yrel_partner_accept_booking(p_booking_id uuid)`. It locks the booking row, rejects already assigned/closed bookings and prior declines, checks partner eligibility, and writes the accepted assignment atomically.
- Partner decline is implemented by private `private.yrel_partner_decline_booking(p_booking_id uuid)`; it records the authenticated partner response only while the booking is still open and unassigned. A native app must not call this private function directly unless the existing authorized API wrapper is confirmed; it must use the same approved path as the current Partner UI.
- The booking update guard migration restricts assigned-partner status changes to the allowed trip lifecycle and rejects protected-field edits. Native app must use these same guarded transitions.

## OTP audit finding
- The current default branch contains multiple server-side MSG91 routes: a Widget access-token verifier, a Customer WhatsApp OTP verifier, a Partner WhatsApp OTP sender, and a shared WhatsApp verification sender.
- The code therefore does not yet establish one canonical active Partner login flow. The native Partner login is deliberately blocked until the currently deployed UI route and its matching verification endpoint are confirmed. Do not choose a provider route based only on historical code.


## Native Customer foundation added (2026-12-04)
- Added standalone Kotlin/Jetpack Compose project at `native-android/customer/`, application ID `com.yrel.app`.
- Added Android 8.0+ baseline, Android 15 target, YREL orange/cream shell, and location/notification manifest permissions.
- Added separate GitHub Actions debug-build workflows for the Customer and Partner native projects. CI results must be checked after GitHub runs them; no successful APK build is claimed yet.
- Both native projects are isolated directories. No existing Next.js, Capacitor, Admin, Supabase production configuration, or current app assets were changed.
