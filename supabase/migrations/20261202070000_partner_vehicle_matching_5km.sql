create or replace function public.yrel_partner_vehicle_class(p_value text)
returns text
language sql
immutable
as $$
  select case
    when lower(coalesce(p_value,'')) ~ 'auto|autorickshaw|auto rickshaw' then 'auto'
    when lower(coalesce(p_value,'')) ~ 'hatch' then 'hatchback'
    when lower(coalesce(p_value,'')) ~ 'sedan' then 'sedan'
    when lower(coalesce(p_value,'')) ~ 'suv|innova|crysta' then 'suv'
    else null
  end;
$$;

create or replace function public.yrel_partner_safe_number(p_value text)
returns double precision
language plpgsql
immutable
as $$
begin
  if p_value is null or btrim(p_value) = '' or p_value !~ '^-?[0-9]+(\.[0-9]+)?$' then
    return null;
  end if;
  return p_value::double precision;
exception when others then
  return null;
end;
$$;

create or replace function public.yrel_partner_distance_km(
  p_lat1 double precision, p_lng1 double precision,
  p_lat2 double precision, p_lng2 double precision
)
returns double precision
language sql
immutable
as $$
  select case
    when p_lat1 is null or p_lng1 is null or p_lat2 is null or p_lng2 is null then null
    else 6371 * 2 * asin(sqrt(
      power(sin(radians(p_lat2-p_lat1)/2),2) +
      cos(radians(p_lat1))*cos(radians(p_lat2))*power(sin(radians(p_lng2-p_lng1)/2),2)
    ))
  end;
$$;

create or replace function public.yrel_partner_can_receive_booking(p_booking_id uuid, p_driver_id uuid)
returns boolean
language plpgsql
security definer
set search_path = public, pg_temp
as $$
declare
  v_booking public.bookings%rowtype;
  v_partner public.driver_profiles%rowtype;
  v_service text;
  v_required_class text;
  v_pickup_lat double precision;
  v_pickup_lng double precision;
  v_distance double precision;
  v_any_within_five boolean;
  v_nearest_driver uuid;
begin
  if auth.uid() is null or auth.uid() <> p_driver_id then return false; end if;

  select * into v_booking
  from public.bookings
  where id = p_booking_id
    and assigned_driver_id is null
    and status in ('requested','searching')
    and scheduled_at is null
    and coalesce(
      case
        when coalesce(booking_details->>'search_started_at','') ~ '^\\d{4}-\\d{2}-\\d{2}T' then (booking_details->>'search_started_at')::timestamptz
        else created_at
      end, created_at
    ) > now() - interval '60 seconds';
  if not found then return false; end if;

  select * into v_partner
  from public.driver_profiles
  where user_id = p_driver_id
    and is_online = true
    and is_active = true
    and approval_status = 'approved';
  if not found then return false; end if;

  if exists (
    select 1 from public.driver_wallets w
    where w.driver_user_id = p_driver_id
      and (w.is_online_blocked = true or w.balance < -200)
  ) then return false; end if;

  v_service := lower(coalesce(v_booking.service_type,'') || ' ' || coalesce(v_booking.booking_details->>'service',''));
  if v_service ~ 'spare[ _-]?driver|chauffeur|(^|[^a-z])driver([^a-z]|$)' then
    v_required_class := 'spare_driver';
    if v_partner.driver_type <> 'spare_driver' then return false; end if;
  else
    v_required_class := public.yrel_partner_vehicle_class(v_booking.vehicle_type);
    if v_required_class is null or v_partner.driver_type <> 'cab_driver' then return false; end if;
    if public.yrel_partner_vehicle_class(v_partner.vehicle_type) <> v_required_class then return false; end if;
  end if;

  v_pickup_lat := public.yrel_partner_safe_number(v_booking.booking_details->>'pickup_lat');
  v_pickup_lng := public.yrel_partner_safe_number(v_booking.booking_details->>'pickup_lng');
  if v_pickup_lat is null or v_pickup_lng is null or v_partner.current_lat is null or v_partner.current_lng is null then return false; end if;
  v_distance := public.yrel_partner_distance_km(v_partner.current_lat,v_partner.current_lng,v_pickup_lat,v_pickup_lng);

  with eligible as (
    select p.user_id,
      public.yrel_partner_distance_km(p.current_lat,p.current_lng,v_pickup_lat,v_pickup_lng) as distance_km
    from public.driver_profiles p
    where p.is_online = true and p.is_active = true and p.approval_status = 'approved'
      and p.current_lat is not null and p.current_lng is not null
      and (p.user_id not in (select w.driver_user_id from public.driver_wallets w where w.is_online_blocked = true or w.balance < -200))
      and (
        (v_required_class = 'spare_driver' and p.driver_type = 'spare_driver')
        or
        (v_required_class <> 'spare_driver' and p.driver_type = 'cab_driver'
          and public.yrel_partner_vehicle_class(p.vehicle_type) = v_required_class)
      )
  ), ranked as (
    select user_id,distance_km,row_number() over(order by distance_km,user_id) as position
    from eligible where distance_km is not null
  )
  select bool_or(distance_km <= 5), max(user_id) filter(where position=1)
  into v_any_within_five,v_nearest_driver
  from ranked;

  if coalesce(v_any_within_five,false) then
    return v_distance <= 5;
  end if;
  return v_nearest_driver = p_driver_id;
