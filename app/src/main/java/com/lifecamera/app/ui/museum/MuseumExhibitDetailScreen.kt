package com.lifecamera.app.ui.museum

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.PhotoExifContract
import com.lifecamera.app.data.PhotoExifSnapshot
import com.lifecamera.app.data.PhotoExportOutcome
import com.lifecamera.app.data.PhotoRarity
import com.lifecamera.app.data.PhotoRating
import com.lifecamera.app.data.PhotoStorage
import com.lifecamera.app.shaders.starlightHeadlinerBackground
import com.lifecamera.app.ui.accessibility.AccessibilitySemanticsContract
import com.lifecamera.app.ui.exhibit.ExhibitPagerAction
import com.lifecamera.app.ui.exhibit.ExhibitPagerGestureContract
import com.lifecamera.app.ui.layout.EdgeToEdgeInsetsContract
import com.lifecamera.app.ui.theme.ContrastTypographyContract
import com.lifecamera.app.ui.theme.LifeFonts
import com.lifecamera.app.ui.theme.MuseumTypographyTokens
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin

private val GalleryPaperBg = Color(0xFF010103)
private val GalleryCardSurface = Color(0xFF08090C)
private val GalleryFrostedTop = Color(0xFF12141B)
private val GalleryFrostedBottom = Color(0xFF07080C)
private val GalleryCoolMetalRim = Color(0xFFDCE4F2)
private val GalleryHairline = Color(0xFF1F2128)
private val InkTitle = ContrastTypographyContract.GalleryTextPrimary
private val InkBody = ContrastTypographyContract.GalleryTextBody
private val InkMuted = ContrastTypographyContract.GalleryTextSecondary
private val InkPlaceholder = ContrastTypographyContract.GalleryTextMuted
private val AccentSunOrange = Color(0xFFFF6B3D)
private val AccentSoftMint = Color(0xFF4BE3C1)
private val AccentMistBlue = Color(0xFF7FB2E5)
private val AccentSakuraPink = Color(0xFFF2A2B4)

/**
 * 详情页 3 款星夜质感画框/卡纸氛围色（星夜胡桃木 / 极简冷白卡纸 / 月光薄荷）：
 * 同时联动 3D 画框材质、卡纸纸面色温、星空柔雾洗色与画册胶片色带，
 * 让每张照片都在深邃星空暗幕下呈现高定美术馆展陈质感。
 */
enum class ExhibitMatTheme(
    val key: String,
    val displayLabel: String,
    val materialLabel: String,
    val frameStyle: MuseumFrameStyle,
    val swatchColor: Color,
    val matTint: Color,
    val matWarmth: Float,
    val pageTint: Color,
    val ribbonColors: List<Color>,
) {
    CREAM_OAK(
        key = MemoryRecord.MAT_THEME_CREAM_OAK,
        displayLabel = "星夜胡桃木",
        materialLabel = "黑胡桃实木",
        frameStyle = MuseumFrameStyle.WALNUT,
        swatchColor = Color(0xFF8C6440),
        matTint = Color(0xFF161417),
        matWarmth = 0.08f,
        pageTint = Color(0xFF080709),
        ribbonColors = listOf(Color(0xFFFF6B3D), Color(0xFFFFE4A8), Color(0xFFF2A2B4)),
    ),
    PURE_MINIMAL(
        key = MemoryRecord.MAT_THEME_PURE_MINIMAL,
        displayLabel = "极简冷白卡纸",
        materialLabel = "哑光黑曜石",
        frameStyle = MuseumFrameStyle.MATTE_EBONY,
        swatchColor = Color(0xFF2B2D34),
        matTint = Color(0xFFF2F5FA),
        matWarmth = 0.0f,
        pageTint = Color(0xFF050507),
        ribbonColors = listOf(Color(0xFFCFE4FF), Color(0xFF7FB2E5), Color(0xFF4BE3C1)),
    ),
    MINT_SALT(
        key = MemoryRecord.MAT_THEME_MINT_SALT,
        displayLabel = "月光薄荷",
        materialLabel = "拉丝香槟青铜",
        frameStyle = MuseumFrameStyle.BRUSHED_BRONZE,
        swatchColor = Color(0xFFBAA68A),
        matTint = Color(0xFF10191B),
        matWarmth = -0.02f,
        pageTint = Color(0xFF040809),
        ribbonColors = listOf(Color(0xFF4BE3C1), Color(0xFFCFE4FF), Color(0xFFFFE4A8)),
    );

    companion object {
        fun resolve(key: String?, fallbackFrame: MuseumFrameStyle): ExhibitMatTheme {
            val normalized = key?.trim().orEmpty()
            entries.firstOrNull { it.key == normalized }?.let { return it }
            return when (fallbackFrame) {
                MuseumFrameStyle.WALNUT -> CREAM_OAK
                MuseumFrameStyle.MATTE_EBONY -> PURE_MINIMAL
                MuseumFrameStyle.BRUSHED_BRONZE -> MINT_SALT
            }
        }

        fun fromFrameStyleKey(frameStyleKey: String?): ExhibitMatTheme? {
            return when (frameStyleKey?.trim()?.uppercase(Locale.US)) {
                MemoryRecord.FRAME_STYLE_WALNUT -> CREAM_OAK
                MemoryRecord.FRAME_STYLE_MATTE_EBONY -> PURE_MINIMAL
                MemoryRecord.FRAME_STYLE_BRUSHED_BRONZE -> MINT_SALT
                else -> null
            }
        }

        fun resolveForRecord(record: MemoryRecord, fallbackFrame: MuseumFrameStyle): ExhibitMatTheme {
            fromFrameStyleKey(record.frameStyle)?.let { return it }
            return resolve(record.matTheme, fallbackFrame)
        }
    }
}

/**
 * 日韩画册横版/竖版杂志版式与胶片信息排版纯函数工具集（便于单元测试覆盖）。
 */
object VerticalCuratorialLayout {

    /**
     * 中文竖排行首禁则标点集（避头尾：不得出现在新列首位，自动吸附至上一列末尾）。
     */
    private val LINE_START_PROHIBITED: Set<Char> = setOf(
        '，', '。', '、', '；', '：', '！', '？', '》', '」', '』', '】', '）', '”', '’',
        ',', '.', ';', ':', '!', '?', ')',
        '︐', '︒', '︑', '︔', '︓', '︕', '︖', '︾', '﹂', '﹄', '︼', '︶',
    )

    /**
     * 需要施加右上光学偏移的竖排标点字形集。
     */
    private val TOP_RIGHT_OPTICAL_PUNCTUATION: Set<Char> = setOf(
        '︐', '︒', '︑', '︔', '︓', '︕', '︖', '，', '。', '、', '；', '：', '！', '？',
    )

    /**
     * 将任意展馆手记文本按「自上而下、从右向左」的竖排阅读流切分为若干列，
     * 并遵循中文行首禁则（避头尾，将 `，。、；：！？》」』】）` 自动吸附至上一列末尾）。
     * 返回列表中索引 0 为最右侧首列，依次向左递增。
     */
    fun splitColumns(text: String, maxCharsPerColumn: Int = 12): List<List<String>> {
        val safeLimit = maxCharsPerColumn.coerceAtLeast(1)
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n').trim()
        if (normalized.isEmpty()) return emptyList()

        val result = mutableListOf<List<String>>()
        val paragraphs = normalized.split('\n')
        for (paragraph in paragraphs) {
            val trimmed = paragraph.trim()
            if (trimmed.isEmpty()) continue
            val mappedChars = trimmed.map { mapVerticalPunctuation(it) }
            var index = 0
            while (index < mappedChars.size) {
                var end = (index + safeLimit).coerceAtMost(mappedChars.size)
                // 行首禁则：若下一列首位为禁则标点，将其吸附至当前列末尾（处理连续禁则标点如 `。”`）
                while (end < mappedChars.size && mappedChars[end] in LINE_START_PROHIBITED) {
                    end++
                }
                result.add(mappedChars.subList(index, end).map { it.toString() })
                index = end
            }
        }
        return result
    }

    /**
     * 将常见横排标点映射为优雅的竖排标点字形（覆盖 `，。、；：！？“”‘’（）《》【】「」『』—…`）。
     */
    fun mapVerticalPunctuation(ch: Char): Char = when (ch) {
        '，' -> '︐'
        '。' -> '︒'
        '、' -> '︑'
        '；' -> '︔'
        '：' -> '︓'
        '！' -> '︕'
        '？' -> '︖'
        '“' -> '﹁'
        '”' -> '﹂'
        '‘' -> '﹃'
        '’' -> '﹄'
        '（', '(' -> '︵'
        '）', ')' -> '︶'
        '《' -> '︽'
        '》' -> '︾'
        '【' -> '︻'
        '】' -> '︼'
        '—', '-' -> '︱'
        '…' -> '︙'
        '「' -> '﹁'
        '」' -> '﹂'
        '『' -> '﹃'
        '』' -> '﹄'
        else -> ch
    }

    /**
     * 判断字符在竖排渲染中是否需要右上光学微偏移。
     */
    fun needsTopRightOpticalOffset(glyph: String): Boolean =
        glyph.length == 1 && glyph[0] in TOP_RIGHT_OPTICAL_PUNCTUATION

    /**
     * 生成现代胶片画册编号行（如 `NO.01 · 2026.12.29 · 35MM`）。
     */
    fun formatPlateHeader(exhibitNumber: Int, stampText: String, timestampMillis: Long): String {
        val plateNo = exhibitNumber.coerceAtLeast(1).toString().padStart(2, '0')
        val meta = stampText.trim().ifEmpty {
            val dateStr = SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date(timestampMillis))
            "$dateStr · 35MM"
        }
        return "NO.$plateNo · $meta"
    }

    /**
     * 生成清爽现代的竖排杂志日期/印记标签：
     * - 若用户填写了自定义中文印记，完整保留（不粗暴截断）；
     * - 若为默认 ASCII 拍摄钢印或空值，提取现代数字日期（如 `2026.12.29`），干净利落不冗长。
     */
    fun formatVerticalColophon(stampText: String, timestampMillis: Long): String {
        val custom = stampText.trim()
        val hasCjk = custom.any { ch ->
            ch in '\u4E00'..'\u9FFF' || ch in '\u3400'..'\u4DBF'
        }
        if (hasCjk) {
            return custom
        }
        return SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date(timestampMillis))
    }

    /**
     * 生成竖版「首尔咖啡馆明信片」左下角胶片贴纸日期与焦段文案（如 `2026.12.29 · 35MM`）。
     * 若用户填写了自定义中文印记则原样保留，不额外拼接英文焦段。
     */
    fun formatPostcardStamp(colophon: String, focalLengthLabel: String = "35MM"): String {
        val trimmed = colophon.trim()
        if (trimmed.isEmpty()) return focalLengthLabel
        val hasCjk = trimmed.any { ch ->
            ch in '\u4E00'..'\u9FFF' || ch in '\u3400'..'\u4DBF'
        }
        return if (hasCjk || trimmed.contains(focalLengthLabel, ignoreCase = true)) {
            trimmed
        } else {
            "$trimmed · $focalLengthLabel"
        }
    }
}

