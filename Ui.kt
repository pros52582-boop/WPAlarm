package com.example.wpalarm

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlin.math.abs

val Accents = listOf(0xFF1BA1E2, 0xFF0050EF, 0xFF60A917, 0xFFE51400, 0xFFF0A30A, 0xFFAA00FF).map { Color(it) }
val AccentNames = listOf("голубой", "синий", "зелёный", "красный", "жёлтый", "фиолетовый")
val LocalAccent = compositionLocalOf { Accents[0] }
val Gray = Color(0xFF9A9A9A)
val Light = FontWeight.Light

/** Формат времени: true = 24 ч, false = 12 ч с AM/PM. */
var Is24 by mutableStateOf(true)
/** Тема: true = тёмная (классическая WP), false = светлая. */
var IsDark by mutableStateOf(true)

val Fg get() = if (IsDark) Color.White else Color.Black
val Bg get() = if (IsDark) Color.Black else Color.White
val Panel get() = if (IsDark) Color(0xFF2B2B2B) else Color(0xFFD9D9D9)
val BarBg get() = if (IsDark) Color(0xFF1F1F1F) else Color(0xFFE6E6E6)
val Dim get() = if (IsDark) Color(0xFF6D6D6D) else Color(0xFFA6A6A6)
val LabelC get() = if (IsDark) Color(0xFFBBBBBB) else Color(0xFF555555)
val FieldBg get() = if (IsDark) Color(0xFFCCCCCC) else Color(0xFFD9D9D9)

