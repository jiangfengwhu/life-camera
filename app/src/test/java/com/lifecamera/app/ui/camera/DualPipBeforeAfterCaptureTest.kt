package com.lifecamera.app.ui.camera

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.ui.theme.LifeCameraTheme
import com.lifecamera.app.ui.theme.LifeFonts
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class DualPipBeforeAfterCaptureTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun createSimulatedPrimaryFrame(): Bitmap {
        val bmp = Bitmap.createBitmap(240, 320, Bitmap.Config.ARGB_8888)
        val c = AndroidCanvas(bmp)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 240f, 320f,
                intArrayOf(
                    AndroidColor.rgb(34, 42, 54),
                    AndroidColor.rgb(88, 66, 52),
                    AndroidColor.rgb(214, 152, 92),
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        c.drawRect(0f, 0f, 240f, 320f, bgPaint)
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(210, 248, 224, 186)
        }
        c.drawCircle(76f, 108f, 34f, accentPaint)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            textSize = 26f
            isFakeBoldText = true
        }
        c.drawText("MAIN 35mm", 38f, 248f, textPaint)
        return bmp
    }

    @Test
    fun captureDualPipOverlaySnapshot() {
        val outDirPath = System.getenv("CAPTURE_R113_DUAL_PIP_DIR")?.trim().orEmpty()
        assumeTrue("CAPTURE_R113_DUAL_PIP_DIR 未设置，跳过截图", outDirPath.isNotEmpty())
        val outDir = File(outDirPath).apply { mkdirs() }

        val appContext = ApplicationProvider.getApplicationContext<Application>()
        appContext.getSharedPreferences("xiangsu_dual_camera_prefs", android.content.Context.MODE_PRIVATE)
            .edit().clear().commit()
        val tactile = TactileEngine(appContext)
        val simulatedPrimary = createSimulatedPrimaryFrame()
        var hostView: View? = null

        try {
            composeRule.mainClock.autoAdvance = false
            composeRule.setContent {
                hostView = LocalView.current
                val density = LocalDensity.current
                val containerW = with(density) { 360.dp.toPx() }
                val containerH = with(density) { 640.dp.toPx() }
                val safeTop = with(density) { 52.dp.toPx() }
                val safeBottom = with(density) { 86.dp.toPx() }
                val safeSide = with(density) { 14.dp.toPx() }
                LifeCameraTheme {
                    Box(
                        modifier = Modifier
                            .size(width = 360.dp, height = 640.dp)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color(0xFF1A1E26),
                                        Color(0xFF2B2420),
                                        Color(0xFF121318),
                                    ),
                                ),
                            ),
                    ) {
                        // 模拟主取景器顶部焦段微标
                        Text(
                            text = "35mm · 4:3 · DUAL",
                            color = Color(0xFFEBE5DC).copy(alpha = 0.72f),
                            fontFamily = LifeFonts.TechMono,
                            fontWeight = FontWeight.Medium,
                            fontSize = 10.sp,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(start = 16.dp, top = 18.dp),
                        )

                        DualSecondaryPipWindow(
                            shape = DualLayoutShape.SQUIRCLE,
                            anchor = PipAnchor.TOP_END,
                            captureMode = DualCaptureMode.DUAL_STAGE_SMART_CAPTURE,
                            fallbackBitmap = simulatedPrimary,
                            isCapturingStageTwo = false,
                            swapGeneration = 0,
                            showSyncLabel = true,
                            containerWidthPx = containerW,
                            containerHeightPx = containerH,
                            safeTopPx = safeTop,
                            safeBottomPx = safeBottom,
                            safeSidePx = safeSide,
                            tactile = tactile,
                            onSecondaryPreviewReady = {},
                            onSwapPrimarySecondary = {},
                            onCycleLayoutShape = {},
                            onAnchorCommitted = {},
                            onPipBoundsInRootChanged = {},
                            gyroTiltXProvider = { 0.65f },
                            gyroTiltYProvider = { -0.45f },
                            isReducedMotion = false,
                        )

                        DualLayoutShapeCapsuleBar(
                            visible = true,
                            selectedShape = DualLayoutShape.SQUIRCLE,
                            tactile = tactile,
                            onSelectShape = {},
                            isReducedMotion = true,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 26.dp),
                        )
                    }
                }
            }
            repeat(12) {
                composeRule.mainClock.advanceTimeBy(16L)
                composeRule.waitForIdle()
            }
            composeRule.runOnIdle {
                val target = requireNotNull(hostView)
                val w = target.width.coerceAtLeast(1)
                val h = target.height.coerceAtLeast(1)
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                try {
                    target.draw(AndroidCanvas(bmp))
                    FileOutputStream(File(outDir, "dual_pip_lens_and_hint.png")).use { fos ->
                        bmp.compress(Bitmap.CompressFormat.PNG, 100, fos)
                    }
                } finally {
                    bmp.recycle()
                }
            }
        } finally {
            simulatedPrimary.recycle()
        }
    }
}
