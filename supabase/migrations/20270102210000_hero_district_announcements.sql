-- Explicit, admin-verified district targeting for Hero announcements.
-- District is intentionally not inferred from free-text address or PIN code.
ALTER TABLE public.driver_profiles
  ADD COLUMN IF NOT EXISTS district text;

ALTER TABLE public.qorz_notifications
  ADD COLUMN IF NOT EXISTS recipient_district text;

CREATE INDEX IF NOT EXISTS driver_profiles_district_active_idx
  ON public.driver_profiles (district, approval_status, is_active)
  WHERE district IS NOT NULL;

CREATE INDEX IF NOT EXISTS qorz_notifications_district_idx
  ON public.qorz_notifications (recipient_district, created_at DESC)
  WHERE recipient_district IS NOT NULL;

CREATE OR REPLACE FUNCTION public.qorz_notify_partner_announcement()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $function$
DECLARE
  project_url text;
  dispatch_secret text;
BEGIN
  IF NEW.recipient_group <> 'driver'
     OR NEW.recipient_user_id IS NOT NULL
     OR NEW.recipient_district IS NULL
     OR btrim(NEW.recipient_district) = '' THEN
    RETURN NEW;
  END IF;

  SELECT decrypted_secret INTO project_url
  FROM vault.decrypted_secrets WHERE name = 'qorz_project_url' LIMIT 1;

  SELECT decrypted_secret INTO dispatch_secret
  FROM vault.decrypted_secrets WHERE name = 'qorz_scheduled_dispatch_secret' LIMIT 1;

  IF project_url IS NULL OR dispatch_secret IS NULL THEN
    RAISE WARNING 'QORZ Hero district announcement webhook is not configured in Vault';
    RETURN NEW;
  END IF;

  PERFORM net.http_post(
    url := project_url || '/functions/v1/notify-partner-announcement',
    headers := jsonb_build_object(
      'Content-Type', 'application/json',
      'x-qorz-scheduled-dispatch', dispatch_secret
    ),
    body := jsonb_build_object(
      'type', TG_OP,
      'table', TG_TABLE_NAME,
      'schema', TG_TABLE_SCHEMA,
      'record', to_jsonb(NEW)
    ),
    timeout_milliseconds := 5000
  );
  RETURN NEW;
END;
$function$;

REVOKE ALL ON FUNCTION public.qorz_notify_partner_announcement() FROM PUBLIC, anon, authenticated;

DROP TRIGGER IF EXISTS qorz_partner_district_announcement_push ON public.qorz_notifications;
CREATE TRIGGER qorz_partner_district_announcement_push
AFTER INSERT ON public.qorz_notifications
FOR EACH ROW
WHEN (
  NEW.recipient_group = 'driver'
  AND NEW.recipient_user_id IS NULL
  AND NEW.recipient_district IS NOT NULL
)
EXECUTE FUNCTION public.qorz_notify_partner_announcement();
