-- New QORZ bookings receive QORZ-branded booking codes.
-- Existing booking codes remain unchanged to preserve historical references.
ALTER TABLE public.bookings
  ALTER COLUMN booking_code
  SET DEFAULT ('QORZ-'::text || upper(substr(replace(gen_random_uuid()::text, '-'::text, ''::text), 1, 8)));
