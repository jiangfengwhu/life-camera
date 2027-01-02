package com.lifecamera.app.ui.museum

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader
import android.net.Uri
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
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.snap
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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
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
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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
import com.lifecamera.app.ui.detail.VoicePostcardVideoExporter
import com.lifecamera.app.ui.detail.VoicePostcardVideoSpec
import com.lifecamera.app.ui.detail.VoiceVideoExportOutcome
import com.lifecamera.app.ui.detail.VoiceVideoExportPhase
import kotlin.math.roundToInt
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
import kotlin.math.tanh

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
    const val PUT_BACK_HANDOFF_START_PROGRESS: Float = 0.06f
    const val VOICE_CAPSULE_FADE_START_PROGRESS: Float = 0.35f
    const val VOICE_CAPSULE_FADE_END_PROGRESS: Float = 0.15f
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
     * 计算回架末段（`p <= 0.06f`）上层浮卡在 `graphicsLayer` 中的平滑溶出透明度：
     * - 非回架阶段（`!isReturningToRack`）或 `p >= 0.06f` 严格返回 `1f`；
     * - 回架最后 6% 尾段线性溶出至 `0f`，使位于金属前挡丝后方的真实槽位卡片干脆显露、零叠影感。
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

    /**
     * 计算正面「留声」声波微胶囊在放回书架过程（`isReturningToRack`）中的提前淡出透明度：
     * - 非回架态或 `p >= 0.35f` 恒为 `1f`；
     * - `p` 从 `0.35f` 降至 `0.15f` 区间平滑线性淡出至 `0f`，落槽前回归纯粹纸面，与槽位内无微胶囊状态 100% 无缝衔接。
     */
    fun computeFrontVoiceCapsulePutBackAlpha(
        progress: Float,
        isReturningToRack: Boolean,
    ): Float {
        if (!isReturningToRack) return 1f
        if (!progress.isFinite()) return 0f
        val p = progress.coerceIn(0f, 1f)
        if (p >= VOICE_CAPSULE_FADE_START_PROGRESS) return 1f
        if (p <= VOICE_CAPSULE_FADE_END_PROGRESS) return 0f
        return ((p - VOICE_CAPSULE_FADE_END_PROGRESS) /
            (VOICE_CAPSULE_FADE_START_PROGRESS - VOICE_CAPSULE_FADE_END_PROGRESS)).coerceIn(0f, 1f)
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

private val SHARE_CAPTION_WHITESPACE_REGEX = Regex("[\\s\\u3000]+")
private val SHARE_CAPTION_OUTER_QUOTE_PAIRS = listOf(
    '「' to '」',
    '『' to '』',
    '“' to '”',
)

/**
 * 净化晒图故事正文（纯 Kotlin，100% 兼容既有空故事契约）：
 * - 将 `\r\n` / `\n` 及连续空白折叠为单个空格并 trim；
 * - 若故事首尾已由成对 `「…」`、`『…』` 或 `“…”` 完整包裹，仅剥离最外层成对引号再 trim，杜绝外层排印出现双引号套娃；
 * - 单边不成对引号或分段独立引号原样保留，不做误裁；
 * - 空串、`null`、纯空白或仅成对空引号（如 `「」` / `『』` / `“”`）严格返回 `""`。
 */
internal fun sanitizeShareCaptionStory(rawStory: String?): String {
    val collapsed = rawStory?.replace(SHARE_CAPTION_WHITESPACE_REGEX, " ")?.trim().orEmpty()
    if (collapsed.isEmpty()) return ""
    if (collapsed.length >= 2) {
        val first = collapsed.first()
        val last = collapsed.last()
        val matchedPair = SHARE_CAPTION_OUTER_QUOTE_PAIRS.firstOrNull { (open, close) ->
            first == open && last == close
        }
        if (matchedPair != null) {
            val (open, close) = matchedPair
            var depth = 0
            var wrappedBySingleOuterPair = true
            for (index in collapsed.indices) {
                when (collapsed[index]) {
                    open -> depth++
                    close -> {
                        depth--
                        if (depth == 0 && index < collapsed.lastIndex) {
                            wrappedBySingleOuterPair = false
                            break
                        }
                    }
                }
            }
            if (wrappedBySingleOuterPair && depth == 0) {
                return collapsed.substring(1, collapsed.lastIndex).trim()
            }
        }
    }
    return collapsed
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
    val cleanStory = sanitizeShareCaptionStory(story)
    if (cleanStory.isEmpty()) return ""
    val cleanLocation = location?.trim().orEmpty()
    return if (cleanLocation.isNotEmpty()) {
        "「$cleanStory」 · $cleanLocation #像诉"
    } else {
        "「$cleanStory」 #像诉"
    }
}

/**
 * 唤起留声短片或 3:4 静态晒图卡分享/保存时静默携配文写入系统剪贴板（零新增按钮、零弹窗噪音）：
 * - 复用 [formatShareCaptionForClipboard] 与「复制配文」保持 100% 一致的去 AI 味小红书配文格式；
 * - 无故事文案时严格返回 `false`，不覆写用户现有剪贴板内容。
 */
internal fun copyShareCaptionSilentlyToClipboard(
    context: Context,
    story: String?,
    location: String?,
): Boolean {
    val formattedCaption = formatShareCaptionForClipboard(story = story, location = location)
    if (formattedCaption.isEmpty()) return false
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        ?: return false
    clipboard.setPrimaryClip(ClipData.newPlainText("像诉配文", formattedCaption))
    return true
}

/**
 * 解析 3:4 静态晒图卡成功落盘系统相册后的阳极黑曜石轻提示文案：
 * - 已同步静默写入配文时收口为极简去 AI 味的 `"已存相册 · 配文已复制"`；
 * - 无故事未触碰剪贴板时保持克制的 `"已存相册"`。
 */
internal fun resolveSavedShareCardToastMessage(captionCopied: Boolean): String {
    return if (captionCopied) "已存相册 · 配文已复制" else "已存相册"
}

/**
 * 解析留声短片导出成功落盘后的阳极黑曜石轻提示文案（4 种组合均 <= 14 字，适配 360dp 窄屏单行不截断）：
 * - 落盘相册且静默复制配文：`"留声短片已存 · 配文已复制"`
 * - 落盘相册但无故事未写剪贴板：`"留声短片已存相册，再点可分享"`
 * - 仅缓存生成且静默复制配文：`"短片已生成 · 配文已复制"`
 * - 仅缓存生成且无故事未写剪贴板：`"留声短片已生成，再点可分享"`
 */
internal fun resolveSavedVoiceVideoToastMessage(
    savedToGallery: Boolean,
    captionCopied: Boolean,
): String = when {
    savedToGallery && captionCopied -> "留声短片已存 · 配文已复制"
    savedToGallery -> "留声短片已存相册，再点可分享"
    captionCopied -> "短片已生成 · 配文已复制"
    else -> "留声短片已生成，再点可分享"
}

/**
 * 构造 3:4 静态晒图卡系统分享 Intent（100% 保持 `image/jpeg` + `EXTRA_STREAM` + 临时读取权限契约）。
 */
internal fun buildSharePostcardIntent(uri: Uri): Intent {
    return Intent(Intent.ACTION_SEND).apply {
        type = "image/jpeg"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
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

internal const val SHARE_PREVIEW_HORIZONTAL_MAX_OFFSET_DP: Float = 26f
internal const val SHARE_PREVIEW_HORIZONTAL_DAMPING_SCALE_DP: Float = 84f
internal const val SHARE_PREVIEW_HORIZONTAL_MAX_TILT_DEG: Float = 4.5f

/**
 * 计算 3:4 晒图预览卡片左右切肤手势的渐进阻尼水平位移（封顶 `±26.dp`，`maxOffsetPx * tanh(totalDragX / dampingScalePx)`）：
 * - 非有限输入或非正参数安全归零；
 * - 关于原点奇对称且严格单调递增，极限渐近封顶至 `±maxOffsetPx`。
 */
internal fun computeSharePreviewHorizontalDampedOffsetPx(
    totalDragX: Float,
    maxOffsetPx: Float,
    dampingScalePx: Float,
): Float {
    if (!totalDragX.isFinite() || !maxOffsetPx.isFinite() || !dampingScalePx.isFinite()) return 0f
    if (maxOffsetPx <= 0f || dampingScalePx <= 0f) return 0f
    val damped = maxOffsetPx * tanh((totalDragX / dampingScalePx).toDouble()).toFloat()
    return damped.coerceIn(-maxOffsetPx, maxOffsetPx)
}

/**
 * 计算 3:4 晒图预览卡片随水平阻尼位移联动的克制 3D Y 轴侧倾角（封顶 `±4.5°`）：
 * - 公式：`(dampedOffsetPx / maxOffsetPx).coerceIn(-1f, 1f) * maxTiltDeg`；
 * - 非有限输入或非正参数安全归零。
 */
internal fun computeSharePreviewHorizontalTiltDeg(
    dampedOffsetPx: Float,
    maxOffsetPx: Float,
    maxTiltDeg: Float = SHARE_PREVIEW_HORIZONTAL_MAX_TILT_DEG,
): Float {
    if (!dampedOffsetPx.isFinite() || !maxOffsetPx.isFinite() || !maxTiltDeg.isFinite()) return 0f
    if (maxOffsetPx <= 0f || maxTiltDeg <= 0f) return 0f
    return (dampedOffsetPx / maxOffsetPx).coerceIn(-1f, 1f) * maxTiltDeg
}

/**
 * 3:4 晒图预览卡左下角微缩 PBR 磁带条「一触原位试听」归一化热区与左侧 LED 光学锚点契约：
 * - 对齐 `EditorialShareCardRenderer` 3:4（`1080×1440`）画布实测像素坐标：
 *   `stripRect = [76..424, 1300..1356]`，左侧 LED 圆心 `(97, 1328)`；
 * - 命中区 `[0.04f, 0.44f] × [0.87f, 0.97f]` 完整包络微缩磁带条并提供舒适指腹留白，同时远避右下「— 像诉」落款；
 * - 试听态仅在左侧 LED 锚点叠加暖琥珀微光（`#D89D58`），减弱动效态保持静态微光不闪烁。
 */
internal object SharePreviewCassetteAuditionSpec {
    const val REFERENCE_CANVAS_WIDTH_PX: Float = 1080f
    const val REFERENCE_CANVAS_HEIGHT_PX: Float = 1440f

    const val HIT_LEFT_FRACTION: Float = 0.04f
    const val HIT_RIGHT_FRACTION: Float = 0.44f
    const val HIT_TOP_FRACTION: Float = 0.87f
    const val HIT_BOTTOM_FRACTION: Float = 0.97f

    // 严格对齐 EditorialShareCardRenderer: ledCx = 76f + 21f = 97f, centerY = (1300f + 1356f) / 2f = 1328f
    const val LED_CENTER_X_FRACTION: Float = 97f / REFERENCE_CANVAS_WIDTH_PX
    const val LED_CENTER_Y_FRACTION: Float = 1328f / REFERENCE_CANVAS_HEIGHT_PX

    const val LED_GLOW_RADIUS_WIDTH_FRACTION: Float = 0.028f
    const val LED_CORE_RADIUS_WIDTH_FRACTION: Float = 0.0055f

    const val LED_GLOW_COLOR_ARGB: Int = 0xFFD89D58.toInt()
    val LED_GLOW_COLOR: Color = Color(0xFFD89D58)
    val LED_CORE_HIGHLIGHT_COLOR: Color = Color(0xFFF2BE68)

    const val BREATH_ALPHA_MIN: Float = 0.36f
    const val BREATH_ALPHA_MAX: Float = 0.92f
    const val REDUCED_MOTION_STATIC_ALPHA: Float = 0.72f
    const val BREATH_CYCLE_HALF_DURATION_MS: Int = 950
    const val AUDITION_LATCH_SOUND_VOLUME: Float = 0.50f
}

/**
 * 判定 3:4 晒图预览卡内局部点击坐标是否落入左下角微缩 PBR 磁带条的舒适热区：
 * - 严格防御 `cardWidthPx <= 0f`、`cardHeightPx <= 0f`、`NaN`、`Infinity` 等非法输入，一律返回 `false`。
 */
internal fun isTapInsideMiniCassetteStrip(
    tapX: Float,
    tapY: Float,
    cardWidthPx: Float,
    cardHeightPx: Float,
): Boolean {
    if (!tapX.isFinite() || !tapY.isFinite() || !cardWidthPx.isFinite() || !cardHeightPx.isFinite()) {
        return false
    }
    if (cardWidthPx <= 0f || cardHeightPx <= 0f) return false
    val normX = tapX / cardWidthPx
    val normY = tapY / cardHeightPx
    return normX in SharePreviewCassetteAuditionSpec.HIT_LEFT_FRACTION..SharePreviewCassetteAuditionSpec.HIT_RIGHT_FRACTION &&
        normY in SharePreviewCassetteAuditionSpec.HIT_TOP_FRACTION..SharePreviewCassetteAuditionSpec.HIT_BOTTOM_FRACTION
}

/**
 * 判定当前晒图预览卡是否允许响应微缩磁带条原位试听：
 * - 仅当存在留声且未处于留声短片导出中（`VoiceVideoExportPhase.EXPORTING`）时允许响应。
 */
internal fun canAuditionSharePreview(
    hasVoiceMemo: Boolean,
    exportPhase: VoiceVideoExportPhase,
): Boolean = hasVoiceMemo && exportPhase != VoiceVideoExportPhase.EXPORTING

/**
 * 生成 3:4 晒图预览卡微缩磁带条原位试听的无障碍语义描述。
 */
internal fun resolveSharePreviewCassetteAuditionContentDescription(
    isAuditionPlaying: Boolean,
): String = if (isAuditionPlaying) {
    "正在试听明信片留声，轻点左下角磁带条暂停"
} else {
    "轻点左下角磁带条试听明信片留声"
}

/**
 * 3:4 晒图预览卡空态/排版中校样占位样式快照（纯 Kotlin 数据契约，供 UI 与 JVM 单测共用）。
 */
internal data class SharePreviewProofPlaceholderStyle(
    val eyebrowText: String,
    val titleText: String,
    val surfaceColorArgb: Int,
    val eyebrowColorArgb: Int,
    val titleColorArgb: Int,
    val dividerColor: Color,
    val eyebrowFontSizeSp: Float,
    val eyebrowLetterSpacingSp: Float,
    val eyebrowFontFeatureSettings: String,
    val titleFontSizeSp: Float,
    val titleLetterSpacingSp: Float,
    val includeFontPadding: Boolean,
) {
    val surfaceColor: Color get() = Color(surfaceColorArgb)
    val eyebrowColor: Color get() = Color(eyebrowColorArgb)
    val titleColor: Color get() = Color(titleColorArgb)
}

/**
 * 3:4 晒图预览卡空态/排版中三段式居中编辑部校样占位规格契约：
 * - 顶眉标：`LifeFonts.TechMono`、`9.sp`、`Medium`、`1.8.sp` 字距、`tnum`、`includeFontPadding = false`；
 * - 极细刊物分隔线：`28.dp × 0.5.dp` 纯 `Box` 绘制，上下各留 `8.dp` 呼吸间距；
 * - 中文主标：`LifeFonts.DisplaySerif`、`14.5.sp`、`Normal`、`0.6.sp` 字距、`includeFontPadding = false`；
 * - 双风格色值均满足 WCAG AA `>= 4.5:1` 对比度约束。
 */
internal object SharePreviewProofPlaceholderSpec {
    const val EYEBROW_LOADING_TEXT: String = "EDITORIAL PROOF · RENDERING"
    const val EYEBROW_UNAVAILABLE_TEXT: String = "EDITORIAL PROOF · UNAVAILABLE"
    const val TITLE_LOADING_TEXT: String = "正在排版成片…"
    const val TITLE_UNAVAILABLE_TEXT: String = "预览生成失败"

    const val EYEBROW_FONT_SIZE_SP: Float = 9f
    const val EYEBROW_LETTER_SPACING_SP: Float = 1.8f
    const val EYEBROW_FONT_FEATURE_SETTINGS: String = "tnum"
    const val EYEBROW_MAX_LINES: Int = 1

    const val DIVIDER_WIDTH_DP: Float = 28f
    const val DIVIDER_HEIGHT_DP: Float = 0.5f
    const val DIVIDER_VERTICAL_GAP_DP: Float = 8f

    const val TITLE_FONT_SIZE_SP: Float = 14.5f
    const val TITLE_LETTER_SPACING_SP: Float = 0.6f
    const val TITLE_MAX_LINES: Int = 1
    const val INCLUDE_FONT_PADDING: Boolean = false

    const val WARM_COTTON_SURFACE_ARGB: Int = 0xFFF5EFE4.toInt()
    const val WARM_COTTON_TITLE_ARGB: Int = 0xFF3C3026.toInt()
    const val WARM_COTTON_EYEBROW_ARGB: Int = 0xFF6B5A49.toInt()
    const val WARM_COTTON_DIVIDER_ALPHA: Float = 0.16f

    const val DARKROOM_VINYL_SURFACE_ARGB: Int = 0xFF1C1815.toInt()
    const val DARKROOM_VINYL_TITLE_ARGB: Int = 0xFFEFE5D6.toInt()
    const val DARKROOM_VINYL_EYEBROW_ARGB: Int = 0xFFCBBBA4.toInt()
    const val DARKROOM_VINYL_DIVIDER_ALPHA: Float = 0.18f

    const val MIN_WCAG_AA_CONTRAST_RATIO: Double = 4.5

    fun resolve(
        style: ShareCardStyle,
        isLoading: Boolean,
    ): SharePreviewProofPlaceholderStyle {
        val isDarkroom = style == ShareCardStyle.DARKROOM_VINYL
        return SharePreviewProofPlaceholderStyle(
            eyebrowText = if (isLoading) EYEBROW_LOADING_TEXT else EYEBROW_UNAVAILABLE_TEXT,
            titleText = if (isLoading) TITLE_LOADING_TEXT else TITLE_UNAVAILABLE_TEXT,
            surfaceColorArgb = if (isDarkroom) DARKROOM_VINYL_SURFACE_ARGB else WARM_COTTON_SURFACE_ARGB,
            eyebrowColorArgb = if (isDarkroom) DARKROOM_VINYL_EYEBROW_ARGB else WARM_COTTON_EYEBROW_ARGB,
            titleColorArgb = if (isDarkroom) DARKROOM_VINYL_TITLE_ARGB else WARM_COTTON_TITLE_ARGB,
            dividerColor = if (isDarkroom) {
                Color(0xFFDFD0BC).copy(alpha = DARKROOM_VINYL_DIVIDER_ALPHA)
            } else {
                Color(0xFF3C3026).copy(alpha = WARM_COTTON_DIVIDER_ALPHA)
            },
            eyebrowFontSizeSp = EYEBROW_FONT_SIZE_SP,
            eyebrowLetterSpacingSp = EYEBROW_LETTER_SPACING_SP,
            eyebrowFontFeatureSettings = EYEBROW_FONT_FEATURE_SETTINGS,
            titleFontSizeSp = TITLE_FONT_SIZE_SP,
            titleLetterSpacingSp = TITLE_LETTER_SPACING_SP,
            includeFontPadding = INCLUDE_FONT_PADDING,
        )
    }
}

/**
 * 3:4 晒图预览浮层空态/排版中三段式居中编辑部校样占位。
 */
@Composable
internal fun SharePreviewProofPlaceholder(
    selectedStyle: ShareCardStyle,
    isLoading: Boolean,
    modifier: Modifier = Modifier,
    onEyebrowTextLayout: ((TextLayoutResult) -> Unit)? = null,
    onTitleTextLayout: ((TextLayoutResult) -> Unit)? = null,
) {
    val placeholderStyle = remember(selectedStyle, isLoading) {
        SharePreviewProofPlaceholderSpec.resolve(style = selectedStyle, isLoading = isLoading)
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
    ) {
        Text(
            text = placeholderStyle.eyebrowText,
            color = placeholderStyle.eyebrowColor,
            fontFamily = LifeFonts.TechMono,
            fontSize = placeholderStyle.eyebrowFontSizeSp.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = placeholderStyle.eyebrowLetterSpacingSp.sp,
            textAlign = TextAlign.Center,
            maxLines = SharePreviewProofPlaceholderSpec.EYEBROW_MAX_LINES,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(
                fontFeatureSettings = placeholderStyle.eyebrowFontFeatureSettings,
                platformStyle = PlatformTextStyle(includeFontPadding = false),
            ),
            onTextLayout = { result -> onEyebrowTextLayout?.invoke(result) },
        )
        Spacer(modifier = Modifier.height(SharePreviewProofPlaceholderSpec.DIVIDER_VERTICAL_GAP_DP.dp))
        Box(
            modifier = Modifier
                .width(SharePreviewProofPlaceholderSpec.DIVIDER_WIDTH_DP.dp)
                .height(SharePreviewProofPlaceholderSpec.DIVIDER_HEIGHT_DP.dp)
                .background(placeholderStyle.dividerColor),
        )
        Spacer(modifier = Modifier.height(SharePreviewProofPlaceholderSpec.DIVIDER_VERTICAL_GAP_DP.dp))
        Text(
            text = placeholderStyle.titleText,
            color = placeholderStyle.titleColor,
            fontFamily = LifeFonts.DisplaySerif,
            fontSize = placeholderStyle.titleFontSizeSp.sp,
            fontWeight = FontWeight.Normal,
            letterSpacing = placeholderStyle.titleLetterSpacingSp.sp,
            textAlign = TextAlign.Center,
            maxLines = SharePreviewProofPlaceholderSpec.TITLE_MAX_LINES,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(
                platformStyle = PlatformTextStyle(includeFontPadding = false),
            ),
            onTextLayout = { result -> onTitleTextLayout?.invoke(result) },
        )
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
 * 详情页瞬态轻提示浮标（阳极黑曜石微倒角质感 + 日韩编辑部排版）纯 Kotlin 规格契约。
 */
internal object DetailToastPlaqueSpec {
    const val CORNER_RADIUS_DP: Float = 999f
    const val OUTER_HORIZONTAL_MARGIN_DP: Float = 24f
    const val INNER_HORIZONTAL_PADDING_DP: Float = 16f
    const val INNER_VERTICAL_PADDING_DP: Float = 9f
    const val BEVEL_STROKE_WIDTH_DP: Float = 0.6f
    const val SHADOW_ELEVATION_DP: Float = 6f
    const val FONT_SIZE_SP: Float = 12.5f
    const val LINE_HEIGHT_SP: Float = 17f
    const val LETTER_SPACING_SP: Float = 0.4f
    const val MAX_LINES: Int = 2
    const val FONT_FEATURE_SETTINGS: String = "tnum"

    val BACKGROUND_COLOR: Color = Color(0xFF211C18).copy(alpha = 0.92f)
    val BEVEL_TOP_COLOR: Color = Color(0xFFFFF6E8).copy(alpha = 0.24f)
    val BEVEL_BOTTOM_COLOR: Color = Color(0xFF000000).copy(alpha = 0.42f)
    val SHADOW_AMBIENT_COLOR: Color = Color(0xFF3A281A).copy(alpha = 0.24f)
    val SHADOW_SPOT_COLOR: Color = Color(0xFF26180D).copy(alpha = 0.30f)
    val TEXT_COLOR: Color = Color(0xFFF5EFE6)
}

/**
 * 详情页瞬态轻提示阳极黑曜石微倒角浮标：
 * - 外层留足 24.dp 水平安全边距，防止 360dp 窄屏下长文案贴边；
 * - 温润深黑曜石底色 + 0.6.dp 垂直方向性微倒角描边（顶暖象牙微光 → 底深炭暗边）+ 克制暖棕柔影；
 * - 补齐 includeFontPadding=false、0.4.sp 字距、Medium 字重、居中对齐与 tnum 等宽数字特性。
 */
@Composable
internal fun DetailToastPlaque(
    message: String,
    modifier: Modifier = Modifier,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
) {
    val plaqueShape = remember { RoundedCornerShape(DetailToastPlaqueSpec.CORNER_RADIUS_DP.dp) }
    val bevelBrush = remember {
        Brush.verticalGradient(
            colors = listOf(
                DetailToastPlaqueSpec.BEVEL_TOP_COLOR,
                DetailToastPlaqueSpec.BEVEL_BOTTOM_COLOR,
            ),
        )
    }
    val textStyle = remember {
        TextStyle(
            platformStyle = PlatformTextStyle(includeFontPadding = false),
            fontFeatureSettings = DetailToastPlaqueSpec.FONT_FEATURE_SETTINGS,
        )
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .padding(horizontal = DetailToastPlaqueSpec.OUTER_HORIZONTAL_MARGIN_DP.dp)
            .shadow(
                elevation = DetailToastPlaqueSpec.SHADOW_ELEVATION_DP.dp,
                shape = plaqueShape,
                ambientColor = DetailToastPlaqueSpec.SHADOW_AMBIENT_COLOR,
                spotColor = DetailToastPlaqueSpec.SHADOW_SPOT_COLOR,
            )
            .clip(plaqueShape)
            .background(DetailToastPlaqueSpec.BACKGROUND_COLOR)
            .border(
                width = DetailToastPlaqueSpec.BEVEL_STROKE_WIDTH_DP.dp,
                brush = bevelBrush,
                shape = plaqueShape,
            )
            .padding(
                horizontal = DetailToastPlaqueSpec.INNER_HORIZONTAL_PADDING_DP.dp,
                vertical = DetailToastPlaqueSpec.INNER_VERTICAL_PADDING_DP.dp,
            ),
    ) {
        Text(
            text = message,
            color = DetailToastPlaqueSpec.TEXT_COLOR,
            fontSize = DetailToastPlaqueSpec.FONT_SIZE_SP.sp,
            lineHeight = DetailToastPlaqueSpec.LINE_HEIGHT_SP.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = DetailToastPlaqueSpec.LETTER_SPACING_SP.sp,
            textAlign = TextAlign.Center,
            maxLines = DetailToastPlaqueSpec.MAX_LINES,
            overflow = TextOverflow.Ellipsis,
            style = textStyle,
            onTextLayout = onTextLayout,
        )
    }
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
            (imeBottomDp * PostcardBackAllStatesLayoutSpec.IME_FINE_LIFT_RATIO).coerceAtMost(96.dp)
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
    debugFlipRotationDegOverride: Float? = null,
    debugEnableFlipPaperCoreEdge: Boolean = true,
    hasPreviousExhibit: Boolean? = null,
    hasNextExhibit: Boolean? = null,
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
    val activeRecordIndex = remember(safeRecords, activeRecord.id) {
        safeRecords.indexOfFirst { it.id == activeRecord.id }
    }
    val activeExhibitNumber = remember(activeRecordIndex, exhibitNumber) {
        if (activeRecordIndex >= 0) activeRecordIndex + 1 else exhibitNumber.coerceAtLeast(1)
    }

    var isFlippedToBack by rememberSaveable(activeRecord.id) { mutableStateOf(false) }
    var isBackEditing by rememberSaveable(activeRecord.id) { mutableStateOf(false) }
    var isFlipDragging by remember(activeRecord.id) { mutableStateOf(false) }
    var voiceDeleteGuardSnapshot by remember(activeRecord.id) {
        mutableStateOf(VoiceDeleteGuardContract.reset())
    }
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
    var storyDraft by rememberSaveable(activeRecord.id) { mutableStateOf(activeRecord.note) }
    var locationDraft by rememberSaveable(activeRecord.id) { mutableStateOf(activeRecord.location) }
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
    var voiceVideoExportPhase by remember(activeRecord.id) { mutableStateOf(VoiceVideoExportPhase.IDLE) }
    var voiceVideoExportProgress by remember(activeRecord.id) { mutableFloatStateOf(0f) }
    var exportedVoiceVideoFile by remember(activeRecord.id) { mutableStateOf<java.io.File?>(null) }
    var voiceVideoExportJob by remember(activeRecord.id) { mutableStateOf<Job?>(null) }
    DisposableEffect(activeRecord.id) {
        onDispose { voiceVideoExportJob?.cancel() }
    }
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
                    dampingRatio = 0.82f,
                    stiffness = 320f,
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

    // 3D Y 轴翻面可跟手状态（支持手指 1:1 拖动、首尾 ±18° 阻尼过冲与速度连续弹簧；配置变更重建后按 rememberSaveable 目标面首帧对齐）
    val flipRotationAnim = remember(activeRecord.id) {
        Animatable(
            debugFlipRotationDegOverride?.coerceIn(0f, 180f)
                ?: DetailDraftPersistenceContract.resolveInitialFlipAngleDeg(isFlippedToBack),
        )
    }
    LaunchedEffect(activeRecord.id, debugFlipRotationDegOverride) {
        if (debugFlipRotationDegOverride != null) {
            flipRotationAnim.snapTo(debugFlipRotationDegOverride.coerceIn(0f, 180f))
        }
    }
    val flipRotationProvider = remember(activeRecord.id) { { flipRotationAnim.value } }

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
        if (DetailDraftPersistenceContract.hasUnsavedDraftChanges(
                recordNote = activeRecord.note,
                recordLocation = activeRecord.location,
                storyDraft = storyDraft,
                locationDraft = locationDraft,
            )
        ) {
            onSaveRecord(activeRecord.copy(note = storyDraft, location = locationDraft))
        }
    }

    fun navigateToAdjacentExhibit(targetIndex: Int) {
        if (targetIndex !in safeRecords.indices || targetIndex == activeRecordIndex) return
        if (isReturningToRack || isJournalEditing || isSharePreviewOpen || cassettePhase == CassetteDeckPhase.RECORDING) return
        autoPutBackCancelled = true
        exitBackEditingAndSave()
        voiceDeleteGuardSnapshot = VoiceDeleteGuardContract.reset()
        audioController.stopAndReleaseAll(commitActiveRecording = false)
        cassettePhase = if (hasVoiceMemo) CassetteDeckPhase.IDLE_RECORDED else CassetteDeckPhase.IDLE_EMPTY
        resetElapsedTime()
        isFlippedToBack = false
        scope.launch {
            flipRotationAnim.snapTo(DetailDraftPersistenceContract.FRONT_FACE_ANGLE_DEG)
        }
        tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.TICK, volume = 0.62f)
        onNavigateExhibit(targetIndex)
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
                            animationSpec = tween(durationMillis = 110),
                        )
                    }
                    if (needsFlipBack) {
                        launch {
                            flipRotationAnim.animateTo(
                                targetValue = 0f,
                                animationSpec = spring(
                                    dampingRatio = 0.90f,
                                    stiffness = 520f,
                                    visibilityThreshold = 0.25f,
                                ),
                            )
                        }
                    }
                    launch {
                        // 若当前在背面，先留出利落翻回正面的短暂先行窗，再沿三段物理轨迹起弧入槽
                        if (needsFlipBack) {
                            delay(95L)
                        }
                        var landingTickFired = false
                        pullOutProgress.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = 1.0f,
                                stiffness = 380f,
                                visibilityThreshold = 0.0008f,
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

    fun resetVoiceVideoExportState() {
        voiceVideoExportJob?.cancel()
        voiceVideoExportJob = null
        voiceVideoExportPhase = VoiceVideoExportPhase.IDLE
        voiceVideoExportProgress = 0f
        exportedVoiceVideoFile = null
    }

    fun stopSharePreviewAuditionIfPlaying() {
        if (cassettePhase == CassetteDeckPhase.PLAYING) {
            audioController.stopPlayback()
            cassettePhase = if (hasVoiceMemo) CassetteDeckPhase.IDLE_RECORDED else CassetteDeckPhase.IDLE_EMPTY
            resetElapsedTime()
        }
    }

    fun toggleSharePreviewVoiceAudition() {
        if (!canAuditionSharePreview(hasVoiceMemo, voiceVideoExportPhase)) return
        if (cassettePhase == CassetteDeckPhase.RECORDING) return
        if (cassettePhase == CassetteDeckPhase.PLAYING) {
            audioController.pausePlayback()
            cassettePhase = CassetteDeckPhase.PAUSED
            tactile.feedback(
                MechanicalSound.VELVET_LATCH,
                HapticCue.CLICK,
                volume = SharePreviewCassetteAuditionSpec.AUDITION_LATCH_SOUND_VOLUME,
            )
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
                tactile.feedback(
                    MechanicalSound.VELVET_LATCH,
                    HapticCue.CLICK,
                    volume = SharePreviewCassetteAuditionSpec.AUDITION_LATCH_SOUND_VOLUME,
                )
            }
        }
    }

    fun dismissShareCardPreview() {
        if (!isSharePreviewOpen || isDismissingSharePreview) return
        stopSharePreviewAuditionIfPlaying()
        isDismissingSharePreview = true
        shareCardSavedResetJob?.cancel()
        isShareCardSavedSuccess = false
        resetVoiceVideoExportState()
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
        resetVoiceVideoExportState()
        selectedShareCardStyle = targetStyle
        ShareCardStylePreference.savePreferredStyle(context, targetStyle)
        loadShareCardPreviewBitmapForStyle(targetStyle)
    }

    fun openShareCardPreview() {
        if (isSharePreviewOpen || isDismissingSharePreview) return
        isDismissingSharePreview = false
        shareCardSavedResetJob?.cancel()
        isShareCardSavedSuccess = false
        resetVoiceVideoExportState()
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
                    val captionCopied = runCatching {
                        copyShareCaptionSilentlyToClipboard(
                            context = context,
                            story = storyDraft,
                            location = locationDraft,
                        )
                    }.getOrDefault(false)
                    showToast(resolveSavedShareCardToastMessage(captionCopied))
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
                runCatching {
                    copyShareCaptionSilentlyToClipboard(
                        context = context,
                        story = storyDraft,
                        location = locationDraft,
                    )
                }
                val shareIntent = buildSharePostcardIntent(uri)
                context.startActivity(Intent.createChooser(shareIntent, "分享明信片"))
            } else {
                showToast("生成分享明信片失败")
            }
        }
    }

    fun exportOrShareVoiceVideoNow() {
        if (!hasVoiceMemo || voiceVideoExportPhase == VoiceVideoExportPhase.EXPORTING) return
        stopSharePreviewAuditionIfPlaying()
        val existingVideo = exportedVoiceVideoFile?.takeIf { it.isFile && it.length() > 0L }
        if (voiceVideoExportPhase == VoiceVideoExportPhase.SAVED && existingVideo != null) {
            tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.72f)
            runCatching {
                copyShareCaptionSilentlyToClipboard(
                    context = context,
                    story = storyDraft,
                    location = locationDraft,
                )
            }
            runCatching {
                val shareIntent = VoicePostcardVideoExporter.buildShareVideoIntent(context, existingVideo)
                context.startActivity(Intent.createChooser(shareIntent, "分享留声短片"))
            }.onFailure {
                showToast("无法调起系统分享")
            }
            return
        }

        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.TICK, volume = 0.72f)
        voiceVideoExportPhase = VoiceVideoExportPhase.EXPORTING
        voiceVideoExportProgress = 0f
        exportedVoiceVideoFile = null
        val activeStyle = selectedShareCardStyle
        voiceVideoExportJob?.cancel()
        voiceVideoExportJob = scope.launch {
            val outcome = VoicePostcardVideoExporter.exportVoicePostcardVideo(
                context = context,
                photoPath = activeRecord.photoPath,
                recordId = activeRecord.id,
                voiceMemoPath = activeRecord.voiceMemoPath,
                story = storyDraft.ifBlank { null },
                location = locationDraft.ifBlank { null },
                timestampMillis = activeRecord.timestampMillis,
                voiceDurationMs = totalDurationMs,
                exifSnapshot = exifSnapshot,
                style = activeStyle,
                cardIndex = activeExhibitNumber,
                onProgress = { progress ->
                    voiceVideoExportProgress = progress.coerceIn(0f, 1f)
                },
            )
            when (outcome) {
                is VoiceVideoExportOutcome.Success -> {
                    tactile.haptic(HapticCue.CONFIRM)
                    exportedVoiceVideoFile = outcome.cacheFile
                    voiceVideoExportProgress = 1f
                    voiceVideoExportPhase = VoiceVideoExportPhase.SAVED
                    val captionCopied = runCatching {
                        copyShareCaptionSilentlyToClipboard(
                            context = context,
                            story = storyDraft,
                            location = locationDraft,
                        )
                    }.getOrDefault(false)
                    showToast(
                        resolveSavedVoiceVideoToastMessage(
                            savedToGallery = outcome.savedToGallery,
                            captionCopied = captionCopied,
                        ),
                    )
                }
                is VoiceVideoExportOutcome.Failed -> {
                    voiceVideoExportPhase = VoiceVideoExportPhase.IDLE
                    voiceVideoExportProgress = 0f
                    showToast(outcome.userMessage)
                }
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

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                if (isSharePreviewOpen && cassettePhase == CassetteDeckPhase.PLAYING) {
                    stopSharePreviewAuditionIfPlaying()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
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
        } else if (voiceDeleteGuardSnapshot.state != VoiceDeleteGuardState.IDLE) {
            voiceDeleteGuardSnapshot = VoiceDeleteGuardContract.reset()
        }
        if (isShowingBackFace != lastCrossedBackFace) {
            lastCrossedBackFace = isShowingBackFace
            tactile.haptic(HapticCue.TICK)
        }
    }
    LaunchedEffect(voiceDeleteGuardSnapshot, activeRecord.id) {
        if (voiceDeleteGuardSnapshot.state != VoiceDeleteGuardState.ARMED_CONFIRM) return@LaunchedEffect
        val remainingMs = VoiceDeleteGuardContract.remainingConfirmWindowMs(
            current = voiceDeleteGuardSnapshot,
            activeRecordId = activeRecord.id,
            nowMs = SystemClock.elapsedRealtime(),
        )
        if (remainingMs > 0L) {
            delay(remainingMs)
        }
        voiceDeleteGuardSnapshot = VoiceDeleteGuardContract.reset()
    }
    LaunchedEffect(activeRecord.id, hasVoiceMemo, cassettePhase) {
        if ((!hasVoiceMemo || cassettePhase == CassetteDeckPhase.RECORDING) &&
            voiceDeleteGuardSnapshot.state != VoiceDeleteGuardState.IDLE
        ) {
            voiceDeleteGuardSnapshot = VoiceDeleteGuardContract.reset()
        }
    }
    val adjacentAvailability = DetailAdjacentNavigationContract.resolveAvailability(
        currentIndex = activeRecordIndex,
        totalCount = safeRecords.size,
        hasPreviousOverride = hasPreviousExhibit,
        hasNextOverride = hasNextExhibit,
    )
    val showAdjacentControls = DetailAdjacentNavigationContract.canShowAdjacentControls(
        isShowingBackFace = isShowingBackFace,
        isFlipDragging = isFlipDragging,
        isBackEditing = isBackEditing,
        isJournalEditing = isJournalEditing,
        isSharePreviewOpen = isSharePreviewOpen,
        isReturningToRack = isReturningToRack,
        isRecording = cassettePhase == CassetteDeckPhase.RECORDING,
        availability = adjacentAvailability,
    )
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

        // 1. 背景层：与首页完全一致的暖光灰泥墙 + 同一角度/滚距的 3D 明信片架（被抽出槽位真实空出）+ 量化缓存池 10dp 景深虚化（动画期零 RenderEffect 重建，API < 31 优雅降级为暖暗幕）
        val supportsBackdropRenderEffectBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        val cachedBackdropBlurEffects = remember(density.density, supportsBackdropRenderEffectBlur) {
            Array<androidx.compose.ui.graphics.RenderEffect?>(DetailBlurAndFlipEdgeSpec.BLUR_BUCKET_COUNT) { bucketIndex ->
                val blurPx = with(density) { DetailBlurAndFlipEdgeSpec.blurRadiusDpForBucket(bucketIndex).dp.toPx() }
                if (supportsBackdropRenderEffectBlur && blurPx > DetailBlurAndFlipEdgeSpec.MIN_BLUR_PX) {
                    AndroidRenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
                        .asComposeRenderEffect()
                } else {
                    null
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = pullOutProgress.value.coerceIn(0f, 1f)
                    val blurBucket = DetailBlurAndFlipEdgeSpec.resolveBlurBucketIndex(p)
                    renderEffect = cachedBackdropBlurEffects[blurBucket]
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
            // 暖褐景深压暗层（API >= 31 为轻压暗 0.08f，API < 31 优雅降级为暖暗幕 0.34f；纯 Box + graphicsLayer 延迟透明度，零 Canvas 零重组）
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = DetailBlurAndFlipEdgeSpec.computeBackdropScrimAlpha(
                            progress = pullOutProgress.value,
                            supportsRenderEffectBlur = supportsBackdropRenderEffectBlur,
                        )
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
                        // 一键分享明信片实体圆键（车削拉丝金属键帽 + 精密圆凹槽，按下 graphicsLayer 下沉 +1.8.dp + 0.985f）
                        PbrHardwareRoundButton(
                            onClick = {
                                autoPutBackCancelled = true
                                openShareCardPreview()
                            },
                            contentDescription = "分享明信片",
                            size = 38.dp,
                            enabled = !isSharePreviewOpen,
                            tactile = tactile,
                            pressLabel = "detailSharePressScale",
                        ) {
                            Icon(
                                imageVector = MuseumVectorIcons.Share,
                                contentDescription = null,
                                tint = Color(0xFF241C16),
                                modifier = Modifier.size(15.dp),
                            )
                        }

                        Box {
                            PbrHardwareRoundButton(
                                onClick = {
                                    autoPutBackCancelled = true
                                    tactile.haptic(HapticCue.CLICK)
                                    isMoreMenuOpen = true
                                },
                                contentDescription = "更多明信片操作",
                                size = 38.dp,
                                enabled = !isSharePreviewOpen,
                                tactile = tactile,
                                pressLabel = "detailMorePressScale",
                            ) {
                                Icon(
                                    imageVector = MuseumVectorIcons.MoreCircle,
                                    contentDescription = null,
                                    tint = Color(0xFF241C16),
                                    modifier = Modifier.size(17.dp),
                                )
                            }

                            // 暖棉纸质感下拉菜单（#F6EFE4 纸底 + #D9CCBC 0.75dp 描边 + #2B221A 墨色 + 杂志化基线对齐与暖褐分区线）
                            val menuItemTextStyle = remember {
                                TextStyle(
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                )
                            }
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
                                            fontWeight = FontWeight.Medium,
                                            letterSpacing = 0.4.sp,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                            style = menuItemTextStyle,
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
                                    text = {
                                        Text(
                                            text = "分享明信片",
                                            color = Color(0xFF2B221A),
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            letterSpacing = 0.4.sp,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                            style = menuItemTextStyle,
                                        )
                                    },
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
                                    text = {
                                        Text(
                                            text = "保存到相册",
                                            color = Color(0xFF2B221A),
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            letterSpacing = 0.4.sp,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                            style = menuItemTextStyle,
                                        )
                                    },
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
                                    text = {
                                        Text(
                                            text = "手账涂鸦",
                                            color = Color(0xFF2B221A),
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            letterSpacing = 0.4.sp,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                            style = menuItemTextStyle,
                                        )
                                    },
                                    onClick = {
                                        isMoreMenuOpen = false
                                        animateFlipTo(false)
                                        isJournalEditing = true
                                    },
                                )
                                // 常规操作与底部高危删除项之间的极细暖褐分隔线（0.5.dp，#D9CCBC @ 0.60f，左右缩进 14.dp）
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 2.dp)
                                        .height(0.5.dp)
                                        .background(Color(0xFFD9CCBC).copy(alpha = 0.60f)),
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
                                    text = {
                                        Text(
                                            text = "删除明信片",
                                            color = Color(0xFFA63D2E),
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            letterSpacing = 0.4.sp,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                            style = menuItemTextStyle,
                                        )
                                    },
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
        val slotCardHeightPx = originRect?.height?.takeIf { it > 10f }
            ?: ((targetCardWidthPx / PostcardRackContract.POSTCARD_ASPECT_RATIO) * startScale)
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

            // 外层未施加 rotationY 的全屏正交世界坐标包装容器（避免 alpha < 1f 触发 offscreen saveLayer 时被居中卡片盒裁切；
            // 仅背面编辑态挂载 imePadding() 避让软键盘，完全不改动外层 measuredStageCenterInRoot 与放回架上动画）
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .consumeWindowInsets(PaddingValues(bottom = stageBottomPadDp))
                    .then(
                        if (isShowingBackFace && isBackEditing) {
                            Modifier.imePadding()
                        } else {
                            Modifier
                        },
                    )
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
                                                isFlipDragging = true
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
                                                isFlipDragging = false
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
                                                isFlipDragging = false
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
                            val posP = PostcardRackContract.computePutBackPositionProgress(p)
                            val flipRotationY = flipRotationAnim.value
                            val flipRenderState = PostcardFlipAndCassetteContract.computeFlipRenderState(
                                rotationYDeg = flipRotationY,
                                reduceMotion = motionPolicy.useInstantDeckSnap,
                            )
                            val kinematics = PostcardRackContract.computePutBackKinematics(
                                progress = p,
                                startOffsetXPx = startOffsetX,
                                startOffsetYPx = startOffsetY,
                                startScale = startScale,
                                slotCardHeightPx = slotCardHeightPx,
                                density = this.density,
                            )
                            val animatedScale = kinematics.scale
                            val animatedTx = kinematics.translationXPx
                            val animatedTy = kinematics.translationYPx
                            val flipEdgeShadeAlpha = sin((abs(flipRotationY).coerceIn(0f, 180f) * PI / 180.0)).toFloat() * 0.28f
                            val shadowRotY = if (flipRotationY > 90f) flipRotationY - 180f else flipRotationY
                            val sharePreviewCardAlpha = if (isSharePreviewOpen) {
                                1f - (1f - 0.12f) * sharePreviewProgress.value.coerceIn(0f, 1f)
                            } else {
                                1f
                            }
                            val shadowAlpha = if (isSlotHandedOff) 0f else (posP * (1f - flipEdgeShadeAlpha * 0.5f)).coerceIn(0f, 1f)
                            val handoffAlpha = PutBackHandoffMath.computeFloatingCardHandoffAlpha(
                                progress = p,
                                isReturningToRack = isReturningToRack,
                            )
                            val swipeDownTransform = computeDetailSwipeDownTransform(
                                rawDragY = detailSwipeDownOffsetY.value,
                                thresholdPx = swipeDownPutBackThresholdPx,
                            )
                            val swipeDownTy = swipeDownTransform.translationYPx * posP
                            val swipeDownScale = 1f - (1f - swipeDownTransform.scale) * posP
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

                // 双层偏移挤出 350gsm+ 立体纸芯架构（同步衔接放回后仰倾角与 350gsm 顶缘暖白厚棱，零重组连续显露）
                val detailSlabDepthPx = with(density) { 6.0.dp.toPx() }
                val detailRestSlabOffsetXPx = with(density) { 1.4.dp.toPx() }
                val detailRestSlabOffsetYPx = with(density) { 2.2.dp.toPx() }
                val detailSlotTopBevelPx = with(density) { (PostcardRackContract.SLOT_CARD_TOP_BEVEL_DEPTH_DP / startScale.coerceIn(0.30f, 0.90f)).dp.toPx() }
                listOf(1.0f, 0.5f).forEach { layerFactor ->
                    Box(
                        modifier = Modifier
                            .width(targetCardWidthDp)
                            .aspectRatio(PostcardRackContract.POSTCARD_ASPECT_RATIO)
                            .graphicsLayer {
                                val p = pullOutProgress.value.coerceIn(0f, 1f)
                                val posP = PostcardRackContract.computePutBackPositionProgress(p)
                                val flipRotationY = flipRotationAnim.value
                                val flipRenderState = PostcardFlipAndCassetteContract.computeFlipRenderState(
                                    rotationYDeg = flipRotationY,
                                    reduceMotion = motionPolicy.useInstantDeckSnap,
                                )
                                val kinematics = PostcardRackContract.computePutBackKinematics(
                                    progress = p,
                                    startOffsetXPx = startOffsetX,
                                    startOffsetYPx = startOffsetY,
                                    startScale = startScale,
                                    slotCardHeightPx = slotCardHeightPx,
                                    density = this.density,
                                )
                                val animatedScale = kinematics.scale
                                val animatedTx = kinematics.translationXPx
                                val animatedTy = kinematics.translationYPx
                                val sharePreviewCardAlpha = if (isSharePreviewOpen) {
                                    1f - (1f - 0.12f) * sharePreviewProgress.value.coerceIn(0f, 1f)
                                } else {
                                    1f
                                }
                                val swipeDownTransform = computeDetailSwipeDownTransform(
                                    rawDragY = detailSwipeDownOffsetY.value,
                                    thresholdPx = swipeDownPutBackThresholdPx,
                                )
                                val swipeDownTy = swipeDownTransform.translationYPx * posP
                                val swipeDownScale = 1f - (1f - swipeDownTransform.scale) * posP
                                val edgeShiftPx = PostcardRackContract.computePostcardSlabEdgeShiftPx(
                                    rotationYDeg = flipRotationY,
                                    slabDepthPx = detailSlabDepthPx,
                                )
                                val restFactor = abs(cos(Math.toRadians(flipRotationY.toDouble())).toFloat())
                                val imeLiftPx = if (isShowingBackFace) backEditImeLiftDpState.value.toPx() else 0f
                                val slotTiltBlend = (1f - posP).coerceIn(0f, 1f)
                                val restShiftX = (edgeShiftPx + detailRestSlabOffsetXPx * restFactor) * layerFactor
                                val restShiftY = (detailRestSlabOffsetYPx * restFactor) * layerFactor -
                                    detailSlotTopBevelPx * slotTiltBlend * (1f - layerFactor) * 0.5f
                                translationX = animatedTx + restShiftX * (0.55f + 0.45f * posP)
                                translationY = animatedTy + swipeDownTy - imeLiftPx + restShiftY * (0.55f + 0.45f * posP)
                                val slabHandoffAlpha = if (
                                    isReturningToRack && p <= PutBackHandoffMath.PUT_BACK_HANDOFF_START_PROGRESS
                                ) {
                                    0f
                                } else {
                                    PutBackHandoffMath.computeFloatingCardHandoffAlpha(
                                        progress = p,
                                        isReturningToRack = isReturningToRack,
                                    )
                                }
                                val s = animatedScale * flipRenderState.liftScale * swipeDownScale * developSettleBreathScale.value
                                scaleX = s
                                scaleY = s
                                rotationY = flipRotationY
                                alpha = if (isSlotHandedOff) 0f else sharePreviewCardAlpha * slabHandoffAlpha
                                cameraDistance = 16f * density.density
                                clip = false
                            }
                            .graphicsLayer {
                                val p = pullOutProgress.value.coerceIn(0f, 1f)
                                transformOrigin = TransformOrigin(0.5f, 1.0f)
                                rotationX = PostcardRackContract.computePutBackTiltRotationX(p)
                                cameraDistance = PostcardRackContract.computeSlotCardTiltCameraDistance(
                                    cardHeightPx = size.height,
                                    density = this.density,
                                )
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
                            val posP = PostcardRackContract.computePutBackPositionProgress(p)
                            val flipRotationY = flipRotationAnim.value
                            val flipRenderState = PostcardFlipAndCassetteContract.computeFlipRenderState(
                                rotationYDeg = flipRotationY,
                                reduceMotion = motionPolicy.useInstantDeckSnap,
                            )
                            val kinematics = PostcardRackContract.computePutBackKinematics(
                                progress = p,
                                startOffsetXPx = startOffsetX,
                                startOffsetYPx = startOffsetY,
                                startScale = startScale,
                                slotCardHeightPx = slotCardHeightPx,
                                density = this.density,
                            )
                            val animatedScale = kinematics.scale
                            val animatedTx = kinematics.translationXPx
                            val animatedTy = kinematics.translationYPx
                            val sharePreviewCardAlpha = if (isSharePreviewOpen) {
                                1f - (1f - 0.12f) * sharePreviewProgress.value.coerceIn(0f, 1f)
                            } else {
                                1f
                            }
                            val swipeDownTransform = computeDetailSwipeDownTransform(
                                rawDragY = detailSwipeDownOffsetY.value,
                                thresholdPx = swipeDownPutBackThresholdPx,
                            )
                            val swipeDownTy = swipeDownTransform.translationYPx * posP
                            val swipeDownScale = 1f - (1f - swipeDownTransform.scale) * posP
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
                                transformOrigin = TransformOrigin(0.5f, 1.0f)
                                rotationX = PostcardRackContract.computePutBackTiltRotationX(p)
                                cameraDistance = PostcardRackContract.computeSlotCardTiltCameraDistance(
                                    cardHeightPx = size.height,
                                    density = this.density,
                                )
                                alpha = PutBackHandoffMath.computeFloatingCardHandoffAlpha(
                                    progress = p,
                                    isReturningToRack = isReturningToRack,
                                )
                            }
                            .postcardFlip350gsmPaperCoreEdge(
                                flipRotationProvider = flipRotationProvider,
                                isReducedMotion = motionPolicy.isReducedMotion,
                                enabled = debugEnableFlipPaperCoreEdge,
                            ),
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
                        isReturningToRack = isReturningToRack,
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
                        isReducedMotion = motionPolicy.isReducedMotion,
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
                                val tapResult = VoiceDeleteGuardContract.onDeleteKeyTapped(
                                    current = voiceDeleteGuardSnapshot,
                                    recordId = activeRecord.id,
                                    nowMs = SystemClock.elapsedRealtime(),
                                )
                                voiceDeleteGuardSnapshot = tapResult.nextSnapshot
                                if (!tapResult.shouldExecuteDelete) {
                                    showToast(VoiceDeleteGuardContract.ARMED_TOAST_MESSAGE)
                                } else {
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
                                    tactile.feedback(MechanicalSound.VELVET_LATCH, tapResult.hapticCue, volume = 0.75f)
                                    showToast("已删除录音")
                                }
                            },
                            onFlipToFront = {
                                exitBackEditingAndSave()
                                voiceDeleteGuardSnapshot = VoiceDeleteGuardContract.reset()
                                tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.CLICK, volume = 0.78f)
                                animateFlipTo(false)
                            },
                            tactile = tactile,
                            flipRotationProvider = flipRotationProvider,
                            voiceDeleteGuardState = voiceDeleteGuardSnapshot.state,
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

        // 3a. 正面只读态相邻明信片克制侧缘切换入口（仅前后存在相邻展品且非拖拽/非编辑/非手账/非晒图/非放回态显示；单张时零占位）
        if (showAdjacentControls) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(18f)
                    .padding(top = stageTopPadDp, bottom = stageBottomPadDp)
                    .graphicsLayer {
                        val p = pullOutProgress.value.coerceIn(0f, 1f)
                        alpha = ((p - 0.78f) / 0.22f).coerceIn(0f, 1f)
                    },
            ) {
                adjacentAvailability.previousIndex?.let { prevIdx ->
                    DetailAdjacentExhibitEdgeButton(
                        isNext = false,
                        contentDescription = DetailAdjacentNavigationContract.PREVIOUS_CONTENT_DESCRIPTION,
                        onClick = { navigateToAdjacentExhibit(prevIdx) },
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = DetailAdjacentNavigationContract.EDGE_BUTTON_HORIZONTAL_MARGIN_DP.dp),
                    )
                }
                adjacentAvailability.nextIndex?.let { nextIdx ->
                    DetailAdjacentExhibitEdgeButton(
                        isNext = true,
                        contentDescription = DetailAdjacentNavigationContract.NEXT_CONTENT_DESCRIPTION,
                        onClick = { navigateToAdjacentExhibit(nextIdx) },
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = DetailAdjacentNavigationContract.EDGE_BUTTON_HORIZONTAL_MARGIN_DP.dp),
                    )
                }
            }
        }

        // 3b. 入丝插槽前景镀铬挡丝遮挡层（zIndex = 16f，位于浮卡之上、100% 同源投影，真实压在落槽明信片下半部前方）
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .fillMaxSize()
                .zIndex(16f)
                .padding(top = statusBarTopDp + 112.dp),
        ) {
            PostcardRackSlotFrontWireOverlay(
                memories = safeRecords,
                targetRecordId = activeRecord.id,
                rackYawDegreesProvider = { PostcardRackSharedState.rackYawDegrees },
                scrollOffsetPxProvider = { PostcardRackSharedState.rackScrollOffsetPx },
                overlayAlphaProvider = {
                    if (isSlotHandedOff) {
                        0f
                    } else {
                        PostcardRackContract.computePutBackFrontWireOverlayAlpha(pullOutProgress.value)
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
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
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                    )
                }

                // 唯一居中「放回架上」4 层极致拟物黑曜石阳极氧化拉丝铝实体长键（pbr_btn_pill_obsidian_well + pbr_btn_pill_obsidian_cap）
                PbrHardwarePillButton(
                    onClick = { triggerPutBackToRack() },
                    contentDescription = "放回明信片架",
                    style = PbrHardwarePillStyle.OBSIDIAN,
                    height = 46.dp,
                    minWidth = 152.dp,
                    enabled = !isSharePreviewOpen,
                    tactile = tactile,
                    contentPadding = PaddingValues(horizontal = 32.dp),
                    pressLabel = "putBackCapsulePressScale",
                ) {
                    Text(
                        text = "放回架上",
                        color = Color(0xFFFBF7F0),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.6.sp,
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

        // 4.5. 3:4 双面明信片晒图成片预览浮层（零穿透画廊聚光暗幕 + 双风格一键切换 + graphicsLayer 缩放与透明度过渡）
        if (isSharePreviewOpen) {
            ShareCardPreviewOverlay(
                previewBitmap = sharePreviewBitmap,
                selectedStyle = selectedShareCardStyle,
                story = storyDraft,
                location = locationDraft,
                hasVoiceMemo = hasVoiceMemo,
                isAuditionPlaying = cassettePhase == CassetteDeckPhase.PLAYING,
                voiceVideoExportPhase = voiceVideoExportPhase,
                voiceVideoExportProgress = voiceVideoExportProgress,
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
                onExportOrShareVoiceVideo = { exportOrShareVoiceVideoNow() },
                onToggleVoiceAudition = { toggleSharePreviewVoiceAudition() },
                onStopVoiceAudition = { stopSharePreviewAuditionIfPlaying() },
                motionPolicy = motionPolicy,
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(35f),
            )
        }

        // 5. 轻提示阳极黑曜石微倒角浮标
        if (!toastMessage.isNullOrBlank()) {
            DetailToastPlaque(
                message = toastMessage.orEmpty(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = navBarBottomDp + 78.dp)
                    .zIndex(40f),
            )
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
    isReturningToRack: Boolean = false,
    borderPaddingDp: Dp = 10.dp,
    cardCornerDp: Dp = 2.dp,
    cardShadowElevationDp: Dp = 28.dp,
    onStrokeCommitted: (com.lifecamera.app.ui.journal.PaperStroke) -> Unit,
    onTapVoiceCapsule: () -> Unit = {},
    onTapToFlip: () -> Unit,
    tactile: TactileEngine? = null,
    isReducedMotion: Boolean = false,
    onCardComposed: (() -> Unit)? = null,
    onDrawCapsuleColors: ((bg: Color, border: Color) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    onCardComposed?.invoke()
    val context = LocalContext.current
    // 严格保持 Composition 期常量形状与内边距，彻底隔绝 pullOutProgress 逐帧触发整卡与 AsyncImage 重组
    val cardShape = remember(cardCornerDp) { RoundedCornerShape(cardCornerDp) }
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
            .postcardDynamicFrameLayer(
                pullOutProgressProvider = pullOutProgressProvider,
                startScale = startScale,
                cardCornerDp = cardCornerDp,
                cardShadowElevationDp = cardShadowElevationDp,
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
                .padding(borderPaddingDp)
                .clip(RoundedCornerShape(1.dp))
                .background(if (isDevelopingShaderActive) Color(0xFF010102) else Color(0xFFD9CBB4))
                .matteMountBevel()
                .postcardEquivalentBorderTrim(
                    pullOutProgressProvider = pullOutProgressProvider,
                    startScale = startScale,
                    baseBorderPaddingDp = borderPaddingDp,
                ),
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
            val anodizedBevelBrush = remember {
                Brush.verticalGradient(
                    listOf(
                        Color(0xFFFFFFFF).copy(alpha = 0.26f),
                        Color(0xFF000000).copy(alpha = 0.42f),
                    ),
                )
            }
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
                animationSpec = if (isReducedMotion) snap() else spring(dampingRatio = 0.68f, stiffness = 580f),
                label = "frontVoiceCapsulePressScale",
            )
            val capsuleBgState: State<Color> = animateColorAsState(
                targetValue = if (isVoicePlaying) {
                    Color(0xFFC26442).copy(alpha = 0.82f)
                } else {
                    Color(0xFF2B221B).copy(alpha = 0.56f)
                },
                animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 180),
                label = "frontVoiceCapsuleBg",
            )
            val capsuleBorderState: State<Color> = animateColorAsState(
                targetValue = if (isVoicePlaying) Color(0xFFF5EDE0).copy(alpha = 0.36f) else Color(0xFFF5EDE0).copy(alpha = 0.28f),
                animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 180),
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
                        val p = pullOutProgressProvider?.invoke() ?: 1f
                        scaleX = voiceCapsulePressScale
                        scaleY = voiceCapsulePressScale
                        alpha = PutBackHandoffMath.computeFrontVoiceCapsulePutBackAlpha(p, isReturningToRack) *
                            PostcardRackContract.computePutBackVoiceCapsuleAlpha(p, isReturningToRack)
                    }
                    .shadow(
                        elevation = 3.dp,
                        shape = capsuleShape,
                        ambientColor = Color(0xFF3A281A).copy(alpha = 0.18f),
                        spotColor = Color(0xFF2B1D12).copy(alpha = 0.24f),
                    )
                    .shadow(elevation = 1.dp, shape = capsuleShape, ambientColor = Color(0xFF1A120C).copy(alpha = 0.34f), spotColor = Color(0xFF0E0906).copy(alpha = 0.48f))
                    .clip(capsuleShape)
                    .drawBehind { drawRect(color = capsuleBgState.value) }
                    .frontVoiceCapsuleBorder(capsuleBgState, capsuleBorderState, onDrawCapsuleColors)
                    .border(width = 0.6.dp, brush = anodizedBevelBrush, shape = capsuleShape)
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
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFeatureSettings = "tnum",
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                )
            }

            // 放回末段（p: 0.24 -> 0.08）在浮卡右上角平滑淡入与底层槽位 100% 同位置同尺寸的圆形留声微标（graphicsLayer 零重组，根治 p=0.05->0.00 闪现）
            val invSlotScale = 1f / startScale.coerceIn(
                PutBackHandoffMath.START_SCALE_MIN,
                PutBackHandoffMath.START_SCALE_MAX,
            )
            val slotBadgeInsetDp = (9f * invSlotScale).dp
            val slotBadgeSizeDp = (11.5f * invSlotScale).dp
            val slotBadgeIconSizeDp = (7f * invSlotScale).dp
            val slotBadgeBorderWidthDp = (RackVoiceBadgeAnodizedBevelSpec.BEVEL_WIDTH_DP * invSlotScale).dp
            val slotBadgeBevelBrush = remember {
                Brush.verticalGradient(
                    listOf(
                        Color(RackVoiceBadgeAnodizedBevelSpec.BEVEL_TOP_HIGHLIGHT_ARGB)
                            .copy(alpha = RackVoiceBadgeAnodizedBevelSpec.BEVEL_TOP_HIGHLIGHT_ALPHA),
                        Color(RackVoiceBadgeAnodizedBevelSpec.BEVEL_BOTTOM_SHADOW_ARGB)
                            .copy(alpha = RackVoiceBadgeAnodizedBevelSpec.BEVEL_BOTTOM_SHADOW_ALPHA),
                    ),
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = slotBadgeInsetDp, end = slotBadgeInsetDp)
                    .size(slotBadgeSizeDp)
                    .graphicsLayer {
                        val p = pullOutProgressProvider?.invoke() ?: 1f
                        alpha = PostcardRackContract.computePutBackSlotVoiceBadgeAlpha(
                            progress = p,
                            isReturningToRack = isReturningToRack,
                        )
                    }
                    .clip(CircleShape)
                    .background(Color(0xFF2B221B).copy(alpha = 0.86f))
                    .border(
                        width = slotBadgeBorderWidthDp,
                        brush = slotBadgeBevelBrush,
                        shape = CircleShape,
                    ),
            ) {
                Icon(
                    imageVector = MuseumVectorIcons.MiniVinyl,
                    contentDescription = null,
                    tint = Color(0xFFF5EDE0),
                    modifier = Modifier.size(slotBadgeIconSizeDp),
                )
            }
        }
    }
}

