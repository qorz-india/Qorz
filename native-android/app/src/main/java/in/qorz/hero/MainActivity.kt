package in.qorz.hero

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val QorzOrange = Color(0xFFE76523)
private val QorzOrangeDark = Color(0xFFE94D17)
private val QorzCream = Color(0xFFFFF8F1)
private val QorzText = Color(0xFF202833)
private val QorzMuted = Color(0xFF8A939D)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(255, 248, 241)
        window.navigationBarColor = android.graphics.Color.rgb(255, 248, 241)
        window.decorView.systemUiVisibility = android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        setContent { QorzHeroApp() }
    }
}

@Composable
private fun QorzHeroApp() {
    var showSplash by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { delay(1600); showSplash = false }
    MaterialTheme(colorScheme = lightColorScheme(
        primary = QorzOrange, onPrimary = Color.White, background = QorzCream,
        surface = Color.White, onSurface = QorzText
    )) {
        if (showSplash) SplashScreen() else PartnerLoginScreen()
    }
}

@Composable
private fun SplashScreen() {
    Box(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFFFFF8F1), Color(0xFFFFF0E4)))),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("QORZ", fontSize = 42.sp, fontWeight = FontWeight.Black, color = QorzOrangeDark, letterSpacing = 3.sp)
            Spacer(Modifier.height(8.dp))
            Text("HERO", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = QorzMuted, letterSpacing = 5.sp)
        }
    }
}

@Composable
private fun PartnerLoginScreen() {
    var phone by remember { mutableStateOf("") }
    var otp by remember { mutableStateOf("") }
    var otpRequested by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("Sign in to your QORZ Partner account") }

    Box(Modifier.fillMaxSize().background(QorzCream).imePadding()) {
        Column(
            Modifier.fillMaxWidth().align(Alignment.Center).padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("QORZ", fontSize = 34.sp, fontWeight = FontWeight.Black, color = QorzOrangeDark, letterSpacing = 2.sp)
            Text("HERO PARTNER", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = QorzMuted, letterSpacing = 2.5.sp)
            Spacer(Modifier.height(30.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
            ) {
                Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("Welcome Back", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = QorzText)
                    Text(message, fontSize = 12.sp, color = QorzMuted)
                    OutlinedTextField(
                        value = phone, onValueChange = { phone = it.filter(Char::isDigit).take(10) },
                        modifier = Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("Mobile Number") }, leadingIcon = { Icon(Icons.Rounded.PhoneAndroid, null) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        shape = RoundedCornerShape(12.dp)
                    )
                    AnimatedVisibility(otpRequested) {
                        OutlinedTextField(
                            value = otp, onValueChange = { otp = it.filter(Char::isDigit).take(6) },
                            modifier = Modifier.fillMaxWidth(), singleLine = true,
                            label = { Text("6-digit WhatsApp OTP") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                    Button(
                        onClick = { message = "Native login UI is being connected to the existing QORZ WhatsApp OTP service." },
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = QorzOrange)
                    ) { Text(if (otpRequested) "VERIFY OTP" else "LOGIN", fontWeight = FontWeight.Bold, letterSpacing = 1.sp) }
                    Text("QORZ Hero Partner", Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontSize = 10.sp, color = QorzMuted)
                }
            }
        }
    }
}
