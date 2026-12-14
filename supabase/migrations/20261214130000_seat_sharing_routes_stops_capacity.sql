-- QORZ Seat Sharing: route publishing, pickup stops and vehicle-derived capacity.
-- Applied to project wuoxlqhjguyvbehfhlot on 2026-12-14.

alter table public.seat_share_trips
  add column if not exists route_kind text not null default 'outstation',
  add column if not exists arrival_at timestamptz,
  add column if not exists origin_lat double precision,
  add column if not exists origin_lng double precision,
  add column if not exists destination_lat double precision,
  add column if not exists destination_lng double precision,
  add column if not exists vehicle_type_snapshot text,
  add column if not exists vehicle_number_snapshot text,
  add column if not exists route_geometry jsonb not null default '[]'::jsonb,
  add column if not exists route_options jsonb not null default '[]'::jsonb,
  add column if not exists pickup_stops jsonb not null default '[]'::jsonb,
  add column if not exists route_city text;

alter table public.seat_share_trips drop constraint if exists seat_share_trips_total_seats_check;
alter table public.seat_share_trips drop constraint if exists seat_share_trips_available_seats_check;
alter table public.seat_share_trips add constraint seat_share_trips_total_seats_check check(total_seats between 1 and 7);
alter table public.seat_share_trips add constraint seat_share_trips_available_seats_check check(available_seats between 0 and 7);
alter table public.seat_share_trips drop constraint if exists seat_share_trips_route_kind_check;
alter table public.seat_share_trips add constraint seat_share_trips_route_kind_check check(route_kind in ('city_airport','outstation'));

alter table public.seat_share_bookings
  add column if not exists pickup_stop jsonb,
  add column if not exists dropoff_stop jsonb;
alter table public.seat_share_bookings drop constraint if exists seat_share_bookings_seats_booked_check;
alter table public.seat_share_bookings add constraint seat_share_bookings_seats_booked_check check(seats_booked between 1 and 7);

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
begin
  if v_customer_id is null then raise exception 'Please login before booking.'; end if;
  if p_seats is null or p_seats < 1 or p_seats > 7 then raise exception 'Select between 1 and 7 seats.'; end if;
  if p_pickup_stop is null or p_dropoff_stop is null
     or coalesce(p_pickup_stop->>'label','')=''
     or coalesce(p_dropoff_stop->>'label','')='' then
    raise exception 'Select valid pickup and drop-off points on the published route.';
  end if;
  if not exists (select 1 from public.customers c where c.id=v_customer_id and coalesce(c.is_blocked,false)=false) then
    raise exception 'An active customer profile is required to book Seat Sharing.';
  end if;
  if exists (select 1 from public.seat_share_bookings b where b.trip_id=p_trip_id and b.customer_user_id=v_customer_id and b.status='confirmed') then
    raise exception 'You already have a confirmed booking for this trip.';
  end if;
  update public.seat_share_trips t
    set available_seats=t.available_seats-p_seats
    where t.id=p_trip_id and t.status='published' and t.departure_at>now()
      and t.available_seats>=p_seats and t.driver_user_id<>v_customer_id
      and exists (
        select 1 from public.driver_profiles dp
        where dp.user_id=t.driver_user_id and dp.driver_type='cab_driver'
          and dp.approval_status='approved' and dp.is_active=true and coalesce(dp.is_blocked,false)=false
          and (
            (lower(coalesce(dp.vehicle_type,'')) like '%auto%' and t.total_seats<=3)
            or (lower(coalesce(dp.vehicle_type,'')) like '%hatch%' and t.total_seats<=4)
            or (lower(coalesce(dp.vehicle_type,'')) like '%sedan%' and t.total_seats<=4)
            or (lower(coalesce(dp.vehicle_type,'')) like '%ertiga%' and t.total_seats<=7)
            or (lower(coalesce(dp.vehicle_type,'')) like '%innova%' and t.total_seats<=7)
            or (lower(coalesce(dp.vehicle_type,'')) like '%suv%' and t.total_seats<=7)
          )
      )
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
