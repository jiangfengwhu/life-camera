package com.lifecamera.app.ui.museum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * 第 77 轮杂志风展品详情页光学放大镜惯性阻尼、材质色票切换微物理与出版级 Colophon 排印精修契约单元测试：
 * 1. 校验光学放大镜 `1.0f..3.5f` 缩放钳位、边界橡胶阻尼单调有界、眉标/正文区连续物理退隐及渐晕上限 `<= 0.14f`；
 * 2. 校验黑胡桃木 / 阳极黑曜石 / 拉丝青铜三枚无容器色票选中态双环精工微光、按压微缩 `0.92f..1.0f`、未选态哑光收敛与 `>= 48dp` 触控热区守卫；
 * 3. 校验出版级 Colophon `PLATE 01`、`tnum` 标记、空字段悬孤中点 `·` 防御、`< 10mm` 与 `> 600mm` 异常焦段净化、日期时间戳与超长随记防撑破版心，以及「无印相机」品牌统一；
 * 4. 校验 `THERMAL_GUARD` 热降级路径与 `NaN` / `Infinity` / 负值全面防御；
 * 5. 校验 `MuseumExhibitDetailScreen.kt` 与 `ExhibitEditorialMicroCraftContract.kt` 源码零 `fadeIn`/`fadeOut`/`Crossfade`、零旧品牌名残留与 `drawWithCache` 接线。
 */
class ExhibitEditorialMicroCraftContractTest {

    private val contract = ExhibitEditorialMicroCraftContract

    @Test
    fun loupeOpticsSpecEnforcesZoomClampRubberDampingRetreatAndVignetteCap() {
        // 1. 基准 1.0x 未放大态：退隐归零、眉标与正文全不透明、渐晕严格为 0
        val rest = contract.computeEditorialLoupeOpticsSpec(
            zoomScale = 1.0f,
            overscrollDistancePx = 0f,
            isThermalGuard = false,
        )
        assertEquals(1.0f, rest.clampedZoomScale, 1e-4f)
        assertFalse(rest.isZoomed)
        assertEquals(0f, rest.chromeRetreatProgress, 1e-4f)
        assertEquals(1f, rest.runningHeadAlpha, 1e-4f)
        assertEquals(0f, rest.runningHeadTranslationYDp, 1e-4f)
        assertEquals(1f, rest.editorialAreaAlpha, 1e-4f)
        assertEquals(0f, rest.editorialAreaTranslationYDp, 1e-4f)
        assertEquals(0f, rest.loupeEdgeVignetteAlpha, 1e-4f)
        assertEquals(0f, rest.dampedOverscrollPx, 1e-4f)

        // 2. 缩放倍率单调推进至 3.5x：退隐比例平滑递进，渐晕严格 <= 0.14f
        val scales = listOf(1.0f, 1.05f, 1.15f, 1.35f, 2.25f, 3.5f, 8.0f)
        var prevRetreat = -1f
        var prevVignette = -1f
        for (scale in scales) {
            val spec = contract.computeEditorialLoupeOpticsSpec(
                zoomScale = scale,
                overscrollDistancePx = 60f,
                isThermalGuard = false,
            )
            assertTrue("缩放倍率必须钳位在 1.0..3.5", spec.clampedZoomScale in 1.0f..3.5f)
            assertTrue("退隐系数必须单调递增", spec.chromeRetreatProgress >= prevRetreat - 1e-5f)
            assertTrue(
                "放大镜边缘微渐晕必须严格 <= 0.14f，实际=${spec.loupeEdgeVignetteAlpha}",
                spec.loupeEdgeVignetteAlpha in 0f..contract.MAX_LOUPE_VIGNETTE_ALPHA,
            )
            assertTrue("微渐晕随缩放增大应单调非降", spec.loupeEdgeVignetteAlpha >= prevVignette - 1e-5f)
            assertTrue("眉标透明度须与退隐互补", abs(spec.runningHeadAlpha - (1f - spec.chromeRetreatProgress)) < 1e-4f)
            assertTrue("正文透明度须与退隐互补", abs(spec.editorialAreaAlpha - (1f - spec.chromeRetreatProgress)) < 1e-4f)
            assertTrue("眉标退让位移必须 <= 0", spec.runningHeadTranslationYDp <= 0f)
            assertTrue("正文退让位移必须 >= 0", spec.editorialAreaTranslationYDp >= 0f)
            prevRetreat = spec.chromeRetreatProgress
            prevVignette = spec.loupeEdgeVignetteAlpha
        }

        // 3. 边界橡胶阻尼：随越界距离增大单调递增，但严格小于原始越界值且有上界
        val overscrolls = listOf(0f, 12f, 36f, 96f, 240f, 1000f)
        var prevDamped = -1f
        for (raw in overscrolls) {
            val spec = contract.computeEditorialLoupeOpticsSpec(
                zoomScale = 2.5f,
                overscrollDistancePx = raw,
                maxOverscrollPx = 48f,
                isThermalGuard = false,
            )
            assertTrue("阻尼位移必须单调非降", spec.dampedOverscrollPx >= prevDamped - 1e-5f)
            assertTrue("阻尼位移不得超过原始越界距离", spec.dampedOverscrollPx <= raw + 1e-4f)
            assertTrue("阻尼位移不得超过最大上界 48px", spec.dampedOverscrollPx <= 48f + 1e-4f)
            assertTrue("边缘渐晕在极端越界下仍须严格 <= 0.14f", spec.loupeEdgeVignetteAlpha <= 0.14f)
            prevDamped = spec.dampedOverscrollPx
        }

        // 4. 有符号单轴阻尼保持对称性
        val posAxis = contract.computeDampedOverscrollAxis(80f, maxOverscrollPx = 48f)
        val negAxis = contract.computeDampedOverscrollAxis(-80f, maxOverscrollPx = 48f)
        assertTrue("正方向阻尼必须 > 0 且 <= 48", posAxis in 0.1f..48f)
        assertEquals(-posAxis, negAxis, 1e-4f)
    }

