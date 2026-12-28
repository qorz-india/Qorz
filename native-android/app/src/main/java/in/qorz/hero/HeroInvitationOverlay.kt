package `in`.qorz.hero

import android.app.*
import android.content.*
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import android.view.*
import android.widget.*
import org.json.JSONObject

internal object HeroAlertText {
    private val words = mapOf(
        "NEW BOOKING" to listOf("ಹೊಸ ಬುಕ್ಕಿಂಗ್","नई बुकिंग","புதிய முன்பதிவு","కొత్త బుకింగ్"),
        "PICKUP" to listOf("ಪಿಕಪ್","पिकअप","பிக்கப்","పికప్"),
        "DROP" to listOf("ಡ್ರಾಪ್","ड्रॉप","இறங்கும் இடம்","డ్రాప్"),
        "FARE" to listOf("ದರ","किराया","கட்டணம்","ఛార్జీ"),
        "DISTANCE" to listOf("ದೂರ","दूरी","தூரம்","దూరం"),
        "ETA" to listOf("ಅಂದಾಜು ಸಮಯ","अनुमानित समय","மதிப்பிடப்பட்ட நேரம்","అంచనా సమయం"),
        "ACCEPT" to listOf("ಸ್ವೀಕರಿಸಿ","स्वीकारें","ஏற்கவும்","అంగీకరించు"),
        "IGNORE" to listOf("ನಿರ್ಲಕ್ಷಿಸಿ","अनदेखा करें","புறக்கணி","విస్మరించు"),
        "CUSTOMER" to listOf("ಗ್ರಾಹಕ","ग्राहक","வாடிக்கையாளர்","కస్టమర్"),
        "MIN" to listOf("ನಿಮಿಷ","मिनट","நிமிடம்","నిమిషాలు")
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
    fun details(c:Context,j:JSONObject):String = buildString {
        append(t(c,"CUSTOMER")).append(": ").append(value(j,"customer_name"))
        append("\n").append(t(c,"PICKUP")).append(": ").append(value(j,"pickup","pickup_address"))
        append("\n").append(t(c,"DISTANCE")).append(": ").append(distance(j,"pickup_distance_km","pickup_distance")).append(" · ").append(t(c,"ETA")).append(": ").append(eta(j,"pickup_eta","pickup_eta_minutes"))
        append("\n").append(t(c,"DROP")).append(": ").append(value(j,"drop","dropoff","drop_address"))
        append("\n").append(t(c,"DISTANCE")).append(": ").append(distance(j,"trip_distance_km","distance_km","distance","km")).append(" · ").append(t(c,"ETA")).append(": ").append(eta(j,"trip_eta","drop_eta","trip_eta_minutes","eta_minutes"))
        append("\n").append(t(c,"FARE")).append(": ₹").append(fare(j))
    }
}

internal class HeroInvitationOverlay(private val service: FloatingBubbleService) {
    private var view: View?=null
    private val wm get()=service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    fun hide(){ view?.let{runCatching{wm.removeView(it)}};view=null }
    private fun dp(v:Int)=(v*service.resources.displayMetrics.density).toInt()
    private fun text(s:String,size:Float,bold:Boolean=false)=TextView(service).apply { text=s;textSize=size;setTextColor(Color.BLACK); if(bold)setTypeface(null,Typeface.BOLD) }
    fun show(j:JSONObject){
        hide()
        if(!Settings.canDrawOverlays(service))return
        val id=j.optString("booking_id"); if(id.isBlank())return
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
        location(HeroAlertText.t(service,"PICKUP"),HeroAlertText.value(j,"pickup","pickup_address"),HeroAlertText.distance(j,"pickup_distance_km","pickup_distance")+" · "+HeroAlertText.eta(j,"pickup_eta","pickup_eta_minutes"))
        location(HeroAlertText.t(service,"DROP"),HeroAlertText.value(j,"drop","dropoff","drop_address"),HeroAlertText.distance(j,"trip_distance_km","distance_km","distance","km")+" · "+HeroAlertText.eta(j,"trip_eta","drop_eta","trip_eta_minutes","eta_minutes"))
        val row=LinearLayout(service).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
        fun button(label:String,normal:Int,flash:Int,action:String):TextView{
            val b=text(label,16f,true).apply{gravity=Gravity.CENTER;setBackgroundColor(normal);setPadding(dp(6),0,dp(6),0)}
            b.setOnClickListener { b.setBackgroundColor(flash);b.isEnabled=false;root.postDelayed({service.handleInvitationAction(action,id)},300L) }
            return b
        }
        val accept=button(HeroAlertText.t(service,"ACCEPT"),0xffb9efc8.toInt(),0xff138c45.toInt(),BookingActionReceiver.ACTION_ACCEPT)
        val ignore=button(HeroAlertText.t(service,"IGNORE"),0xffdf3030.toInt(),0xffffb1b1.toInt(),BookingActionReceiver.ACTION_REJECT)
        row.addView(accept,LinearLayout.LayoutParams(0,dp(48),1f).apply{rightMargin=dp(6)})
        row.addView(ignore,LinearLayout.LayoutParams(0,dp(48),1f).apply{leftMargin=dp(6)})
        root.addView(row,LinearLayout.LayoutParams(-1,dp(48)).apply{topMargin=dp(8)})
        val m=service.resources.displayMetrics
        val params=WindowManager.LayoutParams(m.widthPixels-dp(24),(m.heightPixels*0.4f).toInt(),WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT).apply{gravity=Gravity.TOP or Gravity.CENTER_HORIZONTAL;y=dp(48)}
        try{wm.addView(root,params);view=root}catch(_:Exception){view=null}
    }
}

/** Explicit driver-authorized alarm volume boost; never changes ringer mode or DND policy. */
internal class HeroAlarmVolume(private val c:Context){
    private val a=c.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var previous:Int?=null
    private var applied:Int?=null
    fun boost(){
        if(previous!=null)return
        val max=a.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        val old=a.getStreamVolume(AudioManager.STREAM_ALARM)
        previous=old
        try{a.setStreamVolume(AudioManager.STREAM_ALARM,max,0);applied=a.getStreamVolume(AudioManager.STREAM_ALARM)}catch(_:SecurityException){previous=null}
    }
    fun restore(){
        val old=previous;val set=applied;previous=null;applied=null
        if(old!=null && set!=null && a.getStreamVolume(AudioManager.STREAM_ALARM)==set)runCatching{a.setStreamVolume(AudioManager.STREAM_ALARM,old,0)}
    }
    fun enableChannelBypass(channel:NotificationChannel){
        val nm=c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if(nm.isNotificationPolicyAccessGranted)channel.setBypassDnd(true)
    }
}
