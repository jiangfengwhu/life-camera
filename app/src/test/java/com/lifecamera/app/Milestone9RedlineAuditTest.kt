package com.lifecamera.app

import com.lifecamera.app.ui.camera.CameraLifecycleAndDismissPhysicsContract
import com.lifecamera.app.ui.camera.CameraShutterCeremonyContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 里程碑 9（第 90/100 轮）全仓 10 大产品与工程红线零死角静态守卫审计测试：
 * 1. 品牌红线：官方中文名「无印相机」，`app/src/main` 内零旧品牌名残留；
 * 2. 首页纯净化红线：首页画廊 100% 零 UI 可见文字（零顶部应用名/焦段副标、零画框下文字、零空态可见文案）；
 * 3. Pico 红线：零 `PICO · 35MM` 字符串残留；
 * 4. 展墙与投影红线：零星空顶残留、预烘焙 `MicroCementWallTextureCache` 存在、画框物理投影保持无裁切中性暖炭黑单向顶光；
 * 5. Pro 相机红线：画幅按钮防重叠契约存在、Pro 下拉关闭唯一目标 `CLOSE_TO_GALLERY`、CameraX `320ms` 延迟释放与 `ON_PAUSE`/`ON_STOP` 瞬时强释守卫存在；
 * 6. iOS Paper 手账红线：全屏手账详情页 + 5 支画具 + 贝塞尔笔锋 + OKLab 色票 + 贴纸/便签 + 双指 Rewind + 高清导出 + 首页 3D 画框内无损叠层 + 原子自动保存契约全部到位，且详情页零旧版杂志排版残留；
 * 7. 动效红线：严禁 `fadeIn`/`fadeOut`/`Crossfade`（注释除外）；
 * 8. AGSL 红线：所有 `.kt` 中 AGSL 着色器严禁使用 `dFdx`/`dFdy`/`fwidth`；
 * 9. R8 / ProGuard 规则存在且完整；
 * 10. 零设置页面入口、零内置示例样张、零白屏快门闪光。
 */
class Milestone9RedlineAuditTest {

    private val mainRoot = File("src/main")
    private val mainJavaRoot = File("src/main/java")

