-- Customer wallet credits and profile changes must create a push event.
-- Delivery remains asynchronous through the existing Vault-authenticated pg_net path.
CREATE OR REPLACE FUNCTION public.qorz_notify_customer_account_event()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $function$
DECLARE
  project_url text;
  dispatch_secret text;
BEGIN
  SELECT decrypted_secret INTO project_url
  FROM vault.decrypted_secrets WHERE name = 'qorz_project_url' LIMIT 1;

  SELECT decrypted_secret INTO dispatch_secret
  FROM vault.decrypted_secrets WHERE name = 'qorz_scheduled_dispatch_secret' LIMIT 1;

  IF project_url IS NULL OR dispatch_secret IS NULL THEN
    RAISE WARNING 'QORZ Customer account push webhook is not configured in Vault';
    RETURN NEW;
  END IF;

  PERFORM net.http_post(
    url := project_url || '/functions/v1/notify-customer-account',
    headers := jsonb_build_object(
      'Content-Type', 'application/json',
      'x-qorz-scheduled-dispatch', dispatch_secret
    ),
    body := jsonb_build_object(
      'type', TG_OP,
      'table', TG_TABLE_NAME,
      'schema', TG_TABLE_SCHEMA,
      'record', to_jsonb(NEW),
      'old_record', CASE WHEN TG_OP = 'UPDATE' THEN to_jsonb(OLD) ELSE NULL END,
      'event_timestamp', clock_timestamp()
    ),
    timeout_milliseconds := 5000
  );
  RETURN NEW;
END;
$function$;

REVOKE ALL ON FUNCTION public.qorz_notify_customer_account_event() FROM PUBLIC, anon, authenticated;

DROP TRIGGER IF EXISTS qorz_customer_wallet_credit_push ON public.customer_wallet_transactions;
CREATE TRIGGER qorz_customer_wallet_credit_push
AFTER INSERT ON public.customer_wallet_transactions
FOR EACH ROW
EXECUTE FUNCTION public.qorz_notify_customer_account_event();

DROP TRIGGER IF EXISTS qorz_customer_profile_update_push ON public.customers;
CREATE TRIGGER qorz_customer_profile_update_push
AFTER UPDATE OF full_name, gender, date_of_birth, phone, email ON public.customers
FOR EACH ROW
WHEN (
  OLD.full_name IS DISTINCT FROM NEW.full_name
  OR OLD.gender IS DISTINCT FROM NEW.gender
  OR OLD.date_of_birth IS DISTINCT FROM NEW.date_of_birth
  OR OLD.phone IS DISTINCT FROM NEW.phone
  OR OLD.email IS DISTINCT FROM NEW.email
)
EXECUTE FUNCTION public.qorz_notify_customer_account_event();
