import Link from "next/link";

const sectionStyle = { marginTop: 22, lineHeight: 1.7, color: "#514238" } as const;

export default function PrivacyPolicyPage() {
  return (
    <main style={{ minHeight: "100vh", background: "#fffaf5", padding: "28px 16px", color: "#34251e" }}>
      <article style={{ maxWidth: 820, margin: "0 auto", background: "#fff", border: "1px solid #f0e3d9", borderRadius: 18, padding: "26px 22px" }}>
        <Link href="/policies" style={{ color: "#c95732", textDecoration: "none", fontWeight: 700 }}>← Policies & Help</Link>
        <p style={{ color: "#d46a3b", fontWeight: 800, letterSpacing: 2, fontSize: 12, marginTop: 28 }}>QORZ TECHNOLOGIES</p>
        <h1 style={{ fontSize: 34, margin: "8px 0" }}>Privacy Policy</h1>
        <p style={{ color: "#78665b", lineHeight: 1.6 }}>This is a basic privacy notice for the QORZ testing platform. It will be reviewed and updated before public launch.</p>

        <section style={sectionStyle}>
          <h2>1. Information we may collect</h2>
          <p>When you use QORZ, we may collect information you provide, such as your name, phone number, email address, account details, booking information and messages sent to customer support. If you use location-based booking features, we may process pickup, drop-off and device location information that you choose to provide or permit.</p>
        </section>

        <section style={sectionStyle}>
          <h2>2. How we use information</h2>
          <p>We use information to create and manage accounts, process and coordinate bookings, connect customers with service partners, provide trip-related updates, respond to support requests, maintain platform safety and improve our services.</p>
        </section>

        <section style={sectionStyle}>
          <h2>3. Sharing of information</h2>
          <p>Information needed to fulfil a booking may be shared with the relevant driver or service partner. We may also use service providers who help operate, secure and maintain the platform. We do not offer personal information for sale.</p>
        </section>

        <section style={sectionStyle}>
          <h2>4. Location information</h2>
          <p>Location access is used for features such as selecting pickup or drop-off points and supporting trip coordination. You can manage your device location permissions through your device settings. Some features may not work as intended if location access is unavailable.</p>
        </section>

        <section style={sectionStyle}>
          <h2>5. Security and retention</h2>
          <p>We use reasonable measures intended to protect information. Information may be retained for as long as needed to provide the service, maintain business records, resolve disputes, meet applicable obligations or protect the platform. No online system can be guaranteed to be completely secure.</p>
        </section>

        <section style={sectionStyle}>
          <h2>6. Your choices and requests</h2>
          <p>You may contact us to request access to, correction of, or deletion of personal information, subject to applicable requirements and records we may need to retain. You can also manage device permissions through your device settings.</p>
        </section>

        <section style={sectionStyle}>
          <h2>7. Children</h2>
          <p>QORZ is not intended for use by children without appropriate parent or guardian involvement. Please contact us if you believe a child has provided personal information inappropriately.</p>
        </section>

        <section style={sectionStyle}>
          <h2>8. Changes to this notice</h2>
          <p>We may update this notice as the platform and its features develop. The final policy, including any additional disclosures required for public launch, will be published after review.</p>
        </section>

        <section style={{ ...sectionStyle, background: "#fff0e4", borderRadius: 14, padding: 18 }}>
          <h2>9. Contact and grievances</h2>
          <p><strong>QORZ TECHNOLOGIES</strong><br />SVB Towers, 80ft Road, Indiranagar, Bengaluru – 560038</p>
          <p>Customer support (24/7): <a href="mailto:support@qorz.in">support@qorz.in</a> · <a href="tel:+918147004744">8147004744</a></p>
          <p>Grievance Officer: Samrat<br /><a href="mailto:samrat@qorz.in">samrat@qorz.in</a> · <a href="tel:+919742809306">9742809306</a></p>
        </section>

        <p style={{ marginTop: 26, fontSize: 13, color: "#88776d" }}>This basic notice is provisional and is not the final launch policy.</p>
      </article>
    </main>
  );
}
