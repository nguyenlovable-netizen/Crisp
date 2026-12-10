package com.crisp.app

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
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

/** Màn xử lý: ảnh mờ nhẹ có vệt sáng quét chậm, xong thì chuyển mượt sang ảnh nét. */
@Composable
fun LiquidView(img: Bitmap, busy: Boolean, onClose: () -> Unit) {
    val sharp = remember(img) { img.asImageBitmap() }
    val frost = remember(img) { softBlur(img).asImageBitmap() }
    val t = rememberInfiniteTransition(label = "shimmer")
    val ph by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "ph")
    val reveal by animateFloatAsState(if (busy) 0f else 1f, tween(500), label = "reveal")
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, tween(220)) }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = enter.value }.background(Color.Black).clickable { onClose() }) {
        Canvas(Modifier.fillMaxSize()) {
            val fit = minOf((size.width - 48.dp.toPx()) / img.width, size.height * 0.7f / img.height)
            val w = img.width * fit; val h = img.height * fit
            val left = (size.width - w) / 2; val top = (size.height - h) / 2
            val at = IntOffset(left.toInt(), top.toInt()); val box = IntSize(w.toInt(), h.toInt())
            val shape = Path().apply { addRoundRect(RoundRect(left, top, left + w, top + h, CornerRadius(16.dp.toPx()))) }
            clipPath(shape) {
                drawImage(frost, dstOffset = at, dstSize = box)
                drawImage(sharp, dstOffset = at, dstSize = box, alpha = reveal)
                if (busy) {
                    val bx = left - w * 0.3f + w * 1.6f * ph
                    val bw = w * 0.25f
                    drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.16f), Color.Transparent), bx - bw, bx + bw),
                        Offset(bx - bw, top), Size(bw * 2, h))
                }
            }
        }
        Text(if (busy) "Đang xử lý…" else "Chạm để so sánh trước và sau", color = Color(0xCCFFFFFF), fontSize = 14.sp,
            modifier = Modifier.align(androidx.compose.ui.Alignment.BottomCenter).padding(bottom = 64.dp))
    }
}

/** Vòng xoay nhỏ trên ảnh thu nhỏ khi đang xử lý. */
@Composable
fun ThumbSpinner() {
    Box(Modifier.fillMaxSize().background(Color(0x88000000)), androidx.compose.ui.Alignment.Center) {
        CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
    }
}

/** Khung lấy nét vuông kiểu camera điện thoại: co nhẹ vào chỗ chạm rồi mờ dần. */
@Composable
fun FocusRing(at: Offset) {
    val s = remember(at) { Animatable(1.35f) }
    val a = remember(at) { Animatable(1f) }
    LaunchedEffect(at) {
        s.animateTo(1f, tween(220, easing = FastOutSlowInEasing))
        kotlinx.coroutines.delay(500)
        a.animateTo(0f, tween(250))
    }
    Canvas(Modifier.fillMaxSize()) {
        val half = 38.dp.toPx() * s.value
        val c = Gold.copy(alpha = a.value.coerceIn(0f, 1f))
        val sw = 1.2.dp.toPx(); val tk = 6.dp.toPx()
        drawRect(c, Offset(at.x - half, at.y - half), Size(half * 2, half * 2), style = Stroke(sw))
        drawLine(c, Offset(at.x, at.y - half), Offset(at.x, at.y - half + tk), sw)
        drawLine(c, Offset(at.x, at.y + half), Offset(at.x, at.y + half - tk), sw)
        drawLine(c, Offset(at.x - half, at.y), Offset(at.x - half + tk, at.y), sw)
        drawLine(c, Offset(at.x + half, at.y), Offset(at.x + half - tk, at.y), sw)
    }
}

/** Màn mở đầu: tên app hiện nhẹ rồi tan. */
@Composable
fun Splash(name: String) {
    var gone by remember { mutableStateOf(false) }
    val a = remember { Animatable(0f) }
    val bg = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        a.animateTo(1f, tween(350))
        kotlinx.coroutines.delay(250)
        bg.animateTo(0f, tween(350))
        gone = true
    }
    if (!gone) Box(Modifier.fillMaxSize().graphicsLayer { alpha = bg.value }.background(Color.Black), androidx.compose.ui.Alignment.Center) {
        Text(name, color = Color.White.copy(alpha = a.value), fontSize = 26.sp, letterSpacing = 3.sp)
    }
}

/** Ảnh vừa chụp thu nhỏ bay về góc album. */
@Composable
fun FlyToThumb(img: Bitmap, onEnd: () -> Unit) {
    val p = remember(img) { Animatable(0f) }
    LaunchedEffect(img) { p.animateTo(1f, tween(420, easing = FastOutSlowInEasing)); onEnd() }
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

/** Nhãn nhỏ trượt xuống rồi tự ẩn, dùng khi lưu ảnh. */
@Composable
fun Pill(text: String, key: Any, modifier: Modifier) {
    val a = remember { Animatable(0f) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(key) {
        if (first) { first = false; return@LaunchedEffect }
        a.snapTo(0f)
        a.animateTo(1f, tween(220, easing = FastOutSlowInEasing))
        kotlinx.coroutines.delay(1100)
        a.animateTo(0f, tween(250))
    }
    Text(text, color = Color.White, fontSize = 13.sp,
        modifier = modifier.graphicsLayer { alpha = a.value.coerceIn(0f, 1f); translationY = (a.value - 1f) * 24f }
            .clip(RoundedCornerShape(20.dp)).background(Color(0xCC2C2C2E)).padding(horizontal = 16.dp, vertical = 8.dp))
}
