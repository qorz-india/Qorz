-- Notify the Customer after each real booking status transition.
-- Secrets stay in Supabase Vault; no service credentials are committed here.
create or replace function public.qorz_notify_customer_booking_status()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
  project_url text;
  dispatch_secret text;
begin
  select decrypted_secret into project_url
  from vault.decrypted_secrets
  where name = 'qorz_project_url'
  limit 1;

  select decrypted_secret into dispatch_secret
  from vault.decrypted_secrets
  where name = 'qorz_scheduled_dispatch_secret'
  limit 1;

  if project_url is null or dispatch_secret is null then
    raise warning 'QORZ booking push webhook is not configured in Vault';
    return new;
  end if;

  perform net.http_post(
    url := project_url || '/functions/v1/notify-customer-booking',
    headers := jsonb_build_object(
      'Content-Type', 'application/json',
      'x-qorz-scheduled-dispatch', dispatch_secret
    ),
    body := jsonb_build_object(
      'type', tg_op,
      'table', tg_table_name,
      'schema', tg_table_schema,
      'record', to_jsonb(new),
      'old_record', to_jsonb(old)
    ),
    timeout_milliseconds := 5000
  );
  return new;
end;
$$;

drop trigger if exists qorz_customer_booking_status_push on public.bookings;
create trigger qorz_customer_booking_status_push
after update of status on public.bookings
for each row
when (old.status is distinct from new.status)
execute function public.qorz_notify_customer_booking_status();

revoke all on function public.qorz_notify_customer_booking_status() from public, anon, authenticated;


-- Deliver every inserted chat message to the other participant, regardless of client.
create or replace function public.qorz_notify_chat_message_push()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
  project_url text;
  dispatch_secret text;
begin
  select decrypted_secret into project_url
  from vault.decrypted_secrets
  where name = 'qorz_project_url'
  limit 1;

  select decrypted_secret into dispatch_secret
  from vault.decrypted_secrets
  where name = 'qorz_scheduled_dispatch_secret'
  limit 1;

  if project_url is null or dispatch_secret is null then
    raise warning 'QORZ chat push webhook is not configured in Vault';
    return new;
  end if;

  perform net.http_post(
    url := project_url || '/functions/v1/notify-customer-chat',
    headers := jsonb_build_object(
      'Content-Type', 'application/json',
      'x-qorz-scheduled-dispatch', dispatch_secret
    ),
    body := jsonb_build_object(
      'type', tg_op,
      'table', tg_table_name,
      'schema', tg_table_schema,
      'record', to_jsonb(new),
      'old_record', null
    ),
    timeout_milliseconds := 5000
  );
  return new;
end;
$$;

drop trigger if exists qorz_chat_message_push on public.chat_messages;
create trigger qorz_chat_message_push
after insert on public.chat_messages
for each row
execute function public.qorz_notify_chat_message_push();

revoke all on function public.qorz_notify_chat_message_push() from public, anon, authenticated;


-- A completed/cancelled trip remains in booking history, but its chat is no longer readable or writable.
-- This closes the Customer and Hero chat surface at the database boundary without deleting history.
drop policy if exists "Booking participants can read chat" on public.chat_messages;
create policy "Active booking participants can read chat"
on public.chat_messages
for select
to authenticated
using (
  exists (
    select 1
    from public.bookings b
    where b.id = chat_messages.booking_id
      and b.assigned_driver_id is not null
      and b.status = any (array[
        'accepted', 'assigned', 'driver_assigned', 'driver_arrived',
        'arrived', 'trip_started', 'in_progress', 'ongoing'
      ]::text[])
      and (
        b.user_id = (select auth.uid())
        or b.assigned_driver_id = (select auth.uid())
      )
  )
);

drop policy if exists "Active booking participants can send chat" on public.chat_messages;
create policy "Active booking participants can send chat"
on public.chat_messages
for insert
to authenticated
with check (
  sender_id = (select auth.uid())
  and exists (
    select 1
    from public.bookings b
    where b.id = chat_messages.booking_id
      and b.assigned_driver_id is not null
      and b.status = any (array[
        'accepted', 'assigned', 'driver_assigned', 'driver_arrived',
        'arrived', 'trip_started', 'in_progress', 'ongoing'
      ]::text[])
      and (
        (chat_messages.sender_type = 'customer' and b.user_id = (select auth.uid()))
        or (chat_messages.sender_type = 'driver' and b.assigned_driver_id = (select auth.uid()))
      )
  )
);
