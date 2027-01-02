package com.lifecamera.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.TimeZone

/**
 * Round 97 晒图卡系统相册置顶与元数据精修纯 Kotlin JVM 单测套件：
 * 1. 验证 [GalleryExportDiscoverySpec.isShareCardRecordId] 识别晒图卡后缀（含大小写与空白边界），
 *    准确区分普通原图与手账记录；
 * 2. 验证 [GalleryExportDiscoverySpec.resolveExportDateTakenMillis] 双轨策略：
 *    旧照片导出 3:4 晒图卡（`pinToGalleryTop = true`）强制置顶为 `exportNowMillis` 并防御 `<= 0L`，
 *    普通原图备份（`pinToGalleryTop = false`）保留原拍摄时间，不打乱历史时间轴；
 * 3. 验证 [GalleryExportDiscoverySpec.formatGalleryImageTitle] 覆盖晒图卡/普通导出及合法/非法时间戳边界，
 *    确保无 `1970` 与 `null`；
 * 4. 验证 `PhotoStorage.exportPhotoToSystemGallery` 源码契约与工程红线守恒。
 */
class Round97ShareCardGalleryPinningTest {

    private val utcZone: TimeZone = TimeZone.getTimeZone("UTC")

    private fun resolveRepoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            if (File(dir, "app/src/main/java/com/lifecamera/app/data/PhotoStorage.kt").isFile) {
                return dir
            }
            dir = dir.parentFile ?: return dir
        }
        return File(".").absoluteFile
    }

    @Test
    fun isShareCardRecordIdMatchesSuffixCaseInsensitiveWithTrimAndRejectsNormalRecords() {
        val shareCardIds = listOf(
            "rec001_share_card",
            "_share_card",
            "REC001_SHARE_CARD",
            "rec001_Share_Card",
            "  rec001_share_card  ",
            "\t_SHARE_CARD\n",
        )
        for (id in shareCardIds) {
            assertTrue(
                "应识别 '$id' 为晒图卡导出记录",
                GalleryExportDiscoverySpec.isShareCardRecordId(id),
            )
        }

        val nonShareCardIds = listOf(
            "rec001",
            "rec001_journal",
            "rec001_share_card_v2",
            "share_card",
            "",
            "   \t\n  ",
        )
        for (id in nonShareCardIds) {
            assertFalse(
                "普通记录 '$id' 不应误判为晒图卡",
                GalleryExportDiscoverySpec.isShareCardRecordId(id),
            )
        }
    }

    @Test
    fun resolveExportDateTakenMillisPinsShareCardToExportNowAndPreservesOriginalTimelineForPhotos() {
        // 2023-05-01T08:00:00Z（旧照片） vs 2026-06-15T12:30:45Z（当前导出时刻）
        val oldPhotoCapturedAtMillis = 1_682_928_000_000L
        val exportNowMillis = 1_781_526_645_000L

        // 1. 晒图卡置顶：DATE_TAKEN 严格等于 exportNowMillis，绝不沉底至 2023 年旧照片堆
        val pinnedDateTaken = GalleryExportDiscoverySpec.resolveExportDateTakenMillis(
            capturedAtMillis = oldPhotoCapturedAtMillis,
            exportNowMillis = exportNowMillis,
            pinToGalleryTop = true,
        )
        assertEquals(
            "pinToGalleryTop = true 时 DATE_TAKEN 须严格等于 exportNowMillis",
            exportNowMillis,
            pinnedDateTaken,
        )
        assertNotEquals(
            "pinToGalleryTop = true 时 DATE_TAKEN 严禁回落为旧照片拍摄时间",
            oldPhotoCapturedAtMillis,
            pinnedDateTaken,
        )
        assertEquals(
            "置顶时 DATE_ADDED / DATE_MODIFIED 秒级时间戳须与 DATE_TAKEN 同源",
            exportNowMillis / 1000L,
            pinnedDateTaken!! / 1000L,
        )

        // 2. 置顶防御 <= 0L 的异常 exportNowMillis，自动回退当前系统正时间戳
        val beforeCall = System.currentTimeMillis()
        val fallbackZero = GalleryExportDiscoverySpec.resolveExportDateTakenMillis(
            capturedAtMillis = oldPhotoCapturedAtMillis,
            exportNowMillis = 0L,
            pinToGalleryTop = true,
        )
        val fallbackNeg = GalleryExportDiscoverySpec.resolveExportDateTakenMillis(
            capturedAtMillis = oldPhotoCapturedAtMillis,
            exportNowMillis = -9_999L,
            pinToGalleryTop = true,
        )
        val fallbackMin = GalleryExportDiscoverySpec.resolveExportDateTakenMillis(
            capturedAtMillis = 0L,
            exportNowMillis = Long.MIN_VALUE,
            pinToGalleryTop = true,
        )
        val afterCall = System.currentTimeMillis()

        for (fallback in listOf(fallbackZero, fallbackNeg, fallbackMin)) {
            assertTrue("非正 exportNowMillis 回退值须非空且 > 0L（实测 $fallback）", fallback != null && fallback > 0L)
            assertTrue(
                "非正 exportNowMillis 须回退至当前系统时刻区间 [$beforeCall, $afterCall]（实测 $fallback）",
                fallback!! in beforeCall..afterCall,
            )
        }

        // 3. 普通原图备份（pinToGalleryTop = false）：保留原拍摄时间，不打乱历史相册时间轴
        val preservedDateTaken = GalleryExportDiscoverySpec.resolveExportDateTakenMillis(
            capturedAtMillis = oldPhotoCapturedAtMillis,
            exportNowMillis = exportNowMillis,
            pinToGalleryTop = false,
        )
        assertEquals(
            "pinToGalleryTop = false 时应保留原照片拍摄时间 capturedAtMillis",
            oldPhotoCapturedAtMillis,
            preservedDateTaken,
        )

        // 4. 普通原图备份防御 <= 0L 的异常 capturedAtMillis，返回 null（不写入非法 DATE_TAKEN）
        for (invalidCapturedAt in listOf(0L, -1L, -86_400_000L, Long.MIN_VALUE)) {
            assertNull(
                "pinToGalleryTop = false 且 capturedAtMillis=$invalidCapturedAt 应返回 null",
                GalleryExportDiscoverySpec.resolveExportDateTakenMillis(
                    capturedAtMillis = invalidCapturedAt,
                    exportNowMillis = exportNowMillis,
                    pinToGalleryTop = false,
                ),
            )
        }
    }

    @Test
    fun formatGalleryImageTitleHandlesShareCardAndNormalPhotoAcrossValidAndInvalidTimestamps() {
        // 2025-12-31T00:00:00Z
        val validCapturedAtMillis = 1_767_139_200_000L

        assertEquals(
            "像诉明信片 · 2025.12.31",
            GalleryExportDiscoverySpec.formatGalleryImageTitle(
                capturedAtMillis = validCapturedAtMillis,
                isShareCard = true,
                timeZone = utcZone,
            ),
        )
        assertEquals(
            "像诉 · 2025.12.31",
            GalleryExportDiscoverySpec.formatGalleryImageTitle(
                capturedAtMillis = validCapturedAtMillis,
                isShareCard = false,
                timeZone = utcZone,
            ),
        )

        // 边界上限 9999-12-31T23:59:59.999Z 仍应有效格式化
        assertEquals(
            "像诉明信片 · 9999.12.31",
            GalleryExportDiscoverySpec.formatGalleryImageTitle(
                capturedAtMillis = GalleryExportDiscoverySpec.MAX_VALID_TIMESTAMP_MILLIS,
                isShareCard = true,
                timeZone = utcZone,
            ),
        )

        // 非法 / 零 / 负数 / 超大时间戳一律优雅回退，严禁出现 1970 或 null
        val invalidTimestamps = listOf(
            0L,
            -1L,
            -86_400_000L,
            Long.MIN_VALUE,
            GalleryExportDiscoverySpec.MAX_VALID_TIMESTAMP_MILLIS + 1L,
            Long.MAX_VALUE,
        )
        for (invalidTs in invalidTimestamps) {
            val shareCardTitle = GalleryExportDiscoverySpec.formatGalleryImageTitle(
                capturedAtMillis = invalidTs,
                isShareCard = true,
                timeZone = utcZone,
            )
            val normalTitle = GalleryExportDiscoverySpec.formatGalleryImageTitle(
                capturedAtMillis = invalidTs,
                isShareCard = false,
                timeZone = utcZone,
            )
            assertEquals("非法时间戳 $invalidTs 下晒图卡标题须回退", "像诉明信片", shareCardTitle)
            assertEquals("非法时间戳 $invalidTs 下普通导出标题须回退", "像诉", normalTitle)
            assertFalse("晒图卡标题严禁包含 1970", shareCardTitle.contains("1970"))
            assertFalse("普通导出标题严禁包含 1970", normalTitle.contains("1970"))
            assertFalse("晒图卡标题严禁包含 null", shareCardTitle.contains("null", ignoreCase = true))
            assertFalse("普通导出标题严禁包含 null", normalTitle.contains("null", ignoreCase = true))
        }
    }

    @Test
    fun exportPhotoToSystemGallerySourceContractAndRedLinesHold() {
        val repoRoot = resolveRepoRoot()
        val photoStorageSrc = File(
            repoRoot,
            "app/src/main/java/com/lifecamera/app/data/PhotoStorage.kt",
        ).readText()

        val exportStart = photoStorageSrc.indexOf("suspend fun exportPhotoToSystemGallery(")
        assertTrue("PhotoStorage 应定义 exportPhotoToSystemGallery", exportStart > 0)
        val exportEnd = photoStorageSrc.indexOf("suspend fun createShareablePhotoUri(", startIndex = exportStart)
        assertTrue("应能定位 exportPhotoToSystemGallery 边界", exportEnd > exportStart)
        val exportSlice = photoStorageSrc.substring(exportStart, exportEnd)

        // 1. 向后兼容默认参数与 GalleryExportDiscoverySpec 接入
        assertTrue(
            "exportPhotoToSystemGallery 须声明向后兼容默认参数 pinToGalleryTop",
            exportSlice.contains("pinToGalleryTop: Boolean = GalleryExportDiscoverySpec.isShareCardRecordId(recordId)"),
        )
        assertTrue(
            "exportPhotoToSystemGallery 须调用 GalleryExportDiscoverySpec.resolveExportDateTakenMillis",
            exportSlice.contains("GalleryExportDiscoverySpec.resolveExportDateTakenMillis("),
        )
        assertTrue(
            "exportPhotoToSystemGallery 须调用 GalleryExportDiscoverySpec.formatGalleryImageTitle",
            exportSlice.contains("GalleryExportDiscoverySpec.formatGalleryImageTitle("),
        )

        // 2. 零分配头部探测并显式写入 WIDTH / HEIGHT / TITLE
        assertTrue(
            "exportPhotoToSystemGallery 须使用 inJustDecodeBounds = true 零分配探测宽高",
            exportSlice.contains("inJustDecodeBounds = true"),
        )
        assertTrue(
            "exportPhotoToSystemGallery 须显式写入 MediaStore.Images.Media.WIDTH 与 HEIGHT",
            exportSlice.contains("put(MediaStore.Images.Media.WIDTH, imageWidth)") &&
                exportSlice.contains("put(MediaStore.Images.Media.HEIGHT, imageHeight)"),
        )
        assertTrue(
            "exportPhotoToSystemGallery 须显式写入 MediaStore.Images.Media.TITLE",
            exportSlice.contains("put(MediaStore.Images.Media.TITLE, displayTitle)"),
        )

        // 3. 置顶时 DATE_ADDED / DATE_MODIFIED / DATE_TAKEN 严格同源对齐
        assertTrue(
            "exportPhotoToSystemGallery 须在 pinToGalleryTop 为真时将 nowSeconds 与 dateTakenMillis / 1000L 同源对齐",
            exportSlice.contains("dateTakenMillis / 1000L") &&
                exportSlice.contains("put(MediaStore.Images.Media.DATE_ADDED, nowSeconds)") &&
                exportSlice.contains("put(MediaStore.Images.Media.DATE_MODIFIED, nowSeconds)") &&
                exportSlice.contains("put(MediaStore.Images.Media.DATE_TAKEN, takenMs)"),
        )

        // 4. 工程红线守恒：零 Compose Canvas(、零 fadeIn/fadeOut/Crossfade、PBR 资产 < 1.5 MB
        assertFalse(
            "PhotoStorage 不得引入 Compose Canvas",
            photoStorageSrc.contains("androidx.compose.foundation.Canvas"),
        )
        assertFalse("PhotoStorage 不得包含 fadeIn(", photoStorageSrc.contains("fade" + "In("))
        assertFalse("PhotoStorage 不得包含 fadeOut(", photoStorageSrc.contains("fade" + "Out("))
        assertFalse("PhotoStorage 不得包含 Crossfade(", photoStorageSrc.contains("Cross" + "fade("))

        val drawableDir = File(repoRoot, "app/src/main/res/drawable-nodpi")
        val pbrBytes = drawableDir.listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() } ?: 0L
        assertTrue("PBR 资产总体积须维持 < 1.5 MB（实测 ${pbrBytes / 1024} KB）", pbrBytes in 1L until 1_500_000L)
    }
}
