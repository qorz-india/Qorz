# YREL Partner booking push

This function sends high-priority **data-only** FCM messages to the exact vehicle-matched Partner devices selected by `yrel_partner_dispatch_targets`. Data-only messages are required so the native Firebase messaging service can start the foreground booking alert while the Partner app is backgrounded or the screen is locked.

Before enabling live push, configure the Supabase Edge Function secret:

- `FIREBASE_SERVICE_ACCOUNT_JSON`: the complete Firebase service-account JSON for the Firebase project used by the Partner app.

Supabase provides `SUPABASE_URL`, `SUPABASE_ANON_KEY`, and `SUPABASE_SERVICE_ROLE_KEY` automatically in Edge Functions. Never commit the Firebase private key to GitHub or the app bundle.

The customer app invokes this function after creating an immediate booking. Scheduled bookings do not send an immediate alert.
