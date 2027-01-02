package `in`.qorz.hero
import com.cashfree.pg.api.CFPaymentGatewayService
import com.cashfree.pg.core.api.CFSession
import com.cashfree.pg.core.api.CFSession.CFSessionBuilder
import com.cashfree.pg.core.api.callback.CFCheckoutResponseCallback
import com.cashfree.pg.core.api.exception.CFException
import com.cashfree.pg.core.api.utils.CFErrorResponse
import com.cashfree.pg.core.api.webcheckout.CFWebCheckoutTheme
import com.cashfree.pg.core.api.webcheckout.CFWebCheckoutTheme.CFWebCheckoutThemeBuilder
import com.cashfree.pg.core.api.webcheckout.CFWebCheckoutPayment
import com.cashfree.pg.core.api.webcheckout.CFWebCheckoutPayment.CFWebCheckoutPaymentBuilder
import androidx.activity.result.IntentSenderRequest
import androidx.compose.runtime.rememberUpdatedState
import com.google.android.gms.auth.api.phone.SmsRetriever
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status
import com.msg91.sendotp.OTPWidget

import android.os.Bundle
import android.graphics.BitmapFactory
import com.google.firebase.messaging.FirebaseMessaging
import androidx.lifecycle.lifecycleScope
import android.util.Log
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.ContextCompat
import androidx.compose.ui.viewinterop.AndroidView
import org.maplibre.android.maps.MapView
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import android.app.DatePickerDialog
import android.app.NotificationManager
import android.os.Build
import android.os.PowerManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.ui.platform.LocalContext
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.DayOfWeek
import java.time.format.DateTimeFormatter
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import org.json.JSONArray
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.composed
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Chat
import androidx.compose.runtime.DisposableEffect
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

object QorzI18n {
    val language = androidx.compose.runtime.mutableStateOf("English")
    private val dictionary: Map<String, List<String>> = mapOf(
        "Notifications" to listOf("ಅಧಿಸೂಚನೆಗಳು", "सूचनाएँ", "அறிவிப்புகள்", "నోటిఫికేషన్లు"),
        "CLOSE" to listOf("ಮುಚ್ಚಿ", "बंद करें", "மூடு", "మూసివేయి"),
        "No notifications yet" to listOf("ಇನ್ನೂ ಅಧಿಸೂಚನೆಗಳಿಲ್ಲ", "अभी तक कोई सूचना नहीं", "இன்னும் அறிவிப்புகள் இல்லை", "ఇంకా నోటిఫికేషన్‌లు లేవు"),
        "NEW BOOKING" to listOf("ಹೊಸ ಬುಕ್ಕಿಂಗ್", "नई बुकिंग", "புதிய முன்பதிவு", "కొత్త బుకింగ్"),
        "PICKUP" to listOf("ಪಿಕಪ್", "पिकअप", "பிக்கப்", "పికప్"),
        "VEHICLE" to listOf("ವಾಹನ", "वाहन", "வாகனம்", "వాహనం"),
        "DROP" to listOf("ಡ್ರಾಪ್", "ड्रॉप", "இறங்கும் இடம்", "డ్రాప్"),
        "ACCEPT" to listOf("ಸ್ವೀಕರಿಸಿ", "स्वीकारें", "ஏற்கவும்", "అంగీకరించు"),
        "IGNORE" to listOf("ನಿರ್ಲಕ್ಷಿಸಿ", "अनदेखा करें", "புறக்கணி", "విస్మరించు"),
        "ACCEPT BOOKING" to listOf("ಬುಕ್ಕಿಂಗ್ ಸ್ವೀಕರಿಸಿ", "बुकिंग स्वीकारें", "முன்பதிவை ஏற்கவும்", "బుకింగ్‌ను అంగీకరించు"),
        "REJECT" to listOf("ತಿರಸ್ಕರಿಸಿ", "अस्वीकार करें", "நிராகரி", "తిరస్కరించు"),
        "RETRY" to listOf("ಮತ್ತೆ ಪ್ರಯತ್ನಿಸಿ", "पुनः प्रयास करें", "மீண்டும் முயற்சி", "మళ్లీ ప్రయత్నించు"),
        "LOG OUT" to listOf("ಲಾಗ್ ಔಟ್", "लॉग आउट", "வெளியேறு", "లాగ్ అవుట్"),
        "Wallet & Earnings" to listOf("ವಾಲೆಟ್ ಮತ್ತು ಆದಾಯ", "वॉलेट और कमाई", "வாலெட் மற்றும் வருமானம்", "వాలెట్ మరియు ఆదాయం"),
        "REFRESH" to listOf("ರಿಫ್ರೆಶ್", "रिफ्रेश", "புதுப்பி", "రిఫ్రెష్"),
        "RECHARGE WALLET" to listOf("ವಾಲೆಟ್ ರೀಚಾರ್ಜ್", "वॉलेट रिचार्ज", "வாலெட்டை ரீசார்ஜ் செய்", "వాలెట్ రీఛార్జ్"),
        "RECHARGE AMOUNT" to listOf("ರೀಚಾರ್ಜ್ ಮೊತ್ತ", "रिचार्ज राशि", "ரீசார்ஜ் தொகை", "రీచార్జ్ మొత్తం"),
        "WITHDRAWAL WALLET" to listOf("ಹಿಂಪಡೆಯುವ ವಾಲೆಟ್", "निकासी वॉलेट", "பணம் எடுக்கும் வாலெட்", "విత్‌డ్రా వాలెట్"),
        "ENTER CUSTOMER OTP" to listOf("ಗ್ರಾಹಕರ OTP ನಮೂದಿಸಿ", "ग्राहक OTP दर्ज करें", "வாடிக்கையாளர் OTP உள்ளிடவும்", "కస్టమర్ OTP నమోదు చేయండి"),
        "CANCEL BOOKING" to listOf("ಬುಕ್ಕಿಂಗ್ ರದ್ದುಮಾಡಿ", "बुकिंग रद्द करें", "முன்பதிவை ரத்துசெய்", "బుకింగ్ రద్దు చేయి"),
        "TRIP BILL SUMMARY" to listOf("ಪ್ರಯಾಣ ಬಿಲ್ ಸಾರಾಂಶ", "ट्रिप बिल सारांश", "பயணக் கட்டணச் சுருக்கம்", "ట్రిప్ బిల్ సారాంశం"),
        "Pickup location" to listOf("ಪಿಕಪ್ ಸ್ಥಳ", "पिकअप स्थान", "பிக்கப் இடம்", "పికప్ స్థలం"),
        "Drop location" to listOf("ಡ್ರಾಪ್ ಸ್ಥಳ", "ड्रॉप स्थान", "இறங்கும் இடம்", "డ్రాప్ స్థలం"),
        "TOTAL FARE" to listOf("ಒಟ್ಟು ದರ", "कुल किराया", "மொத்த கட்டணம்", "మొత్తం ఛార్జీ"),
        "CUSTOMER OTP" to listOf("ಗ್ರಾಹಕರ OTP", "ग्राहक OTP", "வாடிக்கையாளர் OTP", "కస్టమర్ OTP"),
        "ON TRIP" to listOf("ಪ್ರಯಾಣದಲ್ಲಿದ್ದಾರೆ", "यात्रा में", "பயணத்தில்", "ట్రిప్‌లో"),
        "ACTIVE TRIP" to listOf("ಪ್ರಸ್ತುತ ಪ್ರಯಾಣ", "सक्रिय यात्रा", "நடப்பு பயணம்", "ప్రస్తుత ట్రిప్"),
        "ARRIVED" to listOf("ತಲುಪಿದ್ದೇನೆ", "पहुंच गए", "வந்துவிட்டேன்", "చేరుకున్నాను"),
        "Customer 4-digit OTP" to listOf("ಗ್ರಾಹಕರ 4 ಅಂಕಿಯ OTP", "ग्राहक का 4 अंकों का OTP", "வாடிக்கையாளரின் 4 இலக்க OTP", "కస్టమర్ 4 అంకెల OTP"),
        "VERIFY OTP & START TRIP" to listOf("OTP ಪರಿಶೀಲಿಸಿ ಪ್ರಯಾಣ ಪ್ರಾರಂಭಿಸಿ", "OTP सत्यापित करें और यात्रा शुरू करें", "OTP சரிபார்த்து பயணத்தைத் தொடங்கு", "OTP ధృవీకరించి ట్రిప్ ప్రారంభించు"),
        "Rewards" to listOf("ಬಹುಮಾನಗಳು", "इनाम", "வெகுமதிகள்", "రివార్డులు"),
        "COMPLETED TRIPS" to listOf("ಪೂರ್ಣಗೊಂಡ ಪ್ರಯಾಣಗಳು", "पूरी हुई यात्राएं", "முடிந்த பயணங்கள்", "పూర్తయిన ట్రిప్‌లు"),
        "Your QORZ milestones" to listOf("ನಿಮ್ಮ QORZ ಮೈಲಿಗಲ್ಲುಗಳು", "आपके QORZ लक्ष्य", "உங்கள் QORZ இலக்குகள்", "మీ QORZ మైలురాళ్లు"),
        "MILESTONES" to listOf("ಮೈಲಿಗಲ್ಲುಗಳು", "लक्ष्य", "மைல்கற்கள்", "మైలురాళ్లు"),
        "My Trips" to listOf("ನನ್ನ ಪ್ರಯಾಣಗಳು", "मेरी यात्राएं", "எனது பயணங்கள்", "నా ట్రిప్‌లు"),
        "ACTIVE / ONGOING" to listOf("ಪ್ರಸ್ತುತ / ನಡೆಯುತ್ತಿದೆ", "सक्रिय / जारी", "நடப்பு / தொடர்கிறது", "యాక్టివ్ / కొనసాగుతోంది"),
        "No trips yet" to listOf("ಇನ್ನೂ ಪ್ರಯಾಣಗಳಿಲ್ಲ", "अभी तक कोई यात्रा नहीं", "இன்னும் பயணங்கள் இல்லை", "ఇంకా ట్రిప్‌లు లేవు"),
        "COMPLETED" to listOf("ಪೂರ್ಣಗೊಂಡಿದೆ", "पूरा हुआ", "முடிந்தது", "పూర్తయింది"),
        "Profile Details" to listOf("ಪ್ರೊಫೈಲ್ ವಿವರಗಳು", "प्रोफ़ाइल विवरण", "சுயவிவர விவரங்கள்", "ప్రొఫైల్ వివరాలు"),
        "Verified Partner" to listOf("ಪರಿಶೀಲಿತ Hero", "सत्यापित Hero", "சரிபார்க்கப்பட்ட Hero", "ధృవీకరించబడిన Hero"),
        "Full name" to listOf("ಪೂರ್ಣ ಹೆಸರು", "पूरा नाम", "முழுப் பெயர்", "పూర్తి పేరు"),
        "Mobile number" to listOf("ಮೊಬೈಲ್ ಸಂಖ್ಯೆ", "मोबाइल नंबर", "மொபைல் எண்", "మొబైల్ నంబర్"),
        "Email address" to listOf("ಇಮೇಲ್ ವಿಳಾಸ", "ईमेल पता", "மின்னஞ்சல் முகவரி", "ఇమెయిల్ చిరునామా"),
        "Account status" to listOf("ಖಾತೆ ಸ್ಥಿತಿ", "खाता स्थिति", "கணக்கு நிலை", "ఖాతా స్థితి"),
        "New mobile number" to listOf("ಹೊಸ ಮೊಬೈಲ್ ಸಂಖ್ಯೆ", "नया मोबाइल नंबर", "புதிய மொபைல் எண்", "కొత్త మొబైల్ నంబర్"),
        "6-digit WhatsApp OTP" to listOf("6 ಅಂಕಿಯ WhatsApp OTP", "6 अंकों का WhatsApp OTP", "6 இலக்க WhatsApp OTP", "6 అంకెల WhatsApp OTP"),
        "CHANGE NUMBER" to listOf("ಸಂಖ್ಯೆ ಬದಲಿಸಿ", "नंबर बदलें", "எண்ணை மாற்று", "నంబర్ మార్చు"),
        "Email address (optional)" to listOf("ಇಮೇಲ್ ವಿಳಾಸ (ಐಚ್ಛಿಕ)", "ईमेल पता (वैकल्पिक)", "மின்னஞ்சல் முகவரி (விருப்பம்)", "ఇమెయిల్ చిరునామా (ఐచ్ఛికం)"),
        "SAVE EMAIL" to listOf("ಇಮೇಲ್ ಉಳಿಸಿ", "ईमेल सहेजें", "மின்னஞ்சலைச் சேமி", "ఇమెయిల్ సేవ్ చేయి"),
        "IDENTITY DOCUMENTS" to listOf("ಗುರುತಿನ ದಾಖಲೆಗಳು", "पहचान दस्तावेज़", "அடையாள ஆவணங்கள்", "గుర్తింపు పత్రాలు"),
        "VEHICLE DOCUMENTS" to listOf("ವಾಹನ ದಾಖಲೆಗಳು", "वाहन दस्तावेज़", "வாகன ஆவணங்கள்", "వాహన పత్రాలు"),
        "Choose your preferred language" to listOf("ನಿಮ್ಮ ಭಾಷೆಯನ್ನು ಆಯ್ಕೆಮಾಡಿ", "अपनी पसंदीदा भाषा चुनें", "உங்கள் விருப்ப மொழியைத் தேர்ந்தெடுக்கவும்", "మీకు నచ్చిన భాషను ఎంచుకోండి"),
        "Account" to listOf("ಖಾತೆ", "खाता", "கணக்கு", "ఖాతా"),
        "Stay informed about new bookings" to listOf("ಹೊಸ ಬುಕ್ಕಿಂಗ್‌ಗಳ ಮಾಹಿತಿ ಪಡೆಯಿರಿ", "नई बुकिंग की जानकारी पाते रहें", "புதிய முன்பதிவுகள் பற்றிய தகவல்களைப் பெறுங்கள்", "కొత్త బుకింగ్‌ల గురించి సమాచారం పొందండి"),
        "Allow notifications so you can receive booking alerts, trip updates and important account messages." to listOf("ಬುಕ್ಕಿಂಗ್ ಎಚ್ಚರಿಕೆಗಳು, ಪ್ರಯಾಣದ ಅಪ್‌ಡೇಟ್‌ಗಳು ಮತ್ತು ಮುಖ್ಯ ಖಾತೆ ಸಂದೇಶಗಳನ್ನು ಪಡೆಯಲು ಅಧಿಸೂಚನೆಗಳನ್ನು ಅನುಮತಿಸಿ.", "बुकिंग अलर्ट, यात्रा अपडेट और महत्वपूर्ण खाता संदेश पाने के लिए सूचनाओं की अनुमति दें।", "முன்பதிவு எச்சரிக்கைகள், பயணப் புதுப்பிப்புகள் மற்றும் முக்கிய கணக்கு செய்திகளைப் பெற அறிவிப்புகளை அனுமதிக்கவும்.", "బుకింగ్ అలర్ట్‌లు, ట్రిప్ అప్‌డేట్‌లు మరియు ముఖ్యమైన ఖాతా సందేశాల కోసం నోటిఫికేషన్‌లను అనుమతించండి."),
        "ALLOW NOTIFICATIONS" to listOf("ಅಧಿಸೂಚನೆಗಳನ್ನು ಅನುಮತಿಸಿ", "सूचनाओं की अनुमति दें", "அறிவிப்புகளை அனுமதி", "నోటిఫికేషన్‌లను అనుమతించండి"),
        "NOT NOW" to listOf("ಈಗ ಬೇಡ", "अभी नहीं", "இப்போது வேண்டாம்", "ఇప్పుడు వద్దు"),
        "Notifications are optional. You can enable them later in Android Settings." to listOf("ಅಧಿಸೂಚನೆಗಳು ಐಚ್ಛಿಕ. ನಂತರ Android ಸೆಟ್ಟಿಂಗ್‌ಗಳಲ್ಲಿ ಸಕ್ರಿಯಗೊಳಿಸಬಹುದು.", "सूचनाएं वैकल्पिक हैं। आप इन्हें बाद में Android सेटिंग्स में चालू कर सकते हैं।", "அறிவிப்புகள் விருப்பமானவை. பின்னர் Android அமைப்புகளில் இயக்கலாம்.", "నోటిఫికేషన్‌లు ఐచ్ఛికం. తర్వాత Android సెట్టింగ్‌లలో ప్రారంభించవచ్చు."),
        "Manage wallet balance, payouts and history" to listOf("ವಾಲೆಟ್ ಬ್ಯಾಲೆನ್ಸ್, ಪಾವತಿ ಮತ್ತು ಇತಿಹಾಸ ನಿರ್ವಹಿಸಿ", "वॉलेट बैलेंस, भुगतान और इतिहास प्रबंधित करें", "வாலெட் இருப்பு, பணப்பரிமாற்றம் மற்றும் வரலாற்றை நிர்வகிக்கவும்", "వాలెట్ బ్యాలెన్స్, చెల్లింపులు మరియు చరిత్రను నిర్వహించండి"),
        "Review active and completed trips" to listOf("ಪ್ರಸ್ತುತ ಮತ್ತು ಪೂರ್ಣಗೊಂಡ ಪ್ರಯಾಣಗಳನ್ನು ಪರಿಶೀಲಿಸಿ", "सक्रिय और पूरी हुई यात्राएं देखें", "நடப்பு மற்றும் முடிந்த பயணங்களைப் பார்க்கவும்", "యాక్టివ్ మరియు పూర్తయిన ట్రిప్‌లను సమీక్షించండి"),
        "Track your completed-trip milestones" to listOf("ನಿಮ್ಮ ಪೂರ್ಣಗೊಂಡ ಪ್ರಯಾಣದ ಮೈಲಿಗಲ್ಲುಗಳನ್ನು ಗಮನಿಸಿ", "अपनी पूरी हुई यात्राओं के लक्ष्य देखें", "முடிந்த பயணங்களின் இலக்குகளைக் கண்காணிக்கவும்", "పూర్తయిన ట్రిప్ మైలురాళ్లను ట్రాక్ చేయండి"),
        "Your workday" to listOf("ನಿಮ್ಮ ಕೆಲಸದ ದಿನ", "आपका कार्यदिवस", "உங்கள் வேலை நாள்", "మీ పనిదినం"),
        "Trips, earnings and live availability" to listOf("ಪ್ರಯಾಣಗಳು, ಆದಾಯ ಮತ್ತು ಲಭ್ಯತೆ", "यात्राएं, कमाई और लाइव उपलब्धता", "பயணங்கள், வருமானம் மற்றும் நேரடி கிடைக்கும் நிலை", "ట్రిప్‌లు, ఆదాయం మరియు ప్రత్యక్ష లభ్యత"),
        "ONLINE" to listOf("ಆನ್‌ಲೈನ್", "ऑनलाइन", "ஆன்லைன்", "ఆన్‌లైన్"),
        "OFFLINE" to listOf("ಆಫ್‌ಲೈನ್", "ऑफ़लाइन", "ஆஃப்லைன்", "ఆఫ్‌లైన్"),
        "ON TRIP" to listOf("ಪ್ರಯಾಣದಲ್ಲಿದ್ದಾರೆ", "यात्रा पर", "பயணத்தில்", "ట్రిప్‌లో"),
        "TODAY'S TRIPS" to listOf("ಇಂದಿನ ಪ್ರಯಾಣಗಳು", "आज की यात्राएं", "இன்றைய பயணங்கள்", "ఈరోజు ట్రిప్‌లు"),
        "TODAY'S EARNINGS" to listOf("ಇಂದಿನ ಆದಾಯ", "आज की कमाई", "இன்றைய வருமானம்", "ఈరోజు ఆదాయం"),
        "WALLET" to listOf("ವಾಲೆಟ್", "वॉलेट", "வாலெட்", "వాలెట్"),
        "Map failed to load. Check your internet connection and retry." to listOf("ನಕ್ಷೆ ಲೋಡ್ ಆಗಲಿಲ್ಲ. ಇಂಟರ್ನೆಟ್ ಸಂಪರ್ಕ ಪರಿಶೀಲಿಸಿ ಮತ್ತೆ ಪ್ರಯತ್ನಿಸಿ.", "मैप लोड नहीं हुआ। इंटरनेट कनेक्शन जांचें और फिर प्रयास करें।", "வரைபடம் ஏற்றப்படவில்லை. இணைய இணைப்பைச் சரிபார்த்து மீண்டும் முயற்சிக்கவும்.", "మ్యాప్ లోడ్ కాలేదు. ఇంటర్నెట్ కనెక్షన్ తనిఖీ చేసి మళ్లీ ప్రయత్నించండి."),
        "Loading map…" to listOf("ನಕ್ಷೆ ಲೋಡ್ ಆಗುತ್ತಿದೆ…", "मैप लोड हो रहा है…", "வரைபடம் ஏற்றப்படுகிறது…", "మ్యాప్ లోడ్ అవుతోంది…"),
        "CALCULATING FARE…" to listOf("ದರ ಲೆಕ್ಕಿಸಲಾಗುತ್ತಿದೆ…", "किराया गणना हो रहा है…", "கட்டணம் கணக்கிடப்படுகிறது…", "ఛార్జీ లెక్కించబడుతోంది…"),
        "COMPLETE TRIP & GENERATE BILL" to listOf("ಪ್ರಯಾಣ ಮುಗಿಸಿ ಬಿಲ್ ರಚಿಸಿ", "यात्रा पूरी करें और बिल बनाएं", "பயணத்தை முடித்து ரசீதை உருவாக்கு", "ట్రిప్ పూర్తి చేసి బిల్ రూపొందించండి"),
        "ACCOUNT DETAILS" to listOf("ಖಾತೆ ವಿವರಗಳು", "खाता विवरण", "கணக்கு விவரங்கள்", "ఖాతా వివరాలు"),
        "HELP & SUPPORT" to listOf("ಸಹಾಯ ಮತ್ತು ಬೆಂಬಲ", "सहायता और समर्थन", "உதவி மற்றும் ஆதரவு", "సహాయం మరియు మద్దతు"),
        "Medical Emergency" to listOf("ವೈದ್ಯಕೀಯ ತುರ್ತುಸೇವೆ", "चिकित्सा आपातकाल", "மருத்துவ அவசரம்", "వైద్య అత్యవసరం"),
        "Police Emergency" to listOf("ಪೊಲೀಸ್ ತುರ್ತುಸೇವೆ", "पुलिस आपातकाल", "காவல் அவசரம்", "పోలీస్ అత్యవసరం"),
        "New booking and account updates will appear here." to listOf("ಹೊಸ ಬುಕ್ಕಿಂಗ್ ಮತ್ತು ಖಾತೆ ಅಪ್‌ಡೇಟ್‌ಗಳು ಇಲ್ಲಿ ಕಾಣಿಸುತ್ತವೆ.", "नई बुकिंग और खाता अपडेट यहां दिखाई देंगे।", "புதிய முன்பதிவுகள் மற்றும் கணக்கு புதுப்பிப்புகள் இங்கே தோன்றும்.", "కొత్త బుకింగ్‌లు, ఖాతా అప్‌డేట్‌లు ఇక్కడ కనిపిస్తాయి."),
        "Exit QORZ Hero?" to listOf("QORZ Hero ನಿಂದ ನಿರ್ಗಮಿಸಬೇಕೇ?", "QORZ Hero से बाहर निकलें?", "QORZ Hero இலிருந்து வெளியேறவா?", "QORZ Hero నుండి నిష్క్రమించాలా?"),
        "Do you want to close QORZ Hero?" to listOf("QORZ Hero ಆಪ್ ಮುಚ್ಚಬೇಕೇ?", "क्या आप QORZ Hero बंद करना चाहते हैं?", "QORZ Hero செயலியை மூடவா?", "QORZ Hero యాప్‌ను మూసివేయాలా?"),
        "EXIT" to listOf("ನಿರ್ಗಮಿಸಿ", "बाहर निकलें", "வெளியேறு", "నిష్క్రమించు"),
        "RECHARGE HISTORY & DEDUCTIONS" to listOf("ರೀಚಾರ್ಜ್ ಇತಿಹಾಸ ಮತ್ತು ಕಡಿತಗಳು", "रिचार्ज इतिहास और कटौतियां", "ரீசார்ஜ் வரலாறு மற்றும் பிடித்தங்கள்", "రీచార్జ్ చరిత్ర మరియు తగ్గింపులు"),
        "Recharge history & deductions" to listOf("ರೀಚಾರ್ಜ್ ಇತಿಹಾಸ ಮತ್ತು ಕಡಿತಗಳು", "रिचार्ज इतिहास और कटौतियां", "ரீசார்ஜ் வரலாறு மற்றும் பிடித்தங்கள்", "రీచార్జ్ చరిత్ర మరియు తగ్గింపులు"),
        "No wallet activity yet." to listOf("ಇನ್ನೂ ವಾಲೆಟ್ ಚಟುವಟಿಕೆಗಳಿಲ್ಲ.", "अभी तक वॉलेट गतिविधि नहीं है।", "இன்னும் வாலெட் செயல்பாடுகள் இல்லை.", "ఇంకా వాలెట్ కార్యకలాపాలు లేవు."),
        "In-app navigation is active. Follow the orange route and turn guidance above." to listOf("ಆಪ್‌ನಲ್ಲಿನ ನ್ಯಾವಿಗೇಶನ್ ಸಕ್ರಿಯವಾಗಿದೆ. ಮೇಲಿನ ಕಿತ್ತಳೆ ಮಾರ್ಗ ಮತ್ತು ತಿರುವಿನ ಸೂಚನೆಗಳನ್ನು ಅನುಸರಿಸಿ.", "ऐप नेविगेशन सक्रिय है। ऊपर दिए नारंगी मार्ग और मोड़ निर्देशों का पालन करें।", "செயலிக்குள் வழிசெலுத்தல் செயல்பாட்டில் உள்ளது. மேலுள்ள ஆரஞ்சு பாதை மற்றும் திருப்ப வழிகாட்டுதலைப் பின்பற்றவும்.", "యాప్ నావిగేషన్ సక్రియంగా ఉంది. పైభాగంలోని ఆరెంజ్ మార్గం, మలుపు సూచనలను అనుసరించండి."),
        "Your trip history will appear here." to listOf("ನಿಮ್ಮ ಪ್ರಯಾಣದ ಇತಿಹಾಸ ಇಲ್ಲಿ ಕಾಣಿಸುತ್ತದೆ.", "आपकी यात्रा का इतिहास यहां दिखाई देगा।", "உங்கள் பயண வரலாறு இங்கே தோன்றும்.", "మీ ట్రిప్ చరిత్ర ఇక్కడ కనిపిస్తుంది."),
        "Loading your trips" to listOf("ನಿಮ್ಮ ಪ್ರಯಾಣಗಳನ್ನು ಲೋಡ್ ಮಾಡಲಾಗುತ್ತಿದೆ", "आपकी यात्राएं लोड हो रही हैं", "உங்கள் பயணங்கள் ஏற்றப்படுகின்றன", "మీ ట్రిప్‌లు లోడ్ అవుతున్నాయి"),
        "Please wait while your latest trip history is retrieved." to listOf("ನಿಮ್ಮ ಇತ್ತೀಚಿನ ಪ್ರಯಾಣದ ಇತಿಹಾಸವನ್ನು ಪಡೆಯುವವರೆಗೆ ಕಾಯಿರಿ.", "आपकी हाल की यात्रा जानकारी प्राप्त होने तक प्रतीक्षा करें।", "உங்கள் சமீபத்திய பயண வரலாறு பெறப்படும் வரை காத்திருக்கவும்.", "మీ తాజా ట్రిప్ చరిత్ర పొందే వరకు వేచి ఉండండి."),
        "Trips could not be loaded" to listOf("ಪ್ರಯಾಣಗಳನ್ನು ಲೋಡ್ ಮಾಡಲು ಸಾಧ್ಯವಾಗಲಿಲ್ಲ", "यात्राएं लोड नहीं हो सकीं", "பயணங்களை ஏற்ற முடியவில்லை", "ట్రిప్‌లను లోడ్ చేయలేకపోయాం"),
        "Chat with customer" to listOf("ಗ್ರಾಹಕರೊಂದಿಗೆ ಚಾಟ್", "ग्राहक से चैट करें", "வாடிக்கையாளருடன் அரட்டை", "కస్టమర్‌తో చాట్"),
        "Messages between you (Hero) and the customer for this booking." to listOf("ಈ ಬುಕ್ಕಿಂಗ್‌ಗಾಗಿ ನಿಮ್ಮ ಮತ್ತು ಗ್ರಾಹಕರ ನಡುವಿನ ಸಂದೇಶಗಳು.", "इस बुकिंग के लिए आपके और ग्राहक के बीच संदेश।", "இந்த முன்பதிவுக்கான உங்களுக்கும் வாடிக்கையாளருக்கும் இடையிலான செய்திகள்.", "ఈ బుకింగ్ కోసం మీకు మరియు కస్టమర్‌కు మధ్య సందేశాలు."),
        "You (Hero)" to listOf("ನೀವು (Hero)", "आप (Hero)", "நீங்கள் (Hero)", "మీరు (Hero)"),
        "Customer" to listOf("ಗ್ರಾಹಕರು", "ग्राहक", "வாடிக்கையாளர்", "కస్టమర్"),
        "Sending message…" to listOf("ಸಂದೇಶ ಕಳುಹಿಸಲಾಗುತ್ತಿದೆ…", "संदेश भेजा जा रहा है…", "செய்தி அனுப்பப்படுகிறது…", "సందేశం పంపుతోంది…"),
        "QUICK MESSAGES" to listOf("ತ್ವರಿತ ಸಂದೇಶಗಳು", "त्वरित संदेश", "விரைவு செய்திகள்", "త్వరిత సందేశాలు"),
        "Message customer…" to listOf("ಗ್ರಾಹಕರಿಗೆ ಸಂದೇಶ…", "ग्राहक को संदेश…", "வாடிக்கையாளருக்கு செய்தி…", "కస్టమర్‌కు సందేశం…"),
        "Send" to listOf("ಕಳುಹಿಸಿ", "भेजें", "அனுப்பு", "పంపండి"),
        "Message not sent. Try again." to listOf("ಸಂದೇಶ ಕಳುಹಿಸಲಾಗಲಿಲ್ಲ. ಮತ್ತೆ ಪ್ರಯತ್ನಿಸಿ.", "संदेश नहीं भेजा गया। फिर से प्रयास करें।", "செய்தி அனுப்பப்படவில்லை. மீண்டும் முயற்சிக்கவும்.", "సందేశం పంపబడలేదు. మళ్లీ ప్రయత్నించండి."),
        "Unable to load chat. Please retry." to listOf("ಚಾಟ್ ಲೋಡ್ ಮಾಡಲು ಸಾಧ್ಯವಾಗಲಿಲ್ಲ. ಮತ್ತೆ ಪ್ರಯತ್ನಿಸಿ.", "चैट लोड नहीं हो सकी। फिर से प्रयास करें।", "அரட்டையை ஏற்ற முடியவில்லை. மீண்டும் முயற்சிக்கவும்.", "చాట్ లోడ్ చేయలేకపోయాం. మళ్లీ ప్రయత్నించండి."),
        "Chat could not be refreshed" to listOf("ಚಾಟ್ ಅನ್ನು ನವೀಕರಿಸಲು ಸಾಧ್ಯವಾಗಲಿಲ್ಲ", "चैट रीफ़्रेश नहीं हो सकी", "அரட்டையைப் புதுப்பிக்க முடியவில்லை", "చాట్‌ను రిఫ్రెష్ చేయలేకపోయాం"),
        "Loading chat messages" to listOf("ಚಾಟ್ ಸಂದೇಶಗಳನ್ನು ಲೋಡ್ ಮಾಡಲಾಗುತ್ತಿದೆ", "चैट संदेश लोड हो रहे हैं", "அரட்டைச் செய்திகள் ஏற்றப்படுகின்றன", "చాట్ సందేశాలు లోడ్ అవుతున్నాయి"),
        "Please wait while the conversation is retrieved." to listOf("ಸಂಭಾಷಣೆಯನ್ನು ಪಡೆಯುವವರೆಗೆ ಕಾಯಿರಿ.", "बातचीत प्राप्त होने तक प्रतीक्षा करें।", "உரையாடல் பெறப்படும் வரை காத்திருக்கவும்.", "సంభాషణను పొందే వరకు వేచి ఉండండి."),
        "No messages yet" to listOf("ಇನ್ನೂ ಸಂದೇಶಗಳಿಲ್ಲ", "अभी तक कोई संदेश नहीं", "இன்னும் செய்திகள் இல்லை", "ఇంకా సందేశాలు లేవు"),
        "Send a message to your customer when you need help." to listOf("ಸಹಾಯ ಬೇಕಾದಾಗ ನಿಮ್ಮ ಗ್ರಾಹಕರಿಗೆ ಸಂದೇಶ ಕಳುಹಿಸಿ.", "ज़रूरत पड़ने पर अपने ग्राहक को संदेश भेजें।", "உதவி தேவைப்படும் போது உங்கள் வாடிக்கையாளருக்கு செய்தி அனுப்பவும்.", "సహాయం అవసరమైనప్పుడు మీ కస్టమర్‌కు సందేశం పంపండి."),
        "Review the pickup, destination and trip details before choosing an action." to listOf("ಕ್ರಿಯೆ ಆಯ್ಕೆ ಮಾಡುವ ಮೊದಲು ಪಿಕಪ್, ಗಮ್ಯಸ್ಥಾನ ಮತ್ತು ಪ್ರಯಾಣದ ವಿವರಗಳನ್ನು ಪರಿಶೀಲಿಸಿ.", "कोई कार्रवाई चुनने से पहले पिकअप, गंतव्य और यात्रा विवरण देखें।", "செயலைத் தேர்வு செய்வதற்கு முன் பிக்கப், சேருமிடம் மற்றும் பயண விவரங்களைப் பார்க்கவும்.", "చర్యను ఎంచుకునే ముందు పికప్, గమ్యస్థానం మరియు ట్రిప్ వివరాలను పరిశీలించండి."),
        "Route shown. Waiting for GPS to follow." to listOf("ಮಾರ್ಗ ತೋರಿಸಲಾಗಿದೆ. GPS ಅನುಸರಿಸಲು ಕಾಯಲಾಗುತ್ತಿದೆ.", "रूट दिखाया गया। GPS का अनुसरण करने की प्रतीक्षा है।", "பாதை காட்டப்பட்டது. GPS வழிகாட்டலுக்காக காத்திருக்கிறது.", "రూట్ చూపించబడింది. GPS అనుసరించడానికి వేచి ఉంది."),
        "In-app navigation active." to listOf("ಆಪ್‌ನಲ್ಲಿನ ನ್ಯಾವಿಗೇಶನ್ ಸಕ್ರಿಯವಾಗಿದೆ.", "ऐप में नेविगेशन सक्रिय है।", "செயலிக்குள் வழிசெலுத்தல் செயல்பாட்டில் உள்ளது.", "యాప్‌లో నావిగేషన్ సక్రియంగా ఉంది."),
        "Destination coordinates are unavailable." to listOf("ಗಮ್ಯಸ್ಥಾನದ ನಿರ್ದೇಶಾಂಕಗಳು ಲಭ್ಯವಿಲ್ಲ.", "गंतव्य के निर्देशांक उपलब्ध नहीं हैं।", "சேருமிட ஆயத்தொலைவுகள் கிடைக்கவில்லை.", "గమ్యస్థాన కోఆర్డినేట్లు అందుబాటులో లేవు."),
        "Open navigation in external map" to listOf("ಬಾಹ್ಯ ನಕ್ಷೆಯಲ್ಲಿ ನ್ಯಾವಿಗೇಶನ್ ತೆರೆಯಿರಿ", "बाहरी मैप में नेविगेशन खोलें", "வெளிப்புற வரைபடத்தில் வழிசெலுத்தலைத் திறக்கவும்", "బాహ్య మ్యాప్‌లో నావిగేషన్ తెరవండి"),
        "Open external map" to listOf("ಬಾಹ್ಯ ನಕ್ಷೆ ತೆರೆಯಿರಿ", "बाहरी मैप खोलें", "வெளிப்புற வரைபடத்தைத் திறக்கவும்", "బాహ్య మ్యాప్‌ను తెరవండి"),
        "No external map app is installed." to listOf("ಯಾವುದೇ ಬಾಹ್ಯ ನಕ್ಷೆ ಆಪ್ ಸ್ಥಾಪಿಸಿಲ್ಲ.", "कोई बाहरी मैप ऐप इंस्टॉल नहीं है।", "வெளிப்புற வரைபட செயலி நிறுவப்படவில்லை.", "బాహ్య మ్యాప్ యాప్ ఇన్‌స్టాల్ కాలేదు."),
        "Ask the customer for their 4-digit trip OTP. Enter it below, then tap Verify to start the trip." to listOf("ಗ್ರಾಹಕರಿಂದ 4 ಅಂಕಿಯ ಟ್ರಿಪ್ OTP ಕೇಳಿ. ಕೆಳಗೆ ನಮೂದಿಸಿ, ನಂತರ ಪ್ರಯಾಣ ಪ್ರಾರಂಭಿಸಲು ಪರಿಶೀಲಿಸಿ ಒತ್ತಿರಿ.", "ग्राहक से 4 अंकों का ट्रिप OTP लें। नीचे दर्ज करें और यात्रा शुरू करने के लिए सत्यापित करें दबाएं।", "வாடிக்கையாளரிடம் 4 இலக்க OTP கேட்டு கீழே உள்ளிடவும்; பயணத்தைத் தொடங்க Verify அழுத்தவும்.", "కస్టమర్ 4 అంకెల ట్రిప్ OTP అడిగి క్రింద నమోదు చేసి ట్రిప్ ప్రారంభించడానికి Verify నొక్కండి."),
        "Trip starts automatically after valid OTP entry." to listOf("ಸರಿಯಾದ OTP ನಮೂದಿಸಿದ ನಂತರ ಪ್ರಯಾಣ ಪ್ರಾರಂಭವಾಗುತ್ತದೆ.", "सही OTP दर्ज करने के बाद यात्रा शुरू होगी।", "சரியான OTP உள்ளிட்ட பிறகு பயணம் தொடங்கும்.", "సరైన OTP నమోదు చేసిన తర్వాత ట్రిప్ ప్రారంభమవుతుంది."),
        "Review the completed trip before collecting fare." to listOf("ದರ ವಸೂಲಿಸುವ ಮೊದಲು ಪೂರ್ಣಗೊಂಡ ಪ್ರಯಾಣವನ್ನು ಪರಿಶೀಲಿಸಿ.", "किराया लेने से पहले पूरी हुई यात्रा की समीक्षा करें।", "கட்டணத்தைப் பெறுவதற்கு முன் முடிந்த பயணத்தைச் சரிபார்க்கவும்.", "ఛార్జీ వసూలు చేసే ముందు పూర్తయిన ట్రిప్‌ను పరిశీలించండి."),
        "Distance travelled" to listOf("ಪ್ರಯಾಣಿಸಿದ ದೂರ", "यात्रा की दूरी", "பயணித்த தூரம்", "ప్రయాణించిన దూరం"),
        "Travel time duration" to listOf("ಪ್ರಯಾಣದ ಅವಧಿ", "यात्रा की अवधि", "பயண நேரம்", "ప్రయాణ సమయం"),
        "Waiting charges" to listOf("ಕಾಯುವ ಶುಲ್ಕ", "प्रतीक्षा शुल्क", "காத்திருப்பு கட்டணம்", "వేచి ఉన్న ఛార్జీలు"),
        "Per km earning" to listOf("ಪ್ರತಿ ಕಿಮೀ ಆದಾಯ", "प्रति किमी कमाई", "கிமீக்கு வருமானம்", "ప్రతి కిమీ ఆదాయం"),
        "Not recorded" to listOf("ದಾಖಲಿಸಿಲ್ಲ", "दर्ज नहीं", "பதிவு செய்யப்படவில்லை", "నమోదు కాలేదు"),
        "Location unavailable" to listOf("ಸ್ಥಳ ಲಭ್ಯವಿಲ್ಲ", "लोकेशन उपलब्ध नहीं है", "இருப்பிடம் கிடைக்கவில்லை", "లొకేషన్ అందుబాటులో లేదు"),
        "FARE COLLECTED" to listOf("ದರ ವಸೂಲಿಸಲಾಗಿದೆ", "किराया प्राप्त हुआ", "கட்டணம் வசூலிக்கப்பட்டது", "ఛార్జీ వసూలైంది"),
        "REACHED PICKUP" to listOf("ಪಿಕಪ್ ಸ್ಥಳ ತಲುಪಿದ್ದೇನೆ", "पिकअप स्थान पर पहुँचा", "பிக்கப் இடத்தை அடைந்துவிட்டேன்", "పికప్ ప్రదేశానికి చేరుకున్నాను"),
        "COMPLETE TRIP" to listOf("ಪ್ರಯಾಣ ಪೂರ್ಣಗೊಳಿಸಿ", "यात्रा पूरी करें", "பயணத்தை முடிக்கவும்", "ట్రిప్ పూర్తి చేయండి"),
        "SLIDE TO COLLECT FARE" to listOf("ದರ ವಸೂಲಿಸಲು ಸ್ಲೈಡ್ ಮಾಡಿ", "किराया लेने के लिए स्लाइड करें", "கட்டணத்தைப் பெற ஸ்லைடு செய்யவும்", "ఛార్జీ వసూలు చేయడానికి స్లైడ్ చేయండి"),
        "PLEASE WAIT…" to listOf("ದಯವಿಟ್ಟು ಕಾಯಿರಿ…", "कृपया प्रतीक्षा करें…", "தயவுசெய்து காத்திருக்கவும்…", "దయచేసి వేచి ఉండండి…"),
        "VERIFYING OTP AND STARTING TRIP…" to listOf("OTP ಪರಿಶೀಲಿಸಿ ಪ್ರಯಾಣ ಪ್ರಾರಂಭಿಸಲಾಗುತ್ತಿದೆ…", "OTP सत्यापित करके यात्रा शुरू हो रही है…", "OTP சரிபார்த்து பயணம் தொடங்கப்படுகிறது…", "OTP ధృవీకరించి ట్రిప్ ప్రారంభిస్తోంది…"),
        "TAP TO VIEW FULL TRIP DETAILS" to listOf("ಪೂರ್ಣ ಪ್ರಯಾಣ ವಿವರಗಳನ್ನು ನೋಡಲು ಟ್ಯಾಪ್ ಮಾಡಿ", "पूरी यात्रा का विवरण देखने के लिए टैप करें", "முழு பயண விவரங்களைக் காண தட்டவும்", "పూర్తి ట్రిప్ వివరాల కోసం నొక్కండి"),
        "Trip details · " to listOf("ಪ್ರಯಾಣ ವಿವರಗಳು · ", "यात्रा विवरण · ", "பயண விவரங்கள் · ", "ట్రిప్ వివరాలు · "),
        "Payment: " to listOf("ಪಾವತಿ: ", "भुगतान: ", "கட்டணம்: ", "చెల్లింపు: "),
        "Mobile number changes require WhatsApp OTP verification. Email is optional." to listOf("ಮೊಬೈಲ್ ಸಂಖ್ಯೆ ಬದಲಿಸಲು WhatsApp OTP ಪರಿಶೀಲನೆ ಅಗತ್ಯ. ಇಮೇಲ್ ಐಚ್ಛಿಕ.", "मोबाइल नंबर बदलने के लिए WhatsApp OTP सत्यापन आवश्यक है। ईमेल वैकल्पिक है।", "மொபைல் எண்ணை மாற்ற WhatsApp OTP சரிபார்ப்பு தேவை. மின்னஞ்சல் விருப்பமானது.", "మొబైల్ నంబర్ మార్చడానికి WhatsApp OTP ధృవీకరణ అవసరం. ఇమెయిల్ ఐచ్ఛికం."),
        "Profile name can only be changed by QORZ Admin. Contact support if a correction is needed." to listOf("ಪ್ರೊಫೈಲ್ ಹೆಸರನ್ನು QORZ Admin ಮಾತ್ರ ಬದಲಾಯಿಸಬಹುದು. ತಿದ್ದುಪಡಿ ಬೇಕಾದರೆ ಸಹಾಯವಾಣಿಯನ್ನು ಸಂಪರ್ಕಿಸಿ.", "प्रोफ़ाइल नाम केवल QORZ Admin बदल सकता है। सुधार के लिए सहायता से संपर्क करें।", "சுயவிவரப் பெயரை QORZ Admin மட்டுமே மாற்ற முடியும். திருத்தத்திற்கு ஆதரவைத் தொடர்புகொள்ளவும்.", "ప్రొఫైల్ పేరును QORZ Admin మాత్రమే మార్చగలరు. సవరణకు సపోర్ట్‌ను సంప్రదించండి."),
        "Uploaded images remain private and show Verification Pending until Admin review." to listOf("ಅಪ್‌ಲೋಡ್ ಮಾಡಿದ ಚಿತ್ರಗಳು ಖಾಸಗಿಯಾಗಿರುತ್ತವೆ; Admin ಪರಿಶೀಲಿಸುವವರೆಗೆ ಪರಿಶೀಲನೆ ಬಾಕಿ ಎಂದು ತೋರಿಸುತ್ತವೆ.", "अपलोड की गई छवियां निजी रहेंगी और Admin समीक्षा तक सत्यापन लंबित दिखेगा।", "பதிவேற்றிய படங்கள் தனிப்பட்டதாக இருக்கும்; Admin மதிப்பாய்வு வரை சரிபார்ப்பு நிலுவையில் காட்டப்படும்.", "అప్‌లోడ్ చేసిన చిత్రాలు ప్రైవేట్‌గా ఉంటాయి; Admin సమీక్ష వరకు ధృవీకరణ పెండింగ్‌లో చూపబడుతుంది."),
        "Each vehicle document remains Verification Pending until Admin review." to listOf("ಪ್ರತಿ ವಾಹನದ ದಾಖಲೆ Admin ಪರಿಶೀಲಿಸುವವರೆಗೆ ಪರಿಶೀಲನೆ ಬಾಕಿ ಎಂದು ತೋರಿಸುತ್ತದೆ.", "हर वाहन दस्तावेज़ Admin समीक्षा तक सत्यापन लंबित दिखेगा।", "ஒவ்வொரு வாகன ஆவணமும் Admin மதிப்பாய்வு வரை சரிபார்ப்பு நிலுவையில் இருக்கும்.", "ప్రతి వాహన పత్రం Admin సమీక్ష వరకు ధృవీకరణ పెండింగ్‌లో ఉంటుంది."),
        "Your language choice is saved on this device. Full translation of app and trip screens is still in progress." to listOf("ನಿಮ್ಮ ಭಾಷೆಯ ಆಯ್ಕೆ ಈ ಸಾಧನದಲ್ಲಿ ಉಳಿಸಲಾಗಿದೆ. ಆಪ್ ಮತ್ತು ಪ್ರಯಾಣದ ಎಲ್ಲಾ ಪರದೆಗಳ ಅನುವಾದ ಇನ್ನೂ ನಡೆಯುತ್ತಿದೆ.", "आपकी भाषा पसंद इस डिवाइस पर सहेजी गई है। ऐप और ट्रिप स्क्रीन का पूरा अनुवाद अभी जारी है।", "உங்கள் மொழித் தேர்வு இந்த சாதனத்தில் சேமிக்கப்பட்டுள்ளது. செயலி மற்றும் பயணத் திரைகளின் முழு மொழிபெயர்ப்பு இன்னும் நடைபெறுகிறது.", "మీ భాష ఎంపిక ఈ పరికరంలో సేవ్ చేయబడింది. యాప్ మరియు ట్రిప్ స్క్రీన్‌ల పూర్తి అనువాదం ఇంకా కొనసాగుతోంది."),
        "My Documents" to listOf("ನನ್ನ ದಾಖಲೆಗಳು", "मेरे दस्तावेज़", "எனது ஆவணங்கள்", "నా పత్రాలు"),
        "Vehicle Details" to listOf("ವಾಹನ ವಿವರಗಳು", "वाहन विवरण", "வாகன விவரங்கள்", "వాహన వివరాలు"),
        "Language" to listOf("ಭಾಷೆ", "भाषा", "மொழி", "భాష"),
        "Floating Booking Bubble" to listOf("ಫ್ಲೋಟಿಂಗ್ ಬುಕ್ಕಿಂಗ್ ಬಬಲ್", "फ्लोटिंग बुकिंग बबल", "மிதக்கும் முன்பதிவு குமிழி", "ఫ్లోటింగ్ బుకింగ్ బబుల్"),
        "Allowed · appears while you are online and QORZ Hero is in the background" to listOf("ಅನುಮತಿ ಇದೆ · ನೀವು ಆನ್‌ಲೈನ್‌ನಲ್ಲಿದ್ದು QORZ Hero ಹಿನ್ನಲೆಯಲ್ಲಿ ಇದ್ದಾಗ ಕಾಣಿಸುತ್ತದೆ", "अनुमति है · आपके ऑनलाइन रहने और QORZ Hero बैकग्राउंड में होने पर दिखेगा", "அனுமதி உள்ளது · நீங்கள் ஆன்லைனில் இருந்து QORZ Hero பின்னணியில் இருக்கும்போது தோன்றும்", "అనుమతి ఉంది · మీరు ఆన్‌లైన్‌లో ఉండి QORZ Hero బ్యాక్‌గ్రౌండ్‌లో ఉన్నప్పుడు కనిపిస్తుంది"),
        "Optional · allow display over other apps to show the booking reminder" to listOf("ಐಚ್ಛಿಕ · ಬುಕ್ಕಿಂಗ್ ನೆನಪಿಗಾಗಿ ಇತರ ಆ್ಯಪ್‌ಗಳ ಮೇಲೂ ಕಾಣಲು ಅನುಮತಿಸಿ", "वैकल्पिक · बुकिंग रिमाइंडर दिखाने के लिए अन्य ऐप्स के ऊपर दिखाने की अनुमति दें", "விருப்பம் · முன்பதிவு நினைவூட்டலைக் காட்ட பிற செயலிகளின் மேல் தோன்ற அனுமதிக்கவும்", "ఐచ్ఛికం · బుకింగ్ రిమైండర్ చూపడానికి ఇతర యాప్‌లపై కనిపించే అనుమతి ఇవ్వండి"),
        "Could not open overlay settings." to listOf("ಓವರ್‌ಲೇ ಸೆಟ್ಟಿಂಗ್‌ಗಳನ್ನು ತೆರೆಯಲಾಗಲಿಲ್ಲ.", "ओवरले सेटिंग्स नहीं खुल सकीं।", "ஓவர்லே அமைப்புகளைத் திறக்க முடியவில்லை.", "ఓవర్‌లే సెట్టింగ్‌లను తెరవలేకపోయాం."),
        "Floating Bubble is enabled for background booking reminders." to listOf("ಹಿನ್ನಲೆ ಬುಕ್ಕಿಂಗ್ ನೆನಪಿಗಾಗಿ ಫ್ಲೋಟಿಂಗ್ ಬಬಲ್ ಸಕ್ರಿಯವಾಗಿದೆ.", "बैकग्राउंड बुकिंग रिमाइंडर के लिए फ्लोटिंग बबल सक्षम है।", "பின்னணி முன்பதிவு நினைவூட்டல்களுக்கு மிதக்கும் குமிழி இயக்கப்பட்டுள்ளது.", "బ్యాక్‌గ్రౌండ్ బుకింగ్ రిమైండర్‌ల కోసం ఫ్లోటింగ్ బబుల్ ప్రారంభించబడింది."),
        "APPROVED" to listOf("ಅನುಮೋದಿಸಲಾಗಿದೆ", "स्वीकृत", "அங்கீகரிக்கப்பட்டது", "ఆమోదించబడింది"),
        "Verification Pending" to listOf("ಪರಿಶೀಲನೆ ಬಾಕಿ", "सत्यापन लंबित", "சரிபார்ப்பு நிலுவையில்", "ధృవీకరణ పెండింగ్‌లో ఉంది"),
        "Not uploaded" to listOf("ಅಪ್‌ಲೋಡ್ ಆಗಿಲ್ಲ", "अपलोड नहीं हुआ", "பதிவேற்றப்படவில்லை", "అప్‌లోడ్ కాలేదు"),
        "UPLOAD" to listOf("ಅಪ್‌ಲೋಡ್", "अपलोड", "பதிவேற்று", "అప్‌లోడ్"),
        "REPLACE" to listOf("ಬದಲಾಯಿಸಿ", "बदलें", "மாற்று", "మార్చు"),
        "Review image before upload" to listOf("ಅಪ್‌ಲೋಡ್ ಮೊದಲು ಚಿತ್ರ ಪರಿಶೀಲಿಸಿ", "अपलोड से पहले छवि जांचें", "பதிவேற்றும் முன் படத்தைச் சரிபார்க்கவும்", "అప్‌లోడ్‌కు ముందు చిత్రాన్ని పరిశీలించండి"),
        "UPLOADING…" to listOf("ಅಪ್‌ಲೋಡ್ ಆಗುತ್ತಿದೆ…", "अपलोड हो रहा है…", "பதிவேற்றப்படுகிறது…", "అప్‌లోడ్ అవుతోంది…"),
        "VERIFY OTP" to listOf("OTP ಪರಿಶೀಲಿಸಿ", "OTP सत्यापित करें", "OTP சரிபார்க்கவும்", "OTP ధృవీకరించండి"),
        "CANCEL" to listOf("ರದ್ದುಮಾಡಿ", "रद्द करें", "ரத்துசெய்", "రద్దు చేయి"),
        "Name, mobile number, email and account status" to listOf("ಹೆಸರು, ಮೊಬೈಲ್ ಸಂಖ್ಯೆ, ಇಮೇಲ್ ಮತ್ತು ಖಾತೆ ಸ್ಥಿತಿ", "नाम, मोबाइल नंबर, ईमेल और खाता स्थिति", "பெயர், மொபைல் எண், மின்னஞ்சல் மற்றும் கணக்கு நிலை", "పేరు, మొబైల్ నంబర్, ఇమెయిల్ మరియు ఖాతా స్థితి"),
        "Aadhaar · PAN · Driving Licence" to listOf("ಆಧಾರ್ · PAN · ಚಾಲನಾ ಪರವಾನಗಿ", "आधार · PAN · ड्राइविंग लाइसेंस", "ஆதார் · PAN · ஓட்டுநர் உரிமம்", "ఆధార్ · PAN · డ్రైవింగ్ లైసెన్స్"),
        "RC · Insurance · FC · Road Tax · Permit" to listOf("RC · ವಿಮೆ · FC · ರಸ್ತೆ ತೆರಿಗೆ · ಪರವಾನಗಿ", "RC · बीमा · FC · रोड टैक्स · परमिट", "RC · காப்பீடு · FC · சாலை வரி · அனுமதி", "RC · బీమా · FC · రోడ్ ట్యాక్స్ · పర్మిట్"),
        "Share & Rate Us" to listOf("ಹಂಚಿಕೊಳ್ಳಿ ಮತ್ತು ರೇಟಿಂಗ್ ನೀಡಿ", "शेयर करें और रेटिंग दें", "பகிர்ந்து மதிப்பிடுங்கள்", "షేర్ చేసి రేటింగ్ ఇవ్వండి"),
        "Coming later" to listOf("ಶೀಘ್ರದಲ್ಲೇ ಲಭ್ಯ", "जल्द उपलब्ध होगा", "விரைவில் கிடைக்கும்", "త్వరలో అందుబాటులోకి వస్తుంది"),
        "Ambulance · 108" to listOf("ಆಂಬ್ಯುಲೆನ್ಸ್ · 108", "एम्बुलेंस · 108", "ஆம்புலன்ஸ் · 108", "అంబులెన్స్ · 108"),
        "Emergency services · 112" to listOf("ತುರ್ತು ಸೇವೆಗಳು · 112", "आपातकालीन सेवाएं · 112", "அவசர சேவைகள் · 112", "అత్యవసర సేవలు · 112"),
        "Partner type" to listOf("Hero ಪ್ರಕಾರ", "Hero प्रकार", "Hero வகை", "Hero రకం"),
        "Vehicle type" to listOf("ವಾಹನದ ಪ್ರಕಾರ", "वाहन का प्रकार", "வாகன வகை", "వాహనం రకం"),
        "Registration number" to listOf("ನೋಂದಣಿ ಸಂಖ್ಯೆ", "पंजीकरण संख्या", "பதிவு எண்", "రిజిస్ట్రేషన్ నంబర్"),
        "Gear type" to listOf("ಗೇರ್ ಪ್ರಕಾರ", "गियर प्रकार", "கியர் வகை", "గేర్ రకం"),
        "Driving Licence number" to listOf("ಚಾಲನಾ ಪರವಾನಗಿ ಸಂಖ್ಯೆ", "ड्राइविंग लाइसेंस नंबर", "ஓட்டுநர் உரிம எண்", "డ్రైవింగ్ లైసెన్స్ నంబర్"),
        "Verification:" to listOf("ಪರಿಶೀಲನೆ:", "सत्यापन:", "சரிபார்ப்பு:", "ధృవీకరణ:"),
        "Not provided" to listOf("ಒದಗಿಸಿಲ್ಲ", "उपलब्ध नहीं", "வழங்கப்படவில்லை", "అందించలేదు"),
        "PENDING" to listOf("ಬಾಕಿ", "लंबित", "நிலுவை", "పెండింగ్"),
        "SEND WHATSAPP OTP" to listOf("WhatsApp OTP ಕಳುಹಿಸಿ", "WhatsApp OTP भेजें", "WhatsApp OTP அனுப்பு", "WhatsApp OTP పంపండి"),
        "SENDING…" to listOf("ಕಳುಹಿಸಲಾಗುತ್ತಿದೆ…", "भेजा जा रहा है…", "அனுப்பப்படுகிறது…", "పంపుతోంది…"),
        "VERIFYING…" to listOf("ಪರಿಶೀಲಿಸಲಾಗುತ್ತಿದೆ…", "सत्यापित किया जा रहा है…", "சரிபார்க்கப்படுகிறது…", "ధృవీకరిస్తోంది…"),
        "WhatsApp OTP sent. Enter the 6-digit code." to listOf("WhatsApp OTP ಕಳುಹಿಸಲಾಗಿದೆ. 6 ಅಂಕಿಯ ಕೋಡ್ ನಮೂದಿಸಿ.", "WhatsApp OTP भेजा गया। 6 अंकों का कोड दर्ज करें।", "WhatsApp OTP அனுப்பப்பட்டது. 6 இலக்கக் குறியீட்டை உள்ளிடவும்.", "WhatsApp OTP పంపబడింది. 6 అంకెల కోడ్ నమోదు చేయండి."),
        "Mobile verified." to listOf("ಮೊಬೈಲ್ ಸಂಖ್ಯೆ ಪರಿಶೀಲಿಸಲಾಗಿದೆ.", "मोबाइल सत्यापित किया गया।", "மொபைல் சரிபார்க்கப்பட்டது.", "మొబైల్ ధృవీకరించబడింది."),
        "Email saved." to listOf("ಇಮೇಲ್ ಉಳಿಸಲಾಗಿದೆ.", "ईमेल सहेजा गया।", "மின்னஞ்சல் சேமிக்கப்பட்டது.", "ఇమెయిల్ సేవ్ చేయబడింది."),
        "Could not send OTP." to listOf("OTP ಕಳುಹಿಸಲಾಗಲಿಲ್ಲ.", "OTP नहीं भेजा जा सका।", "OTP அனுப்ப முடியவில்லை.", "OTP పంపలేకపోయాం."),
        "OTP verification failed." to listOf("OTP ಪರಿಶೀಲನೆ ವಿಫಲವಾಗಿದೆ.", "OTP सत्यापन विफल हुआ।", "OTP சரிபார்ப்பு தோல்வியடைந்தது.", "OTP ధృవీకరణ విఫలమైంది."),
        "Could not save email." to listOf("ಇಮೇಲ್ ಉಳಿಸಲಾಗಲಿಲ್ಲ.", "ईमेल सहेजा नहीं जा सका।", "மின்னஞ்சலைச் சேமிக்க முடியவில்லை.", "ఇమెయిల్ సేవ్ చేయలేకపోయాం."),
        "Your language choice is saved on this device. Language changes apply across supported screens." to listOf("ನಿಮ್ಮ ಭಾಷೆಯ ಆಯ್ಕೆ ಈ ಸಾಧನದಲ್ಲಿ ಉಳಿಸಲಾಗಿದೆ. ಬೆಂಬಲಿತ ಎಲ್ಲಾ ಪರದೆಗಳಲ್ಲಿ ಭಾಷೆ ಬದಲಾಗುತ್ತದೆ.", "आपकी भाषा पसंद इस डिवाइस पर सहेजी गई है। समर्थित सभी स्क्रीन पर भाषा लागू होगी।", "உங்கள் மொழித் தேர்வு இந்த சாதனத்தில் சேமிக்கப்படுகிறது. ஆதரிக்கப்படும் அனைத்து திரைகளிலும் மொழி மாறும்.", "మీ భాష ఎంపిక ఈ పరికరంలో సేవ్ అవుతుంది. మద్దతు ఉన్న అన్ని స్క్రీన్‌లకు భాష వర్తిస్తుంది."),
        "AADHAAR CARD · FRONT" to listOf("ಆಧಾರ್ ಕಾರ್ಡ್ · ಮುಂಭಾಗ", "आधार कार्ड · आगे", "ஆதார் அட்டை · முன்பக்கம்", "ఆధార్ కార్డ్ · ముందు"),
        "AADHAAR CARD · BACK" to listOf("ಆಧಾರ್ ಕಾರ್ಡ್ · ಹಿಂಭಾಗ", "आधार कार्ड · पीछे", "ஆதார் அட்டை · பின்பக்கம்", "ఆధార్ కార్డ్ · వెనుక"),
        "PAN CARD" to listOf("PAN ಕಾರ್ಡ್", "PAN कार्ड", "PAN அட்டை", "PAN కార్డ్"),
        "DRIVING LICENCE · FRONT" to listOf("ಚಾಲನಾ ಪರವಾನಗಿ · ಮುಂಭಾಗ", "ड्राइविंग लाइसेंस · आगे", "ஓட்டுநர் உரிமம் · முன்பக்கம்", "డ్రైవింగ్ లైసెన్స్ · ముందు"),
        "DRIVING LICENCE · BACK" to listOf("ಚಾಲನಾ ಪರವಾನಗಿ · ಹಿಂಭಾಗ", "ड्राइविंग लाइसेंस · पीछे", "ஓட்டுநர் உரிமம் · பின்பக்கம்", "డ్రైవింగ్ లైసెన్స్ · వెనుక"),
        "REGISTRATION CERTIFICATE (RC)" to listOf("ನೋಂದಣಿ ಪ್ರಮಾಣಪತ್ರ (RC)", "पंजीकरण प्रमाणपत्र (RC)", "பதிவுச் சான்றிதழ் (RC)", "రిజిస్ట్రేషన్ సర్టిఫికేట్ (RC)"),
        "VEHICLE INSURANCE" to listOf("ವಾಹನ ವಿಮೆ", "वाहन बीमा", "வாகன காப்பீடு", "వాహన బీమా"),
        "FITNESS CERTIFICATE (FC)" to listOf("ಫಿಟ್ನೆಸ್ ಪ್ರಮಾಣಪತ್ರ (FC)", "फिटनेस प्रमाणपत्र (FC)", "தகுதிச் சான்றிதழ் (FC)", "ఫిట్‌నెస్ సర్టిఫికేట్ (FC)"),
        "ROAD TAX" to listOf("ರಸ್ತೆ ತೆರಿಗೆ", "रोड टैक्स", "சாலை வரி", "రోడ్ ట్యాక్స్"),
        "PERMIT" to listOf("ಪರವಾನಗಿ", "परमिट", "அனுமதி", "పర్మిట్"),
        "SELFIE PHOTO" to listOf("ಸೆಲ್ಫಿ ಫೋಟೋ", "सेल्फी फोटो", "செல்ஃபி புகைப்படம்", "సెల్ఫీ ఫోటో"),
        "REVIEW IMAGE BEFORE UPLOAD" to listOf("ಅಪ್‌ಲೋಡ್ ಮೊದಲು ಚಿತ್ರ ಪರಿಶೀಲಿಸಿ", "अपलोड से पहले छवि जांचें", "பதிவேற்றும் முன் படத்தைச் சரிபார்க்கவும்", "అప్‌లోడ్‌కు ముందు చిత్రాన్ని పరిశీలించండి"),
        "Verified" to listOf("ಪರಿಶೀಲಿಸಲಾಗಿದೆ", "सत्यापित", "சரிபார்க்கப்பட்டது", "ధృవీకరించబడింది"),
        "Rejected · Please re-upload" to listOf("ತಿರಸ್ಕರಿಸಲಾಗಿದೆ · ಮತ್ತೆ ಅಪ್‌ಲೋಡ್ ಮಾಡಿ", "अस्वीकृत · फिर से अपलोड करें", "நிராகரிக்கப்பட்டது · மீண்டும் பதிவேற்றவும்", "తిరస్కరించబడింది · మళ్లీ అప్‌లోడ్ చేయండి"),
        "Preparing image…" to listOf("ಚಿತ್ರ ಸಿದ್ಧಪಡಿಸಲಾಗುತ್ತಿದೆ…", "छवि तैयार की जा रही है…", "படம் தயாராகிறது…", "చిత్రం సిద్ధమవుతోంది…"),
        "Could not prepare image." to listOf("ಚಿತ್ರ ಸಿದ್ಧಪಡಿಸಲಾಗಲಿಲ್ಲ.", "छवि तैयार नहीं हो सकी।", "படத்தைத் தயாரிக்க முடியவில்லை.", "చిత్రాన్ని సిద్ధం చేయలేకపోయాం."),
        "Uploading securely…" to listOf("ಸುರಕ್ಷಿತವಾಗಿ ಅಪ್‌ಲೋಡ್ ಆಗುತ್ತಿದೆ…", "सुरक्षित रूप से अपलोड हो रहा है…", "பாதுகாப்பாக பதிவேற்றப்படுகிறது…", "సురక్షితంగా అప్‌లోడ్ అవుతోంది…"),
        "Uploaded. Verification Pending." to listOf("ಅಪ್‌ಲೋಡ್ ಆಗಿದೆ. ಪರಿಶೀಲನೆ ಬಾಕಿಯಿದೆ.", "अपलोड हो गया। सत्यापन लंबित है।", "பதிவேற்றப்பட்டது. சரிபார்ப்பு நிலுவையில் உள்ளது.", "అప్‌లోడ్ అయింది. ధృవీకరణ పెండింగ్‌లో ఉంది."),
        "Upload failed. Please try again." to listOf("ಅಪ್‌ಲೋಡ್ ವಿಫಲವಾಗಿದೆ. ಮತ್ತೆ ಪ್ರಯತ್ನಿಸಿ.", "अपलोड विफल हुआ। फिर से प्रयास करें।", "பதிவேற்றம் தோல்வியடைந்தது. மீண்டும் முயற்சிக்கவும்.", "అప్‌లోడ్ విఫలమైంది. మళ్లీ ప్రయత్నించండి."),
        "Image prepared · " to listOf("ಚಿತ್ರ ಸಿದ್ಧವಾಗಿದೆ · ", "छवि तैयार · ", "படம் தயாராகிவிட்டது · ", "చిత్రం సిద్ధమైంది · "),
        "Turn on GPS and wait for your location before going online." to listOf("ಆನ್‌ಲೈನ್‌ಗೆ ಹೋಗುವ ಮೊದಲು GPS ಆನ್ ಮಾಡಿ ಮತ್ತು ನಿಮ್ಮ ಸ್ಥಳಕ್ಕಾಗಿ ಕಾಯಿರಿ.", "ऑनलाइन होने से पहले GPS चालू करें और अपनी लोकेशन की प्रतीक्षा करें।", "ஆன்லைனுக்குச் செல்லும் முன் GPS-ஐ இயக்கி உங்கள் இருப்பிடத்திற்காக காத்திருக்கவும்.", "ఆన్‌లైన్‌కి వెళ్లే ముందు GPS ఆన్ చేసి మీ లొకేషన్ కోసం వేచి ఉండండి."),
        "Overlay permission is needed for the online booking reminder bubble." to listOf("ಆನ್‌ಲೈನ್ ಬುಕ್ಕಿಂಗ್ ರಿಮೈಂಡರ್ ಬಬಲ್‌ಗೆ ಇತರ ಆಪ್‌ಗಳ ಮೇಲೆ ತೋರಿಸುವ ಅನುಮತಿ ಅಗತ್ಯ.", "ऑनलाइन बुकिंग रिमाइंडर बबल के लिए अन्य ऐप्स पर दिखाने की अनुमति आवश्यक है।", "ஆன்லைன் முன்பதிவு நினைவூட்டல் பபிளுக்கு பிற செயலிகளின் மேல் காட்டும் அனுமதி தேவை.", "ఆన్‌లైన్ బుకింగ్ రిమైండర్ బబుల్‌కు ఇతర యాప్‌లపై చూపించే అనుమతి అవసరం."),
        "Recharge payment gateway is not connected yet." to listOf("ವಾಲೆಟ್ ರೀಚಾರ್ಜ್ ಪಾವತಿ ಗೇಟ್‌ವೇ ಇನ್ನೂ ಸಂಪರ್ಕಗೊಂಡಿಲ್ಲ.", "वॉलेट रिचार्ज भुगतान गेटवे अभी कनेक्ट नहीं है।", "வாலெட் ரீசார்ஜ் கட்டண நுழைவாயில் இன்னும் இணைக்கப்படவில்லை.", "వాలెట్ రీఛార్జ్ పేమెంట్ గేట్‌వే ఇంకా కనెక్ట్ కాలేదు."),
        "Waiting for GPS location." to listOf("GPS ಸ್ಥಳಕ್ಕಾಗಿ ಕಾಯಲಾಗುತ್ತಿದೆ.", "GPS लोकेशन की प्रतीक्षा है।", "GPS இருப்பிடத்திற்காக காத்திருக்கிறது.", "GPS లొకేషన్ కోసం వేచి ఉంది."),
        "Customer phone number is unavailable." to listOf("ಗ್ರಾಹಕರ ಮೊಬೈಲ್ ಸಂಖ್ಯೆ ಲಭ್ಯವಿಲ್ಲ.", "ग्राहक का मोबाइल नंबर उपलब्ध नहीं है।", "வாடிக்கையாளரின் மொபைல் எண் கிடைக்கவில்லை.", "కస్టమర్ మొబైల్ నంబర్ అందుబాటులో లేదు."),
        "Customer chat contact is unavailable." to listOf("ಗ್ರಾಹಕರ ಚಾಟ್ ಸಂಪರ್ಕ ಲಭ್ಯವಿಲ್ಲ.", "ग्राहक का चैट संपर्क उपलब्ध नहीं है।", "வாடிக்கையாளர் அரட்டை தொடர்பு கிடைக்கவில்லை.", "కస్టమర్ చాట్ కాంటాక్ట్ అందుబాటులో లేదు."),
        "Waiting for your current location." to listOf("ನಿಮ್ಮ ಪ್ರಸ್ತುತ ಸ್ಥಳಕ್ಕಾಗಿ ಕಾಯಲಾಗುತ್ತಿದೆ.", "आपकी वर्तमान लोकेशन की प्रतीक्षा है।", "உங்கள் தற்போதைய இருப்பிடத்திற்காக காத்திருக்கிறது.", "మీ ప్రస్తుత లొకేషన్ కోసం వేచి ఉంది."),
        "No nearby \$category locations found." to listOf("ಹತ್ತಿರದಲ್ಲಿ \$category ಸ್ಥಳಗಳು ಕಂಡುಬಂದಿಲ್ಲ.", "पास में \$category स्थान नहीं मिले।", "அருகில் \$category இடங்கள் எதுவும் இல்லை.", "సమీపంలో \$category లొకేషన్‌లు కనబడలేదు."),
        "Could not load nearby places. Try again." to listOf("ಹತ್ತಿರದ ಸ್ಥಳಗಳನ್ನು ಲೋಡ್ ಮಾಡಲು ಸಾಧ್ಯವಾಗಲಿಲ್ಲ. ಮತ್ತೆ ಪ್ರಯತ್ನಿಸಿ.", "पास के स्थान लोड नहीं हो सके। फिर से प्रयास करें।", "அருகிலுள்ள இடங்களை ஏற்ற முடியவில்லை. மீண்டும் முயற்சிக்கவும்.", "సమీప ప్రదేశాలను లోడ్ చేయలేకపోయాం. మళ్లీ ప్రయత్నించండి."),
        "Waiting for your location." to listOf("ನಿಮ್ಮ ಸ್ಥಳಕ್ಕಾಗಿ ಕಾಯಲಾಗುತ್ತಿದೆ.", "आपकी लोकेशन की प्रतीक्षा है।", "உங்கள் இருப்பிடத்திற்காக காத்திருக்கிறது.", "మీ లొకేషన్ కోసం వేచి ఉంది."),
        "Unable to open phone app." to listOf("ಫೋನ್ ಆಪ್ ತೆರೆಯಲು ಸಾಧ್ಯವಾಗಲಿಲ್ಲ.", "फ़ोन ऐप नहीं खुल सका।", "தொலைபேசி செயலியைத் திறக்க முடியவில்லை.", "ఫోన్ యాప్‌ను తెరవలేకపోయాం."),
        "cab_driver" to listOf("ಕ್ಯಾಬ್ ಚಾಲಕ", "कैब चालक", "கேப் ஓட்டுநர்", "క్యాబ్ డ్రైవర్"),
        "approved" to listOf("ಅನುಮೋದಿಸಲಾಗಿದೆ", "स्वीकृत", "அங்கீகரிக்கப்பட்டது", "ఆమోదించబడింది"),
        "pending" to listOf("ಬಾಕಿ", "लंबित", "நிலுவை", "పెండింగ్"),
        "suspended" to listOf("ಅಮಾನತುಗೊಳಿಸಲಾಗಿದೆ", "निलंबित", "இடைநீக்கம் செய்யப்பட்டது", "సస్పెండ్ చేయబడింది"),
        "rejected" to listOf("ತಿರಸ್ಕರಿಸಲಾಗಿದೆ", "अस्वीकृत", "நிராகரிக்கப்பட்டது", "తిరస్కరించబడింది"),
        "Mobile number updated and verified." to listOf("ಮೊಬೈಲ್ ಸಂಖ್ಯೆ ಬದಲಿಸಿ ಪರಿಶೀಲಿಸಲಾಗಿದೆ.", "मोबाइल नंबर अपडेट और सत्यापित किया गया।", "மொபைல் எண் புதுப்பிக்கப்பட்டு சரிபார்க்கப்பட்டது.", "మొబైల్ నంబర్ అప్‌డేట్ చేసి ధృవీకరించబడింది."),
        "Enter a valid 10-digit Indian mobile number." to listOf("ಮಾನ್ಯವಾದ 10 ಅಂಕಿಯ ಭಾರತೀಯ ಮೊಬೈಲ್ ಸಂಖ್ಯೆಯನ್ನು ನಮೂದಿಸಿ.", "मान्य 10 अंकों का भारतीय मोबाइल नंबर दर्ज करें।", "சரியான 10 இலக்க இந்திய மொபைல் எண்ணை உள்ளிடவும்.", "చెల్లుబాటు అయ్యే 10 అంకెల భారతీయ మొబైల్ నంబర్ నమోదు చేయండి."),
        "WhatsApp OTP service is not configured." to listOf("WhatsApp OTP ಸೇವೆ ಇನ್ನೂ ಸಿದ್ಧವಾಗಿಲ್ಲ.", "WhatsApp OTP सेवा कॉन्फ़िगर नहीं है।", "WhatsApp OTP சேவை அமைக்கப்படவில்லை.", "WhatsApp OTP సేవ కాన్ఫిగర్ కాలేదు."),
        "Valid Hero session required." to listOf("ಮಾನ್ಯವಾದ Hero ಖಾತೆ ಸೆಷನ್ ಅಗತ್ಯ.", "मान्य Hero सत्र आवश्यक है।", "செல்லுபடியாகும் Hero அமர்வு தேவை.", "చెల్లుబాటు అయ్యే Hero సెషన్ అవసరం."),
        "Could not send WhatsApp OTP." to listOf("WhatsApp OTP ಕಳುಹಿಸಲಾಗಲಿಲ್ಲ.", "WhatsApp OTP नहीं भेजा जा सका।", "WhatsApp OTP அனுப்ப முடியவில்லை.", "WhatsApp OTP పంపలేకపోయాం."),
        "Enter a valid mobile number and 6-digit OTP." to listOf("ಮಾನ್ಯವಾದ ಮೊಬೈಲ್ ಸಂಖ್ಯೆ ಮತ್ತು 6 ಅಂಕಿಯ OTP ನಮೂದಿಸಿ.", "मान्य मोबाइल नंबर और 6 अंकों का OTP दर्ज करें।", "சரியான மொபைல் எண் மற்றும் 6 இலக்க OTP-ஐ உள்ளிடவும்.", "చెల్లుబాటు అయ్యే మొబైల్ నంబర్, 6 అంకెల OTP నమోదు చేయండి."),
        "WhatsApp OTP verification service is not configured." to listOf("WhatsApp OTP ಪರಿಶೀಲನಾ ಸೇವೆ ಸಿದ್ಧವಾಗಿಲ್ಲ.", "WhatsApp OTP सत्यापन सेवा कॉन्फ़िगर नहीं है।", "WhatsApp OTP சரிபார்ப்பு சேவை அமைக்கப்படவில்லை.", "WhatsApp OTP ధృవీకరణ సేవ కాన్ఫిగర్ కాలేదు."),
        "Could not confirm the verified mobile number." to listOf("ಪರಿಶೀಲಿಸಿದ ಮೊಬೈಲ್ ಸಂಖ್ಯೆಯನ್ನು ದೃಢೀಕರಿಸಲಾಗಲಿಲ್ಲ.", "सत्यापित मोबाइल नंबर की पुष्टि नहीं हो सकी।", "சரிபார்க்கப்பட்ட மொபைல் எண்ணை உறுதிப்படுத்த முடியவில்லை.", "ధృవీకరించిన మొబైల్ నంబర్‌ను నిర్ధారించలేకపోయాం."),
        "Profile service is not configured." to listOf("ಪ್ರೊಫೈಲ್ ಸೇವೆ ಸಿದ್ಧವಾಗಿಲ್ಲ.", "प्रोफ़ाइल सेवा कॉन्फ़िगर नहीं है।", "சுயவிவர சேவை அமைக்கப்படவில்லை.", "ప్రొఫైల్ సేవ కాన్ఫిగర్ కాలేదు."),
        "Enter a valid email address or leave it blank." to listOf("ಮಾನ್ಯವಾದ ಇಮೇಲ್ ವಿಳಾಸ ನಮೂದಿಸಿ ಅಥವಾ ಖಾಲಿ ಬಿಡಿ.", "मान्य ईमेल पता दर्ज करें या खाली छोड़ दें।", "சரியான மின்னஞ்சல் முகவரியை உள்ளிடவும் அல்லது காலியாக விடவும்.", "చెల్లుబాటు అయ్యే ఇమెయిల్ చిరునామా నమోదు చేయండి లేదా ఖాళీగా వదిలేయండి."),
        "Could not save email. Please try again." to listOf("ಇಮೇಲ್ ಉಳಿಸಲಾಗಲಿಲ್ಲ. ಮತ್ತೆ ಪ್ರಯತ್ನಿಸಿ.", "ईमेल सहेजा नहीं जा सका। फिर से प्रयास करें।", "மின்னஞ்சலைச் சேமிக்க முடியவில்லை. மீண்டும் முயற்சிக்கவும்.", "ఇమెయిల్ సేవ్ చేయలేకపోయాం. మళ్లీ ప్రయత్నించండి."),
        "Could not send WhatsApp OTP. Please retry." to listOf("WhatsApp OTP ಕಳುಹಿಸಲಾಗಲಿಲ್ಲ. ಮತ್ತೆ ಪ್ರಯತ್ನಿಸಿ.", "WhatsApp OTP नहीं भेजा जा सका। फिर से प्रयास करें।", "WhatsApp OTP அனுப்ப முடியவில்லை. மீண்டும் முயற்சிக்கவும்.", "WhatsApp OTP పంపలేకపోయాం. మళ్లీ ప్రయత్నించండి."),
        "OTP is invalid or expired." to listOf("OTP ತಪ್ಪಾಗಿದೆ ಅಥವಾ ಅವಧಿ ಮುಗಿದಿದೆ.", "OTP अमान्य है या इसकी अवधि समाप्त हो गई है।", "OTP தவறானது அல்லது காலாவதியானது.", "OTP చెల్లదు లేదా గడువు ముగిసింది."),
        "This mobile number is already linked to another QORZ account." to listOf("ಈ ಮೊಬೈಲ್ ಸಂಖ್ಯೆ ಈಗಾಗಲೇ ಮತ್ತೊಂದು QORZ ಖಾತೆಗೆ ಸಂಪರ್ಕಿಸಲಾಗಿದೆ.", "यह मोबाइल नंबर पहले से किसी अन्य QORZ खाते से जुड़ा है।", "இந்த மொபைல் எண் ஏற்கனவே மற்றொரு QORZ கணக்குடன் இணைக்கப்பட்டுள்ளது.", "ఈ మొబైల్ నంబర్ ఇప్పటికే మరో QORZ ఖాతాకు లింక్ అయింది."),
        "Could not update mobile number. Please try again." to listOf("ಮೊಬೈಲ್ ಸಂಖ್ಯೆ ಬದಲಾಯಿಸಲು ಸಾಧ್ಯವಾಗಲಿಲ್ಲ. ಮತ್ತೆ ಪ್ರಯತ್ನಿಸಿ.", "मोबाइल नंबर अपडेट नहीं हो सका। फिर से प्रयास करें।", "மொபைல் எண்ணைப் புதுப்பிக்க முடியவில்லை. மீண்டும் முயற்சிக்கவும்.", "మొబైల్ నంబర్ అప్‌డేట్ చేయలేకపోయాం. మళ్లీ ప్రయత్నించండి."),
        "Create your QORZ Hero account. You can add your profile and vehicle details later." to listOf("ನಿಮ್ಮ QORZ Hero ಖಾತೆಯನ್ನು ರಚಿಸಿ. ಪ್ರೊಫೈಲ್ ಮತ್ತು ವಾಹನದ ವಿವರಗಳನ್ನು ನಂತರ ಸೇರಿಸಬಹುದು.", "अपना QORZ Hero खाता बनाएं। प्रोफ़ाइल और वाहन का विवरण बाद में जोड़ सकते हैं।", "உங்கள் QORZ Hero கணக்கை உருவாக்குங்கள். சுயவிவரம் மற்றும் வாகன விவரங்களை பின்னர் சேர்க்கலாம்.", "మీ QORZ Hero ఖాతాను సృష్టించండి. ప్రొఫైల్, వాహన వివరాలను తర్వాత జోడించవచ్చు."),
        "Change mobile number" to listOf("ಮೊಬೈಲ್ ಸಂಖ್ಯೆ ಬದಲಿಸಿ", "मोबाइल नंबर बदलें", "மொபைல் எண்ணை மாற்றவும்", "మొబైల్ నంబర్ మార్చండి"),
        "10-digit mobile number" to listOf("10 ಅಂಕಿಯ ಮೊಬೈಲ್ ಸಂಖ್ಯೆ", "10 अंकों का मोबाइल नंबर", "10 இலக்க மொபைல் எண்", "10 అంకెల మొబైల్ నంబర్"),
        "ANNOUNCE TRIP" to listOf("ಪ್ರಯಾಣ ಪ್ರಕಟಿಸಿ", "यात्रा की घोषणा करें", "பயணத்தை அறிவிக்கவும்", "ట్రిప్‌ను ప్రకటించండి"),
        "Loading bookings, earnings and account status…" to listOf("ಬುಕ್ಕಿಂಗ್‌ಗಳು, ಆದಾಯ ಮತ್ತು ಖಾತೆ ಸ್ಥಿತಿಯನ್ನು ಲೋಡ್ ಮಾಡಲಾಗುತ್ತಿದೆ…", "बुकिंग, कमाई और खाता स्थिति लोड हो रही है…", "முன்பதிவுகள், வருமானம் மற்றும் கணக்கு நிலை ஏற்றப்படுகிறது…", "బుకింగ్‌లు, ఆదాయం, ఖాతా స్థితి లోడ్ అవుతున్నాయి…"),
        "Preparing your dashboard" to listOf("ನಿಮ್ಮ ಡ್ಯಾಶ್‌ಬೋರ್ಡ್ ಸಿದ್ಧಪಡಿಸಲಾಗುತ್ತಿದೆ", "आपका डैशबोर्ड तैयार हो रहा है", "உங்கள் டாஷ்போர்டு தயாராகிறது", "మీ డ్యాష్‌బోర్డ్ సిద్ధమవుతోంది"),
        "Pickup · " to listOf("ಪಿಕಪ್ · ", "पिकअप · ", "பிக்கப் · ", "పికప్ · "),
        "Drop · " to listOf("ಡ್ರಾಪ್ · ", "ड्रॉप · ", "இறங்கும் இடம் · ", "డ్రాప్ · "),
        "Pickup: " to listOf("ಪಿಕಪ್: ", "पिकअप: ", "பிக்கப்: ", "పికప్: "),
        "Drop: " to listOf("ಡ್ರಾಪ್: ", "ड्रॉप: ", "இறங்கும் இடம்: ", "డ్రాప్: "),
        "1 completed trips" to listOf("1 ಪೂರ್ಣಗೊಂಡ ಪ್ರಯಾಣ", "1 पूरी हुई यात्रा", "1 முடிந்த பயணம்", "1 పూర్తయిన ట్రిప్"),
        "10 completed trips" to listOf("10 ಪೂರ್ಣಗೊಂಡ ಪ್ರಯಾಣಗಳು", "10 पूरी हुई यात्राएं", "10 முடிந்த பயணங்கள்", "10 పూర్తయిన ట్రిప్‌లు"),
        "25 completed trips" to listOf("25 ಪೂರ್ಣಗೊಂಡ ಪ್ರಯಾಣಗಳು", "25 पूरी हुई यात्राएं", "25 முடிந்த பயணங்கள்", "25 పూర్తయిన ట్రిప్‌లు"),
        "50 completed trips" to listOf("50 ಪೂರ್ಣಗೊಂಡ ಪ್ರಯಾಣಗಳು", "50 पूरी हुई यात्राएं", "50 முடிந்த பயணங்கள்", "50 పూర్తయిన ట్రిప్‌లు"),
        "100 completed trips" to listOf("100 ಪೂರ್ಣಗೊಂಡ ಪ್ರಯಾಣಗಳು", "100 पूरी हुई यात्राएं", "100 முடிந்த பயணங்கள்", "100 పూర్తయిన ట్రಿಪ్‌లు"),
        "Allow QORZ Hero background location for automatic recovery and continuous live GPS." to listOf("ಸ್ವಯಂಚಾಲಿತ ಮರುಪ್ರಾರಂಭ ಮತ್ತು ನಿರಂತರ ಲೈವ್ GPS‌ಗಾಗಿ QORZ Hero ಹಿನ್ನೆಲೆ ಸ್ಥಳ ಅನುಮತಿಸಿ.", "स्वचालित रिकवरी और लगातार लाइव GPS के लिए QORZ Hero को बैकग्राउंड लोकेशन दें।", "தானியங்கி மீட்பு மற்றும் தொடர்ச்சியான நேரடி GPS-க்காக QORZ Hero பின்னணி இருப்பிடத்தை அனுமதிக்கவும்.", "ఆటోమేటిక్ రికవరీ, నిరంతర లైవ్ GPS కోసం QORZ Hero బ్యాక్‌గ్రౌండ్ లొకేషన్‌ను అనుమతించండి."),
        "Keep QORZ Hero active in background?" to listOf("QORZ Hero ಅನ್ನು ಹಿನ್ನೆಲೆಯಲ್ಲೂ ಸಕ್ರಿಯವಾಗಿಡಬೇಕೇ?", "QORZ Hero को बैकग्राउंड में सक्रिय रखें?", "QORZ Hero-ஐ பின்னணியில் செயலில் வைத்திருக்கவா?", "QORZ Heroని బ్యాక్‌గ్రౌండ్‌లో యాక్టివ్‌గా ఉంచాలా?"),
        "CONTINUE WITHOUT" to listOf("ಇಲ್ಲದೆ ಮುಂದುವರಿಯಿರಿ", "इसके बिना जारी रखें", "இது இல்லாமல் தொடரவும்", "ఇది లేకుండా కొనసాగించండి"),
        "Hero information could not be loaded." to listOf("Hero ಮಾಹಿತಿಯನ್ನು ಲೋಡ್ ಮಾಡಲು ಸಾಧ್ಯವಾಗಲಿಲ್ಲ.", "Hero की जानकारी लोड नहीं हो सकी।", "Hero தகவலை ஏற்ற முடியவில்லை.", "Hero సమాచారం లోడ్ కాలేదు."),
        "Trip action failed." to listOf("ಪ್ರಯಾಣದ ಕಾರ್ಯ ವಿಫಲವಾಗಿದೆ.", "यात्रा की कार्रवाई विफल हुई।", "பயணச் செயல் தோல்வியடைந்தது.", "ట్రిప్ చర్య విఫలమైంది."),
        "Milestone unlocked" to listOf("ಮೈಲಿಗಲ್ಲು ಸಾಧಿಸಲಾಗಿದೆ", "लक्ष्य पूरा हुआ", "மைல்கல் திறக்கப்பட்டது", "మైలురాయి సాధించబడింది"),
        "IN PROGRESS" to listOf("ಪ್ರಗತಿಯಲ್ಲಿದೆ", "प्रगति में", "முன்னேற்றத்தில்", "ప్రగతిలో ఉంది"),
        "Pin pickup location" to listOf("ಪಿಕಪ್ ಸ್ಥಳವನ್ನು ಪಿನ್ ಮಾಡಿ", "पिकअप लोकेशन पिन करें", "பிக்கப் இடத்தைப் பின் செய்யவும்", "పికప్ లొకేషన్‌ను పిన్ చేయండి"),
        "Pin destination" to listOf("ಗಮ್ಯಸ್ಥಾನವನ್ನು ಪಿನ್ ಮಾಡಿ", "गंतव्य पिन करें", "சேருமிடத்தைப் பின் செய்யவும்", "గమ్యస్థానాన్ని పిన్ చేయండి"),
        "Move the map. The pin stays in the centre." to listOf("ನಕ್ಷೆಯನ್ನು ಸರಿಸಿ. ಪಿನ್ ಮಧ್ಯದಲ್ಲೇ ಇರುತ್ತದೆ.", "मैप को खिसकाएं। पिन बीच में रहेगा।", "வரைபடத்தை நகர்த்துங்கள். பின் மையத்தில் இருக்கும்.", "మ్యాప్‌ను కదపండి. పిన్ మధ్యలోనే ఉంటుంది."),
        "CONFIRM PIN LOCATION" to listOf("ಪಿನ್ ಸ್ಥಳವನ್ನು ದೃಢೀಕರಿಸಿ", "पिन लोकेशन की पुष्टि करें", "பின் இருப்பிடத்தை உறுதிப்படுத்தவும்", "పిన్ లొకేషన్‌ను నిర్ధారించండి"),
        "YOUR VEHICLE" to listOf("ನಿಮ್ಮ ವಾಹನ", "आपका वाहन", "உங்கள் வாகனம்", "మీ వాహనం"),
        "TRIP LOCATIONS" to listOf("ಪ್ರಯಾಣದ ಸ್ಥಳಗಳು", "यात्रा के स्थान", "பயண இடங்கள்", "ట్రిప్ లొకేషన్‌లు"),
        "From location" to listOf("ಪ್ರಾರಂಭ ಸ್ಥಳ", "शुरुआती स्थान", "தொடக்க இடம்", "ప్రారంభ స్థలం"),
        "Search pickup location" to listOf("ಪಿಕಪ್ ಸ್ಥಳ ಹುಡುಕಿ", "पिकअप लोकेशन खोजें", "பிக்கப் இடத்தைத் தேடுங்கள்", "పికప్ లొకేషన్‌ను వెతకండి"),
        "Turn on GPS and wait for your location." to listOf("GPS ಆನ್ ಮಾಡಿ ನಿಮ್ಮ ಸ್ಥಳಕ್ಕಾಗಿ ಕಾಯಿರಿ.", "GPS चालू करें और अपनी लोकेशन आने दें।", "GPS-ஐ இயக்கி உங்கள் இருப்பிடத்திற்காக காத்திருக்கவும்.", "GPS ఆన్ చేసి మీ లొకేషన్ కోసం వేచి ఉండండి."),
        "Could not get current location name." to listOf("ಪ್ರಸ್ತುತ ಸ್ಥಳದ ಹೆಸರನ್ನು ಪಡೆಯಲು ಸಾಧ್ಯವಾಗಲಿಲ್ಲ.", "वर्तमान लोकेशन का नाम नहीं मिल सका।", "தற்போதைய இடத்தின் பெயரைப் பெற முடியவில்லை.", "ప్రస్తుత లొకేషన్ పేరు పొందలేకపోయాం."),
        "RECENT SEARCHES" to listOf("ಇತ್ತೀಚಿನ ಹುಡುಕಾಟಗಳು", "हाल की खोजें", "சமீபத்திய தேடல்கள்", "ఇటీవలి శోధనలు"),
        "Swap" to listOf("ಬದಲಿಸಿ", "बदलें", "மாற்று", "మార్చు"),
        "Destination" to listOf("ಗಮ್ಯಸ್ಥಾನ", "गंतव्य", "சேருமிடம்", "గమ్యస్థానం"),
        "Search destination" to listOf("ಗಮ್ಯಸ್ಥಾನ ಹುಡುಕಿ", "गंतव्य खोजें", "சேருமிடத்தைத் தேடுங்கள்", "గమ్యస్థానాన్ని వెతకండి"),
        "SELECT ROUTES" to listOf("ಮಾರ್ಗ ಆಯ್ಕೆಮಾಡಿ", "मार्ग चुनें", "வழியைத் தேர்ந்தெடுக்கவும்", "మార్గాలను ఎంచుకోండి"),
        "Confirm route direction" to listOf("ಮಾರ್ಗದ ದಿಕ್ಕನ್ನು ದೃಢೀಕರಿಸಿ", "मार्ग की दिशा की पुष्टि करें", "பாதையின் திசையை உறுதிப்படுத்தவும்", "మార్గ దిశను నిర్ధారించండి"),
        "TRIP TYPE · AUTO DETECTED" to listOf("ಪ್ರಯಾಣದ ಪ್ರಕಾರ · ಸ್ವಯಂ ಪತ್ತೆ", "यात्रा प्रकार · स्वतः पता चला", "பயண வகை · தானாக கண்டறியப்பட்டது", "ట్రిప్ రకం · ఆటో గుర్తింపు"),
        "Outstation" to listOf("ನಗರದ ಹೊರಗೆ", "शहर के बाहर", "வெளியூர்", "అవుట్‌స్టేషన్"),
        "Airport" to listOf("ವಿಮಾನ ನಿಲ್ದಾಣ", "हवाई अड्डा", "விமான நிலையம்", "విమానాశ్రయం"),
        "City" to listOf("ನಗರ", "शहर", "நகரம்", "నగరం"),
        "Seats you want to offer on QORZ" to listOf("QORZ ನಲ್ಲಿ ನೀಡಲು ಬಯಸುವ ಸೀಟುಗಳು", "QORZ पर उपलब्ध कराने वाली सीटें", "QORZ-இல் வழங்க விரும்பும் இருக்கைகள்", "QORZలో అందించాలనుకునే సీట్లు"),
        "Previous" to listOf("ಹಿಂದಿನದು", "पिछला", "முந்தையது", "మునుపటి"),
        "Next" to listOf("ಮುಂದೆ", "अगला", "அடுத்து", "తదుపరి"),
        "CONFIRM ROUTE" to listOf("ಮಾರ್ಗ ದೃಢೀಕರಿಸಿ", "मार्ग की पुष्टि करें", "பாதையை உறுதிப்படுத்தவும்", "మార్గాన్ని నిర్ధారించండి"),
        "For Hero duty and booking access" to listOf("Hero ಕೆಲಸ ಮತ್ತು ಬುಕ್ಕಿಂಗ್ ಪ್ರವೇಶಕ್ಕಾಗಿ", "Hero ड्यूटी और बुकिंग एक्सेस के लिए", "Hero பணிக்கும் முன்பதிவு அணுகலுக்கும்", "Hero డ్యూటీ, బుకింగ్ యాక్సెస్ కోసం"),
        "Custom amount (₹)" to listOf("ಕಸ್ಟಮ್ ಮೊತ್ತ (₹)", "अन्य राशि (₹)", "விருப்பத் தொகை (₹)", "కస్టమ్ మొత్తం (₹)"),
        "Enter a whole amount between ₹100 and ₹1,00,000." to listOf("₹100 ರಿಂದ ₹1,00,000 ವರೆಗೆ ಪೂರ್ಣ ಮೊತ್ತ ನಮೂದಿಸಿ.", "₹100 से ₹1,00,000 के बीच पूरी राशि दर्ज करें।", "₹100 முதல் ₹1,00,000 வரை முழு தொகையை உள்ளிடவும்.", "₹100 నుండి ₹1,00,000 మధ్య పూర్తి మొత్తాన్ని నమోదు చేయండి."),
        "Wallet payment is unavailable. Reopen the app and retry." to listOf("ವಾಲೆಟ್ ಪಾವತಿ ಲಭ್ಯವಿಲ್ಲ. ಆಪ್ ಮತ್ತೆ ತೆರೆದು ಪ್ರಯತ್ನಿಸಿ.", "वॉलेट भुगतान उपलब्ध नहीं है। ऐप फिर खोलकर प्रयास करें।", "வாலெட் கட்டணம் கிடைக்கவில்லை. செயலியை மீண்டும் திறந்து முயற்சிக்கவும்.", "వాలెట్ చెల్లింపు అందుబాటులో లేదు. యాప్‌ను మళ్లీ తెరిచి ప్రయత్నించండి."),
        "Could not start Cashfree checkout." to listOf("Cashfree ಪಾವತಿ ಪ್ರಾರಂಭಿಸಲಾಗಲಿಲ್ಲ.", "Cashfree चेकआउट शुरू नहीं हो सका।", "Cashfree கட்டணத்தைத் தொடங்க முடியவில்லை.", "Cashfree చెకౌట్ ప్రారంభించలేకపోయాం."),
        "New bookings are blocked. Recharge your wallet to continue." to listOf("ಹೊಸ ಬುಕ್ಕಿಂಗ್‌ಗಳು ತಡೆಹಿಡಿಯಲ್ಪಟ್ಟಿವೆ. ಮುಂದುವರಿಯಲು ವಾಲೆಟ್ ರೀಚಾರ್ಜ್ ಮಾಡಿ.", "नई बुकिंग रोक दी गई हैं। जारी रखने के लिए वॉलेट रिचार्ज करें।", "புதிய முன்பதிவுகள் தடுக்கப்பட்டுள்ளன. தொடர வாலெட்டை ரீசார்ஜ் செய்யவும்.", "కొత్త బుకింగ్‌లు నిలిపివేయబడ్డాయి. కొనసాగడానికి వాలెట్ రీఛార్జ్ చేయండి."),
        "Incentives, bonuses and company payments" to listOf("ಪ್ರೋತ್ಸಾಹಧನ, ಬೋನಸ್ ಮತ್ತು ಕಂಪನಿ ಪಾವತಿಗಳು", "प्रोत्साहन, बोनस और कंपनी भुगतान", "ஊக்கத்தொகை, போனஸ் மற்றும் நிறுவனப் பணப்பரிமாற்றங்கள்", "ప్రోత్సాహకాలు, బోనస్‌లు మరియు కంపెనీ చెల్లింపులు"),
        "Add your bank account and IFSC or UPI ID before withdrawal." to listOf("ಹಣ ಹಿಂಪಡೆಯುವ ಮೊದಲು ಬ್ಯಾಂಕ್ ಖಾತೆ ಮತ್ತು IFSC ಅಥವಾ UPI ID ಸೇರಿಸಿ.", "निकासी से पहले बैंक खाता और IFSC या UPI ID जोड़ें।", "பணம் எடுப்பதற்கு முன் வங்கிக் கணக்கு மற்றும் IFSC அல்லது UPI ID சேர்க்கவும்.", "విత్‌డ్రా చేయడానికి ముందు బ్యాంక్ ఖాతా, IFSC లేదా UPI ID జోడించండి."),
        "ADD BANK ACCOUNT / UPI" to listOf("ಬ್ಯಾಂಕ್ ಖಾತೆ / UPI ಸೇರಿಸಿ", "बैंक खाता / UPI जोड़ें", "வங்கிக் கணக்கு / UPI சேர்க்கவும்", "బ్యాంక్ ఖాతా / UPI జోడించండి"),
        "UPDATE BANK DETAILS" to listOf("ಬ್ಯಾಂಕ್ ವಿವರಗಳನ್ನು ನವೀಕರಿಸಿ", "बैंक विवरण अपडेट करें", "வங்கி விவரங்களைப் புதுப்பிக்கவும்", "బ్యాంక్ వివరాలను అప్‌డేట్ చేయండి"),
        "No deductions recorded." to listOf("ಯಾವುದೇ ಕಡಿತ ದಾಖಲಾಗಿಲ್ಲ.", "कोई कटौती दर्ज नहीं है।", "கழிவுகள் எதுவும் பதிவு செய்யப்படவில்லை.", "ఎలాంటి తగ్గింపులు నమోదు కాలేదు."),
        "No transactions yet." to listOf("ಇನ್ನೂ ಯಾವುದೇ ವ್ಯವಹಾರಗಳಿಲ್ಲ.", "अभी तक कोई लेन-देन नहीं है।", "இன்னும் பரிவர்த்தனைகள் இல்லை.", "ఇంకా లావాదేవీలు లేవు."),
        "Recharge via Cashfree" to listOf("Cashfree ಮೂಲಕ ರೀಚಾರ್ಜ್", "Cashfree से रिचार्ज", "Cashfree மூலம் ரீசார்ஜ்", "Cashfree ద్వారా రీఛార్జ్"),
        "Legacy wallet entries are retained in the account ledger." to listOf("ಹಳೆಯ ವಾಲೆಟ್ ದಾಖಲೆಗಳನ್ನು ಖಾತೆ ಲೆಡ್ಜರ್‌ನಲ್ಲಿ ಉಳಿಸಲಾಗಿದೆ.", "पुरानी वॉलेट प्रविष्टियां खाते के लेजर में रखी गई हैं।", "பழைய வாலெட் பதிவுகள் கணக்கு லெட்ஜரில் பாதுகாக்கப்படுகின்றன.", "పాత వాలెట్ ఎంట్రీలు ఖాతా లెడ్జర్‌లో భద్రపరచబడ్డాయి."),
        "Choose one active plan at a time." to listOf("ಒಂದು ಸಮಯದಲ್ಲಿ ಒಂದು ಸಕ್ರಿಯ ಯೋಜನೆಯನ್ನು ಆಯ್ಕೆಮಾಡಿ.", "एक समय में एक सक्रिय योजना चुनें।", "ஒரு நேரத்தில் ஒரு செயலில் உள்ள திட்டத்தைத் தேர்ந்தெடுக்கவும்.", "ఒకేసారి ఒక యాక్టివ్ ప్లాన్‌ను ఎంచుకోండి."),
        "DAILY SUBSCRIPTION" to listOf("ದೈನಂದಿನ ಚಂದಾದಾರಿಕೆ", "दैनिक सदस्यता", "தினசரி சந்தா", "రోజువారీ సబ్‌స్క్రిప్షన్"),
        "₹25 / day · Unlimited bookings and earnings. No per-ride fee." to listOf("₹25 / ದಿನ · ಅನಿಯಮಿತ ಬುಕ್ಕಿಂಗ್ ಮತ್ತು ಆದಾಯ. ಪ್ರತಿ ಪ್ರಯಾಣಕ್ಕೆ ಶುಲ್ಕವಿಲ್ಲ.", "₹25 / दिन · असीमित बुकिंग और कमाई। प्रति यात्रा शुल्क नहीं।", "₹25 / நாள் · வரம்பற்ற முன்பதிவுகள் மற்றும் வருமானம். ஒவ்வொரு பயணத்திற்கும் கட்டணம் இல்லை.", "₹25 / రోజు · అపరిమిత బుకింగ్‌లు, ఆదాయం. ప్రతి ట్రిప్‌కు ఫీజు లేదు."),
        "Auto-renew every 24 hours" to listOf("ಪ್ರತಿ 24 ಗಂಟೆಗೆ ಸ್ವಯಂ ನವೀಕರಣ", "हर 24 घंटे में स्वतः नवीनीकरण", "ஒவ்வொரு 24 மணிநேரத்திற்கும் தானியங்கி புதுப்பிப்பு", "ప్రతి 24 గంటలకు ఆటో-రిన్యూ"),
        "Please reopen the Hero app and try again." to listOf("Hero ಆಪ್ ಮತ್ತೆ ತೆರೆದು ಪ್ರಯತ್ನಿಸಿ.", "Hero ऐप फिर खोलकर प्रयास करें।", "Hero செயலியை மீண்டும் திறந்து முயற்சிக்கவும்.", "Hero యాప్‌ను మళ్లీ తెరిచి ప్రయత్నించండి."),
        "SUBSCRIBE · ₹25" to listOf("ಚಂದಾದಾರರಾಗಿ · ₹25", "सदस्यता लें · ₹25", "சந்தா செலுத்து · ₹25", "సబ్‌స్క్రైబ్ · ₹25"),
        "PER RIDE SUBSCRIPTION" to listOf("ಪ್ರತಿ ಪ್ರಯಾಣದ ಚಂದಾದಾರಿಕೆ", "प्रति यात्रा सदस्यता", "ஒவ்வொரு பயணத்திற்கான சந்தா", "ప్రతి ట్రిప్ సబ్‌స్క్రిప్షన్"),
        "₹10 per completed ride · Deducted from Recharge Wallet." to listOf("ಪ್ರತಿ ಪೂರ್ಣಗೊಂಡ ಪ್ರಯಾಣಕ್ಕೆ ₹10 · ರೀಚಾರ್ಜ್ ವಾಲೆಟ್‌ನಿಂದ ಕಡಿತ.", "हर पूरी यात्रा पर ₹10 · रिचार्ज वॉलेट से कटेगा।", "ஒவ்வொரு முடிந்த பயணத்திற்கும் ₹10 · ரீசார்ஜ் வாலெட்டிலிருந்து கழிக்கப்படும்.", "పూర్తయిన ప్రతి ట్రిప్‌కు ₹10 · రీఛార్జ్ వాలెట్ నుండి తగ్గించబడుతుంది."),
        "QUEUED · Starts after Daily ends" to listOf("ಸರದಿಯಲ್ಲಿ · ದೈನಂದಿನ ಯೋಜನೆ ಮುಗಿದ ಬಳಿಕ ಪ್ರಾರಂಭ", "कतार में · दैनिक योजना समाप्त होने के बाद शुरू", "வரிசையில் · தினசரி திட்டம் முடிந்ததும் தொடங்கும்", "క్యూలో ఉంది · డైలీ ప్లాన్ ముగిసిన తర్వాత ప్రారంభం"),
        "Not active" to listOf("ಸಕ್ರಿಯವಾಗಿಲ್ಲ", "सक्रिय नहीं", "செயலில் இல்லை", "యాక్టివ్‌లో లేదు"),
        "ACTIVATE · ₹10 / RIDE" to listOf("ಸಕ್ರಿಯಗೊಳಿಸಿ · ₹10 / ಪ್ರಯಾಣ", "सक्रिय करें · ₹10 / यात्रा", "செயல்படுத்து · ₹10 / பயணம்", "యాక్టివేట్ · ₹10 / ట్రిప్"),
        "Payout bank details" to listOf("ಪಾವತಿ ಬ್ಯಾಂಕ್ ವಿವರಗಳು", "भुगतान बैंक विवरण", "பணம் செலுத்தும் வங்கி விவரங்கள்", "పేఔట్ బ్యాంక్ వివరాలు"),
        "Account holder name" to listOf("ಖಾತೆದಾರರ ಹೆಸರು", "खाताधारक का नाम", "கணக்கு வைத்திருப்பவர் பெயர்", "ఖాతాదారుడి పేరు"),
        "Bank account number" to listOf("ಬ್ಯಾಂಕ್ ಖಾತೆ ಸಂಖ್ಯೆ", "बैंक खाता नंबर", "வங்கிக் கணக்கு எண்", "బ్యాంక్ ఖాతా నంబర్"),
        "UPI ID (optional)" to listOf("UPI ID (ಐಚ್ಛಿಕ)", "UPI ID (वैकल्पिक)", "UPI ID (விருப்பம்)", "UPI ID (ఐచ్ఛికం)"),
        "Bank details API will be enabled with Cashfree Payout setup." to listOf("Cashfree Payout ವ್ಯವಸ್ಥೆಯೊಂದಿಗೆ ಬ್ಯಾಂಕ್ ವಿವರಗಳ API ಸಕ್ರಿಯಗೊಳ್ಳುತ್ತದೆ.", "Cashfree Payout सेटअप के साथ बैंक विवरण API चालू होगा।", "Cashfree Payout அமைப்புடன் வங்கி விவர API இயக்கப்படும்.", "Cashfree Payout సెటప్‌తో బ్యాంక్ వివరాల API ప్రారంభమవుతుంది."),
        "Withdraw funds" to listOf("ಹಣ ಹಿಂಪಡೆಯಿರಿ", "पैसे निकालें", "பணத்தைப் பெறுங்கள்", "నిధులను విత్‌డ్రా చేయండి"),
        "Amount (₹)" to listOf("ಮೊತ್ತ (₹)", "राशि (₹)", "தொகை (₹)", "మొత్తం (₹)"),
        "Add bank details first." to listOf("ಮೊದಲು ಬ್ಯಾಂಕ್ ವಿವರಗಳನ್ನು ಸೇರಿಸಿ.", "पहले बैंक विवरण जोड़ें।", "முதலில் வங்கி விவரங்களைச் சேர்க்கவும்.", "ముందుగా బ్యాంక్ వివరాలను జోడించండి."),
        "Cashfree Payout will be available after Payout API credentials are configured." to listOf("Payout API credentials ಹೊಂದಿಸಿದ ನಂತರ Cashfree Payout ಲಭ್ಯವಾಗುತ್ತದೆ.", "Payout API क्रेडेंशियल कॉन्फ़िगर होने के बाद Cashfree Payout उपलब्ध होगा।", "Payout API சான்றுகள் அமைக்கப்பட்ட பிறகு Cashfree Payout கிடைக்கும்.", "Payout API క్రెడెన్షియల్స్ కాన్ఫిగర్ చేసిన తర్వాత Cashfree Payout అందుబాటులో ఉంటుంది."),
        "Confirm subscription" to listOf("ಚಂದಾದಾರಿಕೆಯನ್ನು ದೃಢೀಕರಿಸಿ", "सदस्यता की पुष्टि करें", "சந்தாவை உறுதிப்படுத்தவும்", "సబ్‌స్క్రిప్షన్‌ను నిర్ధారించండి"),
        "Subscription activation failed." to listOf("ಚಂದಾದಾರಿಕೆಯನ್ನು ಸಕ್ರಿಯಗೊಳಿಸಲಾಗಲಿಲ್ಲ.", "सदस्यता सक्रिय नहीं हो सकी।", "சந்தாவைச் செயல்படுத்த முடியவில்லை.", "సబ్‌స్క్రిప్షన్ యాక్టివేట్ కాలేదు."),
        "Allow QORZ Hero to ignore battery optimization so live booking connection, GPS updates and the floating bubble can continue when the screen is off. Android may still stop the app if you force-stop it from Settings." to listOf("ಸ್ಕ್ರೀನ್ ಆಫ್ ಆಗಿರುವಾಗಲೂ ಲೈವ್ ಬುಕ್ಕಿಂಗ್ ಸಂಪರ್ಕ, GPS ಅಪ್‌ಡೇಟ್‌ಗಳು ಮತ್ತು ಫ್ಲೋಟಿಂಗ್ ಬಬಲ್ ಮುಂದುವರಿಯಲು QORZ Heroಗೆ ಬ್ಯಾಟರಿ ಆಪ್ಟಿಮೈಸೇಶನ್ ವಿನಾಯಿತಿ ನೀಡಿ. Settings‌ನಿಂದ Force stop ಮಾಡಿದರೆ Android ಆಪ್ ನಿಲ್ಲಿಸಬಹುದು.", "QORZ Hero को बैटरी ऑप्टिमाइज़ेशन से छूट दें ताकि स्क्रीन बंद होने पर भी लाइव बुकिंग, GPS अपडेट और फ्लोटिंग बबल चलते रहें। Settings से Force stop करने पर Android ऐप रोक सकता है।", "திரை அணைந்திருந்தாலும் நேரடி முன்பதிவு, GPS புதுப்பிப்புகள் மற்றும் மிதக்கும் குமிழி தொடர QORZ Hero-க்கு பேட்டரி மேம்பாட்டு விலக்கு அளிக்கவும். Settings-இல் Force stop செய்தால் Android செயலியை நிறுத்தலாம்.", "స్క్రీన్ ఆఫ్‌లో ఉన్నప్పటికీ లైవ్ బుకింగ్, GPS అప్‌డేట్‌లు, ఫ్లోటింగ్ బబుల్ కొనసాగేందుకు QORZ Heroకి బ్యాటరీ ఆప్టిమైజేషన్ మినహాయింపు ఇవ్వండి. Settingsలో Force stop చేస్తే Android యాప్‌ను ఆపవచ్చు."),
        "ENABLE" to listOf("ಸಕ್ರಿಯಗೊಳಿಸಿ", "सक्षम करें", "இயக்கு", "ప్రారంభించండి"),
        "WITHDRAW" to listOf("ಹಿಂಪಡೆಯಿರಿ", "निकालें", "திரும்பப் பெறுக", "విత్‌డ్రా చేయండి"),
        "SUBSCRIPTION" to listOf("ಚಂದಾದಾರಿಕೆ", "सदस्यता", "சந்தா", "సబ్‌స్క్రిప్షన్"),
        "IFSC" to listOf("IFSC", "IFSC", "IFSC", "IFSC"),
        "SAVE" to listOf("ಉಳಿಸಿ", "सहेजें", "சேமி", "సేవ్ చేయండి"),
        "NAV" to listOf("ನ್ಯಾವ್", "नेविगेशन", "வழிசெலுத்தல்", "నావిగేషన్"),
        "MAP" to listOf("ನಕ್ಷೆ", "मैप", "வரைபடம்", "మ్యాప్"),
        "Use current location" to listOf("ಪ್ರಸ್ತುತ ಸ್ಥಳ ಬಳಸಿ", "वर्तमान लोकेशन का उपयोग करें", "தற்போதைய இருப்பிடத்தைப் பயன்படுத்தவும்", "ప్రస్తుత లొకేషన్‌ను ఉపయోగించండి"),
        "Available seats" to listOf("ಲಭ್ಯವಿರುವ ಸೀಟುಗಳು", "उपलब्ध सीटें", "கிடைக்கும் இருக்கைகள்", "అందుబాటులో ఉన్న సీట్లు"),
        "Driver seat excluded. Select only the seats you want customers to book." to listOf("ಚಾಲಕರ ಸೀಟು ಹೊರತುಪಡಿಸಲಾಗಿದೆ. ಗ್ರಾಹಕರು ಬುಕ್ ಮಾಡಬೇಕಾದ ಸೀಟುಗಳನ್ನು ಮಾತ್ರ ಆಯ್ಕೆಮಾಡಿ.", "ड्राइवर की सीट शामिल नहीं है। केवल वे सीटें चुनें जिन्हें ग्राहक बुक कर सकें।", "ஓட்டுநர் இருக்கை சேர்க்கப்படவில்லை. வாடிக்கையாளர்கள் முன்பதிவு செய்ய வேண்டிய இருக்கைகளை மட்டும் தேர்ந்தெடுக்கவும்.", "డ్రైవర్ సీటు మినహాయించబడింది. కస్టమర్లు బుక్ చేయాల్సిన సీట్లను మాత్రమే ఎంచుకోండి."),
        "PLANNED PICKUP STOPS" to listOf("ಯೋಜಿತ ಪಿಕಪ್ ನಿಲ್ದಾಣಗಳು", "नियोजित पिकअप स्टॉप", "திட்டமிட்ட பிக்கப் நிறுத்தங்கள்", "ప్రణాళిక చేసిన పికప్ స్టాప్‌లు"),
        "Enter stop location" to listOf("ನಿಲ್ದಾಣದ ಸ್ಥಳ ನಮೂದಿಸಿ", "स्टॉप लोकेशन दर्ज करें", "நிறுத்த இடத்தை உள்ளிடவும்", "స్టాప్ లొకేషన్ నమోదు చేయండి"),
        "Remove" to listOf("ತೆಗೆದುಹಾಕಿ", "हटाएं", "அகற்று", "తొలగించండి"),
        "DEPARTURE DATE & TIME" to listOf("ನಿರ್ಗಮನ ದಿನಾಂಕ ಮತ್ತು ಸಮಯ", "प्रस्थान तिथि और समय", "புறப்படும் தேதி மற்றும் நேரம்", "ప్రయాణ ప్రారంభ తేదీ & సమయం"),
        "AC PREFERENCE" to listOf("AC ಆಯ್ಕೆ", "AC प्राथमिकता", "AC விருப்பம்", "AC ప్రాధాన్యత"),
        "Fare / seat" to listOf("ಪ್ರತಿ ಸೀಟಿನ ದರ", "प्रति सीट किराया", "ஒரு இருக்கைக்கான கட்டணம்", "సీటుకు ఛార్జీ"),
        "Base rate uses Book a Cab per-km pricing divided by full vehicle capacity. Plus: maximum 5 × ₹10. Minus: unlimited ₹10 steps." to listOf("ಮೂಲ ದರವು Book a Cab ಪ್ರತಿ ಕಿ.ಮೀ ದರವನ್ನು ವಾಹನದ ಸಂಪೂರ್ಣ ಸಾಮರ್ಥ್ಯದಿಂದ ಭಾಗಿಸಿ ಲೆಕ್ಕಿಸಲಾಗುತ್ತದೆ. Plus: ಗರಿಷ್ಠ 5 × ₹10. Minus: ಮಿತಿಯಿಲ್ಲದ ₹10 ಹಂತಗಳು.", "आधार दर Book a Cab के प्रति-किमी किराए को वाहन की पूरी क्षमता से विभाजित करके तय होती है। Plus: अधिकतम 5 × ₹10। Minus: असीमित ₹10 चरण।", "அடிப்படை விலை Book a Cab கி.மீ. கட்டணத்தை முழு வாகன இருக்கை எண்ணால் வகுத்து கணக்கிடப்படுகிறது. Plus: அதிகபட்சம் 5 × ₹10. Minus: வரம்பற்ற ₹10 படிகள்.", "బేస్ రేట్ Book a Cab ప్రతి కి.మీ ధరను వాహనం పూర్తి సామర్థ్యంతో భాగించి లెక్కిస్తుంది. Plus: గరిష్టంగా 5 × ₹10. Minus: అపరిమిత ₹10 దశలు."),
        "MY ANNOUNCES" to listOf("ನನ್ನ ಪ್ರಕಟಣೆಗಳು", "मेरी घोषणाएं", "எனது அறிவிப்புகள்", "నా ప్రకటనలు"),
        "EDIT" to listOf("ತಿದ್ದು", "संपादित करें", "திருத்து", "సవరించండి"),
        "DELETE" to listOf("ಅಳಿಸಿ", "हटाएं", "நீக்கு", "తొలగించండి"),
        "KYC STATUS" to listOf("KYC ಸ್ಥಿತಿ", "KYC स्थिति", "KYC நிலை", "KYC స్థితి"),
        "Identity: " to listOf("ಗುರುತು: ", "पहचान: ", "அடையாளம்: ", "గుర్తింపు: "),
        "Vehicle documents: " to listOf("ವಾಹನ ದಾಖಲೆಗಳು: ", "वाहन दस्तावेज़: ", "வாகன ஆவணங்கள்: ", "వాహన పత్రాలు: "),
        "Admin approval: " to listOf("ನಿರ್ವಾಹಕರ ಅನುಮೋದನೆ: ", "एडमिन स्वीकृति: ", "நிர்வாக ஒப்புதல்: ", "అడ్మిన్ ఆమోదం: "),
        "First wallet recharge: " to listOf("ಮೊದಲ ವಾಲೆಟ್ ರೀಚಾರ್ಜ್: ", "पहला वॉलेट रिचार्ज: ", "முதல் வாலெட் ரீசார்ஜ்: ", "మొదటి వాలెట్ రీఛార్జ్: "),
        "₹350 first recharge completed. Use wallet balance for subscriptions and commission." to listOf("₹350 ಮೊದಲ ರೀಚಾರ್ಜ್ ಪೂರ್ಣಗೊಂಡಿದೆ. ಚಂದಾದಾರಿಕೆ ಮತ್ತು ಕಮಿಷನ್‌ಗಾಗಿ ವಾಲೆಟ್ ಬ್ಯಾಲೆನ್ಸ್ ಬಳಸಿ.", "₹350 का पहला रिचार्ज पूरा हुआ। सदस्यता और कमीशन के लिए वॉलेट बैलेंस का उपयोग करें।", "₹350 முதல் ரீசார்ஜ் முடிந்தது. சந்தா மற்றும் கமிஷனுக்கு வாலெட் இருப்பைப் பயன்படுத்தவும்.", "₹350 మొదటి రీఛార్జ్ పూర్తయింది. సబ్‌స్క్రిప్షన్, కమిషన్ కోసం వాలెట్ బ్యాలెన్స్ ఉపయోగించండి."),
        "First recharge ₹350 is required before Online duty. The full amount is credited immediately to your wallet and can be used for subscriptions and commission." to listOf("ಆನ್‌ಲೈನ್ ಡ್ಯೂಟಿಗೆ ಮೊದಲು ₹350 ಮೊದಲ ರೀಚಾರ್ಜ್ ಅಗತ್ಯ. ಸಂಪೂರ್ಣ ಮೊತ್ತ ತಕ್ಷಣವೇ ನಿಮ್ಮ ವಾಲೆಟ್‌ಗೆ ಜಮೆಯಾಗುತ್ತದೆ; ಚಂದಾದಾರಿಕೆ ಮತ್ತು ಕಮಿಷನ್‌ಗೆ ಬಳಸಬಹುದು.", "ऑनलाइन ड्यूटी से पहले ₹350 का पहला रिचार्ज आवश्यक है। पूरी राशि तुरंत आपके वॉलेट में जमा होगी और सदस्यता व कमीशन के लिए उपयोग की जा सकती है।", "ஆன்லைன் பணிக்கு முன் ₹350 முதல் ரீசார்ஜ் அவசியம். முழுத் தொகையும் உடனடியாக உங்கள் வாலெட்டில் சேர்க்கப்படும்; சந்தா மற்றும் கமிஷனுக்கு பயன்படுத்தலாம்.", "ఆన్‌లైన్ డ్యూటీకి ముందు ₹350 మొదటి రీఛార్జ్ అవసరం. పూర్తి మొత్తం వెంటనే మీ వాలెట్‌లో జమ అవుతుంది; సబ్‌స్క్రిప్షన్, కమిషన్‌కు ఉపయోగించవచ్చు."),
        "Upload only masked Aadhaar. The first eight digits must be hidden; do not upload an unmasked Aadhaar image." to listOf("ಮರೆಮಾಡಿದ Aadhaar ಮಾತ್ರ ಅಪ್‌ಲೋಡ್ ಮಾಡಿ. ಮೊದಲ ಎಂಟು ಅಂಕೆಗಳು ಕಾಣಬಾರದು; ಮರೆಮಾಡದ Aadhaar ಚಿತ್ರ ಅಪ್‌ಲೋಡ್ ಮಾಡಬೇಡಿ.", "केवल मास्क किया हुआ Aadhaar अपलोड करें। पहले आठ अंक छिपे होने चाहिए; बिना मास्क की Aadhaar छवि अपलोड न करें।", "மறைக்கப்பட்ட Aadhaar-ஐ மட்டும் பதிவேற்றவும். முதல் எட்டு இலக்கங்கள் மறைக்கப்பட வேண்டும்; மறைக்காத Aadhaar படத்தை பதிவேற்ற வேண்டாம்.", "మాస్క్ చేసిన Aadhaar మాత్రమే అప్‌లోడ్ చేయండి. మొదటి ఎనిమిది అంకెలు దాచాలి; మాస్క్ చేయని Aadhaar చిత్రాన్ని అప్‌లోడ్ చేయవద్దు."),
        "BANK ACCOUNT DETAILS" to listOf("ಬ್ಯಾಂಕ್ ಖಾತೆ ವಿವರಗಳು", "बैंक खाता विवरण", "வங்கிக் கணக்கு விவரங்கள்", "బ్యాంక్ ఖాతా వివరాలు"),
        "Saved account ending •••• " to listOf("ಉಳಿಸಿದ ಖಾತೆ ಅಂತ್ಯ •••• ", "सेव किया गया खाता समाप्त •••• ", "சேமித்த கணக்கு முடிவு •••• ", "సేవ్ చేసిన ఖాతా చివరి అంకెలు •••• "),
        "IFSC code" to listOf("IFSC ಕೋಡ್", "IFSC कोड", "IFSC குறியீடு", "IFSC కోడ్"),
        "Spare Driver accounts do not require vehicle documents." to listOf("Spare Driver ಖಾತೆಗಳಿಗೆ ವಾಹನ ದಾಖಲೆಗಳ ಅಗತ್ಯವಿಲ್ಲ.", "Spare Driver खातों को वाहन दस्तावेज़ों की आवश्यकता नहीं है।", "Spare Driver கணக்குகளுக்கு வாகன ஆவணங்கள் தேவையில்லை.", "Spare Driver ఖాతాలకు వాహన పత్రాలు అవసరం లేదు."),
        "Phone number verified" to listOf("ಫೋನ್ ಸಂಖ್ಯೆ ಪರಿಶೀಲಿಸಲಾಗಿದೆ", "फोन नंबर सत्यापित", "தொலைபேசி எண் சரிபார்க்கப்பட்டது", "ఫోన్ నంబర్ ధృవీకరించబడింది"),
        "Choose your Hero type" to listOf("ನಿಮ್ಮ Hero ಪ್ರಕಾರ ಆಯ್ಕೆಮಾಡಿ", "अपना Hero प्रकार चुनें", "உங்கள் Hero வகையைத் தேர்ந்தெடுக்கவும்", "మీ Hero రకాన్ని ఎంచుకోండి"),
        "SMS OTP sent. Check your inbox." to listOf("SMS OTP ಕಳುಹಿಸಲಾಗಿದೆ. ನಿಮ್ಮ ಸಂದೇಶಗಳನ್ನು ಪರಿಶೀಲಿಸಿ.", "SMS OTP भेजा गया। अपना इनबॉक्स देखें।", "SMS OTP அனுப்பப்பட்டது. உங்கள் செய்திகளைப் பார்க்கவும்.", "SMS OTP పంపబడింది. మీ ఇನ್‌బాక్స్ చూడండి."),
        "Resend OTP" to listOf("OTP ಮತ್ತೆ ಕಳುಹಿಸಿ", "OTP फिर से भेजें", "OTP மீண்டும் அனுப்பு", "OTP మళ్లీ పంపండి"),
        "Resend available in" to listOf("ಮತ್ತೆ ಕಳುಹಿಸಲು", "दोबारा भेजने में", "மீண்டும் அனுப்ப", "మళ్లీ పంపడానికి"),
        "Enter the OTP" to listOf("OTP ನಮೂದಿಸಿ", "OTP दर्ज करें", "OTP உள்ளிடவும்", "OTP నమోదు చేయండి"),
        "Pin location on map" to listOf("ನಕ್ಷೆಯಲ್ಲಿ ಸ್ಥಳ ಪಿನ್ ಮಾಡಿ", "मैप पर लोकेशन पिन करें", "வரைபடத்தில் இடத்தைப் பின் செய்யவும்", "మ్యాప్‌లో లొకేషన్‌ను పిన్ చేయండి"),
        "Cashfree payout · " to listOf("Cashfree ಪಾವತಿ · ", "Cashfree भुगतान · ", "Cashfree பணப்பரிமாற்றம் · ", "Cashfree పేఔట్ · "),
        "Rewards could not be loaded" to listOf("ಬಹುಮಾನಗಳನ್ನು ಲೋಡ್ ಮಾಡಲು ಸಾಧ್ಯವಾಗಲಿಲ್ಲ", "रिवॉर्ड लोड नहीं हो सके", "வெகுமதிகளை ஏற்ற முடியவில்லை", "రివార్డులను లోడ్ చేయలేకపోయాం"),
        "Loading wallet and earnings" to listOf("ವಾಲೆಟ್ ಮತ್ತು ಆದಾಯವನ್ನು ಲೋಡ್ ಮಾಡಲಾಗುತ್ತಿದೆ", "वॉलेट और कमाई लोड हो रही है", "வாலெட் மற்றும் வருமானம் ஏற்றப்படுகிறது", "వాలెట్, ఆదాయం లోడ్ అవుతున్నాయి"),
        "Please wait while your wallet and payout information is retrieved." to listOf("ನಿಮ್ಮ ವಾಲೆಟ್ ಮತ್ತು ಪಾವತಿ ಮಾಹಿತಿಯನ್ನು ಪಡೆಯುವವರೆಗೆ ಕಾಯಿರಿ.", "आपकी वॉलेट और भुगतान जानकारी प्राप्त होने तक प्रतीक्षा करें।", "உங்கள் வாலெட் மற்றும் பணப்பரிமாற்ற விவரங்கள் பெறப்படும் வரை காத்திருக்கவும்.", "మీ వాలెట్, పేఔట్ సమాచారం పొందే వరకు వేచి ఉండండి."),
        "Wallet information could not be loaded" to listOf("ವಾಲೆಟ್ ಮಾಹಿತಿಯನ್ನು ಲೋಡ್ ಮಾಡಲು ಸಾಧ್ಯವಾಗಲಿಲ್ಲ", "वॉलेट जानकारी लोड नहीं हो सकी", "வாலெட் தகவலை ஏற்ற முடியவில்லை", "వాలెట్ సమాచారం లోడ్ కాలేదు"),
        "Loading rewards" to listOf("ಬಹುಮಾನಗಳನ್ನು ಲೋಡ್ ಮಾಡಲಾಗುತ್ತಿದೆ", "रिवॉर्ड लोड हो रहे हैं", "வெகுமதிகள் ஏற்றப்படுகின்றன", "రివార్డులు లోడ్ అవుతున్నాయి"),
        "Please wait while your reward milestones are retrieved." to listOf("ನಿಮ್ಮ ಬಹುಮಾನ ಮೈಲಿಗಲ್ಲುಗಳನ್ನು ಪಡೆಯುವವರೆಗೆ ಕಾಯಿರಿ.", "आपके रिवॉर्ड लक्ष्य प्राप्त होने तक प्रतीक्षा करें।", "உங்கள் வெகுமதி மைல்கற்கள் பெறப்படும் வரை காத்திருக்கவும்.", "మీ రివార్డ్ మైలురాళ్లు పొందే వరకు వేచి ఉండండి."),
        "WALLET HISTORY" to listOf("ವಾಲೆಟ್ ಇತಿಹಾಸ", "वॉलेट इतिहास", "வாலெட் வரலாறு", "వాలెట్ చరిత్ర"),
        "Bank details added · " to listOf("ಬ್ಯಾಂಕ್ ವಿವರಗಳನ್ನು ಸೇರಿಸಲಾಗಿದೆ · ", "बैंक विवरण जोड़े गए · ", "வங்கி விவரங்கள் சேர்க்கப்பட்டன · ", "బ్యాంక్ వివరాలు జోడించబడ్డాయి · "),
        "Ride ID: " to listOf("ಪ್ರಯಾಣ ID: ", "यात्रा ID: ", "பயண ID: ", "ట్రిప్ ID: "),
        "Available: " to listOf("ಲಭ್ಯ: ", "उपलब्ध: ", "கிடைக்கும்: ", "అందుబాటులో: "),
        "Announce Trip" to listOf("ಪ್ರಯಾಣ ಪ್ರಕಟಿಸಿ", "यात्रा की घोषणा करें", "பயணத்தை அறிவிக்கவும்", "ట్రిప్‌ను ప్రకటించండి"),
        "Edit Announcement" to listOf("ಪ್ರಕಟಣೆ ತಿದ್ದು", "घोषणा संपादित करें", "அறிவிப்பைத் திருத்தவும்", "ప్రకటనను సవరించండి"),
        "Travel date" to listOf("ಪ್ರಯಾಣದ ದಿನಾಂಕ", "यात्रा की तारीख", "பயண தேதி", "ప్రయాణ తేదీ"),
        "Departure" to listOf("ನಿರ್ಗಮನ", "प्रस्थान", "புறப்பாடு", "ప్రయాణ ప్రారంభం"),
        "Estimated arrival will be calculated from the selected route" to listOf("ಆಯ್ಕೆ ಮಾಡಿದ ಮಾರ್ಗದಿಂದ ಅಂದಾಜು ಆಗಮನ ಸಮಯ ಲೆಕ್ಕಿಸಲಾಗುತ್ತದೆ.", "चुने गए मार्ग के आधार पर अनुमानित आगमन समय निकाला जाएगा।", "தேர்ந்தெடுத்த பாதையின் அடிப்படையில் வருகை நேரம் கணக்கிடப்படும்.", "ఎంచుకున్న మార్గం ఆధారంగా అంచనా చేరుకునే సమయం లెక్కించబడుతుంది."),
        "Estimated arrival · " to listOf("ಅಂದಾಜು ಆಗಮನ · ", "अनुमानित आगमन · ", "மதிப்பிடப்பட்ட வருகை · ", "అంచనా చేరుకునే సమయం · "),
        "SEARCHING…" to listOf("ಹುಡುಕಲಾಗುತ್ತಿದೆ…", "खोज रहे हैं…", "தேடப்படுகிறது…", "వెతుకుతోంది…"),
        "MAX 4 STOPS" to listOf("ಗರಿಷ್ಠ 4 ನಿಲ್ದಾಣಗಳು", "अधिकतम 4 स्टॉप", "அதிகபட்சம் 4 நிறுத்தங்கள்", "గరిష్టంగా 4 స్టాప్‌లు"),
        "ADD STOP" to listOf("ನಿಲ್ದಾಣ ಸೇರಿಸಿ", "स्टॉप जोड़ें", "நிறுத்தத்தைச் சேர்க்கவும்", "స్టాప్ జోడించండి"),
        "Stop added." to listOf("ನಿಲ್ದಾಣ ಸೇರಿಸಲಾಗಿದೆ.", "स्टॉप जोड़ा गया।", "நிறுத்தம் சேர்க்கப்பட்டது.", "స్టాప్ జోడించబడింది."),
        "You can add up to four stops." to listOf("ನೀವು ಗರಿಷ್ಠ ನಾಲ್ಕು ನಿಲ್ದಾಣಗಳನ್ನು ಸೇರಿಸಬಹುದು.", "आप अधिकतम चार स्टॉप जोड़ सकते हैं।", "அதிகபட்சம் நான்கு நிறுத்தங்களைச் சேர்க்கலாம்.", "మీరు గరిష్టంగా నాలుగు స్టాప్‌లను జోడించవచ్చు."),
        "Choose a stop from the suggestions." to listOf("ಸಲಹೆಗಳಿಂದ ಒಂದು ನಿಲ್ದಾಣವನ್ನು ಆಯ್ಕೆಮಾಡಿ.", "सुझावों में से एक स्टॉप चुनें।", "பரிந்துரைகளிலிருந்து ஒரு நிறுத்தத்தைத் தேர்ந்தெடுக்கவும்.", "సూచనల నుండి ఒక స్టాప్‌ను ఎంచుకోండి."),
        "Confirm Announcement" to listOf("ಪ್ರಕಟಣೆಯನ್ನು ದೃಢೀಕರಿಸಿ", "घोषणा की पुष्टि करें", "அறிவிப்பை உறுதிப்படுத்தவும்", "ప్రకటనను నిర్ధారించండి"),
        "Review" to listOf("ಪರಿಶೀಲಿಸಿ", "समीक्षा करें", "மதிப்பாய்வு", "సమీక్షించండి"),
        "Confirm & Announce" to listOf("ದೃಢೀಕರಿಸಿ ಮತ್ತು ಪ್ರಕಟಿಸಿ", "पुष्टि करें और घोषणा करें", "உறுதிப்படுத்தி அறிவிக்கவும்", "నిర్ధారించి ప్రకటించండి"),
        "Save Changes" to listOf("ಬದಲಾವಣೆಗಳನ್ನು ಉಳಿಸಿ", "बदलाव सहेजें", "மாற்றங்களைச் சேமிக்கவும்", "మార్పులను సేవ్ చేయండి"),
        "Trip announced successfully." to listOf("ಪ್ರಯಾಣ ಯಶಸ್ವಿಯಾಗಿ ಪ್ರಕಟಿಸಲಾಗಿದೆ.", "यात्रा की घोषणा सफलतापूर्वक हुई।", "பயணம் வெற்றிகரமாக அறிவிக்கப்பட்டது.", "ట్రిప్ విజయవంతంగా ప్రకటించబడింది."),
        "Announcement updated." to listOf("ಪ್ರಕಟಣೆ ನವೀಕರಿಸಲಾಗಿದೆ.", "घोषणा अपडेट की गई।", "அறிவிப்பு புதுப்பிக்கப்பட்டது.", "ప్రకటన అప్‌డేట్ చేయబడింది."),
        "Could not prepare trip." to listOf("ಪ್ರಯಾಣವನ್ನು ಸಿದ್ಧಪಡಿಸಲು ಸಾಧ್ಯವಾಗಲಿಲ್ಲ.", "यात्रा तैयार नहीं हो सकी।", "பயணத்தைத் தயாரிக்க முடியவில்லை.", "ట్రిప్‌ను సిద్ధం చేయలేకపోయాం."),
        "No route option found. Check both locations." to listOf("ಯಾವುದೇ ಮಾರ್ಗ ಸಿಗಲಿಲ್ಲ. ಎರಡೂ ಸ್ಥಳಗಳನ್ನು ಪರಿಶೀಲಿಸಿ.", "कोई मार्ग विकल्प नहीं मिला। दोनों लोकेशन जांचें।", "பாதை கிடைக்கவில்லை. இரு இடங்களையும் சரிபார்க்கவும்.", "మార్గం దొరకలేదు. రెండు లొకేషన్‌లను తనిఖీ చేయండి."),
        "Finding route options…" to listOf("ಮಾರ್ಗ ಆಯ್ಕೆಗಳನ್ನು ಹುಡುಕಲಾಗುತ್ತಿದೆ…", "मार्ग विकल्प खोजे जा रहे हैं…", "பாதை விருப்பங்கள் தேடப்படுகின்றன…", "మార్గ ఎంపికలు వెతుకుతున్నాం…"),
        "Your registered vehicle is not eligible for Seat Sharing." to listOf("ನೋಂದಾಯಿತ ವಾಹನವು Seat Sharing‌ಗೆ ಅರ್ಹವಾಗಿಲ್ಲ.", "आपका पंजीकृत वाहन Seat Sharing के लिए पात्र नहीं है।", "பதிவு செய்யப்பட்ட வாகனம் Seat Sharing-க்கு தகுதியற்றது.", "మీ రిజిస్టర్ చేసిన వాహనం Seat Sharing‌కు అర్హం కాదు."),
        "Choose at least one seat to offer on QORZ." to listOf("QORZ‌ನಲ್ಲಿ ನೀಡಲು ಕನಿಷ್ಠ ಒಂದು ಸೀಟು ಆಯ್ಕೆಮಾಡಿ.", "QORZ पर देने के लिए कम से कम एक सीट चुनें।", "QORZ-இல் வழங்க குறைந்தது ஒரு இருக்கையைத் தேர்ந்தெடுக்கவும்.", "QORZలో అందించ కనీసం ఒక సీటును ఎంచుకోండి."),
        "Select and confirm your route on the map first." to listOf("ಮೊದಲು ನಕ್ಷೆಯಲ್ಲಿ ನಿಮ್ಮ ಮಾರ್ಗ ಆಯ್ಕೆಮಾಡಿ ಮತ್ತು ದೃಢೀಕರಿಸಿ.", "पहले मैप पर अपना मार्ग चुनें और पुष्टि करें।", "முதலில் வரைபடத்தில் உங்கள் பாதையைத் தேர்ந்தெடுத்து உறுதிப்படுத்தவும்.", "ముందుగా మ్యాప్‌లో మీ మార్గాన్ని ఎంచుకుని నిర్ధారించండి."),
        "Select valid departure and arrival times." to listOf("ಮಾನ್ಯ ನಿರ್ಗಮನ ಮತ್ತು ಆಗಮನ ಸಮಯಗಳನ್ನು ಆಯ್ಕೆಮಾಡಿ.", "मान्य प्रस्थान और आगमन समय चुनें।", "சரியான புறப்படும் மற்றும் வருகை நேரங்களைத் தேர்ந்தெடுக்கவும்.", "చెల్లుబాటు అయ్యే బయలుదేరే, చేరుకునే సమయాలను ఎంచుకోండి."),
        "Select a route to calculate the fare per seat." to listOf("ಪ್ರತಿ ಸೀಟಿನ ದರ ಲೆಕ್ಕಿಸಲು ಮಾರ್ಗ ಆಯ್ಕೆಮಾಡಿ.", "प्रति सीट किराया निकालने के लिए मार्ग चुनें।", "ஒரு இருக்கைக்கான கட்டணத்தைக் கணக்கிட பாதையைத் தேர்ந்தெடுக்கவும்.", "సీటుకు ఛార్జీ లెక్కించడానికి మార్గాన్ని ఎంచుకోండి."),
        "No drivable route found between these locations. Check the selected map locations." to listOf("ಈ ಸ್ಥಳಗಳ ನಡುವೆ ವಾಹನ ಮಾರ್ಗ ಸಿಗಲಿಲ್ಲ. ಆಯ್ಕೆ ಮಾಡಿದ ನಕ್ಷೆ ಸ್ಥಳಗಳನ್ನು ಪರಿಶೀಲಿಸಿ.", "इन लोकेशन के बीच ड्राइविंग मार्ग नहीं मिला। चुनी गई मैप लोकेशन जांचें।", "இந்த இடங்களுக்கு இடையில் வாகனப் பாதை கிடைக்கவில்லை. தேர்ந்தெடுத்த இடங்களைச் சரிபார்க்கவும்.", "ఈ లొకేషన్‌ల మధ్య డ్రైవింగ్ మార్గం దొరకలేదు. ఎంచుకున్న మ్యాప్ లొకేషన్‌లను తనిఖీ చేయండి."),
        "No drivable route found. Select a nearby map suggestion and try again." to listOf("ವಾಹನ ಮಾರ್ಗ ಸಿಗಲಿಲ್ಲ. ಹತ್ತಿರದ ನಕ್ಷೆ ಸಲಹೆ ಆಯ್ಕೆಮಾಡಿ ಮತ್ತೆ ಪ್ರಯತ್ನಿಸಿ.", "ड्राइविंग मार्ग नहीं मिला। पास का मैप सुझाव चुनकर फिर प्रयास करें।", "வாகனப் பாதை கிடைக்கவில்லை. அருகிலுள்ள வரைபடப் பரிந்துரையைத் தேர்ந்தெடுத்து மீண்டும் முயற்சிக்கவும்.", "డ్రైవింగ్ మార్గం దొరకలేదు. దగ్గరలోని మ్యాప్ సూచనను ఎంచుకుని మళ్లీ ప్రయత్నించండి."),
        "Route service returned no usable route geometry. Please try again." to listOf("ಮಾರ್ಗ ಸೇವೆಯಿಂದ ಬಳಸಬಹುದಾದ ಮಾರ್ಗದ ಮಾಹಿತಿ ಸಿಗಲಿಲ್ಲ. ಮತ್ತೆ ಪ್ರಯತ್ನಿಸಿ.", "मार्ग सेवा से उपयोगी मार्ग डेटा नहीं मिला। फिर प्रयास करें।", "பாதை சேவையில் பயன்படுத்தக்கூடிய பாதை விவரம் கிடைக்கவில்லை. மீண்டும் முயற்சிக்கவும்.", "మార్గ సేవ నుండి ఉపయోగించగల మార్గ వివరాలు రాలేదు. మళ్లీ ప్రయత్నించండి."),
        "Could not find route options." to listOf("ಮಾರ್ಗ ಆಯ್ಕೆಗಳನ್ನು ಹುಡುಕಲಾಗಲಿಲ್ಲ.", "मार्ग विकल्प नहीं मिले।", "பாதை விருப்பங்களைக் கண்டறிய முடியவில்லை.", "మార్గ ఎంపికలను కనుగొనలేకపోయాం."),
        "Could not get this pin location name." to listOf("ಈ ಪಿನ್ ಸ್ಥಳದ ಹೆಸರನ್ನು ಪಡೆಯಲಾಗಲಿಲ್ಲ.", "इस पिन लोकेशन का नाम नहीं मिल सका।", "இந்த பின் இடத்தின் பெயரைப் பெற முடியவில்லை.", "ఈ పిన్ లొకేషన్ పేరు పొందలేకపోయాం."),
        "₹ / seat" to listOf("₹ / ಸೀಟು", "₹ / सीट", "₹ / இருக்கை", "₹ / సీటు"),
        "CAMERA SELFIE" to listOf("ಕ್ಯಾಮೆರಾ ಸೆಲ್ಫಿ", "कैमरा सेल्फी", "கேமரா செல்ஃபி", "కెమెరా సెల్ఫీ"),
        "MASKED AADHAAR · FRONT" to listOf("ಮರೆಮಾಡಿದ Aadhaar · ಮುಂಭಾಗ", "मास्क किया Aadhaar · सामने", "மறைக்கப்பட்ட Aadhaar · முன்பக்கம்", "మాస్క్ చేసిన Aadhaar · ముందు"),
        "MASKED AADHAAR · BACK" to listOf("ಮರೆಮಾಡಿದ Aadhaar · ಹಿಂಭಾಗ", "मास्क किया Aadhaar · पीछे", "மறைக்கப்பட்ட Aadhaar · பின்பக்கம்", "మాస్క్ చేసిన Aadhaar · వెనుక"),
        "Selfie captured · " to listOf("ಸೆಲ್ಫಿ ಸೆರೆಹಿಡಿಯಲಾಗಿದೆ · ", "सेल्फी ली गई · ", "செல்ஃபி எடுக்கப்பட்டது · ", "సెల్ఫీ తీసుకున్నారు · "),
        "Preparing selfie…" to listOf("ಸೆಲ್ಫಿ ಸಿದ್ಧಪಡಿಸಲಾಗುತ್ತಿದೆ…", "सेल्फी तैयार की जा रही है…", "செல்ஃபி தயாராகிறது…", "సెల్ఫీ సిద్ధమవుతోంది…"),
        "Could not prepare selfie." to listOf("ಸೆಲ್ಫಿ ಸಿದ್ಧಪಡಿಸಲಾಗಲಿಲ್ಲ.", "सेल्फी तैयार नहीं हो सकी।", "செல்ஃபியைத் தயாரிக்க முடியவில்லை.", "సెల్ఫీని సిద్ధం చేయలేకపోయాం."),
        "Check that the text and document details are clear. Your selfie is captured directly from the camera. Identity verification will continue after all documents are submitted." to listOf("ಪಠ್ಯ ಮತ್ತು ದಾಖಲೆ ವಿವರಗಳು ಸ್ಪಷ್ಟವಾಗಿವೆಯೇ ಪರಿಶೀಲಿಸಿ. ನಿಮ್ಮ ಸೆಲ್ಫಿಯನ್ನು ನೇರವಾಗಿ ಕ್ಯಾಮೆರಾದಿಂದ ತೆಗೆದುಕೊಳ್ಳಲಾಗುತ್ತದೆ. ಎಲ್ಲಾ ದಾಖಲೆಗಳನ್ನು ಸಲ್ಲಿಸಿದ ನಂತರ ಗುರುತು ಪರಿಶೀಲನೆ ಮುಂದುವರಿಯುತ್ತದೆ.", "जांचें कि टेक्स्ट और दस्तावेज़ विवरण स्पष्ट हैं। आपकी सेल्फी सीधे कैमरे से ली जाती है। सभी दस्तावेज़ जमा होने के बाद पहचान सत्यापन आगे बढ़ेगा।", "உரை மற்றும் ஆவண விவரங்கள் தெளிவாக உள்ளனவா சரிபார்க்கவும். உங்கள் செல்ஃபி நேரடியாக கேமராவில் எடுக்கப்படுகிறது. அனைத்து ஆவணங்களும் சமர்ப்பிக்கப்பட்ட பிறகு அடையாளச் சரிபார்ப்பு தொடரும்.", "టెక్స్ట్, డాక్యుమెంట్ వివరాలు స్పష్టంగా ఉన్నాయో తనిఖీ చేయండి. మీ సెల్ఫీ నేరుగా కెమెరా ద్వారా తీసుకోబడుతుంది. అన్ని పత్రాలు సమర్పించిన తర్వాత గుర్తింపు ధృవీకరణ కొనసాగుతుంది."),
    )
    fun t(source: String): String {
        val normalized = source.trim()
        val index = when (language.value) { "ಕನ್ನಡ" -> 0; "हिन्दी" -> 1; "தமிழ்" -> 2; "తెలుగు" -> 3; else -> -1 }
        return if (index < 0) source else dictionary[source]?.getOrNull(index) ?: dictionary[normalized]?.getOrNull(index) ?: source
    }
}


private const val QORZ_API = "https://hero.qorz.in"
private const val QORZ_AUTH_API = "https://hero-staging.qorz.in"
private val QorzSoftBackground = androidx.compose.ui.graphics.Brush.verticalGradient(
    colors = listOf(Color(0xFFFFFDF2), Color(0xFFFFFAF6), Color(0xFFFFF3F2))
)
private val CanvasCream = Color(0xFFFFFAF7)
private val CardWhite = Color.White
private val Ink = Color(0xFF24282D)
private val Muted = Color(0xFF747B83)
private val Orange = Color(0xFFE76523)
private val Line = Color(0xFFE3E6E9)
private val QorzSuccess = Color(0xFF218838)
private val QorzDanger = Color(0xFFB23A32)
private val QorzPeach = Color(0xFFFFF0E6)

private fun qorzDisplayAmount(value: Double): String {
    if (!value.isFinite()) return "0"
    val rounded = kotlin.math.round(value * 100.0) / 100.0
    return if (kotlin.math.abs(rounded - kotlin.math.round(rounded)) < 0.000001) String.format(java.util.Locale.US, "%,.0f", rounded)
    else String.format(java.util.Locale.US, "%,.2f", rounded).trimEnd('0').trimEnd('.')
}

private fun qorzRoundedFare(value: Double): String = if (!value.isFinite()) "0" else kotlin.math.floor(value + 0.5).toLong().toString()

object QorzBookingEvents {
    val current = MutableStateFlow<JSONObject?>(null)
    val openTripBookingId = MutableStateFlow<String?>(null)
    val openChatBookingId = MutableStateFlow<String?>(null)
}
object QorzActivationEvents {
    val verifiedOrder = MutableStateFlow<String?>(null)
}

class MainActivity : ComponentActivity(), CFCheckoutResponseCallback {
    private val sessionRefreshMutex = Mutex()
    private val heroLiveConfigRepository by lazy { HeroLiveConfigRepository(applicationContext) }
    internal var heroLiveConfig by mutableStateOf(HeroLiveConfig())
        private set
    internal var walletRefreshVersion by mutableIntStateOf(0)
        private set

    private fun signalWalletDataChanged() {
        walletRefreshVersion += 1
    }

    fun refreshHeroLiveConfig() {
        lifecycleScope.launch {
            val config = withContext(Dispatchers.IO) {
                heroLiveConfigRepository.refresh("https://hero.qorz.in/api/hero/live-config")
            }
            heroLiveConfig = config
        }
    }

    override fun onResume() {
        super.onResume()
        refreshHeroLiveConfig()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try { CFPaymentGatewayService.getInstance().setCheckoutCallback(this) }
        catch (e: CFException) { Log.e("QORZ_CASHFREE", "Could not register checkout callback", e) }
        QorzI18n.language.value = getSharedPreferences("qorz_partner_preferences", MODE_PRIVATE).getString("language", "English") ?: "English"
        window.statusBarColor = android.graphics.Color.WHITE
        window.navigationBarColor = android.graphics.Color.WHITE
        window.decorView.systemUiVisibility =
            android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
            android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        intent.getStringExtra("qorz_booking_payload")?.let { raw ->
            try { QorzBookingEvents.current.value = JSONObject(raw) } catch (_: Exception) { }
        }
        intent.getStringExtra("qorz_open_trip_booking_id")?.let { QorzBookingEvents.openTripBookingId.value = it }
        handleChatNotificationIntent(intent)
        setContent { QorzHeroApp() }
        registerNativePushToken()
    }

    fun startCashfreeCheckout(orderId: String, paymentSessionId: String, environment: String) {
        try {
            val session = CFSessionBuilder()
                .setEnvironment(if (environment.equals("production", true)) CFSession.Environment.PRODUCTION else CFSession.Environment.SANDBOX)
                .setPaymentSessionID(paymentSessionId)
                .setOrderId(orderId)
                .build()
            val theme = CFWebCheckoutThemeBuilder()
                .setNavigationBarBackgroundColor("#F06A21")
                .setNavigationBarTextColor("#FFFFFF")
                .build()
            val checkout = CFWebCheckoutPaymentBuilder()
                .setSession(session)
                .setCFWebCheckoutUITheme(theme)
                .build()
            CFPaymentGatewayService.getInstance().doPayment(this, checkout)
        } catch (e: Exception) {
            Log.e("QORZ_CASHFREE", "Could not start Cashfree checkout", e)
            Toast.makeText(this, "Unable to open Cashfree checkout.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onPaymentVerify(orderID: String) {
        lifecycleScope.launch {
            try {
                val activation = orderID.startsWith("qorz_activation_")
                val endpoint = if (activation) "/api/partner/activation-deposit" else "/api/partner/cashfree/recharge"
                val result = authenticatedPost(endpoint, JSONObject().put("action", "verify").put("orderId", orderID))
                if (result.ok && result.body.optString("status") == "SUCCESS") {
                    signalWalletDataChanged()
                    if (activation) {
                        QorzActivationEvents.verifiedOrder.value = orderID
                        Toast.makeText(this@MainActivity, "₹350 first recharge successful. Wallet credited.", Toast.LENGTH_LONG).show()
                    } else {
                        Toast.makeText(this@MainActivity, "Recharge successful. Wallet updated.", Toast.LENGTH_LONG).show()
                    }
                } else if (result.ok && result.body.optString("status") == "PENDING") {
                    Toast.makeText(this@MainActivity, "Payment is processing. Check again shortly.", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(this@MainActivity, result.message.ifBlank { "Payment could not be confirmed." }, Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                Log.e("QORZ_CASHFREE", "Payment verification failed", e)
                Toast.makeText(this@MainActivity, "Payment verification pending. Refresh shortly.", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onPaymentFailure(cfErrorResponse: CFErrorResponse, orderID: String) {
        lifecycleScope.launch {
            try {
                val endpoint = if (orderID.startsWith("qorz_activation_")) "/api/partner/activation-deposit" else "/api/partner/cashfree/recharge"
                authenticatedPost(endpoint, JSONObject().put("action", "verify").put("orderId", orderID))
            } catch (_: Exception) { }
            Toast.makeText(this@MainActivity, cfErrorResponse.message.ifBlank { "Payment was not completed." }, Toast.LENGTH_LONG).show()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra("qorz_booking_payload")?.let { raw ->
            try { QorzBookingEvents.current.value = JSONObject(raw) } catch (_: Exception) { }
        }
        intent.getStringExtra("qorz_open_trip_booking_id")?.let { QorzBookingEvents.openTripBookingId.value = it }
        handleChatNotificationIntent(intent)
    }

    private fun handleChatNotificationIntent(intent: Intent) {
        val localBookingId = intent.getStringExtra("qorz_open_chat_booking_id")
        val fcmBookingId = intent.getStringExtra("booking_id")
        val messageType = intent.getStringExtra("type")
        val bookingId = localBookingId ?: if (messageType == "customer_chat_message") fcmBookingId else null
        if (!bookingId.isNullOrBlank()) QorzBookingEvents.openChatBookingId.value = bookingId
    }

    override fun onStart() {
        super.onStart()
        if (isPartnerOnline()) {
            startService(Intent(this, FloatingBubbleService::class.java).setAction(FloatingBubbleService.ACTION_APP_FOREGROUND))
        }
    }

    override fun onStop() {
        if (isPartnerOnline()) {
            startForegroundService(Intent(this, FloatingBubbleService::class.java).setAction(FloatingBubbleService.ACTION_APP_BACKGROUND))
        }
        super.onStop()
    }

    fun isPartnerOnline(): Boolean = getSharedPreferences("qorz_partner_state", MODE_PRIVATE).getBoolean("partner_online", false)

    fun setPartnerOnline(online: Boolean) {
        getSharedPreferences("qorz_partner_state", MODE_PRIVATE).edit().putBoolean("partner_online", online).apply()
        val intent = Intent(this, FloatingBubbleService::class.java)
        if (online) { intent.action = FloatingBubbleService.ACTION_ENABLE; startForegroundService(intent) }
        else { intent.action = FloatingBubbleService.ACTION_STOP; startService(intent) }
    }

    private fun securePrefs() = EncryptedSharedPreferences.create(
        this, "qorz_partner_secure_session",
        MasterKey.Builder(this).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun savePartnerSession(accessToken: String, refreshToken: String, userId: String): Boolean {
        return try {
            securePrefs().edit().putString("access_token", accessToken)
                .putString("refresh_token", refreshToken).putString("user_id", userId).commit().also { saved ->
                    if (saved) registerNativePushToken()
                }
        } catch (error: Exception) {
            Log.e("QORZ_AUTH", "Could not persist encrypted Hero session", error)
            false
        }
    }

    fun partnerAccessToken(): String = try {
        securePrefs().getString("access_token", "").orEmpty()
    } catch (error: Exception) {
        Log.e("QORZ_AUTH", "Could not read encrypted Hero session", error)
        ""
    }

    suspend fun refreshPartnerSession(): Boolean = sessionRefreshMutex.withLock {
        val prefs = securePrefs()
        val refresh = prefs.getString("refresh_token", "").orEmpty()
        if (refresh.isBlank()) {
            Log.e("QORZ_AUTH", "Session refresh unavailable: encrypted refresh token is missing")
            return@withLock false
        }
        val result = postQorz("/api/partner/native-session-refresh", JSONObject().put("refresh_token", refresh))
        if (!result.ok) {
            Log.e("QORZ_AUTH", "Session refresh rejected: " + result.message + "; HTTP response was unsuccessful")
            return@withLock false
        }
        val session = result.body.optJSONObject("session") ?: return@withLock false
        val access = session.optString("access_token")
        val nextRefresh = session.optString("refresh_token")
        val userId = session.optString("user_id")
        if (access.isBlank() || nextRefresh.isBlank() || userId.isBlank()) return@withLock false
        val saved = prefs.edit().putString("access_token", access).putString("refresh_token", nextRefresh).putString("user_id", userId).commit()
        if (!saved) {
            Log.e("QORZ_AUTH", "Refreshed Hero session could not be persisted")
            return@withLock false
        }
        Log.i("QORZ_AUTH", "Hero session refreshed and securely persisted")
        registerNativePushToken()
        true
    }

    suspend fun authenticatedGet(path: String): ApiResult {
        var result = getQorz(path, partnerAccessToken())
        if (result.message.contains("session expired", true) || result.message.contains("invalid jwt", true) || result.message.contains("token is expired", true)) {
            if (refreshPartnerSession()) result = getQorz(path, partnerAccessToken())
        }
        return result
    }

    suspend fun authenticatedPost(path: String, payload: JSONObject): ApiResult {
        var result = postQorz(path, payload, partnerAccessToken())
        if (result.message.contains("session expired", true) || result.message.contains("invalid jwt", true) || result.message.contains("token is expired", true)) {
            if (refreshPartnerSession()) result = postQorz(path, payload, partnerAccessToken())
        }
        return result
    }

    fun lastKnownLocationForPresence(): Location? {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null
        return try {
            val manager = getSystemService(LOCATION_SERVICE) as LocationManager
            manager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: manager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
        } catch (_: Exception) { null }
    }

    suspend fun syncPartnerPresence(online: Boolean, latitude: Double? = null, longitude: Double? = null): ApiResult {
        val body = JSONObject().put("action", "presence").put("online", online)
        if (online && latitude != null && longitude != null) {
            body.put("latitude", latitude).put("longitude", longitude)
        }
        return authenticatedPost("/api/partner/native-push", body)
    }

    suspend fun nativeTripAction(bookingId: String, action: String, otp: String = "", location: Location? = null): ApiResult {
        val body = JSONObject().put("booking_id", bookingId).put("action", action)
        if (otp.isNotBlank()) body.put("otp", otp)
        if (location != null) body.put("latitude", location.latitude).put("longitude", location.longitude)
        return authenticatedPost("/api/partner/native-trip-action", body)
    }

    suspend fun updateHeroProfile(fullName: String): ApiResult =
        authenticatedPost("/api/partner/native-profile", JSONObject().put("full_name", fullName))

    private fun registerNativePushToken() {
        try {
            val access = partnerAccessToken()
            if (access.isBlank()) return
            FirebaseMessaging.getInstance().token.addOnSuccessListener { fcmToken ->
                if (fcmToken.isBlank()) return@addOnSuccessListener
                lifecycleScope.launch {
                    try {
                        postQorz("/api/partner/native-push", JSONObject().put("action", "register").put("fcm_token", fcmToken), access)
                    } catch (e: Exception) {
                        Log.e("QORZ-FCM", "Could not register Hero push token", e)
                    }
                }
            }.addOnFailureListener { Log.e("QORZ-FCM", "Could not obtain Firebase token", it) }
        } catch (error: Exception) {
            Log.e("QORZ-FCM", "Firebase push setup failed without blocking app startup", error)
        }
    }

    fun clearPartnerSession() { try { securePrefs().edit().clear().commit() } catch (error: Exception) { Log.e("QORZ_AUTH", "Could not clear encrypted Hero session", error) } }

    fun logoutPartner(onComplete: () -> Unit) {
        val wasOnline = isPartnerOnline()
        val tokenForOfflineSync = partnerAccessToken()
        // Close the local account state, foreground service, bubble and socket now.
        // Use the captured token for a best-effort server Offline update after logout;
        // the UI does not wait for network availability before returning to Login.
        setPartnerOnline(false)
        clearPartnerSession()
        onComplete()
        if (wasOnline && tokenForOfflineSync.isNotBlank()) {
            lifecycleScope.launch {
                try {
                    val result = postQorz(
                        "/api/partner/native-push",
                        JSONObject().put("action", "presence").put("online", false),
                        tokenForOfflineSync
                    )
                    if (!result.ok) Log.w("QORZ_AUTH", "Hero logout presence sync failed: ${result.message}")
                } catch (error: Exception) {
                    Log.w("QORZ_AUTH", "Hero logout presence sync failed; local session is already closed", error)
                }
            }
        }
    }
}

data class ApiResult(val ok: Boolean, val body: JSONObject, val message: String)

// Reuse the connection pool across dashboard, wallet, map and authentication calls.
private val qorzHttpClient = okhttp3.OkHttpClient.Builder()
    .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
    .readTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
    .followRedirects(true)
    .followSslRedirects(true)
    .build()
private val qorzAuthHttpClient = qorzHttpClient.newBuilder()
    .connectTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
    .readTimeout(90, java.util.concurrent.TimeUnit.SECONDS)
    .callTimeout(100, java.util.concurrent.TimeUnit.SECONDS)
    .build()

private suspend fun getQorz(path: String, accessToken: String): ApiResult = withContext(Dispatchers.IO) {
    val request = okhttp3.Request.Builder()
        .url("$QORZ_API$path")
        .header("Accept", "application/json")
        .header("Authorization", "Bearer $accessToken")
        .header("Cache-Control", "no-store")
        .build()
    qorzHttpClient.newCall(request).execute().use { response ->
        val raw = response.body?.string().orEmpty()
        val json = try { JSONObject(raw) } catch (_: Exception) { JSONObject() }
        ApiResult(response.isSuccessful, json, json.optString("error").ifBlank { "Request failed (${response.code})." })
    }
}

private suspend fun postQorz(path: String, payload: JSONObject, accessToken: String? = null, baseUrl: String = QORZ_API): ApiResult = withContext(Dispatchers.IO) {
    val client = qorzHttpClient
    val requestBody = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
    val builder = okhttp3.Request.Builder()
        .url("$baseUrl$path")
        .post(requestBody)
        .header("Accept", "application/json")
        .header("Cache-Control", "no-store")
    if (!accessToken.isNullOrBlank()) builder.header("Authorization", "Bearer $accessToken")
    client.newCall(builder.build()).execute().use { response ->
        val raw = response.body?.string().orEmpty()
        val json = try { JSONObject(raw) } catch (_: Exception) { JSONObject() }
        ApiResult(response.isSuccessful, json, json.optString("error").ifBlank { "Request failed (${response.code})." })
    }
}


// Match the working Customer app's longer authentication request window.
private suspend fun postQorzAuth(path: String, payload: JSONObject, baseUrl: String = QORZ_AUTH_API): ApiResult = withContext(Dispatchers.IO) {
    val client = qorzAuthHttpClient
    val requestBody = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
    val request = okhttp3.Request.Builder()
        .url("$baseUrl$path")
        .post(requestBody)
        .header("Accept", "application/json")
        .header("Cache-Control", "no-store")
        .build()
    try {
        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            val json = try { JSONObject(raw) } catch (_: Exception) { JSONObject() }
            Log.i("QORZ_HERO_AUTH", "Auth POST $path -> HTTP ${response.code}; responseKeys=${json.keys().asSequence().toList()}")
            ApiResult(response.isSuccessful, json, json.optString("error").ifBlank { json.optString("message").ifBlank { "Request failed (${response.code})." } })
        }
    } catch (e: Exception) {
        Log.e("QORZ_HERO_AUTH", "Auth POST failed: $path", e)
        throw e
    }
}

@Composable
private fun QorzHeroApp() {
    val activity = LocalContext.current as MainActivity
    val prefs = remember { activity.getSharedPreferences("qorz_permissions", Context.MODE_PRIVATE) }
    val firstRunComplete = remember { prefs.getBoolean("setup_completed", false) }
    var permissionStage by remember { mutableStateOf(if (firstRunComplete) "done" else "location") }
    var permissionFlowComplete by remember { mutableStateOf(firstRunComplete) }
    val hasPartnerSession = remember { activity.partnerAccessToken().isNotBlank() }
    var showSplash by remember { mutableStateOf(hasPartnerSession) }
    var showDashboard by remember { mutableStateOf(hasPartnerSession) }

    val locationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (Build.VERSION.SDK_INT >= 33) {
            permissionStage = "notification_explanation"
        } else {
            prefs.edit().putBoolean("setup_completed", true).apply()
            permissionFlowComplete = true
            showSplash = true
            permissionStage = "done"
        }
    }
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        prefs.edit().putBoolean("setup_completed", true).apply()
        permissionFlowComplete = true
        showSplash = true
        permissionStage = "done"
    }

    LaunchedEffect(permissionStage) {
        when (permissionStage) {
            "location" -> locationLauncher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
            "notifications" -> {
                if (Build.VERSION.SDK_INT >= 33) {
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    prefs.edit().putBoolean("setup_completed", true).apply()
                    permissionFlowComplete = true
                    showSplash = true
                    permissionStage = "done"
                }
            }
        }
    }

    LaunchedEffect(showSplash, showDashboard) {
        // Keep the splash over an existing session until the first dashboard, wallet
        // and trip snapshots have completed. Fresh login/permission flow stays brief.
        if (showSplash && !showDashboard) {
            kotlinx.coroutines.delay(2200)
            showSplash = false
        }
    }

    MaterialTheme(typography = androidx.compose.material3.Typography(bodyLarge = androidx.compose.ui.text.TextStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif, fontSize = 15.sp, lineHeight = 22.sp), bodyMedium = androidx.compose.ui.text.TextStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif, fontSize = 14.sp, lineHeight = 20.sp), titleLarge = androidx.compose.ui.text.TextStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif, fontSize = 21.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold), labelLarge = androidx.compose.ui.text.TextStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif, fontSize = 14.sp, fontWeight = FontWeight.Bold)), shapes = androidx.compose.material3.Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(24.dp)), colorScheme = lightColorScheme(
        primary = Orange, onPrimary = Color.White,
        background = Color.White, surface = CardWhite, onSurface = Ink
    )) {
        Box(Modifier.fillMaxSize().background(QorzSoftBackground)) {
            when {
                !permissionFlowComplete -> if (permissionStage == "notification_explanation" || permissionStage == "notifications") {
                    Column(
                        Modifier.fillMaxSize().background(QorzSoftBackground).padding(horizontal = 26.dp, vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(26.dp),
                            color = Color.White,
                            border = androidx.compose.foundation.BorderStroke(1.dp, HeroDesign.Line),
                            shadowElevation = 2.dp
                        ) {
                            Column(
                                Modifier.fillMaxWidth().padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Text("🔔", fontSize = 44.sp)
                                Text(
                                    QorzI18n.t("Stay informed about new bookings"),
                                    color = HeroDesign.Ink,
                                    fontSize = 21.sp,
                                    lineHeight = 27.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    QorzI18n.t("Allow notifications so you can receive booking alerts, trip updates and important account messages."),
                                    color = HeroDesign.Muted,
                                    fontSize = 14.sp,
                                    lineHeight = 21.sp,
                                    textAlign = TextAlign.Center
                                )
                                Button(
                                    onClick = { permissionStage = "notifications" },
                                    modifier = Modifier.fillMaxWidth().height(52.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = HeroDesign.Orange),
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Text(QorzI18n.t("ALLOW NOTIFICATIONS"), fontWeight = FontWeight.Bold)
                                }
                                TextButton(
                                    onClick = {
                                        prefs.edit().putBoolean("setup_completed", true).apply()
                                        permissionFlowComplete = true
                                        showSplash = true
                                        permissionStage = "done"
                                    },
                                    modifier = Modifier.fillMaxWidth().height(46.dp)
                                ) {
                                    Text(QorzI18n.t("NOT NOW"), color = HeroDesign.Ink, fontWeight = FontWeight.Bold)
                                }
                                Text(
                                    QorzI18n.t("Notifications are optional. You can enable them later in Android Settings."),
                                    color = HeroDesign.Muted,
                                    fontSize = 11.sp,
                                    lineHeight = 16.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                } else Box(Modifier.fillMaxSize().background(QorzSoftBackground))
                showDashboard -> Box(Modifier.fillMaxSize()) {
                    // Keep the authenticated dashboard and MapLibre view mounted beneath the splash.
                    // This prevents a second initialization when the splash overlay disappears.
                    PartnerDashboardScreen(
                        onLogout = { activity.logoutPartner { showDashboard = false } },
                        onStartupReady = { showSplash = false }
                    )
                    if (showSplash) SplashScreen()
                }
                showSplash -> SplashScreen()
                else -> PartnerLoginScreen(onLoginSuccess = { showSplash = true; showDashboard = true })
            }
        }
    }
}

private fun Modifier.physicalButtonFeedback(): Modifier = composed {
    val haptic = LocalHapticFeedback.current
    var pressed by remember { mutableStateOf(false) }
    val scale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = tween(90),
        label = "buttonPressScale"
    )
    pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            pressed = true
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            do { val event = awaitPointerEvent() } while (event.changes.any { it.pressed })
            pressed = false
        }
    }.graphicsLayer { scaleX = scale; scaleY = scale }
}

@Composable
private fun BrandLogo(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.qorz_main_logo_vertical_new),
        contentDescription = "QORZ",
        modifier = modifier,
        contentScale = androidx.compose.ui.layout.ContentScale.Fit
    )
}

@Composable
private fun SplashScreen() {
    val logoScale = remember { androidx.compose.animation.core.Animatable(0.72f) }
    LaunchedEffect(Unit) { logoScale.animateTo(1f, animationSpec = tween(560)) }
    Box(
        modifier = Modifier.fillMaxSize().background(QorzSoftBackground).statusBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            BrandLogo(Modifier.width(190.dp).scale(logoScale.value))

        }
        Column(
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 42.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(23.dp),
                color = Orange,
                strokeWidth = 2.2.dp
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "GETTING THINGS READY",
                color = Muted,
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.4.sp
            )
        }
    }
}

private enum class PartnerTab(val label: String) { HOME("Home"), EARNINGS("Earnings"), REWARDS("Rewards"), AVAILABLE_BOOKINGS("Available Bookings"), TRIPS("My Trips"), ACCOUNT("Account") }

@Composable
private fun PartnerBellIcon() {
    Canvas(Modifier.size(22.dp)) {
        val bell = androidx.compose.ui.graphics.Path().apply {
            moveTo(size.width * 0.20f, size.height * 0.70f)
            lineTo(size.width * 0.28f, size.height * 0.59f)
            lineTo(size.width * 0.28f, size.height * 0.40f)
            quadraticTo(size.width * 0.28f, size.height * 0.17f, size.width * 0.50f, size.height * 0.15f)
            quadraticTo(size.width * 0.72f, size.height * 0.17f, size.width * 0.72f, size.height * 0.40f)
            lineTo(size.width * 0.72f, size.height * 0.59f)
            lineTo(size.width * 0.80f, size.height * 0.70f)
            close()
        }
        drawPath(bell, Color.White)
        drawLine(Color.White, Offset(size.width * 0.20f, size.height * 0.73f), Offset(size.width * 0.80f, size.height * 0.73f), strokeWidth = 2.dp.toPx())
        drawCircle(Color.White, radius = size.width * 0.07f, center = Offset(size.width * 0.50f, size.height * 0.84f))
    }
}

@Composable
private fun PartnerNotificationsContent(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().background(QorzSoftBackground).statusBarsPadding().padding(horizontal = 22.dp)) {
        Row(Modifier.fillMaxWidth().height(64.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(QorzI18n.t("Notifications"), Modifier.weight(1f), color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            TextButton(onClick = onBack, modifier = Modifier.height(44.dp).physicalButtonFeedback(), shape = RoundedCornerShape(22.dp)) { Text(QorzI18n.t("CLOSE"), color = Orange, fontWeight = FontWeight.Bold) }
        }
        HorizontalDivider(color = Line)
        Box(
            Modifier.fillMaxSize().padding(18.dp),
            contentAlignment = Alignment.Center
        ) {
            HeroFeedbackPanel(
                title = QorzI18n.t("No notifications yet"),
                message = QorzI18n.t("New booking and account updates will appear here.")
            )
        }
    }
}

@Composable
private fun PartnerDashboardScreen(onLogout: () -> Unit, onStartupReady: () -> Unit) {
    val activity = androidx.compose.ui.platform.LocalContext.current as MainActivity
    val scope = rememberCoroutineScope()
    val liveConfig = activity.heroLiveConfig
    LaunchedEffect(Unit) {
        // Load remote feature configuration once at startup; do not poll every screen.
        activity.refreshHeroLiveConfig()
    }
    var loading by remember { mutableStateOf(true) }
    var startupDashboardLoaded by remember { mutableStateOf(false) }
    var startupWalletLoaded by remember { mutableStateOf(false) }
    var startupTripsLoaded by remember { mutableStateOf(false) }
    var startupReadyReported by remember { mutableStateOf(false) }
    fun reportStartupReadyIfComplete() {
        if (!startupReadyReported && startupDashboardLoaded && startupWalletLoaded && startupTripsLoaded) {
            startupReadyReported = true
            onStartupReady()
        }
    }
    var message by remember { mutableStateOf("") }
    var partner by remember { mutableStateOf<JSONObject?>(null) }
    var activeBooking by remember { mutableStateOf<JSONObject?>(null) }
    var availableBookings by remember { mutableStateOf(JSONArray()) }
    suspend fun refreshAvailableDriverBookings() {
        try {
            val listResult = kotlinx.coroutines.withTimeout(8_000) {
                activity.authenticatedGet("/api/partner/available-driver-bookings")
            }
            if (listResult.ok) {
                availableBookings = listResult.body.optJSONArray("availableBookings") ?: JSONArray()
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            // Marketplace loading is secondary; never block dashboard or splash readiness.
        }
    }
    var tripOtp by remember { mutableStateOf("") }
    var tripActionBusy by remember { mutableStateOf(false) }
    var tripBill by remember { mutableStateOf<JSONObject?>(null) }
    var lastCompletedBooking by remember { mutableStateOf<JSONObject?>(null) }
    var pendingHeroRatingBooking by remember { mutableStateOf<JSONObject?>(null) }
    var heroRatingStars by remember { mutableIntStateOf(5) }
    var heroRatingComment by remember { mutableStateOf("") }
    var heroRatingBusy by remember { mutableStateOf(false) }
    var walletData by remember { mutableStateOf<JSONObject?>(null) }
    var walletLoading by remember { mutableStateOf(false) }
    var walletError by remember { mutableStateOf("") }
    var walletLastLoadedAt by remember { mutableLongStateOf(0L) }
    val walletRefreshMutex = remember { Mutex() }
    val tripsRefreshMutex = remember { Mutex() }
    val dashboardRefreshMutex = remember { Mutex() }
    var tripsData by remember { mutableStateOf<JSONObject?>(null) }
    var tripsLoading by remember { mutableStateOf(false) }
    var tripsError by remember { mutableStateOf("") }
    var tripsLastLoadedAt by remember { mutableLongStateOf(0L) }
    var selected by remember { mutableStateOf(PartnerTab.HOME) }
    var pendingAcceptedBookingId by remember {
        mutableStateOf(activity.getSharedPreferences("qorz_partner_trip_state", Context.MODE_PRIVATE).getString("active_booking_id", "").orEmpty())
    }
    LaunchedEffect(liveConfig.rewardsVisible, partner?.optString("partnerType")) {
        val spare = partner?.optString("partnerType").equals("spare_driver", true)
        if (spare && selected == PartnerTab.REWARDS) selected = PartnerTab.AVAILABLE_BOOKINGS
        if (!spare && selected == PartnerTab.AVAILABLE_BOOKINGS) selected = PartnerTab.HOME
        if (!spare && !liveConfig.rewardsVisible && selected == PartnerTab.REWARDS) selected = PartnerTab.HOME
    }
    var showNotifications by remember { mutableStateOf(false) }
    var showExitDialog by remember { mutableStateOf(false) }
    var showBatteryOptimizationDialog by remember { mutableStateOf(false) }
    var online by remember { mutableStateOf(activity.isPartnerOnline()) }
    LaunchedEffect(partner?.optString("partnerType"), online, selected) {
        if (partner?.optString("partnerType").equals("spare_driver", true) &&
            online && selected == PartnerTab.AVAILABLE_BOOKINGS) {
            // Refresh immediately on Home/Online entry, then keep the voluntary list current.
            refreshAvailableDriverBookings()
            while (true) {
                kotlinx.coroutines.delay(30_000)
                refreshAvailableDriverBookings()
            }
        }
    }
    val liveBooking by QorzBookingEvents.current.collectAsState()
    val openTripBookingId by QorzBookingEvents.openTripBookingId.collectAsState()
    val openChatBookingId by QorzBookingEvents.openChatBookingId.collectAsState()
    suspend fun activateNativePresence() {
        val location = activity.lastKnownLocationForPresence()
        if (location == null) {
            Toast.makeText(activity, QorzI18n.t("Turn on GPS and wait for your location before going online."), Toast.LENGTH_LONG).show()
            return
        }
        val result = activity.syncPartnerPresence(true, location.latitude, location.longitude)
        if (result.ok) {
            online = true
            activity.setPartnerOnline(true)
        } else Toast.makeText(activity, result.message, Toast.LENGTH_LONG).show()
    }
    fun requestBatteryOptimizationOrStart() {
        val power = activity.getSystemService(Context.POWER_SERVICE) as PowerManager
        val preferences = activity.getSharedPreferences("qorz_partner_preferences", Context.MODE_PRIVATE)
        val alreadyExplained = preferences.getBoolean("battery_optimization_prompted", false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
            !power.isIgnoringBatteryOptimizations(activity.packageName) && !alreadyExplained) {
            preferences.edit().putBoolean("battery_optimization_prompted", true).apply()
            showBatteryOptimizationDialog = true
        } else {
            // Do not repeat the same battery-optimization prompt every time Hero goes online.
            scope.launch { activateNativePresence() }
        }
    }
    val batteryOptimizationLauncher = androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        scope.launch { activateNativePresence() }
    }
    val backgroundLocationLauncher = androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) Toast.makeText(activity, QorzI18n.t("Allow QORZ Hero background location for automatic recovery and continuous live GPS."), Toast.LENGTH_LONG).show()
        requestBatteryOptimizationOrStart()
    }
    fun continueOnlineActivation() {
        val preferences = activity.getSharedPreferences("qorz_partner_preferences", Context.MODE_PRIVATE)
        val backgroundLocationGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            ContextCompat.checkSelfPermission(activity, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
        val alreadyAsked = preferences.getBoolean("background_location_prompted", false)
        if (!backgroundLocationGranted && !alreadyAsked) {
            preferences.edit().putBoolean("background_location_prompted", true).apply()
            backgroundLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        } else {
            // A denied optional background permission must not trigger another prompt on every Online tap.
            requestBatteryOptimizationOrStart()
        }
    }
    val overlayPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (android.provider.Settings.canDrawOverlays(activity)) {
            continueOnlineActivation()
        } else {
            Toast.makeText(activity, QorzI18n.t("Display over other apps permission is required for the floating booking bubble while Online."), Toast.LENGTH_LONG).show()
        }
    }
    fun beginOnlineActivation() {
        if (!android.provider.Settings.canDrawOverlays(activity)) {
            val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + activity.packageName))
            try {
                overlayPermissionLauncher.launch(intent)
            } catch (error: Exception) {
                Log.e("QORZ_BUBBLE", "Could not open overlay permission settings", error)
                Toast.makeText(activity, QorzI18n.t("Enable Display over other apps permission to use QORZ Hero Online."), Toast.LENGTH_LONG).show()
            }
            return
        }
        continueOnlineActivation()
    }
    BackHandler(enabled = true) {
        when {
            showNotifications -> showNotifications = false
            selected != PartnerTab.HOME -> selected = PartnerTab.HOME
            else -> showExitDialog = true
        }
    }
    // Completed-trip bill is rendered as a full-screen collection step below, not a popup.
    LaunchedEffect(pendingHeroRatingBooking?.optString("id")) {
        heroRatingStars = 5
        heroRatingComment = ""
        heroRatingBusy = false
    }
    if (pendingHeroRatingBooking != null) AlertDialog(
        onDismissRequest = { if (!heroRatingBusy) pendingHeroRatingBooking = null },
        title = { Text("Rate Customer", color = Ink, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("How was your customer experience?", color = Muted, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
                    (1..5).forEach { value ->
                        TextButton(onClick = { heroRatingStars = value }, enabled = !heroRatingBusy,
                            modifier = Modifier.size(42.dp), contentPadding = PaddingValues(0.dp)) {
                            Text(if (value <= heroRatingStars) "★" else "☆",
                                color = if (value <= heroRatingStars) Orange else Muted, fontSize = 27.sp)
                        }
                    }
                }
                Text("$heroRatingStars / 5", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                    color = Ink, fontWeight = FontWeight.Bold)
                OutlinedTextField(value = heroRatingComment, onValueChange = { heroRatingComment = it.take(500) },
                    enabled = !heroRatingBusy, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Comment (optional)") }, minLines = 2, maxLines = 3)
            }
        },
        confirmButton = {
            TextButton(enabled = !heroRatingBusy, onClick = {
                val bookingId = pendingHeroRatingBooking?.optString("id").orEmpty()
                if (bookingId.isBlank()) return@TextButton
                scope.launch {
                    heroRatingBusy = true
                    try {
                        val result = activity.authenticatedPost("/api/booking-rating",
                            JSONObject().put("bookingId", bookingId).put("rating", heroRatingStars).put("comment", heroRatingComment))
                        if (result.ok) {
                            pendingHeroRatingBooking = null
                            Toast.makeText(activity, "Thank you for rating the customer.", Toast.LENGTH_LONG).show()
                        } else {
                            Toast.makeText(activity, result.message, Toast.LENGTH_LONG).show()
                        }
                    } catch (e: Exception) {
                        Toast.makeText(activity, e.message ?: "Rating could not be submitted.", Toast.LENGTH_LONG).show()
                    } finally {
                        heroRatingBusy = false
                    }
                }
            }) {
                if (heroRatingBusy) CircularProgressIndicator(Modifier.size(16.dp), color = Orange, strokeWidth = 2.dp)
                else Text("SUBMIT RATING", color = Orange, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(enabled = !heroRatingBusy, onClick = { pendingHeroRatingBooking = null }) {
                Text("LATER", color = Muted)
            }
        },
        containerColor = Color.White
    )
    if (showBatteryOptimizationDialog) AlertDialog(
        onDismissRequest = { showBatteryOptimizationDialog = false },
        title = { Text(QorzI18n.t("Keep QORZ Hero active in background?")) },
        text = { Text(QorzI18n.t("Allow QORZ Hero to ignore battery optimization so live booking connection, GPS updates and the floating bubble can continue when the screen is off. Android may still stop the app if you force-stop it from Settings.")) },
        confirmButton = {
            TextButton(onClick = {
                showBatteryOptimizationDialog = false
                val request = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + activity.packageName))
                try { batteryOptimizationLauncher.launch(request) }
                catch (_: Exception) { scope.launch { activateNativePresence() } }
            }) { Text(QorzI18n.t("ENABLE"), color = Orange, fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(onClick = {
                showBatteryOptimizationDialog = false
                scope.launch { activateNativePresence() }
            }) { Text(QorzI18n.t("CONTINUE WITHOUT"), color = Ink) }
        },
        containerColor = Color.White
    )
    if (showExitDialog) AlertDialog(
        onDismissRequest = { showExitDialog = false },
        title = { Text(QorzI18n.t("Exit QORZ Hero?")) },
        text = { Text(QorzI18n.t("Do you want to close QORZ Hero?")) },
        confirmButton = { TextButton(onClick = { showExitDialog = false; activity.finish() }, modifier = Modifier.height(44.dp).physicalButtonFeedback(), shape = RoundedCornerShape(22.dp)) { Text(QorzI18n.t("EXIT"), color = Orange) } },
        dismissButton = { TextButton(onClick = { showExitDialog = false }, modifier = Modifier.height(44.dp).physicalButtonFeedback(), shape = RoundedCornerShape(22.dp)) { Text(QorzI18n.t("CANCEL"), color = Ink) } },
        containerColor = Color.White
    )
    suspend fun refreshWallet(force: Boolean = false) = walletRefreshMutex.withLock {
        if (!force && walletData != null) return@withLock
        // Keep cached balances visible while a refresh is in flight.
        walletLoading = walletData == null
        try {
            val result = kotlinx.coroutines.withTimeout(12_000) { activity.authenticatedGet("/api/partner/native-wallet") }
            if (result.ok) {
                walletData = result.body
                walletError = ""
                walletLastLoadedAt = System.currentTimeMillis()
            } else {
                // A failed refresh must never discard the last confirmed wallet snapshot.
                walletError = result.message
                if (result.message.contains("Session expired", true) || result.message.contains("sign-in required", true)) { walletError = ""; onLogout() }
            }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            walletError = "Request timed out. Please retry."
        } catch (e: kotlinx.coroutines.CancellationException) { throw e
        } catch (e: Exception) {
            walletError = e.message ?: "Could not refresh wallet."
        } finally {
            walletLoading = false
            startupWalletLoaded = true
            reportStartupReadyIfComplete()
        }
    }
    suspend fun refreshTrips(force: Boolean = false) = tripsRefreshMutex.withLock {
        if (!force && tripsData != null) return@withLock
        tripsLoading = tripsData == null
        try {
            val result = kotlinx.coroutines.withTimeout(12_000) { activity.authenticatedGet("/api/partner/native-trips") }
            if (result.ok) {
                tripsData = result.body
                tripsError = ""
                tripsLastLoadedAt = System.currentTimeMillis()
            } else {
                // Retain the previous trips snapshot on transient errors.
                tripsError = result.message
                if (result.message.contains("Session expired", true) || result.message.contains("sign-in required", true)) { tripsError = ""; onLogout() }
            }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            tripsError = "Request timed out. Please retry."
        } catch (e: kotlinx.coroutines.CancellationException) { throw e
        } catch (e: Exception) {
            tripsError = e.message ?: "Could not load completed trips."
        } finally {
            tripsLoading = false
            startupTripsLoaded = true
            reportStartupReadyIfComplete()
        }
    }
    var dashboardRefreshing by remember { mutableStateOf(false) }
    suspend fun refresh(showLoader: Boolean = true): Boolean = dashboardRefreshMutex.withLock {
        dashboardRefreshing = true
        if (showLoader) { loading = true; message = "" }
        var succeeded = false
        try {
            val result = kotlinx.coroutines.withTimeout(12_000) { activity.authenticatedGet("/api/partner/native-dashboard") }
            if (result.ok) {
                succeeded = true
                partner = result.body.optJSONObject("partner") ?: partner
                // The server response is authoritative for active-trip state.
                activeBooking = result.body.optJSONObject("activeBooking")
                if (!partner?.optString("partnerType").equals("spare_driver", true)) {
                    availableBookings = JSONArray()
                }
                if (partner == null) message = "Dashboard data was empty." else message = ""
            } else {
                message = result.message
                if (message.contains("Session expired", true) || message.contains("sign-in required", true)) onLogout()
            }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            message = "Dashboard timed out. Please retry."
        } catch (e: kotlinx.coroutines.CancellationException) { throw e
        } catch (e: Exception) {
            message = e.message ?: "Could not load dashboard."
        } finally {
            if (showLoader) {
                loading = false
                startupDashboardLoaded = true
                reportStartupReadyIfComplete()
            }
            dashboardRefreshing = false
        }
        succeeded
    }
    var acceptedBookingRecoveryJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    fun recoverAcceptedBooking(bookingId: String) {
        if (bookingId.isBlank()) return
        if (activeBooking?.optString("id") == bookingId) {
            pendingAcceptedBookingId = ""
            loading = false
            startupDashboardLoaded = true
            reportStartupReadyIfComplete()
            activity.getSharedPreferences("qorz_partner_trip_state", Context.MODE_PRIVATE).edit().remove("active_booking_id").apply()
            return
        }
        if (acceptedBookingRecoveryJob?.isActive == true && pendingAcceptedBookingId == bookingId) return
        acceptedBookingRecoveryJob?.cancel()
        pendingAcceptedBookingId = bookingId
        // The acceptance action has already succeeded. Never keep the whole dashboard
        // behind a spinner while refreshing the trip snapshot; show the screen immediately
        // and reconcile the exact booking quietly in the background.
        loading = false
        message = QorzI18n.t("Booking accepted. Loading trip details…")
        activity.getSharedPreferences("qorz_partner_trip_state", Context.MODE_PRIVATE)
            .edit().putString("active_booking_id", bookingId).apply()
        acceptedBookingRecoveryJob = scope.launch {
            try {
                // Background-only recovery: it must not block the Hero or show a full-screen
                // loader. Stop as soon as the accepted booking appears.
                for (attempt in 0 until 3) {
                    kotlinx.coroutines.withTimeoutOrNull(5_000) {
                        refresh(showLoader = false)
                    }
                    if (activeBooking?.optString("id") == bookingId) {
                        pendingAcceptedBookingId = ""
                        message = ""
                        activity.getSharedPreferences("qorz_partner_trip_state", Context.MODE_PRIVATE)
                            .edit().remove("active_booking_id").putString("active_booking_id", bookingId).apply()
                        break
                    }
                    if (attempt < 2) kotlinx.coroutines.delay(500)
                }
                startupDashboardLoaded = true
                reportStartupReadyIfComplete()
                if (pendingAcceptedBookingId == bookingId &&
                    activeBooking?.optString("id") != bookingId) {
                    // Keep the accepted ID for the next quiet retry/reconnect, but leave
                    // the dashboard usable with a non-blocking status message.
                    message = QorzI18n.t("Booking accepted. Trip details are still syncing.")
                }
            } finally {
                // Defensive invariant: background recovery never owns the page spinner.
                loading = false
            }
        }
    }
    LaunchedEffect(Unit) {
        // Warm independent account sections concurrently with the dashboard and map startup.
        scope.launch { refreshWallet() }
        scope.launch { refreshTrips() }
        if (pendingAcceptedBookingId.isNotBlank()) {
            recoverAcceptedBooking(pendingAcceptedBookingId)
        } else {
            refresh(showLoader = true)
        }
    }
    LaunchedEffect(liveBooking?.optString("booking_id"), liveBooking?.optString("status")) {
        if (liveBooking != null) refresh(showLoader = false)
    }
    LaunchedEffect(activity.walletRefreshVersion) {
        if (activity.walletRefreshVersion > 0) {
            refreshWallet(force = true)
            // Recharge changes the Home dashboard's wallet snapshot as well.
            refresh(showLoader = false)
        }
    }
    LaunchedEffect(activeBooking?.optString("id")) {
        val activeId = activeBooking?.optString("id").orEmpty()
        if (activeId.isNotBlank()) {
            selected = PartnerTab.HOME
            if (pendingAcceptedBookingId.isBlank() || pendingAcceptedBookingId == activeId) {
                loading = false
                pendingAcceptedBookingId = ""
                activity.getSharedPreferences("qorz_partner_trip_state", Context.MODE_PRIVATE).edit()
                    .putString("active_booking_id", activeId).apply()
            }
        }
    }
    LaunchedEffect(openTripBookingId) {
        val bookingId = openTripBookingId
        if (!bookingId.isNullOrBlank()) {
            selected = PartnerTab.HOME
            recoverAcceptedBooking(bookingId)
            QorzBookingEvents.openTripBookingId.value = null
        }
    }
    LaunchedEffect(openChatBookingId) {
        if (!openChatBookingId.isNullOrBlank()) {
            selected = PartnerTab.HOME
            refresh(showLoader = false)
        }
    }
    LaunchedEffect(activeBooking?.optString("id"), activeBooking?.optString("status")) {
        val trip = activeBooking ?: return@LaunchedEffect
        if (trip.optString("status") == "in_progress") {
            while (true) {
                val point = activity.lastKnownLocationForPresence()
                if (point != null) {
                    try { activity.nativeTripAction(trip.optString("id"), "location", location = point) }
                    catch (e: Exception) { Log.w("QORZ_TRIP", "GPS point upload failed", e) }
                }
                kotlinx.coroutines.delay(15_000)
            }
        }
    }
    suspend fun performTripAction(action: String) {
        val trip = activeBooking ?: return
        tripActionBusy = true
        try {
            val result = activity.nativeTripAction(trip.optString("id"), action, tripOtp)
            if (!result.ok) {
                if (action == "start" && (result.message.contains("OTP", ignoreCase = true) || result.message.contains("wrong", ignoreCase = true))) tripOtp = ""
                throw IllegalStateException(result.message)
            }
            if (action == "complete" || action == "cancel") {
                if (action == "complete") {
                    lastCompletedBooking = result.body.optJSONObject("booking") ?: activeBooking
                    tripBill = result.body.optJSONObject("bill")
                }
                activeBooking = null
                pendingAcceptedBookingId = ""
                activity.getSharedPreferences("qorz_partner_trip_state", Context.MODE_PRIVATE).edit().remove("active_booking_id").apply()
                // Keep the completed-trip bill responsive. Reconcile dashboard, trips and wallet
                // only after the Hero confirms fare collection, rather than racing three requests
                // against the completion response and bill-screen transition.
                if (action == "cancel") scope.launch { refresh(showLoader = false) }
            } else {
                tripOtp = ""
                // Apply the action response before starting a background dashboard refresh.
                activeBooking = result.body.optJSONObject("booking") ?: activeBooking
                if (action == "start") {
                    // Open external Google Maps only after the server accepts the OTP and starts the trip.
                    val startedTrip = activeBooking ?: trip
                    val startedDetails = startedTrip.optJSONObject("booking_details") ?: JSONObject()
                    val dropLat = startedDetails.optDouble("drop_lat", startedDetails.optDouble("dropoff_lat", Double.NaN))
                    val dropLng = startedDetails.optDouble("drop_lng", startedDetails.optDouble("dropoff_lng", Double.NaN))
                    if (dropLat.isFinite() && dropLng.isFinite()) {
                        val mapsUrl = "https://www.google.com/maps/dir/?api=1&destination=$dropLat%2C$dropLng&travelmode=two-wheeler&dir_action=navigate"
                        try {
                            val mapsIntent = Intent(Intent.ACTION_VIEW, Uri.parse(mapsUrl))
                                .setPackage("com.google.android.apps.maps")
                            activity.startActivity(mapsIntent)
                        } catch (_: android.content.ActivityNotFoundException) {
                            try {
                                activity.startActivity(Intent.createChooser(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(mapsUrl)),
                                    QorzI18n.t("Open Google Maps")
                                ))
                            } catch (e: Exception) {
                                Log.w("QORZ_TRIP_NAV", "Could not open Google Maps for drop navigation", e)
                                Toast.makeText(activity, "Google Maps is unavailable. Use the in-app map.", Toast.LENGTH_LONG).show()
                            }
                        }
                    } else {
                        Toast.makeText(activity, "Drop location coordinates are unavailable. Use the in-app map.", Toast.LENGTH_LONG).show()
                    }
                }
                scope.launch { refresh(showLoader = false) }
            }
            Toast.makeText(activity, when(action) { "arrived" -> "Pickup arrival recorded. Ask customer for OTP."; "start" -> "Trip started. Live GPS tracking is active."; "complete" -> "Trip completed and fare calculated."; "cancel" -> "Booking cancelled. You can go online for new bookings."; else -> "Trip updated." }, Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(activity, e.message ?: "Trip action failed.", Toast.LENGTH_LONG).show()
        } finally { tripActionBusy = false }
    }
    LaunchedEffect(selected) {
        when (selected) {
            PartnerTab.EARNINGS -> refreshWallet()
            PartnerTab.TRIPS, PartnerTab.REWARDS -> refreshTrips()
            else -> Unit
        }
    }
    val p = partner
    fun toggleOnline() {
        if (online) {
            // Offline is immediate in the UI and local service: remove the bubble and
            // close the live socket first, then synchronize the server presence.
            online = false
            availableBookings = JSONArray()
            activity.setPartnerOnline(false)
            scope.launch {
                val result = activity.syncPartnerPresence(false)
                if (!result.ok) {
                    Log.w("QORZ_BUBBLE", "Hero is locally Offline; server presence sync failed: ${result.message}")
                    Toast.makeText(activity, result.message, Toast.LENGTH_LONG).show()
                }
            }
        } else {
            // Online mode requires overlay access so the background-only floating bubble is guaranteed.
            beginOnlineActivation()
        }
    }

    Box(Modifier.fillMaxSize().background(QorzSoftBackground).statusBarsPadding().navigationBarsPadding()) {
        if (showNotifications) {
            PartnerNotificationsContent(onBack = { showNotifications = false })
        } else {
            Box(Modifier.fillMaxSize().background(QorzSoftBackground), contentAlignment = Alignment.BottomCenter) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().height(64.dp).background(QorzSoftBackground).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.qorz_main_logo_vertical_new), "QORZ", Modifier.width(84.dp), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
                    Spacer(Modifier.weight(1f))
                    Surface(onClick = { showNotifications = true }, shape = RoundedCornerShape(21.dp), color = Color.White, shadowElevation = 2.dp,
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE6E8EB)), modifier = Modifier.size(42.dp).physicalButtonFeedback()) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Notifications, "Notifications", tint = Color.Black, modifier = Modifier.size(20.dp))
                        }
                    }
                }
                HorizontalDivider(color = Color(0xFFF0F1F2))
                Box(Modifier.weight(1f).fillMaxWidth().padding(bottom = 82.dp).background(QorzSoftBackground)) {
                    AnimatedContent(
                        targetState = selected,
                        transitionSpec = {
                            (slideInHorizontally(animationSpec = tween(200)) { it / 8 } + fadeIn(tween(200))) togetherWith
                                (slideOutHorizontally(animationSpec = tween(200)) { -it / 8 } + fadeOut(tween(200)))
                        },
                        label = "partnerTabSlide"
                    ) { animatedTab ->
                    when {
                        (loading && p == null) || pendingAcceptedBookingId.isNotBlank() -> Box(
                            Modifier.fillMaxSize().padding(22.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                HeroFeedbackPanel(
                                    title = QorzI18n.t(if (pendingAcceptedBookingId.isNotBlank()) "Opening your accepted booking" else "Preparing your dashboard"),
                                    message = if (pendingAcceptedBookingId.isNotBlank()) message.ifBlank { QorzI18n.t("Connecting to the accepted trip. Please wait…") } else QorzI18n.t("Loading bookings, earnings and account status…"),
                                    loading = loading
                                )
                                if (!loading && pendingAcceptedBookingId.isNotBlank()) {
                                    TextButton(onClick = { recoverAcceptedBooking(pendingAcceptedBookingId) }) {
                                        Text(QorzI18n.t("RETRY"), color = Orange, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                        p == null -> Column(
                            Modifier.fillMaxSize().background(QorzSoftBackground).padding(22.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            HeroFeedbackPanel(
                                title = QorzI18n.t("Hero information could not be loaded."),
                                message = message.ifBlank { QorzI18n.t("Please reopen the Hero app and try again.") },
                                isError = true,
                                actionLabel = QorzI18n.t("RETRY"),
                                onAction = { scope.launch { refresh() } }
                            )
                            TextButton(
                                onClick = onLogout,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(44.dp).physicalButtonFeedback(),
                                shape = RoundedCornerShape(22.dp)
                            ) { Text(QorzI18n.t("LOG OUT"), color = Orange, fontWeight = FontWeight.Bold) }
                        }
                        else -> if (tripBill != null) {
                            TripBillCollectionScreen(
                                activity = activity,
                                bill = tripBill!!,
                                booking = lastCompletedBooking,
                                onCollected = {
                                    val completed = lastCompletedBooking
                                    tripBill = null
                                    lastCompletedBooking = null
                                    scope.launch {
                                        // Defer post-trip reconciliation until the collection screen has closed.
                                        kotlinx.coroutines.delay(300)
                                        runCatching { refresh(showLoader = false) }
                                            .onFailure { Log.w("QORZ_TRIP", "Dashboard refresh after fare collection failed", it) }
                                        runCatching { refreshTrips(force = true) }
                                            .onFailure { Log.w("QORZ_TRIP", "Trips refresh after fare collection failed", it) }
                                        runCatching { refreshWallet(force = true) }
                                            .onFailure { Log.w("QORZ_TRIP", "Wallet refresh after fare collection failed", it) }
                                        if (completed != null) {
                                            val shouldAskForRating = try {
                                                val ratingState = activity.authenticatedGet("/api/booking-rating?bookingId=${completed.optString("id")}")
                                                !ratingState.ok || ratingState.body.isNull("rating")
                                            } catch (error: Exception) {
                                                Log.w("QORZ_TRIP", "Rating state lookup after fare collection failed", error)
                                                true
                                            }
                                            if (shouldAskForRating) pendingHeroRatingBooking = completed
                                        }
                                    }
                                }
                            )
                        } else if (activeBooking != null) {
                            ActiveTripScreen(
                                booking = activeBooking!!,
                                otp = tripOtp,
                                onOtpChange = { value ->
                                    // Keep OTP entry explicit and avoid duplicate start calls on digit four.
                                    tripOtp = value
                                },
                                busy = tripActionBusy,
                                onAction = { action -> scope.launch { performTripAction(action) } }
                            )
                        } else when (animatedTab) {
                            PartnerTab.HOME -> PartnerHomeContent(
                                p, online, activity, ::toggleOnline, null, tripOtp, { tripOtp = it },
                                tripActionBusy, { action -> scope.launch { performTripAction(action) } },
                                availableBookings = availableBookings,
                                onAcceptBooking = { bookingId ->
                                    activity.sendBroadcast(Intent(activity, BookingActionReceiver::class.java).apply {
                                        action = BookingActionReceiver.ACTION_ACCEPT
                                        putExtra("booking_id", bookingId)
                                        putExtra("qorz_activity_opened", true)
                                    })
                                    recoverAcceptedBooking(bookingId)
                                },
                                onRefreshAvailableBookings = { scope.launch { refreshAvailableDriverBookings() } }
                            )
                            PartnerTab.EARNINGS -> PartnerEarningsWalletContent(walletData, walletLoading, walletError, { scope.launch { refreshWallet(force = true) } })
                            PartnerTab.REWARDS -> PartnerRewardsContent(tripsData?.optInt("completedTrips", 0) ?: 0, tripsLoading, tripsError, { scope.launch { refreshTrips(force = true) } })
                            PartnerTab.AVAILABLE_BOOKINGS -> AvailableDriverBookingsContent(availableBookings, online, { scope.launch { refreshAvailableDriverBookings() } }, { bookingId ->
                                activity.sendBroadcast(Intent(activity, BookingActionReceiver::class.java).apply {
                                    action = BookingActionReceiver.ACTION_ACCEPT
                                    putExtra("booking_id", bookingId)
                                    putExtra("qorz_activity_opened", true)
                                })
                                recoverAcceptedBooking(bookingId)
                            })
                            PartnerTab.TRIPS -> PartnerTripsContent(tripsData, tripsLoading, tripsError, { scope.launch { refreshTrips(force = true) } })
                            PartnerTab.ACCOUNT -> PartnerAccountContent(p, onLogout, { name -> activity.updateHeroProfile(name) }, { scope.launch { refresh(showLoader = false) } })
                        }
                    }
                    }
                    if (pendingAcceptedBookingId.isNotBlank() && !loading &&
                        activeBooking?.optString("id") != pendingAcceptedBookingId) {
                        Surface(
                            modifier = Modifier.align(Alignment.TopCenter)
                                .fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFFFFF4E5),
                            shadowElevation = 4.dp,
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFFD3A5))
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        QorzI18n.t("Booking accepted"),
                                        color = Color(0xFF5C3410),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                    Text(
                                        message.ifBlank { QorzI18n.t("Trip details are still syncing.") },
                                        color = Color(0xFF6B4B2D),
                                        fontSize = 11.sp
                                    )
                                }
                                TextButton(onClick = { recoverAcceptedBooking(pendingAcceptedBookingId) }) {
                                    Text(QorzI18n.t("RETRY"), color = Orange, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
                Box(
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 28.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        modifier = Modifier.fillMaxWidth().widthIn(max = 360.dp).height(62.dp),
                        shape = RoundedCornerShape(32.dp),
                        color = Color.White,
                        shadowElevation = 8.dp,
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE3E6E9))
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            PartnerTab.entries.filter { tab ->
                                if (partner?.optString("partnerType").equals("spare_driver", true)) tab != PartnerTab.REWARDS
                                else tab != PartnerTab.AVAILABLE_BOOKINGS && (tab != PartnerTab.REWARDS || liveConfig.rewardsVisible)
                            }.forEach { tab ->
                                val icon = when (tab) {
                                    PartnerTab.HOME -> Icons.Filled.Home
                                    PartnerTab.EARNINGS -> Icons.Filled.AccountBalanceWallet
                                    PartnerTab.REWARDS -> Icons.Filled.Star
                                    PartnerTab.AVAILABLE_BOOKINGS -> Icons.Filled.History
                                    PartnerTab.TRIPS -> Icons.Filled.History
                                    PartnerTab.ACCOUNT -> Icons.Filled.Person
                                }
                                Surface(
                                    onClick = { selected = tab },
                                    modifier = Modifier.weight(1f).fillMaxHeight().padding(horizontal = 2.dp, vertical = 5.dp).physicalButtonFeedback(),
                                    shape = RoundedCornerShape(24.dp),
                                    color = if (selected == tab) Color(0xFFFFF1E8) else Color.Transparent
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxSize().padding(vertical = 5.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        if (tab == PartnerTab.ACCOUNT) {
                                            val avatarInitials = p?.optString("name").orEmpty().trim().split(Regex("\\s+")).filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1).uppercase() }.ifBlank { "Q" }
                                            HeroProfileAvatar(p?.optString("profilePhotoUrl").orEmpty(), avatarInitials, Modifier.size(23.dp), if (selected == tab) Orange else Color(0xFF858B92))
                                        } else {
                                            Icon(imageVector = icon, contentDescription = tab.label, tint = if (selected == tab) Orange else Color(0xFF858B92), modifier = Modifier.size(21.dp))
                                        }
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = QorzI18n.t(tab.label),
                                            color = if (selected == tab) Orange else Color(0xFF858B92),
                                            fontSize = 9.sp,
                                            lineHeight = 11.sp,
                                            fontWeight = if (selected == tab) FontWeight.ExtraBold else FontWeight.SemiBold,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// Daily totals are grouped by Asia/Kolkata day; historical trip rows remain untouched.
// Build verification: latest wallet and earnings UI revision.
@Composable
private fun PartnerEarningsWalletContent(data: JSONObject?, loading: Boolean, error: String, onRefresh: () -> Unit) {
    val context = LocalContext.current
    val activity = context as? MainActivity
    val scope = rememberCoroutineScope()
    var rechargeBusy by remember { mutableStateOf(false) }
    var amount by remember { mutableStateOf("100") }
    var customAmount by remember { mutableStateOf("") }
    var selectedHistory by remember { mutableStateOf("recharge") }
    var showBankDialog by remember { mutableStateOf(false) }
    var showWithdrawDialog by remember { mutableStateOf(false) }
    var showSubscriptionDialog by remember { mutableStateOf(false) }
    var subscriptionBusy by remember { mutableStateOf(false) }
    var bankName by remember { mutableStateOf("") }
    var bankAccount by remember { mutableStateOf("") }
    var bankIfsc by remember { mutableStateOf("") }
    var bankUpi by remember { mutableStateOf("") }
    var withdrawAmount by remember { mutableStateOf("") }
    var subscriptionChoice by remember { mutableStateOf("daily") }
    val wallet = data?.optJSONObject("wallet")
    val rechargeBalance = wallet?.optDouble("balance", 0.0) ?: 0.0
    val withdrawableBalance = wallet?.optDouble("withdrawableBalance", 0.0) ?: 0.0
    val rechargeHistory = data?.optJSONArray("rechargeHistory") ?: org.json.JSONArray()
    val withdrawalHistory = data?.optJSONArray("withdrawalHistory") ?: org.json.JSONArray()
    val deductions = data?.optJSONArray("deductions") ?: org.json.JSONArray()
    val transactions = data?.optJSONArray("transactions") ?: org.json.JSONArray()
    val subscription = data?.optJSONObject("subscription")
    val subscriptionPlans = data?.optJSONArray("subscriptionPlans") ?: org.json.JSONArray()
    val activePlan = (0 until subscriptionPlans.length()).mapNotNull { subscriptionPlans.optJSONObject(it) }.firstOrNull { it.optString("status") == "active" }
    val queuedPlan = (0 until subscriptionPlans.length()).mapNotNull { subscriptionPlans.optJSONObject(it) }.firstOrNull { it.optString("status") == "queued" }
    val payoutAccount = data?.optJSONObject("payoutAccount")
    val dailyActive = activePlan?.optString("plan_type") == "daily" || (activePlan == null && subscription?.optString("status") == "active" && subscription.optString("plan_type") == "daily")
    val perRideActive = activePlan?.optString("plan_type") == "per_ride" || (activePlan == null && subscription?.optString("status") == "active" && subscription.optString("plan_type") == "per_ride")
    val dailyQueued = queuedPlan?.optString("plan_type") == "daily"
    val perRideQueued = queuedPlan?.optString("plan_type") == "per_ride"
    val dailyAutoRenew = dailyActive && activePlan?.optBoolean("auto_renew", false) == true
    fun money(value: Double) = "₹" + qorzDisplayAmount(value)
    Column(
        Modifier.fillMaxSize().background(QorzSoftBackground)
            .verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HeroSectionHeader(
                title = QorzI18n.t("Wallet & Earnings"),
                subtitle = QorzI18n.t("Manage wallet balance, payouts and history"),
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onRefresh, enabled = !loading, modifier = Modifier.height(44.dp).physicalButtonFeedback()) {
                if (loading) CircularProgressIndicator(Modifier.size(16.dp), color = Orange, strokeWidth = 2.dp)
                else Text(QorzI18n.t("REFRESH"), color = Orange, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
        if (data == null && loading) {
            HeroFeedbackPanel(
                title = QorzI18n.t("Loading wallet and earnings"),
                message = QorzI18n.t("Please wait while your wallet and payout information is retrieved."),
                loading = true
            )
            return@Column
        }
        if (data == null && error.isNotBlank()) {
            HeroFeedbackPanel(
                title = QorzI18n.t("Wallet information could not be loaded"),
                message = error,
                isError = true,
                actionLabel = QorzI18n.t("RETRY"),
                onAction = onRefresh
            )
            return@Column
        }
        if (error.isNotBlank()) {
            HeroFeedbackPanel(
                title = QorzI18n.t("Wallet information could not be loaded"),
                message = error,
                isError = true,
                actionLabel = QorzI18n.t("RETRY"),
                onAction = onRefresh
            )
        }
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color.White),
            border = androidx.compose.foundation.BorderStroke(1.dp, Line), elevation = CardDefaults.cardElevation(1.dp)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(QorzI18n.t("RECHARGE WALLET"), color = Orange, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                Text(QorzI18n.t("For Hero duty and booking access"), color = Muted, fontSize = 12.sp)
                Text(money(rechargeBalance), color = Ink, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold)
                HorizontalDivider(color = Line)
                Text(QorzI18n.t("RECHARGE AMOUNT"), color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    listOf("100", "200", "300", "500").forEach { value ->
                        Surface(onClick = { amount = value; customAmount = "" }, modifier = Modifier.weight(1f).height(40.dp).physicalButtonFeedback(),
                            shape = RoundedCornerShape(13.dp), color = if (amount == value && customAmount.isBlank()) Orange else Color.White,
                            border = androidx.compose.foundation.BorderStroke(1.dp, if (amount == value && customAmount.isBlank()) Orange else Line)) {
                            Box(contentAlignment = Alignment.Center) { Text("₹$value", color = if (amount == value && customAmount.isBlank()) Color.White else Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                        }
                    }
                }
                OutlinedTextField(value = customAmount, onValueChange = { customAmount = it.filter(Char::isDigit); amount = "" },
                    modifier = Modifier.fillMaxWidth(), label = { Text(QorzI18n.t("Custom amount (₹)")) }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                    shape = RoundedCornerShape(14.dp), colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(focusedBorderColor = Orange, focusedLabelColor = Orange))
                Button(onClick = {
                    val value = (customAmount.ifBlank { amount }).toDoubleOrNull() ?: 0.0
                    if (value < 100 || value > 100000 || value % 1.0 != 0.0) {
                        Toast.makeText(context, "Enter a whole amount between ₹100 and ₹1,00,000.", Toast.LENGTH_LONG).show()
                    } else if (activity == null || rechargeBusy) {
                        Toast.makeText(context, "Wallet payment is unavailable. Reopen the app and retry.", Toast.LENGTH_LONG).show()
                    } else {
                        scope.launch {
                            rechargeBusy = true
                            try {
                                val result = activity.authenticatedPost("/api/partner/cashfree/recharge",
                                    JSONObject().put("action", "create").put("amount", value))
                                if (!result.ok) throw IllegalStateException(result.message)
                                activity.startCashfreeCheckout(result.body.optString("orderId"),
                                    result.body.optString("paymentSessionId"), result.body.optString("environment"))
                            } catch (e: Exception) {
                                Toast.makeText(context, e.message ?: "Could not start Cashfree checkout.", Toast.LENGTH_LONG).show()
                            } finally { rechargeBusy = false }
                        }
                    }
                }, enabled = !rechargeBusy, modifier = Modifier.fillMaxWidth().height(50.dp).physicalButtonFeedback(),
                    shape = RoundedCornerShape(25.dp), colors = ButtonDefaults.buttonColors(containerColor = Orange)) {
                    Text(if (rechargeBusy) "OPENING CASHFREE…" else "RECHARGE WALLET", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                }
                if (rechargeBalance < -200) Text(QorzI18n.t("New bookings are blocked. Recharge your wallet to continue."), color = Color(0xFFB23A32), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color.White),
            border = androidx.compose.foundation.BorderStroke(1.dp, Line), elevation = CardDefaults.cardElevation(1.dp)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                Text(QorzI18n.t("WITHDRAWAL WALLET"), color = Color(0xFF218653), fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                Text(QorzI18n.t("Incentives, bonuses and company payments"), color = Muted, fontSize = 12.sp)
                Text(money(withdrawableBalance), color = Color(0xFF218653), fontSize = 32.sp, fontWeight = FontWeight.ExtraBold)
                if (payoutAccount != null) {
                    Text(QorzI18n.t("Bank details added · ") + payoutAccount.optString("beneficiary_name"), color = Color(0xFF218653), fontSize = 12.sp)
                } else Text(QorzI18n.t("Add your bank account and IFSC or UPI ID before withdrawal."), color = Muted, fontSize = 12.sp)
                OutlinedButton(onClick = { showBankDialog = true }, modifier = Modifier.fillMaxWidth().height(44.dp),
                    shape = RoundedCornerShape(22.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF218653))) {
                    Text(if (payoutAccount == null) "ADD BANK ACCOUNT / UPI" else "UPDATE BANK DETAILS", color = Color(0xFF218653), fontWeight = FontWeight.Bold)
                }
                OutlinedButton(onClick = { showWithdrawDialog = true }, enabled = withdrawableBalance > 0,
                    modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(24.dp),
                    border = androidx.compose.foundation.BorderStroke(1.5.dp, Color(0xFF218653))) {
                    Text(QorzI18n.t("WITHDRAW"), color = Color(0xFF218653), fontWeight = FontWeight.ExtraBold)
                }
            }
        }
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Color.White),
            border = androidx.compose.foundation.BorderStroke(1.dp, Line), elevation = CardDefaults.cardElevation(0.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(QorzI18n.t("WALLET HISTORY"), color = Ink, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("recharge" to "RECHARGE HISTORY", "deductions" to "DEDUCTIONS", "withdrawal" to "WITHDRAWALS").forEach { (key, label) ->
                        val active = selectedHistory == key
                        Surface(onClick = { selectedHistory = key }, modifier = Modifier.weight(1f).height(42.dp).physicalButtonFeedback(),
                            shape = RoundedCornerShape(12.dp), color = if (active) Orange else Color.White,
                            border = androidx.compose.foundation.BorderStroke(1.dp, if (active) Orange else Line)) {
                            Box(contentAlignment = Alignment.Center) { Text(label, color = if (active) Color.White else Ink, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center) }
                        }
                    }
                }
                val rows = when (selectedHistory) {
                    "recharge" -> rechargeHistory
                    "deductions" -> deductions
                    else -> withdrawalHistory
                }
                if (rows.length() == 0) {
                    Text(if (selectedHistory == "deductions") "No deductions recorded." else "No transactions yet.", color = Muted, fontSize = 12.sp)
                } else (0 until minOf(rows.length(), 50)).forEach { index ->
                    val tx = rows.optJSONObject(index) ?: JSONObject()
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        when (selectedHistory) {
                            "recharge" -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(QorzI18n.t("Recharge via Cashfree"), Modifier.weight(1f), color = Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    Text(money(tx.optDouble("amount")), color = Color(0xFF218653), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                                val rechargeTime = runCatching {
                                    Instant.parse(tx.optString("created_at")).atZone(ZoneId.of("Asia/Kolkata"))
                                        .format(DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a"))
                                }.getOrElse { tx.optString("created_at") }
                                Text(rechargeTime + " · " + tx.optString("status").uppercase() +
                                    " · Balance " + (if (tx.isNull("balance_after")) "—" else money(tx.optDouble("balance_after"))), color = Muted, fontSize = 10.sp)
                            }
                            "deductions" -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(tx.optString("reason").replace("_"," ").replaceFirstChar { it.uppercase() }, Modifier.weight(1f), color = Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    Text("−" + money(tx.optDouble("amount")), color = Color(0xFFB23A32), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                                val deductionTime = runCatching {
                                    Instant.parse(tx.optString("created_at")).atZone(ZoneId.of("Asia/Kolkata"))
                                        .format(DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a"))
                                }.getOrElse { tx.optString("created_at") }
                                Text(QorzI18n.t("Ride ID: ") + tx.optString("ride_id").ifBlank { "—" } + " · " + deductionTime +
                                    " · Balance " + money(tx.optDouble("balance_after")), color = Muted, fontSize = 10.sp)
                            }
                            else -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(QorzI18n.t("Cashfree payout · ") + tx.optString("status").uppercase(), Modifier.weight(1f), color = Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    Text(money(tx.optDouble("amount")), color = Color(0xFFB23A32), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                                val withdrawalTime = runCatching {
                                    Instant.parse(tx.optString("created_at")).atZone(ZoneId.of("Asia/Kolkata"))
                                        .format(DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a"))
                                }.getOrElse { tx.optString("created_at") }
                                Text(withdrawalTime + " · " + tx.optString("destination_masked"), color = Muted, fontSize = 10.sp)
                            }
                        }
                    }
                    if (index < minOf(rows.length(),50)-1) HorizontalDivider(color = Line)
                }
                if (transactions.length() > 0) Text(QorzI18n.t("Legacy wallet entries are retained in the account ledger."), color = Muted, fontSize = 10.sp)
            }
        }
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Color.White),
            border = androidx.compose.foundation.BorderStroke(1.dp, Line), elevation = CardDefaults.cardElevation(0.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(QorzI18n.t("SUBSCRIPTION"), color = Orange, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                Text(QorzI18n.t("Choose one active plan at a time."), color = Muted, fontSize = 12.sp)
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF7EC)), shape = RoundedCornerShape(15.dp)) {
                    Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(QorzI18n.t("DAILY SUBSCRIPTION"), color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                        Text(QorzI18n.t("₹25 / day · Unlimited bookings and earnings. No per-ride fee."), color = Muted, fontSize = 11.sp)
                        Text(
                            when {
                                dailyActive -> {
                                    val rawExpiry = activePlan?.optString("ends_at").orEmpty()
                                    val localExpiry = runCatching {
                                        Instant.parse(rawExpiry).atZone(ZoneId.of("Asia/Kolkata"))
                                            .format(DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a"))
                                    }.getOrElse { "24 hours from purchase" }
                                    "ACTIVE · Until $localExpiry"
                                }
                                dailyQueued -> "QUEUED · Starts after current plan"
                                else -> "Not active"
                            },
                            color = if (dailyActive) Color(0xFF218653) else Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        if (dailyActive) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(QorzI18n.t("Auto-renew every 24 hours"), color = Ink, fontSize = 11.sp)
                            Switch(checked = dailyAutoRenew, onCheckedChange = { enabled ->
                                val client = activity
                                if (client == null) {
                                    Toast.makeText(context, "Please reopen the Hero app and try again.", Toast.LENGTH_LONG).show()
                                } else {
                                    scope.launch {
                                        val response = client.authenticatedPost("/api/partner/native-subscription", JSONObject().put("action","auto_renew").put("autoRenew",enabled))
                                        if (response.ok) onRefresh() else Toast.makeText(context,response.message,Toast.LENGTH_LONG).show()
                                    }
                                }
                            })
                        }
                        Button(onClick = { subscriptionChoice = "daily"; showSubscriptionDialog = true }, enabled = !dailyActive && !dailyQueued,
                            modifier = Modifier.fillMaxWidth().height(42.dp), shape = RoundedCornerShape(21.dp), colors = ButtonDefaults.buttonColors(containerColor = Orange)) {
                            Text(when { dailyActive -> "ACTIVE"; dailyQueued -> "QUEUED"; else -> "SUBSCRIBE · ₹25" }, color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFF4FFF7)), shape = RoundedCornerShape(15.dp)) {
                    Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(QorzI18n.t("PER RIDE SUBSCRIPTION"), color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                        Text(QorzI18n.t("₹10 per completed ride · Deducted from Recharge Wallet."), color = Muted, fontSize = 11.sp)
                        if (perRideActive) {
                            Text("ACTIVE · Rides today: ${subscription?.optInt("rides_today",0) ?: 0} · Cut today: " + money(subscription?.optDouble("total_cut_today",0.0) ?: 0.0),
                                color = Color(0xFF218653), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        } else Text(when { perRideQueued -> "QUEUED · Starts after Daily ends"; else -> "Not active" }, color = Muted, fontSize = 11.sp)
                        OutlinedButton(onClick = { subscriptionChoice = "per_ride"; showSubscriptionDialog = true }, enabled = !perRideActive && !perRideQueued,
                            modifier = Modifier.fillMaxWidth().height(42.dp), shape = RoundedCornerShape(21.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Orange)) {
                            Text(when { perRideActive -> "ACTIVE"; perRideQueued -> "QUEUED"; else -> "ACTIVATE · ₹10 / RIDE" }, color = Orange, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        if (error.isNotBlank()) Text(error, color = Color(0xFFB23A32), fontSize = 12.sp)
    }
    if (showBankDialog) AlertDialog(onDismissRequest = { showBankDialog = false },
        title = { Text(QorzI18n.t("Payout bank details"), color = Ink, fontWeight = FontWeight.Bold) },
        text = { Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(bankName, { bankName = it }, label = { Text(QorzI18n.t("Account holder name")) }, singleLine = true)
            OutlinedTextField(bankAccount, { bankAccount = it.filter(Char::isDigit) }, label = { Text(QorzI18n.t("Bank account number")) }, singleLine = true)
            OutlinedTextField(bankIfsc, { bankIfsc = it.uppercase().take(11) }, label = { Text(QorzI18n.t("IFSC")) }, singleLine = true)
            OutlinedTextField(bankUpi, { bankUpi = it }, label = { Text(QorzI18n.t("UPI ID (optional)")) }, singleLine = true)
        } },
        confirmButton = { TextButton(onClick = { Toast.makeText(context, "Bank details API will be enabled with Cashfree Payout setup.", Toast.LENGTH_LONG).show(); showBankDialog = false }) { Text(QorzI18n.t("SAVE"), color = Color(0xFF218653)) } },
        dismissButton = { TextButton(onClick = { showBankDialog = false }) { Text(QorzI18n.t("CANCEL"), color = Muted) } }, containerColor = Color.White)
    if (showWithdrawDialog) AlertDialog(onDismissRequest = { showWithdrawDialog = false },
        title = { Text(QorzI18n.t("Withdraw funds"), color = Ink, fontWeight = FontWeight.Bold) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(QorzI18n.t("Available: ") + money(withdrawableBalance), color = Color(0xFF218653), fontWeight = FontWeight.Bold)
            OutlinedTextField(withdrawAmount, { withdrawAmount = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text(QorzI18n.t("Amount (₹)")) }, singleLine = true)
            if (payoutAccount == null) Text(QorzI18n.t("Add bank details first."), color = Color(0xFFB23A32), fontSize = 11.sp)
        } },
        confirmButton = { TextButton(onClick = { Toast.makeText(context, "Cashfree Payout will be available after Payout API credentials are configured.", Toast.LENGTH_LONG).show(); showWithdrawDialog = false }) { Text(QorzI18n.t("WITHDRAW"), color = Color(0xFF218653)) } },
        dismissButton = { TextButton(onClick = { showWithdrawDialog = false }) { Text(QorzI18n.t("CANCEL"), color = Muted) } }, containerColor = Color.White)
    if (showSubscriptionDialog) AlertDialog(onDismissRequest = { showSubscriptionDialog = false },
        title = { Text(QorzI18n.t("Confirm subscription"), color = Ink, fontWeight = FontWeight.Bold) },
        text = { Text(if (subscriptionChoice == "daily") "Daily plan costs ₹25. It starts immediately and runs for 24 hours. Any active Per Ride plan will be queued and resume after the Daily plan ends." else "Per Ride costs ₹10 per completed ride. If a Daily plan is active, Per Ride will be queued and start automatically when the 24-hour Daily plan ends.") },
        confirmButton = { TextButton(
            enabled = !subscriptionBusy,
            onClick = {
                val client = activity
                if (client == null) {
                    Toast.makeText(context, "Please reopen the Hero app and try again.", Toast.LENGTH_LONG).show()
                } else {
                    scope.launch {
                        subscriptionBusy = true
                        try {
                            val result = client.authenticatedPost(
                                "/api/partner/native-subscription",
                                JSONObject().put("planType", subscriptionChoice)
                            )
                            if (result.ok) {
                                val charged = result.body.optDouble("charged", 0.0)
                                Toast.makeText(
                                    context,
                                    if (result.body.optBoolean("already_active")) "This subscription is already active."
                                    else if (subscriptionChoice == "daily") "Daily subscription activated. ₹25 deducted."
                                    else "Per Ride subscription activated. ₹10 will be deducted after each completed ride.",
                                    Toast.LENGTH_LONG
                                ).show()
                                showSubscriptionDialog = false
                                onRefresh()
                            } else {
                                Toast.makeText(context, result.message.ifBlank { "Subscription activation failed." }, Toast.LENGTH_LONG).show()
                            }
                        } catch (e: Exception) {
                            Toast.makeText(context, e.message ?: "Subscription activation failed.", Toast.LENGTH_LONG).show()
                        } finally {
                            subscriptionBusy = false
                        }
                    }
                }
            }
        ) { Text(if (subscriptionBusy) "PLEASE WAIT…" else "CONFIRM", color = Orange) } },
        dismissButton = { TextButton(onClick = { showSubscriptionDialog = false }) { Text(QorzI18n.t("CANCEL"), color = Muted) } }, containerColor = Color.White)
}


@Composable
private fun HeroTripProgress(status: String) {
    val currentStep = when (status) {
        "accepted" -> 0
        "driver_arrived" -> 1
        "in_progress" -> 2
        else -> 0
    }
    val labels = listOf("PICKUP", "CUSTOMER OTP", "ON TRIP")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        labels.forEachIndexed { index, label ->
            val active = index <= currentStep
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp))
                    .background(if (active) Orange else Line))
                Text(QorzI18n.t(label), color = if (index == currentStep) Orange else Muted,
                    fontSize = 8.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ActiveTripScreen(
    booking: JSONObject,
    otp: String,
    onOtpChange: (String) -> Unit,
    busy: Boolean,
    onAction: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    val screenHeightDp = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
    val compactScreen = screenHeightDp < 700
    val status = booking.optString("status")
    val chatActivity = context as MainActivity
    val chatBookingId = booking.optString("id").ifBlank { booking.optString("booking_id") }
    var heroChatOpen by remember(chatBookingId) { mutableStateOf(false) }
    var heroChatUnread by remember(chatBookingId) { mutableIntStateOf(0) }
    val openChatBookingId by QorzBookingEvents.openChatBookingId.collectAsState()
    LaunchedEffect(openChatBookingId, chatBookingId) {
        if (!openChatBookingId.isNullOrBlank() && openChatBookingId == chatBookingId) {
            heroChatOpen = true
            QorzBookingEvents.openChatBookingId.value = null
        }
    }
    HeroChatWatcher(chatActivity, chatBookingId, heroChatOpen, { heroChatUnread = it })
    if (heroChatOpen && chatBookingId.isNotBlank()) {
        HeroBookingChatSheet(chatActivity, chatBookingId) { heroChatOpen = false }
    }
    val details = booking.optJSONObject("booking_details") ?: JSONObject()
    val pickup = booking.optString("pickup").ifBlank { details.optString("pickup").ifBlank { details.optString("pickup_address").ifBlank { "Location unavailable" } } }
    val drop = booking.optString("dropoff").ifBlank { booking.optString("drop").ifBlank { details.optString("dropoff").ifBlank { details.optString("drop").ifBlank { details.optString("drop_address").ifBlank { "Location unavailable" } } } } }
    val isStarted = status == "in_progress"
    val destinationName = if (isStarted) drop else pickup
    val lat = if (isStarted) details.optDouble("drop_lat", details.optDouble("dropoff_lat", Double.NaN)) else details.optDouble("pickup_lat", Double.NaN)
    val lng = if (isStarted) details.optDouble("drop_lng", details.optDouble("dropoff_lng", Double.NaN)) else details.optDouble("pickup_lng", Double.NaN)
    val phone = booking.optString("customer_phone").ifBlank { details.optString("customer_phone") }.ifBlank { details.optString("phone") }
    val mapView = remember { org.maplibre.android.MapLibre.getInstance(context); MapView(context) }
    var mapReady by remember { mutableStateOf(false) }
    var activeRouteSummary by remember { mutableStateOf("Getting live route…") }
    var nextTurnInstruction by remember(chatBookingId, isStarted) { mutableStateOf("") }
    var lastSpokenInstruction by remember(chatBookingId, isStarted) { mutableStateOf("") }
    var voiceGuidance by remember { mutableStateOf<TextToSpeech?>(null) }
    var manualRouteRefresh by remember { mutableIntStateOf(0) }
    val activeLocationManager = remember { context.getSystemService(Context.LOCATION_SERVICE) as LocationManager }
    var heroLocation by remember { mutableStateOf<Location?>(null) }
    DisposableEffect(context) {
        lateinit var engine: TextToSpeech
        engine = TextToSpeech(context) { result ->
            if (result == TextToSpeech.SUCCESS) {
                // Use the engine owned by this effect, not Compose state that may
                // still be null while the asynchronous initialization callback runs.
                runCatching { engine.setLanguage(java.util.Locale.getDefault()) }
                    .onFailure { Log.w("QORZ_TRIP_NAV", "TTS language initialization failed", it) }
            } else {
                Log.w("QORZ_TRIP_NAV", "TTS initialization failed: $result")
            }
        }
        voiceGuidance = engine
        runCatching { engine.setSpeechRate(0.96f) }
            .onFailure { Log.w("QORZ_TRIP_NAV", "TTS speech-rate setup failed", it) }
        onDispose {
            // TTS can be torn down while a queued turn instruction is completing.
            // Never let teardown exceptions crash the Hero activity.
            runCatching { engine.stop() }
            runCatching { engine.shutdown() }
            if (voiceGuidance === engine) voiceGuidance = null
        }
    }
    LaunchedEffect(nextTurnInstruction, voiceGuidance) {
        val instruction = nextTurnInstruction.trim()
        val engine = voiceGuidance
        if (instruction.isNotBlank() && instruction != lastSpokenInstruction && engine != null) {
            val spoken = runCatching {
                engine.speak(instruction, TextToSpeech.QUEUE_FLUSH, null, "qorz-turn-$chatBookingId")
            }.onFailure {
                Log.e("QORZ_TRIP_NAV", "Could not speak navigation instruction", it)
            }.isSuccess
            if (spoken) lastSpokenInstruction = instruction
        }
    }
    DisposableEffect(isStarted) {
        var listener: LocationListener? = null
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (fine || coarse) {
            try {
                listener = LocationListener { heroLocation = it }
                activeLocationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let { heroLocation = it }
                activeLocationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)?.let { if (heroLocation == null) heroLocation = it }
                activeLocationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 3000L, 3f, listener!!, Looper.getMainLooper())
                activeLocationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5000L, 5f, listener!!, Looper.getMainLooper())
            } catch (e: Exception) { Log.w("QORZ_TRIP_NAV", "Could not start active-trip GPS updates", e) }
        }
        onDispose { listener?.let { activeLocationManager.removeUpdates(it) } }
    }
    LaunchedEffect(status, lat, lng, manualRouteRefresh) {
        if (!lat.isFinite() || !lng.isFinite()) {
            activeRouteSummary = "Destination GPS coordinates are unavailable."
            return@LaunchedEffect
        }
        while (true) {
            try {
                // Use the continuously updated GPS fix from the active LocationListener,
                // not a stale last-known fix. The MapLibre compass camera follows this same fix.
                val latest = heroLocation
                if (latest != null) {
                    val route = qorzFetchDrivingRoute(latest.latitude, latest.longitude, lat, lng)
                    if (route != null) {
                        val legs = route.optJSONArray("legs")
                        val steps = legs?.optJSONObject(0)?.optJSONArray("steps")
                        val nextStep = steps?.optJSONObject(0)
                        val road = nextStep?.optString("name").orEmpty().ifBlank { "the road ahead" }
                        val modifier = nextStep?.optJSONObject("maneuver")?.optString("modifier").orEmpty()
                        val turn = when (modifier) {
                            "left" -> "Turn left onto $road"
                            "right" -> "Turn right onto $road"
                            "slight left" -> "Keep left onto $road"
                            "slight right" -> "Keep right onto $road"
                            "uturn" -> "Make a U-turn"
                            else -> "Continue on $road"
                        }
                        val stepMeters = nextStep?.optDouble("distance", 0.0) ?: 0.0
                        val stepText = if (stepMeters >= 1000) "%.1f km".format(java.util.Locale.US, stepMeters / 1000.0) else "${stepMeters.toInt()} m"
                        nextTurnInstruction = turn
                        activeRouteSummary = "TO ${if (isStarted) "DROP" else "PICKUP"} · %.1f km · %d min\n%s · %s".format(
                            java.util.Locale.US, route.optDouble("distance", 0.0) / 1000.0,
                            kotlin.math.ceil(route.optDouble("duration", 0.0) / 60.0).toInt(), turn, stepText)
                        mapView.getMapAsync { map ->
                            qorzApplyNavigationRoute(map, route)
                            // The MapLibre tracking-compass camera follows live GPS and bearing.
                            // Do not reset the camera to north on every route refresh.
                        }
                    } else activeRouteSummary = "Route unavailable. Checking again…"
                } else activeRouteSummary = "Waiting for Hero GPS location…"
            } catch (e: Exception) {
                Log.w("QORZ_TRIP_NAV", "Live route refresh failed", e)
                activeRouteSummary = "Waiting for GPS/network…"
            }
            kotlinx.coroutines.delay(20000)
        }
    }
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_START -> mapView.onStart()
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> mapView.onResume()
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            try { mapView.onPause(); mapView.onStop(); mapView.onDestroy() } catch (_: Exception) {}
        }
    }
    var lastTripPoiRefresh by remember { mutableLongStateOf(0L) }
    LaunchedEffect(mapReady, heroLocation) {
        val point = heroLocation ?: return@LaunchedEffect
        if (!mapReady || !lat.isFinite() || !lng.isFinite()) return@LaunchedEffect
        val now = System.currentTimeMillis()
        if (now - lastTripPoiRefresh < 5 * 60 * 1000L) return@LaunchedEffect
        lastTripPoiRefresh = now
        val places = qorzFetchNearbyPlaces(point.latitude, point.longitude, 3500)
        if (places != null) mapView.getMapAsync { map ->
            map.style?.getSourceAs<org.maplibre.android.style.sources.GeoJsonSource>("qorz-trip-poi-source")?.setGeoJson(places)
        }
    }
    Column(Modifier.fillMaxSize().background(QorzSoftBackground).imePadding()) {
        Column(
            Modifier.weight(1f).fillMaxWidth()
                .verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(bottom = 8.dp)
        ) {
        Box(Modifier.fillMaxWidth().height((screenHeightDp * 0.46f).coerceIn(260f, 390f).dp).padding(horizontal = 0.dp, vertical = 2.dp).clip(RoundedCornerShape(14.dp))) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { mapView.apply {
                    onCreate(null)
                    getMapAsync { map ->
                        map.setStyle(org.maplibre.android.maps.Style.Builder().fromUri("https://tiles.openfreemap.org/styles/liberty")) { style ->
                            style.addSource(org.maplibre.android.style.sources.GeoJsonSource("qorz-navigation-route-source", org.maplibre.geojson.FeatureCollection.fromFeatures(emptyArray())))
                            style.addLayer(org.maplibre.android.style.layers.LineLayer("qorz-navigation-route-line", "qorz-navigation-route-source")
                                .withProperties(
                                    org.maplibre.android.style.layers.PropertyFactory.lineColor("#E76523"),
                                    org.maplibre.android.style.layers.PropertyFactory.lineWidth(6f),
                                    org.maplibre.android.style.layers.PropertyFactory.lineOpacity(0.95f),
                                    org.maplibre.android.style.layers.PropertyFactory.lineCap("round"),
                                    org.maplibre.android.style.layers.PropertyFactory.lineJoin("round")))
                            style.addSource(org.maplibre.android.style.sources.GeoJsonSource("qorz-trip-poi-source", org.maplibre.geojson.FeatureCollection.fromFeatures(emptyArray())))
                            style.addLayer(org.maplibre.android.style.layers.CircleLayer("qorz-trip-poi-dots", "qorz-trip-poi-source")
                                .withProperties(
                                    org.maplibre.android.style.layers.PropertyFactory.circleColor("#D84335"),
                                    org.maplibre.android.style.layers.PropertyFactory.circleRadius(4f),
                                    org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor("#FFFFFF"),
                                    org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth(1.5f)))
                            style.addLayer(org.maplibre.android.style.layers.SymbolLayer("qorz-trip-poi-labels", "qorz-trip-poi-source")
                                .withProperties(
                                    org.maplibre.android.style.layers.PropertyFactory.textField("{name}"),
                                    org.maplibre.android.style.layers.PropertyFactory.textSize(10f),
                                    org.maplibre.android.style.layers.PropertyFactory.textColor("#20252B"),
                                    org.maplibre.android.style.layers.PropertyFactory.textHaloColor("#FFFFFF"),
                                    org.maplibre.android.style.layers.PropertyFactory.textHaloWidth(1.6f),
                                    org.maplibre.android.style.layers.PropertyFactory.textOffset(arrayOf(0f, 1.1f)),
                                    org.maplibre.android.style.layers.PropertyFactory.textMaxWidth(9f)))
                            mapReady = true
                            // Set the initial camera near Hero before enabling tracking. Never
                            // center the camera on the far-away destination during live navigation.
                            val initialHeroPoint = heroLocation
                            val initialTarget = initialHeroPoint?.let {
                                org.maplibre.android.geometry.LatLng(it.latitude, it.longitude)
                            } ?: if (lat.isFinite() && lng.isFinite()) {
                                org.maplibre.android.geometry.LatLng(lat, lng)
                            } else org.maplibre.android.geometry.LatLng(12.9716, 77.5946)
                            map.cameraPosition = org.maplibre.android.camera.CameraPosition.Builder()
                                .target(initialTarget).zoom(17.2).tilt(45.0).build()
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                                try {
                                    val locationOptions = org.maplibre.android.location.LocationComponentOptions.builder(context)
                                        .accuracyColor(android.graphics.Color.rgb(66, 165, 245))
                                        .accuracyAlpha(0.16f)
                                        .elevation(4f)
                                        .build()
                                    map.locationComponent.activateLocationComponent(
                                        org.maplibre.android.location.LocationComponentActivationOptions.builder(context, style)
                                            .locationComponentOptions(locationOptions).build()
                                    )
                                    map.locationComponent.isLocationComponentEnabled = true
                                    map.locationComponent.renderMode = org.maplibre.android.location.modes.RenderMode.COMPASS
                                    map.locationComponent.cameraMode = org.maplibre.android.location.modes.CameraMode.TRACKING_COMPASS
                                    map.uiSettings.setCompassEnabled(true)
                                    map.uiSettings.setCompassGravity(android.view.Gravity.TOP or android.view.Gravity.RIGHT)
                                    map.uiSettings.setCompassMargins(0, (12 * context.resources.displayMetrics.density).toInt(),
                                        (12 * context.resources.displayMetrics.density).toInt(), 0)
                                } catch (e: Exception) { Log.w("QORZ_TRIP_NAV", "Trip compass setup failed", e) }
                            }
                                try {
                                    val sourceId = "qorz-active-trip-point"
                                    if (style.getSource(sourceId) == null) style.addSource(org.maplibre.android.style.sources.GeoJsonSource(sourceId,
                                        org.maplibre.geojson.Feature.fromGeometry(org.maplibre.geojson.Point.fromLngLat(lng, lat))))
                                    if (style.getLayer("qorz-active-trip-marker") == null) style.addLayer(
                                        org.maplibre.android.style.layers.CircleLayer("qorz-active-trip-marker", sourceId)
                                            .withProperties(
                                                org.maplibre.android.style.layers.PropertyFactory.circleColor("#E76523"),
                                                org.maplibre.android.style.layers.PropertyFactory.circleRadius(10f),
                                                org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor("#FFFFFF"),
                                                org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth(3f)
                                            )
                                    )
                                } catch (e: Exception) { Log.w("QORZ_TRIP_MAP", "Could not add trip marker", e) }
                        }
                    }
                } }
            )
            Column(Modifier.align(Alignment.TopStart).fillMaxWidth(.72f).padding(9.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Surface(color = Color.White.copy(alpha = .96f), shape = RoundedCornerShape(10.dp)) {
                    Text(if (isStarted) "DROP LOCATION" else "PICKUP LOCATION", Modifier.padding(horizontal = 10.dp, vertical = 6.dp), color = Orange, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                }
                Surface(color = Color.White.copy(alpha = .96f), shape = RoundedCornerShape(10.dp)) {
                    Text(activeRouteSummary, Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), color = Ink, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
            if (!mapReady) CircularProgressIndicator(Modifier.align(Alignment.Center).size(24.dp), color = Orange, strokeWidth = 2.dp)
            Column(
                modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    onClick = {
                        manualRouteRefresh++
                        mapView.getMapAsync { map ->
                            mapView.invalidate()
                            map.style?.let { style ->
                                style.getSourceAs<org.maplibre.android.style.sources.GeoJsonSource>("qorz-navigation-route-source")
                                    ?.setGeoJson(org.maplibre.geojson.FeatureCollection.fromFeatures(emptyArray()))
                            }
                        }
                    },
                    modifier = Modifier.size(42.dp),
                    shape = androidx.compose.foundation.shape.CircleShape,
                    color = Color.White,
                    shadowElevation = 3.dp
                ) { Box(contentAlignment = Alignment.Center) { Text(QorzI18n.t("⟳"), color = Color(0xFF20252B), fontSize = 23.sp, fontWeight = FontWeight.Bold) } }
                Surface(
                    onClick = {
                        val point = heroLocation
                        if (point != null) mapView.getMapAsync { map ->
                            try {
                                map.locationComponent.isLocationComponentEnabled = true
                                map.locationComponent.cameraMode = org.maplibre.android.location.modes.CameraMode.TRACKING_COMPASS
                                val currentBearing = map.cameraPosition.bearing
                                map.animateCamera(org.maplibre.android.camera.CameraUpdateFactory.newCameraPosition(
                                    org.maplibre.android.camera.CameraPosition.Builder()
                                        .target(org.maplibre.android.geometry.LatLng(point.latitude, point.longitude))
                                        .zoom(17.2).tilt(45.0).bearing(currentBearing).build()), 500)
                            } catch (e: Exception) {
                                Log.w("QORZ_TRIP_NAV", "Could not restore compass follow mode", e)
                            }
                        } else Toast.makeText(context, QorzI18n.t("Waiting for GPS location."), Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.size(42.dp),
                    shape = androidx.compose.foundation.shape.CircleShape,
                    color = Color.White,
                    shadowElevation = 3.dp
                ) { Box(contentAlignment = Alignment.Center) { Text(QorzI18n.t("◎"), color = Color(0xFF20252B), fontSize = 23.sp, fontWeight = FontWeight.Bold) } }
                // Generic Android navigation intent: user chooses an installed external map app.
                Surface(
                    onClick = {
                        if (!lat.isFinite() || !lng.isFinite()) {
                            Toast.makeText(context, QorzI18n.t("Destination coordinates are unavailable."), Toast.LENGTH_SHORT).show()
                        } else {
                            val mapsUrl = "https://www.google.com/maps/dir/?api=1&destination=$lat%2C$lng&travelmode=two-wheeler&dir_action=navigate"
                            val external = Intent(Intent.ACTION_VIEW, Uri.parse(mapsUrl))
                                .addCategory(Intent.CATEGORY_DEFAULT)
                            try {
                                context.startActivity(Intent.createChooser(external, QorzI18n.t("Open navigation in external map")))
                            } catch (_: android.content.ActivityNotFoundException) {
                                try {
                                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lng?q=$lat,$lng")), QorzI18n.t("Open external map")))
                                } catch (_: android.content.ActivityNotFoundException) {
                                    Toast.makeText(context, QorzI18n.t("No external map app is installed."), Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    },
                    modifier = Modifier.size(46.dp),
                    shape = androidx.compose.foundation.shape.CircleShape,
                    color = Color.White,
                    shadowElevation = 3.dp
                ) { Box(contentAlignment = Alignment.Center) { Text(QorzI18n.t("MAPS"), color = Orange, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold) } }
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(booking.optString("booking_code", "QORZ TRIP"), Modifier.weight(1f), color = Ink, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                Text(status.replace("_", " ").uppercase(), color = Color(0xFF168A50), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(8.dp))
                Surface(onClick = {
                    if (phone.isNotBlank()) try { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone"))) } catch (_: Exception) {}
                    else Toast.makeText(context, QorzI18n.t("Customer phone number is unavailable."), Toast.LENGTH_SHORT).show()
                }, modifier = Modifier.size(38.dp), shape = androidx.compose.foundation.shape.CircleShape, color = Color.White, border = androidx.compose.foundation.BorderStroke(1.dp, Line)) {
                    Box(contentAlignment = Alignment.Center) { Text(QorzI18n.t("☎"), color = Orange, fontSize = 18.sp) }
                }
                Spacer(Modifier.width(6.dp))
                Surface(onClick = {
                    heroChatUnread = 0
                    heroChatOpen = true
                }, modifier = Modifier.widthIn(min = 64.dp).height(38.dp), shape = RoundedCornerShape(19.dp), color = Color.White, border = androidx.compose.foundation.BorderStroke(1.dp, Line)) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(QorzI18n.t("CHAT"), color = Orange, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                        if (heroChatUnread > 0) Box(
                            Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 2.dp)
                                .background(Color(0xFFD93025), RoundedCornerShape(12.dp))
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                        ) {
                            Text(if (heroChatUnread > 99) "99+" else heroChatUnread.toString(), color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
            }
            HeroTripProgress(status)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(QorzI18n.t("₹") + qorzRoundedFare(booking.optDouble("estimated_fare", booking.optDouble("payment_amount", 0.0))), color = Orange, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.width(10.dp))
                val distanceKm = details.optDouble("distance_km", details.optDouble("estimated_km", 0.0))
                if (distanceKm > 0) Text(String.format(java.util.Locale.US, "%.1f km trip", distanceKm), color = Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
            Text(QorzI18n.t("PICKUP"), color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            Text(pickup, color = Ink, fontSize = 12.sp, maxLines = 2, lineHeight = 15.sp)
            Text(QorzI18n.t("DROP"), color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            Text(drop, color = Ink, fontSize = 12.sp, maxLines = 2, lineHeight = 15.sp)
        }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            when (status) {
                "accepted" -> SwipeTripAction(label = "REACHED PICKUP", busy = busy, modifier = Modifier.fillMaxWidth(), onComplete = { onAction("arrived") })
                "driver_arrived" -> {
                    Text(QorzI18n.t("Ask the customer for their 4-digit trip OTP. Enter it below, then tap Verify to start the trip."),
                        color = Muted, fontSize = 11.sp, lineHeight = 16.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        OutlinedTextField(value = otp,
                            onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) onOtpChange(it) },
                            modifier = Modifier.width(220.dp).height(56.dp),
                            placeholder = { Text(QorzI18n.t("ENTER CUSTOMER OTP"), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(), maxLines = 1, fontSize = 12.sp) },
                            textStyle = androidx.compose.ui.text.TextStyle(textAlign = TextAlign.Center, fontSize = 20.sp, letterSpacing = 5.sp, fontWeight = FontWeight.Bold),
                            shape = RoundedCornerShape(14.dp), singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    }
                    Spacer(Modifier.height(6.dp))
                    Button(onClick = { onAction("start") }, enabled = !busy && otp.length == 4,
                        modifier = Modifier.fillMaxWidth().height(50.dp).physicalButtonFeedback(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF168A50))) {
                        Text(QorzI18n.t(if (busy) "VERIFYING OTP AND STARTING TRIP…" else "VERIFY OTP & START TRIP"), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    if (busy) { Spacer(Modifier.height(4.dp)); LinearProgressIndicator(Modifier.fillMaxWidth(), color = Orange) }
                }
                "in_progress" -> SwipeTripAction(label = "COMPLETE TRIP", busy = busy, onComplete = { onAction("complete") })
            }
            if (status == "accepted" || status == "driver_arrived") {
                Spacer(Modifier.height(7.dp))
                TextButton(onClick = { onAction("cancel") }, enabled = !busy, modifier = Modifier.align(Alignment.CenterHorizontally).height(38.dp)) {
                    Text(QorzI18n.t("CANCEL BOOKING"), color = Color(0xFFB23A32), fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun TripBillCollectionScreen(
    activity: MainActivity,
    bill: JSONObject,
    booking: JSONObject?,
    onCollected: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val bookingId = booking?.optString("id").orEmpty()
    val details = booking?.optJSONObject("booking_details") ?: JSONObject()
    val pickup = bill.optString("pickupLocation").ifBlank { booking?.optString("pickup").orEmpty().ifBlank { details.optString("pickup").ifBlank { details.optString("pickup_address").ifBlank { QorzI18n.t("Location unavailable") } } } }
    val drop = bill.optString("dropLocation").ifBlank { booking?.optString("dropoff").orEmpty().ifBlank { booking?.optString("drop").orEmpty().ifBlank { details.optString("dropoff").ifBlank { details.optString("drop").ifBlank { details.optString("drop_address").ifBlank { QorzI18n.t("Location unavailable") } } } } } }
    val distance = bill.optDouble("actualKm", details.optDouble("actual_travelled_km", details.optDouble("distance_km", 0.0)))
    val durationMinutes = bill.optInt("travelDurationMinutes", details.optInt("travel_duration_minutes", 0)).takeIf { it > 0 } ?: run {
        val start = details.optString("trip_started_at")
        val end = details.optString("trip_finished_at").ifBlank { booking?.optString("completedAt").orEmpty() }
        try { val a = java.time.Instant.parse(start); val b = java.time.Instant.parse(end); kotlin.math.ceil(java.time.Duration.between(a,b).seconds.coerceAtLeast(0) / 60.0).toInt() } catch (_: Exception) { 0 }
    }
    val waiting = bill.optDouble("waitingCharge", 0.0)
    val rate = bill.optDouble("perKmRate", bill.optDouble("rate", details.optDouble("per_km_rate", 0.0)))
    val total = qorzRoundedFare(bill.optDouble("totalFare", booking?.optDouble("payment_amount", details.optDouble("total_fare", 0.0)) ?: details.optDouble("total_fare", 0.0)))
    val paymentMode = bill.optString("paymentMode").ifBlank {
        booking?.optString("payment_method").orEmpty().ifBlank { details.optString("payment_mode", "Cash") }
    }.trim()
    val isUpiPayment = paymentMode.contains("upi", ignoreCase = true)
    val collectionAction = if (isUpiPayment) "upi_collected" else "cash_collected"
    val collectionLabel = if (isUpiPayment) "SLIDE TO CONFIRM UPI RECEIVED" else "SLIDE TO COLLECT CASH"
    var collected by remember(bookingId) { mutableStateOf(booking?.optString("payment_status").equals("paid", ignoreCase = true)) }
    var collecting by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().background(QorzSoftBackground).statusBarsPadding().padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        HeroSectionHeader(
            title = QorzI18n.t("TRIP BILL SUMMARY"),
            subtitle = QorzI18n.t("Review the completed trip before collecting fare.")
        )
        HeroSurfaceCard {
            Column(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(QorzI18n.t("Pickup location"), color = HeroDesign.Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(pickup, color = HeroDesign.Ink, fontSize = 14.sp, lineHeight = 20.sp)
                HorizontalDivider(color = HeroDesign.Line)
                Text(QorzI18n.t("Drop location"), color = HeroDesign.Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(drop, color = HeroDesign.Ink, fontSize = 14.sp, lineHeight = 20.sp)
            }
        }
        HeroSurfaceCard {
            Column(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BillSummaryRow("Distance travelled", String.format(java.util.Locale.US, "%.2f km", distance))
                BillSummaryRow("Travel time duration", if (durationMinutes > 0) "${durationMinutes / 60}h ${durationMinutes % 60}m" else QorzI18n.t("Not recorded"))
                BillSummaryRow("Payment method", paymentMode.ifBlank { "Cash" })
                if (waiting > 0) BillSummaryRow("Waiting charges", "₹" + qorzRoundedFare(waiting))
                BillSummaryRow("Per km earning", "₹" + qorzRoundedFare(rate) + " / km")
            }
        }
        Spacer(Modifier.weight(1f))
        HeroSurfaceCard {
            Column(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(QorzI18n.t("TOTAL FARE"), color = HeroDesign.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(QorzI18n.t("₹$total"), color = HeroDesign.Orange, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                }
                SwipeTripAction(
                    label = if (collected) "PAYMENT CONFIRMED" else if (collecting) "PLEASE WAIT…" else collectionLabel,
                    busy = collected || collecting,
                    onComplete = {
                        if (!collected && !collecting) {
                            if (bookingId.isBlank()) {
                                Toast.makeText(context, "Trip details are unavailable. Please retry.", Toast.LENGTH_LONG).show()
                            } else {
                                collecting = true
                                scope.launch {
                                    try {
                                        val result = activity.nativeTripAction(bookingId, collectionAction)
                                        if (result.ok) {
                                            collected = true
                                            onCollected()
                                        } else {
                                            Toast.makeText(context, result.message, Toast.LENGTH_LONG).show()
                                        }
                                    } catch (e: Exception) {
                                        Toast.makeText(context, e.message ?: "Cash collection could not be confirmed.", Toast.LENGTH_LONG).show()
                                    } finally {
                                        collecting = false
                                    }
                                }
                            }
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun BillSummaryRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(QorzI18n.t(label), color = Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(value, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SwipeTripAction(label: String, busy: Boolean, modifier: Modifier = Modifier.fillMaxWidth(), onComplete: () -> Unit) {
    var offsetPx by remember(label) { mutableFloatStateOf(0f) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    BoxWithConstraints(
        modifier.height(48.dp).clip(RoundedCornerShape(30.dp)).background(Orange)
    ) {
        val widthPx = with(density) { maxWidth.toPx() }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(if (busy) QorzI18n.t("PLEASE WAIT…") else "›  ›  ›     ${QorzI18n.t(label)}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
        }
        Box(
            Modifier.offset { IntOffset(offsetPx.roundToInt(), 0) }
                .padding(4.dp).size(40.dp).clip(RoundedCornerShape(50)).background(Color.White)
                .pointerInput(label, busy, widthPx) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, drag ->
                            change.consume()
                            if (!busy) offsetPx = (offsetPx + drag).coerceIn(0f, (widthPx - with(density) { 48.dp.toPx() }).coerceAtLeast(0f))
                        },
                        onDragEnd = {
                            if (!busy && offsetPx >= widthPx * 0.68f) {
                                offsetPx = 0f
                                onComplete()
                            } else offsetPx = 0f
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Text(QorzI18n.t("➜"), color = Orange, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}


private suspend fun qorzFetchDrivingRoute(
    startLatitude: Double,
    startLongitude: Double,
    endLatitude: Double,
    endLongitude: Double
): JSONObject? = withContext(Dispatchers.IO) {
    try {
        val url = java.net.URL(
            "https://router.project-osrm.org/route/v1/driving/" +
                "${startLongitude},${startLatitude};${endLongitude},${endLatitude}" +
                "?overview=full&geometries=geojson&steps=true"
        )
        val connection = (url.openConnection() as java.net.HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8000
            readTimeout = 10000
            setRequestProperty("User-Agent", "QORZ-Hero-Android")
        }
        try {
            if (connection.responseCode !in 200..299) return@withContext null
            val response = connection.inputStream.bufferedReader().use { it.readText() }
            val root = JSONObject(response)
            if (root.optString("code") != "Ok") return@withContext null
            root.optJSONArray("routes")?.optJSONObject(0)
        } finally {
            connection.disconnect()
        }
    } catch (e: Exception) {
        Log.w("QORZ_NAV", "Driving route request failed", e)
        null
    }
}


private suspend fun qorzFetchNearbyPlaces(latitude: Double, longitude: Double, radiusMeters: Int = 5000): org.maplibre.geojson.FeatureCollection? = withContext(Dispatchers.IO) {
    try {
        val lat = String.format(java.util.Locale.US, "%.6f", latitude)
        val lon = String.format(java.util.Locale.US, "%.6f", longitude)
        val query = "[out:json][timeout:20];(" +
            "node(around:$radiusMeters,$lat,$lon)[\"name\"][\"amenity\"];way(around:$radiusMeters,$lat,$lon)[\"name\"][\"amenity\"];" +
            "node(around:$radiusMeters,$lat,$lon)[\"name\"][\"shop\"];way(around:$radiusMeters,$lat,$lon)[\"name\"][\"shop\"];" +
            "node(around:$radiusMeters,$lat,$lon)[\"name\"][\"tourism\"];way(around:$radiusMeters,$lat,$lon)[\"name\"][\"tourism\"];" +
            "node(around:$radiusMeters,$lat,$lon)[\"name\"][\"leisure\"];way(around:$radiusMeters,$lat,$lon)[\"name\"][\"leisure\"];" +
            "node(around:$radiusMeters,$lat,$lon)[\"name\"][\"office\"];way(around:$radiusMeters,$lat,$lon)[\"name\"][\"office\"];" +
            "node(around:$radiusMeters,$lat,$lon)[\"name\"][\"healthcare\"];way(around:$radiusMeters,$lat,$lon)[\"name\"][\"healthcare\"];" +
            "node(around:$radiusMeters,$lat,$lon)[\"name\"][\"historic\"];way(around:$radiusMeters,$lat,$lon)[\"name\"][\"historic\"];" +
            "node(around:$radiusMeters,$lat,$lon)[\"name\"][\"public_transport\"];way(around:$radiusMeters,$lat,$lon)[\"name\"][\"public_transport\"];" +
            ");out center tags;"
        val connection = (URL("https://overpass-api.de/api/interpreter").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; connectTimeout = 10000; readTimeout = 22000; doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            setRequestProperty("User-Agent", "QORZ-Hero-Android")
        }
        try {
            connection.outputStream.use { it.write(("data=" + URLEncoder.encode(query, "UTF-8")).toByteArray(Charsets.UTF_8)) }
            val elements = JSONObject(connection.inputStream.bufferedReader().use { it.readText() }).optJSONArray("elements") ?: org.json.JSONArray()
            val features = ArrayList<org.maplibre.geojson.Feature>()
            val seen = HashSet<String>()
            for (i in 0 until elements.length()) {
                val item = elements.optJSONObject(i) ?: continue
                val tags = item.optJSONObject("tags") ?: continue
                val name = tags.optString("name").trim()
                if (name.isBlank()) continue
                val center = item.optJSONObject("center")
                val latValue = if (item.has("lat")) item.optDouble("lat", Double.NaN) else center?.optDouble("lat", Double.NaN) ?: Double.NaN
                val lonValue = if (item.has("lon")) item.optDouble("lon", Double.NaN) else center?.optDouble("lon", Double.NaN) ?: Double.NaN
                if (!latValue.isFinite() || !lonValue.isFinite()) continue
                val key = "$name|${String.format(java.util.Locale.US, "%.5f", latValue)}|${String.format(java.util.Locale.US, "%.5f", lonValue)}"
                if (!seen.add(key)) continue
                val feature = org.maplibre.geojson.Feature.fromGeometry(org.maplibre.geojson.Point.fromLngLat(lonValue, latValue))
                feature.addStringProperty("name", name)
                val kind = tags.optString("amenity").ifBlank { tags.optString("shop") }.ifBlank { tags.optString("tourism") }.ifBlank { tags.optString("leisure") }
                feature.addStringProperty("kind", kind)
                features.add(feature)
            }
            org.maplibre.geojson.FeatureCollection.fromFeatures(features)
        } finally { connection.disconnect() }
    } catch (e: Exception) {
        Log.w("QORZ_MAP", "Nearby landmark lookup failed", e)
        null
    }
}
private fun qorzApplyNavigationRoute(
    map: org.maplibre.android.maps.MapLibreMap,
    route: JSONObject
) {
    try {
        val geometry = route.optJSONObject("geometry") ?: return
        val feature = org.maplibre.geojson.Feature.fromJson(
            JSONObject().put("type", "Feature").put("properties", JSONObject()).put("geometry", geometry).toString()
        )
        val style = map.style ?: return
        val sourceId = "qorz-navigation-route-source"
        val source = style.getSourceAs<org.maplibre.android.style.sources.GeoJsonSource>(sourceId)
        if (source != null) source.setGeoJson(feature)
        else {
            style.addSource(org.maplibre.android.style.sources.GeoJsonSource(sourceId, feature))
            style.addLayer(
                org.maplibre.android.style.layers.LineLayer("qorz-navigation-route-line", sourceId)
                    .withProperties(
                        org.maplibre.android.style.layers.PropertyFactory.lineColor("#E76523"),
                        org.maplibre.android.style.layers.PropertyFactory.lineWidth(6f),
                        org.maplibre.android.style.layers.PropertyFactory.lineOpacity(0.95f),
                        org.maplibre.android.style.layers.PropertyFactory.lineCap("round"),
                        org.maplibre.android.style.layers.PropertyFactory.lineJoin("round")
                    )
            )
        }
    } catch (e: Exception) {
        Log.w("QORZ_NAV", "Could not draw navigation route", e)
    }
}

@Composable
private fun AvailableDriverBookingsContent(
    availableBookings: JSONArray,
    online: Boolean,
    onRefresh: () -> Unit,
    onAcceptBooking: (String) -> Unit
) {
    Column(
        Modifier.fillMaxSize().background(QorzSoftBackground)
            .verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                HeroSectionHeader(
                    title = "Available Bookings",
                    subtitle = "Choose a Driver Booking you want to accept"
                )
            }
            TextButton(onClick = onRefresh, modifier = Modifier.height(44.dp).physicalButtonFeedback()) {
                Text(QorzI18n.t("REFRESH"), color = Orange, fontWeight = FontWeight.Bold)
            }
        }
        if (!online) {
            HeroFeedbackPanel(
                title = "You are Offline",
                message = "Go ONLINE to see nearby Driver Booking requests and accept the ones you choose."
            )
        } else if (availableBookings.length() == 0) {
            HeroFeedbackPanel(
                title = "No Available Bookings",
                message = "New Driver Booking requests will appear here. Ignoring an alert does not remove a request from this list."
            )
        } else {
            Text(
                "Requests are voluntary. Accept one to move it into your ongoing trip; ignored requests stay available.",
                color = Muted, fontSize = 12.sp
            )
            for (index in 0 until availableBookings.length()) {
                val booking = availableBookings.optJSONObject(index) ?: continue
                val details = booking.optJSONObject("booking_details") ?: JSONObject()
                val id = booking.optString("id").ifBlank { booking.optString("booking_id") }
                val pickup = booking.optString("pickup").ifBlank { "Pickup unavailable" }
                val drop = booking.optString("dropoff").ifBlank { "Drop unavailable" }
                val scheduledRaw = booking.optString("scheduled_at")
                val scheduled = if (scheduledRaw.isBlank()) "Immediate" else runCatching {
                    Instant.parse(scheduledRaw).atZone(ZoneId.systemDefault())
                        .format(DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a", java.util.Locale.getDefault()))
                }.getOrElse { scheduledRaw.replace("T", " ").removeSuffix("Z").take(16) }
                val distance = booking.optDouble("distance_km", Double.NaN)
                val vehicle = details.optString("driver_vehicle_category")
                    .ifBlank { booking.optString("vehicle_type") }
                val transmission = details.optString("transmission")
                HeroSurfaceCard {
                    Column(
                        Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "#${index + 1}  ${booking.optString("booking_code", "Driver Booking")}",
                                Modifier.weight(1f), color = Ink, fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                "₹" + String.format("%.0f", booking.optDouble("estimated_fare", 0.0)),
                                color = Orange, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold
                            )
                        }
                        Text("PICKUP  $pickup", color = Ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text("DROP  $drop", color = Ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            listOf(scheduled, if (distance.isFinite()) String.format("%.1f km away", distance) else null)
                                .filterNotNull().joinToString(" · "),
                            color = Muted, fontSize = 11.sp
                        )
                        if (vehicle.isNotBlank() || transmission.isNotBlank()) {
                            Text(
                                listOf(vehicle, transmission).filter { it.isNotBlank() }.joinToString(" · "),
                                color = Muted, fontSize = 11.sp
                            )
                        }
                        Button(
                            onClick = { onAcceptBooking(id) },
                            enabled = id.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().height(46.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF168A50))
                        ) {
                            Text("ACCEPT THIS BOOKING", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PartnerHomeContent(
    p: JSONObject, online: Boolean, activity: MainActivity, onToggleOnline: () -> Unit,
    activeBooking: JSONObject?, tripOtp: String, onOtpChange: (String) -> Unit,
    tripActionBusy: Boolean, onTripAction: (String) -> Unit,
    availableBookings: JSONArray = JSONArray(),
    onAcceptBooking: (String) -> Unit = {},
    onRefreshAvailableBookings: () -> Unit = {}
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    val locationManager = remember { context.getSystemService(Context.LOCATION_SERVICE) as LocationManager }
    val mapView = remember {
        org.maplibre.android.MapLibre.getInstance(context)
        MapView(context)
    }
    val scope = rememberCoroutineScope()
    var currentLocation by remember { mutableStateOf<Location?>(null) }
    var hasLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED        )
    }
    var mapReady by remember { mutableStateOf(false) }
    var mapError by remember { mutableStateOf("") }
    var selectedPoi by remember { mutableStateOf<String?>(null) }
    var poiLoading by remember { mutableStateOf(false) }
    var mapStyle by remember { mutableStateOf<org.maplibre.android.maps.Style?>(null) }
    var navigationSummary by remember { mutableStateOf("") }


    val locationPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        hasLocationPermission = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
    }

    LaunchedEffect(Unit) {
        if (!hasLocationPermission) {
            locationPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }

    DisposableEffect(hasLocationPermission) {        var listener: LocationListener? = null
        if (hasLocationPermission) {
            try {
                currentLocation = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                    ?: locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                listener = LocationListener { currentLocation = it }
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2500L, 2f, listener!!, Looper.getMainLooper())
                locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5000L, 5f, listener!!, Looper.getMainLooper())
            } catch (error: Exception) {
                Log.w("QORZ_HOME", "Could not start GPS updates; dashboard remains available", error)
                hasLocationPermission = false
            }
        }
        onDispose { listener?.let { runCatching { locationManager.removeUpdates(it) } } }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_START -> mapView.onStart()
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> mapView.onResume()
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(Unit) {
        onDispose {
            mapView.onPause()
            mapView.onStop()
            mapView.onDestroy()
        }
    }

    fun enableDriverCompass(style: org.maplibre.android.maps.Style) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        try {
            val options = org.maplibre.android.location.LocationComponentOptions.builder(context)
                .accuracyColor(android.graphics.Color.rgb(66, 165, 245))
                .accuracyAlpha(0.18f)
                .elevation(4f)
                .build()
            mapView.getMapAsync { map ->
                try {
                    map.locationComponent.activateLocationComponent(
                        org.maplibre.android.location.LocationComponentActivationOptions.builder(context, style)
                            .locationComponentOptions(options)
                            .build()
                    )
                    map.locationComponent.isLocationComponentEnabled = true
                    map.locationComponent.renderMode = org.maplibre.android.location.modes.RenderMode.COMPASS
                    map.locationComponent.cameraMode = org.maplibre.android.location.modes.CameraMode.TRACKING_COMPASS
                } catch (e: Exception) {
                    Log.w("QORZ_MAP", "Could not enable compass location component", e)
                }
            }
        } catch (e: Exception) {
            Log.w("QORZ_MAP", "Location component activation failed", e)
        }
    }

    fun installPoiLayer(style: org.maplibre.android.maps.Style) {
        try {
            if (style.getSource("qorz-poi-source") == null) {
                style.addSource(org.maplibre.android.style.sources.GeoJsonSource(
                    "qorz-poi-source",
                    org.maplibre.geojson.FeatureCollection.fromFeatures(emptyArray())
                ))
            }
            if (style.getLayer("qorz-poi-layer") == null) {
                style.addLayer(org.maplibre.android.style.layers.CircleLayer("qorz-poi-layer", "qorz-poi-source")
                    .withProperties(
                        org.maplibre.android.style.layers.PropertyFactory.circleColor("#D84335"),
                        org.maplibre.android.style.layers.PropertyFactory.circleRadius(5f),
                        org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor("#FFFFFF"),
                        org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth(2f)))
            }
            if (style.getLayer("qorz-poi-labels") == null) {
                style.addLayer(org.maplibre.android.style.layers.SymbolLayer("qorz-poi-labels", "qorz-poi-source")
                    .withProperties(
                        org.maplibre.android.style.layers.PropertyFactory.textField("{name}"),
                        org.maplibre.android.style.layers.PropertyFactory.textSize(11f),
                        org.maplibre.android.style.layers.PropertyFactory.textColor("#20252B"),
                        org.maplibre.android.style.layers.PropertyFactory.textHaloColor("#FFFFFF"),
                        org.maplibre.android.style.layers.PropertyFactory.textHaloWidth(1.8f),
                        org.maplibre.android.style.layers.PropertyFactory.textOffset(arrayOf(0f, 1.1f)),
                        org.maplibre.android.style.layers.PropertyFactory.textMaxWidth(9f)))
            }
        } catch (e: Exception) {
            Log.e("QORZ_MAP", "Could not install POI marker layer", e)
        }
    }

    fun clearPoiPins() {
        selectedPoi = null
        mapStyle?.getSourceAs<org.maplibre.android.style.sources.GeoJsonSource>("qorz-poi-source")
            ?.setGeoJson(org.maplibre.geojson.FeatureCollection.fromFeatures(emptyArray()))
    }

    fun searchNearbyPoi(category: String) {
        if (selectedPoi == category) {
            clearPoiPins()
            return
        }
        val center = currentLocation
        if (center == null) {
            Toast.makeText(context, QorzI18n.t("Waiting for your current location."), Toast.LENGTH_SHORT).show()
            return
        }
        selectedPoi = category
        poiLoading = true
        scope.launch {
            try {
                val radius = if (category == "Hospital" || category == "Petrol") 6000 else 4000
                val filter = when (category) {                    "Petrol" -> "node[\"amenity\"=\"fuel\"];way[\"amenity\"=\"fuel\"];"
                    "Food" -> "node[\"amenity\"~\"restaurant|cafe|fast_food|food_court\"];way[\"amenity\"~\"restaurant|cafe|fast_food|food_court\"];"
                    "Hospital" -> "node[\"amenity\"~\"hospital|clinic|doctors\"];way[\"amenity\"~\"hospital|clinic|doctors\"];"
                    else -> "node[\"amenity\"=\"atm\"];way[\"amenity\"=\"atm\"];"
                }
                val query = "[out:json][timeout:12];(" + filter.replace(";", "(around:" + radius + "," +
                    String.format(java.util.Locale.US, "%.6f,%.6f", center.latitude, center.longitude) + ");") + ");out center;"
                val features = withContext(Dispatchers.IO) {
                    val connection = (URL("https://overpass-api.de/api/interpreter").openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        connectTimeout = 10000
                        readTimeout = 16000
                        doOutput = true
                        setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                    }
                    try {
                        connection.outputStream.use {
                            it.write(("data=" + URLEncoder.encode(query, "UTF-8")).toByteArray(Charsets.UTF_8))
                        }
                        val raw = connection.inputStream.bufferedReader().use { it.readText() }
                        val elements = JSONObject(raw).optJSONArray("elements") ?: org.json.JSONArray()
                        val result = ArrayList<org.maplibre.geojson.Feature>()
                        for (i in 0 until elements.length()) {
                            val item = elements.optJSONObject(i) ?: continue
                            val centerObj = item.optJSONObject("center")
                            val lat = if (item.has("lat")) item.optDouble("lat", Double.NaN) else centerObj?.optDouble("lat", Double.NaN) ?: Double.NaN
                            val lon = if (item.has("lon")) item.optDouble("lon", Double.NaN) else centerObj?.optDouble("lon", Double.NaN) ?: Double.NaN
                            if (!lat.isFinite() || !lon.isFinite()) continue
                            val feature = org.maplibre.geojson.Feature.fromGeometry(org.maplibre.geojson.Point.fromLngLat(lon, lat))
                            val name = item.optJSONObject("tags")?.optString("name").orEmpty()
                            if (name.isNotBlank()) feature.addStringProperty("name", name)
                            result.add(feature)
                        }
                        result
                    } finally {
                        connection.disconnect()
                    }
                }
                mapView.getMapAsync { map ->
                    map.style?.let { style ->
                        installPoiLayer(style)
                        style.getSourceAs<org.maplibre.android.style.sources.GeoJsonSource>("qorz-poi-source")
                            ?.setGeoJson(org.maplibre.geojson.FeatureCollection.fromFeatures(features))
                    }
                }
                if (features.isEmpty()) Toast.makeText(context, "No nearby $category locations found.", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                selectedPoi = null
                Toast.makeText(context, QorzI18n.t("Could not load nearby places. Try again."), Toast.LENGTH_SHORT).show()
                Log.w("QORZ_MAP", "Nearby POI lookup failed", e)
            } finally {
                poiLoading = false
            }
        }
    }

    LaunchedEffect(mapReady, currentLocation) {
        val point = currentLocation ?: return@LaunchedEffect
        if (!mapReady) return@LaunchedEffect
        val feature = org.maplibre.geojson.Feature.fromGeometry(
            org.maplibre.geojson.Point.fromLngLat(point.longitude, point.latitude))
        mapView.getMapAsync { map ->
            map.style?.getSourceAs<org.maplibre.android.style.sources.GeoJsonSource>("qorz-hero-current-location-source")
                ?.setGeoJson(feature)
        }
    }

    fun refreshMap() {
        mapView.getMapAsync { map ->
            mapView.invalidate()
            currentLocation?.let { point ->
                map.animateCamera(
                    org.maplibre.android.camera.CameraUpdateFactory.newLatLngZoom(
                        org.maplibre.android.geometry.LatLng(point.latitude, point.longitude), 16.0
                    ), 450
                )
            }
        }
    }

    fun recenterMap() {
        mapView.getMapAsync { map ->
            currentLocation?.let { point ->
                map.animateCamera(
                    org.maplibre.android.camera.CameraUpdateFactory.newLatLngZoom(
                        org.maplibre.android.geometry.LatLng(point.latitude, point.longitude), 16.0
                    ), 400
                )
            } ?: Toast.makeText(context, QorzI18n.t("Waiting for your location."), Toast.LENGTH_SHORT).show()
        }
    }

    fun configureMapCompass(map: org.maplibre.android.maps.MapLibreMap) {
        val density = context.resources.displayMetrics.density
        map.uiSettings.setCompassEnabled(true)
        map.uiSettings.setCompassGravity(android.view.Gravity.TOP or android.view.Gravity.RIGHT)
        // Place MapLibre's native compass below the two app controls (Refresh and Recenter).
        map.uiSettings.setCompassMargins(0, (112 * density).toInt(), (12 * density).toInt(), 0)
    }

    LaunchedEffect(currentLocation, mapReady) {
        val point = currentLocation ?: return@LaunchedEffect
        if (mapReady) {
            mapView.getMapAsync { map ->
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                    try { map.locationComponent.cameraMode = org.maplibre.android.location.modes.CameraMode.TRACKING_COMPASS } catch (_: Exception) { }
                } else {
                    map.animateCamera(
                        org.maplibre.android.camera.CameraUpdateFactory.newLatLngZoom(
                            org.maplibre.android.geometry.LatLng(point.latitude, point.longitude), 15.5
                        ), 350
                    )
                }
            }
        }
    }


    LaunchedEffect(activeBooking?.optString("id"), activeBooking?.optString("status"), mapReady) {
        val trip = activeBooking
        val status = trip?.optString("status").orEmpty()
        val details = trip?.optJSONObject("booking_details") ?: JSONObject()
        val navigating = status == "accepted" || status == "in_progress"
        if (trip == null || !navigating || !mapReady) {
            navigationSummary = ""
            mapView.getMapAsync { map ->
                map.style?.getSourceAs<org.maplibre.android.style.sources.GeoJsonSource>("qorz-navigation-route-source")
                    ?.setGeoJson(org.maplibre.geojson.FeatureCollection.fromFeatures(emptyArray()))
            }
            return@LaunchedEffect
        }
        val targetLat = if (status == "accepted") details.optDouble("pickup_lat", Double.NaN)
            else details.optDouble("drop_lat", details.optDouble("dropoff_lat", Double.NaN))
        val targetLng = if (status == "accepted") details.optDouble("pickup_lng", Double.NaN)
            else details.optDouble("drop_lng", details.optDouble("dropoff_lng", Double.NaN))
        if (!targetLat.isFinite() || !targetLng.isFinite()) {
            navigationSummary = "Add pickup/drop GPS coordinates to enable in-app navigation."
            return@LaunchedEffect
        }
        val destinationLabel = if (status == "accepted") "PICKUP" else "DROP"
        while (true) {
            val point = activity.lastKnownLocationForPresence()
            if (point != null) {
                val route = qorzFetchDrivingRoute(point.latitude, point.longitude, targetLat, targetLng)
                if (route != null) {
                    mapView.getMapAsync { map ->
                        qorzApplyNavigationRoute(map, route)
                        map.animateCamera(
                            org.maplibre.android.camera.CameraUpdateFactory.newLatLngZoom(
                                org.maplibre.android.geometry.LatLng(point.latitude, point.longitude), 16.5
                            ), 500
                        )
                    }
                    val distanceKm = route.optDouble("distance", 0.0) / 1000.0
                    val minutes = kotlin.math.ceil(route.optDouble("duration", 0.0) / 60.0).toInt()
                    val legs = route.optJSONArray("legs")
                    val steps = legs?.optJSONObject(0)?.optJSONArray("steps")
                    val nextStep = steps?.optJSONObject(0)
                    val road = nextStep?.optString("name").orEmpty().ifBlank { "the road ahead" }
                    val maneuver = nextStep?.optJSONObject("maneuver")
                    val modifier = maneuver?.optString("modifier").orEmpty()
                    val instruction = when (modifier) {
                        "left" -> "Turn left onto $road"
                        "right" -> "Turn right onto $road"
                        "slight left" -> "Keep left onto $road"
                        "slight right" -> "Keep right onto $road"
                        "uturn" -> "Make a U-turn"
                        else -> "Continue on $road"
                    }
                    val stepDistance = nextStep?.optDouble("distance", 0.0) ?: 0.0
                    navigationSummary = "TO $destinationLabel · %.1f km · %d min\\n%s · %s".format(
                        java.util.Locale.US, distanceKm, minutes, instruction,
                        if (stepDistance >= 1000) "%.1f km".format(java.util.Locale.US, stepDistance / 1000.0)
                        else "%d m".format(stepDistance.toInt())
                    )
                } else {
                    navigationSummary = "Route unavailable. Check GPS and network."
                }
            } else {
                navigationSummary = "Waiting for GPS to start navigation…"
            }
            kotlinx.coroutines.delay(15_000)
        }
    }

    LaunchedEffect(mapReady) {
        if (!mapReady) return@LaunchedEffect
        while (true) {
            val point = currentLocation
            if (point != null) {
                val places = qorzFetchNearbyPlaces(point.latitude, point.longitude, 5000)
                if (places != null) mapView.getMapAsync { map ->
                    map.style?.getSourceAs<org.maplibre.android.style.sources.GeoJsonSource>("qorz-poi-source")?.setGeoJson(places)
                }
            }
            kotlinx.coroutines.delay(5 * 60 * 1000L)
        }
    }

    fun loadMapStyle() {
        mapReady = false
        mapError = ""
        mapView.getMapAsync { map ->
            map.setStyle(
                org.maplibre.android.maps.Style.Builder().fromUri("https://tiles.openfreemap.org/styles/liberty")
            ) { style ->
                mapStyle = style
                installPoiLayer(style)
                // Explicit Hero GPS marker, independent of MapLibre's optional location component.
                style.addSource(org.maplibre.android.style.sources.GeoJsonSource("qorz-hero-current-location-source",
                    org.maplibre.geojson.FeatureCollection.fromFeatures(emptyArray())))
                style.addLayer(org.maplibre.android.style.layers.CircleLayer("qorz-hero-location-accuracy", "qorz-hero-current-location-source")
                    .withProperties(
                        org.maplibre.android.style.layers.PropertyFactory.circleColor("#4285F4"),
                        org.maplibre.android.style.layers.PropertyFactory.circleRadius(17f),
                        org.maplibre.android.style.layers.PropertyFactory.circleOpacity(0.20f),
                        org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth(0f)))
                style.addLayer(org.maplibre.android.style.layers.CircleLayer("qorz-hero-location-dot", "qorz-hero-current-location-source")
                    .withProperties(
                        org.maplibre.android.style.layers.PropertyFactory.circleColor("#1A73E8"),
                        org.maplibre.android.style.layers.PropertyFactory.circleRadius(8f),
                        org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor("#FFFFFF"),
                        org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth(3f)))
                style.addSource(org.maplibre.android.style.sources.GeoJsonSource("qorz-navigation-route-source", org.maplibre.geojson.FeatureCollection.fromFeatures(emptyArray())))
                style.addLayer(org.maplibre.android.style.layers.LineLayer("qorz-navigation-route-line", "qorz-navigation-route-source")
                    .withProperties(
                        org.maplibre.android.style.layers.PropertyFactory.lineColor("#E76523"),
                        org.maplibre.android.style.layers.PropertyFactory.lineWidth(6f),
                        org.maplibre.android.style.layers.PropertyFactory.lineOpacity(0.95f),
                        org.maplibre.android.style.layers.PropertyFactory.lineCap("round"),
                        org.maplibre.android.style.layers.PropertyFactory.lineJoin("round")
                    )
                )
                configureMapCompass(map)
                map.cameraPosition = org.maplibre.android.camera.CameraPosition.Builder()
                    .target(currentLocation?.let { org.maplibre.android.geometry.LatLng(it.latitude, it.longitude) }
                        ?: org.maplibre.android.geometry.LatLng(12.9716, 77.5946))
                    .zoom(15.0).build()
                enableDriverCompass(style)
                mapReady = true
                mapError = ""
            }
        }
    }

    Column(Modifier.fillMaxSize().background(QorzSoftBackground), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                HeroSectionHeader(
                    title = QorzI18n.t("Your workday"),
                    subtitle = QorzI18n.t("Trips, earnings and live availability")
                )
            }
            HeroStatusPill(
                label = if (activeBooking != null) QorzI18n.t("ON TRIP") else if (online) QorzI18n.t("ONLINE") else QorzI18n.t("OFFLINE"),
                color = if (activeBooking != null || online) HeroDesign.Success else HeroDesign.Danger
            )
        }
        if (activeBooking != null) {
            val status = activeBooking.optString("status")
            val details = activeBooking.optJSONObject("booking_details") ?: JSONObject()
            val pickup = activeBooking.optString("pickup").ifBlank { details.optString("pickup", "—") }
            val drop = activeBooking.optString("dropoff").ifBlank { details.optString("dropoff", "—") }
            val customerName = activeBooking.optString("customer_name").ifBlank {
                details.optString("customer_name").ifBlank { details.optString("full_name").ifBlank { "Customer" } }
            }
            val vehicle = details.optString("vehicle_number").ifBlank { details.optString("vehicle_type").ifBlank { "Vehicle details updating" } }
            HeroSurfaceCard(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(QorzI18n.t("ACTIVE TRIP"), color = Ink, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                            Text(activeBooking.optString("booking_code", "QORZ Booking"), color = Muted, fontSize = 10.sp)
                        }
                        HeroStatusPill(label = status.replace("_", " ").uppercase(), color = HeroDesign.Success)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = androidx.compose.foundation.shape.CircleShape, color = Color(0xFFFFE8D4), modifier = Modifier.size(42.dp)) {
                            Box(contentAlignment = Alignment.Center) { Text("●", color = Orange, fontSize = 19.sp) }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(QorzI18n.t("CUSTOMER"), color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                            Text(customerName, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                        Text(QorzI18n.t(vehicle), color = Muted, fontSize = 10.sp, maxLines = 2)
                    }
                    HeroSurfaceCard {
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.Top) {
                                Text("●", color = HeroDesign.Success, fontSize = 17.sp)
                                Spacer(Modifier.width(9.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(QorzI18n.t("PICKUP LOCATION"), color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                    Text(pickup, color = Ink, fontSize = 12.sp, lineHeight = 16.sp)
                                }
                            }
                            details.optString("pickup_note").takeIf { it.isNotBlank() }?.let { note ->
                                Row(verticalAlignment = Alignment.Top) {
                                    Text(QorzI18n.t("NOTE"), color = Orange, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                                    Spacer(Modifier.width(9.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(QorzI18n.t("PICKUP NOTE / LANDMARK"), color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                        Text(note, color = Ink, fontSize = 12.sp, lineHeight = 16.sp)
                                    }
                                }
                            }
                            HorizontalDivider(color = HeroDesign.Line)
                            Row(verticalAlignment = Alignment.Top) {
                                Text("●", color = Orange, fontSize = 17.sp)
                                Spacer(Modifier.width(9.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(QorzI18n.t("DROP LOCATION"), color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                    Text(drop, color = Ink, fontSize = 12.sp, lineHeight = 16.sp)
                                }
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(QorzI18n.t("₹") + qorzRoundedFare(activeBooking.optDouble("estimated_fare", 0.0)), color = Orange, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold)
                        Spacer(Modifier.weight(1f))
                        HeroTripProgress(status)
                    }
                    if (status == "accepted") {
                        Button(onClick = { onTripAction("arrived") }, enabled = !tripActionBusy, modifier = Modifier.fillMaxWidth().height(48.dp), colors = ButtonDefaults.buttonColors(containerColor = Orange)) { Text(QorzI18n.t("REACHED LOCATION"), fontWeight = FontWeight.Bold) }
                    }
                    if (status == "driver_arrived") {
                        Text(QorzI18n.t("CUSTOMER OTP"), color = Ink, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                        OutlinedTextField(value = tripOtp, onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) onOtpChange(it) }, label = { Text(QorzI18n.t("Enter 4-digit OTP")) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                        Button(onClick = { onTripAction("start") }, enabled = !tripActionBusy && tripOtp.length == 4, modifier = Modifier.fillMaxWidth().height(48.dp), colors = ButtonDefaults.buttonColors(containerColor = Orange)) { Text(QorzI18n.t("VERIFY OTP & START TRIP"), fontWeight = FontWeight.Bold) }
                    }
                    if (status == "in_progress") {
                        Text(QorzI18n.t("In-app navigation is active. Follow the orange route and turn guidance above."), color = Muted, fontSize = 12.sp)
                        Button(onClick = { onTripAction("complete") }, enabled = !tripActionBusy, modifier = Modifier.fillMaxWidth().height(48.dp), colors = ButtonDefaults.buttonColors(containerColor = HeroDesign.Success)) { Text(QorzI18n.t(if (tripActionBusy) "CALCULATING FARE…" else "COMPLETE TRIP"), fontWeight = FontWeight.Bold) }
                    }
                    if (status in listOf("accepted", "driver_arrived", "in_progress")) {
                        OutlinedButton(onClick = { onTripAction("cancel") }, enabled = !tripActionBusy, modifier = Modifier.fillMaxWidth()) {
                            Text(QorzI18n.t("CANCEL BOOKING"), color = Color(0xFFB23A32), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().weight(if (activeBooking != null) 0.62f else 0.72f).heightIn(min = 190.dp).background(QorzPeach)) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = {
                    mapView.apply {
                        onCreate(null)
                        addOnDidFailLoadingMapListener { error ->
                            Log.e("MAP", "style failed", RuntimeException(error.ifBlank { "MapLibre map/style load failed" }))
                            mapReady = false
                            mapError = QorzI18n.t("Map failed to load. Check your internet connection and retry.")
                        }
                        // Use the same initializer for first load and retry so GPS,
                        // navigation and POI layers are installed consistently.
                        loadMapStyle()
                    }
                }
            )
            Column(Modifier.align(Alignment.TopEnd).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(onClick = { refreshMap() }, shape = RoundedCornerShape(21.dp), color = Color.White, shadowElevation = 2.dp, modifier = Modifier.size(42.dp).physicalButtonFeedback()) {
                    Box(contentAlignment = Alignment.Center) { Text(QorzI18n.t("⟳"), color = Color.Black, fontSize = 20.sp, fontWeight = FontWeight.Bold) }
                }
                Surface(onClick = { recenterMap() }, shape = RoundedCornerShape(21.dp), color = Color.White, shadowElevation = 2.dp, modifier = Modifier.size(42.dp).physicalButtonFeedback()) {
                    Box(contentAlignment = Alignment.Center) { Text(QorzI18n.t("◎"), color = Color.Black, fontSize = 20.sp, fontWeight = FontWeight.Bold) }
                }
            }
            if (activeBooking != null && navigationSummary.isNotBlank()) {
                Surface(Modifier.align(Alignment.TopStart).padding(12.dp), shape = RoundedCornerShape(12.dp), color = Color.White.copy(alpha = 0.96f), shadowElevation = 3.dp) {
                    Text(navigationSummary, Modifier.padding(horizontal = 12.dp, vertical = 9.dp), color = Ink, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (!mapReady) {
                Surface(Modifier.align(Alignment.TopStart).padding(12.dp), shape = RoundedCornerShape(12.dp), color = Color.White) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                        Text(if (mapError.isBlank()) QorzI18n.t("Loading map…") else mapError, color = Ink, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        if (mapError.isNotBlank()) TextButton(onClick = { loadMapStyle() }, modifier = Modifier.height(44.dp).physicalButtonFeedback(), shape = RoundedCornerShape(22.dp)) { Text(QorzI18n.t("RETRY"), color = Orange, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            }
            if (activeBooking == null) {
            Surface(onClick = onToggleOnline, shape = RoundedCornerShape(20.dp),
                color = if (online) Color(0xFF168A50) else Color(0xFFD83B36),
                shadowElevation = if (online) 4.dp else 2.dp,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp).size(width = 140.dp, height = 40.dp).physicalButtonFeedback()) {
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    Box(Modifier.size(7.dp).clip(RoundedCornerShape(50)).background(Color.White))
                    Spacer(Modifier.width(7.dp))
                    Text(if (online) "ONLINE" else "OFFLINE", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    if (poiLoading) { Spacer(Modifier.width(6.dp)); CircularProgressIndicator(Modifier.size(12.dp), color = Color.White, strokeWidth = 1.5.dp) }
                }
            }

            }        }

        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            PartnerStatCard(if (activeBooking != null) "ACTIVE TRIP" else "TODAY'S TRIPS", if (activeBooking != null) "1" else p.optInt("todayTrips", 0).toString(), Modifier.weight(1f).height(76.dp))
            PartnerStatCard("TODAY'S EARNINGS", "₹" + String.format("%.0f", p.optDouble("todayEarnings", 0.0)), Modifier.weight(1f).height(76.dp))
            PartnerStatCard("WALLET", "₹" + String.format("%.0f", p.optDouble("walletBalance", 0.0)), Modifier.weight(1f).height(76.dp))
        }
    }
}

@Composable
private fun PartnerStatCard(title: String, value: String, modifier: Modifier = Modifier) {
    HeroSurfaceCard(modifier = modifier) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(value, color = HeroDesign.Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(
                QorzI18n.t(title),
                color = HeroDesign.Muted,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 12.sp,
                maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PartnerRewardsContent(completedTrips:Int,loading:Boolean,error:String,onRefresh:()->Unit){
 val targets=listOf(1,10,25,50,100)
 Column(Modifier.fillMaxSize().background(QorzSoftBackground).verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
  HeroSectionHeader(title = QorzI18n.t("Rewards"), subtitle = QorzI18n.t("Track your completed-trip milestones"))
  if (loading) {
   HeroFeedbackPanel(
    title = QorzI18n.t("Loading rewards"),
    message = QorzI18n.t("Please wait while your reward milestones are retrieved."),
    loading = true
   )
   return@Column
  }
  Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(22.dp),colors=CardDefaults.cardColors(containerColor=Color.White),border=androidx.compose.foundation.BorderStroke(1.dp,Line),elevation=CardDefaults.cardElevation(0.dp)){
   Column(Modifier.fillMaxWidth().padding(22.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(9.dp)){
    Surface(Modifier.size(146.dp),shape=RoundedCornerShape(50),color=Color.White,border=androidx.compose.foundation.BorderStroke(9.dp,Orange)){Box(contentAlignment=Alignment.Center){if(loading)CircularProgressIndicator(color=Orange) else Text(completedTrips.toString(),color=Ink,fontSize=42.sp,fontWeight=FontWeight.ExtraBold)}}
    Text(QorzI18n.t("COMPLETED TRIPS"),color=Orange,fontSize=12.sp,fontWeight=FontWeight.ExtraBold)
    Text(QorzI18n.t("Your QORZ milestones"),color=Muted,fontSize=12.sp)
    TextButton(onClick=onRefresh,modifier=Modifier.height(44.dp).physicalButtonFeedback(),shape=RoundedCornerShape(22.dp)){Text(QorzI18n.t("REFRESH"),color=Orange)}
    if (error.isNotBlank()) {
      HeroFeedbackPanel(
       title = QorzI18n.t("Rewards could not be loaded"),
       message = error,
       isError = true,
       actionLabel = QorzI18n.t("RETRY"),
       onAction = onRefresh
      )
    }
   }
  }
  Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(20.dp),colors=CardDefaults.cardColors(containerColor=Color.White),border=androidx.compose.foundation.BorderStroke(1.dp,Line),elevation=CardDefaults.cardElevation(0.dp)){
   Column(Modifier.fillMaxWidth().padding(16.dp)){
    Text(QorzI18n.t("MILESTONES"),color=Ink,fontSize=16.sp,fontWeight=FontWeight.ExtraBold)
    targets.forEachIndexed{i,target->val unlocked=completedTrips>=target;Row(Modifier.fillMaxWidth().padding(vertical=14.dp),verticalAlignment=Alignment.CenterVertically){
     Surface(Modifier.size(38.dp),shape=RoundedCornerShape(50),color=if(unlocked)Color(0xFFE7F5EC) else Color(0xFFF0F1F2)){Box(contentAlignment=Alignment.Center){Text(if(unlocked)"✓" else "★",color=if(unlocked)Color(0xFF25815B) else Muted,fontSize=17.sp)}}
     Spacer(Modifier.width(12.dp));Column(Modifier.weight(1f)){Text(QorzI18n.t("$target completed trips"),color=Ink,fontSize=14.sp,fontWeight=FontWeight.Bold);Text(if(unlocked)"Milestone unlocked" else (target-completedTrips).coerceAtLeast(0).toString()+" trips remaining",color=Muted,fontSize=11.sp)}
     Text(if(unlocked)"UNLOCKED" else "IN PROGRESS",color=if(unlocked)Color(0xFF25815B) else Color(0xFF858B92),fontSize=9.sp,fontWeight=FontWeight.ExtraBold)
    };if(i!=targets.lastIndex)HorizontalDivider(color=Line)}
   }
  }
 }
}

@Composable
private fun PartnerTripsContent(data: JSONObject?, loading: Boolean, error: String, onRefresh: () -> Unit) {
    val all = data?.optJSONArray("trips")
    val trips = (0 until (all?.length() ?: 0)).mapNotNull { all?.optJSONObject(it) }
    val active = data?.optJSONArray("activeTrips")
    val activeTrips = (0 until (active?.length() ?: 0)).mapNotNull { active?.optJSONObject(it) }
    var selectedTrip by remember { mutableStateOf<JSONObject?>(null) }
    val formatter = DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a")
    fun localDate(raw: String): String = try {
        Instant.parse(raw).atZone(ZoneId.of("Asia/Kolkata")).format(formatter)
    } catch (_: Exception) {
        try { java.time.OffsetDateTime.parse(raw).atZoneSameInstant(ZoneId.of("Asia/Kolkata")).format(formatter) }
        catch (_: Exception) { raw.take(16).replace("T", " ") }
    }
    Column(Modifier.fillMaxSize().background(QorzSoftBackground).verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            HeroSectionHeader(
                title = QorzI18n.t("My Trips"),
                subtitle = QorzI18n.t("Review active and completed trips"),
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onRefresh, enabled = !loading, modifier = Modifier.height(44.dp).physicalButtonFeedback()) {
                if (loading) CircularProgressIndicator(Modifier.size(16.dp), color = Orange, strokeWidth = 2.dp)
                else Text(QorzI18n.t("REFRESH"), color = Orange, fontSize = 10.sp)
            }
        }
        if (loading && data == null) {
            HeroFeedbackPanel(
                title = QorzI18n.t("Loading your trips"),
                message = QorzI18n.t("Please wait while your latest trip history is retrieved."),
                loading = true
            )
        } else if (error.isNotBlank()) {
            HeroFeedbackPanel(
                title = QorzI18n.t("Trips could not be loaded"),
                message = error,
                isError = true,
                actionLabel = QorzI18n.t("RETRY"),
                onAction = onRefresh
            )
        }
        if (activeTrips.isNotEmpty()) {
            Text(QorzI18n.t("ACTIVE / ONGOING"), color = Orange, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
            activeTrips.forEach { trip ->
                Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Color.White),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Orange)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(trip.optString("booking_code", "QORZ TRIP"), Modifier.weight(1f), color = Ink, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                            Text(trip.optString("status").replace("_", " ").uppercase(), color = Color(0xFF168A50), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        }
                        Text(QorzI18n.t("Pickup · ") + trip.optString("pickup", "—"), color = Muted, fontSize = 11.sp, maxLines = 2)
                        Text(QorzI18n.t("Drop · ") + trip.optString("dropoff", "—"), color = Muted, fontSize = 11.sp, maxLines = 2)
                    }
                }
            }
        }
        if (!loading && error.isBlank() && trips.isEmpty() && activeTrips.isEmpty()) {
            HeroFeedbackPanel(
                title = QorzI18n.t("No trips yet"),
                message = QorzI18n.t("Your trip history will appear here.")
            )
        }
        trips.forEach { trip ->
            val completedAt = trip.optString("completedAt").ifBlank { trip.optString("created_at") }
            val details = trip.optJSONObject("booking_details") ?: JSONObject()
            val fare = trip.optDouble("payment_amount", trip.optDouble("estimated_fare", 0.0))
            Card(Modifier.fillMaxWidth().clickable { selectedTrip = trip }, shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = androidx.compose.foundation.BorderStroke(1.dp, Line), elevation = CardDefaults.cardElevation(0.dp)) {
                Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(trip.optString("booking_code", "TRIP"), Modifier.weight(1f), color = Ink, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                        Surface(shape = RoundedCornerShape(7.dp), color = Color(0xFFE7F5EC)) {
                            Text(QorzI18n.t("COMPLETED"), Modifier.padding(horizontal = 9.dp, vertical = 5.dp), color = Color(0xFF25815B), fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                    Text(QorzI18n.t("Pickup · ") + trip.optString("pickup").ifBlank { "—" }, color = Muted, fontSize = 12.sp, maxLines = 1)
                    Text(QorzI18n.t("Drop · ") + trip.optString("dropoff").ifBlank { "—" }, color = Muted, fontSize = 12.sp, maxLines = 1)
                    HorizontalDivider(color = Line)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(localDate(completedAt), Modifier.weight(1f), color = Muted, fontSize = 11.sp)
                        Text(QorzI18n.t("₹") + qorzDisplayAmount(fare), color = Ink, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    Text(QorzI18n.t("TAP TO VIEW FULL TRIP DETAILS"), color = Orange, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
    selectedTrip?.let { trip ->
        val details = trip.optJSONObject("booking_details") ?: JSONObject()
        val fare = trip.optDouble("payment_amount", trip.optDouble("estimated_fare", 0.0))
        val duration = details.optInt("travel_duration_minutes", 0)
        val actualKm = details.optDouble("actual_travelled_km", 0.0)
        val baseFare = details.optDouble("base_fare", 0.0)
        val distanceFare = details.optDouble("km_fare", 0.0)
        val waitingCharge = details.optDouble("waiting_charge", 0.0)
        val deduction = trip.optDouble("commissionDeductions", details.optDouble("commission_deduction", details.optDouble("wallet_deduction", 0.0)))
        val promotion = trip.optDouble("companyPromotionCredit", details.optDouble("company_promotion_credit", details.optDouble("promotion_wallet_credit", 0.0)))
        val paid = trip.optDouble("customer_paid_amount", trip.optDouble("payment_amount", fare))
        val startAt = details.optString("trip_started_at")
        val endAt = details.optString("trip_finished_at").ifBlank { trip.optString("completedAt") }
        AlertDialog(
            onDismissRequest = { selectedTrip = null },
            title = { Text(QorzI18n.t("Trip details · ") + trip.optString("booking_code"), color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(Modifier.heightIn(max = 500.dp).verticalScroll(androidx.compose.foundation.rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text(QorzI18n.t("PICKUP"), color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Text(trip.optString("pickup", "—"), color = Ink, fontSize = 13.sp)
                    Text(QorzI18n.t("DROP"), color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Text(trip.optString("dropoff", "—"), color = Ink, fontSize = 13.sp)
                    HorizontalDivider(color = Line)
                    tripDetailRow("Date & time", localDate(endAt))
                    tripDetailRow("Trip duration", if (duration > 0) "$duration min" else "Not recorded")
                    tripDetailRow("Travel distance", if (actualKm > 0) String.format(java.util.Locale.US, "%.2f km", actualKm) else "Not recorded")
                    tripDetailRow("Trip started", if (startAt.isNotBlank()) localDate(startAt) else "Not recorded")
                    HorizontalDivider(color = Line)
                    tripDetailRow("Base fare", "₹" + qorzDisplayAmount(baseFare))
                    tripDetailRow("Distance fare", "₹" + qorzDisplayAmount(distanceFare))
                    tripDetailRow("Waiting charge", "₹" + qorzDisplayAmount(waitingCharge))
                    tripDetailRow("Total trip fare", "₹" + qorzDisplayAmount(fare), true)
                    tripDetailRow("Customer paid", "₹" + qorzDisplayAmount(paid))
                    tripDetailRow("Wallet / commission deduction", "₹" + qorzDisplayAmount(deduction))
                    tripDetailRow("Company promotion credited", "₹" + qorzDisplayAmount(promotion))
                    Text(QorzI18n.t("Payment: ") + trip.optString("payment_method", details.optString("payment_mode", "—")) +
                        " · " + trip.optString("payment_status", "—"), color = Muted, fontSize = 10.sp)
                }
            },
            confirmButton = { TextButton(onClick = { selectedTrip = null }) { Text(QorzI18n.t("CLOSE"), color = Orange, fontWeight = FontWeight.Bold) } },
            containerColor = Color.White
        )
    }
}

@Composable
private fun tripDetailRow(label: String, value: String, highlight: Boolean = false) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = Muted, fontSize = 11.sp)
        Text(value, color = if (highlight) Orange else Ink, fontSize = 12.sp, fontWeight = if (highlight) FontWeight.ExtraBold else FontWeight.SemiBold)
    }
}


@Composable
private fun HeroProfileAvatar(photoUrl: String, initials: String, modifier: Modifier = Modifier, tint: Color = Orange) {
    val bitmap by produceState<android.graphics.Bitmap?>(initialValue = null, photoUrl) {
        value = if (photoUrl.isBlank()) null else withContext(Dispatchers.IO) {
            runCatching {
                val connection = URL(photoUrl).openConnection().apply { connectTimeout = 8000; readTimeout = 8000 }
                connection.getInputStream().use { BitmapFactory.decodeStream(it) }
            }.getOrNull()
        }
    }
    Box(modifier.clip(RoundedCornerShape(50)).background(Color.White), contentAlignment = Alignment.Center) {
        if (bitmap != null) Image(bitmap!!.asImageBitmap(), contentDescription = "Hero profile photo", modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(50)))
        else Text(initials, color = tint, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun PartnerAccountContent(p:JSONObject,onLogout:()->Unit,onProfileSave:suspend (String)->ApiResult,onProfilePhotoUploaded:()->Unit){
 val context=androidx.compose.ui.platform.LocalContext.current
 val prefs=context.getSharedPreferences("qorz_partner_preferences",Context.MODE_PRIVATE)
 var name by remember(p.optString("name")) { mutableStateOf(p.optString("name").ifBlank{"QORZ Hero"}) }
 var nameDraft by remember(name) { mutableStateOf(name) }
 var editingProfile by remember { mutableStateOf(false) }
 var savingProfile by remember { mutableStateOf(false) }
 var profileMessage by remember { mutableStateOf("") }
 val activity = context as MainActivity
 var phoneDraft by remember { mutableStateOf(p.optString("phone").replace("+91","").filter(Char::isDigit).takeLast(10)) }
 var emailDraft by remember { mutableStateOf(p.optString("email")) }
 var otpReqId by remember { mutableStateOf("") }
 var otpDraft by remember { mutableStateOf("") }
 var otpSent by remember { mutableStateOf(false) }
 var contactBusy by remember { mutableStateOf(false) }
 var contactMessage by remember { mutableStateOf("") }
 var bankHolder by remember(p.optString("bankAccountHolder")) { mutableStateOf(p.optString("bankAccountHolder")) }
 var bankAccountDraft by remember { mutableStateOf("") }
 var bankIfscDraft by remember(p.optString("bankIfsc")) { mutableStateOf(p.optString("bankIfsc")) }
 var bankBusy by remember { mutableStateOf(false) }
 var bankMessage by remember { mutableStateOf("") }
 var activationBusy by remember { mutableStateOf(false) }
 var activationMessage by remember { mutableStateOf("") }
 val activationDepositStatus = p.optString("firstActivationDepositStatus", "not_paid")
 val isSpareDriver = p.optString("partnerType").equals("spare_driver", true)
 val scope = rememberCoroutineScope()
 LaunchedEffect(Unit) {
  QorzActivationEvents.verifiedOrder.collect {
   if (!it.isNullOrBlank()) {
    activationMessage = "First recharge paid. ₹350 credited to your Hero wallet."
    onProfilePhotoUploaded()
   }
  }
 }
 val status=p.optString("approvalStatus","pending")
 val approved=status.equals("approved",true)||status.equals("verified",true)
 val activationAllowed = approved && p.optString("identityVerificationStatus") == "auto_approved" &&
   (isSpareDriver || p.optString("vehicleDocumentsStatus") == "approved")
 val profileDetails=p.optJSONObject("profileDetails") ?: JSONObject()
 val documentPaths=profileDetails.optJSONObject("document_paths") ?: JSONObject()
 val documentFields=(p.optJSONObject("documentReview") ?: JSONObject()).optJSONObject("fields") ?: JSONObject()
 val languages=listOf("English","ಕನ್ನಡ","हिन्दी","தமிழ்","తెలుగు")
 var language by remember { mutableStateOf(prefs.getString("language","English") ?: "English") }
 LaunchedEffect(language) { QorzI18n.language.value = language }
 var page by remember { mutableStateOf("home") }
 var ssOrigin by remember { mutableStateOf("") }
 var ssDestination by remember { mutableStateOf("") }
 var ssOriginLat by remember { mutableDoubleStateOf(Double.NaN) }
 var ssOriginLng by remember { mutableDoubleStateOf(Double.NaN) }
 var ssDestinationLat by remember { mutableDoubleStateOf(Double.NaN) }
 var ssDestinationLng by remember { mutableDoubleStateOf(Double.NaN) }
 var ssOriginSuggestions by remember { mutableStateOf(listOf<JSONObject>()) }
 var ssDestinationSuggestions by remember { mutableStateOf(listOf<JSONObject>()) }
 var ssOriginCity by remember { mutableStateOf("") }
 var ssDestinationCity by remember { mutableStateOf("") }
 var ssOriginAirport by remember { mutableStateOf(false) }
 var ssDestinationAirport by remember { mutableStateOf(false) }
 var ssOriginFocused by remember { mutableStateOf(false) }
 var ssDestinationFocused by remember { mutableStateOf(false) }
 var ssRouteKind by remember { mutableStateOf("outstation") }
 var ssDate by remember { mutableStateOf("") }
 var ssDeparture by remember { mutableStateOf("") }
 var ssArrival by remember { mutableStateOf("") }
 var ssFare by remember { mutableStateOf("") }
  var ssAcPreference by remember { mutableStateOf("Non-AC") } // Seat Sharing fare defaults to Non-AC
  var ssPlusSteps by remember { mutableIntStateOf(0) }
 var ssSeats by remember { mutableIntStateOf(0) }
 var ssRouteOptions by remember { mutableStateOf(listOf<JSONObject>()) }
 var ssSelectedRoute by remember { mutableIntStateOf(0) }
 var ssStops by remember { mutableStateOf(listOf<JSONObject>()) }
 var ssStopDraft by remember { mutableStateOf("") }
 var ssStopSuggestions by remember { mutableStateOf(listOf<JSONObject>()) }
 var ssStopSelected by remember { mutableStateOf<JSONObject?>(null) }
 var ssShowRouteDialog by remember { mutableStateOf(false) }
 var ssRouteConfirmed by remember { mutableStateOf(false) }
 var ssEditingTripId by remember { mutableStateOf("") }
 var ssTrips by remember { mutableStateOf(listOf<JSONObject>()) }
 var ssBusy by remember { mutableStateOf(false) }
 var ssMessage by remember { mutableStateOf("") }
 var ssPinTarget by remember { mutableStateOf("") }
 var ssRecent by remember { mutableStateOf(runCatching{ val a=org.json.JSONArray(prefs.getString("ss_recent_places","[]")); (0 until a.length()).mapNotNull{a.optJSONObject(it)} }.getOrDefault(emptyList())) }
 fun ssSaveRecent(item:JSONObject){ val label=item.optString("label"); if(label.isBlank())return; ssRecent=(listOf(item)+ssRecent.filter{it.optString("label")!=label}).take(6); prefs.edit().putString("ss_recent_places",org.json.JSONArray(ssRecent).toString()).apply() }
 fun ssApplyPlace(target:String,item:JSONObject){ ssSaveRecent(item); if(target=="origin"){ssOrigin=item.optString("label");ssOriginCity=item.optString("city");ssOriginAirport=item.optBoolean("airport");ssOriginLat=item.optDouble("lat");ssOriginLng=item.optDouble("lng");ssOriginSuggestions=emptyList();ssOriginFocused=false}else{ssDestination=item.optString("label");ssDestinationCity=item.optString("city");ssDestinationAirport=item.optBoolean("airport");ssDestinationLat=item.optDouble("lat");ssDestinationLng=item.optDouble("lng");ssDestinationSuggestions=emptyList();ssDestinationFocused=false}; ssRouteOptions=emptyList();ssRouteConfirmed=false }
 suspend fun ssReversePlace(lat:Double,lng:Double):JSONObject = withContext(Dispatchers.IO){
  val url="https://photon.komoot.io/reverse?lat="+lat+"&lon="+lng+"&lang=en"
  val c=URL(url).openConnection() as HttpURLConnection; c.connectTimeout=12000;c.readTimeout=15000;c.setRequestProperty("User-Agent","QORZ-Hero-Android/1.0 (support@qorz.in)")
  try{ val f=JSONObject(c.inputStream.bufferedReader().use{it.readText()}).optJSONArray("features")?.optJSONObject(0); val pr=f?.optJSONObject("properties")?:JSONObject()
   val name=pr.optString("name").ifBlank{pr.optString("street")}.ifBlank{"Pinned location"}
   val city=listOf("city","town","village","municipality","county","district").map{pr.optString(it)}.firstOrNull{it.isNotBlank()}?:""
   val label=listOf(name,city,pr.optString("state"),pr.optString("country")).filter{it.isNotBlank()}.distinct().joinToString(", ")
   JSONObject().put("label",label).put("name",name).put("city",city).put("lat",lat).put("lng",lng).put("airport",name.contains("airport",true))
  } finally{c.disconnect()}
 }
 val vehicleCapacity=when { p.optString("vehicleType").contains("auto",true)->3; p.optString("vehicleType").contains("hatch",true)||p.optString("vehicleType").contains("sedan",true)->4; listOf("ertiga","innova","suv","crysta").any{p.optString("vehicleType").contains(it,true)}->6; else->0 }
 suspend fun qorzSeatSharePlaceSearch(query:String):List<JSONObject> = withContext(Dispatchers.IO) {
  val url="https://photon.komoot.io/api/?q="+URLEncoder.encode(query,"UTF-8")+"&limit=8&lang=en"
  val connection=URL(url).openConnection() as HttpURLConnection
  connection.requestMethod="GET"
  connection.connectTimeout=12000;connection.readTimeout=15000
  connection.setRequestProperty("User-Agent","QORZ-Hero-Android/1.0 (support@qorz.in)")
  try {
   val code=connection.responseCode
   if(code !in 200..299) throw IllegalStateException("Place search service returned HTTP $code.")
   val features=JSONObject(connection.inputStream.bufferedReader().use{it.readText()}).optJSONArray("features") ?: org.json.JSONArray()
   (0 until features.length()).mapNotNull { i ->
    val feature=features.optJSONObject(i) ?: return@mapNotNull null
    val props=feature.optJSONObject("properties") ?: JSONObject()
    val coords=feature.optJSONObject("geometry")?.optJSONArray("coordinates") ?: return@mapNotNull null
    val name=props.optString("name").ifBlank{props.optString("street")}.ifBlank{query}
    val city=listOf("city","town","village","municipality","county","district").map{props.optString(it)}.firstOrNull{it.isNotBlank()} ?: ""
    val label=listOf(name,city,props.optString("state"),props.optString("country")).filter{it.isNotBlank()}.distinct().joinToString(", ")
    JSONObject().put("label",label).put("name",name).put("city",city).put("lat",coords.optDouble(1)).put("lng",coords.optDouble(0)).put("airport",props.optString("osm_value").contains("airport",true)||props.optString("type").contains("airport",true)||name.contains("airport",true))
   }
  } finally { connection.disconnect() }
 }
 LaunchedEffect(ssOrigin,ssOriginFocused) { ssOriginSuggestions=emptyList(); if(ssOriginFocused && ssOrigin.trim().length>=2){ kotlinx.coroutines.delay(350); runCatching{qorzSeatSharePlaceSearch(ssOrigin.trim())}.onSuccess{ssOriginSuggestions=it} } }
 LaunchedEffect(ssDestination,ssDestinationFocused) { ssDestinationSuggestions=emptyList(); if(ssDestinationFocused && ssDestination.trim().length>=2){ kotlinx.coroutines.delay(350); runCatching{qorzSeatSharePlaceSearch(ssDestination.trim())}.onSuccess{ssDestinationSuggestions=it} } }
 LaunchedEffect(ssStopDraft) { ssStopSuggestions=emptyList(); if(ssStopDraft.trim().length>=2 && ssStops.size<4){ kotlinx.coroutines.delay(350); runCatching{qorzSeatSharePlaceSearch(ssStopDraft.trim())}.onSuccess{ssStopSuggestions=it} } }
 fun inferSeatShareTripType(){ ssRouteKind=if(ssOriginAirport||ssDestinationAirport||(ssOriginCity.isNotBlank()&&ssDestinationCity.isNotBlank()&&ssOriginCity.equals(ssDestinationCity,true))) "city_airport" else "outstation" }
 LaunchedEffect(ssDate,ssDeparture,ssRouteOptions,ssSelectedRoute) {
  val selected=ssRouteOptions.getOrNull(ssSelectedRoute)
  val minutes=selected?.optDouble("duration_min",0.0) ?: 0.0
  ssArrival=runCatching {
   val start=java.time.LocalDateTime.parse(ssDate+"T"+ssDeparture)
   start.plusSeconds((minutes*60.0).toLong()).toLocalTime().toString().take(5)
  }.getOrDefault("")
 }
 LaunchedEffect(ssRouteOptions,ssSelectedRoute,ssRouteKind,ssAcPreference,ssDeparture) {
   val selected=ssRouteOptions.getOrNull(ssSelectedRoute)
   val distance=selected?.optDouble("distance_km",0.0) ?: 0.0
   val vehicle=p.optString("vehicleType").lowercase()
   val rate=when {
    ssRouteKind=="outstation" -> when { vehicle.contains("hatch")->15.0; vehicle.contains("sedan")->16.0; vehicle.contains("ertiga")||vehicle.contains("mpv")->18.0; vehicle.contains("crysta")||vehicle.contains("innova")||vehicle.contains("suv")->25.0; else->16.0 }
    vehicle.contains("auto") -> { val hour=ssDeparture.substringBefore(":").toIntOrNull() ?: 12; if(hour>=22||hour<5)27.0 else 18.0 }
    vehicle.contains("hatch")->if(ssAcPreference=="AC")22.0 else 18.0
    vehicle.contains("sedan")->if(ssAcPreference=="AC")24.0 else 20.0
    vehicle.contains("ertiga")||vehicle.contains("mpv")->if(ssAcPreference=="AC")25.0 else 22.0
    vehicle.contains("crysta")||vehicle.contains("innova")||vehicle.contains("suv")->if(ssAcPreference=="AC")28.0 else 26.0
    else->if(ssAcPreference=="AC")24.0 else 20.0
   }
   if(distance>0 && vehicleCapacity>0) {
    ssFare=String.format(java.util.Locale.US,"%.2f",distance*rate/vehicleCapacity)
    ssPlusSteps=0
   } else { ssFare=""; ssPlusSteps=0 }
  }
  LaunchedEffect(page) {
  if(page=="seat_share"){
   ssBusy=true
   val result=activity.authenticatedGet("/api/partner/native-seat-share")
   val rows=result.body.optJSONArray("trips")
   ssTrips=(0 until (rows?.length()?:0)).mapNotNull{rows?.optJSONObject(it)}
   if(!result.ok) ssMessage=result.message
   ssBusy=false
  }
 }
 val initials=name.trim().split(Regex("\\s+")).filter{it.isNotBlank()}.take(2).joinToString(""){it.take(1).uppercase()}.ifBlank{"Q"}
 fun dial(n:String){try{context.startActivity(Intent(Intent.ACTION_DIAL,Uri.parse("tel:$n")))}catch(_:Exception){Toast.makeText(context,QorzI18n.t("Unable to open phone app."),Toast.LENGTH_SHORT).show()}}
 @Composable fun header(title:String){
  Row(Modifier.fillMaxWidth().heightIn(min=56.dp).padding(vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
   Surface(onClick={page="home"},shape=RoundedCornerShape(13.dp),color=Color.White,border=androidx.compose.foundation.BorderStroke(1.dp,HeroDesign.Line)){
    Box(Modifier.size(42.dp),contentAlignment=Alignment.Center){Text(QorzI18n.t("‹"),color=HeroDesign.Orange,fontSize=27.sp,fontWeight=FontWeight.Medium)}
   }
   Spacer(Modifier.width(12.dp))
   HeroSectionHeader(title=QorzI18n.t(title),modifier=Modifier.weight(1f))
  }
 }
 @Composable fun detail(label:String,value:String){
  Column(Modifier.fillMaxWidth().padding(vertical=10.dp)){
   Text(QorzI18n.t(label).uppercase(),color=HeroDesign.Muted,fontSize=11.sp,fontWeight=FontWeight.Bold,letterSpacing=.6.sp)
   Spacer(Modifier.height(8.dp))
   Text(QorzI18n.t(value.ifBlank{"Not provided"}),color=HeroDesign.Ink,fontSize=15.sp,lineHeight=21.sp,fontWeight=FontWeight.Medium)
  }
  HorizontalDivider(color=HeroDesign.Line)
 }
 @Composable fun option(title:String,detail:String="",action:()->Unit,enabled:Boolean=true){
  Surface(
   onClick=action,enabled=enabled,modifier=Modifier.fillMaxWidth(),
   shape=RoundedCornerShape(HeroDesign.ControlRadius),color=Color.White,
   border=androidx.compose.foundation.BorderStroke(1.dp,HeroDesign.Line)
  ){
   Row(Modifier.fillMaxWidth().padding(horizontal=15.dp,vertical=14.dp),verticalAlignment=Alignment.CenterVertically){
    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){
     Text(QorzI18n.t(title),color=if(enabled)HeroDesign.Ink else HeroDesign.Muted,fontSize=13.sp,fontWeight=FontWeight.SemiBold)
     if(detail.isNotBlank())Text(QorzI18n.t(detail),color=HeroDesign.Muted,fontSize=11.sp,lineHeight=15.sp)
    }
    Text(if(enabled)"›" else QorzI18n.t("PENDING"),color=if(enabled)HeroDesign.Orange else HeroDesign.Muted,fontSize=if(enabled)22.sp else 9.sp,fontWeight=FontWeight.Bold)
   }
  }
 }
 @Composable fun card(content:@Composable ColumnScope.()->Unit){
  HeroSurfaceCard {
   Column(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=12.dp),content=content)
  }
 }
 Column(Modifier.fillMaxSize().background(QorzSoftBackground).verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
  when(page){
   "seat_share"->{
    if(ssPinTarget.isNotBlank()){
     val pinMapView=remember(ssPinTarget){ org.maplibre.android.MapLibre.getInstance(context); MapView(context) }
     var pinLat by remember(ssPinTarget){ mutableDoubleStateOf(if(ssPinTarget=="origin"&&ssOriginLat.isFinite())ssOriginLat else if(ssPinTarget=="destination"&&ssDestinationLat.isFinite())ssDestinationLat else activity.lastKnownLocationForPresence()?.latitude ?: 12.9716) }
     var pinLng by remember(ssPinTarget){ mutableDoubleStateOf(if(ssPinTarget=="origin"&&ssOriginLng.isFinite())ssOriginLng else if(ssPinTarget=="destination"&&ssDestinationLng.isFinite())ssDestinationLng else activity.lastKnownLocationForPresence()?.longitude ?: 77.5946) }
     DisposableEffect(pinMapView){ pinMapView.onCreate(null);pinMapView.onStart();pinMapView.onResume();pinMapView.getMapAsync{map->map.setStyle(org.maplibre.android.maps.Style.Builder().fromUri("https://tiles.openfreemap.org/styles/liberty"));map.cameraPosition=org.maplibre.android.camera.CameraPosition.Builder().target(org.maplibre.android.geometry.LatLng(pinLat,pinLng)).zoom(15.0).build();map.addOnCameraIdleListener{val t=map.cameraPosition.target;if(t!=null){pinLat=t.latitude;pinLng=t.longitude}}}; onDispose{pinMapView.onPause();pinMapView.onStop();pinMapView.onDestroy()} }
     androidx.compose.ui.window.Dialog(onDismissRequest={ssPinTarget=""}){
      Card(shape=RoundedCornerShape(24.dp),colors=CardDefaults.cardColors(containerColor=Color.White)){
       Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
        Text(QorzI18n.t(if(ssPinTarget=="origin")"Pin pickup location" else "Pin destination"),color=Ink,fontSize=18.sp,fontWeight=FontWeight.Bold)
        Text(QorzI18n.t("Move the map. The pin stays in the centre."),color=Muted,fontSize=12.sp)
        Box(Modifier.fillMaxWidth().height(340.dp).clip(RoundedCornerShape(18.dp))){
         AndroidView(factory={pinMapView},modifier=Modifier.fillMaxSize())
         Text("📍",Modifier.align(Alignment.Center).padding(bottom=28.dp),fontSize=36.sp)
        }
        Button(onClick={val target=ssPinTarget;scope.launch{ssBusy=true;runCatching{ssReversePlace(pinLat,pinLng)}.onSuccess{ssApplyPlace(target,it);ssPinTarget=""}.onFailure{ssMessage="Could not get this pin location name."};ssBusy=false}},enabled=!ssBusy,modifier=Modifier.fillMaxWidth().height(52.dp),shape=RoundedCornerShape(18.dp),colors=ButtonDefaults.buttonColors(containerColor=Orange)){Text(QorzI18n.t(if(ssBusy)"PLEASE WAIT…" else "CONFIRM PIN LOCATION"),color=Color.White,fontWeight=FontWeight.ExtraBold,maxLines=1)}
        TextButton(onClick={ssPinTarget=""},modifier=Modifier.fillMaxWidth()){Text(QorzI18n.t("CANCEL"),color=Ink,fontWeight=FontWeight.Bold)}
       }
      }
     }
    }
    header(if(ssEditingTripId.isBlank())"Announce Trip" else "Edit Announcement")
    card {
     Text(QorzI18n.t("YOUR VEHICLE"),color=Orange,fontSize=10.sp,fontWeight=FontWeight.ExtraBold)
     Text("${p.optString("vehicleType")}  ·  ${p.optString("vehicleNumber")}",color=Ink,fontSize=17.sp,fontWeight=FontWeight.Bold)
    }
    card {
     Text(QorzI18n.t("TRIP LOCATIONS"),color=Orange,fontSize=11.sp,fontWeight=FontWeight.ExtraBold)
    Column(verticalArrangement=Arrangement.spacedBy(5.dp)) {
     OutlinedTextField(value=ssOrigin,onValueChange={ssOrigin=it;ssOriginCity="";ssOriginLat=Double.NaN;ssOriginLng=Double.NaN;ssRouteOptions=emptyList();ssRouteConfirmed=false;ssOriginFocused=true},modifier=Modifier.fillMaxWidth().onFocusChanged{ssOriginFocused=it.isFocused},label={Text(QorzI18n.t("From location"))},placeholder={Text(QorzI18n.t("Search pickup location"))},singleLine=true,shape=RoundedCornerShape(16.dp),colors=OutlinedTextFieldDefaults.colors(focusedBorderColor=Orange,unfocusedBorderColor=Line,cursorColor=Orange))
     Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){TextButton(onClick={ssPinTarget="origin"}){Text("📍 " + QorzI18n.t("Pin location on map"),color=Orange,fontWeight=FontWeight.Bold,fontSize=12.sp)};TextButton(onClick={val loc=activity.lastKnownLocationForPresence();if(loc==null)ssMessage="Turn on GPS and wait for your location." else scope.launch{ssBusy=true;runCatching{ssReversePlace(loc.latitude,loc.longitude)}.onSuccess{ssApplyPlace("origin",it)}.onFailure{ssMessage="Could not get current location name."};ssBusy=false}}){Text(QorzI18n.t("Use current location"),color=Orange,fontWeight=FontWeight.Bold,fontSize=12.sp)}}
     if(ssOriginFocused && ssOrigin.trim().length<2 && ssRecent.isNotEmpty()) Surface(shape=RoundedCornerShape(16.dp),color=Color.White,shadowElevation=8.dp,border=androidx.compose.foundation.BorderStroke(1.dp,Line)){ Column { Text(QorzI18n.t("RECENT SEARCHES"),Modifier.padding(start=14.dp,top=10.dp),color=Orange,fontSize=10.sp,fontWeight=FontWeight.ExtraBold); ssRecent.forEach { item -> Text("↺  "+item.optString("label"),Modifier.fillMaxWidth().clickable{ssApplyPlace("origin",item)}.padding(14.dp),color=Ink,fontSize=13.sp);HorizontalDivider(color=Line) } } }
     if(ssOriginSuggestions.isNotEmpty() && ssOriginFocused) Surface(shape=RoundedCornerShape(16.dp),color=Color.White,shadowElevation=8.dp,border=androidx.compose.foundation.BorderStroke(1.dp,Line)){ Column { ssOriginSuggestions.forEach { item -> Text(item.optString("label"),Modifier.fillMaxWidth().clickable{ssApplyPlace("origin",item)}.padding(14.dp),color=Ink,fontSize=13.sp);HorizontalDivider(color=Line) } } }
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Center){Surface(onClick={val t1=ssOrigin;val t2=ssOriginCity;val t3=ssOriginAirport;val t4=ssOriginLat;val t5=ssOriginLng;ssOrigin=ssDestination;ssOriginCity=ssDestinationCity;ssOriginAirport=ssDestinationAirport;ssOriginLat=ssDestinationLat;ssOriginLng=ssDestinationLng;ssDestination=t1;ssDestinationCity=t2;ssDestinationAirport=t3;ssDestinationLat=t4;ssDestinationLng=t5;ssRouteOptions=emptyList();ssRouteConfirmed=false},shape=RoundedCornerShape(50),color=QorzPeach,border=androidx.compose.foundation.BorderStroke(1.dp,Orange)){Text("⇅  " + QorzI18n.t("Swap"),Modifier.padding(horizontal=16.dp,vertical=7.dp),color=Orange,fontWeight=FontWeight.Bold,fontSize=12.sp)}}
    Column(verticalArrangement=Arrangement.spacedBy(5.dp)) {
     OutlinedTextField(value=ssDestination,onValueChange={ssDestination=it;ssDestinationCity="";ssDestinationLat=Double.NaN;ssDestinationLng=Double.NaN;ssRouteOptions=emptyList();ssRouteConfirmed=false;ssDestinationFocused=true},modifier=Modifier.fillMaxWidth().onFocusChanged{ssDestinationFocused=it.isFocused},label={Text(QorzI18n.t("Destination"))},placeholder={Text(QorzI18n.t("Search destination"))},singleLine=true,shape=RoundedCornerShape(16.dp),colors=OutlinedTextFieldDefaults.colors(focusedBorderColor=Orange,unfocusedBorderColor=Line,cursorColor=Orange))
     Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Start){TextButton(onClick={ssPinTarget="destination"}){Text("📍 " + QorzI18n.t("Pin location on map"),color=Orange,fontWeight=FontWeight.Bold,fontSize=12.sp)}}
     if(ssDestinationFocused && ssDestination.trim().length<2 && ssRecent.isNotEmpty()) Surface(shape=RoundedCornerShape(16.dp),color=Color.White,shadowElevation=8.dp,border=androidx.compose.foundation.BorderStroke(1.dp,Line)){ Column { Text(QorzI18n.t("RECENT SEARCHES"),Modifier.padding(start=14.dp,top=10.dp),color=Orange,fontSize=10.sp,fontWeight=FontWeight.ExtraBold); ssRecent.forEach { item -> Text("↺  "+item.optString("label"),Modifier.fillMaxWidth().clickable{ssApplyPlace("destination",item)}.padding(14.dp),color=Ink,fontSize=13.sp);HorizontalDivider(color=Line) } } }
     if(ssDestinationSuggestions.isNotEmpty() && ssDestinationFocused) Surface(shape=RoundedCornerShape(16.dp),color=Color.White,shadowElevation=8.dp,border=androidx.compose.foundation.BorderStroke(1.dp,Line)){ Column { ssDestinationSuggestions.forEach { item -> Text(item.optString("label"),Modifier.fillMaxWidth().clickable{ssApplyPlace("destination",item)}.padding(14.dp),color=Ink,fontSize=13.sp);HorizontalDivider(color=Line) } } }
    }
    Button(onClick={
     scope.launch{
      ssBusy=true;ssRouteConfirmed=false;ssMessage="Finding route options…";ssRouteOptions=emptyList()
      try{
       val geo=withContext(Dispatchers.IO){
        suspend fun find(q:String,lat:Double,lng:Double):JSONObject {
         if(lat.isFinite() && lng.isFinite() && lat in -90.0..90.0 && lng in -180.0..180.0 && (lat!=0.0 || lng!=0.0)) return JSONObject().put("label",q).put("lng",lng).put("lat",lat)
         val match=qorzSeatSharePlaceSearch(q).firstOrNull() ?: error("No map suggestion found for \"$q\". Choose a location from the suggestions.")
         val foundLat=match.optDouble("lat",Double.NaN);val foundLng=match.optDouble("lng",Double.NaN)
         if(!foundLat.isFinite()||!foundLng.isFinite()||(foundLat==0.0&&foundLng==0.0)) error("Could not get map coordinates for \"$q\". Choose another suggestion.")
         return JSONObject().put("label",match.optString("label",q)).put("lng",foundLng).put("lat",foundLat)
        }
        val a=find(ssOrigin,ssOriginLat,ssOriginLng);val b=find(ssDestination,ssDestinationLat,ssDestinationLng)
        val coord=java.util.Locale.US
        val url="https://router.project-osrm.org/route/v1/driving/"+String.format(coord,"%.6f,%.6f;%.6f,%.6f",a.getDouble("lng"),a.getDouble("lat"),b.getDouble("lng"),b.getDouble("lat"))+"?alternatives=3&overview=full&geometries=geojson&steps=false"
        val connection=(java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
         requestMethod="GET";connectTimeout=12000;readTimeout=20000
         setRequestProperty("User-Agent","QORZ-Hero-Android/1.0 (support@qorz.in)")
         setRequestProperty("Accept","application/json")
        }
        val root=try {
         val code=connection.responseCode
         val stream=if(code in 200..299) connection.inputStream else connection.errorStream
         val body=stream?.bufferedReader()?.use{it.readText()} ?: ""
         if(code !in 200..299) error("Route service returned HTTP $code. Please try again.")
         JSONObject(body)
        } finally { connection.disconnect() }
        val routeCode=root.optString("code")
        if(routeCode!="Ok") error(root.optString("message").ifBlank{"No drivable route found between these locations. Check the selected map locations."})
        val routes=root.optJSONArray("routes")?:org.json.JSONArray()
        if(routes.length()==0) error("No drivable route found. Select a nearby map suggestion and try again.")
        val options=(0 until routes.length()).mapNotNull{idx->
         val r=routes.optJSONObject(idx) ?: return@mapNotNull null
         val geometry=r.optJSONObject("geometry")?.optJSONArray("coordinates") ?: return@mapNotNull null
         if(geometry.length()<2) return@mapNotNull null
         JSONObject().put("distance_km",r.optDouble("distance")/1000.0).put("duration_min",r.optDouble("duration")/60.0).put("geometry",geometry)
        }
        if(options.isEmpty()) error("Route service returned no usable route geometry. Please try again.")
        Triple(a,b,options)
       }
       ssOriginLat=geo.first.optDouble("lat");ssOriginLng=geo.first.optDouble("lng");ssDestinationLat=geo.second.optDouble("lat");ssDestinationLng=geo.second.optDouble("lng")
       ssRouteOptions=geo.third;ssSelectedRoute=0;ssShowRouteDialog=ssRouteOptions.isNotEmpty()
       ssMessage=if(ssRouteOptions.isEmpty())"No route option found. Check both locations." else "${ssRouteOptions.size} route option(s) found. Confirm your route on the map."
      }catch(e:Exception){ssMessage=e.message?: "Could not find route options."}
      ssBusy=false
     }
    },enabled=!ssBusy&&ssOrigin.isNotBlank()&&ssDestination.isNotBlank(),modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=Orange)){Text(QorzI18n.t(if(ssBusy)"SEARCHING…" else "SELECT ROUTES"),color=Color.White,fontWeight=FontWeight.ExtraBold,maxLines=1)}
     if(ssMessage.isNotBlank()) Text(ssMessage,color=if(ssMessage.contains("found",true)||ssMessage.contains("route option",true))Color(0xFF2E7D32) else Color(0xFFB3261E),fontSize=12.sp,lineHeight=16.sp)
    }
    if(ssShowRouteDialog) androidx.compose.ui.window.Dialog(onDismissRequest={ssShowRouteDialog=false}){
     Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(22.dp),colors=CardDefaults.cardColors(containerColor=Color.White),elevation=CardDefaults.cardElevation(16.dp)){
      Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
       Text(QorzI18n.t("Confirm route direction"),color=Ink,fontSize=18.sp,fontWeight=FontWeight.Bold)
       Text("$ssOrigin → $ssDestination",color=Muted,fontSize=12.sp)
       val mapRoute=ssRouteOptions.getOrNull(ssSelectedRoute)
       Text("Route ${ssSelectedRoute+1} · ${"%.1f".format(mapRoute?.optDouble("distance_km")?:0.0)} km",color=Orange,fontWeight=FontWeight.Bold)
       androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(150.dp)){
        val coords=mapRoute?.optJSONArray("geometry")?:org.json.JSONArray()
        if(coords.length()>1){
         val xs=(0 until coords.length()).mapNotNull{coords.optJSONArray(it)?.optDouble(0)};val ys=(0 until coords.length()).mapNotNull{coords.optJSONArray(it)?.optDouble(1)}
         if(xs.isNotEmpty()&&ys.isNotEmpty()){val minX=xs.minOrNull()?:0.0;val maxX=xs.maxOrNull()?:1.0;val minY=ys.minOrNull()?:0.0;val maxY=ys.maxOrNull()?:1.0;val dx=(maxX-minX).coerceAtLeast(0.000001);val dy=(maxY-minY).coerceAtLeast(0.000001);val pts=(0 until coords.length()).mapNotNull{i->coords.optJSONArray(i)?.let{androidx.compose.ui.geometry.Offset(((it.optDouble(0)-minX)/dx*size.width).toFloat(),(size.height-(it.optDouble(1)-minY)/dy*size.height).toFloat())}};for(j in 1 until pts.size)drawLine(Orange,pts[j-1],pts[j],strokeWidth=6f,cap=androidx.compose.ui.graphics.StrokeCap.Round);if(pts.isNotEmpty()){drawCircle(Color(0xFF219653),9f,pts.first());drawCircle(Color(0xFFD94B3D),9f,pts.last())}}
        }
       }
       Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
        TextButton(onClick={ssSelectedRoute=(ssSelectedRoute-1).coerceAtLeast(0)}){Text(QorzI18n.t("Previous"))}
        Text("${ssSelectedRoute+1} / ${ssRouteOptions.size}",color=Muted)
        TextButton(onClick={ssSelectedRoute=(ssSelectedRoute+1).coerceAtMost(ssRouteOptions.lastIndex)}){Text(QorzI18n.t("Next"))}
       }
       Button(onClick={ssShowRouteDialog=false;inferSeatShareTripType();ssRouteConfirmed=true},modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=Orange)){Text(QorzI18n.t("CONFIRM ROUTE"),color=Color.White)}
      }
     }
    }
    if(ssRouteConfirmed) {
     card {
    Surface(shape=RoundedCornerShape(16.dp),color=Color(0xFFFFF2E8),border=androidx.compose.foundation.BorderStroke(1.dp,Color(0xFFFFD9C2))) {
     Row(Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically) {
      Column(Modifier.weight(1f)) { Text(QorzI18n.t("TRIP TYPE · AUTO DETECTED"),color=Color(0xFFB85A20),fontSize=10.sp,fontWeight=FontWeight.ExtraBold); Text(QorzI18n.t(if(ssRouteKind=="outstation")"Outstation" else if(ssOriginAirport||ssDestinationAirport)"Airport" else "City"),color=Ink,fontSize=17.sp,fontWeight=FontWeight.Bold) }
      Text("✓",color=Color(0xFFB85A20),fontSize=22.sp,fontWeight=FontWeight.ExtraBold)
     }
    }
        }
    card {
     Text(QorzI18n.t("Seats you want to offer on QORZ"),color=Ink,fontWeight=FontWeight.Bold,fontSize=13.sp)
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
     Text(QorzI18n.t("Available seats"),Modifier.weight(1f),color=Ink,fontWeight=FontWeight.SemiBold)
     OutlinedButton(onClick={ssSeats=(ssSeats-1).coerceAtLeast(0)},enabled=ssSeats>1){Text("−")}
     OutlinedTextField(value=ssSeats.toString(),onValueChange={v->v.toIntOrNull()?.let{ssSeats=it.coerceIn(0,vehicleCapacity.coerceAtLeast(1))}},modifier=Modifier.width(72.dp),singleLine=true)
     OutlinedButton(onClick={ssSeats=(ssSeats+1).coerceAtMost(vehicleCapacity)},enabled=ssSeats<vehicleCapacity){Text("+")}
    }
    Text(QorzI18n.t("Driver seat excluded. Select only the seats you want customers to book."),color=Muted,fontSize=11.sp,lineHeight=15.sp)
    }
    card {
    Text(QorzI18n.t("PLANNED PICKUP STOPS"),color=Orange,fontSize=11.sp,fontWeight=FontWeight.ExtraBold)
    OutlinedTextField(value=ssStopDraft,onValueChange={ssStopDraft=it;ssStopSelected=null},modifier=Modifier.fillMaxWidth(),label={Text(QorzI18n.t("Enter stop location"))},singleLine=true)
    if(ssStopSuggestions.isNotEmpty()&&ssStops.size<4) Surface(shape=RoundedCornerShape(14.dp),color=Color.White,shadowElevation=8.dp,border=androidx.compose.foundation.BorderStroke(1.dp,Line)){Column{ssStopSuggestions.forEach{item->Text(item.optString("label"),Modifier.fillMaxWidth().clickable{ssStopSelected=JSONObject(item.toString());ssStopDraft=item.optString("label");ssStopSuggestions=emptyList()}.padding(13.dp),color=Ink,fontSize=13.sp);HorizontalDivider(color=Line)}}}
    Button(onClick={
     if(ssStops.size>=4) ssMessage="You can add up to four stops."
     else if(ssStopSelected==null) ssMessage="Choose a stop from the suggestions."
     else { ssStops=ssStops+JSONObject(ssStopSelected.toString()).put("id",java.util.UUID.randomUUID().toString());ssStopDraft="";ssStopSelected=null;ssStopSuggestions=emptyList();ssMessage="Stop added." }
    },enabled=ssStopSelected!=null&&!ssBusy&&ssStops.size<4,modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=Orange)){Text(QorzI18n.t(if(ssStops.size>=4)"MAX 4 STOPS" else "ADD STOP"))}
    ssStops.forEachIndexed{idx,stop->
     Row(Modifier.fillMaxWidth().padding(vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
      Text("Stop ${idx+1} · ${stop.optString("label")}",Modifier.weight(1f),color=Ink,fontSize=13.sp)
      TextButton(onClick={ssStops=ssStops.toMutableList().also{it.removeAt(idx)}}){Text(QorzI18n.t("Remove"),color=Color(0xFFB23A32))}
     }
    }
    }
    card {
     Text(QorzI18n.t("DEPARTURE DATE & TIME"),color=Orange,fontSize=11.sp,fontWeight=FontWeight.ExtraBold)
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
     OutlinedButton(onClick={val now=java.util.Calendar.getInstance();android.app.DatePickerDialog(context,{_,y,m,d->ssDate="%04d-%02d-%02d".format(y,m+1,d)},now.get(1),now.get(2),now.get(5)).show()},modifier=Modifier.weight(1f)){Text(if(ssDate.isBlank())"Travel date" else ssDate,maxLines=1)}
     OutlinedButton(onClick={val now=java.util.Calendar.getInstance();android.app.TimePickerDialog(context,{_,h,m->ssDeparture="%02d:%02d".format(h,m)},now.get(11),now.get(12),false).show()},modifier=Modifier.weight(1f)){Text(if(ssDeparture.isBlank())"Departure" else ssDeparture,maxLines=1)}
    }
    Text(if(ssArrival.isBlank())QorzI18n.t("Estimated arrival will be calculated from the selected route") else QorzI18n.t("Estimated arrival · ") + ssArrival,color=Muted,fontSize=12.sp)
    if(ssRouteKind=="city_airport") {
     Text(QorzI18n.t("AC PREFERENCE"),color=Orange,fontSize=11.sp,fontWeight=FontWeight.ExtraBold)
     Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
      listOf("Non-AC","AC").forEach { choice -> FilterChip(selected=ssAcPreference==choice,onClick={ssAcPreference=choice},label={Text(choice)}) }
     }
    }
    }
    card {
    val fareValue=ssFare.toDoubleOrNull() ?: 0.0
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
     Text(QorzI18n.t("Fare / seat"),color=Ink,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f))
     OutlinedButton(onClick={ssFare=String.format(java.util.Locale.US,"%.2f",(fareValue-10.0).coerceAtLeast(0.01))},enabled=fareValue>0.01){Text("− ₹10")}
     OutlinedTextField(value=ssFare,onValueChange={ssFare=it.filter{ch->ch.isDigit()||ch==46.toChar()}.take(9)},modifier=Modifier.width(112.dp),singleLine=true,label={Text(QorzI18n.t("₹ / seat"))})
     OutlinedButton(onClick={if(ssPlusSteps<5 && fareValue>0){ssFare=String.format(java.util.Locale.US,"%.2f",fareValue+10.0);ssPlusSteps++}},enabled=fareValue>0 && ssPlusSteps<5){Text("+ ₹10")}
    }
    Text(QorzI18n.t("Base rate uses Book a Cab per-km pricing divided by full vehicle capacity. Plus: maximum 5 × ₹10. Minus: unlimited ₹10 steps."),color=Muted,fontSize=11.sp,lineHeight=15.sp)
    }
     Button(onClick={
     val route=ssRouteOptions.getOrNull(ssSelectedRoute)
     val dateTime=runCatching{java.time.LocalDateTime.parse(ssDate+"T"+ssDeparture).atZone(java.time.ZoneId.systemDefault()).toInstant().toString()}.getOrNull()
     val arrival=runCatching{java.time.LocalDateTime.parse(ssDate+"T"+ssArrival).atZone(java.time.ZoneId.systemDefault()).toInstant().toString()}.getOrNull()
     when{
      vehicleCapacity==0->ssMessage="Your registered vehicle is not eligible for Seat Sharing."
      ssSeats<1->ssMessage="Choose at least one seat to offer on QORZ."
      route==null||!ssRouteConfirmed->ssMessage="Select and confirm your route on the map first."
      dateTime==null||arrival==null||arrival<=dateTime->ssMessage="Select valid departure and arrival times."
      ssFare.toDoubleOrNull()==null||ssFare.toDouble()<=0->ssMessage="Select a route to calculate the fare per seat."
      else->{
       ssBusy=true
       scope.launch{
        try{
         val geometry=route.optJSONArray("geometry")?:org.json.JSONArray()
         val sortedStops=ssStops.map{JSONObject(it.toString())}.sortedBy{stop->
          val lat=stop.optDouble("lat",Double.NaN);val lng=stop.optDouble("lng",Double.NaN)
          if(!lat.isFinite()||!lng.isFinite()) Int.MAX_VALUE else {
           var nearest=Double.MAX_VALUE;var nearestIndex=Int.MAX_VALUE
           for(i in 0 until geometry.length()){
            val point=geometry.optJSONArray(i)?:continue
            val dx=point.optDouble(0)-lng;val dy=point.optDouble(1)-lat
            val score=dx*dx+dy*dy
            if(score<nearest){nearest=score;nearestIndex=i}
           }
           nearestIndex
          }
         }
         val options=org.json.JSONArray().apply{ssRouteOptions.forEachIndexed{index,item->put(JSONObject().put("route_number",index+1).put("distance_km",item.optDouble("distance_km")).put("duration_min",item.optDouble("duration_min")).put("geometry",item.optJSONArray("geometry")))}}
         val payload=JSONObject().put("action",if(ssEditingTripId.isBlank())"announce" else "edit").put("trip_id",ssEditingTripId).put("pickup",ssOrigin).put("dropoff",ssDestination).put("route_kind",ssRouteKind).put("departure_at",dateTime).put("arrival_at",arrival).put("total_seats",ssSeats).put("fare_per_seat",ssFare.toDouble()).put("route_distance_km",route.optDouble("distance_km")).put("ac_preference",ssAcPreference).put("origin_lat",ssOriginLat).put("origin_lng",ssOriginLng).put("destination_lat",ssDestinationLat).put("destination_lng",ssDestinationLng).put("route_geometry",route.optJSONArray("geometry")).put("route_options",options).put("pickup_stops",org.json.JSONArray(sortedStops)).put("route_city",ssOrigin.substringAfterLast(",").trim())
         val confirm=android.app.AlertDialog.Builder(context).setTitle(QorzI18n.t("Confirm Announcement")).setMessage("Announce ${ssOrigin} → ${ssDestination}?\n${ssSeats} passenger seats · ₹${ssFare} per seat\nDeparture $ssDeparture · Arrival $ssArrival\n${ssStops.size} pickup stop(s)").setNegativeButton(QorzI18n.t("Review"),null).setPositiveButton(QorzI18n.t(if(ssEditingTripId.isBlank())"Confirm & Announce" else "Save Changes")){_,_->scope.launch{val result=activity.authenticatedPost("/api/partner/native-seat-share",payload);if(result.ok){ssMessage=if(ssEditingTripId.isBlank())"Trip announced successfully." else "Announcement updated.";ssEditingTripId="";val list=activity.authenticatedGet("/api/partner/native-seat-share");val rows=list.body.optJSONArray("trips");ssTrips=(0 until (rows?.length()?:0)).mapNotNull{rows?.optJSONObject(it)}}else ssMessage=result.message;ssBusy=false}}.create()
         confirm.show()
        }catch(e:Exception){ssMessage=e.message?:"Could not prepare trip.";ssBusy=false}
       }
      }
     }
    },enabled=!ssBusy&&vehicleCapacity>0&&ssRouteConfirmed,modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=Orange)){Text(QorzI18n.t(if(ssBusy)"SAVING…" else "ANNOUNCE TRIP"),color=Color.White,fontWeight=FontWeight.Bold)}
    if(ssMessage.isNotBlank())Text(ssMessage,color=Muted,fontSize=12.sp)
    }
     Text(QorzI18n.t("MY ANNOUNCES"),color=Orange,fontSize=11.sp,fontWeight=FontWeight.ExtraBold)
    ssTrips.filter{it.optString("status")=="published"}.forEach{trip->
     Surface(Modifier.fillMaxWidth(),shape=RoundedCornerShape(14.dp),color=Color.White,border=androidx.compose.foundation.BorderStroke(1.dp,Line)){
      Column(Modifier.padding(12.dp)){
       Text("${trip.optString("pickup")} → ${trip.optString("dropoff")}",color=Ink,fontWeight=FontWeight.Bold)
       Text("${trip.optString("departure_at").replace("T"," ").take(16)} · ${trip.optInt("available_seats")} / ${trip.optInt("total_seats")} seats available",color=Muted,fontSize=11.sp)
       val actionsAllowed=runCatching{java.time.Instant.parse(trip.optString("departure_at")).toEpochMilli()-System.currentTimeMillis()>30*60*1000L}.getOrDefault(false)
       Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End,verticalAlignment=Alignment.CenterVertically){
        TextButton(enabled=!ssBusy,onClick={
         ssEditingTripId=trip.optString("id");ssOrigin=trip.optString("pickup");ssDestination=trip.optString("dropoff");ssRouteKind=trip.optString("route_kind","outstation")
         ssOriginLat=trip.optDouble("origin_lat",Double.NaN);ssOriginLng=trip.optDouble("origin_lng",Double.NaN);ssDestinationLat=trip.optDouble("destination_lat",Double.NaN);ssDestinationLng=trip.optDouble("destination_lng",Double.NaN)
         val ro=trip.optJSONArray("route_options")?:org.json.JSONArray();ssRouteOptions=(0 until ro.length()).mapNotNull{ro.optJSONObject(it)};ssSelectedRoute=0
         val geom=trip.optJSONArray("route_geometry");if(ssRouteOptions.isEmpty()&&geom!=null)ssRouteOptions=listOf(JSONObject().put("distance_km",trip.optDouble("route_distance_km")).put("geometry",geom))
         val stops=trip.optJSONArray("pickup_stops")?:org.json.JSONArray();ssStops=(0 until stops.length()).mapNotNull{stops.optJSONObject(it)}
         ssSeats=trip.optInt("total_seats",1).coerceIn(1,vehicleCapacity.coerceAtLeast(1));ssFare=trip.optString("fare_per_seat")
         val dep=java.time.Instant.parse(trip.optString("departure_at")).atZone(java.time.ZoneId.systemDefault());val arr=java.time.Instant.parse(trip.optString("arrival_at")).atZone(java.time.ZoneId.systemDefault())
         ssDate=dep.toLocalDate().toString();ssDeparture=dep.toLocalTime().toString().take(5);ssArrival=arr.toLocalTime().toString().take(5)
         page="seat_share"
        }){Text(QorzI18n.t("EDIT"),color=Orange,fontWeight=FontWeight.Bold)}
        TextButton(enabled=!ssBusy,onClick={
         android.app.AlertDialog.Builder(context).setTitle("Delete announcement?")
          .setMessage("This trip will be removed from your active announcements. Customers will no longer be able to book it.")
          .setNegativeButton("KEEP",null).setPositiveButton("DELETE"){_,_->scope.launch{
           ssBusy=true
           val result=activity.authenticatedPost("/api/partner/native-seat-share",JSONObject().put("action","delete").put("trip_id",trip.optString("id")))
           if(result.ok){ssTrips=ssTrips.filterNot{it.optString("id")==trip.optString("id")};ssMessage="Announcement deleted."}else ssMessage=result.message
           ssBusy=false
          }}.show()
        }){Text(QorzI18n.t("DELETE"),color=Color(0xFFB3261E),fontWeight=FontWeight.Bold)}
       }
      }
     }
    }
   }
   "profile"->{
    header("Profile Details")
    card {
     Row(verticalAlignment=Alignment.CenterVertically){Surface(Modifier.size(58.dp),shape=RoundedCornerShape(50),color=Color.White,border=androidx.compose.foundation.BorderStroke(3.dp,Orange)){HeroProfileAvatar(p.optString("profilePhotoUrl"),initials,Modifier.fillMaxSize())};Spacer(Modifier.width(12.dp));Column{Text(name,color=Ink,fontSize=17.sp,fontWeight=FontWeight.Bold);Text(if(approved)QorzI18n.t("Verified Partner") else QorzI18n.t("Verification:")+ " " + QorzI18n.t(status.uppercase()),color=Muted,fontSize=12.sp)}}
     Spacer(Modifier.height(12.dp));detail("Full name",name);detail("Mobile number","+91 "+p.optString("phone"));detail("Email address",p.optString("email"));detail("Partner type",p.optString("partnerType"));detail("Account status",status.uppercase())
    }
    Text(QorzI18n.t("Profile name can only be changed by QORZ Admin. Contact support if a correction is needed."),color=Muted,fontSize=11.sp,lineHeight=16.sp)
    Text(QorzI18n.t("Mobile number changes require WhatsApp OTP verification. Email is optional."),color=Muted,fontSize=11.sp,lineHeight=16.sp)
    OutlinedTextField(value=phoneDraft,onValueChange={phoneDraft=it.filter(Char::isDigit).take(10);contactMessage=""},modifier=Modifier.fillMaxWidth(),label={Text(QorzI18n.t("New mobile number"))},leadingIcon={Text(QorzI18n.t("+91"))},singleLine=true,enabled=!contactBusy)
    if(!otpSent){
     Button(onClick={scope.launch{contactBusy=true;try{val result=activity.authenticatedPost("/api/partner/phone-change/send",JSONObject().put("phone",phoneDraft));if(!result.ok)throw IllegalStateException(result.message);otpReqId=result.body.optString("reqId");otpSent=true;contactMessage="WhatsApp OTP sent. Enter the 6-digit code."}catch(e:Exception){contactMessage=e.message ?: "Could not send OTP."}finally{contactBusy=false}}},modifier=Modifier.fillMaxWidth(),enabled=!contactBusy&&phoneDraft.length==10,colors=ButtonDefaults.buttonColors(containerColor=Orange)){Text(QorzI18n.t(if(contactBusy)"SENDING…" else "SEND WHATSAPP OTP"),color=Color.White,fontSize=13.sp,textAlign=TextAlign.Center,maxLines=2,lineHeight=16.sp)}
    }else{
     OutlinedTextField(value=otpDraft,onValueChange={otpDraft=it.filter(Char::isDigit).take(6)},modifier=Modifier.fillMaxWidth(),label={Text(QorzI18n.t("6-digit WhatsApp OTP"))},singleLine=true,enabled=!contactBusy)
     Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
      OutlinedButton(onClick={otpSent=false;otpDraft="";otpReqId=""},modifier=Modifier.weight(1f),enabled=!contactBusy){Text(QorzI18n.t("CHANGE NUMBER"))}
      Button(onClick={scope.launch{contactBusy=true;try{val result=activity.authenticatedPost("/api/partner/phone-change/verify",JSONObject().put("phone",phoneDraft).put("otp",otpDraft).put("reqId",otpReqId));if(!result.ok)throw IllegalStateException(result.message);contactMessage=result.body.optString("message","Mobile verified.");otpSent=false;otpDraft=""}catch(e:Exception){contactMessage=e.message ?: "OTP verification failed."}finally{contactBusy=false}}},modifier=Modifier.weight(1f),enabled=!contactBusy&&otpDraft.length==6,colors=ButtonDefaults.buttonColors(containerColor=Orange)){Text(QorzI18n.t(if(contactBusy)"VERIFYING…" else "VERIFY OTP"),color=Color.White,fontSize=12.sp,maxLines=1)}
     }
    }
    OutlinedTextField(value=emailDraft,onValueChange={emailDraft=it;contactMessage=""},modifier=Modifier.fillMaxWidth(),label={Text(QorzI18n.t("Email address (optional)"))},singleLine=true,enabled=!contactBusy)
    OutlinedButton(onClick={scope.launch{contactBusy=true;try{val result=activity.authenticatedPost("/api/partner/native-profile/email",JSONObject().put("email",emailDraft.trim()));if(!result.ok)throw IllegalStateException(result.message);contactMessage="Email saved."}catch(e:Exception){contactMessage=e.message ?: "Could not save email."}finally{contactBusy=false}}},modifier=Modifier.fillMaxWidth(),enabled=!contactBusy,colors=ButtonDefaults.outlinedButtonColors(contentColor=Orange)){Text(QorzI18n.t("SAVE EMAIL"))}
    if(contactMessage.isNotBlank())Text(QorzI18n.t(contactMessage),color=if(contactMessage.contains("saved",true)||contactMessage.contains("verified",true)||contactMessage.contains("sent",true))Color(0xFF27834A) else Color(0xFFB23A32),fontSize=11.sp)
    QorzDocumentUploadButton("selfie","Selfie photo",p.optString("profilePhotoPath"),documentFields.optString("profilePhoto"),onProfilePhotoUploaded)
   }
   "documents"->{
    header("My Documents")
    card {
     Text(QorzI18n.t("KYC STATUS"),color=Orange,fontSize=10.sp,fontWeight=FontWeight.ExtraBold)
     Text(QorzI18n.t("Identity: ") +p.optString("identityVerificationStatus","pending").replace("_"," ").uppercase(),color=Ink,fontSize=13.sp,fontWeight=FontWeight.SemiBold)
     Text(QorzI18n.t("Vehicle documents: ") +p.optString("vehicleDocumentsStatus","not_required").replace("_"," ").uppercase(),color=Muted,fontSize=12.sp)
     Text(QorzI18n.t("Admin approval: ") +p.optString("approvalStatus","pending").uppercase(),color=Muted,fontSize=12.sp)
     Text(QorzI18n.t("First wallet recharge: ") +activationDepositStatus.replace("_"," ").uppercase(),color=Muted,fontSize=12.sp)
     if(activationDepositStatus == "paid") {
      Text(QorzI18n.t("₹350 first recharge completed. Use wallet balance for subscriptions and commission."),color=Color(0xFF27834A),fontSize=12.sp)
     }
     if(activationAllowed && activationDepositStatus == "not_paid") {
      Text(QorzI18n.t("First recharge ₹350 is required before Online duty. The full amount is credited immediately to your wallet and can be used for subscriptions and commission."),color=Muted,fontSize=11.sp,lineHeight=16.sp)
      Button(onClick={scope.launch{
       activationBusy=true
       activationMessage=""
       try {
        val result=activity.authenticatedPost("/api/partner/activation-deposit",JSONObject().put("action","create"))
        if(!result.ok) throw IllegalStateException(result.message)
        activity.startCashfreeCheckout(result.body.optString("orderId"),result.body.optString("paymentSessionId"),result.body.optString("environment"))
       } catch(e:Exception) { activationMessage=e.message ?: "Could not start activation payment." }
       finally { activationBusy=false }
      }},modifier=Modifier.fillMaxWidth(),enabled=!activationBusy,colors=ButtonDefaults.buttonColors(containerColor=Orange)){
       Text(if(activationBusy)"OPENING CASHFREE…" else "RECHARGE WALLET ₹350",color=Color.White,fontWeight=FontWeight.Bold)
      }
     }
     if(activationMessage.isNotBlank()) Text(activationMessage,color=if(activationMessage.contains("paid",true))Color(0xFF27834A) else Color(0xFFB23A32),fontSize=11.sp)
    }
    Text(QorzI18n.t("IDENTITY DOCUMENTS"),color=Orange,fontSize=10.sp,fontWeight=FontWeight.ExtraBold)
    Text(QorzI18n.t("Upload only masked Aadhaar. The first eight digits must be hidden; do not upload an unmasked Aadhaar image."),color=Muted,fontSize=11.sp,lineHeight=16.sp)
    card {
     QorzDocumentUploadButton("selfie","Camera selfie",p.optString("profilePhotoPath"),documentFields.optString("profilePhoto"),onProfilePhotoUploaded)
     QorzDocumentUploadButton("aadhaar_front","Masked Aadhaar · Front",documentPaths.optString("aadhaar_front"),documentFields.optString("aadhaarFront"),onProfilePhotoUploaded)
     QorzDocumentUploadButton("aadhaar_back","Masked Aadhaar · Back",documentPaths.optString("aadhaar_back"),documentFields.optString("aadhaarBack"),onProfilePhotoUploaded)
     QorzDocumentUploadButton("pan_card","PAN card",documentPaths.optString("pan_card"),documentFields.optString("panCard"),onProfilePhotoUploaded)
     QorzDocumentUploadButton("license_front","Driving licence · Front",p.optString("licenseFrontPath"),documentFields.optString("licenseFront"),onProfilePhotoUploaded)
     QorzDocumentUploadButton("license_back","Driving licence · Back",p.optString("licenseBackPath"),documentFields.optString("licenseBack"),onProfilePhotoUploaded)
    }
    Text(QorzI18n.t("BANK ACCOUNT DETAILS"),color=Orange,fontSize=10.sp,fontWeight=FontWeight.ExtraBold)
    card {
     if(p.optString("bankAccountLast4").isNotBlank()) Text(QorzI18n.t("Saved account ending •••• ") +p.optString("bankAccountLast4"),color=Muted,fontSize=12.sp)
     OutlinedTextField(value=bankHolder,onValueChange={bankHolder=it;bankMessage=""},modifier=Modifier.fillMaxWidth(),label={Text(QorzI18n.t("Account holder name"))},singleLine=true,enabled=!bankBusy)
     OutlinedTextField(value=bankAccountDraft,onValueChange={bankAccountDraft=it.filter(Char::isDigit).take(18);bankMessage=""},modifier=Modifier.fillMaxWidth(),label={Text(QorzI18n.t("Bank account number"))},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword),enabled=!bankBusy)
     OutlinedTextField(value=bankIfscDraft,onValueChange={bankIfscDraft=it.filter(Char::isLetterOrDigit).uppercase().take(11);bankMessage=""},modifier=Modifier.fillMaxWidth(),label={Text(QorzI18n.t("IFSC code"))},singleLine=true,enabled=!bankBusy)
     Button(onClick={scope.launch{
      bankBusy=true
      try {
       val result=activity.authenticatedPost("/api/partner/native-kyc-details",JSONObject().put("account_holder",bankHolder.trim()).put("account_number",bankAccountDraft).put("ifsc",bankIfscDraft.trim()))
       if(!result.ok) throw IllegalStateException(result.message)
       bankMessage="Bank details saved. Admin verification pending."
       bankAccountDraft=""
      } catch(e:Exception) { bankMessage=e.message ?: "Could not save bank details." }
      finally { bankBusy=false }
     }},modifier=Modifier.fillMaxWidth(),enabled=!bankBusy&&bankHolder.trim().length>=2&&bankAccountDraft.length>=9&&bankIfscDraft.length==11,colors=ButtonDefaults.buttonColors(containerColor=Orange)){
      Text(if(bankBusy)"SAVING…" else "SAVE BANK DETAILS",color=Color.White)
     }
     if(bankMessage.isNotBlank()) Text(bankMessage,color=if(bankMessage.contains("saved",true))Color(0xFF27834A) else Color(0xFFB23A32),fontSize=11.sp)
    }
    Text(QorzI18n.t("Uploaded images remain private and show Verification Pending until Admin review."),color=Muted,fontSize=11.sp,lineHeight=16.sp)
   }
   "vehicle"->{
    header("Vehicle Details")
    card {
     detail("Vehicle type",p.optString("vehicleType"))
     detail("Registration number",p.optString("vehicleNumber"))
     detail("Gear type",p.optString("gearType"))
     detail("Driving Licence number",p.optString("licenseNumber"))
    }
    if(isSpareDriver) {
     Text(QorzI18n.t("Spare Driver accounts do not require vehicle documents."),color=Muted,fontSize=12.sp)
    } else {
     Text(QorzI18n.t("VEHICLE DOCUMENTS"),color=Orange,fontSize=10.sp,fontWeight=FontWeight.ExtraBold)
     card {
      QorzDocumentUploadButton("rc","Registration Certificate (RC)",p.optString("rcDocumentPath"),documentFields.optString("rcDocument"),onProfilePhotoUploaded)
      QorzDocumentUploadButton("insurance","Vehicle Insurance",documentPaths.optString("insurance"),documentFields.optString("vehicleInsurance"),onProfilePhotoUploaded)
      QorzDocumentUploadButton("fc","Fitness Certificate (FC)",documentPaths.optString("fc"),documentFields.optString("fitnessCertificate"),onProfilePhotoUploaded)
      QorzDocumentUploadButton("road_tax","Road Tax",documentPaths.optString("road_tax"),documentFields.optString("roadTax"),onProfilePhotoUploaded)
      QorzDocumentUploadButton("permit","Permit",documentPaths.optString("permit"),documentFields.optString("vehiclePermit"),onProfilePhotoUploaded)
     }
     Text(QorzI18n.t("Each vehicle document remains Verification Pending until Admin review."),color=Muted,fontSize=11.sp,lineHeight=16.sp)
    }
   }
   "language"->{
    header("Language")
    Text(QorzI18n.t("Choose your preferred language"),color=Muted,fontSize=12.sp)
    card {
     languages.forEach { item ->
      Row(Modifier.fillMaxWidth().clickable{language=item;QorzI18n.language.value=item;prefs.edit().putString("language",item).apply()}.padding(vertical=13.dp),verticalAlignment=Alignment.CenterVertically){
       Text(item,Modifier.weight(1f),color=Ink,fontSize=15.sp,fontWeight=if(language==item)FontWeight.Bold else FontWeight.Medium)
       if(language==item)Text(QorzI18n.t("✓"),color=Orange,fontSize=19.sp,fontWeight=FontWeight.Bold)
      }
      if(item!=languages.last())HorizontalDivider(color=Line)
     }
    }
    Text(QorzI18n.t("Your language choice is saved on this device. Language changes apply across supported screens."),color=Muted,fontSize=12.sp,lineHeight=17.sp)
   }
   else->{
    Text(QorzI18n.t("Account"),color=Ink,fontSize=26.sp,fontWeight=FontWeight.Bold)
    Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(19.dp),colors=CardDefaults.cardColors(containerColor=Color.White),border=androidx.compose.foundation.BorderStroke(1.dp,Line),elevation=CardDefaults.cardElevation(0.dp)){
     Row(Modifier.fillMaxWidth().padding(16.dp),verticalAlignment=Alignment.CenterVertically){
      Surface(Modifier.size(66.dp),shape=RoundedCornerShape(50),color=Color.White,border=androidx.compose.foundation.BorderStroke(4.dp,Orange)){HeroProfileAvatar(p.optString("profilePhotoUrl"),initials,Modifier.fillMaxSize())}
      Spacer(Modifier.width(13.dp));Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)){Text(name,color=Ink,fontSize=17.sp,fontWeight=FontWeight.Bold);Text(p.optString("phone"),color=Muted,fontSize=12.sp);Surface(shape=RoundedCornerShape(7.dp),color=if(approved)Color(0xFFE7F5EC) else Color(0xFFF0F1F2)){Text(if(approved)QorzI18n.t("APPROVED") else QorzI18n.t(status.uppercase()),Modifier.padding(horizontal=9.dp,vertical=5.dp),color=if(approved)Color(0xFF25815B) else Muted,fontSize=9.sp,fontWeight=FontWeight.ExtraBold)}}
     }
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Center) {
     Button(onClick={page="seat_share"},enabled=approved&&vehicleCapacity>0,modifier=Modifier.width(210.dp).height(46.dp),shape=RoundedCornerShape(23.dp),colors=ButtonDefaults.buttonColors(containerColor=Orange,disabledContainerColor=Color(0xFFE7E7E7))) {
      Text(QorzI18n.t("ANNOUNCE TRIP"),color=if(approved&&vehicleCapacity>0)Color.White else Muted,fontWeight=FontWeight.Bold)
     }
    }
    card {
     Text(QorzI18n.t("ACCOUNT DETAILS"),color=Muted,fontSize=10.sp,fontWeight=FontWeight.ExtraBold)
     option("Profile Details","Name, mobile number, email and account status",{page="profile"})
     option("My Documents","Aadhaar · PAN · Driving Licence",{page="documents"})
     option("Vehicle Details","RC · Insurance · FC · Road Tax · Permit",{page="vehicle"})
     option("Language",language,{page="language"})
     val bubbleAllowed = android.provider.Settings.canDrawOverlays(context)
     option(
      "Floating Booking Bubble",
      if(bubbleAllowed) "Allowed · required bubble stays visible while you are online" else "Required · allow display over other apps before going online",
      {
       if (!bubbleAllowed) {
        runCatching {
         context.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:"+context.packageName)))
        }.onFailure {
         Toast.makeText(context,QorzI18n.t("Could not open overlay settings."),Toast.LENGTH_LONG).show()
        }
       } else {
        Toast.makeText(context,QorzI18n.t("Floating Bubble is enabled for background booking reminders."),Toast.LENGTH_SHORT).show()
       }
      }
     )
     option("Share & Rate Us","Coming later",{},false)
    }
    card {
     Text(QorzI18n.t("HELP & SUPPORT"),color=Muted,fontSize=10.sp,fontWeight=FontWeight.ExtraBold)
     option("Medical Emergency","Ambulance · 108",{dial("108")})
     option("Police Emergency","Emergency services · 112",{dial("112")})
    }
    Button(onClick=onLogout,modifier=Modifier.fillMaxWidth().padding(horizontal=16.dp).height(44.dp).physicalButtonFeedback(),shape=RoundedCornerShape(22.dp),elevation=ButtonDefaults.buttonElevation(defaultElevation=2.dp,pressedElevation=1.dp),colors=ButtonDefaults.buttonColors(containerColor=Orange)){Text(QorzI18n.t("LOG OUT"),color=Color.White,fontWeight=FontWeight.ExtraBold)}
   }
  }
 }
}



@Composable
private fun rememberSmsOtpRetriever(onOtpReceived: (String) -> Unit): () -> Unit {
    val activity = LocalContext.current as ComponentActivity
    val latestOnOtpReceived by rememberUpdatedState(onOtpReceived)
    DisposableEffect(activity) {
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(context: android.content.Context, intent: android.content.Intent) {
                if (intent.action != com.google.android.gms.auth.api.phone.SmsRetriever.SMS_RETRIEVED_ACTION) return
                val extras = intent.extras ?: return
                val status = extras.get(com.google.android.gms.auth.api.phone.SmsRetriever.EXTRA_STATUS) as? com.google.android.gms.common.api.Status
                if (status?.statusCode == com.google.android.gms.common.api.CommonStatusCodes.SUCCESS) {
                    val sms = extras.getString(com.google.android.gms.auth.api.phone.SmsRetriever.EXTRA_SMS_MESSAGE).orEmpty()
                    Regex("(?<!\\d)\\d{4}(?!\\d)").find(sms)?.value?.let(latestOnOtpReceived)
                }
            }
        }
        androidx.core.content.ContextCompat.registerReceiver(activity, receiver,
            android.content.IntentFilter(com.google.android.gms.auth.api.phone.SmsRetriever.SMS_RETRIEVED_ACTION),
            androidx.core.content.ContextCompat.RECEIVER_EXPORTED)
        onDispose { runCatching { activity.unregisterReceiver(receiver) } }
    }
    return { com.google.android.gms.auth.api.phone.SmsRetriever.getClient(activity).startSmsRetriever() }
}

@Composable
private fun PartnerLoginScreen(onLoginSuccess: () -> Unit) {
    val activity = androidx.compose.ui.platform.LocalContext.current as MainActivity
    val scope = rememberCoroutineScope()
    var phone by remember { mutableStateOf("") }
    var otp by remember { mutableStateOf("") }
    var otpSent by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var registerMode by remember { mutableStateOf(false) }
    var registrationOtpVerified by remember { mutableStateOf(false) }
    var pendingRegistrationAccessToken by remember { mutableStateOf("") }
    var selectedPartnerType by remember { mutableStateOf("cab_driver") }
    var phoneChecked by remember { mutableStateOf(false) }
    var isRegistered by remember { mutableStateOf<Boolean?>(null) }
    var msg91ReqId by remember { mutableStateOf("") }
    var otpChannel by remember { mutableStateOf("sms") }
    var statusMessage by remember { mutableStateOf("") }
    var otpSendVersion by remember { mutableIntStateOf(0) }
    var resendSeconds by remember { mutableIntStateOf(0) }

    var autoVerifyAttempted by remember { mutableStateOf(false) }
    val otpFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val startSmsRetriever = rememberSmsOtpRetriever { code -> otp = code; autoVerifyAttempted = false }
    BackHandler(enabled = otpSent) {
        otpSent = false
        otp = ""
        autoVerifyAttempted = false
        error = ""
        statusMessage = ""
        keyboardController?.hide()
    }
    LaunchedEffect(otpSent) {
        if (otpSent) {
            kotlinx.coroutines.delay(180)
            otpFocusRequester.requestFocus()
            keyboardController?.show()
        }
    }
    LaunchedEffect(otpSent, otpSendVersion) {
        if (otpSent) {
            for (remaining in 30 downTo 1) {
                resendSeconds = remaining
                kotlinx.coroutines.delay(1_000)
            }
            resendSeconds = 0
        } else resendSeconds = 0
    }

    fun request(path: String, values: JSONObject, onSuccess: (JSONObject) -> Unit) {
        scope.launch {
            busy = true
            error = ""
            try {
                val result = postQorz(path, values)
                if (!result.ok) error = result.message else onSuccess(result.body)
            } catch (e: Exception) {
                error = e.message ?: "Network error. Please try again."
            } finally { busy = false }
        }
    }

    fun sendSmsOtp() {
        if (busy || phone.length != 10) return
        startSmsRetriever()
        scope.launch {
            busy = true
            error = ""
            statusMessage = ""
            otpChannel = "sms"
            var otpStage = "loading MSG91 widget configuration"
            try {
                Log.i("QORZ_HERO_AUTH", "Starting Hero SMS OTP request")
                val config = postQorzAuth("/api/auth/msg91/widget-config", JSONObject())
                if (!config.ok) {
                    Log.e("QORZ_HERO_AUTH", "Widget config failed: ${config.message}")
                    error = config.message.ifBlank { "MSG91 OTP service is unavailable." }
                    return@launch
                }
                val widgetId = config.body.optString("widgetId")
                val tokenAuth = config.body.optString("tokenAuth")
                Log.i("QORZ_HERO_AUTH", "Widget config loaded; widgetIdPresent=${widgetId.isNotBlank()}, tokenPresent=${tokenAuth.isNotBlank()}")
                if (widgetId.isBlank() || tokenAuth.isBlank()) {
                    error = "MSG91 OTP Widget is not configured on QORZ server."
                    return@launch
                }
                otpStage = "calling MSG91 SDK sendOTP"
                Log.i("QORZ_HERO_AUTH", "Calling MSG91 sendOTP (phone masked)")
                val sent = withContext(Dispatchers.IO) { OTPWidget.sendOTP(widgetId, tokenAuth, "91$phone") }
                val rawSent = sent.toString()
                val parsed = try { JSONObject(rawSent) } catch (_: Exception) { JSONObject().put("message", rawSent) }
                Log.i("QORZ_HERO_AUTH", "MSG91 sendOTP returned; type=${parsed.optString("type")}, responseKeys=${parsed.keys().asSequence().toList()}")
                msg91ReqId = parsed.optString("message").ifBlank { parsed.optString("reqId") }.ifBlank { parsed.optString("request_id") }
                if (parsed.optString("type").equals("error", true) || msg91ReqId.isBlank()) {
                    error = parsed.optString("message").ifBlank { "MSG91 could not send the SMS OTP." }
                } else {
                    otp = ""
                    autoVerifyAttempted = false
                    otpSent = true
                    otpSendVersion += 1
                    statusMessage = "SMS OTP sent. Check your inbox."
                }
            } catch (e: Exception) {
                Log.e("QORZ_HERO_AUTH", "Hero SMS OTP failed at stage: $otpStage; exception=${e.javaClass.name}; message=${e.message}", e)
                error = "Unable to send SMS OTP (${if (otpStage.contains("SDK")) "MSG91 SDK" else "widget config"}: ${e.javaClass.simpleName})."
            } finally { busy = false }
        }
    }

    fun verifyOtp() {
        if (busy || otp.length != 4 || (otpChannel == "sms" && msg91ReqId.isBlank())) return
        autoVerifyAttempted = true
        autoVerifyAttempted = true
        scope.launch {
            busy = true
            error = ""
            try {
                val result = run {
                    val config = postQorzAuth("/api/auth/msg91/widget-config", JSONObject())
                    if (!config.ok) { error = config.message; return@launch }
                    val widgetId = config.body.optString("widgetId")
                    val tokenAuth = config.body.optString("tokenAuth")
                    val verified = withContext(Dispatchers.IO) { OTPWidget.verifyOTP(widgetId, tokenAuth, msg91ReqId, otp) }
                    val parsed = try { JSONObject(verified.toString()) } catch (_: Exception) { JSONObject().put("message", verified.toString()) }
                    val accessToken = listOf(parsed.optString("access-token"), parsed.optString("accessToken"), parsed.optString("token"), parsed.optString("message")).firstOrNull { candidate ->
                        val parts = candidate.split(".")
                        candidate.length in 20..4096 && parts.size == 3 && parts.all { it.isNotBlank() }
                    }.orEmpty()
                    if (!parsed.optString("type").equals("success", true) || accessToken.isBlank()) { error = QorzI18n.t("OTP is invalid or expired."); return@launch }
                    if (registerMode) {
                        pendingRegistrationAccessToken = accessToken
                        registrationOtpVerified = true
                        otp = ""
                        otpSent = false
                        statusMessage = "Phone number verified. Choose your Hero type to continue."
                        keyboardController?.hide()
                        return@launch
                    }
                    postQorzAuth("/api/auth/msg91-widget/verify", JSONObject().put("phone", phone).put("accessToken", accessToken).put("accountType", "partner"))
                }
                if (!result.ok) {
                    error = result.message.ifBlank { "Unable to create the Hero session." }
                    return@launch
                }
                val session = result.body.optJSONObject("session")
                val access = session?.optString("access_token").orEmpty()
                val refresh = session?.optString("refresh_token").orEmpty()
                val userId = result.body.optString("userId")
                if (access.isBlank() || refresh.isBlank() || userId.isBlank()) {
                    error = "Verification succeeded but the Hero session was incomplete."
                    return@launch
                }
                if (!activity.savePartnerSession(access, refresh, userId)) {
                    error = "Could not securely save your session. Please try again."
                    return@launch
                }
                otp = ""
                msg91ReqId = ""
                otpSent = false
                error = ""
                statusMessage = ""
                onLoginSuccess()
            } catch (e: Exception) {
                Log.e("QORZ_HERO_AUTH", "MSG91 Widget verifyOTP failed", e)
                error = e.message ?: "Unable to verify SMS OTP."
            } finally { busy = false }
        }
    }

    fun completeHeroRegistration() {
        if (busy || !registrationOtpVerified || pendingRegistrationAccessToken.isBlank()) return
        scope.launch {
            busy = true
            error = ""
            try {
                val result = postQorzAuth("/api/auth/msg91-widget/verify", JSONObject()
                    .put("phone", phone).put("accessToken", pendingRegistrationAccessToken)
                    .put("accountType", "partner").put("partnerType", selectedPartnerType))
                if (!result.ok) { error = result.message.ifBlank { "Could not create your Hero account." }; return@launch }
                val session = result.body.optJSONObject("session")
                val access = session?.optString("access_token").orEmpty()
                val refresh = session?.optString("refresh_token").orEmpty()
                val userId = result.body.optString("userId")
                if (access.isBlank() || refresh.isBlank() || userId.isBlank()) { error = "Account created but the secure session was incomplete. Please try again."; return@launch }
                if (!activity.savePartnerSession(access, refresh, userId)) { error = "Could not securely save your session. Please try again."; return@launch }
                pendingRegistrationAccessToken = ""
                registrationOtpVerified = false
                otp = ""; msg91ReqId = ""; otpSent = false; statusMessage = ""
                onLoginSuccess()
            } catch (e: Exception) { error = e.message ?: "Unable to finish Hero registration." }
            finally { busy = false }
        }
    }

    LaunchedEffect(otp, otpSent, busy) {
        if (otpSent && otp.length == 4 && !busy && !autoVerifyAttempted) {
            autoVerifyAttempted = true
            verifyOtp()
        }
        if (otp.length < 4) autoVerifyAttempted = false
    }

    Box(
        Modifier.fillMaxSize().background(QorzSoftBackground).statusBarsPadding().imePadding().padding(horizontal = 22.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight().verticalScroll(androidx.compose.foundation.rememberScrollState())
                .padding(vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Keep the login card centered on screen; position the brand mark above it.
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                BrandLogo(Modifier.width(132.dp))
            }
            Spacer(Modifier.height(4.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = CardWhite),
                border = androidx.compose.foundation.BorderStroke(1.dp, Line),
                elevation = CardDefaults.cardElevation(defaultElevation = 5.dp)
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 30.dp, vertical = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        if (registerMode) "Create Hero Account" else "Hero Login",
                        fontSize = 34.sp, lineHeight = 40.sp,
                        fontWeight = FontWeight.Bold, color = Ink
                    )
                    if (registerMode) {
                        Text(QorzI18n.t("Create your QORZ Hero account. You can add your profile and vehicle details later."),
                            fontSize = 13.sp, lineHeight = 18.sp, color = Muted,
                            textAlign = TextAlign.Center
                        )
                    }
                    if (registrationOtpVerified) {
                        Text(QorzI18n.t("Phone number verified"), color = Color(0xFF218838), fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text("+91 $phone", color = Ink, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                        Text(QorzI18n.t("Choose your Hero type"), color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("spare_driver" to "Spare Driver", "cab_driver" to "Cab Driver").forEach { (role, title) ->
                                val chosen = selectedPartnerType == role
                                OutlinedButton(onClick = { selectedPartnerType = role }, modifier = Modifier.weight(1f).height(52.dp), shape = RoundedCornerShape(16.dp), contentPadding = PaddingValues(horizontal = 4.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(containerColor = if (chosen) Color(0xFFFFF0E6) else Color.White, contentColor = if (chosen) Orange else Ink),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, if (chosen) Orange else Line)
                                ) { Text(title, fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal, fontSize = 14.sp, maxLines = 1) }
                            }
                        }
                        Button(onClick = { completeHeroRegistration() }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(54.dp),
                            shape = RoundedCornerShape(20.dp), colors = ButtonDefaults.buttonColors(containerColor = Orange)) {
                            Text(if (busy) "PLEASE WAIT…" else "CONTINUE", color = Color.White, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                    if (!registrationOtpVerified && registerMode) Text(QorzI18n.t("Mobile number"), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color(0xFF775E52))
                    if (!registrationOtpVerified) Row(
                        Modifier.fillMaxWidth().height(64.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(QorzPeach)
                            .border(1.dp, Line, RoundedCornerShape(16.dp)),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(QorzI18n.t("+91"), Modifier.padding(start = 14.dp, end = 10.dp), color = Ink, fontWeight = FontWeight.SemiBold)
                        Box(Modifier.width(1.dp).height(24.dp).background(Line))
                        androidx.compose.foundation.text.BasicTextField(
                            value = phone,
                            onValueChange = {
                                phone = it.filter(Char::isDigit).take(10)
                                error = ""; phoneChecked = false; isRegistered = null; otpSent = false; otp = ""; autoVerifyAttempted = false
                            },
                            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            textStyle = androidx.compose.ui.text.TextStyle(color = Ink, fontSize = 19.sp),
                            decorationBox = { inner ->
                                if (phone.isEmpty()) Text(QorzI18n.t("10-digit mobile number"), color = Muted, fontSize = 14.sp)
                                inner()
                            }
                        )
                    }
                    AnimatedVisibility(otpSent && !registrationOtpVerified) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(QorzI18n.t("SMS OTP sent. Check your inbox."), color = Color(0xFF218838), fontWeight = FontWeight.Bold, fontSize = 17.sp)
                            Text(QorzI18n.t("Enter the OTP"), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color(0xFF775E52))
                            OutlinedTextField(
                                value = otp,
                                onValueChange = {
                                    otp = it.filter(Char::isDigit).take(4)
                                    if (it.filter(Char::isDigit).length < 4) autoVerifyAttempted = false
                                },
                                modifier = Modifier.fillMaxWidth().height(78.dp).focusRequester(otpFocusRequester),
                                singleLine = true,
                                placeholder = { Text(QorzI18n.t("•  •  •  •"), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                textStyle = androidx.compose.ui.text.TextStyle(
                                    color = Ink, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                                    letterSpacing = 7.sp, textAlign = TextAlign.Center
                                ),
                                visualTransformation = androidx.compose.ui.text.input.VisualTransformation.None,
                                shape = RoundedCornerShape(14.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = Orange, unfocusedBorderColor = Line,
                                    cursorColor = Orange
                                )
                            )
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(if (resendSeconds > 0) "${QorzI18n.t("Resend available in")} ${resendSeconds}s" else "", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                TextButton(onClick = { if (!busy && resendSeconds == 0) sendSmsOtp() }, enabled = !busy && resendSeconds == 0, modifier = Modifier.height(42.dp).physicalButtonFeedback()) {
                                    Text(QorzI18n.t("Resend OTP"), color = if (!busy && resendSeconds == 0) Orange else Muted, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    if (!registrationOtpVerified) Button(
                        onClick = {
                            when {
                                !phoneChecked -> request(
                                    "/api/auth/phone-lookup",
                                    JSONObject().put("phone", phone).put("accountType", "partner")
                                ) { result ->
                                    isRegistered = result.optBoolean("registered", false)
                                    phoneChecked = true
                                    val canContinue = if (registerMode) isRegistered == false else isRegistered == true
                                    if (!canContinue) {
                                        if (!registerMode && isRegistered == false) {
                                            registerMode = true
                                            error = ""
                                            statusMessage = "This number is not registered. Verify your phone number to create a Hero account."
                                            scope.launch { kotlinx.coroutines.yield(); sendSmsOtp() }
                                        } else {
                                            error = if (registerMode) "This number is already registered. Please use Hero Login."
                                                else "This number is not registered. Tap Create Hero Account below to sign up."
                                        }
                                    } else {
                                        scope.launch { kotlinx.coroutines.yield(); sendSmsOtp() }
                                    }
                                }
                                !otpSent -> {
                                    if ((!registerMode && isRegistered != true) || (registerMode && isRegistered == true)) {
                                        error = if (registerMode)
                                            "This number is already registered. Please use Hero Login."
                                        else
                                            "This number is not registered. Tap Create Hero Account below to sign up."
                                    } else sendSmsOtp()
                                }
                                else -> verifyOtp()
                            }
                        },
                        enabled = !busy && phone.length == 10 &&
                            if (!phoneChecked) true else if (!otpSent) true else otp.length == 4,
                        modifier = Modifier.fillMaxWidth().padding(horizontal=16.dp).height(56.dp).physicalButtonFeedback(),
                        shape = RoundedCornerShape(22.dp),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp, pressedElevation = 1.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Orange)
                    ) {
                        if (busy) CircularProgressIndicator(
                            modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp
                        ) else Text(
                            when {
                                !phoneChecked -> if (registerMode) "CREATE ACCOUNT" else "LOGIN"
                                !otpSent -> if (registerMode) "SEND SIGN-UP OTP" else "SEND LOGIN OTP"
                                registerMode -> "VERIFY PHONE NUMBER"
                                else -> "VERIFY & LOGIN"
                            },
                            fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = .5.sp, maxLines = 1
                        )
                    }
                    if (phoneChecked && !otpSent) {
                        TextButton(
                            onClick = { phoneChecked = false; isRegistered = null; registerMode = false; error = "" },
                            modifier = Modifier.fillMaxWidth().height(44.dp).physicalButtonFeedback(), shape = RoundedCornerShape(22.dp)
                        ) { Text(QorzI18n.t("Change mobile number"), color = Orange, fontWeight = FontWeight.Bold) }
                    }
                    if (!registrationOtpVerified) TextButton(
                        onClick = {
                            registerMode = !registerMode
                            registrationOtpVerified = false
                            pendingRegistrationAccessToken = ""
                            phoneChecked = false
                            isRegistered = null
                            otpSent = false
                            otp = ""
                            error = ""
                        },
                        modifier = Modifier.fillMaxWidth().height(50.dp).physicalButtonFeedback(), shape = RoundedCornerShape(22.dp)
                    ) {
                        Text(
                            if (registerMode) "Already have an account? Login" else "Create Hero Account",
                            color = Orange,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp, maxLines = 1
                        )
                    }
                    if (statusMessage.isNotBlank() && !otpSent && !registrationOtpVerified) Text(statusMessage, color = Color(0xFF218838), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, lineHeight = 21.sp)
                    if (error.isNotBlank()) Text(error, color = Color(0xFFB23A32), fontSize = 15.sp, lineHeight = 21.sp)
                }
            }
        }
    }
}
