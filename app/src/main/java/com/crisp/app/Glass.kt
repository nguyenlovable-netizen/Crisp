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
    val matrix = AMatrix()
    var look: FloatArray? = null
    var light by mutableStateOf(0f)
    /** Tăng mỗi khi có khung mới; mọi miếng kính trong cùng một khung dùng chung 1 shader. */
    var seq = 0
    private var shaderSeq = -1
    private var shaderCache: BitmapShader? = null
    fun shader(bg: Bitmap): BitmapShader {
        val s = shaderCache
        if (s != null && shaderSeq == seq) return s
        return BitmapShader(bg, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).also {
            it.setLocalMatrix(matrix); shaderCache = it; shaderSeq = seq
        }
    }
}

/** Lấy khung ngắm khoảng 30 khung/giây, không làm mờ, không xử lý bằng CPU (đủ mượt cho nền kính, nhẹ máy và pin hơn). */
suspend fun feedBackdrop(pv: PreviewView, look: () -> FloatArray?, active: () -> Boolean) {
    val buf = arrayOfNulls<Bitmap>(3)
    var n = 0
    var found: TextureView? = null
    try {
        while (true) {
            withFrameNanos { }
            withFrameNanos { }
            if (found == null || !found.isAttachedToWindow) {
                found = null
                for (c in 0 until pv.childCount) { val v = pv.getChildAt(c); if (v is TextureView) { found = v; break } }
            }
            val tv = found
            if (!active() || tv == null || !tv.isAvailable || tv.width == 0) { delay(100); continue }
            val w = 360; val h = (w * tv.height / tv.width).coerceAtLeast(1)
            val i = n++ % 3
            val b = buf[i]?.takeIf { it.height == h } ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { buf[i] = it }
            tv.getBitmap(b)
            Backdrop.matrix.apply {
                setScale(tv.width / w.toFloat(), tv.height / h.toFloat())
                postConcat(tv.getTransform(null))
                postConcat(tv.matrix)
                postTranslate(tv.left.toFloat(), tv.top.toFloat())
            }
            Backdrop.look = look()
            Backdrop.seq++
            Backdrop.frame = b.asImageBitmap()
        }
    } finally { Backdrop.frame = null }
}

private const val LM = 36
private const val LR = 7

/** Chỉ số tam giác của lưới thấu kính: cố định, tạo một lần. */
private val LIDX: ShortArray by lazy {
    val idx = ShortArray(LM * (LR - 1) * 6 + LM * 3); var n = 0
    fun tri(a: Int, b: Int, c: Int) { idx[n++] = a.toShort(); idx[n++] = b.toShort(); idx[n++] = c.toShort() }
    val mid = LM * LR
    for (i in 0 until LM) {
        val k = (i + 1) % LM
        for (j in 0 until LR - 1) {
            val a = j * LM + i; val b = j * LM + k
            tri(a, b, a + LM); tri(b, b + LM, a + LM)
        }
        tri((LR - 1) * LM + i, (LR - 1) * LM + k, mid)
    }
    idx
}
private val ADD = PorterDuffXfermode(PorterDuff.Mode.ADD)

/**
 * Lưới thấu kính bo tròn: mép bẻ hình mạnh, giữa gần như phẳng. Hình học tính một lần theo kích thước,
 * mỗi khung chỉ cập nhật toạ độ ảnh nền (không cấp phát mảng mới).
 */
private class Mesh {
    private val n = LM * LR + 1
    val v = FloatArray(n * 2)
    private val bu = FloatArray(n * 2)
    val t = Array(3) { FloatArray(n * 2) }
    private var w = -1f; private var h = -1f; private var r = -1f; private var band = -1f

    fun build(w: Float, h: Float, r: Float, band: Float) {
        if (w == this.w && h == this.h && r == this.r && band == this.band) return
        this.w = w; this.h = h; this.r = r; this.band = band
        for (j in 0 until LR) {
            val f = j / (LR - 1f); val inset = band * f
            val bend = (1f - f) * (1f - f) * (1f - f)
            for (i in 0 until LM) {
                val q = i / 9; val a = (q * 90 + (i % 9) * 11.25f) * (Math.PI.toFloat() / 180f)
                val nx = cos(a); val ny = sin(a)
                val cx = if (q == 0 || q == 3) w - r else r
                val cy = if (q < 2) h - r else r
                val k = (j * LM + i) * 2
                v[k] = cx + nx * (r - inset); v[k + 1] = cy + ny * (r - inset)
                bu[k] = nx * bend; bu[k + 1] = ny * bend
            }
        }
        val m = (n - 1) * 2
        v[m] = w / 2; v[m + 1] = h / 2; bu[m] = 0f; bu[m + 1] = 0f
    }

