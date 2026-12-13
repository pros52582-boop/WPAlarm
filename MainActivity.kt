package com.example.wpalarm

import android.Manifest
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.IntentCompat
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

val Cities = listOf(
    "Europe/Moscow" to "Москва", "Europe/Kaliningrad" to "Калининград", "Europe/Samara" to "Самара",
    "Asia/Yekaterinburg" to "Екатеринбург", "Asia/Novosibirsk" to "Новосибирск", "Asia/Vladivostok" to "Владивосток",
    "Europe/Tallinn" to "Таллин", "Europe/Kyiv" to "Киев", "Europe/Minsk" to "Минск", "Europe/London" to "Лондон",
    "Europe/Paris" to "Париж", "Europe/Berlin" to "Берлин", "Europe/Rome" to "Рим", "Europe/Istanbul" to "Стамбул",
    "Africa/Cairo" to "Каир", "Asia/Dubai" to "Дубай", "Asia/Tehran" to "Тегеран", "Asia/Tashkent" to "Ташкент",
    "Asia/Almaty" to "Алма-Ата", "Asia/Kolkata" to "Дели", "Asia/Bangkok" to "Бангкок", "Asia/Shanghai" to "Пекин",
    "Asia/Seoul" to "Сеул", "Asia/Tokyo" to "Токио", "Australia/Sydney" to "Сидней", "Pacific/Auckland" to "Окленд",
    "America/New_York" to "Нью-Йорк", "America/Chicago" to "Чикаго", "America/Denver" to "Денвер",
    "America/Los_Angeles" to "Лос-Анджелес", "America/Sao_Paulo" to "Сан-Паулу", "Pacific/Honolulu" to "Гонолулу"
)
val DayNames = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")
val Tones = listOf(
    "tone_morning" to "Утро", "tone_classic" to "Классика", "tone_bell" to "Колокольчик",
    "tone_radar" to "Радар", "tone_beep" to "Сигнал", "tone_ring" to "Звонок"
)

class MainActivity : ComponentActivity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        enableEdgeToEdge()
        Is24 = Store.is24(this)
        IsDark = Store.isDark(this)
        setContent { App() }
    }
}

fun repeatText(d: Set<Int>) = when {
    d.isEmpty() -> "Один раз"
    d.size == 7 -> "Каждый день"
    d == setOf(0, 1, 2, 3, 4) -> "По будням"
    d == setOf(5, 6) -> "По выходным"
    else -> d.sorted().joinToString(", ") { DayNames[it] }
}

fun toneUri(c: Context, name: String) = "android.resource://${c.packageName}/raw/$name"

fun soundTitle(c: Context, s: String): String = when {
    s.isEmpty() -> "По умолчанию"
    s.startsWith("android.resource://") -> Tones.firstOrNull { s.endsWith("/" + it.first) }?.second ?: "Мелодия"
    else -> try { RingtoneManager.getRingtone(c, Uri.parse(s))?.getTitle(c) ?: "Своя мелодия" } catch (e: Exception) { "Своя мелодия" }
}

