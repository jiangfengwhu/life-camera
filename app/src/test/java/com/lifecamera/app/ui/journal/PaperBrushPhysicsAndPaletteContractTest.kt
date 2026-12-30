package com.lifecamera.app.ui.journal

import androidx.compose.ui.graphics.Color
import com.lifecamera.app.data.PaperJournalStorage
import com.lifecamera.app.data.PhotoAmbientPalette
import com.lifecamera.app.ui.museum.AmbientAuraInterpolationContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.math.sqrt

/**
 * 第 86 轮：iOS Paper 手账画具微物理升维单元测试：
 * - 贝塞尔中点平滑与速度笔锋渐变（含 NaN / Infinity / 单点 / 重合点防御、5 支画具专属物理配置与钢笔尖锋收尾）；
 * - 三档笔触粗细倍率（FINE / MEDIUM / BOLD）与旧版第 80/83/84 轮 JSON 向后兼容反序列化；
 * - OKLab 照片主色自适应 3 色提取去重与对比度钳制（含纯黑、纯白、重复色、脏色与 12 色融合盘）；
 * - 三端一致渲染契约（编辑画布 / 首页画框只读叠层 / 高清离线导出）与源码零 fadeIn / fadeOut / Crossfade 审计。
 */
class PaperBrushPhysicsAndPaletteContractTest {

    @get:Rule
    val tempFolder: TemporaryFolder = TemporaryFolder()

