-- Extend Customer booking push coverage to a separately generated final bill.
-- The Edge Function ignores unchanged updates and sends a distinct bill_ready event
-- only when a completed booking's final amount is populated or changed.
DROP TRIGGER IF EXISTS qorz_customer_booking_status_push ON public.bookings;

CREATE TRIGGER qorz_customer_booking_status_push
AFTER UPDATE OF status, final_fare, payment_amount ON public.bookings
FOR EACH ROW
WHEN (
  OLD.status IS DISTINCT FROM NEW.status
  OR OLD.final_fare IS DISTINCT FROM NEW.final_fare
  OR OLD.payment_amount IS DISTINCT FROM NEW.payment_amount
)
EXECUTE FUNCTION public.qorz_notify_customer_booking_status();
