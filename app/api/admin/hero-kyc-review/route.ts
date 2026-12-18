import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

const ADMIN_ROLES = ["admin", "super_admin", "support_admin"];

function normalizeName(value: unknown) {
  return String(value || "").normalize("NFKC").trim().replace(/\s+/g, " ").toLocaleUpperCase("en-IN");
}
function indiaToday() { return new Date().toLocaleDateString("en-CA", { timeZone: "Asia/Kolkata" }); }
function validUserId(value: string) {
  return /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(value);
}
export async function POST(request: NextRequest) {
  try {
    const token = request.headers.get("authorization")?.replace(/^Bearer\s+/i, "");
    if (!token) return NextResponse.json({ error: "Admin sign-in required." }, { status: 401 });
    const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
    const anon = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
    const service = process.env.SUPABASE_SERVICE_ROLE_KEY;
    if (!url || !anon || !service) return NextResponse.json({ error: "Admin KYC service is not configured." }, { status: 503 });
    const auth = createClient(url, anon, { auth: { autoRefreshToken: false, persistSession: false } });
    const { data: authData, error: authError } = await auth.auth.getUser(token);
    const adminUser = authData?.user;
    if (authError || !adminUser || !ADMIN_ROLES.includes(String(adminUser.app_metadata?.role || "")))
      return NextResponse.json({ error: "Authorised QORZ Admin access required." }, { status: 403 });

    const body = await request.json().catch(() => ({}));
    const userId = String(body.userId || "");
    const action = String(body.action || "");
    if (!validUserId(userId)) return NextResponse.json({ error: "Invalid Hero account." }, { status: 400 });
    const admin = createClient(url, service, { auth: { autoRefreshToken: false, persistSession: false } });
    const { data: profile, error } = await admin.from("driver_profiles")
      .select("user_id,driver_type,approval_status,full_name,profile_photo_path,license_front_path,license_back_path,rc_document_path,bank_account_holder,bank_account_last4,bank_ifsc,document_review,profile_details,insurance_document_path,fc_document_path,road_tax_document_path,permit_document_path,insurance_expiry_date,fitness_expiry_date,road_tax_expiry_date,permit_expiry_date,identity_name_match_status,identity_face_match_status,identity_face_match_score,identity_verification_status,vehicle_documents_status")
      .eq("user_id", userId).maybeSingle();
    if (error) throw error;
    if (!profile) return NextResponse.json({ error: "Hero profile not found." }, { status: 404 });
    const { data: bankDetails, error: bankDetailsError } = await admin.from("hero_bank_details")
      .select("account_holder,account_number,account_last4,ifsc")
      .eq("hero_user_id", userId).maybeSingle();
    if (bankDetailsError) throw bankDetailsError;

    const details = (profile.profile_details && typeof profile.profile_details === "object" ? profile.profile_details : {}) as Record<string, any>;
    const review = (profile.document_review && typeof profile.document_review === "object" ? profile.document_review : {}) as Record<string, any>;
    const fields = { ...(review.fields || {}) };

    if (action === "document") {
      const key = String(body.document_key || "");
      const status = String(body.status || "");
      const allowed = ["profilePhoto","aadhaarFront","aadhaarBack","panCard","licenseFront","licenseBack","rcDocument","vehicleInsurance","fitnessCertificate","roadTax","vehiclePermit","bankAccount"];
      if (!allowed.includes(key) || !["verified","rejected","pending"].includes(status))
        return NextResponse.json({ error: "Invalid document review status." }, { status: 400 });
      fields[key] = status;
      const vehicleKeys = ["rcDocument","vehicleInsurance","fitnessCertificate","roadTax","vehiclePermit"];
      const identityKeys = ["profilePhoto","aadhaarFront","aadhaarBack","panCard","licenseFront","licenseBack","bankAccount"];
      const patch: Record<string, unknown> = {
        document_review: { ...review, fields, updated_at: new Date().toISOString(), last_reviewed_at: new Date().toISOString(), reviewed_by: adminUser.id },
        is_online: false
      };
      if (vehicleKeys.includes(key)) {
        patch.vehicle_documents_status = "admin_review";
        patch.duty_eligibility_status = "blocked";
        patch.kyc_status = "vehicle_pending";
      } else if (identityKeys.includes(key)) {
        patch.identity_verification_status = "pending";
        patch.identity_name_match_status = "pending";
        patch.identity_face_match_status = "pending";
        patch.identity_face_match_score = null;
        patch.identity_review_reason = "Identity or bank document review changed; Admin verification required.";
        patch.approval_status = "pending";
        patch.kyc_status = "identity_pending";
      }
      const { error: saveError } = await admin.from("driver_profiles").update(patch).eq("user_id", userId);
      if (saveError) throw saveError;
      if (identityKeys.includes(key)) {
        const { error: applicationError } = await admin.from("partner_applications")
          .update({ approval_status: "pending", updated_at: new Date().toISOString() }).eq("user_id", userId);
        if (applicationError) throw applicationError;
      }
      return NextResponse.json({ ok: true, document_key: key, status });
    }

    if (action === "identity") {
      const names = {
        aadhaar: normalizeName(body.aadhaar_name),
        pan: normalizeName(body.pan_name),
        licence: normalizeName(body.driving_licence_name)
      };
      if (Object.values(names).some(value => value.length < 2))
        return NextResponse.json({ error: "Admin must enter the name read from Aadhaar, PAN and Driving Licence." }, { status: 400 });
      const namesMatch = names.aadhaar === names.pan && names.pan === names.licence;
      const faceScore = body.face_match_score === null || body.face_match_score === undefined || body.face_match_score === ""
        ? null : Number(body.face_match_score);
      if (faceScore !== null && (!Number.isFinite(faceScore) || faceScore < 0 || faceScore > 100))
        return NextResponse.json({ error: "Face match score must be between 0 and 100." }, { status: 400 });
      const faceDecision = faceScore === null ? "unclear" : faceScore >= 50 ? "matched" : "mismatch";
      const identityStatus = namesMatch && faceDecision === "matched" ? "auto_approved" : "admin_review";
      const reason = !namesMatch ? "Identity names do not match exactly; Admin Review required."
        : faceDecision === "unclear" ? "Face image unclear; Admin Review required. Do not auto-reject."
        : faceDecision === "mismatch" ? "Face match score below 50%; Admin Review required. Do not auto-reject."
        : null;
      const { error: saveError } = await admin.from("driver_profiles").update({
        identity_name_match_status: namesMatch ? "matched" : "mismatch",
        identity_face_match_status: faceDecision,
        identity_face_match_score: faceScore,
        identity_verification_status: identityStatus,
        identity_review_reason: reason,
        document_review: { ...review, identity_names: { aadhaar: String(body.aadhaar_name).trim(), pan: String(body.pan_name).trim(), driving_licence: String(body.driving_licence_name).trim() }, fields, updated_at: new Date().toISOString(), last_reviewed_at: new Date().toISOString(), reviewed_by: adminUser.id },
        kyc_status: identityStatus === "auto_approved" ? "vehicle_pending" : "admin_review",
        kyc_reviewed_at: new Date().toISOString(),
        kyc_reviewed_by: adminUser.id
      }).eq("user_id", userId);
      if (saveError) throw saveError;
      return NextResponse.json({ ok: true, identity_status: identityStatus, names_match: namesMatch, face_status: faceDecision, face_score: faceScore, review_reason: reason });
    }

    if (action === "identity_admin_decision") {
      if (String(body.decision || "") !== "approve") return NextResponse.json({ error: "Unsupported manual identity decision." }, { status: 400 });
      const aadhaar = normalizeName(body.aadhaar_name);
      const pan = normalizeName(body.pan_name);
      const licence = normalizeName(body.driving_licence_name);
      if (!aadhaar || aadhaar !== pan || pan !== licence) {
        return NextResponse.json({ error: "Names on Aadhaar, PAN and Driving Licence must match exactly. Manual approval is not permitted while names differ." }, { status: 409 });
      }
      const { error: saveError } = await admin.from("driver_profiles").update({
        identity_name_match_status: "matched",
        identity_face_match_status: "admin_approved",
        identity_verification_status: "auto_approved",
        identity_review_reason: "Admin manually reviewed unclear or below-threshold face match; names matched exactly.",
        document_review: { ...review, identity_names: { aadhaar: String(body.aadhaar_name).trim(), pan: String(body.pan_name).trim(), driving_licence: String(body.driving_licence_name).trim() }, fields, updated_at: new Date().toISOString(), last_reviewed_at: new Date().toISOString(), reviewed_by: adminUser.id },
        kyc_status: "vehicle_pending",
        kyc_reviewed_at: new Date().toISOString(),
        kyc_reviewed_by: adminUser.id
      }).eq("user_id", userId);
      if (saveError) throw saveError;
      return NextResponse.json({ ok: true, identity_status: "auto_approved", manually_reviewed: true });
    }

    if (action === "vehicle") {
      if (profile.driver_type === "spare_driver") {
        await admin.from("driver_profiles").update({ vehicle_documents_status: "not_required", kyc_status: profile.identity_verification_status === "auto_approved" ? "approved" : "admin_review" }).eq("user_id", userId);
        return NextResponse.json({ ok: true, vehicle_documents_status: "not_required" });
      }
      const expiry = {
        rc: String(body.rc_expiry_date || ""),
        insurance: String(body.insurance_expiry_date || ""),
        fitness: String(body.fitness_expiry_date || ""),
        roadTax: String(body.road_tax_expiry_date || ""),
        permit: String(body.permit_expiry_date || "")
      };
      const required = ["rcDocument","vehicleInsurance","fitnessCertificate","roadTax","vehiclePermit"];
      const missing = required.filter(key => !fields[key] || fields[key] !== "verified");
      const dateMissing = Object.entries(expiry).filter(([,value]) => !/^\d{4}-\d{2}-\d{2}$/.test(value)).map(([key])=>key);
      const expired = Object.entries(expiry).filter(([,value]) => value && value < indiaToday()).map(([key])=>key);
      if (missing.length || dateMissing.length || expired.length) {
        await admin.from("driver_profiles").update({
          vehicle_documents_status: expired.length ? "expired" : "admin_review",
          kyc_status: "vehicle_pending",
          rc_expiry_date: expiry.rc || null,
          insurance_expiry_date: expiry.insurance || null,
          fitness_expiry_date: expiry.fitness || null,
          road_tax_expiry_date: expiry.roadTax || null,
          permit_expiry_date: expiry.permit || null
        }).eq("user_id", userId);
        return NextResponse.json({ ok: false, vehicle_documents_status: expired.length ? "expired" : "admin_review", missing, dateMissing, expired }, { status: 409 });
      }
      const { error: saveError } = await admin.from("driver_profiles").update({
        vehicle_documents_status: "approved",
        rc_expiry_date: expiry.rc,
        insurance_expiry_date: expiry.insurance,
        fitness_expiry_date: expiry.fitness,
        road_tax_expiry_date: expiry.roadTax,
        permit_expiry_date: expiry.permit,
        kyc_status: profile.identity_verification_status === "auto_approved" ? "approved" : "admin_review"
      }).eq("user_id", userId);
      if (saveError) throw saveError;
      return NextResponse.json({ ok: true, vehicle_documents_status: "approved" });
    }

    if (action === "approve") {
      const requiredIdentity = ["profilePhoto","aadhaarFront","aadhaarBack","panCard","licenseFront","licenseBack","bankAccount"];
      const missingIdentity = requiredIdentity.filter(key => fields[key] !== "verified");
      const uploadedPaths = (details.document_paths && typeof details.document_paths === "object" ? details.document_paths : {}) as Record<string,string>;
      const identityPaths: Record<string, string | null> = {
        profilePhoto: profile.profile_photo_path || uploadedPaths.selfie || null,
        aadhaarFront: uploadedPaths.aadhaar_front || null,
        aadhaarBack: uploadedPaths.aadhaar_back || null,
        panCard: uploadedPaths.pan_card || null,
        licenseFront: profile.license_front_path || null,
        licenseBack: profile.license_back_path || null
      };
      const missingFiles = Object.entries(identityPaths).filter(([,value]) => !value).map(([key]) => key);
      if (profile.identity_verification_status !== "auto_approved" || profile.identity_name_match_status !== "matched") {
        return NextResponse.json({ error: "Identity requires completed Admin Review and exact name matching before final approval." }, { status: 409 });
      }
      if (missingIdentity.length || missingFiles.length) return NextResponse.json({ error: "Mandatory identity/bank checks incomplete. Missing review: " + missingIdentity.join(", ") + ". Missing uploads: " + missingFiles.join(", ") }, { status: 409 });
      if (!bankDetails?.account_holder || !bankDetails?.account_number || !bankDetails?.ifsc) {
        return NextResponse.json({ error: "Complete bank account holder name, account number and IFSC before approval." }, { status: 409 });
      }
      if (profile.driver_type !== "spare_driver") {
        const vehicleFiles = [profile.rc_document_path, profile.insurance_document_path || uploadedPaths.insurance, profile.fc_document_path || uploadedPaths.fc, profile.road_tax_document_path || uploadedPaths.road_tax, profile.permit_document_path || uploadedPaths.permit];
        if (profile.vehicle_documents_status !== "approved" || vehicleFiles.some(value => !value)) {
          return NextResponse.json({ error: "All five vehicle documents must be uploaded, verified and have future expiry dates before final approval." }, { status: 409 });
        }
      }
      const { error: saveError } = await admin.from("driver_profiles").update({
        approval_status: "approved", is_active: true, is_online: false, deactivation_reason: null,
        kyc_status: "approved", kyc_reviewed_at: new Date().toISOString(), kyc_reviewed_by: adminUser.id
      }).eq("user_id", userId);
      if (saveError) throw saveError;
      await admin.from("partner_applications").update({ approval_status: "approved", updated_at: new Date().toISOString() }).eq("user_id", userId);
      return NextResponse.json({ ok: true, message: "Hero KYC approved. The Dashboard is available. First Online activation still requires the one-time ₹350 deposit." });
    }

    return NextResponse.json({ error: "Unsupported KYC review action." }, { status: 400 });
  } catch (error) {
    console.error("QORZ Hero Admin KYC review failed", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: "Could not save KYC review. Refresh and try again." }, { status: 500 });
  }
}
