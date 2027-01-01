import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

function matchesImageSignature(bytes: Buffer, mime: string) {
  if (mime === "image/jpeg") {
    return bytes.length >= 3 && bytes[0] === 0xff && bytes[1] === 0xd8 && bytes[2] === 0xff;
  }
  if (mime === "image/png") {
    return bytes.length >= 8 &&
      bytes.subarray(0, 8).equals(Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]));
  }
  if (mime === "image/webp") {
    return bytes.length >= 12 &&
      bytes.toString("ascii", 0, 4) === "RIFF" &&
      bytes.toString("ascii", 8, 12) === "WEBP";
  }
  return false;
}

const DOCS: Record<string, { bucket: string; column?: string; label: string }> = {
  selfie: { bucket: "partner-photos", column: "profile_photo_path", label: "Profile selfie" },
  aadhaar_front: { bucket: "partner-documents", label: "Aadhaar front" },
  aadhaar_back: { bucket: "partner-documents", label: "Aadhaar back" },
  pan_card: { bucket: "partner-documents", label: "PAN card" },
  license_front: { bucket: "partner-documents", column: "license_front_path", label: "Driving licence front" },
  license_back: { bucket: "partner-documents", column: "license_back_path", label: "Driving licence back" },
  rc: { bucket: "partner-documents", column: "rc_document_path", label: "Vehicle RC" },
  insurance: { bucket: "partner-documents", column: "insurance_document_path", label: "Vehicle insurance" },
  fc: { bucket: "partner-documents", column: "fc_document_path", label: "Fitness certificate" },
  road_tax: { bucket: "partner-documents", column: "road_tax_document_path", label: "Road tax" },
  permit: { bucket: "partner-documents", column: "permit_document_path", label: "Vehicle permit" }
};

