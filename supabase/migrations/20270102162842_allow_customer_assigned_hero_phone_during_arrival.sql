CREATE OR REPLACE FUNCTION private.customer_can_view_assigned_driver(p_driver_user_id uuid)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path TO 'pg_catalog'
AS $function$
  SELECT EXISTS (
    SELECT 1
    FROM public.bookings AS b
    WHERE b.assigned_driver_id = p_driver_user_id
      AND b.user_id = (SELECT auth.uid())
      AND b.status IN (
        'assigned',
        'accepted',
        'driver_arrived',
        'arrived',
        'trip_started',
        'in_progress',
        'completed'
      )
      AND b.created_at > (pg_catalog.now() - interval '24 hours')
  );
$function$;
