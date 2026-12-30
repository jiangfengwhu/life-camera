package com.lifecamera.app.ui.detail

import com.lifecamera.app.data.PhotoExifSnapshot
import com.lifecamera.app.ui.museum.ExhibitFrameHarmonyContract
import com.lifecamera.app.ui.museum.MuseumFrameStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.TimeZone
import kotlin.math.abs

/**
 * 第 66 轮出版级画册装裱明信片分享引擎（[EditorialShareCardContract]）单元测试与全仓红线审计。
 */
class EditorialShareCardContractTest {

    @Test
    fun layoutComputesAccurateNestedGeometryAcrossStandardAspectRatios() {
        val cases = listOf(
            Triple(1080, 1080, 1.0f),        // 1:1
            Triple(3000, 4000, 0.75f),       // 3:4
            Triple(4000, 3000, 4f / 3f),     // 4:3
            Triple(3840, 2160, 1.50f),       // 16:9 -> 安全钳位至 1.50f
            Triple(1080, 2400, 0.66f),       // 超长竖图 -> 安全钳位至 0.66f
        )

        for (style in MuseumFrameStyle.entries) {
            for ((w, h, expectedAspect) in cases) {
                val layout = EditorialShareCardContract.computeEditorialShareCardLayout(
                    naturalWidthPx = w,
                    naturalHeightPx = h,
                    frameStyle = style,
                    hasTitle = true,
                )

                assertEquals(
                    "宽高比应准确钳位 (${w}x$h, $style)",
                    expectedAspect,
                    layout.clampedAspectRatio,
                    0.005f,
                )
                assertTrue(
                    "总像素必须严格守卫 <= 4_500_000 px (${layout.totalPixels})",
                    layout.totalPixels <= EditorialShareCardContract.MAX_TOTAL_PIXELS,
                )

                val canvasRect = ShareCardRect(
                    0f,
                    0f,
                    layout.canvasWidthPx.toFloat(),
                    layout.canvasHeightPx.toFloat(),
                )
                assertTrue("外框必须严格在画布内", canvasRect.contains(layout.outerFrameRect))
                assertTrue("内衬线必须严格在外框内", layout.outerFrameRect.contains(layout.innerFilletRect))
                assertTrue("无酸卡纸必须严格在内衬线内", layout.innerFilletRect.contains(layout.matBoardRect))
                assertTrue("45°斜切窗必须严格在卡纸内", layout.matBoardRect.contains(layout.bevelRect))
                assertTrue("照片内窗必须严格在斜切窗内", layout.bevelRect.contains(layout.photoWindowRect))

                val actualWindowAspect = layout.photoWindowRect.width / layout.photoWindowRect.height
                assertEquals(
                    "照片内窗宽高比应与钳位后比例严格等比对齐 (${w}x$h)",
                    layout.clampedAspectRatio,
                    actualWindowAspect,
                    0.01f,
                )

                assertTrue("标题区应位于外框下方无重叠", layout.titleAreaRect.top > layout.outerFrameRect.bottom)
                assertTrue("分割线应位于标题区与 Colophon 之间", layout.hairlineRuleY >= layout.titleAreaRect.bottom && layout.hairlineRuleY <= layout.colophonAreaRect.top)
                assertTrue("Colophon 区必须完整落于画布底边距之上", layout.colophonAreaRect.bottom < layout.canvasHeightPx)
            }
        }
    }

