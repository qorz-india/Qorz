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
    const { data: profile, error: profileError } = await admin.from("driver_profiles")
      .select("user_id,driver_type,approval_status,profile_photo_path,license_front_path,license_back_path,rc_document_path,bank_proof_path,document_review")
      .eq("user_id", userId).maybeSingle();
    if (profileError) throw profileError;
    if (!profile) return NextResponse.json({ error: "Partner KYC profile not found. The partner must submit their profile first." }, { status: 404 });

    if (status === "approved" && !directOverride) {
      const fields = (profile.document_review as any)?.fields || {};
      const required = ["profilePhoto", "licenseFront", "licenseBack"];
      if (profile.driver_type === "cab_driver") required.push("rcDocument", "bankProof");
      const paths: Record<string, string | null> = {
        profilePhoto: profile.profile_photo_path,
        licenseFront: profile.license_front_path,
        licenseBack: profile.license_back_path,
        rcDocument: profile.rc_document_path,
        bankProof: profile.bank_proof_path
      };
      const missing = required.filter(key => !paths[key] || fields[key] !== "verified");
      if (missing.length) {
        return NextResponse.json({
          error: "Approval blocked. Upload and verify every mandatory KYC document first: " + missing.join(", ")
        }, { status: 409 });
      }
    }

    const profilePatch = status === "approved"
      ? { approval_status: status, is_active: true, is_online: false, deactivation_reason: null }
      : { approval_status: status, is_online: false };
    const { error: profileUpdateError } = await admin.from("driver_profiles")
      .update(profilePatch).eq("user_id", userId);
    if (profileUpdateError) throw profileUpdateError;

    const { error: applicationUpdateError } = await admin.from("partner_applications")
      .update({ approval_status: status, rejection_reason: status === "rejected" ? reason : null, updated_at: new Date().toISOString() })
      .eq("user_id", userId);
    if (applicationUpdateError) {
      // Restore the previous profile status if the paired application update fails.
      await admin.from("driver_profiles").update({ approval_status: profile.approval_status }).eq("user_id", userId);
      throw applicationUpdateError;
    }

    const { error: auditError } = await admin.from("qorz_admin_audit_log").insert({
      admin_user_id: authData.user.id,
      admin_email: authData.user.email,
      action: directOverride ? "partner_kyc_override" : "partner_kyc_" + status,
      target_type: "driver_profile",
      target_id: userId,
      details: { reason, previous_status: profile.approval_status, new_status: status }
    });
    if (auditError) {
      console.error("QORZ partner approval audit failed", auditError.message);
      return NextResponse.json({ error: "Approval changed but audit recording failed. Contact support." }, { status: 503 });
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
