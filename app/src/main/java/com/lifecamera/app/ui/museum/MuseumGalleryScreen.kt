package com.lifecamera.app.ui.museum

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.imageLoader
import coil.request.Disposable
import coil.request.ImageRequest
import coil.size.Precision
import com.lifecamera.app.LifeCameraApplication
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.ExhibitUndoDeleteContract
import com.lifecamera.app.data.GalleryScalabilityContract
import com.lifecamera.app.data.ImageCacheBudgetContract
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.PaperJournalStorage
import com.lifecamera.app.data.PendingExhibitDeletion
import com.lifecamera.app.data.PhotoAmbientColorExtractor
import com.lifecamera.app.data.PhotoRarity
import com.lifecamera.app.data.PhotoStorage
import com.lifecamera.app.shaders.PhotoDissolveRebuildShader
import com.lifecamera.app.shaders.museumMicroCementWallBackground
import com.lifecamera.app.ui.accessibility.AccessibilitySemanticsContract
import com.lifecamera.app.ui.accessibility.AppAccessibilityLabelSpec
import com.lifecamera.app.ui.accessibility.GalleryCustomActionId
import com.lifecamera.app.ui.accessibility.ReducedMotionAdaptationSpec
import com.lifecamera.app.ui.accessibility.ReducedMotionPolicy
import com.lifecamera.app.ui.album.ContactSheetDrawerPhysics
import com.lifecamera.app.ui.album.DarkroomFilmRailHandleVisual
import com.lifecamera.app.ui.layout.EdgeToEdgeInsetsContract
import com.lifecamera.app.ui.perf.CraftRenderBudget
import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.perf.ThermalAndBatteryCraftContract
import com.lifecamera.app.ui.theme.ContrastTypographyContract
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 当代摄影美术馆深炭灰微水泥展墙 + 顶部轨道射灯 + 3D 立体叠放扇形照片卡组主空间（全 App 零底部导航栏）：
 * - 背景：AGSL `MuseumMicroCementWallShader`（深炭灰 `#141517` ~ `#1B1C1F` PBR 解析法线微水泥展墙 +
 *   顶部 3600K 暖白博物馆轨道射灯 + 经 OKLab 物理衰减 `<= 12%` 的焦点照片主色墙面自然漫反射）；
 * - 顶部栏区（全屏零文字）：
 *   - 顶部居中：纯几何暗房拉手微横杠，支持点击或向下拖拽 1:1 跟手唤起暗房底片库；
 *   - 顶部左上隐形热区：零可见字符，保留「像诉」TalkBack 无障碍朗读与一键回溯最新展品能力；
 * - 底部安全区上方：极简手势光轨把手，支持上滑或轻触唤起迷你朱红 Pico Cam
 * - 中央展品区：3D 立体叠放扇形照片卡组（`PhotoDeckPhysics`），背后挂载贴墙 AO 接触影 + 柔焦投射影
 *   - 画框外底边正下方 10.dp 居中呈现克制 7 级稀有度微色点（画框下方严格零文字）；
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
    tiltX: Float = 0f,
    tiltY: Float = 0f,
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
    cameraRevealProgress: Float = 0f,
    albumDrawerFraction: Float = 0f,
    pendingDeletion: PendingExhibitDeletion? = null,
    onUndoPendingDeletion: (() -> Unit)? = null,
    storageGuardNotice: String? = null,
    onDismissStorageGuardNotice: (() -> Unit)? = null,
    craftRenderBudget: CraftRenderBudget = ThermalAndBatteryCraftContract.budgetFor(CraftRenderTier.ULTRA),
    motionPolicy: ReducedMotionPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(
        ReducedMotionAdaptationSpec.DEFAULT_DURATION_SCALE,
    ),
    tiltXProvider: () -> Float = { tiltX },
    tiltYProvider: () -> Float = { tiltY },
    dimAmountProvider: () -> Float = { dimAmount },
    pullDownOffsetYPxProvider: () -> Float = { pullDownOffsetYPx },
    developProgressProvider: () -> Float = { developProgress },
    onInterruptDevelop: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val density = LocalDensity.current
    val zeroFloatProvider = remember { { 0f } }
    val oneFloatProvider = remember { { 1f } }
    val journalRevision by PaperJournalStorage.journalRevision.collectAsState()

    // 连续时间轴按需驱动像素针显影、空态克制呼吸引导与稀有度微光点：
    // 1. 仅使用 mutableFloatStateOf + lambda provider，在绘制阶段读取，绝不在顶层触发整棵画廊树重组；
    // 2. 静止非空态（无显影、无待评分、无流光稀有度）自动暂停 withFrameNanos 循环，零空转 CPU/GPU 唤醒。
    val timeSecondsState = remember { mutableFloatStateOf(0f) }
    val timeSecondsProvider = remember { { timeSecondsState.floatValue } }
    val safeIndex = if (memories.isEmpty()) 0 else currentIndex.coerceIn(0, memories.lastIndex)
    val isDevelopRunning = developingRecordId != null && !PhotoDissolveRebuildShader.isCompleteAndZeroed(developProgress)
    val activeRecordNeedsClock = remember(memories, safeIndex) {
        val rec = memories.getOrNull(safeIndex)
        rec != null && (rec.rating == null || (rec.rating.resolvedRarity().sweepCycleSeconds > 0f))
    }
    val needsFrameClock = (memories.isEmpty() && motionPolicy.enableAmbientBreathing) ||
        (isDevelopRunning && !motionPolicy.useInstantPixelDevelop) ||
        (activeRecordNeedsClock && motionPolicy.enableAmbientBreathing)
    LaunchedEffect(
        needsFrameClock,
        craftRenderBudget.tier,
        craftRenderBudget.starlightTargetFps,
        craftRenderBudget.starlightTimeScale,
        motionPolicy.enableAmbientBreathing,
    ) {
        if (!needsFrameClock || craftRenderBudget.starlightTargetFps <= 0 || craftRenderBudget.starlightTimeScale <= 0f) {
            return@LaunchedEffect
        }
        var lastFrameNanos = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val elapsedMs = (now - lastFrameNanos) / 1_000_000L
                if (!ThermalAndBatteryCraftContract.shouldThrottleStarlightFrame(elapsedMs, craftRenderBudget)) {
                    lastFrameNanos = now
                    timeSecondsState.floatValue += ThermalAndBatteryCraftContract.computeStarlightDeltaSeconds(
                        elapsedMsSinceLastFrame = elapsedMs,
                        budget = craftRenderBudget,
                    )
                }
            }
        }
    }

    // 3D 星海卡组邻近展品静默预取：通过 GalleryScalabilityContract.computeDeckWindow 锁定恒定预取窗口（±4），
    // 并按距离优先顺序（+1, -1, +2, -2）预热至 Coil 内存缓存，滑离视窗自动取消未完成预取，500+ 藏品零内存峰值膨胀。
    LaunchedEffect(safeIndex, memories.size) {
        val deckWindow = GalleryScalabilityContract.computeDeckWindow(
            activeIndex = safeIndex,
            totalCount = memories.size,
        )
        val prefetchIndices = ImageCacheBudgetContract.computeDeckPrefetchIndices(
            currentIndex = deckWindow.centerIndex,
            totalCount = deckWindow.totalCount,
            radius = GalleryScalabilityContract.DEFAULT_PREFETCH_RADIUS,
        ).filter { it in deckWindow.prefetchIndices }
        if (prefetchIndices.isEmpty()) return@LaunchedEffect
        val decodePx = LifeCameraApplication.activeCacheBudget.maxDisplayDecodePx
        val imageLoader = context.imageLoader
        val disposables = ArrayList<Disposable>(prefetchIndices.size)
        try {
            val currentRecord = memories.getOrNull(deckWindow.centerIndex)
            if (currentRecord != null && PhotoStorage.getCachedPhotoDimensions(currentRecord.photoPath) == null) {
                launch { PhotoStorage.probePhotoDimensions(currentRecord.photoPath) }
            }
            for (index in prefetchIndices) {
                val record = memories.getOrNull(index) ?: continue
                if (PhotoStorage.getCachedPhotoDimensions(record.photoPath) == null) {
                    launch { PhotoStorage.probePhotoDimensions(record.photoPath) }
                }
                val request = ImageRequest.Builder(context)
                    .data(File(record.photoPath))
                    .size(decodePx)
                    .precision(Precision.INEXACT)
                    .crossfade(false)
                    .build()
                disposables.add(imageLoader.enqueue(request))
            }
            awaitCancellation()
        } finally {
            for (disposable in disposables) {
                disposable.dispose()
            }
        }
    }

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

    // 预提取当前焦点与左右邻卡的三点氛围色板至内存缓存，确保起手拖拽首帧即可 120fps OKLab 实时流淌过渡
    val auraPaletteCacheRevisionState = remember { mutableIntStateOf(0) }
    val focusedDeckIndex = if (memories.isEmpty()) {
        0
    } else {
        scrollPosition.value.roundToInt().coerceIn(0, memories.lastIndex)
    }
    val focusedRecord = memories.getOrNull(focusedDeckIndex)
    val prevRecord = memories.getOrNull(focusedDeckIndex - 1)
    val nextRecord = memories.getOrNull(focusedDeckIndex + 1)
    LaunchedEffect(
        focusedRecord?.id,
        focusedRecord?.photoPath,
        prevRecord?.id,
        prevRecord?.photoPath,
        nextRecord?.id,
        nextRecord?.photoPath,
    ) {
        val candidates = listOfNotNull(focusedRecord, nextRecord, prevRecord)
        for (record in candidates) {
            if (PhotoAmbientColorExtractor.getCached(record.id) == null) {
                PhotoAmbientColorExtractor.extractForMemory(
                    memoryId = record.id,
                    photoPath = record.photoPath,
                )
                auraPaletteCacheRevisionState.intValue++
            }
        }
    }

    // 供绘制期延迟读取的墙面 OKLab 漫反射插值数据源（零组合期高频重组）
    val latestMemories by rememberUpdatedState(memories)
    val latestRenderTier by rememberUpdatedState(craftRenderBudget.tier)
    val latestDevelopingRecordId by rememberUpdatedState(developingRecordId)
    val latestDevelopProgressProvider by rememberUpdatedState(developProgressProvider)
    val latestOnInterruptDevelop by rememberUpdatedState(onInterruptDevelop)
    val developSpotlightBreathProvider = remember {
        {
            if (latestDevelopingRecordId == null) {
                0f
            } else {
                val budget = PixelNeedleDevelopChoreographyContract.resolvePixelNeedleRenderBudget(latestRenderTier)
                if (!budget.enableWallSpotlightBreath) {
                    0f
                } else {
                    PixelNeedleDevelopChoreographyContract
                        .computeDevelopChoreographyFrame(progress = latestDevelopProgressProvider())
                        .wallSpotlightBreathGain
                }
            }
        }
    }
    val activeDevelopGlow = remember(developingRecordId, developProgress) {
        if (developingRecordId == null) {
            0f
        } else {
            PhotoDissolveRebuildShader.computeOuterAuraHaloIntensity(developProgress)
        }
    }
    // 静态焦点色板回退（仅焦点切换或缓存就绪时刷新，绝不在滑卡期间高频重组）
    val staticAuraPair = remember(focusedRecord?.id, memories.size, auraPaletteCacheRevisionState.intValue) {
        AmbientAuraInterpolationContract.resolveAdjacentPalettePair(
            records = memories,
            activeIndex = focusedDeckIndex,
            dragOffsetFraction = 0f,
        )
    }
    val blendedAuraFrame = remember(staticAuraPair) {
        AmbientAuraInterpolationContract.blendDeckAura(
            currentPalette = staticAuraPair.currentPalette,
            neighborPalette = staticAuraPair.neighborPalette,
            dragProgressFraction = staticAuraPair.dragProgressFraction,
            dragDirectionSign = staticAuraPair.dragDirectionSign,
        )
    }
    val wallPhotoBounceTint = remember(
        memories.isEmpty(),
        blendedAuraFrame.palette.primaryArgb,
        activeDevelopGlow,
    ) {
        MuseumWallLightingContract.computeWallPhotoBounceTint(
            photoDominantArgb = if (memories.isEmpty()) null else blendedAuraFrame.palette.primaryArgb,
            hasPhoto = memories.isNotEmpty(),
            maxBounceRatio = (
                MuseumWallLightingContract.DEFAULT_WALL_BOUNCE_RATIO + activeDevelopGlow * 0.025f
                ).coerceAtMost(MuseumWallLightingContract.MAX_WALL_BOUNCE_RATIO),
        )
    }
    val latestActiveDevelopGlow by rememberUpdatedState(activeDevelopGlow)
    val wallTintBlendProvider = remember {
        {
            @Suppress("UNUSED_VARIABLE")
            val cacheRevision = auraPaletteCacheRevisionState.intValue
            val currentMemories = latestMemories
            val tier = latestRenderTier
            if (currentMemories.isEmpty()) {
                if (tier == CraftRenderTier.THERMAL_GUARD) {
                    GalleryAmbientOpticsCohesionContract.THERMAL_GUARD_STATIC_WALL_SPEC
                } else {
                    GalleryAmbientOpticsCohesionContract.NEUTRAL_WARM_CHARCOAL_SPEC
                }
            } else {
                val deckPos = scrollPosition.value
                val maxIdx = currentMemories.lastIndex
                val anchorIdx: Int
                val neighborIdx: Int
                val offsetFrac: Float
                if (currentMemories.size == 1) {
                    anchorIdx = 0
                    neighborIdx = 0
                    offsetFrac = 0f
                } else if (deckPos <= 0f) {
                    anchorIdx = 0
                    neighborIdx = 0
                    offsetFrac = 0f
                } else if (deckPos >= maxIdx.toFloat()) {
                    anchorIdx = maxIdx
                    neighborIdx = maxIdx
                    offsetFrac = 0f
                } else {
                    anchorIdx = floor(deckPos).toInt().coerceIn(0, maxIdx)
                    neighborIdx = (anchorIdx + 1).coerceAtMost(maxIdx)
                    offsetFrac = (deckPos - anchorIdx.toFloat()).coerceIn(0f, 1f)
                }
                val currentArgb = PhotoAmbientColorExtractor.getCached(currentMemories[anchorIdx].id)?.let { palette ->
                    AmbientAuraInterpolationContract.fromPhotoAmbientPalette(palette).primaryArgb
                }
                val neighborArgb = if (neighborIdx == anchorIdx) {
                    currentArgb
                } else {
                    PhotoAmbientColorExtractor.getCached(currentMemories[neighborIdx].id)?.let { palette ->
                        AmbientAuraInterpolationContract.fromPhotoAmbientPalette(palette).primaryArgb
                    }
                }
                val requestedWeight = (
                    GalleryAmbientOpticsCohesionContract.DEFAULT_WALL_BOUNCE_WEIGHT +
                        latestActiveDevelopGlow * 0.025f
                    ).coerceAtMost(GalleryAmbientOpticsCohesionContract.MAX_WALL_BOUNCE_WEIGHT)
                GalleryAmbientOpticsCohesionContract.computeBlendedWallTint(
                    currentDominantArgb = currentArgb,
                    neighborDominantArgb = neighborArgb,
                    deckOffsetFraction = offsetFrac,
                    renderTier = tier,
                    requestedBounceWeight = requestedWeight,
                )
            }
        }
    }

    // 外部索引变更（例如拍照/导入新挂画至 index 0 或删除照片）时同步照片卡组位置；
    // 当处于新导入/拍照显影置顶（developingRecordId != null && safeIndex == 0）时立即瞬时对齐 index 0，
    // 避免抽屉关闭后出现从旧索引滑回 0 的横向跳动；其余情况若已在向同一 safeIndex 吸附，绝不抢占取消。
    LaunchedEffect(safeIndex, memories.size, developingRecordId) {
        if (memories.isEmpty()) {
            activeSnapJob?.cancel()
            settlingTargetIndex = null
            scrollPosition.snapTo(0f)
        } else if (!isHorizontalDragging &&
            settlingTargetIndex != safeIndex &&
            abs(scrollPosition.value - safeIndex.toFloat()) > 0.005f
        ) {
            val isNewTopDevelop = developingRecordId != null && safeIndex == 0
            val fromOverscroll = scrollPosition.value < 0f || scrollPosition.value > memories.lastIndex.toFloat()
            activeSnapJob?.cancel()
            settlingTargetIndex = safeIndex
            activeSnapJob = scope.launch {
                try {
                    if (motionPolicy.useInstantDeckSnap || isNewTopDevelop) {
                        scrollPosition.snapTo(safeIndex.toFloat())
                    } else {
                        scrollPosition.animateTo(
                            targetValue = safeIndex.toFloat(),
                            animationSpec = if (fromOverscroll) PhotoDeckPhysics.BoundaryReturnSpring else PhotoDeckPhysics.SnapSpring,
                        )
                    }
                } finally {
                    if (settlingTargetIndex == safeIndex) {
                        settlingTargetIndex = null
                    }
                }
            }
        }
    }

    fun animateToSlot(
        targetIndex: Int,
        springStiffness: Float? = null,
        springDampingRatio: Float? = null,
        triggerDetentHaptic: Boolean = true,
    ) {
        if (memories.isEmpty()) return
        val clampedTarget = targetIndex.coerceIn(0, memories.lastIndex)
        val fromOverscroll = scrollPosition.value < 0f || scrollPosition.value > memories.lastIndex.toFloat()
        val changed = clampedTarget != safeIndex
        settlingTargetIndex = clampedTarget
        if (changed) {
            if (triggerDetentHaptic) {
                tactile.playDeckCardDetent()
            }
            onCurrentIndexChange(clampedTarget)
        }
        val targetSpring = when {
            fromOverscroll -> PhotoDeckPhysics.BoundaryReturnSpring
            springStiffness != null && springDampingRatio != null -> spring(
                dampingRatio = springDampingRatio,
                stiffness = springStiffness,
            )
            else -> PhotoDeckPhysics.SnapSpring
        }
        activeSnapJob?.cancel()
        activeSnapJob = scope.launch {
            try {
                if (motionPolicy.useInstantDeckSnap) {
                    scrollPosition.snapTo(clampedTarget.toFloat())
                } else {
                    scrollPosition.animateTo(
                        targetValue = clampedTarget.toFloat(),
                        animationSpec = targetSpring,
                    )
                }
            } finally {
                if (settlingTargetIndex == clampedTarget) {
                    settlingTargetIndex = null
                }
            }
        }
    }

    val latestAnimateToDeckDecision by rememberUpdatedState<(DeckFlingDecision) -> Unit> { decision ->
        animateToSlot(
            targetIndex = decision.targetIndex,
            springStiffness = decision.springStiffness,
            springDampingRatio = decision.springDampingRatio,
            triggerDetentHaptic = decision.shouldTriggerDetentHaptic,
        )
    }

    // 3D 照片卡组滑动视差微移平滑传递给微水泥展墙（克制幅度，remember 缓存弹簧零分配）
    val rawDeckParallaxDelta = if (memories.size <= 1) {
        (singleOverscrollX.value / 22f) * 0.28f
    } else {
        scrollPosition.value - safeIndex.toFloat()
    }
    val wallSwipeParallaxSpring = remember {
        spring<Float>(dampingRatio = 0.86f, stiffness = 210f)
    }
    val targetWallSwipeOffset = if (craftRenderBudget.enableAmbientAuraMotion && motionPolicy.enableAmbientBreathing) {
        MuseumWallLightingContract.computeClampedWallSwipeOffset(rawDeckParallaxDelta)
    } else {
        0f
    }
    val smoothWallSwipeOffset by animateFloatAsState(
        targetValue = targetWallSwipeOffset,
        animationSpec = wallSwipeParallaxSpring,
        label = "micro_cement_wall_swipe_offset",
    )
    val latestWallSwipeOffset by rememberUpdatedState(smoothWallSwipeOffset)
    val wallSwipeOffsetProvider = remember { { latestWallSwipeOffset } }

    val effectiveEnableGyroParallax = craftRenderBudget.enableGyroParallax && motionPolicy.enableGyroParallax
    val effectiveTiltXProvider = if (effectiveEnableGyroParallax) tiltXProvider else zeroFloatProvider
    val effectiveTiltYProvider = if (effectiveEnableGyroParallax) tiltYProvider else zeroFloatProvider
    val isWallThermalGuard = !effectiveEnableGyroParallax
    val wallMaterialSpec = remember(isWallThermalGuard) {
        MuseumWallLightingContract.computeMicroCementWallMaterialSpec(
            isThermalGuard = isWallThermalGuard,
        )
    }

    // 多画幅挂画光学焦心自适应：依据当前焦点照片自然画幅比例平滑对准 3600K 轨道射灯黄金照度焦心
    val focusedPhotoDimensions = rememberPhotoNaturalDimensions(focusedRecord?.photoPath)
    val focusedPhotoAspect = remember(focusedRecord?.id, focusedRecord?.stampText, focusedRecord?.sourceMediaUri, focusedPhotoDimensions) {
        if (focusedRecord == null) {
            GalleryEmptyStateContract.FRAME_ASPECT_RATIO
        } else {
            val fallback = MuseumFrameAspectContract.inferDefaultAspectRatio(
                stampText = focusedRecord.stampText,
                sourceMediaUri = focusedRecord.sourceMediaUri,
            )
            MuseumFrameAspectContract.resolveSafeAspectRatio(
                widthPx = focusedPhotoDimensions?.widthPx ?: 0,
                heightPx = focusedPhotoDimensions?.heightPx ?: 0,
                fallbackAspect = fallback,
            )
        }
    }
    val focusedSpotlightSpec = remember(focusedPhotoAspect) {
        MuseumArchitectureCraftContract.computeGalleryWallSpotlightFocus(
            photoAspectRatio = focusedPhotoAspect,
            slotOffset = 0f,
        )
    }
    val spotlightFocusSpring = remember {
        spring<Float>(dampingRatio = 0.88f, stiffness = 240f)
    }
    val animatedFocusCenterY by animateFloatAsState(
        targetValue = focusedSpotlightSpec.focusCenterYNormalized,
        animationSpec = spotlightFocusSpring,
        label = "micro_cement_focus_center_y",
    )
    val animatedFocusSpreadScale by animateFloatAsState(
        targetValue = focusedSpotlightSpec.focusConeSpreadScale,
        animationSpec = spotlightFocusSpring,
        label = "micro_cement_focus_spread_scale",
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                rootTopYInRoot = coords.positionInRoot().y
            }
            // 当代摄影美术馆深炭灰微水泥展墙（预烘焙静态纹理缓存 + 3600K 顶光掠射 + 绘制期延迟读取 OKLab 照片主色 <= 12% 连续漫反射）
            .museumMicroCementWallBackground(
                photoBounceTint = wallPhotoBounceTint,
                spotlightIntensity = if (memories.isEmpty()) 1.06f else 1.0f,
                isThermalGuard = isWallThermalGuard,
                focusCenterY = animatedFocusCenterY,
                focusSpreadScale = animatedFocusSpreadScale,
                materialSpec = wallMaterialSpec,
                gyroTiltXProvider = effectiveTiltXProvider,
                gyroTiltYProvider = effectiveTiltYProvider,
                swipeOffsetProvider = wallSwipeOffsetProvider,
                dimAmountProvider = dimAmountProvider,
                wallTintBlendProvider = wallTintBlendProvider,
                spotlightBreathGainProvider = developSpotlightBreathProvider,
            )
            // 三向手势物理方向仲裁（Initial 通道，带死区与夹角滞回，锁轴后同周期绝不串台）：
            // - 位移未超过 touchSlop 或尚处滞回灰区绝不消费事件，确保中央画框/铭牌/拉手 100% 灵敏点击；
            // - 水平主导（|dx| >= |dy| * 1.18f，且起手位于 3D 卡组舞台）锁定 HORIZONTAL_DECK 独占 3D 卡组切卡；
            // - 向下主导（dy > 0 且 |dy| > |dx| * 1.25f）锁定 PULL_DOWN_CAMERA 驱动顶部下拉相机；
            // - 向上主导（dy < 0 且 |dy| > |dx| * 1.25f）锁定 PULL_UP_DARKROOM 驱动底部暗房底片库。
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
                    var lockedAxis = GalleryGestureLock.UNDECIDED
                    val velocityTracker = VelocityTracker().apply {
                        addPosition(down.uptimeMillis, down.position)
                    }

                    while (true) {
                        val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                        val pressedCount = event.changes.count { it.pressed }
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null || !change.pressed || pressedCount >= 2) {
                            when (lockedAxis) {
                                GalleryGestureLock.HORIZONTAL_DECK -> {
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
                                        val cardWidthPx = (stageWidthPx * PhotoDeckPhysics.FRAME_WIDTH_FRACTION)
                                            .coerceAtLeast(1f)
                                        val decision = GalleryDeckMomentumContract.resolveDeckFlingTarget(
                                            startIndex = dragStartIndex,
                                            totalCount = count,
                                            dragOffsetPx = totalDx,
                                            velocityPxPerSec = vx,
                                            cardWidthPx = cardWidthPx,
                                        )
                                        latestAnimateToDeckDecision(decision)
                                    }
                                }
                                GalleryGestureLock.PULL_DOWN_DARKROOM -> {
                                    val vy = if (pressedCount >= 2) 0f else velocityTracker.calculateVelocity().y
                                    latestOnPullDownDragEnd(vy)
                                }
                                GalleryGestureLock.PULL_UP_CAMERA -> {
                                    val vy = if (pressedCount >= 2) 0f else velocityTracker.calculateVelocity().y
                                    latestOnPullUpDragEnd(vy)
                                }
                                GalleryGestureLock.UNDECIDED -> Unit
                            }
                            break
                        }

                        val delta = change.position - change.previousPosition
                        totalDx += delta.x
                        totalDy += delta.y
                        velocityTracker.addPosition(change.uptimeMillis, change.position)

                        if (lockedAxis == GalleryGestureLock.UNDECIDED) {
                            val resolved = GalleryGestureArbitrationContract.resolveLockedAxis(
                                dx = totalDx,
                                dy = totalDy,
                                touchSlopPx = touchSlop,
                                currentLock = lockedAxis,
                                allowHorizontal = startedInStage,
                            )
                            if (resolved != GalleryGestureLock.UNDECIDED) {
                                lockedAxis = resolved
                                if (lockedAxis == GalleryGestureLock.HORIZONTAL_DECK) {
                                    isHorizontalDragging = true
                                    activeSnapJob?.cancel()
                                    settlingTargetIndex = null
                                    if (latestMemoriesSize > 1 && latestDevelopingRecordId != null) {
                                        val interruptResolution = PixelNeedleDevelopChoreographyContract.resolveDevelopInterruption(
                                            isDeveloping = true,
                                            progress = latestDevelopProgressProvider(),
                                            trigger = DevelopInterruptionTrigger.HORIZONTAL_DECK_SWIPE,
                                        )
                                        if (interruptResolution.action == DevelopInterruptionAction.FAST_SETTLE_AND_CLEAR) {
                                            latestOnInterruptDevelop?.invoke()
                                        }
                                    }
                                    dragPos = scrollPosition.value
                                    dragStartIndex = dragPos.roundToInt()
                                        .coerceIn(0, (latestMemoriesSize - 1).coerceAtLeast(0))
                                }
                                change.consume()
                                // 锁轴瞬间平滑衔接当前增量，避免跳帧
                                if (lockedAxis == GalleryGestureLock.HORIZONTAL_DECK) {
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
                                } else if (lockedAxis == GalleryGestureLock.PULL_DOWN_DARKROOM) {
                                    latestOnPullDownDragDelta(delta.y)
                                } else if (lockedAxis == GalleryGestureLock.PULL_UP_CAMERA) {
                                    latestOnPullUpDragDelta(delta.y)
                                }
                            }
                        } else {
                            // 锁轴后同一次手势周期内严格独占该方向，绝不中途串台
                            change.consume()
                            if (lockedAxis == GalleryGestureLock.HORIZONTAL_DECK) {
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
                            } else if (lockedAxis == GalleryGestureLock.PULL_DOWN_DARKROOM) {
                                latestOnPullDownDragDelta(delta.y)
                            } else if (lockedAxis == GalleryGestureLock.PULL_UP_CAMERA) {
                                latestOnPullUpDragDelta(delta.y)
                            }
                        }
                    }
                }
            },
    ) {
        val viewportWidthDp = maxWidth.value
        val viewportHeightDp = maxHeight.value
        val layoutDirection = LocalLayoutDirection.current
        val statusBarTopDp = with(density) { WindowInsets.statusBars.getTop(this).toDp().value }
        val displayCutoutTopDp = with(density) { WindowInsets.displayCutout.getTop(this).toDp().value }
        val cutoutStartDp = with(density) { WindowInsets.displayCutout.getLeft(this, layoutDirection).toDp().value }
        val cutoutEndDp = with(density) { WindowInsets.displayCutout.getRight(this, layoutDirection).toDp().value }
        val navBarBottomDp = with(density) { WindowInsets.navigationBars.getBottom(this).toDp().value }
        val safeArea = EdgeToEdgeInsetsContract.computeSafeAreaInsetsDp(
            statusBarTopDp = statusBarTopDp,
            displayCutoutTopDp = displayCutoutTopDp,
            navigationBarBottomDp = navBarBottomDp,
            cutoutStartDp = cutoutStartDp,
            cutoutEndDp = cutoutEndDp,
        )
        val topSafeInsetDp = safeArea.topDp
        val bottomSafeInsetDp = safeArea.bottomDp
        val baseResponsiveLayout = remember(viewportWidthDp, viewportHeightDp, topSafeInsetDp, bottomSafeInsetDp) {
            MuseumResponsiveLayoutContract.computeLayoutMetrics(
                viewportWidthDp = viewportWidthDp,
                viewportHeightDp = viewportHeightDp,
                topSafeInsetDp = topSafeInsetDp,
                bottomSafeInsetDp = bottomSafeInsetDp,
                photoAspectRatio = GalleryEmptyStateContract.FRAME_ASPECT_RATIO,
            )
        }

        // 顶栏与底栏通过 OverlayChromeAvoidanceContract 独立应用纯 graphicsLayer 避让变换（严禁 fadeIn/fadeOut/Crossfade）：
        // - 顶栏严格受限于 statusBarsPadding 之下（绝不进入系统状态栏与时钟重叠），随相机上滑在 0.08..0.42 区间丝滑收隐；
        // - 底栏（非文字动态滑动窗微点与纯几何手势微横杠）在暗房抽屉下拉 > 0.08 或相机上滑时平滑隐退，杜绝暗房底缘双横杠叠影。
        val topChromeAvoidance = OverlayChromeAvoidanceContract.computeTopChromeAvoidance(
            cameraRevealProgress = cameraRevealProgress,
            requestedUpwardOffsetYPx = pullDownOffsetYPx,
            safeTopClearancePx = with(density) { 4.dp.toPx() },
        )
        val bottomChromeAvoidance = OverlayChromeAvoidanceContract.computeBottomChromeAvoidance(
            darkroomProgress = albumDrawerFraction,
            cameraRevealProgress = cameraRevealProgress,
            maxRetreatShiftPx = with(density) { 12.dp.toPx() },
        )

        // 首尔圣水洞明亮奶油画册空间：彻底去除旧版顶部轨道射灯条，保持顶缘纯粹通透呼吸感

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    top = safeArea.topDp.dp,
                    bottom = safeArea.bottomDp.dp,
                    start = safeArea.startDp.dp,
                    end = safeArea.endDp.dp,
                ),
        ) {
            // 1 & 2. 顶部纯几何暗房拉手 + 零文字隐形一键回溯热区（严格避让系统状态栏，随相机上滑丝滑收隐）
            val isActivelyDeveloping = developingRecordId != null &&
                !PhotoDissolveRebuildShader.isCompleteAndZeroed(developProgress)
            val canQuickReturn = GalleryNavigationRhythmContract.canQuickReturnToLatest(
                currentIndex = focusedDeckIndex,
                totalCount = memories.size,
                isDeveloping = isActivelyDeveloping,
                albumDrawerFraction = albumDrawerFraction,
                cameraRevealProgress = cameraRevealProgress,
            )
            var quickReturnAnnouncement by remember { mutableStateOf("") }
            LaunchedEffect(quickReturnAnnouncement) {
                if (quickReturnAnnouncement.isNotEmpty()) {
                    delay(1200L)
                    quickReturnAnnouncement = ""
                }
            }
            fun triggerQuickReturnToLatest() {
                if (!canQuickReturn) return
                tactile.haptic(HapticCue.TICK)
                quickReturnAnnouncement = GalleryNavigationRhythmContract.formatReturnToLatestAnnouncement(
                    totalCount = memories.size,
                )
                animateToSlot(0)
            }
            val gallerySubLabel = GalleryHeaderContract.formatHeaderSubLabel(
                activeIndex = focusedDeckIndex,
                record = focusedRecord,
                isEmpty = memories.isEmpty(),
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = topChromeAvoidance.alpha
                        translationY = topChromeAvoidance.translationYPx
                    },
            ) {
                // 顶栏隐形无障碍与一键回溯最新展品热区（视觉严格零文字、零装饰图标，完整保留 TalkBack 朗读）
                val headerAnchorSemantic = remember(gallerySubLabel, canQuickReturn) {
                    AppAccessibilityLabelSpec.galleryHeaderAnchorSemantics(
                        subLabel = gallerySubLabel,
                        canQuickReturn = canQuickReturn,
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 12.dp)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .then(
                            if (canQuickReturn) {
                                Modifier
                                    .semantics(mergeDescendants = true) {
                                        role = Role.Button
                                        contentDescription = headerAnchorSemantic.contentDescription
                                        headerAnchorSemantic.stateDescription?.let { stateDescription = it }
                                        onClick(label = headerAnchorSemantic.clickActionLabel ?: GalleryNavigationRhythmContract.QUICK_RETURN_ACTION_LABEL) {
                                            triggerQuickReturnToLatest()
                                            true
                                        }
                                    }
                                    .pointerInput(canQuickReturn, memories.size) {
                                        detectTapGestures { triggerQuickReturnToLatest() }
                                    }
                            } else {
                                Modifier.semantics(mergeDescendants = true) {
                                    contentDescription = headerAnchorSemantic.contentDescription
                                }
                            },
                        ),
                )

                MuseumTopPullHandle(
                    onClick = onTriggerPullUpAlbum,
                    isEmptyGallery = memories.isEmpty() && motionPolicy.enableAmbientBreathing,
                    timeSecondsProvider = timeSecondsProvider,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 4.dp),
                )

                if (quickReturnAnnouncement.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(0.dp)
                            .semantics {
                                liveRegion = LiveRegionMode.Polite
                                contentDescription = quickReturnAnnouncement
                            },
                    )
                }
            }

            // 3. 展厅中央 3D 立体叠放扇形照片卡组（暗房抽屉下拉时柔和微缩退让，Pico 相机上滑时平滑随动上抬）
            val stageYieldScale = ContactSheetDrawerPhysics.computeGalleryYieldScale(albumDrawerFraction)
            val stageYieldShiftUpDp = ContactSheetDrawerPhysics.computeGalleryYieldShiftUpDp(albumDrawerFraction)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(bottom = baseResponsiveLayout.stageBottomLiftDp.dp)
                    .graphicsLayer {
                        scaleX = stageYieldScale
                        scaleY = stageYieldScale
                        translationY = stageYieldShiftUpDp.dp.toPx() + pullDownOffsetYPxProvider()
                    }
                    .onGloballyPositioned { coords ->
                        stageWidthPx = coords.size.width.toFloat().coerceAtLeast(1f)
                        val b = coords.boundsInRoot()
                        stageTopYInRoot = b.top
                        stageBottomYInRoot = b.bottom
                    },
            ) {
                if (memories.isEmpty()) {
                    // 空展厅：当代摄影美术馆微水泥展墙极简空挂画位（零假图，顶部柔和轨道射灯照亮，0.5dp 精密金属边线 + 贴墙微影）
                    MuseumEmptyGalleryWallStage(
                        timeSecondsProvider = if (motionPolicy.enableAmbientBreathing) timeSecondsProvider else zeroFloatProvider,
                        tiltXProvider = effectiveTiltXProvider,
                        tiltYProvider = effectiveTiltYProvider,
                        overscrollX = singleOverscrollX.value,
                        onOpenCamera = onTriggerPullDownCamera,
                        onOpenDarkroom = onTriggerPullUpAlbum,
                        frameWidthDp = baseResponsiveLayout.frameWidthDp.dp,
                        enableDynamicLight = effectiveEnableGyroParallax,
                    )
                } else {
                    val centerSlot = scrollPosition.value.roundToInt().coerceIn(0, memories.lastIndex)
                    // 通过 GalleryScalabilityContract.computeDeckWindow 恒定锁定 (centerSlot - 2)..(centerSlot + 2) 可见槽位（最多 5 张）
                    val deckWindow = GalleryScalabilityContract.computeDeckWindow(
                        activeIndex = centerSlot,
                        totalCount = memories.size,
                    )
                    val visibleSlots = deckWindow.visibleIndices
                        .sortedByDescending { abs(it - scrollPosition.value) }

                    for (slotIndex in visibleSlots) {
                        val record = memories[slotIndex]
                        key(record.id) {
                            val delta = slotIndex - scrollPosition.value
                            val absDelta = abs(delta)

                            val styles = MuseumFrameStyle.entries
                            val defaultStyle = styles[slotIndex % styles.size]
                            val matTheme = ExhibitMatTheme.resolveForRecord(record, defaultStyle)
                            val slotNaturalDimensions = rememberPhotoNaturalDimensions(record.photoPath)
                            val slotFallbackAspect = remember(record.stampText, record.sourceMediaUri) {
                                MuseumFrameAspectContract.inferDefaultAspectRatio(
                                    stampText = record.stampText,
                                    sourceMediaUri = record.sourceMediaUri,
                                )
                            }
                            val slotPhotoAspect = remember(slotNaturalDimensions, slotFallbackAspect) {
                                MuseumFrameAspectContract.resolveSafeAspectRatio(
                                    widthPx = slotNaturalDimensions?.widthPx ?: 0,
                                    heightPx = slotNaturalDimensions?.heightPx ?: 0,
                                    fallbackAspect = slotFallbackAspect,
                                )
                            }
                            val slotLayout = remember(
                                viewportWidthDp,
                                viewportHeightDp,
                                topSafeInsetDp,
                                bottomSafeInsetDp,
                                slotPhotoAspect,
                            ) {
                                MuseumResponsiveLayoutContract.computeLayoutMetrics(
                                    viewportWidthDp = viewportWidthDp,
                                    viewportHeightDp = viewportHeightDp,
                                    topSafeInsetDp = topSafeInsetDp,
                                    bottomSafeInsetDp = bottomSafeInsetDp,
                                    photoAspectRatio = slotPhotoAspect,
                                )
                            }
                            val slotFittedGeometry = remember(
                                viewportWidthDp,
                                slotLayout,
                                slotNaturalDimensions,
                                slotFallbackAspect,
                            ) {
                                // 画框下方彻底零文字，仅预留 10.dp 呼吸间距与 12.dp 极克制非文字稀有度微光点，释放博物馆画框舒展构图空间
                                val belowFrameReserveDp = PhotoRarity.FRAME_BOTTOM_DOT_OFFSET_DP + 16f
                                val maxStageFrameWidthDp = (
                                    viewportWidthDp * when (slotLayout.sizeTier) {
                                        ViewportSizeTier.COMPACT -> 0.80f
                                        ViewportSizeTier.STANDARD -> 0.82f
                                        ViewportSizeTier.TALL -> 0.83f
                                    }
                                ).coerceAtLeast(156f)
                                val maxStageFrameHeightDp = (slotLayout.availableStageHeightDp - belowFrameReserveDp)
                                    .coerceAtLeast(132f)
                                MuseumFrameAspectContract.computeFittedFrameGeometry(
                                    maxWidthDp = maxStageFrameWidthDp,
                                    maxHeightDp = maxStageFrameHeightDp,
                                    naturalWidthPx = slotNaturalDimensions?.widthPx ?: 0,
                                    naturalHeightPx = slotNaturalDimensions?.heightPx ?: 0,
                                    fallbackAspect = slotFallbackAspect,
                                )
                            }
                            val animatedSlotFrameWidthDp by animateDpAsState(
                                targetValue = slotFittedGeometry.widthDp.dp,
                                animationSpec = spring(dampingRatio = 0.88f, stiffness = 420f),
                                label = "deck_slot_frame_width_dp",
                            )

                            val tx = PhotoDeckPhysics.computeTranslationXPx(
                                delta = delta,
                                stageWidthPx = stageWidthPx,
                                sidePeekOffsetRatio = slotLayout.sidePeekOffsetRatio,
                            )
                            val tyDp = PhotoDeckPhysics.computeTranslationYDp(delta)
                            val rotZ = PhotoDeckPhysics.computeRotationZDeg(delta)
                            val depthSpec = GalleryNavigationRhythmContract.computeDeckCardDepthSpec(delta)
                            val rotY = if (memories.size <= 1) {
                                ((singleOverscrollX.value / 22f) * 4.5f).coerceIn(
                                    -PhotoDeckPhysics.MAX_CARD_ROTATION_Y_DEG,
                                    PhotoDeckPhysics.MAX_CARD_ROTATION_Y_DEG,
                                )
                            } else {
                                PhotoDeckPhysics.computeRotationYDeg(delta)
                            }
                            val scale = depthSpec.scale
                            val dimAlpha = depthSpec.dimAlpha
                            val z = PhotoDeckPhysics.computeZIndex(delta)
                            val cardEdgeAlpha = depthSpec.edgeAlpha
                            val rarityDotAlpha = (1f - absDelta * 1.15f).coerceIn(0f, 1f)
                            val isDeveloping = record.id == developingRecordId && !PhotoDissolveRebuildShader.isCompleteAndZeroed(developProgress)
                            val isCenterSlot = slotIndex == centerSlot && absDelta < 0.28f
                            val slotOffsetInt = slotIndex - centerSlot
                            val shouldLoadJournal = MuseumFrameJournalPreviewContract.shouldLoadJournalDocumentForSlot(slotOffsetInt)
                            var slotJournalDocument by remember(record.id) {
                                mutableStateOf(PaperJournalStorage.peekCachedDocument(record.id))
                            }
                            LaunchedEffect(record.id, journalRevision, shouldLoadJournal) {
                                if (!shouldLoadJournal) return@LaunchedEffect
                                val cached = PaperJournalStorage.peekCachedDocument(record.id)
                                if (cached != null) {
                                    slotJournalDocument = cached
                                    return@LaunchedEffect
                                }
                                slotJournalDocument = PaperJournalStorage.loadDocumentCached(context, record.id)
                            }
                            val showJournalOverlay = MuseumFrameJournalPreviewContract.shouldRenderJournalOverlayInFrame(
                                document = slotJournalDocument,
                                slotOffset = slotOffsetInt,
                                isDeveloping = isDeveloping,
                            )
                            val cardSemanticSpec = remember(
                                slotIndex,
                                memories.size,
                                record.title,
                                record.rating?.resolvedRarity(),
                                record.stampText,
                                record.timestampMillis,
                                slotFittedGeometry.aspectClass,
                                showJournalOverlay,
                                isDeveloping,
                            ) {
                                val rarityLabel = record.rating?.resolvedRarity()?.displayName ?: "评定中"
                                val dateLabel = record.stampText.ifBlank {
                                    java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA)
                                        .format(java.util.Date(record.timestampMillis))
                                }
                                val baseDeckDesc = AccessibilitySemanticsContract.buildDeckCardDescription(
                                    index = slotIndex,
                                    totalCount = memories.size,
                                    title = record.title,
                                    rarityLabel = rarityLabel,
                                    dateLabel = dateLabel,
                                )
                                val aspectLabel = MuseumFrameAspectContract.formatAspectTalkBackLabel(slotFittedGeometry.aspectClass)
                                val unified = AppAccessibilityLabelSpec.galleryFocusedExhibitSemantics(
                                    index = slotIndex,
                                    totalCount = memories.size,
                                    title = record.title,
                                    dateLabel = dateLabel,
                                    aspectLabel = aspectLabel,
                                    hasJournalContent = showJournalOverlay,
                                    isDeveloping = isDeveloping,
                                )
                                val journalSuffix = if (showJournalOverlay) "，含手账笔迹" else ""
                                unified.copy(
                                    contentDescription = "$baseDeckDesc，$aspectLabel$journalSuffix",
                                )
                            }
                            val cardCustomActionSpecs = remember(slotIndex, memories.size, canQuickReturn) {
                                AppAccessibilityLabelSpec.galleryCustomActions(
                                    currentIndex = slotIndex,
                                    totalCount = memories.size,
                                    canQuickReturn = canQuickReturn,
                                )
                            }

                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .zIndex(z)
                                    .then(
                                        if (isCenterSlot) {
                                            Modifier.semantics(mergeDescendants = true) {
                                                contentDescription = cardSemanticSpec.contentDescription
                                                cardSemanticSpec.stateDescription?.let { stateDescription = it }
                                                role = Role.Button
                                                onClick(label = cardSemanticSpec.clickActionLabel ?: AccessibilitySemanticsContract.ACTION_OPEN_EXHIBIT_DETAIL) {
                                                    onSelectExhibit(record)
                                                    true
                                                }
                                                customActions = cardCustomActionSpecs.map { actionSpec ->
                                                    CustomAccessibilityAction(label = actionSpec.label) {
                                                        when (actionSpec.id) {
                                                            GalleryCustomActionId.PREVIOUS_EXHIBIT -> {
                                                                animateToSlot(slotIndex - 1)
                                                                true
                                                            }
                                                            GalleryCustomActionId.NEXT_EXHIBIT -> {
                                                                animateToSlot(slotIndex + 1)
                                                                true
                                                            }
                                                            GalleryCustomActionId.RETURN_TO_LATEST -> {
                                                                triggerQuickReturnToLatest()
                                                                true
                                                            }
                                                            GalleryCustomActionId.OPEN_JOURNAL -> {
                                                                onSelectExhibit(record)
                                                                true
                                                            }
                                                            GalleryCustomActionId.OPEN_CAMERA -> {
                                                                onTriggerPullDownCamera()
                                                                true
                                                            }
                                                            GalleryCustomActionId.OPEN_DARKROOM -> {
                                                                onTriggerPullUpAlbum()
                                                                true
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .graphicsLayer {
                                        cameraDistance = PhotoDeckPhysics.CAMERA_DISTANCE_FACTOR * density.density
                                        translationX = tx + if (memories.size <= 1) singleOverscrollX.value else 0f
                                        translationY = tyDp.dp.toPx()
                                        rotationY = rotY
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
                                    val slotAmbientArgb = PhotoAmbientColorExtractor.getCached(record.id)?.let { palette ->
                                        AmbientAuraInterpolationContract.fromPhotoAmbientPalette(palette).primaryArgb
                                    }
                                    val slotParallaxOffsetProvider = remember(slotIndex, memories.size) {
                                        {
                                            if (memories.size <= 1) {
                                                -(singleOverscrollX.value / 22f)
                                            } else {
                                                slotIndex - scrollPosition.value
                                            }
                                        }
                                    }
                                    MuseumArtworkFrame(
                                        record = record,
                                        frameStyle = matTheme.frameStyle,
                                        onEmptyFrameClick = onTriggerPullDownCamera,
                                        widthFraction = slotLayout.frameWidthFraction,
                                        explicitWidthDp = animatedSlotFrameWidthDp,
                                        fittedGeometry = slotFittedGeometry,
                                        matTintColor = matTheme.matTint,
                                        matWarmth = matTheme.matWarmth,
                                        developProgress = if (isDeveloping) developProgress else 1f,
                                        onArtworkClick = { clicked ->
                                            if (isCenterSlot) {
                                                onSelectExhibit(clicked)
                                            } else {
                                                animateToSlot(slotIndex)
                                            }
                                        },
                                        sharedTransitionScope = if (isCenterSlot) sharedTransitionScope else null,
                                        animatedVisibilityScope = if (isCenterSlot) animatedVisibilityScope else null,
                                        isSharedTransitionEntering = false,
                                        cardRotationYDeg = rotY,
                                        enableDynamicLight = effectiveEnableGyroParallax,
                                        photoAmbientArgb = slotAmbientArgb,
                                        deckSlotOffset = delta,
                                        tiltXProvider = if (isCenterSlot) effectiveTiltXProvider else zeroFloatProvider,
                                        tiltYProvider = if (isCenterSlot) effectiveTiltYProvider else zeroFloatProvider,
                                        developTimeSecondsProvider = if (isCenterSlot && motionPolicy.enableAmbientBreathing) timeSecondsProvider else zeroFloatProvider,
                                        isCenterSlot = isCenterSlot,
                                        journalDocument = slotJournalDocument,
                                        showJournalOverlay = showJournalOverlay,
                                        renderTier = craftRenderBudget.tier,
                                        deckSlotOffsetProvider = if (isCenterSlot) slotParallaxOffsetProvider else zeroFloatProvider,
                                        developProgressProvider = if (isDeveloping) developProgressProvider else oneFloatProvider,
                                    )
                                }

                                // 画框外底边正下方 10.dp 居中仅保留非文字 7 级稀有度极微小光点（零文字、零铭牌、零显影文字胶囊）
                                Spacer(modifier = Modifier.height(PhotoRarity.FRAME_BOTTOM_DOT_OFFSET_DP.dp))
                                PhotoRarityMicroDot(
                                    rating = record.rating,
                                    timeSecondsProvider = if (isCenterSlot) timeSecondsProvider else zeroFloatProvider,
                                    modifier = Modifier.graphicsLayer { alpha = rarityDotAlpha },
                                )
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
                                    .semantics {
                                        role = Role.Button
                                        contentDescription = AccessibilitySemanticsContract.ACTION_PREVIOUS_CARD
                                        onClick(label = AccessibilitySemanticsContract.ACTION_PREVIOUS_CARD) {
                                            animateToSlot(centerSlot - 1)
                                            true
                                        }
                                    }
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
                                    .semantics {
                                        role = Role.Button
                                        contentDescription = AccessibilitySemanticsContract.ACTION_NEXT_CARD
                                        onClick(label = AccessibilitySemanticsContract.ACTION_NEXT_CARD) {
                                            animateToSlot(centerSlot + 1)
                                            true
                                        }
                                    }
                                    .pointerInput(centerSlot, memories.size) {
                                        detectTapGestures { animateToSlot(centerSlot + 1) }
                                    },
                            )
                        }
                    }
                }
            }

            // 4. 底部非文字动态滑动窗呼吸微点（仅多张照片时显现）+ 纯几何相机手势微横杠（视觉严格零文字，完整保留 TalkBack 无障碍语义与第 53 轮暗房避让）
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = bottomChromeAvoidance.alpha
                        translationY = bottomChromeAvoidance.translationYPx + pullDownOffsetYPxProvider()
                    },
            ) {
                if (memories.size > 1) {
                    val activeDotIndex = scrollPosition.value.roundToInt().coerceIn(0, memories.lastIndex)
                    MuseumBrassDotPagination(
                        totalCount = memories.size,
                        currentIndex = activeDotIndex,
                        modifier = Modifier.padding(bottom = baseResponsiveLayout.paginationToRailGapDp.dp),
                    )
                }

                val bottomHandleSemantic = remember { AppAccessibilityLabelSpec.galleryBottomCameraHandleSemantics() }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(16.dp))
                        .semantics(mergeDescendants = true) {
                            role = Role.Button
                            contentDescription = GalleryEmptyStateContract.BOTTOM_GUIDE_A11Y_DESCRIPTION
                            bottomHandleSemantic.stateDescription?.let { stateDescription = it }
                            onClick(label = bottomHandleSemantic.clickActionLabel ?: AppAccessibilityLabelSpec.ACTION_OPEN_CAMERA) {
                                onTriggerPullDownCamera()
                                true
                            }
                        }
                        .pointerInput(Unit) {
                            detectTapGestures { onTriggerPullDownCamera() }
                        }
                        .padding(horizontal = 28.dp, vertical = 14.dp),
                ) {
                    DarkroomFilmRailHandleVisual(
                        modifier = Modifier.graphicsLayer {
                            translationY = if (memories.isEmpty() && motionPolicy.enableAmbientBreathing) {
                                GalleryEmptyStateContract.computeBottomGuideOffsetDp(timeSecondsProvider()).dp.toPx()
                            } else {
                                0f
                            }
                        },
                    )
                }
            }
        }

        // 5. 深黑磨砂博物馆级可撤销删除微胶囊（底部安全区与光轨把手上方，纯物理弹簧位移）
        MuseumUndoDeleteCapsuleHost(
            pendingDeletion = pendingDeletion,
            onUndo = onUndoPendingDeletion,
            pullDownOffsetYPx = pullDownOffsetYPx,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .zIndex(40f)
                .padding(
                    start = (safeArea.startDp + 20f).dp,
                    end = (safeArea.endDp + 20f).dp,
                    bottom = (safeArea.bottomDp + 54f).dp,
                ),
        )

        // 6. 深黑磨砂博物馆级低磁盘空间优雅拦截/预警微胶囊（与撤销胶囊互斥错位，零透明度渐变组件）
        MuseumStorageGuardCapsuleHost(
            message = if (pendingDeletion == null) storageGuardNotice else null,
            onDismiss = onDismissStorageGuardNotice,
            pullDownOffsetYPx = pullDownOffsetYPx,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .zIndex(42f)
                .padding(
                    start = (safeArea.startDp + 20f).dp,
                    end = (safeArea.endDp + 20f).dp,
                    bottom = (safeArea.bottomDp + 54f).dp,
                ),
        )
    }
}

