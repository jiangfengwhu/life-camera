package com.lifecamera.app.ui.museum

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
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
import com.lifecamera.app.R
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.GalleryScalabilityContract
import com.lifecamera.app.data.ImageCacheBudgetContract
import com.lifecamera.app.data.LocalAlbumRepository
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.PendingExhibitDeletion
import com.lifecamera.app.data.PhotoStorage
import com.lifecamera.app.shaders.PhotoDissolveRebuildShader
import com.lifecamera.app.ui.accessibility.ReducedMotionAdaptationSpec
import com.lifecamera.app.ui.accessibility.ReducedMotionPolicy
import com.lifecamera.app.ui.album.ContactSheetDrawerPhysics
import com.lifecamera.app.ui.perf.CraftRenderBudget
import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.perf.ThermalAndBatteryCraftContract
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs

/**
 * 1:1 复刻 `popsa_07_3d_page_turn.jpg` 的 3D 精装画册网格首页（彻底废除旧版单图/活页夹割裂）：
 * - 背景：空气感纯白到极淡薰衣草紫微渐变摄影棚背景（`PbrPopsaGalleryBackground`）；
 * - 中央舞台：默认直接呈现打开的 3D 立体精装画册跨页（每页 2×2 = 4 张、跨页 8 张，中轴书脊 3D 卷曲翻页），
 *   拍照与选片导入返回均在对应格位原地触发零视差「像素针瀑布显影动画」；
 * - 底部经典 3 枚纯白悬浮圆钮：左调色板（切换画册装帧主题）、中双环快门大圆钮（打开相机）、右叠书（打开选片抽屉）；
 * - 完整保留顶部下拉打开选片抽屉与底部上滑打开相机手势，以及 `MainActivity.kt` 的全部参数与回调契约。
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
    developingPhotoIds: List<String> = emptyList(),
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

    val safeIndex = if (memories.isEmpty()) 0 else currentIndex.coerceIn(0, memories.lastIndex)

    // 批量导入错峰瀑布显影状态机（不改动 MainActivity.kt，自动感知新批量导入照片 ID 并按 65ms 错峰原地显影）
    var knownMemoryIds by remember { mutableStateOf(memories.map { it.id }.toSet()) }
    var activeBatchDevelopIds by remember { mutableStateOf<List<String>>(emptyList()) }
    var batchElapsedMsState by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(memories, developingPhotoIds) {
        val currentIds = memories.map { it.id }
        val newlyAddedIds = currentIds.filter { it !in knownMemoryIds }
        knownMemoryIds = currentIds.toSet()
        val candidateBatch = when {
            developingPhotoIds.isNotEmpty() -> developingPhotoIds
            newlyAddedIds.size > 1 -> newlyAddedIds.take(HomeAlbumGridContract.PHOTOS_PER_SPREAD)
            else -> emptyList()
        }
        if (candidateBatch.isNotEmpty()) {
            activeBatchDevelopIds = candidateBatch
            batchElapsedMsState = 0f
        }
    }

    val effectiveDevelopingIds = remember(activeBatchDevelopIds, developingPhotoIds, developingRecordId) {
        when {
            activeBatchDevelopIds.isNotEmpty() -> activeBatchDevelopIds
            developingPhotoIds.isNotEmpty() -> developingPhotoIds
            developingRecordId != null -> listOf(developingRecordId)
            else -> emptyList()
        }
    }
    val isBatchStaggerRunning = activeBatchDevelopIds.isNotEmpty()
    val isDevelopRunning = (developingRecordId != null && !PhotoDissolveRebuildShader.isCompleteAndZeroed(developProgress)) ||
        isBatchStaggerRunning
    val timeSecondsState = remember { mutableFloatStateOf(0f) }
    val timeSecondsProvider = remember { { timeSecondsState.floatValue } }

    // 仅在显影进行中驱动帧时钟与批量错峰瀑布进度，静止态零空转唤醒
    LaunchedEffect(isDevelopRunning, isBatchStaggerRunning, activeBatchDevelopIds, motionPolicy.useInstantPixelDevelop) {
        if (!isDevelopRunning || motionPolicy.useInstantPixelDevelop) {
            if (motionPolicy.useInstantPixelDevelop && activeBatchDevelopIds.isNotEmpty()) {
                activeBatchDevelopIds = emptyList()
            }
            return@LaunchedEffect
        }
        val totalBatchWindowMs = if (isBatchStaggerRunning) {
            PhotoDissolveRebuildShader.TOTAL_DURATION_MS.toLong() +
                (activeBatchDevelopIds.size - 1).coerceAtLeast(0).toLong() * HomeAlbumGridContract.BATCH_DEVELOP_STAGGER_MS +
                80L
        } else {
            Long.MAX_VALUE
        }
        var lastNanos = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNanos = now
                timeSecondsState.floatValue += dt
                if (isBatchStaggerRunning) {
                    batchElapsedMsState += dt * 1000f
                }
            }
            if (isBatchStaggerRunning && batchElapsedMsState >= totalBatchWindowMs) {
                activeBatchDevelopIds = emptyList()
                break
            }
        }
    }

    // 邻近跨页与展品静默预取（500+ 藏品恒定内存预算）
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
        val disposables = ArrayList<Disposable>(prefetchIndices.size + 8)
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
            // 同步预热当前与相邻跨页 480px 缩略图，与画册网格单格解码尺寸严格对齐，确保零视差切换
            val spreadWarmCount = memories.size.coerceAtMost(HomeAlbumGridContract.PHOTOS_PER_SPREAD * 2)
            for (i in 0 until spreadWarmCount) {
                val rec = memories.getOrNull(i) ?: continue
                val thumbReq = ImageRequest.Builder(context)
                    .data(File(rec.photoPath))
                    .size(480)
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

    // 首页空闲帧静默预热系统相册前 24 张 256px 缩略图进 Coil 内存缓存，根治选片台拉出空框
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

    // 3D 精装画册装帧主题与跨页 Pager 状态（默认珍珠白亚麻精装）
    var coverTheme by remember { mutableStateOf(PhotobookCoverTheme.PEARL_LINEN) }
    val spreadCount = remember(memories.size) {
        HomeAlbumGridContract.computeSpreadCount(memories.size)
    }
    val photobookPagerState = rememberPagerState(
        initialPage = HomeAlbumGridContract.computeSpreadIndexForPhoto(safeIndex, memories.size),
        pageCount = { spreadCount },
    )

    // 当拍照或批量导入触发新照片显影时，自动精准定位至新照片所在跨页，确保像素针瀑布显影清晰可见
    val primaryDevelopingId = effectiveDevelopingIds.firstOrNull() ?: developingRecordId
    LaunchedEffect(primaryDevelopingId, memories.size) {
        if (primaryDevelopingId != null) {
            val targetSpread = HomeAlbumGridContract.findSpreadIndexForRecordId(memories, primaryDevelopingId)
            if (photobookPagerState.currentPage != targetSpread) {
                photobookPagerState.scrollToPage(targetSpread)
            }
        }
    }

    // 翻阅画册跨页时同步更新当前索引（从详情页返回时也能精确回到对应跨页）
    LaunchedEffect(photobookPagerState.currentPage, memories.size) {
        if (memories.isNotEmpty()) {
            val expectedSpread = HomeAlbumGridContract.computeSpreadIndexForPhoto(safeIndex, memories.size)
            if (expectedSpread != photobookPagerState.currentPage) {
                val firstInSpread = HomeAlbumGridContract.computeFirstPhotoIndexOfSpread(
                    spreadIndex = photobookPagerState.currentPage,
                    totalPhotos = memories.size,
                )
                onCurrentIndexChange(firstInSpread)
                onInterruptDevelop?.invoke()
            }
        }
    }

    // 从详情页切换照片后返回首页时，自动同步定位至目标照片所在画册跨页
    LaunchedEffect(safeIndex, memories.size) {
        if (memories.isNotEmpty()) {
            val targetSpread = HomeAlbumGridContract.computeSpreadIndexForPhoto(safeIndex, memories.size)
            if (targetSpread != photobookPagerState.currentPage && !photobookPagerState.isScrollInProgress) {
                photobookPagerState.scrollToPage(targetSpread)
            }
        }
    }

    val latestOnPullDownDragDelta by rememberUpdatedState(onPullDownDragDelta)
    val latestOnPullDownDragEnd by rememberUpdatedState(onPullDownDragEnd)
    val latestOnPullUpDragDelta by rememberUpdatedState(onPullUpDragDelta)
    val latestOnPullUpDragEnd by rememberUpdatedState(onPullUpDragEnd)

    val statusBarTopDp = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
    val navBarBottomDp = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }

    val drawerYieldScale = ContactSheetDrawerPhysics.computeGalleryYieldScale(albumDrawerFraction)
    val drawerShiftUpPx = with(density) {
        ContactSheetDrawerPhysics.computeGalleryYieldShiftUpDp(albumDrawerFraction).dp.toPx()
    }
    val drawerBlurDp = (albumDrawerFraction / ContactSheetDrawerPhysics.HALF_SHEET_FRACTION).coerceIn(0f, 1f) * 20f

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Main)
                    var verticalAxis = 0 // 0 = undecided, 2 = pull-down (选片抽屉), 3 = pull-up (打开相机), -1 = horizontal (交由画册翻页)
                    var totalDx = 0f
                    var totalDy = 0f
                    val velocityTracker = VelocityTracker()
                    velocityTracker.addPosition(down.uptimeMillis, down.position)

                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            val vel = velocityTracker.calculateVelocity()
                            when (verticalAxis) {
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

                        if (verticalAxis == 0) {
                            if (abs(totalDx) > touchSlop && abs(totalDx) > abs(totalDy) * 1.1f) {
                                // 横向滑动完全交由 HorizontalPager 执行 3D 翻书
                                verticalAxis = -1
                            } else if (abs(totalDy) > touchSlop && abs(totalDy) > abs(totalDx) * 1.2f) {
                                verticalAxis = if (totalDy > 0f) 2 else 3
                            }
                        }

                        when (verticalAxis) {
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
        // 1. 空气感明亮柔紫奶白画廊背景（1:1 对标 popsa_07_3d_page_turn.jpg）
        PbrPopsaGalleryBackground(
            tintOverlay = coverTheme.backdropTintOverlay,
        )

        // 2. 中央 3D 立体精装画册跨页主舞台（放大画册并上移视觉重心约 2–3%，零冗余文字）
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    top = statusBarTopDp + 18.dp,
                    bottom = navBarBottomDp + 140.dp,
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
            HomePhysicalAlbumGrid(
                memories = memories,
                pagerState = photobookPagerState,
                coverTheme = coverTheme,
                tactile = tactile,
                tiltXProvider = tiltXProvider,
                tiltYProvider = tiltYProvider,
                enableDynamicLight = craftRenderBudget.tier != CraftRenderTier.THERMAL_GUARD,
                developingRecordId = developingRecordId,
                developingPhotoIds = effectiveDevelopingIds,
                developProgressProvider = developProgressProvider,
                developProgressForId = { photoId ->
                    val batchIdx = activeBatchDevelopIds.indexOf(photoId)
                    if (isBatchStaggerRunning && batchIdx >= 0) {
                        HomeAlbumGridContract.computeStaggeredDevelopProgress(
                            elapsedMs = batchElapsedMsState.toLong(),
                            itemIndex = batchIdx,
                            durationMs = PhotoDissolveRebuildShader.TOTAL_DURATION_MS.toLong(),
                        )
                    } else {
                        developProgressProvider()
                    }
                },
                timeSecondsProvider = timeSecondsProvider,
                enablePixelDevelop = !motionPolicy.useInstantPixelDevelop,
                onSelectExhibit = onSelectExhibit,
                onEmptyBookTap = onTriggerPullDownCamera,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // 3. 1:1 复刻 Popsa 经典底部 3 枚纯白悬浮圆钮（选片抽屉展开时同步压暗避免视觉抢戏）
        val drawerDimRatio = (albumDrawerFraction / ContactSheetDrawerPhysics.HALF_SHEET_FRACTION).coerceIn(0f, 1f)
        Row(
            horizontalArrangement = Arrangement.spacedBy(34.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = navBarBottomDp + 24.dp)
                .graphicsLayer {
                    alpha = 1f - drawerDimRatio * 0.62f
                }
                .zIndex(20f),
        ) {
            // 左侧小圆钮：调色板图标 -> 切换画册装帧主题
            PopsaFloatingCircleButton(
                onClick = {
                    tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.72f)
                    coverTheme = coverTheme.next()
                },
                contentDescription = "切换画册装帧主题（当前：${coverTheme.displayName}）",
                backgroundRes = R.drawable.pbr_popsa_btn_small,
                size = 56.dp,
            ) {
                Icon(
                    imageVector = MuseumVectorIcons.Palette,
                    contentDescription = null,
                    tint = Color(0xFF4A4754),
                    modifier = Modifier.size(21.dp),
                )
            }

            // 中央大双环圆钮：洁白双环快门钮 -> 一键打开相机拍摄
            PopsaFloatingCircleButton(
                onClick = {
                    tactile.feedback(MechanicalSound.SHUTTER_CLACK, HapticCue.CLICK, volume = 0.80f)
                    onTriggerPullDownCamera()
                },
                contentDescription = "打开相机拍摄照片",
                backgroundRes = R.drawable.pbr_popsa_btn_shutter,
                size = 78.dp,
            )

            // 右侧小圆钮：叠书图标 -> 打开暗房选片抽屉 / 快速导入
            PopsaFloatingCircleButton(
                onClick = {
                    tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.72f)
                    onTriggerPullUpAlbum()
                },
                contentDescription = "打开选片抽屉与画册章节",
                backgroundRes = R.drawable.pbr_popsa_btn_small,
                size = 56.dp,
            ) {
                Icon(
                    imageVector = MuseumVectorIcons.BookStack,
                    contentDescription = null,
                    tint = Color(0xFF4A4754),
                    modifier = Modifier.size(21.dp),
                )
            }
        }

        // 4. 暗幕层（仅在相机/选片抽屉覆盖时柔化画廊）
        val dimAlpha = dimAmountProvider().coerceIn(0f, 0.72f)
        if (dimAlpha > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF1A1612).copy(alpha = dimAlpha)),
            )
        }

        // 5. 可撤销删除微胶囊（仅在删除后 4.5s 窗口内出现）
        if (pendingDeletion != null && onUndoPendingDeletion != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = navBarBottomDp + 112.dp, start = 20.dp, end = 20.dp)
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

        // 6. 低磁盘空间提醒微胶囊
        if (!storageGuardNotice.isNullOrBlank()) {
            MuseumStorageGuardCapsuleHost(
                message = storageGuardNotice,
                onDismiss = { onDismissStorageGuardNotice?.invoke() },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = navBarBottomDp + 112.dp, start = 20.dp, end = 20.dp)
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