    @Test
    fun layoutDefendsAgainstZeroNegativeNaNAndInfinityDimensions() {
        val invalidPixelPairs = listOf(
            0 to 0,
            0 to 1200,
            1200 to 0,
            -800 to 600,
            800 to -600,
            -100 to -100,
        )
        for ((w, h) in invalidPixelPairs) {
            val layout = EditorialShareCardContract.computeEditorialShareCardLayout(
                naturalWidthPx = w,
                naturalHeightPx = h,
            )
            assertEquals(
                "异常像素尺寸应安全回退至默认 3:4 比例 (${w}x$h)",
                EditorialShareCardContract.DEFAULT_PHOTO_ASPECT,
                layout.clampedAspectRatio,
                0.001f,
            )
            assertTrue("异常输入仍应产出有效画布", layout.canvasWidthPx >= 640 && layout.canvasHeightPx >= 640)
            assertTrue("异常输入不得越过 OOM 总像素上限", layout.totalPixels <= EditorialShareCardContract.MAX_TOTAL_PIXELS)
            assertTrue("照片内窗必须有效", layout.photoWindowRect.isValid)
        }

        val invalidFloats = listOf(
            0f,
            -1.5f,
            Float.NaN,
            Float.POSITIVE_INFINITY,
            Float.NEGATIVE_INFINITY,
        )
        for (rawAspect in invalidFloats) {
            val layout = EditorialShareCardContract.computeEditorialShareCardLayoutForAspect(
                rawAspectRatio = rawAspect,
                hasTitle = false,
            )
            assertEquals(
                "异常浮点宽高比应安全回退 ($rawAspect)",
                EditorialShareCardContract.DEFAULT_PHOTO_ASPECT,
                layout.clampedAspectRatio,
                0.001f,
            )
            assertTrue(layout.totalPixels <= EditorialShareCardContract.MAX_TOTAL_PIXELS)
        }

        // 无标题时画布高度应比有标题更紧凑，自动留白不浪费空间
        val withTitle = EditorialShareCardContract.computeEditorialShareCardLayout(1200, 1600, hasTitle = true)
        val withoutTitle = EditorialShareCardContract.computeEditorialShareCardLayout(1200, 1600, hasTitle = false)
        assertTrue("无标题明信片高度应更紧凑", withoutTitle.canvasHeightPx < withTitle.canvasHeightPx)
    }

    @Test
    fun layoutEnforcesTotalPixelOomBudgetGuardEvenForExtremeRequests() {
        val extremeRequests = listOf(
            Triple(1000, 3000, 1600),
            Triple(1000, 3000, 2400),
            Triple(1000, 1000, 2400),
            Triple(3000, 1000, 2400),
            Triple(1000, 3000, 9999),
        )
        for ((w, h, reqCanvasW) in extremeRequests) {
            val layout = EditorialShareCardContract.computeEditorialShareCardLayout(
                naturalWidthPx = w,
                naturalHeightPx = h,
                targetCanvasWidthPx = reqCanvasW,
            )
            assertTrue(
                "总像素必须严格 <= 4_500_000 px (got ${layout.totalPixels} for reqW=$reqCanvasW)",
                layout.totalPixels <= EditorialShareCardContract.MAX_TOTAL_PIXELS,
            )
            assertTrue("防 OOM 缩放后外框仍严格位于画布内", layout.outerFrameRect.right <= layout.canvasWidthPx + 0.5f)
            assertTrue("防 OOM 缩放后 Colophon 仍严格位于画布内", layout.colophonAreaRect.bottom <= layout.canvasHeightPx + 0.5f)
        }
    }

    @Test
    fun computeInSampleSizeReturnsPowerOfTwoAndGuardsZero() {
        assertEquals(1, EditorialShareCardContract.computeInSampleSize(0, 0, 1000, 1000))
        assertEquals(1, EditorialShareCardContract.computeInSampleSize(1200, 1600, 1200, 1600))
        assertEquals(2, EditorialShareCardContract.computeInSampleSize(4000, 3000, 1200, 900))
        assertEquals(4, EditorialShareCardContract.computeInSampleSize(8000, 6000, 1200, 900))
        assertEquals(8, EditorialShareCardContract.computeInSampleSize(8000, 6000, 1000, 750))
    }