/**
 * 日韩小清新画册与摄影展详情页（支持 Shared Element Transition 无缝物理飞跃、横/竖双版式现代杂志排版与清爽就地编辑）：
 * - 整体材质：清透日光奶油白艺术画册底色 + 纯净奶白卡片 + 淡雅多巴胺微色块点缀
 * - 顶部极简工具栏：左「展厅 / 取消」· 中「横排 / 竖排」清爽胶囊切换 · 右「编辑 / 完成」
 * - 横排模式（HORIZONTAL）：首尔/东京独立摄影展画册内页，呼吸感留白 + 清爽现代字体 + 7 格极细稀有度评级标尺
 * - 竖排模式（VERTICAL）：日韩小众杂志竖排内页，自上而下、从右向左，干净留白 + 现代胶片日期角标
 * - 就地编辑态：无弹窗、无刺眼蓝色系统下划线，清爽卡片内流畅编辑，`VELVET_LATCH` 触感落盘
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun MuseumExhibitDetailScreen(
    record: MemoryRecord,
    exhibitNumber: Int,
    frameStyle: MuseumFrameStyle,
    tactile: TactileEngine,
    tiltX: Float,
    tiltY: Float,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onSaveRecord: (MemoryRecord) -> Unit,
    onDeleteRecord: ((MemoryRecord) -> Unit)? = null,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    totalExhibitCount: Int = 1,
    onNavigateExhibit: ((Int) -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val scrollState = rememberScrollState()
    val navBarBottomDp = with(density) { WindowInsets.navigationBars.getBottom(this).toDp().value }
    val imeBottomDp = with(density) { WindowInsets.ime.getBottom(this).toDp().value }
    val safeArea = EdgeToEdgeInsetsContract.computeSafeAreaInsetsDp(
        statusBarTopDp = with(density) { WindowInsets.statusBars.getTop(this).toDp().value },
        displayCutoutTopDp = with(density) { WindowInsets.displayCutout.getTop(this).toDp().value },
        navigationBarBottomDp = navBarBottomDp,
        imeBottomDp = 0f,
        cutoutStartDp = with(density) { WindowInsets.displayCutout.getLeft(this, layoutDirection).toDp().value },
        cutoutEndDp = with(density) { WindowInsets.displayCutout.getRight(this, layoutDirection).toDp().value },
    )
    // 合并 navBar 与 ime 取最大值（由 windowInsetsPadding 消费基础安全区后接 imePadding()，杜绝双倍垫高）
    val mergedBottomSafeDp = EdgeToEdgeInsetsContract.computeSafeBottomInsetDp(
        navigationBarBottomDp = navBarBottomDp,
        imeBottomDp = imeBottomDp,
    )
    val safeBarAndCutoutInsets = WindowInsets(
        left = safeArea.startDp.dp,
        top = safeArea.topDp.dp,
        right = safeArea.endDp.dp,
        bottom = if (imeBottomDp > navBarBottomDp) {
            (mergedBottomSafeDp - imeBottomDp).coerceAtLeast(0f).dp
        } else {
            safeArea.bottomDp.dp
        },
    )

    var isEditing by remember(record.id) { mutableStateOf(false) }
    var draftTitle by remember(record.id) { mutableStateOf(record.title) }
    var draftNote by remember(record.id) { mutableStateOf(record.note) }
    var draftStamp by remember(record.id) {
        mutableStateOf(
            record.stampText.ifBlank {
                SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date(record.timestampMillis))
            }
        )
    }
    var currentLayout by remember(record.id) {
        mutableStateOf(
            if (record.editorialLayout == MemoryRecord.EDITORIAL_LAYOUT_VERTICAL) {
                MemoryRecord.EDITORIAL_LAYOUT_VERTICAL
            } else {
                MemoryRecord.EDITORIAL_LAYOUT_HORIZONTAL
            }
        )
    }
    var currentMatTheme by remember(record.id, frameStyle) {
        mutableStateOf(ExhibitMatTheme.resolveForRecord(record, frameStyle))
    }

    // 异步非阻塞加载真实光学 EXIF 参数快照（Dispatchers.IO + runSuspendCatching，零阻塞共享元素 120fps 入场）
    var exifSnapshot by remember(record.id, record.photoPath) {
        mutableStateOf<PhotoExifSnapshot?>(null)
    }
    LaunchedEffect(record.id, record.photoPath) {
        exifSnapshot = PhotoStorage.readPhotoExifSnapshot(record.photoPath)
    }

    // 光学放大镜状态（双指捏合 1.0×~3.5× + 双击触点锚点 1.0×↔2.25× + 边界钳位平移）
    val loupeScale = remember(record.id) { Animatable(ExhibitLoupeContract.MIN_SCALE) }
    val loupeOffsetX = remember(record.id) { Animatable(0f) }
    val loupeOffsetY = remember(record.id) { Animatable(0f) }
    var artworkSizePx by remember(record.id) { mutableStateOf(IntSize.Zero) }
    val isLoupeZoomed = loupeScale.value > ExhibitLoupeContract.ZOOM_ACTIVE_THRESHOLD

    // 顶部下拉弹性退回画廊物理状态（仅未放大、非编辑且滚动归顶时激活）
    val pullDismissDragPx = remember(record.id) { Animatable(0f) }
    val dismissThresholdPx = with(density) { ExhibitLoupeContract.DEFAULT_DISMISS_THRESHOLD_DP.dp.toPx() }
    val pullDismissFeedback = ExhibitLoupeContract.computePullToDismissFeedback(
        dragDownPx = pullDismissDragPx.value,
        thresholdPx = dismissThresholdPx,
        isZoomed = isLoupeZoomed || isEditing,
        isAtScrollTop = scrollState.value == 0,
    )

    // 展品详情页横向滑屏切页物理状态（与 ExhibitLoupeContract 严格零冲突仲裁）
    val safeTotalExhibitCount = totalExhibitCount.coerceAtLeast(1)
    val currentExhibitIndex = (exhibitNumber - 1).coerceIn(0, safeTotalExhibitCount - 1)
    val pagerOffsetPx = remember { Animatable(0f) }
    var pagerViewportWidthPx by remember { mutableFloatStateOf(1080f) }
    var isPagerEdgeDamped by remember { mutableStateOf(false) }
    var isPagerDragging by remember { mutableStateOf(false) }
    var pagerSettleJob by remember { mutableStateOf<Job?>(null) }

    // 切换至相邻展品时自动复位滚动位置与下拉偏移（loupeScale/Offset 已按 record.id 自动复位至 1f）
    LaunchedEffect(record.id) {
        scrollState.scrollTo(0)
        pullDismissDragPx.snapTo(0f)
    }

    fun navigateToAdjacentExhibit(targetIndex: Int, entryDirectionSign: Float) {
        val navigate = onNavigateExhibit ?: return
        val clampedTarget = targetIndex.coerceIn(0, safeTotalExhibitCount - 1)
        if (clampedTarget == currentExhibitIndex) return
        tactile.playDeckCardDetent()
        navigate(clampedTarget)
        pagerSettleJob?.cancel()
        isPagerEdgeDamped = false
        pagerSettleJob = scope.launch {
            val startOffset = (entryDirectionSign * pagerViewportWidthPx * 0.24f)
                .coerceIn(-pagerViewportWidthPx * 0.32f, pagerViewportWidthPx * 0.32f)
            pagerOffsetPx.snapTo(startOffset)
            pagerOffsetPx.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.84f, stiffness = 380f),
            )
        }
    }

    val pagerSwipeFeedback = ExhibitPagerGestureContract.computeTransitionMotion(
        offsetPx = pagerOffsetPx.value,
        viewportWidthPx = pagerViewportWidthPx,
        isEdgeDamped = isPagerEdgeDamped,
    )

    // 保存与相册导出物理弹簧微反馈（纯 graphicsLayer，零 fadeIn/fadeOut/Crossfade）
    val savedToastProgress = remember(record.id) { Animatable(0f) }
    var toastMessage by remember(record.id) { mutableStateOf("已收进画册") }
    var toastIsError by remember(record.id) { mutableStateOf(false) }
    var toastJob by remember(record.id) { mutableStateOf<Job?>(null) }
    var isExportingToGallery by remember(record.id) { mutableStateOf(false) }
    var isPreparingShare by remember(record.id) { mutableStateOf(false) }

    fun showSpringFeedbackToast(message: String, isError: Boolean = false) {
        toastMessage = message
        toastIsError = isError
        toastJob?.cancel()
        toastJob = scope.launch {
            savedToastProgress.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = 460f))
            delay(1350L)
            savedToastProgress.animateTo(0f, spring(dampingRatio = 0.88f, stiffness = 360f))
        }
    }

    fun handleSaveToGallery() {
        if (isExportingToGallery) return
        isExportingToGallery = true
        scope.launch {
            val outcome = try {
                PhotoStorage.exportPhotoToSystemGallery(
                    context = context,
                    sourcePath = record.photoPath,
                    recordId = record.id,
                    capturedAtMillis = record.timestampMillis,
                )
            } finally {
                isExportingToGallery = false
            }
            when (outcome) {
                is PhotoExportOutcome.SavedToGallery -> {
                    tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.80f)
                    showSpringFeedbackToast("已存进相册", isError = false)
                }
                is PhotoExportOutcome.Failed -> {
                    tactile.haptic(HapticCue.TICK)
                    showSpringFeedbackToast(outcome.userMessage, isError = true)
                }
                is PhotoExportOutcome.ShareReady -> Unit
            }
        }
    }

    fun handleSharePhoto() {
        if (isPreparingShare) return
        isPreparingShare = true
        scope.launch {
            val shareUri = try {
                PhotoStorage.createShareablePhotoUri(
                    context = context,
                    sourcePath = record.photoPath,
                )
            } finally {
                isPreparingShare = false
            }
            if (shareUri == null) {
                tactile.haptic(HapticCue.TICK)
                showSpringFeedbackToast("原图暂时找不到了", isError = true)
                return@launch
            }
            tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.TICK, volume = 0.74f)
            val chooserIntent = PhotoStorage.createPhotoShareChooserIntent(
                shareUri = shareUri,
                chooserTitle = "分享原图",
            )
            val launched = runCatching { context.startActivity(chooserIntent) }.isSuccess
            if (!launched) {
                showSpringFeedbackToast("暂时打不开分享面板", isError = true)
            }
        }
    }

    fun animateLoupeTo(target: ExhibitLoupeState) {
        val loupeSpring = spring<Float>(dampingRatio = 0.84f, stiffness = 390f)
        scope.launch { loupeScale.animateTo(target.scale, loupeSpring) }
        scope.launch { loupeOffsetX.animateTo(target.offsetX, loupeSpring) }
        scope.launch { loupeOffsetY.animateTo(target.offsetY, loupeSpring) }
    }

    fun resetLoupe() {
        animateLoupeTo(ExhibitLoupeState(ExhibitLoupeContract.MIN_SCALE, 0f, 0f))
    }

    // 进入编辑态时自动退出放大检视与下拉退回偏移，避免键盘与手势冲突
    LaunchedEffect(isEditing) {
        if (isEditing) {
            resetLoupe()
            pullDismissDragPx.snapTo(0f)
        }
    }

    // 当外部持久化记录刷新时，在非编辑态同步草稿状态
    LaunchedEffect(
        record.title,
        record.note,
        record.stampText,
        record.editorialLayout,
        record.matTheme,
        record.frameStyle,
        isEditing,
    ) {
        if (!isEditing) {
            draftTitle = record.title
            draftNote = record.note
            draftStamp = record.stampText.ifBlank {
                SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date(record.timestampMillis))
            }
            currentLayout = if (record.editorialLayout == MemoryRecord.EDITORIAL_LAYOUT_VERTICAL) {
                MemoryRecord.EDITORIAL_LAYOUT_VERTICAL
            } else {
                MemoryRecord.EDITORIAL_LAYOUT_HORIZONTAL
            }
            currentMatTheme = ExhibitMatTheme.resolveForRecord(record, frameStyle)
        }
    }

    fun commitEdits() {
        val updated = record.copy(
            title = draftTitle.trim(),
            note = draftNote.trim(),
            stampText = draftStamp.trim(),
            editorialLayout = currentLayout,
            matTheme = currentMatTheme.key,
            frameStyle = currentMatTheme.frameStyle.name,
        )
        onSaveRecord(updated)
        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.82f)
        isEditing = false
        showSpringFeedbackToast("已收进画册", isError = false)
    }

    fun switchEditorialLayout(nextLayout: String) {
        if (currentLayout == nextLayout) return
        tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.72f)
        currentLayout = nextLayout
        if (!isEditing) {
            onSaveRecord(record.copy(editorialLayout = nextLayout))
        }
    }

    fun switchMatTheme(nextTheme: ExhibitMatTheme) {
        if (currentMatTheme == nextTheme) return
        tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.76f)
        currentMatTheme = nextTheme
        if (!isEditing) {
            onSaveRecord(
                record.copy(
                    matTheme = nextTheme.key,
                    frameStyle = nextTheme.frameStyle.name,
                ),
            )
        }
    }

    fun cancelEdits() {
        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.TICK, volume = 0.65f)
        draftTitle = record.title
        draftNote = record.note
        draftStamp = record.stampText.ifBlank {
            SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date(record.timestampMillis))
        }
        currentLayout = if (record.editorialLayout == MemoryRecord.EDITORIAL_LAYOUT_VERTICAL) {
            MemoryRecord.EDITORIAL_LAYOUT_VERTICAL
        } else {
            MemoryRecord.EDITORIAL_LAYOUT_HORIZONTAL
        }
        currentMatTheme = ExhibitMatTheme.resolveForRecord(record, frameStyle)
        isEditing = false
    }

    // 系统返回键逐级回退：编辑态先取消编辑，放大检视态先复位 1.0×，再由宿主平滑飞回展墙原位
    BackHandler(enabled = isEditing || isLoupeZoomed) {
        when {
            isEditing -> cancelEdits()
            isLoupeZoomed -> {
                tactile.haptic(HapticCue.TICK)
                resetLoupe()
            }
        }
    }

    // 顶部下拉弹性退回画廊嵌套滚动仲裁（仅未放大、非编辑且滚动归顶时承接下拉）
    val pullDismissNestedScroll = remember(record.id, dismissThresholdPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                if (isLoupeZoomed || isEditing) {
                    if (pullDismissDragPx.value > 0f) {
                        scope.launch { pullDismissDragPx.snapTo(0f) }
                    }
                    return Offset.Zero
                }
                // 已经处于下拉退回状态时，手指上滑先平滑回收下拉偏移再滚动列表
                if (pullDismissDragPx.value > 0f && available.y < 0f) {
                    val next = (pullDismissDragPx.value + available.y).coerceAtLeast(0f)
                    val consumedY = next - pullDismissDragPx.value
                    scope.launch { pullDismissDragPx.snapTo(next) }
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                if (isLoupeZoomed || isEditing || scrollState.value != 0) return Offset.Zero
                if (available.y > 0f) {
                    val next = (pullDismissDragPx.value + available.y).coerceAtLeast(0f)
                    scope.launch { pullDismissDragPx.snapTo(next) }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                val currentDrag = pullDismissDragPx.value
                if (currentDrag <= 0.5f) return Velocity.Zero
                val feedback = ExhibitLoupeContract.computePullToDismissFeedback(
                    dragDownPx = currentDrag,
                    thresholdPx = dismissThresholdPx,
                    isZoomed = isLoupeZoomed || isEditing,
                    isAtScrollTop = scrollState.value == 0,
                )
                val fastDownFlick = available.y > 900f && currentDrag > dismissThresholdPx * 0.45f
                if (feedback.shouldDismiss || fastDownFlick) {
                    // 保持当前下拉物理位置直接交棒共享元素弹簧归位，杜绝退回前瞬时归零造成的 1 帧跳闪
                    onBack()
                } else {
                    pullDismissDragPx.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
                    )
                }
                return available
            }
        }
    }

    // 缩放态策展信息物理退让系数（> 1.02× 时顺滑退隐让出纯黑暗房视野，零 fadeIn/fadeOut）
    val curatorialRetreat by animateFloatAsState(
        targetValue = ExhibitLoupeContract.computeCuratorialChromeRetreat(loupeScale.value),
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 360f),
        label = "detail_loupe_curatorial_retreat",
    )

    val plateHeader = remember(exhibitNumber, record.stampText, record.timestampMillis, draftStamp, isEditing) {
        VerticalCuratorialLayout.formatPlateHeader(
            exhibitNumber = exhibitNumber,
            stampText = if (isEditing) draftStamp else record.stampText,
            timestampMillis = record.timestampMillis,
        )
    }

    val matColorSpec = remember { tween<Color>(durationMillis = 420, easing = FastOutSlowInEasing) }
    val animatedPageTint by animateColorAsState(
        targetValue = currentMatTheme.pageTint,
        animationSpec = matColorSpec,
        label = "detail_page_tint",
    )
    val animatedMatTint by animateColorAsState(
        targetValue = currentMatTheme.matTint,
        animationSpec = matColorSpec,
        label = "detail_mat_tint",
    )
    val animatedMatWarmth by animateFloatAsState(
        targetValue = currentMatTheme.matWarmth,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 220f),
        label = "detail_mat_warmth",
    )
    val animatedRibbon0 by animateColorAsState(
        targetValue = currentMatTheme.ribbonColors.getOrElse(0) { AccentSunOrange },
        animationSpec = matColorSpec,
        label = "detail_ribbon_0",
    )
    val animatedRibbon1 by animateColorAsState(
        targetValue = currentMatTheme.ribbonColors.getOrElse(1) { AccentSoftMint },
        animationSpec = matColorSpec,
        label = "detail_ribbon_1",
    )
    val animatedRibbon2 by animateColorAsState(
        targetValue = currentMatTheme.ribbonColors.getOrElse(2) { AccentSakuraPink },
        animationSpec = matColorSpec,
        label = "detail_ribbon_2",
    )
    val animatedRibbonColors = listOf(animatedRibbon0, animatedRibbon1, animatedRibbon2)

    val animatedFrameWidthFraction by animateFloatAsState(
        targetValue = when {
            isEditing -> 0.56f
            currentLayout == MemoryRecord.EDITORIAL_LAYOUT_VERTICAL -> 0.68f
            else -> 0.86f
        },
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 340f),
        label = "detail_frame_width_fraction",
    )
    val animatedTopSpacerDp by animateDpAsState(
        targetValue = if (currentLayout == MemoryRecord.EDITORIAL_LAYOUT_VERTICAL && !isEditing) 18.dp else 24.dp,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 340f),
        label = "detail_top_spacer_dp",
    )

    var timeSeconds by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val startNanos = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                timeSeconds = ((now - startNanos) / 1_000_000_000.0).toFloat()
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            // 劳斯莱斯星空顶丝绒暗幕 + 氛围色柔和洗色 + 放大检视时自动压暗进入纯黑暗房视野
            .starlightHeadlinerBackground(
                timeSeconds = timeSeconds,
                tiltX = tiltX,
                tiltY = tiltY,
                dimAmount = (0.06f + curatorialRetreat * 0.42f + pullDismissFeedback.progress * 0.14f)
                    .coerceIn(0f, 0.62f),
            )
            .drawBehind {
                val pageTintAlpha = (0.16f * (1f - curatorialRetreat * 0.75f)).coerceAtLeast(0.02f)
                drawRect(color = animatedPageTint.copy(alpha = pageTintAlpha))
            },
    ) {
        val detailViewportWidthDp = maxWidth.value
        val detailViewportHeightDp = maxHeight.value
        val detailPhotoDimensions = rememberPhotoNaturalDimensions(record.photoPath)
        val detailFallbackAspect = remember(record.stampText, record.sourceMediaUri) {
            MuseumFrameAspectContract.inferDefaultAspectRatio(
                stampText = record.stampText,
                sourceMediaUri = record.sourceMediaUri,
            )
        }
        val detailFittedGeometry = remember(
            detailViewportWidthDp,
            detailViewportHeightDp,
            animatedFrameWidthFraction,
            isEditing,
            currentLayout,
            detailPhotoDimensions,
            detailFallbackAspect,
        ) {
            val contentMaxWidthDp = ((detailViewportWidthDp - 48f).coerceAtLeast(160f) * animatedFrameWidthFraction)
                .coerceAtLeast(140f)
            val heightBudgetRatio = when {
                isEditing -> 0.36f
                currentLayout == MemoryRecord.EDITORIAL_LAYOUT_VERTICAL -> 0.44f
                else -> 0.56f
            }
            val contentMaxHeightDp = (detailViewportHeightDp * heightBudgetRatio).coerceAtLeast(180f)
            MuseumFrameAspectContract.computeFittedFrameGeometry(
                maxWidthDp = contentMaxWidthDp,
                maxHeightDp = contentMaxHeightDp,
                naturalWidthPx = detailPhotoDimensions?.widthPx ?: 0,
                naturalHeightPx = detailPhotoDimensions?.heightPx ?: 0,
                fallbackAspect = detailFallbackAspect,
            )
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { size ->
                    if (size.width > 0) {
                        pagerViewportWidthPx = size.width.toFloat()
                    }
                }
                .semantics {
                    if (safeTotalExhibitCount >= 2 && !isEditing && onNavigateExhibit != null) {
                        val actions = mutableListOf<CustomAccessibilityAction>()
                        if (currentExhibitIndex > 0) {
                            actions.add(
                                CustomAccessibilityAction(
                                    label = AccessibilitySemanticsContract.ACTION_PREVIOUS_EXHIBIT,
                                ) {
                                    navigateToAdjacentExhibit(
                                        targetIndex = currentExhibitIndex - 1,
                                        entryDirectionSign = -1f,
                                    )
                                    true
                                },
                            )
                        }
                        if (currentExhibitIndex < safeTotalExhibitCount - 1) {
                            actions.add(
                                CustomAccessibilityAction(
                                    label = AccessibilitySemanticsContract.ACTION_NEXT_EXHIBIT,
                                ) {
                                    navigateToAdjacentExhibit(
                                        targetIndex = currentExhibitIndex + 1,
                                        entryDirectionSign = 1f,
                                    )
                                    true
                                },
                            )
                        }
                        if (actions.isNotEmpty()) {
                            customActions = actions
                        }
                    }
                }
                .graphicsLayer {
                    translationY = pullDismissFeedback.dampedTranslationYPx
                    scaleX = pullDismissFeedback.scale
                    scaleY = pullDismissFeedback.scale
                }
                .nestedScroll(pullDismissNestedScroll)
                .windowInsetsPadding(safeBarAndCutoutInsets)
                .imePadding(),
        ) {
            // 顶部极简策展工具栏（缩放检视态顺滑上移淡退让出暗房视野）
            MuseumExhibitTopBar(
                currentLayout = currentLayout,
                isEditing = isEditing,
                currentIndex = currentExhibitIndex,
                totalExhibitCount = safeTotalExhibitCount,
                onBack = {
                    if (isEditing) {
                        cancelEdits()
                    } else if (isLoupeZoomed) {
                        tactile.haptic(HapticCue.TICK)
                        resetLoupe()
                    } else {
                        onBack()
                    }
                },
                onSelectLayout = { switchEditorialLayout(it) },
                onToggleEdit = {
                    if (isEditing) {
                        commitEdits()
                    } else {
                        tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.TICK, volume = 0.65f)
                        isEditing = true
                    }
                },
                modifier = Modifier.graphicsLayer {
                    alpha = (1f - curatorialRetreat).coerceIn(0f, 1f)
                    translationY = -curatorialRetreat * 18.dp.toPx()
                },
            )

            // 顶部极细清透分割线
            EditorialHairlineDivider(
                modifier = Modifier
                    .padding(horizontal = 24.dp)
                    .graphicsLayer {
                        alpha = (1f - curatorialRetreat).coerceIn(0f, 1f)
                    },
            )

            // 展品主体与高雅图文排版区（放大检视态锁定页面纵向滚动，非放大态承接全屏左右滑屏切页）
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .pointerInput(
                        record.id,
                        currentExhibitIndex,
                        safeTotalExhibitCount,
                        isEditing,
                        onNavigateExhibit,
                    ) {
                        if (onNavigateExhibit == null) return@pointerInput
                        val touchSlop = viewConfiguration.touchSlop
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (!ExhibitPagerGestureContract.canStartHorizontalSwipe(
                                    loupeScale = loupeScale.value,
                                    isEditingNote = isEditing,
                                    isFramePickerOpen = false,
                                    exhibitCount = safeTotalExhibitCount,
                                )
                            ) {
                                return@awaitEachGesture
                            }

                            var accumX = 0f
                            var accumY = 0f
                            var rawDragX = 0f
                            var lockedHorizontal = false
                            var lockedVertical = false
                            val velocityTracker = VelocityTracker()
                            velocityTracker.addPosition(down.uptimeMillis, down.position)

                            while (true) {
                                val event = awaitPointerEvent()
                                val pressedChanges = event.changes.filter { it.pressed }
                                if (pressedChanges.isEmpty()) {
                                    if (lockedHorizontal) {
                                        isPagerDragging = false
                                        val velocityX = velocityTracker.calculateVelocity().x
                                        val action = ExhibitPagerGestureContract.decideSwipeAction(
                                            dragOffsetPx = pagerOffsetPx.value,
                                            velocityPxPerSec = velocityX,
                                            viewportWidthPx = pagerViewportWidthPx,
                                            currentIndex = currentExhibitIndex,
                                            totalCount = safeTotalExhibitCount,
                                        )
                                        when (action) {
                                            ExhibitPagerAction.PREVIOUS -> {
                                                val nextIndex = ExhibitPagerGestureContract.resolveNextIndex(
                                                    currentIndex = currentExhibitIndex,
                                                    totalCount = safeTotalExhibitCount,
                                                    action = action,
                                                )
                                                navigateToAdjacentExhibit(
                                                    targetIndex = nextIndex,
                                                    entryDirectionSign = -1f,
                                                )
                                            }
                                            ExhibitPagerAction.NEXT -> {
                                                val nextIndex = ExhibitPagerGestureContract.resolveNextIndex(
                                                    currentIndex = currentExhibitIndex,
                                                    totalCount = safeTotalExhibitCount,
                                                    action = action,
                                                )
                                                navigateToAdjacentExhibit(
                                                    targetIndex = nextIndex,
                                                    entryDirectionSign = 1f,
                                                )
                                            }
                                            ExhibitPagerAction.STAY -> {
                                                if (isPagerEdgeDamped) {
                                                    tactile.haptic(HapticCue.TICK)
                                                }
                                                isPagerEdgeDamped = false
                                                pagerSettleJob?.cancel()
                                                pagerSettleJob = scope.launch {
                                                    pagerOffsetPx.animateTo(
                                                        targetValue = 0f,
                                                        animationSpec = spring(dampingRatio = 0.80f, stiffness = 420f),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    break
                                }

                                // 检测到多指捏合或已进入放大镜态时，立即放弃横向切页并回弹，将拖拽权完整让渡给放大镜
                                if (pressedChanges.size >= 2 ||
                                    !ExhibitPagerGestureContract.canStartHorizontalSwipe(
                                        loupeScale = loupeScale.value,
                                        isEditingNote = isEditing,
                                        isFramePickerOpen = false,
                                        exhibitCount = safeTotalExhibitCount,
                                    )
                                ) {
                                    if (lockedHorizontal) {
                                        isPagerDragging = false
                                        isPagerEdgeDamped = false
                                        pagerSettleJob?.cancel()
                                        pagerSettleJob = scope.launch {
                                            pagerOffsetPx.animateTo(
                                                targetValue = 0f,
                                                animationSpec = spring(dampingRatio = 0.82f, stiffness = 440f),
                                            )
                                        }
                                    }
                                    break
                                }

                                val change = pressedChanges.first()
                                if (change.isConsumed) {
                                    if (lockedHorizontal) {
                                        isPagerDragging = false
                                        isPagerEdgeDamped = false
                                        pagerSettleJob?.cancel()
                                        pagerSettleJob = scope.launch {
                                            pagerOffsetPx.animateTo(
                                                targetValue = 0f,
                                                animationSpec = spring(dampingRatio = 0.82f, stiffness = 440f),
                                            )
                                        }
                                    }
                                    break
                                }

                                val delta = change.position - change.previousPosition
                                velocityTracker.addPosition(change.uptimeMillis, change.position)

                                if (!lockedHorizontal && !lockedVertical) {
                                    accumX += delta.x
                                    accumY += delta.y
                                    if (hypot(accumX, accumY) > touchSlop) {
                                        if (abs(accumX) > abs(accumY) * 1.15f) {
                                            lockedHorizontal = true
                                            isPagerDragging = true
                                            pagerSettleJob?.cancel()
                                            rawDragX = accumX
                                        } else {
                                            lockedVertical = true
                                        }
                                    }
                                } else if (lockedHorizontal) {
                                    rawDragX += delta.x
                                }

                                if (lockedHorizontal) {
                                    change.consume()
                                    val damped = ExhibitPagerGestureContract.computeRubberBandOffset(
                                        rawDragPx = rawDragX,
                                        currentIndex = currentExhibitIndex,
                                        totalCount = safeTotalExhibitCount,
                                        viewportWidthPx = pagerViewportWidthPx,
                                    )
                                    isPagerEdgeDamped = ExhibitPagerGestureContract.isEdgeOverscroll(
                                        rawDragPx = rawDragX,
                                        currentIndex = currentExhibitIndex,
                                        totalCount = safeTotalExhibitCount,
                                    )
                                    scope.launch {
                                        pagerOffsetPx.snapTo(damped)
                                    }
                                }
                            }
                        }
                    },
            ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = pagerSwipeFeedback.dampedOffsetPx
                        rotationY = pagerSwipeFeedback.rotationYDeg
                        scaleX = pagerSwipeFeedback.scale
                        scaleY = pagerSwipeFeedback.scale
                        cameraDistance = 14f * density.density
                    }
                    .verticalScroll(scrollState, enabled = !isLoupeZoomed && !isPagerDragging)
                    .padding(horizontal = 24.dp),
            ) {
                Spacer(modifier = Modifier.height(animatedTopSpacerDp))

                // 光学放大镜容器：承接双指捏合（1.0×~3.5×）、双击锚点缩放（1.0×↔2.25×）与边界钳位阻尼拖拽
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .zIndex(if (isLoupeZoomed) 12f else 1f)
                        .onSizeChanged { artworkSizePx = it }
                        .pointerInput(record.id, isEditing) {
                            if (isEditing) return@pointerInput
                            detectTapGestures(
                                onDoubleTap = { tapOffset ->
                                    val w = artworkSizePx.width.toFloat().coerceAtLeast(1f)
                                    val h = artworkSizePx.height.toFloat().coerceAtLeast(1f)
                                    val target = ExhibitLoupeContract.computeDoubleTapTarget(
                                        tapX = tapOffset.x,
                                        tapY = tapOffset.y,
                                        contentWidth = w,
                                        contentHeight = h,
                                        currentScale = loupeScale.value,
                                    )
                                    tactile.haptic(HapticCue.TICK)
                                    animateLoupeTo(target)
                                },
                            )
                        }
                        .pointerInput(record.id, isEditing) {
                            if (isEditing) return@pointerInput
                            val touchSlop = viewConfiguration.touchSlop
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                var gestureActive = false
                                var panAccumX = 0f
                                var panAccumY = 0f
                                var currentS = loupeScale.value
                                var currentX = loupeOffsetX.value
                                var currentY = loupeOffsetY.value

                                while (true) {
                                    val event = awaitPointerEvent()
                                    val pressedChanges = event.changes.filter { it.pressed }
                                    if (pressedChanges.isEmpty()) {
                                        if (gestureActive) {
                                            val w = artworkSizePx.width.toFloat().coerceAtLeast(1f)
                                            val h = artworkSizePx.height.toFloat().coerceAtLeast(1f)
                                            val snapTarget = ExhibitLoupeContract.computeReleaseSnapTarget(
                                                scale = currentS,
                                                offsetX = currentX,
                                                offsetY = currentY,
                                                contentWidth = w,
                                                contentHeight = h,
                                            )
                                            animateLoupeTo(snapTarget)
                                        }
                                        break
                                    }

                                    val w = artworkSizePx.width.toFloat().coerceAtLeast(1f)
                                    val h = artworkSizePx.height.toFloat().coerceAtLeast(1f)

                                    if (pressedChanges.size >= 2) {
                                        // 双指捏合：独占事件，同步缩放与质心平移
                                        gestureActive = true
                                        val zoomChange = event.calculateZoom()
                                        val pan = event.calculatePan()
                                        val centroid = event.calculateCentroid(useCurrent = true)
                                        val updated = ExhibitLoupeContract.computePinchUpdate(
                                            currentScale = currentS,
                                            currentOffsetX = currentX,
                                            currentOffsetY = currentY,
                                            zoomChange = zoomChange,
                                            panX = pan.x,
                                            panY = pan.y,
                                            centroidX = centroid.x,
                                            centroidY = centroid.y,
                                            contentWidth = w,
                                            contentHeight = h,
                                        )
                                        currentS = updated.scale
                                        currentX = updated.offsetX
                                        currentY = updated.offsetY
                                        event.changes.forEach { it.consume() }
                                        scope.launch {
                                            loupeScale.snapTo(currentS)
                                            loupeOffsetX.snapTo(currentX)
                                            loupeOffsetY.snapTo(currentY)
                                        }
                                    } else if (currentS > ExhibitLoupeContract.ZOOM_ACTIVE_THRESHOLD) {
                                        // 已放大态单指拖拽平移：越过 touchSlop 后独占拖拽，不干扰双击
                                        val pan = event.calculatePan()
                                        panAccumX += pan.x
                                        panAccumY += pan.y
                                        if (!gestureActive && hypot(panAccumX, panAccumY) > touchSlop) {
                                            gestureActive = true
                                        }
                                        if (gestureActive) {
                                            val updated = ExhibitLoupeContract.computePinchUpdate(
                                                currentScale = currentS,
                                                currentOffsetX = currentX,
                                                currentOffsetY = currentY,
                                                zoomChange = 1f,
                                                panX = pan.x,
                                                panY = pan.y,
                                                centroidX = w * 0.5f,
                                                centroidY = h * 0.5f,
                                                contentWidth = w,
                                                contentHeight = h,
                                            )
                                            currentX = updated.offsetX
                                            currentY = updated.offsetY
                                            event.changes.forEach { it.consume() }
                                            scope.launch {
                                                loupeOffsetX.snapTo(currentX)
                                                loupeOffsetY.snapTo(currentY)
                                            }
                                        }
                                    }
                                    // 未放大且单指时绝不消费事件，完整放行页面纵向滚动与顶部下拉弹性退回
                                }
                            }
                        }
                        .graphicsLayer {
                            scaleX = loupeScale.value
                            scaleY = loupeScale.value
                            translationX = loupeOffsetX.value
                            translationY = loupeOffsetY.value
                        },
                ) {
                    // Shared Element 承接的博物馆 3D 装裱画框（由 SharedElementTransitionContract 统一键与进入物理弹簧，并与首页共享 MuseumFrameAspectContract 同源画幅比例）
                    MuseumArtworkFrame(
                        record = record,
                        frameStyle = currentMatTheme.frameStyle,
                        tiltX = if (isLoupeZoomed) 0f else tiltX,
                        tiltY = if (isLoupeZoomed) 0f else tiltY,
                        onEmptyFrameClick = {},
                        widthFraction = animatedFrameWidthFraction,
                        explicitWidthDp = detailFittedGeometry.widthDp.dp,
                        fittedGeometry = detailFittedGeometry,
                        matTintColor = animatedMatTint,
                        matWarmth = animatedMatWarmth,
                        developTimeSeconds = timeSeconds,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                        isSharedTransitionEntering = true,
                    )
                }

                // 下方策展区：缩放倍率 > 1.02× 时顺滑物理下移淡退，让出纯黑暗房视野
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            alpha = (1f - curatorialRetreat).coerceIn(0f, 1f)
                            translationY = curatorialRetreat * 32.dp.toPx()
                        },
                ) {
                    if (!isEditing) {
                        Spacer(modifier = Modifier.height(14.dp))
                        // 3 枚精巧 3D 实体画框 PBR 材质圆钮（黑胡桃实木 / 哑光黑曜石 / 拉丝香槟青铜），轻点即时切换并持久化
                        ExhibitFrameMaterialSwatchRow(
                            selectedTheme = currentMatTheme,
                            onSelectTheme = { switchMatTheme(it) },
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        // 极克制的实体金属原图交付微操入口：「存到相册」与「分享」（随放大检视态物理弹簧退让）
                        ExhibitDeliveryActionRow(
                            isSavingToGallery = isExportingToGallery,
                            isPreparingShare = isPreparingShare,
                            onSaveToGallery = { handleSaveToGallery() },
                            onSharePhoto = { handleSharePhoto() },
                        )
                        // 博物馆精工光学 EXIF 参数铭牌条（仅存在真实光学参数或分辨率时呈现，优雅融入画幅比例等宽标与 TalkBack 语义）
                        val validExifSnapshot = exifSnapshot
                        if (validExifSnapshot != null && PhotoExifContract.hasDisplayableContent(validExifSnapshot)) {
                            Spacer(modifier = Modifier.height(12.dp))
                            ExhibitOpticalExifPlaque(
                                snapshot = validExifSnapshot,
                                aspectClass = detailFittedGeometry.aspectClass,
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        // 照片下方干净优雅展示：7 格等宽极细评级刻度标尺 + 右侧极简等级名，轻触柔和展开 4 维微光条与简评
                        PhotoRatingScaleSection(
                            rating = record.rating,
                            timeSeconds = timeSeconds,
                            tactile = tactile,
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                    } else {
                        Spacer(modifier = Modifier.height(22.dp))
                    }

                    if (isEditing) {
                        // 克制高雅的就地编辑卡片（无弹窗、无蓝色系统下划线，含删除二次确认触觉护栏）
                        MuseumExhibitEditorCard(
                            recordId = record.id,
                            title = draftTitle,
                            onTitleChange = { draftTitle = it },
                            note = draftNote,
                            onNoteChange = { draftNote = it },
                            stampText = draftStamp,
                            onStampTextChange = { draftStamp = it },
                            currentLayout = currentLayout,
                            tactile = tactile,
                            onDone = { commitEdits() },
                            onDelete = if (onDeleteRecord != null) {
                                {
                                    isEditing = false
                                    tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.75f)
                                    onDeleteRecord(record)
                                }
                            } else {
                                null
                            },
                        )
                    } else if (currentLayout == MemoryRecord.EDITORIAL_LAYOUT_VERTICAL) {
                        // 竖排模式：日韩小众杂志竖排内页
                        VerticalExhibitEditorialSection(
                            plateHeader = plateHeader,
                            title = record.title,
                            note = record.note,
                            colophon = VerticalCuratorialLayout.formatVerticalColophon(
                                stampText = record.stampText,
                                timestampMillis = record.timestampMillis,
                            ),
                            matTheme = currentMatTheme,
                            animatedRibbonColors = animatedRibbonColors,
                            animatedPageTint = animatedPageTint,
                            animatedMatTint = animatedMatTint,
                            onRequestEdit = {
                                tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.TICK, volume = 0.65f)
                                isEditing = true
                            },
                        )
                    } else {
                        // 横排模式：首尔/东京小众画册横排内页
                        HorizontalExhibitEditorialSection(
                            plateHeader = plateHeader,
                            title = record.title,
                            note = record.note,
                            stampText = record.stampText.ifBlank {
                                SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date(record.timestampMillis))
                            },
                            animatedRibbonColors = animatedRibbonColors,
                            onRequestEdit = {
                                tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.TICK, volume = 0.65f)
                                isEditing = true
                            },
                        )
                    }

                    Spacer(modifier = Modifier.height(36.dp))
                }
            }
            }
        }

        // 光学放大镜倍率微标（仅放大检视态物理弹簧浮现，轻点一键复位 1.0×，等宽数字 tnum）
        if (curatorialRetreat > 0.02f) {
            val badgeShape = RoundedCornerShape(999.dp)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(
                        top = (safeArea.topDp + 14f).dp,
                        end = (safeArea.endDp + 20f).dp,
                    )
                    .zIndex(20f)
                    .graphicsLayer {
                        alpha = curatorialRetreat
                        val s = 0.88f + 0.12f * curatorialRetreat
                        scaleX = s
                        scaleY = s
                    }
                    .minimumInteractiveComponentSize()
                    .clip(badgeShape)
                    .background(Color(0xFF0A0B0F).copy(alpha = 0.88f))
                    .border(0.5.dp, GalleryCoolMetalRim.copy(alpha = 0.34f), badgeShape)
                    .semantics(mergeDescendants = true) {
                        role = Role.Button
                        contentDescription = "当前放大倍率 ${ExhibitLoupeContract.formatZoomLabel(loupeScale.value)}，点击恢复原尺寸"
                        onClick(label = "恢复原尺寸") {
                            tactile.haptic(HapticCue.TICK)
                            resetLoupe()
                            true
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures {
                            tactile.haptic(HapticCue.TICK)
                            resetLoupe()
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Canvas(modifier = Modifier.size(5.dp)) {
                    drawCircle(AccentSoftMint)
                }
                Text(
                    text = ExhibitLoupeContract.formatZoomLabel(loupeScale.value),
                    color = InkTitle,
                    style = MuseumTypographyTokens.loupeBadgeStyle.copy(
                        fontFeatureSettings = "tnum",
                    ),
                )
            }
        }

        // 轻盈物理弹簧微反馈胶囊（纯 graphicsLayer，零弹窗、零 fadeIn/fadeOut）
        if (savedToastProgress.value > 0.02f) {
            val toastShape = RoundedCornerShape(999.dp)
            val toastAccent = if (toastIsError) AccentSunOrange else AccentSoftMint
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = (safeArea.topDp + 56f).dp)
                    .zIndex(24f)
                    .graphicsLayer {
                        alpha = savedToastProgress.value.coerceIn(0f, 1f)
                        translationY = (1f - savedToastProgress.value) * (-10.dp.toPx())
                        val s = 0.92f + 0.08f * savedToastProgress.value
                        scaleX = s
                        scaleY = s
                    }
                    .clip(toastShape)
                    .background(Color(0xFF10131A).copy(alpha = 0.92f))
                    .border(0.5.dp, toastAccent.copy(alpha = 0.45f), toastShape)
                    .padding(horizontal = 13.dp, vertical = 6.dp),
            ) {
                Canvas(modifier = Modifier.size(5.dp)) {
                    drawCircle(toastAccent)
                }
                Text(
                    text = toastMessage,
                    color = InkTitle,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.5.sp,
                    letterSpacing = 0.4.sp,
                )
            }
        }
    }
}

/**
 * 顶部极简策展工具栏：左「返回展厅」、中「横排 / 竖排」机械分段切换、右「编辑 / 完成」。
 */
