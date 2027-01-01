-- Atomically claim a scheduled booking notification per Hero.
-- A five-minute cooldown avoids one push per minute while allowing retries.
create or replace function public.qorz_claim_scheduled_dispatch_targets(
  p_booking_id uuid,
  p_partner_user_ids uuid[],
  p_cooldown_seconds integer default 300
)
returns table(partner_user_id uuid)
language sql
security definer
set search_path = ''
as $function$
  insert into public.scheduled_booking_dispatch_attempts as current_attempt (
    booking_id,
    partner_user_id,
    last_notified_at
  )
  select p_booking_id, target_id, now()
  from (
    select distinct input.target_id
    from unnest(coalesce(p_partner_user_ids, '{}'::uuid[])) as input(target_id)
    where input.target_id is not null
  ) as targets
  where p_booking_id is not null
  on conflict (booking_id, partner_user_id)
  do update
    set last_notified_at = excluded.last_notified_at
    where current_attempt.last_notified_at <=
      now() - make_interval(secs => greatest(coalesce(p_cooldown_seconds, 300), 60))
  returning current_attempt.partner_user_id;
$function$;

revoke all on function public.qorz_claim_scheduled_dispatch_targets(uuid, uuid[], integer)
  from public, anon, authenticated;
grant execute on function public.qorz_claim_scheduled_dispatch_targets(uuid, uuid[], integer)
  to service_role;
