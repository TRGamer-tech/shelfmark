package ch.schmidtbit.shelfmark.ui.camera

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Rect
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.TorchState
import androidx.camera.core.UseCase
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.doOnLayout
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.ui.paper.AtTheSides
import ch.schmidtbit.shelfmark.ui.paper.Print
import ch.schmidtbit.shelfmark.ui.paper.Ribbon
import ch.schmidtbit.shelfmark.ui.paper.Slip
import ch.schmidtbit.shelfmark.ui.paper.StatusSigns
import ch.schmidtbit.shelfmark.ui.paper.Tacked
import ch.schmidtbit.shelfmark.ui.paper.TurningPages
import ch.schmidtbit.shelfmark.ui.paper.Word
import ch.schmidtbit.shelfmark.ui.paper.inks
import ch.schmidtbit.shelfmark.util.BarcodeDecoder
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.delay

/** An answer that comes sooner than this was given by nobody: Android has stopped asking and says no by itself. */
private const val NOBODY_ASKED_MS = 400L

/**
 * Shows [content] once the camera permission is granted, and asks for it otherwise. Android asks twice at most. After that only the
 * settings of the phone can change the answer, so the slip says so and its word leads there. It lies in the middle of what is left of
 * the page between [above] and [below], and can be scrolled where that is too little.
 */
@Composable
fun WithCameraPermission(above: Dp = 0.dp, below: Dp = 120.dp, content: @Composable () -> Unit) {
    val context = LocalContext.current
    fun allowed() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    fun openSettings() { runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))) } }
    var granted by remember { mutableStateOf(allowed()) }
    // By itself the page asks once, and not again when the phone is turned: that would use up the second time.
    var asked by rememberSaveable { mutableStateOf(false) }
    var refused by rememberSaveable { mutableStateOf(false) }
    val asking = remember { object { var since = 0L; var tapped = false } }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { yes ->
        granted = yes
        refused = !yes && SystemClock.elapsedRealtime() - asking.since < NOBODY_ASKED_MS
        // Whoever tapped the word gets somewhere with it.
        if (refused && asking.tapped) openSettings()
    }
    fun ask(tapped: Boolean) {
        asking.since = SystemClock.elapsedRealtime()
        asking.tapped = tapped
        launcher.launch(Manifest.permission.CAMERA)
    }
    LaunchedEffect(Unit) {
        if (!granted && !asked) {
            asked = true
            ask(tapped = false)
        }
    }
    // Back from the settings of the phone the answer may be another one.
    LifecycleResumeEffect(Unit) {
        granted = allowed()
        onPauseOrDispose { }
    }
    if (granted) {
        content()
    } else {
        Box(Modifier.fillMaxSize().padding(top = above, bottom = below), contentAlignment = Alignment.Center) {
            Box(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 14.dp)) {
                Slip(Modifier.widthIn(max = 340.dp), tack = Tacked.MIDDLE, padding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 8.dp)) {
                    Column {
                        Text(stringResource(if (refused) R.string.camera_permission_refused else R.string.camera_permission_text), style = MaterialTheme.typography.bodyLarge)
                        Word(onClick = { if (refused) openSettings() else ask(tapped = true) }, modifier = Modifier.align(Alignment.End).offset(x = 8.dp).testTag("allowCamera")) {
                            Text(stringResource(if (refused) R.string.camera_permission_settings else R.string.camera_permission_grant))
                        }
                    }
                }
            }
        }
    }
}

/**
 * A page that is filled by what the camera sees. On it lie the ribbon, a slip with the [hint] what to do and what belongs [beside] it, and at the lower edge
 * the [slips]. The [picture] is only asked for once the camera may be used, and the slips are told whether there is one to be seen.
 * Without one there is more to read, and to tap: then the slips take half of the page at most, and what asks for the camera has the rest.
 */
