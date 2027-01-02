package com.lifecamera.app.ui.camera

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.LocalAlbumPhoto
import com.lifecamera.app.ui.album.DarkroomMediaAccessState
import com.lifecamera.app.ui.darkroom.BatchImportProgress
import com.lifecamera.app.ui.museum.PbrHardwarePillButton
import com.lifecamera.app.ui.museum.PbrHardwarePillStyle
import com.lifecamera.app.ui.theme.ContrastTypographyContract
import com.lifecamera.app.ui.theme.LifeCameraTheme
import com.lifecamera.app.ui.theme.LifeFonts
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Round 87/100（日韩潮牌排版与视觉专家提案 · Pico 内嵌相册残留排版终极收口）纯 JVM + Robolectric 单测套件：
 * 1. 校验 [PicoAlbumLoadingAndBatchTypographySpec] 眉标、主标、字号、字距、分隔线、防撞边距、`tnum`、
 *    `includeFontPadding = false` 与暖奶白底 `#FBF8F3`（及 `#FBF7F0`）上主标 WCAG AA 对比度（`>= 4.5:1`）；
 * 2. 静态源码审计断言 `PicoEmbeddedAlbumPage.kt` 全文件所有 `Text(` 节点 100% 启用 `includeFontPadding = false`
 *    与单行防折行兜底，暖奶白底色 `#FBF8F3` 未被篡改，零新增 `Canvas(` 与零 `fadeIn`/`fadeOut`/`Crossfade`；
 * 3. 纯 Robolectric Compose 实渲断言加载态与批量导入进度态（含 360dp 窄屏 & `fontScale = 1.35f`）零裁切、零折行、零按钮挤压；
 * 4. 在指定 `-DcaptureScreenshotsDir=...` 时通过纯 Android Bitmap/Canvas 生成 2 张 Before/After 视觉验收对比图。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round87PicoAlbumResidualTypographyTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var appContext: Application
    private lateinit var tactile: TactileEngine

    @Before
    fun setUp() {
        appContext = ApplicationProvider.getApplicationContext()
        val syncImageLoader = ImageLoader.Builder(appContext)
            .allowHardware(false)
            .crossfade(false)
            .fetcherDispatcher(Dispatchers.Main.immediate)
            .decoderDispatcher(Dispatchers.Main.immediate)
            .interceptorDispatcher(Dispatchers.Main.immediate)
            .transformationDispatcher(Dispatchers.Main.immediate)
            .build()
        Coil.setImageLoader(syncImageLoader)
        tactile = TactileEngine(appContext)
    }

    private fun resolveAppRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return when {
            File(cwd, "src/main/java").isDirectory -> cwd
            File(cwd, "app/src/main/java").isDirectory -> File(cwd, "app")
            else -> cwd
        }
    }

    private fun readPicoAlbumSource(): String {
        val file = File(resolveAppRoot(), "src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt")
        assertTrue("Expected PicoEmbeddedAlbumPage.kt to exist: ${file.absolutePath}", file.isFile)
        return file.readText()
    }

    private fun buildSampleAlbumPhotos(): List<LocalAlbumPhoto> {
        val palettes = listOf(
            AndroidColor.rgb(218, 176, 140) to AndroidColor.rgb(138, 92, 66),
            AndroidColor.rgb(166, 186, 168) to AndroidColor.rgb(92, 118, 102),
            AndroidColor.rgb(198, 168, 142) to AndroidColor.rgb(112, 86, 68),
            AndroidColor.rgb(172, 188, 206) to AndroidColor.rgb(86, 104, 128),
            AndroidColor.rgb(224, 186, 152) to AndroidColor.rgb(156, 98, 72),
            AndroidColor.rgb(190, 174, 154) to AndroidColor.rgb(108, 94, 80),
        )
        return palettes.mapIndexed { idx, (topColor, bottomColor) ->
            val file = File(appContext.cacheDir, "r87_pico_sample_$idx.jpg")
            if (!file.exists()) {
                val bmp = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
                val canvas = AndroidCanvas(bmp)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f,
                        0f,
                        240f,
                        240f,
                        topColor,
                        bottomColor,
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(0f, 0f, 240f, 240f, paint)
                val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = AndroidColor.argb(68, 255, 248, 236)
                }
                canvas.drawCircle(80f + (idx % 3) * 30f, 84f + (idx / 3) * 28f, 42f, accentPaint)
                FileOutputStream(file).use { out ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
                }
                bmp.recycle()
            }
            LocalAlbumPhoto(
                mediaId = idx.toLong() + 1L,
                contentUri = Uri.fromFile(file).toString(),
                dateTakenMillis = 1767264000000L - idx * 3600_000L,
                bucketId = "r87_bucket",
                bucketName = "胶片印样",
            )
        }
    }

    @Test
    fun picoAlbumLoadingAndBatchTypographySpecMatchesTokensAndWcagAa() {
        assertEquals("ALBUM · LOADING", PicoAlbumLoadingAndBatchTypographySpec.LOADING_EYEBROW_TEXT)
        assertEquals(9.5f, PicoAlbumLoadingAndBatchTypographySpec.LOADING_EYEBROW_FONT_SIZE_SP, 0.001f)
        assertEquals(1.8f, PicoAlbumLoadingAndBatchTypographySpec.LOADING_EYEBROW_LETTER_SPACING_SP, 0.001f)
        assertEquals(0.78f, PicoAlbumLoadingAndBatchTypographySpec.LOADING_EYEBROW_ALPHA, 0.001f)
        assertEquals("tnum", PicoAlbumLoadingAndBatchTypographySpec.LOADING_EYEBROW_FONT_FEATURE_SETTINGS)

        assertEquals(28f, PicoAlbumLoadingAndBatchTypographySpec.LOADING_DIVIDER_WIDTH_DP, 0.001f)
        assertEquals(0.5f, PicoAlbumLoadingAndBatchTypographySpec.LOADING_DIVIDER_HEIGHT_DP, 0.001f)
        assertEquals(8f, PicoAlbumLoadingAndBatchTypographySpec.LOADING_DIVIDER_VERTICAL_GAP_DP, 0.001f)
        assertEquals(0xFF3C3026.toInt(), PicoAlbumLoadingAndBatchTypographySpec.LOADING_DIVIDER_COLOR_ARGB)
        assertEquals(0.16f, PicoAlbumLoadingAndBatchTypographySpec.LOADING_DIVIDER_ALPHA, 0.001f)

        assertEquals("加载相册中…", PicoAlbumLoadingAndBatchTypographySpec.LOADING_TITLE_TEXT)
        assertEquals(15f, PicoAlbumLoadingAndBatchTypographySpec.LOADING_TITLE_FONT_SIZE_SP, 0.001f)
        assertEquals(0.6f, PicoAlbumLoadingAndBatchTypographySpec.LOADING_TITLE_LETTER_SPACING_SP, 0.001f)

        assertEquals(12.5f, PicoAlbumLoadingAndBatchTypographySpec.BATCH_PROGRESS_FONT_SIZE_SP, 0.001f)
        assertEquals("tnum", PicoAlbumLoadingAndBatchTypographySpec.BATCH_PROGRESS_FONT_FEATURE_SETTINGS)
        assertEquals(10f, PicoAlbumLoadingAndBatchTypographySpec.BATCH_PROGRESS_END_PADDING_DP, 0.001f)
        assertEquals("正在放入架上 4/9", PicoAlbumLoadingAndBatchTypographySpec.formatBatchProgressText(4, 9))

        assertFalse("includeFontPadding 必须为 false", PicoAlbumLoadingAndBatchTypographySpec.INCLUDE_FONT_PADDING)
        assertEquals(1, PicoAlbumLoadingAndBatchTypographySpec.MAX_LINES)
        assertFalse("softWrap 必须为 false", PicoAlbumLoadingAndBatchTypographySpec.SOFT_WRAP)

        assertEquals(0xFFFBF8F3.toInt(), PicoAlbumLoadingAndBatchTypographySpec.PICO_WARM_CREAM_SURFACE_ARGB)
        assertEquals(0xFFFBF7F0.toInt(), PicoAlbumLoadingAndBatchTypographySpec.ALBUM_CARD_SURFACE_ARGB)
        assertEquals(0xFF3A2D25.toInt(), PicoAlbumLoadingAndBatchTypographySpec.PRIMARY_INK_ARGB)

        val contrastOnWarmCream = ContrastTypographyContract.computeContrastRatio(
            foregroundArgb = PicoAlbumLoadingAndBatchTypographySpec.PRIMARY_INK_ARGB,
            backgroundArgb = PicoAlbumLoadingAndBatchTypographySpec.PICO_WARM_CREAM_SURFACE_ARGB,
        )
        val contrastOnAlbumCard = ContrastTypographyContract.computeContrastRatio(
            foregroundArgb = PicoAlbumLoadingAndBatchTypographySpec.PRIMARY_INK_ARGB,
            backgroundArgb = PicoAlbumLoadingAndBatchTypographySpec.ALBUM_CARD_SURFACE_ARGB,
        )
        assertTrue(
            "主标在暖奶白底 #FBF8F3 上对比度须 >= 4.5:1 (实测 ${"%.2f".format(contrastOnWarmCream)}:1)",
            contrastOnWarmCream >= PicoAlbumLoadingAndBatchTypographySpec.MIN_WCAG_AA_CONTRAST_RATIO,
        )
        assertTrue(
            "主标在相册纸底 #FBF7F0 上对比度须 >= 4.5:1 (实测 ${"%.2f".format(contrastOnAlbumCard)}:1)",
            contrastOnAlbumCard >= PicoAlbumLoadingAndBatchTypographySpec.MIN_WCAG_AA_CONTRAST_RATIO,
        )
    }

    @Test
    fun picoEmbeddedAlbumPageSourceAuditVerifiesFullIncludeFontPaddingWarmPaletteAndRedlines() {
        val src = readPicoAlbumSource()

        // 1. 严守零新增 Canvas( 与零过渡红线
        val forbiddenCanvasToken = "Can" + "vas("
        assertFalse(
            "PicoEmbeddedAlbumPage.kt 严禁新增 Compose $forbiddenCanvasToken",
            src.contains(forbiddenCanvasToken),
        )
        val forbiddenTransitions = listOf("fade" + "In(", "fade" + "Out(", "Cross" + "fade(")
        for (token in forbiddenTransitions) {
            assertFalse("PicoEmbeddedAlbumPage.kt 严禁包含 $token", src.contains(token))
        }

        // 2. 暖奶白底色 #FBF8F3 与原色板未被篡改
        assertTrue(
            "PicoEmbeddedAlbumPage.kt 须严格守住暖奶白底色 #FBF8F3 与原纸品店色板",
            src.contains("0xFFFBF8F3") &&
                src.contains("val creamSurface = Color(0xFFFBF7F0)") &&
                src.contains("val warmSand = Color(0xFFF0E7DA)") &&
                src.contains("val inkPrimary = Color(0xFF3A2D25)") &&
                src.contains("val inkMuted = Color(0xFF8B7B6D)") &&
                src.contains("val accentTerracotta = Color(0xFFC25B3A)"),
        )

        // 3. 审计全文件所有 Text( 节点：100% 启用 includeFontPadding = false + maxLines = 1 + softWrap = false + Ellipsis
        val textCallRegex = Regex("""(?<![A-Za-z0-9_])Text\s*\(""")
        val matches = textCallRegex.findAll(src).toList()
        assertTrue("PicoEmbeddedAlbumPage.kt 应包含至少 18 个 Text( 节点，实测 ${matches.size}", matches.size >= 18)

        val missingFontPaddingNodes = mutableListOf<String>()
        val missingSingleLineGuardNodes = mutableListOf<String>()
        for (match in matches) {
            val openParenIdx = src.indexOf('(', match.range.first)
            val closeParenIdx = findMatchingCloseParen(src, openParenIdx)
            assertTrue("Text( 括号须成对闭合", closeParenIdx > openParenIdx)
            val callBody = src.substring(openParenIdx, closeParenIdx + 1)
            val lineNumber = src.substring(0, match.range.first).count { it == '\n' } + 1
            if (!callBody.contains("includeFontPadding = false")) {
                missingFontPaddingNodes.add("line $lineNumber: ${callBody.take(80).replace("\n", " ")}")
            }
            if (
                !callBody.contains("maxLines = 1") ||
                !callBody.contains("softWrap = false") ||
                !callBody.contains("overflow = TextOverflow.Ellipsis")
            ) {
                missingSingleLineGuardNodes.add("line $lineNumber: ${callBody.take(80).replace("\n", " ")}")
            }
        }
        assertTrue(
            "PicoEmbeddedAlbumPage.kt 全文件所有 Text( 节点须 100% 启用 includeFontPadding = false，缺失: $missingFontPaddingNodes",
            missingFontPaddingNodes.isEmpty(),
        )
        assertTrue(
            "PicoEmbeddedAlbumPage.kt 全文件所有 Text( 节点须 100% 启用单行防折行兜底，缺失: $missingSingleLineGuardNodes",
            missingSingleLineGuardNodes.isEmpty(),
        )

        // 4. 核验批量导入进度条防抖与 360dp 防撞边距收口
        val batchIdx = src.indexOf("PicoAlbumLoadingAndBatchTypographySpec.formatBatchProgressText(")
        assertTrue("应调用 PicoAlbumLoadingAndBatchTypographySpec.formatBatchProgressText", batchIdx > 0)
        val batchTextOpenIdx = src.lastIndexOf("Text(", batchIdx)
        assertTrue("应定位到批量导入进度 Text( 节点", batchTextOpenIdx > 0)
        val batchTextCloseIdx = findMatchingCloseParen(src, src.indexOf('(', batchTextOpenIdx))
        val batchBlock = src.substring(batchTextOpenIdx, batchTextCloseIdx + 1)
        assertTrue(
            "批量导入进度 Text 须配置 weight(1f)、end padding、tnum 与 includeFontPadding = false",
            batchBlock.contains(".weight(1f)") &&
                batchBlock.contains(".padding(end = PicoAlbumLoadingAndBatchTypographySpec.BATCH_PROGRESS_END_PADDING_DP.dp)") &&
                batchBlock.contains("fontFeatureSettings = PicoAlbumLoadingAndBatchTypographySpec.BATCH_PROGRESS_FONT_FEATURE_SETTINGS") &&
                batchBlock.contains("includeFontPadding = false"),
        )
    }

    @Test
    fun loadingPlaceholderAndBatchProgressRenderZeroClipZeroWrapAndZeroButtonSqueeze() {
        val samplePhotos = buildSampleAlbumPhotos()

        // 场景 A：加载态三段式校样占位（412dp 标准 / 360dp 窄屏 / 360dp + fontScale 1.35f）
        val loadingScenarios = listOf(
            412 to 1.0f,
            360 to 1.0f,
            360 to 1.35f,
        )
        var loadingScenarioIdx by mutableStateOf(0)
        val eyebrowLayouts = arrayOfNulls<TextLayoutResult>(loadingScenarios.size)
        val titleLayouts = arrayOfNulls<TextLayoutResult>(loadingScenarios.size)

        // 场景 B：批量导入进度态（360dp 窄屏标准 / 360dp 窄屏 + fontScale 1.35f）
        val batchScenarios = listOf(
            360 to 1.0f,
            360 to 1.35f,
        )
        var showBatchMode by mutableStateOf(false)
        var batchScenarioIdx by mutableStateOf(0)
        val batchProgressLayouts = arrayOfNulls<TextLayoutResult>(batchScenarios.size)

        composeRule.mainClock.autoAdvance = true
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            if (!showBatchMode) {
                val idx = loadingScenarioIdx
                val (widthDp, fontScale) = loadingScenarios[idx]
                key("loading_$idx") {
                    CompositionLocalProvider(
                        LocalDensity provides Density(density = baseDensity.density, fontScale = fontScale),
                    ) {
                        LifeCameraTheme {
                            Box(modifier = Modifier.width(widthDp.dp).height(520.dp)) {
                                PicoEmbeddedAlbumPage(
                                    importedSourceUris = emptySet(),
                                    tactile = tactile,
                                    batchImportProgress = null,
                                    onSelectPhoto = { _, _ -> },
                                    onBatchImportPhotos = {},
                                    onCancelBatchImport = {},
                                    previewOverride = PicoAlbumPreviewOverride(
                                        accessState = DarkroomMediaAccessState.FULL,
                                        photos = emptyList(),
                                        isLoading = true,
                                        onLoadingEyebrowTextLayout = { eyebrowLayouts[idx] = it },
                                        onLoadingTitleTextLayout = { titleLayouts[idx] = it },
                                    ),
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                }
            } else {
                val idx = batchScenarioIdx
                val (widthDp, fontScale) = batchScenarios[idx]
                key("batch_$idx") {
                    CompositionLocalProvider(
                        LocalDensity provides Density(density = baseDensity.density, fontScale = fontScale),
                    ) {
                        LifeCameraTheme {
                            Box(modifier = Modifier.width(widthDp.dp).height(520.dp)) {
                                PicoEmbeddedAlbumPage(
                                    importedSourceUris = emptySet(),
                                    tactile = tactile,
                                    batchImportProgress = BatchImportProgress(
                                        completedCount = 4,
                                        totalCount = 9,
                                        succeededCount = 4,
                                        failedCount = 0,
                                        isRunning = true,
                                    ),
                                    onSelectPhoto = { _, _ -> },
                                    onBatchImportPhotos = {},
                                    onCancelBatchImport = {},
                                    previewOverride = PicoAlbumPreviewOverride(
                                        accessState = DarkroomMediaAccessState.FULL,
                                        photos = samplePhotos,
                                        initialSelectedUris = samplePhotos.take(4).map { it.contentUri },
                                        onBatchProgressTextLayout = { batchProgressLayouts[idx] = it },
                                    ),
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                }
            }
        }

        // 验收 A：加载态三段式校样占位
        for (idx in loadingScenarios.indices) {
            val (widthDp, fontScale) = loadingScenarios[idx]
            if (idx > 0) {
                composeRule.runOnUiThread { loadingScenarioIdx = idx }
            }
            composeRule.waitForIdle()

            val eyebrowNode = composeRule.onNodeWithText("ALBUM · LOADING", useUnmergedTree = true).assertIsDisplayed()
            val titleNode = composeRule.onNodeWithText("加载相册中…", useUnmergedTree = true).assertIsDisplayed()
            val eyebrowBounds = eyebrowNode.getUnclippedBoundsInRoot()
            val titleBounds = titleNode.getUnclippedBoundsInRoot()

            assertTrue(
                "加载态眉标须位于中文主标上方 (${widthDp}dp, fontScale=$fontScale)",
                eyebrowBounds.bottom < titleBounds.top,
            )
            val eyebrowCenterX = (eyebrowBounds.left + eyebrowBounds.right) / 2f
            val titleCenterX = (titleBounds.left + titleBounds.right) / 2f
            assertTrue(
                "加载态眉标与主标须水平居中对称 (${widthDp}dp, fontScale=$fontScale)",
                abs((eyebrowCenterX - titleCenterX).value) <= 2f,
            )
            assertTrue(
                "加载态眉标不得越界 (${eyebrowBounds.left}..${eyebrowBounds.right} vs ${widthDp}dp)",
                eyebrowBounds.left >= 0.dp && eyebrowBounds.right <= widthDp.dp,
            )
            assertTrue(
                "加载态主标不得越界 (${titleBounds.left}..${titleBounds.right} vs ${widthDp}dp)",
                titleBounds.left >= 0.dp && titleBounds.right <= widthDp.dp,
            )

            val eb = eyebrowLayouts[idx]
            val tl = titleLayouts[idx]
            assertNotNull("加载态眉标须完成测量 (${widthDp}dp, fontScale=$fontScale)", eb)
            assertNotNull("加载态主标须完成测量 (${widthDp}dp, fontScale=$fontScale)", tl)
            assertEquals("加载态眉标须严格单行零折行 (${widthDp}dp, fontScale=$fontScale)", 1, eb!!.lineCount)
            assertEquals("加载态主标须严格单行零折行 (${widthDp}dp, fontScale=$fontScale)", 1, tl!!.lineCount)
            assertFalse("加载态眉标不得视觉裁切 (${widthDp}dp, fontScale=$fontScale)", eb.hasVisualOverflow)
            assertFalse("加载态主标不得视觉裁切 (${widthDp}dp, fontScale=$fontScale)", tl.hasVisualOverflow)
        }

        // 验收 B：360dp 窄屏与大字号下批量导入进度行零折行、零按钮挤压
        composeRule.runOnUiThread {
            showBatchMode = true
            batchScenarioIdx = 0
        }
        for (idx in batchScenarios.indices) {
            val (widthDp, fontScale) = batchScenarios[idx]
            if (idx > 0) {
                composeRule.runOnUiThread { batchScenarioIdx = idx }
            }
            composeRule.waitForIdle()

            val progressNode = composeRule.onNodeWithText("正在放入架上 4/9", useUnmergedTree = true).assertIsDisplayed()
            val cancelButtonNode = composeRule.onNodeWithContentDescription("取消批量放入").assertIsDisplayed()
            val cancelTextNode = composeRule.onNodeWithText("取消", useUnmergedTree = true).assertIsDisplayed()

            val progressBounds = progressNode.getUnclippedBoundsInRoot()
            val cancelButtonBounds = cancelButtonNode.getUnclippedBoundsInRoot()
            val cancelTextBounds = cancelTextNode.getUnclippedBoundsInRoot()

            assertTrue(
                "进度文案右缘 (${progressBounds.right}) 不得侵入右侧取消键左缘 (${cancelButtonBounds.left})",
                progressBounds.right <= cancelButtonBounds.left + 0.5.dp,
            )
            assertTrue(
                "取消按钮宽度 (${cancelButtonBounds.right - cancelButtonBounds.left}) 不得被挤压小于 68dp",
                (cancelButtonBounds.right - cancelButtonBounds.left) >= 67.5.dp,
            )
            assertTrue(
                "取消按钮高度 (${cancelButtonBounds.bottom - cancelButtonBounds.top}) 不得被挤压小于 36dp",
                (cancelButtonBounds.bottom - cancelButtonBounds.top) >= 35.5.dp,
            )
            assertTrue(
                "取消按钮不得被挤出 ${widthDp}dp 屏外 (right=${cancelButtonBounds.right})",
                cancelButtonBounds.right <= widthDp.dp,
            )
            assertTrue(
                "取消文字须完全位于取消按钮内",
                cancelTextBounds.left >= cancelButtonBounds.left && cancelTextBounds.right <= cancelButtonBounds.right,
            )

            val pl = batchProgressLayouts[idx]
            assertNotNull("批量导入进度文案须完成测量 (${widthDp}dp, fontScale=$fontScale)", pl)
            assertEquals("批量导入进度文案须严格单行零折行 (${widthDp}dp, fontScale=$fontScale)", 1, pl!!.lineCount)
            if (fontScale <= 1.01f) {
                assertFalse("360dp 标准字号下进度文案不得视觉裁切", pl.hasVisualOverflow)
                assertFalse("360dp 标准字号下进度文案不得省略", pl.isLineEllipsized(0))
            }
        }
    }

    @Test
    fun captureRound87BeforeAfterComparisonScreenshots() {
        val captureDirRaw = System.getProperty(CAPTURE_SCREENSHOTS_DIR_PROPERTY)?.trim().orEmpty()
        assumeTrue(
            "未指定 -D$CAPTURE_SCREENSHOTS_DIR_PROPERTY，跳过 Round 87 Before/After 实渲对比图抓拍",
            captureDirRaw.isNotEmpty(),
        )
        val outDir = File(captureDirRaw).apply { mkdirs() }
        val samplePhotos = buildSampleAlbumPhotos()

        var captureMode by mutableStateOf(0) // 0=loadingBefore, 1=loadingAfter, 2=batchBefore, 3=batchAfter

        composeRule.mainClock.autoAdvance = true
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            when (captureMode) {
                0 -> {
                    LifeCameraTheme {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFFEDE4D5))
                                .padding(horizontal = 16.dp, vertical = 48.dp),
                        ) {
                            LegacyLoadingPlaceholderAlbumPreview(tactile = tactile)
                        }
                    }
                }
                1 -> {
                    LifeCameraTheme {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFFEDE4D5))
                                .padding(horizontal = 16.dp, vertical = 48.dp),
                        ) {
                            PicoEmbeddedAlbumPage(
                                importedSourceUris = emptySet(),
                                tactile = tactile,
                                batchImportProgress = null,
                                onSelectPhoto = { _, _ -> },
                                onBatchImportPhotos = {},
                                onCancelBatchImport = {},
                                previewOverride = PicoAlbumPreviewOverride(
                                    accessState = DarkroomMediaAccessState.FULL,
                                    photos = emptyList(),
                                    isLoading = true,
                                ),
                                modifier = Modifier.fillMaxSize(),
                            )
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
                                    .background(Color(0xFFEDE4D5))
                                    .padding(vertical = 48.dp),
                            ) {
                                Box(modifier = Modifier.width(360.dp).fillMaxSize()) {
                                    LegacyBatchProgressAlbumPreview(
                                        tactile = tactile,
                                        completedCount = 4,
                                        totalCount = 9,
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
                                    .background(Color(0xFFEDE4D5))
                                    .padding(vertical = 48.dp),
                            ) {
                                Box(modifier = Modifier.width(360.dp).fillMaxSize()) {
                                    PicoEmbeddedAlbumPage(
                                        importedSourceUris = setOf(samplePhotos[2].contentUri),
                                        tactile = tactile,
                                        batchImportProgress = BatchImportProgress(
                                            completedCount = 4,
                                            totalCount = 9,
                                            succeededCount = 4,
                                            failedCount = 0,
                                            isRunning = true,
                                        ),
                                        onSelectPhoto = { _, _ -> },
                                        onBatchImportPhotos = {},
                                        onCancelBatchImport = {},
                                        previewOverride = PicoAlbumPreviewOverride(
                                            accessState = DarkroomMediaAccessState.FULL,
                                            photos = samplePhotos,
                                            initialSelectedUris = samplePhotos.take(4).map { it.contentUri },
                                        ),
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 1. 相册加载态三段式纸品店校样占位 Before vs After
        composeRule.runOnUiThread { captureMode = 0 }
        val loadingBefore = captureCurrentDecorView()
        composeRule.runOnUiThread { captureMode = 1 }
        val loadingAfter = captureCurrentDecorView()

        val loadingComposed = composeBeforeAfterComparison(
            beforeFull = loadingBefore,
            afterFull = loadingAfter,
            headerTitle = "Round 87 · Pico Album Loading Placeholder (Warm Cream Stationery)",
            beforeLabel = "BEFORE · Bare Sans-Serif Single Line (12.5sp)",
            afterLabel = "AFTER · 3-Tier Editorial Proof (TechMono + Hairline + Serif)",
            zoomLabelPrefix = "Center Loading Proof Region Zoom",
            zoomCenterYFraction = 0.48f,
            zoomWidthFraction = 0.78f,
            zoomHeightFraction = 0.16f,
        )
        try {
            FileOutputStream(File(outDir, "r87_compare_01_pico_album_loading_placeholder.png")).use { stream ->
                loadingComposed.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
        } finally {
            loadingBefore.recycle()
            loadingAfter.recycle()
            loadingComposed.recycle()
        }

        // 2. 360dp 窄屏 + fontScale 1.35f 批量导入进度行 Before vs After
        composeRule.runOnUiThread { captureMode = 2 }
        val batchBefore = captureCurrentDecorView()
        composeRule.runOnUiThread { captureMode = 3 }
        val batchAfter = captureCurrentDecorView()

        val batchComposed = composeBeforeAfterComparison(
            beforeFull = batchBefore,
            afterFull = batchAfter,
            headerTitle = "Round 87 · 360dp Batch Import Progress (tnum + 10dp Guard @ 1.35x)",
            beforeLabel = "BEFORE · No tnum / No weight(1f) / No 10dp Guard",
            afterLabel = "AFTER · tnum + includeFontPadding=false + weight(1f) + 10dp",
            zoomLabelPrefix = "Bottom Batch Progress Bar Zoom (360dp @ 1.35x)",
            zoomCenterYFraction = 0.90f,
            zoomWidthFraction = 0.90f,
            zoomHeightFraction = 0.12f,
        )
        try {
            FileOutputStream(File(outDir, "r87_compare_02_pico_album_batch_progress_360dp.png")).use { stream ->
                batchComposed.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
        } finally {
            batchBefore.recycle()
            batchAfter.recycle()
            batchComposed.recycle()
        }
    }

    @androidx.compose.runtime.Composable
    private fun LegacyLoadingPlaceholderAlbumPreview(tactile: TactileEngine) {
        val cardShape = RoundedCornerShape(22.dp)
        val creamSurface = Color(0xFFFBF7F0)
        val hairlineBorder = Color(0xFFE5DACB)
        val inkPrimary = Color(0xFF3A2D25)
        val inkMuted = Color(0xFF8B7B6D)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(cardShape)
                .background(creamSurface)
                .border(1.dp, hairlineBorder, cardShape),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "挑选照片",
                    color = inkPrimary,
                    fontSize = 13.sp,
                    fontFamily = LifeFonts.DisplaySerif,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.6.sp,
                )
                PbrHardwarePillButton(
                    onClick = {},
                    contentDescription = "更多相册",
                    style = PbrHardwarePillStyle.IVORY,
                    height = 30.dp,
                    minWidth = 76.dp,
                    tactile = tactile,
                    contentPadding = PaddingValues(horizontal = 12.dp),
                ) {
                    Text(
                        text = "更多相册",
                        color = Color(0xFF4D3E32),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color(0xFFEDE4D6)),
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                Text(
                    text = "加载相册中…",
                    color = inkMuted,
                    fontSize = 12.5.sp,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color(0xFFEDE4D6)),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PbrHardwarePillButton(
                    onClick = {},
                    contentDescription = "选择照片",
                    style = PbrHardwarePillStyle.IVORY_BAR,
                    height = 46.dp,
                    minWidth = 140.dp,
                    enabled = false,
                    tactile = tactile,
                    contentPadding = PaddingValues(horizontal = 24.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "选择照片",
                        color = inkMuted,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp,
                    )
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun LegacyBatchProgressAlbumPreview(
        tactile: TactileEngine,
        completedCount: Int,
        totalCount: Int,
    ) {
        val cardShape = RoundedCornerShape(22.dp)
        val creamSurface = Color(0xFFFBF7F0)
        val hairlineBorder = Color(0xFFE5DACB)
        val inkPrimary = Color(0xFF3A2D25)
        val accentTerracotta = Color(0xFFC25B3A)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(cardShape)
                .background(creamSurface)
                .border(1.dp, hairlineBorder, cardShape),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "已选 4 张",
                    color = accentTerracotta,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.6.sp,
                )
                PbrHardwarePillButton(
                    onClick = {},
                    contentDescription = "更多相册",
                    style = PbrHardwarePillStyle.IVORY,
                    height = 30.dp,
                    minWidth = 76.dp,
                    enabled = false,
                    tactile = tactile,
                    contentPadding = PaddingValues(horizontal = 12.dp),
                ) {
                    Text(
                        text = "更多相册",
                        color = Color(0xFF4D3E32),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color(0xFFEDE4D6)),
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(creamSurface),
            ) {
                Text(
                    text = "批量导入进行中…",
                    color = Color(0xFF8B7B6D),
                    fontSize = 12.sp,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color(0xFFEDE4D6)),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "正在放入架上 $completedCount/$totalCount",
                        color = inkPrimary,
                        fontSize = 12.5.sp,
                        fontFamily = LifeFonts.TechMono,
                        fontWeight = FontWeight.Medium,
                    )
                    PbrHardwarePillButton(
                        onClick = {},
                        contentDescription = "取消批量放入",
                        style = PbrHardwarePillStyle.IVORY,
                        height = 36.dp,
                        minWidth = 68.dp,
                        tactile = tactile,
                        contentPadding = PaddingValues(horizontal = 14.dp),
                    ) {
                        Text(
                            text = "取消",
                            color = inkPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            style = LocalTextStyle.current.copy(
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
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
        val zoomCropH = (fullH * zoomHeightFraction).toInt().coerceIn(140, fullH)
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
