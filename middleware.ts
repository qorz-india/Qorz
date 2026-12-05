import { NextRequest, NextResponse } from "next/server";

export function middleware(request: NextRequest) {
  const host = (request.headers.get("host") || "").split(":")[0].toLowerCase();

  // The Customer and Partner apps share this repository. On the QORZ Partner
  // hostname, serve the Partner dashboard at the domain root.
  if (host === "partner.qorz.in" || host.endsWith(".qorz-partner.vercel.app")) {
    const url = request.nextUrl.clone();
    url.pathname = "/partner";
    return NextResponse.rewrite(url);
  }

  return NextResponse.next();
}

export const config = {
  matcher: ["/"],
};
