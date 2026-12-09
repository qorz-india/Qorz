import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

const normalizeIndianMobile = (value: unknown) =>
  String(value ?? "").replace(/\D/g, "").slice(-10);

export async function POST(request: NextRequest) {
  try {
    const body = await request.json();
    const digits = normalizeIndianMobile(body.phone);
    const accountType = String(body.accountType || "");
    if (!/^[6-9]\d{9}$/.test(digits) || !["customer", "partner"].includes(accountType)) {
      return NextResponse.json({ error: "Enter a valid mobile number." }, { status: 400 });
    }

    const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
    const key = process.env.SUPABASE_SERVICE_ROLE_KEY;
    if (!url || !key) {
      return NextResponse.json({ error: "Account service is not configured." }, { status: 500 });
    }

    const admin = createClient(url, key, {
      auth: { autoRefreshToken: false, persistSession: false }
    });
    let registered = false;

    if (accountType === "partner") {
      // Match the last 10 digits because legacy QORZ records may store +91,
      // 91, or local mobile format. Read the existing Partner tables only.
      const [profiles, applications] = await Promise.all([
        admin.from("driver_profiles").select("user_id,phone").not("phone", "is", null).limit(2000),
        admin.from("partner_applications").select("user_id,phone").not("phone", "is", null).limit(2000)
      ]);
      if (profiles.error) throw profiles.error;
      if (applications.error) throw applications.error;

      const profileMatch = (profiles.data || []).some(row =>
        normalizeIndianMobile(row.phone) === digits
      );
      const applicationMatch = (applications.data || []).some(row =>
        normalizeIndianMobile(row.phone) === digits
      );
      registered = profileMatch || applicationMatch;

      // Fallback to Supabase Auth phone when the Partner row's phone field is empty
      // or stored in an older format, but require the Partner account metadata.
      if (!registered) {
        for (let page = 1; page <= 10; page++) {
          const { data, error } = await admin.auth.admin.listUsers({ page, perPage: 1000 });
          if (error) throw error;
          registered = data.users.some(user =>
            normalizeIndianMobile(user.phone) === digits &&
            user.user_metadata?.account_type === "partner"
          );
          if (registered || data.users.length < 1000) break;
        }
      }
    } else {
      for (let page = 1; page <= 10; page++) {
        const { data, error } = await admin.auth.admin.listUsers({ page, perPage: 1000 });
        if (error) throw error;
        registered = data.users.some(user =>
          normalizeIndianMobile(user.phone) === digits &&
          user.user_metadata?.account_type === accountType
        );
        if (registered || data.users.length < 1000) break;
      }
    }

    return NextResponse.json({ registered });
  } catch (error) {
    console.error("QORZ phone lookup error", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json(
      { error: "Could not check this number right now. Please try again." },
      { status: 500 }
    );
  }
}