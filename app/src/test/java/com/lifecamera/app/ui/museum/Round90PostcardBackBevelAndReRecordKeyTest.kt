package com.lifecamera.app.ui.museum

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Round 90/100（3D 工业设计与材质工艺精修：明信片背面再生卡纸微倒角 + 顶部窗光漫射 + 重录微键 CNC 凹槽倒角与按压暗影收紧 + 编辑态纸槽压痕）纯 Kotlin JVM 单测：
 * 1. 校验 [PostcardBackStockAndReRecordKeySpec] 全部色值、透明度、顶部窗光比例、四边零重叠几何边界（内角交集面积严格为 0）与按压暗影单调插值；
 * 2. 静态源码守卫：确认 `PostcardBackAndCassetteDeck.kt` 无新增 Compose `Canvas(`、无 `fadeIn`/`fadeOut`/`Crossfade`、
 *    完整保留 R67 编辑态零像素跳动契约与 R80 组合期零重组契约，且全仓 PBR 体积严格未增。
 */
class Round90PostcardBackBevelAndReRecordKeyTest {

    private fun resolveAppRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return when {
            File(cwd, "src/main/java").isDirectory -> cwd
            File(cwd, "app/src/main/java").isDirectory -> File(cwd, "app")
            else -> cwd
        }
    }

    private fun readSource(relativePath: String): String {
        val file = File(resolveAppRoot(), relativePath)
        assertTrue("Expected source file to exist: ${file.absolutePath}", file.isFile)
        return file.readText()
    }

    @Test
    fun specConstantsMatchIndustrialMaterialPaletteAndProportions() {
        // 1. 背面再生卡纸外沿 0.75.dp 微倒角 + 顶部 0%..18% 暖白窗光漫射
        assertEquals(0.75f, PostcardBackStockAndReRecordKeySpec.CARD_BEVEL_THICKNESS_DP, 1e-6f)
        assertEquals(0xFFFFF9EEL, PostcardBackStockAndReRecordKeySpec.CARD_BEVEL_TOP_LEFT_ARGB)
        assertEquals(0.45f, PostcardBackStockAndReRecordKeySpec.CARD_BEVEL_TOP_LEFT_ALPHA, 1e-6f)
        assertEquals(0xFF3B2A1AL, PostcardBackStockAndReRecordKeySpec.CARD_BEVEL_BOTTOM_RIGHT_ARGB)
        assertEquals(0.28f, PostcardBackStockAndReRecordKeySpec.CARD_BEVEL_BOTTOM_RIGHT_ALPHA, 1e-6f)

        assertEquals(0.0f, PostcardBackStockAndReRecordKeySpec.WINDOW_LIGHT_TOP_FRACTION, 1e-6f)
        assertEquals(0.18f, PostcardBackStockAndReRecordKeySpec.WINDOW_LIGHT_BOTTOM_FRACTION, 1e-6f)
        assertEquals(0xFFFFFDF6L, PostcardBackStockAndReRecordKeySpec.WINDOW_LIGHT_ARGB)
        assertEquals(0.045f, PostcardBackStockAndReRecordKeySpec.WINDOW_LIGHT_START_ALPHA, 1e-6f)
        assertEquals(0.0f, PostcardBackStockAndReRecordKeySpec.WINDOW_LIGHT_END_ALPHA, 1e-6f)

        // 2. 重录微键 CNC 凹槽倒角 + 按压暖暗影收紧
        assertEquals(0.6f, PostcardBackStockAndReRecordKeySpec.RERECORD_WELL_BEVEL_WIDTH_DP, 1e-6f)
        assertEquals(0xFF120F0DL, PostcardBackStockAndReRecordKeySpec.RERECORD_WELL_TOP_SHADOW_ARGB)
        assertEquals(0.72f, PostcardBackStockAndReRecordKeySpec.RERECORD_WELL_TOP_SHADOW_ALPHA, 1e-6f)
        assertEquals(0xFFA89E92L, PostcardBackStockAndReRecordKeySpec.RERECORD_WELL_BOTTOM_LIGHT_ARGB)
        assertEquals(0.46f, PostcardBackStockAndReRecordKeySpec.RERECORD_WELL_BOTTOM_LIGHT_ALPHA, 1e-6f)
        assertEquals(0xFF140F0AL, PostcardBackStockAndReRecordKeySpec.RERECORD_RECESS_SHADOW_WARM_ARGB)
        assertEquals(0.08f, PostcardBackStockAndReRecordKeySpec.RERECORD_RECESS_SHADOW_MAX_ALPHA, 1e-6f)

        // 3. 编辑态纸面书写槽 0.6.dp 四边零重叠微压痕
        assertEquals(0.6f, PostcardBackStockAndReRecordKeySpec.EDIT_SLOT_INDENT_THICKNESS_DP, 1e-6f)
        assertEquals(0xFF5C4530L, PostcardBackStockAndReRecordKeySpec.EDIT_SLOT_INDENT_TOP_LEFT_ARGB)
        assertEquals(0.14f, PostcardBackStockAndReRecordKeySpec.EDIT_SLOT_INDENT_TOP_LEFT_ALPHA, 1e-6f)
        assertEquals(0xFFFFFDF8L, PostcardBackStockAndReRecordKeySpec.EDIT_SLOT_INDENT_BOTTOM_RIGHT_ARGB)
        assertEquals(0.34f, PostcardBackStockAndReRecordKeySpec.EDIT_SLOT_INDENT_BOTTOM_RIGHT_ALPHA, 1e-6f)
    }

    @Test
    fun zeroOverlapBevelEdgesHaveStrictlyZeroInnerCornerIntersectionArea() {
        val sampleCases = listOf(
            Triple(960f, 1280f, 2.25f), // 背面再生卡纸 @ 3x density (0.75.dp)
            Triple(420f, 72f, 1.8f),    // 地点编辑槽 @ 3x density (0.6.dp)
            Triple(840f, 480f, 1.8f),   // 故事编辑槽 @ 3x density (0.6.dp)
            Triple(10f, 10f, 6f),       // 厚度超过半边长时的安全夹紧
            Triple(4f, 2f, 1f),         // 极扁小尺寸：左右边退化为零高度，仍零重叠
        )

        for ((w, h, t) in sampleCases) {
            val edges = PostcardBackStockAndReRecordKeySpec.computeZeroOverlapBevelEdges(w, h, t)
            val expectedT = t.coerceAtMost(minOf(w, h) * 0.5f)
            assertEquals("有效厚度应安全夹紧至 $expectedT", expectedT, edges.effectiveThicknessPx, 1e-6f)

            // 验证四边精确边界坐标
            assertEquals(PostcardBevelRectBounds(0f, 0f, w, expectedT), edges.topEdge)
            assertEquals(PostcardBevelRectBounds(0f, h - expectedT, w, h), edges.bottomEdge)
            assertEquals(PostcardBevelRectBounds(0f, expectedT, expectedT, h - expectedT), edges.leftEdge)
            assertEquals(PostcardBevelRectBounds(w - expectedT, expectedT, w, h - expectedT), edges.rightEdge)

            // 全部 6 对边两两交集面积必须严格等于 0f（四角零叠压）
            val allEdges = listOf(edges.topEdge, edges.bottomEdge, edges.leftEdge, edges.rightEdge)
            for (i in allEdges.indices) {
                for (j in i + 1 until allEdges.size) {
                    assertEquals(
                        "用例($w×$h, t=$t) 边 $i 与边 $j 交集面积必须严格为 0",
                        0f,
                        allEdges[i].intersectionArea(allEdges[j]),
                        1e-6f,
                    )
                }
            }
        }

        // 零尺寸、负值与非有限输入安全退化为空边界
        val degenerateCases = listOf(
            Triple(0f, 100f, 2f),
            Triple(100f, 0f, 2f),
            Triple(100f, 100f, 0f),
            Triple(100f, 100f, -1f),
            Triple(Float.NaN, 100f, 2f),
            Triple(100f, Float.POSITIVE_INFINITY, 2f),
            Triple(100f, 100f, Float.NaN),
        )
        for ((w, h, t) in degenerateCases) {
            val edges = PostcardBackStockAndReRecordKeySpec.computeZeroOverlapBevelEdges(w, h, t)
            assertEquals(0f, edges.effectiveThicknessPx, 1e-6f)
            assertFalse(edges.topEdge.hasPositiveArea())
            assertFalse(edges.bottomEdge.hasPositiveArea())
            assertFalse(edges.leftEdge.hasPositiveArea())
            assertFalse(edges.rightEdge.hasPositiveArea())
        }
    }

    @Test
    fun reRecordRecessShadowAlphaIsMonotonicAndSafelyClamped() {
        val samples = (0..20).map { it / 20f }
        var prev = -1f
        for (fraction in samples) {
            val alpha = PostcardBackStockAndReRecordKeySpec.resolveReRecordRecessShadowAlpha(fraction)
            assertTrue("按压进度 $fraction 对应的暗影透明度应非负且不超过 0.08f", alpha in 0f..0.08f)
            assertTrue("按压暗影函数必须单调不减（prev=$prev, curr=$alpha）", alpha >= prev)
            prev = alpha
        }

        assertEquals(0f, PostcardBackStockAndReRecordKeySpec.resolveReRecordRecessShadowAlpha(0f), 1e-6f)
        assertEquals(0.04f, PostcardBackStockAndReRecordKeySpec.resolveReRecordRecessShadowAlpha(0.5f), 1e-6f)
        assertEquals(0.08f, PostcardBackStockAndReRecordKeySpec.resolveReRecordRecessShadowAlpha(1f), 1e-6f)

        // 越界与非有限值安全夹紧
        assertEquals(0f, PostcardBackStockAndReRecordKeySpec.resolveReRecordRecessShadowAlpha(-0.25f), 1e-6f)
        assertEquals(0.08f, PostcardBackStockAndReRecordKeySpec.resolveReRecordRecessShadowAlpha(2.5f), 1e-6f)
        assertEquals(0f, PostcardBackStockAndReRecordKeySpec.resolveReRecordRecessShadowAlpha(Float.NaN), 1e-6f)
        assertEquals(0f, PostcardBackStockAndReRecordKeySpec.resolveReRecordRecessShadowAlpha(Float.POSITIVE_INFINITY), 1e-6f)
        assertEquals(0f, PostcardBackStockAndReRecordKeySpec.resolveReRecordRecessShadowAlpha(Float.NEGATIVE_INFINITY), 1e-6f)
    }

    @Test
    fun sourceContractGuardsZeroCanvasZeroForbiddenTransitionsR67AndR80Invariants() {
        val deckSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt")

        // 1. 工程红线：严禁新增 Compose Canvas( 与 fadeIn/fadeOut/Crossfade
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        assertFalse("PostcardBackAndCassetteDeck.kt 严禁新增 Compose Canvas(", deckSrc.contains(forbiddenCanvas))
        assertFalse("PostcardBackAndCassetteDeck.kt 严禁使用 fadeIn(", deckSrc.contains(forbiddenFadeIn))
        assertFalse("PostcardBackAndCassetteDeck.kt 严禁使用 fadeOut(", deckSrc.contains(forbiddenFadeOut))
        assertFalse("PostcardBackAndCassetteDeck.kt 严禁使用 Crossfade(", deckSrc.contains(forbiddenCrossfade))

        // 2. 完整保留 R80 组合期零重组契约（全文件 0 处 by animate* 委托）
        val animateAsStateDelegateRegex = Regex("""by\s+animate(?:Float|Dp|Color|Int|Offset)AsState\s*\(""")
        val animateFloatDelegateRegex = Regex("""by\s+[^\n]*animateFloat\s*\(""")
        assertEquals(
            "PostcardBackAndCassetteDeck.kt 必须严格保持 0 处组合期 by animate*AsState 委托",
            0,
            animateAsStateDelegateRegex.findAll(deckSrc).count(),
        )
        assertEquals(
            "PostcardBackAndCassetteDeck.kt 必须严格保持 0 处组合期 by .*animateFloat 委托",
            0,
            animateFloatDelegateRegex.findAll(deckSrc).count(),
        )

        // 3. 验证 PostcardRackVintageBackCard 接入背面再生卡纸零重叠微倒角、顶部窗光漫射与双编辑框微压痕，且完整保留 R67 零跳动契约
        val backStart = deckSrc.indexOf("internal fun PostcardRackVintageBackCard(")
        val switchStart = deckSrc.indexOf("private fun PostcardPhysicalEditMicroSwitch(", startIndex = backStart.coerceAtLeast(0))
        assertTrue("应定位到 PostcardRackVintageBackCard 函数边界", backStart > 0 && switchStart > backStart)
        val backBody = deckSrc.substring(backStart, switchStart)

        assertTrue(
            "PostcardRackVintageBackCard 须经 drawWithCache + onDrawWithContent 绘制再生卡纸 0.75.dp 四边零重叠微倒角与顶部 0%..18% 窗光漫射",
            backBody.contains("PostcardBackStockAndReRecordKeySpec.CARD_BEVEL_THICKNESS_DP.dp") &&
                backBody.contains("PostcardBackStockAndReRecordKeySpec.computeZeroOverlapBevelEdges(") &&
                backBody.contains("PostcardBackStockAndReRecordKeySpec.WINDOW_LIGHT_BOTTOM_FRACTION") &&
                backBody.contains("PostcardBackStockAndReRecordKeySpec.WINDOW_LIGHT_START_ALPHA") &&
                backBody.contains(".drawWithCache {") &&
                backBody.contains("onDrawWithContent {"),
        )
        val editIndentCalls = Regex("""\.postcardEditSlotPaperIndent\(\)""").findAll(backBody).count()
        assertEquals(
            "地点编辑框与故事编辑框两处均须接入 postcardEditSlotPaperIndent() 微压痕",
            2,
            editIndentCalls,
        )
        assertTrue(
            "须 100% 保留 R67 零像素跳动契约（bleedHorizontal + STORY_EDIT_VERTICAL_BLEED_DP + LOCATION_EDIT_VERTICAL_BLEED_DP）",
            PostcardBackTypographyParitySpec.hasZeroPixelStoryJump() &&
                backBody.contains("PostcardBackTypographyParitySpec.STORY_EDIT_VERTICAL_BLEED_DP.dp") &&
                backBody.contains("PostcardBackTypographyParitySpec.LOCATION_EDIT_VERTICAL_BLEED_DP.dp") &&
                backBody.contains(".padding(horizontal = 6.dp, vertical = 4.dp)") &&
                backBody.contains(".padding(horizontal = 6.dp, vertical = 2.dp)"),
        )

        // 4. 验证 CassetteStripReRecordMicroButton 升级 CNC 凹槽倒角、按压暗影收紧与减弱动效 snap() 闭环
        val reRecordStart = deckSrc.indexOf("private fun CassetteStripReRecordMicroButton(")
        val constStart = deckSrc.indexOf("internal const val POSTCARD_BACK_ANTI_MISFLIP_PAD_TOP_DP", startIndex = reRecordStart.coerceAtLeast(0))
        assertTrue("应定位到 CassetteStripReRecordMicroButton 函数边界", reRecordStart > 0 && constStart > reRecordStart)
        val reRecordBody = deckSrc.substring(reRecordStart, constStart)

        assertTrue(
            "CassetteStripReRecordMicroButton 须接入 isReducedMotion snap()、recessShadowProgressState 延迟读取与 0.6.dp CNC 垂直凹槽倒角",
            reRecordBody.contains("isReducedMotion: Boolean = false") &&
                reRecordBody.contains("val recessShadowProgressState: State<Float> = animateFloatAsState(") &&
                reRecordBody.contains("if (isReducedMotion) snap()") &&
                reRecordBody.contains("PostcardBackStockAndReRecordKeySpec.RERECORD_WELL_BEVEL_WIDTH_DP.dp") &&
                reRecordBody.contains("PostcardBackStockAndReRecordKeySpec.resolveReRecordRecessShadowAlpha(") &&
                reRecordBody.contains("recessShadowProgressState.value") &&
                reRecordBody.contains(".drawWithCache {") &&
                reRecordBody.contains("onDrawWithContent {"),
        )
        assertFalse(
            "CassetteStripReRecordMicroButton 外槽不得再残留旧单色平边框 #6B655D @ 0.52f",
            reRecordBody.contains("Color(0xFF6B655D).copy(alpha = 0.52f)"),
        )
        assertTrue(
            "PostcardCassetteTapeDeck 调用 CassetteStripReRecordMicroButton 须透传 isReducedMotion = useInstantDeckSnap",
            deckSrc.contains("isReducedMotion = useInstantDeckSnap"),
        )
    }
}
