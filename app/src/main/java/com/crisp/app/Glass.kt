package com.crisp.app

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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Ảnh nền thu nhỏ, làm mờ của khung ngắm. Các miếng kính "nhìn xuyên" vào đây. */
object Backdrop {
    var frame by mutableStateOf<ImageBitmap?>(null)
    var root = IntSize.Zero
}

/** Lấy khung ngắm ở cỡ rất nhỏ (~12 lần/giây) nên gần như không tốn máy. */
suspend fun feedBackdrop(pv: PreviewView, look: () -> FloatArray?, active: () -> Boolean) {
    val w = 96
    var raw: Bitmap? = null
    val out = arrayOfNulls<Bitmap>(2)
    var n = 0
    try {
        while (true) {
            delay(80)
            val tv = (0 until pv.childCount).map { pv.getChildAt(it) }.filterIsInstance<TextureView>().firstOrNull()
            if (!active() || tv == null || !tv.isAvailable || pv.width == 0 || tv.width == 0) continue
            val k = w / pv.width.toFloat()
            val h = (pv.height * k).roundToInt().coerceAtLeast(1)
            val rh = (w * tv.height / tv.width).coerceAtLeast(1)
            val src = raw?.takeIf { it.height == rh } ?: Bitmap.createBitmap(w, rh, Bitmap.Config.ARGB_8888).also { raw = it }
            tv.getBitmap(src)
            val i = n++ and 1
            val dst = out[i]?.takeIf { it.height == h } ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { out[i] = it }
            // Đặt đúng vị trí như đang hiện trên màn hình (cắt, xoay, lật camera trước)
            val m = AMatrix().apply {
                setScale(tv.width / w.toFloat(), tv.height / rh.toFloat())
                postConcat(tv.getTransform(null))
                postConcat(tv.matrix)
                postTranslate(tv.left.toFloat(), tv.top.toFloat())
                postScale(k, k)
            }
            val paint = APaint(APaint.FILTER_BITMAP_FLAG).apply { look()?.let { colorFilter = ColorMatrixColorFilter(it) } }
            ACanvas(dst).apply { drawColor(android.graphics.Color.BLACK); drawBitmap(src, m, paint) }
            withContext(Dispatchers.Default) { blur(dst) }
            Backdrop.root = IntSize(pv.width, pv.height)
            Backdrop.frame = dst.asImageBitmap()
        }
    } finally { Backdrop.frame = null }
}

private fun blur(b: Bitmap, r: Int = 2) {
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

/**
 * Kính lỏng bản nhẹ: nền mờ, mép phóng như thấu kính, lớp sáng chéo và viền bắt sáng.
 * tint: màu phủ; zoom: độ phóng phần giữa (viên chọn).
 */
fun Modifier.glass(corner: Dp = 100.dp, tint: Color = Color(0x30000000), zoom: Float = 1f): Modifier = composed {
    var pos by remember { mutableStateOf(Offset.Zero) }
    onGloballyPositioned { pos = it.positionInRoot() }.drawBehind {
        val rad = minOf(corner.toPx(), size.minDimension / 2)
        val cr = CornerRadius(rad)
        val shape = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, cr)) }
        val bg = Backdrop.frame
        clipPath(shape) {
            if (bg != null) {
                fun backdrop() = drawImage(bg, dstOffset = IntOffset(-pos.x.roundToInt(), -pos.y.roundToInt()), dstSize = Backdrop.root)
                scale(zoom, center) { backdrop() }
                // Khúc xạ: dải mép bẻ hình mạnh hơn phần giữa
                val e = minOf(9.dp.toPx(), size.minDimension / 4)
                val inner = Path().apply { addRoundRect(RoundRect(e, e, size.width - e, size.height - e, CornerRadius((rad - e).coerceAtLeast(0f)))) }
                clipPath(inner, ClipOp.Difference) { scale(zoom * 1.28f, center) { backdrop() } }
            } else drawRect(Color(0x8C26262C))
            drawRect(tint)
            drawRect(Brush.linearGradient(0f to Color(0x38FFFFFF), .45f to Color(0x0AFFFFFF), 1f to Color(0x1FFFFFFF),
                start = Offset.Zero, end = Offset(size.width, size.height)))
            // Quầng sáng phía trong mép
            drawRoundRect(Color(0x14FFFFFF), cornerRadius = cr, style = Stroke(6.dp.toPx()))
        }
        val s = 1.2.dp.toPx()
        drawRoundRect(Brush.linearGradient(0f to Color(0xCCFFFFFF), .3f to Color(0x30FFFFFF), .7f to Color(0x18FFFFFF), 1f to Color(0x80FFFFFF),
            start = Offset.Zero, end = Offset(size.width, size.height)),
            Offset(s / 2, s / 2), Size(size.width - s, size.height - s), CornerRadius((rad - s / 2).coerceAtLeast(0f)), style = Stroke(s))
    }
}

/** Nhún đàn hồi khi nhấn. */
@Composable
fun pressScale(src: MutableInteractionSource): Float {
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.88f else 1f, spring(dampingRatio = 0.45f, stiffness = 500f), label = "press")
    return s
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
        if (selected >= 0 || drag != null) {
            val stretch = (kotlin.math.abs(pos.velocity) * 0.025f).coerceAtMost(0.3f)
            Box(Modifier.offset { IntOffset((itemW.toPx() * (pos.value - stretch / 2)).roundToInt(), 0) }
                .width(itemW * (1f + stretch)).fillMaxHeight().glass(tint = Color(0x33FFFFFF), zoom = 1.12f))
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
