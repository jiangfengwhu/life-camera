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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.content.FileProvider
import com.lifecamera.app.R
import com.lifecamera.app.audio.CassetteAudioController
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.PaperJournalStorage
import com.lifecamera.app.data.PhotoExifContract
import com.lifecamera.app.data.PhotoExifSnapshot
import com.lifecamera.app.data.PhotoRarity
import com.lifecamera.app.data.PhotoStorage
import com.lifecamera.app.data.VoiceMemoStorage
import com.lifecamera.app.ui.accessibility.ReducedMotionAdaptationSpec
import com.lifecamera.app.ui.accessibility.ReducedMotionPolicy
import com.lifecamera.app.ui.detail.CassetteDeckPhase
import com.lifecamera.app.ui.detail.EditorialShareCardRenderer
import com.lifecamera.app.ui.detail.PostcardFlipAndCassetteContract
import com.lifecamera.app.ui.journal.PaperBrushTool
import com.lifecamera.app.ui.journal.PaperJournalCanvasOverlay
import com.lifecamera.app.ui.journal.PaperJournalDocument
import com.lifecamera.app.ui.journal.PaperJournalUiState
import com.lifecamera.app.ui.journal.PaperToolTray
import com.lifecamera.app.ui.layout.SafeAreaInsetsDp
import com.lifecamera.app.ui.perf.CraftRenderBudget
import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.perf.ThermalAndBatteryCraftContract
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

