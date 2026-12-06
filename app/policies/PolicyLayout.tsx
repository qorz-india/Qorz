import type { ReactNode } from "react";
import Link from "next/link";

export default function PolicyLayout({ title, summary, children }: { title: string; summary: string; children: ReactNode }) {
  return <main style={{ minHeight: "100vh", background: "#fff8f0", padding: "28px 16px", color: "#241b16" }}>
    <article style={{ maxWidth: 820, margin: "0 auto", background: "#fff", border: "1px solid #f1e3d7", borderRadius: 20, padding: "clamp(20px,4vw,36px)", boxShadow: "0 12px 36px rgba(90,55,30,.06)" }}>
      <Link href="/" style={{ color: "#d65b16", textDecoration: "none", fontWeight: 700 }}>← Back to QORZ</Link>
      <p style={{ color: "#d65b16", fontWeight: 800, letterSpacing: 2, fontSize: 11, marginTop: 30 }}>QORZ CUSTOMER POLICIES</p>
      <h1 style={{ fontSize: "clamp(30px,5vw,42px)", lineHeight: 1.1, margin: "8px 0" }}>{title}</h1>
      <p style={{ color: "#75665d", lineHeight: 1.6 }}>{summary}</p>
      <p style={{ background: "#fff2e5", border: "1px solid #f5d7be", borderRadius: 12, padding: 13, color: "#79421e", fontSize: 13, lineHeight: 1.55 }}>
        <b>Draft for owner review.</b> QORZ's registered legal entity, registered address, official support contact, grievance officer and final refund terms have not yet been supplied. These details must be completed and reviewed before public launch.
      </p>
      <div style={{ lineHeight: 1.75, color: "#44372f" }}>{children}</div>
      <hr style={{ border: 0, borderTop: "1px solid #eee1d8", margin: "28px 0 16px" }}/>
      <p style={{ color: "#8a7a70", fontSize: 12 }}>Last updated: 6 December 2026 · <Link href="/policies" style={{ color: "#d65b16" }}>All policies</Link></p>
    </article>
  </main>;
}
