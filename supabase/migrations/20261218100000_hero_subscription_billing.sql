-- Atomic Hero subscription billing: ₹25 daily, ₹10 per completed ride.
create or replace function public.qorz_activate_hero_subscription(
  p_hero_user_id uuid,
  p_plan_type text
) returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_today date := (now() at time zone 'Asia/Kolkata')::date;
  v_amount numeric(12,2);
  v_balance numeric(12,2);
  v_existing public.subscriptions%rowtype;
begin
  if coalesce(auth.jwt() ->> 'role', '') <> 'service_role' then
    raise exception 'Not authorized';
  end if;
  if p_plan_type not in ('daily','per_ride') then
    raise exception 'Invalid subscription plan';
  end if;

  perform pg_advisory_xact_lock(hashtextextended(p_hero_user_id::text, 0));

  update public.subscriptions
     set status = 'expired', updated_at = now()
   where hero_user_id = p_hero_user_id
     and status = 'active'
     and plan_type = 'daily'
     and active_date < v_today;

  select * into v_existing
    from public.subscriptions
   where hero_user_id = p_hero_user_id
     and status = 'active'
   for update;

  if found and v_existing.active_date = v_today and v_existing.plan_type = p_plan_type then
    select balance into v_balance from public.recharge_wallet where hero_user_id = p_hero_user_id;
    return jsonb_build_object('success', true, 'already_active', true,
      'plan_type', v_existing.plan_type, 'balance', coalesce(v_balance, 0));
  end if;

  if found and v_existing.plan_type <> p_plan_type then
    raise exception 'Another subscription plan is already active. It cannot be changed until it expires.';
  end if;

  if p_plan_type = 'daily' then
    v_amount := 25;
    select balance into v_balance
      from public.recharge_wallet
     where hero_user_id = p_hero_user_id
     for update;
    if not found then
      raise exception 'Recharge Wallet not found. Please recharge first.';
    end if;
    if v_balance < v_amount then
      raise exception 'Insufficient Recharge Wallet balance. Add at least ₹25.';
    end if;
    update public.recharge_wallet
       set balance = balance - v_amount, updated_at = now()
     where hero_user_id = p_hero_user_id
     returning balance into v_balance;

    insert into public.deductions(hero_user_id, reason, amount, balance_after, reference_id)
    values (p_hero_user_id, 'daily_subscription', v_amount, v_balance,
      'daily:' || to_char(v_today, 'YYYY-MM-DD'));
  else
    select balance into v_balance
      from public.recharge_wallet
     where hero_user_id = p_hero_user_id;
    if v_balance is null then
      raise exception 'Recharge Wallet not found. Please recharge first.';
    end if;
  end if;

  insert into public.subscriptions(
    hero_user_id, plan_type, daily_amount, per_ride_amount,
    active_date, status, rides_today, total_cut_today, updated_at
  ) values (
    p_hero_user_id, p_plan_type, 25, 10, v_today, 'active', 0, 0, now()
  )
  on conflict (hero_user_id) do update set
    plan_type = excluded.plan_type,
    daily_amount = 25,
    per_ride_amount = 10,
    active_date = v_today,
    status = 'active',
    rides_today = 0,
    total_cut_today = 0,
    updated_at = now();

  return jsonb_build_object('success', true, 'already_active', false,
    'plan_type', p_plan_type, 'charged', case when p_plan_type = 'daily' then 25 else 0 end,
    'balance', v_balance);
end;
$$;

revoke all on function public.qorz_activate_hero_subscription(uuid, text) from public, anon, authenticated;
grant execute on function public.qorz_activate_hero_subscription(uuid, text) to service_role;
