import { NextRequest, NextResponse } from "next/server";

export function middleware(request: NextRequest) {
  const host = (request.headers.get("host") || "").split(":")[0].toLowerCase();
  const pathname = request.nextUrl.pathname;

  // The standalone Kotlin/Jetpack QORZ Hero app is the supported Partner client.
  // Retire the public Hero web UI, but keep every native Partner API available.
  // The native app also uses the shared phone lookup endpoint before requesting OTP.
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
  if (host === "admin.qorz.in") {
    const url = request.nextUrl.clone();
    url.pathname = "/admin";
    return NextResponse.rewrite(url);
  }

  // Keep the apex domain on the Customer app.
  return NextResponse.next();
}

export const config = {
  matcher: ["/:path*"]
};
