# QORZ Hero Native Android — Website Parity Reference

Source of truth (branch: `native-android-partner`):
- `app/partner/page.tsx` (Partner web app logic and screen composition)
- `app/partner/partner.css` (visual system; final override sections take precedence)
- `app/partner/layout.tsx`
- `app/partner/manifest.ts`
- `public/partner-map.html`
- `public/qorz_main_logo.png`
- `public/sounds/qorz_booking_tone.mp3`

This document records source-verified scope. It is not a claim that the native implementation is complete.

## Visual parity baseline

The final CSS overrides are authoritative, not the earlier legacy declarations:
- App canvas: `#f5f6f8`; primary text: `#202833`.
- Auth canvas: `#fff8f1`.
- Header: white, 58px on compact phone layout, with 1px pale grey bottom border.
- Header brand uses the QORZ main logo; the final header is the logo + online/offline duty switch + notification bell.
- Compact phone content shell: 12px horizontal padding, scrollable content area.
- Bottom navigation: white, five equal tabs, minimum 62px plus Android safe-area inset.
- Main panels: white, thin pale-grey border, rounded corners; compact phone padding 14px.
- Accent orange used in final screen styling: `#e76523` and related gradient accents `#ff8a32`, `#e94d17`.
- Typeface: DM Sans (web source imports Google Fonts). Native must bundle a metrically compatible font or verify the closest supported equivalent; default system font is not parity.
- Final viewport is a fixed full-screen app shell with internal vertical scrolling. Native must respect status/navigation bars and safe areas rather than add a browser-like extra footer.

## Screen inventory from source

### Entry and account gates
1. Auth loading state.
2. Native permission setup gate (location always, notifications, unrestricted battery, overlay, full-screen intent; includes Samsung Never Sleeping Apps guidance).
3. Partner sign-in: +91 mobile number, WhatsApp OTP send/resend and verify, link to create account.
4. New-account OTP verification state.
5. Partner KYC/profile completion form.
6. Approval-pending state with refresh and sign-out.
7. Completed-trip bill detail state.

### Main shell
Persistent header:
- QORZ main logo.
- Online/offline duty switch.
- Notification bell with unread count.

Five bottom tabs:
- Home
- Earnings
- Rewards
- My Trips
- Account

### Home
- Greeting with partner first name and avatar initial.
- Live driver map using `/partner-map.html`, recenter control.
- Wallet warning when balance is negative.
- Three quick stats: today's completed trips, current-month estimate, active trips.
- Active/incoming booking surfaces and trip state.
- Incoming booking overlay: booking code, service, matched partner, requested vehicle/service, pickup/drop, optional area/trip type/AC/transmission/hours/days/rental package/included distance/extra charges/note, fare, distance, Reject and Accept; alert auto-stops after 30 seconds.

### Earnings and invoices
- Earnings hero with completed-trip estimate and month estimate.
- Wallet balance and online-blocked/negative-limit status.
- Recharge entry currently disabled pending payment gateway connection; minimum recharge shown as ₹100.
- Negative wallet limit: down to -₹200; below -₹200 online access is blocked.
- Wallet transaction history.
- Invoices tab filters subscription/lead-fee/commission transactions and supports invoice download.

### Rewards
- Completed trip count and milestones at 1, 10 and 50 completed trips.
- Rewards/incentives are informational until enabled by Admin.

### Trips
- Filters: Active, History (completed/cancelled), All.
- Trip cards include booking code/status, pickup/drop, partner vehicle/driver type, requested service/vehicle, fare, scheduled time.
- Action buttons depend on booking status.

### Account
Menu items:
- Personal profile
- Vehicle & work details
- Documents & verification
- Notifications
- Help & support
- Settings
- Sign out

Detail screens show profile contact information, vehicle/gear details, licence and approval state, notification empty state, help topics, and booking-alert preferences.

Settings:
- QORZ Kalimba Booking Tone (default) or choose custom phone audio.
- Vibration on/off.
- Tone volume slider.
- Do Not Disturb access.
- Play Tone Preview.
- Location requirement, OpenStreetMap provider, English language.

## Verified business logic that native must preserve

- Authentication uses existing endpoints:
  - POST `/api/auth/phone-lookup` with `{ phone, accountType: "partner" }`
  - POST `/api/partner/whatsapp-otp/send` with `{ phone }`
  - POST `/api/partner/whatsapp-otp/verify` with `{ phone, otp }`
  - Verification returns a Supabase session; website installs it with Supabase Auth `setSession`.
- Supabase profile table: `driver_profiles`; booking table: `bookings`; wallet tables: `driver_wallets`, `wallet_transactions`.
- Open jobs RPC: `qorz_partner_open_bookings`.
- Booking accept RPC: `qorz_partner_accept_booking`.
- Booking decline RPC: `qorz_partner_decline_booking`.
- Driver online/offline state, GPS, trip GPS points, booking state changes, wallet state and push token registration must remain consistent with the website.
- Trip completion uses actual GPS points, calculates fare from service/area/vehicle rules, updates booking to completed, and generates a trip bill PDF. Route deviation greater than 20% is reported to Admin through `qorz_report_route_deviation`.
- Active trip statuses include `accepted`, `driver_arrived`, `in_progress`.
- Booking alert uses the exact source asset `/sounds/qorz_booking_tone.mp3`; keep this audio unchanged. It loops with vibration and must stop on accept/reject/timeout/cancel/expiry.
- Push tokens are stored in `partner_push_tokens`.
- Map source is `public/partner-map.html`; routing/ETA source uses OSRM.

## Native acceptance criteria

- Recreate each screen in Jetpack Compose; do not embed the website in a WebView.
- Use actual QORZ image assets, not text approximations of the logo.
- Match screen dimensions, spacing, type metrics, border widths, radii, colors, icon shapes and interaction states against screenshots captured from the live Partner website at the same viewport size.
- Implement every source screen and action; do not ship placeholder buttons or simulated success.
- Verify backend auth, KYC upload, approval, presence, booking alerts, accept/reject, trip lifecycle, GPS, wallet, invoice, settings, notifications and sign-out.
- Build and install a debug APK, run the screen-by-screen parity checklist, then produce the final APK only after all required tests pass.

## Current implementation status (honest baseline)

The existing `MainActivity.kt` is only an initial scaffold: a text-only splash and a placeholder phone/OTP form. Login is not connected to the endpoints. No other website screen or native background feature has been implemented or parity-tested yet.
