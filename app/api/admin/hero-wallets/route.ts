import {NextRequest,NextResponse} from "next/server";
import {createClient} from "@supabase/supabase-js";
export const runtime="nodejs";
export async function GET(req:NextRequest){
 const token=req.headers.get("authorization")?.replace(/^Bearer\s+/i,"");
 if(!token)return NextResponse.json({error:"Sign-in required"},{status:401});
 const url=process.env.NEXT_PUBLIC_SUPABASE_URL!;
 const auth=createClient(url,process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY!,{auth:{persistSession:false}});
 const {data,error}=await auth.auth.getUser(token);
 if(error||!data.user||!["admin","super_admin"].includes(data.user.app_metadata?.role))return NextResponse.json({error:"Finance access denied"},{status:403});
 const db=createClient(url,process.env.SUPABASE_SERVICE_ROLE_KEY!,{auth:{persistSession:false}});
 const queries=[db.from("recharge_wallet").select("hero_user_id,balance,currency,updated_at").order("updated_at",{ascending:false}).limit(500),db.from("withdrawal_wallet").select("hero_user_id,balance,currency,updated_at").order("updated_at",{ascending:false}).limit(500),db.from("recharge_history").select("id,hero_user_id,amount,provider,provider_order_id,provider_payment_id,status,balance_after,created_at,completed_at").order("created_at",{ascending:false}).limit(100),db.from("withdrawal_history").select("id,hero_user_id,amount,provider,provider_transfer_id,status,destination_type,destination_masked,failure_reason,created_at,completed_at").order("created_at",{ascending:false}).limit(100)];
 const results=await Promise.all(queries);
 if(results.some(r=>r.error))return NextResponse.json({error:"Wallet data unavailable"},{status:500});
 return NextResponse.json({recharge:results[0].data,withdrawal:results[1].data,recharges:results[2].data,payouts:results[3].data,limit:500},{headers:{"Cache-Control":"no-store"}});
}
