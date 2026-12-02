create table if not exists public.partner_booking_responses (
  booking_id uuid not null references public.bookings(id) on delete cascade,
  partner_user_id uuid not null references auth.users(id) on delete cascade,
  response text not null default 'declined' check (response = 'declined'),
  created_at timestamptz not null default now(),
  primary key (booking_id, partner_user_id)
);

create index if not exists partner_booking_responses_partner_created_idx
  on public.partner_booking_responses (partner_user_id, created_at desc);

alter table public.partner_booking_responses enable row level security;
revoke all on table public.partner_booking_responses from public, anon, authenticated;

create or replace function public.yrel_partner_decline_booking(p_booking_id uuid)
returns boolean
language plpgsql
security definer
set search_path = public, pg_temp
as $$
begin
  if auth.uid() is null then raise exception 'Authentication required'; end if;

  insert into public.partner_booking_responses (booking_id, partner_user_id, response)
  select b.id, auth.uid(), 'declined'
  from public.bookings b
  where b.id = p_booking_id
    and b.assigned_driver_id is null
    and b.status in ('requested', 'searching')
    and b.scheduled_at is null
  on conflict (booking_id, partner_user_id) do nothing;

  return exists (
    select 1 from public.partner_booking_responses r
    where r.booking_id = p_booking_id
      and r.partner_user_id = auth.uid()
      and r.response = 'declined'
  );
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
      and not exists (
        select 1 from public.partner_booking_responses r
        where r.booking_id = b.id and r.partner_user_id = auth.uid()
      )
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

revoke all on function public.yrel_partner_decline_booking(uuid) from public, anon;
grant execute on function public.yrel_partner_decline_booking(uuid) to authenticated;
revoke all on function public.yrel_partner_open_bookings() from public, anon;
grant execute on function public.yrel_partner_open_bookings() to authenticated;
revoke all on function public.yrel_partner_accept_booking(uuid) from public, anon;
grant execute on function public.yrel_partner_accept_booking(uuid) to authenticated;
