package com.lifecamera.app.ui.museum

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Round 38/100（Batch 10 首轮微雕）契约测试：
 * 1. 验证宽比例暖古铜陶土 PBR 长键贴图（`pbr_btn_bar_terracotta_well.webp`、`pbr_btn_bar_terracotta_cap.webp`）及重烘焙微雕贴图存在、外沿 4px 严格 `max_alpha == 0`、全站 PBR 总包体 < 1.5 MB（硬红线 < 2 MB）；
 * 2. 验证 `PbrHardwarePillStyle.TERRACOTTA_BAR` 已在 `PbrAssetControls.kt` 与 `PicoEmbeddedAlbumPage.kt` 接入，且保留暖奶油白 `#FBF7F0` 底色与暖象牙白 `#FFFDF9` + `tnum` 字色；
 * 3. 验证 3:4 晒图预览层底部双 CTA 高度增至 `52.dp` 且黄铜「分享给好友」锁定纯深炭 `0xFF1C1612` 高对比字色/图标；
 * 4. 守护工程红线：零新增 Compose 绘图画布、零 `fadeIn`/`fadeOut`/`Crossfade`。
 */
class Round38HardwareMicroSculptContractTest {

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
    fun round38TerracottaBarAndRefinedAssetsExistPass4pxZeroAlphaAndStayUnder1_5Mb() {
        val drawableDir = File(resolveAppRoot(), "src/main/res/drawable-nodpi")
        val targetAssets = listOf(
            "pbr_btn_bar_terracotta_well.webp",
            "pbr_btn_bar_terracotta_cap.webp",
            "pbr_toggle_thumb_knurled.webp",
            "pbr_btn_edit_keycap_active.webp",
        )
        targetAssets.forEach { name ->
            val f = File(drawableDir, name)
            assertTrue("缺失或损坏 Round 38 PBR 贴图: $name", f.isFile && f.length() > 128L)
        }

        val totalPbrBytes = drawableDir
            .listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() }
            ?: 0L
        assertTrue(
            "全站 PBR 总资产 (${totalPbrBytes / 1024} KB) 须严格 < 1.5 MB（硬红线 < 2 MB）",
            totalPbrBytes in 1L until 1_500_000L,
        )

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
            for bar_name in ("pbr_btn_bar_terracotta_well.webp", "pbr_btn_bar_terracotta_cap.webp"):
                im = Image.open(d / bar_name)
                if im.size != (640, 112):
                    failures.append(f"{bar_name}: expected (640, 112), got {im.size}")
            if failures:
                print("; ".join(failures))
                sys.exit(1)
        """.trimIndent()
        val proc = ProcessBuilder(listOf("python3", "-c", checkScript, drawableDir.absolutePath) + targetAssets)
            .redirectErrorStream(true)
            .start()
        val output = proc.inputStream.bufferedReader().readText().trim()
        assertEquals("Round 38 PBR 贴图外沿 4px 须严格 max_alpha == 0 且通栏尺寸 640×112，异常: $output", 0, proc.waitFor())
    }

    @Test
    fun terracottaBarWiredIntoControlsAndPicoAlbumPreservingWarmCreamBase() {
        val controlsSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PbrAssetControls.kt")
        assertTrue(
            "PbrAssetControls.kt 必须定义 PbrHardwarePillStyle.TERRACOTTA_BAR 并接入宽比例凹槽与键帽",
            controlsSrc.contains("TERRACOTTA_BAR(") &&
                controlsSrc.contains("R.drawable.pbr_btn_bar_terracotta_well") &&
                controlsSrc.contains("R.drawable.pbr_btn_bar_terracotta_cap") &&
                controlsSrc.contains("painterResource(id = style.wellRes)") &&
                controlsSrc.contains("Color(0xFF1C1612)"),
        )

        val albumSrc = readSource("src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt")
        assertTrue(
            "PicoEmbeddedAlbumPage.kt 底部通栏 CTA 必须改用 TERRACOTTA_BAR + 暖象牙白 #FFFDF9 + tnum 且保留 #FBF7F0 暖奶油白底色",
            albumSrc.contains("PbrHardwarePillStyle.TERRACOTTA_BAR") &&
                albumSrc.contains("Color(0xFFFFFDF9)") &&
                albumSrc.contains("FontWeight.SemiBold") &&
                albumSrc.contains("fontFeatureSettings = \"tnum\"") &&
                albumSrc.contains("Color(0xFFFBF7F0)"),
        )
    }

    @Test
    fun shareCardDualCtasHaveThickerWeightAndDeepCharcoalBrassContrast() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        val saveAnchor = detailSrc.indexOf("contentDescription = if (isSavedSuccess) \"已存相册\" else \"保存晒图卡到相册\"")
        val shareAnchor = detailSrc.indexOf("contentDescription = \"分享晒图卡给好友\"")
        assertTrue("应定位到晒图预览层底部双 CTA 代码块", saveAnchor > 0 && shareAnchor > saveAnchor)

        val saveBlock = detailSrc.substring(saveAnchor, shareAnchor)
        val shareBlock = detailSrc.substring(shareAnchor)

        assertTrue(
            "晒图预览左键「保存晒图卡」高度须增至 52.dp（较 R37 48.dp 微增 +4.dp）",
            saveBlock.contains("height = 52.dp"),
        )
        assertTrue(
            "晒图预览右键「分享给好友」须增至 52.dp 并锁定纯深炭 Color(0xFF1C1612) 图标/字色、SemiBold、includeFontPadding = false 与 letterSpacing = 0.4.sp",
            shareBlock.contains("height = 52.dp") &&
                shareBlock.contains("tint = Color(0xFF1C1612)") &&
                shareBlock.contains("color = Color(0xFF1C1612)") &&
                shareBlock.contains("FontWeight.SemiBold") &&
                shareBlock.contains("includeFontPadding = false") &&
                shareBlock.contains("letterSpacing = 0.4.sp"),
        )
    }

    @Test
    fun round38RespectsEngineeringRedlines() {
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("

        listOf(
            "src/main/java/com/lifecamera/app/ui/museum/PbrAssetControls.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
            "src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt",
        ).forEach { relPath ->
            val src = readSource(relPath)
            assertFalse("$relPath 严禁新增 Compose Canvas(", src.contains(forbiddenCanvas))
            assertFalse("$relPath 严禁使用 fadeIn(", src.contains(forbiddenFadeIn))
            assertFalse("$relPath 严禁使用 fadeOut(", src.contains(forbiddenFadeOut))
            assertFalse("$relPath 严禁使用 Crossfade(", src.contains(forbiddenCrossfade))
        }
    }
}
