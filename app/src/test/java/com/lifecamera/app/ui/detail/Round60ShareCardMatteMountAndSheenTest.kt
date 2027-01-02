package com.lifecamera.app.ui.detail

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import androidx.test.core.app.ApplicationProvider
import com.lifecamera.app.data.PhotoExifSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * Round 60 3:4 导出晒图卡「350gsm 压裱内槽微影 + 丝绒相纸光学镀膜」纯 JVM / Robolectric 单测套件：
 * 1. 验证 [EditorialPhotoMountSpec] 双皮肤色值、透明度与 2.5px 内槽宽度及 0.08f 丝绒镀膜契约；
 * 2. 验证实渲后照片内槽像素在暖棉纸、暗房黑胶、零文案徕卡画幅与留声短片动态底图上均实际呈现
 *    「顶边 + 左边压暗、底边 + 右边微亮」，且外框相纸边零溢出、丝绒镀膜轻微调制影调；
 * 3. 验证三态（暖棉纸、暗房黑胶、零文案徕卡画幅）及 `prepareDynamicShareCardBase` 全链路无异常；
 * 4. 验证工程红线（零新增 Compose `Canvas(`、零 `fadeIn`/`fadeOut`/`Crossfade`、全仓 PBR `< 1.5 MB`）。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class Round60ShareCardMatteMountAndSheenTest {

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

    private fun createMidGrayPhotoBitmap(): Bitmap {
        return Bitmap.createBitmap(480, 640, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(128, 128, 128))
        }
    }

    private fun pixelLuma(argb: Int): Float {
        return 0.299f * Color.red(argb) + 0.587f * Color.green(argb) + 0.114f * Color.blue(argb)
    }

    private fun averageLuma(bitmap: Bitmap, xStart: Int, xEnd: Int, yStart: Int, yEnd: Int): Float {
        var sum = 0.0
        var count = 0
        for (y in yStart..yEnd) {
            for (x in xStart..xEnd) {
                sum += pixelLuma(bitmap.getPixel(x, y))
                count++
            }
        }
        return if (count > 0) (sum / count).toFloat() else 0f
    }

    @Test
    fun photoMountSpecEnforcesDualSkinColorsAlphasAndMatteSheenContract() {
        assertEquals(0.08f, EditorialPhotoMountSpec.MATTE_SHEEN_ALPHA, 0.0001f)
        assertEquals((0.08f * 255f).roundToInt(), EditorialPhotoMountSpec.MATTE_SHEEN_ALPHA_BYTE)
        assertEquals(2.5f, EditorialPhotoMountSpec.BEVEL_WIDTH_PX, 0.0001f)

        // 1. 暖棉纸 / 零文案徕卡画幅规格
        val warm = EditorialPhotoMountSpec.resolveStyle(ShareCardStyle.WARM_COTTON)
        assertEquals(0.08f, warm.matteSheenAlpha, 0.0001f)
        assertEquals(20, warm.matteSheenAlphaByte)
        assertEquals(2.5f, warm.bevelWidthPx, 0.0001f)
        assertEquals("#2C1E12", warm.topLeftShadowHex)
        assertEquals(0.18f, warm.topLeftShadowAlpha, 0.0001f)
        assertEquals((0.18f * 255f).roundToInt(), (warm.topLeftShadowArgb ushr 24) and 0xFF)
        assertEquals(0x2C, Color.red(warm.topLeftShadowArgb))
        assertEquals(0x1E, Color.green(warm.topLeftShadowArgb))
        assertEquals(0x12, Color.blue(warm.topLeftShadowArgb))

        assertEquals("#FFFDF8", warm.bottomRightHighlightHex)
        assertEquals(0.42f, warm.bottomRightHighlightAlpha, 0.0001f)
        assertEquals((0.42f * 255f).roundToInt(), (warm.bottomRightHighlightArgb ushr 24) and 0xFF)
        assertEquals(0xFF, Color.red(warm.bottomRightHighlightArgb))
        assertEquals(0xFD, Color.green(warm.bottomRightHighlightArgb))
        assertEquals(0xF8, Color.blue(warm.bottomRightHighlightArgb))

        // 2. 暗房黑胶规格
        val dark = EditorialPhotoMountSpec.resolveStyle(ShareCardStyle.DARKROOM_VINYL)
        assertEquals(0.08f, dark.matteSheenAlpha, 0.0001f)
        assertEquals(20, dark.matteSheenAlphaByte)
        assertEquals(2.5f, dark.bevelWidthPx, 0.0001f)
        assertEquals("#000000", dark.topLeftShadowHex)
        assertEquals(0.45f, dark.topLeftShadowAlpha, 0.0001f)
        assertEquals((0.45f * 255f).roundToInt(), (dark.topLeftShadowArgb ushr 24) and 0xFF)
        assertEquals(0x00, Color.red(dark.topLeftShadowArgb))
        assertEquals(0x00, Color.green(dark.topLeftShadowArgb))
        assertEquals(0x00, Color.blue(dark.topLeftShadowArgb))

        assertEquals("#DEC69E", dark.bottomRightHighlightHex)
        assertEquals(0.22f, dark.bottomRightHighlightAlpha, 0.0001f)
        assertEquals((0.22f * 255f).roundToInt(), (dark.bottomRightHighlightArgb ushr 24) and 0xFF)
        assertEquals(0xDE, Color.red(dark.bottomRightHighlightArgb))
        assertEquals(0xC6, Color.green(dark.bottomRightHighlightArgb))
        assertEquals(0x9E, Color.blue(dark.bottomRightHighlightArgb))
    }

    @Test
    fun offscreenRenderAppliesInnerBevelDarkTopLeftBrightBottomRightWithoutBleed() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val midGrayPhoto = createMidGrayPhotoBitmap()
        val ts = 1_767_139_200_000L
        val exif = PhotoExifSnapshot(
            focalLengthMm = "35mm",
            aperture = "f/1.8",
            shutterSpeed = "1/250s",
            iso = "ISO 100",
        )

        // 有故事模式 photoRect 坐标：left=96, top=98, right=984, bottom=880
        val photoLeft = 96
        val photoTop = 98
        val photoRight = 984
        val photoBottom = 880

        try {
            // 1. 暖棉纸模式像素验证
            val warmCard = EditorialShareCardRenderer.renderDoubleSidedEditorialBitmap(
                context = context,
                photoBitmap = midGrayPhoto,
                story = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛。",
                location = "青岛 · 八大关",
                timestampMillis = ts,
                hasVoiceMemo = true,
                voiceDurationMs = 14_000L,
                exifSnapshot = exif,
                style = ShareCardStyle.WARM_COTTON,
                cardIndex = 1,
            )
            try {
                val warmTopEdge = averageLuma(warmCard, 480, 600, photoTop, photoTop)
                val warmTopInner = averageLuma(warmCard, 480, 600, photoTop + 12, photoTop + 14)
                val warmLeftEdge = averageLuma(warmCard, photoLeft, photoLeft, 440, 540)
                val warmLeftInner = averageLuma(warmCard, photoLeft + 12, photoLeft + 14, 440, 540)
                val warmBottomEdge = averageLuma(warmCard, 480, 600, photoBottom - 1, photoBottom - 1)
                val warmBottomInner = averageLuma(warmCard, 480, 600, photoBottom - 14, photoBottom - 12)
                val warmRightEdge = averageLuma(warmCard, photoRight - 1, photoRight - 1, 440, 540)
                val warmRightInner = averageLuma(warmCard, photoRight - 14, photoRight - 12, 440, 540)

                assertTrue(
                    "暖棉纸照片顶缘内槽须较内部压暗（edge=$warmTopEdge, inner=$warmTopInner）",
                    warmTopEdge < warmTopInner - 8f,
                )
                assertTrue(
                    "暖棉纸照片左缘内槽须较内部压暗（edge=$warmLeftEdge, inner=$warmLeftInner）",
                    warmLeftEdge < warmLeftInner - 8f,
                )
                assertTrue(
                    "暖棉纸照片底缘内槽须较内部微亮（edge=$warmBottomEdge, inner=$warmBottomInner）",
                    warmBottomEdge > warmBottomInner + 15f,
                )
                assertTrue(
                    "暖棉纸照片右缘内槽须较内部微亮（edge=$warmRightEdge, inner=$warmRightInner）",
                    warmRightEdge > warmRightInner + 15f,
                )

                // 外框相纸白边（photoRect 外侧 4px）严格保持 #FDFBF7，零向外溢出
                val warmOuterPaperTop = warmCard.getPixel(540, photoTop - 4)
                val warmOuterPaperLeft = warmCard.getPixel(photoLeft - 4, 490)
                val warmOuterPaperBottom = warmCard.getPixel(540, photoBottom + 4)
                val warmOuterPaperRight = warmCard.getPixel(photoRight + 4, 490)
                for ((label, px) in listOf(
                    "top" to warmOuterPaperTop,
                    "left" to warmOuterPaperLeft,
                    "bottom" to warmOuterPaperBottom,
                    "right" to warmOuterPaperRight,
                )) {
                    assertTrue(
                        "暖棉纸外框白边($label)不得受内槽溢出污染，实测=#${Integer.toHexString(px)}",
                        abs(Color.red(px) - 0xFD) <= 2 &&
                            abs(Color.green(px) - 0xFB) <= 2 &&
                            abs(Color.blue(px) - 0xF7) <= 2,
                    )
                }

                // 丝绒相纸光学镀膜（pbr_photo_matte_sheen @ 0.08f）在纯中灰照片内部应产生柔和斜向亮度调制而非完全平涂
                val sheenUpperLeftMid = averageLuma(warmCard, 360, 460, 220, 320)
                val sheenLowerRightMid = averageLuma(warmCard, 720, 820, 680, 780)
                assertTrue(
                    "丝绒镀膜应带来克制但可测量的斜向受光变化（upperLeft=$sheenUpperLeftMid, lowerRight=$sheenLowerRightMid）",
                    abs(sheenUpperLeftMid - sheenLowerRightMid) >= 1.5f &&
                        abs(sheenUpperLeftMid - 128f) <= 22f &&
                        abs(sheenLowerRightMid - 128f) <= 22f,
                )
            } finally {
                warmCard.recycle()
            }

            // 2. 暗房黑胶模式像素验证
            val darkCard = EditorialShareCardRenderer.renderDoubleSidedEditorialBitmap(
                context = context,
                photoBitmap = midGrayPhoto,
                story = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛。",
                location = "青岛 · 八大关",
                timestampMillis = ts,
                hasVoiceMemo = true,
                voiceDurationMs = 14_000L,
                exifSnapshot = exif,
                style = ShareCardStyle.DARKROOM_VINYL,
                cardIndex = 1,
            )
            try {
                val darkTopEdge = averageLuma(darkCard, 480, 600, photoTop, photoTop)
                val darkTopInner = averageLuma(darkCard, 480, 600, photoTop + 12, photoTop + 14)
                val darkLeftEdge = averageLuma(darkCard, photoLeft, photoLeft, 440, 540)
                val darkLeftInner = averageLuma(darkCard, photoLeft + 12, photoLeft + 14, 440, 540)
                val darkBottomEdge = averageLuma(darkCard, 480, 600, photoBottom - 1, photoBottom - 1)
                val darkBottomInner = averageLuma(darkCard, 480, 600, photoBottom - 14, photoBottom - 12)
                val darkRightEdge = averageLuma(darkCard, photoRight - 1, photoRight - 1, 440, 540)
                val darkRightInner = averageLuma(darkCard, photoRight - 14, photoRight - 12, 440, 540)

                assertTrue(
                    "暗房黑胶照片顶缘深压影须显著暗于内部（edge=$darkTopEdge, inner=$darkTopInner）",
                    darkTopEdge < darkTopInner - 28f,
                )
                assertTrue(
                    "暗房黑胶照片左缘深压影须显著暗于内部（edge=$darkLeftEdge, inner=$darkLeftInner）",
                    darkLeftEdge < darkLeftInner - 28f,
                )
                assertTrue(
                    "暗房黑胶照片底缘暖香槟金切边须亮于内部（edge=$darkBottomEdge, inner=$darkBottomInner）",
                    darkBottomEdge > darkBottomInner + 8f,
                )
                assertTrue(
                    "暗房黑胶照片右缘暖香槟金切边须亮于内部（edge=$darkRightEdge, inner=$darkRightInner）",
                    darkRightEdge > darkRightInner + 8f,
                )

                // 暗房黑胶底缘暖香槟金切边应带暖色倾向（R > B）
                val darkBottomPx = darkCard.getPixel(540, photoBottom - 1)
                assertTrue(
                    "暗房黑胶底缘切边须呈暖香槟金微暖色偏（R=${Color.red(darkBottomPx)}, B=${Color.blue(darkBottomPx)}）",
                    Color.red(darkBottomPx) > Color.blue(darkBottomPx) + 4,
                )

                // 外框暖象牙相纸边（photoRect 外侧 4px）严格保持 #F4EFE6，零向外溢出
                val darkOuterPaperTop = darkCard.getPixel(540, photoTop - 4)
                val darkOuterPaperBottom = darkCard.getPixel(540, photoBottom + 4)
                for ((label, px) in listOf("top" to darkOuterPaperTop, "bottom" to darkOuterPaperBottom)) {
                    assertTrue(
                        "暗房黑胶外框暖象牙纸边($label)不得受内槽溢出污染，实测=#${Integer.toHexString(px)}",
                        abs(Color.red(px) - 0xF4) <= 2 &&
                            abs(Color.green(px) - 0xEF) <= 2 &&
                            abs(Color.blue(px) - 0xE6) <= 2,
                    )
                }
            } finally {
                darkCard.recycle()
            }
        } finally {
            if (!midGrayPhoto.isRecycled) midGrayPhoto.recycle()
        }
    }

    @Test
    fun allThreeModesAndDynamicVideoBaseShareMatteMountAndSheenWithoutError() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val midGrayPhoto = createMidGrayPhotoBitmap()
        val ts = 1_767_139_200_000L

        try {
            // 1. 暖棉纸模式
            val warm = EditorialShareCardRenderer.renderDoubleSidedEditorialBitmap(
                context = context,
                photoBitmap = midGrayPhoto,
                story = "海风与汽笛。",
                location = "青岛",
                timestampMillis = ts,
                hasVoiceMemo = true,
                voiceDurationMs = 14_000L,
                style = ShareCardStyle.WARM_COTTON,
            )
            assertEquals(1080, warm.width)
            assertEquals(1440, warm.height)
            warm.recycle()

            // 2. 暗房黑胶模式
            val dark = EditorialShareCardRenderer.renderDoubleSidedEditorialBitmap(
                context = context,
                photoBitmap = midGrayPhoto,
                story = "海风与汽笛。",
                location = "青岛",
                timestampMillis = ts,
                hasVoiceMemo = true,
                voiceDurationMs = 14_000L,
                style = ShareCardStyle.DARKROOM_VINYL,
            )
            assertEquals(1080, dark.width)
            assertEquals(1440, dark.height)
            dark.recycle()

            // 3. 零文案徕卡画幅模式（cardBottom = 1120 -> photoBottom = 1092）
            val storyless = EditorialShareCardRenderer.renderDoubleSidedEditorialBitmap(
                context = context,
                photoBitmap = midGrayPhoto,
                story = null,
                location = "青岛",
                timestampMillis = ts,
                hasVoiceMemo = false,
                voiceDurationMs = 0L,
                style = ShareCardStyle.WARM_COTTON,
            )
            try {
                assertEquals(1080, storyless.width)
                assertEquals(1440, storyless.height)
                val storylessPhotoBottom = 1092
                val bottomEdge = averageLuma(storyless, 480, 600, storylessPhotoBottom - 1, storylessPhotoBottom - 1)
                val bottomInner = averageLuma(storyless, 480, 600, storylessPhotoBottom - 14, storylessPhotoBottom - 12)
                assertTrue(
                    "零文案徕卡画幅底缘内槽须同源呈现反光切边（edge=$bottomEdge, inner=$bottomInner）",
                    bottomEdge > bottomInner + 15f,
                )
            } finally {
                storyless.recycle()
            }

            // 4. 留声短片同源动态底图（prepareDynamicShareCardBase）
            val dynamicBase = EditorialShareCardRenderer.prepareDynamicShareCardBase(
                context = context,
                photoBitmap = midGrayPhoto,
                story = "海风与汽笛。",
                location = "青岛",
                timestampMillis = ts,
                hasVoiceMemo = true,
                voiceDurationMs = 14_000L,
                style = ShareCardStyle.DARKROOM_VINYL,
            )
            try {
                assertEquals(1080, dynamicBase.baseBitmap.width)
                assertEquals(1440, dynamicBase.baseBitmap.height)
                val baseTopEdge = averageLuma(dynamicBase.baseBitmap, 480, 600, 98, 98)
                val baseTopInner = averageLuma(dynamicBase.baseBitmap, 480, 600, 110, 112)
                assertTrue(
                    "留声短片动态底图须 100% 同源具备暗房压裱顶缘压影（edge=$baseTopEdge, inner=$baseTopInner）",
                    baseTopEdge < baseTopInner - 28f,
                )
            } finally {
                dynamicBase.close()
            }
        } finally {
            if (!midGrayPhoto.isRecycled) midGrayPhoto.recycle()
        }
    }

    @Test
    fun engineeringRedLinesAndPbrBudgetHold() {
        val repoRoot = resolveRepoRoot()
        val rendererSrc = File(
            repoRoot,
            "app/src/main/java/com/lifecamera/app/ui/detail/EditorialShareCardRenderer.kt",
        ).readText()

        assertFalse("EditorialShareCardRenderer 严禁引入 Compose Canvas", rendererSrc.contains("androidx.compose.foundation.Canvas"))
        assertFalse("EditorialShareCardRenderer 严禁包含 fadeIn(", rendererSrc.contains("fadeIn("))
        assertFalse("EditorialShareCardRenderer 严禁包含 fadeOut(", rendererSrc.contains("fadeOut("))
        assertFalse("EditorialShareCardRenderer 严禁包含 Crossfade(", rendererSrc.contains("Crossfade("))

        assertTrue("须复用既有 R.drawable.pbr_photo_matte_sheen", rendererSrc.contains("R.drawable.pbr_photo_matte_sheen"))
        assertTrue("须抽取 EditorialPhotoMountSpec 纯 Kotlin 规格契约", rendererSrc.contains("internal object EditorialPhotoMountSpec"))
        assertTrue("须包含 EditorialPhotoMountStyle 数据契约", rendererSrc.contains("internal data class EditorialPhotoMountStyle"))
        assertTrue("须包含 drawPhotoMatteSheenAndMountBevel 渲染函数", rendererSrc.contains("private fun drawPhotoMatteSheenAndMountBevel("))

        val drawableDir = File(repoRoot, "app/src/main/res/drawable-nodpi")
        val pbrBytes = drawableDir.listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() } ?: 0L
        assertTrue("全仓 PBR 贴图总体积须维持 < 1.5 MB（实测 ${pbrBytes / 1024} KB）", pbrBytes in 1L until 1_500_000L)
    }

    /**
     * 可选视觉对比图合成工具测试：仅在显式传入 `-Dr60CompareOutDir=<输出目录>` 且同时提供
     * `-Dr60BeforeDir=<Before 目录>` 与 `-Dr60AfterDir=<After 目录>` 时执行；
     * 纯 Android Canvas/Bitmap 拼合（零 python3/PIL），常规单测自动跳过。
     */
    @Test
    fun exportBeforeAfterComparisonSheetsWhenRequested() {
        val beforeDirPath = (System.getProperty("r60BeforeDir") ?: System.getenv("R60_BEFORE_DIR")).orEmpty().trim()
        val afterDirPath = (System.getProperty("r60AfterDir") ?: System.getenv("R60_AFTER_DIR")).orEmpty().trim()
        val outDirPath = (System.getProperty("r60CompareOutDir") ?: System.getenv("R60_COMPARE_OUT_DIR")).orEmpty().trim()
        assumeTrue(
            "未指定 -Dr60BeforeDir / -Dr60AfterDir / -Dr60CompareOutDir，跳过对比图拼合",
            beforeDirPath.isNotEmpty() && afterDirPath.isNotEmpty() && outDirPath.isNotEmpty(),
        )

        val outDir = File(outDirPath).apply { mkdirs() }
        val before06 = BitmapFactory.decodeFile(File(beforeDirPath, "06_share_card_preview.png").absolutePath)
        val after06 = BitmapFactory.decodeFile(File(afterDirPath, "06_share_card_preview.png").absolutePath)
        val before07 = BitmapFactory.decodeFile(File(beforeDirPath, "07_share_card_darkroom.png").absolutePath)
        val after07 = BitmapFactory.decodeFile(File(afterDirPath, "07_share_card_darkroom.png").absolutePath)

        try {
            // 1. 06 暖棉纸 Before / After 整屏对比图
            writeSideBySideSheet(
                leftBmp = before06,
                rightBmp = after06,
                title = "Round 60 · 06 暖棉纸晒图卡（350gsm 压裱内槽 + 丝绒镀膜）",
                leftLabel = "BEFORE（改前）",
                rightLabel = "AFTER（改后）",
                outFile = File(outDir, "r60_06_warm_cotton_before_after.png"),
            )

            // 2. 07 暗房黑胶 Before / After 整屏对比图
            writeSideBySideSheet(
                leftBmp = before07,
                rightBmp = after07,
                title = "Round 60 · 07 暗房黑胶晒图卡（深压影 + 暖香槟金切边 + 丝绒镀膜）",
                leftLabel = "BEFORE（改前）",
                rightLabel = "AFTER（改后）",
                outFile = File(outDir, "r60_07_darkroom_vinyl_before_after.png"),
            )

            // 3. 照片窗框左上 / 右下内槽 4x 局部放大对比图（基于 06/07 预览图实际照片窗框位置）
            writeCornerZoom4xSheet(
                before06 = before06,
                after06 = after06,
                before07 = before07,
                after07 = after07,
                outFile = File(outDir, "r60_photo_mount_bevel_4x_zoom.png"),
            )
        } finally {
            before06?.recycle()
            after06?.recycle()
            before07?.recycle()
            after07?.recycle()
        }
    }

    private fun writeSideBySideSheet(
        leftBmp: Bitmap,
        rightBmp: Bitmap,
        title: String,
        leftLabel: String,
        rightLabel: String,
        outFile: File,
    ) {
        val scale = 0.55f
        val tileW = (leftBmp.width * scale).roundToInt()
        val tileH = (leftBmp.height * scale).roundToInt()
        val pad = 32
        val headerH = 96
        val sheetW = pad * 3 + tileW * 2
        val sheetH = headerH + tileH + pad
        val sheet = Bitmap.createBitmap(sheetW, sheetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(Color.parseColor("#14110E"))

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F5EFE4")
            textSize = 30f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D8C5A8")
            textSize = 24f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        canvas.drawText(title, pad.toFloat(), 44f, titlePaint)
        canvas.drawText(leftLabel, pad.toFloat(), 82f, labelPaint)
        canvas.drawText(rightLabel, (pad * 2 + tileW).toFloat(), 82f, labelPaint)

        canvas.drawBitmap(leftBmp, null, RectF(pad.toFloat(), headerH.toFloat(), (pad + tileW).toFloat(), (headerH + tileH).toFloat()), imgPaint)
        canvas.drawBitmap(rightBmp, null, RectF((pad * 2 + tileW).toFloat(), headerH.toFloat(), (pad * 2 + tileW * 2).toFloat(), (headerH + tileH).toFloat()), imgPaint)

        FileOutputStream(outFile).use { out ->
            sheet.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        sheet.recycle()
    }

    private fun writeCornerZoom4xSheet(
        before06: Bitmap,
        after06: Bitmap,
        before07: Bitmap,
        after07: Bitmap,
        outFile: File,
    ) {
        // 在 1081×2402 预览截图中定位照片窗框左上角与右下角（经实际坐标测量：photo window 约 [207, 608]..[874, 1196]）
        val cropSize = 96
        val zoom = 4
        val tileSize = cropSize * zoom // 384px
        val tlRect = Rect(188, 590, 188 + cropSize, 590 + cropSize)
        val brRect = Rect(892 - cropSize, 1212 - cropSize, 892, 1212)

        val pad = 28
        val headerH = 88
        val rowLabelH = 44
        val sheetW = pad * 5 + tileSize * 4
        val sheetH = headerH + (rowLabelH + tileSize + pad) * 2
        val sheet = Bitmap.createBitmap(sheetW, sheetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(Color.parseColor("#14110E"))

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F5EFE4")
            textSize = 30f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#DEC69E")
            textSize = 20f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        // 使用近邻像素放大（FILTER_BITMAP_FLAG 关闭），确保 2.5px 内槽边界与零溢出清晰可见
        val nearestPaint = Paint().apply { isFilterBitmap = false }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = Color.parseColor("#5A4E42")
        }

        canvas.drawText("Round 60 · 照片窗框左上 / 右下 350gsm 压裱内槽 4x 局部放大对比", pad.toFloat(), 48f, titlePaint)

        fun drawRow(rowIndex: Int, skinPrefix: String, beforeBmp: Bitmap, afterBmp: Bitmap) {
            val rowTop = headerH + rowIndex * (rowLabelH + tileSize + pad)
            val tiles = listOf(
                Triple("$skinPrefix · 左上角 BEFORE", beforeBmp, tlRect),
                Triple("$skinPrefix · 左上角 AFTER", afterBmp, tlRect),
                Triple("$skinPrefix · 右下角 BEFORE", beforeBmp, brRect),
                Triple("$skinPrefix · 右下角 AFTER", afterBmp, brRect),
            )
            tiles.forEachIndexed { col, (label, bmp, srcRect) ->
                val x = pad + col * (tileSize + pad)
                val y = rowTop + rowLabelH
                canvas.drawText(label, x.toFloat(), (rowTop + 28).toFloat(), labelPaint)
                val dst = RectF(x.toFloat(), y.toFloat(), (x + tileSize).toFloat(), (y + tileSize).toFloat())
                canvas.drawBitmap(bmp, srcRect, dst, nearestPaint)
                canvas.drawRect(dst, borderPaint)
            }
        }

        drawRow(0, "06 暖棉纸", before06, after06)
        drawRow(1, "07 暗房黑胶", before07, after07)

        FileOutputStream(outFile).use { out ->
            sheet.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        sheet.recycle()
    }
}
