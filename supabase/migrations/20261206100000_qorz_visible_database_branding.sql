-- Replace only user-visible legacy brand text in existing public RPC/trigger functions.
-- Internal function/table/column names remain unchanged for app compatibility.
DO $$
DECLARE
  item record;
  definition text;
BEGIN
  FOR item IN
    SELECT p.oid
    FROM pg_proc p
    JOIN pg_namespace n ON n.oid = p.pronamespace
    WHERE n.nspname = 'public'
      AND p.prokind = 'f'
      AND (
        pg_get_functiondef(p.oid) LIKE '%YREL Admin%'
        OR pg_get_functiondef(p.oid) LIKE '%YREL partner account is inactive%'
        OR pg_get_functiondef(p.oid) LIKE '%YREL-CUS-%'
        OR pg_get_functiondef(p.oid) LIKE '%YREL Partner Driver%'
        OR pg_get_functiondef(p.oid) LIKE '%YREL booking%'
      )
  LOOP
    definition := pg_get_functiondef(item.oid);
    definition := replace(definition, 'YREL Admin', 'QORZ Admin');
    definition := replace(definition, 'YREL partner account is inactive. Contact YREL support.', 'QORZ partner account is inactive. Contact QORZ support.');
    definition := replace(definition, 'YREL-CUS-', 'QORZ-CUS-');
    definition := replace(definition, 'YREL Partner Driver', 'QORZ Partner Driver');
    definition := replace(definition, 'YREL booking', 'QORZ booking');
    EXECUTE definition;
  END LOOP;
END $$;

-- Seat-sharing booking IDs are customer-visible too.
DO $$
DECLARE
  definition text;
BEGIN
  definition := pg_get_functiondef('public.book_seat_share_trip(uuid, integer)'::regprocedure);
  definition := replace(definition, '''SS-''', '''QORZ-SS-''');
  EXECUTE definition;
END $$;
