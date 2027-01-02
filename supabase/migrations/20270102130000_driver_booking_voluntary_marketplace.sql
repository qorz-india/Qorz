-- Driver Booking requests are voluntary marketplace opportunities for eligible Spare Driver Heroes.
-- Keep standard cab instant dispatch inside its existing short pickup/search window.
CREATE OR REPLACE FUNCTION public.qorz_partner_can_receive_booking(p_booking_id uuid, p_driver_id uuid)
RETURNS boolean
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
declare
  v_booking public.bookings%rowtype;
  v_partner public.driver_profiles%rowtype;
  v_service text;
  v_required_class text;
  v_is_driver_booking boolean;
  v_pickup_lat double precision;
  v_pickup_lng double precision;
  v_distance double precision;
  v_search_started_at timestamptz;
begin
  if auth.uid() is null or auth.uid() <> p_driver_id then return false; end if;

  select * into v_booking
  from public.bookings
  where id = p_booking_id
    and assigned_driver_id is null
    and status in ('requested','searching');
  if not found then return false; end if;

  v_service := lower(coalesce(v_booking.service_type,'') || ' ' || coalesce(v_booking.booking_details->>'service',''));
  v_is_driver_booking := v_service ~ 'spare[ _-]?driver|chauffeur|(^|[^a-z])driver([^a-z]|$)';

  if v_is_driver_booking then
    -- A Driver Booking is not an auto-dispatch request. It stays available
    -- until its scheduled start time (with a 30-minute late-arrival grace).
    if v_booking.scheduled_at is not null and v_booking.scheduled_at < now() - interval '30 minutes' then
      return false;
    end if;
    if v_booking.scheduled_at is null then
      v_search_started_at := case
        when coalesce(v_booking.booking_details->>'search_started_at','') ~ '^[0-9]{4}-[0-9]{2}-[0-9]{2}T'
          then (v_booking.booking_details->>'search_started_at')::timestamptz
        else v_booking.created_at
      end;
      if v_search_started_at <= now() - interval '60 seconds' then return false; end if;
    end if;
  else
    if v_booking.scheduled_at is null then
      v_search_started_at := case
        when coalesce(v_booking.booking_details->>'search_started_at','') ~ '^[0-9]{4}-[0-9]{2}-[0-9]{2}T'
          then (v_booking.booking_details->>'search_started_at')::timestamptz
        else v_booking.created_at
      end;
      if v_search_started_at <= now() - interval '60 seconds' then return false; end if;
    elsif v_booking.scheduled_at > now() + interval '10 minutes'
       or v_booking.scheduled_at < now() - interval '30 minutes' then
      return false;
    end if;
  end if;

  select * into v_partner
  from public.driver_profiles
  where user_id = p_driver_id
    and is_online = true
    and is_active = true
    and coalesce(is_blocked,false) = false
    and approval_status = 'approved'
    and current_lat is not null
    and current_lng is not null
    and location_updated_at > now() - interval '5 minutes';
  if not found then return false; end if;

  if exists (
    select 1 from public.driver_wallets w
    where w.driver_user_id = p_driver_id
      and (w.is_online_blocked = true or w.balance < -200)
  ) then return false; end if;

  if v_is_driver_booking then
    if coalesce(v_partner.driver_type, '') <> 'spare_driver' then return false; end if;
  else
    v_required_class := public.qorz_partner_vehicle_class(v_booking.vehicle_type);
    if v_required_class is null or v_partner.driver_type <> 'cab_driver' then return false; end if;
    if public.qorz_partner_vehicle_class(v_partner.vehicle_type) <> v_required_class then return false; end if;
  end if;

  v_pickup_lat := public.qorz_partner_safe_number(v_booking.booking_details->>'pickup_lat');
  v_pickup_lng := public.qorz_partner_safe_number(v_booking.booking_details->>'pickup_lng');
  if v_pickup_lat is null or v_pickup_lng is null then return false; end if;

  v_distance := public.qorz_partner_distance_km(
    v_partner.current_lat, v_partner.current_lng, v_pickup_lat, v_pickup_lng
  );

  return v_distance is not null and v_distance <= 5;
end
$function$;

