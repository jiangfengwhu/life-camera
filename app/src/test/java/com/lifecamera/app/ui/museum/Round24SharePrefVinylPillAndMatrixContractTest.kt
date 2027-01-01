package com.lifecamera.app.ui.museum

import com.lifecamera.app.ui.detail.ShareCardStyle
import com.lifecamera.app.ui.detail.ShareCardStylePreference
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第二十四轮（Batch 6 收官轮：爆款传播与复访体验冲刺专项）契约守护测试：
 * 1. 验证轻量晒图皮肤偏好持久化（ShareCardStylePreference）与详情页初始化读取、切换立即持久化、
 *    350ms 后台静默按用户当前偏爱皮肤预热；
 * 2. 验证详情正面声波微胶囊播放态强化：基于 1Hz displayElapsedSec 实时显示已播秒数（如 0:00 / 0:06）与等宽 tnum，
 *    以及 MiniVinyl 图标经 graphicsLayer 延迟读值以约 45°/s 匀速慢转（零重组）；
 * 3. 验证零文案纯照片「徕卡画幅」第 8 屏实渲纳入 UiBeforeAfterScreenshotTest 与 scripts/stitch_before_after.py 8 屏拼接矩阵；
 * 4. 验证严守零新增 Compose 绘图画布、零禁用转场红线及离线 PBR 总资产 < 2 MB。
 */
class Round24SharePrefVinylPillAndMatrixContractTest {

