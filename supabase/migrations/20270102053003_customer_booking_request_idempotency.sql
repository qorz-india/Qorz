-- Server-enforced idempotency for Customer booking creation.
-- Nullable for legacy clients and existing rows; every new Customer app request
-- supplies a stable UUID and retries reuse the same value.
ALTER TABLE public.bookings
  ADD COLUMN IF NOT EXISTS booking_request_id uuid;

CREATE UNIQUE INDEX IF NOT EXISTS bookings_booking_request_id_uidx
  ON public.bookings (booking_request_id)
  WHERE booking_request_id IS NOT NULL;
