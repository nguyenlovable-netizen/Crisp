package com.crisp.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** level: 0 = ảnh gốc, 1 = sắc nét (ghép khung + làm nét). */
fun processShot(files: List<File>, level: Int, ctx: Context, night: Boolean = false, strength: Float = STRENGTH, onProgress: (Int) -> Unit): Pair<Bitmap, Bitmap> {
    // chấm độ nét các khung song song trên mọi nhân CPU
    var use = files
    val best = if (files.size == 1) files[0] else {
        val sc = DoubleArray(files.size)
        parallel(files.size) { s0, s1 -> for (i in s0 until s1) sc[i] = sharpScore(files[i]) }
        val mx = sc.maxOrNull() ?: 0.0
        use = files.filterIndexed { i, _ -> sc[i] >= mx * 0.6 }   // khung mờ/rung bị loại, không đem ghép
        files[sc.indices.maxByOrNull { sc[it] } ?: 0]
    }
    if (level == 0) { val one = decodeSmall(best, 1); return one to one }
    val merged = try { merge(best, use.filter { it != best }, if (night) 40 else 24) } catch (e: OutOfMemoryError) { decodeSmall(best, 1) }
    onProgress(25)
    // Khử nhiễu trước khi kéo sáng và làm nét, để hạt không bị khuếch đại
    val bmp = try { denoise(merged).also { merged.recycle() } } catch (e: OutOfMemoryError) { merged }
    onProgress(35)
    val before = decodeSmall(best, 2)
    // Tối thì tự kéo sáng, kể cả khi không bật chế độ Đêm
    val dark = meanLuma(bmp)
    val boosted = when {
        night -> nightBoost(bmp, 1f)
        dark < 72f -> nightBoost(bmp, ((72f - dark) / 48f).coerceIn(0.25f, 1f))
        else -> bmp
    }
    // Kéo sáng làm hạt nổi lên: khử nhiễu thêm một lần trên ảnh đã sáng
    val lit = if (boosted !== bmp) {
        bmp.recycle()
        try { denoise(boosted).also { boosted.recycle() } } catch (e: OutOfMemoryError) { boosted }
    } else bmp
    onProgress(55)
    val sharp = enhance(lit, if (night || dark < 72f) strength * 0.9f else strength)
    onProgress(90)
    lit.recycle()
    return before to if (level == 2) portrait(sharp) else sharp
}

/** Độ mạnh làm nét: 0.6 nhẹ, 1.0 vừa, 1.4 gắt. Đổi ở đây. */
const val STRENGTH = 1.25f

fun decodeSmall(f: File, sample: Int): Bitmap {
    var b = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })
    val deg = when (ExifInterface(f.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
        else -> 0f
    }
    if (deg != 0f) b = Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(deg) }, true)
    return b
}

/** Điểm độ nét (phương sai Laplacian) - khung rung tay sẽ điểm thấp. */
fun sharpScore(f: File): Double {
    val b = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = 4 }) ?: return 0.0
    val w = b.width; val h = b.height
    val p = IntArray(w * h); b.getPixels(p, 0, w, 0, 0, w, h); b.recycle()
    var s = 0.0
    for (y in 1 until h - 1) for (x in 1 until w - 1) {
        val i = y * w + x
        val d = 4 * ((p[i] shr 8) and 255) - ((p[i - 1] shr 8) and 255) - ((p[i + 1] shr 8) and 255) -
            ((p[i - w] shr 8) and 255) - ((p[i + w] shr 8) and 255)
        s += d.toDouble() * d
    }
    return s / (w * h)
}

inline fun parallel(n: Int, crossinline body: (Int, Int) -> Unit) {
    val t = Runtime.getRuntime().availableProcessors().coerceIn(1, 8)
    val ths = (0 until t).map { i -> Thread { body(n * i / t, n * (i + 1) / t) }.also { it.start() } }
    ths.forEach { it.join() }
}

