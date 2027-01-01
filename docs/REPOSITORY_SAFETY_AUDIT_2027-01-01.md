# QORZ Repository Safety Audit — 2027-01-01

## Scope and safety
This audit branch is based on `main` at `8deafebc46902b094e04d982ed9c94af898ca48e`.
Audit branch: `chore/qorz-repo-audit-20270101`.

This document records observations only. No production files, database, deployment configuration, APK, or existing branch was changed by the audit.

## Verified repository structure
- `main` contains the Next.js website/admin application (`app/`, `lib/`, `public/`), Supabase assets (`supabase/`), Cloudflare and company-site directories.
- The standalone Kotlin Hero app exists on `native-android-partner` under `native-android/`; its build workflow is `.github/workflows/native-android-partner.yml`.
- The full Flutter Customer app exists under `flutter-customer-app/` on `flutter-customer-fcm-work`; its workflow is `.github/workflows/flutter-customer-app.yml`.
- A second, smaller Flutter project exists under `flutter-customer/` on `flutter-customer-fcm-work`. Its separate workflow `.github/workflows/flutter-customer.yml` builds that project, so the repository currently has two Customer Flutter project directories and two distinct APK workflows. They must not be conflated or removed until feature/commit lineage is reconciled.
- The Hero and Customer branches include website/API and Supabase changes in addition to their mobile app changes; they are not isolated app-only branches.

## Branch divergence
GitHub compare results:
- `main` vs `native-android-partner`: diverged; Hero branch is 759 commits ahead and 257 behind.
- `main` vs `flutter-customer-app`: diverged; Customer branch is 1,010 commits ahead and 257 behind.
- `flutter-customer-fcm-work` is 7 commits ahead of `flutter-customer-app`, with no commits behind.
- `feat/hero-booking-and-document-push-20270101` is 51 commits ahead and 9 behind `main`.
- `feature/qorz-three-app-platform` is only 8 commits ahead but 160 behind `main`.
These histories cannot safely be consolidated by a blind merge or by copying one branch over another.

## Workflow and release risks to investigate
1. `main` contains two production deployment queue workflows: `qorz-production-deploy-queue.yml` (push to main can deploy) and `qorz-production-deployment-queue.yml` (scheduled/manual queued deployment with a hard-coded branch/SHA). Their triggers, purpose, and interaction must be reconciled before editing either.
2. The native Hero workflow's Gradle build file configures the release build to use the **debug signing config**. This is not proof of the currently distributed APK's signing status, but it means this workflow must not be represented as producing a production-signed APK until signing is verified and corrected through an approved release configuration.
3. The same Hero Gradle file contains a preBuild resource task that converts PNG/JPEG resources to WebP at quality 90 and deletes the staged originals. This is a quality-changing image transformation. It must be removed/disabled in a safe code change before using this workflow for future builds, while preserving original source assets exactly. Do not recompress, resize, or otherwise alter images.
4. The full Customer workflow builds `flutter-customer-app/`; the other Customer workflow builds `flutter-customer/`. The latter is not the same app and should be traced before any workflow/folder retirement.
5. The Hero workflow checks out branding from multiple branches (`main` and `flutter-customer-app`), creating cross-branch build dependencies that need to be made explicit and reproducible.
6. The current root README says the standalone Kotlin app is not in the repository tree, while the Hero branch does contain it. Documentation is inconsistent with branch state.

## Backend migration safety
- Supabase migration sets differ between main, Hero and Customer branches.
- Hero branch includes seat-sharing, KYC/deposit enforcement, private bank storage, and wallet/rating migrations not all present in main.
- Customer branch includes booking-flow controls, scheduled booking dispatch, pg_net enablement, and cancellation migrations not all present in main.
- Migration filenames and meanings differ in places (including booking ratings). Do not overwrite migration history or rename already-applied migrations. Compare SQL bodies and the remote migration ledger before proposing a canonical ordered set.
- Supabase project configuration and Edge Functions also vary by branch. No live Supabase operation was performed.

