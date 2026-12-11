package com.crisp.app

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Một ống kính của iPhone: nhãn, độ phân giải, tiêu cự quy đổi 35mm, khẩu độ, hệ số zoom so với camera chính. */
class Lens(val label: String, val mp: Int, val eq: Int, val f: Double, val zoomX: Float)
class Phone(val name: String, val chip: String, val lenses: List<Lens>)

private fun uw(mp: Int, f: Double) = Lens("Ultra Wide", mp, 13, f, 0.5f)
private fun mainLens(f: Double, eq: Int = 24) = Lens("Main", 48, eq, f, 1f)
private fun tele(mp: Int, eq: Int, x: Float, f: Double = 2.8) = Lens("Telephoto ${x.toInt()}×", mp, eq, f, x)

/** Thông số camera công bố của từng đời iPhone (theo hiểu biết của mình, có thể sai lệch nhỏ). Thêm máy mới: thêm một dòng. */
val PHONES = listOf(
    Phone("iPhone 17 Pro Max", "A19 Pro", listOf(uw(48, 2.2), mainLens(1.78), tele(48, 100, 4f))),
    Phone("iPhone 17 Pro", "A19 Pro", listOf(uw(48, 2.2), mainLens(1.78), tele(48, 100, 4f))),
    Phone("iPhone Air", "A19 Pro", listOf(mainLens(1.6, 26))),
    Phone("iPhone 17", "A19", listOf(uw(48, 2.2), mainLens(1.6, 26))),
    Phone("iPhone 16 Pro Max", "A18 Pro", listOf(uw(48, 2.2), mainLens(1.78), tele(12, 120, 5f))),
    Phone("iPhone 16 Pro", "A18 Pro", listOf(uw(48, 2.2), mainLens(1.78), tele(12, 120, 5f))),
    Phone("iPhone 16", "A18", listOf(uw(12, 2.2), mainLens(1.6, 26))),
    Phone("iPhone 15 Pro Max", "A17 Pro", listOf(uw(12, 2.2), mainLens(1.78), tele(12, 120, 5f))),
    Phone("iPhone 15 Pro", "A17 Pro", listOf(uw(12, 2.2), mainLens(1.78), tele(12, 77, 3f))),
    Phone("iPhone 15", "A16 Bionic", listOf(uw(12, 2.4), mainLens(1.6, 26))),
    Phone("iPhone 14 Pro Max", "A16 Bionic", listOf(uw(12, 2.2), mainLens(1.78), tele(12, 77, 3f))),
    Phone("iPhone 13 Pro", "A15 Bionic", listOf(Lens("Ultra Wide", 12, 13, 1.8, 0.5f), Lens("Main", 12, 26, 1.5, 1f), tele(12, 77, 3f)))
)

/** Thông tin in lên thanh kính ở đáy ảnh. */
class StampInfo(val device: String, val time: String, val params: String, val extra: String)

