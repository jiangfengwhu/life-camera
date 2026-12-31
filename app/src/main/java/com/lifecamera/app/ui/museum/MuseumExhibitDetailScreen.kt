package com.lifecamera.app.ui.museum

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.lifecamera.app.LifeCameraApplication
import com.lifecamera.app.audio.CassetteAudioController
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.PaperJournalStorage
import com.lifecamera.app.data.PhotoAmbientColorExtractor
import com.lifecamera.app.data.PhotoExifContract
import com.lifecamera.app.data.PhotoExifSnapshot
import com.lifecamera.app.data.PhotoExportOutcome
import com.lifecamera.app.data.PhotoRarity
import com.lifecamera.app.data.PhotoStorage
import com.lifecamera.app.data.VoiceMemoStorage
import com.lifecamera.app.shaders.MuseumFrameWallShadowShader
import com.lifecamera.app.shaders.museumMicroCementWallBackground
import com.lifecamera.app.ui.accessibility.AccessibilitySemanticsContract
import com.lifecamera.app.ui.accessibility.ReducedMotionAdaptationSpec
import com.lifecamera.app.ui.accessibility.ReducedMotionPolicy
import com.lifecamera.app.ui.detail.CassetteDeckPhase
import com.lifecamera.app.ui.detail.PostcardFlipAndCassetteContract
import com.lifecamera.app.ui.exhibit.ExhibitPagerAction
import com.lifecamera.app.ui.exhibit.ExhibitPagerGestureContract
import com.lifecamera.app.ui.journal.JournalStickerItem
import com.lifecamera.app.ui.journal.JournalStickerKind
import com.lifecamera.app.ui.journal.JournalStroke
import com.lifecamera.app.ui.journal.JournalTextFontStyle
import com.lifecamera.app.ui.journal.JournalTextNoteItem
import com.lifecamera.app.ui.journal.PAPER_INK_PALETTE
import com.lifecamera.app.ui.journal.PaperCornerMetadataPillModel
import com.lifecamera.app.ui.journal.PaperCornerMetadataPillSpec
import com.lifecamera.app.ui.journal.PaperJournalAccessibilitySpec
import com.lifecamera.app.ui.journal.PaperJournalAutosaveAction
import com.lifecamera.app.ui.journal.PaperJournalAutosavePolicySpec
import com.lifecamera.app.ui.journal.PaperJournalAutosaveTrigger
import com.lifecamera.app.ui.journal.PaperJournalCanvasOverlay
import com.lifecamera.app.ui.journal.PaperJournalCanvasSnapshot
import com.lifecamera.app.ui.journal.PaperJournalContract
import com.lifecamera.app.ui.journal.PaperJournalDocument
import com.lifecamera.app.ui.journal.PaperJournalExporter
import com.lifecamera.app.ui.journal.PaperJournalLayoutSafeAreaSpec
import com.lifecamera.app.ui.journal.PaperJournalSemanticLabel
import com.lifecamera.app.ui.journal.PaperJournalStickerAndExportContract
import com.lifecamera.app.ui.journal.PaperJournalUiState
import com.lifecamera.app.ui.journal.PaperJournalUndoStack
import com.lifecamera.app.ui.journal.PaperPhotoAdaptivePaletteSpec
import com.lifecamera.app.ui.journal.PaperTactileCue
import com.lifecamera.app.ui.journal.PaperToolTray
import com.lifecamera.app.ui.layout.EdgeToEdgeInsetsContract
import com.lifecamera.app.ui.motion.SharedElementTransitionContract
import com.lifecamera.app.ui.perf.CraftRenderBudget
import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.perf.ThermalAndBatteryCraftContract
import com.lifecamera.app.ui.theme.ContrastTypographyContract
import com.lifecamera.app.ui.theme.MuseumTypographyTokens
import com.lifecamera.app.ui.theme.XiangsuChicPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private val PaperCanvasBackdrop = XiangsuChicPalette.WarmCreamWall
private val MicroChromeSurface = Color(0xCC121318)
private val MicroChromeBorder = Color(0x40DCE4F2)
private val MicroDrawerSurface = Color(0xF014151B)

