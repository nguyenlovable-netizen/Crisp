package com.crisp.app

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Sao 4 cánh lấp lánh. */
private fun DrawScope.star(c: Offset, r: Float, color: Color) {
    val p = Path().apply {
        moveTo(c.x, c.y - r)
        quadraticBezierTo(c.x, c.y, c.x + r, c.y)
        quadraticBezierTo(c.x, c.y, c.x, c.y + r)
        quadraticBezierTo(c.x, c.y, c.x - r, c.y)
        quadraticBezierTo(c.x, c.y, c.x, c.y - r)
        close()
    }
    drawPath(p, color)
}

/** Mở đầu: bokeh vàng bay lên, vòng sáng vẽ dần quanh tên app, rồi tan. */
@Composable
fun SplashPro(name: String) {
    var gone by remember { mutableStateOf(false) }
    val fade = remember { Animatable(1f) }
    val p = remember { Animatable(0f) }
    val t = rememberInfiniteTransition(label = "sp")
    val ph by t.animateFloat(0f, 1f, infiniteRepeatable(tween(4000, easing = LinearEasing)), label = "ph")
    LaunchedEffect(Unit) {
        p.animateTo(1f, tween(1000, easing = FastOutSlowInEasing))
        kotlinx.coroutines.delay(150)
        fade.animateTo(0f, tween(450))
        gone = true
    }
    if (!gone) Box(Modifier.fillMaxSize().graphicsLayer { alpha = fade.value }.background(Bg), Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2, size.height / 2)
            for (i in 0 until 28) {
                val q = (ph * (1 + i % 3) + i * 0.173f) % 1f
                val o = Offset(size.width * ((i * 0.381f) % 1f), size.height * (1f - q))
                val r = (6 + (i % 5) * 5).dp.toPx()
                val al = (0.25f * sin(q * 3.1416f)).coerceIn(0f, 1f)
                drawCircle(Brush.radialGradient(listOf(Gold.copy(alpha = al), Color.Transparent), o, r), r, o)
            }
            val rr = 78.dp.toPx()
            drawCircle(Brush.radialGradient(listOf(Gold.copy(alpha = 0.25f * p.value), Color.Transparent), c, rr * 2.2f), rr * 2.2f, c)
            drawCircle(Gold.copy(alpha = 0.15f), rr, c, style = Stroke(1.dp.toPx()))
            drawArc(Gold, -90f, 360f * p.value, false, Offset(c.x - rr, c.y - rr), Size(rr * 2, rr * 2),
                style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
            val a = (-90f + 360f * p.value) * 0.017453292f
            val tip = Offset(c.x + rr * cos(a), c.y + rr * sin(a))
            drawCircle(Color.White, 4.dp.toPx(), tip)
            star(tip, 14.dp.toPx() * (1f - p.value * 0.5f), Color.White.copy(alpha = 0.8f))
        }
        Column(Modifier.graphicsLayer { alpha = p.value; scaleX = 0.9f + 0.1f * p.value; scaleY = 0.9f + 0.1f * p.value },
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(name, color = Gold, fontSize = 22.sp, letterSpacing = 8.sp)
            Spacer(Modifier.height(8.dp))
            Text("CAMERA", color = Dim, fontSize = 10.sp, letterSpacing = 6.sp)
        }
    }
}

/** Sóng vàng lan từ nút chụp ra cả màn hình mỗi lần bấm chụp. */
@Composable
fun Shockwave(trigger: Int) {
    val p = remember { Animatable(1f) }
    LaunchedEffect(trigger) {
        if (trigger == 0) return@LaunchedEffect
        p.snapTo(0f)
        p.animateTo(1f, tween(800, easing = FastOutSlowInEasing))
    }
    if (p.value < 1f) Canvas(Modifier.fillMaxSize()) {
        val c = Offset(size.width / 2, size.height * 0.9f)
        val maxR = hypot(size.width, size.height)
        for (i in 0..2) {
            val q = (p.value - i * 0.12f).coerceIn(0f, 1f)
            if (q > 0f && q < 1f) drawCircle(Gold.copy(alpha = 0.55f * (1f - q)), q * maxR, c, style = Stroke((3 - i).dp.toPx()))
        }
        drawRect(Brush.radialGradient(listOf(Color.Transparent, Gold.copy(alpha = 0.18f * (1f - p.value))),
            Offset(size.width / 2, size.height / 2), maxR * 0.7f))
    }
}

