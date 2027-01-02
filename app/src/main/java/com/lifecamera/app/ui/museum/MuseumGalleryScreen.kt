package com.lifecamera.app.ui.museum

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader
import android.os.Build
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.Disposable
import coil.request.ImageRequest
import coil.size.Precision
import com.lifecamera.app.LifeCameraApplication
import com.lifecamera.app.R
import com.lifecamera.app.audio.CassetteAudioController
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
import com.lifecamera.app.ui.theme.ContrastTypographyContract
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.hypot
import kotlin.random.Random

/**
 * 首页长按状态铭牌盲抽会话避重状态：
 * 跨详情页往返持久化上一次抽中的明信片 ID，避免连续两次抽到同一张旧回忆。
 */
internal object SerendipityDrawState {
    @Volatile
    var lastSerendipityRecordId: String? = null

    internal fun resetForTests() {
        lastSerendipityRecordId = null
    }
}

/**
 * 首页 3D 书架「长按有声明信片 · 原位偷听」动作类型与自动收声原因（纯 Kotlin 契约，支持 JVM 独立单测）。
 */
internal enum class RackInlineVoiceActionKind {
    IGNORE,
    START_OR_SWITCH,
    STOP,
}

internal data class RackInlineVoiceAction(
    val kind: RackInlineVoiceActionKind,
    val targetRecordId: String? = null,
    val voiceMemoPath: String? = null,
)

internal enum class RackInlineVoiceStopReason {
    USER_TOGGLE_STOP,
    RACK_DRAG_OR_ROTATE,
    OPEN_POSTCARD_DETAIL,
    OPEN_CAMERA_OR_ALBUM,
    PLAYBACK_COMPLETED,
    PLAYBACK_ERROR,
    LIFECYCLE_BACKGROUND_OR_DISPOSE,
    RECORD_REMOVED_OR_INVALID,
}

internal data class RackInlineVoicePreviewState(
    val playingRecordId: String? = null,
) {
    val isPlaying: Boolean
        get() = playingRecordId != null

    fun isPlayingRecord(recordId: String?): Boolean =
        recordId != null && playingRecordId == recordId

    fun onPlaybackStarted(recordId: String): RackInlineVoicePreviewState =
        copy(playingRecordId = recordId)

    fun onStopped(reason: RackInlineVoiceStopReason): RackInlineVoicePreviewState =
        if (playingRecordId == null) this else IDLE

    companion object {
        val IDLE: RackInlineVoicePreviewState = RackInlineVoicePreviewState(playingRecordId = null)
    }
}

/**
 * 决策长按 3D 书架明信片槽位后的原位偷听动作：
 * - 无有效语音（`voiceMemoPath.isNullOrBlank()`）返回 `IGNORE`；
 * - 长按当前正在原位试听的同一张卡片返回 `STOP`；
 * - 长按另一张有声明信片或空闲态长按有声卡返回 `START_OR_SWITCH`。
 */
internal fun resolveRackLongPressVoiceAction(
    currentPlayingRecordId: String?,
    targetRecord: MemoryRecord?,
): RackInlineVoiceAction {
    val voicePath = targetRecord?.voiceMemoPath?.trim().orEmpty()
    if (targetRecord == null || voicePath.isEmpty()) {
        return RackInlineVoiceAction(kind = RackInlineVoiceActionKind.IGNORE)
    }
    return if (currentPlayingRecordId == targetRecord.id) {
        RackInlineVoiceAction(
            kind = RackInlineVoiceActionKind.STOP,
            targetRecordId = targetRecord.id,
        )
    } else {
        RackInlineVoiceAction(
            kind = RackInlineVoiceActionKind.START_OR_SWITCH,
            targetRecordId = targetRecord.id,
            voiceMemoPath = voicePath,
        )
    }
}

/**
 * 判断外部覆盖层/相机/相册抽屉进入时是否需要立即自动收声防串音。
 */
internal fun shouldAutoStopRackInlineVoice(
    cameraRevealProgress: Float = 0f,
    albumDrawerFraction: Float = 0f,
    pullDownOffsetYPx: Float = 0f,
    dimAmount: Float = 0f,
): Boolean {
    val safeCamera = if (cameraRevealProgress.isFinite()) cameraRevealProgress else 0f
    val safeAlbum = if (albumDrawerFraction.isFinite()) albumDrawerFraction else 0f
    val safePullDown = if (pullDownOffsetYPx.isFinite()) pullDownOffsetYPx else 0f
    val safeDim = if (dimAmount.isFinite()) dimAmount else 0f
    return safeCamera > 0.01f || safeAlbum > 0.01f || safePullDown > 4f || safeDim > 0.01f
}

/**
 * 纯 Kotlin 可测加权盲抽旧回忆契约：
 * - `records.size < 2` 返回 `null`（空架或仅 1 张时不误触盲抽）；
 * - 优先过滤 `lastPickedId`（若过滤后仍有候选）避免连续抽重；
 * - 权重规则：基础权重 `1`；含有效语音留声（`voiceMemoPath` 非空）额外 `+3`；
 *   含背面故事文案（`note` 非空）额外 `+2`；兼有留声与故事权重最高（`6`）。
 */
internal fun pickWeightedSerendipityRecord(
    records: List<MemoryRecord>,
    lastPickedId: String? = null,
    random: Random = Random.Default,
): MemoryRecord? {
    if (records.size < 2) return null
    val candidates = if (lastPickedId != null) {
        records.filter { it.id != lastPickedId }.ifEmpty { records }
    } else {
        records
    }
    val weights = IntArray(candidates.size) { index ->
        val record = candidates[index]
        var weight = 1
        if (!record.voiceMemoPath.isNullOrBlank()) weight += 3
        if (record.note.isNotBlank()) weight += 2
        weight
    }
    val totalWeight = weights.sum()
    if (totalWeight <= 0) return candidates.firstOrNull()
    var ticket = random.nextInt(totalWeight)
    for (index in candidates.indices) {
        ticket -= weights[index]
        if (ticket < 0) return candidates[index]
    }
    return candidates.last()
}

/**
 * 首页一次性「翻面留声」微引导持久化标记：
 * 用户任意一次点击明信片或翻至明信片背面后永久写入，永不重复打扰。
 */
internal object PostcardFlipGuidePrefs {
    private const val PREFS_NAME = "xiangsu_postcard_guide"
    private const val KEY_HAS_FLIPPED_POSTCARD_BACK = "has_flipped_postcard_back"

    fun hasFlippedPostcardBack(context: Context): Boolean {
        return runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_HAS_FLIPPED_POSTCARD_BACK, false)
        }.getOrDefault(false)
    }

    fun markFlippedPostcardBack(context: Context) {
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_HAS_FLIPPED_POSTCARD_BACK, true)
                .apply()
        }
    }

    internal fun resetForTests(context: Context) {
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .apply()
        }
    }
}

/**
 * 首页顶栏状态铭牌双阶交互动作类型（轻按旋转 90° 切面 vs 长按盲抽旧回忆）。
 */
internal enum class HeaderPlaqueAction {
    ROTATE_FACE_90,
    SERENDIPITY_DRAW,
}

/**
 * 顶栏状态铭牌双阶机械声学反馈配置（纯 Kotlin 数据契约）。
 */
internal data class HeaderPlaqueAcousticCue(
    val sound: MechanicalSound,
    val haptic: HapticCue,
    val volume: Float,
)

/**
 * 顶栏状态铭牌物理下沉键程与双阶机械声学契约：
 * - 单击旋转 90° 切面：轻按拨盘切面（`DIAL_TICK + CLICK @ 0.46f`）；
 * - 长按盲抽旧回忆：长按重扣盲抽（`DIAL_TICK + CONFIRM @ 0.78f`）。
 */
internal object HeaderPlaqueAcousticContract {
    const val PRESS_SINK_MAX_DP: Float = 1.2f
    const val PRESS_SINK_FULL_SCALE: Float = 0.96f
    const val ROTATE_FACE_90_VOLUME: Float = 0.46f
    const val SERENDIPITY_DRAW_VOLUME: Float = 0.78f

    fun cueFor(action: HeaderPlaqueAction): HeaderPlaqueAcousticCue = when (action) {
        HeaderPlaqueAction.ROTATE_FACE_90 -> HeaderPlaqueAcousticCue(
            sound = MechanicalSound.DIAL_TICK,
            haptic = HapticCue.CLICK,
            volume = ROTATE_FACE_90_VOLUME,
        )
        HeaderPlaqueAction.SERENDIPITY_DRAW -> HeaderPlaqueAcousticCue(
            sound = MechanicalSound.DIAL_TICK,
            haptic = HapticCue.CONFIRM,
            volume = SERENDIPITY_DRAW_VOLUME,
        )
    }
}

/**
 * 计算顶栏拉丝金属状态铭牌在按压缩放下的物理下沉键程（dp）：
 * - `scale = 1.0f` 时为 `0f` dp；
 * - `scale` 降至 `0.96f` 及以下时平滑下沉至 `1.2f` dp 并钳位防过冲；
 * - 系统减弱动效开启（`reducedMotion = true`）或非法非有限数值严格返回 `0f` dp。
 */
internal fun computeHeaderPlaquePressSinkDp(
    scale: Float,
    reducedMotion: Boolean = false,
): Float {
    if (reducedMotion || !scale.isFinite()) return 0f
    val span = 1f - HeaderPlaqueAcousticContract.PRESS_SINK_FULL_SCALE
    val progress = ((1f - scale) / span).coerceIn(0f, 1f)
    return progress * HeaderPlaqueAcousticContract.PRESS_SINK_MAX_DP
}

/**
 * 首页底部一次性引导提示条「拉丝铭牌 PBR 化」工业材质契约（与顶栏状态铭牌同源 `pbr_badge_brushed_plaque` 上下呼应）：
 * - 复用 `R.drawable.pbr_badge_brushed_plaque` 拉丝底纹并施加克制透明度（`0.62f`），在暖硫酸纸底色之上呈现细腻拉丝金属质感且不抢 3D 书架主体焦点；
 * - 统一应用 `0.5.dp` 顶亮 `#FFFFFF @ 0.42f` → 底暗 `#6E5A44 @ 0.16f` 方向性微倒角与柔和暖棕接触底影。
 */
internal object HomeGuidePlaqueMaterialSpec {
    const val CORNER_RADIUS_DP: Float = 12f
    const val BASE_VELLUM_ARGB: Long = 0xFFF4ECE0L
    const val BASE_VELLUM_ALPHA: Float = 0.72f
    const val PBR_TEXTURE_ALPHA: Float = 0.62f
    const val PBR_BLEED_SCALE_X: Float = 1.08f
    const val PBR_BLEED_SCALE_Y: Float = 1.36f
    const val BEVEL_BORDER_WIDTH_DP: Float = 0.5f
    const val BEVEL_TOP_HIGHLIGHT_ARGB: Long = 0xFFFFFFFFL
    const val BEVEL_TOP_HIGHLIGHT_ALPHA: Float = 0.42f
    const val BEVEL_BOTTOM_SHADOW_ARGB: Long = 0xFF6E5A44L
    const val BEVEL_BOTTOM_SHADOW_ALPHA: Float = 0.16f
    const val SHADOW_ELEVATION_DP: Float = 5f
    const val SHADOW_AMBIENT_ARGB: Long = 0xFF3E2D1DL
    const val SHADOW_AMBIENT_ALPHA: Float = 0.16f
    const val SHADOW_SPOT_ARGB: Long = 0xFF2B1C10L
    const val SHADOW_SPOT_ALPHA: Float = 0.24f
    const val TEXT_INK_ARGB: Long = 0xFF3A2D22L
    const val TEXT_INK_ALPHA: Float = 0.90f
}

/**
 * 首页底部上滑相机拉环微条釉面微高光与柔和暖棕接触底影契约（保持 `Pico Cam` 暖陶土色系不变）：
 * - 主体维持 `28.dp × 3.5.dp` 暖陶土红微胶囊，外包裹 `56.dp × 32.dp` 透明易触热区；
 * - 补齐 `0.5.dp` 暖陶土釉面方向性微高光（顶亮 `#FFF6EC @ 0.46f` → 底暗 `#7A2E1A @ 0.24f`）与克制暖棕接触底影。
 */
internal object HomeCameraHandleGlazeSpec {
    const val WIDTH_DP: Float = 28f
    const val HEIGHT_DP: Float = 3.5f
    const val CORNER_RADIUS_DP: Float = 1.75f
    const val BASE_TERRACOTTA_ARGB: Long = 0xFFC84336L
    const val BASE_TERRACOTTA_ALPHA: Float = 0.66f
    const val GLAZE_BORDER_WIDTH_DP: Float = 0.5f
    const val GLAZE_TOP_HIGHLIGHT_ARGB: Long = 0xFFFFF6ECL
    const val GLAZE_TOP_HIGHLIGHT_ALPHA: Float = 0.46f
    const val GLAZE_BOTTOM_SHADOW_ARGB: Long = 0xFF7A2E1AL
    const val GLAZE_BOTTOM_SHADOW_ALPHA: Float = 0.24f
    const val SHADOW_ELEVATION_DP: Float = 3f
    const val SHADOW_AMBIENT_ARGB: Long = 0xFF4A2A1AL
    const val SHADOW_AMBIENT_ALPHA: Float = 0.22f
    const val SHADOW_SPOT_ARGB: Long = 0xFF3A1D11L
    const val SHADOW_SPOT_ALPHA: Float = 0.28f
}

/**
 * 首页与详情页共享刊头 `PostcardRackEditorialHeader` 活版字体与基线契约（纯 Kotlin，支持 JVM 独立单测）：
 * - 眉标 `PHOTO MEMORIES · XIANGSU` 与下方状态铭牌、`NO.00 / NO.01` 编码大一统为 `LifeFonts.TechMono`
 *   （`9.5.sp`、`letterSpacing = 1.9.sp`、`tnum`、`includeFontPadding = false`、`maxLines = 1`）；
 * - 主标题「明信片架」（`LifeFonts.DisplaySerif 30.sp`）补齐 `includeFontPadding = false` 与 `maxLines = 1`，
 *   消除上下冗余行框留白并微收眉标与主标视觉间距至 `3.dp`。
 */
internal object GalleryEditorialHeaderSpec {
    const val EYEBROW_TEXT: String = "PHOTO MEMORIES · XIANGSU"
    val EYEBROW_FONT_FAMILY: FontFamily = LifeFonts.TechMono
    const val EYEBROW_FONT_SIZE_SP: Float = 9.5f
    const val EYEBROW_LETTER_SPACING_SP: Float = 1.9f
    const val EYEBROW_FONT_FEATURE_SETTINGS: String = "tnum"
    const val EYEBROW_INCLUDE_FONT_PADDING: Boolean = false
    const val EYEBROW_MAX_LINES: Int = 1
    const val EYEBROW_COLOR_ARGB: Long = 0xFF5B4636L
    const val EYEBROW_ALPHA: Float = 0.88f

