"use client";

import { useCallback, useEffect, useState } from "react";
import { supabase } from "@/lib/supabase";
import { Check, RefreshCw, ShieldCheck } from "lucide-react";

type Application = {
  user_id: string; full_name: string | null; phone: string | null; email: string | null;
  partner_type: string | null; application_status: string; approval_status: string;
  profile_details: Record<string, any> | null; rejection_reason: string | null; created_at: string;
};
type Driver = {
  user_id: string; driver_type: string; approval_status: string; created_at: string;
  full_name: string | null; phone: string | null; vehicle_type: string | null;
  vehicle_number: string | null; gear_type: string | null; license_number: string | null;
  is_blocked: boolean; is_online: boolean; is_active: boolean;
  date_of_birth?: string | null; license_name?: string | null; license_classes?: string[] | null;
  present_address?: string | null; address_pincode?: string | null; family_contacts?: any;
  profile_photo_path?: string | null; license_front_path?: string | null; license_back_path?: string | null;
  rc_document_path?: string | null; bank_proof_path?: string | null; document_review?: Record<string, any> | null;
};
type View = "applications" | "approved" | "rejected" | "blocked";

export default function PartnerManagement() {
  const [applications, setApplications] = useState<Application[]>([]);
  const [drivers, setDrivers] = useState<Driver[]>([]);
  const [view, setView] = useState<View>("applications");
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState("");
  const [message, setMessage] = useState("");

  const refresh = useCallback(async () => {
    setLoading(true);
    const [a, d] = await Promise.all([
      supabase.from("partner_applications").select("user_id,full_name,phone,email,partner_type,application_status,approval_status,profile_details,rejection_reason,created_at").order("created_at", { ascending: false }).limit(500),
      supabase.from("driver_profiles").select("user_id,driver_type,approval_status,created_at,full_name,phone,vehicle_type,vehicle_number,gear_type,license_number,is_blocked,is_online,is_active,date_of_birth,license_name,license_classes,present_address,address_pincode,family_contacts,profile_photo_path,license_front_path,license_back_path,rc_document_path,bank_proof_path,document_review").order("created_at", { ascending: false }).limit(500)
    ]);
    if (a.error || d.error) setMessage(a.error?.message || d.error?.message || "Could not load partner records.");
    setApplications((a.data || []) as Application[]);
    setDrivers((d.data || []) as Driver[]);
    setLoading(false);
  }, []);

  useEffect(() => { void refresh(); }, [refresh]);

  async function decide(driver: Driver, status: "approved" | "rejected", directOverride = false) {
    let reason: string | null = null;
    if (status === "rejected") {
      const entered = window.prompt("Reason for rejecting this application (optional):", "");
      if (entered === null) return;
      reason = entered.trim() || null;
    } else if (directOverride) {
      if (!window.confirm("ADMIN DIRECT APPROVAL\n\nApprove this partner even if documents are missing or not verified? Their account will become ACTIVE and eligible to receive bookings. This override is recorded as an admin decision.")) return;
    } else {
      const { data: kyc, error: kycError } = await supabase.from("driver_profiles")
        .select("driver_type,profile_photo_path,license_front_path,license_back_path,rc_document_path,bank_proof_path,document_review")
        .eq("user_id", driver.user_id).maybeSingle();
      if (kycError || !kyc) { setMessage(kycError?.message || "Partner KYC record not found."); return; }
      const fields = (kyc.document_review as any)?.fields || {};
      const required = ["profilePhoto", "licenseFront", "licenseBack"];
      if (kyc.driver_type === "cab_driver") required.push("rcDocument", "bankProof");
      const missing = required.filter(key => {
        const path = key === "profilePhoto" ? kyc.profile_photo_path : key === "licenseFront" ? kyc.license_front_path : key === "licenseBack" ? kyc.license_back_path : key === "rcDocument" ? kyc.rc_document_path : kyc.bank_proof_path;
        return !path || fields[key] !== "verified";
      });
      if (missing.length) { setMessage("Cannot approve yet. Use Admin Direct Approve only when you intentionally accept missing/unverified documents. Missing: " + missing.join(", ")); return; }
      if (!window.confirm("All mandatory documents are verified. Approve this partner and allow online trips?")) return;
    }
    setSaving(driver.user_id);
    try {
      const { data: sessionData } = await supabase.auth.getSession();
      const response = await fetch("/api/admin/partner-approval", {
        method: "POST",
        headers: { "Content-Type": "application/json", Authorization: `Bearer ${sessionData.session?.access_token || ""}` },
        body: JSON.stringify({ userId: driver.user_id, status, reason, directOverride })
      });
      const result = await response.json();
      if (!response.ok) throw new Error(result.error || "Partner approval update failed.");
      setMessage(result.message || (status === "approved" ? "Partner approved successfully." : "Application rejected."));
      await refresh();
    } catch (e) {
      setMessage(e instanceof Error ? e.message : "Could not update partner approval.");
    } finally {
      setSaving("");
    }
  }

  async function toggleActive(driver: Driver) {
    const next = !driver.is_active;
    const reason = next ? null : (window.prompt("Reason for making this partner inactive (for example: licence missing/expired, vehicle details incomplete):", "Documents incomplete") ?? null);
    if (!next && reason === null) return;
    if (!window.confirm(next
      ? "Activate this partner account? They can go online if approved and wallet rules allow."
      : "Make this partner INACTIVE? They will be forced offline and cannot go online until reactivated.")) return;
    setSaving(driver.user_id);
    const { error } = await supabase.from("driver_profiles").update({
      is_active: next,
      deactivation_reason: reason,
      is_online: next ? driver.is_online : false,
      last_seen_at: new Date().toISOString()
    }).eq("user_id", driver.user_id);
    if (error) setMessage(error.message);
    else { setMessage(next ? "Partner account activated in Supabase." : "Partner account made inactive and forced offline."); await refresh(); }
    setSaving("");
  }

  async function toggleBlock(driver: Driver) {
    const next = !driver.is_blocked;
    if (!window.confirm(next ? "Temporarily block this partner?" : "Unblock this partner?")) return;
    setSaving(driver.user_id);
    const { error } = await supabase.from("driver_profiles").update({ is_blocked: next, blocked_at: next ? new Date().toISOString() : null }).eq("user_id", driver.user_id);
    if (error) setMessage(error.message);
    else { setMessage(next ? "Partner blocked." : "Partner unblocked."); await refresh(); }
    setSaving("");
  }

  async function editApplication(app: Application) {
    const full_name = window.prompt("Applicant full name", app.full_name || "");
    if (full_name === null) return;
    const phone = window.prompt("Mobile number", app.phone || "");
    if (phone === null) return;
    const email = window.prompt("Email address", app.email || "");
    if (email === null) return;
    const type = window.prompt("Partner type (cab_driver / spare_driver)", app.partner_type || "cab_driver");
    if (type === null) return;
    const partner_type = type.trim().toLowerCase();
    if (partner_type && !["cab_driver", "spare_driver"].includes(partner_type)) { setMessage("Partner type must be cab_driver or spare_driver."); return; }
    setSaving(app.user_id);
    const { error } = await supabase.from("partner_applications").update({
      full_name: full_name.trim() || null, phone: phone.trim() || null,
      email: email.trim().toLowerCase() || null, partner_type: partner_type || null,
      updated_at: new Date().toISOString()
    }).eq("user_id", app.user_id);
    if (error) setMessage(error.message);
    else { setMessage("Partner application updated in Supabase."); await refresh(); }
    setSaving("");
  }

  async function editDriver(driver: Driver) {
    const full_name = window.prompt("Driver full name", driver.full_name || "");
    if (full_name === null) return;
    const phone = window.prompt("Phone number", driver.phone || "");
    if (phone === null) return;
    const vehicle_type = window.prompt("Vehicle type", driver.vehicle_type || "");
    if (vehicle_type === null) return;
    const vehicle_number = window.prompt("Vehicle number", driver.vehicle_number || "");
    if (vehicle_number === null) return;
    const gear_type = window.prompt("Gear type (Manual / Automatic)", driver.gear_type || "");
    if (gear_type === null) return;
    const license_number = window.prompt("Driving licence number", driver.license_number || "");
    if (license_number === null) return;
    setSaving(driver.user_id);
    const patch = { full_name: full_name.trim() || null, phone: phone.trim() || null, vehicle_type: vehicle_type.trim() || null, vehicle_number: vehicle_number.trim() || null, gear_type: gear_type.trim() || null, license_number: license_number.trim() || null };
    const { error } = await supabase.from("driver_profiles").update(patch).eq("user_id", driver.user_id);
    if (error) setMessage(error.message);
    else { setMessage("Driver profile saved to Supabase."); await refresh(); }
    setSaving("");
  }


  async function reviewKyc(driver: Driver) {
    // Open one review tab synchronously from the button click so mobile browsers
    // do not block signed-document links after the asynchronous API request.
    const reviewWindow = window.open("", "_blank");
    setSaving(driver.user_id);
    try {
      const { data: sessionData } = await supabase.auth.getSession();
      const response = await fetch("/api/admin/partner-documents", {
        method: "POST",
        headers: { "Content-Type": "application/json", Authorization: `Bearer ${sessionData.session?.access_token || ""}` },
        body: JSON.stringify({ userId: driver.user_id })
      });
      const result = await response.json();
      if (!response.ok) throw new Error(result.error || "Could not load KYC documents.");
      const p = result.profile || {};
      const docs = result.documents || {};
      const labels: Record<string,string> = { profilePhoto:"Camera selfie", aadhaarFront:"Masked Aadhaar front", aadhaarBack:"Masked Aadhaar back", panCard:"PAN card", licenseFront:"Driving Licence front", licenseBack:"Driving Licence back", bankAccount:"Bank account and IFSC", rcDocument:"Vehicle RC", vehicleInsurance:"Vehicle insurance", fitnessCertificate:"Fitness certificate", roadTax:"Road tax", vehiclePermit:"Permit", policeVerification:"Police verification (optional)", medicalFitness:"Medical fitness (optional)" };
      const htmlEscapes: Record<string, string> = { "&":"&amp;", "<":"&lt;", ">":"&gt;", '"':"&quot;", "'":"&#39;" };
      const escapeHtml = (value: unknown) => String(value ?? "—").replace(/[&<>"']/g, char => htmlEscapes[char] || char);
      const details = [
        ["Name", p.full_name], ["DOB", p.date_of_birth], ["DL name", p.license_name],
        ["DL number", p.license_number], ["DL classes", (p.license_classes || []).join(", ")],
        ["Address", p.present_address], ["PIN", p.address_pincode],
        ["Family contacts", JSON.stringify(p.family_contacts || [])],
        ["Vehicle / gear", p.vehicle_type || p.gear_type], ["Vehicle number", p.vehicle_number],
        ["Masked Aadhaar", p.aadhaar_masked_last4 ? "XXXX XXXX " + p.aadhaar_masked_last4 : "Not recorded"],
        ["PAN", p.pan_masked || "Not recorded"],
        ["Bank account holder", p.bank_account_holder || "Not recorded"],
        ["Bank account", p.bank_account_last4 ? "•••• " + p.bank_account_last4 : "Not recorded"],
        ["IFSC", p.bank_ifsc || "Not recorded"],
        ["Identity verification", p.identity_verification_status || "pending"],
        ["Name match", p.identity_name_match_status || "pending"],
        ["Face match", (p.identity_face_match_status || "pending") + (p.identity_face_match_score == null ? "" : " · " + p.identity_face_match_score + "%")],
        ["Vehicle documents", p.vehicle_documents_status || "not_required"],
        ["Activation deposit", p.first_activation_deposit_status || "not_paid"]
      ];
      const detailRows = details.map(([label,value]) => `<tr><th>${escapeHtml(label)}</th><td>${escapeHtml(value)}</td></tr>`).join("");
      const documentRows = Object.entries(labels).map(([key,label]) => {
        if (key === "bankAccount") return `<tr><th>${escapeHtml(label)}</th><td>${escapeHtml(p.bank_account_holder || "Name missing")} · ${escapeHtml(p.bank_account_last4 ? "•••• " + p.bank_account_last4 : "Account missing")} · ${escapeHtml(p.bank_ifsc || "IFSC missing")}</td></tr>`;
        const href = docs[key];
        return `<tr><th>${escapeHtml(label)}</th><td>${href ? `<a href="${escapeHtml(href)}" target="_blank" rel="noopener noreferrer">Open document</a>` : "Not uploaded"}</td></tr>`;
      }).join("");
      if (reviewWindow && !reviewWindow.closed) {
        reviewWindow.document.write(`<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><title>QORZ Partner KYC Review</title><style>body{font:16px Arial,sans-serif;max-width:760px;margin:24px auto;padding:0 16px;color:#29231f}h1{color:#f47716}table{width:100%;border-collapse:collapse;margin:16px 0 28px}th,td{text-align:left;padding:12px;border-bottom:1px solid #eadfd5;vertical-align:top}th{width:38%;color:#66564a}a{color:#b94b00;font-weight:600}</style></head><body><h1>QORZ Partner KYC Review</h1><p>Review each document link below. Return to the Admin tab to mark each mandatory document as verified, rejected, or pending.</p><h2>Partner details</h2><table>${detailRows}</table><h2>Uploaded documents</h2><table>${documentRows}</table></body></html>`);
        reviewWindow.document.close();
      } else {
        setMessage("Your browser blocked the KYC review tab. Allow pop-ups for the QORZ Admin site and try again.");
        return;
      }
      const review: Record<string, any> = { ...(p.document_review || {}), fields: { ...((p.document_review || {}).fields || {}) } };
      const cabDriver = p.driver_type !== "spare_driver";
      const vehicleKeys = new Set(["rcDocument","vehicleInsurance","fitnessCertificate","roadTax","vehiclePermit"]);
      const optionalKeys = new Set(["policeVerification","medicalFitness"]);
      for (const [key,label] of Object.entries(labels)) {
        if (optionalKeys.has(key) || (!cabDriver && vehicleKeys.has(key))) continue;
        const choice = window.prompt(`${label}: enter verified, rejected, or pending`, review.fields[key] || "pending");
        if (choice === null) return;
        const normalized = choice.trim().toLowerCase();
        if (!["verified","rejected","pending"].includes(normalized)) { setMessage("Use only verified, rejected, or pending."); return; }
        const saveResponse = await fetch("/api/admin/hero-kyc-review", {
          method: "POST",
          headers: { "Content-Type": "application/json", Authorization: `Bearer ${sessionData.session?.access_token || ""}` },
          body: JSON.stringify({ userId: driver.user_id, action: "document", document_key: key, status: normalized })
        });
        const saveResult = await saveResponse.json();
        if (!saveResponse.ok) throw new Error(saveResult.error || "Could not save document review.");
        review.fields[key] = normalized;
      }

      const aadhaarName = window.prompt("Enter the exact name printed on Aadhaar:");
      if (aadhaarName === null) return;
      const panName = window.prompt("Enter the exact name printed on PAN:");
      if (panName === null) return;
      const licenceName = window.prompt("Enter the exact name printed on Driving Licence:");
      if (licenceName === null) return;
      const faceRaw = window.prompt("Enter face-match score from 0 to 100. Leave blank if the image is unclear and needs Admin Review.", "");
      if (faceRaw === null) return;
      const faceScore = faceRaw.trim() === "" ? null : Number(faceRaw);
      if (faceScore !== null && (!Number.isFinite(faceScore) || faceScore < 0 || faceScore > 100)) {
        setMessage("Face-match score must be between 0 and 100.");
        return;
      }
      const identityResponse = await fetch("/api/admin/hero-kyc-review", {
        method: "POST",
        headers: { "Content-Type": "application/json", Authorization: `Bearer ${sessionData.session?.access_token || ""}` },
        body: JSON.stringify({ userId: driver.user_id, action: "identity", aadhaar_name: aadhaarName, pan_name: panName, driving_licence_name: licenceName, face_match_score: faceScore })
      });
      const identityResult = await identityResponse.json();
      if (!identityResponse.ok) throw new Error(identityResult.error || "Identity review failed.");

      if (identityResult.identity_status === "admin_review") {
        const manualApprove = window.confirm("Identity needs Admin Review. This is NOT an automatic rejection. Have you manually confirmed the Hero's identity and that the three document names match exactly?");
        if (!manualApprove) {
          setMessage(identityResult.review_reason || "Identity is waiting for Admin Review.");
          await refresh();
          return;
        }
        const manualResponse = await fetch("/api/admin/hero-kyc-review", {
          method: "POST",
          headers: { "Content-Type": "application/json", Authorization: `Bearer ${sessionData.session?.access_token || ""}` },
          body: JSON.stringify({ userId: driver.user_id, action: "identity_admin_decision", decision: "approve", aadhaar_name: aadhaarName, pan_name: panName, driving_licence_name: licenceName })
        });
        const manualResult = await manualResponse.json();
        if (!manualResponse.ok) throw new Error(manualResult.error || "Manual identity review failed.");
      }

      if (cabDriver) {
        const rcExpiry = window.prompt("RC expiry date (YYYY-MM-DD):", p.rc_expiry_date || "");
        if (rcExpiry === null) return;
        const insuranceExpiry = window.prompt("Insurance expiry date (YYYY-MM-DD):", p.insurance_expiry_date || "");
        if (insuranceExpiry === null) return;
        const fitnessExpiry = window.prompt("Fitness Certificate expiry date (YYYY-MM-DD):", p.fitness_expiry_date || "");
        if (fitnessExpiry === null) return;
        const roadTaxExpiry = window.prompt("Road Tax expiry date (YYYY-MM-DD):", p.road_tax_expiry_date || "");
        if (roadTaxExpiry === null) return;
        const permitExpiry = window.prompt("Permit expiry date (YYYY-MM-DD):", p.permit_expiry_date || "");
        if (permitExpiry === null) return;
        const vehicleResponse = await fetch("/api/admin/hero-kyc-review", {
          method: "POST",
          headers: { "Content-Type": "application/json", Authorization: `Bearer ${sessionData.session?.access_token || ""}` },
          body: JSON.stringify({ userId: driver.user_id, action: "vehicle", rc_expiry_date: rcExpiry, insurance_expiry_date: insuranceExpiry, fitness_expiry_date: fitnessExpiry, road_tax_expiry_date: roadTaxExpiry, permit_expiry_date: permitExpiry })
        });
        const vehicleResult = await vehicleResponse.json();
        if (!vehicleResponse.ok) throw new Error(vehicleResult.error || "Vehicle document review failed.");
      }
      const approveResponse = await fetch("/api/admin/hero-kyc-review", {
        method: "POST",
        headers: { "Content-Type": "application/json", Authorization: `Bearer ${sessionData.session?.access_token || ""}` },
        body: JSON.stringify({ userId: driver.user_id, action: "approve" })
      });
      const approveResult = await approveResponse.json();
      if (!approveResponse.ok) throw new Error(approveResult.error || "KYC approval failed.");
      setMessage(approveResult.message || "Hero KYC approved.");
      await refresh();
    } catch (e) {
      if (reviewWindow && !reviewWindow.closed) reviewWindow.close();
      setMessage(e instanceof Error ? e.message : "KYC review failed.");
    } finally { setSaving(""); }
  }

  async function deletePartnerAccount(userId: string, displayName: string) {
    const confirmation = window.prompt(`This permanently deletes the partner login, application, driver profile, wallet, and seat-share records. Type DELETE to confirm deleting ${displayName}:`, "");
    if (confirmation !== "DELETE") { if (confirmation !== null) setMessage("Deletion cancelled. Type DELETE exactly to confirm."); return; }
    setSaving(userId);
    try {
      const { data: sessionData } = await supabase.auth.getSession();
      const response = await fetch("/api/admin/accounts", { method: "POST", headers: { "Content-Type": "application/json", Authorization: `Bearer ${sessionData.session?.access_token || ""}` }, body: JSON.stringify({ userId, accountType: "partner" }) });
      const result = await response.json();
      if (!response.ok) setMessage(result.error || "Partner account deletion failed.");
      else { setMessage(result.message || "Partner account deleted."); await refresh(); }
    } catch { setMessage("Could not contact the account deletion service. No success was reported."); }
    setSaving("");
  }

  const pending = applications.filter(x => x.approval_status === "pending");
  const visibleDrivers = drivers.filter(d => view === "approved" ? d.approval_status === "approved" && !d.is_blocked : view === "rejected" ? d.approval_status === "rejected" : d.is_blocked);
  const tabs: { id: View; label: string; count: number }[] = [
    { id: "applications", label: "Pending applications", count: pending.length },
    { id: "approved", label: "Approved drivers", count: drivers.filter(d => d.approval_status === "approved" && !d.is_blocked).length },
    { id: "rejected", label: "Rejected", count: drivers.filter(d => d.approval_status === "rejected").length },
    { id: "blocked", label: "Blocked", count: drivers.filter(d => d.is_blocked).length }
  ];

  return <div className="admin-panel admin-full-panel">
    <div className="admin-panel-head">
      <div><h3>Drivers & partners</h3><p>Review partner signups. Use Manual Approve (Testing) to approve a profile even when documents are missing; use KYC verified approval only after all required documents are verified.</p></div>
      <span className="admin-count">{applications.length} signups</span>
    </div>
    {message && <p className="admin-message">{message}</p>}
    <div className="admin-actions" style={{ padding: "0 22px 18px", flexWrap: "wrap" }}>
      {tabs.map(tab => <button key={tab.id} className={view === tab.id ? "admin-primary" : "admin-outline"} onClick={() => setView(tab.id)}>{tab.label} · {tab.count}</button>)}
      <button className="admin-outline" onClick={() => void refresh()} disabled={loading}><RefreshCw size={16}/> Refresh</button>
    </div>
    {view === "applications" ? <div className="admin-table-wrap"><table>
      <thead><tr><th>Applicant</th><th>Contact</th><th>Partner type</th><th>Signup date</th><th>Application progress</th><th>Decision</th></tr></thead>
      <tbody>{pending.map(app => {
        const driver = drivers.find(d => d.user_id === app.user_id);
        return <tr key={app.user_id}>
          <td><b>{app.full_name || "Partner applicant"}</b><small className="admin-subcell">{app.user_id.slice(0, 12)}…</small></td>
          <td>{app.phone || "—"}<small className="admin-subcell">{app.email || "Email unavailable"}</small></td>
          <td>{app.partner_type === "cab_driver" ? "Cab Driver" : app.partner_type === "spare_driver" ? "Spare Driver" : "Not selected yet"}</td>
          <td>{new Date(app.created_at).toLocaleDateString("en-IN")}</td>
          <td><span className={ "admin-status " + (driver || app.application_status === "profile_submitted" ? "status-approved" : "status-pending")}>{driver || app.application_status === "profile_submitted" ? "Profile submitted" : "Account created · Profile pending"}</span></td>
          <td><div className="admin-actions"><button className="admin-outline" disabled={saving === app.user_id} onClick={() => void editApplication(app)}>Edit application</button>{driver ? <><button className="admin-outline" disabled={saving === driver.user_id} onClick={() => void decide(driver, "approved")}><Check size={15}/> Approve (KYC verified)</button><button className="admin-primary" style={{fontWeight:800,border:"2px solid #b94b00"}} disabled={saving === driver.user_id} onClick={() => void decide(driver, "approved", true)}>Manual Approve (Testing)</button><button className="admin-outline" disabled={saving === driver.user_id} onClick={() => void decide(driver, "rejected")}>Reject</button></> : <small className="admin-subcell">Profile not submitted — partner must complete KYC before approval.</small>}<button className="admin-outline" disabled={saving === app.user_id} onClick={() => void deletePartnerAccount(app.user_id, app.full_name || app.phone || "this applicant")}>Delete account</button></div></td>
        </tr>;
      })}</tbody>
    </table>{pending.length === 0 && <div className="admin-empty">No pending partner signups.</div>}</div> :
    <div className="admin-table-wrap"><table>
      <thead><tr><th>Driver</th><th>Mobile</th><th>Partner type</th><th>Vehicle / Gear</th><th>Joined</th><th>Availability</th><th>Controls</th></tr></thead>
      <tbody>{visibleDrivers.map(driver => <tr key={driver.user_id}>
        <td><b>{driver.full_name || "QORZ Partner"}</b><small className="admin-subcell">{driver.user_id.slice(0, 12)}…</small></td>
        <td>{driver.phone || "—"}</td><td>{driver.driver_type === "cab_driver" ? "Cab Driver" : "Spare Driver"}</td>
        <td>{driver.vehicle_type || driver.gear_type || "—"} {driver.vehicle_number || ""}</td>
        <td>{new Date(driver.created_at).toLocaleDateString("en-IN")}</td>
        <td><span className={"admin-status " + (driver.is_online ? "status-approved" : "status-pending")}>{driver.is_online ? "Online" : "Offline"}</span></td>
        <td><div className="admin-actions">
          {driver.approval_status !== "approved" && <button className="admin-outline" disabled={saving === driver.user_id} onClick={() => void decide(driver, "approved")}>Approve</button>}
          <button className="admin-outline" disabled={saving === driver.user_id} onClick={() => void reviewKyc(driver)}>Review KYC</button><button className="admin-outline" disabled={saving === driver.user_id} onClick={() => void editDriver(driver)}>Edit</button>
          <button className="admin-outline" disabled={saving === driver.user_id} onClick={() => void toggleActive(driver)}>{driver.is_active ? "Set inactive" : "Activate account"}</button>
          <button className="admin-outline" disabled={saving === driver.user_id} onClick={() => void toggleBlock(driver)}>{driver.is_blocked ? "Unblock" : "Block"}</button>
          <button className="admin-outline" disabled={saving === driver.user_id} onClick={() => void deletePartnerAccount(driver.user_id, driver.full_name || driver.phone || "this partner")}>Delete account</button>
        </div></td>
      </tr>)}</tbody>
    </table>{visibleDrivers.length === 0 && <div className="admin-empty">No partners in this list yet.</div>}</div>}
    <div className="admin-panel-head" style={{ padding: "24px 22px 12px" }}><div><h3>All submitted driver profiles</h3><p>Full partner roster with approval status.</p></div><span className="admin-count">{drivers.length} profiles</span></div>
    <div className="admin-table-wrap"><table><thead><tr><th>Driver</th><th>Type</th><th>Vehicle</th><th>Licence</th><th>Approval</th><th>Documents</th><th>Account status</th><th>Account controls</th></tr></thead><tbody>
      {drivers.map(d => <tr key={d.user_id}><td><b>{d.full_name || "Driver"}</b><small className="admin-subcell">{d.phone || d.user_id.slice(0, 12) + "…"}</small></td><td>{d.driver_type === "cab_driver" ? "Cab Driver" : "Spare Driver"}</td><td>{d.vehicle_type || d.gear_type || "—"} {d.vehicle_number || ""}</td><td>{d.license_number || "Not supplied"}</td><td><span className="admin-status">{d.approval_status}</span></td><td>{!d.license_number ? "Licence missing" : d.driver_type === "cab_driver" && (!d.vehicle_type || !d.vehicle_number) ? "Vehicle details incomplete" : "Documents entered"}</td><td><span className={"admin-status " + (d.is_active ? "status-approved" : "status-blocked")}>{d.is_active ? "Active" : "Inactive"}</span>{d.is_blocked ? <small className="admin-subcell">Blocked</small> : null}</td><td><div className="admin-actions"><button className="admin-outline" disabled={saving === d.user_id} onClick={() => void reviewKyc(d)}>Review KYC</button><button className="admin-outline" disabled={saving === d.user_id} onClick={() => void editDriver(d)}>Edit</button><button className="admin-outline" disabled={saving === d.user_id} onClick={() => void toggleActive(d)}>{d.is_active ? "Set inactive" : "Activate"}</button><button className="admin-outline" disabled={saving === d.user_id} onClick={() => void deletePartnerAccount(d.user_id, d.full_name || d.phone || "this partner")}>Delete account</button></div></td></tr>)}
    </tbody></table>{drivers.length === 0 && <div className="admin-empty">No driver profiles submitted. Partner account signups still appear above until they complete their profile.</div>}</div>
  </div>;
}
