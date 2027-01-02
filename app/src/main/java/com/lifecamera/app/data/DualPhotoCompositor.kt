package com.lifecamera.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import androidx.exifinterface.media.ExifInterface
import com.lifecamera.app.camera.ViewfinderAspectContract
import com.lifecamera.app.camera.ViewfinderCropRect
import com.lifecamera.app.ui.camera.DualCameraContract
import com.lifecamera.app.ui.camera.DualCameraOpticalBezelContract
import com.lifecamera.app.ui.camera.DualCameraSeamlessHandoffAndCompositeContract
import com.lifecamera.app.ui.camera.DualLayoutShape
import com.lifecamera.app.ui.camera.DualPipPhysicsContract
import com.lifecamera.app.ui.camera.DualSplitScreenCraftContract
import com.lifecamera.app.ui.camera.DualViewportRect
import com.lifecamera.app.ui.camera.FilmColorScienceContract
import com.lifecamera.app.ui.camera.FilmStyle
import com.lifecamera.app.ui.camera.PipAnchor
import com.lifecamera.app.ui.camera.PipCorner
import com.lifecamera.app.ui.camera.PipNormalizedCorner
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 纯整数源图裁切框（JVM 可单测）。
 */
data class CenterCropRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = (right - left).coerceAtLeast(1)
    val height: Int get() = (bottom - top).coerceAtLeast(1)
}

/**
 * 双摄成片光学玻璃镜框与分屏隔断分辨率自适应参数（纯 Kotlin，JVM 可单测）：
 * - 按 `min(outputWidth, outputHeight) / 360dp` 严格等比换算，确保 `1080px` / `2048px` / `3000px` / `4000px`
 *   不同分辨率成片均保持与第 6 轮实时取景器像素级一致的精致光学比例，绝不糊成粗黑边。
 */
data class DualOpticalFrameMetrics(
    val pxPerDp: Float,
    val outerRimPx: Float,
    val innerSeamPx: Float,
    val ambientShadowExpandPx: Float,
    val ambientShadowOffsetYPx: Float,
    val ambientShadowLayers: Int,
    val contactShadowExpandPx: Float,
    val contactShadowOffsetYPx: Float,
    val topGrazingHeightRatio: Float,
    val splitDividerTotalPx: Float,
    val splitOpticalBarPx: Float,
)

/**
 * 双摄成片完整几何布局快照（纯 Kotlin，JVM 可单测）：
 * 统一描述主图居中无畸变裁剪区、5 种双摄形态（3 种 PiP + 2 种 50/50 分屏）与四角锚点精确坐标及光学边框参数。
 */
data class DualCompositeLayout(
    val outputWidth: Int,
    val outputHeight: Int,
    val primaryCropRect: ViewfinderCropRect,
    val shape: DualLayoutShape,
    val anchor: PipAnchor,
    val pipRect: DualViewportRect?,
    val pipCornerRadiusPx: Float,
    val splitPrimaryRect: DualViewportRect?,
    val splitSecondaryRect: DualViewportRect?,
    val splitDividerRect: DualViewportRect?,
    val opticalMetrics: DualOpticalFrameMetrics,
    val pipCorner: PipCorner = PipCorner.fromPipAnchor(anchor),
    val normalizedPipCorner: PipNormalizedCorner = DualPipPhysicsContract.computeNormalizedCorner(pipCorner),
)

/**
 * 双摄光学玻璃镜框成片几何与光学参数纯 Kotlin 契约（支持 JVM 全维度单元测试）。
 */
object DualCompositeGeometryContract {
    const val REFERENCE_SHORT_EDGE_DP: Float = 360f
    const val AMBIENT_SHADOW_LAYERS: Int = 5
    const val TOP_GRAZING_HEIGHT_RATIO: Float = 0.42f
    const val CONTACT_ELEVATION_DP: Float = 3.5f

    /**
     * 计算主图按目标纵横比（Pico `1:1` / Pro `3:4`）居中无畸变裁剪矩形（严格复用 [ViewfinderAspectContract]）。
     */
    fun computePrimaryCropRect(
        srcWidth: Int,
        srcHeight: Int,
        targetAspectRatio: Float,
    ): ViewfinderCropRect {
        return ViewfinderAspectContract.computeCenterCropRect(
            srcWidth = srcWidth,
            srcHeight = srcHeight,
            targetAspectRatio = targetAspectRatio,
        )
    }

    /**
     * 按成片输出尺寸等比换算双层光学边框（外层 `0.75dp` 冷银掠射 + 内层 `1.0dp` 深暗装配缝）、
     * 双层投影（环境扩散影 + 近场接触影）及 50/50 阳极氧化分屏隔断条像素宽度。
     */
    fun computeOpticalFrameMetrics(
        outputWidth: Int,
        outputHeight: Int,
    ): DualOpticalFrameMetrics {
        val shortEdge = min(outputWidth.coerceAtLeast(1), outputHeight.coerceAtLeast(1)).toFloat()
        val pxPerDp = (shortEdge / REFERENCE_SHORT_EDGE_DP).coerceAtLeast(0.5f)
        val outerRimPx = (DualCameraContract.PIP_OUTER_RIM_DP * pxPerDp).coerceAtLeast(1.0f)
        val innerSeamPx = (DualCameraContract.PIP_INNER_SEAM_DP * pxPerDp).coerceAtLeast(1.25f)
        val ambientExpandPx = (DualCameraContract.PIP_REST_ELEVATION_DP * pxPerDp * 0.72f).coerceAtLeast(4.0f)
        val ambientOffsetYPx = (DualCameraContract.PIP_REST_ELEVATION_DP * pxPerDp * 0.36f).coerceAtLeast(2.0f)
        val contactExpandPx = (CONTACT_ELEVATION_DP * pxPerDp * 0.65f).coerceAtLeast(2.0f)
        val contactOffsetYPx = (CONTACT_ELEVATION_DP * pxPerDp * 0.42f).coerceAtLeast(1.0f)
        val splitOpticalBarPx = (DualCameraContract.SPLIT_OPTICAL_BAR_DP * pxPerDp).coerceAtLeast(1.5f)
        val splitDividerTotalPx = (DualCameraContract.SPLIT_DIVIDER_DP * pxPerDp).coerceAtLeast(splitOpticalBarPx + 1.0f)

        return DualOpticalFrameMetrics(
            pxPerDp = pxPerDp,
            outerRimPx = outerRimPx,
            innerSeamPx = innerSeamPx,
            ambientShadowExpandPx = ambientExpandPx,
            ambientShadowOffsetYPx = ambientOffsetYPx,
            ambientShadowLayers = AMBIENT_SHADOW_LAYERS,
            contactShadowExpandPx = contactExpandPx,
            contactShadowOffsetYPx = contactOffsetYPx,
            topGrazingHeightRatio = TOP_GRAZING_HEIGHT_RATIO,
            splitDividerTotalPx = splitDividerTotalPx,
            splitOpticalBarPx = splitOpticalBarPx,
        )
    }

    /**
     * 基于原始主图尺寸与目标纵横比计算完整成片合成布局（自动限制长边不超过 [maxLongEdge] 防 OOM）。
     */
    fun computeLayout(
        primaryWidth: Int,
        primaryHeight: Int,
        shape: DualLayoutShape,
        anchor: PipAnchor,
        targetAspectRatio: Float? = null,
        maxLongEdge: Int = DualPhotoCompositorContract.MAX_OUTPUT_LONG_EDGE,
        pipCorner: PipCorner = PipCorner.fromPipAnchor(anchor),
        primaryIsBack: Boolean = true,
    ): DualCompositeLayout {
        val safeW = primaryWidth.coerceAtLeast(1)
        val safeH = primaryHeight.coerceAtLeast(1)
        val effectiveAspect = if (targetAspectRatio != null && targetAspectRatio > 0.01f) {
            targetAspectRatio
        } else {
            safeW.toFloat() / safeH.toFloat()
        }
        val primaryCrop = computePrimaryCropRect(safeW, safeH, effectiveAspect)
        val (outW, outH) = DualPhotoCompositorContract.computeOutputDimensions(
            primaryWidth = safeW,
            primaryHeight = safeH,
            maxLongEdge = maxLongEdge,
            targetAspectRatio = targetAspectRatio,
        )
        return buildLayoutForResolvedDimensions(
            outputWidth = outW,
            outputHeight = outH,
            primaryCropRect = primaryCrop,
            shape = shape,
            anchor = pipCorner.toPipAnchor(),
            pipCorner = pipCorner,
            primaryIsBack = primaryIsBack,
        )
    }

