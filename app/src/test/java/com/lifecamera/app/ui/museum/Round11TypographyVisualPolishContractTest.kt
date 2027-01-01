package com.lifecamera.app.ui.museum

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 第十一轮日韩潮牌排版与融纸视觉冲刺 95+ 专项契约守护测试：
 * 1. 详情页顶栏翻面状态胶囊 ↻ 图标基线居中（includeFontPadding = false + 0.72f + 11.dp + 紧凑不对称左右 padding）；
 * 2. Pico 相册「已在架上」角标升级为磨砂暖炭半透微胶囊（RoundedCornerShape(999.dp) + 0xFF2B221B@0.62f + 0.5.dp 暖象牙微描边 + 9.sp）；
 * 3. Pico 相册网格 top=2.dp / bottom=10.dp 呼吸留白、「已选 N 张」Medium 13.sp 字重平衡、DENIED 未授权空态底部禁用胶囊 0.42f 柔化；
 * 4. 明信片背面只读态 ↔ 编辑态水平外扩负偏移补偿（bleedHorizontal），实现地点行与正文区左基准 100% 零跳动对齐；
 * 5. 严守零 Compose Canvas、零 fadeIn/fadeOut/Crossfade 与 Pico 奶白暖调配色红线。
 */
class Round11TypographyVisualPolishContractTest {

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
    fun headerFlipCapsuleAlignsIconBaselineAndTightensPadding() {
        val gallerySrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt")
        assertTrue(
            "PostcardRackEditorialHeader 状态胶囊文本须关闭 includeFontPadding 以精确垂直居中",
            gallerySrc.contains("PlatformTextStyle(includeFontPadding = false)"),
        )
        assertTrue(
            "PostcardRackEditorialHeader 翻面图标须收敛为 alpha = 0.72f、11.dp 并微调纵向偏移",
            gallerySrc.contains("Color(0xFF241C16).copy(alpha = 0.72f)") &&
                gallerySrc.contains("Modifier.size(11.dp)"),
        )
        assertTrue(
            "PostcardRackEditorialHeader 胶囊左右内边距须收紧为 start = 11.dp、含图标时 end = 9.dp",
            gallerySrc.contains("start = 11.dp") &&
                gallerySrc.contains("end = if (statusCapsuleTrailingIcon != null) 9.dp else 11.dp"),
        )
    }

    @Test
    fun picoAlbumImportedBadgeUpgradedToFrostedWarmCharcoalMicroCapsule() {
        val picoSrc = readSource("src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt")
        assertTrue(
            "「已在架上」角标须升级为 RoundedCornerShape(999.dp) 磨砂暖炭半透微胶囊",
            picoSrc.contains("val importedBadgeShape = RoundedCornerShape(999.dp)") &&
                picoSrc.contains("Color(0xFF2B221B).copy(alpha = 0.62f)") &&
                picoSrc.contains("Color(0xFFFBF8F3).copy(alpha = 0.22f)") &&
                picoSrc.contains("Color(0xFFFBF8F3).copy(alpha = 0.94f)") &&
                picoSrc.contains("fontSize = 9.sp") &&
                picoSrc.contains("padding(horizontal = 6.dp, vertical = 2.5.dp)"),
        )
    }

    @Test
    fun picoAlbumGridBreathingPaddingSelectedWeightAndDeniedCtaSoftening() {
        val picoSrc = readSource("src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt")
        assertTrue(
            "LazyVerticalGrid 须配置 top = 2.dp（R19 微增至 top = 6.dp 以避让顶部 8.dp 纸感渐隐）, bottom = 10.dp 呼吸留白",
            picoSrc.contains("PaddingValues(start = 10.dp, top = 2.dp, end = 10.dp, bottom = 10.dp)") ||
                picoSrc.contains("PaddingValues(start = 10.dp, top = 6.dp, end = 10.dp, bottom = 10.dp)"),
        )
        assertTrue(
            "「已选 N 张」须提升至 FontWeight.Medium 与 13.sp",
            picoSrc.contains("fontSize = 13.sp") &&
                picoSrc.contains("FontWeight.Medium"),
        )
        assertTrue(
            "DENIED 未授权空态下底部禁用胶囊须通过 graphicsLayer 柔化至 alpha = 0.42f",
            picoSrc.contains("val isDeniedEmpty = accessState == DarkroomMediaAccessState.DENIED") &&
                picoSrc.contains("alpha = if (isDeniedEmpty && !canImport) 0.42f else 1f"),
        )
    }

    @Test
    fun postcardBackEditFieldsCompensateHorizontalBleedForZeroJumpAlignment() {
        val backSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt")
        assertTrue(
            "地点编辑框须通过 bleedHorizontal(start = 6.dp, end = 0.dp) 与内部 horizontal = 6.dp 实现左基准零跳动",
            backSrc.contains(".bleedHorizontal(start = 6.dp, end = 0.dp)") &&
                (
                    backSrc.contains(".padding(horizontal = 6.dp, vertical = 2.dp)") ||
                        backSrc.contains(".padding(start = 6.dp, top = 1.dp, end = 6.dp, bottom = 0.dp)")
                    ),
        )
        assertTrue(
            "故事编辑框须通过 bleedHorizontal(start = 6.dp, end = 6.dp) 与内部 horizontal = 6.dp 实现左基准零跳动并保留 22.dp 落款间距",
            backSrc.contains(".padding(bottom = 22.dp)") &&
                backSrc.contains(".bleedHorizontal(start = 6.dp, end = 6.dp)") &&
                backSrc.contains(".padding(horizontal = 6.dp, vertical = 6.dp)"),
        )
    }

    @Test
    fun round11ModifiedFilesRespectEngineeringRedlines() {
        val targets = listOf(
            "src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt",
            "src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt",
            "src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt",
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
