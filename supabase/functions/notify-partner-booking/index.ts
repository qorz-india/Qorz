import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { ...cors, "Content-Type": "application/json" } });
}
Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json({ error: "POST required" }, 405);

  const authorization = req.headers.get("Authorization") || "";
  if (!authorization.startsWith("Bearer ")) return json({ error: "Authentication required" }, 401);

  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  const anonKey = Deno.env.get("SUPABASE_ANON_KEY");
  const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!supabaseUrl || !anonKey || !serviceRoleKey) return json({ error: "Supabase function environment is incomplete" }, 500);

  let body: any;
  try { body = await req.json(); } catch { return json({ error: "Invalid JSON body" }, 400); }
  const bookingId = String(body?.booking_id || "");
  if (!bookingId) return json({ error: "booking_id is required" }, 400);

  const userClient = createClient(supabaseUrl, anonKey, { global: { headers: { Authorization: authorization } } });
  const { data: userResult, error: userError } = await userClient.auth.getUser();
  if (userError || !userResult.user) return json({ error: "Invalid customer session" }, 401);

  const admin = createClient(supabaseUrl, serviceRoleKey, { auth: { persistSession: false, autoRefreshToken: false } });
  const { data: booking, error: bookingError } = await admin
    .from("bookings")
    .select("id,user_id,booking_code,service_type,vehicle_type,pickup,dropoff,estimated_fare,booking_details,status,assigned_driver_id,scheduled_at,created_at")
    .eq("id", bookingId)
    .eq("user_id", userResult.user.id)
    .maybeSingle();
  if (bookingError || !booking) return json({ error: "Booking not found for this customer" }, 404);
  if (booking.assigned_driver_id || !["requested", "searching"].includes(String(booking.status).toLowerCase()) || booking.scheduled_at) {
    return json({ message: "Booking is not an immediate open request", sent: 0 });
  }

  // Booking invitations now use the authenticated Cloudflare WebSocket dispatcher.
  // No FCM booking notification is sent from this function.
  const dispatchResponse = await fetch("https://hero.qorz.in/ws/dispatch", {
    method: "POST",
    headers: {
      "Authorization": authorization,
      "Content-Type": "application/json",
      "Accept": "application/json",
    },
    body: JSON.stringify({ booking_id: bookingId }),
  });
  const dispatchBody = await dispatchResponse.json().catch(() => ({}));
  if (!dispatchResponse.ok) {
    return json({
      booking_id: bookingId,
      channel: "realtime_websocket",
      push_disabled: true,
      error: dispatchBody.error || "Realtime Hero booking dispatch failed",
    }, dispatchResponse.status);
  }
  return json({
    ...dispatchBody,
    booking_id: bookingId,
    channel: "realtime_websocket",
    push_disabled: true,
  });

});
