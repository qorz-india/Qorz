package `in`.qorz.hero

import android.content.*
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Build
import android.provider.Settings
import android.view.*
import android.widget.*
import org.json.JSONObject

// One shared layout contract for the foreground invitation and background system overlay.
internal object HeroAlertText {
    private val words = mapOf(
        "NEW BOOKING" to listOf("ಹೊಸ ಬುಕ್ಕಿಂಗ್","नई बुकिंग","புதிய முன்பதிவு","కొత్త బుకింగ్"),
        "PICKUP" to listOf("ಪಿಕಪ್","पिकअप","பிக்கப்","పికప్"),
        "VEHICLE" to listOf("ವಾಹನ","वाहन","வாகனம்","వాహనం"),
        "DROP" to listOf("ಡ್ರಾಪ್","ड्रॉप","இறங்கும் இடம்","డ్రాప్"),
        "FARE" to listOf("ದರ","किराया","கட்டணம்","ఛార్జీ"),
        "DISTANCE" to listOf("ದೂರ","दूरी","தூரம்","దూరం"),
        "ETA" to listOf("ಅಂದಾಜು ಸಮಯ","अनुमानित समय","மதிப்பிடப்பட்ட நேரம்","అంచనా సమయం"),
        "ACCEPT" to listOf("ಸ್ವೀಕರಿಸಿ","स्वीकारें","ஏற்கவும்","అంగీకరించు"),
        "IGNORE" to listOf("ನಿರ್ಲಕ್ಷಿಸಿ","अनदेखा करें","புறக்கணி","విస్మరించు"),
        "CUSTOMER" to listOf("ಗ್ರಾಹಕ","ग्राहक","வாடிக்கையாளர்","కస్టమర్"),
        "MIN" to listOf("ನಿಮಿಷ","मिनट","நிமிடம்","నిమిషాలు"),
        "START TIME" to listOf("ಪ್ರಾರಂಭ ಸಮಯ","शुरू होने का समय","தொடக்க நேரம்","ప్రారంభ సమయం")
    )
    fun t(c: Context, key: String): String {
        val lang=c.getSharedPreferences("qorz_partner_preferences",Context.MODE_PRIVATE).getString("language","English")
        val i=when(lang){"ಕನ್ನಡ"->0;"हिन्दी"->1;"தமிழ்"->2;"తెలుగు"->3;else->-1}
        return if(i<0) key else words[key]?.get(i) ?: key
    }
    fun value(j: JSONObject, vararg keys: String): String {
        val sources = listOfNotNull(j, j.optJSONObject("booking_details"), j.optJSONObject("details"))
        return keys.asSequence().flatMap { key -> sources.asSequence().map { it.optString(key, "") } }
            .firstOrNull { it.isNotBlank() && it != "null" && it != "—" } ?: "—"
    }
    fun distance(j: JSONObject, vararg keys: String): String {
        val v = value(j, *keys)
        val n = v.toDoubleOrNull()
        return when { n != null && n.isFinite() && n >= 0 -> String.format(java.util.Locale.US, "%.1f km", n); v == "—" -> v; v.contains("km", true) -> v; else -> "$v km" }
    }
    fun eta(j: JSONObject, vararg keys: String): String {
        val v = value(j, *keys)
        val n = v.toDoubleOrNull()
        return when { n != null && n.isFinite() && n > 0 -> "${kotlin.math.ceil(n).toInt()} min"; v == "—" || n != null -> "—"; v.contains("min", true) -> v; else -> "$v min" }
    }
    fun fare(j: JSONObject): String {
        val v = value(j, "estimated_fare", "fare", "payment_amount")
        val n = v.toDoubleOrNull() ?: return "—"
        return if (n.isFinite() && n >= 0) kotlin.math.floor(n + 0.5).toLong().toString() else "—"
    }
    fun scheduledTime(j: JSONObject): String {
        val raw = value(j, "scheduled_at")
        if (raw == "—") return raw
        return runCatching {
            java.time.Instant.parse(raw).atZone(java.time.ZoneId.systemDefault())
                .format(java.time.format.DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a", java.util.Locale.getDefault()))
        }.getOrElse { raw.replace("T", " ").removeSuffix("Z").take(16) }
    }
    fun details(c:Context,j:JSONObject):String = buildString {
        append(t(c,"CUSTOMER")).append(": ").append(value(j,"customer_name"))
        append("\n").append(t(c,"PICKUP")).append(": ").append(value(j,"pickup","pickup_address"))
        append("\n").append(t(c,"DISTANCE")).append(": ").append(distance(j,"pickup_distance_km","pickup_distance")).append(" · ").append(t(c,"ETA")).append(": ").append(eta(j,"pickup_eta","pickup_eta_minutes"))
        append("\n").append(t(c,"DROP")).append(": ").append(value(j,"drop","dropoff","drop_address"))
        append("\n").append(t(c,"DISTANCE")).append(": ").append(distance(j,"trip_distance_km","distance_km","distance","km")).append(" · ").append(t(c,"ETA")).append(": ").append(eta(j,"trip_eta","drop_eta","trip_eta_minutes","eta_minutes"))
        if (j.optBoolean("is_driver_booking")) append("\n").append(t(c,"START TIME")).append(": ").append(scheduledTime(j))
        append("\n").append(t(c,"FARE")).append(": ₹").append(fare(j))
    }
}

internal class HeroInvitationOverlay(private val service: FloatingBubbleService) {
    private var view: View?=null
    private val wm get()=service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    fun hide(){ view?.let{runCatching{wm.removeView(it)}};view=null }
    private fun dp(v:Int)=(v*service.resources.displayMetrics.density).toInt()
    private fun text(s:String,size:Float,bold:Boolean=false)=TextView(service).apply { text=s;textSize=size;setTextColor(Color.BLACK); if(bold)setTypeface(null,Typeface.BOLD) }
    fun show(j:JSONObject): Boolean {
        hide()
        if(!Settings.canDrawOverlays(service))return false
        val id=j.optString("booking_id"); if(id.isBlank())return false
        val root=LinearLayout(service).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(18),dp(12),dp(18),dp(12));gravity=Gravity.CENTER_VERTICAL;background=android.graphics.drawable.GradientDrawable().apply{setColor(Color.rgb(255,239,220));cornerRadius=dp(22).toFloat();setStroke(dp(2),Color.rgb(245,110,22))}}
        val top=LinearLayout(service).apply{gravity=Gravity.CENTER_VERTICAL}
        top.addView(text(HeroAlertText.t(service,"NEW BOOKING"),17f,true),LinearLayout.LayoutParams(0,-2,1f))
        top.addView(text("₹"+HeroAlertText.fare(j),28f,true))
        root.addView(top)
        fun location(label:String,address:String,metrics:String){
            root.addView(text(label,14f,true))
            root.addView(text(address,14f).apply{maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END})
            root.addView(text(metrics,13f).apply{setTextColor(Color.DKGRAY)})
        }
        val isDriverBooking = j.optBoolean("is_driver_booking") ||
            j.optString("service_type").startsWith("driver_", true) ||
            j.optJSONObject("booking_details")?.optString("service").equals("driver", true)
        val vehicle = HeroAlertText.value(j,"vehicle_type","vehicleType","vehicle_category","vehicle")
        val transmission = HeroAlertText.value(j,"transmission")
        root.addView(text(
            HeroAlertText.t(service,"VEHICLE")+": "+vehicle +
                if (isDriverBooking && transmission != "—") " · $transmission" else "",
            14f,true
        ))
        if (isDriverBooking) {
            root.addView(text(HeroAlertText.t(service,"START TIME")+": "+HeroAlertText.scheduledTime(j),13f,true))
        }
        location(HeroAlertText.t(service,"PICKUP"),HeroAlertText.value(j,"pickup","pickup_address"),HeroAlertText.distance(j,"pickup_distance_km","pickup_distance")+" · "+HeroAlertText.eta(j,"pickup_eta","pickup_eta_minutes"))
        location(HeroAlertText.t(service,"DROP"),HeroAlertText.value(j,"drop","dropoff","drop_address"),HeroAlertText.distance(j,"trip_distance_km","distance_km","distance","km")+" · "+HeroAlertText.eta(j,"trip_eta","drop_eta","trip_eta_minutes","eta_minutes"))
        val row=LinearLayout(service).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
        fun button(label:String,normal:Int,flash:Int,action:String):TextView{
            val b=text(label,16f,true).apply{gravity=Gravity.CENTER;setBackgroundColor(normal);setPadding(dp(6),0,dp(6),0)}
            b.setOnClickListener { b.setBackgroundColor(flash);b.isEnabled=false;root.postDelayed({service.handleInvitationAction(action,id)},300L) }
            return b
        }
        val accept=button(HeroAlertText.t(service,"ACCEPT"),0xffb9efc8.toInt(),0xff138c45.toInt(),BookingActionReceiver.ACTION_ACCEPT)
        val ignoreAction = if (isDriverBooking) BookingActionReceiver.ACTION_DISMISS else BookingActionReceiver.ACTION_REJECT
        val ignore=button(HeroAlertText.t(service,"IGNORE"),0xffdf3030.toInt(),0xffffb1b1.toInt(),ignoreAction)
        row.addView(accept,LinearLayout.LayoutParams(0,dp(48),1f).apply{rightMargin=dp(6)})
        row.addView(ignore,LinearLayout.LayoutParams(0,dp(48),1f).apply{leftMargin=dp(6)})
        root.addView(row,LinearLayout.LayoutParams(-1,dp(48)).apply{topMargin=dp(8)})
        val m=service.resources.displayMetrics
        val scroll=ScrollView(service).apply { isFillViewport=false; addView(root,android.widget.FrameLayout.LayoutParams(-1,android.widget.FrameLayout.LayoutParams.WRAP_CONTENT)) }
        val minY = dp(32)
        val maxY = (m.heightPixels - dp(96)).coerceAtLeast(minY)
        val params=WindowManager.LayoutParams(m.widthPixels-dp(24),WindowManager.LayoutParams.WRAP_CONTENT,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT).apply{gravity=Gravity.TOP or Gravity.START;x=dp(12);y=dp(48)}
        var downRawX = 0f
        var downRawY = 0f
        var startY = params.y
        var dragged = false
        val touchSlop = dp(8)
        // A horizontal swipe in either direction dismisses the invitation.
        // A vertical drag moves it freely without changing Accept/Ignore actions.
        root.setOnTouchListener { target, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startY = params.y
                    dragged = false
                    target.parent?.requestDisallowInterceptTouchEvent(true)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (kotlin.math.abs(dx) > touchSlop && kotlin.math.abs(dx) > kotlin.math.abs(dy)) {
                        hide()
                        true
                    } else if (kotlin.math.abs(dy) > touchSlop && kotlin.math.abs(dy) > kotlin.math.abs(dx)) {
                        dragged = true
                        params.y = (startY + dy).coerceIn(minY, maxY)
                        try { wm.updateViewLayout(scroll, params) } catch (_: Exception) {}
                        true
                    } else true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    target.parent?.requestDisallowInterceptTouchEvent(false)
                    dragged
                }
                else -> false
            }
        }
        return try {
            wm.addView(scroll,params)
            view=scroll
            true
        } catch (error: Exception) {
            view=null
            android.util.Log.w("QORZ_HERO_OVERLAY", "Could not attach booking overlay; using notification fallback", error)
            false
        }
    }
}

