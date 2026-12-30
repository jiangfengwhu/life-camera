package com.lifecamera.app.ui.darkroom

import com.lifecamera.app.ui.perf.CraftRenderTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DarkroomLightboxCraftContractTest {

    @Test
    fun contactSheetCellSpecEnforcesRecessAoHairlineBorderAndScaleBounds() {
        val contract = DarkroomLightboxCraftContract

        // 1. 普通未选态：微凹槽位 AO + 0.5dp 哑光金属微边 + 零暖金角标 + 1.0f 无缩放
        val idle = contract.computeContactSheetCellSpec(isSelected = false)
        assertEquals(contract.CELL_HAIRLINE_BORDER_DP, idle.borderWidthDp, 0.0001f)
        assertEquals(contract.BASE_RECESS_AO_ALPHA, idle.recessAoDepthAlpha, 0.0001f)
        assertEquals(0f, idle.goldCornerBracketAlpha, 0.0001f)
        assertEquals(1.0f, idle.tileScale, 0.0001f)
        assertEquals(0f, idle.selectedScrimAlpha, 0.0001f)
        assertNull(idle.normalizedOrdinal)
        assertTrue(idle.borderHighlightAlpha in 0.05f..0.20f)
        assertTrue(idle.ordinalBadgeScale in contract.CELL_MIN_SCALE..contract.CELL_MAX_SCALE)

        // 2. 批量多选态（1..9）：加深微凹 AO、暖金精准角标、0.965f 微缩、序号圆标微缩在 [0.965f, 1.0f]
        for (ordinal in 1..DarkroomBatchImportContract.MAX_BATCH_SELECTION) {
            val selected = contract.computeContactSheetCellSpec(
                isSelected = true,
                selectionOrdinal = ordinal,
            )
            assertEquals(ordinal, selected.normalizedOrdinal)
            assertEquals(contract.CELL_HAIRLINE_BORDER_DP, selected.borderWidthDp, 0.0001f)
            assertEquals(contract.CELL_MIN_SCALE, selected.tileScale, 0.0001f)
            assertTrue("选中态微凹 AO 应深于普通态", selected.recessAoDepthAlpha > idle.recessAoDepthAlpha)
            assertTrue("选中态应显示暖金精准角标", selected.goldCornerBracketAlpha > 0.7f)
            assertTrue(
                "选中态边框高光必须克制无廉价亮边",
                selected.borderHighlightAlpha <= contract.MAX_CELL_BORDER_HIGHLIGHT_ALPHA,
            )
            assertTrue(
                "tnum 序号圆标缩放必须落在 [0.965f, 1.0f]: ${selected.ordinalBadgeScale}",
                selected.ordinalBadgeScale in contract.CELL_MIN_SCALE..contract.CELL_MAX_SCALE,
            )
            assertTrue("选中态应有轻柔暗房压暗覆层", selected.selectedScrimAlpha > 0f)
        }

        // 3. 越界多选序号（0 / -3 / 10）安全清洗为 null
        for (badOrdinal in listOf(-3, 0, 10, 99)) {
            val sanitized = contract.computeContactSheetCellSpec(
                isSelected = false,
                selectionOrdinal = badOrdinal,
            )
            assertNull("越界序号 $badOrdinal 必须安全归 null", sanitized.normalizedOrdinal)
            assertEquals(1.0f, sanitized.tileScale, 0.0001f)
        }

        // 4. 长按放大镜聚焦目标态 vs 背板压暗非目标态
        val loupeTarget = contract.computeContactSheetCellSpec(
            isSelected = false,
            isLoupeTarget = true,
            isLoupeBackdropDimmed = false,
        )
        val loupeDimmed = contract.computeContactSheetCellSpec(
            isSelected = false,
            isLoupeTarget = false,
            isLoupeBackdropDimmed = true,
        )
        assertTrue("放大镜聚焦目标应轻浮减压影", loupeTarget.recessAoDepthAlpha < idle.recessAoDepthAlpha)
        assertTrue("放大镜聚焦目标应显现暖金精准角标", loupeTarget.goldCornerBracketAlpha > 0.5f)
        assertTrue(loupeTarget.tileScale in contract.CELL_MIN_SCALE..contract.CELL_MAX_SCALE)
        assertTrue("非目标暗房压暗格应收敛边框高光", loupeDimmed.borderHighlightAlpha < idle.borderHighlightAlpha)
        assertEquals(0f, loupeDimmed.goldCornerBracketAlpha, 0.0001f)
        assertTrue(loupeDimmed.tileScale in contract.CELL_MIN_SCALE..contract.CELL_MAX_SCALE)
    }

    @Test
    fun safelightRimSpecStrictlyCapsGlowAt0085AndStaticizesInThermalGuard() {
        val contract = DarkroomLightboxCraftContract

        // 1. 抽屉收起态（expandProgress == 0f）严格归零
        val collapsed = contract.computeDarkroomSafelightRimSpec(
            expandProgress = 0f,
            scrollOffsetPx = 0f,
            isThermalGuard = false,
        )
        assertEquals(0f, collapsed.rimGlowAlpha, 0.0001f)
        assertEquals(0f, collapsed.topRailLineAlpha, 0.0001f)
        assertEquals(0f, collapsed.scrollDepthShadowAlpha, 0.0001f)
        assertFalse(collapsed.isThermalStatic)

        // 2. 展开与滚动驱动平滑增强，且全工况严格守卫 rimGlowAlpha <= 0.085f
        val halfOpenStatic = contract.computeDarkroomSafelightRimSpec(
            expandProgress = 0.5f,
            scrollOffsetPx = 0f,
            isThermalGuard = false,
        )
        val fullOpenStatic = contract.computeDarkroomSafelightRimSpec(
            expandProgress = 1.0f,
            scrollOffsetPx = 0f,
            isThermalGuard = false,
        )
        val fullOpenScrolled = contract.computeDarkroomSafelightRimSpec(
            expandProgress = 1.0f,
            scrollOffsetPx = 400f,
            isThermalGuard = false,
        )
        val extremeInput = contract.computeDarkroomSafelightRimSpec(
            expandProgress = 99f,
            scrollOffsetPx = 999_999f,
            isThermalGuard = false,
        )

        assertTrue(fullOpenStatic.rimGlowAlpha > halfOpenStatic.rimGlowAlpha)
        assertTrue(fullOpenScrolled.rimGlowAlpha > fullOpenStatic.rimGlowAlpha)
        assertTrue(fullOpenScrolled.scrollDepthShadowAlpha > 0f)
        assertEquals(0f, fullOpenStatic.scrollDepthShadowAlpha, 0.0001f)
        assertEquals(contract.SAFELIGHT_2400K_ARGB, fullOpenScrolled.safelightColorArgb)
        assertEquals(contract.TOP_RAIL_LINE_WIDTH_DP, fullOpenScrolled.topRailLineWidthDp, 0.0001f)

        for (spec in listOf(collapsed, halfOpenStatic, fullOpenStatic, fullOpenScrolled, extremeInput)) {
            assertTrue(
                "2400K 安全灯边缘微辉必须严格 <= 0.085f，当前=${spec.rimGlowAlpha}",
                spec.rimGlowAlpha in 0f..contract.MAX_SAFELIGHT_RIM_GLOW_ALPHA,
            )
        }

        // 3. THERMAL_GUARD 热降级自动静态化：不随滚动偏移量变化且严格 <= 0.085f
        val thermalTop = contract.computeDarkroomSafelightRimSpec(
            expandProgress = 1.0f,
            scrollOffsetPx = 0f,
            renderTier = CraftRenderTier.THERMAL_GUARD,
        )
        val thermalScrolled = contract.computeDarkroomSafelightRimSpec(
            expandProgress = 1.0f,
            scrollOffsetPx = 600f,
            renderTier = CraftRenderTier.THERMAL_GUARD,
        )
        assertTrue(thermalTop.isThermalStatic)
        assertTrue(thermalScrolled.isThermalStatic)
        assertEquals(
            "THERMAL_GUARD 下 2400K 安全灯微辉必须静态化不随滚动漂移",
            thermalTop.rimGlowAlpha,
            thermalScrolled.rimGlowAlpha,
            0.0001f,
        )
        assertEquals(thermalTop.rimGlowHeightDp, thermalScrolled.rimGlowHeightDp, 0.0001f)
        assertTrue(thermalTop.rimGlowAlpha in 0f..contract.MAX_SAFELIGHT_RIM_GLOW_ALPHA)
    }

    @Test
    fun safelightAndLoupeBackdropDefendAgainstNaNInfinityAndNegatives() {
        val contract = DarkroomLightboxCraftContract
        val badFloats = listOf(
            Float.NaN,
            Float.POSITIVE_INFINITY,
            Float.NEGATIVE_INFINITY,
            -1f,
            -999f,
        )

        for (bad in badFloats) {
            val spec = contract.computeDarkroomSafelightRimSpec(
                expandProgress = bad,
                scrollOffsetPx = bad,
                isThermalGuard = false,
            )
            assertTrue(spec.rimGlowAlpha.isFinite())
            assertTrue(spec.topRailLineAlpha.isFinite())
            assertTrue(spec.rimGlowHeightDp.isFinite())
            assertTrue(spec.scrollDepthShadowAlpha.isFinite())
            assertEquals(0f, spec.rimGlowAlpha, 0.0001f)
            assertEquals(0f, spec.scrollDepthShadowAlpha, 0.0001f)

            val specValidExpandBadScroll = contract.computeDarkroomSafelightRimSpec(
                expandProgress = 1f,
                scrollOffsetPx = bad,
                isThermalGuard = false,
            )
            assertTrue(specValidExpandBadScroll.rimGlowAlpha in 0f..contract.MAX_SAFELIGHT_RIM_GLOW_ALPHA)
            assertEquals(0f, specValidExpandBadScroll.scrollDepthShadowAlpha, 0.0001f)

            val dim = contract.computeDarkroomLoupeBackdropDim(loupeProgress = bad)
            assertTrue(dim.isFinite())
            assertEquals(0f, dim, 0.0001f)
        }
    }

    @Test
    fun loupeBackdropDimCurveIsDeterministicMonotonicAndMutualExclusionGuardsAllConflicts() {
        val contract = DarkroomLightboxCraftContract

        // 1. 确定性单调平滑压暗曲线
        assertEquals(0f, contract.computeDarkroomLoupeBackdropDim(0f), 0.0001f)
        assertEquals(
            contract.MAX_LOUPE_BACKDROP_DIM_ALPHA,
            contract.computeDarkroomLoupeBackdropDim(1f),
            0.0001f,
        )
        assertEquals(
            contract.MAX_LOUPE_BACKDROP_DIM_ALPHA,
            contract.computeDarkroomLoupeBackdropDim(2.5f),
            0.0001f,
        )

        var prev = 0f
        for (step in 1..20) {
            val p = step / 20f
            val cur = contract.computeDarkroomLoupeBackdropDim(p, isThermalGuard = false)
            assertTrue("放大镜压暗曲线必须单调递增: p=$p, prev=$prev, cur=$cur", cur >= prev)
            assertTrue(cur in 0f..contract.MAX_LOUPE_BACKDROP_DIM_ALPHA)
            prev = cur
        }

        // THERMAL_GUARD 线性曲线保持端点一致与单调性
        assertEquals(0f, contract.computeDarkroomLoupeBackdropDim(0f, isThermalGuard = true), 0.0001f)
        assertEquals(
            contract.MAX_LOUPE_BACKDROP_DIM_ALPHA * 0.5f,
            contract.computeDarkroomLoupeBackdropDim(0.5f, isThermalGuard = true),
            0.0001f,
        )
        assertEquals(
            contract.MAX_LOUPE_BACKDROP_DIM_ALPHA,
            contract.computeDarkroomLoupeBackdropDim(1f, isThermalGuard = true),
            0.0001f,
        )

        // 2. 长按放大镜与多选 / 批导入 / 日期滑条拖拽 8 种组合全互斥守卫
        val booleans = listOf(false, true)
        for (multiSelect in booleans) {
            for (batchImporting in booleans) {
                for (scrubbingDate in booleans) {
                    val allowed = contract.canEnterLoupePeek(
                        isMultiSelectMode = multiSelect,
                        isBatchImporting = batchImporting,
                        isScrubbingDate = scrubbingDate,
                    )
                    val expected = !multiSelect && !batchImporting && !scrubbingDate
                    assertEquals(
                        "multiSelect=$multiSelect, batchImporting=$batchImporting, scrubbingDate=$scrubbingDate",
                        expected,
                        allowed,
                    )
                }
            }
        }
    }

    @Test
    fun darkroomLightboxStaticWiringAndZeroFadeRedlineAuditPasses() {
        val contractSrc = File("src/main/java/com/lifecamera/app/ui/darkroom/DarkroomLightboxCraftContract.kt").readText()
        val drawerSrc = File("src/main/java/com/lifecamera/app/ui/album/DarkroomContactSheetDrawer.kt").readText()
        val mainSrc = File("src/main/java/com/lifecamera/app/MainActivity.kt").readText()

        // 1. 暗房契约与 UI 源码严格零 fadeIn/fadeOut/Crossfade
        for ((name, src) in listOf(
            "DarkroomLightboxCraftContract.kt" to contractSrc,
            "DarkroomContactSheetDrawer.kt" to drawerSrc,
        )) {
            assertFalse("$name 严禁使用 fadeIn(", src.contains("fadeIn("))
            assertFalse("$name 严禁使用 fadeOut(", src.contains("fadeOut("))
            assertFalse("$name 严禁使用 Crossfade(", src.contains("Crossfade("))
        }

        // 2. DarkroomContactSheetDrawer 正确接入检片台三大物理工艺契约与 drawWithCache 零分配绘制
        assertTrue(
            "DarkroomContactSheetDrawer 必须接入 DarkroomLightboxCraftContract",
            drawerSrc.contains("DarkroomLightboxCraftContract"),
        )
        assertTrue(
            "DarkroomContactSheetDrawer 必须接入 computeContactSheetCellSpec",
            drawerSrc.contains("DarkroomLightboxCraftContract.computeContactSheetCellSpec("),
        )
        assertTrue(
            "DarkroomContactSheetDrawer 必须接入 computeDarkroomSafelightRimSpec",
            drawerSrc.contains("DarkroomLightboxCraftContract.computeDarkroomSafelightRimSpec("),
        )
        assertTrue(
            "DarkroomContactSheetDrawer 必须接入 computeDarkroomLoupeBackdropDim",
            drawerSrc.contains("DarkroomLightboxCraftContract.computeDarkroomLoupeBackdropDim("),
        )
        assertTrue(
            "DarkroomContactSheetDrawer 必须接入 canEnterLoupePeek",
            drawerSrc.contains("DarkroomLightboxCraftContract.canEnterLoupePeek("),
        )
        assertTrue(
            "DarkroomContactSheetDrawer 必须使用 drawWithCache 零每帧分配绘制检片台微质感",
            drawerSrc.contains(".drawWithCache {"),
        )

        // 3. 完整保留既有暗房 120fps / 批量导入 / 日期滑条 / 放大镜 / 顶底栏避让能力
        assertTrue(drawerSrc.contains("Bitmap.Config.RGB_565"))
        assertTrue(drawerSrc.contains("contentType = { ContactSheetItemContentType.PHOTO_TILE }"))
        assertTrue(drawerSrc.contains("DarkroomBatchImportContract"))
        assertTrue(drawerSrc.contains("DarkroomDateScrubberContract"))
        assertTrue(drawerSrc.contains("DarkroomLoupePeekContract"))
        assertTrue(drawerSrc.contains("EdgeToEdgeInsetsContract"))

        // 4. MainActivity 正确透传热状态渲染档位至暗房底片库
        assertTrue(
            "MainActivity 必须向 DarkroomContactSheetDrawer 透传 renderTier",
            mainSrc.contains("renderTier = craftRenderBudget.tier"),
        )
    }
}
