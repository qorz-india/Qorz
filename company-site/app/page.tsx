export default function Home() {
  return (
    <main>
      <header>
        <img src="/qorz-main-logo.png" alt="QORZ Technologies" className="logo-img" />
        <nav>
          <a href="#build">What We Build</a>
          <a href="#works">How It Works</a>
          <a href="#product">Our Product</a>
          <a href="#contact">Contact</a>
        </nav>
      </header>

      <section className="hero">
        <div className="small">QORZ TECHNOLOGIES • INDIA</div>
        <h1>We Build <span>Digital Platforms.</span><br />You Run The Business.</h1>
        <p>We create complete platforms for businesses — customer apps, partner apps, websites and admin panels, designed to launch and grow.</p>
        <div className="btns">
          <a className="btn" href="#product">Our First Product</a>
          <a className="btn btn2" href="#contact">Contact Us</a>
        </div>
      </section>

      <section id="build">
        <div className="small">WHAT WE BUILD</div>
        <h2>One team. Complete platform.</h2>
        <div className="grid">
          <div className="card"><b>Mobility Platforms</b><p>Cab, driver and transport booking platforms.</p></div>
          <div className="card"><b>Customer Apps</b><p>Simple booking and service apps for customers.</p></div>
          <div className="card"><b>Partner / Hero Apps</b><p>Powerful apps for the people who do the work.</p></div>
          <div className="card"><b>Admin Panels</b><p>Full control of users, bookings and operations.</p></div>
        </div>
      </section>

      <section id="works">
        <div className="small">HOW IT WORKS</div>
        <h2>From idea to launch.</h2>
        <div className="grid">
          <div className="card"><div className="num">01</div><b>Idea</b><p>Tell us your business idea.</p></div>
          <div className="card"><div className="num">02</div><b>We Build</b><p>We create the app, website and admin panel.</p></div>
          <div className="card"><div className="num">03</div><b>Launch</b><p>Launch in your business name.</p></div>
          <div className="card"><div className="num">04</div><b>We Support</b><p>After launch, software support and updates are handled by us.</p></div>
        </div>
      </section>

      <div className="product" id="product">
        <div className="small">OUR FIRST PRODUCT</div>
        <h2>QORZ Mobility</h2>
        <p><b>Driver &amp; Cab Booking Platform.</b><br />
        Customer books, Hero accepts, Admin controls everything. This is our first live product, built by QORZ Technologies.</p>
        <div className="tags">
          <span className="tag">QORZ Customer</span>
          <span className="tag">QORZ Hero</span>
          <span className="tag">QORZ Operations</span>
        </div>
        <a className="btn" href="#">Download Customer App APK</a>
      </div>

      <section>
        <div className="small">OUR AMBITION</div>
        <h2>Big technology for every business.</h2>
        <p>Small businesses should get big-company technology. Every town and every business can have its own platform.</p>
      </section>

      <footer id="contact">
        <div><b>Support</b><p>admin@qorz.in</p></div>
        <div><b>Contact</b><p>QORZ Technologies, India</p></div>
        <img src="/qorz-main-logo.png" alt="QORZ" className="logo-img footer-logo" />
      </footer>
    </main>
  );
}
