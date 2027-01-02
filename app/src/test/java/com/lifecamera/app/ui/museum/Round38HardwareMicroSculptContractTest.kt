package com.lifecamera.app.ui.museum

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Round 38/100（Batch 10 首轮微雕）契约测试（纯 JVM/Kotlin 实现，无外部 Python 依赖）：
 * 1. 验证宽比例暖古铜陶土 PBR 长键贴图（`pbr_btn_bar_terracotta_well.webp`、`pbr_btn_bar_terracotta_cap.webp`）及重烘焙微雕贴图存在、RIFF/WEBP 文件头与尺寸/Alpha 标志正确、全站 PBR 总包体 < 1.5 MB（硬红线 < 2 MB），且均已在离线烘焙脚本 `edge_check_assets` 中注册 4px 零 alpha 校验；
 * 2. 验证 `PbrHardwarePillStyle.TERRACOTTA_BAR` 已在 `PbrAssetControls.kt` 与 `PicoEmbeddedAlbumPage.kt` 接入，且保留暖奶油白 `#FBF7F0` 底色与暖象牙白 `#FFFDF9` + `tnum` 字色；
 * 3. 验证 3:4 晒图预览层底部双 CTA 高度增至 `52.dp` 且黄铜「分享给好友」锁定纯深炭 `0xFF1C1612` 高对比字色/图标；
 * 4. 守护工程红线：零新增 Compose 绘图画布、零 `fadeIn`/`fadeOut`/`Crossfade`。
 */
class Round38HardwareMicroSculptContractTest {

    private data class WebpHeaderInfo(
        val width: Int,
        val height: Int,
        val hasAlpha: Boolean,
    )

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
        return if (appRoot.name == "app" && appRoot.parentFile != null) appRoot.parentFile else appRoot
    }

    private fun readSource(relativePath: String): String {
        val file = File(resolveAppRoot(), relativePath)
        assertTrue("Expected source file to exist: ${file.absolutePath}", file.isFile)
        return file.readText()
    }

    private fun parseWebpHeader(file: File): WebpHeaderInfo {
        val bytes = file.readBytes()
        assertTrue("${file.name} 文件过小，非合法 WebP", bytes.size >= 30)
        val riff = String(bytes, 0, 4, Charsets.US_ASCII)
        val webp = String(bytes, 8, 4, Charsets.US_ASCII)
        assertEquals("${file.name} 缺少 RIFF 文件头", "RIFF", riff)
        assertEquals("${file.name} 缺少 WEBP 标识", "WEBP", webp)

        val chunkType = String(bytes, 12, 4, Charsets.US_ASCII)
        return when (chunkType) {
            "VP8X" -> {
                val flags = bytes[20].toInt() and 0xFF
                val hasAlpha = (flags and 0x10) != 0
                val width = 1 + (
                    (bytes[24].toInt() and 0xFF) or
                        ((bytes[25].toInt() and 0xFF) shl 8) or
                        ((bytes[26].toInt() and 0xFF) shl 16)
                    )
                val height = 1 + (
                    (bytes[27].toInt() and 0xFF) or
                        ((bytes[28].toInt() and 0xFF) shl 8) or
                        ((bytes[29].toInt() and 0xFF) shl 16)
                    )
                WebpHeaderInfo(width = width, height = height, hasAlpha = hasAlpha)
            }
            "VP8L" -> {
                assertEquals("${file.name} VP8L 签名异常", 0x2F, bytes[20].toInt() and 0xFF)
                val bits = (bytes[21].toInt() and 0xFF) or
                    ((bytes[22].toInt() and 0xFF) shl 8) or
                    ((bytes[23].toInt() and 0xFF) shl 16) or
                    ((bytes[24].toInt() and 0xFF) shl 24)
                val width = (bits and 0x3FFF) + 1
                val height = ((bits ushr 14) and 0x3FFF) + 1
                val hasAlpha = ((bits ushr 28) and 0x1) != 0
                WebpHeaderInfo(width = width, height = height, hasAlpha = hasAlpha)
            }
            "VP8 " -> {
                val width = ((bytes[26].toInt() and 0xFF) or ((bytes[27].toInt() and 0xFF) shl 8)) and 0x3FFF
                val height = ((bytes[28].toInt() and 0xFF) or ((bytes[29].toInt() and 0xFF) shl 8)) and 0x3FFF
                WebpHeaderInfo(width = width, height = height, hasAlpha = false)
            }
            else -> throw AssertionError("${file.name} 不支持的 WebP chunk 类型: $chunkType")
        }
    }

    @Test
    fun round38TerracottaBarAndRefinedAssetsHaveValidWebpHeadersSizeAndBakerEdgeCheck() {
        val drawableDir = File(resolveAppRoot(), "src/main/res/drawable-nodpi")
        val expectedDimensions = mapOf(
            "pbr_btn_bar_terracotta_well.webp" to (640 to 112),
            "pbr_btn_bar_terracotta_cap.webp" to (640 to 112),
            "pbr_toggle_thumb_knurled.webp" to (200 to 84),
            "pbr_btn_edit_keycap_active.webp" to (144 to 144),
        )
        expectedDimensions.forEach { (name, dims) ->
            val f = File(drawableDir, name)
            assertTrue("缺失或损坏 Round 38 PBR 贴图: $name", f.isFile && f.length() > 128L)
            val header = parseWebpHeader(f)
            assertEquals("$name 宽度应为 ${dims.first}", dims.first, header.width)
            assertEquals("$name 高度应为 ${dims.second}", dims.second, header.height)
            assertTrue("$name 须包含透明 Alpha 通道（用于外沿 4px 零 alpha 羽化）", header.hasAlpha)
        }

        val totalPbrBytes = drawableDir
            .listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() }
            ?: 0L
        assertTrue(
            "全站 PBR 总资产 (${totalPbrBytes / 1024} KB) 须严格 < 1.5 MB（硬红线 < 2 MB）",
            totalPbrBytes in 1L until 1_500_000L,
        )

        val bakerScript = File(resolveRepoRoot(), "scripts/generate_pbr_ui_assets.py")
        assertTrue("离线 PBR 烘焙脚本必须存在: ${bakerScript.absolutePath}", bakerScript.isFile)
        val bakerSource = bakerScript.readText()
        val edgeCheckAnchor = bakerSource.indexOf("edge_check_assets")
        assertTrue("烘焙脚本必须定义 edge_check_assets 外沿 4px 零 alpha 校验清单", edgeCheckAnchor > 0)
        val edgeCheckSection = bakerSource.substring(edgeCheckAnchor)
        expectedDimensions.keys.forEach { assetName ->
            assertTrue(
                "烘焙脚本 edge_check_assets 必须注册 $assetName 以保障外沿 4px 零 alpha",
                edgeCheckSection.contains("\"$assetName\""),
            )
        }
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