/**
 * 3D 翻面 350gsm 暖褐牛皮纸芯实体侧棱绘制（`drawWithCache` + `onDrawWithContent` 延迟读取 `flipRotationProvider()`，
 * 零组合期重组、零每帧对象分配、零新增 Compose 画布）：
 * - 在 `rotationY ∈ (12°, 168°)` 区间于外露卡缘绘制三层 350gsm 牛皮纸芯厚棱、暖白外唇微高光与内折缝微暗线；
 * - 静止态（`0° / 180°`）与减弱动效态严格跳过零绘制。
 */
private fun Modifier.postcardFlip350gsmPaperCoreEdge(
    flipRotationProvider: () -> Float,
    isReducedMotion: Boolean,
    enabled: Boolean = true,
): Modifier = this.drawWithCache {
    val outerPlyColor = Color(0xFFD6BE9B)
    val midKraftCoreColor = Color(0xFF9C7A52)
    val deepKraftCenterColor = Color(0xFF7B5C3B)
    val outerLipHighlightColor = Color(0xFFFFF7E8)
    val innerCreaseShadowColor = Color(0xFF3A2716)

    val cornerPx = 2.dp.toPx()
    val lipWidthPx = 1.0.dp.toPx()
    val creaseWidthPx = 0.9.dp.toPx()
    val verticalInsetPx = 0.8.dp.toPx()

    onDrawWithContent {
        drawContent()
        if (!enabled) return@onDrawWithContent

        val optics = DetailBlurAndFlipEdgeSpec.computeFlipPaperCoreEdge(
            rotationYDeg = flipRotationProvider(),
            isReducedMotion = isReducedMotion,
        )
        if (!optics.isVisible) return@onDrawWithContent

        val edgeWidthPx = optics.thicknessDp.dp.toPx().coerceIn(1f, size.width * 0.08f)
        val edgeHeightPx = (size.height - verticalInsetPx * 2f).coerceAtLeast(1f)
        val edgeLeft = if (optics.isOnTrailingEdge) size.width - edgeWidthPx else 0f

        // 1. 外层 350gsm 暖米棉纸表皮底棱
        drawRoundRect(
            color = outerPlyColor.copy(alpha = optics.coreAlpha),
            topLeft = Offset(edgeLeft, verticalInsetPx),
            size = Size(edgeWidthPx, edgeHeightPx),
            cornerRadius = CornerRadius(cornerPx, cornerPx),
        )

        // 2. 中层暖褐牛皮纸芯夹层（占侧棱 62% 宽度，立显三层硬卡纸纵切质感）
        val midWidthPx = (edgeWidthPx * 0.62f).coerceAtLeast(1f)
        val midLeft = edgeLeft + (edgeWidthPx - midWidthPx) * 0.5f
        drawRect(
            color = midKraftCoreColor.copy(alpha = optics.coreAlpha),
            topLeft = Offset(midLeft, verticalInsetPx + cornerPx * 0.5f),
            size = Size(midWidthPx, (edgeHeightPx - cornerPx).coerceAtLeast(1f)),
        )

        // 3. 芯层深褐纤维中脊微暗带（增强立体厚度层次）
        val spineWidthPx = (edgeWidthPx * 0.24f).coerceAtLeast(0.75f)
        val spineLeft = edgeLeft + (edgeWidthPx - spineWidthPx) * 0.5f
        drawRect(
            color = deepKraftCenterColor.copy(alpha = (optics.coreAlpha * 0.85f).coerceIn(0f, 1f)),
            topLeft = Offset(spineLeft, verticalInsetPx + cornerPx * 0.5f),
            size = Size(spineWidthPx, (edgeHeightPx - cornerPx).coerceAtLeast(1f)),
        )

        // 4. 外切面暖白微高光唇线
        val lipLeft = if (optics.isOnTrailingEdge) {
            (size.width - lipWidthPx).coerceAtLeast(edgeLeft)
        } else {
            0f
        }
        drawRect(
            color = outerLipHighlightColor.copy(alpha = optics.highlightAlpha),
            topLeft = Offset(lipLeft, verticalInsetPx + cornerPx * 0.5f),
            size = Size(lipWidthPx.coerceAtMost(edgeWidthPx), (edgeHeightPx - cornerPx).coerceAtLeast(1f)),
        )

        // 5. 印刷卡面与纸芯交界内折缝微阴影
        val creaseLeft = if (optics.isOnTrailingEdge) {
            (edgeLeft - creaseWidthPx).coerceAtLeast(0f)
        } else {
            (edgeWidthPx).coerceAtMost((size.width - creaseWidthPx).coerceAtLeast(0f))
        }
        drawRect(
            color = innerCreaseShadowColor.copy(alpha = optics.shadowAlpha),
            topLeft = Offset(creaseLeft, verticalInsetPx + cornerPx * 0.5f),
            size = Size(creaseWidthPx, (edgeHeightPx - cornerPx).coerceAtLeast(1f)),
        )
    }
}

