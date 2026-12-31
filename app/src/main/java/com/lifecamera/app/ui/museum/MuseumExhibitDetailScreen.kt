package com.lifecamera.app.ui.museum

import android.Manifest
import android.content.Intent
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.content.FileProvider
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
import com.lifecamera.app.data.PhotoExifSnapshot
import com.lifecamera.app.data.PhotoStorage
import com.lifecamera.app.data.VoiceMemoStorage
import com.lifecamera.app.ui.accessibility.ReducedMotionAdaptationSpec
import com.lifecamera.app.ui.accessibility.ReducedMotionPolicy
import com.lifecamera.app.ui.detail.CassetteDeckPhase
import com.lifecamera.app.ui.detail.EditorialShareCardRenderer
import com.lifecamera.app.ui.detail.PostcardFlipAndCassetteContract
import com.lifecamera.app.ui.journal.PaperJournalCanvasOverlay
import com.lifecamera.app.ui.journal.PaperJournalDocument
import com.lifecamera.app.ui.journal.PaperJournalReadOnlyOverlay
import com.lifecamera.app.ui.journal.PaperJournalUiState
import com.lifecamera.app.ui.journal.PaperToolTray
import com.lifecamera.app.ui.perf.CraftRenderBudget
import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.perf.ThermalAndBatteryCraftContract
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

