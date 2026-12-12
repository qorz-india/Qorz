-- Enforce exact Hero vehicle category matching for customer bookings.
-- Crysta is the customer-facing model label for the Innova category.
-- Generic MPV/SUV registrations are intentionally not matched to a specific booking class.
create or replace function public.qorz_partner_vehicle_class(p_value text)
returns text
language sql
immutable
set search_path to ''
as $function$
  select case
    when lower(btrim(coalesce(p_value,''))) ~ '(^|[^a-z])auto([ -]?rickshaw)?([^a-z]|$)' then 'auto'
    when lower(btrim(coalesce(p_value,''))) ~ 'hatchback|hatch' then 'hatchback'
    when lower(btrim(coalesce(p_value,''))) ~ 'sedan' then 'sedan'
    when lower(btrim(coalesce(p_value,''))) ~ 'ertiga' then 'ertiga'
    when lower(btrim(coalesce(p_value,''))) ~ 'innova|crysta' then 'innova'
    else null
  end;
$function$;
