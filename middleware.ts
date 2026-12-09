import { NextRequest, NextResponse } from "next/server";

export function middleware(request: NextRequest) {
  const host = (request.headers.get("host") || "").split(":")[0].toLowerCase();

  // Serve each QORZ app from its own production hostname.
  if (host === "hero.qorz.in") {
    const url = request.nextUrl.clone();
    url.pathname = "/partner";
    return NextResponse.rewrite(url);
  }

  if (host === "admin.qorz.in") {
    const url = request.nextUrl.clone();
    url.pathname = "/admin";
    return NextResponse.rewrite(url);
  }

  // Keep the apex domain on the Customer app.
  return NextResponse.next();
}

export const config = {
  matcher: ["/"],
};
