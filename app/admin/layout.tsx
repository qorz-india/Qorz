import type { Metadata } from "next";

export const metadata: Metadata = {
  applicationName: "QORZ Admin",
  title: "QORZ Admin",
  manifest: "/admin/manifest.webmanifest",
  appleWebApp: { capable: true, title: "QORZ Admin", statusBarStyle: "default" },
  icons: { icon: "/qorz-app-icon.svg", apple: "/qorz-app-icon.svg" }
};

export default function HeroLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  return children;
}
