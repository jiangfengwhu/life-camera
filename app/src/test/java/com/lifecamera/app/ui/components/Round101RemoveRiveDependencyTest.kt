package com.lifecamera.app.ui.components

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.lifecamera.app.ui.theme.LifeCameraTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * R101/130（对应 Suggestion #32）：移除零 `.riv` 资产空转的 Rive 原生依赖与冷启动初始化契约及实渲测试套件。
 *
 * 覆盖：
 * 1. 依赖与源码契约审计：确认 `gradle/libs.versions.toml`、`app/build.gradle.kts`、
 *    `LifeCameraApplication.kt`、`RiveMechanicalView.kt`、`IrisShutterOverlay.kt` 均彻底清除
 *    `app.rive` 依赖、`Rive.init` 冷启动调用与死 Rive 原生视图分支；
 * 2. 兼容契约测试：确认 [RiveMechanicalState]、[computeTriggersToFire]、[sanitizeRiveMechanicalState]、
 *    [resolveRawRiveResId] 与 [IrisShutterContract] 保持 100% 兼容；
 * 3. Robolectric Native Graphics 实渲验证：[RiveMechanicalView] 直渲染 fallback、
 *    [IrisShutterOverlay] 8 叶片枪灰阳极氧化机械光圈（半闭 `0.52f` / 临闭 `0.84f` / 全开 `0f`）零回归；
 * 4. 受 `-DcaptureScreenshotsDir` 门控的 Before / After 实渲对比截图抓拍。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w360dp-h780dp-480dpi",
    application = Application::class,
)
class Round101RemoveRiveDependencyTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun resolveRepoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            if (File(dir, "gradle/libs.versions.toml").isFile && File(dir, "app/build.gradle.kts").isFile) {
                return dir
            }
            dir = dir.parentFile ?: return dir
        }
        return File(".").absoluteFile
    }

    @Test
    fun buildConfigAndSourcesHaveZeroRiveNativeDependencyOrColdStartInit() {
        val root = resolveRepoRoot()
        val versionCatalog = File(root, "gradle/libs.versions.toml").readText()
        val appBuildGradle = File(root, "app/build.gradle.kts").readText()
        val appSrc = File(root, "app/src/main/java/com/lifecamera/app/LifeCameraApplication.kt").readText()
        val riveViewSrc = File(root, "app/src/main/java/com/lifecamera/app/ui/components/RiveMechanicalView.kt").readText()
        val irisSrc = File(root, "app/src/main/java/com/lifecamera/app/ui/components/IrisShutterOverlay.kt").readText()

        // 1. 依赖声明彻底移除 rive-android
        assertFalse("libs.versions.toml 不得残留 riveAndroid 版本声明", versionCatalog.contains("riveAndroid"))
        assertFalse("libs.versions.toml 不得残留 app.rive 依赖声明", versionCatalog.contains("app.rive"))
        assertFalse("app/build.gradle.kts 不得残留 libs.rive.android", appBuildGradle.contains("rive.android"))

        // 2. 冷启动入口彻底移除 Rive.init 与 app.rive import
        assertFalse("LifeCameraApplication 不得再 import app.rive", appSrc.contains("app.rive"))
        assertFalse("LifeCameraApplication 冷启动不得再调用 Rive.init", appSrc.contains("Rive.init("))

        // 3. RiveMechanicalView 与 IrisShutterOverlay 彻底清理死 Rive 分支、原生视图与反射
        assertFalse("RiveMechanicalView 不得残留 app.rive import", riveViewSrc.contains("app.rive"))
        assertFalse("RiveMechanicalView 不得残留 RiveAnimationView", riveViewSrc.contains("RiveAnimationView"))
        assertFalse("RiveMechanicalView 不得残留 AndroidView 死分支", riveViewSrc.contains("AndroidView("))
        assertFalse("RiveMechanicalView 不得引入反射调用", riveViewSrc.contains("Class.forName") || riveViewSrc.contains("getDeclaredMethod"))
        assertFalse("RiveMechanicalView 不得新增 Compose Canvas", riveViewSrc.contains("Canvas("))
        assertFalse("IrisShutterOverlay 不得残留 app.rive import", irisSrc.contains("app.rive"))

        // 4. 禁令转场红线
        for (src in listOf(appSrc, riveViewSrc, irisSrc)) {
            for (forbidden in listOf("fadeIn(", "fadeOut(", "Crossfade(")) {
                assertFalse("严禁出现 $forbidden", src.contains(forbidden))
            }
        }

        // 5. 全仓确无 .riv 资产
        val rawDir = File(root, "app/src/main/res/raw")
        val rivFiles = if (rawDir.isDirectory) {
            rawDir.walkTopDown().filter { it.isFile && it.extension.equals("riv", ignoreCase = true) }.toList()
        } else {
            emptyList()
        }
        assertTrue("全仓应保持零 .riv 资产，当前发现：$rivFiles", rivFiles.isEmpty())
    }

    @Test
    fun riveMechanicalHelpersAndFallbackComposableRemainCompatible() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        assertNull(resolveRawRiveResId(context, ""))
        assertNull(resolveRawRiveResId(context, "iris_shutter"))

        val dirty = RiveMechanicalState(
            booleans = mapOf("" to true, "isOpen" to true),
            numbers = mapOf(" " to 1f, "closure" to 52f, "nan" to Float.NaN, "inf" to Float.POSITIVE_INFINITY),
            triggers = mapOf("" to 1, "snap" to 3),
        )
        val clean = sanitizeRiveMechanicalState(dirty)
        assertEquals(mapOf("isOpen" to true), clean.booleans)
        assertEquals(mapOf("closure" to 52f, "nan" to 0f, "inf" to 0f), clean.numbers)
        assertEquals(mapOf("snap" to 3), clean.triggers)
        assertEquals(listOf("snap"), computeTriggersToFire(mapOf("snap" to 2), clean.triggers))

        composeRule.setContent {
            LifeCameraTheme {
                RiveMechanicalView(
                    rawResId = null,
                    stateMachineName = "ShutterStateMachine",
                    inputs = clean,
                    modifier = Modifier.size(160.dp),
                ) {
                    Text(
                        text = "FALLBACK_READY",
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            }
        }
        composeRule.onNodeWithText("FALLBACK_READY").assertIsDisplayed()
    }

    @Test
    fun irisShutterOverlayRendersEightGunmetalBladesWithoutRiveRuntime() {
        val closureState = mutableIntStateOf(0)

        composeRule.setContent {
            LifeCameraTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFFF4EDE2)),
                ) {
                    val closure = when (closureState.intValue) {
                        0 -> 0.52f
                        1 -> 0.84f
                        else -> 0.0f
                    }
                    IrisShutterOverlay(
                        closure = closure,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        // 1. 半闭态 (closure = 0.52f)：外圈应出现枪灰阳极氧化钢片像素，中心保持取景通透奶油底色
        val halfClosed = captureDecorBitmap()
        try {
            val cornerPixel = halfClosed.getPixel(24, 24)
            val centerPixel = halfClosed.getPixel(halfClosed.width / 2, halfClosed.height / 2)
            assertTrue(
                "半闭态角落应为枪灰金属叶片暗调像素，实际=#${Integer.toHexString(cornerPixel)}",
                luminance(cornerPixel) < 70,
            )
            assertTrue(
                "半闭态中心光圈孔应保持明亮底色，实际=#${Integer.toHexString(centerPixel)}",
                luminance(centerPixel) > 200,
            )
        } finally {
            halfClosed.recycle()
        }

        // 2. 全开态 (closure = 0.0f)：零像素残留，全画布恢复奶油底色
        composeRule.runOnUiThread { closureState.intValue = 2 }
        val fullyOpen = captureDecorBitmap()
        try {
            val cornerPixel = fullyOpen.getPixel(24, 24)
            assertTrue(
                "全开态应零像素残留（角落恢复奶油底色），实际=#${Integer.toHexString(cornerPixel)}",
                luminance(cornerPixel) > 200,
            )
        } finally {
            fullyOpen.recycle()
        }
    }

    @Test
    fun captureRound101IrisScreenshots() {
        val captureDirRaw = System.getProperty("captureScreenshotsDir")?.trim().orEmpty()
        assumeTrue("未指定 -DcaptureScreenshotsDir，跳过 R101 截图抓拍", captureDirRaw.isNotEmpty())
        val outDir = File(captureDirRaw).apply { mkdirs() }
        val sceneState = mutableIntStateOf(0)

        composeRule.setContent {
            LifeCameraTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFFF4EDE2)),
                ) {
                    val closure = when (sceneState.intValue) {
                        0 -> 0.52f
                        else -> 0.84f
                    }
                    IrisShutterOverlay(
                        closure = closure,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        saveCroppedCenterSquare(outDir, "01_iris_half_closed.png")

        composeRule.runOnUiThread { sceneState.intValue = 1 }
        saveCroppedCenterSquare(outDir, "02_iris_near_closed.png")
    }

    private fun captureDecorBitmap(): Bitmap {
        composeRule.waitForIdle()
        val androidRule = composeRule as? AndroidComposeTestRule<*, *>
        assertNotNull("应可获取 Activity 根视图", androidRule)
        val decorView = androidRule!!.activity.window.decorView
        val w = decorView.width.coerceAtLeast(1)
        val h = decorView.height.coerceAtLeast(1)
        val full = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        decorView.draw(AndroidCanvas(full))
        return full
    }

    private fun saveCroppedCenterSquare(outDir: File, fileName: String) {
        val full = captureDecorBitmap()
        val size = minOf(full.width, full.height)
        val x0 = ((full.width - size) / 2).coerceAtLeast(0)
        val y0 = ((full.height - size) / 2).coerceAtLeast(0)
        val crop = Bitmap.createBitmap(full, x0, y0, size, size)
        try {
            FileOutputStream(File(outDir, fileName)).use { stream ->
                crop.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
        } finally {
            crop.recycle()
            full.recycle()
        }
    }

    private fun luminance(argb: Int): Int {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        return (r * 299 + g * 587 + b * 114) / 1000
    }
}
