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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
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
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * 3D 机械相机机背浮层（对标 Pico Cam + Teenage Engineering 75-15-10 工业设计法则）：
 * - 75% 极净哑光暖白阳极氧化铝机身 (#F4F2ED)
 * - 20% 深邃光学黑边框 (#141517, 22.dp 圆角内倒角) 包裹实时 CameraX PreviewView
 * - 10% 唯一视觉高潮：78dp 电光爱马仕橙 (#FF4D1A) 立体实体快门键 + 瓷白精密外环
 * - 保留 8 叶片机械光圈与拍后 PhysicalPrintEjectionSlot 物理出片动画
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

    // 拍后物理出片仪式（对标 Pico Cam）：相纸从机身下方出片槽阻尼弹簧滑出，随后自然衔接显影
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

    // 机背打开后平滑请求相机权限
    LaunchedEffect(openProgress > 0.85f) {
        if (openProgress > 0.85f && !hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // 折卡式棉纸手记 3D 铰链展开
    LaunchedEffect(noteCardOpen) {
        noteFold.animateTo(
            targetValue = if (noteCardOpen) 1f else 0f,
            animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        )
    }

    // 绑定 CameraX 实时预览与拍照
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

    // 对焦准星自动淡去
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
                // 严格消费全屏机背点击，防止穿透至画廊工作台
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
                finish = MetalFinish.CREAM_ANODIZED,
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
            // 顶部精密机械条：纯白圆形机械键 + 哑光银灰铝制滚花变焦轮 + 手记键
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
                        .height(42.dp),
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

            Spacer(modifier = Modifier.height(14.dp))

            // 中央取景框（20%）：深邃光学黑边框 (#141517, 22.dp 圆角 + 精细内倒角) 包裹实时 CameraX PreviewView
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .shadow(
                        elevation = 10.dp,
                        shape = RoundedCornerShape(22.dp),
                        ambientColor = LifeColors.OpticalBlack.copy(alpha = 0.25f),
                        spotColor = LifeColors.OpticalBlack.copy(alpha = 0.25f),
                    )
                    .clip(RoundedCornerShape(22.dp))
                    .background(LifeColors.OpticalBlack)
                    .border(
                        width = 1.2.dp,
                        brush = Brush.verticalGradient(
                            colors = listOf(Color(0xFF333539), Color(0xFF0A0B0C))
                        ),
                        shape = RoundedCornerShape(22.dp),
                    )
                    .padding(7.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF0E0F11))
                        .border(
                            width = 0.8.dp,
                            color = Color.White.copy(alpha = 0.08f),
                            shape = RoundedCornerShape(16.dp),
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
                        // 无镜头或未授权时的深邃光学磨砂空镜回退
                        OpticalEmptyLensFallback(
                            hasPermission = hasCameraPermission,
                            onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                            onOpenGallery = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                        )
                    }

                    // AGSL 胶片微颗粒 + 光学暗角 + 三分构图线 + 对焦准星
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

                        val gridColor = Color.White.copy(alpha = 0.14f)
                        val w3 = size.width / 3f
                        val h3 = size.height / 3f
                        drawLine(gridColor, Offset(w3, 0f), Offset(w3, size.height), 0.9f)
                        drawLine(gridColor, Offset(w3 * 2f, 0f), Offset(w3 * 2f, size.height), 0.9f)
                        drawLine(gridColor, Offset(0f, h3), Offset(size.width, h3), 0.9f)
                        drawLine(gridColor, Offset(0f, h3 * 2f), Offset(size.width, h3 * 2f), 0.9f)

                        focusPoint?.let { fp ->
                            val r = 24.dp.toPx()
                            drawCircle(
                                color = LifeColors.ElectricOrange,
                                radius = r,
                                center = fp,
                                style = Stroke(width = 1.8.dp.toPx()),
                            )
                            drawCircle(
                                color = Color.White,
                                radius = 2.5.dp.toPx(),
                                center = fp,
                            )
                        }
                    }

                    // 3D 折叠棉纸手记卡（从取景框顶部铰链折下）
                    if (noteFold.value > 0.02f) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .padding(12.dp)
                                .graphicsLayer {
                                    cameraDistance = 12f * density
                                    transformOrigin = TransformOrigin(0.5f, 0f)
                                    rotationX = (1f - noteFold.value) * -95f
                                }
                                .shadow(14.dp, RoundedCornerShape(6.dp))
                                .clip(RoundedCornerShape(6.dp))
                                .cottonPaperBackground(tiltX = tiltX, tiltY = tiltY, warmth = 0.28f, deboss = 0.8f)
                                .border(1.dp, LifeColors.CottonPaperEdge, RoundedCornerShape(6.dp))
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
                                        fontFamily = LifeFonts.DisplaySerif,
                                        fontSize = 12.sp,
                                    )
                                    Text(
                                        text = "收起",
                                        color = LifeColors.ElectricOrange,
                                        fontFamily = LifeFonts.DisplaySerif,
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
                                        fontFamily = LifeFonts.DisplaySerif,
                                        fontSize = 15.sp,
                                    ),
                                    cursorBrush = SolidColor(LifeColors.ElectricOrange),
                                    singleLine = true,
                                    decorationBox = { inner ->
                                        Box {
                                            if (noteText.isEmpty()) {
                                                Text(
                                                    text = "记下此刻的一句话",
                                                    color = LifeColors.InkMuted.copy(alpha = 0.72f),
                                                    fontFamily = LifeFonts.DisplaySerif,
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

                    // 8 叶片机械光圈快门
                    IrisShutterOverlay(
                        closure = irisClosure.value,
                        modifier = Modifier.fillMaxSize(),
                    )

                    // 拍后拍立得物理出片槽（对标 Pico Cam）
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
            }

            // 精密等宽参数读数条（变焦倍率 & 曝光补偿）
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(LifeColors.AluminumRing)
                        .border(0.8.dp, LifeColors.HardwareBorder, RoundedCornerShape(6.dp))
                        .padding(horizontal = 9.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = String.format(Locale.US, "%.1f×", zoomRatio),
                        color = LifeColors.InkCharcoal,
                        fontFamily = LifeFonts.TechMono,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.sp,
                    )
                }

                val evVal = exposureIndex * exposureStep
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (exposureIndex != 0) LifeColors.ElectricOrangeSoft else LifeColors.AluminumRing)
                        .border(
                            width = 0.8.dp,
                            color = if (exposureIndex != 0) LifeColors.ElectricOrange.copy(alpha = 0.35f) else LifeColors.HardwareBorder,
                            shape = RoundedCornerShape(6.dp),
                        )
                        .padding(horizontal = 9.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = String.format(Locale.US, "EV %+.1f", evVal),
                        color = if (exposureIndex != 0) LifeColors.ElectricOrange else LifeColors.InkMuted,
                        fontFamily = LifeFonts.TechMono,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.sp,
                    )
                }
            }

            // 下方操控台：左极简白瓷「相册」 + 中 78dp 电光爱马仕橙立体快门键 + 右精密暖金琥珀曝光滚轮
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            ) {
                // 左侧「相册」：极简哑光白瓷方圆按钮（#FFFFFF + 1dp #E2DED5 + 深墨细图标与文字）
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .size(width = 62.dp, height = 68.dp)
                        .shadow(
                            elevation = 4.dp,
                            shape = RoundedCornerShape(16.dp),
                            ambientColor = LifeColors.WarmShadow.copy(alpha = 0.28f),
                            spotColor = LifeColors.WarmShadow.copy(alpha = 0.28f),
                        )
                        .clip(RoundedCornerShape(16.dp))
                        .background(LifeColors.PureGalleryWhite)
                        .border(1.dp, LifeColors.HardwareBorder, RoundedCornerShape(16.dp))
                        .pointerInput(Unit) {
                            detectTapGestures {
                                tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.CLICK)
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                        }
                ) {
                    Canvas(modifier = Modifier.size(18.dp)) {
                        val s = 1.6.dp.toPx()
                        val ink = LifeColors.InkCharcoal
                        drawRoundRect(
                            color = ink,
                            topLeft = Offset(1.dp.toPx(), 2.dp.toPx()),
                            size = Size(size.width - 2.dp.toPx(), size.height - 4.dp.toPx()),
                            cornerRadius = CornerRadius(3.dp.toPx()),
                            style = Stroke(width = s),
                        )
                        drawCircle(
                            color = ink,
                            radius = 1.6.dp.toPx(),
                            center = Offset(size.width * 0.34f, size.height * 0.38f),
                        )
                        drawLine(
                            color = ink,
                            start = Offset(3.5.dp.toPx(), size.height - 4.5.dp.toPx()),
                            end = Offset(size.width * 0.62f, size.height * 0.50f),
                            strokeWidth = s,
                            cap = StrokeCap.Round,
                        )
                        drawLine(
                            color = ink,
                            start = Offset(size.width * 0.62f, size.height * 0.50f),
                            end = Offset(size.width - 3.5.dp.toPx(), size.height - 4.5.dp.toPx()),
                            strokeWidth = s,
                            cap = StrokeCap.Round,
                        )
                    }
                    Spacer(modifier = Modifier.height(5.dp))
                    Text(
                        text = "相册",
                        color = LifeColors.InkCharcoal,
                        fontFamily = LifeFonts.DisplaySerif,
                        fontWeight = FontWeight.Normal,
                        fontSize = 11.sp,
                        letterSpacing = 0.8.sp,
                    )
                }

                // 中央快门（10% 唯一视觉高潮）：78dp 电光爱马仕橙 (#FF4D1A) 立体实体快门键 + 瓷白精密外环
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(78.dp)
                        .graphicsLayer {
                            val s = 1f - shutterPress.value * 0.08f
                            scaleX = s
                            scaleY = s
                            translationY = shutterPress.value * 4f
                        }
                        .shadow(
                            elevation = (14f - shutterPress.value * 4f).dp,
                            shape = CircleShape,
                            ambientColor = LifeColors.ElectricOrange.copy(alpha = 0.58f),
                            spotColor = LifeColors.ElectricOrange.copy(alpha = 0.58f),
                        )
                        .clip(CircleShape)
                        .background(LifeColors.PureGalleryWhite)
                        .border(1.2.dp, LifeColors.HardwareBorder, CircleShape)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFFFF6E42),
                                    LifeColors.ElectricOrange,
                                    LifeColors.ElectricOrangeDeep,
                                )
                            )
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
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
                    Canvas(modifier = Modifier.matchParentSize()) {
                        drawArc(
                            color = Color.White.copy(alpha = 0.42f),
                            startAngle = 220f,
                            sweepAngle = 100f,
                            useCenter = false,
                            topLeft = Offset(5.dp.toPx(), 5.dp.toPx()),
                            size = Size(size.width - 10.dp.toPx(), size.height - 10.dp.toPx()),
                            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round),
                        )
                        // 极简纯白中心圆点准星
                        drawCircle(
                            color = Color.White.copy(alpha = 0.92f),
                            radius = 7.dp.toPx(),
                            center = center,
                            style = Stroke(width = 1.6.dp.toPx()),
                        )
                    }
                }

                // 右侧曝光滚轮：克制修长的暖金琥珀精密微滚轮
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.width(62.dp),
                ) {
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
                            .width(36.dp)
                            .height(74.dp),
                    )
                }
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
            .size(42.dp)
            .shadow(
                elevation = 3.dp,
                shape = CircleShape,
                ambientColor = LifeColors.WarmShadow.copy(alpha = 0.22f),
                spotColor = LifeColors.WarmShadow.copy(alpha = 0.22f),
            )
            .clip(CircleShape)
            .background(if (highlighted) LifeColors.ElectricOrangeSoft else LifeColors.PureGalleryWhite)
            .border(
                width = 1.dp,
                color = if (highlighted) LifeColors.ElectricOrange.copy(alpha = 0.55f) else LifeColors.HardwareBorder,
                shape = CircleShape,
            )
            .pointerInput(onClick) {
                detectTapGestures(onTap = { onClick() })
            }
    ) {
        Text(
            text = label,
            color = if (highlighted) LifeColors.ElectricOrange else LifeColors.InkCharcoal,
            fontFamily = LifeFonts.DisplaySerif,
            fontSize = 11.sp,
            fontWeight = FontWeight.Normal,
        )
    }
}

