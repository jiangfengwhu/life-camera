package com.lifecamera.app.ui.album

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.lifecamera.app.R
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.LocalAlbumPhoto
import com.lifecamera.app.data.LocalAlbumRepository
import com.lifecamera.app.ui.accessibility.ReducedMotionAdaptationSpec
import com.lifecamera.app.ui.accessibility.ReducedMotionPolicy
import com.lifecamera.app.ui.darkroom.BatchImportProgress
import com.lifecamera.app.ui.museum.MuseumVectorIcons
import com.lifecamera.app.ui.museum.PbrPillActionButton
import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.launch

/**
 * 顶部下拉「选片台」背光灯箱物理档位与弹性回弹契约。
 */
object ContactSheetDrawerPhysics {
    const val CLOSED_FRACTION: Float = 0f
    const val HALF_SHEET_FRACTION: Float = 0.80f
    const val FULL_SHEET_FRACTION: Float = 0.92f
    const val GALLERY_MIN_SCALE: Float = 0.94f
    const val GALLERY_MAX_SHIFT_UP_DP: Float = 32f
    const val SPRING_DAMPING_RATIO: Float = 0.85f
    const val SPRING_STIFFNESS: Float = 380f
    const val FLING_VELOCITY_THRESHOLD_PX: Float = 680f
    const val BASE_HEADER_TOP_PADDING_DP: Float = 10f
    const val FULL_SHEET_EXTRA_TOP_PADDING_DP: Float = 10f
    const val FULL_SHEET_STATUS_BAR_RATIO: Float = 0.35f
    const val BASE_HANDLE_TO_TITLE_GAP_DP: Float = 12f
    const val FULL_SHEET_HANDLE_TO_TITLE_EXTRA_DP: Float = 2f

    val DrawerSpring = spring<Float>(
        dampingRatio = SPRING_DAMPING_RATIO,
        stiffness = SPRING_STIFFNESS,
    )

    /** 选片台抽屉拉出位移阻尼弹簧曲线（dampingRatio = 0.84f, stiffness = 360f）。 */
    val DrawerRevealSpring = spring<Float>(
        dampingRatio = 0.84f,
        stiffness = 360f,
    )

    fun computeFullExpandProgress(sheetFraction: Float): Float {
        val span = (FULL_SHEET_FRACTION - HALF_SHEET_FRACTION).coerceAtLeast(0.01f)
        return ((sheetFraction - HALF_SHEET_FRACTION) / span).coerceIn(0f, 1f)
    }

    fun computeHeaderTopPaddingDp(sheetFraction: Float, statusBarTopDp: Float): Float {
        val t = computeFullExpandProgress(sheetFraction)
        val safeStatusBarDp = statusBarTopDp.coerceAtLeast(0f)
        return BASE_HEADER_TOP_PADDING_DP + (FULL_SHEET_EXTRA_TOP_PADDING_DP + safeStatusBarDp * FULL_SHEET_STATUS_BAR_RATIO) * t
    }

    fun computeHandleToTitleGapDp(sheetFraction: Float): Float {
        val t = computeFullExpandProgress(sheetFraction)
        return BASE_HANDLE_TO_TITLE_GAP_DP + FULL_SHEET_HANDLE_TO_TITLE_EXTRA_DP * t
    }

    fun computeGalleryYieldScale(sheetFraction: Float): Float {
        val t = (sheetFraction / HALF_SHEET_FRACTION).coerceIn(0f, 1f)
        return 1f - (1f - GALLERY_MIN_SCALE) * t
    }

    fun computeGalleryYieldShiftUpDp(sheetFraction: Float): Float {
        val t = (sheetFraction / HALF_SHEET_FRACTION).coerceIn(0f, 1f)
        return GALLERY_MAX_SHIFT_UP_DP * t
    }

    fun computeScrimAlpha(sheetFraction: Float): Float {
        return (sheetFraction / FULL_SHEET_FRACTION).coerceIn(0f, 1f) * 0.28f
    }

    fun resolveSnapFraction(currentFraction: Float, velocityYPxPerSec: Float): Float {
        return when {
            velocityYPxPerSec > FLING_VELOCITY_THRESHOLD_PX -> {
                if (currentFraction < HALF_SHEET_FRACTION * 0.72f) HALF_SHEET_FRACTION else FULL_SHEET_FRACTION
            }
            velocityYPxPerSec < -FLING_VELOCITY_THRESHOLD_PX -> {
                if (currentFraction > (HALF_SHEET_FRACTION + FULL_SHEET_FRACTION) * 0.52f) {
                    HALF_SHEET_FRACTION
                } else {
                    CLOSED_FRACTION
                }
            }
            currentFraction < 0.24f -> CLOSED_FRACTION
            currentFraction < 0.86f -> HALF_SHEET_FRACTION
            else -> FULL_SHEET_FRACTION
        }
    }
}

enum class DarkroomMediaAccessState {
    FULL,
    PARTIAL_SELECTED,
    DENIED,
}

object DarkroomPermissionContract {
    fun resolveAccessState(
        hasFullAccess: Boolean,
        hasSelectedAccess: Boolean,
    ): DarkroomMediaAccessState = when {
        hasFullAccess -> DarkroomMediaAccessState.FULL
        hasSelectedAccess -> DarkroomMediaAccessState.PARTIAL_SELECTED
        else -> DarkroomMediaAccessState.DENIED
    }
}

/**
 * Round 71 暗房印样选片抽屉全局排版与光学基线契约（纯 Kotlin，供 JVM 单测直接校验）：
 * - 全局关闭 Android 额外字体上下留白（`INCLUDE_FONT_PADDING = false`），消除胶囊与角标视觉偏低；
 * - 动态数字区域（导入计数、批量装裱进度、选中序号角标与未授权眉标）统一启用 `tnum` 等宽数字防抖；
 * - 顶栏与分桶筛选胶囊统一 `0.4.sp` 微字距与单行省略防溢出策略；
 * - 未授权引导态对齐 R50 日系纸品店排版语言，采用 `PHOTO ARCHIVE` 等宽眉标与清晰主副呼吸层级。
 */
object DarkroomContactSheetTypographySpec {
    const val INCLUDE_FONT_PADDING: Boolean = false
    const val TABULAR_NUMERALS_FEATURE: String = "tnum"
    const val CAPSULE_LETTER_SPACING_SP: Float = 0.4f
    const val HEADER_ACTION_FONT_SIZE_SP: Float = 12.5f
    const val HEADER_BUCKET_FONT_SIZE_SP: Float = 13f
    const val HEADER_BUCKET_MAX_WIDTH_DP: Float = 152f
    const val HEADER_BUCKET_TEXT_MAX_WIDTH_DP: Float = 112f
    const val BATCH_PROGRESS_FONT_SIZE_SP: Float = 12f
    const val BUCKET_CHIP_FONT_SIZE_SP: Float = 11.5f
    const val BUCKET_CHIP_HEIGHT_DP: Float = 30f
    const val BUCKET_CHIP_MAX_LINES: Int = 1
    const val BUCKET_CHIP_MAX_WIDTH_DP: Float = 148f
    const val SELECTION_BADGE_SIZE_DP: Float = 20f
    const val SELECTION_BADGE_FONT_SIZE_SP: Float = 10f
    const val UNAUTHORIZED_EYEBROW_TEXT: String = "PHOTO ARCHIVE"
    const val UNAUTHORIZED_EYEBROW_FONT_SIZE_SP: Float = 9.5f
    const val UNAUTHORIZED_EYEBROW_LETTER_SPACING_SP: Float = 1.8f
    const val UNAUTHORIZED_TITLE_TEXT: String = "翻开你的相册"
    const val UNAUTHORIZED_TITLE_FONT_SIZE_SP: Float = 18f
    const val UNAUTHORIZED_TITLE_LETTER_SPACING_SP: Float = 0.6f
    const val UNAUTHORIZED_SUBTITLE_TEXT: String = "授权读取本地相册即可批量选片导入"
    const val UNAUTHORIZED_SUBTITLE_FONT_SIZE_SP: Float = 12.5f
    const val UNAUTHORIZED_SUBTITLE_LINE_HEIGHT_SP: Float = 19f
    const val UNAUTHORIZED_CTA_FONT_SIZE_SP: Float = 13f
}