@Composable
private fun MuseumExhibitTopBar(
    currentLayout: String,
    isEditing: Boolean,
    currentIndex: Int,
    totalExhibitCount: Int,
    onBack: () -> Unit,
    onSelectLayout: (String) -> Unit,
    onToggleEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val positionLabel = remember(currentIndex, totalExhibitCount) {
        ExhibitPagerGestureContract.formatExhibitPositionCounter(
            currentIndex = currentIndex,
            totalCount = totalExhibitCount,
        )
    }
    val positionDesc = remember(currentIndex, totalExhibitCount) {
        AccessibilitySemanticsContract.buildExhibitPositionDescription(
            index = currentIndex,
            totalCount = totalExhibitCount,
        )
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        // 左：鉴赏态「展厅」返回，编辑态「取消」丢弃草稿退出编辑
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(4.dp))
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    contentDescription = if (isEditing) "取消编辑" else "返回画廊"
                    onClick(label = if (isEditing) "取消编辑" else "返回画廊") {
                        onBack()
                        true
                    }
                }
                .pointerInput(isEditing) {
                    detectTapGestures { onBack() }
                }
                .padding(horizontal = 4.dp, vertical = 6.dp),
        ) {
            if (!isEditing) {
                Canvas(modifier = Modifier.size(width = 7.dp, height = 12.dp)) {
                    val path = Path().apply {
                        moveTo(size.width - 1.dp.toPx(), 1.dp.toPx())
                        lineTo(1.2.dp.toPx(), size.height * 0.5f)
                        lineTo(size.width - 1.dp.toPx(), size.height - 1.dp.toPx())
                    }
                    drawPath(
                        path = path,
                        color = InkTitle,
                        style = Stroke(width = 1.3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
            }
            Text(
                text = if (isEditing) "取消" else "返回",
                color = if (isEditing) InkBody else InkTitle,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                letterSpacing = 0.4.sp,
            )
        }

        // 中：清爽现代胶囊切换「横版 / 竖版」+ 极克制 tnum 等宽展品位次（如 03 / 12）
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            EditorialLayoutSegmentedToggle(
                currentLayout = currentLayout,
                onSelectLayout = onSelectLayout,
            )
            if (!isEditing && totalExhibitCount >= 1) {
                Text(
                    text = positionLabel,
                    color = ContrastTypographyContract.GalleryTextSecondary,
                    style = MuseumTypographyTokens.microMonoMetaStyle.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    maxLines = 1,
                    modifier = Modifier.semantics {
                        contentDescription = positionDesc
                    },
                )
            }
        }

        // 右：编辑 / 完成
        val actionShape = RoundedCornerShape(999.dp)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    contentDescription = if (isEditing) "完成并保存编辑" else "编辑照片手记"
                    onClick(label = if (isEditing) "完成编辑" else "编辑照片手记") {
                        onToggleEdit()
                        true
                    }
                }
                .pointerInput(isEditing) {
                    detectTapGestures { onToggleEdit() }
                },
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(actionShape)
                    .then(
                        if (isEditing) {
                            Modifier.background(AccentSunOrange)
                        } else {
                            Modifier
                                .background(Color(0xFF0F1015))
                                .border(1.dp, Color(0xFF2B2D36), actionShape)
                        }
                    )
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Text(
                    text = if (isEditing) "完成" else "编辑",
                    color = if (isEditing) Color.White else InkTitle,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                    letterSpacing = 0.4.sp,
                )
            }
        }
    }
}

