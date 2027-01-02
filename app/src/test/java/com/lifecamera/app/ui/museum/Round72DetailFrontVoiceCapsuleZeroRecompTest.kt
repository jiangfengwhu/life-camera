package com.lifecamera.app.ui.museum

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.view.View
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.ui.theme.LifeCameraTheme
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
 * 第 72 轮（详情页正面留声微胶囊全文件最后 2 处组合期颜色动画清零与减弱动效 snap() 闭环）单测：
 * 1. 源码静态契约断言：确认 `MuseumExhibitDetailScreen.kt` 全文件彻底清零 `by animate(Float|Dp|Color|Int|Offset)AsState`（0 处），
 *    确认 `capsuleBgState` / `capsuleBorderState` 延迟至 `drawBehind` / `drawWithContent` 绘制阶段读值，
 *    确认正面留声微胶囊底色、描边与按压缩放均接入减弱动效 `snap()`，且严格守护工程红线；
 * 2. Robolectric + `createComposeRule()` 60fps 帧推进测试：切换 `isVoicePlaying = false -> true` 并在 180ms 过渡期内连续推进 12 帧（16ms/帧），
 *    验证正面明信片主容器零额外重组；
 * 3. 减弱动效回归测试：验证播/停无障碍语义（`播放明信片留声` / `暂停明信片留声`）与减弱动效 `snap()` 瞬时收敛行为 100% 正常。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round72DetailFrontVoiceCapsuleZeroRecompTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var appContext: Application
    private lateinit var tactile: TactileEngine
    private lateinit var samplePhotoFile: File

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
        samplePhotoFile = File(appContext.cacheDir, "r72_front_voice_capsule_sample.jpg")
        if (!samplePhotoFile.exists()) {
            val bmp = Bitmap.createBitmap(240, 348, Bitmap.Config.ARGB_8888)
            AndroidCanvas(bmp).drawColor(AndroidColor.rgb(176, 142, 112))
            FileOutputStream(samplePhotoFile).use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            bmp.recycle()
        }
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

    private fun buildSampleRecord(id: String = "r72_voice_card_1"): MemoryRecord = MemoryRecord(
        id = id,
        photoPath = samplePhotoFile.absolutePath,
        note = "海边落日留声",
        location = "镰仓",
        timestampMillis = 1_767_264_000_000L,
        voiceMemoPath = "/tmp/r72_voice_card_1.m4a",
    )

    private fun pumpDraw(view: View?) {
        val target = view ?: return
        composeRule.runOnIdle {
            val w = target.width.coerceAtLeast(1)
            val h = target.height.coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            try {
                target.draw(AndroidCanvas(bmp))
            } finally {
                bmp.recycle()
            }
        }
    }

    @Test
    fun sourceContractVerifiesZeroAnimateAsStateDelegatesDeferredDrawSnapAndRedlines() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")

        // 1. 全文件彻底清零组合期 by animate(Float|Dp|Color|Int|Offset)AsState 委托（严格 0 处）
        val delegateRegex = Regex("""by\s+animate(?:Float|Dp|Color|Int|Offset)AsState\s*\(""")
        val delegateMatches = delegateRegex.findAll(detailSrc).map { it.value }.toList()
        assertEquals(
            "MuseumExhibitDetailScreen.kt 全文件须彻底清零组合期 by animate*AsState 委托，当前残留：$delegateMatches",
            0,
            delegateMatches.size,
        )

        // 2. 正面留声微胶囊改为 State<Color> + drawBehind / drawWithContent 延迟绘制 + 减弱动效 snap()
        val frontCardStart = detailSrc.indexOf("private fun PostcardRackFrontCard(")
        val overlayStart = detailSrc.indexOf("private fun ShareCardPreviewOverlay(")
        assertTrue("应定位到 PostcardRackFrontCard 函数体", frontCardStart > 0 && overlayStart > frontCardStart)
        val frontCardSrc = detailSrc.substring(frontCardStart, overlayStart)

        assertTrue(
            "PostcardRackFrontCard 须声明 capsuleBgState / capsuleBorderState / voiceCapsulePressScaleState",
            frontCardSrc.contains("val capsuleBgState: State<Color> = animateColorAsState(") &&
                frontCardSrc.contains("val capsuleBorderState: State<Color> = animateColorAsState(") &&
                frontCardSrc.contains("val voiceCapsulePressScaleState = animateFloatAsState("),
        )
        assertFalse(
            "PostcardRackFrontCard 不得再残留组合期 .background(capsuleBg) 或 .border(..., color = capsuleBorder)",
            frontCardSrc.contains(".background(capsuleBg)") ||
                frontCardSrc.contains("color = capsuleBorder"),
        )
        assertTrue(
            "PostcardRackFrontCard 须在 .clip(capsuleShape) 后通过 drawBehind 延迟读取 capsuleBgState.value",
            frontCardSrc.contains(".clip(capsuleShape)") &&
                frontCardSrc.contains(".drawBehind {") &&
                frontCardSrc.contains("drawRect(color = capsuleBgState.value)"),
        )
        assertTrue(
            "PostcardRackFrontCard 须在 drawWithContent 末段延迟读取 capsuleBorderState.value 并通过半像素内缩 drawRoundRect 绘制 0.6.dp 描边",
            frontCardSrc.contains(".drawWithContent {") &&
                frontCardSrc.contains("capsuleBorderState.value") &&
                frontCardSrc.contains("drawRoundRect(") &&
                frontCardSrc.contains("CornerRadius(size.height * 0.5f)") &&
                frontCardSrc.contains("Stroke(width = strokeWidthPx)") &&
                frontCardSrc.contains("val strokeWidthPx = 0.6.dp.toPx()") &&
                frontCardSrc.contains("val halfStrokePx = strokeWidthPx * 0.5f"),
        )
        val snapCount = Regex("""\bsnap\s*\(\s*\)""").findAll(frontCardSrc).count()
        assertTrue(
            "正面留声微胶囊须为 voiceCapsulePressScaleState、capsuleBgState、capsuleBorderState 三处均接入 isReducedMotion -> snap()，当前仅 $snapCount 处",
            snapCount >= 3 && frontCardSrc.contains("if (isReducedMotion)"),
        )
        assertTrue(
            "MuseumExhibitDetailScreen 调用 PostcardRackFrontCard 时须透传 isReducedMotion = motionPolicy.isReducedMotion",
            detailSrc.contains("isReducedMotion = motionPolicy.isReducedMotion"),
        )

        // 3. 工程红线：零新增 Compose 绘制画布、零禁用转场、全仓 PBR 资产严格 < 1.5 MB
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        assertFalse("MuseumExhibitDetailScreen.kt 严禁新增 Compose 绘制画布", detailSrc.contains(forbiddenCanvas))
        assertFalse("MuseumExhibitDetailScreen.kt 严禁使用淡入转场", detailSrc.contains(forbiddenFadeIn))
        assertFalse("MuseumExhibitDetailScreen.kt 严禁使用淡出转场", detailSrc.contains(forbiddenFadeOut))
        assertFalse("MuseumExhibitDetailScreen.kt 严禁使用交叉淡入淡出", detailSrc.contains(forbiddenCrossfade))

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
    fun sixtyFpsVoiceToggleTransitionCausesZeroExtraRecompositionAcrossTwelveFrames() {
        val record = buildSampleRecord("r72_zero_recomp_card")
        var isVoicePlaying by mutableStateOf(false)
        var frontCardComposeCount = 0
        var latestBgColor: Color? = null
        var latestBorderColor: Color? = null
        var hostView: View? = null

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            hostView = LocalView.current
            LifeCameraTheme {
                PostcardRackFrontCardForTest(
                    record = record,
                    hasVoiceMemo = true,
                    isVoicePlaying = isVoicePlaying,
                    voiceDurationMs = 15_000L,
                    voiceElapsedMs = 0L,
                    isReducedMotion = false,
                    onCardComposed = { frontCardComposeCount += 1 },
                    onDrawCapsuleColors = { bg, border ->
                        latestBgColor = bg
                        latestBorderColor = border
                    },
                    tactile = tactile,
                    modifier = Modifier.size(width = 272.dp, height = 394.dp),
                )
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
        pumpDraw(hostView)

        val initialBg = Color(0xFF2B221B).copy(alpha = 0.56f)
        val targetBg = Color(0xFFC26442).copy(alpha = 0.82f)
        val targetBorder = Color(0xFFF5EDE0).copy(alpha = 0.36f)
        assertNotNull("首帧绘制应采样到静止态胶囊底色", latestBgColor)
        assertEquals("初始静止态应为暖炭黑底色", initialBg.red, latestBgColor!!.red, 0.01f)
        composeRule.onNodeWithContentDescription("播放明信片留声").assertExists()

        // 触发 isVoicePlaying = false -> true，先推进帧完成单次参数变更重组
        composeRule.runOnIdle {
            isVoicePlaying = true
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()

        val composeCountAfterToggle = frontCardComposeCount
        composeRule.onNodeWithContentDescription("暂停明信片留声").assertExists()

        // 在 180ms 颜色过渡期内以 60fps 连续推进 12 帧（16ms/帧 = 192ms），验证零额外重组
        repeat(12) {
            composeRule.mainClock.advanceTimeBy(16L)
            composeRule.waitForIdle()
            pumpDraw(hostView)
        }

        assertEquals(
            "180ms 播/停颜色过渡 12 帧（60fps）推进期间，正面明信片主容器须严格保持 0 次额外重组",
            composeCountAfterToggle,
            frontCardComposeCount,
        )
        assertNotNull("过渡结束后应采样到播放态胶囊底色", latestBgColor)
        assertNotNull("过渡结束后应采样到播放态胶囊描边色", latestBorderColor)
        assertEquals("12 帧后底色 R 通道须收敛至赤陶红", targetBg.red, latestBgColor!!.red, 0.01f)
        assertEquals("12 帧后底色 G 通道须收敛至赤陶红", targetBg.green, latestBgColor!!.green, 0.01f)
        assertEquals("12 帧后底色 B 通道须收敛至赤陶红", targetBg.blue, latestBgColor!!.blue, 0.01f)
        assertEquals("12 帧后底色 Alpha 须收敛至 0.82f", targetBg.alpha, latestBgColor!!.alpha, 0.01f)
        assertEquals("12 帧后描边 Alpha 须收敛至 0.36f", targetBorder.alpha, latestBorderColor!!.alpha, 0.01f)
    }

    @Test
    fun reducedMotionSnapsCapsuleColorsInstantlyAndPreservesToggleAccessibilitySemantics() {
        val record = buildSampleRecord("r72_reduced_motion_card")
        var isVoicePlaying by mutableStateOf(false)
        var frontCardComposeCount = 0
        var latestBgColor: Color? = null
        var latestBorderColor: Color? = null
        var hostView: View? = null

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            hostView = LocalView.current
            LifeCameraTheme {
                PostcardRackFrontCardForTest(
                    record = record,
                    hasVoiceMemo = true,
                    isVoicePlaying = isVoicePlaying,
                    voiceDurationMs = 15_000L,
                    voiceElapsedMs = 0L,
                    isReducedMotion = true,
                    onTapVoiceCapsule = { isVoicePlaying = !isVoicePlaying },
                    onCardComposed = { frontCardComposeCount += 1 },
                    onDrawCapsuleColors = { bg, border ->
                        latestBgColor = bg
                        latestBorderColor = border
                    },
                    tactile = tactile,
                    modifier = Modifier.size(width = 272.dp, height = 394.dp),
                )
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
        pumpDraw(hostView)

        val idleBg = Color(0xFF2B221B).copy(alpha = 0.56f)
        val idleBorder = Color(0xFFF5EDE0).copy(alpha = 0.28f)
        val playingBg = Color(0xFFC26442).copy(alpha = 0.82f)
        val playingBorder = Color(0xFFF5EDE0).copy(alpha = 0.36f)

        composeRule.onNodeWithContentDescription("播放明信片留声").assertExists().performClick()
        // 减弱动效下使用 snap()：1 帧完成参数重组 + 1 帧完成 0ms snap() 动画（累计 32ms << 180ms）即瞬时收敛至赤陶红播放态
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(16L)
        composeRule.waitForIdle()
        pumpDraw(hostView)

        composeRule.onNodeWithContentDescription("暂停明信片留声").assertExists()
        assertNotNull(latestBgColor)
        assertNotNull(latestBorderColor)
        assertEquals("减弱动效 snap() 须在 1 帧动画内瞬时收敛至播放态赤陶红 R", playingBg.red, latestBgColor!!.red, 0.005f)
        assertEquals("减弱动效 snap() 须在 1 帧动画内瞬时收敛至播放态赤陶红 G", playingBg.green, latestBgColor!!.green, 0.005f)
        assertEquals("减弱动效 snap() 须在 1 帧动画内瞬时收敛至播放态赤陶红 B", playingBg.blue, latestBgColor!!.blue, 0.005f)
        assertEquals("减弱动效 snap() 须在 1 帧动画内瞬时收敛至播放态底色 Alpha", playingBg.alpha, latestBgColor!!.alpha, 0.005f)
        assertEquals("减弱动效 snap() 须在 1 帧动画内瞬时收敛至播放态描边 Alpha", playingBorder.alpha, latestBorderColor!!.alpha, 0.005f)

        val composeCountAfterPlay = frontCardComposeCount
        repeat(6) {
            composeRule.mainClock.advanceTimeBy(16L)
            composeRule.waitForIdle()
            pumpDraw(hostView)
        }
        assertEquals("减弱动效播放态后续帧推进须保持 0 次额外重组", composeCountAfterPlay, frontCardComposeCount)

        // 再次点击暂停：同样经 snap() 瞬时收敛回暖炭黑静止态与「播放明信片留声」语义
        composeRule.onNodeWithContentDescription("暂停明信片留声").performClick()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(16L)
        composeRule.waitForIdle()
        pumpDraw(hostView)

        composeRule.onNodeWithContentDescription("播放明信片留声").assertExists()
        assertEquals("减弱动效 snap() 暂停须在 1 帧内瞬时恢复暖炭黑底色 R", idleBg.red, latestBgColor!!.red, 0.005f)
        assertEquals("减弱动效 snap() 暂停须在 1 帧内瞬时恢复暖炭黑底色 Alpha", idleBg.alpha, latestBgColor!!.alpha, 0.005f)
        assertEquals("减弱动效 snap() 暂停须在 1 帧内瞬时恢复静止态描边 Alpha", idleBorder.alpha, latestBorderColor!!.alpha, 0.005f)
    }
}
