package com.crisp.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Blue = Color(0xFF0A84FF)
private val Ink = Color(0xFF111114)
private val Line = Color(0xFFE5E5EA)

/** Thông tin một phiên bản (đang dùng hoặc bản mới) để vẽ trang chi tiết. */
private class Info(
    val isNew: Boolean, val name: String, val code: Int, val date: String, val size: String,
    val changes: List<Change>, val rows: List<Pair<String, String>>, val skipped: List<Updater.Release>,
    val release: Updater.Release?
)

@Composable
private fun SCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth()
        .shadow(10.dp, RoundedCornerShape(28.dp), ambientColor = Color(0x1A1C1C28), spotColor = Color(0x261C1C28))
        .clip(RoundedCornerShape(28.dp)).background(Color.White)
        .border(1.dp, Color(0x0F000000), RoundedCornerShape(28.dp)).padding(18.dp), content = content)
}

@Composable
private fun SBtn(text: String, primary: Boolean, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(48.dp).clip(CircleShape).background(if (primary) Brush.verticalGradient(listOf(Color(0xFF3B9BFF), Blue)) else Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent)))
        .clickable(onClick = onClick), Alignment.Center) {
        Text(text, color = if (primary) Color.White else Blue, fontSize = 16.sp, fontWeight = if (primary) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
private fun Badge(text: String, bg: Color, fg: Color) {
    Text(text, color = fg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(CircleShape).background(bg).padding(horizontal = 8.dp, vertical = 3.dp))
}

@Composable
private fun TopBar(title: String, onBack: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp), Alignment.Center) {
        Box(Modifier.align(Alignment.CenterStart).size(44.dp).shadow(6.dp, CircleShape, ambientColor = Color(0x1A1C1C28), spotColor = Color(0x261C1C28))
            .clip(CircleShape).background(Color.White).clickable { onBack() }, Alignment.Center) {
            Text("‹", color = Ink, fontSize = 28.sp)
        }
        Text(title, color = Ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Bốn ô tóm tắt: Bảo mật, Hiệu năng, Hiệu suất, Sửa lỗi. Ô không có thay đổi hiện dấu gạch. */
@Composable
private fun Tiles(changes: List<Change>) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        listOf(Cat.SECURITY, Cat.PERF, Cat.EFFICIENCY, Cat.FIX).forEach { c ->
            val n = changes.count { it.cat == c }
            Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                .background(if (n > 0) c.color.copy(alpha = 0.13f) else Color(0xFFF2F2F7)).padding(vertical = 10.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (n > 0) "$n" else "—", color = if (n > 0) c.color else Dim, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Text(c.title, color = Ink, fontSize = 11.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Header(title: String) {
    Text(title, color = Dim, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 12.dp, top = 4.dp))
}

@Composable
private fun Bullets(items: List<Change>) {
    items.forEach {
        Row(Modifier.padding(vertical = 3.dp)) {
            Box(Modifier.padding(top = 7.dp, end = 10.dp).size(6.dp).clip(CircleShape).background(it.cat.color))
            Text(it.text, color = Ink, fontSize = 14.sp)
        }
    }
}

@Composable
private fun Grouped(changes: List<Change>) {
    Cat.values().forEach { c ->
        val items = changes.filter { it.cat == c }
        if (items.isNotEmpty()) {
            Text(c.title, color = c.color, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
            Bullets(items)
        }
    }
}

@Composable
private fun InfoRows(rows: List<Pair<String, String>>) {
    rows.forEachIndexed { i, (k, v) ->
        if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), Arrangement.SpaceBetween) {
            Text(k, color = Dim, fontSize = 14.sp, modifier = Modifier.weight(0.42f))
            Text(v, color = Ink, fontSize = 14.sp, modifier = Modifier.weight(0.58f), textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
    }
}

private fun androidOf(api: Int) = when (api) {
    28 -> "Android 9"; 29 -> "Android 10"; 30 -> "Android 11"; 31 -> "Android 12"; 32 -> "Android 12L"
    33 -> "Android 13"; 34 -> "Android 14"; 35 -> "Android 15"; else -> "API $api"
}

private fun mb(bytes: Long) = if (bytes > 0) "%.1f MB".format(bytes / 1048576f) else "—"

/** Trung tâm cập nhật: bản đang dùng, bản mới, bấm vào để xem chi tiết đầy đủ. */
@Composable
fun SettingsScreen(curName: String, curCode: Int, onUpdate: (Updater.Release?) -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { ctx.getSharedPreferences("crisp", 0) }
    var auto by remember { mutableStateOf(prefs.getBoolean("auto", true)) }
    var all by remember { mutableStateOf<List<Updater.Release>>(emptyList()) }
    var latest by remember { mutableStateOf<Updater.Release?>(null) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var pct by remember { mutableStateOf(0) }
    var detail by remember { mutableStateOf<Boolean?>(null) } // null: trang chính, false: bản đang dùng, true: bản mới
    var lastCheck by remember { mutableStateOf(prefs.getLong("lastCheck", 0L)) }

    fun load() {
        scope.launch {
            loading = true; failed = false
            val first = Updater.releases()
            // Danh sách trống: thử đọc version.json đi kèm bản phát hành mới nhất
            val r = if (first != null && first.isEmpty()) (Updater.latest()?.let { listOf(it) } ?: first) else first
            note = Updater.lastNote
            if (r == null) failed = true
            else {
                all = r; latest = r.firstOrNull()?.takeIf { it.code > curCode }; onUpdate(latest)
                lastCheck = System.currentTimeMillis(); prefs.edit().putLong("lastCheck", lastCheck).apply()
            }
            loading = false
        }
    }
    LaunchedEffect(Unit) { Updater.cleanup(ctx); load() }

    fun install(r: Updater.Release) {
        if (busy) return
        if (!Updater.canInstall(ctx)) {
            status = "Hãy bật \"Cho phép từ nguồn này\" cho Crisp, rồi quay lại bấm Cập nhật."
            Updater.openInstallSettings(ctx)
            return
        }
        scope.launch {
            busy = true; pct = 0; status = ""
            val err = Updater.download(ctx, r) { pct = it }
            status = err ?: "Đã tải xong. Bấm Cài đặt trong cửa sổ vừa mở."
            busy = false
        }
    }

    // Thông tin bản đang dùng, đọc từ chính máy
    val cur = remember(curCode) {
        val ai = ctx.applicationInfo
        val installed = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).lastUpdateTime } catch (e: Exception) { 0L }
        val fmt = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
        val notes = Updater.localInfo(ctx, curCode)?.second ?: ""
        val size = try { File(ai.sourceDir).length() } catch (e: Exception) { 0L }
        Info(false, curName, curCode, if (installed > 0) fmt.format(Date(installed)) else "", mb(size), Notes.parse(notes),
            listOf("Tên" to "Crisp", "Phiên bản" to curName, "Bản dựng" to "$curCode",
                "Đã cài ngày" to if (installed > 0) fmt.format(Date(installed)) else "—",
                "Dung lượng ứng dụng" to mb(size), "Gói" to ctx.packageName,
                "Yêu cầu" to "${androidOf(ai.minSdkVersion)} trở lên", "Tối ưu cho" to androidOf(ai.targetSdkVersion)),
            emptyList(), null)
    }
    val fresh = latest?.let { r ->
        Info(true, r.name, r.code, Notes.dmy(r.date), mb(r.size), Notes.parse(r.notes),
            listOf("Tên" to "Crisp", "Phiên bản" to r.name, "Bản dựng" to "${r.code}",
                "Ngày phát hành" to Notes.dmy(r.date).ifEmpty { "—" }, "Dung lượng tải" to mb(r.size),
                "Yêu cầu" to "${androidOf(ctx.applicationInfo.minSdkVersion)} trở lên",
                "Toàn vẹn (SHA-256)" to if (r.sha256.length == 64) r.sha256.take(10) + "…" + r.sha256.takeLast(6) else "Kiểm tra khi tải",
                "Nguồn" to "GitHub Releases (HTTPS)", "Chữ ký" to "Chỉ cài đè khi cùng chữ ký"),
            all.filter { it.code > curCode && it.code < r.code }, r)
    }

    BackHandler(enabled = detail != null) { detail = null }

    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFFE9EEFB), Color(0xFFF2F2F7), Color(0xFFF2F2F7)))).pointerInput(Unit) { detectTapGestures { } }
        .statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp)) {
        val d = detail
        val shown = if (d == true) fresh else if (d == false) cur else null
        TopBar(if (shown == null) "Cập nhật phần mềm" else if (shown.isNew) "Bản mới" else "Bản đang dùng") { if (shown == null) onClose() else detail = null }

        if (shown == null) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                // Bản đang dùng
                SCard(Modifier.clickable { detail = false }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(painterResource(R.mipmap.ic_launcher), null, Modifier.size(56.dp).clip(RoundedCornerShape(13.dp)))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Crisp $curName", color = Ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.width(8.dp))
                                Badge("ĐANG DÙNG", Color(0x2234C759), Color(0xFF248A3D))
                            }
                            Text("Bản dựng $curCode · ${cur.size}", color = Dim, fontSize = 13.sp)
                            if (cur.date.isNotEmpty()) Text("Cài ngày ${cur.date}", color = Dim, fontSize = 13.sp)
                        }
                        Text("›", color = Dim, fontSize = 24.sp)
                    }
                    if (cur.changes.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Tiles(cur.changes)
                    }
                }

                // Bản mới
                val r = latest
                if (r != null && fresh != null) {
                    SCard(Modifier.clickable { detail = true }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(painterResource(R.mipmap.ic_launcher), null, Modifier.size(56.dp).clip(RoundedCornerShape(13.dp)))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Crisp ${r.name}", color = Ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                                    Spacer(Modifier.width(8.dp))
                                    Badge("MỚI", Color(0x220A84FF), Blue)
                                }
                                Text("Bản dựng ${r.code} · ${fresh.size}", color = Dim, fontSize = 13.sp)
                                if (fresh.date.isNotEmpty()) Text("Phát hành ${fresh.date}", color = Dim, fontSize = 13.sp)
                            }
                            Text("›", color = Dim, fontSize = 24.sp)
                        }
                        Spacer(Modifier.height(12.dp))
                        Tiles(fresh.changes)
                        val hi = Notes.highlights(fresh.changes)
                        if (hi.isNotEmpty()) {
                            Text("Điểm nổi bật", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp, bottom = 2.dp))
                            Bullets(hi)
                        }
                        Text("Xem chi tiết ›", color = Blue, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
                        Box(Modifier.padding(vertical = 12.dp).fillMaxWidth().height(1.dp).background(Line))
                        if (busy) Text("Đang tải… $pct%", color = Blue, fontSize = 16.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
                        else { SBtn("Cập nhật bây giờ", true) { install(r) }; SBtn("Để sau", false) { onClose() } }
                        if (status.isNotEmpty()) Text(status, color = Dim, fontSize = 13.sp)
                    }
                } else {
                    SCard {
                        Box(Modifier.fillMaxWidth(), Alignment.Center) {
                            when {
                                loading -> CircularProgressIndicator(Modifier.size(22.dp), color = Blue, strokeWidth = 2.dp)
                                failed -> Text("Không kết nối được máy chủ cập nhật.", color = Ink, fontSize = 15.sp)
                                else -> Text("Bạn đang dùng bản mới nhất.", color = Ink, fontSize = 15.sp)
                            }
                        }
                        if (!loading && note.isNotEmpty()) Text(note, color = Color(0xFFFF9F0A), fontSize = 12.sp,
                            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp))
                        if (!loading) {
                            if (lastCheck > 0) Text("Kiểm tra lần cuối: " + SimpleDateFormat("HH:mm dd/MM/yyyy", Locale.getDefault()).format(Date(lastCheck)),
                                color = Dim, fontSize = 12.sp, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp))
                            Spacer(Modifier.height(6.dp))
                            SBtn("Kiểm tra lại", false) { load() }
                        }
                    }
                }

                Row(Modifier.fillMaxWidth().clip(CircleShape).background(Color.White)
                    .clickable { auto = !auto; prefs.edit().putBoolean("auto", auto).apply() }.padding(horizontal = 18.dp, vertical = 15.dp),
                    Arrangement.SpaceBetween) {
                    Text("Tự động kiểm tra", color = Ink, fontSize = 16.sp)
                    Text(if (auto) "Bật  ›" else "Tắt  ›", color = Dim, fontSize = 16.sp)
                }
                Text("Bản tải về qua HTTPS và được kiểm tra trước khi cài. Android chỉ cho cài đè khi bản mới cùng chữ ký với bản đang dùng.",
                    color = Dim, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp))
                Spacer(Modifier.height(16.dp))
            }
        } else {
            // Trang chi tiết đầy đủ
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                SCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(painterResource(R.mipmap.ic_launcher), null, Modifier.size(72.dp).clip(RoundedCornerShape(17.dp)))
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text("Crisp", color = Ink, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                            Text("Phiên bản ${shown.name}", color = Ink, fontSize = 15.sp)
                            Text("Bản dựng ${shown.code} · ${shown.size}", color = Dim, fontSize = 13.sp)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    if (shown.isNew) Badge("BẢN MỚI", Color(0x220A84FF), Blue) else Badge("ĐANG DÙNG", Color(0x2234C759), Color(0xFF248A3D))
                }
                Header("TÓM TẮT")
                SCard { Tiles(shown.changes) }
                if (shown.changes.isNotEmpty()) {
                    Header("ĐIỂM NỔI BẬT")
                    SCard { Bullets(Notes.highlights(shown.changes)) }
                    Header("CHI TIẾT THAY ĐỔI")
                    SCard { Grouped(shown.changes) }
                } else {
                    SCard { Text("Chưa có ghi chú cho bản này.", color = Dim, fontSize = 14.sp) }
                }
                if (shown.skipped.isNotEmpty()) {
                    Header("CÁC BẢN BẠN CHƯA CÀI (${shown.skipped.size})")
                    SCard {
                        shown.skipped.forEachIndexed { i, s ->
                            if (i > 0) Box(Modifier.padding(vertical = 8.dp).fillMaxWidth().height(1.dp).background(Line))
                            val ch = Notes.parse(s.notes)
                            Text("Crisp ${s.name}  ·  ${Notes.dmy(s.date)}", color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Bullets(ch)
                        }
                    }
                }
                Header("THÔNG TIN")
                SCard { InfoRows(shown.rows) }
                Spacer(Modifier.height(8.dp))
            }
            val r = shown.release
            if (shown.isNew && r != null) {
                Column(Modifier.padding(top = 8.dp, bottom = 8.dp)) {
                    if (busy) Text("Đang tải… $pct%", color = Blue, fontSize = 16.sp, modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 12.dp))
                    else SBtn("Cập nhật bây giờ", true) { install(r) }
                    if (status.isNotEmpty()) Text(status, color = Dim, fontSize = 13.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
                }
            }
        }
    }
}