/** Если положить selawik_light.ttf / selawik_regular.ttf / selawik_semibold.ttf в res/font — они подхватятся сами. */
private fun loadFont(c: Context): FontFamily {
    fun id(n: String) = c.resources.getIdentifier(n, "font", c.packageName)
    val l = id("selawik_light"); val r = id("selawik_regular"); val b = id("selawik_semibold")
    val fonts = buildList {
        if (l != 0) add(Font(l, FontWeight.Light))
        if (r != 0) { add(Font(r, FontWeight.Normal)); add(Font(r, FontWeight.Medium)) }
        if (b != 0) add(Font(b, FontWeight.SemiBold))
    }
    return if (fonts.isEmpty()) FontFamily.Default else FontFamily(fonts)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WpTheme(accent: Int, content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val dark = IsDark
    val fam = remember { loadFont(ctx) }
    SideEffect {
        val tr = android.graphics.Color.TRANSPARENT
        val st = if (dark) SystemBarStyle.dark(tr) else SystemBarStyle.light(tr, tr)
        (ctx as? ComponentActivity)?.enableEdgeToEdge(st, st)
    }
    CompositionLocalProvider(LocalAccent provides Accents[accent], LocalRippleConfiguration provides null) {
        MaterialTheme(
            colorScheme = if (dark) darkColorScheme(background = Bg, surface = Bg) else lightColorScheme(background = Bg, surface = Bg)
        ) {
            Surface(Modifier.fillMaxSize(), color = Bg, contentColor = Fg) {
                ProvideTextStyle(LocalTextStyle.current.copy(fontFamily = fam)) { content() }
            }
        }
    }
}

@Composable
fun rememberNow(stepMs: Long = 1000): State<Long> =
    produceState(System.currentTimeMillis()) { while (true) { value = System.currentTimeMillis(); delay(stepMs) } }

/** Крупное время; в 12-часовом формате мелкая отметка AM/PM рядом. */
@Composable
fun BigTime(h: Int, m: Int, size: Int, color: Color = Fg) {
    val t = if (Is24) "%02d:%02d".format(h, m) else "%d:%02d".format(if (h % 12 == 0) 12 else h % 12, m)
    Row(verticalAlignment = Alignment.Bottom) {
        Text(t, fontSize = size.sp, fontWeight = Light, color = color)
        if (!Is24) Text(
            if (h < 12) "AM" else "PM", fontSize = (size / 3).sp, color = color,
            modifier = Modifier.padding(start = 4.dp, bottom = (size / 6).dp)
        )
    }
}

/** Фирменный «наклон» плитки при нажатии, как в WP. */
fun Modifier.tilt(onLong: (() -> Unit)? = null, onClick: () -> Unit): Modifier = composed {
    var rx by remember { mutableFloatStateOf(0f) }
    var ry by remember { mutableFloatStateOf(0f) }
    var sc by remember { mutableFloatStateOf(1f) }
    val ax by animateFloatAsState(rx, tween(90), label = "rx")
    val ay by animateFloatAsState(ry, tween(90), label = "ry")
    val asc by animateFloatAsState(sc, tween(90), label = "sc")
    this
        .graphicsLayer { rotationX = ax; rotationY = ay; scaleX = asc; scaleY = asc; cameraDistance = 12f * density }
        .pointerInput(onLong != null) {
            detectTapGestures(
                onPress = { o ->
                    ry = ((o.x / size.width) - .5f) * 18f
                    rx = -((o.y / size.height) - .5f) * 18f
                    sc = .97f
                    tryAwaitRelease()
                    rx = 0f; ry = 0f; sc = 1f
                },
                onLongPress = onLong?.let { f -> { _: Offset -> f() } },
                onTap = { onClick() }
            )
        }
}

/** Анимация «турникет» при появлении страницы. */
fun Modifier.turnstile(): Modifier = composed {
    val a = remember { Animatable(-60f) }
    LaunchedEffect(Unit) { a.animateTo(0f, tween(300, easing = FastOutSlowInEasing)) }
    graphicsLayer {
        rotationY = a.value
        transformOrigin = TransformOrigin(0f, 0.5f)
        cameraDistance = 16f * density
        alpha = 1f - abs(a.value) / 90f
    }
}

@Composable
fun WpSwitch(on: Boolean, onClick: () -> Unit) {
    val ac = LocalAccent.current
    Box(
        Modifier.size(58.dp, 26.dp).background(if (on) ac else Color.Transparent)
            .border(2.dp, if (on) ac else Fg).clickable(onClick = onClick)
    ) {
        Box(
            Modifier.align(if (on) Alignment.CenterEnd else Alignment.CenterStart)
                .padding(3.dp).fillMaxHeight().width(16.dp).background(if (on) Color.White else Fg)
        )
    }
}

@Composable
fun WpCheck(on: Boolean) =
    Box(
        Modifier.size(28.dp).border(2.dp, Fg).background(if (on) LocalAccent.current else Color.Transparent),
        contentAlignment = Alignment.Center
    ) { if (on) Glyph("✓", 16.dp) }

@Composable
fun Bar(content: @Composable RowScope.() -> Unit) = Row(
    Modifier.fillMaxWidth().height(60.dp).background(BarBg),
    Arrangement.spacedBy(26.dp, Alignment.CenterHorizontally), Alignment.CenterVertically, content = content
)

/** Круглая кнопка: при нажатии заливается, без «ряби» Material, как в WP. */
@Composable
fun Round(sym: String, label: String? = null, size: Int = 34, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val down by src.collectIsPressedAsState()
    Column(Modifier.clickable(interactionSource = src, indication = null, onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(size.dp).background(if (down) Fg else Color.Transparent, CircleShape).border(2.dp, Fg, CircleShape),
            contentAlignment = Alignment.Center
        ) { Glyph(sym, (size * 0.5f).dp, if (down) Bg else Fg) }
        if (label != null) Text(label, fontSize = 10.sp)
    }
}

/** Панель приложения: значки по центру, «…» справа раскрывает меню текстом вверх, как в WP 8.1. */
@Composable
fun AppBar(menu: List<Pair<String, () -> Unit>>, content: @Composable RowScope.() -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        if (open) Column(Modifier.fillMaxWidth().background(BarBg).padding(horizontal = 20.dp, vertical = 6.dp)) {
            menu.forEach { (t, a) ->
                Text(t, fontSize = 17.sp, modifier = Modifier.fillMaxWidth().tilt { a() }.padding(vertical = 10.dp))
            }
        }
        Box(Modifier.fillMaxWidth().height(60.dp).background(BarBg)) {
            Row(Modifier.align(Alignment.Center), Arrangement.spacedBy(26.dp), Alignment.CenterVertically, content = content)
            Box(
                Modifier.align(Alignment.CenterEnd)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { open = !open }
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) { Glyph("…", 26.dp) }
        }
    }
}

