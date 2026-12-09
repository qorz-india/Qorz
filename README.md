# QORZ Platform

QORZ is a ride and driver-services platform built with Next.js, React, Supabase and PostgreSQL.

## Applications

- **Customer** — booking requests, account and phone verification, booking history, live booking status and customer notifications.
- **Partner** — driver/partner onboarding and KYC, availability, booking discovery, accept/decline, trip workflow, navigation/map view, earnings and booking alerts.
- **Admin** — booking and account operations, partner approval, business settings, SOS review, notifications, wallet operations and audit records.

The Partner app is the driver/service-partner application. Customer, Partner and Admin experiences are served by the Next.js application under `/`, `/partner` and `/admin`.

## Technology

- Next.js 15, React 19 and TypeScript
- Supabase Auth, PostgreSQL, Row Level Security and server-side API routes
- Supabase Edge Function `notify-partner-booking` for Partner booking push
- Firebase Cloud Messaging for native Partner booking alerts
- Capacitor packages are present in the web project; the standalone Kotlin/Jetpack native Android application is a separate deliverable and is not included in this repository tree.

## Local development

Requirements: Node.js 20 or newer.

1. Install dependencies with `npm install`.
2. Configure the Supabase and service-provider environment variables used by the application in a local `.env.local` file.
3. Run `npm run dev`.
4. Open `http://localhost:3000`.

Build verification: run `npm run build`. The build script runs `prebuild` first to generate the Partner booking alert audio asset.

## Supabase and deployment notes

- Database migrations are stored in `supabase/migrations/`; apply them in version order and check the remote migration history before applying any migration manually.
- The current QORZ database migration renames non-auth business tables and adds QORZ-named RPCs. Legacy compatibility views/functions are retained during rollout to avoid breaking older clients.
- WhatsApp/SMS OTP table names, RPC names, provider template identifiers and HMAC namespaces are integration identifiers. Do not rename them unless the authentication provider configuration and every caller are migrated together.
- The Edge Function requires the Firebase service-account secret in Supabase. Keep private keys and service-role credentials out of Git and browser bundles.
- The Firebase project/app identifiers in `firebase/google-services.json` refer to an existing Firebase registration. Replace them only after a matching QORZ Firebase app and configuration are provisioned.
- Production deployment is a separate release step. Run the build and integration checks first; do not deploy as part of local verification.

## Release checks

Before a production release, verify:

- Customer and Partner authentication, OTP delivery and callback/redirect flows.
- Customer booking creation, cancellation and booking history.
- Partner availability, matching, accept/decline, arrival OTP and trip completion.
- Push delivery and full-screen Partner booking alert behavior in foreground and background.
- Admin authorization and booking, partner, wallet, notification and SOS operations.
- RLS policies, API authorization, environment secrets, privacy/terms content and payment gateway webhooks.
- Android package IDs and Firebase registrations for the intended native APKs.

## Branding

Use **QORZ** for all customer-facing brand references. Preserve legacy authentication and external provider identifiers until their integrations are migrated safely.
