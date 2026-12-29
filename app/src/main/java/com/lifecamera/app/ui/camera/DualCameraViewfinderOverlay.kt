package com.lifecamera.app.ui.camera

import android.graphics.Bitmap
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val DualObsidianBg = Color(0xFF151418)
private val DualObsidianPressed = Color(0xFF0C0B0E)
private val DualAmberLed = Color(0xFFFF9D3B)
private val DualAmberGlow = Color(0xFFFFB866)
private val DualMetalTop = Color(0xFFE8E2D8)
private val DualMetalBottom = Color(0xFF6E6A66)

/**
 * 机械美学双矩形叠窗开关按键（支持 Pro 全屏机身与迷你 Pico Cam 极简微型版）：
 * - 激活时微凹下沉 + 琥珀橙 LED 指示点亮起 + `HapticCue.CLICK`；
 * - 零提示文字，不破坏取景器纯粹感。
 */
@Composable
internal fun DualViewfinderToggleButton(
    enabled: Boolean,
    compact: Boolean = false,
    interactive: Boolean = true,
    tactile: TactileEngine,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pressAnim = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val btnSize = if (compact) 28.dp else 34.dp
    val cornerDp = if (compact) 8.dp else 10.dp

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(btnSize)
            .graphicsLayer {
                val p = pressAnim.value.coerceIn(0f, 1f)
                val activeRecess = if (enabled) 0.03f else 0f
                val s = 1f - activeRecess - 0.06f * p
                scaleX = s
                scaleY = s
                translationY = (if (enabled) 0.8.dp.toPx() else 0f) + p * 1.2.dp.toPx()
            }
            .clip(RoundedCornerShape(cornerDp))
            .background(if (enabled) DualObsidianPressed.copy(alpha = 0.86f) else DualObsidianBg.copy(alpha = 0.72f))
            .border(
                width = 0.9.dp,
                brush = Brush.verticalGradient(
                    colors = if (enabled) {
                        listOf(DualAmberLed.copy(alpha = 0.78f), DualMetalBottom.copy(alpha = 0.65f))
                    } else {
                        listOf(DualMetalTop.copy(alpha = 0.42f), DualMetalBottom.copy(alpha = 0.35f))
                    },
                ),
                shape = RoundedCornerShape(cornerDp),
            )
            .pointerInput(interactive, enabled) {
                if (!interactive) return@pointerInput
                detectTapGestures(
                    onPress = {
                        scope.launch {
                            pressAnim.animateTo(1f, spring(dampingRatio = 0.76f, stiffness = 900f))
                        }
                        val released = tryAwaitRelease()
                        scope.launch {
                            pressAnim.animateTo(0f, spring(dampingRatio = 0.62f, stiffness = 620f))
                        }
                        if (released) {
                            tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.CLICK, volume = 0.75f)
                            onToggle()
                        }
                    },
                )
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val stroke = (if (compact) 1.25f else 1.45f).dp.toPx()
            val iconColor = if (enabled) Color(0xFFF6EFE4) else Color(0xFFD4CEC5).copy(alpha = 0.86f)

            // 主取景外框
            val outerLeft = w * 0.22f
            val outerTop = h * 0.24f
            val outerW = w * 0.56f
            val outerH = h * 0.52f
            drawRoundRect(
                color = iconColor,
                topLeft = Offset(outerLeft, outerTop),
                size = Size(outerW, outerH),
                cornerRadius = CornerRadius(2.4.dp.toPx(), 2.4.dp.toPx()),
                style = Stroke(width = stroke),
            )

            // 右上叠窗小矩形（激活时实心暖白，未激活时细描边）
            val pipW = outerW * 0.44f
            val pipH = outerH * 0.48f
            val pipLeft = outerLeft + outerW - pipW - 1.5.dp.toPx()
            val pipTop = outerTop + 1.5.dp.toPx()
            if (enabled) {
                drawRoundRect(
                    color = DualAmberGlow,
                    topLeft = Offset(pipLeft, pipTop),
                    size = Size(pipW, pipH),
                    cornerRadius = CornerRadius(1.4.dp.toPx(), 1.4.dp.toPx()),
                )
            } else {
                drawRoundRect(
                    color = iconColor,
                    topLeft = Offset(pipLeft, pipTop),
                    size = Size(pipW, pipH),
                    cornerRadius = CornerRadius(1.4.dp.toPx(), 1.4.dp.toPx()),
                    style = Stroke(width = stroke * 0.85f),
                )
            }

            // 激活态左上微型琥珀橙 LED 指示点
            if (enabled) {
                val ledCenter = Offset(w * 0.21f, h * 0.21f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(DualAmberLed.copy(alpha = 0.55f), Color.Transparent),
                        center = ledCenter,
                        radius = 4.2.dp.toPx(),
                    ),
                    radius = 4.2.dp.toPx(),
                    center = ledCenter,
                )
                drawCircle(
                    color = DualAmberLed,
                    radius = (if (compact) 1.6f else 2.0f).dp.toPx(),
                    center = ledCenter,
                )
            }
        }
    }
}

