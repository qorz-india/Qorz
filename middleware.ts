import { NextRequest, NextResponse } from "next/server";

export function middleware(request: NextRequest) {
  const host = (request.headers.get("host") || "").split(":")[0].toLowerCase();
  const pathname = request.nextUrl.pathname;

  // The standalone Kotlin/Jetpack QORZ Hero app is the supported Partner client.
  // Retire the public Hero web UI, but keep every native Partner API available.
  const nativePartnerApi =
    pathname === "/api/auth/phone-lookup" ||
    pathname.startsWith("/api/partner/");

  if (
    (host === "hero.qorz.in" && !nativePartnerApi) ||
    pathname === "/partner" ||
    pathname.startsWith("/partner/")
  ) {
    return new NextResponse(
      "QORZ Hero is now available through the Native Android app. The Hero web app has been retired.",
      {
        status: 410,
        headers: {
          "Content-Type": "text/plain; charset=utf-8",
          "Cache-Control": "no-store"
        }
      }
    );
  }

  // The Admin app is served from /admin on its dedicated hostname.
  // Rewrite only the hostname root. Rewriting every request would also rewrite
  // Next.js assets, the manifest, and /api/admin/* calls to the Admin page,
  // which breaks the dashboard and its data actions.
  if (host === "admin.qorz.in" && pathname === "/") {
    const url = request.nextUrl.clone();
    url.pathname = "/admin";
    return NextResponse.rewrite(url);
  }

  // Preserve all other paths on the Admin host, including /_next assets,
  // /admin routes, manifests, and API endpoints.
  return NextResponse.next();
}

export const config = {
  matcher: ["/:path*"]
};