    /**
     * 直接针对指定输出分辨率（例如 `1080x1080`、`3000x4000`）计算完整几何与光学布局，便于跨分辨率精度校验。
     */
    fun computeLayoutForOutputSize(
        outputWidth: Int,
        outputHeight: Int,
        shape: DualLayoutShape,
        anchor: PipAnchor,
        pipCorner: PipCorner = PipCorner.fromPipAnchor(anchor),
        primaryIsBack: Boolean = true,
    ): DualCompositeLayout {
        val safeW = outputWidth.coerceAtLeast(1)
        val safeH = outputHeight.coerceAtLeast(1)
        val crop = ViewfinderCropRect(left = 0, top = 0, right = safeW, bottom = safeH)
        return buildLayoutForResolvedDimensions(
            outputWidth = safeW,
            outputHeight = safeH,
            primaryCropRect = crop,
            shape = shape,
            anchor = pipCorner.toPipAnchor(),
            pipCorner = pipCorner,
            primaryIsBack = primaryIsBack,
        )
    }

    /**
     * 计算副图进入目标区域（PiP 悬浮窗或 50/50 分屏副半幅）时的无畸变居中裁切源矩形。
     */
    fun computeSecondaryCropRect(
        secondaryWidth: Int,
        secondaryHeight: Int,
        layout: DualCompositeLayout,
    ): CenterCropRect {
        val targetRect = if (layout.shape.isSplit) {
            layout.splitSecondaryRect ?: DualViewportRect(0f, 0f, layout.outputWidth.toFloat(), layout.outputHeight.toFloat())
        } else {
            layout.pipRect ?: DualViewportRect(0f, 0f, layout.outputWidth.toFloat(), layout.outputHeight.toFloat())
        }
        return DualPhotoCompositorContract.computeCenterCropSourceRect(
            srcWidth = secondaryWidth,
            srcHeight = secondaryHeight,
            dstWidth = targetRect.width,
            dstHeight = targetRect.height,
        )
    }

    private fun buildLayoutForResolvedDimensions(
        outputWidth: Int,
        outputHeight: Int,
        primaryCropRect: ViewfinderCropRect,
        shape: DualLayoutShape,
        anchor: PipAnchor,
        pipCorner: PipCorner = PipCorner.fromPipAnchor(anchor),
        primaryIsBack: Boolean = true,
    ): DualCompositeLayout {
        val optical = computeOpticalFrameMetrics(outputWidth, outputHeight)
        val outWf = outputWidth.toFloat()
        val outHf = outputHeight.toFloat()
        val normalizedCorner = DualPipPhysicsContract.computeNormalizedCorner(pipCorner)

        return if (shape.isSplit) {
            val shortEdgePx = min(outputWidth, outputHeight)
            val seamWidthPx = DualSplitScreenCraftContract.computeCompositeSeamWidthPx(shortEdgePx)
            val isVerticalSplit = shape == DualLayoutShape.SPLIT_VERTICAL
            val splitAxisPx = if (isVerticalSplit) outHf else outWf
            val seamNormalized = seamWidthPx.toFloat() / splitAxisPx.coerceAtLeast(1f)
            val (backPaneNorm, frontPaneNorm) = DualSplitScreenCraftContract.resolveSplitPanesNormalized(
                isVerticalSplit = isVerticalSplit,
                primaryIsBack = primaryIsBack,
                seamNormalizedThickness = seamNormalized,
            )
            val primaryPaneNorm = if (primaryIsBack) backPaneNorm else frontPaneNorm
            val secondaryPaneNorm = if (primaryIsBack) frontPaneNorm else backPaneNorm
            val firstRect = primaryPaneNorm.toViewportRect(outWf, outHf)
            val secondRect = secondaryPaneNorm.toViewportRect(outWf, outHf)
            val dividerRect = if (isVerticalSplit) {
                DualViewportRect(
                    left = 0f,
                    top = firstRect.bottom,
                    width = outWf,
                    height = (secondRect.top - firstRect.bottom).coerceAtLeast(1f),
                )
            } else {
                DualViewportRect(
                    left = firstRect.right,
                    top = 0f,
                    width = (secondRect.left - firstRect.right).coerceAtLeast(1f),
                    height = outHf,
                )
            }
            DualCompositeLayout(
                outputWidth = outputWidth,
                outputHeight = outputHeight,
                primaryCropRect = primaryCropRect,
                shape = shape,
                anchor = anchor,
                pipRect = null,
                pipCornerRadiusPx = 0f,
                splitPrimaryRect = firstRect,
                splitSecondaryRect = secondRect,
                splitDividerRect = dividerRect,
                opticalMetrics = optical,
                pipCorner = pipCorner,
                normalizedPipCorner = normalizedCorner,
            )
        } else {
            val targetGeometry = DualPipPhysicsContract.resolveShapeGeometry(
                shape = shape,
                containerAspectRatio = outWf / outHf.coerceAtLeast(1f),
            )
            val aligned = DualCameraSeamlessHandoffAndCompositeContract.computeAlignedDualLayout(
                shape = shape,
                corner = pipCorner,
                containerWidth = outWf,
                containerHeight = outHf,
                primaryIsBack = primaryIsBack,
                safeSideRatio = DualPhotoCompositorContract.PIP_SAFE_SIDE_RATIO,
                safeTopRatio = DualPhotoCompositorContract.PIP_SAFE_TOP_RATIO,
                safeBottomRatio = DualPhotoCompositorContract.PIP_SAFE_BOTTOM_RATIO,
            )
            val normPip = aligned.pipNormalizedRect!!
            val rawPipRect = normPip.toViewportRect(outWf, outHf)
            val pipRect = if (rawPipRect.width < 20f || rawPipRect.height < 20f) {
                val safeSide = outWf * DualPhotoCompositorContract.PIP_SAFE_SIDE_RATIO
                val safeTop = outHf * DualPhotoCompositorContract.PIP_SAFE_TOP_RATIO
                val safeBottom = outHf * DualPhotoCompositorContract.PIP_SAFE_BOTTOM_RATIO
                val pipW = rawPipRect.width.coerceAtLeast(20f)
                val pipH = rawPipRect.height.coerceAtLeast(20f)
                val pipBounds = DualPipPhysicsContract.computePipBounds(
                    containerWidthPx = outWf,
                    containerHeightPx = outHf,
                    pipWidthPx = pipW,
                    pipHeightPx = pipH,
                    safeStartPx = safeSide,
                    safeEndPx = safeSide,
                    safeTopPx = safeTop,
                    safeBottomPx = safeBottom,
                )
                val (pipLeft, pipTop) = DualPipPhysicsContract.computeCornerPosition(
                    corner = pipCorner,
                    bounds = pipBounds,
                )
                DualViewportRect(left = pipLeft, top = pipTop, width = pipW, height = pipH)
            } else {
                rawPipRect
            }
            val cornerRadius = min(pipRect.width, pipRect.height) * targetGeometry.cornerRadiusFraction
            DualCompositeLayout(
                outputWidth = outputWidth,
                outputHeight = outputHeight,
                primaryCropRect = primaryCropRect,
                shape = shape,
                anchor = anchor,
                pipRect = pipRect,
                pipCornerRadiusPx = cornerRadius,
                splitPrimaryRect = null,
                splitSecondaryRect = null,
                splitDividerRect = null,
                opticalMetrics = optical,
                pipCorner = pipCorner,
                normalizedPipCorner = normalizedCorner,
            )
        }
    }
}

