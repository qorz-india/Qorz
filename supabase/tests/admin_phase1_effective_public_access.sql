-- Isolated staging only. No writes; fail closed if a target RPC is missing.
begin;
select plan(4);
select ok(to_regprocedure('public.admin_create_direct_booking(uuid,uuid,uuid,text,text,text,text,text,numeric,timestamptz)') is not null, 'booking RPC exists');
select ok(coalesce((select not has_function_privilege('anon', p.oid, 'EXECUTE') and not exists (select 1 from aclexplode(coalesce(p.proacl, acldefault('f', p.proowner))) a where a.grantee = 0 and a.privilege_type = 'EXECUTE') from pg_proc p where p.oid = to_regprocedure('public.admin_create_direct_booking(uuid,uuid,uuid,text,text,text,text,text,numeric,timestamptz)')), false), 'booking denies anon and PUBLIC execute');
select ok(to_regprocedure('public.qorz_admin_decide_partner(uuid,uuid,text,text,boolean)') is not null, 'KYC RPC exists');
select ok(coalesce((select not has_function_privilege('anon', p.oid, 'EXECUTE') and not exists (select 1 from aclexplode(coalesce(p.proacl, acldefault('f', p.proowner))) a where a.grantee = 0 and a.privilege_type = 'EXECUTE') from pg_proc p where p.oid = to_regprocedure('public.qorz_admin_decide_partner(uuid,uuid,text,text,boolean)')), false), 'KYC denies anon and PUBLIC execute');
select * from finish();
rollback;
