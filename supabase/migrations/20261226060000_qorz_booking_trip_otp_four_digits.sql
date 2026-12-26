-- Standardize active booking trip-start OTPs to four digits.
begin;
alter table public.booking_trip_otps drop constraint if exists booking_trip_otps_otp_code_check;
-- Existing unused six-digit challenges are rotated, never reused.
update public.booking_trip_otps
set otp_code = lpad((('x' || encode(extensions.gen_random_bytes(4), 'hex'))::bit(32)::bigint % 10000)::text, 4, '0'),
    attempt_count = 0, locked_until = null
where used_at is null and otp_code !~ '^[0-9]{4}$';
alter table public.booking_trip_otps add constraint booking_trip_otps_otp_code_check
  check (used_at is not null or otp_code ~ '^[0-9]{4}$');
CREATE OR REPLACE FUNCTION public.qorz_partner_mark_arrived(p_booking_id uuid)
 RETURNS SETOF bookings
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
declare
  v_booking public.bookings%rowtype;
  v_otp text;
  v_now timestamptz := now();
begin
  if auth.uid() is null then
    raise exception 'Authentication required';
  end if;

  select * into v_booking
  from public.bookings
  where id = p_booking_id
    and assigned_driver_id = auth.uid()
    and status = 'accepted'
  for update;
  if not found then
    raise exception 'This booking is not assigned to you or is no longer accepted.';
  end if;

  v_otp := lpad((('x' || encode(extensions.gen_random_bytes(4), 'hex'))::bit(32)::bigint % 10000)::text, 4, '0');
  insert into public.booking_trip_otps(
    booking_id, customer_user_id, driver_user_id, otp_code,
    created_at, expires_at, used_at, attempt_count, locked_until
  ) values (
    p_booking_id, v_booking.user_id, auth.uid(), v_otp,
    v_now, v_now + interval '4 hours', null, 0, null
  )
  on conflict (booking_id) do update set
    customer_user_id = excluded.customer_user_id,
    driver_user_id = excluded.driver_user_id,
    otp_code = excluded.otp_code,
    created_at = excluded.created_at,
    expires_at = excluded.expires_at,
    used_at = null,
    attempt_count = 0,
    locked_until = null;

  update public.bookings
  set status = 'driver_arrived',
      booking_details = coalesce(booking_details, '{}'::jsonb) || jsonb_build_object('driver_arrived_at', v_now)
  where id = p_booking_id
  returning * into v_booking;

  return next v_booking;
end
$function$
;
commit;