@Composable
fun Glyph(sym: String, box: Dp, tint: Color = Fg) {
    val fg = tint
    Canvas(Modifier.size(box)) {
        val w = this.size.width
        val sw = 2.dp.toPx()
        fun l(x1: Float, y1: Float, x2: Float, y2: Float) =
            drawLine(fg, Offset(x1 * w, y1 * w), Offset(x2 * w, y2 * w), sw, StrokeCap.Round)
        fun p(vararg pts: Pair<Float, Float>, closed: Boolean = false) {
            val path = Path().apply {
                moveTo(pts[0].first * w, pts[0].second * w)
                pts.drop(1).forEach { lineTo(it.first * w, it.second * w) }
                if (closed) close()
            }
            drawPath(path, fg, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        when (sym) {
            "+" -> { l(.5f, .1f, .5f, .9f); l(.1f, .5f, .9f, .5f) }
            "✓" -> p(.1f to .55f, .4f to .85f, .9f to .2f)
            "✕" -> { l(.15f, .15f, .85f, .85f); l(.85f, .15f, .15f, .85f) }
            "▶" -> p(.25f to .1f, .8f to .5f, .25f to .9f, closed = true)
            "⏸" -> { l(.3f, .15f, .3f, .85f); l(.7f, .15f, .7f, .85f) }
            "■" -> p(.15f to .15f, .85f to .15f, .85f to .85f, .15f to .85f, closed = true)
            "⚑" -> { l(.2f, .1f, .2f, .95f); p(.2f to .15f, .85f to .3f, .2f to .5f, closed = true) }
            "🗑" -> { l(.12f, .25f, .88f, .25f); l(.4f, .1f, .6f, .1f); l(.4f, .1f, .4f, .25f); l(.6f, .1f, .6f, .25f); p(.25f to .25f, .3f to .9f, .7f to .9f, .75f to .25f) }
            else -> listOf(.15f, .5f, .85f).forEach { drawCircle(fg, sw * .9f, Offset(it * w, .5f * w)) }
        }
    }
}

/** Окно сообщения WP: панель сверху на затемнённом фоне, две кнопки в ряд. */
@Composable
fun WpMessage(title: String, text: String, ok: String, cancel: String, onOk: () -> Unit, onCancel: () -> Unit) {
    BackHandler(onBack = onCancel)
    Box(
        Modifier.fillMaxSize().background(Color(0x99000000))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onCancel)
    ) {
        Column(
            Modifier.fillMaxWidth().background(BarBg)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .padding(20.dp)
        ) {
            Text(title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text(text, fontSize = 18.sp, fontWeight = Light)
            Spacer(Modifier.height(22.dp))
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                listOf(ok to onOk, cancel to onCancel).forEach { (t, a) ->
                    Text(
                        t, fontSize = 18.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f).border(2.dp, Fg).tilt { a() }.padding(vertical = 10.dp)
                    )
                }
            }
        }
    }
}

/** Полноэкранный выбор из списка (ListPicker WP): крупные строки, выбранная — цветом акцента. */
@Composable
fun ListPick(title: String, options: List<String>, onPick: (Int) -> Unit, onDismiss: () -> Unit, selected: Int = -1) {
    BackHandler(onBack = onDismiss)
    Column(
        Modifier.fillMaxSize().background(Bg).turnstile()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
    ) {
        Text("ЧАСЫ И БУДИЛЬНИКИ", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 20.dp, top = 10.dp))
        Text(title, fontSize = 44.sp, fontWeight = Light, modifier = Modifier.padding(start = 18.dp, bottom = 12.dp))
        LazyColumn(contentPadding = PaddingValues(horizontal = 20.dp)) {
            items(options.size) { i ->
                Text(
                    options[i], fontSize = 30.sp, fontWeight = Light,
                    color = if (i == selected) LocalAccent.current else Fg,
                    modifier = Modifier.fillMaxWidth().tilt { onPick(i) }.padding(vertical = 8.dp)
                )
            }
        }
    }
}

/** Барабан по кругу, как в WP: центральное значение ярче соседних. */
@Composable
fun Wheel(count: Int, initial: Int, modifier: Modifier = Modifier, labels: List<String>? = null, onChange: (Int) -> Unit) {
    val base = count * 200
    val st = rememberLazyListState(base + initial - 1)
    val fling = rememberSnapFlingBehavior(st)
    val cb by rememberUpdatedState(onChange)
    val half = with(LocalDensity.current) { 24.dp.toPx() }
    val center by remember { derivedStateOf { st.firstVisibleItemIndex + if (st.firstVisibleItemScrollOffset > half) 2 else 1 } }
    LaunchedEffect(st) {
        snapshotFlow { st.isScrollInProgress }.filter { !it }
            .collect { cb((st.firstVisibleItemIndex + 1) % count) }
    }
    Box(modifier.height(144.dp).background(Panel)) {
        LazyColumn(state = st, flingBehavior = fling) {
            items(count * 400) { i ->
                Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.Center) {
                    Text(
                        labels?.get(i % count) ?: "%02d".format(i % count), fontSize = 30.sp, fontWeight = Light,
                        color = if (i == center) Fg else Fg.copy(alpha = .4f)
                    )
                }
            }
        }
        Box(Modifier.align(Alignment.Center).fillMaxWidth().height(48.dp).border(2.dp, LocalAccent.current))
    }
}