    @Test
    fun bezierMidpointSmoothingAndVelocityTaperDefendNonFiniteAndDuplicatePoints() {
        // 1. 5 支画具物理档案完备性校验
        for (tool in PaperBrushTool.entries) {
            val profile = PaperCalligraphyStrokeSpec.profileFor(tool)
            assertEquals(tool, profile.tool)
            assertTrue("低通系数必须在 (0, 1]", profile.velocitySmoothingAlpha in 0.05f..1.0f)
        }
        val fountainProfile = PaperCalligraphyStrokeSpec.profileFor(PaperBrushTool.FOUNTAIN_PEN)
        assertTrue("钢笔必须具备起笔尖锋渐变", fountainProfile.taperStartFraction > 0f && fountainProfile.taperStartMinRatio < 0.8f)
        assertTrue("钢笔必须具备收笔尖锋渐变", fountainProfile.taperEndFraction > 0f && fountainProfile.taperEndMinRatio < 0.6f)

        val pencilProfile = PaperCalligraphyStrokeSpec.profileFor(PaperBrushTool.PENCIL)
        assertTrue("铅笔必须定义纸齿微颗粒密度与分布参数", pencilProfile.grainDensity >= 1 && pencilProfile.grainSpreadRatio > 0f)

        val watercolorProfile = PaperCalligraphyStrokeSpec.profileFor(PaperBrushTool.WATERCOLOR)
        assertTrue("水彩必须定义 Wet-Edge 外缘色素沉积参数", watercolorProfile.wetEdgeAlphaScale > 0f && watercolorProfile.wetEdgeWidthScale > 1f)

        // 2. 钢笔速度低通滤波：高速变细、低速丰润，且防御 NaN/Infinity
        val slowRatio = PaperCalligraphyStrokeSpec.computeVelocityWidthRatio(
            tool = PaperBrushTool.FOUNTAIN_PEN,
            velocityPxPerSec = 40f,
            previousWidthRatio = 1.0f,
        )
        val fastRatio = PaperCalligraphyStrokeSpec.computeVelocityWidthRatio(
            tool = PaperBrushTool.FOUNTAIN_PEN,
            velocityPxPerSec = 2600f,
            previousWidthRatio = 1.0f,
        )
        assertTrue("钢笔低速应粗于高速 ($slowRatio > $fastRatio)", slowRatio > fastRatio)

        val nanRatio = PaperCalligraphyStrokeSpec.computeVelocityWidthRatio(
            tool = PaperBrushTool.FOUNTAIN_PEN,
            velocityPxPerSec = Float.NaN,
            previousWidthRatio = Float.POSITIVE_INFINITY,
        )
        assertTrue("非有限速度输入必须产出合法有限宽比", nanRatio.isFinite() && nanRatio in 0.25f..2.5f)

        // 3. 含 NaN / Infinity 与重复重合点的触控点清洗去重 + 二次贝塞尔中点分段 + 钢笔起收笔尖锋
        val rawPoints = listOf(
            JournalStrokePoint(0.10f, 0.20f, 1.0f, 10L),
            JournalStrokePoint(0.10f, 0.20f, 1.0f, 12L), // 重复重合点
            JournalStrokePoint(Float.NaN, 0.30f, 1.0f, 14L), // 脏点
            JournalStrokePoint(0.25f, 0.35f, 1.1f, 20L),
            JournalStrokePoint(0.42f, 0.45f, 1.0f, 35L),
            JournalStrokePoint(0.60f, 0.50f, 0.9f, 50L),
            JournalStrokePoint(0.78f, 0.58f, 0.85f, 65L),
            JournalStrokePoint(0.90f, 0.65f, 0.80f, 80L),
            JournalStrokePoint(Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NaN, 90L), // 脏点
        )
        val geometry = PaperCalligraphyStrokeSpec.buildCalligraphyStrokeGeometry(
            points = rawPoints,
            tool = PaperBrushTool.FOUNTAIN_PEN,
            baseWidthNormalized = PaperBrushTool.FOUNTAIN_PEN.baseWidthNormalized,
            weightMultiplier = PaperStrokeWeightPreset.MEDIUM.multiplier,
        )
        assertFalse("有效多点笔迹不应被误判为单点", geometry.isSingleDot)
        assertEquals("应剔除脏点与重复重合点，剩余 6 个干净点", 6, geometry.sanitizedPoints.size)
        assertTrue("多点笔迹应生成二次贝塞尔中点分段", geometry.segments.size >= 5)

        // 所有段坐标与宽比均为有限合法值
        for (seg in geometry.segments) {
            assertTrue(seg.startX.isFinite() && seg.startX in 0f..1f)
            assertTrue(seg.startY.isFinite() && seg.startY in 0f..1f)
            assertTrue(seg.ctrlX.isFinite() && seg.ctrlX in 0f..1f)
            assertTrue(seg.ctrlY.isFinite() && seg.ctrlY in 0f..1f)
            assertTrue(seg.endX.isFinite() && seg.endX in 0f..1f)
            assertTrue(seg.endY.isFinite() && seg.endY in 0f..1f)
            assertTrue(seg.widthRatio.isFinite() && seg.widthRatio > 0f)
        }

        // 钢笔起笔段与收笔尾段应自然尖锋变细（小于中段主体宽度）
        val firstSeg = geometry.segments.first()
        val midSeg = geometry.segments[geometry.segments.size / 2]
        val lastSeg = geometry.segments.last()
        assertTrue("钢笔起笔尖锋应细于中段 (${firstSeg.widthRatio} < ${midSeg.widthRatio})", firstSeg.widthRatio < midSeg.widthRatio)
        assertTrue("钢笔收笔尖锋应细于中段 (${lastSeg.widthRatio} < ${midSeg.widthRatio})", lastSeg.widthRatio < midSeg.widthRatio)

        // 4. 单点与全重合点防御：安全收敛为 SingleDot
        val singleDotGeo = PaperCalligraphyStrokeSpec.buildCalligraphyStrokeGeometry(
            points = listOf(
                JournalStrokePoint(0.5f, 0.5f, 1.0f, 10L),
                JournalStrokePoint(0.5001f, 0.5001f, 1.0f, 12L),
                JournalStrokePoint(0.5f, 0.5f, 1.0f, 14L),
            ),
            tool = PaperBrushTool.FOUNTAIN_PEN,
            baseWidthNormalized = PaperBrushTool.FOUNTAIN_PEN.baseWidthNormalized,
        )
        assertTrue("全重合采样点应安全收敛为单点", singleDotGeo.isSingleDot)
        assertEquals(1, singleDotGeo.sanitizedPoints.size)
        assertTrue(singleDotGeo.segments.isEmpty())

        // 5. 水彩多层透明参数包含外缘 Wet-Edge 沉积
        val wcLayers = PaperCalligraphyStrokeSpec.computeWatercolorLayers(
            baseWidthPx = 40f,
            opacity = PaperBrushTool.WATERCOLOR.defaultOpacity,
            averageWidthRatio = 1.15f,
        )
        assertEquals("水彩应包含 4 层柔边与 Wet-Edge 参数", 4, wcLayers.size)
        assertTrue("水彩必须包含 Wet-Edge 沉积层", wcLayers.any { it.isWetEdge })
        assertTrue("所有水彩层宽度与透明度必须为正有限值", wcLayers.all { it.widthPx.isFinite() && it.widthPx > 0f && it.alpha in 0.01f..1f })
    }