    /** Toạ độ lấy mẫu cho một kênh màu; amp càng lớn thì mép bẻ càng mạnh. */
    fun aim(c: Int, zoom: Float, at: Offset, amp: Float) {
        val o = t[c]; val hw = w / 2; val hh = h / 2
        var k = 0
        while (k < o.size) {
            o[k] = at.x + hw + (v[k] - hw) / zoom + bu[k] * amp
            o[k + 1] = at.y + hh + (v[k + 1] - hh) / zoom + bu[k + 1] * amp
            k += 2
        }
    }
}

private var lookKey: FloatArray? = null
private var lookInit = false
private val chF = arrayOfNulls<ColorMatrixColorFilter>(3)

/** Bộ lọc tách từng kênh R/G/B (tán sắc), cộng độ rực màu nhẹ cho kính. Chỉ dựng lại khi bộ lọc màu đổi. */
private fun channel(c: Int): ColorMatrixColorFilter {
    val look = Backdrop.look
    val key = lookKey
    val same = lookInit && (if (look == null) key == null else key != null && key.contentEquals(look))
    if (!same) {
        lookKey = look?.copyOf(); lookInit = true
        for (k in 0..2) {
            val cm = look?.let { android.graphics.ColorMatrix(it) } ?: android.graphics.ColorMatrix()
            cm.postConcat(android.graphics.ColorMatrix().apply { setSaturation(1.3f) })
            cm.postConcat(android.graphics.ColorMatrix(FloatArray(20).also { it[k * 6] = 1f; it[18] = 1f }))
            chF[k] = ColorMatrixColorFilter(cm)
        }
    }
    return chF[c]!!
}

