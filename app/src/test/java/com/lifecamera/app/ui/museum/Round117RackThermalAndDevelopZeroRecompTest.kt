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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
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
import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.perf.ThermalAndBatteryCraftContract
import com.lifecamera.app.ui.theme.LifeCameraTheme
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R117/130（3D 书架热降级预算接入 `SystemThermalObserver` 与批量显影时钟下沉绘制阶段零重组）回归测试：
 * 1. 纯 Kotlin 热降级预算契约：验证 `NORMAL / LIGHT / MODERATE / SEVERE+`、非法负数/超界值与 `CraftRenderTier` 桥接映射；
 * 2. Robolectric Compose 帧重组计数回归：连续推进 15 帧批量显影进度/时间/旋转时钟及热状态切换时，
 *    验证 `PostcardRack3D` 与内部 4 面 `RackFacePrismLayer` 额外组合重组次数严格为 `0`；
 * 3. Robolectric Native Graphics 实渲验证：`NORMAL` / `MODERATE` / `SEVERE` 三档分级光学收敛与视觉骨架稳定性；
 * 4. 静态源码红线护栏：零 Compose 绘制画布、零淡入淡出转场、零组合期 `by animate*AsState`、零组合期解包 `developProgressForId`。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round117RackThermalAndDevelopZeroRecompTest {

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
        FileOutputStream(file).use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 90, out) }
        bmp.recycle()
        return file.absolutePath
    }

    private fun buildSampleRecords(): List<MemoryRecord> {
        val p1 = createEditorialPhoto("r117_1.jpg", AndroidColor.rgb(220, 194, 166), AndroidColor.rgb(122, 144, 160), AndroidColor.rgb(46, 56, 66))
        val p2 = createEditorialPhoto("r117_2.jpg", AndroidColor.rgb(232, 206, 178), AndroidColor.rgb(176, 134, 102), AndroidColor.rgb(66, 54, 46))
        val p3 = createEditorialPhoto("r117_3.jpg", AndroidColor.rgb(206, 214, 220), AndroidColor.rgb(112, 128, 138), AndroidColor.rgb(42, 52, 58))
        val p4 = createEditorialPhoto("r117_4.jpg", AndroidColor.rgb(228, 196, 166), AndroidColor.rgb(148, 126, 114), AndroidColor.rgb(58, 48, 42))
        return listOf(
            MemoryRecord(
                id = "r117-1",
                photoPath = p1,
                note = "海边电车",
                location = "镰仓",
                timestampMillis = 1767264000000L,
                voiceMemoPath = "/tmp/v1.m4a",
            ),
            MemoryRecord(
                id = "r117-2",
                photoPath = p2,
                note = "午后茶馆",
                location = "京都",
                timestampMillis = 1767264001000L,
                voiceMemoPath = null,
            ),
            MemoryRecord(
                id = "r117-3",
                photoPath = p3,
                note = "雨夜站台",
                location = "青岛",
                timestampMillis = 1767264002000L,
                voiceMemoPath = "/tmp/v3.m4a",
            ),
            MemoryRecord(
                id = "r117-4",
                photoPath = p4,
                note = "晴空海岸",
                location = "厦门",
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

    private fun countDifferingPixels(a: Bitmap, b: Bitmap): Int {
        val w = minOf(a.width, b.width)
        val h = minOf(a.height, b.height)
        var diff = 0
        for (y in 0 until h) {
            for (x in 0 until w) {
                if (a.getPixel(x, y) != b.getPixel(x, y)) {
                    diff++
                }
            }
        }
        return diff
    }

    @Test
    fun thermalContractMapsNormalLightModerateAndSevereTiersDeterministically() {
        // 1. NORMAL / LIGHT 及负数异常值均映射为 FULL 全特效预算（零分配单例）
        for (status in listOf(-99, -1, RackThermalPerformanceContract.THERMAL_STATUS_NORMAL, RackThermalPerformanceContract.THERMAL_STATUS_LIGHT)) {
            assertEquals(RackThermalRenderTier.FULL, RackThermalPerformanceContract.resolveTier(status))
            val budget = RackThermalPerformanceContract.resolveBudget(status)
            assertSame(RackThermalPerformanceContract.FULL_BUDGET, budget)
            assertTrue(budget.enableDynamicChromeSpecularSweep)
            assertTrue(budget.enableBasketWeldGlints)
            assertTrue(budget.enableCenterPoleAndFlangeOptics)
            assertTrue(budget.enableFrontRetainSoftSpreadShadow)
            assertTrue(budget.enableCardBackAoHalo)
            assertTrue(budget.enableSecondaryCardMicroShadows)
            assertTrue(budget.enableSecondaryAmbientShading)
            assertTrue(budget.enableDevelopColorDither)
            assertEquals(1.0f, budget.developShaderDensityScale, 1e-6f)
        }

        // 2. MODERATE 温和收敛非核心次级装饰微影/珠光/主轴法兰扫光，保持动态流光与环境压暗
        assertEquals(
            RackThermalRenderTier.MODERATE_TRIMMED,
            RackThermalPerformanceContract.resolveTier(RackThermalPerformanceContract.THERMAL_STATUS_MODERATE),
        )
        val moderate = RackThermalPerformanceContract.resolveBudget(RackThermalPerformanceContract.THERMAL_STATUS_MODERATE)
        assertSame(RackThermalPerformanceContract.MODERATE_TRIMMED_BUDGET, moderate)
        assertTrue(moderate.enableDynamicChromeSpecularSweep)
        assertTrue(moderate.enableSecondaryAmbientShading)
        assertFalse(moderate.enableBasketWeldGlints)
        assertFalse(moderate.enableCenterPoleAndFlangeOptics)
        assertFalse(moderate.enableFrontRetainSoftSpreadShadow)
        assertFalse(moderate.enableCardBackAoHalo)
        assertFalse(moderate.enableSecondaryCardMicroShadows)
        assertTrue(moderate.enableDevelopColorDither)
        assertEquals(RackThermalPerformanceContract.MODERATE_DEVELOP_DENSITY_SCALE, moderate.developShaderDensityScale, 1e-6f)

        // 3. SEVERE / CRITICAL / EMERGENCY / SHUTDOWN 及未来更高等级均映射为 SEVERE_GUARD
        for (status in listOf(
            RackThermalPerformanceContract.THERMAL_STATUS_SEVERE,
            RackThermalPerformanceContract.THERMAL_STATUS_CRITICAL,
            RackThermalPerformanceContract.THERMAL_STATUS_EMERGENCY,
            RackThermalPerformanceContract.THERMAL_STATUS_SHUTDOWN,
            99,
        )) {
            assertEquals(RackThermalRenderTier.SEVERE_GUARD, RackThermalPerformanceContract.resolveTier(status))
            val severe = RackThermalPerformanceContract.resolveBudget(status)
            assertSame(RackThermalPerformanceContract.SEVERE_GUARD_BUDGET, severe)
            assertFalse(severe.enableDynamicChromeSpecularSweep)
            assertFalse(severe.enableBasketWeldGlints)
            assertFalse(severe.enableCenterPoleAndFlangeOptics)
            assertFalse(severe.enableFrontRetainSoftSpreadShadow)
            assertFalse(severe.enableCardBackAoHalo)
            assertFalse(severe.enableSecondaryCardMicroShadows)
            assertFalse(severe.enableSecondaryAmbientShading)
            assertFalse(severe.enableDevelopColorDither)
            assertEquals(RackThermalPerformanceContract.SEVERE_DEVELOP_DENSITY_SCALE, severe.developShaderDensityScale, 1e-6f)
        }

        // 4. 单调降载与 CraftRenderBudget 桥接一致性
        assertTrue(
            RackThermalPerformanceContract.FULL_BUDGET.developShaderDensityScale >
                RackThermalPerformanceContract.MODERATE_TRIMMED_BUDGET.developShaderDensityScale,
        )
        assertTrue(
            RackThermalPerformanceContract.MODERATE_TRIMMED_BUDGET.developShaderDensityScale >
                RackThermalPerformanceContract.SEVERE_GUARD_BUDGET.developShaderDensityScale,
        )
        assertSame(
            RackThermalPerformanceContract.FULL_BUDGET,
            RackThermalPerformanceContract.resolveBudgetFromCraftBudget(
                ThermalAndBatteryCraftContract.budgetFor(CraftRenderTier.ULTRA),
            ),
        )
        assertSame(
            RackThermalPerformanceContract.MODERATE_TRIMMED_BUDGET,
            RackThermalPerformanceContract.resolveBudgetFromCraftBudget(
                ThermalAndBatteryCraftContract.budgetFor(CraftRenderTier.BALANCED),
            ),
        )
        assertSame(
            RackThermalPerformanceContract.SEVERE_GUARD_BUDGET,
            RackThermalPerformanceContract.resolveBudgetFromCraftBudget(
                ThermalAndBatteryCraftContract.budgetFor(CraftRenderTier.THERMAL_GUARD),
            ),
        )
        assertEquals(
            RackThermalPerformanceContract.THERMAL_STATUS_NORMAL,
            RackThermalPerformanceContract.thermalStatusFromCraftTier(CraftRenderTier.ULTRA),
        )
        assertEquals(
            RackThermalPerformanceContract.THERMAL_STATUS_MODERATE,
            RackThermalPerformanceContract.thermalStatusFromCraftTier(CraftRenderTier.BALANCED),
        )
        assertEquals(
            RackThermalPerformanceContract.THERMAL_STATUS_SEVERE,
            RackThermalPerformanceContract.thermalStatusFromCraftTier(CraftRenderTier.THERMAL_GUARD),
        )
    }

    @Test
    fun advancing15FramesOfBatchDevelopAndRotationClocksTriggersZeroRecompositions() {
        val records = buildSampleRecords()
        val batchDevelopingIds = listOf("r117-1", "r117-2", "r117-3")
        val developProgressMap = mutableStateMapOf(
            "r117-1" to 0.05f,
            "r117-2" to 0.12f,
            "r117-3" to 0.20f,
            "r117-4" to 1.0f,
        )
        val yawDegState = mutableFloatStateOf(2f)
        val timeSecState = mutableFloatStateOf(0f)
        val thermalLevelState = mutableIntStateOf(RackThermalPerformanceContract.THERMAL_STATUS_NORMAL)

        var rackAndFaceCompositionCount = 0

        composeRule.setContent {
            LifeCameraTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    PostcardRack3D(
                        memories = records,
                        rackYawDegreesProvider = { yawDegState.floatValue },
                        scrollOffsetPxProvider = { 0f },
                        developingRecordId = "r117-1",
                        developingPhotoIds = batchDevelopingIds,
                        developProgressForId = { id -> developProgressMap[id] ?: 1f },
                        timeSecondsProvider = { timeSecState.floatValue },
                        enablePixelDevelop = true,
                        tactile = tactile,
                        thermalLevelProvider = { thermalLevelState.intValue },
                        onCompositionObserved = { rackAndFaceCompositionCount++ },
                        onSelectPostcard = { _, _ -> },
                    )
                }
            }
        }
        composeRule.waitForIdle()

        assertTrue("首帧应完成 PostcardRack3D 与 4 面初始组合", rackAndFaceCompositionCount >= 5)
        val baselineCompositions = rackAndFaceCompositionCount

        // 连续推进 15 帧批量显影进度、时间时钟与 3D 旋转偏航角，验证零额外组合重组
        for (frame in 1..15) {
            composeRule.runOnIdle {
                val stepProgress = (0.05f + frame * 0.065f).coerceAtMost(1.0f)
                developProgressMap["r117-1"] = stepProgress
                developProgressMap["r117-2"] = (stepProgress * 0.92f).coerceAtMost(1.0f)
                developProgressMap["r117-3"] = (stepProgress * 0.85f).coerceAtMost(1.0f)
                timeSecState.floatValue = frame * 0.016f
                yawDegState.floatValue = 2f + frame * 1.5f
            }
            composeRule.waitForIdle()
        }

        val recompositionsAfter15Frames = rackAndFaceCompositionCount - baselineCompositions
        assertEquals(
            "连续推进 15 帧批量显影与旋转时钟时，PostcardRack3D 及 4 面组合重组次数须严格为 0",
            0,
            recompositionsAfter15Frames,
        )

        // 连续切换热状态等级（NORMAL -> LIGHT -> MODERATE -> SEVERE -> CRITICAL -> NORMAL），验证零额外重组
        for (level in listOf(0, 1, 2, 3, 4, 0)) {
            composeRule.runOnIdle {
                thermalLevelState.intValue = level
            }
            composeRule.waitForIdle()
        }
        assertEquals(
            "热状态等级切换经绘制/图层阶段延迟读取，组合重组次数须严格为 0",
            0,
            rackAndFaceCompositionCount - baselineCompositions,
        )
    }

    @Test
    fun nativeGraphicsRendersNormalModerateAndSevereWithControlledSecondaryOpticsTrimming() {
        val records = buildSampleRecords()
        val thermalLevelState = mutableIntStateOf(RackThermalPerformanceContract.THERMAL_STATUS_NORMAL)

        composeRule.setContent {
            LifeCameraTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    PbrRackSunlitWallBackground()
                    PostcardRack3D(
                        memories = records,
                        rackYawDegreesProvider = { 18f },
                        scrollOffsetPxProvider = { 0f },
                        tactile = tactile,
                        thermalLevelProvider = { thermalLevelState.intValue },
                        onSelectPostcard = { _, _ -> },
                    )
                }
            }
        }
        composeRule.waitForIdle()
        val normalBmp = captureDecorBitmap()

        composeRule.runOnIdle { thermalLevelState.intValue = RackThermalPerformanceContract.THERMAL_STATUS_MODERATE }
        composeRule.waitForIdle()
        val moderateBmp = captureDecorBitmap()

        composeRule.runOnIdle { thermalLevelState.intValue = RackThermalPerformanceContract.THERMAL_STATUS_SEVERE }
        composeRule.waitForIdle()
        val severeBmp = captureDecorBitmap()

        assertTrue("常态渲染位图尺寸须有效", normalBmp.width > 200 && normalBmp.height > 400)
        assertEquals(normalBmp.width, moderateBmp.width)
        assertEquals(normalBmp.height, severeBmp.height)

        val diffNormalModerate = countDifferingPixels(normalBmp, moderateBmp)
        val diffModerateSevere = countDifferingPixels(moderateBmp, severeBmp)
        assertTrue(
            "MODERATE 档位应温和收敛次级微影/珠光/主轴法兰扫光并产生可观测像素收敛 (diff=$diffNormalModerate)",
            diffNormalModerate > 100,
        )
        assertTrue(
            "SEVERE+ 档位应进一步关闭动态流光与次级环境压暗并产生可观测像素收敛 (diff=$diffModerateSevere)",
            diffModerateSevere > 100,
        )

        val outDirPath = System.getProperty("captureScreenshotsDir")?.takeIf { it.isNotBlank() }
        if (outDirPath != null) {
            val outDir = File(outDirPath).apply { mkdirs() }
            val tileW = (normalBmp.width * 0.45f).toInt()
            val tileH = (normalBmp.height * 0.45f).toInt()
            val headerH = 44
            val gap = 14
            val pad = 16
            val out = Bitmap.createBitmap(pad * 2 + tileW * 3 + gap * 2, pad * 2 + headerH + tileH, Bitmap.Config.ARGB_8888)
            val canvas = AndroidCanvas(out)
            canvas.drawColor(AndroidColor.rgb(24, 21, 18))
            val headerBg = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.rgb(40, 35, 30) }
            val textPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                color = AndroidColor.rgb(246, 239, 228)
                textSize = 20f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val bmpPaint = AndroidPaint(AndroidPaint.FILTER_BITMAP_FLAG)
            val panels = listOf(
                "NORMAL (0) · 全特效" to normalBmp,
                "MODERATE (2) · 次级微影收敛" to moderateBmp,
                "SEVERE (3+) · 保帧骨架无跳变" to severeBmp,
            )
            panels.forEachIndexed { index, (label, bmp) ->
                val x = pad + index * (tileW + gap)
                canvas.drawRect(x.toFloat(), pad.toFloat(), (x + tileW).toFloat(), (pad + headerH).toFloat(), headerBg)
                canvas.drawText(label, x + 12f, pad + 29f, textPaint)
                canvas.drawBitmap(
                    bmp,
                    AndroidRect(0, 0, bmp.width, bmp.height),
                    AndroidRect(x, pad + headerH, x + tileW, pad + headerH + tileH),
                    bmpPaint,
                )
            }
            val outFile = File(outDir, "r117_rack_thermal_normal_moderate_severe.png")
            FileOutputStream(outFile).use { out.compress(Bitmap.CompressFormat.PNG, 95, it) }
            out.recycle()
            assertTrue("应落盘 R117 热降级三档对比图", outFile.isFile && outFile.length() > 0L)
        }

        normalBmp.recycle()
        moderateBmp.recycle()
        severeBmp.recycle()
    }

    @Test
    fun sourceGuardrailsVerifyZeroCanvasZeroFadeZeroAnimateDelegatesAndDeferredDevelopClock() {
        val rackSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt")
        val contractSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/RackThermalPerformanceContract.kt")

        // 1. 热降级契约与 SystemThermalObserver 接入确认
        assertTrue(
            "PostcardRack3D.kt 须接入 SystemThermalObserver、RackThermalPerformanceContract 与 thermalLevelProvider",
            rackSrc.contains("SystemThermalObserver") &&
                rackSrc.contains("RackThermalPerformanceContract.resolveBudget(") &&
                rackSrc.contains("RackThermalPerformanceContract.resolveBudgetFromCraftBudget(") &&
                rackSrc.contains("thermalLevelProvider: (() -> Int)? = null"),
        )

        // 2. 禁止在组合期直接解包 developProgressForId
        assertFalse(
            "PostcardRack3D.kt 不得在组合期直接调用 PhotoDissolveRebuildShader.isCompleteAndZeroed(developProgressForId(...))",
            rackSrc.contains("PhotoDissolveRebuildShader.isCompleteAndZeroed(developProgressForId("),
        )
        assertTrue(
            "PostcardRack3D.kt 须在 graphicsLayer 阶段延迟读取 developProgressProvider() 并于完成态置 renderEffect = null",
            rackSrc.contains("if (PhotoDissolveRebuildShader.isCompleteAndZeroed(progress))") &&
                rackSrc.contains("renderEffect = null"),
        )

        // 3. 工程红线：零 Compose Canvas(、零淡入淡出转场、零组合期 by animate*AsState 委托
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        val animateAsStateDelegateRegex = Regex("""by\s+animate(?:Float|Dp|Color|Int|Offset)AsState\s*\(""")
        for ((name, src) in listOf(
            "PostcardRack3D.kt" to rackSrc,
            "RackThermalPerformanceContract.kt" to contractSrc,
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

        // 4. PBR 资产总包体保持 < 1.5 MB 红线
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