    @Test
    fun strokeWeightPresetsScalePredictablyAndLegacyJsonDeserializesWithDefaultOneX() {
        assertEquals(0.72f, PaperStrokeWeightPreset.FINE.multiplier, 0.0001f)
        assertEquals(1.00f, PaperStrokeWeightPreset.MEDIUM.multiplier, 0.0001f)
        assertEquals(1.42f, PaperStrokeWeightPreset.BOLD.multiplier, 0.0001f)

        val minDim = 1080f
        val baseNorm = PaperBrushTool.FOUNTAIN_PEN.baseWidthNormalized
        val finePx = PaperCalligraphyStrokeSpec.computeEffectiveBaseWidthPx(baseNorm, PaperStrokeWeightPreset.FINE.multiplier, minDim)
        val medPx = PaperCalligraphyStrokeSpec.computeEffectiveBaseWidthPx(baseNorm, PaperStrokeWeightPreset.MEDIUM.multiplier, minDim)
        val boldPx = PaperCalligraphyStrokeSpec.computeEffectiveBaseWidthPx(baseNorm, PaperStrokeWeightPreset.BOLD.multiplier, minDim)
        assertTrue("细档应细于中档 ($finePx < $medPx)", finePx < medPx)
        assertTrue("粗档应粗于中档 ($boldPx > $medPx)", boldPx > medPx)
        assertEquals(medPx * 0.72f, finePx, 0.05f)
        assertEquals(medPx * 1.42f, boldPx, 0.05f)

        // NaN / Infinity / 负值倍率安全清洗回退至 1.0f
        assertEquals(1.0f, PaperStrokeWeightPreset.sanitizeWeightMultiplier(Float.NaN), 0.0001f)
        assertEquals(1.0f, PaperStrokeWeightPreset.sanitizeWeightMultiplier(Float.POSITIVE_INFINITY), 0.0001f)
        assertEquals(1.0f, PaperStrokeWeightPreset.sanitizeWeightMultiplier(-2.0f), 0.0001f)

        // 旧版第 80/83/84 轮 JSON（不含 weightMultiplier 字段）必须 100% 向后兼容反序列化为 1.0f
        val baseDir = tempFolder.newFolder("legacy_weight_compat")
        val legacyJson = """
            {
              "version": 1,
              "photoId": "legacy_photo_84",
              "strokes": [
                {
                  "id": "s_old",
                  "tool": "FOUNTAIN_PEN",
                  "colorArgb": 4294307556,
                  "baseWidthNormalized": 0.0085,
                  "opacity": 0.96,
                  "points": [
                    {"x": 0.15, "y": 0.25, "widthRatio": 1.0, "timestampMs": 100},
                    {"x": 0.75, "y": 0.65, "widthRatio": 0.8, "timestampMs": 160}
                  ]
                }
              ],
              "updatedAtMillis": 1798600000000
            }
        """.trimIndent()
        PaperJournalStorage.resolveDocumentFile(baseDir, "legacy_photo_84").writeText(legacyJson, Charsets.UTF_8)

        val loadedLegacy = PaperJournalStorage.loadDocumentSync(baseDir, "legacy_photo_84")
        assertEquals(1, loadedLegacy.strokes.size)
        assertEquals("旧版 JSON 缺失 weightMultiplier 时必须默认 1.0f", 1.0f, loadedLegacy.strokes[0].weightMultiplier, 0.0001f)

        // 新版含粗细倍率笔迹原子写入与往返读回保真
        val boldStroke = PaperStroke(
            id = "s_bold",
            tool = PaperBrushTool.WATERCOLOR,
            colorArgb = PAPER_INK_PALETTE[3].argb,
            baseWidthNormalized = PaperBrushTool.WATERCOLOR.baseWidthNormalized,
            opacity = PaperBrushTool.WATERCOLOR.defaultOpacity,
            points = listOf(
                JournalStrokePoint(0.2f, 0.2f, 1.0f, 10L),
                JournalStrokePoint(0.8f, 0.8f, 1.1f, 60L),
            ),
            weightMultiplier = PaperStrokeWeightPreset.BOLD.multiplier,
        )
        val saved = PaperJournalStorage.saveDocumentSync(
            baseDir,
            PaperJournalDocument(photoId = "photo_86_bold", strokes = listOf(boldStroke)),
        )
        assertTrue(saved)
        val reloaded = PaperJournalStorage.loadDocumentSync(baseDir, "photo_86_bold")
        assertEquals(PaperStrokeWeightPreset.BOLD.multiplier, reloaded.strokes[0].weightMultiplier, 0.0001f)
    }

