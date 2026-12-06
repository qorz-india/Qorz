"use client";

import { useEffect, useState } from "react";
import type { ReactNode } from "react";
import { supabase } from "@/lib/supabase";
import { DEFAULT_QORZ_FARE_CARD } from "@/lib/qorz-fares";
import type { QorzFareCard } from "@/lib/qorz-fares";
import { RefreshCw, Save } from "lucide-react";

const cloneDefaults = () => JSON.parse(JSON.stringify(DEFAULT_QORZ_FARE_CARD)) as QorzFareCard;
const vehicleLabel = (value: string) => value === "MPV" ? "MPV / Ertiga" : value === "SUV" ? "SUV / Crysta" : value;

export default function FareCardSettings() {
  const [card, setCard] = useState<QorzFareCard>(cloneDefaults);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");

  async function load() {
    setBusy(true);
    setMessage("");
    try {
      const { data: { session } } = await supabase.auth.getSession();
      const response = await fetch("/api/admin/business-settings", {
        headers: { Authorization: "Bearer " + (session?.access_token || "") },
        cache: "no-store",
      });
      const result = await response.json();
      if (!response.ok) throw new Error(result.error || "Could not load fare card.");
      setCard({ ...cloneDefaults(), ...(result.settings?.fare_card || {}) } as QorzFareCard);
      setMessage("Fare card loaded. Existing published rates are retained until you save a change.");
    } catch (error) {
      setMessage(error instanceof Error ? error.message : "Could not load fare card.");
    } finally {
      setBusy(false);
    }
  }

  useEffect(() => { void load(); }, []);

  function valueAt(path: string): number {
    return path.split(".").reduce((value: any, key) => value?.[key], card as any) ?? 0;
  }

  function update(path: string, value: number) {
    setCard(current => {
      const next = JSON.parse(JSON.stringify(current)) as any;
      const parts = path.split(".");
      const last = parts.pop()!;
      const target = parts.reduce((node: any, key) => node[key], next);
      target[last] = value;
      return next;
    });
  }

  function input(label: string, path: string, step = 1) {
    return <label key={path} style={{ display: "grid", gap: 5, fontSize: 12, margin: "8px 0" }}>
      {label}
      <input className="admin-input" type="number" min="0" step={step} value={valueAt(path)} onChange={event => update(path, Number(event.target.value))} />
    </label>;
  }

  async function save() {
    setBusy(true);
    setMessage("");
    try {
      const { data: { session } } = await supabase.auth.getSession();
      const response = await fetch("/api/admin/business-settings", {
        method: "POST",
        headers: { "Content-Type": "application/json", Authorization: "Bearer " + (session?.access_token || "") },
        body: JSON.stringify({ action: "save_setting", key: "fare_card", value: card }),
      });
      const result = await response.json();
      if (!response.ok) throw new Error(result.error || "Could not save fare card.");
      setMessage("Central fare card saved. Customer and Hero quote/final-bill calculations will use these rates after their next refresh.");
    } catch (error) {
      setMessage(error instanceof Error ? error.message : "Could not save fare card.");
    } finally {
      setBusy(false);
    }
  }

  const panel = { display: "grid", gridTemplateColumns: "repeat(auto-fit,minmax(min(100%,180px),1fr))", gap: 12 } as const;
  const section = (title: string, description: string, children: ReactNode) => <section className="admin-panel" style={{ gridColumn: "1/-1" }}><div className="admin-panel-head"><div><h3>{title}</h3><p>{description}</p></div></div><div style={panel}>{children}</div></section>;

  return <div className="admin-content-grid" style={{ display: "grid", gridTemplateColumns: "1fr", gap: 14, marginTop: 16 }}>
    <section className="admin-panel" style={{ gridColumn: "1/-1" }}>
      <div className="admin-panel-head"><div><h3>Central Fare Card</h3><p>One rate card for Customer quotes and Hero trip bills. Rates below start with the current values already in the app.</p></div><button className="admin-outline" disabled={busy} onClick={() => void load()}><RefreshCw size={14}/> Reload</button></div>
      <p className="admin-analytics-footnote">Save changes only after reviewing the complete rate card. Every amount is in INR. Toll and parking remain actuals where applicable.</p>
    </section>
    {section("City Auto", "Minimum fare, included distance and night multiplier.", <>
      {input("Minimum fare (₹)", "cityAuto.min")}
      {input("Included KM", "cityAuto.includedKm", 0.1)}
      {input("Extra per KM (₹)", "cityAuto.perKm", 0.1)}
      {input("Night multiplier", "cityAuto.nightMultiplier", 0.1)}
      {input("Night start hour (0–23)", "cityAuto.nightStartHour")}
    </>)}
    {section("City Cab", "Minimum fare includes the configured initial kilometres. AC and Non-AC rates are separate.", <>
      {(["Hatchback","Sedan","Ertiga","Crysta"] as const).flatMap(vehicle => [
        input(vehicle + " minimum fare (₹)", "cityCab." + vehicle + ".min"),
        input(vehicle + " included KM", "cityCab." + vehicle + ".includedKm", 0.1),
        input(vehicle + " Non-AC / KM (₹)", "cityCab." + vehicle + ".nonAc", 0.1),
        input(vehicle + " AC / KM (₹)", "cityCab." + vehicle + ".ac", 0.1),
      ])}
      {input("Night charge start hour", "cityCabNight.startHour")}
      {input("Night charge (₹)", "cityCabNight.charge", 0.1)}
    </>)}
    {section("Outstation Cab", "One-way per-kilometre rate and driver allowance.", <>
      {(["Hatchback","Sedan","Ertiga","Crysta"] as const).flatMap(vehicle => [
        input(vehicle + " one-way / KM (₹)", "outstationCab." + vehicle + ".one", 0.1),
        input(vehicle + " round-trip / KM (₹)", "outstationCab." + vehicle + ".round", 0.1),
        input(vehicle + " driver allowance (₹)", "outstationCab." + vehicle + ".bata", 0.1),
      ])}
    </>)}
    {section("City Rental", "Package fare, included hours/KM, and extra usage rates.", <>
      {(["Hatchback","Sedan","MPV","SUV"] as const).flatMap(vehicle => [
        input(vehicle + " 4h / 40km package (₹)", "cityRental." + vehicle + ".fares.0"),
        input(vehicle + " 8h / 80km package (₹)", "cityRental." + vehicle + ".fares.1"),
        input(vehicle + " 12h / 120km package (₹)", "cityRental." + vehicle + ".fares.2"),
        input(vehicle + " extra KM (₹)", "cityRental." + vehicle + ".extraKm", 0.1),
        input(vehicle + " extra hour (₹)", "cityRental." + vehicle + ".extraHour", 0.1),
      ])}
      {([0,1,2] as const).flatMap(index => [
        input("Package " + (index + 1) + " included hours", "cityRentalPackages." + index + ".hours", 0.5),
        input("Package " + (index + 1) + " included KM", "cityRentalPackages." + index + ".km", 0.5),
      ])}
    </>)}
    {section("Outstation Rental", "Minimum billable distance is 300 KM per day; driver allowance is per day.", <>
      {(["Hatchback","Sedan","Ertiga","MPV","Crysta","SUV"] as const).flatMap(vehicle => [
        input(vehicleLabel(vehicle) + " per KM (₹)", "outstationRental." + vehicle + ".perKm", 0.1),
        input(vehicleLabel(vehicle) + " driver allowance / day (₹)", "outstationRental." + vehicle + ".driverAllowance", 0.1),
      ])}
    </>)}
    {section("Driver Booking", "City and outstation driver booking rates.", <>
      {input("City round-trip base (₹)", "driverCity.roundTripBase")}
      {input("City one-way base (₹)", "driverCity.oneWayBase")}
      {input("Included hours", "driverCity.includedHours", 0.5)}
      {input("Extra hour (₹)", "driverCity.extraHour", 0.1)}
      {input("Outstation one-way base up to included KM (₹)", "driverOutstation.oneWayBase")}
      {input("Outstation included KM", "driverOutstation.includedKm", 0.5)}
      {input("Outstation extra KM (₹)", "driverOutstation.extraKm", 0.1)}
      {input("One-day round-trip (₹)", "driverOutstation.oneDayRoundTrip")}
      {input("Multi-day per day (₹)", "driverOutstation.multiDayRate")}
    </>)}
    {section("Waiting Charge", "Waiting starts after the free waiting period.", <>
      {input("Free waiting minutes", "waiting.freeMinutes", 0.5)}
      {input("Charge per minute (₹)", "waiting.perMinute", 0.1)}
    </>)}
    <section className="admin-panel" style={{ gridColumn: "1/-1" }}>
      <button className="admin-primary" disabled={busy} onClick={() => void save()}><Save size={15}/> Save central fare card</button>
      {message && <p className="admin-message" style={{ marginTop: 10 }}>{message}</p>}
    </section>
  </div>;
}
