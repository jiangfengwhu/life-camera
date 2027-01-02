package com.lifecamera.app.ui.theme

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.ResourceFont
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifecamera.app.R
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R103/130（Suggestion #31）字体清理与 TechMono 可变字重单测套件：
 * 1. 验证 1.14 MiB 零调用死字体 `cormorant_garamond.ttf` 已删除，且全仓 `app/src/main` 零 `EditorialSerif` / `cormorant_garamond` 残留；
 * 2. 解析 `jetbrains_mono.ttf` 二进制 OpenType `fvar` 表，验证其支持 `wght` 可变轴且覆盖 400..700；
 * 3. 验证 `LifeFonts.TechMono` 的 `FontListFontFamily` 四个字重条目均显式绑定对应 `FontVariation.Settings(wght)`；
 * 4. 在 Robolectric Native Graphics 下实渲四档字重，断言暗像素覆盖量严格递增（彻底修复字重折叠）；
 * 5. 在指定 `-DcaptureScreenshotsDir=<dir>` 时输出 TechMono 字重阶梯 Before / After 视觉对比图。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round103FontCleanupAndTechMonoWeightTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun resolveAppRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return when {
            File(cwd, "src/main/java").isDirectory -> cwd
            File(cwd, "app/src/main/java").isDirectory -> File(cwd, "app")
            else -> cwd
        }
    }

    @Test
    fun deadCormorantGaramondFontAndReferencesAreCompletelyRemoved() {
        val appRoot = resolveAppRoot()
        val fontDir = File(appRoot, "src/main/res/font")
        assertTrue("字体目录必须存在: ${fontDir.absolutePath}", fontDir.isDirectory)

        val deadFont = File(fontDir, "cormorant_garamond.ttf")
        assertFalse("零调用死字体 cormorant_garamond.ttf 必须已删除", deadFont.exists())

        val remainingFonts = fontDir.listFiles()?.map { it.name }?.sorted().orEmpty()
        assertEquals(
            "res/font 目录应仅保留在用的 3 个字体文件",
            listOf("jetbrains_mono.ttf", "lxgw_wenkai.ttf", "yozai_handwriting.ttf"),
            remainingFonts,
        )

        val mainDir = File(appRoot, "src/main")
        val offenders = mutableListOf<String>()
        mainDir.walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }
            .forEach { file ->
                val text = file.readText()
                if (text.contains("cormorant_garamond", ignoreCase = true) ||
                    text.contains("EditorialSerif")
                ) {
                    offenders.add(file.relativeTo(appRoot).path)
                }
            }
        assertTrue(
            "app/src/main 中不应残留 cormorant_garamond 或 EditorialSerif 引用，发现: $offenders",
            offenders.isEmpty(),
        )
    }

    @Test
    fun jetBrainsMonoTtfSupportsWghtVariableAxisCoveringNormalThroughBold() {
        val fontFile = File(resolveAppRoot(), "src/main/res/font/jetbrains_mono.ttf")
        assertTrue("jetbrains_mono.ttf 必须存在", fontFile.isFile)

        val bytes = fontFile.readBytes()
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        val numTables = buf.getShort(4).toInt() and 0xFFFF

        var fvarOffset = -1
        for (i in 0 until numTables) {
            val recordOffset = 12 + i * 16
            val tag = String(bytes, recordOffset, 4, Charsets.US_ASCII)
            if (tag == "fvar") {
                fvarOffset = buf.getInt(recordOffset + 8)
                break
            }
        }
        assertTrue("jetbrains_mono.ttf 必须包含 OpenType fvar 可变字体表", fvarOffset > 0)

        val axesArrayOffset = buf.getShort(fvarOffset + 4).toInt() and 0xFFFF
        val axisCount = buf.getShort(fvarOffset + 8).toInt() and 0xFFFF
        val axisSize = buf.getShort(fvarOffset + 10).toInt() and 0xFFFF
        assertTrue("fvar 轴数量须 >= 1", axisCount >= 1)

        var wghtAxis: Triple<Float, Float, Float>? = null
        var pos = fvarOffset + axesArrayOffset
        for (i in 0 until axisCount) {
            val axisTag = String(bytes, pos, 4, Charsets.US_ASCII)
            if (axisTag == "wght") {
                val minVal = buf.getInt(pos + 4) / 65536f
                val defVal = buf.getInt(pos + 8) / 65536f
                val maxVal = buf.getInt(pos + 12) / 65536f
                wghtAxis = Triple(minVal, defVal, maxVal)
                break
            }
            pos += axisSize
        }

        assertNotNull("jetbrains_mono.ttf 必须声明 wght 可变轴", wghtAxis)
        val (minWght, defWght, maxWght) = wghtAxis!!
        assertTrue("wght 最小字重须 <= 400 (实测 $minWght)", minWght <= 400f)
        assertEquals("wght 默认字重应为 400", 400f, defWght, 0.01f)
        assertTrue("wght 最大字重须 >= 700 (实测 $maxWght)", maxWght >= 700f)
    }

    @OptIn(ExperimentalTextApi::class)
    @Test
    fun techMonoFontFamilyConfiguresExplicitWghtVariationSettingsForAllWeights() {
        val techMono = LifeFonts.TechMono
        assertTrue(
            "LifeFonts.TechMono 必须是 FontListFontFamily",
            techMono is FontListFontFamily,
        )
        val resourceFonts = (techMono as FontListFontFamily).fonts.filterIsInstance<ResourceFont>()
        assertEquals("LifeFonts.TechMono 必须包含 4 个字重映射条目", 4, resourceFonts.size)

        val expectedWeights = listOf(
            FontWeight.Normal,
            FontWeight.Medium,
            FontWeight.SemiBold,
            FontWeight.Bold,
        )

        expectedWeights.forEachIndexed { index, expectedWeight ->
            val font = resourceFonts[index]
            assertEquals("第 $index 项必须绑定 R.font.jetbrains_mono", R.font.jetbrains_mono, font.resId)
            assertEquals("第 $index 项字重声明须匹配", expectedWeight, font.weight)

            val wghtSetting = font.variationSettings.settings.firstOrNull { it.axisName == "wght" }
            assertNotNull(
                "TechMono ${expectedWeight.weight} 必须显式配置 FontVariation.Settings(wght)",
                wghtSetting,
            )
            assertEquals(
                "TechMono ${expectedWeight.weight} 的 wght 轴目标值必须精确匹配",
                expectedWeight.weight.toFloat(),
                wghtSetting!!.toVariationValue(null),
                0.001f,
            )
        }
    }

    @Test
    fun techMonoRenderedInkDensityIncreasesStrictlyAcrossWeights() {
        val weights = listOf(
            FontWeight.Normal,
            FontWeight.Medium,
            FontWeight.SemiBold,
            FontWeight.Bold,
        )
        var currentWeight by mutableStateOf(FontWeight.Normal)

        composeRule.mainClock.autoAdvance = true
        composeRule.setContent {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White)
                    .padding(16.dp),
            ) {
                Text(
                    text = "1.0×  EV +0.0  2026.12.28  NO.01",
                    fontFamily = LifeFonts.TechMono,
                    fontWeight = currentWeight,
                    fontSize = 20.sp,
                    color = Color.Black,
                    style = TextStyle(
                        fontFeatureSettings = "tnum",
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                )
            }
        }

        val inkCounts = weights.map { weight ->
            composeRule.runOnUiThread { currentWeight = weight }
            val bmp = captureCurrentDecorView()
            try {
                countDarkInkPixels(bmp)
            } finally {
                bmp.recycle()
            }
        }

        val (normalInk, mediumInk, semiBoldInk, boldInk) = inkCounts
        assertTrue(
            "Normal 字重必须正常渲染出可见字形 (normalInk=$normalInk)",
            normalInk > 500,
        )
        assertTrue(
            "TechMono 实渲墨量须严格阶梯递增，避免字重折叠：Normal=$normalInk, Medium=$mediumInk, SemiBold=$semiBoldInk, Bold=$boldInk",
            normalInk < mediumInk && mediumInk < semiBoldInk && semiBoldInk < boldInk,
        )
    }

    @Test
    fun captureRound103TechMonoWeightRampBeforeAfterScreenshot() {
        val captureDirRaw = System.getProperty(CAPTURE_SCREENSHOTS_DIR_PROPERTY)?.trim().orEmpty()
        assumeTrue(
            "未指定 -D$CAPTURE_SCREENSHOTS_DIR_PROPERTY，跳过 R103 TechMono 字重阶梯对比图抓拍",
            captureDirRaw.isNotEmpty(),
        )
        val outDir = File(captureDirRaw).apply { mkdirs() }

        // Before：未配置 FontVariation.Settings 的旧 TechMono 声明（Medium/SemiBold/Bold 折叠为 400）
        val legacyCollapsedTechMono = FontFamily(
            Font(R.font.jetbrains_mono, FontWeight.Normal),
            Font(R.font.jetbrains_mono, FontWeight.Medium),
            Font(R.font.jetbrains_mono, FontWeight.SemiBold),
            Font(R.font.jetbrains_mono, FontWeight.Bold),
        )

        var showAfter by mutableStateOf(false)
        composeRule.mainClock.autoAdvance = true
        composeRule.setContent {
            LifeCameraTheme {
                TechMonoWeightSpecimenBoard(
                    techMonoFamily = if (showAfter) LifeFonts.TechMono else legacyCollapsedTechMono,
                    subtitle = if (showAfter) {
                        "AFTER · FontVariation.Settings(wght 400/500/600/700)"
                    } else {
                        "BEFORE · 无 variationSettings（字重折叠为 wght 400）"
                    },
                )
            }
        }

        composeRule.runOnUiThread { showAfter = false }
        val beforeBmp = captureCurrentDecorView()
        composeRule.runOnUiThread { showAfter = true }
        val afterBmp = captureCurrentDecorView()

        val stitched = composeSideBySideComparison(
            before = beforeBmp,
            after = afterBmp,
            title = "R103 · TechMono 可变字重阶梯（移除 1.14 MiB 死字体 & 修复 wght 折叠）",
        )
        try {
            FileOutputStream(File(outDir, "r103_compare_01_techmono_weight_ramp.png")).use { stream ->
                stitched.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
        } finally {
            beforeBmp.recycle()
            afterBmp.recycle()
            stitched.recycle()
        }
    }

    @Composable
    private fun TechMonoWeightSpecimenBoard(
        techMonoFamily: FontFamily,
        subtitle: String,
    ) {
        val warmPaper = Color(0xFFFAF7F2)
        val cardCream = Color(0xFFFFFDF9)
        val borderCream = Color(0xFFE4DCCE)
        val inkPrimary = Color(0xFF1F1D1B)
        val inkMuted = Color(0xFF6E6862)
        val darkPlate = Color(0xFF1E1A16)
        val warmIvory = Color(0xFFF5ECE0)
        val coralAccent = Color(0xFFFF7D6B)

        val tiers = listOf(
            Triple("W400 · NORMAL", FontWeight.Normal, "2026.12.28  ·  00:18 / 00:42"),
            Triple("W500 · MEDIUM", FontWeight.Medium, "POST CARD  ·  NO.01  ·  35MM"),
            Triple("W600 · SEMIBOLD", FontWeight.SemiBold, "1.0×   EV +0.0   ISO 400"),
            Triple("W700 · BOLD", FontWeight.Bold, "REC  00:42  ·  F/1.8  1/125S"),
        )

        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxSize()
                .background(warmPaper)
                .padding(horizontal = 20.dp, vertical = 28.dp),
        ) {
            Text(
                text = "TECHMONO VARIABLE WEIGHT SPECIMEN",
                fontFamily = techMonoFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                letterSpacing = 1.4.sp,
                color = inkMuted,
                style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
            )
            Text(
                text = subtitle,
                fontFamily = LifeFonts.ModernSans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = inkPrimary,
                style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
            )

            // 1. 亮奶油纸面四档字重阶梯校样卡
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(cardCream)
                    .border(1.dp, borderCream, RoundedCornerShape(16.dp))
                    .padding(18.dp),
            ) {
                tiers.forEach { (label, weight, sample) ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = label,
                            fontFamily = techMonoFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 10.sp,
                            letterSpacing = 1.2.sp,
                            color = inkMuted,
                            style = TextStyle(
                                fontFeatureSettings = "tnum",
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                        )
                        Text(
                            text = sample,
                            fontFamily = techMonoFamily,
                            fontWeight = weight,
                            fontSize = 17.sp,
                            letterSpacing = 0.4.sp,
                            color = inkPrimary,
                            style = TextStyle(
                                fontFeatureSettings = "tnum",
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                        )
                    }
                }
            }

            // 2. 暖黑曜石相机铭牌与时间码实战对比卡
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(darkPlate)
                    .padding(18.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "OPTICAL PARAMETER PLATE",
                        fontFamily = techMonoFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 10.sp,
                        letterSpacing = 1.5.sp,
                        color = warmIvory.copy(alpha = 0.65f),
                        style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                    )
                    Text(
                        text = "RAW 12-BIT",
                        fontFamily = techMonoFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        letterSpacing = 1.0.sp,
                        color = coralAccent,
                        style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    ParameterBadge("ZOOM", "1.0×", techMonoFamily, FontWeight.Bold, warmIvory)
                    ParameterBadge("EXPOSURE", "EV +0.3", techMonoFamily, FontWeight.SemiBold, warmIvory)
                    ParameterBadge("SHUTTER", "1/125", techMonoFamily, FontWeight.Medium, warmIvory)
                }

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = "00:18.42  /  00:45.00",
                    fontFamily = techMonoFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp,
                    letterSpacing = 1.2.sp,
                    color = warmIvory,
                    style = TextStyle(
                        fontFeatureSettings = "tnum",
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                )
                Text(
                    text = "SEOUL · SEONGSU  2026.12.28  16:42",
                    fontFamily = techMonoFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 11.5.sp,
                    letterSpacing = 1.0.sp,
                    color = warmIvory.copy(alpha = 0.72f),
                    style = TextStyle(
                        fontFeatureSettings = "tnum",
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                )
            }
        }
    }

    @Composable
    private fun ParameterBadge(
        caption: String,
        value: String,
        techMonoFamily: FontFamily,
        valueWeight: FontWeight,
        ink: Color,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = caption,
                fontFamily = techMonoFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 9.5.sp,
                letterSpacing = 1.2.sp,
                color = ink.copy(alpha = 0.58f),
                style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
            )
            Text(
                text = value,
                fontFamily = techMonoFamily,
                fontWeight = valueWeight,
                fontSize = 18.sp,
                color = ink,
                style = TextStyle(
                    fontFeatureSettings = "tnum",
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
            )
        }
    }

    private fun countDarkInkPixels(bitmap: Bitmap): Int {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        var darkCount = 0
        for (pixel in pixels) {
            val r = AndroidColor.red(pixel)
            val g = AndroidColor.green(pixel)
            val b = AndroidColor.blue(pixel)
            if ((r + g + b) < 384) {
                darkCount++
            }
        }
        return darkCount
    }

    private fun captureCurrentDecorView(): Bitmap {
        composeRule.waitForIdle()
        var captured: Bitmap? = null
        val activityRule = composeRule as AndroidComposeTestRule<*, *>
        composeRule.runOnUiThread {
            val decor = activityRule.activity.window.decorView
            val w = decor.width.coerceAtLeast(1)
            val h = decor.height.coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = AndroidCanvas(bmp)
            decor.draw(canvas)
            captured = bmp
        }
        return requireNotNull(captured)
    }

    private fun composeSideBySideComparison(
        before: Bitmap,
        after: Bitmap,
        title: String,
    ): Bitmap {
        val pad = 32
        val gap = 32
        val headerH = 110
        val panelW = before.width
        val panelH = before.height
        val totalW = pad * 2 + panelW * 2 + gap
        val totalH = headerH + panelH + pad

        val out = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(out)
        canvas.drawColor(AndroidColor.rgb(244, 237, 226))

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(34, 27, 21)
            textSize = 36f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(104, 89, 74)
            textSize = 24f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = AndroidColor.rgb(214, 200, 182)
        }

        canvas.drawText(title, pad.toFloat(), 48f, titlePaint)
        canvas.drawText(
            "Left: Before (Weight Collapsed to 400)   vs   Right: After (Variable wght 400 / 500 / 600 / 700)",
            pad.toFloat(),
            84f,
            subPaint,
        )

        val leftRect = Rect(pad, headerH, pad + panelW, headerH + panelH)
        val rightX = pad + panelW + gap
        val rightRect = Rect(rightX, headerH, rightX + panelW, headerH + panelH)

        canvas.drawBitmap(before, null, leftRect, null)
        canvas.drawBitmap(after, null, rightRect, null)
        canvas.drawRoundRect(RectF(leftRect), 12f, 12f, borderPaint)
        canvas.drawRoundRect(RectF(rightRect), 12f, 12f, borderPaint)

        return out
    }

    companion object {
        private const val CAPTURE_SCREENSHOTS_DIR_PROPERTY = "captureScreenshotsDir"
    }
}
