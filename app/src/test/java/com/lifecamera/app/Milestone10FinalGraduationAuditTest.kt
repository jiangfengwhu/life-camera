package com.lifecamera.app

import com.lifecamera.app.data.MediaStoreExifAndMigrationIntegrityContract
import com.lifecamera.app.data.PhotoExportContract
import com.lifecamera.app.ui.camera.CameraLifecycleAndDismissPhysicsContract
import com.lifecamera.app.ui.camera.CameraShutterCeremonyContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 里程碑 10（百轮收官终极全仓大审计测试）：
 *
 * 系统化校验「无印相机」全仓产品、视觉、动效、着色器、性能、无障碍、契约接线闭环与数据安全红线：
 * 1. **品牌与文案纯净红线**：`app/src/main` 正式品牌为「无印相机」（无 Logo），严禁「人生相机」残留，严禁用户可见文案泄露内部轮次编号（如 `/100`）；
 * 2. **视觉与交互纯净红线**：首页画廊 100% 零可见 UI 文字（仅保留无障碍语义）、零 `PICO · 35MM`、零星空顶（Starlight Headliner）残留、
 *    零旧版杂志详情页布局残留、零设置界面、零白屏快门闪光、零内置示例照片、Pro 下拉手势严格直退回画廊（`CLOSE_TO_GALLERY`）；
 * 3. **动效与 AGSL 安全红线**：`app/src/main/java` 全量严禁 `fadeIn(`、`fadeOut(`、`Crossfade(`；所有 AGSL 着色器严禁 `dFdx`/`dFdy`/`fwidth`；
 * 4. **第 91–99 轮 9 项核心契约闭环接线核验**：验证 9 项契约文件全部存在，且每个契约均在 `app/src/main/java` 生产代码中被实际调用（绝非死代码）；
 * 5. **核心导出与持久化防线复核**：验证 MediaStore 导出目录严格指向 `Pictures/无印相机`、`MicroCementWallTextureCache` 与
 *    `PaperJournalStorage` 均接入低内存/脏草稿保护、像素针显影严格裁切在画框内窗孔径内。
 */
class Milestone10FinalGraduationAuditTest {

    private val mainRoot = File("src/main")
    private val mainJavaRoot = File("src/main/java")

    @Test
    fun audit01_brandPurityAndZeroInternalRoundLeakInUserVisibleCopy() {
        val stringsXml = File("src/main/res/values/strings.xml").readText()
        assertTrue(
            "strings.xml 中 app_name 必须严格为「无印相机」",
            stringsXml.contains("""<string name="app_name">无印相机</string>"""),
        )

        // 1. 严禁旧品牌名残留
        val legacyBrand = "人生" + "相机"
        val brandViolations = mainRoot
            .walkTopDown()
            .filter { it.isFile && it.extension.lowercase() in setOf("kt", "xml", "json", "txt") }
            .filter { it.readText().contains(legacyBrand) }
            .map { it.path }
            .toList()
        assertTrue("app/src/main 严禁残留旧品牌名「$legacyBrand」: $brandViolations", brandViolations.isEmpty())

        // 2. 严禁用户可见文案泄露内部轮次编号（如 "/100"）
        val roundLeakPattern = Regex("""/\s*100\b""")
        val xmlRoundLeaks = File("src/main/res")
            .walkTopDown()
            .filter { it.isFile && it.extension.lowercase() == "xml" }
            .filter { roundLeakPattern.containsMatchIn(it.readText()) }
            .map { it.path }
            .toList()
        assertTrue("res 资源中严禁泄露内部轮次编号（如 /100）: $xmlRoundLeaks", xmlRoundLeaks.isEmpty())

        val ktRoundLeaks = allMainKotlinFiles()
            .filter { file ->
                val stripped = stripComments(file.readText())
                extractStringLiterals(stripped).any { literal ->
                    roundLeakPattern.containsMatchIn(literal)
                }
            }
            .map { it.path }
        assertTrue("app/src/main/java 用户可见字符串严禁泄露内部轮次编号（如 /100）: $ktRoundLeaks", ktRoundLeaks.isEmpty())
    }

