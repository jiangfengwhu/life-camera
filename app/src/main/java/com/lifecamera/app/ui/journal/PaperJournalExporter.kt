package com.lifecamera.app.ui.journal

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import androidx.exifinterface.media.ExifInterface
import com.lifecamera.app.R
import com.lifecamera.app.data.MediaStoreAtomicPublishResult
import com.lifecamera.app.data.MediaStoreExifAndMigrationIntegrityContract
import com.lifecamera.app.data.MediaStoreExportFormat
import com.lifecamera.app.data.MediaStoreExportSpec
import com.lifecamera.app.data.PhotoExportContract
import com.lifecamera.app.data.PhotoExportOutcome
import com.lifecamera.app.data.PhotoPersistenceContract
import com.lifecamera.app.data.PhotoStorage
import com.lifecamera.app.data.StructuredConcurrencyContract
import com.lifecamera.app.data.runSuspendCatching
import com.lifecamera.app.ui.museum.MuseumFrameAspectContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * iOS Paper 全屏手账高清离线合成导出引擎。
 *
 * 架构与安全保证：
 * - 无任何手账创作（无笔迹、无贴纸、无文字便签）时，直接快速直通 [PhotoStorage] 原图导出，零二次重编码画质损耗；
 * - 有手账创作时，在 [Dispatchers.Default] 离线完成「底图防 OOM 降采样解码 + EXIF 旋正 + 离屏笔迹（含橡皮擦 CLEAR）+ 贴纸/和纸胶带 + 自由排版文字便签」高清等比合成；
 * - 磁盘与系统相册写入严格运行于 [Dispatchers.IO]（`Pictures/像诉` + `MediaStore IS_PENDING` 原子提交，分享走 `cacheDir/shared_photos/` + `FileProvider`）；
 * - 全部中间与合成 `Bitmap` 均在 `try / finally` 中确定性回收，严防高分导出 OOM。
 */
object PaperJournalExporter {

    private const val MAX_SHARED_JOURNAL_CACHE_FILES: Int = 12

    /**
     * 一键保存手账成品至系统相册（`Pictures/像诉`）。
     * 无手账创作时自动走原图零损快速直通导出。
     */
    suspend fun exportToSystemGallery(
        context: Context,
        sourcePath: String,
        recordId: String,
        capturedAtMillis: Long,
        document: PaperJournalDocument,
        spec: PaperJournalExportSpec = PaperJournalExportSpec(),
    ): PhotoExportOutcome {
        val cleanDoc = document.sanitized()
        if (PaperJournalStickerAndExportContract.shouldBypassComposition(cleanDoc)) {
            return PhotoStorage.exportPhotoToSystemGallery(
                context = context,
                sourcePath = sourcePath,
                recordId = recordId,
                capturedAtMillis = capturedAtMillis,
            )
        }

        if (!PhotoPersistenceContract.isValidLocalImageFile(sourcePath)) {
            return PhotoExportOutcome.Failed(
                reason = "source_missing_or_empty",
                userMessage = "原图暂时找不到了",
            )
        }

        val appCtx = context.applicationContext
        val storageHeadroom = PhotoStorage.checkStorageHeadroom(
            context = appCtx,
            operation = com.lifecamera.app.ui.perf.StorageOperationKind.JOURNAL_EXPORT,
        )
        if (!storageHeadroom.canProceed) {
            return PhotoExportOutcome.Failed(
                reason = "insufficient_storage_headroom",
                userMessage = storageHeadroom.userMessage
                    ?: com.lifecamera.app.ui.perf.AppColdStartAndMemoryPressureContract.JOURNAL_EXPORT_INSUFFICIENT_STORAGE_MESSAGE,
            )
        }

        val safeSpec = spec.sanitized()
        val composited = renderCompositedBitmap(
            context = appCtx,
            sourcePath = sourcePath,
            document = cleanDoc,
            capturedAtMillis = capturedAtMillis,
            spec = safeSpec,
        ) ?: return PhotoExportOutcome.Failed(
            reason = "journal_compose_failed",
            userMessage = "手账合成失败了",
        )

        return try {
            writeBitmapToSystemGallery(
                context = appCtx,
                bitmap = composited,
                recordId = recordId,
                capturedAtMillis = capturedAtMillis,
                jpegQuality = safeSpec.jpegQuality,
            )
        } finally {
            if (!composited.isRecycled) {
                composited.recycle()
            }
        }
    }

    /**
     * 生成可供系统分享的高清手账作品 `FileProvider` 安全 `content://` URI。
     * 无手账创作时自动走原图零损快速分享路径。
     */
    suspend fun createShareableJournalUri(
        context: Context,
        sourcePath: String,
        recordId: String,
        capturedAtMillis: Long,
        document: PaperJournalDocument,
        spec: PaperJournalExportSpec = PaperJournalExportSpec(),
    ): Uri? {
        val cleanDoc = document.sanitized()
        if (PaperJournalStickerAndExportContract.shouldBypassComposition(cleanDoc)) {
            return PhotoStorage.createShareablePhotoUri(
                context = context,
                sourcePath = sourcePath,
            )
        }

        if (!PhotoPersistenceContract.isValidLocalImageFile(sourcePath)) {
            return null
        }

        val appCtx = context.applicationContext
        val safeSpec = spec.sanitized()
        val composited = renderCompositedBitmap(
            context = appCtx,
            sourcePath = sourcePath,
            document = cleanDoc,
            capturedAtMillis = capturedAtMillis,
            spec = safeSpec,
        ) ?: return null

        return try {
            writeBitmapToShareCacheAndGetUri(
                context = appCtx,
                bitmap = composited,
                recordId = recordId,
                capturedAtMillis = capturedAtMillis,
                jpegQuality = safeSpec.jpegQuality,
            )
        } finally {
            if (!composited.isRecycled) {
                composited.recycle()
            }
        }
    }

    /**
     * 在 [Dispatchers.Default] 离线将原图与全部手账矢量图层（笔迹 + 贴纸 + 文字便签）合成高清 `Bitmap`。
     * 调用方负责在写入完成后及时回收返回的 `Bitmap`。
     */
    suspend fun renderCompositedBitmap(
        context: Context,
        sourcePath: String,
        document: PaperJournalDocument,
        capturedAtMillis: Long,
        spec: PaperJournalExportSpec = PaperJournalExportSpec(),
    ): Bitmap? = withContext(Dispatchers.Default) {
        coroutineContext.ensureActive()
        val sourceFile = File(sourcePath)
        if (!sourceFile.exists() || !sourceFile.isFile || sourceFile.length() <= 0L) {
            return@withContext null
        }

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

            // 2. 按防 OOM 安全像素预算计算目标导出尺寸与降采样倍率
            val exportDims = PaperJournalStickerAndExportContract.computeExportDimensions(
                sourceWidthPx = uprightW,
                sourceHeightPx = uprightH,
                spec = spec,
            )

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = exportDims.inSampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inMutable = false
            }
            val decoded = BitmapFactory.decodeFile(sourceFile.absolutePath, decodeOpts)
                ?: return@runSuspendCatching null

            val uprightBitmap = try {
                applyExifOrientation(decoded, orientation)
            } catch (t: Throwable) {
                if (!decoded.isRecycled) decoded.recycle()
                throw t
            }
            if (uprightBitmap !== decoded && !decoded.isRecycled) {
                decoded.recycle()
            }
            coroutineContext.ensureActive()