    const val EYEBROW_TO_TITLE_GAP_DP: Float = 3f

    const val TITLE_TEXT: String = "明信片架"
    val TITLE_FONT_FAMILY: FontFamily = LifeFonts.DisplaySerif
    const val TITLE_FONT_SIZE_SP: Float = 30f
    const val TITLE_LINE_HEIGHT_SP: Float = 35f
    const val TITLE_LETTER_SPACING_SP: Float = 1.2f
    const val TITLE_INCLUDE_FONT_PADDING: Boolean = false
    const val TITLE_MAX_LINES: Int = 1
    const val TITLE_COLOR_ARGB: Long = 0xFF1A1410L

    const val TITLE_TO_CAPSULE_GAP_DP: Float = 8f
}

/**
 * 终极收官首页第一眼主画布排版契约（纯 Kotlin 零 Android 依赖，支持 JVM 独立单测）：
 * - 固化首页底部首用引导铭牌（`"轻点明信片，翻到背面写信留声"`）与首页共享刊头状态铭牌（`statusCapsuleText`）
 *   的等宽数字（`tnum`）、光学基线（`includeFontPadding = false`）、严格单行防折行省略与 `>= 8.dp` 顶栏左右防撞间距；
 * - 复用 `ContrastTypographyContract.computeContrastRatio` 锁定两处拉丝金属铭牌文本与底色满足 WCAG 2.1 AA（`>= 4.5:1`）。
 */
internal object HomeGalleryEditorialFinishContract {
    const val TABULAR_NUMERALS_FEATURE: String = "tnum"
    const val INCLUDE_FONT_PADDING: Boolean = false
    const val SINGLE_LINE_MAX_LINES: Int = 1
    const val SINGLE_LINE_SOFT_WRAP: Boolean = false
    val SINGLE_LINE_OVERFLOW: TextOverflow = TextOverflow.Ellipsis

    /** 顶栏左侧刊头列与右侧操作区之间的最小呼吸防撞间距（dp） */
    const val HEADER_COLLISION_GAP_DP: Float = 8f

    /** WCAG 2.1 AA 正文最低对比度门槛（4.5:1） */
    const val MIN_WCAG_AA_CONTRAST_RATIO: Double = ContrastTypographyContract.WCAG_AA_NORMAL_TEXT_MIN

    // 底部首用引导铭牌排版与对比度令牌
    const val GUIDE_PLAQUE_TEXT: String = "轻点明信片，翻到背面写信留声"
    const val GUIDE_PLAQUE_FONT_SIZE_SP: Float = 11f
    const val GUIDE_PLAQUE_LETTER_SPACING_SP: Float = 0.4f
    const val GUIDE_PLAQUE_HORIZONTAL_PADDING_DP: Float = 14f
    const val GUIDE_PLAQUE_VERTICAL_PADDING_DP: Float = 6f
    const val GUIDE_PLAQUE_OUTER_HORIZONTAL_MARGIN_DP: Float = 24f

    /** 底部引导铭牌文字前景色（`#3A2D22 @ 0.90f` -> `0xE63A2D22`） */
    const val GUIDE_PLAQUE_TEXT_ARGB: Int = 0xE63A2D22.toInt()

    /** 拉丝香槟金属/暖硫酸纸铭牌参考底色（`#E8DEC9`，对应 `pbr_badge_brushed_plaque` 与 `#F4ECE0` 叠加后最暗参考面） */
    const val GUIDE_PLAQUE_SURFACE_REF_ARGB: Int = 0xFFE8DEC9.toInt()

    // 共享刊头顶栏状态铭牌排版与对比度令牌
    const val HEADER_STATUS_FONT_SIZE_SP: Float = 11.5f
    const val HEADER_STATUS_LETTER_SPACING_SP: Float = 0.3f
    const val HEADER_STATUS_TEXT_ARGB: Int = 0xFF241C16.toInt()
    const val HEADER_STATUS_SURFACE_REF_ARGB: Int = 0xFFE8DEC9.toInt()

    fun guidePlaqueContrastRatio(): Double = ContrastTypographyContract.computeContrastRatio(
        foregroundArgb = GUIDE_PLAQUE_TEXT_ARGB,
        backgroundArgb = GUIDE_PLAQUE_SURFACE_REF_ARGB,
    )

    fun headerStatusContrastRatio(): Double = ContrastTypographyContract.computeContrastRatio(
        foregroundArgb = HEADER_STATUS_TEXT_ARGB,
        backgroundArgb = HEADER_STATUS_SURFACE_REF_ARGB,
    )

    fun meetsWcagAa(foregroundArgb: Int, backgroundArgb: Int): Boolean =
        ContrastTypographyContract.computeContrastRatio(
            foregroundArgb = foregroundArgb,
            backgroundArgb = backgroundArgb,
        ) >= MIN_WCAG_AA_CONTRAST_RATIO
}

/**
 * 首页瞬态操作与预警浮标阳极黑曜石材质与日韩编辑部排版契约（对齐 R58 `DetailToastPlaqueSpec`）：
 * - 暖黑曜石底 `#1E1A16 @ 0.94f` + `0.6.dp` 顶暖象牙微光/底深炭渐变微倒角 + 柔和暖棕阴影；
 * - 文本统一 `includeFontPadding = false`、`letterSpacing = 0.4.sp`、`FontWeight.Medium` 与 `tnum`；
 * - 可撤销删除浮标在「已移除」与暖陶土「撤回」间嵌入 `0.5.dp × 12.dp` 暖象牙 `#FFFDF9 @ 0.22f` 竖分隔线。
 */
internal object GalleryObsidianCapsuleSpec {
    const val CORNER_RADIUS_DP: Float = 999f
    const val BACKGROUND_ARGB: Long = 0xFF1E1A16L
    const val BACKGROUND_ALPHA: Float = 0.94f
    val BACKGROUND_COLOR: Color = Color(BACKGROUND_ARGB).copy(alpha = BACKGROUND_ALPHA)

    const val BEVEL_STROKE_WIDTH_DP: Float = 0.6f
    const val BEVEL_TOP_ARGB: Long = 0xFFFFF6E8L
    const val BEVEL_TOP_ALPHA: Float = 0.24f
    val BEVEL_TOP_COLOR: Color = Color(BEVEL_TOP_ARGB).copy(alpha = BEVEL_TOP_ALPHA)
    const val BEVEL_BOTTOM_ARGB: Long = 0xFF000000L
    const val BEVEL_BOTTOM_ALPHA: Float = 0.42f
    val BEVEL_BOTTOM_COLOR: Color = Color(BEVEL_BOTTOM_ARGB).copy(alpha = BEVEL_BOTTOM_ALPHA)

    const val SHADOW_ELEVATION_DP: Float = 6f
    const val SHADOW_AMBIENT_ARGB: Long = 0xFF3A281AL
    const val SHADOW_AMBIENT_ALPHA: Float = 0.24f
    val SHADOW_AMBIENT_COLOR: Color = Color(SHADOW_AMBIENT_ARGB).copy(alpha = SHADOW_AMBIENT_ALPHA)
    const val SHADOW_SPOT_ARGB: Long = 0xFF26180DL
    const val SHADOW_SPOT_ALPHA: Float = 0.30f
    val SHADOW_SPOT_COLOR: Color = Color(SHADOW_SPOT_ARGB).copy(alpha = SHADOW_SPOT_ALPHA)

    const val INCLUDE_FONT_PADDING: Boolean = false
    const val LETTER_SPACING_SP: Float = 0.4f
    const val FONT_FEATURE_SETTINGS: String = "tnum"
    val MESSAGE_FONT_WEIGHT: FontWeight = FontWeight.Medium
    val ACTION_FONT_WEIGHT: FontWeight = FontWeight.SemiBold

    const val UNDO_FONT_SIZE_SP: Float = 13f
    const val STORAGE_FONT_SIZE_SP: Float = 12f
    const val UNDO_MAX_LINES: Int = 1
    const val STORAGE_MAX_LINES: Int = 2

    const val PRIMARY_TEXT_ARGB: Long = 0xFFF7F2E8L
    val PRIMARY_TEXT_COLOR: Color = Color(PRIMARY_TEXT_ARGB)
    const val STORAGE_TEXT_ARGB: Long = 0xFFF8F3EAL
    val STORAGE_TEXT_COLOR: Color = Color(STORAGE_TEXT_ARGB)
    const val UNDO_ACTION_ARGB: Long = 0xFFFF8F73L
    val UNDO_ACTION_COLOR: Color = Color(UNDO_ACTION_ARGB)

    const val DIVIDER_WIDTH_DP: Float = 0.5f
    const val DIVIDER_HEIGHT_DP: Float = 12f
    const val DIVIDER_ARGB: Long = 0xFFFFFDF9L
    const val DIVIDER_ALPHA: Float = 0.22f
    val DIVIDER_COLOR: Color = Color(DIVIDER_ARGB).copy(alpha = DIVIDER_ALPHA)

    const val UNDO_HORIZONTAL_PADDING_DP: Float = 18f
    const val UNDO_VERTICAL_PADDING_DP: Float = 10f
    const val UNDO_CONTENT_SPACING_DP: Float = 10f
    const val STORAGE_HORIZONTAL_PADDING_DP: Float = 16f
    const val STORAGE_VERTICAL_PADDING_DP: Float = 10f
}

/**
 * 首页底部三类浮层（空架 `POST CARD · NO.00` 索引签、可撤销删除黑曜石浮标、低磁盘预警黑曜石浮标）
 * 单槽互斥与纵向智能错层避让解析结果（纯 Kotlin 不可变数据契约）。
 */
internal data class GalleryBottomOverlaySlotLayout(
    val showEmptyRackCard: Boolean,
    val emptyRackCardBottomPaddingDp: Float,
    val showUndoCapsule: Boolean,
    val undoCapsuleBottomPaddingDp: Float,
    val showStorageGuardCapsule: Boolean,
    val storageGuardBottomPaddingDp: Float,
)

/**
 * 首页底部浮层单槽互斥与纵向智能错层避让契约（纯 Kotlin，支持 JVM 独立单测）：
 * - 当删除最后一张明信片且处于 4.5s 撤销窗口（`hasActiveUndoCapsule == true`）时，静默让位隐藏底部
 *   `POST CARD · NO.00` 空架行动卡，彻底根除双卡重影穿插；撤销结束或恢复后无缝复现；
 * - 低磁盘预警浮标根据当前主底槽占位自动纵向错层抬升：
 *   - 与空架索引签并存时抬升至 `navBarBottomDp + 130.dp`（实测空架卡高 ~81.7.dp，360dp 窄屏下与空架卡顶缘严格零叠压且呼吸间距 ≥ 12.dp）；
 *   - 与撤销胶囊并存时抬升至 `navBarBottomDp + 96.dp`（与撤销胶囊顶缘严格零叠压且呼吸间距 ≥ 12.dp）；
 *   - 单独出现时维持默认 `navBarBottomDp + 44.dp`。
 */
internal object GalleryBottomOverlaySlotContract {
    const val EMPTY_RACK_CARD_BOTTOM_PADDING_DP: Float = 34f
    const val UNDO_CAPSULE_BOTTOM_PADDING_DP: Float = 44f
    const val STORAGE_GUARD_DEFAULT_BOTTOM_PADDING_DP: Float = 44f
    const val STORAGE_GUARD_ABOVE_UNDO_BOTTOM_PADDING_DP: Float = 96f
    const val STORAGE_GUARD_ABOVE_EMPTY_CARD_BOTTOM_PADDING_DP: Float = 130f
    const val MIN_VERTICAL_BREATHING_GAP_DP: Float = 12f

    fun shouldShowEmptyRackCard(
        isMemoriesEmpty: Boolean,
        hasActiveUndoCapsule: Boolean,
    ): Boolean = isMemoriesEmpty && !hasActiveUndoCapsule

    fun resolveStorageGuardBottomPaddingDp(
        showEmptyRackCard: Boolean,
        showUndoCapsule: Boolean,
    ): Float = when {
        showEmptyRackCard -> STORAGE_GUARD_ABOVE_EMPTY_CARD_BOTTOM_PADDING_DP
        showUndoCapsule -> STORAGE_GUARD_ABOVE_UNDO_BOTTOM_PADDING_DP
        else -> STORAGE_GUARD_DEFAULT_BOTTOM_PADDING_DP
    }

    fun resolveLayout(
        isMemoriesEmpty: Boolean,
        hasActiveUndoCapsule: Boolean,
        hasStorageWarning: Boolean,
    ): GalleryBottomOverlaySlotLayout {
        val showEmptyRackCard = shouldShowEmptyRackCard(
            isMemoriesEmpty = isMemoriesEmpty,
            hasActiveUndoCapsule = hasActiveUndoCapsule,
        )
        val showUndoCapsule = hasActiveUndoCapsule
        val showStorageGuardCapsule = hasStorageWarning
        val storageGuardBottomPaddingDp = resolveStorageGuardBottomPaddingDp(
            showEmptyRackCard = showEmptyRackCard,
            showUndoCapsule = showUndoCapsule,
        )
        return GalleryBottomOverlaySlotLayout(
            showEmptyRackCard = showEmptyRackCard,
            emptyRackCardBottomPaddingDp = EMPTY_RACK_CARD_BOTTOM_PADDING_DP,
            showUndoCapsule = showUndoCapsule,
            undoCapsuleBottomPaddingDp = UNDO_CAPSULE_BOTTOM_PADDING_DP,
            showStorageGuardCapsule = showStorageGuardCapsule,
            storageGuardBottomPaddingDp = storageGuardBottomPaddingDp,
        )
    }
}

