package com.lifecamera.app.ui.museum

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifecamera.app.ui.theme.LifeCameraTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
 * Round 58 详情页瞬态轻提示阳极黑曜石微倒角浮标 + 日韩编辑部排版单测套件：
 * 1. 验证纯 Kotlin 规格契约 [DetailToastPlaqueSpec]（0.6.dp 垂直微倒角、0.4.sp 字距、24.dp 水平外边距、最大 2 行、tnum、暖深黑曜石与暖象牙高光色值）；
 * 2. 验证 360dp 窄屏（`w360dp-h780dp-480dpi`）下短文案含数字提示单行零溢出，以及长提示文案安全留足 24.dp 水平外边距、不贴边且最多两行；
 * 3. 验证 `MuseumExhibitDetailScreen.kt` 源码契约与全局工程红线（零 `fadeIn`/`fadeOut`/`Crossfade`、零 Compose `Canvas(`）；
 * 4. 在指定 `-DcaptureScreenshotsDir=...` 时通过纯 Android Bitmap/Canvas 生成 Before / After + 局部 3x 放大实渲对比图。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w360dp-h780dp-480dpi",
    application = Application::class,
)
class Round58DetailToastPlaquePolishTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun resolveRepoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            if (File(dir, "app/src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").isFile) {
                return dir
            }
            dir = dir.parentFile ?: return dir
        }
        return File(".").absoluteFile
    }

    @Test
    fun detailToastPlaqueSpecContractMatchesDesignTokens() {
        assertEquals(999f, DetailToastPlaqueSpec.CORNER_RADIUS_DP, 0.0001f)
        assertEquals(24f, DetailToastPlaqueSpec.OUTER_HORIZONTAL_MARGIN_DP, 0.0001f)
        assertEquals(0.6f, DetailToastPlaqueSpec.BEVEL_STROKE_WIDTH_DP, 0.0001f)
        assertEquals(0.4f, DetailToastPlaqueSpec.LETTER_SPACING_SP, 0.0001f)
        assertEquals(2, DetailToastPlaqueSpec.MAX_LINES)
        assertEquals("tnum", DetailToastPlaqueSpec.FONT_FEATURE_SETTINGS)
        assertEquals(Color(0xFF211C18).copy(alpha = 0.92f), DetailToastPlaqueSpec.BACKGROUND_COLOR)
        assertEquals(Color(0xFFFFF6E8).copy(alpha = 0.24f), DetailToastPlaqueSpec.BEVEL_TOP_COLOR)
        assertEquals(Color(0xFF000000).copy(alpha = 0.42f), DetailToastPlaqueSpec.BEVEL_BOTTOM_COLOR)
        assertEquals(Color(0xFFF5EFE6), DetailToastPlaqueSpec.TEXT_COLOR)
        assertTrue("柔影高度须克制在 1..10.dp 区间", DetailToastPlaqueSpec.SHADOW_ELEVATION_DP in 1f..10f)
    }

    @Test
    fun shortNumericToastRendersSingleLineWithSafeMarginOn360dpScreen() {
        var capturedLayout: TextLayoutResult? = null
        var plaqueLeftPx = -1f
        var plaqueRightPx = -1f
        var rootWidthPx = 0f
        var densityScale = 3f

        composeRule.setContent {
            densityScale = LocalDensity.current.density
            LifeCameraTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFFF5EFE4))
                        .onGloballyPositioned { coords ->
                            rootWidthPx = coords.size.width.toFloat()
                        },
                ) {
                    DetailToastPlaque(
                        message = "已保存第 08 张 · 00:12 留声",
                        onTextLayout = { capturedLayout = it },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 78.dp)
                            .onGloballyPositioned { coords ->
                                val bounds = coords.boundsInRoot()
                                plaqueLeftPx = bounds.left
                                plaqueRightPx = bounds.right
                            },
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val layout = capturedLayout
        assertNotNull("短文案浮标须完成 Text 测量", layout)
        assertEquals("短数字提示须严格单行渲染", 1, layout!!.lineCount)
        assertFalse("短数字提示不得出现视觉溢出", layout.hasVisualOverflow)
        assertFalse("短数字提示不得出现省略号", layout.isLineEllipsized(0))

        val minOuterMarginPx = DetailToastPlaqueSpec.OUTER_HORIZONTAL_MARGIN_DP * densityScale
        assertTrue("左侧外边距须 >= 24.dp", plaqueLeftPx >= minOuterMarginPx - 1f)
        assertTrue("右侧外边距须 >= 24.dp", (rootWidthPx - plaqueRightPx) >= minOuterMarginPx - 1f)
    }

    @Test
    fun longToastWrapsWithinMaxLinesAndRespects24dpMarginOn360dpScreen() {
        var capturedLayout: TextLayoutResult? = null
        var textBoundsLeftPx = -1f
        var textBoundsRightPx = -1f
        var rootWidthPx = 0f
        var densityScale = 3f

        composeRule.setContent {
            densityScale = LocalDensity.current.density
            LifeCameraTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFFF5EFE4))
                        .onGloballyPositioned { coords ->
                            rootWidthPx = coords.size.width.toFloat()
                        },
                ) {
                    DetailToastPlaque(
                        message = "需要开启系统麦克风录音权限才能为第 12 张明信片录制 00:30 现场留声",
                        onTextLayout = { capturedLayout = it },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 78.dp)
                            .onGloballyPositioned { coords ->
                                val bounds = coords.boundsInRoot()
                                textBoundsLeftPx = bounds.left
                                textBoundsRightPx = bounds.right
                            },
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val layout = capturedLayout
        assertNotNull("长文案浮标须完成 Text 测量", layout)
        assertTrue(
            "360dp 窄屏长提示行数须控制在 1..${DetailToastPlaqueSpec.MAX_LINES} 行内（实测 ${layout!!.lineCount}）",
            layout.lineCount in 1..DetailToastPlaqueSpec.MAX_LINES,
        )

        val expectedOuterMarginPx = DetailToastPlaqueSpec.OUTER_HORIZONTAL_MARGIN_DP * densityScale
        // modifier.onGloballyPositioned 测量在 DetailToastPlaque 外部（含外边距前的 Box），故验证内容宽度受外边距约束
        val textWidthPx = layout.size.width.toFloat()
        val maxContentWidthPx = rootWidthPx - 2f * expectedOuterMarginPx -
            2f * DetailToastPlaqueSpec.INNER_HORIZONTAL_PADDING_DP * densityScale
        assertTrue(
            "长文案文本实际宽度（$textWidthPx px）不得超过扣除 24.dp 外边距与 16.dp 内边距后的可用宽度（$maxContentWidthPx px）",
            textWidthPx <= maxContentWidthPx + 2f,
        )
        assertTrue("浮标整体不得超出屏幕左右边界", textBoundsLeftPx >= 0f && textBoundsRightPx <= rootWidthPx + 1f)
    }

    @Test
    fun detailScreenToastPlaqueSourceContractAndGuardrails() {
        val repoRoot = resolveRepoRoot()
        val detailSrc = File(
            repoRoot,
            "app/src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
        ).readText()

        assertTrue(
            "MuseumExhibitDetailScreen.kt 须定义 DetailToastPlaqueSpec 与 DetailToastPlaque",
            detailSrc.contains("internal object DetailToastPlaqueSpec") &&
                detailSrc.contains("internal fun DetailToastPlaque("),
        )
        assertTrue(
            "toastMessage 区块须使用 DetailToastPlaque 且保持原有 if (!toastMessage.isNullOrBlank()) 机制",
            detailSrc.contains("if (!toastMessage.isNullOrBlank())") &&
                detailSrc.contains("DetailToastPlaque(") &&
                detailSrc.contains("message = toastMessage.orEmpty()"),
        )
        assertTrue(
            "DetailToastPlaque 须包含 0.6.dp 垂直方向性微倒角与日韩排版参数",
            detailSrc.contains("Brush.verticalGradient(") &&
                detailSrc.contains("PlatformTextStyle(includeFontPadding = false)") &&
                detailSrc.contains("fontFeatureSettings = DetailToastPlaqueSpec.FONT_FEATURE_SETTINGS") &&
                detailSrc.contains("fontWeight = FontWeight.Medium") &&
                detailSrc.contains("textAlign = TextAlign.Center"),
        )

        // 工程红线：严禁 fadeIn / fadeOut / Crossfade / Compose Canvas(
        val composeCanvasRegex = Regex("""(?<![A-Za-z0-9_])Canvas\s*\(""")
        assertFalse("不得包含 Compose Canvas(", composeCanvasRegex.containsMatchIn(detailSrc))
        assertFalse("不得包含 fadeIn(", detailSrc.contains("fadeIn("))
        assertFalse("不得包含 fadeOut(", detailSrc.contains("fadeOut("))
        assertFalse("不得包含 Crossfade(", detailSrc.contains("Crossfade("))
    }

    @Test
    fun captureBeforeAfterComparisonWhenRequested() {
        val captureDirRaw = System.getProperty(CAPTURE_SCREENSHOTS_DIR_PROPERTY)?.trim().orEmpty()
        assumeTrue(
            "未指定 -D$CAPTURE_SCREENSHOTS_DIR_PROPERTY，跳过 Round 58 Before/After 实渲对比图抓拍",
            captureDirRaw.isNotEmpty(),
        )
        val outDir = File(captureDirRaw).apply { mkdirs() }
        val sampleMessage = "已保存第 08 张 · 00:12 留声"
        val showAfterState = androidx.compose.runtime.mutableStateOf(false)

        composeRule.setContent {
            LifeCameraTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFFF4EDE2)),
                ) {
                    // 模拟详情页底部「放回架上」阳极黑曜石实体长键作为参照锚点
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 44.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xFF1F1B18))
                            .padding(horizontal = 32.dp, vertical = 12.dp),
                    ) {
                        Text(
                            text = "放回架上",
                            color = Color(0xFFFBF7F0),
                            fontSize = 14.sp,
                        )
                    }
                    if (!showAfterState.value) {
                        // 修改前：平涂暗灰盒（RoundedCornerShape(18.dp)、Color(0xE61E1B18)、无描边、无柔影、无字距与 tnum）
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 110.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color(0xE61E1B18))
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = sampleMessage,
                                color = Color(0xFFF5EFE6),
                                fontSize = 12.5.sp,
                            )
                        }
                    } else {
                        // 修改后：阳极黑曜石微倒角浮标 + 日韩编辑部排版
                        DetailToastPlaque(
                            message = sampleMessage,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 110.dp),
                        )
                    }
                }
            }
        }

        val beforeBmp = captureCurrentDecorView()
        composeRule.runOnUiThread { showAfterState.value = true }
        val afterBmp = captureCurrentDecorView()

        val composed = composeBeforeAfterWith3xZoom(beforeBmp, afterBmp)
        try {
            FileOutputStream(File(outDir, "round58_detail_toast_plaque_before_after.png")).use { stream ->
                composed.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
        } finally {
            beforeBmp.recycle()
            afterBmp.recycle()
            composed.recycle()
        }
    }

    private fun captureCurrentDecorView(): Bitmap {
        composeRule.waitForIdle()
        val androidRule = composeRule as? AndroidComposeTestRule<*, *>
        assertNotNull("应可获取 Activity 根视图用于抓拍", androidRule)
        val decorView = androidRule!!.activity.window.decorView
        val w = decorView.width.coerceAtLeast(1)
        val h = decorView.height.coerceAtLeast(1)
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
            decorView.draw(AndroidCanvas(bmp))
        }
    }

    private fun composeBeforeAfterWith3xZoom(beforeFull: Bitmap, afterFull: Bitmap): Bitmap {
        // 截取下半部包含轻提示浮标 + 底部「放回架上」参照胶囊的暖棉纸舞台区域
        val fullW = beforeFull.width
        val fullH = beforeFull.height
        val stageTop = (fullH * 0.72f).toInt().coerceIn(0, fullH - 1)
        val stageH = (fullH - stageTop).coerceAtLeast(1)

        // 浮标底边位于 bottom=110.dp (~330px @ 3x)，高度约 100..130px，居中框取留足四周暖棉纸呼吸边距
        val toastCenterY = (fullH - 390).coerceIn(stageTop, fullH - 1)
        val zoomCropW = (fullW * 0.76f).toInt().coerceAtLeast(160)
        val zoomCropH = 210.coerceAtMost(fullH - stageTop)
        val zoomCropLeft = ((fullW - zoomCropW) / 2).coerceAtLeast(0)
        val zoomCropTop = (toastCenterY - zoomCropH / 2).coerceIn(0, fullH - zoomCropH)

        val pad = 40
        val headerH = 86
        val subLabelH = 54
        val panelW = fullW
        val panelH = stageH
        val zoomDisplayW = panelW
        val zoomDisplayH = (zoomCropH * (zoomDisplayW.toFloat() / zoomCropW.toFloat())).toInt()

        val outW = pad * 3 + panelW * 2
        val outH = headerH + subLabelH + panelH + pad + subLabelH + zoomDisplayH + pad
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(out)
        canvas.drawColor(AndroidColor.rgb(246, 241, 233))

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(42, 34, 27)
            textSize = 36f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(88, 74, 61)
            textSize = 28f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(212, 200, 184)
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        canvas.drawText(
            "Round 58 · Detail Toast Plaque: Before vs After (Warm Cotton + 3x Local Zoom)",
            pad.toFloat(),
            56f,
            titlePaint,
        )

        val leftX = pad
        val rightX = pad * 2 + panelW
        val row1LabelY = headerH + 36f
        val row1Top = headerH + subLabelH

        canvas.drawText("BEFORE · Flat Dark-Gray Box (18dp / No Bevel / No Shadow)", leftX.toFloat(), row1LabelY, labelPaint)
        canvas.drawText("AFTER · Anodized Obsidian 0.6dp Micro-Bevel + Editorial Type", rightX.toFloat(), row1LabelY, labelPaint)

        val stageSrcRect = Rect(0, stageTop, fullW, fullH)
        val beforeStageDst = RectF(leftX.toFloat(), row1Top.toFloat(), (leftX + panelW).toFloat(), (row1Top + panelH).toFloat())
        val afterStageDst = RectF(rightX.toFloat(), row1Top.toFloat(), (rightX + panelW).toFloat(), (row1Top + panelH).toFloat())
        canvas.drawBitmap(beforeFull, stageSrcRect, beforeStageDst, bitmapPaint)
        canvas.drawBitmap(afterFull, stageSrcRect, afterStageDst, bitmapPaint)
        canvas.drawRect(beforeStageDst, borderPaint)
        canvas.drawRect(afterStageDst, borderPaint)

        val row2LabelY = row1Top + panelH + pad + 36f
        val row2Top = row1Top + panelH + pad + subLabelH
        canvas.drawText("BEFORE · 3x Local Zoom (Flat Edge & Unpolished Baseline)", leftX.toFloat(), row2LabelY, labelPaint)
        canvas.drawText("AFTER · 3x Local Zoom (0.6dp Ivory->Charcoal Bevel & Soft Shadow)", rightX.toFloat(), row2LabelY, labelPaint)

        val zoomSrcRect = Rect(zoomCropLeft, zoomCropTop, zoomCropLeft + zoomCropW, zoomCropTop + zoomCropH)
        val beforeZoomDst = RectF(leftX.toFloat(), row2Top.toFloat(), (leftX + zoomDisplayW).toFloat(), (row2Top + zoomDisplayH).toFloat())
        val afterZoomDst = RectF(rightX.toFloat(), row2Top.toFloat(), (rightX + zoomDisplayW).toFloat(), (row2Top + zoomDisplayH).toFloat())
        canvas.drawBitmap(beforeFull, zoomSrcRect, beforeZoomDst, bitmapPaint)
        canvas.drawBitmap(afterFull, zoomSrcRect, afterZoomDst, bitmapPaint)
        canvas.drawRect(beforeZoomDst, borderPaint)
        canvas.drawRect(afterZoomDst, borderPaint)

        return out
    }

    companion object {
        const val CAPTURE_SCREENSHOTS_DIR_PROPERTY: String = "captureScreenshotsDir"
    }
}
