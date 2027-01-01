# QORZ Customer booking status push

The `qorz_customer_booking_status_push` database trigger sends every booking status transition to this function through `pg_net`. The function validates the internal dispatch secret through `qorz_validate_scheduled_dispatch_secret`, then sends an FCM notification to all registered `customer_push_tokens.fcm_token` devices.

Required existing Supabase configuration:
- Vault: `qorz_project_url`
- Vault: `qorz_scheduled_dispatch_secret`
- Edge Function secret: `FIREBASE_SERVICE_ACCOUNT_JSON`

The project URL and dispatch secret are read from Vault by the trigger; no private key or service-role key is committed to source. Deploy with JWT verification disabled because the function validates the internal dispatch secret itself.