-- QORZ Hero split wallets and subscription ledger
create table if not exists public.recharge_wallet (
  hero_user_id uuid primary key references auth.users(id) on delete cascade,
  balance numeric(12,2) not null default 0,
  currency text not null default 'INR',
  updated_at timestamptz not null default now()
);
create table if not exists public.withdrawal_wallet (
  hero_user_id uuid primary key references auth.users(id) on delete cascade,
  balance numeric(12,2) not null default 0,
  currency text not null default 'INR',
  updated_at timestamptz not null default now()
);
create table if not exists public.recharge_history (
  id uuid primary key default gen_random_uuid(),
  hero_user_id uuid not null references auth.users(id) on delete cascade,
  amount numeric(12,2) not null check(amount > 0),
  provider text not null default 'cashfree',
  provider_order_id text not null unique,
  provider_payment_id text,
  status text not null default 'pending' check(status in ('pending','success','failed')),
  balance_after numeric(12,2),
  created_at timestamptz not null default now(),
  completed_at timestamptz
);
create table if not exists public.withdrawal_history (
  id uuid primary key default gen_random_uuid(),
  hero_user_id uuid not null references auth.users(id) on delete cascade,
  amount numeric(12,2) not null check(amount > 0),
  provider text not null default 'cashfree',
  provider_transfer_id text unique,
  status text not null default 'pending' check(status in ('pending','processing','success','failed','reversed')),
  destination_type text not null,
  destination_masked text,
  failure_reason text,
  balance_after numeric(12,2),
  created_at timestamptz not null default now(),
  completed_at timestamptz
);
create table if not exists public.hero_payout_accounts (
  hero_user_id uuid primary key references auth.users(id) on delete cascade,
  beneficiary_name text not null,
  account_number_encrypted text,
  ifsc text,
  upi_id text,
  account_type text not null check(account_type in ('bank','upi')),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  check ((account_type='bank' and account_number_encrypted is not null and ifsc is not null) or (account_type='upi' and upi_id is not null))
);
create table if not exists public.deductions (
  id uuid primary key default gen_random_uuid(),
  hero_user_id uuid not null references auth.users(id) on delete cascade,
  ride_id text,
  reason text not null check(reason in ('daily_subscription','per_ride_fee','commission')),
  amount numeric(12,2) not null check(amount > 0),
  balance_after numeric(12,2) not null,
  reference_id text,
  created_at timestamptz not null default now(),
  unique(hero_user_id, reason, reference_id)
);
create table if not exists public.subscriptions (
  hero_user_id uuid primary key references auth.users(id) on delete cascade,
  plan_type text not null check(plan_type in ('daily','per_ride')),
  daily_amount numeric(12,2) not null default 99,
  per_ride_amount numeric(12,2) not null default 15,
  active_date date not null,
  status text not null default 'active' check(status in ('active','expired','cancelled')),
  rides_today integer not null default 0,
  total_cut_today numeric(12,2) not null default 0,
  updated_at timestamptz not null default now()
);
create table if not exists public.cashfree_payment_orders (
  order_id text primary key,
  hero_user_id uuid not null references auth.users(id) on delete cascade,
  amount numeric(12,2) not null check(amount > 0),
  payment_session_id text not null,
  status text not null default 'created' check(status in ('created','pending','success','failed')),
  cf_payment_id text,
  created_at timestamptz not null default now(),
  completed_at timestamptz
);
alter table public.recharge_wallet enable row level security;
alter table public.withdrawal_wallet enable row level security;
alter table public.recharge_history enable row level security;
alter table public.withdrawal_history enable row level security;
alter table public.hero_payout_accounts enable row level security;
alter table public.deductions enable row level security;
alter table public.subscriptions enable row level security;
alter table public.cashfree_payment_orders enable row level security;
do $$ declare t text; begin
 foreach t in array array['recharge_wallet','withdrawal_wallet','recharge_history','withdrawal_history','hero_payout_accounts','deductions','subscriptions','cashfree_payment_orders'] loop
  execute format('drop policy if exists %I on public.%I', t||'_hero_read', t);
  execute format('create policy %I on public.%I for select to authenticated using (hero_user_id = auth.uid())', t||'_hero_read', t);
 end loop;
end $$;
-- Preserve existing Hero balances as starting balances; old driver_wallets remain untouched for compatibility.
insert into public.recharge_wallet(hero_user_id,balance,currency)
select driver_user_id,balance,currency from public.driver_wallets
on conflict(hero_user_id) do nothing;
insert into public.withdrawal_wallet(hero_user_id,balance,currency)
select driver_user_id,withdrawable_balance,currency from public.driver_wallets
on conflict(hero_user_id) do nothing;
