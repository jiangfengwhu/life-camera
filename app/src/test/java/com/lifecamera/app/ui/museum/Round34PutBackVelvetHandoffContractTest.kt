package com.lifecamera.app.ui.museum

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Round 34/100 P0-2 契约与单元测试：
 * 1. 验证 `PutBackHandoffMath.computeEquivalentBorderPaddingDp` 与 `computeEquivalentCornerRadiusDp`
 *    在 `p = 0f` 时叠乘任意合理 `startScale (0.30f..0.60f)` 后屏幕等效白边严格等于 `4.0f` dp、圆角严格等于 `1.5f` dp；
 * 2. 验证 `PutBackHandoffMath.computeFloatingCardHandoffAlpha` 在 `p >= 0.10f` 为 `1f`、`p = 0.05f` 为 `0.5f`、
 *    `p = 0f` 为 `0f` 且单调无跳变，非回架态恒为 `1f`；
 * 3. 验证 `MuseumExhibitDetailScreen.kt` 使用临界阻尼（`dampingRatio = 1.0f`）+ 亚像素阈值（`visibilityThreshold <= 0.001f`）
 *    + 并行 `coroutineScope` 三轨回架 + 后台残余偏角归正 + `PostcardRack3D.kt` 实时 `LayoutCoordinates.boundsInRoot()`；
 * 4. 守护红线：零新增 `Canvas(`、零 `fadeIn`/`fadeOut`/`Crossfade`、总 PBR `< 2 MB`。
 */
class Round34PutBackVelvetHandoffContractTest {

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
    fun equivalentBorderPaddingAndCornerRadiusConvergeExactlyToSlotPixelsAtZeroProgress() {
        val scales = listOf(0.30f, 0.36f, 0.42f, 0.46f, 0.52f, 0.60f)
        for (startScale in scales) {
            val borderAtZero = PutBackHandoffMath.computeEquivalentBorderPaddingDp(
                progress = 0f,
                startScale = startScale,
            )
            val cornerAtZero = PutBackHandoffMath.computeEquivalentCornerRadiusDp(
                progress = 0f,
                startScale = startScale,
            )
            assertEquals(
                "startScale=$startScale 时 p=0 叠乘后屏幕白边须严格等于 4.0dp",
                4.0f,
                borderAtZero * startScale,
                1e-4f,
            )
            assertEquals(
                "startScale=$startScale 时 p=0 叠乘后屏幕圆角须严格等于 1.5dp",
                1.5f,
                cornerAtZero * startScale,
                1e-4f,
            )

            // p = 1f 时严格等于展开大卡的 10.0dp 白边与 2.0dp 圆角
            val borderAtOne = PutBackHandoffMath.computeEquivalentBorderPaddingDp(
                progress = 1f,
                startScale = startScale,
            )
            val cornerAtOne = PutBackHandoffMath.computeEquivalentCornerRadiusDp(
                progress = 1f,
                startScale = startScale,
            )
            assertEquals("p=1 时白边须为 10.0dp", 10.0f, borderAtOne, 1e-4f)
            assertEquals("p=1 时圆角须为 2.0dp", 2.0f, cornerAtOne, 1e-4f)

            // 屏幕等效白边与圆角随 p ∈ [0, 1] 单调递增且平滑无跳变
            var prevScreenBorder = -1f
            var prevScreenCorner = -1f
            for (step in 0..20) {
                val p = step / 20f
                val currentScale = startScale + (1f - startScale) * p
                val screenBorder = PutBackHandoffMath.computeEquivalentBorderPaddingDp(p, startScale) * currentScale
                val screenCorner = PutBackHandoffMath.computeEquivalentCornerRadiusDp(p, startScale) * currentScale
                assertTrue("屏幕等效白边须单调递增 (p=$p)", screenBorder >= prevScreenBorder - 1e-5f)
                assertTrue("屏幕等效圆角须单调递增 (p=$p)", screenCorner >= prevScreenCorner - 1e-5f)
                prevScreenBorder = screenBorder
                prevScreenCorner = screenCorner
            }
        }

        // 非有限输入安全兜底
        assertTrue(PutBackHandoffMath.computeEquivalentBorderPaddingDp(Float.NaN, Float.NaN).isFinite())
        assertTrue(PutBackHandoffMath.computeEquivalentCornerRadiusDp(Float.POSITIVE_INFINITY, -1f).isFinite())
    }

    @Test
    fun floatingCardHandoffAlphaSmoothlyDissolvesInFinalSixPercentTailWithoutJumps() {
        assertEquals(0.06f, PutBackHandoffMath.PUT_BACK_HANDOFF_START_PROGRESS, 1e-6f)

        // 非回架态（抽卡入场或详情浏览）恒为 1f
        for (p in listOf(0f, 0.03f, 0.06f, 0.10f, 0.50f, 1.0f)) {
            assertEquals(
                "非回架态 p=$p 浮卡透明度须恒为 1f",
                1f,
                PutBackHandoffMath.computeFloatingCardHandoffAlpha(progress = p, isReturningToRack = false),
                1e-6f,
            )
        }

        // 回架态：p >= 0.06f 为 1f，p = 0.03f 为 0.5f，p = 0f 为 0f
        assertEquals(1f, PutBackHandoffMath.computeFloatingCardHandoffAlpha(1.0f, isReturningToRack = true), 1e-6f)
        assertEquals(1f, PutBackHandoffMath.computeFloatingCardHandoffAlpha(0.50f, isReturningToRack = true), 1e-6f)
        assertEquals(1f, PutBackHandoffMath.computeFloatingCardHandoffAlpha(0.10f, isReturningToRack = true), 1e-6f)
        assertEquals(1f, PutBackHandoffMath.computeFloatingCardHandoffAlpha(0.06f, isReturningToRack = true), 1e-6f)
        assertEquals(0.5f, PutBackHandoffMath.computeFloatingCardHandoffAlpha(0.03f, isReturningToRack = true), 1e-5f)
        assertEquals(0f, PutBackHandoffMath.computeFloatingCardHandoffAlpha(0.0f, isReturningToRack = true), 1e-6f)

        // 单调递增且无阶跃跳变
        var prev = -1f
        for (i in 0..100) {
            val p = i / 100f
            val a = PutBackHandoffMath.computeFloatingCardHandoffAlpha(p, isReturningToRack = true)
            assertTrue("handoffAlpha 须落在 [0, 1]，实测 $a", a in 0f..1f)
            assertTrue("handoffAlpha 须随 p 单调不减 (p=$p, prev=$prev, cur=$a)", a >= prev - 1e-6f)
            if (prev >= 0f) {
                assertTrue("相邻 0.01 步长透明度变化不得超过 0.17 (p=$p)", a - prev <= 0.17f)
            }
            prev = a
        }

        // 非有限输入安全归零
        assertEquals(0f, PutBackHandoffMath.computeFloatingCardHandoffAlpha(Float.NaN, isReturningToRack = true), 1e-6f)
    }