## Non-destructive next steps
1. Inventory every branch, PR, workflow and latest successful APK/web build; identify the exact production source refs.
2. Compare complete app trees and commit histories; map duplicate paths by content hashes and actual workflow references.
3. Compare all Supabase migrations and Edge Functions; verify database migration ledger before proposing changes.
4. Create a new integration branch and reorganize only after the source-of-truth map is approved internally by evidence.
5. Run web build, Flutter analyze/tests/ARM64 build, Kotlin Gradle tests/build, backend checks and workflow validation on the integration branch.
6. Keep existing refs intact until verified builds and functional checks pass. Production merge/deploy and irreversible branch deletion remain separate approval steps.

## Current action status
- Created the audit branch.
- Read-only branch comparisons and selected source/workflow inspections completed.
- No source restructuring, deletion, production deployment, APK publishing, or live database modification performed.


## Follow-up findings (verified by source inspection)
- The Hero Gradle release config currently uses `signingConfigs.getByName("debug")`. Production signing must be configured and verified separately before release distribution.
- The Hero Gradle file's raster conversion task used `cwebp -q 90` and deleted the staged PNG/JPEG originals. This reduces image fidelity in built resources. A non-production safety patch has been committed on `fix/hero-preserve-original-image-assets-20270101` (commit `cce0b2b8977e6c27083fed90e97baece4718a07d`) to remove that conversion task and let Android consume original source resources. The patch is isolated, one file only, and has not been merged or deployed. It still requires a CI build/test before adoption.
- Customer launcher generation uses PNG output with Pillow's `optimize=True`; that is lossless PNG encoding, not lossy recompression. It is not the same issue as the Hero WebP quality-90 conversion.
- Customer README describes `flutter-customer-app/` as a splash/login-only isolated app, but the actual source tree contains a full Home/booking app. Its README is stale and must be corrected only after source-of-truth branch is chosen.
- `flutter-customer/` README explicitly says it is a migration scaffold and not release-ready; it lacks production parity and should not be treated as the primary Customer APK source.
- The root README on main says standalone Kotlin is not included, while Hero branch contains `native-android/`. Documentation should be aligned after the app source is integrated.
- Booking ratings migration definitions are materially different:
  - main's `20261231145824_create_booking_ratings.sql` grants authenticated participant SELECT and denies authenticated writes.
  - Hero/Customer `20261231063000_booking_ratings.sql` adds a 500-character comment constraint and booking index, enables RLS, revokes access from public/anon/authenticated, and grants service_role.
  - Hero feature branch adds an additional idempotent constraint migration `20270101091000_booking_ratings_access_and_constraints.sql`.
  These are not interchangeable migration files. The live Supabase migration ledger and current schema must be checked before deciding which migration is already applied or which follow-up is required.
- `feat/hero-booking-and-document-push-20270101` modifies the Partner booking notification function to add realtime dispatch to `https://hero.qorz.in/ws/dispatch` and retain FCM delivery. This is a backend behavior change that must be reviewed against the deployed API and Hero app deduplication behavior before integration.
- Backend API/Edge Function check workflows are present on the Hero feature branch but have branch-specific triggers; they do not automatically protect every integration branch.

## Current action status (updated)
- Read-only comparisons and selected source inspections expanded to Hero, Customer, main, and Hero backend feature branch.
- Created a separate non-production Hero image-preservation patch branch; no production branch changed.
- The audit branch contains this report. No merge, APK release, production website deployment, or live Supabase modification has been performed.


## Source-size and branch inventory findings
- Repository branch search returned 54 branches (including the two new audit/safety branches). Branch cleanup should be based on PR/commit ancestry and build references, not names or age alone.
- The Hero `MainActivity.kt` is 4,722 lines and combines authentication/session, payments, dashboard/trip actions, map/POI, seat sharing, registration and UI. It is a strong modularization candidate, but splitting it is high-risk and must be behavior-preserving with compile/test checkpoints.
- Customer `home_screen.dart` is 4,588 lines and combines booking flow, scheduling, search, tracking, billing, rating, profile, support and navigation. It should be decomposed by feature after dependency mapping and baseline tests.
- Website `app/page.tsx` on main is 3,839 lines and combines customer web booking UI and business logic. It also needs staged extraction into feature components/hooks/services, not a wholesale rewrite.
- Customer `customer_data_service.dart` is 500 lines and already provides a useful service boundary; preserve its API contract while extracting additional services.
- A first source-size inventory has been added to this audit. No large source file has been split yet; doing so before baseline tests would risk changing app behavior.


