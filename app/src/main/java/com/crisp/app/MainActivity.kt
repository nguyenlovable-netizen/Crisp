package com.crisp.app

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.resume
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.res.stringResource
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

val Bg = Color(0xFF0E0E10); val Panel = Color(0xFF1A1A1D); val Gold = Color(0xFFC9A66B)
val Dim = Color(0xFF8A8A90); val Ice = Color(0xFFE6E6EA)
const val OS_NAME = "CIP"   // tên "hệ điều hành" của bạn, đổi tùy ý

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Gold, background = Bg, surface = Panel)) {
                val perms = if (Build.VERSION.SDK_INT < 29)
                    arrayOf(Manifest.permission.CAMERA, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                else arrayOf(Manifest.permission.CAMERA)
                var ok by remember { mutableStateOf(perms.all { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }) }
                val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r -> ok = r.values.all { it } }
                if (ok) CameraScreen() else Column(Modifier.fillMaxSize().background(Bg).padding(40.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                    Text("Sẵn sàng chụp", color = Ice, fontSize = 24.sp)
                    Spacer(Modifier.height(10.dp))
                    Text("Cho phép dùng camera để bắt đầu.", color = Dim, fontSize = 14.sp)
                    Spacer(Modifier.height(28.dp))
                    Button(onClick = { ask.launch(perms) }, colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Bg)) { Text("Cho phép camera") }
                }
                SplashPro(stringResource(R.string.app_name).uppercase())
            }
        }
    }
}

fun Bitmap.fit(maxW: Int = 1080): Bitmap = if (width <= maxW) this else Bitmap.createScaledBitmap(this, maxW, height * maxW / width, true)