/**
 * 首页与详情页 1:1 共享的编辑衬线抬头组件（像素级复刻 `docs/书架.mp4` 左对齐层次与比例，跨页零跳动）。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PostcardRackEditorialHeader(
    statusCapsuleText: String,
    statusBarTopDp: Dp,
    onStatusCapsuleClick: (() -> Unit)? = null,
    onStatusCapsuleLongClick: (() -> Unit)? = null,
    statusCapsuleA11y: String = statusCapsuleText,
    statusCapsuleLongClickLabel: String? = null,
    statusCapsuleTrailingIcon: ImageVector? = null,
    statusCapsuleClickEnabled: Boolean = true,
    reducedMotion: Boolean = false,
    tactile: TactileEngine? = null,
    trailingAction: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val capsuleShape = RoundedCornerShape(14.dp)
    val capsuleInteractionSource = remember { MutableInteractionSource() }
    val isCapsulePressed by capsuleInteractionSource.collectIsPressedAsState()
    var wasCapsulePressed by remember { mutableStateOf(false) }
    LaunchedEffect(isCapsulePressed) {
        if (isCapsulePressed && !wasCapsulePressed && onStatusCapsuleClick != null && statusCapsuleClickEnabled) {
            tactile?.haptic(HapticCue.TICK)
        }
        wasCapsulePressed = isCapsulePressed
    }
    val capsulePressScaleState = animateFloatAsState(
        targetValue = if (onStatusCapsuleClick != null && statusCapsuleClickEnabled && isCapsulePressed) 0.94f else 1f,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            spring(dampingRatio = 0.72f, stiffness = 900f)
        },
        label = "headerStatusCapsulePressScale",
    )
    val finishContract = HomeGalleryEditorialFinishContract
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(finishContract.HEADER_COLLISION_GAP_DP.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(
                top = statusBarTopDp + 14.dp,
                start = 22.dp,
                end = 22.dp,
            ),
    ) {
        Column(
            horizontalAlignment = Alignment.Start,
            modifier = Modifier.weight(1f),
        ) {
            val headerSpec = GalleryEditorialHeaderSpec
            Text(
                text = headerSpec.EYEBROW_TEXT,
                color = Color(headerSpec.EYEBROW_COLOR_ARGB).copy(alpha = headerSpec.EYEBROW_ALPHA),
                fontSize = headerSpec.EYEBROW_FONT_SIZE_SP.sp,
                fontFamily = headerSpec.EYEBROW_FONT_FAMILY,
                fontWeight = FontWeight.Medium,
                letterSpacing = headerSpec.EYEBROW_LETTER_SPACING_SP.sp,
                maxLines = headerSpec.EYEBROW_MAX_LINES,
                softWrap = finishContract.SINGLE_LINE_SOFT_WRAP,
                overflow = finishContract.SINGLE_LINE_OVERFLOW,
                style = TextStyle(
                    fontFeatureSettings = headerSpec.EYEBROW_FONT_FEATURE_SETTINGS,
                    platformStyle = PlatformTextStyle(includeFontPadding = headerSpec.EYEBROW_INCLUDE_FONT_PADDING),
                ),
            )
            Spacer(modifier = Modifier.height(headerSpec.EYEBROW_TO_TITLE_GAP_DP.dp))
            Text(
                text = headerSpec.TITLE_TEXT,
                color = Color(headerSpec.TITLE_COLOR_ARGB),
                fontSize = headerSpec.TITLE_FONT_SIZE_SP.sp,
                lineHeight = 35.sp,
                fontFamily = LifeFonts.DisplaySerif,
                fontWeight = FontWeight.Normal,
                letterSpacing = headerSpec.TITLE_LETTER_SPACING_SP.sp,
                maxLines = headerSpec.TITLE_MAX_LINES,
                softWrap = finishContract.SINGLE_LINE_SOFT_WRAP,
                overflow = finishContract.SINGLE_LINE_OVERFLOW,
                style = TextStyle(
                    platformStyle = PlatformTextStyle(includeFontPadding = headerSpec.TITLE_INCLUDE_FONT_PADDING),
                ),
            )
            Spacer(modifier = Modifier.height(headerSpec.TITLE_TO_CAPSULE_GAP_DP.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .graphicsLayer {
                        val pressScale = capsulePressScaleState.value
                        scaleX = pressScale
                        scaleY = pressScale
                        translationY = computeHeaderPlaquePressSinkDp(
                            scale = pressScale,
                            reducedMotion = reducedMotion,
                        ).dp.toPx()
                        alpha = if (onStatusCapsuleClick != null && !statusCapsuleClickEnabled) 0.55f else 1f
                    }
                    .height(31.dp)
                    .then(
                        if (onStatusCapsuleClick != null) {
                            Modifier
                                .semantics {
                                    contentDescription = statusCapsuleA11y
                                }
                                .combinedClickable(
                                    enabled = statusCapsuleClickEnabled,
                                    interactionSource = capsuleInteractionSource,
                                    indication = null,
                                    role = Role.Button,
                                    onLongClickLabel = if (onStatusCapsuleLongClick != null) {
                                        statusCapsuleLongClickLabel
                                    } else {
                                        null
                                    },
                                    onLongClick = onStatusCapsuleLongClick,
                                    onClick = onStatusCapsuleClick,
                                )
                        } else {
                            Modifier
                        },
                    ),
            ) {
                // 拉丝香槟金属/微磨砂亚克力物理铭牌 PBR 贴图（替代扁平半透色块，带微倒角亮边与两端微铆钉）
                Image(
                    painter = painterResource(id = R.drawable.pbr_badge_brushed_plaque),
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.matchParentSize(),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.padding(
                        start = 15.dp,
                        end = if (statusCapsuleTrailingIcon != null) 13.dp else 15.dp,
                        top = 2.dp,
                        bottom = 3.dp,
                    ),
                ) {
                    Text(
                        text = statusCapsuleText,
                        style = TextStyle(
                            fontFeatureSettings = "tnum",
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                        color = Color(finishContract.HEADER_STATUS_TEXT_ARGB),
                        fontSize = finishContract.HEADER_STATUS_FONT_SIZE_SP.sp,
                        fontFamily = LifeFonts.TechMono,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = finishContract.HEADER_STATUS_LETTER_SPACING_SP.sp,
                        maxLines = finishContract.SINGLE_LINE_MAX_LINES,
                        softWrap = finishContract.SINGLE_LINE_SOFT_WRAP,
                        overflow = finishContract.SINGLE_LINE_OVERFLOW,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (statusCapsuleTrailingIcon != null) {
                        Icon(
                            imageVector = statusCapsuleTrailingIcon,
                            contentDescription = null,
                            tint = Color(finishContract.HEADER_STATUS_TEXT_ARGB).copy(alpha = 0.76f),
                            modifier = Modifier.size(11.dp).offset(y = 0.5.dp),
                        )
                    }
                }
            }
        }

        if (trailingAction != null) {
            Box(
                modifier = Modifier.padding(top = 14.dp),
            ) {
                trailingAction()
            }
        }
    }
}

/**
 * 1:1 复刻 `docs/书架.mp4` 的暖阳灰泥墙 3D 四面旋转明信片架首页（对外签名与 `MainActivity.kt` 100% 兼容）：
 * - 背景：地中海暖阳斜射灰泥墙（`PbrRackSunlitWallBackground`），顶部 22% 柔和暖奶油柔雾托显深墨衬线抬头；
 * - 主舞台：围绕中央竖直拉丝铬钢圆柱呈正方形棱柱的 3D 四面旋转镀铬金属明信片架（`PostcardRack3D`），
 *   默认 4 面 × 3 层 × 2 列 = 24 格，超过 24 张自动扩展层数并支持上下流畅惯性滚动；
 * - 三者零冲突手势热区架构（`PostcardRackGestureContract`）：
 *   顶部 0%~22% 下拉无条件呼出系统相册抽屉，底部 84%~100% 上滑无条件呼出相机（含二段上拉），
 *   中部 22%~84% 方向锁精确路由左右 360° 旋转、上下滚动与边界接力；
 * - 原位像素针瀑布显影：拍照/批量导入返回时自动旋至目标面并滚至对应层，原地播放 `PhotoDissolveRebuildShader`。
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
    val view = LocalView.current
    val density = LocalDensity.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // 3D 书架「长按有声明信片 · 原位偷听」轻量音频控制器与状态机（复用 CassetteAudioController，安全释放零泄漏）
    val voicePreviewAudioController = remember(context) { CassetteAudioController(context) }
    var inlineVoiceState by remember { mutableStateOf(RackInlineVoicePreviewState.IDLE) }

    fun stopInlineVoicePreview(reason: RackInlineVoiceStopReason) {
        if (inlineVoiceState.isPlaying || voicePreviewAudioController.isPlaying) {
            voicePreviewAudioController.stopPlayback()
            inlineVoiceState = inlineVoiceState.onStopped(reason)
        }
    }

    // 后台/离开页面自动收声并彻底释放音频资源
    DisposableEffect(lifecycleOwner, voicePreviewAudioController) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                stopInlineVoicePreview(RackInlineVoiceStopReason.LIFECYCLE_BACKGROUND_OR_DISPOSE)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            voicePreviewAudioController.stopAndReleaseAll(commitActiveRecording = false)
            inlineVoiceState = RackInlineVoicePreviewState.IDLE
        }
    }

    // 若当前正在原位试听的明信片被移除或语音已清空，立即自动收声
    LaunchedEffect(memories, inlineVoiceState.playingRecordId) {
        val activeId = inlineVoiceState.playingRecordId ?: return@LaunchedEffect
        val stillValid = memories.any { it.id == activeId && !it.voiceMemoPath.isNullOrBlank() }
        if (!stillValid) {
            stopInlineVoicePreview(RackInlineVoiceStopReason.RECORD_REMOVED_OR_INVALID)
        }
    }

    // 下拉打开专业相机、上滑打开 Pico Cam 或打开相册抽屉时立即自动收声防串音
    LaunchedEffect(cameraRevealProgress, albumDrawerFraction) {
        snapshotFlow {
            shouldAutoStopRackInlineVoice(
                cameraRevealProgress = cameraRevealProgress,
                albumDrawerFraction = albumDrawerFraction,
                pullDownOffsetYPx = pullDownOffsetYPxProvider(),
                dimAmount = dimAmountProvider(),
            )
        }.collect { shouldStop ->
            if (shouldStop) {
                stopInlineVoicePreview(RackInlineVoiceStopReason.OPEN_CAMERA_OR_ALBUM)
            }
        }
    }

    // 进入首页确保深色状态栏图标（与顶部暖奶油柔雾背景 100% 协调）
    LaunchedEffect(view) {
        val window = view.context.findGalleryHostActivity()?.window
        window?.let { WindowCompat.getInsetsController(it, view).isAppearanceLightStatusBars = true }
    }

    // 回到首页时清除残留的抽卡槽位占位标记
    LaunchedEffect(Unit) {
        PostcardRackSharedState.clearPullOut()
    }

    // 首页「藏品索引与时间轴」筛选状态与底部暖棉纸抽屉展开进度（Animatable 零重组下沉至 graphicsLayer）
    var archiveFilter by remember { mutableStateOf(GalleryArchiveFilter.ALL) }
    var isTimelineDrawerOpen by remember { mutableStateOf(false) }
    val drawerProgressAnim = remember { Animatable(0f) }

    LaunchedEffect(memories.isEmpty()) {
        if (memories.isEmpty()) {
            archiveFilter = GalleryArchiveFilter.ALL
            isTimelineDrawerOpen = false
        }
    }
    LaunchedEffect(isTimelineDrawerOpen, motionPolicy.isReducedMotion) {
        val target = if (isTimelineDrawerOpen) 1f else 0f
        if (motionPolicy.isReducedMotion) {
            drawerProgressAnim.snapTo(target)
        } else {
            drawerProgressAnim.animateTo(
                targetValue = target,
                animationSpec = spring(dampingRatio = 0.84f, stiffness = 420f),
            )
        }
    }

    val displayedMemories = remember(memories, archiveFilter) {
        GalleryArchiveFilterContract.applyFilter(memories, archiveFilter)
    }

    val safeIndex = if (memories.isEmpty()) 0 else currentIndex.coerceIn(0, memories.lastIndex)
    val tierCount = remember(displayedMemories.size) { PostcardRackContract.computeTierCount(displayedMemories.size) }
    val canScrollVertically = remember(displayedMemories.size) {
        PostcardRackGestureContract.canRackScrollVertically(displayedMemories.size)
    }

    // 3D 架体连续偏航角（度）、纵向滚动偏移（px）与顶部/底部橡皮筋弹性过冲（px）
    val rackYawAnim = remember { Animatable(PostcardRackSharedState.rackYawDegrees) }
    val rackScrollAnim = remember { Animatable(PostcardRackSharedState.rackScrollOffsetPx) }
    val rackOverscrollAnim = remember { Animatable(0f) }
    var isRackScrolling by remember { mutableStateOf(false) }
    var lastTopEdgeReleaseUptimeMs by remember { mutableLongStateOf(0L) }
    var measuredTierStepPx by remember { mutableFloatStateOf(with(density) { 172.dp.toPx() }) }
    val maxScrollPx = PostcardRack3DMetrics.computeMaxScrollOffsetPx(tierCount, measuredTierStepPx)
    // 非 Compose 状态载体：在 snapshotFlow 与手势协程内记录磁吸归正与跨层棘轮边沿状态，60fps/120fps 零重组
    val rackHapticState = remember {
        RackMechanicalHapticState(
            wasYawSettled = PostcardRackContract.computeYawDistanceToNearestSnapDeg(rackYawAnim.value) <
                PostcardRackContract.RACK_SNAP_SETTLE_TOLERANCE_DEG,
        )
    }

    // 通过 snapshotFlow 静默同步跨页共享状态并驱动 90° 磁吸归正与垂直翻层棘轮微触觉，避免每帧触发首页主干重组
    LaunchedEffect(maxScrollPx, canScrollVertically) {
        snapshotFlow {
            Triple(
                rackYawAnim.value,
                rackScrollAnim.value.coerceIn(0f, maxScrollPx),
                measuredTierStepPx,
            )
        }.collect { (yaw, scroll, tierStepPx) ->
            PostcardRackSharedState.rackYawDegrees = yaw
            PostcardRackSharedState.rackScrollOffsetPx = scroll

            val nowMs = SystemClock.uptimeMillis()
            val snapEval = PostcardRackContract.evaluateRackSnapSettleHaptic(
                yawDegrees = yaw,
                wasSettled = rackHapticState.wasYawSettled,
                isUserDraggingYaw = rackHapticState.isUserDraggingYaw,
                nowUptimeMs = nowMs,
                lastHapticUptimeMs = rackHapticState.lastSnapHapticUptimeMs,
            )
            rackHapticState.wasYawSettled = snapEval.isCurrentlySettled
            rackHapticState.lastSnapHapticUptimeMs = snapEval.nextLastHapticUptimeMs
            if (snapEval.shouldTriggerHaptic) {
                tactile.haptic(HapticCue.TICK)
            }

            val tierEval = PostcardRackContract.evaluateRackTierRatchetHaptic(
                scrollOffsetPx = scroll,
                tierStepPx = tierStepPx,
                canScrollVertically = canScrollVertically,
                previousTierIndex = rackHapticState.lastScrollTierIndex,
                nowUptimeMs = nowMs,
                lastHapticUptimeMs = rackHapticState.lastTierHapticUptimeMs,
            )
            rackHapticState.lastScrollTierIndex = if (canScrollVertically) tierEval.currentTierIndex else null
            rackHapticState.lastTierHapticUptimeMs = tierEval.nextLastHapticUptimeMs
            if (tierEval.shouldTriggerHaptic) {
                tactile.haptic(HapticCue.TICK)
            }
        }
    }

    // 筛选条件切换时将纵向滚动归零，确保第一时间呈现匹配的正面藏品
    LaunchedEffect(archiveFilter) {
        if (rackScrollAnim.value > 0f) {
            rackScrollAnim.snapTo(0f)
        }
    }

    // 照片数量缩减时夹紧滚动偏移
    LaunchedEffect(maxScrollPx) {
        if (rackScrollAnim.value > maxScrollPx) {
            rackScrollAnim.snapTo(maxScrollPx)
        }
    }

    // 监控当前朝前的面号变化并触发轻触觉 TICK（derivedStateOf 隔绝 60fps 浮点微变重组）
    val frontSideIndex by remember {
        derivedStateOf { PostcardRackContract.computeFrontSideIndex(rackYawAnim.value) }
    }
    var lastHapticSide by remember { mutableIntStateOf(frontSideIndex) }
    LaunchedEffect(frontSideIndex) {
        if (frontSideIndex != lastHapticSide) {
            lastHapticSide = frontSideIndex
            tactile.haptic(HapticCue.TICK)
            if (displayedMemories.isNotEmpty()) {
                val firstOnSide = PostcardRackContract.photoIndexForSlot(frontSideIndex, 0, 0)
                    .coerceIn(0, displayedMemories.lastIndex)
                val targetId = displayedMemories[firstOnSide].id
                val globalIndex = memories.indexOfFirst { it.id == targetId }
                onCurrentIndexChange(if (globalIndex >= 0) globalIndex else firstOnSide.coerceIn(0, memories.lastIndex))
                onInterruptDevelop?.invoke()
            }
        }
    }

    // 批量导入错峰瀑布显影状态机（65ms 错峰，不改动 MainActivity.kt）
    var knownMemoryIds by remember { mutableStateOf(memories.map { it.id }.toSet()) }
    var activeBatchDevelopIds by remember { mutableStateOf<List<String>>(emptyList()) }
    var batchElapsedMsState by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(memories, developingPhotoIds) {
        val currentIds = memories.map { it.id }
        val newlyAddedIds = currentIds.filter { it !in knownMemoryIds }
        knownMemoryIds = currentIds.toSet()
        val candidateBatch = when {
            developingPhotoIds.isNotEmpty() -> developingPhotoIds
            newlyAddedIds.size > 1 -> newlyAddedIds.take(PostcardRackContract.DEFAULT_CAPACITY)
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
                (activeBatchDevelopIds.size - 1).coerceAtLeast(0).toLong() * PostcardRackContract.BATCH_DEVELOP_STAGGER_MS +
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

    // 拍照或批量导入返回首页时，架体自动柔和旋至最新照片所在的面并滚动至对应层
    val primaryDevelopingId = effectiveDevelopingIds.firstOrNull() ?: developingRecordId
    LaunchedEffect(primaryDevelopingId, memories.size) {
        val targetSlot = PostcardRackContract.findSlotForRecordId(memories, primaryDevelopingId) ?: return@LaunchedEffect
        val targetYaw = PostcardRackContract.computeNearestYawForSide(rackYawAnim.value, targetSlot.sideIndex)
        val targetScroll = ((targetSlot.tierIndex - 1).coerceAtLeast(0) * measuredTierStepPx)
            .coerceIn(0f, maxScrollPx)
        launch {
            rackYawAnim.animateTo(
                targetValue = targetYaw,
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 240f),
            )
        }
        if (canScrollVertically) {
            launch {
                rackScrollAnim.animateTo(
                    targetValue = targetScroll,
                    animationSpec = spring(dampingRatio = 0.84f, stiffness = 260f),
                )
            }
        }
    }

    // 邻近明信片与 480px 缩略图静默预取（500+ 藏品恒定内存预算）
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
        val disposables = ArrayList<Disposable>(prefetchIndices.size + PostcardRackContract.DEFAULT_CAPACITY)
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
            // 同步预热首架 24 张 480px 缩略图，与明信片槽位解码尺寸严格对齐，确保旋转与显影零跳变
            val rackWarmCount = memories.size.coerceAtMost(PostcardRackContract.DEFAULT_CAPACITY)
            for (i in 0 until rackWarmCount) {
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

    // 首页空闲帧静默预热系统相册前 24 张 320px 缩略图进 Coil 内存缓存（与 Pico 相册共享稳定缓存键）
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
            val thumbCacheKey = "pico_album_thumb_320_${photo.contentUri}"
            val req = ImageRequest.Builder(context)
                .data(photo.contentUri)
                .size(320)
                .precision(Precision.INEXACT)
                .memoryCacheKey(thumbCacheKey)
                .diskCacheKey(thumbCacheKey)
                .crossfade(false)
                .build()
            loader.enqueue(req)
        }
    }

    // 一次性「翻面留声」微引导状态：仅在已有照片入架且用户尚未翻面/点开过明信片时轻柔出现约 3.5s 后淡出
    var hasSeenFlipBackGuide by remember {
        mutableStateOf(PostcardFlipGuidePrefs.hasFlippedPostcardBack(context))
    }
    val flipGuideAlphaAnim = remember { Animatable(0f) }
    val shouldShowFlipBackGuide = memories.isNotEmpty() &&
        displayedMemories.isNotEmpty() &&
        !archiveFilter.isActive &&
        !isTimelineDrawerOpen &&
        !hasSeenFlipBackGuide &&
        pendingDeletion == null &&
        storageGuardNotice.isNullOrBlank()
    LaunchedEffect(shouldShowFlipBackGuide, motionPolicy.useInstantDeckSnap) {
        if (!shouldShowFlipBackGuide) {
            flipGuideAlphaAnim.snapTo(0f)
            return@LaunchedEffect
        }
        if (motionPolicy.useInstantDeckSnap) {
            flipGuideAlphaAnim.snapTo(1f)
            delay(3500L)
            flipGuideAlphaAnim.snapTo(0f)
        } else {
            flipGuideAlphaAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 320),
            )
            delay(3500L)
            flipGuideAlphaAnim.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 480),
            )
        }
        hasSeenFlipBackGuide = true
    }

    val latestOnPullUpDragDelta by rememberUpdatedState(onPullUpDragDelta)
    val latestOnPullUpDragEnd by rememberUpdatedState(onPullUpDragEnd)
    val latestCanScrollVertically by rememberUpdatedState(canScrollVertically)
    val latestMaxScrollPx by rememberUpdatedState(maxScrollPx)
    val latestMemories by rememberUpdatedState(displayedMemories)
    val latestIsTimelineDrawerOpen by rememberUpdatedState(isTimelineDrawerOpen)

    // 实时可交互槽位根坐标查询表与单次手势点击去重守卫（双保险确保真机 3D 变换下轻点明信片 100% 必开详情页）
    var galleryRootCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val interactiveSlotBoundsProviders = remember { LinkedHashMap<String, () -> Rect?>() }
    var slotClickHandledInCurrentGesture by remember { mutableStateOf(false) }

    val handleSelectPostcard: (MemoryRecord, Rect?) -> Unit = { record, slotRect ->
        slotClickHandledInCurrentGesture = true
        stopInlineVoicePreview(RackInlineVoiceStopReason.OPEN_POSTCARD_DETAIL)
        if (!hasSeenFlipBackGuide) {
            hasSeenFlipBackGuide = true
            PostcardFlipGuidePrefs.markFlippedPostcardBack(context)
        }
        tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.CLICK, volume = 0.72f)
        PostcardRackSharedState.rackYawDegrees = rackYawAnim.value
        PostcardRackSharedState.rackScrollOffsetPx = rackScrollAnim.value
        PostcardRackSharedState.capturePullOut(record.id, slotRect)
        onSelectExhibit(record)
    }
    val latestHandleSelectPostcard by rememberUpdatedState(handleSelectPostcard)

    val handleLongPressVoiceCard: (MemoryRecord) -> Unit = { record ->
        // 标记本次手势已被长按消费，防止抬手瞬间触发兜底轻点误开详情页
        slotClickHandledInCurrentGesture = true
        val action = resolveRackLongPressVoiceAction(
            currentPlayingRecordId = inlineVoiceState.playingRecordId,
            targetRecord = record,
        )
        when (action.kind) {
            RackInlineVoiceActionKind.IGNORE -> Unit
            RackInlineVoiceActionKind.STOP -> {
                stopInlineVoicePreview(RackInlineVoiceStopReason.USER_TOGGLE_STOP)
            }
            RackInlineVoiceActionKind.START_OR_SWITCH -> {
                val targetId = action.targetRecordId
                if (targetId != null) {
                    voicePreviewAudioController.stopPlayback()
                    val started = voicePreviewAudioController.startOrResumePlayback(
                        photoId = targetId,
                        onCompletion = {
                            scope.launch {
                                if (inlineVoiceState.isPlayingRecord(targetId)) {
                                    inlineVoiceState = inlineVoiceState.onStopped(
                                        RackInlineVoiceStopReason.PLAYBACK_COMPLETED,
                                    )
                                }
                            }
                        },
                        onError = {
                            scope.launch {
                                if (inlineVoiceState.isPlayingRecord(targetId)) {
                                    inlineVoiceState = inlineVoiceState.onStopped(
                                        RackInlineVoiceStopReason.PLAYBACK_ERROR,
                                    )
                                }
                            }
                        },
                    )
                    inlineVoiceState = if (started) {
                        inlineVoiceState.onPlaybackStarted(targetId)
                    } else {
                        RackInlineVoicePreviewState.IDLE
                    }
                }
            }
        }
    }
    val latestStopInlineVoicePreview by rememberUpdatedState<(RackInlineVoiceStopReason) -> Unit>(
        { reason -> stopInlineVoicePreview(reason) },
    )

    val statusBarTopDp = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
    val navBarBottomDp = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }

    val visibleTierRange by remember(measuredTierStepPx, tierCount) {
        derivedStateOf {
            PostcardRackContract.computeVisibleTierRange(
                scrollOffsetPx = rackScrollAnim.value,
                tierStepPx = measuredTierStepPx,
                tierCount = tierCount,
            )
        }
    }
    val statusCapsuleText = PostcardRackContract.formatGalleryStatusCapsule(
        totalPhotos = displayedMemories.size,
        currentSideZeroBased = frontSideIndex,
        tierCount = tierCount,
        topVisibleTierOneBased = visibleTierRange.first,
        bottomVisibleTierOneBased = visibleTierRange.second,
        isScrolling = isRackScrolling,
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                galleryRootCoordinates = coords
            }
            .pointerInput(Unit) {
                val densityPxPerDp = density.density.coerceAtLeast(1f)
                val degPerPx = 0.42f / densityPxPerDp
                val maxOverscrollPx = 56f * densityPxPerDp
                val tapSlopPx = maxOf(
                    viewConfiguration.touchSlop,
                    PostcardRackGestureContract.AXIS_LOCK_THRESHOLD_DP * densityPxPerDp,
                )

                coroutineScope {
                    // 单一常驻 CONFLATED 最新值协调器：高频 90Hz/120Hz 拖动零短命协程堆积
                    val yawSnapChannel = Channel<Float>(Channel.CONFLATED)
                    val scrollSnapChannel = Channel<Pair<Float, Float>>(Channel.CONFLATED)
                    var yawFlingJob: Job? = null
                    var scrollFlingJob: Job? = null
                    val yawSnapJob = launch {
                        for (yaw in yawSnapChannel) {
                            rackYawAnim.snapTo(yaw)
                        }
                    }
                    val scrollSnapJob = launch {
                        for ((scroll, overscroll) in scrollSnapChannel) {
                            if (rackOverscrollAnim.value != overscroll) {
                                rackOverscrollAnim.snapTo(overscroll)
                            }
                            rackScrollAnim.snapTo(scroll)
                        }
                    }
                    try {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Main)
                            yawFlingJob?.cancel(); scrollFlingJob?.cancel()
                            yawSnapChannel.tryReceive(); scrollSnapChannel.tryReceive()
                            scope.launch { rackYawAnim.stop(); rackScrollAnim.stop() }
                            if (latestIsTimelineDrawerOpen) return@awaitEachGesture
                            slotClickHandledInCurrentGesture = false
                            rackHapticState.isUserDraggingYaw = false
                            val viewportH = size.height.toFloat().coerceAtLeast(1f)
                            val touchZone = PostcardRackGestureContract.resolveTouchZone(down.position.y / viewportH)

                            // 单次触摸会话起点快照：严格在 ACTION_DOWN 瞬间判定是否已处于顶/底边与触顶 220ms 冷却锁
                            val downCanScroll = latestCanScrollVertically
                            val downMaxScroll = latestMaxScrollPx
                            val startedAtTop = rackScrollAnim.value <= PostcardRackGestureContract.EDGE_EPSILON_PX
                            val startedAtBottom = !downCanScroll ||
                                rackScrollAnim.value >= (downMaxScroll - PostcardRackGestureContract.EDGE_EPSILON_PX).coerceAtLeast(0f)
                            val topEdgeCooldownActive = PostcardRackGestureContract.isTopEdgeCooldownActive(
                                nowUptimeMs = down.uptimeMillis,
                                lastTopEdgeReleaseUptimeMs = lastTopEdgeReleaseUptimeMs,
                            )

                            var activeRoute = RackGestureRoute.UNDECIDED
                            var totalDxPx = 0f
                            var totalDyPx = 0f
                            var dragYaw = rackYawAnim.value
                            var dragScroll = rackScrollAnim.value
                            var dragOverscroll = rackOverscrollAnim.value
                            var hitTopEdgeDuringScroll = false
                            val velocityTracker = VelocityTracker()
                            velocityTracker.addPosition(down.uptimeMillis, down.position)

                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    yawSnapChannel.tryReceive()
                                    scrollSnapChannel.tryReceive()
                                    val vel = velocityTracker.calculateVelocity()
                                    when (activeRoute) {
                                        RackGestureRoute.PULL_DOWN_ALBUM -> Unit
                                        RackGestureRoute.PULL_UP_CAMERA -> latestOnPullUpDragEnd(vel.y)
                                        RackGestureRoute.RACK_ROTATE_HORIZONTAL -> {
                                            rackHapticState.isUserDraggingYaw = false
                                            // 360° 铬钢轴承惯性滑行 + 90° 磁吸棘轮落位（允许大力横甩自然滑过 1~2 个展面）
                                            val velDegPerSec = (-vel.x * degPerPx).coerceIn(
                                                -PostcardRackContract.FLING_MAX_VEL_DEG_PER_SEC,
                                                PostcardRackContract.FLING_MAX_VEL_DEG_PER_SEC,
                                            )
                                            val snapTarget = PostcardRackContract.computeSnapTargetYawDegrees(
                                                currentYawDegrees = dragYaw,
                                                velocityDegPerSec = velDegPerSec,
                                            )
                                            yawFlingJob?.cancel()
                                            yawFlingJob = scope.launch {
                                                rackYawAnim.animateTo(
                                                    targetValue = snapTarget,
                                                    initialVelocity = velDegPerSec,
                                                    animationSpec = spring(
                                                        dampingRatio = 0.76f,
                                                        stiffness = 175f,
                                                    ),
                                                )
                                            }
                                        }
                                        RackGestureRoute.RACK_SCROLL_VERTICAL -> {
                                            val maxScroll = latestMaxScrollPx
                                            // 若本次滚动触及顶部（或松手时位于顶部），立即启动 220ms 冷却锁防止下一指误拉相册
                                            if (hitTopEdgeDuringScroll || dragScroll <= PostcardRackGestureContract.EDGE_EPSILON_PX) {
                                                lastTopEdgeReleaseUptimeMs = change.uptimeMillis
                                            }
                                            if (dragOverscroll != 0f) {
                                                scrollFlingJob?.cancel()
                                                scrollFlingJob = scope.launch {
                                                    rackOverscrollAnim.animateTo(
                                                        targetValue = 0f,
                                                        animationSpec = spring(
                                                            dampingRatio = 0.72f,
                                                            stiffness = 320f,
                                                        ),
                                                    )
                                                    isRackScrolling = false
                                                }
                                            } else if (maxScroll > 0f) {
                                                scrollFlingJob?.cancel()
                                                scrollFlingJob = scope.launch {
                                                    rackScrollAnim.updateBounds(lowerBound = 0f, upperBound = maxScroll)
                                                    rackScrollAnim.animateDecay(
                                                        initialVelocity = -vel.y,
                                                        animationSpec = exponentialDecay(frictionMultiplier = 1.6f),
                                                    )
                                                    if (rackScrollAnim.value <= PostcardRackGestureContract.EDGE_EPSILON_PX) {
                                                        lastTopEdgeReleaseUptimeMs = SystemClock.uptimeMillis()
                                                    }
                                                    isRackScrolling = false
                                                }
                                            } else {
                                                isRackScrolling = false
                                            }
                                        }
                                        RackGestureRoute.UNDECIDED -> {
                                            // 双保险轻点兜底：若抬手时未进入旋转/滚动/上拉且子级 clickable 未触发（如真机 3D 变换命中偏差或轻微抖动），直接按实时根坐标命中正面明信片
                                            val displacementPx = hypot(
                                                change.position.x - down.position.x,
                                                change.position.y - down.position.y,
                                            )
                                            val pathTravelPx = hypot(totalDxPx, totalDyPx)
                                            if (!slotClickHandledInCurrentGesture &&
                                                !change.isConsumed &&
                                                displacementPx <= tapSlopPx &&
                                                pathTravelPx <= tapSlopPx * 1.5f
                                            ) {
                                                val rootOrigin = galleryRootCoordinates
                                                    ?.takeIf { it.isAttached }
                                                    ?.positionInRoot()
                                                    ?: Offset.Zero
                                                val downRoot = rootOrigin + down.position
                                                val upRoot = rootOrigin + change.position
                                                val upPadPx = 4f * densityPxPerDp
                                                val downPadPx = 12f * densityPxPerDp
                                                val currentMemories = latestMemories
                                                var bestRecord: MemoryRecord? = null
                                                var bestRect: Rect? = null
                                                var bestDistSq = Float.POSITIVE_INFINITY
                                                for ((recordId, rectProvider) in interactiveSlotBoundsProviders) {
                                                    val rect = rectProvider() ?: continue
                                                    if (rect.inflate(upPadPx).contains(upRoot) &&
                                                        rect.inflate(downPadPx).contains(downRoot)
                                                    ) {
                                                        val record = currentMemories.firstOrNull { it.id == recordId }
                                                            ?: continue
                                                        val ddx = rect.center.x - upRoot.x
                                                        val ddy = rect.center.y - upRoot.y
                                                        val distSq = ddx * ddx + ddy * ddy
                                                        if (distSq < bestDistSq) {
                                                            bestDistSq = distSq
                                                            bestRecord = record
                                                            bestRect = rect
                                                        }
                                                    }
                                                }
                                                if (bestRecord != null) {
                                                    change.consume()
                                                    latestHandleSelectPostcard(bestRecord, bestRect)
                                                }
                                            }
                                        }
                                    }
                                    break
                                }

                                val dx = change.position.x - change.previousPosition.x
                                val dy = change.position.y - change.previousPosition.y
                                totalDxPx += dx
                                totalDyPx += dy
                                velocityTracker.addPosition(change.uptimeMillis, change.position)

                                val canScroll = latestCanScrollVertically
                                val maxScroll = latestMaxScrollPx
                                val isAtTop = dragScroll <= PostcardRackGestureContract.EDGE_EPSILON_PX
                                val isAtBottom = !canScroll ||
                                    dragScroll >= (maxScroll - PostcardRackGestureContract.EDGE_EPSILON_PX).coerceAtLeast(0f)

                                if (activeRoute == RackGestureRoute.UNDECIDED) {
                                    activeRoute = PostcardRackGestureContract.resolveGestureRoute(
                                        zone = touchZone,
                                        totalDxDp = totalDxPx / densityPxPerDp,
                                        totalDyDp = totalDyPx / densityPxPerDp,
                                        canScrollVertically = canScroll,
                                        isAtTopEdge = isAtTop,
                                        isAtBottomEdge = isAtBottom,
                                        startedAtTopEdge = startedAtTop,
                                        startedAtBottomEdge = startedAtBottom,
                                        topEdgeCooldownActive = topEdgeCooldownActive,
                                    )
                                    if (activeRoute == RackGestureRoute.RACK_ROTATE_HORIZONTAL) {
                                        latestStopInlineVoicePreview(RackInlineVoiceStopReason.RACK_DRAG_OR_ROTATE)
                                        rackHapticState.isUserDraggingYaw = true
                                        dragYaw = rackYawAnim.value
                                    } else if (activeRoute == RackGestureRoute.RACK_SCROLL_VERTICAL) {
                                        latestStopInlineVoicePreview(RackInlineVoiceStopReason.RACK_DRAG_OR_ROTATE)
                                        dragScroll = rackScrollAnim.value
                                        dragOverscroll = rackOverscrollAnim.value
                                    } else if (activeRoute == RackGestureRoute.PULL_DOWN_ALBUM ||
                                        activeRoute == RackGestureRoute.PULL_UP_CAMERA
                                    ) {
                                        latestStopInlineVoicePreview(RackInlineVoiceStopReason.OPEN_CAMERA_OR_ALBUM)
                                    }
                                }

                                when (activeRoute) {
                                    RackGestureRoute.PULL_DOWN_ALBUM -> Unit
                                    RackGestureRoute.PULL_UP_CAMERA -> {
                                        change.consume()
                                        latestOnPullUpDragDelta(dy)
                                    }
                                    RackGestureRoute.RACK_ROTATE_HORIZONTAL -> {
                                        change.consume()
                                        dragYaw -= dx * degPerPx
                                        yawSnapChannel.trySend(dragYaw)
                                    }
                                    RackGestureRoute.RACK_SCROLL_VERTICAL -> {
                                        change.consume()
                                        isRackScrolling = true
                                        val rawNext = dragScroll - dy
                                        if ((rawNext < 0f && dy > 0f) || (dragOverscroll > 0f && dy > 0f)) {
                                            // 严禁在同一手指内泄漏给顶部相册抽屉：剩余位移转为轻柔顶部橡皮筋弹性过冲（0.22f）
                                            hitTopEdgeDuringScroll = true
                                            dragScroll = 0f
                                            dragOverscroll = (
                                                dragOverscroll + PostcardRackGestureContract.computeRubberBandOverscrollDelta(dy)
                                            ).coerceIn(0f, maxOverscrollPx)
                                            scrollSnapChannel.trySend(dragScroll to dragOverscroll)
                                        } else if ((rawNext > maxScroll && dy < 0f) || (dragOverscroll < 0f && dy < 0f)) {
                                            // 严禁在同一手指内泄漏给底部相机：剩余位移转为轻柔底部橡皮筋弹性过冲（0.22f）
                                            dragScroll = maxScroll
                                            dragOverscroll = (
                                                dragOverscroll + PostcardRackGestureContract.computeRubberBandOverscrollDelta(dy)
                                            ).coerceIn(-maxOverscrollPx, 0f)
                                            scrollSnapChannel.trySend(dragScroll to dragOverscroll)
                                        } else {
                                            dragScroll = rawNext.coerceIn(0f, maxScroll)
                                            dragOverscroll = 0f
                                            scrollSnapChannel.trySend(dragScroll to dragOverscroll)
                                        }
                                    }
                                    RackGestureRoute.UNDECIDED -> Unit
                                }
                            }
                        }
                    } finally {
                        rackHapticState.isUserDraggingYaw = false
                        yawFlingJob?.cancel()
                        scrollFlingJob?.cancel()
                        yawSnapJob.cancel()
                        scrollSnapJob.cancel()
                        yawSnapChannel.close()
                        scrollSnapChannel.close()
                    }
                }
            },
    ) {
        // 1. 暖阳地中海灰泥墙背景（含斜射窗光与顶部 22% 奶油柔雾渐隐）
        PbrRackSunlitWallBackground()

        // 2. 中央 3D 四面旋转镀铬金属明信片架主舞台（底部零裁切，确保中央铬钢主轴贯通至屏幕底缘）
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .fillMaxSize()
                .padding(top = statusBarTopDp + 112.dp)
                .graphicsLayer {
                    val yieldScale = 1f - cameraRevealProgress * 0.04f
                    scaleX = yieldScale
                    scaleY = yieldScale
                    translationY = pullDownOffsetYPxProvider() * 0.20f + rackOverscrollAnim.value
                    clip = false
                    renderEffect = null
                },
        ) {
            PostcardRack3D(
                memories = displayedMemories,
                rackYawDegreesProvider = { rackYawAnim.value },
                scrollOffsetPxProvider = { rackScrollAnim.value },
                pulledOutRecordId = PostcardRackSharedState.pulledOutRecordId,
                developingRecordId = developingRecordId,
                developingPhotoIds = effectiveDevelopingIds,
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
                interactive = true,
                tactile = tactile,
                playingVoiceRecordId = inlineVoiceState.playingRecordId,
                reduceMotion = motionPolicy.isReducedMotion,
                onTierStepPxMeasured = { step ->
                    if (step > 10f) measuredTierStepPx = step
                },
                onInteractiveSlotBoundsProviderChanged = { recordId, provider ->
                    if (provider != null) {
                        interactiveSlotBoundsProviders[recordId] = provider
                    } else {
                        interactiveSlotBoundsProviders.remove(recordId)
                    }
                },
                onLongPressVoiceCard = handleLongPressVoiceCard,
                onSelectPostcard = handleSelectPostcard,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // 3. 顶部左对齐编辑衬线抬头（短按状态铭牌顺时针旋转 90° 切面；>= 2 张时长按盲抽一张旧回忆；右侧极克制 INDEX 索引触发器）
        val serendipityPool = if (archiveFilter.isActive) displayedMemories else memories
        val canSerendipityDraw = serendipityPool.size >= 2
        PostcardRackEditorialHeader(
            statusCapsuleText = statusCapsuleText,
            statusBarTopDp = statusBarTopDp,
            statusCapsuleA11y = "$statusCapsuleText，轻触旋转至下一面",
            statusCapsuleLongClickLabel = if (canSerendipityDraw) "随机重温一张旧回忆" else null,
            reducedMotion = motionPolicy.isReducedMotion,
            tactile = tactile,
            trailingAction = if (memories.isNotEmpty()) {
                {
                    GalleryArchiveIndexTrigger(
                        filter = archiveFilter,
                        matchedCount = displayedMemories.size,
                        reducedMotion = motionPolicy.isReducedMotion,
                        tactile = tactile,
                        onOpenDrawer = {
                            stopInlineVoicePreview(RackInlineVoiceStopReason.OPEN_CAMERA_OR_ALBUM)
                            tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.CLICK, volume = 0.52f)
                            isTimelineDrawerOpen = true
                        },
                        onResetFilter = {
                            tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.CLICK, volume = 0.48f)
                            archiveFilter = GalleryArchiveFilter.ALL
                        },
                    )
                }
            } else {
                null
            },
            onStatusCapsuleClick = {
                stopInlineVoicePreview(RackInlineVoiceStopReason.RACK_DRAG_OR_ROTATE)
                val rotateCue = HeaderPlaqueAcousticContract.cueFor(HeaderPlaqueAction.ROTATE_FACE_90)
                tactile.feedback(rotateCue.sound, rotateCue.haptic, volume = rotateCue.volume)
                val nextSide = (frontSideIndex + 1) % PostcardRackContract.SIDES
                val targetYaw = rackYawAnim.value + 90f
                val snapped = PostcardRackContract.computeSnapTargetYawDegrees(targetYaw)
                scope.launch {
                    rackYawAnim.animateTo(
                        targetValue = snapped,
                        animationSpec = spring(dampingRatio = 0.80f, stiffness = 220f),
                    )
                }
                if (displayedMemories.isNotEmpty()) {
                    val idx = PostcardRackContract.photoIndexForSlot(nextSide, 0, 0)
                        .coerceIn(0, displayedMemories.lastIndex)
                    val targetId = displayedMemories[idx].id
                    val globalIndex = memories.indexOfFirst { it.id == targetId }
                    onCurrentIndexChange(if (globalIndex >= 0) globalIndex else idx.coerceIn(0, memories.lastIndex))
                }
            },
            onStatusCapsuleLongClick = if (canSerendipityDraw) {
                {
                    stopInlineVoicePreview(RackInlineVoiceStopReason.OPEN_POSTCARD_DETAIL)
                    val picked = pickWeightedSerendipityRecord(
                        records = serendipityPool,
                        lastPickedId = SerendipityDrawState.lastSerendipityRecordId,
                    )
                    if (picked != null) {
                        SerendipityDrawState.lastSerendipityRecordId = picked.id
                        if (!hasSeenFlipBackGuide) {
                            hasSeenFlipBackGuide = true
                            PostcardFlipGuidePrefs.markFlippedPostcardBack(context)
                        }
                        val drawCue = HeaderPlaqueAcousticContract.cueFor(HeaderPlaqueAction.SERENDIPITY_DRAW)
                        tactile.feedback(drawCue.sound, drawCue.haptic, volume = drawCue.volume)
                        PostcardRackSharedState.rackYawDegrees = rackYawAnim.value
                        PostcardRackSharedState.rackScrollOffsetPx = rackScrollAnim.value
                        val slotRect = interactiveSlotBoundsProviders[picked.id]?.invoke()
                        PostcardRackSharedState.capturePullOut(picked.id, slotRect)
                        val pickedIndex = memories.indexOfFirst { it.id == picked.id }
                        if (pickedIndex >= 0) {
                            onCurrentIndexChange(pickedIndex)
                        }
                        onSelectExhibit(picked)
                    }
                }
            } else {
                null
            },
            modifier = Modifier
                .align(Alignment.TopStart)
                .zIndex(15f),
        )

        // 4. 空架冷启动态三层日系「NO.00 索引签」行动卡片：同源暖棉纸 0.6.dp 顶亮底暗微倒角 + 暖棕轻浮投影 + 两段式按压反馈（State<Float> 零重组缩放 + TICK -> CLICK 触觉）
        val bottomOverlayLayout = GalleryBottomOverlaySlotContract.resolveLayout(
            isMemoriesEmpty = memories.isEmpty(),
            hasActiveUndoCapsule = pendingDeletion != null && onUndoPendingDeletion != null,
            hasStorageWarning = !storageGuardNotice.isNullOrBlank(),
        )
        if (memories.isEmpty()) {
            if (bottomOverlayLayout.showEmptyRackCard) {
                val emptyCardShape = RoundedCornerShape(16.dp)
                val emptyCardInteractionSource = remember { MutableInteractionSource() }
                val isEmptyCardPressed by emptyCardInteractionSource.collectIsPressedAsState()
                var wasEmptyCardPressed by remember { mutableStateOf(false) }
                LaunchedEffect(isEmptyCardPressed) {
                    if (isEmptyCardPressed && !wasEmptyCardPressed) {
                        tactile.haptic(HapticCue.TICK)
                    }
                    wasEmptyCardPressed = isEmptyCardPressed
                }
                val emptyCardPressScaleState = animateFloatAsState(
                    targetValue = if (isEmptyCardPressed) 0.96f else 1f,
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 540f),
                    label = "emptyRackCardPressScale",
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.5.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(
                            bottom = navBarBottomDp + bottomOverlayLayout.emptyRackCardBottomPaddingDp.dp,
                            start = 24.dp,
                            end = 24.dp,
                        )
                        .zIndex(16f)
                        .graphicsLayer {
                            val emptyCardPressScale = emptyCardPressScaleState.value
                            scaleX = emptyCardPressScale
                            scaleY = emptyCardPressScale
                        }
                        .shadow(
                            elevation = 8.dp,
                            shape = emptyCardShape,
                            ambientColor = Color(0xFF3E2D1D).copy(alpha = 0.18f),
                            spotColor = Color(0xFF2B1C10).copy(alpha = 0.24f),
                        )
                        .clip(emptyCardShape)
                        .background(Color(0xFFF4ECE0).copy(alpha = 0.88f))
                        .border(
                            width = 0.6.dp,
                            brush = Brush.verticalGradient(
                                listOf(
                                    Color(0xFFFFFDF9).copy(alpha = 0.82f),
                                    Color(0xFF9C856B).copy(alpha = 0.34f),
                                ),
                            ),
                            shape = emptyCardShape,
                        )
                        .semantics {
                            contentDescription = "还没有明信片，轻点打开相机拍摄"
                        }
                        .clickable(
                            interactionSource = emptyCardInteractionSource,
                            indication = null,
                            role = Role.Button,
                            onClick = {
                                tactile.feedback(MechanicalSound.SHUTTER_CLACK, HapticCue.CLICK, volume = 0.78f)
                                onTriggerPullDownCamera()
                            },
                        )
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                ) {
                    Text(
                        text = "POST CARD · NO.00",
                        color = Color(0xFF766959),
                        fontSize = 9.5.sp,
                        fontFamily = LifeFonts.TechMono,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 1.8.sp,
                        maxLines = HomeGalleryEditorialFinishContract.SINGLE_LINE_MAX_LINES,
                        softWrap = HomeGalleryEditorialFinishContract.SINGLE_LINE_SOFT_WRAP,
                        overflow = HomeGalleryEditorialFinishContract.SINGLE_LINE_OVERFLOW,
                        textAlign = TextAlign.Center,
                        style = TextStyle(
                            fontFeatureSettings = "tnum",
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                    )
                    Text(
                        text = "还没有明信片",
                        color = Color(0xFF241C16),
                        fontSize = 16.sp,
                        fontFamily = LifeFonts.Handwriting,
                        fontWeight = FontWeight.Normal,
                        letterSpacing = 0.5.sp,
                        maxLines = HomeGalleryEditorialFinishContract.SINGLE_LINE_MAX_LINES,
                        softWrap = HomeGalleryEditorialFinishContract.SINGLE_LINE_SOFT_WRAP,
                        overflow = HomeGalleryEditorialFinishContract.SINGLE_LINE_OVERFLOW,
                        textAlign = TextAlign.Center,
                        style = TextStyle(
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                    )
                    Text(
                        text = "轻点快门 · 或左滑挑片",
                        color = Color(0xFFC25B3A),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.3.sp,
                        maxLines = HomeGalleryEditorialFinishContract.SINGLE_LINE_MAX_LINES,
                        softWrap = HomeGalleryEditorialFinishContract.SINGLE_LINE_SOFT_WRAP,
                        overflow = HomeGalleryEditorialFinishContract.SINGLE_LINE_OVERFLOW,
                        textAlign = TextAlign.Center,
                        style = TextStyle(
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                    )
                }
            }
        }

        // 4.2. 筛选结果为空态：克制日系暖棉纸索引签 + 一键重置筛选（仅在存在藏品且当前筛选无结果、抽屉收起时展示）
        if (memories.isNotEmpty() &&
            displayedMemories.isEmpty() &&
            archiveFilter.isActive &&
            !isTimelineDrawerOpen &&
            !bottomOverlayLayout.showUndoCapsule
        ) {
            GalleryEmptyFilterPlaque(
                onResetFilter = {
                    tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.CLICK, volume = 0.54f)
                    archiveFilter = GalleryArchiveFilter.ALL
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(
                        bottom = navBarBottomDp + bottomOverlayLayout.emptyRackCardBottomPaddingDp.dp,
                        start = 24.dp,
                        end = 24.dp,
                    )
                    .zIndex(16f),
            )
        }

        // 4.5. 有照片入架后的一次性「翻面留声」拉丝铭牌微提示（复用同源 pbr_badge_brushed_plaque 与 0.5.dp 方向性微倒角，约 3.5s 后经 graphicsLayer 透明度轻柔收起）
        if (shouldShowFlipBackGuide) {
            val guideSpec = HomeGuidePlaqueMaterialSpec
            val flipGuideShape = RoundedCornerShape(guideSpec.CORNER_RADIUS_DP.dp)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = navBarBottomDp + 46.dp, start = 24.dp, end = 24.dp)
                    .graphicsLayer { alpha = flipGuideAlphaAnim.value }
                    .shadow(
                        elevation = guideSpec.SHADOW_ELEVATION_DP.dp,
                        shape = flipGuideShape,
                        ambientColor = Color(0xFF3E2D1D).copy(alpha = 0.16f),
                        spotColor = Color(guideSpec.SHADOW_SPOT_ARGB).copy(alpha = guideSpec.SHADOW_SPOT_ALPHA),
                    )
                    .clip(flipGuideShape)
                    .background(Color(0xFFF4ECE0).copy(alpha = 0.72f))
                    .border(0.75.dp, Color(0xFFD6C7B2), flipGuideShape)
                    .border(0.5.dp, Color(0xFFFFFDF9).copy(alpha = 0.50f), flipGuideShape)
                    .border(
                        width = guideSpec.BEVEL_BORDER_WIDTH_DP.dp,
                        brush = Brush.verticalGradient(
                            listOf(
                                Color(guideSpec.BEVEL_TOP_HIGHLIGHT_ARGB).copy(alpha = guideSpec.BEVEL_TOP_HIGHLIGHT_ALPHA),
                                Color(guideSpec.BEVEL_BOTTOM_SHADOW_ARGB).copy(alpha = guideSpec.BEVEL_BOTTOM_SHADOW_ALPHA),
                            ),
                        ),
                        shape = flipGuideShape,
                    )
                    .zIndex(16f),
            ) {
                // 复用与顶栏状态铭牌同源的拉丝金属/硫酸纸铭牌底纹（克制透明度叠加，上下材质呼应且不抢 3D 书架主体焦点）
                Image(
                    painter = painterResource(id = R.drawable.pbr_badge_brushed_plaque),
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    alpha = guideSpec.PBR_TEXTURE_ALPHA,
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer {
                            scaleX = guideSpec.PBR_BLEED_SCALE_X
                            scaleY = guideSpec.PBR_BLEED_SCALE_Y
                        },
                )
                val guideFinish = HomeGalleryEditorialFinishContract
                Text(
                    text = guideFinish.GUIDE_PLAQUE_TEXT,
                    color = Color(guideSpec.TEXT_INK_ARGB).copy(alpha = guideSpec.TEXT_INK_ALPHA),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Normal,
                    letterSpacing = 0.4.sp,
                    maxLines = guideFinish.SINGLE_LINE_MAX_LINES,
                    softWrap = guideFinish.SINGLE_LINE_SOFT_WRAP,
                    overflow = guideFinish.SINGLE_LINE_OVERFLOW,
                    textAlign = TextAlign.Center,
                    style = TextStyle(
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }
        }

        // 5. 底部居中暖陶土红上滑相机拉环微条（视觉 28dp x 3.5dp + 0.5dp 釉面微高光与暖棕接触底影，包裹于 56dp x 32dp 透明易触热区）
        val cameraHandleShape = RoundedCornerShape(HomeCameraHandleGlazeSpec.CORNER_RADIUS_DP.dp)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = navBarBottomDp)
                .size(width = 56.dp, height = 32.dp)
                .semantics {
                    contentDescription = "向上滑动或轻点打开相机"
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = {
                        stopInlineVoicePreview(RackInlineVoiceStopReason.OPEN_CAMERA_OR_ALBUM)
                        tactile.feedback(MechanicalSound.SHUTTER_CLACK, HapticCue.CLICK, volume = 0.78f)
                        onTriggerPullDownCamera()
                    },
                )
                .zIndex(18f),
        ) {
            Box(
                modifier = Modifier
                    .width(HomeCameraHandleGlazeSpec.WIDTH_DP.dp)
                    .height(HomeCameraHandleGlazeSpec.HEIGHT_DP.dp)
                    .shadow(
                        elevation = HomeCameraHandleGlazeSpec.SHADOW_ELEVATION_DP.dp,
                        shape = cameraHandleShape,
                        ambientColor = Color(HomeCameraHandleGlazeSpec.SHADOW_AMBIENT_ARGB)
                            .copy(alpha = HomeCameraHandleGlazeSpec.SHADOW_AMBIENT_ALPHA),
                        spotColor = Color(HomeCameraHandleGlazeSpec.SHADOW_SPOT_ARGB)
                            .copy(alpha = HomeCameraHandleGlazeSpec.SHADOW_SPOT_ALPHA),
                    )
                    .clip(cameraHandleShape)
                    .background(
                        Color(HomeCameraHandleGlazeSpec.BASE_TERRACOTTA_ARGB)
                            .copy(alpha = HomeCameraHandleGlazeSpec.BASE_TERRACOTTA_ALPHA),
                    )
                    .border(
                        width = HomeCameraHandleGlazeSpec.GLAZE_BORDER_WIDTH_DP.dp,
                        brush = Brush.verticalGradient(
                            listOf(
                                Color(HomeCameraHandleGlazeSpec.GLAZE_TOP_HIGHLIGHT_ARGB)
                                    .copy(alpha = HomeCameraHandleGlazeSpec.GLAZE_TOP_HIGHLIGHT_ALPHA),
                                Color(HomeCameraHandleGlazeSpec.GLAZE_BOTTOM_SHADOW_ARGB)
                                    .copy(alpha = HomeCameraHandleGlazeSpec.GLAZE_BOTTOM_SHADOW_ALPHA),
                            ),
                        ),
                        shape = cameraHandleShape,
                    ),
            )
        }

        // 6. 暗幕层（仅在相机/选片抽屉覆盖时柔化画廊）
        val dimAlpha = dimAmountProvider().coerceIn(0f, 0.72f)
        if (dimAlpha > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF1A1612).copy(alpha = dimAlpha)),
            )
        }

        // 6.5. 底部暖棉纸「藏品索引与时间轴」抽屉（仅在展开或收起过渡时挂载，纯 Compose 容器零自绘与零过渡淡入淡出）
        if (isTimelineDrawerOpen || drawerProgressAnim.value > 0.005f) {
            GalleryTimelineFilterDrawer(
                allMemories = memories,
                displayedMemories = displayedMemories,
                filter = archiveFilter,
                progressProvider = { drawerProgressAnim.value },
                navBarBottomDp = navBarBottomDp,
                tactile = tactile,
                onFilterChange = { nextFilter ->
                    archiveFilter = nextFilter
                },
                onSelectRecord = { record ->
                    isTimelineDrawerOpen = false
                    val globalIndex = memories.indexOfFirst { it.id == record.id }
                    if (globalIndex >= 0) {
                        onCurrentIndexChange(globalIndex)
                    }
                    val slotRect = interactiveSlotBoundsProviders[record.id]?.invoke()
                    handleSelectPostcard(record, slotRect)
                },
                onDismiss = {
                    tactile.haptic(HapticCue.TICK)
                    isTimelineDrawerOpen = false
                },
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(35f),
            )
        }

        // 7. 可撤销删除阳极黑曜石微倒角浮标（仅在删除后 4.5s 窗口内出现）
        if (bottomOverlayLayout.showUndoCapsule && onUndoPendingDeletion != null) {
            GalleryUndoDeletionCapsule(
                onUndo = {
                    tactile.haptic(HapticCue.CLICK)
                    onUndoPendingDeletion()
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(
                        bottom = navBarBottomDp + bottomOverlayLayout.undoCapsuleBottomPaddingDp.dp,
                        start = 20.dp,
                        end = 20.dp,
                    )
                    .zIndex(40f),
            )
        }

        // 8. 低磁盘空间提醒微胶囊（由 GalleryBottomOverlaySlotContract 自动纵向错层避让）
        if (bottomOverlayLayout.showStorageGuardCapsule && !storageGuardNotice.isNullOrBlank()) {
            MuseumStorageGuardCapsuleHost(
                message = storageGuardNotice,
                onDismiss = { onDismissStorageGuardNotice?.invoke() },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(
                        bottom = navBarBottomDp + bottomOverlayLayout.storageGuardBottomPaddingDp.dp,
                        start = 20.dp,
                        end = 20.dp,
                    )
                    .zIndex(45f),
            )
        }
    }
}

private class RackMechanicalHapticState(
    var isUserDraggingYaw: Boolean = false,
    var wasYawSettled: Boolean = true,
    var lastSnapHapticUptimeMs: Long = 0L,
    var lastScrollTierIndex: Int? = null,
    var lastTierHapticUptimeMs: Long = 0L,
)

private tailrec fun Context.findGalleryHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findGalleryHostActivity()
    else -> null
}

/**
 * 首页可撤销删除阳极黑曜石微倒角浮标（「已移除」与暖陶土「撤回」间以 `0.5.dp × 12.dp` 暖象牙竖分隔线区隔）。
 */
