package com.lifecamera.app.ui.camera

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.PhotoStorage
import com.lifecamera.app.ui.motion.LifeCameraMotion
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.cos

/**
 * 形态 B：(Not Boring) Camera 全屏专业机身（9×16 网格 100% 像素级静态还原，纯摄影无文字输入）：
 * - 一体成型哑光黑曜石 CNC 机身（#1F1C20），所有控件嵌入 #020003–#050004 深凹井槽，具备顶缘 1px 受光 + 底部深黑落影 + 外圈暗沟
 * - R01.5–R04.2 顶部操控甲板：
 *   - 左侧双哑光石墨圆键（上：双滑杆/收起返回 Pico Cam；下：粗体几何 M / A）
 *   - 居中横向 3D 电光紫风格/LUT 滚轮（宽 37.8% W，10 道垂直防滑铣槽，切换 CLASSIC / WES / FUJI / B&W）
 *   - 右侧竖向机械闪光灯拨杆（开启态烈焰橙红荧光槽 #FF4916 + 纯白闪电标）
 * - R04.5–R12.5 中央光学黑 3:4 取景器（宽 86.3% W，圆角 16dp，极细 1px 3×3 九宫格 + 底部单行等宽 JetBrainsMono HUD）
 * - R12.8–R15.9 底部触感甲板：
 *   - 左侧竖向镜头焦段滑块槽（0.5× / 1× / 2× / 5×）
 *   - 居中超大陶瓷白微拱实体快门（直径 37.9% W + 居中蚀刻深石墨 +）
 *   - 右侧竖向琥珀橙 3D 曝光/手动滚轮（12 道横向立体棱齿 + 井壁暖橙环境反光）
 */
