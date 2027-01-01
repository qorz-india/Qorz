-- The chat push Edge Function reads the inserted chat_messages row with the service-role client.
-- Keep RLS enabled; this grants table-level SELECT only to the trusted service_role.
grant select on table public.chat_messages to service_role;
