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
import android.view.OrientationEventListener
import android.view.Surface
import android.media.MediaActionSound
import android.media.AudioManager
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.input.pointer.positionChange
import androidx.exifinterface.media.ExifInterface
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import kotlin.math.roundToInt
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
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

val Bg = Color(0xFF000000); val Panel = Color(0xFF1C1C1E); val Gold = Color(0xFFFFD60A)
val Dim = Color(0xFF8E8E93); val Ice = Color(0xFFF2F2F7)
const val OS_NAME = "CIP"   // tên "hệ điều hành" của bạn, đổi tùy ý
val MODES = listOf("AUTO", "AI-CRISP", "SHARP", "ĐÊM", "CHÂN DUNG")
/** Góc xoay giao diện khi cầm ngang (biểu tượng tự xoay theo máy, ảnh lưu đúng chiều). */
val UiRot = mutableStateOf(0f)
/** Nút âm lượng = nút chụp. Trả true nếu đã dùng phím. */
object Keys { var shutter: (() -> Boolean)? = null }

class MainActivity : ComponentActivity() {
    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean {
        val f = Keys.shutter
        if ((keyCode == android.view.KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == android.view.KeyEvent.KEYCODE_VOLUME_UP) && f != null) {
            if (event.repeatCount > 0) return true
            if (f()) return true
        }
        return super.onKeyDown(keyCode, event)
    }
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
                Splash(stringResource(R.string.app_name))
            }
        }
    }
}

fun Bitmap.fit(maxW: Int = 1080): Bitmap = if (width <= maxW) this else Bitmap.createScaledBitmap(this, maxW, height * maxW / width, true)

/** Chụp ưu tiên chất lượng (không dùng bộ đệm ZSL ít khử nhiễu) và bật khử nhiễu chất lượng cao của chính camera. */
@androidx.annotation.OptIn(androidx.camera.camera2.interop.ExperimentalCamera2Interop::class)
fun newCapture(): ImageCapture {
    val b = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).setJpegQuality(95)
    androidx.camera.camera2.interop.Camera2Interop.Extender(b).setCaptureRequestOption(
        android.hardware.camera2.CaptureRequest.NOISE_REDUCTION_MODE,
        android.hardware.camera2.CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY)
    return b.build()
}

