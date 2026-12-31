package com.lifecamera.app.ui.museum

import com.lifecamera.app.shaders.PhotoDissolveRebuildShader
import com.lifecamera.app.ui.camera.CameraShutterCeremonyContract
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 里程碑 7 全仓静态红线大审计（第 70/100 轮）：
 * 1. 首页画廊与展品详情页彻底零星空顶调用（无 `starlightHeadlinerBackground`）；
 * 2. 首页画廊照片下方严格零文字（无 `MuseumBrassPlaque`、无 `DevelopingStarlightBadge`、无 `上滑拍一张` 渲染）；
 * 3. 双形态相机彻底零白屏闪光（`CameraShutterCeremonyContract.ALLOW_WHITE_SCREEN_FLASH == false`）；
 * 4. 像素针漏斗显影严格内窗硬件裁切且零 35mm 胶片带；
 * 5. 全仓零 `fadeIn`/`fadeOut`/`Crossfade`、零设置页、所有 AGSL 着色器零 `dFdx`/`dFdy`/`fwidth`、
 *    严格 Premultiplied Alpha 与 `0.018` TPDF OLED 防色带抖动。
 */
class Milestone7RedlineAuditTest {

    private val mainJavaRoot = File("src/main/java")
    private val shadersRoot = File("src/main/java/com/lifecamera/app/shaders")

    @Test
    fun redline1_galleryAndDetailScreensHaveZeroStarlightHeadlinerCalls() {
        val gallerySrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        val detailSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").readText()

        assertFalse("首页画廊严禁调用 starlightHeadlinerBackground", gallerySrc.contains("starlightHeadlinerBackground"))
        assertFalse("展品详情页严禁调用 starlightHeadlinerBackground", detailSrc.contains("starlightHeadlinerBackground"))
        assertTrue("首页画廊必须挂载深炭灰微水泥展墙", gallerySrc.contains(".museumMicroCementWallBackground("))
        assertTrue("展品详情页必须挂载深炭灰微水泥展墙", detailSrc.contains(".museumMicroCementWallBackground("))
    }

    @Test
    fun redline2_homeGalleryHasStrictZeroTextBelowPhoto() {
        val gallerySrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()

        assertFalse("首页画廊严禁渲染 MuseumBrassPlaque", gallerySrc.contains("MuseumBrassPlaque("))
        assertFalse("首页画廊严禁渲染 DevelopingStarlightBadge", gallerySrc.contains("DevelopingStarlightBadge("))
        assertFalse("首页画廊严禁出现「上滑拍一张」文案", gallerySrc.contains("上滑拍一张"))
        assertFalse("首页画廊画框下方严禁悬挂孤立的 PhotoRarityMicroDot 浮游小圆点", gallerySrc.contains("PhotoRarityMicroDot("))
    }

    @Test
    fun redline3_dualFormCamerasEnforceZeroWhiteScreenFlash() {
        assertFalse(
            "CameraShutterCeremonyContract.ALLOW_WHITE_SCREEN_FLASH 必须恒为 false",
            CameraShutterCeremonyContract.ALLOW_WHITE_SCREEN_FLASH,
        )

        val shutterContractSrc = File("src/main/java/com/lifecamera/app/ui/camera/CameraShutterCeremonyContract.kt").readText()
        assertTrue(
            "快门仪式契约源码必须显式锁定 ALLOW_WHITE_SCREEN_FLASH = false",
            shutterContractSrc.contains("const val ALLOW_WHITE_SCREEN_FLASH: Boolean = false"),
        )
    }

    @Test
    fun redline4_pixelNeedleFunnelEnforcesInnerApertureHardwareClipAndZero35mmFilmStrip() {
        val frameSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumArtworkFrame.kt").readText()
        val dissolveSrc = PhotoDissolveRebuildShader.SOURCE

        assertTrue("画框内窗必须启用 clipToBounds", frameSrc.contains(".clipToBounds()"))
        assertTrue("画框内窗必须使用圆角内窗孔径裁切", frameSrc.contains(".clip(innerApertureShape)"))
        assertTrue(
            "照片显影图层必须使用 graphicsLayer 硬件裁切（clip = true + RectangleShape）",
            frameSrc.contains("clip = true") && frameSrc.contains("shape = RectangleShape"),
        )
        assertFalse("像素针漏斗显影着色器严禁残留 35mm 胶片齿孔/胶片带逻辑", dissolveSrc.contains("sprocket", ignoreCase = true))
        assertFalse("像素针漏斗显影着色器严禁残留 filmStrip 逻辑", dissolveSrc.contains("filmStrip", ignoreCase = true))
        assertFalse("画框源码严禁残留 35mm 胶片带渲染组件", frameSrc.contains("FilmStripOverlay"))
    }

