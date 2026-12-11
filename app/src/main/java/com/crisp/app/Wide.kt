package com.crisp.app

import android.content.Context
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min

/**
 * Hướng của camera sau trong không gian (không phụ thuộc máy cầm dọc hay ngang) và độ rung tay,
 * lấy từ cảm biến xoay. Dùng để biết khi nào người dùng đã xoay đủ góc và đang giữ yên.
 */
class WidePose(ctx: Context) : SensorEventListener {
    private val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    @Volatile var heading = 0f      // độ, tăng khi xoay sang phải
    @Volatile var rate = 999f       // độ/giây
    @Volatile var level = false     // camera đang hướng gần ngang
    @Volatile var alive = false
    private var px = 0f; private var py = 0f; private var pz = 0f; private var pt = 0L
    private val r = FloatArray(9)

    fun start(): Boolean {
        val s = sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) ?: sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) ?: return false
        alive = sm.registerListener(this, s, SensorManager.SENSOR_DELAY_GAME)
        return alive
    }
    fun stop() { try { sm.unregisterListener(this) } catch (e: Exception) { } }
    override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    override fun onSensorChanged(e: SensorEvent) {
        SensorManager.getRotationMatrixFromVector(r, e.values)
        val x = -r[2]; val y = -r[5]; val z = -r[8]          // hướng nhìn của camera sau trong hệ toạ độ thế giới
        heading = Math.toDegrees(atan2(x.toDouble(), y.toDouble())).toFloat()
        level = abs(z) < 0.55f
        if (pt != 0L) {
            val dot = (x * px + y * py + z * pz).coerceIn(-1f, 1f)
            val dt = (e.timestamp - pt) / 1e9f
            if (dt > 0f) rate = Math.toDegrees(acos(dot.toDouble())).toFloat() / dt
        }
        px = x; py = y; pz = z; pt = e.timestamp
    }

    fun delta(base: Float): Float { var d = heading - base; while (d > 180f) d -= 360f; while (d < -180f) d += 360f; return d }

    /** Chờ máy đứng yên. Trả true nếu yên trước khi hết giờ. */
    suspend fun waitSteady(ms: Long): Boolean {
        var t = 0L
        while (t < ms) { if (rate < 8f) return true; delay(60); t += 60 }
        return false
    }

    /** Chờ người dùng xoay đủ [deg] độ về phía [sign] (-1 trái, +1 phải) rồi giữ yên. */
    suspend fun waitTurn(base: Float, sign: Int, deg: Float, ms: Long, onProgress: (Int) -> Unit): Boolean {
        var t = 0L
        while (t < ms) {
            val got = delta(base) * sign
            onProgress(got.toInt().coerceAtLeast(0))
            if (got >= deg && rate < 10f) return true
            delay(60); t += 60
        }
        return false
    }
}

private fun gray(b: Bitmap, gw: Int, gh: Int): IntArray {
    val s = Bitmap.createScaledBitmap(b, gw, gh, true)
    val p = IntArray(gw * gh); s.getPixels(p, 0, gw, 0, 0, gw, gh)
    if (s !== b) s.recycle()
    for (i in p.indices) { val c = p[i]; p[i] = (77 * (c shr 16 and 255) + 150 * (c shr 8 and 255) + 29 * (c and 255)) shr 8 }
    return p
}

/** Tìm vị trí ảnh b nằm trong hệ toạ độ ảnh a (dịch dx, dy) làm sai khác điểm ảnh nhỏ nhất. Trả [dx, dy, điểm x100]. */
private fun align(a: IntArray, b: IntArray, gw: Int, gh: Int, dx0: Int, dx1: Int, dy0: Int, dy1: Int): IntArray {
    var bestAvg = Double.MAX_VALUE; var bx = (dx0 + dx1) / 2; var by = 0
    for (dx in dx0..dx1) for (dy in dy0..dy1) {
        if (gw - dx < gw / 8) continue
        var sum = 0L; var n = 0
        var y = max(0, -dy)
        val yEnd = min(gh, gh - dy)
        while (y < yEnd) {
            var x = 0
            val xEnd = gw - dx
            val ra = (y + dy) * gw + dx; val rb = y * gw
            while (x < xEnd) { sum += abs(a[ra + x] - b[rb + x]); n++; x += 2 }
            y += 2
        }
        if (n == 0) continue
        val avg = sum.toDouble() / n
        if (avg < bestAvg) { bestAvg = avg; bx = dx; by = dy }
    }
    return intArrayOf(bx, by, (bestAvg * 100).toInt())
}