@Composable
fun CameraScreen() {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val capture = remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).setJpegQuality(100).build() }
    val previewView = remember { PreviewView(ctx) }
    var cam by remember { mutableStateOf<Camera?>(null) }
    var front by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf("SẮC NÉT") }
    var liquid by remember { mutableStateOf(false) }
    var flash by remember { mutableStateOf(false) }
    var grid by remember { mutableStateOf(false) }
    var zoom by remember { mutableStateOf(1f) }
    var busy by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(0) }
    var progress by remember { mutableStateOf(0) }
    val mutex = remember { Mutex() }
    var blink by remember { mutableStateOf(false) }
    var focusPt by remember { mutableStateOf<Offset?>(null) }
    var thumb by remember { mutableStateOf<Bitmap?>(null) }
    var compare by remember { mutableStateOf<Pair<Bitmap, Bitmap>?>(null) }
    var showCompare by remember { mutableStateOf(false) }
    var showGallery by remember { mutableStateOf(false) }
    var about by remember { mutableStateOf(false) }
    var update by remember { mutableStateOf<Updater.Info?>(null) }
    val curCode = remember { ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode.toInt() }
    val curName = remember { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }
    val blinkA by animateFloatAsState(if (blink) 0.85f else 0f, tween(110), label = "blink")

    LaunchedEffect(front) {
        zoom = 1f
        val provider = ProcessCameraProvider.getInstance(ctx).get()
        val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
        provider.unbindAll()
        cam = provider.bindToLifecycle(owner,
            if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
    }
    LaunchedEffect(flash) { capture.flashMode = if (flash) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF }
    LaunchedEffect(zoom, cam) {
        val mx = cam?.cameraInfo?.zoomState?.value?.maxZoomRatio ?: 1f
        cam?.cameraControl?.setZoomRatio(zoom.coerceAtMost(mx))
    }
    LaunchedEffect(Unit) { update = Updater.check()?.takeIf { it.code > curCode }; if (update != null) about = true }
    DisposableEffect(owner) {
        val ob = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) Updater.checkPendingUninstall(ctx) }
        owner.lifecycle.addObserver(ob)
        onDispose { owner.lifecycle.removeObserver(ob) }
    }

    var fly by remember { mutableStateOf<Bitmap?>(null) }
    var saved by remember { mutableStateOf(0) }
    var timer by remember { mutableStateOf(0) }
    var shots by remember { mutableStateOf(0) }
    var count by remember { mutableStateOf(0) }
    fun shoot() {
        if (busy) return
        busy = true; blink = true; shots++
        scope.launch { delay(130); blink = false }
        val level = when (mode) { "GỐC" -> 0; "SẮC NÉT" -> 1; else -> 2 }
        previewView.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        val frames = if (flash || level == 0) 1 else 3
        scope.launch {
            val stamp = System.currentTimeMillis()
            val files = mutableListOf<File>()
            for (k in 0 until frames) {
                val f = File(ctx.cacheDir, "s${stamp}_$k.jpg")
                if (capture.shootTo(ctx, f)) files.add(f)
            }
            busy = false
            if (files.isEmpty()) return@launch
            thumb = withContext(Dispatchers.Default) { decodeSmall(files[0], 8) }
            fly = thumb
            progress = 0; working++
            try {
                val (b, a) = mutex.withLock { withContext(Dispatchers.Default) { processShot(files, level, ctx) { progress = it }.let { it.first to if (level == 0) it.second else natural(it.second) } } }
                // lưu file và tạo ảnh xem trước cùng lúc
                val pvJob = async(Dispatchers.Default) { b.fit() to a.fit() }
                withContext(Dispatchers.IO) { saveToGallery(ctx, a) }
                val pv = pvJob.await()
                thumb = pv.second; compare = pv
                saved++
                if (Build.VERSION.SDK_INT >= 30) previewView.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
            } catch (e: Throwable) {
                Toast.makeText(ctx, "Không xử lý được ảnh", Toast.LENGTH_SHORT).show()
            } finally {
                working--
                files.forEach { it.delete() }
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Bg)) {
        AndroidView({ previewView }, Modifier.fillMaxSize())

        // Lớp chạm để lấy nét + lưới + vòng lấy nét
        Box(Modifier.fillMaxSize().pointerInput(Unit) {
            val modes = listOf("GỐC", "SẮC NÉT", "AI CHÂN DUNG")
            var total = 0f
            detectHorizontalDragGestures(onDragStart = { total = 0f }, onDragEnd = {
                if (kotlin.math.abs(total) > 120f) {
                    val next = modes.indexOf(mode) + if (total < 0) 1 else -1
                    mode = modes[next.coerceIn(0, modes.size - 1)]
                }
            }) { change, dx -> change.consume(); total += dx }
        }.pointerInput(Unit) {
            detectTapGestures { o ->
                val pt = previewView.meteringPointFactory.createPoint(o.x, o.y)
                cam?.cameraControl?.startFocusAndMetering(FocusMeteringAction.Builder(pt).build())
                focusPt = o
                scope.launch { delay(900); focusPt = null }
            }
        })
        Canvas(Modifier.fillMaxSize()) {
            if (grid) for (i in 1..2) {
                val x = size.width * i / 3f; val y = size.height * i / 3f
                drawLine(Color(0x55FFFFFF), Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                drawLine(Color(0x55FFFFFF), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
            }
        }
        focusPt?.let { FocusRing(it) }

        // Thanh trên
        Row(Modifier.fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color(0xAA000000), Color.Transparent)))
            .statusBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
            Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Box(Modifier.clickable { about = true }) { ShimmerTitle(stringResource(R.string.app_name).uppercase() + if (update != null) " •" else "") }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBtn({ showGallery = true }) { drawPhotoIcon(Ice) }
                IconBtn({ grid = !grid }) { drawGridIcon(if (grid) Gold else Ice) }
                IconBtn({ flash = !flash }) { drawBolt(if (flash) Gold else Ice, flash) }
                Box(Modifier.size(40.dp).clip(CircleShape).background(Color(0x66000000))
                    .clickable { timer = when (timer) { 0 -> 3; 3 -> 10; else -> 0 } }, Alignment.Center) {
                    Text(if (timer == 0) "⏱" else "${timer}s", color = if (timer == 0) Ice else Gold, fontSize = 13.sp)
                }
            }
        }

        // Thanh dưới
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xEE0E0E10), Color(0xFF0E0E10))))
            .navigationBarsPadding().padding(top = 48.dp, bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(1f, 2f).forEach { z ->
                    val sel = zoom == z
                    val zs by animateFloatAsState(if (sel) 1.18f else 1f, androidx.compose.animation.core.spring(dampingRatio = 0.35f), label = "zoom")
                    Box(Modifier.graphicsLayer(scaleX = zs, scaleY = zs).size(38.dp).clip(CircleShape).background(Color(0x88000000))
                        .border(1.dp, if (sel) Gold else Color(0x33FFFFFF), CircleShape)
                        .clickable { zoom = z }, Alignment.Center) {
                        Text("${z.toInt()}×", color = if (sel) Gold else Ice, fontSize = 13.sp)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                listOf("GỐC", "SẮC NÉT", "AI CHÂN DUNG").forEach { m ->
                    val sel = mode == m
                    val ms by animateFloatAsState(if (sel) 1.2f else 1f, androidx.compose.animation.core.spring(dampingRatio = 0.35f), label = "mode")
                    Column(Modifier.graphicsLayer(scaleX = ms, scaleY = ms).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { mode = m },
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(m, color = if (sel) Gold else Dim, fontSize = 13.sp, letterSpacing = 2.sp)
                        Spacer(Modifier.height(5.dp))
                        Box(Modifier.size(4.dp).clip(CircleShape).background(if (sel) Gold else Color.Transparent))
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 36.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Box(Modifier.size(54.dp).clip(RoundedCornerShape(14.dp)).background(Panel)
                    .border(1.dp, Gold.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                    .clickable {
                        if (working > 0) liquid = true
                        else if (compare != null) showCompare = true else showGallery = true
                    }) {
                    thumb?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    if (working > 0) Spinner()
                }
                Halo { Shutter(busy || count > 0) {
                    scope.launch {
                        count = timer
                        while (count > 0) { delay(1000); count-- }
                        shoot()
                    }
                } }
                IconBtn({ front = !front }, size = 54) { drawFlip(Ice) }
            }
            if (working > 0) { Spacer(Modifier.height(10.dp)); Text("Đang hoàn thiện ảnh…", color = Gold, fontSize = 12.sp, letterSpacing = 1.sp) }
        }

        Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = blinkA)))
        fly?.let { FlyToThumb(it) { fly = null } }
        Shockwave(shots)
        Sparkles(saved, 0.5f, 0.12f)
        Pill(mode, mode, Modifier.align(Alignment.Center))
        ModeFlash(mode)
        WorkGlow(working > 0)
        Pill("ĐÃ LƯU ✓", saved, Modifier.align(Alignment.TopCenter).padding(top = 110.dp))
        if (count > 0) Text("$count", Modifier.align(Alignment.Center), color = Color.White, fontSize = 96.sp)

        BackHandler(enabled = liquid) { liquid = false }
        BackHandler(enabled = showGallery || showCompare) { if (showCompare) showCompare = false else showGallery = false }
        if (showCompare) compare?.let { CompareView(it.first, it.second) { showCompare = false } }
        if (showGallery) GalleryView { showGallery = false }
        if (liquid) thumb?.let { LiquidView(it, working > 0) {
            liquid = false
            if (working == 0 && compare != null) showCompare = true
        } }
    }

    if (about) AlertDialog(
        onDismissRequest = { about = false }, containerColor = Panel,
        title = { Text("$OS_NAME $curName", color = Gold) },
        text = { Text(update?.let { "Có bản mới ${it.name}\n${it.notes}" } ?: "Bạn đang dùng bản mới nhất.", color = Ice) },
        confirmButton = {
            if (update != null) TextButton(onClick = { Updater.install(ctx, update!!); about = false }) { Text("Cập nhật", color = Gold) }
            else TextButton(onClick = { about = false }) { Text("Đóng", color = Gold) }
        },
        dismissButton = { if (update != null) TextButton(onClick = { about = false }) { Text("Để sau", color = Dim) } })
}