@Composable
fun NotBoringCameraScreen(
    openProgress: Float,
    session: CameraHardwareSession,
    tactile: TactileEngine,
    onCollapseToPico: () -> Unit,
    onPhotoCaptured: (photoFile: File) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density

    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var isShutterPressed by remember { mutableStateOf(false) }

    // 风格滚轮瞬态刻度尺控制（物理缩放/位移显隐，无渐隐）
    var styleHudVisible by remember { mutableStateOf(false) }
    var styleHudVersion by remember { mutableStateOf(0) }
    var lutWheelPhase by remember { mutableFloatStateOf(0f) }
    var expWheelPhase by remember { mutableFloatStateOf(0f) }

    val shutterCurtainAlpha = remember { Animatable(0f) }
    val viewfinderPulseAlpha = remember { Animatable(0f) }

    val shutterScale by animateFloatAsState(
        targetValue = if (isShutterPressed) 0.93f else 1f,
        animationSpec = LifeCameraMotion.ShutterReleaseSpring,
        label = "pro_shutter_scale",
    )

    val styleHudProgress by animateFloatAsState(
        targetValue = if (styleHudVisible) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium),
        label = "pro_style_hud",
    )

    LaunchedEffect(styleHudVersion) {
        if (styleHudVersion > 0) {
            styleHudVisible = true
            delay(1300L)
            styleHudVisible = false
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        session.hasCameraPermission = granted
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null && session.tryBeginCapture()) {
            scope.launch {
                val copied = withContext(Dispatchers.IO) { PhotoStorage.copyFromUri(context, uri) }
                if (copied != null) {
                    tactile.feedback(MechanicalSound.SHUTTER_CLACK, HapticCue.CLICK)
                    playProShutterPulse(shutterCurtainAlpha, viewfinderPulseAlpha)
                    tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.TICK, volume = 0.85f)
                    onPhotoCaptured(copied)
                    delay(120L)
                }
                session.finishCapture()
            }
        }
    }

    // 单活 Surface 绑定：仅当 PRO 为唯一活跃持有者时绑定 CameraX
    DisposableEffect(
        session.activeSurfaceOwner,
        session.hasCameraPermission,
        session.useFrontCamera,
        previewViewRef,
    ) {
        val pv = previewViewRef
        if (session.activeSurfaceOwner == CameraSurfaceOwner.PRO &&
            session.hasCameraPermission &&
            pv != null
        ) {
            session.bindSurface(
                owner = CameraSurfaceOwner.PRO,
                context = context,
                lifecycleOwner = lifecycleOwner,
                previewView = pv,
            )
        } else {
            session.unbindSurface(CameraSurfaceOwner.PRO)
        }
        onDispose {
            session.unbindSurface(CameraSurfaceOwner.PRO)
        }
    }

    LaunchedEffect(focusPoint) {
        if (focusPoint != null) {
            delay(1000L)
            focusPoint = null
        }
    }

    fun triggerCapture() {
        if (!session.tryBeginCapture()) return
        if (session.hasActiveHardwareCapture()) {
            tactile.feedback(MechanicalSound.SHUTTER_CLACK, HapticCue.HEAVY_THUD)
            val pulseJob = scope.launch {
                playProShutterPulse(shutterCurtainAlpha, viewfinderPulseAlpha)
            }
            session.takePicture(
                context = context,
                onSaved = { outFile ->
                    scope.launch {
                        pulseJob.join()
                        tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.TICK, volume = 0.85f)
                        onPhotoCaptured(outFile)
                        delay(120L)
                        session.finishCapture()
                    }
                },
                onError = {
                    session.finishCapture()
                    scope.launch {
                        pulseJob.cancel()
                        shutterCurtainAlpha.snapTo(0f)
                        viewfinderPulseAlpha.snapTo(0f)
                    }
                },
            )
        } else {
            session.finishCapture()
            tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.CLICK)
            photoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }
    }

    val clamped = openProgress.coerceIn(0f, 1f)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                // 严格消费全屏触摸事件，防止穿透到底层便携机身与桌面
                detectTapGestures { }
            }
            .graphicsLayer {
                cameraDistance = 16f * density
                val scale = 0.90f + 0.10f * clamped
                scaleX = scale
                scaleY = scale
                translationY = (1f - clamped) * size.height * 0.94f
            }
            .background(ProPalette.ObsidianBody)
            .drawBehind {
                // 极细喷砂哑光黑曜石微粒质感
                val step = 14.dp.toPx()
                val r = 0.55.dp.toPx()
                var y = step
                var row = 0
                while (y < size.height) {
                    var x = if (row % 2 == 0) step else step * 0.5f
                    while (x < size.width) {
                        drawCircle(
                            color = Color.White.copy(alpha = 0.018f),
                            radius = r,
                            center = Offset(x, y),
                        )
                        x += step
                    }
                    y += step
                    row++
                }
            }
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        val screenW = maxWidth
        // 按 9×16 网格实测比例计算核心控件几何尺寸
        val lutWheelWidth = screenW * 0.378f
        val viewfinderWidth = screenW * 0.863f
        val shutterDiameter = (screenW * 0.379f).coerceIn(112.dp, 152.dp)
        val sideColumnWidth = 58.dp
        val topDeckHeight = 112.dp

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 10.dp),
        ) {
            // ================= 顶部操控甲板（R01.5–R04.2）=================
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .width(viewfinderWidth)
                    .height(topDeckHeight),
            ) {
                // 左侧双圆键（C1.4..C2.9 × R01.6..R04.2）：上收起键 + 下 M/A 键
                Column(
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(sideColumnWidth)
                        .fillMaxHeight(),
                ) {
                    ProGraphiteCircleButton(
                        size = 48.dp,
                        onClick = {
                            if (!session.isCapturing) {
                                tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                                onCollapseToPico()
                            }
                        },
                    ) {
                        // 双滑杆/收起图标（#ECE9ED）
                        Canvas(modifier = Modifier.size(18.dp)) {
                            val stroke = 1.6.dp.toPx()
                            val c = ProPalette.TopIconLight
                            val y1 = size.height * 0.32f
                            val y2 = size.height * 0.68f
                            drawLine(c, Offset(0f, y1), Offset(size.width, y1), stroke, cap = StrokeCap.Round)
                            drawCircle(c, radius = 2.6.dp.toPx(), center = Offset(size.width * 0.34f, y1))
                            drawLine(c, Offset(0f, y2), Offset(size.width, y2), stroke, cap = StrokeCap.Round)
                            drawCircle(c, radius = 2.6.dp.toPx(), center = Offset(size.width * 0.68f, y2))
                        }
                    }

                    ProGraphiteCircleButton(
                        size = 48.dp,
                        highlighted = session.isManualMode,
                        onClick = {
                            tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.CLICK)
                            session.toggleManualMode()
                        },
                    ) {
                        Text(
                            text = if (session.isManualMode) "M" else "A",
                            color = if (session.isManualMode) ProPalette.AmberGoldHud else ProPalette.ModeLetterLight,
                            fontFamily = LifeFonts.TechMono,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                        )
                    }
                }

                // 居中横向 3D 电光紫风格/LUT 滚轮（C3.1..C6.9 × R02.1..R04.1，宽 37.8% W）
                ProElectricPurpleLutWheel(
                    width = lutWheelWidth,
                    height = 68.dp,
                    phase = lutWheelPhase,
                    onDragDelta = { deltaPx ->
                        lutWheelPhase += deltaPx * 0.045f
                        if (abs(lutWheelPhase) >= 1f) {
                            val step = if (lutWheelPhase > 0f) 1 else -1
                            lutWheelPhase -= step
                            session.stepStyle(step)
                            styleHudVersion++
                            tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.62f)
                        }
                    },
                    onStepClick = { step ->
                        session.stepStyle(step)
                        styleHudVersion++
                        tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.62f)
                    },
                )

                // 右侧竖向机械闪光灯拨杆（C7.3..C8.9 × R01.6..R04.1）
                ProMechanicalFlashSwitch(
                    width = sideColumnWidth,
                    height = topDeckHeight,
                    enabled = session.flashEnabled,
                    onToggle = { next ->
                        if (next != session.flashEnabled) {
                            tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                            session.setFlash(next)
                        }
                    },
                )
            }

            // ================= 中央光学黑 3:4 取景器与单行等宽 HUD（C1.5..C8.8 × R04.5..R12.5）=================
            Box(
                modifier = Modifier
                    .width(viewfinderWidth)
                    .weight(1f)
                    .padding(vertical = 12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth()
                        .aspectRatio(0.75f, matchHeightConstraintsFirst = true)
                        .clip(RoundedCornerShape(16.dp))
                        .background(ProPalette.CncWellDeep)
                        .border(
                            width = 1.dp,
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black,
                                    Color(0xFF141116),
                                    Color.White.copy(alpha = 0.14f),
                                )
                            ),
                            shape = RoundedCornerShape(16.dp),
                        ),
                ) {
                    if (session.hasCameraPermission && session.cameraAvailable) {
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
                                .pointerInput(session) {
                                    detectTapGestures { offset ->
                                        focusPoint = offset
                                        tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.45f)
                                        previewViewRef?.let { pv ->
                                            session.focusAt(pv, offset.x, offset.y)
                                        }
                                    }
                                },
                        )
                    } else {
                        ProEmptyViewfinderFallback(
                            hasPermission = session.hasCameraPermission,
                            onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                            onOpenGallery = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                        )
                    }

                    // 胶片风格实时色调 + 极细 1px 3×3 九宫格构图线（#5E5B5F / 28% 白）+ 对焦框
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val style = session.currentStyle
                        if (style.overlayAlpha > 0.005f) {
                            drawRect(color = style.overlayTint.copy(alpha = style.overlayAlpha))
                        }

                        // 极细 1px 3×3 九宫格构图线
                        val gridColor = ProPalette.GridLine.copy(alpha = 0.45f)
                        val sw = 1f
                        val w3 = size.width / 3f
                        val h3 = size.height / 3f
                        drawLine(gridColor, Offset(w3, 0f), Offset(w3, size.height), sw)
                        drawLine(gridColor, Offset(w3 * 2f, 0f), Offset(w3 * 2f, size.height), sw)
                        drawLine(gridColor, Offset(0f, h3), Offset(size.width, h3), sw)
                        drawLine(gridColor, Offset(0f, h3 * 2f), Offset(size.width, h3 * 2f), sw)

                        focusPoint?.let { fp ->
                            val half = 20.dp.toPx()
                            drawRoundRect(
                                color = ProPalette.AmberGoldHud,
                                topLeft = Offset(fp.x - half, fp.y - half),
                                size = Size(half * 2f, half * 2f),
                                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                                style = Stroke(width = 1.5.dp.toPx()),
                            )
                        }
                    }

                    // 顶部瞬态风格刻度尺（滑动电光紫滚轮时平滑滑入，无渐隐）
                    if (styleHudProgress > 0.02f) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 10.dp)
                                .graphicsLayer {
                                    scaleX = 0.86f + 0.14f * styleHudProgress
                                    scaleY = 0.86f + 0.14f * styleHudProgress
                                    translationY = (1f - styleHudProgress) * -42f
                                }
                                .clip(RoundedCornerShape(10.dp))
                                .background(ProPalette.CncWellDeep.copy(alpha = 0.86f))
                                .border(0.8.dp, ProPalette.LutRidgeBright.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = "${session.currentStyle.code} · ${session.currentStyle.label}",
                                color = Color.White,
                                fontFamily = LifeFonts.TechMono,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp,
                                letterSpacing = 1.sp,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            // 瞬态微刻度尺
                            Canvas(modifier = Modifier.size(width = 116.dp, height = 8.dp)) {
                                val count = 13
                                val gap = size.width / (count - 1)
                                val activeIndex = session.styleIndex * 3 + 2
                                for (i in 0 until count) {
                                    val x = i * gap
                                    val isMajor = i == activeIndex
                                    val h = if (isMajor) size.height else size.height * 0.45f
                                    drawLine(
                                        color = if (isMajor) ProPalette.AmberGoldHud else Color.White.copy(alpha = 0.42f),
                                        start = Offset(x, size.height - h),
                                        end = Offset(x, size.height),
                                        strokeWidth = if (isMajor) 2.dp.toPx() else 1.dp.toPx(),
                                        cap = StrokeCap.Round,
                                    )
                                }
                            }
                        }
                    }

                    // 底部 R12 单行等宽 JetBrainsMono（tnum）参数 HUD
                    ProViewfinderBottomHud(
                        exposureIndex = session.exposureIndex,
                        shutterSpeed = session.currentShutterSpeedLabel(),
                        iso = session.currentIsoLabel(),
                        kelvin = session.currentKelvinLabel(),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        ProPalette.CncWellDeep.copy(alpha = 0.82f),
                                    )
                                )
                            )
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                    )

                    // 机械黑幕快门脉冲（0-100ms）
                    if (shutterCurtainAlpha.value > 0.005f || viewfinderPulseAlpha.value > 0.005f) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = shutterCurtainAlpha.value.coerceIn(0f, 1f)))
                        ) {
                            if (viewfinderPulseAlpha.value > 0.005f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Color(0xFFFFF6E8).copy(alpha = viewfinderPulseAlpha.value.coerceIn(0f, 0.25f))
                                        )
                                )
                            }
                        }
                    }
                }
            }

            // ================= 底部触感甲板（R12.8–R15.9）=================
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .width(viewfinderWidth)
                    .height(shutterDiameter + 6.dp),
            ) {
                // 左侧竖向镜头焦段滑块槽（C1.4..C2.9 × R13.0..R15.8）
                ProVerticalZoomSlider(
                    width = sideColumnWidth,
                    height = (shutterDiameter - 8.dp).coerceAtLeast(106.dp),
                    zoomLabel = session.currentZoomLabel(),
                    onStep = { dir ->
                        session.cycleZoomPreset(dir)
                        tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.CLICK)
                    },
                )

                // 居中超大陶瓷白微拱实体快门（C3.1..C6.9 × R12.8..R15.9，直径 37.9% W）
                ProCeramicWhiteShutterButton(
                    diameter = shutterDiameter,
                    scale = shutterScale,
                    onPressChanged = { pressed -> isShutterPressed = pressed },
                    onClick = { triggerCapture() },
                )

                // 右侧竖向琥珀橙 3D 曝光/手动滚轮（C7.4..C9.1 × R12.9..R15.7）
                ProAmberVerticalExposureWheel(
                    width = sideColumnWidth,
                    height = (shutterDiameter - 8.dp).coerceAtLeast(106.dp),
                    phase = expWheelPhase,
                    onDragDelta = { deltaPx ->
                        expWheelPhase += deltaPx * 0.055f
                        if (abs(expWheelPhase) >= 1f) {
                            val step = if (expWheelPhase < 0f) 1 else -1
                            expWheelPhase -= if (expWheelPhase > 0f) 1f else -1f
                            if (session.stepExposure(step)) {
                                tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.65f)
                            }
                        }
                    },
                )
            }
        }
    }
}

