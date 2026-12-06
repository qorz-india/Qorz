DO $$
DECLARE definition text;
BEGIN
  definition := pg_get_functiondef('public.admin_cancel_booking_and_refund(uuid, uuid, text)'::regprocedure);
  definition := replace(definition, 'cancelled by YREL support', 'cancelled by QORZ support');
  definition := replace(definition, 'credited to your YREL wallet', 'credited to your QORZ wallet');
  EXECUTE definition;
END $$;
