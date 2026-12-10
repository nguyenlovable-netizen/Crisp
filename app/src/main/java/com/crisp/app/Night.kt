package com.crisp.app

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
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
    val thr = 4 + (5 * power).toInt()
    parallel(h) { r0, r1 ->
        for (j in r0 * w until r1 * w) {
            val y0 = y[j].toInt() and 255; val yl = yb[j].toInt() and 255
            val yd = if (abs(yl - y0) < thr) (y0 * 3 + yl) / 4 else y0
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

/**
 * Khử nhiễu cho mọi ảnh trước khi làm nét: hạt màu li ti (chấm xanh, đỏ, vàng) và hạt sáng ở vùng phẳng.
 * Viền và chi tiết thật được giữ nhờ cổng theo độ chênh sáng cục bộ; vùng tối được khử mạnh hơn vì sẽ bị kéo sáng sau đó.
 * Ngưỡng tự thích nghi theo mức nhiễu đo được của chính ảnh, ảnh sạch thì gần như không bị đụng tới.
 */
fun denoise(src: Bitmap): Bitmap {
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
    val bm = boxBlur(y, w, h, 2)
    // Đo nhiễu: trung vị độ lệch giữa điểm ảnh và nền cục bộ
    val dh = IntArray(64); var dc = 0; var q = 0
    while (q < n) { dh[min(63, abs((y[q].toInt() and 255) - (bm[q].toInt() and 255)))]++; dc++; q += 11 }
    var acc = 0; var nz = 0
    for (v in 0 until 64) { acc += dh[v]; if (acc >= dc / 2) { nz = v; break } }
    val t = (nz * 2.6f + 3f).coerceIn(4f, 24f)
    val lv = (0.5f + nz / 4f).coerceIn(0.5f, 1f)
    val rc = (max(w, h) / 800).coerceIn(3, 7) + 1
    val cbs = boxBlur(cb, w, h, rc)
    val crs = boxBlur(cr, w, h, rc)
    parallel(h) { r0, r1 ->
        for (i in r0 * w until r1 * w) {
            val y0 = y[i].toInt() and 255; val yb = bm[i].toInt() and 255
            val d = abs(y0 - yb).toFloat()
            val dark = ((140 - yb) / 140f).coerceIn(0f, 1f)
            val kl = (1f - d / t).coerceIn(0f, 1f) * (0.55f + 0.35f * dark) * lv
            val dy = (yb - y0) * kl
            val kc = (1f - d / (t * 2.5f)).coerceIn(0f, 1f) * 0.95f
            val du = (((cbs[i].toInt() and 255) - (cb[i].toInt() and 255)) * kc)
            val dv = (((crs[i].toInt() and 255) - (cr[i].toInt() and 255)) * kc)
            val p = px[i]
            val r = (((p shr 16) and 255) + dy + 1.402f * dv).toInt().coerceIn(0, 255)
            val g = (((p shr 8) and 255) + dy - 0.344f * du - 0.714f * dv).toInt().coerceIn(0, 255)
            val b = ((p and 255) + dy + 1.772f * du).toInt().coerceIn(0, 255)
            px[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }
    return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
}
