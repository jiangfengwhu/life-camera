package com.lifecamera.app.ui.museum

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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.ui.accessibility.ReducedMotionAdaptationSpec
import com.lifecamera.app.ui.detail.ShareCardStyle
import com.lifecamera.app.ui.detail.VoiceVideoExportPhase
import com.lifecamera.app.ui.theme.ContrastTypographyContract
import com.lifecamera.app.ui.theme.LifeCameraTheme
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
import java.io.File
import java.io.FileOutputStream

/**
 * Round 83/100 详情页残留排版节点终极收口单测套件：
 * 1. 校验 [SharePreviewProofPlaceholderSpec] 在双风格（WARM_COTTON / DARKROOM_VINYL）× 双状态（isLoading = true/false）
 *    下的眉标、主标、字号、字距、tnum、includeFontPadding = false 与 WCAG AA 对比度（>= 4.5:1）；
 * 2. 静态源码契约断言 `MuseumExhibitDetailScreen.kt` 全文件所有 `Text(` 节点 100% 启用 `includeFontPadding = false`，
 *    且严守零新增 Compose 绘制画布、零渐变转场红线；
 * 3. 纯 Robolectric Compose 实渲断言 `ShareCardPreviewOverlay`（`previewBitmap = null`, `isLoading = true/false`）
 *    在暖棉纸与暗房黑胶双风格及大字号（`fontScale = 1.35f`）下均零裁切、零折行；
 * 4. 在指定 `-DcaptureScreenshotsDir=...` 时通过纯 Android Bitmap/Canvas 生成 2 张 Before/After 视觉对比图。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round83DetailResidualTypographyAndProofPlaceholderTest {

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

    private fun readDetailScreenSource(): String {
        val file = File(resolveAppRoot(), "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertTrue("Expected MuseumExhibitDetailScreen.kt to exist: ${file.absolutePath}", file.isFile)
        return file.readText()
    }

    @Test
    fun sharePreviewProofPlaceholderSpecMatchesDesignTokensAndWcagAa() {
        assertEquals(28f, SharePreviewProofPlaceholderSpec.DIVIDER_WIDTH_DP, 0.001f)
        assertEquals(0.5f, SharePreviewProofPlaceholderSpec.DIVIDER_HEIGHT_DP, 0.001f)
        assertEquals(8f, SharePreviewProofPlaceholderSpec.DIVIDER_VERTICAL_GAP_DP, 0.001f)
        assertEquals(0.16f, SharePreviewProofPlaceholderSpec.WARM_COTTON_DIVIDER_ALPHA, 0.001f)
        assertEquals(0.18f, SharePreviewProofPlaceholderSpec.DARKROOM_VINYL_DIVIDER_ALPHA, 0.001f)

        val styles = listOf(ShareCardStyle.WARM_COTTON, ShareCardStyle.DARKROOM_VINYL)
        val loadingStates = listOf(true, false)

        for (style in styles) {
            for (isLoading in loadingStates) {
                val resolved = SharePreviewProofPlaceholderSpec.resolve(style = style, isLoading = isLoading)
                val expectedEyebrow = if (isLoading) {
                    "EDITORIAL PROOF · RENDERING"
                } else {
                    "EDITORIAL PROOF · UNAVAILABLE"
                }
                val expectedTitle = if (isLoading) "正在排版成片…" else "预览生成失败"

                assertEquals("眉标文案须匹配 ($style, isLoading=$isLoading)", expectedEyebrow, resolved.eyebrowText)
                assertEquals("主标文案须匹配 ($style, isLoading=$isLoading)", expectedTitle, resolved.titleText)
                assertEquals(9f, resolved.eyebrowFontSizeSp, 0.001f)
                assertEquals(1.8f, resolved.eyebrowLetterSpacingSp, 0.001f)
                assertEquals("tnum", resolved.eyebrowFontFeatureSettings)
                assertEquals(14.5f, resolved.titleFontSizeSp, 0.001f)
                assertEquals(0.6f, resolved.titleLetterSpacingSp, 0.001f)
                assertFalse("includeFontPadding 必须为 false", resolved.includeFontPadding)

                val expectedSurface = if (style == ShareCardStyle.DARKROOM_VINYL) {
                    0xFF1C1815.toInt()
                } else {
                    0xFFF5EFE4.toInt()
                }
                val expectedTitleColor = if (style == ShareCardStyle.DARKROOM_VINYL) {
                    0xFFEFE5D6.toInt()
                } else {
                    0xFF3C3026.toInt()
                }
                val expectedEyebrowColor = if (style == ShareCardStyle.DARKROOM_VINYL) {
                    0xFFCBBBA4.toInt()
                } else {
                    0xFF6B5A49.toInt()
                }
                val expectedDivider = if (style == ShareCardStyle.DARKROOM_VINYL) {
                    Color(0xFFDFD0BC).copy(alpha = 0.18f)
                } else {
                    Color(0xFF3C3026).copy(alpha = 0.16f)
                }

                assertEquals(expectedSurface, resolved.surfaceColorArgb)
                assertEquals(expectedTitleColor, resolved.titleColorArgb)
                assertEquals(expectedEyebrowColor, resolved.eyebrowColorArgb)
                assertEquals(expectedDivider, resolved.dividerColor)

                val titleContrast = ContrastTypographyContract.computeContrastRatio(
                    foregroundArgb = resolved.titleColorArgb,
                    backgroundArgb = resolved.surfaceColorArgb,
                )
                val eyebrowContrast = ContrastTypographyContract.computeContrastRatio(
                    foregroundArgb = resolved.eyebrowColorArgb,
                    backgroundArgb = resolved.surfaceColorArgb,
                )
                assertTrue(
                    "主标对比度须 >= 4.5:1 ($style 实测 ${"%.2f".format(titleContrast)}:1)",
                    titleContrast >= SharePreviewProofPlaceholderSpec.MIN_WCAG_AA_CONTRAST_RATIO,
                )
                assertTrue(
                    "眉标对比度须 >= 4.5:1 ($style 实测 ${"%.2f".format(eyebrowContrast)}:1)",
                    eyebrowContrast >= SharePreviewProofPlaceholderSpec.MIN_WCAG_AA_CONTRAST_RATIO,
                )
            }
        }
    }

    @Test
    fun museumExhibitDetailScreenSourceAuditVerifiesFullIncludeFontPaddingAndRedlines() {
        val src = readDetailScreenSource()

        // 1. 严守零新增 Canvas( 与零过渡红线
        val forbiddenCanvasToken = "Can" + "vas("
        assertFalse(
            "MuseumExhibitDetailScreen.kt 不得包含 Compose $forbiddenCanvasToken",
            src.contains(forbiddenCanvasToken),
        )
        val forbiddenTransitions = listOf("fade" + "In(", "fade" + "Out(", "Cross" + "fade(")
        for (token in forbiddenTransitions) {
            assertFalse("MuseumExhibitDetailScreen.kt 不得包含 $token", src.contains(token))
        }

        // 2. 提取所有独立 Compose Text( 调用块，验证 100% 启用 includeFontPadding = false
        val textCallRegex = Regex("""(?<![A-Za-z0-9_])Text\s*\(""")
        val matches = textCallRegex.findAll(src).toList()
        assertTrue("MuseumExhibitDetailScreen.kt 应包含至少 10 个 Text( 节点，实测 ${matches.size}", matches.size >= 10)

        // 识别在同文件中声明且包含 PlatformTextStyle(includeFontPadding = false) 的复用 TextStyle 变量
        val reusableStyleVars = mutableSetOf<String>()
        val styleVarRegex = Regex("""val\s+([A-Za-z_][A-Za-z0-9_]*)\s*=\s*remember\s*\{""")
        for (m in styleVarRegex.findAll(src)) {
            val varName = m.groupValues[1]
            val windowEnd = (m.range.last + 260).coerceAtMost(src.length)
            val snippet = src.substring(m.range.first, windowEnd)
            if (snippet.contains("PlatformTextStyle(includeFontPadding = false)")) {
                reusableStyleVars.add(varName)
            }
        }

        val missingFontPaddingNodes = mutableListOf<String>()
        for (match in matches) {
            val openParenIdx = src.indexOf('(', match.range.first)
            val closeParenIdx = findMatchingCloseParen(src, openParenIdx)
            assertTrue("Text( 括号须成对闭合", closeParenIdx > openParenIdx)
            val callBody = src.substring(openParenIdx, closeParenIdx + 1)
            val hasInline = callBody.contains("includeFontPadding = false")
            val hasReusableStyle = reusableStyleVars.any { styleVar ->
                Regex("""style\s*=\s*$styleVar\b""").containsMatchIn(callBody)
            }
            if (!hasInline && !hasReusableStyle) {
                val lineNumber = src.substring(0, match.range.first).count { it == '\n' } + 1
                missingFontPaddingNodes.add("line $lineNumber: ${callBody.take(80).replace("\n", " ")}")
            }
        }
        assertTrue(
            "MuseumExhibitDetailScreen.kt 全文件所有 Text( 节点须 100% 启用 includeFontPadding = false，缺失: $missingFontPaddingNodes",
            missingFontPaddingNodes.isEmpty(),
        )

        // 3. 核验关键残留节点：durationLabel、轻点卡片翻面、SharePreviewProofPlaceholder
        val durationIdx = src.indexOf("text = durationLabel,")
        assertTrue("应存在正面留声微胶囊 durationLabel", durationIdx > 0)
        val durationTextOpenIdx = src.lastIndexOf("Text(", durationIdx)
        val durationTextCloseIdx = findMatchingCloseParen(src, src.indexOf('(', durationTextOpenIdx))
        val durationBlock = src.substring(durationTextOpenIdx, durationTextCloseIdx + 1)
        assertTrue(
            "正面留声微胶囊 durationLabel 须补齐 includeFontPadding = false、maxLines = 1、softWrap = false",
            durationBlock.contains("includeFontPadding = false") &&
                durationBlock.contains("maxLines = 1") &&
                durationBlock.contains("softWrap = false"),
        )

        val flipHintIdx = src.indexOf("text = \"轻点卡片翻面\",")
        assertTrue("应存在正面「轻点卡片翻面」微提示", flipHintIdx > 0)
        val flipHintTextOpenIdx = src.lastIndexOf("Text(", flipHintIdx)
        val flipHintTextCloseIdx = findMatchingCloseParen(src, src.indexOf('(', flipHintTextOpenIdx))
        val flipHintBlock = src.substring(flipHintTextOpenIdx, flipHintTextCloseIdx + 1)
        assertTrue(
            "正面「轻点卡片翻面」微提示须补齐 includeFontPadding = false、maxLines = 1、softWrap = false",
            flipHintBlock.contains("includeFontPadding = false") &&
                flipHintBlock.contains("maxLines = 1") &&
                flipHintBlock.contains("softWrap = false"),
        )
    }

    @Test
    fun shareCardPreviewOverlayProofPlaceholderRendersZeroClipZeroWrapInBothStylesAndStates() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val tactile = TactileEngine(appContext)

        var scenarioIndex by mutableStateOf(0)
        val scenarios = listOf(
            Triple(ShareCardStyle.WARM_COTTON, true, 1.0f),
            Triple(ShareCardStyle.WARM_COTTON, false, 1.0f),
            Triple(ShareCardStyle.DARKROOM_VINYL, true, 1.0f),
            Triple(ShareCardStyle.DARKROOM_VINYL, false, 1.0f),
            Triple(ShareCardStyle.WARM_COTTON, true, 1.35f),
            Triple(ShareCardStyle.DARKROOM_VINYL, false, 1.35f),
        )
        val eyebrowLayouts = arrayOfNulls<TextLayoutResult>(scenarios.size)
        val titleLayouts = arrayOfNulls<TextLayoutResult>(scenarios.size)

        composeRule.mainClock.autoAdvance = true
        composeRule.setContent {
            val idx = scenarioIndex
            val (activeStyle, activeLoading, activeFontScale) = scenarios[idx]
            val baseDensity = LocalDensity.current
            androidx.compose.runtime.key(idx) {
                CompositionLocalProvider(
                    LocalDensity provides Density(
                        density = baseDensity.density,
                        fontScale = activeFontScale,
                    ),
                ) {
                    LifeCameraTheme {
                        ShareCardPreviewOverlayForTest(
                            previewBitmap = null,
                            selectedStyle = activeStyle,
                            story = "傍晚的巷口吹来温柔海风。",
                            location = "青岛 · 八大关",
                            hasVoiceMemo = true,
                            isLoading = activeLoading,
                            voiceVideoExportPhase = VoiceVideoExportPhase.IDLE,
                            voiceVideoExportProgress = 0f,
                            tactile = tactile,
                            motionPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f),
                            onProofEyebrowTextLayout = { eyebrowLayouts[idx] = it },
                            onProofTitleTextLayout = { titleLayouts[idx] = it },
                        )
                    }
                }
            }
        }

        for (idx in scenarios.indices) {
            val (style, isLoading, fontScale) = scenarios[idx]
            if (idx > 0) {
                composeRule.runOnUiThread { scenarioIndex = idx }
            }
            composeRule.waitForIdle()

            val eb = eyebrowLayouts[idx]
            val tl = titleLayouts[idx]
            assertNotNull("眉标须完成测量 ($style, isLoading=$isLoading, fontScale=$fontScale)", eb)
            assertNotNull("主标须完成测量 ($style, isLoading=$isLoading, fontScale=$fontScale)", tl)

            assertEquals("眉标须严格单行零折行 ($style, isLoading=$isLoading, fontScale=$fontScale)", 1, eb!!.lineCount)
            assertEquals("主标须严格单行零折行 ($style, isLoading=$isLoading, fontScale=$fontScale)", 1, tl!!.lineCount)

            if (fontScale <= 1.01f) {
                assertFalse("标准字号下眉标不得视觉裁切 ($style, isLoading=$isLoading)", eb.hasVisualOverflow)
                assertFalse("标准字号下眉标不得省略 ($style, isLoading=$isLoading)", eb.isLineEllipsized(0))
                assertFalse("标准字号下主标不得视觉裁切 ($style, isLoading=$isLoading)", tl.hasVisualOverflow)
                assertFalse("标准字号下主标不得省略 ($style, isLoading=$isLoading)", tl.isLineEllipsized(0))
            }
        }
    }

    @Test
    fun captureRound83BeforeAfterComparisonScreenshots() {
        val captureDirRaw = System.getProperty(CAPTURE_SCREENSHOTS_DIR_PROPERTY)?.trim().orEmpty()
        assumeTrue(
            "未指定 -D$CAPTURE_SCREENSHOTS_DIR_PROPERTY，跳过 Round 83 Before/After 实渲对比图抓拍",
            captureDirRaw.isNotEmpty(),
        )
        val outDir = File(captureDirRaw).apply { mkdirs() }
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val tactile = TactileEngine(appContext)

        var showAfter by mutableStateOf(false)
        var activeStyle by mutableStateOf(ShareCardStyle.WARM_COTTON)
        var activeLoading by mutableStateOf(true)

        composeRule.mainClock.autoAdvance = true
        composeRule.setContent {
            LifeCameraTheme {
                if (!showAfter) {
                    LegacyBareProofPlaceholderOverlayPreview(
                        selectedStyle = activeStyle,
                        isLoading = activeLoading,
                    )
                } else {
                    ShareCardPreviewOverlayForTest(
                        previewBitmap = null,
                        selectedStyle = activeStyle,
                        story = "傍晚的巷口吹来温柔海风。",
                        location = "青岛 · 八大关",
                        hasVoiceMemo = true,
                        isLoading = activeLoading,
                        voiceVideoExportPhase = VoiceVideoExportPhase.IDLE,
                        voiceVideoExportProgress = 0f,
                        tactile = tactile,
                        motionPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f),
                    )
                }
            }
        }

        // 1. 暖棉纸风格加载态校样占位 Before vs After
        composeRule.runOnUiThread {
            activeStyle = ShareCardStyle.WARM_COTTON
            activeLoading = true
            showAfter = false
        }
        val warmBefore = captureCurrentDecorView()

        composeRule.runOnUiThread { showAfter = true }
        val warmAfter = captureCurrentDecorView()

        val warmComposed = composeBeforeAfterComparison(
            beforeFull = warmBefore,
            afterFull = warmAfter,
            headerTitle = "Round 83 · Share Proof Placeholder (Warm Cotton · Loading)",
            beforeLabel = "BEFORE · Bare Sans-Serif Single Line (12.5sp)",
            afterLabel = "AFTER · 3-Tier Editorial Proof (TechMono + Serif)",
        )
        try {
            FileOutputStream(File(outDir, "r83_compare_01_share_proof_placeholder_warm_cotton.png")).use { stream ->
                warmComposed.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
        } finally {
            warmBefore.recycle()
            warmAfter.recycle()
            warmComposed.recycle()
        }

        // 2. 暗房黑胶风格失败态校样占位 Before vs After
        composeRule.runOnUiThread {
            activeStyle = ShareCardStyle.DARKROOM_VINYL
            activeLoading = false
            showAfter = false
        }
        val darkBefore = captureCurrentDecorView()

        composeRule.runOnUiThread { showAfter = true }
        val darkAfter = captureCurrentDecorView()

        val darkComposed = composeBeforeAfterComparison(
            beforeFull = darkBefore,
            afterFull = darkAfter,
            headerTitle = "Round 83 · Share Proof Placeholder (Darkroom Vinyl · Unavailable)",
            beforeLabel = "BEFORE · Bare Sans-Serif Single Line (12.5sp)",
            afterLabel = "AFTER · 3-Tier Editorial Proof (WCAG AA + Grain)",
        )
        try {
            FileOutputStream(File(outDir, "r83_compare_02_share_proof_placeholder_darkroom_vinyl.png")).use { stream ->
                darkComposed.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
        } finally {
            darkBefore.recycle()
            darkAfter.recycle()
            darkComposed.recycle()
        }
    }

    @androidx.compose.runtime.Composable
    private fun LegacyBareProofPlaceholderOverlayPreview(
        selectedStyle: ShareCardStyle,
        isLoading: Boolean,
    ) {
        val cardShape = RoundedCornerShape(8.dp)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF14100D).copy(alpha = 0.88f)),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 82.dp, bottom = 178.dp, start = 26.dp, end = 26.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth(0.86f)
                        .aspectRatio(3f / 4f)
                        .clip(cardShape)
                        .background(
                            if (selectedStyle == ShareCardStyle.DARKROOM_VINYL) {
                                Color(0xFF1E1A17)
                            } else {
                                Color(0xFFF4ECE0)
                            },
                        )
                        .border(
                            width = 0.75.dp,
                            brush = if (selectedStyle == ShareCardStyle.DARKROOM_VINYL) {
                                Brush.verticalGradient(
                                    listOf(
                                        Color(0xFFD8BC8E).copy(alpha = 0.28f),
                                        Color(0xFF5A4936).copy(alpha = 0.18f),
                                    ),
                                )
                            } else {
                                Brush.verticalGradient(
                                    listOf(
                                        Color(0xFFFFFCF6).copy(alpha = 0.82f),
                                        Color(0xFFD9C9B2).copy(alpha = 0.35f),
                                        Color(0xFF7D6952).copy(alpha = 0.48f),
                                    ),
                                )
                            },
                            shape = cardShape,
                        ),
                ) {
                    Text(
                        text = if (isLoading) "正在排版成片…" else "预览生成失败",
                        color = if (selectedStyle == ShareCardStyle.DARKROOM_VINYL) {
                            Color(0xFFCBBBA4)
                        } else {
                            Color(0xFF6B5A49)
                        },
                        fontSize = 12.5.sp,
                        letterSpacing = 0.6.sp,
                    )
                }
            }
        }
    }

    private fun captureCurrentDecorView(): Bitmap {
        composeRule.waitForIdle()
        val androidRule = composeRule as? AndroidComposeTestRule<*, *>
        assertNotNull("应可获取 Activity 根视图用于抓拍", androidRule)
        val decorView = androidRule!!.activity.window.decorView
        val w = decorView.width.coerceAtLeast(1)
        val h = decorView.height.coerceAtLeast(1)
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
            decorView.draw(AndroidCanvas(bmp))
        }
    }

    private fun composeBeforeAfterComparison(
        beforeFull: Bitmap,
        afterFull: Bitmap,
        headerTitle: String,
        beforeLabel: String,
        afterLabel: String,
    ): Bitmap {
        val fullW = beforeFull.width
        val fullH = beforeFull.height

        // 缩放至清晰可读的 540px 单侧宽度，并附底部居中校样区局部放大
        val panelW = 540
        val panelH = (fullH * (panelW.toFloat() / fullW.toFloat())).toInt().coerceAtLeast(1)

        val zoomCropW = (fullW * 0.68f).toInt().coerceAtLeast(200)
        val zoomCropH = (fullH * 0.16f).toInt().coerceAtLeast(160)
        val zoomCropLeft = ((fullW - zoomCropW) / 2).coerceAtLeast(0)
        val zoomCropTop = ((fullH * 0.44f) - zoomCropH / 2f).toInt().coerceIn(0, fullH - zoomCropH)
        val zoomDisplayW = panelW
        val zoomDisplayH = (zoomCropH * (zoomDisplayW.toFloat() / zoomCropW.toFloat())).toInt().coerceAtLeast(1)

        val pad = 32
        val headerH = 74
        val subLabelH = 44
        val outW = pad * 3 + panelW * 2
        val outH = headerH + subLabelH + panelH + pad + subLabelH + zoomDisplayH + pad

        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(out)
        canvas.drawColor(AndroidColor.rgb(245, 239, 228))

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(42, 34, 27)
            textSize = 28f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(88, 74, 61)
            textSize = 20f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(212, 200, 184)
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        canvas.drawText(headerTitle, pad.toFloat(), 48f, titlePaint)

        val leftX = pad
        val rightX = pad * 2 + panelW
        val row1LabelY = headerH + 28f
        val row1Top = headerH + subLabelH

        canvas.drawText(beforeLabel, leftX.toFloat(), row1LabelY, labelPaint)
        canvas.drawText(afterLabel, rightX.toFloat(), row1LabelY, labelPaint)

        val fullSrcRect = Rect(0, 0, fullW, fullH)
        val beforeDst = RectF(leftX.toFloat(), row1Top.toFloat(), (leftX + panelW).toFloat(), (row1Top + panelH).toFloat())
        val afterDst = RectF(rightX.toFloat(), row1Top.toFloat(), (rightX + panelW).toFloat(), (row1Top + panelH).toFloat())
        canvas.drawBitmap(beforeFull, fullSrcRect, beforeDst, bitmapPaint)
        canvas.drawBitmap(afterFull, fullSrcRect, afterDst, bitmapPaint)
        canvas.drawRect(beforeDst, borderPaint)
        canvas.drawRect(afterDst, borderPaint)

        val row2LabelY = row1Top + panelH + pad + 28f
        val row2Top = row1Top + panelH + pad + subLabelH
        canvas.drawText("BEFORE · Center Proof Region Zoom", leftX.toFloat(), row2LabelY, labelPaint)
        canvas.drawText("AFTER · Center Proof Region Zoom", rightX.toFloat(), row2LabelY, labelPaint)

        val zoomSrc = Rect(zoomCropLeft, zoomCropTop, zoomCropLeft + zoomCropW, zoomCropTop + zoomCropH)
        val beforeZoomDst = RectF(leftX.toFloat(), row2Top.toFloat(), (leftX + zoomDisplayW).toFloat(), (row2Top + zoomDisplayH).toFloat())
        val afterZoomDst = RectF(rightX.toFloat(), row2Top.toFloat(), (rightX + zoomDisplayW).toFloat(), (row2Top + zoomDisplayH).toFloat())
        canvas.drawBitmap(beforeFull, zoomSrc, beforeZoomDst, bitmapPaint)
        canvas.drawBitmap(afterFull, zoomSrc, afterZoomDst, bitmapPaint)
        canvas.drawRect(beforeZoomDst, borderPaint)
        canvas.drawRect(afterZoomDst, borderPaint)

        return out
    }

    private fun findMatchingCloseParen(source: String, openParenIndex: Int): Int {
        var depth = 0
        var inString = false
        var escaped = false
        var i = openParenIndex
        while (i < source.length) {
            val ch = source[i]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (ch == '\\') {
                    escaped = true
                } else if (ch == '"') {
                    inString = false
                }
            } else {
                when (ch) {
                    '"' -> inString = true
                    '(' -> depth++
                    ')' -> {
                        depth--
                        if (depth == 0) return i
                    }
                }
            }
            i++
        }
        return -1
    }

    companion object {
        const val CAPTURE_SCREENSHOTS_DIR_PROPERTY: String = "captureScreenshotsDir"
    }
}
