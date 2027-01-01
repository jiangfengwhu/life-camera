package com.lifecamera.app.ui.museum

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第十三轮 3D 工业设计与材质工艺专项契约守护测试：
 * 1. 验证背面牛皮棉纸离线烘焙包含左上 38° 微卷光影场（#F8EFE2 alpha 0.05 / #5A432B alpha 0.06）与 1.5px 裁切微边；
 * 2. 验证暖阳灰泥墙离线烘焙包含 3D 金属架底部方形底座落地环境漫反射软影（GaussianBlur(30)、#4E361E alpha 0.09）；
 * 3. 验证 06 晒图成片预览卡采用 RoundedCornerShape(8.dp)、复用 pbr_postcard_float_shadow、叠层 pbr_fomz_paper_surface（0.22f）
 *    与 0.75.dp 方向纸芯切边，且 EditorialShareCardRenderer 底部 SIDE A 铭牌具备凹印压痕微边；
 * 4. 验证 06 晒图双 CTA 胶囊工业微倒角（0.65.dp CircleShape）与 01 首页一次性微引导胶囊暖羊皮纸描边与暖棕柔影；
 * 5. 验证 PBR 总资产 < 2 MB 且严守零新增 Canvas、零禁用转场红线。
 */
class Round13MaterialPolishContractTest {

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
    fun bakerScriptImplementsKraftBackMicroCurlAndSunlitWallBaseGroundShadow() {
        val appRoot = resolveAppRoot()
        val repoRoot = appRoot.parentFile ?: appRoot
        val bakerFile = File(repoRoot, "scripts/generate_pbr_ui_assets.py")
        assertTrue("scripts/generate_pbr_ui_assets.py must exist", bakerFile.isFile)
        val bakerSrc = bakerFile.readText()

        assertTrue(
            "pbr_postcard_kraft_back 须烘焙左上 38° 微卷受光渐变（#F8EFE2 alpha 0.05 / #5A432B alpha 0.06）与 1.5px 裁切微边",
            bakerSrc.contains("math.radians(38.0)") &&
                bakerSrc.contains("#F8EFE2") &&
                bakerSrc.contains("#5A432B") &&
                bakerSrc.contains("255.0 * 0.05") &&
                bakerSrc.contains("255.0 * 0.06") &&
                bakerSrc.contains("1.5 * SS"),
        )

        assertTrue(
            "pbr_rack_sunlit_wall 须烘焙底部方形底座椭圆落地环境遮蔽软影（GaussianBlur(30)、#4E361E alpha 0.09）",
            bakerSrc.contains("rack_base_ao_shadow") &&
                bakerSrc.contains("#4E361E") &&
                bakerSrc.contains("255 * 0.09") &&
                bakerSrc.contains("ImageFilter.GaussianBlur(30)"),
        )
    }

    @Test
    fun shareCardPreviewUses8dpCornerFloatShadowPaperSurfaceAndMicroBevelCtaPills() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertTrue(
            "ShareCardPreviewOverlay 预览卡外圆角须收紧至 RoundedCornerShape(8.dp)",
            detailSrc.contains("val cardShape = RoundedCornerShape(8.dp)"),
        )
        assertTrue(
            "ShareCardPreviewOverlay 须轻叠 350gsm 实拍棉纸肌理 pbr_fomz_paper_surface（alpha = 0.22f，ContentScale.Crop）",
            detailSrc.contains("R.drawable.pbr_fomz_paper_surface") &&
                detailSrc.contains("alpha = 0.22f") &&
                detailSrc.contains("ContentScale.Crop"),
        )
        assertTrue(
            "ShareCardPreviewOverlay 预览卡外沿须补 0.75.dp 方向性纸芯切边",
            detailSrc.contains("Color(0xFFFFFCF6).copy(alpha = 0.82f)") &&
                detailSrc.contains("Color(0xFFD9C9B2).copy(alpha = 0.35f)") &&
                detailSrc.contains("Color(0xFF7D6952).copy(alpha = 0.48f)"),
        )
        assertTrue(
            "ShareCardPreviewOverlay 双 CTA 胶囊须叠加 0.65.dp 工业微倒角高光",
            detailSrc.contains("0.65.dp") &&
                detailSrc.contains("Color(0xFFFFFFFF).copy(alpha = 0.88f)") &&
                detailSrc.contains("Color(0xFFCBBBA4).copy(alpha = 0.55f)") &&
                detailSrc.contains("Color(0xFFFFFFFF).copy(alpha = 0.20f)") &&
                detailSrc.contains("Color(0xFF000000).copy(alpha = 0.35f)"),
        )
    }

    @Test
    fun editorialShareCardRendererDebossesSideABadgeAndGalleryGuidePillHasParchmentBorder() {
        val rendererSrc = readSource("src/main/java/com/lifecamera/app/ui/detail/EditorialShareCardRenderer.kt")
        assertTrue(
            "EditorialShareCardRenderer 底部 SIDE A 铭牌须绘制凹印压痕微边（上暗 #8A7964 0.36f → 下亮 #FFFFFF 0.55f）",
            rendererSrc.contains("0x8A, 0x79, 0x64") &&
                rendererSrc.contains("0.36f") &&
                rendererSrc.contains("0.55f"),
        )

        val gallerySrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt")
        assertTrue(
            "MuseumGalleryScreen 首页底部一次性引导胶囊须补 0.75.dp 暖羊皮纸描边与暖棕柔影",
            gallerySrc.contains("Color(0xFFD6C7B2)") &&
                gallerySrc.contains("Color(0xFF3E2D1D).copy(alpha = 0.16f)"),
        )
    }

    @Test
    fun round13AssetsStayUnderBudgetAndComposeFilesObeyRedlines() {
        val appRoot = resolveAppRoot()
        val drawableDir = File(appRoot, "src/main/res/drawable-nodpi")
        val totalPbrBytes = drawableDir
            .listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() }
            ?: 0L
        assertTrue(
            "PBR 总资产体积 (${totalPbrBytes / 1024} KB) 须严格小于 2 MB",
            totalPbrBytes in 1L until 2_000_000L,
        )

        val targets = listOf(
            "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt",
        )
        targets.forEach { relPath ->
            val src = readSource(relPath)
            assertFalse("$relPath 严禁新增 Compose Canvas", src.contains("Canvas("))
            assertFalse("$relPath 严禁使用 fadeIn", src.contains("fadeIn("))
            assertFalse("$relPath 严禁使用 fadeOut", src.contains("fadeOut("))
            assertFalse("$relPath 严禁使用 Crossfade", src.contains("Crossfade("))
        }

        val wallFile = File(drawableDir, "pbr_rack_sunlit_wall.webp")
        val kraftFile = File(drawableDir, "pbr_postcard_kraft_back.webp")
        assertTrue("pbr_rack_sunlit_wall.webp must exist", wallFile.isFile && wallFile.length() > 1024L)
        assertTrue("pbr_postcard_kraft_back.webp must exist", kraftFile.isFile && kraftFile.length() > 1024L)
        assertEquals("RIFF", wallFile.inputStream().use { String(it.readNBytes(4), Charsets.US_ASCII) })
        assertEquals("RIFF", kraftFile.inputStream().use { String(it.readNBytes(4), Charsets.US_ASCII) })
    }
}