/**
 * 实体相片载体材质主题（与持久化 `frameStyle` / `matTheme` 严格兼容）：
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
 * 全新洁净架构详情页（100% 离线 3D PBR 分层资产 + 3D 翻面明信片 + TP-7 留声机 + 零 Canvas 拟物）：
 * - 背景：`PbrStudioDeskBackground` 自然光洞石摄影棚桌面；
 * - 3D 透视翻面（`cameraDistance = 16f * density`，弹性 0° ↔ 180° 精准 90° 无缝切换）：
 *   - 正面：`MuseumArtworkFrame` 实体相卡 + 60fps 实时陀螺仪流光 + 右下角 3D PBR 圆形翻面键；
 *   - 背面：`PostcardBackSurface` 重磅棉麻明信片手写信纸 + 内嵌 TP-7 阳极氧化铝录音机（60fps 转盘 + 手指搓盘 seek）；
 * - 底部三颗 3D PBR 实体材质色票圆粒实时切换拍立得 / 亚克力 / 釉面陶瓷载体；
 * - 支持手账涂鸦叠加模式（`PaperJournalCanvasOverlay` + `PaperToolTray`）、保存相册、分享与删除。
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
    val safeArea = remember(statusBarTopDp, navBarBottomDp) {
        SafeAreaInsetsDp(
            topDp = statusBarTopDp.value,
            bottomDp = navBarBottomDp.value,
            startDp = 0f,
            endDp = 0f,
        )
    }

    var isFlippedToBack by remember(record.id) { mutableStateOf(false) }
    var isJournalEditing by remember(record.id) { mutableStateOf(false) }
    var storyDraft by remember(record.id) { mutableStateOf(record.note) }
    var isStorySaving by remember(record.id) { mutableStateOf(false) }
    var isExportingToGallery by remember(record.id) { mutableStateOf(false) }
    var isPreparingShare by remember(record.id) { mutableStateOf(false) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    val currentMatTheme = remember(record.frameStyle, record.matTheme, frameStyle) {
        ExhibitMatTheme.resolveForRecord(record, frameStyle)
    }
    val resolvedRarity = remember(record.rating) {
        record.rating?.resolvedRarity() ?: PhotoRarity.COMMON
    }

    // EXIF 快照（预留轻量展示）
    val exifSnapshot: PhotoExifSnapshot? = null

    // 手账文档状态
    val journalRevision by PaperJournalStorage.journalRevision.collectAsState()
    var journalDoc by remember(record.id, journalRevision) {
        mutableStateOf(PaperJournalStorage.peekCachedDocument(record.id) ?: PaperJournalDocument(photoId = record.id))
    }
    LaunchedEffect(record.id) {
        journalDoc = PaperJournalStorage.loadDocumentCached(context, record.id)
    }
    var journalUiState by remember { mutableStateOf(PaperJournalUiState()) }
    var undoStack by remember(record.id) { mutableStateOf<List<PaperJournalDocument>>(emptyList()) }
    var redoStack by remember(record.id) { mutableStateOf<List<PaperJournalDocument>>(emptyList()) }

    // TP-7 语音留声控制器与 60fps 物理转盘驱动
    val audioController = remember(context) { CassetteAudioController(context) }
    var hasVoiceMemo by remember(record.id) {
        mutableStateOf(VoiceMemoStorage.hasVoiceMemoSync(context, record.id))
    }
    var cassettePhase by remember(record.id) {
        mutableStateOf(if (hasVoiceMemo) CassetteDeckPhase.IDLE_RECORDED else CassetteDeckPhase.IDLE_EMPTY)
    }
    var platterAngleDeg by remember(record.id) { mutableFloatStateOf(0f) }
    var platterAngularVelocity by remember(record.id) { mutableFloatStateOf(0f) }
    var elapsedMs by remember(record.id) { mutableLongStateOf(0L) }
    var totalDurationMs by remember(record.id) { mutableLongStateOf(0L) }
    var vuBars by remember(record.id) { mutableStateOf(List(14) { 0.12f }) }
    var recordStartElapsedMs by remember(record.id) { mutableLongStateOf(0L) }

    fun showToast(msg: String) {
        toastMessage = msg
        scope.launch {
            delay(2200L)
            if (toastMessage == msg) toastMessage = null
        }
    }

    fun startPlaybackIfAvailable() {
        if (cassettePhase == CassetteDeckPhase.RECORDING || !hasVoiceMemo) return
        if (cassettePhase == CassetteDeckPhase.PLAYING) return
        val started = audioController.startOrResumePlayback(
            photoId = record.id,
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
        }
    }

    fun startRecordingNow() {
        if (!audioController.hasMicrophoneHardware()) {
            showToast("当前设备不支持录音")
            return
        }
        val started = audioController.startRecording(record.id)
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

    // 切图或退出时安全释放录音/播放器
    DisposableEffect(record.id) {
        onDispose {
            audioController.stopAndReleaseAll(commitActiveRecording = true)
        }
    }

    // 60fps 黑胶唱盘扭矩惯性驱动（650ms 启动加速至 33.3 RPM + 900ms 停止惯性滑行）与电平表更新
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
                    // 启动扭矩曲线：初段扭矩强劲、末段柔顺收敛至 33.3 RPM
                    val step = (spinUpAccel * dtSec * (0.55f + 0.9f * (remaining / targetVel))).coerceAtLeast(spinUpAccel * 0.25f * dtSec)
                    (platterAngularVelocity + step).coerceAtMost(targetVel)
                } else {
                    // 停止惯性滑行：900ms 阻尼衰减至静止
                    val ratio = (platterAngularVelocity / PostcardFlipAndCassetteContract.VINYL_33_RPM_DEG_PER_SEC).coerceIn(0f, 1f)
                    val decelStep = (coastDownDecel * dtSec * (0.45f + 0.95f * ratio)).coerceAtLeast(coastDownDecel * 0.22f * dtSec)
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
                    val pulse = (0.25f + 0.55f * kotlin.math.abs(kotlin.math.sin(platterAngleDeg * 0.08f)))
                    vuBars = vuBars.drop(1) + pulse
                }
            }
        }
        platterAngularVelocity = 0f
    }

    // 文案自动防抖落盘
    LaunchedEffect(storyDraft, record.id) {
        if (storyDraft == record.note) return@LaunchedEffect
        delay(550L)
        isStorySaving = true
        onSaveRecord(record.copy(note = storyDraft))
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
        label = "detailCard3dFlip",
    )
    val flipRenderState = PostcardFlipAndCassetteContract.computeFlipRenderState(
        rotationYDeg = flipRotationY,
        reduceMotion = motionPolicy.useInstantDeckSnap,
    )
    val midFlipProgress = 1f - abs(flipRotationY.coerceIn(0f, 180f) - 90f) / 90f

    val currentIndexInList = remember(records, record.id) {
        records.indexOfFirst { it.id == record.id }.coerceAtLeast(0)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(currentIndexInList, records.size, isFlippedToBack, isJournalEditing) {
                if (isFlippedToBack || isJournalEditing || records.size <= 1) return@pointerInput
                var accumDx = 0f
                detectHorizontalDragGestures(
                    onDragStart = { accumDx = 0f },
                    onHorizontalDrag = { _, dragAmount -> accumDx += dragAmount },
                    onDragEnd = {
                        val threshold = 110f
                        if (accumDx < -threshold && currentIndexInList < records.lastIndex) {
                            tactile.haptic(HapticCue.TICK)
                            onNavigateExhibit(currentIndexInList + 1)
                        } else if (accumDx > threshold && currentIndexInList > 0) {
                            tactile.haptic(HapticCue.TICK)
                            onNavigateExhibit(currentIndexInList - 1)
                        }
                    },
                )
            },
    ) {
        // 1. 全屏自然光洞石摄影棚桌面背景
        PbrStudioDeskBackground(alpha = 1f)

        // 2. 顶部 3D PBR 圆形实体操作栏（纤细 1.5dp 定制矢量图标 + 杂志风等宽页码 01 / 06）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = statusBarTopDp + 10.dp, start = 18.dp, end = 18.dp)
                .zIndex(20f),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PbrCircleActionButton(
                onClick = {
                    tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.72f)
                    if (isJournalEditing) {
                        isJournalEditing = false
                    } else {
                        onBack()
                    }
                },
                contentDescription = if (isJournalEditing) "完成手账编辑" else "返回相册桌面",
                size = 44.dp,
            ) {
                Icon(
                    imageVector = if (isJournalEditing) MuseumVectorIcons.Check else MuseumVectorIcons.Back,
                    contentDescription = null,
                    tint = Color(0xFF3A342C),
                    modifier = Modifier.size(20.dp),
                )
            }

            if (totalExhibitCount > 1) {
                Text(
                    text = "%02d / %02d".format(exhibitNumber, totalExhibitCount),
                    color = Color(0xFF5A5147).copy(alpha = 0.84f),
                    fontSize = 12.sp,
                    fontFamily = LifeFonts.TechMono,
                    letterSpacing = 0.08.em,
                    fontWeight = FontWeight.Medium,
                )
            }

            PbrCircleActionButton(
                onClick = {
                    tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.72f)
                    if (isFlippedToBack) isFlippedToBack = false
                    isJournalEditing = !isJournalEditing
                },
                contentDescription = if (isJournalEditing) "退出手账涂鸦" else "在照片上涂鸦手账",
                size = 44.dp,
                isActive = isJournalEditing,
            ) {
                Icon(
                    imageVector = MuseumVectorIcons.Doodle,
                    contentDescription = null,
                    tint = Color(0xFF3A342C),
                    modifier = Modifier.size(19.dp),
                )
            }
        }

        // 3. 中央 3D 翻面实体相卡 / 净版棉麻明信片 + TP-7 录音机（视觉光学重心微提 1.5% + 正反等高锚点对齐 + Z 轴微抬 + 90° 纸芯侧边与微扫光）
        BoxWithConstraints(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    top = statusBarTopDp + 64.dp,
                    bottom = navBarBottomDp + if (isJournalEditing) 118.dp else 88.dp,
                    start = 18.dp,
                    end = 18.dp,
                ),
        ) {
            val opticalCenterLiftY = -maxHeight * 0.015f
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        translationY = opticalCenterLiftY.toPx()
                        rotationY = flipRotationY
                        scaleX = flipRenderState.liftScale
                        scaleY = flipRenderState.liftScale
                        cameraDistance = PostcardFlipAndCassetteContract.CAMERA_DISTANCE_FACTOR * density.density
                        clip = false
                    },
            ) {
                if (!flipRenderState.isBackVisible) {
                    // 正面：纯净无遮挡实体相卡展示 + 拍立得宽下巴内部「左字右徽」（左下日期/首行文案，右下暖金黑胶微雕铭牌）
                    BoxWithConstraints(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(ArtworkFrameProportions.CARRIER_ASPECT_RATIO),
                    ) {
                        val cardW = maxWidth
                        val cardH = maxHeight
                        val bodyRect = PbrAssetLayoutSpec.CARRIER_CARD_BODY
                        val bodyLeftMarginDp = cardW * bodyRect.left
                        val bodyRightMarginDp = cardW * (1f - bodyRect.right)
                        val bodyBottomMarginDp = cardH * (1f - bodyRect.bottom)
                        val storyFirstLine = remember(storyDraft) {
                            storyDraft.lineSequence().firstOrNull { it.isNotBlank() }?.trim()
                        }
                        val frontChinCaption = remember(storyFirstLine, record.timestampMillis) {
                            storyFirstLine ?: PostcardFlipAndCassetteContract.formatPostmarkDate(record.timestampMillis)
                        }

                        MuseumArtworkFrame(
                            record = record,
                            frameStyle = frameStyle,
                            tiltXProvider = tiltXProvider,
                            tiltYProvider = tiltYProvider,
                            renderTier = craftRenderBudget.tier,
                            journalDocument = if (isJournalEditing) null else journalDoc,
                            sharedTransitionScope = sharedTransitionScope,
                            animatedVisibilityScope = animatedVisibilityScope,
                            matThemeOverride = currentMatTheme,
                            modifier = Modifier.fillMaxSize(),
                        )

                        if (!isJournalEditing) {
                            // 宽下巴左下角：复古等宽拍摄日期或明信片首行文案（左字右徽视觉平衡）
                            Text(
                                text = frontChinCaption,
                                color = Color(0xFF6E665D),
                                fontSize = if (storyFirstLine != null) 11.5.sp else 11.sp,
                                fontFamily = if (storyFirstLine != null) LifeFonts.DisplaySerif else LifeFonts.TechMono,
                                letterSpacing = if (storyFirstLine != null) 0.02.em else 0.08.em,
                                fontWeight = if (storyFirstLine != null) FontWeight.Normal else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(
                                        start = bodyLeftMarginDp + 16.dp,
                                        bottom = bodyBottomMarginDp + 16.dp,
                                    )
                                    .widthIn(max = cardW * 0.56f),
                            )
                        }

                        if (hasVoiceMemo && !isJournalEditing) {
                            // 宽下巴右下角：暖金拉丝微雕黑胶小铭牌（点击直接翻面播放）
                            PolaroidVoiceVinylBadge(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(
                                        end = bodyRightMarginDp + 15.dp,
                                        bottom = bodyBottomMarginDp + 15.dp,
                                    ),
                                onClick = {
                                    tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.CLICK, volume = 0.78f)
                                    isFlippedToBack = true
                                    startPlaybackIfAvailable()
                                },
                            )
                        }

                        if (isJournalEditing) {
                            val activeInkArgb = journalUiState.activeInk.argb
                            PaperJournalCanvasOverlay(
                                strokes = journalDoc.strokes,
                                activeTool = journalUiState.activeTool,
                                activeInkColorArgb = activeInkArgb,
                                isDrawingEnabled = true,
                                stickers = journalDoc.stickers,
                                textNotes = journalDoc.textNotes,
                                onStrokeCommitted = { stroke ->
                                    undoStack = (undoStack + journalDoc).takeLast(24)
                                    redoStack = emptyList()
                                    val updated = journalDoc.copy(strokes = journalDoc.strokes + stroke)
                                    journalDoc = updated
                                    scope.launch { PaperJournalStorage.saveDocumentAsync(context, updated) }
                                },
                                modifier = Modifier.matchParentSize(),
                            )
                        }
                    }
                } else {
                    // 背面：镜像校正 180° 的重磅棉麻明信片 + TP-7 阳极氧化铝留声机
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                rotationY = 180f
                                clip = false
                            },
                    ) {
                        PostcardBackSurface(
                            record = record,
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
                                if (cassettePhase == CassetteDeckPhase.RECORDING) return@PostcardBackSurface
                                if (!hasVoiceMemo) {
                                    showToast("轻触红色键录下此刻声音")
                                    return@PostcardBackSurface
                                }
                                if (cassettePhase == CassetteDeckPhase.PLAYING) {
                                    audioController.pausePlayback()
                                    cassettePhase = CassetteDeckPhase.PAUSED
                                    tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.TICK, volume = 0.72f)
                                } else {
                                    val started = audioController.startOrResumePlayback(
                                        photoId = record.id,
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
                                        hasVoiceMemo = VoiceMemoStorage.hasVoiceMemoSync(context, record.id)
                                        cassettePhase = if (hasVoiceMemo) CassetteDeckPhase.IDLE_RECORDED else CassetteDeckPhase.IDLE_EMPTY
                                    }
                                    CassetteDeckPhase.PLAYING, CassetteDeckPhase.PAUSED -> {
                                        audioController.stopPlayback()
                                        elapsedMs = 0L
                                        cassettePhase = CassetteDeckPhase.IDLE_RECORDED
                                    }
                                    else -> {
                                        if (hasVoiceMemo) {
                                            scope.launch { VoiceMemoStorage.deleteVoiceMemo(context, record.id) }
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
                            exifSnapshot = exifSnapshot,
                            resolvedRarity = resolvedRarity,
                            currentMatTheme = currentMatTheme,
                            hasJournalContent = journalDoc.hasJournalContent,
                            hasDeleteAction = true,
                            isExportingToGallery = isExportingToGallery,
                            isPreparingShare = isPreparingShare,
                            safeArea = safeArea,
                            renderTier = craftRenderBudget.tier,
                            onFlipToFront = {
                                tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.CLICK, volume = 0.78f)
                                isFlippedToBack = false
                            },
                            onOpenLegacyJournal = {
                                tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.72f)
                                isFlippedToBack = false
                                isJournalEditing = true
                            },
                            onSelectMatTheme = { theme ->
                                tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.78f)
                                onSaveRecord(
                                    record.copy(
                                        frameStyle = theme.frameStyle.name,
                                        matTheme = theme.key,
                                    ),
                                )
                            },
                            onSaveToGallery = {
                                if (isExportingToGallery) return@PostcardBackSurface
                                isExportingToGallery = true
                                scope.launch {
                                    val outcome = PhotoStorage.exportPhotoToSystemGallery(
                                        context = context,
                                        sourcePath = record.photoPath,
                                        recordId = record.id,
                                        capturedAtMillis = record.timestampMillis,
                                    )
                                    isExportingToGallery = false
                                    val msg = when (outcome) {
                                        is com.lifecamera.app.data.PhotoExportOutcome.SavedToGallery -> "已保存到系统相册"
                                        is com.lifecamera.app.data.PhotoExportOutcome.ShareReady -> "已准备好分享"
                                        is com.lifecamera.app.data.PhotoExportOutcome.Failed -> outcome.userMessage
                                    }
                                    showToast(msg)
                                }
                            },
                            onSharePhoto = {
                                if (isPreparingShare) return@PostcardBackSurface
                                isPreparingShare = true
                                scope.launch {
                                    val cardFile = EditorialShareCardRenderer.renderAndCacheShareCard(
                                        context = context,
                                        photoPath = record.photoPath,
                                        recordId = record.id,
                                        title = storyDraft.ifBlank { null },
                                        timestampMillis = record.timestampMillis,
                                        frameStyle = currentMatTheme.frameStyle,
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
                            },
                            onDeleteExhibit = {
                                tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.8f)
                                onDeleteRecord(record)
                            },
                        )
                    }
                }

                // 75°~105° 侧切区：暖白厚纸芯（2dp）与约 10% 暖白边缘高光扫面（specular sheen）精准联动
                val distFrom90Deg = abs(flipRotationY.coerceIn(0f, 180f) - 90f)
                val crestZoneProgress = ((15f - distFrom90Deg) / 15f).coerceIn(0f, 1f)
                if (crestZoneProgress > 0.01f) {
                    val edgeAlignment = if (flipRotationY <= 90f) Alignment.CenterEnd else Alignment.CenterStart
                    Box(
                        modifier = Modifier
                            .align(edgeAlignment)
                            .padding(vertical = 22.dp, horizontal = 22.dp)
                            .width(2.dp)
                            .fillMaxHeight(0.88f)
                            .graphicsLayer { alpha = crestZoneProgress }
                            .clip(RoundedCornerShape(1.dp))
                            .background(Color(0xFFF6F1E7))
                            .border(0.5.dp, Color(0xFFD6CCBC).copy(alpha = 0.72f), RoundedCornerShape(1.dp)),
                    )
                    // 约 10% 暖白边缘高光扫面（specular sheen），随过顶角度平滑横扫
                    val sheenAlpha = crestZoneProgress * 0.105f
                    val sweepBias = ((flipRotationY.coerceIn(75f, 105f) - 75f) / 30f).coerceIn(0f, 1f)
                    val bandCenter = (0.32f + sweepBias * 0.36f).coerceIn(0.20f, 0.80f)
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .padding(horizontal = 24.dp, vertical = 20.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                Brush.linearGradient(
                                    0.0f to Color.Transparent,
                                    (bandCenter - 0.18f).coerceAtLeast(0.05f) to Color(0xFFFFFDF8).copy(alpha = sheenAlpha * 0.75f),
                                    bandCenter to Color(0xFFFFFEFA).copy(alpha = sheenAlpha),
                                    (bandCenter + 0.18f).coerceAtMost(0.95f) to Color(0xFFFFFDF8).copy(alpha = sheenAlpha * 0.75f),
                                    1.0f to Color.Transparent,
                                ),
                            ),
                    )
                }
            }
        }

        // 4. 底部统一单层暖奶白悬浮底栏（正面与背面共用，翻面平滑联动不硬切）或手账画笔工具盘（涂鸦态）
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
                    val cleared = PaperJournalDocument(photoId = record.id)
                    journalDoc = cleared
                    scope.launch { PaperJournalStorage.saveDocumentAsync(context, cleared) }
                },
                onCollapseTray = { isJournalEditing = false },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = navBarBottomDp + 8.dp)
                    .zIndex(30f),
            )
        } else {
            // 单层暖奶白喷砂陶瓷悬浮胶囊底座（pbr_detail_dock_base + 5 枚浅下陷键槽微凹陶瓷键帽）
            val barFlipScale = 1f - 0.025f * midFlipProgress
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = navBarBottomDp + 8.dp)
                    .zIndex(20f)
                    .width(276.dp)
                    .height(68.dp)
                    .graphicsLayer {
                        scaleX = barFlipScale
                        scaleY = barFlipScale
                        clip = false
                    },
            ) {
                Image(
                    painter = painterResource(id = R.drawable.pbr_detail_dock_base),
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize(),
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                // 1. 翻转正反面
                val hasStoryOrVoice = storyDraft.isNotBlank() || hasVoiceMemo
                DetailFloatingBarAction(
                    icon = MuseumVectorIcons.FlipCard,
                    tint = Color(0xFF3A342C),
                    contentDescription = when {
                        isFlippedToBack -> "翻回照片正面"
                        hasStoryOrVoice -> "翻面查看明信片信件与留声机"
                        else -> "翻面写信与留声"
                    },
                    isActive = isFlippedToBack,
                    showBadgeDot = hasStoryOrVoice && !isFlippedToBack,
                    onClick = {
                        tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.CLICK, volume = 0.78f)
                        isFlippedToBack = !isFlippedToBack
                    },
                )

                // 2. 切换画框材质（精致画框矢量图标，点击循环切换拍立得 / 亚克力 / 釉面陶瓷）
                DetailFloatingBarAction(
                    icon = MuseumVectorIcons.FrameMaterial,
                    tint = Color(0xFF3A342C),
                    contentDescription = "切换相框材质（当前：${currentMatTheme.materialLabel}）",
                    onClick = {
                        val allThemes = ExhibitMatTheme.entries
                        val nextTheme = allThemes[(allThemes.indexOf(currentMatTheme) + 1) % allThemes.size]
                        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.78f)
                        onSaveRecord(
                            record.copy(
                                frameStyle = nextTheme.frameStyle.name,
                                matTheme = nextTheme.key,
                            ),
                        )
                        showToast("已切换至${nextTheme.displayLabel}")
                    },
                )

                // 3. 保存到系统相册
                DetailFloatingBarAction(
                    icon = MuseumVectorIcons.SaveDownload,
                    tint = Color(0xFF3A342C),
                    contentDescription = "保存到系统相册",
                    enabled = !isExportingToGallery,
                    onClick = {
                        if (isExportingToGallery) return@DetailFloatingBarAction
                        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.75f)
                        isExportingToGallery = true
                        scope.launch {
                            val outcome = PhotoStorage.exportPhotoToSystemGallery(
                                context = context,
                                sourcePath = record.photoPath,
                                recordId = record.id,
                                capturedAtMillis = record.timestampMillis,
                            )
                            isExportingToGallery = false
                            val msg = when (outcome) {
                                is com.lifecamera.app.data.PhotoExportOutcome.SavedToGallery -> "已保存到系统相册"
                                is com.lifecamera.app.data.PhotoExportOutcome.ShareReady -> "已准备好分享"
                                is com.lifecamera.app.data.PhotoExportOutcome.Failed -> outcome.userMessage
                            }
                            showToast(msg)
                        }
                    },
                )

                // 4. 分享明信片
                DetailFloatingBarAction(
                    icon = MuseumVectorIcons.Share,
                    tint = Color(0xFF3A342C),
                    contentDescription = "分享明信片",
                    enabled = !isPreparingShare,
                    onClick = {
                        if (isPreparingShare) return@DetailFloatingBarAction
                        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.75f)
                        isPreparingShare = true
                        scope.launch {
                            val cardFile = EditorialShareCardRenderer.renderAndCacheShareCard(
                                context = context,
                                photoPath = record.photoPath,
                                recordId = record.id,
                                title = storyDraft.ifBlank { null },
                                timestampMillis = record.timestampMillis,
                                frameStyle = currentMatTheme.frameStyle,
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
                    },
                )

                // 5. 删除照片（克制低明度陶土砖红 #A66358）
                DetailFloatingBarAction(
                    icon = MuseumVectorIcons.Delete,
                    tint = Color(0xFFA66358),
                    contentDescription = "删除照片",
                    onClick = {
                        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.80f)
                        onDeleteRecord(record)
                    },
                )
                }
            }
        }

        // 5. 轻提示胶囊
        if (!toastMessage.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = navBarBottomDp + 76.dp)
                    .zIndex(50f)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xEE2B2723))
                    .padding(horizontal = 16.dp, vertical = 9.dp),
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
 * 详情页单层暖雾陶瓷悬浮 Dock 无框轻盈按钮：
 * - 未激活态直接由单层暖雾陶瓷磨砂胶囊承载 1.5dp 无框线性图标（彻底取消双圆环嵌套）；
 * - 仅在按压态或背面锁定态呈现极浅温润内凹暖沙圆槽（`pbr_dock_key_down`）并伴随微幅下沉触感。
 */
