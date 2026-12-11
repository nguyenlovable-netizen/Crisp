package com.crisp.app

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Ảnh nền thu nhỏ, tách ba kênh màu 0..1 để lấy mẫu nhanh (không phụ thuộc Android). */
class GlassBuf(val w: Int, val h: Int, val r: FloatArray, val g: FloatArray, val b: FloatArray)

/** Kết quả thân kính: điểm ảnh ARGB opaque, và kính đang "sáng" (chữ nên tối) hay "tối" (chữ trắng). */
class GlassOut(val px: IntArray, val w: Int, val h: Int, val light: Boolean)

/**
 * Lõi kính lỏng chạy bằng CPU, chuyển từ shader của liquid_glass (mô hình thấu kính lồi squircle):
 * khúc xạ theo pháp tuyến mép, tán sắc, kính mờ ở giữa, ánh sáng cạnh theo hướng sáng, viền Fresnel.
 * Chỉ tính ở độ phân giải thấp (chiều rộng thanh <= vài trăm đến ~1700 px) nên nhanh và nhẹ RAM
 * trên cả máy yếu lẫn máy mạnh; nét vẽ sắc (viền, chữ) do Stamp.kt vẽ vector ở độ phân giải gốc.
 * Đơn vị thiết kế "du" = chiều cao thanh / 128.
 */
object GlassCore {
    private const val T_DU = 38f          // bề dày dải mép khúc xạ
    private const val REFR = 2f           // độ mạnh khúc xạ
    private const val ETA = 1f / 1.5f     // 1 / chiết suất
    private const val HGT = 1.15f         // độ cao kính
    private const val RINV = .30f
    private const val RIM2 = .35f         // cường độ viền phía đối diện nguồn sáng
    private const val DISP = .45f         // tán sắc màu ở mép

    /** Hướng sáng từ trên-trái, toạ độ ảnh (y hướng xuống). */
    const val LX = -0.70710678f
    const val LY = -0.70710678f

