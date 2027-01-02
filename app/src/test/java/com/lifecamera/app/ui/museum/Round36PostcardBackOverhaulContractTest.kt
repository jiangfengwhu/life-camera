package com.lifecamera.app.ui.museum

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Round 36/100（P0-4 最高优先级推翻重做：明信片背面去横线留白 + 内嵌真实手写体 + 无文字拟物物理编辑微开关 + 46dp 极简 PBR 细条磁带）契约测试：
 * 1. 验证 `yozai_handwriting.ttf` 存在且 `LifeFonts.Handwriting` 应用于背面正文、地点与落款，且未覆盖 `LifeFonts.DisplaySerif`；
 * 2. 验证 `PostcardBackAndCassetteDeck.kt` 已彻底移除 `PostcardAddressRuleLine` 及 `1.dp` 水平分隔线（整张背面 0 条横线）；
 * 3. 验证只读态正文/地点不存在 `.clickable { onToggleBackEditing() }` 误触编辑；
 * 4. 验证明信片背面不存在 `"编辑"` / `"完成"` 可见文字按钮，改用纯图标物理编辑微开关 PBR 资产（`pbr_btn_edit_well` / `pbr_btn_edit_keycap_idle` / `pbr_btn_edit_keycap_active`）；
 * 5. 验证极简磁带细条高度 `46.dp` 与 3 张细条 PBR 资产（`pbr_cassette_strip_shell` / `pbr_cassette_micro_reel` / `pbr_cassette_strip_glass`）已接入且外沿 4px `max_alpha == 0`；
 * 6. 守护红线：零新增 `Canvas(`、零 `fadeIn`/`fadeOut`/`Crossfade`、全站 PBR 总资产 `< 2 MB`。
 */
class Round36PostcardBackOverhaulContractTest {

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
    fun yozaiHandwritingFontExistsAndAppliedToBackStoryLocationAndSignatureWithoutOverwritingDisplaySerif() {
        val appRoot = resolveAppRoot()
        val fontFile = File(appRoot, "src/main/res/font/yozai_handwriting.ttf")
        assertTrue("手写体字体文件 yozai_handwriting.ttf 必须存在", fontFile.isFile)
        assertTrue("yozai_handwriting.ttf 文件体积须大于 1 MB", fontFile.length() > 1_000_000L)

        val themeSrc = readSource("src/main/java/com/lifecamera/app/ui/theme/Theme.kt")
        assertTrue(
            "Theme.kt 必须新增独立字体族 LifeFonts.Handwriting 并加载 R.font.yozai_handwriting",
            themeSrc.contains("val Handwriting: FontFamily") &&
                themeSrc.contains("R.font.yozai_handwriting"),
        )
        assertTrue(
            "Theme.kt 必须保留 LifeFonts.DisplaySerif 使用 R.font.lxgw_wenkai 不变",
            themeSrc.contains("val DisplaySerif: FontFamily") &&
                themeSrc.contains("R.font.lxgw_wenkai"),
        )

        val deckSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt")
        val backStart = deckSrc.indexOf("internal fun PostcardRackVintageBackCard(")
        val switchStart = deckSrc.indexOf("private fun PostcardPhysicalEditMicroSwitch(", startIndex = backStart.coerceAtLeast(0))
        assertTrue("应存在 PostcardRackVintageBackCard 与 PostcardPhysicalEditMicroSwitch", backStart > 0 && switchStart > backStart)
        val backBlock = deckSrc.substring(backStart, switchStart)

        val handwritingMatches = Regex("fontFamily\\s*=\\s*LifeFonts\\.Handwriting").findAll(backBlock).count()
        assertTrue(
            "明信片背面正文（只读/编辑）、地点（只读/编辑）与底部落款均须应用 LifeFonts.Handwriting，实际匹配 $handwritingMatches 处",
            handwritingMatches >= 5,
        )
        assertTrue(
            "明信片背面正文须使用 16.sp / 26.sp / 0.6.sp 与墨色 0xFF242D42",
            backBlock.contains("fontSize = 16.sp") &&
                backBlock.contains("lineHeight = 26.sp") &&
                backBlock.contains("letterSpacing = 0.6.sp") &&
                backBlock.contains("Color(0xFF242D42)"),
        )
        assertTrue(
            "明信片背面底部落款 — 像诉 须使用 LifeFonts.Handwriting 与 13.sp",
            backBlock.contains("text = \"— 像诉\"") && backBlock.contains("fontSize = 13.sp"),
        )
    }

