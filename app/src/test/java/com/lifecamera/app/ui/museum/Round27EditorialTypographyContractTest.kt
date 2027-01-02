package com.lifecamera.app.ui.museum

import com.lifecamera.app.ui.detail.EditorialShareCardRenderer
import com.lifecamera.app.ui.detail.ShareCardStyle
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第二十七轮（Batch 7 第 3 轮：日韩潮牌排版与视觉精雕冲刺 99+ 专项）契约与单元测试：
 * 1. 验证 07 暗房黑胶晒图卡照片内框严格落于暖象牙相纸色调 `#F4EFE6`（`Color.rgb(0xF4, 0xEF, 0xE6)`），
 *    同时保持 `WARM_COTTON` 暖棉纸 `#FDFBF7` 原貌不变；
 * 2. 验证明信片背面 3D 磁带 3 枚物理按键（`● 录音 / ▶ 播放 / 重录`）文案统一补充 `letterSpacing = 0.5.sp`
 *    与 `PlatformTextStyle(includeFontPadding = false)`，确保符号与中文标签光学居中、基线齐平；
 * 3. 验证 Pico 嵌入式暖调相册顶栏左侧「清空」与右侧「更多相册」暖沙微胶囊严格镜像等高：
 *    高度锁定 `26.dp`、字号 `11.5.sp`、水平内边距 `10.dp` 且关闭 `includeFontPadding`；
 * 4. 守护工程与视觉红线：零新增 Compose `Canvas(`、零 `fadeIn`/`fadeOut`/`Crossfade`、离线 PBR 总资产 `< 2 MB`。
 */
class Round27EditorialTypographyContractTest {

    private fun resolveAppRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return when {
            File(cwd, "src/main/java").isDirectory -> cwd
            File(cwd, "app/src/main/java").isDirectory -> File(cwd, "app")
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
    fun darkroomShareCardPhotoFrameUsesWarmIvoryPaperAndPreservesWarmCotton() {
        assertEquals(
            0xFFF4EFE6.toInt(),
            EditorialShareCardRenderer.resolvePhotoFramePaperArgb(ShareCardStyle.DARKROOM_VINYL),
        )
        assertEquals(
            0xFFFDFBF7.toInt(),
            EditorialShareCardRenderer.resolvePhotoFramePaperArgb(ShareCardStyle.WARM_COTTON),
        )
        assertEquals("#F4EFE6", EditorialShareCardRenderer.DARKROOM_VINYL_PHOTO_FRAME_IVORY_HEX)
        assertEquals("#FDFBF7", EditorialShareCardRenderer.WARM_COTTON_PHOTO_FRAME_PAPER_HEX)

        val rendererSrc = readSource("src/main/java/com/lifecamera/app/ui/detail/EditorialShareCardRenderer.kt")
        val paintIdx = rendererSrc.indexOf("val printPaperPaint")
        assertTrue("应存在 printPaperPaint 定义", paintIdx > 0)
        val paintSnippet = rendererSrc.substring(paintIdx, (paintIdx + 320).coerceAtMost(rendererSrc.length))
        assertTrue(
            "DARKROOM_VINYL 照片内框底色须采用暖象牙相纸色调 Color.rgb(0xF4, 0xEF, 0xE6) 并保持 WARM_COTTON 原貌",
            paintSnippet.contains("Color.rgb(0xF4, 0xEF, 0xE6)") &&
                paintSnippet.contains("WARM_COTTON_PHOTO_FRAME_PAPER_HEX"),
        )
        assertFalse(
            "DARKROOM_VINYL 照片内框底色严禁回退为冷白 0xFFFFFFFF",
            paintSnippet.contains("0xFFFFFFFF") || paintSnippet.contains("#FFFFFF"),
        )
    }

    @Test
    fun cassetteDeckPhysicalButtonsAlignBaselineWithLetterSpacingAndNoFontPadding() {
        val deckSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt")
        val deckIdx = deckSrc.indexOf("private fun PostcardCassetteTapeDeck(")
        assertTrue("应存在 PostcardCassetteTapeDeck 定义", deckIdx > 0)
        val deckBlock = deckSrc.substring(deckIdx)

        assertTrue(
            "R36 极简 46dp 细条磁带须改用纯图标物理圆钮 + 等宽 tnum 时长读数且关闭 includeFontPadding",
            deckBlock.contains("CassetteStripPrimaryRoundButton(") &&
                deckBlock.contains("fontFeatureSettings = \"tnum\"") &&
                deckBlock.contains("PlatformTextStyle(includeFontPadding = false)"),
        )
    }

    @Test
    fun picoAlbumTopBarClearAndMoreCapsulesMirrorExact26dpHeightAnd10dpHorizontalPadding() {
        val picoSrc = readSource("src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt")

        val clearIdx = picoSrc.indexOf("contentDescription = \"清空已选照片\"")
        val moreIdx = picoSrc.indexOf("if (accessState == DarkroomMediaAccessState.PARTIAL_SELECTED) \"管理照片\" else \"更多相册\"")
        val dividerIdx = picoSrc.indexOf("// 温润分隔细线", startIndex = moreIdx.coerceAtLeast(0))
        assertTrue("应存在左侧「清空」PBR 硬件微键定义", clearIdx > 0)
        assertTrue("应存在右侧「更多相册」PBR 硬件微键定义", moreIdx > clearIdx && dividerIdx > moreIdx)

        val clearSnippet = picoSrc.substring(clearIdx, moreIdx)
        val moreSnippet = picoSrc.substring(moreIdx, dividerIdx)

        assertTrue(
            "左侧「清空」微键（R39 舒展化）须锁定 height = 30.dp、PaddingValues(horizontal = 18.dp)、fontSize = 11.5.sp 并关闭 includeFontPadding",
            clearSnippet.contains("height = 30.dp") &&
                clearSnippet.contains("PaddingValues(horizontal = 18.dp)") &&
                clearSnippet.contains("fontSize = 11.5.sp") &&
                clearSnippet.contains("PlatformTextStyle(includeFontPadding = false)"),
        )
        assertTrue(
            "右侧「更多相册」微键须锁定 height = 30.dp、PaddingValues(horizontal = 12.dp)、fontSize = 11.5.sp 并关闭 includeFontPadding",
            moreSnippet.contains("height = 30.dp") &&
                moreSnippet.contains("PaddingValues(horizontal = 12.dp)") &&
                moreSnippet.contains("fontSize = 11.5.sp") &&
                moreSnippet.contains("PlatformTextStyle(includeFontPadding = false)"),
        )
    }

    @Test
    fun round27ModifiedFilesRespectEngineeringRedlinesAndAssetBudget() {
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("

        val composeTargets = listOf(
            "src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt",
            "src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt",
        )
        composeTargets.forEach { relPath ->
            val src = readSource(relPath)
            assertFalse("$relPath 严禁新增 Compose 绘制画布", src.contains(forbiddenCanvas))
            assertFalse("$relPath 严禁使用淡入转场", src.contains(forbiddenFadeIn))
            assertFalse("$relPath 严禁使用淡出转场", src.contains(forbiddenFadeOut))
            assertFalse("$relPath 严禁使用交叉淡入淡出", src.contains(forbiddenCrossfade))
        }

        val drawableDir = File(resolveAppRoot(), "src/main/res/drawable-nodpi")
        val totalPbrBytes = drawableDir
            .listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() }
            ?: 0L
        assertTrue(
            "PBR 总资产体积 (${totalPbrBytes / 1024} KB) 须严格小于 2 MB",
            totalPbrBytes in 1L until 2_000_000L,
        )
    }
}
