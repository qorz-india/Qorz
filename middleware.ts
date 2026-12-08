import { NextRequest, NextResponse } from "next/server";

export function middleware(request: NextRequest) {
  const host = (request.headers.get("host") || "").split(":")[0].toLowerCase();

  // Admin has its own production hostname but shares this Next.js deployment.
  // Rewrite only the domain root so admin.qorz.in opens the Admin app, not Customer.
  if (host === "admin.qorz.in") {
    const url = request.nextUrl.clone();
    url.pathname = "/admin";
    return NextResponse.rewrite(url);
  }

  // The Customer and Partner apps share this repository. On the Partner
  // production hostname, serve the Partner dashboard at the domain root.
  if (host === "partner.aveeswa.in" || host.endsWith(".yrel-partner.vercel.app")) {
    const url = request.nextUrl.clone();
    url.pathname = "/partner";
    return NextResponse.rewrite(url);
  }

  return NextResponse.next();
}

export const config = {
  matcher: ["/"],
};
