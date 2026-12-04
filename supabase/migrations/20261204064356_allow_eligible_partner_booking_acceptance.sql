create or replace function public.yrel_guard_booking_updates()
returns trigger
language plpgsql
set search_path to ''
as $function$
declare
  v_role text := coalesce(auth.jwt() -> 'app_metadata' ->> 'role','');
  v_is_admin boolean := v_role in ('admin','super_admin');
  v_is_customer boolean := auth.uid() = old.user_id;
  v_is_assigned_partner boolean := auth.uid() = old.assigned_driver_id;
begin
  if v_is_admin or auth.role() = 'service_role' then
    return new;
  end if;

  if v_is_customer then
    if (new.id,new.booking_code,new.user_id,new.service_type,new.vehicle_type,
        new.pickup,new.dropoff,new.scheduled_at,new.estimated_fare,
        new.assigned_driver_id,new.assigned_at,new.payment_amount,
        new.payment_status,new.payment_method,new.payment_notes,
        new.payment_updated_at,new.created_at)
       is distinct from
       (old.id,old.booking_code,old.user_id,old.service_type,old.vehicle_type,
        old.pickup,old.dropoff,old.scheduled_at,old.estimated_fare,
        old.assigned_driver_id,old.assigned_at,old.payment_amount,
        old.payment_status,old.payment_method,old.payment_notes,
        old.payment_updated_at,old.created_at) then
      raise exception 'Customers cannot change protected booking, assignment, fare or payment fields.';
    end if;

    if new.status is distinct from old.status
       and not (
         old.status in ('requested','searching')
         and new.status in ('requested','searching','cancelled')
       ) then
      raise exception 'Customer booking status transition is not allowed.';
    end if;

    if (new.booking_details - 'search_started_at' - 'search_retry_count'
         - 'cancellation_reason' - 'cancellation_fee' - 'cancelled_at')
       is distinct from
       (old.booking_details - 'search_started_at' - 'search_retry_count'
         - 'cancellation_reason' - 'cancellation_fee' - 'cancelled_at') then
      raise exception 'Customers cannot change protected booking details.';
    end if;
    return new;
  end if;

  -- Allow only the authenticated, eligible partner to claim an open booking.
  -- The RPC performs the same eligibility check; this guard also protects
  -- against bypassing that RPC with a direct table update.
  if old.assigned_driver_id is null
     and old.status in ('requested','searching')
     and new.assigned_driver_id = auth.uid()
     and new.status = 'accepted'
     and new.assigned_at is not null then
    if not public.yrel_partner_can_receive_booking(old.id, auth.uid()) then
      raise exception 'This booking is not eligible for your registered partner type or pickup distance.';
    end if;

    if (new.id,new.booking_code,new.user_id,new.service_type,new.vehicle_type,
        new.pickup,new.dropoff,new.scheduled_at,new.estimated_fare,
        new.payment_amount,new.payment_status,new.payment_method,new.payment_notes,
        new.payment_updated_at,new.created_at)
       is distinct from
       (old.id,old.booking_code,old.user_id,old.service_type,old.vehicle_type,
        old.pickup,old.dropoff,old.scheduled_at,old.estimated_fare,
        old.payment_amount,old.payment_status,old.payment_method,old.payment_notes,
        old.payment_updated_at,old.created_at) then
      raise exception 'Partners cannot change protected booking, fare or payment fields while accepting.';
    end if;

    if (new.booking_details - 'driver_name' - 'driver_phone' - 'driver_vehicle_type'
          - 'driver_vehicle_number' - 'driver_latitude' - 'driver_longitude'
          - 'driver_location_updated_at')
       is distinct from
       (old.booking_details - 'driver_name' - 'driver_phone' - 'driver_vehicle_type'
          - 'driver_vehicle_number' - 'driver_latitude' - 'driver_longitude'
          - 'driver_location_updated_at') then
      raise exception 'Partners cannot change protected booking details while accepting.';
    end if;
    return new;
  end if;

  if v_is_assigned_partner then
    if (new.id,new.booking_code,new.user_id,new.service_type,new.vehicle_type,
        new.pickup,new.dropoff,new.scheduled_at,new.estimated_fare,
        new.assigned_driver_id,new.assigned_at,new.created_at)
       is distinct from
       (old.id,old.booking_code,old.user_id,old.service_type,old.vehicle_type,
        old.pickup,old.dropoff,old.scheduled_at,old.estimated_fare,
        old.assigned_driver_id,old.assigned_at,old.created_at) then
      raise exception 'Partners cannot change protected booking, fare or assignment fields.';
    end if;

    if new.status is distinct from old.status
       and not (
         old.status in ('accepted','driver_arrived','in_progress')
         and new.status in ('cancelled','completed')
       ) then
      raise exception 'Partner booking status transition is not allowed.';
    end if;
    return new;
  end if;

  raise exception 'Not authorised to update this booking.';
end;
$function$;