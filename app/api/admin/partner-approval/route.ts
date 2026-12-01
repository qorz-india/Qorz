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
    if (authError || !authData.user || !["admin", "super_admin"].includes(authData.user.app_metadata?.role))
      return NextResponse.json({ error: "Only an authorised YREL admin can approve partners." }, { status: 403 });

    const body = await request.json();
    const userId = String(body.userId || "");
    const driverType = String(body.driverType || "");
    if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(userId) ||
        !["cab_driver", "spare_driver"].includes(driverType))
      return NextResponse.json({ error: "Invalid partner or driver type." }, { status: 400 });

    const admin = createClient(url, serviceKey, { auth: { autoRefreshToken: false, persistSession: false } });
    const { data: account, error: userError } = await admin.auth.admin.getUserById(userId);
    if (userError || !account.user) return NextResponse.json({ error: "Partner login account was not found." }, { status: 404 });

    const fullName = String(body.fullName || account.user.user_metadata?.full_name || "").trim();
    const phone = String(body.phone || account.user.phone || "").trim();
    const vehicleType = String(body.vehicleType || "").trim();
    const vehicleNumber = String(body.vehicleNumber || "").trim();
    const gearType = String(body.gearType || "").trim();
    const licenseNumber = String(body.licenseNumber || "").trim();
    if (!fullName || !phone) return NextResponse.json({ error: "Partner name and phone are required." }, { status: 400 });

    const now = new Date().toISOString();
    const profile = {
      user_id: userId, driver_type: driverType, approval_status: "approved",
      full_name: fullName, phone,
      vehicle_type: driverType === "cab_driver" ? (vehicleType || null) : null,
      vehicle_number: driverType === "cab_driver" ? (vehicleNumber || null) : null,
      gear_type: driverType === "spare_driver" ? (gearType || null) : null,
      license_number: licenseNumber || null,
      is_active: true, is_blocked: false, is_online: false,
      deactivation_reason: null,
      document_review: {
        mode: "temporary_test_override",
        admin_approved_all: true,
        documents_uploaded: false,
        note: "Admin manual approval for controlled YREL testing. Replace with verified documents before production launch.",
        approved_by: authData.user.id,
        approved_at: now
      }
    };
    const { error: profileError } = await admin.from("driver_profiles").upsert(profile, { onConflict: "user_id" });
    if (profileError) throw new Error("Could not save approved driver profile: " + profileError.message);

    const { error: appError } = await admin.from("partner_applications").upsert({
      user_id: userId, full_name: fullName, phone, email: account.user.email || null,
      partner_type: driverType, application_status: "profile_submitted",
      approval_status: "approved", rejection_reason: null,
      profile_details: { manual_test_approval: true, document_upload_bypassed: true, approved_at: now },
      updated_at: now
    }, { onConflict: "user_id" });
    if (appError) throw new Error("Driver profile approved, but application status could not be updated: " + appError.message);

    return NextResponse.json({ success: true, message: "Partner manually approved and activated for YREL testing. Account is offline; driver can go online after login." });
  } catch (error) {
    console.error("YREL manual partner approval failed", error);
    return NextResponse.json({ error: error instanceof Error ? error.message : "Manual approval failed." }, { status: 500 });
  }
}