            val outputBitmap = Bitmap.createBitmap(
                exportDims.widthPx,
                exportDims.heightPx,
                Bitmap.Config.ARGB_8888,
            )
            try {
                val canvas = Canvas(outputBitmap)
                val photoPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                val srcRect = Rect(0, 0, uprightBitmap.width, uprightBitmap.height)
                val dstRect = RectF(0f, 0f, exportDims.widthPx.toFloat(), exportDims.heightPx.toFloat())
                canvas.drawBitmap(uprightBitmap, srcRect, dstRect, photoPaint)
            } catch (t: Throwable) {
                if (!outputBitmap.isRecycled) outputBitmap.recycle()
                throw t
            } finally {
                if (!uprightBitmap.isRecycled) {
                    uprightBitmap.recycle()
                }
            }

            try {
                val canvas = Canvas(outputBitmap)
                val cleanDoc = document.sanitized()
                val outW = exportDims.widthPx.toFloat()
                val outH = exportDims.heightPx.toFloat()
                val minDim = exportDims.minDimensionPx

                // 3. 离屏图层绘制全部手绘笔迹（保证橡皮擦 CLEAR 仅擦除笔迹层、零损底图照片）
                if (cleanDoc.strokes.isNotEmpty()) {
                    coroutineContext.ensureActive()
                    val strokeLayerId = canvas.saveLayer(0f, 0f, outW, outH, null)
                    val reusablePath = Path()
                    for (stroke in cleanDoc.strokes) {
                        coroutineContext.ensureActive()
                        drawStrokeOnAndroidCanvas(
                            canvas = canvas,
                            stroke = stroke,
                            canvasWidthPx = outW,
                            canvasHeightPx = outH,
                            minDimPx = minDim,
                            reusablePath = reusablePath,
                        )
                    }
                    canvas.restoreToCount(strokeLayerId)
                }

                // 4. 按归一化坐标等比绘制全部手账贴纸/和纸胶带
                val defaultDateLabel = formatDefaultStampDate(capturedAtMillis)
                for (sticker in cleanDoc.stickers) {
                    coroutineContext.ensureActive()
                    drawStickerOnAndroidCanvas(
                        context = context,
                        canvas = canvas,
                        sticker = sticker,
                        canvasWidthPx = outW,
                        canvasHeightPx = outH,
                        minDimPx = minDim,
                        defaultDateLabel = defaultDateLabel,
                    )
                }

                // 5. 按归一化坐标等比绘制全部自由排版文字便签
                for (note in cleanDoc.textNotes) {
                    coroutineContext.ensureActive()
                    drawTextNoteOnAndroidCanvas(
                        context = context,
                        canvas = canvas,
                        note = note,
                        canvasWidthPx = outW,
                        canvasHeightPx = outH,
                        minDimPx = minDim,
                    )
                }

                // 6. 极克制典藏手写签名水印（仅在存在真实手账二创且右下角无碰撞时绘制）
                coroutineContext.ensureActive()
                drawArchivalSignatureIfEligible(
                    context = context,
                    bitmap = outputBitmap,
                    canvas = canvas,
                    document = cleanDoc,
                    canvasWidthPx = outW,
                    canvasHeightPx = outH,
                    minDimPx = minDim,
                )

                outputBitmap
            } catch (t: Throwable) {
                if (!outputBitmap.isRecycled) outputBitmap.recycle()
                throw t
            }
        }.getOrNull()
    }

    private suspend fun writeBitmapToSystemGallery(
        context: Context,
        bitmap: Bitmap,
        recordId: String,
        capturedAtMillis: Long,
        jpegQuality: Int,
    ): PhotoExportOutcome = withContext(Dispatchers.IO) {
        coroutineContext.ensureActive()
        val descriptor = MediaStoreExifAndMigrationIntegrityContract.buildExportDescriptor(
            recordId = "journal_$recordId",
            capturedAtMillis = capturedAtMillis,
            spec = MediaStoreExportSpec(
                relativePath = PhotoExportContract.ExportRelativePath,
                format = MediaStoreExportFormat.JPEG,
            ),
            collisionSalt = "${bitmap.width}x${bitmap.height}",
        )
        val resolver = context.contentResolver
        val nowSeconds = System.currentTimeMillis() / 1000L

        val publishResult = MediaStoreExifAndMigrationIntegrityContract.executeAtomicPublish(
            descriptor = descriptor,
            insertPending = { exportDesc ->
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, exportDesc.displayName)
                    put(MediaStore.Images.Media.MIME_TYPE, exportDesc.mimeType)
                    put(MediaStore.Images.Media.RELATIVE_PATH, exportDesc.relativePath)
                    put(MediaStore.Images.Media.DATE_ADDED, nowSeconds)
                    put(MediaStore.Images.Media.DATE_MODIFIED, nowSeconds)
                    exportDesc.dateTakenMillis?.let { takenMs ->
                        put(MediaStore.Images.Media.DATE_TAKEN, takenMs)
                    }
                    put(MediaStore.Images.Media.IS_PENDING, exportDesc.initialPendingFlag)
                }
                runSuspendCatching {
                    resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                }.getOrNull()
            },
            writePayloadAndReturnByteCount = { insertedUri ->
                val outStream = resolver.openOutputStream(insertedUri)
                    ?: error("无法打开 MediaStore 输出流")
                var writtenBytes = 0L
                val countingStream = object : java.io.FilterOutputStream(outStream) {
                    override fun write(b: Int) {
                        out.write(b)
                        writtenBytes += 1L
                    }

                    override fun write(b: ByteArray, off: Int, len: Int) {
                        out.write(b, off, len)
                        writtenBytes += len.toLong()
                    }
                }
                countingStream.use { output ->
                    val ok = bitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality.coerceIn(70, 100), output)
                    output.flush()
                    require(ok) { "手账 JPEG 编码失败" }
                }
                writtenBytes
            },
            commitClearPending = { insertedUri, committedPendingFlag ->
                val commitValues = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, committedPendingFlag)
                }
                resolver.update(insertedUri, commitValues, null, null)
            },
            deletePartialUri = { insertedUri ->
                runCatching { resolver.delete(insertedUri, null, null) }
            },
        )

        return@withContext when (publishResult) {
            is MediaStoreAtomicPublishResult.Committed -> PhotoExportOutcome.SavedToGallery(
                displayName = publishResult.descriptor.displayName,
                relativePath = publishResult.descriptor.relativePath,
                mediaUri = publishResult.uri.toString(),
            )
            is MediaStoreAtomicPublishResult.RolledBack -> {
                val userMessage = if (publishResult.reason == "mediastore_insert_failed") {
                    "暂时存不进相册"
                } else {
                    "存进相册失败了"
                }
                PhotoExportOutcome.Failed(
                    reason = publishResult.reason,
                    userMessage = userMessage,
                )
            }
        }
    }

    private suspend fun writeBitmapToShareCacheAndGetUri(
        context: Context,
        bitmap: Bitmap,
        recordId: String,
        capturedAtMillis: Long,
        jpegQuality: Int,
    ): Uri? = withContext(Dispatchers.IO) {
        coroutineContext.ensureActive()
        val cacheDir = PhotoStorage.sharedPhotosCacheDir(context)
        pruneStaleCache(cacheDir, maxKeep = MAX_SHARED_JOURNAL_CACHE_FILES)

        val safeName = PhotoExportContract.buildExportDisplayName(
            recordId = "journal_$recordId",
            capturedAtMillis = capturedAtMillis,
        )
        val targetFile = File(cacheDir, safeName)
        val tempFile = File(cacheDir, "$safeName.tmp")
        val authority = "${context.packageName}.fileprovider"

        runSuspendCatching {
            FileOutputStream(tempFile).use { out ->
                val ok = bitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality.coerceIn(70, 100), out)
                out.flush()
                if (!ok) return@runSuspendCatching null
            }
            if (!tempFile.exists() || tempFile.length() <= 0L) {
                runCatching { tempFile.delete() }
                return@runSuspendCatching null
            }
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                runCatching { tempFile.delete() }
            }
            if (!targetFile.exists() || targetFile.length() <= 0L) {
                return@runSuspendCatching null
            }
            FileProvider.getUriForFile(context, authority, targetFile)
        }.getOrNull().also {
            if (tempFile.exists()) {
                runCatching { tempFile.delete() }
            }
        }
    }

    private fun drawStrokeOnAndroidCanvas(
        canvas: Canvas,
        stroke: JournalStroke,
        canvasWidthPx: Float,
        canvasHeightPx: Float,
        minDimPx: Float,
        reusablePath: Path,
    ) {
        val geometry = PaperCalligraphyStrokeSpec.buildCalligraphyStrokeGeometry(stroke)
        if (geometry.sanitizedPoints.isEmpty()) return

        val maxWidthPx = PaperJournalContract.MAX_STROKE_WIDTH_PX * (minDimPx / 1080f).coerceAtLeast(1f)
        val baseWidthPx = PaperCalligraphyStrokeSpec.computeEffectiveBaseWidthPx(
            baseWidthNormalized = stroke.baseWidthNormalized,
            weightMultiplier = stroke.weightMultiplier,
            minDimPx = minDimPx,
            minStrokePx = PaperJournalContract.MIN_STROKE_WIDTH_PX,
            maxStrokePx = maxWidthPx,
        )
        val argbInt = stroke.colorArgb.toInt()
        val profile = PaperCalligraphyStrokeSpec.profileFor(stroke.tool)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            isDither = true
            strokeJoin = Paint.Join.ROUND
        }

        if (geometry.isSingleDot) {
            val pt = geometry.sanitizedPoints[0]
            val cx = pt.x * canvasWidthPx
            val cy = pt.y * canvasHeightPx
            val radius = (baseWidthPx * pt.widthRatio * 0.5f).coerceAtLeast(1f)
            paint.style = Paint.Style.FILL
            when (stroke.tool) {
                PaperBrushTool.ERASER -> {
                    paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
                    canvas.drawCircle(cx, cy, radius, paint)
                }
                PaperBrushTool.WATERCOLOR -> {
                    paint.color = applyAlpha(argbInt, (stroke.opacity * 0.35f).coerceIn(0.02f, 1f))
                    canvas.drawCircle(cx, cy, radius * 1.45f, paint)
                    paint.color = applyAlpha(argbInt, (stroke.opacity * 0.65f).coerceIn(0.02f, 1f))
                    canvas.drawCircle(cx, cy, radius * 0.90f, paint)
                }
                else -> {
                    paint.color = applyAlpha(argbInt, stroke.opacity)
                    canvas.drawCircle(cx, cy, radius, paint)
                }
            }
            return
        }

        val segments = geometry.segments
        paint.style = Paint.Style.STROKE
        when (stroke.tool) {
            PaperBrushTool.FOUNTAIN_PEN -> {
                paint.color = applyAlpha(argbInt, stroke.opacity)
                paint.strokeCap = Paint.Cap.ROUND
                for (seg in segments) {
                    reusablePath.reset()
                    reusablePath.moveTo(seg.startX * canvasWidthPx, seg.startY * canvasHeightPx)
                    reusablePath.quadTo(
                        seg.ctrlX * canvasWidthPx,
                        seg.ctrlY * canvasHeightPx,
                        seg.endX * canvasWidthPx,
                        seg.endY * canvasHeightPx,
                    )
                    paint.strokeWidth = (baseWidthPx * seg.widthRatio)
                        .coerceIn(PaperJournalContract.MIN_STROKE_WIDTH_PX, maxWidthPx)
                    canvas.drawPath(reusablePath, paint)
                }
            }

            PaperBrushTool.MARKER -> {
                buildSmoothAndroidPathFromSegments(segments, canvasWidthPx, canvasHeightPx, reusablePath)
                paint.color = applyAlpha(argbInt, stroke.opacity)
                paint.strokeCap = Paint.Cap.SQUARE
                paint.strokeWidth = baseWidthPx
                canvas.drawPath(reusablePath, paint)
            }

            PaperBrushTool.PENCIL -> {
                buildSmoothAndroidPathFromSegments(segments, canvasWidthPx, canvasHeightPx, reusablePath)
                val cleanPts = geometry.sanitizedPoints
                val avgRatio = segments.map { it.widthRatio }.average().toFloat().coerceIn(0.70f, 1.25f)
                val effectivePencilWidth = (baseWidthPx * avgRatio)
                    .coerceIn(PaperJournalContract.MIN_STROKE_WIDTH_PX, maxWidthPx)
                paint.color = applyAlpha(argbInt, (stroke.opacity * 0.72f).coerceIn(0.05f, 1f))
                paint.strokeCap = Paint.Cap.ROUND
                paint.strokeWidth = effectivePencilWidth
                canvas.drawPath(reusablePath, paint)

                val grainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = applyAlpha(argbInt, (stroke.opacity * profile.grainAlphaScale).coerceIn(0.04f, 0.65f))
                }
                val grainRadius = (effectivePencilWidth * profile.grainRadiusRatio).coerceAtLeast(0.8f)
                val step = if (cleanPts.size > 160) 2 else 1
                val density = profile.grainDensity.coerceIn(1, 2)
                var idx = 0
                while (idx < cleanPts.size) {
                    val p = cleanPts[idx]
                    for (sub in 0 until density) {
                        val (jitterX, jitterY) = PaperCalligraphyStrokeSpec.computePencilGrainOffset(
                            pointIndex = idx,
                            grainSubIndex = sub,
                            timestampMs = p.timestampMs,
                            baseWidthPx = effectivePencilWidth,
                            profile = profile,
                        )
                        canvas.drawCircle(
                            p.x * canvasWidthPx + jitterX,
                            p.y * canvasHeightPx + jitterY,
                            grainRadius,
                            grainPaint,
                        )
                    }
                    idx += step
                }
            }

            PaperBrushTool.WATERCOLOR -> {
                buildSmoothAndroidPathFromSegments(segments, canvasWidthPx, canvasHeightPx, reusablePath)
                paint.strokeCap = Paint.Cap.ROUND
                val avgRatio = segments.map { it.widthRatio }.average().toFloat().coerceIn(0.82f, 1.28f)
                val layers = PaperCalligraphyStrokeSpec.computeWatercolorLayers(
                    baseWidthPx = baseWidthPx,
                    opacity = stroke.opacity,
                    averageWidthRatio = avgRatio,
                    profile = profile,
                )
                val wetEdgeArgb = darkenArgbForWetEdge(argbInt)
                for (layer in layers) {
                    val baseRgb = if (layer.isWetEdge) wetEdgeArgb else argbInt
                    paint.color = applyAlpha(baseRgb, layer.alpha)
                    paint.strokeWidth = layer.widthPx
                    canvas.drawPath(reusablePath, paint)
                }
            }

            PaperBrushTool.ERASER -> {
                buildSmoothAndroidPathFromSegments(segments, canvasWidthPx, canvasHeightPx, reusablePath)
                paint.strokeCap = Paint.Cap.ROUND
                paint.strokeWidth = baseWidthPx
                paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
                canvas.drawPath(reusablePath, paint)
            }
        }
    }

    private fun buildSmoothAndroidPathFromSegments(
        segments: List<PaperBezierSegment>,
        canvasWidthPx: Float,
        canvasHeightPx: Float,
        outPath: Path,
    ) {
        outPath.reset()
        if (segments.isEmpty()) return
        val first = segments[0]
        outPath.moveTo(first.startX * canvasWidthPx, first.startY * canvasHeightPx)
        for (seg in segments) {
            outPath.quadTo(
                seg.ctrlX * canvasWidthPx,
                seg.ctrlY * canvasHeightPx,
                seg.endX * canvasWidthPx,
                seg.endY * canvasHeightPx,
            )
        }
    }

    private fun darkenArgbForWetEdge(argb: Int): Int {
        val r = (((argb shr 16) and 0xFF) * 0.80f).roundToInt().coerceIn(0, 255)
        val g = (((argb shr 8) and 0xFF) * 0.80f).roundToInt().coerceIn(0, 255)
        val b = ((argb and 0xFF) * 0.80f).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun drawStickerOnAndroidCanvas(
        context: Context,
        canvas: Canvas,
        sticker: JournalStickerItem,
        canvasWidthPx: Float,
        canvasHeightPx: Float,
        minDimPx: Float,
        defaultDateLabel: String,
    ) {
        val (cx, cy) = PaperJournalStickerAndExportContract.mapNormalizedToExportPx(
            normX = sticker.x,
            normY = sticker.y,
            exportWidthPx = canvasWidthPx.roundToInt(),
            exportHeightPx = canvasHeightPx.roundToInt(),
        )
        val (w, h) = PaperJournalStickerAndExportContract.computeStickerSizePx(
            kind = sticker.kind,
            canvasMinDimensionPx = minDimPx,
            scale = sticker.scale,
        )
        val baseArgb = sticker.colorArgb.toInt()

        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(sticker.rotationDeg)

        val halfW = w * 0.5f
        val halfH = h * 0.5f

        when (sticker.kind) {
            JournalStickerKind.WASHI_TAPE_WARM -> {
                // 暖色半透明锯齿撕边和纸胶带
                val tapePath = Path().apply {
                    val jagW = (w * 0.032f).coerceAtLeast(3f)
                    val steps = 6
                    moveTo(-halfW + jagW, -halfH)
                    lineTo(halfW - jagW, -halfH)
                    for (i in 1..steps) {
                        val y = -halfH + h * (i.toFloat() / steps)
                        val x = if (i % 2 == 1) halfW else halfW - jagW
                        lineTo(x, y)
                    }
                    lineTo(-halfW + jagW, halfH)
                    for (i in steps - 1 downTo 0) {
                        val y = -halfH + h * (i.toFloat() / steps)
                        val x = if (i % 2 == 1) -halfW else -halfW + jagW
                        lineTo(x, y)
                    }
                    close()
                }
                val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = applyAlpha(baseArgb, 0.78f)
                }
                canvas.drawPath(tapePath, fillPaint)

                // 和纸纤维微斜纹
                val fiberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = (h * 0.035f).coerceAtLeast(1f)
                    color = applyAlpha(Color.WHITE, 0.24f)
                }
                var x = -halfW + h * 0.35f
                while (x < halfW - h * 0.15f) {
                    canvas.drawLine(x, -halfH * 0.85f, x - h * 0.35f, halfH * 0.85f, fiberPaint)
                    x += h * 0.42f
                }

                val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = (h * 0.028f).coerceAtLeast(1f)
                    color = applyAlpha(Color.BLACK, 0.14f)
                }
                canvas.drawPath(tapePath, edgePaint)
            }

            JournalStickerKind.DATE_STAMP -> {
                // 复古双框日期微邮戳
                val outerRect = RectF(-halfW, -halfH, halfW, halfH)
                val inset = (min(w, h) * 0.10f).coerceAtLeast(2f)
                val innerRect = RectF(-halfW + inset, -halfH + inset, halfW - inset, halfH - inset)
                val radius = h * 0.14f

                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = applyAlpha(baseArgb, 0.10f)
                }
                canvas.drawRoundRect(outerRect, radius, radius, bgPaint)

                val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = (h * 0.048f).coerceAtLeast(1.8f)
                    color = applyAlpha(baseArgb, 0.88f)
                }
                canvas.drawRoundRect(outerRect, radius, radius, strokePaint)

                strokePaint.strokeWidth = (h * 0.024f).coerceAtLeast(1f)
                strokePaint.pathEffect = DashPathEffect(floatArrayOf(h * 0.10f, h * 0.06f), 0f)
                canvas.drawRoundRect(innerRect, radius * 0.65f, radius * 0.65f, strokePaint)

                val stampText = sticker.label.ifBlank { defaultDateLabel }
                val monoTypeface = runCatching {
                    ResourcesCompat.getFont(context, R.font.jetbrains_mono)
                }.getOrNull() ?: Typeface.MONOSPACE
                val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = monoTypeface
                    color = applyAlpha(baseArgb, 0.92f)
                    textAlign = Paint.Align.CENTER
                    textSize = (h * 0.34f).coerceAtLeast(10f)
                    letterSpacing = 0.08f
                }
                val baselineY = -(textPaint.descent() + textPaint.ascent()) * 0.5f
                canvas.drawText(stampText, 0f, baselineY, textPaint)
            }

            JournalStickerKind.WAX_SEAL -> {
                // 浮雕暖红火漆微印（有机不规则外缘 + 凹陷内环 + 极简微星）
                val r = min(halfW, halfH) * 0.92f
                val sealPath = Path()
                val vertices = 24
                for (i in 0..vertices) {
                    val angle = (2.0 * PI * i / vertices).toFloat()
                    val wobble = 1f + 0.065f * sin(angle * 3f + 0.6f) + 0.035f * cos(angle * 5f)
                    val px = cos(angle) * r * wobble
                    val py = sin(angle) * r * wobble
                    if (i == 0) sealPath.moveTo(px, py) else sealPath.lineTo(px, py)
                }
                sealPath.close()

                val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = applyAlpha(baseArgb, 0.94f)
                }
                canvas.drawPath(sealPath, fillPaint)

                val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = (r * 0.12f).coerceAtLeast(2f)
                    color = applyAlpha(Color.WHITE, 0.22f)
                }
                canvas.drawCircle(0f, 0f, r * 0.72f, rimPaint)

                val innerShade = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = (r * 0.06f).coerceAtLeast(1.2f)
                    color = applyAlpha(Color.BLACK, 0.26f)
                }
                canvas.drawCircle(0f, 0f, r * 0.64f, innerShade)

                // 中心微菱星浮雕
                val starR = r * 0.30f
                val starPath = Path().apply {
                    moveTo(0f, -starR)
                    lineTo(starR * 0.28f, -starR * 0.28f)
                    lineTo(starR, 0f)
                    lineTo(starR * 0.28f, starR * 0.28f)
                    lineTo(0f, starR)
                    lineTo(-starR * 0.28f, starR * 0.28f)
                    lineTo(-starR, 0f)
                    lineTo(-starR * 0.28f, -starR * 0.28f)
                    close()
                }
                val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = applyAlpha(Color.WHITE, 0.78f)
                }
                canvas.drawPath(starPath, starPaint)
            }

            JournalStickerKind.POLAROID_CORNER -> {
                // 相片手工牛皮纸胶角贴
                val cornerPath = Path().apply {
                    moveTo(-halfW, -halfH)
                    lineTo(halfW, -halfH)
                    lineTo(-halfW, halfH)
                    close()
                }
                val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = applyAlpha(baseArgb, 0.88f)
                }
                canvas.drawPath(cornerPath, fillPaint)

                val foldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = (min(w, h) * 0.045f).coerceAtLeast(1.4f)
                    color = applyAlpha(Color.BLACK, 0.22f)
                }
                canvas.drawLine(-halfW * 0.82f, halfH * 0.56f, halfW * 0.56f, -halfH * 0.82f, foldPaint)
            }

            JournalStickerKind.STAR_MARK -> {
                // 手绘四芒微星标
                val r = min(halfW, halfH) * 0.88f
                val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                    strokeWidth = (r * 0.14f).coerceAtLeast(2f)
                    color = applyAlpha(baseArgb, 0.94f)
                }
                val starPath = Path().apply {
                    moveTo(0f, -r)
                    quadTo(r * 0.12f, -r * 0.12f, r, 0f)
                    quadTo(r * 0.12f, r * 0.12f, 0f, r)
                    quadTo(-r * 0.12f, r * 0.12f, -r, 0f)
                    quadTo(-r * 0.12f, -r * 0.12f, 0f, -r)
                    close()
                }
                canvas.drawPath(starPath, strokePaint)
                val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = applyAlpha(baseArgb, 0.85f)
                }
                canvas.drawCircle(r * 0.68f, -r * 0.62f, r * 0.10f, dotPaint)
            }

            JournalStickerKind.ARROW_DOODLE -> {
                // 手绘弧线指示箭头
                val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                    strokeWidth = (h * 0.085f).coerceAtLeast(2.2f)
                    color = applyAlpha(baseArgb, 0.94f)
                }
                val shaftPath = Path().apply {
                    moveTo(-halfW * 0.84f, halfH * 0.36f)
                    quadTo(-halfW * 0.05f, -halfH * 0.56f, halfW * 0.78f, -halfH * 0.06f)
                }
                canvas.drawPath(shaftPath, strokePaint)

                val headPath = Path().apply {
                    moveTo(halfW * 0.44f, -halfH * 0.44f)
                    lineTo(halfW * 0.82f, -halfH * 0.04f)
                    lineTo(halfW * 0.38f, halfH * 0.28f)
                }
                canvas.drawPath(headPath, strokePaint)
            }
        }

        canvas.restore()
    }

    private fun drawTextNoteOnAndroidCanvas(
        context: Context,
        canvas: Canvas,
        note: JournalTextNoteItem,
        canvasWidthPx: Float,
        canvasHeightPx: Float,
        minDimPx: Float,
    ) {
        if (note.text.isBlank()) return
        val (cx, cy) = PaperJournalStickerAndExportContract.mapNormalizedToExportPx(
            normX = note.x,
            normY = note.y,
            exportWidthPx = canvasWidthPx.roundToInt(),
            exportHeightPx = canvasHeightPx.roundToInt(),
        )
        val fontSizePx = PaperJournalStickerAndExportContract.computeTextNoteFontSizePx(
            canvasMinDimensionPx = minDimPx,
            scale = note.scale,
        )
        val typeface = resolveAndroidTypeface(context, note.fontStyle)
        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            textSize = fontSizePx
            color = note.colorArgb.toInt()
            setShadowLayer(fontSizePx * 0.14f, 0f, fontSizePx * 0.04f, Color.argb(128, 0, 0, 0))
        }

        val maxLayoutWidth = (canvasWidthPx * 0.74f).roundToInt().coerceAtLeast(120)
        val layout = StaticLayout.Builder
            .obtain(note.text, 0, note.text.length, textPaint, maxLayoutWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(0f, 1.24f)
            .setIncludePad(false)
            .build()

        var maxLineWidth = 0f
        for (i in 0 until layout.lineCount) {
            val lw = layout.getLineWidth(i)
            if (lw > maxLineWidth) maxLineWidth = lw
        }
        val contentW = maxLineWidth.coerceAtLeast(fontSizePx)
        val contentH = layout.height.toFloat().coerceAtLeast(fontSizePx)
        val padH = fontSizePx * 0.44f
        val padV = fontSizePx * 0.28f

        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(note.rotationDeg)

        // 克制半透明柔光底托（亮色墨水配暖黑曜石微托，深色墨水配暖象牙纸托，保证照片明暗区清晰可读）
        val isDarkInk = isColorDark(note.colorArgb.toInt())
        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = if (isDarkInk) Color.argb(214, 245, 239, 228) else Color.argb(118, 30, 26, 22)
        }
        val pillRect = RectF(
            -contentW * 0.5f - padH,
            -contentH * 0.5f - padV,
            contentW * 0.5f + padH,
            contentH * 0.5f + padV,
        )
        canvas.drawRoundRect(pillRect, fontSizePx * 0.30f, fontSizePx * 0.30f, pillPaint)

        canvas.translate(-layout.width * 0.5f, -contentH * 0.5f)
        layout.draw(canvas)
        canvas.restore()
    }

    private fun drawArchivalSignatureIfEligible(
        context: Context,
        bitmap: Bitmap,
        canvas: Canvas,
        document: PaperJournalDocument,
        canvasWidthPx: Float,
        canvasHeightPx: Float,
        minDimPx: Float,
    ) {
        if (!PaperJournalArchivalSignatureSpec.shouldRenderSignature(
                hasStrokes = document.strokes.isNotEmpty(),
                hasStickers = document.stickers.isNotEmpty(),
                hasTextNotes = document.textNotes.isNotEmpty(),
            )
        ) {
            return
        }
        if (canvasWidthPx <= 0f || canvasHeightPx <= 0f || bitmap.width <= 0 || bitmap.height <= 0) {
            return
        }

        val marginPx = PaperJournalArchivalSignatureSpec.computeMarginPx(minDimPx)
        val textSizePx = PaperJournalArchivalSignatureSpec.computeTextSizePx(minDimPx)
        val typeface = resolveAndroidTypeface(context, JournalTextFontStyle.HANDWRITING_SERIF)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            this.textSize = textSizePx
            this.textAlign = Paint.Align.RIGHT
            this.isSubpixelText = true
        }

        val textWidthPx = paint.measureText(PaperJournalArchivalSignatureSpec.SIGNATURE_TEXT)
            .coerceAtLeast(textSizePx)
        val fm = paint.fontMetrics
        val rightX = (canvasWidthPx - marginPx).coerceIn(0f, canvasWidthPx)
        val bottomY = (canvasHeightPx - marginPx).coerceIn(0f, canvasHeightPx)
        val baselineY = bottomY - fm.descent
        val sigLeftPx = (rightX - textWidthPx).coerceIn(0f, canvasWidthPx)
        val sigTopPx = (baselineY + fm.ascent).coerceIn(0f, canvasHeightPx)

        val signatureBoxNormalized = PaperJournalArchivalSignatureSpec.toNormalizedAabb(
            leftPx = sigLeftPx,
            topPx = sigTopPx,
            rightPx = rightX,
            bottomPx = bottomY,
            canvasWidthPx = canvasWidthPx,
            canvasHeightPx = canvasHeightPx,
        )

        if (PaperJournalArchivalSignatureSpec.shouldYieldForUserArtwork(
                signatureBoxNormalized = signatureBoxNormalized,
                stickers = document.stickers,
                textNotes = document.textNotes,
                canvasWidthPx = canvasWidthPx,
                canvasHeightPx = canvasHeightPx,
                minDimPx = minDimPx,
            )
        ) {
            return
        }

        val samplePoints = PaperJournalArchivalSignatureSpec.computeSampleGridPoints(
            leftPx = sigLeftPx,
            topPx = sigTopPx,
            rightPx = rightX,
            bottomPx = bottomY,
            bitmapWidth = bitmap.width,
            bitmapHeight = bitmap.height,
        )
        val samples = IntArray(samplePoints.size) { index ->
            val (px, py) = samplePoints[index]
            bitmap.getPixel(px, py)
        }
        val backgroundLuminance = PaperJournalArchivalSignatureSpec.computePatchRelativeLuminance(samples)
        val palette = PaperJournalArchivalSignatureSpec.resolveSignatureInkPalette(backgroundLuminance)

        paint.color = palette.textColorArgb
        val shadowRadiusPx = palette.computeShadowRadiusPx(minDimPx)
        val shadowDyPx = palette.computeShadowDyPx(minDimPx)
        if (shadowRadiusPx > 0f) {
            paint.setShadowLayer(shadowRadiusPx, 0f, shadowDyPx, palette.shadowColorArgb)
        }
        canvas.drawText(PaperJournalArchivalSignatureSpec.SIGNATURE_TEXT, rightX, baselineY, paint)
    }

    internal fun resolveAndroidTypeface(context: Context, style: JournalTextFontStyle): Typeface {
        return when (style) {
            JournalTextFontStyle.HANDWRITING_SERIF -> runCatching {
                ResourcesCompat.getFont(context, R.font.yozai_handwriting)
            }.getOrNull() ?: runCatching {
                ResourcesCompat.getFont(context, R.font.lxgw_wenkai)
            }.getOrNull() ?: Typeface.SERIF
            JournalTextFontStyle.MODERN_SANS -> Typeface.SANS_SERIF
            JournalTextFontStyle.TYPEWRITER_MONO -> runCatching {
                ResourcesCompat.getFont(context, R.font.jetbrains_mono)
            }.getOrNull() ?: Typeface.MONOSPACE
        }
    }

    private fun applyExifOrientation(source: Bitmap, orientation: Int): Bitmap {
        val transform = MediaStoreExifAndMigrationIntegrityContract.resolveExifOrientationTransform(orientation)
        if (!transform.needsTransform) return source
        val matrix = Matrix()
        if (transform.rotationDegrees != 0) {
            matrix.postRotate(transform.rotationDegrees.toFloat())
        }
        if (transform.flipHorizontal) {
            matrix.postScale(-1f, 1f)
        }
        if (matrix.isIdentity) return source
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    private fun applyAlpha(argb: Int, alphaFraction: Float): Int {
        val a = (alphaFraction.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        return (argb and 0x00FFFFFF) or (a shl 24)
    }

    private fun isColorDark(argb: Int): Boolean {
        val r = Color.red(argb)
        val g = Color.green(argb)
        val b = Color.blue(argb)
        val luminance = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
        return luminance < 0.36
    }

    private fun formatDefaultStampDate(timestampMillis: Long): String {
        val safeMillis = if (timestampMillis > 0L) timestampMillis else System.currentTimeMillis()
        return SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date(safeMillis))
    }

    private fun pruneStaleCache(cacheDir: File, maxKeep: Int) {
        val files = cacheDir.listFiles { f -> f.isFile } ?: return
        if (files.size <= maxKeep) return
        files.sortedByDescending { it.lastModified() }
            .drop(maxKeep)
            .forEach { old -> runCatching { old.delete() } }
    }
}