@Composable
fun CameraScreen() {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("crisp", 0) }
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val capture = remember { newCapture() }
    val previewView = remember { PreviewView(ctx).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }
    var cam by remember { mutableStateOf<Camera?>(null) }
    var front by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf(prefs.getString("mode", null)?.takeIf { it in MODES } ?: "AUTO") }
    var liquid by remember { mutableStateOf(false) }
    var flash by remember { mutableStateOf(false) }
    var grid by remember { mutableStateOf(prefs.getBoolean("grid", false)) }
    var stampSel by remember { mutableStateOf(prefs.getInt("stampSel", 0).coerceIn(-1, PHONES.size)) }   // -1 tắt, 0 máy thật, k>0 iPhone thứ k
    val stampOn = stampSel >= 0
    var showStamp by remember { mutableStateOf(false) }
    var wide by remember { mutableStateOf(false) }   // 0.5× ảo: ghép 3 ảnh khi máy không có camera góc rộng
    var wideMsg by remember { mutableStateOf("") }
    var ev by remember { mutableStateOf(0f) }
    var focusAt by remember { mutableStateOf(0L) }
    var pinchAt by remember { mutableStateOf(0L) }
    var showZoom by remember { mutableStateOf(false) }
    val snd = remember { MediaActionSound().apply { load(MediaActionSound.SHUTTER_CLICK) } }
    DisposableEffect(Unit) { onDispose { snd.release() } }
    var look by remember { mutableStateOf(prefs.getInt("look", 0).coerceIn(0, LOOKS.size - 1)) }
    var lookK by remember { mutableStateOf(1f) }
    var showLooks by remember { mutableStateOf(false) }
    var tilt by remember { mutableStateOf(0) }
    var turn by remember { mutableStateOf(0f) }
    var em by remember { mutableStateOf<ExtensionsManager?>(null) }
    var nightExt by remember { mutableStateOf(false) }
    var hold by remember { mutableStateOf(0) }
    var holdN by remember { mutableStateOf(0) }
    var streaming by remember { mutableStateOf(0) }
    val swatchImg = remember { swatch().asImageBitmap() }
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
    var showSettings by remember { mutableStateOf(false) }
    LaunchedEffect(focusAt) { if (focusAt > 0) { delay(2500); focusPt = null } }
    LaunchedEffect(pinchAt) { if (pinchAt > 0) { showZoom = true; delay(900); showZoom = false } }
    var update by remember { mutableStateOf<Updater.Release?>(null) }
    var lastCheck by remember { mutableStateOf(0L) }
    val curCode = remember { ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode.toInt() }
    val curName = remember { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" }
    val blinkA by animateFloatAsState(if (blink) 0.85f else 0f, tween(110), label = "blink")

    val night = mode == "ĐÊM"
    // Chế độ đêm của chính hãng (nếu máy hỗ trợ) qua CameraX Extensions
    LaunchedEffect(Unit) {
        val p = withContext(Dispatchers.IO) { ProcessCameraProvider.getInstance(ctx).get() }
        em = withContext(Dispatchers.IO) { runCatching { ExtensionsManager.getInstanceAsync(ctx, p).get() }.getOrNull() }
    }
    val extOk = remember(em, front) {
        runCatching { em?.isExtensionAvailable(if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA, ExtensionMode.NIGHT) == true }.getOrDefault(false)
    }
    val useExt = night && extOk
    LaunchedEffect(front, useExt) {
        zoom = 1f; if (front) wide = false
        val provider = withContext(Dispatchers.IO) { ProcessCameraProvider.getInstance(ctx).get() }
        val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
        val base = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        provider.unbindAll()
        cam = try {
            val sel = if (useExt) em!!.getExtensionEnabledCameraSelector(base, ExtensionMode.NIGHT) else base
            provider.bindToLifecycle(owner, sel, preview, capture).also { nightExt = useExt }
        } catch (e: Exception) { nightExt = false; provider.bindToLifecycle(owner, base, preview, capture) }
    }
    // Đêm không có chip hãng: tăng phơi sáng +0.7EV, phần còn lại do ghép khung lo
    LaunchedEffect(cam, night, nightExt, ev) {
        val c = cam ?: return@LaunchedEffect
        val es = c.cameraInfo.exposureState
        if (!es.isExposureCompensationSupported) return@LaunchedEffect
        val idx = (((if (night && !nightExt) 0.7f else 0f) + ev) / es.exposureCompensationStep.toFloat()).roundToInt()
            .coerceIn(es.exposureCompensationRange.lower, es.exposureCompensationRange.upper)
        runCatching { c.cameraControl.setExposureCompensationIndex(idx) }
    }
    LaunchedEffect(look, lookK, streaming) { previewView.showLook(LOOKS[look], lookK) }
    DisposableEffect(owner) {
        val ob = androidx.lifecycle.Observer<PreviewView.StreamState> { if (it == PreviewView.StreamState.STREAMING) streaming++ }
        previewView.previewStreamState.observe(owner, ob)
        onDispose { previewView.previewStreamState.removeObserver(ob) }
    }
    // Cầm ngang: ảnh lưu đúng chiều, biểu tượng xoay theo, có thước cân bằng
    DisposableEffect(Unit) {
        val l = object : OrientationEventListener(ctx) {
            override fun onOrientationChanged(o: Int) {
                if (o == OrientationEventListener.ORIENTATION_UNKNOWN) return
                tilt = o
                val r = when (o) { in 45 until 135 -> Surface.ROTATION_270; in 135 until 225 -> Surface.ROTATION_180; in 225 until 315 -> Surface.ROTATION_90; else -> Surface.ROTATION_0 }
                capture.targetRotation = r
                turn = when (r) { Surface.ROTATION_270 -> -90f; Surface.ROTATION_90 -> 90f; else -> 0f }
            }
        }
        if (l.canDetectOrientation()) l.enable()
        onDispose { l.disable() }
    }
    LaunchedEffect(turn) {
        androidx.compose.animation.core.animate(UiRot.value, turn, animationSpec = tween(320)) { v, _ -> UiRot.value = v }
    }
    val thumbImg = remember(thumb) { thumb?.asImageBitmap() }
    LaunchedEffect(flash) { capture.flashMode = if (flash) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF }
    LaunchedEffect(zoom) { if (zoom > 1.02f) wide = false }
    LaunchedEffect(zoom, cam) {
        val mx = cam?.cameraInfo?.zoomState?.value?.maxZoomRatio ?: 1f
        cam?.cameraControl?.setZoomRatio(zoom.coerceAtMost(mx))
    }
    // Kiểm tra cập nhật mỗi lần mở lại app (cách nhau tối thiểu 5 phút), không cần xoá tab
    DisposableEffect(owner) {
        val ob = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) {
                val now = System.currentTimeMillis()
                if (prefs.getBoolean("auto", true) && now - lastCheck > 5 * 60_000L) {
                    lastCheck = now
                    scope.launch { update = Updater.latest()?.takeIf { it.code > curCode } }
                }
            }
        }
        owner.lifecycle.addObserver(ob)
        onDispose { owner.lifecycle.removeObserver(ob) }
    }

    var fly by remember { mutableStateOf<Bitmap?>(null) }
    var saved by remember { mutableStateOf(0) }
    var done by remember { mutableStateOf(0) }
    var timer by remember { mutableStateOf(prefs.getInt("timer", 0)) }
    var count by remember { mutableStateOf(0) }
    LaunchedEffect(mode, look, grid, timer, stampSel) {
        prefs.edit().putString("mode", mode).putInt("look", look).putBoolean("grid", grid).putInt("timer", timer).putInt("stampSel", stampSel).apply()
    }
    fun shoot() {
        if (busy) return
        busy = true; blink = true
        if ((ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager).ringerMode == AudioManager.RINGER_MODE_NORMAL) snd.play(MediaActionSound.SHUTTER_CLICK)
        scope.launch { delay(130); blink = false }
        val level = if (mode == "CHÂN DUNG") 2 else 1
        val strength = when (mode) { "SHARP" -> 1.7f; "AI-CRISP" -> 1.4f; else -> 1.1f }
        previewView.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        val nightSw = night && !nightExt
        val frames = when { flash || (night && nightExt) -> 1; night -> 4; mode == "AI-CRISP" -> 3; mode == "SHARP" -> 1; Backdrop.frame?.let { meanLuma(it.asAndroidBitmap()) < 100f } == true -> 3; else -> 1 }
        val lk = LOOKS[look]; val lkK = lookK
        val stampNow = stampOn; val frontNow = front; val modeNow = mode; val phoneNow = PHONES.getOrNull(stampSel - 1); val zoomNow = zoom
        scope.launch {
            val stamp = System.currentTimeMillis()
            val files = mutableListOf<File>()
            holdN = if (frames > 3) frames else 0
            for (k in 0 until frames) {
                hold = k + 1
                val f = File(ctx.cacheDir, "s${stamp}_$k.jpg")
                if (capture.shootTo(ctx, f)) files.add(f)
            }
            holdN = 0; busy = false
            if (files.isEmpty()) return@launch
            // Lưu ngay ảnh gốc vào thư viện, không đợi xử lý xong
            val rawUri = withContext(Dispatchers.IO) { saveRaw(ctx, files[0], stamp) }
            saved++
            thumb = withContext(Dispatchers.Default) { decodeSmall(files[0], 8) }
            fly = thumb
            progress = 0; working++
            try {
                val (b, a) = mutex.withLock { withContext(Dispatchers.Default) { processShot(files, level, ctx, nightSw, strength) { progress = it }.let { it.first to applyLook(if (level == 0) it.second else natural(it.second), lk, lkK) }
                    .let { pr -> if (stampNow) pr.first to stampGlass(pr.second, stampInfo(files[0], stamp, frontNow, modeNow, lk.name, phoneNow, zoomNow)) else pr } } }
                val pvJob = async(Dispatchers.Default) { b.fit() to a.fit() }
                if (level != 0 || !lk.none) {
                    withContext(Dispatchers.IO) {
                        saveToGallery(ctx, a, stamp, files[0])
                        rawUri?.let { removeMedia(ctx, it) }   // ảnh nâng cấp đã lưu xong thì bỏ bản gốc tạm
                    }
                }
                val pv = pvJob.await()
                thumb = pv.second; compare = pv
                done++
                if (Build.VERSION.SDK_INT >= 30) previewView.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
            } catch (e: Throwable) {
                Toast.makeText(ctx, "Không xử lý được, ảnh gốc đã được lưu", Toast.LENGTH_SHORT).show()
            } finally {
                working--
                files.forEach { it.delete() }
            }
        }
    }

    fun shootWide() {
        if (busy) return
        busy = true
        val pose = WidePose(ctx)
        val stampNow = stampOn; val phoneNow = PHONES.getOrNull(stampSel - 1); val modeNow = mode
        val lk = LOOKS[look]; val lkK = lookK
        val strength = when (mode) { "SHARP" -> 1.7f; "AI-CRISP" -> 1.4f; else -> 1.1f }
        scope.launch {
            val stamp = System.currentTimeMillis()
            val c = File(ctx.cacheDir, "w${stamp}_c.jpg"); val l = File(ctx.cacheDir, "w${stamp}_l.jpg"); val r = File(ctx.cacheDir, "w${stamp}_r.jpg")
            var ok = false
            try {
                if (!pose.start()) { Toast.makeText(ctx, "Máy không có cảm biến xoay để chụp rộng", Toast.LENGTH_SHORT).show(); return@launch }
                wideMsg = "Hướng máy vào giữa cảnh và giữ yên"
                pose.waitSteady(3000)
                if (!capture.shootTo(ctx, c)) return@launch
                previewView.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                val base = pose.heading
                wideMsg = "Xoay chậm sang TRÁI rồi giữ yên"
                if (!pose.waitTurn(base, -1, 24f, 25_000) { wideMsg = "Xoay sang TRÁI: $it°/24° (giữ yên khi đủ)" }) { Toast.makeText(ctx, "Hết giờ, đã huỷ chụp rộng", Toast.LENGTH_SHORT).show(); return@launch }
                if (!capture.shootTo(ctx, l)) return@launch
                previewView.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                wideMsg = "Xoay chậm sang PHẢI rồi giữ yên"
                if (!pose.waitTurn(base, 1, 24f, 30_000) { wideMsg = "Xoay sang PHẢI: $it°/24° (giữ yên khi đủ)" }) { Toast.makeText(ctx, "Hết giờ, đã huỷ chụp rộng", Toast.LENGTH_SHORT).show(); return@launch }
                if (!capture.shootTo(ctx, r)) return@launch
                previewView.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                ok = true
            } finally {
                pose.stop(); wideMsg = ""; busy = false
                if (!ok) { c.delete(); l.delete(); r.delete() }
            }
            val rawUri = withContext(Dispatchers.IO) { saveRaw(ctx, c, stamp) }
            saved++
            thumb = withContext(Dispatchers.Default) { decodeSmall(c, 8) }
            fly = thumb
            progress = 0; working++
            try {
                val st = withContext(Dispatchers.Default) { stitchWide(l, c, r) }
                progress = 40
                val fin = mutex.withLock { withContext(Dispatchers.Default) {
                    val lit = enhance(denoise(st).also { st.recycle() }, strength)
                    progress = 85
                    val a = applyLook(natural(lit), lk, lkK)
                    if (stampNow) stampGlass(a, stampInfo(c, stamp, false, modeNow, lk.name, phoneNow, 0.5f)) else a
                } }
                val pvJob = async(Dispatchers.Default) { withContext(Dispatchers.Default) { decodeSmall(c, 4).fit() } to fin.fit() }
                withContext(Dispatchers.IO) {
                    saveToGallery(ctx, fin, stamp, c)
                    rawUri?.let { removeMedia(ctx, it) }
                }
                val pv = pvJob.await()
                thumb = pv.second; compare = pv
                done++
                if (Build.VERSION.SDK_INT >= 30) previewView.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
            } catch (e: Throwable) {
                Toast.makeText(ctx, "Không ghép được ảnh rộng, ảnh giữa đã được lưu", Toast.LENGTH_SHORT).show()
            } finally {
                working--
                c.delete(); l.delete(); r.delete()
            }
        }
    }

    fun startShot() {
        if (busy || count > 0) return
        scope.launch { count = timer; while (count > 0) { delay(1000); count-- }; if (wide && !front) shootWide() else shoot() }
    }
    SideEffect { Keys.shutter = { if (!showGallery && !showSettings && !showCompare && !liquid) { startShot(); true } else false } }
    DisposableEffect(Unit) { onDispose { Keys.shutter = null } }

    LaunchedEffect(tilt / 3) { Backdrop.light = (if (tilt > 180) tilt - 360 else tilt) * 0.8f }
    val covered by rememberUpdatedState(showGallery || showSettings || showCompare || liquid)
    val lookNow by rememberUpdatedState(if (look == 0) null else LOOKS[look].matrix(lookK))
    LaunchedEffect(covered) {
        if (!covered) feedBackdrop(previewView, { lookNow }) { owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView({ previewView }, Modifier.fillMaxSize())

        // Lớp chạm: vuốt đổi chế độ, chạm để lấy nét
        // Một bộ cử chỉ: chạm = lấy nét, kéo dọc sau khi chạm = chỉnh sáng, vuốt ngang = đổi chế độ, 2 ngón = zoom
        Box(Modifier.fillMaxSize().pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                var dx = 0f; var dy = 0f; var multi = false; var moved = false
                val ev0 = ev; val hadFocus = focusPt != null
                do {
                    val e = awaitPointerEvent()
                    if (e.changes.count { it.pressed } >= 2) {
                        multi = true
                        val st = cam?.cameraInfo?.zoomState?.value
                        zoom = (zoom * e.calculateZoom()).coerceIn(st?.minZoomRatio ?: 1f, st?.maxZoomRatio ?: 1f)
                        pinchAt = System.currentTimeMillis()
                        e.changes.forEach { it.consume() }
                    } else if (!multi) {
                        val c = e.changes.first(); val d = c.positionChange()
                        dx += d.x; dy += d.y
                        if (kotlin.math.abs(dx) > viewConfiguration.touchSlop || kotlin.math.abs(dy) > viewConfiguration.touchSlop) moved = true
                        if (moved && hadFocus && kotlin.math.abs(dy) > kotlin.math.abs(dx)) {
                            ev = (ev0 - dy / 500f).coerceIn(-2f, 2f); focusAt = System.currentTimeMillis(); c.consume()
                        }
                    }
                } while (e.changes.any { it.pressed })
                if (!multi && !moved) {
                    val o = down.position
                    val pt = previewView.meteringPointFactory.createPoint(o.x, o.y)
                    cam?.cameraControl?.startFocusAndMetering(FocusMeteringAction.Builder(pt).build())
                    focusPt = o; ev = 0f; focusAt = System.currentTimeMillis()
                } else if (!multi && kotlin.math.abs(dx) > 120f && kotlin.math.abs(dx) > kotlin.math.abs(dy)) {
                    val next = MODES.indexOf(mode) + if (dx < 0) 1 else -1
                    mode = MODES[next.coerceIn(0, MODES.size - 1)]
                }
            }
        })
        Canvas(Modifier.fillMaxSize()) {
            if (grid) for (i in 1..2) {
                val x = size.width * i / 3f; val y = size.height * i / 3f
                drawLine(Color(0x40FFFFFF), Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                drawLine(Color(0x40FFFFFF), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
            }
        }
        if (grid) LevelLine(tilt)
        focusPt?.let { FocusRing(it) }
        focusPt?.let { p ->
            Text("EV ${if (ev > 0) "+" else ""}${(ev * 10).roundToInt() / 10f}", color = Gold, fontSize = 12.sp,
                modifier = Modifier.offset { androidx.compose.ui.unit.IntOffset((p.x + 46.dp.toPx()).roundToInt(), (p.y - 8.dp.toPx()).roundToInt()) })
        }
        if (showZoom) Text("${(zoom * 10).roundToInt() / 10f}×", Modifier.align(Alignment.Center).graphicsLayer { rotationZ = UiRot.value }
            .glass().padding(horizontal = 16.dp, vertical = 8.dp), color = Gold, fontSize = 16.sp)

        // Thanh trên: flash, hẹn giờ | lưới, cài đặt
        Row(Modifier.fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color(0x8C000000), Color(0x33000000), Color.Transparent)))
            .statusBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp),
            Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBtn({ flash = !flash }, active = flash) { drawBolt(if (flash) Gold else Ice, flash) }
                Box(contentAlignment = Alignment.Center) {
                    IconBtn({ timer = when (timer) { 0 -> 3; 3 -> 10; else -> 0 } }, active = timer > 0) { drawTimer(if (timer == 0) Ice else Gold, timer > 0) }
                    if (timer > 0) Text("$timer", Modifier.graphicsLayer { rotationZ = UiRot.value }.padding(top = 2.dp), color = Gold, fontSize = 9.sp)
                }
                IconBtn({ showStamp = !showStamp; showLooks = false }, active = stampOn) { drawStampIcon(if (stampOn) Gold else Ice) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBtn({ showLooks = !showLooks; showStamp = false }, active = look != 0 || showLooks) { drawLooks(if (look != 0 || showLooks) Gold else Ice) }
                IconBtn({ grid = !grid }, active = grid) { drawGridIcon(if (grid) Gold else Ice) }
                Box {
                    IconBtn({ showSettings = true }) { drawGear(Ice) }
                    if (update != null) Box(Modifier.align(Alignment.TopEnd).size(10.dp).clip(CircleShape).background(Color(0xFFFF453A)))
                }
            }
        }

        // Thanh dưới kiểu iPhone: zoom nổi trên khung ngắm, bảng đen chứa nút chụp và chế độ
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            androidx.compose.animation.AnimatedVisibility(showStamp,
                enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.expandVertically(androidx.compose.animation.core.spring(0.7f, 380f)),
                exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.shrinkVertically()) { Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val names = listOf("Tắt", "Máy thật") + PHONES.map { it.name }
                LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(names.size) { i ->
                        val sel = i == stampSel + 1
                        Text(names[i], color = if (sel) Gold else Color.White, fontSize = 13.sp, maxLines = 1, softWrap = false,
                            fontWeight = if (sel) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Normal,
                            modifier = Modifier.clip(CircleShape).background(if (sel) Color(0x40FFD60A) else Color(0x66000000))
                                .border(1.dp, if (sel) Gold else Color(0x33FFFFFF), CircleShape)
                                .clickable { stampSel = i - 1 }.padding(horizontal = 14.dp, vertical = 8.dp))
                    }
                }
                Spacer(Modifier.height(12.dp))
            } }
            androidx.compose.animation.AnimatedVisibility(showLooks,
                enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.expandVertically(androidx.compose.animation.core.spring(0.7f, 380f)),
                exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.shrinkVertically()) { Column(horizontalAlignment = Alignment.CenterHorizontally) {
                LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(LOOKS.size) { i ->
                        val sel = i == look
                        Column(horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { look = i; lookK = 1f }) {
                            Image(thumbImg ?: swatchImg, null,
                                Modifier.size(58.dp).clip(RoundedCornerShape(14.dp))
                                    .border(if (sel) 2.dp else 1.dp, if (sel) Gold else Color(0x33FFFFFF), RoundedCornerShape(14.dp)),
                                contentScale = ContentScale.Crop,
                                colorFilter = if (LOOKS[i].none) null else ColorFilter.colorMatrix(ColorMatrix(LOOKS[i].matrix(1f))))
                            Spacer(Modifier.height(6.dp))
                            Text(LOOKS[i].name, color = if (sel) Gold else Color(0xCCFFFFFF), fontSize = 11.sp)
                        }
                    }
                }
                if (look != 0) Slider(lookK, { lookK = it }, Modifier.padding(horizontal = 56.dp).height(30.dp),
                    colors = SliderDefaults.colors(thumbColor = Gold, activeTrackColor = Gold, inactiveTrackColor = Color(0x33FFFFFF)))
                Spacer(Modifier.height(12.dp))
            } }
            val zr = cam?.cameraInfo?.zoomState?.value
            val stops = buildList {
                val mn = zr?.minZoomRatio ?: 1f
                if (mn < 0.99f) add(maxOf(0.5f, mn)) else if (!front) add(0.5f)   // máy không có camera góc rộng: 0.5× ảo (ghép 3 ảnh)
                add(1f); add(2f)
                if ((zr?.maxZoomRatio ?: 1f) >= 5f) add(5f)
            }
            GlassSegmented(stops.map { if (it < 1f) ".5" else "${it.toInt()}×" },
                if (wide) 0 else stops.indexOfFirst { kotlin.math.abs(zoom - it) < 0.05f }, 44.dp, bare = true) {
                val z = stops[it]
                if (z < 1f && (zr?.minZoomRatio ?: 1f) >= 0.99f) { wide = true; zoom = 1f } else { wide = false; zoom = z }
            }
            Spacer(Modifier.height(8.dp))
            Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xFF121214), Color.Black)))
                .drawBehind { drawLine(Color(0x1FFFFFFF), Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx()) }
                .navigationBarsPadding().padding(top = 18.dp, bottom = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Shutter(busy || count > 0, night, if (holdN > 0) hold / holdN.toFloat() else 0f) { startShot() }
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    // Chạm: thư viện. Giữ: so sánh trước/sau
                    Box(Modifier.size(48.dp).graphicsLayer { rotationZ = UiRot.value }.clip(CircleShape).background(Panel)
                        .border(1.5.dp, Brush.linearGradient(listOf(Color(0xCCFFFFFF), Color(0x1AFFFFFF), Color(0x80FFFFFF))), CircleShape)
                        .pointerInput(Unit) {
                            detectTapGestures(onLongPress = { if (compare != null) showCompare = true },
                                onTap = { if (working > 0) liquid = true else showGallery = true })
                        }) {
                        thumb?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        if (working > 0) ThumbSpinner()
                    }
                    ModeCarousel(MODES, MODES.indexOf(mode), Modifier.weight(1f).padding(horizontal = 8.dp)) { mode = MODES[it] }
                    IconBtn({ front = !front }, size = 48) { drawFlip(Ice) }
                }
            }
        }

        if (wideMsg.isNotEmpty()) Text(wideMsg, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 64.dp)
            .glass().padding(horizontal = 16.dp, vertical = 9.dp), color = Gold, fontSize = 14.sp)
        if (working > 0 && !liquid) {
            Text("✦ AI đang tinh chỉnh $progress%", Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 160.dp)
                .glass().padding(horizontal = 16.dp, vertical = 9.dp), color = Color.White, fontSize = 13.sp)
        }

        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = blinkA)))
        fly?.let { FlyToThumb(it) { fly = null } }
        Pill(when (stampSel) { -1 -> "Dấu kính lỏng: Tắt"; 0 -> "Dấu máy thật"; else -> PHONES[stampSel - 1].name }, stampSel, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 112.dp))
        Pill("Đã lưu", saved, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 112.dp))
        Pill("Đã hoàn thiện", done, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 112.dp))
        if (holdN > 0) Text("Giữ yên máy · $hold/$holdN", Modifier.align(Alignment.Center).graphicsLayer { rotationZ = UiRot.value }
            .glass().padding(horizontal = 16.dp, vertical = 8.dp), color = Color.White, fontSize = 14.sp)
        if (count > 0) Text("$count", Modifier.align(Alignment.Center).graphicsLayer { rotationZ = UiRot.value }, color = Color.White, fontSize = 88.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Light)

        // Báo có bản mới: nhẹ nhàng, bấm vào để mở trung tâm cập nhật
        update?.let { u ->
            if (!showSettings) Text("Có bản ${u.name} · Cập nhật", color = Color.White, fontSize = 13.sp,
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 64.dp)
                    .glass().clip(CircleShape).clickable { showSettings = true }
                    .padding(horizontal = 14.dp, vertical = 8.dp))
        }

        BackHandler(enabled = liquid) { liquid = false }
        BackHandler(enabled = showGallery || showCompare) { if (showCompare) showCompare = false else showGallery = false }
        if (showCompare) compare?.let { CompareView(it.first, it.second) { showCompare = false } }
        if (showGallery) GalleryView { showGallery = false }
        if (liquid) thumb?.let { LiquidView(it, working > 0) {
            liquid = false
            if (working == 0 && compare != null) showCompare = true
        } }
        BackHandler(enabled = showSettings) { showSettings = false }
        if (showSettings) SettingsScreen(curName, curCode, { update = it }) { showSettings = false }
    }
}

