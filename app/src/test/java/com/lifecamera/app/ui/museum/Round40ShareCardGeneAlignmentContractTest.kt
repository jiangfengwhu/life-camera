package com.lifecamera.app.ui.museum

import com.lifecamera.app.PbrWebpAlphaVerifier
import com.lifecamera.app.ui.detail.EditorialShareCardRenderer
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Round 40/100（Batch 10 — 3:4 导出晒图卡基因 100% 对齐 R36/R37 & R39 动效微注清零）纯 JVM 契约测试：
 * 1. 验证 `EditorialShareCardRenderer.kt` 加载 `R.font.yozai_handwriting`（经安全 fallback）并应用于 3:4 晒图卡故事正文与手写落款，
 *    暖棉纸与暗房黑胶双皮肤分别配置深炭墨与暖象牙白高对比墨色；
 * 2. 验证有语音晒图卡底部留声标识已升级为微缩哑光黑/拉丝金属双卷轴 PBR 磁带条（复用 R36 高清 PBR 资产、暖琥珀微光点、tnum 时长与双皮肤融纸压印微边），
 *    同时保持无语音纯照片 EXIF / `XIANGSU · ARCHIVE` 对称收口不受影响；
 * 3. 验证 `MuseumExhibitDetailScreen.kt` 的 `ShareCardPreviewOverlay` 已将 `savePillContentColor` 改为 `State<Color>` 延迟读取并拆分最小作用域 `SharePreviewSavePillContent`；
 * 4. 验证复用的 3 张微缩磁带 PBR WebP 外沿 4px 严格 `max_alpha == 0`（纯 JVM `PbrWebpAlphaVerifier`）且全站 PBR 总包体 `< 1.5 MB`；
 * 5. 守护工程红线：零新增 Compose `Canvas(`、零 `fadeIn`/`fadeOut`/`Crossfade`，严禁调用 `python3` / `PIL`。
 */
class Round40ShareCardGeneAlignmentContractTest {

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
    fun shareCardRendererLoadsYozaiHandwritingWithFallbackAndAppliesToStoryAndSignature() {
        val rendererSrc = readSource("src/main/java/com/lifecamera/app/ui/detail/EditorialShareCardRenderer.kt")
        assertTrue(
            "EditorialShareCardRenderer 必须经 loadTypefaceOrFallback 加载 R.font.yozai_handwriting 并保留安全 fallback",
            rendererSrc.contains("val handwritingTypeface = loadTypefaceOrFallback(context, R.font.yozai_handwriting, serifTypeface)") &&
                rendererSrc.contains("ResourcesCompat.getFont(context, fontResId)"),
        )

        val storyIdx = rendererSrc.indexOf("val storyPaint = TextPaint(")
        assertTrue("应存在 storyPaint 定义", storyIdx > 0)
        val storySnippet = rendererSrc.substring(storyIdx, (storyIdx + 420).coerceAtMost(rendererSrc.length))
        assertTrue(
            "3:4 晒图卡故事正文须接入 handwritingTypeface、暖棉纸深炭墨 #241E19 与暗房黑胶暖象牙白 #F4ECE0",
            storySnippet.contains("typeface = handwritingTypeface") &&
                storySnippet.contains("#241E19") &&
                storySnippet.contains("#F4ECE0") &&
                storySnippet.contains("textSize = 38f") &&
                storySnippet.contains("letterSpacing = 0.03f"),
        )

        val sigIdx = rendererSrc.indexOf("val signaturePaint = TextPaint(")
        assertTrue("应存在 signaturePaint 定义", sigIdx > 0)
        val sigSnippet = rendererSrc.substring(sigIdx, (sigIdx + 460).coerceAtMost(rendererSrc.length))
        assertTrue(
            "3:4 晒图卡底部落款须同步使用 handwritingTypeface",
            sigSnippet.contains("typeface = handwritingTypeface"),
        )
    }