@Composable
internal fun GalleryUndoDeletionCapsule(
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spec = GalleryObsidianCapsuleSpec
    val capsuleShape = remember { RoundedCornerShape(spec.CORNER_RADIUS_DP.dp) }
    val bevelBrush = remember {
        Brush.verticalGradient(
            colors = listOf(spec.BEVEL_TOP_COLOR, spec.BEVEL_BOTTOM_COLOR),
        )
    }
    val textStyle = remember {
        TextStyle(
            fontFeatureSettings = spec.FONT_FEATURE_SETTINGS,
            platformStyle = PlatformTextStyle(includeFontPadding = spec.INCLUDE_FONT_PADDING),
        )
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spec.UNDO_CONTENT_SPACING_DP.dp),
        modifier = modifier
            .shadow(
                elevation = spec.SHADOW_ELEVATION_DP.dp,
                shape = capsuleShape,
                ambientColor = spec.SHADOW_AMBIENT_COLOR,
                spotColor = spec.SHADOW_SPOT_COLOR,
            )
            .clip(capsuleShape)
            .background(spec.BACKGROUND_COLOR)
            .border(
                width = spec.BEVEL_STROKE_WIDTH_DP.dp,
                brush = bevelBrush,
                shape = capsuleShape,
            )
            .padding(
                horizontal = spec.UNDO_HORIZONTAL_PADDING_DP.dp,
                vertical = spec.UNDO_VERTICAL_PADDING_DP.dp,
            )
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Text(
            text = "已移除",
            color = spec.PRIMARY_TEXT_COLOR,
            fontSize = spec.UNDO_FONT_SIZE_SP.sp,
            fontWeight = spec.MESSAGE_FONT_WEIGHT,
            letterSpacing = spec.LETTER_SPACING_SP.sp,
            maxLines = spec.UNDO_MAX_LINES,
            softWrap = HomeGalleryEditorialFinishContract.SINGLE_LINE_SOFT_WRAP,
            overflow = HomeGalleryEditorialFinishContract.SINGLE_LINE_OVERFLOW,
            style = textStyle,
        )
        Box(
            modifier = Modifier
                .width(spec.DIVIDER_WIDTH_DP.dp)
                .height(spec.DIVIDER_HEIGHT_DP.dp)
                .background(spec.DIVIDER_COLOR),
        )
        Text(
            text = "撤回",
            color = spec.UNDO_ACTION_COLOR,
            fontSize = spec.UNDO_FONT_SIZE_SP.sp,
            fontWeight = spec.ACTION_FONT_WEIGHT,
            letterSpacing = spec.LETTER_SPACING_SP.sp,
            maxLines = spec.UNDO_MAX_LINES,
            softWrap = HomeGalleryEditorialFinishContract.SINGLE_LINE_SOFT_WRAP,
            overflow = HomeGalleryEditorialFinishContract.SINGLE_LINE_OVERFLOW,
            style = textStyle,
            modifier = Modifier.clickable(onClick = onUndo),
        )
    }
}