@Composable
fun Shutter(busy: Boolean, night: Boolean = false, prog: Float = 0f, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.9f else 1f, tween(100), label = "shutter")
    val p by animateFloatAsState(prog, tween(250), label = "hold")
    val inner by animateColorAsState(if (busy) Color(0xFFBDBDBD) else if (night) Color(0xFFFFE27A) else Color.White, tween(200), label = "inner")
    Canvas(Modifier.size(80.dp).graphicsLayer { scaleX = s; scaleY = s }
        .clickable(interactionSource = src, indication = null, enabled = !busy, onClick = onClick)) {
        val sw = 3.5.dp.toPx(); val r = size.minDimension / 2
        // quầng sáng mềm quanh nút (vàng khi chụp đêm)
        val halo = if (night) Color(0xFFFFE27A) else Color.White
        drawCircle(Brush.radialGradient(listOf(halo.copy(alpha = if (busy) 0.05f else 0.16f), Color.Transparent), center, r * 1.25f), r * 1.25f, center)
        // vành ngoài: sáng chéo như kính
        drawCircle(Brush.linearGradient(listOf(Color(0xFFFFFFFF), Color(0x66FFFFFF), Color(0xE6FFFFFF)), Offset.Zero, Offset(size.width, size.height)),
            r - sw / 2, style = Stroke(sw))
        if (p > 0f) drawArc(Gold, -90f, 360f * p, false, Offset(sw / 2, sw / 2), Size(size.width - sw, size.height - sw), style = Stroke(sw, cap = StrokeCap.Round))
        // lõi: bóng đổ nhẹ + ngọc trai (sáng ở trên, ấm dần xuống dưới)
        val ir = r - 9.dp.toPx()
        drawCircle(Color(0x33000000), ir, Offset(center.x, center.y + 1.5.dp.toPx()))
        drawCircle(inner, ir)
        drawCircle(Brush.verticalGradient(listOf(Color(0x66FFFFFF), Color.Transparent, Color(0x1A000000)), center.y - ir, center.y + ir), ir)
    }
}

