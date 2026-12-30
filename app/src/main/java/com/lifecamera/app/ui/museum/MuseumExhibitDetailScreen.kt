package com.lifecamera.app.ui.museum

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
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
import coil.imageLoader
import coil.request.Disposable
import coil.request.ImageRequest
import coil.size.Precision
import com.lifecamera.app.LifeCameraApplication
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.PhotoAmbientColorExtractor
import com.lifecamera.app.data.PhotoExifContract
import com.lifecamera.app.data.PhotoExifSnapshot
import com.lifecamera.app.data.PhotoExportOutcome
import com.lifecamera.app.data.PhotoRarity
import com.lifecamera.app.data.PhotoRating
import com.lifecamera.app.data.PhotoStorage
import com.lifecamera.app.shaders.museumMicroCementWallBackground
import com.lifecamera.app.ui.accessibility.AccessibilitySemanticsContract
import com.lifecamera.app.ui.detail.EditorialColophonRow
import com.lifecamera.app.ui.detail.EditorialMagazineLayoutContract
import com.lifecamera.app.ui.detail.EditorialNoteTypographyContract
import com.lifecamera.app.ui.detail.EditorialQuickStamp
import com.lifecamera.app.ui.detail.EditorialShareCardContract
import com.lifecamera.app.ui.detail.EditorialShareCardRenderer
import com.lifecamera.app.ui.detail.EditorialSpreadMotionContract
import com.lifecamera.app.ui.exhibit.ExhibitPagerAction
import com.lifecamera.app.ui.exhibit.ExhibitPagerGestureContract
import com.lifecamera.app.ui.layout.EdgeToEdgeInsetsContract
import com.lifecamera.app.ui.perf.CraftRenderBudget
import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.perf.ThermalAndBatteryCraftContract
import com.lifecamera.app.ui.theme.ContrastTypographyContract
import com.lifecamera.app.ui.theme.LifeFonts
import com.lifecamera.app.ui.theme.MuseumTypographyTokens
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot

// 高级杂志暗黑画册底纸与排印色阶（零圆角卡片，全色阶满足 WCAG AA/AAA）
private val EditorialPaperBlack = Color(0xFF010102)
private val GalleryCoolMetalRim = Color(0xFFDCE4F2)
private val EditorialHeadlineColor = Color(0xFFF5F3EE)
private val EditorialLeadColor = Color(0xFFCFCAC0)
private val EditorialBodyColor = Color(0xFFE8E4DC)
private val AccentSunOrange = Color(0xFFFF6B3D)
private val AccentSoftMint = Color(0xFF4BE3C1)

/**
 * 3D 实体画框与卡纸材质映射（与首页 3D 扇形卡组及持久化偏好同源同步）：
 * 黑胡桃木 / 阳极黑曜石 / 拉丝青铜。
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
        materialLabel = "黑胡桃木",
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
        materialLabel = "阳极黑曜石",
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
        materialLabel = "拉丝青铜",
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
 * 保留纯 Kotlin 排印辅助函数（供历史单元测试兼容，不再作为 UI 版式入口）。
 */
object VerticalCuratorialLayout {
    private val LINE_START_PROHIBITED: Set<Char> = setOf(
        '，', '。', '、', '；', '：', '！', '？', '》', '」', '』', '】', '）', '”', '’',
        ',', '.', ';', ':', '!', '?', ')',
        '︐', '︒', '︑', '︔', '︓', '︕', '︖', '︾', '﹂', '﹄', '︼', '︶',
    )

    private val TOP_RIGHT_OPTICAL_PUNCTUATION: Set<Char> = setOf(
        '︐', '︒', '︑', '︔', '︓', '︕', '︖', '，', '。', '、', '；', '：', '！', '？',
    )

    fun splitColumns(text: String, maxCharsPerColumn: Int = 12): List<List<String>> {
        val safeLimit = maxCharsPerColumn.coerceAtLeast(1)
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n').trim()
        if (normalized.isEmpty()) return emptyList()
        val result = mutableListOf<List<String>>()
        for (paragraph in normalized.split('\n')) {
            val trimmed = paragraph.trim()
            if (trimmed.isEmpty()) continue
            val mappedChars = trimmed.map { mapVerticalPunctuation(it) }
            var index = 0
            while (index < mappedChars.size) {
                var end = (index + safeLimit).coerceAtMost(mappedChars.size)
                while (end < mappedChars.size && mappedChars[end] in LINE_START_PROHIBITED) {
                    end++
                }
                result.add(mappedChars.subList(index, end).map { it.toString() })
                index = end
            }
        }
        return result
    }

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

    fun needsTopRightOpticalOffset(glyph: String): Boolean =
        glyph.length == 1 && glyph[0] in TOP_RIGHT_OPTICAL_PUNCTUATION

    fun formatPlateHeader(exhibitNumber: Int, stampText: String, timestampMillis: Long): String {
        val plateNo = exhibitNumber.coerceAtLeast(1).toString().padStart(2, '0')
        val meta = stampText.trim().ifEmpty {
            val dateStr = SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date(timestampMillis))
            "$dateStr · 35MM"
        }
        return "NO.$plateNo · $meta"
    }

    fun formatVerticalColophon(stampText: String, timestampMillis: Long): String {
        val custom = stampText.trim()
        val hasCjk = custom.any { ch -> ch in '\u4E00'..'\u9FFF' || ch in '\u3400'..'\u4DBF' }
        if (hasCjk) return custom
        return SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date(timestampMillis))
    }

    fun formatPostcardStamp(colophon: String, focalLengthLabel: String = "35MM"): String {
        val trimmed = colophon.trim()
        if (trimmed.isEmpty()) return focalLengthLabel
        val hasCjk = trimmed.any { ch -> ch in '\u4E00'..'\u9FFF' || ch in '\u3400'..'\u4DBF' }
        return if (hasCjk || trimmed.contains(focalLengthLabel, ignoreCase = true)) {
            trimmed
        } else {
            "$trimmed · $focalLengthLabel"
        }
    }
}

private enum class InlineEditTarget {
    NONE,
    TITLE,
    NOTE,
}

