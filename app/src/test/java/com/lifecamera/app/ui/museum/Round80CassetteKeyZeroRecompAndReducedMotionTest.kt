package com.lifecamera.app.ui.museum

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.view.View
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lifecamera.app.R
import com.lifecamera.app.ui.theme.LifeCameraTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * 第 80 轮（`PostcardBackAndCassetteDeck.kt` 全文件清零组合期 `by .*animate` 委托、`Tp7PbrHardwareKey` 锁存态
 * 60fps 零重组呼吸边框与减弱动效 `snap()` + 停用无限帧唤醒闭环）单测：
 * 1. 源码静态契约断言：验证 `PostcardBackAndCassetteDeck.kt` 全文件严格 0 处组合期
 *    `by animate(Float|Dp|Color|Int|Offset)AsState` 与 `by .*animateFloat`，验证 `scaleState` /
 *    `latchDepressDpState` / `pulseAlphaState` 延迟读值、`snap()` 接入、文件级 `RoundedCornerShape` 常量、
 *    零新增 Compose `Canvas(` 与零 `fadeIn`/`fadeOut`/`Crossfade`；
 * 2. 60fps 锁存呼吸零重组实测：使用 Robolectric + `createComposeRule()` 渲染锁存态
 *    `Tp7PbrHardwareKey(isLatched = true, isReducedMotion = false)`，推进 30 帧（每帧 16ms），
 *    实测宿主与按键容器均为 0 次额外重组，且呼吸描边透明度持续平滑变化；
 * 3. 减弱动效回归实测：验证 `isReducedMotion = true` 下 `isLatched = false -> true -> false` 时
 *    `snap()` 瞬时收敛、静态柔和光晕（`0.52f * 0.68f`）无无限帧调度，且无障碍 `Role.Button` / `selected` 语义完整。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round80CassetteKeyZeroRecompAndReducedMotionTest {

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
    fun sourceContractVerifiesZeroAnimateDelegatesDeferredReadsSnapAndRedlines() {
        val deckSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt")

        // 1. 全文件严格 0 处组合期 by animate(Float|Dp|Color|Int|Offset)AsState 与 by .*animateFloat
        val animateAsStateDelegateRegex = Regex("""by\s+animate(?:Float|Dp|Color|Int|Offset)AsState\s*\(""")
        val animateFloatDelegateRegex = Regex("""by\s+[^\n]*animateFloat\s*\(""")
        val asStateMatches = animateAsStateDelegateRegex.findAll(deckSrc).map { it.value }.toList()
        val floatMatches = animateFloatDelegateRegex.findAll(deckSrc).map { it.value }.toList()
        assertEquals(
            "PostcardBackAndCassetteDeck.kt 全文件须彻底清零 by animate*AsState 组合期委托，当前残留：$asStateMatches",
            0,
            asStateMatches.size,
        )
        assertEquals(
            "PostcardBackAndCassetteDeck.kt 全文件须彻底清零 by .*animateFloat 组合期委托，当前残留：$floatMatches",
            0,
            floatMatches.size,
        )

        // 2. 定位 Tp7PbrHardwareKey 函数体，验证 State 延迟读值、drawWithCache + drawRoundRect、snap() 与减弱动效静态光晕
        val keyStart = deckSrc.indexOf("internal fun Tp7PbrHardwareKey(")
        val formatStart = deckSrc.indexOf("private fun formatTp7Time(")
        assertTrue("应定位到 Tp7PbrHardwareKey 与 formatTp7Time 函数边界", keyStart > 0 && formatStart > keyStart)
        val keySrc = deckSrc.substring(keyStart, formatStart)

        assertTrue(
            "Tp7PbrHardwareKey 须声明 scaleState: State<Float>、latchDepressDpState: State<Dp> 与 pulseAlphaState: State<Float>?",
            keySrc.contains("val scaleState: State<Float> = animateFloatAsState(") &&
                keySrc.contains("val latchDepressDpState: State<Dp> = animateDpAsState(") &&
                keySrc.contains("val pulseAlphaState: State<Float>? = if (hasLatchGlow && !isReducedMotion)"),
        )
        assertTrue(
            "Tp7PbrHardwareKey 须在 graphicsLayer 内延迟读取 scaleState.value 与 latchDepressDpState.value",
            keySrc.contains(".graphicsLayer {") &&
                keySrc.contains("scaleState.value") &&
                keySrc.contains("latchDepressDpState.value"),
        )
        assertTrue(
            "Tp7PbrHardwareKey 须使用 drawWithCache / onDrawWithContent 末段延迟读取 pulseAlphaState?.value 并以 drawRoundRect 绘制光晕描边",
            keySrc.contains(".drawWithCache {") &&
                keySrc.contains("onDrawWithContent {") &&
                keySrc.contains("pulseAlphaState?.value") &&
                keySrc.contains("drawRoundRect("),
        )
        assertFalse(
            "Tp7PbrHardwareKey 不得再残留组合期 .border(...) 或内层 RoundedCornerShape(6.dp) 分配",
            keySrc.contains(".border(") || keySrc.contains("RoundedCornerShape("),
        )
        assertTrue(
            "PostcardBackAndCassetteDeck.kt 须提取文件级圆角常量 Tp7HardwareKeyShape",
            deckSrc.contains("internal val Tp7HardwareKeyShape: RoundedCornerShape = RoundedCornerShape("),
        )

        val snapCount = Regex("""\bsnap\s*\(\s*\)""").findAll(keySrc).count()
        assertTrue(
            "Tp7PbrHardwareKey 须为 scaleState 与 latchDepressDpState 两处均接入 isReducedMotion -> snap()，当前仅 $snapCount 处",
            snapCount >= 2 && keySrc.contains("isReducedMotion: Boolean = false"),
        )
        assertTrue(
            "PostcardBackAndCassetteDeck.kt 须在 Tp7EmbeddedVoiceRecorder 调用 Tp7PbrHardwareKey 时透传 isReducedMotion",
            deckSrc.contains("isReducedMotion = resolvedReducedMotion"),
        )
        assertTrue(
            "减弱动效静态光晕须配置为 0.52f * 0.68f",
            deckSrc.contains("0.52f * 0.68f"),
        )

        // 3. 工程红线：零新增 Compose 绘制画布、零禁用淡入淡出转场
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        assertFalse("PostcardBackAndCassetteDeck.kt 严禁新增 Compose 绘制画布", deckSrc.contains(forbiddenCanvas))
        assertFalse("PostcardBackAndCassetteDeck.kt 严禁使用淡入转场", deckSrc.contains(forbiddenFadeIn))
        assertFalse("PostcardBackAndCassetteDeck.kt 严禁使用淡出转场", deckSrc.contains(forbiddenFadeOut))
        assertFalse("PostcardBackAndCassetteDeck.kt 严禁使用交叉淡入淡出", deckSrc.contains(forbiddenCrossfade))
    }

    @Test
    fun latchedBreathingKeyHasZeroRecompositionAcrossThirtySixtyFpsFrames() {
        var hostComposeCount = 0
        var keyComposeCount = 0
        var hostView: View? = null
        val sampledGlowAlphas = mutableListOf<Float>()

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            hostComposeCount += 1
            hostView = LocalView.current
            LifeCameraTheme {
                Tp7PbrHardwareKey(
                    upDrawableRes = R.drawable.pbr_tp7_key_rec_up,
                    downDrawableRes = R.drawable.pbr_tp7_key_rec_down,
                    isLatched = true,
                    latchGlowColor = Color(0xFFDF442E),
                    contentDescription = "停止录音",
                    onClick = {},
                    modifier = Modifier.size(width = 56.dp, height = 34.dp),
                    isReducedMotion = false,
                    onKeyComposed = { keyComposeCount += 1 },
                    onGlowDrawn = { alpha -> sampledGlowAlphas += alpha },
                )
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
        pumpDraw(hostView)

        val baselineHostComposeCount = hostComposeCount
        val baselineKeyComposeCount = keyComposeCount
        assertTrue("首帧应至少完成一次宿主与按键组合", baselineHostComposeCount >= 1 && baselineKeyComposeCount >= 1)

        // 连续推进 30 帧（每帧 16ms，共 480ms），验证呼吸光晕在绘制层平滑演进而组合层严格 0 次额外重组
        sampledGlowAlphas.clear()
        repeat(30) {
            composeRule.mainClock.advanceTimeBy(16L)
            composeRule.waitForIdle()
            pumpDraw(hostView)
        }

        assertEquals(
            "锁存态 30 帧（60fps）呼吸期间，宿主容器须严格保持 0 次额外重组",
            baselineHostComposeCount,
            hostComposeCount,
        )
        assertEquals(
            "锁存态 30 帧（60fps）呼吸期间，Tp7PbrHardwareKey 须严格保持 0 次额外重组",
            baselineKeyComposeCount,
            keyComposeCount,
        )
        assertTrue("30 帧绘制期间应采样到光晕透明度", sampledGlowAlphas.size >= 30)
        val minAlpha = sampledGlowAlphas.min()
        val maxAlpha = sampledGlowAlphas.max()
        assertTrue(
            "呼吸光晕透明度应在 [0.28*0.68, 0.78*0.68] 范围内持续变化，实际 min=$minAlpha max=$maxAlpha",
            minAlpha >= 0.28f * 0.68f - 0.01f &&
                maxAlpha <= 0.78f * 0.68f + 0.01f &&
                (maxAlpha - minAlpha) > 0.05f,
        )
    }

    @Test
    fun reducedMotionSnapsInstantlyDisablesInfinitePulseAndPreservesAccessibilitySemantics() {
        var isLatched by mutableStateOf(false)
        var hostComposeCount = 0
        var keyComposeCount = 0
        var hostView: View? = null
        var latestScale: Float? = null
        var latestDepressDp: Dp? = null
        val sampledGlowAlphas = mutableListOf<Float>()

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            hostComposeCount += 1
            hostView = LocalView.current
            LifeCameraTheme {
                Tp7PbrHardwareKey(
                    upDrawableRes = R.drawable.pbr_tp7_key_rec_up,
                    downDrawableRes = R.drawable.pbr_tp7_key_rec_down,
                    isLatched = isLatched,
                    latchGlowColor = Color(0xFFDF442E),
                    contentDescription = if (isLatched) "停止录音" else "开始录音",
                    onClick = { isLatched = !isLatched },
                    modifier = Modifier.size(width = 56.dp, height = 34.dp),
                    isReducedMotion = true,
                    onKeyComposed = { keyComposeCount += 1 },
                    onGraphicsLayerEvaluated = { scale, depressDp ->
                        latestScale = scale
                        latestDepressDp = depressDp
                    },
                    onGlowDrawn = { alpha -> sampledGlowAlphas += alpha },
                )
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
        pumpDraw(hostView)

        // 1. 初始未锁存态：Role.Button + selected = false，scale = 1f，depress = 0.dp，光晕 = 0f
        composeRule.onNodeWithContentDescription("开始录音")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assertIsNotSelected()
        assertNotNull(latestScale)
        assertNotNull(latestDepressDp)
        assertEquals("未锁存态缩放应为 1.0f", 1f, latestScale!!, 0.001f)
        assertEquals("未锁存态下陷位移应为 0.dp", 0f, latestDepressDp!!.value, 0.001f)
        assertEquals("未锁存态光晕透明度应为 0f", 0f, sampledGlowAlphas.last(), 0.001f)

        // 2. 切换 isLatched = false -> true：1 帧完成参数重组 + 1 帧完成 0ms snap() 动画瞬时收敛，静态光晕 = 0.52f * 0.68f，无无限帧呼吸波动
        composeRule.runOnIdle {
            isLatched = true
            Snapshot.sendApplyNotifications()
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(16L)
        composeRule.waitForIdle()
        pumpDraw(hostView)

        composeRule.onNodeWithContentDescription("停止录音")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assertIsSelected()
        assertEquals("减弱动效锁存后单帧内 scale 须瞬时收敛至 0.985f", 0.985f, latestScale!!, 0.001f)
        assertEquals("减弱动效锁存后单帧内下陷位移须瞬时收敛至 2.dp", 2f, latestDepressDp!!.value, 0.001f)

        val expectedStaticGlowAlpha = 0.52f * 0.68f
        assertEquals(
            "减弱动效锁存态须静态绘制 0.52f * 0.68f 光晕",
            expectedStaticGlowAlpha,
            sampledGlowAlphas.last(),
            0.001f,
        )

        val latchedHostComposeCount = hostComposeCount
        val latchedKeyComposeCount = keyComposeCount
        sampledGlowAlphas.clear()
        repeat(15) {
            composeRule.mainClock.advanceTimeBy(16L)
            composeRule.waitForIdle()
            pumpDraw(hostView)
        }
        assertEquals("减弱动效锁存态推进 15 帧后宿主须 0 次额外重组", latchedHostComposeCount, hostComposeCount)
        assertEquals("减弱动效锁存态推进 15 帧后按键须 0 次额外重组", latchedKeyComposeCount, keyComposeCount)
        assertTrue(
            "减弱动效锁存态不应启动无限帧呼吸动画，所有帧光晕须恒定为 0.52f * 0.68f",
            sampledGlowAlphas.isNotEmpty() &&
                sampledGlowAlphas.all { kotlin.math.abs(it - expectedStaticGlowAlpha) < 0.001f },
        )

        // 3. 切换 isLatched = true -> false：1 帧完成参数重组 + 1 帧完成 0ms snap() 动画瞬时复位，selected = false，光晕归零
        composeRule.runOnIdle {
            isLatched = false
            Snapshot.sendApplyNotifications()
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(16L)
        composeRule.waitForIdle()
        pumpDraw(hostView)

        composeRule.onNodeWithContentDescription("开始录音")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assertIsNotSelected()
        assertEquals("减弱动效解锁后单帧内 scale 须瞬时复位至 1.0f", 1f, latestScale!!, 0.001f)
        assertEquals("减弱动效解锁后单帧内下陷位移须瞬时复位至 0.dp", 0f, latestDepressDp!!.value, 0.001f)
        assertEquals("减弱动效解锁后光晕须归零", 0f, sampledGlowAlphas.last(), 0.001f)
    }
}
