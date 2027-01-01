import { createClient } from "https://esm.sh/@supabase/supabase-js@2";
const cors = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "authorization, apikey, content-type, x-qorz-scheduled-dispatch", "Access-Control-Allow-Methods": "POST, OPTIONS" };
function json(body: unknown, status = 200) { return new Response(JSON.stringify(body), { status, headers: { ...cors, "Content-Type": "application/json", "Cache-Control": "no-store" } }); }
function b64(bytes: Uint8Array) { let s = ""; for (const b of bytes) s += String.fromCharCode(b); return btoa(s).replace(/=/g,"").replace(/\+/g,"-").replace(/\//g,"_"); }
function pemBytes(pem: string) { const raw = atob(pem.replace(/-----BEGIN PRIVATE KEY-----|-----END PRIVATE KEY-----|\s/g,"")); return Uint8Array.from(raw, c => c.charCodeAt(0)); }
async function firebaseAccessToken(account: any) {
 const now = Math.floor(Date.now()/1000), enc = (v: unknown) => b64(new TextEncoder().encode(JSON.stringify(v)));
 const unsigned = enc({alg:"RS256",typ:"JWT"})+"."+enc({iss:account.client_email,scope:"https://www.googleapis.com/auth/firebase.messaging",aud:"https://oauth2.googleapis.com/token",iat:now,exp:now+3600});
 const key = await crypto.subtle.importKey("pkcs8",pemBytes(account.private_key),{name:"RSASSA-PKCS1-v1_5",hash:"SHA-256"},false,["sign"]);
 const sig = new Uint8Array(await crypto.subtle.sign("RSASSA-PKCS1-v1_5",key,new TextEncoder().encode(unsigned)));
 const response = await fetch("https://oauth2.googleapis.com/token",{method:"POST",headers:{"Content-Type":"application/x-www-form-urlencoded"},body:new URLSearchParams({grant_type:"urn:ietf:params:oauth:grant-type:jwt-bearer",assertion:unsigned+"."+b64(sig)})});
 const result = await response.json(); if(!response.ok || !result.access_token) throw new Error("Firebase OAuth token exchange failed"); return String(result.access_token);
}
async function eventKey(value: unknown) {
 const bytes = new TextEncoder().encode(JSON.stringify(value));
 const digest = new Uint8Array(await crypto.subtle.digest("SHA-256", bytes));
 return Array.from(digest).map((b) => b.toString(16).padStart(2, "0")).join("");
}
Deno.serve(async req => {
 if(req.method==="OPTIONS") return new Response("ok",{headers:cors});
 if(req.method!=="POST") return json({error:"POST required"},405);
 const url=Deno.env.get("SUPABASE_URL"), serviceKey=Deno.env.get("SUPABASE_SERVICE_ROLE_KEY"), firebaseRaw=Deno.env.get("FIREBASE_SERVICE_ACCOUNT_JSON");
 if(!url || !serviceKey) return json({error:"Supabase environment is incomplete"},500);
 const secret=req.headers.get("x-qorz-scheduled-dispatch") || "";
 if(!secret) return json({error:"Internal notification authorization required"},401);
 const admin=createClient(url,serviceKey,{auth:{persistSession:false,autoRefreshToken:false}});
 const {data:ok,error:authError}=await admin.rpc("qorz_validate_scheduled_dispatch_secret",{p_secret:secret});
 if(authError || ok!==true) return json({error:"Notification authorization failed"},401);
 if(!firebaseRaw) return json({error:"FIREBASE_SERVICE_ACCOUNT_JSON is not configured"},503);
 let payload:any; try{payload=await req.json()}catch{return json({error:"Invalid JSON"},400)}
 const row=payload?.record || {}, id=String(row.id || "");
 if(payload?.table!=="qorz_notifications" || !id) return json({error:"Notification record is required"},400);
 if(String(row.recipient_group || "").toLowerCase()==="driver") return json({ok:true,sent:0,reason:"Driver-only announcement"});
 let account:any; try{account=JSON.parse(firebaseRaw)}catch{return json({error:"Firebase service-account JSON is invalid"},500)}
 if(!account.project_id || !account.client_email || !account.private_key) return json({error:"Firebase service account is incomplete"},500);
 const access=await firebaseAccessToken(account);
 let userIds:string[]=[];
 if(row.recipient_user_id) userIds=[String(row.recipient_user_id)];
 else if(["customer","all"].includes(String(row.recipient_group||"").toLowerCase())){
   for(let offset=0;;offset+=1000){
     const {data:customers,error}=await admin.from("customers").select("id").eq("is_blocked",false).order("id").range(offset,offset+999);
     if(error) return json({error:"Could not load Customer recipients"},500);
     const page=(customers||[]).map((x:any)=>String(x.id));
     userIds.push(...page);
     if(page.length<1000) break;
   }
 }
 if(!userIds.length) {
   await admin.from("qorz_notifications").update({delivery_status:"no_recipients"}).eq("id",id);
   return json({ok:true,sent:0,failed:0,reason:"No Customer recipients for this announcement"});
 }
 const tokens:any[]=[];
 for(let offset=0;offset<userIds.length;offset+=200){
   const {data,error}=await admin.from("customer_push_tokens").select("user_id,fcm_token").in("user_id",userIds.slice(offset,offset+200));
   if(error) return json({error:"Could not load Customer push tokens"},500);
   tokens.push(...(data||[]));
 }
 const unique=Array.from(new Map(tokens.map((x:any)=>[String(x.fcm_token||"").trim(),String(x.user_id)])).entries())
   .filter(([token])=>Boolean(token)).map(([token,user_id])=>({token,user_id}));
 const title=String(row.title||"QORZ Update").slice(0,120), body=String(row.message||"You have a new QORZ update.").slice(0,300);
 const results=await Promise.all(unique.map(async ({token,user_id})=>{
   const key=await eventKey({type:"customer-announcement",notification_id:id,token});
   const {error:claimError}=await admin.from("qorz_push_notification_events").insert({event_key:key});
   if(claimError?.code==="23505") return {token,ok:true,duplicate:true,result:{}};
   if(claimError) return {token,ok:false,duplicate:false,result:{error:{message:"Could not claim notification delivery"}}};
   try{
     const response=await fetch("https://fcm.googleapis.com/v1/projects/"+account.project_id+"/messages:send",{method:"POST",headers:{Authorization:"Bearer "+access,"Content-Type":"application/json"},body:JSON.stringify({message:{token,data:{type:"announcement",notification_id:id,title,body,image_url:String(row.image_url||"")},android:{priority:"HIGH",ttl:"86400s"}}})});
     const result=await response.json().catch(()=>({}));
     if(!response.ok) await admin.from("qorz_push_notification_events").delete().eq("event_key",key);
     if(result?.error?.details?.some((d:any)=>d?.errorCode==="UNREGISTERED")) await admin.from("customer_push_tokens").delete().eq("fcm_token",token);
     return {token,ok:response.ok,duplicate:false,result};
   }catch(error){
     await admin.from("qorz_push_notification_events").delete().eq("event_key",key);
     return {token,ok:false,duplicate:false,result:{error:{message:error instanceof Error?error.message:"FCM request failed"}}};
   }
 }));
 const sent=results.filter(x=>x.ok&&!x.duplicate).length;
 const duplicates=results.filter(x=>x.duplicate).length;
 const failed=results.filter(x=>!x.ok).length;
 const status=unique.length===0?"no_tokens":failed?(sent+duplicates?"partial":"failed"):"sent";
 const {error:statusError}=await admin.from("qorz_notifications").update({delivery_status:status}).eq("id",id);
 if(statusError) console.error("QORZ announcement delivery status update failed",statusError.message);
 console.log("QORZ Customer announcement push",{notification_id:id,recipient_count:userIds.length,token_count:unique.length,sent,duplicates,failed});
 return json({ok:sent+duplicates>0,sent,skipped_duplicates:duplicates,failed,delivery_status:status},failed&&!sent&&!duplicates?502:200);
});