/**
 * Round 74 暗房灯箱工业材质契约（纯 Kotlin，0 KB 新增 PBR，全部基于 `Modifier.drawWithCache` 零重组绘制）：
 * 1. 顶栏「导入 (N)」陶土釉面实体键帽（垂直受光渐变 `#C95D48 → #B85242 → #9E4133` + `0.7.dp` 微倒角 + `1.0.dp` 暖褐接触微影）；
 * 2. `LightboxPhotoTile` 照片区 `0.65.dp` 四边零叠暗压槽内微影（顶/左 `#2C1E12 @ 0.14f`、底/右 `#FFFDF8 @ 0.42f`）；
 * 3. 选中态 `1.5.dp` 陶土釉面微倒角外框（`#E07855 → #C25336 → #A84228`）；
 * 4. 选中序号章与已导入勾选章统一 `0.6.dp` 阳极氧化微倒角（顶 `#FFFFFF @ 0.30f` → 底 `#000000 @ 0.40f`）与 `0.8.dp` 暖褐接触底影（`#2B1C0E @ 0.32f`）；
 * 5. 底部 `44×5.dp` 凹刻拉手 `0.6.dp` 垂直凹槽倒角（上沿 `#4F473E @ 0.26f` → 下沿 `#FFFDF8 @ 0.68f`）。
 */
object DarkroomLightboxMaterialSpec {
    // 1. 顶栏「导入 (N)」陶土釉面实体胶囊
    const val IMPORT_CTA_GLAZE_TOP_ARGB: Long = 0xFFC95D48L
    const val IMPORT_CTA_GLAZE_MID_ARGB: Long = 0xFFB85242L
    const val IMPORT_CTA_GLAZE_BOTTOM_ARGB: Long = 0xFF9E4133L
    const val IMPORT_CTA_LOCKED_ALPHA: Float = 0.85f
    const val IMPORT_CTA_BEVEL_WIDTH_DP: Float = 0.7f
    const val IMPORT_CTA_BEVEL_TOP_ARGB: Long = 0xFFFFEDE0L
    const val IMPORT_CTA_BEVEL_TOP_ALPHA: Float = 0.34f
    const val IMPORT_CTA_BEVEL_BOTTOM_ARGB: Long = 0xFF5E2216L
    const val IMPORT_CTA_BEVEL_BOTTOM_ALPHA: Float = 0.42f
    const val IMPORT_CTA_CONTACT_SHADOW_OFFSET_Y_DP: Float = 1.0f
    const val IMPORT_CTA_CONTACT_SHADOW_ARGB: Long = 0xFF2B1C0EL
    const val IMPORT_CTA_CONTACT_SHADOW_ALPHA: Float = 0.22f

    // 2. LightboxPhotoTile 照片区 0.65.dp 四边零叠暗压槽内微影
    const val TILE_MOUNT_BEVEL_WIDTH_DP: Float = 0.65f
    const val TILE_MOUNT_TOP_LEFT_SHADOW_ARGB: Long = 0xFF2C1E12L
    const val TILE_MOUNT_TOP_LEFT_SHADOW_ALPHA: Float = 0.14f
    const val TILE_MOUNT_BOTTOM_RIGHT_HIGHLIGHT_ARGB: Long = 0xFFFFFDF8L
    const val TILE_MOUNT_BOTTOM_RIGHT_HIGHLIGHT_ALPHA: Float = 0.42f

    // 3. LightboxPhotoTile 选中态 1.5.dp 陶土釉面框
    const val TILE_SELECTED_BORDER_WIDTH_DP: Float = 1.5f
    const val TILE_SELECTED_GLAZE_TOP_ARGB: Long = 0xFFE07855L
    const val TILE_SELECTED_GLAZE_MID_ARGB: Long = 0xFFC25336L
    const val TILE_SELECTED_GLAZE_BOTTOM_ARGB: Long = 0xFFA84228L
    const val TILE_UNSELECTED_BORDER_ARGB: Long = 0xFFFDFBF7L

    // 4. 选中序号章 & 已导入勾选章 0.6.dp 阳极氧化微倒角 + 0.8.dp 暖褐接触底影
    const val BADGE_BEVEL_WIDTH_DP: Float = 0.6f
    const val BADGE_BEVEL_TOP_ARGB: Long = 0xFFFFFFFFL
    const val BADGE_BEVEL_TOP_ALPHA: Float = 0.30f
    const val BADGE_BEVEL_BOTTOM_ARGB: Long = 0xFF000000L
    const val BADGE_BEVEL_BOTTOM_ALPHA: Float = 0.40f
    const val BADGE_CONTACT_SHADOW_OFFSET_Y_DP: Float = 0.8f
    const val BADGE_CONTACT_SHADOW_ARGB: Long = 0xFF2B1C0EL
    const val BADGE_CONTACT_SHADOW_ALPHA: Float = 0.32f
    const val BADGE_CONTACT_SHADOW_RADIUS_SCALE: Float = 0.56f

    // 5. 底部 44×5.dp 凹刻拉手 0.6.dp 垂直凹槽倒角
    const val HANDLE_BEVEL_WIDTH_DP: Float = 0.6f
    const val HANDLE_BEVEL_TOP_ARGB: Long = 0xFF4F473EL
    const val HANDLE_BEVEL_TOP_ALPHA: Float = 0.26f
    const val HANDLE_BEVEL_BOTTOM_ARGB: Long = 0xFFFFFDF8L
    const val HANDLE_BEVEL_BOTTOM_ALPHA: Float = 0.68f

    data class BevelEdgeRect(
        val left: Float,
        val top: Float,
        val width: Float,
        val height: Float,
    ) {
        val right: Float get() = left + width
        val bottom: Float get() = top + height
    }

    data class FourEdgeBevelGeometry(
        val top: BevelEdgeRect,
        val left: BevelEdgeRect,
        val bottom: BevelEdgeRect,
        val right: BevelEdgeRect,
    )

