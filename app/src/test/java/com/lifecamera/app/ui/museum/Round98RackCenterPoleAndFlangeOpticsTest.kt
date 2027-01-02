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
import kotlin.math.sin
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
 * Round 98/100（首页 3D 镀铬明信片书架「中心主轴 & 底座法兰盘」Yaw 联动各向异性高光扫光与轴孔机械咬合接触暗影闭环）单测与实渲回归套件：
 * 1. 纯 Kotlin 光学契约校验：`RackCenterPoleAndFlangeOpticsSpec` 全部色值、透明度、带宽/尺寸比例常量；
 * 2. 数学连续性/周期性/边界与安全回退校验：`0° / 45° / 90° / 180° / -45° / 360°` 与 `NaN` / `±Infinity`；
 * 3. 静态源码红线护栏：`PostcardRack3D.kt` 零新增 `Canvas(`、零 `fadeIn`/`fadeOut`/`Crossfade`、
 *    零组合期 `by animate*AsState` 委托、0 KB 新增 PBR（全仓 `< 1.5 MB`）；
 * 4. Robolectric Native Graphics 实渲像素验证与 Before/After 对比图输出（纯 Android Bitmap/Canvas，零 python3/PIL）。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round98RackCenterPoleAndFlangeOpticsTest {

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

    private fun createEditorialPhoto(name: String, topColor: Int, midColor: Int, botColor: Int): String {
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
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        c.drawRect(0f, 0f, 260f, 360f, p)
        val sunPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(140, 248, 224, 186)
        }
        c.drawCircle(92f, 118f, 44f, sunPaint)
        FileOutputStream(file).use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 92, out) }
        bmp.recycle()
        return file.absolutePath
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
        var diffCount = 0
        for (y in top until bottom) {
            for (x in left until right) {
                if (a.getPixel(x, y) != b.getPixel(x, y)) {
                    diffCount++
                }
            }
        }
        return diffCount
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
            textSize = 22f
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
            canvas.drawText(label, x + 14f, y + 30f, textPaint)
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
    fun specConstantsLockPoleAndFlangeOpticsPaletteAndProportions() {
        // 边界与默认中心比例
        assertEquals(0.28f, RackCenterPoleAndFlangeOpticsSpec.SPECULAR_CENTER_MIN_FRACTION, 1e-6f)
        assertEquals(0.72f, RackCenterPoleAndFlangeOpticsSpec.SPECULAR_CENTER_MAX_FRACTION, 1e-6f)
        assertEquals(0.50f, RackCenterPoleAndFlangeOpticsSpec.SPECULAR_CENTER_DEFAULT_FRACTION, 1e-6f)

        // 1. 中心主轴圆柱面暖白高光带
        assertEquals(0xFFFFFBF2L, RackCenterPoleAndFlangeOpticsSpec.POLE_SPECULAR_COLOR_ARGB)
        assertEquals(0.20f, RackCenterPoleAndFlangeOpticsSpec.POLE_SPECULAR_ALPHA, 1e-6f)
        assertEquals(0.34f, RackCenterPoleAndFlangeOpticsSpec.POLE_SPECULAR_WIDTH_FRACTION, 1e-6f)
        assertEquals(0.0f, RackCenterPoleAndFlangeOpticsSpec.POLE_SPECULAR_TOP_FADE_START_FRACTION, 1e-6f)
        assertEquals(0.14f, RackCenterPoleAndFlangeOpticsSpec.POLE_SPECULAR_TOP_FADE_END_FRACTION, 1e-6f)

        // 2. 主轴–法兰盘轴孔机械咬合接触暗影 AO
        assertEquals(0xFF241B12L, RackCenterPoleAndFlangeOpticsSpec.COLLAR_CONTACT_AO_COLOR_ARGB)
        assertEquals(0.34f, RackCenterPoleAndFlangeOpticsSpec.COLLAR_CONTACT_AO_ALPHA, 1e-6f)
        assertEquals(0.38f, RackCenterPoleAndFlangeOpticsSpec.COLLAR_CONTACT_AO_WIDTH_FRACTION, 1e-6f)
        assertEquals(0.22f, RackCenterPoleAndFlangeOpticsSpec.COLLAR_CONTACT_AO_HEIGHT_FRACTION, 1e-6f)

        // 3. 底座法兰盘顶沿倒角扫光
        assertEquals(0.7f, RackCenterPoleAndFlangeOpticsSpec.FLANGE_TOP_BEVEL_GLINT_STROKE_DP, 1e-6f)
        assertEquals(0xFFFFFDF7L, RackCenterPoleAndFlangeOpticsSpec.FLANGE_TOP_BEVEL_GLINT_COLOR_ARGB)
        assertEquals(0.30f, RackCenterPoleAndFlangeOpticsSpec.FLANGE_TOP_BEVEL_GLINT_ALPHA, 1e-6f)

        // 4. 底座法兰盘底部接地暗影
        assertEquals(2.2f, RackCenterPoleAndFlangeOpticsSpec.FLANGE_GROUND_SHADOW_HEIGHT_DP, 1e-6f)
        assertEquals(0xFF2B1C0EL, RackCenterPoleAndFlangeOpticsSpec.FLANGE_GROUND_SHADOW_COLOR_ARGB)
        assertEquals(0.22f, RackCenterPoleAndFlangeOpticsSpec.FLANGE_GROUND_SHADOW_ALPHA, 1e-6f)
    }

    @Test
    fun poleSpecularAndFlangeGlintCenterFractionsHoldContinuityPeriodicityAndSafety() {
        val keyAngles = listOf(0f, 45f, 90f, 180f, -45f, 360f, -90f, 270f, 720f, -360f)
        for (yaw in keyAngles) {
            val pole = RackCenterPoleAndFlangeOpticsSpec.computePoleSpecularCenterFraction(yaw)
            val flange = RackCenterPoleAndFlangeOpticsSpec.computeFlangeGlintCenterFraction(yaw)
            assertTrue("主轴高光中心比例 @ $yaw° ($pole) 须落于 [0.28f, 0.72f]", pole in 0.28f..0.72f)
            assertTrue("法兰倒角扫光中心比例 @ $yaw° ($flange) 须落于 [0.28f, 0.72f]", flange in 0.28f..0.72f)
        }

        // 关键角度精确值与周期性校验
        val expected45 = 0.50f + sin(Math.toRadians(45.0)).toFloat() * 0.22f
        val expectedNeg45 = 0.50f - sin(Math.toRadians(45.0)).toFloat() * 0.22f
        assertEquals(0.50f, RackCenterPoleAndFlangeOpticsSpec.computePoleSpecularCenterFraction(0f), 1e-5f)
        assertEquals(expected45, RackCenterPoleAndFlangeOpticsSpec.computePoleSpecularCenterFraction(45f), 1e-5f)
        assertEquals(0.72f, RackCenterPoleAndFlangeOpticsSpec.computePoleSpecularCenterFraction(90f), 1e-5f)
        assertEquals(0.50f, RackCenterPoleAndFlangeOpticsSpec.computePoleSpecularCenterFraction(180f), 1e-5f)
        assertEquals(expectedNeg45, RackCenterPoleAndFlangeOpticsSpec.computePoleSpecularCenterFraction(-45f), 1e-5f)
        assertEquals(0.28f, RackCenterPoleAndFlangeOpticsSpec.computePoleSpecularCenterFraction(-90f), 1e-5f)
        assertEquals(
            RackCenterPoleAndFlangeOpticsSpec.computePoleSpecularCenterFraction(0f),
            RackCenterPoleAndFlangeOpticsSpec.computePoleSpecularCenterFraction(360f),
            1e-5f,
        )
        assertEquals(
            RackCenterPoleAndFlangeOpticsSpec.computePoleSpecularCenterFraction(45f),
            RackCenterPoleAndFlangeOpticsSpec.computePoleSpecularCenterFraction(405f),
            1e-5f,
        )

        assertEquals(0.50f, RackCenterPoleAndFlangeOpticsSpec.computeFlangeGlintCenterFraction(0f), 1e-5f)
        assertEquals(expected45, RackCenterPoleAndFlangeOpticsSpec.computeFlangeGlintCenterFraction(45f), 1e-5f)
        assertEquals(0.72f, RackCenterPoleAndFlangeOpticsSpec.computeFlangeGlintCenterFraction(90f), 1e-5f)
        assertEquals(0.50f, RackCenterPoleAndFlangeOpticsSpec.computeFlangeGlintCenterFraction(180f), 1e-5f)
        assertEquals(expectedNeg45, RackCenterPoleAndFlangeOpticsSpec.computeFlangeGlintCenterFraction(-45f), 1e-5f)
        assertEquals(
            RackCenterPoleAndFlangeOpticsSpec.computeFlangeGlintCenterFraction(0f),
            RackCenterPoleAndFlangeOpticsSpec.computeFlangeGlintCenterFraction(360f),
            1e-5f,
        )

        // 0°..360° 逐度平滑连续性（无跳变）
        var prevPole = RackCenterPoleAndFlangeOpticsSpec.computePoleSpecularCenterFraction(0f)
        var prevFlange = RackCenterPoleAndFlangeOpticsSpec.computeFlangeGlintCenterFraction(0f)
        for (deg in 1..360) {
            val curPole = RackCenterPoleAndFlangeOpticsSpec.computePoleSpecularCenterFraction(deg.toFloat())
            val curFlange = RackCenterPoleAndFlangeOpticsSpec.computeFlangeGlintCenterFraction(deg.toFloat())
            assertTrue("主轴高光在 $deg° 处应平滑连续", abs(curPole - prevPole) < 0.01f)
            assertTrue("法兰扫光在 $deg° 处应平滑连续", abs(curFlange - prevFlange) < 0.01f)
            prevPole = curPole
            prevFlange = curFlange
        }

        // NaN / ±Infinity 安全回退至 0.50f
        for (bad in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            assertEquals(0.50f, RackCenterPoleAndFlangeOpticsSpec.computePoleSpecularCenterFraction(bad), 1e-6f)
            assertEquals(0.50f, RackCenterPoleAndFlangeOpticsSpec.computeFlangeGlintCenterFraction(bad), 1e-6f)
            assertEquals(0f, RackCenterPoleAndFlangeOpticsSpec.normalizeYawDegrees(bad), 1e-6f)
        }
    }

    @Test
    fun sourceGuardrailsEnforceZeroCanvasZeroTransitionsZeroAnimateDelegatesAndPbrBudget() {
        val rackSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt")

        // 1. 契约与 drawWithCache / onDrawWithContent 接线验证
        assertTrue(
            "PostcardRack3D.kt 须定义并接入 RackCenterPoleAndFlangeOpticsSpec 与零重组渲染修饰器",
            rackSrc.contains("internal object RackCenterPoleAndFlangeOpticsSpec") &&
                rackSrc.contains(".rackCenterPoleAnisotropicSpecular(") &&
                rackSrc.contains(".rackBaseFlangeOptics(") &&
                rackSrc.contains("onDrawWithContent {") &&
                rackSrc.contains("drawContent()") &&
                rackSrc.contains("if (reduceMotion) 0f else rackYawDegreesProvider()"),
        )

        // 2. 工程红线：零 Compose Canvas(、零淡入淡出转场、零组合期 by animate*AsState 委托
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        assertFalse("PostcardRack3D.kt 严禁新增 Compose Canvas(", rackSrc.contains(forbiddenCanvas))
        assertFalse("PostcardRack3D.kt 严禁使用 fadeIn(", rackSrc.contains(forbiddenFadeIn))
        assertFalse("PostcardRack3D.kt 严禁使用 fadeOut(", rackSrc.contains(forbiddenFadeOut))
        assertFalse("PostcardRack3D.kt 严禁使用 Crossfade(", rackSrc.contains(forbiddenCrossfade))

        val animateAsStateDelegateRegex = Regex("""by\s+animate(?:Float|Dp|Color|Int|Offset)AsState\s*\(""")
        assertEquals(
            "PostcardRack3D.kt 须严格保持 0 处组合期 by animate*AsState 委托",
            0,
            animateAsStateDelegateRegex.findAll(rackSrc).count(),
        )

        // 3. 0 KB 新增 PBR 资产，全仓 PBR 总包体严格 < 1.5 MB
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

    @Test
    fun nativeGraphicsRendersBeforeAfterAndCapturesComparisonScreenshots() {
        val p1 = createEditorialPhoto(
            "r98_photo_1.jpg",
            AndroidColor.rgb(222, 198, 170),
            AndroidColor.rgb(122, 142, 158),
            AndroidColor.rgb(48, 56, 66),
        )
        val p2 = createEditorialPhoto(
            "r98_photo_2.jpg",
            AndroidColor.rgb(232, 206, 176),
            AndroidColor.rgb(176, 134, 102),
            AndroidColor.rgb(66, 54, 46),
        )
        val p3 = createEditorialPhoto(
            "r98_photo_3.jpg",
            AndroidColor.rgb(206, 212, 218),
            AndroidColor.rgb(110, 128, 138),
            AndroidColor.rgb(42, 52, 58),
        )
        val p4 = createEditorialPhoto(
            "r98_photo_4.jpg",
            AndroidColor.rgb(228, 196, 166),
            AndroidColor.rgb(146, 126, 114),
            AndroidColor.rgb(58, 48, 42),
        )
        val records = listOf(
            MemoryRecord(
                id = "r98-1",
                photoPath = p1,
                note = "海边电车",
                location = "镰仓",
                timestampMillis = 1767264000000L,
                voiceMemoPath = "/tmp/v1.m4a",
            ),
            MemoryRecord(
                id = "r98-2",
                photoPath = p2,
                note = "午后茶馆",
                location = "京都",
                timestampMillis = 1767264000000L,
                voiceMemoPath = null,
            ),
            MemoryRecord(
                id = "r98-3",
                photoPath = p3,
                note = "雨夜站台",
                location = "青岛",
                timestampMillis = 1767264000000L,
                voiceMemoPath = "/tmp/v3.m4a",
            ),
            MemoryRecord(
                id = "r98-4",
                photoPath = p4,
                note = "晴空海岸",
                location = "厦门",
                timestampMillis = 1767264000000L,
                voiceMemoPath = null,
            ),
        )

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
                        playingVoiceRecordId = null,
                        reduceMotion = false,
                        onLongPressVoiceCard = {},
                        onSelectPostcard = { _, _ -> },
                        enableCenterPoleAndFlangeOpticsOverride = opticsEnabled,
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Before @ 0°
        val before0 = captureDecorBitmap()
        // 2. Before @ 45°
        yawDeg = 45f
        composeRule.waitForIdle()
        val before45 = captureDecorBitmap()

        // 3. After @ 0°
        opticsEnabled = true
        yawDeg = 0f
        composeRule.waitForIdle()
        val after0 = captureDecorBitmap()

        // 4. After @ 45°
        yawDeg = 45f
        composeRule.waitForIdle()
        val after45 = captureDecorBitmap()

        assertTrue("整屏实渲位图尺寸须有效", before0.width > 200 && before0.height > 400)
        assertTrue("整屏实渲位图尺寸须有效", after45.width == before0.width && after45.height == before0.height)

        // 校验主轴与底座法兰盘交汇核心区在 Before vs After 下存在真实光学像素差异
        val cx = before0.width / 2
        val junctionRegion = AndroidRect(
            (cx - before0.width * 0.14f).toInt(),
            (before0.height * 0.52f).toInt(),
            (cx + before0.width * 0.14f).toInt(),
            (before0.height * 0.72f).toInt(),
        )
        val diff0 = countDifferingPixels(before0, after0, junctionRegion)
        val diff45 = countDifferingPixels(before45, after45, junctionRegion)
        assertTrue("0° 下主轴与法兰盘区域应呈现真实光学渲染差异 (diff=$diff0)", diff0 > 120)
        assertTrue("45° 下主轴与法兰盘区域应呈现真实光学渲染差异 (diff=$diff45)", diff45 > 120)

        // 落盘 2 张 Before/After 实渲对比图（纯 Android Bitmap/Canvas，零 python3/PIL）
        val outDirPath = System.getProperty("captureScreenshotsDir")?.takeIf { it.isNotBlank() }
        if (outDirPath != null) {
            val outDir = File(outDirPath).apply { mkdirs() }
            val fullCompareFile = File(outDir, "r98_rack_pole_flange_0deg_45deg_before_after.png")
            val closeupFile = File(outDir, "r98_pole_flange_junction_3x_closeup.png")

            val fullGrid = composeLabeledGrid2x2(
                topLeft = "Before · 0° 正视" to before0,
                topRight = "After · 0° 主轴高光 + 轴孔 AO + 法兰倒角/接地影" to after0,
                bottomLeft = "Before · 45° 旋转" to before45,
                bottomRight = "After · 45° Yaw 联动主轴 & 法兰扫光" to after45,
                tileWidth = (before0.width * 0.55f).toInt(),
                tileHeight = (before0.height * 0.55f).toInt(),
            )
            FileOutputStream(fullCompareFile).use { fullGrid.compress(Bitmap.CompressFormat.PNG, 95, it) }
            fullGrid.recycle()

            // 3× 局部微距裁剪中心主轴与底座法兰盘交汇区（精确居中于法兰盘与底框十字交汇处）
            val cropW = (before0.width * 0.28f).toInt().coerceAtLeast(120)
            val cropH = (before0.height * 0.18f).toInt().coerceAtLeast(140)
            val cropLeft = (cx - cropW / 2).coerceIn(0, before0.width - cropW)
            val cropTop = (before0.height * 0.53f).toInt().coerceIn(0, before0.height - cropH)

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
            val zBefore45 = crop3x(before45)
            val zAfter45 = crop3x(after45)
            val closeupGrid = composeLabeledGrid2x2(
                topLeft = "Before · 0° (3× 局部微距)" to zBefore0,
                topRight = "After · 0° (3× 局部微距)" to zAfter0,
                bottomLeft = "Before · 45° (3× 局部微距)" to zBefore45,
                bottomRight = "After · 45° (3× 局部微距)" to zAfter45,
                tileWidth = zBefore0.width,
                tileHeight = zBefore0.height,
            )
            FileOutputStream(closeupFile).use { closeupGrid.compress(Bitmap.CompressFormat.PNG, 95, it) }
            closeupGrid.recycle()
            zBefore0.recycle()
            zAfter0.recycle()
            zBefore45.recycle()
            zAfter45.recycle()

            assertTrue("应落盘整屏 Before/After 对比图", fullCompareFile.isFile && fullCompareFile.length() > 0L)
            assertTrue("应落盘 3× 局部微距对比图", closeupFile.isFile && closeupFile.length() > 0L)
        }

        before0.recycle()
        before45.recycle()
        after0.recycle()
        after45.recycle()
    }
}