@Composable
fun PicturePage(hint: String, onBack: () -> Unit, beside: (@Composable () -> Unit)? = null, picture: @Composable BoxScope.() -> Unit, slips: @Composable ColumnScope.(seen: Boolean) -> Unit) {
    StatusSigns(dark = true, darkWood = true)
    var seen by remember { mutableStateOf(false) }
    val above = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // So much of the page the slips at its lower edge take up, by the letters somebody reads in.
    var low by remember { mutableIntStateOf(0) }
    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        WithCameraPermission(above + UNDER_THE_RIBBON, with(LocalDensity.current) { low.toDp() }) {
            SideEffect { seen = true }
            Box(Modifier.fillMaxSize(), content = picture)
        }
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(AtTheSides)) {
            val half = maxHeight / 2
            // What to do with the picture, as soon as there is one.
            if (seen) Slip(Modifier.align(Alignment.TopCenter).padding(start = 62.dp, top = above + 14.dp, end = 14.dp).widthIn(max = 420.dp).fillMaxWidth()) {
                Row(Modifier.heightIn(min = 48.dp).padding(start = 16.dp, end = if (beside == null) 16.dp else 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(hint, Modifier.weight(1f).padding(vertical = 8.dp), style = Print(16f, 20f))
                    beside?.invoke()
                }
            }
            Ribbon(onBack, Modifier.offset(x = 4.dp, y = above))
            Column(
                Modifier.align(Alignment.BottomCenter).widthIn(max = 480.dp).fillMaxWidth().onSizeChanged { low = it.height }.navigationBarsPadding().imePadding()
                    .then(if (seen) Modifier else Modifier.heightIn(max = half).verticalScroll(scroll)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally,
            ) { slips(seen) }
        }
    }
}

/** So far down the ribbon at the upper edge reaches. */
private val UNDER_THE_RIBBON = 60.dp

/** Switches the light of the camera on and off. It stands beside the hint of a page that shows what the camera sees. */
@Composable
fun LightSwitch(on: Boolean, onChange: (Boolean) -> Unit) = IconToggleButton(on, onChange, Modifier.testTag("torch")) {
    Icon(if (on) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff, contentDescription = stringResource(R.string.scan_torch), tint = inks().cardHead)
}

/**
 * Live camera picture, optionally feeding frames to an [analyzer] and/or an [imageCapture]. With a capture a tap says what has to be sharp,
 * and the photo knows which part of it the screen shows. A device without a camera at its back uses the one it has; where none can be used
 * the picture says so. [onLight] is told whether the camera has a light to switch on.
 */
@Composable
fun CameraPreview(
    modifier: Modifier = Modifier,
    torch: Boolean = false,
    analyzer: ImageAnalysis.Analyzer? = null,
    imageCapture: ImageCapture? = null,
    onLight: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    val executor = remember { Executors.newSingleThreadExecutor() }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var none by remember { mutableStateOf(false) }
    val light by rememberUpdatedState(onLight)

    DisposableEffect(lifecycleOwner, analyzer, imageCapture) {
        val future = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        var gone = false
        future.addListener({
            val p = runCatching { future.get() }.onFailure { none = true }.getOrNull() ?: return@addListener
            provider = p
            val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
            val useCases = mutableListOf<UseCase>(preview)
            if (analyzer != null) {
                useCases += ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also { it.setAnalyzer(executor, analyzer) }
            }
            if (imageCapture != null) useCases += imageCapture
            fun bind() = runCatching {
                // Whoever left the page meanwhile does not want to be filmed any longer.
                if (gone) return@runCatching
                p.unbindAll()
                val together = UseCaseGroup.Builder().apply { useCases.forEach(::addUseCase) }
                // A photo holds a good deal more than a tall screen shows of it: the other page of the book, for instance.
                if (imageCapture != null) previewView.viewPort?.let(together::setViewPort)
                val which = if (p.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) CameraSelector.DEFAULT_BACK_CAMERA else p.availableCameraInfos.first().cameraSelector
                camera = p.bindToLifecycle(lifecycleOwner, which, together.build()).also { light(it.cameraInfo.hasFlashUnit()) }
                none = false
            }.onFailure { none = true }
            // Which part that is can only be said once the picture has its size.
            previewView.doOnLayout { it.post { bind() } }
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            gone = true
            provider?.unbindAll()
        }
    }
    DisposableEffect(Unit) { onDispose { executor.shutdown() } }
    // The light goes out with the page, when another app comes in front of it. The switch still says that it is on, so it is switched on again on the way back, as soon as
    // the camera listens.
    var awake by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        awake++
        onPauseOrDispose { }
    }
    LaunchedEffect(camera, torch, awake) {
        val lamp = camera?.takeIf { it.cameraInfo.hasFlashUnit() } ?: return@LaunchedEffect
        repeat(4) {
            lamp.cameraControl.enableTorch(torch)
            delay(400)
            if (lamp.cameraInfo.torchState.value == (if (torch) TorchState.ON else TorchState.OFF)) return@LaunchedEffect
        }
    }

    var touch by remember { mutableStateOf<Touch?>(null) }
    Box(modifier) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
        if (none) Slip(Modifier.align(Alignment.Center).padding(start = 24.dp, end = 24.dp, bottom = 120.dp).widthIn(max = 340.dp), tack = Tacked.MIDDLE, padding = PaddingValues(20.dp)) {
            Text(stringResource(R.string.camera_none), style = MaterialTheme.typography.bodyLarge)
        }
        if (imageCapture != null) {
            Box(
                Modifier.matchParentSize().pointerInput(camera) {
                    detectTapGestures { at ->
                        val now = Touch(at)
                        touch = now
                        camera?.sharpAt(previewView, at) { sharp -> if (touch === now) touch = Touch(at, sharp) }
                    }
                },
            )
            touch?.let { FocusRing(it) { touch = null } }
        }
    }
}