    /**
     * 计算四角严格退让、任意两边交集面积恒为 `0` 的四边压槽内微影矩形（单位：px）：
     * - 顶边覆盖 `[0, W] × [0, b]`；
     * - 左边退让顶边，覆盖 `[0, b] × [b, H]`；
     * - 底边退让左边，覆盖 `[b, W] × [H - b, H]`；
     * - 右边退让顶边与底边，覆盖 `[W - b, W] × [b, H - b]`。
     */
    fun computeFourEdgeRects(
        widthPx: Float,
        heightPx: Float,
        bevelPx: Float,
    ): FourEdgeBevelGeometry? {
        if (!widthPx.isFinite() || !heightPx.isFinite() || !bevelPx.isFinite()) return null
        if (widthPx <= 0f || heightPx <= 0f || bevelPx <= 0f) return null
        val b = bevelPx.coerceAtMost(minOf(widthPx, heightPx) * 0.5f)
        val top = BevelEdgeRect(
            left = 0f,
            top = 0f,
            width = widthPx,
            height = b,
        )
        val left = BevelEdgeRect(
            left = 0f,
            top = b,
            width = b,
            height = (heightPx - b).coerceAtLeast(0f),
        )
        val bottom = BevelEdgeRect(
            left = b,
            top = (heightPx - b).coerceAtLeast(0f),
            width = (widthPx - b).coerceAtLeast(0f),
            height = b,
        )
        val right = BevelEdgeRect(
            left = (widthPx - b).coerceAtLeast(0f),
            top = b,
            width = b,
            height = (heightPx - b * 2f).coerceAtLeast(0f),
        )
        return FourEdgeBevelGeometry(
            top = top,
            left = left,
            bottom = bottom,
            right = right,
        )
    }
}

/**
 * 纯测试/预览态覆盖配置（默认 `null` 时生产路径 100% 不变）：
 * 允许在 Robolectric 实渲或 Compose 预览中直接注入授权状态、模拟照片列表、展开分桶条与初始选中项。
 */
data class DarkroomContactSheetPreviewOverride(
    val accessState: DarkroomMediaAccessState = DarkroomMediaAccessState.FULL,
    val photos: List<LocalAlbumPhoto> = emptyList(),
    val initialSelectedUris: List<String> = emptyList(),
    val initialShowBucketBar: Boolean = false,
    val initialSelectedBucket: String? = null,
)

/**
 * 全新洁净架构顶部下拉「选片台」背光灯箱抽屉（100% 离线 3D PBR 烘焙资产 + 零 Canvas）：
 * - 物理载体：`pbr_lightbox_tray.webp`（喷砂阳极铝外框 + 透光乳白亚克力背光漫射灯盘）；
 * - 顶部安全区 `statusBarsPadding()` 避让 + 「选片台」与「N 张」计数 + `PbrPillActionButton` 操作键；
 * - 支持相册分桶筛选、单张秒导、多选批量导入、系统照片选择器及 Android 14+ 部分授权闭环。
 */