/**
 * 清爽现代分段切换胶囊：「横排」 / 「竖排」。
 */
@Composable
private fun EditorialLayoutSegmentedToggle(
    currentLayout: String,
    onSelectLayout: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerShape = RoundedCornerShape(999.dp)
    val isHorizontal = currentLayout != MemoryRecord.EDITORIAL_LAYOUT_VERTICAL

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(containerShape)
            .background(Color(0xFF07080B))
            .border(0.8.dp, GalleryHairline, containerShape)
            .padding(3.dp),
    ) {
        SegmentedOptionChip(
            label = "横版",
            selected = isHorizontal,
            onClick = { onSelectLayout(MemoryRecord.EDITORIAL_LAYOUT_HORIZONTAL) },
        )
        Spacer(modifier = Modifier.width(2.dp))
        SegmentedOptionChip(
            label = "竖版",
            selected = !isHorizontal,
            onClick = { onSelectLayout(MemoryRecord.EDITORIAL_LAYOUT_VERTICAL) },
        )
    }
}

@Composable
private fun SegmentedOptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val chipShape = RoundedCornerShape(999.dp)
    val bgColor by animateColorAsState(
        targetValue = if (selected) Color(0xFF1A1C23) else Color.Transparent,
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "segment_bg_$label",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) Color(0xFF343742) else Color.Transparent,
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "segment_border_$label",
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) InkTitle else InkMuted,
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "segment_text_$label",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .semantics(mergeDescendants = true) {
                role = Role.RadioButton
                this.selected = selected
                contentDescription = "${label}排版"
                stateDescription = if (selected) "当前已选中" else "点击切换"
                onClick(label = "切换为${label}排版") {
                    onClick()
                    true
                }
            }
            .pointerInput(selected) {
                detectTapGestures { onClick() }
            },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .clip(chipShape)
                .background(bgColor)
                .border(0.8.dp, borderColor, chipShape)
                .padding(horizontal = 13.dp, vertical = 4.dp),
        ) {
            Text(
                text = label,
                color = textColor,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                fontSize = 12.sp,
                letterSpacing = 0.4.sp,
            )
        }
    }
}

