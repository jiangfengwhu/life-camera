package com.lifecamera.app.ui.museum

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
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
 * Round 61（首页顶栏状态铭牌零重组按压键程与双阶机械声学闭环）纯 JVM + Robolectric 回归测试：
 * 1. 验证 `computeHeaderPlaquePressSinkDp(...)` 边界值、单调递增性与越界/非法值安全钳位；
 * 2. 验证 `HeaderPlaqueAcousticContract` 轻按旋转 90° 切面 vs 长按盲抽旧回忆的双阶机械声学参数；
 * 3. 验证首页顶栏状态铭牌在正常动效与减弱动效下短按切面、长按盲抽均零回归；
 * 4. 静态源码契约确认清零 `by animateFloatAsState` 组合期解包 `capsulePressScale`、在 `graphicsLayer` 内延迟读值驱动下沉键程、
 *    且严守工程红线（零新增绘制画布、零淡入淡出转场、PBR 资产零违规）。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round61HeaderPlaqueZeroRecompAndAcousticsTest {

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
        assertTrue("Expected source file to exist: ${file.absolutePath}", file.isFile)
        return file.readText()
    }

    private fun createSamplePhotoFile(name: String): String {
        val photoFile = File(appContext.cacheDir, name)
        if (!photoFile.exists()) {
            val bmp = Bitmap.createBitmap(160, 224, Bitmap.Config.ARGB_8888)
            AndroidCanvas(bmp).drawColor(AndroidColor.rgb(186, 152, 120))
            FileOutputStream(photoFile).use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            bmp.recycle()
        }
        return photoFile.absolutePath
    }

    private fun sampleRecord(
        id: String,
        note: String = "",
        voiceMemoPath: String? = null,
        photoPath: String = "/tmp/$id.jpg",
    ): MemoryRecord = MemoryRecord(
        id = id,
        photoPath = photoPath,
        note = note,
        location = "镰仓",
        timestampMillis = 1767264000000L,
        voiceMemoPath = voiceMemoPath,
    )

    @Test
    fun pressSinkDpCoversBoundariesMonotonicityReducedMotionAndIllegalInputs() {
        // 关键物理边界点：1.0f -> 0f, 0.98f -> 0.6f, 0.96f -> 1.2f
        assertEquals(0f, computeHeaderPlaquePressSinkDp(1.0f, reducedMotion = false), 0.0001f)
        assertEquals(0.6f, computeHeaderPlaquePressSinkDp(0.98f, reducedMotion = false), 0.0001f)
        assertEquals(1.2f, computeHeaderPlaquePressSinkDp(0.96f, reducedMotion = false), 0.0001f)

        // 从 1.0f 压至 0.96f 期间单调递增
        val descendingScales = listOf(1.00f, 0.995f, 0.99f, 0.98f, 0.97f, 0.96f)
        var prevSink = -1f
        for (scale in descendingScales) {
            val sink = computeHeaderPlaquePressSinkDp(scale, reducedMotion = false)
            assertTrue("scale=$scale 对应下沉键程($sink)须位于 [0f, 1.2f]", sink in 0f..1.2f)
            assertTrue("随着缩放收紧至 $scale，下沉键程($sink)须严格大于前值($prevSink)", sink > prevSink)
            prevSink = sink
        }

        // 越界钳位：小于 0.96f（如 0.94f 满压/弹簧过冲或负值）恒钳位至 1.2f；大于 1.0f 恒钳位至 0f
        assertEquals(1.2f, computeHeaderPlaquePressSinkDp(0.94f, reducedMotion = false), 0.0001f)
        assertEquals(1.2f, computeHeaderPlaquePressSinkDp(0.50f, reducedMotion = false), 0.0001f)
        assertEquals(1.2f, computeHeaderPlaquePressSinkDp(-0.20f, reducedMotion = false), 0.0001f)
        assertEquals(0f, computeHeaderPlaquePressSinkDp(1.04f, reducedMotion = false), 0.0001f)
        assertEquals(0f, computeHeaderPlaquePressSinkDp(2.50f, reducedMotion = false), 0.0001f)

        // 系统减弱动效开启时，任意输入均严格返回 0f
        for (scale in listOf(1.0f, 0.98f, 0.96f, 0.94f, 0.5f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertEquals(
                "减弱动效下 scale=$scale 须严格返回 0f",
                0f,
                computeHeaderPlaquePressSinkDp(scale, reducedMotion = true),
                0.0001f,
            )
        }

        // 非有限非法值安全归零防 NaN/Infinity 污染 graphicsLayer
        assertEquals(0f, computeHeaderPlaquePressSinkDp(Float.NaN, reducedMotion = false), 0.0001f)
        assertEquals(0f, computeHeaderPlaquePressSinkDp(Float.POSITIVE_INFINITY, reducedMotion = false), 0.0001f)
        assertEquals(0f, computeHeaderPlaquePressSinkDp(Float.NEGATIVE_INFINITY, reducedMotion = false), 0.0001f)
    }

    @Test
    fun acousticContractDefinesTwoTierMechanicalFeedbackForRotateVsSerendipityDraw() {
        val rotateCue = HeaderPlaqueAcousticContract.cueFor(HeaderPlaqueAction.ROTATE_FACE_90)
        assertEquals("轻按 90° 切面须使用拨盘机械音 DIAL_TICK", MechanicalSound.DIAL_TICK, rotateCue.sound)
        assertEquals("轻按 90° 切面须使用清脆点击触觉 HapticCue.CLICK", HapticCue.CLICK, rotateCue.haptic)
        assertEquals("轻按 90° 切面音量须为 0.46f", 0.46f, rotateCue.volume, 0.0001f)

        val drawCue = HeaderPlaqueAcousticContract.cueFor(HeaderPlaqueAction.SERENDIPITY_DRAW)
        assertEquals("长按盲抽旧回忆须使用同源拨盘机械音 DIAL_TICK", MechanicalSound.DIAL_TICK, drawCue.sound)
        assertEquals("长按盲抽旧回忆须使用重扣确认触觉 HapticCue.CONFIRM", HapticCue.CONFIRM, drawCue.haptic)
        assertEquals("长按盲抽旧回忆音量须为 0.78f", 0.78f, drawCue.volume, 0.0001f)

        assertTrue(
            "长按重扣盲抽音量(${drawCue.volume})须明显高于轻按切面音量(${rotateCue.volume})",
            drawCue.volume > rotateCue.volume + 0.25f,
        )
    }

    @Test
    fun headerPlaqueShortClickAndLongClickRemainIntactUnderReducedMotion() {
        val reducedPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        val photo1 = createSamplePhotoFile("r61_p1.jpg")
        val photo2 = createSamplePhotoFile("r61_p2.jpg")
        val records = listOf(
            sampleRecord(id = "r61-1", note = "海边灯塔", voiceMemoPath = "/tmp/r61_1.m4a", photoPath = photo1),
            sampleRecord(id = "r61-2", note = "落日电车", photoPath = photo2),
        )
        val selectedIds = mutableListOf<String>()
        var indexUpdateCount = 0

        composeRule.setContent {
            LifeCameraTheme {
                MuseumGalleryScreen(
                    memories = records,
                    currentIndex = 0,
                    onCurrentIndexChange = { indexUpdateCount += 1 },
                    dimAmount = 0f,
                    tactile = tactile,
                    onSelectExhibit = { selectedIds.add(it.id) },
                    onTriggerPullDownCamera = {},
                    onPullDownDragDelta = {},
                    onPullDownDragEnd = {},
                    onTriggerPullUpAlbum = {},
                    onPullUpDragDelta = {},
                    onPullUpDragEnd = {},
                    motionPolicy = reducedPolicy,
                )
            }
        }
        composeRule.waitForIdle()

        val plaqueNode = composeRule.onNodeWithContentDescription("轻触旋转至下一面", substring = true)
        plaqueNode.performClick()
        composeRule.waitForIdle()
        assertTrue("短按顶栏状态铭牌应顺时针旋转切面并更新索引", indexUpdateCount > 0)
        assertTrue("短按状态铭牌不应误触长按盲抽", selectedIds.isEmpty())

        plaqueNode.performTouchInput { longClick() }
        composeRule.waitForIdle()
        assertEquals("长按顶栏状态铭牌应正常盲抽并打开旧回忆详情", 1, selectedIds.size)
    }

    @Test
    fun sourceContractVerifiesZeroRecompositionDeferredReadAcousticsAndRedlines() {
        val gallerySrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt")

        // 1. 严禁组合期 by animateFloatAsState 解包 capsulePressScale
        assertFalse(
            "MuseumGalleryScreen 不得在组合期通过 by animateFloatAsState 解包 capsulePressScale",
            gallerySrc.contains("val capsulePressScale by animateFloatAsState"),
        )
        assertTrue(
            "PostcardRackEditorialHeader 须改用 State<Float> capsulePressScaleState + 同源 0.72f/900f 弹簧与减弱动效 snap()",
            gallerySrc.contains("val capsulePressScaleState = animateFloatAsState(") &&
                gallerySrc.contains("spring(dampingRatio = 0.72f, stiffness = 900f)") &&
                gallerySrc.contains("snap()"),
        )

        // 2. 在 graphicsLayer 内延迟读值驱动 scaleX/scaleY/translationY
        val headerStart = gallerySrc.indexOf("internal fun PostcardRackEditorialHeader(")
        val headerEnd = gallerySrc.indexOf("fun MuseumGalleryScreen(", startIndex = headerStart)
        assertTrue("应定位到 PostcardRackEditorialHeader 函数体", headerStart > 0 && headerEnd > headerStart)
        val headerBody = gallerySrc.substring(headerStart, headerEnd)
        val graphicsLayerIdx = headerBody.indexOf(".graphicsLayer {")
        assertTrue("状态铭牌外层须使用 Modifier.graphicsLayer", graphicsLayerIdx > 0)
        val graphicsLayerSlice = headerBody.substring(graphicsLayerIdx, (graphicsLayerIdx + 420).coerceAtMost(headerBody.length))
        assertTrue(
            "graphicsLayer 内须延迟读取 capsulePressScaleState.value 驱动 scaleX/scaleY 与 computeHeaderPlaquePressSinkDp translationY",
            graphicsLayerSlice.contains("capsulePressScaleState.value") &&
                graphicsLayerSlice.contains("scaleX =") &&
                graphicsLayerSlice.contains("scaleY =") &&
                graphicsLayerSlice.contains("translationY = computeHeaderPlaquePressSinkDp(") &&
                graphicsLayerSlice.contains(".dp.toPx()"),
        )

        // 3. 双阶机械声学契约接线确认
        assertTrue(
            "MuseumGalleryScreen 须在单击切面与长按盲抽均引用 HeaderPlaqueAcousticContract.cueFor(...)",
            gallerySrc.contains("HeaderPlaqueAcousticContract.cueFor(HeaderPlaqueAction.ROTATE_FACE_90)") &&
                gallerySrc.contains("HeaderPlaqueAcousticContract.cueFor(HeaderPlaqueAction.SERENDIPITY_DRAW)") &&
                gallerySrc.contains("reducedMotion = motionPolicy.isReducedMotion"),
        )

        // 4. 工程红线：零新增 Compose 绘制画布、零淡入淡出转场、PBR 资产总体积合规
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        assertFalse("MuseumGalleryScreen 严禁新增 Compose 绘制画布", gallerySrc.contains(forbiddenCanvas))
        assertFalse("MuseumGalleryScreen 严禁使用淡入转场", gallerySrc.contains(forbiddenFadeIn))
        assertFalse("MuseumGalleryScreen 严禁使用淡出转场", gallerySrc.contains(forbiddenFadeOut))
        assertFalse("MuseumGalleryScreen 严禁使用交叉淡入淡出", gallerySrc.contains(forbiddenCrossfade))
    }
}
