-- Add Ertiga to the existing Cab dispatch class matching without changing
-- the existing Auto, Hatchback, Sedan, or Innova/Crysta matching rules.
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