/**
 * 哑光石墨圆帽按键（嵌入 #020003 CNC 深凹井槽 + 顶缘 1px 受光 + 底部落影）
 */
@Composable
private fun ProGraphiteCircleButton(
    size: Dp,
    highlighted: Boolean = false,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .pointerInput(Unit) {
                detectTapGestures { onClick() }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = this.size.minDimension * 0.5f
            val center = Offset(this.size.width * 0.5f, this.size.height * 0.5f)
            // 外圈 CNC 深凹井槽（#020003）
            drawCircle(color = ProPalette.CncWellDeep, radius = r, center = center)
            // 底部深黑落影
            drawCircle(
                color = Color.Black.copy(alpha = 0.85f),
                radius = r * 0.86f,
                center = Offset(center.x, center.y + 2.5.dp.toPx()),
            )
            // 哑光石墨圆帽（#4F4C50 → #49464A）
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(ProPalette.GraphiteTop, ProPalette.GraphiteBase)
                ),
                radius = r * 0.84f,
                center = center,
            )
            // 顶缘 1px 柔和受光
            drawArc(
                color = if (highlighted) ProPalette.AmberGoldHud.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.24f),
                startAngle = 210f,
                sweepAngle = 120f,
                useCenter = false,
                topLeft = Offset(r * 0.18f, r * 0.18f),
                size = Size(r * 1.64f, r * 1.64f),
                style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round),
            )
        }
        content()
    }
}

