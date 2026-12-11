-- Keep OTP authentication identifiers and provider template IDs intact.
-- Replace remaining non-authentication database references with QORZ objects.
begin;

create or replace function public.admin_adjust_driver_wallet(
  p_driver_user_id uuid, p_amount numeric, p_kind text, p_reason text,
  p_admin_id uuid, p_admin_email text
)
returns jsonb language plpgsql security definer set search_path to ''
as $function$
declare current_balance numeric(12,2); next_balance numeric(12,2);
begin
  if p_kind not in ('recharge','adjustment') or p_amount = 0 or p_reason is null or length(trim(p_reason)) = 0 then raise exception 'Invalid wallet adjustment details'; end if;
  if p_kind = 'recharge' and p_amount < 0 then raise exception 'Recharge amount must be positive'; end if;
  select balance into current_balance from public.driver_wallets where driver_user_id = p_driver_user_id for update;
  if not found then raise exception 'Driver wallet not found'; end if;
  next_balance := current_balance + p_amount;
  if next_balance < -200 then raise exception 'Wallet cannot go below -₹200 through manual adjustment'; end if;
  update public.driver_wallets set balance = next_balance, is_online_blocked = (next_balance < -200), updated_at = now() where driver_user_id = p_driver_user_id;
  insert into public.wallet_transactions(driver_user_id, transaction_type, amount, balance_after, reference_type, reference_id, description, payment_status, created_at)
  values (p_driver_user_id, p_kind, abs(p_amount), next_balance, 'admin_adjustment', p_admin_id::text, trim(p_reason) || ' · Admin: ' || coalesce(p_admin_email, p_admin_id::text), 'success', now());
  insert into public.qorz_admin_audit_log(admin_user_id, admin_email, action, target_type, target_id, details)
  values (p_admin_id, p_admin_email, case when p_kind = 'recharge' then 'wallet_recharge' else 'wallet_adjustment' end, 'driver_wallet', p_driver_user_id::text, jsonb_build_object('amount', p_amount, 'reason', trim(p_reason), 'balance_before', current_balance, 'balance_after', next_balance));
  return jsonb_build_object('success', true, 'balance', next_balance, 'is_online_blocked', (next_balance < -200));
end
$function$;

create or replace function public.admin_cancel_booking_and_refund(p_booking_id uuid, p_admin_id uuid, p_admin_email text)
returns jsonb language plpgsql security definer set search_path to ''
as $function$
declare b public.bookings%rowtype; refund_amount numeric(12,2) := 0; new_balance numeric(12,2) := 0;
begin
  select * into b from public.bookings where id = p_booking_id for update;
  if not found then raise exception 'Booking not found'; end if;
  if b.status = 'completed' then raise exception 'Completed bookings cannot be cancelled'; end if;
  if b.status = 'cancelled' then raise exception 'Booking is already cancelled'; end if;
  if lower(coalesce(b.payment_status,'')) in ('paid','success','completed') then refund_amount := greatest(coalesce(b.payment_amount,0),0); end if;
  update public.bookings set status = 'cancelled', payment_status = case when refund_amount > 0 then 'refunded' else payment_status end,
    payment_notes = concat_ws(E'\\n', payment_notes, 'Cancelled by QORZ Admin'), payment_updated_at = now()
  where id = p_booking_id;
  if refund_amount > 0 then
    insert into public.customer_wallets(user_id,balance,updated_at) values(b.user_id,refund_amount,now())
    on conflict(user_id) do update set balance = public.customer_wallets.balance + excluded.balance, updated_at = now()
    returning balance into new_balance;
    insert into public.customer_wallet_transactions(user_id,booking_id,amount,transaction_type,description)
    values(b.user_id,b.id,refund_amount,'refund','Refund for cancelled booking '||b.booking_code);
  end if;
  insert into public.qorz_notifications(recipient_user_id,recipient_group,title,message,created_by,delivery_status)
  values(b.user_id,'customer','QORZ booking cancelled',
    'Your booking '||b.booking_code||' has been cancelled by QORZ support.'||
      case when refund_amount > 0 then ' A refund of ₹'||to_char(refund_amount,'FM999999990.00')||' has been credited to your QORZ wallet.' else '' end,
    p_admin_id,'queued');
  insert into public.qorz_admin_audit_log(admin_user_id,admin_email,action,target_type,target_id,details)
  values(p_admin_id,p_admin_email,'booking_cancelled','booking',b.id::text,
    jsonb_build_object('booking_code',b.booking_code,'refund_amount',refund_amount,'customer_wallet_balance',new_balance));
  return jsonb_build_object('success',true,'refund_amount',refund_amount,'wallet_balance',new_balance);
end
$function$;

commit;
