-- Expose the authenticated Partner decline operation through the public PostgREST schema.
-- The implementation remains private and keeps its booking-row lock / race protection.
create or replace function public.yrel_partner_decline_booking(p_booking_id uuid)
returns boolean
language plpgsql
security definer
set search_path = public, private, pg_temp
as $$
begin
  if auth.uid() is null then
    raise exception 'Authentication required';
  end if;
  return private.yrel_partner_decline_booking(p_booking_id);
end;
$$;

revoke all on function public.yrel_partner_decline_booking(uuid) from public, anon;
grant execute on function public.yrel_partner_decline_booking(uuid) to authenticated;
