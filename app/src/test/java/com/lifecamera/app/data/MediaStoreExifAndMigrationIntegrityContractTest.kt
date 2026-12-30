package com.lifecamera.app.data

import com.lifecamera.app.ui.journal.JournalTextFontStyle
import com.lifecamera.app.ui.journal.PaperBrushTool
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.TimeZone

/**
 * 第 99 轮单元测试：全链路照片 EXIF 光学元数据保真、`Pictures/无印相机` MediaStore 原子导出与跨版本数据迁移自愈契约。
 */
class MediaStoreExifAndMigrationIntegrityContractTest {

    // =========================================================================
    // 1. EXIF 方向 1..8 及非法值安全映射测试
    // =========================================================================

    @Test
    fun exifOrientation1To8AndIllegalValuesMapSafely() {
        val normal = MediaStoreExifAndMigrationIntegrityContract.resolveExifOrientationTransform(1)
        assertEquals(0, normal.rotationDegrees)
        assertFalse(normal.flipHorizontal)
        assertFalse(normal.swapsDimensions)
        assertFalse(normal.needsTransform)
        assertFalse(normal.wasIllegalValue)

        val flipH = MediaStoreExifAndMigrationIntegrityContract.resolveExifOrientationTransform(2)
        assertEquals(0, flipH.rotationDegrees)
        assertTrue(flipH.flipHorizontal)
        assertFalse(flipH.swapsDimensions)
        assertTrue(flipH.needsTransform)

        val rot180 = MediaStoreExifAndMigrationIntegrityContract.resolveExifOrientationTransform(3)
        assertEquals(180, rot180.rotationDegrees)
        assertFalse(rot180.flipHorizontal)
        assertFalse(rot180.swapsDimensions)
        assertTrue(rot180.needsTransform)

        val flipV = MediaStoreExifAndMigrationIntegrityContract.resolveExifOrientationTransform(4)
        assertEquals(180, flipV.rotationDegrees)
        assertTrue(flipV.flipHorizontal)
        assertFalse(flipV.swapsDimensions)
        assertTrue(flipV.needsTransform)

        val transpose = MediaStoreExifAndMigrationIntegrityContract.resolveExifOrientationTransform(5)
        assertEquals(90, transpose.rotationDegrees)
        assertTrue(transpose.flipHorizontal)
        assertTrue(transpose.swapsDimensions)
        assertTrue(transpose.needsTransform)

        val rot90 = MediaStoreExifAndMigrationIntegrityContract.resolveExifOrientationTransform(6)
        assertEquals(90, rot90.rotationDegrees)
        assertFalse(rot90.flipHorizontal)
        assertTrue(rot90.swapsDimensions)
        assertTrue(rot90.needsTransform)

        val transverse = MediaStoreExifAndMigrationIntegrityContract.resolveExifOrientationTransform(7)
        assertEquals(270, transverse.rotationDegrees)
        assertTrue(transverse.flipHorizontal)
        assertTrue(transverse.swapsDimensions)
        assertTrue(transverse.needsTransform)

        val rot270 = MediaStoreExifAndMigrationIntegrityContract.resolveExifOrientationTransform(8)
        assertEquals(270, rot270.rotationDegrees)
        assertFalse(rot270.flipHorizontal)
        assertTrue(rot270.swapsDimensions)
        assertTrue(rot270.needsTransform)

        val undefined = MediaStoreExifAndMigrationIntegrityContract.resolveExifOrientationTransform(0)
        assertEquals(1, undefined.normalizedOrientation)
        assertEquals(0, undefined.rotationDegrees)
        assertFalse(undefined.flipHorizontal)
        assertFalse(undefined.needsTransform)
        assertFalse(undefined.wasIllegalValue)

        for (illegal in listOf(-5, -1, 9, 42, Int.MIN_VALUE, Int.MAX_VALUE)) {
            val mapped = MediaStoreExifAndMigrationIntegrityContract.resolveExifOrientationTransform(illegal)
            assertEquals("非法 EXIF 方向 $illegal 应归一化为 1", 1, mapped.normalizedOrientation)
            assertEquals(0, mapped.rotationDegrees)
            assertFalse(mapped.flipHorizontal)
            assertFalse(mapped.swapsDimensions)
            assertFalse(mapped.needsTransform)
            assertTrue("非法值 $illegal 应标记 wasIllegalValue", mapped.wasIllegalValue)
        }
    }

