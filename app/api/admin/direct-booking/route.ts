import {NextRequest,NextResponse} from "next/server";
import {createClient} from "@supabase/supabase-js";
export const runtime="nodejs";
const uuid=/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
export async function POST(req:NextRequest){
 try{
  const token=req.headers.get("authorization")?.replace(/^Bearer\s+/i,"");
  if(!token)return NextResponse.json({error:"Admin sign-in required."},{status:401});
  const url=process.env.NEXT_PUBLIC_SUPABASE_URL;
  const anonKey=process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
  const serviceKey=process.env.SUPABASE_SERVICE_ROLE_KEY;
  if(!url||!anonKey||!serviceKey)return NextResponse.json({error:"Booking service unavailable. Retry with the same request."},{status:503});
  const auth=createClient(url,anonKey,{auth:{persistSession:false,autoRefreshToken:false}});
  const {data,error}=await auth.auth.getUser(token);
  if(error){
   if(error.status===401||error.status===403)return NextResponse.json({error:"Not authorised."},{status:403});
   return NextResponse.json({error:"Booking service unavailable. Retry with the same request."},{status:503});
  }
  if(!data.user||!["admin","super_admin"].includes(data.user.app_metadata?.role))return NextResponse.json({error:"Not authorised."},{status:403});
  let body:unknown;
  try{body=await req.json();}catch{return NextResponse.json({error:"Invalid booking details."},{status:400});}
  if(!body||typeof body!=="object"||Array.isArray(body))return NextResponse.json({error:"Invalid booking details."},{status:400});
  const booking=body as Record<string,unknown>;
  const customerId=String(booking.customerId||""),requestId=String(booking.requestId||"");
  const service=String(booking.serviceType||"").trim(),vehicle=String(booking.vehicleType||"").trim();
  const pickup=String(booking.pickup||"").trim(),dropoff=String(booking.dropoff||"").trim();
  const fare=booking.fare===null||booking.fare===undefined||typeof booking.fare==="boolean"?NaN:Number(booking.fare),scheduled=booking.scheduledAt===null||booking.scheduledAt===undefined||booking.scheduledAt===""?null:typeof booking.scheduledAt==="string"?new Date(booking.scheduledAt):new Date(NaN);
  if(!uuid.test(customerId)||!uuid.test(requestId)||!["cab","driver","rental"].includes(service)||!pickup||!dropoff||pickup.length>500||dropoff.length>500||!Number.isFinite(fare)||fare<=0||fare>1000000||(scheduled&&!Number.isFinite(scheduled.getTime())))return NextResponse.json({error:"Invalid booking details."},{status:400});
  const db=createClient(url,serviceKey,{auth:{persistSession:false,autoRefreshToken:false}});
  const {data:result,error:rpcError}=await db.rpc("admin_create_direct_booking",{p_customer_id:customerId,p_request_id:requestId,p_admin_id:data.user.id,p_service_type:service,p_vehicle_type:vehicle||null,p_pickup:pickup,p_dropoff:dropoff,p_fare:fare,p_scheduled_at:scheduled?.toISOString()||null});
  if(rpcError){
   if(rpcError.message==="Invalid booking")return NextResponse.json({error:"Invalid booking details."},{status:400});
   if(rpcError.message==="Request conflict")return NextResponse.json({error:"Request ID conflicts with an existing booking."},{status:409});
   if(rpcError.message==="Customer unavailable")return NextResponse.json({error:"Customer unavailable."},{status:422});
   return NextResponse.json({error:"Booking service unavailable. Retry with the same request."},{status:503});
  }
  return NextResponse.json(result);
 }catch{return NextResponse.json({error:"Booking service unavailable. Retry with the same request."},{status:503});}
}