@Composable
fun App() {
    val ctx = LocalContext.current
    var accent by remember { mutableIntStateOf(Store.accent(ctx)) }
    val alarms = remember { mutableStateListOf<Alarm>().apply { addAll(Store.alarms(ctx)) } }
    val zones = remember { mutableStateListOf<String>().apply { addAll(Store.zones(ctx)) } }
    var editing by remember { mutableStateOf<Alarm?>(null) }
    var addCity by remember { mutableStateOf(false) }
    var delCity by remember { mutableStateOf<String?>(null) }
    var delAlarm by remember { mutableStateOf<Alarm?>(null) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) perm.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    fun persist() = Store.saveAlarms(ctx, alarms.toList())
    fun remove(ids: Set<Int>) {
        ids.forEach { Scheduler.cancel(ctx, it) }
        alarms.removeAll { it.id in ids }; persist()
    }

    WpTheme(accent) {
        Box(Modifier.systemBarsPadding()) {
            val e = editing
            if (e != null) {
                EditScreen(
                    e,
                    onSave = { a ->
                        val na = if (a.id == 0) a.copy(id = (alarms.maxOfOrNull { it.id } ?: 0) + 1) else a
                        val i = alarms.indexOfFirst { it.id == na.id }
                        if (i >= 0) alarms[i] = na else alarms.add(na)
                        alarms.sortBy { it.hour * 60 + it.minute }
                        persist(); Scheduler.schedule(ctx, na)
                        Toast.makeText(ctx, na.untilText(), Toast.LENGTH_SHORT).show()
                        editing = null
                    },
                    onDelete = if (e.id != 0) ({ remove(setOf(e.id)); editing = null }) else null,
                    onCancel = { editing = null }
                )
            } else Main(
                alarms, zones, accent,
                onAccent = { accent = it; Store.saveAccent(ctx, it) },
                onNewAlarm = { editing = Alarm(0, 7, 0) },
                onEdit = { editing = it },
                onToggle = { a ->
                    val na = a.copy(enabled = !a.enabled)
                    alarms[alarms.indexOfFirst { it.id == a.id }] = na
                    persist(); Scheduler.schedule(ctx, na)
                    if (na.enabled) Toast.makeText(ctx, na.untilText(), Toast.LENGTH_SHORT).show()
                },
                onDelete = { remove(it) },
                onAddCity = { addCity = true },
                onAskDeleteCity = { delCity = it },
                onAskDeleteAlarm = { delAlarm = it }
            )
        }
        if (addCity) Box(Modifier.systemBarsPadding()) {
            ListPick(
                "добавить город",
                Cities.filter { it.first !in zones }.map { it.second },
                { i ->
                    val id = Cities.filter { it.first !in zones }[i].first
                    zones.add(id); Store.saveZones(ctx, zones); addCity = false
                },
                { addCity = false }
            )
        }
        delCity?.let { id ->
            Box(Modifier.systemBarsPadding()) {
                WpMessage("УДАЛИТЬ ГОРОД?", Cities.firstOrNull { it.first == id }?.second ?: id, "удалить", "отмена",
                    { zones.remove(id); Store.saveZones(ctx, zones); delCity = null }, { delCity = null })
            }
        }
        delAlarm?.let { a ->
            Box(Modifier.systemBarsPadding()) {
                WpMessage("УДАЛИТЬ БУДИЛЬНИК?", "%02d:%02d  %s".format(a.hour, a.minute, a.name.ifBlank { "Будильник" }), "удалить", "отмена",
                    { remove(setOf(a.id)); delAlarm = null }, { delAlarm = null })
            }
        }
    }
}

