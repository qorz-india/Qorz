import type { Metadata } from "next";
import "./globals.css";

export const metadata: Metadata = {
  metadataBase: new URL("https://www.qorz.in"),
  title: { default: "QORZ Technologies | Mobility, Connected", template: "%s | QORZ Technologies" },
  description: "QORZ Technologies builds connected mobility experiences that bring customers, professional drivers and services together.",
  applicationName: "QORZ Technologies",
  alternates: { canonical: "https://www.qorz.in" },
  openGraph: {
    title: "QORZ Technologies",
    description: "Mobility, connected.",
    url: "https://www.qorz.in",
    siteName: "QORZ Technologies",
    type: "website"
  },
  robots: { index: true, follow: true }
};

export default function RootLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  return <html lang="en"><body>{children}</body></html>;
}
