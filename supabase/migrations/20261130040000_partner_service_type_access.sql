-- Keep Cab Driver and Spare Driver booking visibility separated at the database layer.
-- Customer and Admin booking policies are unchanged.

drop policy if exists "Approved online drivers can view instant unassigned bookings" on public.bookings;
create policy "Approved online drivers can view instant unassigned bookings"
on public.bookings
for select
to authenticated
using (
  assigned_driver_id is null
  and status = any (array['requested'::text, 'searching'::text])
  and (scheduled_at is null or scheduled_at <= (now() + interval '10 minutes'))
  and exists (
    select 1
    from public.driver_profiles dp
    left join public.driver_wallets dw on dw.driver_user_id = dp.user_id
    where dp.user_id = auth.uid()
      and dp.approval_status = 'approved'
      and dp.is_blocked = false
      and dp.is_online = true
      and dp.last_seen_at > (now() - interval '2 minutes')
      and coalesce(dw.is_online_blocked, false) = false
      and coalesce(dw.balance, 0) >= -200
      and (
        (dp.driver_type = 'cab_driver' and public.bookings.service_type = any (array['cab_city','cab_outstation','rental_city','rental_outstation']))
        or
        (dp.driver_type = 'spare_driver' and public.bookings.service_type = any (array['driver_city','driver_outstation']))
      )
  )
);

drop policy if exists "Online approved drivers can claim open bookings" on public.bookings;
create policy "Online approved drivers can claim open bookings"
on public.bookings
for update
to authenticated
using (
  assigned_driver_id is null
  and status = any (array['requested'::text, 'searching'::text])
  and exists (
    select 1
    from public.driver_profiles dp
    left join public.driver_wallets dw on dw.driver_user_id = dp.user_id
    where dp.user_id = auth.uid()
      and dp.approval_status = 'approved'
      and dp.is_blocked = false
      and dp.is_online = true
      and dp.last_seen_at > (now() - interval '2 minutes')
      and coalesce(dw.is_online_blocked, false) = false
      and coalesce(dw.balance, 0) >= -200
      and (
        (dp.driver_type = 'cab_driver' and public.bookings.service_type = any (array['cab_city','cab_outstation','rental_city','rental_outstation']))
        or
        (dp.driver_type = 'spare_driver' and public.bookings.service_type = any (array['driver_city','driver_outstation']))
      )
  )
)
with check (
  assigned_driver_id = auth.uid()
  and status = 'accepted'
  and exists (
    select 1
    from public.driver_profiles dp
    where dp.user_id = auth.uid()
      and (
        (dp.driver_type = 'cab_driver' and public.bookings.service_type = any (array['cab_city','cab_outstation','rental_city','rental_outstation']))
        or
        (dp.driver_type = 'spare_driver' and public.bookings.service_type = any (array['driver_city','driver_outstation']))
      )
  )
);

drop policy if exists "Partner can update assigned booking status" on public.bookings;
create policy "Partner can update assigned booking status"
on public.bookings
for update
to authenticated
using (
  assigned_driver_id = auth.uid()
  and exists (
    select 1
    from public.driver_profiles dp
    where dp.user_id = auth.uid()
      and (
        (dp.driver_type = 'cab_driver' and public.bookings.service_type = any (array['cab_city','cab_outstation','rental_city','rental_outstation']))
        or
        (dp.driver_type = 'spare_driver' and public.bookings.service_type = any (array['driver_city','driver_outstation']))
      )
  )
)
with check (
  assigned_driver_id = auth.uid()
  and exists (
    select 1
    from public.driver_profiles dp
    where dp.user_id = auth.uid()
      and (
        (dp.driver_type = 'cab_driver' and public.bookings.service_type = any (array['cab_city','cab_outstation','rental_city','rental_outstation']))
        or
        (dp.driver_type = 'spare_driver' and public.bookings.service_type = any (array['driver_city','driver_outstation']))
      )
  )
);
