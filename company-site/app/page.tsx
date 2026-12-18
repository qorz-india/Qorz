import Link from "next/link";
import { ArrowRight, CarFront, MapPinned, ShieldCheck, Smartphone, Users, Route, MoveUpRight } from "lucide-react";

const platforms = [
  { number: "01", title: "QORZ Customer", description: "A straightforward way to discover mobility services, plan a journey and manage bookings.", href: "https://customer.qorz.in", label: "Explore customer app", icon: Smartphone },
  { number: "02", title: "QORZ Hero", description: "A dedicated experience for professional drivers and mobility partners to manage availability, trips and earnings.", href: "https://hero.qorz.in", label: "Hero platform", icon: CarFront },
  { number: "03", title: "QORZ Operations", description: "An operations platform supporting service oversight, partner coordination and platform administration.", href: "https://admin.qorz.in", label: "Operations portal", icon: ShieldCheck }
];

export default function Home() {
  return (
    <main>
      <header className="site-header">
        <Link href="/" className="brand" aria-label="QORZ Technologies home">
          <span className="brand-symbol">Q</span><span className="brand-word">OR<span>Z</span></span>
          <span className="brand-divider" /><span className="brand-caption">TECHNOLOGIES</span>
        </Link>
        <nav className="desktop-nav" aria-label="Main navigation">
          <a href="#about">About</a><a href="#platform">Our platform</a><a href="#principles">Our approach</a>
        </nav>
        <a className="header-cta" href="#contact">Get in touch <ArrowRight size={16}/></a>
      </header>

      <section className="hero">
        <div className="hero-glow glow-one" /><div className="hero-glow glow-two" />
        <div className="hero-inner">
          <div className="eyebrow"><span className="eyebrow-dot" /> QORZ TECHNOLOGIES · INDIA</div>
          <h1>Moving people.<br/><span>Connecting possibilities.</span></h1>
          <p className="hero-copy">We are building a connected mobility platform that makes everyday journeys simpler for customers and creates better opportunities for the people who move them.</p>
          <div className="hero-actions"><a className="button button-dark" href="#platform">Explore QORZ <ArrowRight size={17}/></a><a className="text-link" href="#about">Discover our company <MoveUpRight size={16}/></a></div>
          <div className="hero-note"><span className="note-line" /> Thoughtful technology for real-world mobility.</div>
        </div>
        <div className="hero-art" aria-hidden="true">
          <div className="orbit orbit-a" /><div className="orbit orbit-b" />
          <div className="route route-one" /><div className="route route-two" />
          <div className="art-card card-top"><span className="card-kicker">ONE CONNECTED PLATFORM</span><strong>People <i>+</i> Places</strong><small>Designed around the journey</small></div>
          <div className="art-center"><div className="art-q">Q</div><span>QORZ</span></div>
          <div className="art-card card-bottom"><span className="pin-dot" /><div><strong>Every journey matters.</strong><small>Mobility, connected.</small></div></div>
          <div className="art-tag"><Route size={15}/> CONNECTED MOBILITY</div>
        </div>
        <div className="hero-footer"><span>01 / 03</span><span>BUILT FOR THE WAY INDIA MOVES</span><span>SCROLL TO EXPLORE ↓</span></div>
      </section>

      <section className="intro section-wrap" id="about">
        <div className="section-label">01 — WHO WE ARE</div>
        <div className="intro-content"><h2>Technology should make<br/>the journey feel <em>effortless.</em></h2><div><p>QORZ Technologies is a mobility-focused technology company bringing customers, professional drivers and service operations together through one connected digital ecosystem.</p><p>Our focus is practical: clear experiences, dependable technology and tools that help every side of a journey work better together.</p></div></div>
      </section>

      <section className="platform-section" id="platform">
        <div className="section-wrap">
          <div className="section-heading"><div><div className="section-label">02 — THE QORZ ECOSYSTEM</div><h2>One platform.<br/><em>Connected experiences.</em></h2></div><p>Different needs, thoughtfully connected. Explore the experiences that make up the QORZ platform.</p></div>
          <div className="platform-grid">{platforms.map((item) => { const Icon = item.icon; return <article className="platform-card" key={item.number}><div className="platform-top"><span>{item.number}</span><Icon size={22} strokeWidth={1.6}/></div><h3>{item.title}</h3><p>{item.description}</p><a href={item.href} target="_blank" rel="noreferrer">{item.label} <ArrowRight size={16}/></a></article>; })}</div>
        </div>
      </section>

      <section className="principles section-wrap" id="principles">
        <div className="section-label">03 — WHAT GUIDES US</div>
        <div className="principles-head"><h2>Built around people.<br/><em>Powered by purpose.</em></h2><p>Good mobility is more than getting from one place to another. It is about trust, clarity and making the experience work for everyone involved.</p></div>
        <div className="principle-list">
          <div><span>01</span><div><h3>People first</h3><p>We design around the real needs of customers and mobility professionals.</p></div><Users size={21}/></div>
          <div><span>02</span><div><h3>Useful by design</h3><p>We value clear, practical experiences over unnecessary complexity.</p></div><MapPinned size={21}/></div>
          <div><span>03</span><div><h3>Built with responsibility</h3><p>We work towards dependable services and thoughtful technology choices.</p></div><ShieldCheck size={21}/></div>
        </div>
      </section>

      <section className="contact-section" id="contact"><div className="contact-inner"><div className="section-label">04 — START A CONVERSATION</div><h2>Let's move<br/><em>forward together.</em></h2><p>Interested in QORZ, our platform or a business collaboration? Connect with the QORZ team.</p><a className="button button-light" href="https://customer.qorz.in">Visit QORZ <ArrowRight size={17}/></a><span className="contact-orbit" aria-hidden="true">Q</span></div></section>

      <footer className="site-footer"><div className="footer-top"><Link href="/" className="brand brand-footer"><span className="brand-symbol">Q</span><span className="brand-word">OR<span>Z</span></span><span className="brand-divider"/><span className="brand-caption">TECHNOLOGIES</span></Link><p>Mobility, connected.</p><div className="footer-links"><a href="#about">About</a><a href="#platform">Platform</a><a href="#contact">Contact</a></div></div><div className="footer-bottom"><span>© {new Date().getFullYear()} QORZ Technologies. All rights reserved.</span><span>Made for journeys that matter.</span></div></footer>
    </main>
  );
}
