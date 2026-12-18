import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

const ADMIN_ROLES = ["admin", "super_admin", "support_admin"];
const today = () => new Date().toLocaleDateString("en-CA", { timeZone: "Asia/Kolkata" });

export async function POST(request: NextRequest) {
  try {
    const token = request.headers.get("authorization")?.replace(/^Bearer\s+/i, "");
    if (!token) return NextResponse.json({ error: "Admin sign-in required." }, { status: 401 });
    const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
    const anonKey = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
    const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY;
    if (!url || !anonKey || !serviceKey) return NextResponse.json({ error: "Admin service is not configured." }, { status: 503 });

    const auth = createClient(url, anonKey, { auth: { autoRefreshToken: false, persistSession: false } });
    const { data: authData, error: authError } = await auth.auth.getUser(token);
    if (authError || !authData.user || !ADMIN_ROLES.includes(String(authData.user.app_metadata?.role || ""))) {
      return NextResponse.json({ error: "Only an authorised QORZ Admin can approve Heroes." }, { status: 403 });
    }

    const body = await request.json().catch(() => ({}));
    const userId = String(body.userId || "");
    const status = String(body.status || "");
    const reason = String(body.reason || "").trim() || null;
    if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(userId) ||
        !["approved","rejected"].includes(status)) {
      return NextResponse.json({ error: "Invalid Hero account or approval status." }, { status: 400 });
    }
    if (body.directOverride === true) {
      return NextResponse.json({ error: "Direct approval bypass is disabled. Complete the mandatory KYC review instead." }, { status: 409 });
    }

    const admin = createClient(url, serviceKey, { auth: { autoRefreshToken: false, persistSession: false } });
    const { data: profile, error: profileError } = await admin.from("driver_profiles")
      .select("user_id,driver_type,approval_status,profile_photo_path,license_front_path,license_back_path,rc_document_path,bank_account_holder,bank_account_last4,bank_ifsc,document_review,profile_details,identity_name_match_status,identity_verification_status,vehicle_documents_status,insurance_expiry_date,fitness_expiry_date,road_tax_expiry_date,permit_expiry_date,rc_expiry_date")
      .eq("user_id", userId).maybeSingle();
    if (profileError) throw profileError;
    if (!profile) return NextResponse.json({ error: "Hero KYC profile not found." }, { status: 404 });
    const { data: bankDetails, error: bankDetailsError } = await admin.from("hero_bank_details")
      .select("account_holder,account_number,ifsc")
      .eq("hero_user_id", userId).maybeSingle();
    if (bankDetailsError) throw bankDetailsError;

    if (status === "approved") {
      const fields = (profile.document_review as any)?.fields || {};
      const required = ["profilePhoto","aadhaarFront","aadhaarBack","panCard","licenseFront","licenseBack","bankAccount"];
      if (required.some(key => fields[key] !== "verified")) {
        return NextResponse.json({ error: "Identity and bank details must all be verified by Admin before approval." }, { status: 409 });
      }
      if (profile.identity_verification_status !== "auto_approved" || profile.identity_name_match_status !== "matched") {
        return NextResponse.json({ error: "Identity verification is not approved. Exact Aadhaar, PAN and Driving Licence name matching is required." }, { status: 409 });
      }
      if (!bankDetails?.account_holder || !bankDetails?.account_number || !bankDetails?.ifsc) {
        return NextResponse.json({ error: "Bank account holder, account number and IFSC are required." }, { status: 409 });
      }
      if (profile.driver_type !== "spare_driver") {
        const vehicleKeys = ["rcDocument","vehicleInsurance","fitnessCertificate","roadTax","vehiclePermit"];
        const expiryDates = [profile.rc_expiry_date,profile.insurance_expiry_date,profile.fitness_expiry_date,profile.road_tax_expiry_date,profile.permit_expiry_date];
        if (profile.vehicle_documents_status !== "approved" || vehicleKeys.some(key => fields[key] !== "verified") ||
            expiryDates.some(value => !value || String(value) < today())) {
          return NextResponse.json({ error: "All five vehicle documents must be verified and all expiry dates must be in the future." }, { status: 409 });
        }
      }
    }

    const previous = profile.approval_status;
    const patch = status === "approved"
      ? { approval_status: "approved", is_active: true, is_online: false, deactivation_reason: null, kyc_status: "approved" }
      : { approval_status: "rejected", is_online: false, kyc_status: "rejected", identity_verification_status: "rejected" };
    const { error: updateError } = await admin.from("driver_profiles").update(patch).eq("user_id", userId);
    if (updateError) throw updateError;
    const { error: appError } = await admin.from("partner_applications")
      .update({ approval_status: status, rejection_reason: status === "rejected" ? reason : null, updated_at: new Date().toISOString() })
      .eq("user_id", userId);
    if (appError) {
      await admin.from("driver_profiles").update({ approval_status: previous }).eq("user_id", userId);
      throw appError;
    }
    return NextResponse.json({ success: true, message: status === "approved"
      ? "Hero approved. Dashboard access is enabled; first Online activation still requires the one-time ₹350 deposit."
      : "Hero application rejected by Admin." });
  } catch (error) {
    console.error("QORZ Hero approval failed", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: "Could not update Hero approval. Refresh and try again." }, { status: 500 });
  }
}
