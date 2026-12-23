"use client";

import Link from "next/link";
import {
  ArrowRight, ArrowUpRight, Download, Smartphone, CarFront, LayoutDashboard,
  PanelsTopLeft, Lightbulb, Code2, Rocket, Headset, Users, ShieldCheck,
  MapPinned, Building2, Route, CheckCircle2
} from "lucide-react";

const buildCards = [
  { number: "01", title: "Mobility Platforms", description: "Connected digital platforms that bring customers, service professionals and operations together.", icon: Route },
  { number: "02", title: "Customer Apps", description: "Simple, polished mobile experiences that help people discover and use your services.", icon: Smartphone },
  { number: "03", title: "Partner / Hero Apps", description: "Purpose-built apps that help your teams and service partners manage their work.", icon: Users },
  { number: "04", title: "Admin Panels", description: "Centralised control panels to manage activity, people, workflows and business operations.", icon: LayoutDashboard }
];

const steps = [
  { number: "01", title: "Idea", description: "Tell us your business idea and what you want your digital platform to do.", icon: Lightbulb },
  { number: "02", title: "We Build", description: "We create the apps, website and admin panel around your business workflow.", icon: Code2 },
  { number: "03", title: "Launch", description: "Launch your platform in your own business name and brand.", icon: Rocket },
  { number: "04", title: "We Support", description: "After launch, software support and updates are handled by our team.", icon: Headset }
];

const productParts = [
  { title: "QORZ Customer", description: "A clear, convenient experience for customers to book and manage journeys.", icon: Smartphone },
  { title: "QORZ Hero", description: "A dedicated app for drivers and service partners to receive and manage trips.", icon: CarFront },
  { title: "QORZ Operations", description: "A central operations panel for oversight, coordination and administration.", icon: PanelsTopLeft }
];

function Brand() {
  return (
    <Link href="/" className="brand" aria-label="QORZ Technologies home">
      <span className="brand-symbol">Q</span><span className="brand-word">OR<span>Z</span></span>
      <span className="brand-divider" /><span className="brand-caption">TECHNOLOGIES</span>
    </Link>
  );
}

