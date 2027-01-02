package com.lifecamera.app.ui.detail

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Round 51 3:4 晒图卡「微缩复古波浪邮戳」单测套件：
 * 1. 验证 [EditorialPostmarkSpec.formatPostmarkYearMonth] 年月格式化与缺失/异常时间戳安全兜底；
 * 2. 验证双皮肤（暖棉纸 `#3C3026` / 暗房黑胶 `#DFD0BC`）油墨色板、克制透明度区间（`0.16f..0.20f`）及 `-8°` 倾角契约；
 * 3. 验证有故事/无故事双版式下邮戳安全锚点与 `NO.01` 编号、日期/地点眉标、分割线、手写故事、底栏磁带条及落款严格零重叠；
 * 4. 验证离屏 `Bitmap` 实渲在暖棉纸、暗房黑胶及留声短片复用底图上均在邮戳区域真实绘出非空墨迹像素且不碰撞主体内容；
 * 5. 验证工程红线（零 Compose `Canvas(`、零 `fadeIn`/`fadeOut`/`Crossfade`、PBR 资产 `< 1.5 MB`）。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class Round51ShareCardMiniPostmarkTest {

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

    private fun createSamplePhotoBitmap(): Bitmap {
        return Bitmap.createBitmap(480, 640, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(186, 152, 118))
        }
    }

    @Test
    fun formatPostmarkYearMonthFormatsValidTimestampsAndFallbacksSafelyOnInvalidInputs() {
        val utc = TimeZone.getTimeZone("UTC")
        val jan2027 = Calendar.getInstance(utc, Locale.US).apply {
            set(2027, Calendar.JANUARY, 2, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val dec2026 = Calendar.getInstance(utc, Locale.US).apply {
            set(2026, Calendar.DECEMBER, 31, 23, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        assertEquals("2027.01", EditorialPostmarkSpec.formatPostmarkYearMonth(jan2027, utc))
        assertEquals("2026.12", EditorialPostmarkSpec.formatPostmarkYearMonth(dec2026, utc))

        // 边界与缺失时间戳保护：严禁崩溃，统一返回优雅兜底
        assertEquals(
            EditorialPostmarkSpec.FALLBACK_YEAR_MONTH,
            EditorialPostmarkSpec.formatPostmarkYearMonth(0L, utc),
        )
        assertEquals(
            EditorialPostmarkSpec.FALLBACK_YEAR_MONTH,
            EditorialPostmarkSpec.formatPostmarkYearMonth(-1_000L, utc),
        )
        assertEquals(
            EditorialPostmarkSpec.FALLBACK_YEAR_MONTH,
            EditorialPostmarkSpec.formatPostmarkYearMonth(Long.MIN_VALUE, utc),
        )
        assertEquals(
            EditorialPostmarkSpec.FALLBACK_YEAR_MONTH,
            EditorialPostmarkSpec.formatPostmarkYearMonth(Long.MAX_VALUE, utc),
        )
    }

    @Test
    fun postmarkInkSpecAndTiltContractsHoldForBothSkins() {
        assertEquals("XIANGSU", EditorialPostmarkSpec.BRAND_LABEL)
        assertEquals(-8f, EditorialPostmarkSpec.ROTATION_DEGREES, 0.0001f)
        assertEquals(3, EditorialPostmarkSpec.WAVE_COUNT)
        assertEquals(0.16f, EditorialPostmarkSpec.MIN_INK_ALPHA, 0.0001f)
        assertEquals(0.20f, EditorialPostmarkSpec.MAX_INK_ALPHA, 0.0001f)

        val warmInk = EditorialPostmarkSpec.resolveInkStyle(ShareCardStyle.WARM_COTTON)
        assertEquals("#3C3026", warmInk.rgbHex)
        assertEquals(0xFF3C3026.toInt(), warmInk.baseColorArgb)
        assertTrue(
            "暖棉纸油墨透明度须严格落于 0.16f..0.20f（实测=${warmInk.alpha}）",
            warmInk.alpha in 0.16f..0.20f,
        )
        assertEquals(
            (255f * warmInk.alpha).roundToInt(),
            (warmInk.inkArgb ushr 24) and 0xFF,
        )

        val darkInk = EditorialPostmarkSpec.resolveInkStyle(ShareCardStyle.DARKROOM_VINYL)
        assertEquals("#DFD0BC", darkInk.rgbHex)
        assertEquals(0xFFDFD0BC.toInt(), darkInk.baseColorArgb)
        assertTrue(
            "暗房黑胶油墨透明度须严格落于 0.16f..0.20f（实测=${darkInk.alpha}）",
            darkInk.alpha in 0.16f..0.20f,
        )
        assertEquals(
            (255f * darkInk.alpha).roundToInt(),
            (darkInk.inkArgb ushr 24) and 0xFF,
        )
    }

    @Test
    fun anchorLayoutGuaranteesZeroOverlapAcrossStoryAndStorylessModes() {
        val editorialLeft = 76f
        val editorialRight = 1004f
        val sampleIndexWidth = 80f
        val indexLeftX = editorialRight - sampleIndexWidth

        // 1. 有故事版式
        val storyMetrics = EditorialShareCardRenderer.resolveDoubleSidedCardVerticalMetrics("傍晚的海风吹过防波堤。")
        val storyTopY = storyMetrics.eyebrowBaselineY + 44f
        val storyLayout = EditorialPostmarkSpec.computeAnchorLayout(
            editorialLeft = editorialLeft,
            editorialRight = editorialRight,
            dividerY = storyMetrics.dividerY,
            contentBelowTopY = storyTopY,
            indexLabelWidthPx = sampleIndexWidth,
        )
        assertEquals(-8f, storyLayout.rotationDegrees, 0.0001f)
        assertTrue("有故事版式邮戳须位于分割线下方并留有呼吸边距", storyLayout.boundsTop >= storyMetrics.dividerY + 8f)
        assertTrue("有故事版式邮戳须位于手写故事顶缘上方并留有呼吸边距", storyLayout.boundsBottom <= storyTopY - 8f)
        assertTrue(
            "有故事版式邮戳右缘须与 NO.01 左缘保持 >= 24px 呼吸边距",
            storyLayout.boundsRight <= indexLeftX - EditorialPostmarkSpec.MARGIN_TO_INDEX_PX + 0.01f,
        )
        assertTrue(
            "日期/地点眉标最大右界须与邮戳左缘保持 >= 24px 呼吸边距",
            storyLayout.maxEyebrowRightX <= storyLayout.boundsLeft - EditorialPostmarkSpec.MARGIN_TO_EYEBROW_PX + 0.01f,
        )
        assertTrue("邮戳须完全位于底栏细线与微缩磁带条上方", storyLayout.boundsBottom < storyMetrics.footerRuleY)
        assertTrue("邮戳外接框宽度须为正且不越过编辑区左缘", storyLayout.boundsLeft > editorialLeft + 120f)

        // 2. 无故事「徕卡画幅」版式
        val storylessMetrics = EditorialShareCardRenderer.resolveDoubleSidedCardVerticalMetrics(null)
        val storylessLayout = EditorialPostmarkSpec.computeAnchorLayout(
            editorialLeft = editorialLeft,
            editorialRight = editorialRight,
            dividerY = storylessMetrics.dividerY,
            contentBelowTopY = storylessMetrics.footerRuleY,
            indexLabelWidthPx = sampleIndexWidth,
        )
        assertTrue("无故事版式邮戳须位于分割线下方并留有呼吸边距", storylessLayout.boundsTop >= storylessMetrics.dividerY + 8f)
        assertTrue("无故事版式邮戳须位于底栏细线上方并留有呼吸边距", storylessLayout.boundsBottom <= storylessMetrics.footerRuleY - 8f)
        assertTrue(
            "无故事版式邮戳右缘须与 NO.01 左缘保持 >= 24px 呼吸边距",
            storylessLayout.boundsRight <= indexLeftX - EditorialPostmarkSpec.MARGIN_TO_INDEX_PX + 0.01f,
        )
        assertTrue("无故事版式邮戳须完全位于微缩磁带条上方", storylessLayout.boundsBottom < storylessMetrics.cassetteStripTopY)

        // 3. 异常参数防御（NaN / 极小编号宽度）
        val safeFallbackLayout = EditorialPostmarkSpec.computeAnchorLayout(
            editorialLeft = editorialLeft,
            editorialRight = editorialRight,
            dividerY = storyMetrics.dividerY,
            contentBelowTopY = storyTopY,
            indexLabelWidthPx = Float.NaN,
        )
        assertTrue(safeFallbackLayout.ringCenterX.isFinite() && safeFallbackLayout.ringCenterY.isFinite())
        assertTrue(safeFallbackLayout.boundsRight > safeFallbackLayout.boundsLeft)
    }

    @Test
    fun offscreenRenderDrawsMiniPostmarkInkPixelsInBothSkinsAndDynamicVideoBase() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val sourcePhoto = createSamplePhotoBitmap()
        val utc = TimeZone.getTimeZone("UTC")
        val ts = Calendar.getInstance(utc, Locale.US).apply {
            set(2027, Calendar.JANUARY, 2, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val storyMetrics = EditorialShareCardRenderer.resolveDoubleSidedCardVerticalMetrics("傍晚的海风吹过防波堤。")
        val expectedLayout = EditorialPostmarkSpec.computeAnchorLayout(
            editorialLeft = 76f,
            editorialRight = 1004f,
            dividerY = storyMetrics.dividerY,
            contentBelowTopY = storyMetrics.eyebrowBaselineY + 44f,
            indexLabelWidthPx = 78f,
        )
        val scanLeft = expectedLayout.boundsLeft.toInt().coerceIn(0, 1079)
        val scanRight = expectedLayout.boundsRight.toInt().coerceIn(0, 1079)
        val scanTop = expectedLayout.boundsTop.toInt().coerceIn(0, 1439)
        val scanBottom = expectedLayout.boundsBottom.toInt().coerceIn(0, 1439)

        try {
            // 1. 暖棉纸 3:4 晒图卡：邮戳区相对同排干净纸面应出现暖炭棕低透明墨迹像素（亮度略低于底纸）
            val warmCard = EditorialShareCardRenderer.renderDoubleSidedEditorialBitmap(
                context = context,
                photoBitmap = sourcePhoto,
                story = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛。",
                location = "青岛 · 八大关",
                timestampMillis = ts,
                hasVoiceMemo = true,
                voiceDurationMs = 14_000L,
                style = ShareCardStyle.WARM_COTTON,
                cardIndex = 1,
            )
            val warmRefPaper = warmCard.getPixel((scanLeft - 24).coerceAtLeast(500), scanTop + 6)
            val warmRefR = Color.red(warmRefPaper)
            var warmPostmarkInkPixels = 0
            for (y in scanTop..scanBottom) {
                for (x in scanLeft..scanRight) {
                    val px = warmCard.getPixel(x, y)
                    if (warmRefR - Color.red(px) >= 10) {
                        warmPostmarkInkPixels++
                    }
                }
            }
            assertTrue(
                "暖棉纸 3:4 晒图卡右上邮戳区须实际绘出非空微缩邮戳墨迹像素（实测=$warmPostmarkInkPixels）",
                warmPostmarkInkPixels >= 180,
            )
            // 验证 NO.01 与邮戳之间呼吸带（scanRight + 6 .. scanRight + 16）保持纯净底纸，零重叠碰撞
            var warmGapCollisions = 0
            for (y in scanTop..scanBottom) {
                for (x in (scanRight + 6)..(scanRight + 14)) {
                    val px = warmCard.getPixel(x, y)
                    if (abs(Color.red(px) - warmRefR) >= 15) {
                        warmGapCollisions++
                    }
                }
            }
            assertEquals("暖棉纸邮戳与 NO.01 之间的呼吸带不得出现墨迹碰撞", 0, warmGapCollisions)
            warmCard.recycle()

            // 2. 暗房黑胶 3:4 晒图卡：邮戳区相对同排深炭纸面应出现暖金米灰墨迹像素（亮度略高于底纸）
            val darkCard = EditorialShareCardRenderer.renderDoubleSidedEditorialBitmap(
                context = context,
                photoBitmap = sourcePhoto,
                story = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛。",
                location = "青岛 · 八大关",
                timestampMillis = ts,
                hasVoiceMemo = true,
                voiceDurationMs = 14_000L,
                style = ShareCardStyle.DARKROOM_VINYL,
                cardIndex = 1,
            )
            val darkRefPaper = darkCard.getPixel((scanLeft - 24).coerceAtLeast(500), scanTop + 6)
            val darkRefR = Color.red(darkRefPaper)
            var darkPostmarkInkPixels = 0
            for (y in scanTop..scanBottom) {
                for (x in scanLeft..scanRight) {
                    val px = darkCard.getPixel(x, y)
                    if (Color.red(px) - darkRefR >= 10) {
                        darkPostmarkInkPixels++
                    }
                }
            }
            assertTrue(
                "暗房黑胶 3:4 晒图卡右上邮戳区须实际绘出非空微缩暖金邮戳墨迹像素（实测=$darkPostmarkInkPixels）",
                darkPostmarkInkPixels >= 180,
            )
            darkCard.recycle()

            // 3. 留声短片复用静态底图（prepareDynamicShareCardBase）天然继承微缩波浪邮戳，且缺失时间戳不崩
            val dynamicBase = EditorialShareCardRenderer.prepareDynamicShareCardBase(
                context = context,
                photoBitmap = sourcePhoto,
                story = "傍晚的海风吹过防波堤。",
                location = "青岛",
                timestampMillis = 0L,
                hasVoiceMemo = true,
                voiceDurationMs = 12_000L,
                style = ShareCardStyle.WARM_COTTON,
                cardIndex = 2,
            )
            try {
                val baseRefR = Color.red(dynamicBase.baseBitmap.getPixel((scanLeft - 24).coerceAtLeast(500), scanTop + 6))
                var basePostmarkInkPixels = 0
                for (y in scanTop..scanBottom) {
                    for (x in scanLeft..scanRight) {
                        if (baseRefR - Color.red(dynamicBase.baseBitmap.getPixel(x, y)) >= 10) {
                            basePostmarkInkPixels++
                        }
                    }
                }
                assertTrue(
                    "留声短片底图（含缺失时间戳兜底）须天然继承微缩波浪邮戳（实测=$basePostmarkInkPixels）",
                    basePostmarkInkPixels >= 180,
                )
            } finally {
                dynamicBase.close()
            }
        } finally {
            if (!sourcePhoto.isRecycled) sourcePhoto.recycle()
        }
    }

    @Test
    fun engineeringRedLinesHoldForShareCardRendererAndPbrAssets() {
        val repoRoot = resolveRepoRoot()
        val rendererSrc = File(
            repoRoot,
            "app/src/main/java/com/lifecamera/app/ui/detail/EditorialShareCardRenderer.kt",
        ).readText()

        assertFalse("EditorialShareCardRenderer 不得引入 Compose Canvas", rendererSrc.contains("androidx.compose.foundation.Canvas"))
        assertFalse("EditorialShareCardRenderer 不得包含 fadeIn(", rendererSrc.contains("fadeIn("))
        assertFalse("EditorialShareCardRenderer 不得包含 fadeOut(", rendererSrc.contains("fadeOut("))
        assertFalse("EditorialShareCardRenderer 不得包含 Crossfade(", rendererSrc.contains("Crossfade("))
        assertTrue("应包含 EditorialPostmarkSpec 规格契约", rendererSrc.contains("object EditorialPostmarkSpec"))
        assertTrue("应包含 drawEditorialMiniPostmark 离屏压印函数", rendererSrc.contains("private fun drawEditorialMiniPostmark("))

        val drawableDir = File(repoRoot, "app/src/main/res/drawable-nodpi")
        val pbrBytes = drawableDir.listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() } ?: 0L
        assertTrue("PBR 资产总体积须维持 < 1.5 MB（实测 ${pbrBytes / 1024} KB）", pbrBytes in 1L until 1_500_000L)
    }
}
