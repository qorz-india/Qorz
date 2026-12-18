-- QORZ Hero KYC decision states and refundable first-duty activation deposit.
alter table public.driver_profiles
  add column if not exists kyc_status text not null default 'not_submitted',
  add column if not exists identity_verification_status text not null default 'pending',
  add column if not exists vehicle_documents_status text not null default 'not_required',
  add column if not exists duty_eligibility_status text not null default 'blocked',
  add column if not exists first_activation_deposit_status text not null default 'not_paid',
  add column if not exists first_activation_deposit_paid_at timestamptz,
  add column if not exists first_activation_deposit_refund_due_at timestamptz,
  add column if not exists first_activation_deposit_refunded_at timestamptz;

do $$ begin
  alter table public.driver_profiles add constraint driver_profiles_kyc_status_check check (kyc_status in ('not_submitted','identity_pending','admin_review','vehicle_pending','approved','rejected'));
exception when duplicate_object then null; end $$;
do $$ begin
  alter table public.driver_profiles add constraint driver_profiles_identity_status_check check (identity_verification_status in ('pending','auto_approved','admin_review','rejected'));
exception when duplicate_object then null; end $$;
do $$ begin
  alter table public.driver_profiles add constraint driver_profiles_vehicle_status_check check (vehicle_documents_status in ('not_required','pending','admin_review','approved','expired'));
exception when duplicate_object then null; end $$;
do $$ begin
  alter table public.driver_profiles add constraint driver_profiles_duty_eligibility_check check (duty_eligibility_status in ('blocked','eligible','deposit_required'));
exception when duplicate_object then null; end $$;
do $$ begin
  alter table public.driver_profiles add constraint driver_profiles_activation_deposit_check check (first_activation_deposit_status in ('not_paid','paid','refund_due','refunded'));
exception when duplicate_object then null; end $$;

create table if not exists public.hero_activation_deposits (
  id uuid primary key default gen_random_uuid(),
  hero_user_id uuid not null,
  amount numeric(12,2) not null default 350 check (amount=350),
  status text not null default 'paid' check (status in ('paid','refund_due','refunded','failed')),
  payment_reference text,
  paid_at timestamptz not null default now(),
  refund_due_at timestamptz not null default now()+interval '15 days',
  refunded_at timestamptz,
  refund_reference text,
  created_at timestamptz not null default now()
);
create unique index if not exists hero_activation_one_paid_deposit
 on public.hero_activation_deposits(hero_user_id) where status in ('paid','refund_due');
create index if not exists hero_activation_refund_due_idx
 on public.hero_activation_deposits(refund_due_at) where status='refund_due';
alter table public.hero_activation_deposits enable row level security;
revoke all on public.hero_activation_deposits from anon, authenticated;
grant select,insert,update,delete on public.hero_activation_deposits to service_role;
