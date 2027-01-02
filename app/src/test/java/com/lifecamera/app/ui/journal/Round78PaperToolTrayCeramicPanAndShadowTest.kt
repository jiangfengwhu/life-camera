package com.lifecamera.app.ui.journal

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Rect as AndroidRect
import android.graphics.Typeface
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.ui.accessibility.ReducedMotionAdaptationSpec
import com.lifecamera.app.ui.layout.SafeAreaInsetsDp
import com.lifecamera.app.ui.theme.LifeCameraTheme
import org.junit.After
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
import java.io.FileOutputStream
import kotlin.math.min

/**
 * Round 78 手账画具托盘（[PaperToolTray]）陶瓷凹槽颜料皿、画具上浮物理投影联动、
 * 托盘顶光微倒角与胶囊轻接触微影自动化单测与实渲对比套件：
 * 1. 验证 [PaperToolTrayMaterialSpec] 全部常量及 [PaperToolTrayMaterialSpec.computeBrushShadow]
 *    单调性与边界钳位（负值 / 0 / 中值 / 10 / 超上限 / NaN / ±Infinity）；
 * 2. 静态源码守卫：确认零新增 Compose 绘制画布（基线 `<= 8`）、零禁用渐隐转场、
 *    全仓 PBR 资产 `< 1.5 MB`，且未破坏 R68 零重组与减弱动效契约；
 * 3. 动态零重组回归：画具上浮物理投影在 60fps 20 帧弹簧推进期间通过 `drawWithCache` 延迟读值，
 *    保持宿主、托盘及子控件严格零额外重组；
 * 4. Robolectric Native Graphics 实渲并用纯 Android `Bitmap`/`Canvas` 拼合 Before/After 整盘与 2.5x 微距对比图。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w360dp-h360dp-480dpi",
    application = Application::class,
)
class Round78PaperToolTrayCeramicPanAndShadowTest {

    @get:Rule
    val composeRule = createComposeRule()

    @After
    fun tearDown() {
        paperToolTrayRecompProbe = null
    }

    private fun resolveRepoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            if (File(dir, "app/src/main/java/com/lifecamera/app/ui/journal/PaperToolTray.kt").isFile) {
                return dir
            }
            dir = dir.parentFile ?: return dir
        }
        return File(".").absoluteFile
    }

    @Test
    fun materialSpecConstantsAndBrushShadowInterpolationRespectClampingAndMonotonicity() {
        // 1. 校验陶瓷凹槽颜料皿常量
        assertEquals(0xFFFFFFFFL, PaperToolTrayMaterialSpec.CERAMIC_GLAZE_HIGHLIGHT_COLOR_ARGB)
        assertEquals(0.24f, PaperToolTrayMaterialSpec.CERAMIC_GLAZE_HIGHLIGHT_ALPHA, 1e-6f)
        assertEquals(-0.18f, PaperToolTrayMaterialSpec.CERAMIC_GLAZE_CENTER_OFFSET_X_FRACTION, 1e-6f)
        assertEquals(-0.22f, PaperToolTrayMaterialSpec.CERAMIC_GLAZE_CENTER_OFFSET_Y_FRACTION, 1e-6f)

        assertEquals(0.85f, PaperToolTrayMaterialSpec.CERAMIC_WELL_STROKE_WIDTH_DP, 1e-6f)
        assertEquals(0xFF2C1E12L, PaperToolTrayMaterialSpec.CERAMIC_WELL_TOP_LEFT_SHADOW_ARGB)
        assertEquals(0.20f, PaperToolTrayMaterialSpec.CERAMIC_WELL_TOP_LEFT_SHADOW_ALPHA, 1e-6f)
        assertEquals(0xFFFFFDF8L, PaperToolTrayMaterialSpec.CERAMIC_WELL_BOTTOM_RIGHT_HIGHLIGHT_ARGB)
        assertEquals(0.28f, PaperToolTrayMaterialSpec.CERAMIC_WELL_BOTTOM_RIGHT_HIGHLIGHT_ALPHA, 1e-6f)

        assertEquals(0.8f, PaperToolTrayMaterialSpec.SWATCH_SELECTED_CONTACT_SHADOW_HEIGHT_DP, 1e-6f)
        assertEquals(0xFF2B1C0EL, PaperToolTrayMaterialSpec.SWATCH_SELECTED_CONTACT_SHADOW_ARGB)
        assertEquals(0.20f, PaperToolTrayMaterialSpec.SWATCH_SELECTED_CONTACT_SHADOW_ALPHA, 1e-6f)

        assertEquals(0xFFE4C178L, PaperToolTrayMaterialSpec.PHOTO_ADAPTIVE_CHAMPAGNE_GOLD_TOP_ARGB)
        assertEquals(0xFFB58635L, PaperToolTrayMaterialSpec.PHOTO_ADAPTIVE_CHAMPAGNE_GOLD_BOTTOM_ARGB)

        // 2. 校验画具上浮接触影及托盘顶光/胶囊接触影常量
        assertEquals(0f, PaperToolTrayMaterialSpec.MIN_LIFT_DP, 1e-6f)
        assertEquals(10f, PaperToolTrayMaterialSpec.MAX_LIFT_DP, 1e-6f)
        assertEquals(0xFF2B1C0EL, PaperToolTrayMaterialSpec.BRUSH_SHADOW_COLOR_ARGB)
        assertEquals(0.18f, PaperToolTrayMaterialSpec.BRUSH_SHADOW_REST_ALPHA, 1e-6f)
        assertEquals(0.08f, PaperToolTrayMaterialSpec.BRUSH_SHADOW_LIFTED_ALPHA, 1e-6f)
        assertEquals(0.56f, PaperToolTrayMaterialSpec.BRUSH_SHADOW_REST_WIDTH_FRACTION, 1e-6f)
        assertEquals(0.76f, PaperToolTrayMaterialSpec.BRUSH_SHADOW_LIFTED_WIDTH_FRACTION, 1e-6f)
        assertEquals(3.2f, PaperToolTrayMaterialSpec.BRUSH_SHADOW_REST_HEIGHT_DP, 1e-6f)
        assertEquals(4.6f, PaperToolTrayMaterialSpec.BRUSH_SHADOW_LIFTED_HEIGHT_DP, 1e-6f)

        assertEquals(0.8f, PaperToolTrayMaterialSpec.TRAY_TOP_RIM_HIGHLIGHT_WIDTH_DP, 1e-6f)
        assertEquals(0xFFFFFDF8L, PaperToolTrayMaterialSpec.TRAY_TOP_RIM_HIGHLIGHT_ARGB)
        assertEquals(0.55f, PaperToolTrayMaterialSpec.TRAY_TOP_RIM_HIGHLIGHT_ALPHA, 1e-6f)

        assertEquals(0.7f, PaperToolTrayMaterialSpec.CAPSULE_CONTACT_SHADOW_HEIGHT_DP, 1e-6f)
        assertEquals(0xFF2B1C0EL, PaperToolTrayMaterialSpec.CAPSULE_CONTACT_SHADOW_ARGB)
        assertEquals(0.12f, PaperToolTrayMaterialSpec.CAPSULE_CONTACT_SHADOW_ALPHA, 1e-6f)

        // 3. 端点与中值校验
        val rest = PaperToolTrayMaterialSpec.computeBrushShadow(0f)
        assertEquals(0.18f, rest.alpha, 1e-6f)
        assertEquals(0.56f, rest.widthFraction, 1e-6f)
        assertEquals(3.2f, rest.heightDp, 1e-6f)

        val mid = PaperToolTrayMaterialSpec.computeBrushShadow(5f)
        assertEquals(0.13f, mid.alpha, 1e-6f)
        assertEquals(0.66f, mid.widthFraction, 1e-6f)
        assertEquals(3.9f, mid.heightDp, 1e-6f)

        val lifted = PaperToolTrayMaterialSpec.computeBrushShadow(10f)
        assertEquals(0.08f, lifted.alpha, 1e-6f)
        assertEquals(0.76f, lifted.widthFraction, 1e-6f)
        assertEquals(4.6f, lifted.heightDp, 1e-6f)

        // 4. 异常与越界钳位（负值 / NaN / ±Infinity / 超上限）
        assertEquals(rest, PaperToolTrayMaterialSpec.computeBrushShadow(-3.5f))
        assertEquals(rest, PaperToolTrayMaterialSpec.computeBrushShadow(Float.NEGATIVE_INFINITY))
        assertEquals(rest, PaperToolTrayMaterialSpec.computeBrushShadow(Float.NaN))
        assertEquals(lifted, PaperToolTrayMaterialSpec.computeBrushShadow(14.2f))
        assertEquals(lifted, PaperToolTrayMaterialSpec.computeBrushShadow(Float.POSITIVE_INFINITY))

        // 5. 严格单调性验证：lift 增大时 alpha 严格递减，widthFraction 与 heightDp 严格递增
        var prev = PaperToolTrayMaterialSpec.computeBrushShadow(0f)
        for (step in 1..20) {
            val lift = step * 0.5f
            val curr = PaperToolTrayMaterialSpec.computeBrushShadow(lift)
            assertTrue("lift=$lift 时 alpha 须严格递减", curr.alpha < prev.alpha)
            assertTrue("lift=$lift 时 widthFraction 须严格递增", curr.widthFraction > prev.widthFraction)
            assertTrue("lift=$lift 时 heightDp 须严格递增", curr.heightDp > prev.heightDp)
            prev = curr
        }
    }

    @Test
    fun paperToolTraySourceGuardsCanvasBudgetZeroRecompAndPbrLimit() {
        val repoRoot = resolveRepoRoot()
        val trayFile = File(
            repoRoot,
            "app/src/main/java/com/lifecamera/app/ui/journal/PaperToolTray.kt",
        )
        assertTrue("PaperToolTray.kt 须存在", trayFile.isFile)
        val source = trayFile.readText()

        // 1. 零新增 Compose Canvas(（基线 <= 8）
        val composeCanvasRegex = Regex("""(?<![A-Za-z0-9_])Can""" + """vas\s*\(""")
        val canvasCount = composeCanvasRegex.findAll(source).count()
        assertTrue(
            "PaperToolTray.kt 不得新增 Compose 绘制画布（基线 8 处，实测 $canvasCount 处）",
            canvasCount <= 8,
        )

        // 2. 零禁用淡入淡出转场
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        assertFalse("禁止使用淡入转场", source.contains(forbiddenFadeIn))
        assertFalse("禁止使用淡出转场", source.contains(forbiddenFadeOut))
        assertFalse("禁止使用交叉淡变转场", source.contains(forbiddenCrossfade))

        // 3. 保留 R68 零重组与减弱动效契约，画具投影使用 drawWithCache + onDrawBehind 延迟读值
        assertFalse("不得出现组合期委托 by animateFloatAsState", source.contains("by animateFloatAsState"))
        assertTrue("须保留 paperToolTrayRecompProbe 探针", source.contains("paperToolTrayRecompProbe"))
        assertTrue("须保留 ReducedMotionAdaptationSpec.resolveMotionPolicy", source.contains("ReducedMotionAdaptationSpec.resolveMotionPolicy"))
        assertTrue("须在 drawWithCache 内使用 computeBrushShadow(animatedLiftDpState.value)", source.contains("PaperToolTrayMaterialSpec.computeBrushShadow(animatedLiftDpState.value)"))
        assertTrue("须采用 drawWithCache 零重组绘制", source.contains("drawWithCache"))
        assertTrue("须采用 onDrawBehind 绘制接触微影", source.contains("onDrawBehind"))

        // 4. 0 KB 新增 PBR（全仓 pbr_*.webp < 1.5 MB）
        val drawableDir = File(repoRoot, "app/src/main/res/drawable-nodpi")
        val pbrBytes = drawableDir
            .listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() }
            ?: 0L
        assertTrue(
            "全仓 PBR 资产总包体 (${pbrBytes / 1024} KB) 须严格 < 1.5 MB",
            pbrBytes in 1L until 1_500_000L,
        )
    }

    @Test
    fun brushShadowLinkagePreservesSixtyFpsZeroRecompositionContract() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val tactile = TactileEngine(appContext)
        val normalPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(1.0f)

        var uiState by mutableStateOf(
            PaperJournalUiState(
                activeTool = PaperBrushTool.FOUNTAIN_PEN,
                selectedInkIndex = 3,
                isTrayExpanded = true,
                isStickerPickerOpen = false,
                strokeWeightPreset = PaperStrokeWeightPreset.MEDIUM,
                photoAdaptiveColors = listOf(0xFF3E6B89L, 0xFFD2875AL, 0xFF6B8E5EL),
            ),
        )

        var hostRecomp = 0
        var trayRecomp = 0
        var swatchRecomp = 0
        var weightRecomp = 0
        var brushRecomp = 0
        paperToolTrayRecompProbe = { tag ->
            when {
                tag == "tray" -> trayRecomp++
                tag.startsWith("swatch:") -> swatchRecomp++
                tag.startsWith("weight:") -> weightRecomp++
                tag.startsWith("brush:") -> brushRecomp++
            }
        }

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            LifeCameraTheme {
                SideEffect { hostRecomp++ }
                PaperToolTray(
                    uiState = uiState,
                    canUndo = true,
                    canRedo = false,
                    hasStrokes = true,
                    tactile = tactile,
                    onSelectTool = { uiState = uiState.selectTool(it) },
                    onSelectInk = { uiState = uiState.selectInk(it) },
                    onUndo = {},
                    onRedo = {},
                    onClearAll = {},
                    onCollapseTray = {},
                    onSelectStrokeWeight = { uiState = uiState.selectStrokeWeight(it) },
                    motionPolicy = normalPolicy,
                )
            }
        }
        composeRule.mainClock.advanceTimeByFrame()

        composeRule.runOnUiThread {
            uiState = uiState
                .selectTool(PaperBrushTool.WATERCOLOR)
                .selectInk(1)
                .selectStrokeWeight(PaperStrokeWeightPreset.BOLD)
        }
        composeRule.mainClock.advanceTimeByFrame()

        val hostBase = hostRecomp
        val trayBase = trayRecomp
        val swatchBase = swatchRecomp
        val weightBase = weightRecomp
        val brushBase = brushRecomp

        repeat(20) {
            composeRule.mainClock.advanceTimeBy(16L)
        }

        assertEquals("画具上浮阴影联动 60fps 推进期间宿主不得额外重组", hostBase, hostRecomp)
        assertEquals("画具上浮阴影联动 60fps 推进期间托盘不得额外重组", trayBase, trayRecomp)
        assertEquals("画具上浮阴影联动 60fps 推进期间陶瓷颜料皿不得额外重组", swatchBase, swatchRecomp)
        assertEquals("画具上浮阴影联动 60fps 推进期间笔触胶囊不得额外重组", weightBase, weightRecomp)
        assertEquals("画具上浮阴影联动 60fps 推进期间画具项不得额外重组", brushBase, brushRecomp)
    }

    @Test
    fun renderAfterAndStitchBeforeAfterComparisonScreenshots() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val tactile = TactileEngine(appContext)
        val reducedPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        val layoutSpec = PaperJournalLayoutSafeAreaSpec.computeJournalSafeAreaLayout(
            viewportWidthDp = 360f,
            viewportHeightDp = 780f,
            safeArea = SafeAreaInsetsDp(topDp = 24f, bottomDp = 16f, startDp = 0f, endDp = 0f),
        )
        val uiState = PaperJournalUiState(
            activeTool = PaperBrushTool.FOUNTAIN_PEN,
            selectedInkIndex = 3,
            isTrayExpanded = true,
            isStickerPickerOpen = false,
            strokeWeightPreset = PaperStrokeWeightPreset.MEDIUM,
            photoAdaptiveColors = listOf(0xFF3E6B89L, 0xFFD2875AL, 0xFF6B8E5EL),
        )

        composeRule.setContent {
            LifeCameraTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF1F1B17))
                        .padding(horizontal = 12.dp, vertical = 14.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    PaperToolTray(
                        uiState = uiState,
                        canUndo = true,
                        canRedo = false,
                        hasStrokes = true,
                        tactile = tactile,
                        onSelectTool = {},
                        onSelectInk = {},
                        onUndo = {},
                        onRedo = {},
                        onClearAll = {},
                        onCollapseTray = {},
                        layoutSpec = layoutSpec,
                        undoDepth = 3,
                        redoDepth = 0,
                        motionPolicy = reducedPolicy,
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val afterBmp = runCatching { composeRule.onRoot().captureToImage().asAndroidBitmap() }
            .getOrElse {
                val androidRule = composeRule as AndroidComposeTestRule<*, *>
                val decor = androidRule.activity.window.decorView
                Bitmap.createBitmap(
                    decor.width.coerceAtLeast(1),
                    decor.height.coerceAtLeast(1),
                    Bitmap.Config.ARGB_8888,
                ).also { b -> decor.draw(AndroidCanvas(b)) }
            }
        assertTrue("After 实渲图尺寸须有效", afterBmp.width >= 900 && afterBmp.height >= 900)

        val outDirPath = System.getProperty(CAPTURE_DIR_PROPERTY)?.trim().orEmpty()
        if (outDirPath.isNotEmpty()) {
            val outDir = File(outDirPath).apply { mkdirs() }
            saveBitmap(afterBmp, File(outDir, "r78_after_full.png"))

            val beforeFile = listOf(
                File(outDir, "r78_before_full.png"),
                File("/tmp/r78_before/r78_before_full.png"),
            ).firstOrNull { it.isFile }

            if (beforeFile != null) {
                val beforeBmp = BitmapFactory.decodeFile(beforeFile.absolutePath)
                if (beforeBmp != null) {
                    val fullCompare = stitchFullBeforeAfter(beforeBmp, afterBmp)
                    val fullOut = File(outDir, "r78_paper_tool_tray_full_before_after.png")
                    saveBitmap(fullCompare, fullOut)
                    fullCompare.recycle()

                    val closeupCompare = stitchCloseupBeforeAfter(beforeBmp, afterBmp)
                    val closeupOut = File(outDir, "r78_ceramic_pan_and_brush_shadow_2x_closeup.png")
                    saveBitmap(closeupCompare, closeupOut)
                    closeupCompare.recycle()

                    beforeBmp.recycle()
                    assertTrue("须生成整盘 Before/After 对比图", fullOut.isFile && fullOut.length() > 0L)
                    assertTrue("须生成 2.5x 局部微距对比图", closeupOut.isFile && closeupOut.length() > 0L)
                }
            }
        }
        afterBmp.recycle()
    }

    private fun stitchFullBeforeAfter(beforeBmp: Bitmap, afterBmp: Bitmap): Bitmap {
        val w = min(beforeBmp.width, afterBmp.width)
        val h = min(beforeBmp.height, afterBmp.height)
        val srcRect = AndroidRect(0, (h * 0.16f).toInt(), w, h)
        val panelW = srcRect.width()
        val panelH = srcRect.height()

        val pad = 36
        val gap = 36
        val headerH = 88
        val totalW = pad * 2 + panelW * 2 + gap
        val totalH = pad * 2 + headerH + panelH

        val out = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(out)
        canvas.drawColor(AndroidColor.rgb(24, 21, 18))

        val beforeTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(242, 236, 226)
            textSize = 40f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val afterTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(228, 126, 86)
            textSize = 40f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        val leftX = pad
        val rightX = pad + panelW + gap
        val topY = pad + headerH

        canvas.drawText("BEFORE (Round 68 Baseline)", leftX + panelW * 0.5f, pad + 56f, beforeTitlePaint)
        canvas.drawText("AFTER (Round 78 Ceramic Pan & Brush Shadow)", rightX + panelW * 0.5f, pad + 56f, afterTitlePaint)

        canvas.drawBitmap(beforeBmp, srcRect, AndroidRect(leftX, topY, leftX + panelW, topY + panelH), bmpPaint)
        canvas.drawBitmap(afterBmp, srcRect, AndroidRect(rightX, topY, rightX + panelW, topY + panelH), bmpPaint)
        return out
    }

    private fun stitchCloseupBeforeAfter(beforeBmp: Bitmap, afterBmp: Bitmap): Bitmap {
        val w = min(beforeBmp.width, afterBmp.width)
        val h = min(beforeBmp.height, afterBmp.height)

        // 上排：12 色陶瓷颜料皿（照片自适应香槟金环 + 选中态陶土红环与接触微影 + 未选中态陶瓷凹槽）
        val swatchRect = AndroidRect(
            (w * 0.34f).toInt(),
            (h * 0.37f).toInt(),
            (w * 0.76f).toInt(),
            (h * 0.50f).toInt(),
        )
        // 下排：画具选中上浮 10dp（钢笔：扩散变浅接触影）vs 静止落槽 0dp（马克笔：紧实深色接触影）
        val brushRect = AndroidRect(
            (w * 0.05f).toInt(),
            (h * 0.69f).toInt(),
            (w * 0.43f).toInt(),
            (h * 0.92f).toInt(),
        )

        val scale = 2.5f
        val swatchW = (swatchRect.width() * scale).toInt()
        val swatchH = (swatchRect.height() * scale).toInt()
        val brushW = (brushRect.width() * scale).toInt()
        val brushH = (brushRect.height() * scale).toInt()

        val colW = maxOf(swatchW, brushW)
        val pad = 36
        val gap = 36
        val headerH = 82
        val rowLabelH = 54
        val rowGap = 32

        val totalW = pad * 2 + colW * 2 + gap
        val totalH = pad * 2 + headerH + rowLabelH + swatchH + rowGap + rowLabelH + brushH

        val out = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(out)
        canvas.drawColor(AndroidColor.rgb(24, 21, 18))

        val colBeforePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(242, 236, 226)
            textSize = 38f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val colAfterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(228, 126, 86)
            textSize = 38f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val rowLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(206, 198, 186)
            textSize = 28f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textAlign = Paint.Align.LEFT
        }
        val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        val leftX = pad
        val rightX = pad + colW + gap
        canvas.drawText("BEFORE (2.5x Closeup)", leftX + colW * 0.5f, pad + 52f, colBeforePaint)
        canvas.drawText("AFTER · Round 78 (2.5x Closeup)", rightX + colW * 0.5f, pad + 52f, colAfterPaint)

        var y = pad + headerH

        // Row 1: Ceramic Paint Pans (2.5x)
        canvas.drawText(
            "1. Ceramic Paint Pan: Photo-Adaptive Champagne Gold Ring · Selected Contact Shadow · Unselected Glaze & Recessed Well (2.5x)",
            pad.toFloat(),
            y + 36f,
            rowLabelPaint,
        )
        y += rowLabelH
        val swatchOffsetX = (colW - swatchW) / 2
        canvas.drawBitmap(
            beforeBmp,
            swatchRect,
            AndroidRect(leftX + swatchOffsetX, y, leftX + swatchOffsetX + swatchW, y + swatchH),
            bmpPaint,
        )
        canvas.drawBitmap(
            afterBmp,
            swatchRect,
            AndroidRect(rightX + swatchOffsetX, y, rightX + swatchOffsetX + swatchW, y + swatchH),
            bmpPaint,
        )
        y += swatchH + rowGap

        // Row 2: Brush Lift 10dp vs Resting 0dp Contact Shadow (2.5x)
        canvas.drawText(
            "2. Brush Lift Contact Shadow: Lifted 10dp (Diffused alpha 0.08, width 0.76x) vs Resting 0dp (Tight alpha 0.18, width 0.56x) (2.5x)",
            pad.toFloat(),
            y + 36f,
            rowLabelPaint,
        )
        y += rowLabelH
        val brushOffsetX = (colW - brushW) / 2
        canvas.drawBitmap(
            beforeBmp,
            brushRect,
            AndroidRect(leftX + brushOffsetX, y, leftX + brushOffsetX + brushW, y + brushH),
            bmpPaint,
        )
        canvas.drawBitmap(
            afterBmp,
            brushRect,
            AndroidRect(rightX + brushOffsetX, y, rightX + brushOffsetX + brushW, y + brushH),
            bmpPaint,
        )

        return out
    }

    private fun saveBitmap(bmp: Bitmap, outFile: File) {
        FileOutputStream(outFile).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 96, out)
        }
    }

    companion object {
        private const val CAPTURE_DIR_PROPERTY = "captureScreenshotsDir"
    }
}
