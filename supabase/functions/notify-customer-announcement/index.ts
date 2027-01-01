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
 const access=await firebaseAccessToken(account);
 let userIds:string[]=[];
 if(row.recipient_user_id) userIds=[String(row.recipient_user_id)];
 else if(["customer","all"].includes(String(row.recipient_group||"").toLowerCase())){
   const {data:customers,error}=await admin.from("customers").select("id").eq("is_blocked",false);
   if(error) return json({error:"Could not load Customer recipients"},500);
   userIds=(customers||[]).map((x:any)=>String(x.id));
 }
 if(!userIds.length) return json({ok:true,sent:0,reason:"No Customer recipients for this announcement"});
 const {data:tokens,error:tokenError}=await admin.from("customer_push_tokens").select("user_id,fcm_token").in("user_id",userIds);
 if(tokenError) return json({error:"Could not load Customer push tokens"},500);
 const unique=Array.from(new Set((tokens||[]).map((x:any)=>String(x.fcm_token||"").trim()).filter(Boolean)));
 const title=String(row.title||"QORZ Update").slice(0,120), body=String(row.message||"You have a new QORZ update.").slice(0,300);
 const results=await Promise.all(unique.map(async token=>{
   const response=await fetch("https://fcm.googleapis.com/v1/projects/"+account.project_id+"/messages:send",{method:"POST",headers:{Authorization:"Bearer "+access,"Content-Type":"application/json"},body:JSON.stringify({message:{token,data:{type:"announcement",notification_id:id,title,body,image_url:String(row.image_url||"")},android:{priority:"HIGH",ttl:"86400s"}}})});
   const result=await response.json().catch(()=>({})); return {token,ok:response.ok,result};
 }));
 const sent=results.filter(x=>x.ok).length;
 const invalid=results.filter(x=>x.result?.error?.details?.some((d:any)=>d?.errorCode==="UNREGISTERED")).map(x=>x.token);
 if(invalid.length) await admin.from("customer_push_tokens").delete().in("fcm_token",invalid);
 console.log("QORZ Customer announcement push",{notification_id:id,recipient_count:userIds.length,token_count:unique.length,sent,failed:unique.length-sent});
 return json({ok:sent>0,sent,failed:unique.length-sent},sent>0?200:502);
});