## Hero user-upload image compression clarification (2027-01-01)
The Hero app intentionally compresses user-uploaded KYC/profile images to control storage. This is separate from build-time compression of bundled app artwork and must be preserved.

Verified on `native-android-partner`:
- `QorzDocumentUploadButton.kt` sends both selfie and document images through `QorzImageCompressor` before upload.
- Selfies target 300 KiB, maximum dimension 1600 px, minimum JPEG quality 78.
- Documents target 700 KiB, maximum dimension 2200 px, minimum JPEG quality 82.
- Compression starts at JPEG quality 92 and lowers quality in steps of 4 until the target size is met or the minimum quality is reached.
- The selected document's EXIF rotation is applied; the selected image is read once and capped at 40 MiB before decoding.
- Selfie capture currently uses Android `TakePicturePreview()`, which supplies a camera preview bitmap rather than a full-resolution camera capture. This is a separate quality/UX consideration; do not change it without testing the intended selfie flow.
- The separate build-time raster-to-WebP conversion in Gradle affects bundled app resources, not this KYC upload compressor.

The non-production branch `fix/hero-preserve-original-image-assets-20270101` is exactly one commit ahead of `native-android-partner`, and its only changed file is `native-android/app/build.gradle.kts`. The KYC compressor source is unchanged. Keep the two image pipelines separate: preserve KYC upload compression; preserve bundled UI/branding source image quality.


## Supabase migration reconciliation — source-level comparison (2027-01-01)
Migration directory inventory (GitHub branch trees; source-level only):
- `main`: 29 SQL migrations.
- `native-android-partner`: 23 SQL migrations.
- `flutter-customer-app`: 23 SQL migrations.
- `feat/hero-booking-and-document-push-20270101`: 32 SQL migrations.

Important differences verified by reading complete migration bodies:
1. **Booking ratings are not interchangeable.** Main's `20261231145824_create_booking_ratings.sql` grants authenticated participant SELECT and denies authenticated writes. Hero/Customer's `20261231063000_booking_ratings.sql` adds a 500-character comment constraint and booking index, revokes all privileges from public/anon/authenticated, and grants service_role. The Hero feature branch adds `20270101091000_booking_ratings_access_and_constraints.sql`, which repeats the table/index definitions idempotently and adds the comment constraint if missing. This access-model difference must be reconciled with the actual API's service-role usage and live grants; do not apply both variants or infer live state from branch files.
2. **Seat-sharing is present on Hero and Customer branches, not main.** The first migration adds route geometry, stops, capacity constraints, and a booking RPC. The second replaces the RPC to validate pickup/drop-off order against the published stop list. Both files are required in timestamp order for the intended final behavior.
3. **Customer booking-flow controls are only in the Customer branch set.** `20261222120000_customer_booking_flow_controls.sql` enforces cancellation reasons and adjusts eligible dispatch; `20261222133000_scheduled_booking_dispatch.sql` creates service-role-only dispatch tracking and scheduled dispatch target logic; `20261222140000_enable_pg_net_scheduled_dispatch.sql` enables pg_net and schedules the cron invocation. `20261227120000_customer_cancellation_without_reason.sql` subsequently changes the cancellation function/trigger policy to allow blank reasons while retaining the pre-arrival cutoff. Migration order is behaviorally significant.
4. **Hero KYC/deposit additions are branch-specific.** Hero adds `20261218143000_hero_kyc_deposit_refund_enforcement.sql` and `20261218150000_hero_bank_details_private_storage.sql`; the latter migrates full bank details into a service-role-only table and nulls the profile-row account number. These are operational/data-movement migrations and must not be omitted from any consolidation plan.
5. **Feature branch includes additional operational changes** (Hero booking/document push, presence-sync guard, Customer booking-status push, ratings access/constraint follow-up) not in the current main migration directory. They require corresponding Edge Function/API/app compatibility review before selection.

