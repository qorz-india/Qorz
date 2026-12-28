import { NextRequest, NextResponse } from "next/server";

export const dynamic = "force-dynamic";

export async function GET(request: NextRequest) {
  const host = request.nextUrl.hostname.toLowerCase();
  const role = host === "customer.qorz.in" ? "CUSTOMER" : host === "hero.qorz.in" ? "HERO" : null;
  if (!role) return new NextResponse("Not found", { status: 404 });
  const configured = process.env["QORZ_" + role + "_APK_URL"];
  if (!configured) return new NextResponse("APK download is not available yet.", { status: 503, headers: { "Cache-Control": "no-store" } });
  let url: URL;
  try { url = new URL(configured); } catch { return new NextResponse("APK download configuration error.", { status: 503 }); }
  if (url.protocol !== "https:" || url.username || url.password) return new NextResponse("APK download configuration error.", { status: 503 });
  try {
    const upstream = await fetch(url, { cache: "no-store", redirect: "error" });
    if (!upstream.ok || !upstream.body || upstream.headers.get("content-type")?.includes("text/html")) return new NextResponse("APK temporarily unavailable.", { status: 503 });
    const headers = new Headers({ "Content-Type": "application/vnd.android.package-archive", "Content-Disposition": 'attachment; filename="QORZ-' + (role === "HERO" ? "Hero" : "Customer") + '.apk"', "Cache-Control": "no-store", "X-Content-Type-Options": "nosniff" });
    const size = upstream.headers.get("content-length");
    if (size && /^[0-9]+$/.test(size)) headers.set("Content-Length", size);
    return new Response(upstream.body, { status: 200, headers });
  } catch { return new NextResponse("APK temporarily unavailable.", { status: 503 }); }
}
