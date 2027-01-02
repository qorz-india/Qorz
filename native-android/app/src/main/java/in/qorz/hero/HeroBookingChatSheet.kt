package `in`.qorz.hero

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslatorOptions
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.common.model.DownloadConditions
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject
import kotlin.coroutines.resume

private const val chatPath="/api/partner/native-booking-chat"
private fun lang()=when(QorzI18n.language.value.trim().lowercase()){"kannada","ಕನ್ನಡ"->"kn";"telugu","తెలుగు"->"te";"tamil","தமிழ்"->"ta";"hindi","हिन्दी","हिंदी"->"hi";else->"en"}
private val quick=mapOf(
 "driver_arrived" to listOf("I have arrived","ನಾನು ಬಂದಿದ್ದೇನೆ","నేను వచ్చాను","நான் வந்துவிட்டேன்","मैं पहुँच गया हूँ"),
 "driver_traffic" to listOf("I am in traffic","ನಾನು ಟ್ರಾಫಿಕ್‌ನಲ್ಲಿ ಇದ್ದೇನೆ","నేను ట్రాఫిక్‌లో ఉన్నాను","நான் போக்குவரத்து நெரிசலில் இருக்கிறேன்","मैं ट्रैफिक में हूँ"),
 "driver_cant_find_location" to listOf("I cannot find your location","ನಿಮ್ಮ ಸ್ಥಳ ಸಿಗುತ್ತಿಲ್ಲ","మీ స్థానం కనిపించడం లేదు","உங்கள் இடத்தைக் கண்டுபிடிக்க முடியவில்லை","आपकी लोकेशन नहीं मिल रही है"),
 "driver_at_gate" to listOf("I am at the gate","ನಾನು ಗೇಟ್ ಬಳಿ ಇದ್ದೇನೆ","నేను గేట్ వద్ద ఉన్నాను","நான் வாசலில் இருக்கிறேன்","मैं गेट पर हूँ"),
 "customer_here" to listOf("I am here","ನಾನು ಇಲ್ಲಿದ್ದೇನೆ","నేను ఇక్కడ ఉన్నాను","நான் இங்கே இருக்கிறேன்","मैं यहाँ हूँ"),
 "customer_2min" to listOf("I will be there in 2 minutes","ನಾನು 2 ನಿಮಿಷಗಳಲ್ಲಿ ಬರುತ್ತೇನೆ","నేను 2 నిమిషాల్లో వస్తాను","நான் 2 நிமிடங்களில் வந்துவிடுவேன்","मैं 2 मिनट में पहुँचूँगा"),
 "customer_at_gate" to listOf("I am at the gate","ನಾನು ಗೇಟ್ ಬಳಿ ಇದ್ದೇನೆ","నేను గేట్ వద్ద ఉన్నాను","நான் வாசலில் இருக்கிறேன்","मैं गेट पर हूँ"),
 "customer_cant_see" to listOf("I cannot see you","ನನಗೆ ನೀವು ಕಾಣಿಸುತ್ತಿಲ್ಲ","మీరు నాకు కనిపించడం లేదు","எனக்கு உங்களைப் பார்க்க முடியவில்லை","मुझे आप दिखाई नहीं दे रहे हैं"))