    private fun resolveAppRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return when {
            File(cwd, "src/main/java").isDirectory -> cwd
            File(cwd, "app/src/main/java").isDirectory -> File(cwd, "app")
            else -> cwd
        }
    }

    private fun resolveRepoRoot(): File {
        val appRoot = resolveAppRoot()
        return if (appRoot.name == "app") appRoot.parentFile ?: appRoot else appRoot
    }

    private fun readSource(relativePath: String): String {
        val appRoot = resolveAppRoot()
        val file = File(appRoot, relativePath)
        assertTrue("Expected source file to exist: ${file.absolutePath}", file.isFile)
        return file.readText()
    }

    @Test
    fun shareCardStylePreferenceResolvesDefaultsAndWiresDetailPreheat() {
        assertEquals(ShareCardStyle.WARM_COTTON, ShareCardStylePreference.DEFAULT_STYLE)
        assertEquals(ShareCardStyle.WARM_COTTON, ShareCardStylePreference.resolveStyle(null))
        assertEquals(ShareCardStyle.WARM_COTTON, ShareCardStylePreference.resolveStyle(""))
        assertEquals(ShareCardStyle.WARM_COTTON, ShareCardStylePreference.resolveStyle("UNKNOWN_SKIN"))
        assertEquals(ShareCardStyle.WARM_COTTON, ShareCardStylePreference.resolveStyle("WARM_COTTON"))
        assertEquals(ShareCardStyle.DARKROOM_VINYL, ShareCardStylePreference.resolveStyle("DARKROOM_VINYL"))

        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertTrue(
            "详情页须默认读取用户上次偏爱的 ShareCardStyle、切换时持久化并按偏爱皮肤执行 350ms 静默预热",
            detailSrc.contains("ShareCardStylePreference.readPreferredStyle(context)") &&
                detailSrc.contains("ShareCardStylePreference.savePreferredStyle(context, targetStyle)") &&
                detailSrc.contains("LaunchedEffect(activeRecord.id, selectedShareCardStyle)") &&
                detailSrc.contains("delay(350L)") &&
                detailSrc.contains("val preheatStyle = selectedShareCardStyle") &&
                detailSrc.contains("style = preheatStyle"),
        )
    }

    @Test
    fun frontVoiceCapsuleShowsLive1HzElapsedSecondsAndSpinsMiniVinylAt45DegPerSec() {
        assertEquals("留声", formatFrontVoiceCapsuleDuration(durationMs = 0L, isPlaying = false, elapsedMs = 0L))
        assertEquals("0:14", formatFrontVoiceCapsuleDuration(durationMs = 14_000L, isPlaying = false, elapsedMs = 0L))
        assertEquals("0:00", formatFrontVoiceCapsuleDuration(durationMs = 14_000L, isPlaying = true, elapsedMs = 0L))
        assertEquals("0:06", formatFrontVoiceCapsuleDuration(durationMs = 14_000L, isPlaying = true, elapsedMs = 6_000L))
        assertEquals("1:05", formatFrontVoiceCapsuleDuration(durationMs = 90_000L, isPlaying = true, elapsedMs = 65_000L))

        assertEquals(45f, FRONT_MINI_VINYL_TARGET_SPEED_DEG_PER_SEC, 0.01f)
        assertEquals(0f, computeFrontMiniVinylRotationDeg(0f), 0.01f)
        assertEquals(45f, computeFrontMiniVinylRotationDeg(118f), 0.05f)
        assertEquals(0f, computeFrontMiniVinylRotationDeg(Float.NaN), 0.01f)
        val wrapped = computeFrontMiniVinylRotationDeg(118f * 9f)
        assertTrue("旋转角度须规范化到 [0, 360)，实际=$wrapped", wrapped in 0f..360f)

        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertTrue(
            "正面声波微胶囊须消费 1Hz displayElapsedSec、使用 tnum 等宽字体并在 graphicsLayer 中以约 45°/s 旋转 MiniVinyl",
            detailSrc.contains("voiceElapsedMs = displayElapsedSec * 1000L") &&
                detailSrc.contains("Color(0xFFC26442).copy(alpha = 0.82f)") &&
                detailSrc.contains("rotationZ = computeFrontMiniVinylRotationDeg(reelAngleDeg)") &&
                detailSrc.contains("fontFeatureSettings = \"tnum\""),
        )
    }

    @Test
    fun storylessLeicaFrame8thScreenIsWiredIntoScreenshotTestAndStitchScript() {
        val screenshotTestSrc = readSource("src/test/java/com/lifecamera/app/ui/UiBeforeAfterScreenshotTest.kt")
        assertTrue(
            "UiBeforeAfterScreenshotTest 须重置晒图皮肤偏好并包含第 8 屏零文案纯照片徕卡画幅实渲测试",
            screenshotTestSrc.contains("ShareCardStylePreference.clearForTests(appContext)") &&
                screenshotTestSrc.contains("fun capture_08_share_card_no_story()") &&
                screenshotTestSrc.contains("08_share_card_no_story.png") &&
                screenshotTestSrc.contains("note = \"\""),
        )

        val stitchScript = File(resolveRepoRoot(), "scripts/stitch_before_after.py")
        assertTrue("Expected stitch_before_after.py to exist", stitchScript.isFile)
        val stitchSrc = stitchScript.readText()
        assertTrue(
            "stitch_before_after.py 须支持第 8 屏 08_share_card_no_story.png 标头与缺失占位",
            stitchSrc.contains("08_share_card_no_story.png") &&
                stitchSrc.contains("build_missing_before_placeholder"),
        )
    }

    @Test
    fun round24ModifiedFilesRespectEngineeringRedlinesAndAssetBudget() {
        val targets = listOf(
            "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
            "src/main/java/com/lifecamera/app/ui/detail/ShareCardStylePreference.kt",
        )
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        targets.forEach { relPath ->
            val src = readSource(relPath)
            assertFalse("$relPath 严禁新增 Compose 绘图画布调用", src.contains(forbiddenCanvas))
            assertFalse("$relPath 严禁使用淡入转场", src.contains(forbiddenFadeIn))
            assertFalse("$relPath 严禁使用淡出转场", src.contains(forbiddenFadeOut))
            assertFalse("$relPath 严禁使用交叉淡入淡出", src.contains(forbiddenCrossfade))
        }

        val drawableDir = File(resolveAppRoot(), "src/main/res/drawable-nodpi")
        val totalPbrBytes = drawableDir
            .listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() }
            ?: 0L
        assertTrue(
            "PBR 总资产体积 (${totalPbrBytes / 1024} KB) 须严格小于 2 MB",
            totalPbrBytes in 1L until 2_000_000L,
        )
    }
}