/**
 * 博物馆精工光学 EXIF 参数铭牌卡（对标 Glass / Leica Fotos / Halide Mark II / Darkroom）：
 * - 极简暗色磨砂层 + `0.5.dp` 暗金/冷金属细边框，零占位垃圾、零假造参数；
 * - 主行采用等宽数字 `tnum` 与拉丝黄铜金/暖象牙白 WCAG AAA 合规色板呈现 `28mm · f/1.8 · 1/250s · ISO 100`；
 * - 次行可选呈现机型与真实分辨率，并完整接入 `semantics(mergeDescendants = true)` 自然中文 TalkBack 合并朗读。
 */
@Composable
private fun ExhibitOpticalExifPlaque(
    snapshot: PhotoExifSnapshot,
    aspectClass: CuratedAspectClass? = null,
    modifier: Modifier = Modifier,
) {
    val summaryLine = remember(snapshot) {
        PhotoExifContract.buildSummaryLine(snapshot)
            ?: snapshot.cameraModel?.trim()?.takeIf { it.isNotEmpty() }
    } ?: return
    val secondaryLine = remember(snapshot, aspectClass) {
        val baseSecondary = if (PhotoExifContract.buildSummaryLine(snapshot) != null) {
            PhotoExifContract.buildSecondaryMetaLine(snapshot)
        } else {
            null
        }
        val aspectBadge = aspectClass?.let { MuseumFrameAspectContract.formatAspectBadgeLabel(it) }
        when {
            !baseSecondary.isNullOrBlank() && !aspectBadge.isNullOrBlank() -> "$baseSecondary · $aspectBadge"
            !baseSecondary.isNullOrBlank() -> baseSecondary
            !aspectBadge.isNullOrBlank() -> aspectBadge
            else -> null
        }
    }
    val accessibilityDesc = remember(snapshot, aspectClass) {
        val baseDesc = PhotoExifContract.buildAccessibilityDescription(snapshot)
        val aspectSpoken = aspectClass?.let { MuseumFrameAspectContract.formatAspectTalkBackLabel(it) }
        when {
            baseDesc.isNotEmpty() && !aspectSpoken.isNullOrEmpty() -> "$baseDesc，画幅$aspectSpoken"
            baseDesc.isNotEmpty() -> baseDesc
            !aspectSpoken.isNullOrEmpty() -> "画幅$aspectSpoken"
            else -> ""
        }
    }
    val plaqueShape = RoundedCornerShape(12.dp)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(plaqueShape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        GalleryFrostedTop.copy(alpha = 0.84f),
                        GalleryFrostedBottom.copy(alpha = 0.90f),
                    ),
                ),
            )
            .border(
                width = 0.5.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        ContrastTypographyContract.BrassPlaqueText.copy(alpha = 0.28f),
                        GalleryCoolMetalRim.copy(alpha = 0.10f),
                        GalleryHairline.copy(alpha = 0.72f),
                    ),
                ),
                shape = plaqueShape,
            )
            .semantics(mergeDescendants = true) {
                if (accessibilityDesc.isNotEmpty()) {
                    contentDescription = accessibilityDesc
                }
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Canvas(modifier = Modifier.size(4.dp)) {
                drawCircle(color = ContrastTypographyContract.BrassPlaqueText.copy(alpha = 0.86f))
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = summaryLine,
                color = ContrastTypographyContract.BrassPlaqueText,
                style = MuseumTypographyTokens.plaqueMonoStyle.copy(
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
        if (secondaryLine != null) {
            Text(
                text = secondaryLine,
                color = ContrastTypographyContract.GalleryTextSecondary,
                style = MuseumTypographyTokens.microMonoMetaStyle.copy(
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * 极细现代画册分割线（0.7dp）。
 */
@Composable
private fun EditorialHairlineDivider(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(0.7.dp)
            .background(GalleryHairline),
    )
}

/**
 * 详情页照片下方的极克制 7 格等宽金属评级刻度标尺（对标 `Glass` + `Mubi` + `Marathon Ratings`）：
 * - 极净深暗磨砂层 + `0.5.dp` 冷金属边线；
 * - 单格 `16.dp × 2.5.dp`，间距 `3.dp`，金属刻度微高光 + 等宽数字等级码（`tnum`）+ 右侧极简等级名（`普通`..`神话`）；
 * - 轻触评级标尺柔和展开构图 / 光影 / 情绪 / 叙事 4 维深暗磨砂指标卡与 `Mubi` 策展级一句话摄影短评（纯现代克制表达，零百分制打分）。
 */
@Composable
private fun PhotoRatingScaleSection(
    rating: PhotoRating?,
    timeSeconds: Float,
    tactile: TactileEngine,
    modifier: Modifier = Modifier,
) {
    var expanded by remember(rating?.ratedAtMillis) { mutableStateOf(false) }
    val rarity = rating?.resolvedRarity()
    val litCount = rarity?.tierIndex ?: 0
    val accentColor by animateColorAsState(
        targetValue = rarity?.primaryColor ?: PhotoRarity.PENDING_DOT_COLOR,
        animationSpec = tween(durationMillis = 560, easing = FastOutSlowInEasing),
        label = "detail_rating_accent",
    )
    val expandProgress by animateFloatAsState(
        targetValue = if (expanded && rating != null) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 360f),
        label = "detail_rating_expand",
    )

    val containerShape = RoundedCornerShape(14.dp)
    val dimCardShape = RoundedCornerShape(10.dp)
    val ratingSummaryDescription = remember(rarity, rating?.comment) {
        if (rating != null && rarity != null) {
            AccessibilitySemanticsContract.buildRatingSummaryDescription(
                rarityLabel = rarity.displayName,
                comment = rating.comment,
            )
        } else {
            "照片评级，评定中"
        }
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxWidth()
            .clip(containerShape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        GalleryFrostedTop.copy(alpha = 0.86f),
                        GalleryFrostedBottom.copy(alpha = 0.90f),
                    ),
                ),
            )
            .border(
                width = 0.5.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        GalleryCoolMetalRim.copy(alpha = 0.22f),
                        GalleryCoolMetalRim.copy(alpha = 0.08f),
                        GalleryHairline.copy(alpha = 0.65f),
                    ),
                ),
                shape = containerShape,
            )
            .semantics(mergeDescendants = true) {
                contentDescription = ratingSummaryDescription
                if (rating != null) {
                    role = Role.Button
                    stateDescription = if (expanded) "已展开四维评价" else "点击展开四维评价"
                    onClick(label = if (expanded) "收起四维评价" else "展开四维评价") {
                        tactile.haptic(HapticCue.TICK)
                        expanded = !expanded
                        true
                    }
                }
            }
            .pointerInput(rating != null) {
                detectTapGestures {
                    if (rating != null) {
                        tactile.haptic(HapticCue.TICK)
                        expanded = !expanded
                    }
                }
            }
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        // 顶行：等宽数字等级标码 + 7 段精密金属刻度标尺 + 右侧极简等级名
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = if (rarity != null) "T0${rarity.tierIndex}" else "T--",
                color = ContrastTypographyContract.GalleryTextSecondary,
                style = MuseumTypographyTokens.microMonoMetaStyle.copy(
                    fontFeatureSettings = "tnum",
                ),
            )

            Spacer(modifier = Modifier.width(10.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(PhotoRarity.SCALE_SEGMENT_SPACING_DP.dp),
            ) {
                val pendingPulse = 0.28f + 0.22f * (0.5f + 0.5f * sin(timeSeconds * 2.4f))
                for (seg in 1..PhotoRarity.SCALE_SEGMENT_COUNT) {
                    val isLit = seg <= litCount
                    val segColor = when {
                        rating == null -> PhotoRarity.PENDING_DOT_COLOR.copy(alpha = pendingPulse)
                        isLit && rarity == PhotoRarity.MYTHIC -> {
                            val prism = rarity.prismColors
                            prism[(seg - 1) % prism.size].copy(alpha = 0.94f)
                        }
                        isLit -> accentColor.copy(alpha = 0.92f)
                        else -> Color(0xFF262A36).copy(alpha = 0.72f)
                    }
                    Canvas(
                        modifier = Modifier.size(
                            width = PhotoRarity.SCALE_SEGMENT_WIDTH_DP.dp,
                            height = PhotoRarity.SCALE_SEGMENT_HEIGHT_DP.dp,
                        ),
                    ) {
                        val r = size.height * 0.5f
                        // 底层精密刻槽阴影
                        drawRoundRect(
                            color = Color(0xFF0A0B10),
                            cornerRadius = CornerRadius(r, r),
                        )
                        if (isLit && rating != null) {
                            // 金属刻度渐变填充 + 顶缘 0.5.dp 微高光脊
                            drawRoundRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.32f),
                                        segColor,
                                        segColor.copy(alpha = 0.78f),
                                    ),
                                ),
                                cornerRadius = CornerRadius(r, r),
                            )
                            drawLine(
                                color = Color.White.copy(alpha = 0.42f),
                                start = Offset(r, 0.4.dp.toPx()),
                                end = Offset(size.width - r, 0.4.dp.toPx()),
                                strokeWidth = 0.5.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                        } else {
                            drawRoundRect(
                                color = segColor,
                                cornerRadius = CornerRadius(r, r),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(11.dp))

            Text(
                text = rarity?.displayName ?: "评定中",
                color = if (rarity != null) accentColor.copy(alpha = 0.96f) else InkMuted,
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Medium,
                fontSize = 11.5.sp,
                letterSpacing = 0.85.sp,
            )
        }

        // 灵动策展短评：默认自然呈现于 7 段标尺下方（Mubi / Glass 呼吸留白 + 左侧极细分级微光竖线，零百分制冗余）
        if (rating != null && rating.comment.isNotBlank()) {
            Spacer(modifier = Modifier.height(11.dp))
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .padding(horizontal = 2.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(1.5.dp)
                        .fillMaxHeight()
                        .padding(vertical = 3.dp)
                        .clip(RoundedCornerShape(1.dp))
                        .background(accentColor.copy(alpha = 0.62f)),
                )
                Text(
                    text = rating.comment,
                    color = InkBody,
                    style = MuseumTypographyTokens.curatorialCommentStyle,
                )
            }
        }

        // 展开态：轻触标尺卡平滑展开 4 维极净深暗磨砂指标卡（0.5.dp 冷金属边线）
        if (expandProgress > 0.01f && rating != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = expandProgress
                        translationY = (1f - expandProgress) * (-6f)
                    }
                    .padding(top = (12f * expandProgress).dp),
            ) {
                // 4 维指标独立深暗磨砂层 + 0.5.dp 冷金属边线
                val dimRows = listOf(
                    "构图" to rating.dimensions.composition,
                    "光影" to rating.dimensions.lighting,
                    "情绪" to rating.dimensions.mood,
                    "叙事" to rating.dimensions.narrative,
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(dimCardShape)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xFF0D0F15).copy(alpha = 0.88f),
                                    Color(0xFF07080C).copy(alpha = 0.94f),
                                ),
                            ),
                        )
                        .border(
                            width = 0.5.dp,
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    GalleryCoolMetalRim.copy(alpha = 0.16f),
                                    GalleryCoolMetalRim.copy(alpha = 0.06f),
                                ),
                            ),
                            shape = dimCardShape,
                        )
                        .padding(horizontal = 13.dp, vertical = 11.dp),
                ) {
                    dimRows.forEach { (label, value) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = label,
                                color = InkMuted.copy(alpha = 0.90f),
                                fontSize = 10.5.sp,
                                letterSpacing = 0.8.sp,
                                modifier = Modifier.width(30.dp),
                            )
                            Canvas(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(2.5.dp),
                            ) {
                                val r = size.height * 0.5f
                                drawRoundRect(
                                    color = Color(0xFF1A1D26),
                                    cornerRadius = CornerRadius(r, r),
                                )
                                val fillW = (size.width * value.coerceIn(0f, 1f) * expandProgress).coerceAtLeast(r * 2f)
                                drawRoundRect(
                                    brush = Brush.horizontalGradient(
                                        colors = listOf(
                                            accentColor.copy(alpha = 0.52f),
                                            accentColor.copy(alpha = 0.96f),
                                        ),
                                        startX = 0f,
                                        endX = fillW,
                                    ),
                                    size = Size(fillW, size.height),
                                    cornerRadius = CornerRadius(r, r),
                                )
                                drawCircle(
                                    color = Color.White.copy(alpha = 0.55f),
                                    radius = r * 0.85f,
                                    center = Offset((fillW - r).coerceAtLeast(r), r),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 3D 实体画框 PBR 材质实时切换微圆钮条（黑胡桃实木 / 哑光黑曜石 / 拉丝香槟青铜）：
 * - 3 枚精巧物理材质圆钮（直径 22.dp 核心 + 0.5.dp 冷金属描边 + 物理弹簧选中光环）；
 * - 右侧极克制展示当前材质名，点击即时切换 `MuseumFramePbrShader` 材质并落盘同步至首页 3D 星海卡组。
 */
@Composable
private fun ExhibitFrameMaterialSwatchRow(
    selectedTheme: ExhibitMatTheme,
    onSelectTheme: (ExhibitMatTheme) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val containerShape = RoundedCornerShape(999.dp)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .clip(containerShape)
            .background(Color(0xFF090A0E).copy(alpha = 0.88f))
            .border(width = 0.5.dp, color = GalleryCoolMetalRim.copy(alpha = 0.16f), shape = containerShape)
            .padding(start = 10.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            ExhibitMatTheme.entries.forEach { theme ->
                val selected = theme == selectedTheme
                val pressScale = remember(theme.key) { Animatable(1f) }
                val ringProgress by animateFloatAsState(
                    targetValue = if (selected) 1f else 0f,
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
                    label = "frame_swatch_ring_${theme.key}",
                )
                val swatchDesc = remember(theme.materialLabel, selected) {
                    AccessibilitySemanticsContract.buildFrameSwatchDescription(
                        materialName = theme.materialLabel,
                        isSelected = selected,
                    )
                }

                // 外层 48dp 隐形热区容器包裹精确 28dp 视觉色票，兼顾视觉克制与无障碍易点性
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .semantics(mergeDescendants = true) {
                            role = Role.RadioButton
                            this.selected = selected
                            contentDescription = swatchDesc
                            onClick(label = "切换为${theme.materialLabel}画框") {
                                onSelectTheme(theme)
                                true
                            }
                        }
                        .pointerInput(theme.key, selected) {
                            detectTapGestures(
                                onPress = {
                                    scope.launch {
                                        pressScale.animateTo(0.88f, spring(dampingRatio = 0.72f, stiffness = 1200f))
                                    }
                                    val released = tryAwaitRelease()
                                    scope.launch {
                                        pressScale.animateTo(1f, spring(dampingRatio = 0.56f, stiffness = 480f))
                                    }
                                    if (released) onSelectTheme(theme)
                                },
                            )
                        },
                ) {
                    Canvas(
                        modifier = Modifier
                            .size(28.dp)
                            .graphicsLayer {
                                val s = pressScale.value
                                scaleX = s
                                scaleY = s
                            },
                    ) {
                        val center = Offset(size.width * 0.5f, size.height * 0.5f)
                        val coreRadius = 9.5.dp.toPx()

                        // 物理选中金属光环（纯弹簧插值缩放与描边强度）
                        if (ringProgress > 0.02f) {
                            val ringRadius = coreRadius + (3.2f * ringProgress).dp.toPx()
                            drawCircle(
                                color = theme.frameStyle.ridgeHighlight.copy(alpha = 0.20f * ringProgress),
                                radius = ringRadius + 1.4.dp.toPx(),
                                center = center,
                            )
                            drawCircle(
                                color = GalleryCoolMetalRim.copy(alpha = 0.85f * ringProgress),
                                radius = ringRadius,
                                center = center,
                                style = Stroke(width = 1.0.dp.toPx()),
                            )
                        }

                        // 实体 PBR 画框微材质核心（黑胡桃木纹 / 哑光黑曜石 / 拉丝香槟青铜）
                        drawCircle(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    theme.frameStyle.ridgeHighlight.copy(alpha = 0.90f),
                                    theme.frameStyle.litFace,
                                    theme.frameStyle.midFace,
                                    theme.frameStyle.shadeFace,
                                ),
                                start = Offset(center.x - coreRadius, center.y - coreRadius),
                                end = Offset(center.x + coreRadius, center.y + coreRadius),
                            ),
                            radius = coreRadius,
                            center = center,
                        )

                        // 材质表面极细光泽纹理线
                        drawLine(
                            color = Color.White.copy(alpha = if (theme == ExhibitMatTheme.PURE_MINIMAL) 0.14f else 0.24f),
                            start = Offset(center.x - coreRadius * 0.55f, center.y - coreRadius * 0.42f),
                            end = Offset(center.x + coreRadius * 0.42f, center.y - coreRadius * 0.55f),
                            strokeWidth = 0.8.dp.toPx(),
                            cap = StrokeCap.Round,
                        )

                        // 0.5.dp 精密金属描边
                        drawCircle(
                            color = GalleryCoolMetalRim.copy(alpha = if (selected) 0.55f else 0.26f),
                            radius = coreRadius,
                            center = center,
                            style = Stroke(width = 0.5.dp.toPx()),
                        )
                    }
                }
            }
        }

        // 极细竖向分隔线 + 当前实体材质名称
        Box(
            modifier = Modifier
                .width(0.6.dp)
                .height(12.dp)
                .background(GalleryHairline),
        )
        Text(
            text = selectedTheme.materialLabel,
            color = InkBody,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            letterSpacing = 0.45.sp,
            maxLines = 1,
        )
    }
}

