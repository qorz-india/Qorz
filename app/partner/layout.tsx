import type { Metadata } from "next";

export const metadata: Metadata = {
  applicationName: "QORZ Partner",
  title: "QORZ Partner",
  manifest: "/partner/manifest.webmanifest",
  appleWebApp: { capable: true, title: "QORZ Partner", statusBarStyle: "default" },
  icons: { icon: "/yrel-partner-app-icon.png", apple: "/yrel-partner-app-icon.png" }
};

export default function PartnerLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  return children;
}
