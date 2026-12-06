import Link from "next/link";

const links = [
  ["/privacy-policy", "Privacy Policy", "How QORZ handles account, booking and location information."],
  ["/cancellation-policy", "Cancellation Policy", "Cancellation rules and charges currently shown in the app."],
  ["/terms-and-conditions", "Terms & Conditions", "Rules for using QORZ customer booking services."],
] as const;

export default function PoliciesIndex() {
  return <main style={{ minHeight: "100vh", background: "#fff8f0", padding: "28px 16px", color: "#241b16" }}>
    <div style={{ maxWidth: 760, margin: "0 auto" }}>
      <Link href="/" style={{ color: "#d65b16", textDecoration: "none", fontWeight: 700 }}>← Back to QORZ</Link>
      <p style={{ color: "#d65b16", fontWeight: 800, letterSpacing: 2, fontSize: 12, marginTop: 32 }}>QORZ CUSTOMER INFORMATION</p>
      <h1 style={{ fontSize: 38, margin: "8px 0" }}>Policies & Help</h1>
      <p style={{ color: "#75665d", lineHeight: 1.6 }}>Review the current QORZ customer policies below. These pages are drafts and require the owner's legal and support details before public launch.</p>
      {links.map(([href, title, description]) => <Link key={href} href={href} style={{ display: "block", padding: 20, marginTop: 14, background: "#fff", border: "1px solid #f0e3d9", borderRadius: 18, color: "#241b16", textDecoration: "none" }}>
        <b style={{ color: "#bd512f", fontSize: 18 }}>{title}</b>
        <p style={{ margin: "7px 0 0", color: "#75665d", lineHeight: 1.5 }}>{description}</p>
      </Link>)}
      <p style={{ background: "#fff2e5", border: "1px solid #f5d7be", borderRadius: 14, padding: 16, marginTop: 20, color: "#79421e", lineHeight: 1.6, fontSize: 13 }}>
        Before public launch, add QORZ's registered legal entity, registered address, official support contact, grievance officer and final refund/cancellation terms. These values have not been provided and are not guessed here.
      </p>
    </div>
  </main>;
}
