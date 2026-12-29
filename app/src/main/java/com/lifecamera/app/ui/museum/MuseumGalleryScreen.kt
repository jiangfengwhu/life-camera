package com.lifecamera.app.ui.museum

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import com.lifecamera.app.data.PhotoAmbientColorExtractor
import com.lifecamera.app.shaders.PhotoDissolveRebuildShader
import com.lifecamera.app.shaders.photoAmbientAuraOverlay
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
 * 纯黑劳斯莱斯星空顶 + 照片主色环境光晕 + 3D 立体叠放扇形照片卡组主空间（全 App 零底部导航栏）：
 * - 背景：AGSL `StarlightHeadlinerShader`（`#010102` 纯黑劳斯莱斯星空顶 + 顶栏星点安全遮罩）
 *   叠合 `PhotoAmbientAuraShader`（随当前焦点照片主色平滑流动呼吸的柔雾环境光晕）；
 * - 顶部栏区：
 *   - 顶部居中：极简星银「下拉拍一张～」拉手，支持点击或向下拖拽 1:1 跟手无缝唤起迷你朱红 Pico Cam
 *   - 左上：「人生相机」标识与清透状态副标
 *   - 右上：深空星光玻璃徽章胶囊（`徽章 N`）进入我的徽章
 * - 中央展品区：3D 立体叠放扇形照片卡组（`PhotoDeckPhysics`，对标 Retro / Cosmos / Not Boring Vibes）
 *   - 焦点 3D 装裱画框居中满尺寸（`scale = 1.0f`）清晰呈现；左右相邻画框以 `scale ≈ 0.885`、`rotationZ ≈ ±5.5°`
 *     自然扇形错位露边衬于后方景深层 + 柔和压层暗角（零假墙面）；
 *   - 左右跟手拖拽带自然微倾角与物理弹簧阻尼，越过切换阈值实时触发 `HapticCue.TICK`，边缘带橡皮筋回弹；
 *   - 拍照后新照片直接在居中 3D 画框内播放两幕式「消融粒子流 → 光束散景再重建」动效（零弹窗中断）。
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

    // 3D 立体叠放扇形照片卡组连续滑动位置状态（0f .. memories.lastIndex）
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

    // 照片主色环境光晕提取与平滑插值（按 memoryId 缓存，空画廊回退至极暗香槟金/深夜微光）
    val focusedDeckIndex = if (memories.isEmpty()) {
        0
    } else {
        scrollPosition.value.roundToInt().coerceIn(0, memories.lastIndex)
    }
    val focusedRecord = memories.getOrNull(focusedDeckIndex)
    var ambientPalette by remember {
        mutableStateOf(
            focusedRecord?.let { PhotoAmbientColorExtractor.getCached(it.id) }
                ?: PhotoAmbientColorExtractor.FALLBACK_PALETTE,
        )
    }
    LaunchedEffect(focusedRecord?.id, focusedRecord?.photoPath) {
        ambientPalette = if (focusedRecord == null) {
            PhotoAmbientColorExtractor.FALLBACK_PALETTE
        } else {
            PhotoAmbientColorExtractor.extractForMemory(
                memoryId = focusedRecord.id,
                photoPath = focusedRecord.photoPath,
            )
        }
    }
    val auraColorSpec = remember { tween<Color>(durationMillis = 540, easing = FastOutSlowInEasing) }
    val animatedAuraPrimary by animateColorAsState(
        targetValue = ambientPalette.primaryColor,
        animationSpec = auraColorSpec,
        label = "ambient_aura_primary",
    )
    val animatedAuraSecondary by animateColorAsState(
        targetValue = ambientPalette.secondaryColor,
        animationSpec = auraColorSpec,
        label = "ambient_aura_secondary",
    )

    // 外部索引变更（例如拍照新挂画至 index 0 或删除照片）时平滑同步照片卡组位置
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
                    animationSpec = if (fromOverscroll) PhotoDeckPhysics.BoundaryReturnSpring else PhotoDeckPhysics.SnapSpring,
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
                animationSpec = if (fromOverscroll) PhotoDeckPhysics.BoundaryReturnSpring else PhotoDeckPhysics.SnapSpring,
            )
        }
    }

    val latestAnimateToSlot by rememberUpdatedState(::animateToSlot)

    val activeDevelopGlow = remember(developingRecordId, developProgress) {
        if (developingRecordId == null) {
            0f
        } else {
            PhotoDissolveRebuildShader.computeOuterAuraHaloIntensity(developProgress)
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
            // 照片主色环境光晕背景层（叠于纯黑劳斯莱斯星空顶之上、3D 扇形照片卡组之下，随当前照片平滑流动）
            .photoAmbientAuraOverlay(
                timeSeconds = timeSeconds,
                primaryColor = animatedAuraPrimary,
                secondaryColor = animatedAuraSecondary,
                tiltX = tiltX,
                tiltY = tiltY,
                dimAmount = dimAmount,
                developGlow = activeDevelopGlow,
                auraIntensity = if (memories.isEmpty()) 0.52f else 0.90f,
            )
            // 统一 touchSlop 方向锁定手势调度（Initial 通道）：
            // - 手指按下与未超过 touchSlop 的短按绝不消费事件，确保中央画框/铭牌/侧边/徽章胶囊 100% 灵敏点击；
            // - |dx| > touchSlop && |dx| > |dy|（在 3D 卡组区域内）锁定横向 3D 扇形照片卡组滑动；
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
                                GalleryGestureAxis.HORIZONTAL_DECK -> {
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
                                        val targetIdx = PhotoDeckPhysics.resolveTargetIndex(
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
                                if (lockedAxis == GalleryGestureAxis.HORIZONTAL_DECK) {
                                    isHorizontalDragging = true
                                    activeSnapJob?.cancel()
                                    dragPos = scrollPosition.value
                                }
                                change.consume()
                                // 首次锁定时平滑衔接已累计的位移
                                if (lockedAxis == GalleryGestureAxis.HORIZONTAL_DECK) {
                                    val count = latestMemoriesSize
                                    if (count <= 1) {
                                        val damped = (totalDx * 0.14f).coerceIn(-22f, 22f)
                                        scope.launch { singleOverscrollX.snapTo(damped) }
                                    } else {
                                        val dragStepPx = (stageWidthPx * PhotoDeckPhysics.DRAG_STEP_WIDTH_RATIO)
                                            .coerceAtLeast(1f)
                                        val prevPos = dragPos
                                        dragPos = PhotoDeckPhysics.applyDragDelta(
                                            currentPos = dragPos,
                                            deltaX = delta.x,
                                            dragStepPx = dragStepPx,
                                            itemCount = count,
                                        )
                                        if (PhotoDeckPhysics.didCrossSwitchThreshold(prevPos, dragPos, count)) {
                                            tactile.haptic(HapticCue.TICK)
                                        }
                                        val targetPos = dragPos
                                        scope.launch { scrollPosition.snapTo(targetPos) }
                                    }
                                } else if (lockedAxis == GalleryGestureAxis.VERTICAL_PULL_DOWN) {
                                    latestOnPullDownDragDelta(delta.y)
                                }
                            }
                        } else {
                            change.consume()
                            if (lockedAxis == GalleryGestureAxis.HORIZONTAL_DECK) {
                                val count = latestMemoriesSize
                                if (count <= 1) {
                                    val damped = (totalDx * 0.14f).coerceIn(-22f, 22f)
                                    scope.launch { singleOverscrollX.snapTo(damped) }
                                } else {
                                    val dragStepPx = (stageWidthPx * PhotoDeckPhysics.DRAG_STEP_WIDTH_RATIO)
                                        .coerceAtLeast(1f)
                                    val prevPos = dragPos
                                    dragPos = PhotoDeckPhysics.applyDragDelta(
                                        currentPos = dragPos,
                                        deltaX = delta.x,
                                        dragStepPx = dragStepPx,
                                        itemCount = count,
                                    )
                                    if (PhotoDeckPhysics.didCrossSwitchThreshold(prevPos, dragPos, count)) {
                                        tactile.haptic(HapticCue.TICK)
                                    }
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

            // 3. 展厅中央 3D 立体叠放扇形照片卡组（最多渲染左/中/右 3 帧，零假墙面，零 fadeIn/fadeOut/Crossfade）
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
                            widthFraction = PhotoDeckPhysics.FRAME_WIDTH_FRACTION,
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

                        val tx = PhotoDeckPhysics.computeTranslationXPx(delta, stageWidthPx)
                        val tyDp = PhotoDeckPhysics.computeTranslationYDp(delta)
                        val rotZ = PhotoDeckPhysics.computeRotationZDeg(delta)
                        val scale = PhotoDeckPhysics.computeScale(delta)
                        val dimAlpha = PhotoDeckPhysics.computeDepthDimAlpha(delta)
                        val z = PhotoDeckPhysics.computeZIndex(delta)
                        val plaqueAlpha = (1f - absDelta * 1.15f).coerceIn(0f, 1f)
                        val isDeveloping = record.id == developingRecordId && !PhotoDissolveRebuildShader.isCompleteAndZeroed(developProgress)
                        val isCenterSlot = slotIndex == centerSlot && absDelta < 0.28f

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .zIndex(z)
                                .graphicsLayer {
                                    cameraDistance = PhotoDeckPhysics.CAMERA_DISTANCE_FACTOR * density.density
                                    translationX = tx + if (memories.size <= 1) singleOverscrollX.value else 0f
                                    translationY = tyDp.dp.toPx()
                                    rotationZ = rotZ
                                    scaleX = scale
                                    scaleY = scale
                                },
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .drawWithContent {
                                        drawContent()
                                        // 后方叠放卡组柔和景深压层暗角（焦点居中卡片严格 0，零假墙面）
                                        if (dimAlpha > 0.005f) {
                                            drawRect(
                                                color = PhotoDeckPhysics.DEPTH_DIM_COLOR.copy(alpha = dimAlpha),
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
                                    widthFraction = PhotoDeckPhysics.FRAME_WIDTH_FRACTION,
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
                                // 消融重建期间在画框下方呈现轻盈星银微标「正在显影 ✨」，完成后无痕退去并显现照片铭牌（零 fadeIn/fadeOut/Crossfade）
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

                    // 左右微露扇形卡组边缘轻触切换热区（点击左侧/右侧露边卡组即流畅升至前台中心）
                    if (memories.size > 1) {
                        if (centerSlot > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .width(48.dp)
                                    .fillMaxHeight()
                                    .zIndex(25f)
                                    .pointerInput(centerSlot) {
                                        detectTapGestures { animateToSlot(centerSlot - 1) }
                                    },
                            )
                        }
                        if (centerSlot < memories.lastIndex) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .width(48.dp)
                                    .fillMaxHeight()
                                    .zIndex(25f)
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
 * 3D 立体叠放照片卡组 touchSlop 方向锁定协议（支持 JVM 单元测试校验）：
 * - 手指按下及总位移未超过 `touchSlopPx` 时返回 `NONE`（绝不消费，让中央画框与铭牌短按 100% 穿透）；
 * - 超过 `touchSlopPx` 且 `|dx| > |dy|`（在卡组舞台区域内）锁定 `HORIZONTAL_DECK` 驱动 3D 扇形照片卡组滑动；
 * - 超过 `touchSlopPx` 且 `dy > 0`、`|dy| > |dx|` 锁定 `VERTICAL_PULL_DOWN` 驱动顶部下拉迷你 Pico Cam。
 */
internal enum class GalleryGestureAxis {
    NONE,
    HORIZONTAL_DECK,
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
                if (allowHorizontal) GalleryGestureAxis.HORIZONTAL_DECK else GalleryGestureAxis.IGNORED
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
 * 3D 立体叠放照片卡组 / 景深视差扇形滑动切换物理契约（对标 Retro / Cosmos / Not Boring Vibes，支持 JVM 单测校验）：
 * - 当前焦点画框居中满尺寸（`scale = 1.0f`、`rotationZ = 0°`、`zIndex = 20f`）；
 * - 左右相邻画框以精致的立体叠放扇形卡组衬于后方景深层：
 *   - 缩放 `SIDE_SCALE = 0.885f`（位于 `0.87–0.90` 区间）
 *   - 扇形物理倾角 `SIDE_FAN_ROTATION_Z_DEG = 5.5f`（左 `-5.5°` / 右 `+5.5°`，位于 `±4.5°–6.5°` 区间）
 *   - 适度水平错位露边 + 轻微垂直景深落差 + 柔和景深暗化压层（无任何假墙面）
 * - 左右跟手拖动时，焦点画框带自然跟手微倾角弧线滑离，下一张画框从后方景深层优雅升至前景中心（`zIndex` 于 `|delta| = 0.5` 平滑交接），
 *   越过切换阈值实时触发 `HapticCue.TICK`，首尾边缘带细腻橡皮筋回弹阻尼。
 */
internal object PhotoDeckPhysics {
    const val FRAME_WIDTH_FRACTION: Float = 0.78f
    const val SIDE_SCALE: Float = 0.885f
    const val SIDE_FAN_ROTATION_Z_DEG: Float = 5.5f
    const val DRAG_TILT_BOOST_DEG: Float = 2.0f
    const val SIDE_PEEK_OFFSET_RATIO: Float = 0.235f
    const val SWIPE_FAN_ARC_RATIO: Float = 0.16f
    const val SIDE_VERTICAL_DROP_DP: Float = 14f
    const val MAX_DEPTH_DIM_ALPHA: Float = 0.42f
    const val MAX_OVERSCROLL_SLOTS: Float = 0.24f
    const val DRAG_STEP_WIDTH_RATIO: Float = 0.58f
    const val CAMERA_DISTANCE_FACTOR: Float = 12f
    const val FLING_VELOCITY_THRESHOLD_PX: Float = 460f

    val DEPTH_DIM_COLOR: Color = Color(0xFF010102)

    val SnapSpring = spring<Float>(
        dampingRatio = 0.80f,
        stiffness = 360f,
    )

    /** 越界橡皮筋回弹专用无回弹阻尼弹簧，确保首尾边界干脆收敛不抖动。 */
    val BoundaryReturnSpring = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 440f,
    )

    /**
     * 计算卡组水平错位与拖拽扇形弧线位移（px）：
     * - `delta = 0`：严格居中 `0f`；
     * - `0 < |delta| < 1`：跟手划出柔和扇形滑离弧线，为后方新卡升格让出通透视野；
     * - `delta = ±1`：收束至 `±0.235 * stageWidthPx` 精致扇形露边叠放位。
     */
    fun computeTranslationXPx(delta: Float, stageWidthPx: Float): Float {
        val w = stageWidthPx.coerceAtLeast(1f)
        val sign = if (delta >= 0f) 1f else -1f
        val absD = abs(delta).coerceAtMost(1.5f)
        val baseOffset = SIDE_PEEK_OFFSET_RATIO * absD
        val swipeArc = sin(absD.coerceAtMost(1f) * PI).toFloat() * SWIPE_FAN_ARC_RATIO
        return sign * w * (baseOffset + swipeArc)
    }

    /** 后方叠放卡组轻微垂直下沉偏移（dp），强化前景焦点与后景卡组的立体层次。 */
    fun computeTranslationYDp(delta: Float): Float {
        val absD = abs(delta).coerceIn(0f, 1.5f)
        return (SIDE_VERTICAL_DROP_DP * absD * (0.55f + 0.45f * absD.coerceAtMost(1f))).coerceIn(0f, 22f)
    }

    /**
     * 物理扇形倾角（`rotationZ`，单位：度）：
     * - `delta = 0`：严格 `0°`；
     * - `delta = ±1`：严格 `±5.5°`（落在 `±4.5°–6.5°` 区间）；
     * - 拖拽中段叠合柔和跟手微倾角增强触觉真实感。
     */
    fun computeRotationZDeg(delta: Float): Float {
        val sign = if (delta >= 0f) 1f else -1f
        val absD = abs(delta).coerceIn(0f, 1.4f)
        val dragBoost = sin(absD.coerceAtMost(1f) * PI).toFloat() * DRAG_TILT_BOOST_DEG
        return sign * (SIDE_FAN_ROTATION_Z_DEG * absD + dragBoost)
    }

    /** 景深缩放：焦点卡严格 `1.0f`，左右邻卡精准落位 `SIDE_SCALE = 0.885f`。 */
    fun computeScale(delta: Float): Float {
        val absD = abs(delta).coerceIn(0f, 1.4f)
        return (1f - (1f - SIDE_SCALE) * absD).coerceIn(0.80f, 1f)
    }

    /** 后方卡组柔和景深压层暗角透明度（焦点卡严格 `0f`，邻卡平滑压暗突出前景焦点）。 */
    fun computeDepthDimAlpha(delta: Float): Float {
        val t = abs(delta).coerceIn(0f, 1.3f)
        return (t * t * MAX_DEPTH_DIM_ALPHA).coerceIn(0f, 0.55f)
    }

    /** 景深渲染层级：在 `|delta| = 0.5` 处平滑交接，确保升格新卡自然浮至最前层。 */
    fun computeZIndex(delta: Float): Float = 20f - abs(delta) * 10f

    /** 检测拖拽是否实时跨越了卡片切换阈值（用于即时触发 `HapticCue.TICK` 触觉反馈）。 */
    fun didCrossSwitchThreshold(previousPos: Float, currentPos: Float, itemCount: Int): Boolean {
        if (itemCount <= 1) return false
        val maxIdx = itemCount - 1
        val prevIdx = previousPos.roundToInt().coerceIn(0, maxIdx)
        val currIdx = currentPos.roundToInt().coerceIn(0, maxIdx)
        return prevIdx != currIdx
    }

    /**
     * 对横向拖拽增量施加首尾边界橡皮筋阻尼：
     * - 合法槽位 `[0, itemCount - 1]` 内 1:1 丝滑跟手；
     * - 越过首尾边界时施加渐进弹性阻尼，严格钳位在 `[-MAX_OVERSCROLL_SLOTS, lastIndex + MAX_OVERSCROLL_SLOTS]`。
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