@Composable
private fun DetailFloatingBarAction(
    icon: ImageVector,
    tint: Color,
    contentDescription: String,
    onClick: () -> Unit,
    isActive: Boolean = false,
    showBadgeDot: Boolean = false,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressedOrActive = isPressed || isActive
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.93f else 1f,
        animationSpec = spring(
            dampingRatio = 0.78f,
            stiffness = Spring.StiffnessHigh,
        ),
        label = "detailFloatingActionScale",
    )
    val wellAlpha by animateFloatAsState(
        targetValue = if (pressedOrActive) 1f else 0f,
        animationSpec = spring(
            dampingRatio = 0.84f,
            stiffness = 420f,
        ),
        label = "detailFloatingWellAlpha",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(44.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
                alpha = if (enabled) 1f else 0.44f
                clip = false
            }
            .semantics {
                this.contentDescription = contentDescription
                this.selected = isActive
            }
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        if (wellAlpha > 0.01f) {
            Image(
                painter = painterResource(id = R.drawable.pbr_dock_key_down),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = wellAlpha },
            )
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(22.dp)
                .graphicsLayer {
                    translationY = if (pressedOrActive) 1.0.dp.toPx() else 0f
                },
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(19.dp),
            )
            if (showBadgeDot) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(5.5.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFB85242)),
                )
            }
        }
    }
}
