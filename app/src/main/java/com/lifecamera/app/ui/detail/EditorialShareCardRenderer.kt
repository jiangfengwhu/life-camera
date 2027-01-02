package com.lifecamera.app.ui.detail

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.res.ResourcesCompat
import androidx.exifinterface.media.ExifInterface
import com.lifecamera.app.R
import com.lifecamera.app.data.PhotoExifContract
import com.lifecamera.app.data.PhotoExifSnapshot
import com.lifecamera.app.data.PhotoExportContract
import com.lifecamera.app.data.PhotoPersistenceContract
import com.lifecamera.app.data.PhotoStorage
import com.lifecamera.app.data.StructuredConcurrencyContract
import com.lifecamera.app.data.runSuspendCatching
import com.lifecamera.app.ui.museum.MuseumFrameAspectContract
import com.lifecamera.app.ui.museum.MuseumFrameStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 3:4 双面明信片晒图成片双风格定义：
 * - [WARM_COTTON]：默认 350gsm 暖白棉纸出版物基调；
 * - [DARKROOM_VINYL]：深胡桃炭黑暗房黑胶情绪晒图基调。
 */
enum class ShareCardStyle(val displayLabel: String) {
    WARM_COTTON("暖棉纸"),
    DARKROOM_VINYL("暗房黑胶"),
}

/**
 * 3:4 晒图卡微缩复古波浪邮戳油墨色板与透明度契约（纯 Kotlin 值模型，零 Android 依赖）。
 */
data class EditorialPostmarkInkStyle(
    val rgbHex: String,
    val baseColorArgb: Int,
    val alpha: Float,
    val inkArgb: Int,
)

/**
 * 3:4 晒图卡微缩复古波浪邮戳安全锚点与外接框几何快照（纯 Kotlin 值模型，供渲染与单测共用验证零重叠）。
 */
data class EditorialPostmarkLayout(
    val ringCenterX: Float,
    val ringCenterY: Float,
    val outerRadiusPx: Float,
    val innerRadiusPx: Float,
    val waveStartX: Float,
    val waveEndX: Float,
    val rotationDegrees: Float,
    val boundsLeft: Float,
    val boundsTop: Float,
    val boundsRight: Float,
    val boundsBottom: Float,
    val maxEyebrowRightX: Float,
)

/**
 * Round 51 3:4 晒图卡「微缩复古波浪邮戳」纯数学/规格契约（零 Android 运行时依赖，100% JVM 可单测）：
 * - 与明信片背面邮戳同源，压印于 3:4 晒图卡下半部刊物区右上方（紧邻 `NO.01` 编号左侧并保留充裕呼吸边距）；
 * - 构图：外双细圆环（含轻微复古断墨呼吸感）+ 内嵌等宽字样 `XIANGSU` 与拍摄年月（如 `2027.01`）+ 右侧 3 条轻盈波浪邮戳细线；
 * - 倾角固定 `-8°`，油墨透明度严格克制在 `0.16f..0.20f`（暖棉纸 `#3C3026` / 暗房黑胶 `#DFD0BC`）；
 * - 保证与 `NO.01` 编号、日期/地点眉标、分割线、手写故事正文、底部 1px 细线、微缩磁带条及落款严格零重叠。
 */
object EditorialPostmarkSpec {

    /** 邮戳圆心上行品牌等宽字样（与背面邮戳同源）。 */
    const val BRAND_LABEL: String = "XIANGSU"

    /** 时间戳缺失或非法时的安全兜底文案（7 字符与 `yyyy.MM` 等宽，绝不崩溃）。 */
    const val FALLBACK_YEAR_MONTH: String = "ARCHIVE"

    /** 手盖印章微倾角（度，逆时针 8°）。 */
    const val ROTATION_DEGREES: Float = -8f

    /** 油墨克制透明度安全下界。 */
    const val MIN_INK_ALPHA: Float = 0.16f

    /** 油墨克制透明度安全上界。 */
    const val MAX_INK_ALPHA: Float = 0.20f

    /** 暖棉纸皮肤油墨透明度（严格落于 `0.16f..0.20f`）。 */
    const val WARM_COTTON_INK_ALPHA: Float = 0.18f

    /** 暗房黑胶皮肤油墨透明度（严格落于 `0.16f..0.20f`）。 */
    const val DARKROOM_VINYL_INK_ALPHA: Float = 0.18f

    /** 暖棉纸皮肤暖炭棕油墨十六进制色值。 */
    const val WARM_COTTON_INK_HEX: String = "#3C3026"

    /** 暗房黑胶皮肤暖金米灰油墨十六进制色值。 */
    const val DARKROOM_VINYL_INK_HEX: String = "#DFD0BC"

    /** 标准外环半径（1080×1440 画布 px）。 */
    const val OUTER_RING_RADIUS_PX: Float = 31f

    /** 标准内环半径（1080×1440 画布 px）。 */
    const val INNER_RING_RADIUS_PX: Float = 25.5f

    /** 右侧轻盈波浪邮戳细线条数。 */
    const val WAVE_COUNT: Int = 3

    /** 波浪线起点与外环右缘间距（px）。 */
    const val WAVE_GAP_FROM_RING_PX: Float = 5f

    /** 波浪线水平延伸长度（px）。 */
    const val WAVE_LENGTH_PX: Float = 38f

    /** 相邻波浪线纵向间距（px）。 */
    const val WAVE_VERTICAL_SPACING_PX: Float = 9.5f

    /** 波浪线单峰振幅（px）。 */
    const val WAVE_AMPLITUDE_PX: Float = 2.6f

    /** 邮戳右外接边界与右侧 `NO.01` 编号左缘的安全呼吸边距（px）。 */
    const val MARGIN_TO_INDEX_PX: Float = 24f

    /** 邮戳左外接边界与左侧日期/地点眉标的安全呼吸边距（px）。 */
    const val MARGIN_TO_EYEBROW_PX: Float = 24f

    /**
     * 解析双皮肤对应的邮戳油墨样式（暖棉纸 `#3C3026` / 暗房黑胶 `#DFD0BC`，透明度夹紧在 `0.16f..0.20f`）。
     */
    fun resolveInkStyle(style: ShareCardStyle): EditorialPostmarkInkStyle {
        val isDarkroom = style == ShareCardStyle.DARKROOM_VINYL
        val rgbHex = if (isDarkroom) DARKROOM_VINYL_INK_HEX else WARM_COTTON_INK_HEX
        val alpha = (if (isDarkroom) DARKROOM_VINYL_INK_ALPHA else WARM_COTTON_INK_ALPHA)
            .coerceIn(MIN_INK_ALPHA, MAX_INK_ALPHA)
        val r = if (isDarkroom) 0xDF else 0x3C
        val g = if (isDarkroom) 0xD0 else 0x30
        val b = if (isDarkroom) 0xBC else 0x26
        val alphaByte = (255f * alpha).roundToInt().coerceIn(0, 255)
        val baseColorArgb = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        val inkArgb = (alphaByte shl 24) or (r shl 16) or (g shl 8) or b
        return EditorialPostmarkInkStyle(
            rgbHex = rgbHex,
            baseColorArgb = baseColorArgb,
            alpha = alpha,
            inkArgb = inkArgb,
        )
    }

    /**
     * 将记录时间戳格式化为邮戳内嵌等宽年月（如 `2027.01`）；
     * 当时间戳 `<= 0L`、溢出或异常时安全兜底返回 [FALLBACK_YEAR_MONTH]（`"ARCHIVE"`），绝不崩溃。
     */
    fun formatPostmarkYearMonth(
        timestampMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): String {
        if (timestampMillis <= 0L) return FALLBACK_YEAR_MONTH
        return runCatching {
            val calendar = Calendar.getInstance(timeZone, Locale.US).apply {
                timeInMillis = timestampMillis
            }
            val year = calendar.get(Calendar.YEAR)
            val month = calendar.get(Calendar.MONTH) + 1
            if (year !in 1970..9999 || month !in 1..12) {
                FALLBACK_YEAR_MONTH
            } else {
                String.format(Locale.US, "%04d.%02d", year, month)
            }
        }.getOrDefault(FALLBACK_YEAR_MONTH)
    }

    /**
     * 计算微缩复古波浪邮戳在 3:4 晒图卡下半部刊物区右上角的安全锚点与旋转外接框：
     * - 水平方向锚定于 `NO.01` 编号左侧并保留 [MARGIN_TO_INDEX_PX]（24px）呼吸边距；
     * - 纵向方向居中于 [dividerY] 与 [contentBelowTopY]（有故事时为故事顶缘，无故事时为底栏细线）之间；
     * - 同时回传 [EditorialPostmarkLayout.maxEyebrowRightX] 以约束左侧日期/地点眉标最大宽度，保证全元素零重叠。
     */
    fun computeAnchorLayout(
        editorialLeft: Float,
        editorialRight: Float,
        dividerY: Float,
        contentBelowTopY: Float,
        indexLabelWidthPx: Float,
    ): EditorialPostmarkLayout {
        val safeIndexWidth = if (indexLabelWidthPx.isFinite()) indexLabelWidthPx.coerceAtLeast(48f) else 78f
        val indexLeftX = (editorialRight - safeIndexWidth).coerceAtLeast(editorialLeft + 240f)

        val bandHeight = (contentBelowTopY - dividerY).coerceAtLeast(64f)
        val outerRadius = ((bandHeight - 16f) * 0.5f).coerceIn(22f, OUTER_RING_RADIUS_PX)
        val scale = outerRadius / OUTER_RING_RADIUS_PX
        val innerRadius = INNER_RING_RADIUS_PX * scale
        val waveGap = WAVE_GAP_FROM_RING_PX * scale
        val waveLength = WAVE_LENGTH_PX * scale

        val localRight = outerRadius + waveGap + waveLength
        val waveHalfHeight = (WAVE_VERTICAL_SPACING_PX + WAVE_AMPLITUDE_PX) * scale

        val rad = Math.toRadians(ROTATION_DEGREES.toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = abs(sin(rad)).toFloat()

        val rotatedRightExtent = max(outerRadius, localRight * cosA + waveHalfHeight * sinA)
        val rotatedLeftExtent = outerRadius
        val rotatedVertExtent = max(outerRadius, localRight * sinA + waveHalfHeight * cosA)

        val boundsRight = indexLeftX - MARGIN_TO_INDEX_PX
        val ringCenterX = boundsRight - rotatedRightExtent
        val boundsLeft = ringCenterX - rotatedLeftExtent
        val ringCenterY = (dividerY + contentBelowTopY) * 0.5f
        val boundsTop = ringCenterY - rotatedVertExtent
        val boundsBottom = ringCenterY + rotatedVertExtent
        val maxEyebrowRightX = (boundsLeft - MARGIN_TO_EYEBROW_PX).coerceAtLeast(editorialLeft + 120f)

        return EditorialPostmarkLayout(
            ringCenterX = ringCenterX,
            ringCenterY = ringCenterY,
            outerRadiusPx = outerRadius,
            innerRadiusPx = innerRadius,
            waveStartX = ringCenterX + outerRadius + waveGap,
            waveEndX = ringCenterX + outerRadius + waveGap + waveLength,
            rotationDegrees = ROTATION_DEGREES,
            boundsLeft = boundsLeft,
            boundsTop = boundsTop,
            boundsRight = boundsRight,
            boundsBottom = boundsBottom,
            maxEyebrowRightX = maxEyebrowRightX,
        )
    }
}

/**
 * Round 60 3:4 晒图卡 350gsm 压裱内槽微影与丝绒相纸光学镀膜样式契约（纯 Kotlin 值模型，零 Android 依赖）。
 */
internal data class EditorialPhotoMountStyle(
    val matteSheenAlpha: Float,
    val matteSheenAlphaByte: Int,
    val bevelWidthPx: Float,
    val topLeftShadowHex: String,
    val topLeftShadowAlpha: Float,
    val topLeftShadowArgb: Int,
    val bottomRightHighlightHex: String,
    val bottomRightHighlightAlpha: Float,
    val bottomRightHighlightArgb: Int,
)

/**
 * Round 60 3:4 晒图卡「350gsm 压裱内槽微影 + 丝绒相纸光学镀膜」纯 Kotlin 规格契约（100% JVM 可单测）：
 * - 复用既有 `R.drawable.pbr_photo_matte_sheen`（0 KB 新增 PBR），以克制 `0.08f` 透明度轻叠于照片画幅裁切区（`photoRect`）内；
 * - 双皮肤独立定义 350gsm 压裱内槽 2.5px 渐变压影与反光切边，严格裁切于照片窗框内缘、绝不向外溢出：
 *   - 暖棉纸 / 零文案徕卡画幅：顶边 + 左边内槽压影 `#2C1E12 @ 0.18f`，底边 + 右边内槽反光切边 `#FFFDF8 @ 0.42f`；
 *   - 暗房黑胶：顶边 + 左边深压影 `#000000 @ 0.45f`，底边 + 右边暖香槟金微切边 `#DEC69E @ 0.22f`。
 */
internal object EditorialPhotoMountSpec {

    /** 丝绒相纸光学镀膜轻叠透明度（0.08f → Paint.alpha = 20）。 */
    const val MATTE_SHEEN_ALPHA: Float = 0.08f

    /** 丝绒相纸光学镀膜对应的 Paint.alpha 字节值。 */
    val MATTE_SHEEN_ALPHA_BYTE: Int = (MATTE_SHEEN_ALPHA * 255f).roundToInt().coerceIn(0, 255)

    /** 350gsm 压裱内槽渐变微影宽度（1080×1440 画布 px）。 */
    const val BEVEL_WIDTH_PX: Float = 2.5f

    /** 暖棉纸 / 零文案徕卡画幅：顶+左内槽压影色值与透明度。 */
    const val WARM_COTTON_TOP_LEFT_SHADOW_HEX: String = "#2C1E12"
    const val WARM_COTTON_TOP_LEFT_SHADOW_ALPHA: Float = 0.18f

    /** 暖棉纸 / 零文案徕卡画幅：底+右内槽反光切边色值与透明度。 */
    const val WARM_COTTON_BOTTOM_RIGHT_HIGHLIGHT_HEX: String = "#FFFDF8"
    const val WARM_COTTON_BOTTOM_RIGHT_HIGHLIGHT_ALPHA: Float = 0.42f

    /** 暗房黑胶：顶+左内槽深压影色值与透明度。 */
    const val DARKROOM_VINYL_TOP_LEFT_SHADOW_HEX: String = "#000000"
    const val DARKROOM_VINYL_TOP_LEFT_SHADOW_ALPHA: Float = 0.45f

    /** 暗房黑胶：底+右暖香槟金微切边色值与透明度。 */
    const val DARKROOM_VINYL_BOTTOM_RIGHT_HIGHLIGHT_HEX: String = "#DEC69E"
    const val DARKROOM_VINYL_BOTTOM_RIGHT_HIGHLIGHT_ALPHA: Float = 0.22f

    /** 解析双皮肤对应的 350gsm 压裱内槽微影与丝绒镀膜样式（暖棉纸及零文案徕卡画幅共享 Warm Cotton 规格）。 */
    fun resolveStyle(style: ShareCardStyle): EditorialPhotoMountStyle {
        val isDarkroom = style == ShareCardStyle.DARKROOM_VINYL
        val topLeftHex = if (isDarkroom) DARKROOM_VINYL_TOP_LEFT_SHADOW_HEX else WARM_COTTON_TOP_LEFT_SHADOW_HEX
        val topLeftAlpha = if (isDarkroom) DARKROOM_VINYL_TOP_LEFT_SHADOW_ALPHA else WARM_COTTON_TOP_LEFT_SHADOW_ALPHA
        val bottomRightHex = if (isDarkroom) DARKROOM_VINYL_BOTTOM_RIGHT_HIGHLIGHT_HEX else WARM_COTTON_BOTTOM_RIGHT_HIGHLIGHT_HEX
        val bottomRightAlpha = if (isDarkroom) DARKROOM_VINYL_BOTTOM_RIGHT_HIGHLIGHT_ALPHA else WARM_COTTON_BOTTOM_RIGHT_HIGHLIGHT_ALPHA

        val tlR = if (isDarkroom) 0x00 else 0x2C
        val tlG = if (isDarkroom) 0x00 else 0x1E
        val tlB = if (isDarkroom) 0x00 else 0x12
        val tlA = (topLeftAlpha * 255f).roundToInt().coerceIn(0, 255)

        val brR = if (isDarkroom) 0xDE else 0xFF
        val brG = if (isDarkroom) 0xC6 else 0xFD
        val brB = if (isDarkroom) 0x9E else 0xF8
        val brA = (bottomRightAlpha * 255f).roundToInt().coerceIn(0, 255)

        return EditorialPhotoMountStyle(
            matteSheenAlpha = MATTE_SHEEN_ALPHA,
            matteSheenAlphaByte = MATTE_SHEEN_ALPHA_BYTE,
            bevelWidthPx = BEVEL_WIDTH_PX,
            topLeftShadowHex = topLeftHex,
            topLeftShadowAlpha = topLeftAlpha,
            topLeftShadowArgb = (tlA shl 24) or (tlR shl 16) or (tlG shl 8) or tlB,
            bottomRightHighlightHex = bottomRightHex,
            bottomRightHighlightAlpha = bottomRightAlpha,
            bottomRightHighlightArgb = (brA shl 24) or (brR shl 16) or (brG shl 8) or brB,
        )
    }
}

/**
 * Round 77 3:4 晒图卡与留声短片同源「照片下沿居中光学 EXIF 摄影志微标」纯 Kotlin 契约（零 Android 依赖，100% JVM 可单测）：
 * - `DARKROOM_VINYL`（暗房黑胶）：保持既有行为不变，只要存在真实光学 EXIF 即以暖香槟金 `#DEC69E @ 0.88f`（`0xE0DEC69E`）居中排印；
 * - `WARM_COTTON`（暖棉纸）：当 `showCassetteStrip == true`（有声明信片 / 留声短片，底栏左侧已由微缩 PBR 磁带条占据）且存在真实光学 EXIF 时，
 *   在照片底框与细分割线间的专属留白带（`verticalMetrics.exifBaselineY`）以温润低饱和棕灰墨色 `#7D6E5D @ 0.72f`（`0xB87D6E5D`）居中呈现单行光学参数；
 * - 无语音纯照片暖棉纸卡（`showCassetteStrip == false`）严格返回 `null`，保持底栏左侧既有 EXIF 排版不变，避免同一张卡上下重复印两次 EXIF；
 * - 无真实光学参数或仅有分辨率时严格返回 `null`（绝不回退分辨率、绝不伪造占位）。
 */
internal object EditorialExifImprintSpec {