/**
 * 美术馆顶部极边缘极简建筑射灯轨道与 3600K 出光口微光斑层（`drawWithCache` 零每帧分配）：
 * - 哑光阳极黑铝轨道细线居中收束于屏幕最顶边缘，避让系统状态栏时钟与左右眉标；
 * - 极克制 3600K 暖白出光口微芒与灯杯高光微核，在 `THERMAL_GUARD` 下自动静态化零动态偏移；
 * - 全程仅缓存不变画刷并在 `onDrawBehind` 内读取最新规格参数，零每帧对象分配、严格零文字。
 */
@Composable
private fun MuseumTopTrackLampApertureOverlay(
    spec: TrackLampApertureSpec,
    visibilityAlpha: Float,
    modifier: Modifier = Modifier,
) {
    val latestSpec by rememberUpdatedState(spec)
    val latestVisibilityAlpha by rememberUpdatedState(visibilityAlpha.coerceIn(0f, 1f))
    val railColor = remember { Color(MuseumArchitectureCraftContract.TRACK_RAIL_ANODIZED_ARGB) }
    val railSheenColor = remember { Color(MuseumArchitectureCraftContract.TRACK_RAIL_EDGE_SHEEN_ARGB) }
    val lampCoreColor = remember { Color(MuseumArchitectureCraftContract.TRACK_LAMP_3600K_CORE_ARGB) }
    val lampHaloColor = remember { Color(MuseumArchitectureCraftContract.TRACK_LAMP_3600K_HALO_ARGB) }

    Spacer(
        modifier = modifier
            .height(spec.overlayHeightDp.dp)
            .drawWithCache {
                val apertureRadiusPx = latestSpec.apertureRadiusDp.dp.toPx().coerceAtLeast(1f)
                val coreRadiusPx = latestSpec.coreRadiusDp.dp.toPx().coerceAtLeast(1f)
                val cachedHaloBrush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.00f to lampCoreColor,
                        0.28f to lampHaloColor.copy(alpha = 0.62f),
                        0.68f to lampHaloColor.copy(alpha = 0.14f),
                        1.00f to Color.Transparent,
                    ),
                    center = Offset.Zero,
                    radius = apertureRadiusPx,
                )
                val cachedCoreBrush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.00f to lampCoreColor,
                        0.55f to lampCoreColor.copy(alpha = 0.35f),
                        1.00f to Color.Transparent,
                    ),
                    center = Offset.Zero,
                    radius = coreRadiusPx,
                )
                val railStrokePx = latestSpec.railThicknessDp.dp.toPx()
                val sheenStrokePx = 0.55.dp.toPx()

                onDrawBehind {
                    val vis = latestVisibilityAlpha
                    if (vis <= 0.01f) return@onDrawBehind

                    val active = latestSpec
                    val railY = active.railTopYDp.dp.toPx()
                    val railStartX = active.railStartXDp.dp.toPx()
                    val railEndX = active.railEndXDp.dp.toPx()
                    val apertureCx = active.apertureCenterXDp.dp.toPx()
                    val apertureCy = active.apertureCenterYDp.dp.toPx()

                    // 1. 极克制哑光阳极黑铝轨道细线与下方极微金属折边微光
                    drawLine(
                        color = railColor.copy(alpha = active.railAlpha * vis),
                        start = Offset(railStartX, railY),
                        end = Offset(railEndX, railY),
                        strokeWidth = railStrokePx,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = railSheenColor.copy(alpha = active.railAlpha * 0.45f * vis),
                        start = Offset(railStartX + 10.dp.toPx(), railY + railStrokePx * 0.7f),
                        end = Offset(railEndX - 10.dp.toPx(), railY + railStrokePx * 0.7f),
                        strokeWidth = sheenStrokePx,
                        cap = StrokeCap.Round,
                    )

                    // 2. 3600K 射灯出光口微光斑（复用缓存 RadialGradient + 平移变换，零每帧分配）
                    val haloAlpha = (active.apertureAlpha * vis).coerceIn(0f, 0.20f)
                    withTransform({
                        translate(left = apertureCx, top = apertureCy)
                        scale(scaleX = 1.38f, scaleY = 0.72f, pivot = Offset.Zero)
                    }) {
                        drawCircle(
                            brush = cachedHaloBrush,
                            radius = apertureRadiusPx,
                            center = Offset.Zero,
                            alpha = haloAlpha,
                        )
                    }
                    withTransform({
                        translate(left = apertureCx, top = apertureCy)
                        scale(scaleX = 1.20f, scaleY = 0.56f, pivot = Offset.Zero)
                    }) {
                        drawCircle(
                            brush = cachedCoreBrush,
                            radius = coreRadiusPx,
                            center = Offset.Zero,
                            alpha = (haloAlpha * 1.45f).coerceIn(0f, 0.26f),
                        )
                    }
                }
            },
    )
}

