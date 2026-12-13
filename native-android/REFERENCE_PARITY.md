# QORZ Customer Native Android — Product and Backend Parity

This document is the Customer app scope for branch `native-android-customer`. The Partner website is not the Customer UI source of truth. Use the QORZ Customer web booking experience and verified Customer API contracts as read-only references.

## Product boundary
- This app is for customers booking rides/services.
- It must not show Hero duty status, Hero earnings, Hero rewards, driver wallet controls, booking accept/reject controls, or the Hero floating bubble.
- It must not implement a WebView wrapper for core booking screens.
- Customer changes stay on `native-android-customer`; do not change `main` or `native-android-partner`.
- Keep the existing Supabase schema and booking dispatch behavior intact unless a separate, explicitly approved backend change is required.

## Customer journey
1. Splash and customer sign-in.
2. WhatsApp OTP send and verification.
3. Customer Home with live location and map.
4. Pickup and destination selection, including map pin and place search.
5. Available service/vehicle selection.
6. Server-provided fare estimate and booking details.
7. Booking confirmation and actual booking creation.
8. Waiting/matching state driven by real backend dispatch.
9. Hero assignment, driver/vehicle details and live tracking.
10. Trip lifecycle, cancellation rules and trip completion.
11. Fare/payment state, receipt and transaction history.
12. My Trips, Profile, Notifications, Help and Settings.

## Verified authentication contract
- Send: POST `/api/auth/whatsapp-verification/send` with `{ phone }`.
- Send response confirms delivery and expiry; this custom-template flow does not return a MSG91 Widget `reqId`.
- Verify: POST `/api/auth/whatsapp-verification/verify` with `{ phone, otp }`.
- Verify response contains a Supabase `session` and `userId`.
- Customer session is stored using encrypted Android preferences.
- Do not call Partner OTP endpoints from the Customer app.

## Current code baseline (not production complete)
- `CustomerMainActivity.kt` contains the splash/login and a basic Home scaffold.
- Home pickup/drop values are currently free-text fields; there is no verified geocoding or customer map interaction yet.
- Vehicle options are currently hard-coded UI values, not loaded from a service catalogue.
- Continue currently navigates to a placeholder confirmation page and does not create a booking.
- My Trips, Profile and Notifications are empty-state placeholders.
- No customer wallet/payment or live trip tracking integration is verified.
- The inherited project still contains Hero-named source files, package namespace and resources. Remove/isolate these carefully in Customer branch without touching the Hero branch.

## Integration rules
- Use existing QORZ backend routes/RPCs and Supabase auth session. Inspect actual contracts before calling them; do not invent table names, RPC names, request bodies, status values, or payment success.
- Booking creation must produce a real record visible to the existing Hero dispatch flow.
- Booking status and Hero assignment must reflect backend truth, not local timers or mock state.
- Fare must come from the existing server-side pricing rules.
- Payment must be confirmed by the backend/payment provider before marking paid.
- Request location permission contextually; do not add Hero-style background location, overlay or floating-bubble permissions to the Customer app.
- Customer push token registration must be customer-scoped and must not use Partner push endpoints or Partner token tables.
- Never log access tokens, OTPs, payment credentials or other secrets.

## Acceptance checks
- Release and debug builds compile.
- Fresh install, OTP send, OTP verification, secure session persistence and sign-out work.
- Pickup/drop search and location permission behave correctly.
- Fare quote and booking creation are confirmed by backend responses.
- Hero dispatch receives the booking and Customer sees actual assignment/status changes.
- Cancellation, completed trips, receipts and payment states match backend records.
- No Hero-only screens, services, permissions, branding or endpoints remain in the Customer runtime.
- Test on physical Android devices before claiming release readiness.
