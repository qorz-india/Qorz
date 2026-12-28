# QORZ Admin Control Centre — audit and release gates

## Verified against connected Supabase metadata and GitHub source
- Admin root rewrite fixed on this branch; do not rewrite /api, /_next or nested routes.
- Business settings accepts admin and super_admin; existing role assignment restricted to existing authorised admins and self-demotion blocked.
- Hero recharge/withdrawal dashboard reads separate canonical wallet/history tables, never aggregates a truncated sample as business totals.
- Manual payment editing disabled in the admin UI. Existing server and database write paths still require a security review.
- No production deployment or financial mutation has been performed.

## Critical release blocker: database authorization
Live policy inspection found:
- Bookings ALL/UPDATE admin policy checks only role=admin. This may exclude super_admin and must not be broadened without reviewing all overlapping policies.
- Bookings customer UPDATE policy checks ownership, not column-level immutability. Assigned driver UPDATE policies similarly lack explicit field-level restrictions. PostgreSQL RLS is row-level, not column-level.
- Driver profile owner UPDATE policy permits own row; sensitive approval/block fields need server-only mutation or column grants.
- Customer owner UPDATE policy permits own row; block status must be protected.
- Browser Admin directly reads/writes Supabase. Move sensitive writes to authenticated server APIs with narrow allowlists, audit and idempotency before changing RLS.
- Do not apply blanket column revocations: existing app workflows need an inventory and migration plan first.

## Finance release gates
1. Verify Cashfree sandbox order creation, webhook signature, idempotency, paid-order reconciliation, recharge ledger uniqueness.
2. Verify payout beneficiary ownership, available balance reservation, failed payout reversal and duplicate webhook handling.
3. Never mark booking paid from an arbitrary browser-supplied value. Use verified gateway evidence or audited manual adjustment with dual approval.
4. Reconcile gateway order IDs against recharge_history and cashfree_payment_orders using test data first.
5. Verify refund source and prevent duplicate credit across gateway refund and internal wallet refund.
6. Never mix legacy driver_wallets with recharge_wallet or withdrawal_wallet without an explicit accounting mapping.

## KYC and access
- Test Hero registration phone OTP separately from login OTP; verify role selection, profile submission, required documents, expiry and name matching.
- Verify signed document URLs and access control for customer, Hero, support, admin and super_admin.
- Direct approval override and permanent account deletion require explicit authorization, audit and recovery procedure.
- Admin role changes currently involve Auth metadata and DB writes separately; implement transactional role source-of-truth / reconciliation before release.

## Operations release gates
- Test admin root, /admin, /api/admin/*, /_next assets and customer/hero host routing on preview.
- Test booking assignment concurrency, cancellation, seat sharing inventory and announcement editing cutoff.
- Test pagination beyond dashboard limits; counts shown from limited arrays are not total business metrics.
- Implement true realtime or clearly label snapshots; test offline/reconnect behavior.
- Test support ticket, service area, regional pricing, profit/loss and monitoring modules before declaring them complete.
- Run lint, typecheck, build, authenticated browser tests, negative authorization tests and sandbox-only financial tests.
