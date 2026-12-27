-- Run after the Phase 1 migrations in an isolated database.
begin;
do $test$
declare
 booking_rpc regprocedure := 'public.admin_create_direct_booking(uuid,uuid,uuid,text,text,text,text,numeric,timestamptz)'::regprocedure;
 kyc_rpc regprocedure := 'public.qorz_admin_decide_partner(uuid,uuid,text,text,boolean)'::regprocedure;
 r text;
begin
 foreach r in array array['anon','authenticated'] loop
  if has_function_privilege(r,booking_rpc,'EXECUTE') or has_function_privilege(r,kyc_rpc,'EXECUTE') then
   raise exception 'Unauthorized RPC grant to %',r;
  end if;
 end loop;
 if not has_function_privilege('service_role',booking_rpc,'EXECUTE') or not has_function_privilege('service_role',kyc_rpc,'EXECUTE') then
  raise exception 'Service role RPC grants missing';
 end if;
 if (select prosecdef from pg_proc where oid=kyc_rpc) then raise exception 'KYC must remain security invoker'; end if;
 if not (select prosecdef from pg_proc where oid=booking_rpc) then raise exception 'Booking RPC privilege model changed; review required'; end if;
 if not exists(select 1 from pg_proc where oid=booking_rpc and proconfig @> array['search_path=""']) then raise exception 'Booking search path not pinned'; end if;
end $test$;
rollback;