@Composable
fun Shutter(busy: Boolean, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.88f else 1f, tween(90), label = "shutter")
    Box(Modifier.size(84.dp).graphicsLayer { scaleX = s; scaleY = s }
        .border(2.dp, Color.White, CircleShape).padding(6.dp).clip(CircleShape)
        .background(Color(0xFFF4F1EA))
        .clickable(interactionSource = src, indication = null, enabled = !busy, onClick = onClick), Alignment.Center) {
        if (busy) CircularProgressIndicator(Modifier.size(30.dp), color = Bg, strokeWidth = 3.dp)
    }
}

@Composable
fun IconBtn(onClick: () -> Unit, size: Int = 40, draw: DrawScope.() -> Unit) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(Color(0x66000000)).clickable(onClick = onClick), Alignment.Center) {
        Canvas(Modifier.size(20.dp)) { draw() }
    }
}

fun DrawScope.drawBolt(c: Color, filled: Boolean) {
    val w = size.width; val h = size.height
    val p = Path().apply {
        moveTo(w * .6f, 0f); lineTo(w * .2f, h * .55f); lineTo(w * .48f, h * .55f)
        lineTo(w * .4f, h); lineTo(w * .8f, h * .4f); lineTo(w * .52f, h * .4f); close()
    }
    drawPath(p, c, style = if (filled) Fill else Stroke(1.8.dp.toPx()))
}

