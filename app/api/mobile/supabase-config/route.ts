import { NextResponse } from "next/server";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

// Expose only public Supabase client configuration, never the service-role key.
export async function GET() {
  const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
  const key = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
  if (!url || !key) return NextResponse.json({ error: "Customer data service is not configured." }, { status: 503 });
  return NextResponse.json({ supabaseUrl: url, anonKey: key }, { headers: { "Cache-Control": "public, max-age=300, s-maxage=300" } });
}
