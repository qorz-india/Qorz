-- Aggregate lifetime rating summaries in PostgreSQL instead of paging every rating row.
create or replace function public.qorz_booking_rating_summary(p_ratee_user_id uuid)
returns table(average_rating numeric, rating_count bigint)
language plpgsql
security definer
set search_path = ''
as $function$
begin
  if coalesce(auth.role(), '') <> 'service_role' then
    raise exception 'Service role required';
  end if;

  return query
  select round(avg(r.rating)::numeric, 1), count(*)::bigint
  from public.booking_ratings r
  where r.ratee_user_id = p_ratee_user_id;
end;
$function$;

revoke all on function public.qorz_booking_rating_summary(uuid)
  from public, anon, authenticated;
grant execute on function public.qorz_booking_rating_summary(uuid)
  to service_role;