/** Where the reader tapped to have it sharp. [sharp] is null as long as the camera is at it. */
internal class Touch(val at: Offset, val sharp: Boolean? = null)

private fun Camera.sharpAt(view: PreviewView, at: Offset, onDone: (Boolean) -> Unit) {
    val there = FocusMeteringAction.Builder(view.meteringPointFactory.createPoint(at.x, at.y)).setAutoCancelDuration(6, TimeUnit.SECONDS).build()
    val answer = runCatching { cameraControl.startFocusAndMetering(there) }.getOrNull() ?: return onDone(false)
    answer.addListener({ onDone(runCatching { answer.get().isFocusSuccessful }.getOrDefault(false)) }, ContextCompat.getMainExecutor(view.context))
}

/** A ring of brass that closes around the place while the camera looks for it, and goes once it has it. */
@Composable
internal fun FocusRing(touch: Touch, onGone: () -> Unit) {
    val size = remember(touch.at) { Animatable(1.45f) }
    LaunchedEffect(touch.at) { size.animateTo(1f, tween(260)) }
    LaunchedEffect(touch) {
        delay(if (touch.sharp == null) 4_000 else 700)
        onGone()
    }
    Canvas(Modifier.fillMaxSize().testTag("focusRing")) {
        val radius = 34.dp.toPx() * size.value
        // Dark below bright, to be seen on paper as well as on a dark table.
        drawCircle(Color.Black.copy(alpha = 0.35f), radius, touch.at, style = Stroke(5.dp.toPx()))
        drawCircle(if (touch.sharp == false) Color(0xFFB9AFA0) else Color(0xFFE3BE72), radius, touch.at, style = Stroke(2.5.dp.toPx()))
    }
}

/** Hands every ISBN barcode it sees to [onIsbn], on the main thread. */
class IsbnAnalyzer(private val onIsbn: (String) -> Unit) : ImageAnalysis.Analyzer {
    private val main = Handler(Looper.getMainLooper())
    private var buffer = ByteArray(0)

    override fun analyze(image: ImageProxy) {
        image.use {
            val plane = it.planes.firstOrNull() ?: return
            val width = it.width
            val height = it.height
            if (buffer.size != width * height) buffer = ByteArray(width * height)
            val source = plane.buffer
            val rowStride = plane.rowStride
            // The row stride can be wider than the picture, so rows are copied one at a time.
            for (row in 0 until height) {
                source.position(row * rowStride)
                source.get(buffer, row * width, minOf(width, source.remaining()))
            }
            BarcodeDecoder.decodeIsbn(buffer, width, height)?.let { isbn -> main.post { onIsbn(isbn) } }
        }
    }
}