    // =========================================================================
    // 2. 光学 EXIF 异常值净化与零悬孤中点测试
    // =========================================================================

    @Test
    fun sanitizeOpticalExifInterceptsEmulator1mmZeroNaNInfinityNegativeAndExtremeValues() {
        val corrupted = MediaStoreExifAndMigrationIntegrityContract.sanitizeOpticalExif(
            rawFocalLength35mm = 1,
            rawFocalLengthMm = 1.0,
            rawApertureFNumber = Double.NaN,
            rawExposureTimeSeconds = Double.POSITIVE_INFINITY,
            rawIso = -200,
            rawCameraModel = "unknown",
            rawWidthPx = 0,
            rawHeightPx = -1080,
            rawCaptureDateTime = "0000:00:00 00:00:00",
        )
        assertNull("模拟器 1mm 假焦段必须被拦截", corrupted.snapshot.focalLengthMm)
        assertNull("NaN 光圈必须被拦截", corrupted.snapshot.aperture)
        assertNull("Infinity 快门必须被拦截", corrupted.snapshot.shutterSpeed)
        assertNull("负数 ISO 必须被拦截", corrupted.snapshot.iso)
        assertNull("unknown 占位机身必须被拦截", corrupted.snapshot.cameraModel)
        assertNull("非法分辨率必须被拦截", corrupted.snapshot.resolution)
        assertNull("零日期必须被拦截", corrupted.snapshot.captureDateTime)
        assertNull("全部非法时摘要行必须为 null，严禁悬孤中点", corrupted.summaryLine)
        assertFalse(corrupted.hasDisplayableData)
        assertEquals(5, corrupted.rejectedFieldCount)

        val extreme = MediaStoreExifAndMigrationIntegrityContract.sanitizeOpticalExif(
            rawFocalLength35mm = 99999,
            rawFocalLengthMm = Double.NEGATIVE_INFINITY,
            rawApertureFNumber = 0.0,
            rawExposureTimeSeconds = -0.01,
            rawIso = 99_999_999,
            rawWidthPx = 3024,
            rawHeightPx = 4032,
        )
        assertNull(extreme.snapshot.focalLengthMm)
        assertNull(extreme.snapshot.aperture)
        assertNull(extreme.snapshot.shutterSpeed)
        assertNull(extreme.snapshot.iso)
        assertEquals("3024 × 4032", extreme.summaryLine)
        assertTrue(extreme.hasDisplayableData)
    }