@Composable
private fun OpticalEmptyLensFallback(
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
                    colors = listOf(Color(0xFF1F2125), Color(0xFF121315))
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
                color = Color.White.copy(alpha = 0.92f),
                fontFamily = LifeFonts.DisplaySerif,
                fontWeight = FontWeight.Normal,
                fontSize = 16.sp,
            )
            Text(
                text = "可从相册选取照片进入显影工坊",
                color = Color.White.copy(alpha = 0.56f),
                fontFamily = LifeFonts.DisplaySerif,
                fontSize = 13.sp,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!hasPermission) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(LifeColors.ElectricOrange)
                            .pointerInput(Unit) { detectTapGestures { onRequestPermission() } }
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = "开启相机",
                            color = Color.White,
                            fontFamily = LifeFonts.DisplaySerif,
                            fontSize = 13.sp,
                        )
                    }
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.14f))
                        .border(1.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(999.dp))
                        .pointerInput(Unit) { detectTapGestures { onOpenGallery() } }
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = "相册",
                        color = Color.White,
                        fontFamily = LifeFonts.DisplaySerif,
                        fontSize = 13.sp,
                    )
                }
            }
        }
    }
}

/**
 * 拍后物理出片槽（对标 iOS Pico Cam）：
 * 顶部精致光学黑出片槽口 + 柔和接触影，暖白拍立得棉纸沿纵向阻尼弹簧曲线顺滑推出。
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
        Box(
            modifier = Modifier
                .widthIn(max = 264.dp)
                .fillMaxWidth(0.76f)
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(LifeColors.OpticalBlack)
                .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(4.dp)),
        )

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
                        translationY = (-0.96f + clamped * 0.98f) * size.height
                    }
                    .shadow(
                        elevation = 14.dp,
                        shape = RoundedCornerShape(bottomStart = 6.dp, bottomEnd = 6.dp),
                        ambientColor = LifeColors.OpticalBlack.copy(alpha = 0.35f),
                        spotColor = LifeColors.OpticalBlack.copy(alpha = 0.35f),
                    )
                    .clip(RoundedCornerShape(bottomStart = 6.dp, bottomEnd = 6.dp))
                    .cottonPaperBackground(tiltX = tiltX, tiltY = tiltY, warmth = 0.24f, deboss = 0.85f)
                    .border(1.dp, LifeColors.CottonPaperEdge, RoundedCornerShape(bottomStart = 6.dp, bottomEnd = 6.dp))
                    .padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(3.dp))
                        .background(LifeColors.WarmLinen),
                ) {
                    AsyncImage(
                        model = photoFile,
                        contentDescription = "出片相纸",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFFFAF5EC).copy(alpha = 0.54f)),
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = note.ifBlank { "拍立得出片" },
                    color = LifeColors.InkMuted,
                    fontFamily = LifeFonts.DisplaySerif,
                    fontSize = 11.sp,
                    maxLines = 1,
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(LifeColors.OpticalBlack.copy(alpha = 0.42f), Color.Transparent),
                        )
                    ),
            )
        }
    }
}