CREATE OR REPLACE FUNCTION public.qorz_driver_booking_eligible_heroes(p_booking_id uuid)
RETURNS TABLE(partner_user_id uuid)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
declare
  v_booking public.bookings%rowtype;
  v_service text;
  v_pickup_lat double precision;
  v_pickup_lng double precision;
begin
  if auth.uid() is null then
    raise exception 'Authentication required';
  end if;

  select * into v_booking
  from public.bookings
  where id = p_booking_id
    and user_id = auth.uid()
    and assigned_driver_id is null
    and status in ('requested','searching');
  if not found then
    raise exception 'Open booking not found for this customer';
  end if;

  v_service := lower(coalesce(v_booking.service_type,'') || ' ' || coalesce(v_booking.booking_details->>'service',''));
  if v_service !~ 'spare[ _-]?driver|chauffeur|(^|[^a-z])driver([^a-z]|$)' then
    raise exception 'This booking is not a Driver Booking marketplace request';
  end if;
  if v_booking.scheduled_at is not null and v_booking.scheduled_at < now() - interval '30 minutes' then
    return;
  end if;
  if v_booking.scheduled_at is null and v_booking.created_at <= now() - interval '60 seconds' then
    return;
  end if;

  v_pickup_lat := public.qorz_partner_safe_number(v_booking.booking_details->>'pickup_lat');
  v_pickup_lng := public.qorz_partner_safe_number(v_booking.booking_details->>'pickup_lng');
  if v_pickup_lat is null or v_pickup_lng is null then
    return;
  end if;

  return query
  select p.user_id
  from public.driver_profiles p
  where coalesce(p.driver_type,'') = 'spare_driver'
    and p.approval_status = 'approved'
    and p.is_active = true
    and p.is_online = true
    and coalesce(p.is_blocked,false) = false
    and p.current_lat is not null
    and p.current_lng is not null
    and p.location_updated_at > now() - interval '5 minutes'
    and not exists (
      select 1 from public.driver_wallets w
      where w.driver_user_id = p.user_id
        and (w.is_online_blocked = true or w.balance < -200)
    )
    and public.qorz_partner_distance_km(
      p.current_lat, p.current_lng, v_pickup_lat, v_pickup_lng
    ) <= 5
  order by public.qorz_partner_distance_km(
    p.current_lat, p.current_lng, v_pickup_lat, v_pickup_lng
  ) asc, p.user_id
  limit 500;
end
$function$;

