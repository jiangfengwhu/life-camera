package com.lifecamera.app.ui.museum

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.MomentDefinition
import com.lifecamera.app.shaders.curvedGalleryWallOverlay
import com.lifecamera.app.shaders.starlightHeadlinerBackground
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 劳斯莱斯星空顶 3D 圆柱弧形画廊展厅主空间（全 App 零底部导航栏）：
 * - 背景：AGSL `StarlightHeadlinerShader` 深邃丝绒午夜星空顶（3 层光纤星点微呼吸 + 陀螺仪微视差 + 显影星光涟漪）
 * - 顶部栏区：
 *   - 顶部居中：极简星银「下拉拍一张～」拉手，支持点击或向下拖拽 1:1 跟手无缝唤起迷你朱红 Pico Cam
 *   - 左上：「人生相机」标识与清透状态副标
 *   - 右上：深空星光玻璃徽章胶囊（`徽章 N`）进入我的徽章
 * - 中央展品区：3D 圆柱弧形环绕画廊墙（`CylindricalWallPhysics`）
 *   - 同时渲染最多 3 张实体装裱画框（左/中/右），左右相邻画框沿圆柱弧面内弯透视、硬件虚化并微露 14%–18% 边缘
 *   - 左右拖动 1:1 连续旋转圆柱画廊墙，松手弹簧吸合 + `HapticCue.TICK`；轻触左右虚化边缘自动旋转切换
 *   - 拍照后新照片直接在居中 3D 画框内播放 AGSL 显影水波纹（零弹窗中断）
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun MuseumGalleryScreen(
    memories: List<MemoryRecord>,
    catalogById: Map<String, MomentDefinition>,
    unlockedBadgeCount: Int,
    currentIndex: Int,
    onCurrentIndexChange: (Int) -> Unit,
    dimAmount: Float,
    tactile: TactileEngine,
    tiltX: Float,
    tiltY: Float,
    onOpenRelicBox: () -> Unit,
    onSelectExhibit: (MemoryRecord) -> Unit,
    onTriggerPullDownCamera: () -> Unit,
    onPullDownDragDelta: (deltaPx: Float) -> Unit,
    onPullDownDragEnd: (velocityY: Float) -> Unit,
    modifier: Modifier = Modifier,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    onBrassBadgeAnchorChanged: (Offset) -> Unit = {},
    brassBadgePulseNonce: Int = 0,
    developingRecordId: String? = null,
    developProgress: Float = 1f,
    pullDownOffsetYPx: Float = 0f,
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    // 连续时间轴驱动劳斯莱斯星空顶光纤星点微呼吸与画框内显影水波纹
    var timeSeconds by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val startNanos = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                timeSeconds = ((now - startNanos) / 1_000_000_000.0).toFloat()
            }
        }
    }

    val safeIndex = if (memories.isEmpty()) 0 else currentIndex.coerceIn(0, memories.lastIndex)

    // 3D 圆柱弧形画廊墙连续旋转位置状态（0f .. memories.lastIndex）
    val scrollPosition = remember { Animatable(safeIndex.toFloat()) }
    val singleOverscrollX = remember { Animatable(0f) }
    var activeSnapJob by remember { mutableStateOf<Job?>(null) }
    var isHorizontalDragging by remember { mutableStateOf(false) }
    var stageWidthPx by remember { mutableFloatStateOf(1080f) }
    var rootTopYInRoot by remember { mutableFloatStateOf(0f) }
    var stageTopYInRoot by remember { mutableFloatStateOf(0f) }
    var stageBottomYInRoot by remember { mutableFloatStateOf(Float.MAX_VALUE) }

    val latestMemoriesSize by rememberUpdatedState(memories.size)
    val latestOnPullDownDragDelta by rememberUpdatedState(onPullDownDragDelta)
    val latestOnPullDownDragEnd by rememberUpdatedState(onPullDownDragEnd)

    // 外部索引变更（例如拍照新挂画至 index 0 或删除照片）时平滑同步圆柱位置
    LaunchedEffect(safeIndex, memories.size) {
        if (memories.isEmpty()) {
            activeSnapJob?.cancel()
            scrollPosition.snapTo(0f)
        } else if (!isHorizontalDragging && abs(scrollPosition.value - safeIndex.toFloat()) > 0.005f) {
            val fromOverscroll = scrollPosition.value < 0f || scrollPosition.value > memories.lastIndex.toFloat()
            activeSnapJob?.cancel()
            activeSnapJob = scope.launch {
                scrollPosition.animateTo(
                    targetValue = safeIndex.toFloat(),
                    animationSpec = if (fromOverscroll) CylindricalWallPhysics.BoundaryReturnSpring else CylindricalWallPhysics.SnapSpring,
                )
            }
        }
    }

    fun animateToSlot(targetIndex: Int) {
        if (memories.isEmpty()) return
        val clampedTarget = targetIndex.coerceIn(0, memories.lastIndex)
        val fromOverscroll = scrollPosition.value < 0f || scrollPosition.value > memories.lastIndex.toFloat()
        val changed = clampedTarget != safeIndex
        if (changed) {
            tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.78f)
            onCurrentIndexChange(clampedTarget)
        }
        activeSnapJob?.cancel()
        activeSnapJob = scope.launch {
            scrollPosition.animateTo(
                targetValue = clampedTarget.toFloat(),
                animationSpec = if (fromOverscroll) CylindricalWallPhysics.BoundaryReturnSpring else CylindricalWallPhysics.SnapSpring,
            )
        }
    }

    val latestAnimateToSlot by rememberUpdatedState(::animateToSlot)

    val activeDevelopGlow = remember(developingRecordId, developProgress) {
        if (developingRecordId == null) {
            0f
        } else {
            sin(developProgress.coerceIn(0f, 1f) * PI).toFloat().coerceIn(0f, 1f)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                rootTopYInRoot = coords.positionInRoot().y
            }
            .starlightHeadlinerBackground(
                timeSeconds = timeSeconds,
                tiltX = tiltX,
                tiltY = tiltY,
                dimAmount = dimAmount,
                developGlow = activeDevelopGlow,
            )
            // 环形弯曲实体展墙建筑空间层（位于纯黑星空穹顶之下，墙面立柱拼缝与圆柱画框同角速度旋转）
            .curvedGalleryWallOverlay(
                wallPhase = scrollPosition.value,
                tiltX = tiltX,
                tiltY = tiltY,
                dimAmount = dimAmount,
                developGlow = activeDevelopGlow,
            )
            // 统一 touchSlop 方向锁定手势调度（Initial 通道）：
            // - 手指按下与未超过 touchSlop 的短按绝不消费事件，确保中央画框/铭牌/侧边/徽章胶囊 100% 灵敏点击；
            // - |dx| > touchSlop && |dx| > |dy|（在 3D 展墙区域内）锁定横向 3D 圆柱旋转；
            // - dy > touchSlop && |dy| > |dx| 锁定纵向 1:1 实时跟手下拉迷你朱红 Pico Cam。
            .pointerInput(Unit) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(
                        requireUnconsumed = false,
                        pass = PointerEventPass.Initial,
                    )
                    val downRootY = rootTopYInRoot + down.position.y
                    val startedInStage = downRootY in stageTopYInRoot..stageBottomYInRoot

                    var totalDx = 0f
                    var totalDy = 0f
                    var dragPos = scrollPosition.value
                    var lockedAxis = GalleryGestureAxis.NONE
                    val velocityTracker = VelocityTracker().apply {
                        addPosition(down.uptimeMillis, down.position)
                    }

                    while (true) {
                        val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                        val pressedCount = event.changes.count { it.pressed }
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null || !change.pressed || pressedCount >= 2) {
                            when (lockedAxis) {
                                GalleryGestureAxis.HORIZONTAL_CYLINDER -> {
                                    isHorizontalDragging = false
                                    val count = latestMemoriesSize
                                    if (count <= 1) {
                                        scope.launch {
                                            singleOverscrollX.animateTo(
                                                targetValue = 0f,
                                                animationSpec = spring(
                                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                                    stiffness = 460f,
                                                ),
                                            )
                                        }
                                    } else {
                                        val vx = if (pressedCount >= 2) 0f else velocityTracker.calculateVelocity().x
                                        val targetIdx = CylindricalWallPhysics.resolveTargetIndex(
                                            currentPos = scrollPosition.value,
                                            velocityPxPerSec = vx,
                                            itemCount = count,
                                        )
                                        latestAnimateToSlot(targetIdx)
                                    }
                                }
                                GalleryGestureAxis.VERTICAL_PULL_DOWN -> {
                                    val vy = if (pressedCount >= 2) 0f else velocityTracker.calculateVelocity().y
                                    latestOnPullDownDragEnd(vy)
                                }
                                GalleryGestureAxis.NONE, GalleryGestureAxis.IGNORED -> Unit
                            }
                            break
                        }

                        val delta = change.position - change.previousPosition
                        totalDx += delta.x
                        totalDy += delta.y
                        velocityTracker.addPosition(change.uptimeMillis, change.position)

                        if (lockedAxis == GalleryGestureAxis.NONE) {
                            val resolved = GalleryGestureLockContract.resolveAxis(
                                totalDx = totalDx,
                                totalDy = totalDy,
                                touchSlopPx = touchSlop,
                                allowHorizontal = startedInStage,
                            )
                            if (resolved == GalleryGestureAxis.IGNORED) {
                                // 非目标方向（例如向上滑动）：不消费事件直接退出
                                break
                            }
                            if (resolved != GalleryGestureAxis.NONE) {
                                lockedAxis = resolved
                                if (lockedAxis == GalleryGestureAxis.HORIZONTAL_CYLINDER) {
                                    isHorizontalDragging = true
                                    activeSnapJob?.cancel()
                                    dragPos = scrollPosition.value
                                }
                                change.consume()
                                // 首次锁定时平滑衔接已累计的位移
                                if (lockedAxis == GalleryGestureAxis.HORIZONTAL_CYLINDER) {
                                    val count = latestMemoriesSize
                                    if (count <= 1) {
                                        val damped = (totalDx * 0.14f).coerceIn(-22f, 22f)
                                        scope.launch { singleOverscrollX.snapTo(damped) }
                                    } else {
                                        val dragStepPx = (stageWidthPx * CylindricalWallPhysics.DRAG_STEP_WIDTH_RATIO)
                                            .coerceAtLeast(1f)
                                        dragPos = CylindricalWallPhysics.applyDragDelta(
                                            currentPos = dragPos,
                                            deltaX = delta.x,
                                            dragStepPx = dragStepPx,
                                            itemCount = count,
                                        )
                                        val targetPos = dragPos
                                        scope.launch { scrollPosition.snapTo(targetPos) }
                                    }
                                } else if (lockedAxis == GalleryGestureAxis.VERTICAL_PULL_DOWN) {
                                    latestOnPullDownDragDelta(delta.y)
                                }
                            }
                        } else {
                            change.consume()
                            if (lockedAxis == GalleryGestureAxis.HORIZONTAL_CYLINDER) {
                                val count = latestMemoriesSize
                                if (count <= 1) {
                                    val damped = (totalDx * 0.14f).coerceIn(-22f, 22f)
                                    scope.launch { singleOverscrollX.snapTo(damped) }
                                } else {
                                    val dragStepPx = (stageWidthPx * CylindricalWallPhysics.DRAG_STEP_WIDTH_RATIO)
                                        .coerceAtLeast(1f)
                                    dragPos = CylindricalWallPhysics.applyDragDelta(
                                        currentPos = dragPos,
                                        deltaX = delta.x,
                                        dragStepPx = dragStepPx,
                                        itemCount = count,
                                    )
                                    val targetPos = dragPos
                                    scope.launch { scrollPosition.snapTo(targetPos) }
                                }
                            } else if (lockedAxis == GalleryGestureAxis.VERTICAL_PULL_DOWN) {
                                latestOnPullDownDragDelta(delta.y)
                            }
                        }
                    }
                }
            },
    ) {
        // 内部展厅内容随迷你 Pico Cam 底缘 1:1 同步下移（零割裂空隙、背景星空不动零抖动）
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = pullDownOffsetYPx
                }
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            // 1. 顶部居中星银「下拉拉手（Pull Handle）」与克制轻柔提示（充裕垂直留白，绝不拥挤）
            MuseumTopPullHandle(
                onClick = onTriggerPullDownCamera,
                modifier = Modifier.padding(top = 4.dp),
            )

            Spacer(modifier = Modifier.height(10.dp))

            // 2. 星空展厅顶栏（左上「人生相机」+ 右上「徽章 N」星光玻璃胶囊，双层纯黑曜石星点安全衬底防撞字）
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 4.dp),
            ) {
                Column(
                    modifier = Modifier.drawBehind {
                        val haloR = maxOf(size.width * 0.78f, size.height * 1.35f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFF010102).copy(alpha = 0.76f),
                                    Color(0xFF010102).copy(alpha = 0.36f),
                                    Color.Transparent,
                                ),
                                center = Offset(size.width * 0.44f, size.height * 0.50f),
                                radius = haloR,
                            ),
                            radius = haloR,
                            center = Offset(size.width * 0.44f, size.height * 0.50f),
                        )
                    },
                ) {
                    Text(
                        text = "人生相机",
                        color = Color(0xFFF6F7FB),
                        fontFamily = FontFamily.SansSerif,
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp,
                        letterSpacing = 0.8.sp,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    val activeDisplayIndex = if (memories.isEmpty()) {
                        0
                    } else {
                        scrollPosition.value.roundToInt().coerceIn(0, memories.lastIndex)
                    }
                    val gallerySubLabel = if (memories.isEmpty()) {
                        "今天还没拍照哦 ✨"
                    } else {
                        val idxStr = (activeDisplayIndex + 1).toString().padStart(2, '0')
                        "NO.$idxStr · 35MM"
                    }
                    Text(
                        text = gallerySubLabel,
                        color = Color(0xFFA5AEBE),
                        fontFamily = if (memories.isEmpty()) FontFamily.SansSerif else LifeFonts.TechMono,
                        fontWeight = FontWeight.Medium,
                        fontSize = if (memories.isEmpty()) 11.sp else 10.sp,
                        letterSpacing = if (memories.isEmpty()) 0.35.sp else 0.9.sp,
                    )
                }

                // 右上角：深空星光玻璃徽章胶囊（`徽章 N`）
                MuseumHeaderBrassBadgePill(
                    unlockedCount = unlockedBadgeCount,
                    pulseNonce = brassBadgePulseNonce,
                    onClick = onOpenRelicBox,
                    modifier = Modifier
                        .drawBehind {
                            val haloR = maxOf(size.width * 0.85f, size.height * 1.45f)
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        Color(0xFF010102).copy(alpha = 0.72f),
                                        Color(0xFF010102).copy(alpha = 0.28f),
                                        Color.Transparent,
                                    ),
                                    center = center,
                                    radius = haloR,
                                ),
                                radius = haloR,
                                center = center,
                            )
                        }
                        .onGloballyPositioned { coords ->
                            onBrassBadgeAnchorChanged(coords.boundsInRoot().center)
                        },
                )
            }

            // 3. 展厅中央 3D 圆柱弧形环绕画廊墙（最多渲染左/中/右 3 帧，零 fadeIn/fadeOut/Crossfade）
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(bottom = 22.dp)
                    .onGloballyPositioned { coords ->
                        stageWidthPx = coords.size.width.toFloat().coerceAtLeast(1f)
                        val b = coords.boundsInRoot()
                        stageTopYInRoot = b.top
                        stageBottomYInRoot = b.bottom
                    },
            ) {
                if (memories.isEmpty()) {
                    // 空展厅：中央悬浮星空邀请画框
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                translationX = singleOverscrollX.value
                            },
                    ) {
                        MuseumArtworkFrame(
                            record = null,
                            frameStyle = MuseumFrameStyle.WALNUT,
                            tiltX = tiltX,
                            tiltY = tiltY,
                            onEmptyFrameClick = onTriggerPullDownCamera,
                            widthFraction = CylindricalWallPhysics.FRAME_WIDTH_FRACTION,
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        MuseumBrassPlaque(
                            record = null,
                            moment = null,
                            tiltX = tiltX,
                            tiltY = tiltY,
                            onClick = onTriggerPullDownCamera,
                        )
                    }
                } else {
                    val centerSlot = scrollPosition.value.roundToInt().coerceIn(0, memories.lastIndex)
                    val visibleSlots = ((centerSlot - 1)..(centerSlot + 1)).filter { it in memories.indices }

                    for (slotIndex in visibleSlots) {
                        val record = memories[slotIndex]
                        val moment = record.badgeId?.let { catalogById[it] }
                        val delta = slotIndex - scrollPosition.value
                        val absDelta = abs(delta)

                        val styles = MuseumFrameStyle.entries
                        val defaultStyle = styles[slotIndex % styles.size]
                        val matTheme = ExhibitMatTheme.resolve(record.matTheme, defaultStyle)

                        val tx = CylindricalWallPhysics.computeTranslationXPx(delta, stageWidthPx)
                        val tyDp = CylindricalWallPhysics.computeVerticalArcOffsetDp(delta)
                        val rotY = CylindricalWallPhysics.computeRotationYDeg(delta)
                        val scale = CylindricalWallPhysics.computeScale(delta)
                        val blurDp = CylindricalWallPhysics.computeBlurDp(delta)
                        val dimAlpha = CylindricalWallPhysics.computeDepthDimAlpha(delta)
                        val rimGlowAlpha = CylindricalWallPhysics.computeSideRimGlowAlpha(delta)
                        val wallContactShadowAlpha = CylindricalWallPhysics.computeWallContactShadowAlpha(delta)
                        val z = CylindricalWallPhysics.computeZIndex(delta)
                        val plaqueAlpha = (1f - absDelta * 0.85f).coerceIn(0f, 1f)
                        val isDeveloping = record.id == developingRecordId && developProgress < 0.999f
                        val isCenterSlot = slotIndex == centerSlot && absDelta < 0.28f

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .zIndex(z)
                                .graphicsLayer {
                                    cameraDistance = CylindricalWallPhysics.CAMERA_DISTANCE_FACTOR * density.density
                                    translationX = tx + if (memories.size <= 1) singleOverscrollX.value else 0f
                                    // 沿环形弯曲墙面自然下沉透视弧度，让左右画框紧密贴合弯曲展墙
                                    translationY = tyDp.dp.toPx()
                                    rotationY = rotY
                                    scaleX = scale
                                    scaleY = scale
                                }
                                .then(
                                    if (blurDp > 0.1f) {
                                        Modifier.blur(
                                            radius = blurDp.dp,
                                            edgeTreatment = BlurredEdgeTreatment.Unbounded,
                                        )
                                    } else {
                                        Modifier
                                    }
                                ),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .drawBehind {
                                        // 贴合环形曲墙的定向深暗贴墙投影（外侧退后墙缝方向加厚压深，令画框“钉”在曲墙上而非悬浮卡片）
                                        if (wallContactShadowAlpha > 0.005f) {
                                            val shiftDir = if (delta < 0f) -1f else 1f
                                            val padX = 14.dp.toPx()
                                            val padY = 10.dp.toPx()
                                            val shadowOffsetX = shiftDir * 12.dp.toPx() * absDelta.coerceAtMost(1.1f)
                                            val shadowOffsetY = 6.dp.toPx() * absDelta.coerceAtMost(1.1f)
                                            val shadowBrush = if (delta < 0f) {
                                                Brush.horizontalGradient(
                                                    colorStops = arrayOf(
                                                        0.00f to Color(0xFF010102).copy(alpha = wallContactShadowAlpha),
                                                        0.36f to Color(0xFF010102).copy(alpha = wallContactShadowAlpha * 0.72f),
                                                        0.78f to Color(0xFF010102).copy(alpha = wallContactShadowAlpha * 0.24f),
                                                        1.00f to Color.Transparent,
                                                    ),
                                                )
                                            } else {
                                                Brush.horizontalGradient(
                                                    colorStops = arrayOf(
                                                        0.00f to Color.Transparent,
                                                        0.22f to Color(0xFF010102).copy(alpha = wallContactShadowAlpha * 0.24f),
                                                        0.64f to Color(0xFF010102).copy(alpha = wallContactShadowAlpha * 0.72f),
                                                        1.00f to Color(0xFF010102).copy(alpha = wallContactShadowAlpha),
                                                    ),
                                                )
                                            }
                                            drawRoundRect(
                                                brush = shadowBrush,
                                                topLeft = Offset(shadowOffsetX - padX * 0.5f, shadowOffsetY - padY * 0.25f),
                                                size = androidx.compose.ui.geometry.Size(
                                                    size.width + padX,
                                                    size.height + padY,
                                                ),
                                                cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
                                            )
                                        }
                                    }
                                    .drawWithContent {
                                        drawContent()
                                        if (dimAlpha > 0.005f) {
                                            // 方向性 3D 圆柱曲率景深暗角：贴墙外侧缘重度压暗融入弯曲墙影，朝向观众的内侧露边保持通透
                                            val nearAlpha = (dimAlpha * 0.62f).coerceIn(0f, 0.40f)
                                            val midAlpha = (dimAlpha * 1.05f).coerceIn(0f, 0.48f)
                                            val farAlpha = (dimAlpha * 1.62f).coerceIn(0f, 0.68f)
                                            val dimColors = if (delta < 0f) {
                                                listOf(
                                                    CylindricalWallPhysics.DEPTH_DIM_COLOR.copy(alpha = farAlpha),
                                                    CylindricalWallPhysics.DEPTH_DIM_COLOR.copy(alpha = midAlpha),
                                                    CylindricalWallPhysics.DEPTH_DIM_COLOR.copy(alpha = nearAlpha),
                                                )
                                            } else {
                                                listOf(
                                                    CylindricalWallPhysics.DEPTH_DIM_COLOR.copy(alpha = nearAlpha),
                                                    CylindricalWallPhysics.DEPTH_DIM_COLOR.copy(alpha = midAlpha),
                                                    CylindricalWallPhysics.DEPTH_DIM_COLOR.copy(alpha = farAlpha),
                                                )
                                            }
                                            drawRect(
                                                brush = Brush.horizontalGradient(colors = dimColors),
                                            )
                                        }
                                        if (rimGlowAlpha > 0.005f) {
                                            // 弯曲退后画框朝向观众一侧的极细微星银漫反射边光
                                            val rimColor = Color(0xFFCFE4FF).copy(alpha = rimGlowAlpha)
                                            val rimBrush = if (delta < 0f) {
                                                Brush.horizontalGradient(
                                                    colorStops = arrayOf(
                                                        0.00f to Color.Transparent,
                                                        0.78f to Color.Transparent,
                                                        0.94f to rimColor.copy(alpha = rimGlowAlpha * 0.45f),
                                                        1.00f to rimColor,
                                                    ),
                                                )
                                            } else {
                                                Brush.horizontalGradient(
                                                    colorStops = arrayOf(
                                                        0.00f to rimColor,
                                                        0.06f to rimColor.copy(alpha = rimGlowAlpha * 0.45f),
                                                        0.22f to Color.Transparent,
                                                        1.00f to Color.Transparent,
                                                    ),
                                                )
                                            }
                                            drawRect(brush = rimBrush)
                                        }
                                        // 居中 3D 画框承接穹顶射灯锥形聚光：顶部边框倒角极细腻暖白受光微辉
                                        val centerSpotlightWeight = (1f - absDelta * 2.2f).coerceIn(0f, 1f)
                                        if (centerSpotlightWeight > 0.01f) {
                                            val topGlintH = (size.height * 0.14f).coerceAtLeast(12.dp.toPx())
                                            drawRect(
                                                brush = Brush.verticalGradient(
                                                    colors = listOf(
                                                        Color(0xFFFFF6E8).copy(alpha = 0.095f * centerSpotlightWeight),
                                                        Color(0xFFFFF6E8).copy(alpha = 0.024f * centerSpotlightWeight),
                                                        Color.Transparent,
                                                    ),
                                                    startY = 0f,
                                                    endY = topGlintH,
                                                ),
                                                size = androidx.compose.ui.geometry.Size(size.width, topGlintH),
                                            )
                                        }
                                    },
                            ) {
                                MuseumArtworkFrame(
                                    record = record,
                                    frameStyle = matTheme.frameStyle,
                                    tiltX = if (isCenterSlot) tiltX else 0f,
                                    tiltY = if (isCenterSlot) tiltY else 0f,
                                    onEmptyFrameClick = onTriggerPullDownCamera,
                                    widthFraction = CylindricalWallPhysics.FRAME_WIDTH_FRACTION,
                                    matTintColor = matTheme.matTint,
                                    matWarmth = matTheme.matWarmth,
                                    developProgress = if (isDeveloping) developProgress else 1f,
                                    developTimeSeconds = timeSeconds,
                                    onArtworkClick = { clicked ->
                                        if (isCenterSlot) {
                                            onSelectExhibit(clicked)
                                        } else {
                                            animateToSlot(slotIndex)
                                        }
                                    },
                                    sharedTransitionScope = if (isCenterSlot) sharedTransitionScope else null,
                                    animatedVisibilityScope = if (isCenterSlot) animatedVisibilityScope else null,
                                )
                            }

                            Spacer(modifier = Modifier.height(20.dp))

                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.graphicsLayer {
                                    alpha = plaqueAlpha
                                },
                            ) {
                                // 显影期间在画框下方呈现轻盈星银微标「正在显影 ✨」，完成后无痕退去并显现照片铭牌（零 fadeIn/fadeOut/Crossfade）
                                val developBadgeVis = if (isDeveloping) {
                                    (1f - ((developProgress - 0.86f) / 0.14f).coerceIn(0f, 1f))
                                } else {
                                    0f
                                }
                                val plaqueVis = if (isDeveloping) {
                                    ((developProgress - 0.82f) / 0.18f).coerceIn(0f, 1f)
                                } else {
                                    1f
                                }
                                MuseumBrassPlaque(
                                    record = record,
                                    moment = moment,
                                    tiltX = if (isCenterSlot) tiltX else 0f,
                                    tiltY = if (isCenterSlot) tiltY else 0f,
                                    onClick = {
                                        if (isCenterSlot) {
                                            onSelectExhibit(record)
                                        } else {
                                            animateToSlot(slotIndex)
                                        }
                                    },
                                    modifier = Modifier.graphicsLayer {
                                        alpha = plaqueVis
                                        translationY = (1f - plaqueVis) * 6.dp.toPx()
                                    },
                                )
                                if (developBadgeVis > 0.005f) {
                                    DevelopingStarlightBadge(
                                        progress = developProgress,
                                        modifier = Modifier.graphicsLayer {
                                            alpha = developBadgeVis
                                            translationY = -(1f - developBadgeVis) * 6.dp.toPx()
                                        },
                                    )
                                }
                            }
                        }
                    }

                    // 左右微露边缘轻触旋转热区（点击左侧/右侧虚化画框边缘即自动旋转至该画框）
                    if (memories.size > 1) {
                        if (centerSlot > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .width(52.dp)
                                    .fillMaxHeight()
                                    .zIndex(20f)
                                    .pointerInput(centerSlot) {
                                        detectTapGestures { animateToSlot(centerSlot - 1) }
                                    },
                            )
                        }
                        if (centerSlot < memories.lastIndex) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .width(52.dp)
                                    .fillMaxHeight()
                                    .zIndex(20f)
                                    .pointerInput(centerSlot, memories.size) {
                                        detectTapGestures { animateToSlot(centerSlot + 1) }
                                    },
                            )
                        }
                    }
                }
            }

            // 4. 底部星空玻璃胶片序号胶囊（仅多张照片时显现，零底栏纯粹感）
            if (memories.size > 1) {
                val activeDotIndex = scrollPosition.value.roundToInt().coerceIn(0, memories.lastIndex)
                MuseumBrassDotPagination(
                    totalCount = memories.size,
                    currentIndex = activeDotIndex,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
            }
        }
    }
}