/**
 * 居中横向 3D 电光紫风格/LUT 滚轮（10 道垂直防滑铣槽，脊 #4C0FA9 → #6816C4，谷 #1E0084 → #280086，左右曲率压暗 #200084）
 */
@Composable
private fun ProElectricPurpleLutWheel(
    width: Dp,
    height: Dp,
    phase: Float,
    onDragDelta: (Float) -> Unit,
    onStepClick: (Int) -> Unit,
) {
    Box(
        modifier = Modifier
            .size(width = width, height = height)
            .pointerInput(Unit) {
                detectHorizontalDragGestures { _, dragAmount ->
                    onDragDelta(dragAmount)
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val step = if (offset.x >= size.width * 0.5f) 1 else -1
                    onStepClick(step)
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val outerCorner = 16.dp.toPx()
            // CNC 圆角矩形深井（#020005）
            drawRoundRect(
                color = ProPalette.LutWellDark,
                cornerRadius = CornerRadius(outerCorner, outerCorner),
            )

            val pad = 4.5.dp.toPx()
            val wheelRectW = size.width - pad * 2f
            val wheelRectH = size.height - pad * 2f
            val wheelCorner = 12.dp.toPx()

            // 柱面主体电光紫水平曲率底色
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        ProPalette.LutEdgeDark,
                        ProPalette.LutRidgeMid,
                        ProPalette.LutRidgeBright,
                        ProPalette.LutRidgeMid,
                        ProPalette.LutEdgeDark,
                    )
                ),
                topLeft = Offset(pad, pad),
                size = Size(wheelRectW, wheelRectH),
                cornerRadius = CornerRadius(wheelCorner, wheelCorner),
            )

            // 10 道垂直防滑铣槽（随拖拽 phase 平滑偏移并按柱面 cos 曲率衰减）
            val grooveCount = 10
            val fracPhase = phase - kotlin.math.floor(phase)
            val grooveSpan = wheelRectW / grooveCount
            for (i in 0 until grooveCount) {
                val rawX = pad + (i + 0.5f + fracPhase * 0.85f) * grooveSpan
                val x = pad + ((rawX - pad) % wheelRectW + wheelRectW) % wheelRectW
                val norm = ((x - (pad + wheelRectW * 0.5f)) / (wheelRectW * 0.5f)).coerceIn(-1f, 1f)
                val curvature = cos(norm * 1.32f).coerceIn(0.18f, 1f)

                val grooveW = (grooveSpan * 0.38f * (0.62f + 0.38f * curvature)).coerceAtLeast(2.dp.toPx())
                // 槽谷暗线（#1E0084 → #280086）
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            ProPalette.LutValleyDeep.copy(alpha = 0.92f),
                            ProPalette.LutValleyMid.copy(alpha = 0.82f),
                            ProPalette.LutValleyDeep.copy(alpha = 0.95f),
                        )
                    ),
                    topLeft = Offset(x - grooveW * 0.5f, pad + 3.dp.toPx()),
                    size = Size(grooveW, wheelRectH - 6.dp.toPx()),
                )
                // 邻侧高光脊线
                drawLine(
                    color = Color(0xFFB37BFF).copy(alpha = 0.42f * curvature),
                    start = Offset(x + grooveW * 0.5f + 1f, pad + 4.dp.toPx()),
                    end = Offset(x + grooveW * 0.5f + 1f, pad + wheelRectH - 4.dp.toPx()),
                    strokeWidth = 1.2.dp.toPx(),
                )
            }

            // 顶部 1px 受光 + 底部深黑落影遮罩
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.22f),
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.45f),
                    ),
                    startY = pad,
                    endY = pad + wheelRectH,
                ),
                topLeft = Offset(pad, pad),
                size = Size(wheelRectW, wheelRectH),
                cornerRadius = CornerRadius(wheelCorner, wheelCorner),
            )

            // 左右井壁暗影渐晕（强化圆柱体感）
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Black.copy(alpha = 0.52f),
                        Color.Transparent,
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.52f),
                    ),
                    startX = pad,
                    endX = pad + wheelRectW,
                ),
                topLeft = Offset(pad, pad),
                size = Size(wheelRectW, wheelRectH),
                cornerRadius = CornerRadius(wheelCorner, wheelCorner),
            )
        }
    }
}