/** Biểu tượng dấu kính lỏng: khung ảnh có thanh kính ở đáy. */
fun DrawScope.drawStampIcon(c: Color) {
    val w = size.width; val h = size.height; val sw = 1.6.dp.toPx()
    drawRoundRect(c, Offset(sw / 2, sw / 2), Size(w - sw, h - sw), androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()), style = Stroke(sw))
    drawRoundRect(c, Offset(w * .16f, h * .62f), Size(w * .68f, h * .2f), androidx.compose.ui.geometry.CornerRadius(h * .1f))
}

fun DrawScope.drawLooks(c: Color) {
    val r = size.width * 0.27f; val sw = 1.6.dp.toPx()
    drawCircle(c, r, Offset(size.width * .5f, size.height * .32f), style = Stroke(sw))
    drawCircle(c, r, Offset(size.width * .32f, size.height * .66f), style = Stroke(sw))
    drawCircle(c, r, Offset(size.width * .68f, size.height * .66f), style = Stroke(sw))
}

fun DrawScope.drawGear(c: Color) {
    val cx = size.width / 2; val cy = size.height / 2; val sw = 1.8.dp.toPx()
    drawCircle(c, size.width * 0.16f, Offset(cx, cy), style = Stroke(sw))
    drawCircle(c, size.width * 0.34f, Offset(cx, cy), style = Stroke(sw))
    for (i in 0 until 8) {
        val a = i * 0.7853982f
        drawLine(c, Offset(cx + cos(a) * size.width * 0.34f, cy + sin(a) * size.width * 0.34f),
            Offset(cx + cos(a) * size.width * 0.5f, cy + sin(a) * size.width * 0.5f), sw * 1.5f, StrokeCap.Round)
    }
}