/**
 * 在 GPU `graphicsLayer` 渲染阶段延迟读取 `pullOutProgressProvider` 以动态驱动阴影高度与等效圆角，
 * 避免放回/抽出动画期间触发 `PostcardRackFrontCard` 逐帧重组。
 */
private fun Modifier.postcardDynamicFrameLayer(
    pullOutProgressProvider: (() -> Float)?,
    startScale: Float,
    cardCornerDp: Dp,
    cardShadowElevationDp: Dp,
): Modifier = this.graphicsLayer {
    val p = pullOutProgressProvider?.invoke()?.coerceIn(0f, 1f)
    val elevDp = if (p != null) {
        PutBackHandoffMath.computeDynamicShadowElevationDp(p)
    } else {
        cardShadowElevationDp.value
    }
    val equivCornerDp = if (p != null) {
        PutBackHandoffMath.computeEquivalentCornerRadiusDp(
            progress = p,
            startScale = startScale,
        )
    } else {
        cardCornerDp.value
    }
    shadowElevation = elevDp.dp.toPx()
    shape = RoundedCornerShape(equivCornerDp.dp)
    clip = true
    ambientShadowColor = Color(0xFF3B2816).copy(alpha = 0.42f)
    spotShadowColor = Color(0xFF24170B).copy(alpha = 0.56f)
}

