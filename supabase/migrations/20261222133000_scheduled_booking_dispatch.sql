-- Dispatch scheduled customer bookings to eligible Heroes during the 10-minute pickup window.

create table if not exists public.scheduled_booking_dispatch_attempts (
  booking_id uuid not null references public.bookings(id) on delete cascade,
  partner_user_id uuid not null references auth.users(id) on delete cascade,
  last_notified_at timestamptz not null default now(),
  primary key (booking_id, partner_user_id)
);

alter table public.scheduled_booking_dispatch_attempts enable row level security;
revoke all on table public.scheduled_booking_dispatch_attempts from anon, authenticated;
grant all on table public.scheduled_booking_dispatch_attempts to service_role;

create or replace function public.qorz_validate_scheduled_dispatch_secret(p_secret text)
returns boolean
language plpgsql
security definer
set search_path = ''
as $guard$
begin
  if coalesce(auth.role(), '') <> 'service_role' then
    return false;
  end if;
  return exists (
    select 1
    from vault.decrypted_secrets
    where name = 'qorz_scheduled_dispatch_secret'
      and decrypted_secret = p_secret
  );
end;
$guard$;

revoke all on function public.qorz_validate_scheduled_dispatch_secret(text) from public, anon, authenticated;
grant execute on function public.qorz_validate_scheduled_dispatch_secret(text) to service_role;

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
begin
  if auth.role() <> 'service_role' then
    raise exception 'Service role required';
  end if;

  select * into v_booking
  from public.bookings
  where id = p_booking_id
    and assigned_driver_id is null
    and status in ('requested', 'searching')
    and (
      (
        scheduled_at is null
        and coalesce(
          case
            when coalesce(booking_details->>'search_started_at', '') ~ '^[0-9]{4}-[0-9]{2}-[0-9]{2}T'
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
$function$;

select cron.unschedule(jobid)
from cron.job
where jobname = 'qorz-scheduled-booking-dispatch';

select cron.schedule(
  'qorz-scheduled-booking-dispatch',
  '* * * * *',
  $cron$
    select net.http_post(
      url := (select decrypted_secret from vault.decrypted_secrets where name = 'qorz_project_url') || '/functions/v1/dispatch-scheduled-bookings',
      headers := jsonb_build_object(
        'Content-Type', 'application/json',
        'apikey', (select decrypted_secret from vault.decrypted_secrets where name = 'qorz_publishable_key'),
        'Authorization', 'Bearer ' || (select decrypted_secret from vault.decrypted_secrets where name = 'qorz_publishable_key'),
        'x-qorz-scheduled-dispatch', (select decrypted_secret from vault.decrypted_secrets where name = 'qorz_scheduled_dispatch_secret')
      ),
      body := '{}'::jsonb,
      timeout_milliseconds := 10000
    ) as request_id;
  $cron$
);