/**
 * 副镜头取景内容渲染器（支持并发真双摄 TextureView 与智能分时降级预演帧）：
 * - 显式采用 `PreviewView.ImplementationMode.COMPATIBLE`（TextureView）以支持 Compose 异形裁切与弹簧拖拽；
 * - 降级模式下显示上次另一侧抓拍帧或实时镜像参考帧，带克制微型铭牌 `SYNC · 分时双拍`（仅在足够空间且非 Pico 零文字态展示，配琥珀微 LED 点）；
 * - 两段式合拍第 2 阶段时点亮琥珀呼吸微光边。
 */
@Composable
internal fun DualSecondaryPreviewContent(
    captureMode: DualCaptureMode,
    fallbackBitmap: Bitmap?,
    isCapturingStageTwo: Boolean,
    showSyncLabel: Boolean,
    onSecondaryPreviewReady: (PreviewView) -> Unit,
    modifier: Modifier = Modifier,
) {
    val infiniteTransition = rememberInfiniteTransition(label = "dual_stage2_breath")
    val stageTwoPulse by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 420, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "dual_stage2_pulse",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0E0E12)),
    ) {
        if (captureMode == DualCaptureMode.HARDWARE_CONCURRENT) {
            AndroidView(
                factory = { ctx ->
                    PreviewView(ctx).apply {
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                        setBackgroundColor(android.graphics.Color.TRANSPARENT)
                        isClickable = false
                        isFocusable = false
                        setOnTouchListener { _, _ -> false }
                        onSecondaryPreviewReady(this)
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            // 仍挂载隐藏/就绪的 COMPATIBLE PreviewView 以便热切换或硬件重绑时立刻可用
            AndroidView(
                factory = { ctx ->
                    PreviewView(ctx).apply {
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                        setBackgroundColor(android.graphics.Color.TRANSPARENT)
                        isClickable = false
                        isFocusable = false
                        setOnTouchListener { _, _ -> false }
                        onSecondaryPreviewReady(this)
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = 0f },
            )

            if (fallbackBitmap != null && !fallbackBitmap.isRecycled) {
                Image(
                    bitmap = fallbackBitmap.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { scaleX = -1f },
                )
            } else {
                // 极简暗房对焦光学底纹，绝不黑屏报错
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0xFF1D1D24), Color(0xFF0B0B0F)),
                            center = Offset(size.width * 0.5f, size.height * 0.5f),
                            radius = size.maxDimension * 0.72f,
                        ),
                    )
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.5f
                    val r = size.minDimension * 0.22f
                    drawCircle(
                        color = Color.White.copy(alpha = 0.16f),
                        radius = r,
                        center = Offset(cx, cy),
                        style = Stroke(width = 1.dp.toPx()),
                    )
                    drawCircle(
                        color = DualAmberLed.copy(alpha = 0.55f),
                        radius = 2.5.dp.toPx(),
                        center = Offset(cx, cy),
                    )
                }
            }

            // 极克制微型机械铭牌 `SYNC · 分时双拍`（配琥珀微 LED 点；Pico 极简模式下仅保留微 LED 点）
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 5.dp, start = 4.dp, end = 4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xFF09090C).copy(alpha = 0.68f))
                    .padding(horizontal = if (showSyncLabel) 6.dp else 4.dp, vertical = 2.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(4.5.dp)
                        .clip(CircleShape)
                        .background(
                            if (isCapturingStageTwo) {
                                DualAmberGlow.copy(alpha = stageTwoPulse)
                            } else {
                                DualAmberLed
                            },
                        ),
                )
                if (showSyncLabel) {
                    Text(
                        text = "SYNC · 分时双拍",
                        color = Color(0xFFEBE5DC).copy(alpha = 0.88f),
                        fontFamily = LifeFonts.TechMono,
                        fontWeight = FontWeight.Medium,
                        fontSize = 7.5.sp,
                        letterSpacing = 0.4.sp,
                        maxLines = 1,
                    )
                }
            }
        }

        // 两段式合拍第 2 阶段琥珀呼吸微光
        if (isCapturingStageTwo) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(DualAmberLed.copy(alpha = 0.16f * stageTwoPulse)),
            )
        }
    }
}

