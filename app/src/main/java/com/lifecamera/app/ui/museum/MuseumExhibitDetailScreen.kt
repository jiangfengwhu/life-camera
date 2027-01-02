package com.lifecamera.app.ui.museum

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.lifecamera.app.LifeCameraApplication
import com.lifecamera.app.R
import com.lifecamera.app.ui.theme.LifeFonts
import com.lifecamera.app.audio.CassetteAudioController
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.PaperJournalStorage
import com.lifecamera.app.data.PhotoExifSnapshot
import com.lifecamera.app.data.PhotoStorage
import com.lifecamera.app.data.VoiceMemoStorage
import com.lifecamera.app.shaders.PhotoDissolveRebuildShader
import com.lifecamera.app.ui.accessibility.ReducedMotionAdaptationSpec
import com.lifecamera.app.ui.accessibility.ReducedMotionPolicy
import com.lifecamera.app.ui.detail.CassetteDeckPhase
import com.lifecamera.app.ui.detail.EditorialShareCardRenderer
import com.lifecamera.app.ui.detail.PostcardFlipAndCassetteContract
import com.lifecamera.app.ui.detail.ShareCardStyle
import com.lifecamera.app.ui.detail.ShareCardStylePreference
import com.lifecamera.app.ui.journal.PaperJournalCanvasOverlay
import com.lifecamera.app.ui.journal.PaperJournalDocument
import com.lifecamera.app.ui.journal.PaperJournalReadOnlyOverlay
import com.lifecamera.app.ui.journal.PaperJournalUiState
import com.lifecamera.app.ui.journal.PaperToolTray
import com.lifecamera.app.ui.perf.CraftRenderBudget
import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.perf.ThermalAndBatteryCraftContract
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * 实体相片载体材质主题（与持久化 `frameStyle` / `matTheme` 及既有契约测试严格兼容）。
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
 * 明信片回架入槽坐标对齐、锁定与视觉收敛纯数学辅助（供详情页与 JVM 单测共同校验）。
 */
internal object PutBackHandoffMath {
    const val MIN_VALID_SLOT_WIDTH_PX: Float = 10f
    const val START_SCALE_MIN: Float = 0.28f
    const val START_SCALE_MAX: Float = 0.90f
    const val DEFAULT_FALLBACK_START_SCALE: Float = 0.46f
    const val PUT_BACK_ARC_PEAK_LIFT_DP: Float = 14f
    const val CARD_SHADOW_EXPANDED_DP: Float = 28f
    const val CARD_SHADOW_SLOT_DP: Float = 2f
    const val PUT_BACK_HANDOFF_START_PROGRESS: Float = 0.10f
    const val OPEN_CARD_BORDER_DP: Float = 10f
    const val SLOT_CARD_BORDER_DP: Float = 4f
    const val OPEN_CARD_CORNER_DP: Float = 2f
    const val SLOT_CARD_CORNER_DP: Float = 1.5f

    fun resolveLatchedOriginRect(
        currentLatched: Rect?,
        incomingRect: Rect?,
        isSlotHandedOff: Boolean,
    ): Rect? {
        if (isSlotHandedOff) return currentLatched
        if (incomingRect != null && incomingRect.width > MIN_VALID_SLOT_WIDTH_PX) {
            return incomingRect
        }
        return currentLatched
    }

    fun computeFallbackStageCenterY(
        screenHeightPx: Float,
        topPadPx: Float,
        bottomPadPx: Float,
    ): Float {
        return topPadPx + (screenHeightPx - topPadPx - bottomPadPx) * 0.5f
    }

    fun computeStartScale(
        originWidthPx: Float?,
        targetCardWidthPx: Float,
    ): Float {
        if (originWidthPx == null || originWidthPx <= MIN_VALID_SLOT_WIDTH_PX || targetCardWidthPx <= 1f) {
            return DEFAULT_FALLBACK_START_SCALE
        }
        return (originWidthPx / targetCardWidthPx).coerceIn(START_SCALE_MIN, START_SCALE_MAX)
    }

    fun computeDynamicShadowElevationDp(progress: Float): Float {
        val p = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f
        return CARD_SHADOW_SLOT_DP + (CARD_SHADOW_EXPANDED_DP - CARD_SHADOW_SLOT_DP) * p
    }

    /**
     * 计算屏幕像素级等效白边内边距（dp）：
     * 当 `p = 0f` 时返回 `slotBorderDp / safeStartScale`，叠乘 `startScale` 后屏幕实际白边严格等于 `slotBorderDp`（4.0dp），
     * 彻底消除交接瞬间白边从 1.47dp 暴涨至 4.0dp 的内缩跳变。
     */
    fun computeEquivalentBorderPaddingDp(
        progress: Float,
        startScale: Float,
        openBorderDp: Float = OPEN_CARD_BORDER_DP,
        slotBorderDp: Float = SLOT_CARD_BORDER_DP,
    ): Float {
        val p = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f
        val safeStartScale = if (startScale.isFinite()) {
            startScale.coerceIn(START_SCALE_MIN, START_SCALE_MAX)
        } else {
            DEFAULT_FALLBACK_START_SCALE
        }
        val currentScale = safeStartScale + (1f - safeStartScale) * p
        val targetScreenBorderDp = slotBorderDp + (openBorderDp - slotBorderDp) * p
        return targetScreenBorderDp / currentScale
    }

    /**
     * 计算屏幕像素级等效裁纸圆角（dp）：
     * 当 `p = 0f` 时返回 `slotCornerDp / safeStartScale`，叠乘 `startScale` 后屏幕实际圆角严格等于 `slotCornerDp`（1.5dp）。
     */
    fun computeEquivalentCornerRadiusDp(
        progress: Float,
        startScale: Float,
        openCornerDp: Float = OPEN_CARD_CORNER_DP,
        slotCornerDp: Float = SLOT_CARD_CORNER_DP,
    ): Float {
        val p = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f
        val safeStartScale = if (startScale.isFinite()) {
            startScale.coerceIn(START_SCALE_MIN, START_SCALE_MAX)
        } else {
            DEFAULT_FALLBACK_START_SCALE
        }
        val currentScale = safeStartScale + (1f - safeStartScale) * p
        val targetScreenCornerDp = slotCornerDp + (openCornerDp - slotCornerDp) * p
        return targetScreenCornerDp / currentScale
    }

    /**
     * 计算回架末段（`p <= 0.10f`）上层浮卡在 `graphicsLayer` 中的平滑溶出透明度：
     * - 非回架阶段（`!isReturningToRack`）或 `p >= 0.10f` 严格返回 `1f`；
     * - 回架最后 10% 尾段线性溶出至 `0f`，使位于金属前挡丝后方的真实槽位卡片柔和显露，视觉呈现前挡丝平滑扣住卡片下沿。
     */
    fun computeFloatingCardHandoffAlpha(
        progress: Float,
        isReturningToRack: Boolean,
    ): Float {
        if (!isReturningToRack) return 1f
        if (!progress.isFinite()) return 0f
        val p = progress.coerceIn(0f, 1f)
        if (p >= PUT_BACK_HANDOFF_START_PROGRESS) return 1f
        return (p / PUT_BACK_HANDOFF_START_PROGRESS).coerceIn(0f, 1f)
    }
}

/**
 * 计算明信片 3D 翻面「纸面动态漫反射扫光（Fresnel Sweep）」高光透明度：
 * - 正面翻转段 `15°..75°` 与背面翻转段 `105°..165°` 随翻面角按正弦曲线平滑起伏，中段（`45° / 135°`）达到峰值 `0.09f`；
 * - 在 `0° / 90° / 180°` 及非扫光角区间严格归零（`0f`），确保静止态与 90° 硬切瞬间完全纯净无残留。
 */
internal fun computeFlipSweepHighlightAlpha(rotationYDeg: Float): Float {
    if (!rotationYDeg.isFinite()) return 0f
    val deg = rotationYDeg.coerceIn(0f, 180f)
    val t = when {
        deg > 15f && deg < 75f -> (deg - 15f) / 60f
        deg > 105f && deg < 165f -> (deg - 105f) / 60f
        else -> return 0f
    }
    return (sin(t * PI).toFloat().coerceAtLeast(0f)) * 0.09f
}

/**
 * 计算明信片 3D 翻面「纸面动态漫反射扫光（Fresnel Sweep）」横向扫光中心归一化位置（`0.15f..0.85f`）：
 * - 在 `15°..75°` 与 `105°..165°` 区间内随翻面角线性掠过卡面（`45° / 135°` 位于卡面正中 `0.50f`）。
 */
internal fun computeFlipSweepCenterFraction(rotationYDeg: Float): Float {
    if (!rotationYDeg.isFinite()) return 0.5f
    val deg = rotationYDeg.coerceIn(0f, 180f)
    return when {
        deg <= 15f -> 0.15f
        deg < 75f -> 0.15f + ((deg - 15f) / 60f) * 0.70f
        deg <= 90f -> 0.85f
        deg <= 105f -> 0.15f
        deg < 165f -> 0.15f + ((deg - 105f) / 60f) * 0.70f
        else -> 0.85f
    }
}

/**
 * 解析详情页左上角状态胶囊副标签（零新增 UI 自然唤起翻面留声）：
 * - 背面态（`isShowingBackFace == true`）：固定 `"背面"`；
 * - 正面态且既无故事文本也无语音留声（`!hasStory && !hasVoiceMemo`）：升级为 `"翻面留声"`；
 * - 正面态且已写入故事或录下语音：自动恢复为克制的 `"正面"`。
 */
internal fun resolveDetailTopFaceLabel(
    isShowingBackFace: Boolean,
    hasStory: Boolean,
    hasVoiceMemo: Boolean,
): String {
    if (isShowingBackFace) return "背面"
    return if (!hasStory && !hasVoiceMemo) "翻面留声" else "正面"
}

/**
 * 格式化晒图预览一键「复制配文」发帖文案（去 AI 味，适配小红书/朋友圈直发）：
 * - 有地点：`「故事正文」 · 地点 #像诉`
 * - 无地点：`「故事正文」 #像诉`
 * - 空故事返回空串。
 */
internal fun formatShareCaptionForClipboard(
    story: String?,
    location: String?,
): String {
    val cleanStory = story?.trim().orEmpty()
    if (cleanStory.isEmpty()) return ""
    val cleanLocation = location?.trim().orEmpty()
    return if (cleanLocation.isNotEmpty()) {
        "「$cleanStory」 · $cleanLocation #像诉"
    } else {
        "「$cleanStory」 #像诉"
    }
}

internal const val SHARE_PREVIEW_HORIZONTAL_SWIPE_THRESHOLD_DP: Float = 56f
internal const val SHARE_PREVIEW_HORIZONTAL_DOMINANCE_RATIO: Float = 1.35f

/**
 * 判定 3:4 晒图预览卡片左右轻滑是否触发「暖棉纸 ↔ 暗房黑胶」零延迟皮肤切换：
 * - 非有限输入或非正阈值/主导比直接拦截返回 `null`；
 * - 须同时满足横向位移 `|totalDragX| > thresholdPx` 且横向主导 `|totalDragX| > |totalDragY| * dominanceRatio`；
 * - 向左或向右轻滑均在 `WARM_COTTON ↔ DARKROOM_VINYL` 间双向切换，有效拦截斜向与短距误触。
 */
internal fun resolveSharePreviewHorizontalSwipeTargetStyle(
    totalDragX: Float,
    totalDragY: Float,
    thresholdPx: Float,
    currentStyle: ShareCardStyle,
    dominanceRatio: Float = SHARE_PREVIEW_HORIZONTAL_DOMINANCE_RATIO,
): ShareCardStyle? {
    if (!totalDragX.isFinite() || !totalDragY.isFinite() || !thresholdPx.isFinite() || !dominanceRatio.isFinite()) {
        return null
    }
    if (thresholdPx <= 0f || dominanceRatio <= 0f) return null
    val absX = abs(totalDragX)
    val absY = abs(totalDragY)
    if (absX <= thresholdPx || absX <= absY * dominanceRatio) return null
    return when (currentStyle) {
        ShareCardStyle.WARM_COTTON -> ShareCardStyle.DARKROOM_VINYL
        ShareCardStyle.DARKROOM_VINYL -> ShareCardStyle.WARM_COTTON
    }
}

internal const val DETAIL_SWIPE_DOWN_PUT_BACK_THRESHOLD_DP: Float = 84f
internal const val DETAIL_SWIPE_DOWN_VERTICAL_DOMINANCE_RATIO: Float = 1.4f
internal const val DETAIL_SWIPE_DOWN_MIN_SCALE: Float = 0.96f
internal const val DETAIL_SWIPE_DOWN_MAX_OVERSHOOT_FACTOR: Float = 1.65f

internal data class DetailSwipeDownTransform(
    val translationYPx: Float,
    val scale: Float,
    val progress: Float,
)

/**
 * 计算详情页单手下滑放回手势的阻尼跟手位移（`translationYPx`）与微缩比（`1.0f → 0.96f`）：
 * - 非正值或非有限输入返回恒等变换（`0f, 1f, 0f`）；
 * - 阈值（`84.dp`）以内按 `0.85f` 系数提供柔和 1:1 阻尼跟手；
 * - 越过阈值后进入渐进弹性阻尼区，避免卡面滑离可视区域；
 * - 缩放比随归一化进度平滑微缩至 `0.96f`。
 */
internal fun computeDetailSwipeDownTransform(
    rawDragY: Float,
    thresholdPx: Float,
): DetailSwipeDownTransform {
    if (!rawDragY.isFinite() || !thresholdPx.isFinite() || rawDragY <= 0f || thresholdPx <= 0f) {
        return DetailSwipeDownTransform(translationYPx = 0f, scale = 1f, progress = 0f)
    }
    val normalized = (rawDragY / thresholdPx).coerceIn(0f, 1f)
    val dampedTranslationY = if (rawDragY <= thresholdPx) {
        rawDragY * 0.85f
    } else {
        val baseY = thresholdPx * 0.85f
        val extra = rawDragY - thresholdPx
        val maxExtra = thresholdPx * (DETAIL_SWIPE_DOWN_MAX_OVERSHOOT_FACTOR - 0.85f)
        baseY + maxExtra * (extra / (extra + thresholdPx))
    }
    val scale = 1f - (1f - DETAIL_SWIPE_DOWN_MIN_SCALE) * normalized
    return DetailSwipeDownTransform(
        translationYPx = dampedTranslationY,
        scale = scale.coerceIn(DETAIL_SWIPE_DOWN_MIN_SCALE, 1f),
        progress = normalized,
    )
}

/**
 * 判定详情页单手下滑手势是否满足「轻滑下拉放回架上」触发条件：
 * - 仅在允许交互态（`!isBackEditing && !isJournalEditing && !isSharePreviewOpen` 且未录音/未归位）生效；
 * - 纵向累计下滑距离严格大于 `thresholdPx`（`84.dp`）；
 * - 纵向主导比 `abs(totalY) > abs(totalX) * 1.4f`，不干扰横向 3D 翻面拖动手势与背面输入框滚动。
 */
internal fun shouldTriggerDetailSwipeDownPutBack(
    totalX: Float,
    totalY: Float,
    thresholdPx: Float,
    canDismissBySwipeDown: Boolean,
): Boolean {
    if (!canDismissBySwipeDown) return false
    if (!totalX.isFinite() || !totalY.isFinite() || !thresholdPx.isFinite() || thresholdPx <= 0f) {
        return false
    }
    return totalY > thresholdPx && abs(totalY) > abs(totalX) * DETAIL_SWIPE_DOWN_VERTICAL_DOMINANCE_RATIO
}

/**
 * 当前会话是否已经完成过至少一次明信片翻面（首次翻面后常驻隐藏正面提示，回归蓝本 k09 极简留白）。
 */
private var hasFlippedPostcardInSession: Boolean = false

/**
 * 背面编辑态软键盘上抬隔离作用域（零整页重组）：
 * - 仅当 `isShowingBackFace && isBackEditing` 激活时才在独立轻量 Composable 作用域内读取 `WindowInsets.ime`，
 *   避免软键盘每帧弹起/收起触发顶层 `MuseumExhibitDetailScreen` 整页重组；
 * - 静态只读态（`!isBackEditing`）下跳过 `WindowInsets.ime` 读取并严格维持 `0.dp`（`0f` 位移）与零额外计算；
 * - 经 `animateDpAsState(spring(0.84f, 380f))` 封顶折算（上限 `96.dp`）后通过 `snapshotFlow` 写入外部 `MutableState<Dp>`，
 *   供明信片主体与投影在 `graphicsLayer { translationY }` 阶段延迟读取。
 */
