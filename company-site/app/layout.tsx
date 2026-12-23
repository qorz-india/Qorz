import type { Metadata } from "next";
import "./globals.css";

export const metadata: Metadata = {
  metadataBase: new URL("https://qorz.in"),
  title: {
    default: "QORZ Technologies | We Build Digital Platforms",
    template: "%s | QORZ Technologies"
  },
  description: "QORZ Technologies is a software company building digital platforms, customer apps, partner apps and admin panels for businesses. QORZ Mobility is our first product.",
  applicationName: "QORZ Technologies",
  alternates: { canonical: "https://qorz.in" },
  openGraph: {
    title: "QORZ Technologies — We Build Digital Platforms",
    description: "Digital platforms, apps and business software built around the way you work.",
    url: "https://qorz.in",
    siteName: "QORZ Technologies",
    type: "website"
  },
  robots: { index: true, follow: true }
};

export default function RootLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  return <html lang="en"><body>{children}</body></html>;
}
