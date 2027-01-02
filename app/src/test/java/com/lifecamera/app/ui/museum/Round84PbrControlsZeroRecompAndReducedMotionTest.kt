package com.lifecamera.app.ui.museum

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.view.View
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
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
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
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
 * 第 84 轮（`PbrAssetControls.kt` 清零组合期 `by animate*AsState` 委托 + 6 类硬件按键及背景色罩统一补齐
 * 减弱动效 `snap()` 全局闭环）单测：
 * 1. 源码静态契约断言：验证 `PbrAssetControls.kt` 全文件严格 0 处组合期
 *    `by animate(Float|Dp|Color|Int|Offset)AsState`；验证 7 处组件均接入 `snap()` 与
 *    `ReducedMotionAdaptationSpec`；验证零新增 Compose 绘制画布与零禁用淡入淡出转场；
 * 2. 60fps 背景色罩零重组实测：使用 Robolectric + `createComposeRule()` 切换
 *    `PbrPopsaGalleryBackground` 的 `tintOverlay` 并在 `320ms` 过渡期内连续推进 20 帧（`16ms/帧`），
 *    实测背景宿主与组件自身严格 0 次额外重组且色罩最终平滑收敛；
 * 3. 减弱动效全局 `snap()` 实测：验证 `isReducedMotion = true` 下 `PbrHardwarePillButton`、
 *    `PbrHardwareRoundButton`、`PbrMaterialSwatchButton` 与 `PbrPopsaGalleryBackground` 单帧瞬时收敛，
 *    且无障碍 `Role.Button` / `Role.RadioButton` 语义完整。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round84PbrControlsZeroRecompAndReducedMotionTest {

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
    fun sourceContractVerifiesZeroAnimateDelegatesSevenSnapControlsAndRedlines() {
        val controlsSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PbrAssetControls.kt")

        // 1. 全文件严格 0 处组合期 by animate(Float|Dp|Color|Int|Offset)AsState 委托
        val animateAsStateDelegateRegex = Regex("""by\s+animate(?:Float|Dp|Color|Int|Offset)AsState\s*\(""")
        val delegateMatches = animateAsStateDelegateRegex.findAll(controlsSrc).map { it.value }.toList()
        assertEquals(
            "PbrAssetControls.kt 全文件须严格 0 处组合期 by animate*AsState 委托，当前残留：$delegateMatches",
            0,
            delegateMatches.size,
        )

        // 2. 验证 PbrPopsaGalleryBackground 改造为 State<Color> + drawWithContent 延迟绘制
        assertTrue(
            "PbrPopsaGalleryBackground 须使用 val animatedTintState: State<Color> = animateColorAsState(",
            controlsSrc.contains("val animatedTintState: State<Color> = animateColorAsState("),
        )
        assertTrue(
            "PbrPopsaGalleryBackground 须使用 Modifier.drawWithContent 延迟读取 animatedTintState.value 并 drawRect",
            controlsSrc.contains(".drawWithContent {") &&
                controlsSrc.contains("drawContent()") &&
                controlsSrc.contains("val tint = animatedTintState.value") &&
                controlsSrc.contains("if (tint.alpha > 0.001f)") &&
                controlsSrc.contains("drawRect(color = tint)"),
        )
        assertFalse(
            "PbrPopsaGalleryBackground 不得残留条件渲染的内层 .background(animatedTint)",
            controlsSrc.contains(".background(animatedTint)"),
        )

        // 3. 验证 rememberPbrControlsReducedMotion 辅助函数接入 ReducedMotionAdaptationSpec 与安全回退
        assertTrue(
            "PbrAssetControls.kt 须定义 rememberPbrControlsReducedMotion 并接入 ReducedMotionAdaptationSpec",
            controlsSrc.contains("fun rememberPbrControlsReducedMotion(") &&
                controlsSrc.contains("tactile: TactileEngine? = null") &&
                controlsSrc.contains("isReducedMotionOverride: Boolean? = null") &&
                controlsSrc.contains("tactile?.reducedMotionEnabled == true") &&
                controlsSrc.contains("Settings.Global.ANIMATOR_DURATION_SCALE") &&
                controlsSrc.contains("ReducedMotionAdaptationSpec.resolveMotionPolicy(") &&
                controlsSrc.contains("ReducedMotionAdaptationSpec.DEFAULT_DURATION_SCALE"),
        )

        // 4. 验证全部 7 处组件均向后兼容新增 isReducedMotion: Boolean? = null 并接入 snap()
        val expectedControls = listOf(
            "fun PbrPopsaGalleryBackground(",
            "fun PopsaFloatingCircleButton(",
            "fun PbrCircleActionButton(",
            "fun PbrPillActionButton(",
            "fun PbrMaterialSwatchButton(",
            "fun PbrHardwarePillButton(",
            "fun PbrHardwareRoundButton(",
        )
        expectedControls.forEachIndexed { idx, signature ->
            val start = controlsSrc.indexOf(signature)
            assertTrue("应定位到组件定义：$signature", start > 0)
            val nextStart = if (idx + 1 < expectedControls.size) {
                controlsSrc.indexOf(expectedControls[idx + 1], startIndex = start + signature.length)
            } else {
                controlsSrc.length
            }
            assertTrue("应定位到组件边界：$signature", nextStart > start)
            val fnSrc = controlsSrc.substring(start, nextStart)
            assertTrue(
                "$signature 须提供向后兼容可选参数 isReducedMotion: Boolean? = null",
                fnSrc.contains("isReducedMotion: Boolean? = null"),
            )
            assertTrue(
                "$signature 须接入 rememberPbrControlsReducedMotion 与 snap()",
                fnSrc.contains("rememberPbrControlsReducedMotion(") &&
                    Regex("""\bsnap\s*\(\s*\)""").containsMatchIn(fnSrc),
            )
        }

        val totalSnapCalls = Regex("""\bsnap\s*\(\s*\)""").findAll(controlsSrc).count()
        assertTrue(
            "PbrAssetControls.kt 至少须有 7 处 snap() 减弱动效切换，当前为 $totalSnapCalls 处",
            totalSnapCalls >= 7,
        )

        // 5. 保留触觉反馈与无障碍语义
        assertTrue(
            "PbrHardwarePillButton / PbrHardwareRoundButton 须保留 HapticCue.TICK 上升沿触觉与 Role.Button/Role.RadioButton 语义",
            controlsSrc.contains("tactile?.haptic(HapticCue.TICK)") &&
                controlsSrc.contains("role = Role.Button") &&
                controlsSrc.contains("role = Role.RadioButton"),
        )

        // 6. 工程红线：零新增 Compose 绘制画布、零禁用淡入淡出转场
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        assertFalse("PbrAssetControls.kt 严禁新增 Compose 绘制画布", controlsSrc.contains(forbiddenCanvas))
        assertFalse("PbrAssetControls.kt 严禁使用淡入转场", controlsSrc.contains(forbiddenFadeIn))
        assertFalse("PbrAssetControls.kt 严禁使用淡出转场", controlsSrc.contains(forbiddenFadeOut))
        assertFalse("PbrAssetControls.kt 严禁使用交叉淡入淡出", controlsSrc.contains(forbiddenCrossfade))
    }

    @Test
    fun popsaGalleryBackgroundTintTransitionHasZeroRecompositionAcrossTwentySixtyFpsFrames() {
        var hostComposeCount = 0
        var bgComposeCount = 0
        var hostView: View? = null
        var tintOverlay by mutableStateOf(Color.Transparent)
        val sampledTints = mutableListOf<Color>()
        val targetTint = Color(0x66D6C7B2)

        pbrControlsComposeProbe = { tag ->
            if (tag == "popsaGalleryBg") bgComposeCount += 1
        }
        pbrControlsTintColorProbe = { color ->
            sampledTints += color
        }

        try {
            composeRule.mainClock.autoAdvance = false
            composeRule.setContent {
                hostComposeCount += 1
                hostView = LocalView.current
                LifeCameraTheme {
                    PbrPopsaGalleryBackground(
                        modifier = Modifier.size(width = 240.dp, height = 320.dp),
                        tintOverlay = tintOverlay,
                        isReducedMotion = false,
                    )
                }
            }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            pumpDraw(hostView)

            // 触发色罩切换并完成目标参数同步首帧
            composeRule.runOnIdle {
                tintOverlay = targetTint
                Snapshot.sendApplyNotifications()
            }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            pumpDraw(hostView)

            val baselineHostComposeCount = hostComposeCount
            val baselineBgComposeCount = bgComposeCount
            assertTrue(
                "切换目标色罩后应至少完成 1 次宿主与背景组件组合",
                baselineHostComposeCount >= 1 && baselineBgComposeCount >= 1,
            )

            // 在 320ms 过渡期内连续推进 20 帧（16ms/帧），验证宿主与背景组件均为严格 0 次额外重组
            sampledTints.clear()
            repeat(20) {
                composeRule.mainClock.advanceTimeBy(16L)
                composeRule.waitForIdle()
                pumpDraw(hostView)
            }

            assertEquals(
                "320ms 色罩过渡（20 帧 60fps）期间，背景宿主须严格保持 0 次额外重组",
                baselineHostComposeCount,
                hostComposeCount,
            )
            assertEquals(
                "320ms 色罩过渡（20 帧 60fps）期间，PbrPopsaGalleryBackground 自身须严格保持 0 次额外重组",
                baselineBgComposeCount,
                bgComposeCount,
            )
            assertTrue("20 帧绘制期间应采样到色罩帧数据", sampledTints.size >= 20)
            val hasIntermediateAlpha = sampledTints.any { it.alpha > 0.02f && it.alpha < targetTint.alpha - 0.02f }
            assertTrue(
                "320ms 过渡期间色罩应平滑插值演进，实际采样 alpha=${sampledTints.map { it.alpha }}",
                hasIntermediateAlpha,
            )
            val finalTint = sampledTints.last()
            assertEquals("320ms 过渡结束后色罩 alpha 须收敛至目标值", targetTint.alpha, finalTint.alpha, 0.02f)
            assertEquals("320ms 过渡结束后色罩 red 须收敛至目标值", targetTint.red, finalTint.red, 0.02f)
            assertEquals("320ms 过渡结束后色罩 green 须收敛至目标值", targetTint.green, finalTint.green, 0.02f)
            assertEquals("320ms 过渡结束后色罩 blue 须收敛至目标值", targetTint.blue, finalTint.blue, 0.02f)
        } finally {
            pbrControlsComposeProbe = null
            pbrControlsTintColorProbe = null
        }
    }

    @Test
    fun reducedMotionSnapsInstantlyAcrossHardwareButtonsSwatchAndBackgroundWhilePreservingSemantics() {
        var hostView: View? = null
        var bgTint by mutableStateOf(Color.Transparent)
        var swatchSelected by mutableStateOf(false)
        var latestBgTint: Color? = null
        val latestTransforms = mutableMapOf<String, Float>()
        val targetBgTint = Color(0x55C8B9A6)

        pbrControlsTintColorProbe = { color ->
            latestBgTint = color
        }
        pbrControlsTransformProbe = { label, value ->
            latestTransforms[label] = value
        }

        try {
            composeRule.mainClock.autoAdvance = false
            composeRule.setContent {
                hostView = LocalView.current
                LifeCameraTheme {
                    Column {
                        PbrPopsaGalleryBackground(
                            modifier = Modifier.size(width = 120.dp, height = 80.dp),
                            tintOverlay = bgTint,
                            isReducedMotion = true,
                        )
                        PbrHardwarePillButton(
                            onClick = {},
                            contentDescription = "分享明信片",
                            style = PbrHardwarePillStyle.OBSIDIAN,
                            pressLabel = "r84PillPress",
                            isReducedMotion = true,
                        ) {
                            Text("分享")
                        }
                        PbrHardwareRoundButton(
                            onClick = {},
                            contentDescription = "更多操作",
                            pressLabel = "r84RoundPress",
                            isReducedMotion = true,
                        ) {
                            Text("•")
                        }
                        PbrMaterialSwatchButton(
                            theme = ExhibitMatTheme.CREAM_OAK,
                            selected = swatchSelected,
                            onClick = { swatchSelected = !swatchSelected },
                            isReducedMotion = true,
                        )
                    }
                }
            }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            pumpDraw(hostView)

            // 1. 验证初始无障碍语义完整（Role.Button / Role.RadioButton + selected）
            composeRule.onNodeWithContentDescription("分享明信片")
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            composeRule.onNodeWithContentDescription("更多操作")
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            composeRule.onNodeWithContentDescription(ExhibitMatTheme.CREAM_OAK.materialLabel)
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
                .assertIsNotSelected()

            assertNotNull(latestBgTint)
            assertEquals("初始背景色罩应为透明", 0f, latestBgTint!!.alpha, 0.001f)
            assertEquals("初始材质圆粒缩放应为 0.95f", 0.95f, latestTransforms["swatch_${ExhibitMatTheme.CREAM_OAK.name}"]!!, 0.001f)
            assertEquals("初始长键按压进度应为 0f", 0f, latestTransforms["r84PillPress"]!!, 0.001f)
            assertEquals("初始圆键按压进度应为 0f", 0f, latestTransforms["r84RoundPress"]!!, 0.001f)

            // 2. 背景色罩与材质圆粒状态切换：1 帧参数同步 + 1 帧 0ms snap() 瞬时收敛
            composeRule.runOnIdle {
                bgTint = targetBgTint
                swatchSelected = true
                Snapshot.sendApplyNotifications()
            }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.mainClock.advanceTimeBy(16L)
            composeRule.waitForIdle()
            pumpDraw(hostView)

            assertEquals("减弱动效下背景色罩须单帧瞬时收敛至目标 alpha", targetBgTint.alpha, latestBgTint!!.alpha, 0.001f)
            assertEquals(
                "减弱动效下材质圆粒选中态须单帧瞬时收敛至 1.07f",
                1.07f,
                latestTransforms["swatch_${ExhibitMatTheme.CREAM_OAK.name}"]!!,
                0.001f,
            )
            composeRule.onNodeWithContentDescription(ExhibitMatTheme.CREAM_OAK.materialLabel)
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
                .assertIsSelected()

            // 3. PbrHardwarePillButton 按下与抬起：减弱动效下 snap() 单帧瞬时到达 1f 与复位 0f
            composeRule.onNodeWithContentDescription("分享明信片")
                .performTouchInput { down(center) }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.mainClock.advanceTimeBy(16L)
            composeRule.waitForIdle()
            pumpDraw(hostView)
            assertEquals("减弱动效下 PbrHardwarePillButton 按下须单帧瞬时收敛至 1f", 1f, latestTransforms["r84PillPress"]!!, 0.001f)

            composeRule.onNodeWithContentDescription("分享明信片")
                .performTouchInput { up() }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.mainClock.advanceTimeBy(16L)
            composeRule.waitForIdle()
            pumpDraw(hostView)
            assertEquals("减弱动效下 PbrHardwarePillButton 抬起须单帧瞬时复位至 0f", 0f, latestTransforms["r84PillPress"]!!, 0.001f)

            // 4. PbrHardwareRoundButton 按下与抬起：减弱动效下 snap() 单帧瞬时到达 1f 与复位 0f
            composeRule.onNodeWithContentDescription("更多操作")
                .performTouchInput { down(center) }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.mainClock.advanceTimeBy(16L)
            composeRule.waitForIdle()
            pumpDraw(hostView)
            assertEquals("减弱动效下 PbrHardwareRoundButton 按下须单帧瞬时收敛至 1f", 1f, latestTransforms["r84RoundPress"]!!, 0.001f)

            composeRule.onNodeWithContentDescription("更多操作")
                .performTouchInput { up() }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.mainClock.advanceTimeBy(16L)
            composeRule.waitForIdle()
            pumpDraw(hostView)
            assertEquals("减弱动效下 PbrHardwareRoundButton 抬起须单帧瞬时复位至 0f", 0f, latestTransforms["r84RoundPress"]!!, 0.001f)
        } finally {
            pbrControlsTintColorProbe = null
            pbrControlsTransformProbe = null
        }
    }
}
