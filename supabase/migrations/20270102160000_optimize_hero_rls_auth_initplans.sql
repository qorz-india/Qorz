-- Evaluate auth helpers once per statement instead of once per candidate row.
-- Predicates and row-ownership rules are unchanged.
ALTER POLICY recharge_wallet_hero_read ON public.recharge_wallet
  USING (hero_user_id = (SELECT auth.uid()));
ALTER POLICY withdrawal_wallet_hero_read ON public.withdrawal_wallet
  USING (hero_user_id = (SELECT auth.uid()));
ALTER POLICY recharge_history_hero_read ON public.recharge_history
  USING (hero_user_id = (SELECT auth.uid()));
ALTER POLICY withdrawal_history_hero_read ON public.withdrawal_history
  USING (hero_user_id = (SELECT auth.uid()));
ALTER POLICY hero_payout_accounts_hero_read ON public.hero_payout_accounts
  USING (hero_user_id = (SELECT auth.uid()));
ALTER POLICY deductions_hero_read ON public.deductions
  USING (hero_user_id = (SELECT auth.uid()));
ALTER POLICY subscriptions_hero_read ON public.subscriptions
  USING (hero_user_id = (SELECT auth.uid()));
ALTER POLICY cashfree_payment_orders_hero_read ON public.cashfree_payment_orders
  USING (hero_user_id = (SELECT auth.uid()));

ALTER POLICY booking_ratings_participant_read ON public.booking_ratings
  USING (
    (SELECT auth.uid()) = rater_user_id
    OR (SELECT auth.uid()) = ratee_user_id
  );

ALTER POLICY booking_ratings_participant_insert ON public.booking_ratings
  WITH CHECK (
    (SELECT auth.uid()) = rater_user_id
    AND (
      (
        rater_role = 'customer'
        AND EXISTS (
          SELECT 1 FROM public.bookings b
          WHERE b.id = booking_ratings.booking_id
            AND b.user_id = (SELECT auth.uid())
            AND b.assigned_driver_id = booking_ratings.ratee_user_id
            AND lower(coalesce(b.status, '')) = 'completed'
        )
      )
      OR
      (
        rater_role = 'hero'
        AND EXISTS (
          SELECT 1 FROM public.bookings b
          WHERE b.id = booking_ratings.booking_id
            AND b.assigned_driver_id = (SELECT auth.uid())
            AND b.user_id = booking_ratings.ratee_user_id
            AND lower(coalesce(b.status, '')) = 'completed'
            AND lower(coalesce(b.payment_status, '')) = 'paid'
        )
      )
    )
  );