/**
 * 右侧竖向机械闪光灯拨杆（关闭态圆钮 #3D3A3E 居顶下露 #0B090D 黑槽；开启态圆钮居底、上方点亮烈焰橙红荧光槽 #FF4916 + 纯白闪电标）
 */
@Composable
private fun ProMechanicalFlashSwitch(
    width: Dp,
    height: Dp,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    val knobPos by animateFloatAsState(
        targetValue = if (enabled) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 480f),
        label = "pro_flash_knob",
    )

    Box(
        modifier = Modifier
            .size(width = width, height = height)
            .pointerInput(enabled) {
                detectTapGestures { onToggle(!enabled) }
            }
            .pointerInput(enabled) {
                var accum = 0f
                detectVerticalDragGestures(
                    onDragStart = { accum = 0f },
                    onVerticalDrag = { _, dy ->
                        accum += dy
                        if (accum > 24f && !enabled) {
                            onToggle(true)
                            accum = 0f
                        } else if (accum < -24f && enabled) {
                            onToggle(false)
                            accum = 0f
                        }
                    },
                )
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = size.width * 0.5f
            // CNC 外深凹暗沟
            drawRoundRect(
                color = ProPalette.CncWellDeep,
                cornerRadius = CornerRadius(radius, radius),
            )

            val pad = 4.dp.toPx()
            val innerW = size.width - pad * 2f
            val innerH = size.height - pad * 2f
            val innerR = innerW * 0.5f

            // 跑道槽内腔：关闭态 #0B090D 黑槽；开启态烈焰橙红荧光槽 #FF4916 / #FF4603 / #FFD8BA
            if (knobPos > 0.15f) {
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            ProPalette.FlashFlameHighlight,
                            ProPalette.FlashFlameGlow,
                            ProPalette.FlashFlameWall,
                        )
                    ),
                    topLeft = Offset(pad, pad),
                    size = Size(innerW, innerH),
                    cornerRadius = CornerRadius(innerR, innerR),
                )
                // 上方槽腔纯白闪电标（#FFFFFF）
                val bx = size.width * 0.5f
                val by = pad + innerH * 0.25f
                val bolt = Path().apply {
                    moveTo(bx + 2.dp.toPx(), by - 9.dp.toPx())
                    lineTo(bx - 5.dp.toPx(), by + 1.dp.toPx())
                    lineTo(bx, by + 1.dp.toPx())
                    lineTo(bx - 2.dp.toPx(), by + 9.dp.toPx())
                    lineTo(bx + 5.dp.toPx(), by - 1.dp.toPx())
                    lineTo(bx, by - 1.dp.toPx())
                    close()
                }
                drawPath(path = bolt, color = Color.White)
            } else {
                drawRoundRect(
                    color = ProPalette.FlashTrackOff,
                    topLeft = Offset(pad, pad),
                    size = Size(innerW, innerH),
                    cornerRadius = CornerRadius(innerR, innerR),
                )
                // 下方微弱闪电刻痕提示
                val bx = size.width * 0.5f
                val by = pad + innerH * 0.74f
                val bolt = Path().apply {
                    moveTo(bx + 1.5.dp.toPx(), by - 6.dp.toPx())
                    lineTo(bx - 3.5.dp.toPx(), by + 0.5.dp.toPx())
                    lineTo(bx, by + 0.5.dp.toPx())
                    lineTo(bx - 1.5.dp.toPx(), by + 6.dp.toPx())
                    lineTo(bx + 3.5.dp.toPx(), by - 0.5.dp.toPx())
                    lineTo(bx, by - 0.5.dp.toPx())
                    close()
                }
                drawPath(path = bolt, color = Color.White.copy(alpha = 0.22f))
            }

            // 机械圆钮（#3D3A3E），随 knobPos 从顶部平滑拨至底部
            val knobR = innerW * 0.46f
            val topY = pad + knobR + 2.dp.toPx()
            val bottomY = pad + innerH - knobR - 2.dp.toPx()
            val knobCenterY = topY + (bottomY - topY) * knobPos
            val knobCenter = Offset(size.width * 0.5f, knobCenterY)

            // 底部深黑落影
            drawCircle(
                color = Color.Black.copy(alpha = 0.72f),
                radius = knobR,
                center = Offset(knobCenter.x, knobCenter.y + 3.dp.toPx()),
            )
            // 圆钮主体
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF4D4A4E), ProPalette.KnobMatteDark, Color(0xFF2B282C))
                ),
                radius = knobR,
                center = knobCenter,
            )
            // 顶缘 1px 柔和受光
            drawArc(
                color = Color.White.copy(alpha = 0.25f),
                startAngle = 210f,
                sweepAngle = 120f,
                useCenter = false,
                topLeft = Offset(knobCenter.x - knobR + 1.dp.toPx(), knobCenter.y - knobR + 1.dp.toPx()),
                size = Size((knobR - 1.dp.toPx()) * 2f, (knobR - 1.dp.toPx()) * 2f),
                style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round),
            )
        }
    }
}

/**
 * 取景器底部 R12 单行等宽 JetBrainsMono（tnum）参数 HUD：
 * - 左：14 颗微米级测光圆点
 * - 中左：琥珀金高亮胶囊框（#FCAF03，菱形快门图标 + 1/60）
 * - 中右：ISO（如 800）
 * - 右：色温（如 4536K）
 */