/**
 * 仅在 `drawWithContent` 阶段按放回进度补齐等效棉纸纸边微差，严格保持 `PostcardRackFrontCard` 零重组。
 */
private fun Modifier.postcardEquivalentBorderTrim(
    pullOutProgressProvider: (() -> Float)?,
    startScale: Float,
    baseBorderPaddingDp: Dp,
): Modifier = this.drawWithContent {
    drawContent()
    val p = pullOutProgressProvider?.invoke()?.coerceIn(0f, 1f) ?: return@drawWithContent
    val equivBorderDp = PutBackHandoffMath.computeEquivalentBorderPaddingDp(
        progress = p,
        startScale = startScale,
    )
    val extraBorderPx = ((equivBorderDp - baseBorderPaddingDp.value).coerceAtLeast(0f)).dp.toPx()
    if (extraBorderPx > 0.25f) {
        val paperColor = PostcardRack3DMetrics.POSTCARD_PAPER_BORDER
        drawRect(color = paperColor, topLeft = Offset.Zero, size = Size(size.width, extraBorderPx))
        drawRect(color = paperColor, topLeft = Offset(0f, size.height - extraBorderPx), size = Size(size.width, extraBorderPx))
        drawRect(color = paperColor, topLeft = Offset(0f, extraBorderPx), size = Size(extraBorderPx, (size.height - extraBorderPx * 2f).coerceAtLeast(0f)))
        drawRect(color = paperColor, topLeft = Offset(size.width - extraBorderPx, extraBorderPx), size = Size(extraBorderPx, (size.height - extraBorderPx * 2f).coerceAtLeast(0f)))
    }
}

