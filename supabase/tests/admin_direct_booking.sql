-- Run only on an isolated test database after applying the manual booking migration.
-- Supply an existing unblocked customer UUID via psql: -v customer_id=...
begin;
select set_config('qorz.test_customer', :'customer_id', true);
do $$
declare c uuid:=current_setting('qorz.test_customer')::uuid;
 r uuid:=gen_random_uuid(); a uuid:=gen_random_uuid(); x jsonb; y jsonb; n int;
begin
 x:=public.admin_create_direct_booking(c,r,a,'cab','Sedan','Test pickup','Test drop',100,null);
 y:=public.admin_create_direct_booking(c,r,a,'cab','Sedan','Test pickup','Test drop',100,null);
 if x->>'booking_id' is distinct from y->>'booking_id' or (x->>'replayed')::boolean or not (y->>'replayed')::boolean then
  raise exception 'Replay did not return same booking';
 end if;
 select count(*) into n from public.bookings where booking_details->>'admin_request_id'=r::text;
 if n<>1 then raise exception 'Expected exactly one booking, got %',n; end if;
 if not exists(select 1 from public.bookings where id=(x->>'booking_id')::uuid and payment_amount=0 and payment_status='pending') then
  raise exception 'Unexpected initial payment state';
 end if;
 begin
  perform public.admin_create_direct_booking(c,gen_random_uuid(),a,'cab','Sedan','A','B',0,null);
  raise exception 'Zero fare accepted';
 exception when raise_exception then
  if sqlerrm <> 'Invalid booking' then raise; end if;
 end;
 begin
  perform public.admin_create_direct_booking(c,gen_random_uuid(),a,'cab','Sedan','A','B',100,now()-interval '1 day');
  raise exception 'Past schedule accepted';
 exception when raise_exception then
  if sqlerrm <> 'Invalid booking' then raise; end if;
 end;
end $$;
rollback;
