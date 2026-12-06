import type { Metadata } from "next";

export const metadata: Metadata = {
  applicationName: "QORZ Partner",
  title: "QORZ Partner",
  manifest: "/partner/manifest.webmanifest",
  appleWebApp: { capable: true, title: "QORZ Partner", statusBarStyle: "default" },
  icons: { icon: "/qorz-partner-app-icon.svg", apple: "/qorz-partner-app-icon.svg" }
};

export default function PartnerLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  return children;
}
