import type { Metadata, Viewport } from "next";
import "./global.css";

export const metadata: Metadata = {
  metadataBase: new URL("https://qorz.in"),
  title: {
    default: "QORZ — Your City. Your Ride. Your Time.",
    template: "%s | QORZ"
  },
  description: "Book city rides, outstation journeys, professional drivers and cab rentals with QORZ.",
  applicationName: "QORZ",
  manifest: "/manifest.json",
  appleWebApp: {
    capable: true,
    title: "QORZ",
    statusBarStyle: "default"
  },
  formatDetection: {
    telephone: false
  },
  icons: {
    icon: [{ url: "/qorz-mark.png", type: "image/png" }],
    shortcut: ["/qorz-mark.png"],
    apple: [{ url: "/qorz-mark.png", type: "image/png" }]
  },
  openGraph: {
    title: "QORZ — Your City. Your Ride. Your Time.",
    description: "Every journey, thoughtfully connected.",
    url: "https://qorz.in",
    siteName: "QORZ",
    type: "website"
  }
};

export const viewport: Viewport = {
  width: "device-width",
  initialScale: 1,
  maximumScale: 1,
  viewportFit: "cover",
  themeColor: "#FF6B00"
};

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="en">
      <body>{children}</body>
    </html>
  );
}
