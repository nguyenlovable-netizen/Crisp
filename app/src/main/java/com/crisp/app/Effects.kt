package com.crisp.app

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Chỉnh màu tự nhiên: cân bằng trắng nhẹ, nâng vùng tối, dịu vùng cháy sáng. */
fun natural(src: Bitmap): Bitmap {
    val w = src.width; val h = src.height
    val px = IntArray(w * h); src.getPixels(px, 0, w, 0, 0, w, h)
    var r = 0L; var g = 0L; var b = 0L
    for (i in px.indices step 97) { val p = px[i]; r += (p shr 16) and 255; g += (p shr 8) and 255; b += p and 255 }
    val avg = (r + g + b) / 3f
    fun lut(sum: Long): IntArray {
        // chỉ sửa 35% độ ám màu để giữ không khí thật
        val k = (1f + 0.35f * (avg / maxOf(sum.toFloat(), 1f) - 1f)).coerceIn(0.92f, 1.08f)
        return IntArray(256) {
            var v = it * k
            val t = (v / 255f).coerceIn(0f, 1f)
            v += 40f * t * (1f - t) * (1f - t) * (1f - t)
            if (v > 190f) v = 190f + (v - 190f) * 0.8f
            v.toInt().coerceIn(0, 255)
        }
    }
    val lr = lut(r); val lg = lut(g); val lb = lut(b)
    parallel(px.size) { s0, s1 ->
        for (i in s0 until s1) {
            val p = px[i]
            px[i] = (0xFF shl 24) or (lr[(p shr 16) and 255] shl 16) or (lg[(p shr 8) and 255] shl 8) or lb[p and 255]
        }
    }
    return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
}

/** Làm mờ mịn: thu nhỏ rồi box blur 3 lượt (gần giống Gaussian). */
fun softBlur(src: Bitmap): Bitmap {
    val w = 180; val h = maxOf(1, 180 * src.height / src.width)
    val small = Bitmap.createScaledBitmap(src, w, h, true)
    var a = IntArray(w * h); small.getPixels(a, 0, w, 0, 0, w, h)
    var b = IntArray(w * h)
    repeat(6) { pass ->
        val flat = pass % 2 == 0
        for (y in 0 until h) for (x in 0 until w) {
            var r = 0; var g = 0; var bl = 0
            for (d in -6..6) {
                val p = if (flat) a[y * w + (x + d).coerceIn(0, w - 1)] else a[(y + d).coerceIn(0, h - 1) * w + x]
                r += (p shr 16) and 255; g += (p shr 8) and 255; bl += p and 255
            }
            b[y * w + x] = (0xFF shl 24) or ((r / 13) shl 16) or ((g / 13) shl 8) or (bl / 13)
        }
        val t = a; a = b; b = t
    }
    return Bitmap.createBitmap(a, w, h, Bitmap.Config.ARGB_8888)
}