    /** 暗房黑胶光学 EXIF 摄影志微标墨色十六进制值（暖香槟金）。 */
    const val DARKROOM_VINYL_INK_HEX: String = "#DEC69E"

    /** 暗房黑胶光学 EXIF 摄影志微标透明度（0.88f → alpha 0xE0）。 */
    const val DARKROOM_VINYL_INK_ALPHA: Float = 0.88f

    /** 暗房黑胶光学 EXIF 摄影志微标 ARGB 色值（#DEC69E @ 0.88f = 0xE0DEC69E）。 */
    const val DARKROOM_VINYL_INK_ARGB: Int = 0xE0DEC69E.toInt()

    /** 暖棉纸有声卡光学 EXIF 摄影志微标墨色十六进制值（温润低饱和棕灰铅字墨）。 */
    const val WARM_COTTON_INK_HEX: String = "#7D6E5D"

    /** 暖棉纸有声卡光学 EXIF 摄影志微标透明度（0.72f → alpha 0xB8）。 */
    const val WARM_COTTON_INK_ALPHA: Float = 0.72f

    /** 暖棉纸有声卡光学 EXIF 摄影志微标 ARGB 色值（#7D6E5D @ 0.72f = 0xB87D6E5D）。 */
    const val WARM_COTTON_INK_ARGB: Int = 0xB87D6E5D.toInt()

    /** 照片下沿光学 EXIF 微标字号（1080×1440 画布 px，JetBrains Mono `tnum`）。 */
    const val TEXT_SIZE_PX: Float = 21.5f

    /** 照片下沿光学 EXIF 微标字距（em）。 */
    const val LETTER_SPACING_EM: Float = 0.08f

    /**
     * 解析照片底框与细分割线间居中呈现的光学 EXIF 摄影志微标文案：
     * - `DARKROOM_VINYL`：沿用既有逻辑，存在真实光学参数时返回单行微标；
     * - `WARM_COTTON`：仅当 `showCassetteStrip == true`（有声明信片 / 留声短片）且存在真实光学参数时返回单行微标，
     *   无语音纯照片（`showCassetteStrip == false`）严格返回 `null`，避免与底栏左侧 EXIF 重复；
     * - 无真实光学参数或仅有分辨率时严格返回 `null`。
     */
    fun resolvePhotoUnderlayExifImprint(
        style: ShareCardStyle,
        showCassetteStrip: Boolean,
        exifSnapshot: PhotoExifSnapshot?,
    ): String? {
        val shouldShow = when (style) {
            ShareCardStyle.DARKROOM_VINYL -> true
            ShareCardStyle.WARM_COTTON -> showCassetteStrip
        }
        if (!shouldShow) return null
        return EditorialShareCardRenderer.formatDarkroomExifBadge(exifSnapshot)
    }

    /** 解析双皮肤对应的照片下沿光学 EXIF 微标 ARGB 墨色。 */
    fun resolveImprintInkArgb(style: ShareCardStyle): Int {
        return when (style) {
            ShareCardStyle.DARKROOM_VINYL -> DARKROOM_VINYL_INK_ARGB
            ShareCardStyle.WARM_COTTON -> WARM_COTTON_INK_ARGB
        }
    }
}

/**
 * Round 81 留声短片微缩 PBR 磁带条「动态 5 柱暖琥珀 Micro-VU 律动波纹」纯 Kotlin 规格契约（零 Android 依赖，100% JVM 可单测）：
 * - 静态 3:4 晒图卡（`currentElapsedMs == null`）、第 0 帧静止封面（`reelAngleDeg <= 0f` 或 `currentElapsedMs <= 0L`）
 *   以及尾帧滑行结束态（`voiceDurationMs <= 0L` 或 `currentElapsedMs >= voiceDurationMs`）严格返回 `false`，保证零暖琥珀像素污染；
 * - 仅在留声短片播中态渲染 5 根暖琥珀（`#E2A84B @ 0.84f`）圆角竖条，开播前 250ms 淡入、结束前 250ms 淡出采用平滑余弦包络，
 *   短音频（`< 500ms`）按 `min(FADE_ENVELOPE_MS, voiceDurationMs / 2)` 对称收口；
 * - 采用对称加权（中间柱能量更高、外侧两柱克制）+ 多频有机正弦叠加，呈现自然呼吸感而非呆板同步或高频噪声。
 */
internal object EditorialCassetteMicroVuSpec {

    /** 微缩磁带窗内 Micro-VU 律动柱数。 */
    const val BAR_COUNT: Int = 5

    /** 播前淡入与播尾淡出的平滑余弦包络时长（ms）。 */
    const val FADE_ENVELOPE_MS: Long = 250L

    /** 播中态单柱最小归一化高度占比。 */
    const val MIN_BAR_FRACTION: Float = 0.18f

    /** 播中态单柱最大归一化高度占比。 */
    const val MAX_BAR_FRACTION: Float = 1.0f

    /** 暖琥珀 Micro-VU 实心柱体 ARGB 色值（`#E2A84B @ 0.84f` = `0xD6E2A84B`）。 */
    const val WARM_AMBER_VU_ARGB: Int = 0xD6E2A84B.toInt()

    /** 单柱宽度（1080×1440 画布 px）。 */
    const val BAR_WIDTH_PX: Float = 2.6f

    /** 相邻柱间距（1080×1440 画布 px）。 */
    const val BAR_GAP_PX: Float = 2.6f

    /** 单柱最大高度（1080×1440 画布 px）。 */
    const val MAX_BAR_HEIGHT_PX: Float = 14f

    /** 单柱圆角半径（1080×1440 画布 px）。 */
    const val BAR_CORNER_RADIUS_PX: Float = 1.3f

    /**
     * 判断当前渲染帧是否应当绘制微缩磁带条 Micro-VU：
     * - 静态 3:4 晒图卡（`currentElapsedMs == null`）严格返回 `false`；
     * - 第 0 帧静止封面（`reelAngleDeg <= 0f`、非有限值或 `currentElapsedMs <= 0L`）严格返回 `false`；
     * - 尾帧滑行结束态（`voiceDurationMs <= 0L` 或 `currentElapsedMs >= voiceDurationMs`）严格返回 `false`；
     * - 仅在留声短片播中态（`reelAngleDeg > 0f && currentElapsedMs in 1L until voiceDurationMs`）返回 `true`。
     */
    fun shouldRenderMicroVu(
        reelAngleDeg: Float,
        currentElapsedMs: Long?,
        voiceDurationMs: Long,
    ): Boolean {
        if (!reelAngleDeg.isFinite() || reelAngleDeg <= 0f) return false
        if (currentElapsedMs == null) return false
        if (voiceDurationMs <= 0L) return false
        return currentElapsedMs in 1L until voiceDurationMs
    }

    /**
     * 计算首尾 250ms 平滑余弦淡入/淡出包络因子（`0.5f - 0.5f * cos(PI * t)`）：
     * - 短音频（`< 500ms`）按 `min(FADE_ENVELOPE_MS, voiceDurationMs / 2)` 对称收口；
     * - 非法或越界时刻严格返回 `0f`，返回值严格钳位在 `[0f, 1f]`。
     */
    fun computeEnvelopeFactor(
        currentElapsedMs: Long,
        voiceDurationMs: Long,
    ): Float {
        if (voiceDurationMs <= 0L || currentElapsedMs <= 0L || currentElapsedMs >= voiceDurationMs) {
            return 0f
        }
        val effectiveFadeMs = minOf(FADE_ENVELOPE_MS, voiceDurationMs / 2L)
        if (effectiveFadeMs <= 0L) return 0f
        val edgeDistMs = minOf(currentElapsedMs, voiceDurationMs - currentElapsedMs)
        if (edgeDistMs >= effectiveFadeMs) return 1f
        val t = (edgeDistMs.toDouble() / effectiveFadeMs.toDouble()).coerceIn(0.0, 1.0)
        return (0.5 - 0.5 * cos(Math.PI * t)).toFloat().coerceIn(0f, 1f)
    }

    /**
     * 计算当前时刻各柱归一化高度数组（默认 5 柱）：
     * - 对称加权（中间柱能量最高，外侧两柱较克制）+ 多频有机正弦叠加；
     * - 乘以 [computeEnvelopeFactor] 并钳位到 `[MIN_BAR_FRACTION * envelope, MAX_BAR_FRACTION]`；
     * - 当 `envelope <= 0f` 时全量返回 `0f`。
     */
    fun computeBarHeightsFraction(
        currentElapsedMs: Long,
        voiceDurationMs: Long,
        barCount: Int = BAR_COUNT,
    ): FloatArray {
        if (barCount <= 0) return FloatArray(0)
        val envelope = computeEnvelopeFactor(currentElapsedMs, voiceDurationMs)
        if (!envelope.isFinite() || envelope <= 0f) {
            return FloatArray(barCount) { 0f }
        }
        val tSec = currentElapsedMs.toDouble() / 1000.0
        val center = (barCount - 1) * 0.5f
        val minBound = (MIN_BAR_FRACTION * envelope).coerceIn(0f, MAX_BAR_FRACTION)
        return FloatArray(barCount) { i ->
            val dist = if (center > 0f) abs(i - center) / center else 0f
            val symmetricWeight = (1.0f - 0.38f * dist).coerceIn(0.5f, 1.0f)

            val primaryWave = sin(2.0 * Math.PI * 1.15 * tSec + i * 0.85)
            val secondaryWave = 0.55 * sin(2.0 * Math.PI * 1.85 * tSec + i * 1.45 + 0.7)
            val breathingSwell = 0.35 * sin(2.0 * Math.PI * 0.62 * tSec - i * 0.55 + 1.2)
            val wave01 = (((primaryWave + secondaryWave + breathingSwell) / 1.9) * 0.5 + 0.5)
                .coerceIn(0.0, 1.0)
                .toFloat()

            val rawFraction = (MIN_BAR_FRACTION + (MAX_BAR_FRACTION - MIN_BAR_FRACTION) * (0.28f + 0.72f * wave01)) *
                symmetricWeight
            val scaled = rawFraction * envelope
            if (scaled.isFinite()) scaled.coerceIn(minBound, MAX_BAR_FRACTION) else minBound
        }
    }
}

/**
 * Round 86 纯 Kotlin 矩形几何边界模型（零 Android 依赖，供四边零重叠微倒角与纸芯切面厚棱单测共用）。
 */
internal data class EditorialRectBounds(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)

    fun hasPositiveArea(): Boolean = right > left && bottom > top

    /** 判定两个半开矩形是否存在严格正面积重叠（相接共享边不算重叠）。 */
    fun overlaps(other: EditorialRectBounds): Boolean {
        if (!hasPositiveArea() || !other.hasPositiveArea()) return false
        return left < other.right && right > other.left && top < other.bottom && bottom > other.top
    }
}

/**
 * Round 86 四边零重叠微倒角几何快照（顶/底全宽，左/右严格夹在 `top + bevel..bottom - bevel` 之间，四角零叠压）。
 */
internal data class EditorialZeroOverlapBevelEdges(
    val topEdge: EditorialRectBounds,
    val leftEdge: EditorialRectBounds,
    val bottomEdge: EditorialRectBounds,
    val rightEdge: EditorialRectBounds,
    val effectiveBevelWidthPx: Float,
)

/**
 * Round 86 3:4 晒图卡与留声短片同源「350gsm 实体相纸底板切面厚棱 + 双皮肤微倒角 + 整卡裁切收口」
 * 纯 Kotlin 工业材质样式快照（零 Android 依赖，100% JVM 可单测）。
 */
internal data class EditorialPrintStockStyle(
    val paperGradientStartHex: String,
    val paperGradientStartArgb: Int,
    val paperGradientEndHex: String,
    val paperGradientEndArgb: Int,
    val printCardBevelWidthPx: Float,
    val printCardTopLeftBevelHex: String,
    val printCardTopLeftBevelAlpha: Float,
    val printCardTopLeftBevelArgb: Int,
    val printCardBottomRightBevelHex: String,
    val printCardBottomRightBevelAlpha: Float,
    val printCardBottomRightBevelArgb: Int,
    val paperStockEdgeHeightPx: Float,
    val paperStockEdgeHex: String,
    val paperStockEdgeArgb: Int,
    val cardOuterBevelWidthPx: Float,
    val cardOuterTopLeftBevelHex: String,
    val cardOuterTopLeftBevelAlpha: Float,
    val cardOuterTopLeftBevelArgb: Int,
    val cardOuterBottomRightBevelHex: String,
    val cardOuterBottomRightBevelAlpha: Float,
    val cardOuterBottomRightBevelArgb: Int,
)

/**
 * Round 86 3:4 双面编辑部晒图卡及同源留声短片「350gsm 实体相纸切面厚棱与双皮肤微倒角」纯 Kotlin 工业材质契约
 * （零 Android 运行时依赖，100% JVM 可单测）：
 * 1. 相纸卡底板 `printCardRect` 纸面微弧对角受光线性渐变：
 *    - `WARM_COTTON`：`#FFFDF9 → #F7F2E8`
 *    - `DARKROOM_VINYL`：`#F7F3EB → #EBE4D7`
 * 2. 相纸卡外沿 `2.0px` 四边零重叠微倒角（顶/左受光、底/右压暗，四角互不叠压）：
 *    - `WARM_COTTON`：顶/左 `#FFFFFF @ 0.72f`、底/右 `#8C745A @ 0.24f`
 *    - `DARKROOM_VINYL`：顶/左 `#FFFDF8 @ 0.55f`、底/右 `#2C221A @ 0.36f`
 * 3. 相纸卡底沿 `2.5px` 实体纸芯切面厚棱（Paper Stock Edge）：
 *    - `WARM_COTTON`：`#DFD3C1`
 *    - `DARKROOM_VINYL`：`#C9BFA9`
 * 4. 1080×1440 整卡最外沿 `2.0px` 四边零重叠精印裁切微倒角收口（静态 3:4 晒图卡与留声短片 MP4 全链路自动继承）：
 *    - `WARM_COTTON`：顶/左 `#FFFFFF @ 0.42f`、底/右 `#5C4834 @ 0.14f`
 *    - `DARKROOM_VINYL`：顶/左 `#E8D4B0 @ 0.16f`、底/右 `#000000 @ 0.38f`
 */
internal object EditorialPrintStockSpec {

    /** 相纸卡外沿微倒角线宽（1080×1440 画布 px）。 */
    const val PRINT_CARD_BEVEL_WIDTH_PX: Float = 2.0f

    /** 相纸卡底沿实体纸芯切面厚棱高度（1080×1440 画布 px）。 */
    const val PAPER_STOCK_EDGE_HEIGHT_PX: Float = 2.5f

    /** 3:4 整卡最外沿精印裁切微倒角线宽（1080×1440 画布 px）。 */
    const val CARD_OUTER_BEVEL_WIDTH_PX: Float = 2.0f

    /** 纸芯切面厚棱紧贴 `printCardRect.bottom` 内外衔接处的内侧咬合深度（px）。 */
    const val PAPER_STOCK_EDGE_INNER_OVERLAP_PX: Float = 0.5f

    /** 纸芯切面厚棱左右收进边距（贴合 `printCardRect` 4px 圆角不外探）。 */
    const val PAPER_STOCK_EDGE_HORIZONTAL_INSET_PX: Float = 1.5f

    // --- 暖棉纸（WARM_COTTON）色板与透明度 ---
    const val WARM_COTTON_PAPER_GRADIENT_START_HEX: String = "#FFFDF9"
    const val WARM_COTTON_PAPER_GRADIENT_END_HEX: String = "#F7F2E8"
    const val WARM_COTTON_PRINT_TOP_LEFT_BEVEL_HEX: String = "#FFFFFF"
    const val WARM_COTTON_PRINT_TOP_LEFT_BEVEL_ALPHA: Float = 0.72f
    const val WARM_COTTON_PRINT_BOTTOM_RIGHT_BEVEL_HEX: String = "#8C745A"
    const val WARM_COTTON_PRINT_BOTTOM_RIGHT_BEVEL_ALPHA: Float = 0.24f
    const val WARM_COTTON_PAPER_STOCK_EDGE_HEX: String = "#DFD3C1"
    const val WARM_COTTON_CARD_OUTER_TOP_LEFT_BEVEL_HEX: String = "#FFFFFF"
    const val WARM_COTTON_CARD_OUTER_TOP_LEFT_BEVEL_ALPHA: Float = 0.42f
    const val WARM_COTTON_CARD_OUTER_BOTTOM_RIGHT_BEVEL_HEX: String = "#5C4834"
    const val WARM_COTTON_CARD_OUTER_BOTTOM_RIGHT_BEVEL_ALPHA: Float = 0.14f

    // --- 暗房黑胶（DARKROOM_VINYL）色板与透明度 ---
    const val DARKROOM_VINYL_PAPER_GRADIENT_START_HEX: String = "#F7F3EB"
    const val DARKROOM_VINYL_PAPER_GRADIENT_END_HEX: String = "#EBE4D7"
    const val DARKROOM_VINYL_PRINT_TOP_LEFT_BEVEL_HEX: String = "#FFFDF8"
    const val DARKROOM_VINYL_PRINT_TOP_LEFT_BEVEL_ALPHA: Float = 0.55f
    const val DARKROOM_VINYL_PRINT_BOTTOM_RIGHT_BEVEL_HEX: String = "#2C221A"
    const val DARKROOM_VINYL_PRINT_BOTTOM_RIGHT_BEVEL_ALPHA: Float = 0.36f
    const val DARKROOM_VINYL_PAPER_STOCK_EDGE_HEX: String = "#C9BFA9"
    const val DARKROOM_VINYL_CARD_OUTER_TOP_LEFT_BEVEL_HEX: String = "#E8D4B0"
    const val DARKROOM_VINYL_CARD_OUTER_TOP_LEFT_BEVEL_ALPHA: Float = 0.16f
    const val DARKROOM_VINYL_CARD_OUTER_BOTTOM_RIGHT_BEVEL_HEX: String = "#000000"
    const val DARKROOM_VINYL_CARD_OUTER_BOTTOM_RIGHT_BEVEL_ALPHA: Float = 0.38f

