package com.lifecamera.app.ui.camera

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as lazyRowItems
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.invisibleToUser
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.lifecamera.app.R
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.ContactSheetContract
import com.lifecamera.app.data.DarkroomBucketContract
import com.lifecamera.app.data.LocalAlbumBucket
import com.lifecamera.app.data.LocalAlbumPhoto
import com.lifecamera.app.data.LocalAlbumRepository
import com.lifecamera.app.ui.accessibility.ReducedMotionAdaptationSpec
import com.lifecamera.app.ui.album.DarkroomMediaAccessState
import com.lifecamera.app.ui.album.DarkroomPermissionContract
import com.lifecamera.app.ui.darkroom.BatchImportProgress
import com.lifecamera.app.ui.darkroom.DarkroomBatchImportContract
import com.lifecamera.app.ui.darkroom.DarkroomTactileEvent
import com.lifecamera.app.ui.museum.PbrHardwarePillButton
import com.lifecamera.app.ui.museum.PbrHardwarePillStyle
import com.lifecamera.app.ui.theme.LifeFonts
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * `Pico Cam` 内嵌相册滚底渐进分页契约：
 * - 首屏加载 180 张保持低内存与秒开；
 * - 滚至距离底部 `PREFETCH_THRESHOLD_ITEMS` 项以内自动追加下一页（`+180`），不再卡死在 180 张上限。
 */
internal object PicoAlbumPaginationContract {
    const val PAGE_SIZE: Int = 180
    const val PREFETCH_THRESHOLD_ITEMS: Int = 24

    fun shouldLoadNextPage(
        lastVisibleIndex: Int,
        totalItemsCount: Int,
        hasMorePages: Boolean,
        isLoading: Boolean,
        isLoadingMore: Boolean,
    ): Boolean {
        if (!hasMorePages || isLoading || isLoadingMore) return false
        if (totalItemsCount <= 0 || lastVisibleIndex < 0) return false
        return lastVisibleIndex >= (totalItemsCount - PREFETCH_THRESHOLD_ITEMS).coerceAtLeast(0)
    }
}

/**
 * Round 87：Pico 内嵌相册加载态三段式纸品店校样占位与批量导入进度条排版契约（纯 Kotlin 可测）：
 * - 严格守住 `Pico Cam` 暖奶白纸品店色板（`#FBF8F3` / `#FBF7F0` / `#3A2D25` / `#8B7B6D`）；
 * - 统一规范加载态顶眉标、极细刊物分隔线、中文衬线主标以及批量导入进度条 `tnum` 与 360dp 防撞安全间距。
 */
internal object PicoAlbumLoadingAndBatchTypographySpec {
    const val LOADING_EYEBROW_TEXT: String = "ALBUM · LOADING"
    const val LOADING_EYEBROW_FONT_SIZE_SP: Float = 9.5f
    const val LOADING_EYEBROW_LETTER_SPACING_SP: Float = 1.8f
    const val LOADING_EYEBROW_ALPHA: Float = 0.78f
    const val LOADING_EYEBROW_FONT_FEATURE_SETTINGS: String = "tnum"

    const val LOADING_DIVIDER_WIDTH_DP: Float = 28f
    const val LOADING_DIVIDER_HEIGHT_DP: Float = 0.5f
    const val LOADING_DIVIDER_VERTICAL_GAP_DP: Float = 8f
    const val LOADING_DIVIDER_COLOR_ARGB: Int = 0xFF3C3026.toInt()
    const val LOADING_DIVIDER_ALPHA: Float = 0.16f

    const val LOADING_TITLE_TEXT: String = "加载相册中…"
    const val LOADING_TITLE_FONT_SIZE_SP: Float = 15f
    const val LOADING_TITLE_LETTER_SPACING_SP: Float = 0.6f

    const val BATCH_PROGRESS_FONT_SIZE_SP: Float = 12.5f
    const val BATCH_PROGRESS_FONT_FEATURE_SETTINGS: String = "tnum"
    const val BATCH_PROGRESS_END_PADDING_DP: Float = 10f

    const val INCLUDE_FONT_PADDING: Boolean = false
    const val MAX_LINES: Int = 1
    const val SOFT_WRAP: Boolean = false

    /** Pico Cam 暖奶白纸品店基准底色与主文字墨色，用于 WCAG AA（>= 4.5:1）静态对比度护栏校验。 */
    const val PICO_WARM_CREAM_SURFACE_ARGB: Int = 0xFFFBF8F3.toInt()
    const val ALBUM_CARD_SURFACE_ARGB: Int = 0xFFFBF7F0.toInt()
    const val PRIMARY_INK_ARGB: Int = 0xFF3A2D25.toInt()
    const val MUTED_INK_ARGB: Int = 0xFF8B7B6D.toInt()
    const val MIN_WCAG_AA_CONTRAST_RATIO: Double = 4.5

    fun formatBatchProgressText(completedCount: Int, totalCount: Int): String =
        "正在放入架上 $completedCount/$totalCount"
}

/**
 * Round 110：Pico 内嵌相册 `ON_RESUME` 生命周期恢复动作决策契约（纯 Kotlin 可测）：
 * - 首次挂载同步重放不重复加载；
 * - 权限由拒绝切为已授权时执行完整冷加载；
 * - 权限由已授权切为拒绝时清空相册与选中态；
 * - 权限保持已授权返回（如系统设置调整部分照片或外部新增照片）时静默刷新，不触发加载态闪烁。
 */
internal enum class PicoAlbumResumeAction {
    NONE,
    LOAD_AFTER_PERMISSION_GRANTED,
    CLEAR_AFTER_PERMISSION_REVOKED,
    SILENT_REFRESH_MEDIA,
}

internal object PicoAlbumResumeRefreshContract {
    fun decideResumeAction(
        previousAccessState: DarkroomMediaAccessState,
        latestAccessState: DarkroomMediaAccessState,
        hasInitializedResume: Boolean,
    ): PicoAlbumResumeAction {
        if (!hasInitializedResume) return PicoAlbumResumeAction.NONE
        val wasGranted = previousAccessState != DarkroomMediaAccessState.DENIED
        val isGranted = latestAccessState != DarkroomMediaAccessState.DENIED
        return when {
            !wasGranted && isGranted -> PicoAlbumResumeAction.LOAD_AFTER_PERMISSION_GRANTED
            wasGranted && !isGranted -> PicoAlbumResumeAction.CLEAR_AFTER_PERMISSION_REVOKED
            wasGranted && isGranted -> PicoAlbumResumeAction.SILENT_REFRESH_MEDIA
            else -> PicoAlbumResumeAction.NONE
        }
    }
}

