import {NextRequest,NextResponse} from "next/server";
import {createClient} from "@supabase/supabase-js";
export const runtime="nodejs";
const uuid=/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
export async function POST(req:NextRequest){
 try{
  const token=req.headers.get("authorization")?.replace(/^Bearer\s+/i,"");
  if(!token)return NextResponse.json({error:"Admin sign-in required."},{status:401});
  const url=process.env.NEXT_PUBLIC_SUPABASE_URL!;
  const auth=createClient(url,process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY!,{auth:{persistSession:false,autoRefreshToken:false}});
  const {data,error}=await auth.auth.getUser(token);
  if(error||!data.user||!["admin","super_admin"].includes(data.user.app_metadata?.role))return NextResponse.json({error:"Not authorised."},{status:403});
  const body=await req.json();
  if(!body||typeof body!=="object"||Array.isArray(body))return NextResponse.json({error:"Invalid booking details."},{status:400});
  const customerId=String(body.customerId||""),requestId=String(body.requestId||"");
  const service=String(body.serviceType||"").trim(),vehicle=String(body.vehicleType||"").trim();
  const pickup=String(body.pickup||"").trim(),dropoff=String(body.dropoff||"").trim();
  const fare=body.fare===null||body.fare===undefined||typeof body.fare==="boolean"?NaN:Number(body.fare),scheduled=body.scheduledAt===null||body.scheduledAt===undefined||body.scheduledAt===""?null:typeof body.scheduledAt==="string"?new Date(body.scheduledAt):new Date(NaN);
  if(!uuid.test(customerId)||!uuid.test(requestId)||!["cab","driver","rental"].includes(service)||!pickup||!dropoff||pickup.length>500||dropoff.length>500||!Number.isFinite(fare)||fare<=0||fare>1000000||(scheduled&&!Number.isFinite(scheduled.getTime())))return NextResponse.json({error:"Invalid booking details."},{status:400});
  const db=createClient(url,process.env.SUPABASE_SERVICE_ROLE_KEY!,{auth:{persistSession:false,autoRefreshToken:false}});
  const {data:result,error:rpcError}=await db.rpc("admin_create_direct_booking",{p_customer_id:customerId,p_request_id:requestId,p_admin_id:data.user.id,p_service_type:service,p_vehicle_type:vehicle||null,p_pickup:pickup,p_dropoff:dropoff,p_fare:fare,p_scheduled_at:scheduled?.toISOString()||null});
  if(rpcError){
   if(rpcError.message==="Invalid booking")return NextResponse.json({error:"Invalid booking details."},{status:400});
   if(rpcError.message==="Request conflict")return NextResponse.json({error:"Request ID conflicts with an existing booking."},{status:409});
   if(rpcError.message==="Customer unavailable")return NextResponse.json({error:"Customer unavailable."},{status:422});
   return NextResponse.json({error:"Booking service unavailable. Retry with the same request."},{status:503});
  }
  return NextResponse.json(result);
 }catch{return NextResponse.json({error:"Could not process booking."},{status:400});}
}