/**
 * 第 50 轮推倒重做：高级杂志风摄影画册展品详情页（Cereal / Kinfolk / MUBI / Cosmos / Apple News+ Editorial Monograph）
 *
 * 视觉与工程规范：
 * - 去卡片化：纯 `#010102` 暗黑画册底纸，零圆角矩形卡片堆叠，仅以 `0.5.dp` 极细建筑分割线与留白划分版面；
 * - 顶部杂志眉标栏（Running Head）：左极简无底块返回、中 `NO. 01 / 03` 等宽 `tnum` 期号、右单行保存/分享/移出图标（全 `>= 48.dp` 热区）；
 * - 画作主图版心：保留 3D PBR 画框、自适应画幅比例、共享元素无缝过渡、光学放大镜、左右滑切页与下拉弹性退回，正下方直嵌无容器 Print-Studio 3 色票材质微条；
 * - 非对称杂志跨页区：左窄副栏（`PLATE 01` + `2.dp×28.dp` 7 级稀有度竖色标 + 稀有度中文名）+ 右主内容栏（`28.sp` `FontFamily.Serif` 无框可编辑标题 + 暖象牙 `#CFCAC0` 导语 + `#E8E4DC` 无框可编辑随记）；
 * - 底部出版级 2×2 版权页 Colophon（`光学` / `画幅` / `时刻` / `装裱`，全 `tnum` 等宽对齐）。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun MuseumExhibitDetailScreen(
    record: MemoryRecord,
    exhibitNumber: Int,
    frameStyle: MuseumFrameStyle,
    tactile: TactileEngine,
    tiltX: Float = 0f,
    tiltY: Float = 0f,
    tiltXProvider: (() -> Float)? = null,
    tiltYProvider: (() -> Float)? = null,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onSaveRecord: (MemoryRecord) -> Unit,
    onDeleteRecord: ((MemoryRecord) -> Unit)? = null,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    records: List<MemoryRecord> = listOf(record),
    totalExhibitCount: Int = 1,
    onNavigateExhibit: ((Int) -> Unit)? = null,
    craftRenderBudget: CraftRenderBudget = ThermalAndBatteryCraftContract.budgetFor(CraftRenderTier.ULTRA),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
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

    // 无框原地沉浸编辑状态（350ms 防抖静默落盘 + 失焦/返回/切展品即时冲刷保存）
    var editTarget by remember(record.id) { mutableStateOf(InlineEditTarget.NONE) }
    val isEditing = editTarget != InlineEditTarget.NONE
    var draftTitle by remember(record.id) { mutableStateOf(record.title) }
    var draftNote by remember(record.id) { mutableStateOf(record.note) }
    var lastSavedTitle by remember(record.id) { mutableStateOf(record.title) }
    var lastSavedNote by remember(record.id) { mutableStateOf(record.note) }
    var preEditTitle by remember(record.id) { mutableStateOf(record.title) }
    var preEditNote by remember(record.id) { mutableStateOf(record.note) }
    var currentMatTheme by remember(record.id, frameStyle) {
        mutableStateOf(ExhibitMatTheme.resolveForRecord(record, frameStyle))
    }
    var preEditMatTheme by remember(record.id, frameStyle) {
        mutableStateOf(ExhibitMatTheme.resolveForRecord(record, frameStyle))
    }
    var showRatingMetrics by remember(record.id) { mutableStateOf(false) }

    val latestRecord by rememberUpdatedState(record)
    val latestOnSaveRecord by rememberUpdatedState(onSaveRecord)
    val latestDraftTitle by rememberUpdatedState(draftTitle)
    val latestDraftNote by rememberUpdatedState(draftNote)
    val latestLastSavedTitle by rememberUpdatedState(lastSavedTitle)
    val latestLastSavedNote by rememberUpdatedState(lastSavedNote)
    val latestMatTheme by rememberUpdatedState(currentMatTheme)

    val titleFocusRequester = remember(record.id) { FocusRequester() }
    val noteFocusRequester = remember(record.id) { FocusRequester() }

    // 异步非阻塞加载真实 EXIF 快照
    var exifSnapshot by remember(record.id, record.photoPath) {
        mutableStateOf<PhotoExifSnapshot?>(null)
    }
    LaunchedEffect(record.id, record.photoPath) {
        exifSnapshot = PhotoStorage.readPhotoExifSnapshot(record.photoPath)
    }

    // 光学放大镜状态（双指 1.0×~3.5×、双击 1.0×↔2.25×、钳位平移）
    val loupeScale = remember(record.id) { Animatable(ExhibitLoupeContract.MIN_SCALE) }
    val loupeOffsetX = remember(record.id) { Animatable(0f) }
    val loupeOffsetY = remember(record.id) { Animatable(0f) }
    var artworkSizePx by remember(record.id) { mutableStateOf(IntSize.Zero) }
    val isLoupeZoomed = loupeScale.value > ExhibitLoupeContract.ZOOM_ACTIVE_THRESHOLD

    // 顶部下拉弹性退回画廊物理状态
    val pullDismissDragPx = remember(record.id) { Animatable(0f) }
    val dismissThresholdPx = with(density) { ExhibitLoupeContract.DEFAULT_DISMISS_THRESHOLD_DP.dp.toPx() }
    val pullDismissFeedback = ExhibitLoupeContract.computePullToDismissFeedback(
        dragDownPx = pullDismissDragPx.value,
        thresholdPx = dismissThresholdPx,
        isZoomed = isLoupeZoomed || isEditing,
        isAtScrollTop = scrollState.value == 0,
    )

    // 展品左右滑屏切页状态
    val safeTotalExhibitCount = totalExhibitCount.coerceAtLeast(1)
    val currentExhibitIndex = (exhibitNumber - 1).coerceIn(0, safeTotalExhibitCount - 1)
    val pagerOffsetPx = remember { Animatable(0f) }
    var pagerViewportWidthPx by remember { mutableFloatStateOf(1080f) }
    var isPagerEdgeDamped by remember { mutableStateOf(false) }
    var isPagerDragging by remember { mutableStateOf(false) }
    var pagerSettleJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(record.id) {
        scrollState.scrollTo(0)
        pullDismissDragPx.snapTo(0f)
    }

    fun flushEditorialEdits(
        normalizeAndSyncDraft: Boolean,
        forcePersist: Boolean = false,
    ): Boolean {
        val normalizedTitle = EditorialNoteTypographyContract.normalizeCommittedTitle(draftTitle)
        val normalizedNote = EditorialNoteTypographyContract.normalizeCommittedNote(draftNote)
        if (normalizeAndSyncDraft) {
            draftTitle = normalizedTitle
            draftNote = normalizedNote
        }
        val hasTextChanges = EditorialNoteTypographyContract.hasUnsavedEditorialChanges(
            savedTitle = lastSavedTitle,
            savedNote = lastSavedNote,
            draftTitle = normalizedTitle,
            draftNote = normalizedNote,
        )
        val hasFrameChanges = record.matTheme != currentMatTheme.key ||
            record.frameStyle != currentMatTheme.frameStyle.name
        if (!hasTextChanges && !hasFrameChanges && !forcePersist) {
            return false
        }
        lastSavedTitle = normalizedTitle
        lastSavedNote = normalizedNote
        onSaveRecord(
            record.copy(
                title = normalizedTitle,
                note = normalizedNote,
                matTheme = currentMatTheme.key,
                frameStyle = currentMatTheme.frameStyle.name,
            ),
        )
        return true
    }

    fun navigateToAdjacentExhibit(targetIndex: Int, entryDirectionSign: Float) {
        val navigate = onNavigateExhibit ?: return
        val clampedTarget = targetIndex.coerceIn(0, safeTotalExhibitCount - 1)
        if (clampedTarget == currentExhibitIndex) return
        flushEditorialEdits(normalizeAndSyncDraft = true)
        if (isEditing) {
            focusManager.clearFocus()
            editTarget = InlineEditTarget.NONE
        }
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
    val safePagerWidthPx = pagerViewportWidthPx.coerceAtLeast(1f)
    val spreadDragFraction = (pagerSwipeFeedback.dampedOffsetPx / safePagerWidthPx).coerceIn(-1f, 1f)
    val spreadParallax = EditorialSpreadMotionContract.computeSpreadParallaxTransform(
        dragFraction = spreadDragFraction,
        isAtStart = currentExhibitIndex == 0,
        isAtEnd = currentExhibitIndex == safeTotalExhibitCount - 1,
    )
    val prevExhibitRecord = remember(records, currentExhibitIndex) {
        records.getOrNull(currentExhibitIndex - 1)
    }
    val nextExhibitRecord = remember(records, currentExhibitIndex) {
        records.getOrNull(currentExhibitIndex + 1)
    }

    // 静默预提取当前及 ±1 相邻展品的主氛围色板，确保左右切页首帧即可进行 OKLab 最短色相弧实时插值
    var auraPaletteCacheRevision by remember { mutableIntStateOf(0) }
    LaunchedEffect(
        record.id,
        record.photoPath,
        prevExhibitRecord?.id,
        prevExhibitRecord?.photoPath,
        nextExhibitRecord?.id,
        nextExhibitRecord?.photoPath,
    ) {
        val candidates = listOfNotNull(record, nextExhibitRecord, prevExhibitRecord)
        for (candidate in candidates) {
            if (PhotoAmbientColorExtractor.getCached(candidate.id) == null) {
                PhotoAmbientColorExtractor.extractForMemory(
                    memoryId = candidate.id,
                    photoPath = candidate.photoPath,
                )
                auraPaletteCacheRevision++
            }
        }
    }

    // 相邻展品 ±1 静默 Coil 高清预取：按设备缓存预算 maxDisplayDecodePx 预热内存与尺寸缓存，翻页 0ms 无白闪
    LaunchedEffect(record.id, records.size) {
        val prefetchPaths = EditorialSpreadMotionContract.computeAdjacentPrefetchPaths(
            records = records,
            currentIndex = currentExhibitIndex,
        )
        if (prefetchPaths.isEmpty()) return@LaunchedEffect
        val decodePx = LifeCameraApplication.activeCacheBudget.maxDisplayDecodePx
        val imageLoader = context.imageLoader
        val disposables = ArrayList<Disposable>(prefetchPaths.size)
        try {
            for (path in prefetchPaths) {
                if (PhotoStorage.getCachedPhotoDimensions(path) == null) {
                    launch { PhotoStorage.probePhotoDimensions(path) }
                }
                val request = ImageRequest.Builder(context)
                    .data(File(path))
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

    fun resolveExhibitAuraAccentArgb(target: MemoryRecord): Int {
        val cached = PhotoAmbientColorExtractor.getCached(target.id)
        if (cached != null) {
            return AmbientAuraInterpolationContract.fromPhotoAmbientPalette(cached).primaryArgb
        }
        return (target.rating?.resolvedRarity() ?: PhotoRarity.COMMON).primaryColor.toArgb()
    }
    @Suppress("UNUSED_VARIABLE")
    val auraRevisionTick = auraPaletteCacheRevision
    val currentAuraAccentArgb = resolveExhibitAuraAccentArgb(record)
    val prevAuraAccentArgb = prevExhibitRecord?.let(::resolveExhibitAuraAccentArgb)
    val nextAuraAccentArgb = nextExhibitRecord?.let(::resolveExhibitAuraAccentArgb)
    val resolvedSwipeAuraColor = Color(
        EditorialSpreadMotionContract.resolveEditorialSwipeAuraColor(
            currentAccentArgb = currentAuraAccentArgb,
            prevAccentArgb = prevAuraAccentArgb,
            nextAccentArgb = nextAuraAccentArgb,
            dragFraction = spreadDragFraction,
        ),
    )
    val currentRarityForHarmony = record.rating?.resolvedRarity() ?: PhotoRarity.COMMON
    val frameMaterialRecommendation = remember(currentAuraAccentArgb) {
        ExhibitFrameHarmonyContract.recommendFrameMaterialForPhoto(currentAuraAccentArgb)
    }
    val editorialAccentHarmony = remember(currentRarityForHarmony, resolvedSwipeAuraColor) {
        ExhibitFrameHarmonyContract.computeEditorialAccentHarmony(
            rarityPrimaryArgb = currentRarityForHarmony.primaryColor.toArgb(),
            raritySecondaryArgb = currentRarityForHarmony.secondaryColor.toArgb(),
            ambientAuraArgb = resolvedSwipeAuraColor.toArgb(),
            rarityTierIndex = currentRarityForHarmony.tierIndex,
        )
    }

    val issueProgressTarget = EditorialSpreadMotionContract.computeIssueProgressFraction(
        currentIndex = currentExhibitIndex,
        totalCount = safeTotalExhibitCount,
    )
    val animatedIssueProgress by animateFloatAsState(
        targetValue = issueProgressTarget,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 360f),
        label = "editorial_issue_progress",
    )

    // 轻量物理弹簧微反馈胶囊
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

    fun handleShareEditorialCard() {
        if (isPreparingShare) return
        isPreparingShare = true
        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.78f)
        scope.launch {
            val shareUri = try {
                val renderedCard = EditorialShareCardRenderer.renderAndCacheShareCard(
                    context = context,
                    photoPath = record.photoPath,
                    recordId = record.id,
                    title = latestDraftTitle.ifBlank { record.title },
                    timestampMillis = record.timestampMillis,
                    frameStyle = latestMatTheme.frameStyle,
                    exifSnapshot = exifSnapshot,
                    photoDominantArgb = currentAuraAccentArgb,
                )
                if (renderedCard != null) {
                    PhotoStorage.createShareableCardUri(
                        context = context,
                        cardFile = renderedCard,
                    )
                } else {
                    null
                }
            } finally {
                isPreparingShare = false
            }
            if (shareUri == null) {
                tactile.haptic(HapticCue.TICK)
                showSpringFeedbackToast("装裱画册卡片生成失败", isError = true)
                return@launch
            }
            tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.TICK, volume = 0.76f)
            val chooserIntent = PhotoStorage.createPhotoShareChooserIntent(
                shareUri = shareUri,
                chooserTitle = EditorialShareCardContract.LONG_CLICK_SHARE_CARD_LABEL,
            )
            val launched = runCatching { context.startActivity(chooserIntent) }.isSuccess
            if (!launched) {
                showSpringFeedbackToast("暂时打不开分享面板", isError = true)
            }
        }
    }

    fun handleDeleteExhibit() {
        val deleteCallback = onDeleteRecord ?: return
        editTarget = InlineEditTarget.NONE
        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.76f)
        deleteCallback(record)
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

    LaunchedEffect(editTarget) {
        if (editTarget != InlineEditTarget.NONE) {
            resetLoupe()
            pullDismissDragPx.snapTo(0f)
            delay(40L)
            when (editTarget) {
                InlineEditTarget.TITLE -> runCatching { titleFocusRequester.requestFocus() }
                InlineEditTarget.NOTE -> runCatching { noteFocusRequester.requestFocus() }
                InlineEditTarget.NONE -> Unit
            }
        }
    }

    LaunchedEffect(
        record.title,
        record.note,
        record.matTheme,
        record.frameStyle,
        isEditing,
    ) {
        if (!isEditing) {
            draftTitle = record.title
            draftNote = record.note
            lastSavedTitle = record.title
            lastSavedNote = record.note
            currentMatTheme = ExhibitMatTheme.resolveForRecord(record, frameStyle)
        }
    }

    // 350ms 防抖静默自动落盘：仅将清洗后的内容静默持久化，绝不回写草稿以免干扰中文输入法组合态
    LaunchedEffect(record.id, isEditing, draftTitle, draftNote) {
        if (!isEditing) return@LaunchedEffect
        if (!EditorialNoteTypographyContract.hasUnsavedEditorialChanges(
                savedTitle = lastSavedTitle,
                savedNote = lastSavedNote,
                draftTitle = draftTitle,
                draftNote = draftNote,
            )
        ) {
            return@LaunchedEffect
        }
        delay(EditorialNoteTypographyContract.AUTO_SAVE_DEBOUNCE_MS)
        flushEditorialEdits(normalizeAndSyncDraft = false)
    }

    // 切换展品或离场销毁时即时冲刷未保存草稿，彻底杜绝创作丢失
    DisposableEffect(record.id) {
        onDispose {
            val normalizedTitle = EditorialNoteTypographyContract.normalizeCommittedTitle(latestDraftTitle)
            val normalizedNote = EditorialNoteTypographyContract.normalizeCommittedNote(latestDraftNote)
            if (EditorialNoteTypographyContract.hasUnsavedEditorialChanges(
                    savedTitle = latestLastSavedTitle,
                    savedNote = latestLastSavedNote,
                    draftTitle = normalizedTitle,
                    draftNote = normalizedNote,
                )
            ) {
                latestOnSaveRecord(
                    latestRecord.copy(
                        title = normalizedTitle,
                        note = normalizedNote,
                        matTheme = latestMatTheme.key,
                        frameStyle = latestMatTheme.frameStyle.name,
                    ),
                )
            }
        }
    }

    fun beginInlineEdit(target: InlineEditTarget) {
        if (!isEditing) {
            preEditTitle = lastSavedTitle
            preEditNote = lastSavedNote
            preEditMatTheme = currentMatTheme
        }
        tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.TICK, volume = 0.62f)
        editTarget = target
    }

    fun commitEdits() {
        flushEditorialEdits(normalizeAndSyncDraft = true)
        focusManager.clearFocus()
        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.82f)
        editTarget = InlineEditTarget.NONE
        showSpringFeedbackToast("已收进画册", isError = false)
    }

    fun finishEditingQuietly() {
        flushEditorialEdits(normalizeAndSyncDraft = true)
        focusManager.clearFocus()
        tactile.haptic(HapticCue.TICK)
        editTarget = InlineEditTarget.NONE
    }

    fun cancelEdits() {
        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.TICK, volume = 0.65f)
        draftTitle = preEditTitle
        draftNote = preEditNote
        currentMatTheme = preEditMatTheme
        val needsRevertPersist = EditorialNoteTypographyContract.hasUnsavedEditorialChanges(
            savedTitle = lastSavedTitle,
            savedNote = lastSavedNote,
            draftTitle = preEditTitle,
            draftNote = preEditNote,
        )
        if (needsRevertPersist) {
            lastSavedTitle = preEditTitle
            lastSavedNote = preEditNote
            onSaveRecord(
                record.copy(
                    title = preEditTitle,
                    note = preEditNote,
                    matTheme = preEditMatTheme.key,
                    frameStyle = preEditMatTheme.frameStyle.name,
                ),
            )
        }
        focusManager.clearFocus()
        editTarget = InlineEditTarget.NONE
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

    BackHandler(enabled = isEditing || isLoupeZoomed) {
        when {
            isEditing -> finishEditingQuietly()
            isLoupeZoomed -> {
                tactile.haptic(HapticCue.TICK)
                resetLoupe()
            }
        }
    }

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
                    flushEditorialEdits(normalizeAndSyncDraft = true)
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

    val isDetailWallThermalGuard = !craftRenderBudget.enableGyroParallax
    val (loupeClampedX, loupeClampedY) = ExhibitLoupeContract.clampOffset(
        offsetX = loupeOffsetX.value,
        offsetY = loupeOffsetY.value,
        scale = loupeScale.value,
        contentWidth = artworkSizePx.width.toFloat(),
        contentHeight = artworkSizePx.height.toFloat(),
    )
    val loupeOverscrollDistancePx = hypot(
        loupeOffsetX.value - loupeClampedX,
        loupeOffsetY.value - loupeClampedY,
    )
    val loupeOpticsSpec = ExhibitEditorialMicroCraftContract.computeEditorialLoupeOpticsSpec(
        zoomScale = loupeScale.value,
        overscrollDistancePx = loupeOverscrollDistancePx,
        isThermalGuard = isDetailWallThermalGuard,
    )
    val curatorialRetreat by animateFloatAsState(
        targetValue = loupeOpticsSpec.chromeRetreatProgress,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 360f),
        label = "detail_loupe_curatorial_retreat",
    )
    val animatedLoupeVignetteAlpha by animateFloatAsState(
        targetValue = loupeOpticsSpec.loupeEdgeVignetteAlpha,
        animationSpec = spring(dampingRatio = 0.88f, stiffness = 320f),
        label = "detail_loupe_edge_vignette_alpha",
    )

    val matColorSpec = remember { tween<Color>(durationMillis = 420, easing = FastOutSlowInEasing) }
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
    val animatedFrameWidthFraction by animateFloatAsState(
        targetValue = if (isEditing) 0.58f else 0.86f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 340f),
        label = "detail_frame_width_fraction",
    )

    var timeSeconds by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(
        craftRenderBudget.tier,
        craftRenderBudget.starlightTargetFps,
        craftRenderBudget.starlightTimeScale,
    ) {
        if (craftRenderBudget.starlightTargetFps <= 0 || craftRenderBudget.starlightTimeScale <= 0f) {
            return@LaunchedEffect
        }
        var lastFrameNanos = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val elapsedMs = (now - lastFrameNanos) / 1_000_000L
                if (!ThermalAndBatteryCraftContract.shouldThrottleStarlightFrame(elapsedMs, craftRenderBudget)) {
                    lastFrameNanos = now
                    timeSeconds += ThermalAndBatteryCraftContract.computeStarlightDeltaSeconds(
                        elapsedMsSinceLastFrame = elapsedMs,
                        budget = craftRenderBudget,
                    )
                }
            }
        }
    }

    val detailPhotoDimensions = rememberPhotoNaturalDimensions(record.photoPath)
    val detailFallbackAspect = remember(record.stampText, record.sourceMediaUri) {
        MuseumFrameAspectContract.inferDefaultAspectRatio(
            stampText = record.stampText,
            sourceMediaUri = record.sourceMediaUri,
        )
    }
    val detailSafeAspectRatio = remember(detailPhotoDimensions, detailFallbackAspect) {
        MuseumFrameAspectContract.resolveSafeAspectRatio(
            widthPx = detailPhotoDimensions?.widthPx ?: 0,
            heightPx = detailPhotoDimensions?.heightPx ?: 0,
            fallbackAspect = detailFallbackAspect,
        )
    }
    val detailSpotlightFocus = remember(detailSafeAspectRatio) {
        MuseumArchitectureCraftContract.computeGalleryWallSpotlightFocus(
            photoAspectRatio = detailSafeAspectRatio,
            slotOffset = 0f,
        )
    }
    val detailWallContinuityAlpha = MuseumArchitectureCraftContract.computeDetailWallContinuityAlpha(
        curatorialRetreat = curatorialRetreat,
        pullDismissProgress = pullDismissFeedback.progress,
        isEditing = isEditing,
    )
    val detailWallDimAmount = MuseumArchitectureCraftContract.computeDetailWallDimAmount(
        continuityAlpha = detailWallContinuityAlpha,
    )
    val detailSpotlightIntensity = MuseumArchitectureCraftContract.computeDetailSpotlightIntensity(
        continuityAlpha = detailWallContinuityAlpha,
    )

    val detailWallBounceTint = remember(editorialAccentHarmony.ambientGlowArgb, detailWallContinuityAlpha) {
        MuseumWallLightingContract.computeWallPhotoBounceTint(
            photoDominantArgb = editorialAccentHarmony.ambientGlowArgb,
            hasPhoto = curatorialRetreat < 0.88f,
            maxBounceRatio = (0.092f * detailWallContinuityAlpha)
                .coerceIn(0f, MuseumWallLightingContract.MAX_WALL_BOUNCE_RATIO),
        )
    }

    val detailWallMaterialSpec = remember(isDetailWallThermalGuard) {
        MuseumWallLightingContract.computeMicroCementWallMaterialSpec(
            isThermalGuard = isDetailWallThermalGuard,
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(EditorialPaperBlack)
            .museumMicroCementWallBackground(
                gyroTiltX = tiltX,
                gyroTiltY = tiltY,
                gyroTiltXProvider = tiltXProvider,
                gyroTiltYProvider = tiltYProvider,
                swipeOffset = spreadParallax.artworkTranslationFraction.coerceIn(-1f, 1f),
                photoBounceTint = detailWallBounceTint,
                dimAmount = detailWallDimAmount,
                spotlightIntensity = detailSpotlightIntensity,
                isThermalGuard = isDetailWallThermalGuard,
                focusCenterY = detailSpotlightFocus.focusCenterYNormalized,
                focusSpreadScale = detailSpotlightFocus.focusConeSpreadScale,
                materialSpec = detailWallMaterialSpec,
            )
            .drawBehind {
                if (curatorialRetreat < 0.88f) {
                    val ambientAlpha = (editorialAccentHarmony.ambientGlowAlpha * (1f - curatorialRetreat))
                        .coerceIn(0f, ExhibitFrameHarmonyContract.MAX_EDITORIAL_AMBIENT_ALPHA)
                    val parallaxShiftX = spreadParallax.artworkTranslationFraction * size.width * 0.14f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(editorialAccentHarmony.ambientGlowArgb).copy(alpha = ambientAlpha),
                                Color.Transparent,
                            ),
                            center = Offset(size.width * 0.5f + parallaxShiftX, size.height * 0.30f),
                            radius = size.maxDimension * 0.56f,
                        ),
                    )
                }
            },
    ) {
        val detailViewportWidthDp = maxWidth.value
        val detailViewportHeightDp = maxHeight.value
        val spreadGrid = remember(detailViewportWidthDp) {
            EditorialMagazineLayoutContract.computeSpreadGridMetrics(detailViewportWidthDp)
        }
        val detailFittedGeometry = remember(
            detailViewportWidthDp,
            detailViewportHeightDp,
            animatedFrameWidthFraction,
            isEditing,
            detailPhotoDimensions,
            detailFallbackAspect,
            spreadGrid.horizontalMarginDp,
        ) {
            val contentMaxWidthDp = ((detailViewportWidthDp - spreadGrid.horizontalMarginDp * 2f)
                .coerceAtLeast(160f) * animatedFrameWidthFraction)
                .coerceAtLeast(140f)
            val heightBudgetRatio = if (isEditing) 0.34f else 0.52f
            val contentMaxHeightDp = (detailViewportHeightDp * heightBudgetRatio).coerceAtLeast(180f)
            MuseumFrameAspectContract.computeFittedFrameGeometry(
                maxWidthDp = contentMaxWidthDp,
                maxHeightDp = contentMaxHeightDp,
                naturalWidthPx = detailPhotoDimensions?.widthPx ?: 0,
                naturalHeightPx = detailPhotoDimensions?.heightPx ?: 0,
                fallbackAspect = detailFallbackAspect,
            )
        }

        val colophonRows = remember(
            exifSnapshot,
            detailFittedGeometry.aspectClass,
            record.timestampMillis,
            currentMatTheme.frameStyle,
            detailPhotoDimensions,
            currentExhibitIndex,
        ) {
            val rawRows = EditorialMagazineLayoutContract.buildEditorialColophonRows(
                exifSnapshot = exifSnapshot,
                aspectBadgeLabel = MuseumFrameAspectContract.formatAspectBadgeLabel(detailFittedGeometry.aspectClass),
                timestampMillis = record.timestampMillis,
                frameMaterialLabel = EditorialMagazineLayoutContract.formatFrameMaterialLabel(currentMatTheme.frameStyle.name),
                naturalWidthPx = detailPhotoDimensions?.widthPx ?: 0,
                naturalHeightPx = detailPhotoDimensions?.heightPx ?: 0,
            )
            rawRows.map { row ->
                val formatted = ExhibitEditorialMicroCraftContract.formatEditorialColophonRow(
                    label = row.label,
                    technicalTag = row.technicalTag,
                    rawSegments = listOf(row.value),
                    exhibitIndexZeroBased = currentExhibitIndex,
                    fallbackValue = if (row.technicalTag == "OPTICS") {
                        EditorialMagazineLayoutContract.FALLBACK_OPTICS_VALUE
                    } else {
                        row.value
                    },
                    maxSegmentsPerLine = if (row.technicalTag == "OPTICS") 2 else 3,
                )
                EditorialColophonRow(
                    label = formatted.label,
                    value = formatted.value,
                    technicalTag = formatted.technicalTag,
                    displayLines = formatted.displayLines,
                )
            }
        }
        val editorialQuickStamps = remember(
            record.timestampMillis,
            exifSnapshot?.focalLengthMm,
            detailFittedGeometry.aspectClass,
        ) {
            EditorialNoteTypographyContract.buildEditorialQuickStamps(
                capturedAtMillis = record.timestampMillis,
                focalLengthMm = exifSnapshot?.focalLengthMm,
                aspectRatioLabel = MuseumFrameAspectContract.formatAspectBadgeLabel(detailFittedGeometry.aspectClass),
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
            // 1. 顶部杂志眉标栏（Running Head：左极简无底块返回 · 中严格光学居中 NO. 01 / 03 · 右单行轻盈操作图标）
            EditorialRunningHead(
                isEditing = isEditing,
                currentIndex = currentExhibitIndex,
                totalExhibitCount = safeTotalExhibitCount,
                hasDeleteAction = onDeleteRecord != null,
                isSavingToGallery = isExportingToGallery,
                isPreparingShare = isPreparingShare,
                viewportWidthDp = detailViewportWidthDp,
                horizontalMarginDp = spreadGrid.horizontalMarginDp,
                onBack = {
                    when {
                        isEditing -> cancelEdits()
                        isLoupeZoomed -> {
                            tactile.haptic(HapticCue.TICK)
                            resetLoupe()
                        }
                        else -> {
                            flushEditorialEdits(normalizeAndSyncDraft = true)
                            onBack()
                        }
                    }
                },
                onCommitEdit = { commitEdits() },
                onSaveToGallery = { handleSaveToGallery() },
                onSharePhoto = { handleSharePhoto() },
                onShareEditorialCard = { handleShareEditorialCard() },
                onDeleteExhibit = { handleDeleteExhibit() },
                modifier = Modifier.graphicsLayer {
                    alpha = (1f - curatorialRetreat).coerceIn(0f, 1f)
                    translationY = -curatorialRetreat *
                        ExhibitEditorialMicroCraftContract.MAX_RUNNING_HEAD_RETREAT_DP.dp.toPx()
                },
            )

            // 1B. 出版级期号微进度线（仅当画廊展品数 > 1 时呈现，0.5.dp 暖象牙 #CFCAC0 32% 透明度，纯 graphicsLayer 宽度缩放）
            if (safeTotalExhibitCount > 1 && issueProgressTarget > 0f) {
                EditorialIssueProgressHairline(
                    progress = animatedIssueProgress,
                    modifier = Modifier
                        .padding(horizontal = spreadGrid.horizontalMarginDp.dp)
                        .graphicsLayer {
                            alpha = (1f - curatorialRetreat).coerceIn(0f, 1f)
                            translationY = -curatorialRetreat *
                                ExhibitEditorialMicroCraftContract.MAX_RUNNING_HEAD_RETREAT_DP.dp.toPx()
                        },
                )
            }

            // 2. 杂志画册主体跨页（放大检视态锁定纵向滚动，非放大态支持左右滑切换相邻展品）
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
                        .verticalScroll(scrollState, enabled = !isLoupeZoomed && !isPagerDragging)
                        .padding(horizontal = spreadGrid.horizontalMarginDp.dp),
                ) {
                    Spacer(modifier = Modifier.height(if (isEditing) 10.dp else 22.dp))

                    // 2A. 画作主图版心（主视觉平面：双平面视差 + 3D 倾角 + 光学放大镜手势 + OKLab 实时氛围微光）
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .zIndex(if (isLoupeZoomed) 12f else 1f)
                            .graphicsLayer {
                                translationX = spreadParallax.artworkTranslationFraction * safePagerWidthPx
                                rotationY = spreadParallax.rotationYDeg
                                scaleX = spreadParallax.scale
                                scaleY = spreadParallax.scale
                                cameraDistance = 14f * density.density
                            }
                            .drawBehind {
                                if (curatorialRetreat < 0.85f) {
                                    val auraAlpha = 0.09f * (1f - curatorialRetreat)
                                    drawCircle(
                                        brush = Brush.radialGradient(
                                            colors = listOf(
                                                resolvedSwipeAuraColor.copy(alpha = auraAlpha),
                                                Color.Transparent,
                                            ),
                                            center = Offset(size.width * 0.5f, size.height * 0.52f),
                                            radius = size.maxDimension * 0.62f,
                                        ),
                                    )
                                }
                            }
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
                                            val (hardX, hardY) = ExhibitLoupeContract.clampOffset(
                                                offsetX = updated.offsetX,
                                                offsetY = updated.offsetY,
                                                scale = updated.scale,
                                                contentWidth = w,
                                                contentHeight = h,
                                            )
                                            val dampedOverX = ExhibitEditorialMicroCraftContract.computeDampedOverscrollAxis(
                                                rawOverscrollPx = updated.offsetX - hardX,
                                                isThermalGuard = isDetailWallThermalGuard,
                                            )
                                            val dampedOverY = ExhibitEditorialMicroCraftContract.computeDampedOverscrollAxis(
                                                rawOverscrollPx = updated.offsetY - hardY,
                                                isThermalGuard = isDetailWallThermalGuard,
                                            )
                                            currentS = updated.scale
                                            currentX = hardX + dampedOverX
                                            currentY = hardY + dampedOverY
                                            event.changes.forEach { it.consume() }
                                            scope.launch {
                                                loupeScale.snapTo(currentS)
                                                loupeOffsetX.snapTo(currentX)
                                                loupeOffsetY.snapTo(currentY)
                                            }
                                        } else if (currentS > ExhibitLoupeContract.ZOOM_ACTIVE_THRESHOLD) {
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
                                                val (hardX, hardY) = ExhibitLoupeContract.clampOffset(
                                                    offsetX = updated.offsetX,
                                                    offsetY = updated.offsetY,
                                                    scale = currentS,
                                                    contentWidth = w,
                                                    contentHeight = h,
                                                )
                                                val dampedOverX = ExhibitEditorialMicroCraftContract.computeDampedOverscrollAxis(
                                                    rawOverscrollPx = updated.offsetX - hardX,
                                                    isThermalGuard = isDetailWallThermalGuard,
                                                )
                                                val dampedOverY = ExhibitEditorialMicroCraftContract.computeDampedOverscrollAxis(
                                                    rawOverscrollPx = updated.offsetY - hardY,
                                                    isThermalGuard = isDetailWallThermalGuard,
                                                )
                                                currentX = hardX + dampedOverX
                                                currentY = hardY + dampedOverY
                                                event.changes.forEach { it.consume() }
                                                scope.launch {
                                                    loupeOffsetX.snapTo(currentX)
                                                    loupeOffsetY.snapTo(currentY)
                                                }
                                            }
                                        }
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
                        MuseumArtworkFrame(
                            record = record,
                            frameStyle = currentMatTheme.frameStyle,
                            tiltX = if (isLoupeZoomed) 0f else tiltX,
                            tiltY = if (isLoupeZoomed) 0f else tiltY,
                            tiltXProvider = if (tiltXProvider != null) {
                                { if (isLoupeZoomed) 0f else tiltXProvider() }
                            } else {
                                null
                            },
                            tiltYProvider = if (tiltYProvider != null) {
                                { if (isLoupeZoomed) 0f else tiltYProvider() }
                            } else {
                                null
                            },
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
                            cardRotationYDeg = if (isLoupeZoomed) 0f else spreadParallax.rotationYDeg,
                            enableDynamicLight = craftRenderBudget.enableGyroParallax,
                            photoAmbientArgb = currentAuraAccentArgb,
                        )
                    }

                    // 下方杂志排印与版权区（副视觉平面：相对画作层 1.18× 视差先行 + 纯 graphicsLayer 柔和透明度 + 放大检视态退让）
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                translationX = spreadParallax.editorialTranslationFraction * safePagerWidthPx
                                alpha = ((1f - curatorialRetreat) * spreadParallax.editorialAlpha).coerceIn(0f, 1f)
                                translationY = curatorialRetreat *
                                    ExhibitEditorialMicroCraftContract.MAX_EDITORIAL_AREA_RETREAT_DP.dp.toPx()
                            },
                    ) {
                        Spacer(modifier = Modifier.height(16.dp))

                        // 2B. 印前色票式 3 材质微条（无容器卡片，3 枚微圆色票 + 推荐材质 3.dp 暖金微点 + 当前选中材质名）
                        ExhibitFrameMaterialSwatchRow(
                            selectedTheme = currentMatTheme,
                            recommendedTheme = frameMaterialRecommendation.recommendedTheme,
                            isThermalGuard = isDetailWallThermalGuard,
                            onSelectTheme = { switchMatTheme(it) },
                        )

                        Spacer(modifier = Modifier.height(26.dp))

                        // 3. 杂志正文跨页区（0.5.dp 建筑分割线 + 非对称左窄副栏 / 右主排印栏，零圆角卡片）
                        EditorialHairlineRule()

                        Spacer(modifier = Modifier.height(24.dp))

                        AsymmetricEditorialSpreadSection(
                            plateLabel = ExhibitEditorialMicroCraftContract.formatPlateLabel(currentExhibitIndex),
                            leftRailWidthDp = spreadGrid.leftRailWidthDp,
                            columnGapDp = spreadGrid.columnGapDp,
                            title = if (isEditing) draftTitle else record.title,
                            note = if (isEditing) draftNote else record.note,
                            rating = record.rating,
                            editorialAccentHarmony = editorialAccentHarmony,
                            timeSeconds = timeSeconds,
                            editTarget = editTarget,
                            quickStamps = editorialQuickStamps,
                            showRatingMetrics = showRatingMetrics,
                            titleFocusRequester = titleFocusRequester,
                            noteFocusRequester = noteFocusRequester,
                            onTitleChange = { draftTitle = it },
                            onNoteChange = { draftNote = it },
                            onFocusTargetChange = { nextTarget ->
                                if (editTarget != nextTarget) {
                                    flushEditorialEdits(normalizeAndSyncDraft = false)
                                    editTarget = nextTarget
                                }
                            },
                            onFieldBlurFlush = {
                                flushEditorialEdits(normalizeAndSyncDraft = false)
                            },
                            onRequestEditTitle = {
                                beginInlineEdit(InlineEditTarget.TITLE)
                            },
                            onRequestEditNote = {
                                beginInlineEdit(InlineEditTarget.NOTE)
                            },
                            onInsertQuickStamp = { stamp ->
                                val updatedNote = EditorialNoteTypographyContract.appendEditorialStamp(
                                    currentNote = draftNote,
                                    stamp = stamp.stampText,
                                )
                                if (updatedNote != draftNote) {
                                    draftNote = updatedNote
                                    tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.68f)
                                } else {
                                    tactile.haptic(HapticCue.TICK)
                                }
                            },
                            onCommitEdit = { commitEdits() },
                            onToggleRatingMetrics = {
                                tactile.haptic(HapticCue.TICK)
                                showRatingMetrics = !showRatingMetrics
                            },
                        )

                        Spacer(modifier = Modifier.height(30.dp))

                        // 4. 底部出版级版权页 Colophon（0.5.dp 建筑分割线 + 2×2 精密等宽索引）
                        EditorialHairlineRule()

                        Spacer(modifier = Modifier.height(20.dp))

                        ExhibitOpticalExifPlaque(
                            rows = colophonRows,
                            snapshot = exifSnapshot,
                            aspectClass = detailFittedGeometry.aspectClass,
                        )

                        Spacer(modifier = Modifier.height(40.dp))
                    }
                }
            }
        }

        // 光学放大镜边缘极克制微渐晕（<= 0.14f，drawWithCache 零每帧分配）
        if (animatedLoupeVignetteAlpha > 0.002f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(16f)
                    .drawWithCache {
                        val center = Offset(size.width * 0.5f, size.height * 0.5f)
                        val radius = (size.maxDimension * 0.68f).coerceAtLeast(1f)
                        val innerStop = ExhibitEditorialMicroCraftContract.LOUPE_VIGNETTE_INNER_RADIUS_FRACTION
                        val vignetteBrush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0f to Color.Transparent,
                                innerStop to Color.Transparent,
                                1f to EditorialPaperBlack,
                            ),
                            center = center,
                            radius = radius,
                        )
                        onDrawBehind {
                            val clampedVignetteAlpha = animatedLoupeVignetteAlpha.coerceIn(
                                0f,
                                ExhibitEditorialMicroCraftContract.MAX_LOUPE_VIGNETTE_ALPHA,
                            )
                            drawRect(
                                brush = vignetteBrush,
                                alpha = clampedVignetteAlpha,
                            )
                        }
                    },
            )
        }

        // 光学放大镜倍率微标（仅放大检视态物理弹簧浮现，轻点复位 1.0×，等宽数字 tnum）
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
                    .border(width = 0.5.dp, color = GalleryCoolMetalRim.copy(alpha = 0.34f), shape = badgeShape)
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
                    color = EditorialHeadlineColor,
                    style = MuseumTypographyTokens.loupeBadgeStyle.copy(
                        fontFeatureSettings = "tnum",
                    ),
                )
            }
        }

        // 轻量物理弹簧微反馈（纯 graphicsLayer，零弹窗）
        if (savedToastProgress.value > 0.02f) {
            val toastShape = RoundedCornerShape(999.dp)
            val toastAccent = if (toastIsError) AccentSunOrange else AccentSoftMint
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = (safeArea.topDp + 52f).dp)
                    .zIndex(24f)
                    .graphicsLayer {
                        alpha = savedToastProgress.value.coerceIn(0f, 1f)
                        translationY = (1f - savedToastProgress.value) * (-10.dp.toPx())
                        val s = 0.92f + 0.08f * savedToastProgress.value
                        scaleX = s
                        scaleY = s
                    }
                    .clip(toastShape)
                    .background(Color(0xFF0A0B0F).copy(alpha = 0.92f))
                    .border(width = 0.5.dp, color = toastAccent.copy(alpha = 0.45f), shape = toastShape)
                    .padding(horizontal = 13.dp, vertical = 6.dp),
            ) {
                Canvas(modifier = Modifier.size(5.dp)) {
                    drawCircle(toastAccent)
                }
                Text(
                    text = toastMessage,
                    color = EditorialHeadlineColor,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.5.sp,
                    letterSpacing = 0.4.sp,
                )
            }
        }
    }
}

/**
 * 出版级顶部期号微进度线（仅当画廊展品数 > 1 时呈现，0.5.dp 暖象牙 `#CFCAC0` 32% 透明度，纯 `graphicsLayer` 宽度缩放）。
 */