/**
 * 实体相片载体材质主题（与持久化 `frameStyle` / `matTheme` 及既有契约测试严格兼容）：
 * - [CREAM_OAK] → 350gsm 奶油拍立得厚卡
 * - [PURE_MINIMAL] → 12mm 光学透明 PMMA 亚克力磁吸块
 * - [MINT_SALT] → 温润暖白釉面陶瓷雕塑画框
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
 * 统一展品详情页（单图展示 + 详情写信合二为一，严格 1:1 复刻 `fomz_08_photo_back_letter.jpg`）：
 * - 背景：深邃哑光暗房炭黑底色（`PbrFomzDarkroomBackground`，`#141414` 带极细微哑光颗粒）；
 * - 支持 `HorizontalPager` 左右滑动平滑切换相邻照片；
 * - 支持点击/按钮 3D `rotationY` 翻面查看背面写信与留声：
 *   - 正面：居中展示高清照片与 5 种 Fomz 相框风格，支持涂鸦手账；
 *   - 背面：完全端正居中（`rotationZ = 0f`、无后层叠影）的 `18.dp` 大圆角纯白/风格信笺卡、卡内金黄顶栏与 4 枚金黄底栏图标、
 *     无横线纯净中文衬线正文区、右下 `DATE:` / `FILM:` 等宽暗印及优雅折叠的迷你 TP-7 留声微件；
 * - 屏幕最底部：1:1 复刻 5 枚圆角风格缩略图条，点击实时切换正反面相框与纸品气质。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun MuseumExhibitDetailScreen(
    record: MemoryRecord,
    exhibitNumber: Int,
    records: List<MemoryRecord>,
    totalExhibitCount: Int,
    frameStyle: MuseumFrameStyle,
    tactile: TactileEngine,
    onSaveRecord: (MemoryRecord) -> Unit,
    onDeleteRecord: (MemoryRecord) -> Unit,
    onNavigateExhibit: (Int) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    tiltXProvider: () -> Float = { 0f },
    tiltYProvider: () -> Float = { 0f },
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    craftRenderBudget: CraftRenderBudget = ThermalAndBatteryCraftContract.budgetFor(CraftRenderTier.ULTRA),
    motionPolicy: ReducedMotionPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(
        ReducedMotionAdaptationSpec.DEFAULT_DURATION_SCALE,
    ),
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val statusBarTopDp = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
    val navBarBottomDp = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }

    val safeRecords = remember(records, record) {
        if (records.isNotEmpty()) records else listOf(record)
    }
    val initialPage = remember(safeRecords, record.id) {
        safeRecords.indexOfFirst { it.id == record.id }.coerceAtLeast(0)
    }
    val exhibitPagerState = rememberPagerState(
        initialPage = initialPage,
        pageCount = { safeRecords.size },
    )

    // 同步外部切换与 Pager 左右滑动
    LaunchedEffect(initialPage, safeRecords.size) {
        if (exhibitPagerState.currentPage != initialPage && !exhibitPagerState.isScrollInProgress) {
            exhibitPagerState.scrollToPage(initialPage)
        }
    }
    LaunchedEffect(exhibitPagerState.currentPage, safeRecords.size) {
        val pageRecord = safeRecords.getOrNull(exhibitPagerState.currentPage)
        if (pageRecord != null && pageRecord.id != record.id) {
            tactile.haptic(HapticCue.TICK)
            onNavigateExhibit(exhibitPagerState.currentPage)
        }
    }

    val activeRecord = safeRecords.getOrNull(exhibitPagerState.currentPage) ?: record
    val activeStyle = remember(activeRecord.matTheme) {
        FomzCardStyle.resolveForRecord(activeRecord)
    }

    var isFlippedToBack by remember(activeRecord.id) { mutableStateOf(false) }
    var isJournalEditing by remember(activeRecord.id) { mutableStateOf(false) }
    var isFrontMoreMenuOpen by remember(activeRecord.id) { mutableStateOf(false) }
    var storyDraft by remember(activeRecord.id) { mutableStateOf(activeRecord.note) }
    var isStorySaving by remember(activeRecord.id) { mutableStateOf(false) }
    var isExportingToGallery by remember(activeRecord.id) { mutableStateOf(false) }
    var isPreparingShare by remember(activeRecord.id) { mutableStateOf(false) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    val exifSnapshot: PhotoExifSnapshot? = null

    // 手账文档状态
    val journalRevision by PaperJournalStorage.journalRevision.collectAsState()
    var journalDoc by remember(activeRecord.id, journalRevision) {
        mutableStateOf(
            PaperJournalStorage.peekCachedDocument(activeRecord.id)
                ?: PaperJournalDocument(photoId = activeRecord.id),
        )
    }
    LaunchedEffect(activeRecord.id) {
        journalDoc = PaperJournalStorage.loadDocumentCached(context, activeRecord.id)
    }
    var journalUiState by remember { mutableStateOf(PaperJournalUiState()) }
    var undoStack by remember(activeRecord.id) { mutableStateOf<List<PaperJournalDocument>>(emptyList()) }
    var redoStack by remember(activeRecord.id) { mutableStateOf<List<PaperJournalDocument>>(emptyList()) }

    // TP-7 语音留声控制器与 60fps 物理转盘驱动
    val audioController = remember(context) { CassetteAudioController(context) }
    var hasVoiceMemo by remember(activeRecord.id) {
        mutableStateOf(VoiceMemoStorage.hasVoiceMemoSync(context, activeRecord.id))
    }
    var cassettePhase by remember(activeRecord.id) {
        mutableStateOf(if (hasVoiceMemo) CassetteDeckPhase.IDLE_RECORDED else CassetteDeckPhase.IDLE_EMPTY)
    }
    var platterAngleDeg by remember(activeRecord.id) { mutableFloatStateOf(0f) }
    var platterAngularVelocity by remember(activeRecord.id) { mutableFloatStateOf(0f) }
    var elapsedMs by remember(activeRecord.id) { mutableLongStateOf(0L) }
    var totalDurationMs by remember(activeRecord.id) { mutableLongStateOf(0L) }
    var vuBars by remember(activeRecord.id) { mutableStateOf(List(14) { 0.12f }) }
    var recordStartElapsedMs by remember(activeRecord.id) { mutableLongStateOf(0L) }

    fun showToast(msg: String) {
        toastMessage = msg
        scope.launch {
            delay(2200L)
            if (toastMessage == msg) toastMessage = null
        }
    }

    fun selectCardStyle(style: FomzCardStyle) {
        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.72f)
        onSaveRecord(
            activeRecord.copy(
                matTheme = style.storageKey,
                frameStyle = style.mappedMatTheme.frameStyle.name,
            ),
        )
    }

    fun exportToGalleryNow() {
        if (isExportingToGallery) return
        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.75f)
        isExportingToGallery = true
        scope.launch {
            val outcome = PhotoStorage.exportPhotoToSystemGallery(
                context = context,
                sourcePath = activeRecord.photoPath,
                recordId = activeRecord.id,
                capturedAtMillis = activeRecord.timestampMillis,
            )
            isExportingToGallery = false
            val msg = when (outcome) {
                is com.lifecamera.app.data.PhotoExportOutcome.SavedToGallery -> "已保存到系统相册"
                is com.lifecamera.app.data.PhotoExportOutcome.ShareReady -> "已准备好分享"
                is com.lifecamera.app.data.PhotoExportOutcome.Failed -> outcome.userMessage
            }
            showToast(msg)
        }
    }

    fun sharePostcardNow() {
        if (isPreparingShare) return
        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.75f)
        isPreparingShare = true
        scope.launch {
            val cardFile = EditorialShareCardRenderer.renderAndCacheShareCard(
                context = context,
                photoPath = activeRecord.photoPath,
                recordId = activeRecord.id,
                title = storyDraft.ifBlank { null },
                timestampMillis = activeRecord.timestampMillis,
                frameStyle = activeStyle.mappedMatTheme.frameStyle,
                exifSnapshot = exifSnapshot,
            )
            isPreparingShare = false
            if (cardFile != null && cardFile.exists()) {
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    cardFile,
                )
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "image/jpeg"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(shareIntent, "分享明信片"))
            } else {
                showToast("生成分享明信片失败")
            }
        }
    }

    fun startRecordingNow() {
        if (!audioController.hasMicrophoneHardware()) {
            showToast("当前设备不支持录音")
            return
        }
        val started = audioController.startRecording(activeRecord.id)
        if (started) {
            recordStartElapsedMs = SystemClock.elapsedRealtime()
            elapsedMs = 0L
            cassettePhase = CassetteDeckPhase.RECORDING
            tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.85f)
        } else {
            showToast("启动录音失败")
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            startRecordingNow()
        } else {
            showToast("需要麦克风权限才能录下此刻声音")
        }
    }

    DisposableEffect(activeRecord.id) {
        onDispose {
            audioController.stopAndReleaseAll(commitActiveRecording = true)
        }
    }

    // 60fps 黑胶唱盘扭矩惯性驱动与电平更新
    val isPlatterPowered = cassettePhase == CassetteDeckPhase.RECORDING || cassettePhase == CassetteDeckPhase.PLAYING
    LaunchedEffect(cassettePhase) {
        if (!isPlatterPowered && platterAngularVelocity <= 0.5f) {
            platterAngularVelocity = 0f
            return@LaunchedEffect
        }
        val targetVel = if (isPlatterPowered) PostcardFlipAndCassetteContract.VINYL_33_RPM_DEG_PER_SEC else 0f
        val spinUpAccel = PostcardFlipAndCassetteContract.VINYL_33_RPM_DEG_PER_SEC /
            (PostcardFlipAndCassetteContract.VINYL_SPIN_UP_MS / 1000f)
        val coastDownDecel = PostcardFlipAndCassetteContract.VINYL_33_RPM_DEG_PER_SEC /
            (PostcardFlipAndCassetteContract.VINYL_COAST_DOWN_MS / 1000f)

        var lastNanos = withFrameNanos { it }
        while (isPlatterPowered || platterAngularVelocity > 0.5f) {
            withFrameNanos { now ->
                val dtSec = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNanos = now
                platterAngularVelocity = if (isPlatterPowered) {
                    val remaining = (targetVel - platterAngularVelocity).coerceAtLeast(0f)
                    val step = (spinUpAccel * dtSec * (0.55f + 0.9f * (remaining / targetVel)))
                        .coerceAtLeast(spinUpAccel * 0.25f * dtSec)
                    (platterAngularVelocity + step).coerceAtMost(targetVel)
                } else {
                    val ratio = (platterAngularVelocity / PostcardFlipAndCassetteContract.VINYL_33_RPM_DEG_PER_SEC)
                        .coerceIn(0f, 1f)
                    val decelStep = (coastDownDecel * dtSec * (0.45f + 0.95f * ratio))
                        .coerceAtLeast(coastDownDecel * 0.22f * dtSec)
                    (platterAngularVelocity - decelStep).coerceAtLeast(0f)
                }
                platterAngleDeg = (platterAngleDeg + platterAngularVelocity * dtSec) % 360f

                if (cassettePhase == CassetteDeckPhase.RECORDING) {
                    elapsedMs = (SystemClock.elapsedRealtime() - recordStartElapsedMs).coerceAtLeast(0L)
                    val amp = (audioController.pollRecordingAmplitude() / 18000f).coerceIn(0.08f, 1f)
                    vuBars = vuBars.drop(1) + amp
                } else if (cassettePhase == CassetteDeckPhase.PLAYING) {
                    elapsedMs = audioController.currentPlaybackPositionMs()
                    val dur = audioController.currentPlaybackDurationMs()
                    if (dur > 0L) totalDurationMs = dur
                    val pulse = 0.25f + 0.55f * kotlin.math.abs(kotlin.math.sin(platterAngleDeg * 0.08f))
                    vuBars = vuBars.drop(1) + pulse
                }
            }
        }
        platterAngularVelocity = 0f
    }

    // 写信正文自动防抖落盘
    LaunchedEffect(storyDraft, activeRecord.id) {
        if (storyDraft == activeRecord.note) return@LaunchedEffect
        delay(550L)
        isStorySaving = true
        onSaveRecord(activeRecord.copy(note = storyDraft))
        delay(450L)
        isStorySaving = false
    }

    BackHandler {
        when {
            isJournalEditing -> isJournalEditing = false
            isFlippedToBack -> {
                isFlippedToBack = false
                tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.TICK, volume = 0.72f)
            }
            else -> onBack()
        }
    }

    val flipRotationY by animateFloatAsState(
        targetValue = if (isFlippedToBack) 180f else 0f,
        animationSpec = spring(
            dampingRatio = PostcardFlipAndCassetteContract.FLIP_SPRING_DAMPING,
            stiffness = PostcardFlipAndCassetteContract.FLIP_SPRING_STIFFNESS,
        ),
        label = "fomzDetail3dFlip",
    )
    val flipRenderState = PostcardFlipAndCassetteContract.computeFlipRenderState(
        rotationYDeg = flipRotationY,
        reduceMotion = motionPolicy.useInstantDeckSnap,
    )

    val goldTint = FomzLetterDetailContract.GOLD_ACCENT

    Box(modifier = modifier.fillMaxSize()) {
        // 1. 深邃哑光暗房炭黑底色 (#141414 + 极细微哑光颗粒)
        PbrFomzDarkroomBackground()

        // 2. 顶部轻盈暗房操作栏（正面态显示返回 / 页码 / 翻面 / 更多；背面态由卡内金黄顶栏接管）
        if (!flipRenderState.isBackVisible) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = statusBarTopDp + 12.dp, start = 18.dp, end = 18.dp)
                    .zIndex(20f),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = {
                                tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.72f)
                                if (isJournalEditing) isJournalEditing = false else onBack()
                            },
                        )
                        .padding(vertical = 6.dp, horizontal = 4.dp)
                        .semantics {
                            contentDescription = if (isJournalEditing) "完成手账涂鸦" else "返回画册首页"
                        },
                ) {
                    Icon(
                        imageVector = if (isJournalEditing) MuseumVectorIcons.Check else MuseumVectorIcons.Back,
                        contentDescription = null,
                        tint = goldTint,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = if (isJournalEditing) "完成" else "像诉",
                        color = goldTint,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.04.em,
                    )
                    if (!isJournalEditing) {
                        Spacer(modifier = Modifier.width(2.dp))
                        Icon(
                            imageVector = MuseumVectorIcons.MiniCamera,
                            contentDescription = null,
                            tint = goldTint,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }

                if (totalExhibitCount > 1 && !isJournalEditing) {
                    Text(
                        text = "%02d / %02d".format(exhibitPagerState.currentPage + 1, safeRecords.size),
                        color = Color(0xFFB5B2AC).copy(alpha = 0.82f),
                        fontSize = 11.5.sp,
                        fontFamily = LifeFonts.TechMono,
                        letterSpacing = 0.08.em,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // 正面快速翻面写信按钮
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .semantics { contentDescription = "翻面写信与留声" }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button,
                                onClick = {
                                    tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.CLICK, volume = 0.78f)
                                    isJournalEditing = false
                                    isFlippedToBack = true
                                },
                            ),
                    ) {
                        Icon(
                            imageVector = MuseumVectorIcons.FlipCard,
                            contentDescription = null,
                            tint = goldTint,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    Box {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(36.dp)
                                .semantics { contentDescription = "更多操作菜单" }
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Button,
                                    onClick = { isFrontMoreMenuOpen = true },
                                ),
                        ) {
                            Icon(
                                imageVector = MuseumVectorIcons.MoreCircle,
                                contentDescription = null,
                                tint = goldTint,
                                modifier = Modifier.size(20.dp),
                            )
                        }

                        DropdownMenu(
                            expanded = isFrontMoreMenuOpen,
                            onDismissRequest = { isFrontMoreMenuOpen = false },
                            modifier = Modifier.background(Color(0xFF222224)),
                        ) {
                            DropdownMenuItem(
                                text = { Text("分享明信片", color = Color(0xFFF4F1EA), fontSize = 13.5.sp) },
                                onClick = {
                                    isFrontMoreMenuOpen = false
                                    sharePostcardNow()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("保存到系统相册", color = Color(0xFFF4F1EA), fontSize = 13.5.sp) },
                                onClick = {
                                    isFrontMoreMenuOpen = false
                                    exportToGalleryNow()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("手账涂鸦", color = Color(0xFFF4F1EA), fontSize = 13.5.sp) },
                                onClick = {
                                    isFrontMoreMenuOpen = false
                                    isJournalEditing = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("删除照片", color = Color(0xFFE07A68), fontSize = 13.5.sp) },
                                onClick = {
                                    isFrontMoreMenuOpen = false
                                    tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.8f)
                                    onDeleteRecord(activeRecord)
                                },
                            )
                        }
                    }
                }
            }
        }

        // 3. 中央展品与 3D 翻面写信舞台（支持 HorizontalPager 左右滑动切换相邻照片）
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    top = statusBarTopDp + if (flipRenderState.isBackVisible) 26.dp else 64.dp,
                    bottom = navBarBottomDp + if (isJournalEditing) 118.dp else 118.dp,
                    start = 16.dp,
                    end = 16.dp,
                ),
        ) {
            HorizontalPager(
                state = exhibitPagerState,
                userScrollEnabled = !isFlippedToBack && !isJournalEditing && safeRecords.size > 1,
                beyondViewportPageCount = 1,
                modifier = Modifier.fillMaxSize(),
            ) { pageIndex ->
                val pageRecord = safeRecords.getOrNull(pageIndex) ?: activeRecord
                val isCurrentPage = pageIndex == exhibitPagerState.currentPage
                val pageStyle = remember(pageRecord.matTheme) {
                    FomzCardStyle.resolveForRecord(pageRecord)
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val rotY = if (isCurrentPage) flipRotationY else 0f
                            val scale = if (isCurrentPage) flipRenderState.liftScale else 1f
                            rotationY = rotY
                            scaleX = scale
                            scaleY = scale
                            cameraDistance = PostcardFlipAndCassetteContract.CAMERA_DISTANCE_FACTOR * density.density
                            clip = false
                        },
                ) {
                    if (!isCurrentPage || !flipRenderState.isBackVisible) {
                        // 正面展品视图：按所选 5 种 Fomz 风格实时渲染高清照片相框
                        FomzFrontPhotoExhibitCard(
                            record = pageRecord,
                            cardStyle = pageStyle,
                            storyPreview = if (isCurrentPage) storyDraft else pageRecord.note,
                            journalDocument = if (isCurrentPage && !isJournalEditing) journalDoc else null,
                            isJournalEditing = isCurrentPage && isJournalEditing,
                            journalUiState = journalUiState,
                            renderTier = craftRenderBudget.tier,
                            onStrokeCommitted = { stroke ->
                                undoStack = (undoStack + journalDoc).takeLast(24)
                                redoStack = emptyList()
                                val updated = journalDoc.copy(strokes = journalDoc.strokes + stroke)
                                journalDoc = updated
                                scope.launch { PaperJournalStorage.saveDocumentAsync(context, updated) }
                            },
                            onTapToFlip = {
                                if (!isJournalEditing && isCurrentPage) {
                                    tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.CLICK, volume = 0.78f)
                                    isFlippedToBack = true
                                }
                            },
                        )
                    } else {
                        // 背面写信卡片（镜像校正 180°，完全端正居中呈现真实 Fomz App 写信界面）
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    rotationY = 180f
                                    clip = false
                                },
                        ) {
                            FomzLetterBackCard(
                                record = activeRecord,
                                cardStyle = activeStyle,
                                storyDraft = storyDraft,
                                isStorySaving = isStorySaving,
                                onStoryChanged = { storyDraft = it },
                                cassettePhase = cassettePhase,
                                reelAngleDeg = platterAngleDeg,
                                platterAngularVelocity = platterAngularVelocity,
                                vuBars = vuBars,
                                elapsedMs = elapsedMs,
                                totalDurationMs = totalDurationMs,
                                hasVoiceMemo = hasVoiceMemo,
                                onToggleRecord = {
                                    if (cassettePhase == CassetteDeckPhase.RECORDING) {
                                        val file = audioController.stopRecording(commit = true)
                                        val recordedMs = elapsedMs.coerceAtLeast(500L)
                                        hasVoiceMemo = file != null && file.exists()
                                        if (hasVoiceMemo) {
                                            totalDurationMs = recordedMs
                                            cassettePhase = CassetteDeckPhase.IDLE_RECORDED
                                        } else {
                                            cassettePhase = CassetteDeckPhase.IDLE_EMPTY
                                        }
                                        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.8f)
                                    } else {
                                        if (cassettePhase == CassetteDeckPhase.PLAYING) {
                                            audioController.stopPlayback()
                                        }
                                        if (audioController.hasRecordAudioPermission()) {
                                            startRecordingNow()
                                        } else {
                                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    }
                                },
                                onTogglePlayPause = {
                                    if (cassettePhase == CassetteDeckPhase.RECORDING) return@FomzLetterBackCard
                                    if (!hasVoiceMemo) {
                                        showToast("轻触红色键录下此刻声音")
                                        return@FomzLetterBackCard
                                    }
                                    if (cassettePhase == CassetteDeckPhase.PLAYING) {
                                        audioController.pausePlayback()
                                        cassettePhase = CassetteDeckPhase.PAUSED
                                        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.TICK, volume = 0.72f)
                                    } else {
                                        val started = audioController.startOrResumePlayback(
                                            photoId = activeRecord.id,
                                            onCompletion = {
                                                cassettePhase = CassetteDeckPhase.IDLE_RECORDED
                                                elapsedMs = 0L
                                            },
                                            onError = {
                                                cassettePhase = CassetteDeckPhase.IDLE_RECORDED
                                                showToast("播放语音失败")
                                            },
                                        )
                                        if (started) {
                                            cassettePhase = CassetteDeckPhase.PLAYING
                                            tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.78f)
                                        }
                                    }
                                },
                                onReRecordOrDeleteVoice = {
                                    when (cassettePhase) {
                                        CassetteDeckPhase.RECORDING -> {
                                            audioController.stopRecording(commit = true)
                                            hasVoiceMemo = VoiceMemoStorage.hasVoiceMemoSync(context, activeRecord.id)
                                            cassettePhase = if (hasVoiceMemo) {
                                                CassetteDeckPhase.IDLE_RECORDED
                                            } else {
                                                CassetteDeckPhase.IDLE_EMPTY
                                            }
                                        }
                                        CassetteDeckPhase.PLAYING, CassetteDeckPhase.PAUSED -> {
                                            audioController.stopPlayback()
                                            elapsedMs = 0L
                                            cassettePhase = CassetteDeckPhase.IDLE_RECORDED
                                        }
                                        else -> {
                                            if (hasVoiceMemo) {
                                                scope.launch { VoiceMemoStorage.deleteVoiceMemo(context, activeRecord.id) }
                                                hasVoiceMemo = false
                                                totalDurationMs = 0L
                                                elapsedMs = 0L
                                                cassettePhase = CassetteDeckPhase.IDLE_EMPTY
                                                showToast("已清空语音留声")
                                            }
                                        }
                                    }
                                    tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.TICK, volume = 0.75f)
                                },
                                onScrubPlaybackDeltaMs = { deltaMs ->
                                    if (hasVoiceMemo && totalDurationMs > 0L) {
                                        val nextMs = (elapsedMs + deltaMs).coerceIn(0L, totalDurationMs)
                                        if (audioController.seekToPositionMs(nextMs)) {
                                            elapsedMs = nextMs
                                        }
                                        platterAngleDeg = (platterAngleDeg + deltaMs * 0.06f) % 360f
                                    }
                                },
                                renderTier = craftRenderBudget.tier,
                                onBackToGrid = {
                                    tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.72f)
                                    onBack()
                                },
                                onFlipToFront = {
                                    tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.CLICK, volume = 0.78f)
                                    isFlippedToBack = false
                                },
                                onCycleCardStyle = {
                                    selectCardStyle(activeStyle.next())
                                },
                                onOpenJournalDoodle = {
                                    tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.72f)
                                    isFlippedToBack = false
                                    isJournalEditing = true
                                },
                                onSaveToGallery = { exportToGalleryNow() },
                                onSharePhoto = { sharePostcardNow() },
                                onDeleteExhibit = {
                                    tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.8f)
                                    onDeleteRecord(activeRecord)
                                },
                            )
                        }
                    }
                }
            }
        }

        // 4. 屏幕最底部：手账画笔工具盘（涂鸦态）或 1:1 复刻 Fomz 底排 5 枚圆角风格缩略图条
        if (isJournalEditing) {
            PaperToolTray(
                uiState = journalUiState,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                hasStrokes = journalDoc.hasJournalContent,
                tactile = tactile,
                onSelectTool = { tool -> journalUiState = journalUiState.copy(activeTool = tool) },
                onSelectInk = { idx -> journalUiState = journalUiState.copy(selectedInkIndex = idx) },
                onUndo = {
                    val prev = undoStack.lastOrNull() ?: return@PaperToolTray
                    redoStack = (redoStack + journalDoc).takeLast(24)
                    undoStack = undoStack.dropLast(1)
                    journalDoc = prev
                    scope.launch { PaperJournalStorage.saveDocumentAsync(context, prev) }
                },
                onRedo = {
                    val next = redoStack.lastOrNull() ?: return@PaperToolTray
                    undoStack = (undoStack + journalDoc).takeLast(24)
                    redoStack = redoStack.dropLast(1)
                    journalDoc = next
                    scope.launch { PaperJournalStorage.saveDocumentAsync(context, next) }
                },
                onClearAll = {
                    undoStack = (undoStack + journalDoc).takeLast(24)
                    redoStack = emptyList()
                    val cleared = PaperJournalDocument(photoId = activeRecord.id)
                    journalDoc = cleared
                    scope.launch { PaperJournalStorage.saveDocumentAsync(context, cleared) }
                },
                onCollapseTray = { isJournalEditing = false },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = navBarBottomDp + 10.dp)
                    .zIndex(30f),
            )
        } else {
            FomzBottomStyleThumbnailStrip(
                selectedStyle = activeStyle,
                onSelectStyle = { style -> selectCardStyle(style) },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(
                        start = 16.dp,
                        end = 16.dp,
                        bottom = navBarBottomDp + 16.dp,
                    )
                    .zIndex(20f),
            )
        }

        // 5. 暗房轻提示胶囊
        if (!toastMessage.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = navBarBottomDp + 108.dp)
                    .zIndex(50f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xEE2B2723))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(
                    text = toastMessage.orEmpty(),
                    color = Color(0xFFF8F3EA),
                    fontSize = 12.5.sp,
                )
            }
        }
    }
}

/**
 * 详情页正面高清展品相框：实时响应底部 5 种 Fomz 相框/纸品风格，点击即可 3D 翻面写信与留声。
 */