No live Supabase migration ledger, schema, grants, Vault secrets, cron jobs, or Edge Function deployment state was read or changed during this source-level comparison. Before any migration consolidation or application, obtain the live migration ledger and inspect current schema/function definitions; never replay a migration solely because its filename is absent from another branch.


## Backend API / Edge Function compatibility checks
- The `app/api/booking-rating/route.ts` implementation is identical on `main`, `flutter-customer-app`, and `native-android-partner`; it verifies the bearer token and performs all rating table operations through a service-role client. This supports the service-role-only table grant model used by the Hero/Customer ratings migration, but does not by itself prove that model is deployed.
- The Hero feature branch extends the rating route with lifetime rating summaries and a 500-character comment cap. However, its GET/POST eligibility logic no longer checks `payment_status = 'paid'` for Hero ratings, whereas main requires paid status for Hero GET eligibility and rejects Hero POST until payment is paid. This is a material business-rule difference; retain the stricter main behavior unless the user-approved product rule explicitly changes it. Do not silently take the feature route wholesale.
- The scheduled booking Edge Function `supabase/functions/dispatch-scheduled-bookings/index.ts` is present on `flutter-customer-app`, but absent from the inspected main, Hero, and Hero feature branch refs. Its paired SQL migrations and cron schedule are therefore not a self-contained deployable unit on those other refs.
- The Hero feature branch's `notify-partner-updates` function authenticates an internal secret via `qorz_validate_scheduled_dispatch_secret`, sends FCM booking/document-expiry notifications, and uses a service-role event table for deduplication. Its matching migration creates the event table and trigger/cron. This must be reviewed alongside the Hero app's push handling and the live deployed function; the source-level presence alone does not establish runtime deployment.
- The scheduled-dispatch function uses the internal secret RPC, then invokes `notify-partner-booking` for each due booking using the service-role key. The SQL cron migration calls it with Vault-backed URL/key/secret. These components must be versioned/deployed together with their SQL prerequisites.

No Edge Function deployment, API request, production endpoint, or live database state was changed or queried in this comparison.


## Pull request and CI snapshot (2027-01-01)
The following PRs were checked directly; all four were still open and unmerged at the time of inspection:
- PR #61 Hero launcher/MapLibre navigation — Hero Native Android Build completed successfully for head `fc01b95ca498aabfc55cc4056f017fb99b7a439c`.
- PR #62 Customer Android launcher icon packaging — QORZ Flutter Customer App completed successfully for head `134d6bb8e4500dddaf6377f7aefccea83cd26124`. This is the Customer launcher-icon fix and remains a priority item; CI success is not a production merge or a device-install verification.
- PR #63 Native Customer image-quality/APK optimization — QORZ Customer Native Android Build completed successfully for head `c29598c50ac7e99af95756564a493fc8db94d919`.
- PR #64 Flutter Customer Firebase push — both QORZ Customer Flutter Build and QORZ Flutter Customer App completed successfully for head `143b14605257a72e7cb8fbd5323f8dd418ae2a4c`.

These checks establish CI completion only. They do not establish production deployment, live backend compatibility, APK installation/launcher rendering on a physical device, or approval to merge. Preserve PR #62 as the first Customer-app launcher item in the integration sequence.


## Focused Booking Ratings, Scheduled Dispatch, KYC and Bank review (2027-01-01)

### Booking ratings
- Main app/api/booking-rating/route.ts verifies the user session, verifies booking participation, allows rating only after completion, and additionally requires payment_status = 'paid' for Hero ratings. The feature-branch route removes that paid-status condition from both GET eligibility and POST acceptance. Keep the paid-status gate unless the product owner explicitly changes the rule.
- The feature-branch lifetime summary reads every rating row in pages of 1,000 and returns a default average of 5 when there are no ratings. The UI must display the count alongside the average so a default empty score is not mistaken for a real customer rating. A future database aggregate/RPC is preferable to loading an unbounded rating history on every request.
- The API uses service-role reads/writes; the matching database migration must use service-role-only access, with live grants verified before deployment.

