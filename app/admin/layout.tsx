import type { Metadata } from "next";

export const metadata: Metadata = {
  applicationName: "QORZ Hero",
  title: "QORZ Hero",
  manifest: "/admin/manifest.webmanifest",
  appleWebApp: { capable: true, title: "QORZ Hero", statusBarStyle: "default" },
  icons: { icon: "/yrel-hero-app-icon.png", apple: "/yrel-hero-app-icon.png" }
};

export default function HeroLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  return children;
}
