package com.lifecamera.app.ui.museum

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第九轮 3D 工业设计与材质光影专项契约守护测试：
 * 1. 验证详情抽出卡离线烘焙 3cm 方向性暖棕悬空软影资产（256x360 RGBA、外沿 4px 零 alpha、轻量体积）及详情页叠加接入；
 * 2. 验证首页镀铬前挡丝在正面可见层绘制向右下偏移 (+1.2px, +2.6px) 的暖棕接触微影且零新增 Canvas；
 * 3. 验证 3D 磁带烟熏亚克力窗 28° 双锋反光与氧化铁暖褐 2 瓣径向丝光烘焙逻辑及总 PBR 资产严格 < 2 MB；
 * 4. 验证 Pico 相册未选中态缩略卡 0.5dp 冲印相纸微倒角与 1.5dp 轻暖底影，且严守零改 Pico 奶白暖调配色；
 * 5. 验证工程红线（零新增 Canvas、零禁用转场）。
 */
class Round9MaterialLightingContractTest {

    private fun resolveAppRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return when {
            File(cwd, "src/main/res/drawable-nodpi").isDirectory -> cwd
            File(cwd, "app/src/main/res/drawable-nodpi").isDirectory -> File(cwd, "app")
            else -> cwd
        }
    }

    private fun readSource(relativePath: String): String {
        val appRoot = resolveAppRoot()
        val file = File(appRoot, relativePath)
        assertTrue("Expected source file to exist: ${file.absolutePath}", file.isFile)
        return file.readText()
    }

    @Test
    fun postcardFloatShadowAssetExistsWithValidSizeAndOuter4pxZeroAlpha() {
        val appRoot = resolveAppRoot()
        val drawableDir = File(appRoot, "src/main/res/drawable-nodpi")
        val shadowFile = File(drawableDir, "pbr_postcard_float_shadow.webp")
        assertTrue("Missing pbr_postcard_float_shadow.webp", shadowFile.isFile)
        val sizeBytes = shadowFile.length()
        assertTrue(
            "pbr_postcard_float_shadow.webp size ($sizeBytes bytes) should be lightweight (> 512 B and < 40 KB)",
            sizeBytes in 513L until 40_960L,
        )

        val totalPbrBytes = drawableDir
            .listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() }
            ?: 0L
        assertTrue(
            "Total offline PBR WebP assets (${totalPbrBytes / 1024} KB) must stay strictly under 2 MB",
            totalPbrBytes in 1L until 2_000_000L,
        )

        val pilAvailable = runCatching {
            ProcessBuilder("python3", "-c", "import PIL").redirectErrorStream(true).start().waitFor() == 0
        }.getOrDefault(false)

        if (pilAvailable) {
            val checkScript = """
                from pathlib import Path
                from PIL import Image
                import sys

                p = Path(sys.argv[1])
                im = Image.open(p).convert("RGBA")
                w, h = im.size
                assert (w, h) == (256, 360), f"Expected 256x360, got {w}x{h}"
                a = im.split()[3]
                band = 4
                top_max = max(a.crop((0, 0, w, band)).getdata())
                bot_max = max(a.crop((0, h - band, w, h)).getdata())
                left_max = max(a.crop((0, 0, band, h)).getdata())
                right_max = max(a.crop((w - band, 0, w, h)).getdata())
                assert max(top_max, bot_max, left_max, right_max) == 0, f"Outer 4px alpha non-zero: T={top_max} B={bot_max} L={left_max} R={right_max}"
                center_max = max(a.crop((48, 60, w - 40, h - 40)).getdata())
                assert center_max >= 50, f"Shadow body alpha too faint: {center_max}"
            """.trimIndent()
            val proc = ProcessBuilder("python3", "-c", checkScript, shadowFile.absolutePath)
                .redirectErrorStream(true)
                .start()
            val out = proc.inputStream.bufferedReader().readText().trim()
            val exitCode = proc.waitFor()
            assertEquals("pbr_postcard_float_shadow.webp pixel verification failed: $out", 0, exitCode)
        }
    }

    @Test
    fun detailScreenOverlaysDirectionalFloatShadowSyncedWithFlipAndPullOut() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertTrue(
            "MuseumExhibitDetailScreen 须加载离线烘焙的 pbr_postcard_float_shadow 资产",
            detailSrc.contains("R.drawable.pbr_postcard_float_shadow"),
        )
        assertTrue(
            "悬空软影须使用 ContentScale.FillBounds 并与抽卡进度及 3D 翻面透视同步联动",
            detailSrc.contains("ContentScale.FillBounds") &&
                detailSrc.contains("val shadowRotY = if (flipRotationY > 90f) flipRotationY - 180f else flipRotationY") &&
                detailSrc.contains("rotationY = shadowRotY"),
        )
    }

    @Test
    fun homeRackFrontRetainBarCastsWarmContactShadowOntoPostcards() {
        val rackSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt")
        assertTrue(
            "PostcardRack3D 正面可见层须启用前挡丝接触微影参数",
            rackSrc.contains("castFrontRetainBarShadow = true") &&
                rackSrc.contains("castFrontRetainBarShadow: Boolean = false"),
        )
        assertTrue(
            "drawFaceWireBaskets 须先绘制右下偏移 (+1.2px, +2.6px)、线宽 strokePx * 1.55f、暖棕色 #281C10 alpha 0.24f * tierAlpha 的接触微影",
            rackSrc.contains("rlOuterOut to rlInnerOut") &&
                rackSrc.contains("rrInnerOut to rrOuterOut") &&
                rackSrc.contains("Color(0xFF281C10).copy(alpha = 0.24f * tierAlpha)") &&
                rackSrc.contains("Offset(p1.x + 1.2f, p1.y + 2.6f)") &&
                rackSrc.contains("strokePx * 1.55f"),
        )
    }

    @Test
    fun bakerScriptImplementsCassetteGlintReelSilkSheenAndFloatShadow() {
        val appRoot = resolveAppRoot()
        val repoRoot = appRoot.parentFile ?: appRoot
        val bakerFile = File(repoRoot, "scripts/generate_pbr_ui_assets.py")
        assertTrue("scripts/generate_pbr_ui_assets.py must exist", bakerFile.isFile)
        val bakerSrc = bakerFile.readText()
        assertTrue(
            "烘焙脚本须实现 bake_postcard_float_shadow 双层暖棕软影",
            bakerSrc.contains("def bake_postcard_float_shadow()") &&
                bakerSrc.contains("#23160A") &&
                bakerSrc.contains("#3A2614") &&
                bakerSrc.contains("pbr_postcard_float_shadow.webp"),
        )
        assertTrue(
            "3D 磁带烟熏亚克力窗须实现 28° 双锋玻璃反光（14px 0.09 + 3px 0.18，#FFF6E8）",
            bakerSrc.contains("w_band = 14 * SS") &&
                bakerSrc.contains("n_band = 3 * SS") &&
                bakerSrc.contains("#FFF6E8"),
        )
        assertTrue(
            "3D 磁带卷轴须叠加 2 瓣对称氧化铁暖褐径向丝光（#4A3628 alpha 0.28）",
            bakerSrc.contains("#4A3628") &&
                bakerSrc.contains("0.28"),
        )
    }

    @Test
    fun picoAlbumUnselectedTilesAddPaperBevelAndWarmShadowWithoutChangingPalette() {
        val picoSrc = readSource("src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt")
        assertTrue(
            "PicoEmbeddedAlbumPage 严禁改动原奶白暖调配色",
            picoSrc.contains("val creamSurface = Color(0xFFFBF7F0)") &&
                picoSrc.contains("val warmSand = Color(0xFFF0E7DA)") &&
                picoSrc.contains("val accentTerracotta = Color(0xFFC25B3A)"),
        )
        assertTrue(
            "PicoEmbeddedAlbumPage 未选中态缩略卡须叠加 0.5dp 垂直渐变微倒角与 1.5dp 浅暖棕底影",
            picoSrc.contains("width = 0.5.dp") &&
                picoSrc.contains("Brush.verticalGradient") &&
                picoSrc.contains("Color(0xFFFFFFFF).copy(alpha = 0.45f)") &&
                picoSrc.contains("Color(0xFF4A3828).copy(alpha = 0.14f)") &&
                picoSrc.contains("elevation = 1.5.dp") &&
                picoSrc.contains("Color(0xFF3E2D1D).copy(alpha = 0.16f)") &&
                picoSrc.contains("Color(0xFF3E2D1D).copy(alpha = 0.18f)"),
        )
    }

    @Test
    fun round9ModifiedComposeFilesRespectEngineeringRedlines() {
        val targets = listOf(
            "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
            "src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt",
            "src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt",
        )
        targets.forEach { relPath ->
            val src = readSource(relPath)
            assertFalse("$relPath 严禁新增 Compose Canvas", src.contains("Canvas("))
            assertFalse("$relPath 严禁使用 fadeIn", src.contains("fadeIn("))
            assertFalse("$relPath 严禁使用 fadeOut", src.contains("fadeOut("))
            assertFalse("$relPath 严禁使用 Crossfade", src.contains("Crossfade("))
        }
    }
}
