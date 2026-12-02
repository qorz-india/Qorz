create table if not exists public.booking_trip_otps (
  booking_id uuid primary key references public.bookings(id) on delete cascade,
  customer_user_id uuid not null references auth.users(id) on delete cascade,
  driver_user_id uuid not null references auth.users(id) on delete cascade,
  otp_code text not null check (otp_code ~ '^[0-9]{6}$'),
  created_at timestamptz not null default now(),
  expires_at timestamptz not null default (now() + interval '4 hours'),
  used_at timestamptz
);
alter table public.booking_trip_otps enable row level security;
revoke all on public.booking_trip_otps from anon, public;
grant select on public.booking_trip_otps to authenticated;
drop policy if exists "Customers can view their own trip start OTP" on public.booking_trip_otps;
create policy "Customers can view their own trip start OTP"
  on public.booking_trip_otps for select to authenticated
  using (customer_user_id = (select auth.uid()));

create or replace function public.yrel_partner_mark_arrived(p_booking_id uuid)
returns setof public.bookings
language plpgsql
security definer
set search_path = public, pg_temp
as $$
declare
  v_booking public.bookings%rowtype;
  v_otp text;
  v_now timestamptz := now();
begin
  if auth.uid() is null then raise exception 'Authentication required'; end if;
  select * into v_booking from public.bookings
    where id=p_booking_id and assigned_driver_id=auth.uid() and status='accepted'
    for update;
  if not found then raise exception 'This booking is not assigned to you or is no longer accepted.'; end if;

  v_otp := lpad((floor(random()*1000000))::int::text,6,'0');
  insert into public.booking_trip_otps(booking_id,customer_user_id,driver_user_id,otp_code,created_at,expires_at,used_at)
  values(p_booking_id,v_booking.user_id,auth.uid(),v_otp,v_now,v_now+interval '4 hours',null)
  on conflict (booking_id) do update set
    customer_user_id=excluded.customer_user_id,
    driver_user_id=excluded.driver_user_id,
    otp_code=excluded.otp_code,
    created_at=excluded.created_at,
    expires_at=excluded.expires_at,
    used_at=null;

  update public.bookings
  set status='driver_arrived',
      booking_details=coalesce(booking_details,'{}'::jsonb) || jsonb_build_object('driver_arrived_at',v_now)
  where id=p_booking_id
  returning * into v_booking;
  return next v_booking;
end;
$$;

create or replace function public.yrel_partner_start_trip(p_booking_id uuid,p_otp text)
returns setof public.bookings
language plpgsql
security definer
set search_path = public, pg_temp
as $$
declare
  v_booking public.bookings%rowtype;
  v_otp public.booking_trip_otps%rowtype;
  v_now timestamptz := now();
begin
  if auth.uid() is null then raise exception 'Authentication required'; end if;
  select * into v_booking from public.bookings
    where id=p_booking_id and assigned_driver_id=auth.uid() and status='driver_arrived'
    for update;
  if not found then raise exception 'Trip is not waiting for its start OTP.'; end if;

  select * into v_otp from public.booking_trip_otps
    where booking_id=p_booking_id and driver_user_id=auth.uid()
    for update;
  if not found or v_otp.used_at is not null or v_otp.expires_at < v_now
     or v_otp.otp_code <> regexp_replace(coalesce(p_otp,''),'\D','','g') then
    raise exception 'Customer OTP is incorrect or expired. Ask the customer to show the current OTP.';
  end if;

  update public.booking_trip_otps set used_at=v_now where booking_id=p_booking_id;
  update public.bookings
  set status='in_progress',
      booking_details=coalesce(booking_details,'{}'::jsonb) || jsonb_build_object(
        'trip_started_at',v_now,
        'trip_base_fare',coalesce((booking_details->>'base_fare')::numeric,estimated_fare),
        'trip_payment_mode',coalesce(booking_details->>'payment_mode','Cash')
      )
  where id=p_booking_id
  returning * into v_booking;
  return next v_booking;
end;
$$;

revoke all on function public.yrel_partner_mark_arrived(uuid) from public, anon;
revoke all on function public.yrel_partner_start_trip(uuid,text) from public, anon;
grant execute on function public.yrel_partner_mark_arrived(uuid) to authenticated;
grant execute on function public.yrel_partner_start_trip(uuid,text) to authenticated;
