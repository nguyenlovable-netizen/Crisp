package com.crisp.app

import android.graphics.BitmapShader
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.*
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import android.graphics.Bitmap
import android.graphics.ColorMatrixColorFilter
import android.graphics.Canvas as ACanvas
import android.graphics.Matrix as AMatrix
import android.graphics.Paint as APaint
import android.view.TextureView
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Ảnh nền thu nhỏ, làm mờ của khung ngắm. Các miếng kính "nhìn xuyên" vào đây. */
object Backdrop {
    var frame by mutableStateOf<ImageBitmap?>(null)
    var root = IntSize.Zero
    var light by mutableStateOf(0f)
}

/** Lấy khung ngắm ở cỡ rất nhỏ (~12 lần/giây) nên gần như không tốn máy. */
suspend fun feedBackdrop(pv: PreviewView, look: () -> FloatArray?, active: () -> Boolean) {
    val w = 144
    var raw: Bitmap? = null
    val out = arrayOfNulls<Bitmap>(3)
    var n = 0
    try {
        while (true) {
            delay(30)
            val tv = (0 until pv.childCount).map { pv.getChildAt(it) }.filterIsInstance<TextureView>().firstOrNull()
            if (!active() || tv == null || !tv.isAvailable || pv.width == 0 || tv.width == 0) continue
            val k = w / pv.width.toFloat()
            val h = (pv.height * k).roundToInt().coerceAtLeast(1)
            val rh = (w * tv.height / tv.width).coerceAtLeast(1)
            val src = raw?.takeIf { it.height == rh } ?: Bitmap.createBitmap(w, rh, Bitmap.Config.ARGB_8888).also { raw = it }
            tv.getBitmap(src)
            val i = n++ % 3
            val dst = out[i]?.takeIf { it.height == h } ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { out[i] = it }
            // Đặt đúng vị trí như đang hiện trên màn hình (cắt, xoay, lật camera trước)
            val m = AMatrix().apply {
                setScale(tv.width / w.toFloat(), tv.height / rh.toFloat())
                postConcat(tv.getTransform(null))
                postConcat(tv.matrix)
                postTranslate(tv.left.toFloat(), tv.top.toFloat())
                postScale(k, k)
            }
            val paint = APaint(APaint.FILTER_BITMAP_FLAG).apply { val cm = look()?.let { android.graphics.ColorMatrix(it) } ?: android.graphics.ColorMatrix()
                cm.postConcat(android.graphics.ColorMatrix().apply { setSaturation(1.35f) })
                colorFilter = ColorMatrixColorFilter(cm) }
            ACanvas(dst).apply { drawColor(android.graphics.Color.BLACK); drawBitmap(src, m, paint) }
            withContext(Dispatchers.Default) { blur(dst) }
            Backdrop.root = IntSize(pv.width, pv.height)
            Backdrop.frame = dst.asImageBitmap()
        }
    } finally { Backdrop.frame = null }
}

private fun blur(b: Bitmap, r: Int = 1) {
    val w = b.width; val h = b.height
    var a = IntArray(w * h); b.getPixels(a, 0, w, 0, 0, w, h)
    var c = IntArray(w * h)
    repeat(4) { pass ->
        val flat = pass % 2 == 0
        for (y in 0 until h) for (x in 0 until w) {
            var rr = 0; var g = 0; var bl = 0
            for (d in -r..r) {
                val p = if (flat) a[y * w + (x + d).coerceIn(0, w - 1)] else a[(y + d).coerceIn(0, h - 1) * w + x]
                rr += (p shr 16) and 255; g += (p shr 8) and 255; bl += p and 255
            }
            val n = 2 * r + 1
            c[y * w + x] = (0xFF shl 24) or ((rr / n) shl 16) or ((g / n) shl 8) or (bl / n)
        }
        val t = a; a = c; c = t
    }
    b.setPixels(a, 0, w, 0, 0, w, h)
}

