"use client";

import { useEffect, useState } from "react";
import { supabase } from "@/lib/supabase";
import { Save, Plus, RefreshCw } from "lucide-react";

type Settings = { commission: {auto:number;cab:number;spare_driver:number;city_local_base:number}; fare:{base_fare:number;per_km:number;per_minute:number;waiting_free_minutes:number;waiting_per_minute:number;night_charge:number;surge_enabled:boolean} };
const defaults:Settings={commission:{auto:0,cab:5,spare_driver:7,city_local_base:30},fare:{base_fare:60,per_km:14,per_minute:0,waiting_free_minutes:5,waiting_per_minute:1.5,night_charge:0,surge_enabled:false}};
export default function AdminBusinessSettings(){
 const [data,setData]=useState<Settings>(defaults); const [code,setCode]=useState(""); const [discount,setDiscount]=useState("10"); const [max,setMax]=useState("100"); const [expiry,setExpiry]=useState(""); const [limit,setLimit]=useState("100"); const [message,setMessage]=useState(""); const [busy,setBusy]=useState(false); const [audit,setAudit]=useState<any[]>([]);
 async function request(method:"GET"|"POST",body?:any){const {data:{session}}=await supabase.auth.getSession();const r=await fetch("/api/admin/business-settings",{method,headers:{"Content-Type":"application/json",Authorization:"Bearer "+(session?.access_token||"")},...(body?{body:JSON.stringify(body)}:{})});const j=await r.json();if(!r.ok)throw new Error(j.error||"Settings request failed");return j;}
 async function load(){try{const j=await request("GET");setData({...defaults,...j.settings,commission:{...defaults.commission,...j.settings?.commission},fare:{...defaults.fare,...j.settings?.fare}});setAudit(j.audit||[]);}catch(e){setMessage(e instanceof Error?e.message:"Could not load settings.");}}
 useEffect(()=>{void load();},[]);
 async function save(key:"commission"|"fare"){setBusy(true);setMessage("");try{const value=data[key];if(key==="commission"&&(value as any).cab>5)throw new Error("Cab commission cannot exceed 5%.");await request("POST",{action:"save_setting",key,value});setMessage("Settings saved.");}catch(e){setMessage(e instanceof Error?e.message:"Save failed.");}finally{setBusy(false);}}
 async function createPromo(){setBusy(true);try{await request("POST",{action:"create_promo",code,discount_percent:Number(discount),max_discount:Number(max),expires_at:expiry||null,usage_limit:Number(limit)||null});setMessage("Promo code created.");setCode("");}catch(e){setMessage(e instanceof Error?e.message:"Could not create promo.");}finally{setBusy(false);}}
 const update=(key:"commission"|"fare",field:string,value:any)=>setData(d=>({...d,[key]:{...d[key],[field]:value}}));
 return <div className="admin-content-grid" style={{display:"grid",gridTemplateColumns:"repeat(auto-fit,minmax(min(100%,420px),1fr))",gap:16}}>
  <section className="admin-panel"><div className="admin-panel-head"><div><h3>Commission Settings</h3><p>Platform commission limits and city local base.</p></div></div>
   {([["auto","Auto commission (%)"],["cab","Cab commission (%)"],["spare_driver","Spare Driver commission (%)"],["city_local_base","City Local Base (₹)"]] as const).map(([k,label])=><label key={k} style={{display:"grid",gap:6,margin:"12px 0",fontSize:12}}>{label}<input className="admin-input" type="number" min="0" max={k==="cab"?5:100} step="0.1" value={(data.commission as any)[k]} onChange={e=>update("commission",k,Number(e.target.value))}/></label>)}
   <p className="admin-analytics-footnote">Auto is set to 0% Unlimited Free. Cab is capped at 5%.</p><button className="admin-primary" disabled={busy} onClick={()=>void save("commission")}><Save size={15}/> Save commission</button>
  </section>
  <section className="admin-panel"><div className="admin-panel-head"><div><h3>Fare Settings</h3><p>Base, distance, time, waiting and night charges.</p></div></div>
   {([["base_fare","Base fare (₹)"],["per_km","Per KM (₹)"],["per_minute","Per minute (₹)"],["waiting_free_minutes","Waiting free minutes"],["waiting_per_minute","Waiting charge / minute (₹)"],["night_charge","Night charge (₹)"]] as const).map(([k,label])=><label key={k} style={{display:"grid",gap:6,margin:"10px 0",fontSize:12}}>{label}<input className="admin-input" type="number" min="0" step="0.01" value={(data.fare as any)[k]} onChange={e=>update("fare",k,Number(e.target.value))}/></label>)}
   <label style={{display:"flex",alignItems:"center",gap:8,margin:"12px 0"}}><input type="checkbox" checked={data.fare.surge_enabled} onChange={e=>update("fare","surge_enabled",e.target.checked)}/> Surge pricing enabled</label><button className="admin-primary" disabled={busy} onClick={()=>void save("fare")}><Save size={15}/> Save fare settings</button>
  </section>
  <section className="admin-panel"><div className="admin-panel-head"><div><h3>Promo / Coupon</h3><p>Create a customer discount code.</p></div></div>
   <label className="admin-setting-label">Promo code<input className="admin-input" value={code} onChange={e=>setCode(e.target.value.toUpperCase())} placeholder="YREL10"/></label>
   <label className="admin-setting-label">Discount %<input className="admin-input" type="number" value={discount} onChange={e=>setDiscount(e.target.value)}/></label>
   <label className="admin-setting-label">Maximum discount ₹<input className="admin-input" type="number" value={max} onChange={e=>setMax(e.target.value)}/></label>
   <label className="admin-setting-label">Expiry date<input className="admin-input" type="date" value={expiry} onChange={e=>setExpiry(e.target.value)}/></label>
   <label className="admin-setting-label">Usage limit<input className="admin-input" type="number" value={limit} onChange={e=>setLimit(e.target.value)}/></label>
   <button className="admin-primary" disabled={busy||!code.trim()} onClick={()=>void createPromo()}><Plus size={15}/> Create promo code</button>
  </section>
  <section className="admin-panel" style={{gridColumn:"1/-1"}}><div className="admin-panel-head"><div><h3>Admin Audit Log</h3><p>Recent settings, wallet and booking actions.</p></div><button className="admin-outline" onClick={()=>void load()}><RefreshCw size={14}/> Refresh</button></div>{audit.length===0?<div className="admin-empty">No admin activity recorded yet.</div>:<div className="admin-table-wrap"><table><thead><tr><th>Date</th><th>Admin</th><th>Action</th><th>Target</th><th>Details</th></tr></thead><tbody>{audit.map(row=><tr key={row.id}><td>{new Date(row.created_at).toLocaleString("en-IN")}</td><td>{row.admin_email||row.admin_user_id||"Admin"}</td><td>{row.action}</td><td>{row.target_type} · {row.target_id}</td><td><small>{JSON.stringify(row.details||{}).slice(0,180)}</small></td></tr>)}</tbody></table></div>}</section>
  {message&&<p className="admin-message" style={{gridColumn:"1/-1"}}>{message}</p>}
 </div>;
}