@Composable
private fun ProViewfinderBottomHud(
    exposureIndex: Int,
    shutterSpeed: String,
    iso: String,
    kelvin: String,
    modifier: Modifier = Modifier,
) {
    val monoStyle = TextStyle(
        fontFamily = LifeFonts.TechMono,
        fontFeatureSettings = "tnum",
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier,
    ) {
        // 左侧 14 颗微米级测光圆点
        Canvas(modifier = Modifier.size(width = 74.dp, height = 10.dp)) {
            val total = 14
            val activePos = (7 + exposureIndex).coerceIn(0, total - 1)
            val gap = size.width / (total - 1)
            val cy = size.height * 0.5f
            for (i in 0 until total) {
                val isLit = i == activePos || (i == 7 && exposureIndex == 0)
                val inRange = if (exposureIndex >= 0) i in 7..activePos else i in activePos..7
                drawCircle(
                    color = when {
                        isLit -> ProPalette.AmberGoldHud
                        inRange -> ProPalette.AmberGoldHud.copy(alpha = 0.55f)
                        else -> Color.White.copy(alpha = 0.28f)
                    },
                    radius = if (isLit) 2.0.dp.toPx() else 1.25.dp.toPx(),
                    center = Offset(i * gap, cy),
                )
            }
        }

        // 中左琥珀金高亮胶囊框（#FCAF03，菱形快门图标 + 1/60）
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(ProPalette.AmberGoldHud.copy(alpha = 0.16f))
                .border(1.dp, ProPalette.AmberGoldHud, RoundedCornerShape(999.dp))
                .padding(horizontal = 7.dp, vertical = 2.dp),
        ) {
            Canvas(modifier = Modifier.size(7.dp)) {
                val path = Path().apply {
                    moveTo(size.width * 0.5f, 0f)
                    lineTo(size.width, size.height * 0.5f)
                    lineTo(size.width * 0.5f, size.height)
                    lineTo(0f, size.height * 0.5f)
                    close()
                }
                drawPath(path = path, color = ProPalette.AmberGoldHud)
            }
            Text(
                text = shutterSpeed,
                color = ProPalette.AmberGoldHud,
                style = monoStyle,
            )
        }

        // 中右 ISO
        Text(
            text = iso,
            color = Color.White.copy(alpha = 0.86f),
            style = monoStyle,
        )

        // 右侧色温
        Text(
            text = kelvin,
            color = Color.White.copy(alpha = 0.86f),
            style = monoStyle,
        )
    }
}

/**
 * 左侧竖向镜头焦段滑块槽（C1.4..C2.9 × R13.0..R15.8）：
 * 跑道形深槽 #1A171B（内影 #050004），上半区浅灰微圆点 #B5B2B6，下半区哑光圆钮 #3D3A3E 居中粗体焦段
 */
@Composable
private fun ProVerticalZoomSlider(
    width: Dp,
    height: Dp,
    zoomLabel: String,
    onStep: (Int) -> Unit,
) {
    Box(
        modifier = Modifier
            .size(width = width, height = height)
            .pointerInput(Unit) {
                detectTapGestures { onStep(1) }
            }
            .pointerInput(Unit) {
                var accum = 0f
                detectVerticalDragGestures(
                    onDragStart = { accum = 0f },
                    onVerticalDrag = { _, dy ->
                        accum += dy
                        if (accum < -26f) {
                            onStep(1)
                            accum = 0f
                        } else if (accum > 26f) {
                            onStep(-1)
                            accum = 0f
                        }
                    },
                )
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = size.width * 0.5f
            // 外深凹暗沟
            drawRoundRect(
                color = ProPalette.CncWellShadow,
                cornerRadius = CornerRadius(r, r),
            )
            val pad = 4.dp.toPx()
            val innerW = size.width - pad * 2f
            val innerH = size.height - pad * 2f
            val innerR = innerW * 0.5f
            // 跑道形深槽 #1A171B
            drawRoundRect(
                color = ProPalette.ZoomSlotBg,
                topLeft = Offset(pad, pad),
                size = Size(innerW, innerH),
                cornerRadius = CornerRadius(innerR, innerR),
            )
            // 上半区浅灰微圆点（#B5B2B6）
            val dotX = size.width * 0.5f
            val startY = pad + innerH * 0.16f
            val dotStep = innerH * 0.11f
            for (i in 0 until 3) {
                drawCircle(
                    color = ProPalette.ZoomDotLight.copy(alpha = if (i == 1) 0.9f else 0.5f),
                    radius = if (i == 1) 2.2.dp.toPx() else 1.5.dp.toPx(),
                    center = Offset(dotX, startY + i * dotStep),
                )
            }
            // 下半区哑光圆钮（#3D3A3E）
            val knobR = innerW * 0.46f
            val knobCenter = Offset(size.width * 0.5f, pad + innerH - knobR - 3.dp.toPx())
            drawCircle(
                color = Color.Black.copy(alpha = 0.72f),
                radius = knobR,
                center = Offset(knobCenter.x, knobCenter.y + 3.dp.toPx()),
            )
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF4C494D), ProPalette.KnobMatteDark, Color(0xFF2B282C))
                ),
                radius = knobR,
                center = knobCenter,
            )
            drawArc(
                color = Color.White.copy(alpha = 0.22f),
                startAngle = 210f,
                sweepAngle = 120f,
                useCenter = false,
                topLeft = Offset(knobCenter.x - knobR + 1.dp.toPx(), knobCenter.y - knobR + 1.dp.toPx()),
                size = Size((knobR - 1.dp.toPx()) * 2f, (knobR - 1.dp.toPx()) * 2f),
                style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round),
            )
        }

        // 下半区圆钮居中粗体焦段文字
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 7.dp)
                .size(width - 10.dp),
        ) {
            Text(
                text = zoomLabel,
                color = Color.White,
                fontFamily = LifeFonts.TechMono,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
            )
        }
    }
}