/** Gom thông tin máy ảnh từ EXIF của ảnh gốc, tên máy, thời gian chụp, chế độ và bộ lọc. */
fun stampInfo(f: File, stamp: Long, front: Boolean, mode: String, look: String, phone: Phone? = null, zoom: Float = 1f): StampInfo {
    val mf = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
    val device = if (phone != null) phone.name else if (Build.MODEL.startsWith(Build.MANUFACTURER, ignoreCase = true)) Build.MODEL else "$mf ${Build.MODEL}"
    val time = SimpleDateFormat("dd/MM/yyyy  HH:mm", Locale.getDefault()).format(Date(stamp))
    val parts = ArrayList<String>()
    var mp = ""
    try {
        val e = ExifInterface(f.path)
        val iso = e.getAttributeInt(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, 0)
        if (iso > 0) parts.add("ISO $iso")
        val t = e.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, 0.0)
        if (t > 0) parts.add(if (t < 1.0) "1/${(1.0 / t).roundToInt()}s" else "${(t * 10).roundToInt() / 10.0}s")
        val fn = e.getAttributeDouble(ExifInterface.TAG_F_NUMBER, 0.0)
        if (fn > 0) parts.add("f/${(fn * 10).roundToInt() / 10.0}")
        val eq = e.getAttributeInt(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, 0)
        val fl = e.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0.0)
        if (eq > 0) parts.add("${eq}mm") else if (fl > 0) parts.add("${fl.roundToInt()}mm")
        val w = e.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0); val h = e.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0)
        if (w > 0 && h > 0) mp = "${(w.toLong() * h / 1_000_000L).coerceAtLeast(1)}MP"
    } catch (e: Exception) { }
    if (phone != null) {
        // Dữ liệu ống kính của iPhone đã chọn: chọn ống gần với mức zoom đang dùng nhất; ISO và tốc độ lấy từ ảnh thật
        val l = phone.lenses.filter { zoom >= it.zoomX - 0.05f }.maxByOrNull { it.zoomX } ?: phone.lenses.first()
        val eq = (l.eq * (zoom / l.zoomX)).roundToInt()
        val real = parts.filter { it.startsWith("ISO") || it.endsWith("s") }
        val p1 = (listOf("${eq}mm", "ƒ/${l.f}") + real.sortedBy { if (it.startsWith("ISO")) 1 else 0 }).joinToString("  ·  ")
        val zx = (zoom * 10).roundToInt() / 10f
        val p2 = listOf(if (front) "TrueDepth" else "${l.label} ${if (zx == zx.toInt().toFloat()) zx.toInt().toString() else zx.toString()}×", "${l.mp}MP", phone.chip).joinToString("  ·  ")
        return StampInfo(device, time, p1, p2)
    }
    val extra = listOf(if (front) "Camera trước" else "Camera sau", mode, if (look != "Tự nhiên" && look.isNotEmpty()) look else "", mp)
        .filter { it.isNotEmpty() }.joinToString("  ·  ")
    return StampInfo(device, time, parts.joinToString("  ·  "), extra)
}

private fun wh(a: Int) = Color.argb(a, 255, 255, 255)

/** Mức chất lượng kính, tự chọn theo sức máy: độ phân giải dựng kính, kiểu tán sắc màu và số luồng. */
enum class GlassTier(val cap: Int, val taps: Int, val threads: Int) {
    LITE(640, 1, 1),      // máy yếu: dựng nhỏ, không tán sắc, 1 luồng; nét viền/chữ vẫn vẽ vector ở độ phân giải gốc
    STD(1100, 3, 2),      // máy tầm trung: tán sắc RGB
    ULTRA(1700, 6, 4);    // máy mạnh: tán sắc phổ liên tục, dựng mịn nhất

    fun lower(): GlassTier? = when (this) { ULTRA -> STD; STD -> LITE; LITE -> null }
}

/** RAM tổng của máy (MB) đọc từ /proc/meminfo; 0 nếu không đọc được. */
private fun totalRamMb(): Long = try {
    java.io.File("/proc/meminfo").useLines { ls -> ls.firstOrNull { it.startsWith("MemTotal") } }
        ?.filter { it.isDigit() }?.toLongOrNull()?.div(1024L) ?: 0L
} catch (e: Throwable) { 0L }

/** Đoán sức máy từ RAM tổng, RAM tối đa cho app và số nhân CPU (không cần Context). */
fun glassTier(): GlassTier {
    val cores = Runtime.getRuntime().availableProcessors()
    val ram = totalRamMb().let { if (it > 0) it else Runtime.getRuntime().maxMemory() / (1024L * 1024L) * 6 }
    return when {
        ram < 3500 || cores <= 4 -> GlassTier.LITE
        ram >= 6000 && cores >= 8 -> GlassTier.ULTRA
        else -> GlassTier.STD
    }
}

/** Cắt vùng (x0,y0,x1,y1) của ảnh rồi thu nhỏ về tw x th bằng cách giảm nửa nhiều lần (không răng cưa, ít RAM). */
private fun grabBackdrop(src: Bitmap, x0: Int, y0: Int, x1: Int, y1: Int, tw: Int, th: Int): Bitmap {
    val p = Paint(Paint.FILTER_BITMAP_FLAG)
    var cur: Bitmap = src
    var rect = Rect(x0, y0, x1, y1)
    var owned = false
    while (true) {
        val sw = rect.width(); val sh = rect.height()
        val nw = max(tw, sw / 2); val nh = max(th, sh / 2)
        val dst = Bitmap.createBitmap(nw, nh, Bitmap.Config.ARGB_8888)
        Canvas(dst).drawBitmap(cur, rect, Rect(0, 0, nw, nh), p)
        if (owned) cur.recycle()
        cur = dst; owned = true; rect = Rect(0, 0, nw, nh)
        if (nw == tw && nh == th) return cur
    }
}