    @Test
    fun formatShareCardColophonSanitizesTinyFocalLengthDirtyTokensAndOrphanDots() {
        val utc = TimeZone.getTimeZone("UTC")
        // 1. 完整有效 EXIF：输出标准 Leica/Halide 风格单行印记
        val fullSnapshot = PhotoExifSnapshot(
            focalLengthMm = "35mm",
            aperture = "f/2.0",
            shutterSpeed = "1/125s",
            iso = "ISO 100",
            captureDateTime = "2026.12.30 18:30",
        )
        val fullColophon = EditorialShareCardContract.formatShareCardColophon(
            timestampMillis = 1_798_588_800_000L,
            exifSnapshot = fullSnapshot,
            timeZone = utc,
        )
        assertEquals("2026.12.30 · 35MM · f/2.0 · 1/125s · ISO 100", fullColophon)

        // 2. 过滤 < 8mm 异常焦段（1mm / 4.2mm / 7.9mm）与 NaN / 0×0 脏字段，绝无悬孤中点 ·
        val dirtySnapshots = listOf(
            PhotoExifSnapshot(
                focalLengthMm = "1mm",
                aperture = "f/2.0",
                shutterSpeed = "NaN",
                iso = "0×0",
                captureDateTime = "2026.12.30 09:00",
            ),
            PhotoExifSnapshot(
                focalLengthMm = "4.2mm",
                aperture = " · ",
                shutterSpeed = "1/250s",
                iso = "ISO 400",
                captureDateTime = "2026.12.30",
            ),
            PhotoExifSnapshot(
                focalLengthMm = "7.9mm",
                aperture = null,
                shutterSpeed = null,
                iso = null,
                captureDateTime = "2026.12.30",
            ),
        )
        val expectedCleaned = listOf(
            "2026.12.30 · f/2.0",
            "2026.12.30 · 1/250s · ISO 400",
            "2026.12.30",
        )
        dirtySnapshots.zip(expectedCleaned).forEach { (snap, expected) ->
            val actual = EditorialShareCardContract.formatShareCardColophon(
                timestampMillis = 1_798_588_800_000L,
                exifSnapshot = snap,
                timeZone = utc,
            )
            assertEquals(expected, actual)
            assertFalse("不得出现首部悬孤中点: $actual", actual.startsWith("·"))
            assertFalse("不得出现尾部悬孤中点: $actual", actual.endsWith("·"))
            assertFalse("不得出现连续中点: $actual", actual.contains("· ·"))
            assertFalse("不得包含 0×0: $actual", actual.contains("0×0"))
            assertFalse("不得包含 NaN: $actual", actual.contains("NaN"))
        }

        // 3. EXIF 全空时优雅降级为纯日期
        val minimal = EditorialShareCardContract.formatShareCardColophon(
            timestampMillis = 1_798_588_800_000L,
            exifSnapshot = null,
            timeZone = utc,
        )
        assertTrue("无 EXIF 时应优雅降级为 YYYY.MM.DD: $minimal", minimal.matches(Regex("\\d{4}\\.\\d{2}\\.\\d{2}")))
    }

    @Test
    fun sanitizeShareCardTitleLeavesBlankEmptyAndStripsForbiddenCopy() {
        assertEquals("", EditorialShareCardContract.sanitizeShareCardTitle(null))
        assertEquals("", EditorialShareCardContract.sanitizeShareCardTitle("   \n\t  "))
        assertEquals("海边黄昏", EditorialShareCardContract.sanitizeShareCardTitle("  海边黄昏  "))

        val filteredScore = EditorialShareCardContract.sanitizeShareCardTitle("晨光 95/100")
        assertFalse("标题严禁残留 /100", filteredScore.contains("/100"))
        assertEquals("晨光 95", filteredScore)

        val filteredFirst = EditorialShareCardContract.sanitizeShareCardTitle("第一次看见极光")
        assertFalse("标题严禁残留禁用词", filteredFirst.contains("第一次"))
        assertEquals("看见极光", filteredFirst)

        val filteredOnlyForbidden = EditorialShareCardContract.sanitizeShareCardTitle("初次 首次 /100")
        assertEquals("全禁用词标题应清空留白", "", filteredOnlyForbidden)
    }

