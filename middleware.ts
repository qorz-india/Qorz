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

  // APK downloads stay on their dedicated host and bypass the retired web UI.
  if ((host === "hero.qorz.in" || host === "customer.qorz.in") && pathname === "/download-apk") {
    return NextResponse.next();
  }
  if (host === "hero.qorz.in" && pathname === "/") {
    const url = request.nextUrl.clone();
    url.pathname = "/hero-download";
    return NextResponse.rewrite(url);
  }
  if (host === "hero.qorz.in" && pathname === "/hero-download") return NextResponse.next();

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

  // Keep the Admin app on its dedicated hostname.
  if (host === "admin.qorz.in" && pathname === "/") {
    const url = request.nextUrl.clone();
    url.pathname = "/admin";
    return NextResponse.rewrite(url);
  }

  // The Customer app continues to serve customer.qorz.in without changes.
  return NextResponse.next();
}

export const config = {
  matcher: ["/:path*"]
};
