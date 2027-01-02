import { NextResponse } from "next/server";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

export async function GET() {
  const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
  const anonKey = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
  if (!url || !anonKey) {
    return NextResponse.json(
      { error: "Realtime configuration is not available." },
      { status: 503, headers: { "Cache-Control": "no-store" } }
    );
  }

  // The anon/publishable key is designed for mobile clients. It grants no data
  // access by itself; every row remains protected by the caller's JWT and RLS.
  return NextResponse.json(
    { url, anon_key: anonKey },
    { headers: { "Cache-Control": "no-store", "Vary": "Authorization" } }
  );
}