/**
 * 正面留声微胶囊 `0.6.dp` 描边延迟绘制（在 `drawWithContent` 末段延迟读取 `capsuleBorderState.value`，
 * 半像素内缩防裁切，实现 180ms 播/停切换期间整个 `PostcardRackFrontCard` 严格零重组）。
 */
private fun Modifier.frontVoiceCapsuleBorder(
    capsuleBgState: State<Color>,
    capsuleBorderState: State<Color>,
    onDrawCapsuleColors: ((bg: Color, border: Color) -> Unit)? = null,
): Modifier = this.drawWithContent {
    drawContent()
    val strokeWidthPx = 0.6.dp.toPx()
    val halfStrokePx = strokeWidthPx * 0.5f
    val insetWidth = (size.width - strokeWidthPx).coerceAtLeast(0f)
    val insetHeight = (size.height - strokeWidthPx).coerceAtLeast(0f)
    val borderColor = capsuleBorderState.value
    onDrawCapsuleColors?.invoke(capsuleBgState.value, borderColor)
    if (insetWidth > 0f && insetHeight > 0f) {
        drawRoundRect(
            color = borderColor,
            topLeft = Offset(halfStrokePx, halfStrokePx),
            size = Size(insetWidth, insetHeight),
            cornerRadius = CornerRadius(size.height * 0.5f),
            style = Stroke(width = strokeWidthPx),
        )
    }
}

