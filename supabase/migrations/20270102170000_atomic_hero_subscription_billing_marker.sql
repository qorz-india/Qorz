-- Atomically settle the Hero subscription billing marker without replacing
-- unrelated booking_details keys written by chat, dispatch, or trip metadata flows.
CREATE OR REPLACE FUNCTION public.qorz_set_booking_subscription_billing_pending(
  p_booking_id uuid,
  p_hero_user_id uuid,
  p_pending boolean
)
RETURNS boolean
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_updated integer := 0;
BEGIN
  UPDATE public.bookings
  SET booking_details = jsonb_set(
    COALESCE(booking_details, '{}'::jsonb),
    '{subscription_billing_pending}',
    to_jsonb(p_pending),
    true
  )
  WHERE id = p_booking_id
    AND assigned_driver_id = p_hero_user_id
    AND status = 'completed';

  GET DIAGNOSTICS v_updated = ROW_COUNT;
  RETURN v_updated = 1;
END;
$$;

REVOKE ALL ON FUNCTION public.qorz_set_booking_subscription_billing_pending(uuid, uuid, boolean)
  FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.qorz_set_booking_subscription_billing_pending(uuid, uuid, boolean)
  TO service_role;
