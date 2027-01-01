-- Hero booking-change and vehicle-document-expiry push notifications.
-- This migration is intentionally staged for review; do not apply to production without approval.

create table if not exists public.qorz_push_notification_events (
  event_key text primary key,
  created_at timestamptz not null default now()
);
alter table public.qorz_push_notification_events enable row level security;
revoke all on public.qorz_push_notification_events from anon, authenticated;
grant select, insert, delete on public.qorz_push_notification_events to service_role;

create or replace function public.qorz_notify_partner_booking_updates()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
  project_url text;
  dispatch_secret text;
begin
  if new.status is not distinct from old.status
     and new.pickup is not distinct from old.pickup
     and new.dropoff is not distinct from old.dropoff
     and new.service_type is not distinct from old.service_type
     and new.vehicle_type is not distinct from old.vehicle_type
     and new.booking_details is not distinct from old.booking_details
     and new.estimated_fare is not distinct from old.estimated_fare
     and new.final_fare is not distinct from old.final_fare
     and new.payment_amount is not distinct from old.payment_amount
     and new.distance_km is not distinct from old.distance_km
     and new.pickup_lat is not distinct from old.pickup_lat
     and new.pickup_lng is not distinct from old.pickup_lng
     and new.drop_lat is not distinct from old.drop_lat
     and new.drop_lng is not distinct from old.drop_lng
     and new.scheduled_at is not distinct from old.scheduled_at then
    return new;
  end if;
  select decrypted_secret into project_url from vault.decrypted_secrets where name = 'qorz_project_url' limit 1;
  select decrypted_secret into dispatch_secret from vault.decrypted_secrets where name = 'qorz_scheduled_dispatch_secret' limit 1;
  if project_url is null or dispatch_secret is null then
    raise warning 'QORZ Hero push webhook is not configured in Vault';
    return new;
  end if;
  perform net.http_post(
    url := project_url || '/functions/v1/notify-partner-updates',
    headers := jsonb_build_object('Content-Type','application/json','x-qorz-scheduled-dispatch',dispatch_secret),
    body := jsonb_build_object('type','booking_update','table',tg_table_name,'event_id',gen_random_uuid()::text,'record',to_jsonb(new),'old_record',to_jsonb(old)),
    timeout_milliseconds := 5000
  );
  return new;
end;
$$;

drop trigger if exists qorz_partner_booking_update_push on public.bookings;
create trigger qorz_partner_booking_update_push
after update of status, pickup, dropoff, service_type, vehicle_type, booking_details, estimated_fare, final_fare, payment_amount, distance_km, pickup_lat, pickup_lng, drop_lat, drop_lng, scheduled_at
on public.bookings
for each row execute function public.qorz_notify_partner_booking_updates();

do $
declare
  existing_job record;
begin
  for existing_job in select jobid from cron.job where jobname = 'qorz-hero-document-expiry-reminders' loop
    perform cron.unschedule(existing_job.jobid);
  end loop;
  perform cron.schedule(
    'qorz-hero-document-expiry-reminders',
    '30 3 * * *',
    $job$
      select net.http_post(
        url := (select decrypted_secret from vault.decrypted_secrets where name = 'qorz_project_url') || '/functions/v1/notify-partner-updates',
        headers := jsonb_build_object(
          'Content-Type','application/json',
          'x-qorz-scheduled-dispatch',(select decrypted_secret from vault.decrypted_secrets where name = 'qorz_scheduled_dispatch_secret')
        ),
        body := '{"type":"document_expiry"}'::jsonb,
        timeout_milliseconds := 10000
      );
    $job$
  );
end;
$$;
