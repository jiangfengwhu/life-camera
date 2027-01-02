package com.lifecamera.app.ui.museum

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.ui.accessibility.ReducedMotionAdaptationSpec
import com.lifecamera.app.ui.theme.LifeCameraTheme
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

/**
 * Round 48（日韩潮牌排版视觉 · 空架冷启动三层日系「NO.00 索引签」行动卡片）纯 JVM + Robolectric 回归测试：
 * 1. 验证空架冷启动态渲染三层日系索引签：`POST CARD · NO.00`、`还没有明信片`、`轻点快门 · 或左滑挑片`，
 *    且垂直自上而下依次排列、水平居中对称、无截断或挤压；
 * 2. 验证在 320dp 紧凑小屏宽度下三层索引签依然完整展示、无越界裁切；
 * 3. 验证轻点空架行动卡准确触发 `onTriggerPullDownCamera` 相机回调，且有明信片入架后不再显示空架行动卡；
 * 4. 源码契约断言验证 `LifeFonts.TechMono`、`LifeFonts.Handwriting`、`fontFeatureSettings = "tnum"`、
 *    暖陶土红 `#C25B3A`、暖棉纸卡底/微倒角/阴影/零重组缩放与工程红线（零 Compose 绘制画布、零渐变切换、PBR < 1.5 MB）。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round48EmptyShelfIndexCardTest {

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
    }

    private fun resolveAppRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return when {
            File(cwd, "src/main/java").isDirectory -> cwd
            File(cwd, "app/src/main/java").isDirectory -> File(cwd, "app")
            else -> cwd
        }
    }

    private fun readSource(relativePath: String): String {
        val file = File(resolveAppRoot(), relativePath)
        assertTrue("Expected source file to exist: ${file.absolutePath}", file.isFile)
        return file.readText()
    }

    @Test
    fun emptyShelfRendersThreeLayerJapaneseIndexCardAndTriggersCameraCallback() {
        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        var cameraTriggerCount = 0

        composeRule.setContent {
            LifeCameraTheme {
                MuseumGalleryScreen(
                    memories = emptyList(),
                    currentIndex = 0,
                    onCurrentIndexChange = {},
                    dimAmount = 0f,
                    tactile = tactile,
                    onSelectExhibit = {},
                    onTriggerPullDownCamera = { cameraTriggerCount += 1 },
                    onPullDownDragDelta = {},
                    onPullDownDragEnd = {},
                    onTriggerPullUpAlbum = {},
                    onPullUpDragDelta = {},
                    onPullUpDragEnd = {},
                    motionPolicy = instantPolicy,
                )
            }
        }
        composeRule.waitForIdle()

        val eyebrowNode = composeRule.onNodeWithText("POST CARD · NO.00", useUnmergedTree = true)
        val titleNode = composeRule.onNodeWithText("还没有明信片", useUnmergedTree = true)
        val hintNode = composeRule.onNodeWithText("轻点快门 · 或左滑挑片", useUnmergedTree = true)

        eyebrowNode.assertIsDisplayed()
        titleNode.assertIsDisplayed()
        hintNode.assertIsDisplayed()

        val eyebrowBounds = eyebrowNode.getUnclippedBoundsInRoot()
        val titleBounds = titleNode.getUnclippedBoundsInRoot()
        val hintBounds = hintNode.getUnclippedBoundsInRoot()

        assertTrue(
            "顶行眉标应位于手写主标题上方 (eyebrow.bottom=${eyebrowBounds.bottom}, title.top=${titleBounds.top})",
            eyebrowBounds.bottom <= titleBounds.top,
        )
        assertTrue(
            "手写主标题应位于底行陶土红微标上方 (title.bottom=${titleBounds.bottom}, hint.top=${hintBounds.top})",
            titleBounds.bottom <= hintBounds.top,
        )

        val eyebrowCenterX = (eyebrowBounds.left + eyebrowBounds.right) / 2f
        val titleCenterX = (titleBounds.left + titleBounds.right) / 2f
        val hintCenterX = (hintBounds.left + hintBounds.right) / 2f
        assertTrue(
            "三层索引签文本须水平居中对称 (eyebrow=$eyebrowCenterX, title=$titleCenterX, hint=$hintCenterX)",
            kotlin.math.abs((eyebrowCenterX - titleCenterX).value) <= 2f &&
                kotlin.math.abs((titleCenterX - hintCenterX).value) <= 2f,
        )

        composeRule.onNodeWithContentDescription("还没有明信片，轻点打开相机拍摄").performClick()
        composeRule.waitForIdle()
        assertEquals("轻点空架行动卡须准确触发相机回调", 1, cameraTriggerCount)
    }

    @Test
    fun emptyShelfIndexCardFitsCleanlyOnCompactSmallScreenWithoutClipping() {
        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)

        composeRule.setContent {
            LifeCameraTheme {
                Box(modifier = Modifier.width(320.dp).height(640.dp)) {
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
                        motionPolicy = instantPolicy,
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val cardBounds = composeRule
            .onNodeWithContentDescription("还没有明信片，轻点打开相机拍摄")
            .getUnclippedBoundsInRoot()
        val eyebrowBounds = composeRule.onNodeWithText("POST CARD · NO.00", useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val titleBounds = composeRule.onNodeWithText("还没有明信片", useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val hintBounds = composeRule.onNodeWithText("轻点快门 · 或左滑挑片", useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue("320dp 小屏下卡片左侧不应越界", cardBounds.left >= 0.dp)
        assertTrue("320dp 小屏下卡片右侧不应越界 (${cardBounds.right})", cardBounds.right <= 320.dp)
        assertTrue(
            "三层文本均须完整收束在行动卡内部无溢出",
            eyebrowBounds.left >= cardBounds.left &&
                eyebrowBounds.right <= cardBounds.right &&
                titleBounds.left >= cardBounds.left &&
                titleBounds.right <= cardBounds.right &&
                hintBounds.left >= cardBounds.left &&
                hintBounds.right <= cardBounds.right,
        )
    }

    @Test
    fun nonEmptyShelfHidesEmptyIndexCard() {
        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        val photoFile = File(appContext.cacheDir, "r48_non_empty_sample.jpg")
        if (!photoFile.exists()) {
            val bmp = Bitmap.createBitmap(160, 224, Bitmap.Config.ARGB_8888)
            AndroidCanvas(bmp).drawColor(AndroidColor.rgb(188, 154, 124))
            FileOutputStream(photoFile).use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            bmp.recycle()
        }

        val record = MemoryRecord(
            id = "r48-sample-01",
            photoPath = photoFile.absolutePath,
            timestampMillis = 1767264000000L,
            location = "代官山",
            note = "午后阳光。",
        )

        composeRule.setContent {
            LifeCameraTheme {
                MuseumGalleryScreen(
                    memories = listOf(record),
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
        }
        composeRule.waitForIdle()

        assertTrue(
            "有明信片入架时不应渲染空架 NO.00 眉标",
            composeRule.onAllNodesWithText("POST CARD · NO.00", useUnmergedTree = true)
                .fetchSemanticsNodes()
                .isEmpty(),
        )
    }

    @Test
    fun emptyShelfIndexCardTypographyMaterialAndRedlineContractsHold() {
        val gallerySrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt")
        val emptyStart = gallerySrc.indexOf("if (memories.isEmpty()) {")
        val nextSection = gallerySrc.indexOf("if (shouldShowFlipBackGuide) {", startIndex = emptyStart.coerceAtLeast(0))
        assertTrue("MuseumGalleryScreen 应包含 memories.isEmpty() 空架行动卡区块", emptyStart > 0 && nextSection > emptyStart)
        val emptyBlock = gallerySrc.substring(emptyStart, nextSection)

        // 1. 顶行等宽眉标：POST CARD · NO.00 + 9.5.sp + 1.8.sp + tnum + includeFontPadding = false + 暖棕灰墨色
        assertTrue(
            "顶行眉标须采用 POST CARD · NO.00、LifeFonts.TechMono、9.5.sp、1.8.sp 字距、tnum 与同源暖棕灰墨色",
            emptyBlock.contains("text = \"POST CARD · NO.00\"") &&
                emptyBlock.contains("fontFamily = LifeFonts.TechMono") &&
                emptyBlock.contains("fontSize = 9.5.sp") &&
                emptyBlock.contains("letterSpacing = 1.8.sp") &&
                emptyBlock.contains("fontFeatureSettings = \"tnum\"") &&
                emptyBlock.contains("Color(0xFF766959)"),
        )

        // 2. 中行手写主标题：LifeFonts.Handwriting + 还没有明信片 + 16.sp + 温暖深棕炭色
        assertTrue(
            "中行主标题须采用 LifeFonts.Handwriting 渲染「还没有明信片」（16.sp、深棕炭色）",
            emptyBlock.contains("text = \"还没有明信片\"") &&
                emptyBlock.contains("fontFamily = LifeFonts.Handwriting") &&
                emptyBlock.contains("fontSize = 16.sp") &&
                emptyBlock.contains("Color(0xFF241C16)"),
        )

        // 3. 底行陶土红微标引导：轻点快门 · 或左滑挑片 + 11.5.sp + #C25B3A + includeFontPadding = false
        assertTrue(
            "底行微标须采用「轻点快门 · 或左滑挑片」、11.5.sp 与全站暖陶土红 #C25B3A",
            emptyBlock.contains("text = \"轻点快门 · 或左滑挑片\"") &&
                emptyBlock.contains("fontSize = 11.5.sp") &&
                emptyBlock.contains("Color(0xFFC25B3A)") &&
                emptyBlock.contains("platformStyle = PlatformTextStyle(includeFontPadding = false)"),
        )

        // 4. 保留暖棉纸底、微倒角、暖棕投影、零重组按压缩放与两段式触觉
        assertTrue(
            "空架行动卡须完整保留暖棉纸底、0.6.dp 顶亮底暗微倒角、阴影与两段式按压反馈",
            emptyBlock.contains("Color(0xFFF4ECE0).copy(alpha = 0.88f)") &&
                emptyBlock.contains("RoundedCornerShape(16.dp)") &&
                emptyBlock.contains("width = 0.6.dp") &&
                emptyBlock.contains(".shadow(") &&
                emptyBlock.contains("val emptyCardPressScaleState = animateFloatAsState(") &&
                emptyBlock.contains("onTriggerPullDownCamera()"),
        )

        // 5. 工程红线：零新增 Compose 绘制画布、零渐变切换、PBR 资产 < 1.5 MB
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        assertFalse("MuseumGalleryScreen 严禁新增 Compose 绘制画布", gallerySrc.contains(forbiddenCanvas))
        assertFalse("MuseumGalleryScreen 严禁使用淡入转场", gallerySrc.contains(forbiddenFadeIn))
        assertFalse("MuseumGalleryScreen 严禁使用淡出转场", gallerySrc.contains(forbiddenFadeOut))
        assertFalse("MuseumGalleryScreen 严禁使用交叉淡入淡出", gallerySrc.contains(forbiddenCrossfade))

        val drawableDir = File(resolveAppRoot(), "src/main/res/drawable-nodpi")
        val totalPbrBytes = drawableDir
            .listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() }
            ?: 0L
        assertTrue(
            "全仓 PBR 资产总体积 (${totalPbrBytes / 1024} KB) 须严格小于 1.5 MB",
            totalPbrBytes in 1L until 1_500_000L,
        )
    }

    @Test
    fun captureEmptyShelfScreenshotWhenRequested() {
        val targetDir = System.getProperty(CAPTURE_DIR_PROPERTY)?.trim().orEmpty()
        assumeTrue("未指定 -D$CAPTURE_DIR_PROPERTY，跳过实渲抓拍", targetDir.isNotEmpty())

        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        composeRule.setContent {
            LifeCameraTheme {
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
                    motionPolicy = instantPolicy,
                )
            }
        }
        composeRule.waitForIdle()

        val outFile = File(targetDir, "r48_empty_shelf.png")
        outFile.parentFile?.mkdirs()
        val androidRule = composeRule as? AndroidComposeTestRule<*, *>
        val bitmap: Bitmap = if (androidRule != null) {
            val decorView = androidRule.activity.window.decorView
            val w = decorView.width.coerceAtLeast(1)
            val h = decorView.height.coerceAtLeast(1)
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
                val canvas = AndroidCanvas(bmp)
                decorView.draw(canvas)
            }
        } else {
            composeRule.onRoot().captureToImage().asAndroidBitmap()
        }
        FileOutputStream(outFile).use { out ->
            assertTrue("写入截图失败: ${outFile.absolutePath}", bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
        }
    }

    companion object {
        private const val CAPTURE_DIR_PROPERTY = "captureScreenshotsDir"
    }
}
