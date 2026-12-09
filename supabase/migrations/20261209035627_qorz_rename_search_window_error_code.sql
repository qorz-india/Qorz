-- Keep the customer booking-search expiry error code aligned with QORZ naming.
do $$
declare v_definition text;
begin
  select pg_get_functiondef('public.qorz_enforce_customer_search_window()'::regprocedure) into v_definition;
  v_definition := replace(v_definition, 'YREL_SEARCH_WINDOW_EXPIRED', 'QORZ_SEARCH_WINDOW_EXPIRED');
  execute v_definition;
end $$;
