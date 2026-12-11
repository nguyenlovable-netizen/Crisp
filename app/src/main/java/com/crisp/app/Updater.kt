package com.crisp.app

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Cập nhật: đọc danh sách bản phát hành từ GitHub, tải APK qua HTTPS, kiểm tra SHA-256,
 * rồi mở trình cài đặt. Android chỉ cho cài đè khi APK cùng chữ ký với app đang dùng.
 */
object Updater {
    const val REPO = "nguyenlovable-netizen/crisp"
    private const val API = "https://api.github.com/repos/$REPO/releases?per_page=20"
    private const val VERSION_URL = "https://github.com/$REPO/releases/latest/download/version.json"

    data class Release(
        val tag: String, val code: Int, val name: String, val date: String, val notes: String,
        val apk: String, val size: Long, val sha256: String
    )

    /** Chỉ nhận địa chỉ HTTPS thuộc kho phát hành của Crisp trên GitHub. */
    private fun trusted(url: String): Boolean = url.startsWith("https://github.com/$REPO/", ignoreCase = true)

    /** Lý do gần nhất khiến một bản phát hành bị bỏ qua (để màn Cập nhật báo cho người dùng thay vì im lặng). */
    @Volatile var lastNote: String = ""

    private fun get(url: String): String {
        require(url.startsWith("https://")) { "Chỉ dùng HTTPS" }
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 8000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        c.setRequestProperty("User-Agent", "Crisp-Updater")
        try {
            // Giới hạn 2 MB để máy chủ lỗi/giả mạo không làm tràn bộ nhớ
            c.inputStream.use { s ->
                val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(8192); var total = 0
                while (true) {
                    val n = s.read(buf); if (n < 0) break
                    total += n; if (total > 2_000_000) throw java.io.IOException("Phản hồi quá lớn")
                    out.write(buf, 0, n)
                }
                return out.toString("UTF-8")
            }
        } finally { c.disconnect() }
    }

    /** Toàn bộ các bản đã phát hành, mới nhất trước. Null nếu không có mạng. */
    suspend fun releases(): List<Release>? = withContext(Dispatchers.IO) {
        try {
            lastNote = ""
            val arr = JSONArray(get(API))
            val out = ArrayList<Release>()
            for (i in 0 until arr.length()) {
                val j = arr.getJSONObject(i)
                if (j.optBoolean("draft") || j.optBoolean("prerelease")) continue
                val tag = j.getString("tag_name")
                val code = tag.trim().removePrefix("v").toIntOrNull() ?: continue
                val assets = j.optJSONArray("assets") ?: continue
                var apk: JSONObject? = null
                for (k in 0 until assets.length()) {
                    val a = assets.getJSONObject(k)
                    if (a.optString("name") == "Crisp.apk") apk = a
                }
                if (apk == null) { lastNote = "Bản $tag không có file Crisp.apk"; continue }
                val a = apk
                if (!trusted(a.optString("browser_download_url"))) {
                    lastNote = "Bản $tag bị bỏ qua vì địa chỉ tải lạ: " + a.optString("browser_download_url").take(70); continue
                }
                val name = j.optString("name").removePrefix("Crisp").trim().ifEmpty { tag }
                out.add(Release(tag, code, name, j.optString("published_at").take(10), j.optString("body").trim(),
                    a.getString("browser_download_url"), a.optLong("size"), a.optString("digest").removePrefix("sha256:")))
            }
            out.sortedByDescending { it.code }
        } catch (e: Exception) { null }
    }

    /** Bản mới nhất. Nếu GitHub API lỗi thì đọc version.json. */
    suspend fun latest(): Release? {
        val r = releases()?.firstOrNull()
        val fromJson = if (r != null && r.sha256.length == 64) null else withContext(Dispatchers.IO) {
            try {
                val j = JSONObject(get(VERSION_URL))
                if (!trusted(j.getString("apk"))) return@withContext null
                Release("v${j.getInt("versionCode")}", j.getInt("versionCode"), j.getString("versionName"), "",
                    j.optString("notes"), j.getString("apk"), 0L, j.optString("sha256"))
            } catch (e: Exception) { null }
        }
        if (r == null) return fromJson
        return if (fromJson != null && fromJson.code == r.code) r.copy(sha256 = fromJson.sha256) else r
    }

    /** Ghi chú đóng gói sẵn trong app (assets/CHANGELOG.md): trả (tên bản, nội dung) theo mã build. */
    fun localInfo(ctx: Context, code: Int): Pair<String, String>? = try {
        val t = ctx.assets.open("CHANGELOG.md").bufferedReader().readText()
        var on = false; var name = ""; val sb = StringBuilder(); var found = false
        for (l in t.lines()) {
            if (l.startsWith("## ")) {
                if (found) break
                on = l.trim().endsWith("#$code")
                if (on) { found = true; name = l.removePrefix("## ").trim().substringBefore(' ') }
                continue
            }
            if (on) sb.appendLine(l)
        }
        if (found) name to sb.toString().trim() else null
    } catch (e: Exception) { null }

