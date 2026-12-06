begin;

-- A driver may finish an already-started trip even if its commission moves
-- the wallet below -₹200. Such a wallet is blocked from new work, not from
-- completing the current trip.
alter table public.driver_wallets
  drop constraint if exists driver_wallet_balance_floor;

create unique index if not exists seat_share_one_active_booking_per_customer_uidx
  on public.seat_share_bookings (trip_id,customer_user_id)
  where status = 'confirmed';

create unique index if not exists wallet_transactions_booking_commission_uidx
  on public.wallet_transactions (reference_id)
  where transaction_type = 'commission'
    and reference_type = 'booking'
    and reference_id is not null;

create or replace function public.admin_adjust_driver_wallet(
  p_driver_user_id uuid,
  p_amount numeric,
  p_kind text,
  p_reason text,
  p_admin_id uuid,
  p_admin_email text
)
returns jsonb
language plpgsql
security definer
set search_path to ''
as $function$
declare
  current_balance numeric(12,2);
  next_balance numeric(12,2);
begin
  if p_kind not in ('recharge','adjustment') or p_amount=0 or p_reason is null or length(trim(p_reason))=0 then
    raise exception 'Invalid wallet adjustment details';
  end if;
  if p_kind='recharge' and p_amount<0 then
    raise exception 'Recharge amount must be positive';
  end if;

  select balance into current_balance
  from public.driver_wallets
  where driver_user_id=p_driver_user_id
  for update;
  if not found then
    raise exception 'Driver wallet not found';
  end if;

  next_balance := current_balance + p_amount;
  if next_balance < -200 then
    raise exception 'Manual wallet adjustments cannot take the balance below -₹200';
  end if;

  update public.driver_wallets
  set balance=next_balance,
      is_online_blocked=(next_balance < -200),
      updated_at=now()
  where driver_user_id=p_driver_user_id;

  insert into public.wallet_transactions(
    driver_user_id,transaction_type,amount,balance_after,reference_type,reference_id,
    description,payment_status,created_at
  ) values (
    p_driver_user_id,p_kind,abs(p_amount),next_balance,'admin_adjustment',p_admin_id::text,
    trim(p_reason)||' · Admin: '||coalesce(p_admin_email,p_admin_id::text),'success',now()
  );

  insert into public.yrel_admin_audit_log(
    admin_user_id,admin_email,action,target_type,target_id,details
  ) values (
    p_admin_id,p_admin_email,
    case when p_kind='recharge' then 'wallet_recharge' else 'wallet_adjustment' end,
    'driver_wallet',p_driver_user_id::text,
    jsonb_build_object('amount',p_amount,'reason',trim(p_reason),'balance_before',current_balance,'balance_after',next_balance)
  );

  return jsonb_build_object('success',true,'balance',next_balance,'is_online_blocked',(next_balance < -200));
end
$function$;

create or replace function public.yrel_record_trip_commission(p_booking_id uuid)
returns jsonb
language plpgsql
security definer
set search_path to ''
as $function$
declare
  v_booking public.bookings%rowtype;
  v_settings jsonb;
  v_rate numeric(8,4);
  v_amount numeric(12,2);
  v_balance numeric(12,2);
  v_next_balance numeric(12,2);
  v_transaction_id uuid;
  v_service text;
  v_vehicle text;
