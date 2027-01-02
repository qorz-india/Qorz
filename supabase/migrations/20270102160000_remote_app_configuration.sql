-- QORZ remote app configuration: presentation and non-critical operational toggles only.
-- Fare, commission, matching, eligibility, payments and booking state remain server-owned.
create table if not exists public.qorz_remote_app_config (
  config_key text primary key check (config_key in (
    'customer_presentation',
    'partner_presentation',
    'customer_notifications',
    'partner_notifications',
    'operational_notices'
  )),
  config_value jsonb not null default '{}'::jsonb
    check (jsonb_typeof(config_value) = 'object'),
  version bigint not null default 1 check (version > 0),
  updated_at timestamptz not null default now(),
  updated_by uuid references auth.users(id)
);

alter table public.qorz_remote_app_config enable row level security;
revoke all on public.qorz_remote_app_config from anon, authenticated;
grant select, insert, update, delete on public.qorz_remote_app_config to service_role;

insert into public.qorz_remote_app_config(config_key, config_value)
values
 ('customer_presentation', '{}'::jsonb),
 ('partner_presentation', '{}'::jsonb),
 ('customer_notifications', '{}'::jsonb),
 ('partner_notifications', '{}'::jsonb),
 ('operational_notices', '{}'::jsonb)
on conflict (config_key) do nothing;

create or replace function public.qorz_remote_app_config_touch()
returns trigger language plpgsql set search_path = public as $$
begin
  new.version := coalesce(old.version, 0) + 1;
  new.updated_at := now();
  return new;
end;
$$;
revoke all on function public.qorz_remote_app_config_touch() from public, anon, authenticated;
drop trigger if exists qorz_remote_app_config_touch on public.qorz_remote_app_config;
create trigger qorz_remote_app_config_touch
before update on public.qorz_remote_app_config
for each row execute function public.qorz_remote_app_config_touch();

comment on table public.qorz_remote_app_config is
'Allowlisted remote presentation and non-critical operational configuration. Never store secrets or pricing, fare, payment, matching, eligibility, or booking business rules here.';