@Composable
private fun EditorialIssueProgressHairline(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val hairlineColor = remember { Color(EditorialSpreadMotionContract.ISSUE_PROGRESS_LINE_COLOR_ARGB) }
    val safeProgress = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(EditorialSpreadMotionContract.ISSUE_PROGRESS_LINE_HEIGHT_DP.dp)
            .background(hairlineColor.copy(alpha = 0.08f)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = safeProgress
                    transformOrigin = TransformOrigin(0f, 0.5f)
                }
                .background(
                    hairlineColor.copy(alpha = EditorialSpreadMotionContract.ISSUE_PROGRESS_LINE_ALPHA),
                ),
        )
    }
}

/**
 * 建筑级 `0.5.dp` 极细水平分割线（Cereal / Kinfolk 版面秩序核心，零圆角卡片）。
 */
@Composable
private fun EditorialHairlineRule(
    modifier: Modifier = Modifier,
    color: Color = GalleryCoolMetalRim.copy(alpha = 0.16f),
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(EditorialMagazineLayoutContract.HAIRLINE_RULE_DP.dp)
            .background(color),
    )
}

/**
 * 顶部杂志眉标栏（Running Head）：
 * - 左：无灰底块极简返回图标（编辑态切换为「取消」），`>= 48.dp` 热区；
 * - 中：等宽 `tnum` 杂志期号/页码（`NO. 01 / 03`）；
 * - 右：轻盈单行低饱和图标（存到相册、分享、移出画廊，全 `>= 48.dp` 热区；编辑态切换为「完成」）。
 */
