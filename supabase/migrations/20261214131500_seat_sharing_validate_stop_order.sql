-- Validate that customers choose pickup/drop-off points from the Hero's published stop sequence.
-- The RPC update was applied on 2026-12-14.

create or replace function public.book_seat_share_trip(
  p_trip_id uuid,
  p_seats integer,
  p_pickup_stop jsonb default null,
  p_dropoff_stop jsonb default null
)
returns table(booking_id uuid, booking_code text, seats_booked integer, total_fare numeric)
language plpgsql security definer set search_path = ''
as $function$
declare
  v_customer_id uuid := auth.uid();
  v_fare numeric(10,2);
  v_total numeric(10,2);
  v_booking_id uuid;
  v_booking_code text;
  v_stops jsonb;
  v_pickup_order bigint;
  v_dropoff_order bigint;
begin
  if v_customer_id is null then raise exception 'Please login before booking.'; end if;
  if p_seats is null or p_seats < 1 or p_seats > 7 then raise exception 'Select between 1 and 7 seats.'; end if;
  if p_pickup_stop is null or p_dropoff_stop is null or coalesce(p_pickup_stop->>'label','')='' or coalesce(p_dropoff_stop->>'label','')='' then
    raise exception 'Select valid pickup and drop-off points on the published route.';
  end if;
  if not exists (select 1 from public.customers c where c.id=v_customer_id and coalesce(c.is_blocked,false)=false) then
    raise exception 'An active customer profile is required to book Seat Sharing.';
  end if;
  if exists (select 1 from public.seat_share_bookings b where b.trip_id=p_trip_id and b.customer_user_id=v_customer_id and b.status='confirmed') then
    raise exception 'You already have a confirmed booking for this trip.';
  end if;
  select t.pickup_stops into v_stops from public.seat_share_trips t where t.id=p_trip_id and t.status='published';
  if not found then raise exception 'Trip is no longer available.'; end if;
  if p_pickup_stop->>'kind'='origin' then v_pickup_order:=0;
  else
    select ordinality into v_pickup_order from jsonb_array_elements(coalesce(v_stops,'[]'::jsonb)) with ordinality s(value,ordinality) where s.value->>'id'=p_pickup_stop->>'id' limit 1;
  end if;
  if p_dropoff_stop->>'kind'='destination' then v_dropoff_order:=coalesce(jsonb_array_length(v_stops),0)+1;
  else
    select ordinality into v_dropoff_order from jsonb_array_elements(coalesce(v_stops,'[]'::jsonb)) with ordinality s(value,ordinality) where s.value->>'id'=p_dropoff_stop->>'id' limit 1;
  end if;
  if v_pickup_order is null or v_dropoff_order is null or v_pickup_order>=v_dropoff_order then
    raise exception 'Choose pickup and drop-off stops in the published travel order.';
  end if;
  update public.seat_share_trips t set available_seats=t.available_seats-p_seats
  where t.id=p_trip_id and t.status='published' and t.departure_at>now() and t.available_seats>=p_seats and t.driver_user_id<>v_customer_id
  and exists(select 1 from public.driver_profiles dp where dp.user_id=t.driver_user_id and dp.driver_type='cab_driver' and dp.approval_status='approved' and dp.is_active=true and coalesce(dp.is_blocked,false)=false
    and ((lower(coalesce(dp.vehicle_type,'')) like '%auto%' and t.total_seats<=3)
      or (lower(coalesce(dp.vehicle_type,'')) like '%hatch%' and t.total_seats<=4)
      or (lower(coalesce(dp.vehicle_type,'')) like '%sedan%' and t.total_seats<=4)
      or (lower(coalesce(dp.vehicle_type,'')) like '%ertiga%' and t.total_seats<=7)
      or (lower(coalesce(dp.vehicle_type,'')) like '%innova%' and t.total_seats<=7)
      or (lower(coalesce(dp.vehicle_type,'')) like '%suv%' and t.total_seats<=7)))
  returning t.fare_per_seat into v_fare;
  if not found then raise exception 'Trip unavailable, vehicle capacity mismatch, or not enough seats.'; end if;
  v_total:=round(v_fare*p_seats,2);
  v_booking_id:=gen_random_uuid();
  v_booking_code:='QORZ-SS-'||upper(substring(replace(v_booking_id::text,'-','') from 1 for 10));
  insert into public.seat_share_bookings(id,booking_code,trip_id,customer_user_id,seats_booked,fare_per_seat,total_fare,status,pickup_stop,dropoff_stop)
  values(v_booking_id,v_booking_code,p_trip_id,v_customer_id,p_seats,v_fare,v_total,'confirmed',p_pickup_stop,p_dropoff_stop);
  return query select v_booking_id,v_booking_code,p_seats,v_total;
end
$function$;
revoke all on function public.book_seat_share_trip(uuid,integer,jsonb,jsonb) from public;
grant execute on function public.book_seat_share_trip(uuid,integer,jsonb,jsonb) to authenticated;
