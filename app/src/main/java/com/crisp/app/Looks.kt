package com.crisp.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.TextureView
import android.view.View
import androidx.camera.view.PreviewView

private val ID: FloatArray = ColorMatrix().array.copyOf()

/** Bộ lọc màu: cùng một ma trận cho khung ngắm và ảnh lưu, nên thấy sao chụp vậy. */
class Look(val name: String, val m: FloatArray, val vignette: Float = 0f) {
    val none: Boolean get() = vignette == 0f && m.contentEquals(ID)
    /** k = độ mạnh 0..1, nội suy giữa ảnh gốc và bộ lọc. */
    fun matrix(k: Float) = FloatArray(20) { ID[it] + (m[it] - ID[it]) * k }
}

private fun lin(r: Float, g: Float, b: Float, o: Float = 0f) =
    floatArrayOf(r, 0f, 0f, 0f, o, 0f, g, 0f, 0f, o, 0f, 0f, b, 0f, o, 0f, 0f, 0f, 1f, 0f)
private fun con(c: Float, lift: Float = 0f) = lin(c, c, c, 128f * (1 - c) + lift)
private fun sat(s: Float) = ColorMatrix().apply { setSaturation(s) }.array.copyOf()
private fun chain(vararg ms: FloatArray): FloatArray {
    val x = ColorMatrix(); ms.forEach { x.postConcat(ColorMatrix(it)) }; return x.array.copyOf()
}

val LOOKS = listOf(
    Look("Tự nhiên", ID),
    Look("Rực rỡ", chain(sat(1.35f), con(1.08f))),
    Look("Ấm áp", chain(lin(1.07f, 1.01f, 0.9f, 3f), sat(1.1f))),
    Look("Trong trẻo", chain(lin(0.94f, 1f, 1.07f, 4f), sat(1.05f), con(1.04f))),
    Look("Điện ảnh", chain(sat(0.85f),
        floatArrayOf(1.08f, -0.04f, -0.04f, 0f, -6f, -0.02f, 1.03f, -0.01f, 0f, 0f, -0.06f, 0.04f, 1.02f, 0f, 14f, 0f, 0f, 0f, 1f, 0f),
        con(1.12f)), 0.3f),
    Look("Phim xưa", chain(sat(0.8f), lin(1.05f, 1f, 0.88f), con(0.86f, 10f)), 0.25f),
    Look("Mơ màng", chain(lin(1.04f, 0.98f, 1.03f), con(0.9f, 14f), sat(0.9f))),
    Look("Đen trắng", chain(sat(0f), con(1.1f))),
    Look("Noir", chain(sat(0f), con(1.4f)), 0.4f),
)

/** Áp bộ lọc + viền tối lên ảnh đã xử lý. */
fun applyLook(src: Bitmap, look: Look, k: Float): Bitmap {
    if (look.none || k <= 0f) return src
    val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
    val c = Canvas(out)
    c.drawBitmap(src, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(look.matrix(k)) })
    val v = look.vignette * k
    if (v > 0f) {
        val w = src.width.toFloat(); val h = src.height.toFloat()
        c.drawRect(0f, 0f, w, h, Paint().apply {
            shader = RadialGradient(w / 2, h / 2, kotlin.math.hypot(w, h) / 2,
                intArrayOf(0, 0, android.graphics.Color.argb((255 * v).toInt(), 0, 0, 0)), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        })
    }
    return out
}

/** Xem trước bộ lọc trực tiếp trên khung ngắm (TextureView, chạy bằng GPU). */
fun PreviewView.showLook(look: Look, k: Float) {
    val p = if (look.none || k <= 0f) null else Paint().apply { colorFilter = ColorMatrixColorFilter(look.matrix(k)) }
    val tv = (0 until childCount).map { getChildAt(it) }.filterIsInstance<TextureView>().firstOrNull()
    if (tv != null) tv.setLayerPaint(p) else setLayerType(if (p == null) View.LAYER_TYPE_NONE else View.LAYER_TYPE_HARDWARE, p)
}

/** Ảnh mẫu cho ô bộ lọc khi chưa chụp tấm nào. */
fun swatch(): Bitmap {
    val b = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888); val c = Canvas(b)
    c.drawRect(0f, 0f, 120f, 120f, Paint().apply {
        shader = LinearGradient(0f, 0f, 120f, 120f, intArrayOf(0xFF2E6BD9.toInt(), 0xFFF2A65A.toInt(), 0xFFE5484D.toInt()), null, Shader.TileMode.CLAMP)
    })
    c.drawCircle(84f, 36f, 18f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFF1C9.toInt() })
    return b
}