    @Test
    fun sanitizeOpticalExifPreservesRealisticOpticsWithoutOrphanDots() {
        val clean = MediaStoreExifAndMigrationIntegrityContract.sanitizeOpticalExif(
            rawFocalLength35mm = 35,
            rawFocalLengthMm = 6.8,
            rawApertureFNumber = 1.8,
            rawExposureTimeSeconds = 1.0 / 250.0,
            rawIso = 160,
            rawCameraModel = "Leica Q3",
            rawWidthPx = 4000,
            rawHeightPx = 3000,
            rawCaptureDateTime = "2026:12:30 14:20:00",
        )
        assertEquals("35mm", clean.snapshot.focalLengthMm)
        assertEquals("f/1.8", clean.snapshot.aperture)
        assertEquals("1/250s", clean.snapshot.shutterSpeed)
        assertEquals("ISO 160", clean.snapshot.iso)
        assertEquals("Leica Q3", clean.snapshot.cameraModel)
        assertEquals("35mm · f/1.8 · 1/250s · ISO 160", clean.summaryLine)
        assertEquals("Leica Q3 · 4000 × 3000", clean.secondaryMetaLine)
        assertEquals(0, clean.rejectedFieldCount)
        assertTrue(clean.hasDisplayableData)

        // 部分字段缺失时不得出现悬孤中点
        val partial = MediaStoreExifAndMigrationIntegrityContract.sanitizeOpticalExif(
            rawFocalLength35mm = 1, // 被拦截
            rawFocalLengthMm = 1.0, // 被拦截
            rawApertureFNumber = 2.0,
            rawExposureTimeSeconds = Double.NaN, // 被拦截
            rawIso = 400,
        )
        assertEquals("f/2.0 · ISO 400", partial.summaryLine)
        assertFalse(partial.summaryLine!!.startsWith("·"))
        assertFalse(partial.summaryLine!!.endsWith("·"))
        assertFalse(partial.summaryLine!!.contains("· ·"))

        // 导入等效焦段净护
        assertNull(MediaStoreExifAndMigrationIntegrityContract.sanitizeImportedFocalLengthMm(1, 1.0))
        assertNull(MediaStoreExifAndMigrationIntegrityContract.sanitizeImportedFocalLengthMm(0, Double.NaN))
        assertNull(MediaStoreExifAndMigrationIntegrityContract.sanitizeImportedFocalLengthMm(-28, 4.2))
        assertEquals(28, MediaStoreExifAndMigrationIntegrityContract.sanitizeImportedFocalLengthMm(28, 4.2))
        assertEquals(50, MediaStoreExifAndMigrationIntegrityContract.sanitizeImportedFocalLengthMm(null, 50.0))
    }

    // =========================================================================
    // 3. MediaStore `Pictures/无印相机` 路径、防穿越命名与 IS_PENDING 原子回滚测试
    // =========================================================================

    @Test
    fun mediaStoreExportDescriptorEnforcesCanonicalPathSafeFilenameAndMimeTypes() {
        val utc = TimeZone.getTimeZone("UTC")
        val ts = 1_767_100_800_000L

        val jpegDesc = MediaStoreExifAndMigrationIntegrityContract.buildExportDescriptor(
            recordId = "../../etc/passwd\u0000:*?\"<>|",
            capturedAtMillis = ts,
            spec = MediaStoreExportSpec(
                relativePath = "../DCIM/Evil",
                filePrefix = "../Bad:Prefix*",
                format = MediaStoreExportFormat.JPEG,
            ),
            collisionSalt = "salt_a",
            timeZone = utc,
        )
        assertEquals("Pictures/无印相机", jpegDesc.relativePath)
        assertEquals("image/jpeg", jpegDesc.mimeType)
        assertTrue(jpegDesc.displayName.endsWith(".jpg"))
        assertEquals(1, jpegDesc.initialPendingFlag)
        assertEquals(0, jpegDesc.committedPendingFlag)
        assertTrue(MediaStoreExifAndMigrationIntegrityContract.isCanonicalRelativePath(jpegDesc.relativePath))
        assertTrue(MediaStoreExifAndMigrationIntegrityContract.isSafeExportDisplayName(jpegDesc.displayName))
        assertFalse(jpegDesc.displayName.contains(".."))
        assertFalse(jpegDesc.displayName.contains('/'))
        assertFalse(jpegDesc.displayName.contains('\\'))

        val pngDesc = MediaStoreExifAndMigrationIntegrityContract.buildExportDescriptor(
            recordId = "journal_note_01",
            capturedAtMillis = ts,
            spec = MediaStoreExportSpec(format = MediaStoreExportFormat.PNG),
            collisionSalt = "salt_b",
            timeZone = utc,
        )
        assertEquals("Pictures/无印相机", pngDesc.relativePath)
        assertEquals("image/png", pngDesc.mimeType)
        assertTrue(pngDesc.displayName.endsWith(".png"))
        assertTrue(MediaStoreExifAndMigrationIntegrityContract.isSafeExportDisplayName(pngDesc.displayName))

        // 同秒不同盐值防碰撞
        val pngDesc2 = MediaStoreExifAndMigrationIntegrityContract.buildExportDescriptor(
            recordId = "journal_note_01",
            capturedAtMillis = ts,
            spec = MediaStoreExportSpec(format = MediaStoreExportFormat.PNG),
            collisionSalt = "salt_c",
            timeZone = utc,
        )
        assertNotEquals("同秒导出必须通过防碰撞哈希生成唯一文件名", pngDesc.displayName, pngDesc2.displayName)

        // 非法路径与非法文件名校验
        assertFalse(MediaStoreExifAndMigrationIntegrityContract.isCanonicalRelativePath("Pictures/../DCIM"))
        assertFalse(MediaStoreExifAndMigrationIntegrityContract.isSafeExportDisplayName("../hack.jpg"))
        assertFalse(MediaStoreExifAndMigrationIntegrityContract.isSafeExportDisplayName("photo:01.jpg"))
        assertFalse(MediaStoreExifAndMigrationIntegrityContract.isSafeExportDisplayName("hidden.txt"))
    }

