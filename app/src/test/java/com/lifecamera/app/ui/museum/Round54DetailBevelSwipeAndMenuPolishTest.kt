package com.lifecamera.app.ui.museum

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.ui.accessibility.ReducedMotionAdaptationSpec
import com.lifecamera.app.ui.detail.ShareCardStyle
import com.lifecamera.app.ui.detail.VoicePostcardVideoSpec
import com.lifecamera.app.ui.detail.VoiceVideoExportPhase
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
import kotlin.math.abs

/**
 * Round 54 详情页四重终极精雕 + 1080p 窄屏胶囊零截断自动化单测套件：
 * 1. 验证 360dp 窄屏（`w360dp-h780dp-480dpi`）下 `ShareCardPreviewOverlay` 留声短片完成态微胶囊
 *    （非紧凑 2 模块行 `"✓ 已存 · 分享"` 与紧凑 3 模块行 `"✓ 分享"`）严格 `lineCount == 1`、`hasVisualOverflow == false`、`isLineEllipsized(0) == false`；
 * 2. 验证纯 Kotlin 晒图卡左右切肤阻尼跟手位移与 3D 侧倾角计算函数的边界安全性、单调性、对称性与 `±26.dp / ±4.5°` 封顶；
 * 3. 验证详情页正面 350gsm 压裱内槽微影、语音微标阳极氧化倒角、晒图卡阻尼跟手与降动效瞬切、暖棉纸更多菜单排版与分隔线源码契约；
 * 4. 验证全局工程红线（零 Compose `Canvas(`、零 `fadeIn`/`fadeOut`/`Crossfade`、PBR 资产总体积 `< 1.5 MB`）。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w360dp-h780dp-480dpi",
    application = Application::class,
)
class Round54DetailBevelSwipeAndMenuPolishTest {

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

    private fun buildSampleShareCardBitmap(): Bitmap {
        val w = 540
        val h = 720
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(bmp)
        canvas.drawColor(AndroidColor.rgb(246, 239, 228))
        val photoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                40f,
                0f,
                520f,
                intArrayOf(
                    AndroidColor.rgb(231, 182, 138),
                    AndroidColor.rgb(107, 141, 168),
                    AndroidColor.rgb(47, 62, 78),
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(36f, 40f, w - 36f, 520f, photoPaint)
        return bmp
    }

    @Test
    fun savedVoiceVideoCapsuleHasZeroOverflowAndZeroEllipsisOn360dpNarrowScreenNonCompactRow() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val tactile = TactileEngine(appContext)
        val sampleBitmap = buildSampleShareCardBitmap()
        var capturedLayout: TextLayoutResult? = null
        try {
            assertEquals(
                "✓ 已存 · 分享",
                VoicePostcardVideoSpec.formatVideoActionLabel(
                    phase = VoiceVideoExportPhase.SAVED,
                    progressFraction = 1f,
                    compactThreeWayRow = false,
                ),
            )
            composeRule.setContent {
                LifeCameraTheme {
                    ShareCardPreviewOverlayForTest(
                        previewBitmap = sampleBitmap,
                        selectedStyle = ShareCardStyle.WARM_COTTON,
                        story = "",
                        location = "青岛 · 八大关",
                        hasVoiceMemo = true,
                        voiceVideoExportPhase = VoiceVideoExportPhase.SAVED,
                        voiceVideoExportProgress = 1f,
                        tactile = tactile,
                        onVoiceVideoLabelTextLayout = { capturedLayout = it },
                    )
                }
            }
            composeRule.waitForIdle()
            val layout = capturedLayout
            assertNotNull("非紧凑 2 模块行完成态微胶囊须完成 Text 布局测量", layout)
            assertEquals("360dp 窄屏非紧凑行「✓ 已存 · 分享」须严格单行", 1, layout!!.lineCount)
            assertFalse("360dp 窄屏非紧凑行「✓ 已存 · 分享」不得发生视觉溢出", layout.hasVisualOverflow)
            assertFalse("360dp 窄屏非紧凑行「✓ 已存 · 分享」不得出现省略号", layout.isLineEllipsized(0))
        } finally {
            if (!sampleBitmap.isRecycled) sampleBitmap.recycle()
        }
    }

    @Test
    fun savedVoiceVideoCapsuleHasZeroOverflowAndZeroEllipsisOn360dpNarrowScreenCompactRow() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val tactile = TactileEngine(appContext)
        val sampleBitmap = buildSampleShareCardBitmap()
        var capturedLayout: TextLayoutResult? = null
        try {
            assertEquals(
                "✓ 分享",
                VoicePostcardVideoSpec.formatVideoActionLabel(
                    phase = VoiceVideoExportPhase.SAVED,
                    progressFraction = 1f,
                    compactThreeWayRow = true,
                ),
            )
            composeRule.setContent {
                LifeCameraTheme {
                    ShareCardPreviewOverlayForTest(
                        previewBitmap = sampleBitmap,
                        selectedStyle = ShareCardStyle.DARKROOM_VINYL,
                        story = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛。",
                        location = "青岛 · 八大关",
                        hasVoiceMemo = true,
                        voiceVideoExportPhase = VoiceVideoExportPhase.SAVED,
                        voiceVideoExportProgress = 1f,
                        tactile = tactile,
                        onVoiceVideoLabelTextLayout = { capturedLayout = it },
                    )
                }
            }
            composeRule.waitForIdle()
            val layout = capturedLayout
            assertNotNull("紧凑 3 模块行完成态微胶囊须完成 Text 布局测量", layout)
            assertEquals("360dp 窄屏紧凑 3 模块行「✓ 分享」须严格单行", 1, layout!!.lineCount)
            assertFalse("360dp 窄屏紧凑 3 模块行「✓ 分享」不得发生视觉溢出", layout.hasVisualOverflow)
            assertFalse("360dp 窄屏紧凑 3 模块行「✓ 分享」不得出现省略号", layout.isLineEllipsized(0))
        } finally {
            if (!sampleBitmap.isRecycled) sampleBitmap.recycle()
        }
    }

    @Test
    fun sharePreviewHorizontalDampingAnd3dTiltMathContract() {
        val maxOffsetPx = 78f // 26.dp @ 3x
        val dampingScalePx = 252f // 84.dp @ 3x

        // 1. 零点与异常输入安全归零
        assertEquals(0f, computeSharePreviewHorizontalDampedOffsetPx(0f, maxOffsetPx, dampingScalePx), 0.0001f)
        assertEquals(0f, computeSharePreviewHorizontalDampedOffsetPx(Float.NaN, maxOffsetPx, dampingScalePx), 0.0001f)
        assertEquals(0f, computeSharePreviewHorizontalDampedOffsetPx(Float.POSITIVE_INFINITY, maxOffsetPx, dampingScalePx), 0.0001f)
        assertEquals(0f, computeSharePreviewHorizontalDampedOffsetPx(100f, 0f, dampingScalePx), 0.0001f)
        assertEquals(0f, computeSharePreviewHorizontalDampedOffsetPx(100f, maxOffsetPx, -10f), 0.0001f)

        assertEquals(0f, computeSharePreviewHorizontalTiltDeg(0f, maxOffsetPx), 0.0001f)
        assertEquals(0f, computeSharePreviewHorizontalTiltDeg(Float.NaN, maxOffsetPx), 0.0001f)
        assertEquals(0f, computeSharePreviewHorizontalTiltDeg(20f, 0f), 0.0001f)
        assertEquals(0f, computeSharePreviewHorizontalTiltDeg(20f, maxOffsetPx, -2f), 0.0001f)

        // 2. 奇对称与单调递增 + 渐近封顶 ±26.dp
        val samples = listOf(20f, 80f, 168f, 360f, 1200f)
        var prevOffset = 0f
        var prevTilt = 0f
        for (drag in samples) {
            val posOffset = computeSharePreviewHorizontalDampedOffsetPx(drag, maxOffsetPx, dampingScalePx)
            val negOffset = computeSharePreviewHorizontalDampedOffsetPx(-drag, maxOffsetPx, dampingScalePx)
            assertEquals("阻尼水平位移须关于原点严格奇对称", -posOffset, negOffset, 0.0001f)
            assertTrue("正向拖动位移须严格单调递增且封顶于 maxOffsetPx", posOffset > prevOffset && posOffset <= maxOffsetPx)

            val posTilt = computeSharePreviewHorizontalTiltDeg(posOffset, maxOffsetPx)
            val negTilt = computeSharePreviewHorizontalTiltDeg(negOffset, maxOffsetPx)
            assertEquals("3D 侧倾角须关于原点严格奇对称", -posTilt, negTilt, 0.0001f)
            assertTrue(
                "3D 侧倾角须单调递增且严格封顶于 ±4.5°",
                posTilt > prevTilt && posTilt <= SHARE_PREVIEW_HORIZONTAL_MAX_TILT_DEG,
            )
            prevOffset = posOffset
            prevTilt = posTilt
        }

        // 3. 极大幅度拖拽渐近贴近 ±maxOffsetPx 与 ±4.5° 且绝不越界
        val extremeOffset = computeSharePreviewHorizontalDampedOffsetPx(5000f, maxOffsetPx, dampingScalePx)
        assertTrue("极端右拖位移须渐近逼近 maxOffsetPx 且不越界", extremeOffset in (maxOffsetPx * 0.99f)..maxOffsetPx)
        val extremeTilt = computeSharePreviewHorizontalTiltDeg(extremeOffset, maxOffsetPx)
        assertTrue(
            "极端右拖侧倾角须逼近 4.5° 且不越界",
            extremeTilt in 4.45f..SHARE_PREVIEW_HORIZONTAL_MAX_TILT_DEG,
        )
        assertEquals(
            "输入超出 maxOffsetPx 时侧倾角仍须夹紧在 ±4.5°",
            SHARE_PREVIEW_HORIZONTAL_MAX_TILT_DEG,
            computeSharePreviewHorizontalTiltDeg(maxOffsetPx * 2f, maxOffsetPx),
            0.0001f,
        )
        assertEquals(
            -SHARE_PREVIEW_HORIZONTAL_MAX_TILT_DEG,
            computeSharePreviewHorizontalTiltDeg(-maxOffsetPx * 2f, maxOffsetPx),
            0.0001f,
        )
    }

    @Test
    fun matteMountBevelAnodizedBadgeSwipeTiltAndMenuPolishSourceContracts() {
        val repoRoot = resolveRepoRoot()
        val detailSrc = File(
            repoRoot,
            "app/src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
        ).readText()
        val exporterSrc = File(
            repoRoot,
            "app/src/main/java/com/lifecamera/app/ui/detail/VoicePostcardVideoExporter.kt",
        ).readText()

        // 1. 正面照片压裱内槽微影（drawWithCache / onDrawWithContent 零重组绘制）
        assertTrue(
            "正面照片容器须通过 drawWithCache + onDrawWithContent 绘制 1.dp 350gsm 压裱内槽微影",
            detailSrc.contains(".matteMountBevel()") &&
                detailSrc.contains("drawWithCache {") &&
                detailSrc.contains("val bevelPx = 1.dp.toPx()") &&
                detailSrc.contains("Color(0xFF2C1E12).copy(alpha = 0.18f)") &&
                detailSrc.contains("Color(0xFFFFFDF8).copy(alpha = 0.45f)") &&
                detailSrc.contains("onDrawWithContent {"),
        )

        // 2. 正面语音微标阳极氧化倒角（0.6.dp #FFFFFF@0.26f -> #000000@0.42f）+ 1.dp 轻接触影
        assertTrue(
            "正面语音微标须补齐 0.6.dp 深炭阳极氧化顶亮底暗倒角与 1.dp 轻接触影",
            detailSrc.contains("Color(0xFFFFFFFF).copy(alpha = 0.26f)") &&
                detailSrc.contains("Color(0xFF000000).copy(alpha = 0.42f)") &&
                detailSrc.contains("elevation = 1.dp") &&
                detailSrc.contains(".border(width = 0.6.dp, brush = anodizedBevelBrush, shape = capsuleShape)"),
        )

        // 3. 晒图预览 3:4 卡左右切肤阻尼跟手、3D 侧倾、56dp 阈值 TICK、spring(0.72f, 460f) 回弹与降动效 snapTo(0f)
        val overlayStart = detailSrc.indexOf("private fun ShareCardPreviewOverlay(")
        assertTrue("应存在 ShareCardPreviewOverlay 定义", overlayStart > 0)
        val overlaySrc = detailSrc.substring(overlayStart)
        assertTrue(
            "ShareCardPreviewOverlay 须持有 cardDragOffsetX 并通过 graphicsLayer 叠加 translationX/rotationY/cameraDistance",
            overlaySrc.contains("val cardDragOffsetX = remember { Animatable(0f) }") &&
                overlaySrc.contains("translationX = offsetX") &&
                overlaySrc.contains("rotationY = computeSharePreviewHorizontalTiltDeg(") &&
                overlaySrc.contains("cameraDistance = 14f * this.density"),
        )
        assertTrue(
            "左右切肤须具备阻尼计算、56dp 阈值 HapticCue.TICK、spring(0.72f, 460f) 回弹与降动效瞬切",
            overlaySrc.contains("computeSharePreviewHorizontalDampedOffsetPx(") &&
                overlaySrc.contains("tactile.haptic(HapticCue.TICK)") &&
                overlaySrc.contains("dampingRatio = 0.72f, stiffness = 460f") &&
                overlaySrc.contains("latestMotionPolicy.useInstantDeckSnap") &&
                overlaySrc.contains("cardDragOffsetX.snapTo(0f)"),
        )

        // 4. 留声短片微胶囊窄屏零截断尺寸与字距收口
        assertTrue(
            "留声短片微胶囊非紧凑行须调整为 minWidth=108.dp、horizontal=11.dp、完成态 letterSpacing=0.15.sp",
            overlaySrc.contains("minWidth = if (hasCompactThreeWayAuxRow) 82.dp else 108.dp") &&
                overlaySrc.contains("PaddingValues(horizontal = if (hasCompactThreeWayAuxRow) 10.dp else 11.dp)") &&
                overlaySrc.contains("letterSpacing = if (isSavedVideo) 0.15.sp else 0.25.sp"),
        )

        // 5. 更多暖棉纸下拉菜单排版与 0.5.dp 暖褐分隔线
        val menuStart = detailSrc.indexOf("DropdownMenu(")
        val menuEnd = detailSrc.indexOf("onDeleteRecord(activeRecord)", startIndex = menuStart)
        assertTrue("应存在暖棉纸 DropdownMenu 区块", menuStart > 0 && menuEnd > menuStart)
        val menuSlice = detailSrc.substring(menuStart, menuEnd)
        assertTrue(
            "更多菜单须统一 PlatformTextStyle(includeFontPadding = false)、letterSpacing = 0.4.sp 与 FontWeight.Medium",
            detailSrc.contains("val menuItemTextStyle = remember") &&
                menuSlice.contains("fontWeight = FontWeight.Medium") &&
                menuSlice.contains("letterSpacing = 0.4.sp") &&
                menuSlice.contains("style = menuItemTextStyle"),
        )
        assertTrue(
            "常规操作与底部高危删除项之间须存在 0.5.dp 暖褐分隔线（#D9CCBC @ 0.60f，左右缩进 14.dp）",
            menuSlice.contains(".padding(horizontal = 14.dp, vertical = 2.dp)") &&
                menuSlice.contains(".height(0.5.dp)") &&
                menuSlice.contains("Color(0xFFD9CCBC).copy(alpha = 0.60f)"),
        )

        // 6. 全局工程红线：零 Compose Canvas(、零 fadeIn/fadeOut/Crossfade、PBR < 1.5 MB
        val composeCanvasRegex = Regex("""(?<![A-Za-z0-9_])Canvas\s*\(""")
        for (src in listOf(detailSrc, exporterSrc)) {
            assertFalse("不得包含 Compose Canvas(", composeCanvasRegex.containsMatchIn(src))
            assertFalse("不得包含 fadeIn(", src.contains("fadeIn("))
            assertFalse("不得包含 fadeOut(", src.contains("fadeOut("))
            assertFalse("不得包含 Crossfade(", src.contains("Crossfade("))
        }
        val drawableDir = File(repoRoot, "app/src/main/res/drawable-nodpi")
        val pbrBytes = drawableDir.listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() } ?: 0L
        assertTrue("PBR 资产总体积须维持 < 1.5 MB（实测 ${pbrBytes / 1024} KB）", pbrBytes in 1L until 1_500_000L)
    }

    @Test
    fun captureSavedSharePreview360dpWhenRequested() {
        val captureDirRaw = System.getProperty(CAPTURE_SCREENSHOTS_DIR_PROPERTY)?.trim().orEmpty()
        assumeTrue(
            "未指定 -D$CAPTURE_SCREENSHOTS_DIR_PROPERTY，跳过 Round 54 窄屏对比图抓拍",
            captureDirRaw.isNotEmpty(),
        )
        val outDir = File(captureDirRaw).apply { mkdirs() }
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val tactile = TactileEngine(appContext)
        val sampleBitmap = buildSampleShareCardBitmap()
        try {
            composeRule.setContent {
                LifeCameraTheme {
                    ShareCardPreviewOverlayForTest(
                        previewBitmap = sampleBitmap,
                        selectedStyle = ShareCardStyle.WARM_COTTON,
                        story = "",
                        location = "青岛 · 八大关",
                        hasVoiceMemo = true,
                        voiceVideoExportPhase = VoiceVideoExportPhase.SAVED,
                        voiceVideoExportProgress = 1f,
                        tactile = tactile,
                        motionPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f),
                    )
                }
            }
            composeRule.waitForIdle()
            val androidRule = composeRule as? AndroidComposeTestRule<*, *>
            assertNotNull("应可获取 Activity 根视图用于抓拍", androidRule)
            val decorView = androidRule!!.activity.window.decorView
            val w = decorView.width.coerceAtLeast(1)
            val h = decorView.height.coerceAtLeast(1)
            val shot = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
                decorView.draw(AndroidCanvas(bmp))
            }
            FileOutputStream(File(outDir, "share_preview_saved_360dp.png")).use { stream ->
                shot.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
            shot.recycle()
        } finally {
            if (!sampleBitmap.isRecycled) sampleBitmap.recycle()
        }
    }

    companion object {
        const val CAPTURE_SCREENSHOTS_DIR_PROPERTY: String = "captureScreenshotsDir"
    }
}