/**
 * 可自由拖拽 + 四角安全区弹簧磁吸的 PiP 副取景窗：
 * - 支持 `CIRCLE` / `SQUIRCLE` / `CAPSULE` 异形裁切与 `1.5.dp` CNC 金属细边 + 柔和景深阴影；
 * - 轻点一键互换主副画面，双击循环切换 5 种取景框形状；
 * - 拖起时微放大 `1.04f` + 阴影加深，松手按速度预测落点并以弹簧（`0.72f / 380f`）吸附至四角安全区并触发 `HapticCue.TICK`。
 */
@Composable
internal fun DualSecondaryPipWindow(
    shape: DualLayoutShape,
    anchor: PipAnchor,
    captureMode: DualCaptureMode,
    fallbackBitmap: Bitmap?,
    isCapturingStageTwo: Boolean,
    swapGeneration: Int,
    showSyncLabel: Boolean,
    containerWidthPx: Float,
    containerHeightPx: Float,
    safeTopPx: Float,
    safeBottomPx: Float,
    safeSidePx: Float,
    tactile: TactileEngine,
    onSecondaryPreviewReady: (PreviewView) -> Unit,
    onSwapPrimarySecondary: () -> Unit,
    onCycleLayoutShape: () -> Unit,
    onAnchorCommitted: (PipAnchor) -> Unit,
    onPipBoundsInRootChanged: (Rect) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val targetRect = remember(shape, anchor, containerWidthPx, containerHeightPx, safeTopPx, safeBottomPx, safeSidePx) {
        DualCameraContract.computePipRect(
            shape = shape,
            anchor = anchor,
            containerWidth = containerWidthPx,
            containerHeight = containerHeightPx,
            safeTop = safeTopPx,
            safeBottom = safeBottomPx,
            safeSide = safeSidePx,
        )
    }

    val offsetX = remember { Animatable(targetRect.left) }
    val offsetY = remember { Animatable(targetRect.top) }
    val swapPulseAnim = remember { Animatable(1f) }
    var isDragging by remember { mutableStateOf(false) }

    val dragScale by animateFloatAsState(
        targetValue = if (isDragging) DualCameraContract.PIP_DRAG_SCALE else 1f,
        animationSpec = spring(
            dampingRatio = DualCameraContract.PIP_SNAP_SPRING_DAMPING,
            stiffness = DualCameraContract.PIP_SNAP_SPRING_STIFFNESS,
        ),
        label = "pip_drag_scale",
    )

    // 锚点或尺寸变化时以物理弹簧平滑落位
    LaunchedEffect(targetRect.left, targetRect.top) {
        if (!isDragging) {
            launch {
                offsetX.animateTo(
                    targetRect.left,
                    spring(
                        dampingRatio = DualCameraContract.PIP_SNAP_SPRING_DAMPING,
                        stiffness = DualCameraContract.PIP_SNAP_SPRING_STIFFNESS,
                    ),
                )
            }
            launch {
                offsetY.animateTo(
                    targetRect.top,
                    spring(
                        dampingRatio = DualCameraContract.PIP_SNAP_SPRING_DAMPING,
                        stiffness = DualCameraContract.PIP_SNAP_SPRING_STIFFNESS,
                    ),
                )
            }
        }
    }

    // 主副互换时触发物理弹簧过渡（dampingRatio = 0.78f, stiffness = 420f，零 fadeIn/fadeOut）
    LaunchedEffect(swapGeneration) {
        if (swapGeneration > 0) {
            swapPulseAnim.snapTo(0.86f)
            swapPulseAnim.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = DualCameraContract.SWAP_SPRING_DAMPING,
                    stiffness = DualCameraContract.SWAP_SPRING_STIFFNESS,
                ),
            )
        }
    }

    val pipShape: Shape = remember(shape) {
        when (shape) {
            DualLayoutShape.CIRCLE -> CircleShape
            DualLayoutShape.SQUIRCLE -> RoundedCornerShape(percent = 28)
            DualLayoutShape.CAPSULE -> RoundedCornerShape(percent = 50)
            else -> RoundedCornerShape(16.dp)
        }
    }

    val pipWidthDp = with(density) { targetRect.width.toDp() }
    val pipHeightDp = with(density) { targetRect.height.toDp() }
    val elevationDp: Dp = if (isDragging) 14.dp else 7.dp

    Box(
        modifier = modifier
            .offset { IntOffset(offsetX.value.roundToInt(), offsetY.value.roundToInt()) }
            .size(width = pipWidthDp, height = pipHeightDp)
            .onGloballyPositioned { coords ->
                onPipBoundsInRootChanged(coords.boundsInRoot())
            }
            .graphicsLayer {
                val s = dragScale * swapPulseAnim.value
                scaleX = s
                scaleY = s
            }
            .shadow(
                elevation = elevationDp,
                shape = pipShape,
                ambientColor = Color.Black.copy(alpha = 0.72f),
                spotColor = Color.Black.copy(alpha = 0.85f),
            )
            .clip(pipShape)
            .border(
                width = DualCameraContract.PIP_BORDER_DP.dp,
                brush = Brush.linearGradient(
                    colors = if (isCapturingStageTwo) {
                        listOf(DualAmberGlow, DualAmberLed, DualMetalTop)
                    } else {
                        listOf(
                            DualMetalTop.copy(alpha = 0.90f),
                            Color(0xFFA6A099).copy(alpha = 0.70f),
                            DualMetalBottom.copy(alpha = 0.85f),
                        )
                    },
                ),
                shape = pipShape,
            )
            .pointerInput(shape, containerWidthPx, containerHeightPx, safeTopPx, safeBottomPx, safeSidePx) {
                detectTapGestures(
                    onTap = {
                        tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.7f)
                        onSwapPrimarySecondary()
                    },
                    onDoubleTap = {
                        tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.CLICK, volume = 0.75f)
                        onCycleLayoutShape()
                    },
                )
            }
            .pointerInput(shape, containerWidthPx, containerHeightPx, safeTopPx, safeBottomPx, safeSidePx) {
                val velocityTracker = VelocityTracker()
                detectDragGestures(
                    onDragStart = {
                        isDragging = true
                        velocityTracker.resetTracking()
                        tactile.haptic(HapticCue.TICK)
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        val minX = safeSidePx * 0.5f
                        val maxX = (containerWidthPx - targetRect.width - safeSidePx * 0.5f).coerceAtLeast(minX)
                        val minY = safeTopPx * 0.5f
                        val maxY = (containerHeightPx - targetRect.height - safeBottomPx * 0.5f).coerceAtLeast(minY)
                        scope.launch {
                            offsetX.snapTo((offsetX.value + dragAmount.x).coerceIn(minX, maxX))
                            offsetY.snapTo((offsetY.value + dragAmount.y).coerceIn(minY, maxY))
                        }
                    },
                    onDragEnd = {
                        isDragging = false
                        val vel = velocityTracker.calculateVelocity()
                        val nextAnchor = DualCameraContract.resolveNearestAnchorWithInertia(
                            currentCenterX = offsetX.value + targetRect.width * 0.5f,
                            currentCenterY = offsetY.value + targetRect.height * 0.5f,
                            velocityXPxPerSec = vel.x,
                            velocityYPxPerSec = vel.y,
                            shape = shape,
                            containerWidth = containerWidthPx,
                            containerHeight = containerHeightPx,
                            safeTop = safeTopPx,
                            safeBottom = safeBottomPx,
                            safeSide = safeSidePx,
                        )
                        val snapRect = DualCameraContract.computePipRect(
                            shape = shape,
                            anchor = nextAnchor,
                            containerWidth = containerWidthPx,
                            containerHeight = containerHeightPx,
                            safeTop = safeTopPx,
                            safeBottom = safeBottomPx,
                            safeSide = safeSidePx,
                        )
                        onAnchorCommitted(nextAnchor)
                        tactile.haptic(HapticCue.TICK)
                        scope.launch {
                            launch {
                                offsetX.animateTo(
                                    snapRect.left,
                                    spring(
                                        dampingRatio = DualCameraContract.PIP_SNAP_SPRING_DAMPING,
                                        stiffness = DualCameraContract.PIP_SNAP_SPRING_STIFFNESS,
                                    ),
                                )
                            }
                            launch {
                                offsetY.animateTo(
                                    snapRect.top,
                                    spring(
                                        dampingRatio = DualCameraContract.PIP_SNAP_SPRING_DAMPING,
                                        stiffness = DualCameraContract.PIP_SNAP_SPRING_STIFFNESS,
                                    ),
                                )
                            }
                        }
                    },
                    onDragCancel = {
                        isDragging = false
                        scope.launch {
                            launch {
                                offsetX.animateTo(
                                    targetRect.left,
                                    spring(
                                        dampingRatio = DualCameraContract.PIP_SNAP_SPRING_DAMPING,
                                        stiffness = DualCameraContract.PIP_SNAP_SPRING_STIFFNESS,
                                    ),
                                )
                            }
                            launch {
                                offsetY.animateTo(
                                    targetRect.top,
                                    spring(
                                        dampingRatio = DualCameraContract.PIP_SNAP_SPRING_DAMPING,
                                        stiffness = DualCameraContract.PIP_SNAP_SPRING_STIFFNESS,
                                    ),
                                )
                            }
                        }
                    },
                )
            },
    ) {
        DualSecondaryPreviewContent(
            captureMode = captureMode,
            fallbackBitmap = fallbackBitmap,
            isCapturingStageTwo = isCapturingStageTwo,
            showSyncLabel = showSyncLabel && shape != DualLayoutShape.CAPSULE,
            onSecondaryPreviewReady = onSecondaryPreviewReady,
        )
    }
}