/**
 * 深黑磨砂博物馆级低磁盘空间拦截与温和提醒微胶囊：
 * - 复用 `Animatable` 弹簧位移出入场，保持深黑磨砂玻璃质感与 WCAG AA/AAA 高对比度；
 * - 关闭按钮通过 `minimumInteractiveComponentSize()` 保证 `>= 48dp` 触控热区，支持中文 TalkBack 礼貌播报。
 */
@Composable
fun MuseumStorageGuardCapsuleHost(
    message: String?,
    onDismiss: (() -> Unit)?,
    modifier: Modifier = Modifier,
    pullDownOffsetYPx: Float = 0f,
) {
    val capsuleProgress = remember { Animatable(0f) }
    var displayedMessage by remember { mutableStateOf(message) }
    if (!message.isNullOrBlank()) {
        displayedMessage = message
    }

    LaunchedEffect(message) {
        if (!message.isNullOrBlank()) {
            capsuleProgress.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.78f,
                    stiffness = 430f,
                ),
            )
        } else {
            capsuleProgress.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = 0.88f,
                    stiffness = 380f,
                ),
            )
            if (capsuleProgress.value <= 0.005f) {
                displayedMessage = null
            }
        }
    }

    val activeMessage = displayedMessage?.takeIf { it.isNotBlank() } ?: return
    val progress = capsuleProgress.value
    if (progress <= 0.005f) return

    val capsuleShape = RoundedCornerShape(999.dp)
    val warmGoldColor = ContrastTypographyContract.BrassPlaqueText
    val canDismiss = !message.isNullOrBlank() && onDismiss != null

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .graphicsLayer {
                translationY = pullDownOffsetYPx + (1f - progress) * 28.dp.toPx()
                scaleX = 0.94f + 0.06f * progress
                scaleY = 0.94f + 0.06f * progress
                alpha = progress.coerceIn(0f, 1f)
            }
            .clip(capsuleShape)
            .drawBehind {
                val r = size.height * 0.5f
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF15171F).copy(alpha = 0.95f),
                            Color(0xFF0A0B10).copy(alpha = 0.96f),
                        ),
                    ),
                    cornerRadius = CornerRadius(r, r),
                )
                drawRoundRect(
                    color = Color(0xFF2D313E).copy(alpha = 0.90f),
                    cornerRadius = CornerRadius(r, r),
                    style = Stroke(width = 0.9.dp.toPx()),
                )
            }
            .semantics(mergeDescendants = false) {
                liveRegion = LiveRegionMode.Polite
                contentDescription = activeMessage
            }
            .padding(start = 18.dp, end = 6.dp),
    ) {
        Text(
            text = activeMessage,
            color = ContrastTypographyContract.GalleryTextPrimary,
            fontFamily = LifeFonts.ModernSans,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            letterSpacing = 0.3.sp,
            style = TextStyle(fontFeatureSettings = "tnum"),
            modifier = Modifier
                .weight(1f, fill = false)
                .padding(vertical = 12.dp),
        )

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(999.dp))
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    contentDescription = "知道了，关闭空间提示"
                    onClick(label = "知道了") {
                        if (canDismiss) {
                            onDismiss?.invoke()
                            true
                        } else {
                            false
                        }
                    }
                }
                .pointerInput(activeMessage, canDismiss) {
                    detectTapGestures {
                        if (canDismiss) {
                            onDismiss?.invoke()
                        }
                    }
                }
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Text(
                text = "知道了",
                color = warmGoldColor,
                fontFamily = LifeFonts.ModernSans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                letterSpacing = 0.4.sp,
            )
        }
    }
}

