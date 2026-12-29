package com.lifecamera.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import androidx.exifinterface.media.ExifInterface
import com.lifecamera.app.ui.camera.DualCameraContract
import com.lifecamera.app.ui.camera.DualLayoutShape
import com.lifecamera.app.ui.camera.PipAnchor
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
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
 * 同框高清合成管线纯数学契约（支持 JVM 单测校验）。
 */
object DualPhotoCompositorContract {
    const val MAX_OUTPUT_LONG_EDGE: Int = 2048
    const val JPEG_QUALITY: Int = 94
    const val REFERENCE_VIEWPORT_WIDTH_DP: Float = 360f
    const val PIP_SAFE_SIDE_RATIO: Float = 0.045f
    const val PIP_SAFE_TOP_RATIO: Float = 0.055f
    const val PIP_SAFE_BOTTOM_RATIO: Float = 0.065f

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
            val crop = com.lifecamera.app.camera.ViewfinderAspectContract.computeCenterCropRect(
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
}

/**
 * 高清前后置同框成片合成器（ARGB_8888）：
 * - 严格按当前 [DualLayoutShape]、[PipAnchor] 与主副镜头朝向合成单张成片；
 * - 前置镜头自动水平镜像保证所见即所得；
 * - PiP 模式带柔和投影与 1.5dp 等比 CNC 金属高光细边框；
 * - 分屏模式带 2dp 等比深黑精密分隔线；
 * - 保留真实 EXIF 35mm 等效焦段与拍摄时间戳。
 */
object DualPhotoCompositor {