fun DrawScope.drawGridIcon(c: Color) {
    val w = size.width; val h = size.height; val sw = 1.6.dp.toPx()
    drawRect(c, Offset.Zero, size, style = Stroke(sw))
    for (i in 1..2) {
        drawLine(c, Offset(w * i / 3f, 0f), Offset(w * i / 3f, h), sw)
        drawLine(c, Offset(0f, h * i / 3f), Offset(w, h * i / 3f), sw)
    }
}

fun DrawScope.drawFlip(c: Color) {
    val pad = 2.dp.toPx(); val r = (size.width - 2 * pad) / 2f
    drawArc(c, -60f, 270f, false, Offset(pad, pad), Size(size.width - 2 * pad, size.height - 2 * pad),
        style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
    val a = Math.toRadians(210.0)
    val pt = Offset(size.width / 2 + r * cos(a).toFloat(), size.height / 2 + r * sin(a).toFloat())
    val d = 5.dp.toPx()
    rotate(300f, pt) {
        drawPath(Path().apply { moveTo(pt.x + d, pt.y); lineTo(pt.x - d * .3f, pt.y - d * .8f); lineTo(pt.x - d * .3f, pt.y + d * .8f); close() }, c)
    }
}

@Composable
fun CompareView(before: Bitmap, after: Bitmap, onClose: () -> Unit) {
    var frac by remember { mutableStateOf(1f) }
    LaunchedEffect(Unit) {
        androidx.compose.animation.core.animate(1f, 0.5f, animationSpec = tween(1100)) { v, _ -> frac = v }
    }
    Box(Modifier.fillMaxSize().background(Bg).pointerInput(Unit) {
        detectHorizontalDragGestures { change, _ -> change.consume(); frac = (change.position.x / size.width).coerceIn(0f, 1f) }
    }) {
        Image(after.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        Image(before.asImageBitmap(), null,
            Modifier.fillMaxSize().drawWithContent { clipRect(right = size.width * frac) { this@drawWithContent.drawContent() } },
            contentScale = ContentScale.Fit)
        Canvas(Modifier.fillMaxSize()) {
            val x = size.width * frac
            drawLine(Gold, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
            drawCircle(Gold, 14.dp.toPx(), Offset(x, size.height / 2))
        }
        Text("TRƯỚC", color = Ice, fontSize = 12.sp, letterSpacing = 2.sp, modifier = Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(24.dp))
        Text("SAU", color = Gold, fontSize = 12.sp, letterSpacing = 2.sp, modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(24.dp))
        Box(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(16.dp).size(40.dp).clip(CircleShape)
            .background(Color(0x99000000)).clickable { onClose() }, Alignment.Center) {
            Text("✕", color = Ice, fontSize = 16.sp)
        }
    }
}

fun saveToGallery(ctx: Context, bmp: Bitmap) {
    if (Build.VERSION.SDK_INT < 29) {
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Crisp").apply { mkdirs() }
        val f = File(dir, "Crisp_${System.currentTimeMillis()}.jpg")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 97, it) }
        MediaScannerConnection.scanFile(ctx, arrayOf(f.path), arrayOf("image/jpeg"), null)
        return
    }
    val v = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "Crisp_${System.currentTimeMillis()}.jpg")
        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Crisp")
    }
    val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v) ?: return
    ctx.contentResolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.JPEG, 97, it) }
}

suspend fun ImageCapture.shootTo(ctx: Context, f: File): Boolean = suspendCancellableCoroutine { c ->
    takePicture(ImageCapture.OutputFileOptions.Builder(f).build(), ContextCompat.getMainExecutor(ctx),
        object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(r: ImageCapture.OutputFileResults) { if (c.isActive) c.resume(true) }
            override fun onError(e: ImageCaptureException) { if (c.isActive) c.resume(false) }
        })
}

