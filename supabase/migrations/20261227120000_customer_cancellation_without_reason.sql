-- Keep the existing arrival cutoff, but allow customer cancellation without a reason.
create or replace function public.customer_cancel_booking(p_booking_id uuid, p_reason text)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_customer_id uuid := auth.uid();
  v_booking public.bookings%rowtype;
begin
  if v_customer_id is null then raise exception 'Please login first.'; end if;
  select * into v_booking from public.bookings
    where id = p_booking_id and user_id = v_customer_id for update;
  if not found then raise exception 'Booking not found.'; end if;
  if v_booking.status not in ('requested','searching','accepted','assigned','driver_assigned') then
    raise exception 'Cancellation is unavailable after Hero confirms arrival. Please call QORZ Support.';
  end if;
  update public.bookings set status = 'cancelled',
    booking_details = coalesce(booking_details, '{}'::jsonb) || jsonb_build_object(
      'cancellation_reason', nullif(trim(coalesce(p_reason,'')), ''),
      'cancellation_fee', 0, 'cancelled_by', 'customer', 'cancelled_at', now())
    where id = p_booking_id;
  return jsonb_build_object('success', true, 'booking_id', p_booking_id);
end;
$$;

create or replace function public.qorz_block_customer_cancel_after_arrival()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if auth.uid() is not null and auth.uid() = old.user_id and new.status = 'cancelled'
     and old.status not in ('requested','searching','accepted','assigned','driver_assigned') then
    raise exception 'Cancellation is unavailable after Hero confirms arrival. Please call QORZ Support.';
  end if;
  return new;
end;
$$;