/** Vẽ vòng viền sáng mảnh quanh viên thuốc: độ sáng đổi theo hướng sáng (trên-trái sáng, dưới-phải mờ hơn). */
private fun rimRing(cv: Canvas, rect: RectF, inset: Float, width: Float, aMul: Float, aBase: Float, aGain: Float) {
    val rr = rect.height() / 2f - inset
    val cy = rect.centerY()
    val cl = rect.left + rect.height() / 2f; val cr = rect.right - rect.height() / 2f
    fun col(g: Float) = Color.argb((255f * aMul * (aBase + aGain * g).coerceIn(0f, 1f)).toInt(), 255, 255, 255)
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = width }
    p.color = col(GlassCore.edgeG(0f, -1f)); cv.drawLine(cl, cy - rr, cr, cy - rr, p)
    p.color = col(GlassCore.edgeG(0f, 1f)); cv.drawLine(cl, cy + rr, cr, cy + rr, p)
    val cols = IntArray(37) { k -> val a = k * 10.0 * PI / 180.0; col(GlassCore.edgeG(cos(a).toFloat(), sin(a).toFloat())) }
    p.color = Color.WHITE   // màu paint nhân với shader, phải để đục hoàn toàn
    p.shader = SweepGradient(cl, cy, cols, null)
    cv.drawArc(RectF(cl - rr, cy - rr, cl + rr, cy + rr), 90f, 180f, false, p)
    p.shader = SweepGradient(cr, cy, cols, null)
    cv.drawArc(RectF(cr - rr, cy - rr, cr + rr, cy + rr), 270f, 180f, false, p)
}

/**
 * Vẽ thanh liquid glass ở đáy ảnh (đúng cả ảnh ngang lẫn dọc, kích thước theo cạnh ngắn).
 * Bản 7.0: thấu kính khúc xạ thật (mép bẻ ánh sáng + tán sắc), giữa là kính mờ, viền sáng theo hướng sáng,
 * kính và chữ tự đổi sáng/tối theo nền ảnh để luôn đọc được. Tự chọn chất lượng theo máy, thiếu RAM thì hạ bậc.
 */
fun stampGlass(src: Bitmap, info: StampInfo): Bitmap {
    return try {
        val bmp = if (src.isMutable && src.config == Bitmap.Config.ARGB_8888) src else src.copy(Bitmap.Config.ARGB_8888, true)
        var next: GlassTier? = glassTier()
        while (true) {
            val t = next ?: break
            try { glassDraw(bmp, info, t); return bmp }
            catch (e: OutOfMemoryError) { next = t.lower() }
        }
        stampFlat(bmp, info)
    } catch (e: Throwable) { src }
}

