package com.lifecamera.app.ui.museum

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.PendingExhibitDeletion
import com.lifecamera.app.ui.accessibility.ReducedMotionAdaptationSpec
import com.lifecamera.app.ui.theme.LifeCameraTheme
import com.lifecamera.app.ui.theme.LifeFonts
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
 * Round 75/100（Batch 20 · 日韩潮牌排版与视觉专家提案）契约与实渲测试套件：
 * 1. 校验纯 Kotlin 排版契约 [GalleryEditorialHeaderSpec] 与阳极黑曜石材质契约 [GalleryObsidianCapsuleSpec]；
 * 2. 在 `360dp` 窄屏（`w360dp-h780dp-480dpi`）下用 Robolectric Native Graphics 实渲验证：
 *    - 共享刊头 [PostcardRackEditorialHeader] 眉标与主标题单行零截断、零视觉溢出；
 *    - 可撤销删除浮标 [GalleryUndoDeletionCapsule] 与低磁盘预警浮标 [MuseumStorageGuardCapsuleHost] 单行不截断且交互回调准确；
 * 3. 源码红线审计：清零平涂暗灰盒 `0xEE2B2723`、零新增 Compose 绘制画布、零禁令转场、0 KB 新增 PBR；
 * 4. 在传入 `-DcaptureScreenshotsDir=<dir>` 时抓取 Before/After 对比用的原生渲染 PNG。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w360dp-h780dp-480dpi",
    application = Application::class,
)
class Round75GalleryHeaderAndObsidianCapsuleTest {

    @get:Rule
    val composeRule = createComposeRule()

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