    @Test
    fun frameSwatchSelectionSpecEnforcesDoubleRingPressScaleAnd48dpTouchTarget() {
        for (style in MuseumFrameStyle.entries) {
            val selectedRest = contract.computeFrameSwatchSelectionSpec(
                frameStyle = style,
                isSelected = true,
                pressProgress = 0f,
                isRecommended = true,
                requestedTouchTargetDp = 32f, // 故意传入小于 48dp，校验守卫
                isThermalGuard = false,
            )
            val selectedPressed = contract.computeFrameSwatchSelectionSpec(
                frameStyle = style,
                isSelected = true,
                pressProgress = 1f,
                isRecommended = true,
                requestedTouchTargetDp = 48f,
                isThermalGuard = false,
            )
            val unselected = contract.computeFrameSwatchSelectionSpec(
                frameStyle = style,
                isSelected = false,
                pressProgress = 0f,
                isRecommended = false,
                requestedTouchTargetDp = 12f,
                isThermalGuard = false,
            )

            // 选中态双环精工微光 & 未选态哑光收敛
            assertTrue("选中态必须呈现外环微光", selectedRest.outerRingAlpha >= 0.85f)
            assertTrue("选中态必须呈现斜角精工高光", selectedRest.specularSheenAlpha > 0f)
            assertEquals("未选态外环必须归零收敛", 0f, unselected.outerRingAlpha, 1e-4f)
            assertEquals("未选态高光必须归零", 0f, unselected.specularSheenAlpha, 1e-4f)
            assertTrue("选中态核心饱满度应高于未选态哑光收敛", selectedRest.swatchFillAlpha > unselected.swatchFillAlpha)
            assertTrue("选中态内环描边应高于未选态", selectedRest.innerHairlineAlpha > unselected.innerHairlineAlpha)

            // 按压微缩严格落于 0.92f..1.0f
            assertEquals(1.0f, selectedRest.pressScale, 1e-4f)
            assertEquals(0.92f, selectedPressed.pressScale, 1e-4f)
            assertTrue("按压态标记应为 true", selectedPressed.isPressed)
            assertFalse("静息态按压标记应为 false", selectedRest.isPressed)

            // 触控热区下限严格 >= 48dp
            assertTrue("低热区输入必须被守卫至 >= 48dp", selectedRest.touchTargetMinDp >= 48f)
            assertTrue("未选态低热区输入也必须被守卫至 >= 48dp", unselected.touchTargetMinDp >= 48f)
        }

        // 连续按压采样全程落于 0.92f..1.0f 且单调递减
        val samples = listOf(-0.5f, 0f, 0.25f, 0.5f, 0.75f, 1.0f, 2.0f)
        var prevScale = 1.01f
        for (p in samples) {
            val spec = contract.computeFrameSwatchSelectionSpec(
                frameStyle = MuseumFrameStyle.WALNUT,
                isSelected = true,
                pressProgress = p,
            )
            assertTrue("pressScale 必须严格在 0.92..1.0 区间", spec.pressScale in 0.92f..1.0f)
            assertTrue("pressScale 随按压深度应单调非增", spec.pressScale <= prevScale + 1e-5f)
            prevScale = spec.pressScale
        }
    }