@Composable
fun DarkroomContactSheetDrawer(
    sheetFractionAnim: Animatable<Float, AnimationVector1D>,
    importedSourceUris: Set<String>,
    importedPhotoIdsBySourceUri: Map<String, String>,
    tactile: TactileEngine,
    onSelectPhoto: (uri: Uri, dateTakenMillis: Long) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    batchImportProgress: BatchImportProgress? = null,
    onBatchImportPhotos: ((List<LocalAlbumPhoto>) -> Unit)? = null,
    onCancelBatchImport: (() -> Unit)? = null,
    renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
    motionPolicy: ReducedMotionPolicy? = null,
    previewOverride: DarkroomContactSheetPreviewOverride? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val resolvedMotionPolicy = motionPolicy ?: remember(context) {
        ReducedMotionAdaptationSpec.resolveMotionPolicy(
            readDarkroomSystemAnimatorDurationScale(context),
        )
    }
    val isReducedMotion = tactile.reducedMotionEnabled ||
        resolvedMotionPolicy.isReducedMotion ||
        !resolvedMotionPolicy.enableAmbientBreathing

    fun checkAccessState(): DarkroomMediaAccessState {
        if (previewOverride != null) return previewOverride.accessState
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
    var isLoading by remember { mutableStateOf(false) }
    var selectedBucket by remember(previewOverride) { mutableStateOf(previewOverride?.initialSelectedBucket) }
    var showBucketBar by remember(previewOverride) { mutableStateOf(previewOverride?.initialShowBucketBar ?: false) }
    val selectedUris = remember(previewOverride) {
        mutableStateListOf<String>().apply {
            previewOverride?.initialSelectedUris?.let(::addAll)
        }
    }
    var isImportingClosing by remember { mutableStateOf(false) }
    var lockedImportCount by remember { mutableStateOf(0) }

    suspend fun reloadPhotos() {
        if (previewOverride != null) return
        isLoading = true
        try {
            photos = LocalAlbumRepository.loadPhotosPage(context, offset = 0, limit = 240)
        } finally {
            isLoading = false
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        accessState = checkAccessState()
        if (accessState != DarkroomMediaAccessState.DENIED) {
            scope.launch { reloadPhotos() }
        }
    }

    val systemPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 12),
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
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
            onBatchImportPhotos?.invoke(batch)
        }
    }

    LaunchedEffect(accessState) {
        if (accessState != DarkroomMediaAccessState.DENIED) {
            reloadPhotos()
        }
    }

    BackHandler {
        if (selectedUris.isNotEmpty()) {
            selectedUris.clear()
        } else {
            onDismiss()
        }
    }

    val buckets = remember(photos) {
        photos.mapNotNull { it.bucketName.takeIf { name -> name.isNotBlank() } }
            .distinct()
            .take(12)
    }
    val visiblePhotos = remember(photos, selectedBucket) {
        if (selectedBucket == null) photos else photos.filter { it.bucketName == selectedBucket }
    }

    val sheetFraction = sheetFractionAnim.value.coerceIn(0f, ContactSheetDrawerPhysics.FULL_SHEET_FRACTION)
    val scrimAlpha = ContactSheetDrawerPhysics.computeScrimAlpha(sheetFraction)

    // 抽屉完全收起后释放导入锁与已选列表，确保收起动画期间按钮绝不回闪成「关闭 / 系统选图」
    LaunchedEffect(sheetFraction <= 0.01f) {
        if (sheetFraction <= 0.01f && isImportingClosing) {
            isImportingClosing = false
            lockedImportCount = 0
            selectedUris.clear()
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val screenHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        // 统一将顶部状态栏区域并入抽屉容器做整体弹簧平移，彻底根除收起瞬间顶部残留白条穿帮
        val baseFraction = ContactSheetDrawerPhysics.HALF_SHEET_FRACTION
        val resolvedFraction = sheetFraction.coerceAtLeast(baseFraction)
        val trayHeightDp = maxHeight * resolvedFraction
        val trayHeightPx = with(density) { trayHeightDp.toPx() }
        val revealProgress = (sheetFraction / baseFraction).coerceIn(0f, 1f)
        val drawerTranslationYPx = -trayHeightPx * (1f - revealProgress)

        // 外部 28% 柔和暗色层叠遮罩（拉开抽屉与下层画廊纵深层次，轻触收起抽屉）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF1A1612).copy(alpha = scrimAlpha))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { if (!isImportingClosing) onDismiss() },
                ),
        )

        // 顶部锚定细腻磨砂亚克力看片灯箱抽屉（#FCF9F4，展开至 80%）
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(trayHeightDp)
                .graphicsLayer {
                    translationY = drawerTranslationYPx
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            // 1. 离线 3D PBR 烘焙磨砂亚克力看片灯箱托盘外壳
            Image(
                painter = painterResource(id = R.drawable.pbr_lightbox_tray),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )

            // 2. 温润纸感轻盈顶栏与 4 列照片网格（底部预留 24dp 让拖拽拉手完整收进白底抽屉内）
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 24.dp),
            ) {
                // 顶栏（使用 Box 确保「全部照片 ▾」绝对水平居中；左右统一 32dp 轻拟物微凹陶瓷胶囊按钮）
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                ) {
                    // 左侧：与右侧「全部照片 ∨ / 系统选图」完全同款的 32dp 轻拟物微凹陶瓷胶囊按钮
                    val showClearAction = selectedUris.isNotEmpty() || isImportingClosing
                    PbrPillActionButton(
                        onClick = {
                            if (isImportingClosing) return@PbrPillActionButton
                            tactile.haptic(HapticCue.TICK)
                            if (selectedUris.isNotEmpty()) {
                                selectedUris.clear()
                            } else {
                                onDismiss()
                            }
                        },
                        enabled = !isImportingClosing,
                        contentDescription = if (showClearAction) "清除已选照片" else "关闭选片抽屉",
                        height = 32.dp,
                        minWidth = 60.dp,
                        contentPadding = PaddingValues(horizontal = 13.dp),
                        modifier = Modifier.align(Alignment.CenterStart),
                    ) {
                        Text(
                            text = if (showClearAction) "清除" else "关闭",
                            color = Color(0xFF3A3632),
                            fontSize = DarkroomContactSheetTypographySpec.HEADER_ACTION_FONT_SIZE_SP.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = DarkroomContactSheetTypographySpec.CAPSULE_LETTER_SPACING_SP.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(
                                platformStyle = PlatformTextStyle(
                                    includeFontPadding = DarkroomContactSheetTypographySpec.INCLUDE_FONT_PADDING,
                                ),
                            ),
                        )
                    }

                    // 中间：绝对水平居中的温润纸感相册筛选胶囊「全部照片 ▾」
                    PbrPillActionButton(
                        onClick = {
                            tactile.haptic(HapticCue.TICK)
                            if (buckets.isNotEmpty()) {
                                showBucketBar = !showBucketBar
                            }
                        },
                        contentDescription = "切换相册筛选",
                        height = 32.dp,
                        minWidth = 96.dp,
                        isActive = showBucketBar,
                        contentPadding = PaddingValues(horizontal = 13.dp),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .widthIn(max = DarkroomContactSheetTypographySpec.HEADER_BUCKET_MAX_WIDTH_DP.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = selectedBucket ?: "全部照片",
                                color = Color(0xFF3A3632),
                                fontSize = DarkroomContactSheetTypographySpec.HEADER_BUCKET_FONT_SIZE_SP.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = DarkroomContactSheetTypographySpec.CAPSULE_LETTER_SPACING_SP.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(
                                    platformStyle = PlatformTextStyle(
                                        includeFontPadding = DarkroomContactSheetTypographySpec.INCLUDE_FONT_PADDING,
                                    ),
                                ),
                                modifier = Modifier.widthIn(
                                    max = DarkroomContactSheetTypographySpec.HEADER_BUCKET_TEXT_MAX_WIDTH_DP.dp,
                                ),
                            )
                            Icon(
                                imageVector = if (showBucketBar) MuseumVectorIcons.ChevronUp else MuseumVectorIcons.ChevronDown,
                                contentDescription = null,
                                tint = Color(0xFF6E665D),
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }

                    // 右侧：选中态切换为陶土釉面实体胶囊「导入 (N)」，点击后锁定按钮态并平滑 240ms 收起抽屉，绝不提前清空回闪
                    val hasSelection = selectedUris.isNotEmpty() || isImportingClosing
                    val displayImportCount = if (isImportingClosing) lockedImportCount else selectedUris.size
                    if (hasSelection) {
                        val pillShape = RoundedCornerShape(16.dp)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .height(32.dp)
                                .graphicsLayer {
                                    alpha = if (isImportingClosing) {
                                        DarkroomLightboxMaterialSpec.IMPORT_CTA_LOCKED_ALPHA
                                    } else {
                                        1f
                                    }
                                }
                                .darkroomImportCtaContactShadow()
                                .clip(pillShape)
                                .darkroomImportCtaGlazeAndBevel()
                                .clickable(enabled = !isImportingClosing) {
                                    tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.80f)
                                    val orderedChosen = selectedUris.mapNotNull { uri ->
                                        visiblePhotos.firstOrNull { it.contentUri.toString() == uri }
                                    }
                                    if (orderedChosen.isEmpty()) return@clickable
                                    isImportingClosing = true
                                    lockedImportCount = orderedChosen.size
                                    // 先触发平滑 240ms 向上收起动画，同时派发导入回调，收起完成后自动清理选中态
                                    scope.launch {
                                        sheetFractionAnim.animateTo(
                                            targetValue = ContactSheetDrawerPhysics.CLOSED_FRACTION,
                                            animationSpec = tween(
                                                durationMillis = 240,
                                                easing = FastOutSlowInEasing,
                                            ),
                                        )
                                    }
                                    if (orderedChosen.size == 1) {
                                        val single = orderedChosen.first()
                                        onSelectPhoto(Uri.parse(single.contentUri), single.dateTakenMillis)
                                    } else {
                                        if (onBatchImportPhotos != null) {
                                            onBatchImportPhotos(orderedChosen)
                                        } else {
                                            val first = orderedChosen.first()
                                            onSelectPhoto(Uri.parse(first.contentUri), first.dateTakenMillis)
                                        }
                                    }
                                }
                                .padding(horizontal = 13.dp)
                                .semantics {
                                    contentDescription = "导入已选的 $displayImportCount 张照片"
                                    role = Role.Button
                                },
                        ) {
                            Text(
                                text = "导入 ($displayImportCount)",
                                color = Color(0xFFFFFEFB),
                                fontSize = DarkroomContactSheetTypographySpec.HEADER_ACTION_FONT_SIZE_SP.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = DarkroomContactSheetTypographySpec.CAPSULE_LETTER_SPACING_SP.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(
                                    fontFeatureSettings = DarkroomContactSheetTypographySpec.TABULAR_NUMERALS_FEATURE,
                                    platformStyle = PlatformTextStyle(
                                        includeFontPadding = DarkroomContactSheetTypographySpec.INCLUDE_FONT_PADDING,
                                    ),
                                ),
                            )
                        }
                    } else {
                        PbrPillActionButton(
                            onClick = {
                                tactile.haptic(HapticCue.CLICK)
                                systemPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                            contentDescription = "打开系统照片选择器",
                            height = 32.dp,
                            minWidth = 82.dp,
                            contentPadding = PaddingValues(horizontal = 13.dp),
                            modifier = Modifier.align(Alignment.CenterEnd),
                        ) {
                            Text(
                                text = "系统选图",
                                color = Color(0xFF3A3632),
                                fontSize = DarkroomContactSheetTypographySpec.HEADER_ACTION_FONT_SIZE_SP.sp,
                                fontWeight = FontWeight.Medium,
                                letterSpacing = DarkroomContactSheetTypographySpec.CAPSULE_LETTER_SPACING_SP.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(
                                    platformStyle = PlatformTextStyle(
                                        includeFontPadding = DarkroomContactSheetTypographySpec.INCLUDE_FONT_PADDING,
                                    ),
                                ),
                            )
                        }
                    }
                }

                // 批量导入进度条
                if (batchImportProgress != null && batchImportProgress.isRunning) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF2B2723).copy(alpha = 0.07f))
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "正在装裱 ${batchImportProgress.completedCount}/${batchImportProgress.totalCount}",
                            color = Color(0xFF453F37),
                            fontSize = DarkroomContactSheetTypographySpec.BATCH_PROGRESS_FONT_SIZE_SP.sp,
                            letterSpacing = DarkroomContactSheetTypographySpec.CAPSULE_LETTER_SPACING_SP.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(
                                fontFeatureSettings = DarkroomContactSheetTypographySpec.TABULAR_NUMERALS_FEATURE,
                                platformStyle = PlatformTextStyle(
                                    includeFontPadding = DarkroomContactSheetTypographySpec.INCLUDE_FONT_PADDING,
                                ),
                            ),
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (onCancelBatchImport != null) {
                            Text(
                                text = "取消",
                                color = Color(0xFFDF442E),
                                fontSize = DarkroomContactSheetTypographySpec.BATCH_PROGRESS_FONT_SIZE_SP.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = DarkroomContactSheetTypographySpec.CAPSULE_LETTER_SPACING_SP.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(
                                    platformStyle = PlatformTextStyle(
                                        includeFontPadding = DarkroomContactSheetTypographySpec.INCLUDE_FONT_PADDING,
                                    ),
                                ),
                                modifier = Modifier.clickable { onCancelBatchImport() },
                            )
                        }
                    }
                }

                // 可展开相册分桶筛选条
                if (showBucketBar && buckets.isNotEmpty()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        PbrPillActionButton(
                            onClick = {
                                tactile.haptic(HapticCue.TICK)
                                selectedBucket = null
                                showBucketBar = false
                            },
                            contentDescription = "显示全部照片",
                            height = DarkroomContactSheetTypographySpec.BUCKET_CHIP_HEIGHT_DP.dp,
                            minWidth = 54.dp,
                            isActive = selectedBucket == null,
                            contentPadding = PaddingValues(horizontal = 12.dp),
                        ) {
                            Text(
                                text = "全部",
                                color = Color(0xFF2E2822),
                                fontSize = DarkroomContactSheetTypographySpec.BUCKET_CHIP_FONT_SIZE_SP.sp,
                                fontWeight = if (selectedBucket == null) FontWeight.SemiBold else FontWeight.Normal,
                                letterSpacing = DarkroomContactSheetTypographySpec.CAPSULE_LETTER_SPACING_SP.sp,
                                maxLines = DarkroomContactSheetTypographySpec.BUCKET_CHIP_MAX_LINES,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(
                                    platformStyle = PlatformTextStyle(
                                        includeFontPadding = DarkroomContactSheetTypographySpec.INCLUDE_FONT_PADDING,
                                    ),
                                ),
                            )
                        }
                        buckets.forEach { bucket ->
                            val isSelected = selectedBucket == bucket
                            PbrPillActionButton(
                                onClick = {
                                    tactile.haptic(HapticCue.TICK)
                                    selectedBucket = bucket
                                    showBucketBar = false
                                },
                                contentDescription = "筛选相册 $bucket",
                                height = DarkroomContactSheetTypographySpec.BUCKET_CHIP_HEIGHT_DP.dp,
                                minWidth = 56.dp,
                                isActive = isSelected,
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                modifier = Modifier.widthIn(
                                    max = DarkroomContactSheetTypographySpec.BUCKET_CHIP_MAX_WIDTH_DP.dp,
                                ),
                            ) {
                                Text(
                                    text = bucket,
                                    color = Color(0xFF2E2822),
                                    fontSize = DarkroomContactSheetTypographySpec.BUCKET_CHIP_FONT_SIZE_SP.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    letterSpacing = DarkroomContactSheetTypographySpec.CAPSULE_LETTER_SPACING_SP.sp,
                                    maxLines = DarkroomContactSheetTypographySpec.BUCKET_CHIP_MAX_LINES,
                                    overflow = TextOverflow.Ellipsis,
                                    style = TextStyle(
                                        platformStyle = PlatformTextStyle(
                                            includeFontPadding = DarkroomContactSheetTypographySpec.INCLUDE_FONT_PADDING,
                                        ),
                                    ),
                                )
                            }
                        }
                    }
                }

                // 主体：紧凑利落的 4 列照片网格（3dp 间距、6dp 圆角）或权限引导
                if (accessState == DarkroomMediaAccessState.DENIED) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(horizontal = 24.dp),
                        ) {
                            Text(
                                text = DarkroomContactSheetTypographySpec.UNAUTHORIZED_EYEBROW_TEXT,
                                color = Color(0xFF7D7265),
                                fontSize = DarkroomContactSheetTypographySpec.UNAUTHORIZED_EYEBROW_FONT_SIZE_SP.sp,
                                fontFamily = LifeFonts.TechMono,
                                fontWeight = FontWeight.Medium,
                                letterSpacing = DarkroomContactSheetTypographySpec.UNAUTHORIZED_EYEBROW_LETTER_SPACING_SP.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                style = TextStyle(
                                    fontFeatureSettings = DarkroomContactSheetTypographySpec.TABULAR_NUMERALS_FEATURE,
                                    platformStyle = PlatformTextStyle(
                                        includeFontPadding = DarkroomContactSheetTypographySpec.INCLUDE_FONT_PADDING,
                                    ),
                                ),
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = DarkroomContactSheetTypographySpec.UNAUTHORIZED_TITLE_TEXT,
                                color = Color(0xFF2E2822),
                                fontSize = DarkroomContactSheetTypographySpec.UNAUTHORIZED_TITLE_FONT_SIZE_SP.sp,
                                fontFamily = LifeFonts.DisplaySerif,
                                fontWeight = FontWeight.Normal,
                                letterSpacing = DarkroomContactSheetTypographySpec.UNAUTHORIZED_TITLE_LETTER_SPACING_SP.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                style = TextStyle(
                                    platformStyle = PlatformTextStyle(
                                        includeFontPadding = DarkroomContactSheetTypographySpec.INCLUDE_FONT_PADDING,
                                    ),
                                ),
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = DarkroomContactSheetTypographySpec.UNAUTHORIZED_SUBTITLE_TEXT,
                                color = Color(0xFF6B6257),
                                fontSize = DarkroomContactSheetTypographySpec.UNAUTHORIZED_SUBTITLE_FONT_SIZE_SP.sp,
                                lineHeight = DarkroomContactSheetTypographySpec.UNAUTHORIZED_SUBTITLE_LINE_HEIGHT_SP.sp,
                                textAlign = TextAlign.Center,
                                style = TextStyle(
                                    platformStyle = PlatformTextStyle(
                                        includeFontPadding = DarkroomContactSheetTypographySpec.INCLUDE_FONT_PADDING,
                                    ),
                                ),
                            )
                            Spacer(modifier = Modifier.height(18.dp))
                            PbrPillActionButton(
                                onClick = {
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
                                contentDescription = "授权访问相册",
                                height = 40.dp,
                                minWidth = 118.dp,
                            ) {
                                Text(
                                    text = "允许访问相册",
                                    color = Color(0xFF2E2822),
                                    fontSize = DarkroomContactSheetTypographySpec.UNAUTHORIZED_CTA_FONT_SIZE_SP.sp,
                                    fontWeight = FontWeight.Medium,
                                    letterSpacing = DarkroomContactSheetTypographySpec.CAPSULE_LETTER_SPACING_SP.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = TextStyle(
                                        platformStyle = PlatformTextStyle(
                                            includeFontPadding = DarkroomContactSheetTypographySpec.INCLUDE_FONT_PADDING,
                                        ),
                                    ),
                                )
                            }
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clipToBounds(),
                    ) {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(4),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            contentPadding = PaddingValues(bottom = 22.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(
                                items = visiblePhotos,
                                key = { it.contentUri.toString() },
                            ) { photo ->
                                val uriStr = photo.contentUri.toString()
                                val isImported = uriStr in importedSourceUris
                                val selectionIndex = selectedUris.indexOf(uriStr)
                                LightboxPhotoTile(
                                    photo = photo,
                                    isImported = isImported,
                                    selectionOrder = if (selectionIndex >= 0) selectionIndex + 1 else null,
                                    onClick = {
                                        tactile.haptic(HapticCue.TICK)
                                        if (selectionIndex >= 0) {
                                            selectedUris.removeAt(selectionIndex)
                                        } else {
                                            selectedUris.add(uriStr)
                                        }
                                    },
                                    motionPolicy = resolvedMotionPolicy,
                                    isReducedMotion = isReducedMotion,
                                )
                            }
                        }

                        // 底部 22dp 暖奶白透明→实色渐隐边缘，确保第 6 行缩略图清晰同时柔和收口
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(22.dp)
                                .background(
                                    Brush.verticalGradient(
                                        0.0f to Color(0x00F5F1EA),
                                        0.68f to Color(0xCCF5F1EA),
                                        1.0f to Color(0xFFF5F1EA),
                                    ),
                                ),
                        )
                    }
                }

                // 底部精致实体凹槽拖拽拉手（完整收进白底抽屉内部，告别骑跨底边线错位）
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp)
                        .pointerInput(screenHeightPx) {
                            var lastVelocityY = 0f
                            detectVerticalDragGestures(
                                onVerticalDrag = { _, dragAmount ->
                                    lastVelocityY = dragAmount * 60f
                                    val next = (sheetFractionAnim.value + dragAmount / screenHeightPx)
                                        .coerceIn(0f, ContactSheetDrawerPhysics.FULL_SHEET_FRACTION)
                                    scope.launch { sheetFractionAnim.snapTo(next) }
                                },
                                onDragEnd = {
                                    val target = ContactSheetDrawerPhysics.resolveSnapFraction(
                                        currentFraction = sheetFractionAnim.value,
                                        velocityYPxPerSec = lastVelocityY,
                                    )
                                    if (target <= 0.01f) {
                                        onDismiss()
                                    } else {
                                        scope.launch {
                                            sheetFractionAnim.animateTo(
                                                targetValue = target,
                                                animationSpec = ContactSheetDrawerPhysics.DrawerRevealSpring,
                                            )
                                        }
                                    }
                                },
                            )
                        }
                        .semantics {
                            contentDescription = "拖动调节选片抽屉高度或收起"
                            role = Role.Button
                        },
                ) {
                    Box(
                        modifier = Modifier
                            .width(44.dp)
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color(0xFF4F473E).copy(alpha = 0.28f),
                                    0.48f to Color(0xFFDFD7CA),
                                    1.0f to Color(0xFFFFFEFB).copy(alpha = 0.85f),
                                ),
                            )
                            .darkroomGrabHandleRecessedBevel(),
                    )
                }
            }
        }

        // 顶部状态栏安全区暖白不透明固定遮罩：与抽屉顶边向下重叠 2.dp，彻底消除下拉初帧状态栏下方 1px 灰缝
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .zIndex(12f)
                .background(Color(0xFFFCF9F4)),
        ) {
            Spacer(modifier = Modifier.statusBarsPadding())
            Spacer(modifier = Modifier.height(2.dp))
        }
    }
}

