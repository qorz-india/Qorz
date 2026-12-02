create or replace function public.consume_yrel_partner_otp(
  p_phone text,
  p_otp_hash text
)
returns boolean
language plpgsql
security definer
set search_path = public, pg_temp
as $function$
declare
  matched_phone text;
begin
  update public.yrel_partner_otp_challenges
     set attempts = attempts + 1
   where phone = p_phone
     and otp_hash = p_otp_hash
     and expires_at > now()
     and attempts < 5
  returning phone into matched_phone;

  if found then
    delete from public.yrel_partner_otp_challenges
     where phone = p_phone;
    return true;
  end if;

  update public.yrel_partner_otp_challenges
     set attempts = attempts + 1
   where phone = p_phone
     and expires_at > now()
     and attempts < 5;

  return false;
end;
$function$;

revoke all on function public.consume_yrel_partner_otp(text, text) from public;
revoke all on function public.consume_yrel_partner_otp(text, text) from anon;
revoke all on function public.consume_yrel_partner_otp(text, text) from authenticated;
grant execute on function public.consume_yrel_partner_otp(text, text) to service_role;