@Composable
private fun FomzFrontPhotoExhibitCard(
    record: MemoryRecord,
    cardStyle: FomzCardStyle,
    storyPreview: String,
    journalDocument: PaperJournalDocument?,
    isJournalEditing: Boolean,
    journalUiState: PaperJournalUiState,
    renderTier: CraftRenderTier,
    onStrokeCommitted: (com.lifecamera.app.ui.journal.PaperStroke) -> Unit,
    onTapToFlip: () -> Unit,
) {
    val context = LocalContext.current
    val decodePx = LifeCameraApplication.activeCacheBudget.maxDisplayDecodePx
    val request = remember(record.photoPath, decodePx) {
        ImageRequest.Builder(context)
            .data(File(record.photoPath))
            .size(decodePx)
            .precision(Precision.INEXACT)
            .crossfade(false)
            .build()
    }
    val cardShape = RoundedCornerShape(14.dp)
    val frameBgColor = when (cardStyle) {
        FomzCardStyle.FILM_STRIP -> Color(0xFF1A1A1C)
        FomzCardStyle.POLAROID -> Color(0xFFFFFFFF)
        FomzCardStyle.BLUSH_DREAM -> Color(0xFFFFF5F8)
        FomzCardStyle.POSTCARD -> Color(0xFFFFFCF6)
        FomzCardStyle.MAGAZINE_STORY -> Color(0xFFFAFBFD)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth(0.88f)
            .aspectRatio(0.78f)
            .shadow(
                elevation = 22.dp,
                shape = cardShape,
                ambientColor = Color.Black.copy(alpha = 0.60f),
                spotColor = Color.Black.copy(alpha = 0.72f),
            )
            .clip(cardShape)
            .background(frameBgColor)
            .then(
                if (cardStyle == FomzCardStyle.BLUSH_DREAM) {
                    Modifier.background(
                        Brush.radialGradient(
                            0.0f to Color(0xFFFFB7C8).copy(alpha = 0.42f),
                            0.85f to Color(0xFFFFECF1).copy(alpha = 0.25f),
                            1.0f to Color(0xFFFFFFFF),
                        ),
                    )
                } else {
                    Modifier
                },
            )
            .clickable(
                enabled = !isJournalEditing,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onTapToFlip,
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = if (cardStyle == FomzCardStyle.FILM_STRIP) 10.dp else 14.dp,
                    end = if (cardStyle == FomzCardStyle.FILM_STRIP) 10.dp else 14.dp,
                    top = if (cardStyle == FomzCardStyle.FILM_STRIP) 20.dp else 14.dp,
                    bottom = if (cardStyle == FomzCardStyle.POLAROID) 48.dp else 26.dp,
                ),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(if (cardStyle == FomzCardStyle.FILM_STRIP) 2.dp else 4.dp))
                    .background(Color(0xFF1F1E1D)),
            ) {
                AsyncImage(
                    model = request,
                    contentDescription = "照片正面展品，轻触翻面写信与留声",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                if (journalDocument != null && journalDocument.hasJournalContent) {
                    PaperJournalReadOnlyOverlay(
                        document = journalDocument,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                if (isJournalEditing) {
                    PaperJournalCanvasOverlay(
                        strokes = journalDocument?.strokes.orEmpty(),
                        activeTool = journalUiState.activeTool,
                        activeInkColorArgb = journalUiState.activeInk.argb,
                        isDrawingEnabled = true,
                        stickers = journalDocument?.stickers.orEmpty(),
                        textNotes = journalDocument?.textNotes.orEmpty(),
                        renderTier = renderTier,
                        onStrokeCommitted = onStrokeCommitted,
                        modifier = Modifier.matchParentSize(),
                    )
                }
            }
        }

        // 底部相纸风格细微落款
        val footerText = remember(storyPreview, record.timestampMillis, cardStyle) {
            val firstLine = storyPreview.lineSequence().firstOrNull { it.isNotBlank() }?.trim()
            firstLine ?: "${FomzLetterDetailContract.formatLetterDate(record.timestampMillis)}  ·  ${cardStyle.filmImprintName}"
        }
        Text(
            text = footerText,
            color = if (cardStyle == FomzCardStyle.FILM_STRIP) {
                Color(0xFFD4A843).copy(alpha = 0.85f)
            } else {
                Color(0xFF7B7772)
            },
            fontSize = 10.5.sp,
            fontFamily = LifeFonts.TechMono,
            letterSpacing = 0.06.em,
            maxLines = 1,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 18.dp, vertical = if (cardStyle == FomzCardStyle.POLAROID) 16.dp else 7.dp),
        )
    }
}

