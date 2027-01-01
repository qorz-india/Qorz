import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";
export const runtime = "nodejs";
const active = ["accepted","assigned","driver_assigned","driver_arrived","arrived","trip_started","in_progress"];
const ids = ["driver_arrived","driver_traffic","driver_cant_find_location","driver_at_gate"];
export async function GET(req: NextRequest) { return handle(req); }
export async function POST(req: NextRequest) { return handle(req); }
async function handle(req: NextRequest) {
  try {
    const token = req.headers.get("authorization")?.replace(/^Bearer\s+/i,"");
    if (!token) return NextResponse.json({error:"Session required"}, {status:401});
    const db = createClient(process.env.NEXT_PUBLIC_SUPABASE_URL!, process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY!, {global:{headers:{Authorization:"Bearer "+token}},auth:{persistSession:false,autoRefreshToken:false}});
    const {data:{user},error:authError}=await db.auth.getUser(token);
    if(authError||!user) return NextResponse.json({error:"Session expired"}, {status:401});
    const body=req.method==="POST"?await req.json():{};
    const bookingId=req.method==="GET"?req.nextUrl.searchParams.get("booking_id"):body.booking_id;
    if(typeof bookingId!=="string"||!bookingId) return NextResponse.json({error:"Booking required"},{status:400});
    const booking=await db.from("bookings").select("id").eq("id",bookingId).eq("assigned_driver_id",user.id).in("status",active).maybeSingle();
    if(booking.error) return NextResponse.json({error:booking.error.message},{status:403});
    if(!booking.data) return NextResponse.json({error:"Active assigned booking unavailable"},{status:403});
    if(req.method==="GET"){
      const result=await db.from("chat_messages").select("id,sender_type,message_type,quick_reply_id,original_text,english_text,created_at").eq("booking_id",bookingId).order("created_at",{ascending:true}).limit(200);
      if(result.error) return NextResponse.json({error:result.error.message},{status:403});
      return NextResponse.json({messages:result.data});
    }
    const quick=body.quick_reply_id;
    const original=typeof body.original_text==="string"?body.original_text.trim():"";
    const english=typeof body.english_text==="string"?body.english_text.trim():"";
    const lang=["en","kn","te","ta","hi"].includes(body.original_language)?body.original_language:"en";
    if(quick?!ids.includes(quick):(!original||original.length>1000)) return NextResponse.json({error:"Invalid message"},{status:400});
    const message={booking_id:bookingId,sender_id:user.id,sender_type:"driver",message_type:quick?"quick_reply":"text",...(quick?{quick_reply_id:quick,original_text:null,english_text:null}:{quick_reply_id:null,original_text:original,original_language:lang,english_text:english||original})};
    const result=await db.from("chat_messages").insert(message).select("id").single();
    if(result.error) return NextResponse.json({error:result.error.message},{status:403});
    // Deliver a data-only FCM message to the Customer's registered devices.
    // The chat write remains successful even if push delivery is temporarily unavailable.
    let notificationQueued = false;
    const serviceRoleKey = process.env.SUPABASE_SERVICE_ROLE_KEY;
    const supabaseUrl = process.env.NEXT_PUBLIC_SUPABASE_URL;
    if (serviceRoleKey && supabaseUrl) {
      try {
        const pushResponse = await fetch(supabaseUrl + "/functions/v1/notify-customer-chat", {
          method: "POST",
          headers: {
            apikey: serviceRoleKey,
            Authorization: "Bearer " + serviceRoleKey,
            "Content-Type": "application/json"
          },
          body: JSON.stringify({ message_id: result.data.id })
        });
        const pushResult = await pushResponse.json().catch(() => ({}));
        notificationQueued = pushResponse.ok && pushResult.ok === true && Number(pushResult.sent || 0) > 0;
        if (!pushResponse.ok || pushResult.ok !== true || Number(pushResult.sent || 0) === 0) {
          console.warn("QORZ customer chat push was not delivered to a registered device", {
            status: pushResponse.status,
            sent: Number(pushResult.sent || 0),
            reason: pushResult.reason || pushResult.error || "No successful FCM delivery."
          });
        }
      } catch (pushError) {
        console.error("QORZ customer chat push request failed", pushError);
      }
    }
    return NextResponse.json({ok:true, notificationQueued});
  } catch { return NextResponse.json({error:"Chat service unavailable"},{status:500}); }
}