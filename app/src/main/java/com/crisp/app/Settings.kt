package com.crisp.app

import androidx.compose.ui.res.painterResource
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

private val Blue = Color(0xFF0A84FF)
private val Ink = Color(0xFF111114)

@Composable
private fun SCard(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Color.White).padding(16.dp), content = content)
}

@Composable
private fun SBtn(text: String, primary: Boolean, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(48.dp).clip(CircleShape).background(if (primary) Blue else Color.Transparent)
        .clickable(onClick = onClick), Alignment.Center) {
        Text(text, color = if (primary) Color.White else Blue, fontSize = 16.sp, fontWeight = if (primary) FontWeight.SemiBold else FontWeight.Normal)
    }
}

/** Cập nhật phần mềm: chỉ hiện bản mới nhất. */
@Composable
fun SettingsScreen(curName: String, curCode: Int, onUpdate: (Updater.Release?) -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { ctx.getSharedPreferences("crisp", 0) }
    var auto by remember { mutableStateOf(prefs.getBoolean("auto", true)) }
    var latest by remember { mutableStateOf<Updater.Release?>(null) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var pct by remember { mutableStateOf(0) }

    fun load() {
        scope.launch {
            loading = true; failed = false
            val r = Updater.releases()
            if (r == null) failed = true
            else { latest = r.firstOrNull()?.takeIf { it.code > curCode }; onUpdate(latest) }
            loading = false
        }
    }
    LaunchedEffect(Unit) { load() }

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

    Column(Modifier.fillMaxSize().background(Color(0xFFF2F2F7)).pointerInput(Unit) { detectTapGestures { } }
        .statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.fillMaxWidth().padding(top = 10.dp), Alignment.Center) {
            Box(Modifier.align(Alignment.CenterStart).size(44.dp).clip(CircleShape).background(Color.White).clickable { onClose() }, Alignment.Center) {
                Text("‹", color = Ink, fontSize = 28.sp)
            }
            Text("Cập nhật phần mềm", color = Ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
        Row(Modifier.fillMaxWidth().clip(CircleShape).background(Color.White)
            .clickable { auto = !auto; prefs.edit().putBoolean("auto", auto).apply() }.padding(horizontal = 18.dp, vertical = 15.dp),
            Arrangement.SpaceBetween) {
            Text("Tự động kiểm tra", color = Ink, fontSize = 16.sp)
            Text(if (auto) "Bật  ›" else "Tắt  ›", color = Dim, fontSize = 16.sp)
        }
        SCard {
            val r = latest
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.mipmap.ic_launcher), null, Modifier.size(56.dp).clip(RoundedCornerShape(13.dp)))
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Crisp ${r?.name ?: curName}", color = Ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text(if (r != null && r.size > 0) "%.1f MB".format(r.size / 1048576f) else "Bản đang dùng", color = Dim, fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(12.dp))
            val notes = r?.notes?.lines()?.map { it.trim().removePrefix("-").trim() }?.filter { it.isNotEmpty() && !it.startsWith("#") }
            Text(when {
                loading -> "Đang kiểm tra bản cập nhật…"
                failed -> "Không kết nối được máy chủ cập nhật."
                r == null -> "Bạn đang dùng bản mới nhất."
                else -> notes?.joinToString("\n") ?: ""
            }, color = Ink, fontSize = 15.sp)
            Box(Modifier.padding(vertical = 14.dp).fillMaxWidth().height(1.dp).background(Color(0xFFE5E5EA)))
            when {
                busy -> Text("Đang tải… $pct%", color = Blue, fontSize = 16.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
                loading -> CircularProgressIndicator(Modifier.size(22.dp).align(Alignment.CenterHorizontally), color = Blue, strokeWidth = 2.dp)
                r != null -> { SBtn("Cập nhật bây giờ", true) { install(r) }; SBtn("Để sau", false) { onClose() } }
                else -> SBtn("Kiểm tra lại", false) { load() }
            }
            if (status.isNotEmpty()) Text(status, color = Dim, fontSize = 13.sp)
        }
        Text("Bản tải về qua HTTPS và được kiểm tra trước khi cài.", color = Dim, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 14.dp))
    }
}