export default function Home() {
  return (
    <main className="company-home">
      <header className="site-header">
        <Brand />
        <nav className="desktop-nav" aria-label="Main navigation">
          <a href="#what-we-build">What We Build</a>
          <a href="#how-it-works">How It Works</a>
          <a href="#first-product">Our First Product</a>
        </nav>
        <a className="header-cta" href="#contact">Contact Us <ArrowUpRight size={16} /></a>
      </header>

      <section className="hero company-hero" id="top">
        <div className="hero-glow glow-one" /><div className="hero-glow glow-two" />
        <div className="hero-inner">
          <div className="eyebrow"><span className="eyebrow-dot" /> QORZ TECHNOLOGIES</div>
          <p className="company-kicker">SOFTWARE · DIGITAL PLATFORMS · BUSINESS TECHNOLOGY</p>
          <h1>We Build Digital Platforms.<br /><span>You Run The Business.</span></h1>
          <p className="hero-copy">QORZ Technologies builds powerful, practical software platforms that help businesses turn ideas into connected digital experiences.</p>
          <div className="hero-actions">
            <a className="button button-dark" href="#first-product">Our First Product <ArrowRight size={17} /></a>
            <a className="text-link" href="#contact">Contact Us <ArrowUpRight size={16} /></a>
          </div>
          <div className="hero-note"><span className="note-line" /> Technology built around the way your business works.</div>
        </div>
        <div className="hero-art company-hero-art" aria-hidden="true">
          <div className="orbit orbit-a" /><div className="orbit orbit-b" />
          <div className="route route-one" /><div className="route route-two" />
          <div className="art-card card-top"><span className="card-kicker">YOUR IDEA · OUR TECHNOLOGY</span><strong>Business <i>+</i> Digital</strong><small>One connected platform</small></div>
          <div className="art-center"><div className="art-q">Q</div><span>QORZ</span></div>
          <div className="art-card card-bottom"><span className="pin-dot" /><div><strong>Built to move business forward.</strong><small>Digital platforms, made practical.</small></div></div>
          <div className="art-tag"><Building2 size={15} /> SOFTWARE TECHNOLOGY</div>
        </div>
        <div className="hero-footer"><span>01 / 06</span><span>QORZ TECHNOLOGIES</span><span>SCROLL TO EXPLORE ↓</span></div>
      </section>

      <section className="section-wrap build-section" id="what-we-build">
        <div className="section-label">01 — WHAT WE BUILD</div>
        <div className="section-heading">
          <div><h2>Technology for<br /><em>your kind of business.</em></h2></div>
          <p>We create complete digital platforms like our mobility app for other businesses too — shaped around your idea, your brand and the way you work.</p>
        </div>
        <div className="platform-grid build-grid">
          {buildCards.map((item) => { const Icon = item.icon; return (
            <article className="platform-card build-card" key={item.number}>
              <div className="platform-top"><span>{item.number}</span><Icon size={23} strokeWidth={1.6} /></div>
              <h3>{item.title}</h3><p>{item.description}</p>
            </article>
          ); })}
        </div>
      </section>

      <section className="platform-section process-section" id="how-it-works">
        <div className="section-wrap">
          <div className="section-label">02 — HOW IT WORKS</div>
          <div className="section-heading">
            <div><h2>From your idea<br /><em>to your own platform.</em></h2></div>
            <p>A clear process from the first conversation through launch and ongoing software support.</p>
          </div>
          <div className="process-grid">
            {steps.map((item) => { const Icon = item.icon; return (
              <article className="process-card" key={item.number}>
                <div className="process-card-top"><span>{item.number}</span><Icon size={24} strokeWidth={1.6} /></div>
                <h3>{item.title}</h3><p>{item.description}</p>
              </article>
            ); })}
          </div>
        </div>
      </section>

      <section className="product-section" id="first-product">
        <div className="product-glow product-glow-one" /><div className="product-glow product-glow-two" />
        <div className="product-wrap">
          <div className="section-label">03 — OUR FIRST PRODUCT</div>
          <div className="product-heading">
            <div><span className="product-overline">INTRODUCING</span><h2>QORZ <em>Mobility</em></h2><h3>Driver &amp; Cab Booking Platform</h3></div>
            <p>Our first product brings the complete mobility journey into one connected platform. Customer books, Hero accepts, Admin controls everything.</p>
          </div>
          <div className="product-flow" aria-label="QORZ Mobility workflow">
            <div className="flow-node"><Smartphone size={19} /><span>Customer books</span></div>
            <ArrowRight className="flow-arrow" size={22} />
            <div className="flow-node"><CarFront size={19} /><span>Hero accepts</span></div>
            <ArrowRight className="flow-arrow" size={22} />
            <div className="flow-node"><ShieldCheck size={19} /><span>Admin controls</span></div>
          </div>
          <div className="product-parts">
            {productParts.map((item) => { const Icon = item.icon; return (
              <article className="product-part" key={item.title}>
                <div className="product-part-icon"><Icon size={25} strokeWidth={1.6} /></div>
                <div><h4>{item.title}</h4><p>{item.description}</p></div>
              </article>
            ); })}
          </div>
          <div className="product-download">
            <div><span className="download-label">GET THE APP</span><strong>Start with QORZ Customer</strong><small>Android application package</small></div>
            <a className="button product-download-button" href="/downloads/QORZ-Customer.apk" download="QORZ-Customer.apk">Download Customer App APK <Download size={17} /></a>
          </div>
        </div>
      </section>

      <section className="ambition-section section-wrap" id="ambition">
        <div className="section-label">04 — OUR AMBITION</div>
        <div className="ambition-content">
          <div><h2>Big-company technology.<br /><em>For every business.</em></h2></div>
          <div><p>Small businesses should get big-company technology. Every town and every business can have its own platform.</p><div className="ambition-note"><CheckCircle2 size={18} /> Your business. Your brand. Your digital platform.</div></div>
        </div>
      </section>

      <section className="contact-section company-contact" id="contact">
        <div className="contact-inner">
          <div className="section-label">05 — GET IN TOUCH</div>
          <div className="contact-columns">
            <div><h2>Support</h2><p>Need help with a QORZ product or platform? Our team is here to assist.</p><a className="contact-email" href="mailto:admin@qorz.in">admin@qorz.in <ArrowUpRight size={16} /></a></div>
            <div><h2>Contact</h2><p>Have a business idea or want to build a digital platform? Start a conversation with us.</p><a className="button button-light" href="mailto:admin@qorz.in">Contact Us <ArrowRight size={17} /></a></div>
          </div>
          <span className="contact-orbit" aria-hidden="true">Q</span>
        </div>
      </section>

      <footer className="site-footer company-footer">
        <div className="footer-top"><Brand /><p>Digital platforms for real businesses.</p><div className="footer-links"><a href="#what-we-build">What We Build</a><a href="#first-product">QORZ Mobility</a><a href="#contact">Contact</a></div></div>
        <div className="footer-bottom"><span>© {new Date().getFullYear()} QORZ Technologies. All rights reserved.</span><span>Built for businesses with ambition.</span></div>
      </footer>
    </main>
  );
}
