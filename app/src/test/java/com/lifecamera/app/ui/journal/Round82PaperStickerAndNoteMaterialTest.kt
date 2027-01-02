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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.lifecamera.app.ui.accessibility.ReducedMotionAdaptationSpec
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
import java.io.FileOutputStream
import kotlin.math.min

/**
 * Round 82 手账画布实体贴纸（火漆印章 / 和纸胶带 / 卡纸相角贴）与暖棉纸文字便签工业材质精雕自动化单测与对比图套件：
 * 1. 校验 [PaperStickerAndNoteMaterialSpec] 全部色值、偏移比例、渐变混合权重、线宽与边界钳位数学契约；
 * 2. 静态源码守卫：确认 `PaperJournalCanvasOverlay.kt` 零新增 Compose 绘制画布（基线 `<= 2`）、
 *    零禁用渐隐转场、完整保留 R63 手写体/排版与 R76 `paperRewindIndicatorRecompProbe` 零重组及减弱动效契约，且全仓 PBR `< 1.5 MB`；
 * 3. Robolectric Native Graphics 实渲并用纯 Android `Bitmap`/`Canvas` 拼合 2 张 Before/After 对比图。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w360dp-h480dp-480dpi",
    application = Application::class,
)
class Round82PaperStickerAndNoteMaterialTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun resolveRepoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            if (File(dir, "app/src/main/java/com/lifecamera/app/ui/journal/PaperJournalCanvasOverlay.kt").isFile) {
                return dir
            }
            dir = dir.parentFile ?: return dir
        }
        return File(".").absoluteFile
    }

    @Test
    fun materialSpecConstantsAndMathHelpersRespectClampingAndBounds() {
        // 1. 校验火漆印章 WAX_SEAL 常量
        assertEquals(0xFF2B1C0EL, PaperStickerAndNoteMaterialSpec.CONTACT_SHADOW_COLOR_ARGB)
        assertEquals(0.06f, PaperStickerAndNoteMaterialSpec.WAX_SEAL_SHADOW_OFFSET_Y_FRACTION, 1e-6f)
        assertEquals(0.24f, PaperStickerAndNoteMaterialSpec.WAX_SEAL_SHADOW_ALPHA, 1e-6f)
        assertEquals(-0.22f, PaperStickerAndNoteMaterialSpec.WAX_SEAL_HIGHLIGHT_OFFSET_X_FRACTION, 1e-6f)
        assertEquals(-0.24f, PaperStickerAndNoteMaterialSpec.WAX_SEAL_HIGHLIGHT_OFFSET_Y_FRACTION, 1e-6f)
        assertEquals(0xFFFFFFFFL, PaperStickerAndNoteMaterialSpec.WAX_SEAL_HIGHLIGHT_TARGET_ARGB)
        assertEquals(0.18f, PaperStickerAndNoteMaterialSpec.WAX_SEAL_HIGHLIGHT_BLEND_WEIGHT, 1e-6f)
        assertEquals(0xFF2B1C0EL, PaperStickerAndNoteMaterialSpec.WAX_SEAL_EDGE_DARKEN_TARGET_ARGB)
        assertEquals(0.26f, PaperStickerAndNoteMaterialSpec.WAX_SEAL_EDGE_DARKEN_BLEND_WEIGHT, 1e-6f)
        assertEquals(0xFF2B1C0EL, PaperStickerAndNoteMaterialSpec.WAX_SEAL_RECESSED_SHADOW_ARGB)
        assertEquals(0.30f, PaperStickerAndNoteMaterialSpec.WAX_SEAL_RECESSED_SHADOW_ALPHA, 1e-6f)
        assertEquals(0xFFFFFDF8L, PaperStickerAndNoteMaterialSpec.WAX_SEAL_LOWER_LIP_HIGHLIGHT_ARGB)
        assertEquals(0.30f, PaperStickerAndNoteMaterialSpec.WAX_SEAL_LOWER_LIP_HIGHLIGHT_ALPHA, 1e-6f)

        // 2. 校验和纸胶带 WASHI_TAPE_WARM 常量
        assertEquals(0.045f, PaperStickerAndNoteMaterialSpec.WASHI_TAPE_SHADOW_OFFSET_Y_FRACTION, 1e-6f)
        assertEquals(0.14f, PaperStickerAndNoteMaterialSpec.WASHI_TAPE_SHADOW_ALPHA, 1e-6f)
        assertEquals(0xFFFFFDF8L, PaperStickerAndNoteMaterialSpec.WASHI_TAPE_TOP_HIGHLIGHT_ARGB)
        assertEquals(0.12f, PaperStickerAndNoteMaterialSpec.WASHI_TAPE_TOP_HIGHLIGHT_BLEND_WEIGHT, 1e-6f)

        // 3. 校验相角贴 POLAROID_CORNER 常量
        assertEquals(0xFF2B1C0EL, PaperStickerAndNoteMaterialSpec.POLAROID_CORNER_CREASE_SHADOW_ARGB)
        assertEquals(0.26f, PaperStickerAndNoteMaterialSpec.POLAROID_CORNER_CREASE_SHADOW_ALPHA, 1e-6f)
        assertEquals(0.10f, PaperStickerAndNoteMaterialSpec.POLAROID_CORNER_TOP_LIGHT_BLEND_WEIGHT, 1e-6f)
        assertEquals(0.14f, PaperStickerAndNoteMaterialSpec.POLAROID_CORNER_EDGE_DARKEN_BLEND_WEIGHT, 1e-6f)
        assertEquals(0.6f, PaperStickerAndNoteMaterialSpec.POLAROID_CORNER_EDGE_HIGHLIGHT_WIDTH_DP, 1e-6f)
        assertEquals(0xFFFFFDF8L, PaperStickerAndNoteMaterialSpec.POLAROID_CORNER_EDGE_HIGHLIGHT_ARGB)
        assertEquals(0.36f, PaperStickerAndNoteMaterialSpec.POLAROID_CORNER_EDGE_HIGHLIGHT_ALPHA, 1e-6f)

        // 4. 校验浅棉纸便签与删除微钮常量
        assertEquals(0.6f, PaperStickerAndNoteMaterialSpec.COTTON_NOTE_BEVEL_WIDTH_DP, 1e-6f)
        assertEquals(0xFFFFFFFFL, PaperStickerAndNoteMaterialSpec.COTTON_NOTE_BEVEL_TOP_ARGB)
        assertEquals(0.65f, PaperStickerAndNoteMaterialSpec.COTTON_NOTE_BEVEL_TOP_ALPHA, 1e-6f)
        assertEquals(0xFF8C7863L, PaperStickerAndNoteMaterialSpec.COTTON_NOTE_BEVEL_BOTTOM_ARGB)
        assertEquals(0.28f, PaperStickerAndNoteMaterialSpec.COTTON_NOTE_BEVEL_BOTTOM_ALPHA, 1e-6f)
        assertEquals(1.0f, PaperStickerAndNoteMaterialSpec.COTTON_NOTE_CONTACT_SHADOW_HEIGHT_DP, 1e-6f)
        assertEquals(0xFF2B1C0EL, PaperStickerAndNoteMaterialSpec.COTTON_NOTE_CONTACT_SHADOW_ARGB)
        assertEquals(0.18f, PaperStickerAndNoteMaterialSpec.COTTON_NOTE_CONTACT_SHADOW_ALPHA, 1e-6f)

        assertEquals(0.8f, PaperStickerAndNoteMaterialSpec.DELETE_MICRO_BUTTON_SHADOW_OFFSET_Y_DP, 1e-6f)
        assertEquals(0xFF2B1C0EL, PaperStickerAndNoteMaterialSpec.DELETE_MICRO_BUTTON_SHADOW_ARGB)
        assertEquals(0.34f, PaperStickerAndNoteMaterialSpec.DELETE_MICRO_BUTTON_SHADOW_ALPHA, 1e-6f)

        // 5. 校验 clampFraction 边界与异常值钳位
        assertEquals(0f, PaperStickerAndNoteMaterialSpec.clampFraction(-0.5f), 1e-6f)
        assertEquals(0f, PaperStickerAndNoteMaterialSpec.clampFraction(Float.NaN), 1e-6f)
        assertEquals(0f, PaperStickerAndNoteMaterialSpec.clampFraction(Float.NEGATIVE_INFINITY), 1e-6f)
        assertEquals(0.42f, PaperStickerAndNoteMaterialSpec.clampFraction(0.42f), 1e-6f)
        assertEquals(1f, PaperStickerAndNoteMaterialSpec.clampFraction(1.8f), 1e-6f)
        assertEquals(1f, PaperStickerAndNoteMaterialSpec.clampFraction(Float.POSITIVE_INFINITY), 1e-6f)

        // 6. 校验 blendArgb 端点、保留 Alpha、钳位与单调提亮/压暗
        val baseWax = 0xD6B84336L
        assertEquals(baseWax, PaperStickerAndNoteMaterialSpec.blendArgb(baseWax, 0xFFFFFFFFL, 0f))
        assertEquals(baseWax, PaperStickerAndNoteMaterialSpec.blendArgb(baseWax, 0xFFFFFFFFL, Float.NaN))
        assertEquals(baseWax, PaperStickerAndNoteMaterialSpec.blendArgb(baseWax, 0xFFFFFFFFL, -2f))
        assertEquals(0xD6FFFFFFL, PaperStickerAndNoteMaterialSpec.blendArgb(baseWax, 0xFFFFFFFFL, 1f))
        assertEquals(0xD6FFFFFFL, PaperStickerAndNoteMaterialSpec.blendArgb(baseWax, 0xFFFFFFFFL, 5f))
        assertEquals(0xD6FFFFFFL, PaperStickerAndNoteMaterialSpec.blendArgb(baseWax, 0xFFFFFFFFL, Float.POSITIVE_INFINITY))

        val litWax = PaperStickerAndNoteMaterialSpec.blendArgb(
            0xFFB84336L,
            PaperStickerAndNoteMaterialSpec.WAX_SEAL_HIGHLIGHT_TARGET_ARGB,
            PaperStickerAndNoteMaterialSpec.WAX_SEAL_HIGHLIGHT_BLEND_WEIGHT,
        )
        val darkWax = PaperStickerAndNoteMaterialSpec.blendArgb(
            0xFFB84336L,
            PaperStickerAndNoteMaterialSpec.WAX_SEAL_EDGE_DARKEN_TARGET_ARGB,
            PaperStickerAndNoteMaterialSpec.WAX_SEAL_EDGE_DARKEN_BLEND_WEIGHT,
        )
        val baseR = (0xFFB84336L ushr 16) and 0xFFL
        val litR = (litWax ushr 16) and 0xFFL
        val darkR = (darkWax ushr 16) and 0xFFL
        assertTrue("混白提亮后红通道须高于原色", litR > baseR)
        assertTrue("混暖褐压暗后红通道须低于原色", darkR < baseR)

        // 7. 校验 computeOffsetPx 与 computeWaxSealHighlightCenter 边界安全
        assertEquals(6.0f, PaperStickerAndNoteMaterialSpec.computeOffsetPx(100f, 0.06f), 1e-5f)
        assertEquals(0f, PaperStickerAndNoteMaterialSpec.computeOffsetPx(-50f, 0.06f), 1e-6f)
        assertEquals(0f, PaperStickerAndNoteMaterialSpec.computeOffsetPx(Float.NaN, 0.06f), 1e-6f)
        assertEquals(0f, PaperStickerAndNoteMaterialSpec.computeOffsetPx(100f, Float.POSITIVE_INFINITY), 1e-6f)

        val (hlX, hlY) = PaperStickerAndNoteMaterialSpec.computeWaxSealHighlightCenter(200f, 300f, 100f)
        assertEquals(178f, hlX, 1e-4f)
        assertEquals(276f, hlY, 1e-4f)

        val (safeX, safeY) = PaperStickerAndNoteMaterialSpec.computeWaxSealHighlightCenter(Float.NaN, Float.POSITIVE_INFINITY, -20f)
        assertEquals(0f, safeX, 1e-6f)
        assertEquals(0f, safeY, 1e-6f)
    }

    @Test
    fun paperJournalCanvasOverlaySourceGuardsCanvasBudgetRewindProbeAndPbrLimit() {
        val repoRoot = resolveRepoRoot()
        val overlayFile = File(
            repoRoot,
            "app/src/main/java/com/lifecamera/app/ui/journal/PaperJournalCanvasOverlay.kt",
        )
        assertTrue("PaperJournalCanvasOverlay.kt 须存在", overlayFile.isFile)
        val source = overlayFile.readText()

        // 1. 零新增 Compose Canvas(（严格维持基线 <= 2）
        val composeCanvasRegex = Regex("""(?<![A-Za-z0-9_])Can""" + """vas\s*\(""")
        val canvasCount = composeCanvasRegex.findAll(source).count()
        assertTrue(
            "PaperJournalCanvasOverlay.kt 不得新增 Compose 绘制画布（基线 2 处，实测 $canvasCount 处）",
            canvasCount <= 2,
        )

        // 2. 零禁用渐隐转场
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        assertFalse("禁止使用淡入转场", source.contains(forbiddenFadeIn))
        assertFalse("禁止使用淡出转场", source.contains(forbiddenFadeOut))
        assertFalse("禁止使用交叉淡变转场", source.contains(forbiddenCrossfade))

        // 3. 保留 R63 排版与 R76 paperRewindIndicatorRecompProbe 零重组及减弱动效契约
        assertTrue("须保留 R63 真手写体映射", source.contains("JournalTextFontStyle.HANDWRITING_SERIF -> LifeFonts.Handwriting"))
        assertTrue("须保留 R76 paperRewindIndicatorRecompProbe 探针", source.contains("paperRewindIndicatorRecompProbe"))
        assertTrue("须保留 ReducedMotionAdaptationSpec.resolveMotionPolicy", source.contains("ReducedMotionAdaptationSpec.resolveMotionPolicy("))
        assertFalse(
            "不得引入组合期 by animate*AsState",
            Regex("""by\s+animate(?:Float|Dp|Color|Int|Offset)AsState\b""").containsMatchIn(source),
        )
        assertTrue("须接入 PaperStickerAndNoteMaterialSpec 工业材质契约", source.contains("object PaperStickerAndNoteMaterialSpec"))

        // 4. 0 KB 新增 PBR 资产（全仓 pbr_*.webp < 1.5 MB）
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
    fun renderAfterAndStitchBeforeAfterComparisonScreenshots() {
        val reducedPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        val stickers = listOf(
            JournalStickerItem(
                id = "r82_wax_seal",
                kind = JournalStickerKind.WAX_SEAL,
                x = 0.25f,
                y = 0.26f,
                scale = 1.55f,
                rotationDeg = 0f,
                colorArgb = 0xFFB84336L,
            ),
            JournalStickerItem(
                id = "r82_washi_tape",
                kind = JournalStickerKind.WASHI_TAPE_WARM,
                x = 0.72f,
                y = 0.26f,
                scale = 1.35f,
                rotationDeg = -4f,
                colorArgb = 0xFFD99B66L,
            ),
            JournalStickerItem(
                id = "r82_polaroid_corner",
                kind = JournalStickerKind.POLAROID_CORNER,
                x = 0.25f,
                y = 0.68f,
                scale = 1.65f,
                rotationDeg = 0f,
                colorArgb = 0xFF4A3D31L,
            ),
        )
        val textNotes = listOf(
            JournalTextNoteItem(
                id = "r82_cotton_note_selected",
                text = "午后手账慢写\n2026.12.30",
                x = 0.68f,
                y = 0.68f,
                scale = 1.05f,
                rotationDeg = 0f,
                colorArgb = 0xFF231D18L,
                fontStyle = JournalTextFontStyle.HANDWRITING_SERIF,
            ),
        )

        composeRule.setContent {
            LifeCameraTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xFFE6DDD0),
                                    Color(0xFFD6C9B7),
                                    Color(0xFFC8B9A4),
                                ),
                            ),
                        ),
                ) {
                    PaperJournalCanvasOverlay(
                        strokes = emptyList(),
                        activeTool = PaperBrushTool.FOUNTAIN_PEN,
                        activeInkColorArgb = 0xFF1F1D1BL,
                        isDrawingEnabled = true,
                        onStrokeCommitted = {},
                        stickers = stickers,
                        textNotes = textNotes,
                        defaultDateLabel = "2026.12.30",
                        selectedLayerId = "r82_cotton_note_selected",
                        motionPolicy = reducedPolicy,
                        modifier = Modifier.fillMaxSize(),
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
            saveBitmap(afterBmp, File(outDir, "r82_after_full.png"))

            val beforeFile = listOf(
                File(outDir, "r82_before_full.png"),
                File("/tmp/r82_before/r82_before_full.png"),
            ).firstOrNull { it.isFile }

            if (beforeFile != null) {
                val beforeBmp = BitmapFactory.decodeFile(beforeFile.absolutePath)
                if (beforeBmp != null) {
                    val fullCompare = stitchFullBeforeAfter(beforeBmp, afterBmp)
                    val fullOut = File(outDir, "r82_journal_stickers_and_notes_full_before_after.png")
                    saveBitmap(fullCompare, fullOut)
                    fullCompare.recycle()

                    val closeupCompare = stitchFourCellCloseupBeforeAfter(beforeBmp, afterBmp)
                    val closeupOut = File(outDir, "r82_wax_seal_washi_corner_2x_closeup.png")
                    saveBitmap(closeupCompare, closeupOut)
                    closeupCompare.recycle()

                    beforeBmp.recycle()
                    assertTrue("须生成手账画布全景 Before/After 对比图", fullOut.isFile && fullOut.length() > 0L)
                    assertTrue("须生成 2.5x 四格局部微距对比图", closeupOut.isFile && closeupOut.length() > 0L)
                }
            }
        }
        afterBmp.recycle()
    }

    private fun stitchFullBeforeAfter(beforeBmp: Bitmap, afterBmp: Bitmap): Bitmap {
        val w = min(beforeBmp.width, afterBmp.width)
        val h = min(beforeBmp.height, afterBmp.height)
        val srcRect = AndroidRect(0, (h * 0.08f).toInt(), w, (h * 0.90f).toInt())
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

        canvas.drawText("BEFORE (Baseline Flat Stickers & Note)", leftX + panelW * 0.5f, pad + 56f, beforeTitlePaint)
        canvas.drawText("AFTER (Round 82 Physical Relief & Contact Shadows)", rightX + panelW * 0.5f, pad + 56f, afterTitlePaint)

        canvas.drawBitmap(beforeBmp, srcRect, AndroidRect(leftX, topY, leftX + panelW, topY + panelH), bmpPaint)
        canvas.drawBitmap(afterBmp, srcRect, AndroidRect(rightX, topY, rightX + panelW, topY + panelH), bmpPaint)
        return out
    }

    private fun stitchFourCellCloseupBeforeAfter(beforeBmp: Bitmap, afterBmp: Bitmap): Bitmap {
        val w = min(beforeBmp.width, afterBmp.width)
        val h = min(beforeBmp.height, afterBmp.height)

        data class CloseupRow(val title: String, val srcRect: AndroidRect)

        val rows = listOf(
            CloseupRow(
                title = "1. Wax Seal: Molten Dome Radial Light + Recessed Double-Bevel Ring + Star Relief & Paper Drop Shadow (2.5x)",
                srcRect = AndroidRect((w * 0.09f).toInt(), (h * 0.14f).toInt(), (w * 0.42f).toInt(), (h * 0.38f).toInt()),
            ),
            CloseupRow(
                title = "2. Washi Tape: Translucent Vertical Light Gradient + Subtle Fiber Grain + Top Rim & Contact Shadow (2.5x)",
                srcRect = AndroidRect((w * 0.46f).toInt(), (h * 0.17f).toInt(), (w * 0.97f).toInt(), (h * 0.35f).toInt()),
            ),
            CloseupRow(
                title = "3. Polaroid Corner: Diagonal Cardstock Light + Hypotenuse Crease Shadow + 0.6dp Paper Rim Highlight (2.5x)",
                srcRect = AndroidRect((w * 0.09f).toInt(), (h * 0.55f).toInt(), (w * 0.41f).toInt(), (h * 0.80f).toInt()),
            ),
            CloseupRow(
                title = "4. Warm Cotton Note & Delete Micro Button: 0.6dp Cotton Micro-Bevel + 1.0dp/0.8dp Warm Contact Shadows (2.5x)",
                srcRect = AndroidRect((w * 0.47f).toInt(), (h * 0.59f).toInt(), (w * 0.89f).toInt(), (h * 0.77f).toInt()),
            ),
        )

        val scale = 2.5f
        val scaledDims = rows.map { row ->
            Pair((row.srcRect.width() * scale).toInt(), (row.srcRect.height() * scale).toInt())
        }
        val colW = scaledDims.maxOf { it.first }
        val pad = 36
        val gap = 36
        val headerH = 82
        val rowLabelH = 54
        val rowGap = 28

        val totalW = pad * 2 + colW * 2 + gap
        val totalH = pad * 2 + headerH + scaledDims.sumOf { rowLabelH + it.second } + rowGap * (rows.size - 1)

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
            textSize = 26f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textAlign = Paint.Align.LEFT
        }
        val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        val leftX = pad
        val rightX = pad + colW + gap
        canvas.drawText("BEFORE (2.5x Macro Closeup)", leftX + colW * 0.5f, pad + 52f, colBeforePaint)
        canvas.drawText("AFTER · Round 82 (2.5x Macro Closeup)", rightX + colW * 0.5f, pad + 52f, colAfterPaint)

        var y = pad + headerH
        for (i in rows.indices) {
            val row = rows[i]
            val (scaledW, scaledH) = scaledDims[i]
            canvas.drawText(row.title, pad.toFloat(), y + 36f, rowLabelPaint)
            y += rowLabelH
            val offsetX = (colW - scaledW) / 2
            canvas.drawBitmap(
                beforeBmp,
                row.srcRect,
                AndroidRect(leftX + offsetX, y, leftX + offsetX + scaledW, y + scaledH),
                bmpPaint,
            )
            canvas.drawBitmap(
                afterBmp,
                row.srcRect,
                AndroidRect(rightX + offsetX, y, rightX + offsetX + scaledW, y + scaledH),
                bmpPaint,
            )
            y += scaledH + rowGap
        }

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
