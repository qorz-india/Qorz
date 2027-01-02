import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

const CAB_VEHICLE_CATEGORIES = ["Auto", "Hatchback", "Sedan", "Ertiga", "Innova", "Innova Crysta"];

export async function POST(request: NextRequest) {
  try {
    const token = request.headers.get("authorization")?.replace(/^Bearer\\s+/i, "");
    if (!token) return NextResponse.json({ error: "Admin sign-in required." }, { status: 401 });

    const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
    const anonKey = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
    const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY;
    if (!url || !anonKey || !serviceKey) return NextResponse.json({ error: "Admin service is not configured." }, { status: 500 });

    const auth = createClient(url, anonKey, { auth: { autoRefreshToken: false, persistSession: false } });
    const { data: authData, error: authError } = await auth.auth.getUser(token);
    const adminRole = String(authData.user?.app_metadata?.role || "");
    if (authError || !authData.user || !["admin", "super_admin", "support_admin"].includes(adminRole)) {
      return NextResponse.json({ error: "Only an authorised QORZ admin can edit partner roles." }, { status: 403 });
    }

    const body = await request.json();
    const userId = String(body.userId || "");
    const driverType = String(body.driver_type || "");
    const vehicleType = body.vehicle_type == null ? null : String(body.vehicle_type).trim();
    const vehicleNumber = body.vehicle_number == null ? null : String(body.vehicle_number).trim();
    const gearType = body.gear_type == null ? null : String(body.gear_type).trim();
    if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(userId)) {
      return NextResponse.json({ error: "Invalid partner account." }, { status: 400 });
    }
    if (!["cab_driver", "spare_driver"].includes(driverType)) {
      return NextResponse.json({ error: "Choose Cab Driver or Spare Driver." }, { status: 400 });
    }
    if (driverType === "cab_driver" && (!vehicleType || !CAB_VEHICLE_CATEGORIES.includes(vehicleType))) {
      return NextResponse.json({ error: "Choose a valid Cab vehicle category: " + CAB_VEHICLE_CATEGORIES.join(", ") + "." }, { status: 400 });
    }
    if (driverType === "spare_driver" && !["Manual", "Automatic"].includes(gearType || "")) {
      return NextResponse.json({ error: "Spare Driver gear type must be Manual or Automatic." }, { status: 400 });
    }

    const db = createClient(url, serviceKey, { auth: { autoRefreshToken: false, persistSession: false } });
    const { data: profile, error: readError } = await db.from("driver_profiles")
      .select("user_id,driver_type,approval_status,is_active,is_online,vehicle_type,vehicle_number,profile_photo_path,license_front_path,license_back_path,rc_document_path,bank_proof_path,document_review")
      .eq("user_id", userId).maybeSingle();
    if (readError) throw readError;
    if (!profile) return NextResponse.json({ error: "Driver profile not found." }, { status: 404 });

    const { data: application, error: appReadError } = await db.from("partner_applications")
      .select("user_id,partner_type").eq("user_id", userId).maybeSingle();
    if (appReadError) throw appReadError;
    if (!application) return NextResponse.json({ error: "Partner application record not found; role was not changed." }, { status: 409 });

    const roleChanged = profile.driver_type !== driverType;
    const vehicleChanged = driverType === "cab_driver" &&
      (profile.vehicle_type !== vehicleType || (profile.vehicle_number || "") !== (vehicleNumber || ""));
    const cabKyc = (profile.document_review as any)?.fields || {};
    const cabDocsVerified = Boolean(
      profile.profile_photo_path && cabKyc.profilePhoto === "verified" &&
      profile.license_front_path && cabKyc.licenseFront === "verified" &&
      profile.license_back_path && cabKyc.licenseBack === "verified" &&
      profile.rc_document_path && cabKyc.rcDocument === "verified" &&
      profile.bank_proof_path && cabKyc.bankProof === "verified"
    );
    const requiresCabReapproval = driverType === "cab_driver" && (roleChanged || vehicleChanged) && !cabDocsVerified;
    const patch: Record<string, unknown> = {
      driver_type: driverType,
      full_name: body.full_name == null ? null : String(body.full_name).trim() || null,
      phone: body.phone == null ? null : String(body.phone).trim() || null,
      license_number: body.license_number == null ? null : String(body.license_number).trim() || null,
      vehicle_type: driverType === "cab_driver" ? vehicleType : null,
      vehicle_number: driverType === "cab_driver" ? vehicleNumber : null,
      gear_type: driverType === "spare_driver" ? gearType : null,
      is_online: false
    };
    if (requiresCabReapproval) {
      patch.approval_status = "pending";
      patch.is_active = false;
    }

    const { error: profileUpdateError } = await db.from("driver_profiles").update(patch).eq("user_id", userId);
    if (profileUpdateError) throw profileUpdateError;
    const { error: appUpdateError } = await db.from("partner_applications")
      .update({ partner_type: driverType, updated_at: new Date().toISOString() }).eq("user_id", userId);
    if (appUpdateError) {
      await db.from("driver_profiles").update({
        driver_type: profile.driver_type, approval_status: profile.approval_status,
        is_active: profile.is_active, is_online: false,
        vehicle_type: profile.vehicle_type, vehicle_number: profile.vehicle_number
      }).eq("user_id", userId);
      throw appUpdateError;
    }

    const { error: auditError } = await db.from("qorz_admin_audit_log").insert({
      admin_user_id: authData.user.id,
      admin_email: authData.user.email,
      action: "partner_role_vehicle_updated",
      target_type: "driver_profile",
      target_id: userId,
      details: {
        old_role: profile.driver_type, new_role: driverType,
        old_vehicle_type: profile.vehicle_type, new_vehicle_type: patch.vehicle_type,
        old_vehicle_number: profile.vehicle_number, new_vehicle_number: patch.vehicle_number,
        requires_cab_reapproval: requiresCabReapproval
      }
    });
    if (auditError) throw auditError;

    return NextResponse.json({
      success: true,
      requiresCabReapproval,
      message: requiresCabReapproval
        ? "Role and vehicle category updated. Account is offline and set to pending/inactive until Cab KYC documents are verified and Admin approves it."
        : "Partner role and vehicle category updated. Account has been forced offline; existing approval and wallet rules remain in force."
    });
  } catch (error) {
    console.error("QORZ admin partner role update failed", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: error instanceof Error ? error.message : "Could not update partner role." }, { status: 500 });
  }
}