    private fun extractSingleLineLayout(text: String): TextLayoutResult {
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
    fun galleryEditorialHeaderSpecContractIsCompleteAndAligned() {
        assertEquals("PHOTO MEMORIES · XIANGSU", GalleryEditorialHeaderSpec.EYEBROW_TEXT)
        assertEquals(LifeFonts.TechMono, GalleryEditorialHeaderSpec.EYEBROW_FONT_FAMILY)
        assertEquals(9.5f, GalleryEditorialHeaderSpec.EYEBROW_FONT_SIZE_SP, 0.0001f)
        assertEquals(1.9f, GalleryEditorialHeaderSpec.EYEBROW_LETTER_SPACING_SP, 0.0001f)
        assertEquals("tnum", GalleryEditorialHeaderSpec.EYEBROW_FONT_FEATURE_SETTINGS)
        assertFalse(GalleryEditorialHeaderSpec.EYEBROW_INCLUDE_FONT_PADDING)
        assertEquals(1, GalleryEditorialHeaderSpec.EYEBROW_MAX_LINES)
        assertEquals(0xFF5B4636L, GalleryEditorialHeaderSpec.EYEBROW_COLOR_ARGB)
        assertEquals(0.88f, GalleryEditorialHeaderSpec.EYEBROW_ALPHA, 0.0001f)

        assertTrue(
            "眉标与主标题间距须微收至紧致区间 [1.5f, 3.5f] dp",
            GalleryEditorialHeaderSpec.EYEBROW_TO_TITLE_GAP_DP in 1.5f..3.5f,
        )

        assertEquals("明信片架", GalleryEditorialHeaderSpec.TITLE_TEXT)
        assertEquals(LifeFonts.DisplaySerif, GalleryEditorialHeaderSpec.TITLE_FONT_FAMILY)
        assertEquals(30f, GalleryEditorialHeaderSpec.TITLE_FONT_SIZE_SP, 0.0001f)
        assertEquals(35f, GalleryEditorialHeaderSpec.TITLE_LINE_HEIGHT_SP, 0.0001f)
        assertEquals(1.2f, GalleryEditorialHeaderSpec.TITLE_LETTER_SPACING_SP, 0.0001f)
        assertFalse(GalleryEditorialHeaderSpec.TITLE_INCLUDE_FONT_PADDING)
        assertEquals(1, GalleryEditorialHeaderSpec.TITLE_MAX_LINES)
        assertEquals(0xFF1A1410L, GalleryEditorialHeaderSpec.TITLE_COLOR_ARGB)
        assertEquals(8f, GalleryEditorialHeaderSpec.TITLE_TO_CAPSULE_GAP_DP, 0.0001f)
    }

    @Test
    fun galleryObsidianCapsuleSpecMatchesR58AnodizedObsidianTokens() {
        assertEquals(999f, GalleryObsidianCapsuleSpec.CORNER_RADIUS_DP, 0.0001f)
        assertEquals(0xFF1E1A16L, GalleryObsidianCapsuleSpec.BACKGROUND_ARGB)
        assertEquals(0.94f, GalleryObsidianCapsuleSpec.BACKGROUND_ALPHA, 0.0001f)
        assertEquals(
            Color(0xFF1E1A16).copy(alpha = 0.94f),
            GalleryObsidianCapsuleSpec.BACKGROUND_COLOR,
        )

        assertEquals(0.6f, GalleryObsidianCapsuleSpec.BEVEL_STROKE_WIDTH_DP, 0.0001f)
        assertEquals(
            Color(0xFFFFF6E8).copy(alpha = 0.24f),
            GalleryObsidianCapsuleSpec.BEVEL_TOP_COLOR,
        )
        assertEquals(
            Color(0xFF000000).copy(alpha = 0.42f),
            GalleryObsidianCapsuleSpec.BEVEL_BOTTOM_COLOR,
        )

        assertTrue(
            "柔和暖棕阴影高度须克制在 1..10.dp 区间",
            GalleryObsidianCapsuleSpec.SHADOW_ELEVATION_DP in 1f..10f,
        )
        assertEquals(
            Color(0xFF3A281A).copy(alpha = 0.24f),
            GalleryObsidianCapsuleSpec.SHADOW_AMBIENT_COLOR,
        )
        assertEquals(
            Color(0xFF26180D).copy(alpha = 0.30f),
            GalleryObsidianCapsuleSpec.SHADOW_SPOT_COLOR,
        )

        assertFalse(GalleryObsidianCapsuleSpec.INCLUDE_FONT_PADDING)
        assertEquals(0.4f, GalleryObsidianCapsuleSpec.LETTER_SPACING_SP, 0.0001f)
        assertEquals("tnum", GalleryObsidianCapsuleSpec.FONT_FEATURE_SETTINGS)
        assertEquals(FontWeight.Medium, GalleryObsidianCapsuleSpec.MESSAGE_FONT_WEIGHT)
        assertEquals(FontWeight.SemiBold, GalleryObsidianCapsuleSpec.ACTION_FONT_WEIGHT)

        assertEquals(0.5f, GalleryObsidianCapsuleSpec.DIVIDER_WIDTH_DP, 0.0001f)
        assertEquals(12f, GalleryObsidianCapsuleSpec.DIVIDER_HEIGHT_DP, 0.0001f)
        assertEquals(
            Color(0xFFFFFDF9).copy(alpha = 0.22f),
            GalleryObsidianCapsuleSpec.DIVIDER_COLOR,
        )
    }

    @Test
    fun editorialHeaderRendersEyebrowAndTitleSingleLineWithoutTruncationOn360dp() {
        composeRule.setContent {
            LifeCameraTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFFF4EDE2)),
                ) {
                    PostcardRackEditorialHeader(
                        statusCapsuleText = "第 1 面 · 共 12 张",
                        statusBarTopDp = 12.dp,
                        onStatusCapsuleClick = {},
                        reducedMotion = true,
                        modifier = Modifier.align(Alignment.TopStart),
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val eyebrowLayout = extractSingleLineLayout(GalleryEditorialHeaderSpec.EYEBROW_TEXT)
        assertEquals("眉标须严格单行渲染", 1, eyebrowLayout.lineCount)
        assertFalse("眉标不得发生垂直溢出", eyebrowLayout.didOverflowHeight)
        assertFalse("眉标不得出现省略号截断", eyebrowLayout.isLineEllipsized(0))

        val titleLayout = extractSingleLineLayout(GalleryEditorialHeaderSpec.TITLE_TEXT)
        assertEquals("主标题须严格单行渲染", 1, titleLayout.lineCount)
        assertFalse("主标题不得发生垂直溢出", titleLayout.didOverflowHeight)
        assertFalse("主标题不得出现省略号截断", titleLayout.isLineEllipsized(0))

        composeRule.onNodeWithText("第 1 面 · 共 12 张").assertIsDisplayed()
    }

    @Test
    fun undoDeletionAndStorageGuardObsidianCapsulesRenderSingleLineAndHandleClicksOn360dp() {
        var undoClicks = 0
        var dismissClicks = 0
        val storageMessage = "可用空间不足 200 MB，请清理后再拍"

        composeRule.setContent {
            LifeCameraTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFFF4EDE2)),
                ) {
                    GalleryUndoDeletionCapsule(
                        onUndo = { undoClicks += 1 },
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 80.dp, start = 20.dp, end = 20.dp),
                    )
                    MuseumStorageGuardCapsuleHost(
                        message = storageMessage,
                        onDismiss = { dismissClicks += 1 },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 52.dp, start = 20.dp, end = 20.dp),
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val removedLayout = extractSingleLineLayout("已移除")
        assertEquals("「已移除」须单行渲染", 1, removedLayout.lineCount)
        assertFalse("「已移除」不得发生垂直溢出", removedLayout.didOverflowHeight)
        assertFalse("「已移除」不得出现省略号截断", removedLayout.isLineEllipsized(0))

