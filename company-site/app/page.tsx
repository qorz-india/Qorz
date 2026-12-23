export default function Page() {
  return (
    <main className="site">
      <header className="nav">
        <a className="brand" href="#">
          <img src="/qorz_main_logo.png" alt="QORZ Technologies" style={{ width: 118, height: 40, objectFit: "contain", background: "#ffffff", borderRadius: 10, padding: "4px 8px", display: "block" }} />
        </a>
        <nav className="navLinks">
          <a href="#build">What We Build</a>
          <a href="#how">How It Works</a>
          <a href="#mobility">QORZ Mobility</a>
          <a href="#contact">Contact</a>
        </nav>
        <a className="btn" href="#contact">Start With Us</a>
      </header>

      <section className="hero">
        <div>
          <div className="eyebrow">● QORZ TECHNOLOGIES · SOFTWARE</div>
          <h1>We Build <span>Digital Platforms.</span><br />You Run The Business.</h1>
          <p className="lead">QORZ Technologies builds powerful, practical software platforms that help businesses turn ideas into connected digital experiences.</p>
          <div className="actions">
            <a className="btn" href="#mobility">Explore QORZ Mobility</a>
            <a className="btn2" href="#build">What We Build</a>
          </div>
          <div className="stats">
            <div className="stat"><b>01</b><span>First Product Live</span></div>
            <div className="stat"><b>3 Apps</b><span>Customer · Hero · Admin</span></div>
            <div className="stat"><b>India</b><span>Built For Every Town</span></div>
          </div>
        </div>
        <div className="phoneWrap">
          <div className="sparkle">✦</div>
          <div className="phone">
            <div className="phoneTop"><span>QORZ</span><span>🔔</span></div>
            <h3>Where are you<br />going today?</h3>
            <div className="mapBox"><div className="routeLine"></div><div className="pin">📍</div><div className="navArrow">➤</div></div>
            <div className="heroCard"><div className="carIcon">🚗</div><div><b>Your Hero is coming</b><span>Arriving in 4 min</span></div></div>
            <div className="bookBtn">Book Now</div>
          </div>
          <div className="floatCard confirmCard"><div className="tick">✓</div><div><b>Booking confirmed</b><span>Hero accepted · just now</span></div></div>
          <div className="floatCard opsCard"><div className="opsTop"><span>OPERATIONS</span><span className="live">● Live</span></div><b>128 <small>trips today</small></b><div className="bars"><i></i><i></i><i></i><i></i><i></i><i></i><i></i></div></div>
        </div>
      </section>

      <div className="marquee"><div>SOFTWARE THAT MOVES BUSINESS FORWARD ✦ QORZ TECHNOLOGIES ✦ WE BUILD DIGITAL PLATFORMS ✦ SOFTWARE THAT MOVES BUSINESS FORWARD ✦ QORZ TECHNOLOGIES ✦ WE BUILD DIGITAL PLATFORMS ✦&nbsp;</div></div>

      <section className="section" id="build">
        <div className="eyebrow">02 / WHAT WE BUILD</div>
        <h2>Technology for your kind of business.</h2>
        <p>We create complete digital platforms like our mobility app for other businesses too, shaped around your idea, your brand and the way you work.</p>
        <div className="grid4">
          <div className="card"><div className="num">01</div><h3>Mobility Platforms</h3><p>Connected platforms that bring customers, service professionals and business operations together.</p></div>
          <div className="card"><div className="num">02</div><h3>Customer Apps</h3><p>Polished mobile experiences that make it simple for people to discover and use your services.</p></div>
          <div className="card"><div className="num">03</div><h3>Partner / Hero Apps</h3><p>Purpose-built apps that help your teams and service partners manage their work.</p></div>
          <div className="card"><div className="num">04</div><h3>Admin Panels</h3><p>Centralised control panels to manage activity, people, workflows and business operations.</p></div>
        </div>
      </section>

      <section className="section" id="how">
        <div className="eyebrow">03 / HOW IT WORKS</div>
        <h2>From your idea to your own platform.</h2>
        <div className="grid4">
          <div className="card"><div className="num">01</div><h3>Idea</h3><p>Tell us your business idea and what you want your digital platform to do.</p></div>
          <div className="card"><div className="num">02</div><h3>We Build</h3><p>We create the apps, website and admin panel around your business workflow.</p></div>
          <div className="card"><div className="num">03</div><h3>Launch</h3><p>Launch your platform in your own business name and brand.</p></div>
          <div className="card"><div className="num">04</div><h3>We Support</h3><p>After launch, software support and updates are handled by our team.</p></div>
        </div>
      </section>

      <section className="product" id="mobility">
        <div className="eyebrow">04 / OUR FIRST PRODUCT · INTRODUCING</div>
        <h2>QORZ Mobility</h2>
        <p className="lead">Driver &amp; Cab Booking Platform. Our first product brings the complete mobility journey into one connected platform.</p>
        <div className="flow"><span>Customer books</span><span>→</span><span>Hero accepts</span><span>→</span><span>Admin controls</span></div>
        <div className="grid">
          <div className="card"><h3>QORZ Customer</h3><p>A clear, convenient experience for customers to book and manage journeys.</p></div>
          <div className="card"><h3>QORZ Hero</h3><p>A dedicated app for drivers and service partners to receive and manage trips.</p></div>
          <div className="card"><h3>QORZ Operations</h3><p>A central operations panel for oversight, coordination and administration.</p></div>
        </div>
        <p style={{ marginTop: 30 }}><a className="btn" href="#">Download Customer App</a></p>
      </section>

      <section className="section">
        <div className="eyebrow">05 / OUR AMBITION</div>
        <h2>Big-company technology. For every business.</h2>
        <p>Small businesses should get big-company technology. Every town and every business can have its own platform.</p>
        <p style={{ marginTop: 22, color: "#ffb020", fontWeight: 900 }}>● Your business. Your brand. Your digital platform.</p>
      </section>

      <section className="section" id="contact">
        <div className="eyebrow">06 / GET IN TOUCH</div>
        <h2>Support &amp; Contact</h2>
        <div className="grid">
          <div className="card"><h3>Support</h3><p>Need help with a QORZ product or platform? Our team is here to assist.</p><p style={{ marginTop: 18 }}><a className="btn2" href="mailto:admin@qorz.in">admin@qorz.in</a></p></div>
          <div className="card"><h3>Contact</h3><p>Have a business idea or want to build a digital platform? Start a conversation with us.</p><p style={{ marginTop: 18 }}><a className="btn" href="mailto:admin@qorz.in">Contact Us</a></p></div>
        </div>
      </section>

      <footer className="footer">
        <div><img src="/qorz_main_logo.png" alt="QORZ Technologies" style={{ width: 170, height: 56, objectFit: "contain", background: "#ffffff", borderRadius: 12, padding: "6px 10px", display: "block" }} /><p>QORZ Technologies</p></div>
        <p>We Build Digital Platforms.</p>
        <p>© 2026 QORZ Technologies</p>
      </footer>
    </main>
  );
}