/**
 * 双摄合成单摄回退与失败原因码（纯 Kotlin，JVM 可单测）：
 * - 当副摄超时、缺失或解码失败时，明确回退至真实主摄单图，绝不伪造镜像假双摄图；
 * - 上层可依据 [gentleNoticeZh] 向用户发出克制温和提示。
 */
enum class DualFallbackReason(
    val isSingleCameraFallback: Boolean,
    val gentleNoticeZh: String?,
) {
    /** 正常双摄合成，未发生单摄回退。 */
    NONE(
        isSingleCameraFallback = false,
        gentleNoticeZh = null,
    ),

    /** 副摄未就绪（抓拍超时、取消或未产出副摄文件）。 */
    SECONDARY_NOT_PROVIDED(
        isSingleCameraFallback = true,
        gentleNoticeZh = DualPhotoCompositorContract.SINGLE_CAMERA_FALLBACK_NOTICE_ZH,
    ),

    /** 副摄文件不存在或为空文件（0 字节）。 */
    SECONDARY_FILE_MISSING_OR_EMPTY(
        isSingleCameraFallback = true,
        gentleNoticeZh = DualPhotoCompositorContract.SINGLE_CAMERA_FALLBACK_NOTICE_ZH,
    ),

    /** 副摄文件存在但解码失败或数据损坏。 */
    SECONDARY_DECODE_FAILED(
        isSingleCameraFallback = true,
        gentleNoticeZh = DualPhotoCompositorContract.SINGLE_CAMERA_FALLBACK_NOTICE_ZH,
    ),

    /** 主摄文件解码失败，无法产出成片。 */
    PRIMARY_DECODE_FAILED(
        isSingleCameraFallback = false,
        gentleNoticeZh = null,
    ),

    /** 成片编码或磁盘落盘失败。 */
    OUTPUT_WRITE_FAILED(
        isSingleCameraFallback = false,
        gentleNoticeZh = null,
    ),
}

/**
 * 双摄合成落盘结果契约（纯 Kotlin，JVM 可单测）：
 * 明确暴露是否回退至单摄（[fellBackToSingleCamera]）、回退原因码（[fallbackReason]）、
 * 用户温和提示（[fallbackNotice]）以及主副两路原图路径，供上层提示与详情页无损互换视角使用。
 */
data class DualCompositeResult(
    val outputFile: File?,
    val fellBackToSingleCamera: Boolean,
    val fallbackReason: DualFallbackReason,
    val fallbackNotice: String? = fallbackReason.gentleNoticeZh,
    val primarySourcePath: String? = null,
    val secondarySourcePath: String? = null,
    val widthPx: Int = 0,
    val heightPx: Int = 0,
) {
    val isSuccess: Boolean
        get() = outputFile != null && outputFile.exists() && outputFile.length() > 0L

    val canSwapPerspectives: Boolean
        get() = isSuccess &&
            !fellBackToSingleCamera &&
            fallbackReason == DualFallbackReason.NONE &&
            !primarySourcePath.isNullOrBlank() &&
            !secondarySourcePath.isNullOrBlank()
}

/**
 * 双摄原图互换离屏合成布局规格（纯 Kotlin，JVM 可单测）：
 * - [swapped] 默认为 `true`（主图与画中画副窗 / 分屏半幅互换视角）；
 * - 调用 [toggled] 可在原始视角与互换视角间无损往返切换。
 */
data class DualSwapLayoutSpec(
    val shape: DualLayoutShape = DualLayoutShape.SQUIRCLE,
    val anchor: PipAnchor = PipAnchor.TOP_END,
    val pipCorner: PipCorner = PipCorner.fromPipAnchor(anchor),
    val primaryIsFront: Boolean = false,
    val secondaryIsFront: Boolean = true,
    val targetAspectRatio: Float? = null,
    val filmStyle: FilmStyle? = null,
    val swapped: Boolean = true,
    val maxLongEdge: Int = DualPhotoCompositorContract.MAX_OUTPUT_LONG_EDGE,
) {
    fun toggled(): DualSwapLayoutSpec = copy(swapped = !swapped)
}

/**
 * 双摄伴生主副原图元数据契约（纯 Kotlin，JVM 可单测）：
 * 用于在不修改外部存储表结构的前提下，表达主副两路原图路径与合成布局的完整关联。
 */
data class DualCompanionSources(
    val primaryPath: String,
    val secondaryPath: String,
    val layoutSpec: DualSwapLayoutSpec = DualSwapLayoutSpec(swapped = false),
)

/**
 * 双摄主副原图路径校验状态码（纯 Kotlin，JVM 可单测）。
 */
enum class DualSourceValidationStatus {
    VALID,
    PRIMARY_PATH_BLANK,
    SECONDARY_PATH_BLANK,
    SAME_SOURCE_PATH,
    PRIMARY_FILE_MISSING_OR_EMPTY,
    SECONDARY_FILE_MISSING_OR_EMPTY,
}

/**
 * 双摄主副原图路径校验结果（纯 Kotlin，JVM 可单测）。
 */
data class DualSourceValidationResult(
    val isValid: Boolean,
    val status: DualSourceValidationStatus,
    val primaryPath: String?,
    val secondaryPath: String?,
    val reasonMessage: String? = null,
)

/**
 * 主副视角互换绑定解析结果（纯 Kotlin，JVM 可单测）：
 * 精确映射互换后用于主画布与副窗的实际原图路径、水平镜像与前后置标志。
 */
data class DualResolvedSwapBinding(
    val effectivePrimaryPath: String,
    val effectiveSecondaryPath: String,
    val mirrorPrimary: Boolean,
    val mirrorSecondary: Boolean,
    val primaryIsBack: Boolean,
    val isSwapped: Boolean,
)

/**
 * 同框高清合成管线纯数学契约（支持 JVM 单测校验，向后兼容既有测试调用）。
 */
object DualPhotoCompositorContract {
    const val MAX_OUTPUT_LONG_EDGE: Int = 2048
    const val JPEG_QUALITY: Int = 95
    const val REFERENCE_VIEWPORT_WIDTH_DP: Float = 360f
    const val PIP_SAFE_SIDE_RATIO: Float = 0.045f
    const val PIP_SAFE_TOP_RATIO: Float = 0.055f
    const val PIP_SAFE_BOTTOM_RATIO: Float = 0.065f
    const val SINGLE_CAMERA_FALLBACK_NOTICE_ZH: String = "副摄未就绪，已保存主摄单图"

    /**
     * 按原图纵横比（或显式指定的 [targetAspectRatio]）计算合成输出分辨率，长边限制在 [maxLongEdge] 以内，保证高清且不 OOM。
     */
    fun computeOutputDimensions(
        primaryWidth: Int,
        primaryHeight: Int,
        maxLongEdge: Int = MAX_OUTPUT_LONG_EDGE,
        targetAspectRatio: Float? = null,
    ): Pair<Int, Int> {
        val rawW = primaryWidth.coerceAtLeast(1)
        val rawH = primaryHeight.coerceAtLeast(1)
        val (w, h) = if (targetAspectRatio != null && targetAspectRatio > 0.01f) {
            val crop = ViewfinderAspectContract.computeCenterCropRect(
                srcWidth = rawW,
                srcHeight = rawH,
                targetAspectRatio = targetAspectRatio,
            )
            crop.width to crop.height
        } else {
            rawW to rawH
        }
        val limit = maxLongEdge.coerceAtLeast(256)
        val longEdge = maxOf(w, h)
        if (longEdge <= limit) return w to h
        val scale = limit.toFloat() / longEdge.toFloat()
        val outW = (w * scale).roundToInt().coerceAtLeast(1)
        val outH = (h * scale).roundToInt().coerceAtLeast(1)
        return outW to outH
    }

