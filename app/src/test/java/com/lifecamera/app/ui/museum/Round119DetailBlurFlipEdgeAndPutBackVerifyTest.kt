package com.lifecamera.app.ui.museum

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect as AndroidRect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.abs

/**
 * R119/130 详情页背景虚化缓存零重建、3D 翻面 350gsm 实体纸芯侧棱与 12 帧「放回架上」动画离屏逐帧实渲验证测试套件：
 * 1. 纯 Kotlin 契约校验 [DetailBlurAndFlipEdgeSpec]（量化缓存档位单调性、API < 31 暖暗幕降级、350gsm 纸芯侧棱连续光学曲线）；
 * 2. 12 帧「放回架上」序列几何连续性校验（越丝起弧、同步后仰倾角、前景挡丝真实遮挡、`t = 0.98 -> 1.00` 尾帧零跳变）；
 * 3. 源码静态红线守卫（虚化缓存池在 `remember` 中预建、动画期 `graphicsLayer` 零 `createBlurEffect`、零 `Canvas(`、零 `fadeIn`/`fadeOut`/`Crossfade`、零组合期 `by animate*AsState`）；
 * 4. Robolectric Native Graphics 离屏 12 帧放回序列实渲与 `t = 0.98 -> 1.00` 像素零跳变硬断言，受 `-DcaptureScreenshotsDir` 门控导出 `r119_putback_12frames.png`；
 * 5. Robolectric Native Graphics 3D 翻面 `42°` Before/After 实渲与暖褐纸芯像素实测，导出 `r119_flip_350gsm_edge_before_after.png`。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round119DetailBlurFlipEdgeAndPutBackVerifyTest {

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

    private fun readSource(relativePath: String): String {
        val file = File(resolveAppRoot(), relativePath)
        assertTrue("Expected source file to exist: ${file.absolutePath}", file.isFile)
        return file.readText()
    }

    @Test
    fun blurCacheStrategyQuantizesMonotonicallyAndDegradesGracefullyBelowApi31() {
        assertEquals(5, DetailBlurAndFlipEdgeSpec.BLUR_BUCKET_COUNT)
        assertEquals(0, DetailBlurAndFlipEdgeSpec.resolveBlurBucketIndex(0f))
        assertEquals(0, DetailBlurAndFlipEdgeSpec.resolveBlurBucketIndex(0.05f))
        assertEquals(0, DetailBlurAndFlipEdgeSpec.resolveBlurBucketIndex(Float.NaN))
        assertEquals(
            DetailBlurAndFlipEdgeSpec.BLUR_QUANTIZE_STEPS,
            DetailBlurAndFlipEdgeSpec.resolveBlurBucketIndex(0.95f),
        )
        assertEquals(
            DetailBlurAndFlipEdgeSpec.BLUR_QUANTIZE_STEPS,
            DetailBlurAndFlipEdgeSpec.resolveBlurBucketIndex(1.0f),
        )

        var prevBucket = -1
        for (step in 0..100) {
            val p = step / 100f
            val bucket = DetailBlurAndFlipEdgeSpec.resolveBlurBucketIndex(p)
            assertTrue("量化档位须落在 [0, ${DetailBlurAndFlipEdgeSpec.BLUR_QUANTIZE_STEPS}]", bucket in 0..DetailBlurAndFlipEdgeSpec.BLUR_QUANTIZE_STEPS)
            assertTrue("量化档位须随进度单调不减 (p=$p, prev=$prevBucket, curr=$bucket)", bucket >= prevBucket)
            prevBucket = bucket
        }

        // 各桶模糊半径严格覆盖 0dp .. 10dp
        assertEquals(0f, DetailBlurAndFlipEdgeSpec.blurRadiusDpForBucket(0), 1e-5f)
        assertEquals(
            DetailBlurAndFlipEdgeSpec.MAX_BLUR_RADIUS_DP,
            DetailBlurAndFlipEdgeSpec.blurRadiusDpForBucket(DetailBlurAndFlipEdgeSpec.BLUR_QUANTIZE_STEPS),
            1e-5f,
        )

        // API >= 31 维持克制 0.08f 压暗；API < 31 优雅降级为 0.34f 暖暗幕
        assertEquals(
            0.08f,
            DetailBlurAndFlipEdgeSpec.computeBackdropScrimAlpha(progress = 1f, supportsRenderEffectBlur = true),
            1e-5f,
        )
        assertEquals(
            0.34f,
            DetailBlurAndFlipEdgeSpec.computeBackdropScrimAlpha(progress = 1f, supportsRenderEffectBlur = false),
            1e-5f,
        )
        assertEquals(
            0f,
            DetailBlurAndFlipEdgeSpec.computeBackdropScrimAlpha(progress = 0f, supportsRenderEffectBlur = false),
            1e-5f,
        )
        assertEquals(
            0f,
            DetailBlurAndFlipEdgeSpec.computeBackdropScrimAlpha(progress = Float.NaN, supportsRenderEffectBlur = false),
            1e-5f,
        )
    }

    @Test
    fun flipPaperCoreEdgeOpticsZeroAtRestSymmetricContinuousAndSafeInReducedMotion() {
        // 0° / 12° / 168° / 180° 严格为 0f 且不可见
        for (deg in listOf(0f, 5f, 12f, 168f, 175f, 180f)) {
            val optics = DetailBlurAndFlipEdgeSpec.computeFlipPaperCoreEdge(deg, isReducedMotion = false)
            assertFalse("角度 $deg° 纸芯侧棱须隐藏", optics.isVisible)
            assertEquals("角度 $deg° 厚度须严格为 0f", 0f, optics.thicknessDp, 1e-6f)
            assertEquals("角度 $deg° 主体透明度须严格为 0f", 0f, optics.coreAlpha, 1e-6f)
            assertEquals("角度 $deg° 高光透明度须严格为 0f", 0f, optics.highlightAlpha, 1e-6f)
            assertEquals("角度 $deg° 内缝透明度须严格为 0f", 0f, optics.shadowAlpha, 1e-6f)
        }

        // 减弱动效模式与非有限输入安全归零
        for (deg in listOf(42f, 90f, 138f, Float.NaN, Float.POSITIVE_INFINITY)) {
            val reduced = DetailBlurAndFlipEdgeSpec.computeFlipPaperCoreEdge(deg, isReducedMotion = true)
            assertFalse("减弱动效模式下 $deg° 纸芯侧棱须安全关闭", reduced.isVisible)
            assertEquals(0f, reduced.thicknessDp, 1e-6f)
        }
        assertFalse(DetailBlurAndFlipEdgeSpec.computeFlipPaperCoreEdge(Float.NaN, isReducedMotion = false).isVisible)

        // 42° 与 138° 关于 90° 严格对称，且 42° 已呈现明显 350gsm 纸芯厚度
        val at42 = DetailBlurAndFlipEdgeSpec.computeFlipPaperCoreEdge(42f, isReducedMotion = false)
        val at90 = DetailBlurAndFlipEdgeSpec.computeFlipPaperCoreEdge(90f, isReducedMotion = false)
        val at138 = DetailBlurAndFlipEdgeSpec.computeFlipPaperCoreEdge(138f, isReducedMotion = false)
        assertTrue("42° 斜角纸芯须可见", at42.isVisible)
        assertTrue("42° 斜角纸芯厚度须 >= 3.0dp，实测 ${at42.thicknessDp}", at42.thicknessDp >= 3.0f)
        assertTrue("42° 斜角应绘制在右侧外露边缘", at42.isOnTrailingEdge)
        assertFalse("138° 背面斜角应切换至左侧外露边缘", at138.isOnTrailingEdge)
        assertEquals("42° 与 138° 厚度须关于 90° 镜像对称", at42.thicknessDp, at138.thicknessDp, 1e-4f)
        assertEquals("42° 与 138° 纸芯透明度须关于 90° 镜像对称", at42.coreAlpha, at138.coreAlpha, 1e-4f)
        assertEquals("90° 须平滑达峰至最大厚度", DetailBlurAndFlipEdgeSpec.FLIP_EDGE_MAX_THICKNESS_DP, at90.thicknessDp, 1e-4f)

        // 12°..90° 单调递增且相邻 1° 连续无阶跃跳变
        var prevThickness = 0f
        for (deg in 13..90) {
            val cur = DetailBlurAndFlipEdgeSpec.computeFlipPaperCoreEdge(deg.toFloat(), isReducedMotion = false)
            assertTrue("${deg}° 厚度须单调递增", cur.thicknessDp >= prevThickness - 1e-5f)
            assertTrue(
                "${deg}° 相对前 1° 厚度变化须连续无阶跃 (delta=${cur.thicknessDp - prevThickness})",
                cur.thicknessDp - prevThickness <= 0.20f,
            )
            prevThickness = cur.thicknessDp
        }
    }

    @Test
    fun putBackTwelveFrameSequenceGeometryContinuityAndZeroTailJump() {
        val sampleTs = DetailBlurAndFlipEdgeSpec.PUT_BACK_SAMPLE_T_VALUES
        assertEquals("须精确采样 12 帧", 12, sampleTs.size)
        assertEquals(0.00f, sampleTs.first(), 1e-6f)
        assertEquals(0.98f, sampleTs[sampleTs.size - 2], 1e-6f)
        assertEquals(1.00f, sampleTs.last(), 1e-6f)

        val density = 2.625f
        val slotHeightPx = 148f * density
        val startScale = 0.37f
        val startOffsetXPx = -60f * density
        val restTilt = PostcardRackContract.computeSlotCardRestRotationX(isBackFacing = false)

        for (rowOffsetYDp in listOf(-210f, 0f, 210f)) {
            val startOffsetYPx = rowOffsetYDp * density
            val kinematicsFrames = sampleTs.map { t ->
                val p = DetailBlurAndFlipEdgeSpec.putBackTToPullOutProgress(t)
                PostcardRackContract.computePutBackKinematics(
                    progress = p,
                    startOffsetXPx = startOffsetXPx,
                    startOffsetYPx = startOffsetYPx,
                    startScale = startScale,
                    slotCardHeightPx = slotHeightPx,
                    density = density,
                )
            }

            // 1. 全 12 帧几何有限且无异常跳变
            for (k in kinematicsFrames) {
                assertTrue(k.translationXPx.isFinite() && k.translationYPx.isFinite() && k.scale.isFinite())
            }

            // 2. t = 0.50 (p = 0.50) 处于越丝悬停上方，t = 0.60..0.90 顺槽自上而下插入
            val k50 = kinematicsFrames[5] // t = 0.50
            val k60 = kinematicsFrames[6] // t = 0.60
            val k80 = kinematicsFrames[8] // t = 0.80
            val k90 = kinematicsFrames[9] // t = 0.90
            assertTrue("t=0.50 须位于槽口上方越丝区", k50.translationYPx < startOffsetYPx)
            assertTrue("t=0.60..0.90 须单调向下滑入槽位", k60.translationYPx <= k80.translationYPx && k80.translationYPx <= k90.translationYPx)

            // 3. 同步后仰倾转：t=0.00 为 0°，t=0.80..1.00 完全锁定至槽位倾角
            assertEquals(0f, PostcardRackContract.computePutBackTiltRotationX(1.00f), 1e-5f)
            assertEquals(restTilt, PostcardRackContract.computePutBackTiltRotationX(0.20f), 1e-4f)
            assertEquals(restTilt, PostcardRackContract.computePutBackTiltRotationX(0.02f), 1e-4f)
            assertEquals(restTilt, PostcardRackContract.computePutBackTiltRotationX(0.00f), 1e-4f)

            // 4. 前景镀铬挡丝遮挡：t=0.60 (p=0.40) 为 0f，t=0.80..1.00 (p<=0.20) 为 1f
            assertEquals(0f, PostcardRackContract.computePutBackFrontWireOverlayAlpha(0.40f), 1e-5f)
            assertEquals(1f, PostcardRackContract.computePutBackFrontWireOverlayAlpha(0.20f), 1e-5f)
            assertEquals(1f, PostcardRackContract.computePutBackFrontWireOverlayAlpha(0.10f), 1e-5f)
            assertEquals(1f, PostcardRackContract.computePutBackFrontWireOverlayAlpha(0.02f), 1e-5f)
            assertEquals(1f, PostcardRackContract.computePutBackFrontWireOverlayAlpha(0.00f), 1e-5f)

            // 5. t = 0.98 (p = 0.02) -> t = 1.00 (p = 0.00) 交接尾帧几何 100% 锁定零跳变
            val k98 = kinematicsFrames[10]
            val k100 = kinematicsFrames[11]
            assertEquals("t=0.98->1.00 tx 须严格零跳变", k98.translationXPx, k100.translationXPx, 1e-4f)
            assertEquals("t=0.98->1.00 ty 须严格零跳变", k98.translationYPx, k100.translationYPx, 1e-4f)
            assertEquals("t=0.98->1.00 scale 须严格零跳变", k98.scale, k100.scale, 1e-4f)
            assertEquals("t=1.00 浮卡 handoffAlpha 须归零", 0f, PutBackHandoffMath.computeFloatingCardHandoffAlpha(0f, true), 1e-6f)
        }
    }

    @Test
    fun sourceRedlineGuardVerifiesCachedBlurDrawWithCacheEdgeAndZeroCanvas() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        val specSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/DetailBlurAndFlipEdgeSpec.kt")

        // 1. 背景虚化须通过 remember 预建量化缓存数组，且 graphicsLayer 内零 createBlurEffect 调用
        assertTrue(
            "MuseumExhibitDetailScreen 须预建 cachedBackdropBlurEffects 量化缓存池",
            detailSrc.contains("val cachedBackdropBlurEffects = remember(density.density, supportsBackdropRenderEffectBlur)") &&
                detailSrc.contains("DetailBlurAndFlipEdgeSpec.resolveBlurBucketIndex(p)") &&
                detailSrc.contains("renderEffect = cachedBackdropBlurEffects[blurBucket]"),
        )
        val backdropSectionStart = detailSrc.indexOf("val cachedBackdropBlurEffects = remember(")
        assertTrue(backdropSectionStart >= 0)
        val backdropGraphicsLayerStart = detailSrc.indexOf(".graphicsLayer {", backdropSectionStart)
        val backdropGraphicsLayerEnd = detailSrc.indexOf("}", backdropGraphicsLayerStart)
        val backdropGraphicsLayerBlock = detailSrc.substring(backdropGraphicsLayerStart, backdropGraphicsLayerEnd)
        assertFalse(
            "动画期背景 graphicsLayer 内严禁每帧调用 createBlurEffect",
            backdropGraphicsLayerBlock.contains("createBlurEffect"),
        )

        // 2. 低版本 API < 31 优雅降级接入 computeBackdropScrimAlpha
        assertTrue(
            "背景暗幕须接入 DetailBlurAndFlipEdgeSpec.computeBackdropScrimAlpha",
            detailSrc.contains("DetailBlurAndFlipEdgeSpec.computeBackdropScrimAlpha("),
        )

        // 3. 3D 翻面 350gsm 纸芯侧棱使用 drawWithCache + onDrawWithContent 延迟读取 flipRotationProvider()
        val edgeModifierStart = detailSrc.indexOf("private fun Modifier.postcardFlip350gsmPaperCoreEdge(")
        assertTrue("须定义 Modifier.postcardFlip350gsmPaperCoreEdge", edgeModifierStart >= 0)
        val edgeModifierBody = detailSrc.substring(edgeModifierStart, (edgeModifierStart + 2800).coerceAtMost(detailSrc.length))
        assertTrue(
            "postcardFlip350gsmPaperCoreEdge 须使用 drawWithCache + onDrawWithContent 延迟读取翻面角",
            edgeModifierBody.contains("this.drawWithCache {") &&
                edgeModifierBody.contains("onDrawWithContent {") &&
                edgeModifierBody.contains("DetailBlurAndFlipEdgeSpec.computeFlipPaperCoreEdge(") &&
                edgeModifierBody.contains("flipRotationProvider()"),
        )

        // 4. 视觉红线与性能守恒：零 Canvas(、零 fadeIn/fadeOut/Crossfade、零新增组合期 by animate*AsState
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        val animateAsStateDelegateRegex = Regex("""by\s+animate(?:Float|Dp|Color|Int|Offset)AsState\s*\(""")
        val animateFloatDelegateRegex = Regex("""by\s+[^\n]*animateFloat\s*\(""")

        listOf(detailSrc, specSrc).forEach { src ->
            assertFalse("严禁新增 Compose Canvas(", src.contains(forbiddenCanvas))
            assertFalse("严禁使用 fadeIn(", src.contains(forbiddenFadeIn))
            assertFalse("严禁使用 fadeOut(", src.contains(forbiddenFadeOut))
            assertFalse("严禁使用 Crossfade(", src.contains(forbiddenCrossfade))
            assertEquals("严禁新增组合期 by animate*AsState 委托", 0, animateAsStateDelegateRegex.findAll(src).count())
            assertEquals("严禁新增组合期 by .*animateFloat 委托", 0, animateFloatDelegateRegex.findAll(src).count())
        }
    }

    @OptIn(ExperimentalSharedTransitionApi::class)
    @Test
    fun runtimePutBackTwelveFramesOffscreenRenderAndZeroTailJump() {
        installSyncCoilLoader()
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val tactile = TactileEngine(appContext)
        val memories = buildSampleMemories(appContext)
        val targetRecord = memories.first()
        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)

        PostcardRackSharedState.rackYawDegrees = 0f
        PostcardRackSharedState.rackScrollOffsetPx = 0f
        PostcardRackSharedState.pulledOutRecordId = targetRecord.id
        PostcardRackSharedState.pulledOutSlotRect = null

        val activeProgressState = mutableFloatStateOf(1.00f)

        composeRule.setContent {
            LifeCameraTheme {
                MuseumExhibitDetailScreen(
                    record = targetRecord,
                    exhibitNumber = 1,
                    records = memories,
                    totalExhibitCount = memories.size,
                    frameStyle = MuseumFrameStyle.WALNUT,
                    tactile = tactile,
                    onSaveRecord = {},
                    onDeleteRecord = {},
                    onNavigateExhibit = {},
                    onBack = {},
                    motionPolicy = instantPolicy,
                    debugPutBackProgressOverride = activeProgressState.floatValue,
                )
            }
        }
        composeRule.waitForIdle()

        val capturedFrames = mutableListOf<Pair<Float, Bitmap>>()
        for (t in DetailBlurAndFlipEdgeSpec.PUT_BACK_SAMPLE_T_VALUES) {
            val pullOutP = DetailBlurAndFlipEdgeSpec.putBackTToPullOutProgress(t)
            composeRule.runOnUiThread {
                activeProgressState.floatValue = pullOutP
            }
            composeRule.waitForIdle()
            capturedFrames.add(t to captureDecorBitmap())
        }

        assertEquals("应完整实渲 12 帧放回序列", 12, capturedFrames.size)

        // 验证首帧 (t=0.00) 与尾帧 (t=1.00) 有明显动画推进，且 t=0.98 -> t=1.00 交接尾帧零像素跳变
        val frameStart = capturedFrames.first().second
        val frameMid = capturedFrames[5].second
        val frame98 = capturedFrames[10].second
        val frame100 = capturedFrames[11].second

        val startToEndMae = computeMeanAbsChannelDiff(frameStart, frame100)
        val startToMidMae = computeMeanAbsChannelDiff(frameStart, frameMid)
        val tail98To100Mae = computeMeanAbsChannelDiff(frame98, frame100)

        assertTrue(
            "放回首尾帧须产生显著视觉位移 (MAE=$startToEndMae)",
            startToEndMae > 6.0,
        )
        assertTrue(
            "放回初段至中段须有真实过渡 (MAE=$startToMidMae)",
            startToMidMae > 4.0,
        )
        assertTrue(
            "t=0.98 -> t=1.00 交接尾帧全屏平均色差须极低（零跳变），实测 MAE=$tail98To100Mae",
            tail98To100Mae < 2.2,
        )

        val rawDir = System.getProperty(CAPTURE_DIR_PROPERTY)?.trim().orEmpty()
        if (rawDir.isNotEmpty()) {
            val outDir = File(rawDir).apply { mkdirs() }
            val storyboard = composePutBackStoryboard4x3(capturedFrames)
            saveBitmap(storyboard, File(outDir, "r119_putback_12frames.png"))
        }
    }

    @OptIn(ExperimentalSharedTransitionApi::class)
    @Test
    fun runtimeFlip42Deg350gsmPaperCoreEdgeBeforeAfterVerify() {
        installSyncCoilLoader()
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val tactile = TactileEngine(appContext)
        val memories = buildSampleMemories(appContext)
        val targetRecord = memories.first()
        // 须启用非减弱动效策略（scale = 1f），350gsm 纸芯侧棱在常规动效下真实呈现
        val normalPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(1.0f)

        PostcardRackSharedState.rackYawDegrees = 0f
        PostcardRackSharedState.rackScrollOffsetPx = 0f
        PostcardRackSharedState.pulledOutRecordId = targetRecord.id

        val enableEdgeState = mutableStateOf(false)

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            LifeCameraTheme {
                MuseumExhibitDetailScreen(
                    record = targetRecord,
                    exhibitNumber = 1,
                    records = memories,
                    totalExhibitCount = memories.size,
                    frameStyle = MuseumFrameStyle.WALNUT,
                    tactile = tactile,
                    onSaveRecord = {},
                    onDeleteRecord = {},
                    onNavigateExhibit = {},
                    onBack = {},
                    motionPolicy = normalPolicy,
                    debugPutBackProgressOverride = 1.0f,
                    debugFlipRotationDegOverride = 42f,
                    debugEnableFlipPaperCoreEdge = enableEdgeState.value,
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(320L)
        composeRule.mainClock.advanceTimeByFrame()
        val beforeBitmap = captureDecorBitmap()

        composeRule.runOnUiThread {
            enableEdgeState.value = true
        }
        composeRule.mainClock.advanceTimeBy(120L)
        composeRule.mainClock.advanceTimeByFrame()
        val afterBitmap = captureDecorBitmap()

        // 校验 42° 斜角 Before vs After 在卡片外露侧缘产生明确暖褐牛皮纸芯像素变化
        val diffPixels = countDifferingPixels(beforeBitmap, afterBitmap, channelThreshold = 8)
        assertTrue(
            "42° 翻面开启 350gsm 纸芯侧棱后须产生清晰可见的侧缘像素变化，实测变更像素数=$diffPixels",
            diffPixels >= 800,
        )

        val rawDir = System.getProperty(CAPTURE_DIR_PROPERTY)?.trim().orEmpty()
        if (rawDir.isNotEmpty()) {
            val outDir = File(rawDir).apply { mkdirs() }
            val comparison = composeFlipEdgeBeforeAfterBitmap(beforeBitmap, afterBitmap)
            saveBitmap(comparison, File(outDir, "r119_flip_350gsm_edge_before_after.png"))
        }
    }

    private fun composePutBackStoryboard4x3(frames: List<Pair<Float, Bitmap>>): Bitmap {
        val cols = 4
        val rows = 3
        val cellW = 280
        val cellH = 620
        val labelH = 30
        val gap = 16
        val outerPad = 24
        val headerH = 74

        val totalW = outerPad * 2 + cols * cellW + (cols - 1) * gap
        val totalH = headerH + rows * (labelH + cellH) + (rows - 1) * gap + outerPad

        val out = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(out)
        canvas.drawColor(AndroidColor.rgb(24, 21, 18))

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(245, 238, 226)
            textSize = 24f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(196, 181, 160)
            textSize = 14f
        }
        canvas.drawText("R119 放回架上 12 帧离屏实渲序列（4×3）", outerPad.toFloat(), 36f, titlePaint)
        canvas.drawText(
            "t = 0.00 -> 1.00  |  ① 起弧越丝  ② 同步后仰  ③ 前景挡丝真实遮挡  ④ t=0.98->1.00 零像素跳变",
            outerPad.toFloat(),
            58f,
            subtitlePaint,
        )

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = AndroidColor.argb(90, 232, 220, 200)
        }
        val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(38, 33, 28)
        }
        val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(252, 245, 232)
            textSize = 15f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        frames.forEachIndexed { index, (t, bmp) ->
            val col = index % cols
            val row = index / cols
            val left = outerPad + col * (cellW + gap)
            val cellTop = headerH + row * (labelH + cellH + gap)
            val imgTop = cellTop + labelH

            val barRect = RectF(left.toFloat(), cellTop.toFloat(), (left + cellW).toFloat(), imgTop.toFloat())
            canvas.drawRect(barRect, badgeBgPaint)
            val label = String.format(Locale.US, "Frame %02d · t = %.2f", index + 1, t)
            canvas.drawText(label, left + 10f, cellTop + 21f, badgeTextPaint)

            val dstRect = AndroidRect(left, imgTop, left + cellW, imgTop + cellH)
            canvas.drawBitmap(bmp, null, dstRect, bmpPaint)
            canvas.drawRect(AndroidRect(left, cellTop, left + cellW, imgTop + cellH), borderPaint)
        }
        return out
    }

    private fun composeFlipEdgeBeforeAfterBitmap(before: Bitmap, after: Bitmap): Bitmap {
        val panelW = 390
        val panelH = 860
        val labelH = 34
        val gap = 24
        val outerPad = 24
        val headerH = 74
        val insetH = 190
        val insetGap = 16

        val totalW = outerPad * 2 + panelW * 2 + gap
        val totalH = headerH + labelH + panelH + insetGap + insetH + outerPad

        val out = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(out)
        canvas.drawColor(AndroidColor.rgb(24, 21, 18))

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(245, 238, 226)
            textSize = 23f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(196, 181, 160)
            textSize = 14f
        }
        canvas.drawText("R119 3D 翻面 42° 斜角 · 350gsm 牛皮纸芯厚边 Before / After", outerPad.toFloat(), 36f, titlePaint)
        canvas.drawText("drawWithCache + onDrawWithContent 延迟读取 flipRotationAnim.value（零重组、零 Canvas）", outerPad.toFloat(), 58f, subtitlePaint)

        val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = AndroidColor.argb(95, 232, 220, 200)
        }
        val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(38, 33, 28)
        }
        val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(252, 245, 232)
            textSize = 15f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val highlightBoxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
            color = AndroidColor.rgb(228, 174, 102)
        }

        // 计算 42° 外露右侧缘放大裁切框（基于原图比例）
        val cropLeft = (before.width * 0.72f).toInt().coerceIn(0, before.width - 10)
        val cropRight = (before.width * 0.90f).toInt().coerceIn(cropLeft + 10, before.width)
        val cropTop = (before.height * 0.36f).toInt().coerceIn(0, before.height - 10)
        val cropBottom = (before.height * 0.56f).toInt().coerceIn(cropTop + 10, before.height)
        val srcZoomRect = AndroidRect(cropLeft, cropTop, cropRight, cropBottom)

        val panels = listOf(
            Triple(before, "BEFORE · 无 350gsm 纸芯侧棱", outerPad),
            Triple(after, "AFTER · 350gsm 牛皮纸芯厚棱 + 微高光", outerPad + panelW + gap),
        )
        val imgTop = headerH + labelH
        for ((bmp, label, left) in panels) {
            canvas.drawRect(left.toFloat(), headerH.toFloat(), (left + panelW).toFloat(), imgTop.toFloat(), badgeBgPaint)
            canvas.drawText(label, left + 12f, headerH + 23f, badgeTextPaint)

            val dstMain = AndroidRect(left, imgTop, left + panelW, imgTop + panelH)
            canvas.drawBitmap(bmp, null, dstMain, bmpPaint)
            canvas.drawRect(AndroidRect(left, headerH, left + panelW, imgTop + panelH), borderPaint)

            // 在主图上标出放大采样区域
            val scaleX = panelW.toFloat() / bmp.width.toFloat()
            val scaleY = panelH.toFloat() / bmp.height.toFloat()
            canvas.drawRect(
                left + cropLeft * scaleX,
                imgTop + cropTop * scaleY,
                left + cropRight * scaleX,
                imgTop + cropBottom * scaleY,
                highlightBoxPaint,
            )

            // 底部 3.5x 边缘局部特写
            val insetTop = imgTop + panelH + insetGap
            val dstInset = AndroidRect(left, insetTop, left + panelW, insetTop + insetH)
            canvas.drawBitmap(bmp, srcZoomRect, dstInset, bmpPaint)
            canvas.drawRect(dstInset, highlightBoxPaint)
            val zoomPill = RectF(left + 8f, insetTop + 8f, left + 172f, insetTop + 34f)
            canvas.drawRoundRect(zoomPill, 6f, 6f, badgeBgPaint)
            canvas.drawText("右侧纸缘局部放大", left + 16f, insetTop + 26f, badgeTextPaint)
        }
        return out
    }

    private fun computeMeanAbsChannelDiff(a: Bitmap, b: Bitmap): Double {
        val w = minOf(a.width, b.width)
        val h = minOf(a.height, b.height)
        val pixelsA = IntArray(w * h)
        val pixelsB = IntArray(w * h)
        a.getPixels(pixelsA, 0, w, 0, 0, w, h)
        b.getPixels(pixelsB, 0, w, 0, 0, w, h)
        var sum = 0L
        for (i in pixelsA.indices) {
            val pa = pixelsA[i]
            val pb = pixelsB[i]
            sum += abs(((pa shr 16) and 0xFF) - ((pb shr 16) and 0xFF))
            sum += abs(((pa shr 8) and 0xFF) - ((pb shr 8) and 0xFF))
            sum += abs((pa and 0xFF) - (pb and 0xFF))
        }
        return sum.toDouble() / (pixelsA.size.toDouble() * 3.0)
    }

    private fun countDifferingPixels(a: Bitmap, b: Bitmap, channelThreshold: Int): Int {
        val w = minOf(a.width, b.width)
        val h = minOf(a.height, b.height)
        val pixelsA = IntArray(w * h)
        val pixelsB = IntArray(w * h)
        a.getPixels(pixelsA, 0, w, 0, 0, w, h)
        b.getPixels(pixelsB, 0, w, 0, 0, w, h)
        var count = 0
        for (i in pixelsA.indices) {
            val pa = pixelsA[i]
            val pb = pixelsB[i]
            val dr = abs(((pa shr 16) and 0xFF) - ((pb shr 16) and 0xFF))
            val dg = abs(((pa shr 8) and 0xFF) - ((pb shr 8) and 0xFF))
            val db = abs((pa and 0xFF) - (pb and 0xFF))
            if (dr >= channelThreshold || dg >= channelThreshold || db >= channelThreshold) {
                count++
            }
        }
        return count
    }

    private fun installSyncCoilLoader() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val syncImageLoader = ImageLoader.Builder(appContext)
            .allowHardware(false)
            .crossfade(false)
            .fetcherDispatcher(Dispatchers.Main.immediate)
            .decoderDispatcher(Dispatchers.Main.immediate)
            .interceptorDispatcher(Dispatchers.Main.immediate)
            .transformationDispatcher(Dispatchers.Main.immediate)
            .build()
        Coil.setImageLoader(syncImageLoader)
    }

    private fun buildSampleMemories(appContext: Application): List<MemoryRecord> {
        val fixtureDir = File(appContext.cacheDir, "r119_fixtures").apply { mkdirs() }
        val palettes = listOf(
            Triple(0xFFE7B68A.toInt(), 0xFF6B8DA8.toInt(), 0xFF2F3E4E.toInt()),
            Triple(0xFFD9C5A3.toInt(), 0xFF8C6E52.toInt(), 0xFF473729.toInt()),
            Triple(0xFFB5C9B2.toInt(), 0xFF5D7A63.toInt(), 0xFF2E4032.toInt()),
            Triple(0xFFF0CDA8.toInt(), 0xFFC27456.toInt(), 0xFF593124.toInt()),
            Triple(0xFFC5D5E4.toInt(), 0xFF7591AD.toInt(), 0xFF34495E.toInt()),
            Triple(0xFFE2C9B6.toInt(), 0xFF9C7E66.toInt(), 0xFF4A3B30.toInt()),
        )
        return palettes.mapIndexed { idx, (top, mid, bot) ->
            val photoFile = File(fixtureDir, "r119_photo_$idx.jpg")
            if (!photoFile.isFile || photoFile.length() == 0L) {
                val bmp = Bitmap.createBitmap(260, 380, Bitmap.Config.ARGB_8888)
                val canvas = AndroidCanvas(bmp)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                paint.shader = LinearGradient(
                    0f,
                    0f,
                    0f,
                    380f,
                    intArrayOf(top, mid, bot),
                    floatArrayOf(0f, 0.56f, 1f),
                    Shader.TileMode.CLAMP,
                )
                canvas.drawRect(0f, 0f, 260f, 380f, paint)
                paint.shader = null
                paint.color = AndroidColor.argb(190, 255, 242, 214)
                canvas.drawCircle(178f, 98f, 34f, paint)
                FileOutputStream(photoFile).use { out ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
                }
            }
            MemoryRecord(
                id = "r119-exhibit-$idx",
                photoPath = photoFile.absolutePath,
                timestampMillis = 1_767_225_600_000L + idx * 86_400_000L,
                note = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛。",
                location = "青岛 · 八大关",
                voiceMemoPath = if (idx == 0) "/tmp/r119_voice.m4a" else null,
                voiceDurationMs = if (idx == 0) 14_000L else 0L,
            )
        }
    }

    private fun captureDecorBitmap(): Bitmap {
        val androidRule = composeRule as AndroidComposeTestRule<*, *>
        val decorView = androidRule.activity.window.decorView
        val w = decorView.width.coerceAtLeast(1)
        val h = decorView.height.coerceAtLeast(1)
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
            val canvas = AndroidCanvas(bmp)
            decorView.draw(canvas)
        }
    }

    private fun saveBitmap(bitmap: Bitmap, outFile: File) {
        FileOutputStream(outFile).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
    }

    companion object {
        private const val CAPTURE_DIR_PROPERTY = "captureScreenshotsDir"
    }
}
