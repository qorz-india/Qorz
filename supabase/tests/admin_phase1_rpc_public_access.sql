-- Run only on an isolated database after the Phase 1 migrations.
begin;
select plan(4);

select ok(
  to_regprocedure('public.admin_create_direct_booking(uuid,uuid,uuid,text,text,text,text,text,numeric,timestamptz)') is not null,
  'manual booking RPC exists'
);
select ok(
  not coalesce((select has_function_privilege('anon', p.oid, 'EXECUTE')
    from pg_proc p where p.oid = to_regprocedure('public.admin_create_direct_booking(uuid,uuid,uuid,text,text,text,text,text,numeric,timestamptz)')), true),
  'anon cannot execute manual booking'
);
select ok(
  to_regprocedure('public.qorz_admin_decide_partner(uuid,uuid,text,text,boolean)') is not null,
  'Hero KYC decision RPC exists'
);
select ok(
  not coalesce((select has_function_privilege('anon', p.oid, 'EXECUTE')
    from pg_proc p where p.oid = to_regprocedure('public.qorz_admin_decide_partner(uuid,uuid,text,text,boolean)')), true),
  'anon cannot execute Hero KYC decision'
);

select * from finish();
rollback;