/**
 * 归一化 `[0f, 1f]` 轴对齐包围盒（纯 Kotlin，零 Android 依赖）。
 */
internal data class NormalizedAabb(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    /** 向四周外扩指定归一化呼吸缓冲，并钳制在 `[0f, 1f]`。 */
    fun expanded(buffer: Float): NormalizedAabb {
        val safeBuffer = if (buffer.isFinite() && buffer > 0f) buffer else 0f
        return NormalizedAabb(
            left = (left - safeBuffer).coerceIn(0f, 1f),
            top = (top - safeBuffer).coerceIn(0f, 1f),
            right = (right + safeBuffer).coerceIn(0f, 1f),
            bottom = (bottom + safeBuffer).coerceIn(0f, 1f),
        )
    }

    /** 判断两个归一化 AABB 是否存在任意重叠（含边相接）。 */
    fun intersects(other: NormalizedAabb): Boolean =
        left <= other.right && right >= other.left && top <= other.bottom && bottom >= other.top
}

/**
 * 典藏手写签名水印双态自适应墨色与微影规格（纯 Kotlin，零 Android 依赖）。
 */
internal data class ArchivalSignatureInkPalette(
    val isDarkBackground: Boolean,
    val textColorRgb: Int,
    val textAlpha: Float,
    val textColorArgb: Int,
    val shadowColorRgb: Int,
    val shadowAlpha: Float,
    val shadowColorArgb: Int,
    val shadowRadiusRatio: Float,
    val shadowDyRatio: Float,
) {
    fun computeShadowRadiusPx(minDimPx: Float): Float {
        val safeMinDim = if (minDimPx.isFinite() && minDimPx > 0f) minDimPx else 360f
        return safeMinDim * shadowRadiusRatio
    }

    fun computeShadowDyPx(minDimPx: Float): Float {
        val safeMinDim = if (minDimPx.isFinite() && minDimPx > 0f) minDimPx else 360f
        return safeMinDim * shadowDyRatio
    }
}

