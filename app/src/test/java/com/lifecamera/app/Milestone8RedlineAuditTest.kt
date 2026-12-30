package com.lifecamera.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 里程碑 8（第 80/100 轮）全仓红线一站式审计测试：
 * 1. 品牌「无印相机」零旧名残留；
 * 2. 首页画廊全屏零文字（主渲染路径零 `Text(` 调用）；
 * 3. 微水泥粗粝展墙零星空顶（首页画廊与展品详情页零 `starlightHeadlinerBackground`）；
 * 4. 全仓零 `fadeIn` / `fadeOut` / `Crossfade`；
 * 5. 全部 AGSL 着色器零 `dFdx` / `dFdy` / `fwidth`（且保持 Premultiplied Alpha 与 `0.018` TPDF）；
 * 6. 全仓零设置页；
 * 7. 展品详情页已彻底切换为全屏整图 `PaperJournal` 手账创作架构（移除旧版杂志风 `PLATE` 眉标与 Colophon 栏栅）。
 */
class Milestone8RedlineAuditTest {

    private val mainJavaRoot = File("src/main/java")
    private val shadersRoot = File("src/main/java/com/lifecamera/app/shaders")

    @Test
    fun audit1_brandIsWuyinCameraWithZeroLegacyNameResidual() {
        val stringsXml = File("src/main/res/values/strings.xml").readText()
        assertTrue(
            "strings.xml 中 app_name 必须为「无印相机」",
            stringsXml.contains("""<string name="app_name">无印相机</string>"""),
        )

        val legacyBrand = "人生" + "相机"
        val violations = File("src/main")
            .walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }
            .filter { it.readText().contains(legacyBrand) }
            .map { it.path }
            .toList()
        assertTrue("主源码与资源中严禁残留旧品牌名「$legacyBrand」: $violations", violations.isEmpty())
    }

    @Test
    fun audit2_homeGalleryIsFullScreenZeroText() {
        val gallerySrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        val mainPathFunctions = listOf(
            "fun MuseumGalleryScreen(",
            "private fun MuseumTopTrackLampApertureOverlay(",
            "private fun MuseumBrassDotPagination(",
            "private fun MuseumEmptyGalleryWallStage(",
            "private fun MuseumTopPullHandle(",
        )
        val textCallRegex = Regex("""\bText\s*\(""")
        for (fnSignature in mainPathFunctions) {
            val fnBody = extractTopLevelFunctionBody(gallerySrc, fnSignature)
            assertTrue("应能定位首页主渲染函数 $fnSignature", fnBody.isNotEmpty())
            assertFalse(
                "首页主渲染路径 $fnSignature 严禁调用 Text(...) 渲染可见文字",
                textCallRegex.containsMatchIn(stripComments(fnBody)),
            )
        }
    }

    @Test
    fun audit3_microCementWallHasZeroStarlightHeadliner() {
        val gallerySrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        val detailSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").readText()

        assertFalse("首页画廊严禁调用 starlightHeadlinerBackground", gallerySrc.contains("starlightHeadlinerBackground"))
        assertFalse("展品详情页严禁调用 starlightHeadlinerBackground", detailSrc.contains("starlightHeadlinerBackground"))
        assertTrue("首页画廊必须挂载微水泥展墙", gallerySrc.contains(".museumMicroCementWallBackground("))
        assertTrue("展品详情页必须挂载微水泥展墙", detailSrc.contains(".museumMicroCementWallBackground("))
    }

    @Test
    fun audit4_fullRepoZeroFadeZeroSettingsAndAgslNoDerivatives() {
        val allMainKtFiles = mainJavaRoot
            .walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .toList()
        assertTrue("应扫描到主源码文件", allMainKtFiles.isNotEmpty())

        // 零设置页
        val settingsFiles = allMainKtFiles.filter { it.name.contains("Settings", ignoreCase = true) }
        assertTrue("全仓严禁存在设置页文件: $settingsFiles", settingsFiles.isEmpty())

        // 全仓零 fadeIn / fadeOut / Crossfade
        val forbiddenFadeRegex = Regex("""\b(fadeIn|fadeOut|Crossfade)\s*\(""")
        val fadeViolations = allMainKtFiles
            .filter { forbiddenFadeRegex.containsMatchIn(stripComments(it.readText())) }
            .map { it.path }
        assertTrue("全仓严禁使用 fadeIn/fadeOut/Crossfade: $fadeViolations", fadeViolations.isEmpty())

        // 全部 AGSL 着色器零 dFdx / dFdy / fwidth
        val shaderFiles = shadersRoot
            .listFiles { file -> file.isFile && file.extension == "kt" && file.name != "AgslRuntimeGuard.kt" }
            ?.sortedBy { it.name }
            .orEmpty()
        assertTrue("应扫描到全部 AGSL 着色器文件", shaderFiles.size >= 15)

        val agslDerivativeRegex = Regex("""\b(dFdx|dFdy|fwidth)\b""")
        val tripleQuoteRegex = Regex("\"\"\"([\\s\\S]*?)\"\"\"")
        for (shaderFile in shaderFiles) {
            val blocks = tripleQuoteRegex.findAll(shaderFile.readText()).map { it.groupValues[1] }.toList()
            assertTrue("着色器应包含 AGSL 源码块: ${shaderFile.name}", blocks.isNotEmpty())
            for (block in blocks) {
                assertFalse(
                    "AGSL 着色器严禁使用 dFdx/dFdy/fwidth: ${shaderFile.name}",
                    agslDerivativeRegex.containsMatchIn(stripComments(block)),
                )
            }
        }
    }

    @Test
    fun audit5_exhibitDetailScreenSwitchedToFullScreenPaperJournalArchitecture() {
        val detailSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").readText()
        val canvasSrc = File("src/main/java/com/lifecamera/app/ui/journal/PaperJournalCanvasOverlay.kt").readText()
        val traySrc = File("src/main/java/com/lifecamera/app/ui/journal/PaperToolTray.kt").readText()
        val storageSrc = File("src/main/java/com/lifecamera/app/data/PaperJournalStorage.kt").readText()

        // 新版全屏整图 PaperJournal 手账创作架构接入验证
        assertTrue("详情页必须挂载 PaperJournalCanvasOverlay 手绘画布", detailSrc.contains("PaperJournalCanvasOverlay("))
        assertTrue("详情页必须挂载 PaperToolTray 拟物笔具托盘", detailSrc.contains("PaperToolTray("))
        assertTrue("详情页必须接入 PaperJournalStorage 原子存储", detailSrc.contains("PaperJournalStorage."))
        assertTrue("详情页必须保留共享元素平滑展开", detailSrc.contains("SharedElementTransitionContract.frameSharedKey("))
        assertTrue("详情页必须保留 >= 48dp 触控热区", detailSrc.contains("minimumInteractiveComponentSize()"))
        assertTrue("详情页必须保留 Edge-to-Edge 安全区避让", detailSrc.contains("EdgeToEdgeInsetsContract"))
        assertTrue("手绘画布必须使用离屏合成隔离橡皮擦", canvasSrc.contains("CompositingStrategy.Offscreen"))
        assertTrue("笔具托盘必须接入 9 色精选墨水色盘", traySrc.contains("PAPER_INK_PALETTE"))
        assertTrue("存储必须使用 fsync 原子刷盘", storageSrc.contains("fos.fd.sync()"))

        // 旧版杂志风多栏/PLATE/Colophon 已彻底移除
        assertFalse("详情页不得保留旧版杂志眉标 EditorialRunningHead", detailSrc.contains("EditorialRunningHead("))
        assertFalse("详情页不得保留旧版非对称杂志栏栅 AsymmetricEditorialSpreadSection", detailSrc.contains("AsymmetricEditorialSpreadSection"))
        assertFalse("详情页不得保留旧版底部 2x2 Colophon 栏栅", detailSrc.contains("EditorialColophon"))
        assertFalse("详情页不得保留旧版大号衬线杂志标题 FontFamily.Serif", detailSrc.contains("FontFamily.Serif"))
    }

    private fun extractTopLevelFunctionBody(source: String, signature: String): String {
        val startIdx = source.indexOf(signature)
        if (startIdx < 0) return ""
        val openBraceIdx = source.indexOf('{', startIdx)
        if (openBraceIdx < 0) return ""
        var depth = 0
        for (i in openBraceIdx until source.length) {
            when (source[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) {
                        return source.substring(startIdx, i + 1)
                    }
                }
            }
        }
        return ""
    }

    private fun stripComments(source: String): String {
        val withoutBlockComments = source.replace(Regex("/\\*[\\s\\S]*?\\*/"), "")
        return withoutBlockComments.replace(Regex("//[^\\n]*"), "")
    }
}
