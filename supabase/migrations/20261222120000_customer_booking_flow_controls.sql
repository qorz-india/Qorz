-- Customer booking flow controls:
-- 1) customer cancellation is allowed only before Hero arrival and requires a reason
-- 2) cab dispatch is strictly limited to eligible Heroes within 5 km of pickup coordinates

create or replace function public.customer_cancel_booking(p_booking_id uuid, p_reason text)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_customer_id uuid := auth.uid();
  v_booking public.bookings%rowtype;
begin
  if v_customer_id is null then
    raise exception 'Please login first.';
  end if;
  if length(trim(coalesce(p_reason, ''))) < 5 then
    raise exception 'Please enter a clear cancellation reason.';
  end if;

  select * into v_booking
  from public.bookings
  where id = p_booking_id and user_id = v_customer_id
  for update;

  if not found then
    raise exception 'Booking not found.';
  end if;

  if v_booking.status not in ('requested', 'searching', 'accepted', 'assigned', 'driver_assigned') then
    raise exception 'Cancellation is unavailable after Hero confirms arrival. Please call QORZ Support.';
  end if;

  update public.bookings
  set status = 'cancelled',
      booking_details = coalesce(booking_details, '{}'::jsonb) || jsonb_build_object(
        'cancellation_reason', trim(p_reason),
        'cancellation_fee', 0,
        'cancelled_at', now()
      )
  where id = p_booking_id;

  return jsonb_build_object('success', true, 'booking_id', p_booking_id);
end;
$$;

revoke all on function public.customer_cancel_booking(uuid, text) from public, anon;
grant execute on function public.customer_cancel_booking(uuid, text) to authenticated;

create or replace function public.qorz_block_customer_cancel_after_arrival()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if auth.uid() is not null
     and auth.uid() = old.user_id
     and new.status = 'cancelled' then
    if old.status not in ('requested', 'searching', 'accepted', 'assigned', 'driver_assigned') then
      raise exception 'Cancellation is unavailable after Hero confirms arrival. Please call QORZ Support.';
    end if;
    if length(trim(coalesce(new.booking_details->>'cancellation_reason', ''))) < 5 then
      raise exception 'A cancellation reason is required.';
    end if;
  end if;
  return new;
end;
$$;

drop trigger if exists qorz_block_customer_cancel_after_arrival on public.bookings;
create trigger qorz_block_customer_cancel_after_arrival
before update of status, booking_details on public.bookings
for each row execute function public.qorz_block_customer_cancel_after_arrival();

-- Align the existing booking update guard with the customer cancellation policy.
-- Customers may cancel while the booking is searching or accepted/assigned, but not after arrival.
do $guard$
declare
  v_definition text;
  v_old text := 'old.status in (''requested'',''searching'',''accepted'',''driver_arrived'',''in_progress'')';
  v_new text := 'old.status in (''requested'',''searching'',''accepted'',''assigned'',''driver_assigned'')';
begin
  select pg_get_functiondef('public.qorz_guard_booking_updates()'::regprocedure)
  into v_definition;
  if position(v_old in v_definition) = 0 then
    raise exception 'Could not locate the customer status guard in qorz_guard_booking_updates().';
  end if;
  v_definition := replace(v_definition, v_old, v_new);
  execute v_definition;
end;
$guard$;

create or replace function public.qorz_partner_can_receive_booking(p_booking_id uuid, p_driver_id uuid)
returns boolean
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_booking public.bookings%rowtype;
  v_partner public.driver_profiles%rowtype;
  v_service text;
  v_required_class text;
  v_pickup_lat double precision;
  v_pickup_lng double precision;
  v_distance double precision;
begin
  if auth.uid() is null or auth.uid() <> p_driver_id then return false; end if;

  select * into v_booking
  from public.bookings
  where id = p_booking_id
    and assigned_driver_id is null
    and status in ('requested','searching')
    and (
      (
        scheduled_at is null
        and coalesce(
          case
            when coalesce(booking_details->>'search_started_at','') ~ '^[0-9]{4}-[0-9]{2}-[0-9]{2}T'
              then (booking_details->>'search_started_at')::timestamptz
            else created_at
          end,
          created_at
        ) > now() - interval '60 seconds'
      )
      or (
        scheduled_at is not null
        and scheduled_at <= now() + interval '10 minutes'
        and scheduled_at >= now() - interval '30 minutes'
      )
    );
  if not found then return false; end if;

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

  v_service := lower(coalesce(v_booking.service_type,'') || ' ' || coalesce(v_booking.booking_details->>'service',''));
  if v_service ~ 'spare[ _-]?driver|chauffeur|(^|[^a-z])driver([^a-z]|$)' then
    v_required_class := 'spare_driver';
    if v_partner.driver_type <> 'spare_driver' then return false; end if;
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
end;
$$;

create or replace function public.qorz_partner_dispatch_targets(p_booking_id uuid)
returns table(user_id uuid, distance_km double precision)
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_booking public.bookings%rowtype;
  v_service text;
  v_class text;
  v_lat double precision;
  v_lng double precision;
begin
  if auth.role() <> 'service_role' then
    raise exception 'Service role required';
  end if;

  select * into v_booking
  from public.bookings
  where id = p_booking_id
    and assigned_driver_id is null
    and status in ('requested', 'searching')
    and scheduled_at is null
    and coalesce(
      case
        when coalesce(booking_details->>'search_started_at', '') ~ '^[0-9]{4}-[0-9]{2}-[0-9]{2}T'
          then (booking_details->>'search_started_at')::timestamptz
        else created_at
      end,
      created_at
    ) > now() - interval '60 seconds';

  if not found then return; end if;

  v_service := lower(coalesce(v_booking.service_type, '') || ' ' || coalesce(v_booking.booking_details->>'service', ''));
  if v_service ~ 'spare[ _-]?driver|chauffeur|(^|[^a-z])driver([^a-z]|$)' then
    v_class := 'spare_driver';
  else
    v_class := public.qorz_partner_vehicle_class(v_booking.vehicle_type);
  end if;
  if v_class is null then return; end if;

  v_lat := public.qorz_partner_safe_number(v_booking.booking_details->>'pickup_lat');
  v_lng := public.qorz_partner_safe_number(v_booking.booking_details->>'pickup_lng');
  if v_lat is null or v_lng is null then return; end if;

  return query
  select
    p.user_id,
    public.qorz_partner_distance_km(p.current_lat, p.current_lng, v_lat, v_lng) as km
  from public.driver_profiles p
  where p.is_online = true
    and p.is_active = true
    and coalesce(p.is_blocked, false) = false
    and p.approval_status = 'approved'
    and p.current_lat is not null
    and p.current_lng is not null
    and p.location_updated_at > now() - interval '5 minutes'
    and not exists (
      select 1 from public.driver_wallets w
      where w.driver_user_id = p.user_id
        and (w.is_online_blocked = true or w.balance < -200)
    )
    and (
      (v_class = 'spare_driver' and p.driver_type = 'spare_driver')
      or (
        v_class <> 'spare_driver'
        and p.driver_type = 'cab_driver'
        and public.qorz_partner_vehicle_class(p.vehicle_type) = v_class
      )
    )
    and public.qorz_partner_distance_km(p.current_lat, p.current_lng, v_lat, v_lng) <= 5
  order by km;
end;
$$;
