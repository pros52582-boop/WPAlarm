package com.example.wpalarm

import android.app.Activity
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Полноэкранный будильник поверх экрана блокировки. */
class AlarmActivity : ComponentActivity() {
    companion object { var current: Activity? = null }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        enableEdgeToEdge()
        setShowWhenLocked(true); setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        current = this
        Is24 = Store.is24(this); IsDark = Store.isDark(this)
        val id = intent.getIntExtra("id", -1)
        val label = intent.getStringExtra("label") ?: "Будильник"
        val min = intent.getIntExtra("min", 0)
        setContent {
            WpTheme(Store.accent(this)) {
                val now by rememberNow(1000)
                val fmt = DateTimeFormatter.ofPattern("HH:mm")
                Column(Modifier.fillMaxSize().systemBarsPadding().padding(20.dp)) {
                    Text("БУДИЛЬНИК", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(40.dp))
                    val z = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault())
                    BigTime(z.hour, z.minute, 96)
                    Text(label, fontSize = 28.sp, fontWeight = Light)
                    Spacer(Modifier.weight(1f))
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                        if (min > 0) BigBtn("повтор", "$min мин", Modifier.weight(1f)) { Actions.snooze(this@AlarmActivity, id, label, min) }
                        BigBtn("закрыть", "", Modifier.weight(1f)) { Actions.dismiss(this@AlarmActivity) }
                    }
                }
            }
        }
    }

    override fun onDestroy() { if (current === this) current = null; super.onDestroy() }
}

@Composable
private fun BigBtn(title: String, sub: String, modifier: Modifier, onClick: () -> Unit) =
    Column(
        modifier.height(72.dp).background(Panel).clickable(onClick = onClick),
        Arrangement.Center, Alignment.CenterHorizontally
    ) {
        Text(title, fontSize = 22.sp, fontWeight = Light)
        if (sub.isNotEmpty()) Text(sub, fontSize = 13.sp, color = Gray)
    }
