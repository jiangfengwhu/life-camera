package com.lifecamera.app.ui.museum

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import com.lifecamera.app.R
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.ui.accessibility.ReducedMotionAdaptationSpec
import com.lifecamera.app.ui.theme.ContrastTypographyContract
import com.lifecamera.app.ui.theme.LifeCameraTheme
import com.lifecamera.app.ui.theme.LifeFonts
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
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

/**
 * Round 100/100 终极收官压轴审计与实渲测试套件（零 python3 / PIL）：
 * 1. 校验纯 Kotlin 契约 [HomeGalleryEditorialFinishContract] 的字号、字距、`tnum`、`includeFontPadding = false`、
 *    单行省略与 WCAG 2.1 AA 对比度（`>= 4.5:1`）；
 * 2. 百轮终极全站静态排版门禁审计：
 *    - `MuseumGalleryScreen.kt` 全文件 100% `Text(` 节点启用 `includeFontPadding = false`；
 *    - `MuseumGalleryScreen.kt` 及整个 `ui/museum/` 目录下 `by animate(Float|Dp|Color|Int|Offset)AsState` 严格为 `0` 处；
 *    - 全站 6 大核心主界面零冷蓝灰旧孤岛色值、零 `fadeIn(`/`fadeOut(`/`Crossfade(`；
 *    - 全仓 PBR 资产总包体 `< 1.5 MB`；
 * 3. Robolectric Native Graphics 实渲断言（`360dp @ 1.35×`）：
 *    - 首页共享刊头状态铭牌与右侧操作区保留 `>= 8.dp` 呼吸防撞间距、严格单行零折行零撞车；
 *    - 底部首用引导铭牌（`"轻点明信片，翻到背面写信留声"`）严格单行、光学居中、零裁切；
 *    - 撤销删除胶囊与低磁盘预警胶囊同步单行/基线无回归；
 * 4. 在传入 `-DcaptureScreenshotsDir=<dir>` 时用纯 Android Bitmap/Canvas 输出 2 张 Before/After 对比图。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w360dp-h780dp-480dpi",
    application = Application::class,
)
class Round100GrandFinaleEditorialAuditTest {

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
        PostcardFlipGuidePrefs.resetForTests(appContext)
        PostcardRackSharedState.rackYawDegrees = 0f
        PostcardRackSharedState.rackScrollOffsetPx = 0f
        PostcardRackSharedState.clearPullOut()
        SerendipityDrawState.resetForTests()
    }

    private fun resolveAppRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            val candidate = File(dir, "app/src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt")
            if (candidate.isFile) return File(dir, "app")
            val direct = File(dir, "src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt")
            if (direct.isFile) return dir
            dir = dir.parentFile ?: return dir
        }
        return File(".").absoluteFile
    }

    private fun readSource(relativePath: String): String {
        val file = File(resolveAppRoot(), relativePath)
        assertTrue("应存在源码文件: ${file.absolutePath}", file.isFile)
        return file.readText()
    }

    private fun createSamplePhotoFile(name: String): String {
        val photoFile = File(appContext.cacheDir, name)
        if (!photoFile.exists()) {
            val bmp = Bitmap.createBitmap(160, 224, Bitmap.Config.ARGB_8888)
            AndroidCanvas(bmp).drawColor(AndroidColor.rgb(184, 152, 122))
            FileOutputStream(photoFile).use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            bmp.recycle()
        }
        return photoFile.absolutePath
    }

    private fun extractTextLayout(text: String): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        val node = composeRule.onNodeWithText(text, useUnmergedTree = true)
            .assertIsDisplayed()
            .fetchSemanticsNode()
        val action = node.config[SemanticsActions.GetTextLayoutResult].action
        assertNotNull("节点「$text」须支持 GetTextLayoutResult 测量查询", action)
        val ok = action!!.invoke(layouts)
        assertTrue("节点「$text」应返回 TextLayoutResult", ok && layouts.isNotEmpty())
        return layouts.first()
    }

    @Test
    fun homeGalleryEditorialFinishContractMeetsTypographyAndWcagAaStandards() {
        val c = HomeGalleryEditorialFinishContract
        assertEquals("tnum", c.TABULAR_NUMERALS_FEATURE)
        assertFalse("includeFontPadding 必须为 false", c.INCLUDE_FONT_PADDING)
        assertEquals(1, c.SINGLE_LINE_MAX_LINES)
        assertFalse("单行节点必须关闭 softWrap", c.SINGLE_LINE_SOFT_WRAP)
        assertEquals(TextOverflow.Ellipsis, c.SINGLE_LINE_OVERFLOW)
        assertTrue("顶栏左右防撞间距须 >= 8.dp", c.HEADER_COLLISION_GAP_DP >= 8f)

        assertEquals("轻点明信片，翻到背面写信留声", c.GUIDE_PLAQUE_TEXT)
        assertEquals(11f, c.GUIDE_PLAQUE_FONT_SIZE_SP, 0.0001f)
        assertEquals(0.4f, c.GUIDE_PLAQUE_LETTER_SPACING_SP, 0.0001f)
        assertTrue("底部引导铭牌水平内边距须充足", c.GUIDE_PLAQUE_HORIZONTAL_PADDING_DP >= 14f)
        assertTrue("底部引导铭牌外侧安全边距须充足", c.GUIDE_PLAQUE_OUTER_HORIZONTAL_MARGIN_DP >= 16f)

        assertEquals(11.5f, c.HEADER_STATUS_FONT_SIZE_SP, 0.0001f)
        assertEquals(0.3f, c.HEADER_STATUS_LETTER_SPACING_SP, 0.0001f)

        val guideContrast = c.guidePlaqueContrastRatio()
        val headerContrast = c.headerStatusContrastRatio()
        assertEquals(
            ContrastTypographyContract.computeContrastRatio(
                c.GUIDE_PLAQUE_TEXT_ARGB,
                c.GUIDE_PLAQUE_SURFACE_REF_ARGB,
            ),
            guideContrast,
            0.0001,
        )
        assertEquals(
            ContrastTypographyContract.computeContrastRatio(
                c.HEADER_STATUS_TEXT_ARGB,
                c.HEADER_STATUS_SURFACE_REF_ARGB,
            ),
            headerContrast,
            0.0001,
        )
        assertTrue(
            "底部引导铭牌文字与底色对比度 (${"%.2f".format(guideContrast)}:1) 须满足 WCAG 2.1 AA (>= 4.5:1)",
            guideContrast >= c.MIN_WCAG_AA_CONTRAST_RATIO &&
                c.meetsWcagAa(c.GUIDE_PLAQUE_TEXT_ARGB, c.GUIDE_PLAQUE_SURFACE_REF_ARGB),
        )
        assertTrue(
            "顶栏状态铭牌文字与底色对比度 (${"%.2f".format(headerContrast)}:1) 须满足 WCAG 2.1 AA (>= 4.5:1)",
            headerContrast >= c.MIN_WCAG_AA_CONTRAST_RATIO &&
                c.meetsWcagAa(c.HEADER_STATUS_TEXT_ARGB, c.HEADER_STATUS_SURFACE_REF_ARGB),
        )
    }

    @Test
    fun round100GrandFinaleStaticAuditAcrossCoreScreensAndAssetBudget() {
        val appRoot = resolveAppRoot()
        val gallerySrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt")

        // 1. 校验 MuseumGalleryScreen.kt 全文件 100% Text( 节点启用 includeFontPadding = false
        val textCallRegex = Regex("""(?<![A-Za-z0-9_])Text\s*\(""")
        val textMatches = textCallRegex.findAll(gallerySrc).toList()
        assertTrue("MuseumGalleryScreen.kt 应包含至少 9 个 Text( 节点，实测 ${textMatches.size}", textMatches.size >= 9)

        // 识别同文件中已验证 includeFontPadding = false 的样式变量与 Spec 字段
        assertFalse(GalleryEditorialHeaderSpec.EYEBROW_INCLUDE_FONT_PADDING)
        assertFalse(GalleryEditorialHeaderSpec.TITLE_INCLUDE_FONT_PADDING)
        assertFalse(GalleryObsidianCapsuleSpec.INCLUDE_FONT_PADDING)
        assertFalse(HomeGalleryEditorialFinishContract.INCLUDE_FONT_PADDING)

        val reusableStyleVars = mutableSetOf<String>()
        val styleVarRegex = Regex("""val\s+([A-Za-z_][A-Za-z0-9_]*)\s*=\s*remember\s*\{""")
        for (m in styleVarRegex.findAll(gallerySrc)) {
            val varName = m.groupValues[1]
            val windowEnd = (m.range.last + 280).coerceAtMost(gallerySrc.length)
            val snippet = gallerySrc.substring(m.range.first, windowEnd)
            if (
                snippet.contains("PlatformTextStyle(includeFontPadding = false)") ||
                snippet.contains("PlatformTextStyle(includeFontPadding = spec.INCLUDE_FONT_PADDING)")
            ) {
                reusableStyleVars.add(varName)
            }
        }

        val missingFontPaddingNodes = mutableListOf<String>()
        for (match in textMatches) {
            val openParenIdx = gallerySrc.indexOf('(', match.range.first)
            val closeParenIdx = findMatchingCloseParen(gallerySrc, openParenIdx)
            assertTrue("Text( 括号须成对闭合", closeParenIdx > openParenIdx)
            val callBody = gallerySrc.substring(openParenIdx, closeParenIdx + 1)
            val hasDirect = callBody.contains("includeFontPadding = false") ||
                callBody.contains("includeFontPadding = headerSpec.EYEBROW_INCLUDE_FONT_PADDING") ||
                callBody.contains("includeFontPadding = headerSpec.TITLE_INCLUDE_FONT_PADDING") ||
                callBody.contains("includeFontPadding = finishContract.INCLUDE_FONT_PADDING")
            val hasReusableStyle = reusableStyleVars.any { styleVar ->
                Regex("""style\s*=\s*$styleVar\b""").containsMatchIn(callBody)
            }
            if (!hasDirect && !hasReusableStyle) {
                val lineNumber = gallerySrc.substring(0, match.range.first).count { it == '\n' } + 1
                missingFontPaddingNodes.add("line $lineNumber: ${callBody.take(90).replace("\n", " ")}")
            }
        }
        assertTrue(
            "MuseumGalleryScreen.kt 全文件所有 Text( 节点须 100% 启用 includeFontPadding = false，缺失: $missingFontPaddingNodes",
            missingFontPaddingNodes.isEmpty(),
        )

        // 2. 校验 MuseumGalleryScreen.kt 及整个 ui/museum/ 目录下组合期 by animate*AsState 严格为 0 处
        val animateDelegateRegex = Regex("""by\s+animate(?:Float|Dp|Color|Int|Offset)AsState\s*\(""")
        val museumDir = File(appRoot, "src/main/java/com/lifecamera/app/ui/museum")
        val museumKtFiles = museumDir.listFiles { f -> f.isFile && f.extension == "kt" }.orEmpty()
        assertTrue("ui/museum 目录应包含源码文件", museumKtFiles.isNotEmpty())
        val delegateViolations = mutableListOf<String>()
        for (ktFile in museumKtFiles) {
            val content = ktFile.readText()
            val hits = animateDelegateRegex.findAll(content).count()
            if (hits > 0) {
                delegateViolations.add("${ktFile.name}=$hits")
            }
        }
        assertTrue(
            "ui/museum/ 全目录组合期 by animate(Float|Dp|Color|Int|Offset)AsState 须严格为 0 处，发现: $delegateViolations",
            delegateViolations.isEmpty(),
        )

        // 3. 校验 MuseumGalleryScreen.kt 零 Compose Canvas(
        val forbiddenCanvas = "Can" + "vas("
        assertFalse("MuseumGalleryScreen.kt 严禁新增 Compose $forbiddenCanvas", gallerySrc.contains(forbiddenCanvas))

        // 4. 百轮终极全站 6 大核心主界面静态门禁扫描：零冷蓝灰旧孤岛色值、零禁用转场
        val coreScreenPaths = listOf(
            "src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
            "src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt",
            "src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt",
            "src/main/java/com/lifecamera/app/ui/journal/PaperToolTray.kt",
            "src/main/java/com/lifecamera/app/ui/journal/PaperJournalCanvasOverlay.kt",
        )
        val bannedColdBlueGrayColors = listOf(
            "0xFFF3F5FA",
            "0xFF9399AA",
            "0xFFF2F4FA",
            "0xFF0C0D12",
            "0xFFD6DCEB",
            "0xFFE6EAF5",
        )
        val bannedTransitions = listOf("fade" + "In(", "fade" + "Out(", "Cross" + "fade(")

        for (relPath in coreScreenPaths) {
            val src = readSource(relPath)
            for (hex in bannedColdBlueGrayColors) {
                assertFalse(
                    "$relPath 严禁残留冷蓝灰旧孤岛色值 $hex",
                    src.contains(hex, ignoreCase = true),
                )
            }
            for (transition in bannedTransitions) {
                assertFalse(
                    "$relPath 严禁使用禁用转场 $transition",
                    src.contains(transition),
                )
            }
        }

        // 5. 全仓 PBR 资产包体严格小于 1.5 MB（0 KB 新增 PBR）
        val drawableDir = File(appRoot, "src/main/res/drawable-nodpi")
        val totalPbrBytes = drawableDir
            .listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() }
            ?: 0L
        assertTrue(
            "全仓 PBR 资产总包体 (${totalPbrBytes / 1024} KB) 须严格小于 1.5 MB",
            totalPbrBytes in 1L until (1536L * 1024L),
        )
    }

    @Test
    fun homeHeaderAndBottomGuidePlaqueRenderSingleLineZeroClipZeroCollisionAt360dp135x() {
        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        val photo1 = createSamplePhotoFile("r100_p1.jpg")
        val records = listOf(
            MemoryRecord(
                id = "r100-1",
                photoPath = photo1,
                note = "海风与胶片颗粒",
                location = "镰仓",
                timestampMillis = 1767264000000L,
                voiceMemoPath = null,
            ),
        )
        val longStatusText = "第 1 面 · 共 128 张 · 全部珍藏回忆"
        var scene by mutableStateOf(0)

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(
                    density = baseDensity.density,
                    fontScale = 1.35f,
                ),
            ) {
                LifeCameraTheme {
                    when (scene) {
                        0 -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color(0xFFF4EDE2)),
                            ) {
                                PostcardRackEditorialHeader(
                                    statusCapsuleText = longStatusText,
                                    statusBarTopDp = 12.dp,
                                    onStatusCapsuleClick = {},
                                    reducedMotion = true,
                                    trailingAction = {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.semantics {
                                                contentDescription = "右侧操作区"
                                            },
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(38.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(0xFFE7DDD0)),
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .size(38.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(0xFFE7DDD0)),
                                            )
                                        }
                                    },
                                    modifier = Modifier.align(Alignment.TopStart),
                                )
                            }
                        }
                        1 -> {
                            MuseumGalleryScreen(
                                memories = records,
                                currentIndex = 0,
                                onCurrentIndexChange = {},
                                dimAmount = 0f,
                                tactile = tactile,
                                onSelectExhibit = {},
                                onTriggerPullDownCamera = {},
                                onPullDownDragDelta = {},
                                onPullDownDragEnd = {},
                                onTriggerPullUpAlbum = {},
                                onPullUpDragDelta = {},
                                onPullUpDragEnd = {},
                                motionPolicy = instantPolicy,
                            )
                        }
                        else -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color(0xFFF4EDE2)),
                            ) {
                                GalleryUndoDeletionCapsule(
                                    onUndo = {},
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .padding(top = 80.dp, start = 20.dp, end = 20.dp),
                                )
                                MuseumStorageGuardCapsuleHost(
                                    message = "可用空间不足 200 MB",
                                    onDismiss = {},
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(bottom = 52.dp, start = 20.dp, end = 20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Scene 0: 360dp @ 1.35× 顶栏状态铭牌 + 右侧双圆钮防撞与单行防折行校验
        composeRule.waitForIdle()
        val eyebrowLayout = extractTextLayout(GalleryEditorialHeaderSpec.EYEBROW_TEXT)
        val titleLayout = extractTextLayout(GalleryEditorialHeaderSpec.TITLE_TEXT)
        val statusLayout = extractTextLayout(longStatusText)
        assertEquals("360dp @ 1.35× 下眉标须严格单行", 1, eyebrowLayout.lineCount)
        assertEquals("360dp @ 1.35× 下主标题须严格单行", 1, titleLayout.lineCount)
        assertEquals("360dp @ 1.35× 下超长状态铭牌须严格单行防折行", 1, statusLayout.lineCount)
        assertTrue(
            "360dp @ 1.35× 下状态铭牌单行高度须完整落入容器内（lineBottom=${statusLayout.getLineBottom(0)}, height=${statusLayout.size.height}）",
            statusLayout.getLineBottom(0) <= statusLayout.size.height + 1f,
        )
        assertTrue("360dp @ 1.35× 下超长状态铭牌应优雅省略而非折行撑高", statusLayout.isLineEllipsized(0))

        val statusBounds = composeRule.onNodeWithText(longStatusText, useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val trailingBounds = composeRule.onNodeWithContentDescription("右侧操作区")
            .getUnclippedBoundsInRoot()
        assertTrue(
            "360dp @ 1.35× 下顶栏左侧状态铭牌右缘(${statusBounds.right})与右侧操作区左缘(${trailingBounds.left})须保留 >= 8.dp 呼吸防撞间距",
            trailingBounds.left - statusBounds.right >= 7.5.dp,
        )

        // Scene 1: 360dp @ 1.35× 首页底部首用引导铭牌单行、光学居中、零裁切
        composeRule.runOnUiThread { scene = 1 }
        composeRule.waitForIdle()
        val guideText = HomeGalleryEditorialFinishContract.GUIDE_PLAQUE_TEXT
        val guideLayout = extractTextLayout(guideText)
        assertEquals("360dp @ 1.35× 下底部引导铭牌须严格单行", 1, guideLayout.lineCount)
        assertFalse("360dp @ 1.35× 下底部引导铭牌不得垂直溢出", guideLayout.didOverflowHeight)
        assertFalse("360dp @ 1.35× 下底部引导铭牌不得被省略号截断", guideLayout.isLineEllipsized(0))
        val guideLineWidth = guideLayout.getLineRight(0) - guideLayout.getLineLeft(0)
        assertTrue(
            "360dp @ 1.35× 下底部引导铭牌单行渲染须完整落入容器内（lineWidth=$guideLineWidth, width=${guideLayout.size.width}）",
            guideLineWidth <= guideLayout.size.width + 2f &&
                guideLayout.getLineBottom(0) <= guideLayout.size.height + 2f,
        )

        val guideBounds = composeRule.onNodeWithText(guideText, useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val centerX = (guideBounds.left.value + guideBounds.right.value) / 2f
        assertTrue(
            "底部引导铭牌须水平居中于 360dp 屏幕（实测中心=${"%.1f".format(centerX)}dp）",
            abs(centerX - 180f) <= 4f,
        )
        assertTrue(
            "底部引导铭牌不得超出 360dp 屏幕左右边界（left=${guideBounds.left}, right=${guideBounds.right}）",
            guideBounds.left >= 0.dp && guideBounds.right <= 360.dp,
        )

        // Scene 2: 360dp @ 1.35× 撤销删除胶囊与低磁盘预警胶囊同步核验
        composeRule.runOnUiThread { scene = 2 }
        composeRule.waitForIdle()
        val removedLayout = extractTextLayout("已移除")
        val undoLayout = extractTextLayout("撤回")
        val storageLayout = extractTextLayout("可用空间不足 200 MB")
        assertEquals(1, removedLayout.lineCount)
        assertEquals(1, undoLayout.lineCount)
        assertEquals(1, storageLayout.lineCount)
        assertFalse(removedLayout.didOverflowHeight)
        assertFalse(undoLayout.didOverflowHeight)
        assertFalse(storageLayout.didOverflowHeight)
    }

    @Test
    fun captureRound100BeforeAfterComparisonScreenshots() {
        val captureDirRaw = System.getProperty(CAPTURE_SCREENSHOTS_DIR_PROPERTY)?.trim().orEmpty()
        assumeTrue(
            "未指定 -D$CAPTURE_SCREENSHOTS_DIR_PROPERTY，跳过 Round 100 Before/After 实渲对比图抓拍",
            captureDirRaw.isNotEmpty(),
        )
        val outDir = File(captureDirRaw).apply { mkdirs() }
        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        val photo1 = createSamplePhotoFile("r100_shot_p1.jpg")
        val records = listOf(
            MemoryRecord(
                id = "r100-shot-1",
                photoPath = photo1,
                note = "黄昏海岸线",
                location = "镰仓",
                timestampMillis = 1767264000000L,
                voiceMemoPath = null,
            ),
        )
        val crowdedStatusText = "第 1 面 · 共 128 张 · 珍藏回忆"
        var sceneMode by mutableStateOf(0)

        composeRule.mainClock.autoAdvance = true
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(
                    density = baseDensity.density,
                    fontScale = 1.35f,
                ),
            ) {
                LifeCameraTheme {
                    when (sceneMode) {
                        0 -> LegacyBottomGuidePlaquePreview()
                        1 -> MuseumGalleryScreen(
                            memories = records,
                            currentIndex = 0,
                            onCurrentIndexChange = {},
                            dimAmount = 0f,
                            tactile = tactile,
                            onSelectExhibit = {},
                            onTriggerPullDownCamera = {},
                            onPullDownDragDelta = {},
                            onPullDownDragEnd = {},
                            onTriggerPullUpAlbum = {},
                            onPullUpDragDelta = {},
                            onPullUpDragEnd = {},
                            motionPolicy = instantPolicy,
                        )
                        2 -> LegacyOverlappingHeaderPreview(statusCapsuleText = crowdedStatusText)
                        else -> Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFFF4EDE2)),
                        ) {
                            PostcardRackEditorialHeader(
                                statusCapsuleText = crowdedStatusText,
                                statusBarTopDp = 12.dp,
                                onStatusCapsuleClick = {},
                                reducedMotion = true,
                                trailingAction = {
                                    SampleHeaderTrailingButtons()
                                },
                                modifier = Modifier.align(Alignment.TopStart),
                            )
                        }
                    }
                }
            }
        }

        // 1. 首页底部首用引导铭牌 360dp @ 1.35× Before vs After
        composeRule.runOnUiThread { sceneMode = 0 }
        val guideBefore = captureCurrentDecorView()
        composeRule.runOnUiThread { sceneMode = 1 }
        val guideAfter = captureCurrentDecorView()
        val guideComposed = composeBeforeAfterComparison(
            beforeFull = guideBefore,
            afterFull = guideAfter,
            headerTitle = "Round 100 · Home First-Use Guide Plaque (360dp @ 1.35x)",
            beforeLabel = "BEFORE · Default FontPadding + Unbounded Wrap",
            afterLabel = "AFTER · includeFontPadding=false + SingleLine Ellipsis",
            zoomTopRatio = 0.80f,
            zoomBottomRatio = 0.99f,
        )
        try {
            FileOutputStream(File(outDir, "r100_compare_01_home_guide_plaque_360dp_135x.png")).use { stream ->
                guideComposed.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
        } finally {
            guideBefore.recycle()
            guideAfter.recycle()
            guideComposed.recycle()
        }

        // 2. 首页共享刊头状态铭牌 360dp @ 1.35× 防撞与等宽防折行 Before vs After
        composeRule.runOnUiThread { sceneMode = 2 }
        val headerBefore = captureCurrentDecorView()
        composeRule.runOnUiThread { sceneMode = 3 }
        val headerAfter = captureCurrentDecorView()
        val headerComposed = composeBeforeAfterComparison(
            beforeFull = headerBefore,
            afterFull = headerAfter,
            headerTitle = "Round 100 · Editorial Header Status Plaque (360dp @ 1.35x)",
            beforeLabel = "BEFORE · Overlay Box + Unbounded Status Wrap",
            afterLabel = "AFTER · >= 8dp Anti-Collision Row + SingleLine tnum",
            zoomTopRatio = 0.0f,
            zoomBottomRatio = 0.24f,
        )
        try {
            FileOutputStream(File(outDir, "r100_compare_02_home_header_capsule_360dp_135x.png")).use { stream ->
                headerComposed.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
        } finally {
            headerBefore.recycle()
            headerAfter.recycle()
            headerComposed.recycle()
        }
    }

    @Composable
    private fun SampleHeaderTrailingButtons() {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(2) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFE7DDD0))
                        .border(0.75.dp, Color(0xFFBFA98F), CircleShape),
                )
            }
        }
    }

    @Composable
    private fun LegacyBottomGuidePlaquePreview() {
        val guideSpec = HomeGuidePlaqueMaterialSpec
        val flipGuideShape = RoundedCornerShape(guideSpec.CORNER_RADIUS_DP.dp)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFFF4EDE2)),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 46.dp, start = 24.dp, end = 24.dp)
                    .shadow(
                        elevation = guideSpec.SHADOW_ELEVATION_DP.dp,
                        shape = flipGuideShape,
                        ambientColor = Color(0xFF3E2D1D).copy(alpha = 0.16f),
                        spotColor = Color(guideSpec.SHADOW_SPOT_ARGB).copy(alpha = guideSpec.SHADOW_SPOT_ALPHA),
                    )
                    .clip(flipGuideShape)
                    .background(Color(0xFFF4ECE0).copy(alpha = 0.72f))
                    .border(0.75.dp, Color(0xFFD6C7B2), flipGuideShape),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.pbr_badge_brushed_plaque),
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    alpha = guideSpec.PBR_TEXTURE_ALPHA,
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer {
                            scaleX = guideSpec.PBR_BLEED_SCALE_X
                            scaleY = guideSpec.PBR_BLEED_SCALE_Y
                        },
                )
                // 还原 Round 100 前：缺少 includeFontPadding = false 与单行防折行约束
                Text(
                    text = "轻点明信片，翻到背面写信留声",
                    color = Color(guideSpec.TEXT_INK_ARGB).copy(alpha = guideSpec.TEXT_INK_ALPHA),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Normal,
                    letterSpacing = 0.4.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }
        }
    }

    @Composable
    private fun LegacyOverlappingHeaderPreview(statusCapsuleText: String) {
        val headerSpec = GalleryEditorialHeaderSpec
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFFF4EDE2)),
        ) {
            // 还原 Round 100 前：Box 叠加无防撞间距且 statusCapsuleText 无 maxLines = 1 / softWrap = false
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .padding(top = 26.dp, start = 22.dp, end = 22.dp),
            ) {
                Column(
                    horizontalAlignment = Alignment.Start,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth(),
                ) {
                    Text(
                        text = headerSpec.EYEBROW_TEXT,
                        color = Color(headerSpec.EYEBROW_COLOR_ARGB).copy(alpha = headerSpec.EYEBROW_ALPHA),
                        fontSize = headerSpec.EYEBROW_FONT_SIZE_SP.sp,
                        fontFamily = headerSpec.EYEBROW_FONT_FAMILY,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = headerSpec.EYEBROW_LETTER_SPACING_SP.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(headerSpec.EYEBROW_TO_TITLE_GAP_DP.dp))
                    Text(
                        text = headerSpec.TITLE_TEXT,
                        color = Color(headerSpec.TITLE_COLOR_ARGB),
                        fontSize = headerSpec.TITLE_FONT_SIZE_SP.sp,
                        lineHeight = 35.sp,
                        fontFamily = LifeFonts.DisplaySerif,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(headerSpec.TITLE_TO_CAPSULE_GAP_DP.dp))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.height(31.dp),
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.pbr_badge_brushed_plaque),
                            contentDescription = null,
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier.matchParentSize(),
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 15.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = statusCapsuleText,
                                color = Color(0xFF241C16),
                                fontSize = 11.5.sp,
                                fontFamily = LifeFonts.TechMono,
                                fontWeight = FontWeight.Medium,
                                letterSpacing = 0.3.sp,
                                style = TextStyle(
                                    fontFeatureSettings = "tnum",
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                ),
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 14.dp),
                ) {
                    SampleHeaderTrailingButtons()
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
        zoomTopRatio: Float,
        zoomBottomRatio: Float,
    ): Bitmap {
        val fullW = beforeFull.width
        val fullH = beforeFull.height

        val panelW = 520
        val panelH = (fullH * (panelW.toFloat() / fullW.toFloat())).toInt().coerceAtLeast(1)

        val zoomTop = (fullH * zoomTopRatio).toInt().coerceIn(0, fullH - 1)
        val zoomBottom = (fullH * zoomBottomRatio).toInt().coerceIn(zoomTop + 1, fullH)
        val zoomCropH = (zoomBottom - zoomTop).coerceAtLeast(1)
        val zoomDisplayW = panelW
        val zoomDisplayH = (zoomCropH * (zoomDisplayW.toFloat() / fullW.toFloat())).toInt().coerceAtLeast(1)

        val pad = 28
        val headerH = 72
        val subLabelH = 42
        val outW = pad * 3 + panelW * 2
        val outH = headerH + subLabelH + zoomDisplayH + pad + subLabelH + panelH + pad

        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(out)
        canvas.drawColor(AndroidColor.rgb(245, 239, 228))

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(36, 28, 22)
            textSize = 26f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(88, 74, 61)
            textSize = 19f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(212, 200, 184)
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        canvas.drawText(headerTitle, pad.toFloat(), 46f, titlePaint)

        val leftX = pad
        val rightX = pad * 2 + panelW

        // Row 1: Zoomed detail region (top for immediate visual inspection)
        val row1LabelY = headerH + 26f
        val row1Top = headerH + subLabelH
        canvas.drawText(beforeLabel, leftX.toFloat(), row1LabelY, labelPaint)
        canvas.drawText(afterLabel, rightX.toFloat(), row1LabelY, labelPaint)

        val zoomSrc = Rect(0, zoomTop, fullW, zoomBottom)
        val beforeZoomDst = RectF(leftX.toFloat(), row1Top.toFloat(), (leftX + zoomDisplayW).toFloat(), (row1Top + zoomDisplayH).toFloat())
        val afterZoomDst = RectF(rightX.toFloat(), row1Top.toFloat(), (rightX + zoomDisplayW).toFloat(), (row1Top + zoomDisplayH).toFloat())
        canvas.drawBitmap(beforeFull, zoomSrc, beforeZoomDst, bitmapPaint)
        canvas.drawBitmap(afterFull, zoomSrc, afterZoomDst, bitmapPaint)
        canvas.drawRect(beforeZoomDst, borderPaint)
        canvas.drawRect(afterZoomDst, borderPaint)

        // Row 2: Full 360dp @ 1.35x viewport context
        val row2LabelY = row1Top + zoomDisplayH + pad + 26f
        val row2Top = row1Top + zoomDisplayH + pad + subLabelH
        canvas.drawText("BEFORE · Full 360dp @ 1.35x Context", leftX.toFloat(), row2LabelY, labelPaint)
        canvas.drawText("AFTER · Full 360dp @ 1.35x Context", rightX.toFloat(), row2LabelY, labelPaint)

        val fullSrc = Rect(0, 0, fullW, fullH)
        val beforeFullDst = RectF(leftX.toFloat(), row2Top.toFloat(), (leftX + panelW).toFloat(), (row2Top + panelH).toFloat())
        val afterFullDst = RectF(rightX.toFloat(), row2Top.toFloat(), (rightX + panelW).toFloat(), (row2Top + panelH).toFloat())
        canvas.drawBitmap(beforeFull, fullSrc, beforeFullDst, bitmapPaint)
        canvas.drawBitmap(afterFull, fullSrc, afterFullDst, bitmapPaint)
        canvas.drawRect(beforeFullDst, borderPaint)
        canvas.drawRect(afterFullDst, borderPaint)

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