/**
 * 低存储空间安全预警阳极黑曜石微倒角浮标（供首页、相机与选片台复用）。
 */
@Composable
fun MuseumStorageGuardCapsuleHost(
    message: String?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (message.isNullOrBlank()) return
    val spec = GalleryObsidianCapsuleSpec
    val capsuleShape = remember { RoundedCornerShape(spec.CORNER_RADIUS_DP.dp) }
    val bevelBrush = remember {
        Brush.verticalGradient(
            colors = listOf(spec.BEVEL_TOP_COLOR, spec.BEVEL_BOTTOM_COLOR),
        )
    }
    val textStyle = remember {
        TextStyle(
            fontFeatureSettings = spec.FONT_FEATURE_SETTINGS,
            platformStyle = PlatformTextStyle(includeFontPadding = spec.INCLUDE_FONT_PADDING),
        )
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .shadow(
                elevation = spec.SHADOW_ELEVATION_DP.dp,
                shape = capsuleShape,
                ambientColor = spec.SHADOW_AMBIENT_COLOR,
                spotColor = spec.SHADOW_SPOT_COLOR,
            )
            .clip(capsuleShape)
            .background(spec.BACKGROUND_COLOR)
            .border(
                width = spec.BEVEL_STROKE_WIDTH_DP.dp,
                brush = bevelBrush,
                shape = capsuleShape,
            )
            .clickable(onClick = onDismiss)
            .padding(
                horizontal = spec.STORAGE_HORIZONTAL_PADDING_DP.dp,
                vertical = spec.STORAGE_VERTICAL_PADDING_DP.dp,
            )
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Text(
            text = message,
            color = spec.STORAGE_TEXT_COLOR,
            fontSize = spec.STORAGE_FONT_SIZE_SP.sp,
            fontWeight = spec.MESSAGE_FONT_WEIGHT,
            letterSpacing = spec.LETTER_SPACING_SP.sp,
            maxLines = spec.STORAGE_MAX_LINES,
            overflow = TextOverflow.Ellipsis,
            style = textStyle,
        )
    }
}

