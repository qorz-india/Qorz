-- Isolated Phase 1 RPC regression guard. Run with supabase test db.
begin;
do $test$
declare
 b regprocedure := 'public.admin_create_direct_booking(uuid,uuid,uuid,text,text,text,text,text,numeric,timestamptz)'::regprocedure;
 k regprocedure := 'public.qorz_admin_decide_partner(uuid,uuid,text,text,boolean)'::regprocedure;
 src text;
 rejected boolean := false;
begin
 select pg_get_functiondef(b) into src;
 if position('pg_advisory_xact_lock' in src)=0 or position('Request conflict' in src)=0
    or position('direct_booking_created' in src)=0 or position('qorz_admin_audit_log' in src)=0 then
   raise exception 'Manual booking atomicity/idempotency/audit guard missing';
 end if;
 begin
   perform public.admin_create_direct_booking(null,null,null,'cab',null,'A','B',100,null);
 exception when raise_exception then
   if sqlerrm <> 'Invalid booking' then raise; end if;
   rejected := true;
 end;
 if not rejected then raise exception 'Null manual booking accepted'; end if;
 select pg_get_functiondef(k) into src;
 if position('FOR UPDATE' in upper(src))=0 or position('partner_kyc_override' in src)=0
    or position('Mandatory KYC documents must be verified' in src)=0 then
   raise exception 'KYC locking/override/document guard missing';
 end if;
end $test$;
rollback;