    @Test
    fun mediaStoreAtomicPublishCommitsOnPositiveBytesAndRollsBackOnZeroBytesOrException() {
        val descriptor = MediaStoreExifAndMigrationIntegrityContract.buildExportDescriptor(
            recordId = "rec_atomic_1",
            capturedAtMillis = 1_767_100_800_000L,
            timeZone = TimeZone.getTimeZone("UTC"),
        )

        // 1. 成功路径：IS_PENDING = 1 -> writtenBytes > 0 -> IS_PENDING = 0，不触发 delete
        var committedFlag = -1
        var deletedOnSuccess = false
        val successResult = MediaStoreExifAndMigrationIntegrityContract.executeAtomicPublish(
            descriptor = descriptor,
            insertPending = { "content://media/external/images/media/101" },
            writePayloadAndReturnByteCount = { 48_192L },
            commitClearPending = { _, flag -> committedFlag = flag },
            deletePartialUri = { deletedOnSuccess = true },
        )
        assertTrue(successResult is MediaStoreAtomicPublishResult.Committed)
        assertEquals(0, committedFlag)
        assertFalse(deletedOnSuccess)

        // 2. 0 字节写入：拒绝置 IS_PENDING = 0，自动 delete 清理半成品
        var committedOnZero = false
        var deletedUriOnZero: String? = null
        val zeroBytesResult = MediaStoreExifAndMigrationIntegrityContract.executeAtomicPublish(
            descriptor = descriptor,
            insertPending = { "content://media/external/images/media/102" },
            writePayloadAndReturnByteCount = { 0L },
            commitClearPending = { _, _ -> committedOnZero = true },
            deletePartialUri = { uri -> deletedUriOnZero = uri },
        )
        assertTrue(zeroBytesResult is MediaStoreAtomicPublishResult.RolledBack)
        assertFalse(committedOnZero)
        assertEquals("content://media/external/images/media/102", deletedUriOnZero)
        assertTrue((zeroBytesResult as MediaStoreAtomicPublishResult.RolledBack).deletedPartialUri)

        // 3. 写入抛异常：自动 delete 清理半成品且返回 RolledBack
        var deletedUriOnError: String? = null
        val errorResult = MediaStoreExifAndMigrationIntegrityContract.executeAtomicPublish(
            descriptor = descriptor,
            insertPending = { "content://media/external/images/media/103" },
            writePayloadAndReturnByteCount = { throw IllegalStateException("disk full") },
            commitClearPending = { _, _ -> error("异常路径不应提交 IS_PENDING = 0") },
            deletePartialUri = { uri -> deletedUriOnError = uri },
        )
        assertTrue(errorResult is MediaStoreAtomicPublishResult.RolledBack)
        assertEquals("content://media/external/images/media/103", deletedUriOnError)
        assertEquals("disk full", (errorResult as MediaStoreAtomicPublishResult.RolledBack).reason)

        // 4. 协程取消：先清理半成品 URI，再按结构化并发契约重抛 CancellationException
        var deletedUriOnCancel: String? = null
        var caughtCancellation = false
        try {
            MediaStoreExifAndMigrationIntegrityContract.executeAtomicPublish(
                descriptor = descriptor,
                insertPending = { "content://media/external/images/media/104" },
                writePayloadAndReturnByteCount = { throw CancellationException("cancelled") },
                commitClearPending = { _, _ -> },
                deletePartialUri = { uri -> deletedUriOnCancel = uri },
            )
        } catch (_: CancellationException) {
            caughtCancellation = true
        }
        assertTrue("取消异常必须重抛", caughtCancellation)
        assertEquals("content://media/external/images/media/104", deletedUriOnCancel)
    }

