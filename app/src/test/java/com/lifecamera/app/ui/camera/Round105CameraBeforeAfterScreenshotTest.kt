package com.lifecamera.app.ui.camera

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.ui.theme.LifeCameraTheme
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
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
 * R105 Before / After 实渲对比截图测试（仅在设置环境变量 `R105_CAPTURE_DIR` 时执行，常规单测秒级跳过）：
 * - 抓取全屏专业相机（`(Not Boring) Camera`）顶栏收起图标修正对比图；
 * - 抓取半屏 Pico Cam 机身形态无回归对比图。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round105CameraBeforeAfterScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var outputDir: File
    private lateinit var appContext: Application
    private lateinit var tactile: TactileEngine
    private var savedSdkInt: Int = Build.VERSION.SDK_INT

    @Before
    fun setUp() {
        val rawDir = System.getenv(CAPTURE_ENV_VAR)?.trim().orEmpty()
        assumeTrue(
            "未设置环境变量 $CAPTURE_ENV_VAR，跳过 R105 对比截图抓拍",
            rawDir.isNotEmpty(),
        )
        savedSdkInt = Build.VERSION.SDK_INT
        // Robolectric 软件 Canvas 不支持 AGSL RuntimeShader，临时降级 SDK_INT=32 走内置 PBR 兜底画刷即可 100% 实渲出帧
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", 32)
        outputDir = File(rawDir).apply { mkdirs() }
        appContext = ApplicationProvider.getApplicationContext()
        tactile = TactileEngine(appContext)
    }

    @After
    fun tearDown() {
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", savedSdkInt)
    }

    @Test
    fun capture_01_pro_fullscreen_collapse_icon() {
        composeRule.mainClock.autoAdvance = false
        val session = CameraHardwareSession().apply {
            hasCameraPermission = true
        }
        composeRule.setContent {
            LifeCameraTheme {
                val picoOpen = remember { Animatable(1f) }
                val proExpand = remember { Animatable(1f) }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF1A181B)),
                ) {
                    DualFormCameraHost(
                        cameraMode = CameraFormMode.PRO_FULLSCREEN,
                        picoOpenAnim = picoOpen,
                        proExpandAnim = proExpand,
                        session = session,
                        memories = emptyList(),
                        tactile = tactile,
                        onClose = {},
                        onExpandToPro = {},
                        onCollapseToPico = {},
                        onPhotoCaptured = {},
                    )
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(900L)
        composeRule.waitForIdle()
        exportDecorViewPng("01_pro_fullscreen_collapse_icon.png")
    }

    @Test
    fun capture_02_pico_portable_chassis() {
        composeRule.mainClock.autoAdvance = false
        val session = CameraHardwareSession().apply {
            hasCameraPermission = true
        }
        composeRule.setContent {
            LifeCameraTheme {
                val picoOpen = remember { Animatable(1f) }
                val proExpand = remember { Animatable(0f) }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFFF2ECE2)),
                ) {
                    DualFormCameraHost(
                        cameraMode = CameraFormMode.PICO_PORTABLE,
                        picoOpenAnim = picoOpen,
                        proExpandAnim = proExpand,
                        session = session,
                        memories = emptyList(),
                        tactile = tactile,
                        onClose = {},
                        onExpandToPro = {},
                        onCollapseToPico = {},
                        onPhotoCaptured = {},
                    )
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(900L)
        composeRule.waitForIdle()
        exportDecorViewPng("02_pico_portable_chassis.png")
    }

    private fun exportDecorViewPng(fileName: String) {
        val androidRule = composeRule as AndroidComposeTestRule<*, *>
        val decorView = androidRule.activity.window.decorView
        val w = decorView.width.coerceAtLeast(1)
        val h = decorView.height.coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(bmp)
        decorView.draw(canvas)
        FileOutputStream(File(outputDir, fileName)).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()
    }

    companion object {
        const val CAPTURE_ENV_VAR = "R105_CAPTURE_DIR"
    }
}
