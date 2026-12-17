create or replace function public.qorz_credit_cashfree_recharge(p_order_id text, p_cf_payment_id text)
returns jsonb language plpgsql security definer set search_path=public as $$
declare v_order public.cashfree_payment_orders%rowtype; v_balance numeric(12,2);
begin
 if coalesce(auth.jwt()->>'role','') <> 'service_role' then raise exception 'Service role required'; end if;
 select * into v_order from public.cashfree_payment_orders where order_id=p_order_id for update;
 if not found then raise exception 'Recharge order not found'; end if;
 if v_order.status='success' then
  select balance into v_balance from public.recharge_wallet where hero_user_id=v_order.hero_user_id;
  return jsonb_build_object('success',true,'already_credited',true,'balance',v_balance);
 end if;
 insert into public.recharge_wallet(hero_user_id,balance) values(v_order.hero_user_id,0) on conflict(hero_user_id) do nothing;
 update public.recharge_wallet set balance=balance+v_order.amount,updated_at=now()
 where hero_user_id=v_order.hero_user_id returning balance into v_balance;
 update public.cashfree_payment_orders set status='success',cf_payment_id=p_cf_payment_id,completed_at=now() where order_id=p_order_id;
 update public.recharge_history set status='success',provider_payment_id=p_cf_payment_id,balance_after=v_balance,completed_at=now() where provider_order_id=p_order_id;
 return jsonb_build_object('success',true,'already_credited',false,'balance',v_balance);
end $$;
revoke all on function public.qorz_credit_cashfree_recharge(text,text) from public, anon, authenticated;
grant execute on function public.qorz_credit_cashfree_recharge(text,text) to service_role;