    @Test
    fun redline5_fullRepoEnforcesZeroFadeZeroSettingsAndAgslProductionStandards() {
        val allMainKtFiles = mainJavaRoot
            .walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .toList()
        assertTrue("应扫描到有效 Kotlin 主源码文件", allMainKtFiles.isNotEmpty())

        // 5A. 全仓零设置页（文件名与 Composable 入口审计）
        val settingsFiles = allMainKtFiles.filter { file ->
            file.name.contains("Settings", ignoreCase = true)
        }
        assertTrue("全仓严禁存在任何设置页源码文件: $settingsFiles", settingsFiles.isEmpty())

        // 5B. 全仓零 fadeIn / fadeOut / Crossfade 动画调用
        val fadeViolations = mutableListOf<String>()
        val forbiddenFadeRegex = Regex("""\b(fadeIn|fadeOut|Crossfade)\s*\(""")
        for (file in allMainKtFiles) {
            val codeWithoutComments = stripComments(file.readText())
            if (forbiddenFadeRegex.containsMatchIn(codeWithoutComments)) {
                fadeViolations.add(file.path)
            }
        }
        assertTrue("全仓严禁使用 fadeIn/fadeOut/Crossfade: $fadeViolations", fadeViolations.isEmpty())

        // 5C. 全部 AGSL 着色器严守：零 dFdx/dFdy/fwidth、严格 Premultiplied Alpha、标准 0.018 TPDF 防色带抖动
        val shaderFiles = shadersRoot
            .listFiles { file -> file.isFile && file.extension == "kt" && file.name != "AgslRuntimeGuard.kt" }
            ?.sortedBy { it.name }
            .orEmpty()
        assertTrue("应扫描到全部 AGSL 着色器文件", shaderFiles.size >= 15)

        val agslDerivativeRegex = Regex("""\b(dFdx|dFdy|fwidth)\b""")
        val tripleQuoteRegex = Regex("\"\"\"([\\s\\S]*?)\"\"\"")

        for (shaderFile in shaderFiles) {
            val rawText = shaderFile.readText()
            val shaderBlocks = tripleQuoteRegex.findAll(rawText).map { it.groupValues[1] }.toList()
            assertTrue("着色器文件应包含 AGSL 源码块: ${shaderFile.name}", shaderBlocks.isNotEmpty())

            for (block in shaderBlocks) {
                val agslCodeOnly = stripComments(block)
                assertFalse(
                    "AGSL 着色器严禁使用 dFdx/dFdy/fwidth: ${shaderFile.name}",
                    agslDerivativeRegex.containsMatchIn(agslCodeOnly),
                )
            }

            val combinedBlocks = shaderBlocks.joinToString("\n")
            assertTrue(
                "AGSL 着色器必须输出 Premultiplied Alpha: ${shaderFile.name}",
                combinedBlocks.contains("premul", ignoreCase = true),
            )
            assertTrue(
                "AGSL 着色器必须包含 0.018 TPDF OLED 防色带抖动: ${shaderFile.name}",
                combinedBlocks.contains("0.018"),
            )
        }
    }

    @Test
    fun redline6_brandRenamedToWuyinCameraAndHomeGalleryMainPathIsZeroText() {
        // 1. strings.xml 中 app_name 严格为「像诉」
        val stringsXml = File("src/main/res/values/strings.xml").readText()
        assertTrue(
            "strings.xml 中 app_name 必须为「像诉」",
            stringsXml.contains("""<string name="app_name">像诉</string>"""),
        )

        // 2. 全仓主源码及资源中零残留旧称「人生相机」
        val legacyBrand = "人生" + "相机"
        val mainRoot = File("src/main")
        val legacyViolations = mainRoot
            .walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }
            .filter { it.readText().contains(legacyBrand) }
            .map { it.path }
            .toList()
        assertTrue(
            "app/src/main 主源码与资源中严禁残留旧品牌名「$legacyBrand」: $legacyViolations",
            legacyViolations.isEmpty(),
        )

        // 3. 首页画廊主渲染路径（含 Header、有图展墙、空态展墙、顶部拉手与底部）彻底零 Text( 渲染调用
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
            val codeOnly = stripComments(fnBody)
            assertFalse(
                "首页主渲染路径 $fnSignature 严禁调用 Text(...) 渲染可见文字",
                textCallRegex.containsMatchIn(codeOnly),
            )
        }

        // 4. 确认保留非文字几何元素与中文 TalkBack 无障碍朗读，且首页单卡下方不再悬挂孤立微光点
        assertFalse("首页画廊单卡下方严禁悬挂孤立的 PhotoRarityMicroDot", gallerySrc.contains("PhotoRarityMicroDot("))
        assertTrue("首页画廊必须保留多图动态滑动窗呼吸微点", gallerySrc.contains("MuseumBrassDotPagination("))
        assertTrue("首页画廊必须保留纯几何手势微横杠", gallerySrc.contains("DarkroomFilmRailHandleVisual("))
        assertTrue("首页画廊必须保留空态几何挂画框", gallerySrc.contains("MuseumEmptyGalleryWallStage("))
        assertTrue("首页画廊必须保留「像诉」无障碍朗读语义", gallerySrc.contains("像诉"))
        assertTrue("首页画廊必须保留顶部/空态/底部 semantics 无障碍描述", gallerySrc.contains("contentDescription ="))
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
