-- Phase 1 structural guards; execute only on an isolated database.
begin;
select plan(3);
select ok(coalesce((select pg_get_functiondef(to_regprocedure('public.admin_create_direct_booking(uuid,uuid,uuid,text,text,text,text,text,numeric,timestamptz)')) like '%pg_advisory_xact_lock%' and pg_get_functiondef(to_regprocedure('public.admin_create_direct_booking(uuid,uuid,uuid,text,text,text,text,text,numeric,timestamptz)')) like '%Request conflict%' and pg_get_functiondef(to_regprocedure('public.admin_create_direct_booking(uuid,uuid,uuid,text,text,text,text,text,numeric,timestamptz)')) like '%direct_booking_created%' and pg_get_functiondef(to_regprocedure('public.admin_create_direct_booking(uuid,uuid,uuid,text,text,text,text,text,numeric,timestamptz)')) like '%qorz_admin_audit_log%'),false),'manual booking contains lock, conflict and audit guards');
select throws_ok($$select public.admin_create_direct_booking(null,null,null,'cab',null,'A','B',100,null)$$,'P0001','Invalid booking','invalid manual booking rejected');
select ok(coalesce((select upper(pg_get_functiondef(to_regprocedure('public.qorz_admin_decide_partner(uuid,uuid,text,text,boolean)'))) like '%FOR UPDATE%' and pg_get_functiondef(to_regprocedure('public.qorz_admin_decide_partner(uuid,uuid,text,text,boolean)')) like '%partner_kyc_override%' and pg_get_functiondef(to_regprocedure('public.qorz_admin_decide_partner(uuid,uuid,text,text,boolean)')) like '%Mandatory KYC documents must be verified%'),false),'KYC contains locking, override and document guards');
select * from finish();
rollback;
