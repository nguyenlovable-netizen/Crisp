package com.crisp.app

import android.graphics.Bitmap
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import java.util.concurrent.TimeUnit

/** AI chân dung (ML Kit): tách người, giữ người nét, xóa phông dịu. Lỗi hoặc không thấy người thì trả ảnh cũ. */
fun portrait(src: Bitmap): Bitmap = try {
    val w = src.width; val h = src.height
    val k = 512f / maxOf(w, h)
    val small = Bitmap.createScaledBitmap(src, (w * k).toInt(), (h * k).toInt(), true)
    val seg = Segmentation.getClient(SelfieSegmenterOptions.Builder()
        .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE).build())
    val mask = try {
        Tasks.await(seg.process(InputImage.fromBitmap(small, 0)), 10, TimeUnit.SECONDS)
    } finally { seg.close() }
    val mw = mask.width; val mh = mask.height
    val buf = mask.buffer; buf.rewind()
    val m = FloatArray(mw * mh) { buf.float }
    if (m.count { it > 0.7f } < m.size / 25) src   // người chiếm dưới 4% khung hình
    else {
        val tiny = Bitmap.createScaledBitmap(small, maxOf(1, small.width / 5), maxOf(1, small.height / 5), true)
        val blur = Bitmap.createScaledBitmap(tiny, w, h, true)
        val px = IntArray(w * h); src.getPixels(px, 0, w, 0, 0, w, h)
        parallel(h) { r0, r1 ->
        val row = IntArray(w)
        for (y in r0 until r1) {
            blur.getPixels(row, 0, w, 0, y, w, 1)
            val fy = y * (mh - 1f) / (h - 1); val y0 = fy.toInt(); val y1 = minOf(y0 + 1, mh - 1); val dy = fy - y0
            for (x in 0 until w) {
                val fx = x * (mw - 1f) / (w - 1); val x0 = fx.toInt(); val x1 = minOf(x0 + 1, mw - 1); val dx = fx - x0
                val v = (m[y0 * mw + x0] * (1 - dx) + m[y0 * mw + x1] * dx) * (1 - dy) +
                    (m[y1 * mw + x0] * (1 - dx) + m[y1 * mw + x1] * dx) * dy
                val a = (((v - 0.2f) / 0.6f).coerceIn(0f, 1f) * 256).toInt()   // 256 = người
                if (a == 256) continue
                val p = px[y * w + x]; val q = row[x]
                val r = (((p shr 16) and 255) * a + ((q shr 16) and 255) * (256 - a)) shr 8
                val g = (((p shr 8) and 255) * a + ((q shr 8) and 255) * (256 - a)) shr 8
                val b = ((p and 255) * a + (q and 255) * (256 - a)) shr 8
                px[y * w + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        }
        Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }
} catch (e: Throwable) { src }
