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
  select * into v_booking from public.bookings
  where id=p_booking_id and assigned_driver_id is null and status in ('requested','searching')
    and scheduled_at is null
    and coalesce(case when coalesce(booking_details->>'search_started_at','') ~ '^\\d{4}-\\d{2}-\\d{2}T'
      then (booking_details->>'search_started_at')::timestamptz else created_at end,created_at) > now()-interval '60 seconds';
  if not found then return false; end if;

  select * into v_partner from public.driver_profiles
  where user_id=p_driver_id and is_online=true and is_active=true and approval_status='approved';
  if not found then return false; end if;
  if exists(select 1 from public.driver_wallets w where w.driver_user_id=p_driver_id and (w.is_online_blocked=true or w.balance < -200)) then return false; end if;

  v_service:=lower(coalesce(v_booking.service_type,'')||' '||coalesce(v_booking.booking_details->>'service',''));
  if v_service ~ 'spare[ _-]?driver|chauffeur|(^|[^a-z])driver([^a-z]|$)' then
    v_required_class:='spare_driver';
    if v_partner.driver_type<>'spare_driver' then return false; end if;
  else
    v_required_class:=public.yrel_partner_vehicle_class(v_booking.vehicle_type);
    if v_required_class is null or v_partner.driver_type<>'cab_driver' then return false; end if;
    if public.yrel_partner_vehicle_class(v_partner.vehicle_type)<>v_required_class then return false; end if;
  end if;

  v_pickup_lat:=public.yrel_partner_safe_number(v_booking.booking_details->>'pickup_lat');
  v_pickup_lng:=public.yrel_partner_safe_number(v_booking.booking_details->>'pickup_lng');
  if v_pickup_lat is null or v_pickup_lng is null or v_partner.current_lat is null or v_partner.current_lng is null then return false; end if;
  v_distance:=public.yrel_partner_distance_km(v_partner.current_lat,v_partner.current_lng,v_pickup_lat,v_pickup_lng);

  with eligible as (
    select p.user_id,public.yrel_partner_distance_km(p.current_lat,p.current_lng,v_pickup_lat,v_pickup_lng) as distance_km
    from public.driver_profiles p
    where p.is_online=true and p.is_active=true and p.approval_status='approved'
      and p.current_lat is not null and p.current_lng is not null
      and not exists(select 1 from public.driver_wallets w where w.driver_user_id=p.user_id and (w.is_online_blocked=true or w.balance < -200))
      and ((v_required_class='spare_driver' and p.driver_type='spare_driver')
        or (v_required_class<>'spare_driver' and p.driver_type='cab_driver' and public.yrel_partner_vehicle_class(p.vehicle_type)=v_required_class))
  ), ranked as (
    select user_id,distance_km,row_number() over(order by distance_km,user_id) as position
    from eligible where distance_km is not null
  )
  select bool_or(distance_km<=5),(array_agg(user_id order by position))[1]
  into v_any_within_five,v_nearest_driver
  from ranked;

  if coalesce(v_any_within_five,false) then return v_distance<=5; end if;
  return v_nearest_driver=p_driver_id;
end;
$$;