@Composable
fun Main(
    alarms: List<Alarm>, zones: MutableList<String>, accent: Int, onAccent: (Int) -> Unit,
    onNewAlarm: () -> Unit, onEdit: (Alarm) -> Unit, onToggle: (Alarm) -> Unit,
    onDelete: (Set<Int>) -> Unit, onAddCity: () -> Unit,
    onAskDeleteCity: (String) -> Unit, onAskDeleteAlarm: (Alarm) -> Unit
) {
    val ctx = LocalContext.current
    val titles = listOf("будильники", "мир", "таймер", "секундомер")
    val pager = rememberPagerState { titles.size }
    val scope = rememberCoroutineScope()
    var full by remember { mutableStateOf(Store.fullScreen(ctx)) }
    var selecting by remember { mutableStateOf(false) }
    val sel = remember { mutableStateListOf<Int>() }
    val menu = listOf<Pair<String, () -> Unit>>(
        (if (full) "блокировка: полный экран" else "блокировка: меню с кнопками") to { full = !full; Store.saveFullScreen(ctx, full) },
        (if (Is24) "формат времени: 24 ч" else "формат времени: 12 ч") to { Is24 = !Is24; Store.save24(ctx, Is24) },
        (if (IsDark) "тема: тёмная" else "тема: светлая") to { IsDark = !IsDark; Store.saveDark(ctx, IsDark) },
        ("цвет: " + AccentNames[accent]) to { onAccent((accent + 1) % Accents.size) }
    )
    Column(Modifier.fillMaxSize().turnstile()) {
        Text("ЧАСЫ И БУДИЛЬНИКИ", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 20.dp, top = 10.dp))
        Box(Modifier.fillMaxWidth().height(66.dp).clipToBounds()) {
            Row(
                Modifier.wrapContentWidth(Alignment.Start, unbounded = true).padding(start = 18.dp)
                    .offset { IntOffset((-(pager.currentPage + pager.currentPageOffsetFraction) * 230.dp.toPx()).roundToInt(), 0) }
            ) {
                titles.forEachIndexed { i, t ->
                    Text(
                        t, fontSize = 44.sp, fontWeight = Light, maxLines = 1,
                        color = if (pager.currentPage == i) Fg else Dim,
                        modifier = Modifier.width(230.dp).clickable { scope.launch { pager.animateScrollToPage(i) } }
                    )
                }
            }
        }
        HorizontalPager(pager, Modifier.weight(1f), userScrollEnabled = !selecting) { p ->
            when (p) {
                0 -> AlarmsTab(
                    alarms, selecting, sel, onEdit, onToggle,
                    onSel = { id -> if (id in sel) sel.remove(id) else sel.add(id) },
                    onDelete1 = onAskDeleteAlarm
                )
                1 -> WorldTab(zones, onAskDeleteCity)
                2 -> TimerTab()
                else -> StopwatchTab()
            }
        }
        if (selecting) Bar {
            Round("🗑", "удалить") { onDelete(sel.toSet()); sel.clear(); selecting = false }
            Round("✕", "отмена") { sel.clear(); selecting = false }
        } else AppBar(menu) {
            if (pager.currentPage == 0) {
                Round("+", "добавить", onClick = onNewAlarm)
                if (alarms.isNotEmpty()) Round("✓", "выбрать") { selecting = true }
            }
            if (pager.currentPage == 1) Round("+", "добавить", onClick = onAddCity)
        }
    }
}

@Composable
fun AlarmsTab(
    alarms: List<Alarm>, selecting: Boolean, sel: List<Int>,
    onEdit: (Alarm) -> Unit, onToggle: (Alarm) -> Unit, onSel: (Int) -> Unit, onDelete1: (Alarm) -> Unit
) {
    LazyColumn(contentPadding = PaddingValues(horizontal = 20.dp)) {
        if (alarms.isEmpty()) item { Text("Будильников нет. Нажмите «+», чтобы добавить.", color = Gray, fontSize = 18.sp, modifier = Modifier.padding(top = 20.dp)) }
        items(alarms, key = { it.id }) { a ->
            val dim = if (a.enabled) Fg else Dim
            Row(
                Modifier.fillMaxWidth()
                    .tilt(onLong = if (selecting) null else ({ onDelete1(a) })) { if (selecting) onSel(a.id) else onEdit(a) }
                    .padding(top = 8.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (selecting) { WpCheck(a.id in sel); Spacer(Modifier.width(14.dp)) }
                Column(Modifier.weight(1f)) {
                    BigTime(a.hour, a.minute, 52, dim)
                    Text(a.name.ifBlank { "Будильник" }, fontSize = 17.sp, color = dim)
                    Text(repeatText(a.days), fontSize = 14.sp, color = Gray)
                }
                if (!selecting) Column(horizontalAlignment = Alignment.End) {
                    WpSwitch(a.enabled) { onToggle(a) }
                    Text(if (a.enabled) "Вкл." else "Выкл.", fontSize = 13.sp, color = Gray)
                }
            }
        }
    }
}

@Composable
fun WorldTab(zones: List<String>, onAskDelete: (String) -> Unit) {
    val now by rememberNow(1000)
    val here = ZoneId.systemDefault()
    val ru = Locale("ru")
    LazyColumn(contentPadding = PaddingValues(horizontal = 20.dp)) {
        item {
            val z = Instant.ofEpochMilli(now).atZone(here)
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Здесь", fontSize = 24.sp, color = LocalAccent.current)
                    Text(z.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", ru)), fontSize = 14.sp, color = Gray)
                }
                BigTime(z.hour, z.minute, 40)
            }
        }
        items(zones.toList()) { id ->
            val z = Instant.ofEpochMilli(now).atZone(ZoneId.of(id))
            val l = Instant.ofEpochMilli(now).atZone(here)
            val dd = z.toLocalDate().toEpochDay() - l.toLocalDate().toEpochDay()
            val off = (z.offset.totalSeconds - l.offset.totalSeconds) / 3600.0
            val offT = if (off == 0.0) "то же время" else (if (off % 1.0 == 0.0) "%+d ч".format(off.toInt()) else "%+.1f ч".format(off))
            val day = when (dd) { 0L -> "сегодня"; 1L -> "завтра"; -1L -> "вчера"; else -> "" }
            Row(
                Modifier.fillMaxWidth().tilt(onLong = { onAskDelete(id) }) {}.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(Cities.firstOrNull { it.first == id }?.second ?: id.substringAfter('/').replace('_', ' '), fontSize = 24.sp)
                    Text(listOf(day, offT).filter { it.isNotEmpty() }.joinToString(", "), fontSize = 14.sp, color = Gray)
                }
                BigTime(z.hour, z.minute, 40)
            }
        }
        item { Text("Удерживайте город, чтобы удалить", fontSize = 12.sp, color = Gray, modifier = Modifier.padding(top = 12.dp)) }
    }
}

