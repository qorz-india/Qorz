import type { Metadata } from "next";

export const metadata: Metadata = {
  title: "YREL Partner App",
  description: "YREL Cab Driver and Spare Driver Partner App.",
  applicationName: "YREL Partner",
  manifest: "/partner/manifest.webmanifest",
  icons: {
    icon: [{ url: "/partner-icon.svg", type: "image/svg+xml" }],
    shortcut: ["/partner-icon.svg"],
    apple: [{ url: "/partner-icon.svg", type: "image/svg+xml" }],
  },
  appleWebApp: {
    capable: true,
    title: "YREL Partner",
    statusBarStyle: "default",
  },
};
export default function PartnerLayout({ children }: { children: React.ReactNode }) {
  return children;
}