/** Twelve megapixels show every hair of a letter. Some cameras offer five times as many, and those do not fit into the memory. */
private val PAGE_SIZE = Size(4032, 3024)

/** A cover is stored with a thousand pixels along its longer side, so this is more than enough for it. */
val COVER_SIZE = Size(2048, 1536)

/** Full screen camera with a shutter button. Delivers the photo upright as a bitmap of about the given [size], and of it only what the screen showed. */
@Composable
fun PhotoCapture(hint: String, size: Size = PAGE_SIZE, onCaptured: (Bitmap) -> Unit, onClose: () -> Unit) {
    val capture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(ResolutionStrategy(size, ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build())
            .build()
    }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var torch by rememberSaveable { mutableStateOf(false) }
    var lit by rememberSaveable { mutableStateOf(true) }
    val main = remember { Handler(Looper.getMainLooper()) }
    // Whoever closed the camera while a photo was on its way does not want it any more.
    val page = remember { object { var open = true } }
    DisposableEffect(Unit) { onDispose { page.open = false } }
    // A camera that never answers must not keep the button for itself.
    LaunchedEffect(busy) {
        if (busy) {
            delay(15_000)
            busy = false
        }
    }
    PicturePage(
        hint, onClose,
        beside = if (lit) ({ LightSwitch(torch) { torch = it } }) else null,
        picture = { CameraPreview(Modifier.fillMaxSize(), torch = torch, imageCapture = capture, onLight = { lit = it }) },
    ) { seen ->
        // Without a picture there is nothing to press it for.
        if (!seen) return@PicturePage
        if (failed && !busy) Slip(Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("photoFailed"), padding = PaddingValues(horizontal = 16.dp, vertical = 11.dp)) {
            Text(stringResource(R.string.camera_photo_failed), style = Print(16f, 20f))
        }
        if (busy) TurningPages(Modifier.padding(bottom = 34.dp), wide = 72.dp)
        else FilledIconButton(
            onClick = {
                busy = true
                failed = false
                fun done(photo: Bitmap?) = main.post {
                    if (!page.open) return@post
                    busy = false
                    if (photo == null) failed = true else onCaptured(photo)
                }
                capture.takePicture(
                    // Twelve megapixels are unpacked, cut and turned away from the thread that draws: that takes up to a second.
                    Dispatchers.Default.asExecutor(),
                    object : ImageCapture.OnImageCapturedCallback() {
                        override fun onCaptureSuccess(image: ImageProxy) {
                            done(runCatching { image.use { it.toBitmap().thenWithout { seen(it.cropRect, it.width, it.height) }.thenWithout { rotated(it.imageInfo.rotationDegrees) } } }.getOrNull())
                        }

                        override fun onError(exception: ImageCaptureException) {
                            done(null)
                        }
                    },
                )
            },
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White),
            modifier = Modifier.padding(bottom = 14.dp).size(72.dp).semantics { contentDescription = hint }.testTag("shutter"),
        ) {
            Box(Modifier.size(56.dp).clip(CircleShape).background(Color(0xFFDDDDDD)))
        }
    }
}

/** What [step] makes of this picture, which is not needed after it and gives its memory back. Three of them at once are 150 MB. */
private inline fun Bitmap.thenWithout(step: Bitmap.() -> Bitmap): Bitmap = step().also { if (it !== this) recycle() }

/** The [part] of the photo that the screen showed. A photo that was cut already, or came in another size than [wide] by [high], is left alone. */
internal fun Bitmap.seen(part: Rect, wide: Int, high: Int): Bitmap {
    val whole = Rect(0, 0, width, height)
    if (width != wide || height != high || part.isEmpty || part == whole || !whole.contains(part)) return this
    return Bitmap.createBitmap(this, part.left, part.top, part.width(), part.height())
}

private fun Bitmap.rotated(degrees: Int): Bitmap =
    if (degrees == 0) this else Bitmap.createBitmap(this, 0, 0, width, height, Matrix().apply { postRotate(degrees.toFloat()) }, true)