begin
  if coalesce(auth.jwt()->>'role','') <> 'service_role' then
    raise exception 'Service role required';
  end if;
  if p_booking_id is null then
    raise exception 'Booking ID is required';
  end if;

  perform pg_advisory_xact_lock(hashtextextended(p_booking_id::text,0));

  select * into v_booking
  from public.bookings
  where id=p_booking_id
  for update;
  if not found or v_booking.status <> 'completed' then
    raise exception 'Only completed bookings can create a commission entry';
  end if;
  if v_booking.assigned_driver_id is null then
    raise exception 'Completed booking has no assigned Hero';
  end if;

  select id into v_transaction_id
  from public.wallet_transactions
  where transaction_type='commission'
    and reference_type='booking'
    and reference_id=p_booking_id::text
  limit 1;
  if found then
    return jsonb_build_object('success',true,'already_recorded',true,'transaction_id',v_transaction_id);
  end if;

  select value into v_settings
  from public.yrel_business_settings
  where key='commission';
  v_settings := coalesce(
    v_booking.booking_details->'commission_snapshot',
    v_settings,
    '{"auto":0,"cab":5,"spare_driver":7}'::jsonb
  );

  v_service := lower(coalesce(v_booking.service_type,''));
  v_vehicle := lower(coalesce(v_booking.vehicle_type,''));
  if v_service like 'driver%' then
    v_rate := coalesce(nullif(v_settings->>'spare_driver','')::numeric,7);
  elsif v_vehicle like 'auto%' then
    v_rate := coalesce(nullif(v_settings->>'auto','')::numeric,0);
  else
    v_rate := coalesce(nullif(v_settings->>'cab','')::numeric,5);
  end if;

  if v_rate < 0 or v_rate > 100 then
    raise exception 'Invalid commission rate in business settings';
  end if;

  v_amount := round(greatest(coalesce(v_booking.payment_amount,0),0) * v_rate / 100,2);
  if v_amount <= 0 then
    return jsonb_build_object('success',true,'already_recorded',false,'commission_rate',v_rate,'commission_amount',0);
  end if;

  insert into public.driver_wallets(driver_user_id,balance)
  values(v_booking.assigned_driver_id,0)
  on conflict (driver_user_id) do nothing;

  select balance into v_balance
  from public.driver_wallets
  where driver_user_id=v_booking.assigned_driver_id
  for update;

  v_next_balance := v_balance - v_amount;

  update public.driver_wallets
  set balance=v_next_balance,
      is_online_blocked=(v_next_balance < -200),
      updated_at=now()
  where driver_user_id=v_booking.assigned_driver_id;

  insert into public.wallet_transactions(
    driver_user_id,transaction_type,amount,balance_after,reference_type,reference_id,
    description,payment_status,created_at
  ) values (
    v_booking.assigned_driver_id,
    'commission',
    v_amount,
    v_next_balance,
    'booking',
    p_booking_id::text,
    'QORZ platform commission '||v_rate::text||'% · Booking '||v_booking.booking_code,
    'success',
    now()
  ) returning id into v_transaction_id;

  update public.bookings
  set booking_details=coalesce(booking_details,'{}'::jsonb)||
    jsonb_build_object(
      'commission_rate_percent',v_rate,
      'commission_amount',v_amount,
      'wallet_balance_after_commission',v_next_balance
    )
  where id=p_booking_id;

  return jsonb_build_object(
    'success',true,
    'already_recorded',false,
    'transaction_id',v_transaction_id,
    'commission_rate',v_rate,
    'commission_amount',v_amount,
    'wallet_balance',v_next_balance,
    'is_online_blocked',(v_next_balance < -200)
  );
end
$function$;

create or replace function public.book_seat_share_trip(p_trip_id uuid, p_seats integer)
returns table(booking_id uuid, booking_code text, seats_booked integer, total_fare numeric)
language plpgsql
security definer
set search_path to ''
as $function$
declare
  v_customer_id uuid;
  v_driver_id uuid;
  v_fare numeric(10,2);
  v_total numeric(10,2);
  v_booking_id uuid;
  v_booking_code text;
begin
  v_customer_id := auth.uid();
  if v_customer_id is null then
    raise exception 'Please login before booking.';
  end if;
  if p_seats is null or p_seats < 1 or p_seats > 4 then
    raise exception 'You can book between 1 and 4 seats.';
  end if;
  if not exists (
    select 1 from public.customers c
    where c.id=v_customer_id and c.is_blocked=false
  ) then
    raise exception 'An active customer profile is required to book Seat Sharing.';
  end if;
  if exists (
    select 1 from public.seat_share_bookings b
    where b.trip_id=p_trip_id and b.customer_user_id=v_customer_id and b.status='confirmed'
  ) then
    raise exception 'You already have a confirmed booking for this trip.';
  end if;

  update public.seat_share_trips t
  set available_seats=t.available_seats-p_seats
  where t.id=p_trip_id
    and t.status='published'
    and t.departure_at>now()
    and t.available_seats>=p_seats
    and t.driver_user_id<>v_customer_id
    and exists (
      select 1 from public.driver_profiles dp
      where dp.user_id=t.driver_user_id
        and dp.driver_type='cab_driver'
        and dp.approval_status='approved'
        and dp.is_active=true
        and dp.is_blocked=false
    )
  returning t.driver_user_id,t.fare_per_seat into v_driver_id,v_fare;

  if not found then
    raise exception 'Trip unavailable or not enough seats.';
  end if;

  v_total := v_fare*p_seats;
  v_booking_id := gen_random_uuid();
  v_booking_code := 'QORZ-SS-'||upper(substring(replace(v_booking_id::text,'-','') from 1 for 10));

  insert into public.seat_share_bookings(
    id,booking_code,trip_id,customer_user_id,seats_booked,fare_per_seat,total_fare,status
  ) values (
    v_booking_id,v_booking_code,p_trip_id,v_customer_id,p_seats,v_fare,v_total,'confirmed'
  );

  return query select v_booking_id,v_booking_code,p_seats,v_total;
