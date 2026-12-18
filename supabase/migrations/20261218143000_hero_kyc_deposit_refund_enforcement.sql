-- QORZ Hero KYC enforcement and one-time refundable activation deposit.
alter table public.driver_profiles
  add column if not exists aadhaar_masked_last4 text,
  add column if not exists pan_masked text,
  add column if not exists bank_account_last4 text,
  add column if not exists identity_name_match_status text not null default 'pending',
  add column if not exists identity_face_match_status text not null default 'pending',
  add column if not exists identity_face_match_score numeric,
  add column if not exists identity_review_reason text,
  add column if not exists kyc_submitted_at timestamptz,
  add column if not exists kyc_reviewed_at timestamptz,
  add column if not exists kyc_reviewed_by uuid,
  add column if not exists insurance_expiry_date date,
  add column if not exists fitness_expiry_date date,
  add column if not exists road_tax_expiry_date date,
  add column if not exists permit_expiry_date date;

alter table public.hero_activation_deposits
  add column if not exists cashfree_order_id text,
  add column if not exists cashfree_payment_id text;

drop index if exists public.hero_activation_one_paid_deposit;
create unique index if not exists hero_activation_one_time_per_hero
  on public.hero_activation_deposits(hero_user_id);
create unique index if not exists hero_activation_cashfree_order_unique
  on public.hero_activation_deposits(cashfree_order_id)
  where cashfree_order_id is not null;

create or replace function public.qorz_record_hero_activation_deposit(
  p_order_id text,
  p_cf_payment_id text
) returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_order public.cashfree_payment_orders%rowtype;
  v_deposit public.hero_activation_deposits%rowtype;
begin
  if coalesce(auth.jwt()->>'role','') <> 'service_role' then
    raise exception 'Service role required';
  end if;
  select * into v_order
  from public.cashfree_payment_orders
  where order_id = p_order_id
  for update;
  if not found or v_order.amount <> 350 then
    raise exception 'Activation payment order not found or amount mismatch';
  end if;

  select * into v_deposit
  from public.hero_activation_deposits
  where hero_user_id = v_order.hero_user_id
  for update;
  if found then
    if v_deposit.cashfree_order_id = p_order_id and v_deposit.status in ('paid','refund_due','refunded') then
      return jsonb_build_object('success',true,'already_recorded',true,'status',v_deposit.status,
        'refund_due_at',v_deposit.refund_due_at);
    end if;
    raise exception 'First activation deposit has already been used for this Hero';
  end if;

  insert into public.hero_activation_deposits(
    hero_user_id, amount, status, payment_reference, cashfree_order_id,
    cashfree_payment_id, paid_at, refund_due_at
  ) values (
    v_order.hero_user_id, 350, 'paid', p_order_id, p_order_id,
    p_cf_payment_id, now(), now() + interval '14 days 23 hours 59 minutes'
  );

  update public.driver_profiles
  set first_activation_deposit_status = 'paid',
      first_activation_deposit_paid_at = now(),
      first_activation_deposit_refund_due_at = now() + interval '14 days 23 hours 59 minutes',
      duty_eligibility_status = case
        when identity_verification_status = 'auto_approved'
          and approval_status in ('approved','verified')
          and (driver_type = 'spare_driver' or vehicle_documents_status = 'approved')
        then 'eligible' else 'blocked' end
  where user_id = v_order.hero_user_id;

  update public.cashfree_payment_orders
  set status = 'success', cf_payment_id = p_cf_payment_id, completed_at = now()
  where order_id = p_order_id;

  return jsonb_build_object('success',true,'already_recorded',false,
    'status','paid','refund_due_at',now() + interval '14 days 23 hours 59 minutes');
end;
$$;

create or replace function public.qorz_process_hero_activation_refunds()
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_row public.hero_activation_deposits%rowtype;
  v_balance numeric(12,2);
  v_count integer := 0;
begin
  for v_row in
    select * from public.hero_activation_deposits
    where status = 'paid' and refund_due_at <= now()
    order by refund_due_at
    for update skip locked
  loop
    insert into public.recharge_wallet(hero_user_id,balance)
    values (v_row.hero_user_id,0)
    on conflict (hero_user_id) do nothing;

    update public.recharge_wallet
    set balance = balance + 350, updated_at = now()
    where hero_user_id = v_row.hero_user_id
    returning balance into v_balance;

    insert into public.recharge_history(
      hero_user_id, amount, provider, provider_order_id,
      provider_payment_id, status, balance_after, completed_at
    ) values (
      v_row.hero_user_id, 350, 'qorz_activation_refund',
      'activation_refund_' || v_row.id::text,
      coalesce(v_row.cashfree_payment_id, v_row.payment_reference),
      'success', v_balance, now()
    );

    update public.hero_activation_deposits
    set status = 'refunded', refunded_at = now(),
        refund_reference = 'recharge_wallet:' || v_row.hero_user_id::text
    where id = v_row.id;

    update public.driver_profiles
    set first_activation_deposit_status = 'refunded',
        first_activation_deposit_refunded_at = now()
    where user_id = v_row.hero_user_id;

    v_count := v_count + 1;
  end loop;
  return jsonb_build_object('processed',v_count);
end;
$$;

revoke all on function public.qorz_record_hero_activation_deposit(text,text) from public, anon, authenticated;
grant execute on function public.qorz_record_hero_activation_deposit(text,text) to service_role;
revoke all on function public.qorz_process_hero_activation_refunds() from public, anon, authenticated;
grant execute on function public.qorz_process_hero_activation_refunds() to service_role, postgres;

-- Run the refund worker every five minutes so wallet credits are issued promptly after day 15.
create extension if not exists pg_cron with schema pg_catalog;

-- If pg_cron is not enabled in this project,
-- the migration still installs the idempotent worker and it can be scheduled
-- from Supabase Scheduled Jobs after enabling pg_cron.
do $$
begin
  if exists (select 1 from pg_extension where extname = 'pg_cron') then
    perform cron.unschedule('qorz-hero-activation-refunds')
      where exists (select 1 from cron.job where jobname = 'qorz-hero-activation-refunds');
    perform cron.schedule(
      'qorz-hero-activation-refunds',
      '*/1 * * * *',
      'select public.qorz_process_hero_activation_refunds();'
    );
  end if;
exception when undefined_table or undefined_function then
  raise notice 'pg_cron is not enabled; schedule qorz_process_hero_activation_refunds hourly in Supabase.';
end $$;
