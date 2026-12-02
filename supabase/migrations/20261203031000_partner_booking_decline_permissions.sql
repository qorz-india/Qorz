grant select on table public.partner_booking_responses to service_role;

alter function public.yrel_partner_decline_booking(uuid) set schema private;

revoke all on function private.yrel_partner_decline_booking(uuid) from public, anon;
grant execute on function private.yrel_partner_decline_booking(uuid) to authenticated;

create or replace function public.yrel_partner_decline_booking(p_booking_id uuid)
returns boolean
language sql
security invoker
set search_path = public, private, pg_temp
as $$
  select private.yrel_partner_decline_booking(p_booking_id);
$$;

revoke all on function public.yrel_partner_decline_booking(uuid) from public, anon;
grant execute on function public.yrel_partner_decline_booking(uuid) to authenticated;
