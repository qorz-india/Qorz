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
    if (authError || !authData.user || !["admin", "super_admin", "support_admin"].includes(String(authData.user.app_metadata?.role || "")))
      return NextResponse.json({ error: "Only an authorised QORZ admin can review partner documents." }, { status: 403 });
    const body = await request.json();
    const userId = String(body.userId || "");
    if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(userId))
      return NextResponse.json({ error: "Invalid partner account." }, { status: 400 });
    const admin = createClient(url, serviceKey, { auth: { autoRefreshToken: false, persistSession: false } });
    const { data: profile, error } = await admin.from("driver_profiles")
      .select("user_id,full_name,phone,driver_type,date_of_birth,license_name,license_number,license_classes,present_address,address_pincode,family_contacts,vehicle_type,vehicle_number,gear_type,rc_expiry_date,profile_photo_path,license_front_path,license_back_path,rc_document_path,bank_proof_path,police_verification_path,medical_fitness_path,bank_account_holder,bank_account_last4,bank_ifsc,aadhaar_masked_last4,pan_masked,identity_name_match_status,identity_face_match_status,identity_face_match_score,identity_verification_status,vehicle_documents_status,first_activation_deposit_status,first_activation_deposit_refund_due_at,insurance_expiry_date,fitness_expiry_date,road_tax_expiry_date,permit_expiry_date,document_review,profile_details")
      .eq("user_id", userId).maybeSingle();
    if (error) throw error;
    if (!profile) return NextResponse.json({ error: "Partner profile not found." }, { status: 404 });
    const paths: Record<string, string | null> = {
      profilePhoto: profile.profile_photo_path,
      licenseFront: profile.license_front_path,
      licenseBack: profile.license_back_path,
      rcDocument: profile.rc_document_path,
      bankProof: profile.bank_proof_path,
      policeVerification: profile.police_verification_path,
      medicalFitness: profile.medical_fitness_path
    };
    const profileDetails = (profile.profile_details && typeof profile.profile_details === "object" ? profile.profile_details : {}) as Record<string, any>;
    const uploadedPaths = (profileDetails.document_paths && typeof profileDetails.document_paths === "object" ? profileDetails.document_paths : {}) as Record<string, string>;
    paths.aadhaarFront = uploadedPaths.aadhaar_front || null;
    paths.aadhaarBack = uploadedPaths.aadhaar_back || null;
    paths.panCard = uploadedPaths.pan_card || null;
    paths.vehicleInsurance = uploadedPaths.insurance || null;
    paths.fitnessCertificate = uploadedPaths.fc || null;
    paths.roadTax = uploadedPaths.road_tax || null;
    paths.vehiclePermit = uploadedPaths.permit || null;
    const documents: Record<string, string | null> = {};
    for (const [key, path] of Object.entries(paths)) {
      if (!path) { documents[key] = null; continue; }
      const bucket = key === "profilePhoto" ? "partner-photos" : "partner-documents";
      const { data, error: signError } = await admin.storage.from(bucket).createSignedUrl(path, 300);
      if (signError) { documents[key] = null; continue; }
      documents[key] = data.signedUrl;
    }
    return NextResponse.json({ profile, documents });
  } catch (error) {
    console.error("QORZ partner document review error", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: "Could not load partner documents." }, { status: 500 });
  }
}
