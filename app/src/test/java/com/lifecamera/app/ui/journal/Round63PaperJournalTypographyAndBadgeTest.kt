package com.lifecamera.app.ui.journal

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.lifecamera.app.ui.theme.LifeCameraTheme
import com.lifecamera.app.ui.theme.LifeFonts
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
import kotlin.math.cos
import kotlin.math.sin

/**
 * Round 63 手账画布层（[PaperJournalCanvasOverlay]）与离线导出引擎（[PaperJournalExporter]）
 * 日系纸品店排版与暖黑曜石浮标升级自动化单测套件：
 * 1. 验证自由文字便签手写样式（[JournalTextFontStyle.HANDWRITING_SERIF]）在 Compose 画布与离线导出引擎中均升级为真手写体 `Yozai`（[LifeFonts.Handwriting] / `R.font.yozai_handwriting`）；
 * 2. 验证选中的手写便签删除微章点击交互、日期邮戳与等宽参数便签渲染，以及双指旋转 Rewind 回溯浮标触发闭环；
 * 3. 验证全站同源暖黑曜石 `#1E1A16` 替换所有冷蓝黑暗底（`#181A22` / `#14151B` / `#0C0D12`）、`0.6.dp` 顶象牙/底深炭方向性微倒角（`#FFFFFF@0.24f -> #000000@0.45f`）、`TechMono` 补齐 `tnum` 与 `PlatformTextStyle(includeFontPadding = false)`；
 * 4. 验证工程红线（零新增 Compose `Canvas(`、零 `fadeIn`/`fadeOut`/`Crossfade`、PBR 资产总体积 `< 1.5 MB`）。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w360dp-h640dp-480dpi",
    application = Application::class,
)
class Round63PaperJournalTypographyAndBadgeTest {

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
    fun handwritingFontStyleMapsToYozaiInComposeAndExporter() {
        assertEquals(
            "HANDWRITING_SERIF 在 Compose 画布层须映射为全站同源真手写体 LifeFonts.Handwriting",
            LifeFonts.Handwriting,
            resolveComposeFontFamily(JournalTextFontStyle.HANDWRITING_SERIF),
        )
        assertEquals(
            LifeFonts.ModernSans,
            resolveComposeFontFamily(JournalTextFontStyle.MODERN_SANS),
        )
        assertEquals(
            LifeFonts.TechMono,
            resolveComposeFontFamily(JournalTextFontStyle.TYPEWRITER_MONO),
        )
        assertEquals(
            "暖黑曜石基底色须为全站同源 #1E1A16",
            Color(0xFF1E1A16),
            WarmObsidianSurfaceBase,
        )

        val appContext = ApplicationProvider.getApplicationContext<Application>()
        assertNotNull(
            "PaperJournalExporter 离屏加载 HANDWRITING_SERIF Typeface 不得返回 null",
            PaperJournalExporter.resolveAndroidTypeface(appContext, JournalTextFontStyle.HANDWRITING_SERIF),
        )
        assertNotNull(
            PaperJournalExporter.resolveAndroidTypeface(appContext, JournalTextFontStyle.MODERN_SANS),
        )
        assertNotNull(
            PaperJournalExporter.resolveAndroidTypeface(appContext, JournalTextFontStyle.TYPEWRITER_MONO),
        )
    }

    @Test
    fun paperJournalCanvasRendersHandwritingNotesDeleteBadgeAndRewindIndicator() {
        val sampleStickers = listOf(
            JournalStickerItem(
                id = "sticker_date",
                kind = JournalStickerKind.DATE_STAMP,
                x = 0.28f,
                y = 0.20f,
                scale = 1.25f,
                rotationDeg = -3f,
                colorArgb = 0xFFF5EFE4L,
                label = "2026.12.30",
            ),
        )
        val sampleNotes = listOf(
            JournalTextNoteItem(
                id = "note_hw",
                text = "冬日午后手账慢写",
                x = 0.50f,
                y = 0.36f,
                scale = 1.15f,
                rotationDeg = 0f,
                colorArgb = 0xFFF7F2E8L,
                fontStyle = JournalTextFontStyle.HANDWRITING_SERIF,
            ),
            JournalTextNoteItem(
                id = "note_mono",
                text = "35mm · f/2.0 · 1/125s",
                x = 0.50f,
                y = 0.84f,
                scale = 0.92f,
                rotationDeg = 0f,
                colorArgb = 0xFFF5EFE4L,
                fontStyle = JournalTextFontStyle.TYPEWRITER_MONO,
            ),
        )

        var selectedId by mutableStateOf<String?>("note_hw")
        var deletedId: String? = null
        var rewindUndoCount = 0
        var rewindActiveObserved = false

        composeRule.setContent {
            LifeCameraTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF3E3329)),
                ) {
                    PaperJournalCanvasOverlay(
                        strokes = emptyList(),
                        activeTool = PaperBrushTool.FOUNTAIN_PEN,
                        activeInkColorArgb = 0xFF1F1D1BL,
                        isDrawingEnabled = true,
                        onStrokeCommitted = {},
                        stickers = sampleStickers,
                        textNotes = sampleNotes,
                        defaultDateLabel = "2026.12.30",
                        selectedLayerId = selectedId,
                        onSelectLayer = { selectedId = it },
                        onDeleteSelectedLayer = { deletedId = it },
                        canUndo = true,
                        canRedo = true,
                        undoDepth = 6,
                        redoDepth = 1,
                        onRewindUndo = { rewindUndoCount += 1 },
                        onRewindActiveChanged = { if (it) rewindActiveObserved = true },
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("journal_canvas_test"),
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // 1. 校验手写便签、日期邮戳与等宽参数便签正常渲染
        composeRule.onNodeWithText("冬日午后手账慢写").assertExists()
        composeRule.onNodeWithText("2026.12.30").assertExists()
        composeRule.onNodeWithText("35mm · f/2.0 · 1/125s").assertExists()

        // 2. 校验选中态删除微章可正常点击删除
        composeRule.onNodeWithContentDescription("删除选中的文字便签").performClick()
        composeRule.waitForIdle()
        assertEquals("note_hw", deletedId)

        // 3. 取消选中并触发双指 Rewind 旋转手势，校验回溯浮标激活且触发撤销步进
        composeRule.runOnIdle { selectedId = null }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("journal_canvas_test").performTouchInput {
            val cx = center.x
            val cy = height * 0.56f
            val r = minOf(width, height) * 0.14f
            fun pt(angleDeg: Float): Offset {
                val rad = Math.toRadians(angleDeg.toDouble())
                return Offset(cx + cos(rad).toFloat() * r, cy + sin(rad).toFloat() * r)
            }
            down(0, pt(0f))
            advanceEventTime(16L)
            down(1, pt(180f))
            for (step in 1..8) {
                advanceEventTime(16L)
                val delta = -8f * step
                moveTo(0, pt(delta))
                moveTo(1, pt(180f + delta))
            }
            up(0)
            up(1)
        }
        composeRule.waitForIdle()
        assertTrue("双指逆时针旋转应激活 Rewind 浮标", rewindActiveObserved)
        assertTrue("双指逆时针旋转超过步距阈值应触发撤销回调", rewindUndoCount >= 1)
    }

    @Test
    fun paperJournalCanvasWarmObsidianBevelTypographyAndRedlineContracts() {
        val repoRoot = resolveRepoRoot()
        val overlaySrc = File(
            repoRoot,
            "app/src/main/java/com/lifecamera/app/ui/journal/PaperJournalCanvasOverlay.kt",
        ).readText()
        val exporterSrc = File(
            repoRoot,
            "app/src/main/java/com/lifecamera/app/ui/journal/PaperJournalExporter.kt",
        ).readText()

        // 1. 手账文字便签与离线导出同步接入真手写体 Yozai
        assertTrue(
            "PaperJournalCanvasOverlay 须将 HANDWRITING_SERIF 映射至 LifeFonts.Handwriting",
            overlaySrc.contains("JournalTextFontStyle.HANDWRITING_SERIF -> LifeFonts.Handwriting"),
        )
        assertFalse(
            "PaperJournalCanvasOverlay 不得继续将 HANDWRITING_SERIF 映射至旧 LifeFonts.DisplaySerif",
            overlaySrc.contains("JournalTextFontStyle.HANDWRITING_SERIF -> LifeFonts.DisplaySerif"),
        )
        assertTrue(
            "PaperJournalExporter 离屏绘制须优先加载 R.font.yozai_handwriting 并保留安全回退",
            exporterSrc.contains("ResourcesCompat.getFont(context, R.font.yozai_handwriting)") &&
                exporterSrc.contains("Typeface.SERIF"),
        )

        // 2. 全站同源暖黑曜石 #1E1A16 替换所有冷蓝黑暗底，并补齐 0.6.dp 顶象牙/底深炭方向性微倒角
        assertTrue(
            "PaperJournalCanvasOverlay 须定义暖黑曜石基底色 Color(0xFF1E1A16)",
            overlaySrc.contains("Color(0xFF1E1A16)"),
        )
        assertFalse("不得残留冷蓝黑 #181A22", overlaySrc.contains("181A22", ignoreCase = true))
        assertFalse("不得残留冷蓝黑 #14151B", overlaySrc.contains("14151B", ignoreCase = true))
        assertFalse("不得残留冷蓝黑 #0C0D12", overlaySrc.contains("0C0D12", ignoreCase = true))
        assertTrue(
            "PaperJournalCanvasOverlay 须补齐 0.6.dp 顶象牙/底深炭微倒角（#FFFFFF@0.24f -> #000000@0.45f）",
            overlaySrc.contains("Color(0xFFFFFFFF).copy(alpha = 0.24f)") &&
                overlaySrc.contains("Color(0xFF000000).copy(alpha = 0.45f)") &&
                overlaySrc.contains("0.6.dp"),
        )

        // 3. TechMono 数值标签全部补齐 tnum 与 PlatformTextStyle(includeFontPadding = false)
        val tnumCount = Regex("""fontFeatureSettings\s*=\s*"tnum"""").findAll(overlaySrc).count()
        val platformStyleCount = Regex("""PlatformTextStyle\s*\(\s*includeFontPadding\s*=\s*false\s*\)""").findAll(overlaySrc).count()
        assertTrue(
            "画布内 4 处文本节点（Rewind 步数、日期邮戳、交互/只读文字便签）须全部声明 tnum（实测 $tnumCount 处）",
            tnumCount >= 4,
        )
        assertTrue(
            "画布内 4 处文本节点须全部声明 PlatformTextStyle(includeFontPadding = false)（实测 $platformStyleCount 处）",
            platformStyleCount >= 4,
        )

        // 4. 全局工程红线：零新增 Compose Canvas(（基线 2 处不得新增）、零 fadeIn/fadeOut/Crossfade、PBR < 1.5 MB
        val composeCanvasRegex = Regex("""(?<![A-Za-z0-9_])Canvas\s*\(""")
        val canvasCount = composeCanvasRegex.findAll(overlaySrc).count()
        assertTrue(
            "PaperJournalCanvasOverlay 不得新增 Compose Canvas(（基线 2 处，实测 $canvasCount 处）",
            canvasCount <= 2,
        )
        assertFalse("不得包含 fadeIn(", overlaySrc.contains("fadeIn("))
        assertFalse("不得包含 fadeOut(", overlaySrc.contains("fadeOut("))
        assertFalse("不得包含 Crossfade(", overlaySrc.contains("Crossfade("))

        val drawableDir = File(repoRoot, "app/src/main/res/drawable-nodpi")
        val pbrBytes = drawableDir.listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() } ?: 0L
        assertTrue("PBR 资产总体积须维持 < 1.5 MB（实测 ${pbrBytes / 1024} KB）", pbrBytes in 1L until 1_500_000L)
    }

    @Test
    fun capturePaperJournalCanvasStatesWhenRequested() {
        val captureDirRaw = System.getProperty(CAPTURE_SCREENSHOTS_DIR_PROPERTY)?.trim().orEmpty()
        assumeTrue(
            "未指定 -D$CAPTURE_SCREENSHOTS_DIR_PROPERTY，跳过 Round 63 对比图抓拍",
            captureDirRaw.isNotEmpty(),
        )
        val outDir = File(captureDirRaw).apply { mkdirs() }

        val sampleStickers = listOf(
            JournalStickerItem(
                id = "sticker_date",
                kind = JournalStickerKind.DATE_STAMP,
                x = 0.28f,
                y = 0.20f,
                scale = 1.35f,
                rotationDeg = -4f,
                colorArgb = 0xFFF5EFE4L,
                label = "2026.12.30",
            ),
            JournalStickerItem(
                id = "sticker_washi",
                kind = JournalStickerKind.WASHI_TAPE_WARM,
                x = 0.74f,
                y = 0.18f,
                scale = 1.15f,
                rotationDeg = 8f,
                colorArgb = 0xFFD99B66L,
            ),
        )
        val sampleNotes = listOf(
            JournalTextNoteItem(
                id = "note_handwriting_light",
                text = "冬日午后三点的暖阳\n手账慢写 · 银杏落满石阶",
                x = 0.50f,
                y = 0.36f,
                scale = 1.20f,
                rotationDeg = 0f,
                colorArgb = 0xFFF7F2E8L,
                fontStyle = JournalTextFontStyle.HANDWRITING_SERIF,
            ),
            JournalTextNoteItem(
                id = "note_handwriting_dark",
                text = "风吹过旧书店门口",
                x = 0.50f,
                y = 0.74f,
                scale = 1.12f,
                rotationDeg = -2f,
                colorArgb = 0xFF231D18L,
                fontStyle = JournalTextFontStyle.HANDWRITING_SERIF,
            ),
            JournalTextNoteItem(
                id = "note_mono_exif",
                text = "35mm · f/2.0 · 1/125s",
                x = 0.50f,
                y = 0.88f,
                scale = 0.92f,
                rotationDeg = 0f,
                colorArgb = 0xFFF5EFE4L,
                fontStyle = JournalTextFontStyle.TYPEWRITER_MONO,
            ),
        )

        var selectedId by mutableStateOf<String?>("note_handwriting_light")

        composeRule.setContent {
            LifeCameraTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xFF4A3D31),
                                    Color(0xFF6B5847),
                                    Color(0xFF3A2F26),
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
                        stickers = sampleStickers,
                        textNotes = sampleNotes,
                        defaultDateLabel = "2026.12.30",
                        selectedLayerId = selectedId,
                        onSelectLayer = { selectedId = it },
                        canUndo = true,
                        canRedo = true,
                        undoDepth = 8,
                        redoDepth = 2,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("journal_canvas_overlay"),
                    )
                }
            }
        }

        val androidRule = composeRule as? AndroidComposeTestRule<*, *>
        assertNotNull("应可获取 Activity 根视图用于抓拍", androidRule)

        fun saveWindow(fileName: String) {
            composeRule.waitForIdle()
            val decorView = androidRule!!.activity.window.decorView
            val w = decorView.width.coerceAtLeast(1)
            val h = decorView.height.coerceAtLeast(1)
            val shot = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
                decorView.draw(AndroidCanvas(bmp))
            }
            FileOutputStream(File(outDir, fileName)).use { stream ->
                shot.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
            shot.recycle()
        }

        // 1. 选中态手写文字便签 + 删除微章 + 日期邮戳 + 等宽参数便签
        saveWindow("01_paper_journal_notes_and_delete_badge.png")

        // 2. 取消选中并触发双指 Rewind 回溯浮标（按住不松手以定格浮标）
        composeRule.runOnIdle { selectedId = null }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("journal_canvas_overlay").performTouchInput {
            val cx = center.x
            val cy = height * 0.55f
            val r = minOf(width, height) * 0.14f
            fun pt(angleDeg: Float): Offset {
                val rad = Math.toRadians(angleDeg.toDouble())
                return Offset(cx + cos(rad).toFloat() * r, cy + sin(rad).toFloat() * r)
            }
            down(0, pt(0f))
            advanceEventTime(16L)
            down(1, pt(180f))
            for (step in 1..6) {
                advanceEventTime(16L)
                val delta = -8f * step
                moveTo(0, pt(delta))
                moveTo(1, pt(180f + delta))
            }
        }
        composeRule.mainClock.advanceTimeBy(320L)
        saveWindow("02_paper_journal_rewind_badge.png")
    }

    companion object {
        const val CAPTURE_SCREENSHOTS_DIR_PROPERTY: String = "captureScreenshotsDir"
    }
}
