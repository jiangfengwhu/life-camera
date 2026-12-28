package com.lifecamera.app.ui.camera

import android.Manifest
import android.content.pm.PackageManager
import android.util.Range
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.PhotoStorage
import com.lifecamera.app.shaders.DarkroomDevelopShader
import com.lifecamera.app.shaders.MetalFinish
import com.lifecamera.app.shaders.brushedMetalBackground
import com.lifecamera.app.shaders.cottonPaperBackground
import com.lifecamera.app.ui.components.HorizontalKnurledWheel
import com.lifecamera.app.ui.components.IrisShutterOverlay
import com.lifecamera.app.ui.components.VerticalAmberWheel
import com.lifecamera.app.ui.theme.LifeColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Full-screen 3D mechanical camera backplate with directly embedded CameraX PreviewView.
 * Never launches an external camera app.
 */
@Composable
fun CameraBackOverlay(
    openProgress: Float,
    tactile: TactileEngine,
    tiltX: Float,
    tiltY: Float,
    onClose: () -> Unit,
    onPhotoReady: (photoFile: File, note: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var cameraAvailable by remember { mutableStateOf(true) }
    var useFrontCamera by remember { mutableStateOf(false) }

    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }

    var zoomRatio by remember { mutableFloatStateOf(1f) }
    var zoomRange by remember { mutableStateOf(1f..6f) }
    var exposureIndex by remember { mutableIntStateOf(0) }
    var exposureRange by remember { mutableStateOf(-6..6) }
    var exposureStep by remember { mutableFloatStateOf(0.33f) }

    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var noteText by remember { mutableStateOf("") }
    var noteCardOpen by remember { mutableStateOf(false) }
    var isCapturing by remember { mutableStateOf(false) }
    var ejectingPhotoFile by remember { mutableStateOf<File?>(null) }

    val irisClosure = remember { Animatable(0f) }
    val noteFold = remember { Animatable(0f) }
    val shutterPress = remember { Animatable(0f) }
    val printEjectAnim = remember { Animatable(0f) }

    // 拍后物理出片仪式（对标 Pico Cam）：相纸从机身下方出片槽阻尼弹簧滑出，随后自然衔接暗房显影
    fun triggerPhysicalPrintEjection(photoFile: File) {
        scope.launch {
            ejectingPhotoFile = photoFile
            printEjectAnim.snapTo(0f)
            tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.TICK, volume = 0.88f)
            val ejectJob = launch {
                printEjectAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = 0.84f,
                        stiffness = 215f,
                    ),
                )
            }
            delay(430L)
            ejectJob.cancel()
            onPhotoReady(photoFile, noteText.trim())
            delay(140L)
            ejectingPhotoFile = null
            printEjectAnim.snapTo(0f)
            irisClosure.snapTo(0f)
            isCapturing = false
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null && !isCapturing) {
            scope.launch {
                val copied = withContext(Dispatchers.IO) { PhotoStorage.copyFromUri(context, uri) }
                if (copied != null) {
                    isCapturing = true
                    tactile.feedback(MechanicalSound.SHUTTER_CLACK, HapticCue.CLICK)
                    irisClosure.animateTo(1f, spring(stiffness = Spring.StiffnessHigh, dampingRatio = 0.85f))
                    triggerPhysicalPrintEjection(copied)
                }
            }
        }
    }

    // Request camera permission smoothly when camera backplate opens
    LaunchedEffect(openProgress > 0.85f) {
        if (openProgress > 0.85f && !hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // Animate hinged cotton-paper note card
    LaunchedEffect(noteCardOpen) {
        noteFold.animateTo(
            targetValue = if (noteCardOpen) 1f else 0f,
            animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        )
    }

    // Bind CameraX whenever permission, lens selection, or previewView changes
    DisposableEffect(hasCameraPermission, useFrontCamera, previewViewRef) {
        val pv = previewViewRef
        if (!hasCameraPermission || pv == null) {
            return@DisposableEffect onDispose { }
        }

        val providerFuture = ProcessCameraProvider.getInstance(context)
        val executor = ContextCompat.getMainExecutor(context)
        var provider: ProcessCameraProvider? = null

        providerFuture.addListener({
            try {
                provider = providerFuture.get()
                val selector = if (useFrontCamera) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }

                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = pv.surfaceProvider
                }
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .build()

                provider?.unbindAll()
                val cam = provider?.bindToLifecycle(lifecycleOwner, selector, preview, capture)
                if (cam != null) {
                    cameraAvailable = true
                    boundCamera = cam
                    imageCapture = capture

                    val zState = cam.cameraInfo.zoomState.value
                    val minZ = zState?.minZoomRatio ?: 1f
                    val maxZ = (zState?.maxZoomRatio ?: 4f).coerceAtMost(8f)
                    zoomRange = minZ..maxZ
                    zoomRatio = zoomRatio.coerceIn(minZ, maxZ)
                    cam.cameraControl.setZoomRatio(zoomRatio)

                    val expState = cam.cameraInfo.exposureState
                    val range: Range<Int> = expState.exposureCompensationRange
                    exposureRange = range.lower..range.upper
                    exposureStep = expState.exposureCompensationStep.toFloat()
                    exposureIndex = 0
                    if (expState.isExposureCompensationSupported) {
                        cam.cameraControl.setExposureCompensationIndex(0)
                    }
                } else {
                    cameraAvailable = false
                }
            } catch (_: Throwable) {
                cameraAvailable = false
                boundCamera = null
                imageCapture = null
            }
        }, executor)

        onDispose {
            runCatching { provider?.unbindAll() }
            boundCamera = null
        }
    }

    // Clear tap-to-focus reticle after brief display
    LaunchedEffect(focusPoint) {
        if (focusPoint != null) {
            delay(1100)
            focusPoint = null
        }
    }

    val clamped = openProgress.coerceIn(0f, 1f)

    // 系统返回键：优先折起棉纸手记折卡，再触发相机机背逆向拟物收起
    BackHandler(enabled = clamped > 0.05f) {
        when {
            noteCardOpen -> {
                tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.TICK)
                noteCardOpen = false
            }
            !isCapturing && ejectingPhotoFile == null -> {
                tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                onClose()
            }
        }
    }

    val viewfinderShader = remember { DarkroomDevelopShader.createRuntimeShader() }
    val viewfinderBrush = remember(viewfinderShader) { ShaderBrush(viewfinderShader) }
    val grainTransition = rememberInfiniteTransition(label = "film_grain")
    val grainTime by grainTransition.animateFloat(
        initialValue = 0f,
        targetValue = 100f,
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Restart),
        label = "grain_phase",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                // 严格消费全屏机背点击，防止穿透至胡桃木工作台
                detectTapGestures { }
            }
            .graphicsLayer {
                cameraDistance = 16f * density
                val scale = 0.24f + 0.76f * clamped
                scaleX = scale
                scaleY = scale
                translationY = (1f - clamped) * size.height * 0.42f
                rotationX = (1f - clamped) * 26f
            }
            .brushedMetalBackground(
                finish = MetalFinish.OBSIDIAN_STEEL,
                lightOffset = zoomRatio * 0.12f,
                tiltX = tiltX,
                tiltY = tiltY,
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            // Top mechanical control strip: Back/Flip + 3D Titanium Zoom Wheel + Note Card toggle
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MechanicalCircleButton(
                        label = "返回",
                        onClick = {
                            tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                            onClose()
                        },
                    )
                    MechanicalCircleButton(
                        label = "翻转",
                        onClick = {
                            tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK)
                            useFrontCamera = !useFrontCamera
                        },
                    )
                }

                HorizontalKnurledWheel(
                    value = zoomRatio,
                    valueRange = zoomRange,
                    onValueChange = { nextZoom ->
                        zoomRatio = nextZoom
                        boundCamera?.cameraControl?.setZoomRatio(nextZoom)
                    },
                    onDetentTick = {
                        tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.55f)
                    },
                    tiltX = tiltX,
                    tiltY = tiltY,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp)
                        .height(44.dp),
                )

                MechanicalCircleButton(
                    label = "手记",
                    highlighted = noteCardOpen || noteText.isNotBlank(),
                    onClick = {
                        tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.CLICK, volume = 0.7f)
                        noteCardOpen = !noteCardOpen
                    },
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Recessed optical viewfinder with live CameraX PreviewView + AGSL film veil + 8-blade iris
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .shadow(4.dp, RoundedCornerShape(14.dp))
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF0A0A0C))
                    .border(
                        width = 2.dp,
                        brush = Brush.verticalGradient(
                            colors = listOf(Color(0xFF050507), Color(0xFF393D46))
                        ),
                        shape = RoundedCornerShape(14.dp),
                    )
            ) {
                if (hasCameraPermission && cameraAvailable) {
                    AndroidView(
                        factory = { ctx ->
                            PreviewView(ctx).apply {
                                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                                scaleType = PreviewView.ScaleType.FILL_CENTER
                                previewViewRef = this
                            }
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(boundCamera) {
                                detectTapGestures { offset ->
                                    focusPoint = offset
                                    tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.45f)
                                    val pv = previewViewRef ?: return@detectTapGestures
                                    val point = pv.meteringPointFactory.createPoint(offset.x, offset.y)
                                    val action = FocusMeteringAction.Builder(point)
                                        .setAutoCancelDuration(3, TimeUnit.SECONDS)
                                        .build()
                                    boundCamera?.cameraControl?.startFocusAndMetering(action)
                                }
                            },
                    )
                } else {
                    // Graceful frosted darkroom empty-lens fallback (no crash without camera/permission)
                    FrostedEmptyLensFallback(
                        hasPermission = hasCameraPermission,
                        onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                        onOpenGallery = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                    )
                }

                // AGSL silver-halide film grain + optical vignette + exposure shift
                Canvas(modifier = Modifier.fillMaxSize()) {
                    viewfinderShader.setFloatUniform(
                        "uResolution",
                        size.width.coerceAtLeast(1f),
                        size.height.coerceAtLeast(1f),
                    )
                    viewfinderShader.setFloatUniform("uTime", grainTime)
                    viewfinderShader.setFloatUniform("uProgress", 1f)
                    viewfinderShader.setFloatUniform("uExposure", exposureIndex * exposureStep)
                    viewfinderShader.setFloatUniform("uMode", 0f)
                    drawRect(brush = viewfinderBrush)

                    // Subtle rule-of-thirds optical hairlines
                    val gridColor = Color.White.copy(alpha = 0.14f)
                    val w3 = size.width / 3f
                    val h3 = size.height / 3f
                    drawLine(gridColor, Offset(w3, 0f), Offset(w3, size.height), 1f)
                    drawLine(gridColor, Offset(w3 * 2f, 0f), Offset(w3 * 2f, size.height), 1f)
                    drawLine(gridColor, Offset(0f, h3), Offset(size.width, h3), 1f)
                    drawLine(gridColor, Offset(0f, h3 * 2f), Offset(size.width, h3 * 2f), 1f)

                    // Tap-to-focus brass reticle
                    focusPoint?.let { fp ->
                        val r = 24.dp.toPx()
                        drawCircle(
                            color = LifeColors.BrassBright,
                            radius = r,
                            center = fp,
                            style = Stroke(width = 1.5.dp.toPx()),
                        )
                        drawCircle(
                            color = LifeColors.BrassBright,
                            radius = 2.5.dp.toPx(),
                            center = fp,
                        )
                    }
                }

                // 3D folded cotton-paper note card (hinges down from top of viewfinder)
                if (noteFold.value > 0.02f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .padding(14.dp)
                            .graphicsLayer {
                                cameraDistance = 12f * density
                                transformOrigin = TransformOrigin(0.5f, 0f)
                                rotationX = (1f - noteFold.value) * -95f
                            }
                            .shadow(14.dp, RoundedCornerShape(4.dp))
                            .clip(RoundedCornerShape(4.dp))
                            .cottonPaperBackground(tiltX = tiltX, tiltY = tiltY, warmth = 0.48f, deboss = 0.85f)
                            .border(1.dp, LifeColors.CottonPaperEdge, RoundedCornerShape(4.dp))
                            .pointerInput(Unit) {
                                detectTapGestures { }
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Column {
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = "手记",
                                    color = LifeColors.InkMuted,
                                    fontSize = 12.sp,
                                )
                                Text(
                                    text = "收起",
                                    color = LifeColors.BrassDark,
                                    fontSize = 12.sp,
                                    modifier = Modifier.pointerInput(Unit) {
                                        detectTapGestures {
                                            tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.TICK)
                                            noteCardOpen = false
                                        }
                                    },
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            BasicTextField(
                                value = noteText,
                                onValueChange = { if (it.length <= 60) noteText = it },
                                textStyle = TextStyle(
                                    color = LifeColors.InkCharcoal,
                                    fontFamily = FontFamily.Serif,
                                    fontSize = 15.sp,
                                ),
                                cursorBrush = SolidColor(LifeColors.BrassDark),
                                singleLine = true,
                                decorationBox = { inner ->
                                    Box {
                                        if (noteText.isEmpty()) {
                                            Text(
                                                text = "记下此刻的一句话",
                                                color = LifeColors.InkMuted.copy(alpha = 0.65f),
                                                fontFamily = FontFamily.Serif,
                                                fontSize = 15.sp,
                                            )
                                        }
                                        inner()
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                // 8-blade mechanical iris shutter
                IrisShutterOverlay(
                    closure = irisClosure.value,
                    modifier = Modifier.fillMaxSize(),
                )

                // 机身下方出片槽与物理滑出银盐相纸（对标 Pico Cam）
                val ejectFile = ejectingPhotoFile
                if (ejectFile != null) {
                    PhysicalPrintEjectionSlot(
                        photoFile = ejectFile,
                        note = noteText.trim(),
                        ejectProgress = printEjectAnim.value,
                        tiltX = tiltX,
                        tiltY = tiltY,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth(),
                    )
                }
            }

            // Technical micro-readout strip (zoom & EV)
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
            ) {
                Text(
                    text = String.format(Locale.US, "%.1f×", zoomRatio),
                    color = LifeColors.WarmIvoryMuted,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                )
                val evVal = exposureIndex * exposureStep
                Text(
                    text = String.format(Locale.US, "EV %+.1f", evVal),
                    color = if (exposureIndex != 0) LifeColors.AmberWheel else LifeColors.WarmIvoryMuted,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                )
            }

            // Bottom mechanical control deck: Gallery + Physical Shutter + Amber EV Wheel
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
            ) {
                // Bottom-left: System Photo Picker button
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(width = 64.dp, height = 74.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .brushedMetalBackground(
                            finish = MetalFinish.GUNMETAL_TITANIUM,
                            tiltX = tiltX,
                            tiltY = tiltY,
                        )
                        .border(1.dp, Color(0xFF474C57), RoundedCornerShape(14.dp))
                        .pointerInput(Unit) {
                            detectTapGestures {
                                tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.CLICK)
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                        }
                ) {
                    Text(
                        text = "相册",
                        color = LifeColors.WarmIvory,
                        fontSize = 13.sp,
                        letterSpacing = 1.sp,
                    )
                }

                // Center: Machined physical shutter button
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(84.dp)
                        .graphicsLayer {
                            val s = 1f - shutterPress.value * 0.08f
                            scaleX = s
                            scaleY = s
                        }
                        .shadow(12.dp, CircleShape)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(Color(0xFF9EA4B0), Color(0xFF343840), Color(0xFF6B707B))
                            )
                        )
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(Color(0xFFF3EFE7), Color(0xFFC8C2B8))
                            )
                        )
                        .border(1.5.dp, Color(0xFF22252A), CircleShape)
                        .pointerInput(imageCapture, isCapturing) {
                            detectTapGestures(
                                onPress = {
                                    scope.launch {
                                        shutterPress.animateTo(1f, spring(stiffness = Spring.StiffnessHigh))
                                    }
                                    val released = tryAwaitRelease()
                                    scope.launch {
                                        shutterPress.animateTo(0f, spring(stiffness = Spring.StiffnessMedium))
                                    }
                                    if (released && !isCapturing) {
                                        val capture = imageCapture
                                        if (capture != null && hasCameraPermission && cameraAvailable) {
                                            isCapturing = true
                                            tactile.feedback(MechanicalSound.SHUTTER_CLACK, HapticCue.HEAVY_THUD)
                                            scope.launch {
                                                irisClosure.animateTo(
                                                    1f,
                                                    spring(stiffness = Spring.StiffnessHigh, dampingRatio = 0.85f),
                                                )
                                            }
                                            val outFile = PhotoStorage.createCaptureFile(context)
                                            val outputOptions = ImageCapture.OutputFileOptions.Builder(outFile).build()
                                            capture.takePicture(
                                                outputOptions,
                                                ContextCompat.getMainExecutor(context),
                                                object : ImageCapture.OnImageSavedCallback {
                                                    override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                                                        triggerPhysicalPrintEjection(outFile)
                                                    }

                                                    override fun onError(exception: ImageCaptureException) {
                                                        isCapturing = false
                                                        scope.launch {
                                                            irisClosure.animateTo(0f, spring())
                                                        }
                                                    }
                                                },
                                            )
                                        } else {
                                            // If camera unavailable, open Photo Picker gracefully
                                            tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.CLICK)
                                            photoPickerLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        }
                                    }
                                }
                            )
                        }
                ) {
                    // Precision engraved shutter crosshair
                    Canvas(modifier = Modifier.size(22.dp)) {
                        val c = Color(0xFF47433D)
                        drawLine(c, Offset(size.width * 0.5f, 0f), Offset(size.width * 0.5f, size.height), 1.5.dp.toPx())
                        drawLine(c, Offset(0f, size.height * 0.5f), Offset(size.width, size.height * 0.5f), 1.5.dp.toPx())
                    }
                }

                // Bottom-right: Vertical 3D amber knurled exposure wheel
                VerticalAmberWheel(
                    index = exposureIndex,
                    indexRange = exposureRange,
                    onIndexChange = { nextEv ->
                        exposureIndex = nextEv
                        val cam = boundCamera
                        if (cam != null && cam.cameraInfo.exposureState.isExposureCompensationSupported) {
                            cam.cameraControl.setExposureCompensationIndex(nextEv)
                        }
                    },
                    onDetentTick = {
                        tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.58f, rate = 1.12f)
                    },
                    modifier = Modifier
                        .width(44.dp)
                        .height(82.dp),
                )
            }
        }
    }
}