/**
 * 底部日韩清爽轻量页码圆点 + 胶片序号胶囊条（仅多张照片时显现，零底栏纯粹感）：
 * - 轻透奶白亚克力小胶囊 + 等宽胶片编号 `NO.01` + 多巴胺电光橘高亮弹性胶囊圆点
 */
@Composable
private fun MuseumBrassDotPagination(
    totalCount: Int,
    currentIndex: Int,
    modifier: Modifier = Modifier,
) {
    val maxVisibleDots = 7
    val visibleRange = if (totalCount <= maxVisibleDots) {
        0 until totalCount
    } else {
        val half = maxVisibleDots / 2
        val start = (currentIndex - half).coerceIn(0, totalCount - maxVisibleDots)
        start until (start + maxVisibleDots)
    }
    val filmNumber = (currentIndex + 1).toString().padStart(2, '0')
    val pillShape = RoundedCornerShape(999.dp)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .clip(pillShape)
            .drawBehind {
                val r = size.height * 0.5f
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF15161B).copy(alpha = 0.88f),
                            Color(0xFF0A0B0F).copy(alpha = 0.90f),
                        ),
                    ),
                    cornerRadius = CornerRadius(r, r),
                )
                drawRoundRect(
                    color = Color(0xFF282A33).copy(alpha = 0.85f),
                    cornerRadius = CornerRadius(r, r),
                    style = Stroke(width = 0.9.dp.toPx()),
                )
            }
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = "NO.$filmNumber",
            color = Color(0xFFA5AEBE),
            fontFamily = LifeFonts.TechMono,
            fontWeight = FontWeight.SemiBold,
            fontSize = 9.5.sp,
            letterSpacing = 0.7.sp,
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            for (i in visibleRange) {
                val isActive = i == currentIndex
                val dotWidth by animateDpAsState(
                    targetValue = if (isActive) 16.dp else 5.dp,
                    animationSpec = spring(dampingRatio = 0.65f, stiffness = 520f),
                    label = "gallery_dot_width_$i",
                )
                Canvas(
                    modifier = Modifier.size(
                        width = dotWidth,
                        height = 5.dp,
                    ),
                ) {
                    if (isActive) {
                        val r = size.height * 0.5f
                        drawRoundRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    Color(0xFFFF6B3D),
                                    Color(0xFFFF8C5A),
                                ),
                            ),
                            cornerRadius = CornerRadius(r, r),
                        )
                    } else {
                        drawCircle(
                            color = Color(0xFF454854).copy(alpha = 0.82f),
                            radius = size.minDimension * 0.46f,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 星空展厅顶部居中极简「下拉拉手（Pull Handle）」与轻柔提示。
 */
@Composable
private fun MuseumTopPullHandle(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .pointerInput(Unit) {
                detectTapGestures { onClick() }
            }
            .padding(horizontal = 24.dp, vertical = 4.dp),
    ) {
        // 极简星银下拉横条
        Canvas(modifier = Modifier.size(width = 34.dp, height = 3.5.dp)) {
            val r = size.height * 0.5f
            drawRoundRect(
                color = Color(0xFF565A66).copy(alpha = 0.88f),
                cornerRadius = CornerRadius(r, r),
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.5.dp),
        ) {
            Text(
                text = "下拉拍一张～",
                color = Color(0xFF8C94A6).copy(alpha = 0.86f),
                fontSize = 9.5.sp,
                letterSpacing = 0.75.sp,
            )
            Canvas(modifier = Modifier.size(width = 6.5.dp, height = 4.dp)) {
                val p = Path().apply {
                    moveTo(0.8.dp.toPx(), 0.8.dp.toPx())
                    lineTo(size.width * 0.5f, size.height - 0.8.dp.toPx())
                    lineTo(size.width - 0.8.dp.toPx(), 0.8.dp.toPx())
                }
                drawPath(
                    path = p,
                    color = Color(0xFFFF6B3D).copy(alpha = 0.82f),
                    style = Stroke(width = 1.15.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }
    }
}

/**
 * 顶部展墙右上角：深空星光玻璃徽章胶囊（`徽章 N` + 轻快按压微弹跳与星星旋转反馈）。
 */
@Composable
private fun MuseumHeaderBrassBadgePill(
    unlockedCount: Int,
    pulseNonce: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(999.dp)
    val scope = rememberCoroutineScope()
    val pulseScale = remember { Animatable(1f) }
    val pressScale = remember { Animatable(1f) }
    val starSpin = remember { Animatable(0f) }
    val pulseGlow = remember { Animatable(0f) }

    // 仪式徽章飞入到达徽章胶囊瞬间触发一次微弹跳与柔光脉冲
    LaunchedEffect(pulseNonce) {
        if (pulseNonce > 0) {
            launch {
                pulseScale.animateTo(1.18f, spring(dampingRatio = 0.45f, stiffness = 920f))
                pulseScale.animateTo(1f, spring(dampingRatio = 0.56f, stiffness = 420f))
            }
            launch {
                starSpin.animateTo(starSpin.value + 90f, spring(dampingRatio = 0.52f, stiffness = 360f))
            }
            launch {
                pulseGlow.snapTo(1f)
                pulseGlow.animateTo(0f, tween(durationMillis = 420))
            }
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .graphicsLayer {
                val s = pulseScale.value * pressScale.value
                scaleX = s
                scaleY = s
            }
            .clip(shape)
            .drawBehind {
                val r = size.height * 0.5f
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF16171C).copy(alpha = 0.92f),
                            Color(0xFF0B0C10).copy(alpha = 0.94f),
                        ),
                    ),
                    cornerRadius = CornerRadius(r, r),
                )
                val glow = pulseGlow.value.coerceIn(0f, 1f)
                if (glow > 0.01f) {
                    drawRoundRect(
                        color = Color(0xFFFF6B3D).copy(alpha = 0.36f * glow),
                        cornerRadius = CornerRadius(r, r),
                    )
                }
                drawRoundRect(
                    color = if (glow > 0.05f) Color(0xFFFF7A45).copy(alpha = 0.85f) else Color(0xFF2B2D36),
                    cornerRadius = CornerRadius(r, r),
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
            .pointerInput(onClick) {
                detectTapGestures(
                    onPress = {
                        scope.launch {
                            pressScale.animateTo(0.92f, spring(dampingRatio = 0.72f, stiffness = 1200f))
                        }
                        scope.launch {
                            starSpin.animateTo(starSpin.value + 45f, spring(dampingRatio = 0.60f, stiffness = 520f))
                        }
                        val released = tryAwaitRelease()
                        scope.launch {
                            pressScale.animateTo(1f, spring(dampingRatio = 0.52f, stiffness = 480f))
                        }
                        if (released) onClick()
                    },
                )
            }
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Canvas(
            modifier = Modifier
                .size(11.dp)
                .graphicsLayer { rotationZ = starSpin.value },
        ) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val rOuter = size.minDimension * 0.48f
            val rInner = size.minDimension * 0.20f
            val star = Path().apply {
                for (i in 0 until 8) {
                    val a = -PI / 2.0 + i * (PI / 4.0)
                    val r = if (i % 2 == 0) rOuter else rInner
                    val x = cx + (cos(a) * r).toFloat()
                    val y = cy + (sin(a) * r).toFloat()
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }
            drawPath(
                path = star,
                color = Color(0xFFFF6B3D),
            )
        }
        Text(
            text = "徽章 $unlockedCount",
            color = Color(0xFFF6F7FB),
            fontFamily = LifeFonts.TechMono,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            letterSpacing = 0.4.sp,
        )
    }
}

/**
 * 显影期间悬浮于画框正下方的轻盈星银微标：`正在显影 ✨`（随显影进度呼吸微亮，完成后无痕退去）。
 */
@Composable
private fun DevelopingStarlightBadge(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val pillShape = RoundedCornerShape(999.dp)
    val pulse = sin(progress.coerceIn(0f, 1f) * PI * 2.0).toFloat().let { 0.5f + 0.5f * it }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        modifier = modifier
            .clip(pillShape)
            .drawBehind {
                val r = size.height * 0.5f
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF16171D).copy(alpha = 0.92f),
                            Color(0xFF0C0D12).copy(alpha = 0.94f),
                        ),
                    ),
                    cornerRadius = CornerRadius(r, r),
                )
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xFFCFE4FF).copy(alpha = 0.36f + 0.24f * pulse),
                            Color(0xFFFFE4A8).copy(alpha = 0.42f + 0.22f * pulse),
                            Color(0xFFCFE4FF).copy(alpha = 0.36f + 0.24f * pulse),
                        ),
                    ),
                    cornerRadius = CornerRadius(r, r),
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Canvas(modifier = Modifier.size(6.dp)) {
            drawCircle(
                color = Color(0xFFCFE4FF).copy(alpha = 0.65f + 0.35f * pulse),
                radius = size.minDimension * 0.5f,
            )
        }
        Text(
            text = "正在显影 ✨",
            color = Color(0xFFEAF2FF),
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Medium,
            fontSize = 11.5.sp,
            letterSpacing = 0.6.sp,
        )
    }
}

