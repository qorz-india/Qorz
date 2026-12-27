import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";
export const runtime="nodejs";
async function clients(request:NextRequest){
 const token=request.headers.get("authorization")?.replace(/^Bearer\s+/i,"");
 if(!token)throw new Error("Admin sign-in required.");
 const url=process.env.NEXT_PUBLIC_SUPABASE_URL!,anon=createClient(url,process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY!,{auth:{persistSession:false,autoRefreshToken:false}});
 const {data,error}=await anon.auth.getUser(token);
 if(error||!data.user||!["admin","super_admin"].includes(data.user.app_metadata?.role))throw new Error("Only authorised QORZ admins can manage settings.");
 const db=createClient(url,process.env.SUPABASE_SERVICE_ROLE_KEY!,{auth:{persistSession:false,autoRefreshToken:false}});
 return {user:data.user,db};
}
export async function GET(request:NextRequest){
 try{const {db}=await clients(request);const {data,error}=await db.from("qorz_business_settings").select("key,value");if(error)throw error;const {data:logs}=await db.from("qorz_admin_audit_log").select("*").order("created_at",{ascending:false}).limit(100);return NextResponse.json({settings:Object.fromEntries((data||[]).map(x=>[x.key,x.value])),audit:logs||[]});}
 catch(e){return NextResponse.json({error:e instanceof Error?e.message:"Settings unavailable"},{status:403});}
}
export async function POST(request:NextRequest){
 try{
  const {db,user}=await clients(request);const body=await request.json();
  if(body.action==="save_setting"){
   const key=String(body.key||"");if(!["commission","fare"].includes(key))return NextResponse.json({error:"Invalid setting."},{status:400});
   const value=body.value;
   if(!value||typeof value!=="object"||Array.isArray(value))return NextResponse.json({error:"Invalid settings payload."},{status:400});
   const numeric=(v:unknown,max=Number.MAX_SAFE_INTEGER)=>typeof v==="number"&&Number.isFinite(v)&&v>=0&&v<=max;
   if(key==="commission"&&(!numeric(value.cab,5)||value.auto!==0||!numeric(value.spare_driver,100)||!numeric(value.city_local_base)))return NextResponse.json({error:"Invalid commission values. Cab maximum is 5% and Auto must remain 0%."},{status:400});
   if(key==="fare"&&(!["base_fare","per_km","per_minute","waiting_per_minute","night_charge"].every(k=>numeric(value[k]))||!numeric(value.waiting_free_minutes)||!Number.isInteger(value.waiting_free_minutes)||typeof value.surge_enabled!=="boolean"))return NextResponse.json({error:"Invalid fare values. Charges must be finite non-negative numbers and waiting minutes must be a whole number."},{status:400});
   const {error}=await db.from("qorz_business_settings").upsert({key,value,updated_at:new Date().toISOString(),updated_by:user.id},{onConflict:"key"});if(error)throw error;
   await db.from("qorz_admin_audit_log").insert({admin_user_id:user.id,admin_email:user.email,action:key+"_settings_updated",target_type:"business_settings",target_id:key,details:value});
   return NextResponse.json({success:true});
  }
  if(body.action==="create_promo"){
   const code=String(body.code||"").trim().toUpperCase(),discount=Number(body.discount_percent),max=Number(body.max_discount);
   if(!/^[A-Z0-9_-]{3,24}$/.test(code)||!Number.isFinite(discount)||discount<=0||discount>100||!Number.isFinite(max)||max<0)return NextResponse.json({error:"Check promo code, discount and maximum."},{status:400});
   const {error}=await db.from("qorz_promo_codes").insert({code,discount_percent:discount,max_discount:max,expires_at:body.expires_at||null,usage_limit:body.usage_limit||null,created_by:user.id});
   if(error)throw error;
   await db.from("qorz_admin_audit_log").insert({admin_user_id:user.id,admin_email:user.email,action:"promo_created",target_type:"promo",target_id:code,details:body});
   return NextResponse.json({success:true});
  }
  return NextResponse.json({error:"Unknown action."},{status:400});
 }catch(e){return NextResponse.json({error:e instanceof Error?e.message:"Could not save settings."},{status:400});}
}
