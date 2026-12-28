package com.lifecamera.app.ui.camera

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.PhotoStorage
import com.lifecamera.app.ui.motion.LifeCameraMotion
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 形态 A：Pico Cam 便携入口（9×16 网格 100% 像素级静态还原，纯摄影无文字输入）：
 * - 整机缎面朱红注塑 ABS 机身（#EA2823），仅在凸台周围施加同色相深红柔影（#B42220 → #961D1A）与顶缘高光（#F9322C）
 * - C2R01–C8R07 双重 1:1 绝对对称光学黑取景器（外黑壳 65.3% W / 圆角 48dp / 1.8dp 红壳唇边 + 内嵌 48.1% W / 圆角 21dp 取景玻璃）
 * - R09.16 三键共水平轴线控制排：左 Ø48dp 透光橄榄亚克力闪光灯 / 中 Ø90dp 红底座 + Ø77dp 3D 橘橙球冠快门 / 右 Ø51dp 扁平丝印翻转环
 * - R11–R12 中央纯白衬线微标 + 右侧凹印机械展开拨片「专业机身 ⤢」（89×27dp）
 * - C1R12–C9R16 底部暗梅黑即影托盘（#2D1C27，左右留 15dp 红边框，顶双圆角 9dp + 3dp #170D14 内阴影，3 列纯拍立得相纸网格）
 */