    @Test
    fun oklabPhotoAdaptivePaletteExtractsThreeDistinctHighReadabilityInksAndMergesToTwelve() {
        val extremeCases = listOf(
            // 纯黑 / 极暗照片
            listOf(0xFF000000.toInt(), 0xFF050506.toInt(), 0xFF0A0A0C.toInt()),
            // 纯白 / 过曝照片
            listOf(0xFFFFFFFF.toInt(), 0xFFFAFAFA.toInt(), 0xFFF2F2F2.toInt()),
            // 完全相同的 3 个种子（测试去重与层次拉升）
            listOf(0xFF446688.toInt(), 0xFF446688.toInt(), 0xFF446688.toInt()),
            // 暗黄绿/泥棕易发脏照片
            listOf(0xFF3E421F.toInt(), 0xFF4A4826.toInt(), 0xFF2D3118.toInt()),
            // 空种子列表
            emptyList(),
        )

        for (seeds in extremeCases) {
            val extracted = PaperPhotoAdaptivePaletteSpec.extractAdaptiveInkColorsFromArgb(seeds)
            assertEquals("必须始终提取恰好 3 枚照片自适应墨水色票", 3, extracted.size)

            // 每枚色票均须满足不透明、高可读 OKLab 明度与彩度钳制
            for (argb in extracted) {
                val alpha = (argb ushr 24) and 0xFFL
                assertEquals("墨水色票必须为完全不透明 ARGB", 0xFFL, alpha)
                val ok = AmbientAuraInterpolationContract.argbToOklab(argb.toInt())
                assertTrue(
                    "OKLab 明度必须落在高可读安全区间 [${PaperPhotoAdaptivePaletteSpec.MIN_INK_OKLAB_L - 0.04f}, ${PaperPhotoAdaptivePaletteSpec.MAX_INK_OKLAB_L + 0.04f}], 实际=${ok.l}",
                    ok.l in (PaperPhotoAdaptivePaletteSpec.MIN_INK_OKLAB_L - 0.04f)..(PaperPhotoAdaptivePaletteSpec.MAX_INK_OKLAB_L + 0.04f),
                )
                val chroma = sqrt(ok.a * ok.a + ok.b * ok.b)
                assertTrue(
                    "OKLab 彩度不得过灰过脏或荧光溢出, 实际=$chroma",
                    chroma in 0.03f..(PaperPhotoAdaptivePaletteSpec.MAX_INK_OKLAB_CHROMA + 0.03f),
                )
            }

            // 3 枚色票两两去重且具备明确感知区分度
            for (i in 0 until extracted.size) {
                for (j in i + 1 until extracted.size) {
                    val dist = PaperPhotoAdaptivePaletteSpec.oklabDistanceBetweenArgb(extracted[i], extracted[j])
                    assertTrue(
                        "3 枚照片自适应墨水色票必须彼此有清晰 OKLab 区分度 ($dist >= 0.08)",
                        dist >= 0.08f,
                    )
                }
            }
        }

        // 与 9 色经典无印墨水盘前置融合共 12 色，且 UI 状态平滑保持原有已选经典墨水不跳变
        val paletteFromAmbient = PaperPhotoAdaptivePaletteSpec.extractAdaptiveInkColorsFromPalette(
            PhotoAmbientPalette(
                primaryColor = Color(0xFF8C4A32),
                secondaryColor = Color(0xFF28485C),
                accentGlowColor = Color(0xFFB58C52),
            ),
        )
        val merged = PaperPhotoAdaptivePaletteSpec.mergeWithClassicPalette(paletteFromAmbient)
        assertEquals("3 枚照片取色 + 9 枚经典墨水应共 12 色", 12, merged.size)
        assertTrue(PaperPhotoAdaptivePaletteSpec.isPhotoAdaptiveSwatch(merged[0]))
        assertTrue(PaperPhotoAdaptivePaletteSpec.isPhotoAdaptiveSwatch(merged[1]))
        assertTrue(PaperPhotoAdaptivePaletteSpec.isPhotoAdaptiveSwatch(merged[2]))
        assertFalse(PaperPhotoAdaptivePaletteSpec.isPhotoAdaptiveSwatch(merged[3]))

        val baseState = PaperJournalUiState() // 默认 selectedInkIndex = 1（暖象牙）
        assertEquals("暖象牙", baseState.activeInk.name)
        val withAdaptive = baseState.withPhotoAdaptiveColors(paletteFromAmbient)
        assertEquals(12, withAdaptive.allInkSwatches.size)
        assertEquals("注入照片取色后原选中经典墨水应平滑保持为暖象牙", "暖象牙", withAdaptive.activeInk.name)
        assertEquals("选中前置第 0 枚应为取自画面的画面主色", "画面主色", withAdaptive.selectInk(0).activeInk.name)
        assertEquals(
            PaperStrokeWeightPreset.BOLD,
            withAdaptive.selectStrokeWeight(PaperStrokeWeightPreset.BOLD).strokeWeightPreset,
        )
    }