/**
 * 手账合成导出典藏手写签名水印（`— 像诉`）纯 Kotlin 契约（零 Android 依赖，可纯 JVM 单测）。
 *
 * 设计原则：
 * - 仅当手账存在真实二创内容（笔迹、贴纸或文字便签）时绘制；空文档严格零绘制；
 * - 对底图右下角签名区域按 5×3（15 点）均匀网格采样，遵循 Rec.709 计算相对亮度；
 * - 按亮度阈值 `0.52f` 自动切换暗底暖象牙墨与亮底暖浓咖墨及微弱立体影/奶白描光；
 * - 签名包围盒归一化并外扩 `0.015f` 呼吸缓冲，若与任一用户贴纸或便签发生 AABB 碰撞则静默退让。
 */
internal object PaperJournalArchivalSignatureSpec {

    const val SIGNATURE_TEXT: String = "— 像诉"

    const val LUMINANCE_THRESHOLD: Float = 0.52f
    const val DEFAULT_FALLBACK_LUMINANCE: Float = 0.5f

    const val MARGIN_RATIO: Float = 0.036f
    const val TEXT_SIZE_RATIO: Float = 0.026f
    const val MIN_TEXT_SIZE_PX: Float = 22f
    const val MAX_TEXT_SIZE_PX: Float = 44f

