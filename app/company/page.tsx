"use client";

import { useEffect } from "react";
import {
  ArrowRight, ArrowUpRight, Download, Smartphone, CarFront,
  LayoutDashboard, Route, Lightbulb, Code2, Rocket, Headset,
  Users, ShieldCheck, PanelsTopLeft, Building2, CheckCircle2
} from "lucide-react";

const buildCards = [
  { n: "01", title: "Mobility Platforms", copy: "Connected platforms that bring customers, service professionals and business operations together.", icon: Route },
  { n: "02", title: "Customer Apps", copy: "Polished mobile experiences that make it simple for people to discover and use your services.", icon: Smartphone },
  { n: "03", title: "Partner / Hero Apps", copy: "Purpose-built apps that help your teams and service partners manage their work.", icon: Users },
  { n: "04", title: "Admin Panels", copy: "Centralised control panels to manage activity, people, workflows and business operations.", icon: LayoutDashboard }
];

const processSteps = [
  { n: "01", title: "Idea", copy: "Tell us your business idea and what you want your digital platform to do.", icon: Lightbulb },
  { n: "02", title: "We Build", copy: "We create the apps, website and admin panel around your business workflow.", icon: Code2 },
  { n: "03", title: "Launch", copy: "Launch your platform in your own business name and brand.", icon: Rocket },
  { n: "04", title: "We Support", copy: "After launch, software support and updates are handled by our team.", icon: Headset }
];