/**
 * 3D 圆柱画廊 touchSlop 方向锁定协议（支持 JVM 单元测试校验）：
 * - 手指按下及总位移未超过 `touchSlopPx` 时返回 `NONE`（绝不消费，让中央画框与铭牌短按 100% 穿透）；
 * - 超过 `touchSlopPx` 且 `|dx| > |dy|`（在展墙区域内）锁定 `HORIZONTAL_CYLINDER` 驱动 3D 圆柱旋转；
 * - 超过 `touchSlopPx` 且 `dy > 0`、` |dy| > |dx|` 锁定 `VERTICAL_PULL_DOWN` 驱动顶部下拉迷你 Pico Cam。
 */
internal enum class GalleryGestureAxis {
    NONE,
    HORIZONTAL_CYLINDER,
    VERTICAL_PULL_DOWN,
    IGNORED,
}

internal object GalleryGestureLockContract {
    fun resolveAxis(
        totalDx: Float,
        totalDy: Float,
        touchSlopPx: Float,
        allowHorizontal: Boolean = true,
    ): GalleryGestureAxis {
        val slop = touchSlopPx.coerceAtLeast(1f)
        val absDx = abs(totalDx)
        val absDy = abs(totalDy)
        if (absDx <= slop && absDy <= slop) {
            return GalleryGestureAxis.NONE
        }
        return when {
            absDx > slop && absDx > absDy -> {
                if (allowHorizontal) GalleryGestureAxis.HORIZONTAL_CYLINDER else GalleryGestureAxis.IGNORED
            }
            totalDy > slop && absDy > absDx -> GalleryGestureAxis.VERTICAL_PULL_DOWN
            absDy > slop && absDy >= absDx -> GalleryGestureAxis.IGNORED
            else -> GalleryGestureAxis.NONE
        }
    }