/** Xem ảnh đang xử lý: kính mờ, ánh sáng trôi, viền vàng chạy; xong thì ảnh nét lan ra từ giữa. */
@Composable
fun LiquidView(img: Bitmap, busy: Boolean, onClose: () -> Unit) {
    val sharp = remember(img) { img.asImageBitmap() }
    val frost = remember(img) { softBlur(img).asImageBitmap() }
    val t = rememberInfiniteTransition(label = "glass")
    val ph by t.animateFloat(0f, 1f, infiniteRepeatable(tween(6000, easing = LinearEasing)), label = "ph")
    val reveal by animateFloatAsState(if (busy) 0f else 1f, tween(1100, easing = FastOutSlowInEasing), label = "reveal")
    val enter = remember { Animatable(0.85f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 200f)) }
    Box(Modifier.fillMaxSize().background(Bg).clickable { onClose() }) {
        Aurora()
        Canvas(Modifier.fillMaxSize()) {
            val tau = 6.2832f
            val breathe = 1f + 0.012f * kotlin.math.sin(ph * tau * 2) * (1f - reveal)
            val fit = minOf((size.width - 32.dp.toPx()) / img.width, size.height * 0.72f / img.height) * enter.value * breathe
            val w = img.width * fit; val h = img.height * fit
            val left = (size.width - w) / 2; val top = (size.height - h) / 2
            val at = IntOffset(left.toInt(), top.toInt()); val box = IntSize(w.toInt(), h.toInt())
            val corner = CornerRadius(24.dp.toPx())
            val shape = Path().apply { addRoundRect(RoundRect(left, top, left + w, top + h, corner)) }
            val mid = Offset(size.width / 2, size.height / 2)
            clipPath(shape) {
                drawImage(frost, dstOffset = at, dstSize = box)
                drawRect(Color.Black.copy(alpha = 0.18f))
                // các khối sáng trôi chậm như chất lỏng
                listOf(Gold, Color.White, Color(0xFFB98BFF)).forEachIndexed { i, c ->
                    val q = ph * tau + i * tau / 3
                    val o = Offset(mid.x + w * 0.35f * kotlin.math.cos(q), mid.y + h * 0.3f * kotlin.math.sin(q * 2))
                    drawCircle(Brush.radialGradient(listOf(c.copy(alpha = 0.22f), Color.Transparent), o, w * 0.6f), w * 0.6f, o)
                }
                // sóng lan từ giữa
                for (i in 0..2) {
                    val q = (ph * 3 + i / 3f) % 1f
                    drawCircle(Color.White.copy(alpha = 0.28f * (1f - q)), q * w * 0.8f, mid, style = Stroke(1.dp.toPx()))
                }
                // bụi vàng bay lên
                for (i in 0 until 26) {
                    val q = (ph * (1 + i % 3) + i * 0.137f) % 1f
                    drawCircle(Gold.copy(alpha = kotlin.math.sin(q * 3.1416f) * 0.8f), (1 + i % 3).dp.toPx(),
                        Offset(left + w * ((i * 0.618f) % 1f), top + h * (1f - q)))
                }
                // tia sáng quét lên xuống khi đang xử lý
                if (busy) {
                    val by = top + h * (0.5f + 0.5f * kotlin.math.sin(ph * tau * 3))
                    val band = 40.dp.toPx()
                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Gold.copy(alpha = 0.35f), Color.Transparent), by - band, by + band),
                        Offset(left, by - band), Size(w, band * 2))
                    drawLine(Color.White.copy(alpha = 0.7f), Offset(left, by), Offset(left + w, by), 1.5.dp.toPx())
                }
                // ảnh nét lan ra khi xong
                if (reveal > 0f) {
                    val radius = reveal * kotlin.math.hypot(w, h) * 0.55f
                    clipPath(Path().apply { addOval(Rect(mid, radius)) }) { drawImage(sharp, dstOffset = at, dstSize = box) }
                    if (reveal < 1f) drawCircle(Gold.copy(alpha = 1f - reveal), radius, mid, style = Stroke(3.dp.toPx()))
                }
                // chùm tia nổ ra khi ảnh nét hiện lên
                if (reveal > 0.02f && reveal < 0.98f) for (i in 0 until 40) {
                    val ang = i * 2.39996f
                    val d = reveal * w * (0.25f + (i % 7) * 0.09f)
                    drawCircle(Color.White.copy(alpha = 1f - reveal), (2 + i % 3).dp.toPx(),
                        Offset(mid.x + d * kotlin.math.cos(ang), mid.y + d * kotlin.math.sin(ang)))
                }
            }
            // viền vàng chạy quanh khung
            rotate(0f) {
                drawRoundRect(Brush.sweepGradient(
                    0f to Color.Transparent, ph to Color.Transparent, minOf(ph + 0.12f, 1f) to Gold,
                    minOf(ph + 0.13f, 1f) to Color.Transparent, 1f to Color.Transparent, center = mid),
                    Offset(left, top), Size(w, h), corner, style = Stroke(2.dp.toPx()))
            }
        }
        Text(if (busy) "ĐANG HOÀN THIỆN" else "CHẠM ĐỂ SO SÁNH", color = Gold, fontSize = 12.sp, letterSpacing = 5.sp,
            modifier = Modifier.align(androidx.compose.ui.Alignment.BottomCenter).padding(bottom = 56.dp)
                .graphicsLayer { alpha = if (busy) 0.65f + 0.35f * kotlin.math.sin(ph * 31.4f) else 1f })
    }
}

/** Vòng xoay chuyển màu trên ảnh nhỏ khi đang xử lý. */
@Composable
fun Spinner() {
    val t = rememberInfiniteTransition(label = "spin")
    val a by t.animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "a")
    Canvas(Modifier.fillMaxSize().background(Color(0x66000000)).padding(10.dp)) {
        drawArc(Gold, a, 100f, false, style = Stroke(3.dp.toPx()))
        drawArc(Ice, a + 180f, 60f, false, style = Stroke(3.dp.toPx()))
    }
}

/** Vòng sáng "thở" và vòng sáng xoay quanh nút chụp. */
@Composable
fun Halo(content: @Composable () -> Unit) {
    val t = rememberInfiniteTransition(label = "halo")
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1800)), label = "p")
    val rot by t.animateFloat(0f, 360f, infiniteRepeatable(tween(5000, easing = LinearEasing)), label = "rot")
    Box(contentAlignment = androidx.compose.ui.Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val r0 = size.minDimension / 2
            drawCircle(Gold.copy(alpha = 0.5f * (1f - p)), r0 * (1f + 0.3f * p), style = Stroke(2.dp.toPx()))
            val p2 = (p + 0.5f) % 1f
            drawCircle(Gold.copy(alpha = 0.3f * (1f - p2)), r0 * (1f + 0.3f * p2), style = Stroke(1.dp.toPx()))
            rotate(rot) {
                drawCircle(Brush.sweepGradient(listOf(Color.Transparent, Gold, Color.Transparent, Color.Transparent), center),
                    r0 * 1.12f, style = Stroke(2.dp.toPx()))
            }
        }
        content()
    }
}