    /**
     * 计算无拉伸 Center-Crop 源图裁切区域。
     */
    fun computeCenterCropSourceRect(
        srcWidth: Int,
        srcHeight: Int,
        dstWidth: Float,
        dstHeight: Float,
    ): CenterCropRect {
        val sw = srcWidth.coerceAtLeast(1)
        val sh = srcHeight.coerceAtLeast(1)
        val srcAspect = sw.toFloat() / sh.toFloat()
        val dstAspect = (dstWidth.coerceAtLeast(1f)) / (dstHeight.coerceAtLeast(1f))

        return if (srcAspect > dstAspect) {
            val cropW = (sh * dstAspect).roundToInt().coerceIn(1, sw)
            val left = ((sw - cropW) / 2).coerceAtLeast(0)
            CenterCropRect(left = left, top = 0, right = left + cropW, bottom = sh)
        } else {
            val cropH = (sw / dstAspect).roundToInt().coerceIn(1, sh)
            val top = ((sh - cropH) / 2).coerceAtLeast(0)
            CenterCropRect(left = 0, top = top, right = sw, bottom = top + cropH)
        }
    }

    /** 前置镜头成片自动水平镜像，保证所见即所得。 */
    fun shouldMirrorHorizontally(isFrontCamera: Boolean): Boolean = isFrontCamera

    /** 将取景器中的 dp 线宽等比换算至高清成片像素线宽。 */
    fun computeProportionalStrokePx(
        outputWidth: Int,
        baseDp: Float = DualCameraContract.PIP_BORDER_DP,
        referenceWidthDp: Float = REFERENCE_VIEWPORT_WIDTH_DP,
    ): Float {
        return (outputWidth.coerceAtLeast(1) * (baseDp / referenceWidthDp.coerceAtLeast(1f)))
            .coerceAtLeast(1.5f)
    }

    /**
     * 校验主副两路原图路径是否具备无损互换合成条件：
     * 1. 主副路径均非空；
     * 2. 规范化后的主副路径不得指向同一文件（防止把同一张图误绑定成伪双摄）；
     * 3. 当 [checkFileExistence] 为 `true` 时，校验两路原图文件均真实存在且字节数大于 0。
     */
    fun validateDualSourcePaths(
        primaryPath: String?,
        secondaryPath: String?,
        checkFileExistence: Boolean = true,
    ): DualSourceValidationResult {
        val trimmedPrimary = primaryPath?.trim()
        if (trimmedPrimary.isNullOrEmpty()) {
            return DualSourceValidationResult(
                isValid = false,
                status = DualSourceValidationStatus.PRIMARY_PATH_BLANK,
                primaryPath = primaryPath,
                secondaryPath = secondaryPath,
                reasonMessage = "主摄原图路径为空",
            )
        }
        val trimmedSecondary = secondaryPath?.trim()
        if (trimmedSecondary.isNullOrEmpty()) {
            return DualSourceValidationResult(
                isValid = false,
                status = DualSourceValidationStatus.SECONDARY_PATH_BLANK,
                primaryPath = trimmedPrimary,
                secondaryPath = secondaryPath,
                reasonMessage = "副摄原图路径为空",
            )
        }
        if (normalizePathForComparison(trimmedPrimary) == normalizePathForComparison(trimmedSecondary)) {
            return DualSourceValidationResult(
                isValid = false,
                status = DualSourceValidationStatus.SAME_SOURCE_PATH,
                primaryPath = trimmedPrimary,
                secondaryPath = trimmedSecondary,
                reasonMessage = "主副原图路径相同，禁止伪造同源双摄",
            )
        }
        if (checkFileExistence) {
            val primaryFile = File(trimmedPrimary)
            if (!primaryFile.isFile || primaryFile.length() <= 0L) {
                return DualSourceValidationResult(
                    isValid = false,
                    status = DualSourceValidationStatus.PRIMARY_FILE_MISSING_OR_EMPTY,
                    primaryPath = trimmedPrimary,
                    secondaryPath = trimmedSecondary,
                    reasonMessage = "主摄原图文件不存在或为空",
                )
            }
            val secondaryFile = File(trimmedSecondary)
            if (!secondaryFile.isFile || secondaryFile.length() <= 0L) {
                return DualSourceValidationResult(
                    isValid = false,
                    status = DualSourceValidationStatus.SECONDARY_FILE_MISSING_OR_EMPTY,
                    primaryPath = trimmedPrimary,
                    secondaryPath = trimmedSecondary,
                    reasonMessage = "副摄原图文件不存在或为空",
                )
            }
        }
        return DualSourceValidationResult(
            isValid = true,
            status = DualSourceValidationStatus.VALID,
            primaryPath = trimmedPrimary,
            secondaryPath = trimmedSecondary,
            reasonMessage = null,
        )
    }

    /**
     * 根据 [DualSwapLayoutSpec] 解析互换视角后主画布与副窗的实际原图绑定及镜像规则（纯 Kotlin，JVM 可单测）。
     */
    fun resolveSwappedSourceBinding(
        primaryPath: String,
        secondaryPath: String,
        layoutSpec: DualSwapLayoutSpec,
    ): DualResolvedSwapBinding {
        val trimmedPrimary = primaryPath.trim()
        val trimmedSecondary = secondaryPath.trim()
        return if (layoutSpec.swapped) {
            DualResolvedSwapBinding(
                effectivePrimaryPath = trimmedSecondary,
                effectiveSecondaryPath = trimmedPrimary,
                mirrorPrimary = shouldMirrorHorizontally(layoutSpec.secondaryIsFront),
                mirrorSecondary = shouldMirrorHorizontally(layoutSpec.primaryIsFront),
                primaryIsBack = !layoutSpec.secondaryIsFront,
                isSwapped = true,
            )
        } else {
            DualResolvedSwapBinding(
                effectivePrimaryPath = trimmedPrimary,
                effectiveSecondaryPath = trimmedSecondary,
                mirrorPrimary = shouldMirrorHorizontally(layoutSpec.primaryIsFront),
                mirrorSecondary = shouldMirrorHorizontally(layoutSpec.secondaryIsFront),
                primaryIsBack = !layoutSpec.primaryIsFront,
                isSwapped = false,
            )
        }
    }

    private fun normalizePathForComparison(rawPath: String): String {
        val file = File(rawPath)
        return runCatching { file.canonicalPath }.getOrElse { file.absoluteFile.normalize().path }
    }
}

/**
 * 双摄成片光学玻璃镜框合成引擎 v2（ARGB_8888）：
 * - 100% WYSIWYG：主图严格按 Pico `1:1` / Pro `3:4` 居中无畸变裁剪，5 种形态与四角锚点像素级对齐实时取景器；
 * - 实体光学玻璃镜框：PiP 渲染双层柔和投影（扩散环境影 + 近场接触影）+ 顶部冷银光学掠射微光 + 内层 `1.0dp`
 *   等比深暗装配缝 + 外层 `0.75dp` 等比顶亮底暗冷银金属掠射描边；
 * - 精密 50/50 分屏：绘制黑曜石微衬缝与居中 `1.0dp` 阳极氧化暗金/黑曜石光学隔断条；
 * - EXIF 完整保真：无损复制主摄完整摄影/机身/GPS EXIF 元数据并将 `TAG_ORIENTATION` 规范化为 `ORIENTATION_NORMAL`；
 * - 防 OOM 严格资源管理：全部中间 `Bitmap` 均在 `try / finally` 中检查 `!isRecycled` 安全回收。
 */
object DualPhotoCompositor {

