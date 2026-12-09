-- Remove obsolete non-auth YREL database objects after QORZ callers and triggers were switched.
-- WhatsApp/SMS OTP functions and their storage/auth identifiers are intentionally preserved.
begin;
drop function if exists public.claim_yrel_booking(uuid,uuid) cascade;
drop function if exists private.yrel_partner_decline_booking(uuid) cascade;
drop function if exists public.yrel_partner_decline_booking(uuid) cascade;
drop function if exists public.yrel_partner_accept_booking(uuid) cascade;
drop function if exists public.yrel_partner_can_receive_booking(uuid,uuid) cascade;
drop function if exists public.yrel_partner_dispatch_targets(uuid) cascade;
drop function if exists public.yrel_partner_distance_km(double precision,double precision,double precision,double precision) cascade;
drop function if exists public.yrel_partner_mark_arrived(uuid) cascade;
drop function if exists public.yrel_partner_open_bookings() cascade;
drop function if exists public.yrel_partner_safe_number(text) cascade;
drop function if exists public.yrel_partner_start_trip(uuid,text) cascade;
drop function if exists public.yrel_partner_vehicle_class(text) cascade;
drop function if exists public.yrel_enforce_customer_search_window() cascade;
drop function if exists public.yrel_guard_booking_updates() cascade;
drop function if exists public.yrel_mark_seat_share_payment_collected(uuid) cascade;
drop function if exists public.yrel_record_seat_share_commission(uuid) cascade;
drop function if exists public.yrel_record_trip_commission(uuid) cascade;
drop function if exists public.yrel_report_route_deviation(uuid,numeric,numeric) cascade;
drop function if exists public.yrel_set_seat_share_commission_snapshot() cascade;
drop view if exists public.yrel_admin_audit_log;
drop view if exists public.yrel_admin_roles;
drop view if exists public.yrel_business_settings;
drop view if exists public.yrel_notifications;
drop view if exists public.yrel_promo_codes;
drop view if exists public.yrel_sos_alerts;
commit;
