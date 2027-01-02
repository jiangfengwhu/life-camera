package com.lifecamera.app.ui.detail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.TimeZone

/**
 * Round 93 留声短片系统相册发现与元数据命名纯 Kotlin JVM 单测套件：
 * 1. 验证 [VoicePostcardPublishSpec.resolveGalleryDateTakenMillis] 强制使用当前导出时刻 `exportNowMillis`
 *    置顶系统相册（哪怕为 2023 年旧照片配音导出，也不沉底至旧照片堆），并防御 `<= 0L`；
 * 2. 验证 [VoicePostcardPublishSpec.formatGalleryDisplayTitle] 覆盖日期+地点、仅日期、非法/负数/零时间戳回退
 *    `"像诉留声"`（绝不出现 `1970.01.01` 或 `null`）、超长地点截断与控制字符/路径非法字符清洗；
 * 3. 验证 [VoicePostcardPublishSpec.formatExportFileName] 覆盖正常日期、无效日期回退、脏 `recordId` 安全净化，
 *    严格以 `XiangSu_Voice_` 开头、`.mp4` 结尾且全 ASCII `[A-Za-z0-9_.-]` 安全；
 * 4. 验证 `publishVideoToSystemGallery` 源码契约（写入 `WIDTH`、`HEIGHT`、`TITLE` 与基于 `exportNowMillis` 的
 *    `DATE_TAKEN`）及全局工程红线守恒。
 */
class Round93VoiceVideoGalleryDiscoveryTest {

    private val utcZone: TimeZone = TimeZone.getTimeZone("UTC")
    private val asciiFileNameRegex = Regex("^[A-Za-z0-9_.-]+$")