@Composable
private fun BackEditImeLiftObserver(
    isShowingBackFace: Boolean,
    isBackEditing: Boolean,
    liftDpState: MutableState<Dp>,
) {
    val density = LocalDensity.current
    val imeBottomDp = if (isShowingBackFace && isBackEditing) {
        with(density) { WindowInsets.ime.getBottom(this).toDp() }
    } else {
        0.dp
    }
    val backEditImeLiftDpState = animateDpAsState(
        targetValue = if (isShowingBackFace && isBackEditing && imeBottomDp > 0.dp) {
            (imeBottomDp * 0.35f).coerceAtMost(96.dp)
        } else {
            0.dp
        },
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 380f),
        label = "backEditImeLiftDp",
    )
    LaunchedEffect(backEditImeLiftDpState, liftDpState) {
        snapshotFlow { backEditImeLiftDpState.value }.collect { currentLiftDp ->
            if (liftDpState.value != currentLiftDp) {
                liftDpState.value = currentLiftDp
            }
        }
    }
}

/**
 * 1:1 复刻 `docs/书架.mp4` 的原位抽卡 + 架体景深虚化 + 3D 翻面复古邮票明信片详情页（零 Compose Canvas 绘制）：
 * - 背景直接渲染与首页共享同一角度/滚距的暖光灰泥墙与 3D 明信片架（被抽出的槽位真实空出），
 *   并在 420ms 弹簧动效中平滑施加 `Modifier.blur(10.dp)` 景深虚化；
 * - 顶部沿用完全相同的「像诉明信片架」编辑衬线抬头，状态胶囊平滑切换为 `{日期} · 正面` / `{日期} · 背面留声`；
 * - 明信片从原槽位先向上抽出丝槽再平滑飞至屏幕正中放大（约 66% 屏宽，`aspectRatio = 0.69f`）；
 * - 点击卡片或左右轻扫触发流畅 3D Y 轴翻面（`0° -> 180°`，`dampingRatio = 0.78f, stiffness = 210f`），
 *   正面暖米纸边框 + 高清照片 + 有声微雕黑胶印记，背面复古再生微点纹米褐明信片 + 锯齿邮票/波浪邮戳 + 深蓝钢笔手写 + 留声条；
 * - 底部居中标志性深炭黑圆角胶囊「放回架上」（点击或点击虚化背景/返回键均先播放丝滑归位动画再返回首页），右侧克制小圆钮提供更多菜单。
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
    autoDevelopAndPutBack: Boolean = false,
    tiltXProvider: () -> Float = { 0f },
    tiltYProvider: () -> Float = { 0f },
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    craftRenderBudget: CraftRenderBudget = ThermalAndBatteryCraftContract.budgetFor(CraftRenderTier.ULTRA),
    motionPolicy: ReducedMotionPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(
        ReducedMotionAdaptationSpec.DEFAULT_DURATION_SCALE,
    ),
    debugPutBackProgressOverride: Float? = null,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()

    // 保持深色状态栏图标，与暖光顶雾 100% 统一
    LaunchedEffect(view) {
        val window = view.context.findDetailHostActivity()?.window
        window?.let { WindowCompat.getInsetsController(it, view).isAppearanceLightStatusBars = true }
    }

    val statusBarTopDp = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
    val navBarBottomDp = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }

    val safeRecords = remember(records, record) {
        if (records.isNotEmpty()) records else listOf(record)
    }
    val activeRecord = record
    val activeExhibitNumber = remember(safeRecords, activeRecord.id, exhibitNumber) {
        val idx = safeRecords.indexOfFirst { it.id == activeRecord.id }
        if (idx >= 0) idx + 1 else exhibitNumber.coerceAtLeast(1)
    }

    var isFlippedToBack by remember(activeRecord.id) { mutableStateOf(false) }
    var isBackEditing by remember(activeRecord.id) { mutableStateOf(false) }
    var isJournalEditing by remember(activeRecord.id) { mutableStateOf(false) }
    var isMoreMenuOpen by remember(activeRecord.id) { mutableStateOf(false) }
    var isReturningToRack by remember(activeRecord.id) { mutableStateOf(debugPutBackProgressOverride != null) }
    var isSlotHandedOff by remember(activeRecord.id) { mutableStateOf(false) }
    var latchedOriginRect by remember(activeRecord.id) {
        mutableStateOf(PostcardRackSharedState.pulledOutSlotRect)
    }
    LaunchedEffect(PostcardRackSharedState.pulledOutSlotRect, isSlotHandedOff) {
        latchedOriginRect = PutBackHandoffMath.resolveLatchedOriginRect(
            currentLatched = latchedOriginRect,
            incomingRect = PostcardRackSharedState.pulledOutSlotRect,
            isSlotHandedOff = isSlotHandedOff,
        )
    }
    // 若进入详情页时背景书架存在非 90° 整数倍残余偏角，后台平滑归正至最近 90° 整数面以保证回落角度严丝合缝
    LaunchedEffect(activeRecord.id) {
        val initialYaw = PostcardRackSharedState.rackYawDegrees
        val snappedYaw = PostcardRackContract.computeSnapTargetYawDegrees(
            currentYawDegrees = initialYaw,
            velocityDegPerSec = 0f,
        )
        if (abs(snappedYaw - initialYaw) > 0.05f) {
            if (motionPolicy.useInstantDeckSnap) {
                PostcardRackSharedState.rackYawDegrees = snappedYaw
            } else {
                val alignAnim = Animatable(initialYaw)
                alignAnim.animateTo(
                    targetValue = snappedYaw,
                    animationSpec = spring(
                        dampingRatio = 0.92f,
                        stiffness = 260f,
                        visibilityThreshold = 0.05f,
                    ),
                ) {
                    PostcardRackSharedState.rackYawDegrees = value
                }
                PostcardRackSharedState.rackYawDegrees = snappedYaw
            }
        }
    }
    var storyDraft by remember(activeRecord.id) { mutableStateOf(activeRecord.note) }
    var locationDraft by remember(activeRecord.id) { mutableStateOf(activeRecord.location) }
    var isStorySaving by remember(activeRecord.id) { mutableStateOf(false) }
    var isExportingToGallery by remember(activeRecord.id) { mutableStateOf(false) }
    var isPreparingShare by remember(activeRecord.id) { mutableStateOf(false) }
    var isSharePreviewOpen by remember(activeRecord.id) { mutableStateOf(false) }
    var isDismissingSharePreview by remember(activeRecord.id) { mutableStateOf(false) }
    var isSharePreviewLoading by remember(activeRecord.id) { mutableStateOf(false) }
    var isSavingShareCard by remember(activeRecord.id) { mutableStateOf(false) }
    var isShareCardSavedSuccess by remember(activeRecord.id) { mutableStateOf(false) }
    var shareCardSavedResetJob by remember(activeRecord.id) { mutableStateOf<Job?>(null) }
    var selectedShareCardStyle by remember(activeRecord.id) {
        mutableStateOf(ShareCardStylePreference.readPreferredStyle(context))
    }
    var sharePreviewBitmap by remember(activeRecord.id) { mutableStateOf<Bitmap?>(null) }
    var sharePreviewRenderJob by remember(activeRecord.id) { mutableStateOf<Job?>(null) }
    val sharePreviewProgress = remember(activeRecord.id) { Animatable(0f) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    // 新拍/新导入照片详情页自动像素针瀑布显影 -> 赏片停顿 -> 自动丝滑回架状态（0.002f 跨过 IDLE_START_THRESHOLD 防首帧闪原图）
    var autoPutBackCancelled by remember(activeRecord.id, autoDevelopAndPutBack) { mutableStateOf(false) }
    val developProgressAnim = remember(activeRecord.id, autoDevelopAndPutBack) {
        Animatable(if (autoDevelopAndPutBack && !motionPolicy.useInstantDeckSnap) 0.002f else 1f)
    }
    val developTimeSecondsState = remember(activeRecord.id) { mutableFloatStateOf(0f) }
    val developProgressProvider = remember(developProgressAnim) { { developProgressAnim.value } }
    val developTimeSecondsProvider = remember(developTimeSecondsState) { { developTimeSecondsState.floatValue } }
    val developSettleBreathScale = remember(activeRecord.id) { Animatable(1f) }

    var exifSnapshot by remember(activeRecord.id) { mutableStateOf<PhotoExifSnapshot?>(null) }
    LaunchedEffect(activeRecord.id, activeRecord.photoPath) {
        exifSnapshot = PhotoStorage.readPhotoExifSnapshot(activeRecord.photoPath)
    }

    // 抽卡入场 / 归位退场进度：0f（在架体原槽位中）↔ 1f（屏幕正中放大 + 背景架体虚化 10dp）
    // 自动显影模式下直接以大卡居中形态进入（1f），显影完成后自动丝滑回架
    val pullOutProgress = remember(activeRecord.id, autoDevelopAndPutBack) {
        Animatable(
            debugPutBackProgressOverride?.coerceIn(0f, 1f)
                ?: if (motionPolicy.useInstantDeckSnap || autoDevelopAndPutBack) 1f else 0f,
        )
    }
    // 底部「放回架上」胶囊独立退出透明度：点击放回时与翻正/入槽三轨并行退场
    val putBackCapsuleExitAlpha = remember(activeRecord.id) {
        Animatable(if (debugPutBackProgressOverride != null && debugPutBackProgressOverride < 0.99f) 0f else 1f)
    }
    LaunchedEffect(activeRecord.id, autoDevelopAndPutBack, debugPutBackProgressOverride) {
        if (debugPutBackProgressOverride != null) {
            val clamped = debugPutBackProgressOverride.coerceIn(0f, 1f)
            isReturningToRack = true
            isSlotHandedOff = false
            PostcardRackSharedState.pulledOutRecordId = activeRecord.id
            pullOutProgress.snapTo(clamped)
            putBackCapsuleExitAlpha.snapTo(if (clamped >= 0.99f) 1f else 0f)
            return@LaunchedEffect
        }
        PostcardRackSharedState.pulledOutRecordId = activeRecord.id
        putBackCapsuleExitAlpha.snapTo(1f)
        if (motionPolicy.useInstantDeckSnap || autoDevelopAndPutBack) {
            pullOutProgress.snapTo(1f)
        } else {
            pullOutProgress.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.80f,
                    stiffness = 220f,
                ),
            )
        }
    }

    // 若历史记录 location 为空，后台静默读取 EXIF GPS 并反向解析真实中文地名
    LaunchedEffect(activeRecord.id, activeRecord.photoPath) {
        if (activeRecord.location.isNotBlank() || locationDraft.isNotBlank()) return@LaunchedEffect
        val resolved = PhotoStorage.resolvePhotoLocationName(context, activeRecord.photoPath)
        if (resolved.isNotBlank() && locationDraft.isBlank()) {
            locationDraft = resolved
            onSaveRecord(activeRecord.copy(location = resolved))
        }
    }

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

    // 留声音频控制器与实时波形电平驱动
    val audioController = remember(context) { CassetteAudioController(context) }
    var hasVoiceMemo by remember(activeRecord.id, activeRecord.voiceMemoPath) {
        mutableStateOf(
            !activeRecord.voiceMemoPath.isNullOrBlank() ||
                VoiceMemoStorage.hasVoiceMemoSync(context, activeRecord.id),
        )
    }
    var cassettePhase by remember(activeRecord.id) {
        mutableStateOf(if (hasVoiceMemo) CassetteDeckPhase.IDLE_RECORDED else CassetteDeckPhase.IDLE_EMPTY)
    }
    // 保留高精度内部毫秒计数供停录落盘使用，界面仅订阅整秒 Compose 状态，将录/放文本重组频率从 60Hz 压降至 1Hz
    val elapsedMsHolder = remember(activeRecord.id) { ElapsedMsHolder() }
    var displayElapsedSec by remember(activeRecord.id) { mutableLongStateOf(0L) }
    fun resetElapsedTime() {
        elapsedMsHolder.rawElapsedMs = 0L
        if (displayElapsedSec != 0L) {
            displayElapsedSec = 0L
        }
    }
    var totalDurationMs by remember(activeRecord.id, activeRecord.voiceDurationMs) {
        mutableLongStateOf(activeRecord.voiceDurationMs.coerceAtLeast(0L))
    }
    LaunchedEffect(activeRecord.id, hasVoiceMemo) {
        if (hasVoiceMemo && totalDurationMs <= 0L) {
            val dur = VoiceMemoStorage.readVoiceMemoDurationMs(context, activeRecord.id)
            if (dur > 0L) {
                totalDurationMs = dur
                if (activeRecord.voiceDurationMs != dur) {
                    val voicePath = activeRecord.voiceMemoPath
                        ?: VoiceMemoStorage.voiceMemoFile(context, activeRecord.id)
                            .takeIf { it.isFile && it.length() > 0L }
                            ?.absolutePath
                    onSaveRecord(
                        activeRecord.copy(
                            note = storyDraft,
                            location = locationDraft,
                            voiceMemoPath = voicePath,
                            voiceDurationMs = dur,
                        ),
                    )
                }
            }
        }
    }
    val vuBarStates = remember(activeRecord.id) { Array(14) { mutableFloatStateOf(0.14f) } }
    val vuLevelProvider: (Int) -> Float = remember(activeRecord.id) {
        { idx -> vuBarStates[idx.coerceIn(0, vuBarStates.lastIndex)].floatValue }
    }
    var recordStartElapsedMs by remember(activeRecord.id) { mutableLongStateOf(0L) }
    var wavePhaseRad by remember(activeRecord.id) { mutableFloatStateOf(0f) }
    val reelAngleDegState = remember(activeRecord.id) { mutableFloatStateOf(0f) }
    val reelAngleDegProvider = remember(activeRecord.id) { { reelAngleDegState.floatValue } }
    var reelAngularVelDegPerSec by remember(activeRecord.id) { mutableFloatStateOf(0f) }

    // 3D Y 轴翻面可跟手状态（支持手指 1:1 拖动、首尾 ±18° 阻尼过冲与速度连续弹簧）
    val flipRotationAnim = remember(activeRecord.id) { Animatable(0f) }

    fun animateFlipTo(targetBack: Boolean, initialVelocityDeg: Float = 0f) {
        isFlippedToBack = targetBack
        val targetAngle = if (targetBack) 180f else 0f
        scope.launch {
            if (motionPolicy.useInstantDeckSnap) {
                flipRotationAnim.snapTo(targetAngle)
            } else {
                flipRotationAnim.animateTo(
                    targetValue = targetAngle,
                    initialVelocity = initialVelocityDeg.coerceIn(-900f, 900f),
                    animationSpec = spring(
                        dampingRatio = 0.78f,
                        stiffness = 230f,
                    ),
                )
            }
        }
    }

    fun showToast(msg: String) {
        toastMessage = msg
        scope.launch {
            delay(2200L)
            if (toastMessage == msg) toastMessage = null
        }
    }

    fun exitBackEditingAndSave() {
        if (!isBackEditing) return
        isBackEditing = false
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        if (storyDraft != activeRecord.note || locationDraft != activeRecord.location) {
            onSaveRecord(activeRecord.copy(note = storyDraft, location = locationDraft))
        }
    }

    fun triggerPutBackToRack() {
        if (isReturningToRack) return
        isReturningToRack = true
        autoPutBackCancelled = true
        isMoreMenuOpen = false
        isJournalEditing = false
        exitBackEditingAndSave()
        val wasRecording = cassettePhase == CassetteDeckPhase.RECORDING
        val committedFile = audioController.stopAndReleaseAll(commitActiveRecording = true)
        if (wasRecording && committedFile != null) {
            val recordedMs = elapsedMsHolder.rawElapsedMs.coerceAtLeast(1000L)
            hasVoiceMemo = true
            totalDurationMs = recordedMs
            cassettePhase = CassetteDeckPhase.IDLE_RECORDED
            onSaveRecord(
                activeRecord.copy(
                    note = storyDraft,
                    location = locationDraft,
                    voiceMemoPath = committedFile.absolutePath,
                    voiceDurationMs = recordedMs,
                ),
            )
        }
        tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.TICK, volume = 0.72f)
        scope.launch {
            if (!motionPolicy.useInstantDeckSnap) {
                // 三轨并行丝绒回架（1:1 复刻 docs/书架.mp4 f1249..f1271）：
                // 按钮柔和退场 + 背面 180°→0° 3D 翻正 + 临界阻尼亚像素收敛入槽同步推进，零串行割裂等待
                val needsFlipBack = isFlippedToBack || abs(flipRotationAnim.value) > 1f
                if (needsFlipBack) {
                    isFlippedToBack = false
                }
                coroutineScope {
                    launch {
                        putBackCapsuleExitAlpha.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(durationMillis = 120),
                        )
                    }
                    if (needsFlipBack) {
                        launch {
                            flipRotationAnim.animateTo(
                                targetValue = 0f,
                                animationSpec = spring(
                                    dampingRatio = 0.92f,
                                    stiffness = 280f,
                                    visibilityThreshold = 0.25f,
                                ),
                            )
                        }
                    }
                    launch {
                        var landingTickFired = false
                        pullOutProgress.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = 1.0f,
                                stiffness = 190f,
                                visibilityThreshold = 0.0005f,
                            ),
                        ) {
                            if (!landingTickFired && value <= 0.015f) {
                                landingTickFired = true
                                tactile.haptic(HapticCue.TICK)
                            }
                        }
                        if (!landingTickFired) {
                            tactile.haptic(HapticCue.TICK)
                        }
                    }
                }
            } else {
                putBackCapsuleExitAlpha.snapTo(0f)
                if (isFlippedToBack || abs(flipRotationAnim.value) > 1f) {
                    isFlippedToBack = false
                    flipRotationAnim.snapTo(0f)
                }
                pullOutProgress.snapTo(0f)
                tactile.haptic(HapticCue.TICK)
            }
            // 浮卡已于 p <= 0.10f 尾段零重组平滑溶出，等待最终帧上屏后再卸载详情页
            isSlotHandedOff = true
            PostcardRackSharedState.clearPullOut()
            withFrameNanos { }
            onBack()
        }
    }

    // 详情页静止 350ms 后在 Dispatchers.Default 按用户当前偏爱皮肤静默预热 3:4 晒图卡至 4-entry LRU 缓存，点分享 0ms 秒开
    LaunchedEffect(activeRecord.id, selectedShareCardStyle) {
        delay(350L)
        val preheatStyle = selectedShareCardStyle
        val cached = EditorialShareCardRenderer.peekCachedShareCardBitmap(
            recordId = activeRecord.id,
            photoPath = activeRecord.photoPath,
            title = storyDraft.ifBlank { null },
            location = locationDraft.ifBlank { null },
            hasVoiceMemo = hasVoiceMemo,
            voiceDurationMs = totalDurationMs,
            style = preheatStyle,
            cardIndex = activeExhibitNumber,
        )
        if (cached != null) return@LaunchedEffect
        EditorialShareCardRenderer.renderOrGetCachedShareCardBitmap(
            context = context,
            photoPath = activeRecord.photoPath,
            recordId = activeRecord.id,
            title = storyDraft.ifBlank { null },
            timestampMillis = activeRecord.timestampMillis,
            exifSnapshot = exifSnapshot,
            location = locationDraft.ifBlank { null },
            hasVoiceMemo = hasVoiceMemo,
            voiceDurationMs = totalDurationMs,
            style = preheatStyle,
            cardIndex = activeExhibitNumber,
        )
    }

    // 拍照/选图自动进入详情页：完整 1650ms 像素针瀑布显影 -> 定格微呼吸与确认手感 -> 600ms 赏片停顿 -> 自动丝滑回架（用户触控立即取消自动回架）
    LaunchedEffect(activeRecord.id, autoDevelopAndPutBack) {
        if (!autoDevelopAndPutBack) return@LaunchedEffect
        if (motionPolicy.useInstantDeckSnap) {
            developProgressAnim.snapTo(1f)
            delay(600L)
            if (!autoPutBackCancelled && !isReturningToRack && !isFlippedToBack && !isMoreMenuOpen && !isJournalEditing) {
                triggerPutBackToRack()
            }
            return@LaunchedEffect
        }
        developTimeSecondsState.floatValue = 0f
        developSettleBreathScale.snapTo(1f)
        // t = 0ms：越过 IDLE_START_THRESHOLD = 0.001f 起跑，首帧即进入黑曜石暗房光核点燃态，绝不闪现原图
        developProgressAnim.snapTo(0.002f)
        tactile.haptic(HapticCue.TICK)
        val shaderTimeJob = launch {
            var lastNanos = withFrameNanos { it }
            while (developProgressAnim.value < PhotoDissolveRebuildShader.COMPLETION_ZERO_THRESHOLD) {
                withFrameNanos { now ->
                    val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    lastNanos = now
                    developTimeSecondsState.floatValue += dt
                }
            }
        }
        developProgressAnim.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = PhotoDissolveRebuildShader.TOTAL_DURATION_MS,
                easing = LinearEasing,
            ),
        )
        shaderTimeJob.cancel()
        // t = 1650ms：锐利定格成片确认手感 + 克制 1.0f -> 1.012f -> 1.0f 微呼吸（graphicsLayer 延迟读值零重组）
        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CONFIRM, volume = 0.68f)
        launch {
            developSettleBreathScale.animateTo(
                targetValue = 1.012f,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 480f),
            )
            developSettleBreathScale.animateTo(
                targetValue = 1.0f,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 480f),
            )
        }
        // t = 1650..2250ms：600ms 赏片停顿（期间任意触控/翻面/菜单立即取消自动回架留驻）
        delay(600L)
        if (!autoPutBackCancelled && !isReturningToRack && !isFlippedToBack && !isMoreMenuOpen && !isJournalEditing) {
            triggerPutBackToRack()
        }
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

    fun dismissShareCardPreview() {
        if (!isSharePreviewOpen || isDismissingSharePreview) return
        isDismissingSharePreview = true
        shareCardSavedResetJob?.cancel()
        isShareCardSavedSuccess = false
        scope.launch {
            try {
                if (!motionPolicy.useInstantDeckSnap) {
                    sharePreviewProgress.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.92f, stiffness = 520f),
                    )
                } else {
                    sharePreviewProgress.snapTo(0f)
                }
                isSharePreviewOpen = false
            } finally {
                isDismissingSharePreview = false
            }
        }
    }

    fun loadShareCardPreviewBitmapForStyle(targetStyle: ShareCardStyle) {
        sharePreviewRenderJob?.cancel()
        val cached = EditorialShareCardRenderer.peekCachedShareCardBitmap(
            recordId = activeRecord.id,
            photoPath = activeRecord.photoPath,
            title = storyDraft.ifBlank { null },
            location = locationDraft.ifBlank { null },
            hasVoiceMemo = hasVoiceMemo,
            voiceDurationMs = totalDurationMs,
            style = targetStyle,
            cardIndex = activeExhibitNumber,
        )
        if (cached != null) {
            sharePreviewBitmap = cached
            isSharePreviewLoading = false
            return
        }
        isSharePreviewLoading = true
        sharePreviewRenderJob = scope.launch {
            val bitmap = EditorialShareCardRenderer.renderOrGetCachedShareCardBitmap(
                context = context,
                photoPath = activeRecord.photoPath,
                recordId = activeRecord.id,
                title = storyDraft.ifBlank { null },
                timestampMillis = activeRecord.timestampMillis,
                exifSnapshot = exifSnapshot,
                location = locationDraft.ifBlank { null },
                hasVoiceMemo = hasVoiceMemo,
                voiceDurationMs = totalDurationMs,
                style = targetStyle,
                cardIndex = activeExhibitNumber,
            )
            if (selectedShareCardStyle == targetStyle) {
                sharePreviewBitmap = bitmap
                isSharePreviewLoading = false
                if (bitmap == null) {
                    showToast("生成晒图预览失败")
                }
            }
        }
    }

    fun selectShareCardStyle(targetStyle: ShareCardStyle) {
        if (selectedShareCardStyle == targetStyle) return
        tactile.haptic(HapticCue.TICK)
        shareCardSavedResetJob?.cancel()
        isShareCardSavedSuccess = false
        selectedShareCardStyle = targetStyle
        ShareCardStylePreference.savePreferredStyle(context, targetStyle)
        loadShareCardPreviewBitmapForStyle(targetStyle)
    }

    fun openShareCardPreview() {
        if (isSharePreviewOpen || isDismissingSharePreview) return
        isDismissingSharePreview = false
        shareCardSavedResetJob?.cancel()
        isShareCardSavedSuccess = false
        autoPutBackCancelled = true
        isMoreMenuOpen = false
        if (isBackEditing) exitBackEditingAndSave()
        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.72f)
        isSharePreviewOpen = true
        scope.launch {
            if (motionPolicy.useInstantDeckSnap) {
                sharePreviewProgress.snapTo(1f)
            } else {
                sharePreviewProgress.snapTo(0f)
                sharePreviewProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.82f, stiffness = 340f),
                )
            }
        }
        loadShareCardPreviewBitmapForStyle(selectedShareCardStyle)
    }

    fun saveShareCardToGalleryNow() {
        if (isSavingShareCard || isShareCardSavedSuccess) return
        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.75f)
        isSavingShareCard = true
        val activeStyle = selectedShareCardStyle
        scope.launch {
            val cardFile = EditorialShareCardRenderer.renderAndCacheShareCard(
                context = context,
                photoPath = activeRecord.photoPath,
                recordId = activeRecord.id,
                title = storyDraft.ifBlank { null },
                timestampMillis = activeRecord.timestampMillis,
                frameStyle = frameStyle,
                exifSnapshot = exifSnapshot,
                location = locationDraft.ifBlank { null },
                hasVoiceMemo = hasVoiceMemo,
                voiceDurationMs = totalDurationMs,
                style = activeStyle,
                cardIndex = activeExhibitNumber,
            )
            if (cardFile == null || !cardFile.exists()) {
                isSavingShareCard = false
                showToast("生成晒图卡失败")
                return@launch
            }
            val outcome = PhotoStorage.exportPhotoToSystemGallery(
                context = context,
                sourcePath = cardFile.absolutePath,
                recordId = "${activeRecord.id}_share_card",
                capturedAtMillis = activeRecord.timestampMillis,
            )
            isSavingShareCard = false
            when (outcome) {
                is com.lifecamera.app.data.PhotoExportOutcome.SavedToGallery -> {
                    // 原位多巴胺正反馈：保持预览层打开，按钮丝滑切至「✓ 已存相册」并维持 1400ms 后自动恢复，承接顺手分享双连动作
                    tactile.haptic(HapticCue.CONFIRM)
                    isShareCardSavedSuccess = true
                    shareCardSavedResetJob?.cancel()
                    shareCardSavedResetJob = scope.launch {
                        delay(1400L)
                        isShareCardSavedSuccess = false
                    }
                }
                is com.lifecamera.app.data.PhotoExportOutcome.ShareReady -> showToast("晒图卡已就绪")
                is com.lifecamera.app.data.PhotoExportOutcome.Failed -> showToast(outcome.userMessage)
            }
        }
    }

    fun sharePostcardNow() {
        if (isPreparingShare) return
        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.75f)
        isPreparingShare = true
        val activeStyle = selectedShareCardStyle
        scope.launch {
            val cardFile = EditorialShareCardRenderer.renderAndCacheShareCard(
                context = context,
                photoPath = activeRecord.photoPath,
                recordId = activeRecord.id,
                title = storyDraft.ifBlank { null },
                timestampMillis = activeRecord.timestampMillis,
                frameStyle = frameStyle,
                exifSnapshot = exifSnapshot,
                location = locationDraft.ifBlank { null },
                hasVoiceMemo = hasVoiceMemo,
                voiceDurationMs = totalDurationMs,
                style = activeStyle,
                cardIndex = activeExhibitNumber,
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

    fun toggleVoicePlayback(flipToBackOnFallback: Boolean) {
        if (cassettePhase == CassetteDeckPhase.RECORDING) return
        if (!hasVoiceMemo) {
            if (flipToBackOnFallback) {
                tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.CLICK, volume = 0.78f)
                animateFlipTo(true)
            } else {
                showToast("轻点录音")
            }
            return
        }
        if (cassettePhase == CassetteDeckPhase.PLAYING) {
            audioController.pausePlayback()
            cassettePhase = CassetteDeckPhase.PAUSED
            tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.7f)
        } else {
            val ok = audioController.startOrResumePlayback(
                photoId = activeRecord.id,
                onCompletion = {
                    cassettePhase = CassetteDeckPhase.IDLE_RECORDED
                    resetElapsedTime()
                },
                onError = {
                    cassettePhase = CassetteDeckPhase.IDLE_RECORDED
                    showToast("播放语音失败")
                },
            )
            if (ok) {
                cassettePhase = CassetteDeckPhase.PLAYING
                tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.75f)
            } else if (flipToBackOnFallback) {
                tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.CLICK, volume = 0.78f)
                animateFlipTo(true)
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
            resetElapsedTime()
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
            showToast("需要麦克风权限才能录音")
        }
    }

    DisposableEffect(activeRecord.id) {
        onDispose {
            audioController.stopAndReleaseAll(commitActiveRecording = true)
        }
    }

    // 录音 / 播放常驻指数阻尼角速度积分器与波形电平实时更新（停稳后归零退出帧循环，零后台功耗）
    val isAudioActive = cassettePhase == CassetteDeckPhase.RECORDING || cassettePhase == CassetteDeckPhase.PLAYING
    val targetReelVelDegPerSec = PostcardFlipAndCassetteContract.computeCassetteTargetReelVelocityDegPerSec(cassettePhase)
    LaunchedEffect(cassettePhase) {
        if (!isAudioActive && abs(reelAngularVelDegPerSec) < PostcardFlipAndCassetteContract.CASSETTE_REEL_STOP_THRESHOLD_DEG_PER_SEC) {
            reelAngularVelDegPerSec = 0f
            return@LaunchedEffect
        }
        var lastNanos = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val dtSec = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNanos = now
                reelAngularVelDegPerSec = PostcardFlipAndCassetteContract.stepCassetteReelVelocityDegPerSec(
                    currentVelDegPerSec = reelAngularVelDegPerSec,
                    targetVelDegPerSec = targetReelVelDegPerSec,
                    dtSec = dtSec,
                )
                reelAngleDegState.floatValue = (reelAngleDegState.floatValue + dtSec * reelAngularVelDegPerSec) %
                    PostcardFlipAndCassetteContract.CASSETTE_REEL_WRAP_PERIOD_DEG
                if (isAudioActive) {
                    wavePhaseRad += dtSec * 8f
                }
                if (cassettePhase == CassetteDeckPhase.RECORDING) {
                    val rawElapsedMs = (SystemClock.elapsedRealtime() - recordStartElapsedMs).coerceAtLeast(0L)
                    elapsedMsHolder.rawElapsedMs = rawElapsedMs
                    val newSec = rawElapsedMs / 1000L
                    if (newSec != displayElapsedSec) {
                        displayElapsedSec = newSec
                    }
                    val amp = (audioController.pollRecordingAmplitude() / 18000f).coerceIn(0.10f, 1f)
                    for (i in 0 until vuBarStates.lastIndex) {
                        vuBarStates[i].floatValue = vuBarStates[i + 1].floatValue
                    }
                    vuBarStates[vuBarStates.lastIndex].floatValue = amp
                } else if (cassettePhase == CassetteDeckPhase.PLAYING) {
                    val rawElapsedMs = audioController.currentPlaybackPositionMs().coerceAtLeast(0L)
                    elapsedMsHolder.rawElapsedMs = rawElapsedMs
                    val newSec = rawElapsedMs / 1000L
                    if (newSec != displayElapsedSec) {
                        displayElapsedSec = newSec
                    }
                    val dur = audioController.currentPlaybackDurationMs()
                    if (dur > 0L) totalDurationMs = dur
                    val pulse = (0.25f + 0.58f * abs(sin(wavePhaseRad))).coerceIn(0.10f, 1f)
                    for (i in 0 until vuBarStates.lastIndex) {
                        vuBarStates[i].floatValue = vuBarStates[i + 1].floatValue
                    }
                    vuBarStates[vuBarStates.lastIndex].floatValue = pulse
                }
            }
            if (targetReelVelDegPerSec == 0f &&
                abs(reelAngularVelDegPerSec) < PostcardFlipAndCassetteContract.CASSETTE_REEL_STOP_THRESHOLD_DEG_PER_SEC
            ) {
                reelAngularVelDegPerSec = 0f
                break
            }
        }
    }

    // 背面故事与地点防抖自动落盘
    LaunchedEffect(storyDraft, locationDraft, activeRecord.id) {
        if (storyDraft == activeRecord.note && locationDraft == activeRecord.location) return@LaunchedEffect
        delay(550L)
        isStorySaving = true
        onSaveRecord(activeRecord.copy(note = storyDraft, location = locationDraft))
        delay(450L)
        isStorySaving = false
    }

    BackHandler {
        when {
            isSharePreviewOpen -> dismissShareCardPreview()
            isBackEditing -> exitBackEditingAndSave()
            isJournalEditing -> isJournalEditing = false
            else -> triggerPutBackToRack()
        }
    }

    // 顶部状态胶囊从「正面」切至「背面」严格绑定至 flipRotationAnim.value > 90f 中线瞬间（derivedStateOf 隔绝 60fps 浮点微变）
    val isShowingBackFace by remember(activeRecord.id) {
        derivedStateOf { flipRotationAnim.value > 90f }
    }
    var hasFlippedOnce by remember { mutableStateOf(hasFlippedPostcardInSession) }
    var lastCrossedBackFace by remember(activeRecord.id) { mutableStateOf(isShowingBackFace) }
    LaunchedEffect(isShowingBackFace) {
        if (isShowingBackFace) {
            hasFlippedOnce = true
            hasFlippedPostcardInSession = true
            PostcardFlipGuidePrefs.markFlippedPostcardBack(context)
        }
        if (isShowingBackFace != lastCrossedBackFace) {
            lastCrossedBackFace = isShowingBackFace
            tactile.haptic(HapticCue.TICK)
        }
    }
    val topFaceLabel = resolveDetailTopFaceLabel(
        isShowingBackFace = isShowingBackFace,
        hasStory = storyDraft.isNotBlank(),
        hasVoiceMemo = hasVoiceMemo,
    )
    val statusCapsuleText = "${PostcardRackContract.formatMonthDayChinese(activeRecord.timestampMillis)} · $topFaceLabel"
    val canDismissBySwipeDown = !isBackEditing &&
        !isJournalEditing &&
        !isSharePreviewOpen &&
        cassettePhase != CassetteDeckPhase.RECORDING &&
        !isReturningToRack
    val swipeDownPutBackThresholdPx = with(density) { DETAIL_SWIPE_DOWN_PUT_BACK_THRESHOLD_DP.dp.toPx() }
    val detailSwipeDownOffsetY = remember(activeRecord.id) { Animatable(0f) }
    LaunchedEffect(canDismissBySwipeDown, isReturningToRack) {
        if (!canDismissBySwipeDown && !isReturningToRack && detailSwipeDownOffsetY.value != 0f) {
            detailSwipeDownOffsetY.snapTo(0f)
        }
    }
    // 背面手写编辑态软键盘上抬隔离状态：顶层 Composable 绝不直接读取软键盘 Insets，
    // 仅由轻量隔离作用域 BackEditImeLiftObserver 在背面编辑态下驱动，并延迟至 graphicsLayer 读取（整页零重组）
    val backEditImeLiftDpState = remember(activeRecord.id) { mutableStateOf(0.dp) }
    BackEditImeLiftObserver(
        isShowingBackFace = isShowingBackFace,
        isBackEditing = isBackEditing,
        liftDpState = backEditImeLiftDpState,
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .then(
                if (canDismissBySwipeDown) {
                    Modifier.pointerInput(activeRecord.id, swipeDownPutBackThresholdPx, canDismissBySwipeDown) {
                        coroutineScope {
                            val swipeSnapChannel = Channel<Float>(Channel.CONFLATED)
                            val swipeSnapJob = launch {
                                for (targetY in swipeSnapChannel) {
                                    detailSwipeDownOffsetY.snapTo(targetY)
                                }
                            }
                            var springBackJob: Job? = null
                            try {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    springBackJob?.cancel()
                                    swipeSnapChannel.tryReceive()
                                    var totalX = 0f
                                    var totalY = 0f
                                    var aborted = false
                                    var isVerticalDragEngaged = false
                                    var crossedThresholdHapticFired = false
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) {
                                            break
                                        }
                                        if (change.isConsumed) {
                                            aborted = true
                                            break
                                        }
                                        val delta = change.positionChange()
                                        totalX += delta.x
                                        totalY += delta.y
                                        if (!isVerticalDragEngaged &&
                                            abs(totalX) > viewConfiguration.touchSlop &&
                                            abs(totalX) >= abs(totalY)
                                        ) {
                                            aborted = true
                                            break
                                        }
                                        if (totalY > viewConfiguration.touchSlop &&
                                            abs(totalY) > abs(totalX) * DETAIL_SWIPE_DOWN_VERTICAL_DOMINANCE_RATIO
                                        ) {
                                            isVerticalDragEngaged = true
                                            change.consume()
                                            swipeSnapChannel.trySend(totalY.coerceAtLeast(0f))
                                            if (!crossedThresholdHapticFired && totalY > swipeDownPutBackThresholdPx) {
                                                crossedThresholdHapticFired = true
                                                tactile.haptic(HapticCue.TICK)
                                            }
                                        } else if (isVerticalDragEngaged) {
                                            change.consume()
                                            swipeSnapChannel.trySend(totalY.coerceAtLeast(0f))
                                        }
                                    }
                                    swipeSnapChannel.tryReceive()
                                    if (!aborted &&
                                        shouldTriggerDetailSwipeDownPutBack(
                                            totalX = totalX,
                                            totalY = totalY,
                                            thresholdPx = swipeDownPutBackThresholdPx,
                                            canDismissBySwipeDown = canDismissBySwipeDown,
                                        )
                                    ) {
                                        if (!crossedThresholdHapticFired) {
                                            tactile.haptic(HapticCue.TICK)
                                        }
                                        triggerPutBackToRack()
                                    } else if (isVerticalDragEngaged || detailSwipeDownOffsetY.value > 0.5f) {
                                        springBackJob?.cancel()
                                        springBackJob = scope.launch {
                                            detailSwipeDownOffsetY.animateTo(
                                                targetValue = 0f,
                                                animationSpec = spring(
                                                    dampingRatio = 0.72f,
                                                    stiffness = 460f,
                                                ),
                                            )
                                        }
                                    }
                                }
                            } finally {
                                springBackJob?.cancel()
                                swipeSnapJob.cancel()
                                swipeSnapChannel.close()
                            }
                        }
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        val screenW = maxWidth
        val screenH = maxHeight
        val screenWPx = with(density) { screenW.toPx() }
        val screenHPx = with(density) { screenH.toPx() }

        // 1. 背景层：与首页完全一致的暖光灰泥墙 + 同一角度/滚距的 3D 明信片架（被抽出槽位真实空出）+ 10dp 景深虚化（延迟至 graphicsLayer 读值零重组）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = pullOutProgress.value.coerceIn(0f, 1f)
                    val blurPx = (p * 10f).dp.toPx()
                    renderEffect = if (blurPx > 0.5f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        AndroidRenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
                            .asComposeRenderEffect()
                    } else {
                        null
                    }
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = !isSharePreviewOpen,
                    onClick = {
                        if (!isJournalEditing && !isSharePreviewOpen) {
                            triggerPutBackToRack()
                        }
                    },
                ),
        ) {
            PbrRackSunlitWallBackground()
            val shouldReleaseUnderlyingSlot by remember(activeRecord.id) {
                derivedStateOf {
                    isSlotHandedOff ||
                        (isReturningToRack && pullOutProgress.value <= PutBackHandoffMath.PUT_BACK_HANDOFF_START_PROGRESS)
                }
            }
            Box(
                contentAlignment = Alignment.TopCenter,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = statusBarTopDp + 112.dp),
            ) {
                PostcardRack3D(
                    memories = safeRecords,
                    rackYawDegreesProvider = { PostcardRackSharedState.rackYawDegrees },
                    scrollOffsetPxProvider = { PostcardRackSharedState.rackScrollOffsetPx },
                    pulledOutRecordId = if (shouldReleaseUnderlyingSlot) null else activeRecord.id,
                    enablePixelDevelop = false,
                    interactive = false,
                    onPulledOutSlotRectMeasured = { rect ->
                        latchedOriginRect = PutBackHandoffMath.resolveLatchedOriginRect(
                            currentLatched = latchedOriginRect,
                            incomingRect = rect,
                            isSlotHandedOff = isSlotHandedOff,
                        )
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            // 极轻暖褐景深压暗层（纯 Box 背景 + graphicsLayer 延迟透明度，零 Canvas 零重组）
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = 0.08f * pullOutProgress.value.coerceIn(0f, 1f)
                    }
                    .background(Color(0xFF3A2818)),
            )
        }

        // 2. 顶部沿用与首页完全相同的「像诉明信片架」衬线抬头 + 可点击 3D 翻面状态胶囊 + 右侧一键分享圆钮与暖棉纸「更多」菜单
        PostcardRackEditorialHeader(
            statusCapsuleText = statusCapsuleText,
            statusBarTopDp = statusBarTopDp,
            onStatusCapsuleClick = {
                if (!isJournalEditing && !isReturningToRack) {
                    autoPutBackCancelled = true
                    if (isBackEditing) {
                        exitBackEditingAndSave()
                    }
                    tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.CLICK, volume = 0.78f)
                    animateFlipTo(!isFlippedToBack)
                }
            },
            statusCapsuleA11y = if (isShowingBackFace) "轻触翻回明信片正面" else "轻触翻到明信片背面",
            statusCapsuleTrailingIcon = MuseumVectorIcons.FlipCard,
            statusCapsuleClickEnabled = !isJournalEditing && !isReturningToRack && !isSharePreviewOpen,
            tactile = tactile,
            trailingAction = if (!isJournalEditing) {
                {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // 一键分享明信片圆钮（暖沙纸质感，与「更多」圆钮统一 34.dp + 0.92f 零重组按压弹簧 + 两段式触觉）
                        val shareInteractionSource = remember { MutableInteractionSource() }
                        val isSharePressed by shareInteractionSource.collectIsPressedAsState()
                        val sharePressScaleState = animateFloatAsState(
                            targetValue = if (isSharePressed) 0.92f else 1f,
                            animationSpec = spring(dampingRatio = 0.70f, stiffness = 560f),
                            label = "detailSharePressScale",
                        )
                        LaunchedEffect(isSharePressed) {
                            if (isSharePressed) tactile.haptic(HapticCue.TICK)
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .graphicsLayer {
                                    val sharePressScale = sharePressScaleState.value
                                    scaleX = sharePressScale
                                    scaleY = sharePressScale
                                }
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFB8A38E).copy(alpha = 0.45f))
                                .border(
                                    width = 0.6.dp,
                                    brush = Brush.verticalGradient(
                                        listOf(
                                            Color.White.copy(alpha = 0.65f),
                                            Color(0xFF7A6752).copy(alpha = 0.25f),
                                        ),
                                    ),
                                    shape = CircleShape,
                                )
                                .semantics { contentDescription = "分享明信片" }
                                .clickable(
                                    interactionSource = shareInteractionSource,
                                    indication = null,
                                    enabled = !isSharePreviewOpen,
                                    role = Role.Button,
                                    onClick = {
                                        autoPutBackCancelled = true
                                        openShareCardPreview()
                                    },
                                ),
                        ) {
                            Icon(
                                imageVector = MuseumVectorIcons.Share,
                                contentDescription = null,
                                tint = Color(0xFF241C16),
                                modifier = Modifier.size(16.dp),
                            )
                        }

                        Box {
                            val moreInteractionSource = remember { MutableInteractionSource() }
                            val isMorePressed by moreInteractionSource.collectIsPressedAsState()
                            val morePressScaleState = animateFloatAsState(
                                targetValue = if (isMorePressed) 0.92f else 1f,
                                animationSpec = spring(dampingRatio = 0.70f, stiffness = 560f),
                                label = "detailMorePressScale",
                            )
                            LaunchedEffect(isMorePressed) {
                                if (isMorePressed) tactile.haptic(HapticCue.TICK)
                            }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .graphicsLayer {
                                        val morePressScale = morePressScaleState.value
                                        scaleX = morePressScale
                                        scaleY = morePressScale
                                    }
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFB8A38E).copy(alpha = 0.45f))
                                    .border(
                                        width = 0.6.dp,
                                        brush = Brush.verticalGradient(
                                            listOf(
                                                Color.White.copy(alpha = 0.65f),
                                                Color(0xFF7A6752).copy(alpha = 0.25f),
                                            ),
                                        ),
                                        shape = CircleShape,
                                    )
                                    .semantics { contentDescription = "更多明信片操作" }
                                    .clickable(
                                        interactionSource = moreInteractionSource,
                                        indication = null,
                                        enabled = !isSharePreviewOpen,
                                        role = Role.Button,
                                        onClick = {
                                            autoPutBackCancelled = true
                                            tactile.haptic(HapticCue.CLICK)
                                            isMoreMenuOpen = true
                                        },
                                    ),
                            ) {
                                Icon(
                                    imageVector = MuseumVectorIcons.MoreCircle,
                                    contentDescription = null,
                                    tint = Color(0xFF241C16),
                                    modifier = Modifier.size(18.dp),
                                )
                            }

                            // 暖棉纸质感下拉菜单（#F6EFE4 纸底 + #D9CCBC 0.75dp 描边 + #2B221A 墨色）
                            DropdownMenu(
                                expanded = isMoreMenuOpen,
                                onDismissRequest = { isMoreMenuOpen = false },
                                shape = RoundedCornerShape(14.dp),
                                containerColor = Color(0xFFF6EFE4),
                                border = BorderStroke(0.75.dp, Color(0xFFD9CCBC)),
                            ) {
                                DropdownMenuItem(
                                    leadingIcon = {
                                        Icon(
                                            imageVector = MuseumVectorIcons.FlipCard,
                                            contentDescription = null,
                                            tint = Color(0xFF2B221A),
                                            modifier = Modifier.size(17.dp),
                                        )
                                    },
                                    text = {
                                        Text(
                                            text = if (isFlippedToBack) "翻回正面" else "翻到背面",
                                            color = Color(0xFF2B221A),
                                            fontSize = 13.5.sp,
                                        )
                                    },
                                    onClick = {
                                        isMoreMenuOpen = false
                                        tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.CLICK, volume = 0.78f)
                                        if (isFlippedToBack) exitBackEditingAndSave()
                                        animateFlipTo(!isFlippedToBack)
                                    },
                                )
                                DropdownMenuItem(
                                    leadingIcon = {
                                        Icon(
                                            imageVector = MuseumVectorIcons.Share,
                                            contentDescription = null,
                                            tint = Color(0xFF2B221A),
                                            modifier = Modifier.size(17.dp),
                                        )
                                    },
                                    text = { Text("分享明信片", color = Color(0xFF2B221A), fontSize = 13.5.sp) },
                                    onClick = {
                                        isMoreMenuOpen = false
                                        openShareCardPreview()
                                    },
                                )
                                DropdownMenuItem(
                                    leadingIcon = {
                                        Icon(
                                            imageVector = MuseumVectorIcons.SaveDownload,
                                            contentDescription = null,
                                            tint = Color(0xFF2B221A),
                                            modifier = Modifier.size(17.dp),
                                        )
                                    },
                                    text = { Text("保存到相册", color = Color(0xFF2B221A), fontSize = 13.5.sp) },
                                    onClick = {
                                        isMoreMenuOpen = false
                                        exportToGalleryNow()
                                    },
                                )
                                DropdownMenuItem(
                                    leadingIcon = {
                                        Icon(
                                            imageVector = MuseumVectorIcons.Doodle,
                                            contentDescription = null,
                                            tint = Color(0xFF2B221A),
                                            modifier = Modifier.size(17.dp),
                                        )
                                    },
                                    text = { Text("手账涂鸦", color = Color(0xFF2B221A), fontSize = 13.5.sp) },
                                    onClick = {
                                        isMoreMenuOpen = false
                                        animateFlipTo(false)
                                        isJournalEditing = true
                                    },
                                )
                                DropdownMenuItem(
                                    leadingIcon = {
                                        Icon(
                                            imageVector = MuseumVectorIcons.Delete,
                                            contentDescription = null,
                                            tint = Color(0xFFA63D2E),
                                            modifier = Modifier.size(17.dp),
                                        )
                                    },
                                    text = { Text("删除明信片", color = Color(0xFFA63D2E), fontSize = 13.5.sp) },
                                    onClick = {
                                        isMoreMenuOpen = false
                                        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.8f)
                                        PostcardRackSharedState.clearPullOut()
                                        onDeleteRecord(activeRecord)
                                    },
                                )
                            }
                        }
                    }
                }
            } else {
                null
            },
            modifier = Modifier
                .align(Alignment.TopStart)
                .zIndex(20f)
                .graphicsLayer {
                    alpha = if (isSharePreviewOpen) {
                        (1f - sharePreviewProgress.value.coerceIn(0f, 1f))
                    } else {
                        1f
                    }
                },
        )

        // 3. 中央放大明信片舞台（约 66% 屏宽，aspectRatio = 0.69f，支持原位抽卡飞入 + 3D Y 轴翻面）
        val targetCardWidthDp = (screenW * 0.66f).coerceIn(228.dp, 312.dp)
        val targetCardWidthPx = with(density) { targetCardWidthDp.toPx() }
        val stageTopPadDp = statusBarTopDp + 96.dp
        val stageBottomPadDp = navBarBottomDp + 76.dp
        val stageTopPadPx = with(density) { stageTopPadDp.toPx() }
        val stageBottomPadPx = with(density) { stageBottomPadDp.toPx() }
        val fallbackStageCenter = Offset(
            x = screenWPx * 0.5f,
            y = PutBackHandoffMath.computeFallbackStageCenterY(
                screenHeightPx = screenHPx,
                topPadPx = stageTopPadPx,
                bottomPadPx = stageBottomPadPx,
            ),
        )
        var measuredStageCenterInRoot by remember(activeRecord.id) { mutableStateOf<Offset?>(null) }
        val stageCenterInRoot = measuredStageCenterInRoot ?: fallbackStageCenter

        val originRect = latchedOriginRect
        val startScale = PutBackHandoffMath.computeStartScale(
            originWidthPx = originRect?.width,
            targetCardWidthPx = targetCardWidthPx,
        )
        val startOffsetX = if (originRect != null) originRect.center.x - stageCenterInRoot.x else 0f
        val startOffsetY = if (originRect != null) originRect.center.y - stageCenterInRoot.y else with(density) { 48.dp.toPx() }
        val pullOutProgressProvider = remember(pullOutProgress) { { pullOutProgress.value } }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .zIndex(15f)
                .padding(top = stageTopPadDp, bottom = stageBottomPadDp)
                .onGloballyPositioned { coords ->
                    val center = coords.boundsInRoot().center
                    if (center.x.isFinite() && center.y.isFinite()) {
                        measuredStageCenterInRoot = center
                    }
                },
        ) {
            var swipeAccumPx by remember { mutableFloatStateOf(0f) }

            // 外层未施加 rotationY 的全屏正交世界坐标包装容器（避免 alpha < 1f 触发 offscreen saveLayer 时被居中卡片盒裁切）
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (!isJournalEditing && !isReturningToRack && !isBackEditing) {
                            Modifier.pointerInput(activeRecord.id, targetCardWidthPx) {
                                coroutineScope {
                                    // 单一常驻 CONFLATED 最新值协调器：高频水平翻面拖动零短命协程堆积
                                    val pendingFlipAngleChannel = Channel<Float>(Channel.CONFLATED)
                                    val flipSnapJob = launch {
                                        for (angle in pendingFlipAngleChannel) {
                                            flipRotationAnim.snapTo(angle)
                                        }
                                    }
                                    try {
                                        var dragStartAngle = 0f
                                        var dragStartBackFace = false
                                        var dragCrossedMidline = false
                                        var lastDragAngle = 0f
                                        var velocityTracker = VelocityTracker()
                                        detectHorizontalDragGestures(
                                            onDragStart = {
                                                autoPutBackCancelled = true
                                                swipeAccumPx = 0f
                                                dragStartAngle = flipRotationAnim.value
                                                lastDragAngle = dragStartAngle
                                                dragStartBackFace = dragStartAngle > 90f
                                                dragCrossedMidline = false
                                                velocityTracker = VelocityTracker()
                                                pendingFlipAngleChannel.tryReceive()
                                                scope.launch { flipRotationAnim.stop() }
                                            },
                                            onDragEnd = {
                                                pendingFlipAngleChannel.tryReceive()
                                                val velPxPerSec = velocityTracker.calculateVelocity().x
                                                val velDegPerSec = (-velPxPerSec / targetCardWidthPx.coerceAtLeast(1f)) * 180f
                                                val targetBack = PostcardFlipAndCassetteContract.resolveInteractiveFlipTargetBack(
                                                    currentAngleDeg = lastDragAngle,
                                                    velocityDegPerSec = velDegPerSec,
                                                )
                                                if (targetBack != isFlippedToBack) {
                                                    if (dragCrossedMidline) {
                                                        // 拖过 90° 中线已触发过 TICK，落位仅播纸页翻动声去重双震
                                                        tactile.play(MechanicalSound.PAPER_FLIP, volume = 0.78f)
                                                    } else {
                                                        tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.CLICK, volume = 0.78f)
                                                    }
                                                    if (isFlippedToBack && !targetBack) exitBackEditingAndSave()
                                                }
                                                animateFlipTo(
                                                    targetBack = targetBack,
                                                    initialVelocityDeg = velDegPerSec,
                                                )
                                                swipeAccumPx = 0f
                                                dragCrossedMidline = false
                                            },
                                            onDragCancel = {
                                                pendingFlipAngleChannel.tryReceive()
                                                animateFlipTo(targetBack = isFlippedToBack)
                                                swipeAccumPx = 0f
                                                dragCrossedMidline = false
                                            },
                                            onHorizontalDrag = { change, dragAmount ->
                                                swipeAccumPx += dragAmount
                                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                                val nextAngle = PostcardFlipAndCassetteContract.computeInteractiveFlipAngleDeg(
                                                    startAngleDeg = dragStartAngle,
                                                    dragPx = swipeAccumPx,
                                                    cardWidthPx = targetCardWidthPx,
                                                )
                                                lastDragAngle = nextAngle
                                                if ((nextAngle > 90f) != dragStartBackFace) {
                                                    dragCrossedMidline = true
                                                }
                                                pendingFlipAngleChannel.trySend(nextAngle)
                                            },
                                        )
                                    } finally {
                                        flipSnapJob.cancel()
                                        pendingFlipAngleChannel.close()
                                    }
                                }
                            }
                        } else {
                            Modifier
                        },
                    ),
            ) {
                // 3cm 方向性暖棕悬空软影（离线烘焙兜底，随抽卡进度、缩放及 3D 翻面透视延迟至 graphicsLayer 联动，零重组）
                Image(
                    painter = painterResource(id = R.drawable.pbr_postcard_float_shadow),
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier
                        .width(targetCardWidthDp)
                        .aspectRatio(PostcardRackContract.POSTCARD_ASPECT_RATIO)
                        .graphicsLayer {
                            val p = pullOutProgress.value.coerceIn(0f, 1f)
                            val flipRotationY = flipRotationAnim.value
                            val flipRenderState = PostcardFlipAndCassetteContract.computeFlipRenderState(
                                rotationYDeg = flipRotationY,
                                reduceMotion = motionPolicy.useInstantDeckSnap,
                            )
                            val pullOutArcLiftPx = PostcardRackContract.computePutBackArcOffsetDp(
                                progress = p,
                                peakLiftDp = PutBackHandoffMath.PUT_BACK_ARC_PEAK_LIFT_DP,
                            ).dp.toPx()
                            val animatedScale = startScale + (1f - startScale) * p
                            val animatedTx = startOffsetX * (1f - p)
                            val animatedTy = startOffsetY * (1f - p) + pullOutArcLiftPx
                            val flipEdgeShadeAlpha = sin((abs(flipRotationY).coerceIn(0f, 180f) * PI / 180.0)).toFloat() * 0.28f
                            val shadowRotY = if (flipRotationY > 90f) flipRotationY - 180f else flipRotationY
                            val sharePreviewCardAlpha = if (isSharePreviewOpen) {
                                1f - (1f - 0.12f) * sharePreviewProgress.value.coerceIn(0f, 1f)
                            } else {
                                1f
                            }
                            val shadowAlpha = if (isSlotHandedOff) 0f else (p * (1f - flipEdgeShadeAlpha * 0.5f)).coerceIn(0f, 1f)
                            val handoffAlpha = PutBackHandoffMath.computeFloatingCardHandoffAlpha(
                                progress = p,
                                isReturningToRack = isReturningToRack,
                            )
                            val swipeDownTransform = computeDetailSwipeDownTransform(
                                rawDragY = detailSwipeDownOffsetY.value,
                                thresholdPx = swipeDownPutBackThresholdPx,
                            )
                            val swipeDownTy = swipeDownTransform.translationYPx * p
                            val swipeDownScale = 1f - (1f - swipeDownTransform.scale) * p
                            translationX = animatedTx
                            translationY = animatedTy + swipeDownTy - backEditImeLiftDpState.value.toPx()
                            val s = animatedScale * flipRenderState.liftScale * swipeDownScale * developSettleBreathScale.value
                            // 阴影画布 256×360 内卡片投影区为 172×250，按对应外扩比对齐卡缘并自然羽化外溢
                            scaleX = s * 1.48f
                            scaleY = s * 1.44f
                            rotationY = shadowRotY
                            alpha = shadowAlpha * sharePreviewCardAlpha * handoffAlpha
                            cameraDistance = 16f * density.density
                            clip = false
                        },
                )

                // 双层偏移挤出 350gsm+ 立体纸芯架构（Extruded Card Slab，slabDepthDp = 6.0.dp，静止右下 +1.4/+2.2dp，3D 翻面零重组连续显露）
                val detailSlabDepthPx = with(density) { 6.0.dp.toPx() }
                val detailRestSlabOffsetXPx = with(density) { 1.4.dp.toPx() }
                val detailRestSlabOffsetYPx = with(density) { 2.2.dp.toPx() }
                listOf(1.0f, 0.5f).forEach { layerFactor ->
                    Box(
                        modifier = Modifier
                            .width(targetCardWidthDp)
                            .aspectRatio(PostcardRackContract.POSTCARD_ASPECT_RATIO)
                            .graphicsLayer {
                                val p = pullOutProgress.value.coerceIn(0f, 1f)
                                val flipRotationY = flipRotationAnim.value
                                val flipRenderState = PostcardFlipAndCassetteContract.computeFlipRenderState(
                                    rotationYDeg = flipRotationY,
                                    reduceMotion = motionPolicy.useInstantDeckSnap,
                                )
                                val pullOutArcLiftPx = PostcardRackContract.computePutBackArcOffsetDp(
                                    progress = p,
                                    peakLiftDp = PutBackHandoffMath.PUT_BACK_ARC_PEAK_LIFT_DP,
                                ).dp.toPx()
                                val animatedScale = startScale + (1f - startScale) * p
                                val animatedTx = startOffsetX * (1f - p)
                                val animatedTy = startOffsetY * (1f - p) + pullOutArcLiftPx
                                val sharePreviewCardAlpha = if (isSharePreviewOpen) {
                                    1f - (1f - 0.12f) * sharePreviewProgress.value.coerceIn(0f, 1f)
                                } else {
                                    1f
                                }
                                val swipeDownTransform = computeDetailSwipeDownTransform(
                                    rawDragY = detailSwipeDownOffsetY.value,
                                    thresholdPx = swipeDownPutBackThresholdPx,
                                )
                                val swipeDownTy = swipeDownTransform.translationYPx * p
                                val swipeDownScale = 1f - (1f - swipeDownTransform.scale) * p
                                val edgeShiftPx = PostcardRackContract.computePostcardSlabEdgeShiftPx(
                                    rotationYDeg = flipRotationY,
                                    slabDepthPx = detailSlabDepthPx,
                                )
                                val restFactor = abs(cos(Math.toRadians(flipRotationY.toDouble())).toFloat())
                                val imeLiftPx = if (isShowingBackFace) backEditImeLiftDpState.value.toPx() else 0f
                                translationX = animatedTx + (edgeShiftPx + detailRestSlabOffsetXPx * restFactor) * layerFactor * p
                                translationY = animatedTy + swipeDownTy - imeLiftPx + (detailRestSlabOffsetYPx * restFactor) * layerFactor * p
                                // 回架进入末段交接窗（p <= 0.10f）前提前淡出双层纸芯，避免浮卡半透明溶出时底层深色纸芯透色重影
                                val slabHandoffAlpha = if (isReturningToRack) {
                                    ((p - PutBackHandoffMath.PUT_BACK_HANDOFF_START_PROGRESS) / 0.10f).coerceIn(0f, 1f)
                                } else {
                                    1f
                                }
                                val s = animatedScale * flipRenderState.liftScale * swipeDownScale * developSettleBreathScale.value
                                scaleX = s
                                scaleY = s
                                rotationY = flipRotationY
                                alpha = if (isSlotHandedOff) 0f else sharePreviewCardAlpha * slabHandoffAlpha
                                cameraDistance = 16f * density.density
                                clip = false
                            }
                            .clip(RoundedCornerShape(1.5.dp)),
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.pbr_postcard_edge_core),
                            contentDescription = null,
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    alpha = PostcardRackContract.computePostcardSlabEdgeShadeAlpha(
                                        flipRotationAnim.value,
                                    ) * layerFactor
                                }
                                .background(Color(0xFF4A3724)),
                        )
                    }
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .width(targetCardWidthDp)
                        .aspectRatio(PostcardRackContract.POSTCARD_ASPECT_RATIO)
                        .graphicsLayer {
                            val p = pullOutProgress.value.coerceIn(0f, 1f)
                            val flipRotationY = flipRotationAnim.value
                            val flipRenderState = PostcardFlipAndCassetteContract.computeFlipRenderState(
                                rotationYDeg = flipRotationY,
                                reduceMotion = motionPolicy.useInstantDeckSnap,
                            )
                            val pullOutArcLiftPx = PostcardRackContract.computePutBackArcOffsetDp(
                                progress = p,
                                peakLiftDp = PutBackHandoffMath.PUT_BACK_ARC_PEAK_LIFT_DP,
                            ).dp.toPx()
                            val animatedScale = startScale + (1f - startScale) * p
                            val animatedTx = startOffsetX * (1f - p)
                            val animatedTy = startOffsetY * (1f - p) + pullOutArcLiftPx
                            val sharePreviewCardAlpha = if (isSharePreviewOpen) {
                                1f - (1f - 0.12f) * sharePreviewProgress.value.coerceIn(0f, 1f)
                            } else {
                                1f
                            }
                            val swipeDownTransform = computeDetailSwipeDownTransform(
                                rawDragY = detailSwipeDownOffsetY.value,
                                thresholdPx = swipeDownPutBackThresholdPx,
                            )
                            val swipeDownTy = swipeDownTransform.translationYPx * p
                            val swipeDownScale = 1f - (1f - swipeDownTransform.scale) * p
                            translationX = animatedTx
                            translationY = animatedTy + swipeDownTy
                            val s = animatedScale * flipRenderState.liftScale * swipeDownScale * developSettleBreathScale.value
                            scaleX = s
                            scaleY = s
                            rotationY = flipRotationY
                            alpha = if (isSlotHandedOff) 0f else sharePreviewCardAlpha
                            cameraDistance = 16f * density.density
                            clip = false
                        },
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val p = pullOutProgress.value.coerceIn(0f, 1f)
                                alpha = PutBackHandoffMath.computeFloatingCardHandoffAlpha(
                                    progress = p,
                                    isReturningToRack = isReturningToRack,
                                )
                            },
                    ) {
                if (!isShowingBackFace) {
                    // 正面明信片（1:1 复刻 k09_6.77s.png：#E8DEC9 10dp 暖米微点纹纸质边框 + 2dp 微圆角 + 悬浮投影）
                    PostcardRackFrontCard(
                        record = activeRecord,
                        hasVoiceMemo = hasVoiceMemo,
                        isVoicePlaying = cassettePhase == CassetteDeckPhase.PLAYING,
                        reelAngleDegProvider = reelAngleDegProvider,
                        voiceDurationMs = totalDurationMs,
                        voiceElapsedMs = displayElapsedSec * 1000L,
                        journalDocument = if (!isJournalEditing) journalDoc else null,
                        isJournalEditing = isJournalEditing,
                        journalUiState = journalUiState,
                        renderTier = craftRenderBudget.tier,
                        developProgressProvider = developProgressProvider,
                        developTimeSecondsProvider = developTimeSecondsProvider,
                        pullOutProgressProvider = pullOutProgressProvider,
                        startScale = startScale,
                        onStrokeCommitted = { stroke ->
                            undoStack = (undoStack + journalDoc).takeLast(24)
                            redoStack = emptyList()
                            val updated = journalDoc.copy(strokes = journalDoc.strokes + stroke)
                            journalDoc = updated
                            scope.launch { PaperJournalStorage.saveDocumentAsync(context, updated) }
                        },
                        onTapVoiceCapsule = {
                            autoPutBackCancelled = true
                            toggleVoicePlayback(flipToBackOnFallback = true)
                        },
                        onTapToFlip = {
                            if (!isJournalEditing) {
                                autoPutBackCancelled = true
                                tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.CLICK, volume = 0.78f)
                                animateFlipTo(true)
                            }
                        },
                        tactile = tactile,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    // 背面复古明信片（反旋 180° 校正镜像，严格与正面 100% 等宽等高零跳变）
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                rotationY = 180f
                                translationY = -backEditImeLiftDpState.value.toPx()
                            },
                    ) {
                        PostcardRackVintageBackCard(
                            record = activeRecord,
                            exhibitNumber = activeExhibitNumber,
                            locationDraft = locationDraft,
                            onLocationChanged = { locationDraft = it },
                            storyDraft = storyDraft,
                            isStorySaving = isStorySaving,
                            onStoryChanged = { storyDraft = it },
                            isBackEditing = isBackEditing,
                            onToggleBackEditing = {
                                autoPutBackCancelled = true
                                if (isBackEditing) {
                                    exitBackEditingAndSave()
                                } else {
                                    isBackEditing = true
                                }
                            },
                            cassettePhase = cassettePhase,
                            reelAngleDegProvider = reelAngleDegProvider,
                            vuLevelProvider = vuLevelProvider,
                            elapsedMs = displayElapsedSec * 1000L,
                            totalDurationMs = totalDurationMs,
                            hasVoiceMemo = hasVoiceMemo,
                            onToggleRecord = {
                                if (cassettePhase == CassetteDeckPhase.RECORDING) {
                                    val committedFile = audioController.stopRecording(commit = true)
                                    val committed = committedFile != null || VoiceMemoStorage.hasVoiceMemoSync(context, activeRecord.id)
                                    hasVoiceMemo = committed
                                    val fallbackDurationMs = elapsedMsHolder.rawElapsedMs.coerceAtLeast(1000L)
                                    cassettePhase = if (committed) CassetteDeckPhase.IDLE_RECORDED else CassetteDeckPhase.IDLE_EMPTY
                                    if (committed) {
                                        totalDurationMs = fallbackDurationMs
                                        val voicePath = (committedFile ?: VoiceMemoStorage.voiceMemoFile(context, activeRecord.id)).absolutePath
                                        onSaveRecord(
                                            activeRecord.copy(
                                                note = storyDraft,
                                                location = locationDraft,
                                                voiceMemoPath = voicePath,
                                                voiceDurationMs = fallbackDurationMs,
                                            ),
                                        )
                                        scope.launch {
                                            val exactDurationMs = VoiceMemoStorage.readVoiceMemoDurationMs(context, activeRecord.id)
                                            if (exactDurationMs > 0L) {
                                                totalDurationMs = exactDurationMs
                                                if (exactDurationMs != fallbackDurationMs) {
                                                    onSaveRecord(
                                                        activeRecord.copy(
                                                            note = storyDraft,
                                                            location = locationDraft,
                                                            voiceMemoPath = voicePath,
                                                            voiceDurationMs = exactDurationMs,
                                                        ),
                                                    )
                                                }
                                            }
                                        }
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
                                toggleVoicePlayback(flipToBackOnFallback = false)
                            },
                            onReRecordOrDeleteVoice = {
                                audioController.stopAndReleaseAll(commitActiveRecording = false)
                                scope.launch {
                                    VoiceMemoStorage.deleteVoiceMemo(context, activeRecord.id)
                                }
                                hasVoiceMemo = false
                                resetElapsedTime()
                                totalDurationMs = 0L
                                cassettePhase = CassetteDeckPhase.IDLE_EMPTY
                                onSaveRecord(
                                    activeRecord.copy(
                                        note = storyDraft,
                                        location = locationDraft,
                                        voiceMemoPath = null,
                                        voiceDurationMs = 0L,
                                    ),
                                )
                                tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.75f)
                                showToast("已删除录音")
                            },
                            onFlipToFront = {
                                exitBackEditingAndSave()
                                tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.CLICK, volume = 0.78f)
                                animateFlipTo(false)
                            },
                            tactile = tactile,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }

                // 3D 翻面侧光明暗过渡层（graphicsLayer 延迟计算透明度，60fps 零重组）
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val flipRotationY = flipRotationAnim.value
                            alpha = sin((abs(flipRotationY).coerceIn(0f, 180f) * PI / 180.0)).toFloat() * 0.28f
                        }
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color(0xFF2B2016)),
                )

                // 3D 翻面纸面动态漫反射扫光（Fresnel Sweep，不拦截点击、零新增 Canvas、graphicsLayer 延迟读值零重组）
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(2.dp)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val flipRotationY = flipRotationAnim.value
                                alpha = computeFlipSweepHighlightAlpha(flipRotationY)
                                translationX = (computeFlipSweepCenterFraction(flipRotationY) - 0.5f) * size.width
                            }
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        Color(0xFFFFF9EE),
                                        Color.Transparent,
                                    ),
                                ),
                            ),
                    )
                }
                }
                }
            }
        }

        // 4. 底部操作区：手账编辑态显示涂鸦工具盘；常态居中深炭黑圆角胶囊「放回架上」+ 右侧克制更多小圆钮
        if (isJournalEditing) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(bottom = navBarBottomDp + 16.dp, start = 16.dp, end = 16.dp)
                    .zIndex(30f),
            ) {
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
                        undoStack = undoStack.dropLast(1)
                        redoStack = (redoStack + journalDoc).takeLast(24)
                        journalDoc = prev
                        scope.launch { PaperJournalStorage.saveDocumentAsync(context, prev) }
                    },
                    onRedo = {
                        val next = redoStack.lastOrNull() ?: return@PaperToolTray
                        redoStack = redoStack.dropLast(1)
                        undoStack = (undoStack + journalDoc).takeLast(24)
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
                )
            }
        } else {
            // 1:1 复刻蓝本 k09/k12 的底部极简单胶囊对称：唯一居中深炭黑「放回架上」胶囊 + 正面轻提示
            val pillShape = RoundedCornerShape(21.dp)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(bottom = navBarBottomDp + 24.dp, start = 24.dp, end = 24.dp)
                    .graphicsLayer {
                        val p = pullOutProgress.value.coerceIn(0f, 1f)
                        val capsuleEnterProgress = ((p - 0.72f) / 0.28f).coerceIn(0f, 1f)
                        val sharePreviewHideAlpha = if (isSharePreviewOpen) {
                            (1f - sharePreviewProgress.value.coerceIn(0f, 1f))
                        } else {
                            1f
                        }
                        alpha = capsuleEnterProgress * putBackCapsuleExitAlpha.value.coerceIn(0f, 1f) * sharePreviewHideAlpha
                        translationY = (1f - capsuleEnterProgress) * 10.dp.toPx()
                    }
                    .zIndex(25f),
            ) {
                // 正面卡片下方极克制微提示（当前会话首次翻面后常驻隐藏，回归蓝本 k09 纯粹留白）
                if (!isShowingBackFace && !hasFlippedOnce) {
                    Text(
                        text = "轻点卡片翻面",
                        color = Color(0xFF3E3024).copy(alpha = 0.52f),
                        fontSize = 11.sp,
                        letterSpacing = 0.8.sp,
                    )
                }

                // 唯一居中「放回架上」深炭黑圆角胶囊 (#1E1B18 底、纯白字、height = 42.dp、按压缩放 0.95f，延迟至 graphicsLayer 读值零重组)
                val putBackInteractionSource = remember { MutableInteractionSource() }
                val isPutBackPressed by putBackInteractionSource.collectIsPressedAsState()
                val putBackPressScaleState = animateFloatAsState(
                    targetValue = if (isPutBackPressed) 0.95f else 1f,
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 520f),
                    label = "putBackCapsulePressScale",
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .graphicsLayer {
                            val putBackPressScale = putBackPressScaleState.value
                            scaleX = putBackPressScale
                            scaleY = putBackPressScale
                        }
                        .height(42.dp)
                        .shadow(
                            elevation = 10.dp,
                            shape = pillShape,
                            ambientColor = Color.Black.copy(alpha = 0.25f),
                            spotColor = Color.Black.copy(alpha = 0.35f),
                        )
                        .clip(pillShape)
                        .background(Color(0xFF1E1B18))
                        .border(
                            0.65.dp,
                            Brush.verticalGradient(
                                listOf(
                                    Color(0xFFFFFFFF).copy(alpha = 0.18f),
                                    Color(0xFF000000).copy(alpha = 0.32f),
                                ),
                            ),
                            CircleShape,
                        )
                        .semantics { contentDescription = "放回明信片架" }
                        .clickable(
                            interactionSource = putBackInteractionSource,
                            indication = null,
                            enabled = !isSharePreviewOpen,
                            role = Role.Button,
                            onClick = { triggerPutBackToRack() },
                        )
                        .padding(horizontal = 28.dp),
                ) {
                    Text(
                        text = "放回架上",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.6.sp,
                    )
                }
            }
        }

        // 4.5. 3:4 双面明信片晒图成片预览浮层（零穿透画廊聚光暗幕 + 双风格一键切换 + graphicsLayer 缩放与透明度过渡）
        if (isSharePreviewOpen) {
            ShareCardPreviewOverlay(
                previewBitmap = sharePreviewBitmap,
                selectedStyle = selectedShareCardStyle,
                story = storyDraft,
                location = locationDraft,
                isLoading = isSharePreviewLoading,
                isSaving = isSavingShareCard,
                isSavedSuccess = isShareCardSavedSuccess,
                isSharing = isPreparingShare,
                progressProvider = { sharePreviewProgress.value },
                statusBarTopDp = statusBarTopDp,
                navBarBottomDp = navBarBottomDp,
                tactile = tactile,
                onSelectStyle = { style -> selectShareCardStyle(style) },
                onDismiss = { dismissShareCardPreview() },
                onSaveToGallery = { saveShareCardToGalleryNow() },
                onShareToFriends = { sharePostcardNow() },
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(35f),
            )
        }

        // 5. 轻提示微胶囊
        if (!toastMessage.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = navBarBottomDp + 78.dp)
                    .zIndex(40f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xE61E1B18))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(
                    text = toastMessage.orEmpty(),
                    color = Color(0xFFF5EFE6),
                    fontSize = 12.5.sp,
                )
            }
        }
    }
}

/**
 * 1:1 复刻 `k09_6.77s.png` 的详情页正面实体明信片：
 * - `#E8DEC9` 暖米微点纹纸质边框（`10.dp` 精致外框，`2.dp` 裁纸微圆角，深沉柔和悬浮投影）；
 * - 内部呈现高清照片（及手账涂鸦层）；
 * - 若该明信片含有留声，在边框下沿右下角点缀一枚极克制的微雕小黑胶印记。
 */