@Composable
fun PicoCamPortableOverlay(
    openProgress: Float,
    session: CameraHardwareSession,
    memories: List<MemoryRecord>,
    tactile: TactileEngine,
    onClose: () -> Unit,
    onExpandToPro: () -> Unit,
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
    var swipeDragY by remember { mutableFloatStateOf(0f) }

    val shutterCurtainAlpha = remember { Animatable(0f) }
    val viewfinderPulseAlpha = remember { Animatable(0f) }

    val shutterScale by animateFloatAsState(
        targetValue = if (isShutterPressed) 0.92f else 1f,
        animationSpec = LifeCameraMotion.ShutterReleaseSpring,
        label = "pico_shutter_scale",
    )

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
                    playPicoShutterPulse(shutterCurtainAlpha, viewfinderPulseAlpha)
                    tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.TICK, volume = 0.85f)
                    onPhotoCaptured(copied)
                    delay(120L)
                }
                session.finishCapture()
            }
        }
    }

    // 展开到位后平滑请求相机权限
    LaunchedEffect(openProgress > 0.85f, session.activeSurfaceOwner) {
        if (openProgress > 0.85f &&
            session.activeSurfaceOwner == CameraSurfaceOwner.PICO &&
            !session.hasCameraPermission
        ) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // 单活 Surface 绑定：仅当 PICO 为唯一活跃持有者时绑定 CameraX
    DisposableEffect(
        session.activeSurfaceOwner,
        session.hasCameraPermission,
        session.useFrontCamera,
        previewViewRef,
    ) {
        val pv = previewViewRef
        if (session.activeSurfaceOwner == CameraSurfaceOwner.PICO &&
            session.hasCameraPermission &&
            pv != null
        ) {
            session.bindSurface(
                owner = CameraSurfaceOwner.PICO,
                context = context,
                lifecycleOwner = lifecycleOwner,
                previewView = pv,
            )
        } else {
            session.unbindSurface(CameraSurfaceOwner.PICO)
        }
        onDispose {
            session.unbindSurface(CameraSurfaceOwner.PICO)
        }
    }

    // 对焦准星自动收起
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
                playPicoShutterPulse(shutterCurtainAlpha, viewfinderPulseAlpha)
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
                // 严格消费全屏触摸事件，防止穿透至桌面工作台
                detectTapGestures { }
            }
            .graphicsLayer {
                cameraDistance = 16f * density
                val scale = 0.88f + 0.12f * clamped
                scaleX = scale
                scaleY = scale
                translationY = (1f - clamped) * size.height * 0.96f
            }
            .background(PicoPalette.BodyVermilion)
            .drawBehind {
                // 顶缘极克制缎面红壳反光边线（#F9322C）
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            PicoPalette.HighlightRed.copy(alpha = 0.42f),
                            Color.Transparent,
                        ),
                        startY = 0f,
                        endY = 26.dp.toPx(),
                    )
                )
            }
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        val screenW = maxWidth
        // 外黑壳严格 65.3% W，内取景玻璃严格 48.1% W（四边黑框严格等宽）
        val outerBezelSize = screenW * 0.653f
        val innerGlassSize = screenW * 0.481f

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(onClose) {
                    detectVerticalDragGestures(
                        onDragStart = { swipeDragY = 0f },
                        onVerticalDrag = { _, dragAmount ->
                            if (dragAmount > 0f) swipeDragY += dragAmount
                        },
                        onDragEnd = {
                            if (swipeDragY > 140f && !session.isCapturing) {
                                tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                                onClose()
                            }
                            swipeDragY = 0f
                        },
                        onDragCancel = { swipeDragY = 0f },
                    )
                },
        ) {
            // 顶部极克制返回微标行（左角深栗红凹印微标，不破坏整机居中对称）
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(32.dp)
                        .clip(CircleShape)
                        .pointerInput(Unit) {
                            detectTapGestures {
                                if (!session.isCapturing) {
                                    tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                                    onClose()
                                }
                            }
                        },
                ) {
                    Canvas(modifier = Modifier.size(16.dp)) {
                        val sw = 1.8.dp.toPx()
                        val path = Path().apply {
                            moveTo(size.width * 0.2f, size.height * 0.35f)
                            lineTo(size.width * 0.5f, size.height * 0.68f)
                            lineTo(size.width * 0.8f, size.height * 0.35f)
                        }
                        drawPath(
                            path = path,
                            color = PicoPalette.DebossMaroon.copy(alpha = 0.72f),
                            style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // C2R01–C8R07：双重 1:1 绝对对称光学黑取景器
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(outerBezelSize)
                    .drawBehind {
                        // 仅施加同色相深红柔影（#B42220 → #961D1A），严禁脏黑投影
                        val corner = 48.dp.toPx()
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    PicoPalette.SoftShadowRed.copy(alpha = 0.55f),
                                    PicoPalette.DeepShadowRed.copy(alpha = 0.72f),
                                ),
                                startY = size.height * 0.45f,
                                endY = size.height + 16.dp.toPx(),
                            ),
                            topLeft = Offset(2.dp.toPx(), 10.dp.toPx()),
                            size = Size(size.width - 4.dp.toPx(), size.height + 4.dp.toPx()),
                            cornerRadius = CornerRadius(corner, corner),
                        )
                    },
            ) {
                // 外光学黑壳（纯光学黑 #000000 + 48dp 超椭圆 + 1.8dp 微凸红塑料唇边）
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(48.dp))
                        .background(PicoPalette.OpticalBlack)
                        .border(
                            width = 1.8.dp,
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    PicoPalette.HighlightRed,
                                    PicoPalette.BodyVermilion,
                                    PicoPalette.LipBottomRed,
                                )
                            ),
                            shape = RoundedCornerShape(48.dp),
                        ),
                ) {
                    // C3R01–C7R06：精准居中 1:1 CameraX 实时取景玻璃（48.1% W，21dp 圆角，四边等宽）
                    Box(
                        modifier = Modifier
                            .size(innerGlassSize)
                            .clip(RoundedCornerShape(21.dp))
                            .background(Color(0xFF0A0A0B))
                            .border(
                                width = 1.dp,
                                color = Color(0xFF1F1E22),
                                shape = RoundedCornerShape(21.dp),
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
                            PicoEmptyViewfinderFallback(
                                hasPermission = session.hasCameraPermission,
                                onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                                onOpenGallery = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                            )
                        }

                        // 实时胶片风格极克制色调同步 + 内缘 1px 玻璃下沉暗边 + 对焦准星
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val style = session.currentStyle
                            if (style.overlayAlpha > 0.005f) {
                                drawRect(color = style.overlayTint.copy(alpha = style.overlayAlpha))
                            }
                            // 内缘 1px 暗边营造玻璃下沉腔体感
                            drawRoundRect(
                                color = Color.Black.copy(alpha = 0.45f),
                                cornerRadius = CornerRadius(21.dp.toPx(), 21.dp.toPx()),
                                style = Stroke(width = 1.dp.toPx()),
                            )
                            focusPoint?.let { fp ->
                                drawCircle(
                                    color = PicoPalette.ShutterOrange,
                                    radius = 18.dp.toPx(),
                                    center = fp,
                                    style = Stroke(width = 1.6.dp.toPx()),
                                )
                                drawCircle(
                                    color = Color.White,
                                    radius = 2.dp.toPx(),
                                    center = fp,
                                )
                            }
                        }

                        // 机械黑幕快门帘脉冲（0-100ms）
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
            }

            Spacer(modifier = Modifier.height(22.dp))

            // R09.16 三键共水平轴线控制排（左右严格对称）
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
            ) {
                // 左键：C2R08–C3R09 透光橄榄亚克力闪光灯（Ø 48dp）
                PicoOliveFlashButton(
                    enabled = session.flashEnabled,
                    onClick = {
                        tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.CLICK)
                        session.toggleFlash()
                    },
                )

                // 中键：C4R08–C6R10 3D 橘橙球冠快门（红底座 Ø 90dp + 1dp 装配缝 + 橘橙球顶 Ø 77dp）
                PicoOrangeShutterButton(
                    scale = shutterScale,
                    onPressChanged = { pressed -> isShutterPressed = pressed },
                    onClick = { triggerCapture() },
                )

                // 右键：C7R08–C8R09 翻转镜头丝印环（Ø 51dp，刻意扁平无凸起无投影）
                PicoSilkscreenFlipButton(
                    onClick = {
                        tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK)
                        session.toggleLens()
                    },
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // R11–R12：中央纯白复古衬线微标 + 右侧凹印机械展开拨片「专业机身 ⤢」（与托盘右缘 15dp 对齐）
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 15.dp)
                    .height(34.dp),
            ) {
                Text(
                    text = "人生相机",
                    color = Color.White.copy(alpha = 0.94f),
                    fontFamily = LifeFonts.DisplaySerif,
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.sp,
                    letterSpacing = 1.6.sp,
                    modifier = Modifier.align(Alignment.Center),
                )

                // 右侧凹印机械展开拨片「专业机身 ⤢」（89×27dp 全圆角胶囊）
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .size(width = 89.dp, height = 27.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(PicoPalette.ToggleRecessRed)
                        .drawBehind {
                            // 顶内暗线（#A3201C）与底亮线（#F9322C）营造凹印机械压痕
                            val strokePx = 1.dp.toPx()
                            drawLine(
                                color = PicoPalette.BaseBottomRed,
                                start = Offset(10.dp.toPx(), strokePx * 1.4f),
                                end = Offset(size.width - 10.dp.toPx(), strokePx * 1.4f),
                                strokeWidth = strokePx,
                            )
                            drawLine(
                                color = PicoPalette.HighlightRed.copy(alpha = 0.85f),
                                start = Offset(10.dp.toPx(), size.height - strokePx * 1.1f),
                                end = Offset(size.width - 10.dp.toPx(), size.height - strokePx * 1.1f),
                                strokeWidth = strokePx,
                            )
                        }
                        .border(1.4.dp, PicoPalette.DebossMaroon, RoundedCornerShape(999.dp))
                        .pointerInput(Unit) {
                            detectTapGestures {
                                if (!session.isCapturing) {
                                    tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                                    onExpandToPro()
                                }
                            }
                        },
                ) {
                    Text(
                        text = "专业机身 ⤢",
                        color = PicoPalette.DebossMaroon,
                        fontFamily = LifeFonts.DisplaySerif,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        letterSpacing = 0.4.sp,
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // C1R12–C9R16：底部暗梅黑即影托盘（左右留 15dp 红壳边框，顶双圆角 9dp，3dp 内阴影）
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 15.dp)
                    .clip(RoundedCornerShape(topStart = 9.dp, topEnd = 9.dp))
                    .background(PicoPalette.PlumTrayDark)
                    .drawBehind {
                        // 顶缘 3dp 内阴影（#170D14）
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    PicoPalette.PlumTrayInnerShadow,
                                    Color.Transparent,
                                ),
                                startY = 0f,
                                endY = 6.dp.toPx(),
                            ),
                            size = Size(size.width, 6.dp.toPx()),
                        )
                    }
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            ) {
                if (memories.isEmpty()) {
                    PicoEmptyTrayHint(modifier = Modifier.align(Alignment.Center))
                } else {
                    PicoPolaroidTrayGrid(
                        memories = memories.take(6),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

/**
 * 左键：透光橄榄亚克力闪光灯（Ø 48dp）
 */
@Composable
private fun PicoOliveFlashButton(
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .pointerInput(enabled) {
                detectTapGestures { onClick() }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = size.minDimension * 0.5f
            val center = Offset(size.width * 0.5f, size.height * 0.5f)

            // 同色相深红柔影
            drawCircle(
                color = PicoPalette.DeepShadowRed.copy(alpha = 0.55f),
                radius = r,
                center = Offset(center.x, center.y + 3.dp.toPx()),
            )

            // 半透橄榄亚克力球顶（开启 #54461D / 关闭深红透底）
            val fillBrush = if (enabled) {
                Brush.radialGradient(
                    colors = listOf(
                        PicoPalette.OliveHighlightRim.copy(alpha = 0.92f),
                        PicoPalette.OliveCore,
                        PicoPalette.OliveWarmEdge,
                    ),
                    center = Offset(center.x - r * 0.25f, center.y - r * 0.28f),
                    radius = r * 1.25f,
                )
            } else {
                Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF9C2E1F),
                        Color(0xFF7B1F19),
                        Color(0xFF5D1510),
                    ),
                    center = Offset(center.x - r * 0.22f, center.y - r * 0.26f),
                    radius = r * 1.2f,
                )
            }
            drawCircle(brush = fillBrush, radius = r, center = center)

            // 亚克力顶缘亮边（#787B4B / #B67A4D）
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = if (enabled) {
                        listOf(PicoPalette.OliveHighlightRim, PicoPalette.OliveWarmEdge)
                    } else {
                        listOf(PicoPalette.HighlightRed.copy(alpha = 0.55f), PicoPalette.DebossMaroon)
                    }
                ),
                radius = r - 1.dp.toPx(),
                center = center,
                style = Stroke(width = 1.6.dp.toPx()),
            )

            // 内部蚀刻闪电标（#3B2C14）
            val boltColor = if (enabled) PicoPalette.OliveBoltEtch else Color(0xFF3A0C08)
            val w = size.width
            val h = size.height
            val bolt = Path().apply {
                moveTo(w * 0.55f, h * 0.25f)
                lineTo(w * 0.36f, h * 0.53f)
                lineTo(w * 0.50f, h * 0.53f)
                lineTo(w * 0.44f, h * 0.76f)
                lineTo(w * 0.65f, h * 0.47f)
                lineTo(w * 0.51f, h * 0.47f)
                close()
            }
            drawPath(path = bolt, color = boltColor)

            // 关闭态斜杠
            if (!enabled) {
                drawLine(
                    color = PicoPalette.BodyVermilion.copy(alpha = 0.85f),
                    start = Offset(w * 0.28f, h * 0.28f),
                    end = Offset(w * 0.72f, h * 0.72f),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

/**
 * 中键：3D 橘橙球冠快门（外凸红塑料底座环 Ø 90dp + 1dp 装配缝 #42280C + 橘橙球顶 Ø 77dp）
 */
@Composable
private fun PicoOrangeShutterButton(
    scale: Float,
    onPressChanged: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(90.dp)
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
        // 外凸红塑料底座环 Ø 90dp + 同色深红落影 #961D1A
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = size.minDimension * 0.5f
            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            drawCircle(
                color = PicoPalette.DeepShadowRed.copy(alpha = 0.75f),
                radius = r,
                center = Offset(center.x, center.y + 5.dp.toPx()),
            )
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        PicoPalette.HighlightRed,
                        PicoPalette.BaseMidRed,
                        PicoPalette.BaseBottomRed,
                    )
                ),
                radius = r,
                center = center,
            )
        }

        // 1dp 物理装配缝（#42280C）+ 饱和橘橙球顶 Ø 77dp（#F77602，顶高光 #FF8E1A，底缘 #E26700）
        Box(
            modifier = Modifier
                .size(77.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(CircleShape)
                .border(1.dp, PicoPalette.AssemblySeam, CircleShape)
                .padding(1.dp),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val r = size.minDimension * 0.5f
                val center = Offset(size.width * 0.5f, size.height * 0.5f)
                drawCircle(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            PicoPalette.ShutterOrangeTop,
                            PicoPalette.ShutterOrange,
                            PicoPalette.ShutterOrangeBottom,
                        )
                    ),
                    radius = r,
                    center = center,
                )
                // 顶缘克制球冠受光高光
                drawArc(
                    color = Color.White.copy(alpha = 0.24f),
                    startAngle = 215f,
                    sweepAngle = 110f,
                    useCenter = false,
                    topLeft = Offset(3.dp.toPx(), 3.dp.toPx()),
                    size = Size(size.width - 6.dp.toPx(), size.height - 6.dp.toPx()),
                    style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round),
                )
            }
        }
    }
}

