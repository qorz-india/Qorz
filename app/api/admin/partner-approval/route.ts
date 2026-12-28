import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

export async function POST(request: NextRequest) {
  try {
    const token = request.headers.get("authorization")?.replace(/^Bearer\s+/i, "");
    if (!token) return NextResponse.json({ error: "Admin sign-in required." }, { status: 401 });

    const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
    const anonKey = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
    const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY;
    if (!url || !anonKey || !serviceKey) return NextResponse.json({ error: "Admin service is not configured." }, { status: 500 });

    const auth = createClient(url, anonKey, { auth: { autoRefreshToken: false, persistSession: false } });
    const { data: authData, error: authError } = await auth.auth.getUser(token);
    const role = String(authData.user?.app_metadata?.role || "");
    if (authError || !authData.user || !["admin", "super_admin", "support_admin"].includes(role)) {
      return NextResponse.json({ error: "Only an authorised QORZ admin can approve partners." }, { status: 403 });
    }

    const body = await request.json();
    const userId = String(body.userId || "");
    const status = String(body.status || "");
    const reason = String(body.reason || "").trim() || null;
    const directOverride = body.directOverride === true;
    if (directOverride && role !== "super_admin") {
      return NextResponse.json({ error: "Only a super admin can override KYC verification." }, { status: 403 });
    }
    if ((directOverride || status === "rejected") && !reason) {
      return NextResponse.json({ error: "A reason is required for KYC rejection or direct approval." }, { status: 400 });
    }
    if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(userId) ||
        !["approved", "rejected"].includes(status)) {
      return NextResponse.json({ error: "Invalid partner or approval status." }, { status: 400 });
    }

    const admin = createClient(url, serviceKey, { auth: { autoRefreshToken: false, persistSession: false } });
    const { error: decisionError } = await admin.rpc("qorz_admin_decide_partner", {
      p_admin_id: authData.user.id,
      p_user_id: userId,
      p_status: status,
      p_reason: reason,
      p_override: directOverride
    });
    if (decisionError) {
      if (decisionError.code === "P0002") return NextResponse.json({ error: "Partner profile or application not found." }, { status: 404 });
      if (decisionError.code === "23514") return NextResponse.json({ error: "Approval blocked. Verify all mandatory KYC documents first." }, { status: 409 });
      if (decisionError.code === "42501") return NextResponse.json({ error: "Not authorised to make this KYC decision." }, { status: 403 });
      console.error("QORZ partner approval transaction failed", decisionError.code);
      return NextResponse.json({ error: "Approval was not applied. Please try again." }, { status: 503 });
    }
    return NextResponse.json({
      success: true,
      message: status === "approved"
        ? (directOverride
          ? "Partner directly approved by Admin. Account is ACTIVE and can receive bookings."
          : "Partner approved successfully. Account is ACTIVE and can receive bookings.")
        : "Partner application rejected."
    });
  } catch (error) {
    console.error("QORZ partner approval failed", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: "Could not update partner approval. Please refresh and try again." }, { status: 500 });
  }
}