/**
 * 350gsm 厚棉纸相纸窗框压裱内槽微影（Matte Mount Bevel，零重组 `drawWithCache` + `onDrawWithContent`）：
 * 顶/左 `#2C1E12 @ 0.18f` 投射微暗 + 底/右 `#FFFDF8 @ 0.45f` 切边微亮，让照片真实压嵌进厚卡纸窗框。
 */
private fun Modifier.matteMountBevel(): Modifier = drawWithCache {
    val bevelPx = 1.dp.toPx()
    val topLeftShadowColor = Color(0xFF2C1E12).copy(alpha = 0.18f)
    val bottomRightHighlightColor = Color(0xFFFFFDF8).copy(alpha = 0.45f)
    onDrawWithContent {
        drawContent()
        drawRect(
            color = topLeftShadowColor,
            topLeft = Offset.Zero,
            size = Size(size.width, bevelPx),
        )
        drawRect(
            color = topLeftShadowColor,
            topLeft = Offset(0f, bevelPx),
            size = Size(bevelPx, (size.height - bevelPx).coerceAtLeast(0f)),
        )
        drawRect(
            color = bottomRightHighlightColor,
            topLeft = Offset(bevelPx, (size.height - bevelPx).coerceAtLeast(0f)),
            size = Size((size.width - bevelPx).coerceAtLeast(0f), bevelPx),
        )
        drawRect(
            color = bottomRightHighlightColor,
            topLeft = Offset((size.width - bevelPx).coerceAtLeast(0f), bevelPx),
            size = Size(bevelPx, (size.height - bevelPx * 2f).coerceAtLeast(0f)),
        )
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
    hasVoiceMemo: Boolean = false,
    isAuditionPlaying: Boolean = false,
    voiceVideoExportPhase: VoiceVideoExportPhase = VoiceVideoExportPhase.IDLE,
    voiceVideoExportProgress: Float = 0f,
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
    onExportOrShareVoiceVideo: () -> Unit = {},
    onToggleVoiceAudition: () -> Unit = {},
    onStopVoiceAudition: () -> Unit = {},
    motionPolicy: ReducedMotionPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(
        ReducedMotionAdaptationSpec.DEFAULT_DURATION_SCALE,
    ),
    onVoiceVideoLabelTextLayout: ((TextLayoutResult) -> Unit)? = null,
    onProofEyebrowTextLayout: ((TextLayoutResult) -> Unit)? = null,
    onProofTitleTextLayout: ((TextLayoutResult) -> Unit)? = null,
    onOverlayComposed: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    onOverlayComposed?.invoke()
    val cardShape = RoundedCornerShape(8.dp)
    val pillShape = CircleShape
    val overlayScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val clipboardManager = LocalClipboardManager.current
    val dismissDragThresholdPx = with(density) { 110.dp.toPx() }
    val horizontalSwipeThresholdPx = with(density) {
        SHARE_PREVIEW_HORIZONTAL_SWIPE_THRESHOLD_DP.dp.toPx()
    }
    val horizontalMaxOffsetPx = with(density) {
        SHARE_PREVIEW_HORIZONTAL_MAX_OFFSET_DP.dp.toPx()
    }
    val horizontalDampingScalePx = with(density) {
        SHARE_PREVIEW_HORIZONTAL_DAMPING_SCALE_DP.dp.toPx()
    }
    val latestSelectedStyle by rememberUpdatedState(selectedStyle)
    val latestOnSelectStyle by rememberUpdatedState(onSelectStyle)
    val latestMotionPolicy by rememberUpdatedState(motionPolicy)
    val latestHasVoiceMemo by rememberUpdatedState(hasVoiceMemo)
    val latestExportPhase by rememberUpdatedState(voiceVideoExportPhase)
    val latestIsAuditionPlaying by rememberUpdatedState(isAuditionPlaying)
    val latestOnToggleVoiceAudition by rememberUpdatedState(onToggleVoiceAudition)
    val latestOnStopVoiceAudition by rememberUpdatedState(onStopVoiceAudition)
    val cardDragOffsetY = remember { Animatable(0f) }
    val cardDragOffsetX = remember { Animatable(0f) }
    val isAuditionAllowed = canAuditionSharePreview(hasVoiceMemo, voiceVideoExportPhase)
    val showAuditionLedGlow = isAuditionPlaying && isAuditionAllowed
    val auditionLedGlowAlpha = remember {
        Animatable(SharePreviewCassetteAuditionSpec.REDUCED_MOTION_STATIC_ALPHA)
    }
    LaunchedEffect(showAuditionLedGlow, motionPolicy.useInstantDeckSnap) {
        if (!showAuditionLedGlow) {
            auditionLedGlowAlpha.snapTo(SharePreviewCassetteAuditionSpec.REDUCED_MOTION_STATIC_ALPHA)
        } else if (motionPolicy.useInstantDeckSnap) {
            auditionLedGlowAlpha.snapTo(SharePreviewCassetteAuditionSpec.REDUCED_MOTION_STATIC_ALPHA)
        } else {
            auditionLedGlowAlpha.snapTo(SharePreviewCassetteAuditionSpec.BREATH_ALPHA_MIN)
            auditionLedGlowAlpha.animateTo(
                targetValue = SharePreviewCassetteAuditionSpec.BREATH_ALPHA_MAX,
                animationSpec = infiniteRepeatable(
                    animation = tween(
                        durationMillis = SharePreviewCassetteAuditionSpec.BREATH_CYCLE_HALF_DURATION_MS,
                        easing = FastOutSlowInEasing,
                    ),
                    repeatMode = RepeatMode.Reverse,
                ),
            )
        }
    }
    LaunchedEffect(voiceVideoExportPhase) {
        if (voiceVideoExportPhase == VoiceVideoExportPhase.EXPORTING && latestIsAuditionPlaying) {
            latestOnStopVoiceAudition()
        }
    }
    var isCaptionCopied by remember { mutableStateOf(false) }
    var captionCopiedResetJob by remember { mutableStateOf<Job?>(null) }
    DisposableEffect(Unit) {
        onDispose {
            captionCopiedResetJob?.cancel()
            if (latestIsAuditionPlaying) {
                latestOnStopVoiceAudition()
            }
        }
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
            // 右上角车削拉丝金属关闭实体圆键（pbr_btn_edit_well + pbr_btn_round_metal_cap）
            PbrHardwareRoundButton(
                onClick = {
                    tactile.haptic(HapticCue.CLICK)
                    onDismiss()
                },
                contentDescription = "关闭晒图预览",
                size = 38.dp,
                tactile = tactile,
                pressLabel = "sharePreviewClosePressScale",
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = statusBarTopDp + 26.dp, end = 20.dp),
            ) {
                Icon(
                    imageVector = MuseumVectorIcons.Close,
                    contentDescription = null,
                    tint = Color(0xFF241C16),
                    modifier = Modifier.size(15.dp),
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
                            coroutineScope {
                                val dragXSnapChannel = Channel<Float>(Channel.CONFLATED)
                                val dragXSnapJob = launch {
                                    for (targetX in dragXSnapChannel) {
                                        cardDragOffsetX.snapTo(targetX)
                                    }
                                }
                                var horizontalSpringBackJob: Job? = null
                                var dragStartPos = Offset.Zero
                                var totalDragX = 0f
                                var totalDragY = 0f
                                var hasSwitchedInGesture = false
                                fun settleHorizontalDrag() {
                                    dragXSnapChannel.tryReceive()
                                    horizontalSpringBackJob?.cancel()
                                    horizontalSpringBackJob = overlayScope.launch {
                                        if (latestMotionPolicy.useInstantDeckSnap) {
                                            cardDragOffsetX.snapTo(0f)
                                        } else {
                                            cardDragOffsetX.animateTo(
                                                targetValue = 0f,
                                                animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
                                            )
                                        }
                                    }
                                }
                                try {
                                    detectHorizontalDragGestures(
                                        onDragStart = { startOffset ->
                                            horizontalSpringBackJob?.cancel()
                                            dragXSnapChannel.tryReceive()
                                            dragStartPos = startOffset
                                            totalDragX = 0f
                                            totalDragY = 0f
                                            hasSwitchedInGesture = false
                                        },
                                        onHorizontalDrag = { change, _ ->
                                            change.consume()
                                            totalDragX = change.position.x - dragStartPos.x
                                            totalDragY = change.position.y - dragStartPos.y
                                            if (!latestMotionPolicy.useInstantDeckSnap) {
                                                val dampedX = computeSharePreviewHorizontalDampedOffsetPx(
                                                    totalDragX = totalDragX,
                                                    maxOffsetPx = horizontalMaxOffsetPx,
                                                    dampingScalePx = horizontalDampingScalePx,
                                                )
                                                dragXSnapChannel.trySend(dampedX)
                                            }
                                            if (!hasSwitchedInGesture) {
                                                val targetStyle = resolveSharePreviewHorizontalSwipeTargetStyle(
                                                    totalDragX = totalDragX,
                                                    totalDragY = totalDragY,
                                                    thresholdPx = horizontalSwipeThresholdPx,
                                                    currentStyle = latestSelectedStyle,
                                                )
                                                if (targetStyle != null) {
                                                    hasSwitchedInGesture = true
                                                    tactile.haptic(HapticCue.TICK)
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
                                                    tactile.haptic(HapticCue.TICK)
                                                    latestOnSelectStyle(targetStyle)
                                                }
                                            }
                                            totalDragX = 0f
                                            totalDragY = 0f
                                            hasSwitchedInGesture = false
                                            settleHorizontalDrag()
                                        },
                                        onDragCancel = {
                                            totalDragX = 0f
                                            totalDragY = 0f
                                            hasSwitchedInGesture = false
                                            settleHorizontalDrag()
                                        },
                                    )
                                } finally {
                                    horizontalSpringBackJob?.cancel()
                                    dragXSnapJob.cancel()
                                    dragXSnapChannel.close()
                                }
                            }
                        },
                ) {
                    // 内层 3:4 成片卡片：在绘制图层阶段执行跟手 translationX/rotationY/translationY、下拉阻尼缩放与风格切换微压弹
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val dragY = cardDragOffsetY.value.coerceAtLeast(0f)
                                val offsetX = cardDragOffsetX.value
                                translationX = offsetX
                                translationY = dragY
                                rotationY = computeSharePreviewHorizontalTiltDeg(
                                    dampedOffsetPx = offsetX,
                                    maxOffsetPx = horizontalMaxOffsetPx,
                                )
                                cameraDistance = 14f * this.density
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
                            if (selectedStyle == ShareCardStyle.DARKROOM_VINYL) {
                                // 07 屏暗房黑胶真实暗房磨砂相纸 PBR 基底（放大 1.08f 越过 4px 零 alpha 保护边）
                                Image(
                                    painter = painterResource(id = R.drawable.pbr_darkroom_matte_grain),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            scaleX = 1.08f
                                            scaleY = 1.08f
                                        },
                                )
                            }
                            if (safeBitmap != null) {
                                // 物理纸芯切边底层 PBR（pbr_postcard_edge_core 置于卡面之下，外沿露 1dp 纸芯厚度而不遮挡照片与文字）
                                Image(
                                    painter = painterResource(id = R.drawable.pbr_postcard_edge_core),
                                    contentDescription = null,
                                    contentScale = ContentScale.FillBounds,
                                    alpha = if (selectedStyle == ShareCardStyle.DARKROOM_VINYL) 0.72f else 0.92f,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                val imageBitmap = remember(safeBitmap) { safeBitmap.asImageBitmap() }
                                val auditionSemanticsModifier = if (isAuditionAllowed) {
                                    Modifier.semantics {
                                        contentDescription = resolveSharePreviewCassetteAuditionContentDescription(
                                            isAuditionPlaying = isAuditionPlaying,
                                        )
                                    }
                                } else {
                                    Modifier
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(1.dp)
                                        .clip(RoundedCornerShape(7.dp))
                                        .then(auditionSemanticsModifier)
                                        .pointerInput(Unit) {
                                            detectTapGestures(
                                                onTap = { tapOffset ->
                                                    if (
                                                        canAuditionSharePreview(
                                                            hasVoiceMemo = latestHasVoiceMemo,
                                                            exportPhase = latestExportPhase,
                                                        ) &&
                                                        isTapInsideMiniCassetteStrip(
                                                            tapX = tapOffset.x,
                                                            tapY = tapOffset.y,
                                                            cardWidthPx = size.width.toFloat(),
                                                            cardHeightPx = size.height.toFloat(),
                                                        )
                                                    ) {
                                                        latestOnToggleVoiceAudition()
                                                    }
                                                },
                                            )
                                        },
                                ) {
                                    Image(
                                        bitmap = imageBitmap,
                                        contentDescription = "3:4 双面明信片晒图成片预览",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    // 轻叠实拍相纸微粒肌理：暗房黑胶采用专属 pbr_darkroom_matte_grain（轻叠 0.08f 不雾化照片），暖棉纸保留棉纸触感
                                    if (selectedStyle == ShareCardStyle.DARKROOM_VINYL) {
                                        Image(
                                            painter = painterResource(id = R.drawable.pbr_darkroom_matte_grain),
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            alpha = 0.08f,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .graphicsLayer {
                                                    scaleX = 1.08f
                                                    scaleY = 1.08f
                                                },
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
                                    // 试听播放态：仅在左下角微缩 PBR 磁带条左侧 LED 锚点叠加克制暖琥珀径向呼吸微光（零新增控件、延迟读值零重组）
                                    if (showAuditionLedGlow) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .graphicsLayer {
                                                    alpha = auditionLedGlowAlpha.value
                                                }
                                                .drawWithCache {
                                                    val ledCenter = Offset(
                                                        x = size.width * SharePreviewCassetteAuditionSpec.LED_CENTER_X_FRACTION,
                                                        y = size.height * SharePreviewCassetteAuditionSpec.LED_CENTER_Y_FRACTION,
                                                    )
                                                    val glowRadius = (
                                                        size.width * SharePreviewCassetteAuditionSpec.LED_GLOW_RADIUS_WIDTH_FRACTION
                                                    ).coerceAtLeast(4f)
                                                    val coreRadius = (
                                                        size.width * SharePreviewCassetteAuditionSpec.LED_CORE_RADIUS_WIDTH_FRACTION
                                                    ).coerceAtLeast(1.5f)
                                                    val glowBrush = Brush.radialGradient(
                                                        colorStops = arrayOf(
                                                            0.0f to SharePreviewCassetteAuditionSpec.LED_CORE_HIGHLIGHT_COLOR,
                                                            0.38f to SharePreviewCassetteAuditionSpec.LED_GLOW_COLOR.copy(alpha = 0.78f),
                                                            1.0f to Color.Transparent,
                                                        ),
                                                        center = ledCenter,
                                                        radius = glowRadius,
                                                    )
                                                    onDrawBehind {
                                                        drawCircle(
                                                            brush = glowBrush,
                                                            radius = glowRadius,
                                                            center = ledCenter,
                                                        )
                                                        drawCircle(
                                                            color = SharePreviewCassetteAuditionSpec.LED_CORE_HIGHLIGHT_COLOR.copy(alpha = 0.90f),
                                                            radius = coreRadius,
                                                            center = ledCenter,
                                                        )
                                                    }
                                                },
                                        )
                                    }
                                }
                            } else {
                                SharePreviewProofPlaceholder(
                                    selectedStyle = selectedStyle,
                                    isLoading = isLoading,
                                    onEyebrowTextLayout = onProofEyebrowTextLayout,
                                    onTitleTextLayout = onProofTitleTextLayout,
                                )
                            }
                        }
                    }
                }

                // 精密内陷金属滑槽 + 滚花拉丝金属实体拨钮滑块（pbr_toggle_track_recessed + pbr_toggle_thumb_knurled）
                val hasCompactThreeWayAuxRow = hasVoiceMemo && story.isNotBlank()
                val styleTabWidthDp = if (hasCompactThreeWayAuxRow) 66.dp else 82.dp
                val auxRowSpacingDp = if (hasCompactThreeWayAuxRow) 8.dp else 10.dp
                val styleTabHeightDp = 30.dp
                val styleTabGapDp = 2.dp
                val tabStepPx = with(density) { (styleTabWidthDp + styleTabGapDp).toPx() }
                val thumbProgressState = animateFloatAsState(
                    targetValue = if (selectedStyle == ShareCardStyle.DARKROOM_VINYL) 1f else 0f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = 520f,
                    ),
                    label = "shareStyleThumbProgress",
                )

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(auxRowSpacingDp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier
                            .height(38.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {},
                            ),
                    ) {
                        // 内陷金属滑槽底座 PBR
                        Image(
                            painter = painterResource(id = R.drawable.pbr_toggle_track_recessed),
                            contentDescription = null,
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier.matchParentSize(),
                        )
                        Box(
                            contentAlignment = Alignment.CenterStart,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                        ) {
                            // 滚花拉丝金属实体拨钮滑块 PBR：经 graphicsLayer { translationX } 零重组横移
                            Image(
                                painter = painterResource(id = R.drawable.pbr_toggle_thumb_knurled),
                                contentDescription = null,
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier
                                    .width(styleTabWidthDp)
                                    .height(styleTabHeightDp)
                                    .graphicsLayer {
                                        val thumbProgress = thumbProgressState.value
                                        val detentPulse = sin(thumbProgress.coerceIn(0f, 1f) * Math.PI.toFloat())
                                        translationX = thumbProgress * tabStepPx
                                        scaleX = 1f + 0.035f * detentPulse
                                        scaleY = 1f - 0.02f * detentPulse
                                    },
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
                                            color = if (isSelected) Color(0xFF241C16) else Color(0xFFE7DCD0).copy(alpha = 0.82f),
                                            fontSize = 11.5.sp,
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                            letterSpacing = 0.3.sp,
                                            style = TextStyle(
                                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                                            ),
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.graphicsLayer {
                                                translationY = if (isSelected) (-0.5).dp.toPx() else 0f
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 有故事时右侧细长金属微键「复制配文」（4 层 PBR 硬件键 + 两段式触觉）
                    if (story.isNotBlank()) {
                        val copyTintOverlayState = animateColorAsState(
                            targetValue = if (isCaptionCopied) {
                                Color(0xFF2D5A2A).copy(alpha = 0.45f)
                            } else {
                                Color.Transparent
                            },
                            animationSpec = spring(dampingRatio = 0.84f, stiffness = 420f),
                            label = "sharePreviewCopyCaptionBgColor",
                        )
                        PbrHardwarePillButton(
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
                            contentDescription = if (isCaptionCopied) "已复制配文" else "复制配文",
                            style = PbrHardwarePillStyle.OBSIDIAN,
                            height = 38.dp,
                            minWidth = if (hasCompactThreeWayAuxRow) 66.dp else 86.dp,
                            tactile = tactile,
                            contentPadding = PaddingValues(horizontal = if (hasCompactThreeWayAuxRow) 8.dp else 14.dp),
                            capTintOverlayProvider = { copyTintOverlayState.value },
                            pressLabel = "sharePreviewCopyCaptionPressScale",
                        ) {
                            Text(
                                text = if (isCaptionCopied) "✓ 已复制" else "复制配文",
                                color = if (isCaptionCopied) Color(0xFFE7F5E3) else Color(0xFFF3E9DC),
                                fontSize = 11.5.sp,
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

                    // 有真实语音留声时，在辅助操作行优雅呈现「留声短片」MP4 微胶囊入口（无语音时 100% 不渲染）
                    if (hasVoiceMemo) {
                        val isExportingVideo = voiceVideoExportPhase == VoiceVideoExportPhase.EXPORTING
                        val isSavedVideo = voiceVideoExportPhase == VoiceVideoExportPhase.SAVED
                        val videoSavedBounceScale = remember { Animatable(1f) }
                        LaunchedEffect(isSavedVideo) {
                            if (isSavedVideo) {
                                videoSavedBounceScale.snapTo(1f)
                                videoSavedBounceScale.animateTo(
                                    targetValue = 1.03f,
                                    animationSpec = spring(dampingRatio = 0.62f, stiffness = 540f),
                                )
                                videoSavedBounceScale.animateTo(
                                    targetValue = 1f,
                                    animationSpec = spring(dampingRatio = 0.62f, stiffness = 540f),
                                )
                            } else {
                                videoSavedBounceScale.snapTo(1f)
                            }
                        }
                        val videoTintOverlayState = animateColorAsState(
                            targetValue = when (voiceVideoExportPhase) {
                                VoiceVideoExportPhase.SAVED -> Color(0xFF2D5A2A).copy(alpha = 0.45f)
                                VoiceVideoExportPhase.EXPORTING -> Color(0xFF9E6E2E).copy(alpha = 0.16f)
                                VoiceVideoExportPhase.IDLE -> Color.Transparent
                            },
                            animationSpec = spring(dampingRatio = 0.84f, stiffness = 420f),
                            label = "sharePreviewVoiceVideoBgColor",
                        )
                        val videoExportProgressAnimState = animateFloatAsState(
                            targetValue = if (isExportingVideo) voiceVideoExportProgress.coerceIn(0f, 1f) else 0f,
                            animationSpec = spring(dampingRatio = 0.92f, stiffness = 360f),
                            label = "sharePreviewVoiceVideoProgressFill",
                        )
                        val videoLabel = VoicePostcardVideoSpec.formatVideoActionLabel(
                            phase = voiceVideoExportPhase,
                            progressFraction = voiceVideoExportProgress,
                            compactThreeWayRow = hasCompactThreeWayAuxRow,
                        )
                        val videoContentDesc = when (voiceVideoExportPhase) {
                            VoiceVideoExportPhase.IDLE -> "导出留声短片"
                            VoiceVideoExportPhase.EXPORTING -> "正在生成留声短片"
                            VoiceVideoExportPhase.SAVED -> "已存留声短片，点此分享"
                        }
                        PbrHardwarePillButton(
                            onClick = onExportOrShareVoiceVideo,
                            contentDescription = videoContentDesc,
                            style = PbrHardwarePillStyle.OBSIDIAN,
                            height = 38.dp,
                            minWidth = if (hasCompactThreeWayAuxRow) 82.dp else 108.dp,
                            enabled = !isLoading && !isExportingVideo,
                            tactile = tactile,
                            contentPadding = PaddingValues(horizontal = if (hasCompactThreeWayAuxRow) 10.dp else 11.dp),
                            capTintOverlayProvider = { videoTintOverlayState.value },
                            extraScaleProvider = { videoSavedBounceScale.value },
                            capOverlayContent = if (isExportingVideo) {
                                {
                                    // 导出态暗房压制暖琥珀微光进度底纹：纯 Box + graphicsLayer 零重组推进
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .graphicsLayer {
                                                scaleX = videoExportProgressAnimState.value.coerceIn(0f, 1f)
                                                transformOrigin = TransformOrigin(0f, 0.5f)
                                            }
                                            .background(Color(0xFFD89D58).copy(alpha = 0.22f)),
                                    )
                                }
                            } else {
                                null
                            },
                            pressLabel = "sharePreviewVoiceVideoPressScale",
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (!isSavedVideo && !isExportingVideo) {
                                    Icon(
                                        imageVector = MuseumVectorIcons.PlayTriangle,
                                        contentDescription = null,
                                        tint = Color(0xFFF0C274),
                                        modifier = Modifier.size(10.dp),
                                    )
                                }
                                Text(
                                    text = videoLabel,
                                    color = if (isSavedVideo) Color(0xFFE7F5E3) else Color(0xFFF3E9DC),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    letterSpacing = if (isSavedVideo) 0.15.sp else 0.25.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    onTextLayout = { layoutResult ->
                                        onVoiceVideoLabelTextLayout?.invoke(layoutResult)
                                    },
                                    style = TextStyle(
                                        fontFeatureSettings = "tnum",
                                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                                    ),
                                )
                            }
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
                val saveCapTintOverlayState = animateColorAsState(
                    targetValue = if (isSavedSuccess) Color(0xFF4B7A44).copy(alpha = 0.20f) else Color.Transparent,
                    animationSpec = spring(dampingRatio = 0.84f, stiffness = 420f),
                    label = "sharePreviewSavePillBgColor",
                )
                val savePillContentColorState = animateColorAsState(
                    targetValue = if (isSavedSuccess) Color(0xFF234221) else Color(0xFF241C16),
                    animationSpec = spring(dampingRatio = 0.84f, stiffness = 420f),
                    label = "sharePreviewSavePillContentColor",
                )
                // 左键：暖象牙微哑陶瓷立体长键（pbr_btn_pill_obsidian_well + pbr_btn_pill_ivory_cap，52.dp 含阴影外框等效 ~44.dp 厚实键帽）
                PbrHardwarePillButton(
                    onClick = onSaveToGallery,
                    contentDescription = if (isSavedSuccess) "已存相册" else "保存晒图卡到相册",
                    style = PbrHardwarePillStyle.IVORY,
                    height = 52.dp,
                    minWidth = 100.dp,
                    enabled = !isSaving && !isLoading && !isSavedSuccess,
                    tactile = tactile,
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    capTintOverlayProvider = { saveCapTintOverlayState.value },
                    extraScaleProvider = { saveSuccessBounceScale.value },
                    pressLabel = "sharePreviewSavePressScale",
                    modifier = Modifier.weight(1f),
                ) {
                    SharePreviewSavePillContent(
                        isSavedSuccess = isSavedSuccess,
                        isSaving = isSaving,
                        contentColorState = savePillContentColorState,
                    )
                }

                // 右键：暖黄铜车削金属立体长键（52.dp 含阴影外框 + 锁定纯深炭 #1C1612 高对比字色与图标）
                PbrHardwarePillButton(
                    onClick = onShareToFriends,
                    contentDescription = "分享晒图卡给好友",
                    style = PbrHardwarePillStyle.BRASS,
                    height = 52.dp,
                    minWidth = 100.dp,
                    enabled = !isSharing && !isLoading,
                    tactile = tactile,
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    pressLabel = "sharePreviewFriendPressScale",
                    modifier = Modifier.weight(1f),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = MuseumVectorIcons.Share,
                            contentDescription = null,
                            tint = Color(0xFF1C1612),
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = if (isSharing) "准备中…" else "分享给好友",
                            color = Color(0xFF1C1612),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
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
        }
    }
}

@Composable
private fun SharePreviewSavePillContent(
    isSavedSuccess: Boolean,
    isSaving: Boolean,
    contentColorState: State<Color>,
) {
    val contentColor = contentColorState.value
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!isSavedSuccess) {
            Icon(
                imageVector = MuseumVectorIcons.SaveDownload,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(15.dp),
            )
        }
        Text(
            text = when {
                isSavedSuccess -> "✓ 已存相册"
                isSaving -> "保存中…"
                else -> "保存晒图卡"
            },
            color = contentColor,
            fontSize = 13.sp,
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

@Composable
internal fun ShareCardPreviewOverlayForTest(
    previewBitmap: Bitmap?,
    selectedStyle: ShareCardStyle,
    story: String = "",
    location: String = "",
    hasVoiceMemo: Boolean = true,
    isAuditionPlaying: Boolean = false,
    voiceVideoExportPhase: VoiceVideoExportPhase = VoiceVideoExportPhase.SAVED,
    voiceVideoExportProgress: Float = 1f,
    isLoading: Boolean = false,
    tactile: TactileEngine,
    motionPolicy: ReducedMotionPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f),
    onSelectStyle: (ShareCardStyle) -> Unit = {},
    onDismiss: () -> Unit = {},
    onExportOrShareVoiceVideo: () -> Unit = {},
    onToggleVoiceAudition: () -> Unit = {},
    onStopVoiceAudition: () -> Unit = {},
    onVoiceVideoLabelTextLayout: ((TextLayoutResult) -> Unit)? = null,
    onProofEyebrowTextLayout: ((TextLayoutResult) -> Unit)? = null,
    onProofTitleTextLayout: ((TextLayoutResult) -> Unit)? = null,
    onOverlayComposed: (() -> Unit)? = null,
    modifier: Modifier = Modifier.fillMaxSize(),
) {
    ShareCardPreviewOverlay(
        previewBitmap = previewBitmap,
        selectedStyle = selectedStyle,
        story = story,
        location = location,
        hasVoiceMemo = hasVoiceMemo,
        isAuditionPlaying = isAuditionPlaying,
        voiceVideoExportPhase = voiceVideoExportPhase,
        voiceVideoExportProgress = voiceVideoExportProgress,
        isLoading = isLoading,
        isSaving = false,
        isSavedSuccess = false,
        isSharing = false,
        progressProvider = { 1f },
        statusBarTopDp = 24.dp,
        navBarBottomDp = 24.dp,
        tactile = tactile,
        onSelectStyle = onSelectStyle,
        onDismiss = onDismiss,
        onSaveToGallery = {},
        onShareToFriends = {},
        onExportOrShareVoiceVideo = onExportOrShareVoiceVideo,
        onToggleVoiceAudition = onToggleVoiceAudition,
        onStopVoiceAudition = onStopVoiceAudition,
        motionPolicy = motionPolicy,
        onVoiceVideoLabelTextLayout = onVoiceVideoLabelTextLayout,
        onProofEyebrowTextLayout = onProofEyebrowTextLayout,
        onProofTitleTextLayout = onProofTitleTextLayout,
        onOverlayComposed = onOverlayComposed,
        modifier = modifier,
    )
}

@Composable
internal fun PostcardRackFrontCardForTest(
    record: MemoryRecord,
    hasVoiceMemo: Boolean = true,
    isVoicePlaying: Boolean = false,
    voiceDurationMs: Long = 12_000L,
    voiceElapsedMs: Long = 0L,
    isReducedMotion: Boolean = false,
    pullOutProgressProvider: (() -> Float)? = null,
    isReturningToRack: Boolean = false,
    onTapVoiceCapsule: () -> Unit = {},
    onTapToFlip: () -> Unit = {},
    onCardComposed: (() -> Unit)? = null,
    onDrawCapsuleColors: ((bg: Color, border: Color) -> Unit)? = null,
    tactile: TactileEngine? = null,
    modifier: Modifier = Modifier,
) {
    PostcardRackFrontCard(
        record = record,
        hasVoiceMemo = hasVoiceMemo,
        isVoicePlaying = isVoicePlaying,
        voiceDurationMs = voiceDurationMs,
        voiceElapsedMs = voiceElapsedMs,
        journalDocument = null,
        isJournalEditing = false,
        journalUiState = PaperJournalUiState(),
        renderTier = CraftRenderTier.ULTRA,
        pullOutProgressProvider = pullOutProgressProvider,
        isReturningToRack = isReturningToRack,
        onStrokeCommitted = {},
        onTapVoiceCapsule = onTapVoiceCapsule,
        onTapToFlip = onTapToFlip,
        tactile = tactile,
        isReducedMotion = isReducedMotion,
        onCardComposed = onCardComposed,
        onDrawCapsuleColors = onDrawCapsuleColors,
        modifier = modifier,
    )
}

@Composable
private fun DetailAdjacentExhibitEdgeButton(
    isNext: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScaleState = animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 580f),
        label = "detail_adjacent_edge_btn_scale",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(DetailAdjacentNavigationContract.EDGE_BUTTON_SIZE_DP.dp)
            .graphicsLayer {
                val s = pressScaleState.value
                scaleX = s
                scaleY = s
            }
            .shadow(
                elevation = 4.dp,
                shape = CircleShape,
                ambientColor = Color(0xFF2B2016).copy(alpha = 0.24f),
                spotColor = Color(0xFF2B2016).copy(alpha = 0.30f),
            )
            .clip(CircleShape)
            .background(Color(0xFFF6EFE4).copy(alpha = 0.86f))
            .border(
                width = 0.75.dp,
                color = Color(0xFFD5C7B4).copy(alpha = 0.85f),
                shape = CircleShape,
            )
            .semantics {
                this.contentDescription = contentDescription
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        Icon(
            imageVector = MuseumVectorIcons.Back,
            contentDescription = null,
            tint = Color(0xFF2E241C).copy(alpha = 0.82f),
            modifier = Modifier
                .size(16.dp)
                .graphicsLayer {
                    rotationZ = if (isNext) 180f else 0f
                },
        )
    }
}

private tailrec fun Context.findDetailHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findDetailHostActivity()
    else -> null
}