    @Test
    fun editorialColophonFormattingPurifiesDanglingDotsInvalidFocalsLongNotesAndBrand() {
        // 1. PLATE 01 规范化与负数防御
        assertEquals("PLATE 01", contract.formatPlateLabel(0))
        assertEquals("PLATE 01", contract.formatPlateLabel(-10))
        assertEquals("PLATE 09", contract.formatPlateLabel(8))
        assertEquals("PLATE 12", contract.formatPlateLabel(11))

        // 2. 焦段守卫：严格过滤 < 10mm 与 > 600mm，保留 10mm..600mm
        assertNull("1mm 未校准焦段必须拦截", contract.sanitizeEditorialFocalLength("1mm"))
        assertNull("4.2mm 物理焦段必须拦截", contract.sanitizeEditorialFocalLength("4.2mm"))
        assertNull("9.9mm 低于下限必须拦截", contract.sanitizeEditorialFocalLength("9.9mm"))
        assertNull("600.1mm 高于上限必须拦截", contract.sanitizeEditorialFocalLength("600.1mm"))
        assertNull("1200mm 异常焦段必须拦截", contract.sanitizeEditorialFocalLength("1200mm"))
        assertNull("负焦段必须拦截", contract.sanitizeEditorialFocalLength("-35mm"))
        assertNull("0mm 必须拦截", contract.sanitizeEditorialFocalLength("0mm"))
        assertEquals("10mm", contract.sanitizeEditorialFocalLength("10mm"))
        assertEquals("35mm", contract.sanitizeEditorialFocalLength("35mm"))
        assertEquals("28.5mm", contract.sanitizeEditorialFocalLength("28.5mm"))
        assertEquals("600mm", contract.sanitizeEditorialFocalLength("600mm"))

        // 3. 防御空字段、纯中点与首尾悬孤中点 `·`
        val opticsRow = contract.formatEditorialColophonRow(
            label = "光学",
            technicalTag = "optics",
            rawSegments = listOf(
                " · ",
                "4.2mm",          // < 10mm 应被过滤
                "   ",
                "f/2.0 · · 1/125s · ",
                null,
                "800mm",          // > 600mm 应被过滤
                "ISO 200",
            ),
            exhibitIndexZeroBased = 0,
            maxSegmentsPerLine = 2,
        )
        assertEquals("PLATE 01", opticsRow.plateLabel)
        assertEquals("OPTICS", opticsRow.technicalTag)
        assertTrue("应强制 tnum", opticsRow.useTabularNums)
        assertTrue("应标记拦截了异常焦段", opticsRow.filteredInvalidFocal)
        assertEquals("f/2.0 · 1/125s · ISO 200", opticsRow.value)
        assertEquals(listOf("f/2.0 · 1/125s", "ISO 200"), opticsRow.displayLines)
        assertFalse("不得以中点开头", opticsRow.value.startsWith("·"))
        assertFalse("不得以中点结尾", opticsRow.value.endsWith("·"))
        assertFalse("不得包含连续悬孤中点", opticsRow.value.contains("· ·"))
        for (line in opticsRow.displayLines) {
            assertFalse("分行不得以中点开头: $line", line.startsWith("·"))
            assertFalse("分行不得以中点结尾: $line", line.endsWith("·"))
        }

        // 4. 全空/全非法焦段时优雅回退至兜底文案，绝不产出悬孤中点
        val emptyRow = contract.formatEditorialColophonRow(
            label = "光学",
            technicalTag = "OPTICS",
            rawSegments = listOf(null, "", " · ", "1mm", "999mm"),
            fallbackValue = "原片直出",
        )
        assertEquals("原片直出", emptyRow.value)
        assertEquals(listOf("原片直出"), emptyRow.displayLines)
        assertTrue(emptyRow.filteredInvalidFocal)

        // 5. 日期时间戳格式化与负时间戳防御
        assertEquals(
            "2026.12.30 · 18:45",
            contract.formatColophonTimestamp(0L, exifDateTime = "2026:12:30 18:45:12"),
        )
        val fallbackMoment = contract.formatColophonTimestamp(-5000L, exifDateTime = "0000:00:00 00:00:00")
        assertTrue("负时间戳与零日期必须回退规范格式", fallbackMoment.contains(" · "))
        assertFalse(fallbackMoment.startsWith("·") || fallbackMoment.endsWith("·"))

        // 6. 超长随记防撑破版心 + 品牌名净化
        val legacyToken = "人生" + "相机"
        val overlongNote = legacyToken + "记录：" + "光影流转".repeat(160)
        val clampedNote = contract.clampEditorialNoteForSpread(overlongNote, maxChars = 120)
        assertTrue("超长随记必须被安全截断至 <= 120 字符", clampedNote.length <= 120)
        assertTrue("截断后应以省略号优雅收尾", clampedNote.endsWith("…"))
        assertTrue("必须统一为无印相机", clampedNote.startsWith("无印相机"))
        assertFalse("严禁残留旧品牌名", clampedNote.contains(legacyToken))
    }