    // =========================================================================
    // 4. 跨版本 JSON Schema 迁移与坏账隔离测试
    // =========================================================================

    @Test
    fun migratePhotoRecordJsonUpgradesLegacyFallsBackInvalidEnumsAndToleratesFutureVersion() {
        // 老版本极简记录（缺失 title、stampText、editorialLayout、matTheme、frameStyle、note、location）
        val legacyV1 = """
            {
              "schemaVersion": 1,
              "id": "legacy_01",
              "photoPath": "/data/user/0/com.lifecamera.app/files/photos/shot_01.jpg",
              "timestampMillis": 1700000000000
            }
        """.trimIndent()
        val legacyResult = MediaStoreExifAndMigrationIntegrityContract.migratePhotoRecordJson(legacyV1)
        assertFalse(legacyResult.quarantined)
        assertTrue(legacyResult.migrated)
        assertNotNull(legacyResult.record)
        assertEquals("legacy_01", legacyResult.record!!.id)
        assertEquals(MemoryRecord.EDITORIAL_LAYOUT_HORIZONTAL, legacyResult.record!!.editorialLayout)
        assertEquals("", legacyResult.record!!.frameStyle)
        assertEquals("", legacyResult.record!!.matTheme)

        // 非法枚举与未知未来版本（v99）+ 未知扩展字段
        val futureWithInvalidEnums = """
            {
              "schemaVersion": 99,
              "id": "future_02",
              "photoPath": "/data/user/0/com.lifecamera.app/files/photos/shot_02.jpg",
              "note": "秋日傍晚",
              "location": "京都",
              "timestampMillis": 1767100800000,
              "editorialLayout": "UNKNOWN_MAGAZINE",
              "matTheme": "NEON_GLOW",
              "frameStyle": "CRYSTAL_PLASTIC",
              "rating": {
                "rarityKey": "GALACTIC_ULTRA",
                "rateScore": 1.85,
                "dimensions": { "composition": 0.9, "lighting": -0.5, "mood": 0.7, "narrative": 2.3 },
                "comment": "光影层次通透"
              },
              "futureAiDepthMap": { "layers": [1, 2, 3] }
            }
        """.trimIndent()
        val futureResult = MediaStoreExifAndMigrationIntegrityContract.migratePhotoRecordJson(futureWithInvalidEnums)
        assertFalse(futureResult.quarantined)
        assertTrue(futureResult.hadForwardVersion)
        val rec = futureResult.record!!
        assertEquals(MemoryRecord.EDITORIAL_LAYOUT_HORIZONTAL, rec.editorialLayout)
        assertEquals("", rec.matTheme)
        assertEquals("", rec.frameStyle)
        assertEquals(PhotoRarity.COMMON.englishCode, rec.rating!!.rarityKey)
        assertEquals(1.0f, rec.rating!!.rateScore, 0.0001f)
        assertEquals(0.0f, rec.rating!!.dimensions.lighting, 0.0001f)
        assertEquals(1.0f, rec.rating!!.dimensions.narrative, 0.0001f)
    }