/**
 * 右键：翻转镜头丝印环（Ø 51dp，完全扁平无凸起无投影，仅 1.5dp 深栗红 #4A0E06 细环 + 内部双旋转箭头）
 */
@Composable
private fun PicoSilkscreenFlipButton(
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(51.dp)
            .pointerInput(Unit) {
                detectTapGestures { onClick() }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 1.5.dp.toPx()
            val radius = size.minDimension * 0.5f - stroke
            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            // 外环丝印
            drawCircle(
                color = PicoPalette.DebossMaroon,
                radius = radius,
                center = center,
                style = Stroke(width = stroke),
            )
            // 内部双旋转箭头
            val arcInset = size.minDimension * 0.29f
            val arcSize = Size(size.width - arcInset * 2f, size.height - arcInset * 2f)
            val arcTopLeft = Offset(arcInset, arcInset)
            drawArc(
                color = PicoPalette.DebossMaroon,
                startAngle = 205f,
                sweepAngle = 135f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            drawArc(
                color = PicoPalette.DebossMaroon,
                startAngle = 25f,
                sweepAngle = 135f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            // 箭头尖角
            val arrowLen = 3.8.dp.toPx()
            val topTip = Offset(arcTopLeft.x + arcSize.width * 0.90f, arcTopLeft.y + arcSize.height * 0.26f)
            drawLine(
                PicoPalette.DebossMaroon,
                topTip,
                Offset(topTip.x - arrowLen, topTip.y - arrowLen * 0.25f),
                stroke,
                cap = StrokeCap.Round,
            )
            drawLine(
                PicoPalette.DebossMaroon,
                topTip,
                Offset(topTip.x + arrowLen * 0.2f, topTip.y - arrowLen),
                stroke,
                cap = StrokeCap.Round,
            )
            val bottomTip = Offset(arcTopLeft.x + arcSize.width * 0.10f, arcTopLeft.y + arcSize.height * 0.74f)
            drawLine(
                PicoPalette.DebossMaroon,
                bottomTip,
                Offset(bottomTip.x + arrowLen, bottomTip.y + arrowLen * 0.25f),
                stroke,
                cap = StrokeCap.Round,
            )
            drawLine(
                PicoPalette.DebossMaroon,
                bottomTip,
                Offset(bottomTip.x - arrowLen * 0.2f, bottomTip.y + arrowLen),
                stroke,
                cap = StrokeCap.Round,
            )
        }
    }
}

/**
 * 底部暗梅黑即影托盘 — 3 列纯粹拍立得缩略相纸网格（纯白相纸 #F7F6F3，经典宽下巴，零文字输入框）
 */
@Composable
private fun PicoPolaroidTrayGrid(
    memories: List<MemoryRecord>,
    modifier: Modifier = Modifier,
) {
    val rows = memories.chunked(3)
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier,
    ) {
        rows.forEach { rowItems ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                for (col in 0 until 3) {
                    val record = rowItems.getOrNull(col)
                    if (record != null) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(0.80f)
                                .clip(RoundedCornerShape(4.dp))
                                .background(PicoPalette.PolaroidPaper)
                                .padding(start = 5.dp, end = 5.dp, top = 5.dp, bottom = 14.dp),
                        ) {
                            AsyncImage(
                                model = File(record.photoPath),
                                contentDescription = "拍立得缩略图",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(Color(0xFF1F161D)),
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/**
 * 无照片时暗梅黑托盘内居中极简线框提示「轻按快门，即刻显影」
 */
@Composable
private fun PicoEmptyTrayHint(modifier: Modifier = Modifier) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier
                .size(width = 36.dp, height = 44.dp)
                .border(
                    width = 1.dp,
                    color = Color.White.copy(alpha = 0.24f),
                    shape = RoundedCornerShape(4.dp),
                )
                .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 11.dp)
                .border(
                    width = 0.8.dp,
                    color = Color.White.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(2.dp),
                ),
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "轻按快门，即刻显影",
            color = Color.White.copy(alpha = 0.56f),
            fontFamily = LifeFonts.DisplaySerif,
            fontSize = 12.sp,
            letterSpacing = 0.8.sp,
        )
    }
}

@Composable
private fun PicoEmptyViewfinderFallback(
    hasPermission: Boolean,
    onRequestPermission: () -> Unit,
    onOpenGallery: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp),
    ) {
        Text(
            text = if (hasPermission) "未检测到相机" else "需要相机权限",
            color = Color.White.copy(alpha = 0.82f),
            fontFamily = LifeFonts.DisplaySerif,
            fontSize = 12.sp,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(PicoPalette.ShutterOrange)
                .pointerInput(hasPermission) {
                    detectTapGestures {
                        if (hasPermission) onOpenGallery() else onRequestPermission()
                    }
                }
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Text(
                text = if (hasPermission) "从相册选图" else "开启相机",
                color = Color.White,
                fontFamily = LifeFonts.DisplaySerif,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

private suspend fun playPicoShutterPulse(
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
 * Pico Cam 实测像素色板（9×16 规范）。
 */
private object PicoPalette {
    val BodyVermilion = Color(0xFFEA2823)
    val HighlightRed = Color(0xFFF9322C)
    val SoftShadowRed = Color(0xFFB42220)
    val DeepShadowRed = Color(0xFF961D1A)
    val LipBottomRed = Color(0xFFC85052)
    val BaseMidRed = Color(0xFFE72A2B)
    val BaseBottomRed = Color(0xFFA3201C)
    val ToggleRecessRed = Color(0xFFDF2420)
    val DebossMaroon = Color(0xFF4A0E06)

    val OpticalBlack = Color(0xFF000000)

    val OliveCore = Color(0xFF54461D)
    val OliveHighlightRim = Color(0xFF787B4B)
    val OliveWarmEdge = Color(0xFFB67A4D)
    val OliveBoltEtch = Color(0xFF3B2C14)

    val AssemblySeam = Color(0xFF42280C)
    val ShutterOrange = Color(0xFFF77602)
    val ShutterOrangeTop = Color(0xFFFF8E1A)
    val ShutterOrangeBottom = Color(0xFFE26700)

    val PlumTrayDark = Color(0xFF2D1C27)
    val PlumTrayInnerShadow = Color(0xFF170D14)
    val PolaroidPaper = Color(0xFFF7F6F3)
}