/**
 * 首页刊头右侧极克制 `TechMono` 暖棉纸索引触发器（仅在存在 `>= 1` 张明信片时显示）：
 * - 常态：单枚极简 `INDEX` 微胶囊（`#F6EFE4 @ 0.88f` + `0.6.dp` 顶亮底暗微倒角）；
 * - 激活筛选态：清晰呈现暖陶土微点 + 当前筛选标签与匹配张数，并在 `0.5.dp` 细竖分隔线右侧提供一键「全部」复位。
 */
@Composable
internal fun GalleryArchiveIndexTrigger(
    filter: GalleryArchiveFilter,
    matchedCount: Int,
    reducedMotion: Boolean,
    tactile: TactileEngine?,
    onOpenDrawer: () -> Unit,
    onResetFilter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spec = GalleryTimelineDrawerSpec
    val shape = remember { RoundedCornerShape(spec.CHIP_CORNER_RADIUS_DP.dp) }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    var wasPressed by remember { mutableStateOf(false) }
    LaunchedEffect(isPressed) {
        if (isPressed && !wasPressed) {
            tactile?.haptic(HapticCue.TICK)
        }
        wasPressed = isPressed
    }
    val pressScaleState = animateFloatAsState(
        targetValue = if (isPressed) 0.95f else 1f,
        animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.74f, stiffness = 820f),
        label = "galleryIndexTriggerPressScale",
    )
    val label = remember(filter, matchedCount) {
        GalleryArchiveFilterContract.formatIndexTriggerLabel(filter, matchedCount)
    }
    val isFiltered = filter.isActive
    val bevelBrush = remember(isFiltered) {
        Brush.verticalGradient(
            colors = if (isFiltered) {
                listOf(
                    Color(spec.BEVEL_TOP_HIGHLIGHT_ARGB).copy(alpha = 0.92f),
                    Color(spec.ACCENT_TERRACOTTA_ARGB).copy(alpha = 0.36f),
                )
            } else {
                listOf(
                    Color(spec.BEVEL_TOP_HIGHLIGHT_ARGB).copy(alpha = spec.BEVEL_TOP_HIGHLIGHT_ALPHA),
                    Color(spec.BEVEL_BOTTOM_SHADOW_ARGB).copy(alpha = spec.BEVEL_BOTTOM_SHADOW_ALPHA),
                )
            },
        )
    }
    val bgColor = if (isFiltered) {
        Color(spec.CARD_BG_ARGB).copy(alpha = 0.94f)
    } else {
        Color(spec.SHEET_BG_ARGB).copy(alpha = 0.86f)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .graphicsLayer {
                val scale = pressScaleState.value
                scaleX = scale
                scaleY = scale
            }
            .height(28.dp)
            .shadow(
                elevation = 4.dp,
                shape = shape,
                ambientColor = Color(0xFF3E2D1D).copy(alpha = 0.14f),
                spotColor = Color(0xFF2B1C10).copy(alpha = 0.18f),
            )
            .clip(shape)
            .background(bgColor)
            .border(
                width = spec.BEVEL_WIDTH_DP.dp,
                brush = bevelBrush,
                shape = shape,
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier
                .semantics {
                    contentDescription = if (isFiltered) {
                        "打开藏品索引与时间轴，当前筛选 $label"
                    } else {
                        "打开藏品索引与时间轴"
                    }
                }
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = onOpenDrawer,
                )
                .padding(
                    start = 10.dp,
                    end = if (isFiltered) 8.dp else 10.dp,
                    top = 4.dp,
                    bottom = 4.dp,
                ),
        ) {
            if (isFiltered) {
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(Color(spec.ACCENT_TERRACOTTA_ARGB)),
                )
            }
            Text(
                text = label,
                color = Color(spec.INK_PRIMARY_ARGB),
                fontSize = 10.sp,
                fontFamily = LifeFonts.TechMono,
                fontWeight = FontWeight.Medium,
                letterSpacing = if (isFiltered) 0.5.sp else 1.4.sp,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    fontFeatureSettings = "tnum",
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
            )
        }
        if (isFiltered) {
            Box(
                modifier = Modifier
                    .width(spec.DIVIDER_THICKNESS_DP.dp)
                    .height(12.dp)
                    .background(Color(spec.DIVIDER_ARGB).copy(alpha = 0.65f)),
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .semantics {
                        contentDescription = "重置筛选，显示全部明信片"
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = onResetFilter,
                    )
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(
                    text = spec.RESET_ACTION_LABEL,
                    color = Color(spec.ACCENT_TERRACOTTA_ARGB),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.3.sp,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFeatureSettings = "tnum",
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                )
            }
        }
    }
}

