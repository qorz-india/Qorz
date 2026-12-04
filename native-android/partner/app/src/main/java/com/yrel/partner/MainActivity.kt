package com.yrel.partner

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val YrelOrange = Color(0xFFFF6B00)
private val YrelCream = Color(0xFFFFF8F0)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                PartnerFoundationScreen()
            }
        }
    }
}

@Composable
private fun PartnerFoundationScreen() {
    Surface(modifier = Modifier.fillMaxSize(), color = YrelCream) {
        Column(
            modifier = Modifier.fillMaxSize().background(YrelCream).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("YREL Partner", color = YrelOrange, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Text("Native Android foundation", modifier = Modifier.padding(top = 12.dp), fontSize = 18.sp)
            Text(
                "This app is being built separately. Your current Partner WebView app remains available.",
                modifier = Modifier.padding(top = 16.dp),
                color = Color(0xFF5A5A5A)
            )
            Text(
                "Login, live bookings, navigation and online service will be connected after the production OTP and backend contracts are verified.",
                modifier = Modifier.padding(top = 20.dp),
                color = Color(0xFF5A5A5A)
            )
        }
    }
}
