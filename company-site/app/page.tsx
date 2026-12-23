export default function Page() {
  return (
    <main className="site">
      <header className="nav">
        <a className="brand" href="#">
          <img src="/qorz_main_logo.png" alt="QORZ Technologies" />
          <span>QORZ<small>TECHNOLOGIES</small></span>
        </a>
        <nav className="navLinks">
          <a href="#about">Company</a>
          <a href="#build">What We Build</a>
          <a href="#mobility">QORZ Mobility</a>
          <a href="#contact">Contact</a>
        </nav>
        <a className="btn" href="#contact">Start With Us</a>
      </header>

      <section className="hero">
        <div>
          <div className="eyebrow">QORZ TECHNOLOGIES</div>
          <h1>We Build <span>Digital Platforms</span> For Real Businesses.</h1>
          <p className="lead">
            QORZ Technologies is a software company creating powerful,
            practical platforms for mobility and growing businesses across India.
          </p>
          <div className="actions">
            <a className="btn" href="#mobility">Explore QORZ Mobility</a>
            <a className="btn2" href="#build">What We Build</a>
          </div>
        </div>
        <div className="orbWrap">
          <div className="ring"></div>
          <div className="orb">
            <img src="/qorz_main_logo.png" alt="QORZ" />
          </div>
        </div>
      </section>

      <section className="section" id="about">
        <div className="eyebrow">THE COMPANY</div>
        <h2>Built To Create. Built To Grow.</h2>
        <p>
          We design and develop complete digital products, from customer apps
          and partner apps to admin systems, live tracking, bookings and payments.
        </p>
      </section>

      <section className="section" id="build">
        <div className="eyebrow">WHAT WE BUILD</div>
        <h2>One Company. Many Platforms.</h2>
        <div className="grid">
          <div className="card">
            <h3>Mobility Platforms</h3>
            <p>Cab, driver and transport booking systems with live location and smart operations.</p>
          </div>
          <div className="card">
            <h3>Business Apps</h
