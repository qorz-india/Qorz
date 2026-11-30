drop policy if exists "Customers read assigned driver profile" on public.driver_profiles;
create policy "Customers read assigned driver profile"
on public.driver_profiles for select to authenticated
using (
  exists (
    select 1 from public.bookings b
    where b.assigned_driver_id = driver_profiles.user_id
      and b.user_id = (select auth.uid())
      and b.status in ('assigned','accepted','in_progress','completed')
      and b.created_at > now() - interval '24 hours'
  )
);