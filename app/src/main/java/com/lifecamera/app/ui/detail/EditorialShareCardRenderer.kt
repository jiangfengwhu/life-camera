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
import java.util.UUID
import kotlin.math.roundToInt

/**
 * 出版级画册装裱明信片离线高分渲染器（Leica FOTOS / Halide Mark II / Glass / MUBI 质感）：
 * - 全程运行于 [Dispatchers.Default]，关键节点均执行 `coroutineContext.ensureActive()` 与 [runSuspendCatching]，保持协程取消安全；
 * - 防 OOM：先 `inJustDecodeBounds = true` 读取尺寸，按 [EditorialShareCardContract.computeInSampleSize] 精确降采样解码原图，
 *   并在严格 `try / finally { bitmap.recycle() }` 中确定性回收所有中间及画布 `Bitmap`；
 * - 原子落盘至 `cacheDir/shared_cards/`（先写 `.tmp` 再 `renameTo`），并自动修剪过期缓存仅保留最近 12 张，
 *   随后通过既有 `FileProvider` 安全生成 `content://` 分享 URI。
 */
object EditorialShareCardRenderer {

    /**
     * 离线渲染出版级画册装裱明信片并原子写入 `cacheDir/shared_cards/`，返回落盘文件（失败返回 `null`）。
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
    ): File? = withContext(Dispatchers.Default) {
        coroutineContext.ensureActive()
        if (!PhotoPersistenceContract.isValidLocalImageFile(photoPath)) {
            return@withContext null
        }

        val appCtx = context.applicationContext
        val sourceFile = File(photoPath)
        var tempFile: File? = null

        try {
            val result = runSuspendCatching {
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

                // 2. 纯 Kotlin 契约计算排版几何、净化标题与 Colophon 及三材质色板
                val cleanTitle = EditorialShareCardContract.sanitizeShareCardTitle(title)
                val colophonText = EditorialShareCardContract.formatShareCardColophon(
                    timestampMillis = timestampMillis,
                    exifSnapshot = exifSnapshot,
                )
                val layout = EditorialShareCardContract.computeEditorialShareCardLayout(
                    naturalWidthPx = uprightW,
                    naturalHeightPx = uprightH,
                    frameStyle = frameStyle,
                    hasTitle = cleanTitle.isNotEmpty(),
                )
                val palette = EditorialShareCardContract.resolveShareCardPalette(
                    frameStyle = frameStyle,
                    photoDominantArgb = photoDominantArgb,
                )

                // 3. 按照片内窗目标尺寸执行精确 2 次幂降采样解码并旋正（防 OOM）
                val reqPhotoW = layout.photoWindowRect.width.roundToInt().coerceAtLeast(1)
                val reqPhotoH = layout.photoWindowRect.height.roundToInt().coerceAtLeast(1)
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

                // 4. 创建目标画布并绘制，try / finally 确定性回收全部 Bitmap
                val cardBitmap = try {
                    Bitmap.createBitmap(
                        layout.canvasWidthPx,
                        layout.canvasHeightPx,
                        Bitmap.Config.ARGB_8888,
                    )
                } catch (t: Throwable) {
                    if (!decodedPhoto.isRecycled) decodedPhoto.recycle()
                    throw t
                }

                try {
                    coroutineContext.ensureActive()
                    val canvas = Canvas(cardBitmap)
                    drawEditorialShareCard(
                        context = appCtx,
                        canvas = canvas,
                        photoBitmap = decodedPhoto,
                        layout = layout,
                        palette = palette,
                        title = cleanTitle,
                        colophon = colophonText,
                    )
                    coroutineContext.ensureActive()

                    // 5. 原子写入 cacheDir/shared_cards/ 并修剪旧缓存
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
                    targetFile.takeIf { it.exists() && it.length() > 0L }
                } finally {
                    if (!decodedPhoto.isRecycled) decodedPhoto.recycle()
                    if (!cardBitmap.isRecycled) cardBitmap.recycle()
                }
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