    fun canInstall(ctx: Context): Boolean = ctx.packageManager.canRequestPackageInstalls()

    fun openInstallSettings(ctx: Context) {
        ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun apkFile(ctx: Context) = File(File(ctx.cacheDir, "update").apply { mkdirs() }, "crisp-update.apk")

    /** Xoá file cập nhật đã tải từ lần trước (không để APK nằm lại máy). */
    fun cleanup(ctx: Context) { try { apkFile(ctx).delete() } catch (e: Exception) { } }

    /** Mã SHA-256 mong đợi: lấy từ bản phát hành, nếu thiếu thì đọc file Crisp.apk.sha256 đi kèm. */
    private suspend fun expectedHash(r: Release): String? {
        if (r.sha256.length == 64) return r.sha256
        return withContext(Dispatchers.IO) {
            try {
                val t = get("https://github.com/$REPO/releases/download/${r.tag}/Crisp.apk.sha256").trim().substringBefore(' ')
                t.takeIf { it.length == 64 && it.all { c -> c.isDigit() || c.lowercaseChar() in 'a'..'f' } }
            } catch (e: Exception) { null }
        }
    }

    /** APK tải về phải đúng gói Crisp, mới hơn bản đang dùng và cùng chữ ký; sai một điều là không mở trình cài. */
    private fun verifyApk(ctx: Context, f: File): String? {
        val pm = ctx.packageManager
        val fl = PackageManager.GET_SIGNING_CERTIFICATES
        val apk = pm.getPackageArchiveInfo(f.path, fl) ?: return "File tải về không phải APK hợp lệ"
        if (apk.packageName != ctx.packageName) return "File tải về không phải ứng dụng Crisp"
        val me = pm.getPackageInfo(ctx.packageName, fl)
        if (apk.longVersionCode <= me.longVersionCode) return "Bản tải về không mới hơn bản đang dùng"
        // Một số máy (ColorOS...) không trả chữ ký của file APK chưa cài: khi đó để chính Android kiểm tra lúc cài (nó luôn từ chối nếu khác chữ ký).
        fun certs(si: android.content.pm.SigningInfo?): Set<String> =
            ((if (si == null) null else if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory)
                ?.map { it.toCharsString() } ?: emptyList()).toSet()
        val a = certs(apk.signingInfo)
        val b = certs(me.signingInfo)
        if (a.isNotEmpty() && b.isNotEmpty() && a.intersect(b).isEmpty()) return "Chữ ký của file tải về không khớp với bản đang dùng"
        return null
    }

    /** Tải APK bằng kết nối riêng (không phụ thuộc DownloadManager của máy, hay bị kẹt ở 0%), kiểm tra SHA-256, gói, phiên bản và chữ ký, rồi mới mở trình cài đặt. Trả về thông báo lỗi, hoặc null nếu ổn. */
    suspend fun download(ctx: Context, r: Release, onPct: (Int) -> Unit): String? {
        if (!trusted(r.apk)) return "Địa chỉ tải không đáng tin, đã huỷ"
        val want = expectedHash(r) ?: return "Bản này thiếu mã SHA-256 để kiểm tra, đã huỷ để an toàn"
        cleanup(ctx)
        val f = apkFile(ctx)
        val sum = withContext(Dispatchers.IO) {
            try {
                val c = URL(r.apk).openConnection() as HttpURLConnection
                c.instanceFollowRedirects = true
                c.connectTimeout = 15000; c.readTimeout = 20000
                c.setRequestProperty("User-Agent", "Crisp-Updater")
                try {
                    if (c.responseCode != 200) return@withContext "ERR:Máy chủ trả về mã ${c.responseCode}"
                    val total = if (c.contentLengthLong > 0) c.contentLengthLong else r.size
                    val md = MessageDigest.getInstance("SHA-256")
                    var done = 0L; var last = -1
                    c.inputStream.use { ins -> f.outputStream().use { out ->
                        val buf = ByteArray(65536)
                        while (true) {
                            val n = ins.read(buf); if (n < 0) break
                            out.write(buf, 0, n); md.update(buf, 0, n); done += n
                            if (total > 0) { val p = (done * 100 / total).toInt().coerceIn(0, 100); if (p != last) { last = p; onPct(p) } }
                        }
                    } }
                    md.digest().joinToString("") { "%02x".format(it) }
                } finally { c.disconnect() }
            } catch (e: Exception) { "ERR:Tải thất bại (${e.javaClass.simpleName}), kiểm tra mạng rồi thử lại" }
        }
        if (sum.startsWith("ERR:")) { cleanup(ctx); return sum.removePrefix("ERR:") }
        if (!sum.equals(want, ignoreCase = true)) { cleanup(ctx); return "File tải về không khớp mã SHA-256, đã huỷ để an toàn" }
        val bad = withContext(Dispatchers.IO) { verifyApk(ctx, f) }
        if (bad != null) { cleanup(ctx); return bad }
        val uri = androidx.core.content.FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        return null
    }
}