/**
 * 深黑磨砂博物馆级撤销删除微胶囊宿主：
 * - 使用 `Animatable` 物理弹簧位移出入场（零透明度淡入淡出组件），保持触控响应干脆利落；
 * - 倒计时进度由 [ExhibitUndoDeleteContract.computeRemainingFraction] 逐帧驱动底边 1.5dp 暖金收缩进度线；
 * - 「撤销」热区严格通过 `minimumInteractiveComponentSize()` 保证 `>= 48dp`，配色满足 WCAG AAA 对比度与中文 TalkBack 朗读。
 */
@Composable
private fun MuseumUndoDeleteCapsuleHost(
    pendingDeletion: PendingExhibitDeletion?,
    onUndo: (() -> Unit)?,
    pullDownOffsetYPx: Float,
    modifier: Modifier = Modifier,
) {
    val capsuleProgress = remember { Animatable(0f) }
    var displayedPending by remember { mutableStateOf(pendingDeletion) }
    if (pendingDeletion != null) {
        displayedPending = pendingDeletion
    }

    LaunchedEffect(pendingDeletion?.recordId) {
        if (pendingDeletion != null) {
            capsuleProgress.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.78f,
                    stiffness = 430f,
                ),
            )
        } else {
            capsuleProgress.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = 0.88f,
                    stiffness = 380f,
                ),
            )
            if (capsuleProgress.value <= 0.005f) {
                displayedPending = null
            }
        }
    }

    val activePending = displayedPending ?: return
    val progress = capsuleProgress.value
    if (progress <= 0.005f) return

    var remainingFraction by remember(activePending.recordId) {
        mutableFloatStateOf(
            ExhibitUndoDeleteContract.computeRemainingFraction(
                pending = activePending,
                nowMs = System.currentTimeMillis(),
            ),
        )
    }
    LaunchedEffect(activePending.recordId, pendingDeletion != null) {
        if (pendingDeletion == null) return@LaunchedEffect
        while (true) {
            withFrameNanos {
                remainingFraction = ExhibitUndoDeleteContract.computeRemainingFraction(
                    pending = activePending,
                    nowMs = System.currentTimeMillis(),
                )
            }
            if (remainingFraction <= 0f) break
        }
    }

    val capsuleShape = RoundedCornerShape(999.dp)
    val coralAccentColor = Color(0xFFFF7D6B)
    val canClickUndo = pendingDeletion != null && onUndo != null

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .graphicsLayer {
                translationY = pullDownOffsetYPx + (1f - progress) * 28.dp.toPx()
                scaleX = 0.94f + 0.06f * progress
                scaleY = 0.94f + 0.06f * progress
                alpha = progress.coerceIn(0f, 1f)
            }
            .clip(capsuleShape)
            .drawBehind {
                val r = size.height * 0.5f
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFFFFDF9).copy(alpha = 0.96f),
                            Color(0xFFF7F2E8).copy(alpha = 0.96f),
                        ),
                    ),
                    cornerRadius = CornerRadius(r, r),
                )
                drawRoundRect(
                    color = Color(0xFFE4DCCE).copy(alpha = 0.95f),
                    cornerRadius = CornerRadius(r, r),
                    style = Stroke(width = 0.9.dp.toPx()),
                )
            }
            .drawWithContent {
                drawContent()
                val clampedFraction = remainingFraction.coerceIn(0f, 1f)
                if (clampedFraction > 0.002f) {
                    val barHeightPx = 1.5.dp.toPx()
                    val horizontalInsetPx = 18.dp.toPx()
                    val trackWidth = (size.width - horizontalInsetPx * 2f).coerceAtLeast(0f)
                    val activeWidth = trackWidth * clampedFraction
                    val y = size.height - barHeightPx * 0.5f
                    drawLine(
                        color = coralAccentColor.copy(alpha = 0.18f),
                        start = Offset(horizontalInsetPx, y),
                        end = Offset(horizontalInsetPx + trackWidth, y),
                        strokeWidth = barHeightPx,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = coralAccentColor,
                        start = Offset(horizontalInsetPx, y),
                        end = Offset(horizontalInsetPx + activeWidth, y),
                        strokeWidth = barHeightPx,
                        cap = StrokeCap.Round,
                    )
                }
            }
            .padding(start = 18.dp, end = 6.dp),
    ) {
        Text(
            text = "已移出画廊",
            color = Color(0xFF1F1D1B),
            fontFamily = LifeFonts.ModernSans,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            letterSpacing = 0.35.sp,
            modifier = Modifier
                .semantics {
                    contentDescription = "已移出画廊，可在倒计时结束前点击撤销恢复"
                }
                .padding(vertical = 12.dp),
        )

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(999.dp))
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    contentDescription = "撤销移除，恢复这张照片到画廊原位"
                    onClick(label = "撤销") {
                        if (canClickUndo) {
                            onUndo?.invoke()
                            true
                        } else {
                            false
                        }
                    }
                }
                .pointerInput(activePending.recordId, canClickUndo) {
                    detectTapGestures {
                        if (canClickUndo) {
                            onUndo?.invoke()
                        }
                    }
                }
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Text(
                text = "撤销",
                color = coralAccentColor,
                fontFamily = LifeFonts.ModernSans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.5.sp,
                letterSpacing = 0.5.sp,
            )
        }
    }
}

