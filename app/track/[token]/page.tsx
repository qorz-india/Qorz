"use client";

import { use, useEffect, useState } from "react";

type Trip = {
  bookingCode: string;
  status: string;
  pickup: string;
  dropoff: string;
  location: { lat: number; lng: number; updatedAt?: string | null } | null;
};

export default function SharedTripPage({ params }: { params: Promise<{ token: string }> }) {
  const { token } = use(params);
  const [trip, setTrip] = useState<Trip | null>(null);
  const [error, setError] = useState("");
  const [updated, setUpdated] = useState("");
  useEffect(() => {
    let active = true;
    const load = async () => {
      try {
        const response = await fetch("/api/public/trip-share?token=" + encodeURIComponent(token), { cache: "no-store" });
        const data = await response.json();
        if (!response.ok) throw new Error(data.error || "Live trip unavailable.");
        if (active) { setTrip(data); setError(""); setUpdated(new Date().toLocaleTimeString()); }
      } catch (e) {
        if (active) setError(e instanceof Error ? e.message : "Live trip unavailable.");
      }
    };
    void load();
    const timer = window.setInterval(load, 5000);
    return () => { active = false; window.clearInterval(timer); };
  }, [token]);

  return <main style={{ minHeight: "100vh", background: "#fff8f0", color: "#24201d", fontFamily: "Arial,sans-serif", padding: "24px 16px" }}>
    <section style={{ maxWidth: 760, margin: "0 auto" }}>
      <header style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 18 }}>
        <strong style={{ fontSize: 25, letterSpacing: 2 }}>QORZ</strong>
        <span style={{ fontSize: 12, color: "#8b5a35" }}>LIVE TRIP SHARING</span>
      </header>
      {error && <p role="status" style={{ background: "#fff", padding: 16, borderRadius: 14 }}>{error}</p>}
      {trip && <>
        <h1 style={{ fontSize: 23, marginBottom: 8 }}>Live trip location</h1>
        <p style={{ color: "#75685f", marginTop: 0 }}>Booking {trip.bookingCode} · {trip.status.replaceAll("_", " ")}</p>
        <div style={{ background: "#fff", padding: 16, borderRadius: 18, marginBottom: 14 }}>
          <b>Pickup</b><p>{trip.pickup}</p><b>Drop</b><p>{trip.dropoff}</p>
          {trip.location ? <>
            <p style={{ fontSize: 13, color: "#75685f" }}>Latest location: {trip.location.lat.toFixed(5)}, {trip.location.lng.toFixed(5)}</p>
            <iframe title="Live Hero location map" width="100%" height="360" style={{ border: 0, borderRadius: 12 }}
              src={"https://maps.google.com/maps?q=" + trip.location.lat + "," + trip.location.lng + "&z=15&output=embed"} loading="lazy" />
            <a href={"https://www.google.com/maps?q=" + trip.location.lat + "," + trip.location.lng} target="_blank" rel="noreferrer">Open location in Maps</a>
          </> : <p>Waiting for the Hero's first live location update…</p>}
          <p style={{ fontSize: 11, color: "#8a8179" }}>Updated {updated}. This page refreshes automatically.</p>
        </div>
      </>}
      {!trip && !error && <p>Loading live trip…</p>}
      <p style={{ fontSize: 12, color: "#8a8179" }}>This private link expires after 24 hours. No QORZ account is required.</p>
    </section>
  </main>;
}
