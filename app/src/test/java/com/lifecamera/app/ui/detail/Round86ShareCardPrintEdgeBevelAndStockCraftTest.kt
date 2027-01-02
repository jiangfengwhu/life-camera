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
 * Round 86（Batch 23 · 3D 工业设计与材质工艺专项）纯 Kotlin / Robolectric 单测套件：
 * 1. 全量校验 [EditorialPrintStockSpec] 双皮肤（`WARM_COTTON` / `DARKROOM_VINYL`）色值、透明度、
 *    相纸外沿 `2.0px` 微倒角、底沿 `2.5px` 实体纸芯切面厚棱、整卡外沿 `2.0px` 裁切微倒角与四边零重叠几何边界函数；
 * 2. Robolectric NATIVE GraphicsMode 端到端实渲像素断言：验证纸面微弧对角受光、`2.0px` 外沿微倒角、
 *    `2.5px` 纸芯切面厚棱与 1080×1440 整卡外沿裁切微倒角在静态晒图卡、零文案徕卡画幅与留声短片动态底图上真实生效；
 * 3. 静态源码工程红线守卫：零新增 Compose `Canvas(`、零 `fadeIn`/`fadeOut`/`Crossfade`、0 KB 新增 PBR；
 * 4. 可选纯 Android `Canvas`/`Bitmap`（零 `python3`/`PIL`）Before/After 对比图导出工具（默认跳过）。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class Round86ShareCardPrintEdgeBevelAndStockCraftTest {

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

    private fun createScenicPhotoBitmap(): Bitmap {
        val w = 960
        val h = 760
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val skyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, h * 0.62f,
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
                w * 0.66f, h * 0.48f, w * 0.24f,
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
                0f, h * 0.60f, 0f, h.toFloat(),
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
    fun printStockSpecLocksDualSkinColorsAlphasBevelWidthsAndStockEdgeThickness() {
        assertEquals(2.0f, EditorialPrintStockSpec.PRINT_CARD_BEVEL_WIDTH_PX, 0.0001f)
        assertEquals(2.5f, EditorialPrintStockSpec.PAPER_STOCK_EDGE_HEIGHT_PX, 0.0001f)
        assertEquals(2.0f, EditorialPrintStockSpec.CARD_OUTER_BEVEL_WIDTH_PX, 0.0001f)

        // 1. 暖棉纸（WARM_COTTON）
        val warm = EditorialPrintStockSpec.resolveStyle(ShareCardStyle.WARM_COTTON)
        assertEquals("#FFFDF9", warm.paperGradientStartHex)
        assertEquals(0xFFFFFDF9.toInt(), warm.paperGradientStartArgb)
        assertEquals("#F7F2E8", warm.paperGradientEndHex)
        assertEquals(0xFFF7F2E8.toInt(), warm.paperGradientEndArgb)

        assertEquals(2.0f, warm.printCardBevelWidthPx, 0.0001f)
        assertEquals("#FFFFFF", warm.printCardTopLeftBevelHex)
        assertEquals(0.72f, warm.printCardTopLeftBevelAlpha, 0.0001f)
        assertEquals((0.72f * 255f).roundToInt(), (warm.printCardTopLeftBevelArgb ushr 24) and 0xFF)
        assertEquals(0xFF, (warm.printCardTopLeftBevelArgb ushr 16) and 0xFF)
        assertEquals(0xFF, (warm.printCardTopLeftBevelArgb ushr 8) and 0xFF)
        assertEquals(0xFF, warm.printCardTopLeftBevelArgb and 0xFF)

        assertEquals("#8C745A", warm.printCardBottomRightBevelHex)
        assertEquals(0.24f, warm.printCardBottomRightBevelAlpha, 0.0001f)
        assertEquals((0.24f * 255f).roundToInt(), (warm.printCardBottomRightBevelArgb ushr 24) and 0xFF)
        assertEquals(0x8C, (warm.printCardBottomRightBevelArgb ushr 16) and 0xFF)
        assertEquals(0x74, (warm.printCardBottomRightBevelArgb ushr 8) and 0xFF)
        assertEquals(0x5A, warm.printCardBottomRightBevelArgb and 0xFF)

        assertEquals(2.5f, warm.paperStockEdgeHeightPx, 0.0001f)
        assertEquals("#DFD3C1", warm.paperStockEdgeHex)
        assertEquals(0xFFDFD3C1.toInt(), warm.paperStockEdgeArgb)

        assertEquals(2.0f, warm.cardOuterBevelWidthPx, 0.0001f)
        assertEquals("#FFFFFF", warm.cardOuterTopLeftBevelHex)
        assertEquals(0.42f, warm.cardOuterTopLeftBevelAlpha, 0.0001f)
        assertEquals((0.42f * 255f).roundToInt(), (warm.cardOuterTopLeftBevelArgb ushr 24) and 0xFF)
        assertEquals("#5C4834", warm.cardOuterBottomRightBevelHex)
        assertEquals(0.14f, warm.cardOuterBottomRightBevelAlpha, 0.0001f)
        assertEquals((0.14f * 255f).roundToInt(), (warm.cardOuterBottomRightBevelArgb ushr 24) and 0xFF)
        assertEquals(0x5C, (warm.cardOuterBottomRightBevelArgb ushr 16) and 0xFF)
        assertEquals(0x48, (warm.cardOuterBottomRightBevelArgb ushr 8) and 0xFF)
        assertEquals(0x34, warm.cardOuterBottomRightBevelArgb and 0xFF)

        // 2. 暗房黑胶（DARKROOM_VINYL）
        val dark = EditorialPrintStockSpec.resolveStyle(ShareCardStyle.DARKROOM_VINYL)
        assertEquals("#F7F3EB", dark.paperGradientStartHex)
        assertEquals(0xFFF7F3EB.toInt(), dark.paperGradientStartArgb)
        assertEquals("#EBE4D7", dark.paperGradientEndHex)
        assertEquals(0xFFEBE4D7.toInt(), dark.paperGradientEndArgb)

        assertEquals(2.0f, dark.printCardBevelWidthPx, 0.0001f)
        assertEquals("#FFFDF8", dark.printCardTopLeftBevelHex)
        assertEquals(0.55f, dark.printCardTopLeftBevelAlpha, 0.0001f)
        assertEquals((0.55f * 255f).roundToInt(), (dark.printCardTopLeftBevelArgb ushr 24) and 0xFF)
        assertEquals(0xFF, (dark.printCardTopLeftBevelArgb ushr 16) and 0xFF)
        assertEquals(0xFD, (dark.printCardTopLeftBevelArgb ushr 8) and 0xFF)
        assertEquals(0xF8, dark.printCardTopLeftBevelArgb and 0xFF)

        assertEquals("#2C221A", dark.printCardBottomRightBevelHex)
        assertEquals(0.36f, dark.printCardBottomRightBevelAlpha, 0.0001f)
        assertEquals((0.36f * 255f).roundToInt(), (dark.printCardBottomRightBevelArgb ushr 24) and 0xFF)
        assertEquals(0x2C, (dark.printCardBottomRightBevelArgb ushr 16) and 0xFF)
        assertEquals(0x22, (dark.printCardBottomRightBevelArgb ushr 8) and 0xFF)
        assertEquals(0x1A, dark.printCardBottomRightBevelArgb and 0xFF)

        assertEquals(2.5f, dark.paperStockEdgeHeightPx, 0.0001f)
        assertEquals("#C9BFA9", dark.paperStockEdgeHex)
        assertEquals(0xFFC9BFA9.toInt(), dark.paperStockEdgeArgb)

        assertEquals(2.0f, dark.cardOuterBevelWidthPx, 0.0001f)
        assertEquals("#E8D4B0", dark.cardOuterTopLeftBevelHex)
        assertEquals(0.16f, dark.cardOuterTopLeftBevelAlpha, 0.0001f)
        assertEquals((0.16f * 255f).roundToInt(), (dark.cardOuterTopLeftBevelArgb ushr 24) and 0xFF)
        assertEquals(0xE8, (dark.cardOuterTopLeftBevelArgb ushr 16) and 0xFF)
        assertEquals(0xD4, (dark.cardOuterTopLeftBevelArgb ushr 8) and 0xFF)
        assertEquals(0xB0, dark.cardOuterTopLeftBevelArgb and 0xFF)

        assertEquals("#000000", dark.cardOuterBottomRightBevelHex)
        assertEquals(0.38f, dark.cardOuterBottomRightBevelAlpha, 0.0001f)
        assertEquals((0.38f * 255f).roundToInt(), (dark.cardOuterBottomRightBevelArgb ushr 24) and 0xFF)
        assertEquals(0x00, (dark.cardOuterBottomRightBevelArgb ushr 16) and 0xFF)
        assertEquals(0x00, (dark.cardOuterBottomRightBevelArgb ushr 8) and 0xFF)
        assertEquals(0x00, dark.cardOuterBottomRightBevelArgb and 0xFF)
    }

    @Test
    fun zeroOverlapBevelAndStockEdgeGeometryEnforceStrictNonOverlapAndBounds() {
        // 1. 相纸底板 printCardRect (72, 74, 1008, 908) 2.0px 四边零重叠微倒角
        val printEdges = EditorialPrintStockSpec.computeZeroOverlapBevelEdges(
            left = 72f,
            top = 74f,
            right = 1008f,
            bottom = 908f,
            bevelWidthPx = EditorialPrintStockSpec.PRINT_CARD_BEVEL_WIDTH_PX,
        )
        assertEquals(2.0f, printEdges.effectiveBevelWidthPx, 0.0001f)
        assertEquals(EditorialRectBounds(72f, 74f, 1008f, 76f), printEdges.topEdge)
        assertEquals(EditorialRectBounds(72f, 906f, 1008f, 908f), printEdges.bottomEdge)
        assertEquals(EditorialRectBounds(72f, 76f, 74f, 906f), printEdges.leftEdge)
        assertEquals(EditorialRectBounds(1006f, 76f, 1008f, 906f), printEdges.rightEdge)

        val allPrintEdges = listOf(printEdges.topEdge, printEdges.leftEdge, printEdges.bottomEdge, printEdges.rightEdge)
        for (i in allPrintEdges.indices) {
            for (j in i + 1 until allPrintEdges.size) {
                assertFalse("四边微倒角任意两边严禁面积重叠（$i vs $j）", allPrintEdges[i].overlaps(allPrintEdges[j]))
            }
        }
        val expectedRingArea = (936f * 834f) - (932f * 830f)
        val actualSumArea = allPrintEdges.sumOf { (it.width * it.height).toDouble() }.toFloat()
        assertEquals("四边微倒角面积之和须精确等于整圈外环面积（零重叠且零缺口）", expectedRingArea, actualSumArea, 0.01f)

        // 2. 1080×1440 整卡最外沿 2.0px 四边零重叠裁切微倒角
        val cardEdges = EditorialPrintStockSpec.computeZeroOverlapBevelEdges(
            left = 0f,
            top = 0f,
            right = 1080f,
            bottom = 1440f,
            bevelWidthPx = EditorialPrintStockSpec.CARD_OUTER_BEVEL_WIDTH_PX,
        )
        assertEquals(EditorialRectBounds(0f, 0f, 1080f, 2f), cardEdges.topEdge)
        assertEquals(EditorialRectBounds(0f, 1438f, 1080f, 1440f), cardEdges.bottomEdge)
        assertEquals(EditorialRectBounds(0f, 2f, 2f, 1438f), cardEdges.leftEdge)
        assertEquals(EditorialRectBounds(1078f, 2f, 1080f, 1438f), cardEdges.rightEdge)

        // 3. 2.5px 实体纸芯切面厚棱几何边界（跨接 cardBottom 内外衔接处）
        val stockEdge = EditorialPrintStockSpec.computePaperStockEdgeBounds(
            cardLeft = 72f,
            cardRight = 1008f,
            cardBottom = 908f,
        )
        assertEquals(2.5f, stockEdge.height, 0.0001f)
        assertEquals(73.5f, stockEdge.left, 0.0001f)
        assertEquals(1006.5f, stockEdge.right, 0.0001f)
        assertEquals(907.5f, stockEdge.top, 0.0001f)
        assertEquals(910.0f, stockEdge.bottom, 0.0001f)
        assertTrue("纸芯切面厚棱须紧贴跨接 printCardRect.bottom", stockEdge.top < 908f && stockEdge.bottom > 908f)

        // 4. 退化与非法输入防崩溃守卫
        val nanEdges = EditorialPrintStockSpec.computeZeroOverlapBevelEdges(Float.NaN, 0f, 100f, 100f, 2f)
        assertEquals(0f, nanEdges.effectiveBevelWidthPx, 0.0001f)
        assertFalse(nanEdges.topEdge.hasPositiveArea())

        val zeroEdges = EditorialPrintStockSpec.computeZeroOverlapBevelEdges(0f, 0f, 100f, 100f, 0f)
        assertEquals(0f, zeroEdges.effectiveBevelWidthPx, 0.0001f)

        val nanStock = EditorialPrintStockSpec.computePaperStockEdgeBounds(0f, Float.POSITIVE_INFINITY, 908f)
        assertFalse(nanStock.hasPositiveArea())
    }

    @Test
    fun offscreenRenderAppliesPaperArcLightingBevelsStockEdgeAndOuterTrimOnBothSkins() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val photo = createScenicPhotoBitmap()
        val ts = 1_767_139_200_000L
        val exif = PhotoExifSnapshot(
            focalLengthMm = "35mm",
            aperture = "f/1.8",
            shutterSpeed = "1/250s",
            iso = "ISO 100",
        )

        try {
            // --- 1. 暖棉纸（WARM_COTTON）实渲像素断言 ---
            val warmCard = EditorialShareCardRenderer.renderDoubleSidedEditorialBitmap(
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
            try {
                // 纸面微弧对角受光：左上角纸边亮于右下角纸边
                val warmPaperTopLeft = averageLuma(warmCard, 78, 86, 80, 88)
                val warmPaperBottomRight = averageLuma(warmCard, 994, 1002, 892, 900)
                assertTrue(
                    "暖棉纸相纸底板左上角须较右下角受光更亮（tl=$warmPaperTopLeft, br=$warmPaperBottomRight）",
                    warmPaperTopLeft > warmPaperBottomRight + 4f,
                )

                // 相纸卡外沿 2.0px 微倒角：顶/左受光提亮，右沿压暗
                val warmPrintTopBevel = averageLuma(warmCard, 480, 600, 74, 75)
                val warmPrintTopInner = averageLuma(warmCard, 480, 600, 82, 84)
                val warmPrintRightBevel = averageLuma(warmCard, 1006, 1007, 440, 540)
                val warmPrintRightInner = averageLuma(warmCard, 996, 998, 440, 540)
                assertTrue(
                    "暖棉纸相纸顶沿 2.0px 微倒角须较内侧受光微亮（bevel=$warmPrintTopBevel, inner=$warmPrintTopInner）",
                    warmPrintTopBevel > warmPrintTopInner + 0.5f,
                )
                assertTrue(
                    "暖棉纸相纸右沿 2.0px 微倒角须较内侧压暗（bevel=$warmPrintRightBevel, inner=$warmPrintRightInner）",
                    warmPrintRightBevel < warmPrintRightInner - 12f,
                )

                // 相纸底沿 2.5px 实体纸芯切面厚棱（#DFD3C1）落于 y = 908..909
                val warmStockPx = warmCard.getPixel(540, 908)
                assertTrue(
                    "暖棉纸 2.5px 纸芯切面厚棱须匹配 #DFD3C1，实测=#${Integer.toHexString(warmStockPx)}",
                    abs(Color.red(warmStockPx) - 0xDF) <= 4 &&
                        abs(Color.green(warmStockPx) - 0xD3) <= 4 &&
                        abs(Color.blue(warmStockPx) - 0xC1) <= 4,
                )

                // 3:4 整卡外沿 2.0px 精印裁切微倒角：顶/左提亮、底/右压暗
                val warmOuterTop = averageLuma(warmCard, 480, 600, 0, 1)
                val warmOuterTopInner = averageLuma(warmCard, 480, 600, 10, 12)
                val warmOuterBottom = averageLuma(warmCard, 480, 600, 1438, 1439)
                val warmOuterBottomInner = averageLuma(warmCard, 480, 600, 1428, 1430)
                assertTrue(
                    "暖棉纸整卡顶沿 2.0px 裁切微倒角须亮于内侧（edge=$warmOuterTop, inner=$warmOuterTopInner）",
                    warmOuterTop > warmOuterTopInner + 2.5f,
                )
                assertTrue(
                    "暖棉纸整卡底沿 2.0px 裁切微倒角须暗于内侧（edge=$warmOuterBottom, inner=$warmOuterBottomInner）",
                    warmOuterBottom < warmOuterBottomInner - 10f,
                )
            } finally {
                warmCard.recycle()
            }

            // --- 2. 暗房黑胶（DARKROOM_VINYL）实渲像素断言 ---
            val darkCard = EditorialShareCardRenderer.renderDoubleSidedEditorialBitmap(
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
            try {
                // 纸面微弧对角受光：左上角暖象牙纸边亮于右下角
                val darkPaperTopLeft = averageLuma(darkCard, 78, 86, 80, 88)
                val darkPaperBottomRight = averageLuma(darkCard, 994, 1002, 892, 900)
                assertTrue(
                    "暗房黑胶相纸底板左上角须较右下角受光更亮（tl=$darkPaperTopLeft, br=$darkPaperBottomRight）",
                    darkPaperTopLeft > darkPaperBottomRight + 5f,
                )

                // 相纸卡外沿 2.0px 微倒角：顶沿受光、右沿压暗
                val darkPrintTopBevel = averageLuma(darkCard, 480, 600, 74, 75)
                val darkPrintTopInner = averageLuma(darkCard, 480, 600, 82, 84)
                val darkPrintRightBevel = averageLuma(darkCard, 1006, 1007, 440, 540)
                val darkPrintRightInner = averageLuma(darkCard, 996, 998, 440, 540)
                assertTrue(
                    "暗房黑胶相纸顶沿 2.0px 微倒角须较内侧受光提亮（bevel=$darkPrintTopBevel, inner=$darkPrintTopInner）",
                    darkPrintTopBevel > darkPrintTopInner + 2f,
                )
                assertTrue(
                    "暗房黑胶相纸右沿 2.0px 微倒角须较内侧明显压暗（bevel=$darkPrintRightBevel, inner=$darkPrintRightInner）",
                    darkPrintRightBevel < darkPrintRightInner - 45f,
                )

                // 相纸底沿 2.5px 实体纸芯切面厚棱（#C9BFA9）落于 y = 908..909，显著亮于下方接触影
                val darkStockPx = darkCard.getPixel(540, 908)
                assertTrue(
                    "暗房黑胶 2.5px 纸芯切面厚棱须匹配 #C9BFA9，实测=#${Integer.toHexString(darkStockPx)}",
                    abs(Color.red(darkStockPx) - 0xC9) <= 4 &&
                        abs(Color.green(darkStockPx) - 0xBF) <= 4 &&
                        abs(Color.blue(darkStockPx) - 0xA9) <= 4,
                )
                val darkContactShadowLuma = averageLuma(darkCard, 480, 600, 912, 914)
                assertTrue(
                    "暗房黑胶 2.5px 纸芯切面厚棱须显著亮于下方深色接触影",
                    pixelLuma(darkStockPx) > darkContactShadowLuma + 140f,
                )

                // 3:4 整卡外沿 2.0px 精印裁切微倒角：顶/左香槟金提亮、底/右深压暗
                val darkOuterTop = averageLuma(darkCard, 480, 600, 0, 1)
                val darkOuterTopInner = averageLuma(darkCard, 480, 600, 10, 12)
                val darkOuterBottom = averageLuma(darkCard, 480, 600, 1438, 1439)
                val darkOuterBottomInner = averageLuma(darkCard, 480, 600, 1428, 1430)
                assertTrue(
                    "暗房黑胶整卡顶沿 2.0px 裁切微倒角须亮于内侧（edge=$darkOuterTop, inner=$darkOuterTopInner）",
                    darkOuterTop > darkOuterTopInner + 15f,
                )
                assertTrue(
                    "暗房黑胶整卡底沿 2.0px 裁切微倒角须暗于内侧（edge=$darkOuterBottom, inner=$darkOuterBottomInner）",
                    darkOuterBottom < darkOuterBottomInner - 4f,
                )
            } finally {
                darkCard.recycle()
            }

            // --- 3. 留声短片同源动态底图（prepareDynamicShareCardBase）与零文案徕卡画幅同源继承 ---
            val videoBase = EditorialShareCardRenderer.prepareDynamicShareCardBase(
                context = context,
                photoBitmap = photo,
                story = "傍晚的海风吹过防波堤。",
                location = "青岛",
                timestampMillis = ts,
                hasVoiceMemo = true,
                voiceDurationMs = 14_000L,
                exifSnapshot = exif,
                style = ShareCardStyle.DARKROOM_VINYL,
            )
            try {
                val baseStockPx = videoBase.baseBitmap.getPixel(540, 908)
                assertTrue(
                    "留声短片动态底图须 100% 同源具备 2.5px 纸芯切面厚棱 #C9BFA9，实测=#${Integer.toHexString(baseStockPx)}",
                    abs(Color.red(baseStockPx) - 0xC9) <= 4 &&
                        abs(Color.green(baseStockPx) - 0xBF) <= 4 &&
                        abs(Color.blue(baseStockPx) - 0xA9) <= 4,
                )
                val baseOuterTop = averageLuma(videoBase.baseBitmap, 480, 600, 0, 1)
                val baseOuterTopInner = averageLuma(videoBase.baseBitmap, 480, 600, 10, 12)
                assertTrue(
                    "留声短片动态底图须 100% 同源继承整卡顶沿 2.0px 裁切微倒角",
                    baseOuterTop > baseOuterTopInner + 15f,
                )
            } finally {
                videoBase.close()
            }

            val storylessCard = EditorialShareCardRenderer.renderDoubleSidedEditorialBitmap(
                context = context,
                photoBitmap = photo,
                story = null,
                location = "青岛",
                timestampMillis = ts,
                hasVoiceMemo = false,
                voiceDurationMs = 0L,
                exifSnapshot = exif,
                style = ShareCardStyle.WARM_COTTON,
            )
            try {
                // 零文案徕卡画幅 cardBottom = 1120 -> 纸芯切面厚棱位于 y = 1120..1121
                val storylessStockPx = storylessCard.getPixel(540, 1120)
                assertTrue(
                    "零文案徕卡画幅须同源渲染 2.5px 暖棉纸芯切面厚棱 #DFD3C1，实测=#${Integer.toHexString(storylessStockPx)}",
                    abs(Color.red(storylessStockPx) - 0xDF) <= 4 &&
                        abs(Color.green(storylessStockPx) - 0xD3) <= 4 &&
                        abs(Color.blue(storylessStockPx) - 0xC1) <= 4,
                )
            } finally {
                storylessCard.recycle()
            }
        } finally {
            if (!photo.isRecycled) photo.recycle()
        }
    }

    @Test
    fun engineeringRedLinesHoldWithZeroComposeCanvasAndZeroForbiddenTransitions() {
        val repoRoot = resolveRepoRoot()
        val rendererSrc = File(
            repoRoot,
            "app/src/main/java/com/lifecamera/app/ui/detail/EditorialShareCardRenderer.kt",
        ).readText()

        assertFalse("EditorialShareCardRenderer 严禁引入 Compose Canvas", rendererSrc.contains("androidx.compose.foundation.Canvas"))
        assertFalse("EditorialShareCardRenderer 严禁出现 Compose Canvas(", rendererSrc.contains("Canvas(") && rendererSrc.contains("import androidx.compose"))
        assertFalse("EditorialShareCardRenderer 严禁包含 fadeIn(", rendererSrc.contains("fadeIn("))
        assertFalse("EditorialShareCardRenderer 严禁包含 fadeOut(", rendererSrc.contains("fadeOut("))
        assertFalse("EditorialShareCardRenderer 严禁包含 Crossfade(", rendererSrc.contains("Crossfade("))

        assertTrue("须定义纯 Kotlin 契约 EditorialPrintStockSpec", rendererSrc.contains("internal object EditorialPrintStockSpec"))
        assertTrue("须定义纯 Kotlin 样式快照 EditorialPrintStockStyle", rendererSrc.contains("internal data class EditorialPrintStockStyle"))
        assertTrue("须定义零重叠微倒角绘制函数 drawZeroOverlapBevel", rendererSrc.contains("private fun drawZeroOverlapBevel("))

        val drawableDir = File(repoRoot, "app/src/main/res/drawable-nodpi")
        val pbrBytes = drawableDir.listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() } ?: 0L
        assertTrue("全仓 PBR 贴图总体积须维持 < 1.5 MB（0 KB 新增 PBR，实测 ${pbrBytes / 1024} KB）", pbrBytes in 1L until 1_500_000L)
    }

    /**
     * 可选视觉对比图合成工具（纯 Android Canvas/Bitmap，严禁 python3/PIL）：
     * 仅在显式传入 `-Dr86BeforeDir=<Before 目录>` 与 `-Dr86CompareOutDir=<输出目录>` 时执行，常规单测自动跳过。
     */
    @Test
    fun exportBeforeAfterComparisonSheetsWhenRequested() {
        val beforeDirPath = (System.getProperty("r86BeforeDir") ?: System.getenv("R86_BEFORE_DIR")).orEmpty().trim()
        val outDirPath = (System.getProperty("r86CompareOutDir") ?: System.getenv("R86_COMPARE_OUT_DIR")).orEmpty().trim()
        assumeTrue(
            "未指定 -Dr86BeforeDir 与 -Dr86CompareOutDir，跳过对比图导出",
            beforeDirPath.isNotEmpty() && outDirPath.isNotEmpty(),
        )

        val beforeWarmFile = File(beforeDirPath, "before_warm_cotton.png")
        val beforeDarkFile = File(beforeDirPath, "before_darkroom_vinyl.png")
        assertTrue("Before 暖棉纸 PNG 不存在：${beforeWarmFile.absolutePath}", beforeWarmFile.isFile)
        assertTrue("Before 暗房黑胶 PNG 不存在：${beforeDarkFile.absolutePath}", beforeDarkFile.isFile)

        val outDir = File(outDirPath).apply { mkdirs() }
        val context = ApplicationProvider.getApplicationContext<Application>()
        val photo = createScenicPhotoBitmap()
        val ts = 1_767_139_200_000L
        val exif = PhotoExifSnapshot(
            focalLengthMm = "35mm",
            aperture = "f/1.8",
            shutterSpeed = "1/250s",
            iso = "ISO 100",
        )

        val beforeWarm = BitmapFactory.decodeFile(beforeWarmFile.absolutePath)
        val beforeDark = BitmapFactory.decodeFile(beforeDarkFile.absolutePath)
        val afterWarm = EditorialShareCardRenderer.renderDoubleSidedEditorialBitmap(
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
        val afterDark = EditorialShareCardRenderer.renderDoubleSidedEditorialBitmap(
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

        try {
            writeDualSkinFullCardSheet(
                beforeWarm = beforeWarm,
                afterWarm = afterWarm,
                beforeDark = beforeDark,
                afterDark = afterDark,
                outFile = File(outDir, "r86_share_card_dual_skin_before_after.png"),
            )
            writePrintEdgeAndBevel3xCloseupSheet(
                beforeWarm = beforeWarm,
                afterWarm = afterWarm,
                beforeDark = beforeDark,
                afterDark = afterDark,
                outFile = File(outDir, "r86_print_stock_edge_and_bevel_3x_closeup.png"),
            )
        } finally {
            photo.recycle()
            beforeWarm?.recycle()
            beforeDark?.recycle()
            afterWarm.recycle()
            afterDark.recycle()
        }
    }

    private fun writeDualSkinFullCardSheet(
        beforeWarm: Bitmap,
        afterWarm: Bitmap,
        beforeDark: Bitmap,
        afterDark: Bitmap,
        outFile: File,
    ) {
        val cardW = 540
        val cardH = 720
        val pad = 32
        val headerH = 92
        val labelH = 38
        val sheetW = pad * 5 + cardW * 4
        val sheetH = headerH + labelH + cardH + pad
        val sheet = Bitmap.createBitmap(sheetW, sheetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(Color.parseColor("#12100E"))

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F5EFE4")
            textSize = 32f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#B6A692")
            textSize = 20f
            typeface = Typeface.MONOSPACE
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#DEC69E")
            textSize = 22f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
            color = Color.parseColor("#3E352C")
        }

        canvas.drawText("Round 86 · 3:4 Share Card Dual-Skin Before / After (350gsm Paper Stock Edge + Micro-Bevel)", pad.toFloat(), 44f, titlePaint)
        canvas.drawText("1080x1440 Offscreen Canvas | 0 KB New PBR | Warm Cotton & Darkroom Vinyl", pad.toFloat(), 74f, subtitlePaint)

        val panels = listOf(
            "WARM COTTON · BEFORE" to beforeWarm,
            "WARM COTTON · AFTER" to afterWarm,
            "DARKROOM VINYL · BEFORE" to beforeDark,
            "DARKROOM VINYL · AFTER" to afterDark,
        )
        panels.forEachIndexed { idx, (label, bmp) ->
            val x = pad + idx * (cardW + pad)
            val y = headerH + labelH
            canvas.drawText(label, x.toFloat(), (headerH + 26).toFloat(), labelPaint)
            val dst = RectF(x.toFloat(), y.toFloat(), (x + cardW).toFloat(), (y + cardH).toFloat())
            canvas.drawBitmap(bmp, null, dst, imgPaint)
            canvas.drawRect(dst, framePaint)
        }

        FileOutputStream(outFile).use { out ->
            sheet.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        sheet.recycle()
    }

    private fun writePrintEdgeAndBevel3xCloseupSheet(
        beforeWarm: Bitmap,
        afterWarm: Bitmap,
        beforeDark: Bitmap,
        afterDark: Bitmap,
        outFile: File,
    ) {
        // 3x 近邻放大微距特写：
        // 区域 1：printCardRect 底右角（x=888..1024, y=836..940 -> 136x104 -> 3x = 408x312），清晰展示 2.5px 纸芯切面厚棱 + 2.0px 外沿微倒角
        // 区域 2：3:4 整卡左上外沿角（x=0..136, y=0..104 -> 3x = 408x312），清晰展示整卡 2.0px 精印裁切受光微倒角 + 相纸左上角受光微倒角
        val cropW = 136
        val cropH = 104
        val zoom = 3
        val tileW = cropW * zoom // 408
        val tileH = cropH * zoom // 312

        val stockEdgeRect = Rect(888, 836, 888 + cropW, 836 + cropH)
        val outerTrimRect = Rect(0, 0, cropW, cropH)

        val pad = 28
        val headerH = 92
        val rowLabelH = 42
        val sheetW = pad * 5 + tileW * 4
        val sheetH = headerH + (rowLabelH + tileH + pad) * 2
        val sheet = Bitmap.createBitmap(sheetW, sheetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(Color.parseColor("#12100E"))

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F5EFE4")
            textSize = 30f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#B6A692")
            textSize = 19f
            typeface = Typeface.MONOSPACE
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#DEC69E")
            textSize = 18f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        // 关闭 FILTER_BITMAP_FLAG 以近邻 3x 像素精确呈现 2.0px 微倒角与 2.5px 纸芯厚棱
        val nearestPaint = Paint().apply { isFilterBitmap = false }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = Color.parseColor("#5A4E42")
        }

        canvas.drawText("Round 86 · 3x Macro Closeup: 2.5px Paper Stock Edge + 2.0px Print Bevel + 2.0px Outer Trim", pad.toFloat(), 44f, titlePaint)
        canvas.drawText("Left 2 cols: printCardRect bottom-right (stock edge + bevel) | Right 2 cols: 1080x1440 outer top-left trim bevel", pad.toFloat(), 74f, subtitlePaint)

        fun drawRow(rowIdx: Int, skinTag: String, beforeBmp: Bitmap, afterBmp: Bitmap) {
            val rowTop = headerH + rowIdx * (rowLabelH + tileH + pad)
            val tiles = listOf(
                Triple("$skinTag · STOCK EDGE BEFORE", beforeBmp, stockEdgeRect),
                Triple("$skinTag · STOCK EDGE AFTER", afterBmp, stockEdgeRect),
                Triple("$skinTag · OUTER TRIM BEFORE", beforeBmp, outerTrimRect),
                Triple("$skinTag · OUTER TRIM AFTER", afterBmp, outerTrimRect),
            )
            tiles.forEachIndexed { col, (label, bmp, srcRect) ->
                val x = pad + col * (tileW + pad)
                val y = rowTop + rowLabelH
                canvas.drawText(label, x.toFloat(), (rowTop + 28).toFloat(), labelPaint)
                val dst = RectF(x.toFloat(), y.toFloat(), (x + tileW).toFloat(), (y + tileH).toFloat())
                canvas.drawBitmap(bmp, srcRect, dst, nearestPaint)
                canvas.drawRect(dst, borderPaint)
            }
        }

        drawRow(0, "WARM COTTON", beforeWarm, afterWarm)
        drawRow(1, "DARKROOM VINYL", beforeDark, afterDark)

        FileOutputStream(outFile).use { out ->
            sheet.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        sheet.recycle()
    }
}
