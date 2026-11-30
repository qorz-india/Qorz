import type { Metadata } from "next";

export const metadata: Metadata = {
  applicationName: "YREL Hero",
  title: "YREL Hero",
  manifest: "/admin/manifest.webmanifest",
  appleWebApp: { capable: true, title: "YREL Hero", statusBarStyle: "default" },
  icons: { icon: "/yrel-admin-icon.png", apple: "/yrel-admin-icon.png" }
};

export default function HeroLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  return children;
}