        val undoLayout = extractSingleLineLayout("撤回")
        assertEquals("「撤回」须单行渲染", 1, undoLayout.lineCount)
        assertFalse("「撤回」不得发生垂直溢出", undoLayout.didOverflowHeight)
        assertFalse("「撤回」不得出现省略号截断", undoLayout.isLineEllipsized(0))

        val storageLayout = extractSingleLineLayout(storageMessage)
        assertEquals("常规低磁盘提示在 360dp 屏下须单行渲染", 1, storageLayout.lineCount)
        assertFalse("低磁盘提示不得发生垂直溢出", storageLayout.didOverflowHeight)
        assertFalse("低磁盘提示不得省略号截断", storageLayout.isLineEllipsized(0))

        composeRule.onNodeWithText("撤回").performClick()
        composeRule.onNodeWithText(storageMessage).performClick()
        composeRule.waitForIdle()

        assertEquals("点击「撤回」须触发一次撤回回调", 1, undoClicks)
        assertEquals("点击低磁盘浮标须触发一次关闭回调", 1, dismissClicks)
    }

    @Test
    fun galleryScreenSourceContractAndEngineeringRedlinesHold() {
        val appRoot = resolveAppRoot()
        val gallerySrc = File(
            appRoot,
            "src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt",
        ).readText()

        assertTrue(
            "MuseumGalleryScreen.kt 须定义 GalleryEditorialHeaderSpec 与 GalleryObsidianCapsuleSpec",
            gallerySrc.contains("internal object GalleryEditorialHeaderSpec") &&
                gallerySrc.contains("internal object GalleryObsidianCapsuleSpec") &&
                gallerySrc.contains("internal fun GalleryUndoDeletionCapsule("),
        )
        assertFalse(
            "首页平涂暗灰盒 Color(0xEE2B2723) 须彻底清零",
            gallerySrc.contains("0xEE2B2723"),
        )

        val headerStart = gallerySrc.indexOf("internal fun PostcardRackEditorialHeader(")
        val headerEnd = gallerySrc.indexOf("fun MuseumGalleryScreen(", startIndex = headerStart)
        assertTrue("应定位到 PostcardRackEditorialHeader 函数体", headerStart > 0 && headerEnd > headerStart)
        val headerBody = gallerySrc.substring(headerStart, headerEnd)
        assertFalse(
            "PostcardRackEditorialHeader 不得残留 FontFamily.SansSerif",
            headerBody.contains("FontFamily.SansSerif"),
        )
        assertTrue(
            "PostcardRackEditorialHeader 须引用 GalleryEditorialHeaderSpec",
            headerBody.contains("GalleryEditorialHeaderSpec"),
        )

        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        assertFalse("MuseumGalleryScreen 严禁新增 Compose 绘制画布", gallerySrc.contains(forbiddenCanvas))
        assertFalse("MuseumGalleryScreen 严禁使用淡入转场", gallerySrc.contains(forbiddenFadeIn))
        assertFalse("MuseumGalleryScreen 严禁使用淡出转场", gallerySrc.contains(forbiddenFadeOut))
        assertFalse("MuseumGalleryScreen 严禁使用交叉淡入淡出", gallerySrc.contains(forbiddenCrossfade))

        val drawableDir = File(appRoot, "src/main/res/drawable-nodpi")
        val totalPbrBytes = drawableDir
            .listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() }
            ?: 0L
        assertTrue(
            "全仓 PBR 总包体 (${totalPbrBytes / 1024} KB) 须严格小于 1.5 MB",
            totalPbrBytes in 1L until (1536L * 1024L),
        )
    }

    @OptIn(ExperimentalSharedTransitionApi::class)
    @Test
    fun captureRound75Screenshots() {
        val captureDirRaw = System.getProperty("captureScreenshotsDir")?.trim().orEmpty()
        assumeTrue("未指定 -DcaptureScreenshotsDir，跳过 Round 75 截图抓拍", captureDirRaw.isNotEmpty())
        val outDir = File(captureDirRaw).apply { mkdirs() }
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val tactile = TactileEngine(appContext)
        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        val sceneState = mutableIntStateOf(0)

        composeRule.setContent {
            LifeCameraTheme {
                when (sceneState.intValue) {
                    0 -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFFF4EDE2)),
                        ) {
                            PostcardRackEditorialHeader(
                                statusCapsuleText = "第 1 面 · 共 12 张",
                                statusBarTopDp = 12.dp,
                                onStatusCapsuleClick = {},
                                reducedMotion = true,
                                modifier = Modifier.align(Alignment.TopStart),
                            )
                        }
                    }
                    1 -> {
                        MuseumGalleryScreen(
                            memories = emptyList(),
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
                            pendingDeletion = PendingExhibitDeletion(
                                recordId = "r75-del-1",
                                originalIndex = 0,
                                photoPath = "/tmp/nonexistent.jpg",
                                requestedAtMs = 1000L,
                                expiresAtMs = 5500L,
                            ),
                            onUndoPendingDeletion = {},
                            motionPolicy = instantPolicy,
                        )
                    }
                    else -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFFF4EDE2)),
                        ) {
                            MuseumStorageGuardCapsuleHost(
                                message = "可用空间不足 200 MB，请清理后再拍",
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

        // 0: 共享刊头特写（截取顶部 26% 区域，完整展示眉标+主标题+拉丝铭牌）
        captureCropped(outDir, "01_editorial_header.png", topRatio = 0f, bottomRatio = 0.26f)

        // 1: 可撤销删除阳极黑曜石浮标（截取底部 24% 区域）
        composeRule.runOnUiThread { sceneState.intValue = 1 }
        captureCropped(outDir, "02_undo_deletion_capsule.png", topRatio = 0.76f, bottomRatio = 1.0f)

        // 2: 低磁盘空间预警阳极黑曜石浮标（截取底部 24% 区域）
        composeRule.runOnUiThread { sceneState.intValue = 2 }
        captureCropped(outDir, "03_storage_guard_capsule.png", topRatio = 0.76f, bottomRatio = 1.0f)

        tactile.release()
    }

    private fun captureCropped(outDir: File, fileName: String, topRatio: Float, bottomRatio: Float) {
        composeRule.waitForIdle()
        val androidRule = composeRule as? AndroidComposeTestRule<*, *>
        assertNotNull("应可获取 Activity 根视图", androidRule)
        val decorView = androidRule!!.activity.window.decorView
        val w = decorView.width.coerceAtLeast(1)
        val h = decorView.height.coerceAtLeast(1)
        val full = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        decorView.draw(AndroidCanvas(full))
        val y0 = (h * topRatio).toInt().coerceIn(0, h - 1)
        val y1 = (h * bottomRatio).toInt().coerceIn(y0 + 1, h)
        val crop = Bitmap.createBitmap(full, 0, y0, w, y1 - y0)
        try {
            FileOutputStream(File(outDir, fileName)).use { stream ->
                crop.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
        } finally {
            crop.recycle()
            full.recycle()
        }
    }
}