    @Test
    fun resolveShareCardPaletteMapsAllThreeFrameMaterialsAndLinksHarmonyContract() {
        val warmSunsetArgb = 0xFFD97236.toInt()
        val coolNightArgb = 0xFF28558A.toInt()

        val walnut = EditorialShareCardContract.resolveShareCardPalette(
            frameStyle = MuseumFrameStyle.WALNUT,
            photoDominantArgb = warmSunsetArgb,
        )
        val ebony = EditorialShareCardContract.resolveShareCardPalette(
            frameStyle = MuseumFrameStyle.MATTE_EBONY,
            photoDominantArgb = coolNightArgb,
        )
        val bronze = EditorialShareCardContract.resolveShareCardPalette(
            frameStyle = MuseumFrameStyle.BRUSHED_BRONZE,
            photoDominantArgb = null,
        )

        val allPalettes = listOf(walnut, ebony, bronze)
        assertEquals("黑胡桃木", walnut.materialLabel)
        assertEquals("阳极黑曜石", ebony.materialLabel)
        assertEquals("拉丝青铜", bronze.materialLabel)

        // 三种材质外框主色应互不相同
        assertNotEquals(walnut.frameOuterArgb, ebony.frameOuterArgb)
        assertNotEquals(ebony.frameOuterArgb, bronze.frameOuterArgb)
        assertNotEquals(walnut.frameOuterArgb, bronze.frameOuterArgb)

        // 联动 ExhibitFrameHarmonyContract：暖调与冷调照片应产出不同微色温无酸卡纸
        val expectedWarmMat = ExhibitFrameHarmonyContract.computeArchivalMatTint(warmSunsetArgb).matSurfaceArgb
        val expectedCoolMat = ExhibitFrameHarmonyContract.computeArchivalMatTint(coolNightArgb).matSurfaceArgb
        assertEquals(expectedWarmMat, walnut.matSurfaceArgb)
        assertEquals(expectedCoolMat, ebony.matSurfaceArgb)
        assertNotEquals(walnut.matSurfaceArgb, ebony.matSurfaceArgb)

        for (palette in allPalettes) {
            assertEquals(
                "展厅底纸必须锁定纯黑曜石 #010102",
                ExhibitFrameHarmonyContract.OLED_GALLERY_BG_ARGB,
                palette.galleryBackgroundArgb,
            )
            assertTrue(
                "无酸卡纸相对 #010102 必须满足高对比度 (${palette.matOledContrastRatio})",
                palette.matOledContrastRatio >= ExhibitFrameHarmonyContract.MIN_MAT_OLED_CONTRAST_RATIO,
            )
            assertTrue(
                "主标题暖象牙排印色必须满足 WCAG AAA (>= 7:1): ${palette.titleOledContrastRatio}",
                palette.titleOledContrastRatio >= 7.0f,
            )
            assertTrue(
                "Colophon 暖象牙排印色必须满足 WCAG AAA (>= 7:1): ${palette.colophonOledContrastRatio}",
                palette.colophonOledContrastRatio >= 7.0f,
            )
        }
    }