    @Test
    fun thermalGuardAndNonFiniteNegativeInputsAreDefended() {
        // 1. 放大镜 NaN / Infinity / 负值输入防御
        val badInputs = listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, -5f, -0.01f)
        for (bad in badInputs) {
            val spec = contract.computeEditorialLoupeOpticsSpec(
                zoomScale = bad,
                overscrollDistancePx = bad,
                maxOverscrollPx = bad,
                isThermalGuard = false,
            )
            assertTrue(spec.clampedZoomScale.isFinite() && spec.clampedZoomScale in 1.0f..3.5f)
            assertTrue(spec.dampedOverscrollPx.isFinite() && spec.dampedOverscrollPx >= 0f)
            assertTrue(spec.chromeRetreatProgress.isFinite() && spec.chromeRetreatProgress in 0f..1f)
            assertTrue(spec.loupeEdgeVignetteAlpha.isFinite() && spec.loupeEdgeVignetteAlpha in 0f..0.14f)
            assertTrue(spec.runningHeadAlpha.isFinite() && spec.runningHeadAlpha in 0f..1f)
            assertTrue(spec.editorialAreaAlpha.isFinite() && spec.editorialAreaAlpha in 0f..1f)
            val axisDamped = contract.computeDampedOverscrollAxis(bad, maxOverscrollPx = bad)
            if (!bad.isFinite()) {
                assertEquals(0f, axisDamped, 1e-4f)
            } else {
                assertTrue("负向越界单轴阻尼须有限且落于 [-48, 0]", axisDamped.isFinite() && axisDamped in -48f..0f)
            }
        }

        // 2. THERMAL_GUARD 下放大镜收紧阻尼与降低微渐晕，且仍 <= 0.08f <= 0.14f
        val normalLoupe = contract.computeEditorialLoupeOpticsSpec(
            zoomScale = 3.2f,
            overscrollDistancePx = 120f,
            isThermalGuard = false,
        )
        val thermalLoupe = contract.computeEditorialLoupeOpticsSpec(
            zoomScale = 3.2f,
            overscrollDistancePx = 120f,
            isThermalGuard = true,
        )
        assertTrue(thermalLoupe.isThermalGuard)
        assertTrue("热降级微渐晕应低于常规档位", thermalLoupe.loupeEdgeVignetteAlpha < normalLoupe.loupeEdgeVignetteAlpha)
        assertTrue("热降级微渐晕须 <= 0.08f", thermalLoupe.loupeEdgeVignetteAlpha <= 0.08f)
        assertTrue("热降级阻尼位移应更保守", thermalLoupe.dampedOverscrollPx < normalLoupe.dampedOverscrollPx)