const productParts = [
  { title: "QORZ Customer", copy: "A clear, convenient experience for customers to book and manage journeys.", icon: Smartphone },
  { title: "QORZ Hero", copy: "A dedicated app for drivers and service partners to receive and manage trips.", icon: CarFront },
  { title: "QORZ Operations", copy: "A central operations panel for oversight, coordination and administration.", icon: PanelsTopLeft }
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
        <nav aria-label="Main navigation">
          <a href="#what-we-build">What We Build</a><a href="#how-it-works">How It Works</a><a href="#first-product">Our First Product</a>
        </nav>
        <a className="co-header-cta" href="#contact">Contact Us <ArrowUpRight size={16}/></a>
      </header>

      <section className="co-hero">
        <div className="co-hero-grid" aria-hidden="true" />
        <div className="co-hero-orb co-orb-a" aria-hidden="true" />
        <div className="co-hero-orb co-orb-b" aria-hidden="true" />
        <div className="co-hero-copy">
          <div className="co-eyebrow"><span className="co-live-dot"/> QORZ TECHNOLOGIES <b>·</b> SOFTWARE</div>
          <h1>We Build Digital<br/><em>Platforms.</em><br/>You Run The Business.</h1>
          <p>QORZ Technologies builds powerful, practical software platforms that help businesses turn ideas into connected digital experiences.</p>
          <div className="co-actions">
            <a className="co-button co-button-hot" href="#first-product">Our First Product <ArrowRight size={18}/></a>
            <a className="co-scroll-link" href="#contact"><span className="co-scroll-icon"><ArrowUpRight size={15}/></span> Contact Us</a>
          </div>
          <div className="co-hero-meta"><span>01 <i>/</i> 06</span><span>SOFTWARE THAT MOVES BUSINESS FORWARD</span></div>
        </div>

        <div className="co-stage co-company-stage" aria-label="QORZ Technologies digital platform visual">
          <div className="co-stage-halo"/>
          <div className="co-stage-grid"/>
          <div className="co-stage-ring co-ring-one"/>
          <div className="co-stage-ring co-ring-two"/>
          <div className="co-stage-ring co-ring-three"/>
          <div className="co-stage-route"><span/><span/><span/><span/></div>
          <div className="co-company-core"><span>Q</span><b>QORZ</b><small>TECHNOLOGIES</small></div>
          <div className="co-stage-pin pin-one"><Building2 size={16}/><b>YOUR BUSINESS</b></div>
          <div className="co-stage-pin pin-two"><PanelsTopLeft size={16}/><b>YOUR PLATFORM</b></div>
          <div className="co-stage-caption"><span className="co-caption-icon"><Code2 size={15}/></span><div><b>Ideas into digital platforms.</b><small>SOFTWARE · APPS · OPERATIONS</small></div><span className="co-caption-pulse"/></div>
          <div className="co-floating-chip co-chip-top"><Lightbulb size={14}/><span>Built around your idea</span></div>
          <div className="co-floating-chip co-chip-side"><span className="co-chip-bars"><i/><i/><i/><i/></span><span>One connected platform</span></div>
        </div>
        <div className="co-hero-bottom"><span>SCROLL TO EXPLORE</span><div className="co-scroll-line"><i/></div><span>QORZ TECHNOLOGIES</span></div>
      </section>

      <section className="co-section co-build" id="what-we-build">
        <div className="co-section-kicker co-reveal"><span>02</span> / WHAT WE BUILD</div>
        <div className="co-section-heading co-reveal"><h2>Technology for<br/><em>your kind of business.</em></h2><p>We create complete digital platforms like our mobility app for other businesses too — shaped around your idea, your brand and the way you work.</p></div>
        <div className="co-platform-grid co-build-grid">
          {buildCards.map((item) => { const Icon = item.icon; return <article className="co-platform-card co-reveal" key={item.n}><div className="co-card-top"><span>{item.n} — QORZ TECHNOLOGIES</span><Icon size={23}/></div><div className="co-card-orb"/><h3>{item.title}</h3><p>{item.copy}</p></article>; })}
        </div>
      </section>

      <section className="co-process" id="how-it-works">
        <div className="co-section">
          <div className="co-section-kicker co-reveal"><span>03</span> / HOW IT WORKS</div>
          <div className="co-section-heading co-reveal"><h2>From your idea<br/><em>to your own platform.</em></h2><p>A clear process from the first conversation through launch and ongoing software support.</p></div>
          <div className="co-process-grid">
            {processSteps.map((item) => { const Icon = item.icon; return <article className="co-process-card co-reveal" key={item.n}><div className="co-process-top"><span>{item.n}</span><Icon size={24}/></div><h3>{item.title}</h3><p>{item.copy}</p></article>; })}
          </div>
        </div>
      </section>

      <section className="co-product" id="first-product">
        <div className="co-product-glow co-product-glow-a"/><div className="co-product-glow co-product-glow-b"/>
        <div className="co-product-inner">
          <div className="co-section-kicker co-reveal"><span>04</span> / OUR FIRST PRODUCT</div>
          <div className="co-product-heading co-reveal">
            <div><span className="co-product-overline">INTRODUCING</span><h2>QORZ <em>Mobility</em></h2><h3>Driver &amp; Cab Booking Platform</h3></div>
            <p>Our first product brings the complete mobility journey into one connected platform. Customer books, Hero accepts, Admin controls everything.</p>
          </div>
          <div className="co-product-flow co-reveal">
            <div><Smartphone size={20}/><span>Customer books</span></div><ArrowRight className="co-flow-arrow" size={21}/>
            <div><CarFront size={20}/><span>Hero accepts</span></div><ArrowRight className="co-flow-arrow" size={21}/>
            <div><ShieldCheck size={20}/><span>Admin controls</span></div>
          </div>
          <div className="co-product-parts">
            {productParts.map((item) => { const Icon = item.icon; return <article className="co-product-part co-reveal" key={item.title}><span className="co-product-part-icon"><Icon size={25}/></span><div><h4>{item.title}</h4><p>{item.copy}</p></div></article>; })}
          </div>
          <div className="co-product-download co-reveal">
            <div><span>GET THE APP</span><b>Start with QORZ Customer</b><small>Android application package</small></div>
            <a className="co-button co-button-hot" href="/downloads/QORZ-Customer.apk" download="QORZ-Customer.apk">Download Customer App APK <Download size={17}/></a>
          </div>
        </div>
      </section>

      <section className="co-ambition co-section" id="ambition">
        <div className="co-section-kicker co-reveal"><span>05</span> / OUR AMBITION</div>
        <div className="co-ambition-grid co-reveal">
          <h2>Big-company technology.<br/><em>For every business.</em></h2>
          <div><p>Small businesses should get big-company technology. Every town and every business can have its own platform.</p><span><CheckCircle2 size={18}/> Your business. Your brand. Your digital platform.</span></div>
        </div>
      </section>

      <section className="co-contact" id="contact">
        <div className="co-contact-grid"/>
        <div className="co-contact-inner co-reveal">
          <div className="co-section-kicker"><span>06</span> / GET IN TOUCH</div>
          <div className="co-contact-columns">
            <div><h2>Support</h2><p>Need help with a QORZ product or platform? Our team is here to assist.</p><a className="co-contact-email" href="mailto:admin@qorz.in">admin@qorz.in <ArrowUpRight size={16}/></a></div>
            <div><h2>Contact</h2><p>Have a business idea or want to build a digital platform? Start a conversation with us.</p><a className="co-button co-button-hot" href="mailto:admin@qorz.in">Contact Us <ArrowRight size={17}/></a></div>
          </div>
          <span className="co-contact-watermark">Q</span>
        </div>
      </section>

      <footer className="co-footer">
        <div className="co-footer-top"><a className="co-footer-brand" href="/"><img src="/qorz_portrait_logo.png" alt="QORZ Technologies"/></a><p>Digital platforms for real businesses.</p><div className="co-footer-links"><a href="#what-we-build">What We Build</a><a href="#first-product">QORZ Mobility</a><a href="#contact">Contact</a></div></div>
        <div className="co-footer-bottom"><span>© {new Date().getFullYear()} QORZ Technologies. All rights reserved.</span><span>BUILT FOR BUSINESSES WITH AMBITION <b>↗</b></span></div>
      </footer>
    </main>
  );
}