/**
 * 展品详情页极克制原图交付金属微操条（「存到相册」与「分享」）：
 * - 延续纯黑画廊美学与 `0.5.dp` 冷金属描边语言；
 * - 复用 `Path` 零每帧分配绘制精简矢量图标，按压具备物理弹簧微缩触感反馈。
 */
@Composable
private fun ExhibitDeliveryActionRow(
    isSavingToGallery: Boolean,
    isPreparingShare: Boolean,
    onSaveToGallery: () -> Unit,
    onSharePhoto: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerShape = RoundedCornerShape(999.dp)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(containerShape)
            .background(Color(0xFF090A0E).copy(alpha = 0.88f))
            .border(width = 0.5.dp, color = GalleryCoolMetalRim.copy(alpha = 0.16f), shape = containerShape)
            .padding(horizontal = 4.dp, vertical = 3.dp),
    ) {
        ExhibitDeliveryMicroButton(
            label = if (isSavingToGallery) "存入中…" else "存到相册",
            isShareIcon = false,
            enabled = !isSavingToGallery,
            onClick = onSaveToGallery,
        )

        Box(
            modifier = Modifier
                .width(0.6.dp)
                .height(12.dp)
                .background(GalleryHairline),
        )

        ExhibitDeliveryMicroButton(
            label = if (isPreparingShare) "准备中…" else "分享",
            isShareIcon = true,
            enabled = !isPreparingShare,
            onClick = onSharePhoto,
        )
    }
}