@Composable
private fun MechanicalCircleButton(
    label: String,
    onClick: () -> Unit,
    highlighted: Boolean = false,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(44.dp)
            .shadow(4.dp, CircleShape)
            .clip(CircleShape)
            .background(
                if (highlighted) {
                    Brush.verticalGradient(listOf(LifeColors.BrassBright, LifeColors.BrassDark))
                } else {
                    Brush.verticalGradient(listOf(Color(0xFF2D3038), Color(0xFF17191D)))
                }
            )
            .border(
                width = 1.dp,
                color = if (highlighted) Color(0xFFF3D99E) else Color(0xFF454954),
                shape = CircleShape,
            )
            .pointerInput(onClick) {
                detectTapGestures(onTap = { onClick() })
            }
    ) {
        Text(
            text = label,
            color = if (highlighted) Color(0xFF1D1307) else LifeColors.WarmIvory,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun FrostedEmptyLensFallback(
    hasPermission: Boolean,
    onRequestPermission: () -> Unit,
    onOpenGallery: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0xFF2A1816), Color(0xFF110C0B))
                )
            )
            .padding(24.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = if (!hasPermission) "未授予相机权限" else "当前设备无可用镜头",
                color = LifeColors.WarmIvory,
                fontFamily = FontFamily.Serif,
                fontSize = 16.sp,
            )
            Text(
                text = "可从相册选取照片进入暗房",
                color = LifeColors.WarmIvoryMuted,
                fontSize = 13.sp,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!hasPermission) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF2E221A))
                            .border(1.dp, LifeColors.BrassMid, RoundedCornerShape(8.dp))
                            .pointerInput(Unit) { detectTapGestures { onRequestPermission() } }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Text(text = "开启相机", color = LifeColors.BrassBright, fontSize = 13.sp)
                    }
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF25282E))
                        .border(1.dp, Color(0xFF4B505C), RoundedCornerShape(8.dp))
                        .pointerInput(Unit) { detectTapGestures { onOpenGallery() } }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Text(text = "相册", color = LifeColors.WarmIvory, fontSize = 13.sp)
                }
            }
        }
    }
}