    /**
     * 向后兼容入口：解码主副文件并保存成片；若副摄不可用或解码失败，明确回退输出真实主摄单图（绝不伪造镜像图）。
     * 如需读取单摄回退状态、原因码与提示文案，请调用 [composeAndSaveDetailed]。
     */
    fun composeAndSave(
        context: Context,
        primaryFile: File,
        secondaryFile: File?,
        shape: DualLayoutShape,
        anchor: PipAnchor,
        primaryIsFront: Boolean,
        secondaryIsFront: Boolean,
        focalLengthMm: Int = 35,
        timestampMillis: Long = System.currentTimeMillis(),
        targetAspectRatio: Float? = null,
        filmStyle: FilmStyle? = null,
        pipCorner: PipCorner = PipCorner.fromPipAnchor(anchor),
    ): File? {
        return composeAndSaveDetailed(
            context = context,
            primaryFile = primaryFile,
            secondaryFile = secondaryFile,
            shape = shape,
            anchor = anchor,
            primaryIsFront = primaryIsFront,
            secondaryIsFront = secondaryIsFront,
            focalLengthMm = focalLengthMm,
            timestampMillis = timestampMillis,
            targetAspectRatio = targetAspectRatio,
            filmStyle = filmStyle,
            pipCorner = pipCorner,
        ).outputFile
    }

    /**
     * 解码主副文件并保存高清成片，返回完整 [DualCompositeResult]：
     * - 当副摄文件为空、缺失、0 字节或解码失败时，绝不伪造主摄镜像图，而是明确回退输出真实主摄单图，
     *   并在结果对象中暴露 `fellBackToSingleCamera = true`、精确原因码及温和提示文案；
     * - 正常双摄合成时返回 `fellBackToSingleCamera = false` 与主副原图路径，支持后续无损互换视角。
     */
    fun composeAndSaveDetailed(
        context: Context,
        primaryFile: File,
        secondaryFile: File?,
        shape: DualLayoutShape,
        anchor: PipAnchor,
        primaryIsFront: Boolean,
        secondaryIsFront: Boolean,
        focalLengthMm: Int = 35,
        timestampMillis: Long = System.currentTimeMillis(),
        targetAspectRatio: Float? = null,
        filmStyle: FilmStyle? = null,
        pipCorner: PipCorner = PipCorner.fromPipAnchor(anchor),
    ): DualCompositeResult {
        // 先提取主图完整 EXIF（包含焦距/光圈/ISO/快门/机身/镜头/时间/GPS）
        val sourceExifAttributes = PhotoStorage.readPreservedExifAttributes(primaryFile)
        val normalizedExifAttributes = PhotoStorage.normalizePreservedExifAttributes(
            sourceAttributes = sourceExifAttributes,
            fallbackFocalLengthMm = focalLengthMm,
            fallbackTimestampMillis = timestampMillis,
        )

        val primaryBitmap = decodeNormalizedBitmap(
            file = primaryFile,
            maxLongEdge = DualPhotoCompositorContract.MAX_OUTPUT_LONG_EDGE,
        ) ?: return DualCompositeResult(
            outputFile = null,
            fellBackToSingleCamera = false,
            fallbackReason = DualFallbackReason.PRIMARY_DECODE_FAILED,
            primarySourcePath = primaryFile.absolutePath,
            secondarySourcePath = secondaryFile?.absolutePath,
        )

        var secondaryBitmap: Bitmap? = null
        var composed: Bitmap? = null
        val fallbackReason: DualFallbackReason
        val fellBackToSingleCamera: Boolean
        try {
            val secondaryState: Pair<Bitmap?, DualFallbackReason> = when {
                secondaryFile == null -> null to DualFallbackReason.SECONDARY_NOT_PROVIDED
                !secondaryFile.exists() || secondaryFile.length() <= 0L -> {
                    null to DualFallbackReason.SECONDARY_FILE_MISSING_OR_EMPTY
                }
                else -> {
                    val decodedSecondary = decodeNormalizedBitmap(
                        file = secondaryFile,
                        maxLongEdge = DualPhotoCompositorContract.MAX_OUTPUT_LONG_EDGE,
                    )
                    if (decodedSecondary != null) {
                        decodedSecondary to DualFallbackReason.NONE
                    } else {
                        null to DualFallbackReason.SECONDARY_DECODE_FAILED
                    }
                }
            }
            secondaryBitmap = secondaryState.first
            fallbackReason = secondaryState.second
            fellBackToSingleCamera = secondaryBitmap == null

            composed = if (secondaryBitmap != null) {
                composeBitmaps(
                    primary = primaryBitmap,
                    secondary = secondaryBitmap,
                    shape = shape,
                    anchor = pipCorner.toPipAnchor(),
                    mirrorPrimary = DualPhotoCompositorContract.shouldMirrorHorizontally(primaryIsFront),
                    mirrorSecondary = DualPhotoCompositorContract.shouldMirrorHorizontally(secondaryIsFront),
                    targetAspectRatio = targetAspectRatio,
                    filmStyle = filmStyle,
                    pipCorner = pipCorner,
                    primaryIsBack = !primaryIsFront,
                )
            } else {
                // 副摄不可用或解码失败：绝不伪造镜像副窗，直接输出真实主摄单图
                composeSinglePrimaryBitmap(
                    primary = primaryBitmap,
                    mirrorPrimary = DualPhotoCompositorContract.shouldMirrorHorizontally(primaryIsFront),
                    targetAspectRatio = targetAspectRatio,
                    filmStyle = filmStyle,
                )
            }
        } catch (_: Throwable) {
            composed?.let { if (!it.isRecycled) it.recycle() }
            return DualCompositeResult(
                outputFile = null,
                fellBackToSingleCamera = false,
                fallbackReason = DualFallbackReason.OUTPUT_WRITE_FAILED,
                primarySourcePath = primaryFile.absolutePath,
                secondarySourcePath = secondaryFile?.absolutePath,
            )
        } finally {
            secondaryBitmap?.let { sec ->
                if (sec !== primaryBitmap && !sec.isRecycled) sec.recycle()
            }
            if (!primaryBitmap.isRecycled) primaryBitmap.recycle()
        }

        val outFile = PhotoStorage.createCaptureFile(context)
        val tempFile = File(outFile.parentFile ?: outFile.absoluteFile.parentFile, "${outFile.name}.dual.tmp")
        val finalWidthPx = composed.width
        val finalHeightPx = composed.height
        val saved = try {
            val compressed = runCatching {
                tempFile.outputStream().use { out ->
                    composed.compress(Bitmap.CompressFormat.JPEG, DualPhotoCompositorContract.JPEG_QUALITY, out)
                }
            }.getOrDefault(false)
            if (!compressed || !tempFile.exists() || tempFile.length() <= 0L) {
                runCatching { tempFile.delete() }
                false
            } else {
                PhotoStorage.writeExifAttributes(tempFile, normalizedExifAttributes)
                if (!tempFile.renameTo(outFile)) {
                    tempFile.copyTo(outFile, overwrite = true)
                    runCatching { tempFile.delete() }
                }
                outFile.exists() && outFile.length() > 0L
            }
        } catch (_: Throwable) {
            runCatching { tempFile.delete() }
            runCatching { outFile.delete() }
            false
        } finally {
            if (!composed.isRecycled) composed.recycle()
        }

        if (saved && finalWidthPx > 0 && finalHeightPx > 0) {
            PhotoStorage.putCachedPhotoDimensions(
                photoPath = outFile.absolutePath,
                dimensions = PhotoNaturalDimensions(widthPx = finalWidthPx, heightPx = finalHeightPx),
            )
        }
        return if (saved) {
            DualCompositeResult(
                outputFile = outFile,
                fellBackToSingleCamera = fellBackToSingleCamera,
                fallbackReason = fallbackReason,
                fallbackNotice = fallbackReason.gentleNoticeZh,
                primarySourcePath = primaryFile.absolutePath,
                secondarySourcePath = if (fellBackToSingleCamera) null else secondaryFile?.absolutePath,
                widthPx = finalWidthPx,
                heightPx = finalHeightPx,
            )
        } else {
            DualCompositeResult(
                outputFile = null,
                fellBackToSingleCamera = fellBackToSingleCamera,
                fallbackReason = DualFallbackReason.OUTPUT_WRITE_FAILED,
                fallbackNotice = null,
                primarySourcePath = primaryFile.absolutePath,
                secondarySourcePath = if (fellBackToSingleCamera) null else secondaryFile?.absolutePath,
            )
        }
    }

