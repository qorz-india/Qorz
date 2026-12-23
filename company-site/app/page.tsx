export default function Home() {
  return (
    <main>
      <header>
        <img src="/qorz_main_logo(1).png" alt="QORZ Technologies" className="logo-img" />
        <nav>
          <a href="#build">What We Build</a>
          <a href="#works">How It Works</a>
          <a href="#product">Our First Product</a>
          <a className="nav-btn" href="#contact">Contact Us</a>
        </nav>
      </header>

      <section className="hero">
        <div className="small">● QORZ TECHNOLOGIES · SOFTWARE</div>
        <h1>We Build Digital <span>Platforms.</span><br />You Run The Business.</h1>
        <p>QORZ Technologies builds powerful, practical software platforms that help businesses turn ideas into connected digital experiences.</p>
        <div className="btns">
          <a className="btn" href="#product">Our First Product →</a>
          <a className="btn btn2" href="#contact">Contact Us</a>
        </div>
        <div className="hero-tag">01 / 06&nbsp;&nbsp; SOFTWARE THAT MOVES BUSINESS FORWARD</div>
      </section>
      <div className="orb-wrap">
  <div className="ring ring1"></div>
  <div className="ring ring2"></div>
  <img src="/qorz_main_logo.png" alt="QORZ Technologies" className="orb-logo" />
</div>

      <section id="build">
        <div className="small">02 / WHAT WE BUILD</div>
        <h2>Technology for <span>your kind of business.</span></h2>
        <p className="sub">We create complete digital platforms like our mobility app for other businesses too, shaped around your idea, your brand and the way you work.</p>
        <div className="grid">
          <div className="card"><b>Mobility Platforms</b><p>Connected platforms that bring customers, service professionals and business operations together.</p></div>
          <div className="card"><b>Customer Apps</b><p>Polished mobile experiences that make it simple for people to discover and use your services.</p></div>
          <div className="card"><b>Partner / Hero Apps</b><p>Purpose-built apps that help your teams and service partners manage their work.</p></div>
          <div className="card"><b>Admin Panels</b><p>Centralised control panels to manage activity, people, workflows and business operations.</p></div>
        </div>
      </section>

      <section id="works" className="alt">
        <div className="small">03 / HOW IT WORKS</div>
        <h2>From your idea <span>to your own platform.</span></h2>
        <div className="grid">
          <div className="card"><div className="num">01</div><b>Idea</b><p>Tell us your business idea and what you want your digital platform to do.</p></div>
          <div className="card"><div className="num">02</div><b>We Build</b><p>We create the apps, website and admin panel around your business workflow.</p></div>
          <div className="card"><div className="num">03</div><b>Launch</b><p>Launch your platform in your own business name and brand.</p></div>
          <div className="card"><div className="num">04</div><b>We Support</b><p>After launch, software support and updates are handled by our team.</p></div>
        </div>
      </section>

      <section id="product">
        <div className="product">
          <div className="small">04 / OUR FIRST PRODUCT</div>
          <div className="small2">INTRODUCING</div>
          <h2>QORZ <span>Mobility</span></h2>
          <h3>Driver &amp; Cab Booking Platform</h3>
          <p>Our first product brings the complete mobility journey into one connected platform. Customer books, Hero accepts, Admin controls everything.</p>
          <div className="flow">Customer books → Hero accepts → Admin controls</div>
          <div className="grid3">
            <div className="card"><b>QORZ Customer</b><p>A clear, convenient experience for customers to book and manage journeys.</p></div>
            <div className="card"><b>QORZ Hero</b><p>A dedicated app for drivers and service partners to receive and manage trips.</p></div>
            <div className="card"><b>QORZ Operations</b><p>A central operations panel for oversight, coordination and administration.</p></div>
          </div>
          <div className="apk">
            <div><b>Start with QORZ Customer</b><p>Android application package</p></div>
            <a className="btn" href="#">Download Customer App APK</a>
          </div>
        </div>
      </section>

      <section>
        <div className="small">05 / OUR AMBITION</div>
        <h2>Big-company technology. <span>For every business.</span></h2>
        <p className="sub">Small businesses should get big-company technology. Every town and every business can have its own platform.</p>
        <p className="gold">● Your business. Your brand. Your digital platform.</p>
      </section>

      <section id="contact" className="alt">
        <div className="small">06 / GET IN TOUCH</div>
        <div className="grid2">
          <div><h2>Support</h2><p>Need help with a QORZ product or platform? Our team is here to assist.</p><br /><a className="gold" href="mailto:admin@qorz.in">admin@qorz.in →</a></div>
          <div><h2>Contact</h2><p>Have a business idea or want to build a digital platform? Start a conversation with us.</p><br /><a className="btn" href="mailto:admin@qorz.in">Contact Us →</a></div>
        </div>
      </section>

      <footer>
        <img src="/qorz_main_logo(1).png" alt="QORZ Technologies" className="logo-img footer-logo" />
        <p>Digital platforms for real businesses.</p>
        <p>© 2026 QORZ Technologies. All rights reserved.</p>
      </footer>
    </main>
  );
}
