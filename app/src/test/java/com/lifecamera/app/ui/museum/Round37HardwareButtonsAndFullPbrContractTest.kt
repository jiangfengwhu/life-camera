package com.lifecamera.app.ui.museum

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Round 37/100（全站拟物 PBR 硬件按钮系统 + 剩余平面区域 100% PBR 化）契约测试：
 * 1. 验证 9 张离线 2× 超采样烘焙 PBR 资产均存在、为合法 WebP、外沿 4px 严格 max_alpha == 0，且全站 PBR 总包体 < 1.5 MB；
 * 2. 验证 4 层拟物 PBR 硬件按钮（凹槽座 + 3D 键帽 + 镌刻字/图标 + graphicsLayer 物理按压下沉）已在 `PbrAssetControls.kt`、`MuseumExhibitDetailScreen.kt` 与 `PicoEmbeddedAlbumPage.kt` 全量接线；
 * 3. 验证剩余平面区域 100% PBR 化：顶部状态徽章（`pbr_badge_brushed_plaque`）、07 暗房晒图卡（`pbr_darkroom_matte_grain` + `pbr_postcard_edge_core`）、3D 旋转架底部底座法兰（`scaleY = 0.62f`）、选图缩略图防眩光光膜（`pbr_photo_matte_sheen` + `tnum`）；
 * 4. 守护工程红线：零新增 Compose 绘图画布、零 banned 淡入淡出转场。
 */
class Round37HardwareButtonsAndFullPbrContractTest {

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
    fun allNineRound37PbrAssetsExistPassZeroAlpha4pxEdgeCheckAndStayUnder1_5MbBudget() {
        val drawableDir = File(resolveAppRoot(), "src/main/res/drawable-nodpi")
        val newAssets = listOf(
            "pbr_btn_pill_obsidian_well.webp",
            "pbr_btn_pill_obsidian_cap.webp",
            "pbr_btn_pill_ivory_cap.webp",
            "pbr_btn_pill_brass_cap.webp",
            "pbr_btn_round_metal_cap.webp",
            "pbr_toggle_track_recessed.webp",
            "pbr_toggle_thumb_knurled.webp",
            "pbr_badge_brushed_plaque.webp",
            "pbr_darkroom_matte_grain.webp",
        )
        newAssets.forEach { name ->
            val f = File(drawableDir, name)
            assertTrue("缺失 Round 37 PBR 贴图: $name", f.isFile && f.length() > 128L)
        }

        val totalPbrBytes = drawableDir
            .listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() }
            ?: 0L
        assertTrue(
            "全站 PBR 总资产 (${totalPbrBytes / 1024} KB) 须严格 < 1.5 MB（红线 < 2 MB）",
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
            if failures:
                print("; ".join(failures))
                sys.exit(1)
        """.trimIndent()
        val proc = ProcessBuilder(listOf("python3", "-c", checkScript, drawableDir.absolutePath) + newAssets)
            .redirectErrorStream(true)
            .start()
        val output = proc.inputStream.bufferedReader().readText().trim()
        assertEquals("Round 37 PBR 贴图外沿 4px 须严格 max_alpha == 0，异常: $output", 0, proc.waitFor())
    }

    @Test
    fun pbrHardwareButtonSystemWiredIntoControlsDetailAndPicoAlbum() {
        val controlsSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PbrAssetControls.kt")
        assertTrue(
            "PbrAssetControls.kt 必须定义 PbrHardwarePillButton、PbrHardwareRoundButton 及 4 层拟物 PBR 贴图",
            controlsSrc.contains("enum class PbrHardwarePillStyle") &&
                controlsSrc.contains("fun PbrHardwarePillButton(") &&
                controlsSrc.contains("fun PbrHardwareRoundButton(") &&
                controlsSrc.contains("R.drawable.pbr_btn_pill_obsidian_well") &&
                controlsSrc.contains("R.drawable.pbr_btn_pill_obsidian_cap") &&
                controlsSrc.contains("R.drawable.pbr_btn_pill_ivory_cap") &&
                controlsSrc.contains("R.drawable.pbr_btn_pill_brass_cap") &&
                controlsSrc.contains("R.drawable.pbr_btn_round_metal_cap") &&
                controlsSrc.contains("1.8.dp") &&
                controlsSrc.contains("0.985f"),
        )

        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertTrue(
            "MuseumExhibitDetailScreen.kt 必须将放回架上、晒图卡双 CTA、复制配文、顶部圆形按键、双风格物理拨杆接入 PBR 硬件系统",
            detailSrc.contains("PbrHardwarePillButton(") &&
                detailSrc.contains("PbrHardwareRoundButton(") &&
                detailSrc.contains("PbrHardwarePillStyle.OBSIDIAN") &&
                detailSrc.contains("PbrHardwarePillStyle.IVORY") &&
                detailSrc.contains("PbrHardwarePillStyle.BRASS") &&
                detailSrc.contains("R.drawable.pbr_toggle_track_recessed") &&
                detailSrc.contains("R.drawable.pbr_toggle_thumb_knurled") &&
                detailSrc.contains("includeFontPadding = false") &&
                detailSrc.contains("letterSpacing = 0.6.sp"),
        )

        val albumSrc = readSource("src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt")
        assertTrue(
            "PicoEmbeddedAlbumPage.kt 必须将底部主 CTA 与顶部清空/更多相册接入 PBR 硬件按钮，并启用 tnum 与照片哑光反光层",
            albumSrc.contains("PbrHardwarePillButton(") &&
                albumSrc.contains("PbrHardwarePillStyle.BRASS") &&
                albumSrc.contains("PbrHardwarePillStyle.IVORY") &&
                albumSrc.contains("fontFeatureSettings = \"tnum\"") &&
                albumSrc.contains("includeFontPadding = false") &&
                albumSrc.contains("R.drawable.pbr_photo_matte_sheen"),
        )
    }

    @Test
    fun remainingFlatSurfacesAre100PercentPbrUpgraded() {
        val gallerySrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt")
        assertTrue(
            "PostcardRackEditorialHeader 顶部状态徽章必须升级为金属拉丝铭牌 pbr_badge_brushed_plaque",
            gallerySrc.contains("R.drawable.pbr_badge_brushed_plaque"),
        )

        val rackSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt")
        assertTrue(
            "3D 旋转明信片架底部金属底座法兰须应用透视压扁 scaleY = 0.62f",
            rackSrc.contains("R.drawable.pbr_rack_base_flange") &&
                rackSrc.contains("scaleY = 0.62f"),
        )

        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertTrue(
            "07 暗房晒图卡预览必须叠加 pbr_darkroom_matte_grain 哑光颗粒与 pbr_postcard_edge_core 外沿纸芯",
            detailSrc.contains("R.drawable.pbr_darkroom_matte_grain") &&
                detailSrc.contains("R.drawable.pbr_postcard_edge_core"),
        )

        val rendererSrc = readSource("src/main/java/com/lifecamera/app/ui/detail/EditorialShareCardRenderer.kt")
        assertTrue(
            "EditorialShareCardRenderer 导出 07 暗房晒图卡时必须合成 pbr_darkroom_matte_grain 哑光颗粒贴图",
            rendererSrc.contains("R.drawable.pbr_darkroom_matte_grain"),
        )
    }

    @Test
    fun round37RespectsEngineeringRedlines() {
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("

        listOf(
            "src/main/java/com/lifecamera/app/ui/museum/PbrAssetControls.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
            "src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt",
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