    @Test
    fun audit02_visualAndInteractionPurityRedlines() {
        // 1. 首页画廊 100% 零可见 UI 文字（主渲染路径零 Text(...) 调用，仅保留无障碍语义）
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

        // 2. 零 PICO · 35MM 铭牌残留
        val picoNameplateViolations = mainRoot
            .walkTopDown()
            .filter { it.isFile && it.extension.lowercase() in setOf("kt", "xml") }
            .filter { it.readText().contains("PICO · 35MM", ignoreCase = true) }
            .map { it.path }
            .toList()
        assertTrue("app/src/main 严禁残留 PICO · 35MM 铭牌: $picoNameplateViolations", picoNameplateViolations.isEmpty())

        // 3. 首页与详情页零星空顶（Starlight Headliner）残留，且必须挂载微水泥展墙
        val detailSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").readText()
        assertFalse("首页画廊严禁调用 starlightHeadlinerBackground", gallerySrc.contains("starlightHeadlinerBackground"))
        assertFalse("展品详情页严禁调用 starlightHeadlinerBackground", detailSrc.contains("starlightHeadlinerBackground"))
        assertTrue("首页画廊必须挂载微水泥展墙", gallerySrc.contains(".museumMicroCementWallBackground("))
        assertTrue("展品详情页必须挂载微水泥展墙", detailSrc.contains(".museumMicroCementWallBackground("))

        // 4. 详情页零旧版杂志排版残留，完整接入全屏 PaperJournal 手账创作架构
        assertTrue("详情页必须挂载全屏手绘画布 PaperJournalCanvasOverlay", detailSrc.contains("PaperJournalCanvasOverlay("))
        assertTrue("详情页必须挂载拟物画具托盘 PaperToolTray", detailSrc.contains("PaperToolTray("))
        assertTrue("详情页必须接入原子存储 PaperJournalStorage", detailSrc.contains("PaperJournalStorage."))
        assertFalse("详情页严禁残留 MuseumExhibitEditorial", detailSrc.contains("MuseumExhibitEditorial"))
        assertFalse("详情页严禁残留 EditorialRunningHead", detailSrc.contains("EditorialRunningHead("))
        assertFalse("详情页严禁残留 AsymmetricEditorialSpreadSection", detailSrc.contains("AsymmetricEditorialSpreadSection"))
        assertFalse("详情页严禁残留 EditorialColophon", detailSrc.contains("EditorialColophon"))
        assertFalse("详情页严禁残留旧版大号衬线杂志标题 FontFamily.Serif", detailSrc.contains("FontFamily.Serif"))

        // 5. 全仓零设置界面
        val allMainKtFiles = allMainKotlinFiles()
        val settingsFiles = allMainKtFiles.filter { it.name.contains("Settings", ignoreCase = true) }
        assertTrue("全仓严禁存在设置界面文件: $settingsFiles", settingsFiles.isEmpty())

        // 6. 零白屏快门闪光
        assertFalse(
            "CameraShutterCeremonyContract.ALLOW_WHITE_SCREEN_FLASH 必须恒为 false",
            CameraShutterCeremonyContract.ALLOW_WHITE_SCREEN_FLASH,
        )

        // 7. 零内置示例照片
        val samplePhotoViolations = mainRoot
            .walkTopDown()
            .filter { it.isFile && it.extension.lowercase() in setOf("jpg", "jpeg", "webp", "png") }
            .filter { file ->
                val lower = file.name.lowercase()
                lower.contains("sample") || lower.contains("demo_photo") || lower.contains("placeholder_photo")
            }
            .map { it.path }
            .toList()
        assertTrue("全仓严禁内置示例样张图片: $samplePhotoViolations", samplePhotoViolations.isEmpty())

        // 8. Pro 下拉手势严格直退回画廊（CLOSE_TO_GALLERY）
        val lifecycleSrc = File("src/main/java/com/lifecamera/app/ui/camera/CameraLifecycleAndDismissPhysicsContract.kt").readText()
        val hostSrc = File("src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt").readText()
        assertEquals(
            "CameraX 延迟释放缓冲窗必须锁定为 320ms",
            320L,
            CameraLifecycleAndDismissPhysicsContract.DEFAULT_RELEASE_GRACE_WINDOW_MS,
        )
        assertTrue("Pro 下拉关闭契约必须定义 CLOSE_TO_GALLERY", lifecycleSrc.contains("CLOSE_TO_GALLERY"))
        assertTrue("DualFormCameraHost 必须接入 CLOSE_TO_GALLERY 直退画廊", hostSrc.contains("CLOSE_TO_GALLERY"))
    }