internal val heroQuickReplyIds = listOf(
 "driver_arrived",
 "driver_traffic",
 "driver_cant_find_location",
 "driver_at_gate"
)
private fun label(id:String):String { val index=listOf("en","kn","te","ta","hi").indexOf(lang()).coerceAtLeast(0); return quick[id]?.get(index) ?: id }
private suspend fun translate(text:String,from:String,to:String):String {
 if(from==to||text.isBlank())return text
 val client=Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(from).setTargetLanguage(to).build())
 try {
  val ready=suspendCancellableCoroutine<Boolean>{c->client.downloadModelIfNeeded(DownloadConditions.Builder().build()).addOnSuccessListener{if(c.isActive)c.resume(true)}.addOnFailureListener{if(c.isActive)c.resume(false)}}
  if(!ready)return text
  return suspendCancellableCoroutine {c->client.translate(text).addOnSuccessListener{if(c.isActive)c.resume(it)}.addOnFailureListener{if(c.isActive)c.resume(text)}}
 } catch (_:Exception){return text} finally {client.close()}
}
@Composable internal fun HeroChatWatcher(activity:MainActivity,id:String,open:Boolean,onUnread:(Int)->Unit){
  val context=LocalContext.current
  LaunchedEffect(id,open){
   if(id.isBlank())return@LaunchedEffect
   val prefs=context.getSharedPreferences("hero_chat_unread_v1",Context.MODE_PRIVATE)
   var baseline=prefs.getString(id,"").orEmpty()
   while(true){
    val r=activity.authenticatedGet("$chatPath?booking_id="+id)
    if(r.ok){
     val a=r.body.optJSONArray("messages")
     val customerMessages=mutableListOf<JSONObject>()
     if(a!=null)for(i in 0 until a.length()){
      val m=a.optJSONObject(i)?:continue
      if(m.optString("sender_type")=="customer")customerMessages.add(m)
     }
     val baselineIndex=customerMessages.indexOfFirst{it.optString("id")==baseline}
     val unread=when{
      baseline.isBlank()->customerMessages.size
      baselineIndex>=0->customerMessages.size-baselineIndex-1
      else->customerMessages.size
     }.coerceAtLeast(0)
     val latest=customerMessages.lastOrNull()?.optString("id")?.takeIf{it.isNotBlank()}?:baseline
     if(open){
      baseline=latest
      prefs.edit().putString(id,latest).apply()
      onUnread(0)
     }else onUnread(unread)
    }
    delay(3000)
   }
  }
 }
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun HeroBookingChatSheet(activity:MainActivity,id:String,onClose:()->Unit){
 var messages by remember(id){mutableStateOf<List<JSONObject>>(emptyList())}
 var draft by remember(id){mutableStateOf("")};var error by remember(id){mutableStateOf("")};var sending by remember(id){mutableStateOf(false)}
 var loading by remember(id){mutableStateOf(true)}
 var hasLoaded by remember(id){mutableStateOf(false)}
 val scope=rememberCoroutineScope()
 suspend fun refresh(forceLoading:Boolean=false){
  if(!hasLoaded||forceLoading)loading=true
  try {
   val r=activity.authenticatedGet("$chatPath?booking_id="+id)
   if(!r.ok){error=r.message.ifBlank{QorzI18n.t("Unable to load chat. Please retry.")};hasLoaded=true;loading=false;return}
   val a=r.body.optJSONArray("messages"); val list=mutableListOf<JSONObject>()
   if(a!=null)for(i in 0 until a.length()){val m=a.optJSONObject(i)?:continue; if(m.optString("message_type")=="text"){val en=m.optString("english_text").ifBlank{m.optString("original_text")};m.put("display",translate(en,"en",lang()))};list.add(m)}
   messages=list;error="";hasLoaded=true;loading=false
  } catch(e:Exception) {
   error=e.message?:QorzI18n.t("Unable to load chat. Please retry.")
   hasLoaded=true;loading=false
  }
 }
 LaunchedEffect(id){while(true){refresh();delay(3000)}}
 LaunchedEffect(id){ QorzChatEvents.version.collect { refresh() } }
 BackHandler(onBack=onClose)
 ModalBottomSheet(onDismissRequest=onClose){
  Column(Modifier.fillMaxWidth().padding(horizontal=16.dp, vertical=12.dp)){
   Text(QorzI18n.t("Chat with customer"),style=MaterialTheme.typography.titleLarge,color=MaterialTheme.colorScheme.onSurface,fontWeight=androidx.compose.ui.text.font.FontWeight.Bold)
   Text(QorzI18n.t("Messages between you (Hero) and the customer for this booking."),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
   Spacer(Modifier.height(12.dp))
   if(loading) {
    HeroFeedbackPanel(
     title=QorzI18n.t("Loading chat messages"),
     message=QorzI18n.t("Please wait while the conversation is retrieved."),
     loading=true
    )
   } else if(error.isNotBlank()) {
    HeroFeedbackPanel(
     title=QorzI18n.t("Chat could not be refreshed"),
     message=error,
     isError=true,
     actionLabel=QorzI18n.t("RETRY"),
     onAction={scope.launch{refresh(forceLoading=true)}}
    )
   } else if(messages.isEmpty()) {
    HeroFeedbackPanel(
     title=QorzI18n.t("No messages yet"),
     message=QorzI18n.t("Send a message to your customer when you need help.")
    )
   } else {
    LazyColumn(Modifier.weight(1f,false),contentPadding=PaddingValues(vertical=6.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){items(messages){m->
     val mine=m.optString("sender_type")=="driver"
     val message=if(m.optString("message_type")=="quick_reply") label(m.optString("quick_reply_id")) else m.optString("display").ifBlank{m.optString("original_text")}
     Row(Modifier.fillMaxWidth(),horizontalArrangement=if(mine)Arrangement.End else Arrangement.Start){
      Surface(color=if(mine)HeroDesign.Canvas else Color(0xFFF1F3F5),shape=RoundedCornerShape(topStart=16.dp,topEnd=16.dp,bottomStart=if(mine)16.dp else 4.dp,bottomEnd=if(mine)4.dp else 16.dp),border=androidx.compose.foundation.BorderStroke(1.dp,if(mine)Color(0xFFFFD2B0) else MaterialTheme.colorScheme.outline),modifier=Modifier.widthIn(max=300.dp)){
       Column(Modifier.padding(horizontal=13.dp,vertical=9.dp)){
        Text(if(mine)QorzI18n.t("You (Hero)") else QorzI18n.t("Customer"),style=MaterialTheme.typography.labelSmall,color=if(mine)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,fontWeight=androidx.compose.ui.text.font.FontWeight.Bold)
        Spacer(Modifier.height(3.dp))
        Text(message,color=MaterialTheme.colorScheme.onSurface,style=MaterialTheme.typography.bodyMedium)
       }
      }
     }
    }}
   }
   if(sending) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Center,verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){CircularProgressIndicator(Modifier.size(14.dp),strokeWidth=2.dp);Spacer(Modifier.width(8.dp));Text(QorzI18n.t("Sending message…"),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.primary)}
   Text(QorzI18n.t("QUICK MESSAGES"),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant,fontWeight=androidx.compose.ui.text.font.FontWeight.Bold)
   Column(verticalArrangement=Arrangement.spacedBy(2.dp)){quick.keys.filter{it in heroQuickReplyIds}.chunked(2).forEach{row->Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){row.forEach{k->OutlinedButton(onClick={if(!sending)scope.launch{sending=true;error="";try{val r=activity.authenticatedPost(chatPath,JSONObject().put("booking_id",id).put("quick_reply_id",k));if(r.ok)refresh() else error=r.message.ifBlank{QorzI18n.t("Message not sent. Try again.")}}catch(e:Exception){error=e.message?: QorzI18n.t("Message not sent. Try again.")}finally{sending=false}}},enabled=!sending,modifier=Modifier.weight(1f),contentPadding=PaddingValues(horizontal=8.dp,vertical=6.dp)){Text(label(k),maxLines=2,style=MaterialTheme.typography.labelSmall)}}}}}
   Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
    OutlinedTextField(draft,{draft=it.take(1000)},Modifier.weight(1f),singleLine=true,placeholder={Text(QorzI18n.t("Message customer…"))})
    Button(onClick={val text=draft.trim();if(text.isNotBlank()&&!sending)scope.launch{sending=true;error="";try{val language=lang();val english=translate(text,language,"en");val r=activity.authenticatedPost(chatPath,JSONObject().put("booking_id",id).put("original_text",text).put("original_language",language).put("english_text",english));if(r.ok){draft="";refresh()}else error=r.message.ifBlank{QorzI18n.t("Message not sent. Try again.")}}catch(e:Exception){error=e.message?:QorzI18n.t("Message not sent. Try again.")}finally{sending=false}}},enabled=!sending&&draft.isNotBlank()){Text(QorzI18n.t("Send"))}
   }
   Spacer(Modifier.height(16.dp))
  }
 }
}
