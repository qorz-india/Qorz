import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";
export const dynamic = "force-dynamic";

const lookupFetch: typeof fetch = (input, init = {}) =>
  fetch(input, { ...init, signal: AbortSignal.timeout(8000) });

export async function GET(request: NextRequest) {
  try {
    const token = request.headers.get("authorization")?.replace(/^Bearer\\s+/i, "");
    if (!token) return NextResponse.json({ error: "Partner sign-in required." }, { status: 401 });

    const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
    const anonKey = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
    if (!url || !anonKey) {
      return NextResponse.json({ error: "Partner service is not configured." }, { status: 503 });
    }

    const auth = createClient(url, anonKey, {
      auth: { autoRefreshToken: false, persistSession: false },
      global: { fetch: lookupFetch },
    });
    const { data: authData, error: authError } = await auth.auth.getUser(token);
    const user = authData?.user ?? null;
    if (authError || !user) {
      return NextResponse.json({ error: "Session expired. Please log in again." }, { status: 401 });
    }
    if (user.app_metadata?.account_type !== "partner" && user.user_metadata?.account_type !== "partner") {
      return NextResponse.json({ error: "This account is not a QORZ Partner account." }, { status: 403 });
    }

    // Keep this marketplace lookup separate from the startup dashboard so it
    // never delays the Hero splash/readiness sequence.
    const partner = createClient(url, anonKey, {
      auth: { autoRefreshToken: false, persistSession: false },
      global: {
        fetch: lookupFetch,
        headers: { Authorization: `Bearer ${token}` },
      },
    });
    const { data, error } = await partner.rpc("qorz_partner_open_bookings");
    if (error) {
      console.error("QORZ available Driver Booking lookup failed", error.message);
      return NextResponse.json({ availableBookings: [] });
    }
    return NextResponse.json({ availableBookings: data || [] });
  } catch (error) {
    console.error("QORZ available Driver Booking endpoint failed", error);
    return NextResponse.json({ availableBookings: [] });
  }
}
