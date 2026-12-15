import { NextRequest, NextResponse } from "next/server";

export function middleware(request: NextRequest) {
  const host = (request.headers.get("host") || "").split(":")[0].toLowerCase();
  const pathname = request.nextUrl.pathname;

  // The standalone Kotlin/Jetpack QORZ Hero app is the supported Hero client.
  // Retire the public Hero web UI, but keep the native Hero APIs available.
  const nativeHeroApi =
    pathname === "/api/auth/phone-lookup" ||
    pathname.startsWith("/api/partner/");

  if (
    (host === "hero.qorz.in" && !nativeHeroApi) ||
    pathname === "/partner" ||
    pathname.startsWith("/partner/")
  ) {
    return new NextResponse(
      "QORZ Hero is available through the Native Android app. The Hero web app has been retired.",
      {
        status: 410,
        headers: {
          "Content-Type": "text/plain; charset=utf-8",
          "Cache-Control": "no-store"
        }
      }
    );
  }

  // Admin is hosted at admin.qorz.in. Rewrite only the hostname root.
  // Keep API requests and Next.js assets untouched so Admin actions continue to work.
  if (host === "admin.qorz.in" && pathname === "/") {
    const url = request.nextUrl.clone();
    url.pathname = "/admin";
    return NextResponse.rewrite(url);
  }

  // The company website owns the public apex and www domains.
  // Customer booking UI is served separately from customer.qorz.in at /.
  if (
    (host === "qorz.in" || host === "www.qorz.in") &&
    pathname === "/"
  ) {
    const url = request.nextUrl.clone();
    url.pathname = "/company";
    return NextResponse.rewrite(url);
  }

  // customer.qorz.in remains on the Customer app's existing root route.
  return NextResponse.next();
}

export const config = {
  matcher: ["/:path*"]
};