    const val COLLISION_BUFFER: Float = 0.015f

    const val SAMPLE_GRID_COLS: Int = 5
    const val SAMPLE_GRID_ROWS: Int = 3

    const val DARK_BG_TEXT_RGB: Int = 0xF4ECE0
    const val DARK_BG_TEXT_ALPHA: Float = 0.80f
    const val DARK_BG_SHADOW_RGB: Int = 0x1E1813
    const val DARK_BG_SHADOW_ALPHA: Float = 0.36f
    const val DARK_BG_SHADOW_RADIUS_RATIO: Float = 0.004f
    const val DARK_BG_SHADOW_DY_RATIO: Float = 0.0012f

    const val LIGHT_BG_TEXT_RGB: Int = 0x3E3228
    const val LIGHT_BG_TEXT_ALPHA: Float = 0.76f
    const val LIGHT_BG_SHADOW_RGB: Int = 0xFBF6EE
    const val LIGHT_BG_SHADOW_ALPHA: Float = 0.42f
    const val LIGHT_BG_SHADOW_RADIUS_RATIO: Float = 0.004f
    const val LIGHT_BG_SHADOW_DY_RATIO: Float = 0f

    private val DARK_BACKGROUND_PALETTE = ArchivalSignatureInkPalette(
        isDarkBackground = true,
        textColorRgb = DARK_BG_TEXT_RGB,
        textAlpha = DARK_BG_TEXT_ALPHA,
        textColorArgb = withAlphaRgb(DARK_BG_TEXT_RGB, DARK_BG_TEXT_ALPHA),
        shadowColorRgb = DARK_BG_SHADOW_RGB,
        shadowAlpha = DARK_BG_SHADOW_ALPHA,
        shadowColorArgb = withAlphaRgb(DARK_BG_SHADOW_RGB, DARK_BG_SHADOW_ALPHA),
        shadowRadiusRatio = DARK_BG_SHADOW_RADIUS_RATIO,
        shadowDyRatio = DARK_BG_SHADOW_DY_RATIO,
    )