    @Test
    fun audit03_motionAndAgslSafetyRedlines() {
        val allMainKtFiles = allMainKotlinFiles()

        // 1. app/src/main/java 全量严禁 fadeIn( / fadeOut( / Crossfade(
        val forbiddenFadeRegex = Regex("""\b(fadeIn|fadeOut|Crossfade)\s*\(""")
        val fadeViolations = allMainKtFiles
            .filter { forbiddenFadeRegex.containsMatchIn(stripComments(it.readText())) }
            .map { it.path }
        assertTrue("app/src/main/java 全量严禁使用 fadeIn/fadeOut/Crossfade: $fadeViolations", fadeViolations.isEmpty())

        // 2. 所有 AGSL 着色器严禁 dFdx / dFdy / fwidth
        val tripleQuoteRegex = Regex("\"\"\"([\\s\\S]*?)\"\"\"")
        val agslBlockIndicator = Regex("""\bhalf4\s+main\s*\(""")
        val forbiddenDerivativeRegex = Regex("""\b(dFdx|dFdy|fwidth)\b""")

        var scannedShaderBlockCount = 0
        val derivativeViolations = mutableListOf<String>()
        for (file in allMainKtFiles) {
            val raw = file.readText()
            for (match in tripleQuoteRegex.findAll(raw)) {
                val block = match.groupValues[1]
                if (agslBlockIndicator.containsMatchIn(block)) {
                    scannedShaderBlockCount++
                    if (forbiddenDerivativeRegex.containsMatchIn(stripComments(block))) {
                        derivativeViolations.add(file.path)
                    }
                }
            }
        }
        assertTrue("全仓应至少扫描到 15 个 AGSL 着色器代码块，实际=$scannedShaderBlockCount", scannedShaderBlockCount >= 15)
        assertTrue("所有 AGSL 着色器严禁使用 dFdx/dFdy/fwidth: $derivativeViolations", derivativeViolations.isEmpty())
    }

    @Test
    fun audit04_rounds91To99ContractsExistAndAreWiredInProductionCode() {
        val allMainKtFiles = allMainKotlinFiles()
        val strippedSourceByPath = allMainKtFiles.associate { file ->
            file.canonicalPath to stripComments(file.readText())
        }

        // 第 91–99 轮 9 项核心契约及其在生产代码中必须存在的实际调用符号
        val requiredContracts = listOf(
            "GalleryAmbientOpticsCohesionContract" to listOf(
                "GalleryAmbientOpticsCohesionContract",
            ),
            "PaperCanvasTouchLatencyAndRenderBudgetContract" to listOf(
                "PaperCanvasRenderBudgetSpec",
                "resolvePaperCanvasRenderBudget",
                "computePredictedStrokeTip",
            ),
            "PixelNeedleDevelopChoreographyContract" to listOf(
                "PixelNeedleDevelopChoreographyContract",
            ),
            "ProFilmLutToneMappingAndExposureGuardContract" to listOf(
                "ProFilmLutToneMappingAndExposureGuardContract",
            ),
            "DualCameraSeamlessHandoffAndCompositeContract" to listOf(
                "DualCameraSeamlessHandoffAndCompositeContract",
            ),
            "AppColdStartAndMemoryPressureContract" to listOf(
                "AppColdStartAndMemoryPressureContract",
            ),
            "AppWideAccessibilityAndGestureSemanticsContract" to listOf(
                "AppAccessibilityLabelSpec",
                "ReducedMotionAdaptationSpec",
            ),
            "UnifiedTactileAndAcousticChoreographyContract" to listOf(
                "UnifiedTactileAndAcousticChoreographyContract",
            ),
            "MediaStoreExifAndMigrationIntegrityContract" to listOf(
                "MediaStoreExifAndMigrationIntegrityContract",
            ),
        )

        for ((contractName, expectedSymbols) in requiredContracts) {
            val contractFile = allMainKtFiles.firstOrNull { it.nameWithoutExtension == contractName }
            assertTrue("第 91–99 轮核心契约文件缺失: $contractName.kt", contractFile != null && contractFile.isFile)
            val contractCanonicalPath = contractFile!!.canonicalPath

            val callers = allMainKtFiles
                .filter { it.canonicalPath != contractCanonicalPath }
                .filter { other ->
                    val stripped = strippedSourceByPath.getValue(other.canonicalPath)
                    expectedSymbols.any { sym -> Regex("""\b${Regex.escape(sym)}\b""").containsMatchIn(stripped) }
                }
                .map { it.path }

            assertTrue(
                "核心契约 $contractName 必须在 app/src/main/java 生产代码中被实际调用（绝非死代码），预期符号=$expectedSymbols",
                callers.isNotEmpty(),
            )
        }
    }

