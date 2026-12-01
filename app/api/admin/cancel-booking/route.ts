import {NextRequest,NextResponse} from "next/server";
import {createClient} from "@supabase/supabase-js";
export const runtime="nodejs";
export async function POST(req:NextRequest){
 try{
  const token=req.headers.get("authorization")?.replace(/^Bearer\s+/i,"");if(!token)return NextResponse.json({error:"Admin sign-in required."},{status:401});
  const url=process.env.NEXT_PUBLIC_SUPABASE_URL!,anon=createClient(url,process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY!,{auth:{persistSession:false,autoRefreshToken:false}});
  const {data,error}=await anon.auth.getUser(token);if(error||!data.user||!["admin","super_admin"].includes(data.user.app_metadata?.role))return NextResponse.json({error:"Only authorised admins can cancel bookings."},{status:403});
  const {bookingId}=await req.json();if(!/^[0-9a-f-]{36}$/i.test(String(bookingId||"")))return NextResponse.json({error:"Invalid booking."},{status:400});
  const db=createClient(url,process.env.SUPABASE_SERVICE_ROLE_KEY!,{auth:{persistSession:false,autoRefreshToken:false}});
  const {data:result,error:rpcError}=await db.rpc("admin_cancel_booking_and_refund",{p_booking_id:bookingId,p_admin_id:data.user.id,p_admin_email:data.user.email||""});
  if(rpcError)throw rpcError;return NextResponse.json(result);
 }catch(e){return NextResponse.json({error:e instanceof Error?e.message:"Could not cancel booking."},{status:400});}
}