    fun shouldPassThroughTap(totalDx: Float, totalDy: Float, touchSlopPx: Float): Boolean =
        resolveAxis(totalDx, totalDy, touchSlopPx, allowHorizontal = true) == GalleryGestureAxis.NONE
}

/**
 * 3D 圆柱弧形环绕画廊墙纯数学与物理契约（支持 JVM 单元测试校验）：
 * - 相邻展品沿圆柱弧面分布，角距 `THETA_STEP_DEG = 36f`；
 * - 左右相邻画框在屏幕边缘精准露出 `14%–18%`（约 `16.0%` W），伴随内弯 3D 透视（`rotationY = -angleDeg * 0.85f`）、
 *   微缩（`1.0f -> 0.82f`）、景深硬件虚化（`0dp -> 8dp`）与柔和深空景深压暗（`0f -> 0.34f`）；
 * - 支持 1:1 连续横向拖拽旋转圆柱并带速度预测与平滑弹簧吸合。
 */
internal object CylindricalWallPhysics {
    const val THETA_STEP_DEG: Float = 36f
    const val ROTATION_Y_FACTOR: Float = 0.85f
    const val SIDE_SCALE: Float = 0.82f
    const val MAX_BLUR_DP: Float = 8f
    const val MAX_DEPTH_DIM_ALPHA: Float = 0.34f
    const val MAX_SIDE_RIM_GLOW_ALPHA: Float = 0.22f
    const val MAX_WALL_CONTACT_SHADOW_ALPHA: Float = 0.58f
    const val MAX_VERTICAL_ARC_OFFSET_DP: Float = 10f
    const val MAX_OVERSCROLL_SLOTS: Float = 0.22f
    const val FRAME_WIDTH_FRACTION: Float = 0.76f
    const val CYLINDER_RADIUS_WIDTH_RATIO: Float = 1.035f
    const val DRAG_STEP_WIDTH_RATIO: Float = 0.62f
    const val CAMERA_DISTANCE_FACTOR: Float = 8.5f
    const val FLING_VELOCITY_THRESHOLD_PX: Float = 480f

