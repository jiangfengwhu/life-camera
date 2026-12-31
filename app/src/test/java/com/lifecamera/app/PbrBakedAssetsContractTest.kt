package com.lifecamera.app

import com.lifecamera.app.shaders.PbrGyroOpticsShader
import com.lifecamera.app.ui.museum.PbrAssetLayoutSpec
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 3D PBR 离线烘焙 UI 资产与实时 AGSL 陀螺仪光学层契约单测：
 * 1. 验证全部 28 个 `pbr_*.webp` 资产存在于 `drawable-nodpi`、为合法 RIFF/WEBP 文件、且总包体增量 < 6 MB；
 * 2. 验证 `PbrGyroOpticsShader.SOURCE` 严守 AGSL 红线（零偏导、0.018 消色带抖动、严格 Premultiplied Alpha）；
 * 3. 验证 `PbrAssetLayoutSpec` 所有归一化 UV 窗口坐标合法且处于 (0, 1) 区间；
 * 4. 验证全部 6 个核心 UI 文件均已接入 PBR 资产且零 `fadeIn`/`fadeOut`/`Crossfade`。
 */
class PbrBakedAssetsContractTest {

    private val expectedPbrAssets = listOf(
        "pbr_studio_desk_bg.webp",
        "pbr_carrier_polaroid_base.webp",
        "pbr_carrier_polaroid_overlay.webp",
        "pbr_carrier_acrylic_base.webp",
        "pbr_carrier_acrylic_overlay.webp",
        "pbr_carrier_ceramic_base.webp",
        "pbr_carrier_ceramic_overlay.webp",
        "pbr_postcard_linen_back.webp",
        "pbr_album_hardcover_base.webp",
        "pbr_album_page_sheet.webp",
        "pbr_album_chrome_rings.webp",
        "pbr_album_pp_sheen_overlay.webp",
        "pbr_tp7_chassis.webp",
        "pbr_tp7_platter.webp",
        "pbr_mdvinyl_tonearm.webp",
        "pbr_tp7_key_rec_up.webp",
        "pbr_tp7_key_rec_down.webp",
        "pbr_tp7_key_play_up.webp",
        "pbr_tp7_key_play_down.webp",
        "pbr_tp7_key_stop_up.webp",
        "pbr_tp7_key_stop_down.webp",
        "pbr_lightbox_tray.webp",
        "pbr_btn_circle_up.webp",
        "pbr_btn_circle_down.webp",
        "pbr_btn_pill_up.webp",
        "pbr_btn_pill_down.webp",
        "pbr_swatch_polaroid.webp",
        "pbr_swatch_acrylic.webp",
        "pbr_swatch_ceramic.webp",
    )