    @Test
    fun postcardBackRemovesAllRuleLinesAndHorizontalDivider() {
        val deckSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt")
        assertFalse(
            "PostcardBackAndCassetteDeck.kt 必须彻底移除 PostcardAddressRuleLine",
            deckSrc.contains("PostcardAddressRuleLine"),
        )
        val backStart = deckSrc.indexOf("internal fun PostcardRackVintageBackCard(")
        val switchStart = deckSrc.indexOf("private fun PostcardPhysicalEditMicroSwitch(", startIndex = backStart.coerceAtLeast(0))
        val backBlock = deckSrc.substring(backStart, switchStart)
        assertFalse(
            "明信片背面严禁残留 1.dp 水平分隔线与 #9E8C75 dividerColor",
            backBlock.contains(".height(1.dp)") || backBlock.contains("0xFF9E8C75") || backBlock.contains("dividerColor"),
        )
    }

    @Test
    fun readonlyStoryAndLocationNeverTriggerEditOnTap() {
        val deckSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt")
        val backStart = deckSrc.indexOf("internal fun PostcardRackVintageBackCard(")
        val switchStart = deckSrc.indexOf("private fun PostcardPhysicalEditMicroSwitch(", startIndex = backStart.coerceAtLeast(0))
        val backBlock = deckSrc.substring(backStart, switchStart)

        assertFalse(
            "只读态故事区严禁保留 '轻点书写明信片故事' 点击进入编辑的交互",
            backBlock.contains("轻点书写明信片故事"),
        )
        // onToggleBackEditing() 在 PostcardRackVintageBackCard 内仅允许出现于 PostcardPhysicalEditMicroSwitch 回调处
        val toggleCalls = Regex("onToggleBackEditing\\(\\)").findAll(backBlock).count()
        assertEquals(
            "明信片背面仅允许左下角物理编辑微开关一处调用 onToggleBackEditing()，严禁文字点击误触编辑",
            1,
            toggleCalls,
        )
    }

    @Test
    fun postcardBackHasNoTextEditButtonAndUsesPbrPhysicalEditMicroSwitch() {
        val deckSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt")
        val backStart = deckSrc.indexOf("internal fun PostcardRackVintageBackCard(")
        val backAndDeckSrc = deckSrc.substring(backStart)

        assertFalse(
            "明信片背面必须彻底取消 PostcardBackEditPill 与可见 '编辑'/'完成' 文字按钮",
            backAndDeckSrc.contains("PostcardBackEditPill") ||
                backAndDeckSrc.contains("text = if (isBackEditing) \"完成\" else \"编辑\"") ||
                backAndDeckSrc.contains("text = \"编辑\"") ||
                backAndDeckSrc.contains("text = \"完成\""),
        )
        assertTrue(
            "左下角物理编辑微开关必须接入 3 张 PBR 贴图与正确无障碍语义",
            backAndDeckSrc.contains("R.drawable.pbr_btn_edit_well") &&
                backAndDeckSrc.contains("R.drawable.pbr_btn_edit_keycap_idle") &&
                backAndDeckSrc.contains("R.drawable.pbr_btn_edit_keycap_active") &&
                backAndDeckSrc.contains("\"编辑明信片\"") &&
                backAndDeckSrc.contains("\"完成编辑\""),
        )
    }