@Composable
private fun ExhibitDeliveryMicroButton(
    label: String,
    isShareIcon: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val pressScale = remember(isShareIcon) { Animatable(1f) }
    val iconPath = remember(isShareIcon) { Path() }
    val itemShape = RoundedCornerShape(999.dp)
    val contentAlpha = if (enabled) 0.92f else 0.50f

    val actionDesc = if (isShareIcon) {
        if (enabled) "分享照片原图" else "正在准备分享照片原图"
    } else {
        if (enabled) "保存照片原图到系统相册" else "正在保存照片原图到系统相册"
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(itemShape)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = actionDesc
                if (enabled) {
                    onClick(label = label) {
                        onClick()
                        true
                    }
                }
            }
            .pointerInput(enabled, onClick) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onPress = {
                        scope.launch {
                            pressScale.animateTo(0.93f, spring(dampingRatio = 0.76f, stiffness = 1100f))
                        }
                        val released = tryAwaitRelease()
                        scope.launch {
                            pressScale.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 460f))
                        }
                        if (released) onClick()
                    },
                )
            },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier
                .graphicsLayer {
                    val s = pressScale.value
                    scaleX = s
                    scaleY = s
                }
                .padding(horizontal = 12.dp, vertical = 5.dp),
        ) {
        Canvas(modifier = Modifier.size(12.dp)) {
            val stroke = Stroke(width = 1.15.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            val tint = GalleryCoolMetalRim.copy(alpha = contentAlpha)
            iconPath.reset()
            if (isShareIcon) {
                // 极简向上外发箭头 + 托盘底框
                iconPath.moveTo(size.width * 0.5f, size.height * 0.68f)
                iconPath.lineTo(size.width * 0.5f, size.height * 0.14f)
                iconPath.moveTo(size.width * 0.28f, size.height * 0.36f)
                iconPath.lineTo(size.width * 0.5f, size.height * 0.14f)
                iconPath.lineTo(size.width * 0.72f, size.height * 0.36f)
                iconPath.moveTo(size.width * 0.18f, size.height * 0.58f)
                iconPath.lineTo(size.width * 0.18f, size.height * 0.86f)
                iconPath.lineTo(size.width * 0.82f, size.height * 0.86f)
                iconPath.lineTo(size.width * 0.82f, size.height * 0.58f)
            } else {
                // 极简向下收纳箭头 + 相册底槽
                iconPath.moveTo(size.width * 0.5f, size.height * 0.14f)
                iconPath.lineTo(size.width * 0.5f, size.height * 0.66f)
                iconPath.moveTo(size.width * 0.28f, size.height * 0.44f)
                iconPath.lineTo(size.width * 0.5f, size.height * 0.66f)
                iconPath.lineTo(size.width * 0.72f, size.height * 0.44f)
                iconPath.moveTo(size.width * 0.18f, size.height * 0.84f)
                iconPath.lineTo(size.width * 0.82f, size.height * 0.84f)
            }
            drawPath(path = iconPath, color = tint, style = stroke)
        }
        Text(
            text = label,
            color = InkBody.copy(alpha = contentAlpha),
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            letterSpacing = 0.45.sp,
            maxLines = 1,
        )
        }
    }
}

/**
 * 精致日韩胶片三段色带点缀条（呈现于画册卡片顶缘）。
 */
@Composable
private fun FilmColorRibbonStrip(
    colors: List<Color>,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(3.dp),
    ) {
        colors.forEach { color ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(color.copy(alpha = 0.85f)),
            )
        }
    }
}

/**
 * 横排模式（HORIZONTAL — 首尔/东京小众画册横排内页）。
 */
