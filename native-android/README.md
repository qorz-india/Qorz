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

## Hero KYC and first-activation deposit
- Spare Drivers submit a camera-captured selfie, masked Aadhaar front/back, PAN, Driving Licence front/back, and bank account + IFSC.
- Cab Drivers submit the same identity set plus RC, insurance, Fitness Certificate, Road Tax and Permit.
- Full bank account numbers are stored in the private `hero_bank_details` table with RLS enabled and no anon/authenticated grants. The profile row and app expose only the account holder, IFSC and last four digits.
- Admin KYC review checks the Aadhaar, PAN and Driving Licence names after the Admin reads them from the documents. Names are normalized for case/spacing and must otherwise match exactly.
- Face score threshold is 50%. A score below 50% or an unclear image is sent to Admin Review, not automatically rejected. Admin can manually approve only after confirming the names match exactly and reviewing the identity.
- Vehicle document expiry dates are checked before Online duty. Expired or pending vehicle documents do not block Dashboard access; they block Online duty.
- The first Online activation requires one Cashfree payment of ₹350. The database enforces one deposit per Hero. The deposit is refunded into the Hero recharge wallet after 15 days by an active Supabase pg_cron job that runs every five minutes.
- Cashfree activation payment uses the existing `CASHFREE_CLIENT_ID`, `CASHFREE_CLIENT_SECRET`, and `CASHFREE_ENVIRONMENT` Vercel variables.
- Admin endpoints: `/api/admin/partner-documents` and `/api/admin/hero-kyc-review`. Hero endpoints: `/api/partner/native-document-upload`, `/api/partner/native-kyc-details`, and `/api/partner/activation-deposit`.

**Verification note:** The current Admin flow applies the 50% threshold to a face-match score entered by an authorised Admin. It does not perform unattended biometric comparison or OCR itself; an approved face/OCR verification provider and credentials are required before that part can be automated.
