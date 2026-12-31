package com.lifecamera.app.ui.museum

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import coil.imageLoader
import coil.request.Disposable
import coil.request.ImageRequest
import coil.size.Precision
import com.lifecamera.app.LifeCameraApplication
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.GalleryScalabilityContract
import com.lifecamera.app.data.ImageCacheBudgetContract
import com.lifecamera.app.data.LocalAlbumRepository
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.PaperJournalStorage
import com.lifecamera.app.data.PendingExhibitDeletion
import com.lifecamera.app.data.PhotoStorage
import com.lifecamera.app.data.VoiceMemoStorage
import com.lifecamera.app.shaders.PhotoDissolveRebuildShader
import com.lifecamera.app.ui.accessibility.ReducedMotionAdaptationSpec
import com.lifecamera.app.ui.accessibility.ReducedMotionPolicy
import com.lifecamera.app.ui.album.ContactSheetDrawerPhysics
import com.lifecamera.app.ui.perf.CraftRenderBudget
import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.perf.ThermalAndBatteryCraftContract
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 全新洁净架构首页空间（100% 离线 3D PBR 分层资产 + 零 Canvas 拟物 + 首页零可见文字）：
 * - 背景：自然光洞石摄影棚桌面（`PbrStudioDeskBackground`）；
 * - 中央舞台：单卡 3D 立体叠放相卡组（`PhotoDeckPhysics` 物理弹簧动量）↔ 4×4 实体活页插袋相册
 *   （`HomePhysicalAlbumGrid` 绕左侧镀铬活页环 3D 翻页），两者采用纯物理弹簧缩放与位移无缝切换；
 * - 顶部居中极简几何拉手：轻触或下拉 1:1 唤起「选片台」背光灯箱抽屉；
 * - 顶部右上 3D PBR 圆形实体按键：纯几何图标切换单卡 / 4×4 实体相册；
 * - 底部安全区极简几何光轨：轻触或上滑 1:1 唤起 Pico / Pro 相机。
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
    val journalRevision by PaperJournalStorage.journalRevision.collectAsState()

    val safeIndex = if (memories.isEmpty()) 0 else currentIndex.coerceIn(0, memories.lastIndex)
    val isDevelopRunning = developingRecordId != null && !PhotoDissolveRebuildShader.isCompleteAndZeroed(developProgress)
    val timeSecondsState = remember { mutableFloatStateOf(0f) }
    val timeSecondsProvider = remember { { timeSecondsState.floatValue } }

    // 仅在显影进行中驱动帧时钟，静止态零空转唤醒
    LaunchedEffect(isDevelopRunning, motionPolicy.useInstantPixelDevelop) {
        if (!isDevelopRunning || motionPolicy.useInstantPixelDevelop) return@LaunchedEffect
        var lastNanos = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNanos = now
                timeSecondsState.floatValue += dt
            }
        }
    }

    // 邻近 ±4 展品静默预取（500+ 藏品恒定内存预算）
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
            // 同步预热前 6 张展品的 4×4 活页相册 280px 缩略图进 Coil 内存缓存，彻底消除切换 4×4 时第 6 格白框闪现
            val albumWarmCount = memories.size.coerceAtMost(6)
            for (i in 0 until albumWarmCount) {
                val rec = memories.getOrNull(i) ?: continue
                val thumbReq = ImageRequest.Builder(context)
                    .data(File(rec.photoPath))
                    .size(280)
                    .precision(Precision.INEXACT)
                    .crossfade(false)
                    .build()
                disposables.add(imageLoader.enqueue(thumbReq))
            }
            awaitCancellation()
        } finally {
            disposables.forEach { it.dispose() }
        }
    }

    // 首页空闲帧静默预热系统相册前 24 张 256px 缩略图进 Coil 内存缓存，根治选片台拉出空框 pop-in
    LaunchedEffect(Unit) {
        delay(450L)
        val hasMediaPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
        if (!hasMediaPermission) return@LaunchedEffect
        val recentPhotos = LocalAlbumRepository.loadPhotosPage(context, offset = 0, limit = 24)
        val loader = context.imageLoader
        for (photo in recentPhotos) {
            val req = ImageRequest.Builder(context)
                .data(photo.contentUri)
                .size(256)
                .precision(Precision.INEXACT)
                .crossfade(false)
                .build()
            loader.enqueue(req)
        }
    }

    var viewMode by remember { mutableStateOf(HomeGalleryViewMode.SINGLE_CARD) }
    val albumPageCount = remember(memories.size) {
        HomeAlbumGridContract.computePageCount(memories.size)
    }
    val albumPagerState = rememberPagerState(
        initialPage = HomeAlbumGridContract.computePageIndexForPhoto(safeIndex, memories.size),
        pageCount = { albumPageCount.coerceAtLeast(1) },
    )
    val latestViewMode by rememberUpdatedState(viewMode)

    val scrollPosition = remember { Animatable(safeIndex.toFloat()) }
    var activeSnapJob by remember { mutableStateOf<Job?>(null) }
    var stageWidthPx by remember { mutableFloatStateOf(1080f) }
    var rawDragTiltDeg by remember { mutableFloatStateOf(0f) }
    val smoothDragTiltDeg by animateFloatAsState(
        targetValue = rawDragTiltDeg,
        animationSpec = spring(
            dampingRatio = 0.76f,
            stiffness = 320f,
        ),
        label = "homeCardDragMicroTilt",
    )

    val latestMemoriesSize by rememberUpdatedState(memories.size)
    val latestOnCurrentIndexChange by rememberUpdatedState(onCurrentIndexChange)
    val latestOnPullDownDragDelta by rememberUpdatedState(onPullDownDragDelta)
    val latestOnPullDownDragEnd by rememberUpdatedState(onPullDownDragEnd)
    val latestOnPullUpDragDelta by rememberUpdatedState(onPullUpDragDelta)
    val latestOnPullUpDragEnd by rememberUpdatedState(onPullUpDragEnd)
    val latestOnInterruptDevelop by rememberUpdatedState(onInterruptDevelop)

    LaunchedEffect(safeIndex, memories.size) {
        if (memories.isEmpty()) {
            scrollPosition.snapTo(0f)
        } else if (abs(scrollPosition.value - safeIndex.toFloat()) > 0.01f && activeSnapJob?.isActive != true) {
            scrollPosition.animateTo(
                targetValue = safeIndex.toFloat(),
                animationSpec = PhotoDeckPhysics.SnapSpring,
            )
        }
    }

    val viewModeProgress by animateFloatAsState(
        targetValue = if (viewMode == HomeGalleryViewMode.ALBUM_GRID_4X4) 1f else 0f,
        animationSpec = spring(
            dampingRatio = 0.86f,
            stiffness = 340f,
        ),
        label = "homeViewModeSpring",
    )
    var nonTargetSlotsVisible by remember { mutableStateOf(false) }
    LaunchedEffect(viewMode) {
        if (viewMode == HomeGalleryViewMode.ALBUM_GRID_4X4) {
            // 4×4 非目标槽位延迟 60ms 后微展开显现，避免在 Hero 飞行中段发生视觉重叠
            delay(60L)
            nonTargetSlotsVisible = true
        } else {
            nonTargetSlotsVisible = false
        }
    }
    val nonTargetSlotReveal by animateFloatAsState(
        targetValue = if (nonTargetSlotsVisible) 1f else 0f,
        animationSpec = spring(
            dampingRatio = 0.86f,
            stiffness = 340f,
        ),
        label = "homeAlbumNonTargetReveal",
    )

    val statusBarTopDp = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
    val navBarBottomDp = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }

    val drawerYieldScale = ContactSheetDrawerPhysics.computeGalleryYieldScale(albumDrawerFraction)
    val drawerShiftUpPx = with(density) {
        ContactSheetDrawerPhysics.computeGalleryYieldShiftUpDp(albumDrawerFraction).dp.toPx()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                if (coords.size.width > 0) stageWidthPx = coords.size.width.toFloat()
            }
            .pointerInput(Unit) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Main)
                    var gestureAxis = 0 // 0 = undecided, 1 = horizontal deck, 2 = vertical pull-down (lightbox), 3 = vertical pull-up (camera)
                    var totalDx = 0f
                    var totalDy = 0f
                    var lastHapticSlot = scrollPosition.value.roundToInt()
                    val velocityTracker = VelocityTracker()
                    velocityTracker.addPosition(down.uptimeMillis, down.position)

                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            val vel = velocityTracker.calculateVelocity()
                            when (gestureAxis) {
                                1 -> {
                                    rawDragTiltDeg = 0f
                                    val dragStepPx = (stageWidthPx * 0.72f).coerceAtLeast(240f)
                                    val target = PhotoDeckPhysics.resolveTargetIndex(
                                        currentPos = scrollPosition.value,
                                        velocityPxPerSec = vel.x,
                                        itemCount = latestMemoriesSize,
                                    )
                                    latestOnCurrentIndexChange(target)
                                    activeSnapJob?.cancel()
                                    activeSnapJob = scope.launch {
                                        scrollPosition.animateTo(
                                            targetValue = target.toFloat(),
                                            initialVelocity = (-vel.x / dragStepPx).coerceIn(-4f, 4f),
                                            animationSpec = PhotoDeckPhysics.SnapSpring,
                                        )
                                    }
                                }
                                2 -> latestOnPullDownDragEnd(vel.y)
                                3 -> latestOnPullUpDragEnd(vel.y)
                            }
                            break
                        }

                        val dx = change.position.x - change.previousPosition.x
                        val dy = change.position.y - change.previousPosition.y
                        totalDx += dx
                        totalDy += dy
                        velocityTracker.addPosition(change.uptimeMillis, change.position)

                        if (gestureAxis == 0) {
                            if (abs(totalDx) > touchSlop && abs(totalDx) > abs(totalDy) * 1.15f) {
                                if (latestViewMode == HomeGalleryViewMode.SINGLE_CARD && latestMemoriesSize > 1) {
                                    gestureAxis = 1
                                    activeSnapJob?.cancel()
                                    latestOnInterruptDevelop?.invoke()
                                }
                            } else if (abs(totalDy) > touchSlop && abs(totalDy) > abs(totalDx) * 1.15f) {
                                gestureAxis = if (totalDy > 0f) 2 else 3
                            }
                        }

                        when (gestureAxis) {
                            1 -> {
                                change.consume()
                                val dragStepPx = (stageWidthPx * 0.72f).coerceAtLeast(240f)
                                val maxIdx = (latestMemoriesSize - 1).coerceAtLeast(0).toFloat()
                                val rawNext = scrollPosition.value - dx / dragStepPx
                                val next = when {
                                    rawNext < 0f -> rawNext * 0.28f
                                    rawNext > maxIdx -> maxIdx + (rawNext - maxIdx) * 0.28f
                                    else -> rawNext
                                }
                                // 首页单张卡跟手横向滑动微倾角（严格钳位 ±2.5°）
                                rawDragTiltDeg = (totalDx / (stageWidthPx * 0.36f)).coerceIn(-1f, 1f) * 2.5f
                                scope.launch { scrollPosition.snapTo(next) }
                                val crossedSlot = next.roundToInt().coerceIn(0, maxIdx.toInt())
                                if (crossedSlot != lastHapticSlot) {
                                    lastHapticSlot = crossedSlot
                                    tactile.haptic(HapticCue.TICK)
                                }
                            }
                            2 -> {
                                change.consume()
                                latestOnPullDownDragDelta(dy)
                            }
                            3 -> {
                                change.consume()
                                latestOnPullUpDragDelta(dy)
                            }
                        }
                    }
                }
            },
    ) {
        // 1. 全屏自然光洞石摄影棚桌面背景（离线 3D PBR 烘焙资产）
        PbrStudioDeskBackground(alpha = 1f)

        // 2. 顶部极简控制区（100% 零文字）：居中选片台拉手 + 右上单卡/4×4相册切换 PBR 实体圆钮
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = statusBarTopDp + 10.dp, start = 18.dp, end = 18.dp)
                .zIndex(20f),
        ) {
            // 顶部居中实体内陷凹槽微拨片（零文字，带极浅上沿内影与下沿高光，呈现可下拉的物理触感）
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(width = 76.dp, height = 36.dp)
                    .semantics {
                        contentDescription = "打开选片台"
                        role = Role.Button
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.65f)
                            onTriggerPullUpAlbum()
                        },
                    ),
            ) {
                Box(
                    modifier = Modifier
                        .width(44.dp)
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color(0xFF4F473E).copy(alpha = 0.34f),
                                0.45f to Color(0xFFD6CEC2).copy(alpha = 0.85f),
                                1.0f to Color(0xFFFFFEFB).copy(alpha = 0.78f),
                            ),
                        )
                        .border(0.6.dp, Color(0xFF8A7E70).copy(alpha = 0.24f), CircleShape),
                )
            }

            // 右上角 3D PBR 实体圆形切换键（单卡 ↔ 4×4 实体活页相册）
            HomeViewModeMachinedToggle(
                viewMode = viewMode,
                onToggle = {
                    val nextMode = HomeAlbumGridContract.toggleViewMode(viewMode)
                    viewMode = nextMode
                    tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.78f)
                    if (nextMode == HomeGalleryViewMode.ALBUM_GRID_4X4 && memories.isNotEmpty()) {
                        val targetPage = HomeAlbumGridContract.computePageIndexForPhoto(safeIndex, memories.size)
                        scope.launch { albumPagerState.scrollToPage(targetPage) }
                    }
                },
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }

        // 3. 中央实体展品舞台（单卡 3D 扇形堆叠 ↔ 4×4 实体活页相册，坐标 bounds 物理弹簧 Hero Morph + Android 13+ 景深模糊）
        val drawerBlurDp = (albumDrawerFraction / ContactSheetDrawerPhysics.HALF_SHEET_FRACTION).coerceIn(0f, 1f) * 20f
        BoxWithConstraints(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    top = statusBarTopDp + 58.dp,
                    bottom = navBarBottomDp + 52.dp,
                )
                .graphicsLayer {
                    val yieldScale = drawerYieldScale * (1f - cameraRevealProgress * 0.04f)
                    scaleX = yieldScale
                    scaleY = yieldScale
                    translationY = -drawerShiftUpPx + pullDownOffsetYPxProvider() * 0.22f
                    clip = false
                    if (drawerBlurDp > 0.5f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val blurPx = drawerBlurDp.dp.toPx()
                        renderEffect = AndroidRenderEffect
                            .createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
                            .asComposeRenderEffect()
                    } else {
                        renderEffect = null
                    }
                },
        ) {
            val stageW = maxWidth
            val stageH = maxHeight

            // 精确计算 4×4 活页册目标槽位的物理坐标，驱动单卡 ↔ 4×4 真实共享坐标 Hero Morph
            val availAlbumW = (stageW - 14.dp).coerceAtLeast(1.dp)
            val availAlbumH = (stageH - 16.dp).coerceAtLeast(1.dp)
            val coverAspect = 900f / 1400f
            val bookW = if (availAlbumW / coverAspect <= availAlbumH) availAlbumW else availAlbumH * coverAspect
            val bookH = bookW / coverAspect
            val pageRect = PbrAssetLayoutSpec.ALBUM_PAGE_IN_COVER
            val gridRect = PbrAssetLayoutSpec.ALBUM_GRID_RECT
            val pageW = bookW * pageRect.widthFraction
            val pageH = bookH * pageRect.heightFraction
            val gridLeftInStage = (stageW - bookW) * 0.5f + bookW * pageRect.left + pageW * gridRect.left
            val gridTopInStage = (stageH - bookH) * 0.5f + bookH * pageRect.top + pageH * gridRect.top
            val gridW = pageW * gridRect.widthFraction
            val gridH = pageH * gridRect.heightFraction
            val gapX = pageW * PbrAssetLayoutSpec.ALBUM_GRID_GAP_X
            val gapY = pageH * PbrAssetLayoutSpec.ALBUM_GRID_GAP_Y
            val tileW = ((gridW - gapX * 3f) / 4f).coerceAtLeast(16.dp)
            val tileH = ((gridH - gapY * 3f) / 4f).coerceAtLeast(16.dp)

            // 首页单张主拍立得视觉光学重心微向上提约 1.5%（约 48.5% 高度）
            val opticalLiftYPx = -with(density) { (stageH * 0.015f).toPx() }

            val slotInPage = safeIndex % HomeAlbumGridContract.PHOTOS_PER_PAGE
            val targetCol = slotInPage % HomeAlbumGridContract.COLUMNS
            val targetRow = slotInPage / HomeAlbumGridContract.COLUMNS
            val tileCenterX = gridLeftInStage + (tileW + gapX) * targetCol + tileW * 0.5f
            val tileCenterY = gridTopInStage + (tileH + gapY) * targetRow + tileH * 0.5f
            val heroDeltaXPx = with(density) { (tileCenterX - stageW * 0.5f).toPx() }
            val heroDeltaYPx = with(density) { (tileCenterY - stageH * 0.5f).toPx() }

            val clampedProgress = viewModeProgress.coerceIn(0f, 1f)
            // 精确同帧交接：飞行进度 < 0.995f 时飞行 Hero 全程保持 alpha=1f 且目标槽 alpha=0f；
            // 到达 >= 0.995f 精确重合的同一帧瞬间将目标槽置为 alpha=1f 并卸载飞行 Hero，实现 0 叠影、0 空槽眨眼
            val isHeroInFlight = clampedProgress < 0.995f
            val heroSlotAlpha = if (isHeroInFlight) 0f else 1f

            // 3B. 4×4 实体活页插袋相册视图（置于飞行 Hero 下方 zIndex=1f，非目标槽位延迟 60ms 弹簧微展开）
            if (clampedProgress > 0.005f) {
                val albumScale = 0.96f + clampedProgress * 0.04f
                val albumShiftYPx = with(density) { (8f * (1f - clampedProgress)).dp.toPx() }
                Box(
                    modifier = Modifier
                        .zIndex(1f)
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = albumScale
                            scaleY = albumScale
                            translationY = albumShiftYPx
                            alpha = (clampedProgress * 1.15f).coerceIn(0f, 1f)
                            clip = false
                        },
                ) {
                    HomePhysicalAlbumGrid(
                        memories = memories,
                        pagerState = albumPagerState,
                        tactile = tactile,
                        tiltXProvider = tiltXProvider,
                        tiltYProvider = tiltYProvider,
                        enableDynamicLight = craftRenderBudget.tier != CraftRenderTier.THERMAL_GUARD,
                        heroSlotIndex = if (memories.isNotEmpty()) safeIndex else -1,
                        heroSlotAlpha = heroSlotAlpha,
                        nonTargetSlotReveal = nonTargetSlotReveal,
                        swayTriggerKey = viewMode,
                        onSelectExhibit = onSelectExhibit,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            // 3A. 单张 3D 实体相卡扇形堆叠与飞行 Hero 覆层（zIndex=10f 始终位于 4×4 网格之上，飞行全程 alpha=1f）
            if (isHeroInFlight) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .zIndex(10f)
                        .fillMaxSize()
                        .graphicsLayer { clip = false },
                ) {
                    if (memories.isEmpty()) {
                        // 空相册态：桌面静置一枚纯净实体拍立得空白载体（零文字，轻触直达 Pico 相机）
                        val emptyW = (stageW * 0.76f).coerceAtMost(stageH * ArtworkFrameProportions.CARRIER_ASPECT_RATIO * 0.84f)
                        MuseumArtworkFrame(
                            record = null,
                            frameStyle = MuseumFrameStyle.WALNUT,
                            tiltXProvider = tiltXProvider,
                            tiltYProvider = tiltYProvider,
                            renderTier = craftRenderBudget.tier,
                            modifier = Modifier
                                .width(emptyW)
                                .graphicsLayer {
                                    val s = 1f - clampedProgress * 0.28f
                                    scaleX = s
                                    scaleY = s
                                    translationY = opticalLiftYPx * (1f - clampedProgress)
                                    alpha = (1f - clampedProgress * 1.3f).coerceIn(0f, 1f)
                                    clip = false
                                }
                                .semantics {
                                    contentDescription = "轻触打开相机拍摄照片"
                                    role = Role.Button
                                }
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = {
                                        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                                        onTriggerPullDownCamera()
                                    },
                                ),
                        )
                    } else {
                        val centerSlot = scrollPosition.value
                        val centerIdx = centerSlot.roundToInt().coerceIn(0, memories.lastIndex)
                        val visibleRange = (centerIdx - 2).coerceAtLeast(0)..(centerIdx + 2).coerceAtMost(memories.lastIndex)
                        val cardWidthDp = (stageW * 0.84f)
                            .coerceAtMost(stageH * ArtworkFrameProportions.CARRIER_ASPECT_RATIO * 0.90f)
                        val cardHeightDp = cardWidthDp / ArtworkFrameProportions.CARRIER_ASPECT_RATIO
                        val cardWidthPx = with(density) { cardWidthDp.toPx() }
                        val bodyRect = PbrAssetLayoutSpec.CARRIER_CARD_BODY
                        val bodyRightMarginDp = cardWidthDp * (1f - bodyRect.right)
                        val bodyBottomMarginDp = cardHeightDp * (1f - bodyRect.bottom)
                        // 独立插值 X/Y 缩放比以精准匹配 4×4 目标槽位的实际屏幕矩形
                        val heroTargetScaleX = (tileW / (cardWidthDp * bodyRect.widthFraction)).coerceIn(0.14f, 0.52f)
                        val heroTargetScaleY = (tileH / (cardHeightDp * bodyRect.heightFraction)).coerceIn(0.14f, 0.52f)

                        // 由远到近绘制，保证中心卡始终在最上层
                        val sortedIndices = visibleRange.sortedByDescending { abs(it - centerSlot) }
                        for (idx in sortedIndices) {
                            key(memories[idx].id) {
                                val record = memories[idx]
                                val delta = idx - centerSlot
                                val txPx = PhotoDeckPhysics.computeTranslationXPx(delta, cardWidthPx)
                                val tyPx = with(density) { PhotoDeckPhysics.computeTranslationYDp(delta).dp.toPx() }
                                val cardScale = PhotoDeckPhysics.computeScale(delta)
                                val rotZ = PhotoDeckPhysics.computeRotationZDeg(delta)
                                val rotY = PhotoDeckPhysics.computeRotationYDeg(delta)
                                val cardAlpha = (1f - abs(delta) * 0.14f).coerceIn(0.45f, 1f)
                                val isCenterCard = idx == centerIdx
                                val isThisDeveloping = developingRecordId == record.id
                                val journalDoc = remember(record.id, journalRevision) {
                                    PaperJournalStorage.peekCachedDocument(record.id)
                                }
                                val hasVoiceMemo = remember(record.id) {
                                    VoiceMemoStorage.hasVoiceMemoSync(context, record.id)
                                }

                                // 中心卡按 Hero Morph 落入目标 4×4 槽位（全程保持 alpha=1f 实色）；侧卡顺滑收拢隐去
                                val morphedScaleX = if (isCenterCard) {
                                    cardScale * (1f + (heroTargetScaleX - 1f) * clampedProgress)
                                } else {
                                    cardScale * (1f - clampedProgress * 0.22f)
                                }
                                val morphedScaleY = if (isCenterCard) {
                                    cardScale * (1f + (heroTargetScaleY - 1f) * clampedProgress)
                                } else {
                                    cardScale * (1f - clampedProgress * 0.22f)
                                }
                                val morphedTx = if (isCenterCard) {
                                    txPx * (1f - clampedProgress) + heroDeltaXPx * clampedProgress
                                } else {
                                    txPx * (1f - clampedProgress * 0.45f)
                                }
                                val morphedTy = if (isCenterCard) {
                                    (tyPx + opticalLiftYPx) * (1f - clampedProgress) + heroDeltaYPx * clampedProgress
                                } else {
                                    tyPx + opticalLiftYPx * (1f - clampedProgress)
                                }
                                val morphedAlpha = if (isCenterCard) {
                                    // 飞行 Hero 覆层全程严格保持 alpha = 1f（不半透明淡出），彻底根治第 2 帧叠影
                                    1f
                                } else {
                                    cardAlpha * (1f - clampedProgress * 2.8f).coerceIn(0f, 1f)
                                }
                                // 身后叠放次卡增加自然 1.6° 桌面手账微倾角；中心卡叠加 ±2.5° 跟手横向滑动微倾角
                                val secondaryRestTiltDeg = if (isCenterCard) {
                                    smoothDragTiltDeg
                                } else {
                                    if (delta >= 0f) 1.6f else -1.6f
                                }

                                Box(
                                    modifier = Modifier
                                        .zIndex(if (isCenterCard && clampedProgress > 0.01f) 30f else PhotoDeckPhysics.computeZIndex(delta))
                                        .width(cardWidthDp)
                                        .graphicsLayer {
                                            val allowTilt = isCenterCard &&
                                                !isThisDeveloping &&
                                                clampedProgress < 0.05f &&
                                                craftRenderBudget.tier != CraftRenderTier.THERMAL_GUARD
                                            val gyroRotY = if (allowTilt) tiltXProvider().coerceIn(-1f, 1f) * 3.2f else 0f
                                            val gyroRotX = if (allowTilt) -tiltYProvider().coerceIn(-1f, 1f) * 2.8f else 0f
                                            translationX = morphedTx
                                            translationY = morphedTy
                                            scaleX = morphedScaleX
                                            scaleY = morphedScaleY
                                            rotationZ = (rotZ + secondaryRestTiltDeg) * (1f - clampedProgress)
                                            rotationY = (rotY + gyroRotY) * (1f - clampedProgress)
                                            rotationX = gyroRotX * (1f - clampedProgress)
                                            alpha = morphedAlpha
                                            cameraDistance = 16f * density.density
                                            clip = false
                                        }
                                        .pointerInput(record.id, isCenterCard) {
                                            detectTapGestures(
                                                onTap = {
                                                    if (isCenterCard) {
                                                        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.72f)
                                                        onSelectExhibit(record)
                                                    } else {
                                                        tactile.haptic(HapticCue.TICK)
                                                        onCurrentIndexChange(idx)
                                                        activeSnapJob?.cancel()
                                                        activeSnapJob = scope.launch {
                                                            scrollPosition.animateTo(
                                                                targetValue = idx.toFloat(),
                                                                animationSpec = PhotoDeckPhysics.SnapSpring,
                                                            )
                                                        }
                                                    }
                                                },
                                            )
                                        },
                                ) {
                                    // 首页统一默认暖奶白拍立得边框色温，消除右侧下一张卡片冷灰蓝偏色与塑料反光条
                                    MuseumArtworkFrame(
                                        record = record,
                                        frameStyle = MuseumFrameStyle.WALNUT,
                                        tiltXProvider = if (isCenterCard) tiltXProvider else ({ 0f }),
                                        tiltYProvider = if (isCenterCard) tiltYProvider else ({ 0f }),
                                        developProgressProvider = if (isThisDeveloping) developProgressProvider else ({ 1f }),
                                        timeSecondsProvider = if (isThisDeveloping) timeSecondsProvider else ({ 0f }),
                                        isDeveloping = isThisDeveloping,
                                        renderTier = craftRenderBudget.tier,
                                        journalDocument = journalDoc,
                                        sharedTransitionScope = if (isCenterCard) sharedTransitionScope else null,
                                        animatedVisibilityScope = if (isCenterCard) animatedVisibilityScope else null,
                                        morphToAlbumTileProgress = if (isCenterCard) clampedProgress else 0f,
                                        modifier = Modifier.fillMaxWidth(),
                                    )

                                    // 首页第 1 秒零文字爆款钩子：已录音拍立得宽下巴右下角内嵌零文字拉丝香槟金黑胶+声波徽章
                                    if (hasVoiceMemo && !isThisDeveloping && clampedProgress < 0.25f) {
                                        val badgeAlpha = (1f - clampedProgress * 4f).coerceIn(0f, 1f)
                                        PolaroidVoiceVinylBadge(
                                            contentDescription = "此拍立得包含语音留声，轻触进入聆听",
                                            onClick = if (isCenterCard) {
                                                {
                                                    tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.72f)
                                                    onSelectExhibit(record)
                                                }
                                            } else {
                                                null
                                            },
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(
                                                    end = bodyRightMarginDp + 15.dp,
                                                    bottom = bodyBottomMarginDp + 15.dp,
                                                )
                                                .graphicsLayer { alpha = badgeAlpha },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. 底部无视觉噪点相机轻触/上滑热区（彻底移除与系统导航条冲突的灰色短横条，保持 100% 洁净无文字）
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = navBarBottomDp + 6.dp)
                .size(width = 112.dp, height = 32.dp)
                .semantics {
                    contentDescription = "上滑或轻触打开相机"
                    role = Role.Button
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {
                        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.72f)
                        onTriggerPullDownCamera()
                    },
                ),
        )

        // 5. 暗幕层（仅在相机/抽屉覆盖时柔化桌面）
        val dimAlpha = dimAmountProvider().coerceIn(0f, 0.72f)
        if (dimAlpha > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF1A1612).copy(alpha = dimAlpha)),
            )
        }

        // 6. 可撤销删除微胶囊（仅在删除后 4.5s 窗口内出现）
        if (pendingDeletion != null && onUndoPendingDeletion != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = navBarBottomDp + 56.dp, start = 20.dp, end = 20.dp)
                    .zIndex(40f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0xEE2B2723))
                    .padding(horizontal = 18.dp, vertical = 10.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            ) {
                Text(
                    text = "已移出相册",
                    color = Color(0xFFF7F2E8),
                    fontSize = 13.sp,
                )
                Text(
                    text = "撤销",
                    color = Color(0xFFFF8F73),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable {
                        tactile.haptic(HapticCue.CLICK)
                        onUndoPendingDeletion()
                    },
                )
            }
        }

        // 7. 低磁盘空间提醒微胶囊
        if (!storageGuardNotice.isNullOrBlank()) {
            MuseumStorageGuardCapsuleHost(
                message = storageGuardNotice,
                onDismiss = { onDismissStorageGuardNotice?.invoke() },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = navBarBottomDp + 56.dp, start = 20.dp, end = 20.dp)
                    .zIndex(45f),
            )
        }
    }
}

/**
 * 低存储空间安全预警微胶囊（供首页、相机与选片台复用）。
 */
@Composable
fun MuseumStorageGuardCapsuleHost(
    message: String?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (message.isNullOrBlank()) return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(Color(0xEE2B2723))
            .clickable(onClick = onDismiss)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Text(
            text = message,
            color = Color(0xFFF8F3EA),
            fontSize = 12.sp,
        )
    }
}