/** Mọi phép tính nặng và cấp phát nằm trước; chỉ khi đã có đủ thân kính mới bắt đầu vẽ lên ảnh. */
private fun glassDraw(bmp: Bitmap, info: StampInfo, tier: GlassTier) {
    val w = bmp.width; val h = bmp.height
    val s = min(w, h) / 1000f
    val m = 30f * s; val bh = 128f * s
    val bw = min(w - 2 * m, 1560f * s)
    val left = (w - bw) / 2f
    val rect = RectF(left, h - m - bh, left + bw, h - m)
    val r = bh / 2f

    // 1) thân kính: dựng ở độ phân giải thấp theo tier
    val q = min(1f, tier.cap / bw)
    val ww = max(16, (bw * q).roundToInt()); val hw = max(8, (bh * q).roundToInt())
    val pad = 30f * s
    val x0 = max(0, (rect.left - pad).toInt()); val x1 = min(w, (rect.right + pad).toInt() + 1)
    val y0 = max(0, (rect.top - pad).toInt()); val y1 = min(h, (rect.bottom + pad).toInt() + 1)
    val tw = max(4, ((x1 - x0) * q).roundToInt()); val th = max(4, ((y1 - y0) * q).roundToInt())
    val small = grabBackdrop(bmp, x0, y0, x1, y1, tw, th)
    val px = IntArray(tw * th)
    small.getPixels(px, 0, tw, 0, 0, tw, th); small.recycle()
    val buf = GlassCore.fromArgb(px, tw, th)
    val originX = (rect.left - x0) * tw / (x1 - x0).toFloat()
    val originY = (rect.top - y0) * th / (y1 - y0).toFloat()
    val res = GlassCore.render(buf, originX, originY, ww, hw, tier.taps, tier.threads)
    val body = Bitmap.createBitmap(res.px, ww, hw, Bitmap.Config.ARGB_8888)
    val light = res.light

    val bodyShader = BitmapShader(body, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    bodyShader.setLocalMatrix(Matrix().apply { postScale(bw / ww, bh / hw); postTranslate(rect.left, rect.top) })
    val bp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    bp.shader = bodyShader

    // 2) bắt đầu vẽ lên ảnh
    val cv = Canvas(bmp)
    // bóng đổ hai lớp: sát (tiếp xúc) và rộng (môi trường)
    val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(60, 0, 0, 0) }
    sp.setShadowLayer(34f * s, 0f, 16f * s, Color.argb(120, 0, 0, 0)); cv.drawRoundRect(rect, r, r, sp)
    sp.setShadowLayer(8f * s, 0f, 3f * s, Color.argb(110, 0, 0, 0)); cv.drawRoundRect(rect, r, r, sp)
    // thân kính: ảnh nhỏ phóng lên bằng shader, mép bo tròn khử răng cưa
    cv.drawRoundRect(rect, r, r, bp)
    body.recycle()
    // viền: vạch phản chiếu sắc nét ở mép + một vạch mảnh bên trong
    rimRing(cv, rect, 1.3f * s, 2.6f * s, .95f, .25f, .95f)
    rimRing(cv, rect, 6.5f * s, 1.1f * s, 1f, .10f, .35f)

    // 3) biểu tượng ống kính kính-lỏng bên trái
    val d = bh * 0.60f
    val ic = rect.left + r * 0.95f; val cy = rect.centerY()
    val lp = Paint(Paint.ANTI_ALIAS_FLAG)
    lp.color = Color.argb(70, 0, 0, 0); lp.setShadowLayer(7f * s, 0f, 3f * s, Color.argb(110, 0, 0, 0)); cv.drawCircle(ic, cy, d / 2, lp)
    lp.clearShadowLayer()
    lp.shader = LinearGradient(ic - d / 2, cy - d / 2, ic + d / 2, cy + d / 2, wh(240), wh(80), Shader.TileMode.CLAMP)
    cv.drawCircle(ic, cy, d / 2, lp)
    lp.shader = RadialGradient(ic - d * 0.08f, cy - d * 0.1f, d * 0.43f, intArrayOf(Color.rgb(0x4F, 0x8D, 0xE8), Color.rgb(0x16, 0x34, 0x70), Color.rgb(0x06, 0x08, 0x10)), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
    cv.drawCircle(ic, cy, d * 0.43f, lp)
    // vòng mống nhẹ trong ống kính và phản chiếu màu ở góc dưới-phải
    lp.shader = null; lp.style = Paint.Style.STROKE; lp.strokeWidth = d * 0.025f
    lp.color = wh(46); cv.drawCircle(ic, cy, d * 0.30f, lp)
    lp.color = wh(30); cv.drawCircle(ic, cy, d * 0.21f, lp)
    lp.strokeWidth = d * 0.04f; lp.color = Color.argb(110, 120, 210, 255)
    cv.drawArc(RectF(ic - d * 0.34f, cy - d * 0.34f, ic + d * 0.34f, cy + d * 0.34f), 20f, 60f, false, lp)
    lp.style = Paint.Style.FILL; lp.color = wh(220); cv.drawCircle(ic - d * 0.14f, cy - d * 0.15f, d * 0.065f, lp)
    lp.color = wh(90); cv.drawCircle(ic + d * 0.14f, cy + d * 0.13f, d * 0.032f, lp)

    // 4) chữ: tối trên kính sáng, trắng trên kính tối; kèm bóng nhẹ để rõ trên mọi nền
    val ink = if (light) Color.rgb(14, 18, 26) else Color.WHITE
    val ink2 = if (light) Color.argb(196, 14, 18, 26) else wh(224)
    val shCol = if (light) Color.argb(110, 255, 255, 255) else Color.argb(150, 0, 0, 0)
    val bold = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif-medium", Typeface.BOLD); color = ink }
    val reg = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif", Typeface.NORMAL); color = ink2 }
    var k = 1f
    val gap = 44f * s
    val textL = ic + d / 2 + 24f * s
    val rightEdge = rect.right - r * 0.80f
    fun sizes() { bold.textSize = 42f * s * k; reg.textSize = 32f * s * k; for (p in listOf(bold, reg)) p.setShadowLayer(5f * s, 0f, 1.5f * s, shCol) }
    sizes()
    val lw0 = max(bold.measureText(info.device), reg.measureText(info.time))
    val rw0 = max(bold.measureText(info.params), reg.measureText(info.extra))
    val avail = rightEdge - textL
    if (lw0 + gap + rw0 > avail) { k = max(0.45f, (avail - gap) / (lw0 + rw0)); sizes() }
    val lw = max(bold.measureText(info.device), reg.measureText(info.time))
    val b1 = rect.top + bh * 0.46f; val b2 = rect.top + bh * 0.80f
    cv.drawText(info.device, textL, b1, bold)
    cv.drawText(info.time, textL, b2, reg)
    // đường chia mảnh giữa khối trái và khối phải
    if (info.params.isNotEmpty() || info.extra.isNotEmpty()) {
        val dv = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 1.4f * s; color = if (light) Color.argb(48, 0, 0, 0) else wh(64) }
        val xd = textL + lw + (rightEdge - textL - lw - max(bold.measureText(info.params), reg.measureText(info.extra))) / 2f
        if (xd > textL + lw && xd < rightEdge) cv.drawLine(xd, rect.top + bh * 0.26f, xd, rect.top + bh * 0.74f, dv)
    }
    bold.textAlign = Paint.Align.RIGHT; reg.textAlign = Paint.Align.RIGHT
    if (info.params.isNotEmpty()) cv.drawText(info.params, rightEdge, b1, bold)
    if (info.extra.isNotEmpty()) cv.drawText(info.extra, rightEdge, b2, reg)
}