/** Liquid glass: khúc xạ, tán sắc ở mép, độ rực màu, ánh bắt sáng theo độ nghiêng máy, phồng và loé sáng khi chạm. */
fun Modifier.glass(corner: Dp = 100.dp, tint: Color = Color.Transparent, zoom: Float = 1.04f): Modifier = composed {
    var pos by remember { mutableStateOf(Offset.Zero) }
    var down by remember { mutableStateOf(false) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    val mesh = remember { Mesh() }
    val paints = remember { Array(3) { APaint(APaint.FILTER_BITMAP_FLAG) } }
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
        // bóng đổ mềm: 3 lớp là đủ mượt
        for (i in 1..3) {
            val o = i * 2.dp.toPx()
            drawRoundRect(Color(0x0D000000), Offset(-o, -o + 3.dp.toPx()), Size(w + o * 2, h + o * 2), CornerRadius(rad + o))
        }
        val ang = (225f + Backdrop.light) * (Math.PI.toFloat() / 180f)
        val dir = Offset(cos(ang), sin(ang)) * (size.minDimension * 0.75f)
        val rim = Brush.linearGradient(0f to Color(0xF2FFFFFF), .32f to Color(0x28FFFFFF), .68f to Color(0x18FFFFFF), 1f to Color(0xB0FFFFFF),
            start = center + dir, end = center - dir)
        val shape = Path().apply { addRoundRect(RoundRect(0f, 0f, w, h, cr)) }
        val bg = Backdrop.frame
        clipPath(shape) {
            if (bg != null && Build.VERSION.SDK_INT >= 29) {
                val shader = Backdrop.shader(bg.asAndroidBitmap())
                val band = minOf(rad, 22.dp.toPx())
                val amp = band * (1.3f + 0.5f * p)
                mesh.build(w, h, rad, band)
                drawIntoCanvas {
                    val cv = it.nativeCanvas
                    for (c in 0..2) {
                        val paint = paints[c]
                        paint.shader = shader
                        paint.colorFilter = channel(c)
                        paint.xfermode = if (c > 0) ADD else null
                        mesh.aim(c, zoom, pos, amp * (1.18f - 0.18f * c))
                        cv.drawVertices(ACanvas.VertexMode.TRIANGLES, mesh.v.size, mesh.v, 0, mesh.t[c], 0, null, 0, LIDX, 0, LIDX.size, paint)
                    }
                }
            } else if (bg != null) {
                drawIntoCanvas { it.nativeCanvas.drawBitmap(bg.asAndroidBitmap(), AMatrix(Backdrop.matrix).apply { postTranslate(-pos.x, -pos.y) }, APaint(APaint.FILTER_BITMAP_FLAG)) }
            } else drawRect(Color(0x8C26262C))
            drawRect(tint)
            // ánh sáng phủ nhẹ phía trên, tối dần xuống dưới
            drawRect(Brush.verticalGradient(0f to Color(0x1CFFFFFF), .5f to Color(0x00FFFFFF), 1f to Color(0x0AFFFFFF)))
            // đốm bắt sáng chạy theo độ nghiêng máy
            val gl0 = center + dir * 0.9f
            val glint = Offset(gl0.x + (finger.x - gl0.x) * 0.6f * p, gl0.y + (finger.y - gl0.y) * 0.6f * p)
            drawRect(Brush.radialGradient(listOf(Color(0x3DFFFFFF), Color.Transparent), glint, maxOf(size.minDimension * 0.9f, 24.dp.toPx())))
            if (p > 0.01f) drawRect(Brush.radialGradient(listOf(Color.White.copy(alpha = (0.38f * p).coerceIn(0f, 1f)), Color.Transparent),
                finger, maxOf(h, 60.dp.toPx())), blendMode = BlendMode.Plus)
            // chiều sâu: đáy kính tối nhẹ như có độ dày
            drawRect(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color(0x24000000)))
            // viền sáng bên trong, mềm, đổi theo hướng sáng
            drawRoundRect(rim, cornerRadius = cr, alpha = 0.22f, style = Stroke(6.dp.toPx()))
            // vạch sáng thứ hai sát mép trong: cảm giác kính có cạnh vát
            val ins = 2.5.dp.toPx()
            drawRoundRect(rim, Offset(ins, ins), Size(w - ins * 2, h - ins * 2), CornerRadius((rad - ins).coerceAtLeast(0f)), alpha = 0.12f, style = Stroke(1.dp.toPx()))
        }
        val s = 1.3.dp.toPx()
        drawRoundRect(rim, Offset(s / 2, s / 2), Size(w - s, h - s), CornerRadius((rad - s / 2).coerceAtLeast(0f)), style = Stroke(s))
    }
}

/** Thanh chọn kính: viên kính trượt đàn hồi, giãn theo tốc độ, kéo được bằng ngón tay. */
@Composable
fun GlassSegmented(labels: List<String>, selected: Int, itemW: Dp, bare: Boolean = false, onSelect: (Int) -> Unit) {
    val pos = remember { Animatable(selected.coerceAtLeast(0).toFloat()) }
    var drag by remember { mutableStateOf<Float?>(null) }
    val pick by rememberUpdatedState(onSelect)
    val count by rememberUpdatedState(labels.size)
    LaunchedEffect(selected, drag) {
        val target = drag ?: selected.toFloat()
        if (target >= 0f) pos.animateTo(target, spring(dampingRatio = 0.68f, stiffness = if (drag != null) 900f else 380f))
    }
    Box((if (bare) Modifier else Modifier.glass()).padding(4.dp).width(itemW * labels.size).height(36.dp).pointerInput(itemW) {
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
                .glass(tint = Color(0x1AFFFFFF), zoom = 1.18f + lift * 0.12f))
        }
        Row {
            labels.forEachIndexed { i, t ->
                val on = i == selected
                Box(Modifier.width(itemW).fillMaxHeight().selectable(on, remember { MutableInteractionSource() }, null) { pick(i) }, Alignment.Center) {
                    Text(t, color = if (on) Gold else Color.White, fontSize = 12.sp, maxLines = 1, softWrap = false,
                        style = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color(0xB3000000), blurRadius = 6f)),
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                        modifier = if (t.length <= 3 && itemW < 60.dp) Modifier.graphicsLayer { rotationZ = UiRot.value } else Modifier)
                }
            }
        }
    }
}
