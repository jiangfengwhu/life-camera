package com.lifecamera.app.ui.museum

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 第七轮日韩潮牌排版与融纸视觉精修契约守护测试。
 */
class Round7EditorialPaperPolishContractTest {

    private fun readSource(relativePath: String): String {
        val candidates = listOf(
            File(relativePath),
            File("app/$relativePath"),
            File("../app/$relativePath"),
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: error("Cannot locate source file: $relativePath (cwd=${File(".").absolutePath})")
        return file.readText()
    }

    @Test
    fun homeRackVoiceBadgeIsLightweightTopEndAvoidingChromeWire() {
        val rackSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt")
        val badgeIdx = rackSrc.indexOf("record.voiceMemoPath.isNullOrBlank()")
        assertTrue("PostcardRack3D 须包含基于 voiceMemoPath 的有声微章", badgeIdx > 0)
        val snippet = rackSrc.substring(badgeIdx, (badgeIdx + 1200).coerceAtMost(rackSrc.length))

        assertTrue(
            "有声微章须移至明信片内部 Alignment.TopEnd 且内边距为 top = 5.dp, end = 5.dp",
            snippet.contains("Alignment.TopEnd") &&
                snippet.contains("padding(top = 5.dp, end = 5.dp)"),
        )
        assertTrue(
            "有声微章外径须收敛为 11.5.dp，内部 MiniVinyl 图标收敛为 7.dp，背景半透 0.86f",
            snippet.contains("size(11.5.dp)") &&
                snippet.contains("size(7.dp)") &&
                snippet.contains("alpha = 0.86f") &&
                snippet.contains("MuseumVectorIcons.MiniVinyl"),
        )
    }

    @Test
    fun detailFrontVoiceCapsuleUsesFrostedWarmCharcoalAndTerracottaPlaybackState() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        val capsuleIdx = detailSrc.indexOf("frontVoiceCapsuleBg")
        assertTrue("详情页正面须保留 frontVoiceCapsuleBg 状态动画", capsuleIdx > 0)
        val start = (capsuleIdx - 600).coerceAtLeast(0)
        val snippet = detailSrc.substring(start, (capsuleIdx + 2200).coerceAtMost(detailSrc.length))

        assertTrue(
            "未播放态须升级为磨砂暖炭半透 0xFF2B221B @ 0.56f，播放态平滑过渡至赤陶砖红 0xFFC26442 @ 0.82f",
            snippet.contains("Color(0xFF2B221B).copy(alpha = 0.56f)") &&
                snippet.contains("Color(0xFFC26442).copy(alpha = 0.82f)"),
        )
        assertTrue(
            "微胶囊描边须为 0.6.dp 暖象牙微描边（未播放 0.28f / 播放 0.36f）",
            snippet.contains("Color(0xFFF5EDE0).copy(alpha = 0.28f)") &&
                snippet.contains("Color(0xFFF5EDE0).copy(alpha = 0.36f)") &&
                snippet.contains("width = 0.6.dp"),
        )
        assertTrue(
            "图标与文字须统一使用暖象牙白 0xFFF5EDE0 @ 0.92f 且内边距收敛为 horizontal = 7.dp, vertical = 3.dp",
            snippet.contains("Color(0xFFF5EDE0).copy(alpha = 0.92f)") &&
                snippet.contains("padding(horizontal = 7.dp, vertical = 3.dp)"),
        )
    }

    @Test
    fun postcardBackEditFieldsBlendIntoPaperWithGenerousSignatureBreathingRoom() {
        val backSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt")
        val locationEditCount = backSrc.split("Color(0xFFF6EFE3).copy(alpha = 0.28f)").size - 1
        val borderCount = backSrc.split("Color(0xFF8C7A64).copy(alpha = 0.34f)").size - 1

        assertTrue(
            "背面编辑态地点区与故事区均须采用极轻融纸暖米底色 0xFFF6EFE3 @ 0.28f",
            locationEditCount >= 2,
        )
        assertTrue(
            "背面编辑态地点区与故事区均须收敛为 0.5.dp 细暖褐描边 0xFF8C7A64 @ 0.34f",
            borderCount >= 2 && backSrc.contains("width = 0.5.dp"),
        )
        assertTrue(
            "故事输入区底部须预留 bottom = 22.dp 呼吸区，避免与右下角「— 像诉」落款碰撞",
            backSrc.contains("padding(bottom = 22.dp)"),
        )
    }

    @Test
    fun picoAlbumUnauthorizedEmptyStateUsesEditorialTypographyAndPreservesWarmCreamPalette() {
        val picoSrc = readSource("src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt")

        // 严守 Pico Cam 奶白暖调色板
        assertTrue(
            "必须严守 Pico Cam 原有奶白暖调色板定义",
            picoSrc.contains("val creamSurface = Color(0xFFFBF7F0)") &&
                picoSrc.contains("val warmSand = Color(0xFFF0E7DA)") &&
                picoSrc.contains("val hairlineBorder = Color(0xFFE5DACB)") &&
                picoSrc.contains("val inkPrimary = Color(0xFF3A2D25)") &&
                picoSrc.contains("val inkMuted = Color(0xFF8B7B6D)") &&
                picoSrc.contains("val accentTerracotta = Color(0xFFC25B3A)"),
        )

        // 日韩画册编辑感排版
        assertTrue(
            "未授权空态顶部须增加细字距英文眉标 PHOTO ARCHIVE（10.sp / letterSpacing = 2.sp）",
            picoSrc.contains("\"PHOTO ARCHIVE\"") &&
                picoSrc.contains("fontSize = 10.sp") &&
                picoSrc.contains("letterSpacing = 2.sp"),
        )
        assertTrue(
            "未授权空态主标题须使用 LifeFonts.DisplaySerif 渲染「翻开你的相册」",
            picoSrc.contains("\"翻开你的相册\"") &&
                picoSrc.contains("LifeFonts.DisplaySerif"),
        )
        assertTrue(
            "未授权空态副文案须克制简短且去除系统权限提示风",
            picoSrc.contains("\"挑选照片，放上你的明信片架\"") &&
                !picoSrc.contains("\"需要相册权限\""),
        )
    }

    @Test
    fun round7ModifiedFilesRespectEngineeringRedlines() {
        val targets = listOf(
            "src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
            "src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt",
            "src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt",
        )
        targets.forEach { path ->
            val src = readSource(path)
            assertFalse("$path 严禁使用 Compose Canvas(", src.contains("Canvas("))
            assertFalse("$path 严禁使用 fadeIn(", src.contains("fadeIn("))
            assertFalse("$path 严禁使用 fadeOut(", src.contains("fadeOut("))
            assertFalse("$path 严禁使用 Crossfade(", src.contains("Crossfade("))
        }
    }
}