/** Lưới thấu kính bo tròn: mép bẻ hình mạnh, giữa gần như phẳng. k = độ lệch riêng cho từng màu. */
private fun lens(cv: ACanvas, w: Float, h: Float, r: Float, band: Float, amp: Float, zoom: Float, at: Offset, paint: APaint) {
    val m = 36; val rings = 7
    val v = FloatArray((m * rings + 1) * 2); val t = FloatArray(v.size)
    fun put(i: Int, x: Float, y: Float, dx: Float, dy: Float) {
        v[i * 2] = x; v[i * 2 + 1] = y
        t[i * 2] = at.x + w / 2 + (x - w / 2) / zoom + dx; t[i * 2 + 1] = at.y + h / 2 + (y - h / 2) / zoom + dy
    }
    for (j in 0 until rings) {
        val f = j / (rings - 1f); val inset = band * f
        val bend = amp * (1f - f) * (1f - f) * (1f - f)
        for (i in 0 until m) {
            val q = i / 9; val a = (q * 90 + (i % 9) * 11.25f) * (Math.PI.toFloat() / 180f)
            val nx = cos(a); val ny = sin(a)
            val cx = if (q == 0 || q == 3) w - r else r
            val cy = if (q < 2) h - r else r
            put(j * m + i, cx + nx * (r - inset), cy + ny * (r - inset), nx * bend, ny * bend)
        }
    }
    val mid = m * rings
    put(mid, w / 2, h / 2, 0f, 0f)
    val idx = ShortArray(m * (rings - 1) * 6 + m * 3); var n = 0
    fun tri(a: Int, b: Int, c: Int) { idx[n++] = a.toShort(); idx[n++] = b.toShort(); idx[n++] = c.toShort() }
    for (i in 0 until m) {
        val k = (i + 1) % m
        for (j in 0 until rings - 1) {
            val a = j * m + i; val b = j * m + k
            tri(a, b, a + m); tri(b, b + m, a + m)
        }
        tri((rings - 1) * m + i, (rings - 1) * m + k, mid)
    }
    cv.drawVertices(ACanvas.VertexMode.TRIANGLES, v.size, v, 0, t, 0, null, 0, idx, 0, n, paint)
}

private fun channel(c: Int) = ColorMatrixColorFilter(FloatArray(20).also { it[c * 6] = 1f; it[18] = 1f })

