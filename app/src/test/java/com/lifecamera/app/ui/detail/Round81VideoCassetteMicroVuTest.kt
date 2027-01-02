package com.lifecamera.app.ui.detail

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.test.core.app.ApplicationProvider
import com.lifecamera.app.data.PhotoExifSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

/**
 * Round 81 留声短片微缩 PBR 磁带条「动态 5 柱暖琥珀 Micro-VU 律动波纹」单测套件：
 * 1. 纯 Kotlin 契约测试：全量验证 [EditorialCassetteMicroVuSpec] 常量、渲染开关门控、250ms 余弦淡入/淡出包络、
 *    短音频对称收口、5 柱对称加权与随时间平滑律动（零 NaN / 零越界）；
 * 2. Robolectric + Android `Canvas` 端到端像素断言：
 *    - 静态 3:4 晒图卡、第 0 帧静止封面与尾帧滑行结束态在磁带中窗区域 0 像素暖琥珀污染；
 *    - 暖棉纸与暗房黑胶双皮肤在留声短片播中态微缩磁带中窗均呈现显著暖琥珀 Micro-VU 像素，且相邻帧柱高存在可见动态变化；
 * 3. 工程红线审计（零 Compose Canvas、零 fadeIn/fadeOut/Crossfade、0 KB 新增 PBR）；
 * 4. 可选环境变量 `R81_COMPARE_OUT_DIR` 触发纯 Android Canvas/Bitmap 视觉对比图导出（零 python3/PIL）。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class Round81VideoCassetteMicroVuTest {

    private fun resolveRepoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            if (File(dir, "app/src/main/java/com/lifecamera/app/ui/detail/EditorialShareCardRenderer.kt").isFile) {
                return dir
            }
            dir = dir.parentFile ?: return dir
        }
        return File(".").absoluteFile
    }

    private fun createScenicPhotoBitmap(): Bitmap {
        val w = 960
        val h = 760
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val skyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                0f,
                0f,
                h * 0.62f,
                intArrayOf(
                    Color.parseColor("#355070"),
                    Color.parseColor("#B56576"),
                    Color.parseColor("#EAAC8B"),
                ),
                floatArrayOf(0f, 0.58f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        c.drawRect(0f, 0f, w.toFloat(), h * 0.62f, skyPaint)
        val sunPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.66f,
                h * 0.48f,
                w * 0.24f,
                intArrayOf(
                    Color.parseColor("#FFF4D4"),
                    Color.argb(140, 255, 206, 146),
                    Color.TRANSPARENT,
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        c.drawCircle(w * 0.66f, h * 0.48f, w * 0.24f, sunPaint)
        val seaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                h * 0.60f,
                0f,
                h.toFloat(),
                intArrayOf(
                    Color.parseColor("#6D597A"),
                    Color.parseColor("#2B3A4E"),
                    Color.parseColor("#1B263B"),
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        c.drawRect(0f, h * 0.60f, w.toFloat(), h.toFloat(), seaPaint)
        return bmp
    }

    private fun isWarmAmberVuPixel(argb: Int): Boolean {
        val r = Color.red(argb)
        val g = Color.green(argb)
        val b = Color.blue(argb)
        // 暖琥珀 #E2A84B @ 0.84f 叠印在深色磁带窗 #151210 并覆 38° 烟熏玻璃后仍显著呈高红、中绿、低蓝特征
        return r >= 135 && g >= 90 && b <= 115 && (r - b) >= 45 && (g - b) >= 18
    }

    private fun countWarmAmberPixelsInCassetteCenterWindow(
        bitmap: Bitmap,
        stripRect: RectF,
    ): Int {
        // 对应左右卷轴之间的居中 Micro-VU 区域：
        // windowLeft = stripRect.left + 38, leftReelRight = windowLeft + 35, rightReelLeft = windowLeft + 79
        val windowLeft = stripRect.left + 38f
        val vuLeft = (windowLeft + 42f).toInt().coerceIn(0, bitmap.width - 1)
        val vuRight = (windowLeft + 72f).toInt().coerceIn(0, bitmap.width - 1)
        val vuTop = (stripRect.centerY() - 10f).toInt().coerceIn(0, bitmap.height - 1)
        val vuBottom = (stripRect.centerY() + 10f).toInt().coerceIn(0, bitmap.height - 1)

        var count = 0
        for (y in vuTop..vuBottom) {
            for (x in vuLeft..vuRight) {
                if (isWarmAmberVuPixel(bitmap.getPixel(x, y))) {
                    count++
                }
            }
        }
        return count
    }

    private fun countDiffPixelsInCassetteCenterWindow(
        a: Bitmap,
        b: Bitmap,
        stripRect: RectF,
        channelThreshold: Int = 18,
    ): Int {
        val windowLeft = stripRect.left + 38f
        val vuLeft = (windowLeft + 42f).toInt().coerceIn(0, a.width - 1)
        val vuRight = (windowLeft + 72f).toInt().coerceIn(0, a.width - 1)
        val vuTop = (stripRect.centerY() - 10f).toInt().coerceIn(0, a.height - 1)
        val vuBottom = (stripRect.centerY() + 10f).toInt().coerceIn(0, a.height - 1)

        var diffCount = 0
        for (y in vuTop..vuBottom) {
            for (x in vuLeft..vuRight) {
                val pa = a.getPixel(x, y)
                val pb = b.getPixel(x, y)
                val dr = abs(Color.red(pa) - Color.red(pb))
                val dg = abs(Color.green(pa) - Color.green(pb))
                val db = abs(Color.blue(pa) - Color.blue(pb))
                if (dr >= channelThreshold || dg >= channelThreshold || db >= channelThreshold) {
                    diffCount++
                }
            }
        }
        return diffCount
    }

    @Test
    fun microVuSpecConstantsAndGateConditionsAreStrict() {
        assertEquals(5, EditorialCassetteMicroVuSpec.BAR_COUNT)
        assertEquals(250L, EditorialCassetteMicroVuSpec.FADE_ENVELOPE_MS)
        assertEquals(0.18f, EditorialCassetteMicroVuSpec.MIN_BAR_FRACTION, 0.0001f)
        assertEquals(1.0f, EditorialCassetteMicroVuSpec.MAX_BAR_FRACTION, 0.0001f)
        assertEquals(0xD6E2A84B.toInt(), EditorialCassetteMicroVuSpec.WARM_AMBER_VU_ARGB)

        // 1. 静态 3:4 晒图卡（currentElapsedMs == null）严格返回 false
        assertFalse(EditorialCassetteMicroVuSpec.shouldRenderMicroVu(0f, null, 8000L))
        assertFalse(EditorialCassetteMicroVuSpec.shouldRenderMicroVu(144f, null, 8000L))

        // 2. 第 0 帧静止封面（reelAngleDeg <= 0f 或 currentElapsedMs <= 0L）严格返回 false
        assertFalse(EditorialCassetteMicroVuSpec.shouldRenderMicroVu(0f, 0L, 8000L))
        assertFalse(EditorialCassetteMicroVuSpec.shouldRenderMicroVu(0f, 3200L, 8000L))
        assertFalse(EditorialCassetteMicroVuSpec.shouldRenderMicroVu(-12f, 3200L, 8000L))
        assertFalse(EditorialCassetteMicroVuSpec.shouldRenderMicroVu(Float.NaN, 3200L, 8000L))
        assertFalse(EditorialCassetteMicroVuSpec.shouldRenderMicroVu(Float.POSITIVE_INFINITY, 3200L, 8000L))
        assertFalse(EditorialCassetteMicroVuSpec.shouldRenderMicroVu(45f, 0L, 8000L))
        assertFalse(EditorialCassetteMicroVuSpec.shouldRenderMicroVu(45f, -50L, 8000L))

        // 3. 尾帧滑行结束态（currentElapsedMs >= voiceDurationMs）与非法时长（voiceDurationMs <= 0L）严格返回 false
        assertFalse(EditorialCassetteMicroVuSpec.shouldRenderMicroVu(360f, 8000L, 8000L))
        assertFalse(EditorialCassetteMicroVuSpec.shouldRenderMicroVu(410f, 8450L, 8000L))
        assertFalse(EditorialCassetteMicroVuSpec.shouldRenderMicroVu(90f, 100L, 0L))
        assertFalse(EditorialCassetteMicroVuSpec.shouldRenderMicroVu(90f, 100L, -1000L))

        // 4. 播中态严格返回 true
        assertTrue(EditorialCassetteMicroVuSpec.shouldRenderMicroVu(0.1f, 1L, 8000L))
        assertTrue(EditorialCassetteMicroVuSpec.shouldRenderMicroVu(144f, 3200L, 8000L))
        assertTrue(EditorialCassetteMicroVuSpec.shouldRenderMicroVu(359f, 7999L, 8000L))
    }

    @Test
    fun cosineEnvelopeFadeInFadeOutAndShortAudioSymmetryAreMonotonic() {
        val duration = 8000L
        assertEquals(0f, EditorialCassetteMicroVuSpec.computeEnvelopeFactor(0L, duration), 0.0001f)
        assertEquals(0f, EditorialCassetteMicroVuSpec.computeEnvelopeFactor(-10L, duration), 0.0001f)
        assertEquals(0f, EditorialCassetteMicroVuSpec.computeEnvelopeFactor(duration, duration), 0.0001f)
        assertEquals(0f, EditorialCassetteMicroVuSpec.computeEnvelopeFactor(duration + 200L, duration), 0.0001f)
        assertEquals(0f, EditorialCassetteMicroVuSpec.computeEnvelopeFactor(100L, 0L), 0.0001f)

        // 前 250ms 严格单调递增至 1f
        var prev = -1f
        for (ms in 0L..250L step 25L) {
            val env = EditorialCassetteMicroVuSpec.computeEnvelopeFactor(ms, duration)
            assertTrue("淡入包络须落在 [0, 1]（ms=$ms, env=$env）", env in 0f..1f)
            assertTrue("淡入包络须单调递增（ms=$ms, prev=$prev, env=$env）", env > prev)
            prev = env
        }
        assertEquals(0.5f, EditorialCassetteMicroVuSpec.computeEnvelopeFactor(125L, duration), 0.001f)
        assertEquals(1f, EditorialCassetteMicroVuSpec.computeEnvelopeFactor(250L, duration), 0.0001f)
        assertEquals(1f, EditorialCassetteMicroVuSpec.computeEnvelopeFactor(4000L, duration), 0.0001f)
        assertEquals(1f, EditorialCassetteMicroVuSpec.computeEnvelopeFactor(7750L, duration), 0.0001f)

        // 末尾 250ms 严格单调递减至 0f
        prev = 2f
        for (ms in 7750L..8000L step 25L) {
            val env = EditorialCassetteMicroVuSpec.computeEnvelopeFactor(ms, duration)
            assertTrue("淡出包络须落在 [0, 1]（ms=$ms, env=$env）", env in 0f..1f)
            assertTrue("淡出包络须单调递减（ms=$ms, prev=$prev, env=$env）", env < prev)
            prev = env
        }
        assertEquals(0.5f, EditorialCassetteMicroVuSpec.computeEnvelopeFactor(7875L, duration), 0.001f)

        // 短音频（< 500ms，如 300ms）按 min(250, 300 / 2) = 150ms 对称收口
        val shortDuration = 300L
        assertEquals(1f, EditorialCassetteMicroVuSpec.computeEnvelopeFactor(150L, shortDuration), 0.0001f)
        for (offset in 10L..140L step 10L) {
            val left = EditorialCassetteMicroVuSpec.computeEnvelopeFactor(offset, shortDuration)
            val right = EditorialCassetteMicroVuSpec.computeEnvelopeFactor(shortDuration - offset, shortDuration)
            assertEquals("短音频首尾包络须严格对称（offset=$offset）", left, right, 0.0001f)
        }
        var shortPrev = -1f
        for (ms in 0L..150L step 15L) {
            val env = EditorialCassetteMicroVuSpec.computeEnvelopeFactor(ms, shortDuration)
            assertTrue("短音频前半段须单调递增（ms=$ms）", env > shortPrev)
            shortPrev = env
        }
    }

    @Test
    fun barHeightsAnimateSmoothlyWithCenterWeightingAndNoNaNOrOutOfBounds() {
        val duration = 8000L

        // 包络为 0 时全量返回 0f
        val zeroBars = EditorialCassetteMicroVuSpec.computeBarHeightsFraction(0L, duration)
        assertEquals(5, zeroBars.size)
        assertTrue(zeroBars.all { it == 0f })

        val endBars = EditorialCassetteMicroVuSpec.computeBarHeightsFraction(duration, duration)
        assertEquals(5, endBars.size)
        assertTrue(endBars.all { it == 0f })

        // 多帧采样统计：无 NaN / 无越界，中间柱平均高度高于外侧柱，且相邻帧平滑变化
        val sums = DoubleArray(EditorialCassetteMicroVuSpec.BAR_COUNT)
        var sampleCount = 0
        var maxStepDelta = 0f
        var changedFramePairs = 0
        var prevBars: FloatArray? = null

        for (ms in 500L..7500L step 50L) {
            val bars = EditorialCassetteMicroVuSpec.computeBarHeightsFraction(ms, duration)
            assertEquals(5, bars.size)
            for (i in bars.indices) {
                val h = bars[i]
                assertTrue("柱高不得为 NaN 或越界（ms=$ms, i=$i, h=$h）", h.isFinite() && h in EditorialCassetteMicroVuSpec.MIN_BAR_FRACTION..EditorialCassetteMicroVuSpec.MAX_BAR_FRACTION)
                sums[i] += h.toDouble()
            }
            if (prevBars != null) {
                var frameDelta = 0f
                for (i in bars.indices) {
                    val d = abs(bars[i] - prevBars[i])
                    if (d > maxStepDelta) maxStepDelta = d
                    frameDelta += d
                }
                if (frameDelta > 0.01f) changedFramePairs++
            }
            prevBars = bars
            sampleCount++
        }

        val avgs = sums.map { it / sampleCount }
        assertTrue(
            "中间柱（bar[2]=${avgs[2]}）平均能量须高于次外侧柱（bar[1]=${avgs[1]}, bar[3]=${avgs[3]}）",
            avgs[2] > avgs[1] && avgs[2] > avgs[3],
        )
        assertTrue(
            "次外侧柱（bar[1]=${avgs[1]}, bar[3]=${avgs[3]}）平均能量须高于最外侧柱（bar[0]=${avgs[0]}, bar[4]=${avgs[4]}）",
            avgs[1] > avgs[0] && avgs[3] > avgs[4],
        )
        assertTrue("50ms 相邻帧须呈现平滑律动而非高频剧烈抖动（maxStepDelta=$maxStepDelta）", maxStepDelta < 0.35f)
        assertTrue("播中态相邻帧须持续产生可见律动变化（changedFramePairs=$changedFramePairs）", changedFramePairs > sampleCount * 0.9)
    }

    @Test
    fun robolectricRenderVerifiesZeroPollutionOnStaticAndCoverAndDynamicWarmAmberVuDuringPlayback() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val photo = createScenicPhotoBitmap()
        val ts = 1_767_139_200_000L
        val durationMs = 8000L
        val exif = PhotoExifSnapshot(
            focalLengthMm = "35mm",
            aperture = "f/1.8",
            shutterSpeed = "1/250s",
            iso = "ISO 100",
        )
        val story = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛。"
        val location = "青岛 · 八大关"

        try {
            for (style in listOf(ShareCardStyle.WARM_COTTON, ShareCardStyle.DARKROOM_VINYL)) {
                val base = EditorialShareCardRenderer.prepareDynamicShareCardBase(
                    context = context,
                    photoBitmap = photo,
                    story = story,
                    location = location,
                    timestampMillis = ts,
                    hasVoiceMemo = true,
                    voiceDurationMs = durationMs,
                    exifSnapshot = exif,
                    style = style,
                    cardIndex = 1,
                )
                val stripRect = base.cassetteStripRect
                val staticCard = EditorialShareCardRenderer.renderDoubleSidedEditorialBitmap(
                    context = context,
                    photoBitmap = photo,
                    story = story,
                    location = location,
                    timestampMillis = ts,
                    hasVoiceMemo = true,
                    voiceDurationMs = durationMs,
                    exifSnapshot = exif,
                    style = style,
                    cardIndex = 1,
                )
                val coverFrame0 = Bitmap.createBitmap(
                    EditorialShareCardRenderer.SHARE_CARD_3X4_WIDTH_PX,
                    EditorialShareCardRenderer.SHARE_CARD_3X4_HEIGHT_PX,
                    Bitmap.Config.ARGB_8888,
                )
                val tailCoastFrame = Bitmap.createBitmap(
                    EditorialShareCardRenderer.SHARE_CARD_3X4_WIDTH_PX,
                    EditorialShareCardRenderer.SHARE_CARD_3X4_HEIGHT_PX,
                    Bitmap.Config.ARGB_8888,
                )
                val midFrameA = Bitmap.createBitmap(
                    EditorialShareCardRenderer.SHARE_CARD_3X4_WIDTH_PX,
                    EditorialShareCardRenderer.SHARE_CARD_3X4_HEIGHT_PX,
                    Bitmap.Config.ARGB_8888,
                )
                val midFrameB = Bitmap.createBitmap(
                    EditorialShareCardRenderer.SHARE_CARD_3X4_WIDTH_PX,
                    EditorialShareCardRenderer.SHARE_CARD_3X4_HEIGHT_PX,
                    Bitmap.Config.ARGB_8888,
                )
                val assets = EditorialShareCardRenderer.DynamicCassetteBitmapCache.open(context)
                try {
                    // 第 0 帧封面（reelAngleDeg = 0f, currentElapsedMs = 0L）
                    EditorialShareCardRenderer.renderFrame(
                        context = context,
                        base = base,
                        targetCanvas = Canvas(coverFrame0),
                        reelAngleDeg = 0f,
                        ledPulseAlpha = 1f,
                        currentElapsedMs = 0L,
                        cachedAssets = assets,
                    )
                    // 尾帧滑行结束态（currentElapsedMs = durationMs）
                    EditorialShareCardRenderer.renderFrame(
                        context = context,
                        base = base,
                        targetCanvas = Canvas(tailCoastFrame),
                        reelAngleDeg = 420f,
                        ledPulseAlpha = 0.6f,
                        currentElapsedMs = durationMs,
                        cachedAssets = assets,
                    )
                    // 播中态帧 A（t = 3200ms, reelAngleDeg = 144f）
                    EditorialShareCardRenderer.renderFrame(
                        context = context,
                        base = base,
                        targetCanvas = Canvas(midFrameA),
                        reelAngleDeg = 144f,
                        ledPulseAlpha = 0.92f,
                        currentElapsedMs = 3200L,
                        cachedAssets = assets,
                    )
                    // 播中态相邻帧 B（t = 3450ms, reelAngleDeg = 156f）
                    EditorialShareCardRenderer.renderFrame(
                        context = context,
                        base = base,
                        targetCanvas = Canvas(midFrameB),
                        reelAngleDeg = 156f,
                        ledPulseAlpha = 0.88f,
                        currentElapsedMs = 3450L,
                        cachedAssets = assets,
                    )

                    // 1. 静态 3:4 晒图卡、第 0 帧封面与尾帧滑行态：磁带中窗区域 0 像素暖琥珀污染
                    val staticAmber = countWarmAmberPixelsInCassetteCenterWindow(staticCard, stripRect)
                    val coverAmber = countWarmAmberPixelsInCassetteCenterWindow(coverFrame0, stripRect)
                    val tailAmber = countWarmAmberPixelsInCassetteCenterWindow(tailCoastFrame, stripRect)
                    assertEquals("$style 静态 3:4 晒图卡磁带中窗须 0 像素暖琥珀污染", 0, staticAmber)
                    assertEquals("$style 第 0 帧封面磁带中窗须 0 像素暖琥珀污染", 0, coverAmber)
                    assertEquals("$style 尾帧滑行结束态磁带中窗须 0 像素暖琥珀污染", 0, tailAmber)

                    // 静态卡与第 0 帧封面在磁带中窗区域像素 100% 一致
                    val staticVsCoverDiff = countDiffPixelsInCassetteCenterWindow(staticCard, coverFrame0, stripRect, channelThreshold = 1)
                    assertEquals("$style 静态卡与第 0 帧封面在磁带中窗区域须像素完全一致", 0, staticVsCoverDiff)

                    // 2. 留声短片播中态：双皮肤磁带中窗均出现显著暖琥珀 Micro-VU 像素
                    val midAmberA = countWarmAmberPixelsInCassetteCenterWindow(midFrameA, stripRect)
                    val midAmberB = countWarmAmberPixelsInCassetteCenterWindow(midFrameB, stripRect)
                    assertTrue(
                        "$style 播中态帧 A 磁带中窗须呈现显著暖琥珀 Micro-VU 像素（实测=$midAmberA）",
                        midAmberA >= 40,
                    )
                    assertTrue(
                        "$style 播中态帧 B 磁带中窗须呈现显著暖琥珀 Micro-VU 像素（实测=$midAmberB）",
                        midAmberB >= 40,
                    )

                    // 3. 相邻帧之间 Micro-VU 柱高存在可见动态变化
                    val frameDynamicDiff = countDiffPixelsInCassetteCenterWindow(midFrameA, midFrameB, stripRect, channelThreshold = 18)
                    assertTrue(
                        "$style 相邻播中帧在磁带中窗区域须呈现可见动态柱高变化（实测变化像素=$frameDynamicDiff）",
                        frameDynamicDiff >= 12,
                    )
                } finally {
                    assets.close()
                    base.close()
                    staticCard.recycle()
                    coverFrame0.recycle()
                    tailCoastFrame.recycle()
                    midFrameA.recycle()
                    midFrameB.recycle()
                }
            }
        } finally {
            if (!photo.isRecycled) photo.recycle()
        }
    }

    @Test
    fun engineeringRedLinesHold() {
        val repoRoot = resolveRepoRoot()
        val rendererSrc = File(
            repoRoot,
            "app/src/main/java/com/lifecamera/app/ui/detail/EditorialShareCardRenderer.kt",
        ).readText()

        val forbiddenCanvas = "androidx.compose.foundation.Can" + "vas"
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("

        assertFalse("EditorialShareCardRenderer 严禁引入 Compose Canvas", rendererSrc.contains(forbiddenCanvas))
        assertFalse("EditorialShareCardRenderer 严禁包含 fadeIn(", rendererSrc.contains(forbiddenFadeIn))
        assertFalse("EditorialShareCardRenderer 严禁包含 fadeOut(", rendererSrc.contains(forbiddenFadeOut))
        assertFalse("EditorialShareCardRenderer 严禁包含 Crossfade(", rendererSrc.contains(forbiddenCrossfade))

        assertTrue("须定义纯 Kotlin 契约 EditorialCassetteMicroVuSpec", rendererSrc.contains("internal object EditorialCassetteMicroVuSpec"))
        assertTrue("drawMiniaturePbrCassetteStrip 须接入 shouldRenderMicroVu 门控", rendererSrc.contains("EditorialCassetteMicroVuSpec.shouldRenderMicroVu("))
        assertTrue("drawMiniaturePbrCassetteStrip 须接入 computeBarHeightsFraction 计算", rendererSrc.contains("EditorialCassetteMicroVuSpec.computeBarHeightsFraction("))

        val drawableDir = File(repoRoot, "app/src/main/res/drawable-nodpi")
        val pbrBytes = drawableDir.listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() } ?: 0L
        assertTrue("全仓 PBR 贴图总体积须维持 < 1.5 MB（实测 ${pbrBytes / 1024} KB）", pbrBytes in 1L until 1_500_000L)
    }

    /**
     * 可选视觉对比图导出工具测试：仅在显式设置 `R81_COMPARE_OUT_DIR` 环境变量时执行，
     * 纯 Android Canvas/Bitmap 渲染与拼合（零 python3/PIL），常规单测自动跳过。
     */
    @Test
    fun exportVisualComparisonSheetsWhenRequested() {
        val outDirPath = System.getenv("R81_COMPARE_OUT_DIR").orEmpty().trim()
        assumeTrue("未指定 R81_COMPARE_OUT_DIR，跳过对比图导出", outDirPath.isNotEmpty())

        val outDir = File(outDirPath).apply { mkdirs() }
        val context = ApplicationProvider.getApplicationContext<Application>()
        val photo = createScenicPhotoBitmap()
        val ts = 1_767_139_200_000L
        val durationMs = 8000L
        val exif = PhotoExifSnapshot(
            focalLengthMm = "35mm",
            aperture = "f/1.8",
            shutterSpeed = "1/250s",
            iso = "ISO 100",
        )
        val story = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛。"
        val location = "青岛 · 八大关"

        val assets = EditorialShareCardRenderer.DynamicCassetteBitmapCache.open(context)
        try {
            val warmBase = EditorialShareCardRenderer.prepareDynamicShareCardBase(
                context = context,
                photoBitmap = photo,
                story = story,
                location = location,
                timestampMillis = ts,
                hasVoiceMemo = true,
                voiceDurationMs = durationMs,
                exifSnapshot = exif,
                style = ShareCardStyle.WARM_COTTON,
                cardIndex = 1,
            )
            val darkBase = EditorialShareCardRenderer.prepareDynamicShareCardBase(
                context = context,
                photoBitmap = photo,
                story = story,
                location = location,
                timestampMillis = ts,
                hasVoiceMemo = true,
                voiceDurationMs = durationMs,
                exifSnapshot = exif,
                style = ShareCardStyle.DARKROOM_VINYL,
                cardIndex = 1,
            )

            val warmBefore = Bitmap.createBitmap(1080, 1440, Bitmap.Config.ARGB_8888)
            val warmAfter = Bitmap.createBitmap(1080, 1440, Bitmap.Config.ARGB_8888)
            val darkBefore = Bitmap.createBitmap(1080, 1440, Bitmap.Config.ARGB_8888)
            val darkAfter = Bitmap.createBitmap(1080, 1440, Bitmap.Config.ARGB_8888)

            try {
                // Before：静态无 VU（第 0 帧封面态 reelAngleDeg = 0f, currentElapsedMs = 0L）
                EditorialShareCardRenderer.renderFrame(
                    context = context,
                    base = warmBase,
                    targetCanvas = Canvas(warmBefore),
                    reelAngleDeg = 0f,
                    ledPulseAlpha = 1f,
                    currentElapsedMs = 0L,
                    cachedAssets = assets,
                )
                EditorialShareCardRenderer.renderFrame(
                    context = context,
                    base = darkBase,
                    targetCanvas = Canvas(darkBefore),
                    reelAngleDeg = 0f,
                    ledPulseAlpha = 1f,
                    currentElapsedMs = 0L,
                    cachedAssets = assets,
                )

                // After：播中态 5 柱暖琥珀 Micro-VU（t = 3200ms, reelAngleDeg = 144f）
                EditorialShareCardRenderer.renderFrame(
                    context = context,
                    base = warmBase,
                    targetCanvas = Canvas(warmAfter),
                    reelAngleDeg = 144f,
                    ledPulseAlpha = 0.92f,
                    currentElapsedMs = 3200L,
                    cachedAssets = assets,
                )
                EditorialShareCardRenderer.renderFrame(
                    context = context,
                    base = darkBase,
                    targetCanvas = Canvas(darkAfter),
                    reelAngleDeg = 144f,
                    ledPulseAlpha = 0.92f,
                    currentElapsedMs = 3200L,
                    cachedAssets = assets,
                )

                writeCassetteStrip2xComparison(
                    stripRect = warmBase.cassetteStripRect,
                    warmBefore = warmBefore,
                    warmAfter = warmAfter,
                    darkBefore = darkBefore,
                    darkAfter = darkAfter,
                    outFile = File(outDir, "r81_video_midframe_vu_2x_compare.png"),
                )
                writeFullSideBySideOverview(
                    warmAfter = warmAfter,
                    darkAfter = darkAfter,
                    outFile = File(outDir, "r81_after_video_midframe_full.png"),
                )
            } finally {
                warmBefore.recycle()
                warmAfter.recycle()
                darkBefore.recycle()
                darkAfter.recycle()
                warmBase.close()
                darkBase.close()
            }
        } finally {
            assets.close()
            if (!photo.isRecycled) photo.recycle()
        }
    }

    private fun writeCassetteStrip2xComparison(
        stripRect: RectF,
        warmBefore: Bitmap,
        warmAfter: Bitmap,
        darkBefore: Bitmap,
        darkAfter: Bitmap,
        outFile: File,
    ) {
        val marginX = 28
        val marginY = 24
        val srcRect = Rect(
            (stripRect.left - marginX).toInt().coerceAtLeast(0),
            (stripRect.top - marginY).toInt().coerceAtLeast(0),
            (stripRect.right + marginX).toInt().coerceAtMost(1080),
            (stripRect.bottom + marginY).toInt().coerceAtMost(1440),
        )
        val zoom = 2
        val tileW = srcRect.width() * zoom
        val tileH = srcRect.height() * zoom
        val pad = 32
        val colGap = 28
        val headerH = 88
        val labelH = 40
        val rowGap = 28

        val sheetW = pad * 2 + tileW * 2 + colGap
        val sheetH = headerH + (labelH + tileH) * 2 + rowGap + pad
        val sheet = Bitmap.createBitmap(sheetW, sheetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(Color.parseColor("#161310"))

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F5EFE4")
            textSize = 30f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E2A84B")
            textSize = 21f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = Color.parseColor("#54483D")
        }

        canvas.drawText(
            "Round 81 · 微缩 PBR 磁带条 2x 放大对比（Before 静态无 VU vs After 播中 5 柱暖琥珀 Micro-VU）",
            pad.toFloat(),
            54f,
            titlePaint,
        )

        val grid = listOf(
            listOf(
                "WARM COTTON · BEFORE (Static / Cover, 0 VU)" to warmBefore,
                "WARM COTTON · AFTER (Playing 00:03, 5-Bar Amber VU)" to warmAfter,
            ),
            listOf(
                "DARKROOM VINYL · BEFORE (Static / Cover, 0 VU)" to darkBefore,
                "DARKROOM VINYL · AFTER (Playing 00:03, 5-Bar Amber VU)" to darkAfter,
            ),
        )

        grid.forEachIndexed { rowIdx, cols ->
            val rowTop = headerH + rowIdx * (labelH + tileH + rowGap)
            cols.forEachIndexed { colIdx, (label, bmp) ->
                val x = pad + colIdx * (tileW + colGap)
                canvas.drawText(label, x.toFloat(), (rowTop + 26).toFloat(), labelPaint)
                val dst = RectF(
                    x.toFloat(),
                    (rowTop + labelH).toFloat(),
                    (x + tileW).toFloat(),
                    (rowTop + labelH + tileH).toFloat(),
                )
                canvas.drawBitmap(bmp, srcRect, dst, imgPaint)
                canvas.drawRect(dst, borderPaint)
            }
        }

        FileOutputStream(outFile).use { out ->
            sheet.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        sheet.recycle()
    }

    private fun writeFullSideBySideOverview(
        warmAfter: Bitmap,
        darkAfter: Bitmap,
        outFile: File,
    ) {
        val cardW = 540
        val cardH = 720
        val pad = 32
        val gap = 28
        val headerH = 82
        val labelH = 36

        val sheetW = pad * 2 + cardW * 2 + gap
        val sheetH = headerH + labelH + cardH + pad
        val sheet = Bitmap.createBitmap(sheetW, sheetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(Color.parseColor("#161310"))

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F5EFE4")
            textSize = 26f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#DEC69E")
            textSize = 20f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = Color.parseColor("#54483D")
        }

        canvas.drawText(
            "Round 81 · 暖棉纸 & 暗房黑胶留声短片播中态 3:4 完整画幅总览（t = 3.2s / 8.0s）",
            pad.toFloat(),
            50f,
            titlePaint,
        )

        val cards = listOf(
            "WARM COTTON · PLAYING 00:03" to warmAfter,
            "DARKROOM VINYL · PLAYING 00:03" to darkAfter,
        )
        cards.forEachIndexed { idx, (label, bmp) ->
            val x = pad + idx * (cardW + gap)
            canvas.drawText(label, x.toFloat(), (headerH + 24).toFloat(), labelPaint)
            val dst = RectF(
                x.toFloat(),
                (headerH + labelH).toFloat(),
                (x + cardW).toFloat(),
                (headerH + labelH + cardH).toFloat(),
            )
            canvas.drawBitmap(bmp, null, dst, imgPaint)
            canvas.drawRect(dst, borderPaint)
        }

        FileOutputStream(outFile).use { out ->
            sheet.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        sheet.recycle()
    }
}