private fun readDarkroomSystemAnimatorDurationScale(context: Context): Float =
    runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            ReducedMotionAdaptationSpec.DEFAULT_DURATION_SCALE,
        )
    }.getOrDefault(ReducedMotionAdaptationSpec.DEFAULT_DURATION_SCALE)

private val LightboxTileOuterShape = RoundedCornerShape(6.dp)
private val LightboxTileFrameShape = RoundedCornerShape(4.5.dp)
private val LightboxTileImageShape = RoundedCornerShape(3.5.dp)
private val LightboxWarmPlaceholderBase = Color(0xFFECE5D9)
private val LightboxWarmShimmerPeak = Color(0xFFF7F3EA)
private val LightboxWarmShimmerEdge = Color(0x00F7F3EA)

@Composable
internal fun LightboxPhotoTile(
    photo: LocalAlbumPhoto,
    isImported: Boolean,
    selectionOrder: Int?,
    onClick: () -> Unit,
    motionPolicy: ReducedMotionPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(
        ReducedMotionAdaptationSpec.DEFAULT_DURATION_SCALE,
    ),
    isReducedMotion: Boolean = motionPolicy.isReducedMotion || !motionPolicy.enableAmbientBreathing,
) {
    val context = LocalContext.current
    val isChecked = selectionOrder != null
    var isImageReady by remember(photo.contentUri) { mutableStateOf(false) }
    val selectedScaleState: State<Float> = animateFloatAsState(
        targetValue = if (isChecked) 0.965f else 1f,
        animationSpec = if (isReducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = 0.78f,
                stiffness = 420f,
            )
        },
        label = "lightboxTileSelectScale",
    )
    val badgeAlphaState: State<Float> = animateFloatAsState(
        targetValue = if (isImageReady) 1f else 0f,
        animationSpec = if (isReducedMotion) {
            snap()
        } else {
            tween(durationMillis = 180)
        },
        label = "lightboxTileBadgeAlpha",
    )
    val request = remember(photo.contentUri, isReducedMotion) {
        ImageRequest.Builder(context)
            .data(photo.contentUri)
            .size(256)
            .precision(Precision.INEXACT)
            .crossfade(if (isReducedMotion) 0 else 180)
            .build()
    }
    val shimmerPhaseState: State<Float>? = if (!isImageReady && !isReducedMotion) {
        val shimmerTransition = rememberInfiniteTransition(label = "lightboxWarmShimmer")
        shimmerTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1050, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "lightboxWarmShimmerPhase",
        )
    } else {
        null
    }

    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .graphicsLayer {
                val scale = selectedScaleState.value
                scaleX = scale
                scaleY = scale
            }
            .clip(LightboxTileOuterShape)
            .background(
                when {
                    isChecked -> Color(0xFFFFFEFB)
                    isImageReady -> Color(0xFFEDE7DC)
                    else -> LightboxWarmPlaceholderBase
                },
            )
            .darkroomTileOuterFrame(isChecked = isChecked)
            .clickable(onClick = onClick),
    ) {
        if (!isImageReady) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val shimmerBrush = if (shimmerPhaseState != null) {
                            Brush.horizontalGradient(
                                0.0f to LightboxWarmShimmerEdge,
                                0.5f to LightboxWarmShimmerPeak,
                                1.0f to LightboxWarmShimmerEdge,
                                startX = 0f,
                                endX = size.width.coerceAtLeast(1f),
                            )
                        } else {
                            null
                        }
                        onDrawBehind {
                            drawRect(color = LightboxWarmPlaceholderBase)
                            if (shimmerPhaseState != null && shimmerBrush != null) {
                                val phase = shimmerPhaseState.value
                                val shiftX = (phase - 0.5f) * size.width * 0.5f
                                translate(left = shiftX) {
                                    drawRect(brush = shimmerBrush)
                                }
                            }
                        }
                    },
            )
        }
        // 选中态呈现 1.5dp 暖白拍立得内边框浮起质感
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(if (isChecked) 3.dp else 1.5.dp)
                .clip(LightboxTileFrameShape)
                .background(if (isChecked) Color(0xFFFFFEFB) else Color.Transparent),
        ) {
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onSuccess = { isImageReady = true },
                onError = { isImageReady = true },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (isChecked) 1.5.dp else 0.dp)
                    .clip(LightboxTileImageShape)
                    .darkroomTileMountBevel(),
            )
        }

        if (selectionOrder != null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(5.dp)
                    .size(DarkroomContactSheetTypographySpec.SELECTION_BADGE_SIZE_DP.dp)
                    .graphicsLayer { alpha = badgeAlphaState.value }
                    .darkroomBadgeContactShadow()
                    .clip(CircleShape)
                    .background(Color(0xFFD06040))
                    .border(1.2.dp, Color(0xFFFFFEFB), CircleShape)
                    .darkroomBadgeAnodizedBevel(),
            ) {
                Text(
                    text = selectionOrder.toString(),
                    color = Color(0xFFFFFEFB),
                    fontSize = DarkroomContactSheetTypographySpec.SELECTION_BADGE_FONT_SIZE_SP.sp,
                    fontFamily = LifeFonts.TechMono,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    textAlign = TextAlign.Center,
                    style = TextStyle(
                        fontFeatureSettings = DarkroomContactSheetTypographySpec.TABULAR_NUMERALS_FEATURE,
                        platformStyle = PlatformTextStyle(
                            includeFontPadding = DarkroomContactSheetTypographySpec.INCLUDE_FONT_PADDING,
                        ),
                    ),
                )
            }
        } else if (isImported) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(5.dp)
                    .size(18.dp)
                    .graphicsLayer { alpha = badgeAlphaState.value }
                    .darkroomBadgeContactShadow()
                    .clip(CircleShape)
                    .background(Color(0xCC3A3632))
                    .darkroomBadgeAnodizedBevel(),
            ) {
                Icon(
                    imageVector = MuseumVectorIcons.Check,
                    contentDescription = null,
                    tint = Color(0xFFFFFEFB),
                    modifier = Modifier.size(11.dp),
                )
            }
        }
    }
}

