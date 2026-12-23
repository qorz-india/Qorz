import { Metadata } from "next";
import "./company.css";

export const metadata: Metadata = {
  title: "QORZ Technologies | We Build Digital Platforms",
  description: "QORZ Technologies is a software company building digital platforms, customer apps, partner apps and admin panels for businesses. QORZ Mobility is our first product.",
  alternates: { canonical: "https://qorz.in" },
  openGraph: {
    title: "QORZ Technologies — We Build Digital Platforms",
    description: "Digital platforms, apps and business software built around the way you work.",
    url: "https://qorz.in",
    siteName: "QORZ Technologies",
    type: "website"
  }
};

export default function CompanyLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  return <>{children}</>;
}
