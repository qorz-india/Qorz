-- Keep Cab vehicle categories consistent with Admin and Hero registration.
-- Ertiga is matched in the existing SUV/MPV dispatch class; Auto remains its own class.
create or replace function public.yrel_partner_vehicle_class(p_value text)
returns text
language sql
immutable
as $$
  select case
    when lower(coalesce(p_value,'')) ~ 'auto|autorickshaw|auto rickshaw' then 'auto'
    when lower(coalesce(p_value,'')) ~ 'hatch' then 'hatchback'
    when lower(coalesce(p_value,'')) ~ 'sedan' then 'sedan'
    when lower(coalesce(p_value,'')) ~ 'ertiga|suv|innova|crysta' then 'suv'
    else null
  end;
$$;
