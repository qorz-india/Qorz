-- Isolated staging only. Fail closed when RPCs or authenticated grants are missing.
begin;
select plan(8);
select ok(to_regprocedure('public.admin_create_direct_booking(uuid,uuid,uuid,text,text,text,text,text,numeric,timestamptz)') is not null, 'booking RPC exists');
select ok(coalesce(has_function_privilege('authenticated', to_regprocedure('public.admin_create_direct_booking(uuid,uuid,uuid,text,text,text,text,text,numeric,timestamptz)'), 'EXECUTE'), false), 'booking grants authenticated execute');
select ok(to_regprocedure('public.qorz_admin_decide_partner(uuid,uuid,text,text,boolean)') is not null, 'KYC RPC exists');
select ok(coalesce(has_function_privilege('authenticated', to_regprocedure('public.qorz_admin_decide_partner(uuid,uuid,text,text,boolean)'), 'EXECUTE'), false), 'KYC grants authenticated execute');
select ok(not coalesce(has_function_privilege('anon', to_regprocedure('public.admin_create_direct_booking(uuid,uuid,uuid,text,text,text,text,text,numeric,timestamptz)'), 'EXECUTE'), true), 'booking denies anonymous execute');
select ok(not coalesce(has_function_privilege('anon', to_regprocedure('public.qorz_admin_decide_partner(uuid,uuid,text,text,boolean)'), 'EXECUTE'), true), 'KYC denies anonymous execute');
-- PUBLIC is a pseudo-role; inspect the effective ACL (including default ACL).
select ok(to_regprocedure('public.admin_create_direct_booking(uuid,uuid,uuid,text,text,text,text,text,numeric,timestamptz)') is not null and not exists (
  select 1 from pg_proc f
  cross join lateral aclexplode(coalesce(f.proacl, acldefault('f', f.proowner))) a
  where f.oid = to_regprocedure('public.admin_create_direct_booking(uuid,uuid,uuid,text,text,text,text,text,numeric,timestamptz)')
    and a.grantee = 0 and a.privilege_type = 'EXECUTE'
), 'booking denies PUBLIC execute');
select ok(to_regprocedure('public.qorz_admin_decide_partner(uuid,uuid,text,text,boolean)') is not null and not exists (
  select 1 from pg_proc f
  cross join lateral aclexplode(coalesce(f.proacl, acldefault('f', f.proowner))) a
  where f.oid = to_regprocedure('public.qorz_admin_decide_partner(uuid,uuid,text,text,boolean)')
    and a.grantee = 0 and a.privilege_type = 'EXECUTE'
), 'KYC denies PUBLIC execute');
select * from finish();
rollback;