end;
$$;

create or replace function public.yrel_partner_open_bookings()
returns table (
  id uuid, user_id uuid, booking_code text, service_type text, vehicle_type text,
  pickup text, dropoff text, scheduled_at timestamptz, estimated_fare numeric,
  status text, created_at timestamptz, booking_details jsonb, distance_km double precision
)
language plpgsql
security definer
set search_path = public, pg_temp
as $$
begin
  if auth.uid() is null then raise exception 'Authentication required'; end if;
  return query
    select b.id,b.user_id,b.booking_code,b.service_type,b.vehicle_type,b.pickup,b.dropoff,
      b.scheduled_at,b.estimated_fare,b.status,b.created_at,b.booking_details,
      public.yrel_partner_distance_km(
        p.current_lat,p.current_lng,
        public.yrel_partner_safe_number(b.booking_details->>'pickup_lat'),
        public.yrel_partner_safe_number(b.booking_details->>'pickup_lng')
      ) as distance_km
    from public.bookings b
    join public.driver_profiles p on p.user_id = auth.uid()
    where b.assigned_driver_id is null
      and b.status in ('requested','searching')
      and b.scheduled_at is null
      and public.yrel_partner_can_receive_booking(b.id,auth.uid())
    order by b.created_at asc
    limit 50;
end;
$$;

create or replace function public.yrel_partner_accept_booking(p_booking_id uuid)
returns setof public.bookings
language plpgsql
security definer
set search_path = public, pg_temp
as $$
declare
  v_partner public.driver_profiles%rowtype;
  v_updated public.bookings%rowtype;
  v_now timestamptz := now();
begin
  if auth.uid() is null then raise exception 'Authentication required'; end if;
  select * into v_partner from public.driver_profiles where user_id=auth.uid() for update;
  if not found or not public.yrel_partner_can_receive_booking(p_booking_id,auth.uid()) then
    raise exception 'This booking is not eligible for your registered partner type or pickup distance.';
  end if;

  update public.bookings b
  set assigned_driver_id=auth.uid(),
      assigned_at=v_now,
      status='accepted',
      booking_details=coalesce(b.booking_details,'{}'::jsonb) || jsonb_build_object(
        'driver_name',coalesce(v_partner.full_name,'YREL Partner Driver'),
        'driver_phone',v_partner.phone,
        'driver_vehicle_type',v_partner.vehicle_type,
        'driver_vehicle_number',v_partner.vehicle_number,
        'driver_latitude',v_partner.current_lat,
        'driver_longitude',v_partner.current_lng,
        'driver_location_updated_at',v_now
      )
  where b.id=p_booking_id and b.assigned_driver_id is null and b.status in ('requested','searching')
  returning b.* into v_updated;

  if not found then raise exception 'This booking was just accepted by another partner.'; end if;
  return next v_updated;
end;
$$;

revoke all on function public.yrel_partner_can_receive_booking(uuid,uuid) from public, anon;
revoke all on function public.yrel_partner_open_bookings() from public, anon;
revoke all on function public.yrel_partner_accept_booking(uuid) from public, anon;
grant execute on function public.yrel_partner_open_bookings() to authenticated;
grant execute on function public.yrel_partner_accept_booking(uuid) to authenticated;