REVOKE ALL ON FUNCTION public.qorz_driver_booking_eligible_heroes(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.qorz_driver_booking_eligible_heroes(uuid) TO authenticated;

CREATE OR REPLACE FUNCTION public.qorz_partner_open_bookings()
RETURNS TABLE(
  id uuid, user_id uuid, booking_code text, service_type text, vehicle_type text,
  pickup text, dropoff text, scheduled_at timestamp with time zone,
  estimated_fare numeric, status text, created_at timestamp with time zone,
  booking_details jsonb, distance_km double precision
)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
begin
  if auth.uid() is null then
    raise exception 'Authentication required';
  end if;

  return query
  select
    b.id, b.user_id, b.booking_code, b.service_type, b.vehicle_type,
    b.pickup, b.dropoff, b.scheduled_at, b.estimated_fare, b.status,
    b.created_at, b.booking_details,
    public.qorz_partner_distance_km(
      p.current_lat, p.current_lng,
      public.qorz_partner_safe_number(b.booking_details->>'pickup_lat'),
      public.qorz_partner_safe_number(b.booking_details->>'pickup_lng')
    ) as distance_km
  from public.bookings b
  join public.driver_profiles p on p.user_id = auth.uid()
  where b.assigned_driver_id is null
    and b.status in ('requested','searching')
    and (
      (
        lower(coalesce(b.service_type,'') || ' ' || coalesce(b.booking_details->>'service',''))
          ~ 'spare[ _-]?driver|chauffeur|(^|[^a-z])driver([^a-z]|$)'
        and (b.scheduled_at is null or b.scheduled_at >= now() - interval '30 minutes')
      )
      or
      (
        lower(coalesce(b.service_type,'') || ' ' || coalesce(b.booking_details->>'service',''))
          !~ 'spare[ _-]?driver|chauffeur|(^|[^a-z])driver([^a-z]|$)'
        and (
          b.scheduled_at is null
          or (
            b.scheduled_at <= now() + interval '10 minutes'
            and b.scheduled_at >= now() - interval '30 minutes'
          )
        )
      )
    )
    and (
      lower(coalesce(b.service_type,'') || ' ' || coalesce(b.booking_details->>'service',''))
        ~ 'spare[ _-]?driver|chauffeur|(^|[^a-z])driver([^a-z]|$)'
      or not exists (
        select 1 from public.partner_booking_responses r
        where r.booking_id = b.id and r.partner_user_id = auth.uid()
      )
    )
    and public.qorz_partner_can_receive_booking(b.id, auth.uid())
  order by
    coalesce(b.scheduled_at, b.created_at) asc,
    public.qorz_partner_distance_km(
      p.current_lat, p.current_lng,
      public.qorz_partner_safe_number(b.booking_details->>'pickup_lat'),
      public.qorz_partner_safe_number(b.booking_details->>'pickup_lng')
    ) asc nulls last,
    b.created_at asc
  limit 50;
end
$function$;

CREATE OR REPLACE FUNCTION public.qorz_partner_accept_booking(p_booking_id uuid)
RETURNS SETOF public.bookings
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
declare
  v_partner public.driver_profiles%rowtype;
  v_booking public.bookings%rowtype;
  v_updated public.bookings%rowtype;
  v_now timestamptz := now();
  v_service text;
  v_is_driver_booking boolean;
begin
  if auth.uid() is null then
    raise exception 'Authentication required';
  end if;

  select * into v_booking
  from public.bookings
  where id = p_booking_id
  for update;

  if not found
     or v_booking.assigned_driver_id is not null
     or v_booking.status not in ('requested','searching') then
    raise exception 'This booking is no longer available.';
  end if;

  v_service := lower(coalesce(v_booking.service_type,'') || ' ' || coalesce(v_booking.booking_details->>'service',''));
  v_is_driver_booking := v_service ~ 'spare[ _-]?driver|chauffeur|(^|[^a-z])driver([^a-z]|$)';

  if v_is_driver_booking then
    if v_booking.scheduled_at is not null and v_booking.scheduled_at < v_now - interval '30 minutes' then
      raise exception 'This Driver Booking has passed its pickup time.';
    end if;
  elsif v_booking.scheduled_at is not null
     and (v_booking.scheduled_at > v_now + interval '10 minutes'
       or v_booking.scheduled_at < v_now - interval '30 minutes') then
    raise exception 'This booking is outside its scheduled pickup window.';
  end if;

  if not v_is_driver_booking and exists (
    select 1 from public.partner_booking_responses r
    where r.booking_id = p_booking_id and r.partner_user_id = auth.uid()
  ) then
    raise exception 'You already declined this booking.';
  end if;

  select * into v_partner
  from public.driver_profiles
  where user_id = auth.uid()
  for update;

  if not found or not public.qorz_partner_can_receive_booking(p_booking_id, auth.uid()) then
    raise exception 'This booking is not eligible for your registered partner type or pickup distance.';
  end if;

  update public.bookings b
  set assigned_driver_id = auth.uid(),
      assigned_at = v_now,
      status = 'accepted',
      booking_details = coalesce(b.booking_details, '{}'::jsonb) || jsonb_build_object(
        'driver_name', coalesce(v_partner.full_name, 'QORZ Partner Driver'),
        'driver_phone', v_partner.phone,
        'driver_vehicle_type', v_partner.vehicle_type,
        'driver_vehicle_number', v_partner.vehicle_number,
        'driver_latitude', v_partner.current_lat,
        'driver_longitude', v_partner.current_lng,
        'driver_location_updated_at', v_now
      )
  where b.id = p_booking_id
    and b.assigned_driver_id is null
    and b.status in ('requested','searching')
  returning b.* into v_updated;

  if not found then
    raise exception 'This booking was just accepted by another partner.';
  end if;
  return next v_updated;
end
$function$;

-- Preserve authenticated access to the existing RPC entry points.
GRANT EXECUTE ON FUNCTION public.qorz_partner_open_bookings() TO authenticated;
GRANT EXECUTE ON FUNCTION public.qorz_partner_can_receive_booking(uuid, uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION public.qorz_partner_accept_booking(uuid) TO authenticated;