/**
 * Round 110：Pico 内嵌相册全交互暗房克制微音效映射契约（纯 Kotlin 可测）：
 * - 统一委托 `TactileEngine.playDarkroomTactileEvent(...)` 享受防抖、静音礼貌与热降级风暴抑制，
 *   保持轻巧清脆、避免高频过密震动。
 */
internal enum class PicoAlbumInteraction {
    SELECT_PHOTO,
    DESELECT_PHOTO,
    SELECTION_LIMIT_REACHED,
    SWITCH_BUCKET,
    OPEN_MORE_ALBUMS,
    REQUEST_PERMISSION,
    OPEN_SYSTEM_PICKER,
    SYSTEM_PICKER_CONFIRMED,
    CANCEL_BATCH_IMPORT,
}

internal object PicoAlbumDarkroomSfxContract {
    fun resolveDarkroomEvent(interaction: PicoAlbumInteraction): DarkroomTactileEvent = when (interaction) {
        PicoAlbumInteraction.SELECT_PHOTO,
        PicoAlbumInteraction.DESELECT_PHOTO,
        -> DarkroomTactileEvent.MULTI_SELECT_TOGGLE

        PicoAlbumInteraction.SELECTION_LIMIT_REACHED,
        PicoAlbumInteraction.SWITCH_BUCKET,
        PicoAlbumInteraction.OPEN_MORE_ALBUMS,
        PicoAlbumInteraction.OPEN_SYSTEM_PICKER,
        PicoAlbumInteraction.CANCEL_BATCH_IMPORT,
        -> DarkroomTactileEvent.SELECT_ALL_OR_CLEAR

        PicoAlbumInteraction.REQUEST_PERMISSION -> DarkroomTactileEvent.LOUPE_PEEK_ACTIVATE

        PicoAlbumInteraction.SYSTEM_PICKER_CONFIRMED -> DarkroomTactileEvent.BATCH_IMPORT_COMPLETE
    }
}

/**
 * Round 110：Pico 内嵌相册顶栏轻量暖奶白纸品风分桶胶囊条排版与色彩契约（纯 Kotlin 可测）。
 */
internal object PicoAlbumBucketStripSpec {
    const val STRIP_HEIGHT_DP: Float = 36f
    const val CAPSULE_HEIGHT_DP: Float = 26f
    const val CAPSULE_MAX_WIDTH_DP: Float = 132f
    const val CAPSULE_HORIZONTAL_PADDING_DP: Float = 10f
    const val CAPSULE_FONT_SIZE_SP: Float = 11.5f
    const val STRIP_SURFACE_ARGB: Int = 0xFFFBF8F3.toInt()

    fun formatBucketCapsuleLabel(bucket: LocalAlbumBucket): String =
        if (bucket.count > 0) "${bucket.displayName} ${bucket.count}" else bucket.displayName
}

/**
 * 纯测试/预览态覆盖配置（默认 `null` 时生产路径 100% 不变）：
 * 允许在 Robolectric 实渲或 Compose 预览中直接注入已授权状态、模拟照片列表、分桶列表、加载态与初始选中项。
 */
internal data class PicoAlbumPreviewOverride(
    val accessState: DarkroomMediaAccessState = DarkroomMediaAccessState.FULL,
    val photos: List<LocalAlbumPhoto> = emptyList(),
    val initialSelectedUris: List<String> = emptyList(),
    val isLoading: Boolean = false,
    val onLoadingEyebrowTextLayout: ((TextLayoutResult) -> Unit)? = null,
    val onLoadingTitleTextLayout: ((TextLayoutResult) -> Unit)? = null,
    val onBatchProgressTextLayout: ((TextLayoutResult) -> Unit)? = null,
    val buckets: List<LocalAlbumBucket>? = null,
    val initialSelectedBucketId: String = ContactSheetContract.BUCKET_ALL_ID,
    val onResumeCheckAccessOverride: (() -> DarkroomMediaAccessState)? = null,
    val onResumeMediaRefreshOverride: ((selectedBucketId: String, showLoading: Boolean) -> Unit)? = null,
    val initialLimitNoticeVisible: Boolean = false,
)

/**
 * Round 55：Pico 嵌入式相册选片机械声学动作语义。
 */
internal enum class PicoAlbumAction {
    /** 底部「放入架上 (N)」主 CTA：与 3D 书架抽卡 `PAPER_FLIP` 形成入架 ↔ 出架声学对称。 */
    IMPORT_TO_RACK,

    /** 顶部「清空」按钮：克制机械拨盘轻滴声 + 轻点击触觉。 */
    CLEAR_SELECTION,
}

/**
 * Round 55：相册动作声学与触觉契约快照（纯 Kotlin 可测）。
 */
internal data class PicoAlbumAcousticSpec(
    val sound: MechanicalSound,
    val haptic: HapticCue,
    val volume: Float,
)

/**
 * Round 55：Pico 嵌入式相册选片声学闭环与满额触顶轻阻微抖契约。
 */
internal object PicoAlbumTactileContract {
    const val IMPORT_VOLUME: Float = 0.72f
    const val CLEAR_VOLUME: Float = 0.42f
    const val LIMIT_SHAKE_AMPLITUDE_DP: Float = 4f
    const val LIMIT_SHAKE_DURATION_MS: Int = 140
    const val LIMIT_SHAKE_CYCLES: Float = 2f

    fun resolveAcoustic(action: PicoAlbumAction): PicoAlbumAcousticSpec = when (action) {
        PicoAlbumAction.IMPORT_TO_RACK -> PicoAlbumAcousticSpec(
            sound = MechanicalSound.PAPER_FLIP,
            haptic = HapticCue.CONFIRM,
            volume = IMPORT_VOLUME,
        )
        PicoAlbumAction.CLEAR_SELECTION -> PicoAlbumAcousticSpec(
            sound = MechanicalSound.DIAL_TICK,
            haptic = HapticCue.CLICK,
            volume = CLEAR_VOLUME,
        )
    }
}

/**
 * 计算选片触达批量上限时单格缩略图的水平阻尼微抖位移（单位：dp）：
 * - 系统减弱动效下严格返回 `0f`；
 * - 起点 `progress <= 0f` 与终点 `progress >= 1f` 严格归零，避免残留偏移；
 * - 全程严格限定于 `[-amplitudeDp, +amplitudeDp]`（默认 `±4.dp`），带双向阻尼收敛。
 */
