package `in`.qorz.hero

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val CanvasCream = Color(0xFFFFF8F1)
private val CardWhite = Color(0xFFFFFDFA)
private val Ink = Color(0xFF4B3028)
private val Muted = Color(0xFF8A7469)
private val Orange = Color(0xFFE76523)
private val Line = Color(0xFFEADCCD)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(255, 248, 241)
        window.navigationBarColor = android.graphics.Color.rgb(255, 248, 241)
        window.decorView.systemUiVisibility =
            android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
            android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        setContent { QorzHeroApp() }
    }
}

@Composable
private fun QorzHeroApp() {
    var showSplash by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { delay(1600); showSplash = false }
    MaterialTheme(colorScheme = lightColorScheme(
        primary = Orange, onPrimary = Color.White,
        background = CanvasCream, surface = CardWhite, onSurface = Ink
    )) {
        Surface(Modifier.fillMaxSize(), color = CanvasCream) {
            if (showSplash) SplashScreen() else PartnerLoginScreen()
        }
    }
}

@Composable
private fun BrandLogo(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.qorz_main_logo),
        contentDescription = "QORZ",
        modifier = modifier.size(58.dp).clip(RoundedCornerShape(19.dp))
    )
}

@Composable
private fun SplashScreen() {
    Box(Modifier.fillMaxSize().background(CanvasCream), contentAlignment = Alignment.Center) {
        BrandLogo()
    }
}

@Composable
private fun PartnerLoginScreen() {
    var phone by remember { mutableStateOf("") }
    var otp by remember { mutableStateOf("") }
    var otpSent by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var registerMode by remember { mutableStateOf(false) }

    Box(
        Modifier.fillMaxSize().background(CanvasCream).imePadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = CardWhite),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFF0DFD1)),
                elevation = CardDefaults.cardElevation(defaultElevation = 5.dp)
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 30.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BrandLogo()
                    Text(
                        "QORZ DRIVER & PARTNER APP",
                        fontSize = 11.sp, fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.5.sp, color = Color(0xFFB65C39)
                    )
                    Text(
                        if (registerMode) "Create Partner Account" else "Verify WhatsApp",
                        fontSize = 28.sp, lineHeight = 33.sp,
                        fontWeight = FontWeight.Bold, color = Ink
                    )
                    Text(
                        if (registerMode)
                            "Create your QORZ Partner account with your WhatsApp number. Name, email, vehicle number, driving licence and documents can all be added later."
                        else "Verify your registered Partner mobile number with WhatsApp OTP.",
                        fontSize = 14.sp, lineHeight = 21.sp, color = Muted
                    )
                    Text("Mobile number", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFF775E52))
                    Row(
                        Modifier.fillMaxWidth().height(52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("+91", Modifier.padding(start = 14.dp, end = 10.dp), color = Ink, fontWeight = FontWeight.SemiBold)
                        androidx.compose.foundation.layout.Box(Modifier.width(1.dp).height(24.dp).background(Line))
                        androidx.compose.foundation.text.BasicTextField(
                            value = phone,
                            onValueChange = { phone = it.filter(Char::isDigit).take(10); error = "" },
                            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            textStyle = androidx.compose.ui.text.TextStyle(color = Ink, fontSize = 15.sp),
                            decorationBox = { inner ->
                                if (phone.isEmpty()) Text("10-digit mobile number", color = Muted, fontSize = 14.sp)
                                inner()
                            }
                        )
                    }
                    androidx.compose.foundation.BorderStroke(1.dp, Line).let { }
                    AnimatedVisibility(otpSent) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("6-digit WhatsApp OTP", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFF775E52))
                            OutlinedTextField(
                                value = otp,
                                onValueChange = { otp = it.filter(Char::isDigit).take(6) },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                placeholder = { Text("Enter OTP") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                shape = RoundedCornerShape(14.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = Orange, unfocusedBorderColor = Line
                                )
                            )
                        }
                    }
                    Button(
                        onClick = {
                            error = "The WhatsApp OTP service connection is the next integration step."
                        },
                        enabled = !busy && phone.length == 10 && (!otpSent || otp.length == 6),
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Orange)
                    ) {
                        Text(
                            if (otpSent) "VERIFY & LOGIN" else if (registerMode) "CREATE ACCOUNT WITH WHATSAPP OTP" else "SEND WHATSAPP OTP",
                            fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = .5.sp
                        )
                    }
                    if (!otpSent && !registerMode) {
                        TextButton(
                            onClick = { registerMode = true; error = "" },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("New partner? Create an account", color = Orange, fontWeight = FontWeight.Bold) }
                    } else if (registerMode) {
                        TextButton(
                            onClick = { registerMode = false; otpSent = false; otp = ""; error = "" },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Back to login", color = Orange, fontWeight = FontWeight.Bold) }
                    }
                    if (error.isNotBlank()) {
                        Text(error, color = Color(0xFFB23A32), fontSize = 12.sp, lineHeight = 17.sp)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "QORZ Partner App",
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                fontSize = 10.sp, color = Muted
            )
        }
    }
}