/** Làm mờ hộp (box blur) tách hàng/cột, chạy song song. */
fun boxBlur(src: ByteArray, w: Int, h: Int, r: Int): ByteArray {
    val tmp = ByteArray(w * h); val out = ByteArray(w * h); val d = 2 * r + 1
    parallel(h) { y0, y1 ->
        for (y in y0 until y1) {
            val row = y * w
            var s = 0
            for (k in -r..r) s += src[row + k.coerceIn(0, w - 1)].toInt() and 255
            for (x in 0 until w) {
                tmp[row + x] = (s / d).toByte()
                s += (src[row + min(x + r + 1, w - 1)].toInt() and 255) - (src[row + max(x - r, 0)].toInt() and 255)
            }
        }
    }
    parallel(w) { x0, x1 ->
        val s = IntArray(x1 - x0)
        for (x in x0 until x1) { var a = 0; for (k in -r..r) a += tmp[k.coerceIn(0, h - 1) * w + x].toInt() and 255; s[x - x0] = a }
        for (y in 0 until h) {
            val ya = min(y + r + 1, h - 1) * w; val yr = max(y - r, 0) * w; val o = y * w
            for (x in x0 until x1) {
                out[o + x] = (s[x - x0] / d).toByte()
                s[x - x0] += (tmp[ya + x].toInt() and 255) - (tmp[yr + x].toInt() and 255)
            }
        }
    }
    return out
}

/** Làm mờ bán kính lớn: thu nhỏ 4 lần, mờ, phóng lại có nội suy. Ít phép tính hơn nhiều so với mờ hai lượt ở độ phân giải gốc. */
fun bigBlur(y: ByteArray, w: Int, h: Int): ByteArray {
    val f = 4; val sw = max(1, w / f); val sh = max(1, h / f)
    val s = ByteArray(sw * sh)
    parallel(sh) { j0, j1 ->
        for (j in j0 until j1) for (i in 0 until sw) {
            var a = 0
            for (dy in 0 until f) { val row = min(j * f + dy, h - 1) * w; for (dx in 0 until f) a += y[row + min(i * f + dx, w - 1)].toInt() and 255 }
            s[j * sw + i] = (a / (f * f)).toByte()
        }
    }
    val b = boxBlur(s, sw, sh, 2)
    val out = ByteArray(w * h)
    parallel(h) { y0, y1 ->
        for (yy in y0 until y1) {
            val fy = ((yy + 0.5f) / f - 0.5f).coerceIn(0f, sh - 1f); val j0 = fy.toInt(); val j1 = min(j0 + 1, sh - 1); val ty = fy - j0
            for (x in 0 until w) {
                val fx = ((x + 0.5f) / f - 0.5f).coerceIn(0f, sw - 1f); val i0 = fx.toInt(); val i1 = min(i0 + 1, sw - 1); val tx = fx - i0
                val a = b[j0 * sw + i0].toInt() and 255; val c = b[j0 * sw + i1].toInt() and 255
                val d = b[j1 * sw + i0].toInt() and 255; val e = b[j1 * sw + i1].toInt() and 255
                out[yy * w + x] = (((a + (c - a) * tx) * (1f - ty) + (d + (e - d) * tx) * ty) + 0.5f).toInt().toByte()
            }
        }
    }
    return out
}

/**
 * Pipeline: (1) kéo cân bằng sáng tự động + đường cong S nhẹ
 * (2) làm nét đa tầng trên kênh sáng: chi tiết mịn + local contrast
 * (3) "coring" chặn khuếch đại nhiễu, giới hạn viền sáng (halo)
 * (4) tăng vibrance (màu nhạt tăng nhiều, màu đã đậm giữ nguyên) cho màu chân thực
 */