internal fun computeAlbumLimitShakeOffsetDp(
    progress: Float,
    reducedMotion: Boolean = false,
    amplitudeDp: Float = PicoAlbumTactileContract.LIMIT_SHAKE_AMPLITUDE_DP,
): Float {
    if (reducedMotion) return 0f
    if (!progress.isFinite() || progress <= 0f || progress >= 1f) return 0f
    if (!amplitudeDp.isFinite() || amplitudeDp <= 0f) return 0f
    val clampedProgress = progress.coerceIn(0f, 1f)
    val envelope = 1f - clampedProgress
    val wave = sin(clampedProgress * 2.0 * PI * PicoAlbumTactileContract.LIMIT_SHAKE_CYCLES).toFloat()
    return (amplitudeDp * envelope * wave).coerceIn(-amplitudeDp, amplitudeDp)
}

private fun readAlbumSystemAnimatorDurationScale(context: Context): Float =
    runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        )
    }.getOrDefault(1f)

/**
 * 嵌入在 `Pico Cam` 半屏机身内的「相册」页面（左右滑切换 `相机 ↔ 相册`）：
 * - 复用 `LocalAlbumRepository` 与系统照片选择器，视觉与首页奶油米白明信片架及纸质明信片保持一致的温润质感；
 * - 支持单选/多选批量导入（最多 `DarkroomBatchImportContract.MAX_BATCH_SELECTION` 张）；
 * - 导入完成后自动回调关闭 `Pico Cam` 并在展品详情页触发像素针孔瀑布显影后自动放回架上。
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun PicoEmbeddedAlbumPage(
    importedSourceUris: Set<String>,
    tactile: TactileEngine,
    batchImportProgress: BatchImportProgress?,
    onSelectPhoto: (uri: Uri, dateTakenMillis: Long) -> Unit,
    onBatchImportPhotos: (List<LocalAlbumPhoto>) -> Unit,
    onCancelBatchImport: () -> Unit,
    modifier: Modifier = Modifier,
    previewOverride: PicoAlbumPreviewOverride? = null,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val systemReducedMotion = remember(context) {
        ReducedMotionAdaptationSpec.resolveMotionPolicy(
            readAlbumSystemAnimatorDurationScale(context),
        ).isReducedMotion
    }
    val isReducedMotion = tactile.reducedMotionEnabled || systemReducedMotion

    fun checkAccessState(): DarkroomMediaAccessState {
        if (previewOverride != null) {
            return previewOverride.onResumeCheckAccessOverride?.invoke() ?: previewOverride.accessState
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val full = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
            val selected = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED
            DarkroomPermissionContract.resolveAccessState(full, selected)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val full = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
            DarkroomPermissionContract.resolveAccessState(full, false)
        } else {
            val full = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
            DarkroomPermissionContract.resolveAccessState(full, false)
        }
    }

    var accessState by remember(previewOverride) { mutableStateOf(checkAccessState()) }
    var photos by remember(previewOverride) { mutableStateOf(previewOverride?.photos ?: emptyList()) }
    var loadedBuckets by remember(previewOverride) {
        mutableStateOf(
            previewOverride?.buckets
                ?: previewOverride?.let { ContactSheetContract.buildBuckets(it.photos) }
                ?: emptyList(),
        )
    }
    var selectedBucketId by remember(previewOverride) {
        mutableStateOf(
            previewOverride?.initialSelectedBucketId ?: ContactSheetContract.BUCKET_ALL_ID,
        )
    }
    var isLoading by remember(previewOverride) { mutableStateOf(previewOverride?.isLoading ?: false) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var hasMorePages by remember(previewOverride) { mutableStateOf(previewOverride == null) }
    val selectedUris = remember(previewOverride) {
        mutableStateListOf<String>().apply {
            previewOverride?.initialSelectedUris?.let { addAll(it) }
        }
    }
    val selectedPhotoCache = remember(previewOverride) {
        mutableStateMapOf<String, LocalAlbumPhoto>().apply {
            val initialSet = previewOverride?.initialSelectedUris?.toHashSet().orEmpty()
            if (initialSet.isNotEmpty()) {
                previewOverride?.photos?.forEach { photo ->
                    if (photo.contentUri in initialSet) {
                        put(photo.contentUri, photo)
                    }
                }
            }
        }
    }
    val gridState = rememberLazyGridState()
    val bucketListState = rememberLazyListState()

    // R115：单次 9 张上限克制微提示（Animatable + graphicsLayer 合成层驱动，零 fadeIn/fadeOut/Crossfade 与零重组）
    val limitNoticeAlpha = remember(previewOverride) {
        Animatable(if (previewOverride?.initialLimitNoticeVisible == true) 1f else 0f)
    }
    var isLimitNoticeVisible by remember(previewOverride) {
        mutableStateOf(previewOverride?.initialLimitNoticeVisible == true)
    }
    var limitNoticeLastShownAtMs by remember { mutableLongStateOf(-1L) }
    var limitNoticeHideJob by remember { mutableStateOf<Job?>(null) }

    fun triggerSelectionLimitNotice() {
        val nowMs = android.os.SystemClock.elapsedRealtime()
        val decision = DualFormBackAndLayoutContract.evaluateSelectionLimitNotice(
            nowMs = nowMs,
            lastShownAtMs = limitNoticeLastShownAtMs,
            isNoticeCurrentlyVisible = isLimitNoticeVisible,
        )
        if (!decision.shouldShowOrRefresh) return
        limitNoticeLastShownAtMs = decision.nextLastShownAtMs
        isLimitNoticeVisible = true
        limitNoticeHideJob?.cancel()
        limitNoticeHideJob = scope.launch {
            if (isReducedMotion) {
                limitNoticeAlpha.snapTo(1f)
            } else {
                limitNoticeAlpha.animateTo(1f, tween(durationMillis = 150, easing = LinearEasing))
            }
            delay(DualFormBackAndLayoutContract.SELECTION_LIMIT_NOTICE_DURATION_MS)
            if (isReducedMotion) {
                limitNoticeAlpha.snapTo(0f)
            } else {
                limitNoticeAlpha.animateTo(0f, tween(durationMillis = 180, easing = LinearEasing))
            }
            isLimitNoticeVisible = false
        }
    }

    val displayedPhotos = remember(photos, selectedBucketId, previewOverride) {
        if (previewOverride != null) {
            DarkroomBucketContract.filterPhotosByBucket(photos, selectedBucketId)
        } else {
            photos
        }
    }

    suspend fun reloadPhotos(
        bucketId: String = selectedBucketId,
        showLoading: Boolean = true,
        refreshBuckets: Boolean = true,
    ) {
        if (previewOverride != null) return
        val shouldShowLoading = showLoading && photos.isEmpty()
        if (shouldShowLoading) {
            isLoading = true
        }
        try {
            var activeBucketId = bucketId
            if (refreshBuckets) {
                val latestBuckets = LocalAlbumRepository.loadAlbumBuckets(context)
                loadedBuckets = latestBuckets
                val resolvedBucketId = DarkroomBucketContract.resolveActiveBucketId(latestBuckets, bucketId)
                if (resolvedBucketId != bucketId) {
                    activeBucketId = resolvedBucketId
                    selectedBucketId = resolvedBucketId
                }
            }
            val firstPage = LocalAlbumRepository.loadPhotosPage(
                context = context,
                offset = 0,
                limit = PicoAlbumPaginationContract.PAGE_SIZE,
                bucketId = activeBucketId,
            )
            photos = firstPage
            hasMorePages = firstPage.size >= PicoAlbumPaginationContract.PAGE_SIZE
        } finally {
            if (shouldShowLoading) {
                isLoading = false
            }
        }
    }

    suspend fun loadNextPhotosPage() {
        if (previewOverride != null) return
        if (isLoading || isLoadingMore || !hasMorePages) return
        isLoadingMore = true
        try {
            val nextPage = LocalAlbumRepository.loadPhotosPage(
                context = context,
                offset = photos.size,
                limit = PicoAlbumPaginationContract.PAGE_SIZE,
                bucketId = selectedBucketId,
            )
            if (nextPage.isEmpty()) {
                hasMorePages = false
            } else {
                val existingUris = photos.mapTo(HashSet(photos.size)) { it.contentUri }
                val deduplicated = nextPage.filter { existingUris.add(it.contentUri) }
                if (deduplicated.isNotEmpty()) {
                    photos = photos + deduplicated
                }
                hasMorePages = nextPage.size >= PicoAlbumPaginationContract.PAGE_SIZE
            }
        } finally {
            isLoadingMore = false
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        accessState = checkAccessState()
        if (accessState != DarkroomMediaAccessState.DENIED) {
            scope.launch { reloadPhotos(bucketId = selectedBucketId, showLoading = true, refreshBuckets = true) }
        }
    }

    val systemPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(
            maxItems = DarkroomBatchImportContract.MAX_BATCH_SELECTION,
        ),
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        tactile.playDarkroomTactileEvent(
            PicoAlbumDarkroomSfxContract.resolveDarkroomEvent(PicoAlbumInteraction.SYSTEM_PICKER_CONFIRMED),
        )
        if (uris.size == 1) {
            onSelectPhoto(uris.first(), System.currentTimeMillis())
        } else {
            val batch = uris.mapIndexed { idx, uri ->
                LocalAlbumPhoto(
                    mediaId = idx.toLong(),
                    contentUri = uri.toString(),
                    dateTakenMillis = System.currentTimeMillis(),
                    bucketId = "picker",
                    bucketName = "系统相册",
                )
            }
            onBatchImportPhotos(batch)
        }
    }

    LaunchedEffect(accessState, selectedBucketId, previewOverride) {
        if (previewOverride == null && accessState != DarkroomMediaAccessState.DENIED) {
            reloadPhotos(
                bucketId = selectedBucketId,
                showLoading = photos.isEmpty(),
                refreshBuckets = loadedBuckets.isEmpty(),
            )
        }
    }

    // Round 110：监听 ON_RESUME，从系统设置修改相册权限返回或外部新增照片时自动刷新权限态与媒体库（无权限切换时不产生无谓闪烁）
    DisposableEffect(lifecycleOwner, previewOverride) {
        if (previewOverride != null && previewOverride.onResumeCheckAccessOverride == null && previewOverride.onResumeMediaRefreshOverride == null) {
            onDispose {}
        } else {
            var hasInitializedResume = false
            val observer = LifecycleEventObserver { _, event ->
                if (event != Lifecycle.Event.ON_RESUME) return@LifecycleEventObserver
                val previous = accessState
                val latest = checkAccessState()
                val action = PicoAlbumResumeRefreshContract.decideResumeAction(
                    previousAccessState = previous,
                    latestAccessState = latest,
                    hasInitializedResume = hasInitializedResume,
                )
                hasInitializedResume = true
                when (action) {
                    PicoAlbumResumeAction.NONE -> Unit
                    PicoAlbumResumeAction.LOAD_AFTER_PERMISSION_GRANTED -> {
                        accessState = latest
                        if (previewOverride != null) {
                            previewOverride.onResumeMediaRefreshOverride?.invoke(selectedBucketId, true)
                        }
                    }
                    PicoAlbumResumeAction.CLEAR_AFTER_PERMISSION_REVOKED -> {
                        accessState = latest
                        photos = emptyList()
                        loadedBuckets = emptyList()
                        selectedBucketId = ContactSheetContract.BUCKET_ALL_ID
                        selectedUris.clear()
                        selectedPhotoCache.clear()
                    }
                    PicoAlbumResumeAction.SILENT_REFRESH_MEDIA -> {
                        val accessChanged = latest != previous
                        if (accessChanged) {
                            accessState = latest
                        }
                        if (previewOverride != null) {
                            previewOverride.onResumeMediaRefreshOverride?.invoke(selectedBucketId, false)
                        } else if (!accessChanged) {
                            scope.launch {
                                reloadPhotos(
                                    bucketId = selectedBucketId,
                                    showLoading = false,
                                    refreshBuckets = true,
                                )
                            }
                        }
                    }
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
            }
        }
    }

    // 滚底渐进分页：接近底部时自动追加 +180 张，突破 180 张硬上限
    LaunchedEffect(gridState, accessState, selectedBucketId, previewOverride) {
        if (previewOverride != null || accessState == DarkroomMediaAccessState.DENIED) return@LaunchedEffect
        snapshotFlow {
            val layoutInfo = gridState.layoutInfo
            val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            lastVisible to layoutInfo.totalItemsCount
        }
            .distinctUntilChanged()
            .collect { (lastVisibleIndex, totalItemsCount) ->
                if (
                    PicoAlbumPaginationContract.shouldLoadNextPage(
                        lastVisibleIndex = lastVisibleIndex,
                        totalItemsCount = totalItemsCount,
                        hasMorePages = hasMorePages,
                        isLoading = isLoading,
                        isLoadingMore = isLoadingMore,
                    )
                ) {
                    loadNextPhotosPage()
                }
            }
    }

    val activeBatchProgress = batchImportProgress
    val isBatchRunning = activeBatchProgress != null && activeBatchProgress.isRunning
    val cardShape = RoundedCornerShape(22.dp)
    val creamSurface = Color(0xFFFBF7F0)
    val warmSand = Color(0xFFF0E7DA)
    val hairlineBorder = Color(0xFFE5DACB)
    val inkPrimary = Color(0xFF3A2D25)
    val inkMuted = Color(0xFF8B7B6D)
    val accentTerracotta = Color(0xFFC25B3A)

    Column(
        modifier = modifier
            .fillMaxSize()
            .clip(cardShape)
            .background(creamSurface)
            .border(
                width = 1.dp,
                color = hairlineBorder,
                shape = cardShape,
            ),
    ) {
        // 1. 顶部克制标题栏（已选数量 + 更多相册入口）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val count = selectedUris.size
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = if (count > 0) "已选 $count 张" else "挑选照片",
                    color = if (count > 0) accentTerracotta else inkPrimary,
                    fontSize = 13.sp,
                    fontFamily = if (count > 0) FontFamily.SansSerif else LifeFonts.DisplaySerif,
                    fontWeight = if (count > 0) FontWeight.Medium else FontWeight.SemiBold,
                    letterSpacing = 0.6.sp,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    style = LocalTextStyle.current.copy(
                        fontFeatureSettings = "tnum",
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                )
                if (count > 0 && !isBatchRunning) {
                    Box(
                        modifier = Modifier
                            .width(0.8.dp)
                            .height(11.dp)
                            .background(inkMuted.copy(alpha = 0.28f)),
                    )
                    PbrHardwarePillButton(
                        onClick = {
                            val clearSpec = PicoAlbumTactileContract.resolveAcoustic(PicoAlbumAction.CLEAR_SELECTION)
                            tactile.feedback(clearSpec.sound, clearSpec.haptic, volume = clearSpec.volume)
                            selectedUris.clear()
                            selectedPhotoCache.clear()
                            // Round 55: 升级自 tactile.haptic(HapticCue.CLICK)，保留 CLICK 触觉并补齐 DIAL_TICK 声学
                        },
                        contentDescription = "清空已选照片",
                        style = PbrHardwarePillStyle.IVORY,
                        height = 30.dp,
                        minWidth = 66.dp,
                        tactile = tactile,
                        contentPadding = PaddingValues(horizontal = 18.dp),
                        pressLabel = "albumClearCapsulePressScale",
                    ) {
                        Text(
                            text = "清空",
                            color = Color(0xFF5A4839),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            style = LocalTextStyle.current.copy(
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                        )
                    }
                }
            }

            PbrHardwarePillButton(
                onClick = {
                    tactile.playDarkroomTactileEvent(
                        PicoAlbumDarkroomSfxContract.resolveDarkroomEvent(PicoAlbumInteraction.OPEN_MORE_ALBUMS),
                    )
                    systemPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
                contentDescription = if (accessState == DarkroomMediaAccessState.PARTIAL_SELECTED) "管理照片" else "更多相册",
                style = PbrHardwarePillStyle.IVORY,
                height = 30.dp,
                minWidth = 76.dp,
                enabled = !isBatchRunning,
                tactile = tactile,
                contentPadding = PaddingValues(horizontal = 12.dp),
                pressLabel = "albumMoreCapsulePressScale",
            ) {
                Text(
                    text = if (accessState == DarkroomMediaAccessState.PARTIAL_SELECTED) "管理照片" else "更多相册",
                    color = Color(0xFF4D3E32),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    style = LocalTextStyle.current.copy(
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                )
            }
        }

        // 温润分隔细线
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Color(0xFFEDE4D6)),
        )

        // 1.5 轻量奶白纸品风相册分桶胶囊条（仅在已授权且存在多个分桶时展示，严守 #FBF8F3 暖奶白配色）
        if (accessState != DarkroomMediaAccessState.DENIED && loadedBuckets.size > 1) {
            LazyRow(
                state = bucketListState,
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(PicoAlbumBucketStripSpec.STRIP_HEIGHT_DP.dp)
                    .background(Color(PicoAlbumBucketStripSpec.STRIP_SURFACE_ARGB)),
            ) {
                lazyRowItems(
                    items = loadedBuckets,
                    key = { it.id },
                    contentType = { "album_bucket_capsule" },
                ) { bucket ->
                    val isBucketSelected = bucket.id == selectedBucketId
                    val capsuleShape = RoundedCornerShape(999.dp)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .height(PicoAlbumBucketStripSpec.CAPSULE_HEIGHT_DP.dp)
                            .widthIn(max = PicoAlbumBucketStripSpec.CAPSULE_MAX_WIDTH_DP.dp)
                            .clip(capsuleShape)
                            .background(
                                if (isBucketSelected) warmSand else Color(PicoAlbumBucketStripSpec.STRIP_SURFACE_ARGB),
                            )
                            .border(
                                width = if (isBucketSelected) 0.9.dp else 0.75.dp,
                                color = if (isBucketSelected) accentTerracotta.copy(alpha = 0.48f) else hairlineBorder,
                                shape = capsuleShape,
                            )
                            .semantics {
                                role = Role.Tab
                                selected = isBucketSelected
                                contentDescription = "相册分桶 ${bucket.displayName}"
                            }
                            .clickable(
                                enabled = !isBatchRunning,
                                onClick = {
                                    if (bucket.id != selectedBucketId) {
                                        tactile.playDarkroomTactileEvent(
                                            PicoAlbumDarkroomSfxContract.resolveDarkroomEvent(PicoAlbumInteraction.SWITCH_BUCKET),
                                        )
                                        selectedBucketId = bucket.id
                                        scope.launch {
                                            gridState.scrollToItem(0)
                                        }
                                    }
                                },
                            )
                            .padding(horizontal = PicoAlbumBucketStripSpec.CAPSULE_HORIZONTAL_PADDING_DP.dp),
                    ) {
                        Text(
                            text = PicoAlbumBucketStripSpec.formatBucketCapsuleLabel(bucket),
                            color = if (isBucketSelected) accentTerracotta else inkPrimary.copy(alpha = 0.80f),
                            fontSize = PicoAlbumBucketStripSpec.CAPSULE_FONT_SIZE_SP.sp,
                            fontWeight = if (isBucketSelected) FontWeight.SemiBold else FontWeight.Medium,
                            letterSpacing = 0.3.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            style = LocalTextStyle.current.copy(
                                fontFeatureSettings = "tnum",
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(Color(0xFFEDE4D6)),
            )
        }

        // 2. 奶油米白圆角三列照片网格
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            when {
                accessState == DarkroomMediaAccessState.DENIED -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp),
                    ) {
                        Text(
                            text = "PHOTO ARCHIVE",
                            color = inkMuted.copy(alpha = 0.78f),
                            fontSize = 9.5.sp,
                            fontFamily = LifeFonts.TechMono,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 1.8.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            style = LocalTextStyle.current.copy(
                                fontFeatureSettings = "tnum",
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "翻开你的相册",
                            color = inkPrimary,
                            fontSize = 19.sp,
                            fontFamily = LifeFonts.DisplaySerif,
                            fontWeight = FontWeight.Normal,
                            letterSpacing = 0.8.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            style = LocalTextStyle.current.copy(
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "挑选照片，放上你的明信片架",
                            color = inkMuted,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            style = LocalTextStyle.current.copy(
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PbrHardwarePillButton(
                                onClick = {
                                    tactile.playDarkroomTactileEvent(
                                        PicoAlbumDarkroomSfxContract.resolveDarkroomEvent(PicoAlbumInteraction.REQUEST_PERMISSION),
                                    )
                                    val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                                        arrayOf(
                                            Manifest.permission.READ_MEDIA_IMAGES,
                                            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
                                        )
                                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
                                    } else {
                                        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
                                    }
                                    permissionLauncher.launch(perms)
                                },
                                contentDescription = "允许访问相册",
                                style = PbrHardwarePillStyle.BRASS,
                                height = 40.dp,
                                minWidth = 96.dp,
                                tactile = tactile,
                                contentPadding = PaddingValues(horizontal = 18.dp),
                            ) {
                                Text(
                                    text = "允许访问",
                                    color = Color(0xFF1C1612),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.4.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    style = LocalTextStyle.current.copy(
                                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                                    ),
                                )
                            }
                            PbrHardwarePillButton(
                                onClick = {
                                    tactile.playDarkroomTactileEvent(
                                        PicoAlbumDarkroomSfxContract.resolveDarkroomEvent(PicoAlbumInteraction.OPEN_SYSTEM_PICKER),
                                    )
                                    systemPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                    )
                                },
                                contentDescription = "打开系统相册",
                                style = PbrHardwarePillStyle.IVORY,
                                height = 40.dp,
                                minWidth = 96.dp,
                                tactile = tactile,
                                contentPadding = PaddingValues(horizontal = 18.dp),
                            ) {
                                Text(
                                    text = "系统相册",
                                    color = Color(0xFF241C16),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    letterSpacing = 0.4.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    style = LocalTextStyle.current.copy(
                                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                                    ),
                                )
                            }
                        }
                    }
                }
                isLoading && photos.isEmpty() -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp),
                    ) {
                        Text(
                            text = PicoAlbumLoadingAndBatchTypographySpec.LOADING_EYEBROW_TEXT,
                            color = inkMuted.copy(alpha = PicoAlbumLoadingAndBatchTypographySpec.LOADING_EYEBROW_ALPHA),
                            fontSize = PicoAlbumLoadingAndBatchTypographySpec.LOADING_EYEBROW_FONT_SIZE_SP.sp,
                            fontFamily = LifeFonts.TechMono,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = PicoAlbumLoadingAndBatchTypographySpec.LOADING_EYEBROW_LETTER_SPACING_SP.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            onTextLayout = { previewOverride?.onLoadingEyebrowTextLayout?.invoke(it) },
                            style = LocalTextStyle.current.copy(
                                fontFeatureSettings = PicoAlbumLoadingAndBatchTypographySpec.LOADING_EYEBROW_FONT_FEATURE_SETTINGS,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                        )
                        Spacer(modifier = Modifier.height(PicoAlbumLoadingAndBatchTypographySpec.LOADING_DIVIDER_VERTICAL_GAP_DP.dp))
                        Box(
                            modifier = Modifier
                                .width(PicoAlbumLoadingAndBatchTypographySpec.LOADING_DIVIDER_WIDTH_DP.dp)
                                .height(PicoAlbumLoadingAndBatchTypographySpec.LOADING_DIVIDER_HEIGHT_DP.dp)
                                .background(
                                    Color(PicoAlbumLoadingAndBatchTypographySpec.LOADING_DIVIDER_COLOR_ARGB)
                                        .copy(alpha = PicoAlbumLoadingAndBatchTypographySpec.LOADING_DIVIDER_ALPHA),
                                ),
                        )
                        Spacer(modifier = Modifier.height(PicoAlbumLoadingAndBatchTypographySpec.LOADING_DIVIDER_VERTICAL_GAP_DP.dp))
                        Text(
                            text = PicoAlbumLoadingAndBatchTypographySpec.LOADING_TITLE_TEXT,
                            color = inkPrimary,
                            fontSize = PicoAlbumLoadingAndBatchTypographySpec.LOADING_TITLE_FONT_SIZE_SP.sp,
                            fontFamily = LifeFonts.DisplaySerif,
                            fontWeight = FontWeight.Normal,
                            letterSpacing = PicoAlbumLoadingAndBatchTypographySpec.LOADING_TITLE_LETTER_SPACING_SP.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            onTextLayout = { previewOverride?.onLoadingTitleTextLayout?.invoke(it) },
                            style = LocalTextStyle.current.copy(
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                        )
                    }
                }
                displayedPhotos.isEmpty() -> {
                    // 空相册态（兼容 Round 50 契约：原 photos.isEmpty() -> 分支）
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp),
                    ) {
                        Text(
                            text = "ALBUM · EMPTY",
                            color = inkMuted.copy(alpha = 0.78f),
                            fontSize = 9.5.sp,
                            fontFamily = LifeFonts.TechMono,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 1.8.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            style = LocalTextStyle.current.copy(
                                fontFeatureSettings = "tnum",
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "相册里还没有照片",
                            color = inkPrimary,
                            fontSize = 16.sp,
                            fontFamily = LifeFonts.Handwriting,
                            fontWeight = FontWeight.Normal,
                            letterSpacing = 0.5.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            style = LocalTextStyle.current.copy(
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "向右滑去拍一张，或点右上角切换相册",
                            color = inkMuted,
                            fontSize = 11.5.sp,
                            lineHeight = 17.sp,
                            letterSpacing = 0.3.sp,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            style = LocalTextStyle.current.copy(
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                        )
                    }
                }
                else -> {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(3),
                        contentPadding = PaddingValues(start = 10.dp, top = 6.dp, end = 10.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(
                            items = displayedPhotos,
                            key = { it.contentUri },
                            contentType = { "album_photo_tile" },
                        ) { photo ->
                            val selectedIndex = selectedUris.indexOf(photo.contentUri)
                            val isSelected = selectedIndex >= 0
                            val isImported = photo.contentUri in importedSourceUris
                            val thumbCacheKey = "pico_album_thumb_320_${photo.contentUri}"
                            val thumbReq = remember(photo.contentUri) {
                                ImageRequest.Builder(context)
                                    .data(photo.contentUri)
                                    .size(320)
                                    .precision(Precision.INEXACT)
                                    .memoryCacheKey(thumbCacheKey)
                                    .diskCacheKey(thumbCacheKey)
                                    .crossfade(false)
                                    .build()
                            }
                            val tileShape = RoundedCornerShape(10.dp)
                            val tileInteractionSource = remember { MutableInteractionSource() }
                            val isTilePressed by tileInteractionSource.collectIsPressedAsState()
                            val tilePressScaleState = animateFloatAsState(
                                targetValue = if (isTilePressed) 0.95f else 1f,
                                animationSpec = spring(dampingRatio = 0.70f, stiffness = 560f),
                                label = "albumTilePressScale",
                            )
                            val tileSelectedScaleState = animateFloatAsState(
                                targetValue = if (isSelected) 0.965f else 1f,
                                animationSpec = spring(dampingRatio = 0.72f, stiffness = 520f),
                                label = "albumTileSelectedScale",
                            )
                            val limitShakeProgress = remember(photo.contentUri) { Animatable(0f) }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .graphicsLayer {
                                        val combinedScale = tilePressScaleState.value * tileSelectedScaleState.value
                                        scaleX = combinedScale
                                        scaleY = combinedScale
                                        translationX = computeAlbumLimitShakeOffsetDp(
                                            progress = limitShakeProgress.value,
                                            reducedMotion = isReducedMotion,
                                        ).dp.toPx()
                                    }
                                    .then(
                                        if (!isSelected) {
                                            Modifier.shadow(
                                                elevation = 1.5.dp,
                                                shape = tileShape,
                                                ambientColor = Color(0xFF3E2D1D).copy(alpha = 0.16f),
                                                spotColor = Color(0xFF3E2D1D).copy(alpha = 0.18f),
                                            )
                                        } else {
                                            Modifier.shadow(
                                                elevation = 2.dp,
                                                shape = tileShape,
                                                ambientColor = Color(0xFF9A3C1E).copy(alpha = 0.22f),
                                                spotColor = Color(0xFF9A3C1E).copy(alpha = 0.22f),
                                            )
                                        },
                                    )
                                    .clip(tileShape)
                                    .background(Color(0xFFEDE5D9))
                                    .then(
                                        if (isSelected) {
                                            Modifier.border(
                                                width = 1.5.dp,
                                                brush = Brush.verticalGradient(
                                                    listOf(
                                                        Color(0xFFE87852),
                                                        Color(0xFFA83E20),
                                                    ),
                                                ),
                                                shape = tileShape,
                                            )
                                        } else {
                                            Modifier.border(
                                                width = 0.75.dp,
                                                brush = Brush.verticalGradient(
                                                    listOf(
                                                        Color(0xFF6A523B).copy(alpha = 0.14f),
                                                        Color(0xFFFFFFFF).copy(alpha = 0.55f),
                                                    ),
                                                ),
                                                shape = tileShape,
                                            )
                                        },
                                    )
                                    .semantics {
                                        role = Role.Button
                                        contentDescription = if (isSelected) {
                                            "已选中第 ${selectedIndex + 1} 张照片"
                                        } else {
                                            "选择照片"
                                        }
                                    }
                                    .clickable(
                                        interactionSource = tileInteractionSource,
                                        indication = null,
                                        enabled = !isBatchRunning,
                                        onClick = {
                                            if (isSelected) {
                                                tactile.playDarkroomTactileEvent(
                                                    PicoAlbumDarkroomSfxContract.resolveDarkroomEvent(PicoAlbumInteraction.DESELECT_PHOTO),
                                                )
                                                selectedUris.remove(photo.contentUri)
                                                selectedPhotoCache.remove(photo.contentUri)
                                            } else if (selectedUris.size < DarkroomBatchImportContract.MAX_BATCH_SELECTION) {
                                                tactile.playDarkroomTactileEvent(
                                                    PicoAlbumDarkroomSfxContract.resolveDarkroomEvent(PicoAlbumInteraction.SELECT_PHOTO),
                                                )
                                                selectedUris.add(photo.contentUri)
                                                selectedPhotoCache[photo.contentUri] = photo
                                            } else {
                                                tactile.playDarkroomTactileEvent(
                                                    PicoAlbumDarkroomSfxContract.resolveDarkroomEvent(PicoAlbumInteraction.SELECTION_LIMIT_REACHED),
                                                )
                                                triggerSelectionLimitNotice()
                                                if (!isReducedMotion) {
                                                    scope.launch {
                                                        limitShakeProgress.stop()
                                                        limitShakeProgress.snapTo(0f)
                                                        limitShakeProgress.animateTo(
                                                            targetValue = 1f,
                                                            animationSpec = tween(
                                                                durationMillis = PicoAlbumTactileContract.LIMIT_SHAKE_DURATION_MS,
                                                                easing = LinearEasing,
                                                            ),
                                                        )
                                                        limitShakeProgress.snapTo(0f)
                                                    }
                                                }
                                            }
                                        },
                                    ),
                            ) {
                                AsyncImage(
                                    model = thumbReq,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            alpha = if (isImported && !isSelected) 0.72f else 1f
                                        },
                                )
                                // 轻叠冲印相纸微光 PBR（0.18f），与主架明信片材质同源统一
                                Image(
                                    painter = painterResource(id = R.drawable.pbr_photo_matte_sheen),
                                    contentDescription = null,
                                    contentScale = ContentScale.FillBounds,
                                    alpha = 0.18f,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                if (isImported && !isSelected) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(creamSurface.copy(alpha = 0.14f)),
                                    )
                                }
                                if (isSelected) {
                                    val badgeScaleAnim = remember(photo.contentUri) { Animatable(0.65f) }
                                    LaunchedEffect(photo.contentUri) {
                                        badgeScaleAnim.snapTo(0.65f)
                                        badgeScaleAnim.animateTo(
                                            targetValue = 1f,
                                            animationSpec = spring(dampingRatio = 0.58f, stiffness = 480f),
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(Color(0x223A2418)),
                                    )
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(5.dp)
                                            .size(22.dp)
                                            .graphicsLayer {
                                                scaleX = badgeScaleAnim.value
                                                scaleY = badgeScaleAnim.value
                                            }
                                            .clip(CircleShape)
                                            .background(accentTerracotta)
                                            .border(1.2.dp, creamSurface, CircleShape),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(1.2.dp)
                                                .border(
                                                    width = 0.6.dp,
                                                    brush = Brush.verticalGradient(
                                                        listOf(
                                                            Color(0xFFFFFFFF).copy(alpha = 0.42f),
                                                            Color(0xFF7A2810).copy(alpha = 0.24f),
                                                        ),
                                                    ),
                                                    shape = CircleShape,
                                                ),
                                        )
                                        Text(
                                            text = "${selectedIndex + 1}",
                                            color = Color(0xFFFFFAF5),
                                            fontSize = 10.sp,
                                            fontFamily = LifeFonts.TechMono,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                            style = LocalTextStyle.current.copy(
                                                fontFeatureSettings = "tnum",
                                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                                            ),
                                        )
                                    }
                                } else if (isImported) {
                                    val importedBadgeShape = RoundedCornerShape(999.dp)
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(5.dp)
                                            .clip(importedBadgeShape)
                                            .background(Color(0xFF2B221B).copy(alpha = 0.62f))
                                            .border(
                                                width = 0.6.dp,
                                                brush = Brush.verticalGradient(
                                                    listOf(
                                                        Color(0xFFFFFFFF).copy(alpha = 0.22f),
                                                        Color(0xFF000000).copy(alpha = 0.34f),
                                                    ),
                                                ),
                                                shape = importedBadgeShape,
                                            )
                                            .padding(horizontal = 6.dp, vertical = 2.5.dp),
                                    ) {
                                        Text(
                                            text = "✓ 已在架上",
                                            color = Color(0xFFFBF8F3).copy(alpha = 0.94f),
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                            style = LocalTextStyle.current.copy(
                                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    // 网格上下缘 8.dp 暖奶白纸感微渐隐（纯 Brush.verticalGradient 零 Canvas，不拦截点击）
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .height(8.dp)
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        creamSurface.copy(alpha = 0.96f),
                                        Color.Transparent,
                                    ),
                                ),
                            ),
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(8.dp)
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.Transparent,
                                        creamSurface.copy(alpha = 0.96f),
                                    ),
                                ),
                            ),
                    )
                    // R115：单次 9 张上限暖棉纸/深炭克制微提示胶囊（graphicsLayer 合成层驱动，1.8s 自动消隐，含无障碍播报语义）
                    val limitNoticeShape = RoundedCornerShape(999.dp)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .graphicsLayer {
                                val a = limitNoticeAlpha.value.coerceIn(0f, 1f)
                                alpha = a
                                translationY = (1f - a) * 6.dp.toPx()
                            }
                            .semantics(mergeDescendants = true) {
                                if (isLimitNoticeVisible) {
                                    liveRegion = LiveRegionMode.Polite
                                    contentDescription = DualFormBackAndLayoutContract.SELECTION_LIMIT_NOTICE_TEXT
                                } else {
                                    @Suppress("DEPRECATION")
                                    invisibleToUser()
                                }
                            }
                            .clip(limitNoticeShape)
                            .background(Color(0xFF2B221B).copy(alpha = 0.90f))
                            .border(
                                width = 0.75.dp,
                                color = creamSurface.copy(alpha = 0.24f),
                                shape = limitNoticeShape,
                            )
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = DualFormBackAndLayoutContract.SELECTION_LIMIT_NOTICE_TEXT,
                            color = Color(0xFFFBF7F0),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.3.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            style = LocalTextStyle.current.copy(
                                fontFeatureSettings = "tnum",
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                        )
                    }
                }
            }
        }

        // 3. 底部简洁导入栏（温润沙色分隔 + 陶土暖橙「放入架上 (N)」主按钮）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Color(0xFFEDE4D6)),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isBatchRunning) {
                val progress = activeBatchProgress!!
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = PicoAlbumLoadingAndBatchTypographySpec.formatBatchProgressText(
                            completedCount = progress.completedCount,
                            totalCount = progress.totalCount,
                        ),
                        color = inkPrimary,
                        fontSize = PicoAlbumLoadingAndBatchTypographySpec.BATCH_PROGRESS_FONT_SIZE_SP.sp,
                        fontFamily = LifeFonts.TechMono,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { previewOverride?.onBatchProgressTextLayout?.invoke(it) },
                        style = LocalTextStyle.current.copy(
                            fontFeatureSettings = PicoAlbumLoadingAndBatchTypographySpec.BATCH_PROGRESS_FONT_FEATURE_SETTINGS,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = PicoAlbumLoadingAndBatchTypographySpec.BATCH_PROGRESS_END_PADDING_DP.dp),
                    )
                    PbrHardwarePillButton(
                        onClick = {
                            tactile.playDarkroomTactileEvent(
                                PicoAlbumDarkroomSfxContract.resolveDarkroomEvent(PicoAlbumInteraction.CANCEL_BATCH_IMPORT),
                            )
                            onCancelBatchImport()
                        },
                        contentDescription = "取消批量放入",
                        style = PbrHardwarePillStyle.IVORY,
                        height = 36.dp,
                        minWidth = 68.dp,
                        tactile = tactile,
                        contentPadding = PaddingValues(horizontal = 14.dp),
                    ) {
                        Text(
                            text = "取消",
                            color = inkPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            style = LocalTextStyle.current.copy(
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                        )
                    }
                }
            } else {
                val count = selectedUris.size
                val canImport = count > 0
                val isDeniedEmpty = accessState == DarkroomMediaAccessState.DENIED
                PbrHardwarePillButton(
                    onClick = {
                        val importSpec = PicoAlbumTactileContract.resolveAcoustic(PicoAlbumAction.IMPORT_TO_RACK)
                        tactile.feedback(importSpec.sound, importSpec.haptic, volume = importSpec.volume)
                        val selectedPhotos = selectedUris.mapNotNull { uri ->
                            selectedPhotoCache[uri] ?: photos.firstOrNull { it.contentUri == uri }
                        }
                        if (selectedPhotos.size == 1) {
                            val single = selectedPhotos.first()
                            selectedUris.clear()
                            selectedPhotoCache.clear()
                            onSelectPhoto(Uri.parse(single.contentUri), single.dateTakenMillis)
                        } else if (selectedPhotos.size > 1) {
                            selectedUris.clear()
                            selectedPhotoCache.clear()
                            onBatchImportPhotos(selectedPhotos)
                        }
                    },
                    contentDescription = if (canImport) "放入架上 $count 张" else "选择照片",
                    style = if (canImport) PbrHardwarePillStyle.TERRACOTTA_BAR else PbrHardwarePillStyle.IVORY_BAR,
                    height = 46.dp,
                    minWidth = 140.dp,
                    enabled = canImport,
                    tactile = tactile,
                    contentPadding = PaddingValues(horizontal = 24.dp),
                    pressLabel = "albumCtaPressScale",
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            alpha = if (isDeniedEmpty && !canImport) 0.48f else 1f
                        },
                ) {
                    Text(
                        text = if (canImport) "放入架上 ($count)" else "选择照片",
                        color = if (canImport) Color(0xFFFFFDF9) else inkMuted,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        style = LocalTextStyle.current.copy(
                            fontFeatureSettings = "tnum",
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                    )
                }
            }
        }
    }
}
