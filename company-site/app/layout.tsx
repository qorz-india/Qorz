import "./globals.css";

export const metadata = {
  title: "QORZ Technologies | We Build Digital Platforms",
  description:
    "QORZ Technologies builds software platforms, customer apps, partner apps and admin panels for businesses.",
  icons: {
    icon: "/qorz_main_logo.png",
  },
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