    private val LIGHT_BACKGROUND_PALETTE = ArchivalSignatureInkPalette(
        isDarkBackground = false,
        textColorRgb = LIGHT_BG_TEXT_RGB,
        textAlpha = LIGHT_BG_TEXT_ALPHA,
        textColorArgb = withAlphaRgb(LIGHT_BG_TEXT_RGB, LIGHT_BG_TEXT_ALPHA),
        shadowColorRgb = LIGHT_BG_SHADOW_RGB,
        shadowAlpha = LIGHT_BG_SHADOW_ALPHA,
        shadowColorArgb = withAlphaRgb(LIGHT_BG_SHADOW_RGB, LIGHT_BG_SHADOW_ALPHA),
        shadowRadiusRatio = LIGHT_BG_SHADOW_RADIUS_RATIO,
        shadowDyRatio = LIGHT_BG_SHADOW_DY_RATIO,
    )

    /** 仅当手账文档包含真实用户二创内容时返回 `true`。 */
    fun shouldRenderSignature(
        hasStrokes: Boolean,
        hasStickers: Boolean,
        hasTextNotes: Boolean,
    ): Boolean = hasStrokes || hasStickers || hasTextNotes

    /** 计算右下角留白边距：`minDim * 0.036f`。 */
    fun computeMarginPx(minDimPx: Float): Float {
        val safeMinDim = if (minDimPx.isFinite() && minDimPx > 0f) minDimPx else 360f
        return safeMinDim * MARGIN_RATIO
    }

