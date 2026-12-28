import { NextRequest, NextResponse } from "next/server";

export function middleware(request: NextRequest) {
  const host = (request.headers.get("host") || "").split(":")[0].toLowerCase();
  const pathname = request.nextUrl.pathname;

  // The corporate homepage is served only on the apex/www hostnames.
  // Dedicated Customer, Hero and Admin hostnames keep their existing routing.
  if ((host === "qorz.in" || host === "www.qorz.in") && pathname === "/") {
    const url = request.nextUrl.clone();
    url.pathname = "/company";
    return NextResponse.rewrite(url);
  }

  // Public Customer and Hero hosts are APK-only. Keep native API calls available.
  const appDownloadHost = host === "hero.qorz.in" || host === "customer.qorz.in";
  if (appDownloadHost) {
    if (pathname === "/download-apk" || pathname.startsWith("/api/")) {
      return NextResponse.next();
    }
    // Rewrite rather than redirect so the visible URL never changes to a login page.
    const url = request.nextUrl.clone();
    url.pathname = "/download-apk";
    url.search = "";
    return NextResponse.rewrite(url);
  }

  // Keep the Admin app on its dedicated hostname.
  if (host === "admin.qorz.in" && pathname === "/") {
    const url = request.nextUrl.clone();
    url.pathname = "/admin";
    return NextResponse.rewrite(url);
  }

  // Other hosts retain their existing routing.
  return NextResponse.next();
}

export const config = {
  matcher: ["/:path*"]
};