fun DrawScope.drawPhotoIcon(c: Color) {
    val w = size.width; val h = size.height; val sw = 1.6.dp.toPx()
    drawRoundRect(c, topLeft = Offset.Zero, size = size, cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()), style = Stroke(sw))
    val p = Path().apply { moveTo(0f, h * .8f); lineTo(w * .35f, h * .45f); lineTo(w * .6f, h * .7f); lineTo(w * .78f, h * .55f); lineTo(w, h * .8f) }
    drawPath(p, c, style = Stroke(sw))
    drawCircle(c, 2.dp.toPx(), Offset(w * .72f, h * .27f))
}

fun loadSample(ctx: Context, uri: Uri, maxSide: Int): Bitmap? = try {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
    var s = 1
    while (max(o.outWidth, o.outHeight) / (s * 2) >= maxSide) s *= 2
    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s }) }
} catch (e: Exception) { null }

fun queryImages(ctx: Context): List<Uri> {
    val out = mutableListOf<Uri>()
    val q29 = Build.VERSION.SDK_INT >= 29
    val sel = if (q29) "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?" else "${MediaStore.Images.Media.DATA} LIKE ?"
    val arg = if (q29) "Pictures/Crisp%" else "%/Pictures/Crisp/%"
    ctx.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.Images.Media._ID), sel, arrayOf(arg),
        "${MediaStore.Images.Media.DATE_ADDED} DESC")?.use { c ->
        val id = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
        while (c.moveToNext()) out.add(android.content.ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(id)))
    }
    return out
}

/** Thư viện ảnh trong app: lưới 3 cột, bấm vào xem full màn hình, vuốt ngang để chuyển ảnh. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GalleryView(onClose: () -> Unit) {
    val ctx = LocalContext.current
    var uris by remember { mutableStateOf<List<Uri>?>(null) }
    var open by remember { mutableStateOf(-1) }
    LaunchedEffect(Unit) { uris = withContext(Dispatchers.IO) { queryImages(ctx) } }
    BackHandler(enabled = open >= 0) { open = -1 }
    Box(Modifier.fillMaxSize().background(Bg)) {
        val list = uris
        if (list == null) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Gold)
        else if (list.isEmpty()) Text("Chưa có ảnh nào", color = Dim, modifier = Modifier.align(Alignment.Center))
        else if (open < 0) {
            LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize().statusBarsPadding().padding(top = 64.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                itemsIndexed(list) { i, u ->
                    val bmp by produceState<Bitmap?>(ThumbCache.c.get(u), u) { if (value == null) value = withContext(Dispatchers.IO) { loadSample(ctx, u, 300)?.also { ThumbCache.c.put(u, it) } } }
                    Box(Modifier.aspectRatio(1f).background(Panel).clickable { open = i }) {
                        bmp?.let {
                            val fa = remember { androidx.compose.animation.core.Animatable(0f) }
                            LaunchedEffect(Unit) { fa.animateTo(1f, tween(350)) }
                            Image(it.asImageBitmap(), null, Modifier.fillMaxSize().graphicsLayer { alpha = fa.value; scaleX = 0.92f + 0.08f * fa.value; scaleY = 0.92f + 0.08f * fa.value }, contentScale = ContentScale.Crop)
                        }
                    }
                }
            }
        } else {
            val pager = rememberPagerState(initialPage = open) { list.size }
            HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
                val bmp by produceState<Bitmap?>(null, page) { value = withContext(Dispatchers.IO) { loadSample(ctx, list[page], 1600) } }
                Box(Modifier.fillMaxSize(), Alignment.Center) {
                    bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                }
            }
        }
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(16.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("THƯ VIỆN", color = Gold, fontSize = 15.sp, letterSpacing = 3.sp)
            Box(Modifier.size(40.dp).clip(CircleShape).background(Color(0x99000000))
                .clickable { if (open >= 0) open = -1 else onClose() }, Alignment.Center) { Text("✕", color = Ice, fontSize = 16.sp) }
        }
    }
}

/** Bộ nhớ đệm ảnh nhỏ cho thư viện: cuộn lại không phải giải mã lần nữa. */
object ThumbCache {
    val c = object : android.util.LruCache<Uri, Bitmap>((Runtime.getRuntime().maxMemory() / 6).toInt()) {
        override fun sizeOf(key: Uri, value: Bitmap): Int = value.byteCount
    }
}
