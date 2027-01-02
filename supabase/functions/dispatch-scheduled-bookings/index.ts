import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type, x-qorz-scheduled-dispatch",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...cors, "Content-Type": "application/json" },
  });
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json({ error: "POST required" }, 405);

  const suppliedSecret = req.headers.get("x-qorz-scheduled-dispatch") || "";
  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!supabaseUrl || !serviceRoleKey) return json({ error: "Supabase function environment is incomplete" }, 500);
  if (!suppliedSecret) return json({ error: "Scheduled dispatch authorization required" }, 401);

  const admin = createClient(supabaseUrl, serviceRoleKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });
  const { data: authorized, error: authError } = await admin.rpc(
    "qorz_validate_scheduled_dispatch_secret",
    { p_secret: suppliedSecret },
  );
  if (authError || authorized !== true) return json({ error: "Scheduled dispatch authorization failed" }, 401);

  const now = Date.now();
  const windowStart = new Date(now - 30 * 60 * 1000).toISOString();
  const windowEnd = new Date(now + 10 * 60 * 1000).toISOString();
  const { data: bookings, error: bookingError } = await admin
    .from("bookings")
    .select("id")
    .is("assigned_driver_id", null)
    .in("status", ["requested", "searching"])
    .not("scheduled_at", "is", null)
    // Driver Bookings enter the voluntary marketplace immediately at creation;
    // this timed cab-dispatch worker must not send a second invitation.
    .not("service_type", "ilike", "%driver%")
    .gte("scheduled_at", windowStart)
    .lte("scheduled_at", windowEnd)
    .order("scheduled_at", { ascending: true })
    .limit(100);

  if (bookingError) return json({ error: "Could not load due scheduled bookings: " + bookingError.message }, 500);

  const results: Array<{ booking_id: string; status: number; body: unknown }> = [];
  for (const booking of bookings || []) {
    const response = await fetch(supabaseUrl + "/functions/v1/notify-partner-booking", {
      method: "POST",
      headers: {
        "Authorization": "Bearer " + serviceRoleKey,
        "apikey": serviceRoleKey,
        "Content-Type": "application/json",
        "x-qorz-scheduled-dispatch": suppliedSecret,
      },
      body: JSON.stringify({ booking_id: booking.id }),
    });
    const result = await response.json().catch(() => ({}));
    results.push({ booking_id: booking.id, status: response.status, body: result });
  }

  const succeeded = results.filter((item) => item.status >= 200 && item.status < 300);
  const failed = results.filter((item) => item.status < 200 || item.status >= 300).length;
  const sentCount = (body: any) => Number(body?.sent || 0);
  const dispatched = succeeded.filter((item) => sentCount(item.body) > 0).length;
  const skipped = succeeded.filter((item) => sentCount(item.body) === 0).length;
  return json({
    checked: (bookings || []).length,
    dispatched,
    skipped,
    failed,
    results,
  }, failed ? 502 : 200);
});
