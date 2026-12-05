import type { Metadata, Viewport } from "next";
import "./global.css";

export const metadata: Metadata = {
  metadataBase: new URL("https://aveeswa.in"),
  title: {
    default: "QORZ — Your Ride, Your Fun",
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
    icon: [{ url: "/yrel-web-favicon.jpg", type: "image/jpeg", sizes: "512x512" }],
    shortcut: ["/yrel-web-favicon.jpg"],
    apple: [{ url: "/yrel-web-favicon.jpg", type: "image/jpeg", sizes: "512x512" }]
  },
  openGraph: {
    title: "QORZ — Your Ride, Your Fun",
    description: "Every journey, thoughtfully connected.",
    url: "https://aveeswa.in",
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