fun enhance(src: Bitmap, strength: Float): Bitmap {
    val w = src.width; val h = src.height; val n = w * h
    val px = IntArray(n); src.getPixels(px, 0, w, 0, 0, w, h)
    val y = ByteArray(n); val hist = IntArray(256)
    parallel(n) { s0, s1 ->
        for (i in s0 until s1) {
            val p = px[i]
            y[i] = ((77 * ((p shr 16) and 255) + 150 * ((p shr 8) and 255) + 29 * (p and 255)) shr 8).toByte()
        }
    }
    var sampled = 0
    for (i in 0 until n step 4) { hist[y[i].toInt() and 255]++; sampled++ }
    fun pct(f: Double): Int { var a = 0L; val t = (sampled * f).toLong(); for (v in 0..255) { a += hist[v]; if (a >= t) return v }; return 255 }
    val lo = pct(0.003).coerceAtMost(25); val hi = pct(0.997).coerceAtLeast(230)
    val lut = FloatArray(256) { v ->
        val t = ((v - lo).toFloat() / (hi - lo)).coerceIn(0f, 1f)
        val s = t * t * (3f - 2f * t)
        (t * 0.75f + s * 0.25f) * 255f
    }
    val b0 = boxBlur(y, w, h, 1)
    val b1 = boxBlur(y, w, h, 2)
    val b2 = bigBlur(y, w, h)
    // Ước lượng nhiễu (trung vị chi tiết mịn) để ngưỡng chặn nhiễu tự thích nghi theo ISO
    val dh = IntArray(64); var dc = 0; var q = 0
    while (q < n) { dh[min(63, abs((y[q].toInt() and 255) - (b0[q].toInt() and 255)))]++; dc++; q += 11 }
    var acc = 0; var noise = 0
    for (v in 0 until 64) { acc += dh[v]; if (acc >= dc / 2) { noise = v; break } }
    val core = (noise * 1.8f).coerceIn(4f, 12f)
    // Ảnh nhiều nhiễu thì làm nét tinh nhẹ lại, không khuếch đại hạt
    val nf = (1.25f - noise / 6f).coerceIn(0.45f, 1f)
    val a0 = 0.6f * strength * nf; val a1 = (0.6f + 0.4f * nf) * strength; val a2 = 0.7f * strength
    parallel(h) { y0, y1 ->
        for (i in y0 * w until y1 * w) {
            val p = px[i]; val yy = y[i].toInt() and 255
            var det = a0 * (yy - (b0[i].toInt() and 255)) + a1 * (yy - (b1[i].toInt() and 255)) + a2 * (yy - (b2[i].toInt() and 255))
            val m = abs(det)
            if (m < core) det *= m / core
            det /= 1f + abs(det) / 90f
            // chặn viền sáng/tối giả: không vượt quá điểm lân cận quá xa
            val l = y[max(i - 1, 0)].toInt() and 255; val rt = y[min(i + 1, n - 1)].toInt() and 255
            val up = y[max(i - w, 0)].toInt() and 255; val dn = y[min(i + w, n - 1)].toInt() and 255
            val floor = min(yy, min(min(l, rt), min(up, dn))) - 14
            val ceil = max(yy, max(max(l, rt), max(up, dn))) + 14
            det = (yy + det).coerceIn(floor.toFloat(), ceil.toFloat()) - yy
            // HDR cục bộ: nâng vùng tối, giữ lại chi tiết vùng cháy
            val around = b2[i].toInt() and 255
            val shade = max(0, 120 - around) / 120f
            val dy = lut[yy] - yy + det + yy * 0.45f * shade * shade - max(0, around - 175) * 0.22f * ((255 - yy) / 60f).coerceIn(0f, 1f)
            val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255
            val sat = (max(r, max(g, b)) - min(r, min(g, b))) / 255f
            val k = 1f + 0.25f * nf * (1f - sat)
            val rr = (yy + (r - yy) * k + dy).toInt().coerceIn(0, 255)
            val gg = (yy + (g - yy) * k + dy).toInt().coerceIn(0, 255)
            val bb = (yy + (b - yy) * k + dy).toInt().coerceIn(0, 255)
            px[i] = (0xFF shl 24) or (rr shl 16) or (gg shl 8) or bb
        }
    }
    return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
}

private class Gray(val g: ByteArray, val w: Int, val h: Int)

private fun grayOf(src: Bitmap, scale: Int): Gray {
    val gw = max(1, src.width / scale); val gh = max(1, src.height / scale)
    val sm = Bitmap.createScaledBitmap(src, gw, gh, true)
    val p = IntArray(gw * gh); sm.getPixels(p, 0, gw, 0, 0, gw, gh)
    if (sm !== src) sm.recycle()
    return Gray(ByteArray(gw * gh) { ((p[it] shr 8) and 255).toByte() }, gw, gh)
}