/**
 * 底部动态滑动窗指示点微节奏条（仅多张照片时显现，由 [GalleryNavigationRhythmContract.computeDeckIndicatorWindow] 驱动）：
 * - 最多展示 7 颗呼吸微点，杜绝多图拥挤溢出；
 * - 活跃展品渲染为极克制暖象牙细胶囊（`14dp × 3dp`），相邻点为 `3.5dp` 微圆点；
 * - 窗口两端哨兵边缘点随剩余未展示数量平滑缩小至 `2.2dp` 并柔和降透至 `alpha 0.28f`；
 * - 纯弹簧微动效与 Canvas 绘制（零 `fadeIn`/`fadeOut`/`Crossfade`），并严格服从第 53 轮 `OverlayChromeAvoidanceContract`。
 */
@Composable
private fun MuseumBrassDotPagination(
    totalCount: Int,
    currentIndex: Int,
    modifier: Modifier = Modifier,
) {
    val indicatorWindow = remember(totalCount, currentIndex) {
        GalleryNavigationRhythmContract.computeDeckIndicatorWindow(
            totalCount = totalCount,
            currentIndex = currentIndex,
        )
    }
    if (indicatorWindow.isEmpty()) return

    // 韩系灵动糖果色几何胶囊指示点（软珊瑚 / 黄油黄 / 晴空蓝按页优雅流转）
    val activeCandyColor = remember(currentIndex) {
        when (currentIndex.mod(3)) {
            0 -> Color(0xFFFF7D6B) // 软珊瑚橘
            1 -> Color(0xFFFFC93C) // 黄油奶黄
            else -> Color(0xFF569BFF) // 晴空蓝
        }
    }
    val inactiveDotColor = remember { Color(0xFFD5CCBE) }
    val dotMotionSpring = remember { spring<Dp>(dampingRatio = 0.72f, stiffness = 460f) }
    val alphaMotionSpring = remember { spring<Float>(dampingRatio = 0.82f, stiffness = 420f) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        for (dot in indicatorWindow) {
            key(dot.itemIndex) {
                val animatedWidth by animateDpAsState(
                    targetValue = (if (dot.isActive) dot.widthDp + 3f else dot.widthDp + 1f).dp,
                    animationSpec = dotMotionSpring,
                    label = "gallery_rhythm_dot_w_${dot.itemIndex}",
                )
                val animatedHeight by animateDpAsState(
                    targetValue = (if (dot.isActive) dot.heightDp + 1.5f else dot.heightDp + 1f).dp,
                    animationSpec = dotMotionSpring,
                    label = "gallery_rhythm_dot_h_${dot.itemIndex}",
                )
                val animatedAlpha by animateFloatAsState(
                    targetValue = dot.alpha,
                    animationSpec = alphaMotionSpring,
                    label = "gallery_rhythm_dot_a_${dot.itemIndex}",
                )
                Canvas(
                    modifier = Modifier.size(
                        width = animatedWidth,
                        height = animatedHeight,
                    ),
                ) {
                    val a = animatedAlpha.coerceIn(0f, 1f)
                    if (dot.isActive) {
                        val r = size.height * 0.5f
                        // 糖果釉面微凸胶囊（底影 + 釉面渐变 + 顶部清漆亮线）
                        drawRoundRect(
                            color = Color(0xFF5A4E40).copy(alpha = 0.18f * a),
                            topLeft = Offset(0f, 1.0.dp.toPx()),
                            size = size,
                            cornerRadius = CornerRadius(r, r),
                        )
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    activeCandyColor.copy(alpha = a),
                                    activeCandyColor.copy(
                                        red = (activeCandyColor.red * 0.88f).coerceIn(0f, 1f),
                                        green = (activeCandyColor.green * 0.86f).coerceIn(0f, 1f),
                                        blue = (activeCandyColor.blue * 0.86f).coerceIn(0f, 1f),
                                        alpha = a,
                                    ),
                                ),
                            ),
                            cornerRadius = CornerRadius(r, r),
                        )
                        drawLine(
                            color = Color.White.copy(alpha = 0.62f * a),
                            start = Offset(r * 0.85f, size.height * 0.28f),
                            end = Offset((size.width - r * 0.85f).coerceAtLeast(r * 0.85f), size.height * 0.28f),
                            strokeWidth = 0.8.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    } else {
                        // 微凹实体陶瓷小圆坑（上暗下亮凹陷质感）
                        val radius = size.minDimension * 0.5f
                        drawCircle(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    Color(0xFFB7AC9D).copy(alpha = a),
                                    inactiveDotColor.copy(alpha = a),
                                    Color(0xFFFFFDF9).copy(alpha = 0.85f * a),
                                ),
                                start = Offset.Zero,
                                end = Offset(size.width, size.height),
                            ),
                            radius = radius,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 当代摄影美术馆空展墙「空挂画位」极简架构剪影：
 * - 严格零内置假照片；
 * - 挂载于深炭灰微水泥展墙与顶部 3600K 轨道射灯之下，由 `MuseumWallLightingContract.computeFrameWallShadowSpec` 驱动贴墙微影；
 * - 0.5.dp 暖香槟/冷银精密金属边线 + 哑光深炭内槽 + 四角建筑挂画定位角标，纯粹克制的当代摄影美术馆风格；
 * - 视觉彻底零文字，中央仅呈现极简微距十字准星几何图形；完整保留 TalkBack 朗读，轻触展框或上滑直接唤起相机。
 */
@Composable
private fun MuseumEmptyGalleryWallStage(
    timeSecondsProvider: () -> Float,
    tiltXProvider: () -> Float,
    tiltYProvider: () -> Float,
    overscrollX: Float,
    onOpenCamera: () -> Unit,
    onOpenDarkroom: () -> Unit = {},
    frameWidthDp: Dp? = null,
    enableDynamicLight: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val emptyStageSemantic = remember { AppAccessibilityLabelSpec.galleryEmptyStageSemantics() }
    val emptyCustomActions = remember {
        AppAccessibilityLabelSpec.galleryCustomActions(
            currentIndex = 0,
            totalCount = 0,
            canQuickReturn = false,
        )
    }
    val emptyWidthModifier = if (frameWidthDp != null) {
        Modifier.width(frameWidthDp)
    } else {
        Modifier.fillMaxWidth(PhotoDeckPhysics.FRAME_WIDTH_FRACTION)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .then(emptyWidthModifier)
            .aspectRatio(GalleryEmptyStateContract.FRAME_ASPECT_RATIO)
            .graphicsLayer {
                val clampedTiltX = if (enableDynamicLight) tiltXProvider().coerceIn(-1f, 1f) else 0f
                val clampedTiltY = if (enableDynamicLight) tiltYProvider().coerceIn(-1f, 1f) else 0f
                cameraDistance = 14f * density.density
                translationX = overscrollX
                rotationY = clampedTiltX * 2.0f
                rotationX = -clampedTiltY * 1.6f
            }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = emptyStageSemantic.contentDescription
                emptyStageSemantic.stateDescription?.let { stateDescription = it }
                onClick(label = emptyStageSemantic.clickActionLabel ?: AppAccessibilityLabelSpec.ACTION_OPEN_CAMERA) {
                    onOpenCamera()
                    true
                }
                customActions = emptyCustomActions.mapNotNull { actionSpec ->
                    when (actionSpec.id) {
                        GalleryCustomActionId.OPEN_CAMERA -> CustomAccessibilityAction(actionSpec.label) {
                            onOpenCamera()
                            true
                        }
                        GalleryCustomActionId.OPEN_DARKROOM -> CustomAccessibilityAction(actionSpec.label) {
                            onOpenDarkroom()
                            true
                        }
                        else -> null
                    }
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { onOpenCamera() }
            },
    ) {
        // 极简空挂画位 + 贴墙微影 + 0.5dp 精密金属边线 + 四角建筑挂画定位角标
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val breathPulse = GalleryEmptyStateContract.computeBreathingPulse(timeSecondsProvider())
            val clampedTiltX = if (enableDynamicLight) tiltXProvider().coerceIn(-1f, 1f) else 0f
            val clampedTiltY = if (enableDynamicLight) tiltYProvider().coerceIn(-1f, 1f) else 0f
            val emptyShadowSpec = MuseumWallLightingContract.computeFrameWallShadowSpec(
                gyroTiltX = clampedTiltX,
                gyroTiltY = clampedTiltY,
                cardRotationYDeg = 0f,
                enableDynamicLight = enableDynamicLight,
            )
            val cornerR = CornerRadius(22.dp.toPx(), 22.dp.toPx())
            val hairlinePx = 1.dp.toPx()

            // 1. 午后自然光双层空气悬浮柔影（近景接触 AO + 远景暖灰投影）
            val castShiftX = emptyShadowSpec.castOffsetXDp.dp.toPx() * 0.55f
            val castShiftY = emptyShadowSpec.castOffsetYDp.dp.toPx() * 0.65f + 7.dp.toPx()
            drawRoundRect(
                color = Color(0xFF8B7D6E).copy(alpha = 0.09f),
                topLeft = Offset(castShiftX - 6.dp.toPx(), castShiftY),
                size = Size(w + 12.dp.toPx(), h + 10.dp.toPx()),
                cornerRadius = CornerRadius(26.dp.toPx(), 26.dp.toPx()),
            )
            drawRoundRect(
                color = Color(0xFF6F6254).copy(alpha = 0.13f),
                topLeft = Offset(0.5.dp.toPx(), 4.dp.toPx()),
                size = Size(w, h),
                cornerRadius = cornerR,
            )

            // 1.5. 实体 3D 纸板侧边厚度（3.5dp 立体压层底边）
            val cardThicknessPx = 3.5.dp.toPx()
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFFE7DFD1), Color(0xFFD5CABA)),
                ),
                topLeft = Offset(0f, cardThicknessPx),
                size = Size(w, h),
                cornerRadius = cornerR,
            )

            // 2. 首尔圣水洞奶油拍立得空白厚卡（纯奶油棉纸底色 + 左上受光渐变）
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xFFFFFEFB),
                        Color(0xFFFCF7EE),
                        Color(0xFFF6EFE2),
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(w, h),
                ),
                cornerRadius = cornerR,
            )

            // 3. 方向性切边高光与底缘阴影
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xFFFFFFFF).copy(alpha = 0.96f),
                        Color(0xFFE7DFD2).copy(alpha = 0.55f),
                        Color(0xFFCBBFA9).copy(alpha = 0.62f),
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(w, h),
                ),
                cornerRadius = cornerR,
                style = Stroke(width = 1.25.dp.toPx()),
            )

            // 4. 拍立得大圆角内相框压凹槽（顶部/左右 14.dp，底部略宽 32.dp 经典拍立得留白）
            val sideInset = 14.dp.toPx()
            val bottomInset = 32.dp.toPx()
            val innerSize = Size(
                (w - sideInset * 2f).coerceAtLeast(1f),
                (h - sideInset - bottomInset).coerceAtLeast(1f),
            )
            val innerR = CornerRadius(14.dp.toPx(), 14.dp.toPx())
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xFFEDE6DA),
                        Color(0xFFF5EFE5),
                        Color(0xFFFAF6EE),
                    ),
                    start = Offset(sideInset, sideInset),
                    end = Offset(sideInset + innerSize.width, sideInset + innerSize.height),
                ),
                topLeft = Offset(sideInset, sideInset),
                size = innerSize,
                cornerRadius = innerR,
            )
            // 压凹内槽上左投影 + 下右受光亮边
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF7B6D5D).copy(alpha = 0.24f + 0.06f * breathPulse),
                        Color(0xFFB3A694).copy(alpha = 0.14f),
                        Color(0xFFFFFFFF).copy(alpha = 0.85f),
                    ),
                    start = Offset(sideInset, sideInset),
                    end = Offset(sideInset + innerSize.width, sideInset + innerSize.height),
                ),
                topLeft = Offset(sideInset, sideInset),
                size = innerSize,
                cornerRadius = innerR,
                style = Stroke(width = 1.3.dp.toPx()),
            )

            // 5. 顶部手撕锯齿半透明黄油黄和纸胶带（带接触阴影与折痕微光，纯几何零文字）
            val tapeW = 48.dp.toPx()
            val tapeH = 14.dp.toPx()
            val tapeLeft = (w - tapeW) * 0.5f
            val tapeTop = -tapeH * 0.36f
            val toothW = 2.4.dp.toPx()
            val tapePath = androidx.compose.ui.graphics.Path().apply {
                moveTo(tapeLeft, tapeTop)
                lineTo(tapeLeft + tapeW, tapeTop)
                val teethCount = 4
                val stepY = tapeH / teethCount
                for (i in 0 until teethCount) {
                    val yMid = tapeTop + (i + 0.5f) * stepY
                    val yEnd = tapeTop + (i + 1f) * stepY
                    lineTo(tapeLeft + tapeW - toothW, yMid)
                    lineTo(tapeLeft + tapeW, yEnd)
                }
                lineTo(tapeLeft, tapeTop + tapeH)
                for (i in teethCount - 1 downTo 0) {
                    val yMid = tapeTop + (i + 0.5f) * stepY
                    val yStart = tapeTop + i * stepY
                    lineTo(tapeLeft + toothW, yMid)
                    lineTo(tapeLeft, yStart)
                }
                close()
            }
            // 胶带接触阴影
            val shadowPath = androidx.compose.ui.graphics.Path().apply {
                addPath(tapePath, Offset(0.5.dp.toPx(), 1.8.dp.toPx()))
            }
            drawPath(
                path = shadowPath,
                color = Color(0xFF7D6A4E).copy(alpha = 0.16f),
            )
            // 半透明和纸本体
            drawPath(
                path = tapePath,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xC8FFE78A),
                        Color(0xBAFFDF6B),
                        Color(0xC2FFE57F),
                    ),
                    start = Offset(tapeLeft, tapeTop),
                    end = Offset(tapeLeft + tapeW, tapeTop + tapeH),
                ),
            )
            // 纸张细微斜折痕反光
            drawLine(
                color = Color(0xFFFFFFFF).copy(alpha = 0.42f),
                start = Offset(tapeLeft + tapeW * 0.28f, tapeTop + 1.dp.toPx()),
                end = Offset(tapeLeft + tapeW * 0.42f, tapeTop + tapeH - 1.dp.toPx()),
                strokeWidth = 0.85.dp.toPx(),
            )
            drawLine(
                color = Color(0xFFB59B4E).copy(alpha = 0.18f),
                start = Offset(tapeLeft + tapeW * 0.64f, tapeTop + 1.dp.toPx()),
                end = Offset(tapeLeft + tapeW * 0.56f, tapeTop + tapeH - 1.dp.toPx()),
                strokeWidth = 0.75.dp.toPx(),
            )
        }

        // 中央极简微距十字准星几何图形（彻底零字符，纯粹建筑与光学克制美学）
        Canvas(modifier = Modifier.size(30.dp)) {
            val breathPulse = GalleryEmptyStateContract.computeBreathingPulse(timeSecondsProvider())
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val ringR = size.minDimension * 0.36f
            val strokePx = 0.75.dp.toPx()
            val accentColor = Color(0xFFFF7E6B).copy(alpha = 0.68f + 0.22f * breathPulse)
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
                color = Color(0xFF1F1D1B).copy(alpha = 0.56f + 0.28f * breathPulse),
                radius = 1.4.dp.toPx(),
                center = Offset(cx, cy),
            )
        }
    }
}