    @Test
    fun detailScreenUsesCriticallyDampedSubpixelSpringParallelPutBackAndLiveRackCoords() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        val rackSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt")

        // 1. 临界阻尼 dampingRatio = 1.0f + 亚像素 visibilityThreshold <= 0.001f
        assertTrue(
            "回架弹簧必须采用临界阻尼 dampingRatio = 1.0f",
            detailSrc.contains("dampingRatio = 1.0f"),
        )
        val thresholdRegex = Regex("""visibilityThreshold\s*=\s*([0-9]*\.?[0-9]+)f""")
        val thresholds = thresholdRegex.findAll(detailSrc).mapNotNull { it.groupValues[1].toFloatOrNull() }.toList()
        assertTrue(
            "MuseumExhibitDetailScreen 须配置 <= 0.001f 的亚像素 visibilityThreshold，当前匹配：$thresholds",
            thresholds.any { it in 0.00001f..0.001f },
        )

        // 2. 并行 coroutineScope 三轨回架 + 入槽触觉延后至 p <= 0.015f
        val putBackSectionStart = detailSrc.indexOf("fun triggerPutBackToRack()")
        assertTrue("Expected triggerPutBackToRack() in MuseumExhibitDetailScreen.kt", putBackSectionStart >= 0)
        val putBackSection = detailSrc.substring(putBackSectionStart, (putBackSectionStart + 3200).coerceAtMost(detailSrc.length))
        assertTrue(
            "triggerPutBackToRack 须使用 coroutineScope 并行驱动按钮退场、3D 翻正与入槽动画",
            putBackSection.contains("coroutineScope {") &&
                putBackSection.contains("putBackCapsuleExitAlpha.animateTo(") &&
                putBackSection.contains("flipRotationAnim.animateTo(") &&
                putBackSection.contains("pullOutProgress.animateTo(") &&
                putBackSection.contains("value <= 0.015f"),
        )

        // 3. 末段前挡丝双层平滑交接 & 等效白边/圆角接线
        assertTrue(
            "详情页须在 p <= PUT_BACK_HANDOFF_START_PROGRESS 提前释放底层真槽位并在 graphicsLayer 中乘以 handoffAlpha",
            detailSrc.contains("PutBackHandoffMath.PUT_BACK_HANDOFF_START_PROGRESS") &&
                detailSrc.contains("PutBackHandoffMath.computeFloatingCardHandoffAlpha(") &&
                detailSrc.contains("PutBackHandoffMath.computeEquivalentBorderPaddingDp(") &&
                detailSrc.contains("PutBackHandoffMath.computeEquivalentCornerRadiusDp("),
        )

        // 4. 后台残余偏角平滑归正 & PostcardRack3D 实时 LayoutCoordinates 取数
        assertTrue(
            "详情页须在进入时检测并归正 PostcardRackSharedState.rackYawDegrees 至最近 90° 整数面",
            detailSrc.contains("PostcardRackContract.computeSnapTargetYawDegrees("),
        )
        assertTrue(
            "PostcardRack3D 须保存 LayoutCoordinates 并经 isAttached 校验实时调用 boundsInRoot()",
            rackSrc.contains("LayoutCoordinates") &&
                rackSrc.contains("it.isAttached") &&
                rackSrc.contains("resolveLiveSlotBoundsInRoot()"),
        )
    }

    @Test
    fun round34RespectsCanvasFadeAndPbrBudgetRedlines() {
        val appRoot = resolveAppRoot()
        val drawableDir = File(appRoot, "src/main/res/drawable-nodpi")
        val totalPbrBytes = drawableDir.listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() } ?: 0L
        assertTrue(
            "全站 PBR 总体积 (${totalPbrBytes / 1024} KB) 必须严格 < 2 MB",
            totalPbrBytes in 1L until 2_000_000L,
        )

        val rackSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt")
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        listOf("PostcardRack3D.kt" to rackSrc, "MuseumExhibitDetailScreen.kt" to detailSrc).forEach { (name, src) ->
            assertFalse("$name 严禁新增 Compose Canvas(", src.contains(forbiddenCanvas))
            assertFalse("$name 严禁使用 fadeIn(", src.contains(forbiddenFadeIn))
            assertFalse("$name 严禁使用 fadeOut(", src.contains(forbiddenFadeOut))
            assertFalse("$name 严禁使用 Crossfade(", src.contains(forbiddenCrossfade))
        }
    }
}
