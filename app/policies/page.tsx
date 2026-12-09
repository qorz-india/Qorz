import Link from "next/link";

const links = [
  ["/privacy-policy", "Privacy Policy", "How QORZ handles customer information and location data."],
  ["/cancellation-policy", "Cancellation Policy", "Cancellation timing, applicable fees and booking-specific terms."],
  ["/terms-and-conditions", "Terms & Conditions", "Rules for using QORZ customer services."],
] as const;

export default function PoliciesIndex() {
  return (
    <main style={{ minHeight: "100vh", background: "#fffaf5", padding: "28px 16px", color: "#34251e" }}>
      <div style={{ maxWidth: 760, margin: "0 auto" }}>
        <Link href="/" style={{ color: "#c95732", textDecoration: "none", fontWeight: 700 }}>← Back to QORZ</Link>
        <p style={{ color: "#d46a3b", fontWeight: 800, letterSpacing: 2, fontSize: 12, marginTop: 32 }}>QORZ CUSTOMER INFORMATION</p>
        <h1 style={{ fontSize: 38, margin: "8px 0" }}>Policies & Help</h1>
        <p style={{ color: "#78665b" }}>QORZ TECHNOLOGIES</p>

        {links.map(([href, title, desc]) => (
          <Link key={href} href={href} style={{ display: "block", padding: 20, marginTop: 14, background: "#fff", border: "1px solid #f0e3d9", borderRadius: 18, color: "#34251e", textDecoration: "none" }}>
            <b style={{ color: "#bd512f", fontSize: 18 }}>{title}</b>
            <p style={{ margin: "7px 0 0", color: "#78665b", lineHeight: 1.5 }}>{desc}</p>
          </Link>
        ))}

        <section aria-labelledby="company-details" style={{ background: "#fff", border: "1px solid #f0e3d9", borderRadius: 18, padding: 20, marginTop: 20 }}>
          <h2 id="company-details" style={{ color: "#bd512f", fontSize: 20, margin: "0 0 12px" }}>Company Details</h2>
          <p style={{ margin: "6px 0", lineHeight: 1.6 }}><strong>QORZ TECHNOLOGIES</strong></p>
          <p style={{ margin: "6px 0", lineHeight: 1.6 }}>SVB Towers, 80ft Road, Indiranagar, Bengaluru – 560038</p>
          <p style={{ margin: "6px 0", lineHeight: 1.6 }}>CIN / LLPIN: Registration pending</p>
          <p style={{ margin: "6px 0", lineHeight: 1.6 }}>GSTIN: Registration pending</p>
        </section>

        <section aria-labelledby="customer-support" style={{ background: "#fff", border: "1px solid #f0e3d9", borderRadius: 18, padding: 20, marginTop: 14 }}>
          <h2 id="customer-support" style={{ color: "#bd512f", fontSize: 20, margin: "0 0 12px" }}>Customer Support — 24/7</h2>
          <p style={{ margin: "6px 0" }}>Phone: <a href="tel:+918147004744" style={{ color: "#bd512f" }}>8147004744</a></p>
          <p style={{ margin: "6px 0" }}>Email: <a href="mailto:support@qorz.in" style={{ color: "#bd512f" }}>support@qorz.in</a></p>
          <p style={{ margin: "6px 0" }}>Alternate email: <a href="mailto:qorz.india@gmail.com" style={{ color: "#bd512f" }}>qorz.india@gmail.com</a></p>
        </section>

        <section aria-labelledby="grievance-officer" style={{ background: "#fff0e4", borderRadius: 18, padding: 20, marginTop: 14 }}>
          <h2 id="grievance-officer" style={{ color: "#bd512f", fontSize: 20, margin: "0 0 12px" }}>Grievance Officer</h2>
          <p style={{ margin: "6px 0" }}>Name: Samrat</p>
          <p style={{ margin: "6px 0" }}>Email: <a href="mailto:samrat@qorz.in" style={{ color: "#bd512f" }}>samrat@qorz.in</a></p>
          <p style={{ margin: "6px 0" }}>Phone: <a href="tel:+919742809306" style={{ color: "#bd512f" }}>9742809306</a></p>
          <p style={{ margin: "10px 0 0", lineHeight: 1.6 }}>For grievances or escalation, contact the Grievance Officer directly using the details above.</p>
        </section>
      </div>
    </main>
  );
}
