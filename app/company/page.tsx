"use client";

import { useEffect } from "react";
import { ArrowDown, ArrowRight, ArrowUpRight, CarFront, MapPin, Navigation, ShieldCheck, Smartphone, Sparkles, Route, Users } from "lucide-react";

const platforms = [
  { n: "01", title: "QORZ Customer", copy: "A simpler way to discover mobility, plan journeys and manage every booking.", href: "https://customer.qorz.in", action: "Explore customer app", icon: Smartphone, tag: "FOR EVERY JOURNEY" },
  { n: "02", title: "QORZ Hero", copy: "Powerful tools for professional Heroes to manage trips, availability and earnings.", href: "https://hero.qorz.in", action: "Explore Hero platform", icon: CarFront, tag: "FOR THE PEOPLE WHO MOVE US" },
  { n: "03", title: "QORZ Operations", copy: "A connected command centre for platform operations, service quality and oversight.", href: "https://admin.qorz.in", action: "Open operations", icon: ShieldCheck, tag: "FOR THE BIG PICTURE" }
];

export default function CompanyHome() {
  useEffect(() => {
    const nodes = Array.from(document.querySelectorAll<HTMLElement>(".co-reveal"));
    const observer = new IntersectionObserver((entries) => {
      entries.forEach((entry) => {
        if (entry.isIntersecting) {
          entry.target.classList.add("is-visible");
          observer.unobserve(entry.target);
        }
      });
    }, { threshold: 0.12 });
    nodes.forEach((node) => observer.observe(node));
    return () => observer.disconnect();
  }, []);

  return (
    <main className="company-site co-premium">
      <header className="co-header">
        <a href="/" className="co-brand" aria-label="QORZ Technologies home"><img src="/qorz_portrait_logo.png" alt="QORZ Technologies" /></a>
        <nav aria-label="Main navigation"><a href="#vision">Our vision</a><a href="#ecosystem">Ecosystem</a><a href="#about">About QORZ</a></nav>
        <a className="co-header-cta" href="#contact">Let's talk <ArrowUpRight size={16}/></a>
      </header>

      <section className="co-hero">
        <div className="co-hero-grid" aria-hidden="true" />
        <div className="co-hero-orb co-orb-a" aria-hidden="true" />
        <div className="co-hero-orb co-orb-b" aria-hidden="true" />
        <div className="co-hero-copy">
          <div className="co-eyebrow"><span className="co-live-dot"/> THE NEXT MOVE IN MOBILITY <b>·</b> INDIA</div>
          <h1>Move beyond<br/><em>the ordinary.</em></h1>
          <p>One connected mobility ecosystem. Thoughtfully designed to bring people, places and possibilities closer together.</p>
          <div className="co-actions"><a className="co-button co-button-hot" href="#ecosystem">Discover QORZ <ArrowRight size={18}/></a><a className="co-scroll-link" href="#vision"><span className="co-scroll-icon"><ArrowDown size={15}/></span> Explore our vision</a></div>
          <div className="co-hero-meta"><span>01 <i>/</i> 04</span><span>TECHNOLOGY THAT MOVES WITH YOU</span></div>
        </div>

        <div className="co-stage" aria-label="QORZ mobility 3D visual">
          <div className="co-stage-halo"/>
          <div className="co-stage-grid"/>
          <div className="co-stage-ring co-ring-one"/>
          <div className="co-stage-ring co-ring-two"/>
          <div className="co-stage-ring co-ring-three"/>
          <div className="co-stage-route"><span/><span/><span/><span/></div>
          <div className="co-stage-pin pin-one"><MapPin size={16}/><b>BENGALURU</b></div>
          <div className="co-stage-pin pin-two"><MapPin size={16}/><b>YOUR NEXT STOP</b></div>
          <div className="co-car-wrap"><div className="co-car-light"/><img className="co-hero-car" src="/qorz-assets/crysta_car_rightside_cutout.png" alt="Premium vehicle representing QORZ mobility" /></div>
          <div className="co-stage-caption"><span className="co-caption-icon"><Navigation size={15}/></span><div><b>Every route. One network.</b><small>CONNECTED MOBILITY · QORZ</small></div><span className="co-caption-pulse"/></div>
          <div className="co-floating-chip co-chip-top"><Sparkles size={14}/><span>Intelligence in motion</span></div>
          <div className="co-floating-chip co-chip-side"><span className="co-chip-bars"><i/><i/><i/><i/></span><span>Designed for real life</span></div>
        </div>
        <div className="co-hero-bottom"><span>SCROLL TO EXPLORE</span><div className="co-scroll-line"><i/></div><span>QORZ TECHNOLOGIES</span></div>
      </section>

      <section className="co-marquee" aria-label="QORZ principles"><div><span>PEOPLE</span><i>✳</i><span>PLACES</span><i>✳</i><span>POSSIBILITIES</span><i>✳</i><span>PROGRESS</span><i>✳</i><span>PEOPLE</span><i>✳</i><span>PLACES</span><i>✳</i></div></section>

      <section className="co-section co-vision" id="vision">
        <div className="co-section-kicker co-reveal"><span>01</span> / A DIFFERENT WAY FORWARD</div>
        <div className="co-vision-grid">
          <h2 className="co-reveal">Mobility is not<br/>just movement.<br/><em>It is momentum.</em></h2>
          <div className="co-vision-copy co-reveal"><p className="co-big-copy">We believe the best journeys happen when every part of the experience works together.</p><p>QORZ is building a connected platform that makes mobility simpler for customers, more empowering for Heroes and more seamless to operate.</p><a className="co-inline-link" href="#about">Get to know QORZ <ArrowUpRight size={17}/></a></div>
        </div>
        <div className="co-stat-row co-reveal"><div><b>01</b><span>CONNECTED<br/>ECOSYSTEM</span></div><div><b>360°</b><span>JOURNEY-LED<br/>THINKING</span></div><div><b>∞</b><span>POSSIBILITIES<br/>IN MOTION</span></div></div>
      </section>

      <section className="co-ecosystem" id="ecosystem">
        <div className="co-section co-ecosystem-inner">
          <div className="co-section-kicker co-reveal"><span>02</span> / THE QORZ ECOSYSTEM</div>
          <div className="co-ecosystem-heading co-reveal"><h2>One network.<br/><em>Many ways to move.</em></h2><p>Purpose-built experiences, connected by one platform. Find the one that moves you.</p></div>
          <div className="co-platform-grid">{platforms.map((item) => { const Icon = item.icon; return <article className="co-platform-card co-reveal" key={item.n}><div className="co-card-top"><span>{item.n} — {item.tag}</span><Icon size={23}/></div><div className="co-card-orb"/><h3>{item.title}</h3><p>{item.copy}</p><a href={item.href} target="_blank" rel="noreferrer">{item.action}<span><ArrowUpRight size={17}/></span></a></article>; })}</div>
        </div>
      </section>

      <section className="co-about co-section" id="about">
        <div className="co-about-visual co-reveal"><div className="co-about-orbit orbit-a"/><div className="co-about-orbit orbit-b"/><div className="co-about-core"><span>Q</span><b>QORZ</b></div><div className="co-about-tag tag-a">PEOPLE FIRST</div><div className="co-about-tag tag-b">TECH WITH PURPOSE</div></div>
        <div className="co-about-copy co-reveal"><div className="co-section-kicker"><span>03</span> / WHO WE ARE</div><h2>Built for people.<br/><em>Ready for what’s next.</em></h2><p>QORZ Technologies is a mobility-focused technology company bringing customers, professional Heroes and service operations together through one connected digital ecosystem.</p><div className="co-values"><div><Users size={18}/><span><b>Human by design</b><small>Experiences shaped around people.</small></span></div><div><Route size={18}/><span><b>Connected by technology</b><small>One ecosystem, working as one.</small></span></div></div></div>
      </section>

      <section className="co-contact" id="contact"><div className="co-contact-grid"/><div className="co-contact-inner co-reveal"><div className="co-section-kicker"><span>04</span> / START A CONVERSATION</div><h2>The future is<br/><em>going places.</em></h2><p>Have a question, an idea or a collaboration in mind? Let’s make the next move together.</p><a className="co-button co-button-hot" href="mailto:hello@qorz.in">Connect with QORZ <ArrowUpRight size={18}/></a><span className="co-contact-watermark">Q</span></div></section>

      <footer className="co-footer"><div className="co-footer-top"><a className="co-footer-brand" href="/"><img src="/qorz_portrait_logo.png" alt="QORZ Technologies"/></a><p>Mobility, connected.</p><div className="co-footer-links"><a href="#vision">Vision</a><a href="#ecosystem">Ecosystem</a><a href="#about">About</a><a href="#contact">Contact</a></div></div><div className="co-footer-bottom"><span>© {new Date().getFullYear()} QORZ Technologies. All rights reserved.</span><span>BUILT FOR THE WAY FORWARD <b>↗</b></span></div></footer>
    </main>
  );
}