    val DEPTH_DIM_COLOR: Color = Color(0xFF020204)

    val SnapSpring = spring<Float>(
        dampingRatio = 0.86f,
        stiffness = 340f,
    )

    /** 越界弹性拉回专用无回弹阻尼弹簧，确保首尾边界零抖动收口。 */
    val BoundaryReturnSpring = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 420f,
    )

    fun computeAngleDeg(delta: Float): Float = delta * THETA_STEP_DEG

    fun computeTranslationXPx(delta: Float, stageWidthPx: Float): Float {
        val radiusPx = stageWidthPx.coerceAtLeast(1f) * CYLINDER_RADIUS_WIDTH_RATIO
        val angleRad = Math.toRadians(computeAngleDeg(delta).toDouble())
        return (sin(angleRad) * radiusPx).toFloat()
    }

    fun computeRotationYDeg(delta: Float): Float = -computeAngleDeg(delta) * ROTATION_Y_FACTOR

    fun computeScale(delta: Float): Float {
        val t = abs(delta).coerceIn(0f, 1.25f)
        // 非线性圆柱景深缩放：居中保持充沛张力，沿弧面弯折至两侧加速收深（t = 1 时严格落位 SIDE_SCALE = 0.82f）
        val curved = t * (0.62f + 0.38f * t.coerceAtMost(1f))
        return (1f - (1f - SIDE_SCALE) * curved).coerceIn(0.70f, 1f)
    }

    /** 侧框沿环形弯曲墙面自然下沉的垂直弧度偏移（dp），增强贴墙弧面透视感。 */
    fun computeVerticalArcOffsetDp(delta: Float): Float {
        val t = abs(delta).coerceIn(0f, 1.25f)
        return (t * t * MAX_VERTICAL_ARC_OFFSET_DP).coerceIn(0f, 16f)
    }

    /** 侧框外侧边缘贴合曲墙的定向深暗投影强度（居中严格为 0，随弯折深度平滑增强）。 */
    fun computeWallContactShadowAlpha(delta: Float): Float {
        val absD = abs(delta)
        if (absD <= 0.05f) return 0f
        val norm = ((absD - 0.05f) / 0.95f).coerceIn(0f, 1f)
        val smooth = norm * (0.40f + 0.60f * norm)
        return (smooth * MAX_WALL_CONTACT_SHADOW_ALPHA).coerceIn(0f, MAX_WALL_CONTACT_SHADOW_ALPHA)
    }

    fun computeBlurDp(delta: Float): Float {
        val t = abs(delta).coerceIn(0f, 1.25f)
        return (t * MAX_BLUR_DP).coerceAtLeast(0f)
    }

    fun computeDepthDimAlpha(delta: Float): Float {
        val t = abs(delta).coerceIn(0f, 1.25f)
        val smooth = t * (0.45f + 0.55f * t.coerceAtMost(1f))
        return (smooth * MAX_DEPTH_DIM_ALPHA).coerceIn(0f, 0.45f)
    }

    /** 计算左右弯曲退后画框朝向观众一侧的星银漫反射边光透明度（居中画框严格为 0）。 */
    fun computeSideRimGlowAlpha(delta: Float): Float {
        val absD = abs(delta)
        if (absD <= 0.08f) return 0f
        val norm = ((absD - 0.08f) / 0.92f).coerceIn(0f, 1f)
        val smooth = norm * norm * (3f - 2f * norm)
        return (smooth * MAX_SIDE_RIM_GLOW_ALPHA).coerceIn(0f, MAX_SIDE_RIM_GLOW_ALPHA)
    }

    /**
     * 对横向拖拽增量施加边界橡胶弹性阻尼：
     * - 在合法槽位 `[0, itemCount - 1]` 内保持 1:1 丝滑跟手；
     * - 越过首尾边界时施加渐进弹性阻尼，严格钳位在 `[-MAX_OVERSCROLL_SLOTS, lastIndex + MAX_OVERSCROLL_SLOTS]` 零越界。
     */
    fun applyDragDelta(
        currentPos: Float,
        deltaX: Float,
        dragStepPx: Float,
        itemCount: Int,
    ): Float {
        if (itemCount <= 1) return 0f
        val maxIndex = (itemCount - 1).toFloat()
        val step = -deltaX / dragStepPx.coerceAtLeast(1f)
        val pushingPastStart = currentPos <= 0f && step < 0f
        val pushingPastEnd = currentPos >= maxIndex && step > 0f
        val effectiveStep = if (pushingPastStart || pushingPastEnd) {
            val overshoot = if (pushingPastStart) (-currentPos).coerceAtLeast(0f) else (currentPos - maxIndex).coerceAtLeast(0f)
            val resistance = (0.34f * (1f - (overshoot / MAX_OVERSCROLL_SLOTS).coerceIn(0f, 0.88f))).coerceIn(0.04f, 0.34f)
            step * resistance
        } else {
            step
        }
        return (currentPos + effectiveStep).coerceIn(-MAX_OVERSCROLL_SLOTS, maxIndex + MAX_OVERSCROLL_SLOTS)
    }

    fun computeZIndex(delta: Float): Float = 10f - abs(delta)

    /**
     * 计算 `delta = ±1` 时左右相邻画框在屏幕边缘露出的宽度占屏幕总宽度的比例（设计目标严格落入 `14%–18%`）。
     */
    fun computeExposedSideEdgeFraction(stageWidthPx: Float = 1000f): Float {
        val w = stageWidthPx.coerceAtLeast(1f)
        val tx = abs(computeTranslationXPx(1f, w))
        val rotRad = Math.toRadians(abs(computeRotationYDeg(1f)).toDouble())
        val projectedHalfFrameW = 0.5f * (w * FRAME_WIDTH_FRACTION) * computeScale(1f) * cos(rotRad).toFloat()
        val innerEdgeFromCenter = tx - projectedHalfFrameW
        val exposedPx = (0.5f * w - innerEdgeFromCenter).coerceAtLeast(0f)
        return exposedPx / w
    }

    fun resolveTargetIndex(
        currentPos: Float,
        velocityPxPerSec: Float,
        itemCount: Int,
    ): Int {
        if (itemCount <= 1) return 0
        val baseIndex = currentPos.roundToInt()
        val target = when {
            velocityPxPerSec < -FLING_VELOCITY_THRESHOLD_PX -> kotlin.math.floor(currentPos + 0.85f).toInt()
            velocityPxPerSec > FLING_VELOCITY_THRESHOLD_PX -> kotlin.math.ceil(currentPos - 0.85f).toInt()
            else -> baseIndex
        }
        return target.coerceIn(0, itemCount - 1)
    }
}