@Composable
private fun EditorialRunningHead(
    isEditing: Boolean,
    currentIndex: Int,
    totalExhibitCount: Int,
    hasDeleteAction: Boolean,
    isSavingToGallery: Boolean,
    isPreparingShare: Boolean,
    viewportWidthDp: Float,
    horizontalMarginDp: Float,
    onBack: () -> Unit,
    onCommitEdit: () -> Unit,
    onSaveToGallery: () -> Unit,
    onSharePhoto: () -> Unit,
    onShareEditorialCard: () -> Unit,
    onDeleteExhibit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val issueLabel = remember(currentIndex, totalExhibitCount) {
        EditorialMagazineLayoutContract.formatRunningHeadIssue(
            indexZeroBased = currentIndex,
            totalCount = totalExhibitCount,
        )
    }
    val positionDesc = remember(currentIndex, totalExhibitCount) {
        AccessibilitySemanticsContract.buildExhibitPositionDescription(
            index = currentIndex,
            totalCount = totalExhibitCount,
        )
    }
    val runningHeadHorizontalPaddingDp = (horizontalMarginDp - 16f).coerceAtLeast(4f)
    val rightActionCount = if (isEditing) 1 else if (hasDeleteAction) 3 else 2
    val centerMaxWidthDp = remember(viewportWidthDp, rightActionCount, runningHeadHorizontalPaddingDp) {
        EditorialMagazineLayoutContract.computeRunningHeadCenterMaxWidthDp(
            viewportWidthDp = viewportWidthDp,
            rightActionCount = rightActionCount,
            horizontalPaddingDp = runningHeadHorizontalPaddingDp,
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = runningHeadHorizontalPaddingDp.dp, vertical = 4.dp),
    ) {
        // 左侧：极简返回图标（无灰底块）或编辑态「取消」
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .minimumInteractiveComponentSize()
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
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            if (isEditing) {
                Text(
                    text = "取消",
                    color = ContrastTypographyContract.GalleryTextSecondary,
                    fontFamily = LifeFonts.ModernSans,
                    fontWeight = FontWeight.Normal,
                    fontSize = 13.5.sp,
                    letterSpacing = 0.6.sp,
                )
            } else {
                Canvas(modifier = Modifier.size(width = 9.dp, height = 16.dp)) {
                    val path = Path().apply {
                        moveTo(size.width - 1.dp.toPx(), 1.2.dp.toPx())
                        lineTo(1.2.dp.toPx(), size.height * 0.5f)
                        lineTo(size.width - 1.dp.toPx(), size.height - 1.2.dp.toPx())
                    }
                    drawPath(
                        path = path,
                        color = EditorialHeadlineColor.copy(alpha = 0.88f),
                        style = Stroke(width = 1.25.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
            }
        }

        // 中央：严格光学居中（Alignment.Center）的等宽 tnum 杂志期号（NO. 01 / 03），与左右按钮保持安全间距不碰撞
        Text(
            text = issueLabel,
            color = ContrastTypographyContract.GalleryTextSecondary,
            style = TextStyle(
                fontFamily = LifeFonts.TechMono,
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                letterSpacing = 1.2.sp,
                fontFeatureSettings = "tnum",
            ),
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.Center)
                .widthIn(max = centerMaxWidthDp.dp)
                .semantics {
                    contentDescription = positionDesc
                },
        )

        // 右侧：编辑态「完成」或轻盈单行操作图标（存到相册 / 分享 / 移出画廊）
        if (isEditing) {
            Box(
                contentAlignment = Alignment.CenterEnd,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .minimumInteractiveComponentSize()
                    .semantics(mergeDescendants = true) {
                        role = Role.Button
                        contentDescription = "保存修改"
                        onClick(label = "保存修改") {
                            onCommitEdit()
                            true
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures { onCommitEdit() }
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Text(
                    text = "完成",
                    color = ContrastTypographyContract.BrassPlaqueText,
                    fontFamily = LifeFonts.ModernSans,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.5.sp,
                    letterSpacing = 0.6.sp,
                )
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(0.dp),
                modifier = Modifier.align(Alignment.CenterEnd),
            ) {
                // 存到相册
                RunningHeadIconAction(
                    contentDesc = "存到相册",
                    enabled = !isSavingToGallery,
                    onClick = onSaveToGallery,
                ) { tint ->
                    Canvas(modifier = Modifier.size(17.dp)) {
                        val stroke = Stroke(width = 1.25.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        val cx = size.width * 0.5f
                        drawLine(tint, Offset(cx, 2.dp.toPx()), Offset(cx, size.height * 0.66f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                        val arrow = Path().apply {
                            moveTo(cx - 3.6.dp.toPx(), size.height * 0.48f)
                            lineTo(cx, size.height * 0.68f)
                            lineTo(cx + 3.6.dp.toPx(), size.height * 0.48f)
                        }
                        drawPath(arrow, color = tint, style = stroke)
                        val tray = Path().apply {
                            moveTo(2.4.dp.toPx(), size.height * 0.68f)
                            lineTo(2.4.dp.toPx(), size.height - 2.dp.toPx())
                            lineTo(size.width - 2.4.dp.toPx(), size.height - 2.dp.toPx())
                            lineTo(size.width - 2.4.dp.toPx(), size.height * 0.68f)
                        }
                        drawPath(tray, color = tint, style = stroke)
                    }
                }

                // 分享（轻点分享高保真原图，长按分享出版级装裱画册卡片）
                RunningHeadIconAction(
                    contentDesc = "分享",
                    enabled = !isPreparingShare,
                    onClick = onSharePhoto,
                    onLongClick = onShareEditorialCard,
                    onLongClickLabel = EditorialShareCardContract.LONG_CLICK_SHARE_CARD_LABEL,
                ) { tint ->
                    Canvas(modifier = Modifier.size(17.dp)) {
                        val stroke = Stroke(width = 1.25.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        val cx = size.width * 0.5f
                        drawLine(tint, Offset(cx, size.height * 0.66f), Offset(cx, 2.2.dp.toPx()), strokeWidth = stroke.width, cap = StrokeCap.Round)
                        val arrow = Path().apply {
                            moveTo(cx - 3.6.dp.toPx(), size.height * 0.34f)
                            lineTo(cx, 2.dp.toPx())
                            lineTo(cx + 3.6.dp.toPx(), size.height * 0.34f)
                        }
                        drawPath(arrow, color = tint, style = stroke)
                        val tray = Path().apply {
                            moveTo(2.4.dp.toPx(), size.height * 0.62f)
                            lineTo(2.4.dp.toPx(), size.height - 2.dp.toPx())
                            lineTo(size.width - 2.4.dp.toPx(), size.height - 2.dp.toPx())
                            lineTo(size.width - 2.4.dp.toPx(), size.height * 0.62f)
                        }
                        drawPath(tray, color = tint, style = stroke)
                    }
                }

                // 移出画廊（触发 4.5s 可撤销删除）
                if (hasDeleteAction) {
                    RunningHeadIconAction(
                        contentDesc = "移出画廊",
                        enabled = true,
                        onClick = onDeleteExhibit,
                    ) { tint ->
                        Canvas(modifier = Modifier.size(16.dp)) {
                            val stroke = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                            drawLine(
                                color = tint,
                                start = Offset(2.2.dp.toPx(), 4.dp.toPx()),
                                end = Offset(size.width - 2.2.dp.toPx(), 4.dp.toPx()),
                                strokeWidth = stroke.width,
                                cap = StrokeCap.Round,
                            )
                            drawLine(
                                color = tint,
                                start = Offset(5.6.dp.toPx(), 2.dp.toPx()),
                                end = Offset(size.width - 5.6.dp.toPx(), 2.dp.toPx()),
                                strokeWidth = stroke.width,
                                cap = StrokeCap.Round,
                            )
                            val body = Path().apply {
                                moveTo(3.6.dp.toPx(), 4.dp.toPx())
                                lineTo(4.4.dp.toPx(), size.height - 1.8.dp.toPx())
                                lineTo(size.width - 4.4.dp.toPx(), size.height - 1.8.dp.toPx())
                                lineTo(size.width - 3.6.dp.toPx(), 4.dp.toPx())
                            }
                            drawPath(body, color = tint, style = stroke)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RunningHeadIconAction(
    contentDesc: String,
    enabled: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    icon: @Composable (Color) -> Unit,
) {
    val latestOnClick by rememberUpdatedState(onClick)
    val latestOnLongClick by rememberUpdatedState(onLongClick)
    val tint = if (enabled) {
        ContrastTypographyContract.GalleryTextSecondary.copy(alpha = 0.88f)
    } else {
        ContrastTypographyContract.GalleryTextMuted.copy(alpha = 0.45f)
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = contentDesc
                onClick(label = contentDesc) {
                    if (enabled) latestOnClick()
                    true
                }
                if (onLongClick != null) {
                    onLongClick(label = onLongClickLabel ?: EditorialShareCardContract.LONG_CLICK_SHARE_CARD_LABEL) {
                        if (enabled) latestOnLongClick?.invoke()
                        true
                    }
                }
            }
            .pointerInput(enabled, onLongClick != null) {
                detectTapGestures(
                    onTap = {
                        if (enabled) latestOnClick()
                    },
                    onLongPress = if (onLongClick != null) {
                        {
                            if (enabled) latestOnLongClick?.invoke()
                        }
                    } else {
                        null
                    },
                )
            },
    ) {
        icon(tint)
    }
}

/**
 * 印前色票式 3 材质微条（Print-Studio Swatch Bar，零卡片容器）：
 * 在画作主图正下方嵌入极简水平 3 枚材质微圆色票（黑胡桃木 / 阳极黑曜石 / 拉丝青铜），
 * 当前选中态仅以纤细金属描边与右侧极简材质名标示，每个色票均满足 `>= 48.dp` 触控热区。
 */
@Composable
private fun ExhibitFrameMaterialSwatchRow(
    selectedTheme: ExhibitMatTheme,
    onSelectTheme: (ExhibitMatTheme) -> Unit,
    modifier: Modifier = Modifier,
    recommendedTheme: ExhibitMatTheme? = null,
    isThermalGuard: Boolean = false,
) {
    val selectedMaterialName = remember(selectedTheme.frameStyle) {
        EditorialMagazineLayoutContract.formatFrameMaterialLabel(selectedTheme.frameStyle.name)
    }
    val recommendedDotColor = remember { Color(ExhibitFrameHarmonyContract.RECOMMENDED_SWATCH_DOT_ARGB) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier.fillMaxWidth(),
    ) {
        ExhibitMatTheme.entries.forEach { theme ->
            val isSelected = theme == selectedTheme
            val isRecommended = theme == recommendedTheme
            val materialLabel = EditorialMagazineLayoutContract.formatFrameMaterialLabel(theme.frameStyle.name)
            val swatchDesc = AccessibilitySemanticsContract.buildFrameSwatchDescription(
                materialName = materialLabel,
                isSelected = isSelected,
            )
            var isPressed by remember(theme.key) { mutableStateOf(false) }
            val pressProgress by animateFloatAsState(
                targetValue = if (isPressed) 1f else 0f,
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 520f),
                label = "swatch_press_progress_${theme.key}",
            )
            val swatchSpec = ExhibitEditorialMicroCraftContract.computeFrameSwatchSelectionSpec(
                frameStyle = theme.frameStyle,
                isSelected = isSelected,
                pressProgress = pressProgress,
                isRecommended = isRecommended,
                isThermalGuard = isThermalGuard,
            )
            val ringAlpha by animateFloatAsState(
                targetValue = swatchSpec.outerRingAlpha,
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 400f),
                label = "swatch_ring_alpha_${theme.key}",
            )
            val swatchFillAlpha by animateFloatAsState(
                targetValue = swatchSpec.swatchFillAlpha,
                animationSpec = spring(dampingRatio = 0.86f, stiffness = 360f),
                label = "swatch_fill_alpha_${theme.key}",
            )

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .sizeIn(
                        minWidth = swatchSpec.touchTargetMinDp.dp,
                        minHeight = swatchSpec.touchTargetMinDp.dp,
                    )
                    .minimumInteractiveComponentSize()
                    .semantics(mergeDescendants = true) {
                        role = Role.RadioButton
                        selected = isSelected
                        contentDescription = swatchDesc
                        stateDescription = if (isSelected) "已选中" else "未选中"
                        onClick(label = "切换为${materialLabel}画框") {
                            onSelectTheme(theme)
                            true
                        }
                    }
                    .pointerInput(theme) {
                        detectTapGestures(
                            onPress = {
                                isPressed = true
                                try {
                                    tryAwaitRelease()
                                } finally {
                                    isPressed = false
                                }
                            },
                            onTap = { onSelectTheme(theme) },
                        )
                    },
            ) {
                Box(
                    modifier = Modifier
                        .size(swatchSpec.outerDiameterDp.dp)
                        .graphicsLayer {
                            scaleX = swatchSpec.pressScale
                            scaleY = swatchSpec.pressScale
                        }
                        .drawWithCache {
                            val center = Offset(size.width * 0.5f, size.height * 0.5f)
                            val outerStrokePx = swatchSpec.outerRingStrokeDp.dp.toPx()
                            val innerStrokePx = swatchSpec.innerHairlineStrokeDp.dp.toPx()
                            val outerRadius = (size.minDimension * 0.5f - outerStrokePx * 0.5f).coerceAtLeast(1f)
                            val coreRadius = (swatchSpec.innerCoreDiameterDp.dp.toPx() * 0.5f).coerceAtLeast(1f)
                            val outerRingColor = Color(swatchSpec.ringAccentArgb)
                            val outerRingStroke = Stroke(width = outerStrokePx)
                            val innerHairlineStroke = Stroke(width = innerStrokePx)
                            val sheenBrush = if (swatchSpec.specularSheenAlpha > 0.001f) {
                                Brush.linearGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = swatchSpec.specularSheenAlpha),
                                        Color.Transparent,
                                        outerRingColor.copy(alpha = swatchSpec.specularSheenAlpha * 0.65f),
                                    ),
                                    start = Offset.Zero,
                                    end = Offset(size.width, size.height),
                                )
                            } else {
                                null
                            }
                            onDrawBehind {
                                if (ringAlpha > 0.01f) {
                                    drawCircle(
                                        color = outerRingColor.copy(alpha = ringAlpha),
                                        radius = outerRadius,
                                        center = center,
                                        style = outerRingStroke,
                                    )
                                    if (sheenBrush != null) {
                                        drawCircle(
                                            brush = sheenBrush,
                                            radius = outerRadius - outerStrokePx * 0.5f,
                                            center = center,
                                            style = innerHairlineStroke,
                                        )
                                    }
                                }
                                drawCircle(
                                    color = theme.swatchColor.copy(alpha = swatchFillAlpha),
                                    radius = coreRadius,
                                    center = center,
                                )
                                drawCircle(
                                    color = Color.White.copy(alpha = swatchSpec.innerHairlineAlpha),
                                    radius = coreRadius,
                                    center = center,
                                    style = innerHairlineStroke,
                                )
                            }
                        },
                )
                if (isRecommended) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 5.dp)
                            .size(3.dp)
                            .clip(CircleShape)
                            .background(recommendedDotColor.copy(alpha = swatchSpec.recommendedDotAlpha)),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(6.dp))

        Box(
            modifier = Modifier
                .width(0.5.dp)
                .height(10.dp)
                .background(GalleryCoolMetalRim.copy(alpha = 0.24f)),
        )

        Spacer(modifier = Modifier.width(10.dp))

        Text(
            text = selectedMaterialName,
            color = ContrastTypographyContract.GalleryTextSecondary,
            fontFamily = LifeFonts.ModernSans,
            fontWeight = FontWeight.Normal,
            fontSize = 11.5.sp,
            letterSpacing = 0.8.sp,
            maxLines = 1,
        )
    }
}

/**
 * 非对称杂志正文跨页区（Asymmetric Editorial Spread，零圆角卡片框）：
 * - 左侧窄副栏（约 64.dp~74.dp）：等宽 `tnum` `PLATE 01` + `2.dp × 28.dp` 7 级稀有度克制竖向色条 + 稀有度中文名；
 * - 右侧主内容栏：
 *   1. `FontFamily.Serif` `28.sp` 衬线大标题（轻点无框原地编辑）；
 *   2. 暖象牙 `#CFCAC0` 策展一句导语（轻点平滑展开无框 4 维细线指标）；
 *   3. `#E8E4DC` `15.sp / 25.sp` 个人随记正文（轻点无框原地编辑，空态展示「写下这一刻的注脚」）。
 */
@Composable
private fun AsymmetricEditorialSpreadSection(
    plateLabel: String,
    leftRailWidthDp: Float,
    columnGapDp: Float,
    title: String,
    note: String,
    rating: PhotoRating?,
    editorialAccentHarmony: EditorialAccentHarmony,
    timeSeconds: Float,
    editTarget: InlineEditTarget,
    quickStamps: List<EditorialQuickStamp>,
    showRatingMetrics: Boolean,
    titleFocusRequester: FocusRequester,
    noteFocusRequester: FocusRequester,
    onTitleChange: (String) -> Unit,
    onNoteChange: (String) -> Unit,
    onFocusTargetChange: (InlineEditTarget) -> Unit,
    onFieldBlurFlush: () -> Unit,
    onRequestEditTitle: () -> Unit,
    onRequestEditNote: () -> Unit,
    onInsertQuickStamp: (EditorialQuickStamp) -> Unit,
    onCommitEdit: () -> Unit,
    onToggleRatingMetrics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isEditing = editTarget != InlineEditTarget.NONE
    val isTitleFocused = editTarget == InlineEditTarget.TITLE
    val isNoteFocused = editTarget == InlineEditTarget.NOTE
    val focusGuideColor = remember { Color(EditorialNoteTypographyContract.FOCUS_GUIDE_LINE_COLOR_ARGB) }
    val titleGuideProgress by animateFloatAsState(
        targetValue = if (isTitleFocused) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 380f),
        label = "editorial_title_focus_guide",
    )
    val noteGuideProgress by animateFloatAsState(
        targetValue = if (isNoteFocused) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 380f),
        label = "editorial_note_focus_guide",
    )
    val noteAssistProgress by animateFloatAsState(
        targetValue = if (isNoteFocused) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 380f),
        label = "editorial_note_quick_stamps",
    )
    val rarity = rating?.resolvedRarity() ?: PhotoRarity.COMMON
    val rarityComment = rating?.comment?.trim().orEmpty()
    val ratingSummaryDesc = remember(rarity.displayName, rarityComment) {
        AccessibilitySemanticsContract.buildRatingSummaryDescription(
            rarityLabel = rarity.displayName,
            comment = rarityComment,
        )
    }
    val metricsExpandProgress by animateFloatAsState(
        targetValue = if (showRatingMetrics && rating != null && !isEditing) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 360f),
        label = "editorial_metrics_expand",
    )

    Row(
        verticalAlignment = Alignment.Top,
        modifier = modifier.fillMaxWidth(),
    ) {
        // 左侧窄副栏：PLATE 01 + 2.dp × 28.dp 7 级稀有度竖色标 + 稀有度中文名
        Column(
            horizontalAlignment = Alignment.Start,
            modifier = Modifier
                .width(leftRailWidthDp.dp)
                .padding(top = 6.dp),
        ) {
            Text(
                text = plateLabel,
                color = ContrastTypographyContract.GalleryTextSecondary,
                style = TextStyle(
                    fontFamily = LifeFonts.TechMono,
                    fontWeight = FontWeight.Medium,
                    fontSize = 9.5.sp,
                    letterSpacing = 1.1.sp,
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
                softWrap = false,
            )

            Spacer(modifier = Modifier.height(14.dp))

            // 2.dp × 28.dp 7 级稀有度克制竖向色条
            Canvas(
                modifier = Modifier.size(
                    width = EditorialMagazineLayoutContract.RARITY_BAR_WIDTH_DP.dp,
                    height = EditorialMagazineLayoutContract.RARITY_BAR_HEIGHT_DP.dp,
                ),
            ) {
                val barBrush = if (rarity == PhotoRarity.MYTHIC) {
                    val phase = (timeSeconds / 8f) % 1f
                    Brush.verticalGradient(
                        colors = listOf(
                            PhotoRarity.sampleThinFilmIridescence(phase),
                            PhotoRarity.sampleThinFilmIridescence(phase + 0.35f),
                        ),
                    )
                } else {
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(editorialAccentHarmony.rarityBarTopArgb).copy(alpha = 0.92f),
                            Color(editorialAccentHarmony.rarityBarBottomArgb).copy(alpha = 0.76f),
                        ),
                    )
                }
                drawRect(
                    brush = barBrush,
                    topLeft = Offset.Zero,
                    size = Size(size.width, size.height),
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = rarity.displayName,
                color = ContrastTypographyContract.GalleryTextSecondary,
                fontFamily = LifeFonts.ModernSans,
                fontWeight = FontWeight.Normal,
                fontSize = 11.sp,
                letterSpacing = 0.9.sp,
                maxLines = 1,
            )
        }

        Spacer(modifier = Modifier.width(columnGapDp.dp))

        // 右侧主排印内容栏：衬线大标题 + 稀有度导语 + 无框随记正文
        Column(
            horizontalAlignment = Alignment.Start,
            modifier = Modifier.weight(1f),
        ) {
            // 1. 衬线大标题（28.sp, FontFamily.Serif, #F5F3EE, 无框原地编辑 + 聚焦态 0.5.dp 暖象牙左导引线）
            val headlineTextStyle = TextStyle(
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Normal,
                fontSize = EditorialMagazineLayoutContract.DEFAULT_HEADLINE_SIZE_SP.sp,
                lineHeight = EditorialMagazineLayoutContract.DEFAULT_HEADLINE_LINE_HEIGHT_SP.sp,
                letterSpacing = 0.4.sp,
                color = EditorialHeadlineColor,
            )
            val titleAccessibilityDesc = remember(title, isTitleFocused) {
                EditorialNoteTypographyContract.buildTitleFieldAccessibilityDescription(
                    title = title,
                    isFocused = isTitleFocused,
                )
            }
            if (isEditing) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    if (titleGuideProgress > 0.01f) {
                        Box(
                            modifier = Modifier
                                .matchParentSize(),
                        ) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .width(EditorialNoteTypographyContract.FOCUS_GUIDE_LINE_WIDTH_DP.dp)
                                    .fillMaxHeight()
                                    .graphicsLayer {
                                        alpha = titleGuideProgress * EditorialNoteTypographyContract.FOCUS_GUIDE_LINE_ALPHA
                                        scaleY = 0.25f + 0.75f * titleGuideProgress
                                        translationX = (-8).dp.toPx()
                                    }
                                    .background(focusGuideColor),
                            )
                        }
                    }
                    BasicTextField(
                        value = title,
                        onValueChange = onTitleChange,
                        textStyle = headlineTextStyle,
                        cursorBrush = SolidColor(ContrastTypographyContract.BrassPlaqueText),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(titleFocusRequester)
                            .onFocusChanged { focusState ->
                                if (focusState.isFocused) {
                                    onFocusTargetChange(InlineEditTarget.TITLE)
                                } else if (isTitleFocused) {
                                    onFieldBlurFlush()
                                }
                            }
                            .semantics {
                                contentDescription = titleAccessibilityDesc
                            },
                        decorationBox = { innerTextField ->
                            Box(modifier = Modifier.fillMaxWidth()) {
                                if (title.isEmpty()) {
                                    Text(
                                        text = EditorialMagazineLayoutContract.EMPTY_TITLE_HINT,
                                        style = headlineTextStyle.copy(
                                            color = ContrastTypographyContract.GalleryTextMuted,
                                        ),
                                    )
                                }
                                innerTextField()
                            }
                        },
                    )
                }
            } else {
                val hasTitle = title.isNotBlank()
                Text(
                    text = if (hasTitle) title else EditorialMagazineLayoutContract.EMPTY_TITLE_HINT,
                    style = headlineTextStyle.copy(
                        color = if (hasTitle) EditorialHeadlineColor else ContrastTypographyContract.GalleryTextMuted,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            role = Role.Button
                            contentDescription = titleAccessibilityDesc
                            onClick(label = "编辑标题") {
                                onRequestEditTitle()
                                true
                            }
                        }
                        .pointerInput(Unit) {
                            detectTapGestures { onRequestEditTitle() }
                        },
                )
            }

            // 2. 编辑导语 / 稀有度一句短评（暖象牙 #CFCAC0，14.sp，行高 22.sp）
            if (rarityComment.isNotEmpty()) {
                Spacer(modifier = Modifier.height(14.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics(mergeDescendants = true) {
                            contentDescription = ratingSummaryDesc
                            if (rating != null && !isEditing) {
                                role = Role.Button
                                onClick(label = if (showRatingMetrics) "收起画面维度" else "展开画面维度") {
                                    onToggleRatingMetrics()
                                    true
                                }
                            }
                        }
                        .pointerInput(rating, isEditing) {
                            if (rating != null && !isEditing) {
                                detectTapGestures { onToggleRatingMetrics() }
                            }
                        },
                ) {
                    Text(
                        text = rarityComment,
                        style = MuseumTypographyTokens.curatorialCommentStyle.copy(
                            fontSize = EditorialMagazineLayoutContract.DEFAULT_LEAD_SIZE_SP.sp,
                            lineHeight = EditorialMagazineLayoutContract.DEFAULT_LEAD_LINE_HEIGHT_SP.sp,
                            color = EditorialLeadColor,
                        ),
                    )

                    // 轻触导语平滑展开无框 4 维细线指标（构图 / 光影 / 情绪 / 叙事，零圆角卡片，零百分制打分）
                    if (rating != null && metricsExpandProgress > 0.02f) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = (14f * metricsExpandProgress).dp)
                                .graphicsLayer {
                                    alpha = metricsExpandProgress
                                },
                        ) {
                            EditorialHairlineRule(color = GalleryCoolMetalRim.copy(alpha = 0.12f))
                            Spacer(modifier = Modifier.height(2.dp))
                            val axes = listOf(
                                "构图" to rating.dimensions.composition,
                                "光影" to rating.dimensions.lighting,
                                "情绪" to rating.dimensions.mood,
                                "叙事" to rating.dimensions.narrative,
                            )
                            axes.forEach { (axisName, axisScore) ->
                                EditorialAxisHairlineRow(
                                    label = axisName,
                                    ratio = axisScore.coerceIn(0f, 1f),
                                    accentColor = rarity.secondaryColor,
                                )
                            }
                        }
                    }
                }
            }

            // 3. 个人随记正文（15.sp / 26.sp 黄金行高，#E8E4DC，纯阅读态零多余 UI，聚焦态左侧 0.5.dp 暖象牙导引线 + 单行微印章条）
            Spacer(modifier = Modifier.height(18.dp))
            val bodyTextStyle = TextStyle(
                fontFamily = LifeFonts.ModernSans,
                fontWeight = FontWeight.Normal,
                fontSize = EditorialNoteTypographyContract.NOTE_BODY_FONT_SIZE_SP.sp,
                lineHeight = EditorialNoteTypographyContract.NOTE_BODY_LINE_HEIGHT_SP.sp,
                letterSpacing = 0.25.sp,
                color = EditorialBodyColor,
            )
            val noteAccessibilityDesc = remember(note, isNoteFocused) {
                EditorialNoteTypographyContract.buildNoteFieldAccessibilityDescription(
                    note = note,
                    isFocused = isNoteFocused,
                )
            }
            if (isEditing) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        if (noteGuideProgress > 0.01f) {
                            Box(
                                modifier = Modifier
                                    .matchParentSize(),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.CenterStart)
                                        .width(EditorialNoteTypographyContract.FOCUS_GUIDE_LINE_WIDTH_DP.dp)
                                        .fillMaxHeight()
                                        .graphicsLayer {
                                            alpha = noteGuideProgress * EditorialNoteTypographyContract.FOCUS_GUIDE_LINE_ALPHA
                                            scaleY = 0.25f + 0.75f * noteGuideProgress
                                            translationX = (-8).dp.toPx()
                                        }
                                        .background(focusGuideColor),
                                )
                            }
                        }
                        BasicTextField(
                            value = note,
                            onValueChange = onNoteChange,
                            textStyle = bodyTextStyle,
                            cursorBrush = SolidColor(ContrastTypographyContract.BrassPlaqueText),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(noteFocusRequester)
                                .onFocusChanged { focusState ->
                                    if (focusState.isFocused) {
                                        onFocusTargetChange(InlineEditTarget.NOTE)
                                    } else if (isNoteFocused) {
                                        onFieldBlurFlush()
                                    }
                                }
                                .semantics {
                                    contentDescription = noteAccessibilityDesc
                                },
                            decorationBox = { innerTextField ->
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    if (note.isEmpty()) {
                                        Text(
                                            text = EditorialMagazineLayoutContract.EMPTY_NOTE_HINT,
                                            style = bodyTextStyle.copy(
                                                color = ContrastTypographyContract.GalleryTextMuted,
                                            ),
                                        )
                                    }
                                    innerTextField()
                                }
                            },
                        )
                    }

                    // 随记聚焦态极克制单行微印章条（插入时刻 · 插入画幅 · 完成，纯 graphicsLayer 弹簧显隐）
                    if (noteAssistProgress > 0.01f) {
                        EditorialNoteQuickStampBar(
                            quickStamps = quickStamps,
                            progress = noteAssistProgress,
                            onInsertStamp = onInsertQuickStamp,
                            onCommitEdit = onCommitEdit,
                        )
                    }
                }
            } else {
                val paragraphs = remember(note) {
                    val guardedNote = ExhibitEditorialMicroCraftContract.clampEditorialNoteForSpread(note)
                    EditorialNoteTypographyContract.splitReadingParagraphs(guardedNote)
                }
                val hasNote = paragraphs.isNotEmpty()
                Column(
                    verticalArrangement = Arrangement.spacedBy(
                        EditorialNoteTypographyContract.NOTE_PARAGRAPH_SPACING_DP.dp,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics(mergeDescendants = true) {
                            role = Role.Button
                            contentDescription = noteAccessibilityDesc
                            onClick(label = "编辑随记") {
                                onRequestEditNote()
                                true
                            }
                        }
                        .pointerInput(Unit) {
                            detectTapGestures { onRequestEditNote() }
                        },
                ) {
                    if (hasNote) {
                        paragraphs.forEach { paragraph ->
                            Text(
                                text = paragraph,
                                style = bodyTextStyle,
                            )
                        }
                    } else {
                        Text(
                            text = EditorialMagazineLayoutContract.EMPTY_NOTE_HINT,
                            style = bodyTextStyle.copy(
                                color = ContrastTypographyContract.GalleryTextMuted,
                            ),
                        )
                    }
                }
            }
        }
    }
}