    @Test
    fun quarantineCorruptEntriesIsolatesBadRecordsWithoutCrashingGallery() {
        val mixedStoreJson = """
            {
              "schemaVersion": 1,
              "memories": [
                {
                  "id": "ok_1",
                  "photoPath": "/data/user/0/com.lifecamera.app/files/photos/ok_1.jpg",
                  "note": "海风",
                  "location": "镰仓",
                  "timestampMillis": 1767100800000,
                  "frameStyle": "WALNUT"
                },
                "corrupt_non_object_entry",
                {
                  "id": "",
                  "photoPath": "/data/user/0/com.lifecamera.app/files/photos/no_id.jpg",
                  "timestampMillis": 1767100800001
                },
                {
                  "id": "traversal_bad",
                  "photoPath": "/data/user/0/../../../etc/passwd",
                  "timestampMillis": 1767100800002
                },
                {
                  "id": "ok_2",
                  "photoPath": "/data/user/0/com.lifecamera.app/files/photos/ok_2.jpg",
                  "timestampMillis": 1767100800003
                }
              ],
              "settings": {
                "soundEnabled": true,
                "hapticsEnabled": false,
                "gyroEnabled": true,
                "preferred_camera_mode": "UNKNOWN_MODE"
              }
            }
        """.trimIndent()

        val outcome = MediaStoreExifAndMigrationIntegrityContract.quarantineCorruptEntries(mixedStoreJson)
        assertFalse(outcome.report.isWholePayloadCorrupt)
        assertEquals(5, outcome.report.totalInputCount)
        assertEquals(2, outcome.report.succeededCount)
        assertEquals(2, outcome.report.migratedCount)
        assertEquals(3, outcome.report.quarantinedCount)
        assertEquals(listOf("ok_1", "ok_2"), outcome.store.memories.map { it.id })
        assertEquals(3, outcome.report.quarantinedSummaries.size)
        assertFalse(outcome.store.settings.hapticsEnabled)
        assertEquals(
            CameraPreferenceContract.DEFAULT_CAMERA_MODE_NAME,
            outcome.store.settings.preferredCameraModeName,
        )

        // 独立记录列表（含截断语法损坏 JSON）逐条隔离
        val (validList, listReport) = MediaStoreExifAndMigrationIntegrityContract.quarantineCorruptEntries(
            listOf(
                """{"id":"good_a","photoPath":"/app/photos/a.jpg","timestampMillis":1000}""",
                """{"id":"truncated_b","photoPath":"/app/photos/b.jpg""",
                """{"id":"good_c","photoPath":"/app/photos/c.jpg","timestampMillis":2000}""",
            ),
        )
        assertEquals(3, listReport.totalInputCount)
        assertEquals(2, listReport.succeededCount)
        assertEquals(1, listReport.quarantinedCount)
        assertEquals(listOf("good_a", "good_c"), validList.map { it.id })

        // 整份根 JSON 截断时不抛出未捕获异常，并标记 isWholePayloadCorrupt = true
        val truncatedOutcome = MediaStoreExifAndMigrationIntegrityContract.quarantineCorruptEntries("{truncated")
        assertTrue(truncatedOutcome.report.isWholePayloadCorrupt)
        assertTrue(truncatedOutcome.store.memories.isEmpty())
    }

    @Test
    fun migratePaperJournalJsonToleratesFutureVersionAndQuarantinesCorruptElements() {
        val mixedJournalJson = """
            {
              "version": 9,
              "photoId": "photo_99",
              "strokes": [
                {
                  "id": "s1",
                  "tool": "FOUNTAIN_PEN",
                  "colorArgb": 4279834910,
                  "baseWidthNormalized": 0.01,
                  "opacity": 0.95,
                  "points": [{"x": 0.2, "y": 0.3}]
                },
                {
                  "id": "s_bad",
                  "tool": "UNKNOWN_LASER_BRUSH",
                  "colorArgb": 0,
                  "baseWidthNormalized": 0.01,
                  "opacity": 1.0,
                  "points": []
                }
              ],
              "textNotes": [
                {
                  "id": "t1",
                  "text": "冬日暖阳",
                  "x": 0.5,
                  "y": 0.5,
                  "fontStyle": "${JournalTextFontStyle.HANDWRITING_SERIF.name}"
                },
                "corrupt_note"
              ],
              "futureCanvasPlugin": {"enabled": true}
            }
        """.trimIndent()

        val result = MediaStoreExifAndMigrationIntegrityContract.migratePaperJournalJson(
            rawJson = mixedJournalJson,
            photoIdFallback = "photo_99",
        )
        assertFalse(result.report.isWholePayloadCorrupt)
        assertTrue(result.report.hadForwardVersion)
        assertEquals(1, result.document.strokes.size)
        assertEquals(PaperBrushTool.FOUNTAIN_PEN, result.document.strokes.first().tool)
        assertEquals(1, result.document.textNotes.size)
        assertEquals("冬日暖阳", result.document.textNotes.first().text)
        assertEquals(2, result.report.quarantinedCount)
    }