    private fun composeArgb(alpha: Float, r: Int, g: Int, b: Int): Int {
        val aByte = (alpha.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        return (aByte shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)
    }

    private fun opaqueArgb(r: Int, g: Int, b: Int): Int {
        return (0xFF shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)
    }

    /** 解析双皮肤对应的 350gsm 实体相纸切面厚棱、外沿微倒角与整卡裁切收口完整工业材质契约。 */
    fun resolveStyle(style: ShareCardStyle): EditorialPrintStockStyle {
        val isDarkroom = style == ShareCardStyle.DARKROOM_VINYL
        return if (isDarkroom) {
            EditorialPrintStockStyle(
                paperGradientStartHex = DARKROOM_VINYL_PAPER_GRADIENT_START_HEX,
                paperGradientStartArgb = opaqueArgb(0xF7, 0xF3, 0xEB),
                paperGradientEndHex = DARKROOM_VINYL_PAPER_GRADIENT_END_HEX,
                paperGradientEndArgb = opaqueArgb(0xEB, 0xE4, 0xD7),
                printCardBevelWidthPx = PRINT_CARD_BEVEL_WIDTH_PX,
                printCardTopLeftBevelHex = DARKROOM_VINYL_PRINT_TOP_LEFT_BEVEL_HEX,
                printCardTopLeftBevelAlpha = DARKROOM_VINYL_PRINT_TOP_LEFT_BEVEL_ALPHA,
                printCardTopLeftBevelArgb = composeArgb(DARKROOM_VINYL_PRINT_TOP_LEFT_BEVEL_ALPHA, 0xFF, 0xFD, 0xF8),
                printCardBottomRightBevelHex = DARKROOM_VINYL_PRINT_BOTTOM_RIGHT_BEVEL_HEX,
                printCardBottomRightBevelAlpha = DARKROOM_VINYL_PRINT_BOTTOM_RIGHT_BEVEL_ALPHA,
                printCardBottomRightBevelArgb = composeArgb(DARKROOM_VINYL_PRINT_BOTTOM_RIGHT_BEVEL_ALPHA, 0x2C, 0x22, 0x1A),
                paperStockEdgeHeightPx = PAPER_STOCK_EDGE_HEIGHT_PX,
                paperStockEdgeHex = DARKROOM_VINYL_PAPER_STOCK_EDGE_HEX,
                paperStockEdgeArgb = opaqueArgb(0xC9, 0xBF, 0xA9),
                cardOuterBevelWidthPx = CARD_OUTER_BEVEL_WIDTH_PX,
                cardOuterTopLeftBevelHex = DARKROOM_VINYL_CARD_OUTER_TOP_LEFT_BEVEL_HEX,
                cardOuterTopLeftBevelAlpha = DARKROOM_VINYL_CARD_OUTER_TOP_LEFT_BEVEL_ALPHA,
                cardOuterTopLeftBevelArgb = composeArgb(DARKROOM_VINYL_CARD_OUTER_TOP_LEFT_BEVEL_ALPHA, 0xE8, 0xD4, 0xB0),
                cardOuterBottomRightBevelHex = DARKROOM_VINYL_CARD_OUTER_BOTTOM_RIGHT_BEVEL_HEX,
                cardOuterBottomRightBevelAlpha = DARKROOM_VINYL_CARD_OUTER_BOTTOM_RIGHT_BEVEL_ALPHA,
                cardOuterBottomRightBevelArgb = composeArgb(DARKROOM_VINYL_CARD_OUTER_BOTTOM_RIGHT_BEVEL_ALPHA, 0x00, 0x00, 0x00),
            )
        } else {
            EditorialPrintStockStyle(
                paperGradientStartHex = WARM_COTTON_PAPER_GRADIENT_START_HEX,
                paperGradientStartArgb = opaqueArgb(0xFF, 0xFD, 0xF9),
                paperGradientEndHex = WARM_COTTON_PAPER_GRADIENT_END_HEX,
                paperGradientEndArgb = opaqueArgb(0xF7, 0xF2, 0xE8),
                printCardBevelWidthPx = PRINT_CARD_BEVEL_WIDTH_PX,
                printCardTopLeftBevelHex = WARM_COTTON_PRINT_TOP_LEFT_BEVEL_HEX,
                printCardTopLeftBevelAlpha = WARM_COTTON_PRINT_TOP_LEFT_BEVEL_ALPHA,
                printCardTopLeftBevelArgb = composeArgb(WARM_COTTON_PRINT_TOP_LEFT_BEVEL_ALPHA, 0xFF, 0xFF, 0xFF),
                printCardBottomRightBevelHex = WARM_COTTON_PRINT_BOTTOM_RIGHT_BEVEL_HEX,
                printCardBottomRightBevelAlpha = WARM_COTTON_PRINT_BOTTOM_RIGHT_BEVEL_ALPHA,
                printCardBottomRightBevelArgb = composeArgb(WARM_COTTON_PRINT_BOTTOM_RIGHT_BEVEL_ALPHA, 0x8C, 0x74, 0x5A),
                paperStockEdgeHeightPx = PAPER_STOCK_EDGE_HEIGHT_PX,
                paperStockEdgeHex = WARM_COTTON_PAPER_STOCK_EDGE_HEX,
                paperStockEdgeArgb = opaqueArgb(0xDF, 0xD3, 0xC1),
                cardOuterBevelWidthPx = CARD_OUTER_BEVEL_WIDTH_PX,
                cardOuterTopLeftBevelHex = WARM_COTTON_CARD_OUTER_TOP_LEFT_BEVEL_HEX,
                cardOuterTopLeftBevelAlpha = WARM_COTTON_CARD_OUTER_TOP_LEFT_BEVEL_ALPHA,
                cardOuterTopLeftBevelArgb = composeArgb(WARM_COTTON_CARD_OUTER_TOP_LEFT_BEVEL_ALPHA, 0xFF, 0xFF, 0xFF),
                cardOuterBottomRightBevelHex = WARM_COTTON_CARD_OUTER_BOTTOM_RIGHT_BEVEL_HEX,
                cardOuterBottomRightBevelAlpha = WARM_COTTON_CARD_OUTER_BOTTOM_RIGHT_BEVEL_ALPHA,
                cardOuterBottomRightBevelArgb = composeArgb(WARM_COTTON_CARD_OUTER_BOTTOM_RIGHT_BEVEL_ALPHA, 0x5C, 0x48, 0x34),
            )
        }
    }

    /**
     * 计算矩形四边严格零重叠微倒角几何区域：
     * - 顶边 `[left, top, right, top + b]` 与底边 `[left, bottom - b, right, bottom]` 覆盖全宽；
     * - 左边 `[left, top + b, left + b, bottom - b]` 与右边 `[right - b, top + b, right, bottom - b]`
     *   严格退让 `b`，保证四角零重叠叠加且整圈外沿无缝闭环；
     * - 非有限值或退化矩形自动安全夹紧返回零面积边界，绝不产出 NaN 或翻转坐标。
     */
    fun computeZeroOverlapBevelEdges(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        bevelWidthPx: Float,
    ): EditorialZeroOverlapBevelEdges {
        if (!left.isFinite() || !top.isFinite() || !right.isFinite() || !bottom.isFinite() || !bevelWidthPx.isFinite()) {
            val empty = EditorialRectBounds(0f, 0f, 0f, 0f)
            return EditorialZeroOverlapBevelEdges(empty, empty, empty, empty, 0f)
        }
        val width = (right - left).coerceAtLeast(0f)
        val height = (bottom - top).coerceAtLeast(0f)
        val maxBevel = minOf(width, height) * 0.25f
        val b = bevelWidthPx.coerceIn(0f, maxBevel)
        if (b <= 0f) {
            val empty = EditorialRectBounds(left, top, left, top)
            return EditorialZeroOverlapBevelEdges(empty, empty, empty, empty, 0f)
        }
        return EditorialZeroOverlapBevelEdges(
            topEdge = EditorialRectBounds(left, top, right, top + b),
            leftEdge = EditorialRectBounds(left, top + b, left + b, bottom - b),
            bottomEdge = EditorialRectBounds(left, bottom - b, right, bottom),
            rightEdge = EditorialRectBounds(right - b, top + b, right, bottom - b),
            effectiveBevelWidthPx = b,
        )
    }

    /**
     * 计算紧贴 `printCardRect.bottom` 内外衔接处的 `2.5px` 实体纸芯切面厚棱几何边界：
     * - 纵向跨接 `[cardBottom - 0.5px, cardBottom + 2.0px]`（总高恒定 `2.5px`）；
     * - 横向左右各内收 `1.5px` 以贴合 `printCardRect` 的 4px 圆角收口。
     */
    fun computePaperStockEdgeBounds(
        cardLeft: Float,
        cardRight: Float,
        cardBottom: Float,
        edgeHeightPx: Float = PAPER_STOCK_EDGE_HEIGHT_PX,
        innerOverlapPx: Float = PAPER_STOCK_EDGE_INNER_OVERLAP_PX,
        horizontalInsetPx: Float = PAPER_STOCK_EDGE_HORIZONTAL_INSET_PX,
    ): EditorialRectBounds {
        if (!cardLeft.isFinite() || !cardRight.isFinite() || !cardBottom.isFinite() ||
            !edgeHeightPx.isFinite() || !innerOverlapPx.isFinite() || !horizontalInsetPx.isFinite()
        ) {
            return EditorialRectBounds(0f, 0f, 0f, 0f)
        }
        val safeHeight = edgeHeightPx.coerceAtLeast(0f)
        val width = (cardRight - cardLeft).coerceAtLeast(0f)
        val safeInset = horizontalInsetPx.coerceIn(0f, width * 0.5f)
        val safeInner = innerOverlapPx.coerceIn(0f, safeHeight)
        val edgeLeft = cardLeft + safeInset
        val edgeRight = (cardRight - safeInset).coerceAtLeast(edgeLeft)
        val edgeTop = cardBottom - safeInner
        val edgeBottom = edgeTop + safeHeight
        return EditorialRectBounds(
            left = edgeLeft,
            top = edgeTop,
            right = edgeRight,
            bottom = edgeBottom,
        )
    }
}

/**
 * 出版级画册装裱明信片离线高分渲染器（Leica FOTOS / Halide Mark II / Glass / MUBI 质感）：
 * - 全程运行于 [Dispatchers.Default]，关键节点均执行 `coroutineContext.ensureActive()` 与 [runSuspendCatching]，保持协程取消安全；
 * - 防 OOM：先 `inJustDecodeBounds = true` 读取尺寸，按 [EditorialShareCardContract.computeInSampleSize] 精确降采样解码原图，
 *   并在严格 `try / finally { bitmap.recycle() }` 中确定性回收所有中间及画布 `Bitmap`；
 * - 原子落盘至 `cacheDir/shared_cards/`（先写 `.tmp` 再 `renameTo`），并自动修剪过期缓存仅保留最近 12 张，
 *   随后通过既有 `FileProvider` 安全生成 `content://` 分享 URI。
 */
object EditorialShareCardRenderer {

    /** 小红书 3:4 暖棉纸双面编辑感晒图卡标准输出尺寸（1080 × 1440）。 */
    const val SHARE_CARD_3X4_WIDTH_PX: Int = 1080
    const val SHARE_CARD_3X4_HEIGHT_PX: Int = 1440

    /** 有故事文本时的胶片照片卡下沿（px）。 */
    internal const val STORY_CARD_BOTTOM_Y: Float = 908f

    /** 无故事照片自适应「徕卡画幅」时的胶片照片卡下沿（px）。 */
    internal const val STORYLESS_LEICA_CARD_BOTTOM_Y: Float = 1120f

    /** 暖棉纸风格内嵌照片外围相纸底色（保持原有 #FDFBF7 原貌不变）。 */
    internal const val WARM_COTTON_PHOTO_FRAME_PAPER_HEX: String = "#FDFBF7"
    internal const val WARM_COTTON_PHOTO_FRAME_PAPER_ARGB: Int = 0xFFFDFBF7.toInt()

    /** 暗房黑胶风格内嵌照片外围暖象牙相纸底色（#F4EFE6），消除深炭黑胶底纸上的刺眼冷白反差。 */
    internal const val DARKROOM_VINYL_PHOTO_FRAME_IVORY_HEX: String = "#F4EFE6"
    internal const val DARKROOM_VINYL_PHOTO_FRAME_IVORY_ARGB: Int = 0xFFF4EFE6.toInt()

    /** 解析 3:4 双面晒图卡内嵌照片外围相纸框底色 ARGB（暗房黑胶统一落于暖象牙 `#F4EFE6`）。 */
    internal fun resolvePhotoFramePaperArgb(style: ShareCardStyle): Int {
        return if (style == ShareCardStyle.DARKROOM_VINYL) {
            DARKROOM_VINYL_PHOTO_FRAME_IVORY_ARGB
        } else {
            WARM_COTTON_PHOTO_FRAME_PAPER_ARGB
        }
    }

    /** 3:4 双面晒图卡纵向排版几何快照（纯数值模型，供渲染与单测共用验证无重叠）。 */
    internal data class DoubleSidedCardVerticalMetrics(
        val isStoryless: Boolean,
        val cardTopY: Float,
        val cardBottomY: Float,
        val exifBaselineY: Float,
        val dividerY: Float,
        val eyebrowBaselineY: Float,
        val footerRuleY: Float,
        val cassetteStripTopY: Float,
        val footerBaselineY: Float,
    )

    /**
     * 依据是否存在有效故事文本解析 3:4 双面晒图卡纵向坐标：
     * - 有故事时保持原版 `cardBottom = 908f`、`dividerY = 958f`、`eyebrowBaselineY = 1004f` 优雅刊物比例；
     * - 无故事（`story.isNullOrBlank()` 或净化后为空）时，顺延照片画幅下沿至 `cardBottom = 1120f`，
     *   保持四周留白、EXIF 微标、日期/地点、`NO.%02d`、`SIDE A` 卡带条与 `— 像诉` 落款互不重叠且不裁切。
     */
    internal fun resolveDoubleSidedCardVerticalMetrics(story: String?): DoubleSidedCardVerticalMetrics {
        val cleanStory = EditorialShareCardContract.sanitizeShareCardTitle(story)
        val isStoryless = story.isNullOrBlank() || cleanStory.isEmpty()
        val cardTopY = 74f
        val cardBottomY = if (isStoryless) STORYLESS_LEICA_CARD_BOTTOM_Y else STORY_CARD_BOTTOM_Y
        val exifBaselineY = cardBottomY + 42f
        val dividerY = cardBottomY + 50f
        val eyebrowBaselineY = dividerY + 46f
        val footerBaselineY = 1358f
        val footerRuleY = footerBaselineY - 82f
        val cassetteStripTopY = footerBaselineY - 58f
        return DoubleSidedCardVerticalMetrics(
            isStoryless = isStoryless,
            cardTopY = cardTopY,
            cardBottomY = cardBottomY,
            exifBaselineY = exifBaselineY,
            dividerY = dividerY,
            eyebrowBaselineY = eyebrowBaselineY,
            footerRuleY = footerRuleY,
            cassetteStripTopY = cassetteStripTopY,
            footerBaselineY = footerBaselineY,
        )
    }

    /**
     * 格式化暗房黑胶风格「EXIF 摄影志微标」单行光学参数摘要（如 `35mm · f/1.8 · 1/250s · ISO 100`）：
     * - 仅收录真实清洗后的光学参数（焦段、光圈、快门、ISO），绝不回退分辨率、绝不伪造占位；
     * - 无任何有效拍摄参数时返回 `null` 优雅省略。
     */
    fun formatDarkroomExifBadge(exifSnapshot: PhotoExifSnapshot?): String? {
        if (exifSnapshot == null) return null
        val focal = PhotoExifContract.sanitizeColophonFocalLength(exifSnapshot.focalLengthMm)
        val parts = listOfNotNull(
            focal,
            sanitizeDarkroomExifToken(exifSnapshot.aperture),
            sanitizeDarkroomExifToken(exifSnapshot.shutterSpeed),
            sanitizeDarkroomExifToken(exifSnapshot.iso),
        )
        return parts.takeIf { it.isNotEmpty() }?.joinToString(PhotoExifContract.SUMMARY_SEPARATOR)
    }

    /** 无语音纯照片晒图卡底栏左侧无 EXIF 时的回落摄影志微标文案。 */
    internal const val SHARE_CARD_FOOTER_ARCHIVE_FALLBACK: String = "XIANGSU · ARCHIVE"

    /**
     * 格式化底栏左侧紧凑 EXIF 摄影志微标（最多取前 2 项真实光学参数，如 `35mm · f/1.8`），
     * 绝不回退分辨率、绝不伪造占位；无有效光学参数时返回 `null`。
     */
    internal fun formatCompactFooterExifSummary(exifSnapshot: PhotoExifSnapshot?): String? {
        if (exifSnapshot == null) return null
        val focal = PhotoExifContract.sanitizeColophonFocalLength(exifSnapshot.focalLengthMm)
        val parts = listOfNotNull(
            focal,
            sanitizeDarkroomExifToken(exifSnapshot.aperture),
            sanitizeDarkroomExifToken(exifSnapshot.shutterSpeed),
            sanitizeDarkroomExifToken(exifSnapshot.iso),
        ).take(2)
        return parts.takeIf { it.isNotEmpty() }?.joinToString(PhotoExifContract.SUMMARY_SEPARATOR)
    }

    /**
     * 解析晒图卡底栏左侧文案：
     * - 有语音留声（`hasVoiceMemo == true`）时由左侧 `SIDE A` 迷你卡带条占据，返回 `null`；
     * - 无语音纯照片（`hasVoiceMemo == false`）时，优先返回清洗后的紧凑 EXIF 摘要（如 `35mm · f/1.8`），
     *   若无有效 EXIF 则回落为 `"XIANGSU · ARCHIVE"`，与底栏右侧 `"— 像诉"` 形成对称画册底栏收口。
     */
    fun resolveShareCardFooterLeftText(
        hasVoiceMemo: Boolean,
        exifSummary: String?,
    ): String? {
        if (hasVoiceMemo) return null
        val cleaned = exifSummary?.trim()?.takeIf { it.isNotEmpty() }
        return cleaned ?: SHARE_CARD_FOOTER_ARCHIVE_FALLBACK
    }