/**
 * 随记聚焦编辑态单行出版级微印章辅助条（无阴影、`0.5.dp` 极细单色描边、`>= 48.dp` 隐形热区、WCAG AAA、`tnum`）：
 * 仅在随记聚焦时弹簧浮现，失焦顺滑收隐，提供「插入时刻」、「插入画幅」与「完成」三枚克制微钮。
 */
@Composable
private fun EditorialNoteQuickStampBar(
    quickStamps: List<EditorialQuickStamp>,
    progress: Float,
    onInsertStamp: (EditorialQuickStamp) -> Unit,
    onCommitEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val chipShape = remember { RoundedCornerShape(2.dp) }
    val chipTextStyle = remember {
        TextStyle(
            fontFamily = LifeFonts.ModernSans,
            fontWeight = FontWeight.Normal,
            fontSize = 11.sp,
            letterSpacing = 0.5.sp,
            fontFeatureSettings = ContrastTypographyContract.TabularNumFeature,
        )
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .graphicsLayer {
                alpha = progress.coerceIn(0f, 1f)
                translationY = (1f - progress) * 6.dp.toPx()
            },
    ) {
        quickStamps.forEach { stamp ->
            val stampTalkBack = remember(stamp) {
                EditorialNoteTypographyContract.buildQuickStampAccessibilityDescription(stamp)
            }
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .heightIn(min = 48.dp)
                    .semantics(mergeDescendants = true) {
                        role = Role.Button
                        contentDescription = stampTalkBack
                        onClick(label = stamp.actionLabel) {
                            onInsertStamp(stamp)
                            true
                        }
                    }
                    .pointerInput(stamp) {
                        detectTapGestures { onInsertStamp(stamp) }
                    },
            ) {
                Text(
                    text = stamp.actionLabel,
                    color = ContrastTypographyContract.GalleryTextBody,
                    style = chipTextStyle,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .border(
                            width = 0.5.dp,
                            color = GalleryCoolMetalRim.copy(alpha = 0.24f),
                            shape = chipShape,
                        )
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                )
            }
        }

        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .heightIn(min = 48.dp)
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    contentDescription = EditorialNoteTypographyContract.CONTENT_DESC_DONE_EDITING
                    onClick(label = EditorialNoteTypographyContract.ACTION_DONE_EDITING) {
                        onCommitEdit()
                        true
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures { onCommitEdit() }
                },
        ) {
            Text(
                text = EditorialNoteTypographyContract.ACTION_DONE_EDITING,
                color = ContrastTypographyContract.BrassPlaqueText,
                style = chipTextStyle.copy(fontWeight = FontWeight.Medium),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .border(
                        width = 0.5.dp,
                        color = ContrastTypographyContract.BrassPlaqueText.copy(alpha = 0.42f),
                        shape = chipShape,
                    )
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
private fun EditorialAxisHairlineRow(
    label: String,
    ratio: Float,
    accentColor: Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = label,
            color = ContrastTypographyContract.GalleryTextMuted,
            fontFamily = LifeFonts.ModernSans,
            fontWeight = FontWeight.Normal,
            fontSize = 11.sp,
            letterSpacing = 0.6.sp,
            modifier = Modifier.width(30.dp),
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.5.dp)
                .background(GalleryCoolMetalRim.copy(alpha = 0.14f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(ratio.coerceIn(0.06f, 1f))
                    .height(1.5.dp)
                    .background(accentColor.copy(alpha = 0.78f)),
            )
        }
    }
}