@Composable
fun IconBtn(onClick: () -> Unit, size: Int = 40, active: Boolean = false, draw: DrawScope.() -> Unit) {
    Box(Modifier.size(size.dp).glass(tint = if (active) Color(0x40FFD60A) else Color.Transparent).clip(CircleShape)
        .clickable(onClick = onClick), Alignment.Center) {
        Canvas(Modifier.size(20.dp).graphicsLayer { rotationZ = UiRot.value }) { draw() }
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
        androidx.compose.animation.core.animate(1f, 0.5f, animationSpec = tween(700)) { v, _ -> frac = v }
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
            drawLine(Color.White, Offset(x, 0f), Offset(x, size.height), 1.5.dp.toPx())
            drawCircle(Color.White, 16.dp.toPx(), Offset(x, size.height / 2))
            drawCircle(Color.Black, 2.dp.toPx(), Offset(x - 6.dp.toPx(), size.height / 2))
            drawCircle(Color.Black, 2.dp.toPx(), Offset(x + 6.dp.toPx(), size.height / 2))
        }
        Text("Trước", color = Ice, fontSize = 13.sp, modifier = Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(24.dp))
        Text("Sau", color = Ice, fontSize = 13.sp, modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(24.dp))
        Box(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(16.dp).size(40.dp).glass().clip(CircleShape)
            .clickable { onClose() }, Alignment.Center) {
            Text("✕", color = Ice, fontSize = 16.sp)
        }
    }
}

