import type { Metadata } from "next";
import Link from "next/link";
import "./company.css";

export const metadata: Metadata = {
  title: "QORZ Technologies | Custom Software & Platform Development",
  description: "QORZ Technologies designs and builds custom software and digital platforms for businesses across industries. QORZ is one of our platforms.",
  alternates: { canonical: "https://qorz.in" },
  openGraph: {
    title: "QORZ Technologies | Software Platforms for Business",
    description: "We turn business needs into thoughtfully designed software platforms.",
    url: "https://qorz.in",
    siteName: "QORZ Technologies",
    type: "website"
  }
};

const pillars = [
  { number: "01", title: "Custom software", copy: "Purpose-built software shaped around the needs, workflows and goals of each business." },
  { number: "02", title: "Digital platforms", copy: "Connected web and mobile platforms that bring customers, teams and services together." },
  { number: "03", title: "Business systems", copy: "Integrated tools for operations, administration, communication and day-to-day management." }
];

export default function CompanyPage() {
  return (
    <main className="company-site">
      <header className="company-nav">
        <Link className="company-brand" href="/" aria-label="QORZ Technologies home">
          <img src="/qorz_main_logo.png" alt="QORZ Technologies" />
          <span><b>QORZ TECHNOLOGIES</b><small>Software. Built for business.</small></span>
        </Link>
        <nav aria-label="Main navigation">
          <a href="#services">What we build</a>
          <a href="#company">Company</a>
          <a href="#products">Our platform</a>
        </nav>
        <Link className="company-nav-cta" href="#contact">Talk to us <span>↗</span></Link>
      </header>

      <section className="company-hero">
        <div className="company-hero-copy">
          <div className="company-eyebrow"><i /> QORZ TECHNOLOGIES</div>
          <h1>We turn ideas into<br /><em>powerful software platforms.</em></h1>
          <p>We design and develop custom software platforms that help businesses work smarter, serve people better and grow with technology — across industries and business types.</p>
          <div className="company-hero-actions">
            <a className="company-button company-button-primary" href="#services">Explore our services <span>↓</span></a>
            <a className="company-button company-button-quiet" href="#products">See what we’ve built <span>↘</span></a>
          </div>
          <div className="company-proof"><span className="proof-dot" /> Software solutions shaped around your business</div>
        </div>
        <div className="company-visual" aria-label="Abstract 3D illustration representing connected software platforms">
          <div className="visual-orbit orbit-one" />
          <div className="visual-orbit orbit-two" />
          <div className="visual-glow" />
          <div className="visual-disc disc-back" />
          <div className="visual-disc disc-front" />
          <div className="visual-core"><img src="/qorz_main_logo.png" alt="QORZ" /></div>
          <div className="float-card float-card-top"><span className="float-icon">↗</span><span><b>One platform</b><small>Built around your business</small></span></div>
          <div className="float-card float-card-bottom"><span className="float-pulse" /><span><b>Technology that works</b><small>Connected. Practical. Scalable.</small></span></div>
          <div className="visual-spark spark-one" /><div className="visual-spark spark-two" />
        </div>
        <div className="company-hero-foot"><span>01 / SOFTWARE FOR WHAT’S NEXT</span><span>SCROLL TO EXPLORE ↓</span></div>
      </section>

      <section className="company-platform" id="services">
        <div className="section-heading">
          <span className="company-eyebrow">WHAT WE DO</span>
          <h2>Software platforms for<br /><em>every kind of business.</em></h2>
          <p>We create technology around the way a business works — not the other way around.</p>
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
        <div><span className="company-eyebrow">ABOUT QORZ TECHNOLOGIES</span><h2>Your business vision.<br /><em>Our technology.</em></h2></div>
        <p>QORZ Technologies is a software company focused on creating complete digital platforms for businesses. From understanding a business workflow to designing and building its software, our work is to make useful technology that fits real operational needs. We are not limited to one industry — each platform starts with the business it is built to serve.</p>
      </section>

      <section className="company-download" id="products">
        <div className="download-orb" />
        <div className="download-copy"><span className="company-eyebrow">A PLATFORM BY QORZ TECHNOLOGIES</span><h2>Meet QORZ.<br /><em>One of our products.</em></h2><p>QORZ is a platform developed by QORZ Technologies. It is one example of how we bring customer, service and business operations together through software.</p></div>
        <Link className="company-button company-button-light" href="https://customer.qorz.in">Explore the QORZ platform <span>↗</span></Link>
      </section>

      <footer className="company-footer" id="contact">
        <div className="company-footer-brand"><img src="/qorz_main_logo.png" alt="QORZ Technologies" /><span><b>QORZ TECHNOLOGIES</b><small>Software. Built for business.</small></span></div>
        <span>© {new Date().getFullYear()} QORZ Technologies. All rights reserved.</span>
        <a href="mailto:hello@qorz.in">Contact us <span>↗</span></a>
      </footer>
    </main>
  );
}