/**
 * 底部出版级版权页 Colophon 光学铭牌（2×2 精密等宽索引表，零圆角卡片）：
 * 排布 `光学`（`OPTICS`）、`画幅`（`FORMAT`）、`时刻`（`CAPTURED`）、`装裱`（`MOUNTING`），
 * 全部数值强制 `tnum` 等宽对齐，接入完整中文 TalkBack 合并朗读。
 */
@Composable
private fun ExhibitOpticalExifPlaque(
    rows: List<EditorialColophonRow>,
    snapshot: PhotoExifSnapshot?,
    aspectClass: CuratedAspectClass,
    modifier: Modifier = Modifier,
) {
    val aspectTalkBack = remember(aspectClass) {
        MuseumFrameAspectContract.formatAspectTalkBackLabel(aspectClass)
    }
    val exifSpoken = remember(snapshot) {
        if (snapshot != null) PhotoExifContract.buildAccessibilityDescription(snapshot) else ""
    }
    val mergedTalkBack = remember(rows, aspectTalkBack, exifSpoken) {
        val rowSummary = rows.joinToString("，") { "${it.label} ${it.value}" }
        listOf(exifSpoken, "画幅 $aspectTalkBack", rowSummary)
            .filter { it.isNotBlank() }
            .joinToString("，")
    }

    val firstPair = rows.take(2)
    val secondPair = rows.drop(2).take(2)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                contentDescription = mergedTalkBack
            },
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            firstPair.forEach { cell ->
                ColophonGridCell(
                    row = cell,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        EditorialHairlineRule(color = GalleryCoolMetalRim.copy(alpha = 0.10f))
        Spacer(modifier = Modifier.height(14.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            secondPair.forEach { cell ->
                ColophonGridCell(
                    row = cell,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun ColophonGridCell(
    row: EditorialColophonRow,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = row.label,
                color = ContrastTypographyContract.GalleryTextMuted,
                fontFamily = LifeFonts.ModernSans,
                fontWeight = FontWeight.Normal,
                fontSize = 10.5.sp,
                letterSpacing = 0.8.sp,
                maxLines = 1,
            )
            if (row.technicalTag.isNotEmpty()) {
                Text(
                    text = row.technicalTag,
                    color = ContrastTypographyContract.BrassPlaqueText.copy(alpha = 0.72f),
                    style = TextStyle(
                        fontFamily = LifeFonts.TechMono,
                        fontWeight = FontWeight.Medium,
                        fontSize = 8.5.sp,
                        letterSpacing = 1.2.sp,
                        fontFeatureSettings = "tnum",
                    ),
                    maxLines = 1,
                )
            }
        }
        val lines = row.displayLines.ifEmpty { listOf(row.value) }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            lines.forEach { line ->
                Text(
                    text = line,
                    color = ContrastTypographyContract.GalleryTextBody,
                    style = TextStyle(
                        fontFamily = LifeFonts.TechMono,
                        fontWeight = FontWeight.Normal,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        letterSpacing = 0.35.sp,
                        fontFeatureSettings = "tnum",
                    ),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