    private fun sanitizeDarkroomExifToken(raw: String?): String? {
        val cleaned = raw?.trim()?.trim('·')?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val lower = cleaned.lowercase(java.util.Locale.US)
        if (lower == "null" || lower == "none" || lower == "unknown" || lower.contains("nan") || lower.contains("infinity")) {
            return null
        }
        return cleaned
    }

    /** 3:4 晒图卡内存缓存上限（保留最近 4 张，兼顾秒开体验与低内存占用）。 */
    internal const val MAX_MEMORY_CACHE_ENTRIES: Int = 4

    /**
     * 3:4 双面晒图卡缓存键：按 `(recordId, style, cardIndex, photoPath, storyHash, location, hasVoiceMemo, voiceDurationMs)` 键控，
     * 风格、编号或内容任一字段变动时自动失效并重新渲染。
     */
    internal data class ShareCardCacheKey(
        val recordId: String,
        val style: ShareCardStyle,
        val cardIndex: Int,
        val photoPath: String,
        val storyHash: Int,
        val location: String,
        val hasVoiceMemo: Boolean,
        val voiceDurationMs: Long,
    )

    private data class CachedShareCardEntry(
        val bitmap: Bitmap,
        var cachedFile: File? = null,
    )

    private val memoryCacheLock = Any()
    private val memoryCache = object : LinkedHashMap<ShareCardCacheKey, CachedShareCardEntry>(
        MAX_MEMORY_CACHE_ENTRIES + 1,
        0.75f,
        true,
    ) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<ShareCardCacheKey, CachedShareCardEntry>?): Boolean {
            return size > MAX_MEMORY_CACHE_ENTRIES
        }
    }

    internal fun buildCacheKey(
        recordId: String,
        photoPath: String,
        story: String?,
        location: String?,
        hasVoiceMemo: Boolean,
        voiceDurationMs: Long,
        style: ShareCardStyle = ShareCardStyle.WARM_COTTON,
        cardIndex: Int = 1,
    ): ShareCardCacheKey {
        val normalizedStory = story?.trim().orEmpty()
        val normalizedLocation = location?.trim().orEmpty()
        return ShareCardCacheKey(
            recordId = recordId,
            style = style,
            cardIndex = cardIndex.coerceAtLeast(1),
            photoPath = photoPath,
            storyHash = normalizedStory.hashCode(),
            location = normalizedLocation,
            hasVoiceMemo = hasVoiceMemo,
            voiceDurationMs = voiceDurationMs.coerceAtLeast(0L),
        )
    }

    /** 格式化等宽复古明信片序号（如 `NO.01`）。 */
    fun formatPostcardIndexNumber(cardIndex: Int): String {
        return java.util.Locale.US.let { locale ->
            String.format(locale, "NO.%02d", cardIndex.coerceAtLeast(1))
        }
    }

    /** 同步探测 4-entry LRU 内存缓存，命中时实现 0ms 瞬开预览与双风格瞬切。 */
    fun peekCachedShareCardBitmap(
        recordId: String,
        photoPath: String,
        title: String?,
        location: String? = null,
        hasVoiceMemo: Boolean = false,
        voiceDurationMs: Long = 0L,
        style: ShareCardStyle = ShareCardStyle.WARM_COTTON,
        cardIndex: Int = 1,
    ): Bitmap? {
        val cacheKey = buildCacheKey(
            recordId = recordId,
            photoPath = photoPath,
            story = title,
            location = location,
            hasVoiceMemo = hasVoiceMemo,
            voiceDurationMs = voiceDurationMs,
            style = style,
            cardIndex = cardIndex,
        )
        return synchronized(memoryCacheLock) {
            memoryCache[cacheKey]?.bitmap?.takeIf { !it.isRecycled }
        }
    }

    internal fun clearMemoryCache() {
        synchronized(memoryCacheLock) {
            memoryCache.clear()
        }
    }

    internal fun memoryCacheSize(): Int = synchronized(memoryCacheLock) { memoryCache.size }

    /**
     * 格式化晒图卡复古卡带缩略时长条文案（如 `SIDE A · 00:14`，无时长时优雅回退 `SIDE A · 留声`）。
     */
    fun formatCassetteShareDuration(voiceDurationMs: Long): String {
        if (voiceDurationMs <= 0L) return "SIDE A · 留声"
        val totalSec = (voiceDurationMs / 1000L).coerceAtLeast(1L)
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        return "SIDE A · %02d:%02d".format(mins, secs)
    }

    /**
     * 格式化 3:4 晒图卡微缩 PBR 磁带条观察窗内的等宽 `tnum` 时长（如 `00:14`，无时长时优雅回退 `留声`）。
     */
    fun formatMiniCassetteDuration(voiceDurationMs: Long): String {
        if (voiceDurationMs <= 0L) return "留声"
        val totalSec = (voiceDurationMs / 1000L).coerceAtLeast(1L)
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        return "%02d:%02d".format(java.util.Locale.US, mins, secs)
    }

    /**
     * 格式化留声短片逐帧递增的等宽 `tnum` 播放读数（如 `00:00` -> `00:01` -> `00:14`）。
     */
    fun formatMiniCassetteElapsed(elapsedMs: Long): String {
        val safeMs = elapsedMs.coerceAtLeast(0L)
        val totalSec = safeMs / 1000L
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        return "%02d:%02d".format(java.util.Locale.US, mins, secs)
    }

    /**
     * 留声短片逐帧导出期间复用的微缩磁带 PBR 贴图与字体缓存，避免每帧重复解码资源，
     * 导出结束或取消时通过 [close] 确定性回收全部临时 Bitmap（零 OOM）。
     */
    class DynamicCassetteBitmapCache internal constructor(
        internal val shellBitmap: Bitmap?,
        internal val reelBitmap: Bitmap?,
        internal val glassBitmap: Bitmap?,
        internal val monoTypeface: Typeface,
    ) : AutoCloseable {
        override fun close() {
            shellBitmap?.let { if (!it.isRecycled) it.recycle() }
            reelBitmap?.let { if (!it.isRecycled) it.recycle() }
            glassBitmap?.let { if (!it.isRecycled) it.recycle() }
        }

        companion object {
            fun open(context: Context): DynamicCassetteBitmapCache {
                val res = context.resources
                val shell = runCatching {
                    BitmapFactory.decodeResource(res, R.drawable.pbr_cassette_strip_shell)
                }.getOrNull()
                val reel = runCatching {
                    BitmapFactory.decodeResource(res, R.drawable.pbr_cassette_micro_reel)
                }.getOrNull()
                val glass = runCatching {
                    BitmapFactory.decodeResource(res, R.drawable.pbr_cassette_strip_glass)
                }.getOrNull()
                val mono = loadTypefaceOrFallback(context, R.font.jetbrains_mono, Typeface.MONOSPACE)
                return DynamicCassetteBitmapCache(
                    shellBitmap = shell,
                    reelBitmap = reel,
                    glassBitmap = glass,
                    monoTypeface = mono,
                )
            }
        }
    }

    /**
     * 预渲染好的 3:4 晒图卡静态底图（含底纸、照片、EXIF、日期地点、手写正文、分隔线与「— 像诉」落款，不含动态磁带条）：
     * 供留声短片逐帧导出时高频复用，单帧只需重绘底部微缩磁带条区域。
     */
    class ShareCardDynamicFrameBase internal constructor(
        val baseBitmap: Bitmap,
        val cassetteStripRect: RectF,
        val isDarkroom: Boolean,
        val voiceDurationMs: Long,
        val hasCassetteStrip: Boolean,
    ) : AutoCloseable {
        override fun close() {
            if (!baseBitmap.isRecycled) {
                baseBitmap.recycle()
            }
        }
    }

    private const val LINE_START_FORBIDDEN_PUNCTUATION: String = "，。！？；：、…—·」』》〉）】”’,.!?;:)]}"
    private const val LINE_END_FORBIDDEN_PUNCTUATION: String = "「『《〈（【“‘([{"

    private fun isPunctuationOrWhitespace(ch: Char): Boolean {
        if (ch.isWhitespace()) return true
        return when (Character.getType(ch)) {
            Character.CONNECTOR_PUNCTUATION.toInt(),
            Character.DASH_PUNCTUATION.toInt(),
            Character.START_PUNCTUATION.toInt(),
            Character.END_PUNCTUATION.toInt(),
            Character.INITIAL_QUOTE_PUNCTUATION.toInt(),
            Character.FINAL_QUOTE_PUNCTUATION.toInt(),
            Character.OTHER_PUNCTUATION.toInt() -> true
            else -> ch in LINE_START_FORBIDDEN_PUNCTUATION || ch in LINE_END_FORBIDDEN_PUNCTUATION
        }
    }

    internal fun countEffectiveCharacters(line: String): Int {
        var count = 0
        for (ch in line) {
            if (!isPunctuationOrWhitespace(ch)) count++
        }
        return count
    }

    /**
     * 中文多行折行轻量「末行孤字回避」排版算法：
     * - 先按最大行宽逐字贪心折行（遵守常见行首标点禁则）；
     * - 当折行结果 `>= 2` 行且不超过 [maxLines]，且末行去除标点后的有效字符数 `<= 2` 时，
     *   优先从上一行末尾向末行借调 1~2 个有效字符（同时保证不超过 [maxWidth] 与 [maxLines]），
     *   避免在任意字数下出现 1~2 字孤字；
     * - 当原文超过 [maxLines] 行时保持原文，交由 `StaticLayout` 统一执行省略号截断。
     */
    internal fun wrapTextAvoidingOrphan(
        text: String,
        maxWidth: Float,
        maxLines: Int = 3,
        measureWidth: (String) -> Float,
    ): String {
        if (text.isBlank() || maxWidth <= 0f || maxLines <= 1) return text
        if (measureWidth(text) <= maxWidth && !text.contains('\n')) return text

        val paragraphs = text.split('\n')
        val allLines = mutableListOf<String>()
        for (paragraph in paragraphs) {
            if (paragraph.isEmpty()) {
                allLines.add("")
                continue
            }
            var current = StringBuilder()
            for (ch in paragraph) {
                val candidate = current.toString() + ch
                if (current.isNotEmpty() && measureWidth(candidate) > maxWidth) {
                    if (ch in LINE_START_FORBIDDEN_PUNCTUATION && current.length >= 2) {
                        val moved = current[current.length - 1]
                        current.deleteCharAt(current.length - 1)
                        allLines.add(current.toString())
                        current = StringBuilder().append(moved).append(ch)
                    } else {
                        allLines.add(current.toString())
                        current = StringBuilder().append(ch)
                    }
                } else {
                    current.append(ch)
                }
            }
            if (current.isNotEmpty()) {
                allLines.add(current.toString())
            }
        }

        if (allLines.size < 2 || allLines.size > maxLines) {
            return text
        }

        val lastIdx = allLines.lastIndex
        val prevLine = allLines[lastIdx - 1]
        val lastLine = allLines[lastIdx]
        val lastEffective = countEffectiveCharacters(lastLine)
        if (lastEffective > 2) {
            return allLines.joinToString("\n")
        }

        val prevEffective = countEffectiveCharacters(prevLine)
        if (prevEffective <= 4) {
            return allLines.joinToString("\n")
        }

        var bestPrev = prevLine
        var bestLast = lastLine
        var bestLastEffective = lastEffective

        val maxBorrow = (prevLine.length - 2).coerceAtMost(4)
        for (borrow in 1..maxBorrow) {
            val candidatePrev = prevLine.substring(0, prevLine.length - borrow)
            val borrowed = prevLine.substring(prevLine.length - borrow)
            val candidateLast = borrowed + lastLine

            if (candidatePrev.isEmpty()) continue
            if (candidatePrev.last() in LINE_END_FORBIDDEN_PUNCTUATION) continue
            if (candidateLast.first() in LINE_START_FORBIDDEN_PUNCTUATION) continue
            if (countEffectiveCharacters(candidatePrev) < 3) continue
            if (measureWidth(candidateLast) > maxWidth) break

            val candidateEffective = countEffectiveCharacters(candidateLast)
            if (candidateEffective > bestLastEffective) {
                bestPrev = candidatePrev
                bestLast = candidateLast
                bestLastEffective = candidateEffective
                if (bestLastEffective >= 3) break
            }
        }

        allLines[lastIdx - 1] = bestPrev
        allLines[lastIdx] = bestLast
        return allLines.joinToString("\n")
    }

    /**
     * 在 [Dispatchers.Default] 上异步渲染并缓存小红书 3:4（1080×1440）双面编辑感晒图卡 [Bitmap]：
     * - 命中轻量内存缓存时零重绘直接返回，保证晒图预览浮层与保存/分享秒开；
     * - 风格、序号、故事、地点、留声时长或源图变动时自动失效重绘。
     */
    suspend fun renderOrGetCachedShareCardBitmap(
        context: Context,
        photoPath: String,
        recordId: String,
        title: String?,
        timestampMillis: Long,
        exifSnapshot: PhotoExifSnapshot? = null,
        location: String? = null,
        hasVoiceMemo: Boolean = false,
        voiceDurationMs: Long = 0L,
        style: ShareCardStyle = ShareCardStyle.WARM_COTTON,
        cardIndex: Int = 1,
    ): Bitmap? = withContext(Dispatchers.Default) {
        coroutineContext.ensureActive()
        if (!PhotoPersistenceContract.isValidLocalImageFile(photoPath)) {
            return@withContext null
        }

        val cacheKey = buildCacheKey(
            recordId = recordId,
            photoPath = photoPath,
            story = title,
            location = location,
            hasVoiceMemo = hasVoiceMemo,
            voiceDurationMs = voiceDurationMs,
            style = style,
            cardIndex = cardIndex,
        )
        synchronized(memoryCacheLock) {
            val cached = memoryCache[cacheKey]
            if (cached != null && !cached.bitmap.isRecycled) {
                return@withContext cached.bitmap
            }
        }

        val appCtx = context.applicationContext
        val sourceFile = File(photoPath)
        try {
            runSuspendCatching {
                // 1. 零像素分配探测源图真实宽高与 EXIF 方向
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(sourceFile.absolutePath, bounds)
                val rawW = bounds.outWidth
                val rawH = bounds.outHeight
                if (rawW <= 0 || rawH <= 0) return@runSuspendCatching null

                val orientation = runCatching {
                    ExifInterface(sourceFile.absolutePath).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL,
                    )
                }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

                val (uprightW, uprightH) = MuseumFrameAspectContract.applyExifOrientationDimensions(
                    widthPx = rawW,
                    heightPx = rawH,
                    exifOrientation = orientation,
                )
                coroutineContext.ensureActive()

                // 2. 按照片内窗目标尺寸执行精确 2 次幂降采样解码并旋正（防 OOM）
                val reqPhotoW = 920
                val reqPhotoH = if (title.isNullOrBlank()) 1020 else 780
                val sampleSize = EditorialShareCardContract.computeInSampleSize(
                    srcWidthPx = uprightW,
                    srcHeightPx = uprightH,
                    reqWidthPx = reqPhotoW,
                    reqHeightPx = reqPhotoH,
                )
                coroutineContext.ensureActive()

                val decodedPhoto = decodeAndOrientSampledPhoto(
                    filePath = sourceFile.absolutePath,
                    sampleSize = sampleSize,
                    orientation = orientation,
                ) ?: return@runSuspendCatching null

                // 若调用方尚未注入 EXIF 快照，直接从本地原图读取真实拍摄参数（零占位伪造）
                val resolvedExifSnapshot = exifSnapshot
                    ?: PhotoStorage.readPhotoExifSnapshot(sourceFile.absolutePath)

                // 3. 离屏渲染 3:4（1080×1440）双面编辑感晒图卡，渲染完成后立即回收中间解码原图
                val cardBitmap = try {
                    renderDoubleSidedEditorialBitmap(
                        context = appCtx,
                        photoBitmap = decodedPhoto,
                        story = title,
                        location = location,
                        timestampMillis = timestampMillis,
                        hasVoiceMemo = hasVoiceMemo,
                        voiceDurationMs = voiceDurationMs,
                        exifSnapshot = resolvedExifSnapshot,
                        style = style,
                        cardIndex = cardIndex,
                    )
                } finally {
                    if (!decodedPhoto.isRecycled) decodedPhoto.recycle()
                }
                coroutineContext.ensureActive()

                synchronized(memoryCacheLock) {
                    memoryCache[cacheKey] = CachedShareCardEntry(bitmap = cardBitmap)
                }
                cardBitmap
            }.getOrNull()
        } catch (t: Throwable) {
            StructuredConcurrencyContract.rethrowIfCancellation(t)
            null
        }
    }

    /**
     * 离线渲染小红书 3:4（1080×1440）双面编辑感晒图卡并原子写入 `cacheDir/shared_cards/`，
     * 优先复用内存缓存中的成片 Bitmap 与已落盘文件，避免预览后再保存/分享时重复绘制。
     */
    suspend fun renderAndCacheShareCard(
        context: Context,
        photoPath: String,
        recordId: String,
        title: String?,
        timestampMillis: Long,
        frameStyle: MuseumFrameStyle,
        exifSnapshot: PhotoExifSnapshot? = null,
        photoDominantArgb: Int? = null,
        location: String? = null,
        hasVoiceMemo: Boolean = false,
        voiceDurationMs: Long = 0L,
        style: ShareCardStyle = ShareCardStyle.WARM_COTTON,
        cardIndex: Int = 1,
    ): File? = withContext(Dispatchers.Default) {
        coroutineContext.ensureActive()
        if (!PhotoPersistenceContract.isValidLocalImageFile(photoPath)) {
            return@withContext null
        }

        val cacheKey = buildCacheKey(
            recordId = recordId,
            photoPath = photoPath,
            story = title,
            location = location,
            hasVoiceMemo = hasVoiceMemo,
            voiceDurationMs = voiceDurationMs,
            style = style,
            cardIndex = cardIndex,
        )
        synchronized(memoryCacheLock) {
            val existingFile = memoryCache[cacheKey]?.cachedFile
            if (existingFile != null && existingFile.isFile && existingFile.length() > 0L) {
                return@withContext existingFile
            }
        }

        val appCtx = context.applicationContext
        var tempFile: File? = null

        try {
            val result = runSuspendCatching {
                val cardBitmap = renderOrGetCachedShareCardBitmap(
                    context = appCtx,
                    photoPath = photoPath,
                    recordId = recordId,
                    title = title,
                    timestampMillis = timestampMillis,
                    exifSnapshot = exifSnapshot,
                    location = location,
                    hasVoiceMemo = hasVoiceMemo,
                    voiceDurationMs = voiceDurationMs,
                    style = style,
                    cardIndex = cardIndex,
                ) ?: return@runSuspendCatching null

                coroutineContext.ensureActive()

                // 原子写入 cacheDir/shared_cards/ 并修剪旧缓存
                val cacheDir = PhotoStorage.sharedCardsCacheDir(appCtx)
                pruneStaleCardCache(cacheDir, maxKeep = EditorialShareCardContract.MAX_CACHED_SHARE_CARDS)
                val safeShortId = PhotoExportContract.sanitizeShortId(recordId)
                val fileName = "LifeCamera_Card_${safeShortId}_${UUID.randomUUID().toString().take(8)}.jpg"
                val targetFile = File(cacheDir, fileName)
                val workingTemp = File(cacheDir, "$fileName.tmp")
                tempFile = workingTemp

                val compressed = workingTemp.outputStream().use { out ->
                    cardBitmap.compress(
                        Bitmap.CompressFormat.JPEG,
                        EditorialShareCardContract.SHARE_CARD_JPEG_QUALITY,
                        out,
                    )
                }
                if (!compressed || !workingTemp.exists() || workingTemp.length() <= 0L) {
                    runCatching { workingTemp.delete() }
                    return@runSuspendCatching null
                }
                if (!workingTemp.renameTo(targetFile)) {
                    workingTemp.copyTo(targetFile, overwrite = true)
                    runCatching { workingTemp.delete() }
                }
                tempFile = null
                val validFile = targetFile.takeIf { it.exists() && it.length() > 0L }
                if (validFile != null) {
                    synchronized(memoryCacheLock) {
                        memoryCache[cacheKey]?.cachedFile = validFile
                    }
                }
                validFile
            }.getOrNull()

            if (result == null) {
                tempFile?.let { stale -> runCatching { if (stale.exists()) stale.delete() } }
            }
            result
        } catch (t: Throwable) {
            tempFile?.let { stale -> runCatching { if (stale.exists()) stale.delete() } }
            StructuredConcurrencyContract.rethrowIfCancellation(t)
            null
        }
    }

    /**
     * 离屏渲染小红书 3:4（1080×1440）双面编辑感晒图卡 Bitmap（支持 [ShareCardStyle.WARM_COTTON] 与 [ShareCardStyle.DARKROOM_VINYL] 双风格）：
     * - 上半部：带细白边与柔和接触影的胶片正面照片；
     * - 下半部：刊物级编辑区（日期/地点眉标 + 右侧等宽明信片序号 `NO.01`、用户故事摘录、1px 极细分隔线、
     *   有声时绘制复古卡带缩略时长条如 `SIDE A · 00:14`、右下角克制 `— 像诉` 衬线落款）。
     */
    fun renderDoubleSidedEditorialBitmap(
        context: Context,
        photoBitmap: Bitmap,
        story: String?,
        location: String?,
        timestampMillis: Long,
        hasVoiceMemo: Boolean,
        voiceDurationMs: Long = 0L,
        exifSnapshot: PhotoExifSnapshot? = null,
        style: ShareCardStyle = ShareCardStyle.WARM_COTTON,
        cardIndex: Int = 1,
    ): Bitmap {
        return renderFrame(
            context = context,
            photoBitmap = photoBitmap,
            story = story,
            location = location,
            timestampMillis = timestampMillis,
            hasVoiceMemo = hasVoiceMemo,
            voiceDurationMs = voiceDurationMs,
            exifSnapshot = exifSnapshot,
            style = style,
            cardIndex = cardIndex,
            reelAngleDeg = 0f,
            ledPulseAlpha = 1f,
            currentElapsedMs = null,
        )
    }

    /**
     * 渲染单帧带动态磁带参数的 3:4（1080×1440）双面编辑感晒图卡：
     * - 当 `reelAngleDeg = 0f`、`ledPulseAlpha = 1f`、`currentElapsedMs = null` 时，输出与静态 [renderDoubleSidedEditorialBitmap] 像素级完全一致；
     * - 支持左右双卷轴 `1.07x` 差速微旋转、暖琥珀指示灯呼吸光与实时递增的 `tnum` 时间读数。
     */
    fun renderFrame(
        context: Context,
        photoBitmap: Bitmap,
        story: String?,
        location: String?,
        timestampMillis: Long,
        hasVoiceMemo: Boolean,
        voiceDurationMs: Long = 0L,
        exifSnapshot: PhotoExifSnapshot? = null,
        style: ShareCardStyle = ShareCardStyle.WARM_COTTON,
        cardIndex: Int = 1,
        reelAngleDeg: Float = 0f,
        ledPulseAlpha: Float = 1f,
        currentElapsedMs: Long? = null,
    ): Bitmap {
        val base = prepareDynamicShareCardBase(
            context = context,
            photoBitmap = photoBitmap,
            story = story,
            location = location,
            timestampMillis = timestampMillis,
            hasVoiceMemo = hasVoiceMemo,
            voiceDurationMs = voiceDurationMs,
            exifSnapshot = exifSnapshot,
            style = style,
            cardIndex = cardIndex,
        )
        if (base.hasCassetteStrip) {
            val monoTypeface = loadTypefaceOrFallback(context, R.font.jetbrains_mono, Typeface.MONOSPACE)
            drawMiniaturePbrCassetteStrip(
                context = context,
                canvas = Canvas(base.baseBitmap),
                stripRect = base.cassetteStripRect,
                isDarkroom = base.isDarkroom,
                voiceDurationMs = base.voiceDurationMs,
                monoTypeface = monoTypeface,
                reelAngleDeg = reelAngleDeg,
                ledPulseAlpha = ledPulseAlpha,
                currentElapsedMs = currentElapsedMs,
                cachedAssets = null,
            )
        }
        return base.baseBitmap
    }

    /**
     * 留声短片高频逐帧合成渲染：复用已预渲染的静态底图 [base] 与磁带贴图缓存 [cachedAssets]，
     * 直接绘制到目标 [targetCanvas]（如 `MediaCodec` 输入 `Surface`），单帧仅重绘底部微缩磁带条区域。
     */
    fun renderFrame(
        context: Context,
        base: ShareCardDynamicFrameBase,
        targetCanvas: Canvas,
        targetWidthPx: Int = base.baseBitmap.width,
        targetHeightPx: Int = base.baseBitmap.height,
        reelAngleDeg: Float = 0f,
        ledPulseAlpha: Float = 1f,
        currentElapsedMs: Long? = null,
        cachedAssets: DynamicCassetteBitmapCache? = null,
    ) {
        val baseW = base.baseBitmap.width.coerceAtLeast(1)
        val baseH = base.baseBitmap.height.coerceAtLeast(1)
        val safeTargetW = targetWidthPx.coerceAtLeast(1)
        val safeTargetH = targetHeightPx.coerceAtLeast(1)
        val scaleX = safeTargetW.toFloat() / baseW.toFloat()
        val scaleY = safeTargetH.toFloat() / baseH.toFloat()

        targetCanvas.save()
        if (scaleX != 1f || scaleY != 1f) {
            targetCanvas.scale(scaleX, scaleY)
        }
        val basePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        targetCanvas.drawBitmap(base.baseBitmap, 0f, 0f, basePaint)
        if (base.hasCassetteStrip) {
            val monoTypeface = cachedAssets?.monoTypeface
                ?: loadTypefaceOrFallback(context, R.font.jetbrains_mono, Typeface.MONOSPACE)
            drawMiniaturePbrCassetteStrip(
                context = context,
                canvas = targetCanvas,
                stripRect = base.cassetteStripRect,
                isDarkroom = base.isDarkroom,
                voiceDurationMs = base.voiceDurationMs,
                monoTypeface = monoTypeface,
                reelAngleDeg = reelAngleDeg,
                ledPulseAlpha = ledPulseAlpha,
                currentElapsedMs = currentElapsedMs,
                cachedAssets = cachedAssets,
            )
        }
        targetCanvas.restore()
    }

    /**
     * 预渲染 1 张可复用的 3:4（1080×1440）晒图卡静态底图（含底纸、照片、EXIF、日期地点、手写正文、分隔线与「— 像诉」落款，不含微缩磁带条），
     * 供留声短片逐帧导出复用，调用方须在 `finally` 中调用 [ShareCardDynamicFrameBase.close] 确定性回收。
     */
    fun prepareDynamicShareCardBase(
        context: Context,
        photoBitmap: Bitmap,
        story: String?,
        location: String?,
        timestampMillis: Long,
        hasVoiceMemo: Boolean,
        voiceDurationMs: Long = 0L,
        exifSnapshot: PhotoExifSnapshot? = null,
        style: ShareCardStyle = ShareCardStyle.WARM_COTTON,
        cardIndex: Int = 1,
    ): ShareCardDynamicFrameBase {
        val canvasW = SHARE_CARD_3X4_WIDTH_PX
        val canvasH = SHARE_CARD_3X4_HEIGHT_PX
        val bitmap = Bitmap.createBitmap(canvasW, canvasH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val w = canvasW.toFloat()
        val h = canvasH.toFloat()
        val isDarkroom = style == ShareCardStyle.DARKROOM_VINYL

        // 1. 底纸材质：暗房黑胶接入 pbr_darkroom_matte_grain 真实磨砂相纸 PBR 贴图，暖棉纸保留渐变 + 柔光
        val paperBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                0f,
                0f,
                h,
                if (isDarkroom) Color.parseColor("#1E1A17") else Color.parseColor("#F6F0E6"),
                if (isDarkroom) Color.parseColor("#171310") else Color.parseColor("#EDE4D5"),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, w, h, paperBgPaint)

        if (isDarkroom) {
            val darkroomGrainBmp = runCatching {
                BitmapFactory.decodeResource(context.resources, R.drawable.pbr_darkroom_matte_grain)
            }.getOrNull()
            if (darkroomGrainBmp != null) {
                try {
                    val cropX = (darkroomGrainBmp.width * 0.05f).roundToInt().coerceAtLeast(6)
                    val cropY = (darkroomGrainBmp.height * 0.05f).roundToInt().coerceAtLeast(6)
                    val grainSrc = Rect(
                        cropX,
                        cropY,
                        (darkroomGrainBmp.width - cropX).coerceAtLeast(cropX + 1),
                        (darkroomGrainBmp.height - cropY).coerceAtLeast(cropY + 1),
                    )
                    val grainPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                        alpha = 72
                    }
                    canvas.drawBitmap(darkroomGrainBmp, grainSrc, RectF(0f, 0f, w, h), grainPaint)
                } finally {
                    if (!darkroomGrainBmp.isRecycled) darkroomGrainBmp.recycle()
                }
            }
        }

        val warmGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.25f,
                h * 0.14f,
                w * 0.92f,
                intArrayOf(
                    if (isDarkroom) Color.argb(26, 212, 180, 140) else Color.argb(38, 255, 252, 244),
                    Color.TRANSPARENT,
                ),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, w, h, warmGlowPaint)

        // 暗房黑胶顶缘 0%..22% 极轻暖金顶光漫射渐变（#F2DFC0 alpha 0.045f → 0f），呈现微曲面顶光质感
        if (isDarkroom) {
            val darkroomTopDiffuseHeight = h * 0.22f
            val darkroomTopDiffusePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f,
                    0f,
                    0f,
                    darkroomTopDiffuseHeight,
                    Color.argb((255 * 0.045f).roundToInt(), 0xF2, 0xDF, 0xC0),
                    Color.TRANSPARENT,
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, 0f, w, darkroomTopDiffuseHeight, darkroomTopDiffusePaint)
        }

        // 2. 上半部：带细白边与柔和接触影的胶片正面照片卡（无故事时顺延至 1120f 呈现自适应「徕卡画幅」）
        val verticalMetrics = resolveDoubleSidedCardVerticalMetrics(story)
        val cardLeft = 72f
        val cardTop = verticalMetrics.cardTopY
        val cardRight = w - 72f
        val cardBottom = verticalMetrics.cardBottomY
        val printCardRect = RectF(cardLeft, cardTop, cardRight, cardBottom)

        // 柔和接触影（双层微偏移投影）
        val ambientShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.FILL
            color = if (isDarkroom) Color.argb(96, 0, 0, 0) else Color.argb(24, 52, 36, 20)
        }
        canvas.drawRoundRect(
            RectF(cardLeft + 2f, cardTop + 14f, cardRight + 2f, cardBottom + 18f),
            6f,
            6f,
            ambientShadowPaint,
        )
        val contactShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.FILL
            color = if (isDarkroom) Color.argb(120, 0, 0, 0) else Color.argb(34, 46, 32, 18)
        }
        canvas.drawRoundRect(
            RectF(cardLeft + 1f, cardTop + 5f, cardRight + 1f, cardBottom + 7f),
            4f,
            4f,
            contactShadowPaint,
        )

        // R86：先绘制外轮廓细线，再填充 350gsm 实体相纸底板微弧对角受光线性渐变（暖棉纸 #FFFDF9 → #F7F2E8 / 暗房黑胶 #F7F3EB → #EBE4D7）
        val printBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = 1.5f
            color = if (isDarkroom) Color.parseColor("#3A3129") else Color.parseColor("#E3D8C8")
        }
        canvas.drawRoundRect(printCardRect, 4f, 4f, printBorderPaint)

        val printStockStyle = EditorialPrintStockSpec.resolveStyle(style)
        val printPaperPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.FILL
            val basePrintPaperArgb = if (isDarkroom) Color.rgb(0xF4, 0xEF, 0xE6) else Color.parseColor(WARM_COTTON_PHOTO_FRAME_PAPER_HEX)
            color = basePrintPaperArgb
            shader = LinearGradient(
                printCardRect.left,
                printCardRect.top,
                printCardRect.right,
                printCardRect.bottom,
                intArrayOf(
                    printStockStyle.paperGradientStartArgb,
                    basePrintPaperArgb,
                    basePrintPaperArgb,
                    printStockStyle.paperGradientEndArgb,
                ),
                floatArrayOf(0f, 0.24f, 0.76f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(printCardRect, 4f, 4f, printPaperPaint)

        // R86：相纸卡外沿 2.0px 四边零重叠微倒角（顶/左受光、底/右压暗，严格裁切于 4px 圆角轮廓内）
        val printCardBevelEdges = EditorialPrintStockSpec.computeZeroOverlapBevelEdges(
            left = printCardRect.left,
            top = printCardRect.top,
            right = printCardRect.right,
            bottom = printCardRect.bottom,
            bevelWidthPx = printStockStyle.printCardBevelWidthPx,
        )
        val printCardClipPath = Path().apply {
            addRoundRect(printCardRect, 4f, 4f, Path.Direction.CW)
        }
        canvas.save()
        canvas.clipPath(printCardClipPath)
        drawZeroOverlapBevel(
            canvas = canvas,
            edges = printCardBevelEdges,
            topLeftArgb = printStockStyle.printCardTopLeftBevelArgb,
            bottomRightArgb = printStockStyle.printCardBottomRightBevelArgb,
        )
        canvas.restore()

        // R86：紧贴 printCardRect.bottom 内外衔接处的 2.5px 实体纸芯切面厚棱（暖棉纸 #DFD3C1 / 暗房黑胶 #C9BFA9）
        val paperStockEdgeBounds = EditorialPrintStockSpec.computePaperStockEdgeBounds(
            cardLeft = cardLeft,
            cardRight = cardRight,
            cardBottom = cardBottom,
        )
        if (paperStockEdgeBounds.hasPositiveArea()) {
            val paperStockEdgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.FILL
                color = printStockStyle.paperStockEdgeArgb
            }
            canvas.drawRoundRect(
                RectF(
                    paperStockEdgeBounds.left,
                    paperStockEdgeBounds.top,
                    paperStockEdgeBounds.right,
                    paperStockEdgeBounds.bottom,
                ),
                1.25f,
                1.25f,
                paperStockEdgePaint,
            )
        }

        // 胶片正面照片内窗（细白边 24px，底边微宽 28px 稳住视觉重心）
        val photoInsetSide = 24f
        val photoInsetTop = 24f
        val photoInsetBottom = 28f
        val photoRect = RectF(
            cardLeft + photoInsetSide,
            cardTop + photoInsetTop,
            cardRight - photoInsetSide,
            cardBottom - photoInsetBottom,
        )
        val destAspect = photoRect.width() / photoRect.height().coerceAtLeast(1f)
        val srcCrop = EditorialShareCardContract.computeCenterFitSourceRect(
            srcWidthPx = photoBitmap.width,
            srcHeightPx = photoBitmap.height,
            destAspectRatio = destAspect,
        )
        val srcRect = Rect(
            srcCrop.left.roundToInt().coerceIn(0, photoBitmap.width - 1),
            srcCrop.top.roundToInt().coerceIn(0, photoBitmap.height - 1),
            srcCrop.right.roundToInt().coerceIn(1, photoBitmap.width),
            srcCrop.bottom.roundToInt().coerceIn(1, photoBitmap.height),
        )
        val photoPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        canvas.drawBitmap(photoBitmap, srcRect, photoRect, photoPaint)

        // R60：复用既有 R.drawable.pbr_photo_matte_sheen 丝绒镀膜（0.08f）+ 350gsm 压裱内槽微影（严格裁切于 photoRect 内缘）
        drawPhotoMatteSheenAndMountBevel(
            context = context,
            canvas = canvas,
            photoRect = photoRect,
            style = style,
        )

        // R17：暖棉纸内嵌拍立得照片 0.5.dp（1080×1440 画布 1.5px）纸窗上下沿内陷收口线（上沿 #2E2216 @ 0.18f → 下沿 #FFFFFF @ 0.35f）
        if (!isDarkroom) {
            val photoInsetRecessRect = RectF(
                photoRect.left + 0.75f,
                photoRect.top + 0.75f,
                photoRect.right - 0.75f,
                photoRect.bottom - 0.75f,
            )
            val photoHairlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE
                strokeWidth = 1.5f
                shader = LinearGradient(
                    photoInsetRecessRect.left,
                    photoInsetRecessRect.top,
                    photoInsetRecessRect.left,
                    photoInsetRecessRect.bottom,
                    Color.argb((255 * 0.18f).roundToInt(), 0x2E, 0x22, 0x16),
                    Color.argb((255 * 0.35f).roundToInt(), 0xFF, 0xFF, 0xFF),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawLine(
                photoInsetRecessRect.left,
                photoInsetRecessRect.top,
                photoInsetRecessRect.right,
                photoInsetRecessRect.top,
                photoHairlinePaint,
            )
            canvas.drawLine(
                photoInsetRecessRect.left,
                photoInsetRecessRect.bottom,
                photoInsetRecessRect.right,
                photoInsetRecessRect.bottom,
                photoHairlinePaint,
            )
        }

        // 3. 下半部：双面刊物编辑区
        val editorialLeft = cardLeft + 4f
        val editorialRight = cardRight - 4f
        val editorialWidth = editorialRight - editorialLeft

        val serifTypeface = loadTypefaceOrFallback(context, R.font.lxgw_wenkai, Typeface.SERIF)
        val handwritingTypeface = loadTypefaceOrFallback(context, R.font.yozai_handwriting, serifTypeface)
        val monoTypeface = loadTypefaceOrFallback(context, R.font.jetbrains_mono, Typeface.MONOSPACE)

        val showCassetteStrip = hasVoiceMemo || voiceDurationMs > 0L

        // 2B. 照片下沿居中「EXIF 摄影志微标」：暗房黑胶常驻（有光学参数时），暖棉纸仅在有声卡（底栏左侧为微缩磁带条）时克制呈现
        val underlayExifImprint = EditorialExifImprintSpec.resolvePhotoUnderlayExifImprint(
            style = style,
            showCassetteStrip = showCassetteStrip,
            exifSnapshot = exifSnapshot,
        )
        if (!underlayExifImprint.isNullOrBlank()) {
            val exifBadgePaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                // 暗房黑胶 0xDE, 0xC6, 0x9E @ 0.88f / 暖棉纸有声 #7D6E5D @ 0.72f
                color = EditorialExifImprintSpec.resolveImprintInkArgb(style)
                textSize = 21.5f
                typeface = monoTypeface
                fontFeatureSettings = "tnum"
                letterSpacing = 0.08f
                textAlign = Paint.Align.CENTER
            }
            val ellipsizedExif = TextUtils.ellipsize(
                underlayExifImprint,
                exifBadgePaint,
                editorialWidth,
                TextUtils.TruncateAt.END,
            ).toString()
            canvas.drawText(ellipsizedExif, w * 0.5f, verticalMetrics.exifBaselineY, exifBadgePaint)
        }

        // 极细建筑分割线（照片白框下方留白 +6px / +2.dp 舒展视觉呼吸）
        val dividerY = verticalMetrics.dividerY
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDarkroom) Color.parseColor("#4A3E33") else Color.parseColor("#D9CCBC")
            strokeWidth = 1.5f
        }
        canvas.drawLine(editorialLeft, dividerY, editorialRight, dividerY, dividerPaint)

        // 3A. 日期 / 地点眉标 + 右侧等宽复古明信片编号（NO.01）
        val dateText = EditorialShareCardContract.formatShareCardColophon(
            timestampMillis = timestampMillis,
            exifSnapshot = exifSnapshot,
        ).substringBefore(" · ").trim()
        val cleanLocation = location?.trim()?.takeIf { it.isNotEmpty() }
        val eyebrowText = listOfNotNull(
            dateText.takeIf { it.isNotEmpty() },
            cleanLocation,
        ).joinToString(" · ")
        val indexLabel = formatPostcardIndexNumber(cardIndex)

        var cursorY = verticalMetrics.eyebrowBaselineY
        val indexPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = if (isDarkroom) Color.parseColor("#9E8A72") else Color.parseColor("#9A8A78")
            textSize = 22f
            typeface = monoTypeface
            fontFeatureSettings = "tnum"
            letterSpacing = 0.08f
            textAlign = Paint.Align.RIGHT
        }
        val indexLabelWidth = indexPaint.measureText(indexLabel)
        val postmarkContentBelowTopY = if (verticalMetrics.isStoryless) {
            verticalMetrics.footerRuleY
        } else {
            cursorY + 44f
        }
        val postmarkLayout = EditorialPostmarkSpec.computeAnchorLayout(
            editorialLeft = editorialLeft,
            editorialRight = editorialRight,
            dividerY = dividerY,
            contentBelowTopY = postmarkContentBelowTopY,
            indexLabelWidthPx = indexLabelWidth,
        )
        drawEditorialMiniPostmark(
            canvas = canvas,
            layout = postmarkLayout,
            style = style,
            timestampMillis = timestampMillis,
            monoTypeface = monoTypeface,
        )
        canvas.drawText(indexLabel, editorialRight, cursorY, indexPaint)

        if (eyebrowText.isNotEmpty()) {
            val eyebrowPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                color = if (isDarkroom) Color.parseColor("#B6A48E") else Color.parseColor("#7E6D5C")
                textSize = 24f
                typeface = monoTypeface
                fontFeatureSettings = "tnum"
                letterSpacing = 0.06f
            }
            val availableEyebrowWidth = (postmarkLayout.maxEyebrowRightX - editorialLeft).coerceAtLeast(120f)
            val ellipsizedEyebrow = TextUtils.ellipsize(
                eyebrowText,
                eyebrowPaint,
                availableEyebrowWidth,
                TextUtils.TruncateAt.END,
            ).toString()
            canvas.drawText(ellipsizedEyebrow, editorialLeft, cursorY, eyebrowPaint)
        }
        cursorY += 44f

        // 3B. 用户故事摘录（接入 R36 同源 Yozai 手写体，R41 精修 35f/0.02f 与末行孤字回避，空故事时优雅隐藏）
        val cleanStory = EditorialShareCardContract.sanitizeShareCardTitle(story)
        if (cleanStory.isNotEmpty()) {
            val storyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                color = if (isDarkroom) Color.parseColor("#F4ECE0") else Color.parseColor("#241E19")
                textSize = 35f
                typeface = handwritingTypeface
                letterSpacing = 0.02f
            }
            val storyMaxWidthPx = editorialWidth.roundToInt().coerceAtLeast(1)
            val balancedStory = wrapTextAvoidingOrphan(
                text = cleanStory,
                maxWidth = (storyMaxWidthPx - 1).coerceAtLeast(1).toFloat(),
                maxLines = 3,
                measureWidth = { line -> storyPaint.measureText(line) },
            )
            val storyLayout = StaticLayout.Builder
                .obtain(balancedStory, 0, balancedStory.length, storyPaint, storyMaxWidthPx)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setMaxLines(3)
                .setEllipsize(TextUtils.TruncateAt.END)
                .setLineSpacing(0f, 1.50f)
                .build()
            canvas.save()
            canvas.translate(editorialLeft, cursorY)
            storyLayout.draw(canvas)
            canvas.restore()
            cursorY += storyLayout.height + 36f
        }

        // 3B-2. 故事正文下方与底部留声微缩磁带条之间的 1px 极细分隔线（暖棉纸 #E5DAC8 / 暗房黑胶 #4A3E33）
        val footerBaselineY = 1358f
        val footerRuleY = (footerBaselineY - 82f).coerceAtLeast(cursorY.coerceAtMost(1276f))
        val footerHairlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDarkroom) Color.parseColor("#4A3E33") else Color.parseColor("#E5DAC8")
            strokeWidth = 1f
        }
        canvas.drawLine(editorialLeft, footerRuleY, editorialRight, footerRuleY, footerHairlinePaint)

        // 3C. 计算底部微缩磁带条区域（动态帧渲染阶段再叠加绘制，底图保留纯净相纸背景）
        val stripTop = (footerBaselineY - 58f).coerceAtLeast((footerRuleY + 20f).coerceAtMost(1300f))
        val stripHeight = 56f
        val stripWidth = 348f
        val stripRect = RectF(editorialLeft, stripTop, editorialLeft + stripWidth, stripTop + stripHeight)

        // 右下角克制手写落款「— 像诉」（R41 微增 +2f 至 30f 并加深至 0.84f，与左下微缩 PBR 磁带条达成视觉天平）
        val signaturePaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = if (isDarkroom) {
                Color.argb((255 * 0.84f).roundToInt(), 0xCB, 0xB8, 0x98)
            } else {
                Color.argb((255 * 0.84f).roundToInt(), 0x3E, 0x32, 0x28)
            }
            textSize = 30f
            typeface = handwritingTypeface
            letterSpacing = 0.08f
            textAlign = Paint.Align.RIGHT
        }
        val signatureLabel = "— 像诉"
        val signatureReservedWidth = signaturePaint.measureText(signatureLabel) + 32f
        canvas.drawText(signatureLabel, editorialRight, footerBaselineY - 14f, signaturePaint)

        // 无语音纯照片时，底栏左侧渲染极克制等宽摄影志微标（紧凑 EXIF 或 XIANGSU · ARCHIVE），与右侧落款对称收口
        val footerLeftText = resolveShareCardFooterLeftText(
            hasVoiceMemo = showCassetteStrip,
            exifSummary = formatCompactFooterExifSummary(exifSnapshot),
        )
        if (!footerLeftText.isNullOrBlank()) {
            val footerLeftPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                color = if (isDarkroom) {
                    Color.argb((255 * 0.80f).roundToInt(), 0xCB, 0xB8, 0x98)
                } else {
                    Color.argb((255 * 0.78f).roundToInt(), 0x6E, 0x5E, 0x4E)
                }
                textSize = 20.5f
                typeface = monoTypeface
                fontFeatureSettings = "tnum"
                letterSpacing = 0.08f
                textAlign = Paint.Align.LEFT
            }
            val availableFooterLeftWidth = (editorialWidth - signatureReservedWidth).coerceAtLeast(120f)
            val ellipsizedFooterLeft = TextUtils.ellipsize(
                footerLeftText,
                footerLeftPaint,
                availableFooterLeftWidth,
                TextUtils.TruncateAt.END,
            ).toString()
            canvas.drawText(ellipsizedFooterLeft, editorialLeft, footerBaselineY - 14f, footerLeftPaint)
        }

        // R86：3:4（1080×1440）整卡最外沿 2.0px 四边零重叠精印裁切微倒角收口（静态晒图卡与留声短片 MP4 全链路自动继承）
        val cardOuterBevelEdges = EditorialPrintStockSpec.computeZeroOverlapBevelEdges(
            left = 0f,
            top = 0f,
            right = w,
            bottom = h,
            bevelWidthPx = printStockStyle.cardOuterBevelWidthPx,
        )
        drawZeroOverlapBevel(
            canvas = canvas,
            edges = cardOuterBevelEdges,
            topLeftArgb = printStockStyle.cardOuterTopLeftBevelArgb,
            bottomRightArgb = printStockStyle.cardOuterBottomRightBevelArgb,
        )

        return ShareCardDynamicFrameBase(
            baseBitmap = bitmap,
            cassetteStripRect = stripRect,
            isDarkroom = isDarkroom,
            voiceDurationMs = voiceDurationMs,
            hasCassetteStrip = showCassetteStrip,
        )
    }

    /**
     * 在 3:4 导出晒图卡底栏左侧绘制与 R36/R37 背面同源的微缩哑光黑/拉丝金属双卷轴实体 PBR 磁带条：
     * - 复用 `pbr_cassette_strip_shell`、`pbr_cassette_micro_reel`、`pbr_cassette_strip_glass` 高清贴图并高保真抗锯齿绘制；
     * - 暖棉纸与暗房黑胶双皮肤分别适配融纸接触影与凹印/暖金微倒角，确保如实体压印于相纸之上；
     * - 左侧叠印暖琥珀微光点 LED（支持 [ledPulseAlpha] 呼吸亮度调制），中段烟熏亚克力观察窗内嵌双微卷轴
     *   （左卷轴 [reelAngleDeg]、右卷轴 `1.07x` 差速微旋转）、深氧化铁磁带丝与清晰 `tnum` 时长/递增读数。
     */
    private fun drawMiniaturePbrCassetteStrip(
        context: Context,
        canvas: Canvas,
        stripRect: RectF,
        isDarkroom: Boolean,
        voiceDurationMs: Long,
        monoTypeface: Typeface,
        reelAngleDeg: Float = 0f,
        ledPulseAlpha: Float = 1f,
        currentElapsedMs: Long? = null,
        cachedAssets: DynamicCassetteBitmapCache? = null,
    ) {
        val cornerRadius = 13f
        val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)

        // 1. 双皮肤融纸接触影与外围压印浅槽（让微缩黑胶磁带标牌自然嵌入相纸而非漂浮贴图）
        val softShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = if (isDarkroom) Color.argb(128, 0x05, 0x03, 0x02) else Color.argb(40, 0x3A, 0x2A, 0x1A)
        }
        canvas.drawRoundRect(
            RectF(stripRect.left + 1.5f, stripRect.top + 3.5f, stripRect.right + 1.5f, stripRect.bottom + 4.5f),
            cornerRadius + 1f,
            cornerRadius + 1f,
            softShadowPaint,
        )
        val tightShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = if (isDarkroom) Color.argb(156, 0x02, 0x01, 0x01) else Color.argb(56, 0x24, 0x1A, 0x10)
        }
        canvas.drawRoundRect(
            RectF(stripRect.left + 0.5f, stripRect.top + 1.5f, stripRect.right + 0.5f, stripRect.bottom + 2.0f),
            cornerRadius,
            cornerRadius,
            tightShadowPaint,
        )

        // 1B. 暖棉纸专属 1.5px 极轻暖褐接触 AO（#2B2118 @ 0.14f），让微缩磁带像真实压嵌进 350gsm 棉纸纤维之中
        if (!isDarkroom) {
            val warmCottonContactAoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = Color.argb((255 * 0.14f).roundToInt(), 0x2B, 0x21, 0x18)
            }
            canvas.drawRoundRect(
                RectF(
                    stripRect.left + 4f,
                    stripRect.bottom,
                    stripRect.right - 4f,
                    stripRect.bottom + 1.5f,
                ),
                1.5f,
                1.5f,
                warmCottonContactAoPaint,
            )
        }

        // 2. 暖枪灰/哑光黑拉丝铝磁带机身 PBR 贴图（优先复用缓存，非缓存解码严格回收 Bitmap，并提供安全 fallback）
        val cachedShell = cachedAssets?.shellBitmap?.takeIf { !it.isRecycled }
        val ownedShell = cachedShell == null
        val shellBmp = cachedShell ?: runCatching {
            BitmapFactory.decodeResource(context.resources, R.drawable.pbr_cassette_strip_shell)
        }.getOrNull()
        val clipPath = Path().apply {
            addRoundRect(stripRect, cornerRadius, cornerRadius, Path.Direction.CW)
        }
        canvas.save()
        canvas.clipPath(clipPath)
        if (shellBmp != null) {
            try {
                val inset = 5.coerceAtMost((shellBmp.width / 8).coerceAtMost(shellBmp.height / 8))
                val src = Rect(
                    inset,
                    inset,
                    (shellBmp.width - inset).coerceAtLeast(inset + 1),
                    (shellBmp.height - inset).coerceAtLeast(inset + 1),
                )
                canvas.drawBitmap(shellBmp, src, stripRect, bitmapPaint)
            } finally {
                if (ownedShell) {
                    if (!shellBmp.isRecycled) shellBmp.recycle()
                }
            }
        } else {
            val fallbackShellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                shader = LinearGradient(
                    stripRect.left,
                    stripRect.top,
                    stripRect.left,
                    stripRect.bottom,
                    Color.parseColor("#322E2A"),
                    Color.parseColor("#1D1A18"),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRoundRect(stripRect, cornerRadius, cornerRadius, fallbackShellPaint)
        }

        // 3. 左侧暖琥珀微光点 LED（模拟通电留声硬件指示灯，支持呼吸光 alpha 调制）
        val safeLedAlpha = if (ledPulseAlpha.isFinite()) ledPulseAlpha.coerceIn(0f, 1f) else 1f
        val centerY = stripRect.centerY()
        val ledCx = stripRect.left + 21f
        val ledGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = RadialGradient(
                ledCx,
                centerY,
                9f,
                intArrayOf(
                    Color.argb((158f * safeLedAlpha).roundToInt().coerceIn(0, 255), 0xE8, 0xA8, 0x49),
                    Color.TRANSPARENT,
                ),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(ledCx, centerY, 9f, ledGlowPaint)
        val ledCoreAlpha = (255f * (0.45f + 0.55f * safeLedAlpha)).roundToInt().coerceIn(0, 255)
        val ledCoreBase = Color.parseColor("#F2BE68")
        val ledCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(
                ledCoreAlpha,
                Color.red(ledCoreBase),
                Color.green(ledCoreBase),
                Color.blue(ledCoreBase),
            )
        }
        canvas.drawCircle(ledCx, centerY, 2.8f, ledCorePaint)

        // 4. 中右段内陷烟熏亚克力观察窗（双微卷轴 PBR + 深氧化铁磁带丝 + 清晰 tnum 时长 + 38° 玻璃折光）
        val windowRect = RectF(
            stripRect.left + 38f,
            stripRect.top + 10f,
            stripRect.right - 13f,
            stripRect.bottom - 10f,
        )
        val windowCorner = 7.5f
        val windowBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.parseColor("#151210")
        }
        canvas.drawRoundRect(windowRect, windowCorner, windowCorner, windowBgPaint)

        // 观察窗内部：左卷轴 + 氧化铁磁带丝 + 右卷轴（偏转 28° 呈现真实机械错位感）
        val reelDiameter = 24f
        val reelRadius = reelDiameter * 0.5f
        val leftReelCx = windowRect.left + 23f
        val rightReelCx = leftReelCx + 68f

        val tapeRibbonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.4f
            color = Color.parseColor("#5C3E2C")
        }
        canvas.drawLine(leftReelCx + reelRadius - 3f, centerY, rightReelCx - reelRadius + 3f, centerY, tapeRibbonPaint)
        val tapeHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 0.9f
            color = Color.argb(120, 0x9C, 0x73, 0x56)
        }
        canvas.drawLine(
            leftReelCx + reelRadius - 2f,
            centerY - 0.8f,
            rightReelCx - reelRadius + 2f,
            centerY - 0.8f,
            tapeHighlightPaint,
        )

        val cachedReel = cachedAssets?.reelBitmap?.takeIf { !it.isRecycled }
        val ownedReel = cachedReel == null
        val reelBmp = cachedReel ?: runCatching {
            BitmapFactory.decodeResource(context.resources, R.drawable.pbr_cassette_micro_reel)
        }.getOrNull()
        val safeLeftAngle = if (reelAngleDeg.isFinite()) reelAngleDeg else 0f
        val rightReelAngle = VoicePostcardVideoSpec.computeRightReelAngleDeg(safeLeftAngle)
        if (reelBmp != null) {
            try {
                val rInset = 5.coerceAtMost((reelBmp.width / 8).coerceAtMost(reelBmp.height / 8))
                val reelSrc = Rect(
                    rInset,
                    rInset,
                    (reelBmp.width - rInset).coerceAtLeast(rInset + 1),
                    (reelBmp.height - rInset).coerceAtLeast(rInset + 1),
                )
                val leftReelDst = RectF(leftReelCx - reelRadius, centerY - reelRadius, leftReelCx + reelRadius, centerY + reelRadius)
                if (safeLeftAngle != 0f) {
                    canvas.save()
                    canvas.rotate(safeLeftAngle, leftReelCx, centerY)
                    canvas.drawBitmap(reelBmp, reelSrc, leftReelDst, bitmapPaint)
                    canvas.restore()
                } else {
                    canvas.drawBitmap(reelBmp, reelSrc, leftReelDst, bitmapPaint)
                }

                canvas.save()
                canvas.rotate(rightReelAngle, rightReelCx, centerY)
                val rightReelDst = RectF(rightReelCx - reelRadius, centerY - reelRadius, rightReelCx + reelRadius, centerY + reelRadius)
                canvas.drawBitmap(reelBmp, reelSrc, rightReelDst, bitmapPaint)
                canvas.restore()
            } finally {
                if (ownedReel) {
                    if (!reelBmp.isRecycled) reelBmp.recycle()
                }
            }
        } else {
            val fallbackReelOuter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2.4f
                color = Color.parseColor("#D9CEBE")
            }
            val fallbackReelHub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = Color.parseColor("#D9CEBE")
            }
            canvas.drawCircle(leftReelCx, centerY, 9.5f, fallbackReelOuter)
            canvas.drawCircle(leftReelCx, centerY, 3.2f, fallbackReelHub)
            canvas.drawCircle(rightReelCx, centerY, 9.5f, fallbackReelOuter)
            canvas.drawCircle(rightReelCx, centerY, 3.2f, fallbackReelHub)
        }

        // R81：留声短片播中态 5 柱暖琥珀 Micro-VU 律动波纹（静态 3:4 晒图卡、首帧封面与尾帧结束态严格不绘制）
        if (EditorialCassetteMicroVuSpec.shouldRenderMicroVu(
                reelAngleDeg = reelAngleDeg,
                currentElapsedMs = currentElapsedMs,
                voiceDurationMs = voiceDurationMs,
            )
        ) {
            val elapsedMs = currentElapsedMs ?: 0L
            val barFractions = EditorialCassetteMicroVuSpec.computeBarHeightsFraction(
                currentElapsedMs = elapsedMs,
                voiceDurationMs = voiceDurationMs,
            )
            if (barFractions.isNotEmpty()) {
                val barWidth = EditorialCassetteMicroVuSpec.BAR_WIDTH_PX
                val barGap = EditorialCassetteMicroVuSpec.BAR_GAP_PX
                val maxBarHeight = EditorialCassetteMicroVuSpec.MAX_BAR_HEIGHT_PX
                val barCorner = EditorialCassetteMicroVuSpec.BAR_CORNER_RADIUS_PX
                val totalWidth = barFractions.size * barWidth + (barFractions.size - 1) * barGap
                val midX = (leftReelCx + rightReelCx) * 0.5f
                val startX = midX - totalWidth * 0.5f

                // 严格裁切于左右卷轴之间的观察窗中段，杜绝柔光或柱体溢出磁带槽或遮挡卷轴
                val vuSafeLeft = leftReelCx + reelRadius + 2f
                val vuSafeRight = rightReelCx - reelRadius - 2f
                val vuClipRect = RectF(
                    vuSafeLeft,
                    windowRect.top + 2f,
                    vuSafeRight,
                    windowRect.bottom - 2f,
                )
                canvas.save()
                canvas.clipRect(vuClipRect)

                // 极克制底层暖琥珀柔光（严格局限在磁带窗中段内部，营造通电声波微晕）
                val envelope = EditorialCassetteMicroVuSpec.computeEnvelopeFactor(elapsedMs, voiceDurationMs)
                val glowAlpha = (38f * envelope).roundToInt().coerceIn(0, 255)
                if (glowAlpha > 0) {
                    val vuGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.FILL
                        shader = RadialGradient(
                            midX,
                            centerY,
                            totalWidth * 0.72f,
                            intArrayOf(
                                Color.argb(glowAlpha, 0xE2, 0xA8, 0x4B),
                                Color.TRANSPARENT,
                            ),
                            floatArrayOf(0f, 1f),
                            Shader.TileMode.CLAMP,
                        )
                    }
                    canvas.drawCircle(midX, centerY, totalWidth * 0.72f, vuGlowPaint)
                }

                // 5 根暖琥珀圆角竖条（#E2A84B @ 0.84f 实心抗锯齿，垂直居中于磁带窗中轴）
                val vuBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = EditorialCassetteMicroVuSpec.WARM_AMBER_VU_ARGB
                }
                for (i in barFractions.indices) {
                    val fraction = barFractions[i].coerceIn(0f, EditorialCassetteMicroVuSpec.MAX_BAR_FRACTION)
                    val barHeight = maxBarHeight * fraction
                    if (barHeight <= 0.1f) continue
                    val left = startX + i * (barWidth + barGap)
                    val top = centerY - barHeight * 0.5f
                    val barRect = RectF(left, top, left + barWidth, top + barHeight)
                    canvas.drawRoundRect(barRect, barCorner, barCorner, vuBarPaint)
                }
                canvas.restore()
            }
        }

        // 清晰等宽 tnum 时长/实时播放读数（静态如 00:14，动态留声短片递增如 00:01 -> 00:14）
        val durationText = if (currentElapsedMs != null) {
            formatMiniCassetteElapsed(currentElapsedMs)
        } else {
            formatMiniCassetteDuration(voiceDurationMs)
        }
        val durationPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = Color.parseColor("#EDE3D5")
            textSize = 21f
            typeface = monoTypeface
            fontFeatureSettings = "tnum"
            letterSpacing = 0.06f
            textAlign = Paint.Align.RIGHT
        }
        val fm = durationPaint.fontMetrics
        val textBaselineY = centerY - (fm.ascent + fm.descent) * 0.5f
        canvas.drawText(durationText, windowRect.right - 13f, textBaselineY, durationPaint)

        // 38° 斜向烟熏亚克力玻璃折光 PBR 覆盖层
        val cachedGlass = cachedAssets?.glassBitmap?.takeIf { !it.isRecycled }
        val ownedGlass = cachedGlass == null
        val glassBmp = cachedGlass ?: runCatching {
            BitmapFactory.decodeResource(context.resources, R.drawable.pbr_cassette_strip_glass)
        }.getOrNull()
        if (glassBmp != null) {
            try {
                val gxInset = 9.coerceAtMost(glassBmp.width / 8)
                val gyInset = 7.coerceAtMost(glassBmp.height / 8)
                val glassSrc = Rect(
                    gxInset,
                    gyInset,
                    (glassBmp.width - gxInset).coerceAtLeast(gxInset + 1),
                    (glassBmp.height - gyInset).coerceAtLeast(gyInset + 1),
                )
                val glassPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    alpha = 215
                }
                val windowClip = Path().apply {
                    addRoundRect(windowRect, windowCorner, windowCorner, Path.Direction.CW)
                }
                canvas.save()
                canvas.clipPath(windowClip)
                canvas.drawBitmap(glassBmp, glassSrc, windowRect, glassPaint)
                canvas.restore()
            } finally {
                if (ownedGlass) {
                    if (!glassBmp.isRecycled) glassBmp.recycle()
                }
            }
        }

        // 观察窗内凹微边
        val windowRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
            shader = LinearGradient(
                windowRect.left,
                windowRect.top,
                windowRect.left,
                windowRect.bottom,
                Color.argb(216, 0x0A, 0x08, 0x07),
                Color.argb(108, 0x7A, 0x72, 0x67),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(windowRect, windowCorner, windowCorner, windowRimPaint)
        canvas.restore()

        // 5. 外沿融纸压印微边（暖棉纸：上暗 #8A7964 alpha 0.36f → 下亮 #FFFFFF alpha 0.55f；暗房黑胶：暖金微倒角 #D4B88C @ 0.32f）
        val stripInnerRect = RectF(
            stripRect.left + 0.75f,
            stripRect.top + 0.75f,
            stripRect.right - 0.75f,
            stripRect.bottom - 0.75f,
        )
        val stripBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
            shader = LinearGradient(
                stripInnerRect.left,
                stripInnerRect.top,
                stripInnerRect.left,
                stripInnerRect.bottom,
                if (isDarkroom) {
                    Color.argb((255 * 0.52f).roundToInt(), 0x10, 0x0C, 0x08)
                } else {
                    Color.argb((255 * 0.36f).roundToInt(), 0x8A, 0x79, 0x64)
                },
                if (isDarkroom) {
                    Color.argb((255 * 0.32f).roundToInt(), 0xD4, 0xB8, 0x8C)
                } else {
                    Color.argb((255 * 0.55f).roundToInt(), 0xFF, 0xFF, 0xFF)
                },
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(stripInnerRect, cornerRadius - 0.5f, cornerRadius - 0.5f, stripBorderPaint)

        // 5B. 暗房黑胶专属顶缘极细香槟金高光描边（#DEC69E @ 0.32f），确保压缩缩略图下深炭底上的磁带轮廓依然锐利立体
        if (isDarkroom) {
            val darkroomTopHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1.25f
                strokeCap = Paint.Cap.ROUND
                shader = LinearGradient(
                    stripInnerRect.left + cornerRadius,
                    stripInnerRect.top,
                    stripInnerRect.right - cornerRadius,
                    stripInnerRect.top,
                    intArrayOf(
                        Color.argb((255 * 0.12f).roundToInt(), 0xDE, 0xC6, 0x9E),
                        Color.argb((255 * 0.32f).roundToInt(), 0xDE, 0xC6, 0x9E),
                        Color.argb((255 * 0.12f).roundToInt(), 0xDE, 0xC6, 0x9E),
                    ),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawLine(
                stripInnerRect.left + cornerRadius * 0.85f,
                stripInnerRect.top + 0.25f,
                stripInnerRect.right - cornerRadius * 0.85f,
                stripInnerRect.top + 0.25f,
                darkroomTopHighlightPaint,
            )
        }
    }

    /**
     * 在 3:4 晒图卡下半部刊物区右上角（紧邻 `NO.01` 编号处）压印微缩复古环形波浪邮戳（Round 51）：
     * - 全程基于离屏 `android.graphics.Canvas` 矢量绘制，零新增 PBR 贴图与 Compose `Canvas`；
     * - 外双细圆环带轻微复古断墨呼吸缺口，圆心内嵌等宽 `XIANGSU` 与拍摄年月（如 `2027.01`），右侧延伸 3 条轻盈波浪细线；
     * - 整体逆时针微倾 `-8°`，油墨透明度严格克制在 `0.16f..0.20f`，暖棉纸 `#3C3026`、暗房黑胶 `#DFD0BC`。
     */
    private fun drawEditorialMiniPostmark(
        canvas: Canvas,
        layout: EditorialPostmarkLayout,
        style: ShareCardStyle,
        timestampMillis: Long,
        monoTypeface: Typeface,
    ) {
        val inkStyle = EditorialPostmarkSpec.resolveInkStyle(style)
        val yearMonth = EditorialPostmarkSpec.formatPostmarkYearMonth(timestampMillis)
        val scale = (layout.outerRadiusPx / EditorialPostmarkSpec.OUTER_RING_RADIUS_PX).coerceAtLeast(0.5f)
        val cx = layout.ringCenterX
        val cy = layout.ringCenterY
        val baseR = Color.red(inkStyle.baseColorArgb)
        val baseG = Color.green(inkStyle.baseColorArgb)
        val baseB = Color.blue(inkStyle.baseColorArgb)

        fun scaledInkColor(multiplier: Float): Int {
            val a = (255f * inkStyle.alpha * multiplier).roundToInt().coerceIn(0, 255)
            return Color.argb(a, baseR, baseG, baseB)
        }

        canvas.save()
        canvas.rotate(layout.rotationDegrees, cx, cy)

        // 1. 外细圆环（3 段微断墨圆弧，营造实体棉纸手盖印章的自然断墨呼吸感）
        val outerRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = 1.65f * scale
            strokeCap = Paint.Cap.ROUND
            color = inkStyle.inkArgb
        }
        val outerOval = RectF(
            cx - layout.outerRadiusPx,
            cy - layout.outerRadiusPx,
            cx + layout.outerRadiusPx,
            cy + layout.outerRadiusPx,
        )
        canvas.drawArc(outerOval, -15f, 112f, false, outerRingPaint)
        canvas.drawArc(outerOval, 105f, 122f, false, outerRingPaint)
        canvas.drawArc(outerOval, 235f, 103f, false, outerRingPaint)

        // 2. 内细圆环（2 段轻柔微断墨圆弧，层级略轻于外环）
        val innerRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = 1.05f * scale
            strokeCap = Paint.Cap.ROUND
            color = scaledInkColor(0.86f)
        }
        val innerOval = RectF(
            cx - layout.innerRadiusPx,
            cy - layout.innerRadiusPx,
            cx + layout.innerRadiusPx,
            cy + layout.innerRadiusPx,
        )
        canvas.drawArc(innerOval, 22f, 166f, false, innerRingPaint)
        canvas.drawArc(innerOval, 198f, 174f, false, innerRingPaint)

        // 3. 邮戳圆心极克制等宽字样：上行 XIANGSU + 极细水平短分界线 + 下行拍摄年月（如 2027.01）
        val brandPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = scaledInkColor(1.0f)
            textSize = 9.0f * scale
            typeface = monoTypeface
            letterSpacing = 0.08f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(EditorialPostmarkSpec.BRAND_LABEL, cx, cy - 3.6f * scale, brandPaint)

        val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = 0.8f * scale
            strokeCap = Paint.Cap.ROUND
            color = scaledInkColor(0.72f)
        }
        val ruleHalfWidth = 15.5f * scale
        canvas.drawLine(cx - ruleHalfWidth, cy + 0.6f * scale, cx + ruleHalfWidth, cy + 0.6f * scale, rulePaint)

        val datePaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = scaledInkColor(0.95f)
            textSize = 8.6f * scale
            typeface = monoTypeface
            fontFeatureSettings = "tnum"
            letterSpacing = 0.05f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(yearMonth, cx, cy + 10.6f * scale, datePaint)

        // 圆心上下微缩邮戳定位圆点
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.FILL
            color = scaledInkColor(0.78f)
        }
        val dotOffsetY = 17.5f * scale
        val dotRadius = 1.0f * scale
        canvas.drawCircle(cx, cy - dotOffsetY, dotRadius, dotPaint)
        canvas.drawCircle(cx, cy + dotOffsetY, dotRadius, dotPaint)

        // 4. 右侧 3 条轻盈复古波浪邮戳细线（双周期平滑三次贝塞尔正弦波，上下两线略短收尾更灵动）
        val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = 1.35f * scale
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = scaledInkColor(0.92f)
        }
        val waveSpacing = EditorialPostmarkSpec.WAVE_VERTICAL_SPACING_PX * scale
        val waveAmp = EditorialPostmarkSpec.WAVE_AMPLITUDE_PX * scale
        val baseWaveLen = (layout.waveEndX - layout.waveStartX).coerceAtLeast(16f)
        for (lineIdx in 0 until EditorialPostmarkSpec.WAVE_COUNT) {
            val offsetIdx = lineIdx - 1 // -1, 0, +1
            val yBase = cy + offsetIdx * waveSpacing
            val startX = layout.waveStartX + if (offsetIdx == 0) 0f else 1.5f * scale
            val waveLen = if (offsetIdx == 0) baseWaveLen else (baseWaveLen - 3.5f * scale).coerceAtLeast(12f)
            val halfCycle = waveLen * 0.25f

            val wavePath = Path().apply {
                moveTo(startX, yBase)
                cubicTo(
                    startX + halfCycle * 0.45f,
                    yBase - waveAmp,
                    startX + halfCycle * 0.55f,
                    yBase - waveAmp,
                    startX + halfCycle,
                    yBase,
                )
                cubicTo(
                    startX + halfCycle * 1.45f,
                    yBase + waveAmp,
                    startX + halfCycle * 1.55f,
                    yBase + waveAmp,
                    startX + halfCycle * 2f,
                    yBase,
                )
                cubicTo(
                    startX + halfCycle * 2.45f,
                    yBase - waveAmp,
                    startX + halfCycle * 2.55f,
                    yBase - waveAmp,
                    startX + halfCycle * 3f,
                    yBase,
                )
                cubicTo(
                    startX + halfCycle * 3.45f,
                    yBase + waveAmp,
                    startX + halfCycle * 3.55f,
                    yBase + waveAmp,
                    startX + waveLen,
                    yBase,
                )
            }
            canvas.drawPath(wavePath, wavePaint)
        }

        canvas.restore()
    }

    /**
     * Round 60：在 3:4 导出晒图卡照片画幅裁切区（[photoRect]）内轻叠既有 `R.drawable.pbr_photo_matte_sheen`
     * 丝绒相纸光学镀膜（`alpha = 0.08f`）与 350gsm 压裱内槽微影（Matte Mount Inner Bevel）：
     * - 全程严格 `canvas.clipRect(photoRect)` 裁切于照片窗框内缘，绝不向外溢出遮挡外框白边、EXIF、眉标或 R51 邮戳；
     * - 贴图解码采用 `runCatching` 安全判空并在 `finally` 中确定性 `recycle()` 防内存泄漏；
     * - 由 [prepareDynamicShareCardBase] 统一调用，确保暖棉纸、暗房黑胶、零文案徕卡画幅与留声短片动态底图 100% 同源。
     */
    private fun drawPhotoMatteSheenAndMountBevel(
        context: Context,
        canvas: Canvas,
        photoRect: RectF,
        style: ShareCardStyle,
    ) {
        if (photoRect.width() <= 0f || photoRect.height() <= 0f) return
        val mountStyle = EditorialPhotoMountSpec.resolveStyle(style)

        canvas.save()
        try {
            canvas.clipRect(photoRect)

            // 1. 复用既有 R.drawable.pbr_photo_matte_sheen 丝绒相纸镀膜（0 KB 增量，alpha = 0.08f）
            val sheenBmp = runCatching {
                BitmapFactory.decodeResource(context.resources, R.drawable.pbr_photo_matte_sheen)
            }.getOrNull()
            if (sheenBmp != null) {
                try {
                    val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG).apply {
                        alpha = mountStyle.matteSheenAlphaByte
                    }
                    canvas.drawBitmap(sheenBmp, null, photoRect, sheenPaint)
                } finally {
                    if (!sheenBmp.isRecycled) sheenBmp.recycle()
                }
            }

            // 2. 350gsm 压裱内槽微影（Matte Mount Inner Bevel）：顶+左压影、底+右反光切边（2.5px 渐变压槽，四角无缝不脏边）
            val bevelPx = mountStyle.bevelWidthPx.coerceAtMost(
                minOf(photoRect.width(), photoRect.height()) * 0.25f,
            )
            if (bevelPx > 0f) {
                val topLeftOuter = mountStyle.topLeftShadowArgb
                val topLeftInner = scaleColorAlpha(topLeftOuter, 0.28f)
                val bottomRightOuter = mountStyle.bottomRightHighlightArgb
                val bottomRightInner = scaleColorAlpha(bottomRightOuter, 0.28f)

                val topShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.FILL
                    shader = LinearGradient(
                        photoRect.left,
                        photoRect.top,
                        photoRect.left,
                        photoRect.top + bevelPx,
                        topLeftOuter,
                        topLeftInner,
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(
                    photoRect.left,
                    photoRect.top,
                    photoRect.right,
                    photoRect.top + bevelPx,
                    topShadowPaint,
                )

                val leftShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.FILL
                    shader = LinearGradient(
                        photoRect.left,
                        photoRect.top,
                        photoRect.left + bevelPx,
                        photoRect.top,
                        topLeftOuter,
                        topLeftInner,
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(
                    photoRect.left,
                    photoRect.top + bevelPx,
                    photoRect.left + bevelPx,
                    photoRect.bottom,
                    leftShadowPaint,
                )

                val bottomHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.FILL
                    shader = LinearGradient(
                        photoRect.left,
                        photoRect.bottom,
                        photoRect.left,
                        photoRect.bottom - bevelPx,
                        bottomRightOuter,
                        bottomRightInner,
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(
                    photoRect.left + bevelPx,
                    photoRect.bottom - bevelPx,
                    photoRect.right,
                    photoRect.bottom,
                    bottomHighlightPaint,
                )

                val rightHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.FILL
                    shader = LinearGradient(
                        photoRect.right,
                        photoRect.top,
                        photoRect.right - bevelPx,
                        photoRect.top,
                        bottomRightOuter,
                        bottomRightInner,
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(
                    photoRect.right - bevelPx,
                    photoRect.top + bevelPx,
                    photoRect.right,
                    photoRect.bottom - bevelPx,
                    rightHighlightPaint,
                )
            }
        } finally {
            canvas.restore()
        }
    }

    /**
     * Round 86：按 [EditorialZeroOverlapBevelEdges] 绘制四边严格零重叠微倒角（顶/左受光、底/右压暗）。
     */
    private fun drawZeroOverlapBevel(
        canvas: Canvas,
        edges: EditorialZeroOverlapBevelEdges,
        topLeftArgb: Int,
        bottomRightArgb: Int,
    ) {
        if (edges.effectiveBevelWidthPx <= 0f) return
        val topLeftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = topLeftArgb
        }
        val bottomRightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = bottomRightArgb
        }
        if (edges.topEdge.hasPositiveArea()) {
            canvas.drawRect(edges.topEdge.left, edges.topEdge.top, edges.topEdge.right, edges.topEdge.bottom, topLeftPaint)
        }
        if (edges.leftEdge.hasPositiveArea()) {
            canvas.drawRect(edges.leftEdge.left, edges.leftEdge.top, edges.leftEdge.right, edges.leftEdge.bottom, topLeftPaint)
        }
        if (edges.bottomEdge.hasPositiveArea()) {
            canvas.drawRect(edges.bottomEdge.left, edges.bottomEdge.top, edges.bottomEdge.right, edges.bottomEdge.bottom, bottomRightPaint)
        }
        if (edges.rightEdge.hasPositiveArea()) {
            canvas.drawRect(edges.rightEdge.left, edges.rightEdge.top, edges.rightEdge.right, edges.rightEdge.bottom, bottomRightPaint)
        }
    }

    private fun scaleColorAlpha(argb: Int, factor: Float): Int {
        val a = (Color.alpha(argb) * factor).roundToInt().coerceIn(0, 255)
        return Color.argb(a, Color.red(argb), Color.green(argb), Color.blue(argb))
    }

    private fun drawEditorialShareCard(
        context: Context,
        canvas: Canvas,
        photoBitmap: Bitmap,
        layout: EditorialShareCardLayout,
        palette: EditorialShareCardPalette,
        title: String,
        colophon: String,
    ) {
        val canvasW = layout.canvasWidthPx.toFloat()
        val canvasH = layout.canvasHeightPx.toFloat()

        // 1. 纯黑曜石 #010102 暗展厅底纸 + 极克制展厅顶灯微晕
        canvas.drawColor(palette.galleryBackgroundArgb)
        val spotlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                canvasW * 0.5f,
                layout.outerFrameRect.centerY * 0.82f,
                canvasW * 0.72f,
                intArrayOf(
                    Color.argb(22, 232, 224, 210),
                    Color.argb(8, 190, 186, 178),
                    Color.TRANSPARENT,
                ),
                floatArrayOf(0f, 0.48f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, canvasW, canvasH, spotlightPaint)

        // 2. 实体画框柔和定向投影（多层叠加呈现深沉暗展厅挂画浮空感）
        val outerRectF = layout.outerFrameRect.toRectF()
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(110, 0, 0, 0)
            setShadowLayer(canvasW * 0.036f, 0f, canvasW * 0.020f, Color.argb(180, 0, 0, 0))
        }
        canvas.drawRect(outerRectF, shadowPaint)

        // 3. 三材质实体 45° 斜接外框（顶/左受光面、右/底背光面 + 高光脊线 + 45° 拼角微缝）
        drawBeveledMuseumFrame(
            canvas = canvas,
            outer = outerRectF,
            inner = layout.innerFilletRect.toRectF(),
            palette = palette,
        )

        // 4. 极细金属内衬线（Gallery Inner Fillet）
        val filletPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = palette.filletAccentArgb
        }
        canvas.drawRect(layout.innerFilletRect.toRectF(), filletPaint)

        // 5. 博物馆级微色温无酸棉纸卡纸（Passe-Partout）
        val matRectF = layout.matBoardRect.toRectF()
        val matPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = LinearGradient(
                matRectF.left,
                matRectF.top,
                matRectF.right,
                matRectF.bottom,
                palette.matSurfaceArgb,
                darkenArgb(palette.matSurfaceArgb, 0.97f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(matRectF, matPaint)

        // 6. 45° 斜切卡纸内窗纸芯（顶/左背光微嵌阴影 + 底/右受光纸芯高光）
        drawMatBevelWindow(
            canvas = canvas,
            bevelOuter = layout.bevelRect.toRectF(),
            photoInner = layout.photoWindowRect.toRectF(),
            palette = palette,
        )

        // 7. 照片内窗（无畸变等比对齐绘制 + 极克制内嵌微阴影）
        val photoDestRectF = layout.photoWindowRect.toRectF()
        val srcCrop = EditorialShareCardContract.computeCenterFitSourceRect(
            srcWidthPx = photoBitmap.width,
            srcHeightPx = photoBitmap.height,
            destAspectRatio = layout.clampedAspectRatio,
        )
        val srcRect = Rect(
            srcCrop.left.roundToInt().coerceIn(0, photoBitmap.width - 1),
            srcCrop.top.roundToInt().coerceIn(0, photoBitmap.height - 1),
            srcCrop.right.roundToInt().coerceIn(1, photoBitmap.width),
            srcCrop.bottom.roundToInt().coerceIn(1, photoBitmap.height),
        )
        val photoPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        canvas.drawBitmap(photoBitmap, srcRect, photoDestRectF, photoPaint)

        // 照片内窗顶/左微弱卡纸投射内槽影（增强纸框立体层次）
        val innerShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = Color.argb(46, 0, 0, 0)
        }
        canvas.drawRect(photoDestRectF, innerShadowPaint)

        // 8. 底部衬线标题区（仅在有标题时排印，无标题自动留白）
        if (layout.hasTitle && title.isNotEmpty()) {
            val serifTypeface = loadTypefaceOrFallback(context, R.font.lxgw_wenkai, Typeface.SERIF)
            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                color = palette.titleTextArgb
                textSize = layout.titleFontSizePx
                typeface = serifTypeface
                letterSpacing = 0.04f
            }
            val titleMaxWidth = layout.titleAreaRect.width.roundToInt().coerceAtLeast(1)
            val staticLayout = StaticLayout.Builder
                .obtain(title, 0, title.length, titlePaint, titleMaxWidth)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setMaxLines(2)
                .setEllipsize(TextUtils.TruncateAt.END)
                .setLineSpacing(0f, 1.24f)
                .build()
            val textTop = layout.titleAreaRect.top +
                ((layout.titleAreaRect.height - staticLayout.height) * 0.5f).coerceAtLeast(0f)
            canvas.save()
            canvas.translate(layout.titleAreaRect.left, textTop)
            staticLayout.draw(canvas)
            canvas.restore()
        }

        // 9. 极细建筑水平分割线（1px 暖象牙微透线）
        val hairlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.hairlineRuleArgb
            strokeWidth = 1.5f
        }
        canvas.drawLine(
            layout.outerFrameRect.left,
            layout.hairlineRuleY,
            layout.outerFrameRect.right,
            layout.hairlineRuleY,
            hairlinePaint,
        )

        // 10. 底部单行 tnum 光学 Colophon 印记（居中微字距等宽排印）
        if (colophon.isNotEmpty()) {
            val monoTypeface = loadTypefaceOrFallback(context, R.font.jetbrains_mono, Typeface.MONOSPACE)
            val colophonPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                color = palette.colophonTextArgb
                textSize = layout.colophonFontSizePx
                typeface = monoTypeface
                fontFeatureSettings = "tnum"
                letterSpacing = 0.09f
                textAlign = Paint.Align.CENTER
            }
            val ellipsizedColophon = TextUtils.ellipsize(
                colophon,
                colophonPaint,
                layout.colophonAreaRect.width,
                TextUtils.TruncateAt.END,
            ).toString()
            val fm = colophonPaint.fontMetrics
            val baselineY = layout.colophonAreaRect.centerY - (fm.ascent + fm.descent) * 0.5f
            canvas.drawText(
                ellipsizedColophon,
                layout.colophonAreaRect.centerX,
                baselineY,
                colophonPaint,
            )
        }
    }

    private fun drawBeveledMuseumFrame(
        canvas: Canvas,
        outer: RectF,
        inner: RectF,
        palette: EditorialShareCardPalette,
    ) {
        val facePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

        // 顶边梯形（受光主冠面）
        val topPath = Path().apply {
            moveTo(outer.left, outer.top)
            lineTo(outer.right, outer.top)
            lineTo(inner.right, inner.top)
            lineTo(inner.left, inner.top)
            close()
        }
        facePaint.shader = LinearGradient(
            outer.left,
            outer.top,
            outer.left,
            inner.top,
            palette.frameOuterArgb,
            palette.frameMidArgb,
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(topPath, facePaint)

        // 左边梯形（次受光面）
        val leftPath = Path().apply {
            moveTo(outer.left, outer.top)
            lineTo(inner.left, inner.top)
            lineTo(inner.left, inner.bottom)
            lineTo(outer.left, outer.bottom)
            close()
        }
        facePaint.shader = LinearGradient(
            outer.left,
            outer.top,
            inner.left,
            outer.top,
            palette.frameOuterArgb,
            palette.frameMidArgb,
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(leftPath, facePaint)

        // 右边梯形（柔和背光面）
        val rightPath = Path().apply {
            moveTo(outer.right, outer.top)
            lineTo(outer.right, outer.bottom)
            lineTo(inner.right, inner.bottom)
            lineTo(inner.right, inner.top)
            close()
        }
        facePaint.shader = LinearGradient(
            inner.right,
            outer.top,
            outer.right,
            outer.top,
            palette.frameMidArgb,
            palette.frameShadowArgb,
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(rightPath, facePaint)

        // 底边梯形（沉稳暗面）
        val bottomPath = Path().apply {
            moveTo(inner.left, inner.bottom)
            lineTo(inner.right, inner.bottom)
            lineTo(outer.right, outer.bottom)
            lineTo(outer.left, outer.bottom)
            close()
        }
        facePaint.shader = LinearGradient(
            outer.left,
            inner.bottom,
            outer.left,
            outer.bottom,
            palette.frameMidArgb,
            palette.frameShadowArgb,
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(bottomPath, facePaint)

        // 四角 45° 斜接拼角微缝
        val seamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.frameMiterSeamArgb
            strokeWidth = 1.5f
        }
        canvas.drawLine(outer.left, outer.top, inner.left, inner.top, seamPaint)
        canvas.drawLine(outer.right, outer.top, inner.right, inner.top, seamPaint)
        canvas.drawLine(outer.left, outer.bottom, inner.left, inner.bottom, seamPaint)
        canvas.drawLine(outer.right, outer.bottom, inner.right, inner.bottom, seamPaint)

        // 外框顶/左射灯切线高光脊
        val ridgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(
                110,
                Color.red(palette.frameHighlightArgb),
                Color.green(palette.frameHighlightArgb),
                Color.blue(palette.frameHighlightArgb),
            )
            strokeWidth = 2f
        }
        canvas.drawLine(outer.left + 1f, outer.top + 1f, outer.right - 1f, outer.top + 1f, ridgePaint)
        canvas.drawLine(outer.left + 1f, outer.top + 1f, outer.left + 1f, outer.bottom - 1f, ridgePaint)
    }

    private fun drawMatBevelWindow(
        canvas: Canvas,
        bevelOuter: RectF,
        photoInner: RectF,
        palette: EditorialShareCardPalette,
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

        // 顶/左 45° 内斜切背光微阴影
        paint.color = palette.bevelShadowArgb
        val topBevel = Path().apply {
            moveTo(bevelOuter.left, bevelOuter.top)
            lineTo(bevelOuter.right, bevelOuter.top)
            lineTo(photoInner.right, photoInner.top)
            lineTo(photoInner.left, photoInner.top)
            close()
        }
        val leftBevel = Path().apply {
            moveTo(bevelOuter.left, bevelOuter.top)
            lineTo(photoInner.left, photoInner.top)
            lineTo(photoInner.left, photoInner.bottom)
            lineTo(bevelOuter.left, bevelOuter.bottom)
            close()
        }
        canvas.drawPath(topBevel, paint)
        canvas.drawPath(leftBevel, paint)

        // 底/右 45° 内斜切无酸纸芯受光高光
        paint.color = palette.bevelHighlightArgb
        val bottomBevel = Path().apply {
            moveTo(photoInner.left, photoInner.bottom)
            lineTo(photoInner.right, photoInner.bottom)
            lineTo(bevelOuter.right, bevelOuter.bottom)
            lineTo(bevelOuter.left, bevelOuter.bottom)
            close()
        }
        val rightBevel = Path().apply {
            moveTo(bevelOuter.right, bevelOuter.top)
            lineTo(bevelOuter.right, bevelOuter.bottom)
            lineTo(photoInner.right, photoInner.bottom)
            lineTo(photoInner.right, photoInner.top)
            close()
        }
        canvas.drawPath(bottomBevel, paint)
        canvas.drawPath(rightBevel, paint)
    }

    private fun decodeAndOrientSampledPhoto(
        filePath: String,
        sampleSize: Int,
        orientation: Int,
    ): Bitmap? {
        val decoded = BitmapFactory.decodeFile(
            filePath,
            BitmapFactory.Options().apply {
                inSampleSize = sampleSize.coerceAtLeast(1)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            },
        ) ?: return null

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
        }
        if (matrix.isIdentity) return decoded
        return try {
            val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            if (rotated !== decoded && !decoded.isRecycled) {
                decoded.recycle()
            }
            rotated
        } catch (t: Throwable) {
            if (!decoded.isRecycled) decoded.recycle()
            throw t
        }
    }

    private fun loadTypefaceOrFallback(
        context: Context,
        fontResId: Int,
        fallback: Typeface,
    ): Typeface {
        return runCatching { ResourcesCompat.getFont(context, fontResId) }.getOrNull() ?: fallback
    }

    private fun pruneStaleCardCache(cacheDir: File, maxKeep: Int) {
        val files = cacheDir.listFiles { f -> f.isFile && !f.name.endsWith(".tmp") } ?: return
        if (files.size <= maxKeep) return
        files.sortedByDescending { it.lastModified() }
            .drop(maxKeep)
            .forEach { old -> runCatching { old.delete() } }
    }

    private fun darkenArgb(argb: Int, factor: Float): Int {
        val r = (Color.red(argb) * factor).roundToInt().coerceIn(0, 255)
        val g = (Color.green(argb) * factor).roundToInt().coerceIn(0, 255)
        val b = (Color.blue(argb) * factor).roundToInt().coerceIn(0, 255)
        return Color.argb(Color.alpha(argb), r, g, b)
    }

    private fun ShareCardRect.toRectF(): RectF = RectF(left, top, right, bottom)
}