/**
 * 日光画廊视差滑移（Daylight Parallax Glide）纯物理变换契约（支持 JVM 单测校验）：
 * - 全程明亮清透，严禁黑色快门遮罩与 `fadeIn`/`fadeOut`/`Crossfade`；
 * - 离场画框随滑动方向轻盈横向移出，伴随克制 3D 景深微倾（`rotationY ∈ [-6°, 6°]`）、微缩（`1.0f -> 0.93f`）与柔和奶油白（`#F6F4EF`）空气透视雾感；
 * - 入场画框从对侧以低阻尼高回弹物理弹簧（`Spring.DampingRatioNoBouncy` / `Spring.StiffnessMediumLow`）丝滑落位展墙中央；
 * - 拍立得铭牌与底部 `NO.xx` 胶囊同步视差跟随。
 */
internal object DaylightParallaxGlide {
    const val MAX_ROTATION_Y_DEG: Float = 6f
    const val MIN_SCALE: Float = 0.93f
    const val MAX_CREAM_MIST_ALPHA: Float = 0.78f
    const val EXIT_DURATION_MS: Int = 155
    const val FRAME_TRANSLATION_RATIO: Float = 0.46f
    const val PLAQUE_TRANSLATION_RATIO: Float = 0.54f

    /** 日光画廊展墙奶油白空气透视雾色（绝不发黑） */
    val CREAM_MIST_COLOR: Color = Color(0xFFF6F4EF)

