package com.lifecamera.app.ui.museum

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
 * Round 66（首页底部引导提示条拉丝铭牌 PBR 化 + 底部相机拉环微条釉面微高光与暖棕接触底影）单测与契约回归：
 * 1. 验证 `HomeGuidePlaqueMaterialSpec` 色值、0.5.dp 方向性微倒角、PBR 克制透明度与柔和暖棕接触底影契约；
 * 2. 验证 `HomeCameraHandleGlazeSpec` 暖陶土红主色、0.5.dp 釉面微高光色值/透明度与暖棕接触底影契约；
 * 3. Robolectric 实渲确认底部引导铭牌文字清晰可见且底部相机拉环微条点击触发相机零回归；
 * 4. 静态源码与资产红线审计：复用 `R.drawable.pbr_badge_brushed_plaque`、零新增 PBR 体积（全仓 < 1.5 MB）、
 *    零新增 Compose 绘制画布、零淡入淡出转场。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round66HomeBottomPlaqueAndHandleMaterialTest {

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
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return when {
            File(cwd, "src/main/java").isDirectory -> cwd
            File(cwd, "app/src/main/java").isDirectory -> File(cwd, "app")
            else -> cwd
        }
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
            AndroidCanvas(bmp).drawColor(AndroidColor.rgb(184, 148, 118))
            FileOutputStream(photoFile).use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            bmp.recycle()
        }
        return photoFile.absolutePath
    }

    @Test
    fun homeGuidePlaqueMaterialSpecMatchesDirectionalBevelAndBrushedPbrContract() {
        assertEquals("底部引导铭牌圆角应为 12.dp", 12f, HomeGuidePlaqueMaterialSpec.CORNER_RADIUS_DP, 0.0001f)
        assertEquals("暖硫酸纸底色应保持 #F4ECE0", 0xFFF4ECE0L, HomeGuidePlaqueMaterialSpec.BASE_VELLUM_ARGB)
        assertEquals("暖硫酸纸底色透明度应保持 0.72f", 0.72f, HomeGuidePlaqueMaterialSpec.BASE_VELLUM_ALPHA, 0.0001f)

        // PBR 叠加透明度须克制，既呼应顶栏铭牌又不抢 3D 书架焦点
        assertTrue(
            "PBR 拉丝底纹透明度(${HomeGuidePlaqueMaterialSpec.PBR_TEXTURE_ALPHA})须克制于 [0.40f, 0.75f]",
            HomeGuidePlaqueMaterialSpec.PBR_TEXTURE_ALPHA in 0.40f..0.75f,
        )
        assertTrue(
            "PBR 边缘出血缩放须略大于 1f 以消除贴图透明边距",
            HomeGuidePlaqueMaterialSpec.PBR_BLEED_SCALE_X > 1f &&
                HomeGuidePlaqueMaterialSpec.PBR_BLEED_SCALE_Y > 1f,
        )

        // 0.5.dp 方向性微倒角：顶亮 #FFFFFF @ 0.42f -> 底暗 #6E5A44 @ 0.16f
        assertEquals("方向性微倒角宽度须为 0.5.dp", 0.5f, HomeGuidePlaqueMaterialSpec.BEVEL_BORDER_WIDTH_DP, 0.0001f)
        assertEquals("顶亮色值须为 #FFFFFF", 0xFFFFFFFFL, HomeGuidePlaqueMaterialSpec.BEVEL_TOP_HIGHLIGHT_ARGB)
        assertEquals("顶亮透明度须为 0.42f", 0.42f, HomeGuidePlaqueMaterialSpec.BEVEL_TOP_HIGHLIGHT_ALPHA, 0.0001f)
        assertEquals("底暗色值须为 #6E5A44", 0xFF6E5A44L, HomeGuidePlaqueMaterialSpec.BEVEL_BOTTOM_SHADOW_ARGB)
        assertEquals("底暗透明度须为 0.16f", 0.16f, HomeGuidePlaqueMaterialSpec.BEVEL_BOTTOM_SHADOW_ALPHA, 0.0001f)

        // 柔和暖棕接触底影
        assertTrue("接触底影高度须大于 0 且克制", HomeGuidePlaqueMaterialSpec.SHADOW_ELEVATION_DP in 3f..8f)
        assertTrue(
            "暖棕接触底影透明度须柔和克制",
            HomeGuidePlaqueMaterialSpec.SHADOW_AMBIENT_ALPHA in 0.10f..0.30f &&
                HomeGuidePlaqueMaterialSpec.SHADOW_SPOT_ALPHA in 0.12f..0.35f,
        )
    }

    @Test
    fun homeCameraHandleGlazeSpecMatchesTerracottaBevelAndContactShadowContract() {
        // 尺寸与 Pico Cam 暖陶土主色不变
        assertEquals("拉环宽度须保持 28.dp", 28f, HomeCameraHandleGlazeSpec.WIDTH_DP, 0.0001f)
        assertEquals("拉环高度须保持 3.5.dp", 3.5f, HomeCameraHandleGlazeSpec.HEIGHT_DP, 0.0001f)
        assertEquals("拉环圆角须保持 1.75.dp", 1.75f, HomeCameraHandleGlazeSpec.CORNER_RADIUS_DP, 0.0001f)
        assertEquals("暖陶土主色须保持 #C84336", 0xFFC84336L, HomeCameraHandleGlazeSpec.BASE_TERRACOTTA_ARGB)
        assertTrue(
            "暖陶土主色透明度(${HomeCameraHandleGlazeSpec.BASE_TERRACOTTA_ALPHA})须克制于 [0.50f, 0.85f]",
            HomeCameraHandleGlazeSpec.BASE_TERRACOTTA_ALPHA in 0.50f..0.85f,
        )

        // 0.5.dp 暖陶土釉面微高光：顶亮 #FFF6EC @ 0.46f -> 底暗 #7A2E1A @ 0.24f
        assertEquals("釉面微高光描边宽度须为 0.5.dp", 0.5f, HomeCameraHandleGlazeSpec.GLAZE_BORDER_WIDTH_DP, 0.0001f)
        assertEquals("釉面顶亮色值须为 #FFF6EC", 0xFFFFF6ECL, HomeCameraHandleGlazeSpec.GLAZE_TOP_HIGHLIGHT_ARGB)
        assertEquals("釉面顶亮透明度须为 0.46f", 0.46f, HomeCameraHandleGlazeSpec.GLAZE_TOP_HIGHLIGHT_ALPHA, 0.0001f)
        assertEquals("釉面底暗色值须为 #7A2E1A", 0xFF7A2E1AL, HomeCameraHandleGlazeSpec.GLAZE_BOTTOM_SHADOW_ARGB)
        assertEquals("釉面底暗透明度须为 0.24f", 0.24f, HomeCameraHandleGlazeSpec.GLAZE_BOTTOM_SHADOW_ALPHA, 0.0001f)

        // 克制暖棕接触底影
        assertTrue("相机拉环接触底影高度须克制于 [1.5f, 5f]", HomeCameraHandleGlazeSpec.SHADOW_ELEVATION_DP in 1.5f..5f)
        assertTrue(
            "相机拉环暖棕底影透明度须克制",
            HomeCameraHandleGlazeSpec.SHADOW_AMBIENT_ALPHA in 0.12f..0.35f &&
                HomeCameraHandleGlazeSpec.SHADOW_SPOT_ALPHA in 0.15f..0.40f,
        )
    }

    @Test
    fun bottomGuidePlaqueAndCameraHandleRenderAndRespondWithoutRegression() {
        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        val photo1 = createSamplePhotoFile("r66_p1.jpg")
        val records = listOf(
            MemoryRecord(
                id = "r66-1",
                photoPath = photo1,
                note = "黄昏海岸线",
                location = "镰仓",
                timestampMillis = 1767264000000L,
                voiceMemoPath = null,
            ),
        )
        var cameraTriggerCount = 0

        composeRule.setContent {
            LifeCameraTheme {
                MuseumGalleryScreen(
                    memories = records,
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

        composeRule.onNodeWithText("轻点明信片，翻到背面写信留声").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("向上滑动或轻点打开相机")
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        assertEquals("点击底部相机拉环微条应触发打开相机回调", 1, cameraTriggerCount)
    }

    @Test
    fun sourceWiringAndEngineeringRedlinesAreStrictlyEnforced() {
        val gallerySrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt")

        // 1. 底部引导铭牌复用同源 pbr_badge_brushed_plaque 与 HomeGuidePlaqueMaterialSpec
        val guideIdx = gallerySrc.indexOf("if (shouldShowFlipBackGuide)")
        val handleIdx = gallerySrc.indexOf("向上滑动或轻点打开相机")
        assertTrue("应定位到底部引导铭牌与底部相机拉环区段", guideIdx > 0 && handleIdx > guideIdx)
        val guideSection = gallerySrc.substring(guideIdx, handleIdx)
        assertTrue(
            "底部引导提示条须复用同源 R.drawable.pbr_badge_brushed_plaque 与 HomeGuidePlaqueMaterialSpec",
            guideSection.contains("R.drawable.pbr_badge_brushed_plaque") &&
                guideSection.contains("HomeGuidePlaqueMaterialSpec") &&
                guideSection.contains("PBR_TEXTURE_ALPHA") &&
                guideSection.contains("BEVEL_BORDER_WIDTH_DP") &&
                guideSection.contains("BEVEL_TOP_HIGHLIGHT_ARGB") &&
                guideSection.contains("BEVEL_BOTTOM_SHADOW_ARGB") &&
                guideSection.contains("SHADOW_ELEVATION_DP"),
        )

        // 2. 底部相机拉环微条接入 HomeCameraHandleGlazeSpec 釉面微高光与暖棕接触底影
        val handleEnd = gallerySrc.indexOf("// 6. 暗幕层", startIndex = handleIdx)
            .takeIf { it > handleIdx }
            ?: (handleIdx + 2400).coerceAtMost(gallerySrc.length)
        val handleSection = gallerySrc.substring(handleIdx, handleEnd)
        assertTrue(
            "底部相机拉环微条须接入 HomeCameraHandleGlazeSpec 暖陶土釉面微高光与暖棕接触底影",
            handleSection.contains("HomeCameraHandleGlazeSpec.BASE_TERRACOTTA_ARGB") &&
                handleSection.contains("HomeCameraHandleGlazeSpec.GLAZE_BORDER_WIDTH_DP") &&
                handleSection.contains("HomeCameraHandleGlazeSpec.GLAZE_TOP_HIGHLIGHT_ARGB") &&
                handleSection.contains("HomeCameraHandleGlazeSpec.GLAZE_BOTTOM_SHADOW_ARGB") &&
                handleSection.contains("HomeCameraHandleGlazeSpec.SHADOW_ELEVATION_DP"),
        )

        // 3. 工程红线：零新增 Compose 绘制画布、零淡入淡出转场
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        assertFalse("MuseumGalleryScreen 严禁新增 Compose 绘制画布", gallerySrc.contains(forbiddenCanvas))
        assertFalse("MuseumGalleryScreen 严禁使用淡入转场", gallerySrc.contains(forbiddenFadeIn))
        assertFalse("MuseumGalleryScreen 严禁使用淡出转场", gallerySrc.contains(forbiddenFadeOut))
        assertFalse("MuseumGalleryScreen 严禁使用交叉淡入淡出", gallerySrc.contains(forbiddenCrossfade))

        // 4. 全仓 PBR 总包体严格小于 1.5 MB（0 KB 新增 PBR）
        val drawableDir = File(resolveAppRoot(), "src/main/res/drawable-nodpi")
        val totalPbrBytes = drawableDir
            .listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() }
            ?: 0L
        assertTrue(
            "全仓 PBR 总包体 (${totalPbrBytes / 1024} KB) 须严格小于 1.5 MB",
            totalPbrBytes in 1L until (1536L * 1024L),
        )
    }
}