/**
 * 筛选结果为空时的日系暖棉纸索引签提示（与冷启动 `NO.00` 卡同源纸品美学，提供一键复位）。
 */
@Composable
internal fun GalleryEmptyFilterPlaque(
    onResetFilter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spec = GalleryTimelineDrawerSpec
    val cardShape = remember { RoundedCornerShape(16.dp) }
    val bevelBrush = remember {
        Brush.verticalGradient(
            colors = listOf(
                Color(spec.BEVEL_TOP_HIGHLIGHT_ARGB).copy(alpha = spec.BEVEL_TOP_HIGHLIGHT_ALPHA),
                Color(spec.BEVEL_BOTTOM_SHADOW_ARGB).copy(alpha = spec.BEVEL_BOTTOM_SHADOW_ALPHA),
            ),
        )
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier
            .shadow(
                elevation = 8.dp,
                shape = cardShape,
                ambientColor = Color(0xFF3E2D1D).copy(alpha = 0.16f),
                spotColor = Color(0xFF2B1C10).copy(alpha = 0.22f),
            )
            .clip(cardShape)
            .background(Color(spec.CARD_BG_ARGB).copy(alpha = 0.94f))
            .border(
                width = spec.BEVEL_WIDTH_DP.dp,
                brush = bevelBrush,
                shape = cardShape,
            )
            .semantics {
                contentDescription = "当前筛选暂无明信片，轻点清除筛选恢复全部明信片"
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onResetFilter,
            )
            .padding(horizontal = 24.dp, vertical = 13.dp),
    ) {
        Text(
            text = spec.EMPTY_FILTER_EYEBROW,
            color = Color(spec.INK_MUTED_ARGB),
            fontSize = 9.5.sp,
            fontFamily = LifeFonts.TechMono,
            fontWeight = FontWeight.Medium,
            letterSpacing = 1.6.sp,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            style = TextStyle(
                fontFeatureSettings = "tnum",
                platformStyle = PlatformTextStyle(includeFontPadding = false),
            ),
        )
        Text(
            text = spec.EMPTY_FILTER_TITLE,
            color = Color(spec.INK_PRIMARY_ARGB),
            fontSize = 15.sp,
            fontFamily = LifeFonts.DisplaySerif,
            fontWeight = FontWeight.Normal,
            letterSpacing = 0.4.sp,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            style = TextStyle(
                platformStyle = PlatformTextStyle(includeFontPadding = false),
            ),
        )
        Text(
            text = spec.CLEAR_FILTER_LABEL,
            color = Color(spec.ACCENT_TERRACOTTA_ARGB),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.4.sp,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            style = TextStyle(
                platformStyle = PlatformTextStyle(includeFontPadding = false),
            ),
        )
    }
}

/**
 * 底部暖棉纸「藏品索引与时间轴」抽屉（风格 100% 统一 `PaperToolTray` / `Editorial` 日系纸品店美学）：
 * - `#F6EFE4` / `#FBF7F0` 暖棉纸面 + `0.6.dp` 顶亮底暗微倒角 + `0.5.dp` 细分隔线；
 * - 动画进度通过 `progressProvider` 下沉至 `graphicsLayer`，零组合期动画委托与零自绘过渡；
 * - 抽屉内缩略图严格采用 `160px` 轻量化尺寸解码（`Precision.INEXACT`）避免大内存抖动。
 */
