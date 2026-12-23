import "./globals.css";
import type { Metadata } from "next";

export const metadata: Metadata = {
  title: "QORZ Technologies | We Build Digital Platforms",
  description: "QORZ Technologies builds powerful, practical software platforms.",
};

export default function RootLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  return (
    <html lang="en">
      <body>{children}</body>
    </html>
  );
}