/**
 * 分屏模式下居中于 2dp 深黑分隔线的微型机械互换钮（`⇅` / `⇄`）。
 */
@Composable
internal fun DualSplitDividerSwapButton(
    isHorizontalSplit: Boolean,
    tactile: TactileEngine,
    onSwap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pressAnim = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(30.dp)
            .graphicsLayer {
                val p = pressAnim.value.coerceIn(0f, 1f)
                val s = 1f - 0.10f * p
                scaleX = s
                scaleY = s
            }
            .clip(CircleShape)
            .background(DualObsidianBg.copy(alpha = 0.92f))
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(DualMetalTop.copy(alpha = 0.72f), DualMetalBottom.copy(alpha = 0.65f)),
                ),
                shape = CircleShape,
            )
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        scope.launch { pressAnim.animateTo(1f, spring(dampingRatio = 0.76f, stiffness = 900f)) }
                        val released = tryAwaitRelease()
                        scope.launch { pressAnim.animateTo(0f, spring(dampingRatio = 0.62f, stiffness = 620f)) }
                        if (released) {
                            tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.75f)
                            onSwap()
                        }
                    },
                )
            },
    ) {
        Text(
            text = if (isHorizontalSplit) "⇄" else "⇅",
            color = Color(0xFFF3ECE1),
            fontFamily = LifeFonts.TechMono,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
        )
    }
}