@Composable
internal fun GalleryTimelineFilterDrawer(
    allMemories: List<MemoryRecord>,
    displayedMemories: List<MemoryRecord>,
    filter: GalleryArchiveFilter,
    progressProvider: () -> Float,
    navBarBottomDp: Dp,
    tactile: TactileEngine?,
    onFilterChange: (GalleryArchiveFilter) -> Unit,
    onSelectRecord: (MemoryRecord) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val spec = GalleryTimelineDrawerSpec
    val sheetShape = remember {
        RoundedCornerShape(
            topStart = spec.SHEET_CORNER_RADIUS_DP.dp,
            topEnd = spec.SHEET_CORNER_RADIUS_DP.dp,
        )
    }
    val cardShape = remember { RoundedCornerShape(spec.CARD_CORNER_RADIUS_DP.dp) }
    val chipShape = remember { RoundedCornerShape(spec.CHIP_CORNER_RADIUS_DP.dp) }
    val bevelBrush = remember {
        Brush.verticalGradient(
            colors = listOf(
                Color(spec.BEVEL_TOP_HIGHLIGHT_ARGB).copy(alpha = spec.BEVEL_TOP_HIGHLIGHT_ALPHA),
                Color(spec.BEVEL_BOTTOM_SHADOW_ARGB).copy(alpha = spec.BEVEL_BOTTOM_SHADOW_ALPHA),
            ),
        )
    }

    val summary = remember(allMemories, filter) {
        GalleryArchiveFilterContract.summarize(allMemories, filter)
    }
    // 抽屉内时间轴保留跨月切换能力：先应用声/文/稀有度筛选再按年月分组；若当前组合筛选总数为 0 则呈现空筛选提示
    val facetFilteredWithoutMonth = remember(allMemories, filter.requireVoice, filter.requireStory, filter.requireRare) {
        GalleryArchiveFilterContract.applyFilter(
            records = allMemories,
            filter = filter.copy(selectedYearMonth = null),
        )
    }
    val timelineGroups = remember(facetFilteredWithoutMonth) {
        GalleryArchiveFilterContract.groupByYearMonth(facetFilteredWithoutMonth)
    }

    Box(modifier = modifier) {
        // 半透暖炭暗幕（graphicsLayer 驱动零重组）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = GalleryArchiveFilterContract.computeDrawerScrimAlpha(progressProvider())
                }
                .background(Color(spec.SCRIM_ARGB))
                .semantics {
                    contentDescription = "轻点空白处关闭藏品索引抽屉"
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
        )

        // 底部暖棉纸抽屉主体
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .graphicsLayer {
                    val progress = progressProvider().coerceIn(0f, 1f)
                    translationY = size.height * GalleryArchiveFilterContract.computeDrawerTranslationYFraction(progress)
                    alpha = progress
                }
                .shadow(
                    elevation = 16.dp,
                    shape = sheetShape,
                    ambientColor = Color(0xFF3E2D1D).copy(alpha = 0.22f),
                    spotColor = Color(0xFF2B1C10).copy(alpha = 0.28f),
                )
                .clip(sheetShape)
                .background(Color(spec.SHEET_BG_ARGB))
                .border(
                    width = spec.BEVEL_WIDTH_DP.dp,
                    brush = bevelBrush,
                    shape = sheetShape,
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(top = 10.dp),
        ) {
            // 顶部极简暖砂把手微条
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(34.dp)
                    .height(3.5.dp)
                    .clip(chipShape)
                    .background(Color(spec.DIVIDER_ARGB).copy(alpha = 0.72f)),
            )

            Spacer(modifier = Modifier.height(12.dp))

            // 抽屉刊头区：眉标 + 衬线主标 + 实时计数 + 清除筛选/收起
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = spec.DRAWER_EYEBROW,
                        color = Color(spec.INK_MUTED_ARGB),
                        fontSize = 9.sp,
                        fontFamily = LifeFonts.TechMono,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 1.6.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            fontFeatureSettings = "tnum",
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                    )
                    Text(
                        text = spec.DRAWER_TITLE,
                        color = Color(spec.INK_PRIMARY_ARGB),
                        fontSize = 20.sp,
                        fontFamily = LifeFonts.DisplaySerif,
                        fontWeight = FontWeight.Normal,
                        letterSpacing = 0.6.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                    )
                }

                Text(
                    text = "${summary.matchedCount}/${summary.totalCount} 张",
                    color = Color(spec.INK_SECONDARY_ARGB),
                    fontSize = 11.sp,
                    fontFamily = LifeFonts.TechMono,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.4.sp,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFeatureSettings = "tnum",
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                )

                if (filter.isActive) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .clip(chipShape)
                            .background(Color(spec.CARD_BG_ARGB))
                            .border(
                                width = spec.BEVEL_WIDTH_DP.dp,
                                color = Color(spec.ACCENT_TERRACOTTA_ARGB).copy(alpha = 0.42f),
                                shape = chipShape,
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button,
                                onClick = {
                                    tactile?.feedback(MechanicalSound.DIAL_TICK, HapticCue.CLICK, volume = 0.48f)
                                    onFilterChange(GalleryArchiveFilter.ALL)
                                },
                            )
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = spec.CLEAR_FILTER_LABEL,
                            color = Color(spec.ACCENT_TERRACOTTA_ARGB),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.3.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                        )
                    }
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(chipShape)
                        .background(Color(spec.CARD_BG_ARGB))
                        .border(
                            width = spec.BEVEL_WIDTH_DP.dp,
                            brush = bevelBrush,
                            shape = chipShape,
                        )
                        .semantics {
                            contentDescription = "关闭藏品索引抽屉"
                        }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = onDismiss,
                        )
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = "收起",
                        color = Color(spec.INK_SECONDARY_ARGB),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.3.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 0.5dp 暖纸细分隔线
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .height(spec.DIVIDER_THICKNESS_DP.dp)
                    .background(Color(spec.DIVIDER_ARGB).copy(alpha = spec.DIVIDER_ALPHA)),
            )

            Spacer(modifier = Modifier.height(12.dp))

            // 快捷筛选胶囊行（支持单选与多维组合）
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 20.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                item(key = "filter_all") {
                    GalleryDrawerFilterChip(
                        label = GalleryArchiveQuickFilter.ALL.label,
                        count = summary.totalCount,
                        selected = !filter.isActive,
                        bevelBrush = bevelBrush,
                        onClick = {
                            tactile?.haptic(HapticCue.TICK)
                            onFilterChange(GalleryArchiveFilter.ALL)
                        },
                    )
                }
                item(key = "filter_voice") {
                    GalleryDrawerFilterChip(
                        label = GalleryArchiveQuickFilter.VOICE.label,
                        count = summary.voiceCount,
                        selected = filter.requireVoice,
                        bevelBrush = bevelBrush,
                        onClick = {
                            tactile?.haptic(HapticCue.TICK)
                            onFilterChange(filter.toggleVoice())
                        },
                    )
                }
                item(key = "filter_story") {
                    GalleryDrawerFilterChip(
                        label = GalleryArchiveQuickFilter.STORY.label,
                        count = summary.storyCount,
                        selected = filter.requireStory,
                        bevelBrush = bevelBrush,
                        onClick = {
                            tactile?.haptic(HapticCue.TICK)
                            onFilterChange(filter.toggleStory())
                        },
                    )
                }
                item(key = "filter_rare") {
                    GalleryDrawerFilterChip(
                        label = GalleryArchiveQuickFilter.RARE.label,
                        count = summary.rareCount,
                        selected = filter.requireRare,
                        bevelBrush = bevelBrush,
                        onClick = {
                            tactile?.haptic(HapticCue.TICK)
                            onFilterChange(filter.toggleRare())
                        },
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 0.5dp 暖纸细分隔线
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .height(spec.DIVIDER_THICKNESS_DP.dp)
                    .background(Color(spec.DIVIDER_ARGB).copy(alpha = spec.DIVIDER_ALPHA)),
            )

            // 按年月分组时间轴列表（含空筛选态优雅索引签提示）
            LazyColumn(
                contentPadding = PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    top = 12.dp,
                    bottom = navBarBottomDp + 20.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
            ) {
                if (displayedMemories.isEmpty()) {
                    item(key = "drawer_empty_filter") {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(cardShape)
                                .background(Color(spec.CARD_BG_ARGB))
                                .border(
                                    width = spec.BEVEL_WIDTH_DP.dp,
                                    brush = bevelBrush,
                                    shape = cardShape,
                                )
                                .padding(horizontal = 20.dp, vertical = 22.dp),
                        ) {
                            Text(
                                text = spec.EMPTY_FILTER_EYEBROW,
                                color = Color(spec.INK_MUTED_ARGB),
                                fontSize = 9.5.sp,
                                fontFamily = LifeFonts.TechMono,
                                fontWeight = FontWeight.Medium,
                                letterSpacing = 1.6.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(
                                    fontFeatureSettings = "tnum",
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                ),
                            )
                            Text(
                                text = spec.EMPTY_FILTER_TITLE,
                                color = Color(spec.INK_PRIMARY_ARGB),
                                fontSize = 15.sp,
                                fontFamily = LifeFonts.DisplaySerif,
                                fontWeight = FontWeight.Normal,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                ),
                            )
                            Text(
                                text = spec.EMPTY_FILTER_SUBTITLE,
                                color = Color(spec.INK_MUTED_ARGB),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Normal,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                ),
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .clip(chipShape)
                                    .background(Color(spec.CHIP_SELECTED_BG_ARGB))
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        role = Role.Button,
                                        onClick = {
                                            tactile?.feedback(MechanicalSound.DIAL_TICK, HapticCue.CLICK, volume = 0.50f)
                                            onFilterChange(GalleryArchiveFilter.ALL)
                                        },
                                    )
                                    .padding(horizontal = 16.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    text = "重置筛选 · 查看全部",
                                    color = Color(spec.CHIP_SELECTED_TEXT_ARGB),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    letterSpacing = 0.4.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    style = TextStyle(
                                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                                    ),
                                )
                            }
                        }
                    }
                }

                items(
                    items = timelineGroups,
                    key = { group -> "month_${group.yearMonth}" },
                ) { group ->
                    val isMonthSelected = filter.selectedYearMonth == group.yearMonth
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(cardShape)
                            .background(Color(spec.CARD_BG_ARGB))
                            .border(
                                width = spec.BEVEL_WIDTH_DP.dp,
                                brush = if (isMonthSelected) {
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color(spec.ACCENT_TERRACOTTA_ARGB).copy(alpha = 0.52f),
                                            Color(spec.ACCENT_TERRACOTTA_ARGB).copy(alpha = 0.28f),
                                        ),
                                    )
                                } else {
                                    bevelBrush
                                },
                                shape = cardShape,
                            )
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Button,
                                    onClick = {
                                        tactile?.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.44f)
                                        onFilterChange(filter.toggleYearMonth(group.yearMonth))
                                    },
                                ),
                        ) {
                            Text(
                                text = group.formatHeader(),
                                color = Color(spec.INK_PRIMARY_ARGB),
                                fontSize = 12.5.sp,
                                fontFamily = LifeFonts.TechMono,
                                fontWeight = FontWeight.Medium,
                                letterSpacing = 0.6.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(
                                    fontFeatureSettings = "tnum",
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                ),
                                modifier = Modifier.weight(1f),
                            )
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .clip(chipShape)
                                    .background(
                                        if (isMonthSelected) {
                                            Color(spec.ACCENT_TERRACOTTA_ARGB)
                                        } else {
                                            Color(spec.SHEET_BG_ARGB)
                                        },
                                    )
                                    .border(
                                        width = spec.BEVEL_WIDTH_DP.dp,
                                        color = if (isMonthSelected) {
                                            Color(spec.ACCENT_TERRACOTTA_ARGB)
                                        } else {
                                            Color(spec.DIVIDER_ARGB).copy(alpha = 0.6f)
                                        },
                                        shape = chipShape,
                                    )
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = if (isMonthSelected) "已选此月" else "按月筛选",
                                    color = if (isMonthSelected) {
                                        Color(spec.CHIP_SELECTED_TEXT_ARGB)
                                    } else {
                                        Color(spec.INK_SECONDARY_ARGB)
                                    },
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                    letterSpacing = 0.3.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    style = TextStyle(
                                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                                    ),
                                )
                            }
                        }

                        // 该月轻量缩略条目横向预览带（点击直接定位并展开对应明信片）
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            items(
                                items = group.records,
                                key = { rec -> "thumb_${group.yearMonth}_${rec.id}" },
                            ) { record ->
                                val thumbRequest = remember(record.photoPath) {
                                    ImageRequest.Builder(context)
                                        .data(File(record.photoPath))
                                        .size(spec.THUMB_DECODE_PX)
                                        .precision(Precision.INEXACT)
                                        .crossfade(false)
                                        .build()
                                }
                                val dayLabel = remember(record.timestampMillis) {
                                    GalleryArchiveFilterContract.formatShortMonthDay(record.timestampMillis)
                                }
                                val hasVoice = GalleryArchiveFilterContract.hasVoice(record)
                                val hasStory = GalleryArchiveFilterContract.hasStory(record)
                                val isRare = GalleryArchiveFilterContract.isRare(record)
                                val thumbShape = remember { RoundedCornerShape(8.dp) }
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier
                                        .width(spec.THUMB_WIDTH_DP.dp)
                                        .semantics {
                                            contentDescription = "打开 ${group.yearMonth} 的明信片 $dayLabel"
                                        }
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            role = Role.Button,
                                            onClick = { onSelectRecord(record) },
                                        ),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(
                                                width = spec.THUMB_WIDTH_DP.dp,
                                                height = spec.THUMB_HEIGHT_DP.dp,
                                            )
                                            .clip(thumbShape)
                                            .background(Color(spec.SHEET_BG_ARGB))
                                            .border(
                                                width = spec.BEVEL_WIDTH_DP.dp,
                                                brush = bevelBrush,
                                                shape = thumbShape,
                                            ),
                                    ) {
                                        AsyncImage(
                                            model = thumbRequest,
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        Text(
                                            text = dayLabel,
                                            color = Color(spec.INK_MUTED_ARGB),
                                            fontSize = 9.sp,
                                            fontFamily = LifeFonts.TechMono,
                                            fontWeight = FontWeight.Normal,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                            style = TextStyle(
                                                fontFeatureSettings = "tnum",
                                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                                            ),
                                        )
                                        if (hasVoice) {
                                            Box(
                                                modifier = Modifier
                                                    .size(4.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(spec.ACCENT_TERRACOTTA_ARGB)),
                                            )
                                        }
                                        if (hasStory) {
                                            Box(
                                                modifier = Modifier
                                                    .size(4.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(spec.INK_SECONDARY_ARGB).copy(alpha = 0.72f)),
                                            )
                                        }
                                        if (isRare) {
                                            val rarityColor = record.rating?.resolvedRarity()?.primaryColor
                                                ?: Color(0xFFC8925A)
                                            Box(
                                                modifier = Modifier
                                                    .size(4.dp)
                                                    .clip(CircleShape)
                                                    .background(rarityColor),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GalleryDrawerFilterChip(
    label: String,
    count: Int,
    selected: Boolean,
    bevelBrush: Brush,
    onClick: () -> Unit,
) {
    val spec = GalleryTimelineDrawerSpec
    val chipShape = remember { RoundedCornerShape(spec.CHIP_CORNER_RADIUS_DP.dp) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
            .clip(chipShape)
            .background(
                if (selected) Color(spec.CHIP_SELECTED_BG_ARGB) else Color(spec.CHIP_UNSELECTED_BG_ARGB),
            )
            .border(
                width = spec.BEVEL_WIDTH_DP.dp,
                brush = if (selected) {
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFFFF6E8).copy(alpha = 0.24f),
                            Color(0xFF000000).copy(alpha = 0.42f),
                        ),
                    )
                } else {
                    bevelBrush
                },
                shape = chipShape,
            )
            .semantics {
                contentDescription = "$label $count 张"
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            color = if (selected) Color(spec.CHIP_SELECTED_TEXT_ARGB) else Color(spec.INK_PRIMARY_ARGB),
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            letterSpacing = 0.3.sp,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(
                platformStyle = PlatformTextStyle(includeFontPadding = false),
            ),
        )
        Text(
            text = "$count",
            color = if (selected) {
                Color(spec.CHIP_SELECTED_TEXT_ARGB).copy(alpha = 0.78f)
            } else {
                Color(spec.INK_MUTED_ARGB)
            },
            fontSize = 10.5.sp,
            fontFamily = LifeFonts.TechMono,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(
                fontFeatureSettings = "tnum",
                platformStyle = PlatformTextStyle(includeFontPadding = false),
            ),
        )
    }
}