    @Test
    fun threeWayRenderConsistencyAndZeroFadeSourceAuditPass() {
        val auditedFiles = listOf(
            "src/main/java/com/lifecamera/app/ui/journal/PaperBrushPhysicsAndPaletteContract.kt",
            "src/main/java/com/lifecamera/app/ui/journal/PaperJournalContract.kt",
            "src/main/java/com/lifecamera/app/ui/journal/PaperJournalCanvasOverlay.kt",
            "src/main/java/com/lifecamera/app/ui/journal/PaperJournalExporter.kt",
            "src/main/java/com/lifecamera/app/ui/journal/PaperToolTray.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
        )
        for (path in auditedFiles) {
            val file = File(path)
            assertTrue("源码文件必须存在: $path", file.exists())
            val src = file.readText(Charsets.UTF_8)
            assertFalse("$path 严禁使用 fadeIn(", src.contains("fadeIn("))
            assertFalse("$path 严禁使用 fadeOut(", src.contains("fadeOut("))
            assertFalse("$path 严禁使用 Crossfade(", src.contains("Crossfade("))
        }

        // 三端一致渲染契约审计：编辑画布、只读画框与离线导出均接入 PaperCalligraphyStrokeSpec 与 weightMultiplier
        val overlaySrc = File("src/main/java/com/lifecamera/app/ui/journal/PaperJournalCanvasOverlay.kt").readText()
        assertTrue("PaperJournalCanvasOverlay 必须调用 PaperCalligraphyStrokeSpec.buildCalligraphyStrokeGeometry", overlaySrc.contains("PaperCalligraphyStrokeSpec.buildCalligraphyStrokeGeometry("))
        assertTrue("PaperJournalCanvasOverlay 必须调用 PaperCalligraphyStrokeSpec.computeEffectiveBaseWidthPx", overlaySrc.contains("PaperCalligraphyStrokeSpec.computeEffectiveBaseWidthPx("))
        assertTrue("PaperJournalCanvasOverlay 必须调用 PaperCalligraphyStrokeSpec.computeWatercolorLayers", overlaySrc.contains("PaperCalligraphyStrokeSpec.computeWatercolorLayers("))
        assertTrue("PaperJournalCanvasOverlay 必须接入 weightMultiplier", overlaySrc.contains("weightMultiplier ="))
        // 编辑画布 + Rewind 弧形指示器 + 只读画框三处均使用 drawWithCache 零每帧分配
        val drawWithCacheCount = Regex("drawWithCache").findAll(overlaySrc).count()
        assertTrue("PaperJournalCanvasOverlay 含编辑画布与只读画框至少 3 处 drawWithCache ($drawWithCacheCount)", drawWithCacheCount >= 3)

        val exporterSrc = File("src/main/java/com/lifecamera/app/ui/journal/PaperJournalExporter.kt").readText()
        assertTrue("PaperJournalExporter 必须调用 PaperCalligraphyStrokeSpec.buildCalligraphyStrokeGeometry", exporterSrc.contains("PaperCalligraphyStrokeSpec.buildCalligraphyStrokeGeometry("))
        assertTrue("PaperJournalExporter 必须调用 PaperCalligraphyStrokeSpec.computeEffectiveBaseWidthPx", exporterSrc.contains("PaperCalligraphyStrokeSpec.computeEffectiveBaseWidthPx("))
        assertTrue("PaperJournalExporter 必须调用 PaperCalligraphyStrokeSpec.computeWatercolorLayers", exporterSrc.contains("PaperCalligraphyStrokeSpec.computeWatercolorLayers("))
        assertTrue("PaperJournalExporter 必须接入 stroke.weightMultiplier", exporterSrc.contains("stroke.weightMultiplier"))

        val traySrc = File("src/main/java/com/lifecamera/app/ui/journal/PaperToolTray.kt").readText()
        assertTrue("PaperToolTray 必须使用 uiState.allInkSwatches 融合照片取色", traySrc.contains("uiState.allInkSwatches"))
        assertTrue("PaperToolTray 必须接入 PaperStrokeWeightPreset 三档切换", traySrc.contains("PaperStrokeWeightPreset.entries"))
        assertTrue("PaperToolTray 必须接入 PaperPhotoAdaptivePaletteSpec.isPhotoAdaptiveSwatch", traySrc.contains("PaperPhotoAdaptivePaletteSpec.isPhotoAdaptiveSwatch"))

        val detailSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").readText()
        assertTrue("MuseumExhibitDetailScreen 必须异步提取照片自适应 OKLab 墨水色票", detailSrc.contains("PaperPhotoAdaptivePaletteSpec.extractAdaptiveInkColorsFromPalette"))
        assertTrue("MuseumExhibitDetailScreen 必须透传 strokeWeightPreset 至画布", detailSrc.contains("strokeWeightPreset = journalUiState.strokeWeightPreset"))
        assertTrue("MuseumExhibitDetailScreen 必须接入 onSelectStrokeWeight", detailSrc.contains("onSelectStrokeWeight ="))

        val proguardSrc = File("proguard-rules.pro").readText()
        assertTrue("proguard-rules.pro 必须保活 PaperStrokeWeightPreset", proguardSrc.contains("PaperStrokeWeightPreset"))
    }
}