fun fmtTimer(ms: Long): String {
    val s = (ms + 999) / 1000
    return "%d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60)
}

@Composable
fun TimerTab() {
    val ctx = LocalContext.current
    var end by remember { mutableLongStateOf(Store.timerEnd(ctx).takeIf { it > System.currentTimeMillis() } ?: 0L) }
    var paused by remember { mutableLongStateOf(0L) }
    var h by remember { mutableIntStateOf(0) }
    var m by remember { mutableIntStateOf(1) }
    var s by remember { mutableIntStateOf(0) }
    val now by rememberNow(100)
    val left = if (end > 0) (end - now).coerceAtLeast(0) else paused
    LaunchedEffect(left, end) { if (end > 0 && left == 0L) { end = 0; Store.saveTimerEnd(ctx, 0) } }
    fun run(ms: Long) { end = System.currentTimeMillis() + ms; paused = 0; Store.saveTimerEnd(ctx, end); Scheduler.timer(ctx, end) }
    fun stop() { end = 0; paused = 0; Store.saveTimerEnd(ctx, 0); Scheduler.cancelTimer(ctx) }

    Column(Modifier.fillMaxSize().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (end == 0L && paused == 0L) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Wheel(24, h, Modifier.weight(1f)) { h = it }
                Wheel(60, m, Modifier.weight(1f)) { m = it }
                Wheel(60, s, Modifier.weight(1f)) { s = it }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceAround) {
                Text("часы", color = Gray, fontSize = 13.sp); Text("минуты", color = Gray, fontSize = 13.sp); Text("секунды", color = Gray, fontSize = 13.sp)
            }
            Spacer(Modifier.height(36.dp))
            Round("▶", "старт", 64) { val t = (h * 3600L + m * 60L + s) * 1000; if (t > 0) run(t) }
        } else {
            Spacer(Modifier.height(40.dp))
            Text(fmtTimer(left), fontSize = 64.sp, fontWeight = Light)
            Spacer(Modifier.height(36.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(36.dp)) {
                if (end > 0) Round("⏸", "пауза", 64) { val l = end - System.currentTimeMillis(); stop(); paused = l }
                else Round("▶", "продолжить", 64) { run(paused) }
                Round("■", "сброс", 64) { stop() }
            }
        }
    }
}

