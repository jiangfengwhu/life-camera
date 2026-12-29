package com.lifecamera.app.ui.museum

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.geometry.Size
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.PhotoAmbientColorExtractor
import com.lifecamera.app.data.PhotoRarity
import com.lifecamera.app.shaders.PhotoAmbientAuraShader
import com.lifecamera.app.shaders.PhotoDissolveRebuildShader
import com.lifecamera.app.shaders.museumSpotlightBackground
import com.lifecamera.app.shaders.photoAmbientAuraOverlay
import com.lifecamera.app.shaders.starlightHeadlinerBackground
import com.lifecamera.app.ui.album.ContactSheetDrawerPhysics
import com.lifecamera.app.ui.album.DarkroomFilmRailHandleVisual
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 纯黑劳斯莱斯星空顶 + 照片主色环境光晕 + 3D 立体叠放扇形照片卡组主空间（全 App 零底部导航栏）：
 * - 背景：AGSL `StarlightHeadlinerShader`（`#010102` 纯黑劳斯莱斯星空顶 + 顶栏星点安全遮罩）
 *   叠合 `PhotoAmbientAuraShader`（随当前焦点照片主色平滑流动呼吸的柔雾环境光晕）；
 * - 顶部栏区：
 *   - 顶部居中：极简星银「下拉拍一张～」拉手，支持点击或向下拖拽 1:1 跟手无缝唤起迷你朱红 Pico Cam
 *   - 左上：「人生相机」标识与清透状态副标（顶栏极度纯净，零冗余按钮）
 * - 底部安全区上方：极简暗房胶片光轨把手，支持上滑或轻触呼出「暗房接触印相抽屉」导入本地相册照片
 * - 中央展品区：3D 立体叠放扇形照片卡组（`PhotoDeckPhysics`，对标 Retro / Cosmos / Not Boring Vibes）
 *   - 画框外底边正下方 10.dp 居中呈现克制 7 级稀有度微色点（画框内零遮挡）；
 *   - 抽屉升起时中央 3D 画框柔和微缩退让（`scale 1.0 -> 0.94`）。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun MuseumGalleryScreen(
    memories: List<MemoryRecord>,
    currentIndex: Int,
    onCurrentIndexChange: (Int) -> Unit,
    dimAmount: Float,
    tactile: TactileEngine,
    tiltX: Float,
    tiltY: Float,
    onSelectExhibit: (MemoryRecord) -> Unit,
    onTriggerPullDownCamera: () -> Unit,
    onPullDownDragDelta: (deltaPx: Float) -> Unit,
    onPullDownDragEnd: (velocityY: Float) -> Unit,
    onTriggerPullUpAlbum: () -> Unit,
    onPullUpDragDelta: (deltaPx: Float) -> Unit,
    onPullUpDragEnd: (velocityY: Float) -> Unit,
    modifier: Modifier = Modifier,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    developingRecordId: String? = null,
    developProgress: Float = 1f,
    pullDownOffsetYPx: Float = 0f,
    albumDrawerFraction: Float = 0f,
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
    var settlingTargetIndex by remember { mutableStateOf<Int?>(null) }
    var isHorizontalDragging by remember { mutableStateOf(false) }
    var deckDragVelocitySlotsPerSec by remember { mutableFloatStateOf(0f) }
    var stageWidthPx by remember { mutableFloatStateOf(1080f) }
    var rootTopYInRoot by remember { mutableFloatStateOf(0f) }
    var stageTopYInRoot by remember { mutableFloatStateOf(0f) }
    var stageBottomYInRoot by remember { mutableFloatStateOf(Float.MAX_VALUE) }

    val latestMemoriesSize by rememberUpdatedState(memories.size)
    val latestOnPullDownDragDelta by rememberUpdatedState(onPullDownDragDelta)
    val latestOnPullDownDragEnd by rememberUpdatedState(onPullDownDragEnd)
    val latestOnPullUpDragDelta by rememberUpdatedState(onPullUpDragDelta)
    val latestOnPullUpDragEnd by rememberUpdatedState(onPullUpDragEnd)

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

    // 外部索引变更（例如拍照新挂画至 index 0 或删除照片）时平滑同步照片卡组位置；
    // 若当前已在向同一 safeIndex 执行吸附动画（settlingTargetIndex == safeIndex），绝不抢占取消。
    LaunchedEffect(safeIndex, memories.size) {
        if (memories.isEmpty()) {
            activeSnapJob?.cancel()
            settlingTargetIndex = null
            scrollPosition.snapTo(0f)
        } else if (!isHorizontalDragging &&
            settlingTargetIndex != safeIndex &&
            abs(scrollPosition.value - safeIndex.toFloat()) > 0.005f
        ) {
            val fromOverscroll = scrollPosition.value < 0f || scrollPosition.value > memories.lastIndex.toFloat()
            activeSnapJob?.cancel()
            settlingTargetIndex = safeIndex
            activeSnapJob = scope.launch {
                try {
                    scrollPosition.animateTo(
                        targetValue = safeIndex.toFloat(),
                        animationSpec = if (fromOverscroll) PhotoDeckPhysics.BoundaryReturnSpring else PhotoDeckPhysics.SnapSpring,
                    )
                } finally {
                    if (settlingTargetIndex == safeIndex) {
                        settlingTargetIndex = null
                    }
                }
            }
        }
    }

    fun animateToSlot(targetIndex: Int) {
        if (memories.isEmpty()) return
        val clampedTarget = targetIndex.coerceIn(0, memories.lastIndex)
        val fromOverscroll = scrollPosition.value < 0f || scrollPosition.value > memories.lastIndex.toFloat()
        val changed = clampedTarget != safeIndex
        settlingTargetIndex = clampedTarget
        if (changed) {
            tactile.playDeckCardDetent()
            onCurrentIndexChange(clampedTarget)
        }
        activeSnapJob?.cancel()
        activeSnapJob = scope.launch {
            try {
                scrollPosition.animateTo(
                    targetValue = clampedTarget.toFloat(),
                    animationSpec = if (fromOverscroll) PhotoDeckPhysics.BoundaryReturnSpring else PhotoDeckPhysics.SnapSpring,
                )
            } finally {
                if (settlingTargetIndex == clampedTarget) {
                    settlingTargetIndex = null
                }
            }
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

    // 3D 照片卡组滑动视差漂移与速度滞后平滑传递给光色氛围层（克制幅度，remember 缓存弹簧零分配）
    val rawDeckParallaxDelta = if (memories.size <= 1) {
        (singleOverscrollX.value / 22f) * 0.28f
    } else {
        scrollPosition.value - safeIndex.toFloat()
    }
    val auraParallaxSpring = remember {
        spring<Float>(dampingRatio = 0.86f, stiffness = 210f)
    }
    val auraVelocitySpring = remember {
        spring<Float>(dampingRatio = 0.88f, stiffness = 180f)
    }
    val smoothAuraParallaxOffset by animateFloatAsState(
        targetValue = PhotoAmbientAuraShader.computeClampedParallaxOffset(rawDeckParallaxDelta),
        animationSpec = auraParallaxSpring,
        label = "ambient_aura_parallax_offset",
    )
    val rawAuraSwipeVelocity = if (isHorizontalDragging) {
        deckDragVelocitySlotsPerSec
    } else {
        scrollPosition.velocity
    }
    val smoothAuraSwipeVelocity by animateFloatAsState(
        targetValue = PhotoAmbientAuraShader.computeClampedSwipeVelocity(rawAuraSwipeVelocity),
        animationSpec = auraVelocitySpring,
        label = "ambient_aura_swipe_velocity",
    )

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
            // 照片主色环境光晕视差散射层（叠于纯黑劳斯莱斯星空顶之上、3D 扇形照片卡组之下，y < 0.24 严格归零）
            .photoAmbientAuraOverlay(
                timeSeconds = timeSeconds,
                primaryColor = animatedAuraPrimary,
                secondaryColor = animatedAuraSecondary,
                tiltX = tiltX,
                tiltY = tiltY,
                dimAmount = dimAmount,
                developGlow = activeDevelopGlow,
                auraIntensity = if (memories.isEmpty()) 0.48f else 0.88f,
                parallaxOffset = smoothAuraParallaxOffset,
                swipeVelocity = smoothAuraSwipeVelocity,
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
                    var dragStartIndex = scrollPosition.value.roundToInt()
                        .coerceIn(0, (latestMemoriesSize - 1).coerceAtLeast(0))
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
                                    deckDragVelocitySlotsPerSec = 0f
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
                                            dragStartIndex = dragStartIndex,
                                        )
                                        latestAnimateToSlot(targetIdx)
                                    }
                                }
                                GalleryGestureAxis.VERTICAL_PULL_DOWN -> {
                                    val vy = if (pressedCount >= 2) 0f else velocityTracker.calculateVelocity().y
                                    latestOnPullDownDragEnd(vy)
                                }
                                GalleryGestureAxis.VERTICAL_PULL_UP -> {
                                    val vy = if (pressedCount >= 2) 0f else velocityTracker.calculateVelocity().y
                                    latestOnPullUpDragEnd(vy)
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
                                    settlingTargetIndex = null
                                    dragPos = scrollPosition.value
                                    dragStartIndex = dragPos.roundToInt()
                                        .coerceIn(0, (latestMemoriesSize - 1).coerceAtLeast(0))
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
                                        deckDragVelocitySlotsPerSec = (dragPos - prevPos) * 60f
                                        val targetPos = dragPos
                                        scope.launch { scrollPosition.snapTo(targetPos) }
                                    }
                                } else if (lockedAxis == GalleryGestureAxis.VERTICAL_PULL_DOWN) {
                                    latestOnPullDownDragDelta(delta.y)
                                } else if (lockedAxis == GalleryGestureAxis.VERTICAL_PULL_UP) {
                                    latestOnPullUpDragDelta(delta.y)
                                }
                            }
                        } else {
                            change.consume()
                            if (lockedAxis == GalleryGestureAxis.HORIZONTAL_DECK) {
                                val count = latestMemoriesSize
                                if (count <= 1) {
                                    val damped = (totalDx * 0.14f).coerceIn(-22f, 22f)
                                    deckDragVelocitySlotsPerSec = 0f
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
                                    deckDragVelocitySlotsPerSec = (dragPos - prevPos) * 60f
                                    val targetPos = dragPos
                                    scope.launch { scrollPosition.snapTo(targetPos) }
                                }
                            } else if (lockedAxis == GalleryGestureAxis.VERTICAL_PULL_DOWN) {
                                latestOnPullDownDragDelta(delta.y)
                            } else if (lockedAxis == GalleryGestureAxis.VERTICAL_PULL_UP) {
                                latestOnPullUpDragDelta(delta.y)
                            }
                        }
                    }
                }
            },
    ) {
        // 空态星海展厅顶置体积聚光灯（叠于纯黑劳斯莱斯星空顶之上，remember 缓存零每帧分配）
        if (memories.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .museumSpotlightBackground(
                        timeSeconds = timeSeconds,
                        tiltX = tiltX,
                        tiltY = tiltY,
                        dimAmount = dimAmount,
                    ),
            )
        }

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
            // 1. 顶部居中星银「下拉拉手（Pull Handle）」与克制轻柔呼吸引导（充裕垂直留白，绝不拥挤）
            MuseumTopPullHandle(
                onClick = onTriggerPullDownCamera,
                isEmptyGallery = memories.isEmpty(),
                timeSeconds = timeSeconds,
                modifier = Modifier.padding(top = 4.dp),
            )

            Spacer(modifier = Modifier.height(10.dp))

            // 2. 极度纯净星空展厅顶栏（仅聚焦「人生相机」极简标题与作品本身，零冗余按钮）
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Start,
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
                    val gallerySubLabel = GalleryHeaderContract.formatHeaderSubLabel(
                        activeIndex = focusedDeckIndex,
                        record = focusedRecord,
                        isEmpty = memories.isEmpty(),
                    )
                    Text(
                        text = gallerySubLabel,
                        color = Color(0xFFA5AEBE),
                        fontFamily = if (memories.isEmpty()) FontFamily.SansSerif else LifeFonts.TechMono,
                        fontWeight = FontWeight.Medium,
                        fontSize = if (memories.isEmpty()) 11.sp else 10.sp,
                        letterSpacing = if (memories.isEmpty()) 0.35.sp else 0.9.sp,
                    )
                }
            }

            // 3. 展厅中央 3D 立体叠放扇形照片卡组（暗房抽屉升起时柔和微缩退让 scale 1.0 -> 0.94）
            val stageYieldScale = ContactSheetDrawerPhysics.computeGalleryYieldScale(albumDrawerFraction)
            val stageYieldShiftUpDp = ContactSheetDrawerPhysics.computeGalleryYieldShiftUpDp(albumDrawerFraction)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(bottom = GalleryHeaderContract.STAGE_BOTTOM_LIFT_DP.dp)
                    .graphicsLayer {
                        scaleX = stageYieldScale
                        scaleY = stageYieldScale
                        translationY = -stageYieldShiftUpDp.dp.toPx()
                    }
                    .onGloballyPositioned { coords ->
                        stageWidthPx = coords.size.width.toFloat().coerceAtLeast(1f)
                        val b = coords.boundsInRoot()
                        stageTopYInRoot = b.top
                        stageBottomYInRoot = b.bottom
                    },
            ) {
                if (memories.isEmpty()) {
                    // 空展厅：私人暗房星海展台空画框微光学剪影（零假图，0.5dp 精密金属边线 + 微光学镀膜反光）
                    MuseumEmptyStarlightStage(
                        timeSeconds = timeSeconds,
                        tiltX = tiltX,
                        tiltY = tiltY,
                        overscrollX = singleOverscrollX.value,
                        onOpenCamera = onTriggerPullDownCamera,
                    )
                } else {
                    val centerSlot = scrollPosition.value.roundToInt().coerceIn(0, memories.lastIndex)
                    val visibleSlots = ((centerSlot - 2)..(centerSlot + 2))
                        .filter { it in memories.indices }
                        .sortedByDescending { abs(it - scrollPosition.value) }

                    for (slotIndex in visibleSlots) {
                        val record = memories[slotIndex]
                        key(record.id) {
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
                            val cardEdgeAlpha = (1f - ((absDelta - 1.25f) / 0.75f).coerceIn(0f, 1f))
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
                                        alpha = cardEdgeAlpha
                                    },
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .drawWithContent {
                                            drawContent()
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

                                // 画框外底边正下方 10.dp 居中极克制 7 级稀有度微色点（评分中银灰微呼吸，零弹窗）
                                Spacer(modifier = Modifier.height(PhotoRarity.FRAME_BOTTOM_DOT_OFFSET_DP.dp))
                                PhotoRarityMicroDot(
                                    rating = record.rating,
                                    timeSeconds = timeSeconds,
                                    modifier = Modifier.graphicsLayer { alpha = plaqueAlpha },
                                )
                                Spacer(modifier = Modifier.height(8.dp))

                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.graphicsLayer {
                                        alpha = plaqueAlpha
                                    },
                                ) {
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

            // 4. 底部星空玻璃胶片序号胶囊（仅多张照片时显现）+ 暗房胶片光轨把手（上滑或点击呼出本地相册底片库）
            if (memories.size > 1) {
                val activeDotIndex = scrollPosition.value.roundToInt().coerceIn(0, memories.lastIndex)
                MuseumBrassDotPagination(
                    totalCount = memories.size,
                    currentIndex = activeDotIndex,
                    modifier = Modifier.padding(bottom = GalleryHeaderContract.PAGINATION_TO_RAIL_GAP_DP.dp),
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .pointerInput(Unit) {
                        detectTapGestures { onTriggerPullUpAlbum() }
                    }
                    .padding(horizontal = 28.dp, vertical = 10.dp),
            ) {
                if (memories.isEmpty()) {
                    val bottomBreathOffsetDp = GalleryEmptyStateContract.computeBottomGuideOffsetDp(timeSeconds)
                    val breathPulse = GalleryEmptyStateContract.computeBreathingPulse(timeSeconds)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .graphicsLayer {
                                translationY = bottomBreathOffsetDp.dp.toPx()
                            }
                            .padding(bottom = 7.dp),
                    ) {
                        Canvas(modifier = Modifier.size(width = 6.5.dp, height = 4.dp)) {
                            val p = Path().apply {
                                moveTo(0.8.dp.toPx(), size.height - 0.8.dp.toPx())
                                lineTo(size.width * 0.5f, 0.8.dp.toPx())
                                lineTo(size.width - 0.8.dp.toPx(), size.height - 0.8.dp.toPx())
                            }
                            drawPath(
                                path = p,
                                color = Color(0xFFE6CFA8).copy(alpha = 0.48f + 0.34f * breathPulse),
                                style = Stroke(width = 1.05.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                            )
                        }
                        Text(
                            text = GalleryEmptyStateContract.BOTTOM_GUIDE_TEXT,
                            color = Color(0xFFA6AEBF).copy(alpha = 0.62f + 0.24f * breathPulse),
                            fontFamily = FontFamily.SansSerif,
                            fontWeight = FontWeight.Normal,
                            fontSize = 10.sp,
                            letterSpacing = 0.65.sp,
                        )
                    }
                }
                DarkroomFilmRailHandleVisual()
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
 * 画廊空态私人暗房「星海展台」微光学空画框剪影：
 * - 严格零内置假照片；
 * - 0.5.dp 冷银/香槟金精密金属边线 + 微光学镀膜斜向反光 + 深暗内槽微暗影 + 四角取景微角标；
 * - 搭配清脆年轻的一句话邀请文案，轻触展框直接唤起相机，与上下滑动手势零冲突。
 */
@Composable
private fun MuseumEmptyStarlightStage(
    timeSeconds: Float,
    tiltX: Float,
    tiltY: Float,
    overscrollX: Float,
    onOpenCamera: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val breathPulse = GalleryEmptyStateContract.computeBreathingPulse(timeSeconds)
    val clampedTiltX = tiltX.coerceIn(-1f, 1f)
    val clampedTiltY = tiltY.coerceIn(-1f, 1f)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth(PhotoDeckPhysics.FRAME_WIDTH_FRACTION)
            .aspectRatio(GalleryEmptyStateContract.FRAME_ASPECT_RATIO)
            .graphicsLayer {
                cameraDistance = 14f * density.density
                translationX = overscrollX
                rotationY = clampedTiltX * 2.4f
                rotationX = -clampedTiltY * 2.0f
            }
            .pointerInput(Unit) {
                detectTapGestures { onOpenCamera() }
            },
    ) {
        // 空画框微光学镀膜剪影 + 0.5dp 冷银/香槟金精密金属边线 + 内槽微暗影
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cornerR = CornerRadius(10.dp.toPx(), 10.dp.toPx())
            val hairlinePx = GalleryEmptyStateContract.FRAME_HAIRLINE_DP.dp.toPx()

            // 1. 底部与外缘克制展台悬浮柔影
            drawRoundRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF000000).copy(alpha = 0.56f),
                        Color(0xFF000000).copy(alpha = 0.22f),
                        Color.Transparent,
                    ),
                    center = Offset(w * 0.5f, h * 0.54f),
                    radius = maxOf(w, h) * 0.68f,
                ),
                cornerRadius = cornerR,
            )

            // 2. 深暗丝绒展框内腔底色（不发灰，与 #010102 星空自然融汇）
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF090B10).copy(alpha = 0.72f),
                        Color(0xFF040508).copy(alpha = 0.80f),
                        Color(0xFF020204).copy(alpha = 0.86f),
                    ),
                ),
                cornerRadius = cornerR,
            )

            // 3. 微光学镀膜斜向反光（随陀螺仪轻柔滑移，克制透明度 <= 0.08）
            val sheenShift = clampedTiltX * w * 0.16f
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color(0xFFCDE2FF).copy(alpha = 0.048f + 0.018f * breathPulse),
                        Color(0xFFF3DEC0).copy(alpha = 0.032f + 0.012f * breathPulse),
                        Color.Transparent,
                    ),
                    start = Offset(w * 0.08f + sheenShift, 0f),
                    end = Offset(w * 0.84f + sheenShift, h * 0.72f),
                ),
                cornerRadius = cornerR,
            )

            // 4. 内槽微暗影（顶部与四周轻柔凹陷景深）
            val insetShadowPx = 12.dp.toPx()
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF000000).copy(alpha = 0.52f),
                        Color.Transparent,
                    ),
                    startY = 0f,
                    endY = insetShadowPx * 1.8f,
                ),
                cornerRadius = cornerR,
            )

            // 5. 0.5dp 精密冷银/香槟金金属边线（随陀螺仪掠射微亮）
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xFFDCE4F4).copy(alpha = 0.52f + 0.16f * breathPulse),
                        Color(0xFFE6CFA8).copy(alpha = 0.44f + 0.14f * breathPulse),
                        Color(0xFF474E5E).copy(alpha = 0.34f),
                        Color(0xFFC6D2E6).copy(alpha = 0.42f),
                    ),
                    start = Offset(w * (0.10f + clampedTiltX * 0.12f), 0f),
                    end = Offset(w * (0.92f + clampedTiltX * 0.12f), h),
                ),
                cornerRadius = cornerR,
                style = Stroke(width = hairlinePx),
            )

            // 6. 内嵌无酸装裱槽细线与四角微取景角标
            val matInset = 14.dp.toPx()
            val innerSize = Size(
                (w - matInset * 2f).coerceAtLeast(1f),
                (h - matInset * 2f).coerceAtLeast(1f),
            )
            val innerR = CornerRadius(4.dp.toPx(), 4.dp.toPx())
            drawRoundRect(
                color = Color(0xFFE6CFA8).copy(alpha = 0.14f + 0.05f * breathPulse),
                topLeft = Offset(matInset, matInset),
                size = innerSize,
                cornerRadius = innerR,
                style = Stroke(width = hairlinePx),
            )

            val tickLen = 7.dp.toPx()
            val tickStroke = 0.75.dp.toPx()
            val tickColor = Color(0xFFDCE4F4).copy(alpha = 0.42f + 0.14f * breathPulse)
            val left = matInset
            val top = matInset
            val right = w - matInset
            val bottom = h - matInset
            // 左上
            drawLine(tickColor, Offset(left, top + tickLen), Offset(left, top), strokeWidth = tickStroke, cap = StrokeCap.Round)
            drawLine(tickColor, Offset(left, top), Offset(left + tickLen, top), strokeWidth = tickStroke, cap = StrokeCap.Round)
            // 右上
            drawLine(tickColor, Offset(right - tickLen, top), Offset(right, top), strokeWidth = tickStroke, cap = StrokeCap.Round)
            drawLine(tickColor, Offset(right, top), Offset(right, top + tickLen), strokeWidth = tickStroke, cap = StrokeCap.Round)
            // 左下
            drawLine(tickColor, Offset(left, bottom - tickLen), Offset(left, bottom), strokeWidth = tickStroke, cap = StrokeCap.Round)
            drawLine(tickColor, Offset(left, bottom), Offset(left + tickLen, bottom), strokeWidth = tickStroke, cap = StrokeCap.Round)
            // 右下
            drawLine(tickColor, Offset(right - tickLen, bottom), Offset(right, bottom), strokeWidth = tickStroke, cap = StrokeCap.Round)
            drawLine(tickColor, Offset(right, bottom - tickLen), Offset(right, bottom), strokeWidth = tickStroke, cap = StrokeCap.Round)
        }

        // 中央极简光学十字星微徽与清脆年轻邀请文案
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 28.dp),
        ) {
            Canvas(modifier = Modifier.size(30.dp)) {
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                val ringR = size.minDimension * 0.36f
                val strokePx = 0.75.dp.toPx()
                val accentColor = Color(0xFFE6CFA8).copy(alpha = 0.56f + 0.24f * breathPulse)
                drawCircle(
                    color = accentColor,
                    radius = ringR,
                    center = Offset(cx, cy),
                    style = Stroke(width = strokePx),
                )
                val arm = size.minDimension * 0.14f
                val gap = ringR + 2.dp.toPx()
                drawLine(accentColor, Offset(cx, cy - gap - arm), Offset(cx, cy - gap), strokeWidth = strokePx, cap = StrokeCap.Round)
                drawLine(accentColor, Offset(cx, cy + gap), Offset(cx, cy + gap + arm), strokeWidth = strokePx, cap = StrokeCap.Round)
                drawLine(accentColor, Offset(cx - gap - arm, cy), Offset(cx - gap, cy), strokeWidth = strokePx, cap = StrokeCap.Round)
                drawLine(accentColor, Offset(cx + gap, cy), Offset(cx + gap + arm, cy), strokeWidth = strokePx, cap = StrokeCap.Round)
                drawCircle(
                    color = Color(0xFFF3F6FD).copy(alpha = 0.65f + 0.30f * breathPulse),
                    radius = 1.4.dp.toPx(),
                    center = Offset(cx, cy),
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = GalleryEmptyStateContract.HEADLINE_TEXT,
                color = Color(0xFFF3F5FA),
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 17.sp,
                letterSpacing = 1.1.sp,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = GalleryEmptyStateContract.SUBTITLE_TEXT,
                color = Color(0xFF9EA7BA).copy(alpha = 0.86f),
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Normal,
                fontSize = 12.sp,
                letterSpacing = 0.45.sp,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = GalleryEmptyStateContract.STAGE_CODE_LABEL,
                color = Color(0xFF7B8396).copy(alpha = 0.78f),
                fontFamily = LifeFonts.TechMono,
                fontWeight = FontWeight.Medium,
                fontSize = 9.5.sp,
                letterSpacing = 1.6.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * 星空展厅顶部居中极简「下拉拉手（Pull Handle）」与轻柔物理呼吸引导。
 */
@Composable
private fun MuseumTopPullHandle(
    onClick: () -> Unit,
    isEmptyGallery: Boolean = false,
    timeSeconds: Float = 0f,
    modifier: Modifier = Modifier,
) {
    val breathOffsetDp = if (isEmptyGallery) {
        GalleryEmptyStateContract.computeTopGuideOffsetDp(timeSeconds)
    } else {
        0f
    }
    val breathPulse = if (isEmptyGallery) {
        GalleryEmptyStateContract.computeBreathingPulse(timeSeconds)
    } else {
        0.5f
    }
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
                color = Color(0xFF565A66).copy(alpha = if (isEmptyGallery) 0.72f + 0.22f * breathPulse else 0.88f),
                cornerRadius = CornerRadius(r, r),
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.5.dp),
            modifier = Modifier.graphicsLayer {
                translationY = breathOffsetDp.dp.toPx()
            },
        ) {
            Text(
                text = if (isEmptyGallery) GalleryEmptyStateContract.TOP_GUIDE_TEXT else "下拉拍一张～",
                color = Color(0xFF9EA7BA).copy(alpha = if (isEmptyGallery) 0.68f + 0.24f * breathPulse else 0.86f),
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
                    color = Color(0xFFFF6B3D).copy(alpha = if (isEmptyGallery) 0.62f + 0.30f * breathPulse else 0.82f),
                    style = Stroke(width = 1.15.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }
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
 * 星空展厅顶栏副标真实 EXIF 焦段同步与底部垂直呼吸间距契约（支持 JVM 单元测试校验）：
 * - 左上角副标实时绑定当前焦点照片 `stampText` 中的真实 EXIF 焦段（如 `85MM` / `28MM`），无 EXIF 时优雅回退 `35MM`；
 * - 适度抬升 3D 画框舞台并拉开页码胶囊与底部暗房胶片光轨把手之间的垂直留白（`22.dp`，较旧版增加 `14.dp`）。
 */
internal object GalleryHeaderContract {
    const val DEFAULT_FOCAL_LENGTH_LABEL: String = "35MM"
    const val EMPTY_GALLERY_SUB_LABEL: String = "今天还没拍照哦 ✨"
    const val STAGE_BOTTOM_LIFT_DP: Float = 22f
    const val PAGINATION_TO_RAIL_GAP_DP: Float = 22f

    private val FOCAL_MM_REGEX = Regex("""(?<!\d)(\d{2,3})\s*MM\b""", RegexOption.IGNORE_CASE)

    /** 从照片钢印 `stampText` 中解析真实等效焦段（如 `2026.12.29 · 85MM` -> `85MM`），无 EXIF 时优雅回退 `35MM`。 */
    fun resolveFocalLengthLabel(stampText: String?): String {
        if (stampText.isNullOrBlank()) return DEFAULT_FOCAL_LENGTH_LABEL
        val match = FOCAL_MM_REGEX.find(stampText) ?: return DEFAULT_FOCAL_LENGTH_LABEL
        val mm = match.groupValues.getOrNull(1)?.toIntOrNull() ?: return DEFAULT_FOCAL_LENGTH_LABEL
        return if (mm in 10..600) "${mm}MM" else DEFAULT_FOCAL_LENGTH_LABEL
    }

    /** 格式化首页左上角副标：空画廊展示轻盈邀请，有作品时实时同步 `NO.XX · <真实焦段>`。 */
    fun formatHeaderSubLabel(
        activeIndex: Int,
        record: MemoryRecord?,
        isEmpty: Boolean,
    ): String {
        if (isEmpty || record == null) return EMPTY_GALLERY_SUB_LABEL
        val idxStr = (activeIndex.coerceAtLeast(0) + 1).toString().padStart(2, '0')
        val focalLabel = resolveFocalLengthLabel(record.stampText)
        return "NO.$idxStr · $focalLabel"
    }
}

/**
 * 画廊零照片空态「星海展台」文案与物理呼吸微动效契约（支持 JVM 单元测试校验）：
 * - 严格遵守零内置假照片与清脆年轻中文文案红线；
 * - 物理阻尼谐波微呼吸引导（零渐隐切换），顶部向下、底部向上双向克制呼应。
 */
internal object GalleryEmptyStateContract {
    const val FRAME_HAIRLINE_DP: Float = 0.5f
    const val FRAME_ASPECT_RATIO: Float = 0.78f
    const val MAX_BREATH_OFFSET_DP: Float = 2.4f
    const val HEADLINE_TEXT: String = "这一帧，留给此刻"
    const val SUBTITLE_TEXT: String = "轻点展框或下拉开启相机"
    const val TOP_GUIDE_TEXT: String = "下拉开启相机"
    const val BOTTOM_GUIDE_TEXT: String = "上滑打开暗房底片库"
    const val STAGE_CODE_LABEL: String = "STARLIGHT GALLERY · 00"

    /** 返回画廊空态全部展示文案列表，用于自动化红线扫描。 */
    fun allEmptyStateTexts(): List<String> = listOf(
        GalleryHeaderContract.EMPTY_GALLERY_SUB_LABEL,
        HEADLINE_TEXT,
        SUBTITLE_TEXT,
        TOP_GUIDE_TEXT,
        BOTTOM_GUIDE_TEXT,
        STAGE_CODE_LABEL,
    )

    /** 计算柔和阻尼谐波呼吸脉冲（范围严格落在 `[0f, 1f]`，非有限值安全回退 `0.5f`）。 */
    fun computeBreathingPulse(timeSeconds: Float): Float {
        if (!timeSeconds.isFinite()) return 0.5f
        val raw = 0.5 + 0.5 * sin(timeSeconds.toDouble() * 1.65 - PI * 0.5)
        // 平滑二次缓动模拟轻微物理阻尼停顿感
        val eased = raw * raw * (3.0 - 2.0 * raw)
        return eased.toFloat().coerceIn(0f, 1f)
    }

    /** 顶部「下拉开启相机」向下轻柔呼吸位移（`[0f, MAX_BREATH_OFFSET_DP]`）。 */
    fun computeTopGuideOffsetDp(timeSeconds: Float): Float =
        computeBreathingPulse(timeSeconds) * MAX_BREATH_OFFSET_DP

    /** 底部「上滑打开暗房底片库」向上轻柔呼吸位移（`[-MAX_BREATH_OFFSET_DP, 0f]`）。 */
    fun computeBottomGuideOffsetDp(timeSeconds: Float): Float =
        -computeBreathingPulse(timeSeconds) * MAX_BREATH_OFFSET_DP
}

/**
 * 3D 立体叠放照片卡组 touchSlop 方向锁定协议（支持 JVM 单元测试校验）：
 * - 手指按下及总位移未超过 `touchSlopPx` 时返回 `NONE`（绝不消费，让中央画框与铭牌短按 100% 穿透）；
 * - 超过 `touchSlopPx` 且 `|dx| > |dy|`（在卡组舞台区域内）锁定 `HORIZONTAL_DECK` 驱动 3D 扇形照片卡组滑动；
 * - 超过 `touchSlopPx` 且 `dy > 0`、`|dy| > |dx|` 锁定 `VERTICAL_PULL_DOWN` 驱动顶部下拉迷你 Pico Cam；
 * - 超过 `touchSlopPx` 且 `dy < 0`、`|dy| > |dx|` 锁定 `VERTICAL_PULL_UP` 驱动底部上滑暗房接触印相抽屉。
 */
internal enum class GalleryGestureAxis {
    NONE,
    HORIZONTAL_DECK,
    VERTICAL_PULL_DOWN,
    VERTICAL_PULL_UP,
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
            totalDy < -slop && absDy > absDx -> GalleryGestureAxis.VERTICAL_PULL_UP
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
    const val LOW_VELOCITY_SWITCH_THRESHOLD: Float = 0.35f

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
        dragStartIndex: Int? = null,
    ): Int {
        if (itemCount <= 1) return 0
        val lastIndex = itemCount - 1
        val startIdx = (dragStartIndex ?: currentPos.roundToInt()).coerceIn(0, lastIndex)
        val clampedPos = currentPos.coerceIn(0f, lastIndex.toFloat())
        val target = when {
            velocityPxPerSec < -FLING_VELOCITY_THRESHOLD_PX -> {
                if (clampedPos < startIdx.toFloat() - 0.05f) {
                    maxOf(startIdx, kotlin.math.floor(clampedPos).toInt() + 1)
                } else {
                    maxOf(startIdx + 1, kotlin.math.floor(clampedPos).toInt() + 1)
                }
            }
            velocityPxPerSec > FLING_VELOCITY_THRESHOLD_PX -> {
                if (clampedPos > startIdx.toFloat() + 0.05f) {
                    minOf(startIdx, kotlin.math.ceil(clampedPos).toInt() - 1)
                } else {
                    minOf(startIdx - 1, kotlin.math.ceil(clampedPos).toInt() - 1)
                }
            }
            else -> {
                if (dragStartIndex == null) {
                    clampedPos.roundToInt()
                } else {
                    val delta = clampedPos - startIdx.toFloat()
                    when {
                        delta >= LOW_VELOCITY_SWITCH_THRESHOLD -> maxOf(startIdx + 1, clampedPos.roundToInt())
                        delta <= -LOW_VELOCITY_SWITCH_THRESHOLD -> minOf(startIdx - 1, clampedPos.roundToInt())
                        else -> startIdx
                    }
                }
            }
        }
        return target.coerceIn(0, lastIndex)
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