/** Tìm độ lệch quanh (cx, cy) trong bán kính range, so mẫu thưa trên ảnh xám nhỏ (nhanh hơn cách cũ hàng chục lần). */
private fun searchShift(a: Gray, b: Gray, cx: Int, cy: Int, range: Int): IntArray {
    var best = Long.MAX_VALUE; var ox = cx; var oy = cy
    val m = 8; val step = max(3, min(a.w, a.h) / 40)
    for (j in -range..range) for (i in -range..range) {
        val sx = cx + i; val sy = cy + j
        var err = 0L
        var y = m
        while (y < a.h - m) {
            val yb = (y + sy).coerceIn(0, b.h - 1) * b.w
            var x = m
            while (x < a.w - m) {
                err += abs((a.g[y * a.w + x].toInt() and 255) - (b.g[yb + (x + sx).coerceIn(0, b.w - 1)].toInt() and 255))
                x += step
            }
            y += step
        }
        if (err < best) { best = err; ox = sx; oy = sy }
    }
    return intArrayOf(ox, oy)
}

/** Ghép nhiều khung để khử nhiễu: căn lệch (tịnh tiến) rồi lấy trung bình, bỏ điểm khác biệt lớn (vật chuyển động). */
fun merge(ref: File, others: List<File>, tol: Int = 36): Bitmap {
    val base = decodeSmall(ref, 1)
    if (others.isEmpty()) return base
    val w = base.width; val h = base.height
    val px = IntArray(w * h); base.getPixels(px, 0, w, 0, 0, w, h)
    val ref8 = grayOf(base, 8); val ref2 = grayOf(base, 2)
    base.recycle()
    val cnt = ByteArray(w * h) { 1 }
    for (f in others) {
        val b = decodeSmall(f, 1)
        if (b.width == w && b.height == h) {
            // 3 tầng: 1/8 (±64px) -> 1/2 -> điểm ảnh gốc (±2px)
            val s8 = searchShift(ref8, grayOf(b, 8), 0, 0, 8)
            val s2 = searchShift(ref2, grayOf(b, 2), s8[0] * 4, s8[1] * 4, 5)
            var dx = s2[0] * 2; var dy = s2[1] * 2
            val cx = dx; val cy = dy
            var bestErr = Long.MAX_VALUE; var bestN = 1
            for (j in -2..2) for (i in -2..2) {
                val sx = cx + i; val sy = cy + j
                var err = 0L; var nn = 0
                for (y in 80 until h - 80 step 61) for (x in 80 until w - 80 step 61) { nn++
                    err += abs(((px[y * w + x] shr 8) and 255) - ((b.getPixel((x + sx).coerceIn(0, w - 1), (y + sy).coerceIn(0, h - 1)) shr 8) and 255)) }
                if (err < bestErr) { bestErr = err; bestN = nn; dx = sx; dy = sy }
            }
            if (bestErr / max(bestN, 1) > tol / 2) { b.recycle(); continue }   // căn lệch/vật chuyển động: bỏ khung, không làm mờ ảnh
            val fdx = dx; val fdy = dy
            parallel(h) { y0, y1 ->
                val row = IntArray(w)
                for (y in y0 until y1) {
                    val sy = y + fdy
                    if (sy !in 0 until h) continue
                    b.getPixels(row, 0, w, 0, sy, w, 1)
                    for (x in 0 until w) {
                        val sx = x + fdx
                        if (sx !in 0 until w) continue
                        val i = y * w + x; val a = px[i]; val q = row[sx]
                        val ar = (a shr 16) and 255; val ag = (a shr 8) and 255; val ab = a and 255
                        val r = (q shr 16) and 255; val g = (q shr 8) and 255; val bl = q and 255
                        if (abs(ar - r) + abs(ag - g) + abs(ab - bl) > tol) continue
                        val c = cnt[i].toInt(); val n = c + 1
                        px[i] = (0xFF shl 24) or (((ar * c + r + n / 2) / n) shl 16) or
                            (((ag * c + g + n / 2) / n) shl 8) or ((ab * c + bl + n / 2) / n)
                        cnt[i] = n.toByte()
                    }
                }
            }
        }
        b.recycle()
    }
    return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
}