@Composable
fun StopwatchTab() {
    var acc by rememberSaveable { mutableLongStateOf(0L) }
    var start by rememberSaveable { mutableLongStateOf(0L) }
    val laps = remember { mutableStateListOf<Long>() }
    val now by rememberNow(30)
    val total = acc + if (start > 0) now - start else 0
    fun f(ms: Long) = "%02d:%02d.%02d".format(ms / 60000, ms / 1000 % 60, ms / 10 % 100)
    Column(Modifier.fillMaxSize().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(f(total), fontSize = 64.sp, fontWeight = Light)
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            if (start > 0) Round("⏸", "пауза", 64) { acc = total; start = 0 }
            else Round("▶", "старт", 64) { start = System.currentTimeMillis() }
            Round("⚑", "круг", 64) { if (total > 0) laps.add(0, total) }
            Round("■", "сброс", 64) { acc = 0; start = 0; laps.clear() }
        }
        Spacer(Modifier.height(20.dp))
        LazyColumn(Modifier.fillMaxWidth()) {
            items(laps.size) { i ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text("Круг ${laps.size - i}", color = Gray, modifier = Modifier.weight(1f))
                    Text(f(laps[i] - laps.getOrElse(i + 1) { 0L }), fontSize = 20.sp, fontWeight = Light)
                }
            }
        }
    }
}

@Composable
fun TimePickerPage(h0: Int, m0: Int, onDone: (Int, Int) -> Unit, onCancel: () -> Unit) {
    var h by remember { mutableIntStateOf(h0) }
    var m by remember { mutableIntStateOf(m0) }
    Column(Modifier.fillMaxSize().turnstile()) {
        Text("БУДИЛЬНИКИ", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 20.dp, top = 10.dp))
        Text("время", fontSize = 44.sp, fontWeight = Light, modifier = Modifier.padding(start = 18.dp, bottom = 16.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            if (Is24) {
                Wheel(24, h, Modifier.weight(1f)) { h = it }
                Wheel(60, m, Modifier.weight(1f)) { m = it }
            } else {
                Wheel(12, (h + 11) % 12, Modifier.weight(1f), (1..12).map { it.toString() }) { i -> h = (i + 1) % 12 + if (h >= 12) 12 else 0 }
                Wheel(60, m, Modifier.weight(1f)) { m = it }
                Wheel(2, if (h >= 12) 1 else 0, Modifier.weight(1f), listOf("AM", "PM")) { p -> h = h % 12 + if (p == 1) 12 else 0 }
            }
        }
        Spacer(Modifier.weight(1f))
        Bar {
            Round("✓", "готово") { onDone(h, m) }
            Round("✕", "отмена", onClick = onCancel)
        }
    }
}

