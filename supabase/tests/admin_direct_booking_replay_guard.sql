-- Run after 202612280001 on an isolated database only.
-- psql -v ON_ERROR_STOP=1 -v customer_id=<unblocked customer UUID> -f this_file.sql
begin;
select set_config('qorz.test_customer', :'customer_id', true);
do $$
declare c uuid:=current_setting('qorz.test_customer')::uuid;
 a uuid:=gen_random_uuid(); r uuid:=gen_random_uuid(); x jsonb;
begin
 x:=public.admin_create_direct_booking(c,r,a,'cab','Sedan','A','B',100,null);
 if (public.admin_create_direct_booking(c,r,a,'cab','Sedan','A','B',100,null)->>'replayed')::boolean is not true then
   raise exception 'Identical request did not replay';
 end if;
 begin
   perform public.admin_create_direct_booking(c,r,a,'cab','Sedan','A','B',101,null);
   raise exception 'Changed fare accepted';
 exception when raise_exception then
   if sqlerrm <> 'Request conflict' then raise; end if;
 end;
 begin
   perform public.admin_create_direct_booking(c,r,a,'cab','Sedan','A','C',100,null);
   raise exception 'Changed dropoff accepted';
 exception when raise_exception then
   if sqlerrm <> 'Request conflict' then raise; end if;
 end;
 begin
   perform public.admin_create_direct_booking(c,r,gen_random_uuid(),'cab','Sedan','A','B',100,null);
   raise exception 'Changed admin accepted';
 exception when raise_exception then
   if sqlerrm <> 'Request conflict' then raise; end if;
 end;
 begin
   perform public.admin_create_direct_booking(c,gen_random_uuid(),a,null,'Sedan','A','B',100,null);
   raise exception 'Null service accepted';
 exception when raise_exception then
   if sqlerrm <> 'Invalid booking' then raise; end if;
 end;
 if not exists(select 1 from public.bookings where id=(x->>'booking_id')::uuid and payment_amount=0 and payment_status='pending') then
   raise exception 'Unexpected payment state';
 end if;
end $$;
rollback;
