-- Publish Seat Sharing trip and booking changes so Customer clients can
-- refresh published options and available-seat counts without manual reloads.
-- This is an additive, idempotent publication change; it does not alter
-- booking, fare, capacity, payment, or assignment rules.
DO $$
BEGIN
  IF NOT EXISTS (
    SELECT 1
    FROM pg_publication_tables
    WHERE pubname = 'supabase_realtime'
      AND schemaname = 'public'
      AND tablename = 'seat_share_trips'
  ) THEN
    ALTER PUBLICATION supabase_realtime ADD TABLE public.seat_share_trips;
  END IF;

  IF NOT EXISTS (
    SELECT 1
    FROM pg_publication_tables
    WHERE pubname = 'supabase_realtime'
      AND schemaname = 'public'
      AND tablename = 'seat_share_bookings'
  ) THEN
    ALTER PUBLICATION supabase_realtime ADD TABLE public.seat_share_bookings;
  END IF;
END
$$;