/**
 * 顶栏「导入 (N)」陶土釉面键帽底部 `1.0.dp` 暖褐接触微影（`#2B1C0E @ 0.22f`，`drawWithCache / onDrawBehind` 零重组绘制）。
 */
private fun Modifier.darkroomImportCtaContactShadow(): Modifier =
    drawWithCache {
        val offsetYPx = DarkroomLightboxMaterialSpec.IMPORT_CTA_CONTACT_SHADOW_OFFSET_Y_DP.dp.toPx()
        val radiusPx = size.height * 0.5f
        val shadowColor = Color(DarkroomLightboxMaterialSpec.IMPORT_CTA_CONTACT_SHADOW_ARGB)
            .copy(alpha = DarkroomLightboxMaterialSpec.IMPORT_CTA_CONTACT_SHADOW_ALPHA)
        onDrawBehind {
            drawRoundRect(
                color = shadowColor,
                topLeft = Offset(0f, offsetYPx),
                size = size,
                cornerRadius = CornerRadius(radiusPx, radiusPx),
            )
        }
    }

/**
 * 顶栏「导入 (N)」陶土釉面受光渐变（`#C95D48 → #B85242 → #9E4133`）+ `0.7.dp` 顶亮底暗微倒角描边（`drawWithCache / onDrawWithContent`）。
 */