/** Bản kính phẳng (v6.x) giữ lại làm đường lui khi máy quá thiếu RAM để dựng kính khúc xạ. */
private fun stampFlat(src: Bitmap, info: StampInfo): Bitmap {
    return try {
        val bmp = if (src.isMutable && src.config == Bitmap.Config.ARGB_8888) src else src.copy(Bitmap.Config.ARGB_8888, true)
        val w = bmp.width; val h = bmp.height
        val s = min(w, h) / 1000f
        val m = 30f * s; val bh = 128f * s
        val bw = min(w - 2 * m, 1560f * s)
        val left = (w - bw) / 2f
        val rect = RectF(left, h - m - bh, left + bw, h - m)
        val r = bh / 2f
        val cv = Canvas(bmp)
        val cap = Path().apply { addRoundRect(rect, r, r, Path.Direction.CW) }

        // bóng đổ mềm
        val sh = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(40, 0, 0, 0); setShadowLayer(22f * s, 0f, 7f * s, Color.argb(120, 0, 0, 0)) }
        cv.drawRoundRect(rect, r, r, sh)

        cv.save(); cv.clipPath(cap)
        // nền: chính ảnh phía sau, làm mờ bằng thu nhỏ rồi phóng lại, rực màu và sáng hơn
        val x0 = rect.left.toInt().coerceIn(0, w - 1); val y0 = rect.top.toInt().coerceIn(0, h - 1)
        val cw = (rect.width().toInt()).coerceIn(1, w - x0); val ch = (rect.height().toInt()).coerceIn(1, h - y0)
        val crop = Bitmap.createBitmap(bmp, x0, y0, cw, ch)
        val tiny = Bitmap.createScaledBitmap(crop, max(4, cw / 40), max(2, ch / 40), true)
        val soft = Bitmap.createScaledBitmap(tiny, cw, ch, true)
        val cm = ColorMatrix().apply { setSaturation(1.5f) }
        cm.postConcat(ColorMatrix(floatArrayOf(1.08f, 0f, 0f, 0f, 14f, 0f, 1.08f, 0f, 0f, 14f, 0f, 0f, 1.08f, 0f, 14f, 0f, 0f, 0f, 1f, 0f)))
        val bp = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(cm) }
        cv.drawBitmap(soft, x0.toFloat(), y0.toFloat(), bp)
        crop.recycle(); tiny.recycle(); soft.recycle()
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        fill.color = wh(34); cv.drawRect(rect, fill)
        // ánh sáng phủ: sáng ở trên, trong ở giữa, tối nhẹ ở đáy như kính có độ dày
        fill.shader = LinearGradient(0f, rect.top, 0f, rect.bottom, intArrayOf(wh(78), wh(10), Color.argb(0, 0, 0, 0), Color.argb(54, 0, 0, 0)),
            floatArrayOf(0f, 0.38f, 0.62f, 1f), Shader.TileMode.CLAMP)
        cv.drawRect(rect, fill)
        // đốm bắt sáng góc trên trái
        fill.shader = RadialGradient(rect.left + bh * 0.9f, rect.top + bh * 0.1f, bh * 1.6f, wh(70), wh(0), Shader.TileMode.CLAMP)
        cv.drawRect(rect, fill)
        cv.restore()

        // viền vát: ngoài sáng chéo + vạch mảnh bên trong
        val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 2.6f * s
            shader = LinearGradient(rect.left, rect.top, rect.right, rect.bottom, intArrayOf(wh(240), wh(60), wh(36), wh(190)), floatArrayOf(0f, 0.35f, 0.65f, 1f), Shader.TileMode.CLAMP)
        }
        val h1 = rim.strokeWidth / 2
        cv.drawRoundRect(RectF(rect.left + h1, rect.top + h1, rect.right - h1, rect.bottom - h1), r - h1, r - h1, rim)
        rim.strokeWidth = 1.2f * s; rim.alpha = 90
        val ins = 7f * s
        cv.drawRoundRect(RectF(rect.left + ins, rect.top + ins, rect.right - ins, rect.bottom - ins), r - ins, r - ins, rim)

        // biểu tượng ống kính kính-lỏng bên trái
        val d = bh * 0.60f
        val ic = rect.left + r * 0.95f; val cy = rect.centerY()
        val lens = Paint(Paint.ANTI_ALIAS_FLAG)
        lens.shader = LinearGradient(ic - d / 2, cy - d / 2, ic + d / 2, cy + d / 2, wh(235), wh(70), Shader.TileMode.CLAMP)
        cv.drawCircle(ic, cy, d / 2, lens)
        lens.shader = RadialGradient(ic - d * 0.08f, cy - d * 0.1f, d * 0.42f, intArrayOf(Color.rgb(0x4F, 0x8D, 0xE8), Color.rgb(0x16, 0x34, 0x70), Color.rgb(0x06, 0x08, 0x10)), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        cv.drawCircle(ic, cy, d * 0.42f, lens)
        lens.shader = null; lens.color = wh(215); cv.drawCircle(ic - d * 0.14f, cy - d * 0.15f, d * 0.065f, lens)
        lens.color = wh(90); cv.drawCircle(ic + d * 0.14f, cy + d * 0.13f, d * 0.032f, lens)

        // chữ: trắng có bóng tối nhẹ để rõ trên mọi nền
        val bold = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif-medium", Typeface.BOLD); color = Color.WHITE }
        val reg = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif", Typeface.NORMAL); color = wh(222) }
        var k = 1f
        val gap = 44f * s
        val textL = ic + d / 2 + 24f * s
        val rightEdge = rect.right - r * 0.80f
        fun sizes() { bold.textSize = 42f * s * k; reg.textSize = 32f * s * k; for (p in listOf(bold, reg)) p.setShadowLayer(5f * s, 0f, 1.5f * s, Color.argb(150, 0, 0, 0)) }
        sizes()
        fun need(): Float {
            val lw = max(bold.measureText(info.device), reg.measureText(info.time))
            val rw = max(bold.measureText(info.params), reg.measureText(info.extra))
            return lw + gap + rw
        }
        val avail = rightEdge - textL
        if (need() > avail) { k = max(0.5f, avail / need()); sizes() }
        val b1 = rect.top + bh * 0.46f; val b2 = rect.top + bh * 0.80f
        cv.drawText(info.device, textL, b1, bold)
        cv.drawText(info.time, textL, b2, reg)
        bold.textAlign = Paint.Align.RIGHT; reg.textAlign = Paint.Align.RIGHT
        if (info.params.isNotEmpty()) cv.drawText(info.params, rightEdge, b1, bold)
        if (info.extra.isNotEmpty()) cv.drawText(info.extra, rightEdge, b2, reg)
        bmp
    } catch (e: Throwable) { src }
}