### Scheduled booking dispatch — confirmed integration defect
- The Customer scheduled worker calls /functions/v1/notify-partner-booking using the service-role key as its bearer token.
- The inspected notify-partner-booking implementation requires a real customer session via auth.getUser(), then verifies the booking belongs to that customer. A service-role key is not a customer session, so this internal call cannot pass that authentication step.
- Even if authentication were bypassed, notify-partner-booking explicitly returns without sending when booking.scheduled_at is non-null. The scheduled worker only selects rows with non-null scheduled_at. Therefore the two functions currently have incompatible contracts: scheduled dispatch invokes an immediate-booking-only, customer-authenticated function.
- The scheduled worker records each downstream HTTP status in its JSON response but returns HTTP 200 even when one or more downstream notifications fail. A cron caller can therefore see a successful HTTP response while zero Hero notifications were sent.
- Migration 20261222133000_scheduled_booking_dispatch.sql creates the service-role-only scheduled_booking_dispatch_attempts table, but the inspected worker does not write to it. The retry/deduplication behavior must be explicitly implemented and tested; do not assume the table alone prevents repeated notifications.
- The dispatch target RPC's allowed window is scheduled_at from 30 minutes in the past through 10 minutes in the future, while the worker uses the same window. Confirm this is the intended late-arrival policy with the booking product rules before changing it.
- Required fix: establish a dedicated internal scheduled-dispatch contract (authenticated with the existing Vault-backed secret, never by pretending a service-role key is a customer JWT), permit only unassigned requested/searching scheduled bookings inside the approved window, implement atomic per-Hero claim/retry behavior, preserve immediate booking behavior, and report partial failures accurately. Verify both FCM and realtime delivery paths and Hero-side deduplication.

### Hero KYC and bank details
- The KYC upload endpoint authenticates the Hero, enforces document-type and size limits, and uploads to the private document/photo buckets using the already-compressed image bytes. Preserve the client-side KYC compression pipeline.
- Upload validation currently checks the declared MIME type and decoded byte length, but does not verify the actual image file signature/content matches the declared MIME type. Add server-side content sniffing and safe image decoding before treating this as a trusted KYC image.
- Document upload writes the Storage object, then updates driver_profiles, then separately updates partner_applications. If the final update fails, the endpoint returns an error although the file/profile state may already have changed. This partial-failure path needs reconciliation/rollback or an idempotent state transition.
- The private-bank migration moves the full account number into hero_bank_details and nulls driver_profiles.bank_account_number, but retains bank_account_holder and bank_ifsc on driver_profiles. The bank-details API also continues writing holder name and IFSC to the profile row. Those are still bank details and may be exposed by any profile query/policy that reads those columns. Audit all profile readers and RLS before deciding the safe removal/compatibility plan; the private table should be the sole source for full bank details, with only explicitly approved masked fields exposed.
- The admin KYC review endpoint reads bank details from the private table, but also selects the holder, last four digits and IFSC from driver_profiles. It requires the bank review flag and private record for final approval. Align this endpoint and all profile consumers with the chosen private-storage model.
- The bank-details endpoint performs separate writes to hero_bank_details, driver_profiles, and partner_applications. A later failure can leave inconsistent verification state. These writes should be moved behind one transactional database RPC with validated input and audited admin status transitions.
- The KYC review route has multiple state transitions (document, identity, manual identity decision, vehicle, final approval). Build explicit transition tests for spare-driver vs cab-driver requirements, changed bank details, missing/expired vehicle documents, rejected/re-uploaded documents, and admin approval; do not loosen eligibility gates.

### Verification boundary
- These are source-code findings only. No live Supabase schema, migration ledger, Vault secrets, Storage policies, cron job, deployed Edge Function, or production endpoint was read or changed.
- No production branch, live DB, deployment, or APK was modified by this focused review.