private fun Modifier.darkroomImportCtaGlazeAndBevel(): Modifier =
    drawWithCache {
        val radiusPx = size.height * 0.5f
        val glazeBrush = Brush.verticalGradient(
            0.0f to Color(DarkroomLightboxMaterialSpec.IMPORT_CTA_GLAZE_TOP_ARGB),
            0.52f to Color(DarkroomLightboxMaterialSpec.IMPORT_CTA_GLAZE_MID_ARGB),
            1.0f to Color(DarkroomLightboxMaterialSpec.IMPORT_CTA_GLAZE_BOTTOM_ARGB),
            startY = 0f,
            endY = size.height.coerceAtLeast(1f),
        )
        val bevelWidthPx = DarkroomLightboxMaterialSpec.IMPORT_CTA_BEVEL_WIDTH_DP.dp.toPx()
        val halfBevel = bevelWidthPx * 0.5f
        val bevelBrush = Brush.verticalGradient(
            0.0f to Color(DarkroomLightboxMaterialSpec.IMPORT_CTA_BEVEL_TOP_ARGB)
                .copy(alpha = DarkroomLightboxMaterialSpec.IMPORT_CTA_BEVEL_TOP_ALPHA),
            1.0f to Color(DarkroomLightboxMaterialSpec.IMPORT_CTA_BEVEL_BOTTOM_ARGB)
                .copy(alpha = DarkroomLightboxMaterialSpec.IMPORT_CTA_BEVEL_BOTTOM_ALPHA),
            startY = 0f,
            endY = size.height.coerceAtLeast(1f),
        )
        val bevelCorner = (radiusPx - halfBevel).coerceAtLeast(0f)
        val bevelStroke = Stroke(width = bevelWidthPx)
        onDrawWithContent {
            drawRoundRect(
                brush = glazeBrush,
                cornerRadius = CornerRadius(radiusPx, radiusPx),
            )
            drawContent()
            drawRoundRect(
                brush = bevelBrush,
                topLeft = Offset(halfBevel, halfBevel),
                size = Size(
                    width = (size.width - bevelWidthPx).coerceAtLeast(0f),
                    height = (size.height - bevelWidthPx).coerceAtLeast(0f),
                ),
                cornerRadius = CornerRadius(bevelCorner, bevelCorner),
                style = bevelStroke,
            )
        }
    }

/**
 * `LightboxPhotoTile` 外框：选中态采用 `1.5.dp` 陶土釉面垂直微倒角（`#E07855 → #C25336 → #A84228`），未选中态保持 `#FDFBF7`。
 */
private fun Modifier.darkroomTileOuterFrame(isChecked: Boolean): Modifier =
    drawWithCache {
        val borderWidthPx = DarkroomLightboxMaterialSpec.TILE_SELECTED_BORDER_WIDTH_DP.dp.toPx()
        val halfBorder = borderWidthPx * 0.5f
        val outerRadiusPx = 6.dp.toPx()
        val insetRadiusPx = (outerRadiusPx - halfBorder).coerceAtLeast(0f)
        val stroke = Stroke(width = borderWidthPx)
        val checkedBrush = if (isChecked) {
            Brush.verticalGradient(
                0.0f to Color(DarkroomLightboxMaterialSpec.TILE_SELECTED_GLAZE_TOP_ARGB),
                0.5f to Color(DarkroomLightboxMaterialSpec.TILE_SELECTED_GLAZE_MID_ARGB),
                1.0f to Color(DarkroomLightboxMaterialSpec.TILE_SELECTED_GLAZE_BOTTOM_ARGB),
                startY = 0f,
                endY = size.height.coerceAtLeast(1f),
            )
        } else {
            null
        }
        val unselectedColor = Color(DarkroomLightboxMaterialSpec.TILE_UNSELECTED_BORDER_ARGB)
        onDrawWithContent {
            drawContent()
            val insetSize = Size(
                width = (size.width - borderWidthPx).coerceAtLeast(0f),
                height = (size.height - borderWidthPx).coerceAtLeast(0f),
            )
            if (checkedBrush != null) {
                drawRoundRect(
                    brush = checkedBrush,
                    topLeft = Offset(halfBorder, halfBorder),
                    size = insetSize,
                    cornerRadius = CornerRadius(insetRadiusPx, insetRadiusPx),
                    style = stroke,
                )
            } else {
                drawRoundRect(
                    color = unselectedColor,
                    topLeft = Offset(halfBorder, halfBorder),
                    size = insetSize,
                    cornerRadius = CornerRadius(insetRadiusPx, insetRadiusPx),
                    style = stroke,
                )
            }
        }
    }

