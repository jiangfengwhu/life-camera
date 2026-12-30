package com.lifecamera.app.data

import android.content.SharedPreferences
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class GalleryScalabilityContractTest {

    private val contract = GalleryScalabilityContract

    @Test
    fun computeDeckWindowEnforcesConstantComplexityAcross500And2000Photos() {
        for (total in listOf(500, 2000)) {
            // 队首边界
            val head = contract.computeDeckWindow(activeIndex = 0, totalCount = total)
            assertEquals(0, head.centerIndex)
            assertEquals(0..2, head.visibleIndices)
            assertEquals(0..4, head.prefetchIndices)
            assertEquals(total, head.totalCount)
            assertTrue("可见窗口不得超过 5 张", head.visibleIndices.count() <= 5)
            assertTrue("预取窗口不得超过 9 张", head.prefetchIndices.count() <= 9)

            // 中段焦点
            val midIdx = total / 2
            val mid = contract.computeDeckWindow(activeIndex = midIdx, totalCount = total)
            assertEquals(midIdx, mid.centerIndex)
            assertEquals((midIdx - 2)..(midIdx + 2), mid.visibleIndices)
            assertEquals((midIdx - 4)..(midIdx + 4), mid.prefetchIndices)
            assertEquals(5, mid.visibleIndices.count())
            assertEquals(9, mid.prefetchIndices.count())

            // 队尾边界
            val tailIdx = total - 1
            val tail = contract.computeDeckWindow(activeIndex = tailIdx, totalCount = total)
            assertEquals(tailIdx, tail.centerIndex)
            assertEquals((tailIdx - 2)..tailIdx, tail.visibleIndices)
            assertEquals((tailIdx - 4)..tailIdx, tail.prefetchIndices)
            assertEquals(3, tail.visibleIndices.count())
            assertEquals(5, tail.prefetchIndices.count())

            // 负数与越界索引安全钳位
            val neg = contract.computeDeckWindow(activeIndex = -99, totalCount = total)
            assertEquals(0, neg.centerIndex)
            assertEquals(0..2, neg.visibleIndices)

            val overflow = contract.computeDeckWindow(activeIndex = total + 999, totalCount = total)
            assertEquals(tailIdx, overflow.centerIndex)
            assertEquals((tailIdx - 2)..tailIdx, overflow.visibleIndices)
        }
    }

    @Test
    fun computeDeckWindowHandlesEmptySingleAndSmallGalleryBoundaries() {
        // 空库
        val empty = contract.computeDeckWindow(activeIndex = 0, totalCount = 0)
        assertEquals(0, empty.centerIndex)
        assertTrue(empty.visibleIndices.isEmpty())
        assertTrue(empty.prefetchIndices.isEmpty())
        assertEquals(0, empty.totalCount)

        // 负数总数防御
        val negTotal = contract.computeDeckWindow(activeIndex = 2, totalCount = -5)
        assertTrue(negTotal.visibleIndices.isEmpty())
        assertTrue(negTotal.prefetchIndices.isEmpty())
        assertEquals(0, negTotal.totalCount)

        // 单卡
        val single = contract.computeDeckWindow(activeIndex = 0, totalCount = 1)
        assertEquals(0, single.centerIndex)
        assertEquals(0..0, single.visibleIndices)
        assertEquals(0..0, single.prefetchIndices)
        assertEquals(1, single.visibleIndices.count())

        // 3 张小图库
        val three = contract.computeDeckWindow(activeIndex = 1, totalCount = 3)
        assertEquals(1, three.centerIndex)
        assertEquals(0..2, three.visibleIndices)
        assertEquals(0..2, three.prefetchIndices)

        // 负数半径自动防御
        val negRadius = contract.computeDeckWindow(
            activeIndex = 10,
            totalCount = 50,
            visibleRadius = -3,
            prefetchRadius = -1,
        )
        assertEquals(10..10, negRadius.visibleIndices)
        assertEquals(10..10, negRadius.prefetchIndices)
    }

    @Test
    fun resolveRecordIndexByIdProvidesConstantTimeLookup() {
        val records = List(2000) { idx ->
            MemoryRecord(
                id = "mem_$idx",
                photoPath = "/tmp/photos/shot_$idx.jpg",
                note = "",
                location = "",
                timestampMillis = 1_735_300_000_000L + idx * 1000L,
            )
        }
        val idIndexMap = contract.buildRecordIdIndexMap(records)
        assertEquals(2000, idIndexMap.size)
        assertEquals(0, contract.resolveRecordIndexById(idIndexMap, "mem_0"))
        assertEquals(999, contract.resolveRecordIndexById(idIndexMap, "mem_999"))
        assertEquals(1999, contract.resolveRecordIndexById(idIndexMap, "mem_1999"))
        assertNull(contract.resolveRecordIndexById(idIndexMap, "missing_id"))
        assertNull(contract.resolveRecordIndexById(idIndexMap, null))
        assertNull(contract.resolveRecordIndexById(idIndexMap, "   "))
        assertNull(contract.resolveRecordIndexById(emptyMap(), "mem_0"))
        assertNull(contract.resolveRecordIndexById(mapOf("bad" to -1), "bad"))
    }

    @Test
    fun evaluateStoragePreflightCoversHealthyWarningBlockedAndNegativeDefenses() {
        val mb = GalleryScalabilityContract.BYTES_PER_MIB

        // 1. 健康（>= 64 MB）
        val healthy = contract.evaluateStoragePreflight(
            availableBytes = 128L * mb,
            requiredBytes = GalleryScalabilityContract.MIN_CAPTURE_FREE_BYTES,
        )
        assertEquals(StorageHealthLevel.HEALTHY, healthy.level)
        assertTrue(healthy.canProceed)
        assertNull(healthy.userMessage)
        assertEquals(128L * mb, healthy.availableBytes)
        assertEquals(24L * mb, healthy.requiredBytes)

        // 精确 64 MB 临界值 -> 健康
        val exactWarningBoundary = contract.evaluateStoragePreflight(
            availableBytes = GalleryScalabilityContract.LOW_STORAGE_WARNING_BYTES,
            requiredBytes = GalleryScalabilityContract.MIN_CAPTURE_FREE_BYTES,
        )
        assertEquals(StorageHealthLevel.HEALTHY, exactWarningBoundary.level)
        assertTrue(exactWarningBoundary.canProceed)
        assertNull(exactWarningBoundary.userMessage)

        // 2. 低空间温和预警（24 MB <= available < 64 MB）
        val warning = contract.evaluateStoragePreflight(
            availableBytes = 40L * mb,
            requiredBytes = GalleryScalabilityContract.MIN_CAPTURE_FREE_BYTES,
        )
        assertEquals(StorageHealthLevel.LOW_WARNING, warning.level)
        assertTrue(warning.canProceed)
        assertNotNull(warning.userMessage)
        assertTrue(warning.userMessage!!.contains("40 MB"))

        // 精确 24 MB 临界值 -> 允许拍摄但进入 LOW_WARNING
        val exactCaptureBoundary = contract.evaluateStoragePreflight(
            availableBytes = GalleryScalabilityContract.MIN_CAPTURE_FREE_BYTES,
            requiredBytes = GalleryScalabilityContract.MIN_CAPTURE_FREE_BYTES,
        )
        assertEquals(StorageHealthLevel.LOW_WARNING, exactCaptureBoundary.level)
        assertTrue(exactCaptureBoundary.canProceed)

        // 3. 严重不足拦截（available < required）
        val blocked = contract.evaluateStoragePreflight(
            availableBytes = 12L * mb,
            requiredBytes = GalleryScalabilityContract.MIN_CAPTURE_FREE_BYTES,
        )
        assertEquals(StorageHealthLevel.CRITICAL_BLOCKED, blocked.level)
        assertFalse(blocked.canProceed)
        assertEquals(GalleryScalabilityContract.CRITICAL_STORAGE_USER_MESSAGE, blocked.userMessage)

        // 4. 负数与 0 字节安全防御
        val zeroBytes = contract.evaluateStoragePreflight(
            availableBytes = 0L,
            requiredBytes = GalleryScalabilityContract.MIN_CAPTURE_FREE_BYTES,
        )
        assertEquals(StorageHealthLevel.CRITICAL_BLOCKED, zeroBytes.level)
        assertFalse(zeroBytes.canProceed)
        assertEquals(0L, zeroBytes.availableBytes)

        val negativeAvailable = contract.evaluateStoragePreflight(
            availableBytes = -1024L,
            requiredBytes = GalleryScalabilityContract.MIN_CAPTURE_FREE_BYTES,
        )
        assertEquals(StorageHealthLevel.CRITICAL_BLOCKED, negativeAvailable.level)
        assertFalse(negativeAvailable.canProceed)
        assertEquals(0L, negativeAvailable.availableBytes)

        val negativeRequired = contract.evaluateStoragePreflight(
            availableBytes = 100L * mb,
            requiredBytes = -500L,
        )
        assertEquals(StorageHealthLevel.HEALTHY, negativeRequired.level)
        assertTrue(negativeRequired.canProceed)
        assertEquals(0L, negativeRequired.requiredBytes)
    }

    @Test
    fun estimateBatchImportRequiredBytesAndFormatMegabytesLabelFollowSpecAndCopyRedlines() {
        val mb = GalleryScalabilityContract.BYTES_PER_MIB
        assertEquals(0L, contract.estimateBatchImportRequiredBytes(0))
        assertEquals(0L, contract.estimateBatchImportRequiredBytes(-4))
        assertEquals(24L * mb, contract.estimateBatchImportRequiredBytes(1))
        assertEquals(96L * mb, contract.estimateBatchImportRequiredBytes(10))
        assertEquals(176L * mb, contract.estimateBatchImportRequiredBytes(20))

        // 批量导入空间估算与预检联动：10 张需 96 MB，仅有 80 MB 时必须阻断
        val batchBlocked = contract.evaluateStoragePreflight(
            availableBytes = 80L * mb,
            requiredBytes = contract.estimateBatchImportRequiredBytes(10),
        )
        assertEquals(StorageHealthLevel.CRITICAL_BLOCKED, batchBlocked.level)
        assertFalse(batchBlocked.canProceed)

        // formatMegabytesLabel 等宽 tnum 友好且严禁出现 /100
        assertEquals("0 MB", contract.formatMegabytesLabel(-999L))
        assertEquals("0 MB", contract.formatMegabytesLabel(0L))
        assertEquals("24 MB", contract.formatMegabytesLabel(24L * mb))
        assertEquals("64 MB", contract.formatMegabytesLabel(64L * mb))
        assertEquals("1024 MB", contract.formatMegabytesLabel(1024L * mb))

        // 中文文案红线检查
        val messages = listOf(
            GalleryScalabilityContract.CRITICAL_STORAGE_USER_MESSAGE,
            GalleryScalabilityContract.CRITICAL_BATCH_IMPORT_USER_MESSAGE,
            contract.evaluateStoragePreflight(40L * mb, 24L * mb).userMessage.orEmpty(),
            contract.formatMegabytesLabel(100L * mb),
        )
        val forbiddenCopy = listOf("/100", "乌丝栏", "宣纸", "朱砂", "跋文", "展签", "入馆", "合匣", "第一次", "初次", "首次")
        for (msg in messages) {
            assertTrue("文案不应为空", msg.isNotBlank())
            for (bad in forbiddenCopy) {
                assertFalse("文案不得包含禁用词 '$bad': $msg", msg.contains(bad))
            }
        }
    }

    @Test
    fun photoAmbientColorExtractorUsesBounded24EntryLruCache() {
        PhotoAmbientColorExtractor.clearCache()
        try {
            assertEquals(24, PhotoAmbientColorExtractor.MAX_CACHE_ENTRIES)
            val samplePalette = PhotoAmbientPalette(
                primaryColor = Color(0xFF443322),
                secondaryColor = Color(0xFF223344),
                accentGlowColor = Color(0xFF665544),
            )
            // 连续写入 500 张照片的色板，缓存条目数必须始终封顶在 24 条以内
            for (i in 0 until 500) {
                PhotoAmbientColorExtractor.putCached("rec_$i", samplePalette)
                assertTrue(
                    "LRU 缓存条目不得超过 24，实际=${PhotoAmbientColorExtractor.cachedEntryCount()}",
                    PhotoAmbientColorExtractor.cachedEntryCount() <= 24,
                )
            }
            assertEquals(24, PhotoAmbientColorExtractor.cachedEntryCount())
            assertNull("最早的条目 rec_0 应已被 LRU 淘汰", PhotoAmbientColorExtractor.getCached("rec_0"))
            assertNotNull("最近的条目 rec_499 应保留在缓存中", PhotoAmbientColorExtractor.getCached("rec_499"))

            // 访问 rec_476 刷新其 LRU 活跃度后，再插入新条目 rec_500，rec_476 不应被淘汰
            assertNotNull(PhotoAmbientColorExtractor.getCached("rec_476"))
            PhotoAmbientColorExtractor.putCached("rec_500", samplePalette)
            assertEquals(24, PhotoAmbientColorExtractor.cachedEntryCount())
            assertNotNull("被最近访问过的 rec_476 应保留在 LRU 中", PhotoAmbientColorExtractor.getCached("rec_476"))
            assertNull("次旧未访问的 rec_477 应被淘汰", PhotoAmbientColorExtractor.getCached("rec_477"))
        } finally {
            PhotoAmbientColorExtractor.clearCache()
        }
    }

    @Test
    fun memoryRepositoryHandles500RecordsSerializationAtomicPersistenceAndO1Lookup() {
        val tempDir = Files.createTempDirectory("life_camera_scale_500").toFile()
        try {
            val storeFile = File(tempDir, "memories_index.json")
            val backupFile = File(tempDir, "memories_index.json.bak")
            val prefs = InMemoryPrefs()
            val repo = MemoryRepository(
                prefs = prefs,
                storeFile = storeFile,
                backupFile = backupFile,
                pruneInvalidRecordsOnLoad = false,
            )

            val records = List(500) { idx ->
                MemoryRecord(
                    id = "scale_$idx",
                    photoPath = "/tmp/photos/scale_$idx.jpg",
                    note = if (idx % 10 == 0) "黄昏散步 #$idx" else "",
                    location = if (idx % 5 == 0) "上海" else "",
                    timestampMillis = 1_735_000_000_000L + idx * 60_000L,
                    stampText = "2026.12.29 · 35MM",
                    title = "瞬间 $idx",
                )
            }
            val initialStore = PersistedStore(memories = records)
            repo.save(initialStore)

            // 验证 StateFlow 与 id -> index 不可变映射立即可用且 O(1) 精准命中
            assertEquals(500, repo.storeFlow.value.memories.size)
            assertEquals(500, repo.idIndexMapFlow.value.size)
            assertEquals(0, repo.findIndexById("scale_0"))
            assertEquals(250, repo.findIndexById("scale_250"))
            assertEquals(499, repo.findIndexById("scale_499"))
            assertNull(repo.findIndexById("non_existent"))

            // 增量更新第 321 条记录并验证原位更新 + 原子持久化 + 索引一致
            val updated321 = records[321].copy(title = "海边落日", frameStyle = MemoryRecord.FRAME_STYLE_WALNUT)
            val afterUpdate = repo.updateMemory(updated321)
            assertEquals(500, afterUpdate.memories.size)
            assertEquals("海边落日", afterUpdate.memories[321].title)
            assertEquals(321, repo.findIndexById("scale_321"))

            // 去重写入：重复调用相同内容 updateMemory 不会抛错且保持一致
            val deduped = repo.updateMemory(updated321)
            assertEquals(500, deduped.memories.size)

            // 模拟重启：全新 MemoryRepository 实例从原子主文件重新加载 500 条记录
            val reloadedRepo = MemoryRepository(
                prefs = prefs,
                storeFile = storeFile,
                backupFile = backupFile,
                pruneInvalidRecordsOnLoad = false,
            )
            val reloaded = reloadedRepo.load()
            assertEquals(500, reloaded.memories.size)
            assertEquals("海边落日", reloaded.memories[321].title)
            assertEquals(321, reloadedRepo.findIndexById("scale_321"))
            assertTrue("主索引文件必须存在且非空", storeFile.exists() && storeFile.length() > 0L)
            assertTrue("滚动 .bak 备份文件在更新后必须存在", backupFile.exists() && backupFile.length() > 0L)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun staticSourceWiringAuditVerifiesFullPipelineIntegrationAndZeroRedlineViolations() {
        val memoryRepoSrc = File("src/main/java/com/lifecamera/app/data/MemoryRepository.kt").readText()
        val photoStorageSrc = File("src/main/java/com/lifecamera/app/data/PhotoStorage.kt").readText()
        val gallerySrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        val mainActivitySrc = File("src/main/java/com/lifecamera/app/MainActivity.kt").readText()
        val cameraHostSrc = File("src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt").readText()

        assertTrue(
            "MemoryRepository 必须暴露 StateFlow 与 idIndexMapFlow 并复用 resolveRecordIndexById",
            memoryRepoSrc.contains("val storeFlow: StateFlow<PersistedStore>") &&
                memoryRepoSrc.contains("val idIndexMapFlow: StateFlow<Map<String, Int>>") &&
                memoryRepoSrc.contains("GalleryScalabilityContract.resolveRecordIndexById"),
        )
        assertTrue(
            "PhotoStorage 必须提供 StatFs 空间查询与单拍/批量导入预检接口",
            photoStorageSrc.contains("fun queryAvailableStorageBytes(") &&
                photoStorageSrc.contains("StatFs(") &&
                photoStorageSrc.contains("fun checkStorageForCapture(") &&
                photoStorageSrc.contains("fun checkStorageForBatchImport("),
        )
        assertTrue(
            "MuseumGalleryScreen 必须接入 GalleryScalabilityContract.computeDeckWindow 与深黑磨砂低空间微胶囊",
            gallerySrc.contains("GalleryScalabilityContract.computeDeckWindow(") &&
                gallerySrc.contains("MuseumStorageGuardCapsuleHost"),
        )
        assertTrue(
            "MainActivity 必须接入 checkStorageForCapture / checkStorageForBatchImport 与 O(1) 索引查找",
            mainActivitySrc.contains("PhotoStorage.checkStorageForCapture(") &&
                mainActivitySrc.contains("PhotoStorage.checkStorageForBatchImport(") &&
                mainActivitySrc.contains("GalleryScalabilityContract.buildRecordIdIndexMap(") &&
                mainActivitySrc.contains("GalleryScalabilityContract.resolveRecordIndexById("),
        )
        assertTrue(
            "DualFormCameraHost 必须在空间不足阻断时调用 session.finishCapture() 释放快门状态机",
            cameraHostSrc.contains("onPreflightCaptureStorage") &&
                cameraHostSrc.contains("PhotoStorage.checkStorageForCapture(") &&
                cameraHostSrc.contains("session.finishCapture()"),
        )

        val auditedSources = listOf(memoryRepoSrc, photoStorageSrc, gallerySrc, mainActivitySrc, cameraHostSrc)
        for (src in auditedSources) {
            assertFalse("严禁 fadeIn(", src.contains("fadeIn("))
            assertFalse("严禁 fadeOut(", src.contains("fadeOut("))
            assertFalse("严禁 Crossfade(", src.contains("Crossfade("))
            assertFalse("严禁 /100", src.contains("/100"))
        }
    }

    private class InMemoryPrefs : SharedPreferences {
        private val map = LinkedHashMap<String, Any?>()

        override fun getAll(): MutableMap<String, *> = LinkedHashMap(map)
        override fun getString(key: String?, defValue: String?): String? = map[key] as? String ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = defValues
        override fun getInt(key: String?, defValue: Int): Int = map[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = map[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = map[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = map[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = map.containsKey(key)
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = LinkedHashMap<String, Any?>()
            private var clearAll = false
            override fun putString(key: String?, value: String?): SharedPreferences.Editor {
                if (key != null) pending[key] = value
                return this
            }
            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = this
            override fun putInt(key: String?, value: Int): SharedPreferences.Editor {
                if (key != null) pending[key] = value
                return this
            }
            override fun putLong(key: String?, value: Long): SharedPreferences.Editor {
                if (key != null) pending[key] = value
                return this
            }
            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor {
                if (key != null) pending[key] = value
                return this
            }
            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor {
                if (key != null) pending[key] = value
                return this
            }
            override fun remove(key: String?): SharedPreferences.Editor {
                if (key != null) pending[key] = null
                return this
            }
            override fun clear(): SharedPreferences.Editor {
                clearAll = true
                return this
            }
            override fun commit(): Boolean {
                apply()
                return true
            }
            override fun apply() {
                if (clearAll) map.clear()
                for ((k, v) in pending) {
                    if (v == null) map.remove(k) else map[k] = v
                }
            }
        }
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    }
}