/**
 * 拍后物理出片槽（对标 iOS Pico Cam）：
 * 顶部深邃钛金槽口 + 压暗接触影，银盐棉纸相片沿纵向阻尼弹簧曲线顺滑推出。
 */
@Composable
private fun PhysicalPrintEjectionSlot(
    photoFile: File,
    note: String,
    ejectProgress: Float,
    tiltX: Float,
    tiltY: Float,
    modifier: Modifier = Modifier,
) {
    val clamped = ejectProgress.coerceIn(0f, 1.12f)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.padding(bottom = 10.dp),
    ) {
        // 机身下沿实体出片槽口
        Box(
            modifier = Modifier
                .widthIn(max = 264.dp)
                .fillMaxWidth(0.76f)
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(Color(0xFF050507))
                .border(1.dp, Color(0xFF3E424C), RoundedCornerShape(5.dp)),
        )

        // 槽口下方裁切视窗：相纸从上方槽口内连续滑出
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .widthIn(max = 252.dp)
                .fillMaxWidth(0.72f)
                .height(216.dp)
                .clipToBounds(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.84f)
                    .graphicsLayer {
                        // 从槽口隐藏位置（-size.height * 0.96f）平滑推出至底部展示位
                        translationY = (-0.96f + clamped * 0.98f) * size.height
                    }
                    .shadow(16.dp, RoundedCornerShape(bottomStart = 4.dp, bottomEnd = 4.dp))
                    .clip(RoundedCornerShape(bottomStart = 4.dp, bottomEnd = 4.dp))
                    .cottonPaperBackground(tiltX = tiltX, tiltY = tiltY, warmth = 0.44f, deboss = 0.9f)
                    .border(1.dp, LifeColors.CottonPaperEdge, RoundedCornerShape(bottomStart = 4.dp, bottomEnd = 4.dp))
                    .padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color(0xFF1A0A09)),
                ) {
                    AsyncImage(
                        model = photoFile,
                        contentDescription = "出片相纸",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    // 刚出片时的未完全显影暗红雾面
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF280B09).copy(alpha = 0.58f)),
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = note.ifBlank { "暗房出片" },
                    color = LifeColors.InkMuted,
                    fontFamily = FontFamily.Serif,
                    fontSize = 11.sp,
                    maxLines = 1,
                )
            }

            // 槽口正下方的压暗接触阴影，强化纸张从机壳缝隙穿出的立体感
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(16.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent),
                        )
                    ),
            )
        }
    }
}