    @Test
    fun slimCassetteStripIs46dpAndUsesThreeNewPbrAssetsWithZeroAlpha4pxEdges() {
        assertEquals(46, PbrAssetLayoutSpec.CASSETTE_STRIP_HEIGHT_DP)
        assertEquals(10, PbrAssetLayoutSpec.CASSETTE_STRIP_CORNER_DP)

        val deckSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt")
        assertTrue(
            "极简细条磁带必须接入 3 张新 PBR 贴图与 46dp 高度",
            deckSrc.contains("R.drawable.pbr_cassette_strip_shell") &&
                deckSrc.contains("R.drawable.pbr_cassette_micro_reel") &&
                deckSrc.contains("R.drawable.pbr_cassette_strip_glass") &&
                deckSrc.contains("PbrAssetLayoutSpec.CASSETTE_STRIP_HEIGHT_DP.dp"),
        )
        assertFalse(
            "极简细条磁带不得再引用旧笨重 3D 磁带贴图",
            deckSrc.contains("pbr_cassette_body_3d") || deckSrc.contains("pbr_cassette_reel_3d"),
        )

        val drawableDir = File(resolveAppRoot(), "src/main/res/drawable-nodpi")
        val newAssets = listOf(
            "pbr_btn_edit_well.webp",
            "pbr_btn_edit_keycap_idle.webp",
            "pbr_btn_edit_keycap_active.webp",
            "pbr_cassette_strip_shell.webp",
            "pbr_cassette_micro_reel.webp",
            "pbr_cassette_strip_glass.webp",
        )
        newAssets.forEach { name ->
            val f = File(drawableDir, name)
            assertTrue("缺失 Round 36 PBR 贴图: $name", f.isFile && f.length() > 128L)
        }

        // 外沿 4px 严格 max_alpha == 0 校验
        val checkScript = """
            import sys
            from pathlib import Path
            from PIL import Image
            d = Path(sys.argv[1])
            names = sys.argv[2:]
            band = 4
            failures = []
            for name in names:
                im = Image.open(d / name).convert("RGBA")
                w, h = im.size
                a = im.split()[3]
                t = max(a.crop((0, 0, w, band)).getdata())
                b = max(a.crop((0, h - band, w, h)).getdata())
                l = max(a.crop((0, 0, band, h)).getdata())
                r = max(a.crop((w - band, 0, w, h)).getdata())
                if max(t, b, l, r) != 0:
                    failures.append(f"{name}: T={t} B={b} L={l} R={r}")
            if failures:
                print("; ".join(failures))
                sys.exit(1)
        """.trimIndent()
        val proc = ProcessBuilder(listOf("python3", "-c", checkScript, drawableDir.absolutePath) + newAssets)
            .redirectErrorStream(true)
            .start()
        val output = proc.inputStream.bufferedReader().readText().trim()
        assertEquals("Round 36 PBR 贴图外沿 4px 须严格 max_alpha == 0，异常: $output", 0, proc.waitFor())
    }

    @Test
    fun round36RespectsEngineeringRedlinesAnd2MbPbrBudget() {
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("

        listOf(
            "src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt",
            "src/main/java/com/lifecamera/app/ui/theme/Theme.kt",
            "src/main/java/com/lifecamera/app/ui/museum/PbrAssetControls.kt",
        ).forEach { relPath ->
            val src = readSource(relPath)
            assertFalse("$relPath 严禁新增 Compose Canvas(", src.contains(forbiddenCanvas))
            assertFalse("$relPath 严禁使用 fadeIn(", src.contains(forbiddenFadeIn))
            assertFalse("$relPath 严禁使用 fadeOut(", src.contains(forbiddenFadeOut))
            assertFalse("$relPath 严禁使用 Crossfade(", src.contains(forbiddenCrossfade))
        }

        val drawableDir = File(resolveAppRoot(), "src/main/res/drawable-nodpi")
        val totalPbrBytes = drawableDir
            .listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() }
            ?: 0L
        assertTrue(
            "全站 PBR 总资产 (${totalPbrBytes / 1024} KB) 须严格 < 2 MB",
            totalPbrBytes in 1L until 2_000_000L,
        )
    }
}