/**
 * 3D 实体相卡载体材质映射（与首页首尔圣水洞轻盈悬浮相卡同源同步）：
 * 拍立得厚卡 / 磨砂亚克力 / 糖果搪瓷。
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
        displayLabel = "奶油拍立得厚卡",
        materialLabel = "拍立得厚卡",
        frameStyle = MuseumFrameStyle.WALNUT,
        swatchColor = Color(0xFFFFFDF7),
        matTint = Color(0xFFFAF6EE),
        matWarmth = 0.08f,
        pageTint = Color(0xFFFBF8F1),
        ribbonColors = listOf(Color(0xFFFFDF6B), Color(0xFFFF7D6B), Color(0xFFF5EFE4)),
    ),
    PURE_MINIMAL(
        key = MemoryRecord.MAT_THEME_PURE_MINIMAL,
        displayLabel = "透亮磨砂亚克力",
        materialLabel = "磨砂亚克力",
        frameStyle = MuseumFrameStyle.MATTE_EBONY,
        swatchColor = Color(0xFFE7EFFA),
        matTint = Color(0xFFF4F8FE),
        matWarmth = 0.0f,
        pageTint = Color(0xFFF7F9FC),
        ribbonColors = listOf(Color(0xFF569BFF), Color(0xFFCFE4FF), Color(0xFF8BE2C3)),
    ),
    MINT_SALT(
        key = MemoryRecord.MAT_THEME_MINT_SALT,
        displayLabel = "奶油糖果搪瓷",
        materialLabel = "糖果搪瓷",
        frameStyle = MuseumFrameStyle.BRUSHED_BRONZE,
        swatchColor = Color(0xFFFFE5A3),
        matTint = Color(0xFFFFF8E8),
        matWarmth = 0.04f,
        pageTint = Color(0xFFFBF8F1),
        ribbonColors = listOf(Color(0xFFFFDF6B), Color(0xFFFFB7A5), Color(0xFF8BE2C3)),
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
 * 保留纯 Kotlin 排印辅助函数（供历史单元测试兼容，不再作为详情页 UI 入口）。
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

/**
 * 第 80 轮彻底推倒重做：全屏整图 + iOS Paper 风格手账创作编辑页（Paper by FiftyThree / WeTransfer）。
 *
 * 核心体验与红线守卫：
 * 1. **打开即全屏整张照片**：彻底移除旧版杂志风多栏排版、大号衬线标题与底部版权表，保留首页到全屏画布的共享元素平滑展开；
 * 2. **直接手绘创作画布（[PaperJournalCanvasOverlay]）**：叠加于整张照片之上，支持 5 种画具二次贝塞尔实时手绘与自动防抖原子落盘；
 * 3. **可收放物理笔具托盘（[PaperToolTray]）**：底部悬浮精工矢量实体画具（选中上浮 `10dp` + 棘轮触觉）、9 色精选墨水盘、撤销/重做与一键收起；
 * 4. **极克制角落微菜单**：顶部仅保留极简悬浮微图标（返回、收放笔具、信息/画框 3 色票/导出分享/可撤销删除微抽屉），默认绝不遮挡照片；
 * 5. **严格手势仲裁与红线**：托盘展开时单指绘画 + 双指捏合缩放；托盘收起时双指缩放 + 左右滑切展品 + 轻触画布重新展开；全部控件 `>= 48dp` 热区、Edge-to-Edge 安全区避让，零 `fadeIn`/`fadeOut`/`Crossfade`。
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
    tiltXProvider: () -> Float = { tiltX },
    tiltYProvider: () -> Float = { tiltY },
    motionPolicy: ReducedMotionPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(
        ReducedMotionAdaptationSpec.DEFAULT_DURATION_SCALE,
    ),
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current

    // Edge-to-Edge 安全区避让（联合 statusBars + displayCutout + navigationBars + ime）
    val navBarBottomDp = with(density) { WindowInsets.navigationBars.getBottom(this).toDp().value }
    val imeBottomDp = with(density) { WindowInsets.ime.getBottom(this).toDp().value }
    val safeArea = EdgeToEdgeInsetsContract.computeSafeAreaInsetsDp(
        statusBarTopDp = with(density) { WindowInsets.statusBars.getTop(this).toDp().value },
        displayCutoutTopDp = with(density) { WindowInsets.displayCutout.getTop(this).toDp().value },
        navigationBarBottomDp = navBarBottomDp,
        imeBottomDp = imeBottomDp,
        cutoutStartDp = with(density) { WindowInsets.displayCutout.getLeft(this, layoutDirection).toDp().value },
        cutoutEndDp = with(density) { WindowInsets.displayCutout.getRight(this, layoutDirection).toDp().value },
    )

    // 画框材质状态（同步首页 3D 装裱画框与持久化偏好）
    var currentMatTheme by remember(record.id, frameStyle) {
        mutableStateOf(ExhibitMatTheme.resolveForRecord(record, frameStyle))
    }

    // 默认以 100% 纯净全屏照片正面进入；手账工具托盘收起（可从背面「手账画笔」轻量入口随时展开编辑旧版手账）
    var journalUiState by remember(record.id) { mutableStateOf(PaperJournalUiState(isTrayExpanded = false)) }
    val undoStack = remember(record.id) { PaperJournalUndoStack() }
    var committedStrokes by remember(record.id) { mutableStateOf<List<JournalStroke>>(emptyList()) }
    var committedStickers by remember(record.id) { mutableStateOf<List<JournalStickerItem>>(emptyList()) }
    var committedTextNotes by remember(record.id) { mutableStateOf<List<JournalTextNoteItem>>(emptyList()) }
    var journalLoaded by remember(record.id) { mutableStateOf(false) }
    var dirtyRevision by remember(record.id) { mutableIntStateOf(0) }
    var lastSavedRevision by remember(record.id) { mutableIntStateOf(0) }

    val hasAnyJournalContent = committedStrokes.isNotEmpty() ||
        committedStickers.isNotEmpty() ||
        committedTextNotes.isNotEmpty()

    val defaultStampDate = remember(record.timestampMillis) {
        val safeMillis = if (record.timestampMillis > 0L) record.timestampMillis else System.currentTimeMillis()
        SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date(safeMillis))
    }

    fun applyCanvasSnapshot(snapshot: PaperJournalCanvasSnapshot) {
        committedStrokes = snapshot.strokes
        committedStickers = snapshot.stickers
        committedTextNotes = snapshot.textNotes
        dirtyRevision++
    }

    val latestRecordId by rememberUpdatedState(record.id)
    val latestCommittedStrokes by rememberUpdatedState(committedStrokes)
    val latestCommittedStickers by rememberUpdatedState(committedStickers)
    val latestCommittedTextNotes by rememberUpdatedState(committedTextNotes)
    val latestJournalLoaded by rememberUpdatedState(journalLoaded)
    val latestDirtyRevision by rememberUpdatedState(dirtyRevision)
    val latestLastSavedRevision by rememberUpdatedState(lastSavedRevision)

    fun flushDirtyJournalAsync(trigger: PaperJournalAutosaveTrigger) {
        val decision = PaperJournalAutosavePolicySpec.evaluateJournalAutosave(
            trigger = trigger,
            isLoaded = latestJournalLoaded,
            currentRevision = latestDirtyRevision,
            lastPersistedRevision = latestLastSavedRevision,
        )
        if (decision.action != PaperJournalAutosaveAction.FLUSH_IMMEDIATELY) return
        val targetRecordId = latestRecordId
        val targetRevision = decision.revisionToPersist
        val doc = PaperJournalDocument(
            photoId = targetRecordId,
            strokes = latestCommittedStrokes,
            stickers = latestCommittedStickers,
            textNotes = latestCommittedTextNotes,
            updatedAtMillis = System.currentTimeMillis(),
        )
        PaperJournalStorage.saveDocumentAsync(
            context = context.applicationContext,
            document = doc,
        ) { saved ->
            if (saved && latestRecordId == targetRecordId && targetRevision > latestLastSavedRevision) {
                lastSavedRevision = targetRevision
            }
        }
    }

    // 异步非阻塞提取当前照片的 3 枚 OKLab 自适应手账墨水色票（绝不阻塞主线程）
    LaunchedEffect(record.id, record.photoPath) {
        val adaptiveColors = withContext(Dispatchers.Default) {
            val ambientPalette = PhotoAmbientColorExtractor.extractForMemory(
                memoryId = record.id,
                photoPath = record.photoPath,
            )
            PaperPhotoAdaptivePaletteSpec.extractAdaptiveInkColorsFromPalette(ambientPalette)
        }
        journalUiState = journalUiState.withPhotoAdaptiveColors(adaptiveColors)
    }

    // 异步加载该照片对应的非破坏性手账矢量文档（100% 兼容第 80 轮旧版 JSON）
    LaunchedEffect(record.id) {
        journalLoaded = false
        val doc = PaperJournalStorage.loadDocument(context, record.id)
        undoStack.resetDocument(doc)
        committedStrokes = undoStack.currentStrokes
        committedStickers = undoStack.currentStickers
        committedTextNotes = undoStack.currentTextNotes
        dirtyRevision = 0
        lastSavedRevision = 0
        PaperJournalStorage.markDraftClean(record.id)
        journalLoaded = true
    }

    // 同步未落盘脏草稿保护标记，确保低内存压力裁剪 LRU 缓存时绝不误伤正在编辑中的手账草稿
    LaunchedEffect(record.id, dirtyRevision, lastSavedRevision, journalLoaded) {
        if (journalLoaded && dirtyRevision != lastSavedRevision) {
            PaperJournalStorage.markDraftDirty(record.id)
        } else {
            PaperJournalStorage.markDraftClean(record.id)
        }
    }

    // 创作后 350ms 静默防抖异步原子持久化（经由 PaperJournalAutosavePolicySpec 统一评估）
    LaunchedEffect(record.id, dirtyRevision, journalLoaded) {
        val decision = PaperJournalAutosavePolicySpec.evaluateJournalAutosave(
            trigger = PaperJournalAutosaveTrigger.EDIT_DEBOUNCE,
            isLoaded = journalLoaded,
            currentRevision = dirtyRevision,
            lastPersistedRevision = lastSavedRevision,
            debounceMs = PaperJournalContract.AUTO_SAVE_DEBOUNCE_MS,
        )
        if (decision.action != PaperJournalAutosaveAction.SCHEDULE_DEBOUNCED) return@LaunchedEffect
        delay(decision.delayMs)
        val doc = PaperJournalDocument(
            photoId = record.id,
            strokes = committedStrokes,
            stickers = committedStickers,
            textNotes = committedTextNotes,
            updatedAtMillis = System.currentTimeMillis(),
        )
        if (PaperJournalStorage.saveDocument(context, doc)) {
            lastSavedRevision = decision.revisionToPersist
            PaperJournalStorage.markDraftClean(record.id)
        }
    }

    // 3D 翻面明信片状态（「像」正面 0° ↔「诉」背面 180°，支持系统减弱动效瞬时落位）
    var isFlippedToBack by remember(record.id) { mutableStateOf(false) }
    val flipRotationY = remember(record.id) { Animatable(0f) }
    val flipRenderState = PostcardFlipAndCassetteContract.computeFlipRenderState(
        rotationYDeg = flipRotationY.value,
        reduceMotion = motionPolicy.isReducedMotion,
    )

    // 正面下拉弹性返回首页位移状态
    val pullDownDismissPx = remember(record.id) { Animatable(0f) }

    // 背面明信片写信草稿（100% 复用 MemoryRecord.note，350ms 防抖原子持久化）
    var storyDraft by remember(record.id) {
        mutableStateOf(PostcardFlipAndCassetteContract.sanitizeStoryText(record.note))
    }
    var lastPersistedStory by remember(record.id) {
        mutableStateOf(PostcardFlipAndCassetteContract.sanitizeStoryText(record.note))
    }
    var isStorySaving by remember(record.id) { mutableStateOf(false) }
    val latestRecord by rememberUpdatedState(record)
    val latestStoryDraft by rememberUpdatedState(storyDraft)
    val latestLastPersistedStory by rememberUpdatedState(lastPersistedStory)
    val latestOnSaveRecord by rememberUpdatedState(onSaveRecord)

    fun flushDirtyStoryNow() {
        val sanitized = PostcardFlipAndCassetteContract.sanitizeStoryText(latestStoryDraft)
        if (sanitized == latestLastPersistedStory) return
        lastPersistedStory = sanitized
        isStorySaving = false
        latestOnSaveRecord(latestRecord.copy(note = sanitized))
    }

    LaunchedEffect(record.id, storyDraft) {
        val sanitized = PostcardFlipAndCassetteContract.sanitizeStoryText(storyDraft)
        if (sanitized == lastPersistedStory) {
            isStorySaving = false
            return@LaunchedEffect
        }
        isStorySaving = true
        delay(PostcardFlipAndCassetteContract.STORY_AUTOSAVE_DEBOUNCE_MS)
        lastPersistedStory = sanitized
        isStorySaving = false
        onSaveRecord(record.copy(note = sanitized))
    }

    // 背面拟物微型磁带录音机控制器与状态
    val audioController = remember(context) { CassetteAudioController(context) }
    var cassettePhase by remember(record.id) { mutableStateOf(CassetteDeckPhase.IDLE_EMPTY) }
    var hasVoiceMemo by remember(record.id) { mutableStateOf(false) }
    var voiceDurationMs by remember(record.id) { mutableStateOf(0L) }
    var cassetteElapsedMs by remember(record.id) { mutableStateOf(0L) }
    var recordingStartWallMs by remember(record.id) { mutableStateOf(0L) }
    var reelAngleDeg by remember(record.id) { mutableFloatStateOf(0f) }
    var vuBars by remember(record.id) {
        mutableStateOf(List(PostcardFlipAndCassetteContract.DEFAULT_VU_BAR_COUNT) { 0.06f })
    }
    var pendingRecordAfterPermission by remember(record.id) { mutableStateOf(false) }

    LaunchedEffect(record.id) {
        val exists = withContext(Dispatchers.IO) {
            VoiceMemoStorage.hasVoiceMemoSync(context, record.id)
        }
        hasVoiceMemo = exists
        voiceDurationMs = if (exists) {
            VoiceMemoStorage.readVoiceMemoDurationMs(context, record.id)
        } else {
            0L
        }
        cassetteElapsedMs = 0L
        cassettePhase = if (exists) CassetteDeckPhase.IDLE_RECORDED else CassetteDeckPhase.IDLE_EMPTY
    }

    fun startCassetteRecordingInternal() {
        if (!audioController.hasMicrophoneHardware()) {
            tactile.haptic(HapticCue.TICK)
            cassettePhase = CassetteDeckPhase.MIC_UNAVAILABLE
            return
        }
        val started = audioController.startRecording(record.id)
        if (started) {
            tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.80f)
            recordingStartWallMs = System.currentTimeMillis()
            cassetteElapsedMs = 0L
            cassettePhase = CassetteDeckPhase.RECORDING
        } else {
            tactile.haptic(HapticCue.TICK)
            cassettePhase = CassetteDeckPhase.ERROR
        }
    }

    fun stopCassetteRecordingInternal(commit: Boolean = true) {
        val committed = audioController.stopRecording(commit = commit)
        tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.CLICK, volume = 0.76f)
        if (committed != null) {
            hasVoiceMemo = true
            cassetteElapsedMs = 0L
            cassettePhase = CassetteDeckPhase.IDLE_RECORDED
            scope.launch {
                voiceDurationMs = VoiceMemoStorage.readVoiceMemoDurationMs(context, record.id)
            }
        } else {
            val stillHas = VoiceMemoStorage.hasVoiceMemoSync(context, record.id)
            hasVoiceMemo = stillHas
            cassetteElapsedMs = 0L
            cassettePhase = if (stillHas) CassetteDeckPhase.IDLE_RECORDED else CassetteDeckPhase.IDLE_EMPTY
        }
    }

    fun releaseCassetteHardwareSafely() {
        val wasRecording = audioController.isRecording
        val committed = audioController.stopAndReleaseAll(commitActiveRecording = true)
        if (wasRecording && committed != null) {
            hasVoiceMemo = true
            cassettePhase = CassetteDeckPhase.IDLE_RECORDED
        } else if (cassettePhase == CassetteDeckPhase.RECORDING ||
            cassettePhase == CassetteDeckPhase.PLAYING ||
            cassettePhase == CassetteDeckPhase.PAUSED
        ) {
            cassettePhase = if (hasVoiceMemo) CassetteDeckPhase.IDLE_RECORDED else CassetteDeckPhase.IDLE_EMPTY
        }
        cassetteElapsedMs = 0L
        vuBars = List(PostcardFlipAndCassetteContract.DEFAULT_VU_BAR_COUNT) { 0.06f }
    }

    val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val shouldStart = pendingRecordAfterPermission
        pendingRecordAfterPermission = false
        if (granted && shouldStart) {
            startCassetteRecordingInternal()
        } else if (!granted) {
            tactile.haptic(HapticCue.TICK)
            cassettePhase = CassetteDeckPhase.PERMISSION_DENIED
        }
    }

    fun handleToggleRecord() {
        if (cassettePhase == CassetteDeckPhase.RECORDING) {
            stopCassetteRecordingInternal(commit = true)
            return
        }
        if (!audioController.hasMicrophoneHardware()) {
            tactile.haptic(HapticCue.TICK)
            cassettePhase = CassetteDeckPhase.MIC_UNAVAILABLE
            return
        }
        if (!audioController.hasRecordAudioPermission()) {
            pendingRecordAfterPermission = true
            recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        startCassetteRecordingInternal()
    }

    fun handleTogglePlayPause() {
        if (cassettePhase == CassetteDeckPhase.PLAYING) {
            audioController.pausePlayback()
            tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.72f)
            cassettePhase = CassetteDeckPhase.PAUSED
            return
        }
        val started = audioController.startOrResumePlayback(
            photoId = record.id,
            onCompletion = {
                scope.launch {
                    cassetteElapsedMs = 0L
                    cassettePhase = if (hasVoiceMemo) CassetteDeckPhase.IDLE_RECORDED else CassetteDeckPhase.IDLE_EMPTY
                }
            },
            onError = {
                scope.launch {
                    cassetteElapsedMs = 0L
                    cassettePhase = CassetteDeckPhase.ERROR
                }
            },
        )
        if (started) {
            tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.78f)
            val playerDuration = audioController.currentPlaybackDurationMs()
            if (playerDuration > 0L) voiceDurationMs = playerDuration
            cassettePhase = CassetteDeckPhase.PLAYING
        } else {
            tactile.haptic(HapticCue.TICK)
            cassettePhase = CassetteDeckPhase.ERROR
        }
    }

    fun handleReRecordOrDeleteVoice() {
        audioController.stopAndReleaseAll(commitActiveRecording = false)
        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.TICK, volume = 0.72f)
        scope.launch {
            VoiceMemoStorage.deleteVoiceMemo(context, record.id)
            hasVoiceMemo = false
            voiceDurationMs = 0L
            cassetteElapsedMs = 0L
            cassettePhase = CassetteDeckPhase.IDLE_EMPTY
        }
    }

    // 实时驱动磁带双卷轴旋转与 12 段 VU LED 电平跳动
    LaunchedEffect(record.id, cassettePhase, motionPolicy.isReducedMotion) {
        if (cassettePhase != CassetteDeckPhase.RECORDING && cassettePhase != CassetteDeckPhase.PLAYING) {
            vuBars = List(PostcardFlipAndCassetteContract.DEFAULT_VU_BAR_COUNT) { 0.06f }
            return@LaunchedEffect
        }
        val tickMs = 50L
        var elapsedSec = 0f
        while (isActive) {
            delay(tickMs)
            elapsedSec += tickMs / 1000f
            val speedDegPerSec = PostcardFlipAndCassetteContract.computeReelRotationSpeedDegPerSec(cassettePhase)
            if (!motionPolicy.isReducedMotion && speedDegPerSec > 0f) {
                reelAngleDeg = (reelAngleDeg + speedDegPerSec * (tickMs / 1000f)) % 360f
            }
            if (cassettePhase == CassetteDeckPhase.RECORDING) {
                val nowElapsed = (System.currentTimeMillis() - recordingStartWallMs).coerceAtLeast(0L)
                cassetteElapsedMs = nowElapsed
                val amp = audioController.pollRecordingAmplitude()
                vuBars = PostcardFlipAndCassetteContract.normalizeAmplitudeToVuBars(
                    rawAmplitude = amp,
                    phaseSeconds = elapsedSec,
                )
                if (nowElapsed >= PostcardFlipAndCassetteContract.MAX_RECORDING_DURATION_MS) {
                    stopCassetteRecordingInternal(commit = true)
                    break
                }
            } else if (cassettePhase == CassetteDeckPhase.PLAYING) {
                val posMs = audioController.currentPlaybackPositionMs()
                cassetteElapsedMs = posMs
                vuBars = PostcardFlipAndCassetteContract.synthesizePlaybackVuBars(elapsedMs = posMs)
            }
        }
    }

    // 切后台（ON_PAUSE / ON_STOP）即时非阻塞后台刷盘并确定性释放录音/播放硬件资源
    DisposableEffect(lifecycleOwner) {
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    flushDirtyJournalAsync(PaperJournalAutosaveTrigger.LIFECYCLE_PAUSE)
                    flushDirtyStoryNow()
                    releaseCassetteHardwareSafely()
                }
                Lifecycle.Event.ON_STOP -> {
                    flushDirtyJournalAsync(PaperJournalAutosaveTrigger.LIFECYCLE_STOP)
                    flushDirtyStoryNow()
                    releaseCassetteHardwareSafely()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
        }
    }

    // 离场或切换照片（EXIT_DETAIL）时即时刷盘并彻底释放磁带录音/播放硬件
    DisposableEffect(record.id) {
        onDispose {
            flushDirtyJournalAsync(PaperJournalAutosaveTrigger.EXIT_DETAIL)
            flushDirtyStoryNow()
            audioController.stopAndReleaseAll(commitActiveRecording = true)
        }
    }

    // 异步非阻塞加载精简光学 EXIF（用于顶部角落极简微胶囊与微抽屉）
    var exifSnapshot by remember(record.id, record.photoPath) {
        mutableStateOf<PhotoExifSnapshot?>(null)
    }
    LaunchedEffect(record.id, record.photoPath) {
        exifSnapshot = PhotoStorage.readPhotoExifSnapshot(record.photoPath)
    }

    // 双指 Rewind 激活态与顶部角落极简 EXIF/稀有度微胶囊展开态
    var isRewindActive by remember(record.id) { mutableStateOf(false) }
    var isMetadataPillExpanded by remember(record.id) { mutableStateOf(false) }
    val resolvedRarity = remember(record.rating) {
        record.rating?.resolvedRarity() ?: PhotoRarity.COMMON
    }

    // 光学缩放状态（双指捏合 1.0×~3.5×、收起态双击 1.0×↔2.25×、钳位平移）
    val loupeScale = remember(record.id) { Animatable(ExhibitLoupeContract.MIN_SCALE) }
    val loupeOffsetX = remember(record.id) { Animatable(0f) }
    val loupeOffsetY = remember(record.id) { Animatable(0f) }
    var stageSizePx by remember(record.id) { mutableStateOf(IntSize.Zero) }
    val isLoupeZoomed = loupeScale.value > ExhibitLoupeContract.ZOOM_ACTIVE_THRESHOLD

    // 相邻展品左右滑切状态（工具托盘收起且未放大时生效）
    val safeTotalExhibitCount = totalExhibitCount.coerceAtLeast(1)
    val currentExhibitIndex = (exhibitNumber - 1).coerceIn(0, safeTotalExhibitCount - 1)
    val pagerOffsetPx = remember { Animatable(0f) }
    var pagerViewportWidthPx by remember { mutableFloatStateOf(1080f) }
    var isPagerEdgeDamped by remember { mutableStateOf(false) }
    var pagerSettleJob by remember { mutableStateOf<Job?>(null) }

    // 顶部微反馈胶囊（纯物理弹簧位移/缩放，零渐隐）
    val toastProgress = remember(record.id) { Animatable(0f) }
    var toastMessage by remember(record.id) { mutableStateOf("") }
    var toastJob by remember(record.id) { mutableStateOf<Job?>(null) }
    var isExportingToGallery by remember(record.id) { mutableStateOf(false) }
    var isPreparingShare by remember(record.id) { mutableStateOf(false) }

    fun showSpringToast(message: String) {
        toastMessage = message
        toastJob?.cancel()
        toastJob = scope.launch {
            toastProgress.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = 460f))
            delay(1300L)
            toastProgress.animateTo(0f, spring(dampingRatio = 0.88f, stiffness = 360f))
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

    fun switchMatTheme(nextTheme: ExhibitMatTheme) {
        if (currentMatTheme == nextTheme) return
        tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.76f)
        currentMatTheme = nextTheme
        onSaveRecord(
            record.copy(
                matTheme = nextTheme.key,
                frameStyle = nextTheme.frameStyle.name,
            ),
        )
        showSpringToast("画框已切换为${nextTheme.materialLabel}")
    }

    fun navigateToAdjacentExhibit(targetIndex: Int, entryDirectionSign: Float) {
        val navigate = onNavigateExhibit ?: return
        val clampedTarget = targetIndex.coerceIn(0, safeTotalExhibitCount - 1)
        if (clampedTarget == currentExhibitIndex) return
        journalUiState = journalUiState.closeInfoDrawer()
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

    fun handleSaveToGallery() {
        if (isExportingToGallery) return
        isExportingToGallery = true
        journalUiState = journalUiState.closeInfoDrawer().selectLayer(null)
        val currentDoc = PaperJournalDocument(
            photoId = record.id,
            strokes = committedStrokes,
            stickers = committedStickers,
            textNotes = committedTextNotes,
            updatedAtMillis = System.currentTimeMillis(),
        )
        scope.launch {
            val outcome = try {
                if (PaperJournalStickerAndExportContract.shouldBypassComposition(currentDoc)) {
                    PhotoStorage.exportPhotoToSystemGallery(
                        context = context,
                        sourcePath = record.photoPath,
                        recordId = record.id,
                        capturedAtMillis = record.timestampMillis,
                    )
                } else {
                    PaperJournalExporter.exportToSystemGallery(
                        context = context,
                        sourcePath = record.photoPath,
                        recordId = record.id,
                        capturedAtMillis = record.timestampMillis,
                        document = currentDoc,
                    )
                }
            } finally {
                isExportingToGallery = false
            }
            when (outcome) {
                is PhotoExportOutcome.SavedToGallery -> {
                    tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.80f)
                    showSpringToast(if (currentDoc.hasJournalContent) "高清手账已存进相册" else "已存进相册")
                }
                is PhotoExportOutcome.Failed -> {
                    tactile.haptic(HapticCue.TICK)
                    showSpringToast(outcome.userMessage)
                }
                is PhotoExportOutcome.ShareReady -> Unit
            }
        }
    }

    fun handleSharePhoto() {
        if (isPreparingShare) return
        isPreparingShare = true
        journalUiState = journalUiState.closeInfoDrawer().selectLayer(null)
        val currentDoc = PaperJournalDocument(
            photoId = record.id,
            strokes = committedStrokes,
            stickers = committedStickers,
            textNotes = committedTextNotes,
            updatedAtMillis = System.currentTimeMillis(),
        )
        scope.launch {
            val shareUri = try {
                if (PaperJournalStickerAndExportContract.shouldBypassComposition(currentDoc)) {
                    PhotoStorage.createShareablePhotoUri(
                        context = context,
                        sourcePath = record.photoPath,
                    )
                } else {
                    PaperJournalExporter.createShareableJournalUri(
                        context = context,
                        sourcePath = record.photoPath,
                        recordId = record.id,
                        capturedAtMillis = record.timestampMillis,
                        document = currentDoc,
                    )
                }
            } finally {
                isPreparingShare = false
            }
            if (shareUri == null) {
                tactile.haptic(HapticCue.TICK)
                showSpringToast(if (currentDoc.hasJournalContent) "手账合成暂时失败了" else "原图暂时找不到了")
                return@launch
            }
            tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.TICK, volume = 0.74f)
            val chooserIntent = PhotoStorage.createPhotoShareChooserIntent(
                shareUri = shareUri,
                chooserTitle = if (currentDoc.hasJournalContent) "分享手账作品" else "分享原图",
            )
            if (runCatching { context.startActivity(chooserIntent) }.isFailure) {
                showSpringToast("暂时打不开分享面板")
            }
        }
    }

    fun handleDeleteExhibit() {
        val deleteCallback = onDeleteRecord ?: return
        journalUiState = journalUiState.closeInfoDrawer()
        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.76f)
        deleteCallback(record)
    }

    fun flipTo(back: Boolean, expandLegacyJournalAfterFlip: Boolean = false) {
        if (isFlippedToBack == back && !expandLegacyJournalAfterFlip) return
        tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.CLICK, volume = 0.80f)
        if (back) {
            isMetadataPillExpanded = false
            journalUiState = journalUiState.setTrayExpanded(false).closeInfoDrawer().selectLayer(null)
            if (isLoupeZoomed) resetLoupe()
        } else {
            flushDirtyStoryNow()
            releaseCassetteHardwareSafely()
            if (expandLegacyJournalAfterFlip) {
                journalUiState = journalUiState.setTrayExpanded(true)
            }
        }
        isFlippedToBack = back
        val targetDeg = if (back) 180f else 0f
        scope.launch {
            if (motionPolicy.isReducedMotion) {
                flipRotationY.snapTo(targetDeg)
            } else {
                flipRotationY.animateTo(
                    targetValue = targetDeg,
                    animationSpec = spring(
                        dampingRatio = PostcardFlipAndCassetteContract.FLIP_SPRING_DAMPING,
                        stiffness = PostcardFlipAndCassetteContract.FLIP_SPRING_STIFFNESS,
                    ),
                )
            }
        }
    }

    BackHandler(
        enabled = isFlippedToBack ||
            journalUiState.editingTextNoteId != null ||
            isMetadataPillExpanded ||
            journalUiState.isInfoDrawerOpen ||
            journalUiState.selectedLayerId != null ||
            journalUiState.isTrayExpanded ||
            isLoupeZoomed,
    ) {
        when {
            isFlippedToBack -> flipTo(back = false)
            journalUiState.editingTextNoteId != null -> {
                tactile.haptic(HapticCue.TICK)
                journalUiState = journalUiState.setEditingTextNote(null)
            }
            isMetadataPillExpanded -> {
                tactile.haptic(HapticCue.TICK)
                isMetadataPillExpanded = false
            }
            journalUiState.isInfoDrawerOpen -> {
                tactile.haptic(HapticCue.TICK)
                journalUiState = journalUiState.closeInfoDrawer()
            }
            journalUiState.selectedLayerId != null -> {
                tactile.haptic(HapticCue.TICK)
                journalUiState = journalUiState.selectLayer(null)
            }
            journalUiState.isTrayExpanded -> {
                tactile.haptic(HapticCue.TICK)
                journalUiState = journalUiState.setTrayExpanded(false)
            }
            isLoupeZoomed -> {
                tactile.haptic(HapticCue.TICK)
                resetLoupe()
            }
        }
    }

    val isThermalGuard = !craftRenderBudget.enableGyroParallax
    val detailWallMaterialSpec = remember(isThermalGuard) {
        MuseumWallLightingContract.computeMicroCementWallMaterialSpec(
            isThermalGuard = isThermalGuard,
        )
    }
    val photoDimensions = rememberPhotoNaturalDimensions(record.photoPath)
    val fallbackAspect = remember(record.stampText, record.sourceMediaUri) {
        MuseumFrameAspectContract.inferDefaultAspectRatio(
            stampText = record.stampText,
            sourceMediaUri = record.sourceMediaUri,
        )
    }
    val safePhotoAspect = remember(photoDimensions, fallbackAspect) {
        MuseumFrameAspectContract.resolveSafeAspectRatio(
            widthPx = photoDimensions?.widthPx ?: 0,
            heightPx = photoDimensions?.heightPx ?: 0,
            fallbackAspect = fallbackAspect,
        )
    }

    val pagerMotion = ExhibitPagerGestureContract.computeTransitionMotion(
        offsetPx = pagerOffsetPx.value,
        viewportWidthPx = pagerViewportWidthPx,
        isEdgeDamped = isPagerEdgeDamped,
    )

    val decodePx = LifeCameraApplication.activeCacheBudget.maxDisplayDecodePx
    val imageRequest = remember(record.photoPath, decodePx) {
        ImageRequest.Builder(context)
            .data(File(record.photoPath))
            .size(decodePx)
            .precision(Precision.INEXACT)
            .crossfade(false)
            .build()
    }

    val sharedPhotoModifier = with(sharedTransitionScope) {
        Modifier.sharedElement(
            state = rememberSharedContentState(
                key = SharedElementTransitionContract.frameSharedKey(record.id),
            ),
            animatedVisibilityScope = animatedVisibilityScope,
            boundsTransform = { _, _ ->
                SharedElementTransitionContract.boundsSpring(isEntering = true)
            },
        )
    }

    val latestTrayExpanded by rememberUpdatedState(journalUiState.isTrayExpanded)
    val latestInfoOpen by rememberUpdatedState(journalUiState.isInfoDrawerOpen)
    val latestMetadataPillOpen by rememberUpdatedState(isMetadataPillExpanded)
    val latestSelectedLayerId by rememberUpdatedState(journalUiState.selectedLayerId)
    val latestIsRewindActive by rememberUpdatedState(isRewindActive)

    val isMetadataPillVisible = PaperCornerMetadataPillSpec.shouldShowPill(
        isTrayExpanded = journalUiState.isTrayExpanded,
        isCanvasZoomed = isLoupeZoomed,
        isRewindActive = isRewindActive,
        isEditingTextNote = journalUiState.editingTextNoteId != null,
    )
    LaunchedEffect(isMetadataPillVisible) {
        if (!isMetadataPillVisible && isMetadataPillExpanded) {
            isMetadataPillExpanded = false
        }
    }
    val metadataPillModel = remember(resolvedRarity, defaultStampDate, exifSnapshot, isMetadataPillExpanded) {
        PaperCornerMetadataPillSpec.buildModel(
            rarity = resolvedRarity,
            captureDateLabel = defaultStampDate,
            exifSnapshot = exifSnapshot,
            isExpanded = isMetadataPillExpanded,
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(PaperCanvasBackdrop)
            .museumMicroCementWallBackground(
                swipeOffset = (pagerMotion.dampedOffsetPx / pagerViewportWidthPx.coerceAtLeast(1f)).coerceIn(-1f, 1f),
                dimAmount = 0.06f,
                spotlightIntensity = 0.14f,
                isThermalGuard = isThermalGuard,
                materialSpec = detailWallMaterialSpec,
                gyroTiltXProvider = tiltXProvider,
                gyroTiltYProvider = tiltYProvider,
            )
            .onSizeChanged { size ->
                stageSizePx = size
                if (size.width > 0) {
                    pagerViewportWidthPx = size.width.toFloat()
                }
            }
            .semantics {
                if (safeTotalExhibitCount >= 2 && onNavigateExhibit != null) {
                    val actions = mutableListOf<CustomAccessibilityAction>()
                    if (currentExhibitIndex > 0) {
                        actions.add(
                            CustomAccessibilityAction(
                                label = AccessibilitySemanticsContract.ACTION_PREVIOUS_EXHIBIT,
                            ) {
                                navigateToAdjacentExhibit(currentExhibitIndex - 1, entryDirectionSign = -1f)
                                true
                            },
                        )
                    }
                    if (currentExhibitIndex < safeTotalExhibitCount - 1) {
                        actions.add(
                            CustomAccessibilityAction(
                                label = AccessibilitySemanticsContract.ACTION_NEXT_EXHIBIT,
                            ) {
                                navigateToAdjacentExhibit(currentExhibitIndex + 1, entryDirectionSign = 1f)
                                true
                            },
                        )
                    }
                    if (actions.isNotEmpty()) {
                        customActions = actions
                    }
                }
            },
    ) {
        val viewportWidthDp = maxWidth.value.coerceAtLeast(1f)
        val viewportHeightDp = maxHeight.value.coerceAtLeast(1f)
        val journalLayout = PaperJournalLayoutSafeAreaSpec.computeJournalSafeAreaLayout(
            viewportWidthDp = viewportWidthDp,
            viewportHeightDp = viewportHeightDp,
            safeArea = safeArea,
        )
        val viewportAspect = viewportWidthDp / viewportHeightDp
        val fittedWidthDp: Float
        val fittedHeightDp: Float
        if (safePhotoAspect > viewportAspect) {
            fittedWidthDp = viewportWidthDp
            fittedHeightDp = (viewportWidthDp / safePhotoAspect).coerceAtLeast(1f)
        } else {
            fittedHeightDp = viewportHeightDp
            fittedWidthDp = (viewportHeightDp * safePhotoAspect).coerceAtLeast(1f)
        }

        // 1. 3D 物理翻卡主舞台（0° 正面「像」纯净全屏照片 ↔ 180° 背面「诉」棉纸明信片 + 拟物磁带机）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    cameraDistance = PostcardFlipAndCassetteContract.CAMERA_DISTANCE_FACTOR * this.density
                    rotationY = flipRenderState.rotationYDeg
                    scaleX = flipRenderState.liftScale
                    scaleY = flipRenderState.liftScale
                },
            contentAlignment = Alignment.Center,
        ) {
            if (!flipRenderState.isBackVisible) {
                val pullDownProgress = (pullDownDismissPx.value / with(density) { 260.dp.toPx() }).coerceIn(0f, 1f)
                val pullDownScale = (1f - 0.12f * pullDownProgress).coerceIn(0.86f, 1f)

                // 正面「像」：100% 纯净全屏照片 + 双指捏合缩放 + 双击缩放 + 左右滑切 + 下拉弹性返回首页
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        // 双指缩放与平移手势（托盘展开/收起态均支持双指捏合缩放）
                        .pointerInput(record.id) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                var didTransform = false
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val pressedCount = event.changes.count { it.pressed }
                                    if (pressedCount == 0) {
                                        if (didTransform) {
                                            val snap = ExhibitLoupeContract.computeReleaseSnapTarget(
                                                scale = loupeScale.value,
                                                offsetX = loupeOffsetX.value,
                                                offsetY = loupeOffsetY.value,
                                                contentWidth = stageSizePx.width.toFloat(),
                                                contentHeight = stageSizePx.height.toFloat(),
                                            )
                                            animateLoupeTo(snap)
                                        }
                                        break
                                    }
                                    val anyConsumed = event.changes.any { it.isConsumed }
                                    val allowPanOrZoom = !anyConsumed &&
                                        !latestIsRewindActive &&
                                        latestSelectedLayerId == null &&
                                        (
                                            pressedCount >= 2 ||
                                                (!latestTrayExpanded && loupeScale.value > ExhibitLoupeContract.ZOOM_ACTIVE_THRESHOLD)
                                            )
                                    if (allowPanOrZoom) {
                                        val zoomChange = event.calculateZoom()
                                        val panChange = event.calculatePan()
                                        val centroid = event.calculateCentroid(useCurrent = false)
                                        if (abs(zoomChange - 1f) > 0.002f || panChange != Offset.Zero) {
                                            didTransform = true
                                            val updated = ExhibitLoupeContract.computePinchUpdate(
                                                currentScale = loupeScale.value,
                                                currentOffsetX = loupeOffsetX.value,
                                                currentOffsetY = loupeOffsetY.value,
                                                zoomChange = zoomChange,
                                                panX = panChange.x,
                                                panY = panChange.y,
                                                centroidX = centroid.x,
                                                centroidY = centroid.y,
                                                contentWidth = stageSizePx.width.toFloat(),
                                                contentHeight = stageSizePx.height.toFloat(),
                                            )
                                            scope.launch {
                                                loupeScale.snapTo(updated.scale)
                                                loupeOffsetX.snapTo(updated.offsetX)
                                                loupeOffsetY.snapTo(updated.offsetY)
                                            }
                                            event.changes.forEach { it.consume() }
                                        }
                                    }
                                }
                            }
                        }
                        // 双击缩放（1.0× ↔ 2.25×）；单指轻触仅关闭可能展开的浮层，绝不打扰纯净照片
                        .pointerInput(record.id, journalUiState.isTrayExpanded) {
                            if (journalUiState.isTrayExpanded) return@pointerInput
                            detectTapGestures(
                                onTap = {
                                    if (latestMetadataPillOpen) {
                                        isMetadataPillExpanded = false
                                    } else if (latestInfoOpen) {
                                        journalUiState = journalUiState.closeInfoDrawer()
                                    }
                                },
                                onDoubleTap = { tapOffset ->
                                    tactile.haptic(HapticCue.TICK)
                                    val target = ExhibitLoupeContract.computeDoubleTapTarget(
                                        tapX = tapOffset.x,
                                        tapY = tapOffset.y,
                                        contentWidth = stageSizePx.width.toFloat(),
                                        contentHeight = stageSizePx.height.toFloat(),
                                        currentScale = loupeScale.value,
                                    )
                                    animateLoupeTo(target)
                                },
                            )
                        }
                        // 工具托盘收起且未放大时：支持左右滑切相邻展品 + 向下拖拽弹性返回首页
                        .pointerInput(
                            record.id,
                            journalUiState.isTrayExpanded,
                            currentExhibitIndex,
                            safeTotalExhibitCount,
                            onNavigateExhibit,
                        ) {
                            if (journalUiState.isTrayExpanded) return@pointerInput
                            val touchSlop = viewConfiguration.touchSlop
                            val dismissThresholdPx = PostcardFlipAndCassetteContract.PULL_DOWN_DISMISS_THRESHOLD_DP.dp.toPx()
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                if (latestIsRewindActive ||
                                    loupeScale.value > ExhibitLoupeContract.ZOOM_ACTIVE_THRESHOLD ||
                                    latestInfoOpen ||
                                    latestMetadataPillOpen
                                ) {
                                    return@awaitEachGesture
                                }

                                var accumX = 0f
                                var accumY = 0f
                                var rawDragX = 0f
                                var rawDragY = 0f
                                var lockedAxis = 0 // 0=none, 1=horizontal, 2=vertical-down
                                val velocityTracker = VelocityTracker()
                                velocityTracker.addPosition(down.uptimeMillis, down.position)

                                while (true) {
                                    val event = awaitPointerEvent()
                                    val pressedChanges = event.changes.filter { it.pressed }
                                    if (pressedChanges.size >= 2) {
                                        if (lockedAxis == 2) {
                                            scope.launch {
                                                pullDownDismissPx.animateTo(
                                                    0f,
                                                    spring(dampingRatio = 0.82f, stiffness = 420f),
                                                )
                                            }
                                        }
                                        break
                                    }
                                    if (pressedChanges.isEmpty()) {
                                        if (lockedAxis == 1 && onNavigateExhibit != null) {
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
                                                    val nextIdx = ExhibitPagerGestureContract.resolveNextIndex(
                                                        currentIndex = currentExhibitIndex,
                                                        totalCount = safeTotalExhibitCount,
                                                        action = action,
                                                    )
                                                    navigateToAdjacentExhibit(nextIdx, entryDirectionSign = -1f)
                                                }
                                                ExhibitPagerAction.NEXT -> {
                                                    val nextIdx = ExhibitPagerGestureContract.resolveNextIndex(
                                                        currentIndex = currentExhibitIndex,
                                                        totalCount = safeTotalExhibitCount,
                                                        action = action,
                                                    )
                                                    navigateToAdjacentExhibit(nextIdx, entryDirectionSign = 1f)
                                                }
                                                ExhibitPagerAction.STAY -> {
                                                    if (isPagerEdgeDamped) tactile.haptic(HapticCue.TICK)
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
                                        } else if (lockedAxis == 2) {
                                            val velocityY = velocityTracker.calculateVelocity().y
                                            if (pullDownDismissPx.value >= dismissThresholdPx ||
                                                velocityY >= PostcardFlipAndCassetteContract.PULL_DOWN_DISMISS_VELOCITY_PX_PER_SEC
                                            ) {
                                                tactile.haptic(HapticCue.TICK)
                                                onBack()
                                            } else {
                                                scope.launch {
                                                    pullDownDismissPx.animateTo(
                                                        targetValue = 0f,
                                                        animationSpec = spring(dampingRatio = 0.80f, stiffness = 420f),
                                                    )
                                                }
                                            }
                                        }
                                        break
                                    }
                                    val change = pressedChanges.first()
                                    val delta = change.position - change.previousPosition
                                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                                    if (lockedAxis == 0) {
                                        accumX += delta.x
                                        accumY += delta.y
                                        val allowHorizontalSwipe = onNavigateExhibit != null &&
                                            ExhibitPagerGestureContract.canStartHorizontalSwipe(
                                                loupeScale = loupeScale.value,
                                                isEditingNote = latestTrayExpanded,
                                                isFramePickerOpen = latestInfoOpen || latestMetadataPillOpen,
                                                exhibitCount = safeTotalExhibitCount,
                                            )
                                        if (allowHorizontalSwipe &&
                                            abs(accumX) > touchSlop &&
                                            abs(accumX) > abs(accumY) * 1.25f
                                        ) {
                                            lockedAxis = 1
                                        } else if (accumY > touchSlop && accumY > abs(accumX) * 1.25f) {
                                            lockedAxis = 2
                                        } else if (abs(accumY) > touchSlop && accumY < 0f) {
                                            break
                                        }
                                    }
                                    if (lockedAxis == 1) {
                                        rawDragX += delta.x
                                        val isEdge = (currentExhibitIndex == 0 && rawDragX > 0f) ||
                                            (currentExhibitIndex == safeTotalExhibitCount - 1 && rawDragX < 0f)
                                        isPagerEdgeDamped = isEdge
                                        val damped = if (isEdge) {
                                            ExhibitPagerGestureContract.computeRubberBandOffset(
                                                rawDragPx = rawDragX,
                                                currentIndex = currentExhibitIndex,
                                                totalCount = safeTotalExhibitCount,
                                                viewportWidthPx = pagerViewportWidthPx,
                                            )
                                        } else {
                                            rawDragX
                                        }
                                        scope.launch { pagerOffsetPx.snapTo(damped) }
                                        change.consume()
                                    } else if (lockedAxis == 2) {
                                        rawDragY = (rawDragY + delta.y).coerceAtLeast(0f)
                                        val rubberY = rawDragY * 0.72f
                                        scope.launch { pullDownDismissPx.snapTo(rubberY) }
                                        change.consume()
                                    }
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    // 照片与手账画布严格同框等比缩放，保证归一化矢量坐标 100% 精准贴合照片，呈现实体厚相纸/画框悬浮观感
                    val frontFrameStyle = currentMatTheme.frameStyle
                    val cardPadSideDp = if (isLoupeZoomed) 0f else 10f
                    val cardPadTopDp = if (isLoupeZoomed) 0f else 10f
                    val cardPadBottomDp = when {
                        isLoupeZoomed -> 0f
                        frontFrameStyle == MuseumFrameStyle.WALNUT -> 28f
                        else -> 14f
                    }
                    val stagePhotoWidthDp: Float
                    val stagePhotoHeightDp: Float
                    if (isLoupeZoomed) {
                        stagePhotoWidthDp = fittedWidthDp
                        stagePhotoHeightDp = fittedHeightDp
                    } else {
                        val availInnerW = (viewportWidthDp - safeArea.startDp - safeArea.endDp - 32f - cardPadSideDp * 2f)
                            .coerceAtLeast(120f)
                        val availInnerH = (viewportHeightDp - safeArea.topDp - safeArea.bottomDp - 52f - cardPadTopDp - cardPadBottomDp)
                            .coerceAtLeast(120f)
                        val availAspect = availInnerW / availInnerH
                        if (safePhotoAspect > availAspect) {
                            stagePhotoWidthDp = availInnerW
                            stagePhotoHeightDp = (availInnerW / safePhotoAspect).coerceAtLeast(1f)
                        } else {
                            stagePhotoHeightDp = availInnerH
                            stagePhotoWidthDp = (availInnerH * safePhotoAspect).coerceAtLeast(1f)
                        }
                    }
                    val outerCardWidthDp = stagePhotoWidthDp + cardPadSideDp * 2f
                    val outerCardHeightDp = stagePhotoHeightDp + cardPadTopDp + cardPadBottomDp
                    val frontCardShape = RoundedCornerShape(if (isLoupeZoomed) 0.dp else 20.dp)
                    val innerPhotoShape = RoundedCornerShape(if (isLoupeZoomed) 0.dp else 13.dp)
                    val cardSideWallColor = when (frontFrameStyle) {
                        MuseumFrameStyle.WALNUT -> Color(0xFFD5CBB7)
                        MuseumFrameStyle.MATTE_EBONY -> Color(0xFF98A9BE)
                        MuseumFrameStyle.BRUSHED_BRONZE -> Color(0xFFD9C7B1)
                    }
                    val cardSurfaceColors = when (frontFrameStyle) {
                        MuseumFrameStyle.WALNUT -> listOf(Color(0xFFFCF9F2), Color(0xFFF7F1E5), Color(0xFFF1E9DA))
                        MuseumFrameStyle.MATTE_EBONY -> listOf(Color(0xFFF4F8FC), Color(0xFFEAF1F8), Color(0xFFE1EAF4))
                        MuseumFrameStyle.BRUSHED_BRONZE -> listOf(Color(0xFFFDF9F1), Color(0xFFF6EDE0), Color(0xFFEDE1CE))
                    }
                    val cardBottomRightRim = when (frontFrameStyle) {
                        MuseumFrameStyle.WALNUT -> Color(0xFFB7A994).copy(alpha = 0.78f)
                        MuseumFrameStyle.MATTE_EBONY -> Color(0xFF7B8FA8).copy(alpha = 0.64f)
                        MuseumFrameStyle.BRUSHED_BRONZE -> Color(0xFFC2AA90).copy(alpha = 0.72f)
                    }
                    val detailWallShadowShader = remember { MuseumFrameWallShadowShader.createRuntimeShaderOrNull() }
                    val detailWallShadowBrush = remember(detailWallShadowShader) {
                        detailWallShadowShader?.let(::ShaderBrush)
                    }
                    val detailAmbientShadowStops = remember { ArtworkFrameShadowSpec.buildAmbientColorStops() }
                    val detailLastShadowUniformKey = remember { FloatArray(5) { Float.NaN } }
                    val enableDetailDynamicShadow =
                        craftRenderBudget.tier != CraftRenderTier.THERMAL_GUARD && !motionPolicy.isReducedMotion

                    Box(
                        modifier = Modifier
                            .size(width = outerCardWidthDp.dp, height = outerCardHeightDp.dp)
                            .then(sharedPhotoModifier)
                            .graphicsLayer {
                                transformOrigin = TransformOrigin.Center
                                scaleX = loupeScale.value * pagerMotion.scale * pullDownScale
                                scaleY = loupeScale.value * pagerMotion.scale * pullDownScale
                                translationX = loupeOffsetX.value + pagerMotion.dampedOffsetPx
                                translationY = loupeOffsetY.value + pullDownDismissPx.value
                            }
                            .then(
                                if (isLoupeZoomed) {
                                    Modifier
                                } else {
                                    Modifier
                                        .drawWithCache {
                                            val w = size.width
                                            val h = size.height
                                            val corner = CornerRadius(20.dp.toPx(), 20.dp.toPx())
                                            val ambientRx = (w * 0.68f).coerceAtLeast(1f)
                                            val ambientRy = (h * 0.66f).coerceAtLeast(1f)
                                            val ambientScaleY = ambientRy / ambientRx
                                            val cachedAmbientBrush = Brush.radialGradient(
                                                colorStops = detailAmbientShadowStops,
                                                center = Offset.Zero,
                                                radius = ambientRx,
                                            )
                                            val warmTaupeShadow = Color(0xFF5A4E41)
                                            val contactAoColor = Color(0xFF3A3026)

                                            onDrawBehind {
                                                val currentTiltX = if (enableDetailDynamicShadow) tiltXProvider() else 0f
                                                val currentTiltY = if (enableDetailDynamicShadow) tiltYProvider() else 0f

                                                if (detailWallShadowShader != null && detailWallShadowBrush != null) {
                                                    // 与首页单卡同源的多层次摄影棚软影 AGSL 路径（紧实 Contact AO + 定向本影 + 广域柔光半影）
                                                    val physShadow = MuseumFramePhysicalShadowContract.computePhysicalWallShadowSpec(
                                                        gyroTiltX = currentTiltX,
                                                        gyroTiltY = currentTiltY,
                                                        deckTiltDegrees = 0f,
                                                        deckSlotOffset = 0f,
                                                        enableDynamicLight = enableDetailDynamicShadow,
                                                    )
                                                    val padH = physShadow.canvasPadHorizontalDp.dp.toPx()
                                                    val padTop = physShadow.canvasPadTopDp.dp.toPx()
                                                    val padBottom = physShadow.canvasPadBottomDp.dp.toPx()
                                                    val shadowCanvasW = (w + padH * 2f).coerceAtLeast(1f)
                                                    val shadowCanvasH = (h + padTop + padBottom).coerceAtLeast(1f)
                                                    val thermalFlag = if (physShadow.isThermalGuard) 1f else 0f

                                                    val uniformsChanged =
                                                        detailLastShadowUniformKey[0] != shadowCanvasW ||
                                                            detailLastShadowUniformKey[1] != shadowCanvasH ||
                                                            detailLastShadowUniformKey[2] != currentTiltX ||
                                                            detailLastShadowUniformKey[3] != currentTiltY ||
                                                            detailLastShadowUniformKey[4] != thermalFlag
                                                    if (uniformsChanged) {
                                                        detailLastShadowUniformKey[0] = shadowCanvasW
                                                        detailLastShadowUniformKey[1] = shadowCanvasH
                                                        detailLastShadowUniformKey[2] = currentTiltX
                                                        detailLastShadowUniformKey[3] = currentTiltY
                                                        detailLastShadowUniformKey[4] = thermalFlag
                                                        detailWallShadowShader.setFloatUniform("uCanvasSize", shadowCanvasW, shadowCanvasH)
                                                        detailWallShadowShader.setFloatUniform("uFrameOrigin", padH, padTop)
                                                        detailWallShadowShader.setFloatUniform("uFrameSize", w.coerceAtLeast(2f), h.coerceAtLeast(2f))
                                                        detailWallShadowShader.setFloatUniform(
                                                            "uContactAoParams",
                                                            physShadow.contactAoOffsetXDp.dp.toPx(),
                                                            physShadow.contactAoOffsetYDp.dp.toPx(),
                                                            physShadow.contactAoSpreadDp.dp.toPx(),
                                                            physShadow.contactAoAlpha,
                                                        )
                                                        detailWallShadowShader.setFloatUniform(
                                                            "uUmbraParams",
                                                            physShadow.umbraOffsetXDp.dp.toPx(),
                                                            physShadow.umbraOffsetYDp.dp.toPx(),
                                                            physShadow.umbraBlurDp.dp.toPx(),
                                                            physShadow.umbraAlpha,
                                                        )
                                                        detailWallShadowShader.setFloatUniform(
                                                            "uPenumbraParams",
                                                            physShadow.penumbraOffsetXDp.dp.toPx(),
                                                            physShadow.penumbraOffsetYDp.dp.toPx(),
                                                            physShadow.penumbraBlurDp.dp.toPx(),
                                                            physShadow.penumbraAlpha,
                                                        )
                                                        detailWallShadowShader.setFloatUniform(
                                                            "uShadowMeta",
                                                            physShadow.contactTopEdgeRatio,
                                                            physShadow.trapezoidPerspectiveSpread,
                                                            physShadow.wallRoughnessModulation,
                                                            thermalFlag,
                                                        )
                                                        detailWallShadowShader.setFloatUniform(
                                                            "uCoolShadowColor",
                                                            physShadow.coolShadowRed,
                                                            physShadow.coolShadowGreen,
                                                            physShadow.coolShadowBlue,
                                                        )
                                                    }
                                                    translate(left = -padH, top = -padTop) {
                                                        drawRect(
                                                            brush = detailWallShadowBrush,
                                                            size = Size(shadowCanvasW, shadowCanvasH),
                                                        )
                                                    }
                                                } else {
                                                    // API 33 以下安全回退：多层次衰减摄影棚漫射柔影 + 近端紧实 Contact AO（绝无硬边单一灰块）
                                                    val ambientShiftX = 4.dp.toPx()
                                                    val ambientShiftY = 12.dp.toPx()
                                                    withTransform({
                                                        translate(left = w * 0.5f + ambientShiftX, top = h * 0.55f + ambientShiftY)
                                                        scale(scaleX = 1.06f, scaleY = ambientScaleY * 1.08f, pivot = Offset.Zero)
                                                    }) {
                                                        drawCircle(
                                                            brush = cachedAmbientBrush,
                                                            radius = ambientRx,
                                                            center = Offset.Zero,
                                                        )
                                                    }
                                                    val softLayers = 8
                                                    for (layer in softLayers downTo 1) {
                                                        val t = layer / softLayers.toFloat()
                                                        val falloff = (1f - t) * (1f - t)
                                                        val layerAlpha = (0.006f + falloff * 0.032f).coerceIn(0f, 0.045f)
                                                        val spreadX = t * 18.dp.toPx()
                                                        val spreadY = t * 24.dp.toPx()
                                                        val layerCorner = 20.dp.toPx() + t * 10.dp.toPx()
                                                        drawRoundRect(
                                                            color = warmTaupeShadow.copy(alpha = layerAlpha),
                                                            topLeft = Offset(
                                                                x = 4.dp.toPx() * t - spreadX * 0.42f,
                                                                y = 14.dp.toPx() * t + 2.dp.toPx() - spreadY * 0.14f,
                                                            ),
                                                            size = Size(w + spreadX * 0.84f, h + spreadY * 0.58f),
                                                            cornerRadius = CornerRadius(layerCorner, layerCorner),
                                                        )
                                                    }
                                                    drawRoundRect(
                                                        color = contactAoColor.copy(alpha = 0.09f),
                                                        topLeft = Offset(1.dp.toPx(), 3.dp.toPx()),
                                                        size = Size(w + 1.5.dp.toPx(), h + 2.dp.toPx()),
                                                        cornerRadius = CornerRadius(21.dp.toPx(), 21.dp.toPx()),
                                                    )
                                                }

                                                // 实体 4dp 3D 纸边/框体挤出厚度
                                                val ext = 4.dp.toPx()
                                                drawRoundRect(
                                                    color = cardSideWallColor,
                                                    topLeft = Offset(ext, ext),
                                                    size = Size(w - ext * 0.35f, h - ext * 0.35f),
                                                    cornerRadius = corner,
                                                )
                                            }
                                        }
                                        .clip(frontCardShape)
                                        .background(Brush.linearGradient(colors = cardSurfaceColors))
                                        .drawBehind {
                                            val w = size.width
                                            val h = size.height
                                            val corner = CornerRadius(20.dp.toPx(), 20.dp.toPx())
                                            // 左上纯白 #FFFFFF 受光切纸亮棱 + 右下实体微暗收口
                                            drawRoundRect(
                                                brush = Brush.linearGradient(
                                                    colors = listOf(
                                                        Color.White.copy(alpha = 0.96f),
                                                        Color.Transparent,
                                                        cardBottomRightRim,
                                                    ),
                                                    start = Offset.Zero,
                                                    end = Offset(w, h),
                                                ),
                                                cornerRadius = corner,
                                                style = Stroke(width = 1.25.dp.toPx()),
                                            )
                                        }
                                        .padding(
                                            start = cardPadSideDp.dp,
                                            end = cardPadSideDp.dp,
                                            top = cardPadTopDp.dp,
                                            bottom = cardPadBottomDp.dp,
                                        )
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        // 内嵌照片凹槽（精确锁定 safePhotoAspect，保证手账画布归一化坐标零偏移）
                        Box(
                            modifier = Modifier
                                .size(width = stagePhotoWidthDp.dp, height = stagePhotoHeightDp.dp)
                                .then(
                                    if (isLoupeZoomed) {
                                        Modifier
                                    } else {
                                        Modifier.drawBehind {
                                            val pad = 1.1.dp.toPx()
                                            val cr = 14.dp.toPx()
                                            drawRoundRect(
                                                brush = Brush.linearGradient(
                                                    colors = listOf(
                                                        Color(0xFF968773).copy(alpha = 0.54f),
                                                        Color(0xFFD5C8B5).copy(alpha = 0.22f),
                                                        Color.White.copy(alpha = 0.88f),
                                                    ),
                                                    start = Offset(-pad, -pad),
                                                    end = Offset(size.width + pad, size.height + pad),
                                                ),
                                                topLeft = Offset(-pad, -pad),
                                                size = Size(size.width + pad * 2f, size.height + pad * 2f),
                                                cornerRadius = CornerRadius(cr, cr),
                                                style = Stroke(width = 1.25.dp.toPx()),
                                            )
                                        }
                                    },
                                )
                                .clip(innerPhotoShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            AsyncImage(
                                model = imageRequest,
                                contentDescription = record.title.ifBlank { "全屏展品照片" },
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize(),
                            )

                            PaperJournalCanvasOverlay(
                                strokes = committedStrokes,
                                activeTool = journalUiState.activeTool,
                                activeInkColorArgb = journalUiState.activeInk.argb,
                                isDrawingEnabled = journalUiState.isTrayExpanded &&
                                    !journalUiState.isInfoDrawerOpen &&
                                    !isMetadataPillExpanded &&
                                    journalUiState.editingTextNoteId == null,
                                onStrokeCommitted = { newStroke ->
                                    committedStrokes = undoStack.pushStroke(newStroke)
                                    dirtyRevision++
                                },
                                stickers = committedStickers,
                                textNotes = committedTextNotes,
                                defaultDateLabel = defaultStampDate,
                                selectedLayerId = journalUiState.selectedLayerId,
                                onSelectLayer = { layerId ->
                                    journalUiState = journalUiState.selectLayer(layerId)
                                },
                                onStickerTransformCommitted = { updatedSticker ->
                                    applyCanvasSnapshot(undoStack.updateSticker(updatedSticker))
                                },
                                onTextNoteTransformCommitted = { updatedNote ->
                                    applyCanvasSnapshot(undoStack.updateTextNote(updatedNote))
                                },
                                onRequestEditTextNote = { note ->
                                    tactile.haptic(HapticCue.TICK)
                                    journalUiState = journalUiState.setEditingTextNote(note.id)
                                },
                                onDeleteSelectedLayer = { layerId ->
                                    tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.TICK, volume = 0.65f)
                                    val nextSnapshot = if (committedStickers.any { it.id == layerId }) {
                                        undoStack.removeSticker(layerId)
                                    } else {
                                        undoStack.removeTextNote(layerId)
                                    }
                                    applyCanvasSnapshot(nextSnapshot)
                                    journalUiState = journalUiState.selectLayer(null)
                                },
                                canvasScale = loupeScale.value,
                                canUndo = undoStack.canUndo,
                                canRedo = undoStack.canRedo,
                                undoDepth = undoStack.undoDepth,
                                redoDepth = undoStack.redoDepth,
                                onRewindUndo = {
                                    if (undoStack.canUndo) {
                                        applyCanvasSnapshot(undoStack.undoSnapshot())
                                        journalUiState = journalUiState.selectLayer(null)
                                        tactile.playPaperJournalCue(PaperTactileCue.REWIND_STEP, craftRenderBudget.tier)
                                    }
                                },
                                onRewindRedo = {
                                    if (undoStack.canRedo) {
                                        applyCanvasSnapshot(undoStack.redoSnapshot())
                                        journalUiState = journalUiState.selectLayer(null)
                                        tactile.playPaperJournalCue(PaperTactileCue.REWIND_STEP, craftRenderBudget.tier)
                                    }
                                },
                                onRewindActiveChanged = { active ->
                                    isRewindActive = active
                                },
                                strokeWeightPreset = journalUiState.strokeWeightPreset,
                                renderTier = craftRenderBudget.tier,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }

                    // 正面右下角极克制「折角翻面」提示（仅在未展开旧版手账工具栏且未缩放时呈现）
                    if (!journalUiState.isTrayExpanded && !isLoupeZoomed) {
                        FrontPhotoPageCurlHint(
                            hasStoryOrVoice = storyDraft.isNotBlank() || hasVoiceMemo,
                            onFlipToBack = { flipTo(back = true) },
                            precisionEtchedIcon = true,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(
                                    end = (safeArea.endDp + 14f).dp,
                                    bottom = (safeArea.bottomDp + 14f).dp,
                                ),
                        )
                    }
                }
            } else {
                // 背面「诉」：反向旋转 180° 校正镜像，呈现暖奶油实体明信片 + 韩系精致拟物微型磁带机
                PostcardBackSurface(
                    record = record,
                    storyDraft = storyDraft,
                    isStorySaving = isStorySaving,
                    onStoryChanged = { next ->
                        storyDraft = PostcardFlipAndCassetteContract.sanitizeStoryText(next)
                    },
                    cassettePhase = cassettePhase,
                    reelAngleDeg = reelAngleDeg,
                    vuBars = vuBars,
                    elapsedMs = cassetteElapsedMs,
                    totalDurationMs = voiceDurationMs,
                    hasVoiceMemo = hasVoiceMemo,
                    onToggleRecord = { handleToggleRecord() },
                    onTogglePlayPause = { handleTogglePlayPause() },
                    onReRecordOrDeleteVoice = { handleReRecordOrDeleteVoice() },
                    exifSnapshot = exifSnapshot,
                    resolvedRarity = resolvedRarity,
                    currentMatTheme = currentMatTheme,
                    hasJournalContent = hasAnyJournalContent,
                    hasDeleteAction = onDeleteRecord != null,
                    isExportingToGallery = isExportingToGallery,
                    isPreparingShare = isPreparingShare,
                    safeArea = safeArea,
                    renderTier = craftRenderBudget.tier,
                    onFlipToFront = { flipTo(back = false) },
                    onOpenLegacyJournal = { flipTo(back = false, expandLegacyJournalAfterFlip = true) },
                    onSelectMatTheme = { theme -> switchMatTheme(theme) },
                    onSaveToGallery = { handleSaveToGallery() },
                    onSharePhoto = { handleSharePhoto() },
                    onDeleteExhibit = { handleDeleteExhibit() },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            rotationY = 180f
                        },
                )
            }
        }

        // 1.5 外侧透明点击收起层：当微胶囊浮层或右上角菜单展开时，轻点外侧任意位置立即收起
        if (!flipRenderState.isBackVisible && (isMetadataPillExpanded || journalUiState.isInfoDrawerOpen)) {
            val outsideInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = outsideInteraction,
                        indication = null,
                        onClick = {
                            isMetadataPillExpanded = false
                            journalUiState = journalUiState.closeInfoDrawer()
                        },
                    ),
            )
        }

        // 2. 顶部角落微图标（仅在旧版手账编辑模式展开时显示，确保默认正面 100% 纯净无冗余按钮）
        if (!flipRenderState.isBackVisible && journalUiState.isTrayExpanded) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(
                        start = journalLayout.topChromeStartPaddingDp.dp,
                        end = journalLayout.topChromeEndPaddingDp.dp,
                        top = journalLayout.topChromeTopPaddingDp.dp,
                    ),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CornerMicroCircleButton(
                        semanticLabel = PaperJournalAccessibilitySpec.backToGallerySemantics(),
                        isActive = false,
                        onClick = {
                            tactile.haptic(HapticCue.TICK)
                            onBack()
                        },
                    ) { tint ->
                        BackArrowMicroIcon(tint = tint)
                    }

                    PaperCornerMetadataPillButton(
                        visible = isMetadataPillVisible,
                        isExpanded = isMetadataPillExpanded,
                        model = metadataPillModel,
                        onClick = {
                            tactile.playPaperJournalCue(PaperTactileCue.INK_SELECT, craftRenderBudget.tier)
                            val nextExpanded = !isMetadataPillExpanded
                            isMetadataPillExpanded = nextExpanded
                            if (nextExpanded) {
                                journalUiState = journalUiState.closeInfoDrawer().closeStickerPicker()
                            }
                        },
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CornerMicroCircleButton(
                        semanticLabel = PaperJournalAccessibilitySpec.trayToggleSemantics(
                            isExpanded = journalUiState.isTrayExpanded,
                        ),
                        isActive = journalUiState.isTrayExpanded,
                        onClick = {
                            val nextExpanded = !journalUiState.isTrayExpanded
                            isMetadataPillExpanded = false
                            tactile.playPaperJournalCue(PaperTactileCue.TRAY_TOGGLE, craftRenderBudget.tier)
                            journalUiState = journalUiState.setTrayExpanded(nextExpanded)
                        },
                    ) { tint ->
                        PenNibMicroIcon(tint = tint)
                    }

                    CornerMicroCircleButton(
                        semanticLabel = PaperJournalAccessibilitySpec.infoDrawerToggleSemantics(
                            isOpen = journalUiState.isInfoDrawerOpen,
                        ),
                        isActive = journalUiState.isInfoDrawerOpen,
                        onClick = {
                            tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.68f)
                            isMetadataPillExpanded = false
                            journalUiState = journalUiState.toggleInfoDrawer()
                        },
                    ) { tint ->
                        MoreDotsMicroIcon(tint = tint)
                    }
                }
            }
        }

        // 2.5 顶部角落 EXIF / 7 级稀有度色条 / 画框三色票半透明深炭灰磨砂微浮层（物理弹簧收放，零渐隐）
        PaperCornerMetadataPillOverlay(
            visible = isMetadataPillVisible && isMetadataPillExpanded,
            model = metadataPillModel,
            currentMatTheme = currentMatTheme,
            onSelectMatTheme = { theme -> switchMatTheme(theme) },
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(
                    top = (safeArea.topDp + 64f).dp,
                    start = (safeArea.startDp + 12f).dp,
                ),
        )

        // 3. 角落极简信息/画框 3 色票/分享导出/可撤销删除微抽屉（物理弹簧缩放位移，零渐隐）
        CornerExhibitMicroDrawer(
            visible = journalUiState.isInfoDrawerOpen,
            currentMatTheme = currentMatTheme,
            exifSnapshot = exifSnapshot,
            exhibitNumber = exhibitNumber,
            totalExhibitCount = safeTotalExhibitCount,
            hasDeleteAction = onDeleteRecord != null,
            hasJournalContent = hasAnyJournalContent,
            isExportingToGallery = isExportingToGallery,
            isPreparingShare = isPreparingShare,
            onSelectMatTheme = { theme -> switchMatTheme(theme) },
            onSaveToGallery = { handleSaveToGallery() },
            onSharePhoto = { handleSharePhoto() },
            onDeleteExhibit = { handleDeleteExhibit() },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(
                    top = (safeArea.topDp + 64f).dp,
                    end = (safeArea.endDp + 12f).dp,
                ),
        )

        // 4. 轻量物理弹簧微反馈胶囊（存相册/换画框提示）
        if (toastProgress.value > 0.02f && toastMessage.isNotBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = (safeArea.topDp + 14f).dp)
                    .graphicsLayer {
                        val p = toastProgress.value
                        translationY = (1f - p) * (-36.dp.toPx())
                        val s = 0.88f + 0.12f * p
                        scaleX = s
                        scaleY = s
                    }
                    .clip(RoundedCornerShape(999.dp))
                    .background(MicroChromeSurface)
                    .border(0.5.dp, MicroChromeBorder, RoundedCornerShape(999.dp))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(
                    text = toastMessage,
                    color = ContrastTypographyContract.GalleryTextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // 5. 底部悬浮 iOS Paper 拟物物理笔具托盘（可随时物理弹簧优雅收放）
        val editingNote = committedTextNotes.firstOrNull { it.id == journalUiState.editingTextNoteId }
        if (editingNote == null) {
            PaperToolTray(
                uiState = journalUiState,
                canUndo = undoStack.canUndo,
                canRedo = undoStack.canRedo,
                hasStrokes = hasAnyJournalContent,
                tactile = tactile,
                onSelectTool = { tool ->
                    journalUiState = journalUiState.selectTool(tool)
                },
                onSelectStrokeWeight = { preset ->
                    journalUiState = journalUiState.selectStrokeWeight(preset)
                },
                onSelectInk = { inkIndex ->
                    val nextUi = journalUiState.selectInk(inkIndex)
                    journalUiState = nextUi
                    val targetArgb = nextUi.activeInk.argb
                    val selectedId = nextUi.selectedLayerId
                    if (selectedId != null) {
                        val selectedSticker = committedStickers.firstOrNull { it.id == selectedId }
                        if (selectedSticker != null) {
                            applyCanvasSnapshot(undoStack.updateSticker(selectedSticker.copy(colorArgb = targetArgb)))
                        } else {
                            val selectedNote = committedTextNotes.firstOrNull { it.id == selectedId }
                            if (selectedNote != null) {
                                applyCanvasSnapshot(undoStack.updateTextNote(selectedNote.copy(colorArgb = targetArgb)))
                            }
                        }
                    }
                },
                onUndo = {
                    applyCanvasSnapshot(undoStack.undoSnapshot())
                    journalUiState = journalUiState.selectLayer(null)
                },
                onRedo = {
                    applyCanvasSnapshot(undoStack.redoSnapshot())
                    journalUiState = journalUiState.selectLayer(null)
                },
                onClearAll = {
                    applyCanvasSnapshot(undoStack.clearAll())
                    journalUiState = journalUiState.selectLayer(null)
                },
                onCollapseTray = {
                    journalUiState = journalUiState.setTrayExpanded(false)
                },
                onToggleStickerPicker = {
                    journalUiState = journalUiState.toggleStickerPicker()
                },
                onPickSticker = { kind ->
                    val stagger = (committedStickers.size % 5) * 0.03f
                    val newSticker = JournalStickerItem(
                        id = "sticker_${System.currentTimeMillis()}_${System.nanoTime() and 0xFFFF}",
                        kind = kind,
                        x = (0.46f + stagger).coerceIn(0.2f, 0.8f),
                        y = (0.42f + stagger).coerceIn(0.2f, 0.8f),
                        scale = 1.0f,
                        rotationDeg = if (kind == JournalStickerKind.WASHI_TAPE_WARM) -8f else 0f,
                        colorArgb = kind.defaultColorArgb,
                        label = if (kind == JournalStickerKind.DATE_STAMP) defaultStampDate else "",
                    )
                    applyCanvasSnapshot(undoStack.addSticker(newSticker))
                    journalUiState = journalUiState.closeStickerPicker().selectLayer(newSticker.id)
                },
                onAddTextNote = {
                    val stagger = (committedTextNotes.size % 4) * 0.04f
                    val newNote = JournalTextNoteItem(
                        id = "note_${System.currentTimeMillis()}_${System.nanoTime() and 0xFFFF}",
                        x = 0.5f,
                        y = (0.48f + stagger).coerceIn(0.22f, 0.78f),
                        text = "写下此刻",
                        fontStyle = JournalTextFontStyle.HANDWRITING_SERIF,
                        colorArgb = journalUiState.activeInk.argb,
                        scale = 1.0f,
                        rotationDeg = 0f,
                    )
                    applyCanvasSnapshot(undoStack.addTextNote(newNote))
                    journalUiState = journalUiState.setEditingTextNote(newNote.id)
                },
                layoutSpec = journalLayout,
                undoDepth = undoStack.undoDepth,
                redoDepth = undoStack.redoDepth,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(
                        start = journalLayout.trayStartPaddingDp.dp,
                        end = journalLayout.trayEndPaddingDp.dp,
                        bottom = journalLayout.trayBottomPaddingDp.dp,
                    ),
            )
        } else {
            // 5.5 自由手账文字便签原地编辑悬浮微条（含 3 字体切换、折叠屏限宽居中与 IME 安全区避让）
            InlineTextNoteEditorBar(
                note = editingNote,
                tactile = tactile,
                onCommit = { updated ->
                    applyCanvasSnapshot(undoStack.updateTextNote(updated))
                    journalUiState = journalUiState.setEditingTextNote(null)
                },
                onDismiss = {
                    journalUiState = journalUiState.setEditingTextNote(null)
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .widthIn(max = journalLayout.inlineEditorMaxWidthDp.dp)
                    .padding(
                        start = (safeArea.startDp + 10f).dp,
                        end = (safeArea.endDp + 10f).dp,
                        bottom = (safeArea.bottomDp + 8f).dp,
                    ),
            )
        }
    }
}

@Composable
private fun PaperCornerMetadataPillButton(
    visible: Boolean,
    isExpanded: Boolean,
    model: PaperCornerMetadataPillModel,
    onClick: () -> Unit,
) {
    val visibilityProgress by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = 420f),
        label = "corner_metadata_pill_visibility",
    )
    if (visibilityProgress <= 0.02f && !visible) return

    val interactionSource = remember { MutableInteractionSource() }
    val pillShape = RoundedCornerShape(999.dp)

    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .graphicsLayer {
                val p = visibilityProgress.coerceIn(0f, 1f)
                translationY = (1f - p) * (-48.dp.toPx())
                val s = 0.88f + 0.12f * p
                scaleX = s
                scaleY = s
            }
            .semantics {
                role = Role.Button
                selected = isExpanded
                contentDescription = model.accessibilityDescription
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .clip(pillShape)
                .background(MicroChromeSurface)
                .border(
                    width = if (isExpanded) 1.dp else 0.5.dp,
                    color = if (isExpanded) ContrastTypographyContract.BrassPlaqueText.copy(alpha = 0.78f) else MicroChromeBorder,
                    shape = pillShape,
                )
                .padding(horizontal = 11.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(model.rarityDotDiameterDp.dp)
                    .clip(CircleShape)
                    .background(model.rarity.primaryColor),
            )
            if (model.compactLabel.isNotBlank()) {
                Text(
                    text = model.compactLabel,
                    style = MuseumTypographyTokens.plaqueMonoStyle.copy(
                        color = ContrastTypographyContract.GalleryTextPrimary,
                        fontSize = 11.sp,
                        fontFeatureSettings = "tnum",
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PaperCornerMetadataPillOverlay(
    visible: Boolean,
    model: PaperCornerMetadataPillModel,
    currentMatTheme: ExhibitMatTheme,
    onSelectMatTheme: (ExhibitMatTheme) -> Unit,
    modifier: Modifier = Modifier,
) {
    val expandProgress by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = 430f),
        label = "corner_metadata_pill_overlay_expand",
    )
    if (expandProgress <= 0.02f && !visible) return

    val panelShape = RoundedCornerShape(18.dp)
    val panelInteraction = remember { MutableInteractionSource() }

    Column(
        modifier = modifier
            .widthIn(min = 224.dp, max = 264.dp)
            .graphicsLayer {
                transformOrigin = TransformOrigin(0f, 0f)
                val p = expandProgress.coerceIn(0f, 1f)
                val s = 0.84f + 0.16f * p
                scaleX = s
                scaleY = s
                translationY = (1f - p) * (-16.dp.toPx())
            }
            .clip(panelShape)
            .background(Color(0xEB14151B))
            .border(0.5.dp, MicroChromeBorder, panelShape)
            .clickable(
                interactionSource = panelInteraction,
                indication = null,
                onClick = {},
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 1. 7 级稀有度色条与矿物色名
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(model.rarityDotDiameterDp.dp)
                        .clip(CircleShape)
                        .background(model.rarity.primaryColor),
                )
                Text(
                    text = "${model.rarity.displayName} · ${model.rarity.pigmentLabel}",
                    color = ContrastTypographyContract.GalleryTextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (model.captureDateDisplay.isNotBlank()) {
                Text(
                    text = model.captureDateDisplay,
                    style = MuseumTypographyTokens.plaqueMonoStyle.copy(
                        color = ContrastTypographyContract.GalleryTextSecondary,
                        fontSize = 10.sp,
                        fontFeatureSettings = "tnum",
                    ),
                    maxLines = 1,
                )
            }
        }

        // 7 段极克制稀有度色条
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (tier in PhotoRarity.entries) {
                val isLit = tier.tierIndex <= model.rarity.tierIndex
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(3.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (isLit) {
                                tier.primaryColor.copy(alpha = 0.92f)
                            } else {
                                Color(0x28DCE4F2)
                            },
                        ),
                )
            }
        }

        // 2. 净化后的纯净 EXIF 光学参数（零 1mm 异常焦段、零悬孤 ·）
        if (model.expandedExifSummary.isNotBlank()) {
            Text(
                text = model.expandedExifSummary,
                style = MuseumTypographyTokens.plaqueMonoStyle.copy(
                    color = ContrastTypographyContract.GalleryTextPrimary,
                    fontSize = 11.sp,
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (model.expandedSecondaryMeta.isNotBlank()) {
            Text(
                text = model.expandedSecondaryMeta,
                style = MuseumTypographyTokens.plaqueMonoStyle.copy(
                    color = ContrastTypographyContract.GalleryTextSecondary,
                    fontSize = 10.sp,
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .background(MicroChromeBorder),
        )

        // 3. 画框材质三色票快捷切换（同步首页 3D 画框：黑胡桃木 / 阳极黑曜石 / 拉丝青铜）
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "展墙画框",
                color = ContrastTypographyContract.GalleryTextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = currentMatTheme.materialLabel,
                color = ContrastTypographyContract.BrassPlaqueText,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (theme in ExhibitMatTheme.entries) {
                val isSelected = theme == currentMatTheme
                val swatchInteraction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(48.dp)
                        .semantics {
                            role = Role.RadioButton
                            selected = isSelected
                            contentDescription = AccessibilitySemanticsContract.buildFrameSwatchDescription(
                                materialName = theme.materialLabel,
                                isSelected = isSelected,
                            )
                            stateDescription = if (isSelected) "当前画框材质" else "切换为${theme.materialLabel}"
                        }
                        .clickable(
                            interactionSource = swatchInteraction,
                            indication = null,
                            onClick = { onSelectMatTheme(theme) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .border(
                                width = if (isSelected) 1.75.dp else 0.75.dp,
                                color = if (isSelected) ContrastTypographyContract.BrassPlaqueText else MicroChromeBorder,
                                shape = CircleShape,
                            )
                            .padding(3.dp)
                            .clip(CircleShape)
                            .background(theme.swatchColor),
                    )
                }
            }
        }
    }
}

@Composable
private fun CornerMicroCircleButton(
    semanticLabel: PaperJournalSemanticLabel,
    isActive: Boolean,
    onClick: () -> Unit,
    icon: @Composable (Color) -> Unit,
) {
    val scale by animateFloatAsState(
        targetValue = if (isActive) 1.05f else 1.0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
        label = "corner_micro_btn_scale",
    )
    val interactionSource = remember { MutableInteractionSource() }
    val tint = if (isActive) ContrastTypographyContract.BrassPlaqueText else ContrastTypographyContract.GalleryTextPrimary

    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(48.dp)
            .semantics {
                role = Role.Button
                contentDescription = semanticLabel.contentDescription
                semanticLabel.stateDescription?.let { stateDescription = it }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(CircleShape)
                .background(MicroChromeSurface)
                .border(
                    width = if (isActive) 1.dp else 0.5.dp,
                    color = if (isActive) ContrastTypographyContract.BrassPlaqueText.copy(alpha = 0.75f) else MicroChromeBorder,
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            icon(tint)
        }
    }
}

@Composable
private fun CornerExhibitMicroDrawer(
    visible: Boolean,
    currentMatTheme: ExhibitMatTheme,
    exifSnapshot: PhotoExifSnapshot?,
    exhibitNumber: Int,
    totalExhibitCount: Int,
    hasDeleteAction: Boolean,
    hasJournalContent: Boolean,
    isExportingToGallery: Boolean,
    isPreparingShare: Boolean,
    onSelectMatTheme: (ExhibitMatTheme) -> Unit,
    onSaveToGallery: () -> Unit,
    onSharePhoto: () -> Unit,
    onDeleteExhibit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val expandProgress by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = 420f),
        label = "corner_micro_drawer_expand",
    )
    if (expandProgress <= 0.02f && !visible) return

    val drawerShape = RoundedCornerShape(18.dp)
    val exifLine = remember(exifSnapshot) {
        exifSnapshot?.let { PhotoExifContract.buildSummaryLine(it) }.orEmpty()
    }
    val indexLabel = remember(exhibitNumber, totalExhibitCount) {
        val currentStr = exhibitNumber.coerceAtLeast(1).toString().padStart(2, '0')
        val totalStr = totalExhibitCount.coerceAtLeast(1).toString().padStart(2, '0')
        "$currentStr / $totalStr"
    }

    Column(
        modifier = modifier
            .widthIn(min = 216.dp, max = 248.dp)
            .graphicsLayer {
                transformOrigin = TransformOrigin(1f, 0f)
                val s = 0.84f + 0.16f * expandProgress
                scaleX = s
                scaleY = s
                translationY = (1f - expandProgress) * (-16.dp.toPx())
            }
            .clip(drawerShape)
            .background(MicroDrawerSurface)
            .border(0.5.dp, MicroChromeBorder, drawerShape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 展品编号与精简光学参数摘要
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) {
                    val exifDesc = exifSnapshot?.let { PhotoExifContract.buildAccessibilityDescription(it) }.orEmpty()
                    contentDescription = "第 $exhibitNumber 张，共 $totalExhibitCount 张。$exifDesc"
                },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "展墙画框",
                color = ContrastTypographyContract.GalleryTextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = indexLabel,
                style = MuseumTypographyTokens.plaqueMonoStyle.copy(
                    color = ContrastTypographyContract.BrassPlaqueText,
                    fontSize = 11.sp,
                    fontFeatureSettings = "tnum",
                ),
            )
        }

        // 画框材质 3 色票切换（与首页 3D 装裱画框同源持久化）
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (theme in ExhibitMatTheme.entries) {
                val isSelected = theme == currentMatTheme
                val interactionSource = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(48.dp)
                        .semantics {
                            role = Role.RadioButton
                            selected = isSelected
                            contentDescription = AccessibilitySemanticsContract.buildFrameSwatchDescription(
                                materialName = theme.materialLabel,
                                isSelected = isSelected,
                            )
                            stateDescription = if (isSelected) "当前画框材质" else "切换为${theme.materialLabel}"
                        }
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = { onSelectMatTheme(theme) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .border(
                                width = if (isSelected) 1.75.dp else 0.75.dp,
                                color = if (isSelected) ContrastTypographyContract.BrassPlaqueText else MicroChromeBorder,
                                shape = CircleShape,
                            )
                            .padding(3.dp)
                            .clip(CircleShape)
                            .background(theme.swatchColor),
                    )
                }
            }
        }

        if (exifLine.isNotBlank()) {
            Text(
                text = exifLine,
                style = MuseumTypographyTokens.plaqueMonoStyle.copy(
                    color = ContrastTypographyContract.GalleryTextSecondary,
                    fontSize = 11.sp,
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .background(MicroChromeBorder),
        )

        MicroDrawerActionRow(
            label = "存到相册",
            textColor = ContrastTypographyContract.GalleryTextPrimary,
            semanticLabel = PaperJournalAccessibilitySpec.exportToGallerySemantics(
                hasJournalContent = hasJournalContent,
                isExporting = isExportingToGallery,
            ),
            onClick = onSaveToGallery,
        )

        MicroDrawerActionRow(
            label = if (hasJournalContent) "分享手账作品" else "分享原图",
            textColor = ContrastTypographyContract.GalleryTextPrimary,
            semanticLabel = PaperJournalAccessibilitySpec.shareJournalSemantics(
                hasJournalContent = hasJournalContent,
                isPreparing = isPreparingShare,
            ),
            onClick = onSharePhoto,
        )

        if (hasDeleteAction) {
            MicroDrawerActionRow(
                label = "移出画廊",
                textColor = Color(0xFFF28B82),
                semanticLabel = PaperJournalSemanticLabel(contentDescription = "移出画廊"),
                onClick = onDeleteExhibit,
            )
        }
    }
}

@Composable
private fun MicroDrawerActionRow(
    label: String,
    textColor: Color,
    semanticLabel: PaperJournalSemanticLabel,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .semantics {
                role = Role.Button
                contentDescription = semanticLabel.contentDescription
                semanticLabel.stateDescription?.let { stateDescription = it }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 4.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun BackArrowMicroIcon(tint: Color) {
    Canvas(modifier = Modifier.size(18.dp)) {
        val stroke = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val path = Path().apply {
            moveTo(size.width * 0.62f, size.height * 0.20f)
            lineTo(size.width * 0.30f, size.height * 0.50f)
            lineTo(size.width * 0.62f, size.height * 0.80f)
        }
        drawPath(path = path, color = tint, style = stroke)
    }
}

@Composable
private fun PenNibMicroIcon(tint: Color) {
    Canvas(modifier = Modifier.size(18.dp)) {
        val stroke = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val path = Path().apply {
            moveTo(size.width * 0.50f, size.height * 0.14f)
            lineTo(size.width * 0.78f, size.height * 0.52f)
            lineTo(size.width * 0.64f, size.height * 0.84f)
            lineTo(size.width * 0.36f, size.height * 0.84f)
            lineTo(size.width * 0.22f, size.height * 0.52f)
            close()
        }
        drawPath(path = path, color = tint, style = stroke)
        drawLine(
            color = tint,
            start = Offset(size.width * 0.50f, size.height * 0.14f),
            end = Offset(size.width * 0.50f, size.height * 0.50f),
            strokeWidth = 1.3.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawCircle(
            color = tint,
            radius = 1.4.dp.toPx(),
            center = Offset(size.width * 0.50f, size.height * 0.52f),
        )
    }
}

@Composable
private fun MoreDotsMicroIcon(tint: Color) {
    Canvas(modifier = Modifier.size(18.dp)) {
        val r = 1.5.dp.toPx()
        val cy = size.height * 0.5f
        drawCircle(color = tint, radius = r, center = Offset(size.width * 0.22f, cy))
        drawCircle(color = tint, radius = r, center = Offset(size.width * 0.50f, cy))
        drawCircle(color = tint, radius = r, center = Offset(size.width * 0.78f, cy))
    }
}

@Composable
private fun InlineTextNoteEditorBar(
    note: JournalTextNoteItem,
    tactile: TactileEngine,
    onCommit: (JournalTextNoteItem) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var draftText by remember(note.id) { mutableStateOf(note.text) }
    var draftStyle by remember(note.id) { mutableStateOf(note.fontStyle) }
    var draftColorArgb by remember(note.id) { mutableStateOf(note.colorArgb) }
    val enterScale = remember(note.id) { Animatable(0.92f) }
    LaunchedEffect(note.id) {
        enterScale.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = 420f))
    }

    val panelShape = RoundedCornerShape(22.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = enterScale.value
                scaleY = enterScale.value
            }
            .clip(panelShape)
            .background(MicroDrawerSurface)
            .border(0.5.dp, MicroChromeBorder, panelShape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // 字体样式切换行（手写衬线 / 无衬线 / 打字机）+ 完成钮
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (style in JournalTextFontStyle.entries) {
                    val isSelected = draftStyle == style
                    val chipShape = RoundedCornerShape(999.dp)
                    val interactionSource = remember { MutableInteractionSource() }
                    val fontSemantic = PaperJournalAccessibilitySpec.textNoteFontSemantics(
                        style = style,
                        isSelected = isSelected,
                    )
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(chipShape)
                            .background(if (isSelected) Color(0x33E7C582) else Color(0xFF1C1E26))
                            .border(
                                width = 0.5.dp,
                                color = if (isSelected) ContrastTypographyContract.BrassPlaqueText else MicroChromeBorder,
                                shape = chipShape,
                            )
                            .semantics {
                                role = Role.RadioButton
                                selected = isSelected
                                contentDescription = fontSemantic.contentDescription
                                fontSemantic.stateDescription?.let { stateDescription = it }
                            }
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                onClick = {
                                    tactile.playKnurledWheelTick(velocityNormalized = 0.4f)
                                    draftStyle = style
                                },
                            )
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = style.displayName,
                            color = if (isSelected) ContrastTypographyContract.BrassPlaqueText else ContrastTypographyContract.GalleryTextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                }
            }

            val doneInteraction = remember { MutableInteractionSource() }
            val doneSemantic = PaperJournalAccessibilitySpec.textNoteActionSemantics(isConfirm = true)
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xFFE7C582))
                    .semantics {
                        role = Role.Button
                        contentDescription = doneSemantic.contentDescription
                        doneSemantic.stateDescription?.let { stateDescription = it }
                    }
                    .clickable(
                        interactionSource = doneInteraction,
                        indication = null,
                        onClick = {
                            tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.TICK, volume = 0.68f)
                            onCommit(
                                note.copy(
                                    text = draftText,
                                    fontStyle = draftStyle,
                                    colorArgb = draftColorArgb,
                                ),
                            )
                        },
                    )
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "完成",
                    color = Color(0xFF14151B),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        // 精简墨水色点选择行
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PAPER_INK_PALETTE.take(6).forEach { swatch ->
                val isSelected = draftColorArgb == swatch.argb
                val interactionSource = remember { MutableInteractionSource() }
                val colorSemantic = PaperJournalAccessibilitySpec.textNoteColorSemantics(
                    swatch = swatch,
                    isSelected = isSelected,
                )
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(PaperJournalLayoutSafeAreaSpec.MIN_TOUCH_TARGET_DP.dp)
                        .semantics {
                            role = Role.RadioButton
                            selected = isSelected
                            contentDescription = colorSemantic.contentDescription
                            colorSemantic.stateDescription?.let { stateDescription = it }
                        }
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = {
                                tactile.playKnurledWheelTick(velocityNormalized = 0.3f)
                                draftColorArgb = swatch.argb
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .border(
                                width = if (isSelected) 1.5.dp else 0.5.dp,
                                color = if (isSelected) Color(0xFFF5EFE4) else MicroChromeBorder,
                                shape = CircleShape,
                            )
                            .padding(2.dp)
                            .clip(CircleShape)
                            .background(Color(swatch.argb)),
                    )
                }
            }

            val cancelInteraction = remember { MutableInteractionSource() }
            val cancelSemantic = PaperJournalAccessibilitySpec.textNoteActionSemantics(isConfirm = false)
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .semantics {
                        role = Role.Button
                        contentDescription = cancelSemantic.contentDescription
                        cancelSemantic.stateDescription?.let { stateDescription = it }
                    }
                    .clickable(
                        interactionSource = cancelInteraction,
                        indication = null,
                        onClick = onDismiss,
                    )
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "取消",
                    color = ContrastTypographyContract.GalleryTextSecondary,
                    fontSize = 12.sp,
                )
            }
        }

        // 原地输入框
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF0E0F14))
                .border(0.5.dp, MicroChromeBorder, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            BasicTextField(
                value = draftText,
                onValueChange = { next -> draftText = next.take(140) },
                textStyle = TextStyle(
                    color = ContrastTypographyContract.GalleryTextPrimary,
                    fontSize = 14.sp,
                ),
                cursorBrush = SolidColor(Color(0xFFF5EFE4)),
                maxLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * 详情页正面右下角 3D 精工阳极铝翻面键帽（与背面 TP-7 机械键帽同源工业精度，>= 48dp 触控热区）：
 * - 柔和多层摄影棚底影 + 1px 暗缝 + 立体垂直侧壁 + 顶部亮倒角 + 按压物理行程；
 * - 中央采用高精度几何等宽精工蚀刻双圆弧翻面图标（平滑对称圆弧 + 精确切线对称箭镞，统一 `1.75.dp` 圆头描边与微妙内凹压印高光）；
 * - 若该照片已写信或已留声，在右上角点亮一枚沉孔珊瑚红状态微灯。
 */
