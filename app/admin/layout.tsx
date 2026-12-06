import type { Metadata } from "next";

export const metadata: Metadata = {
  applicationName: "QORZ Admin",
  title: "QORZ Admin",
  manifest: "/admin/manifest.webmanifest",
  appleWebApp: { capable: true, title: "QORZ Admin", statusBarStyle: "default" },
  icons: { icon: "/qorz-logo.svg", apple: "/qorz-logo.svg" }
};

export default function AdminLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  return children;
}