end
$function$;

create or replace function public.cancel_seat_share_booking(p_booking_id uuid)
returns jsonb
language plpgsql
security definer
set search_path to ''
as $function$
declare
  v_customer_id uuid;
  v_trip_id uuid;
  v_trip public.seat_share_trips%rowtype;
  v_booking public.seat_share_bookings%rowtype;
begin
  v_customer_id := auth.uid();
  if v_customer_id is null then raise exception 'Please login first.'; end if;

  select trip_id into v_trip_id
  from public.seat_share_bookings
  where id=p_booking_id and customer_user_id=v_customer_id;
  if not found then raise exception 'Seat Sharing booking not found.'; end if;

  select * into v_trip
  from public.seat_share_trips
  where id=v_trip_id
  for update;
  if not found or v_trip.status <> 'published' or v_trip.departure_at <= now() then
    raise exception 'This Seat Sharing trip can no longer be cancelled.';
  end if;

  select * into v_booking
  from public.seat_share_bookings
  where id=p_booking_id and customer_user_id=v_customer_id
  for update;
  if not found or v_booking.status <> 'confirmed' then
    raise exception 'Only a confirmed Seat Sharing booking can be cancelled.';
  end if;

  update public.seat_share_bookings
  set status='cancelled'
  where id=p_booking_id;

  update public.seat_share_trips
  set available_seats=least(total_seats,available_seats+v_booking.seats_booked)
  where id=v_trip_id;

  return jsonb_build_object('success',true,'booking_id',p_booking_id,'seats_released',v_booking.seats_booked);
end
$function$;

create or replace function public.cancel_seat_share_trip(p_trip_id uuid)
returns jsonb
language plpgsql
security definer
set search_path to ''
as $function$
declare
  v_driver_id uuid;
  v_trip public.seat_share_trips%rowtype;
  v_cancelled_bookings integer;
begin
  v_driver_id := auth.uid();
  if v_driver_id is null then raise exception 'Please login first.'; end if;

  select * into v_trip
  from public.seat_share_trips
  where id=p_trip_id and driver_user_id=v_driver_id
  for update;
  if not found then raise exception 'Seat Sharing trip not found.'; end if;
  if v_trip.status <> 'published' or v_trip.departure_at <= now() then
    raise exception 'Only future published trips can be cancelled.';
  end if;

  update public.seat_share_trips
  set status='cancelled',available_seats=total_seats
  where id=p_trip_id;

  update public.seat_share_bookings
  set status='cancelled'
  where trip_id=p_trip_id and status='confirmed';
  get diagnostics v_cancelled_bookings = row_count;

  return jsonb_build_object('success',true,'trip_id',p_trip_id,'cancelled_bookings',v_cancelled_bookings);
end
$function$;

drop policy if exists "Approved cab drivers can publish trips" on public.seat_share_trips;
create policy "Approved cab drivers can publish trips"
on public.seat_share_trips
for insert
to authenticated
with check (
  driver_user_id=(select auth.uid())
  and total_seats between 1 and 4
  and available_seats=total_seats
  and departure_at>now()
  and fare_per_seat>0
  and exists (
    select 1 from public.driver_profiles dp
    where dp.user_id=(select auth.uid())
      and dp.driver_type='cab_driver'
      and dp.approval_status='approved'
      and dp.is_active=true
      and dp.is_blocked=false
  )
);

revoke all on function public.book_seat_share_trip(uuid,integer) from public, anon;
grant execute on function public.book_seat_share_trip(uuid,integer) to authenticated;
revoke all on function public.cancel_seat_share_booking(uuid) from public, anon;
grant execute on function public.cancel_seat_share_booking(uuid) to authenticated;
revoke all on function public.cancel_seat_share_trip(uuid) from public, anon;
grant execute on function public.cancel_seat_share_trip(uuid) to authenticated;
revoke all on function public.yrel_record_trip_commission(uuid) from public, anon, authenticated;
grant execute on function public.yrel_record_trip_commission(uuid) to service_role;

commit;
