-- Send Customer-targeted admin announcements/offers/coupons through FCM.
-- Staged for review only; do not apply to production without approval.
create or replace function public.qorz_notify_customer_announcement()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
  project_url text;
  dispatch_secret text;
begin
  if new.recipient_user_id is null and coalesce(new.recipient_group,'') not in ('customer','all') then
    return new;
  end if;
  select decrypted_secret into project_url from vault.decrypted_secrets where name='qorz_project_url' limit 1;
  select decrypted_secret into dispatch_secret from vault.decrypted_secrets where name='qorz_scheduled_dispatch_secret' limit 1;
  if project_url is null or dispatch_secret is null then
    raise warning 'QORZ Customer announcement push webhook is not configured in Vault';
    return new;
  end if;
  perform net.http_post(
    url := project_url || '/functions/v1/notify-customer-announcement',
    headers := jsonb_build_object('Content-Type','application/json','x-qorz-scheduled-dispatch',dispatch_secret),
    body := jsonb_build_object('type','INSERT','table',tg_table_name,'record',to_jsonb(new)),
    timeout_milliseconds := 10000
  );
  return new;
end;
$$;
drop trigger if exists qorz_customer_announcement_push on public.qorz_notifications;
create trigger qorz_customer_announcement_push
after insert on public.qorz_notifications
for each row execute function public.qorz_notify_customer_announcement();
