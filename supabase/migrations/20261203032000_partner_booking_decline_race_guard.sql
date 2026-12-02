create or replace function private.yrel_partner_decline_booking(p_booking_id uuid)
returns boolean
language plpgsql
security definer
set search_path = public, pg_temp
as $$
declare
  v_booking_id uuid;
begin
  if auth.uid() is null then raise exception 'Authentication required'; end if;

  select b.id into v_booking_id
  from public.bookings b
  where b.id = p_booking_id
    and b.assigned_driver_id is null
    and b.status in ('requested', 'searching')
    and b.scheduled_at is null
  for update;

  if not found then return false; end if;

  insert into public.partner_booking_responses (booking_id, partner_user_id, response)
  values (p_booking_id, auth.uid(), 'declined')
  on conflict (booking_id, partner_user_id) do nothing;

  return exists (
    select 1 from public.partner_booking_responses r
    where r.booking_id = p_booking_id
      and r.partner_user_id = auth.uid()
      and r.response = 'declined'
  );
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
  v_booking public.bookings%rowtype;
  v_updated public.bookings%rowtype;
  v_now timestamptz := now();
begin
  if auth.uid() is null then raise exception 'Authentication required'; end if;

  select * into v_booking
  from public.bookings
  where id = p_booking_id
  for update;

  if not found or v_booking.assigned_driver_id is not null
     or v_booking.status not in ('requested','searching')
     or v_booking.scheduled_at is not null then
    raise exception 'This booking is no longer available.';
  end if;

  if exists (
    select 1 from public.partner_booking_responses r
    where r.booking_id = p_booking_id and r.partner_user_id = auth.uid()
  ) then raise exception 'You already declined this booking.'; end if;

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

revoke all on function private.yrel_partner_decline_booking(uuid) from public, anon;
grant execute on function private.yrel_partner_decline_booking(uuid) to authenticated;
revoke all on function public.yrel_partner_accept_booking(uuid) from public, anon;
grant execute on function public.yrel_partner_accept_booking(uuid) to authenticated;