@Composable
private fun HorizontalExhibitEditorialSection(
    plateHeader: String,
    title: String,
    note: String,
    stampText: String,
    animatedRibbonColors: List<Color>,
    onRequestEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cardShape = RoundedCornerShape(16.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(GalleryCardSurface)
            .border(1.dp, GalleryHairline, cardShape),
    ) {
        // 顶缘精致胶片色带点缀
        FilmColorRibbonStrip(colors = animatedRibbonColors)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            // 仅文案区轻触进入编辑态，避免点击底部 3D 场景徽章时误触发编辑
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectTapGestures { onRequestEdit() }
                    },
            ) {
                // 现代胶片编号行 + 淡雅多巴胺三色微点
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Canvas(modifier = Modifier.size(6.dp)) {
                            drawCircle(animatedRibbonColors.first(), radius = size.minDimension * 0.5f)
                        }
                        Text(
                            text = plateHeader,
                            color = InkMuted,
                            style = TextStyle(
                                fontFamily = LifeFonts.TechMono,
                                fontWeight = FontWeight.Medium,
                                fontSize = 11.sp,
                                letterSpacing = 0.85.sp,
                                fontFeatureSettings = "tnum",
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        animatedRibbonColors.forEach { dotColor ->
                            Canvas(modifier = Modifier.size(5.dp)) { drawCircle(dotColor) }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // 清爽现代画册标题
                val hasTitle = title.isNotBlank()
                Text(
                    text = if (hasTitle) title else "给照片起个名字",
                    color = if (hasTitle) InkTitle else InkPlaceholder,
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                    lineHeight = 30.sp,
                    letterSpacing = 0.4.sp,
                )

                Spacer(modifier = Modifier.height(12.dp))

                // 呼吸感宽行距画册手记正文
                val hasNote = note.isNotBlank()
                Text(
                    text = if (hasNote) note else "写点今天的小心情吧…",
                    color = if (hasNote) InkBody else InkPlaceholder,
                    fontWeight = FontWeight.Normal,
                    fontSize = 15.sp,
                    lineHeight = 26.sp,
                    letterSpacing = 0.3.sp,
                )

                Spacer(modifier = Modifier.height(20.dp))
            }

            EditorialHairlineDivider()

            Spacer(modifier = Modifier.height(14.dp))

            // 底部现代胶片标签
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .pointerInput(Unit) {
                            detectTapGestures { onRequestEdit() }
                        },
                ) {
                    Text(
                        text = "FILM STAMP",
                        color = InkMuted.copy(alpha = 0.90f),
                        fontFamily = LifeFonts.TechMono,
                        fontSize = 9.sp,
                        letterSpacing = 1.0.sp,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stampText,
                        color = InkBody,
                        style = TextStyle(
                            fontFamily = LifeFonts.TechMono,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp,
                            letterSpacing = 0.65.sp,
                            fontFeatureSettings = "tnum",
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * 竖排模式（VERTICAL — 日韩小众画册/杂志竖排内页）。
 */
@Composable
private fun VerticalExhibitEditorialSection(
    plateHeader: String,
    title: String,
    note: String,
    colophon: String,
    matTheme: ExhibitMatTheme,
    animatedRibbonColors: List<Color>,
    animatedPageTint: Color,
    animatedMatTint: Color,
    onRequestEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(Unit) {
                    detectTapGestures { onRequestEdit() }
                },
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Canvas(modifier = Modifier.size(5.5.dp)) { drawCircle(animatedRibbonColors.first()) }
                Text(
                    text = plateHeader,
                    color = InkMuted,
                    style = TextStyle(
                        fontFamily = LifeFonts.TechMono,
                        fontWeight = FontWeight.Medium,
                        fontSize = 10.sp,
                        letterSpacing = 0.95.sp,
                        fontFeatureSettings = "tnum",
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            VerticalCuratorialText(
                title = title,
                note = note,
                colophon = colophon,
                ribbonColors = animatedRibbonColors,
                matTheme = matTheme,
                pageTintOverride = animatedPageTint,
                matTintOverride = animatedMatTint,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * 日韩小清新「首尔咖啡馆明信片」杂志竖排内页组件（左右视觉平衡 + 自上而下、从右向左）：
 * - 左侧明信片装饰区：
 *   - 左上方：极克制轻量胶片画幅角标（`35MM · FILM`）
 *   - 左下方：锚定精致「首尔咖啡馆明信片」胶片贴纸角标（半透明装饰胶带 + 圆角拍立得小标 + 多巴胺圆点 + 日期焦段 `2026.12.29 · 35MM`，联动当前 `ExhibitMatTheme` 氛围色）
 * - 右侧竖排内容区（从右向左自然展开，支持超长手记横向平滑滚动）：
 *   - 最右侧首列：现代轻盈竖排标题 + 极简多巴胺细条点缀
 *   - 左侧多列：清爽留白竖排正文
 */
@Composable
fun VerticalCuratorialText(
    title: String,
    note: String,
    colophon: String,
    modifier: Modifier = Modifier,
    ribbonColors: List<Color> = ExhibitMatTheme.CREAM_OAK.ribbonColors,
    matTheme: ExhibitMatTheme = ExhibitMatTheme.CREAM_OAK,
    pageTintOverride: Color? = null,
    matTintOverride: Color? = null,
) {
    val displayTitle = title.trim().ifEmpty { "给照片起个名字" }
    val titleChars = remember(displayTitle) {
        displayTitle.map { VerticalCuratorialLayout.mapVerticalPunctuation(it).toString() }
    }
    val bodyColumns = remember(note) {
        val raw = VerticalCuratorialLayout.splitColumns(note, maxCharsPerColumn = 11)
        if (raw.isEmpty()) {
            VerticalCuratorialLayout.splitColumns("写点今天的小心情吧…", maxCharsPerColumn = 11)
        } else {
            raw
        }
    }
    val hasNote = note.isNotBlank()
    val hasTitle = title.isNotBlank()
    val isCjkColophon = remember(colophon) {
        colophon.any { ch -> ch in '\u4E00'..'\u9FFF' || ch in '\u3400'..'\u4DBF' }
    }
    val postcardStamp = remember(colophon) {
        VerticalCuratorialLayout.formatPostcardStamp(colophon = colophon, focalLengthLabel = "35MM")
    }

    val scrollState = rememberScrollState()
    val cardShape = RoundedCornerShape(16.dp)
    val accentPrimary = ribbonColors.firstOrNull() ?: AccentSunOrange
    val accentSecondary = ribbonColors.getOrElse(1) { AccentSoftMint }
    val accentTertiary = ribbonColors.getOrElse(2) { AccentSakuraPink }

    // 纯净奶白杂志明信片内页卡 + 顶缘精致胶片色带 + 左右平衡呼吸感构图
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(GalleryCardSurface)
            .border(1.dp, GalleryHairline, cardShape),
    ) {
        FilmColorRibbonStrip(colors = ribbonColors)

        Row(
            verticalAlignment = Alignment.Top,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 232.dp)
                .height(IntrinsicSize.Min)
                .padding(start = 16.dp, end = 14.dp, top = 16.dp, bottom = 16.dp),
        ) {
            // 左侧：首尔咖啡馆明信片角标区（左上轻量胶片画幅角标 + 左下角锚定拍立得贴纸）
            Column(
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.Start,
                modifier = Modifier
                    .fillMaxHeight()
                    .width(126.dp)
                    .padding(end = 8.dp),
            ) {
                // 左上方：极克制轻量胶片画幅角标 `35MM · FILM`
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background((pageTintOverride ?: matTheme.pageTint).copy(alpha = 0.85f))
                        .border(0.75.dp, GalleryHairline, RoundedCornerShape(6.dp))
                        .padding(horizontal = 7.dp, vertical = 4.dp),
                ) {
                    Canvas(modifier = Modifier.size(4.5.dp)) {
                        drawCircle(accentPrimary)
                    }
                    Text(
                        text = "35MM · FILM",
                        color = InkMuted,
                        style = TextStyle(
                            fontFamily = LifeFonts.TechMono,
                            fontWeight = FontWeight.Medium,
                            fontSize = 8.5.sp,
                            letterSpacing = 0.7.sp,
                            fontFeatureSettings = "tnum",
                        ),
                        maxLines = 1,
                    )
                }

                // 左下方：锚定精致「首尔咖啡馆明信片」胶片贴纸角标（柔和装饰胶带 + 圆角拍立得小标）
                Box(
                    contentAlignment = Alignment.TopCenter,
                    modifier = Modifier.padding(top = 18.dp),
                ) {
                    // 圆角拍立得明信片小标卡片（联动当前 ExhibitMatTheme 氛围色）
                    val stickerShape = RoundedCornerShape(10.dp)
                    Column(
                        horizontalAlignment = Alignment.Start,
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .fillMaxWidth()
                            .clip(stickerShape)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color(0xFF0F1014),
                                        Color(0xFF08090C),
                                    )
                                )
                            )
                            .border(0.9.dp, GalleryHairline, stickerShape)
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                    ) {
                        // 拍立得贴纸内部顶部：多巴胺三色微点 + 极简画册标识
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(3.5.dp)) {
                                Canvas(modifier = Modifier.size(4.5.dp)) { drawCircle(accentPrimary) }
                                Canvas(modifier = Modifier.size(4.5.dp)) { drawCircle(accentSecondary) }
                                Canvas(modifier = Modifier.size(4.5.dp)) { drawCircle(accentTertiary) }
                            }
                            Text(
                                text = "POSTCARD",
                                color = InkMuted.copy(alpha = 0.88f),
                                fontFamily = LifeFonts.TechMono,
                                fontWeight = FontWeight.Medium,
                                fontSize = 7.5.sp,
                                letterSpacing = 0.7.sp,
                                maxLines = 1,
                            )
                        }

                        Spacer(modifier = Modifier.height(7.dp))

                        // 极细横线分隔，营造明信片邮戳质感
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(0.6.dp)
                                .background(GalleryHairline),
                        )

                        Spacer(modifier = Modifier.height(7.dp))

                        if (isCjkColophon) {
                            Text(
                                text = postcardStamp,
                                color = InkBody,
                                fontFamily = FontFamily.SansSerif,
                                fontWeight = FontWeight.Medium,
                                fontSize = 10.5.sp,
                                lineHeight = 14.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = "35MM · FILM",
                                color = accentPrimary.copy(alpha = 0.92f),
                                style = TextStyle(
                                    fontFamily = LifeFonts.TechMono,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 8.sp,
                                    letterSpacing = 0.6.sp,
                                    fontFeatureSettings = "tnum",
                                ),
                                maxLines = 1,
                            )
                        } else {
                            Text(
                                text = postcardStamp,
                                color = InkTitle.copy(alpha = 0.86f),
                                style = TextStyle(
                                    fontFamily = LifeFonts.TechMono,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 8.8.sp,
                                    letterSpacing = 0.35.sp,
                                    fontFeatureSettings = "tnum",
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = matTheme.displayLabel,
                                color = InkMuted,
                                fontFamily = FontFamily.SansSerif,
                                fontWeight = FontWeight.Normal,
                                fontSize = 9.5.sp,
                                letterSpacing = 0.3.sp,
                                maxLines = 1,
                            )
                        }
                    }

                    // 顶部居中柔和半透明装饰胶带（Washi Tape），轻微倾斜营造手作明信片质感
                    Box(
                        modifier = Modifier
                            .width(34.dp)
                            .height(10.dp)
                            .graphicsLayer { rotationZ = -3.2f }
                            .clip(RoundedCornerShape(2.5.dp))
                            .background(accentSecondary.copy(alpha = 0.30f))
                            .border(0.5.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(2.5.dp)),
                    )
                }
            }

            // 右侧：自上而下、从右向左的优雅竖排手记与标题区（短文平衡、长文支持横向滚动）
            Box(
                contentAlignment = Alignment.TopEnd,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .drawWithContent {
                        drawContent()
                        val fadeW = 20.dp.toPx().coerceAtMost(size.width * 0.25f)
                        if (scrollState.canScrollForward && fadeW > 1f) {
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(GalleryCardSurface.copy(alpha = 0.94f), Color.Transparent),
                                    startX = 0f,
                                    endX = fadeW,
                                ),
                                topLeft = Offset.Zero,
                                size = Size(fadeW, size.height),
                            )
                        }
                        if (scrollState.canScrollBackward && fadeW > 1f) {
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(Color.Transparent, GalleryCardSurface.copy(alpha = 0.94f)),
                                    startX = size.width - fadeW,
                                    endX = size.width,
                                ),
                                topLeft = Offset(size.width - fadeW, 0f),
                                size = Size(fadeW, size.height),
                            )
                        }
                    },
            ) {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(scrollState, reverseScrolling = true)
                        .padding(vertical = 4.dp, horizontal = 2.dp),
                ) {
                    // 视觉中部：正文多列（反转以实现逻辑索引 0 紧邻最右侧首列，干净留白无格线）
                    val visualBodyColumns = bodyColumns.reversed()
                    visualBodyColumns.forEach { columnChars ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp),
                        ) {
                            columnChars.forEach { ch ->
                                val opticalMod = if (VerticalCuratorialLayout.needsTopRightOpticalOffset(ch)) {
                                    Modifier.offset(x = 3.dp, y = (-2).dp)
                                } else {
                                    Modifier
                                }
                                Text(
                                    text = ch,
                                    color = if (hasNote) InkBody else InkPlaceholder,
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 15.sp,
                                    lineHeight = 23.sp,
                                    modifier = opticalMod,
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    // 视觉最右侧：首列（现代清爽竖排标题 + 极简多巴胺细条）
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(start = 6.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(14.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(accentPrimary),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        titleChars.forEach { ch ->
                            val opticalMod = if (VerticalCuratorialLayout.needsTopRightOpticalOffset(ch)) {
                                Modifier.offset(x = 3.5.dp, y = (-2.5).dp)
                            } else {
                                Modifier
                            }
                            Text(
                                text = ch,
                                color = if (hasTitle) InkTitle else InkPlaceholder,
                                fontFamily = FontFamily.SansSerif,
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp,
                                lineHeight = 28.sp,
                                modifier = opticalMod,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 清爽现代的画册就地编辑卡片（无弹窗、无刺眼蓝色系统下划线）。
 */
@Composable
private fun MuseumExhibitEditorCard(
    recordId: String,
    title: String,
    onTitleChange: (String) -> Unit,
    note: String,
    onNoteChange: (String) -> Unit,
    stampText: String,
    onStampTextChange: (String) -> Unit,
    currentLayout: String,
    tactile: TactileEngine,
    onDone: () -> Unit,
    onDelete: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var confirmDeleteArmed by remember(recordId) { mutableStateOf(false) }
    val cardShape = RoundedCornerShape(16.dp)
    val layoutLabel = if (currentLayout == MemoryRecord.EDITORIAL_LAYOUT_VERTICAL) {
        "竖版手账"
    } else {
        "横版画册"
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(GalleryCardSurface)
            .border(1.dp, GalleryHairline, cardShape)
            .padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Canvas(modifier = Modifier.size(6.dp)) { drawCircle(AccentSunOrange) }
                Text(
                    text = "PHOTO NOTE · 写点什么",
                    color = InkMuted,
                    fontFamily = LifeFonts.TechMono,
                    fontSize = 10.sp,
                    letterSpacing = 0.8.sp,
                )
            }
            Text(
                text = layoutLabel,
                color = AccentSoftMint,
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                letterSpacing = 0.4.sp,
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 1. 照片名字
        Text(
            text = "照片名字",
            color = InkMuted,
            fontSize = 11.sp,
            letterSpacing = 0.5.sp,
        )
        Spacer(modifier = Modifier.height(6.dp))
        CuratorialInlineField(
            value = title,
            onValueChange = onTitleChange,
            placeholder = "给照片起个名字",
            textStyle = TextStyle(
                color = InkTitle,
                fontWeight = FontWeight.SemiBold,
                fontSize = 19.sp,
                letterSpacing = 0.4.sp,
            ),
            singleLine = true,
        )

        Spacer(modifier = Modifier.height(18.dp))

        // 2. 今日小心情
        Text(
            text = "今日小心情",
            color = InkMuted,
            fontSize = 11.sp,
            letterSpacing = 0.5.sp,
        )
        Spacer(modifier = Modifier.height(6.dp))
        CuratorialInlineField(
            value = note,
            onValueChange = onNoteChange,
            placeholder = "写点今天的小心情吧…",
            textStyle = TextStyle(
                color = InkBody,
                fontWeight = FontWeight.Normal,
                fontSize = 15.sp,
                lineHeight = 25.sp,
                letterSpacing = 0.2.sp,
            ),
            singleLine = false,
            minLines = 4,
        )

        Spacer(modifier = Modifier.height(18.dp))

        // 3. 胶片日期
        Text(
            text = "胶片日期",
            color = InkMuted,
            fontSize = 11.sp,
            letterSpacing = 0.5.sp,
        )
        Spacer(modifier = Modifier.height(6.dp))
        CuratorialInlineField(
            value = stampText,
            onValueChange = onStampTextChange,
            placeholder = "2026.12.29 · 35MM",
            textStyle = TextStyle(
                color = InkBody,
                fontFamily = LifeFonts.TechMono,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                letterSpacing = 0.6.sp,
                fontFeatureSettings = "tnum",
            ),
            singleLine = true,
        )

        Spacer(modifier = Modifier.height(20.dp))

        // 底部保存操作胶囊
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(999.dp))
                .background(AccentSunOrange)
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    contentDescription = "保存照片手记"
                    onClick(label = "保存照片手记") {
                        onDone()
                        true
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures { onDone() }
                }
                .padding(vertical = 12.dp),
        ) {
            Text(
                text = "保存好啦",
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                letterSpacing = 0.6.sp,
            )
        }

        if (onDelete != null) {
            Spacer(modifier = Modifier.height(10.dp))
            val deleteShape = RoundedCornerShape(999.dp)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clip(deleteShape)
                    .background(
                        if (confirmDeleteArmed) Color(0xFF3A151B) else Color(0xFF0F1014),
                    )
                    .border(
                        width = 1.dp,
                        color = if (confirmDeleteArmed) Color(0xFFFF6B5B) else Color(0xFF2B242A),
                        shape = deleteShape,
                    )
                    .semantics(mergeDescendants = true) {
                        role = Role.Button
                        contentDescription = if (confirmDeleteArmed) "确认移出画廊，移出后数秒内可撤销" else "移除照片"
                        onClick(label = if (confirmDeleteArmed) "确认移除" else "移除照片") {
                            if (confirmDeleteArmed) {
                                onDelete()
                            } else {
                                tactile.haptic(HapticCue.TICK)
                                confirmDeleteArmed = true
                            }
                            true
                        }
                    }
                    .pointerInput(confirmDeleteArmed, onDelete) {
                        detectTapGestures {
                            if (confirmDeleteArmed) {
                                onDelete()
                            } else {
                                tactile.haptic(HapticCue.TICK)
                                confirmDeleteArmed = true
                            }
                        }
                    }
                    .padding(vertical = 10.dp),
            ) {
                Text(
                    text = if (confirmDeleteArmed) "再点一次移除这张照片" else "移除照片",
                    color = if (confirmDeleteArmed) Color(0xFFFF9A8E) else Color(0xFFD6B8C0),
                    fontWeight = if (confirmDeleteArmed) FontWeight.SemiBold else FontWeight.Medium,
                    fontSize = 12.5.sp,
                    letterSpacing = 0.4.sp,
                )
            }
        }
    }
}

/**
 * 清爽现代内联输入框（使用日光橘细光标与浅灰微细底线）。
 */
@Composable
private fun CuratorialInlineField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    textStyle: TextStyle,
    singleLine: Boolean,
    minLines: Int = 1,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = textStyle,
            singleLine = singleLine,
            minLines = minLines,
            cursorBrush = SolidColor(AccentSunOrange),
            decorationBox = { innerTextField ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                ) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = textStyle.copy(color = InkPlaceholder),
                        )
                    }
                    innerTextField()
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.8.dp)
                .background(GalleryHairline),
        )
    }
}
