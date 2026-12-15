"import type { Metadata } from "next";
import Link from "next/link";
import "./company.css";

export const metadata: Metadata = {
  title: "Course Technologies | Building connected mobility",
  description: "Course Technologies builds connected mobility experiences through QORZ — one platform for customers, Heroes and operations.",
  alternates: { canonical: "https://qorz.in" },
  openGraph: {
    title: "Course Technologies | QORZ",
    description: "Connected mobility, thoughtfully built.",
    url: "https://qorz.in",
    siteName: "Course Technologies",
    type: "website"
  }
};

const pillars = [
  { number: "01", title: "Customer journeys", copy: "A clear, convenient way to discover services and manage every ride." },
  { number: "02", title: "Hero network", copy: "A connected experience for the people who make every journey happen." },
  { number: "03", title: "Unified operations", copy: "One operational view to support bookings, service quality and people." }
];

export default function CompanyPage() {
  return (
    <main className="company-site">
      <header className="company-nav">
        <Link className="company-brand" href="/" aria-label="Course Technologies home">
          <img src="/qorz_main_logo.png" alt="QORZ" />
          <span><b>COURSE TECHNOLOGIES</b><small>Mobility, connected.</small></span>
        </Link>
        <nav aria-label="Main navigation">
          <a href="#platform">Platform</a>
          <a href="#company">Company</a>
          <a href="#download">Get the app</a>
        </nav>
        <Link className="company-nav-cta" href="https://customer.qorz.in">Open QORZ <span>↗</span></Link>
      </header>

      <section className="company-hero">
        <div className="company-hero-copy">
          <div className="company-eyebrow"><i /> COURSE TECHNOLOGIES · INDIA</div>
          <h1>Moving people.<br /><em>Connecting possibilities.</em></h1>
          <p>We build thoughtful mobility experiences that bring customers, Heroes and operations together through one connected platform.</p>
          <div className="company-hero-actions">
            <Link className="company-button company-button-primary" href="https://customer.qorz.in">Explore the QORZ app <span>↗</span></Link>
            <a className="company-button company-button-quiet" href="#platform">Discover our platform <span>↓</span></a>
          </div>
          <div className="company-proof"><span className="proof-dot" /> One connected mobility ecosystem <b>·</b> Built around people</div>
        </div>
        <div className="company-visual" aria-label="Abstract 3D illustration representing connected mobility">
          <div className="visual-orbit orbit-one" />
          <div className="visual-orbit orbit-two" />
          <div className="visual-glow" />
          <div className="visual-disc disc-back" />
          <div className="visual-disc disc-front" />
          <div className="visual-core"><img src="/qorz_main_logo.png" alt="QORZ" /></div>
          <div className="float-card float-card-top"><span className="float-icon">↗</span><span><b>One platform</b><small>Connected experiences</small></span></div>
          <div className="float-card float-card-bottom"><span className="float-pulse" /><span><b>People first</b><small>Every journey matters</small></span></div>
          <div className="visual-spark spark-one" /><div className="visual-spark spark-two" />
        </div>
        <div className="company-hero-foot"><span>01 / A CONNECTED FUTURE</span><span>SCROLL TO EXPLORE ↓</span></div>
      </section>

      <section className="company-platform" id="platform">
        <div className="section-heading">
          <span className="company-eyebrow">THE QORZ ECOSYSTEM</span>
          <h2>Three experiences.<br /><em>One connected platform.</em></h2>
          <p>Each experience has a clear purpose, while sharing the same operational foundation.</p>
        </div>
        <div className="pillar-grid">
          {pillars.map((pillar) => <article className="pillar-card" key={pillar.number}>
            <span className="pillar-number">{pillar.number}</span>
            <div className="pillar-mark">{pillar.number === "01" ? "◉" : pillar.number === "02" ? "⌁" : "✳"}</div>
            <h3>{pillar.title}</h3><p>{pillar.copy}</p>
          </article>)}
        </div>
      </section>

      <section className="company-about" id="company">
        <div><span className="company-eyebrow">ABOUT COURSE TECHNOLOGIES</span><h2>Technology should make<br /><em>everyday movement simpler.</em></h2></div>
        <p>Course Technologies is building practical digital products for connected mobility. QORZ is our mobility platform, designed to make the experience clearer for customers and more connected for the Heroes and teams behind every trip.</p>
      </section>

      <section className="company-download" id="download">
        <div className="download-orb" />
        <div className="download-copy"><span className="company-eyebrow">TAKE QORZ WITH YOU</span><h2>Your next journey<br /><em>starts in the app.</em></h2><p>Open the QORZ Customer App to explore services and install it on your device when available.</p></div>
        <Link className="company-button company-button-light" href="https://customer.qorz.in">Open / install Customer App <span>↗</span></Link>
      </section>

      <footer className="company-footer">
        <div className="company-footer-brand"><img src="/qorz_main_logo.png" alt="QORZ" /><span><b>COURSE TECHNOLOGIES</b><small>Building connected mobility.</small></span></div>
        <span>© {new Date().getFullYear()} Course Technologies. All rights reserved.</span>
        <a href="mailto:hello@qorz.in">Contact <span>↗</span></a>
      </footer>
    </main>
  );
}