@Composable
fun EditScreen(init: Alarm, onSave: (Alarm) -> Unit, onDelete: (() -> Unit)?, onCancel: () -> Unit) {
    val ctx = LocalContext.current
    val ac = LocalAccent.current
    var h by remember { mutableIntStateOf(init.hour) }
    var m by remember { mutableIntStateOf(init.minute) }
    var name by remember { mutableStateOf(init.name) }
    var days by remember { mutableStateOf(init.days) }
    var custom by remember { mutableStateOf(init.days.isNotEmpty() && repeatText(init.days).contains(",")) }
    var sound by remember { mutableStateOf(init.sound) }
    var snooze by remember { mutableIntStateOf(init.snooze) }
    var picking by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    var dlg by remember { mutableIntStateOf(0) }   // 1 повтор, 2 мелодия, 3 повтор сигнала

    val pickSystem = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.let { IntentCompat.getParcelableExtra(it, RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java) }
            ?.let { sound = it.toString() }
    }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            ctx.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            sound = it.toString()
        }
    }

    if (picking) {
        TimePickerPage(h, m, { nh, nm -> h = nh; m = nm; picking = false }, { picking = false })
        return
    }

    Column(Modifier.fillMaxSize().turnstile()) {
        Text("БУДИЛЬНИКИ", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 20.dp, top = 10.dp))
        Text(if (init.id == 0) "добавить" else "изменить", fontSize = 44.sp, fontWeight = Light, modifier = Modifier.padding(start = 18.dp, bottom = 8.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Label("время")
            Box(Modifier.fillMaxWidth().background(Panel).clickable { picking = true }.padding(horizontal = 10.dp, vertical = 4.dp)) { BigTime(h, m, 40) }
            Label("название")
            BasicTextField(
                name, { name = it.take(24) }, singleLine = true,
                textStyle = TextStyle(color = Color.Black, fontSize = 20.sp), cursorBrush = SolidColor(Color.Black),
                modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }
                    .background(if (focused) Color.White else FieldBg).border(2.dp, if (focused) ac else FieldBg).padding(8.dp)
            )
            Field("повтор", if (custom) "Выбранные дни" else repeatText(days)) { dlg = 1 }
            if (custom) {
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
                    DayNames.forEachIndexed { i, d ->
                        Box(
                            Modifier.weight(1f).height(40.dp).background(if (i in days) ac else Panel)
                                .clickable { days = if (i in days) days - i else days + i },
                            contentAlignment = Alignment.Center
                        ) { Text(d, fontSize = 13.sp, color = if (i in days) Color.White else Fg) }
                    }
                }
            }
            Field("мелодия", soundTitle(ctx, sound)) { dlg = 2 }
            Field("повтор сигнала", if (snooze == 0) "Выкл." else "$snooze мин") { dlg = 3 }
            if (onDelete != null) {
                Spacer(Modifier.height(20.dp))
                Text("удалить", fontSize = 16.sp, modifier = Modifier.border(2.dp, Fg).clickable { onDelete() }.padding(horizontal = 22.dp, vertical = 8.dp))
            }
            Spacer(Modifier.height(16.dp))
        }
        Bar {
            Round("✓", "сохранить") { onSave(init.copy(hour = h, minute = m, name = name.trim(), days = days, enabled = true, sound = sound, snooze = snooze)) }
            Round("✕", "отмена", onClick = onCancel)
        }
    }

    when (dlg) {
        1 -> ListPick("повтор", listOf("Один раз", "Каждый день", "По будням", "По выходным", "Выбранные дни"), { i ->
            when (i) {
                0 -> { days = emptySet(); custom = false }
                1 -> { days = (0..6).toSet(); custom = false }
                2 -> { days = setOf(0, 1, 2, 3, 4); custom = false }
                3 -> { days = setOf(5, 6); custom = false }
                else -> custom = true
            }
            dlg = 0
        }, { dlg = 0 }, selected = when {
            custom -> 4; days.isEmpty() -> 0; days.size == 7 -> 1; days == setOf(0, 1, 2, 3, 4) -> 2; days == setOf(5, 6) -> 3; else -> 4
        })
        2 -> ListPick("мелодия", listOf("По умолчанию") + Tones.map { it.second } + listOf("Системные мелодии…", "Свой файл…"), { i ->
            dlg = 0
            when {
                i == 0 -> sound = ""
                i <= Tones.size -> sound = toneUri(ctx, Tones[i - 1].first)
                i == Tones.size + 1 -> pickSystem.launch(Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                    putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM or RingtoneManager.TYPE_RINGTONE)
                    putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                })
                else -> pickFile.launch(arrayOf("audio/*"))
            }
        }, { dlg = 0 }, selected = if (sound.isEmpty()) 0 else Tones.indexOfFirst { sound.endsWith("/" + it.first) }.let { if (it >= 0) it + 1 else -1 })
        3 -> {
            val o = listOf(5, 10, 15, 20, 25, 30, 0)
            ListPick("повтор сигнала", o.map { if (it == 0) "Выкл." else "$it мин" }, { i -> snooze = o[i]; dlg = 0 }, { dlg = 0 }, selected = o.indexOf(snooze))
        }
    }
}

@Composable
private fun Field(label: String, value: String, onClick: () -> Unit) {
    Label(label)
    Text(value, fontSize = 20.sp, fontWeight = Light, modifier = Modifier.fillMaxWidth().background(Panel).clickable(onClick = onClick).padding(10.dp))
}

@Composable
private fun Label(t: String) = Text(t, fontSize = 14.sp, color = LabelC, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