    /**
     * 解码主副文件（若副文件为空或损坏，自动对主图水平镜像并微裁切兜底），合成高清 JPEG 并写入 EXIF。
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
    ): File? {
        val primaryBitmap = decodeNormalizedBitmap(
            file = primaryFile,
            maxLongEdge = DualPhotoCompositorContract.MAX_OUTPUT_LONG_EDGE,
        ) ?: return null

        val secondaryRaw = secondaryFile?.takeIf { it.exists() && it.length() > 0L }?.let {
            decodeNormalizedBitmap(it, maxLongEdge = DualPhotoCompositorContract.MAX_OUTPUT_LONG_EDGE)
        }
        val secondaryBitmap = secondaryRaw ?: createMirroredFallbackBitmap(primaryBitmap)
        val effectiveSecondaryMirror = if (secondaryRaw != null) {
            DualPhotoCompositorContract.shouldMirrorHorizontally(secondaryIsFront)
        } else {
            false // 兜底图本身已完成水平镜像与微裁切
        }

        val composed = composeBitmaps(
            primary = primaryBitmap,
            secondary = secondaryBitmap,
            shape = shape,
            anchor = anchor,
            mirrorPrimary = DualPhotoCompositorContract.shouldMirrorHorizontally(primaryIsFront),
            mirrorSecondary = effectiveSecondaryMirror,
            targetAspectRatio = targetAspectRatio,
        )

        if (secondaryBitmap !== primaryBitmap) {
            secondaryBitmap.recycle()
        }
        primaryBitmap.recycle()

        val outFile = PhotoStorage.createCaptureFile(context)
        val saved = runCatching {
            outFile.outputStream().use { out ->
                composed.compress(Bitmap.CompressFormat.JPEG, DualPhotoCompositorContract.JPEG_QUALITY, out)
            }
            writeExifMetadata(outFile, focalLengthMm, timestampMillis)
            outFile.length() > 0L
        }.getOrDefault(false)
        composed.recycle()

        return if (saved) outFile else null
    }

    /**
     * 在高质量 ARGB_8888 画布上按当前布局合成主副位图。
     */
    fun composeBitmaps(
        primary: Bitmap,
        secondary: Bitmap,
        shape: DualLayoutShape,
        anchor: PipAnchor,
        mirrorPrimary: Boolean,
        mirrorSecondary: Boolean,
        targetAspectRatio: Float? = null,
    ): Bitmap {
        val (outW, outH) = DualPhotoCompositorContract.computeOutputDimensions(
            primaryWidth = primary.width,
            primaryHeight = primary.height,
            targetAspectRatio = targetAspectRatio,
        )
        val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(Color.parseColor("#08080A"))

        val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        if (shape.isSplit) {
            val dividerPx = DualPhotoCompositorContract.computeProportionalStrokePx(
                outputWidth = outW,
                baseDp = DualCameraContract.SPLIT_DIVIDER_DP,
            )
            val (firstRect, secondRect) = DualCameraContract.computeSplitRects(
                shape = shape,
                containerWidth = outW.toFloat(),
                containerHeight = outH.toFloat(),
                dividerPx = dividerPx,
            )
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
            // 深黑精密分隔线与微弱金属边光
            val seamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#08080A")
                style = Paint.Style.FILL
            }
            if (shape == DualLayoutShape.SPLIT_HORIZONTAL) {
                canvas.drawRect(firstRect.right, 0f, secondRect.left, outH.toFloat(), seamPaint)
            } else {
                canvas.drawRect(0f, firstRect.bottom, outW.toFloat(), secondRect.top, seamPaint)
            }
        } else {
            // 1. 满幅绘制主画面
            drawCenterCroppedBitmap(
                canvas = canvas,
                bitmap = primary,
                dst = RectF(0f, 0f, outW.toFloat(), outH.toFloat()),
                mirrorHorizontal = mirrorPrimary,
                paint = bitmapPaint,
            )

            // 2. 计算 PiP 副窗坐标与形状路径
            val safeSide = outW * DualPhotoCompositorContract.PIP_SAFE_SIDE_RATIO
            val safeTop = outH * DualPhotoCompositorContract.PIP_SAFE_TOP_RATIO
            val safeBottom = outH * DualPhotoCompositorContract.PIP_SAFE_BOTTOM_RATIO
            val pip = DualCameraContract.computePipRect(
                shape = shape,
                anchor = anchor,
                containerWidth = outW.toFloat(),
                containerHeight = outH.toFloat(),
                safeTop = safeTop,
                safeBottom = safeBottom,
                safeSide = safeSide,
            )
            val pipRectF = RectF(pip.left, pip.top, pip.right, pip.bottom)
            val cornerRadius = min(pip.width, pip.height) * shape.pipCornerRatio
            val clipPath = Path().apply {
                if (shape == DualLayoutShape.CIRCLE) {
                    addOval(pipRectF, Path.Direction.CW)
                } else {
                    addRoundRect(pipRectF, cornerRadius, cornerRadius, Path.Direction.CW)
                }
            }

            // 3. 柔和景深阴影（多层扩散，零生硬黑边）
            val shadowUnit = DualPhotoCompositorContract.computeProportionalStrokePx(outW, baseDp = 2.5f)
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
            for (layer in 4 downTo 1) {
                val expand = shadowUnit * layer * 0.65f
                val dy = shadowUnit * layer * 0.55f
                val alpha = (26 - layer * 5).coerceAtLeast(6)
                shadowPaint.color = Color.argb(alpha, 5, 5, 8)
                val sRect = RectF(
                    pipRectF.left - expand,
                    pipRectF.top - expand * 0.4f + dy,
                    pipRectF.right + expand,
                    pipRectF.bottom + expand + dy,
                )
                if (shape == DualLayoutShape.CIRCLE) {
                    canvas.drawOval(sRect, shadowPaint)
                } else {
                    canvas.drawRoundRect(sRect, cornerRadius + expand * 0.5f, cornerRadius + expand * 0.5f, shadowPaint)
                }
            }

            // 4. 异形裁切并绘制副画面
            canvas.save()
            canvas.clipPath(clipPath)
            drawCenterCroppedBitmap(
                canvas = canvas,
                bitmap = secondary,
                dst = pipRectF,
                mirrorHorizontal = mirrorSecondary,
                paint = bitmapPaint,
            )
            canvas.restore()

            // 5. 1.5dp 等比 CNC 金属高光细边框
            val borderStrokePx = DualPhotoCompositorContract.computeProportionalStrokePx(
                outputWidth = outW,
                baseDp = DualCameraContract.PIP_BORDER_DP,
            )
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = borderStrokePx
                shader = LinearGradient(
                    pipRectF.left,
                    pipRectF.top,
                    pipRectF.right,
                    pipRectF.bottom,
                    intArrayOf(
                        Color.argb(230, 240, 234, 224),
                        Color.argb(175, 165, 160, 154),
                        Color.argb(210, 108, 104, 100),
                    ),
                    floatArrayOf(0f, 0.52f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            val inset = borderStrokePx * 0.5f
            val borderRect = RectF(
                pipRectF.left + inset,
                pipRectF.top + inset,
                pipRectF.right - inset,
                pipRectF.bottom - inset,
            )
            if (shape == DualLayoutShape.CIRCLE) {
                canvas.drawOval(borderRect, borderPaint)
            } else {
                val innerR = (cornerRadius - inset).coerceAtLeast(0f)
                canvas.drawRoundRect(borderRect, innerR, innerR, borderPaint)
            }
        }

        return output
    }

    private fun drawCenterCroppedBitmap(
        canvas: Canvas,
        bitmap: Bitmap,
        dst: RectF,
        mirrorHorizontal: Boolean,
        paint: Paint,
    ) {
        val crop = DualPhotoCompositorContract.computeCenterCropSourceRect(
            srcWidth = bitmap.width,
            srcHeight = bitmap.height,
            dstWidth = dst.width(),
            dstHeight = dst.height(),
        )
        val srcRect = Rect(crop.left, crop.top, crop.right, crop.bottom)
        canvas.save()
        if (mirrorHorizontal) {
            canvas.scale(-1f, 1f, dst.centerX(), dst.centerY())
        }
        canvas.drawBitmap(bitmap, srcRect, dst, paint)
        canvas.restore()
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
                val transformed = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
                if (transformed !== decoded) decoded.recycle()
                transformed
            }
        }.getOrNull()
    }

    /**
     * 模拟器单侧镜头不可用或超时时的优雅兜底：对主图做水平镜像 + 1.12× 微裁切，确保 100% 成片。
     */
    private fun createMirroredFallbackBitmap(primary: Bitmap): Bitmap {
        val w = primary.width.coerceAtLeast(1)
        val h = primary.height.coerceAtLeast(1)
        val cropW = (w / 1.12f).roundToInt().coerceIn(1, w)
        val cropH = (h / 1.12f).roundToInt().coerceIn(1, h)
        val left = ((w - cropW) / 2).coerceAtLeast(0)
        val top = ((h - cropH) / 2).coerceAtLeast(0)
        val matrix = Matrix().apply { postScale(-1f, 1f) }
        return Bitmap.createBitmap(primary, left, top, cropW, cropH, matrix, true)
    }

    private fun writeExifMetadata(file: File, focalLengthMm: Int, timestampMillis: Long) {
        runCatching {
            val exif = ExifInterface(file.absolutePath)
            val dateStr = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(Date(timestampMillis))
            exif.setAttribute(ExifInterface.TAG_DATETIME, dateStr)
            exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, dateStr)
            exif.setAttribute(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, focalLengthMm.coerceIn(12, 600).toString())
            exif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
            exif.saveAttributes()
        }
    }
}
