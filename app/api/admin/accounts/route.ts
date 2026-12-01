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
    if (!url || !anonKey || !serviceKey) return NextResponse.json({ error: "Account service is not configured." }, { status: 500 });

    const authClient = createClient(url, anonKey, { auth: { autoRefreshToken: false, persistSession: false } });
    const { data: authData, error: authError } = await authClient.auth.getUser(token);
    if (authError || !authData.user || authData.user.app_metadata?.role !== "admin") {
      return NextResponse.json({ error: "Only an authorised YREL admin can delete accounts." }, { status: 403 });
    }

    const body = await request.json();
    const userId = String(body.userId || "");
    const accountType = String(body.accountType || "");
    if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(userId) ||
        !["customer", "partner"].includes(accountType)) {
      return NextResponse.json({ error: "Invalid account selection." }, { status: 400 });
    }

    const admin = createClient(url, serviceKey, { auth: { autoRefreshToken: false, persistSession: false } });

    // A user may have both a partner profile and seat-share customer bookings.
    // Remove this FK blocker for either account type before deleting auth.users.
    const { error: ownSeatBookingsError } = await admin.from("seat_share_bookings").delete().eq("customer_user_id", userId);
    if (ownSeatBookingsError) throw new Error("Could not delete account's seat-share bookings: " + ownSeatBookingsError.message);

    if (accountType === "customer") {
      const { error: bookingsError } = await admin.from("bookings").delete().eq("user_id", userId);
      if (bookingsError) throw new Error("Could not delete customer's bookings: " + bookingsError.message);
      const { error: seatError } = await admin.from("seat_share_bookings").delete().eq("customer_user_id", userId);
      if (seatError) throw new Error("Could not delete customer's seat-share bookings: " + seatError.message);
      const { error: locationsError } = await admin.from("customer_saved_locations").delete().eq("user_id", userId);
      if (locationsError) throw new Error("Could not delete customer's saved locations: " + locationsError.message);
      const { error: profileError } = await admin.from("customers").delete().eq("id", userId);
      if (profileError) throw new Error("Could not delete customer profile: " + profileError.message);
    } else {
      const { data: trips, error: tripReadError } = await admin.from("seat_share_trips").select("id").eq("driver_user_id", userId);
      if (tripReadError) throw new Error("Could not load driver's seat-share trips: " + tripReadError.message);
      const tripIds = (trips || []).map((trip: { id: string }) => trip.id);
      if (tripIds.length) {
        const { error: seatError } = await admin.from("seat_share_bookings").delete().in("trip_id", tripIds);
        if (seatError) throw new Error("Could not remove bookings from driver's seat-share trips: " + seatError.message);
        const { error: tripError } = await admin.from("seat_share_trips").delete().in("id", tripIds);
        if (tripError) throw new Error("Could not remove driver's seat-share trips: " + tripError.message);
      }
      const { error: assignedError } = await admin.from("bookings").update({ assigned_driver_id: null, assigned_at: null }).eq("assigned_driver_id", userId);
      if (assignedError) throw new Error("Could not clear driver assignments: " + assignedError.message);
      const { error: ledgerError } = await admin.from("wallet_transactions").delete().eq("driver_user_id", userId);
      if (ledgerError) throw new Error("Could not delete driver's wallet transactions: " + ledgerError.message);
      const { error: walletError } = await admin.from("driver_wallets").delete().eq("driver_user_id", userId);
      if (walletError) throw new Error("Could not delete driver's wallet: " + walletError.message);
      const { error: profileError } = await admin.from("driver_profiles").delete().eq("user_id", userId);
      if (profileError) throw new Error("Could not delete driver profile: " + profileError.message);
      const { error: applicationError } = await admin.from("partner_applications").delete().eq("user_id", userId);
      if (applicationError) throw new Error("Could not delete partner application: " + applicationError.message);
      const { error: partnerBookingsError } = await admin.from("bookings").delete().eq("user_id", userId);
      if (partnerBookingsError) throw new Error("Could not delete partner-created customer bookings: " + partnerBookingsError.message);
      const { error: customerLocationsError } = await admin.from("customer_saved_locations").delete().eq("user_id", userId);
      if (customerLocationsError) throw new Error("Could not delete partner-linked saved locations: " + customerLocationsError.message);
      const { error: customerProfileError } = await admin.from("customers").delete().eq("id", userId);
      if (customerProfileError) throw new Error("Could not delete linked customer profile: " + customerProfileError.message);
    }

    const { error: pushTokenError } = await admin.from("customer_push_tokens").delete().eq("user_id", userId);
    if (pushTokenError) throw new Error("Could not clear push notification tokens: " + pushTokenError.message);
    const { error: otpError } = await admin.from("phone_verification_tokens").delete().eq("user_id", userId);
    if (otpError) throw new Error("Could not clear account verification records: " + otpError.message);
    const { error: phoneIndexError } = await admin.from("account_phone_index").delete().eq("user_id", userId);
    if (phoneIndexError) throw new Error("Could not clear account phone index: " + phoneIndexError.message);

    const { error: deleteAuthError } = await admin.auth.admin.deleteUser(userId);
    if (deleteAuthError && !/not found|user not found/i.test(deleteAuthError.message)) {
      throw new Error("Profile records were removed, but login account deletion failed: " + deleteAuthError.message);
    }

    return NextResponse.json({ success: true, message: accountType === "customer" ? "Customer account and profile records deleted." : "Partner login, application, driver profile and wallet records deleted." });
  } catch (error) {
    console.error("YREL admin account deletion failed", error);
    return NextResponse.json({ error: error instanceof Error ? error.message : "Account deletion failed." }, { status: 500 });
  }
}
