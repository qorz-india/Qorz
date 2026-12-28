# Admin Phase 1 staging verification gate

Status: blocked, not release-ready. Checked 2026-12-28 against branch head 691930c208a450cbbf6ca90c498485fdad315b58.

## Evidence

- `supabase/tests/admin_phase1_rpc_regression.sql` defines three pgTAP assertions: manual booking structural guards, invalid booking rejection, and KYC structural guards. Structural checks do not demonstrate concurrency, authorization, or end-to-end behavior.
- Read-only catalog query against the connected qorz database returned no public functions named `admin_create_direct_booking` or `qorz_admin_decide_partner`. The remote migration history does not list a Phase 1 migration for these RPCs. No Supabase development branches were returned. This does not establish that the code is absent from the Git branch; it establishes that the connected database is not verified for these exact RPCs.
- GitHub commit workflow lookup returned no push or pull_request runs for the checked head. This is not proof that a build passed or failed.

## Release gate (isolated staging only)

1. Identify the authoritative migration and server route for each RPC; compare remote and branch definitions before applying anything.
2. Provision an isolated test database; apply migrations in order; run `supabase test db` and archive TAP output and migration versions. Never use live customer data as fixtures.
3. Test manual booking with a dedicated admin, non-admin, customer and Hero test identities. Assert unauthorized callers cannot create; concurrent duplicate requests create exactly one booking and audit record; changed payload with the same request ID rejects; transaction failures leave no partial booking/audit; distinct requests behave as specified. Verify server-generated actor and booking identifiers.
4. Test Hero KYC authorization, row locking, mandatory documents, name/expiry mismatch and override audit. Verify Customer and Hero authentication routes and credentials remain separate.
5. Test feature control defaults and unauthorized writes; booking status transitions and duplicate cancellation; refund idempotency and no double credit; wallet ledger reconciliation; exact billing rules (Auto zero commission, Cab subscription, Spare Driver 5% commission); admin role boundaries and immutable audit evidence.
6. Run application build, type checks and route tests with documented commands and capture exit codes. Record environment and commit SHA. Do not deploy or enable financial mutations without independent verification and explicit release authorization.

## Required evidence before sign-off

- Staging project reference (not a secret), migration versions, test output, CI run URL, build output, and reviewer decision.
- No production schema changes, payments, refunds or deployments were performed as part of this verification.
