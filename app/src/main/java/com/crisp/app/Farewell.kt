package com.crisp.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.MediaActionSound
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/*
 * Bản cuối của Crisp: không mở camera, chỉ còn lời chia tay.
 * Muốn sửa lời thì sửa LETTER bên dưới. Chỗ nào bọc trong **...** sẽ được in đậm, sáng hơn.
 * {updates} sẽ tự thay bằng số bản cập nhật đọc từ CHANGELOG.md.
 */
private const val SIGN = "Nghung"
private val LETTER = listOf(
    "Chào bạn,",
    "Mình viết mấy dòng này để báo là **mình dừng làm Crisp**. Từ bản này app sẽ không mở camera nữa, và **sau bản này sẽ không còn bản cập nhật nào**.",
    "Mình muốn dừng cho đàng hoàng, nói với bạn một câu, chứ không để app cứ thế im lặng rồi một ngày tự hỏng trên máy bạn.",
    "Crisp đã đi qua {updates} bản. Có bản thêm chụp đêm, có bản chỉ để sửa đúng cái lỗi cập nhật kẹt ở 0%. Cái dấu kính lỏng ở đáy ảnh thì mình làm đi làm lại mấy lần, tới giờ vẫn thấy chưa ưng hẳn.",
    "Cảm ơn bạn đã cài nó, đã chịu khó đợi mỗi lần cập nhật, đã chụp bằng nó. **Biết có người thật sự dùng app mình làm là điều mình vui nhất.**",
    "**Ảnh của bạn vẫn còn nguyên** trong thư mục Pictures/Crisp. Gỡ app đi cũng không mất tấm nào.",
    "Cảm ơn bạn nhiều."
)

private val Warm = Color(0xFFFFE7A3)
private val Amber = Color(0xFF8A5A00)
private val Paper = Color(0xFF141416)

private data class Ver(val name: String, val text: String)

/** Đọc CHANGELOG.md: mỗi bản lấy dòng ★ đầu tiên (hoặc dòng đầu), cũ nhất trước. */
private fun history(ctx: Context): List<Ver> = try {
    val out = ArrayList<Ver>(); var name: String? = null; var pick: String? = null; var first: String? = null
    fun flush() { name?.let { n -> (pick ?: first)?.let { out.add(Ver(n, it)) } } }
    for (l in ctx.assets.open("CHANGELOG.md").bufferedReader().readLines()) {
        if (l.startsWith("## ")) { flush(); name = l.removePrefix("## ").trim().substringBefore(' '); pick = null; first = null; continue }
        if (!l.trim().startsWith("-")) continue
        var t = l.trim().removePrefix("-").trim(); val star = t.startsWith("★")
        t = t.removePrefix("★").trim()
        val i = t.indexOf(':'); if (i in 1..14) t = t.substring(i + 1).trim()
        if (first == null) first = t
        if (star && pick == null) pick = t
    }
    flush(); out.reversed()
} catch (e: Exception) { emptyList() }

/** Số ảnh Crisp đã lưu trong máy (null nếu không đọc được). */
private fun photoCount(ctx: Context): Int? = try {
    val q29 = Build.VERSION.SDK_INT >= 29
    val col = if (q29) MediaStore.Images.Media.RELATIVE_PATH else MediaStore.Images.Media.DATA
    val arg = if (q29) "Pictures/Crisp%" else "%/Pictures/Crisp/%"
    ctx.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.Images.Media._ID),
        "$col LIKE ?", arrayOf(arg), null)?.use { it.count }
} catch (e: Exception) { null }

private fun daysWith(ctx: Context): Long = try {
    val t = ctx.packageManager.getPackageInfo(ctx.packageName, 0).firstInstallTime
    ((System.currentTimeMillis() - t) / 86_400_000L).coerceAtLeast(1)
} catch (e: Exception) { 0 }

private fun rich(s: String, base: Color): AnnotatedString = buildAnnotatedString {
    s.split("**").forEachIndexed { i, part ->
        if (i % 2 == 1) withStyle(SpanStyle(color = Ice, fontWeight = FontWeight.SemiBold)) { append(part) }
        else withStyle(SpanStyle(color = base)) { append(part) }
    }
}

