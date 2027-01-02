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
import com.lifecamera.app.data.PhotoRarity
import com.lifecamera.app.data.PhotoRating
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
 * R124/130（Suggestion #22 光学纸面光泽：3D 书架正面明信片陀螺仪倾斜与 7 阶稀有度调制相纸光泽）回归与实渲验证套件：
 * 1. 纯 Kotlin 7 阶 `PhotoRarity` 映射：单调递增、总峰值透明度严格 `<= 0.16f`、色温分层与非有限输入安全回退；
 * 2. 倾角与偏航角连续性：验证 `tiltX`/`tiltY`/`yawDeg` 融合计算光泽带中心与入射角全范围平滑无跳变；
 * 3. 减弱动效与 R117 热降级门控：`reduceMotion = true` 锁定静态 `0°` 无漂移，`MODERATE_TRIMMED` 衰减 `0.5f`，`SEVERE_GUARD` 关闭；
 * 4. 15 帧零重组计数：连续更新 `tiltX`/`tiltY` 15 帧（含热等级切换）验证 `PostcardRack3D` 与 4 面额外重组次数严格为 `0`；
 * 5. Robolectric Native Graphics 实渲对照：展示稀有/史诗/传说/神话明信片在 `tiltX = 0.45f` 下的 Before/After 纸面掠射微光对比并落盘 PNG；
 * 6. 源码红线守卫：零新增 Compose 绘制画布、零淡入淡出转场、零组合期 `by animate*AsState`、全仓 PBR `< 1.5 MB`。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round124RarityGyroSheenTest {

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

    private fun createGalleryPhoto(name: String, topColor: Int, midColor: Int, botColor: Int, accentColor: Int): String {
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
                floatArrayOf(0f, 0.54f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        c.drawRect(0f, 0f, 260f, 360f, p)
        val accentPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
        }
        c.drawCircle(130f, 155f, 44f, accentPaint)
        FileOutputStream(file).use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 94, out) }
        bmp.recycle()
        return file.absolutePath
    }

    private fun buildRarityRecords(): List<MemoryRecord> {
        val p1 = createGalleryPhoto(
            "r124_rare.jpg",
            AndroidColor.rgb(42, 62, 88),
            AndroidColor.rgb(64, 86, 114),
            AndroidColor.rgb(28, 38, 52),
            AndroidColor.argb(120, 178, 198, 222),
        )
        val p2 = createGalleryPhoto(
            "r124_epic.jpg",
            AndroidColor.rgb(74, 54, 40),
            AndroidColor.rgb(112, 82, 58),
            AndroidColor.rgb(42, 32, 24),
            AndroidColor.argb(125, 226, 186, 138),
        )
        val p3 = createGalleryPhoto(
            "r124_legendary.jpg",
            AndroidColor.rgb(68, 42, 42),
            AndroidColor.rgb(104, 62, 54),
            AndroidColor.rgb(36, 26, 24),
            AndroidColor.argb(130, 232, 190, 132),
        )
        val p4 = createGalleryPhoto(
            "r124_mythic.jpg",
            AndroidColor.rgb(44, 54, 66),
            AndroidColor.rgb(70, 82, 96),
            AndroidColor.rgb(30, 36, 46),
            AndroidColor.argb(120, 228, 234, 242),
        )
        return listOf(
            MemoryRecord(
                id = "r124-rare",
                photoPath = p1,
                note = "夜色海湾",
                location = "镰仓",
                timestampMillis = 1767264000000L,
                rating = PhotoRating(rateScore = 0.60f, rarityKey = PhotoRarity.RARE.englishCode),
            ),
            MemoryRecord(
                id = "r124-epic",
                photoPath = p2,
                note = "琥珀茶室",
                location = "京都",
                timestampMillis = 1767264001000L,
                rating = PhotoRating(rateScore = 0.80f, rarityKey = PhotoRarity.EPIC.englishCode),
            ),
            MemoryRecord(
                id = "r124-legendary",
                photoPath = p3,
                note = "落日红砖",
                location = "小樽",
                timestampMillis = 1767264002000L,
                rating = PhotoRating(rateScore = 0.89f, rarityKey = PhotoRarity.LEGENDARY.englishCode),
            ),
            MemoryRecord(
                id = "r124-mythic",
                photoPath = p4,
                note = "月光港湾",
                location = "青岛",
                timestampMillis = 1767264003000L,
                rating = PhotoRating(rateScore = 0.96f, rarityKey = PhotoRarity.MYTHIC.englishCode),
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

    private fun composeLabeledSideBySide(
        left: Pair<String, Bitmap>,
        right: Pair<String, Bitmap>,
        tileWidth: Int,
        tileHeight: Int,
    ): Bitmap {
        val headerH = 44
        val gap = 16
        val pad = 16
        val totalW = pad * 2 + tileWidth * 2 + gap
        val totalH = pad * 2 + headerH + tileHeight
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

        listOf(0 to left, 1 to right).forEach { (col, item) ->
            val (label, bmp) = item
            val x = pad + col * (tileWidth + gap)
            val y = pad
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
    fun sevenTierRarityMappingIsMonotonicAndStrictlyCappedAt016() {
        val orderedRarities = listOf(
            PhotoRarity.COMMON,
            PhotoRarity.UNCOMMON,
            PhotoRarity.RARE,
            PhotoRarity.ARTIFACT,
            PhotoRarity.EPIC,
            PhotoRarity.LEGENDARY,
            PhotoRarity.MYTHIC,
        )
        assertEquals("应完整覆盖 7 阶 PhotoRarity", PhotoRarity.entries.size, orderedRarities.size)

        var prevCombined = 0f
        var prevTiltPeak = 0f
        for (rarity in orderedRarities) {
            val profile = RarityGyroSheenContract.profileFor(rarity)
            assertEquals(rarity, profile.rarity)
            assertTrue(
                "${rarity.name} 静态配置峰值 (${profile.maxCombinedPeakAlpha}) 须严格 <= 0.16f",
                profile.maxCombinedPeakAlpha > 0f &&
                    profile.maxCombinedPeakAlpha <= RarityGyroSheenContract.MAX_PEAK_ALPHA + 1e-6f,
            )
            assertTrue(
                "${rarity.name} 静态配置峰值须严格单调递增",
                profile.maxCombinedPeakAlpha > prevCombined,
            )

            // 极限倾角 + 偏航角下仍严格封顶 <= 0.16f
            val extremeFrame = RarityGyroSheenContract.computeSheenFrame(
                rarity = rarity,
                yawDeg = 90f,
                tiltX = 2.0f,
                tiltY = 2.0f,
                reduceMotion = false,
                thermalTier = RackThermalRenderTier.FULL,
            )
            assertTrue(extremeFrame.enabled)
            assertTrue(
                "${rarity.name} 极限帧叠加峰值 (${extremeFrame.combinedPeakAlpha}) 须严格 <= 0.16f",
                extremeFrame.combinedPeakAlpha <= RarityGyroSheenContract.MAX_PEAK_ALPHA + 1e-6f,
            )
            assertTrue(
                "${rarity.name} 倾斜帧峰值须随稀有度单调递增",
                extremeFrame.combinedPeakAlpha > prevTiltPeak,
            )

            prevCombined = profile.maxCombinedPeakAlpha
            prevTiltPeak = extremeFrame.combinedPeakAlpha
        }

        // 高阶稀有度具备伴生微光斜带，常规档保持单一极简象牙微光
        assertEquals(0f, RarityGyroSheenContract.profileFor(PhotoRarity.COMMON).maxSecondaryAlpha, 1e-6f)
        assertTrue(RarityGyroSheenContract.profileFor(PhotoRarity.RARE).maxSecondaryAlpha > 0f)
        assertTrue(RarityGyroSheenContract.profileFor(PhotoRarity.LEGENDARY).maxSecondaryAlpha > 0f)
        assertTrue(RarityGyroSheenContract.profileFor(PhotoRarity.MYTHIC).maxSecondaryAlpha > 0f)
    }

    @Test
    fun tiltAndYawFusionIsContinuousSmoothAndSanitizesNonFiniteInputs() {
        // 1. 沿 tiltX ∈ [-1.0, 1.0] 步进 0.05 验证中心位置、入射角与峰值均连续平滑无跳变
        var prev = RarityGyroSheenContract.computeSheenFrame(
            rarity = PhotoRarity.LEGENDARY,
            yawDeg = 12f,
            tiltX = -1.0f,
            tiltY = 0.15f,
        )
        for (step in -19..20) {
            val tx = step * 0.05f
            val cur = RarityGyroSheenContract.computeSheenFrame(
                rarity = PhotoRarity.LEGENDARY,
                yawDeg = 12f,
                tiltX = tx,
                tiltY = 0.15f,
            )
            assertTrue("bandCenterX 在 tiltX=$tx 处须平滑无跳变", abs(cur.bandCenterX - prev.bandCenterX) < 0.04f)
            assertTrue("incidenceAngleDeg 在 tiltX=$tx 处须平滑无跳变", abs(cur.incidenceAngleDeg - prev.incidenceAngleDeg) < 2.0f)
            assertTrue("peakAlpha 在 tiltX=$tx 处须平滑无跳变", abs(cur.peakAlpha - prev.peakAlpha) < 0.02f)
            assertTrue("bandCenterX 随 tiltX 增大应单调右移", cur.bandCenterX >= prev.bandCenterX - 1e-5f)
            prev = cur
        }

        // 2. 沿 yawDeg ∈ [-60°, 60°] 逐度步进平滑无跳变
        var prevYaw = RarityGyroSheenContract.computeSheenFrame(
            rarity = PhotoRarity.EPIC,
            yawDeg = -60f,
            tiltX = 0.45f,
            tiltY = -0.1f,
        )
        for (deg in -59..60) {
            val curYaw = RarityGyroSheenContract.computeSheenFrame(
                rarity = PhotoRarity.EPIC,
                yawDeg = deg.toFloat(),
                tiltX = 0.45f,
                tiltY = -0.1f,
            )
            assertTrue("yaw=$deg° bandCenterX 须连续平滑", abs(curYaw.bandCenterX - prevYaw.bandCenterX) < 0.01f)
            assertTrue("yaw=$deg° incidenceAngleDeg 须连续平滑", abs(curYaw.incidenceAngleDeg - prevYaw.incidenceAngleDeg) < 0.5f)
            prevYaw = curYaw
        }

        // 3. tiltX = 0.45f 时掠射增益应显著高于 0° 平持
        val flat = RarityGyroSheenContract.computeSheenFrame(
            rarity = PhotoRarity.MYTHIC,
            yawDeg = 0f,
            tiltX = 0f,
            tiltY = 0f,
        )
        val tilted = RarityGyroSheenContract.computeSheenFrame(
            rarity = PhotoRarity.MYTHIC,
            yawDeg = 0f,
            tiltX = 0.45f,
            tiltY = 0f,
        )
        assertTrue("倾斜 tiltX=0.45f 应提升纸面掠射微光", tilted.peakAlpha > flat.peakAlpha)
        assertTrue("倾斜 tiltX=0.45f 应带动光泽带中心右移", tilted.bandCenterX > flat.bandCenterX)

        // 4. 非有限输入安全归零
        for (bad in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            val safe = RarityGyroSheenContract.computeSheenFrame(
                rarity = PhotoRarity.EPIC,
                yawDeg = bad,
                tiltX = bad,
                tiltY = bad,
            )
            assertTrue(safe.peakAlpha.isFinite() && safe.bandCenterX.isFinite() && safe.incidenceAngleDeg.isFinite())
            assertEquals(0.50f, safe.bandCenterX, 1e-5f)
            assertEquals(0.46f, safe.bandCenterY, 1e-5f)
            assertEquals(RarityGyroSheenContract.BASE_INCIDENCE_ANGLE_DEG, safe.incidenceAngleDeg, 1e-5f)
        }
    }

    @Test
    fun reducedMotionLocksAtZeroAndThermalBudgetGatesModerateAndSevere() {
        // 1. 减弱动效态锁定静态 0° 无漂移
        val rmZero = RarityGyroSheenContract.computeSheenFrame(
            rarity = PhotoRarity.MYTHIC,
            yawDeg = 0f,
            tiltX = 0f,
            tiltY = 0f,
            reduceMotion = true,
            thermalTier = RackThermalRenderTier.FULL,
        )
        val rmTilted = RarityGyroSheenContract.computeSheenFrame(
            rarity = PhotoRarity.MYTHIC,
            yawDeg = 35f,
            tiltX = 0.85f,
            tiltY = -0.60f,
            reduceMotion = true,
            thermalTier = RackThermalRenderTier.FULL,
        )
        assertEquals("减弱动效态光泽带中心 X 须锁定静态 0°", rmZero.bandCenterX, rmTilted.bandCenterX, 1e-6f)
        assertEquals("减弱动效态光泽带中心 Y 须锁定静态 0°", rmZero.bandCenterY, rmTilted.bandCenterY, 1e-6f)
        assertEquals("减弱动效态入射角须锁定静态 0°", rmZero.incidenceAngleDeg, rmTilted.incidenceAngleDeg, 1e-6f)
        assertEquals("减弱动效态峰值 alpha 须锁定静态 0°", rmZero.peakAlpha, rmTilted.peakAlpha, 1e-6f)
        assertEquals("减弱动效态伴生 alpha 须锁定静态 0°", rmZero.secondaryAlpha, rmTilted.secondaryAlpha, 1e-6f)

        // 2. R117 热降级门控：FULL -> 1.0x, MODERATE_TRIMMED -> 0.5x, SEVERE_GUARD -> 关闭 (0f)
        for (rarity in PhotoRarity.entries) {
            val full = RarityGyroSheenContract.computeSheenFrame(
                rarity = rarity,
                yawDeg = 18f,
                tiltX = 0.45f,
                tiltY = 0.20f,
                thermalTier = RackThermalRenderTier.FULL,
            )
            val moderate = RarityGyroSheenContract.computeSheenFrame(
                rarity = rarity,
                yawDeg = 18f,
                tiltX = 0.45f,
                tiltY = 0.20f,
                thermalTier = RackThermalRenderTier.MODERATE_TRIMMED,
            )
            val severe = RarityGyroSheenContract.computeSheenFrame(
                rarity = rarity,
                yawDeg = 18f,
                tiltX = 0.45f,
                tiltY = 0.20f,
                thermalTier = RackThermalRenderTier.SEVERE_GUARD,
            )
            assertTrue(full.enabled)
            assertTrue(moderate.enabled)
            assertFalse("SEVERE_GUARD 下须自动关闭相纸掠射光泽", severe.enabled)
            assertEquals(
                "MODERATE_TRIMMED 下主峰值须严格衰减至 0.5f",
                full.peakAlpha * 0.5f,
                moderate.peakAlpha,
                1e-6f,
            )
            assertEquals(
                "MODERATE_TRIMMED 下伴生峰值须严格衰减至 0.5f",
                full.secondaryAlpha * 0.5f,
                moderate.secondaryAlpha,
                1e-6f,
            )
            assertEquals(0f, severe.peakAlpha, 1e-6f)
            assertEquals(0f, severe.secondaryAlpha, 1e-6f)
        }
    }

    @Test
    fun advancing15FramesOfTiltXAndTiltYTriggersZeroRecompositions() {
        val records = buildRarityRecords()
        val tiltXState = mutableFloatStateOf(0f)
        val tiltYState = mutableFloatStateOf(0f)
        val thermalState = mutableIntStateOf(RackThermalPerformanceContract.THERMAL_STATUS_NORMAL)
        var compositionCount = 0

        composeRule.setContent {
            LifeCameraTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    PbrRackSunlitWallBackground()
                    PostcardRack3D(
                        memories = records,
                        rackYawDegreesProvider = { 0f },
                        scrollOffsetPxProvider = { 0f },
                        tiltXProvider = { tiltXState.floatValue },
                        tiltYProvider = { tiltYState.floatValue },
                        tactile = tactile,
                        thermalLevelProvider = { thermalState.intValue },
                        onCompositionObserved = { compositionCount++ },
                        onSelectPostcard = { _, _ -> },
                    )
                }
            }
        }
        composeRule.waitForIdle()
        assertTrue("首帧应完成 PostcardRack3D 与 4 面初始组合", compositionCount >= 5)
        val baseline = compositionCount

        // 连续更新 tiltX / tiltY 15 帧并穿插热降级状态切换，验证额外重组次数严格为 0
        for (frame in 1..15) {
            composeRule.runOnIdle {
                tiltXState.floatValue = -0.60f + frame * 0.08f
                tiltYState.floatValue = -0.35f + frame * 0.05f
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
            "连续更新 tiltX/tiltY 15 帧额外重组次数须严格为 0",
            0,
            compositionCount - baseline,
        )
    }

    @Test
    fun nativeGraphicsRendersRaritySheenAtTilt045BeforeAfterAndCapturesScreenshots() {
        val records = buildRarityRecords()
        var sheenEnabled by mutableStateOf(false)
        val tiltXState = mutableFloatStateOf(0.45f)
        val tiltYState = mutableFloatStateOf(0.12f)

        composeRule.setContent {
            LifeCameraTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    PbrRackSunlitWallBackground()
                    PostcardRack3D(
                        memories = records,
                        rackYawDegreesProvider = { 0f },
                        scrollOffsetPxProvider = { 0f },
                        tiltXProvider = { tiltXState.floatValue },
                        tiltYProvider = { tiltYState.floatValue },
                        enableRarityGyroSheenOverride = sheenEnabled,
                        tactile = tactile,
                        onSelectPostcard = { _, _ -> },
                    )
                }
            }
        }
        composeRule.waitForIdle()
        val beforeBmp = captureDecorBitmap()

        sheenEnabled = true
        composeRule.waitForIdle()
        val afterBmp = captureDecorBitmap()

        assertTrue("整屏位图尺寸须有效", beforeBmp.width > 200 && beforeBmp.height > 400)
        assertEquals(beforeBmp.width, afterBmp.width)
        assertEquals(beforeBmp.height, afterBmp.height)

        val postcardRegion = AndroidRect(
            (beforeBmp.width * 0.20f).toInt(),
            (beforeBmp.height * 0.14f).toInt(),
            (beforeBmp.width * 0.80f).toInt(),
            (beforeBmp.height * 0.65f).toInt(),
        )
        val diffPixels = countDifferingPixels(beforeBmp, afterBmp, postcardRegion)
        assertTrue(
            "tiltX=0.45f 下稀有/典藏明信片相纸掠射微光应产生可观测光学差异 (diff=$diffPixels)",
            diffPixels > 1000,
        )

        val outDirPath = System.getProperty("captureScreenshotsDir")?.takeIf { it.isNotBlank() }
        if (outDirPath != null) {
            val outDir = File(outDirPath).apply { mkdirs() }
            val fullCompareFile = File(outDir, "r124_rarity_gyro_sheen_tilt045_before_after.png")
            val closeupFile = File(outDir, "r124_rarity_gyro_sheen_tilt045_closeup.png")

            val fullSideBySide = composeLabeledSideBySide(
                left = "Before · tiltX = 0.45f（无稀有度掠射微光）" to beforeBmp,
                right = "After · tiltX = 0.45f（7 阶稀有度相纸掠射光泽）" to afterBmp,
                tileWidth = (beforeBmp.width * 0.54f).toInt(),
                tileHeight = (beforeBmp.height * 0.54f).toInt(),
            )
            FileOutputStream(fullCompareFile).use { fullSideBySide.compress(Bitmap.CompressFormat.PNG, 95, it) }
            fullSideBySide.recycle()

            // 2.5× 局部微距聚焦前排 RARE / EPIC / LEGENDARY / MYTHIC 四张明信片纸面
            val cropW = (beforeBmp.width * 0.64f).toInt().coerceAtLeast(200)
            val cropH = (beforeBmp.height * 0.46f).toInt().coerceAtLeast(240)
            val cropLeft = (beforeBmp.width * 0.18f).toInt().coerceIn(0, beforeBmp.width - cropW)
            val cropTop = (beforeBmp.height * 0.12f).toInt().coerceIn(0, beforeBmp.height - cropH)

            fun cropZoom(src: Bitmap): Bitmap {
                val outW = (cropW * 2.2f).toInt()
                val outH = (cropH * 2.2f).toInt()
                val zoomed = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                AndroidCanvas(zoomed).drawBitmap(
                    src,
                    AndroidRect(cropLeft, cropTop, cropLeft + cropW, cropTop + cropH),
                    AndroidRect(0, 0, outW, outH),
                    AndroidPaint(AndroidPaint.FILTER_BITMAP_FLAG),
                )
                return zoomed
            }

            val zBefore = cropZoom(beforeBmp)
            val zAfter = cropZoom(afterBmp)
            val closeupSideBySide = composeLabeledSideBySide(
                left = "Before · 局部微距（RARE/EPIC/LEGENDARY/MYTHIC）" to zBefore,
                right = "After · 局部微距（tiltX=0.45f 暖金/银盐掠射微光）" to zAfter,
                tileWidth = zBefore.width,
                tileHeight = zBefore.height,
            )
            FileOutputStream(closeupFile).use { closeupSideBySide.compress(Bitmap.CompressFormat.PNG, 95, it) }
            closeupSideBySide.recycle()
            zBefore.recycle()
            zAfter.recycle()

            assertTrue("应落盘整屏 Before/After 对比图", fullCompareFile.isFile && fullCompareFile.length() > 0L)
            assertTrue("应落盘局部微距对比图", closeupFile.isFile && closeupFile.length() > 0L)
        }

        beforeBmp.recycle()
        afterBmp.recycle()
    }

    @Test
    fun sourceGuardrailsVerifyZeroCanvasZeroFadeZeroAnimateDelegatesAndPbrBudget() {
        val rackSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt")
        val contractSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/RarityGyroSheenContract.kt")

        assertTrue(
            "PostcardRack3D.kt 须提供向后兼容 tiltXProvider/tiltYProvider 并接入 RarityGyroSheenContract",
            rackSrc.contains("tiltXProvider: (() -> Float)? = null") &&
                rackSrc.contains("tiltYProvider: (() -> Float)? = null") &&
                rackSrc.contains("RarityGyroSheenContract.computeSheenFrame(") &&
                rackSrc.contains("rackPostcardRarityGyroSheen("),
        )

        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        val animateAsStateDelegateRegex = Regex("""by\s+animate(?:Float|Dp|Color|Int|Offset)AsState\s*\(""")

        for ((name, src) in listOf(
            "PostcardRack3D.kt" to rackSrc,
            "RarityGyroSheenContract.kt" to contractSrc,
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