    @Test
    fun audit05_exportPersistenceLowMemoryGuardsAndPixelNeedleApertureClipping() {
        // 1. MediaStore 导出目录严格锁定 Pictures/无印相机
        assertEquals(
            "PhotoExportContract.ExportRelativePath 必须严格为 Pictures/无印相机",
            "Pictures/无印相机",
            PhotoExportContract.ExportRelativePath,
        )
        assertEquals(
            "MediaStoreExifAndMigrationIntegrityContract.CANONICAL_RELATIVE_PATH 必须严格为 Pictures/无印相机",
            "Pictures/无印相机",
            MediaStoreExifAndMigrationIntegrityContract.CANONICAL_RELATIVE_PATH,
        )

        val photoStorageSrc = stripComments(File("src/main/java/com/lifecamera/app/data/PhotoStorage.kt").readText())
        val journalExporterSrc = stripComments(File("src/main/java/com/lifecamera/app/ui/journal/PaperJournalExporter.kt").readText())
        assertTrue(
            "PhotoStorage 必须通过规范导出描述符写入 MediaStore RELATIVE_PATH",
            photoStorageSrc.contains("MediaStore.Images.Media.RELATIVE_PATH") &&
                photoStorageSrc.contains("MediaStoreExifAndMigrationIntegrityContract"),
        )
        assertTrue(
            "PaperJournalExporter 必须通过规范导出描述符写入 MediaStore RELATIVE_PATH",
            journalExporterSrc.contains("MediaStore.Images.Media.RELATIVE_PATH") &&
                journalExporterSrc.contains("MediaStoreExifAndMigrationIntegrityContract"),
        )

        // 2. MicroCementWallTextureCache 与 PaperJournalStorage 均接入低内存/脏草稿保护
        val appSrc = stripComments(File("src/main/java/com/lifecamera/app/LifeCameraApplication.kt").readText())
        val journalStorageSrc = stripComments(File("src/main/java/com/lifecamera/app/data/PaperJournalStorage.kt").readText())

        assertTrue(
            "LifeCameraApplication 必须在低内存回调中联动清理 MicroCementWallTextureCache",
            appSrc.contains("onTrimMemory") &&
                appSrc.contains("onLowMemory") &&
                appSrc.contains("MicroCementWallTextureCache.clear()"),
        )
        assertTrue(
            "LifeCameraApplication 必须在低内存回调中联动 PaperJournalStorage 脏草稿保护与裁剪",
            appSrc.contains("PaperJournalStorage.hasDirtyDrafts()") &&
                appSrc.contains("PaperJournalStorage.trimMemoryCache("),
        )
        assertTrue(
            "PaperJournalStorage 必须维护 dirtyDraftKeys 与 markDraftDirty/markDraftClean/trimMemoryCache 保护",
            journalStorageSrc.contains("dirtyDraftKeys") &&
                journalStorageSrc.contains("fun markDraftDirty(") &&
                journalStorageSrc.contains("fun markDraftClean(") &&
                journalStorageSrc.contains("fun trimMemoryCache("),
        )

        // 3. 像素针显影严格裁切在画框内窗孔径内
        val frameSrc = stripComments(File("src/main/java/com/lifecamera/app/ui/museum/MuseumArtworkFrame.kt").readText())
        assertTrue(
            "MuseumArtworkFrame 必须将像素针显影严格裁切在画框内窗孔径内（clipToBounds + clip(innerApertureShape) + clip = true）",
            frameSrc.contains(".clipToBounds()") &&
                frameSrc.contains(".clip(innerApertureShape)") &&
                frameSrc.contains("clip = true") &&
                frameSrc.contains("PixelNeedleDevelopChoreographyContract"),
        )
    }

    private fun allMainKotlinFiles(): List<File> {
        val files = mainJavaRoot
            .walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .sortedBy { it.path }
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

    private fun extractStringLiterals(source: String): List<String> {
        val literals = mutableListOf<String>()
        var i = 0
        val n = source.length
        while (i < n) {
            if (source[i] == '"') {
                if (i + 2 < n && source[i + 1] == '"' && source[i + 2] == '"') {
                    val start = i + 3
                    val end = source.indexOf("\"\"\"", start)
                    if (end >= 0) {
                        literals.add(source.substring(start, end))
                        i = end + 3
                    } else {
                        break
                    }
                } else {
                    val start = i + 1
                    var j = start
                    while (j < n) {
                        val c = source[j]
                        if (c == '\\') {
                            j += 2
                        } else if (c == '"') {
                            literals.add(source.substring(start, j))
                            j++
                            break
                        } else {
                            j++
                        }
                    }
                    i = j
                }
            } else {
                i++
            }
        }
        return literals
    }

    private fun stripComments(source: String): String {
        val withoutBlockComments = source.replace(Regex("/\\*[\\s\\S]*?\\*/"), "")
        return withoutBlockComments.replace(Regex("//[^\\n]*"), "")
    }
}
