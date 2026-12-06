import type { Metadata } from "next";

export const metadata: Metadata = {
  applicationName: "QORZ Admin",
  title: "QORZ Admin",
  manifest: "/admin/manifest.webmanifest",
  appleWebApp: { capable: true, title: "QORZ Admin", statusBarStyle: "default" },
  icons: { icon: "/icon.svg", apple: "/icon.svg" }
};

export default function AdminLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  return children;
}
