package com.lifecamera.app.ui.museum

import com.lifecamera.app.ui.detail.EditorialShareCardRenderer
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第二十三轮（Batch 6 第 3 轮：日韩潮牌排版与视觉编辑感冲刺 98.6+ 专项）契约守护测试：
 * 1. 验证明信片背面第 3 条地址线编号统一为大写等宽 `NO.%02d`（`LifeFonts.TechMono`），
 *    左上角 `POST CARD` 眉标字距微增至 `1.8.sp`、墨色透明度收束至 `0.62f`；
 * 2. 验证 07 暗房黑胶 EXIF 摄影志微标基线相对照片白框下缘下移至 `+42f`（较 R20 再下移 +6px 且严格位于分割线之上），
 *    暖香槟金明度提亮至 `#DEC69E`（alpha 0.88f），字号微增至 `21.5f` px；
 * 3. 验证首页一次性微引导胶囊底色透明度微降至 `0.72f`（较原先 `0.78f` 降低 `-0.06f`），
 *    并叠加 `0.5.dp` 暖象牙微描边 `Color(0xFFFFFDF9).copy(alpha = 0.50f)` 呈现日系硫酸纸签条质感；
 * 4. 验证 06/07 晒图成片右下「— 像诉」落款保持 `letterSpacing = 0.08f`，暗房态采用暖香槟金 `#CBB898`（0.78f 透明度），
 *    暖棉纸态保持克制暖墨色，与各自正文自然拉开层次；
 * 5. 验证严守零新增 Compose 绘制画布、零禁用淡入淡出转场红线及离线 PBR 总资产 < 2 MB。
 */
class Round23EditorialTypographyPolishContractTest {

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
    fun postcardBackUnifiesUppercaseMonoSerialNumberAndRefinesPostCardEyebrow() {
        val backSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt")

        assertTrue(
            "明信片背面第 3 条地址线编号须统一为大写 NO.%02d，与 06/07 晒图成片卡 100% 呼应",
            backSrc.contains("\"NO.%02d\""),
        )
        assertFalse(
            "明信片背面不应再残留小写 No.%02d 造成跨页大小写断层",
            backSrc.contains("\"No.%02d\""),
        )

        val serialIdx = backSrc.indexOf("text = serialLine")
        assertTrue("应存在地址线 3 的 serialLine 文本渲染", serialIdx > 0)
        val serialSnippet = backSrc.substring(serialIdx, (serialIdx + 280).coerceAtMost(backSrc.length))
        assertTrue(
            "地址线 3 编号须采用等宽字体 LifeFonts.TechMono",
            serialSnippet.contains("fontFamily = LifeFonts.TechMono"),
        )

        val eyebrowIdx = backSrc.indexOf("text = \"POST CARD\"")
        assertTrue("应存在左上角 POST CARD 眉标", eyebrowIdx > 0)
        val eyebrowSnippet = backSrc.substring(eyebrowIdx, (eyebrowIdx + 380).coerceAtMost(backSrc.length))
        assertTrue(
            "POST CARD 眉标字距须微增至 1.8.sp 且墨色透明度收束至 inkMuted.copy(alpha = 0.62f)",
            eyebrowSnippet.contains("color = inkMuted.copy(alpha = 0.62f)") &&
                eyebrowSnippet.contains("letterSpacing = 1.8.sp"),
        )
    }

    @Test
    fun darkroomExifBadgeLowersBaselineBy6pxAndBrightensChampagneGold() {
        val storyMetrics = EditorialShareCardRenderer.resolveDoubleSidedCardVerticalMetrics("傍晚的海风吹过防波堤。")
        val storylessMetrics = EditorialShareCardRenderer.resolveDoubleSidedCardVerticalMetrics(null)

        assertEquals(908f + 42f, storyMetrics.exifBaselineY, 0.01f)
        assertEquals(1120f + 42f, storylessMetrics.exifBaselineY, 0.01f)
        assertTrue(
            "EXIF 基线须位于照片白框下缘与分割线之间的黄金居中偏下呼吸带",
            storyMetrics.exifBaselineY > storyMetrics.cardBottomY + 40f &&
                storyMetrics.exifBaselineY < storyMetrics.dividerY,
        )

        val rendererSrc = readSource("src/main/java/com/lifecamera/app/ui/detail/EditorialShareCardRenderer.kt")
        val exifIdx = rendererSrc.indexOf("val exifBadgePaint")
        assertTrue("应存在暗房黑胶 exifBadgePaint 定义", exifIdx > 0)
        val exifSnippet = rendererSrc.substring(exifIdx, (exifIdx + 360).coerceAtMost(rendererSrc.length))
        assertTrue(
            "暗房 EXIF 微标须提亮至暖香槟金 #DEC69E（alpha 0.88f）且字号微增至 21.5f",
            exifSnippet.contains("0.88f") &&
                exifSnippet.contains("0xDE, 0xC6, 0x9E") &&
                exifSnippet.contains("textSize = 21.5f"),
        )
    }

    @Test
    fun homeFlipGuideCapsuleUsesTranslucentTracingPaperStyleWithWarmIvoryBorder() {
        val gallerySrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt")
        val guideIdx = gallerySrc.indexOf("if (shouldShowFlipBackGuide)")
        assertTrue("应存在首页一次性微引导胶囊分支", guideIdx > 0)
        val guideSnippet = gallerySrc.substring(guideIdx, (guideIdx + 1250).coerceAtMost(gallerySrc.length))

        assertTrue(
            "首页微引导胶囊底色透明度须由 0.78f 微降至 0.72f（-0.06f）",
            guideSnippet.contains(".background(Color(0xFFF4ECE0).copy(alpha = 0.72f))"),
        )
        assertTrue(
            "首页微引导胶囊须叠加 0.5.dp 暖象牙微描边 Color(0xFFFFFDF9).copy(alpha = 0.50f)",
            guideSnippet.contains(".border(0.5.dp, Color(0xFFFFFDF9).copy(alpha = 0.50f), flipGuideShape)"),
        )
    }

    @Test
    fun shareCardSignatureMatchesPostcardBackRhythmAndSeparatesLuminanceHierarchy() {
        val rendererSrc = readSource("src/main/java/com/lifecamera/app/ui/detail/EditorialShareCardRenderer.kt")
        val sigIdx = rendererSrc.indexOf("val signaturePaint")
        assertTrue("应存在晒图卡右下角 signaturePaint 定义", sigIdx > 0)
        val sigSnippet = rendererSrc.substring(sigIdx, (sigIdx + 460).coerceAtMost(rendererSrc.length))

        assertTrue(
            "晒图卡「— 像诉」落款须保持 letterSpacing = 0.08f，暗房态采用暖香槟金 #CBB898（0.78f 透明度）并与正文拉开明度层次",
            sigSnippet.contains("letterSpacing = 0.08f") &&
                sigSnippet.contains("0.78f") &&
                sigSnippet.contains("0xCB, 0xB8, 0x98") &&
                sigSnippet.contains("0x3E, 0x32, 0x28"),
        )
    }

    @Test
    fun round23ModifiedFilesRespectEngineeringRedlinesAndAssetBudget() {
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("

        val composeTargets = listOf(
            "src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt",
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