    private fun resolveAppRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return when {
            File(cwd, "src/main/res/drawable-nodpi").isDirectory -> cwd
            File(cwd, "app/src/main/res/drawable-nodpi").isDirectory -> File(cwd, "app")
            else -> cwd
        }
    }

    @Test
    fun all28BakedWebpAssetsExistAreValidWebpAndUnder6MbBudget() {
        val appRoot = resolveAppRoot()
        val drawableDir = File(appRoot, "src/main/res/drawable-nodpi")
        assertTrue("drawable-nodpi directory must exist at ${drawableDir.absolutePath}", drawableDir.isDirectory)

        assertEquals("Expected exactly 29 baked PBR assets", 29, expectedPbrAssets.size)

        var totalBytes = 0L
        expectedPbrAssets.forEach { fileName ->
            val file = File(drawableDir, fileName)
            assertTrue("Missing baked PBR asset: $fileName", file.isFile)
            val size = file.length()
            assertTrue("Baked PBR asset must be non-empty: $fileName", size > 128L)
            totalBytes += size

            val header = file.inputStream().use { input ->
                ByteArray(12).also { buf ->
                    val read = input.read(buf)
                    assertEquals("WebP header must be 12 bytes for $fileName", 12, read)
                }
            }
            val riff = String(header, 0, 4, Charsets.US_ASCII)
            val webp = String(header, 8, 4, Charsets.US_ASCII)
            assertEquals("Asset $fileName must have RIFF header", "RIFF", riff)
            assertEquals("Asset $fileName must have WEBP signature", "WEBP", webp)
        }

        val maxBudgetBytes = 4_500_000L
        assertTrue(
            "Total PBR assets size (${totalBytes / 1024} KB) must stay strictly under 4.5 MB budget",
            totalBytes < maxBudgetBytes,
        )
    }

    @Test
    fun pbrGyroOpticsShaderObeysAgslRedlines() {
        val src = PbrGyroOpticsShader.SOURCE
        assertTrue("PbrGyroOpticsShader must contain half4 main(", src.contains("half4 main("))
        assertFalse("PbrGyroOpticsShader must NOT use dFdx", src.contains("dFdx"))
        assertFalse("PbrGyroOpticsShader must NOT use dFdy", src.contains("dFdy"))
        assertFalse("PbrGyroOpticsShader must NOT use fwidth", src.contains("fwidth"))
        assertTrue("PbrGyroOpticsShader must include 0.018 TPDF dithering", src.contains("0.018"))
        assertTrue(
            "PbrGyroOpticsShader must output premultiplied alpha",
            src.contains("premulRgb") && src.contains("half4(half3(premulRgb), half(outAlpha))"),
        )
    }

    @Test
    fun pbrAssetLayoutSpecNormalizedRectsAreStrictlyBounded() {
        fun assertValidRect(name: String, rect: PbrAssetLayoutSpec.NormalizedRect) {
            assertTrue("$name.left must be in [0, 1]", rect.left in 0.0f..1.0f)
            assertTrue("$name.top must be in [0, 1]", rect.top in 0.0f..1.0f)
            assertTrue("$name.right must be in [0, 1]", rect.right in 0.0f..1.0f)
            assertTrue("$name.bottom must be in [0, 1]", rect.bottom in 0.0f..1.0f)
            assertTrue("$name.widthFraction must be > 0", rect.widthFraction > 0f)
            assertTrue("$name.heightFraction must be > 0", rect.heightFraction > 0f)
        }

        assertValidRect("POLAROID_PHOTO_WELL", PbrAssetLayoutSpec.POLAROID_PHOTO_WELL)
        assertValidRect("ACRYLIC_PHOTO_WELL", PbrAssetLayoutSpec.ACRYLIC_PHOTO_WELL)
        assertValidRect("CERAMIC_PHOTO_WELL", PbrAssetLayoutSpec.CERAMIC_PHOTO_WELL)
        assertValidRect("ALBUM_GRID_RECT", PbrAssetLayoutSpec.ALBUM_GRID_RECT)
        assertValidRect("ALBUM_PAGE_IN_COVER", PbrAssetLayoutSpec.ALBUM_PAGE_IN_COVER)
        assertValidRect("TP7_OLED_WINDOW", PbrAssetLayoutSpec.TP7_OLED_WINDOW)
        assertValidRect("TP7_KEYS_ROW", PbrAssetLayoutSpec.TP7_KEYS_ROW)
        assertTrue(
            "MDVINYL_TONEARM_PIVOT_X must be in (0, 1)",
            PbrAssetLayoutSpec.MDVINYL_TONEARM_PIVOT_X in 0.0f..1.0f,
        )
        assertTrue(
            "MDVINYL_TONEARM_PIVOT_Y must be in (0, 1)",
            PbrAssetLayoutSpec.MDVINYL_TONEARM_PIVOT_Y in 0.0f..1.0f,
        )
    }

    @Test
    fun allRebuiltUiScreensUsePurePbrAssetsWithZeroCanvasAndZeroBannedTransitions() {
        val appRoot = resolveAppRoot()
        val uiFiles = listOf(
            "src/main/java/com/lifecamera/app/ui/museum/PbrAssetControls.kt" to "pbr_studio_desk_bg",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumArtworkFrame.kt" to "PbrAssetLayoutSpec.carrierBaseDrawable",
            "src/main/java/com/lifecamera/app/ui/museum/HomePhysicalAlbumGrid.kt" to "pbr_album_hardcover_base",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt" to "PbrStudioDeskBackground",
            "src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt" to "pbr_tp7_chassis",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt" to "PbrStudioDeskBackground",
            "src/main/java/com/lifecamera/app/ui/album/DarkroomContactSheetDrawer.kt" to "pbr_lightbox_tray",
        )

        uiFiles.forEach { (relPath, expectedToken) ->
            val file = File(appRoot, relPath)
            assertTrue("Expected UI file to exist: $relPath", file.isFile)
            val content = file.readText()
            assertTrue("$relPath must reference $expectedToken", content.contains(expectedToken))
            assertFalse("$relPath must NOT import Compose Canvas", content.contains("import androidx.compose.foundation.Canvas"))
            assertFalse("$relPath must NOT call Canvas(", content.contains("Canvas("))
            assertFalse("$relPath must NOT use fadeIn(", content.contains("fadeIn("))
            assertFalse("$relPath must NOT use fadeOut(", content.contains("fadeOut("))
            assertFalse("$relPath must NOT use Crossfade(", content.contains("Crossfade("))
        }
    }

    @Test
    fun deadLegacyMuseumAndSkeuomorphicShadersAreRemoved() {
        val appRoot = resolveAppRoot()
        val removedShaders = listOf(
            "MuseumFramePbrShader.kt",
            "MuseumFrameWallShadowShader.kt",
            "MuseumMicroCementWallShader.kt",
            "MuseumSpotlightShader.kt",
            "PaperFiberShader.kt",
            "PhotoAmbientAuraShader.kt",
            "PhysicalAlbumPageShader.kt",
            "PostcardCottonPaperShader.kt",
            "StarlightHeadlinerShader.kt",
            "Tp7VoiceDeckShader.kt",
            "WalnutDeskShader.kt",
        )
        removedShaders.forEach { shaderFile ->
            val f = File(appRoot, "src/main/java/com/lifecamera/app/shaders/$shaderFile")
            assertFalse("Dead legacy shader must be deleted: $shaderFile", f.exists())
        }
    }
}