/**
 * 展厅顶部居中纯几何暗房下拉微横杠（视觉严格零文字，完整保留 TalkBack 无障碍朗读与点击/下拉触发）。
 */
@Composable
private fun MuseumTopPullHandle(
    onClick: () -> Unit,
    isEmptyGallery: Boolean = false,
    timeSecondsProvider: () -> Float = { 0f },
    modifier: Modifier = Modifier,
) {
    val topHandleSemantic = remember { AppAccessibilityLabelSpec.galleryTopDarkroomHandleSemantics() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(16.dp))
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = topHandleSemantic.contentDescription
                topHandleSemantic.stateDescription?.let { stateDescription = it }
                onClick(label = topHandleSemantic.clickActionLabel ?: AppAccessibilityLabelSpec.ACTION_OPEN_DARKROOM) {
                    onClick()
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { onClick() }
            }
            .padding(horizontal = 24.dp, vertical = 10.dp),
    ) {
        // 实体展台顶部嵌入式精工拉丝金属下拉扣槽（零文字、零装饰图标，呼吸偏移仅在绘制阶段读取）
        Canvas(
            modifier = Modifier
                .size(width = 42.dp, height = 6.dp)
                .graphicsLayer {
                    translationY = if (isEmptyGallery) {
                        GalleryEmptyStateContract.computeTopGuideOffsetDp(timeSecondsProvider()).dp.toPx()
                    } else {
                        0f
                    }
                },
        ) {
            val breathPulse = if (isEmptyGallery) {
                GalleryEmptyStateContract.computeBreathingPulse(timeSecondsProvider())
            } else {
                0.5f
            }
            val outerR = size.height * 0.5f
            // 1. 展台表面压凹槽底影 + 下缘亮边
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF9F9485).copy(alpha = 0.34f),
                        Color(0xFFE4DDD1).copy(alpha = 0.45f),
                    ),
                ),
                cornerRadius = CornerRadius(outerR, outerR),
            )
            drawRoundRect(
                color = Color(0xFFFFFFFF).copy(alpha = 0.72f),
                topLeft = Offset(0.5.dp.toPx(), 1.dp.toPx()),
                size = Size(size.width - 1.dp.toPx(), size.height - 1.dp.toPx()),
                cornerRadius = CornerRadius(outerR, outerR),
                style = Stroke(width = 0.65.dp.toPx()),
            )
            // 2. 内嵌拉丝金属微柱（顶部高光 + 底部微阴影）
            val insetX = 2.dp.toPx()
            val insetY = 1.1.dp.toPx()
            val barW = (size.width - insetX * 2f).coerceAtLeast(1f)
            val barH = (size.height - insetY * 2f).coerceAtLeast(1f)
            val barR = barH * 0.5f
            val alphaBoost = if (isEmptyGallery) 0.84f + 0.14f * breathPulse else 0.94f
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFFF3EFE8).copy(alpha = alphaBoost),
                        Color(0xFFC8BFAF).copy(alpha = alphaBoost),
                        Color(0xFFA99F90).copy(alpha = alphaBoost),
                    ),
                ),
                topLeft = Offset(insetX, insetY),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(barR, barR),
            )
            drawLine(
                color = Color(0xFFFFFFFF).copy(alpha = 0.78f * alphaBoost),
                start = Offset(insetX + barR, insetY + 0.6.dp.toPx()),
                end = Offset(insetX + barW - barR, insetY + 0.6.dp.toPx()),
                strokeWidth = 0.6.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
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
    const val SUBTITLE_TEXT: String = "轻点展框或上滑开启相机"
    const val TOP_GUIDE_TEXT: String = "下拉打开暗房底片库"
    const val BOTTOM_GUIDE_A11Y_DESCRIPTION: String = "开启相机，上滑或点击拍照"
    const val STAGE_CODE_LABEL: String = "CONTEMPORARY GALLERY · 00"

    /** 返回画廊空态全部展示文案列表，用于自动化红线扫描。 */
    fun allEmptyStateTexts(): List<String> = listOf(
        GalleryHeaderContract.EMPTY_GALLERY_SUB_LABEL,
        HEADLINE_TEXT,
        SUBTITLE_TEXT,
        TOP_GUIDE_TEXT,
        BOTTOM_GUIDE_A11Y_DESCRIPTION,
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
