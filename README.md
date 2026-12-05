# QORZ — Native foundation migration

This repository is being migrated from the former YREL-branded booking project to QORZ. The migration is being performed on a dedicated working branch; do not deploy this branch to production until the native build and all customer/partner/admin flows have been verified.

## Current verified baseline

- Next.js 15 / React 19 application with Supabase SSR and Supabase JS.
- Capacitor 7 dependencies are present.
- Separate Capacitor configuration files exist for Customer, Partner and Admin.
- Supabase schema and existing database identifiers are retained for compatibility.
- Existing production deployments and domains must not be changed as part of this branch work.

## Native migration requirements

1. Package each app's UI inside its Android APK. A native app must not load its UI from a remote website using Capacitor `server.url`.
2. Keep Supabase as the application backend. Supabase Project URL and public anon/publishable key remain required; privileged keys must never be shipped in the APK.
3. Configure QORZ-owned domain URLs only for web metadata, website links, OAuth/OTP callbacks and verified deep links where needed.
4. Keep customer, partner and admin application identities separate. Do not change existing Android application IDs without a deliberate migration plan.
5. Preserve existing Supabase table names, columns, auth user IDs and booking references unless a reviewed migration proves a change is necessary.
6. Replace legacy branding with the approved QORZ logo supplied by the owner. The full wordmark is for website/app headers and login; the standalone mark is for favicon/small brand placements. The separate Android launcher icons will be supplied by the owner.
7. Scan source, public assets, manifests, native configs, metadata, redirects, callback URLs and build scripts for legacy brand/domain references before removing them.

## Important build blocker (do not bypass)

The current repository uses Next.js 15 and its Capacitor `www` directory is only a placeholder page. The current app has not yet been proven to produce a complete local static web bundle for Android. Removing `server.url` before implementing and validating a real local bundle would make the APK open the placeholder instead of the booking app. Therefore, the old remote WebView settings must not be treated as an acceptable final architecture, but must only be removed after the local UI bundle and required client-side routes are implemented and tested.

## Work sequence

- Audit route handlers, server components/actions, middleware, auth callbacks and environment usage to determine the static/native split.
- Implement a local native frontend build and connect it to Supabase using public client credentials.
- Add deep-link/auth callback handling on the QORZ domain and Android app links.
- Apply the approved QORZ logo assets and remove legacy visible branding.
- Build and test three separate Android packages (Customer, Partner, Admin), including permissions, notifications, location, authentication and booking flows.
- Run build/type checks and verify the final APKs before any production release.

## Production safety

Do not merge to `main`, change production domains, change Vercel project settings, or modify Supabase production schema/data during this foundation work without explicit owner approval.