/**
 * `LightboxPhotoTile` 照片区 `0.65.dp` 四边零叠暗压槽内微影（顶/左 `#2C1E12 @ 0.14f`，底/右 `#FFFDF8 @ 0.42f`）。
 */
private fun Modifier.darkroomTileMountBevel(): Modifier =
    drawWithCache {
        val bevelPx = DarkroomLightboxMaterialSpec.TILE_MOUNT_BEVEL_WIDTH_DP.dp.toPx()
        val geometry = DarkroomLightboxMaterialSpec.computeFourEdgeRects(
            widthPx = size.width,
            heightPx = size.height,
            bevelPx = bevelPx,
        )
        val topLeftShadowColor = Color(DarkroomLightboxMaterialSpec.TILE_MOUNT_TOP_LEFT_SHADOW_ARGB)
            .copy(alpha = DarkroomLightboxMaterialSpec.TILE_MOUNT_TOP_LEFT_SHADOW_ALPHA)
        val bottomRightHighlightColor = Color(DarkroomLightboxMaterialSpec.TILE_MOUNT_BOTTOM_RIGHT_HIGHLIGHT_ARGB)
            .copy(alpha = DarkroomLightboxMaterialSpec.TILE_MOUNT_BOTTOM_RIGHT_HIGHLIGHT_ALPHA)
        onDrawWithContent {
            drawContent()
            if (geometry != null) {
                drawRect(
                    color = topLeftShadowColor,
                    topLeft = Offset(geometry.top.left, geometry.top.top),
                    size = Size(geometry.top.width, geometry.top.height),
                )
                drawRect(
                    color = topLeftShadowColor,
                    topLeft = Offset(geometry.left.left, geometry.left.top),
                    size = Size(geometry.left.width, geometry.left.height),
                )
                drawRect(
                    color = bottomRightHighlightColor,
                    topLeft = Offset(geometry.bottom.left, geometry.bottom.top),
                    size = Size(geometry.bottom.width, geometry.bottom.height),
                )
                drawRect(
                    color = bottomRightHighlightColor,
                    topLeft = Offset(geometry.right.left, geometry.right.top),
                    size = Size(geometry.right.width, geometry.right.height),
                )
            }
        }
    }

/**
 * 选中序号章与已导入勾选章底部 `0.8.dp` 暖褐接触底影（`#2B1C0E @ 0.32f`，`drawWithCache / onDrawBehind` 零重组绘制）。
 */
private fun Modifier.darkroomBadgeContactShadow(): Modifier =
    drawWithCache {
        val offsetYPx = DarkroomLightboxMaterialSpec.BADGE_CONTACT_SHADOW_OFFSET_Y_DP.dp.toPx()
        val shadowRadius = (size.minDimension * DarkroomLightboxMaterialSpec.BADGE_CONTACT_SHADOW_RADIUS_SCALE)
            .coerceAtLeast(1f)
        val shadowCenter = Offset(size.width * 0.5f, size.height * 0.5f + offsetYPx)
        val shadowColor = Color(DarkroomLightboxMaterialSpec.BADGE_CONTACT_SHADOW_ARGB)
        val shadowBrush = Brush.radialGradient(
            0.0f to shadowColor.copy(alpha = DarkroomLightboxMaterialSpec.BADGE_CONTACT_SHADOW_ALPHA),
            0.62f to shadowColor.copy(alpha = DarkroomLightboxMaterialSpec.BADGE_CONTACT_SHADOW_ALPHA * 0.55f),
            1.0f to Color.Transparent,
            center = shadowCenter,
            radius = shadowRadius,
        )
        onDrawBehind {
            drawCircle(
                brush = shadowBrush,
                radius = shadowRadius,
                center = shadowCenter,
            )
        }
    }

/**
 * 选中序号章与已导入勾选章 `0.6.dp` 阳极氧化微倒角（顶 `#FFFFFF @ 0.30f` → 底 `#000000 @ 0.40f`）。
 */
private fun Modifier.darkroomBadgeAnodizedBevel(): Modifier =
    drawWithCache {
        val bevelWidthPx = DarkroomLightboxMaterialSpec.BADGE_BEVEL_WIDTH_DP.dp.toPx()
        val radius = (size.minDimension * 0.5f - bevelWidthPx * 0.5f).coerceAtLeast(0f)
        val bevelBrush = Brush.verticalGradient(
            0.0f to Color(DarkroomLightboxMaterialSpec.BADGE_BEVEL_TOP_ARGB)
                .copy(alpha = DarkroomLightboxMaterialSpec.BADGE_BEVEL_TOP_ALPHA),
            1.0f to Color(DarkroomLightboxMaterialSpec.BADGE_BEVEL_BOTTOM_ARGB)
                .copy(alpha = DarkroomLightboxMaterialSpec.BADGE_BEVEL_BOTTOM_ALPHA),
            startY = 0f,
            endY = size.height.coerceAtLeast(1f),
        )
        val stroke = Stroke(width = bevelWidthPx)
        onDrawWithContent {
            drawContent()
            if (radius > 0f) {
                drawCircle(
                    brush = bevelBrush,
                    radius = radius,
                    center = Offset(size.width * 0.5f, size.height * 0.5f),
                    style = stroke,
                )
            }
        }
    }

/**
 * 底部 `44×5.dp` 凹刻拉手 `0.6.dp` 垂直凹槽倒角（上沿 `#4F473E @ 0.26f` 凹口暗影 → 下沿 `#FFFDF8 @ 0.68f` 下唇受光）。
 */
private fun Modifier.darkroomGrabHandleRecessedBevel(): Modifier =
    drawWithCache {
        val bevelWidthPx = DarkroomLightboxMaterialSpec.HANDLE_BEVEL_WIDTH_DP.dp.toPx()
        val halfBevel = bevelWidthPx * 0.5f
        val cornerRadius = (size.height * 0.5f - halfBevel).coerceAtLeast(0f)
        val bevelBrush = Brush.verticalGradient(
            0.0f to Color(DarkroomLightboxMaterialSpec.HANDLE_BEVEL_TOP_ARGB)
                .copy(alpha = DarkroomLightboxMaterialSpec.HANDLE_BEVEL_TOP_ALPHA),
            1.0f to Color(DarkroomLightboxMaterialSpec.HANDLE_BEVEL_BOTTOM_ARGB)
                .copy(alpha = DarkroomLightboxMaterialSpec.HANDLE_BEVEL_BOTTOM_ALPHA),
            startY = 0f,
            endY = size.height.coerceAtLeast(1f),
        )
        val stroke = Stroke(width = bevelWidthPx)
        onDrawWithContent {
            drawContent()
            drawRoundRect(
                brush = bevelBrush,
                topLeft = Offset(halfBevel, halfBevel),
                size = Size(
                    width = (size.width - bevelWidthPx).coerceAtLeast(0f),
                    height = (size.height - bevelWidthPx).coerceAtLeast(0f),
                ),
                cornerRadius = CornerRadius(cornerRadius, cornerRadius),
                style = stroke,
            )
        }
    }
