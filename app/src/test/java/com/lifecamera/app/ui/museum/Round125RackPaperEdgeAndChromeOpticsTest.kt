package com.lifecamera.app.ui.museum

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint as AndroidPaint
import android.graphics.Rect as AndroidRect
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.ui.theme.LifeCameraTheme
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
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

/**
 * R125/130（3D 明信片书架白底小角度 350gsm 厚边对比度校准、镀铬金属丝双频高光与暖阳墙柔和落影）测试与实渲回归套件：
 * 1. 纯 Kotlin 光学契约：`RackPaperEdgeAndChromeOpticsSpec` 0°..90° 连续性、零阶跃跳变、0°/18° 对比度加强与非有限值安全回退；
 * 2. R117 热降级门控：`FULL / MODERATE_TRIMMED / SEVERE_GUARD` 三档单调收敛，高热态自动关闭落墙软影与次级微影；
 * 3. 15 帧零重组守恒：连续推进偏航角跨越 18° 与切换热状态等级时，验证 `PostcardRack3D` 与 4 面零额外重组；
 * 4. Robolectric Native Graphics 亮白底实拍明信片 0° 正视与 18° 斜视 Before/After 实渲对比与微距截图落盘；
 * 5. 静态源码红线：零 Compose 绘制画布、零淡入淡出转场、零组合期 `by animate*AsState`、全仓 PBR `< 1.5 MB`。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round125RackPaperEdgeAndChromeOpticsTest {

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
        assertTrue("源码文件须存在: ${file.absolutePath}", file.isFile)
        return file.readText()
    }

    /**
     * 生成高明度/亮白底实拍风格明信片（雪景/美术馆白墙/云朵海面等高调画面），用于精准核验 0°/18° 白底 350gsm 厚边存在感。
     */
    private fun createHighKeyWhitePhoto(name: String, topColor: Int, midColor: Int, botColor: Int, accentColor: Int): String {
        val file = File(appContext.cacheDir, name)
        val bmp = Bitmap.createBitmap(260, 360, Bitmap.Config.ARGB_8888)
        val c = AndroidCanvas(bmp)
        val p = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                0f,
                260f,
                360f,
                intArrayOf(topColor, midColor, botColor),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        c.drawRect(0f, 0f, 260f, 360f, p)
        // 画面中央点缀极克制的高明度构图元素，四周边缘严格保持纯白/亮奶白高明度
        val accentPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
        }
        c.drawCircle(130f, 168f, 34f, accentPaint)
        FileOutputStream(file).use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 94, out) }
        bmp.recycle()
        return file.absolutePath
    }

    private fun buildBrightWhiteRecords(): List<MemoryRecord> {
        val p1 = createHighKeyWhitePhoto(
            "r125_white_1.jpg",
            AndroidColor.rgb(254, 253, 251),
            AndroidColor.rgb(248, 246, 242),
            AndroidColor.rgb(242, 239, 234),
            AndroidColor.argb(90, 214, 206, 194),
        )
        val p2 = createHighKeyWhitePhoto(
            "r125_white_2.jpg",
            AndroidColor.rgb(255, 255, 254),
            AndroidColor.rgb(247, 248, 250),
            AndroidColor.rgb(240, 242, 244),
            AndroidColor.argb(85, 196, 210, 222),
        )
        val p3 = createHighKeyWhitePhoto(
            "r125_white_3.jpg",
            AndroidColor.rgb(252, 250, 246),
            AndroidColor.rgb(246, 243, 238),
            AndroidColor.rgb(238, 233, 225),
            AndroidColor.argb(80, 216, 196, 174),
        )
        val p4 = createHighKeyWhitePhoto(
            "r125_white_4.jpg",
            AndroidColor.rgb(255, 254, 252),
            AndroidColor.rgb(249, 247, 243),
            AndroidColor.rgb(244, 240, 234),
            AndroidColor.argb(85, 208, 214, 204),
        )
        return listOf(
            MemoryRecord(
                id = "r125-1",
                photoPath = p1,
                note = "雪后美术馆",
                location = "札幌",
                timestampMillis = 1767264000000L,
                voiceMemoPath = "/tmp/v1.m4a",
            ),
            MemoryRecord(
                id = "r125-2",
                photoPath = p2,
                note = "晨雾海平线",
                location = "镰仓",
                timestampMillis = 1767264001000L,
                voiceMemoPath = null,
            ),
            MemoryRecord(
                id = "r125-3",
                photoPath = p3,
                note = "白瓷茶室",
                location = "京都",
                timestampMillis = 1767264002000L,
                voiceMemoPath = "/tmp/v3.m4a",
            ),
            MemoryRecord(
                id = "r125-4",
                photoPath = p4,
                note = "晴空云影",
                location = "青岛",
                timestampMillis = 1767264003000L,
                voiceMemoPath = null,
            ),
        )
    }

    private fun captureDecorBitmap(): Bitmap {
        val androidRule = composeRule as? AndroidComposeTestRule<*, *>
        return if (androidRule != null) {
            val decorView = androidRule.activity.window.decorView
            val dw = decorView.width.coerceAtLeast(1)
            val dh = decorView.height.coerceAtLeast(1)
            Bitmap.createBitmap(dw, dh, Bitmap.Config.ARGB_8888).also { bmp ->
                decorView.draw(AndroidCanvas(bmp))
            }
        } else {
            composeRule.onRoot().captureToImage().asAndroidBitmap()
        }
    }

    private fun countDifferingPixels(a: Bitmap, b: Bitmap, region: AndroidRect): Int {
        val left = region.left.coerceIn(0, minOf(a.width, b.width) - 1)
        val top = region.top.coerceIn(0, minOf(a.height, b.height) - 1)
        val right = region.right.coerceIn(left + 1, minOf(a.width, b.width))
        val bottom = region.bottom.coerceIn(top + 1, minOf(a.height, b.height))
        var diff = 0
        for (y in top until bottom) {
            for (x in left until right) {
                if (a.getPixel(x, y) != b.getPixel(x, y)) {
                    diff++
                }
            }
        }
        return diff
    }

    private fun composeLabeledGrid2x2(
        topLeft: Pair<String, Bitmap>,
        topRight: Pair<String, Bitmap>,
        bottomLeft: Pair<String, Bitmap>,
        bottomRight: Pair<String, Bitmap>,
        tileWidth: Int,
        tileHeight: Int,
    ): Bitmap {
        val headerH = 44
        val gap = 16
        val pad = 16
        val totalW = pad * 2 + tileWidth * 2 + gap
        val totalH = pad * 2 + (headerH + tileHeight) * 2 + gap
        val out = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(out)
        canvas.drawColor(AndroidColor.rgb(24, 21, 18))

        val headerBgPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(40, 35, 30)
        }
        val textPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(246, 239, 228)
            textSize = 20f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val bmpPaint = AndroidPaint(AndroidPaint.FILTER_BITMAP_FLAG)

        val tiles = listOf(
            Triple(0, 0, topLeft),
            Triple(1, 0, topRight),
            Triple(0, 1, bottomLeft),
            Triple(1, 1, bottomRight),
        )
        for ((col, row, item) in tiles) {
            val (label, bmp) = item
            val x = pad + col * (tileWidth + gap)
            val y = pad + row * (headerH + tileHeight + gap)
            canvas.drawRect(
                x.toFloat(),
                y.toFloat(),
                (x + tileWidth).toFloat(),
                (y + headerH).toFloat(),
                headerBgPaint,
            )
            canvas.drawText(label, x + 12f, y + 29f, textPaint)
            canvas.drawBitmap(
                bmp,
                AndroidRect(0, 0, bmp.width, bmp.height),
                AndroidRect(x, y + headerH, x + tileWidth, y + headerH + tileHeight),
                bmpPaint,
            )
        }
        return out
    }

    @Test
    fun specSmallAnglePaperEdgeBoostHoldsContinuityAndContrastBounds() {
        // 1. 0° 满额加强、18° 保持显著加强、32° 及大角度平滑归零且正负对称
        val w0 = RackPaperEdgeAndChromeOpticsSpec.computeSmallAngleBoostWeight(0f)
        val w18 = RackPaperEdgeAndChromeOpticsSpec.computeSmallAngleBoostWeight(18f)
        val wNeg18 = RackPaperEdgeAndChromeOpticsSpec.computeSmallAngleBoostWeight(-18f)
        val w32 = RackPaperEdgeAndChromeOpticsSpec.computeSmallAngleBoostWeight(32f)
        val w45 = RackPaperEdgeAndChromeOpticsSpec.computeSmallAngleBoostWeight(45f)

        assertEquals(1.0f, w0, 1e-6f)
        assertTrue("18° 小角度增强权重 ($w18) 须保持显著存在感 (> 0.35f)", w18 > 0.35f && w18 < 0.65f)
        assertEquals("正负偏航角权重须严格对称", w18, wNeg18, 1e-6f)
        assertEquals(0.0f, w32, 1e-6f)
        assertEquals(0.0f, w45, 1e-6f)

        // 2. 0°..90° 逐度平滑连续且单调递减，严格零阶跃跳变
        var prevW = w0
        var prevRidge = RackPaperEdgeAndChromeOpticsSpec.computePaperEdgeTopBackRidgeAlpha(0f)
        var prevKraft = RackPaperEdgeAndChromeOpticsSpec.computePaperEdgeKraftCoreDeepenAlpha(0f, 1.0f)
        var prevRim = RackPaperEdgeAndChromeOpticsSpec.computePaperEdgeOuterRimAlpha(0f)
        for (deg in 1..90) {
            val curW = RackPaperEdgeAndChromeOpticsSpec.computeSmallAngleBoostWeight(deg.toFloat())
            val curRidge = RackPaperEdgeAndChromeOpticsSpec.computePaperEdgeTopBackRidgeAlpha(deg.toFloat())
            val curKraft = RackPaperEdgeAndChromeOpticsSpec.computePaperEdgeKraftCoreDeepenAlpha(deg.toFloat(), 1.0f)
            val curRim = RackPaperEdgeAndChromeOpticsSpec.computePaperEdgeOuterRimAlpha(deg.toFloat())
            assertTrue("小角度权重在 $deg° 须单调非增且无跳变", curW <= prevW + 1e-6f && (prevW - curW) < 0.06f)
            assertTrue("顶缘后棱在 $deg° 须平滑过渡", curRidge <= prevRidge + 1e-6f && (prevRidge - curRidge) < 0.02f)
            assertTrue("牛皮纸芯加深在 $deg° 须平滑过渡", curKraft <= prevKraft + 1e-6f && (prevKraft - curKraft) < 0.02f)
            assertTrue("右/底外棱在 $deg° 须平滑过渡", curRim <= prevRim + 1e-6f && (prevRim - curRim) < 0.02f)
            prevW = curW
            prevRidge = curRidge
            prevKraft = curKraft
            prevRim = curRim
        }

        // 3. 0° 与 18° 对比度均严格高于 45° 大角度基准，同时保持克制不脏黑
        assertTrue(
            RackPaperEdgeAndChromeOpticsSpec.computePaperEdgeTopBackRidgeAlpha(0f) >
                RackPaperEdgeAndChromeOpticsSpec.computePaperEdgeTopBackRidgeAlpha(18f),
        )
        assertTrue(
            RackPaperEdgeAndChromeOpticsSpec.computePaperEdgeTopBackRidgeAlpha(18f) >
                RackPaperEdgeAndChromeOpticsSpec.computePaperEdgeTopBackRidgeAlpha(45f),
        )
        assertTrue(
            RackPaperEdgeAndChromeOpticsSpec.computePaperEdgeKraftCoreDeepenAlpha(0f, 1.0f) >
                RackPaperEdgeAndChromeOpticsSpec.computePaperEdgeKraftCoreDeepenAlpha(0f, 0.75f),
        )
        assertEquals(
            "外层暖棉纸 (0.20f) 保持象牙白通透，不叠加牛皮压暗",
            0f,
            RackPaperEdgeAndChromeOpticsSpec.computePaperEdgeKraftCoreDeepenAlpha(0f, 0.20f),
            1e-6f,
        )

        // 4. 非有限输入安全回退
        for (bad in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            assertEquals(0f, RackPaperEdgeAndChromeOpticsSpec.computeSmallAngleBoostWeight(bad), 1e-6f)
            assertEquals(0f, RackPaperEdgeAndChromeOpticsSpec.computePaperEdgeKraftCoreDeepenAlpha(bad, 1.0f), 1e-6f)
            assertEquals(0f, RackPaperEdgeAndChromeOpticsSpec.computePaperEdgeKraftCoreDeepenAlpha(0f, bad), 1e-6f)
        }
    }

    @Test
    fun thermalBudgetGatingMonotonicallyScalesChromeAndWallShadow() {
        val full = RackThermalPerformanceContract.FULL_BUDGET
        val moderate = RackThermalPerformanceContract.MODERATE_TRIMMED_BUDGET
        val severe = RackThermalPerformanceContract.SEVERE_GUARD_BUDGET

        // 1. 镀铬双频柱面高光热门控
        val chromeFull = RackPaperEdgeAndChromeOpticsSpec.computeChromeDualFrequencyHighlight(0.75f, 0.98f, full)
        val chromeModerate = RackPaperEdgeAndChromeOpticsSpec.computeChromeDualFrequencyHighlight(0.75f, 0.98f, moderate)
        val chromeSevere = RackPaperEdgeAndChromeOpticsSpec.computeChromeDualFrequencyHighlight(0.75f, 0.98f, severe)

        assertTrue(chromeFull.enableWarmAmbientBounce)
        assertTrue(chromeModerate.enableWarmAmbientBounce)
        assertFalse(chromeSevere.enableWarmAmbientBounce)
        assertTrue(chromeFull.warmAmbientAlpha > chromeModerate.warmAmbientAlpha)
        assertEquals(0f, chromeSevere.warmAmbientAlpha, 1e-6f)

        // 2. 拐角焊点暖金外环热门控
        assertTrue(RackPaperEdgeAndChromeOpticsSpec.computeCornerWeldWarmGoldRimAlpha(0.75f, full) > 0.20f)
        assertEquals(0f, RackPaperEdgeAndChromeOpticsSpec.computeCornerWeldWarmGoldRimAlpha(0.75f, moderate), 1e-6f)
        assertEquals(0f, RackPaperEdgeAndChromeOpticsSpec.computeCornerWeldWarmGoldRimAlpha(0.75f, severe), 1e-6f)

        // 3. 暖阳背景墙落影热门控
        val wallFull = RackPaperEdgeAndChromeOpticsSpec.computeWallCastShadowSpec(18f, full)
        val wallModerate = RackPaperEdgeAndChromeOpticsSpec.computeWallCastShadowSpec(18f, moderate)
        val wallSevere = RackPaperEdgeAndChromeOpticsSpec.computeWallCastShadowSpec(18f, severe)

        assertTrue(wallFull.enabled && wallFull.enableLayeredSoftWash)
        assertTrue(wallModerate.enabled && !wallModerate.enableLayeredSoftWash)
        assertFalse(wallSevere.enabled)
        assertTrue(wallFull.poleShadowAlpha > wallModerate.poleShadowAlpha && wallModerate.poleShadowAlpha > 0f)
        assertTrue(wallFull.rackBodyWashAlpha > wallModerate.rackBodyWashAlpha && wallModerate.rackBodyWashAlpha > 0f)
        assertEquals(0f, wallSevere.poleShadowAlpha, 1e-6f)
        assertEquals(0f, wallSevere.rackBodyWashAlpha, 1e-6f)

        // 4. 纸边微接触影受次级微影预算门控
        assertTrue(RackPaperEdgeAndChromeOpticsSpec.computePaperEdgeMicroContactShadowAlpha(0f, full) > 0.20f)
        assertEquals(0f, RackPaperEdgeAndChromeOpticsSpec.computePaperEdgeMicroContactShadowAlpha(0f, moderate), 1e-6f)
        assertEquals(0f, RackPaperEdgeAndChromeOpticsSpec.computePaperEdgeMicroContactShadowAlpha(0f, severe), 1e-6f)
    }

    @Test
    fun advancing15FramesAcrossSmallAnglesAndThermalTiersTriggersZeroRecompositions() {
        val records = buildBrightWhiteRecords()
        val yawState = mutableFloatStateOf(2f)
        val thermalState = mutableIntStateOf(RackThermalPerformanceContract.THERMAL_STATUS_NORMAL)
        var compositionCount = 0

        composeRule.setContent {
            LifeCameraTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    PbrRackSunlitWallBackground()
                    PostcardRack3D(
                        memories = records,
                        rackYawDegreesProvider = { yawState.floatValue },
                        scrollOffsetPxProvider = { 0f },
                        tactile = tactile,
                        thermalLevelProvider = { thermalState.intValue },
                        onCompositionObserved = { compositionCount++ },
                        onSelectPostcard = { _, _ -> },
                    )
                }
            }
        }
        composeRule.waitForIdle()
        assertTrue("首帧应完成 PostcardRack3D 与 4 面组合", compositionCount >= 5)
        val baseline = compositionCount

        // 连续推进 15 帧偏航角跨越 2°..24.5°（经过 18° 关键小角度区）并切换热状态，验证 0 次额外重组
        for (frame in 1..15) {
            composeRule.runOnIdle {
                yawState.floatValue = 2f + frame * 1.5f
                thermalState.intValue = when (frame % 4) {
                    0 -> RackThermalPerformanceContract.THERMAL_STATUS_NORMAL
                    1 -> RackThermalPerformanceContract.THERMAL_STATUS_LIGHT
                    2 -> RackThermalPerformanceContract.THERMAL_STATUS_MODERATE
                    else -> RackThermalPerformanceContract.THERMAL_STATUS_SEVERE
                }
            }
            composeRule.waitForIdle()
        }

        assertEquals(
            "连续 15 帧小角度旋转与热预算切换须严格保持 0 次额外重组",
            0,
            compositionCount - baseline,
        )
    }

    @Test
    fun nativeGraphicsRendersWhitePhotosAt0DegAnd18DegBeforeAfterAndCapturesScreenshots() {
        val records = buildBrightWhiteRecords()
        var yawDeg by mutableFloatStateOf(0f)
        var opticsEnabled by mutableStateOf(false)

        composeRule.setContent {
            LifeCameraTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    PbrRackSunlitWallBackground()
                    PostcardRack3D(
                        memories = records,
                        rackYawDegreesProvider = { yawDeg },
                        scrollOffsetPxProvider = { 0f },
                        tactile = tactile,
                        enablePaperEdgeAndChromeOpticsOverride = opticsEnabled,
                        onSelectPostcard = { _, _ -> },
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Before @ 0°
        val before0 = captureDecorBitmap()
        // 2. Before @ 18°
        yawDeg = 18f
        composeRule.waitForIdle()
        val before18 = captureDecorBitmap()

        // 3. After @ 0°
        opticsEnabled = true
        yawDeg = 0f
        composeRule.waitForIdle()
        val after0 = captureDecorBitmap()

        // 4. After @ 18°
        yawDeg = 18f
        composeRule.waitForIdle()
        val after18 = captureDecorBitmap()

        assertTrue("整屏位图尺寸须有效", before0.width > 200 && before0.height > 400)
        assertEquals(before0.width, after18.width)
        assertEquals(before0.height, after18.height)

        // 核验白底明信片与镀铬托篮核心区及暖阳落墙投影区在 0° 和 18° 均产生真实像素增强
        val rackRegion = AndroidRect(
            (before0.width * 0.16f).toInt(),
            (before0.height * 0.10f).toInt(),
            (before0.width * 0.88f).toInt(),
            (before0.height * 0.80f).toInt(),
        )
        val diff0 = countDifferingPixels(before0, after0, rackRegion)
        val diff18 = countDifferingPixels(before18, after18, rackRegion)
        assertTrue("0° 白底明信片厚边、镀铬高光与落墙软影应呈现真实光学差异 (diff=$diff0)", diff0 > 500)
        assertTrue("18° 白底明信片厚边、镀铬高光与落墙软影应呈现真实光学差异 (diff=$diff18)", diff18 > 500)

        val outDirPath = System.getProperty("captureScreenshotsDir")?.takeIf { it.isNotBlank() }
        if (outDirPath != null) {
            val outDir = File(outDirPath).apply { mkdirs() }
            val fullCompareFile = File(outDir, "r125_white_postcard_rack_0deg_18deg_before_after.png")
            val closeupFile = File(outDir, "r125_white_postcard_edge_chrome_3x_closeup.png")

            val fullGrid = composeLabeledGrid2x2(
                topLeft = "Before · 0° 正视（亮白底明信片）" to before0,
                topRight = "After · 0° 正视（350gsm 厚边校准 + 双频镀铬 + 落墙软影）" to after0,
                bottomLeft = "Before · 18° 小角度（亮白底明信片）" to before18,
                bottomRight = "After · 18° 小角度（平滑厚边过渡 + 暖金反光 + 落墙软影）" to after18,
                tileWidth = (before0.width * 0.52f).toInt(),
                tileHeight = (before0.height * 0.52f).toInt(),
            )
            FileOutputStream(fullCompareFile).use { fullGrid.compress(Bitmap.CompressFormat.PNG, 95, it) }
            fullGrid.recycle()

            // 3× 局部微距裁剪第一排右侧亮白底明信片顶缘/右缘 350gsm 厚边与前景镀铬挡丝拐角
            val cropW = (before0.width * 0.34f).toInt().coerceAtLeast(140)
            val cropH = (before0.height * 0.24f).toInt().coerceAtLeast(160)
            val cropLeft = (before0.width * 0.44f).toInt().coerceIn(0, before0.width - cropW)
            val cropTop = (before0.height * 0.14f).toInt().coerceIn(0, before0.height - cropH)

            fun crop3x(src: Bitmap): Bitmap {
                val zoomed = Bitmap.createBitmap(cropW * 3, cropH * 3, Bitmap.Config.ARGB_8888)
                AndroidCanvas(zoomed).drawBitmap(
                    src,
                    AndroidRect(cropLeft, cropTop, cropLeft + cropW, cropTop + cropH),
                    AndroidRect(0, 0, cropW * 3, cropH * 3),
                    AndroidPaint(AndroidPaint.FILTER_BITMAP_FLAG),
                )
                return zoomed
            }

            val zBefore0 = crop3x(before0)
            val zAfter0 = crop3x(after0)
            val zBefore18 = crop3x(before18)
            val zAfter18 = crop3x(after18)
            val closeupGrid = composeLabeledGrid2x2(
                topLeft = "Before · 0° (3× 白底厚边与镀铬微距)" to zBefore0,
                topRight = "After · 0° (3× 白底厚边与镀铬微距)" to zAfter0,
                bottomLeft = "Before · 18° (3× 白底厚边与镀铬微距)" to zBefore18,
                bottomRight = "After · 18° (3× 白底厚边与镀铬微距)" to zAfter18,
                tileWidth = zBefore0.width,
                tileHeight = zBefore0.height,
            )
            FileOutputStream(closeupFile).use { closeupGrid.compress(Bitmap.CompressFormat.PNG, 95, it) }
            closeupGrid.recycle()
            zBefore0.recycle()
            zAfter0.recycle()
            zBefore18.recycle()
            zAfter18.recycle()

            assertTrue("应落盘整屏 0°/18° 对比图", fullCompareFile.isFile && fullCompareFile.length() > 0L)
            assertTrue("应落盘 3× 微距厚边与镀铬对比图", closeupFile.isFile && closeupFile.length() > 0L)
        }

        before0.recycle()
        before18.recycle()
        after0.recycle()
        after18.recycle()
    }

    @Test
    fun sourceGuardrailsVerifyZeroCanvasZeroFadeZeroAnimateDelegatesAndPbrBudget() {
        val rackSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt")
        val specSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/RackPaperEdgeAndChromeOpticsSpec.kt")

        assertTrue(
            "PostcardRack3D.kt 须接入 RackPaperEdgeAndChromeOpticsSpec 与暖阳落墙软影",
            rackSrc.contains("RackPaperEdgeAndChromeOpticsSpec.computeWallCastShadowSpec(") &&
                rackSrc.contains("RackPaperEdgeAndChromeOpticsSpec.computeChromeDualFrequencyHighlight(") &&
                rackSrc.contains("RackPaperEdgeAndChromeOpticsSpec.computePaperEdgeTopBackRidgeAlpha(") &&
                rackSrc.contains("RackPaperEdgeAndChromeOpticsSpec.computePaperEdgeKraftCoreDeepenAlpha(") &&
                rackSrc.contains("RackPaperEdgeAndChromeOpticsSpec.computePaperEdgeMicroContactShadowAlpha("),
        )

        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        val animateAsStateDelegateRegex = Regex("""by\s+animate(?:Float|Dp|Color|Int|Offset)AsState\s*\(""")

        for ((name, src) in listOf(
            "PostcardRack3D.kt" to rackSrc,
            "RackPaperEdgeAndChromeOpticsSpec.kt" to specSrc,
        )) {
            assertFalse("$name 严禁新增 Compose Canvas(", src.contains(forbiddenCanvas))
            assertFalse("$name 严禁使用 fadeIn(", src.contains(forbiddenFadeIn))
            assertFalse("$name 严禁使用 fadeOut(", src.contains(forbiddenFadeOut))
            assertFalse("$name 严禁使用 Crossfade(", src.contains(forbiddenCrossfade))
            assertEquals(
                "$name 须严格保持 0 处组合期 by animate*AsState 委托",
                0,
                animateAsStateDelegateRegex.findAll(src).count(),
            )
        }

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