/** Liquid glass: khúc xạ, tán sắc ở mép, viền sáng theo độ nghiêng máy, phồng và loé sáng khi chạm. */
fun Modifier.glass(corner: Dp = 100.dp, tint: Color = Color(0x18000000), zoom: Float = 1.04f): Modifier = composed {
    var pos by remember { mutableStateOf(Offset.Zero) }
    var down by remember { mutableStateOf(false) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    val p by animateFloatAsState(if (down) 1f else 0f, spring(dampingRatio = 0.38f, stiffness = 380f), label = "glass")
    graphicsLayer {
        val g = 1f + p * 8.dp.toPx() / maxOf(size.maxDimension, 1f)
        scaleX = g; scaleY = g
    }.pointerInput(Unit) {
        awaitEachGesture {
            finger = awaitFirstDown(false, PointerEventPass.Initial).position
            down = true
            try {
                do {
                    val e = awaitPointerEvent(PointerEventPass.Initial)
                    finger = e.changes.first().position
                } while (e.changes.any { it.pressed })
            } finally { down = false }
        }
    }.onGloballyPositioned { pos = it.positionInRoot() }.drawBehind {
        val w = size.width; val h = size.height
        val rad = minOf(corner.toPx(), size.minDimension / 2)
        val cr = CornerRadius(rad)
        // bóng đổ mềm
        for (i in 1..4) {
            val o = i * 1.5.dp.toPx()
            drawRoundRect(Color(0x0C000000), Offset(-o, -o + 3.dp.toPx()), Size(w + o * 2, h + o * 2), CornerRadius(rad + o))
        }
        val shape = Path().apply { addRoundRect(RoundRect(0f, 0f, w, h, cr)) }
        val bg = Backdrop.frame
        clipPath(shape) {
            if (bg != null && Build.VERSION.SDK_INT >= 29) {
                val shader = BitmapShader(bg.asAndroidBitmap(), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                shader.setLocalMatrix(AMatrix().apply { setScale(Backdrop.root.width / bg.width.toFloat(), Backdrop.root.height / bg.height.toFloat()) })
                val band = minOf(rad, 22.dp.toPx())
                val amp = band * (1.3f + 0.5f * p)
                drawIntoCanvas {
                    for (c in 0..2) {
                        val paint = APaint(APaint.FILTER_BITMAP_FLAG)
                        paint.shader = shader
                        paint.colorFilter = channel(c)
                        if (c > 0) paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
                        lens(it.nativeCanvas, w, h, rad, band, amp * (1.18f - 0.18f * c), zoom, pos, paint)
                    }
                }
            } else if (bg != null) {
                drawImage(bg, dstOffset = IntOffset(-pos.x.roundToInt(), -pos.y.roundToInt()), dstSize = Backdrop.root)
            } else drawRect(Color(0x8C26262C))
            drawRect(tint)
            drawRect(Brush.verticalGradient(0f to Color(0x24FFFFFF), .5f to Color(0x00FFFFFF), 1f to Color(0x12FFFFFF)))
            if (p > 0.01f) drawRect(Brush.radialGradient(listOf(Color.White.copy(alpha = (0.38f * p).coerceIn(0f, 1f)), Color.Transparent),
                finger, maxOf(h, 60.dp.toPx())), blendMode = BlendMode.Plus)
            drawRoundRect(Color(0x12FFFFFF), cornerRadius = cr, style = Stroke(7.dp.toPx()))
        }
        val a = (225f + Backdrop.light) * (Math.PI.toFloat() / 180f)
        val dir = Offset(cos(a), sin(a)) * (size.minDimension * 0.75f)
        val s = 1.3.dp.toPx()
        drawRoundRect(Brush.linearGradient(0f to Color(0xF2FFFFFF), .32f to Color(0x28FFFFFF), .68f to Color(0x18FFFFFF), 1f to Color(0xB0FFFFFF),
            start = center + dir, end = center - dir),
            Offset(s / 2, s / 2), Size(w - s, h - s), CornerRadius((rad - s / 2).coerceAtLeast(0f)), style = Stroke(s))
    }
}

/** Thanh chọn kính: viên kính trượt đàn hồi, giãn theo tốc độ, kéo được bằng ngón tay. */
@Composable
fun GlassSegmented(labels: List<String>, selected: Int, itemW: Dp, onSelect: (Int) -> Unit) {
    val pos = remember { Animatable(selected.coerceAtLeast(0).toFloat()) }
    var drag by remember { mutableStateOf<Float?>(null) }
    val pick by rememberUpdatedState(onSelect)
    val count by rememberUpdatedState(labels.size)
    LaunchedEffect(selected, drag) {
        val target = drag ?: selected.toFloat()
        if (target >= 0f) pos.animateTo(target, spring(dampingRatio = 0.68f, stiffness = if (drag != null) 900f else 380f))
    }
    Box(Modifier.glass().padding(4.dp).width(itemW * labels.size).height(36.dp).pointerInput(itemW) {
        fun at(x: Float) = (x / itemW.toPx() - 0.5f).coerceIn(0f, count - 1f)
        detectHorizontalDragGestures(
            onDragStart = { drag = at(it.x) },
            onDragEnd = { drag?.let { pick(it.roundToInt()) }; drag = null },
            onDragCancel = { drag = null }
        ) { c, _ -> c.consume(); drag = at(c.position.x); pick(at(c.position.x).roundToInt()) }
    }) {
        val lift by animateFloatAsState(if (drag != null || kotlin.math.abs(pos.velocity) > 0.8f) 1f else 0f,
            spring(dampingRatio = 0.5f, stiffness = 400f), label = "lift")
        if (selected >= 0 || drag != null) {
            val stretch = (kotlin.math.abs(pos.velocity) * 0.025f).coerceAtMost(0.3f)
            Box(Modifier.offset { IntOffset((itemW.toPx() * (pos.value - stretch / 2)).roundToInt(), 0) }
                .width(itemW * (1f + stretch)).fillMaxHeight()
                .graphicsLayer { scaleY = 1f + lift * 0.3f; scaleX = 1f + lift * 0.08f }
                .glass(tint = Color(0x26FFFFFF), zoom = 1.18f + lift * 0.12f))
        }
        Row {
            labels.forEachIndexed { i, t ->
                val on = i == selected
                Box(Modifier.width(itemW).fillMaxHeight().selectable(on, remember { MutableInteractionSource() }, null) { pick(i) }, Alignment.Center) {
                    Text(t, color = if (on) Gold else Color.White, fontSize = 12.sp, maxLines = 1, softWrap = false,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                        modifier = if (t.length <= 3 && itemW < 60.dp) Modifier.graphicsLayer { rotationZ = UiRot.value } else Modifier)
                }
            }
        }
    }
}
