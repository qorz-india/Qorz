-- These SECURITY DEFINER functions are trigger handlers, not client RPCs.
-- Their triggers execute under the function owner; removing direct EXECUTE
-- grants prevents public API invocation while preserving trigger delivery.
REVOKE EXECUTE ON FUNCTION public.qorz_notify_customer_announcement() FROM PUBLIC, anon, authenticated;
REVOKE EXECUTE ON FUNCTION public.qorz_notify_partner_booking_updates() FROM PUBLIC, anon, authenticated;
