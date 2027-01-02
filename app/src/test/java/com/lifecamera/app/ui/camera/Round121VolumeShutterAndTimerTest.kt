package com.lifecamera.app.ui.camera

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.os.Build
import android.view.KeyEvent
import android.view.View
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.lifecamera.app.VolumeKeyDispatchOutcome
import com.lifecamera.app.VolumeShutterDispatcher
import com.lifecamera.app.VolumeShutterGateState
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
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.io.FileOutputStream

/**
 * R121（实体音量键快门 + `(Not Boring) Camera` 前后镜头切换与 3s/10s 自拍倒计时）专属单测：
 * 1. 纯 Kotlin 实体音量键分发器门控矩阵：相机活跃前台拦截、长按重复去重、后台/编辑/留声播放/详情/抽屉透传系统音量、优先级单次消费；
 * 2. 纯 Kotlin 自拍倒计时状态机与镜头切换契约：`OFF → 3s → 10s → OFF`、倒计时序列、单次防连震门控、中途再按快门立即取消；
 * 3. 静态红线守卫：`NotBoringCameraScreen.kt` 零新增 `Canvas(`（恒定 17 处）、零 `fadeIn`/`fadeOut`/`Crossfade`、`TechMono` + `tnum` + `includeFontPadding = false`；
 * 4. Robolectric Compose 交互与实渲：验证镜头切换微钮、倒计时档位循环、音量键触发 3s 倒计时归零拍照、中途再按快门取消，以及 `-DcaptureR121ScreenshotsDir` 实渲截图导出。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round121VolumeShutterAndTimerTest {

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

    @Test
    fun volumeShutterDispatcher_interceptsActiveForegroundCameraAndIgnoresLongPressRepeats() {
        val dispatcher = VolumeShutterDispatcher()
        dispatcher.updateGateState(isCameraActiveForeground = true)

        var triggerCount = 0
        val unregister = dispatcher.registerListener(priority = 10) {
            triggerCount += 1
            true
        }

        try {
            // 音量+ 首次按下 -> 拦截并派发 1 次快门
            assertTrue(
                dispatcher.handleKeyEvent(
                    keyCode = VolumeShutterDispatcher.KEYCODE_VOLUME_UP,
                    action = VolumeShutterDispatcher.ACTION_DOWN,
                    repeatCount = 0,
                ),
            )
            assertEquals(1, triggerCount)

            // 音量+ 长按重复帧（repeatCount > 0）-> 吞掉避免弹出音量条，但绝不重复触发快门
            assertTrue(
                dispatcher.handleKeyEvent(
                    keyCode = VolumeShutterDispatcher.KEYCODE_VOLUME_UP,
                    action = VolumeShutterDispatcher.ACTION_DOWN,
                    repeatCount = 1,
                ),
            )
            assertTrue(
                dispatcher.handleKeyEvent(
                    keyCode = VolumeShutterDispatcher.KEYCODE_VOLUME_UP,
                    action = VolumeShutterDispatcher.ACTION_DOWN,
                    repeatCount = 5,
                ),
            )
            assertEquals(1, triggerCount)

            // 音量+ 抬起 -> 吞掉不触发快门
            assertTrue(
                dispatcher.handleKeyEvent(
                    keyCode = VolumeShutterDispatcher.KEYCODE_VOLUME_UP,
                    action = VolumeShutterDispatcher.ACTION_UP,
                    repeatCount = 0,
                ),
            )
            assertEquals(1, triggerCount)

            // 音量- 首次按下 -> 拦截并派发第 2 次快门
            assertTrue(
                dispatcher.handleKeyEvent(
                    keyCode = VolumeShutterDispatcher.KEYCODE_VOLUME_DOWN,
                    action = VolumeShutterDispatcher.ACTION_DOWN,
                    repeatCount = 0,
                ),
            )
            assertEquals(2, triggerCount)
        } finally {
            unregister()
        }
    }

    @Test
    fun volumeShutterDispatcher_passesThroughToSystemWhenNotCameraOrEditingOrVoicePlaying() {
        val dispatcher = VolumeShutterDispatcher()
        var triggerCount = 0
        val unregister = dispatcher.registerListener(priority = 10) {
            triggerCount += 1
            true
        }

        try {
            val nonInterceptStates = listOf(
                VolumeShutterGateState(isCameraActiveForeground = false),
                VolumeShutterGateState(isCameraActiveForeground = true, isBacksideTextEditing = true),
                VolumeShutterGateState(isCameraActiveForeground = true, isVoiceMemoPlaying = true),
                VolumeShutterGateState(isCameraActiveForeground = true, isAlbumDrawerOpen = true),
                VolumeShutterGateState(isCameraActiveForeground = true, isExhibitDetailOpen = true),
            )

            for (state in nonInterceptStates) {
                dispatcher.updateGateState(state)
                assertFalse(state.canInterceptVolumeShutter)
                assertEquals(
                    VolumeKeyDispatchOutcome.PASS_THROUGH_TO_SYSTEM,
                    dispatcher.evaluateKeyEvent(
                        keyCode = VolumeShutterDispatcher.KEYCODE_VOLUME_UP,
                        action = VolumeShutterDispatcher.ACTION_DOWN,
                        repeatCount = 0,
                    ),
                )
                assertFalse(
                    "状态 $state 下必须透传给系统调节音量",
                    dispatcher.handleKeyEvent(
                        keyCode = VolumeShutterDispatcher.KEYCODE_VOLUME_DOWN,
                        action = VolumeShutterDispatcher.ACTION_DOWN,
                        repeatCount = 0,
                    ),
                )
            }

            // 非音量键在相机活跃态也必须透传
            dispatcher.updateGateState(VolumeShutterGateState(isCameraActiveForeground = true))
            assertFalse(
                dispatcher.handleKeyEvent(
                    keyCode = KeyEvent.KEYCODE_BACK,
                    action = VolumeShutterDispatcher.ACTION_DOWN,
                    repeatCount = 0,
                ),
            )
            assertEquals(0, triggerCount)
        } finally {
            unregister()
        }
    }

    @Test
    fun volumeShutterDispatcher_respectsListenerPriorityAndPreventsDoubleCapture() {
        val dispatcher = VolumeShutterDispatcher()
        dispatcher.updateGateState(isCameraActiveForeground = true)

        var proCount = 0
        var fallbackCount = 0
        val unregisterFallback = dispatcher.registerListener(priority = 0) {
            fallbackCount += 1
            true
        }
        val unregisterPro = dispatcher.registerListener(priority = 10) {
            proCount += 1
            true
        }

        try {
            dispatcher.handleKeyEvent(
                keyCode = VolumeShutterDispatcher.KEYCODE_VOLUME_DOWN,
                action = VolumeShutterDispatcher.ACTION_DOWN,
                repeatCount = 0,
            )
            assertEquals(1, proCount)
            assertEquals(0, fallbackCount)

            unregisterPro()
            dispatcher.handleKeyEvent(
                keyCode = VolumeShutterDispatcher.KEYCODE_VOLUME_DOWN,
                action = VolumeShutterDispatcher.ACTION_DOWN,
                repeatCount = 0,
            )
            assertEquals(1, proCount)
            assertEquals(1, fallbackCount)
        } finally {
            unregisterFallback()
        }
    }

    @Test
    fun selfTimerContract_verifiesCycleSequencesHapticThrottleAndCancelSemantics() {
        assertEquals(ProSelfTimerMode.THREE_SECONDS, ProSelfTimerMode.OFF.next())
        assertEquals(ProSelfTimerMode.TEN_SECONDS, ProSelfTimerMode.THREE_SECONDS.next())
        assertEquals(ProSelfTimerMode.OFF, ProSelfTimerMode.TEN_SECONDS.next())

        assertEquals(emptyList<Int>(), ProSelfTimerContract.computeCountdownSequence(ProSelfTimerMode.OFF))
        assertEquals(listOf(3, 2, 1), ProSelfTimerContract.computeCountdownSequence(ProSelfTimerMode.THREE_SECONDS))
        assertEquals((10 downTo 1).toList(), ProSelfTimerContract.computeCountdownSequence(ProSelfTimerMode.TEN_SECONDS))

        assertEquals(
            ProSelfTimerShutterAction.CAPTURE_IMMEDIATELY,
            ProSelfTimerContract.resolveShutterAction(ProSelfTimerMode.OFF, activeCountdownSeconds = null),
        )
        assertEquals(
            ProSelfTimerShutterAction.START_COUNTDOWN,
            ProSelfTimerContract.resolveShutterAction(ProSelfTimerMode.THREE_SECONDS, activeCountdownSeconds = null),
        )
        assertEquals(
            ProSelfTimerShutterAction.CANCEL_COUNTDOWN,
            ProSelfTimerContract.resolveShutterAction(ProSelfTimerMode.THREE_SECONDS, activeCountdownSeconds = 2),
        )
        assertEquals(
            ProSelfTimerShutterAction.CANCEL_COUNTDOWN,
            ProSelfTimerContract.resolveShutterAction(ProSelfTimerMode.TEN_SECONDS, activeCountdownSeconds = 8),
        )

        // 每秒严格单次震动门控（绝不密集连震）
        assertTrue(ProSelfTimerContract.shouldTriggerCountdownTickHaptic(remainingSeconds = 3, lastHapticSecond = null))
        assertFalse(ProSelfTimerContract.shouldTriggerCountdownTickHaptic(remainingSeconds = 3, lastHapticSecond = 3))
        assertTrue(ProSelfTimerContract.shouldTriggerCountdownTickHaptic(remainingSeconds = 2, lastHapticSecond = 3))
        assertFalse(ProSelfTimerContract.shouldTriggerCountdownTickHaptic(remainingSeconds = 0, lastHapticSecond = 1))

        assertEquals("REAR", ProSelfTimerContract.formatLensFacingBadge(isFrontCamera = false))
        assertEquals("FRNT", ProSelfTimerContract.formatLensFacingBadge(isFrontCamera = true))
    }

    @Test
    fun staticRedlineGuard_zeroNewCanvasZeroForbiddenFadeAndTechMonoTnumContract() {
        val appRoot = resolveAppRoot()
        val mainActivitySrc = File(appRoot, "src/main/java/com/lifecamera/app/MainActivity.kt").readText()
        val proScreenSrc = File(appRoot, "src/main/java/com/lifecamera/app/ui/camera/NotBoringCameraScreen.kt").readText()

        // 1. MainActivity 实体音量键拦截与门控契约
        assertTrue("MainActivity 必须定义 VolumeShutterDispatcher", mainActivitySrc.contains("class VolumeShutterDispatcher"))
        assertTrue("MainActivity 必须覆写 dispatchKeyEvent", mainActivitySrc.contains("override fun dispatchKeyEvent("))
        assertTrue("MainActivity 必须下发 LocalVolumeShutterDispatcher", mainActivitySrc.contains("LocalVolumeShutterDispatcher"))

        // 2. NotBoringCameraScreen 零新增 Canvas(（保持原有 17 处）
        val canvasCount = Regex("""Canvas\s*\(""").findAll(proScreenSrc).count()
        assertEquals("NotBoringCameraScreen.kt 严禁新增 Canvas(", 17, canvasCount)

        // 3. 严禁出现 fadeIn/fadeOut/Crossfade 禁用原语
        val forbiddenTokens = listOf("fade" + "In(", "fade" + "Out(", "Cross" + "fade(")
        for (token in forbiddenTokens) {
            assertFalse("MainActivity.kt 严禁使用 $token", mainActivitySrc.contains(token))
            assertFalse("NotBoringCameraScreen.kt 严禁使用 $token", proScreenSrc.contains(token))
        }

        // 4. 倒计时浮标必须使用 TechMono + tnum + includeFontPadding = false
        val overlayStart = proScreenSrc.indexOf("internal fun ProSelfTimerCountdownOverlay(")
        assertTrue("必须定义 ProSelfTimerCountdownOverlay", overlayStart > 0)
        val overlayBody = proScreenSrc.substring(overlayStart)
        assertTrue("倒计时数字必须使用 LifeFonts.TechMono", overlayBody.contains("LifeFonts.TechMono"))
        assertTrue("倒计时数字必须启用 tnum", overlayBody.contains("fontFeatureSettings = \"tnum\""))
        assertTrue("倒计时数字必须设置 includeFontPadding = false", overlayBody.contains("includeFontPadding = false"))
    }

    @Test
    fun notBoringCameraScreen_lensToggleSelfTimerCycleAndVolumeShutterCountdownFlow() {
        val prevSdk = Build.VERSION.SDK_INT
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", 32)
        val context = ApplicationProvider.getApplicationContext<Application>()
        val session = CameraHardwareSession()
        val tactile = TactileEngine(context)
        val dispatcher = VolumeShutterDispatcher().apply {
            updateGateState(isCameraActiveForeground = true)
        }
        var isFront by mutableStateOf(false)
        var lensToggleCount = 0
        var captureCount = 0

        try {
            composeRule.mainClock.autoAdvance = false
            composeRule.setContent {
                LifeCameraTheme {
                    NotBoringCameraScreen(
                        openProgress = 1f,
                        session = session,
                        tactile = tactile,
                        onCollapseToPico = {},
                        onPhotoCaptured = {},
                        isFrontCamera = isFront,
                        onToggleLensFacing = {
                            lensToggleCount += 1
                            isFront = !isFront
                        },
                        volumeShutterDispatcher = dispatcher,
                        onShutterTriggerOverride = { captureCount += 1 },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            repeat(10) { composeRule.mainClock.advanceTimeByFrame() }

            // 1. 前后镜头切换微开关（REAR <-> FRNT）
            composeRule.onNodeWithText("REAR").assertIsDisplayed()
            composeRule.onNodeWithTag(ProSelfTimerContract.TEST_TAG_LENS_SWITCH).performClick()
            repeat(4) { composeRule.mainClock.advanceTimeByFrame() }
            assertEquals(1, lensToggleCount)
            composeRule.onNodeWithText("FRNT").assertIsDisplayed()

            // 2. 自拍倒计时档位切换（OFF -> 3s -> 10s -> OFF -> 3s）
            composeRule.onNodeWithText("OFF").assertIsDisplayed()
            composeRule.onNodeWithTag(ProSelfTimerContract.TEST_TAG_TIMER_SWITCH).performClick()
            repeat(4) { composeRule.mainClock.advanceTimeByFrame() }
            composeRule.onNodeWithText("3s").assertIsDisplayed()

            composeRule.onNodeWithTag(ProSelfTimerContract.TEST_TAG_TIMER_SWITCH).performClick()
            repeat(4) { composeRule.mainClock.advanceTimeByFrame() }
            composeRule.onNodeWithText("10s").assertIsDisplayed()

            composeRule.onNodeWithTag(ProSelfTimerContract.TEST_TAG_TIMER_SWITCH).performClick()
            repeat(4) { composeRule.mainClock.advanceTimeByFrame() }
            composeRule.onNodeWithText("OFF").assertIsDisplayed()

            // OFF 态按音量键直接触发快门
            assertTrue(
                dispatcher.handleKeyEvent(
                    VolumeShutterDispatcher.KEYCODE_VOLUME_UP,
                    VolumeShutterDispatcher.ACTION_DOWN,
                    repeatCount = 0,
                ),
            )
            repeat(4) { composeRule.mainClock.advanceTimeByFrame() }
            assertEquals(1, captureCount)

            // 切至 3s 档位并按音量键启动倒计时，中途再按音量键应立即取消且不触发快门
            composeRule.onNodeWithTag(ProSelfTimerContract.TEST_TAG_TIMER_SWITCH).performClick()
            repeat(4) { composeRule.mainClock.advanceTimeByFrame() }
            composeRule.onNodeWithText("3s").assertIsDisplayed()

            assertTrue(
                dispatcher.handleKeyEvent(
                    VolumeShutterDispatcher.KEYCODE_VOLUME_DOWN,
                    VolumeShutterDispatcher.ACTION_DOWN,
                    repeatCount = 0,
                ),
            )
            repeat(4) { composeRule.mainClock.advanceTimeByFrame() }
            composeRule.onNodeWithTag(ProSelfTimerContract.TEST_TAG_COUNTDOWN_OVERLAY).assertIsDisplayed()
            composeRule.onNodeWithText("3").assertIsDisplayed()

            // 中途再次按下音量键 -> 立即取消倒计时
            assertTrue(
                dispatcher.handleKeyEvent(
                    VolumeShutterDispatcher.KEYCODE_VOLUME_DOWN,
                    VolumeShutterDispatcher.ACTION_DOWN,
                    repeatCount = 0,
                ),
            )
            repeat(4) { composeRule.mainClock.advanceTimeByFrame() }
            assertEquals(
                0,
                composeRule.onAllNodesWithTag(ProSelfTimerContract.TEST_TAG_COUNTDOWN_OVERLAY).fetchSemanticsNodes().size,
            )
            assertEquals(1, captureCount)

            // 再次启动 3s 倒计时并推进 3200ms -> 归零自动触发快门
            assertTrue(
                dispatcher.handleKeyEvent(
                    VolumeShutterDispatcher.KEYCODE_VOLUME_UP,
                    VolumeShutterDispatcher.ACTION_DOWN,
                    repeatCount = 0,
                ),
            )
            repeat(4) { composeRule.mainClock.advanceTimeByFrame() }
            composeRule.onNodeWithText("3").assertIsDisplayed()

            composeRule.mainClock.advanceTimeBy(1050L)
            repeat(2) { composeRule.mainClock.advanceTimeByFrame() }
            composeRule.onNodeWithText("2").assertIsDisplayed()

            composeRule.mainClock.advanceTimeBy(1050L)
            repeat(2) { composeRule.mainClock.advanceTimeByFrame() }
            composeRule.onNodeWithText("1").assertIsDisplayed()

            composeRule.mainClock.advanceTimeBy(1100L)
            repeat(4) { composeRule.mainClock.advanceTimeByFrame() }
            assertEquals(2, captureCount)
            assertEquals(
                0,
                composeRule.onAllNodesWithTag(ProSelfTimerContract.TEST_TAG_COUNTDOWN_OVERLAY).fetchSemanticsNodes().size,
            )
        } finally {
            tactile.release()
            ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", prevSdk)
        }
    }

    @Test
    fun renderAfterScreenshotsWhenRequested() {
        val outDirPath = System.getProperty("captureScreenshotsDir") ?: return
        val outDir = File(outDirPath).apply { mkdirs() }
        val prevSdk = Build.VERSION.SDK_INT
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", 32)
        val context = ApplicationProvider.getApplicationContext<Application>()
        val session = CameraHardwareSession()
        val tactile = TactileEngine(context)
        var rootView: View? = null
        var isFront by mutableStateOf(false)
        var timerMode by mutableStateOf(ProSelfTimerMode.THREE_SECONDS)
        var countdownSec by mutableStateOf<Int?>(null)

        try {
            composeRule.mainClock.autoAdvance = false
            composeRule.setContent {
                rootView = LocalView.current
                LifeCameraTheme {
                    NotBoringCameraScreen(
                        openProgress = 1f,
                        session = session,
                        tactile = tactile,
                        onCollapseToPico = {},
                        onPhotoCaptured = {},
                        isFrontCamera = isFront,
                        onToggleLensFacing = { isFront = !isFront },
                        initialTimerMode = timerMode,
                        initialCountdownRemainingSeconds = countdownSec,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            fun dumpPng(fileName: String) {
                repeat(24) { composeRule.mainClock.advanceTimeByFrame() }
                val view = requireNotNull(rootView)
                val bmp = Bitmap.createBitmap(
                    view.width.coerceAtLeast(1),
                    view.height.coerceAtLeast(1),
                    Bitmap.Config.ARGB_8888,
                )
                try {
                    composeRule.runOnUiThread {
                        view.draw(AndroidCanvas(bmp))
                    }
                    FileOutputStream(File(outDir, fileName)).use { stream ->
                        bmp.compress(Bitmap.CompressFormat.PNG, 100, stream)
                    }
                } finally {
                    bmp.recycle()
                }
            }

            // 1. 改造后常规态（顶部取景器右上角 REAR + 3s 工业微开关）
            dumpPng("after_pro_camera_controls.png")

            // 2. 改造后前摄 + 3s 自拍倒计时激活态（取景器中央大号等宽 TechMono "3"）
            isFront = true
            countdownSec = 3
            dumpPng("after_pro_camera_countdown.png")
        } finally {
            tactile.release()
            ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", prevSdk)
        }
    }
}