    @Test
    fun fullRepositoryStaticRedLineAuditAndIntegrationWiring() {
        val projectRoot = locateProjectRoot()
        val mainSrcDir = File(projectRoot, "app/src/main/java")
        assertTrue("主源码目录应存在", mainSrcDir.exists() && mainSrcDir.isDirectory)

        val allKotlinFiles = mainSrcDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .toList()
        assertTrue("应扫描到全部主源码 Kotlin 文件", allKotlinFiles.size >= 40)

        val forbiddenFadeTokens = listOf("fadeIn(", "fadeOut(", "Crossfade(")
        val forbiddenSettingsTokens = listOf("SettingsScreen", "CameraSettingsSheet", "openCameraSettings(")
        val forbiddenFirstTimeTokens = listOf("第一次", "初次", "首次")

        for (file in allKotlinFiles) {
            val relPath = file.relativeTo(projectRoot).path
            val src = file.readText()

            for (token in forbiddenFadeTokens) {
                assertFalse("$relPath 严禁出现禁用淡入淡出原语 $token", src.contains(token))
            }
            for (token in forbiddenSettingsTokens) {
                assertFalse("$relPath 严禁出现设置页入口 $token", src.contains(token))
            }
            assertFalse("$relPath 严禁出现百分制分母 /100", src.contains("/100"))

            if (!relPath.endsWith("PhotoRatingEngine.kt")) {
                for (literal in extractKotlinStringLiterals(src)) {
                    for (word in forbiddenFirstTimeTokens) {
                        assertFalse(
                            "$relPath 字符串字面量严禁包含禁用词「$word」: $literal",
                            literal.contains(word),
                        )
                    }
                }
            }
        }

        // 核心接入点审计：渲染器、FileProvider、PhotoStorage 与详情页长按分享微操
        val rendererSrc = File(projectRoot, "app/src/main/java/com/lifecamera/app/ui/detail/EditorialShareCardRenderer.kt").readText()
        assertTrue("渲染器必须运行于 Dispatchers.Default", rendererSrc.contains("Dispatchers.Default"))
        assertTrue("渲染器必须具备协程取消卫生与确定性 recycle()", rendererSrc.contains("ensureActive()") && rendererSrc.contains("finally") && rendererSrc.contains(".recycle()"))
        assertTrue("渲染器必须使用 inSampleSize 精确降采样防 OOM", rendererSrc.contains("inSampleSize"))

        val filePathsSrc = File(projectRoot, "app/src/main/res/xml/file_paths.xml").readText()
        assertTrue("file_paths.xml 必须暴露 shared_cards/ 缓存路径", filePathsSrc.contains("path=\"shared_cards/\""))

        val storageSrc = File(projectRoot, "app/src/main/java/com/lifecamera/app/data/PhotoStorage.kt").readText()
        assertTrue("PhotoStorage 必须提供 sharedCardsCacheDir 与 createShareableCardUri", storageSrc.contains("fun sharedCardsCacheDir(") && storageSrc.contains("suspend fun createShareableCardUri("))

        val detailSrc = File(projectRoot, "app/src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").readText()
        assertTrue("详情页必须接入 EditorialShareCardRenderer", detailSrc.contains("EditorialShareCardRenderer.renderAndCacheShareCard("))
        assertTrue("详情页分享按钮必须保留轻点原图 + 长按装裱卡片无障碍语义", detailSrc.contains("onLongClickLabel = EditorialShareCardContract.LONG_CLICK_SHARE_CARD_LABEL") && detailSrc.contains("onLongPress"))
    }

    private fun locateProjectRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".")
        repeat(4) {
            if (File(dir, "app/src/main/java").exists()) return dir
            val parent = dir.parentFile ?: return@repeat
            dir = parent
        }
        return File(".")
    }

    private fun extractKotlinStringLiterals(source: String): List<String> {
        val literals = mutableListOf<String>()
        var i = 0
        val n = source.length
        while (i < n) {
            val c = source[i]
            if (c == '/' && i + 1 < n && source[i + 1] == '/') {
                i += 2
                while (i < n && source[i] != '\n') i++
                continue
            }
            if (c == '/' && i + 1 < n && source[i + 1] == '*') {
                i += 2
                while (i + 1 < n && !(source[i] == '*' && source[i + 1] == '/')) i++
                i += 2
                continue
            }
            if (c == '"') {
                if (i + 2 < n && source[i + 1] == '"' && source[i + 2] == '"') {
                    val end = source.indexOf("\"\"\"", startIndex = i + 3)
                    if (end < 0) break
                    literals.add(source.substring(i + 3, end))
                    i = end + 3
                } else {
                    val sb = StringBuilder()
                    i++
                    while (i < n && source[i] != '"') {
                        if (source[i] == '\\' && i + 1 < n) {
                            sb.append(source[i + 1])
                            i += 2
                        } else {
                            sb.append(source[i])
                            i++
                        }
                    }
                    literals.add(sb.toString())
                    i++
                }
                continue
            }
            i++
        }
        return literals
    }
}