@Composable
private fun FrontPhotoPageCurlHint(
    hasStoryOrVoice: Boolean,
    onFlipToBack: () -> Unit,
    @Suppress("UNUSED_PARAMETER") precisionEtchedIcon: Boolean,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressDrop by animateDpAsState(
        targetValue = if (isPressed) 2.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 620f),
        label = "front_precision_flip_keycap_drop",
    )
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = if (hasStoryOrVoice) {
                    "翻面查看明信片信件与留声模块"
                } else {
                    "翻面写信与留声"
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onFlipToBack,
            )
            .padding(4.dp),
        contentAlignment = Alignment.BottomEnd,
    ) {
        Canvas(modifier = Modifier.size(46.dp)) {
            val w = size.width
            val h = size.height
            val dy = pressDrop.toPx()
            val wallH = 3.dp.toPx()
            val keyH = h - wallH
            val r = CornerRadius(12.dp.toPx(), 12.dp.toPx())

            // 1. 柔和双层摄影棚台面投影（广域软影 + 近端接触 AO）
            drawRoundRect(
                color = Color(0xFF473B2D).copy(alpha = 0.09f),
                topLeft = Offset(2.2.dp.toPx(), 6.8.dp.toPx()),
                size = Size(w + 1.5.dp.toPx(), keyH + 2.dp.toPx()),
                cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
            )
            drawRoundRect(
                color = Color(0xFF33291F).copy(alpha = 0.16f),
                topLeft = Offset(1.0.dp.toPx(), 3.8.dp.toPx()),
                size = Size(w, keyH + 0.5.dp.toPx()),
                cornerRadius = r,
            )
            // 2. 1px 精密暗缝外框
            drawRoundRect(
                color = Color(0xFF2E2923).copy(alpha = 0.42f),
                topLeft = Offset(-0.8.dp.toPx(), -0.8.dp.toPx()),
                size = Size(w + 1.6.dp.toPx(), h + 1.2.dp.toPx()),
                cornerRadius = CornerRadius(12.8.dp.toPx(), 12.8.dp.toPx()),
            )
            // 3. 3D 垂直机加工侧壁
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFFCFC6B7), Color(0xFFB5AA98)),
                ),
                topLeft = Offset(0f, wallH),
                size = Size(w, keyH),
                cornerRadius = r,
            )
            // 4. 阳极氧化奶油铝键帽顶面（随按压下沉 dy）
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFFFCF9F2), Color(0xFFEEE6D8)),
                ),
                topLeft = Offset(0f, dy),
                size = Size(w, keyH),
                cornerRadius = r,
            )
            // 5. 1px 顶部亮倒角高光
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.White.copy(alpha = 0.96f), Color.Transparent),
                ),
                topLeft = Offset(0.5.dp.toPx(), dy + 0.5.dp.toPx()),
                size = Size(w - 1.dp.toPx(), keyH - 1.dp.toPx()),
                cornerRadius = r,
                style = Stroke(width = 1.dp.toPx()),
            )
            // 6. 键面右下极精致实体折角微阴影暗示翻面
            val curlPath = Path().apply {
                moveTo(w * 0.62f, dy + keyH)
                lineTo(w, dy + keyH * 0.62f)
                lineTo(w, dy + keyH)
                close()
            }
            drawPath(
                path = curlPath,
                brush = Brush.linearGradient(
                    colors = listOf(Color(0xFFDCD2C2).copy(alpha = 0.68f), Color(0xFFC4B8A5).copy(alpha = 0.46f)),
                    start = Offset(w * 0.66f, dy + keyH * 0.66f),
                    end = Offset(w, dy + keyH),
                ),
            )
            // 7. 高精度几何等宽精工蚀刻翻面图标（平滑对称双圆弧 + 精准切线对称箭镞，统一 1.75.dp 圆头描边 + 微妙内凹压印高光）
            val center = Offset(w * 0.48f, dy + keyH * 0.49f)
            val iconR = 8.4.dp.toPx()
            val strokePx = 1.75.dp.toPx()
            val etchStroke = Stroke(
                width = strokePx,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            )
            val arrowLen = 3.5.dp.toPx()
            val wingAngleRad = (38.0 * PI / 180.0).toFloat()
            val cosW = cos(wingAngleRad)
            val sinW = sin(wingAngleRad)

            fun buildTangentArrowPath(endAngleDeg: Float, offsetY: Float): Path {
                val rad = (endAngleDeg * PI / 180.0).toFloat()
                val cosA = cos(rad)
                val sinA = sin(rad)
                val tipX = center.x + iconR * cosA
                val tipY = center.y + offsetY + iconR * sinA
                // 顺时针圆弧终点切向量 t = (-sinA, cosA)，外法向量 n = (cosA, sinA)
                val tx = -sinA
                val ty = cosA
                val nx = cosA
                val ny = sinA
                val w1x = tipX - arrowLen * (cosW * tx - sinW * nx)
                val w1y = tipY - arrowLen * (cosW * ty - sinW * ny)
                val w2x = tipX - arrowLen * (cosW * tx + sinW * nx)
                val w2y = tipY - arrowLen * (cosW * ty + sinW * ny)
                return Path().apply {
                    moveTo(w1x, w1y)
                    lineTo(tipX, tipY)
                    lineTo(w2x, w2y)
                }
            }

            fun drawPrecisionEtchedFlipGlyph(color: Color, offsetY: Float) {
                val arcTopLeft = Offset(center.x - iconR, center.y + offsetY - iconR)
                val arcSize = Size(iconR * 2f, iconR * 2f)
                // 上半对称圆弧（208° -> 332°，顺时针 124°）
                drawArc(
                    color = color,
                    startAngle = 208f,
                    sweepAngle = 124f,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = etchStroke,
                )
                drawPath(
                    path = buildTangentArrowPath(endAngleDeg = 332f, offsetY = offsetY),
                    color = color,
                    style = etchStroke,
                )
                // 下半对称圆弧（28° -> 152°，顺时针 124°）
                drawArc(
                    color = color,
                    startAngle = 28f,
                    sweepAngle = 124f,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = etchStroke,
                )
                drawPath(
                    path = buildTangentArrowPath(endAngleDeg = 152f, offsetY = offsetY),
                    color = color,
                    style = etchStroke,
                )
            }

            // 7a. 激光蚀刻凹槽底唇微妙内凹压印高光（+0.85dp 受光微边）
            drawPrecisionEtchedFlipGlyph(
                color = Color.White.copy(alpha = 0.72f),
                offsetY = 0.85.dp.toPx(),
            )
            // 7b. 主体精密等宽阳极深炭蚀刻描边
            drawPrecisionEtchedFlipGlyph(
                color = Color(0xFF3A342C).copy(alpha = 0.88f),
                offsetY = 0f,
            )

            // 8. 若已有信件或留声，点亮一枚沉孔珊瑚红状态微灯
            if (hasStoryOrVoice) {
                val ledCenter = Offset(w * 0.80f, dy + keyH * 0.22f)
                drawCircle(
                    color = Color(0xFF2B241E).copy(alpha = 0.35f),
                    radius = 3.2.dp.toPx(),
                    center = ledCenter,
                )
                drawCircle(
                    color = XiangsuChicPalette.SoftCoral,
                    radius = 2.5.dp.toPx(),
                    center = ledCenter,
                )
            }
        }
    }
}