fun saveToGallery(ctx: Context, bmp: Bitmap, stamp: Long = System.currentTimeMillis(), exifFrom: File? = null) {
    if (Build.VERSION.SDK_INT < 29) {
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Crisp").apply { mkdirs() }
        val f = File(dir, "Crisp_$stamp.jpg")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 97, it) }
        exifFrom?.let { copyExif(ctx, it, null, f.path) }
        MediaScannerConnection.scanFile(ctx, arrayOf(f.path), arrayOf("image/jpeg"), null)
        return
    }
    val v = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "Crisp_$stamp.jpg")
        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Crisp")
    }
    val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v) ?: return
    ctx.contentResolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.JPEG, 97, it) }
    exifFrom?.let { copyExif(ctx, it, uri, null) }
}

/** Giữ thông tin chụp (ngày giờ, máy, ISO, tốc độ...) cho ảnh đã xử lý. */
fun copyExif(ctx: Context, src: File, uri: Uri?, path: String?) {
    try {
        val a = ExifInterface(src.path)
        val tags = listOf(ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED,
            ExifInterface.TAG_OFFSET_TIME_ORIGINAL, ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL, ExifInterface.TAG_F_NUMBER,
            ExifInterface.TAG_EXPOSURE_TIME, ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, ExifInterface.TAG_FOCAL_LENGTH,
            ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, ExifInterface.TAG_FLASH, ExifInterface.TAG_WHITE_BALANCE)
        fun fill(b: ExifInterface) {
            tags.forEach { t -> a.getAttribute(t)?.let { b.setAttribute(t, it) } }
            b.setAttribute(ExifInterface.TAG_ORIENTATION, "1"); b.setAttribute(ExifInterface.TAG_SOFTWARE, "Crisp")
            b.saveAttributes()
        }
        if (path != null) fill(ExifInterface(path))
        else if (uri != null) ctx.contentResolver.openFileDescriptor(uri, "rw")?.use { fill(ExifInterface(it.fileDescriptor)) }
    } catch (e: Exception) { }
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
    var reload by remember { mutableStateOf(0) }
    LaunchedEffect(reload) { uris = withContext(Dispatchers.IO) { queryImages(ctx) } }
    BackHandler(enabled = open >= 0) { open = -1 }
    Box(Modifier.fillMaxSize().background(Bg).pointerInput(Unit) { detectTapGestures { } }) {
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
                val bmp by produceState<Bitmap?>(null, list[page]) { value = withContext(Dispatchers.IO) { loadSample(ctx, list[page], 1600) } }
                Box(Modifier.fillMaxSize(), Alignment.Center) {
                    bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                }
            }
            GalleryBar(list[pager.currentPage.coerceIn(0, list.size - 1)], Modifier.align(Alignment.BottomCenter)) { reload++ }
        }
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(16.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("Thư viện", color = Color.White, fontSize = 18.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
            Box(Modifier.size(40.dp).glass().clip(CircleShape)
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

/** Chép nguyên file ảnh vừa chụp vào thư viện ngay lập tức (nhanh, không xử lý). Trả về Uri để xoá sau nếu ảnh nâng cấp đã lưu. */
fun saveRaw(ctx: Context, src: File, stamp: Long): Uri? = try {
    if (Build.VERSION.SDK_INT < 29) {
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Crisp").apply { mkdirs() }
        val f = File(dir, "Crisp_${stamp}_goc.jpg")
        src.copyTo(f, overwrite = true)
        MediaScannerConnection.scanFile(ctx, arrayOf(f.path), arrayOf("image/jpeg"), null)
        Uri.fromFile(f)
    } else {
        val v = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "Crisp_${stamp}_goc.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Crisp")
        }
        val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)
        if (uri != null) ctx.contentResolver.openOutputStream(uri)?.use { o -> src.inputStream().use { it.copyTo(o) } }
        uri
    }
} catch (e: Exception) { null }