@Composable
private fun PostcardRackFrontCard(
    record: MemoryRecord,
    hasVoiceMemo: Boolean,
    isVoicePlaying: Boolean = false,
    reelAngleDegProvider: () -> Float = { 0f },
    voiceDurationMs: Long = 0L,
    voiceElapsedMs: Long = 0L,
    journalDocument: PaperJournalDocument?,
    isJournalEditing: Boolean,
    journalUiState: PaperJournalUiState,
    renderTier: CraftRenderTier,
    developProgressProvider: () -> Float = { 1f },
    developTimeSecondsProvider: () -> Float = { 0f },
    pullOutProgressProvider: (() -> Float)? = null,
    startScale: Float = PutBackHandoffMath.DEFAULT_FALLBACK_START_SCALE,
    borderPaddingDp: Dp = 10.dp,
    cardCornerDp: Dp = 2.dp,
    cardShadowElevationDp: Dp = 28.dp,
    onStrokeCommitted: (com.lifecamera.app.ui.journal.PaperStroke) -> Unit,
    onTapVoiceCapsule: () -> Unit = {},
    onTapToFlip: () -> Unit,
    tactile: TactileEngine? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val resolvedPullOutP = pullOutProgressProvider?.invoke()?.coerceIn(0f, 1f)
    val effectiveBorderPaddingDp = if (resolvedPullOutP != null) {
        PutBackHandoffMath.computeEquivalentBorderPaddingDp(
            progress = resolvedPullOutP,
            startScale = startScale,
        ).dp
    } else {
        borderPaddingDp
    }
    val effectiveCardCornerDp = if (resolvedPullOutP != null) {
        PutBackHandoffMath.computeEquivalentCornerRadiusDp(
            progress = resolvedPullOutP,
            startScale = startScale,
        ).dp
    } else {
        cardCornerDp
    }
    val effectiveShadowElevationDp = if (resolvedPullOutP != null) {
        PutBackHandoffMath.computeDynamicShadowElevationDp(resolvedPullOutP).dp
    } else {
        cardShadowElevationDp
    }
    // 回架时平滑收敛至与架槽一致的微圆角
    val cardShape = RoundedCornerShape(effectiveCardCornerDp)
    val decodePx = LifeCameraApplication.activeCacheBudget.maxDisplayDecodePx

    val photoRequest = remember(record.photoPath, decodePx) {
        ImageRequest.Builder(context)
            .data(File(record.photoPath))
            .size(decodePx)
            .precision(Precision.INEXACT)
            .crossfade(false)
            .build()
    }

    Box(
        modifier = modifier
            .shadow(
                elevation = effectiveShadowElevationDp,
                shape = cardShape,
                ambientColor = Color(0xFF3B2816).copy(alpha = 0.42f),
                spotColor = Color(0xFF24170B).copy(alpha = 0.56f),
            )
            .clip(cardShape)
            .border(
                width = 0.5.dp,
                color = Color(0xFFFFFDF9).copy(alpha = 0.55f),
                shape = cardShape,
            )
            .then(
                if (!isJournalEditing) {
                    Modifier
                        .semantics { contentDescription = "轻触翻面查看明信片背面与留声" }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onTapToFlip,
                        )
                } else {
                    Modifier
                },
            ),
    ) {
        // 冷压 350gsm 厚棉纸正面相纸框 PBR 贴图（全面替换写死纯色纸边，保留细腻棉纸纤维 + 四边压纹斜面 + 内窗压痕微影）
        Image(
            painter = painterResource(id = R.drawable.pbr_postcard_front_frame),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize(),
        )
        Image(
            painter = painterResource(id = R.drawable.pbr_postcard_kraft_back),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = 0.06f },
        )

        // 左上受光微亮边 + 右下 1.dp 暗部纸芯切边（强化实体裁纸厚度）
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(0.6.dp)
                .background(Color(0xFFFFFDF8).copy(alpha = 0.72f)),
        )
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .width(0.6.dp)
                .fillMaxSize()
                .background(Color(0xFFFFFDF8).copy(alpha = 0.56f)),
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(1.dp)
                .background(Color(0xFF9C8B74).copy(alpha = 0.48f)),
        )
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(1.dp)
                .fillMaxSize()
                .background(Color(0xFF9C8B74).copy(alpha = 0.42f)),
        )

        // 内嵌高清照片（暖棉纸实体外框内嵌黑曜石暗房显影内腔 + 60/120fps 零重组像素针瀑布 Shader）
        val isDevelopingShaderActive by remember(developProgressProvider) {
            derivedStateOf { developProgressProvider() < PhotoDissolveRebuildShader.COMPLETION_ZERO_THRESHOLD }
        }
        val developRuntimeShader = remember(isDevelopingShaderActive) {
            if (isDevelopingShaderActive) {
                PhotoDissolveRebuildShader.createRuntimeShaderOrNull()
            } else {
                null
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(effectiveBorderPaddingDp)
                .clip(RoundedCornerShape(1.dp))
                .background(if (isDevelopingShaderActive) Color(0xFF010102) else Color(0xFFD9CBB4)),
        ) {
            AsyncImage(
                model = photoRequest,
                contentDescription = record.note.ifBlank { "明信片正面照片" },
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val currentProgress = developProgressProvider().coerceIn(0f, 1f)
                        if (isDevelopingShaderActive && currentProgress < PhotoDissolveRebuildShader.COMPLETION_ZERO_THRESHOLD) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                val fx = PhotoDissolveRebuildShader.createRenderEffectOrNull(
                                    shader = developRuntimeShader,
                                    width = size.width,
                                    height = size.height,
                                    timeSeconds = developTimeSecondsProvider(),
                                    progress = currentProgress,
                                    warmPaperMode = false,
                                )
                                renderEffect = fx?.asComposeRenderEffect()
                                alpha = 1f
                            } else {
                                renderEffect = null
                                val smoothReveal = currentProgress * currentProgress * (3f - 2f * currentProgress)
                                alpha = smoothReveal.coerceIn(0f, 1f)
                            }
                        } else {
                            renderEffect = null
                            alpha = 1f
                        }
                    },
            )

            // 哈内姆勒艺术微喷丝绒相纸 38° 柔和斜向漫反射镀膜（alpha = 0.10f，立显实体纸面受光）
            Image(
                painter = painterResource(id = R.drawable.pbr_photo_matte_sheen),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = 0.10f },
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

        // 若含有语音留声，在正面右下角呈现磨砂暖炭半透声波微胶囊（直觉可点播/暂停 + 0.94f 按压弹簧 + 播放态黑胶 45°/s 匀速慢转）
        if (hasVoiceMemo && !isJournalEditing) {
            val capsuleShape = RoundedCornerShape(999.dp)
            val durationLabel = remember(voiceDurationMs, isVoicePlaying, voiceElapsedMs) {
                formatFrontVoiceCapsuleDuration(
                    durationMs = voiceDurationMs,
                    isPlaying = isVoicePlaying,
                    elapsedMs = voiceElapsedMs,
                )
            }
            val voiceCapsuleInteractionSource = remember { MutableInteractionSource() }
            val isVoiceCapsulePressed by voiceCapsuleInteractionSource.collectIsPressedAsState()
            var wasVoiceCapsulePressed by remember { mutableStateOf(false) }
            LaunchedEffect(isVoiceCapsulePressed) {
                if (isVoiceCapsulePressed && !wasVoiceCapsulePressed) {
                    tactile?.haptic(HapticCue.TICK)
                }
                wasVoiceCapsulePressed = isVoiceCapsulePressed
            }
            val voiceCapsulePressScaleState = animateFloatAsState(
                targetValue = if (isVoiceCapsulePressed) 0.94f else 1f,
                animationSpec = spring(dampingRatio = 0.68f, stiffness = 580f),
                label = "frontVoiceCapsulePressScale",
            )
            val capsuleBg by animateColorAsState(
                targetValue = if (isVoicePlaying) {
                    Color(0xFFC26442).copy(alpha = 0.82f)
                } else {
                    Color(0xFF2B221B).copy(alpha = 0.56f)
                },
                animationSpec = tween(durationMillis = 180),
                label = "frontVoiceCapsuleBg",
            )
            val capsuleBorder by animateColorAsState(
                targetValue = if (isVoicePlaying) {
                    Color(0xFFF5EDE0).copy(alpha = 0.36f)
                } else {
                    Color(0xFFF5EDE0).copy(alpha = 0.28f)
                },
                animationSpec = tween(durationMillis = 180),
                label = "frontVoiceCapsuleBorder",
            )
            val capsuleContentColor = Color(0xFFF5EDE0).copy(alpha = 0.92f)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 15.dp, bottom = 15.dp)
                    .graphicsLayer {
                        val voiceCapsulePressScale = voiceCapsulePressScaleState.value
                        scaleX = voiceCapsulePressScale
                        scaleY = voiceCapsulePressScale
                    }
                    .shadow(
                        elevation = 3.dp,
                        shape = capsuleShape,
                        ambientColor = Color(0xFF3A281A).copy(alpha = 0.18f),
                        spotColor = Color(0xFF2B1D12).copy(alpha = 0.24f),
                    )
                    .clip(capsuleShape)
                    .background(capsuleBg)
                    .border(width = 0.6.dp, color = capsuleBorder, shape = capsuleShape)
                    .semantics {
                        contentDescription = if (isVoicePlaying) "暂停明信片留声" else "播放明信片留声"
                    }
                    .clickable(
                        interactionSource = voiceCapsuleInteractionSource,
                        indication = null,
                        role = Role.Button,
                        onClick = onTapVoiceCapsule,
                    )
                    .padding(horizontal = 7.dp, vertical = 3.dp),
            ) {
                Icon(
                    imageVector = MuseumVectorIcons.MiniVinyl,
                    contentDescription = null,
                    tint = capsuleContentColor,
                    modifier = Modifier
                        .size(10.dp)
                        .graphicsLayer {
                            val reelAngleDeg = reelAngleDegProvider()
                            rotationZ = computeFrontMiniVinylRotationDeg(reelAngleDeg)
                        },
                )
                Text(
                    text = durationLabel,
                    color = capsuleContentColor,
                    fontSize = 9.5.sp,
                    fontFamily = LifeFonts.TechMono,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.3.sp,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
            }
        }
    }
}

