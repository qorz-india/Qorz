import type { Metadata, Viewport } from "next";
import "./global.css";

export const metadata: Metadata = {
  metadataBase: new URL("https://qorz.in"),
  title: {
    default: "QORZ Customer — Your City. Your Fun. Just Qorz it.",
    template: "%s | QORZ Customer"
  },
  description: "Book city rides, outstation journeys, professional drivers and cab rentals with QORZ.",
  applicationName: "QORZ Customer",
  manifest: "/manifest.json",
  appleWebApp: {
    capable: true,
    title: "QORZ Customer",
    statusBarStyle: "default"
  },
  formatDetection: {
    telephone: false
  },
  icons: {
    icon: [{ url: "/qorz_customer_icon_.png", type: "image/png", sizes: "512x512" }],
    shortcut: ["/qorz_customer_icon_.png"],
    apple: [{ url: "/qorz_customer_icon_.png", type: "image/png", sizes: "512x512" }]
  },
  openGraph: {
    title: "QORZ Customer — Your City. Your Ride. Your Time.",
    description: "Every journey, thoughtfully connected.",
    url: "https://qorz.in",
    siteName: "QORZ Customer",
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
