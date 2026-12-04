package com.yrel.partner

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private val YrelOrange = Color(0xFFFF6B00)
private val YrelCream = Color(0xFFFFF8F0)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val authClient = PartnerAuthClient(applicationContext)
        setContent {
            MaterialTheme {
                PartnerLoginScreen(
                    authClient = authClient,
                    initialSession = authClient.restoreSession()
                )
            }
        }
    }
}

@Composable
private fun PartnerLoginScreen(authClient: PartnerAuthClient, initialSession: PartnerSession?) {
    var phone by remember { mutableStateOf("") }
    var otp by remember { mutableStateOf("") }
    var otpSent by remember { mutableStateOf(false) }
    var session by remember { mutableStateOf(initialSession) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    Surface(modifier = Modifier.fillMaxSize(), color = YrelCream) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("YREL Partner", color = YrelOrange, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            if (session != null) {
                Text("Phone verified", color = Color(0xFF287443), fontWeight = FontWeight.SemiBold)
                Text(session!!.phone, modifier = Modifier.padding(top = 8.dp))
                Text(
                    "Native Partner sign-in is connected. Booking inbox, trip controls and online service are the next implementation stage.",
                    color = Color(0xFF5A5A5A),
                    modifier = Modifier.padding(top = 18.dp)
                )
                Button(
                    onClick = { authClient.signOut(); session = null; otpSent = false; otp = ""; message = "" },
                    colors = ButtonDefaults.buttonColors(containerColor = YrelOrange),
                    modifier = Modifier.fillMaxWidth().padding(top = 24.dp).height(52.dp),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Sign out") }
            } else {
                Text("Sign in with your registered mobile number", color = Color(0xFF5A5A5A))
                Row(modifier = Modifier.fillMaxWidth().padding(top = 28.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("+91", fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 10.dp))
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it.filter(Char::isDigit).take(10) },
                        modifier = Modifier.weight(1f),
                        label = { Text("Mobile number") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
                    )
                }
                if (otpSent) {
                    OutlinedTextField(
                        value = otp,
                        onValueChange = { otp = it.filter(Char::isDigit).take(6) },
                        modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                        label = { Text("6-digit WhatsApp OTP") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                    )
                }
                Button(
                    onClick = {
                        scope.launch {
                            busy = true
                            message = ""
                            try {
                                if (!otpSent) {
                                    message = authClient.sendOtp(phone)
                                    otpSent = true
                                } else {
                                    session = authClient.verifyOtp(phone, otp)
                                    message = "Mobile number verified successfully."
                                }
                            } catch (error: Exception) {
                                message = error.message ?: "Could not complete sign-in."
                            } finally { busy = false }
                        }
                    },
                    enabled = !busy && phone.length == 10 && (!otpSent || otp.length == 6),
                    colors = ButtonDefaults.buttonColors(containerColor = YrelOrange),
                    modifier = Modifier.fillMaxWidth().padding(top = 20.dp).height(52.dp),
                    shape = RoundedCornerShape(14.dp)
                ) { Text(if (busy) "Please wait…" else if (otpSent) "Verify OTP" else "Send WhatsApp OTP") }
                if (otpSent) {
                    androidx.compose.material3.TextButton(
                        onClick = {
                            scope.launch {
                                busy = true
                                message = ""
                                try { message = authClient.sendOtp(phone) }
                                catch (error: Exception) { message = error.message ?: "Could not resend OTP." }
                                finally { busy = false }
                            }
                        },
                        modifier = Modifier.padding(top = 4.dp)
                    ) { Text("Resend OTP", color = YrelOrange) }
                }
                if (message.isNotBlank()) Text(message, color = Color(0xFF5A5A5A), modifier = Modifier.padding(top = 16.dp))
            }
        }
    }
}
