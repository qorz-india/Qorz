-- Prevent concurrent requests from creating multiple active Seat Sharing
-- bookings for the same customer and trip. Historical cancelled bookings remain
-- allowed; only one confirmed booking may exist for a customer/trip pair.
--
-- Fail closed if legacy duplicate confirmed rows are present. Do not silently
-- delete or rewrite customer bookings as part of this migration.
DO $$
BEGIN
  IF EXISTS (
    SELECT 1
    FROM public.seat_share_bookings
    WHERE status = 'confirmed'
    GROUP BY trip_id, customer_user_id
    HAVING count(*) > 1
  ) THEN
    RAISE EXCEPTION
      'Cannot add Seat Sharing duplicate guard: duplicate confirmed customer/trip bookings exist. Reconcile these records before retrying.';
  END IF;
END
$$;

CREATE UNIQUE INDEX IF NOT EXISTS
  seat_share_bookings_one_confirmed_per_customer_trip_uidx
ON public.seat_share_bookings (trip_id, customer_user_id)
WHERE status = 'confirmed';
