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
        "pbr_popsa_gallery_bg.webp",
        "pbr_photobook_spread_base.webp",
        "pbr_photobook_spine_overlay.webp",
        "pbr_popsa_btn_small.webp",
        "pbr_popsa_btn_shutter.webp",
        "pbr_fomz_darkroom_bg.webp",
        "pbr_fomz_style_1_film.webp",
        "pbr_fomz_style_2_polaroid.webp",
        "pbr_fomz_style_3_blush.webp",
        "pbr_fomz_style_4_postcard.webp",
        "pbr_fomz_style_5_story.webp",
        "pbr_fomz_paper_surface.webp",
        "pbr_rack_sunlit_wall.webp",
        "pbr_rack_center_pole.webp",
        "pbr_postcard_kraft_back.webp",
        "pbr_postcard_stamp_frame.webp",
        "pbr_postcard_float_shadow.webp",
        "pbr_postcard_edge_core.webp",
        "pbr_postcard_front_frame.webp",
        "pbr_photo_matte_sheen.webp",
        "pbr_rack_base_flange.webp",
        "pbr_btn_edit_well.webp",
        "pbr_btn_edit_keycap_idle.webp",
        "pbr_btn_edit_keycap_active.webp",
        "pbr_cassette_strip_shell.webp",
        "pbr_cassette_micro_reel.webp",
        "pbr_cassette_strip_glass.webp",
        "pbr_btn_pill_obsidian_well.webp",
        "pbr_btn_pill_obsidian_cap.webp",
        "pbr_btn_pill_ivory_cap.webp",
        "pbr_btn_pill_brass_cap.webp",
        "pbr_btn_round_metal_cap.webp",
        "pbr_toggle_track_recessed.webp",
        "pbr_toggle_thumb_knurled.webp",
        "pbr_badge_brushed_plaque.webp",
        "pbr_darkroom_matte_grain.webp",
        "pbr_btn_bar_terracotta_well.webp",
        "pbr_btn_bar_terracotta_cap.webp",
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

        assertEquals("Expected exactly 67 baked PBR assets", 67, expectedPbrAssets.size)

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

        val maxBudgetBytes = 2_000_000L
        assertTrue(
            "Total PBR assets size (${totalBytes / 1024} KB) must stay strictly under 2 MB budget",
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
        assertEquals(
            "CASSETTE_STRIP_HEIGHT_DP must be 46dp",
            46,
            PbrAssetLayoutSpec.CASSETTE_STRIP_HEIGHT_DP,
        )
        assertEquals(
            "CASSETTE_STRIP_CORNER_DP must be 10dp",
            10,
            PbrAssetLayoutSpec.CASSETTE_STRIP_CORNER_DP,
        )
        assertTrue(
            "CASSETTE_MICRO_REEL_DP must be in 12..20",
            PbrAssetLayoutSpec.CASSETTE_MICRO_REEL_DP in 12..20,
        )
        assertTrue(
            "EDIT_MICRO_SWITCH_VISUAL_DP must be in 32..34 and touch target >= 44",
            PbrAssetLayoutSpec.EDIT_MICRO_SWITCH_VISUAL_DP in 32..34 &&
                PbrAssetLayoutSpec.EDIT_MICRO_SWITCH_TOUCH_DP >= 44,
        )
    }

    @Test
    fun allRebuiltUiScreensUsePurePbrAssetsWithZeroCanvasAndZeroBannedTransitions() {
        val appRoot = resolveAppRoot()
        val uiFiles = listOf(
            "src/main/java/com/lifecamera/app/ui/museum/PbrAssetControls.kt" to "pbr_rack_sunlit_wall",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumArtworkFrame.kt" to "PbrAssetLayoutSpec.carrierBaseDrawable",
            "src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt" to "pbr_rack_center_pole",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt" to "PbrRackSunlitWallBackground",
            "src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt" to "pbr_postcard_kraft_back",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt" to "PbrRackSunlitWallBackground",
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

    @Test
    fun shadowedPbrAssetsDecayToZeroAlphaAtCanvasEdges() {
        val appRoot = resolveAppRoot()
        val repoRoot = appRoot.parentFile ?: appRoot
        val bakerScript = File(repoRoot, "scripts/generate_pbr_ui_assets.py")
        assertTrue("PBR baker script must exist", bakerScript.isFile)
        val bakerSource = bakerScript.readText()
        assertTrue(
            "PBR baker must define apply_edge_cosine_feather_mask",
            bakerSource.contains("def apply_edge_cosine_feather_mask("),
        )
        assertTrue(
            "draw_dual_daylight_shadow must apply edge cosine feather mask",
            bakerSource.contains("shadow_combined = apply_edge_cosine_feather_mask("),
        )
        assertTrue(
            "bake_lightbox_tray must apply bottom edge cosine feather mask",
            bakerSource.contains("apply_edge_cosine_feather_mask(sh, feather_fraction=0.12, edges=(\"bottom\",))"),
        )

        // 纯 JVM ImageIO 逐像素四边零 alpha 回归校验（不依赖宿主机 Python/Pillow）
        val drawableDir = File(appRoot, "src/main/res/drawable-nodpi")
        val allFourEdges = listOf(
            "pbr_carrier_polaroid_base.webp",
            "pbr_carrier_acrylic_base.webp",
            "pbr_carrier_ceramic_base.webp",
            "pbr_postcard_linen_back.webp",
            "pbr_album_hardcover_base.webp",
            "pbr_tp7_chassis.webp",
            "pbr_btn_circle_up.webp",
            "pbr_btn_pill_up.webp",
            "pbr_swatch_polaroid.webp",
            "pbr_swatch_acrylic.webp",
            "pbr_swatch_ceramic.webp",
            "pbr_tp7_key_rec_up.webp",
            "pbr_tp7_key_play_up.webp",
            "pbr_tp7_key_stop_up.webp",
            "pbr_photobook_spread_base.webp",
            "pbr_popsa_btn_small.webp",
            "pbr_popsa_btn_shutter.webp",
            "pbr_postcard_stamp_frame.webp",
            "pbr_postcard_float_shadow.webp",
            "pbr_photo_matte_sheen.webp",
            "pbr_rack_base_flange.webp",
            "pbr_btn_edit_well.webp",
            "pbr_btn_edit_keycap_idle.webp",
            "pbr_btn_edit_keycap_active.webp",
            "pbr_cassette_strip_shell.webp",
            "pbr_cassette_micro_reel.webp",
            "pbr_cassette_strip_glass.webp",
            "pbr_btn_pill_obsidian_well.webp",
            "pbr_btn_pill_obsidian_cap.webp",
            "pbr_btn_pill_ivory_cap.webp",
            "pbr_btn_pill_brass_cap.webp",
            "pbr_btn_round_metal_cap.webp",
            "pbr_toggle_track_recessed.webp",
            "pbr_toggle_thumb_knurled.webp",
            "pbr_badge_brushed_plaque.webp",
            "pbr_darkroom_matte_grain.webp",
            "pbr_btn_bar_terracotta_well.webp",
            "pbr_btn_bar_terracotta_cap.webp",
        )
        val failures = mutableListOf<String>()
        allFourEdges.forEach { name ->
            val image = PbrWebpAlphaVerifier.decodeWebp(File(drawableDir, name))
            val stats = PbrWebpAlphaVerifier.measureOuterEdgeMaxAlpha(image, bandPx = 4)
            if (stats.maxAlpha != 0) {
                failures += "$name: T=${stats.top} B=${stats.bottom} L=${stats.left} R=${stats.right}"
            }
        }
        val trayImage = PbrWebpAlphaVerifier.decodeWebp(File(drawableDir, "pbr_lightbox_tray.webp"))
        val trayBottom = PbrWebpAlphaVerifier.measureOuterEdgeMaxAlpha(trayImage, bandPx = 1).bottom
        if (trayBottom != 0) {
            failures += "pbr_lightbox_tray.webp: B=$trayBottom"
        }
        assertTrue(
            "Shadowed PBR assets must have 0 alpha on outer edges, got: ${failures.joinToString("; ")}",
            failures.isEmpty(),
        )
    }

    @Test
    fun postcardBackRemovesDuplicatePencilButtonAndShiftsPostmarkLeft() {
        val appRoot = resolveAppRoot()
        val postcardFile = File(appRoot, "src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt")
        val detailFile = File(appRoot, "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertTrue("PostcardBackAndCassetteDeck.kt must exist", postcardFile.isFile)
        assertTrue("MuseumExhibitDetailScreen.kt must exist", detailFile.isFile)
        val content = postcardFile.readText()
        val detailContent = detailFile.readText()
        assertFalse(
            "PostcardBackSurface must NOT render duplicate pencil button (✎)",
            content.contains("\"✎\""),
        )
        assertFalse(
            "PostcardBackSurface must NOT render duplicate internal flip glyph (↺)",
            content.contains("\"↺\""),
        )
        assertTrue(
            "PostcardBackAndCassetteDeck must retain flip-to-front action and MuseumExhibitDetailScreen must use Fomz darkroom vector icons",
            content.contains("翻回照片正面") && detailContent.contains("MuseumVectorIcons.FlipCard"),
        )
    }

    @Test
    fun removedUnusedBadgesWirePocketAndLegacyAlbumGridStayDeleted() {
        val appRoot = resolveAppRoot()
        val badgesDir = File(appRoot, "src/main/assets/badges")
        assertFalse(
            "Zero-reference legacy badges directory must stay deleted",
            badgesDir.exists() && badgesDir.listFiles().orEmpty().isNotEmpty(),
        )

        val wirePocket = File(appRoot, "src/main/res/drawable-nodpi/pbr_rack_wire_pocket.webp")
        assertFalse("Zero-reference pbr_rack_wire_pocket.webp must stay deleted", wirePocket.exists())

        val legacyGrid = File(appRoot, "src/main/java/com/lifecamera/app/ui/museum/HomePhysicalAlbumGrid.kt")
        assertFalse("Legacy 4x4 HomePhysicalAlbumGrid.kt must stay deleted", legacyGrid.exists())

        val drawableDir = File(appRoot, "src/main/res/drawable-nodpi")
        val allPbrFiles = drawableDir.listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.toList()
            .orEmpty()
        assertTrue("drawable-nodpi must contain remaining pbr_*.webp assets", allPbrFiles.isNotEmpty())
        val totalAllPbrBytes = allPbrFiles.sumOf { it.length() }
        assertTrue(
            "All remaining pbr_*.webp total size (${totalAllPbrBytes / 1024} KB) must stay strictly under 2 MB",
            totalAllPbrBytes < 2_000_000L,
        )

        // 保留原 Round96 的 ui/museum/ 全包零组合期 by animate*AsState 委托守卫
        val museumDir = File(appRoot, "src/main/java/com/lifecamera/app/ui/museum")
        val animateAsStateDelegateRegex = Regex("""by\s+animate(?:Float|Dp|Color|Int|Offset)AsState\s*\(""")
        val residualAcrossMuseum = museumDir
            .listFiles { file -> file.isFile && file.extension == "kt" }
            .orEmpty()
            .flatMap { file ->
                animateAsStateDelegateRegex.findAll(file.readText()).map { "${file.name}: ${it.value}" }.toList()
            }
        assertEquals(
            "整个 ui/museum/ 包须保持 100% 零组合期 by animate*AsState 委托，当前残留：$residualAcrossMuseum",
            0,
            residualAcrossMuseum.size,
        )
    }
}