/**
 * 双摄 5 形态直选暗黑磨砂黑曜石胶囊条（零设置页，纯弹簧位移缩放无 fadeIn/fadeOut）：
 * 顺序：圆形 · 超椭圆方窗 · 胶囊 · 上下分屏 · 左右分屏。
 */
@Composable
internal fun DualLayoutShapeCapsuleBar(
    visible: Boolean,
    selectedShape: DualLayoutShape,
    tactile: TactileEngine,
    onSelectShape: (DualLayoutShape) -> Unit,
    modifier: Modifier = Modifier,
) {
    val reveal by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = spring(
            dampingRatio = DualCameraContract.SWAP_SPRING_DAMPING,
            stiffness = DualCameraContract.SWAP_SPRING_STIFFNESS,
        ),
        label = "dual_shape_capsule_reveal",
    )
    if (reveal <= 0.01f) return

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .graphicsLayer {
                val s = 0.86f + 0.14f * reveal
                scaleX = s
                scaleY = s
                translationY = (1f - reveal) * 18.dp.toPx()
                alpha = reveal.coerceIn(0f, 1f)
            }
            .height(34.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(DualObsidianBg.copy(alpha = 0.86f))
            .border(
                width = 0.8.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(DualMetalTop.copy(alpha = 0.34f), DualMetalBottom.copy(alpha = 0.28f)),
                ),
                shape = RoundedCornerShape(999.dp),
            )
            .padding(horizontal = 6.dp),
    ) {
        for (shape in DualLayoutShape.entries) {
            val active = shape == selectedShape
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(if (active) Color(0xFF28262E) else Color.Transparent)
                    .pointerInput(shape) {
                        detectTapGestures {
                            tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.7f)
                            onSelectShape(shape)
                        }
                    },
            ) {
                Canvas(modifier = Modifier.size(16.dp)) {
                    val c = if (active) DualAmberGlow else Color(0xFFCCC6BC).copy(alpha = 0.76f)
                    val sw = 1.35.dp.toPx()
                    val w = size.width
                    val h = size.height
                    when (shape) {
                        DualLayoutShape.CIRCLE -> {
                            drawCircle(color = c, radius = w * 0.40f, style = Stroke(width = sw))
                        }
                        DualLayoutShape.SQUIRCLE -> {
                            drawRoundRect(
                                color = c,
                                topLeft = Offset(w * 0.16f, h * 0.10f),
                                size = Size(w * 0.68f, h * 0.80f),
                                cornerRadius = CornerRadius(3.5.dp.toPx(), 3.5.dp.toPx()),
                                style = Stroke(width = sw),
                            )
                        }
                        DualLayoutShape.CAPSULE -> {
                            drawRoundRect(
                                color = c,
                                topLeft = Offset(w * 0.28f, h * 0.06f),
                                size = Size(w * 0.44f, h * 0.88f),
                                cornerRadius = CornerRadius(w * 0.22f, w * 0.22f),
                                style = Stroke(width = sw),
                            )
                        }
                        DualLayoutShape.SPLIT_VERTICAL -> {
                            drawRoundRect(
                                color = c,
                                topLeft = Offset(w * 0.12f, h * 0.10f),
                                size = Size(w * 0.76f, h * 0.80f),
                                cornerRadius = CornerRadius(2.2.dp.toPx(), 2.2.dp.toPx()),
                                style = Stroke(width = sw),
                            )
                            drawLine(
                                color = c,
                                start = Offset(w * 0.14f, h * 0.50f),
                                end = Offset(w * 0.86f, h * 0.50f),
                                strokeWidth = sw,
                                cap = StrokeCap.Round,
                            )
                        }
                        DualLayoutShape.SPLIT_HORIZONTAL -> {
                            drawRoundRect(
                                color = c,
                                topLeft = Offset(w * 0.10f, h * 0.14f),
                                size = Size(w * 0.80f, h * 0.72f),
                                cornerRadius = CornerRadius(2.2.dp.toPx(), 2.2.dp.toPx()),
                                style = Stroke(width = sw),
                            )
                            drawLine(
                                color = c,
                                start = Offset(w * 0.50f, h * 0.16f),
                                end = Offset(w * 0.50f, h * 0.84f),
                                strokeWidth = sw,
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                }
            }
        }
    }
}