private fun num(n: Number) = String.format(Locale("vi", "VN"), "%,d", n)

@Composable
private fun Modifier.reveal(on: Boolean, rise: Int = 22): Modifier {
    val a by animateFloatAsState(if (on) 1f else 0f, tween(800, easing = FastOutSlowInEasing), label = "reveal")
    return this.graphicsLayer { alpha = a; translationY = (1f - a) * rise.dp.toPx() }
}

@Composable
fun FarewellScreen() {
    val ctx = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val vers = remember { history(ctx) }
    val days = remember { daysWith(ctx) }
    val photos by produceState<Int?>(null) { value = withContext(Dispatchers.IO) { photoCount(ctx) } }
    val letter = remember(vers) { LETTER.map { it.replace("{updates}", "**${vers.size}**") } }

    val appear = remember { Animatable(0f) }
    val close = remember { Animatable(0f) }
    val flash = remember { Animatable(0f) }
    var stage by remember { mutableStateOf(0) }
    val total = letter.size + 5

    LaunchedEffect(Unit) {
        delay(250)
        appear.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 140f))
        delay(500)
        close.animateTo(1f, tween(1700, easing = CubicBezierEasing(0.45f, 0f, 0.25f, 1f)))
        // tiếng màn trập cuối cùng
        try {
            if ((ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager).ringerMode == AudioManager.RINGER_MODE_NORMAL)
                MediaActionSound().play(MediaActionSound.SHUTTER_CLICK)
        } catch (e: Exception) { }
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        launch { flash.snapTo(0.22f); flash.animateTo(0f, tween(700)) }
        delay(350)
        while (stage < total) { stage++; delay(if (stage <= 2) 420 else 560) }
    }

    val breathe by rememberInfiniteTransition(label = "b").animateFloat(0.75f, 1f,
        infiniteRepeatable(tween(3200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breathe")

    Box(Modifier.fillMaxSize().background(Bg)
        // chạm vào màn hình là hiện hết, không phải đợi
        .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false); if (stage < total) stage = total } }
    ) {
        // ánh sáng ấm phía sau ống kính, thở chậm
        Canvas(Modifier.fillMaxWidth().height(420.dp)) {
            val c = Offset(size.width / 2, 170.dp.toPx())
            drawCircle(Brush.radialGradient(listOf(Gold.copy(alpha = 0.16f * breathe * appear.value), Color.Transparent), c, 260.dp.toPx()), 260.dp.toPx(), c)
        }

        Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 26.dp).padding(top = 28.dp, bottom = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {

            ClosingLens(appear.value, close.value, Modifier.size(196.dp))
            Spacer(Modifier.height(26.dp))

            Text("Lần bấm máy cuối cùng", Modifier.reveal(stage >= 1), color = Ice, fontSize = 30.sp,
                fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, lineHeight = 36.sp)
            Spacer(Modifier.height(10.dp))
            Text("Crisp 8.0 là bản cuối cùng", Modifier.reveal(stage >= 2), color = Gold.copy(alpha = 0.9f), fontSize = 14.sp, letterSpacing = 0.4.sp)
            Spacer(Modifier.height(30.dp))

            // lá thư
            Column(Modifier.fillMaxWidth().reveal(stage >= 3, 10).clip(RoundedCornerShape(26.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFF1B1B1E), Paper)))
                .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.03f))), RoundedCornerShape(26.dp))
                .drawBehind {
                    // vệt sáng vàng mảnh bên trái, như mép giấy
                    drawLine(Brush.verticalGradient(listOf(Gold.copy(alpha = 0.7f), Gold.copy(alpha = 0f))),
                        Offset(0f, 28.dp.toPx()), Offset(0f, size.height * 0.7f), 3.dp.toPx(), StrokeCap.Round)
                }
                .padding(horizontal = 24.dp, vertical = 28.dp)) {
                letter.forEachIndexed { i, p ->
                    val last = i == letter.lastIndex
                    Text(rich(p, Ice.copy(alpha = 0.74f)), Modifier.reveal(stage >= 3 + i, 12),
                        fontSize = if (i == 0 || last) 18.sp else 16.5.sp, lineHeight = 27.sp, fontFamily = FontFamily.Serif,
                        fontStyle = if (i == 0) FontStyle.Italic else FontStyle.Normal)
                    Spacer(Modifier.height(if (last) 22.dp else 16.dp))
                }
                Text(SIGN, Modifier.align(Alignment.End).reveal(stage >= 3 + letter.size, 8), color = Gold,
                    fontSize = 34.sp, fontFamily = FontFamily.Cursive)
            }

            Spacer(Modifier.height(26.dp))

            // bạn và Crisp: số liệu thật trên máy này
            Row(Modifier.fillMaxWidth().reveal(stage >= 4 + letter.size), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val p = photos
                if (p != null && p > 0) Stat(num(p), "tấm ảnh bạn đã chụp", Modifier.weight(1f))
                if (days > 0) Stat(num(days), "ngày Crisp ở trên máy bạn", Modifier.weight(1f))
                Stat(num(vers.size), "bản cập nhật", Modifier.weight(1f))
            }

            Spacer(Modifier.height(34.dp))

            if (vers.isNotEmpty()) Column(Modifier.fillMaxWidth().reveal(stage >= 5 + letter.size)) {
                Text("Từ ${vers.first().name} đến ${vers.last().name}", color = Ice, fontSize = 20.sp, fontFamily = FontFamily.Serif)
                Spacer(Modifier.height(4.dp))
                Text("Mỗi bản một điều mình đã làm cho Crisp", color = Dim, fontSize = 13.sp)
                Spacer(Modifier.height(18.dp))
                Timeline(vers)
            }

            Spacer(Modifier.height(36.dp))

            Column(Modifier.fillMaxWidth().reveal(stage >= total), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(18.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xFFFFE066), Gold, Color(0xFFE0B400))))
                    .clickable {
                        try { ctx.startActivity(Intent(Intent.ACTION_VIEW, MediaStore.Images.Media.EXTERNAL_CONTENT_URI).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        catch (e: Exception) { android.widget.Toast.makeText(ctx, "Mở app Ảnh trên máy, vào thư mục Crisp", android.widget.Toast.LENGTH_LONG).show() }
                    }, Alignment.Center) { Text("Xem ảnh đã chụp", color = Bg, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(18.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.04f))
                    .clickable {
                        try { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        catch (e: Exception) { }
                    }, Alignment.Center) { Text("Gỡ app", color = Ice, fontSize = 16.sp) }
                Spacer(Modifier.height(6.dp))
                Text("Đóng", Modifier.clip(RoundedCornerShape(12.dp)).clickable { (ctx as? Activity)?.finish() }
                    .padding(horizontal = 28.dp, vertical = 14.dp), color = Dim, fontSize = 15.sp)
            }
        }

        // chớp sáng nhẹ lúc màn trập đóng
        if (flash.value > 0f) Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = flash.value)))
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = 0.05f))
        .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(20.dp)).padding(horizontal = 12.dp, vertical = 16.dp)) {
        Text(value, color = Gold, fontSize = 26.sp, fontFamily = FontFamily.Serif, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Text(label, color = Dim, fontSize = 12.sp, lineHeight = 16.sp)
    }
}