    /**
     * 单摄明确回退离屏渲染：仅按目标纵横比与胶片色彩渲染真实主摄画面，绝不叠加任何伪造画中画副窗或分屏隔断。
     */
    fun composeSinglePrimaryBitmap(
        primary: Bitmap,
        mirrorPrimary: Boolean,
        targetAspectRatio: Float? = null,
        filmStyle: FilmStyle? = null,
        maxLongEdge: Int = DualPhotoCompositorContract.MAX_OUTPUT_LONG_EDGE,
    ): Bitmap {
        val (outW, outH) = DualPhotoCompositorContract.computeOutputDimensions(
            primaryWidth = primary.width,
            primaryHeight = primary.height,
            maxLongEdge = maxLongEdge,
            targetAspectRatio = targetAspectRatio,
        )
        val filmProfile = filmStyle?.let { FilmColorScienceContract.profileFor(it) }
            ?.takeUnless { it.isOriginalBypass }

        val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(output)
            canvas.drawColor(Color.parseColor("#060609"))

            val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG).apply {
                if (filmProfile != null) {
                    colorFilter = ColorMatrixColorFilter(ColorMatrix(filmProfile.copyColorMatrix4x5()))
                }
            }
            drawCenterCroppedBitmap(
                canvas = canvas,
                bitmap = primary,
                dst = RectF(0f, 0f, outW.toFloat(), outH.toFloat()),
                mirrorHorizontal = mirrorPrimary,
                paint = bitmapPaint,
            )
            if (filmProfile != null && filmProfile.grainStrength > 0.001f) {
                PhotoStorage.drawOrganicFilmGrain(
                    canvas = canvas,
                    width = outW,
                    height = outH,
                    grainStrength = filmProfile.grainStrength,
                    seed = filmProfile.id.hashCode(),
                )
            }
            return output
        } catch (t: Throwable) {
            if (!output.isRecycled) output.recycle()
            throw t
        }
    }

    /**
     * 主副视角无损互换离屏合成接口：
     * 1. 先通过 [DualPhotoCompositorContract.validateDualSourcePaths] 严格校验主副两路原图路径合法性；
     * 2. 根据 [layoutSpec] 解析互换后的主副原图与镜像规则并分别解码；
     * 3. 任一路原图缺失或解码失败直接返回 `null`（绝不伪造镜像图），成功则返回全新离屏合成 [Bitmap]。
     */
    fun composeSwappedDualBitmap(
        primaryPath: String,
        secondaryPath: String,
        layoutSpec: DualSwapLayoutSpec = DualSwapLayoutSpec(),
    ): Bitmap? {
        val validation = DualPhotoCompositorContract.validateDualSourcePaths(
            primaryPath = primaryPath,
            secondaryPath = secondaryPath,
            checkFileExistence = true,
        )
        if (!validation.isValid) return null

        val binding = DualPhotoCompositorContract.resolveSwappedSourceBinding(
            primaryPath = primaryPath,
            secondaryPath = secondaryPath,
            layoutSpec = layoutSpec,
        )
        val effectivePrimaryFile = File(binding.effectivePrimaryPath)
        val effectiveSecondaryFile = File(binding.effectiveSecondaryPath)

        val effectivePrimaryBitmap = decodeNormalizedBitmap(
            file = effectivePrimaryFile,
            maxLongEdge = layoutSpec.maxLongEdge,
        ) ?: return null

        var effectiveSecondaryBitmap: Bitmap? = null
        return try {
            effectiveSecondaryBitmap = decodeNormalizedBitmap(
                file = effectiveSecondaryFile,
                maxLongEdge = layoutSpec.maxLongEdge,
            ) ?: return null

            composeBitmaps(
                primary = effectivePrimaryBitmap,
                secondary = effectiveSecondaryBitmap,
                shape = layoutSpec.shape,
                anchor = layoutSpec.pipCorner.toPipAnchor(),
                mirrorPrimary = binding.mirrorPrimary,
                mirrorSecondary = binding.mirrorSecondary,
                targetAspectRatio = layoutSpec.targetAspectRatio,
                filmStyle = layoutSpec.filmStyle,
                pipCorner = layoutSpec.pipCorner,
                primaryIsBack = binding.primaryIsBack,
                maxLongEdge = layoutSpec.maxLongEdge,
            )
        } catch (_: Throwable) {
            null
        } finally {
            effectiveSecondaryBitmap?.let { sec ->
                if (sec !== effectivePrimaryBitmap && !sec.isRecycled) sec.recycle()
            }
            if (!effectivePrimaryBitmap.isRecycled) effectivePrimaryBitmap.recycle()
        }
    }

    /**
     * 在高质量 ARGB_8888 画布上按当前布局与光学玻璃镜框规格合成主副位图。
     */
    fun composeBitmaps(
        primary: Bitmap,
        secondary: Bitmap,
        shape: DualLayoutShape,
        anchor: PipAnchor,
        mirrorPrimary: Boolean,
        mirrorSecondary: Boolean,
        targetAspectRatio: Float? = null,
        filmStyle: FilmStyle? = null,
        pipCorner: PipCorner = PipCorner.fromPipAnchor(anchor),
        primaryIsBack: Boolean = !mirrorPrimary,
        maxLongEdge: Int = DualPhotoCompositorContract.MAX_OUTPUT_LONG_EDGE,
    ): Bitmap {
        val layout = DualCompositeGeometryContract.computeLayout(
            primaryWidth = primary.width,
            primaryHeight = primary.height,
            shape = shape,
            anchor = pipCorner.toPipAnchor(),
            targetAspectRatio = targetAspectRatio,
            maxLongEdge = maxLongEdge,
            pipCorner = pipCorner,
            primaryIsBack = primaryIsBack,
        )
        val outW = layout.outputWidth
        val outH = layout.outputHeight
        val optical = layout.opticalMetrics
        val filmProfile = filmStyle?.let { FilmColorScienceContract.profileFor(it) }
            ?.takeUnless { it.isOriginalBypass }

        val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(output)
            canvas.drawColor(Color.parseColor("#060609"))

            val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG).apply {
                if (filmProfile != null) {
                    colorFilter = ColorMatrixColorFilter(ColorMatrix(filmProfile.copyColorMatrix4x5()))
                }
            }

            if (shape.isSplit) {
                val firstRect = layout.splitPrimaryRect!!
                val secondRect = layout.splitSecondaryRect!!
                val dividerRect = layout.splitDividerRect!!

                drawCenterCroppedBitmap(
                    canvas = canvas,
                    bitmap = primary,
                    dst = RectF(firstRect.left, firstRect.top, firstRect.right, firstRect.bottom),
                    mirrorHorizontal = mirrorPrimary,
                    paint = bitmapPaint,
                )
                drawCenterCroppedBitmap(
                    canvas = canvas,
                    bitmap = secondary,
                    dst = RectF(secondRect.left, secondRect.top, secondRect.right, secondRect.bottom),
                    mirrorHorizontal = mirrorSecondary,
                    paint = bitmapPaint,
                )
                if (filmProfile != null && filmProfile.grainStrength > 0.001f) {
                    PhotoStorage.drawOrganicFilmGrain(
                        canvas = canvas,
                        width = outW,
                        height = outH,
                        grainStrength = filmProfile.grainStrength,
                        seed = filmProfile.id.hashCode(),
                    )
                }
                drawAnodizedSplitDivider(
                    canvas = canvas,
                    shape = shape,
                    dividerRect = RectF(dividerRect.left, dividerRect.top, dividerRect.right, dividerRect.bottom),
                    optical = optical,
                )
            } else {
                // 1. 满幅无畸变绘制主画面（严格符合 1:1 / 3:4 所见即所得比例）
                drawCenterCroppedBitmap(
                    canvas = canvas,
                    bitmap = primary,
                    dst = RectF(0f, 0f, outW.toFloat(), outH.toFloat()),
                    mirrorHorizontal = mirrorPrimary,
                    paint = bitmapPaint,
                )
                if (filmProfile != null && filmProfile.grainStrength > 0.001f) {
                    PhotoStorage.drawOrganicFilmGrain(
                        canvas = canvas,
                        width = outW,
                        height = outH,
                        grainStrength = filmProfile.grainStrength,
                        seed = filmProfile.id.hashCode(),
                    )
                }

                val pip = layout.pipRect!!
                val pipRectF = RectF(pip.left, pip.top, pip.right, pip.bottom)
                val cornerRadius = layout.pipCornerRadiusPx
                val clipPath = Path().apply {
                    if (shape == DualLayoutShape.CIRCLE) {
                        addOval(pipRectF, Path.Direction.CW)
                    } else {
                        addRoundRect(pipRectF, cornerRadius, cornerRadius, Path.Direction.CW)
                    }
                }

                // 2. 双层真实光学投影（柔和扩散环境影 + 紧凑近场接触影）
                drawDualLayerOpticalShadow(
                    canvas = canvas,
                    shape = shape,
                    pipRectF = pipRectF,
                    cornerRadius = cornerRadius,
                    optical = optical,
                )

                // 3. 抗锯齿路径裁剪并无畸变绘制副画面 + 顶部冷银光学掠射微光
                canvas.save()
                canvas.clipPath(clipPath)
                drawCenterCroppedBitmap(
                    canvas = canvas,
                    bitmap = secondary,
                    dst = pipRectF,
                    mirrorHorizontal = mirrorSecondary,
                    paint = bitmapPaint,
                )
                drawTopOpticalGrazingSheen(canvas = canvas, pipRectF = pipRectF, optical = optical)
                canvas.restore()

                // 4. 实体光学双层镜框：内层 1.0dp 深暗精密装配缝 + 外层 0.75dp 顶亮底暗冷银金属掠射描边
                drawDualLayerOpticalFrame(
                    canvas = canvas,
                    shape = shape,
                    pipRectF = pipRectF,
                    cornerRadius = cornerRadius,
                    optical = optical,
                )
            }
            return output
        } catch (t: Throwable) {
            if (!output.isRecycled) output.recycle()
            throw t
        }
    }

    /**
     * 使用亚像素精度 [Matrix] 执行无畸变 `centerCrop` 绘制，杜绝整数像素截断导致的轻微拉伸。
     */
    private fun drawCenterCroppedBitmap(
        canvas: Canvas,
        bitmap: Bitmap,
        dst: RectF,
        mirrorHorizontal: Boolean,
        paint: Paint,
    ) {
        val bw = bitmap.width.coerceAtLeast(1).toFloat()
        val bh = bitmap.height.coerceAtLeast(1).toFloat()
        val dw = dst.width().coerceAtLeast(1f)
        val dh = dst.height().coerceAtLeast(1f)

        val scale = max(dw / bw, dh / bh)
        val dx = dst.left + (dw - bw * scale) * 0.5f
        val dy = dst.top + (dh - bh * scale) * 0.5f

        val matrix = Matrix().apply {
            setScale(scale, scale)
            postTranslate(dx, dy)
            if (mirrorHorizontal) {
                postScale(-1f, 1f, dst.centerX(), dst.centerY())
            }
        }
        canvas.save()
        canvas.clipRect(dst)
        canvas.drawBitmap(bitmap, matrix, paint)
        canvas.restore()
    }

    /**
     * 渲染 PiP 双层光学投影：
     * - 外层：5 阶高斯衰减柔和环境扩散影（模拟 `8.dp` 浮空海拔）；
     * - 内层：近场紧凑接触影（模拟 `3.5.dp` 光学玻璃贴合深度）。
     */
    private fun drawDualLayerOpticalShadow(
        canvas: Canvas,
        shape: DualLayoutShape,
        pipRectF: RectF,
        cornerRadius: Float,
        optical: DualOpticalFrameMetrics,
    ) {
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val layers = optical.ambientShadowLayers.coerceAtLeast(1)

        // 第一层：柔和扩散环境影
        for (i in layers downTo 1) {
            val t = i.toFloat() / layers.toFloat()
            val expand = optical.ambientShadowExpandPx * t
            val dy = optical.ambientShadowOffsetYPx * t
            val alpha = ((1f - t * 0.78f) * 22f).roundToInt().coerceIn(4, 24)
            shadowPaint.color = Color.argb(alpha, 4, 5, 9)
            val sRect = RectF(
                pipRectF.left - expand,
                pipRectF.top - expand * 0.35f + dy,
                pipRectF.right + expand,
                pipRectF.bottom + expand * 0.85f + dy,
            )
            if (shape == DualLayoutShape.CIRCLE) {
                canvas.drawOval(sRect, shadowPaint)
            } else {
                val r = cornerRadius + expand * 0.55f
                canvas.drawRoundRect(sRect, r, r, shadowPaint)
            }
        }

        // 第二层：近场紧凑接触影（双阶收束，清晰托住镜框底缘）
        for (step in 2 downTo 1) {
            val t = step * 0.5f
            val expand = optical.contactShadowExpandPx * t
            val dy = optical.contactShadowOffsetYPx * t
            val alpha = if (step == 1) 46 else 28
            shadowPaint.color = Color.argb(alpha, 3, 3, 6)
            val cRect = RectF(
                pipRectF.left - expand * 0.65f,
                pipRectF.top + dy * 0.45f,
                pipRectF.right + expand * 0.65f,
                pipRectF.bottom + expand * 0.85f + dy,
            )
            if (shape == DualLayoutShape.CIRCLE) {
                canvas.drawOval(cRect, shadowPaint)
            } else {
                val r = cornerRadius + expand * 0.35f
                canvas.drawRoundRect(cRect, r, r, shadowPaint)
            }
        }
    }

    /**
     * 渲染 PiP 顶部边缘阳极钛灰光学掠射微光（严格复用 `DualCameraOpticalBezelContract` 静止态 `<= 0.07f` 契约，
     * 与实时取景器 `DualCameraViewfinderOverlay` 100% 所见即所得一致）。
     */
    private fun drawTopOpticalGrazingSheen(
        canvas: Canvas,
        pipRectF: RectF,
        optical: DualOpticalFrameMetrics,
    ) {
        val restOptics = DualCameraOpticalBezelContract.computePipFloatingOpticsSpec(
            isDragging = false,
            velocityPxPerSec = 0f,
            gyroTiltX = 0f,
            gyroTiltY = 0f,
            isThermalGuard = false,
        )
        val topAlpha = (
            restOptics.opticalGrazingSheenAlpha.coerceIn(
                0f,
                DualCameraOpticalBezelContract.MAX_OPTICAL_GRAZING_SHEEN_ALPHA,
            ) * 255f
            ).roundToInt().coerceIn(0, 18)
        val midAlpha = (topAlpha * 0.35f).roundToInt().coerceIn(0, topAlpha)
        val sheenHeight = pipRectF.height() * optical.topGrazingHeightRatio
        val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = LinearGradient(
                pipRectF.left,
                pipRectF.top,
                pipRectF.left,
                pipRectF.top + sheenHeight,
                intArrayOf(
                    Color.argb(topAlpha, 220, 226, 236),
                    Color.argb(midAlpha, 220, 226, 236),
                    Color.TRANSPARENT,
                ),
                floatArrayOf(0f, 0.42f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(
            pipRectF.left,
            pipRectF.top,
            pipRectF.right,
            pipRectF.top + sheenHeight,
            sheenPaint,
        )
    }

    /**
     * 渲染 PiP 实体双层光学镜框：
     * - 内层：`1.0dp` 等比深暗精密装配缝（`#060609`, 90% 不透明度），紧贴外层金属框之内；
     * - 外层：`0.75dp` 等比顶亮底暗冷银金属掠射描边（`#E6ECF7 -> #9AA5B8 -> #424752 -> #9AA5B8`）。
     */
    private fun drawDualLayerOpticalFrame(
        canvas: Canvas,
        shape: DualLayoutShape,
        pipRectF: RectF,
        cornerRadius: Float,
        optical: DualOpticalFrameMetrics,
    ) {
        val outerStroke = optical.outerRimPx
        val innerStroke = optical.innerSeamPx

        // 内层深暗装配缝
        val innerInset = outerStroke + innerStroke * 0.5f
        val innerRect = RectF(
            pipRectF.left + innerInset,
            pipRectF.top + innerInset,
            pipRectF.right - innerInset,
            pipRectF.bottom - innerInset,
        )
        val innerSeamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = innerStroke
            color = Color.argb(230, 6, 6, 9)
        }
        if (shape == DualLayoutShape.CIRCLE) {
            canvas.drawOval(innerRect, innerSeamPaint)
        } else {
            val innerR = (cornerRadius - innerInset).coerceAtLeast(0f)
            canvas.drawRoundRect(innerRect, innerR, innerR, innerSeamPaint)
        }

        // 外层顶亮底暗冷银金属掠射光学边框
        val outerInset = outerStroke * 0.5f
        val outerRect = RectF(
            pipRectF.left + outerInset,
            pipRectF.top + outerInset,
            pipRectF.right - outerInset,
            pipRectF.bottom - outerInset,
        )
        val outerRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = outerStroke
            shader = LinearGradient(
                outerRect.left,
                outerRect.top,
                outerRect.right,
                outerRect.bottom,
                intArrayOf(
                    Color.argb(214, 230, 236, 247),
                    Color.argb(128, 154, 165, 184),
                    Color.argb(165, 66, 71, 82),
                    Color.argb(148, 154, 165, 184),
                ),
                floatArrayOf(0f, 0.34f, 0.72f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        if (shape == DualLayoutShape.CIRCLE) {
            canvas.drawOval(outerRect, outerRimPaint)
        } else {
            val outerR = (cornerRadius - outerInset).coerceAtLeast(0f)
            canvas.drawRoundRect(outerRect, outerR, outerR, outerRimPaint)
        }
    }

    /**
     * 渲染 50/50 分屏精密隔断条（与实时取景器 `DualFormCameraHost` 及 `DualSplitScreenCraftContract` 材质同源）：
     * - 深黑 `#08080A` 精密隔断槽底 + 极克制阳极氧化金属微光芯；
     * - 顶部（上下分屏）或左侧（左右分屏）1px `rgba(255,255,255,0.16)` 极细高光微倒角边，彻底消除两图拼接硬切锯齿感。
     */
    private fun drawAnodizedSplitDivider(
        canvas: Canvas,
        shape: DualLayoutShape,
        dividerRect: RectF,
        optical: DualOpticalFrameMetrics,
    ) {
        // 1. 深黑 `#08080A` 精密隔断底槽 + 哑光枪灰 CNC 隔断条主体（与 DualCameraOpticalBezelContract 同源）
        val septumSpec = DualCameraOpticalBezelContract.computeSplitSeptumCraftSpec(
            isPressed = false,
            pressProgress = 0f,
            swapRotationProgress = 1f,
            gyroTiltX = 0f,
            gyroTiltY = 0f,
            isThermalGuard = false,
        )
        val seamBackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.parseColor("#08080A")
        }
        canvas.drawRect(dividerRect, seamBackPaint)
        val gunmetalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(220, 31, 33, 39)
        }
        canvas.drawRect(dividerRect, gunmetalPaint)

        // 2. 居中极克制哑光枪灰/钛灰阳极微光芯
        val isHorizontalSplit = shape == DualLayoutShape.SPLIT_HORIZONTAL
        val seamSpan = if (isHorizontalSplit) dividerRect.width() else dividerRect.height()
        val barThickness = (optical.splitOpticalBarPx * 0.55f).coerceIn(1f, seamSpan.coerceAtLeast(1f))
        val anodizedColors = intArrayOf(
            Color.argb(0, 20, 19, 22),
            Color.argb(140, 68, 72, 84),
            Color.argb(148, 139, 147, 161),
            Color.argb(140, 68, 72, 84),
            Color.argb(0, 20, 19, 22),
        )
        val anodizedStops = floatArrayOf(0f, 0.24f, 0.50f, 0.76f, 1f)

        val barRect = if (isHorizontalSplit) {
            val cx = dividerRect.centerX()
            RectF(cx - barThickness * 0.5f, dividerRect.top, cx + barThickness * 0.5f, dividerRect.bottom)
        } else {
            val cy = dividerRect.centerY()
            RectF(dividerRect.left, cy - barThickness * 0.5f, dividerRect.right, cy + barThickness * 0.5f)
        }
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = if (isHorizontalSplit) {
                LinearGradient(
                    barRect.left,
                    barRect.top,
                    barRect.left,
                    barRect.bottom,
                    anodizedColors,
                    anodizedStops,
                    Shader.TileMode.CLAMP,
                )
            } else {
                LinearGradient(
                    barRect.left,
                    barRect.top,
                    barRect.right,
                    barRect.top,
                    anodizedColors,
                    anodizedStops,
                    Shader.TileMode.CLAMP,
                )
            }
        }
        canvas.drawRect(barRect, barPaint)

        // 3. 1px CNC 上/左微倒角捕光边与对侧微暗装配阴线（与实时取景器同源）
        val highlightAlpha = (
            maxOf(
                DualSplitScreenCraftContract.SEAM_HIGHLIGHT_ALPHA,
                septumSpec.upperChamferHighlightAlpha,
            ) * 255f
            ).roundToInt().coerceIn(1, 255)
        val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(highlightAlpha, 220, 226, 236)
        }
        val shadowEdgeAlpha = (septumSpec.lowerChamferShadowAlpha * 255f).roundToInt().coerceIn(1, 255)
        val shadowEdgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(shadowEdgeAlpha, 0, 0, 0)
        }
        if (isHorizontalSplit) {
            // 左右分屏：左侧 1px 捕光倒角，右侧 1px 微暗阴线
            canvas.drawRect(
                dividerRect.left,
                dividerRect.top,
                (dividerRect.left + 1f).coerceAtMost(dividerRect.right),
                dividerRect.bottom,
                highlightPaint,
            )
            canvas.drawRect(
                (dividerRect.right - 1f).coerceAtLeast(dividerRect.left),
                dividerRect.top,
                dividerRect.right,
                dividerRect.bottom,
                shadowEdgePaint,
            )
        } else {
            // 上下分屏：顶部 1px 捕光倒角，底部 1px 微暗阴线
            canvas.drawRect(
                dividerRect.left,
                dividerRect.top,
                dividerRect.right,
                (dividerRect.top + 1f).coerceAtMost(dividerRect.bottom),
                highlightPaint,
            )
            canvas.drawRect(
                dividerRect.left,
                (dividerRect.bottom - 1f).coerceAtLeast(dividerRect.top),
                dividerRect.right,
                dividerRect.bottom,
                shadowEdgePaint,
            )
        }
    }

    private fun decodeNormalizedBitmap(file: File, maxLongEdge: Int): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val rawW = bounds.outWidth
            val rawH = bounds.outHeight
            if (rawW <= 0 || rawH <= 0) return null

            var sampleSize = 1
            while (maxOf(rawW / sampleSize, rawH / sampleSize) > maxLongEdge * 2) {
                sampleSize *= 2
            }
            val decoded = BitmapFactory.decodeFile(
                file.absolutePath,
                BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                },
            ) ?: return null

            val exif = runCatching { ExifInterface(file.absolutePath) }.getOrNull()
            val orientation = exif?.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            ) ?: ExifInterface.ORIENTATION_NORMAL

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
            if (matrix.isIdentity) {
                decoded
            } else {
                val transformed = try {
                    Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
                } catch (t: Throwable) {
                    if (!decoded.isRecycled) decoded.recycle()
                    throw t
                }
                if (transformed !== decoded && !decoded.isRecycled) decoded.recycle()
                transformed
            }
        }.getOrNull()
    }
}
