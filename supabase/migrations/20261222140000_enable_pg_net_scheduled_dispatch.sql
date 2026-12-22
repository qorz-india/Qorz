-- Enable pg_net for the scheduled dispatch worker and refresh its cron invocation.
create extension if not exists pg_net;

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
