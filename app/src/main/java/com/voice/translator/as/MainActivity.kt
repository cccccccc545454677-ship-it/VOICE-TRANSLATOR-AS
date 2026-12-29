package com.voice.translator.as

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Navy = Color(0xFF071426)
private val Panel = Color(0xFF10243D)
private val Blue = Color(0xFF168BFF)
private val Pale = Color(0xFFEAF4FF)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                TranslatorHome()
            }
        }
    }
}

@Composable
private fun TranslatorHome() {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Navy
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(28.dp))
            Text(
                text = "مترجم صوتی هوشمند",
                color = Pale,
                fontSize = 25.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "ترجمه و دوبله صوتی ویدئوها",
                color = Color(0xFF9DB7D3),
                fontSize = 14.sp
            )
            Spacer(Modifier.height(34.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Panel, RoundedCornerShape(20.dp))
                    .padding(18.dp)
            ) {
                Text("زبان اصلی", color = Pale, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                LanguageChoice("English")
                Spacer(Modifier.height(18.dp))
                Text("زبان ترجمه", color = Pale, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                LanguageChoice("فارسی")
            }

            Spacer(Modifier.height(26.dp))
            Button(
                onClick = { },
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Blue)
            ) {
                Text("انتخاب فایل ویدئو", fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = { },
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("ترجمه هم‌زمان هنگام پخش", color = Pale, fontSize = 15.sp)
            }
            Spacer(Modifier.height(22.dp))
            Text(
                text = "نسخه اولیه رابط کاربری",
                color = Color(0xFF7894B2),
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun LanguageChoice(language: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF183653), RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(language, color = Pale, fontSize = 15.sp)
        Text("⌄", color = Blue, fontSize = 20.sp)
    }
}