    @Test
    fun shareCardRendererUpgradesVoicedBadgeToMiniaturePbrCassetteStripAndPreservesVoicelessFooter() {
        assertEquals("00:14", EditorialShareCardRenderer.formatMiniCassetteDuration(14_000L))
        assertEquals("01:05", EditorialShareCardRenderer.formatMiniCassetteDuration(65_000L))
        assertEquals("留声", EditorialShareCardRenderer.formatMiniCassetteDuration(0L))
        assertEquals("留声", EditorialShareCardRenderer.formatMiniCassetteDuration(-1_000L))

        // 无语音纯照片仍保持 EXIF / XIANGSU · ARCHIVE 对称收口，有语音返回 null 交由微缩 PBR 磁带条占据
        assertNull(EditorialShareCardRenderer.resolveShareCardFooterLeftText(hasVoiceMemo = true, exifSummary = "35mm · f/1.8"))
        assertEquals(
            "35mm · f/1.8",
            EditorialShareCardRenderer.resolveShareCardFooterLeftText(hasVoiceMemo = false, exifSummary = "35mm · f/1.8"),
        )
        assertEquals(
            "XIANGSU · ARCHIVE",
            EditorialShareCardRenderer.resolveShareCardFooterLeftText(hasVoiceMemo = false, exifSummary = null),
        )

        val rendererSrc = readSource("src/main/java/com/lifecamera/app/ui/detail/EditorialShareCardRenderer.kt")
        assertTrue(
            "有语音分支必须调用 drawMiniaturePbrCassetteStrip 渲染微缩双卷轴 PBR 磁带条",
            rendererSrc.contains("drawMiniaturePbrCassetteStrip(") &&
                rendererSrc.contains("R.drawable.pbr_cassette_strip_shell") &&
                rendererSrc.contains("R.drawable.pbr_cassette_micro_reel") &&
                rendererSrc.contains("R.drawable.pbr_cassette_strip_glass") &&
                rendererSrc.contains("formatMiniCassetteDuration(voiceDurationMs)") &&
                rendererSrc.contains("0xE8, 0xA8, 0x49") &&
                rendererSrc.contains("#F2BE68"),
        )
        assertTrue(
            "微缩 PBR 磁带条须适配暖棉纸与暗房黑胶双皮肤融纸压印微边并严格回收解码位图",
            rendererSrc.contains("if (!shellBmp.isRecycled) shellBmp.recycle()") &&
                rendererSrc.contains("if (!reelBmp.isRecycled) reelBmp.recycle()") &&
                rendererSrc.contains("if (!glassBmp.isRecycled) glassBmp.recycle()") &&
                rendererSrc.contains("0x8A, 0x79, 0x64") &&
                rendererSrc.contains("0xD4, 0xB8, 0x8C"),
        )
    }

    @Test
    fun sharePreviewSavePillContentColorUsesDeferredStateReadInMinimalScope() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertFalse(
            "ShareCardPreviewOverlay 不得再在父级组合期代理读取 val savePillContentColor by animateColorAsState",
            detailSrc.contains("val savePillContentColor by animateColorAsState("),
        )
        assertTrue(
            "ShareCardPreviewOverlay 必须持有 savePillContentColorState 并下沉至最小作用域 SharePreviewSavePillContent",
            detailSrc.contains("val savePillContentColorState = animateColorAsState(") &&
                detailSrc.contains("SharePreviewSavePillContent(") &&
                detailSrc.contains("contentColorState = savePillContentColorState") &&
                detailSrc.contains("private fun SharePreviewSavePillContent(") &&
                detailSrc.contains("contentColorState: State<Color>"),
        )
    }

    @Test
    fun cassettePbrAssetsPassPureJvmOuterEdgeZeroAlphaAnd15MbBudget() {
        val drawableDir = File(resolveAppRoot(), "src/main/res/drawable-nodpi")
        val cassetteAssets = listOf(
            "pbr_cassette_strip_shell.webp",
            "pbr_cassette_micro_reel.webp",
            "pbr_cassette_strip_glass.webp",
        )
        cassetteAssets.forEach { name ->
            val file = File(drawableDir, name)
            assertTrue("微缩 PBR 磁带资产必须存在且非空: $name", file.isFile && file.length() > 128L)
        }

        PbrWebpAlphaVerifier.assertOuterEdgeZeroAlpha(
            drawableDir = drawableDir,
            assetNames = cassetteAssets,
            bandPx = 4,
            failureMessagePrefix = "Round 40 复用微缩磁带 PBR 贴图外沿 4px 须严格 max_alpha == 0",
        )

        val totalPbrBytes = drawableDir
            .listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() }
            ?: 0L
        assertTrue(
            "全站 PBR 总包体 (${totalPbrBytes / 1024} KB) 须严格 < 1.5 MB",
            totalPbrBytes in 1L until 1_500_000L,
        )
    }

    @Test
    fun round40RespectsEngineeringRedlines() {
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("

        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertFalse("MuseumExhibitDetailScreen.kt 严禁新增 Compose Canvas(", detailSrc.contains(forbiddenCanvas))
        assertFalse("MuseumExhibitDetailScreen.kt 严禁使用 fadeIn(", detailSrc.contains(forbiddenFadeIn))
        assertFalse("MuseumExhibitDetailScreen.kt 严禁使用 fadeOut(", detailSrc.contains(forbiddenFadeOut))
        assertFalse("MuseumExhibitDetailScreen.kt 严禁使用 Crossfade(", detailSrc.contains(forbiddenCrossfade))
    }
}