    private fun resolveRepoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            if (File(dir, "app/src/main/java/com/lifecamera/app/ui/detail/VoicePostcardVideoExporter.kt").isFile) {
                return dir
            }
            dir = dir.parentFile ?: return dir
        }
        return File(".").absoluteFile
    }

    @Test
    fun resolveGalleryDateTakenMillisPinsOldPhotoExportToCurrentExportTimeAndGuardsNonPositive() {
        // 2023-05-01T08:00:00Z（三年前旧照片） vs 2026-06-15T12:30:45Z（当前导出时刻）
        val oldPhotoCapturedAtMillis = 1_682_928_000_000L
        val exportNowMillis = 1_781_526_645_000L

        val resolved = VoicePostcardPublishSpec.resolveGalleryDateTakenMillis(exportNowMillis)
        assertEquals(
            "旧照片导出留声短片时，写入相册的 DATE_TAKEN 须严格等于当前导出时刻 exportNowMillis",
            exportNowMillis,
            resolved,
        )
        assertNotEquals(
            "DATE_TAKEN 严禁回落为旧照片拍摄时间",
            oldPhotoCapturedAtMillis,
            resolved,
        )
        assertEquals(
            "DATE_ADDED / DATE_MODIFIED 秒级时间戳须与 DATE_TAKEN 完全同源",
            exportNowMillis / 1000L,
            resolved / 1000L,
        )

        // 防御 <= 0L（0 / 负数 / Long.MIN_VALUE）自动回退为正的当前系统时间戳
        val beforeCall = System.currentTimeMillis()
        val fallbackZero = VoicePostcardPublishSpec.resolveGalleryDateTakenMillis(0L)
        val fallbackNeg = VoicePostcardPublishSpec.resolveGalleryDateTakenMillis(-9_999L)
        val fallbackMin = VoicePostcardPublishSpec.resolveGalleryDateTakenMillis(Long.MIN_VALUE)
        val afterCall = System.currentTimeMillis()

        for (fallback in listOf(fallbackZero, fallbackNeg, fallbackMin)) {
            assertTrue("非正 exportNowMillis 回退值须为正时间戳（实测 $fallback）", fallback > 0L)
            assertTrue(
                "非正 exportNowMillis 须回退至当前系统时刻区间 [$beforeCall, $afterCall]（实测 $fallback）",
                fallback in beforeCall..afterCall,
            )
        }
    }

    @Test
    fun formatGalleryDisplayTitleHandlesDateLocationInvalidTimestampsTruncationAndSanitization() {
        // 2025-12-31T00:00:00Z
        val capturedAtMillis = 1_767_139_200_000L

        // 1. 正常拍摄日期 + 地点
        assertEquals(
            "像诉留声 · 2025.12.31 · 青岛 · 八大关",
            VoicePostcardPublishSpec.formatGalleryDisplayTitle(
                capturedAtMillis = capturedAtMillis,
                location = "青岛 · 八大关",
                timeZone = utcZone,
            ),
        )

        // 2. 正常拍摄日期 + 无地点（null / 空串 / 纯空白）
        for (emptyLocation in listOf(null, "", "   \t\n  ")) {
            val title = VoicePostcardPublishSpec.formatGalleryDisplayTitle(
                capturedAtMillis = capturedAtMillis,
                location = emptyLocation,
                timeZone = utcZone,
            )
            assertEquals("像诉留声 · 2025.12.31", title)
            assertFalse("标题不得包含字面量 null", title.contains("null", ignoreCase = true))
        }

        // 3. 非法 / 负数 / 零 / 超大时间戳一律回退 "像诉留声"，绝不出现 1970.01.01 或 null
        for (invalidTs in listOf(0L, -1L, -86_400_000L, Long.MIN_VALUE, Long.MAX_VALUE)) {
            val titleWithLoc = VoicePostcardPublishSpec.formatGalleryDisplayTitle(
                capturedAtMillis = invalidTs,
                location = "上海 · 安福路",
                timeZone = utcZone,
            )
            val titleWithoutLoc = VoicePostcardPublishSpec.formatGalleryDisplayTitle(
                capturedAtMillis = invalidTs,
                location = null,
                timeZone = utcZone,
            )
            assertEquals("像诉留声", titleWithLoc)
            assertEquals("像诉留声", titleWithoutLoc)
            assertFalse("严禁出现 1970.01.01 占位日期", titleWithLoc.contains("1970"))
            assertFalse("严禁出现 null", titleWithLoc.contains("null", ignoreCase = true))
        }

        // 4. 控制字符与路径非法字符清洗（仅剩非法字符时等同无地点）
        val sanitizedTitle = VoicePostcardPublishSpec.formatGalleryDisplayTitle(
            capturedAtMillis = capturedAtMillis,
            location = "  上海/静安\\寺:巷*?<\"|>\u0000\n\r\t梧桐街  ",
            timeZone = utcZone,
        )
        assertTrue("清洗后标题须以标准日期前缀开头", sanitizedTitle.startsWith("像诉留声 · 2025.12.31 · "))
        assertFalse("清洗后不得包含控制字符", sanitizedTitle.any { it.isISOControl() })
        for (illegal in listOf('/', '\\', ':', '*', '?', '"', '<', '>', '|')) {
            assertFalse("清洗后不得包含路径非法字符 '$illegal'", sanitizedTitle.contains(illegal))
        }
        assertEquals(
            "纯非法字符地点须降级为仅日期标题",
            "像诉留声 · 2025.12.31",
            VoicePostcardPublishSpec.formatGalleryDisplayTitle(
                capturedAtMillis = capturedAtMillis,
                location = "///\\\\:**??<>|\n\r\t",
                timeZone = utcZone,
            ),
        )

        // 5. 超长地点截断限长
        val longLocation = "北京市朝阳区三里屯太古里北区地下一层独立咖啡馆窗边长桌位置记录超长文本测试"
        val truncatedTitle = VoicePostcardPublishSpec.formatGalleryDisplayTitle(
            capturedAtMillis = capturedAtMillis,
            location = longLocation,
            timeZone = utcZone,
        )
        val locationPart = truncatedTitle.removePrefix("像诉留声 · 2025.12.31 · ")
        assertTrue(
            "超长地点须被限长截断至 <= ${VoicePostcardPublishSpec.MAX_TITLE_LOCATION_LENGTH}（实测 ${locationPart.length}）",
            locationPart.length <= VoicePostcardPublishSpec.MAX_TITLE_LOCATION_LENGTH,
        )
        assertTrue("超长地点截断应以省略号自然收尾", locationPart.endsWith("…"))
    }

    @Test
    fun formatExportFileNameProducesArchiveReadableAsciiSafeNamesAcrossAllEdgeCases() {
        val capturedAtMillis = 1_682_928_000_000L // 2023-05-01 UTC
        val exportNowMillis = 1_781_526_645_123L

        // 1. 正常日期 + 常规 recordId
        val standardName = VoicePostcardPublishSpec.formatExportFileName(
            recordId = "rec987654321",
            capturedAtMillis = capturedAtMillis,
            exportNowMillis = exportNowMillis,
            timeZone = utcZone,
        )
        assertEquals("XiangSu_Voice_20230501_rec98765_1781526645123.mp4", standardName)
        assertTrue(standardName.startsWith("XiangSu_Voice_"))
        assertTrue(standardName.endsWith(".mp4"))
        assertTrue("文件名须 100% 满足 [A-Za-z0-9_.-] ASCII 安全", asciiFileNameRegex.matches(standardName))

        // 2. 无效拍摄日期（0 / 负数 / 超大）回退省略日期段：XiangSu_Voice_<shortId>_<suffix>.mp4
        for (invalidCapturedAt in listOf(0L, -100L, Long.MIN_VALUE, Long.MAX_VALUE)) {
            val fallbackName = VoicePostcardPublishSpec.formatExportFileName(
                recordId = "abc12345",
                capturedAtMillis = invalidCapturedAt,
                exportNowMillis = exportNowMillis,
                timeZone = utcZone,
            )
            assertEquals("XiangSu_Voice_abc12345_1781526645123.mp4", fallbackName)
            assertFalse("无效日期文件名不得包含 1970", fallbackName.contains("1970"))
            assertTrue(asciiFileNameRegex.matches(fallbackName))
        }

        // 3. 含空格 / 中文 / 斜杠 / 路径穿越的脏 recordId 安全净化
        val dirtyInputs = listOf(
            "../青岛 海边/2026 照片\\测试?*",
            "   ",
            "中文纯标题没有英文",
            "A-1_b/2\\c 3!@#4$%^5&*6()7+8=9",
        )
        for (dirtyId in dirtyInputs) {
            val name = VoicePostcardPublishSpec.formatExportFileName(
                recordId = dirtyId,
                capturedAtMillis = capturedAtMillis,
                exportNowMillis = exportNowMillis,
                timeZone = utcZone,
            )
            assertTrue("脏 ID 导出文件名须以 XiangSu_Voice_ 开头（实测 $name）", name.startsWith("XiangSu_Voice_20230501_"))
            assertTrue("脏 ID 导出文件名须以 .mp4 结尾（实测 $name）", name.endsWith(".mp4"))
            assertTrue("脏 ID 导出文件名须 100% ASCII [A-Za-z0-9_.-] 安全（实测 $name）", asciiFileNameRegex.matches(name))
            assertFalse("脏 ID 导出文件名不得包含路径穿越 ..（实测 $name）", name.contains(".."))
        }

        // 4. 非正 exportNowMillis 防御：后缀仍为纯数字，绝不出现负号
        val nonPositiveExportName = VoicePostcardPublishSpec.formatExportFileName(
            recordId = "card42",
            capturedAtMillis = capturedAtMillis,
            exportNowMillis = -500L,
            timeZone = utcZone,
        )
        assertTrue(nonPositiveExportName.startsWith("XiangSu_Voice_20230501_card42_"))
        assertTrue(nonPositiveExportName.endsWith(".mp4"))
        assertFalse("文件名后缀不得出现负号", nonPositiveExportName.contains('-'))
        assertTrue(asciiFileNameRegex.matches(nonPositiveExportName))
    }

    @Test
    fun publishVideoToSystemGallerySourceContractAndRedLinesHold() {
        val repoRoot = resolveRepoRoot()
        val exporterSrc = File(
            repoRoot,
            "app/src/main/java/com/lifecamera/app/ui/detail/VoicePostcardVideoExporter.kt",
        ).readText()

        val publishStart = exporterSrc.indexOf("private fun publishVideoToSystemGallery(")
        assertTrue("应存在 publishVideoToSystemGallery 定义", publishStart > 0)
        val publishEnd = exporterSrc.indexOf("private fun pruneStaleVideoCache(", startIndex = publishStart)
        assertTrue("应能定位 publishVideoToSystemGallery 边界", publishEnd > publishStart)
        val publishSlice = exporterSrc.substring(publishStart, publishEnd)

        // 1. 显式写入 WIDTH / HEIGHT / TITLE
        assertTrue(
            "publishVideoToSystemGallery 须显式写入 MediaStore.Video.Media.WIDTH",
            publishSlice.contains("put(MediaStore.Video.Media.WIDTH, VoicePostcardVideoSpec.VIDEO_WIDTH_PX)"),
        )
        assertTrue(
            "publishVideoToSystemGallery 须显式写入 MediaStore.Video.Media.HEIGHT",
            publishSlice.contains("put(MediaStore.Video.Media.HEIGHT, VoicePostcardVideoSpec.VIDEO_HEIGHT_PX)"),
        )
        assertTrue(
            "publishVideoToSystemGallery 须通过 VoicePostcardPublishSpec.formatGalleryDisplayTitle 写入 TITLE",
            publishSlice.contains("VoicePostcardPublishSpec.formatGalleryDisplayTitle(") &&
                publishSlice.contains("put(MediaStore.Video.Media.TITLE, displayTitle)"),
        )

        // 2. DATE_TAKEN 基于 exportNowMillis，严禁再写入旧照片 timestampMillis
        assertTrue(
            "publishVideoToSystemGallery 须通过 VoicePostcardPublishSpec.resolveGalleryDateTakenMillis(exportNowMillis) 生成 DATE_TAKEN",
            publishSlice.contains("val exportNowMillis = System.currentTimeMillis()") &&
                publishSlice.contains("VoicePostcardPublishSpec.resolveGalleryDateTakenMillis(exportNowMillis)") &&
                publishSlice.contains("put(MediaStore.Video.Media.DATE_TAKEN, dateTakenMillis)"),
        )
        assertFalse(
            "publishVideoToSystemGallery 严禁直接将旧照片 timestampMillis 写入 DATE_TAKEN",
            publishSlice.contains("put(MediaStore.Video.Media.DATE_TAKEN, timestampMillis)"),
        )
        assertTrue(
            "DATE_ADDED / DATE_MODIFIED 须与 dateTakenMillis / 1000L 同源对齐",
            publishSlice.contains("val nowSeconds = dateTakenMillis / 1000L") &&
                publishSlice.contains("put(MediaStore.Video.Media.DATE_ADDED, nowSeconds)") &&
                publishSlice.contains("put(MediaStore.Video.Media.DATE_MODIFIED, nowSeconds)"),
        )

        // 3. 缓存与相册统一接入 VoicePostcardPublishSpec.formatExportFileName
        assertTrue(
            "publishVideoToSystemGallery 须接入 VoicePostcardPublishSpec.formatExportFileName",
            publishSlice.contains("VoicePostcardPublishSpec.formatExportFileName("),
        )
        val exportFnStart = exporterSrc.indexOf("suspend fun exportVoicePostcardVideo(")
        val exportFnSlice = exporterSrc.substring(exportFnStart, publishStart)
        assertTrue(
            "缓存命名须同步接入 VoicePostcardPublishSpec.formatExportFileName",
            exportFnSlice.contains("VoicePostcardPublishSpec.formatExportFileName("),
        )

        // 4. 工程红线守恒：零 Compose Canvas(、零 fadeIn/fadeOut/Crossfade、PBR 资产 < 1.5 MB
        val composeCanvasRegex = Regex("""(?<![A-Za-z0-9_])Canvas\s*\(""")
        assertFalse("VoicePostcardVideoExporter 不得包含 Compose Canvas(", composeCanvasRegex.containsMatchIn(exporterSrc))
        assertFalse("VoicePostcardVideoExporter 不得包含 fadeIn(", exporterSrc.contains("fade" + "In("))
        assertFalse("VoicePostcardVideoExporter 不得包含 fadeOut(", exporterSrc.contains("fade" + "Out("))
        assertFalse("VoicePostcardVideoExporter 不得包含 Crossfade(", exporterSrc.contains("Cross" + "fade("))

        val drawableDir = File(repoRoot, "app/src/main/res/drawable-nodpi")
        val pbrBytes = drawableDir.listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() } ?: 0L
        assertTrue("PBR 资产总体积须维持 < 1.5 MB（实测 ${pbrBytes / 1024} KB）", pbrBytes in 1L until 1_500_000L)
    }
}
