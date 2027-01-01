GRANT DELETE ON TABLE public.partner_push_tokens TO service_role;
GRANT SELECT, INSERT ON TABLE public.booking_ratings TO authenticated;
DROP POLICY IF EXISTS booking_ratings_participant_insert ON public.booking_ratings;
CREATE POLICY booking_ratings_participant_insert ON public.booking_ratings
FOR INSERT TO authenticated
WITH CHECK (
  auth.uid() = rater_user_id
  AND (
    (rater_role = 'customer' AND EXISTS (
      SELECT 1 FROM public.bookings b
      WHERE b.id = booking_id AND b.user_id = auth.uid()
        AND b.assigned_driver_id = ratee_user_id
        AND lower(coalesce(b.status, '')) = 'completed'
    ))
    OR
    (rater_role = 'hero' AND EXISTS (
      SELECT 1 FROM public.bookings b
      WHERE b.id = booking_id AND b.assigned_driver_id = auth.uid()
        AND b.user_id = ratee_user_id
        AND lower(coalesce(b.status, '')) = 'completed'
        AND lower(coalesce(b.payment_status, '')) = 'paid'
    ))
  )
);