    // =========================================================================
    // 5. 源码接线静态复核测试
    // =========================================================================

    @Test
    fun storageExporterAndRepositoriesAreWiredToMediaStoreExifAndMigrationIntegrityContract() {
        val photoStorageSrc = resolveSourceFile("src/main/java/com/lifecamera/app/data/PhotoStorage.kt").readText()
        val exporterSrc = resolveSourceFile("src/main/java/com/lifecamera/app/ui/journal/PaperJournalExporter.kt").readText()
        val repoSrc = resolveSourceFile("src/main/java/com/lifecamera/app/data/MemoryRepository.kt").readText()
        val journalStorageSrc = resolveSourceFile("src/main/java/com/lifecamera/app/data/PaperJournalStorage.kt").readText()

        assertTrue(
            "PhotoStorage 必须接入 MediaStoreExifAndMigrationIntegrityContract.buildExportDescriptor",
            photoStorageSrc.contains("MediaStoreExifAndMigrationIntegrityContract.buildExportDescriptor("),
        )
        assertTrue(
            "PhotoStorage 必须接入 MediaStoreExifAndMigrationIntegrityContract.executeAtomicPublish",
            photoStorageSrc.contains("MediaStoreExifAndMigrationIntegrityContract.executeAtomicPublish("),
        )
        assertTrue(
            "PhotoStorage 必须接入 MediaStoreExifAndMigrationIntegrityContract.resolveExifOrientationTransform",
            photoStorageSrc.contains("MediaStoreExifAndMigrationIntegrityContract.resolveExifOrientationTransform("),
        )
        assertTrue(
            "PhotoStorage 必须接入 MediaStoreExifAndMigrationIntegrityContract.sanitizeOpticalExif",
            photoStorageSrc.contains("MediaStoreExifAndMigrationIntegrityContract.sanitizeOpticalExif("),
        )
        assertTrue(
            "PhotoStorage 必须接入 MediaStoreExifAndMigrationIntegrityContract.sanitizeImportedFocalLengthMm",
            photoStorageSrc.contains("MediaStoreExifAndMigrationIntegrityContract.sanitizeImportedFocalLengthMm("),
        )

        assertTrue(
            "PaperJournalExporter 必须接入 MediaStoreExifAndMigrationIntegrityContract.buildExportDescriptor",
            exporterSrc.contains("MediaStoreExifAndMigrationIntegrityContract.buildExportDescriptor("),
        )
        assertTrue(
            "PaperJournalExporter 必须接入 MediaStoreExifAndMigrationIntegrityContract.executeAtomicPublish",
            exporterSrc.contains("MediaStoreExifAndMigrationIntegrityContract.executeAtomicPublish("),
        )
        assertTrue(
            "PaperJournalExporter 必须接入 MediaStoreExifAndMigrationIntegrityContract.resolveExifOrientationTransform",
            exporterSrc.contains("MediaStoreExifAndMigrationIntegrityContract.resolveExifOrientationTransform("),
        )

        assertTrue(
            "MemoryRepository 必须接入 MediaStoreExifAndMigrationIntegrityContract.quarantineCorruptEntries",
            repoSrc.contains("MediaStoreExifAndMigrationIntegrityContract.quarantineCorruptEntries("),
        )
        assertTrue(
            "PaperJournalStorage 必须接入 MediaStoreExifAndMigrationIntegrityContract.migratePaperJournalJson",
            journalStorageSrc.contains("MediaStoreExifAndMigrationIntegrityContract.migratePaperJournalJson("),
        )
    }

    private fun resolveSourceFile(relativePath: String): File {
        val direct = File(relativePath)
        if (direct.exists()) return direct
        val fromRoot = File("app", relativePath)
        if (fromRoot.exists()) return fromRoot
        return direct
    }
}