/** Pháo sao lấp lánh nổ ra từ một điểm (fx, fy là tỉ lệ màn hình). Dùng khi lưu ảnh xong. */
@Composable
fun Sparkles(trigger: Int, fx: Float, fy: Float) {
    val p = remember { Animatable(1f) }
    LaunchedEffect(trigger) {
        if (trigger == 0) return@LaunchedEffect
        p.snapTo(0f)
        p.animateTo(1f, tween(1100, easing = LinearOutSlowInEasing))
    }
    if (p.value < 1f) Canvas(Modifier.fillMaxSize()) {
        val c = Offset(size.width * fx, size.height * fy)
        val k = p.value
        for (i in 0 until 24) {
            val a = i * 2.39996f
            val d = (50 + (i % 6) * 34).dp.toPx() * k
            val r = (3 + (i % 4) * 2).dp.toPx() * (1f - k)
            val col = if (i % 3 == 0) Color.White.copy(alpha = 1f - k) else Gold.copy(alpha = 1f - k)
            star(Offset(c.x + d * cos(a), c.y + d * sin(a)), r * 2f, col)
        }
    }
}

/** Cực quang: ba khối sáng vàng, tím, xanh trôi chậm. */
@Composable
fun Aurora() {
    val t = rememberInfiniteTransition(label = "aur")
    val ph by t.animateFloat(0f, 1f, infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "ph")
    Canvas(Modifier.fillMaxSize()) {
        val tau = 6.2832f
        listOf(Gold, Color(0xFFB98BFF), Color(0xFF5BC8FF)).forEachIndexed { i, c ->
            val q = ph * tau + i * tau / 3
            val o = Offset(size.width * (0.5f + 0.4f * cos(q)), size.height * (0.5f + 0.35f * sin(q * 1.3f)))
            drawCircle(Brush.radialGradient(listOf(c.copy(alpha = 0.28f), Color.Transparent), o, size.width * 0.7f), size.width * 0.7f, o)
        }
    }
}

/** Dải sáng vàng quét ngang màn hình khi đổi chế độ. */
@Composable
fun ModeFlash(key: Any) {
    val p = remember { Animatable(1f) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(key) {
        if (first) { first = false; return@LaunchedEffect }
        p.snapTo(0f)
        p.animateTo(1f, tween(650, easing = FastOutSlowInEasing))
    }
    if (p.value < 1f) Canvas(Modifier.fillMaxSize()) {
        val bw = size.width * 0.35f
        val x = -bw + (size.width + bw * 2) * p.value
        drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Gold.copy(alpha = 0.22f * (1f - p.value)), Color.Transparent), x - bw, x + bw),
            Offset(x - bw, 0f), Size(bw * 2, size.height))
    }
}

@Composable
private fun WorkGlowLine() {
    val t = rememberInfiniteTransition(label = "wg")
    val x by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "x")
    Canvas(Modifier.fillMaxSize()) {
        val bw = size.width * 0.4f
        val cx = -bw + (size.width + bw * 2) * x
        drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Gold, Color.Transparent), cx - bw, cx + bw),
            Offset(cx - bw, 0f), Size(bw * 2, 3.dp.toPx()))
    }
}

/** Vệt sáng vàng chạy dọc mép trên màn hình khi máy đang xử lý ảnh. */
@Composable
fun WorkGlow(active: Boolean) { if (active) WorkGlowLine() }
