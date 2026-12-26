"use client";
import { useState } from "react";

export default function Page() {
  const [menuOpen, setMenuOpen] = useState(false);
  const close = () => setMenuOpen(false);
  return (
    <main className="site">
      <header className="nav">
        <a className="brand" href="#"><span style={{ width: 175, maxWidth: "88%", height: 54, display: "block", overflow: "hidden", borderRadius: 10, background: "#fff" }}><img src="/qorz_technologies_tm_logo.png" alt="QORZ™ Technologies" style={{ width: "100%", height: "100%", objectFit: "cover", objectPosition: "center", display: "block", transform: "scale(1.45)" }} /></span></a>
        <nav className={menuOpen ? "navLinks open" : "navLinks"}>
          <a href="#build" onClick={close}>What We Build</a>
          <a href="#how" onClick={close}>How It Works</a>
          <a href="#mobility" onClick={close}>QORZ Mobility</a>
          <a href="#ambition" onClick={close}>Our Ambition</a>
          <a href="#contact" onClick={close}>Contact</a>
        </nav>
        <button className="hamburger" onClick={() => setMenuOpen(!menuOpen)} aria-label="Menu">{menuOpen ? "✕" : "☰"}</button>
      </header>

      <section className="hero">
        <div>
          <div className="pill">✦ QORZ TECHNOLOGIES</div>
          <h1>We Build Digital Platforms.<br /><span>You Run The Business.</span></h1>
          <p className="lead">QORZ Technologies is a software company. We design and build complete digital platforms — customer apps, partner apps and admin panels — so businesses of every size can operate like the big companies.</p>
          <div className="actions">
            <a className="btn" href="#mobility">Our First Product →</a>
            <a className="btn2" href="#contact">Contact Us</a>
          </div>
          <div className="checkList"><span>✓ Customer Apps</span><span>✓ Partner Apps</span><span>✓ Admin Panels</span></div>
        </div>
        <div className="phoneWrap">
          <div className="sparkle">✦</div>
          <div className="phone">
            <div className="phoneTop"><span></span><span className="notch"></span><span>🔔</span></div>
            <small className="morning">Good morning</small>
            <h3>Where are you<br />going today?</h3>
            <div className="mapBox">
              <svg className="routeSvg" viewBox="0 0 300 190" preserveAspectRatio="none"><path d="M25 155 C 90 150, 105 95, 165 92 C 215 90, 235 60, 262 42" fill="none" stroke="#ff8a00" strokeWidth="5" strokeDasharray="10 9" strokeLinecap="round"/></svg>
              <div className="pin">📍</div>
            </div>
            <div className="heroCard"><div className="carIcon">🚗</div><div><b>Your Hero is on ...</b><span>Arriving in 4 min</span></div><b className="star">★ 4.9</b></div>
            <div className="bookBtn">Book a Ride</div>
          </div>
          <div className="floatCard confirmCard"><div className="tick">✓</div><div><b>Booking confirmed</b><span>Hero accepted · just now</span></div></div>
          <div className="floatCard opsCard"><div className="opsTop"><span>OPERATIONS</span><span className="live">● Live</span></div><b>128 <small>trips today</small></b><div className="bars"><i></i><i></i><i></i><i></i><i></i><i></i><i></i></div></div>
        </div>
      </section>

      <div className="marquee"><div>MOBILITY PLATFORMS &nbsp;●&nbsp; CUSTOMER APPS &nbsp;●&nbsp; PARTNER / HERO APPS &nbsp;●&nbsp; ADMIN PANELS &nbsp;●&nbsp; QORZ MOBILITY &nbsp;●&nbsp; BUILT BY QORZ TECHNOLOGIES &nbsp;●&nbsp; MOBILITY PLATFORMS &nbsp;●&nbsp; CUSTOMER APPS &nbsp;●&nbsp; PARTNER / HERO APPS &nbsp;●&nbsp; ADMIN PANELS &nbsp;●&nbsp; QORZ MOBILITY &nbsp;●&nbsp; BUILT BY QORZ TECHNOLOGIES &nbsp;●&nbsp;</div></div>

      <section className="section" id="build">
        <div className="secHead"><span>01</span><i></i></div>
        <h2>What We <span>Build</span></h2>
        <p className="sub">One connected platform, built end to end by our team — everything your business needs to go digital.</p>
        <div className="grid2">
          <div className="card"><div className="cardTop"><span className="icon">🧭</span><b>01</b></div><h3>Mobility Platforms</h3><p>Complete booking platforms for cabs, fleets and transport businesses — from the first tap to the finished trip.</p><i className="line"></i></div>
          <div className="card"><div className="cardTop"><span className="icon">📱</span><b>02</b></div><h3>Customer Apps</h3><p>Fast, friendly apps your customers love to open — booking, payments, tracking and support in one place.</p><i className="line"></i></div>
          <div className="card"><div className="cardTop"><span className="icon">👥</span><b>03</b></div><h3>Partner / Hero Apps</h3><p>Powerful apps for the people who deliver your service — jobs, earnings, navigation and status, all clear.</p><i className="line"></i></div>
          <div className="card"><div className="cardTop"><span className="icon">▦</span><b>04</b></div><h3>Admin Panels</h3><p>One control room for your whole business — live operations, people, trips, reports and settings.</p><i className="line"></i></div>
        </div>
      </section>

      <section className="section" id="how">
        <div className="secHead"><span>02</span><i></i></div>
        <h2>How It <span>Works</span></h2>
        <p className="sub">Simple for you, complete from our side. Four clear steps from your idea to a live platform.</p>
        <div className="grid2 steps">
          <div className="step"><div className="stepTop"><span className="icon">💡</span><b>01</b></div><h3>Idea</h3><p>You bring the business and the idea. We listen, understand your town, your customers and your goals.</p></div>
          <div className="step"><div className="stepTop"><span className="icon">🔧</span><b>02</b></div><h3>We Build</h3><p>Our team designs and builds your complete platform — customer app, partner app and admin panel.</p></div>
          <div className="step"><div className="stepTop"><span className="icon">🚀</span><b>03</b></div><h3>Launch</h3><p>We set everything up, test it with you, and launch your platform ready for real customers.</p></div>
          <div className="step"><div className="stepTop"><span className="icon">🎧</span><b>04</b></div><h3>We Support</h3><p>After launch we stay with you — updates, improvements and help whenever your business needs it.</p></div>
        </div>
      </section>

      <section className="section" id="mobility">
        <span style={{ width: 320, maxWidth: "88%", height: 96, display: "block", overflow: "hidden", borderRadius: 16, background: "#fff", marginBottom: 18 }}><img src="/qorz_mobility_tm_logo.png" alt="QORZ™ Mobility" style={{ width: "100%", height: "100%", objectFit: "cover", objectPosition: "center", display: "block", transform: "scale(1.45)" }} /></span>
        <div className="secHead"><span>03</span><i></i></div>
        <h2>Our First <span>Product</span></h2>
        <div className="product">
          <div className="badges"><span className="nowLive">NOW LIVE</span><span className="byQorz">BY QORZ TECHNOLOGIES</span></div>
          <h2 className="mobTitle">QORZ <span>Mobility</span></h2>
          <p className="mobSub">Driver &amp; Cab Booking Platform</p>
          <p className="sub">One complete platform for cab businesses: the <b>Customer books</b> a ride, the <b>Hero accepts</b> and drives, and the <b>Admin controls everything</b> — live, from one panel.</p>
          <div className="flowList">
            <div><span className="flowIcon">📱</span><p><b>Customer books</b><small>Pickup → Drop</small></p><em>✓</em></div>
            <div><span className="flowIcon">🚗</span><p><b>Hero accepts</b><small>Trip starts</small></p><em>✓</em></div>
            <div><span className="flowIcon">🛡️</span><p><b>Admin controls</b><small>Everything live</small></p><em>✓</em></div>
          </div>
          <div className="grid3">
            <div className="miniCard"><span className="flowIcon">📱</span><small>FOR RIDERS</small><h3>QORZ Customer</h3><p>Book a cab in seconds, track your Hero live, pay easily and rate the trip.</p><b>PART 01 / 03</b></div>
            <div className="miniCard"><span className="flowIcon">🚗</span><small>FOR DRIVERS</small><h3>QORZ Hero</h3><p>Accept trips, navigate to the customer, and see earnings clearly after every ride.</p><b>PART 02 / 03</b></div>
            <div className="miniCard"><span className="flowIcon">🧭</span><small>FOR THE BUSINESS</small><h3>QORZ Operations</h3><p>Watch every trip live, manage Heroes and customers, and control the full platform.</p><b>PART 03 / 03</b></div>
          </div>
          <p style={{ marginTop: 28 }}><a className="btn" href="#">⬇ Download Customer App APK</a></p>
        </div>
      </section>

      <section className="section" id="ambition">
        <div className="ambition">
          <div className="secHead light"><span>04</span><i></i><small>OUR AMBITION</small></div>
          <h2>Small businesses should get big-company technology.</h2>
          <p>We believe every town and every business can have its own platform — with its own name, its own customers and its own future. QORZ Technologies builds that technology, so local businesses can grow without limits.</p>
          <div className="ambRows">
            <div><span>📍</span><p><b>Every town</b><small>Not only big cities</small></p></div>
            <div><span>🚀</span><p><b>Every business</b><small>Its own platform</small></p></div>
            <div><span>⭐</span><p><b>Big-company quality</b><small>For local brands</small></p></div>
          </div>
        </div>
      </section>

      <section className="section" id="contact">
        <div className="secHead"><span>05</span><i></i></div>
        <h2>Talk to <span>QORZ</span></h2>
        <p className="sub">Have a business idea, or want a platform for your business? Reach out — we would love to hear from you.</p>
        <div className="grid2 contactGrid">
          <div className="card"><span className="icon">🎧</span><h3 style={{ marginTop: 18 }}>Support</h3><p>Already using a QORZ platform and need help? Write to us and our team will get back to you.</p><p style={{ marginTop: 20 }}><a className="btn2" href="mailto:admin@qorz.in">✉ admin@qorz.in</a></p></div>
          <div className="card"><span className="icon">💬</span><h3 style={{ marginTop: 18 }}>Contact</h3><p>Want your own platform, or curious about QORZ Mobility for your town? Message us on WhatsApp or email us any time.</p><p className="contactBtns"><a className="whats" href="https://wa.me/918147004744">💬 Chat on WhatsApp</a><a className="btn2" href="mailto:admin@qorz.in">Email Us</a></p></div>
        </div>
      </section>

      <footer className="footer">
        <div className="footTop">
          <span style={{ width: 215, maxWidth: "88%", height: 64, display: "block", overflow: "hidden", borderRadius: 12, background: "#fff" }}><img src="/qorz_technologies_tm_logo.png" alt="QORZ™ Technologies" style={{ width: "100%", height: "100%", objectFit: "cover", objectPosition: "center", display: "block", transform: "scale(1.45)" }} /></span>
          <nav><a href="#build">What We Build</a><a href="#how">How It Works</a><a href="#mobility">QORZ Mobility</a><a href="#ambition">Our Ambition</a><a href="#contact">Contact</a></nav>
          <a className="topLink" href="#">Back to top ↑</a>
        </div>

        <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "center", margin: "22px 0 6px" }}>
          <span style={{ fontWeight: 800 }}>Follow us @qorzapp</span>
          <a href="https://www.youtube.com/@qorzapp" target="_blank" rel="noreferrer" style={{ background: "#ff0000", color: "#fff", padding: "9px 16px", borderRadius: 999, fontWeight: 800, textDecoration: "none" }}>▶ YouTube</a>
          <a href="https://www.facebook.com/qorzapp" target="_blank" rel="noreferrer" style={{ background: "#1877f2", color: "#fff", padding: "9px 16px", borderRadius: 999, fontWeight: 800, textDecoration: "none" }}>f Facebook</a>
          <a href="https://www.instagram.com/qorzapp" target="_blank" rel="noreferrer" style={{ background: "#e1306c", color: "#fff", padding: "9px 16px", borderRadius: 999, fontWeight: 800, textDecoration: "none" }}>◎ Instagram</a>
        </div>
        <p>© 2026 QORZ Technologies · QORZ Mobility is a product of QORZ Technologies · <a href="mailto:admin@qorz.in">admin@qorz.in</a></p>
      </footer>
    </main>
  );
}