    fun smooth(a: Float, b: Float, x: Float): Float {
        val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** Độ sáng cạnh theo pháp tuyến ngoài (nx, ny): sáng nhất phía nguồn sáng, mờ hơn ở phía đối diện. */
    fun edgeG(nx: Float, ny: Float): Float {
        val l = nx * LX + ny * LY
        val p = max(l, 0f); val n = max(-l, 0f)
        return .12f + .88f * (p * p * p + RIM2 * n * n * n)
    }

    fun fromArgb(px: IntArray, w: Int, h: Int): GlassBuf {
        val n = w * h
        val r = FloatArray(n); val g = FloatArray(n); val b = FloatArray(n)
        for (i in 0 until n) {
            val c = px[i]
            r[i] = ((c shr 16) and 255) / 255f; g[i] = ((c shr 8) and 255) / 255f; b[i] = (c and 255) / 255f
        }
        return GlassBuf(w, h, r, g, b)
    }

    /** Box blur tách ngang/dọc (viền lặp lại), chạy 3 lượt ~ Gaussian. */
    private fun boxBlur(a: FloatArray, w: Int, h: Int, r: Int, tmp: FloatArray) {
        val inv = 1f / (2 * r + 1)
        for (y in 0 until h) {
            val o = y * w
            var s = a[o] * (r + 1)
            for (k in 1..r) s += a[o + min(k, w - 1)]
            for (x in 0 until w) {
                tmp[o + x] = s * inv
                s += a[o + min(x + r + 1, w - 1)] - a[o + max(x - r, 0)]
            }
        }
        for (x in 0 until w) {
            var s = tmp[x] * (r + 1)
            for (k in 1..r) s += tmp[min(k, h - 1) * w + x]
            for (y in 0 until h) {
                a[y * w + x] = s * inv
                s += tmp[min(y + r + 1, h - 1) * w + x] - tmp[max(y - r, 0) * w + x]
            }
        }
    }

    private fun blurred(src: GlassBuf, r: Int): GlassBuf {
        val tmp = FloatArray(src.w * src.h)
        val out = Array(3) { c -> (if (c == 0) src.r else if (c == 1) src.g else src.b).copyOf() }
        for (c in 0 until 3) repeat(3) { boxBlur(out[c], src.w, src.h, r, tmp) }
        return GlassBuf(src.w, src.h, out[0], out[1], out[2])
    }

    /** Lấy mẫu song tuyến (viền kẹp), toạ độ pixel-center, ghi RGB vào o[0..2]. */
    private fun bil(b: GlassBuf, x: Float, y: Float, o: FloatArray) {
        val fx = x - .5f; val fy = y - .5f
        val x0 = floor(fx).toInt(); val y0 = floor(fy).toInt()
        val tx = fx - x0; val ty = fy - y0
        val xa = x0.coerceIn(0, b.w - 1); val xb = (x0 + 1).coerceIn(0, b.w - 1)
        val ya = y0.coerceIn(0, b.h - 1) * b.w; val yb = (y0 + 1).coerceIn(0, b.h - 1) * b.w
        val i00 = ya + xa; val i10 = ya + xb; val i01 = yb + xa; val i11 = yb + xb
        val w00 = (1f - tx) * (1f - ty); val w10 = tx * (1f - ty); val w01 = (1f - tx) * ty; val w11 = tx * ty
        o[0] = b.r[i00] * w00 + b.r[i10] * w10 + b.r[i01] * w01 + b.r[i11] * w11
        o[1] = b.g[i00] * w00 + b.g[i10] * w10 + b.g[i01] * w01 + b.g[i11] * w11
        o[2] = b.b[i00] * w00 + b.b[i10] * w10 + b.b[i01] * w01 + b.b[i11] * w11
    }

    /**
     * Dựng thân kính cỡ ww x hw (viên thuốc, bo tròn hoàn toàn).
     * buf: vùng ảnh nền đã thu nhỏ (rộng hơn thanh một chút để khúc xạ có gì mà lấy); (originX, originY): góc trên-trái
     * của thanh trong toạ độ buf. taps: 1 = không tán sắc (máy yếu), 3 = RGB lệch, 6 = phổ liên tục.
     */
    fun render(buf: GlassBuf, originX: Float, originY: Float, ww: Int, hw: Int, taps: Int, threads: Int): GlassOut {
        val u = hw / 128f
        val b1 = blurred(buf, max(1, (6f * u).roundToInt()))
        val b2 = blurred(buf, max(2, (17f * u).roundToInt()))
        // độ sáng nền sau thanh -> chọn kính sáng (chữ tối) hay kính tối (chữ trắng)
        var sum = 0f; var cnt = 0
        val sj = max(1, hw / 10); val si = max(1, ww / 40)
        var jj = sj / 2
        while (jj < hw) {
            var ii = si / 2
            while (ii < ww) {
                val x = (originX + ii + .5f).toInt().coerceIn(0, b2.w - 1); val y = (originY + jj + .5f).toInt().coerceIn(0, b2.h - 1)
                val k = y * b2.w + x
                sum += b2.r[k] * .299f + b2.g[k] * .587f + b2.b[k] * .114f; cnt++
                ii += si
            }
            jj += sj
        }
        val lm = if (cnt > 0) sum / cnt else .4f
        val light = lm > .60f
        val out = IntArray(ww * hw)
        val p = Painter(buf, b1, b2, originX, originY, ww, hw, taps, light, smooth(.40f, .75f, lm), out)
        val nt = threads.coerceIn(1, 8)
        if (nt == 1 || hw < 16) p.rows(0, hw) else {
            val ts = ArrayList<Thread>()
            for (k in 0 until nt) {
                val j0 = hw * k / nt; val j1 = hw * (k + 1) / nt
                val t = Thread { p.rows(j0, j1) }
                t.start(); ts.add(t)
            }
            for (t in ts) t.join()
        }
        return GlassOut(out, ww, hw, light)
    }

    private class Painter(
        val buf: GlassBuf, val b1: GlassBuf, val b2: GlassBuf, val originX: Float, val originY: Float,
        val ww: Int, val hw: Int, val taps: Int, val light: Boolean, val lumK: Float, val out: IntArray
    ) {
        fun rows(j0: Int, j1: Int) {
            val u = hw / 128f
            val tBand = T_DU * u
            val mx = 26f * u
            val hh = hw / 2f
            val lc = ww / 2f - hh
            val a = FloatArray(3); val c1 = FloatArray(3); val c2 = FloatArray(3); val tmp = FloatArray(3)
            for (j in j0 until j1) {
                val py = j + .5f - hh
                val vtop = (j + .5f) / hw
                val gloss = smooth(.55f, 0f, vtop) * .10f
                for (i in 0 until ww) {
                    val px = i + .5f - ww / 2f
                    val vx = px - px.coerceIn(-lc, lc)
                    val dist = sqrt(vx * vx + py * py)
                    val d = dist - hh
                    val nx: Float; val ny: Float
                    if (dist > 1e-3f) { nx = vx / dist; ny = py / dist } else { nx = 0f; ny = if (py < 0f) -1f else 1f }
                    val din = -d
                    val t = (din / tBand).coerceIn(0f, 1f)
                    var offX = 0f; var offY = 0f
                    if (t < 1f) {
                        // khúc xạ: độ dốc mặt kính theo hình lồi squircle, refract tia thẳng đứng
                        val uu = 1f - t; val u3 = uu * uu * uu; val u4 = u3 * uu
                        val q = max(1f - u4, 1e-3f); val hq = sqrt(sqrt(q))
                        val sl = min(u3 / (hq * hq * hq) * HGT, 3f)
                        var gx = nx * sl; var gy = ny * sl
                        val inv = 1f / sqrt(gx * gx + gy * gy + 1f)
                        gx *= inv; gy *= inv; val gz = inv
                        val ndi = -gz
                        val k = 1f - ETA * ETA * (1f - ndi * ndi)
                        val f = ETA * ndi + sqrt(max(k, 0f))
                        val rz = -ETA - f * gz
                        val sc = 1f / max(-rz, .25f) * (hq * HGT + 1f) * tBand * REFR
                        offX = -f * gx * sc - nx * RINV * tBand * u3 * REFR
                        offY = -f * gy * sc - ny * RINV * tBand * u3 * REFR
                        val lim = min(mx * REFR, .85f * tBand * (1f - t))
                        val len = sqrt(offX * offX + offY * offY) + 1e-4f
                        val sk = min(1f, lim / len)
                        offX *= sk; offY *= sk
                    }
                    val bend = if (t < 1f) min(1f, sqrt(offX * offX + offY * offY) / (tBand * .85f)) else 0f
                    val ds = DISP * bend
                    val bx = originX + i + .5f; val by = originY + j + .5f
                    // màu nét (qua khúc xạ + tán sắc)
                    if (taps <= 1 || bend < .004f) {
                        bil(buf, bx + offX, by + offY, a)
                    } else if (taps <= 3) {
                        bil(buf, bx + offX * (1f + ds), by + offY * (1f + ds), tmp); a[0] = tmp[0]
                        bil(buf, bx + offX, by + offY, tmp); a[1] = tmp[1]
                        bil(buf, bx + offX * (1f - ds), by + offY * (1f - ds), tmp); a[2] = tmp[2]
                    } else {
                        a[0] = 0f; a[1] = 0f; a[2] = 0f
                        for (s in 0 until 6) {
                            val tt = s / 5f
                            val wr = max(0f, 1f - 2f * tt); val wg = 1f - Math.abs(2f * tt - 1f); val wb = max(0f, 2f * tt - 1f)
                            val kk = 1f + ds * (1f - 2f * tt)
                            bil(buf, bx + offX * kk, by + offY * kk, tmp)
                            a[0] += wr * tmp[0]; a[1] += wg * tmp[1]; a[2] += wb * tmp[2]
                        }
                        a[0] /= 1.8f; a[1] /= 2.4f; a[2] /= 1.8f
                    }
                    bil(b1, bx + offX, by + offY, c1)
                    bil(b2, bx + offX, by + offY, c2)
                    val wt = smooth(.08f, .6f, t)
                    val w1 = .35f * wt; val w2 = .62f * wt
                    var cr = (a[0] + (c1[0] - a[0]) * w1); cr += (c2[0] - cr) * w2
                    var cg = (a[1] + (c1[1] - a[1]) * w1); cg += (c2[1] - cg) * w2
                    var cb = (a[2] + (c1[2] - a[2]) * w1); cb += (c2[2] - cb) * w2
                    // độ sáng / bão hoà, rồi cân kính cho chữ dễ đọc
                    val l0 = cr * .299f + cg * .587f + cb * .114f
                    cr = l0 + (cr - l0) * 1.45f; cg = l0 + (cg - l0) * 1.45f; cb = l0 + (cb - l0) * 1.45f
                    if (light) {
                        val m = .30f + .42f * smooth(.62f, .15f, l0)
                        cr = (cr + (1f - cr) * m) * .94f; cg = (cg + (1f - cg) * m) * .94f; cb = (cb + (1f - cb) * m) * .94f
                    } else {
                        val dk = 1f - .16f * smooth(.45f, .9f, l0)
                        val bl = .10f + .16f * smooth(.35f, .8f, l0)
                        cr = cr * dk * (1f - bl); cg = cg * dk * (1f - bl); cb = cb * dk * (1f - bl)
                        cr += (1f - cr) * .06f; cg += (1f - cg) * .06f; cb += (1f - cb) * .06f
                    }
                    val lit = nx * LX + ny * LY
                    val g = edgeG(nx, ny)
                    // bóng phía trong cạnh tối
                    val se = 1f - (din / (9f * u)).coerceIn(0f, 1f)
                    val sd = se * se * (3f - 2f * se) * max(-lit, 0f) * .20f * (1f - .5f * lumK)
                    cr *= 1f - sd; cg *= 1f - sd; cb *= 1f - sd
                    // vòng sáng trong + Fresnel + quầng sáng + bóng sáng phía trên
                    val ring = (1f - (din / (10f * u)).coerceIn(0f, 1f)).let { it * it } * .16f * (.4f + .6f * g)
                    val fr = (1f - t).let { it * it } * .16f * (1f - .5f * lumK)
                    cr += ring; cg += ring; cb += ring
                    cr += (1f - cr) * fr; cg += (1f - cg) * fr; cb += (1f - cb) * fr
                    val glow = kotlin.math.exp(-din / (18f * u)) * .05f * (1f - .6f * lumK) + gloss
                    // vệt sáng chéo nhẹ phía trái
                    val sx = (i + .5f) / ww
                    val z = ((sx - .22f) - (vtop - .5f) * .10f) / .045f
                    val streak = kotlin.math.exp(-z * z) * smooth(.9f, .1f, vtop) * .07f
                    val add = glow + streak
                    cr += add; cg += add; cb += add
                    // khử sọc màu (dither) nhẹ
                    val hs = (i * 73856093) xor (j * 19349663)
                    val dn = (((hs ushr 7) and 255) / 255f - .5f) / 255f
                    cr += dn; cg += dn; cb += dn
                    val ri = (cr.coerceIn(0f, 1f) * 255f + .5f).toInt()
                    val gi = (cg.coerceIn(0f, 1f) * 255f + .5f).toInt()
                    val bi = (cb.coerceIn(0f, 1f) * 255f + .5f).toInt()
                    out[j * ww + i] = (255 shl 24) or (ri shl 16) or (gi shl 8) or bi
                }
            }
        }
    }
}