export async function POST(request: NextRequest) {
  try {
    const token = request.headers.get("authorization")?.replace(/^Bearer\s+/i, "");
    if (!token) return NextResponse.json({ error: "Hero sign-in required." }, { status: 401 });
    const body = await request.json();
    const docType = String(body.doc_type || "");
    const spec = DOCS[docType];
    if (!spec) return NextResponse.json({ error: "Unsupported document type." }, { status: 400 });
    const encoded = String(body.image_base64 || "");
    if (!encoded || encoded.length > 12_000_000) return NextResponse.json({ error: "Image is missing or too large. Please choose a smaller photo." }, { status: 413 });
    if (!/^(?:[A-Za-z0-9+/]{4})*(?:[A-Za-z0-9+/]{2}==|[A-Za-z0-9+/]{3}=)?$/.test(encoded)) {
      return NextResponse.json({ error: "Image data is not valid base64." }, { status: 400 });
    }
    const mime = String(body.mime_type || "image/jpeg").toLowerCase();
    if (!["image/jpeg", "image/png", "image/webp"].includes(mime)) return NextResponse.json({ error: "Only JPG, PNG or WebP images are accepted." }, { status: 400 });
    const bytes = Buffer.from(encoded, "base64");
    if (bytes.length < 100 || bytes.length > 8 * 1024 * 1024) return NextResponse.json({ error: "Image size must be under 8 MB after compression." }, { status: 413 });
    if (bytes.toString("base64") !== encoded || !matchesImageSignature(bytes, mime)) {
      return NextResponse.json({ error: "Image content does not match the selected JPG, PNG or WebP format." }, { status: 400 });
    }
    const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
    const anonKey = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
    const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY;
    if (!url || !anonKey || !serviceKey) return NextResponse.json({ error: "Hero document service is not configured." }, { status: 503 });
    const auth = createClient(url, anonKey, { auth: { autoRefreshToken: false, persistSession: false } });
    const { data: authData, error: authError } = await auth.auth.getUser(token);
    const user = authData?.user;
    if (authError || !user) return NextResponse.json({ error: "Session expired. Please log in again." }, { status: 401 });
    if (user.app_metadata?.account_type !== "partner" && user.user_metadata?.account_type !== "partner")
      return NextResponse.json({ error: "This account is not a QORZ Hero account." }, { status: 403 });
    const admin = createClient(url, serviceKey, { auth: { autoRefreshToken: false, persistSession: false } });
    const { data: profile, error: profileError } = await admin.from("driver_profiles")
      .select("user_id,driver_type,profile_details,document_review,kyc_status").eq("user_id", user.id).maybeSingle();
    if (profileError) throw profileError;
    if (!profile) return NextResponse.json({ error: "Hero profile was not found." }, { status: 404 });
    const role = profile.driver_type || "cab_driver";
    const vehicleOnly = ["rc", "insurance", "fc", "road_tax", "permit"];
    if (role === "spare_driver" && vehicleOnly.includes(docType)) {
      return NextResponse.json({ error: "Spare Driver accounts do not require vehicle documents." }, { status: 400 });
    }

    const ext = mime === "image/png" ? "png" : mime === "image/webp" ? "webp" : "jpg";
    const path = `${user.id}/${docType}/${Date.now()}.${ext}`;
    const { error: uploadError } = await admin.storage.from(spec.bucket).upload(path, bytes, {
      contentType: mime, upsert: true, cacheControl: "private, no-store"
    });
    if (uploadError) throw uploadError;

    const details = (profile.profile_details && typeof profile.profile_details === "object" ? profile.profile_details : {}) as Record<string, unknown>;
    const docPaths = (details.document_paths && typeof details.document_paths === "object" ? details.document_paths : {}) as Record<string, string>;
    docPaths[docType] = path;
    const review = (profile.document_review && typeof profile.document_review === "object" ? profile.document_review : {}) as Record<string, unknown>;
    const fields = (review.fields && typeof review.fields === "object" ? review.fields : {}) as Record<string, string>;
    const reviewKey: Record<string, string> = { selfie: "profilePhoto", aadhaar_front: "aadhaarFront", aadhaar_back: "aadhaarBack", pan_card: "panCard", license_front: "licenseFront", license_back: "licenseBack", rc: "rcDocument", insurance: "vehicleInsurance", fc: "fitnessCertificate", road_tax: "roadTax", permit: "vehiclePermit" };
    fields[reviewKey[docType] || docType] = docType === "selfie" ? "captured" : "pending";
    const patch: Record<string, unknown> = {
      profile_details: { ...details, document_paths: docPaths },
      document_review: { ...review, fields, updated_at: new Date().toISOString() },
      kyc_status: "identity_pending",
      kyc_submitted_at: new Date().toISOString(),
      is_online: false
    };
    if (vehicleOnly.includes(docType)) {
      patch.vehicle_documents_status = "pending";
      patch.duty_eligibility_status = "blocked";
    } else {
      patch.identity_verification_status = "pending";
      patch.identity_name_match_status = "pending";
      patch.identity_face_match_status = "pending";
      patch.identity_face_match_score = null;
      patch.identity_review_reason = null;
      patch.approval_status = "pending";
    }
    if (spec.column) patch[spec.column] = path;
    const { error: updateError } = await admin.from("driver_profiles").update(patch).eq("user_id", user.id);
    if (updateError) {
      await admin.storage.from(spec.bucket).remove([path]);
      throw updateError;
    }
    if (!vehicleOnly.includes(docType)) {
      const { error: applicationError } = await admin.from("partner_applications")
        .update({ approval_status: "pending", updated_at: new Date().toISOString() }).eq("user_id", user.id);
      if (applicationError) throw applicationError;
    }
    return NextResponse.json({ ok: true, doc_type: docType, status: "pending", message: `${spec.label} uploaded. Admin verification pending.` });
  } catch (error) {
    console.error("QORZ Hero document upload failed", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: "Could not upload this image. Please try again." }, { status: 500 });
  }
}
