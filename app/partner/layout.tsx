import type { Metadata } from "next";

export const metadata: Metadata = {
  applicationName: "YREL Partner",
  title: "YREL Partner",
  manifest: "/partner/manifest.webmanifest",
  appleWebApp: { capable: true, title: "YREL Partner", statusBarStyle: "default" },
  icons: { icon: "/YREL_Partner_App_Icon_New.png", apple: "/YREL_Partner_App_Icon_New.png" }
};

export default function PartnerLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  return children;
}