@Composable
private fun Timeline(vers: List<Ver>) {
    var all by remember { mutableStateOf(false) }
    val shown: List<Ver?> = if (all || vers.size <= 6) vers else vers.take(2) + listOf(null) + vers.takeLast(3)
    Column(Modifier.fillMaxWidth().animateContentSize(tween(500, easing = FastOutSlowInEasing))) {
        shown.forEachIndexed { i, v ->
            val lastItem = i == shown.lastIndex
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                Box(Modifier.width(26.dp).fillMaxHeight().drawBehind {
                    val x = 7.dp.toPx(); val y = 11.dp.toPx()
                    if (!lastItem) drawLine(Color.White.copy(alpha = 0.12f), Offset(x, y), Offset(x, size.height + 4.dp.toPx()), 1.5.dp.toPx())
                    if (v != null) {
                        if (lastItem) drawCircle(Gold.copy(alpha = 0.25f), 9.dp.toPx(), Offset(x, y))
                        drawCircle(if (lastItem) Gold else Color(0xFF3A3A3C), 4.5.dp.toPx(), Offset(x, y))
                    }
                })
                if (v == null) Text("Xem cả ${vers.size} bản", Modifier.padding(bottom = 18.dp).clip(RoundedCornerShape(10.dp))
                    .clickable { all = true }.padding(vertical = 2.dp), color = Gold, fontSize = 14.sp)
                else Column(Modifier.weight(1f).padding(bottom = if (lastItem) 0.dp else 18.dp)) {
                    Text(v.name, color = if (lastItem) Gold else Ice, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(3.dp))
                    Text(v.text, color = Ice.copy(alpha = 0.6f), fontSize = 13.5.sp, lineHeight = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Ống kính của Crisp đóng khẩu lần cuối: 7 lá khép dần, còn lại một chấm sáng rồi tắt. */
@Composable
private fun ClosingLens(appear: Float, shut: Float, modifier: Modifier) {
    Canvas(modifier.graphicsLayer { scaleX = 0.82f + 0.18f * appear; scaleY = scaleX; alpha = appear.coerceIn(0f, 1f) }) {
        val c = center; val R = size.minDimension / 2f
        // thân ống kính
        drawCircle(Brush.verticalGradient(listOf(Color(0xFF34343A), Color(0xFF0C0C0E)), c.y - R, c.y + R), R, c)
        drawCircle(Brush.sweepGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.04f), Gold.copy(alpha = 0.45f),
            Color.White.copy(alpha = 0.04f), Color.White.copy(alpha = 0.55f)), c), R - 1.dp.toPx(), c, style = Stroke(1.6.dp.toPx()))
        drawCircle(Color.White.copy(alpha = 0.06f), R * 0.9f, c, style = Stroke(1.dp.toPx()))
        val inner = R * 0.8f
        drawCircle(Color(0xFF040405), inner, c)

        // lỗ khẩu: bảy cạnh, xoay và nhỏ dần khi đóng
        val h = inner * (0.86f * (1f - shut) + 0.035f)
        val rot = shut * 1.1f
        val pts = (0 until 7).map { k -> val a = rot + k * (2 * Math.PI / 7).toFloat(); Offset(c.x + h * cos(a), c.y + h * sin(a)) }
        val hole = Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) }; close() }
        val glow = (1f - shut * 0.35f)
        drawPath(hole, Brush.radialGradient(listOf(Warm.copy(alpha = glow), Gold.copy(alpha = 0.85f * glow), Amber.copy(alpha = 0.7f * glow)), c, h.coerceAtLeast(1f)))
        // mép các lá khẩu
        pts.forEachIndexed { k, p ->
            val a = rot + k * (2 * Math.PI / 7).toFloat() + 1.25f
            drawLine(Color.White.copy(alpha = 0.10f), p, Offset(c.x + inner * cos(a), c.y + inner * sin(a)), 1.dp.toPx())
        }
        // chấm sáng cuối cùng tắt dần
        if (shut > 0.9f) drawCircle(Warm.copy(alpha = ((shut - 0.9f) * 10f).coerceIn(0f, 1f) * 0.9f), 3.dp.toPx(), c)
        // phản chiếu trên mặt kính
        drawArc(Color.White.copy(alpha = 0.22f), 200f, 55f, false, Offset(c.x - inner * 0.82f, c.y - inner * 0.82f),
            androidx.compose.ui.geometry.Size(inner * 1.64f, inner * 1.64f), style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
        drawArc(Color.White.copy(alpha = 0.10f), 30f, 25f, false, Offset(c.x - inner * 0.7f, c.y - inner * 0.7f),
            androidx.compose.ui.geometry.Size(inner * 1.4f, inner * 1.4f), style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round))
    }
}