    @Test
    fun redline01_brandIsWuyinCameraWithZeroLegacyNameResidual() {
        val stringsXml = File("src/main/res/values/strings.xml").readText()
        assertTrue(
            "strings.xml 中 app_name 必须为「无印相机」",
            stringsXml.contains("""<string name="app_name">无印相机</string>"""),
        )

        val legacyBrand = "人生" + "相机"
        val violations = mainRoot
            .walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "xml" || it.extension == "json") }
            .filter { it.readText().contains(legacyBrand) }
            .map { it.path }
            .toList()
        assertTrue("app/src/main 中严禁残留旧品牌名「$legacyBrand」: $violations", violations.isEmpty())
    }

    @Test
    fun redline02_homeGalleryHasStrictZeroVisibleUiText() {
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
        assertFalse("首页画廊严禁渲染 MuseumBrassPlaque", gallerySrc.contains("MuseumBrassPlaque("))
        assertFalse("首页画廊严禁渲染 DevelopingStarlightBadge", gallerySrc.contains("DevelopingStarlightBadge("))
        assertFalse("首页画廊严禁出现空态可见文案「上滑拍一张」", gallerySrc.contains("上滑拍一张"))
    }

    @Test
    fun redline03_zeroPico35mmNameplateResidual() {
        val forbiddenNameplate = "PICO · 35MM"
        val violations = mainRoot
            .walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }
            .filter { it.readText().contains(forbiddenNameplate, ignoreCase = true) }
            .map { it.path }
            .toList()
        assertTrue("app/src/main 严禁残留 $forbiddenNameplate 铭牌字符串: $violations", violations.isEmpty())
    }

    @Test
    fun redline04_microCementWallPrebakedAndUnclippedPhysicalFrameShadow() {
        val gallerySrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        val detailSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").readText()
        val textureCacheFile = File("src/main/java/com/lifecamera/app/ui/museum/MicroCementWallTextureCache.kt")
        val shadowContractFile = File("src/main/java/com/lifecamera/app/ui/museum/MuseumFramePhysicalShadowContract.kt")

        assertFalse("首页画廊严禁残留 starlightHeadlinerBackground", gallerySrc.contains("starlightHeadlinerBackground"))
        assertFalse("展品详情页严禁残留 starlightHeadlinerBackground", detailSrc.contains("starlightHeadlinerBackground"))
        assertTrue("首页画廊必须挂载微水泥展墙", gallerySrc.contains(".museumMicroCementWallBackground("))
        assertTrue("展品详情页必须挂载微水泥展墙", detailSrc.contains(".museumMicroCementWallBackground("))
        assertTrue("预烘焙 MicroCementWallTextureCache 必须存在", textureCacheFile.isFile)
        assertTrue("画框物理投影契约 MuseumFramePhysicalShadowContract 必须存在", shadowContractFile.isFile)

        val shadowSrc = shadowContractFile.readText()
        assertTrue("画框物理投影必须提供画布外扩留白防裁切", shadowSrc.contains("canvasPadBottomDp"))
        assertTrue("画框物理投影必须提供单向顶光本影向下偏移", shadowSrc.contains("umbraOffsetYDp"))
    }

    @Test
    fun redline05_proCameraAspectGuardDismissTargetAndCameraXDelayedRelease() {
        val aspectFile = File("src/main/java/com/lifecamera/app/ui/camera/CameraAspectRatioContract.kt")
        val lifecycleFile = File("src/main/java/com/lifecamera/app/ui/camera/CameraLifecycleAndDismissPhysicsContract.kt")
        val hostFile = File("src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt")
        val sessionFile = File("src/main/java/com/lifecamera/app/ui/camera/CameraHardwareSession.kt")

        assertTrue("画幅按钮防重叠契约 CameraAspectRatioContract 必须存在", aspectFile.isFile)
        assertTrue("相机生命周期与退场契约 CameraLifecycleAndDismissPhysicsContract 必须存在", lifecycleFile.isFile)
        assertEquals(
            "CameraX 延迟释放缓冲窗必须锁定为 320ms",
            320L,
            CameraLifecycleAndDismissPhysicsContract.DEFAULT_RELEASE_GRACE_WINDOW_MS,
        )

        val lifecycleSrc = lifecycleFile.readText()
        val hostSrc = hostFile.readText()
        val sessionSrc = sessionFile.readText()

        assertTrue("Pro 下拉关闭必须存在唯一目标 CLOSE_TO_GALLERY", lifecycleSrc.contains("CLOSE_TO_GALLERY"))
        assertTrue("DualFormCameraHost 必须接入 CLOSE_TO_GALLERY", hostSrc.contains("CLOSE_TO_GALLERY"))
        assertTrue("DualFormCameraHost 必须监听 ON_PAUSE 触发瞬时强释", hostSrc.contains("Lifecycle.Event.ON_PAUSE"))
        assertTrue("DualFormCameraHost 必须监听 ON_STOP 触发瞬时强释", hostSrc.contains("Lifecycle.Event.ON_STOP"))
        assertTrue("CameraHardwareSession 必须提供 forceImmediateRelease 强释守卫", sessionSrc.contains("fun forceImmediateRelease("))
    }

    @Test
    fun redline06_iosPaperJournalCompleteAndZeroLegacyMagazineResidual() {
        val requiredJournalFiles = listOf(
            "src/main/java/com/lifecamera/app/ui/journal/PaperJournalContract.kt",
            "src/main/java/com/lifecamera/app/ui/journal/PaperBrushPhysicsAndPaletteContract.kt",
            "src/main/java/com/lifecamera/app/ui/journal/PaperJournalStickerAndExportContract.kt",
            "src/main/java/com/lifecamera/app/ui/journal/PaperJournalRewindAndTactileContract.kt",
            "src/main/java/com/lifecamera/app/ui/journal/PaperJournalResilienceAndAccessibilityContract.kt",
            "src/main/java/com/lifecamera/app/ui/journal/PaperJournalCanvasOverlay.kt",
            "src/main/java/com/lifecamera/app/ui/journal/PaperToolTray.kt",
            "src/main/java/com/lifecamera/app/ui/journal/PaperJournalExporter.kt",
            "src/main/java/com/lifecamera/app/data/PaperJournalStorage.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumFrameJournalPreviewContract.kt",
        )
        for (path in requiredJournalFiles) {
            assertTrue("iOS Paper 手账核心文件缺失: $path", File(path).isFile)
        }

        val contractSrc = File("src/main/java/com/lifecamera/app/ui/journal/PaperJournalContract.kt").readText()
        for (toolName in listOf("FOUNTAIN_PEN", "MARKER", "PENCIL", "WATERCOLOR", "ERASER")) {
            assertTrue("手账 5 支画具枚举缺失: $toolName", contractSrc.contains(toolName))
        }

        val detailSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").readText()
        assertTrue("详情页必须挂载全屏手绘画布 PaperJournalCanvasOverlay", detailSrc.contains("PaperJournalCanvasOverlay("))
        assertTrue("详情页必须挂载拟物画具托盘 PaperToolTray", detailSrc.contains("PaperToolTray("))
        assertTrue("详情页必须接入原子存储 PaperJournalStorage", detailSrc.contains("PaperJournalStorage."))

        // 详情页严禁残留旧版杂志排版
        assertFalse("详情页严禁残留 MuseumExhibitEditorial", detailSrc.contains("MuseumExhibitEditorial"))
        assertFalse("详情页严禁残留 EditorialRunningHead", detailSrc.contains("EditorialRunningHead("))
        assertFalse("详情页严禁残留 AsymmetricEditorialSpreadSection", detailSrc.contains("AsymmetricEditorialSpreadSection"))
        assertFalse("详情页严禁残留 EditorialColophon", detailSrc.contains("EditorialColophon"))
    }

    @Test
    fun redline07_zeroFadeAndZeroCrossfadeAcrossMainSource() {
        val allMainKtFiles = allMainKotlinFiles()
        val forbiddenFadeRegex = Regex("""\b(fadeIn|fadeOut|Crossfade)\s*\(""")
        val violations = allMainKtFiles
            .filter { forbiddenFadeRegex.containsMatchIn(stripComments(it.readText())) }
            .map { it.path }
        assertTrue("app/src/main 严禁使用 fadeIn/fadeOut/Crossfade: $violations", violations.isEmpty())
    }

    @Test
    fun redline08_zeroAgslScreenSpaceDerivativesAcrossAllKotlinFiles() {
        val allMainKtFiles = allMainKotlinFiles()
        val tripleQuoteRegex = Regex("\"\"\"([\\s\\S]*?)\"\"\"")
        val agslBlockIndicator = Regex("""\bhalf4\s+main\s*\(""")
        val forbiddenDerivativeRegex = Regex("""\b(dFdx|dFdy|fwidth)\b""")

        var scannedShaderBlockCount = 0
        val violations = mutableListOf<String>()
        for (file in allMainKtFiles) {
            val raw = file.readText()
            for (match in tripleQuoteRegex.findAll(raw)) {
                val block = match.groupValues[1]
                if (agslBlockIndicator.containsMatchIn(block)) {
                    scannedShaderBlockCount++
                    if (forbiddenDerivativeRegex.containsMatchIn(stripComments(block))) {
                        violations.add(file.path)
                    }
                }
            }
        }
        assertTrue("全仓应至少扫描到 15 个 AGSL 着色器代码块，实际=$scannedShaderBlockCount", scannedShaderBlockCount >= 15)
        assertTrue("所有 .kt 中 AGSL 着色器严禁使用 dFdx/dFdy/fwidth: $violations", violations.isEmpty())
    }

    @Test
    fun redline09_r8AndProguardRulesExistAndCoverCriticalSubsystems() {
        val proguardFile = File("proguard-rules.pro")
        val buildGradleFile = File("build.gradle.kts")
        assertTrue("app/proguard-rules.pro 必须存在", proguardFile.isFile)
        assertTrue("app/build.gradle.kts 必须存在", buildGradleFile.isFile)

        val proguardRules = proguardFile.readText()
        val gradleText = buildGradleFile.readText()

        assertTrue("Release 构建必须开启 R8 混淆 (isMinifyEnabled = true)", gradleText.contains("isMinifyEnabled = true"))
        assertTrue("ProGuard 规则必须覆盖 kotlinx.serialization", proguardRules.contains("kotlinx.serialization"))
        assertTrue("ProGuard 规则必须覆盖 CameraX", proguardRules.contains("androidx.camera"))
        assertTrue("ProGuard 规则必须覆盖 Rive JNI", proguardRules.contains("app.rive.runtime.kotlin"))
        assertTrue("ProGuard 规则必须覆盖 Coil ImageLoaderFactory", proguardRules.contains("coil.ImageLoaderFactory"))
        assertTrue("ProGuard 规则必须覆盖 PaperJournalDocument", proguardRules.contains("PaperJournalDocument"))
    }

    @Test
    fun redline10_zeroSettingsPageZeroBuiltInSamplePhotosAndZeroWhiteScreenShutterFlash() {
        val allMainKtFiles = allMainKotlinFiles()

        // 1. 零设置页面入口
        val settingsFiles = allMainKtFiles.filter { it.name.contains("Settings", ignoreCase = true) }
        assertTrue("全仓严禁存在设置页文件: $settingsFiles", settingsFiles.isEmpty())

        // 2. 零内置示例样张（assets/res 下严禁存在 sample/demo/placeholder 照片）
        val sampleAssetViolations = mainRoot
            .walkTopDown()
            .filter { it.isFile && it.extension.lowercase() in setOf("jpg", "jpeg", "webp", "png") }
            .filter { file ->
                val lower = file.name.lowercase()
                lower.contains("sample") || lower.contains("demo_photo") || lower.contains("placeholder_photo")
            }
            .map { it.path }
            .toList()
        assertTrue("全仓严禁内置示例样张图片: $sampleAssetViolations", sampleAssetViolations.isEmpty())

        // 3. 零白屏快门闪光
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

    private fun allMainKotlinFiles(): List<File> {
        val files = mainJavaRoot
            .walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .toList()
        assertTrue("应扫描到有效主源码文件", files.isNotEmpty())
        return files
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
