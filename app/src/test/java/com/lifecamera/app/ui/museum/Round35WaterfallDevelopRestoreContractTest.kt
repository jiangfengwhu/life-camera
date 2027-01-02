package com.lifecamera.app.ui.museum

import com.lifecamera.app.shaders.PhotoDissolveRebuildShader
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Round 35/100 P0-3 契约与单元测试（像素针瀑布显影动画 100% 满血还原与升级）：
 * 1. 验证 `MuseumExhibitDetailScreen.kt` 调用 `PhotoDissolveRebuildShader.createRenderEffectOrNull` 时传入 `warmPaperMode = false`，
 *    且 `PostcardRackFrontCard` 显影内腔使用纯黑曜石底 `Color(0xFF010102)`；
 * 2. 验证时长恢复为 `PhotoDissolveRebuildShader.TOTAL_DURATION_MS`（`1650`）+ `LinearEasing`，无外层双重缓动挤压；
 * 3. 验证显影起跑值 `>= 0.002f`（跨过 `IDLE_START_THRESHOLD = 0.001f`），彻底消除首帧闪现原图缺陷；
 * 4. 验证 `PostcardRackFrontCard` 接收 `developProgressProvider: () -> Float` 与 `developTimeSecondsProvider: () -> Float`，
 *    使用 `derivedStateOf` 隔离布尔态并在 `graphicsLayer` 延迟读值且完成态显式置 `renderEffect = null`；
 * 5. 验证物理节拍升级：起跑 `HapticCue.TICK`、定格 `1.0f -> 1.012f -> 1.0f` 微呼吸 + `HapticCue.CONFIRM`、赏片停顿 `600L`；
 * 6. 守护红线：零新增 `Canvas(`、零 `fadeIn`/`fadeOut`/`Crossfade`、全站 PBR `< 2 MB`。
 */
class Round35WaterfallDevelopRestoreContractTest {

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
    fun detailScreenRestoresObsidianDarkroomOpticalContrastAndFalseWarmPaperMode() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        val frontCardStart = detailSrc.indexOf("private fun PostcardRackFrontCard(")
        assertTrue("Expected PostcardRackFrontCard in MuseumExhibitDetailScreen.kt", frontCardStart >= 0)
        val frontCardSection = detailSrc.substring(
            frontCardStart,
            (frontCardStart + 7200).coerceAtMost(detailSrc.length),
        )

