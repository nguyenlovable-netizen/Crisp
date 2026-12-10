package com.crisp.app

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.clipPath
import kotlin.math.cos
import kotlinx.coroutines.delay
import android.graphics.SweepGradient
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/** Thanh chế độ kiểu iPhone: mục đang chọn luôn nằm giữa, vuốt để đổi. */
@Composable
fun ModeCarousel(items: List<String>, selected: Int, modifier: Modifier, onSelect: (Int) -> Unit) {
    val itemW = 96.dp
    val pos by animateFloatAsState(selected.toFloat(), spring(dampingRatio = 0.78f, stiffness = 380f), label = "mode")
    val cur by rememberUpdatedState(selected)
    val pick by rememberUpdatedState(onSelect)
    BoxWithConstraints(modifier.height(42.dp).clipToBounds().pointerInput(Unit) {
        var acc = 0f
        detectHorizontalDragGestures(onDragStart = { acc = 0f }) { c, d ->
            c.consume(); acc += d
            if (abs(acc) > itemW.toPx() * 0.5f) {
                pick((cur + if (acc < 0) 1 else -1).coerceIn(0, items.lastIndex)); acc = 0f
            }
        }
    }) {
        val mid = (maxWidth - itemW) / 2
        Box(Modifier.offset(x = mid).width(itemW).fillMaxHeight().clip(CircleShape).background(Color(0xFF161618))
            .border(1.dp, Color(0x2EFFFFFF), CircleShape))
        items.forEachIndexed { i, t ->
            Box(Modifier.offset { IntOffset((mid.toPx() + (i - pos) * itemW.toPx()).roundToInt(), 0) }.width(itemW).fillMaxHeight()
                .graphicsLayer { alpha = (1f - abs(i - pos) * 0.3f).coerceIn(0f, 1f) }
                .clickable(remember { MutableInteractionSource() }, null) { pick(i) }, Alignment.Center) {
                Text(t, color = if (i == selected) Gold else Color.White, fontSize = 12.sp, maxLines = 1, softWrap = false, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Viền sáng nhiều màu chạy quanh khi đang tinh chỉnh ảnh. Nếu có [bounds] thì chỉ vẽ BÊN TRONG khung đó (không tràn ra ngoài ảnh). */
@Composable
fun AiGlow(modifier: Modifier, sparkles: Boolean = false, bounds: androidx.compose.ui.geometry.Rect? = null, radius: Float = 28f) {
    val t = rememberInfiniteTransition(label = "ai")
    val a by t.animateFloat(0f, 360f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "a")
    val colors = remember { longArrayOf(0xFF5AC8FA, 0xFFAF52DE, 0xFFFF2D80, 0xFFFF9F0A, 0xFF5AC8FA).map { it.toInt() }.toIntArray() }
    Canvas(modifier) {
        val r = bounds ?: androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height)
        val c = r.center
        val shader = SweepGradient(c.x, c.y, colors, null)
        shader.setLocalMatrix(android.graphics.Matrix().apply { setRotate(a, c.x, c.y) })
        val brush = ShaderBrush(shader)
        val breathe = 1f + 0.12f * sin(a * 0.0524f)
        val cr = CornerRadius(radius.dp.toPx())
        val clip = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(r, cr)) }
        // Cắt theo khung ảnh: viền chỉ nằm trong ảnh, nửa ngoài của nét vẽ bị bỏ
        clipPath(clip) {
            // Viền dịu: lớp tỏa mỏng + lõi mảnh, bớt chói
            listOf(14f to 0.10f, 6f to 0.22f, 2.5f to 0.7f).forEach { (w, al) ->
                drawRoundRect(brush, r.topLeft, r.size, cr, alpha = al, style = Stroke(w.dp.toPx() * 2f * breathe))
            }
            if (sparkles) for (i in 0 until 16) {
                val phase = (a / 360f + i * 0.137f) % 1f
                val x = r.left + r.width * ((i * 0.618f) % 1f)
                val y = r.top + r.height * (((i * 0.383f) % 1f) - phase * 0.12f)
                val k = sin(phase * 3.14159f)
                drawCircle(Color.White.copy(alpha = k.coerceIn(0f, 1f) * 0.5f), 1.8.dp.toPx() * k, Offset(x, y))
            }
        }
    }
}

/** Biểu tượng đồng hồ hẹn giờ vẽ nét, thay cho emoji. */
fun DrawScope.drawTimer(c: Color, running: Boolean) {
    val sw = 1.7.dp.toPx(); val r = size.width * 0.44f
    val o = Offset(size.width / 2, size.height * 0.56f)
    drawCircle(c, r, o, style = Stroke(sw))
    drawLine(c, Offset(o.x, o.y - r), Offset(o.x, o.y - r - 2.5.dp.toPx()), sw, StrokeCap.Round)
    drawLine(c, Offset(o.x - 3.dp.toPx(), o.y - r - 2.5.dp.toPx()), Offset(o.x + 3.dp.toPx(), o.y - r - 2.5.dp.toPx()), sw, StrokeCap.Round)
    if (!running) drawLine(c, o, Offset(o.x + r * 0.42f, o.y - r * 0.42f), sw, StrokeCap.Round)
}

/** Thước cân bằng: tự hiện khi máy nghiêng, chuyển vàng khi thẳng rồi tự ẩn. */
@Composable
fun LevelLine(tilt: Int) {
    val base = ((tilt + 45) / 90 * 90) % 360
    var dev = tilt - base; if (dev > 180) dev -= 360; if (dev < -180) dev += 360
    val level = abs(dev) <= 1
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(level, abs(dev) <= 30) {
        show = abs(dev) <= 30
        if (level) { delay(1200); show = false }
    }
    val smooth by animateFloatAsState(if (level) 0f else dev.toFloat(), spring(stiffness = 300f), label = "level")
    val alpha by animateFloatAsState(if (show) 1f else 0f, tween(220), label = "levelA")
    if (alpha < 0.01f) return
    val col = if (level) Gold else Color.White
    Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }, Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val len = 64.dp.toPx(); val gap = 10.dp.toPx(); val side = 26.dp.toPx(); val y = center.y
            rotate(-base.toFloat()) {
                drawLine(col, Offset(center.x - len - gap - side, y), Offset(center.x - len - gap, y), 1.5.dp.toPx(), StrokeCap.Round)
                drawLine(col, Offset(center.x + len + gap, y), Offset(center.x + len + gap + side, y), 1.5.dp.toPx(), StrokeCap.Round)
            }
            rotate(-(base + smooth)) { drawLine(col, Offset(center.x - len, y), Offset(center.x + len, y), 2.dp.toPx(), StrokeCap.Round) }
        }
        Text("${abs(dev)}°", Modifier.offset(y = 20.dp).graphicsLayer { rotationZ = UiRot.value }, color = col, fontSize = 12.sp)
    }
}