### Follow-up implementation status (2027-01-01)
- Created draft PR #65 (base `flutter-customer-app`) from `fix/qorz-scheduled-dispatch-20270101`. It contains the scheduled internal-secret path, preserves customer-session authorization for immediate requests, adds scheduled-window checks, a per-Hero atomic claim/cooldown RPC, retry cleanup after FCM failures, and returns non-2xx when a booking dispatch has partial failures.
- PR #65 is draft and unmerged. Its Flutter Customer workflow started (run 595) but this workflow builds the Flutter app and does not type-check or integration-test the changed Supabase Edge Functions or SQL migration. Treat this as a preliminary CI signal only.
- The new claim migration depends on `scheduled_booking_dispatch_attempts` and `qorz_validate_scheduled_dispatch_secret` already existing from `20261222133000_scheduled_booking_dispatch.sql`; deployment order is mandatory. No migration has been applied.
- Remaining scheduled-dispatch acceptance tests: cron gateway auth using the actual project key type; valid/invalid Vault secret; immediate booking still requires a customer JWT; scheduled booking in/out of time window; spare-driver and cab-driver target eligibility; concurrent cron invocations; one and multiple FCM tokens per Hero; invalid/expired FCM tokens; partial send failure and retry; booking accepted during dispatch; Hero app foreground/background/terminated delivery and deduplication.
- Bank-data privacy follow-up: the current private-bank migration only nulls `driver_profiles.bank_account_number`. The bank API still writes account-holder name, last four digits and IFSC to `driver_profiles`; the admin KYC route also selects these columns in addition to reading the private `hero_bank_details` record. These fields should be removed from the profile row only after every profile consumer/UI is audited and migrated to an explicitly authorized private-data response. Do not apply a cleanup migration until that compatibility audit is complete.
- KYC upload follow-up: endpoint still trusts the client-declared MIME type without checking JPEG/PNG/WebP file signatures. It updates Storage, `driver_profiles`, and `partner_applications` as separate operations; failure in the final write can leave partially updated state. Add strict base64 and image-signature validation, and make the KYC state transition transactional/idempotent after reviewing the existing schema and app expectations.


### Draft implementation branches and current CI snapshot
- PR #65 `fix/qorz-scheduled-dispatch-20270101` (latest head `ed0b0f697c386c5b91cbfccb22a2bdd05732c48f`) is still draft/unmerged. It now also distinguishes dispatched vs skipped bookings and catches per-token FCM network errors so failed Hero claims can be released for retry. The earlier PR workflow run 595 was in progress on an earlier head; no completed CI result has been established for the latest head.
- PR #66 `fix/qorz-booking-ratings-20270101` (head `8446ed5a1bd8dfcd924d3ceb8a8f936a3bb53932`) is draft/unmerged. Its Customer Flutter workflow run 596 was in progress at the latest check; that workflow does not test the Next.js API or SQL migration.
- PR #67 `fix/hero-kyc-image-signature-validation-20270101` (head `282e6a0a7b0edb3c92bff4804f4982dddf0e4788`) is draft/unmerged. No CI run was reported for this head at the latest check.
- All three PRs are isolated review proposals. No branch was merged and no production deployment or live Supabase change was made.


### Additional Hero Bank and KYC transactional proposals (2027-01-01)
- Draft PR #68 (`fix/hero-bank-details-transaction-20270101`) adds `qorz_save_hero_bank_details`: locks the Hero profile, upserts the full bank record in the private service-role-only table, resets review/approval state, and updates the partner application in one transaction. The API now calls this RPC instead of three independent writes. Existing holder/last-four/IFSC compatibility columns remain on `driver_profiles` pending a complete consumer/RLS migration; full account number remains null in that profile row.
- Draft PR #69 (`fix/hero-kyc-transactional-upload-20270101`, based on PR #67) adds `qorz_commit_hero_kyc_document`: commits document paths, profile KYC state and identity-related partner-application state atomically after Storage upload. If the database transaction fails, the API attempts to remove the just-uploaded Storage object and logs cleanup failures. Storage and PostgreSQL cannot share a single ACID transaction, so orphan-object reconciliation remains necessary.
- Draft PR #70 (`fix/hero-admin-kyc-atomic-transitions-20270101`) moves Admin document review and final approval into service-role-only RPCs. Final approval rechecks private bank details, identity/name match, all required review flags and uploaded paths, cab vehicle document status/paths/expiry dates, and preserves the spare-driver vehicle-document exemption. The remaining identity/manual identity/vehicle actions still require state-machine tests and transactional review where multiple tables are touched.
- All three PRs are draft/unmerged. No Supabase migration has been applied and no live data or deployment has been touched.

