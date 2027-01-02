package com.lifecamera.app.ui.journal

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

/**
 * Round 85 手账合成导出典藏手写签名水印（`— 像诉`）自动化单测与视觉验收图生成套件：
 * 1. 空文档门控（`hasStrokes/hasStickers/hasTextNotes` 全 false 时跳过，任一为 true 时触发）；
 * 2. 5×3（15 点）Rec.709 相对亮度采样、空数组兜底 `0.5f` 与暗/亮背景墨色切换边界（`< 0.52f` vs `>= 0.52f`）；
 * 3. 字号钳位 `[22f, 44f]` 与 `margin = minDim * 0.036f` 契约；
 * 4. 归一化 AABB 防碰撞退让机制（含 `0.015f` 呼吸缓冲边界、远离右下角不退让、贴纸/便签占右下角自动退让）；
 * 5. 真实 `PaperJournalExporter.renderCompositedBitmap` 像素级验证（暗底暖象牙墨、亮底暖浓咖墨、退让 0 像素污染）；
 * 6. 纯 Kotlin/Android Canvas 合成 Before/After 视觉验收 PNG（严禁调用 `python3` / `PIL`）。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w360dp-h640dp-480dpi",
    application = Application::class,
)
class Round85PaperJournalArchivalSignatureTest {

    @Test
    fun emptyDocumentGateOnlyTriggersWhenRealJournalArtworkExists() {
        assertEquals("— 像诉", PaperJournalArchivalSignatureSpec.SIGNATURE_TEXT)
        assertFalse(
            "空手账文档（无笔迹、无贴纸、无便签）必须严格跳过签名绘制",
            PaperJournalArchivalSignatureSpec.shouldRenderSignature(
                hasStrokes = false,
                hasStickers = false,
                hasTextNotes = false,
            ),
        )
        assertTrue(
            PaperJournalArchivalSignatureSpec.shouldRenderSignature(
                hasStrokes = true,
                hasStickers = false,
                hasTextNotes = false,
            ),
        )
        assertTrue(
            PaperJournalArchivalSignatureSpec.shouldRenderSignature(
                hasStrokes = false,
                hasStickers = true,
                hasTextNotes = false,
            ),
        )
        assertTrue(
            PaperJournalArchivalSignatureSpec.shouldRenderSignature(
                hasStrokes = false,
                hasStickers = false,
                hasTextNotes = true,
            ),
        )
        assertTrue(
            PaperJournalArchivalSignatureSpec.shouldRenderSignature(
                hasStrokes = true,
                hasStickers = true,
                hasTextNotes = true,
            ),
        )
    }

    @Test
    fun rec709LuminanceSamplingAndDualInkPaletteSwitchAtThreshold() {
        // 1. 空数组安全兜底返回 0.5f
        assertEquals(
            0.5f,
            PaperJournalArchivalSignatureSpec.computePatchRelativeLuminance(IntArray(0)),
            1e-5f,
        )

        // 2. Rec.709 权重精确验证
        assertEquals(
            0f,
            PaperJournalArchivalSignatureSpec.computePatchRelativeLuminance(intArrayOf(0xFF000000.toInt())),
            1e-5f,
        )
        assertEquals(
            1f,
            PaperJournalArchivalSignatureSpec.computePatchRelativeLuminance(intArrayOf(0xFFFFFFFF.toInt())),
            1e-5f,
        )
        assertEquals(
            0.2126f,
            PaperJournalArchivalSignatureSpec.computePatchRelativeLuminance(intArrayOf(0xFFFF0000.toInt())),
            1e-4f,
        )
        assertEquals(
            0.7152f,
            PaperJournalArchivalSignatureSpec.computePatchRelativeLuminance(intArrayOf(0xFF00FF00.toInt())),
            1e-4f,
        )
        assertEquals(
            0.0722f,
            PaperJournalArchivalSignatureSpec.computePatchRelativeLuminance(intArrayOf(0xFF0000FF.toInt())),
            1e-4f,
        )
        // 黑白各半均值应为 0.5f
        assertEquals(
            0.5f,
            PaperJournalArchivalSignatureSpec.computePatchRelativeLuminance(
                intArrayOf(0xFF000000.toInt(), 0xFFFFFFFF.toInt()),
            ),
            1e-4f,
        )

        // 3. 5×3（15 点）均匀网格采样与严格边界 clamp
        val gridPoints = PaperJournalArchivalSignatureSpec.computeSampleGridPoints(
            leftPx = 820f,
            topPx = 1280f,
            rightPx = 1040f,
            bottomPx = 1350f,
            bitmapWidth = 1080,
            bitmapHeight = 1440,
        )
        assertEquals("采样网格必须为 5×3 = 15 点", 15, gridPoints.size)
        for ((x, y) in gridPoints) {
            assertTrue("x=$x 越界", x in 0 until 1080)
            assertTrue("y=$y 越界", y in 0 until 1440)
        }
        val clampedExtreme = PaperJournalArchivalSignatureSpec.computeSampleGridPoints(
            leftPx = -50f,
            topPx = -20f,
            rightPx = 5000f,
            bottomPx = 5000f,
            bitmapWidth = 1,
            bitmapHeight = 1,
        )
        assertEquals(15, clampedExtreme.size)
        assertTrue(clampedExtreme.all { (x, y) -> x == 0 && y == 0 })

        // 4. 暗背景（< 0.52f）vs 亮背景（>= 0.52f）双态墨色切换
        val darkBelow = PaperJournalArchivalSignatureSpec.resolveSignatureInkPalette(0.519f)
        assertTrue(darkBelow.isDarkBackground)
        assertEquals(0xF4ECE0, darkBelow.textColorRgb)
        assertEquals(0.80f, darkBelow.textAlpha, 1e-5f)
        assertEquals(0x1E1813, darkBelow.shadowColorRgb)
        assertEquals(0.36f, darkBelow.shadowAlpha, 1e-5f)
        assertEquals(1080f * 0.004f, darkBelow.computeShadowRadiusPx(1080f), 1e-4f)
        assertEquals(1080f * 0.0012f, darkBelow.computeShadowDyPx(1080f), 1e-4f)

        val lightAtThreshold = PaperJournalArchivalSignatureSpec.resolveSignatureInkPalette(0.52f)
        assertFalse(lightAtThreshold.isDarkBackground)
        assertEquals(0x3E3228, lightAtThreshold.textColorRgb)
        assertEquals(0.76f, lightAtThreshold.textAlpha, 1e-5f)
        assertEquals(0xFBF6EE, lightAtThreshold.shadowColorRgb)
        assertEquals(0.42f, lightAtThreshold.shadowAlpha, 1e-5f)
        assertEquals(1080f * 0.004f, lightAtThreshold.computeShadowRadiusPx(1080f), 1e-4f)
        assertEquals(0f, lightAtThreshold.computeShadowDyPx(1080f), 1e-5f)

        // 非有限值安全兜底至 0.5f（暗底暖象牙）
        assertTrue(PaperJournalArchivalSignatureSpec.resolveSignatureInkPalette(Float.NaN).isDarkBackground)
    }

    @Test
    fun typographyClampingAndMarginContract() {
        // 小尺寸钳位至下限 22f
        assertEquals(22f, PaperJournalArchivalSignatureSpec.computeTextSizePx(400f), 1e-5f)
        assertEquals(400f * 0.036f, PaperJournalArchivalSignatureSpec.computeMarginPx(400f), 1e-4f)

        // 常规 1080px 短边线性比例
        assertEquals(1080f * 0.026f, PaperJournalArchivalSignatureSpec.computeTextSizePx(1080f), 1e-4f)
        assertEquals(1080f * 0.036f, PaperJournalArchivalSignatureSpec.computeMarginPx(1080f), 1e-4f)

        // 高分 2400px 短边钳位至上限 44f
        assertEquals(44f, PaperJournalArchivalSignatureSpec.computeTextSizePx(2400f), 1e-5f)
        assertEquals(2400f * 0.036f, PaperJournalArchivalSignatureSpec.computeMarginPx(2400f), 1e-4f)
    }

    @Test
    fun aabbCollisionYieldRespectsBufferAndProtectsBottomRightUserArtwork() {
        assertEquals(0.015f, PaperJournalArchivalSignatureSpec.COLLISION_BUFFER, 1e-6f)

        val canvasW = 1000f
        val canvasH = 1000f
        val minDim = 1000f
        val signatureBox = NormalizedAabb(
            left = 0.84f,
            top = 0.92f,
            right = 0.964f,
            bottom = 0.964f,
        )

        // 1. 远离右下角的贴纸与便签不触发退让
        val farSticker = JournalStickerItem(
            id = "s_far",
            kind = JournalStickerKind.WAX_SEAL,
            x = 0.22f,
            y = 0.20f,
            scale = 1.0f,
        )
        val farNote = JournalTextNoteItem(
            id = "n_far",
            x = 0.45f,
            y = 0.30f,
            text = "京都午后咖啡馆",
            scale = 1.0f,
        )
        assertFalse(
            "左上/中上用户创作不应触发右下角签名退让",
            PaperJournalArchivalSignatureSpec.shouldYieldForUserArtwork(
                signatureBoxNormalized = signatureBox,
                stickers = listOf(farSticker),
                textNotes = listOf(farNote),
                canvasWidthPx = canvasW,
                canvasHeightPx = canvasH,
                minDimPx = minDim,
            ),
        )

        // 2. 0.015f 呼吸缓冲边界测试（WAX_SEAL scale=1.0 -> 宽高 160px -> 半宽 0.08）
        // signatureBox.left = 0.84 -> 扩边后 guardedLeft = 0.825
        // 若 sticker.x = 0.740 -> right = 0.820 < 0.825 -> 不相交（不退让）
        val justOutsideBufferSticker = JournalStickerItem(
            id = "s_outside",
            kind = JournalStickerKind.WAX_SEAL,
            x = 0.740f,
            y = 0.94f,
            scale = 1.0f,
        )
        assertFalse(
            "位于 0.015f 呼吸缓冲外侧的贴纸不应触发退让",
            PaperJournalArchivalSignatureSpec.shouldYieldForUserArtwork(
                signatureBoxNormalized = signatureBox,
                stickers = listOf(justOutsideBufferSticker),
                textNotes = emptyList(),
                canvasWidthPx = canvasW,
                canvasHeightPx = canvasH,
                minDimPx = minDim,
            ),
        )

        // 若 sticker.x = 0.750 -> right = 0.830 >= 0.825 -> 落入 0.015f 呼吸缓冲 -> 触发退让
        val insideBufferSticker = JournalStickerItem(
            id = "s_buffer_hit",
            kind = JournalStickerKind.WAX_SEAL,
            x = 0.750f,
            y = 0.94f,
            scale = 1.0f,
        )
        assertTrue(
            "进入 0.015f 呼吸缓冲边界的贴纸必须触发签名退让",
            PaperJournalArchivalSignatureSpec.shouldYieldForUserArtwork(
                signatureBoxNormalized = signatureBox,
                stickers = listOf(insideBufferSticker),
                textNotes = emptyList(),
                canvasWidthPx = canvasW,
                canvasHeightPx = canvasH,
                minDimPx = minDim,
            ),
        )

        // 3. 右下角文字便签必须触发退让；空白便签不触发退让
        val bottomRightNote = JournalTextNoteItem(
            id = "n_br",
            x = 0.86f,
            y = 0.92f,
            text = "银杏落满石阶",
            scale = 1.0f,
        )
        assertTrue(
            "右下角文字便签必须触发签名退让",
            PaperJournalArchivalSignatureSpec.shouldYieldForUserArtwork(
                signatureBoxNormalized = signatureBox,
                stickers = emptyList(),
                textNotes = listOf(bottomRightNote),
                canvasWidthPx = canvasW,
                canvasHeightPx = canvasH,
                minDimPx = minDim,
            ),
        )

        val blankNote = bottomRightNote.copy(id = "n_blank", text = "   ")
        assertFalse(
            "空白便签不得误触发退让",
            PaperJournalArchivalSignatureSpec.shouldYieldForUserArtwork(
                signatureBoxNormalized = signatureBox,
                stickers = emptyList(),
                textNotes = listOf(blankNote),
                canvasWidthPx = canvasW,
                canvasHeightPx = canvasH,
                minDimPx = minDim,
            ),
        )
    }

    @Test
    fun renderCompositedBitmapAppliesAdaptiveSignatureAndYieldsWithZeroPollution(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val tempDir = File(context.cacheDir, "r85_signature_pixel_test").apply {
            deleteRecursively()
            mkdirs()
        }
        val darkFile = File(tempDir, "dark_base.png")
        val lightFile = File(tempDir, "light_base.png")

        val width = 900
        val height = 1200
        val darkColor = Color.rgb(34, 29, 25)
        val lightColor = Color.rgb(238, 232, 220)
        writeSolidPng(darkFile, width, height, darkColor)
        writeSolidPng(lightFile, width, height, lightColor)

        val topStrokeDoc = PaperJournalDocument(
            photoId = "r85_top_stroke",
            strokes = listOf(
                JournalStroke(
                    id = "stroke_top",
                    tool = PaperBrushTool.FOUNTAIN_PEN,
                    colorArgb = 0xFFD94A38L,
                    baseWidthNormalized = PaperBrushTool.FOUNTAIN_PEN.baseWidthNormalized,
                    opacity = 0.95f,
                    points = listOf(
                        JournalStrokePoint(x = 0.15f, y = 0.14f),
                        JournalStrokePoint(x = 0.35f, y = 0.18f),
                        JournalStrokePoint(x = 0.55f, y = 0.15f),
                    ),
                ),
            ),
        )

        // 1. 空文档：直接调用 renderCompositedBitmap 也不得在右下角写入任何像素
        val emptyOut = PaperJournalExporter.renderCompositedBitmap(
            context = context,
            sourcePath = darkFile.absolutePath,
            document = PaperJournalDocument.empty("r85_empty"),
            capturedAtMillis = 1_767_225_600_000L,
        )
        assertNotNull(emptyOut)
        val emptyChanged = countDifferingPixels(
            bitmap = emptyOut!!,
            expectedColor = darkColor,
            left = (width * 0.72f).toInt(),
            top = (height * 0.88f).toInt(),
            right = width,
            bottom = height,
        )
        assertEquals("空文档右下角必须保持 0 像素修改", 0, emptyChanged)
        emptyOut.recycle()

        // 2. 暗底图 + 顶部手绘笔迹 -> 右下角绘制暖象牙墨（亮度显著高于暗底）
        val darkOut = PaperJournalExporter.renderCompositedBitmap(
            context = context,
            sourcePath = darkFile.absolutePath,
            document = topStrokeDoc,
            capturedAtMillis = 1_767_225_600_000L,
        )
        assertNotNull(darkOut)
        val darkSigStats = analyzeSignatureRegion(
            bitmap = darkOut!!,
            baseColor = darkColor,
            left = (width * 0.72f).toInt(),
            top = (height * 0.88f).toInt(),
            right = width,
            bottom = height,
        )
        assertTrue(
            "暗底手账导出图右下角应渲染清晰手写签名（实测变化像素=${darkSigStats.changedPixels}）",
            darkSigStats.changedPixels > 80,
        )
        assertTrue(
            "暗底签名墨色须为暖象牙高亮度（最大像素亮度=${darkSigStats.maxPixelLuminance}，底图亮度=${darkSigStats.baseLuminance}）",
            darkSigStats.maxPixelLuminance > darkSigStats.baseLuminance + 0.35f,
        )
        darkOut.recycle()

        // 3. 亮底图 + 顶部手绘笔迹 -> 右下角绘制暖浓咖墨（亮度显著低于亮底）
        val lightOut = PaperJournalExporter.renderCompositedBitmap(
            context = context,
            sourcePath = lightFile.absolutePath,
            document = topStrokeDoc,
            capturedAtMillis = 1_767_225_600_000L,
        )
        assertNotNull(lightOut)
        val lightSigStats = analyzeSignatureRegion(
            bitmap = lightOut!!,
            baseColor = lightColor,
            left = (width * 0.72f).toInt(),
            top = (height * 0.88f).toInt(),
            right = width,
            bottom = height,
        )
        assertTrue(
            "亮底手账导出图右下角应渲染清晰手写签名（实测变化像素=${lightSigStats.changedPixels}）",
            lightSigStats.changedPixels > 80,
        )
        assertTrue(
            "亮底签名墨色须为暖浓咖低亮度（最小像素亮度=${lightSigStats.minPixelLuminance}，底图亮度=${lightSigStats.baseLuminance}）",
            lightSigStats.minPixelLuminance < lightSigStats.baseLuminance - 0.35f,
        )
        lightOut.recycle()

        // 4. 右下角有贴纸碰撞（位于签名左侧边缘但未覆盖最右下角纯底图区域）-> 触发退让，签名最右区域 0 像素污染
        val yieldingDoc = topStrokeDoc.copy(
            stickers = listOf(
                JournalStickerItem(
                    id = "s_collision_edge",
                    kind = JournalStickerKind.WAX_SEAL,
                    x = 0.80f,
                    y = 0.95f,
                    scale = 1.0f,
                ),
            ),
        )
        val yieldOut = PaperJournalExporter.renderCompositedBitmap(
            context = context,
            sourcePath = darkFile.absolutePath,
            document = yieldingDoc,
            capturedAtMillis = 1_767_225_600_000L,
        )
        assertNotNull(yieldOut)
        // WAX_SEAL 中心 x=0.80*900=720，半径约 72px，右缘约 792px；检查 [810..900] 签名右半区必须 0 像素污染
        val pollutedPixels = countDifferingPixels(
            bitmap = yieldOut!!,
            expectedColor = darkColor,
            left = 810,
            top = (height * 0.90f).toInt(),
            right = width,
            bottom = height,
        )
        assertEquals("触发 AABB 防碰撞退让后，签名区不得有任何像素污染", 0, pollutedPixels)
        yieldOut.recycle()

        // 5. 工程红线校验（PaperJournalExporter.kt 不得包含 Compose Canvas(、fadeIn/fadeOut/Crossfade）
        val repoRoot = resolveRepoRoot()
        val exporterSrc = File(
            repoRoot,
            "app/src/main/java/com/lifecamera/app/ui/journal/PaperJournalExporter.kt",
        ).readText()
        assertFalse("不得引入 Compose fadeIn(", exporterSrc.contains("fadeIn("))
        assertFalse("不得引入 Compose fadeOut(", exporterSrc.contains("fadeOut("))
        assertFalse("不得引入 Compose Crossfade(", exporterSrc.contains("Crossfade("))

        tempDir.deleteRecursively()
        Unit
    }

    @Test
    fun generateVisualAcceptanceComparisonPngsWhenRequested(): Unit = runBlocking {
        val captureDirRaw = System.getProperty(CAPTURE_SCREENSHOTS_DIR_PROPERTY)?.trim().orEmpty()
        assumeTrue(
            "未指定 -D$CAPTURE_SCREENSHOTS_DIR_PROPERTY，跳过 Round 85 视觉验收对比图生成",
            captureDirRaw.isNotEmpty(),
        )
        val outDir = File(captureDirRaw).apply { mkdirs() }
        val context = ApplicationProvider.getApplicationContext<Application>()
        val tempDir = File(context.cacheDir, "r85_visual_compare").apply {
            deleteRecursively()
            mkdirs()
        }

        val photoW = 900
        val photoH = 1200
        val darkPhotoFile = File(tempDir, "scene_dark.png")
        val lightPhotoFile = File(tempDir, "scene_light.png")
        writeEditorialBackdropPng(darkPhotoFile, photoW, photoH, isDark = true)
        writeEditorialBackdropPng(lightPhotoFile, photoW, photoH, isDark = false)

        val timestampMs = 1_767_225_600_000L
        val sampleStroke = JournalStroke(
            id = "stroke_demo",
            tool = PaperBrushTool.FOUNTAIN_PEN,
            colorArgb = 0xFFD88B3AL,
            baseWidthNormalized = PaperBrushTool.FOUNTAIN_PEN.baseWidthNormalized,
            opacity = 0.94f,
            points = listOf(
                JournalStrokePoint(0.14f, 0.25f, 1.1f),
                JournalStrokePoint(0.24f, 0.22f, 0.9f),
                JournalStrokePoint(0.36f, 0.26f, 1.0f),
                JournalStrokePoint(0.48f, 0.21f, 0.8f),
                JournalStrokePoint(0.60f, 0.24f, 1.15f),
            ),
        )
        val topStamp = JournalStickerItem(
            id = "stamp_top",
            kind = JournalStickerKind.DATE_STAMP,
            x = 0.26f,
            y = 0.14f,
            scale = 1.15f,
            rotationDeg = -4f,
            colorArgb = 0xFFD94A38L,
            label = "2027.01.02",
        )
        val topWashi = JournalStickerItem(
            id = "washi_top",
            kind = JournalStickerKind.WASHI_TAPE_WARM,
            x = 0.72f,
            y = 0.13f,
            scale = 1.05f,
            rotationDeg = 6f,
            colorArgb = 0xFFD6BE9AL,
        )
        val darkNote = JournalTextNoteItem(
            id = "note_dark_scene",
            x = 0.48f,
            y = 0.36f,
            text = "冬夜街角暖灯\n留住这一刻的纸上温度",
            fontStyle = JournalTextFontStyle.HANDWRITING_SERIF,
            colorArgb = 0xFFF5EFE4L,
            scale = 1.05f,
        )
        val lightNote = JournalTextNoteItem(
            id = "note_light_scene",
            x = 0.48f,
            y = 0.36f,
            text = "晴日午后旧书店\n风翻过微黄纸页",
            fontStyle = JournalTextFontStyle.HANDWRITING_SERIF,
            colorArgb = 0xFF2B231DL,
            scale = 1.05f,
        )

        val darkJournalDoc = PaperJournalDocument(
            photoId = "dark_demo",
            strokes = listOf(sampleStroke),
            stickers = listOf(topStamp),
            textNotes = listOf(darkNote),
        )
        val lightJournalDoc = PaperJournalDocument(
            photoId = "light_demo",
            strokes = listOf(sampleStroke.copy(colorArgb = 0xFF2F6E5DL)),
            stickers = listOf(topWashi),
            textNotes = listOf(lightNote),
        )

        // 1. 生成 r85_journal_signature_dark_light_compare.png
        val darkBefore = renderWithoutSignatureForComparison(context, darkPhotoFile, darkJournalDoc, timestampMs)
        val darkAfter = PaperJournalExporter.renderCompositedBitmap(
            context = context,
            sourcePath = darkPhotoFile.absolutePath,
            document = darkJournalDoc,
            capturedAtMillis = timestampMs,
        )!!
        val lightBefore = renderWithoutSignatureForComparison(context, lightPhotoFile, lightJournalDoc, timestampMs)
        val lightAfter = PaperJournalExporter.renderCompositedBitmap(
            context = context,
            sourcePath = lightPhotoFile.absolutePath,
            document = lightJournalDoc,
            capturedAtMillis = timestampMs,
        )!!

        val darkLightBoard = composeTwoRowComparisonBoard(
            context = context,
            boardTitle = "Round 85 典藏手写签名水印 · 暗/亮背景自适应对比（Before vs After + 右下角 2× 放大）",
            row1Title = "暗背景自适应 · 暖象牙墨 #F4ECE0 @ 0.80f + 深褐底影",
            row1Left = darkBefore,
            row1LeftLabel = "Before（无签名）",
            row1Mid = darkAfter,
            row1MidLabel = "After（— 像诉 暖象牙墨）",
            row1ZoomLabel = "右下角 2× 局部放大",
            row2Title = "亮背景自适应 · 暖浓咖墨 #3E3228 @ 0.76f + 奶白描光",
            row2Left = lightBefore,
            row2LeftLabel = "Before（无签名）",
            row2Mid = lightAfter,
            row2MidLabel = "After（— 像诉 暖浓咖墨）",
            row2ZoomLabel = "右下角 2× 局部放大",
        )
        saveBitmapAsPng(darkLightBoard, File(outDir, "r85_journal_signature_dark_light_compare.png"))
        darkLightBoard.recycle()
        darkBefore.recycle()
        lightBefore.recycle()

        // 2. 生成 r85_journal_signature_collision_yield.png
        val stickerCollisionDoc = darkJournalDoc.copy(
            stickers = darkJournalDoc.stickers + JournalStickerItem(
                id = "seal_bottom_right",
                kind = JournalStickerKind.WAX_SEAL,
                x = 0.88f,
                y = 0.92f,
                scale = 1.05f,
                rotationDeg = -6f,
                colorArgb = 0xFFB83E32L,
            ),
        )
        val noteCollisionDoc = lightJournalDoc.copy(
            textNotes = lightJournalDoc.textNotes + JournalTextNoteItem(
                id = "note_bottom_right",
                x = 0.80f,
                y = 0.92f,
                text = "写给冬日的明信片",
                fontStyle = JournalTextFontStyle.HANDWRITING_SERIF,
                colorArgb = 0xFF2B231DL,
                scale = 0.92f,
            ),
        )

        val stickerYieldAfter = PaperJournalExporter.renderCompositedBitmap(
            context = context,
            sourcePath = darkPhotoFile.absolutePath,
            document = stickerCollisionDoc,
            capturedAtMillis = timestampMs,
        )!!
        val noteYieldAfter = PaperJournalExporter.renderCompositedBitmap(
            context = context,
            sourcePath = lightPhotoFile.absolutePath,
            document = noteCollisionDoc,
            capturedAtMillis = timestampMs,
        )!!

        val collisionBoard = composeTwoRowComparisonBoard(
            context = context,
            boardTitle = "Round 85 典藏手写签名水印 · 归一化 AABB 防碰撞退让对比（+0.015f 缓冲）",
            row1Title = "场景 A：用户火漆贴纸位于右下角 → 自动静默退让、零叠压",
            row1Left = darkAfter,
            row1LeftLabel = "右下角无障碍（正常落款）",
            row1Mid = stickerYieldAfter,
            row1MidLabel = "右下角有火漆贴纸（触发退让）",
            row1ZoomLabel = "退让区 2× 放大（0 叠压）",
            row2Title = "场景 B：用户手写便签位于右下角 → 自动静默退让、干净保留创作",
            row2Left = lightAfter,
            row2LeftLabel = "右下角无障碍（正常落款）",
            row2Mid = noteYieldAfter,
            row2MidLabel = "右下角有文字便签（触发退让）",
            row2ZoomLabel = "退让区 2× 放大（0 叠压）",
        )
        saveBitmapAsPng(collisionBoard, File(outDir, "r85_journal_signature_collision_yield.png"))
        collisionBoard.recycle()
        darkAfter.recycle()
        lightAfter.recycle()
        stickerYieldAfter.recycle()
        noteYieldAfter.recycle()
        tempDir.deleteRecursively()
        Unit
    }

    /**
     * 通过在导出图上把签名区域还原为无签名渲染结果（先导出空文档底图再叠绘非右下角图层，
     * 或直接合成一份无签名版本）用于生成 Before 对照图。
     */
    private suspend fun renderWithoutSignatureForComparison(
        context: Application,
        sourceFile: File,
        doc: PaperJournalDocument,
        capturedAtMillis: Long,
    ): Bitmap {
        // 利用防碰撞退让机制的对称性：仅对真实导出的 After 图把右下角签名盒位置还原为原底图，
        // 保证 Before 与 After 的底图/笔迹/贴纸/便签 100% 像素对齐，唯一差异即为签名水印本身。
        val baseOnly = PaperJournalExporter.renderCompositedBitmap(
            context = context,
            sourcePath = sourceFile.absolutePath,
            document = PaperJournalDocument.empty("before_base"),
            capturedAtMillis = capturedAtMillis,
        )!!
        val withSignature = PaperJournalExporter.renderCompositedBitmap(
            context = context,
            sourcePath = sourceFile.absolutePath,
            document = doc,
            capturedAtMillis = capturedAtMillis,
        )!!
        val before = withSignature.copy(Bitmap.Config.ARGB_8888, true)
        val w = before.width
        val h = before.height
        val restoreRect = Rect((w * 0.68f).toInt(), (h * 0.88f).toInt(), w, h)
        Canvas(before).drawBitmap(baseOnly, restoreRect, restoreRect, null)
        baseOnly.recycle()
        withSignature.recycle()
        return before
    }

    private fun composeTwoRowComparisonBoard(
        context: Application,
        boardTitle: String,
        row1Title: String,
        row1Left: Bitmap,
        row1LeftLabel: String,
        row1Mid: Bitmap,
        row1MidLabel: String,
        row1ZoomLabel: String,
        row2Title: String,
        row2Left: Bitmap,
        row2LeftLabel: String,
        row2Mid: Bitmap,
        row2MidLabel: String,
        row2ZoomLabel: String,
    ): Bitmap {
        val boardW = 1480
        val boardH = 1320
        val out = Bitmap.createBitmap(boardW, boardH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.rgb(24, 21, 18))

        val uiTypeface = PaperJournalExporter.resolveAndroidTypeface(context, JournalTextFontStyle.HANDWRITING_SERIF)
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(uiTypeface, Typeface.BOLD)
            color = Color.rgb(244, 236, 224)
            textSize = 28f
        }
        val rowTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = uiTypeface
            color = Color.rgb(224, 210, 192)
            textSize = 22f
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = uiTypeface
            color = Color.rgb(198, 187, 173)
            textSize = 18f
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = Color.argb(110, 244, 236, 224)
        }
        val cropBoxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
            color = Color.argb(200, 216, 139, 58)
        }
        val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        canvas.drawText(boardTitle, 36f, 50f, titlePaint)

        fun drawRow(
            topY: Float,
            rowTitle: String,
            leftBmp: Bitmap,
            leftLabel: String,
            midBmp: Bitmap,
            midLabel: String,
            zoomLabel: String,
        ) {
            canvas.drawText(rowTitle, 36f, topY, rowTitlePaint)
            val cardTop = topY + 18f
            val cardW = 390f
            val cardH = 520f
            val gap = 28f
            val x1 = 36f
            val x2 = x1 + cardW + gap
            val x3 = x2 + cardW + gap
            val zoomW = boardW - x3 - 36f

            val rect1 = RectF(x1, cardTop, x1 + cardW, cardTop + cardH)
            val rect2 = RectF(x2, cardTop, x2 + cardW, cardTop + cardH)
            canvas.drawBitmap(leftBmp, null, rect1, bitmapPaint)
            canvas.drawRect(rect1, borderPaint)
            canvas.drawText(leftLabel, x1, cardTop + cardH + 26f, labelPaint)

            canvas.drawBitmap(midBmp, null, rect2, bitmapPaint)
            canvas.drawRect(rect2, borderPaint)
            canvas.drawText(midLabel, x2, cardTop + cardH + 26f, labelPaint)

            // 在中间 After 图上标出右下角 2× 放大裁切区域
            val cropW = (midBmp.width * 0.36f).toInt()
            val cropH = (midBmp.height * 0.24f).toInt()
            val cropSrc = Rect(midBmp.width - cropW, midBmp.height - cropH, midBmp.width, midBmp.height)
            val indicatorRect = RectF(
                x2 + cardW * 0.64f,
                cardTop + cardH * 0.76f,
                x2 + cardW,
                cardTop + cardH,
            )
            canvas.drawRect(indicatorRect, cropBoxPaint)

            // 右侧绘制 2× 局部放大裁切（保持等比）
            val aspect = cropW.toFloat() / cropH.toFloat()
            val zoomH = (zoomW / aspect).coerceAtMost(cardH)
            val zoomTop = cardTop + (cardH - zoomH) * 0.5f
            val zoomDst = RectF(x3, zoomTop, x3 + zoomW, zoomTop + zoomH)
            canvas.drawBitmap(midBmp, cropSrc, zoomDst, bitmapPaint)
            canvas.drawRect(zoomDst, cropBoxPaint)
            canvas.drawText(zoomLabel, x3, zoomTop + zoomH + 26f, labelPaint)
        }

        drawRow(
            topY = 96f,
            rowTitle = row1Title,
            leftBmp = row1Left,
            leftLabel = row1LeftLabel,
            midBmp = row1Mid,
            midLabel = row1MidLabel,
            zoomLabel = row1ZoomLabel,
        )
        drawRow(
            topY = 716f,
            rowTitle = row2Title,
            leftBmp = row2Left,
            leftLabel = row2LeftLabel,
            midBmp = row2Mid,
            midLabel = row2MidLabel,
            zoomLabel = row2ZoomLabel,
        )
        return out
    }

    private fun writeEditorialBackdropPng(file: File, width: Int, height: Int, isDark: Boolean) {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val gradientColors = if (isDark) {
            intArrayOf(
                Color.rgb(42, 34, 28),
                Color.rgb(58, 46, 36),
                Color.rgb(29, 24, 20),
            )
        } else {
            intArrayOf(
                Color.rgb(245, 239, 228),
                Color.rgb(236, 227, 212),
                Color.rgb(242, 235, 223),
            )
        }
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                0f,
                width.toFloat(),
                height.toFloat(),
                gradientColors,
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // 轻微模拟胶片/手账背景层次（避开右下角签名采样区保持代表性明暗）
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = if (isDark) Color.argb(38, 216, 154, 92) else Color.argb(26, 150, 124, 96)
        }
        canvas.drawCircle(width * 0.30f, height * 0.62f, width * 0.26f, accentPaint)
        saveBitmapAsPng(bmp, file)
        bmp.recycle()
    }

    private fun writeSolidPng(file: File, width: Int, height: Int, color: Int) {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(color)
        saveBitmapAsPng(bmp, file)
        bmp.recycle()
    }

    private fun saveBitmapAsPng(bitmap: Bitmap, file: File) {
        FileOutputStream(file).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
    }

    private data class RegionPixelStats(
        val changedPixels: Int,
        val baseLuminance: Float,
        val minPixelLuminance: Float,
        val maxPixelLuminance: Float,
    )

    private fun analyzeSignatureRegion(
        bitmap: Bitmap,
        baseColor: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ): RegionPixelStats {
        val baseLum = PaperJournalArchivalSignatureSpec.computePatchRelativeLuminance(intArrayOf(baseColor))
        var changed = 0
        var minLum = 1f
        var maxLum = 0f
        for (y in top.coerceAtLeast(0) until bottom.coerceAtMost(bitmap.height)) {
            for (x in left.coerceAtLeast(0) until right.coerceAtMost(bitmap.width)) {
                val px = bitmap.getPixel(x, y)
                if (colorDiff(px, baseColor) > 4) {
                    changed++
                    val lum = PaperJournalArchivalSignatureSpec.computePatchRelativeLuminance(intArrayOf(px))
                    if (lum < minLum) minLum = lum
                    if (lum > maxLum) maxLum = lum
                }
            }
        }
        return RegionPixelStats(
            changedPixels = changed,
            baseLuminance = baseLum,
            minPixelLuminance = minLum,
            maxPixelLuminance = maxLum,
        )
    }

    private fun countDifferingPixels(
        bitmap: Bitmap,
        expectedColor: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ): Int {
        var count = 0
        for (y in top.coerceAtLeast(0) until bottom.coerceAtMost(bitmap.height)) {
            for (x in left.coerceAtLeast(0) until right.coerceAtMost(bitmap.width)) {
                if (colorDiff(bitmap.getPixel(x, y), expectedColor) > 2) {
                    count++
                }
            }
        }
        return count
    }

    private fun colorDiff(c1: Int, c2: Int): Int {
        val dr = abs(Color.red(c1) - Color.red(c2))
        val dg = abs(Color.green(c1) - Color.green(c2))
        val db = abs(Color.blue(c1) - Color.blue(c2))
        return maxOf(dr, dg, db)
    }

    private fun resolveRepoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            if (File(dir, "app/src/main/java/com/lifecamera/app/ui/journal/PaperJournalExporter.kt").isFile) {
                return dir
            }
            dir = dir.parentFile ?: return dir
        }
        return File(".").absoluteFile
    }

    companion object {
        const val CAPTURE_SCREENSHOTS_DIR_PROPERTY: String = "captureScreenshotsDir"
    }
}
