-- Separate Hero commission recharge funds from company-funded withdrawable rewards.
alter table public.driver_wallets
  add column if not exists withdrawable_balance numeric(12,2) not null default 0;

alter table public.wallet_transactions
  add column if not exists wallet_type text not null default 'recharge';

alter table public.wallet_transactions
  drop constraint if exists wallet_transactions_wallet_type_check;

alter table public.wallet_transactions
  add constraint wallet_transactions_wallet_type_check
  check (wallet_type in ('recharge', 'withdrawable'));

comment on column public.driver_wallets.balance is
  'Hero recharge balance used for QORZ commission deductions.';
comment on column public.driver_wallets.withdrawable_balance is
  'Company-funded promotional earnings available for Hero withdrawal.';
comment on column public.wallet_transactions.wallet_type is
  'recharge for commission wallet, withdrawable for company promotional credits and withdrawals.';