### Latest CI caveat
- PR #65 latest head `ed0b0f697c386c5b91cbfccb22a2bdd05732c48f`: Flutter Customer workflow run 598 was in progress. It does not validate the Edge Function/SQL changes.
- PR #66 head `8446ed5a1bd8dfcd924d3ceb8a8f936a3bb53932`: Flutter Customer workflow run 596 was in progress; it does not validate the API/SQL changes.
- PRs #67–#70 had no workflow runs reported for their current heads at the latest check. Do not infer correctness from absence of CI.


### Schema provenance and RPC compatibility review (2027-01-01)
- Inspected the complete supabase/migrations/ file list on native-android-partner: it contains the Hero KYC/deposit and private-bank migrations, but no migration that creates the foundational driver_profiles or partner_applications tables. The checked-in supabase/schema.sql is only a small additive schema fragment (it alters driver_profiles for active status and defines its enforcement trigger); it is not a complete schema snapshot.
- The new PR #68–#70 RPCs rely on existing column definitions and constraints, including JSONB document_review / profile_details, document-path columns, vehicle-expiry date columns, and a matching partner_applications row. Existing application code references many of these fields, which is useful evidence of intended names, but it does not prove their SQL types, nullability, check constraints, or deployed existence.
- Therefore the migrations in PRs #68–#70 cannot yet be certified as schema-compatible from this repository alone. Before merge/application, obtain a schema-only dump or inspect information_schema.columns, constraints, indexes, and function signatures from a non-production Supabase environment. Compare every RPC reference and cast against that authoritative schema, then run the migrations and rollback/retry tests in staging. Do not use production as the validation environment.
- PR #70's new atomic approval RPC and the existing Admin PartnerManagement flow do not express exactly the same document gate: the legacy PartnerManagement.decide() cab-driver path requires bank_proof_path and document_review.fields.bankProof, while the new Hero KYC RPC requires a verified bankAccount review flag plus a complete private hero_bank_details record. The current native document-upload endpoint's supported document types do not include bank_proof. Product/Admin must confirm whether private bank details replace a bank-proof document or whether both are required, then align all Admin approval surfaces; do not silently weaken either gate.
- PR #70's RPCs make document-review and final-approval writes transactional, but the separate identity, identity_admin_decision, and vehicle actions in app/api/admin/hero-kyc-review/route.ts remain multi-step/non-atomic. The approval RPC rechecks key identity and vehicle states at commit time, which limits stale-state approval, but it does not replace tests for concurrent Admin changes or a complete state-machine audit.
- These checks used GitHub source only. No live Supabase schema, database, migration ledger, or production service was queried or modified.


### PR #70 NULL-safe Admin approval gate fix (2027-01-01)
- A focused SQL review found that PL/pgSQL conditions using `<>` could evaluate to NULL when an identity or vehicle approval status column was NULL. In an IF condition, NULL is not TRUE, so the guard could fail to reject an incomplete status if the remaining OR terms were false.
- Updated PR #70 migration `20270101210000_hero_admin_kyc_atomic_transitions.sql` to use `IS DISTINCT FROM` for `identity_verification_status`, `identity_name_match_status`, and `vehicle_documents_status`. This explicitly rejects NULL and any value other than the required approved state.
- New PR #70 head: `5dd88f6f52231faec15a0820f8d2e147fc78c706`. The PR remains draft/unmerged and has no CI run for this head. This source-level fix still requires SQL execution and tests against a schema-matched staging database, including NULL statuses.