/** Dịch của ảnh b so với ảnh a, tính ở độ phân giải đầy đủ của ảnh: tìm thô trên ảnh nhỏ rồi tinh chỉnh. */
private fun register(a: Bitmap, b: Bitmap): IntArray {
    val w = a.width; val h = a.height
    val g1 = 8; val w1 = w / g1; val h1 = h / g1
    val c = align(gray(a, w1, h1), gray(b, w1, h1), w1, h1, w1 / 5, w1 * 85 / 100, -h1 / 14, h1 / 14)
    val g2 = 2; val w2 = w / g2; val h2 = h / g2
    val k = g1 / g2
    val f = align(gray(a, w2, h2), gray(b, w2, h2), w2, h2, c[0] * k - 6, c[0] * k + 6, c[1] * k - 6, c[1] * k + 6)
    return intArrayOf(f[0] * g2, f[1] * g2)
}

private fun mean(b: Bitmap, x0: Int, x1: Int, y0: Int, y1: Int): FloatArray {
    var r = 0L; var g = 0L; var bl = 0L; var n = 0
    var y = max(0, y0)
    while (y < min(b.height, y1)) {
        var x = max(0, x0)
        while (x < min(b.width, x1)) { val c = b.getPixel(x, y); r += c shr 16 and 255; g += c shr 8 and 255; bl += c and 255; n++; x += 24 }
        y += 24
    }
    if (n == 0) return floatArrayOf(1f, 1f, 1f)
    return floatArrayOf(r.toFloat() / n + 1f, g.toFloat() / n + 1f, bl.toFloat() / n + 1f)
}

/**
 * Ghép 3 ảnh (trái, giữa, phải) thành một ảnh rộng: ước lượng dịch giữa các ảnh bằng so khớp điểm ảnh
 * (thô rồi tinh), cân lại độ sáng giữa các ảnh, trộn mép mềm. Ghép phẳng nên vật ở gần có thể hơi lệch.
 */
fun stitchWide(l: File, c: File, r: File): Bitmap {
    val first = decodeSmall(l, 2)
    val w = first.width; val h = first.height
    fun load(f: File): Bitmap { val b = decodeSmall(f, 2); return if (b.width == w && b.height == h) b else Bitmap.createScaledBitmap(b, w, h, true) }
    val fr = listOf(first, load(c), load(r))
    val lc = register(fr[0], fr[1]); val cr = register(fr[1], fr[2])
    val xs = intArrayOf(0, lc[0], lc[0] + cr[0])
    val ys = intArrayOf(0, lc[1], lc[1] + cr[1])
    val outW = xs[2] + w
    val top = ys.max(); val outH = ys.min() + h - top
    require(outW > w && outH > h / 2) { "ghép không hợp lệ" }
    // cân độ sáng theo vùng chồng nhau
    val gain = Array(3) { floatArrayOf(1f, 1f, 1f) }
    for (i in 1..2) {
        val ox = xs[i]; val pe = xs[i - 1] + w
        if (pe > ox) {
            val a = mean(fr[i - 1], ox - xs[i - 1], pe - xs[i - 1], 0, h)
            val b = mean(fr[i], 0, pe - ox, 0, h)
            for (k in 0..2) gain[i][k] = (a[k] * gain[i - 1][k] / b[k]).coerceIn(0.8f, 1.25f)
        }
    }
    val out = IntArray(outW * outH)
    val row = IntArray(w)
    for (i in 0..2) {
        val ow = if (i == 0) 0 else max(1, xs[i - 1] + w - xs[i])
        val fw = max(1, min(ow, w / 4))
        val f0 = ow / 2 - fw / 2
        val gr = gain[i][0]; val gg = gain[i][1]; val gb = gain[i][2]
        for (y in 0 until outH) {
            val fy = y + top - ys[i]
            if (fy < 0 || fy >= h) continue
            fr[i].getPixels(row, 0, w, 0, fy, w, 1)
            val base = y * outW + xs[i]
            for (x in 0 until w) {
                val p = row[x]
                val rr = min(255, ((p shr 16 and 255) * gr).toInt()); val g2 = min(255, ((p shr 8 and 255) * gg).toInt()); val bb = min(255, ((p and 255) * gb).toInt())
                val q = (255 shl 24) or (rr shl 16) or (g2 shl 8) or bb
                val e = out[base + x]
                out[base + x] = if (e == 0 || ow == 0) q else {
                    val t = ((x - f0).toFloat() / fw).coerceIn(0f, 1f)
                    val er = e shr 16 and 255; val eg = e shr 8 and 255; val eb = e and 255
                    (255 shl 24) or ((er + (rr - er) * t).toInt() shl 16) or ((eg + (g2 - eg) * t).toInt() shl 8) or (eb + (bb - eb) * t).toInt()
                }
            }
        }
        if (i > 0) fr[i - 1].recycle()
    }
    fr[2].recycle()
    val res = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
    res.setPixels(out, 0, outW, 0, 0, outW, outH)
    return res
}
