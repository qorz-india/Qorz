import type { Metadata } from "next";
import { ArrowRight, ArrowUpRight, CarFront, MapPinned, ShieldCheck, Smartphone, Users, Route } from "lucide-react";

export const metadata: Metadata = {
  title: "QORZ Technologies | Mobility, Connected",
  description: "QORZ Technologies builds connected mobility experiences that bring customers, professional drivers and service operations together.",
  alternates: { canonical: "https://www.qorz.in" },
  openGraph: {
    title: "QORZ Technologies",
    description: "Mobility, connected.",
    url: "https://www.qorz.in",
    siteName: "QORZ Technologies",
    type: "website"
  }
};

const platforms = [
  { number: "01", title: "QORZ Customer", description: "A straightforward way to discover mobility services, plan a journey and manage bookings.", href: "https://customer.qorz.in", label: "Explore customer app", icon: Smartphone },
  { number: "02", title: "QORZ Hero", description: "A dedicated experience for professional drivers and mobility partners to manage availability, trips and earnings.", href: "https://hero.qorz.in", label: "Hero platform", icon: CarFront },
  { number: "03", title: "QORZ Operations", description: "An operations platform supporting service oversight, partner coordination and platform administration.", href: "https://admin.qorz.in", label: "Operations portal", icon: ShieldCheck }
];

export default function CompanyHome() {
  return (
    <main className="company-site">
      <header className="co-header">
        <a href="/" className="co-brand" aria-label="QORZ Technologies home"><img src="/qorz_logo_vertical_new.png" alt="QORZ Technologies" /></a>
        <nav aria-label="Main navigation"><a href="#about">About</a><a href="#platform">Our platform</a><a href="#principles">Our approach</a></nav>
        <a className="co-header-cta" href="#contact">Get in touch <ArrowRight size={16}/></a>
      </header>

      <section className="co-hero">
        <div className="co-glow co-glow-one" /><div className="co-glow co-glow-two" />
        <div className="co-hero-copy">
          <div className="co-eyebrow"><span /> QORZ TECHNOLOGIES · INDIA</div>
          <h1>Moving people.<br/><em>Connecting possibilities.</em></h1>
          <p>We are building a connected mobility platform that makes everyday journeys simpler for customers and creates better opportunities for the people who move them.</p>
          <div className="co-actions"><a className="co-button co-button-dark" href="#platform">Explore QORZ <ArrowRight size={17}/></a><a className="co-text-link" href="#about">Discover our company <ArrowUpRight size={16}/></a></div>
          <div className="co-hero-note"><span/> Thoughtful technology for real-world mobility.</div>
        </div>
        <div className="co-art" aria-hidden="true">
          <div className="co-orbit co-orbit-a"/><div className="co-orbit co-orbit-b"/><div className="co-route co-route-a"/><div className="co-route co-route-b"/>
          <div className="co-art-card co-card-top"><small>ONE CONNECTED PLATFORM</small><strong>People <i>+</i> Places</strong><span>Designed around the journey</span></div>
          <div className="co-art-center"><b>Q</b><span>QORZ</span></div>
          <div className="co-art-card co-card-bottom"><i/><div><strong>Every journey matters.</strong><span>Mobility, connected.</span></div></div>
          <div className="co-art-tag"><Route size={15}/> CONNECTED MOBILITY</div>
        </div>
        <div className="co-hero-footer"><span>01 / 03</span><span>BUILT FOR THE WAY INDIA MOVES</span><span>SCROLL TO EXPLORE ↓</span></div>
      </section>

      <section className="co-section co-intro" id="about">
        <div className="co-label">01 — WHO WE ARE</div>
        <div className="co-intro-grid"><h2>Technology should make<br/>the journey feel <em>effortless.</em></h2><div><p>QORZ Technologies is a mobility-focused technology company bringing customers, professional drivers and service operations together through one connected digital ecosystem.</p><p>Our focus is practical: clear experiences, dependable technology and tools that help every side of a journey work better together.</p></div></div>
      </section>

      <section className="co-platform" id="platform"><div className="co-section">
        <div className="co-label">02 — THE QORZ ECOSYSTEM</div>
        <div className="co-section-heading"><h2>One platform.<br/><em>Connected experiences.</em></h2><p>Different needs, thoughtfully connected. Explore the experiences that make up the QORZ platform.</p></div>
        <div className="co-platform-grid">{platforms.map((item) => { const Icon = item.icon; return <article className="co-platform-card" key={item.number}><div className="co-platform-top"><span>{item.number}</span><Icon size={22}/></div><h3>{item.title}</h3><p>{item.description}</p><a href={item.href} target="_blank" rel="noreferrer">{item.label} <ArrowRight size={16}/></a></article>; })}</div>
      </div></section>

      <section className="co-section co-principles" id="principles">
        <div className="co-label">03 — WHAT GUIDES US</div>
        <div className="co-principles-head"><h2>Built around people.<br/><em>Powered by purpose.</em></h2><p>Good mobility is more than getting from one place to another. It is about trust, clarity and making the experience work for everyone involved.</p></div>
        <div className="co-principle-list">
          <div><span>01</span><section><h3>People first</h3><p>We design around the real needs of customers and mobility professionals.</p></section><Users size={21}/></div>
          <div><span>02</span><section><h3>Useful by design</h3><p>We value clear, practical experiences over unnecessary complexity.</p></section><MapPinned size={21}/></div>
          <div><span>03</span><section><h3>Built with responsibility</h3><p>We work towards dependable services and thoughtful technology choices.</p></section><ShieldCheck size={21}/></div>
        </div>
      </section>

      <section className="co-contact" id="contact"><div className="co-contact-inner"><div className="co-label">04 — START A CONVERSATION</div><h2>Let's move<br/><em>forward together.</em></h2><p>Interested in QORZ, our platform or a business collaboration? Connect with the QORZ team.</p><a className="co-button co-button-light" href="https://customer.qorz.in">Visit QORZ <ArrowRight size={17}/></a><span className="co-contact-mark" aria-hidden="true">Q</span></div></section>

      <footer className="co-footer"><div className="co-footer-top"><a className="co-footer-brand" href="/"><img src="/qorz_logo_vertical_new.png" alt="QORZ Technologies"/></a><p>Mobility, connected.</p><div><a href="#about">About</a><a href="#platform">Platform</a><a href="#contact">Contact</a></div></div><div className="co-footer-bottom"><span>© {new Date().getFullYear()} QORZ Technologies. All rights reserved.</span><span>Made for journeys that matter.</span></div></footer>
    </main>
  );
}
