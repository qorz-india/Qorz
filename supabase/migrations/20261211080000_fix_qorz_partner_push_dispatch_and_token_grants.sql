-- Restore the service-role permissions required by the native Hero FCM registration
-- and fix the PL/pgSQL output-variable ambiguity in booking dispatch.
grant select, insert, update on table public.partner_push_tokens to service_role;

create or replace function public.qorz_partner_dispatch_targets(p_booking_id uuid)
returns table(user_id uuid, distance_km double precision)
language plpgsql
security definer
set search_path to ''
as $function$
declare
  v_booking public.bookings%rowtype;
  v_service text;
  v_class text;
  v_lat double precision;
  v_lng double precision;
  v_has_nearby boolean;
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

  if not found then
    return;
  end if;

  v_service := lower(coalesce(v_booking.service_type, '') || ' ' || coalesce(v_booking.booking_details->>'service', ''));
  if v_service ~ 'spare[ _-]?driver|chauffeur|(^|[^a-z])driver([^a-z]|$)' then
    v_class := 'spare_driver';
  else
    v_class := public.qorz_partner_vehicle_class(v_booking.vehicle_type);
  end if;
  if v_class is null then
    return;
  end if;

  v_lat := public.qorz_partner_safe_number(v_booking.booking_details->>'pickup_lat');
  v_lng := public.qorz_partner_safe_number(v_booking.booking_details->>'pickup_lng');
  if v_lat is null or v_lng is null then
    return;
  end if;

  return query
  with eligible as (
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
        select 1
        from public.driver_wallets w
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
  ),
  ranked as (
    select
      eligible.user_id,
      eligible.km,
      row_number() over (order by eligible.km, eligible.user_id) as position,
      bool_or(eligible.km <= 5) over () as any_within_five
    from eligible
    where eligible.km is not null
  )
  select ranked.user_id, ranked.km
  from ranked
  where (ranked.any_within_five and ranked.km <= 5)
     or (not ranked.any_within_five and ranked.position = 1)
  order by ranked.km;
end;
$function$;

revoke all on function public.qorz_partner_dispatch_targets(uuid) from public, anon, authenticated;
grant execute on function public.qorz_partner_dispatch_targets(uuid) to service_role;