internal const val FRONT_MINI_VINYL_TARGET_SPEED_DEG_PER_SEC: Float = 45f

internal fun computeFrontMiniVinylRotationDeg(reelAngleDeg: Float): Float {
    if (!reelAngleDeg.isFinite()) return 0f
    val speedScale = FRONT_MINI_VINYL_TARGET_SPEED_DEG_PER_SEC /
        PostcardFlipAndCassetteContract.CASSETTE_PLAYING_TARGET_VEL_DEG_PER_SEC
    val scaled = (reelAngleDeg * speedScale) % 360f
    return if (scaled < 0f) scaled + 360f else scaled
}

internal fun formatFrontVoiceCapsuleDuration(
    durationMs: Long,
    isPlaying: Boolean = false,
    elapsedMs: Long = 0L,
): String {
    if (isPlaying) {
        val elapsedSec = (elapsedMs.coerceAtLeast(0L) / 1000L)
        val mins = elapsedSec / 60L
        val secs = elapsedSec % 60L
        return "$mins:${secs.toString().padStart(2, '0')}"
    }
    if (durationMs <= 0L) return "留声"
    val totalSec = (durationMs / 1000L).coerceAtLeast(1L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return "$mins:${secs.toString().padStart(2, '0')}"
}

/**
 * 3:4 双面编辑感明信片晒图成片预览浮层：
 * - 克制的暖调磨砂半透幕布 + 右上角收起圆钮（点击空白区或返回键亦可优雅收起）；
 * - 居中以 3:4 比例展示异步渲染好的双面编辑感晒图卡（配轻暖棕悬空影）；
 * - 下方提供「保存晒图卡」与「分享给好友」两枚实体感胶囊按钮；
 * - 全部入场/退场与按压过渡仅由 `graphicsLayer` 驱动。
 */
/** 非 Compose 状态载体：在 60fps 音频帧循环中记录高精度毫秒时长而不触发顶层重组。 */
private class ElapsedMsHolder(
    var rawElapsedMs: Long = 0L,
)

@Composable
private fun ShareCardPreviewOverlay(
    previewBitmap: Bitmap?,
    selectedStyle: ShareCardStyle,
    story: String = "",
    location: String = "",
    isLoading: Boolean,
    isSaving: Boolean,
    isSavedSuccess: Boolean = false,
    isSharing: Boolean,
    progressProvider: () -> Float,
    statusBarTopDp: Dp,
    navBarBottomDp: Dp,
    tactile: TactileEngine,
    onSelectStyle: (ShareCardStyle) -> Unit,
    onDismiss: () -> Unit,
    onSaveToGallery: () -> Unit,
    onShareToFriends: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cardShape = RoundedCornerShape(8.dp)
    val pillShape = CircleShape
    val overlayScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val clipboardManager = LocalClipboardManager.current
    val dismissDragThresholdPx = with(density) { 110.dp.toPx() }
    val horizontalSwipeThresholdPx = with(density) {
        SHARE_PREVIEW_HORIZONTAL_SWIPE_THRESHOLD_DP.dp.toPx()
    }
    val latestSelectedStyle by rememberUpdatedState(selectedStyle)
    val latestOnSelectStyle by rememberUpdatedState(onSelectStyle)
    val cardDragOffsetY = remember { Animatable(0f) }
    var isCaptionCopied by remember { mutableStateOf(false) }
    var captionCopiedResetJob by remember { mutableStateOf<Job?>(null) }
    DisposableEffect(Unit) {
        onDispose { captionCopiedResetJob?.cancel() }
    }

    // 风格切换时叠加一次极克制的 0.978f -> 1.0f 暗房换片物理微压弹（零透明度闪烁）
    val styleSwitchCardScale = remember { Animatable(1f) }
    var lastAnimatedStyle by remember { mutableStateOf(selectedStyle) }
    LaunchedEffect(selectedStyle) {
        if (selectedStyle != lastAnimatedStyle) {
            lastAnimatedStyle = selectedStyle
            styleSwitchCardScale.snapTo(0.978f)
            styleSwitchCardScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.74f, stiffness = 440f),
            )
        }
    }

    Box(modifier = modifier) {
        // 外层暗幕背景：在 graphicsLayer 阶段直接联动 cardDragOffsetY.value（零重组），点击空白暗幕触发 HapticCue.TICK 单手极速收起且严禁穿透到底层明信片
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = progressProvider().coerceIn(0f, 1f) *
                        (1f - (cardDragOffsetY.value.coerceAtLeast(0f) / 700f).coerceIn(0f, 0.45f))
                }
                .background(Color(0xFF1A1410).copy(alpha = 0.86f))
                .semantics {
                    contentDescription = "轻触暗幕空白区收起晒图预览"
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {
                        tactile.haptic(HapticCue.TICK)
                        onDismiss()
                    },
                ),
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = progressProvider().coerceIn(0f, 1f)
                },
        ) {
            // 右上角轻暖磨砂关闭圆钮（两段式触觉：isPressed 上升沿 HapticCue.TICK -> 释放执行 HapticCue.CLICK）
            val closeInteractionSource = remember { MutableInteractionSource() }
            val isClosePressed by closeInteractionSource.collectIsPressedAsState()
            var wasClosePressed by remember { mutableStateOf(false) }
            LaunchedEffect(isClosePressed) {
                if (isClosePressed && !wasClosePressed) {
                    tactile.haptic(HapticCue.TICK)
                }
                wasClosePressed = isClosePressed
            }
            val closePressScaleState = animateFloatAsState(
                targetValue = if (isClosePressed) 0.92f else 1f,
                animationSpec = spring(dampingRatio = 0.70f, stiffness = 560f),
                label = "sharePreviewClosePressScale",
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = statusBarTopDp + 28.dp, end = 22.dp)
                    .graphicsLayer {
                        val closePressScale = closePressScaleState.value
                        scaleX = closePressScale
                        scaleY = closePressScale
                    }
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF2B221B).copy(alpha = 0.76f))
                    .border(
                        width = 0.6.dp,
                        brush = Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = 0.24f),
                                Color.White.copy(alpha = 0.06f),
                            ),
                        ),
                        shape = CircleShape,
                    )
                    .semantics { contentDescription = "关闭晒图预览" }
                    .clickable(
                        interactionSource = closeInteractionSource,
                        indication = null,
                        role = Role.Button,
                        onClick = {
                            tactile.haptic(HapticCue.CLICK)
                            onDismiss()
                        },
                    ),
            ) {
                Icon(
                    imageVector = MuseumVectorIcons.Close,
                    contentDescription = null,
                    tint = Color(0xFFFBF7F0),
                    modifier = Modifier.size(16.dp),
                )
            }

            // 中央 3:4 双面明信片晒图卡 + 底部双胶囊操作栏
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        top = statusBarTopDp + 58.dp,
                        bottom = navBarBottomDp + 34.dp,
                        start = 26.dp,
                        end = 26.dp,
                    )
                    .graphicsLayer {
                        val p = progressProvider().coerceIn(0f, 1f)
                        val s = 0.92f + 0.08f * p
                        scaleX = s
                        scaleY = s
                        translationY = (1f - p) * 18.dp.toPx()
                    },
            ) {
                // 外层正交包装 Box：未施加 translationY，以稳定世界坐标采样 detectVerticalDragGestures 与 VelocityTracker，消除快拉速度漂移
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth(0.86f)
                        .aspectRatio(3f / 4f)
                        .pointerInput(dismissDragThresholdPx) {
                            coroutineScope {
                                val dragSnapChannel = Channel<Float>(Channel.CONFLATED)
                                val dragSnapJob = launch {
                                    for (targetY in dragSnapChannel) {
                                        cardDragOffsetY.snapTo(targetY)
                                    }
                                }
                                var springBackJob: Job? = null
                                var dragYAcc = 0f
                                var velocityTracker = VelocityTracker()
                                try {
                                    detectVerticalDragGestures(
                                        onDragStart = {
                                            springBackJob?.cancel()
                                            dragSnapChannel.tryReceive()
                                            dragYAcc = cardDragOffsetY.value.coerceAtLeast(0f)
                                            velocityTracker = VelocityTracker()
                                        },
                                        onVerticalDrag = { change, dragAmount ->
                                            if (dragAmount > 0f || dragYAcc > 0f) {
                                                val nextY = (dragYAcc + dragAmount).coerceAtLeast(0f)
                                                change.consume()
                                                dragYAcc = nextY
                                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                                dragSnapChannel.trySend(nextY)
                                            }
                                        },
                                        onDragEnd = {
                                            dragSnapChannel.tryReceive()
                                            val vy = velocityTracker.calculateVelocity().y
                                            if (dragYAcc > dismissDragThresholdPx || vy > 900f) {
                                                tactile.haptic(HapticCue.TICK)
                                                onDismiss()
                                            } else {
                                                springBackJob?.cancel()
                                                springBackJob = overlayScope.launch {
                                                    cardDragOffsetY.animateTo(
                                                        targetValue = 0f,
                                                        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
                                                    )
                                                }
                                            }
                                        },
                                        onDragCancel = {
                                            dragSnapChannel.tryReceive()
                                            springBackJob?.cancel()
                                            springBackJob = overlayScope.launch {
                                                cardDragOffsetY.animateTo(
                                                    targetValue = 0f,
                                                    animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
                                                )
                                            }
                                        },
                                    )
                                } finally {
                                    springBackJob?.cancel()
                                    dragSnapJob.cancel()
                                    dragSnapChannel.close()
                                }
                            }
                        }
                        .pointerInput(horizontalSwipeThresholdPx) {
                            var dragStartPos = Offset.Zero
                            var totalDragX = 0f
                            var totalDragY = 0f
                            var hasSwitchedInGesture = false
                            detectHorizontalDragGestures(
                                onDragStart = { startOffset ->
                                    dragStartPos = startOffset
                                    totalDragX = 0f
                                    totalDragY = 0f
                                    hasSwitchedInGesture = false
                                },
                                onHorizontalDrag = { change, _ ->
                                    change.consume()
                                    totalDragX = change.position.x - dragStartPos.x
                                    totalDragY = change.position.y - dragStartPos.y
                                    if (!hasSwitchedInGesture) {
                                        val targetStyle = resolveSharePreviewHorizontalSwipeTargetStyle(
                                            totalDragX = totalDragX,
                                            totalDragY = totalDragY,
                                            thresholdPx = horizontalSwipeThresholdPx,
                                            currentStyle = latestSelectedStyle,
                                        )
                                        if (targetStyle != null) {
                                            hasSwitchedInGesture = true
                                            latestOnSelectStyle(targetStyle)
                                        }
                                    }
                                },
                                onDragEnd = {
                                    if (!hasSwitchedInGesture) {
                                        val targetStyle = resolveSharePreviewHorizontalSwipeTargetStyle(
                                            totalDragX = totalDragX,
                                            totalDragY = totalDragY,
                                            thresholdPx = horizontalSwipeThresholdPx,
                                            currentStyle = latestSelectedStyle,
                                        )
                                        if (targetStyle != null) {
                                            latestOnSelectStyle(targetStyle)
                                        }
                                    }
                                    totalDragX = 0f
                                    totalDragY = 0f
                                    hasSwitchedInGesture = false
                                },
                                onDragCancel = {
                                    totalDragX = 0f
                                    totalDragY = 0f
                                    hasSwitchedInGesture = false
                                },
                            )
                        },
                ) {
                    // 内层 3:4 成片卡片：在绘制图层阶段执行跟手 translationY、下拉阻尼缩放与风格切换微压弹
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val dragY = cardDragOffsetY.value.coerceAtLeast(0f)
                                translationY = dragY
                                val dragScale = 1f - (dragY / 900f).coerceIn(0f, 0.08f)
                                val s = dragScale * styleSwitchCardScale.value
                                scaleX = s
                                scaleY = s
                            },
                    ) {
                        // 0 KB 增量复用现有离线烘焙 3cm 方向性悬空软影（暗房黑胶略微加深以利深色卡面立体浮起）
                        Image(
                            painter = painterResource(id = R.drawable.pbr_postcard_float_shadow),
                            contentDescription = null,
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = 1.14f
                                    scaleY = 1.12f
                                    translationX = 8.dp.toPx()
                                    translationY = 12.dp.toPx()
                                    alpha = if (selectedStyle == ShareCardStyle.DARKROOM_VINYL) 0.96f else 0.88f
                                },
                        )
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxSize()
                                .shadow(
                                    elevation = if (selectedStyle == ShareCardStyle.DARKROOM_VINYL) 26.dp else 20.dp,
                                    shape = cardShape,
                                    ambientColor = if (selectedStyle == ShareCardStyle.DARKROOM_VINYL) {
                                        Color(0xFF0A0704).copy(alpha = 0.52f)
                                    } else {
                                        Color(0xFF2B1C10).copy(alpha = 0.34f)
                                    },
                                    spotColor = if (selectedStyle == ShareCardStyle.DARKROOM_VINYL) {
                                        Color(0xFF060402).copy(alpha = 0.68f)
                                    } else {
                                        Color(0xFF1A1008).copy(alpha = 0.46f)
                                    },
                                )
                                .clip(cardShape)
                                .background(
                                    if (selectedStyle == ShareCardStyle.DARKROOM_VINYL) {
                                        Color(0xFF1E1A17)
                                    } else {
                                        Color(0xFFF4ECE0)
                                    },
                                )
                                .border(
                                    width = 0.75.dp,
                                    brush = if (selectedStyle == ShareCardStyle.DARKROOM_VINYL) {
                                        Brush.verticalGradient(
                                            listOf(
                                                Color(0xFFD8BC8E).copy(alpha = 0.28f),
                                                Color(0xFF5A4936).copy(alpha = 0.18f),
                                            ),
                                        )
                                    } else {
                                        Brush.verticalGradient(
                                            listOf(
                                                Color(0xFFFFFCF6).copy(alpha = 0.82f),
                                                Color(0xFFD9C9B2).copy(alpha = 0.35f),
                                                Color(0xFF7D6952).copy(alpha = 0.48f),
                                            ),
                                        )
                                    },
                                    shape = cardShape,
                                )
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = {},
                                ),
                        ) {
                            val safeBitmap = previewBitmap?.takeIf { !it.isRecycled }
                            if (safeBitmap != null) {
                                val imageBitmap = remember(safeBitmap) { safeBitmap.asImageBitmap() }
                                Image(
                                    bitmap = imageBitmap,
                                    contentDescription = "3:4 双面明信片晒图成片预览",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                // 0 KB 增量轻叠实拍相纸微粒肌理：暗房黑胶 alpha = 0.08f 呈现哑光暗房微粒，暖棉纸 alpha = 0.22f 保留棉纸触感
                                if (selectedStyle == ShareCardStyle.DARKROOM_VINYL) {
                                    Image(
                                        painter = painterResource(id = R.drawable.pbr_fomz_paper_surface),
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        alpha = 0.08f,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Image(
                                        painter = painterResource(id = R.drawable.pbr_fomz_paper_surface),
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        alpha = 0.22f,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            } else {
                                Text(
                                    text = if (isLoading) "正在排版成片…" else "预览生成失败",
                                    color = if (selectedStyle == ShareCardStyle.DARKROOM_VINYL) {
                                        Color(0xFFCBBBA4)
                                    } else {
                                        Color(0xFF6B5A49)
                                    },
                                    fontSize = 12.5.sp,
                                    letterSpacing = 0.6.sp,
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // 极简双风格切换微胶囊（单一底层白色弹簧滑块 + 外框 0.6.dp 内凹槽微边 + 滑块 0.6.dp 顶亮微倒角 + HapticCue.TICK）
                val styleTrackShape = RoundedCornerShape(999.dp)
                val styleTabWidthDp = 78.dp
                val styleTabHeightDp = 26.dp
                val styleTabGapDp = 3.dp
                val tabStepPx = with(density) { (styleTabWidthDp + styleTabGapDp).toPx() }
                val thumbProgressState = animateFloatAsState(
                    targetValue = if (selectedStyle == ShareCardStyle.DARKROOM_VINYL) 1f else 0f,
                    animationSpec = spring(dampingRatio = 0.78f, stiffness = 460f),
                    label = "shareStyleThumbProgress",
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .clip(styleTrackShape)
                            .background(Color(0xFF2B221B).copy(alpha = 0.78f))
                            .border(
                                width = 0.6.dp,
                                brush = Brush.verticalGradient(
                                    listOf(
                                        Color.Black.copy(alpha = 0.45f),
                                        Color.White.copy(alpha = 0.14f),
                                    ),
                                ),
                                shape = styleTrackShape,
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {},
                            )
                            .padding(3.dp),
                    ) {
                        // 单一底层白色滑块：经 graphicsLayer { translationX } 延迟读值平滑滑动（零重组），保留 0.6.dp 顶亮微倒角
                        Box(
                            modifier = Modifier
                                .width(styleTabWidthDp)
                                .height(styleTabHeightDp)
                                .graphicsLayer {
                                    val thumbProgress = thumbProgressState.value
                                    translationX = thumbProgress * tabStepPx
                                }
                                .clip(styleTrackShape)
                                .background(Color(0xFFF6EFE4))
                                .border(
                                    width = 0.6.dp,
                                    brush = Brush.verticalGradient(
                                        listOf(
                                            Color.White.copy(alpha = 0.85f),
                                            Color(0xFFCBBBA4).copy(alpha = 0.45f),
                                        ),
                                    ),
                                    shape = styleTrackShape,
                                ),
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(styleTabGapDp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ShareCardStyle.entries.forEach { style ->
                                val isSelected = selectedStyle == style
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .width(styleTabWidthDp)
                                        .height(styleTabHeightDp)
                                        .clip(styleTrackShape)
                                        .semantics {
                                            contentDescription = "切换晒图风格：${style.displayLabel}"
                                        }
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            role = Role.Button,
                                            onClick = { onSelectStyle(style) },
                                        ),
                                ) {
                                    Text(
                                        text = style.displayLabel,
                                        color = if (isSelected) Color(0xFF241C16) else Color(0xFFE7DCD0).copy(alpha = 0.78f),
                                        fontSize = 11.5.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        letterSpacing = 0.3.sp,
                                        style = TextStyle(
                                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                                        ),
                                    )
                                }
                            }
                        }
                    }

                    // 有故事时右侧极克制暖沙磨砂微胶囊「复制配文」（两段式触觉：按下上升沿 TICK -> 释放 CONFIRM，1.4s 自动复原）
                    if (story.isNotBlank()) {
                        val copyInteractionSource = remember { MutableInteractionSource() }
                        val isCopyPressed by copyInteractionSource.collectIsPressedAsState()
                        var wasCopyPressed by remember { mutableStateOf(false) }
                        LaunchedEffect(isCopyPressed) {
                            if (isCopyPressed && !wasCopyPressed) {
                                tactile.haptic(HapticCue.TICK)
                            }
                            wasCopyPressed = isCopyPressed
                        }
                        val copyPressScaleState = animateFloatAsState(
                            targetValue = if (isCopyPressed) 0.94f else 1f,
                            animationSpec = spring(dampingRatio = 0.72f, stiffness = 540f),
                            label = "sharePreviewCopyCaptionPressScale",
                        )
                        val copyBgColor by animateColorAsState(
                            targetValue = if (isCaptionCopied) {
                                Color(0xFF2D4A2B).copy(alpha = 0.88f)
                            } else {
                                Color(0xFF2B221B).copy(alpha = 0.78f)
                            },
                            animationSpec = spring(dampingRatio = 0.84f, stiffness = 420f),
                            label = "sharePreviewCopyCaptionBgColor",
                        )
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .height(styleTabHeightDp + 6.dp)
                                .graphicsLayer {
                                    val copyPressScale = copyPressScaleState.value
                                    scaleX = copyPressScale
                                    scaleY = copyPressScale
                                }
                                .clip(CircleShape)
                                .background(copyBgColor)
                                .border(
                                    width = 0.6.dp,
                                    brush = Brush.verticalGradient(
                                        listOf(
                                            Color(0xFFFFFFFF).copy(alpha = 0.22f),
                                            Color(0xFF000000).copy(alpha = 0.36f),
                                        ),
                                    ),
                                    shape = CircleShape,
                                )
                                .semantics {
                                    contentDescription = if (isCaptionCopied) "已复制配文" else "复制配文"
                                }
                                .clickable(
                                    interactionSource = copyInteractionSource,
                                    indication = null,
                                    role = Role.Button,
                                    onClick = {
                                        val formattedCaption = formatShareCaptionForClipboard(
                                            story = story,
                                            location = location,
                                        )
                                        if (formattedCaption.isNotEmpty()) {
                                            clipboardManager.setText(AnnotatedString(formattedCaption))
                                            tactile.haptic(HapticCue.CONFIRM)
                                            isCaptionCopied = true
                                            captionCopiedResetJob?.cancel()
                                            captionCopiedResetJob = overlayScope.launch {
                                                delay(1400L)
                                                isCaptionCopied = false
                                            }
                                        }
                                    },
                                )
                                .padding(horizontal = 12.dp),
                        ) {
                            Text(
                                text = if (isCaptionCopied) "✓ 已复制" else "复制配文",
                                color = if (isCaptionCopied) Color(0xFFE7EFE4) else Color(0xFFF3E9DC),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                letterSpacing = 0.3.sp,
                                style = TextStyle(
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                ),
                            )
                        }
                    }
                }

            Spacer(modifier = Modifier.height(14.dp))

            // 双枚实体感胶囊按钮：保存晒图卡 + 分享给好友
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(0.86f),
            ) {
                val saveInteractionSource = remember { MutableInteractionSource() }
                val isSavePressed by saveInteractionSource.collectIsPressedAsState()
                var wasSavePressed by remember { mutableStateOf(false) }
                LaunchedEffect(isSavePressed) {
                    if (isSavePressed && !wasSavePressed && !isSaving && !isLoading && !isSavedSuccess) {
                        tactile.haptic(HapticCue.TICK)
                    }
                    wasSavePressed = isSavePressed
                }
                val savePressScaleState = animateFloatAsState(
                    targetValue = if (isSavePressed) 0.95f else 1f,
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 540f),
                    label = "sharePreviewSavePressScale",
                )
                val saveSuccessBounceScale = remember { Animatable(1f) }
                LaunchedEffect(isSavedSuccess) {
                    if (isSavedSuccess) {
                        saveSuccessBounceScale.snapTo(1f)
                        saveSuccessBounceScale.animateTo(
                            targetValue = 1.03f,
                            animationSpec = spring(dampingRatio = 0.62f, stiffness = 540f),
                        )
                        saveSuccessBounceScale.animateTo(
                            targetValue = 1f,
                            animationSpec = spring(dampingRatio = 0.62f, stiffness = 540f),
                        )
                    } else {
                        saveSuccessBounceScale.snapTo(1f)
                    }
                }
                val savePillBgColor by animateColorAsState(
                    targetValue = if (isSavedSuccess) Color(0xFFE7EFE4) else Color(0xFFF6EFE4),
                    animationSpec = spring(dampingRatio = 0.84f, stiffness = 420f),
                    label = "sharePreviewSavePillBgColor",
                )
                val savePillBorderTopColor by animateColorAsState(
                    targetValue = if (isSavedSuccess) Color(0xFF9DB896).copy(alpha = 0.65f) else Color(0xFFFFFFFF).copy(alpha = 0.88f),
                    animationSpec = spring(dampingRatio = 0.84f, stiffness = 420f),
                    label = "sharePreviewSavePillBorderTopColor",
                )
                val savePillBorderBottomColor by animateColorAsState(
                    targetValue = if (isSavedSuccess) Color(0xFF6B8A65).copy(alpha = 0.45f) else Color(0xFFCBBBA4).copy(alpha = 0.55f),
                    animationSpec = spring(dampingRatio = 0.84f, stiffness = 420f),
                    label = "sharePreviewSavePillBorderBottomColor",
                )
                val savePillContentColor by animateColorAsState(
                    targetValue = if (isSavedSuccess) Color(0xFF2D4A2B) else Color(0xFF241C16),
                    animationSpec = spring(dampingRatio = 0.84f, stiffness = 420f),
                    label = "sharePreviewSavePillContentColor",
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .graphicsLayer {
                            val savePressScale = savePressScaleState.value
                            val combinedScale = savePressScale * saveSuccessBounceScale.value
                            scaleX = combinedScale
                            scaleY = combinedScale
                            alpha = if (isSaving) 0.72f else 1f
                        }
                        .shadow(
                            elevation = 8.dp,
                            shape = pillShape,
                            ambientColor = Color(0xFF2B1C10).copy(alpha = 0.22f),
                            spotColor = Color(0xFF1A1008).copy(alpha = 0.28f),
                        )
                        .clip(pillShape)
                        .background(savePillBgColor)
                        .border(
                            0.65.dp,
                            Brush.verticalGradient(
                                listOf(
                                    savePillBorderTopColor,
                                    savePillBorderBottomColor,
                                ),
                            ),
                            CircleShape,
                        )
                        .semantics { contentDescription = if (isSavedSuccess) "已存相册" else "保存晒图卡到相册" }
                        .clickable(
                            interactionSource = saveInteractionSource,
                            indication = null,
                            enabled = !isSaving && !isLoading && !isSavedSuccess,
                            role = Role.Button,
                            onClick = onSaveToGallery,
                        )
                        .padding(horizontal = 14.dp),
                ) {
                    Spacer(modifier = Modifier.weight(1f))
                    if (!isSavedSuccess) {
                        Icon(
                            imageVector = MuseumVectorIcons.SaveDownload,
                            contentDescription = null,
                            tint = savePillContentColor,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                    Text(
                        text = when {
                            isSavedSuccess -> "✓ 已存相册"
                            isSaving -> "保存中…"
                            else -> "保存晒图卡"
                        },
                        color = savePillContentColor,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.4.sp,
                        style = TextStyle(
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                    )
                    Spacer(modifier = Modifier.weight(1f))
                }

                val shareFriendInteractionSource = remember { MutableInteractionSource() }
                val isShareFriendPressed by shareFriendInteractionSource.collectIsPressedAsState()
                var wasShareFriendPressed by remember { mutableStateOf(false) }
                LaunchedEffect(isShareFriendPressed) {
                    if (isShareFriendPressed && !wasShareFriendPressed && !isSharing && !isLoading) {
                        tactile.haptic(HapticCue.TICK)
                    }
                    wasShareFriendPressed = isShareFriendPressed
                }
                val shareFriendPressScaleState = animateFloatAsState(
                    targetValue = if (isShareFriendPressed) 0.95f else 1f,
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 540f),
                    label = "sharePreviewFriendPressScale",
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .graphicsLayer {
                            val shareFriendPressScale = shareFriendPressScaleState.value
                            scaleX = shareFriendPressScale
                            scaleY = shareFriendPressScale
                            alpha = if (isSharing) 0.72f else 1f
                        }
                        .shadow(
                            elevation = 10.dp,
                            shape = pillShape,
                            ambientColor = Color.Black.copy(alpha = 0.28f),
                            spotColor = Color.Black.copy(alpha = 0.36f),
                        )
                        .clip(pillShape)
                        .background(Color(0xFF1E1B18))
                        .border(
                            0.65.dp,
                            Brush.verticalGradient(
                                listOf(
                                    Color(0xFFFFFFFF).copy(alpha = 0.20f),
                                    Color(0xFF000000).copy(alpha = 0.35f),
                                ),
                            ),
                            CircleShape,
                        )
                        .semantics { contentDescription = "分享晒图卡给好友" }
                        .clickable(
                            interactionSource = shareFriendInteractionSource,
                            indication = null,
                            enabled = !isSharing && !isLoading,
                            role = Role.Button,
                            onClick = onShareToFriends,
                        )
                        .padding(horizontal = 14.dp),
                ) {
                    Spacer(modifier = Modifier.weight(1f))
                    Icon(
                        imageVector = MuseumVectorIcons.Share,
                        contentDescription = null,
                        tint = Color(0xFFFBF7F0),
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = if (isSharing) "准备中…" else "分享给好友",
                        color = Color(0xFFFBF7F0),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.4.sp,
                        style = TextStyle(
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                    )
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
            }
        }
    }
}

private tailrec fun Context.findDetailHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findDetailHostActivity()
    else -> null
}
