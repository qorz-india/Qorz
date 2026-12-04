-- Preserve the authenticated public RPC contract used by the Partner clients.
-- The implementation remains in the private schema; this wrapper does not bypass
-- the authenticated-user check or the partner-specific row lock in that function.
create or replace function public.yrel_partner_decline_booking(p_booking_id uuid)
returns boolean
language sql
security invoker
set search_path = public, private
as $function$
  select private.yrel_partner_decline_booking(p_booking_id);
$function$;

revoke all on function public.yrel_partner_decline_booking(uuid) from public, anon;
grant execute on function public.yrel_partner_decline_booking(uuid) to authenticated;
