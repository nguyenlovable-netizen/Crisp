package com.crisp.app

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow

/** Độ sáng trung bình 0..255 (lấy mẫu thưa). */
fun meanLuma(b: Bitmap): Float {
    val s = Bitmap.createScaledBitmap(b, 64, max(1, 64 * b.height / b.width), true)
    val p = IntArray(s.width * s.height); s.getPixels(p, 0, s.width, 0, 0, s.width, s.height)
    if (s !== b) s.recycle()
    var t = 0L
    for (q in p) t += (77 * ((q shr 16) and 255) + 150 * ((q shr 8) and 255) + 29 * (q and 255)) shr 8
    return t.toFloat() / p.size
}

/**
 * Chụp đêm: khử nhiễu màu (hạt màu là thứ xấu nhất ban đêm), khử nhiễu sáng nhẹ ở vùng phẳng,
 * rồi kéo sáng bằng đường cong mũ giữ nguyên điểm trắng nên đèn đường không cháy thêm.
 * power 0..1 = mức kéo sáng.
 */
fun nightBoost(src: Bitmap, power: Float): Bitmap {
    val w = src.width; val h = src.height; val n = w * h
    val px = IntArray(n); src.getPixels(px, 0, w, 0, 0, w, h)
    val y = ByteArray(n); val cb = ByteArray(n); val cr = ByteArray(n)
    parallel(h) { r0, r1 ->
        for (i in r0 * w until r1 * w) {
            val p = px[i]; val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255
            y[i] = ((77 * r + 150 * g + 29 * b) shr 8).toByte()
            cb[i] = (((-43 * r - 85 * g + 128 * b) shr 8) + 128).coerceIn(0, 255).toByte()
            cr[i] = (((128 * r - 107 * g - 21 * b) shr 8) + 128).coerceIn(0, 255).toByte()
        }
    }
    val cbs = boxBlur(boxBlur(cb, w, h, 3), w, h, 3)
    val crs = boxBlur(boxBlur(cr, w, h, 3), w, h, 3)
    val yb = boxBlur(y, w, h, 1)
    val hist = IntArray(256); var cnt = 0
    var k = 0
    while (k < n) { hist[y[k].toInt() and 255]++; cnt++; k += 7 }
    var acc = 0; var medV = 255
    for (v in 0..255) { acc += hist[v]; if (acc >= cnt / 2) { medV = v; break } }
    val med = max(medV, 2) / 255f
    val target = (0.30f + 0.12f * power).coerceAtMost(0.44f)
    // tìm độ cong a để f(med) = target, f(x) = (1 - e^(-ax)) / (1 - e^(-a))
    fun f(x: Float, a: Float): Float = (1f - exp(-a * x)) / (1f - exp(-a))
    var lo = 0.01f; var hi = 40f
    if (f(med, lo) >= target) hi = lo
    else repeat(30) { val m = (lo + hi) / 2; if (f(med, m) < target) lo = m else hi = m }
    val a = hi
    val lut = FloatArray(256) { v -> 255f * f(v / 255f, a) }
    val thr = 5 + (8 * power).toInt()
    parallel(h) { r0, r1 ->
        for (j in r0 * w until r1 * w) {
            val y0 = y[j].toInt() and 255; val yl = yb[j].toInt() and 255
            val yd = if (abs(yl - y0) < thr) (y0 * 2 + yl * 3) / 5 else y0
            val yo = lut[yd]
            val s = ((yo + 4f) / (yd + 4f)).coerceIn(1f, 2.2f).pow(0.6f)
            val u = ((cbs[j].toInt() and 255) - 128) * s; val v = ((crs[j].toInt() and 255) - 128) * s
            val r = (yo + 1.402f * v).toInt().coerceIn(0, 255)
            val g = (yo - 0.344f * u - 0.714f * v).toInt().coerceIn(0, 255)
            val b = (yo + 1.772f * u).toInt().coerceIn(0, 255)
            px[j] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }
    return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
}