/** Mở app: máy ảnh hiện ra, nút chụp nhấn xuống, đèn loé tia sáng rồi vào khung ngắm. */
@Composable
fun Splash(name: String) {
    var gone by remember { mutableStateOf(false) }
    val enter = remember { Animatable(0f) }
    val press = remember { Animatable(0f) }
    val flash = remember { Animatable(0f) }
    val out = remember { Animatable(0f) }
    var shot by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        enter.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 220f))
        press.animateTo(1f, tween(110))
        shot = true
        flash.animateTo(1f, tween(240, easing = FastOutSlowInEasing))
        press.animateTo(0f, tween(80))
        out.animateTo(1f, tween(450))
        gone = true
    }
    if (gone) return
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }) {
        Canvas(Modifier.fillMaxSize()) {
            val u = 1.dp.toPx(); val c = center
            val fade = (1f - out.value).coerceIn(0f, 1f)
            // nền đen và máy ảnh biến mất ngay dưới ánh loé
            if (out.value == 0f) {
                drawRect(Color.Black)
                val k = 0.7f + 0.3f * enter.value
                val w = 190 * u * k; val h = 128 * u * k
                val left = c.x - w / 2; val top = c.y - h / 2
                drawRoundRect(Color(0xFF8E8E93), Offset(left + 22 * u, top - 12 * u + press.value * 8 * u), Size(34 * u, 18 * u), CornerRadius(5 * u))
                drawRoundRect(Color(0xFF3A3A3C), Offset(c.x - 36 * u, top - 18 * u), Size(72 * u, 32 * u), CornerRadius(10 * u))
                drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF48484A), Color(0xFF1C1C1E)), top, top + h),
                    Offset(left, top), Size(w, h), CornerRadius(24 * u))
                drawCircle(Color(0xFF0B0B0D), 45 * u * k, c)
                drawCircle(Color(0xFFC7C7CC), 45 * u * k, c, style = Stroke(4 * u))
                drawCircle(Brush.radialGradient(listOf(Color(0xFF6AB7FF), Color(0xFF14306B), Color.Black), c, 33 * u * k), 33 * u * k, c)
                drawCircle(Color.White.copy(alpha = 0.7f), 6 * u, Offset(c.x - 12 * u, c.y - 12 * u))
                drawRoundRect(Color(0xFFFFF4C2), Offset(left + w - 46 * u, top + 12 * u), Size(30 * u, 15 * u), CornerRadius(4 * u))
            }
            val f = flash.value
            if (shot) {
                val src = Offset(c.x + 64 * u, c.y - 44 * u)
                for (i in 0 until 14) {
                    val a = i * 0.4488f + 0.2f
                    val len = size.height * f * (if (i % 2 == 0) 0.75f else 0.4f)
                    val end = Offset(src.x + cos(a) * len, src.y + sin(a) * len)
                    drawLine(Brush.linearGradient(listOf(Color.White.copy(alpha = fade), Color.Transparent), src, end), src, end,
                        (if (i % 2 == 0) 5 else 2) * u, StrokeCap.Round)
                }
                drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = fade), Color.Transparent), src, 40 * u + size.height * f),
                    40 * u + size.height * f, src)
                drawRect(Color.White.copy(alpha = (f * f * fade).coerceIn(0f, 1f)))
            }
        }
        if (!shot) Text(name, Modifier.align(Alignment.Center).offset(y = 112.dp).graphicsLayer { alpha = enter.value.coerceIn(0f, 1f) },
            color = Color.White, fontSize = 22.sp, letterSpacing = 4.sp)
    }
}