        // 3. 色票 NaN / Infinity / 负值与 THERMAL_GUARD 防御
        for (bad in badInputs) {
            val swatch = contract.computeFrameSwatchSelectionSpec(
                frameStyle = MuseumFrameStyle.BRUSHED_BRONZE,
                isSelected = true,
                pressProgress = bad,
                requestedTouchTargetDp = bad,
                isThermalGuard = true,
            )
            assertTrue(swatch.pressScale.isFinite() && swatch.pressScale in 0.92f..1.0f)
            assertTrue(swatch.touchTargetMinDp.isFinite() && swatch.touchTargetMinDp >= 48f)
            assertEquals("热降级下色票斜角高光必须归零", 0f, swatch.specularSheenAlpha, 1e-4f)
            assertTrue(swatch.isThermalGuard)
        }
    }

    @Test
    fun sourceCodeIntegrationAndRedlinesPassAudit() {
        val contractFile = File("src/main/java/com/lifecamera/app/ui/museum/ExhibitEditorialMicroCraftContract.kt")
        val detailFile = File("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        val galleryFile = File("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt")

        assertTrue("ExhibitEditorialMicroCraftContract.kt 必须存在", contractFile.exists())
        assertTrue("MuseumExhibitDetailScreen.kt 必须存在", detailFile.exists())

        val contractSrc = contractFile.readText()
        val detailSrc = detailFile.readText()
        val gallerySrc = galleryFile.readText()

        // 1. 接线审计
        assertTrue(
            "MuseumExhibitDetailScreen 必须接入 computeEditorialLoupeOpticsSpec",
            detailSrc.contains("ExhibitEditorialMicroCraftContract.computeEditorialLoupeOpticsSpec("),
        )
        assertTrue(
            "MuseumExhibitDetailScreen 必须接入 computeFrameSwatchSelectionSpec",
            detailSrc.contains("ExhibitEditorialMicroCraftContract.computeFrameSwatchSelectionSpec("),
        )
        assertTrue(
            "MuseumExhibitDetailScreen 必须接入 formatEditorialColophonRow",
            detailSrc.contains("ExhibitEditorialMicroCraftContract.formatEditorialColophonRow("),
        )
        assertTrue(
            "MuseumExhibitDetailScreen 必须使用 drawWithCache 零每帧分配绘制微渐晕与色票双环",
            detailSrc.contains(".drawWithCache {"),
        )

        // 2. 零 fadeIn / fadeOut / Crossfade 红线审计
        val forbiddenFadeRegex = Regex("""\b(fadeIn|fadeOut|Crossfade)\s*\(""")
        assertFalse(
            "ExhibitEditorialMicroCraftContract.kt 严禁出现 fadeIn/fadeOut/Crossfade",
            forbiddenFadeRegex.containsMatchIn(contractSrc),
        )
        assertFalse(
            "MuseumExhibitDetailScreen.kt 严禁出现 fadeIn/fadeOut/Crossfade",
            forbiddenFadeRegex.containsMatchIn(detailSrc),
        )

        // 3. 品牌名一致性与主页零文字红线
        val legacyBrand = "人生" + "相机"
        assertFalse("ExhibitEditorialMicroCraftContract.kt 严禁残留旧品牌字面量", contractSrc.contains(legacyBrand))
        assertFalse("MuseumExhibitDetailScreen.kt 严禁残留旧品牌字面量", detailSrc.contains(legacyBrand))
        assertTrue("品牌常量必须为无印相机", contract.BRAND_NAME == "无印相机")
        assertFalse("首页画廊严禁渲染 MuseumBrassPlaque", gallerySrc.contains("MuseumBrassPlaque("))
    }
}