/**
 * 屏幕最底部 5 枚圆角风格缩略图条（1:1 复刻 `fomz_08_photo_back_letter.jpg` 底排 5 卡）：
 * 1. 经典黑色胶片边、2. 经典拍立得白框、3. 梦幻腮红粉渐层、4. 复古邮戳明信片、5. 极简 `story` 白卡。
 */
@Composable
private fun FomzBottomStyleThumbnailStrip(
    selectedStyle: FomzCardStyle,
    onSelectStyle: (FomzCardStyle) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier,
    ) {
        for (style in FomzCardStyle.entries) {
            val isSelected = style == selectedStyle
            val scale by animateFloatAsState(
                targetValue = if (isSelected) 1.06f else 0.96f,
                animationSpec = spring(
                    dampingRatio = 0.78f,
                    stiffness = Spring.StiffnessMedium,
                ),
                label = "fomzStyleThumbScale",
            )
            val thumbShape = RoundedCornerShape(10.dp)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .aspectRatio(180f / 224f)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .clip(thumbShape)
                    .then(
                        if (isSelected) {
                            Modifier.border(
                                width = 2.dp,
                                color = FomzLetterDetailContract.GOLD_ACCENT,
                                shape = thumbShape,
                            )
                        } else {
                            Modifier.border(
                                width = 0.8.dp,
                                color = Color.White.copy(alpha = 0.14f),
                                shape = thumbShape,
                            )
                        },
                    )
                    .semantics {
                        contentDescription = style.displayName
                        selected = isSelected
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.RadioButton,
                        onClick = { onSelectStyle(style) },
                    ),
            ) {
                Image(
                    painter = painterResource(id = style.thumbnailRes),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
