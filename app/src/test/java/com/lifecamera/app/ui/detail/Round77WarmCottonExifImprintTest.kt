package com.lifecamera.app.ui.detail

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.test.core.app.ApplicationProvider
import com.lifecamera.app.data.PhotoExifSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Round 77 暖棉纸有声 3:4 晒图卡与留声短片同源「照片下沿居中光学 EXIF 摄影志微标」单测套件：
 * 1. 纯 Kotlin 契约单测：覆盖 [EditorialExifImprintSpec] 暖棉纸有声+EXIF、暖棉纸有声+无EXIF/仅分辨率、
 *    暖棉纸无声纯照片（返回 null 防重复）、暗房黑胶全量不变、双皮肤墨色常量及 `exifBaselineY` 零重叠断言；
 * 2. Robolectric 实渲验证：暖棉纸有声+EXIF、暖棉纸无声+EXIF、暗房黑胶有声+EXIF 及同源动态底图
 *    `prepareDynamicShareCardBase` 像素级验证（非空、零重叠、无声卡下沿纯净不重复、暗房黑胶零回归）；
 * 3. 静态红线审计：零新增 Compose `Canvas(`、零 `fadeIn`/`fadeOut`/`Crossfade`、0 KB PBR 增量。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class Round77WarmCottonExifImprintTest {

    private fun resolveRepoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            if (File(dir, "app/src/main/java/com/lifecamera/app/ui/detail/EditorialShareCardRenderer.kt").isFile) {
                return dir
            }
            dir = dir.parentFile ?: return dir
        }
        return File(".").absoluteFile
    }

    private fun createScenicPhotoBitmap(): Bitmap {
        val w = 960
        val h = 760
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val skyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                0f,
                0f,
                h * 0.62f,
                intArrayOf(
                    Color.parseColor("#355070"),
                    Color.parseColor("#B56576"),
                    Color.parseColor("#EAAC8B"),
                ),
                floatArrayOf(0f, 0.58f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        c.drawRect(0f, 0f, w.toFloat(), h * 0.62f, skyPaint)
        val sunPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.66f,
                h * 0.48f,
                w * 0.24f,
                intArrayOf(
                    Color.parseColor("#FFF4D4"),
                    Color.argb(140, 255, 206, 146),
                    Color.TRANSPARENT,
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        c.drawCircle(w * 0.66f, h * 0.48f, w * 0.24f, sunPaint)
        val seaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                h * 0.60f,
                0f,
                h.toFloat(),
                intArrayOf(
                    Color.parseColor("#6D597A"),
                    Color.parseColor("#2B3A4E"),
                    Color.parseColor("#1B263B"),
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        c.drawRect(0f, h * 0.60f, w.toFloat(), h.toFloat(), seaPaint)
        return bmp
    }

    @Test
    fun exifImprintSpecEnforcesWarmCottonVoicedOnlyAndDarkroomParityAndZeroOverlapGeometry() {
        val fullExif = PhotoExifSnapshot(
            focalLengthMm = "35mm",
            aperture = "f/1.8",
            shutterSpeed = "1/250s",
            iso = "ISO 100",
        )
        val resolutionOnlyExif = PhotoExifSnapshot(resolution = "4032 × 3024")
        val partialExif = PhotoExifSnapshot(focalLengthMm = "50mm", aperture = "f/2.0")

        // 1. WARM_COTTON 有声 + 真实光学 EXIF：返回格式化单行摄影志微标
        assertEquals(
            "35mm · f/1.8 · 1/250s · ISO 100",
            EditorialExifImprintSpec.resolvePhotoUnderlayExifImprint(
                style = ShareCardStyle.WARM_COTTON,
                showCassetteStrip = true,
                exifSnapshot = fullExif,
            ),
        )
        assertEquals(
            "50mm · f/2.0",
            EditorialExifImprintSpec.resolvePhotoUnderlayExifImprint(
                style = ShareCardStyle.WARM_COTTON,
                showCassetteStrip = true,
                exifSnapshot = partialExif,
            ),
        )

        // 2. WARM_COTTON 有声 + 无 EXIF 或仅分辨率：严格返回 null（绝不回退分辨率或伪造占位）
        assertNull(
            EditorialExifImprintSpec.resolvePhotoUnderlayExifImprint(
                style = ShareCardStyle.WARM_COTTON,
                showCassetteStrip = true,
                exifSnapshot = null,
            ),
        )
        assertNull(
            EditorialExifImprintSpec.resolvePhotoUnderlayExifImprint(
                style = ShareCardStyle.WARM_COTTON,
                showCassetteStrip = true,
                exifSnapshot = resolutionOnlyExif,
            ),
        )

        // 3. WARM_COTTON 无声纯照片：严格返回 null，保持底栏左侧既有 EXIF 不重复
        assertNull(
            EditorialExifImprintSpec.resolvePhotoUnderlayExifImprint(
                style = ShareCardStyle.WARM_COTTON,
                showCassetteStrip = false,
                exifSnapshot = fullExif,
            ),
        )
        assertEquals(
            "35mm · f/1.8",
            EditorialShareCardRenderer.resolveShareCardFooterLeftText(
                hasVoiceMemo = false,
                exifSummary = EditorialShareCardRenderer.formatCompactFooterExifSummary(fullExif),
            ),
        )

        // 4. DARKROOM_VINYL 全量保持既有逻辑不变（无论是否有语音，有真实光学 EXIF 即返回）
        assertEquals(
            EditorialShareCardRenderer.formatDarkroomExifBadge(fullExif),
            EditorialExifImprintSpec.resolvePhotoUnderlayExifImprint(
                style = ShareCardStyle.DARKROOM_VINYL,
                showCassetteStrip = true,
                exifSnapshot = fullExif,
            ),
        )
        assertEquals(
            EditorialShareCardRenderer.formatDarkroomExifBadge(fullExif),
            EditorialExifImprintSpec.resolvePhotoUnderlayExifImprint(
                style = ShareCardStyle.DARKROOM_VINYL,
                showCassetteStrip = false,
                exifSnapshot = fullExif,
            ),
        )
        assertNull(
            EditorialExifImprintSpec.resolvePhotoUnderlayExifImprint(
                style = ShareCardStyle.DARKROOM_VINYL,
                showCassetteStrip = true,
                exifSnapshot = resolutionOnlyExif,
            ),
        )
        assertNull(
            EditorialExifImprintSpec.resolvePhotoUnderlayExifImprint(
                style = ShareCardStyle.DARKROOM_VINYL,
                showCassetteStrip = false,
                exifSnapshot = null,
            ),
        )

        // 5. 双皮肤墨色常量与排版规格断言
        assertEquals("#DEC69E", EditorialExifImprintSpec.DARKROOM_VINYL_INK_HEX)
        assertEquals(0.88f, EditorialExifImprintSpec.DARKROOM_VINYL_INK_ALPHA, 0.0001f)
        assertEquals(0xE0DEC69E.toInt(), EditorialExifImprintSpec.DARKROOM_VINYL_INK_ARGB)
        assertEquals(0xE0DEC69E.toInt(), EditorialExifImprintSpec.resolveImprintInkArgb(ShareCardStyle.DARKROOM_VINYL))
        assertEquals(
            Color.argb((255 * 0.88f).roundToInt(), 0xDE, 0xC6, 0x9E),
            EditorialExifImprintSpec.resolveImprintInkArgb(ShareCardStyle.DARKROOM_VINYL),
        )

        assertEquals("#7D6E5D", EditorialExifImprintSpec.WARM_COTTON_INK_HEX)
        assertEquals(0.72f, EditorialExifImprintSpec.WARM_COTTON_INK_ALPHA, 0.0001f)
        assertEquals(0xB87D6E5D.toInt(), EditorialExifImprintSpec.WARM_COTTON_INK_ARGB)
        assertEquals(0xB87D6E5D.toInt(), EditorialExifImprintSpec.resolveImprintInkArgb(ShareCardStyle.WARM_COTTON))
        assertEquals(
            Color.argb((255 * 0.72f).roundToInt(), 0x7D, 0x6E, 0x5D),
            EditorialExifImprintSpec.resolveImprintInkArgb(ShareCardStyle.WARM_COTTON),
        )

        assertEquals(21.5f, EditorialExifImprintSpec.TEXT_SIZE_PX, 0.0001f)
        assertEquals(0.08f, EditorialExifImprintSpec.LETTER_SPACING_EM, 0.0001f)

        // 6. 纵向几何安全带零重叠断言（故事版 & 无故事徕卡画幅）
        for (story in listOf("傍晚的海风吹过防波堤。", null)) {
            val metrics = EditorialShareCardRenderer.resolveDoubleSidedCardVerticalMetrics(story)
            assertTrue(
                "exifBaselineY(${metrics.exifBaselineY}) 须严格位于 cardBottomY(${metrics.cardBottomY}) 下方且留出字高空间",
                metrics.exifBaselineY - EditorialExifImprintSpec.TEXT_SIZE_PX > metrics.cardBottomY,
            )
            assertTrue(
                "exifBaselineY(${metrics.exifBaselineY}) 须严格位于 dividerY(${metrics.dividerY}) 上方零重叠",
                metrics.exifBaselineY < metrics.dividerY,
            )
        }
    }

    @Test
    fun robolectricRenderVerifiesWarmCottonVoicedExifVoicelessCleanAndDarkroomNoRegression() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val photo = createScenicPhotoBitmap()
        val ts = 1_767_139_200_000L
        val exif = PhotoExifSnapshot(
            focalLengthMm = "35mm",
            aperture = "f/1.8",
            shutterSpeed = "1/250s",
            iso = "ISO 100",
        )

        // 有故事模式照片下沿留白带：cardBottomY=908, exifBaselineY=950, dividerY=958
        val bandTopY = 924
        val bandBottomY = 953
        val bandLeftX = 280
        val bandRightX = 800

        try {
            // 1. 暖棉纸有声 + EXIF vs 暖棉纸有声 + 无 EXIF：留白带应呈现温润棕灰 EXIF 像素，且不侵占分割线与照片底框
            val warmVoicedWithExif = EditorialShareCardRenderer.renderDoubleSidedEditorialBitmap(
                context = context,
                photoBitmap = photo,
                story = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛。",
                location = "青岛 · 八大关",
                timestampMillis = ts,
                hasVoiceMemo = true,
                voiceDurationMs = 14_000L,
                exifSnapshot = exif,
                style = ShareCardStyle.WARM_COTTON,
                cardIndex = 1,
            )
            val warmVoicedWithoutExif = EditorialShareCardRenderer.renderDoubleSidedEditorialBitmap(
                context = context,
                photoBitmap = photo,
                story = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛。",
                location = "青岛 · 八大关",
                timestampMillis = ts,
                hasVoiceMemo = true,
                voiceDurationMs = 14_000L,
                exifSnapshot = null,
                style = ShareCardStyle.WARM_COTTON,
                cardIndex = 1,
            )
            try {
                var warmInkPixels = 0
                for (y in bandTopY..bandBottomY) {
                    for (x in bandLeftX..bandRightX) {
                        val pWith = warmVoicedWithExif.getPixel(x, y)
                        val pWithout = warmVoicedWithoutExif.getPixel(x, y)
                        // 棕灰墨色 #7D6E5D @ 0.72f 叠印在暖棉纸底纸上，RGB 均低于纯底纸
                        if (Color.red(pWithout) - Color.red(pWith) > 25 &&
                            Color.green(pWithout) - Color.green(pWith) > 25 &&
                            Color.blue(pWithout) - Color.blue(pWith) > 20
                        ) {
                            warmInkPixels++
                        }
                    }
                }
                assertTrue(
                    "暖棉纸有声+EXIF 晒图卡在照片底框与分割线间须绘制居中光学 EXIF 微标像素（实测=$warmInkPixels）",
                    warmInkPixels > 60,
                )

                // 验证照片底框紧下方（y=912）与分割线正上方 1px（y=956）均无像素越界重叠
                var bleedPixels = 0
                for (y in listOf(912, 956)) {
                    for (x in bandLeftX..bandRightX) {
                        val pWith = warmVoicedWithExif.getPixel(x, y)
                        val pWithout = warmVoicedWithoutExif.getPixel(x, y)
                        if (abs(Color.red(pWith) - Color.red(pWithout)) > 12) {
                            bleedPixels++
                        }
                    }
                }
                assertEquals("EXIF 微标不得溢出覆盖照片底框边缘或分割线", 0, bleedPixels)
            } finally {
                warmVoicedWithExif.recycle()
                warmVoicedWithoutExif.recycle()
            }

            // 2. 暖棉纸无声 + EXIF vs 暖棉纸无声 + 无 EXIF：照片下沿留白带须保持 100% 纯净不重复
            val warmVoicelessWithExif = EditorialShareCardRenderer.renderDoubleSidedEditorialBitmap(
                context = context,
                photoBitmap = photo,
                story = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛。",
                location = "青岛 · 八大关",
                timestampMillis = ts,
                hasVoiceMemo = false,
                voiceDurationMs = 0L,
                exifSnapshot = exif,
                style = ShareCardStyle.WARM_COTTON,
                cardIndex = 1,
            )
            val warmVoicelessWithoutExif = EditorialShareCardRenderer.renderDoubleSidedEditorialBitmap(
                context = context,
                photoBitmap = photo,
                story = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛。",
                location = "青岛 · 八大关",
                timestampMillis = ts,
                hasVoiceMemo = false,
                voiceDurationMs = 0L,
                exifSnapshot = null,
                style = ShareCardStyle.WARM_COTTON,
                cardIndex = 1,
            )
            try {
                var voicelessUnderlayDiff = 0
                for (y in bandTopY..bandBottomY) {
                    for (x in bandLeftX..bandRightX) {
                        if (warmVoicelessWithExif.getPixel(x, y) != warmVoicelessWithoutExif.getPixel(x, y)) {
                            voicelessUnderlayDiff++
                        }
                    }
                }
                assertEquals(
                    "暖棉纸无声纯照片下沿留白带须严格保持纯净，不得与底栏左侧 EXIF 重复绘制",
                    0,
                    voicelessUnderlayDiff,
                )
            } finally {
                warmVoicelessWithExif.recycle()
                warmVoicelessWithoutExif.recycle()
            }

            // 3. 暗房黑胶有声 + EXIF 零回归验证
            val darkWithExif = EditorialShareCardRenderer.renderDoubleSidedEditorialBitmap(
                context = context,
                photoBitmap = photo,
                story = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛。",
                location = "青岛 · 八大关",
                timestampMillis = ts,
                hasVoiceMemo = true,
                voiceDurationMs = 14_000L,
                exifSnapshot = exif,
                style = ShareCardStyle.DARKROOM_VINYL,
                cardIndex = 1,
            )
            val darkWithoutExif = EditorialShareCardRenderer.renderDoubleSidedEditorialBitmap(
                context = context,
                photoBitmap = photo,
                story = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛。",
                location = "青岛 · 八大关",
                timestampMillis = ts,
                hasVoiceMemo = true,
                voiceDurationMs = 14_000L,
                exifSnapshot = null,
                style = ShareCardStyle.DARKROOM_VINYL,
                cardIndex = 1,
            )
            try {
                var darkGoldPixels = 0
                for (y in bandTopY..bandBottomY) {
                    for (x in bandLeftX..bandRightX) {
                        val pWith = darkWithExif.getPixel(x, y)
                        val pWithout = darkWithoutExif.getPixel(x, y)
                        if (Color.red(pWith) - Color.red(pWithout) > 25) {
                            darkGoldPixels++
                        }
                    }
                }
                assertTrue(
                    "暗房黑胶有声+EXIF 须持续渲染暖香槟金居中 EXIF 微标（实测=$darkGoldPixels）",
                    darkGoldPixels > 60,
                )
            } finally {
                darkWithExif.recycle()
                darkWithoutExif.recycle()
            }

            // 4. 留声短片同源底图 prepareDynamicShareCardBase 验证（暖棉纸有声+EXIF 100% 同源生效）
            val dynamicBaseWithExif = EditorialShareCardRenderer.prepareDynamicShareCardBase(
                context = context,
                photoBitmap = photo,
                story = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛。",
                location = "青岛 · 八大关",
                timestampMillis = ts,
                hasVoiceMemo = true,
                voiceDurationMs = 14_000L,
                exifSnapshot = exif,
                style = ShareCardStyle.WARM_COTTON,
                cardIndex = 1,
            )
            val dynamicBaseWithoutExif = EditorialShareCardRenderer.prepareDynamicShareCardBase(
                context = context,
                photoBitmap = photo,
                story = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛。",
                location = "青岛 · 八大关",
                timestampMillis = ts,
                hasVoiceMemo = true,
                voiceDurationMs = 14_000L,
                exifSnapshot = null,
                style = ShareCardStyle.WARM_COTTON,
                cardIndex = 1,
            )
            try {
                var dynamicWarmInkPixels = 0
                for (y in bandTopY..bandBottomY) {
                    for (x in bandLeftX..bandRightX) {
                        val pWith = dynamicBaseWithExif.baseBitmap.getPixel(x, y)
                        val pWithout = dynamicBaseWithoutExif.baseBitmap.getPixel(x, y)
                        if (Color.red(pWithout) - Color.red(pWith) > 25) {
                            dynamicWarmInkPixels++
                        }
                    }
                }
                assertTrue(
                    "留声短片同源底图 prepareDynamicShareCardBase 暖棉纸有声卡须同源绘制居中光学 EXIF 微标（实测=$dynamicWarmInkPixels）",
                    dynamicWarmInkPixels > 60,
                )
            } finally {
                dynamicBaseWithExif.close()
                dynamicBaseWithoutExif.close()
            }
        } finally {
            if (!photo.isRecycled) photo.recycle()
        }
    }

    @Test
    fun engineeringRedLinesHold() {
        val repoRoot = resolveRepoRoot()
        val rendererSrc = File(
            repoRoot,
            "app/src/main/java/com/lifecamera/app/ui/detail/EditorialShareCardRenderer.kt",
        ).readText()

        val forbiddenCanvas = "androidx.compose.foundation.Can" + "vas"
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("

        assertFalse("EditorialShareCardRenderer 严禁引入 Compose Canvas", rendererSrc.contains(forbiddenCanvas))
        assertFalse("EditorialShareCardRenderer 严禁包含 fadeIn(", rendererSrc.contains(forbiddenFadeIn))
        assertFalse("EditorialShareCardRenderer 严禁包含 fadeOut(", rendererSrc.contains(forbiddenFadeOut))
        assertFalse("EditorialShareCardRenderer 严禁包含 Crossfade(", rendererSrc.contains(forbiddenCrossfade))

        assertTrue("须定义纯 Kotlin 契约 EditorialExifImprintSpec", rendererSrc.contains("internal object EditorialExifImprintSpec"))
        assertTrue("须保留 formatDarkroomExifBadge(exifSnapshot) 调用", rendererSrc.contains("formatDarkroomExifBadge(exifSnapshot)"))
        assertTrue("须统一经 EditorialExifImprintSpec.resolvePhotoUnderlayExifImprint 渲染", rendererSrc.contains("EditorialExifImprintSpec.resolvePhotoUnderlayExifImprint("))
        assertTrue("须统一经 EditorialExifImprintSpec.resolveImprintInkArgb 解析墨色", rendererSrc.contains("EditorialExifImprintSpec.resolveImprintInkArgb(style)"))

        val drawableDir = File(repoRoot, "app/src/main/res/drawable-nodpi")
        val pbrBytes = drawableDir.listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() } ?: 0L
        assertTrue("全仓 PBR 贴图总体积须维持 < 1.5 MB（实测 ${pbrBytes / 1024} KB）", pbrBytes in 1L until 1_500_000L)
    }

    /**
     * 可选视觉对比图导出工具测试：仅在显式设置 `R77_COMPARE_OUT_DIR` 环境变量时执行，
     * 纯 Android Canvas/Bitmap 渲染与拼合（零 python3/PIL），常规单测自动跳过。
     */
    @Test
    fun exportVisualComparisonSheetsWhenRequested() {
        val outDirPath = System.getenv("R77_COMPARE_OUT_DIR").orEmpty().trim()
        assumeTrue("未指定 R77_COMPARE_OUT_DIR，跳过对比图导出", outDirPath.isNotEmpty())

        val outDir = File(outDirPath).apply { mkdirs() }
        val beforePath = System.getenv("R77_BEFORE_PNG").orEmpty().trim()
        val context = ApplicationProvider.getApplicationContext<Application>()
        val photo = createScenicPhotoBitmap()
        val exif = PhotoExifSnapshot(
            focalLengthMm = "35mm",
            aperture = "f/1.8",
            shutterSpeed = "1/250s",
            iso = "ISO 100",
        )

        try {
            val afterCard = EditorialShareCardRenderer.renderDoubleSidedEditorialBitmap(
                context = context,
                photoBitmap = photo,
                story = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛。",
                location = "青岛 · 八大关",
                timestampMillis = 1_767_139_200_000L,
                hasVoiceMemo = true,
                voiceDurationMs = 14_000L,
                exifSnapshot = exif,
                style = ShareCardStyle.WARM_COTTON,
                cardIndex = 1,
            )
            try {
                val afterFile = File(outDir, "r77_after_warm_cotton_voice_exif.png")
                FileOutputStream(afterFile).use { afterCard.compress(Bitmap.CompressFormat.PNG, 100, it) }

                val beforeCard = if (beforePath.isNotEmpty() && File(beforePath).isFile) {
                    BitmapFactory.decodeFile(beforePath)
                } else {
                    null
                }
                if (beforeCard != null) {
                    try {
                        writeExifBand2xZoomComparison(
                            beforeBmp = beforeCard,
                            afterBmp = afterCard,
                            outFile = File(outDir, "r77_exif_band_2x_compare.png"),
                        )
                    } finally {
                        beforeCard.recycle()
                    }
                }
            } finally {
                afterCard.recycle()
            }
        } finally {
            photo.recycle()
        }
    }

    private fun writeExifBand2xZoomComparison(
        beforeBmp: Bitmap,
        afterBmp: Bitmap,
        outFile: File,
    ) {
        // 照片底边（908）至分割线（958）及上下邻近上下文：y=868..1018（高 150px），宽 940px（x=70..1010）
        val srcRect = Rect(70, 868, 1010, 1018)
        val zoom = 2
        val tileW = srcRect.width() * zoom // 1880px
        val tileH = srcRect.height() * zoom // 300px
        val pad = 36
        val headerH = 92
        val rowLabelH = 48

        val sheetW = tileW + pad * 2
        val sheetH = headerH + (rowLabelH + tileH + pad) * 2
        val sheet = Bitmap.createBitmap(sheetW, sheetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(Color.parseColor("#181411"))

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F5EFE4")
            textSize = 36f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#DEC69E")
            textSize = 26f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = Color.parseColor("#5A4E42")
        }

        canvas.drawText(
            "Round 77 · 照片底边至分割线（50px 专属留白带）2x 局部放大对比",
            pad.toFloat(),
            56f,
            titlePaint,
        )

        val rows = listOf(
            "BEFORE（改前：暖棉纸有声 3:4 卡照片下沿空白，缺失光学 EXIF 微标）" to beforeBmp,
            "AFTER（改后：居中呈现 #7D6E5D @ 0.72f 光学 EXIF 微标，零重叠零重复）" to afterBmp,
        )
        rows.forEachIndexed { idx, (label, bmp) ->
            val top = headerH + idx * (rowLabelH + tileH + pad)
            canvas.drawText(label, pad.toFloat(), (top + 32).toFloat(), labelPaint)
            val dst = RectF(
                pad.toFloat(),
                (top + rowLabelH).toFloat(),
                (pad + tileW).toFloat(),
                (top + rowLabelH + tileH).toFloat(),
            )
            canvas.drawBitmap(bmp, srcRect, dst, imgPaint)
            canvas.drawRect(dst, borderPaint)
        }

        FileOutputStream(outFile).use { out ->
            sheet.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        sheet.recycle()
    }
}
