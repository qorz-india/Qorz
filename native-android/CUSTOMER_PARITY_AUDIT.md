# QORZ Customer Native — Repository Parity Audit

Audit date: 2026-12-13

## Scope and branch safety
- Native app work belongs on `native-android-customer`.
- `main` is the read-only source of truth for the live Customer website flow in `app/page.tsx`.
- Do not modify the website UI, `main`, or `native-android-partner` while implementing Customer native parity.
- The Customer branch is 96 commits behind and diverged from `main`; do not merge the branches wholesale. Port only reviewed Customer requirements and backend contracts.

## Website Customer flow to match
Source: `main:app/page.tsx`.
1. Customer OTP/session and profile gating.
2. Pickup and destination search using Photon after 3 characters, India-only results, current-position bias and nearby pickup sorting.
3. Current GPS, reverse geocoding, map pin selection, saved locations (maximum five; Supabase sync plus local fallback).
4. OSRM road routing with full GeoJSON geometry, road distance and ETA. Show the route map only when both selected places exist.
5. Automatic City/Outstation detection for cab and rental:
   - Different known states => Outstation.
   - Bengaluru urban coordinate area => City.
   - Different known cities => Outstation.
   - Otherwise straight-line distance threshold of 35 km.
6. Services:
   - Cab: Auto only for City; Hatchback, Sedan, Ertiga, Crysta for City/Outstation; AC/Non-AC; Instant/Advance; one-way outstation pricing.
   - Driver: City/Outstation selector; One-way/Round-trip; Manual/Automatic gear; customer's vehicle class (Hatchback/Sedan/SUV); city hours; outstation days and advance arrival date when applicable.
   - Rental: Hatchback, Sedan, Ertiga, Crysta; city 4h/40km, 8h/80km, 12h/120km packages; outstation round-trip minimum 300km/day; AC/Non-AC is a preference at same rental fare.
   - Seat Sharing is a separate eligible flow for Outstation and Bengaluru-to-Bengaluru-airport journeys, backed by existing RPCs/tables.
7. Fare formulas and constants are in the website source. The website currently calculates fare client-side; the live database has no fare-quote RPC in the inspected public functions. Do not describe this as a server-provided quote.
8. Booking insert goes to `public.bookings` with website-compatible `service_type`, `vehicle_type`, `scheduled_at`, `estimated_fare`, and complete `booking_details`.
9. Instant booking calls Supabase Edge Function `notify-partner-booking` with `booking_id`. Advance booking is stored but not dispatched immediately.
10. Customer booking state, assignment, cancellations, receipts and notifications must reflect actual Supabase state; never simulate success with local timers.

## Verified backend contracts
- Auth send: POST `/api/auth/whatsapp-verification/send` with `{ phone }`.
- Auth verify: POST `/api/auth/whatsapp-verification/verify` with `{ phone, otp }`; response includes Supabase `session` and `userId`.
- `public.bookings`: customer-owned INSERT/SELECT policies use `auth.uid() = user_id`.
- `public.customer_saved_locations`: customer-owned SELECT/INSERT/DELETE policies use `auth.uid() = user_id`; `place` is JSONB.
- Instant dispatch Edge Function validates the customer JWT and booking ownership, then calls `qorz_partner_dispatch_targets` and sends FCM to eligible Hero devices. Do not call the Hero WebSocket dispatch URL from Customer.
- Dispatch enforces exact vehicle class matching and online/approved/active Hero eligibility.
- Never put Supabase service-role credentials in the Android app.

## Confirmed native gaps / defects
- Native data access currently requests `/api/mobile/supabase-config`, but that route is absent from the inspected `main` repository. This is the source of the visible “server configuration temporarily unavailable” error unless a separately deployed route exists.
- Native instant dispatch currently calls `https://hero.qorz.in/ws/dispatch`; this does not match the website's Edge Function dispatch contract.
- Native fare/area logic is not fully equivalent to the website; port the exact formulas and City/Outstation rules before release.
- Native map previously requested OSRM distance only and drew a straight line. It must use the returned full road geometry.
- Seat Sharing, customer Realtime booking updates, full trip lifecycle, payment/wallet, receipt, and customer push-token registration are not yet verified in native.
- Native Home UI work must not alter Splash/Login or other screens unless explicitly authorized.

## Release gate
Do not call the Customer app complete until:
- Release build succeeds and artifact is present.
- Customer sign-in and encrypted session persistence work on a physical device.
- Search, current GPS, pin, saved locations, OSRM road geometry and distance work.
- City/Outstation, all vehicle/service pricing, date/time and booking payload match the website.
- A real instant booking reaches the existing Edge Function and Hero dispatch; assignment/status updates appear from Supabase.
- Advance booking, cancellation, trip history, profile, notification, wallet/payment states are tested against backend truth.
