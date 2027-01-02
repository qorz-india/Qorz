import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

const dashboardFetch: typeof fetch = (input, init = {}) =>
  fetch(input, { ...init, signal: AbortSignal.timeout(12000) });

export async function GET(request: NextRequest) {
  try {
    const token = request.headers.get("authorization")?.replace(/^Bearer\s+/i, "");
    if (!token) return NextResponse.json({ error: "Partner sign-in required." }, { status: 401 });

    const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
    const anonKey = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
    const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY;
    if (!url || !anonKey || !serviceKey) {
      return NextResponse.json({ error: "Partner service is not configured." }, { status: 503 });
    }

    const auth = createClient(url, anonKey, { auth: { autoRefreshToken: false, persistSession: false }, global: { fetch: dashboardFetch } });
    const { data: authData, error: authError } = await auth.auth.getUser(token);
    const user = authData?.user ?? null;
    if (authError || !user) return NextResponse.json({ error: "Session expired. Please log in again." }, { status: 401 });
    if (user.app_metadata?.account_type !== "partner" && user.user_metadata?.account_type !== "partner") {
      return NextResponse.json({ error: "This account is not a QORZ Partner account." }, { status: 403 });
    }

    const admin = createClient(url, serviceKey, { auth: { autoRefreshToken: false, persistSession: false }, global: { fetch: dashboardFetch } });
    const userClient = createClient(url, anonKey, {
      auth: { autoRefreshToken: false, persistSession: false },
      global: { headers: { Authorization: `Bearer ${token}` }, fetch: dashboardFetch }
    });
    const [profileResult, applicationResult, walletResult, legacyWalletResult, activeBookingResult, completedResult, availableBookingsResult] = await Promise.all([
      admin.from("driver_profiles")
        .select("user_id,driver_type,approval_status,full_name,phone,vehicle_type,vehicle_number,gear_type,license_number,is_blocked,is_online,is_active,profile_photo_path,profile_details,document_review,license_front_path,license_back_path,rc_document_path,bank_account_holder,bank_account_last4,bank_ifsc,kyc_status,identity_verification_status,identity_name_match_status,identity_face_match_status,identity_face_match_score,vehicle_documents_status,duty_eligibility_status,first_activation_deposit_status,first_activation_deposit_refund_due_at,rc_expiry_date,aadhaar_masked_last4,pan_masked,insurance_expiry_date,fitness_expiry_date,road_tax_expiry_date,permit_expiry_date")
        .eq("user_id", user.id).maybeSingle(),
      admin.from("partner_applications")
        .select("full_name,phone,email,partner_type,application_status,approval_status")
        .eq("user_id", user.id).maybeSingle(),
      admin.from("recharge_wallet").select("balance,currency,updated_at")
        .eq("hero_user_id", user.id).maybeSingle(),
      admin.from("driver_wallets").select("balance,currency,is_online_blocked")
        .eq("driver_user_id", user.id).maybeSingle(),
      admin.from("bookings")
        .select("id,booking_code,service_type,vehicle_type,pickup,dropoff,scheduled_at,estimated_fare,payment_amount,status,created_at,booking_details")
        .eq("assigned_driver_id", user.id)
        .in("status", ["accepted", "driver_arrived", "in_progress"])
        .order("created_at", { ascending: false })
        .limit(1)
        .maybeSingle(),
      admin.from("bookings")
        .select("id,payment_amount,estimated_fare,created_at,booking_details")
        .eq("assigned_driver_id", user.id)
        .eq("status", "completed")
        .order("created_at", { ascending: false })
        .limit(1000),
      userClient.rpc("qorz_partner_open_bookings")
    ]);

    if (profileResult.error) throw profileResult.error;
    if (applicationResult.error) throw applicationResult.error;
    if (walletResult.error) throw walletResult.error;
    if (legacyWalletResult.error) throw legacyWalletResult.error;
    if (activeBookingResult.error) throw activeBookingResult.error;
    if (completedResult.error) throw completedResult.error;
    if (availableBookingsResult.error) throw availableBookingsResult.error;

    const indiaDateKey = (value: string | Date) => {
      const parts = new Intl.DateTimeFormat("en-CA", {
        timeZone: "Asia/Kolkata", year: "numeric", month: "2-digit", day: "2-digit"
      }).formatToParts(new Date(value));
      const part = (type: string) => parts.find((item) => item.type === type)?.value || "";
      return `${part("year")}-${part("month")}-${part("day")}`;
    };
    const todayKey = indiaDateKey(new Date());
    const todayBookings = (completedResult.data || []).filter((booking) => {
      const details = booking.booking_details && typeof booking.booking_details === "object"
        ? booking.booking_details as Record<string, unknown>
        : {};
      const completedAt = typeof details.trip_finished_at === "string" && details.trip_finished_at
        ? details.trip_finished_at
        : booking.created_at;
      return indiaDateKey(completedAt) === todayKey;
    });
    const todayEarnings = todayBookings.reduce((sum, booking) => {
      const details = booking.booking_details && typeof booking.booking_details === "object"
        ? booking.booking_details as Record<string, unknown>
        : {};
      const fare = Number(details.total_fare ?? booking.payment_amount ?? booking.estimated_fare ?? 0);
      return sum + (Number.isFinite(fare) ? fare : 0);
    }, 0);

    const profile = profileResult.data;
    const application = applicationResult.data;
    const availableBookings = (availableBookingsResult.data || []).filter((booking: Record<string, unknown>) => {
      const details = booking.booking_details && typeof booking.booking_details === "object"
        ? booking.booking_details as Record<string, unknown>
        : {};
      const service = String(booking.service_type || "") + " " + String(details.service || "");
      return /spare[ _-]?driver|chauffeur|(^|[^a-z])driver([^a-z]|$)/i.test(service);
    });
    if (!profile && !application) {
      return NextResponse.json({ error: "Partner profile was not found. Please contact QORZ support." }, { status: 404 });
    }

    const vehicleExpiryDates = [profile?.rc_expiry_date,profile?.insurance_expiry_date,profile?.fitness_expiry_date,profile?.road_tax_expiry_date,profile?.permit_expiry_date];
    const vehicleExpired = vehicleExpiryDates.some(value => value && String(value) < todayKey);
    const vehicleExpiryMissing = vehicleExpiryDates.some(value => !value);
    const computedVehicleDocumentsStatus = profile?.driver_type === "spare_driver" ? "not_required"
      : vehicleExpired ? "expired"
      : profile?.vehicle_documents_status === "approved" && vehicleExpiryMissing ? "admin_review"
      : profile?.vehicle_documents_status || "not_required";

    const profileDetails = (profile?.profile_details && typeof profile.profile_details === "object")
      ? profile.profile_details as Record<string, unknown>
      : {};
    const documentPaths = (profileDetails.document_paths && typeof profileDetails.document_paths === "object")
      ? profileDetails.document_paths as Record<string, unknown>
      : {};
    // Support both the dedicated profile_photo_path column and older selfie uploads
    // that were saved only inside profile_details.document_paths.selfie.
    const photoCandidates = [
      profile?.profile_photo_path,
      documentPaths.selfie,
      documentPaths.profilePhoto,
      profileDetails.profilePhotoPath,
      profileDetails.profile_photo_path
    ].filter((value): value is string => typeof value === "string" && value.trim().length > 0);
    const profilePhotoPath = photoCandidates[0] || "";
    let profilePhotoUrl = "";
    let profilePhotoResolvedPath = "";
    for (const candidate of [...new Set(photoCandidates)]) {
      const normalizedPath = candidate.startsWith("http")
        ? (candidate.split("/storage/v1/object/sign/partner-photos/")[1]?.split("?")[0] || candidate)
        : candidate;
      const { data: photo, error: photoError } = await admin.storage.from("partner-photos")
        .createSignedUrl(decodeURIComponent(normalizedPath), 60 * 60);
      if (!photoError && photo?.signedUrl) {
        profilePhotoUrl = photo.signedUrl;
        profilePhotoResolvedPath = normalizedPath;
        break;
      }
      if (photoError) console.error("QORZ profile photo candidate unavailable", photoError.message);
    }

    return NextResponse.json({
      partner: {
        userId: user.id,
        name: profile?.full_name || application?.full_name || user.user_metadata?.full_name || "QORZ Partner",
        phone: profile?.phone || application?.phone || user.phone || "",
        email: application ? (application.email || "") : (user.user_metadata?.contact_email || user.email || ""),
        partnerType: profile?.driver_type || application?.partner_type || "cab_driver",
        approvalStatus: profile?.approval_status || application?.approval_status || "pending",
        applicationStatus: application?.application_status || "profile_pending",
        vehicleType: profile?.vehicle_type || "",
        vehicleNumber: profile?.vehicle_number || "",
        gearType: profile?.gear_type || "",
        licenseNumber: profile?.license_number || "",
        profilePhotoPath: profilePhotoResolvedPath || profilePhotoPath,
        profilePhotoUrl,
        profileDetails: profile?.profile_details || {},
        documentReview: profile?.document_review || {},
        kycStatus: profile?.kyc_status || "not_submitted",
        identityVerificationStatus: profile?.identity_verification_status || "pending",
        identityNameMatchStatus: profile?.identity_name_match_status || "pending",
        identityFaceMatchStatus: profile?.identity_face_match_status || "pending",
        identityFaceMatchScore: profile?.identity_face_match_score ?? null,
        vehicleDocumentsStatus: computedVehicleDocumentsStatus,
        dutyEligibilityStatus: profile?.duty_eligibility_status || "blocked",
        firstActivationDepositStatus: profile?.first_activation_deposit_status || "not_paid",
        activationDepositRefundDueAt: profile?.first_activation_deposit_refund_due_at || null,
        aadhaarMaskedLast4: profile?.aadhaar_masked_last4 || "",
        panMasked: profile?.pan_masked || "",
        bankAccountHolder: profile?.bank_account_holder || "",
        bankAccountLast4: profile?.bank_account_last4 || "",
        bankIfsc: profile?.bank_ifsc || "",
        vehicleDocumentExpiries: { insurance: profile?.insurance_expiry_date || null, fitness: profile?.fitness_expiry_date || null, roadTax: profile?.road_tax_expiry_date || null, permit: profile?.permit_expiry_date || null },
        licenseFrontPath: profile?.license_front_path || "",
        licenseBackPath: profile?.license_back_path || "",
        rcDocumentPath: profile?.rc_document_path || "",
        isOnline: profile?.is_online === true,
        isActive: profile?.is_active !== false,
        isBlocked: profile?.is_blocked === true,
        // Home must mirror Wallet & Earnings, with the legacy wallet as a fallback.
        walletBalance: Number(walletResult.data?.balance ?? legacyWalletResult.data?.balance ?? 0),
        walletCurrency: walletResult.data?.currency || legacyWalletResult.data?.currency || "INR",
        walletOnlineBlocked: legacyWalletResult.data?.is_online_blocked === true ||
          Number(walletResult.data?.balance ?? legacyWalletResult.data?.balance ?? 0) < -200,
        todayTrips: todayBookings.length,
        todayEarnings
      },
      activeBooking: activeBookingResult.data || null,
      availableBookings
    });
  } catch (error) {
    console.error("QORZ native Partner dashboard error", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: "Could not load your Partner dashboard. Please try again." }, { status: 500 });
  }
}