import type { Metadata } from "next";

export const metadata: Metadata = {
  applicationName: "YREL Partner",
  title: "YREL Partner",
  manifest: "/partner/manifest.webmanifest",
  appleWebApp: { capable: true, title: "YREL Partner", statusBarStyle: "default" },
  icons: { icon: "/yrel-partner-icon.png", apple: "/yrel-partner-icon.png" }
};

export default function PartnerLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  return children;
}