        assertTrue(
            "MuseumExhibitDetailScreen 传给 PhotoDissolveRebuildShader.createRenderEffectOrNull 的 warmPaperMode 必须为 false",
            frontCardSection.contains("PhotoDissolveRebuildShader.createRenderEffectOrNull(") &&
                frontCardSection.contains("warmPaperMode = false"),
        )
        assertFalse(
            "MuseumExhibitDetailScreen 严禁继续开启 warmPaperMode = true 砍掉 64% 棱镜亮度",
            frontCardSection.contains("warmPaperMode = true"),
        )
        assertTrue(
            "显影内腔必须使用纯黑曜石暗房底色 Color(0xFF010102)",
            frontCardSection.contains("0xFF010102"),
        )
    }

    @Test
    fun detailScreenRestoresGolden1650msLinearTimelineAndSkipsFirstFrameFlash() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertEquals(1650, PhotoDissolveRebuildShader.TOTAL_DURATION_MS)
        assertEquals(0.001f, PhotoDissolveRebuildShader.IDLE_START_THRESHOLD, 1e-6f)
        assertFalse(
            "0.002f 必须越过 IDLE_START_THRESHOLD，确保首帧即进入暗房显影 Shader",
            PhotoDissolveRebuildShader.shouldSkipEffect(0.002f),
        )

        val developEffectStart = detailSrc.indexOf("LaunchedEffect(activeRecord.id, autoDevelopAndPutBack)")
        assertTrue("Expected autoDevelopAndPutBack LaunchedEffect", developEffectStart >= 0)
        val developEffectSection = detailSrc.substring(
            developEffectStart,
            (developEffectStart + 2600).coerceAtMost(detailSrc.length),
        )

        assertTrue(
            "显影动画时长必须恢复为 PhotoDissolveRebuildShader.TOTAL_DURATION_MS (1650ms)",
            developEffectSection.contains("durationMillis = PhotoDissolveRebuildShader.TOTAL_DURATION_MS"),
        )
        assertTrue(
            "显影主时间轴必须使用 LinearEasing，交由 Shader 内部精确控制三段节奏",
            developEffectSection.contains("easing = LinearEasing"),
        )
        assertFalse(
            "显影主时间轴严禁继续压短至 1280ms 或外层叠加 FastOutSlowInEasing",
            developEffectSection.contains("durationMillis = 1280") ||
                developEffectSection.contains("FastOutSlowInEasing"),
        )

        val snapRegex = Regex("""developProgressAnim\.snapTo\(\s*([0-9]*\.?[0-9]+)f\s*\)""")
        val startValues = snapRegex.findAll(developEffectSection)
            .mapNotNull { it.groupValues[1].toFloatOrNull() }
            .filter { it < 0.5f }
            .toList()
        assertTrue(
            "启动显影 snapTo 起跑值必须 >= 0.002f 以跨过 IDLE_START_THRESHOLD，当前匹配：$startValues",
            startValues.isNotEmpty() && startValues.all { it >= 0.002f },
        )
    }

    @Test
    fun frontCardUsesZeroRecompositionLambdaProvidersAndPhysicalCadenceUpgrade() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        val frontCardStart = detailSrc.indexOf("private fun PostcardRackFrontCard(")
        assertTrue("Expected PostcardRackFrontCard definition", frontCardStart >= 0)
        val frontCardSection = detailSrc.substring(
            frontCardStart,
            (frontCardStart + 7200).coerceAtMost(detailSrc.length),
        )

        // 1. Lambda 下沉与 derivedStateOf 布尔隔离 + graphicsLayer 延迟读值 + 完成态 renderEffect = null
        assertTrue(
            "PostcardRackFrontCard 必须接收 developProgressProvider: () -> Float",
            frontCardSection.contains("developProgressProvider: () -> Float"),
        )
        assertTrue(
            "PostcardRackFrontCard 必须接收 developTimeSecondsProvider: () -> Float",
            frontCardSection.contains("developTimeSecondsProvider: () -> Float"),
        )
        assertTrue(
            "必须使用 derivedStateOf 结合 COMPLETION_ZERO_THRESHOLD 隔离 Shader 挂载布尔态",
            frontCardSection.contains("derivedStateOf") &&
                frontCardSection.contains("PhotoDissolveRebuildShader.COMPLETION_ZERO_THRESHOLD"),
        )
        val graphicsLayerIdx = frontCardSection.indexOf(".graphicsLayer {")
        assertTrue("PostcardRackFrontCard 内应存在 graphicsLayer 延迟读值块", graphicsLayerIdx >= 0)
        val afterGraphicsLayer = frontCardSection.substring(graphicsLayerIdx)
        assertTrue(
            "graphicsLayer 内必须延迟读取 developProgressProvider() 与 developTimeSecondsProvider() 并在完成态置 renderEffect = null",
            afterGraphicsLayer.contains("developProgressProvider()") &&
                afterGraphicsLayer.contains("developTimeSecondsProvider()") &&
                afterGraphicsLayer.contains("renderEffect = null"),
        )

        // 2. 物理节拍升级：t=0ms 点燃微震、t=1650ms 定格微呼吸 + HapticCue.CONFIRM、600L 赏片停顿
        val developEffectStart = detailSrc.indexOf("LaunchedEffect(activeRecord.id, autoDevelopAndPutBack)")
        val developEffectSection = detailSrc.substring(
            developEffectStart,
            (developEffectStart + 2600).coerceAtMost(detailSrc.length),
        )
        assertTrue(
            "起跑切入暗房须触发 HapticCue.TICK 点燃微震",
            developEffectSection.contains("HapticCue.TICK"),
        )
        assertTrue(
            "定格成片须触发 HapticCue.CONFIRM (volume = 0.68f) 与 1.012f 微呼吸弹簧",
            developEffectSection.contains("HapticCue.CONFIRM") &&
                developEffectSection.contains("0.68f") &&
                developEffectSection.contains("1.012f") &&
                developEffectSection.contains("dampingRatio = 0.72f") &&
                developEffectSection.contains("stiffness = 480f"),
        )
        assertTrue(
            "自动回架前赏片停顿必须升级至 600L",
            developEffectSection.contains("delay(600L)"),
        )
    }

    @Test
    fun round35RespectsCanvasFadeAndPbrBudgetRedlines() {
        val appRoot = resolveAppRoot()
        val drawableDir = File(appRoot, "src/main/res/drawable-nodpi")
        val totalPbrBytes = drawableDir.listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() } ?: 0L
        assertTrue(
            "全站 PBR 总体积 (${totalPbrBytes / 1024} KB) 必须严格 < 2 MB",
            totalPbrBytes in 1L until 2_000_000L,
        )

        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        assertFalse("MuseumExhibitDetailScreen.kt 严禁新增 Compose Canvas(", detailSrc.contains(forbiddenCanvas))
        assertFalse("MuseumExhibitDetailScreen.kt 严禁使用 fadeIn(", detailSrc.contains(forbiddenFadeIn))
        assertFalse("MuseumExhibitDetailScreen.kt 严禁使用 fadeOut(", detailSrc.contains(forbiddenFadeOut))
        assertFalse("MuseumExhibitDetailScreen.kt 严禁使用 Crossfade(", detailSrc.contains(forbiddenCrossfade))
    }
}