    /** 计算手写签名字号：`(minDim * 0.026f).coerceIn(22f, 44f)`。 */
    fun computeTextSizePx(minDimPx: Float): Float {
        val safeMinDim = if (minDimPx.isFinite() && minDimPx > 0f) minDimPx else 360f
        return (safeMinDim * TEXT_SIZE_RATIO).coerceIn(MIN_TEXT_SIZE_PX, MAX_TEXT_SIZE_PX)
    }

    /**
     * 基于 Rec.709（`0.2126 * R + 0.7152 * G + 0.0722 * B`）计算采样区域的平均相对亮度 `[0f, 1f]`。
     * 空数组安全兜底返回 `0.5f`。
     */
    fun computePatchRelativeLuminance(argbSamples: IntArray): Float {
        if (argbSamples.isEmpty()) return DEFAULT_FALLBACK_LUMINANCE
        var totalLuminance = 0.0
        for (argb in argbSamples) {
            val r = (argb ushr 16) and 0xFF
            val g = (argb ushr 8) and 0xFF
            val b = argb and 0xFF
            totalLuminance += (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255.0
        }
        return (totalLuminance / argbSamples.size).toFloat().coerceIn(0f, 1f)
    }

    /** 按底图区域相对亮度解析双态自适应墨色与微影规格（`< 0.52f` 暗底 vs `>= 0.52f` 亮底）。 */
    fun resolveSignatureInkPalette(backgroundLuminance: Float): ArchivalSignatureInkPalette {
        val safeLuminance = if (backgroundLuminance.isFinite()) {
            backgroundLuminance.coerceIn(0f, 1f)
        } else {
            DEFAULT_FALLBACK_LUMINANCE
        }
        return if (safeLuminance < LUMINANCE_THRESHOLD) {
            DARK_BACKGROUND_PALETTE
        } else {
            LIGHT_BACKGROUND_PALETTE
        }
    }

    /**
     * 在给定像素矩形区域内生成 5×3（15 点）均匀网格采样像素坐标，并严格 clamp 至 `[0, width-1]` / `[0, height-1]`。
     */
    fun computeSampleGridPoints(
        leftPx: Float,
        topPx: Float,
        rightPx: Float,
        bottomPx: Float,
        bitmapWidth: Int,
        bitmapHeight: Int,
    ): List<Pair<Int, Int>> {
        if (bitmapWidth <= 0 || bitmapHeight <= 0) return emptyList()
        val maxX = bitmapWidth - 1
        val maxY = bitmapHeight - 1
        val safeLeft = (if (leftPx.isFinite()) leftPx else 0f).coerceIn(0f, maxX.toFloat())
        val safeRight = (if (rightPx.isFinite()) rightPx else maxX.toFloat()).coerceIn(safeLeft, maxX.toFloat())
        val safeTop = (if (topPx.isFinite()) topPx else 0f).coerceIn(0f, maxY.toFloat())
        val safeBottom = (if (bottomPx.isFinite()) bottomPx else maxY.toFloat()).coerceIn(safeTop, maxY.toFloat())

        val points = ArrayList<Pair<Int, Int>>(SAMPLE_GRID_COLS * SAMPLE_GRID_ROWS)
        for (row in 0 until SAMPLE_GRID_ROWS) {
            val fy = (row + 0.5f) / SAMPLE_GRID_ROWS.toFloat()
            val py = (safeTop + (safeBottom - safeTop) * fy).roundToInt().coerceIn(0, maxY)
            for (col in 0 until SAMPLE_GRID_COLS) {
                val fx = (col + 0.5f) / SAMPLE_GRID_COLS.toFloat()
                val px = (safeLeft + (safeRight - safeLeft) * fx).roundToInt().coerceIn(0, maxX)
                points.add(px to py)
            }
        }
        return points
    }

    /** 将像素包围盒转换为 `[0f, 1f]` 归一化 AABB。 */
    fun toNormalizedAabb(
        leftPx: Float,
        topPx: Float,
        rightPx: Float,
        bottomPx: Float,
        canvasWidthPx: Float,
        canvasHeightPx: Float,
    ): NormalizedAabb {
        val safeW = if (canvasWidthPx.isFinite() && canvasWidthPx > 0f) canvasWidthPx else 1f
        val safeH = if (canvasHeightPx.isFinite() && canvasHeightPx > 0f) canvasHeightPx else 1f
        val l = (if (leftPx.isFinite()) leftPx / safeW else 0f).coerceIn(0f, 1f)
        val t = (if (topPx.isFinite()) topPx / safeH else 0f).coerceIn(0f, 1f)
        val r = (if (rightPx.isFinite()) rightPx / safeW else l).coerceIn(l, 1f)
        val b = (if (bottomPx.isFinite()) bottomPx / safeH else t).coerceIn(t, 1f)
        return NormalizedAabb(left = l, top = t, right = r, bottom = b)
    }

    /** 估算单枚贴纸（含旋转角度）的归一化 AABB。 */
    fun estimateStickerNormalizedAabb(
        sticker: JournalStickerItem,
        canvasWidthPx: Float,
        canvasHeightPx: Float,
        minDimPx: Float,
    ): NormalizedAabb {
        val safeW = if (canvasWidthPx.isFinite() && canvasWidthPx > 0f) canvasWidthPx else 1f
        val safeH = if (canvasHeightPx.isFinite() && canvasHeightPx > 0f) canvasHeightPx else 1f
        val (wPx, hPx) = PaperJournalStickerAndExportContract.computeStickerSizePx(
            kind = sticker.kind,
            canvasMinDimensionPx = minDimPx,
            scale = sticker.scale,
        )
        val (rotW, rotH) = computeRotatedExtentPx(wPx, hPx, sticker.rotationDeg)
        val cx = PaperJournalContract.sanitizeNormalizedCoord(sticker.x)
        val cy = PaperJournalContract.sanitizeNormalizedCoord(sticker.y)
        val halfNormW = (rotW * 0.5f) / safeW
        val halfNormH = (rotH * 0.5f) / safeH
        return NormalizedAabb(
            left = (cx - halfNormW).coerceIn(0f, 1f),
            top = (cy - halfNormH).coerceIn(0f, 1f),
            right = (cx + halfNormW).coerceIn(0f, 1f),
            bottom = (cy + halfNormH).coerceIn(0f, 1f),
        )
    }

    /** 估算单条文字便签（含底托内边距与旋转角度）的归一化 AABB。 */
    fun estimateTextNoteNormalizedAabb(
        note: JournalTextNoteItem,
        canvasWidthPx: Float,
        canvasHeightPx: Float,
        minDimPx: Float,
    ): NormalizedAabb {
        val safeW = if (canvasWidthPx.isFinite() && canvasWidthPx > 0f) canvasWidthPx else 1f
        val safeH = if (canvasHeightPx.isFinite() && canvasHeightPx > 0f) canvasHeightPx else 1f
        val fontSizePx = PaperJournalStickerAndExportContract.computeTextNoteFontSizePx(
            canvasMinDimensionPx = minDimPx,
            scale = note.scale,
        )
        val maxLayoutWidth = (safeW * 0.74f).coerceAtLeast(120f)
        val rawLines = note.text.split('\n')
        var maxLineWidthPx = fontSizePx
        var totalVisualLines = 0
        for (line in rawLines) {
            var lineWidth = 0f
            for (ch in line) {
                lineWidth += if (ch.code <= 0x7F) fontSizePx * 0.62f else fontSizePx * 1.0f
            }
            val wrappedLines = max(1, ceil(lineWidth / maxLayoutWidth).toInt())
            totalVisualLines += wrappedLines
            val clampedLineW = min(lineWidth, maxLayoutWidth)
            if (clampedLineW > maxLineWidthPx) {
                maxLineWidthPx = clampedLineW
            }
        }
        val contentW = maxLineWidthPx.coerceAtLeast(fontSizePx)
        val contentH = (max(1, totalVisualLines) * fontSizePx * 1.24f).coerceAtLeast(fontSizePx)
        val pillW = contentW + fontSizePx * 0.44f * 2f
        val pillH = contentH + fontSizePx * 0.28f * 2f
        val (rotW, rotH) = computeRotatedExtentPx(pillW, pillH, note.rotationDeg)
        val cx = PaperJournalContract.sanitizeNormalizedCoord(note.x)
        val cy = PaperJournalContract.sanitizeNormalizedCoord(note.y)
        val halfNormW = (rotW * 0.5f) / safeW
        val halfNormH = (rotH * 0.5f) / safeH
        return NormalizedAabb(
            left = (cx - halfNormW).coerceIn(0f, 1f),
            top = (cy - halfNormH).coerceIn(0f, 1f),
            right = (cx + halfNormW).coerceIn(0f, 1f),
            bottom = (cy + halfNormH).coerceIn(0f, 1f),
        )
    }

    /**
     * 归一化 AABB 防碰撞退让判定：
     * 将签名包围盒外扩 [collisionBuffer]（默认 `0.015f`）呼吸缓冲，若任一用户贴纸或有效文字便签
     * 与扩边后的签名区域相交，则返回 `true`（静默退让、不绘制签名）。
     */
    fun shouldYieldForUserArtwork(
        signatureBoxNormalized: NormalizedAabb,
        stickers: List<JournalStickerItem>,
        textNotes: List<JournalTextNoteItem>,
        canvasWidthPx: Float,
        canvasHeightPx: Float,
        minDimPx: Float,
        collisionBuffer: Float = COLLISION_BUFFER,
    ): Boolean {
        val guardedSignatureBox = signatureBoxNormalized.expanded(collisionBuffer)
        for (sticker in stickers) {
            val stickerBox = estimateStickerNormalizedAabb(
                sticker = sticker,
                canvasWidthPx = canvasWidthPx,
                canvasHeightPx = canvasHeightPx,
                minDimPx = minDimPx,
            )
            if (guardedSignatureBox.intersects(stickerBox)) {
                return true
            }
        }
        for (note in textNotes) {
            if (note.text.isBlank()) continue
            val noteBox = estimateTextNoteNormalizedAabb(
                note = note,
                canvasWidthPx = canvasWidthPx,
                canvasHeightPx = canvasHeightPx,
                minDimPx = minDimPx,
            )
            if (guardedSignatureBox.intersects(noteBox)) {
                return true
            }
        }
        return false
    }

    private fun computeRotatedExtentPx(widthPx: Float, heightPx: Float, rotationDeg: Float): Pair<Float, Float> {
        val safeDeg = if (rotationDeg.isFinite()) rotationDeg else 0f
        val rad = safeDeg.toDouble() * PI / 180.0
        val absCos = abs(cos(rad)).toFloat()
        val absSin = abs(sin(rad)).toFloat()
        val rotW = widthPx * absCos + heightPx * absSin
        val rotH = widthPx * absSin + heightPx * absCos
        return rotW to rotH
    }

    private fun withAlphaRgb(rgb: Int, alphaFraction: Float): Int {
        val a = (alphaFraction.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        return (rgb and 0x00FFFFFF) or (a shl 24)
    }
}
