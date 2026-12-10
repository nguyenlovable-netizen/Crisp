package com.crisp.app

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@Composable
private fun SCard(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().glass(24.dp, Color(0x14000000)).padding(16.dp), content = content)
}

@Composable
private fun SBtn(text: String, primary: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(46.dp).then(if (primary) Modifier.clip(CircleShape).background(Gold) else Modifier.glass().clip(CircleShape))
        .clickable(enabled = enabled, onClick = onClick), Alignment.Center) {
        Text(text, color = if (primary) Color.Black else Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SChip(t: String, c: Color) {
    Text(t, color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(c).padding(horizontal = 7.dp, vertical = 2.dp))
}

@Composable
private fun SNotes(text: String) {
    val lines = text.lines().map { it.trim().removePrefix("-").removePrefix("*").trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") }
    if (lines.isEmpty()) Text("Chưa có ghi chú cho bản này.", color = Dim, fontSize = 13.sp)
    lines.forEach { line ->
        val i = line.indexOf(':')
        Text(buildAnnotatedString {
            if (i in 1..14) {
                withStyle(SpanStyle(color = Gold, fontWeight = FontWeight.SemiBold)) { append(line.substring(0, i + 1)) }
                append(line.substring(i + 1))
            } else append(line)
        }, color = Ice, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun Progress(pct: Int) {
    Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x33FFFFFF))) {
        Box(Modifier.fillMaxWidth(pct.coerceIn(0, 100) / 100f).fillMaxHeight().background(Gold))
    }
}

/** Cài đặt: phiên bản đang dùng, kiểm tra cập nhật bất cứ lúc nào, lịch sử từng phiên bản, bảo mật. */
@Composable
fun SettingsScreen(curName: String, curCode: Int, onUpdate: (Updater.Release?) -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var releases by remember { mutableStateOf<List<Updater.Release>?>(null) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var busyTag by remember { mutableStateOf<String?>(null) }
    var pct by remember { mutableStateOf(0) }

    fun load() {
        scope.launch {
            loading = true; failed = false
            val r = Updater.releases()
            if (r == null) failed = true
            else { releases = r; onUpdate(r.firstOrNull()?.takeIf { it.code > curCode }) }
            loading = false
        }
    }
    LaunchedEffect(Unit) { load() }

    fun install(r: Updater.Release) {
        if (busyTag != null) return
        if (!Updater.canInstall(ctx)) {
            status = "Hãy bật \"Cho phép từ nguồn này\" cho Crisp, rồi quay lại bấm Cập nhật."
            Updater.openInstallSettings(ctx)
            return
        }
        scope.launch {
            busyTag = r.tag; pct = 0; status = "Đang tải ${r.name}…"
            val err = Updater.download(ctx, r) { pct = it }
            status = err ?: "Đã tải xong. Bấm Cài đặt trong cửa sổ vừa mở."
            busyTag = null
        }
    }

    val latest = releases?.firstOrNull()
    val hasNew = latest != null && latest.code > curCode

    Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.linearGradient(
        listOf(Color(0xFF1B2140), Color(0xFF07080D), Color(0xFF241A2E)))).pointerInput(Unit) { detectTapGestures { } }) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).glass().clip(CircleShape).clickable { onClose() }, Alignment.Center) {
                    Text("‹", color = Color.White, fontSize = 26.sp)
                }
                Spacer(Modifier.width(14.dp))
                Text("Cài đặt", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {

                SCard {
                    Text("Phiên bản đang dùng", color = Dim, fontSize = 13.sp)
                    Text("Crisp $curName", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 2.dp))
                    Text("Build $curCode", color = Dim, fontSize = 13.sp)
                    Spacer(Modifier.height(14.dp))
                    when {
                        loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(18.dp), color = Gold, strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp)); Text("Đang kiểm tra…", color = Ice, fontSize = 14.sp)
                        }
                        failed -> {
                            Text("Không kết nối được máy chủ cập nhật.", color = Ice, fontSize = 14.sp)
                            Spacer(Modifier.height(10.dp)); SBtn("Thử lại", false) { load() }
                        }
                        hasNew -> {
                            Text("Có bản mới: ${latest!!.name}", color = Gold, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(10.dp))
                            if (busyTag == latest.tag) Progress(pct)
                            else SBtn("Cập nhật lên ${latest.name}", true) { install(latest) }
                        }
                        else -> {
                            Text("Bạn đang dùng bản mới nhất.", color = Ice, fontSize = 14.sp)
                            Spacer(Modifier.height(10.dp)); SBtn("Kiểm tra cập nhật", false) { load() }
                        }
                    }
                    if (status.isNotEmpty()) Text(status, color = Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
                }

                Text("LỊCH SỬ PHIÊN BẢN", color = Dim, fontSize = 12.sp, letterSpacing = 1.sp, modifier = Modifier.padding(start = 4.dp, top = 6.dp))
                releases?.forEach { r ->
                    val li = Updater.localInfo(ctx, r.code)
                    val title = if (li != null && r.name.firstOrNull() == 'v') li.first else r.name
                    val notes = r.notes.ifBlank { li?.second ?: "" }
                    SCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Crisp $title", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.width(8.dp))
                            if (r.code == curCode) SChip("ĐANG DÙNG", Color(0xFF32D74B))
                            else if (r.code > curCode && r.code == latest?.code) SChip("MỚI", Gold)
                        }
                        Text(listOf(r.date, if (r.size > 0) "%.1f MB".format(r.size / 1048576f) else "", if (r.sha256.length == 64) "SHA-256 ✓" else "")
                            .filter { it.isNotEmpty() }.joinToString("  ·  "), color = Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp, bottom = 6.dp))
                        SNotes(notes)
                        if (r.code > curCode) {
                            Spacer(Modifier.height(12.dp))
                            if (busyTag == r.tag) Progress(pct) else SBtn("Cập nhật lên ${r.name}", r.code == latest?.code) { install(r) }
                        } else if (r.code < curCode) {
                            Spacer(Modifier.height(12.dp))
                            SBtn("Tải APK bản này (phải gỡ app hiện tại trước)", false) {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(r.apk)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        }
                    }
                }

                Text("BẢO MẬT", color = Dim, fontSize = 12.sp, letterSpacing = 1.sp, modifier = Modifier.padding(start = 4.dp, top = 6.dp))
                SCard {
                    SNotes("""
                        Tải về: Mọi bản cập nhật tải qua HTTPS từ GitHub chính chủ.
                        Toàn vẹn: App kiểm tra mã SHA-256 của file trước khi cài, sai là huỷ.
                        Chữ ký: Android chỉ cho cài đè khi APK cùng chữ ký với app đang dùng.
                        Quyền: App chỉ xin quyền camera, mạng và cài ứng dụng. Ảnh nằm trên máy, không tải lên đâu cả.
                    """.trimIndent())
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
