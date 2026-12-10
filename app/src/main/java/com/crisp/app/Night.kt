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

private fun bil(a: ByteArray, k00: Int, k01: Int, k10: Int, k11: Int, tx: Float, ty: Float): Float {
    val p = a[k00].toInt() and 255; val q = a[k01].toInt() and 255
    val r = a[k10].toInt() and 255; val t = a[k11].toInt() and 255
    return (p + (q - p) * tx) * (1f - ty) + (r + (t - r) * tx) * ty
}

/**
 * Khử nhiễu đa tỉ lệ cho mọi ảnh, trị cả hạt màu to (chấm xanh, đỏ như nhiễu sóng) lẫn hạt sáng:
 * 1) Đo độ nhiễu thật của ảnh (trung vị độ lệch), mọi ngưỡng bám theo số đo này.
 * 2) Thu nhỏ 4 lần: ở đó hạt chỉ còn 1/4, lọc song phương 9x9 theo độ sáng nên viền không bị nhoè.
 * 3) Phóng lại và trộn vào ảnh gốc: màu được làm mịn mạnh ở vùng phẳng (cổng theo viền ở tỉ lệ lớn, không bị hạt đánh lừa),
 *    độ sáng chỉ kéo về nền khi chênh lệch nằm trong mức nhiễu, nên chi tiết thật được giữ.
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
    // Thu nhỏ 4 lần bằng trung bình
    val f = 4; val sw = max(1, w / f); val sh = max(1, h / f); val sn = sw * sh
    val ys = ByteArray(sn); val cbs = ByteArray(sn); val crs = ByteArray(sn)
    parallel(sh) { j0, j1 ->
        for (j in j0 until j1) for (i in 0 until sw) {
            var a = 0; var b = 0; var c = 0
            for (dy in 0 until f) {
                val row = min(j * f + dy, h - 1) * w
                for (dx in 0 until f) { val k = row + min(i * f + dx, w - 1); a += y[k].toInt() and 255; b += cb[k].toInt() and 255; c += cr[k].toInt() and 255 }
            }
            val o = j * sw + i
            ys[o] = (a / (f * f)).toByte(); cbs[o] = (b / (f * f)).toByte(); crs[o] = (c / (f * f)).toByte()
        }
    }
    // Đo nhiễu thật của ảnh
    val bm = boxBlur(y, w, h, 2)
    val dh = IntArray(64); var dc = 0; var q = 0
    while (q < n) { dh[min(63, abs((y[q].toInt() and 255) - (bm[q].toInt() and 255)))]++; dc++; q += 11 }
    var acc = 0; var nz = 0
    for (v in 0 until 64) { acc += dh[v]; if (acc >= dc / 2) { nz = v; break } }
    val sigma = nz * 1.6f + 0.8f
    val t = (sigma * 2.2f).coerceIn(5f, 40f)
    val sr = (sigma * 1.6f + 6f).coerceIn(8f, 50f)
    val lv = (0.6f + nz / 5f).coerceIn(0.6f, 1f)
    val wt = FloatArray(256) { exp(-(it * it) / (2f * sr * sr)) }
    // Lọc song phương ở độ phân giải thấp: trọng số theo độ giống nhau về sáng
    val yd = ByteArray(sn); val cbd = ByteArray(sn); val crd = ByteArray(sn)
    val rad = 4
    parallel(sh) { j0, j1 ->
        for (j in j0 until j1) for (i in 0 until sw) {
            val c0 = ys[j * sw + i].toInt() and 255
            var sum = 0f; var sy = 0f; var sb = 0f; var sc = 0f
            for (dj in -rad..rad) {
                val jj = (j + dj).coerceIn(0, sh - 1) * sw
                for (di in -rad..rad) {
                    val k = jj + (i + di).coerceIn(0, sw - 1)
                    val v = ys[k].toInt() and 255
                    val g = wt[abs(v - c0)]
                    sum += g; sy += g * v; sb += g * (cbs[k].toInt() and 255); sc += g * (crs[k].toInt() and 255)
                }
            }
            val o = j * sw + i
            yd[o] = (sy / sum + 0.5f).toInt().toByte(); cbd[o] = (sb / sum + 0.5f).toInt().toByte(); crd[o] = (sc / sum + 0.5f).toInt().toByte()
        }
    }
    // Phóng lại và trộn vào ảnh gốc
    parallel(h) { y0, y1 ->
        for (yy in y0 until y1) {
            val fy = ((yy + 0.5f) / f - 0.5f).coerceIn(0f, sh - 1f); val j0 = fy.toInt(); val j1 = min(j0 + 1, sh - 1); val ty = fy - j0
            for (x in 0 until w) {
                val fx = ((x + 0.5f) / f - 0.5f).coerceIn(0f, sw - 1f); val i0 = fx.toInt(); val i1 = min(i0 + 1, sw - 1); val tx = fx - i0
                val k00 = j0 * sw + i0; val k01 = j0 * sw + i1; val k10 = j1 * sw + i0; val k11 = j1 * sw + i1
                val i = yy * w + x
                val y0v = y[i].toInt() and 255
                val ydu = bil(yd, k00, k01, k10, k11, tx, ty)
                val ysu = bil(ys, k00, k01, k10, k11, tx, ty)
                val dark = ((140f - ydu) / 140f).coerceIn(0f, 1f)
                val kl = (1f - abs(y0v - ydu) / t).coerceIn(0f, 1f) * (0.7f + 0.15f * dark) * lv
                val dy = (ydu - y0v) * kl
                val edge = abs((bm[i].toInt() and 255) - ysu)
                val kc = (1f - edge / (8f + sigma * 1.2f)).coerceIn(0f, 1f) * 0.97f
                val du = (bil(cbd, k00, k01, k10, k11, tx, ty) - (cb[i].toInt() and 255)) * kc
                val dv = (bil(crd, k00, k01, k10, k11, tx, ty) - (cr[i].toInt() and 255)) * kc
                val p = px[i]
                val r = (((p shr 16) and 255) + dy + 1.402f * dv).toInt().coerceIn(0, 255)
                val g = (((p shr 8) and 255) + dy - 0.344f * du - 0.714f * dv).toInt().coerceIn(0, 255)
                val b = ((p and 255) + dy + 1.772f * du).toInt().coerceIn(0, 255)
                px[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
    }
    return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
}