/**
 * 居中超大陶瓷白微拱实体快门（直径 37.9% W）：
 * 外圈深黑同心基坑 #050004 + 陶瓷白微拱键帽（高光 #F9F3F8 / 主色 #E7E4E8 / 底暗 #DAD7DB）+ 居中蚀刻深石墨 #4B484C 极简 +
 */
@Composable
private fun ProCeramicWhiteShutterButton(
    diameter: Dp,
    scale: Float,
    onPressChanged: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(diameter)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        onPressChanged(true)
                        val released = tryAwaitRelease()
                        onPressChanged(false)
                        if (released) onClick()
                    }
                )
            },
    ) {
        // 外圈深黑同心基坑（#050004）
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = size.minDimension * 0.5f
            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            drawCircle(color = ProPalette.CncWellShadow, radius = r, center = center)
            // 外环顶缘 1px 极细受光
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.Black, Color.White.copy(alpha = 0.12f))
                ),
                radius = r - 0.5.dp.toPx(),
                center = center,
                style = Stroke(width = 1.dp.toPx()),
            )
        }

        // 陶瓷白微拱键帽
        Canvas(
            modifier = Modifier
                .size(diameter - 14.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                },
        ) {
            val r = size.minDimension * 0.5f
            val center = Offset(size.width * 0.5f, size.height * 0.5f)

            // 底部 8dp 深黑落影
            drawCircle(
                color = Color.Black.copy(alpha = 0.78f),
                radius = r,
                center = Offset(center.x, center.y + 6.dp.toPx()),
            )

            // 陶瓷白微拱渐变（#F9F3F8 → #E7E4E8 → #DAD7DB）
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        ProPalette.CeramicHighlight,
                        ProPalette.CeramicMain,
                        ProPalette.CeramicBottom,
                    )
                ),
                radius = r,
                center = center,
            )

            // 柔和球面高光反光
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.65f),
                        Color.Transparent,
                    ),
                    center = Offset(center.x, center.y - r * 0.34f),
                    radius = r * 0.72f,
                ),
                radius = r,
                center = center,
            )

            // 居中蚀刻深石墨极简十字准星 `+`（#4B484C）
            val arm = 8.dp.toPx()
            val sw = 1.8.dp.toPx()
            drawLine(
                color = ProPalette.CeramicCrosshair,
                start = Offset(center.x - arm, center.y),
                end = Offset(center.x + arm, center.y),
                strokeWidth = sw,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = ProPalette.CeramicCrosshair,
                start = Offset(center.x, center.y - arm),
                end = Offset(center.x, center.y + arm),
                strokeWidth = sw,
                cap = StrokeCap.Round,
            )
        }
    }
}

/**
 * 右侧竖向琥珀橙 3D 曝光/手动滚轮（C7.4..C9.1 × R12.9..R15.7）：
 * 嵌入 #040001 深槽的竖向柱面滚轮，12 道横向立体棱齿（亮脊 #FFBA03 / 中色 #FEB402 / 谷底 #ED6E00）
 * + 向井壁溢出的柔和暖橙环境反光（rgba(255, 142, 10, 0.28)）
 */
@Composable
private fun ProAmberVerticalExposureWheel(
    width: Dp,
    height: Dp,
    phase: Float,
    onDragDelta: (Float) -> Unit,
) {
    Box(
        modifier = Modifier
            .size(width = width, height = height)
            .pointerInput(Unit) {
                detectVerticalDragGestures { _, dy ->
                    onDragDelta(dy)
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val outerR = 16.dp.toPx()

            // 向井壁溢出的柔和暖橙环境反光（rgba(255, 142, 10, 0.28)）
            drawRoundRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        ProPalette.AmberAmbientGlow,
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.5f),
                    radius = size.maxDimension * 0.72f,
                ),
                topLeft = Offset(-4.dp.toPx(), -4.dp.toPx()),
                size = Size(size.width + 8.dp.toPx(), size.height + 8.dp.toPx()),
                cornerRadius = CornerRadius(outerR + 4.dp.toPx(), outerR + 4.dp.toPx()),
            )

            // CNC 深槽 #040001
            drawRoundRect(
                color = ProPalette.AmberWellDark,
                cornerRadius = CornerRadius(outerR, outerR),
            )

            val pad = 4.5.dp.toPx()
            val wheelW = size.width - pad * 2f
            val wheelH = size.height - pad * 2f
            val wheelCorner = 12.dp.toPx()

            // 柱面主体琥珀橙垂直曲率底色
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        ProPalette.AmberValley,
                        ProPalette.AmberMid,
                        ProPalette.AmberRidgeBright,
                        ProPalette.AmberMid,
                        ProPalette.AmberValley,
                    )
                ),
                topLeft = Offset(pad, pad),
                size = Size(wheelW, wheelH),
                cornerRadius = CornerRadius(wheelCorner, wheelCorner),
            )

            // 12 道横向立体棱齿
            val toothCount = 12
            val fracPhase = phase - kotlin.math.floor(phase)
            val span = wheelH / toothCount
            for (i in 0 until toothCount) {
                val rawY = pad + (i + 0.5f + fracPhase * 0.85f) * span
                val y = pad + ((rawY - pad) % wheelH + wheelH) % wheelH
                val norm = ((y - (pad + wheelH * 0.5f)) / (wheelH * 0.5f)).coerceIn(-1f, 1f)
                val curvature = cos(norm * 1.32f).coerceIn(0.20f, 1f)

                val grooveH = (span * 0.36f * (0.6f + 0.4f * curvature)).coerceAtLeast(1.8.dp.toPx())
                // 谷底深橙（#ED6E00）
                drawRect(
                    color = ProPalette.AmberValley.copy(alpha = 0.92f),
                    topLeft = Offset(pad + 2.5.dp.toPx(), y - grooveH * 0.5f),
                    size = Size(wheelW - 5.dp.toPx(), grooveH),
                )
                // 亮脊高光（#FFBA03 / 浅金）
                drawLine(
                    color = Color(0xFFFFE082).copy(alpha = 0.62f * curvature),
                    start = Offset(pad + 3.dp.toPx(), y - grooveH * 0.5f - 0.8f),
                    end = Offset(pad + wheelW - 3.dp.toPx(), y - grooveH * 0.5f - 0.8f),
                    strokeWidth = 1.2.dp.toPx(),
                )
            }

            // 上下柱面曲率暗角
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.Black.copy(alpha = 0.55f),
                        Color.Transparent,
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.55f),
                    ),
                    startY = pad,
                    endY = pad + wheelH,
                ),
                topLeft = Offset(pad, pad),
                size = Size(wheelW, wheelH),
                cornerRadius = CornerRadius(wheelCorner, wheelCorner),
            )
        }
    }
}

