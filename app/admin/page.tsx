"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { supabase } from "@/lib/supabase";
import { Capacitor } from "@capacitor/core";
import {
  Activity, ArrowDownRight, ArrowUpRight, BadgeCheck, Bell, CarFront, Check, Wallet, RadioTower, MapPin,
  ChevronDown, CircleAlert, ClipboardList, Clock3, Download, LayoutDashboard,
  LogOut, Menu, RefreshCw, Search, ShieldCheck, Users, X
} from "lucide-react";
import "./admin.css";
import PartnerManagement from "./PartnerManagement";
import AdminBusinessSettings from "./BusinessSettings";
import FareCardSettings from "./FareCardSettings";
import AdminOperations from "./Operations";

const displayVehicleName = (value?: string | null) => {
  if (!value) return value;
  const normalized = value.trim().toLowerCase();
  return normalized === "innova" || normalized === "innova crysta" ? "Crysta (SUV)" : value;
};

type Booking = {
  id: string; booking_code: string; user_id: string; service_type: string;
  vehicle_type: string | null; pickup: string; dropoff: string | null;
  scheduled_at: string | null; estimated_fare: number; status: string;
  created_at: string; booking_details: Record<string, any> | null;
  assigned_driver_id: string | null; assigned_at: string | null; payment_amount: number; payment_status: string; payment_method: string | null; payment_notes: string | null; payment_updated_at: string | null;
};
type Customer = { id: string; full_name: string; phone: string | null; is_blocked: boolean; created_at?: string };
type Driver = { user_id: string; driver_type: string; approval_status: string; created_at: string; full_name?: string | null; phone?: string | null; vehicle_type?: string | null; vehicle_number?: string | null; gear_type?: string | null; license_number?: string | null; is_blocked: boolean; is_online?: boolean; is_active?: boolean; current_lat?: number | null; current_lng?: number | null; location_updated_at?: string | null; last_seen_at?: string | null };
type WalletRow = { driver_user_id: string; balance: number; is_online_blocked: boolean; updated_at: string };

const statusOptions = ["requested", "searching", "assigned", "accepted", "in_progress", "completed", "cancelled"];

