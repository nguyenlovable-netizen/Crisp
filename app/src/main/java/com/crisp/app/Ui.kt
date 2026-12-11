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
import androidx.compose.ui.graphics.PathFillType
import kotlinx.coroutines.launch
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
        Box(Modifier.offset(x = mid).width(itemW).fillMaxHeight().clip(CircleShape).background(Brush.verticalGradient(listOf(Color(0xFF2A2A2D), Color(0xFF131315))))
            .border(1.dp, Brush.verticalGradient(listOf(Color(0x66FFD60A), Color(0x1AFFD60A))), CircleShape))
        items.forEachIndexed { i, t ->
            Box(Modifier.offset { IntOffset((mid.toPx() + (i - pos) * itemW.toPx()).roundToInt(), 0) }.width(itemW).fillMaxHeight()
                .graphicsLayer { alpha = (1f - abs(i - pos) * 0.3f).coerceIn(0f, 1f) }
                .clickable(remember { MutableInteractionSource() }, null) { pick(i) }, Alignment.Center) {
                Text(t, color = if (i == selected) Gold else Color.White, fontSize = 12.sp, maxLines = 1, softWrap = false, fontWeight = FontWeight.SemiBold)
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

/** Mở app: ống kính kính-lỏng hiện ra, khẩu độ mở dần, ánh sáng quét qua rồi vòng khẩu độ nở ra để lộ khung ngắm. */
@Composable
fun Splash(name: String) {
    var gone by remember { mutableStateOf(false) }
    val enter = remember { Animatable(0f) }
    val open = remember { Animatable(0f) }
    val sweep = remember { Animatable(0f) }
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { sweep.animateTo(1f, tween(1100, delayMillis = 250, easing = FastOutSlowInEasing)) }
        enter.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 200f))
        open.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
        reveal.animateTo(1f, tween(560, easing = CubicBezierEasing(0.55f, 0f, 0.2f, 1f)))
        gone = true
    }
    if (gone) return
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }) {
        Canvas(Modifier.fillMaxSize()) {
            val u = 1.dp.toPx(); val c = center
            val rv = reveal.value
            val maxR = kotlin.math.hypot(size.width, size.height) / 2f
            val baseR = 74 * u
            val lensR = baseR * (0.78f + 0.22f * enter.value) * (1f + rv * 1.2f)
            val holeR = baseR * 0.62f + (maxR - baseR * 0.62f) * rv
            // nền đen có một lỗ tròn nở dần: lộ khung ngắm phía sau
            val bg = Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height))
                if (rv > 0f) addOval(androidx.compose.ui.geometry.Rect(c.x - holeR, c.y - holeR, c.x + holeR, c.y + holeR))
            }
            drawPath(bg, Color.Black)
            val fade = (1f - rv).coerceIn(0f, 1f)
            if (fade > 0.01f) {
                val a = enter.value.coerceIn(0f, 1f) * fade
                // quầng sáng mềm phía sau ống kính, mạnh nhất lúc khẩu độ mở
                val bloom = (0.10f + 0.30f * open.value) * a
                drawCircle(Brush.radialGradient(listOf(Color(0xFF8FB8FF).copy(alpha = bloom), Color.Transparent), c, lensR * 2.4f), lensR * 2.4f, c)
                // vành kim loại
                drawCircle(Brush.sweepGradient(listOf(Color(0xFF5A5A5F), Color(0xFFE5E5EA), Color(0xFF48484A), Color(0xFFD1D1D6), Color(0xFF5A5A5F)), c).let { it },
                    lensR, c, alpha = a)
                drawCircle(Color(0xFF0B0B0D), lensR * 0.9f, c, alpha = a)
                // kính: ánh xanh sâu, tối dần ra mép
                drawCircle(Brush.radialGradient(listOf(Color(0xFF3F7BD6), Color(0xFF14306B), Color(0xFF05070D)), c, lensR * 0.86f), lensR * 0.86f, c, alpha = a)
                // khẩu độ 7 lá: vành tối với lỗ đa giác mở dần
                val ap = lensR * (0.10f + 0.50f * open.value)
                val ring = Path().apply {
                    fillType = PathFillType.EvenOdd
                    addOval(androidx.compose.ui.geometry.Rect(c.x - lensR * 0.62f, c.y - lensR * 0.62f, c.x + lensR * 0.62f, c.y + lensR * 0.62f))
                    val rot = open.value * 0.9f
                    for (i in 0 until 7) {
                        val t = rot + i * 6.2831855f / 7f
                        val x = c.x + cos(t) * ap; val y = c.y + sin(t) * ap
                        if (i == 0) moveTo(x, y) else lineTo(x, y)
                    }
                    close()
                }
                drawPath(ring, Color(0xFF1C1C1E).copy(alpha = a))
                val rot = open.value * 0.9f
                for (i in 0 until 7) {
                    val t = rot + i * 6.2831855f / 7f
                    val from = Offset(c.x + cos(t) * ap, c.y + sin(t) * ap)
                    val to = Offset(c.x + cos(t + 0.95f) * lensR * 0.62f, c.y + sin(t + 0.95f) * lensR * 0.62f)
                    drawLine(Color(0xFF3A3A3C).copy(alpha = a), from, to, 1.2f * u)
                }
                // viền kính lỏng: sáng chéo
                drawCircle(Brush.linearGradient(0f to Color(0xE6FFFFFF), .4f to Color(0x20FFFFFF), .7f to Color(0x10FFFFFF), 1f to Color(0x99FFFFFF),
                    start = Offset(c.x - lensR, c.y - lensR), end = Offset(c.x + lensR, c.y + lensR)), lensR * 0.9f, c, alpha = a, style = Stroke(1.6f * u))
                // vệt sáng quét chéo qua kính
                val sx = c.x - lensR * 1.6f + lensR * 3.2f * sweep.value
                clipPath(Path().apply { addOval(androidx.compose.ui.geometry.Rect(c.x - lensR * 0.86f, c.y - lensR * 0.86f, c.x + lensR * 0.86f, c.y + lensR * 0.86f)) }) {
                    drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.28f * a), Color.Transparent), sx - lensR * 0.4f, sx + lensR * 0.4f),
                        Offset(sx - lensR * 0.4f, c.y - lensR), Size(lensR * 0.8f, lensR * 2))
                }
                // đốm phản chiếu
                drawCircle(Color.White.copy(alpha = 0.75f * a), 4.5f * u, Offset(c.x - lensR * 0.42f, c.y - lensR * 0.45f))
                drawCircle(Color.White.copy(alpha = 0.35f * a), 2.2f * u, Offset(c.x + lensR * 0.38f, c.y + lensR * 0.40f))
            }
            // gợn sáng ở mép vòng nở ra
            if (rv > 0.01f && rv < 0.99f) drawCircle(Color.White.copy(alpha = 0.35f * (1f - rv)), holeR, c, style = Stroke(2.5f * u))
        }
        Text(name, Modifier.align(Alignment.Center).offset(y = 118.dp)
            .graphicsLayer { alpha = (enter.value * (1f - open.value * 2f)).coerceIn(0f, 1f) },
            color = Color.White, fontSize = 22.sp, letterSpacing = (4 + 4 * (1f - enter.value)).sp)
    }
}