@Composable
private fun ProEmptyViewfinderFallback(
    hasPermission: Boolean,
    onRequestPermission: () -> Unit,
    onOpenGallery: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
    ) {
        Text(
            text = if (hasPermission) "未检测到相机硬件" else "需要相机权限",
            color = Color.White.copy(alpha = 0.82f),
            fontFamily = LifeFonts.DisplaySerif,
            fontSize = 14.sp,
        )
        Spacer(modifier = Modifier.height(12.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(ProPalette.AmberGoldHud)
                .pointerInput(hasPermission) {
                    detectTapGestures {
                        if (hasPermission) onOpenGallery() else onRequestPermission()
                    }
                }
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text(
                text = if (hasPermission) "从相册选图" else "开启相机",
                color = ProPalette.CncWellDeep,
                fontFamily = LifeFonts.DisplaySerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
            )
        }
    }
}

private suspend fun playProShutterPulse(
    shutterCurtainAlpha: Animatable<Float, *>,
    viewfinderPulseAlpha: Animatable<Float, *>,
) {
    shutterCurtainAlpha.snapTo(0f)
    viewfinderPulseAlpha.snapTo(0f)
    shutterCurtainAlpha.animateTo(
        targetValue = 0.96f,
        animationSpec = tween(
            durationMillis = LifeCameraMotion.ShutterCurtainCloseMs,
            easing = FastOutLinearInEasing,
        ),
    )
    viewfinderPulseAlpha.snapTo(0.18f)
    delay(LifeCameraMotion.ShutterCurtainHoldMs.toLong())
    viewfinderPulseAlpha.snapTo(0f)
    shutterCurtainAlpha.animateTo(
        targetValue = 0f,
        animationSpec = tween(
            durationMillis = LifeCameraMotion.ShutterCurtainOpenMs,
            easing = FastOutSlowInEasing,
        ),
    )
}

/**
 * (Not Boring) Camera 实测像素色板（9×16 规范）。
 */
private object ProPalette {
    val ObsidianBody = Color(0xFF1F1C20)
    val CncWellDeep = Color(0xFF020003)
    val CncWellShadow = Color(0xFF050004)

    val GraphiteBase = Color(0xFF49464A)
    val GraphiteTop = Color(0xFF4F4C50)
    val TopIconLight = Color(0xFFECE9ED)
    val ModeLetterLight = Color(0xFFEAE7EB)

    val LutWellDark = Color(0xFF020005)
    val LutRidgeMid = Color(0xFF4C0FA9)
    val LutRidgeBright = Color(0xFF6816C4)
    val LutValleyDeep = Color(0xFF1E0084)
    val LutValleyMid = Color(0xFF280086)
    val LutEdgeDark = Color(0xFF200084)

    val FlashTrackOff = Color(0xFF0B090D)
    val FlashFlameGlow = Color(0xFFFF4916)
    val FlashFlameWall = Color(0xFFFF4603)
    val FlashFlameHighlight = Color(0xFFFFD8BA)
    val KnobMatteDark = Color(0xFF3D3A3E)

    val GridLine = Color(0xFF5E5B5F)
    val AmberGoldHud = Color(0xFFFCAF03)

    val ZoomSlotBg = Color(0xFF1A171B)
    val ZoomDotLight = Color(0xFFB5B2B6)

    val CeramicHighlight = Color(0xFFF9F3F8)
    val CeramicMain = Color(0xFFE7E4E8)
    val CeramicBottom = Color(0xFFDAD7DB)
    val CeramicCrosshair = Color(0xFF4B484C)

    val AmberWellDark = Color(0xFF040001)
    val AmberRidgeBright = Color(0xFFFFBA03)
    val AmberMid = Color(0xFFFEB402)
    val AmberValley = Color(0xFFED6E00)
    val AmberAmbientGlow = Color(0x47FF8E0A) // rgba(255, 142, 10, 0.28)
}
