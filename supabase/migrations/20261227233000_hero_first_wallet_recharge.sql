-- First Hero recharge is spendable wallet credit, never a refundable deposit.
create or replace function public.qorz_credit_hero_first_recharge(p_order_id text,p_cf_payment_id text)
returns jsonb language plpgsql security definer set search_path=public as $$
declare o public.cashfree_payment_orders%rowtype; v_balance numeric(12,2); v_status text;
begin
 if coalesce(auth.jwt()->>'role','') <> 'service_role' then raise exception 'Service role required'; end if;
 select * into o from public.cashfree_payment_orders where order_id=p_order_id for update;
 if not found or o.amount<>350 or o.order_id not like 'qorz_activation_%' then raise exception 'Invalid first recharge order'; end if;
 select first_activation_deposit_status into v_status from public.driver_profiles where user_id=o.hero_user_id for update;
 if not found then raise exception 'Hero profile not found'; end if;
 if o.status='success' then
   select balance into v_balance from public.recharge_wallet where hero_user_id=o.hero_user_id;
   return jsonb_build_object('balance',v_balance,'already_credited',true);
 end if;
 if v_status <> 'not_paid' then raise exception 'First recharge already completed; manual reconciliation required'; end if;
 insert into public.recharge_wallet(hero_user_id,balance) values(o.hero_user_id,0) on conflict(hero_user_id) do nothing;
 update public.recharge_wallet set balance=balance+350,updated_at=now() where hero_user_id=o.hero_user_id returning balance into v_balance;
 insert into public.recharge_history(hero_user_id,amount,provider_order_id,provider_payment_id,status,balance_after,completed_at)
 values(o.hero_user_id,350,p_order_id,p_cf_payment_id,'success',v_balance,now())
 on conflict(provider_order_id) do update set provider_payment_id=excluded.provider_payment_id,status='success',balance_after=excluded.balance_after,completed_at=now();
 update public.cashfree_payment_orders set status='success',cf_payment_id=p_cf_payment_id,completed_at=now() where order_id=p_order_id;
 update public.driver_profiles set first_activation_deposit_status='paid',first_activation_deposit_paid_at=now(),first_activation_deposit_refund_due_at=null where user_id=o.hero_user_id;
 return jsonb_build_object('balance',v_balance,'already_credited',false);
end $$;
revoke all on function public.qorz_credit_hero_first_recharge(text,text) from public,anon,authenticated;
grant execute on function public.qorz_credit_hero_first_recharge(text,text) to service_role;
