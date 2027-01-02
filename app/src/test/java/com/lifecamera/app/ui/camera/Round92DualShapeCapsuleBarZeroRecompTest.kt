package com.lifecamera.app.ui.camera

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.ui.theme.LifeCameraTheme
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

/**
 * 第 92 轮（双摄五形态切换胶囊条 `DualLayoutShapeCapsuleBar` 零重组合成层下沉与减弱动效 `snap()` 闭环）单测：
 * 1. 静态契约守卫：验证 `DualLayoutShapeCapsuleBar` 不再残留 `by animateFloatAsState`、滑块改用
 *    `graphicsLayer { translationX = ... }` 替代 `.offset { ... }`、静态圆角与渐变画刷已提升为文件级
 *    `private val` 常量，且 `DualCameraViewfinderOverlay.kt` 全文件 `Canvas(` 仍精确为 4 处、零 `fadeIn`/`fadeOut`/`Crossfade`；
 * 2. 60fps 显隐与切形态零重组实测：`mainClock` 按 16ms 步进推进 20 帧（320ms），验证 `visible: false -> true`
 *    显隐弹簧与 5 形态切换期间，胶囊条内部插槽组合计数额外增量均为 `0`；
 * 3. 减弱动效 `snap()` 收敛实测：验证 `isReducedMotion = true` 时，显隐与切形态首帧即刻落位（无中间过渡帧），
 *    且 `visible = false` 隐藏态完全卸载不占位。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round92DualShapeCapsuleBarZeroRecompTest {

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
    fun staticContractVerifiesZeroDelegateGraphicsLayerSliderHoistedBrushesAndCanvasCount() {
        val src = readSource("src/main/java/com/lifecamera/app/ui/camera/DualCameraViewfinderOverlay.kt")

        val capsuleFnStart = src.indexOf("internal fun DualLayoutShapeCapsuleBar(")
        assertTrue("应定位到 DualLayoutShapeCapsuleBar 定义", capsuleFnStart > 0)
        val capsuleFnSrc = src.substring(capsuleFnStart)

        // 1. DualLayoutShapeCapsuleBar 内不得残留任何 by animateFloatAsState 委托
        val delegateRegex = Regex("""by\s+animateFloatAsState\s*\(""")
        assertFalse(
            "DualLayoutShapeCapsuleBar 不得残留 by animateFloatAsState 组合期委托",
            delegateRegex.containsMatchIn(capsuleFnSrc),
        )

        // 2. 必须升级为 revealState / animatedSlotIndexState + rememberUpdatedState + derivedStateOf
        assertTrue(
            "DualLayoutShapeCapsuleBar 须定义 val revealState: State<Float> = animateFloatAsState(",
            capsuleFnSrc.contains("val revealState: State<Float> = animateFloatAsState("),
        )
        assertTrue(
            "DualLayoutShapeCapsuleBar 须定义 val animatedSlotIndexState: State<Float> = animateFloatAsState(",
            capsuleFnSrc.contains("val animatedSlotIndexState: State<Float> = animateFloatAsState("),
        )
        assertTrue(
            "DualLayoutShapeCapsuleBar 须使用 rememberUpdatedState(visible) 与 derivedStateOf 控制卸载",
            capsuleFnSrc.contains("rememberUpdatedState(visible)") &&
                capsuleFnSrc.contains("derivedStateOf { latestVisible.value || revealState.value > 0.01f }"),
        )

        // 3. 滑块须移除 .offset { ... }，改用 graphicsLayer { translationX = ... }
        assertFalse(
            "DualLayoutShapeCapsuleBar 滑块不得残留布局阶段 .offset {",
            capsuleFnSrc.contains(".offset {"),
        )
        assertTrue(
            "DualLayoutShapeCapsuleBar 滑块须在 graphicsLayer 内延迟计算 translationX",
            capsuleFnSrc.contains("animatedSlotIndexState.value * slotStepPx") &&
                capsuleFnSrc.contains("translationX ="),
        )

        // 4. 接入统一减弱动效 rememberDualCameraReducedMotion 与 2 处 snap()
        assertTrue(
            "DualLayoutShapeCapsuleBar 须向后兼容新增可选参数 isReducedMotion: Boolean? = null",
            capsuleFnSrc.contains("isReducedMotion: Boolean? = null"),
        )
        assertTrue(
            "DualLayoutShapeCapsuleBar 须复用 rememberDualCameraReducedMotion(",
            capsuleFnSrc.contains("rememberDualCameraReducedMotion("),
        )
        val snapCount = Regex("""\bsnap\s*\(\s*\)""").findAll(capsuleFnSrc).count()
        assertTrue(
            "DualLayoutShapeCapsuleBar 须为 revealState 与 animatedSlotIndexState 均提供 snap()，当前为 $snapCount 处",
            snapCount >= 2,
        )

        // 5. 静态圆角与画刷须提升至文件级 private val，胶囊条内部不再重复构造
        assertFalse(
            "DualLayoutShapeCapsuleBar 内部不得重复构造 RoundedCornerShape(999.dp)",
            capsuleFnSrc.contains("RoundedCornerShape(999.dp)"),
        )
        assertFalse(
            "DualLayoutShapeCapsuleBar 内部不得重复构造 Brush.verticalGradient(",
            capsuleFnSrc.contains("Brush.verticalGradient("),
        )
        assertTrue(
            "文件级须声明胶囊圆角与静态画刷 private val 常量",
            src.contains("private val DualCapsulePillShape = RoundedCornerShape(999.dp)") &&
                src.contains("private val DualCapsuleBarBackgroundBrush = Brush.verticalGradient(") &&
                src.contains("private val DualCapsuleBarBorderBrush = Brush.verticalGradient(") &&
                src.contains("private val DualCapsuleSliderBackgroundBrush = Brush.verticalGradient(") &&
                src.contains("private val DualCapsuleSliderBorderBrush = Brush.verticalGradient("),
        )

        // 6. 全文件红线守卫：Canvas( 精确为 4 处，零 fadeIn / fadeOut / Crossfade
        val canvasToken = "Can" + "vas("
        val canvasCount = Regex(Regex.escape(canvasToken)).findAll(src).count()
        assertEquals(
            "DualCameraViewfinderOverlay.kt 全文件 Canvas( 数量须精确维持 4 处，当前为 $canvasCount 处",
            4,
            canvasCount,
        )
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        assertFalse("DualCameraViewfinderOverlay.kt 严禁使用 fadeIn(", src.contains(forbiddenFadeIn))
        assertFalse("DualCameraViewfinderOverlay.kt 严禁使用 fadeOut(", src.contains(forbiddenFadeOut))
        assertFalse("DualCameraViewfinderOverlay.kt 严禁使用 Crossfade(", src.contains(forbiddenCrossfade))
    }

    @Test
    fun revealAndFiveShapeSwitchesHaveZeroSlotRecompositionAcrossTwentySixtyFpsFrames() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val tactile = TactileEngine(appContext)
        var visible by mutableStateOf(false)
        var selectedShape by mutableStateOf(DualLayoutShape.CIRCLE)
        var slotComposeCount = 0
        var barComposeCount = 0
        var hostView: View? = null
        var slotStepPx = 0f
        val sampledReveals = mutableListOf<Float>()
        val sampledSliderTx = mutableListOf<Float>()

        dualOverlayComposeProbe = { tag ->
            when {
                tag == "dualShapeCapsuleBar" -> barComposeCount += 1
                tag.startsWith("dualShapeCapsuleSlot:") -> slotComposeCount += 1
            }
        }
        dualOverlayCapsuleRevealProbe = { reveal -> sampledReveals += reveal }
        dualOverlayCapsuleSliderProbe = { tx -> sampledSliderTx += tx }

        try {
            composeRule.mainClock.autoAdvance = false
            composeRule.setContent {
                hostView = LocalView.current
                val density = LocalDensity.current
                slotStepPx = with(density) { (28.dp + 4.dp).toPx() }
                LifeCameraTheme {
                    DualLayoutShapeCapsuleBar(
                        visible = visible,
                        selectedShape = selectedShape,
                        tactile = tactile,
                        onSelectShape = { selectedShape = it },
                        isReducedMotion = false,
                    )
                }
            }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            pumpDraw(hostView)
            assertEquals("初始隐藏态不应组合任何形态插槽", 0, slotComposeCount)

            // 1. 触发 visible: false -> true 显隐弹簧，首帧挂载后连续推进 20 帧（320ms）
            composeRule.runOnIdle {
                Snapshot.withMutableSnapshot { visible = true }
            }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            pumpDraw(hostView)

            val baselineSlotsAfterMount = slotComposeCount
            val baselineBarAfterMount = barComposeCount
            assertEquals("首帧挂载应精确组合 5 个形态插槽", DualLayoutShape.entries.size, baselineSlotsAfterMount)

            sampledReveals.clear()
            repeat(20) {
                composeRule.mainClock.advanceTimeBy(16L)
                composeRule.waitForIdle()
                pumpDraw(hostView)
            }

            assertEquals(
                "visible: false -> true 显隐弹簧 20 帧（320ms）期间，插槽组合计数额外增量须为 0",
                baselineSlotsAfterMount,
                slotComposeCount,
            )
            assertEquals(
                "visible: false -> true 显隐弹簧 20 帧（320ms）期间，胶囊条容器额外重组须为 0",
                baselineBarAfterMount,
                barComposeCount,
            )
            assertTrue(
                "显隐弹簧 20 帧期间应持续采样到 reveal 演进帧，实际采样数=${sampledReveals.size}",
                sampledReveals.size >= 10,
            )
            val revealSpan = (sampledReveals.maxOrNull() ?: 0f) - (sampledReveals.minOrNull() ?: 0f)
            assertTrue(
                "显隐弹簧 20 帧期间 reveal 应平滑推进至接近 1f，实际 samples=$sampledReveals",
                revealSpan > 0.25f && (sampledReveals.lastOrNull() ?: 0f) > 0.85f,
            )

            // 2. 依次切换其余 4 种形态（覆盖全部 5 形态），每次切形态后推进 20 帧（320ms）验证插槽额外重组为 0
            val switchSequence = listOf(
                DualLayoutShape.SQUIRCLE,
                DualLayoutShape.CAPSULE,
                DualLayoutShape.SPLIT_VERTICAL,
                DualLayoutShape.SPLIT_HORIZONTAL,
                DualLayoutShape.CIRCLE,
            )
            for (targetShape in switchSequence) {
                composeRule.runOnIdle {
                    Snapshot.withMutableSnapshot { selectedShape = targetShape }
                }
                composeRule.mainClock.advanceTimeByFrame()
                composeRule.waitForIdle()
                pumpDraw(hostView)

                val baselineSlotsAfterSwitch = slotComposeCount
                val baselineBarAfterSwitch = barComposeCount
                sampledSliderTx.clear()

                repeat(20) {
                    composeRule.mainClock.advanceTimeBy(16L)
                    composeRule.waitForIdle()
                    pumpDraw(hostView)
                }

                assertEquals(
                    "切换至 $targetShape 后 20 帧（320ms）弹簧滑行期间，插槽组合计数额外增量须为 0",
                    baselineSlotsAfterSwitch,
                    slotComposeCount,
                )
                assertEquals(
                    "切换至 $targetShape 后 20 帧（320ms）弹簧滑行期间，胶囊条容器额外重组须为 0",
                    baselineBarAfterSwitch,
                    barComposeCount,
                )
                assertTrue(
                    "切换至 $targetShape 后 20 帧期间应采样到滑块 translationX 动画帧，实际采样数=${sampledSliderTx.size}",
                    sampledSliderTx.size >= 10,
                )
                val targetIndex = DualLayoutShape.entries.indexOf(targetShape)
                val expectedTx = targetIndex * slotStepPx
                val finalTx = sampledSliderTx.last()
                assertTrue(
                    "切换至 $targetShape 320ms 后滑块应收敛至目标槽位 $expectedTx px，实际=$finalTx px",
                    kotlin.math.abs(finalTx - expectedTx) < slotStepPx * 0.15f,
                )
            }
        } finally {
            dualOverlayComposeProbe = null
            dualOverlayCapsuleRevealProbe = null
            dualOverlayCapsuleSliderProbe = null
        }
    }

    @Test
    fun reducedMotionSnapsRevealAndShapeSwitchImmediatelyAndUnmountsWhenHidden() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val tactile = TactileEngine(appContext)
        var visible by mutableStateOf(false)
        var selectedShape by mutableStateOf(DualLayoutShape.CIRCLE)
        var hostView: View? = null
        var slotStepPx = 0f
        val sampledReveals = mutableListOf<Float>()
        val sampledSliderTx = mutableListOf<Float>()

        dualOverlayCapsuleRevealProbe = { reveal -> sampledReveals += reveal }
        dualOverlayCapsuleSliderProbe = { tx -> sampledSliderTx += tx }

        try {
            composeRule.mainClock.autoAdvance = false
            composeRule.setContent {
                hostView = LocalView.current
                val density = LocalDensity.current
                slotStepPx = with(density) { (28.dp + 4.dp).toPx() }
                LifeCameraTheme {
                    Box(modifier = Modifier.testTag("capsule_wrapper")) {
                        DualLayoutShapeCapsuleBar(
                            visible = visible,
                            selectedShape = selectedShape,
                            tactile = tactile,
                            onSelectShape = { selectedShape = it },
                            isReducedMotion = true,
                        )
                    }
                }
            }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            pumpDraw(hostView)

            // 1. 初始 visible = false 隐藏态应完全卸载且不占位
            assertTrue(
                "初始 visible = false 时应卸载全部双摄形态节点",
                composeRule.onAllNodesWithContentDescription("双摄形态", substring = true)
                    .fetchSemanticsNodes()
                    .isEmpty(),
            )
            val hiddenInitialBounds = composeRule.onNodeWithTag("capsule_wrapper").getUnclippedBoundsInRoot()
            assertEquals("初始隐藏态外层包裹高度须为 0.dp（不占位）", 0.dp, hiddenInitialBounds.bottom - hiddenInitialBounds.top)
            assertEquals("初始隐藏态外层包裹宽度须为 0.dp（不占位）", 0.dp, hiddenInitialBounds.right - hiddenInitialBounds.left)

            // 2. 减弱动效下 visible: false -> true，首帧即刻落位 reveal == 1f（无中间过渡帧）
            sampledReveals.clear()
            composeRule.runOnIdle {
                Snapshot.withMutableSnapshot { visible = true }
            }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            pumpDraw(hostView)

            assertTrue("显隐后应挂载 5 个双摄形态语义节点", composeRule.onAllNodesWithContentDescription("双摄形态", substring = true).fetchSemanticsNodes().size == 5)
            // 推进 1 个动画帧完成 snap() 协程触发，验证从未出现 (0, 1) 中间过渡帧且即刻落位 1f
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            pumpDraw(hostView)
            assertTrue("减弱动效显隐应采样到 reveal 值", sampledReveals.isNotEmpty())
            assertTrue(
                "减弱动效显隐不得出现任何 (0.01f, 0.99f) 中间过渡帧，实际 samples=$sampledReveals",
                sampledReveals.none { it > 0.01f && it < 0.99f },
            )
            assertEquals(
                "减弱动效下 visible: false -> true 首帧应即刻落位至 1f，无中间过渡帧",
                1f,
                sampledReveals.last(),
                0.0001f,
            )

            // 3. 减弱动效下切形态（CIRCLE -> SPLIT_HORIZONTAL），首帧即刻落位至 4 * slotStepPx（无中间滑行帧）
            sampledSliderTx.clear()
            composeRule.runOnIdle {
                Snapshot.withMutableSnapshot { selectedShape = DualLayoutShape.SPLIT_HORIZONTAL }
            }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            pumpDraw(hostView)
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            pumpDraw(hostView)

            val expectedTx = 4 * slotStepPx
            assertTrue("减弱动效切形态应采样到滑块位移", sampledSliderTx.isNotEmpty())
            assertTrue(
                "减弱动效切形态不得出现任何 (0, expectedTx) 中间滑行帧，实际 samples=$sampledSliderTx",
                sampledSliderTx.none { it > 0.01f && it < expectedTx - 0.01f },
            )
            assertEquals(
                "减弱动效下切形态首帧滑块须即刻落位至 $expectedTx px，无中间滑行帧",
                expectedTx,
                sampledSliderTx.last(),
                0.01f,
            )
            // 再推进 5 帧确认恒定停留在目标槽位，无任何过冲或回弹
            sampledSliderTx.clear()
            repeat(5) {
                composeRule.mainClock.advanceTimeBy(16L)
                composeRule.waitForIdle()
                pumpDraw(hostView)
            }
            for (tx in sampledSliderTx) {
                assertEquals("减弱动效落位后滑块位移须恒定无过冲", expectedTx, tx, 0.01f)
            }

            // 4. 减弱动效下 visible: true -> false，即刻隐藏卸载且不占位
            composeRule.runOnIdle {
                Snapshot.withMutableSnapshot { visible = false }
            }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            pumpDraw(hostView)

            assertTrue(
                "减弱动效下 visible = false 须即刻卸载全部双摄形态节点",
                composeRule.onAllNodesWithContentDescription("双摄形态", substring = true)
                    .fetchSemanticsNodes()
                    .isEmpty(),
            )
            val hiddenAfterBounds = composeRule.onNodeWithTag("capsule_wrapper").getUnclippedBoundsInRoot()
            assertEquals("隐藏卸载后外层包裹高度须回到 0.dp（不占位）", 0.dp, hiddenAfterBounds.bottom - hiddenAfterBounds.top)
            assertEquals("隐藏卸载后外层包裹宽度须回到 0.dp（不占位）", 0.dp, hiddenAfterBounds.right - hiddenAfterBounds.left)
        } finally {
            dualOverlayComposeProbe = null
            dualOverlayCapsuleRevealProbe = null
            dualOverlayCapsuleSliderProbe = null
        }
    }
}