fun removeMedia(ctx: Context, uri: Uri) {
    try {
        if (uri.scheme == "file") {
            val f = File(uri.path ?: return)
            f.delete(); MediaScannerConnection.scanFile(ctx, arrayOf(f.path), null, null)
        } else ctx.contentResolver.delete(uri, null, null)
    } catch (e: Exception) { }
}

/** Thanh dưới khi xem ảnh: chia sẻ, xoá (bấm 2 lần để xoá). */
@Composable
fun GalleryBar(u: Uri, modifier: Modifier, onDeleted: () -> Unit) {
    val ctx = LocalContext.current
    var arm by remember(u) { mutableStateOf(false) }
    val del = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        if (it.resultCode == android.app.Activity.RESULT_OK) onDeleted()
    }
    LaunchedEffect(arm) { if (arm) { delay(3000); arm = false } }
    Row(modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000))))
        .navigationBarsPadding().padding(horizontal = 24.dp, vertical = 16.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        GBtn("Chia sẻ", Ice) {
            val i = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "image/jpeg"; putExtra(android.content.Intent.EXTRA_STREAM, u); addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            ctx.startActivity(android.content.Intent.createChooser(i, "Chia sẻ ảnh"))
        }
        GBtn(if (arm) "Bấm lần nữa để xoá" else "Xoá", if (arm) Color(0xFFFF453A) else Ice) {
            if (!arm) { arm = true; return@GBtn }
            ThumbCache.c.remove(u)
            try { if (ctx.contentResolver.delete(u, null, null) > 0) onDeleted() }
            catch (e: SecurityException) {
                if (Build.VERSION.SDK_INT >= 30) del.launch(androidx.activity.result.IntentSenderRequest.Builder(
                    MediaStore.createDeleteRequest(ctx.contentResolver, listOf(u)).intentSender).build())
            }
        }
    }
}

@Composable
private fun GBtn(t: String, c: Color, onClick: () -> Unit) {
    Text(t, color = c, fontSize = 14.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
        modifier = Modifier.glass().clip(CircleShape).clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp))
}