    /** 入场落位物理弹簧（DampingRatioNoBouncy / StiffnessMediumLow） */
    val EntrySpring = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
    )

    fun computeRotationYDeg(offsetFraction: Float): Float =
        offsetFraction.coerceIn(-1f, 1f) * MAX_ROTATION_Y_DEG

    fun computeScale(offsetFraction: Float): Float {
        val t = abs(offsetFraction).coerceIn(0f, 1f)
        return 1f - (1f - MIN_SCALE) * t
    }

    fun computeCreamMistAlpha(offsetFraction: Float): Float {
        val t = abs(offsetFraction).coerceIn(0f, 1f)
        return t * t * MAX_CREAM_MIST_ALPHA
    }

    fun computeContentAlpha(offsetFraction: Float): Float {
        val t = abs(offsetFraction).coerceIn(0f, 1f)
        return (1f - t * t * 0.72f).coerceIn(0.28f, 1f)
    }

    fun computeTranslationXPx(offsetFraction: Float, containerWidthPx: Float): Float =
        offsetFraction.coerceIn(-1f, 1f) * containerWidthPx.coerceAtLeast(0f) * FRAME_TRANSLATION_RATIO

    fun computePlaqueTranslationXPx(offsetFraction: Float, containerWidthPx: Float): Float =
        offsetFraction.coerceIn(-1f, 1f) * containerWidthPx.coerceAtLeast(0f) * PLAQUE_TRANSLATION_RATIO

    fun computePaginationTranslationXPx(offsetFraction: Float, maxShiftPx: Float): Float =
        offsetFraction.coerceIn(-1f, 1f) * maxShiftPx.coerceAtLeast(0f)
}