export default function AdminPage() {
  const [user, setUser] = useState<any>(null);
  const [authLoading, setAuthLoading] = useState(true);
  const [isAdmin, setIsAdmin] = useState(false);
  const [loginBusy, setLoginBusy] = useState(false);
  const [section, setSection] = useState<"overview" | "bookings" | "customers" | "drivers" | "wallet" | "analytics" | "settings" | "operations">("overview");
  const [bookings, setBookings] = useState<Booking[]>([]);
  const [customers, setCustomers] = useState<Customer[]>([]);
  const [drivers, setDrivers] = useState<Driver[]>([]);
  const [wallets, setWallets] = useState<WalletRow[]>([]);
  const [loading, setLoading] = useState(false);
  const [search, setSearch] = useState("");
  const [bookingStatusFilter, setBookingStatusFilter] = useState("all");
  const [exportFrom,setExportFrom]=useState(""); const [exportTo,setExportTo]=useState("");
  const [message, setMessage] = useState("");
  const [savingId, setSavingId] = useState("");
  const [mobileNav, setMobileNav] = useState(false);

  const loadData = useCallback(async () => {
    setLoading(true);
    setMessage("");
    const [b, c, d, w] = await Promise.all([
      supabase.from("bookings").select("*").order("created_at", { ascending: false }).limit(300),
      supabase.from("customers").select("id,full_name,phone,is_blocked,created_at").order("created_at", { ascending: false }).limit(500),
      supabase.from("driver_profiles").select("user_id,driver_type,approval_status,created_at,full_name,phone,vehicle_type,vehicle_number,gear_type,license_number,is_blocked,is_online,is_active,current_lat,current_lng,location_updated_at,last_seen_at").order("created_at", { ascending: false }).limit(300),
      supabase.from("driver_wallets").select("driver_user_id,balance,is_online_blocked,updated_at").order("updated_at", { ascending: false }).limit(500)
    ]);
    const error = b.error || c.error || d.error || w.error;
    if (error) setMessage(error.message);
    setBookings((b.data || []) as Booking[]);
    setCustomers((c.data || []) as Customer[]);
    setDrivers((d.data || []) as Driver[]);
    setWallets((w.data || []) as WalletRow[]);
    setLoading(false);
  }, []);

  useEffect(() => {
    let alive = true;
    let appUrlListener: { remove: () => Promise<void> } | undefined;
    const syncSession = async () => {
      const { data } = await supabase.auth.getSession();
      if (!alive) return;
      const current = data.session?.user || null;
      setUser(current);
      setIsAdmin(["admin","super_admin","support_admin"].includes(current?.app_metadata?.role));
      setAuthLoading(false);
    };
    void syncSession();
    const { data: listener } = supabase.auth.onAuthStateChange((_event, session) => {
      const current = session?.user || null;
      setUser(current);
      setIsAdmin(["admin", "super_admin", "support_admin"].includes(current?.app_metadata?.role));
      setAuthLoading(false);
    });

    if (Capacitor.isNativePlatform()) {
      void import("@capacitor/app").then(async ({ App }) => {
        const handledCallbacks = new Set<string>();
        const handleOAuthCallback = async (callbackUrl: string) => {
          if (!callbackUrl.startsWith("com.yrel.hero://auth/callback") || handledCallbacks.has(callbackUrl)) return;
          handledCallbacks.add(callbackUrl);
          setAuthLoading(true);
          try {
            const callback = new URL(callbackUrl);
            const query = callback.searchParams;
            const hash = new URLSearchParams(callback.hash.replace(/^#/, ""));
            const authError = query.get("error_description") || query.get("error") || hash.get("error_description") || hash.get("error");
            if (authError) {
              setMessage(decodeURIComponent(authError.replace(/\+/g, " ")));
              return;
            }

            const code = query.get("code");
            let error: { message: string } | null = null;
            if (code) {
              const result = await supabase.auth.exchangeCodeForSession(code);
              error = result.error;
            } else {
              // Supabase's current client may use the implicit flow and return tokens in the URL fragment.
              const access_token = hash.get("access_token");
              const refresh_token = hash.get("refresh_token");
              if (access_token && refresh_token) {
                const result = await supabase.auth.setSession({ access_token, refresh_token });
                error = result.error;
              } else {
                setMessage("Google returned to QORZ Admin, but no login token was included. Please try again.");
              }
            }
            if (error) setMessage(error.message);
          } catch (callbackError) {
            setMessage(callbackError instanceof Error ? callbackError.message : "Could not complete Google sign-in.");
          } finally {
            const { Browser } = await import("@capacitor/browser");
            await Browser.close().catch(() => undefined);
            setAuthLoading(false);
          }
        };

        appUrlListener = await App.addListener("appUrlOpen", ({ url }) => {
          void handleOAuthCallback(url);
        });
        const launch = await App.getLaunchUrl();
        if (launch?.url) void handleOAuthCallback(launch.url);
      }).catch(error => setMessage(error instanceof Error ? error.message : "Could not initialize secure app sign-in."));
    }
    return () => {
      alive = false;
      listener.subscription.unsubscribe();
      void appUrlListener?.remove();
    };
  }, []);

  useEffect(() => { if (isAdmin) void loadData(); }, [isAdmin, loadData]);

  async function login() {
    setLoginBusy(true);
    setMessage("");
    if (Capacitor.isNativePlatform()) {
      const { data, error } = await supabase.auth.signInWithOAuth({
        provider: "google",
        options: { redirectTo: "com.yrel.hero://auth/callback", skipBrowserRedirect: true }
      });
      if (error || !data.url) {
        setMessage(error?.message || "Could not start Google sign-in.");
        setLoginBusy(false);
        return;
      }
      try {
        const { Browser } = await import("@capacitor/browser");
        await Browser.open({ url: data.url, presentationStyle: "fullscreen" });
      } catch (e) {
        setMessage(e instanceof Error ? e.message : "Could not open secure Google sign-in.");
        setLoginBusy(false);
      }
      return;
    }
    const { error } = await supabase.auth.signInWithOAuth({
      provider: "google",
      options: { redirectTo: "https://www.qorz.in/admin" }
    });
    if (error) { setMessage(error.message); setLoginBusy(false); }
  }

  async function updateBooking(id: string, patch: Partial<Booking>) {
    setSavingId(id);
    const { error } = await supabase.from("bookings").update(patch).eq("id", id);
    if (error) setMessage(error.message);
    else {
      setBookings(current => current.map(item => item.id === id ? { ...item, ...patch } : item));
      setMessage("Booking updated successfully.");
    }
    setSavingId("");
  }

  async function createDirectBooking() {
    if (!customers.length) { setMessage("Create a customer profile before entering a direct booking."); return; }
    const customerList = customers.map((c,i)=>`${i+1}. ${c.full_name} · ${c.phone || "No phone"}`).join("\n");
    const pick = window.prompt("Select customer number:\n"+customerList);
    if (pick === null) return;
    const customer = customers[Number(pick)-1];
    if (!customer) { setMessage("Invalid customer number."); return; }
    if (customer.is_blocked) { setMessage("This customer is blocked. Unblock before creating a booking."); return; }
    const service_type = window.prompt("Service type (cab / driver / rental)", "cab");
    if (!service_type) return;
    const vehicle_type = window.prompt("Vehicle type (Auto / Hatchback / Sedan / SUV)", "Sedan");
    if (vehicle_type === null) return;
    const pickup = window.prompt("Pickup location");
    if (!pickup?.trim()) return;
    const dropoff = window.prompt("Drop location");
    if (dropoff === null) return;
    const fareText = window.prompt("Estimated fare in INR", "0");
    if (fareText === null || !Number.isFinite(Number(fareText)) || Number(fareText)<0) { setMessage("Enter a valid fare."); return; }
    const scheduledText = window.prompt("Scheduled date/time (optional, ISO format) or leave blank", "");
    if (scheduledText === null) return;
    setSavingId("new-booking");
    const { error } = await supabase.from("bookings").insert({ user_id: customer.id, service_type: service_type.trim(), vehicle_type: vehicle_type.trim() || null, pickup: pickup.trim(), dropoff: dropoff.trim() || null, estimated_fare: Number(fareText), payment_amount: 0, payment_status: "pending", scheduled_at: scheduledText.trim() || null, status: "requested", booking_details: { created_by_admin: true, entry_type: "direct_admin" } });
    if (error) setMessage(error.message);
    else { setMessage("Direct booking created."); await loadData(); }
    setSavingId("");
  }

  async function cancelBookingAndRefund(b: Booking) {
    if (!window.confirm("Cancel booking "+b.booking_code+"? Any captured payment will be credited to the customer's QORZ wallet.")) return;
    setSavingId(b.id);
    const {data:{session}}=await supabase.auth.getSession();
    const response=await fetch("/api/admin/cancel-booking",{method:"POST",headers:{"Content-Type":"application/json",Authorization:"Bearer "+(session?.access_token||"")},body:JSON.stringify({bookingId:b.id})});
    const result=await response.json();
    if(!response.ok)setMessage(result.error||"Could not cancel booking.");
    else{setMessage(result.refund_amount>0?"Booking cancelled. ₹"+Number(result.refund_amount).toFixed(2)+" refunded to customer wallet.":"Booking cancelled. No captured payment was available to refund.");await loadData();}
    setSavingId("");
  }

  async function adjustWallet(w: WalletRow, kind: "recharge" | "adjustment") {
    const raw = window.prompt(kind === "recharge" ? "Recharge amount (INR)" : "Adjustment amount (positive to add, negative to deduct)", "100");
    if (raw === null) return;
    const amount = Number(raw);
    if (!Number.isFinite(amount) || amount === 0 || (kind === "recharge" && amount < 0)) { setMessage("Enter a valid wallet amount."); return; }
    const reason = window.prompt("Reason for this wallet transaction:", kind === "recharge" ? "Admin recharge" : "Admin adjustment");
    if (reason === null || !reason.trim()) return;
    setSavingId(w.driver_user_id);
    const {data:{session}} = await supabase.auth.getSession();
    const response = await fetch("/api/admin/wallet-adjustment",{method:"POST",headers:{"Content-Type":"application/json",Authorization:"Bearer "+(session?.access_token||"")},body:JSON.stringify({driverUserId:w.driver_user_id,kind,amount,reason:reason.trim()})});
    const result = await response.json();
    if (!response.ok) setMessage(result.error || "Wallet adjustment failed.");
    else { setMessage("Wallet updated. Balance: ₹"+Number(result.balance).toFixed(2)); await loadData(); }
    setSavingId("");
  }

  async function editPayment(b: Booking) {
    const amountText = window.prompt("Actual trip payment received by Driver (INR)", String(b.payment_amount ?? 0));
    if (amountText === null || !Number.isFinite(Number(amountText)) || Number(amountText)<0) { if (amountText !== null) setMessage("Enter a valid payment amount."); return; }
    const payment_status = window.prompt("Payment status (pending / paid / partial / refunded / disputed)", b.payment_status || "pending");
    if (!payment_status) return;
    const payment_method = window.prompt("Payment method (cash / UPI / card / bank / other)", b.payment_method || "");
    if (payment_method === null) return;
    const payment_notes = window.prompt("Payment adjustment note / issue reason", b.payment_notes || "");
    if (payment_notes === null) return;
    if (!window.confirm("Save payment adjustment? This records an admin payment change.")) return;
    setSavingId(b.id);
    const patch = { payment_amount: Number(amountText), payment_status: payment_status.trim().toLowerCase(), payment_method: payment_method.trim() || null, payment_notes: payment_notes.trim() || null, payment_updated_at: new Date().toISOString() };
    const { error } = await supabase.from("bookings").update(patch).eq("id", b.id);
    if (error) setMessage(error.message);
    else { setBookings(items=>items.map(x=>x.id===b.id?{...x,...patch}:x)); setMessage("Payment details updated."); }
    setSavingId("");
  }

  async function updateDriver(id: string, approval_status: string) {
    setSavingId(id);
    const { error } = await supabase.from("driver_profiles").update({ approval_status }).eq("user_id", id);
    if (error) setMessage(error.message);
    else {
      setDrivers(current => current.map(item => item.user_id === id ? { ...item, approval_status } : item));
      setMessage("Driver profile updated.");
    }
    setSavingId("");
  }

  async function editCustomer(c: Customer) {
    const full_name = window.prompt("Customer full name", c.full_name || "");
    if (full_name === null) return;
    const phone = window.prompt("Customer phone number", c.phone || "");
    if (phone === null) return;
    setSavingId(c.id);
    const { error } = await supabase.from("customers").update({ full_name: full_name.trim(), phone: phone.trim() || null }).eq("id", c.id);
    if (error) setMessage(error.message);
    else { setCustomers(items => items.map(x => x.id === c.id ? { ...x, full_name: full_name.trim(), phone: phone.trim() || null } : x)); setMessage("Customer profile saved."); }
    setSavingId("");
  }

  async function toggleCustomerBlock(c: Customer) {
    const next = !c.is_blocked;
    if (!window.confirm(next ? "Temporarily block this customer profile?" : "Unblock this customer profile?")) return;
    setSavingId(c.id);
    const { error } = await supabase.from("customers").update({ is_blocked: next, blocked_at: next ? new Date().toISOString() : null }).eq("id", c.id);
    if (error) setMessage(error.message);
    else { setCustomers(items => items.map(x => x.id === c.id ? { ...x, is_blocked: next } : x)); setMessage(next ? "Customer marked as blocked in Admin." : "Customer block removed."); }
    setSavingId("");
  }

  async function deleteCustomerProfile(c: Customer) {
    const confirmation = window.prompt(`This permanently deletes the CUSTOMER LOGIN, customer profile, and related seat-share records. Existing cab bookings linked to the login will also be removed by Supabase account cleanup. Type DELETE to confirm deleting ${c.full_name || c.phone || "this customer"}:`, "");
    if (confirmation !== "DELETE") { if (confirmation !== null) setMessage("Deletion cancelled. Type DELETE exactly to confirm."); return; }
    setSavingId(c.id);
    try {
      const { data: sessionData } = await supabase.auth.getSession();
      const response = await fetch("/api/admin/accounts", { method: "POST", headers: { "Content-Type": "application/json", Authorization: `Bearer ${sessionData.session?.access_token || ""}` }, body: JSON.stringify({ userId: c.id, accountType: "customer" }) });
      const result = await response.json();
      if (!response.ok) setMessage(result.error || "Customer account deletion failed.");
      else { setMessage(result.message || "Customer account deleted."); await loadData(); }
    } catch { setMessage("Could not contact the account deletion service. No success was reported."); }
    setSavingId("");
  }

  async function editDriver(d: Driver) {
    const full_name = window.prompt("Driver full name", d.full_name || "");
    if (full_name === null) return;
    const phone = window.prompt("Phone number", d.phone || "");
    if (phone === null) return;
    const vehicle_type = window.prompt("Vehicle type", d.vehicle_type || "");
    if (vehicle_type === null) return;
    const vehicle_number = window.prompt("Vehicle number", d.vehicle_number || "");
    if (vehicle_number === null) return;
    const gear_type = window.prompt("Gear type (Manual / Automatic)", d.gear_type || "");
    if (gear_type === null) return;
    const license_number = window.prompt("Driving licence number", d.license_number || "");
    if (license_number === null) return;
    setSavingId(d.user_id);
    const patch = { full_name: full_name.trim() || null, phone: phone.trim() || null, vehicle_type: vehicle_type.trim() || null, vehicle_number: vehicle_number.trim() || null, gear_type: gear_type.trim() || null, license_number: license_number.trim() || null };
    const { error } = await supabase.from("driver_profiles").update(patch).eq("user_id", d.user_id);
    if (error) setMessage(error.message);
    else { setDrivers(items => items.map(x => x.user_id === d.user_id ? { ...x, ...patch } : x)); setMessage("Driver profile saved."); }
    setSavingId("");
  }

  async function toggleDriverBlock(d: Driver) {
    const next = !d.is_blocked;
    if (!window.confirm(next ? "Temporarily block this driver profile?" : "Unblock this driver profile?")) return;
    setSavingId(d.user_id);
    const { error } = await supabase.from("driver_profiles").update({ is_blocked: next, blocked_at: next ? new Date().toISOString() : null }).eq("user_id", d.user_id);
    if (error) setMessage(error.message);
    else { setDrivers(items => items.map(x => x.user_id === d.user_id ? { ...x, is_blocked: next } : x)); setMessage(next ? "Driver marked as blocked in Admin." : "Driver block removed."); }
    setSavingId("");
  }

  async function deleteDriverProfile(d: Driver) {
    if (!window.confirm("Delete this driver PROFILE only? Login account and booking history will remain.")) return;
    setSavingId(d.user_id);
    const { error } = await supabase.from("driver_profiles").delete().eq("user_id", d.user_id);
    if (error) setMessage(error.message);
    else { setDrivers(items => items.filter(x => x.user_id !== d.user_id)); setMessage("Driver profile deleted. Login account and bookings were kept."); }
    setSavingId("");
  }

  const customerById = useMemo(() => new Map(customers.map(c => [c.id, c])), [customers]);
  const filteredBookings = useMemo(() => {
    const term = search.trim().toLowerCase();
    const base = bookingStatusFilter === "all" ? bookings : bookings.filter(b => b.status === bookingStatusFilter);
    if (!term) return base;
    return base.filter(b => [b.booking_code, b.pickup, b.dropoff, b.service_type, b.status, customerById.get(b.user_id)?.full_name, customerById.get(b.user_id)?.phone].some(v => String(v || "").toLowerCase().includes(term)));
  }, [bookings, search, customerById, bookingStatusFilter]);

  const stats = useMemo(() => ({
    total: bookings.length,
    active: bookings.filter(b => !["completed", "cancelled"].includes(b.status)).length,
    today: bookings.filter(b => new Date(b.created_at).toDateString() === new Date().toDateString()).length,
    revenue: bookings.filter(b => b.status === "completed").reduce((sum, b) => sum + Number(b.estimated_fare || 0), 0),
    pendingDrivers: drivers.filter(d => d.approval_status === "pending").length,
    onlineDrivers: drivers.filter(d => d.is_online && d.approval_status === "approved" && !d.is_blocked).length
  }), [bookings, drivers]);

  function exportBookings() {
    const rows = [["Booking ID","Customer","Phone","Service","Vehicle","Pickup","Drop","Date","Fare","Status"], ...filteredBookings.map(b => {
      const c = customerById.get(b.user_id);
      return [b.booking_code, c?.full_name || "", c?.phone || "", b.service_type, displayVehicleName(b.vehicle_type) || "", b.pickup, b.dropoff || "", b.scheduled_at || b.created_at, String(b.estimated_fare), b.status];
    })];
    const csv = rows.map(row => row.map(value => `"${String(value).replace(/"/g, '""')}"`).join(",")).join(String.fromCharCode(10));
    const url = URL.createObjectURL(new Blob([csv], { type: "text/csv;charset=utf-8" }));
    const link = document.createElement("a"); link.href = url; link.download = "qorz-bookings.csv"; link.click(); URL.revokeObjectURL(url);
  }

  function exportCurrentData() {
    const start = exportFrom ? new Date(exportFrom+"T00:00:00") : null;
    const end = exportTo ? new Date(exportTo+"T23:59:59") : null;
    const within = (value:string) => { const d=new Date(value); return (!start||d>=start)&&(!end||d<=end); };
    let rows:any[][]=[["Date","Record Type","ID","Name","Phone","Details","Amount","Status"]];
    if(section==="overview"||section==="bookings") rows=[["Date","Booking ID","Customer","Phone","Pickup","Drop","Fare","Payment","Status"],...bookings.filter(b=>within(b.created_at)).map(b=>{const x=customerById.get(b.user_id);return [b.created_at,b.booking_code,x?.full_name||"",x?.phone||"",b.pickup,b.dropoff||"",Number(b.estimated_fare).toFixed(2),Number(b.payment_amount||0).toFixed(2),b.status];})];
    else if(section==="customers") rows=[["Date","Customer ID","Name","Phone","Blocked"],...customers.filter(x=>within(x.created_at||"")).map(x=>[x.created_at||"",x.id,x.full_name,x.phone||"",x.is_blocked?"Yes":"No"])];
    else if(section==="drivers") rows=[["Date","Driver ID","Name","Phone","Type","Vehicle","Approval","Active","Blocked"],...drivers.filter(x=>within(x.created_at)).map(x=>[x.created_at,x.user_id,x.full_name||"",x.phone||"",x.driver_type,x.vehicle_type||"",x.approval_status,x.is_active?"Yes":"No",x.is_blocked?"Yes":"No"])];
    else if(section==="wallet") rows=[["Last Updated","Driver ID","Balance","Online Blocked"],...wallets.filter(x=>within(x.updated_at)).map(x=>[x.updated_at,x.driver_user_id,Number(x.balance).toFixed(2),x.is_online_blocked?"Yes":"No"])];
    else rows=[["Metric","Value"],["Total bookings",stats.total],["Total customers",customers.length],["Total drivers",drivers.length],["Completed fare",stats.revenue.toFixed(2)]];
    const csv=rows.map(row=>row.map(v=>'"'+String(v??"").replace(/"/g,'""')+'"').join(",")).join(String.fromCharCode(10));
    const url=URL.createObjectURL(new Blob(["\uFEFF"+csv],{type:"text/csv;charset=utf-8"}));const link=document.createElement("a");link.href=url;link.download="qorz-admin-"+section+"-"+new Date().toISOString().slice(0,10)+".csv";link.click();URL.revokeObjectURL(url);
  }
  function exportCurrentPdf(){window.print();}

  const nav = [
    { id: "overview", label: "Overview", icon: LayoutDashboard },
    { id: "bookings", label: "Bookings", icon: ClipboardList },
    { id: "customers", label: "Customers", icon: Users },
    { id: "drivers", label: "Drivers & Partners", icon: CarFront },
    { id: "wallet", label: "Wallets", icon: Wallet },
    { id: "analytics", label: "Analytics", icon: Activity },
    { id: "settings", label: "Business Settings", icon: ShieldCheck },
    { id: "operations", label: "SOS & Broadcast", icon: Bell }
  ] as const;

  if (authLoading) return <main className="admin-auth"><div className="admin-auth-card"><img className="admin-mark" src="/qorz_main_logo.png" alt="QORZ Admin"/><p>Loading secure admin access…</p></div></main>;

  if (!user) return (
    <main className="admin-auth">
      <div className="admin-auth-card">
        <img className="admin-mark" src="/qorz_main_logo.png" alt="QORZ Admin"/>
        <span className="admin-kicker">QORZ CONTROL CENTRE</span>
        <h1>Admin sign in</h1>
        <p>Sign in with your authorised Google account to manage bookings, customers and driver partners.</p>
        <button className="admin-primary admin-login-btn" onClick={login} disabled={loginBusy}>{loginBusy ? "Opening Google…" : "Continue with Google"}</button>
        {message && <p className="admin-error">{message}</p>}
        <a className="admin-back" href="/">← Back to QORZ Customer App</a>
      </div>
    </main>
  );

  if (!isAdmin) return (
    <main className="admin-auth">
      <div className="admin-auth-card">
        <div className="admin-lock"><ShieldCheck size={30}/></div>
        <h1>Admin access not enabled</h1>
        <p>This Google account is signed in, but it has not been granted the secure <b>admin</b> role. Customer accounts cannot access the Admin Panel.</p>
        <button className="admin-outline" onClick={() => supabase.auth.signOut()}><LogOut size={17}/> Sign out</button>
        <a className="admin-back" href="/">← Back to QORZ Customer App</a>
      </div>
    </main>
  );

  return (
    <main className="admin-app">
      <aside className={`admin-sidebar ${mobileNav ? "open" : ""}`}>
        <div className="admin-brand"><img className="admin-brand-icon" src="/qorz_main_logo.png" alt="QORZ Admin"/><div><b>QORZ</b><small>ADMIN CONSOLE</small></div><button className="admin-close-nav" onClick={() => setMobileNav(false)}><X size={19}/></button></div>
        <div className="admin-nav-label">WORKSPACE</div>
        {nav.map(item => { const Icon = item.icon; return <button key={item.id} className={`admin-nav-item ${section === item.id ? "selected" : ""}`} onClick={() => { setSection(item.id); setMobileNav(false); }}><Icon size={19}/><span>{item.label}</span>{item.id === "drivers" && stats.pendingDrivers > 0 && <em>{stats.pendingDrivers}</em>}</button>; })}
        <div className="admin-sidebar-bottom"><div className="admin-secure"><ShieldCheck size={18}/><span>Secure admin session</span></div><button onClick={() => supabase.auth.signOut()}><LogOut size={18}/> Sign out</button></div>
      </aside>
      {mobileNav && <button className="admin-nav-scrim" onClick={() => setMobileNav(false)} aria-label="Close navigation"/>}
      <section className="admin-main">
        <header className="admin-topbar">
          <button className="admin-menu-toggle" onClick={() => setMobileNav(true)}><Menu size={21}/></button>
          <div className="admin-brand-heading"><img className="admin-header-app-icon" src="/qorz_main_logo.png" alt="QORZ Admin"/><div><span className="admin-kicker">QORZ OPERATIONS</span><h1>{nav.find(n => n.id === section)?.label}</h1></div></div>
          <div className="admin-top-actions"><input aria-label="Export from date" className="admin-input admin-export-date" type="date" value={exportFrom} onChange={e=>setExportFrom(e.target.value)}/><input aria-label="Export to date" className="admin-input admin-export-date" type="date" value={exportTo} onChange={e=>setExportTo(e.target.value)}/><button className="admin-outline" onClick={exportCurrentData}><Download size={15}/> Excel / CSV</button><button className="admin-outline" onClick={exportCurrentPdf}>PDF</button><span className="admin-live"><i/> LIVE DATA</span><button className="admin-icon-btn" onClick={() => void loadData()} title="Refresh"><RefreshCw size={18}/></button><div className="admin-avatar">{String(user.email || "A").charAt(0).toUpperCase()}</div></div>
        </header>
        {message && <div className="admin-message"><CircleAlert size={17}/>{message}<button onClick={() => setMessage("")}><X size={16}/></button></div>}
        {section === "overview" && <>
          <div className="admin-welcome"><div><h2>Good to see you, Admin.</h2><p>Here’s what’s happening across your QORZ bookings today.</p></div><button className="admin-outline" onClick={() => void loadData()}><RefreshCw size={16}/> Refresh data</button></div>
          {bookings.filter(b=>b.booking_details?.route_deviated===true).length>0&&<div className="admin-message" role="alert"><CircleAlert size={18}/><div><b>Route Deviation Alerts · {bookings.filter(b=>b.booking_details?.route_deviated===true).length}</b><div>{bookings.filter(b=>b.booking_details?.route_deviated===true).slice(0,5).map(b=><p key={b.id} style={{margin:"5px 0"}}>{b.booking_code}: {Number(b.booking_details?.actual_travelled_km||0).toFixed(2)} km actual vs {Number(b.booking_details?.estimated_km_at_booking||0).toFixed(2)} km estimated ({Number(b.booking_details?.actual_travelled_km||0)>0&&Number(b.booking_details?.estimated_km_at_booking||0)>0?Math.round((Number(b.booking_details?.actual_travelled_km||0)/Number(b.booking_details?.estimated_km_at_booking||0)-1)*100):0}% over).</p>)}</div></div></div>}
          <div className="admin-stat-grid">
            <Stat icon={ClipboardList} label="Total bookings" value={stats.total} note="All recorded requests" onClick={()=>{setBookingStatusFilter("all");setSection("bookings");}}/>
            <Stat icon={RadioTower} label="Drivers online" value={stats.onlineDrivers} note="Live partner availability" onClick={()=>setSection("drivers")}/>
            <Stat icon={Activity} label="Active bookings" value={stats.active} note="Not completed or cancelled" onClick={()=>{setBookingStatusFilter("all");setSection("bookings");}}/>
            <Stat icon={Clock3} label="Bookings today" value={stats.today} note="Created today" onClick={()=>{setBookingStatusFilter("all");setSection("bookings");}}/>
            <Stat icon={ArrowUpRight} label="Completed fare total" value={`₹${stats.revenue.toLocaleString("en-IN",{minimumFractionDigits:2,maximumFractionDigits:2})}`} note="Based on completed bookings" onClick={()=>{setBookingStatusFilter("completed");setSection("bookings");}}/>
          </div>
          <div className="admin-panel admin-live-fleet"><div className="admin-panel-head"><div><h3>Live driver network</h3><p>Current GPS locations from online partners</p></div><span className="admin-count">{stats.onlineDrivers} online</span></div>{drivers.filter(d=>d.is_online&&d.current_lat!=null&&d.current_lng!=null).length ? <><iframe title="QORZ live driver locations" src={`https://www.openstreetmap.org/export/embed.html?bbox=${Math.min(...drivers.filter(d=>d.is_online&&d.current_lng!=null).map(d=>Number(d.current_lng)))-0.02}%2C${Math.min(...drivers.filter(d=>d.is_online&&d.current_lat!=null).map(d=>Number(d.current_lat)))-0.015}%2C${Math.max(...drivers.filter(d=>d.is_online&&d.current_lng!=null).map(d=>Number(d.current_lng)))+0.02}%2C${Math.max(...drivers.filter(d=>d.is_online&&d.current_lat!=null).map(d=>Number(d.current_lat)))+0.015}&layer=mapnik`} loading="lazy"/><div className="admin-fleet-list">{drivers.filter(d=>d.is_online&&d.current_lat!=null&&d.current_lng!=null).map(d=><div key={d.user_id}><span className="fleet-dot"/><b>{d.full_name||"QORZ Hero"}</b><small>{d.driver_type==="cab_driver"?"Cab Driver":"Spare Driver"} · {d.vehicle_type||"Vehicle not set"} · {d.vehicle_number||"No vehicle number"} · {Number(d.current_lat).toFixed(4)}, {Number(d.current_lng).toFixed(4)}</small><time>{d.location_updated_at?new Date(d.location_updated_at).toLocaleTimeString("en-IN"):"GPS pending"}</time></div>)}</div></> : <div className="admin-empty"><MapPin/><p>No driver online now - Ask partner to Go Online</p></div>}</div><div className="admin-panel admin-full-panel" style={{marginTop:18}}><div className="admin-panel-head"><div><h3>Route deviation alerts</h3><p>Trips where actual GPS distance exceeded the booking estimate by more than 20%.</p></div><span className="admin-count">{bookings.filter(b=>b.booking_details?.route_deviated===true).length} alerts</span></div>{bookings.filter(b=>b.booking_details?.route_deviated===true).length===0?<div className="admin-empty">No route deviation alerts.</div>:<div className="admin-table-wrap"><table><thead><tr><th>Booking</th><th>Route</th><th>Estimated KM</th><th>Actual KM</th><th>Deviation</th><th>Fare</th></tr></thead><tbody>{bookings.filter(b=>b.booking_details?.route_deviated===true).map(b=>{const estimated=Number(b.booking_details?.estimated_km_at_booking||0),actual=Number(b.booking_details?.actual_travelled_km||0);return <tr key={b.id}><td><b>{b.booking_code}</b><small className="admin-subcell">{new Date(b.created_at).toLocaleString("en-IN")}</small></td><td><small>{b.pickup} → {b.dropoff||"—"}</small></td><td>{estimated.toFixed(2)} km</td><td><b>{actual.toFixed(2)} km</b></td><td><StatusPill value="route_deviated"/></td><td>₹{Math.round(Number(b.payment_amount||b.booking_details?.total_fare||0)).toLocaleString("en-IN")}</td></tr>;})}</tbody></table></div>}</div><div className="admin-content-grid">
            <div className="admin-panel"><div className="admin-panel-head"><div><h3>Recent bookings</h3><p>Latest customer requests</p></div><button className="admin-text-btn" onClick={() => setSection("bookings")}>View all →</button></div><BookingTable rows={bookings.slice(0,6)} customerById={customerById} compact onStatus={updateBooking} savingId={savingId} onPayment={editPayment} onCancelRefund={cancelBookingAndRefund}/></div>
            <div className="admin-panel admin-side-panel"><div className="admin-panel-head"><div><h3>Driver approvals</h3><p>Partner onboarding queue</p></div><span className="admin-count">{stats.pendingDrivers}</span></div>{drivers.filter(d => d.approval_status === "pending").slice(0,5).map(d => <div className="admin-driver-row" key={d.user_id}><div className="admin-driver-avatar"><CarFront size={18}/></div><div><b>{d.driver_type === "cab_driver" ? "Cab Driver" : "Spare Driver"}</b><small>{d.user_id.slice(0,8)}…</small></div><button onClick={() => setSection("drivers")}>Review</button></div>)}{stats.pendingDrivers === 0 && <div className="admin-empty">No pending driver approvals.</div>}</div>
          </div>
        </>}
        {section === "bookings" && <div className="admin-panel admin-full-panel"><div className="admin-panel-head admin-booking-head"><div><h3>All bookings</h3><p>Search and manage customer booking requests.</p></div><div className="admin-actions"><button className="admin-primary" disabled={savingId==="new-booking"} onClick={()=>void createDirectBooking()}>+ Direct booking</button><button className="admin-primary" onClick={exportBookings}><Download size={16}/> Export CSV</button></div></div><div className="admin-toolbar"><select className="admin-select" value={bookingStatusFilter} onChange={e=>setBookingStatusFilter(e.target.value)}><option value="all">All statuses</option>{statusOptions.map(s=><option key={s} value={s}>{s.replaceAll("_"," ")}</option>)}</select><label className="admin-search"><Search size={18}/><input value={search} onChange={e => setSearch(e.target.value)} placeholder="Search booking ID, customer, phone or location"/></label><span>{filteredBookings.length} bookings</span></div><BookingTable rows={filteredBookings} customerById={customerById} onStatus={updateBooking} savingId={savingId} onPayment={editPayment} onCancelRefund={cancelBookingAndRefund} drivers={drivers.filter(d => d.approval_status === "approved")}/></div>}
        {section === "customers" && <div className="admin-panel admin-full-panel"><div className="admin-panel-head"><div><h3>Customers</h3><p>Customer profiles created in QORZ.</p></div><span className="admin-count">{customers.length} total</span></div><div className="admin-table-wrap"><table><thead><tr><th>Customer</th><th>Phone</th><th>Customer ID</th><th>Bookings</th><th>Profile controls</th></tr></thead><tbody>{customers.map(c => <tr key={c.id}><td><b>{c.full_name || "Customer"}</b><small className="admin-subcell">{c.is_blocked ? "Blocked" : "Active"}</small></td><td>{maskPhone(c.phone)}</td><td className="admin-mono">{c.id.slice(0,12)}…</td><td>{bookings.filter(b => b.user_id === c.id).length}</td><td><div className="admin-actions"><button className="admin-outline" disabled={savingId===c.id} onClick={()=>void editCustomer(c)}>Edit</button><button className="admin-outline" disabled={savingId===c.id} onClick={()=>void toggleCustomerBlock(c)}>{c.is_blocked ? "Unblock" : "Block"}</button><button className="admin-outline" disabled={savingId===c.id} onClick={()=>void deleteCustomerProfile(c)}>Delete account</button></div></td></tr>)}</tbody></table>{customers.length === 0 && <div className="admin-empty">No customer profiles found.</div>}</div></div>}
        {section === "wallet" && <div className="admin-panel admin-full-panel"><div className="admin-panel-head"><div><h3>Driver Wallets</h3><p>Manage driver wallet balances and access controls.</p></div><span className="admin-count">{wallets.length} wallets</span></div><div className="admin-table-wrap"><table><thead><tr><th>Driver</th><th>Partner type</th><th>Available balance</th><th>Online access</th><th>Last updated</th><th>Admin controls</th></tr></thead><tbody>{wallets.map(w=>{const d=drivers.find(x=>x.user_id===w.driver_user_id);return <tr key={w.driver_user_id}><td><b>{d?.full_name || "Partner"}</b><small className="admin-subcell">{maskPhone(d?.phone) || w.driver_user_id.slice(0,12)+"…"}</small></td><td>{d?.driver_type==="cab_driver"?"Cab Driver":d?.driver_type==="spare_driver"?"Spare Driver":"—"}</td><td><b>₹{Number(w.balance).toFixed(2)}</b></td><td>{w.is_online_blocked || Number(w.balance)<=-200 ? <StatusPill value="blocked"/> : <StatusPill value="active"/>}</td><td>{new Date(w.updated_at).toLocaleString("en-IN")}</td><td><div className="admin-actions"><button className="admin-outline" onClick={()=>void adjustWallet(w,"recharge")}>Recharge</button><button className="admin-outline" onClick={()=>void adjustWallet(w,"adjustment")}>Add / Deduct</button></div></td></tr>})}</tbody></table>{wallets.length===0&&<div className="admin-empty">No driver wallets found.</div>}</div></div>}
        {section === "drivers" && <PartnerManagement/>}
        {section === "analytics" && <AnalyticsPanel bookings={bookings} customers={customers} drivers={drivers}/>}
        {section === "settings" && <><AdminBusinessSettings/><FareCardSettings/></>}
        {section === "operations" && <AdminOperations/>}
        <footer className="admin-footer"><span>© {new Date().getFullYear()} QORZ Technologies</span><span>Admin Console · Version 1.0</span></footer>
        {loading && <div className="admin-loading"><RefreshCw size={15}/> Syncing latest data…</div>}
      </section>
    </main>
  );
}

function maskPhone(value?: string | null) {
  if (!value) return "—";
  const digits = value.replace(/\D/g, "");
  if (digits.length < 7) return "••••••";
  return digits.slice(0,5) + "XXXXX" + digits.slice(-2);
}

function AnalyticsPanel({bookings,customers,drivers}:{bookings:Booking[];customers:Customer[];drivers:Driver[]}) {
 const [metric,setMetric]=useState<"customers"|"bookings"|"drivers">("customers");
 const now=new Date(), currentStart=new Date(now), previousStart=new Date(now);
 currentStart.setDate(currentStart.getDate()-30); previousStart.setDate(previousStart.getDate()-60);
 const inRange=(value:string|undefined|null,start:Date,end?:Date)=>!!value&&new Date(value)>=start&&(!end||new Date(value)<end);
 const growth=(a:number,b:number)=>b===0?(a===0?"0%":"New"):`${a>=b?"+":""}${Math.round((a-b)/b*100)}%`;
 const currentCustomers=customers.filter(c=>inRange(c.created_at,currentStart)).length;
 const previousCustomers=customers.filter(c=>inRange(c.created_at,previousStart,currentStart)).length;
 const activeIds=new Set(bookings.filter(b=>inRange(b.created_at,currentStart)).map(b=>b.user_id));
 const activeCustomers=customers.filter(c=>activeIds.has(c.id)&&!c.is_blocked).length;
 const currentBookings=bookings.filter(b=>inRange(b.created_at,currentStart)).length;
 const previousBookings=bookings.filter(b=>inRange(b.created_at,previousStart,currentStart)).length;
 const currentDrivers=drivers.filter(d=>inRange(d.created_at,currentStart)).length;
 const previousDrivers=drivers.filter(d=>inRange(d.created_at,previousStart,currentStart)).length;
 const approvedDrivers=drivers.filter(d=>d.approval_status==="approved"&&d.is_active!==false&&!d.is_blocked).length;
 const onlineDrivers=drivers.filter(d=>d.is_online&&d.approval_status==="approved"&&!d.is_blocked).length;
 const completed=bookings.filter(b=>b.status==="completed").length, cancelled=bookings.filter(b=>b.status==="cancelled").length;
 const cards=metric==="customers"?[
 ["Total customers",customers.length,"Registered profiles"],["Active customers",activeCustomers,"At least one booking in last 30 days"],["Inactive customers",customers.length-activeCustomers,"No booking in last 30 days"],["New customers",currentCustomers,"Joined in last 30 days"],["Previous 30 days",previousCustomers,"Joined in preceding 30 days"]
 ]:metric==="bookings"?[
 ["Total bookings",bookings.length,"Recorded bookings"],["Last 30 days",currentBookings,"Created in last 30 days"],["Previous 30 days",previousBookings,"Created in preceding 30 days"],["Completed",completed,"Completed bookings"],["Cancelled",cancelled,"Cancelled bookings"]
 ]:[
 ["Total drivers",drivers.length,"Registered driver profiles"],["Approved & active",approvedDrivers,"Approved, active, not blocked"],["Online now",onlineDrivers,"Currently online"],["New drivers",currentDrivers,"Joined in last 30 days"],["Previous 30 days",previousDrivers,"Joined in preceding 30 days"]
 ];
 const current=metric==="customers"?currentCustomers:metric==="bookings"?currentBookings:currentDrivers;
 const previous=metric==="customers"?previousCustomers:metric==="bookings"?previousBookings:previousDrivers;
 const statuses=["requested","searching","assigned","accepted","in_progress","completed","cancelled"].map(status=>({status,count:bookings.filter(b=>b.status===status).length}));
 return <div className="admin-panel admin-full-panel">
  <div className="admin-panel-head"><div><h3>Business Analytics</h3><p>Select one category to analyse its performance and growth.</p></div><span className="admin-count">30-day comparison</span></div>
  <div className="admin-analytics-toolbar"><label htmlFor="admin-analytics-select">Analyse</label><select id="admin-analytics-select" className="admin-select" value={metric} onChange={e=>setMetric(e.target.value as "customers"|"bookings"|"drivers")}><option value="customers">Customers</option><option value="bookings">Bookings</option><option value="drivers">Drivers</option></select><span className="admin-analytics-period">{previousStart.toLocaleDateString("en-IN")} – {now.toLocaleDateString("en-IN")}</span></div>
  <div className="admin-stat-grid admin-analytics-grid">{cards.map(([label,value,note])=><Stat key={String(label)} icon={Activity} label={String(label)} value={Number(value).toLocaleString("en-IN")} note={String(note)}/>)}</div>
  <div className="admin-analytics-summary"><div><span>Change vs previous 30 days</span><strong>{growth(current,previous)}</strong><small>{current-previous>=0?"+":""}{current-previous} records vs previous period</small></div><div><span>Previous 30 days</span><strong>{previous}</strong><small>Earlier comparison period</small></div><div><span>Current 30 days</span><strong>{current}</strong><small>Most recent period</small></div></div>
  {metric==="bookings"&&<div className="admin-analytics-breakdown"><h4>Booking status breakdown</h4>{statuses.map(row=><div key={row.status}><span>{row.status.replaceAll("_"," ")}</span><div><i style={{width:`${bookings.length?Math.max(2,row.count/bookings.length*100):0}%`}}/></div><b>{row.count}</b></div>)}</div>}
  {metric==="customers"&&<p className="admin-analytics-footnote">Active = customer with at least one booking in the last 30 days and not blocked. Inactive = all other registered profiles.</p>}
  <p className="admin-analytics-footnote">Figures use the Admin panel's currently loaded records (up to 300 bookings, 500 customers and 300 drivers). Refresh before reviewing.</p>
 </div>;
}

function Stat({icon: Icon,label,value,note,onClick}:{icon:any;label:string;value:string|number;note:string;onClick?:()=>void}) {
  return <article className={`admin-stat ${onClick?"admin-stat-clickable":""}`} onClick={onClick} role={onClick?"button":undefined} tabIndex={onClick?0:undefined} onKeyDown={e=>{if(onClick&&(e.key==="Enter"||e.key===" ")){e.preventDefault();onClick();}}}><div className="admin-stat-icon"><Icon size={20}/></div><span>{label}</span><strong>{value}</strong><small>{note}</small></article>;
}
function StatusPill({value}:{value:string}) { return <span className={`admin-status status-${value.toLowerCase().replace(/[^a-z_]/g,"")}`}>{value.replaceAll("_"," ")}</span>; }
function BookingTable({rows,customerById,onStatus,savingId,compact=false,drivers=[],onPayment,onCancelRefund}:{rows:Booking[];customerById:Map<string,Customer>;onStatus:(id:string,patch:Partial<Booking>)=>void;savingId:string;compact?:boolean;drivers?:Driver[];onPayment:(booking:Booking)=>void;onCancelRefund:(booking:Booking)=>void}) {
  return <div className="admin-table-wrap"><table><thead><tr><th>Booking</th><th>Customer</th><th>Trip</th><th>Fare</th><th>Payment</th><th>Status</th>{!compact && <><th>Assign / Reassign Driver</th><th>Actions</th></>}</tr></thead><tbody>{rows.map(b => { const c=customerById.get(b.user_id); return <tr key={b.id}><td><b className="admin-booking-code">{b.booking_code}</b><small className="admin-subcell">{new Date(b.created_at).toLocaleString("en-IN",{dateStyle:"medium",timeStyle:"short"})}</small></td><td><b>{c?.full_name || "Customer"}</b><small className="admin-subcell">{maskPhone(c?.phone) || "Phone not added"}</small></td><td><b>{b.service_type} · {displayVehicleName(b.vehicle_type) || "—"}</b><small className="admin-subcell">{b.pickup} → {b.dropoff || "—"}</small></td><td><b>₹{Math.round(Number(b.estimated_fare || 0)).toLocaleString("en-IN")}</b></td><td><b>₹{Math.round(Number(b.payment_amount || 0)).toLocaleString("en-IN")}</b><small className="admin-subcell">{b.payment_status || "pending"}</small><button className="admin-outline" disabled={savingId===b.id} onClick={()=>void onPayment(b)}>Edit payment</button></td><td><select className="admin-select" value={b.status} disabled={savingId===b.id} onChange={e=>onStatus(b.id,{status:e.target.value})}>{Array.from(new Set([...statusOptions,b.status])).map(s=><option key={s} value={s}>{s.replaceAll("_"," ")}</option>)}</select></td>{!compact && <td><select className="admin-select" value={b.assigned_driver_id || ""} disabled={savingId===b.id} onChange={e=>onStatus(b.id,{assigned_driver_id:e.target.value || null,assigned_at:e.target.value?new Date().toISOString():null,status:e.target.value && b.status==="requested"?"assigned":b.status})}><option value="">Unassigned</option>{drivers.filter(d=>d.is_active !== false && d.approval_status === "approved" && !d.is_blocked).map(d=><option key={d.user_id} value={d.user_id}>{d.driver_type==="cab_driver"?"Cab":"Spare"} · {d.user_id.slice(0,8)}</option>)}</select></td>} {!compact && <td><div className="admin-actions"><button className="admin-outline" disabled={savingId===b.id||b.status==="cancelled"||b.status==="completed"} onClick={()=>onCancelRefund(b)}>Cancel / Refund</button></div></td>}</tr>;})}</tbody></table>{rows.length===0 && <div className="admin-empty">No bookings to show.</div>}</div>;
}
