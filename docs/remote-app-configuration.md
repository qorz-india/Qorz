# QORZ Remote App Configuration

This endpoint and table are the backend foundation for remotely changing **allowlisted presentation and non-critical operational settings** without rebuilding an installed app.

## Endpoints

- `GET /api/app-config` — requires a valid Supabase access token; returns the allowlisted configuration and per-key version.
- `PUT /api/admin/app-config` — requires an authenticated Admin/Super Admin; body: `{"key":"customer_presentation","value":{"...":"..."}}`.

Allowed keys: `customer_presentation`, `partner_presentation`, `customer_notifications`, `partner_notifications`, `operational_notices`.

Payloads are capped at 16 KiB. Keys that could override fares, prices, commissions, payments, matching, dispatch, eligibility, booking, OTP, radius, vehicle or subscription behavior are rejected. Secrets must never be stored here. Admin updates are written to `qorz_admin_audit_log`.

## Native client integration still required

The native apps must explicitly fetch this endpoint with their current Supabase access token, parse only settings they already support, cache the last-known-good response, and refresh on app resume. A failed request must not block startup or replace the last-known-good config. Never use remote config to change booking/fare/payment/OTP rules.

The current repository's standalone Flutter Customer and Kotlin Hero deliverables are maintained separately from this Next.js backend tree. This PR therefore does not claim that already-installed APKs can consume the endpoint yet. Client integration and device validation are separate required steps.

## Release safety

The migration is not applied to production and neither API nor app is deployed by this PR. Merge/release and production migration are separate approvals.
