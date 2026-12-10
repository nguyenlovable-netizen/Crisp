package com.crisp.app

import android.app.DownloadManager
import android.content.*
import android.net.Uri
import android.os.Environment
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.URL

/**
 * Cập nhật "CIP". version.json do GitHub tự tạo mỗi lần build.
 * - Cùng package: cài đè, đổi được tên/icon/giao diện.
 * - Khác package: cài app mới, rồi hỏi gỡ app cũ.
 */
object Updater {
    // TODO: thay nguyenlovable-netizen bằng tên tài khoản GitHub của bạn (repo phải Public)
    const val VERSION_URL = "https://github.com/nguyenlovable-netizen/crisp/releases/latest/download/version.json"

    data class Info(val code: Int, val name: String, val apk: String, val notes: String, val pkg: String)

    suspend fun check(): Info? = withContext(Dispatchers.IO) {
        try {
            val c = URL(VERSION_URL).openConnection().apply { connectTimeout = 8000; readTimeout = 8000 }
            val j = JSONObject(c.getInputStream().bufferedReader().readText())
            Info(j.getInt("versionCode"), j.getString("versionName"), j.getString("apk"), j.optString("notes"), j.optString("package"))
        } catch (e: Exception) { null }
    }

    fun install(ctx: Context, info: Info) {
        if (info.pkg.isNotEmpty() && info.pkg != ctx.packageName)
            ctx.getSharedPreferences("cip", Context.MODE_PRIVATE).edit().putString("pending_new_pkg", info.pkg).apply()
        File(ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "crisp-update.apk").delete()
        val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val id = dm.enqueue(DownloadManager.Request(Uri.parse(info.apk))
            .setTitle("Cập nhật ${info.name}")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(ctx, Environment.DIRECTORY_DOWNLOADS, "crisp-update.apk"))
        val rc = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (i.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1) != id) return
                c.unregisterReceiver(this)
                val uri = dm.getUriForDownloadedFile(id) ?: return
                c.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        ContextCompat.registerReceiver(ctx, rc, IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE), ContextCompat.RECEIVER_EXPORTED)
    }

    /** Gọi khi app quay lại: nếu app mới (khác package) đã cài xong thì hỏi gỡ app cũ này. */
    fun checkPendingUninstall(ctx: Context) {
        val sp = ctx.getSharedPreferences("cip", Context.MODE_PRIVATE)
        val pkg = sp.getString("pending_new_pkg", null) ?: return
        val installed = try { ctx.packageManager.getPackageInfo(pkg, 0); true } catch (e: Exception) { false }
        if (!installed) return
        sp.edit().remove("pending_new_pkg").apply()
        ctx.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
