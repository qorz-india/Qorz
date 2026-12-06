import type { Metadata } from "next";

export const metadata: Metadata = {
  applicationName: "QORZ Hero",
  title: "QORZ Hero",
  manifest: "/partner/manifest.webmanifest",
  appleWebApp: { capable: true, title: "QORZ Hero", statusBarStyle: "default" },
  icons: { icon: "/qorz_hero_icon.png", apple: "/qorz_hero_icon.png" }
};

export default function PartnerLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  return children;
}