/** Khung lấy nét 4 góc co vào chỗ chạm, kèm sóng mờ. */
@Composable
fun FocusRing(at: Offset) {
    val r = remember(at) { Animatable(70f) }
    val a = remember(at) { Animatable(0f) }
    LaunchedEffect(at) { r.animateTo(34f, spring(dampingRatio = 0.45f, stiffness = 300f)) }
    LaunchedEffect(at) { a.animateTo(1f, tween(120)) }
    Canvas(Modifier.fillMaxSize()) {
        val h = r.value.dp.toPx(); val len = h * 0.38f; val sw = 2.dp.toPx()
        val al = a.value.coerceIn(0f, 1f)
        fun corner(sx: Float, sy: Float) {
            val cx = at.x + sx * h; val cy = at.y + sy * h
            drawLine(Gold.copy(alpha = al), Offset(cx, cy), Offset(cx - sx * len, cy), sw, androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(Gold.copy(alpha = al), Offset(cx, cy), Offset(cx, cy - sy * len), sw, androidx.compose.ui.graphics.StrokeCap.Round)
        }
        corner(1f, 1f); corner(-1f, 1f); corner(1f, -1f); corner(-1f, -1f)
        drawCircle(Gold.copy(alpha = 0.9f * al), 3.dp.toPx(), at)
        val fade = (1f - (r.value - 34f) / 36f).coerceIn(0f, 1f)
        drawCircle(Gold.copy(alpha = 0.25f * fade), h * 1.3f, at, style = Stroke(1.dp.toPx()))
    }
}

/** Tên app có vệt sáng chạy qua. */
@Composable
fun ShimmerTitle(text: String) {
    val t = rememberInfiniteTransition(label = "shine")
    val x by t.animateFloat(-300f, 900f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "x")
    Text(text, style = TextStyle(brush = Brush.linearGradient(listOf(Gold, Color.White, Gold),
        start = Offset(x, 0f), end = Offset(x + 180f, 0f)), fontSize = 17.sp, letterSpacing = 3.sp))
}

/** Màn mở đầu: tên thương hiệu hiện dần rồi tan. */
@Composable
fun Splash(name: String) {
    var gone by remember { mutableStateOf(false) }
    val a = remember { Animatable(1f) }
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        p.animateTo(1f, tween(900))
        kotlinx.coroutines.delay(300)
        a.animateTo(0f, tween(450))
        gone = true
    }
    if (!gone) Box(Modifier.fillMaxSize().graphicsLayer { alpha = a.value }.background(Bg), androidx.compose.ui.Alignment.Center) {
        Column(Modifier.graphicsLayer { alpha = p.value; translationY = (1f - p.value) * 40f },
            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
            Text(name, color = Gold, fontSize = 24.sp, letterSpacing = 8.sp)
            Spacer(Modifier.height(14.dp))
            Box(Modifier.width((120 * p.value).dp).height(1.dp).background(Gold))
            Spacer(Modifier.height(14.dp))
            Text("CAMERA", color = Dim, fontSize = 11.sp, letterSpacing = 6.sp)
        }
    }
}

/** Ảnh vừa chụp thu nhỏ bay về góc album. */
@Composable
fun FlyToThumb(img: Bitmap, onEnd: () -> Unit) {
    val p = remember(img) { Animatable(0f) }
    LaunchedEffect(img) { p.animateTo(1f, tween(520, easing = FastOutSlowInEasing)); onEnd() }
    Canvas(Modifier.fillMaxSize()) {
        val t = p.value
        val w = size.width + (54.dp.toPx() - size.width) * t
        val h = size.width * img.height / img.width * (1 - t) + 54.dp.toPx() * t
        val cx = size.width / 2 + (71.dp.toPx() - size.width / 2) * t
        val cy = size.height / 2 + (size.height - 105.dp.toPx() - size.height / 2) * t
        val r = android.graphics.RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2)
        drawIntoCanvas { it.nativeCanvas.drawBitmap(img, null, r, Paint(Paint.FILTER_BITMAP_FLAG)) }
    }
}

/** Nhãn trượt xuống rồi tự ẩn, dùng khi đổi chế độ và khi lưu ảnh. */
@Composable
fun Pill(text: String, key: Any, modifier: Modifier) {
    val a = remember { Animatable(0f) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(key) {
        if (first) { first = false; return@LaunchedEffect }
        a.snapTo(0f)
        a.animateTo(1f, spring(dampingRatio = 0.55f))
        kotlinx.coroutines.delay(900)
        a.animateTo(0f, tween(300))
    }
    Text(text, color = Gold, fontSize = 13.sp, letterSpacing = 3.sp,
        modifier = modifier.graphicsLayer {
            alpha = a.value.coerceIn(0f, 1f); translationY = (a.value - 1f) * 60f
        }.clip(RoundedCornerShape(30.dp)).background(Color(0xCC0E0E10))
            .border(1.dp, Gold.copy(alpha = 0.5f), RoundedCornerShape(30.dp))
            .padding(horizontal = 22.dp, vertical = 10.dp))
}
