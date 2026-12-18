-- Keep full Hero bank account numbers out of the broadly readable driver profile row.
create table if not exists public.hero_bank_details (
  hero_user_id uuid primary key references auth.users(id) on delete cascade,
  account_holder text not null,
  account_number text not null,
  account_last4 text not null,
  ifsc text not null,
  updated_at timestamptz not null default now()
);
alter table public.hero_bank_details enable row level security;
revoke all on public.hero_bank_details from anon, authenticated;
grant select,insert,update,delete on public.hero_bank_details to service_role;

insert into public.hero_bank_details(hero_user_id,account_holder,account_number,account_last4,ifsc,updated_at)
select user_id,bank_account_holder,bank_account_number,
       coalesce(bank_account_last4,right(bank_account_number,4)),
       bank_ifsc,now()
from public.driver_profiles
where coalesce(bank_account_number,'') <> ''
  and coalesce(bank_account_holder,'') <> ''
  and coalesce(bank_ifsc,'') <> ''
on conflict(hero_user_id) do nothing;

update public.driver_profiles
set bank_account_number = null
where bank_account_number is not null;
