-- Isolated staging only. Fail closed when RPCs or authenticated grants are missing.
begin;
select plan(4);
select ok(to_regprocedure('public.admin_create_direct_booking(uuid,uuid,uuid,text,text,text,text,text,numeric,timestamptz)') is not null, 'booking RPC exists');
select ok(coalesce(has_function_privilege('authenticated', to_regprocedure('public.admin_create_direct_booking(uuid,uuid,uuid,text,text,text,text,text,numeric,timestamptz)'), 'EXECUTE'), false), 'booking grants authenticated execute');
select ok(to_regprocedure('public.qorz_admin_decide_partner(uuid,uuid,text,text,boolean)') is not null, 'KYC RPC exists');
select ok(coalesce(has_function_privilege('authenticated', to_regprocedure('public.qorz_admin_decide_partner(uuid,uuid,text,text,boolean)'), 'EXECUTE'), false), 'KYC grants authenticated execute');
select * from finish();
rollback;
