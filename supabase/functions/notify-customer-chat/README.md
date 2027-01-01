# QORZ two-way chat push

This Edge Function sends high-priority FCM notifications to the chat recipient:
- Hero/driver messages notify the Customer's `customer_push_tokens.fcm_token` devices.
- Customer messages notify the assigned Hero's `partner_push_tokens.token` devices.
- Terminal bookings are ignored so a completed/cancelled trip cannot keep an active chat alive.

Required Supabase Edge Function secret: `FIREBASE_SERVICE_ACCOUNT_JSON` (the Firebase service-account JSON for the app's Firebase project). Never commit the private key or expose it in a client app.

The Hero API may call the function with both `apikey` and `Authorization: Bearer` using the Supabase service-role key. Database INSERT triggers may instead call it with `x-qorz-scheduled-dispatch`, validated through the existing `qorz_validate_scheduled_dispatch_secret` RPC. Both paths use server-only credentials; never expose them to clients.
