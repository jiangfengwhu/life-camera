package com.lifecamera.app.ui.camera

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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifecamera.app.ui.theme.ContrastTypographyContract
import com.lifecamera.app.ui.theme.LifeCameraTheme
import java.io.File
import java.io.FileOutputStream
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
 * Round 91/100（日韩潮牌排版与视觉专家提案 · 相机兜底卡暖黑曜石三段式编辑部校样）纯 JVM + Robolectric 单测套件：
 * 1. 校验 [CameraFallbackEditorialSpec] 三态（`DENIED` / `PERMANENTLY_DENIED` / `UNAVAILABLE`）眉标、字号、字距、
 *    `tnum`、`includeFontPadding = false` 与暖黑曜石卡面 / 暖象牙主按钮 / 暖黑曜石次按钮的 WCAG AA 对比度（`>= 4.5:1`）；
 * 2. 静态源码审计断言 `DualFormCameraHost.kt` 中冷蓝灰孤岛色值已清零，全文件所有 `Text(` 节点 100% 启用
 *    `includeFontPadding = false`，零新增 `Canvas(`，零 `fadeIn`/`fadeOut`/`Crossfade`；
 * 3. 纯 Robolectric Compose 实渲断言 412dp 标准屏与 360dp 窄屏 + `fontScale = 1.35f` 下三态兜底卡零裁切、零按钮挤压；
 * 4. 在指定 `-DcaptureScreenshotsDir=...` 时通过纯 Android Bitmap/Canvas 生成 2 张 Before/After 视觉验收对比图。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round91CameraFallbackEditorialTypographyTest {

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

    private fun readDualFormCameraHostSource(): String {
        val file = File(resolveAppRoot(), "src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt")
        assertTrue("Expected DualFormCameraHost.kt to exist: ${file.absolutePath}", file.isFile)
        return file.readText()
    }

    @Test
    fun cameraFallbackEditorialSpecMatchesTokensAndWcagAa() {
        // 1. 三态状态映射与眉标文案
        assertEquals(
            CameraFallbackEditorialState.DENIED,
            CameraFallbackEditorialSpec.resolveState(PermissionUiState.RATIONALE_NEEDED),
        )
        assertEquals(
            CameraFallbackEditorialState.DENIED,
            CameraFallbackEditorialSpec.resolveState(PermissionUiState.PARTIAL_VISUAL),
        )
        assertEquals(
            CameraFallbackEditorialState.PERMANENTLY_DENIED,
            CameraFallbackEditorialSpec.resolveState(PermissionUiState.PERMANENTLY_DENIED),
        )
        assertEquals(
            CameraFallbackEditorialState.UNAVAILABLE,
            CameraFallbackEditorialSpec.resolveState(PermissionUiState.GRANTED),
        )

        assertEquals(
            "CAMERA ACCESS · REQUIRED",
            CameraFallbackEditorialSpec.eyebrowFor(CameraFallbackEditorialState.DENIED),
        )
        assertEquals(
            "CAMERA ACCESS · SETTINGS",
            CameraFallbackEditorialSpec.eyebrowFor(CameraFallbackEditorialState.PERMANENTLY_DENIED),
        )
        assertEquals(
            "OPTICAL BAY · UNAVAILABLE",
            CameraFallbackEditorialSpec.eyebrowFor(CameraFallbackEditorialState.UNAVAILABLE),
        )
        assertEquals(
            "OPTICAL BAY · UNAVAILABLE",
            CameraFallbackEditorialSpec.eyebrowFor(PermissionUiState.GRANTED),
        )

        // 2. 排版字号、字距、行高、tnum、分隔线与 includeFontPadding = false
        assertEquals(9f, CameraFallbackEditorialSpec.EYEBROW_FONT_SIZE_SP, 0.001f)
        assertEquals(1.8f, CameraFallbackEditorialSpec.EYEBROW_LETTER_SPACING_SP, 0.001f)
        assertEquals("tnum", CameraFallbackEditorialSpec.EYEBROW_FONT_FEATURE_SETTINGS)
        assertEquals(1, CameraFallbackEditorialSpec.EYEBROW_MAX_LINES)

        assertEquals(28f, CameraFallbackEditorialSpec.DIVIDER_WIDTH_DP, 0.001f)
        assertEquals(0.5f, CameraFallbackEditorialSpec.DIVIDER_HEIGHT_DP, 0.001f)
        assertEquals(8f, CameraFallbackEditorialSpec.DIVIDER_VERTICAL_GAP_DP, 0.001f)
        assertEquals(0xFFDFD0BC.toInt(), CameraFallbackEditorialSpec.DIVIDER_COLOR_ARGB)
        assertEquals(0.18f, CameraFallbackEditorialSpec.DIVIDER_ALPHA, 0.001f)

        assertEquals(14.5f, CameraFallbackEditorialSpec.TITLE_FONT_SIZE_SP, 0.001f)
        assertEquals(0.6f, CameraFallbackEditorialSpec.TITLE_LETTER_SPACING_SP, 0.001f)
        assertEquals(2, CameraFallbackEditorialSpec.TITLE_MAX_LINES)

        assertEquals(11.5f, CameraFallbackEditorialSpec.BODY_FONT_SIZE_SP, 0.001f)
        assertEquals(17f, CameraFallbackEditorialSpec.BODY_LINE_HEIGHT_SP, 0.001f)
        assertEquals(3, CameraFallbackEditorialSpec.BODY_MAX_LINES)

        assertFalse("includeFontPadding 必须为 false", CameraFallbackEditorialSpec.INCLUDE_FONT_PADDING)
        assertEquals(1, CameraFallbackEditorialSpec.BUTTON_MAX_LINES)
        assertFalse("按钮文案 softWrap 必须为 false", CameraFallbackEditorialSpec.BUTTON_SOFT_WRAP)

        // 3. 暖黑曜石色板与 0.6dp 方向性微倒角
        assertEquals(0xFF161310.toInt(), CameraFallbackEditorialSpec.OUTER_BACKGROUND_ARGB)
        assertEquals(0xFF1E1A16.toInt(), CameraFallbackEditorialSpec.CARD_SURFACE_ARGB)
        assertEquals(0.6f, CameraFallbackEditorialSpec.MICRO_BEVEL_WIDTH_DP, 0.001f)
        assertEquals(0xFFF3E9DC.toInt(), CameraFallbackEditorialSpec.CARD_BEVEL_TOP_ARGB)
        assertEquals(0.22f, CameraFallbackEditorialSpec.CARD_BEVEL_TOP_ALPHA, 0.001f)
        assertEquals(0xFF0A0806.toInt(), CameraFallbackEditorialSpec.CARD_BEVEL_BOTTOM_ARGB)
        assertEquals(0.56f, CameraFallbackEditorialSpec.CARD_BEVEL_BOTTOM_ALPHA, 0.001f)

        assertEquals(0xFFF5ECE0.toInt(), CameraFallbackEditorialSpec.PRIMARY_CTA_BG_ARGB)
        assertEquals(0xFF1C1612.toInt(), CameraFallbackEditorialSpec.PRIMARY_CTA_TEXT_ARGB)
        assertEquals(0xFF26201B.toInt(), CameraFallbackEditorialSpec.SECONDARY_CTA_BG_ARGB)
        assertEquals(0xFFE7DCD0.toInt(), CameraFallbackEditorialSpec.SECONDARY_CTA_TEXT_ARGB)

        // 4. WCAG AA（>= 4.5:1）全色对对比度校验
        val eyebrowContrast = ContrastTypographyContract.computeContrastRatio(
            foregroundArgb = CameraFallbackEditorialSpec.EYEBROW_COLOR_ARGB,
            backgroundArgb = CameraFallbackEditorialSpec.CARD_SURFACE_ARGB,
        )
        val titleContrast = ContrastTypographyContract.computeContrastRatio(
            foregroundArgb = CameraFallbackEditorialSpec.TITLE_COLOR_ARGB,
            backgroundArgb = CameraFallbackEditorialSpec.CARD_SURFACE_ARGB,
        )
        val bodyContrast = ContrastTypographyContract.computeContrastRatio(
            foregroundArgb = CameraFallbackEditorialSpec.BODY_COLOR_ARGB,
            backgroundArgb = CameraFallbackEditorialSpec.CARD_SURFACE_ARGB,
        )
        val primaryCtaContrast = ContrastTypographyContract.computeContrastRatio(
            foregroundArgb = CameraFallbackEditorialSpec.PRIMARY_CTA_TEXT_ARGB,
            backgroundArgb = CameraFallbackEditorialSpec.PRIMARY_CTA_BG_ARGB,
        )
        val secondaryCtaContrast = ContrastTypographyContract.computeContrastRatio(
            foregroundArgb = CameraFallbackEditorialSpec.SECONDARY_CTA_TEXT_ARGB,
            backgroundArgb = CameraFallbackEditorialSpec.SECONDARY_CTA_BG_ARGB,
        )

        val minRatio = CameraFallbackEditorialSpec.MIN_WCAG_AA_CONTRAST_RATIO
        assertTrue("顶眉标在暖黑曜石卡面上对比度须 >= 4.5:1 (实测 ${"%.2f".format(eyebrowContrast)}:1)", eyebrowContrast >= minRatio)
        assertTrue("中文主标在暖黑曜石卡面上对比度须 >= 4.5:1 (实测 ${"%.2f".format(titleContrast)}:1)", titleContrast >= minRatio)
        assertTrue("中文正文在暖黑曜石卡面上对比度须 >= 4.5:1 (实测 ${"%.2f".format(bodyContrast)}:1)", bodyContrast >= minRatio)
        assertTrue("暖象牙主按钮对比度须 >= 4.5:1 (实测 ${"%.2f".format(primaryCtaContrast)}:1)", primaryCtaContrast >= minRatio)
        assertTrue("暖黑曜石次按钮对比度须 >= 4.5:1 (实测 ${"%.2f".format(secondaryCtaContrast)}:1)", secondaryCtaContrast >= minRatio)
    }

    @Test
    fun dualFormCameraHostSourceAuditVerifiesColdIslandClearedIncludeFontPaddingAndRedlines() {
        val src = readDualFormCameraHostSource()

        // 1. 冷蓝灰孤岛硬编码色值彻底清零
        val forbiddenColdHexes = listOf(
            "0xFFF3F5FA",
            "0xFF9399AA",
            "0xFFF2F4FA",
            "0xFF0C0D12",
            "0xFFD6DCEB",
            "0xFFE6EAF5",
        )
        for (hex in forbiddenColdHexes) {
            assertFalse(
                "DualFormCameraHost.kt 中冷蓝灰孤岛色值 $hex 必须清零",
                src.contains(hex, ignoreCase = true),
            )
        }

        // 2. 零 fadeIn / fadeOut / Crossfade 过渡调用
        val forbiddenTransitions = listOf("fade" + "In(", "fade" + "Out(", "Cross" + "fade(")
        for (token in forbiddenTransitions) {
            assertFalse("DualFormCameraHost.kt 严禁包含 $token", src.contains(token))
        }

        // 3. 零新增 Compose Canvas(（维持历史基线 7 处，且 SharedViewfinderFallback 内严格为 0）
        val canvasRegex = Regex("""(?<![A-Za-z0-9_])Canvas\s*\(""")
        val canvasMatches = canvasRegex.findAll(src).toList()
        assertEquals(
            "DualFormCameraHost.kt 严禁新增 Compose Canvas(（历史基线为 7 处，实测 ${canvasMatches.size}）",
            7,
            canvasMatches.size,
        )
        val fallbackStart = src.indexOf("private fun SharedViewfinderFallback(")
        val fallbackEnd = src.indexOf("internal object DualFormMorphChoreography")
        assertTrue("应定位到 SharedViewfinderFallback 实现体", fallbackStart > 0 && fallbackEnd > fallbackStart)
        val fallbackBody = src.substring(fallbackStart, fallbackEnd)
        assertEquals(
            "SharedViewfinderFallback 内严禁使用 Compose Canvas(",
            0,
            canvasRegex.findAll(fallbackBody).count(),
        )

        // 4. 全文件所有 Text( 节点 100% 启用 includeFontPadding = false
        val textCallRegex = Regex("""(?<![A-Za-z0-9_])Text\s*\(""")
        val textMatches = textCallRegex.findAll(src).toList()
        assertTrue(
            "DualFormCameraHost.kt 应包含至少 10 个 Text( 节点，实测 ${textMatches.size}",
            textMatches.size >= 10,
        )

        val missingFontPaddingNodes = mutableListOf<String>()
        for (match in textMatches) {
            val openParenIdx = src.indexOf('(', match.range.first)
            val closeParenIdx = findMatchingCloseParen(src, openParenIdx)
            assertTrue("Text( 括号须成对闭合", closeParenIdx > openParenIdx)
            val callBody = src.substring(openParenIdx, closeParenIdx + 1)
            val lineNumber = src.substring(0, match.range.first).count { it == '\n' } + 1
            if (!callBody.contains("includeFontPadding = false")) {
                missingFontPaddingNodes.add("line $lineNumber: ${callBody.take(80).replace("\n", " ")}")
            }
        }
        assertTrue(
            "DualFormCameraHost.kt 全文件所有 Text( 节点须 100% 启用 includeFontPadding = false，缺失: $missingFontPaddingNodes",
            missingFontPaddingNodes.isEmpty(),
        )
    }

    @Test
    fun sharedViewfinderFallbackRendersAllThreeStatesZeroClipAndZeroButtonSqueeze() {
        data class Scenario(
            val widthDp: Int,
            val heightDp: Int,
            val fontScale: Float,
            val state: PermissionUiState,
            val expectedEyebrow: String,
            val expectedTitle: String,
            val expectedPrimaryCta: String,
            val expectSecondaryCta: Boolean,
        )

        val copy = DualCameraResilienceContract.PermissionRecoveryCopy
        val scenarios = listOf(
            Scenario(
                widthDp = 412,
                heightDp = 440,
                fontScale = 1.0f,
                state = PermissionUiState.RATIONALE_NEEDED,
                expectedEyebrow = "CAMERA ACCESS · REQUIRED",
                expectedTitle = copy.CAMERA_RATIONALE_TITLE,
                expectedPrimaryCta = copy.CAMERA_RATIONALE_CTA,
                expectSecondaryCta = true,
            ),
            Scenario(
                widthDp = 360,
                heightDp = 440,
                fontScale = 1.35f,
                state = PermissionUiState.RATIONALE_NEEDED,
                expectedEyebrow = "CAMERA ACCESS · REQUIRED",
                expectedTitle = copy.CAMERA_RATIONALE_TITLE,
                expectedPrimaryCta = copy.CAMERA_RATIONALE_CTA,
                expectSecondaryCta = true,
            ),
            Scenario(
                widthDp = 360,
                heightDp = 440,
                fontScale = 1.35f,
                state = PermissionUiState.PERMANENTLY_DENIED,
                expectedEyebrow = "CAMERA ACCESS · SETTINGS",
                expectedTitle = copy.CAMERA_PERMANENTLY_DENIED_TITLE,
                expectedPrimaryCta = copy.CAMERA_PERMANENTLY_DENIED_CTA,
                expectSecondaryCta = true,
            ),
            Scenario(
                widthDp = 360,
                heightDp = 440,
                fontScale = 1.35f,
                state = PermissionUiState.GRANTED,
                expectedEyebrow = "OPTICAL BAY · UNAVAILABLE",
                expectedTitle = copy.CAMERA_UNAVAILABLE_TITLE,
                expectedPrimaryCta = copy.CAMERA_FALLBACK_GALLERY_CTA,
                expectSecondaryCta = false,
            ),
        )

        var scenarioIdx by mutableStateOf(0)
        val eyebrowLayouts = arrayOfNulls<TextLayoutResult>(scenarios.size)
        val titleLayouts = arrayOfNulls<TextLayoutResult>(scenarios.size)
        val bodyLayouts = arrayOfNulls<TextLayoutResult>(scenarios.size)
        val primaryCtaLayouts = arrayOfNulls<TextLayoutResult>(scenarios.size)
        val secondaryCtaLayouts = arrayOfNulls<TextLayoutResult>(scenarios.size)

        composeRule.mainClock.autoAdvance = true
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            val idx = scenarioIdx
            val s = scenarios[idx]
            key("fallback_scenario_$idx") {
                CompositionLocalProvider(
                    LocalDensity provides Density(density = baseDensity.density, fontScale = s.fontScale),
                ) {
                    LifeCameraTheme {
                        Box(modifier = Modifier.width(s.widthDp.dp).height(s.heightDp.dp)) {
                            SharedViewfinderFallbackForTest(
                                permissionUiState = s.state,
                                onEyebrowTextLayout = { eyebrowLayouts[idx] = it },
                                onTitleTextLayout = { titleLayouts[idx] = it },
                                onBodyTextLayout = { bodyLayouts[idx] = it },
                                onPrimaryCtaTextLayout = { primaryCtaLayouts[idx] = it },
                                onSecondaryCtaTextLayout = { secondaryCtaLayouts[idx] = it },
                            )
                        }
                    }
                }
            }
        }

        for (idx in scenarios.indices) {
            val s = scenarios[idx]
            if (idx > 0) {
                composeRule.runOnUiThread { scenarioIdx = idx }
            }
            composeRule.waitForIdle()

            val eyebrowNode = composeRule.onNodeWithText(s.expectedEyebrow, useUnmergedTree = true).assertIsDisplayed()
            val titleNode = composeRule.onNodeWithText(s.expectedTitle, useUnmergedTree = true).assertIsDisplayed()
            val primaryBtnNode = composeRule.onNodeWithContentDescription(s.expectedPrimaryCta).assertIsDisplayed()
            val primaryTextNode = composeRule.onNodeWithText(s.expectedPrimaryCta, useUnmergedTree = true).assertIsDisplayed()

            val eyebrowBounds = eyebrowNode.getUnclippedBoundsInRoot()
            val titleBounds = titleNode.getUnclippedBoundsInRoot()
            val primaryBtnBounds = primaryBtnNode.getUnclippedBoundsInRoot()
            val primaryTextBounds = primaryTextNode.getUnclippedBoundsInRoot()

            assertTrue(
                "顶眉标须位于中文主标上方 (${s.widthDp}dp, fontScale=${s.fontScale}, state=${s.state})",
                eyebrowBounds.bottom < titleBounds.top,
            )
            assertTrue(
                "中文主标须位于主按钮上方 (${s.widthDp}dp, fontScale=${s.fontScale}, state=${s.state})",
                titleBounds.bottom < primaryBtnBounds.top,
            )
            assertTrue(
                "顶眉标不得越界 (${eyebrowBounds.left}..${eyebrowBounds.right} vs ${s.widthDp}dp)",
                eyebrowBounds.left >= 0.dp && eyebrowBounds.right <= s.widthDp.dp,
            )
            assertTrue(
                "主按钮不得越界 (${primaryBtnBounds.left}..${primaryBtnBounds.right} vs ${s.widthDp}dp)",
                primaryBtnBounds.left >= 0.dp && primaryBtnBounds.right <= s.widthDp.dp,
            )
            assertTrue(
                "主按钮高度不得被挤压小于 32dp (实测 ${primaryBtnBounds.bottom - primaryBtnBounds.top})",
                (primaryBtnBounds.bottom - primaryBtnBounds.top) >= 32.dp,
            )
            assertTrue(
                "主按钮文案须完整位于按钮胶囊内部",
                primaryTextBounds.left >= primaryBtnBounds.left && primaryTextBounds.right <= primaryBtnBounds.right,
            )

            val eb = eyebrowLayouts[idx]
            val tl = titleLayouts[idx]
            val bd = bodyLayouts[idx]
            val pCta = primaryCtaLayouts[idx]
            assertNotNull("顶眉标须完成测量", eb)
            assertNotNull("中文主标须完成测量", tl)
            assertNotNull("中文正文须完成测量", bd)
            assertNotNull("主按钮文案须完成测量", pCta)

            assertEquals("顶眉标须严格单行零折行", 1, eb!!.lineCount)
            assertFalse("顶眉标不得视觉裁切 (${s.widthDp}dp, fontScale=${s.fontScale})", eb.hasVisualOverflow)
            assertTrue("中文主标行数须 <= 2", tl!!.lineCount <= 2)
            assertFalse("中文主标不得视觉裁切 (${s.widthDp}dp, fontScale=${s.fontScale})", tl.hasVisualOverflow)
            assertTrue("中文正文行数须 <= 3", bd!!.lineCount <= 3)
            assertFalse("中文正文不得视觉裁切 (${s.widthDp}dp, fontScale=${s.fontScale})", bd.hasVisualOverflow)
            assertEquals("主按钮文案须严格单行零折行", 1, pCta!!.lineCount)
            assertFalse("主按钮文案不得视觉裁切 (${s.widthDp}dp, fontScale=${s.fontScale})", pCta.hasVisualOverflow)

            if (s.expectSecondaryCta) {
                val secondaryBtnNode = composeRule
                    .onNodeWithContentDescription(copy.CAMERA_FALLBACK_GALLERY_CTA)
                    .assertIsDisplayed()
                val secondaryTextNode = composeRule
                    .onNodeWithText(copy.CAMERA_FALLBACK_GALLERY_CTA, useUnmergedTree = true)
                    .assertIsDisplayed()
                val secondaryBtnBounds = secondaryBtnNode.getUnclippedBoundsInRoot()
                val secondaryTextBounds = secondaryTextNode.getUnclippedBoundsInRoot()

                assertTrue(
                    "次按钮须位于主按钮下方 (${s.widthDp}dp, fontScale=${s.fontScale})",
                    primaryBtnBounds.bottom < secondaryBtnBounds.top,
                )
                assertTrue(
                    "次按钮不得越界 (${secondaryBtnBounds.left}..${secondaryBtnBounds.right} vs ${s.widthDp}dp)",
                    secondaryBtnBounds.left >= 0.dp && secondaryBtnBounds.right <= s.widthDp.dp,
                )
                assertTrue(
                    "次按钮高度不得被挤压小于 26dp (实测 ${secondaryBtnBounds.bottom - secondaryBtnBounds.top})",
                    (secondaryBtnBounds.bottom - secondaryBtnBounds.top) >= 26.dp,
                )
                assertTrue(
                    "次按钮文案须完整位于按钮胶囊内部",
                    secondaryTextBounds.left >= secondaryBtnBounds.left &&
                        secondaryTextBounds.right <= secondaryBtnBounds.right,
                )
                val sCta = secondaryCtaLayouts[idx]
                assertNotNull("次按钮文案须完成测量", sCta)
                assertEquals("次按钮文案须严格单行零折行", 1, sCta!!.lineCount)
                assertFalse("次按钮文案不得视觉裁切 (${s.widthDp}dp, fontScale=${s.fontScale})", sCta.hasVisualOverflow)
            }
        }
    }

    @Test
    fun captureRound91BeforeAfterComparisonScreenshots() {
        val captureDirRaw = System.getProperty(CAPTURE_SCREENSHOTS_DIR_PROPERTY)?.trim().orEmpty()
        assumeTrue(
            "未指定 -D$CAPTURE_SCREENSHOTS_DIR_PROPERTY，跳过 Round 91 Before/After 实渲对比图抓拍",
            captureDirRaw.isNotEmpty(),
        )
        val outDir = File(captureDirRaw).apply { mkdirs() }

        // 0=rationaleBefore, 1=rationaleAfter, 2=unavailable360Before, 3=unavailable360After
        var captureMode by mutableStateOf(0)

        composeRule.mainClock.autoAdvance = true
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            when (captureMode) {
                0 -> {
                    LifeCameraTheme {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFF1A1715))
                                .padding(horizontal = 24.dp, vertical = 140.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(22.dp)),
                            ) {
                                LegacyColdBlueGrayFallbackPreview(
                                    permissionUiState = PermissionUiState.RATIONALE_NEEDED,
                                )
                            }
                        }
                    }
                }
                1 -> {
                    LifeCameraTheme {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFF1A1715))
                                .padding(horizontal = 24.dp, vertical = 140.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(22.dp)),
                            ) {
                                SharedViewfinderFallbackForTest(
                                    permissionUiState = PermissionUiState.RATIONALE_NEEDED,
                                )
                            }
                        }
                    }
                }
                2 -> {
                    CompositionLocalProvider(
                        LocalDensity provides Density(density = baseDensity.density, fontScale = 1.35f),
                    ) {
                        LifeCameraTheme {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color(0xFF1A1715))
                                    .padding(vertical = 140.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(360.dp)
                                        .fillMaxSize()
                                        .padding(horizontal = 16.dp)
                                        .clip(RoundedCornerShape(22.dp)),
                                ) {
                                    LegacyColdBlueGrayFallbackPreview(
                                        permissionUiState = PermissionUiState.GRANTED,
                                    )
                                }
                            }
                        }
                    }
                }
                else -> {
                    CompositionLocalProvider(
                        LocalDensity provides Density(density = baseDensity.density, fontScale = 1.35f),
                    ) {
                        LifeCameraTheme {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color(0xFF1A1715))
                                    .padding(vertical = 140.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(360.dp)
                                        .fillMaxSize()
                                        .padding(horizontal = 16.dp)
                                        .clip(RoundedCornerShape(22.dp)),
                                ) {
                                    SharedViewfinderFallbackForTest(
                                        permissionUiState = PermissionUiState.GRANTED,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 1. 相机权限引导态：冷蓝灰旧卡 vs 暖黑曜石三段式编辑部新卡
        composeRule.runOnUiThread { captureMode = 0 }
        val rationaleBefore = captureCurrentDecorView()
        composeRule.runOnUiThread { captureMode = 1 }
        val rationaleAfter = captureCurrentDecorView()

        val rationaleComposed = composeBeforeAfterComparison(
            beforeFull = rationaleBefore,
            afterFull = rationaleAfter,
            headerTitle = "Round 91 · Camera Fallback Card (Warm Obsidian 3-Tier Editorial)",
            beforeLabel = "BEFORE · Cold Blue-Gray Island (#010102 / #9399AA)",
            afterLabel = "AFTER · Warm Obsidian Proof (#1E1A16 + TechMono + Serif)",
            zoomLabelPrefix = "Fallback Card Center Detail Zoom",
            zoomCenterYFraction = 0.50f,
            zoomWidthFraction = 0.86f,
            zoomHeightFraction = 0.34f,
        )
        try {
            FileOutputStream(File(outDir, "r91_compare_01_camera_fallback_rationale.png")).use { stream ->
                rationaleComposed.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
        } finally {
            rationaleBefore.recycle()
            rationaleAfter.recycle()
            rationaleComposed.recycle()
        }

        // 2. 360dp 窄屏 + 1.35x 字体镜头不可用态：Before vs After
        composeRule.runOnUiThread { captureMode = 2 }
        val unavailableBefore = captureCurrentDecorView()
        composeRule.runOnUiThread { captureMode = 3 }
        val unavailableAfter = captureCurrentDecorView()

        val unavailableComposed = composeBeforeAfterComparison(
            beforeFull = unavailableBefore,
            afterFull = unavailableAfter,
            headerTitle = "Round 91 · Camera Unavailable 360dp @ 1.35x FontScale",
            beforeLabel = "BEFORE · Cold Blue-Gray (360dp @ 1.35x)",
            afterLabel = "AFTER · Warm Obsidian + includeFontPadding=false (360dp @ 1.35x)",
            zoomLabelPrefix = "Unavailable Card Detail Zoom (360dp @ 1.35x)",
            zoomCenterYFraction = 0.50f,
            zoomWidthFraction = 0.84f,
            zoomHeightFraction = 0.34f,
        )
        try {
            FileOutputStream(File(outDir, "r91_compare_02_camera_fallback_unavailable_360dp.png")).use { stream ->
                unavailableComposed.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
        } finally {
            unavailableBefore.recycle()
            unavailableAfter.recycle()
            unavailableComposed.recycle()
        }
    }

    @Composable
    private fun LegacyColdBlueGrayFallbackPreview(
        permissionUiState: PermissionUiState,
    ) {
        val isPermanentlyDenied = permissionUiState == PermissionUiState.PERMANENTLY_DENIED
        val isCameraUnavailable = permissionUiState == PermissionUiState.GRANTED
        val cardShape = RoundedCornerShape(16.dp)
        val pillShape = RoundedCornerShape(999.dp)
        val legacyBorder = Color(0xFFE6EAF5).copy(alpha = 0.22f)
        val copy = DualCameraResilienceContract.PermissionRecoveryCopy

        val title = when {
            isCameraUnavailable -> copy.CAMERA_UNAVAILABLE_TITLE
            isPermanentlyDenied -> copy.CAMERA_PERMANENTLY_DENIED_TITLE
            else -> copy.CAMERA_RATIONALE_TITLE
        }
        val body = when {
            isCameraUnavailable -> copy.CAMERA_UNAVAILABLE_BODY
            isPermanentlyDenied -> copy.CAMERA_PERMANENTLY_DENIED_BODY
            else -> copy.CAMERA_RATIONALE_BODY
        }
        val primaryCta = when {
            isCameraUnavailable -> copy.CAMERA_FALLBACK_GALLERY_CTA
            isPermanentlyDenied -> copy.CAMERA_PERMANENTLY_DENIED_CTA
            else -> copy.CAMERA_RATIONALE_CTA
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(Color(DualCameraResilienceContract.GALLERY_CARD_BG_HEX))
                .padding(12.dp),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(Color(DualCameraResilienceContract.GALLERY_CARD_BG_HEX))
                    .border(DualCameraResilienceContract.GALLERY_CARD_BORDER_DP.dp, legacyBorder, cardShape)
                    .padding(horizontal = 16.dp, vertical = 18.dp),
            ) {
                Text(
                    text = title,
                    color = Color(0xFFF3F5FA),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    letterSpacing = 0.3.sp,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = body,
                    color = Color(0xFF9399AA),
                    fontWeight = FontWeight.Normal,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(14.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(pillShape)
                        .background(Color(0xFFF2F4FA))
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = primaryCta,
                        color = Color(DualCameraResilienceContract.GALLERY_CARD_BG_HEX),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.2.sp,
                    )
                }
                if (!isCameraUnavailable) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(pillShape)
                            .background(Color(0xFF0C0D12))
                            .border(DualCameraResilienceContract.GALLERY_CARD_BORDER_DP.dp, legacyBorder, pillShape)
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = copy.CAMERA_FALLBACK_GALLERY_CTA,
                            color = Color(0xFFD6DCEB),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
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
        zoomLabelPrefix: String,
        zoomCenterYFraction: Float,
        zoomWidthFraction: Float,
        zoomHeightFraction: Float,
    ): Bitmap {
        val fullW = beforeFull.width
        val fullH = beforeFull.height

        val panelW = 540
        val panelH = (fullH * (panelW.toFloat() / fullW.toFloat())).toInt().coerceAtLeast(1)

        val zoomCropW = (fullW * zoomWidthFraction).toInt().coerceIn(200, fullW)
        val zoomCropH = (fullH * zoomHeightFraction).toInt().coerceIn(180, fullH)
        val zoomCropLeft = ((fullW - zoomCropW) / 2).coerceAtLeast(0)
        val zoomCropTop = ((fullH * zoomCenterYFraction) - zoomCropH / 2f).toInt().coerceIn(0, fullH - zoomCropH)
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
            textSize = 26f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(88, 74, 61)
            textSize = 18f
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
        canvas.drawText("BEFORE · $zoomLabelPrefix", leftX.toFloat(), row2LabelY, labelPaint)
        canvas.drawText("AFTER · $zoomLabelPrefix", rightX.toFloat(), row2LabelY, labelPaint)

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
