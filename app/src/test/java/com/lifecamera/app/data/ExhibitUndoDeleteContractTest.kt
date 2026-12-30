package com.lifecamera.app.data

import android.content.SharedPreferences
import com.lifecamera.app.ui.theme.ContrastTypographyContract
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ExhibitUndoDeleteContractTest {

    private val contract = ExhibitUndoDeleteContract

    @Test
    fun schedulePendingDeletionCreatesTicketAndCommitsPreviousPendingOnRapidDeletes() {
        val first = contract.schedulePendingDeletion(
            recordId = "rec_1",
            originalIndex = 2,
            photoPath = "/app/files/photos/shot_1.jpg",
            nowMs = 10_000L,
        )
        assertEquals("rec_1", first.pending.recordId)
        assertEquals(2, first.pending.originalIndex)
        assertEquals("/app/files/photos/shot_1.jpg", first.pending.photoPath)
        assertEquals(10_000L, first.pending.requestedAtMs)
        assertEquals(10_000L + ExhibitUndoDeleteContract.UNDO_WINDOW_MS, first.pending.expiresAtMs)
        assertNull("首次删除不存在前一个待删项", first.previousPathToCommitNow)
        assertNull(first.previousRecordIdToCommitNow)

        // 连续删除第二张时，必须立刻输出第一张的路径与 ID 供立即物理删除，绝不泄漏
        val second = contract.schedulePendingDeletion(
            recordId = "rec_2",
            originalIndex = -3,
            photoPath = "/app/files/photos/shot_2.jpg",
            nowMs = 11_200L,
            existingPending = first.pending,
        )
        assertEquals("rec_2", second.pending.recordId)
        assertEquals("负数原始索引必须安全钳位至 0", 0, second.pending.originalIndex)
        assertEquals("/app/files/photos/shot_2.jpg", second.pending.photoPath)
        assertEquals(11_200L + 4500L, second.pending.expiresAtMs)
        assertEquals("/app/files/photos/shot_1.jpg", second.previousPathToCommitNow)
        assertEquals("rec_1", second.previousRecordIdToCommitNow)

        // 同路径防误删：若前项与新项指向同一路径，绝不可把新项所需原图立刻删掉
        val samePath = contract.schedulePendingDeletion(
            recordId = "rec_3",
            originalIndex = 0,
            photoPath = "/app/files/photos/shot_2.jpg",
            nowMs = 12_000L,
            existingPending = second.pending,
        )
        assertNull("同路径新待删项不得输出旧路径立即删除", samePath.previousPathToCommitNow)
        assertEquals("rec_2", samePath.previousRecordIdToCommitNow)

        // 溢出防御：nowMs 接近 Long.MAX_VALUE 时不得回绕为负数
        val overflowSafe = contract.schedulePendingDeletion(
            recordId = "rec_max",
            originalIndex = 1,
            photoPath = "/app/files/photos/shot_max.jpg",
            nowMs = Long.MAX_VALUE - 100L,
            windowMs = 4500L,
        )
        assertEquals(Long.MAX_VALUE, overflowSafe.pending.expiresAtMs)
    }

    @Test
    fun computeRemainingFractionHandlesProgressExpirationZeroWindowAndClockRollback() {
        val pending = PendingExhibitDeletion(
            recordId = "rec_a",
            originalIndex = 1,
            photoPath = "/photos/a.jpg",
            requestedAtMs = 10_000L,
            expiresAtMs = 14_500L,
        )

        // 起始时刻 -> 1f
        assertEquals(1f, contract.computeRemainingFraction(pending, nowMs = 10_000L), 1e-5f)
        // 中点时刻 -> 0.5f
        assertEquals(0.5f, contract.computeRemainingFraction(pending, nowMs = 12_250L), 1e-5f)
        // 临近到期 -> 单调递减且有限
        val nearEnd = contract.computeRemainingFraction(pending, nowMs = 14_050L)
        assertEquals(0.1f, nearEnd, 1e-4f)
        assertTrue(nearEnd.isFinite() && nearEnd in 0f..1f)
        // 精确到期与超时 -> 0f
        assertEquals(0f, contract.computeRemainingFraction(pending, nowMs = 14_500L), 1e-5f)
        assertEquals(0f, contract.computeRemainingFraction(pending, nowMs = 20_000L), 1e-5f)
        assertTrue(contract.isExpired(pending, nowMs = 14_500L))
        assertFalse(contract.isExpired(pending, nowMs = 14_499L))

        // 时钟回拨（nowMs < requestedAtMs）-> 安全返回 1f，绝不越界
        val rollbackFraction = contract.computeRemainingFraction(pending, nowMs = 5_000L)
        assertEquals(1f, rollbackFraction, 1e-5f)
        assertTrue(rollbackFraction.isFinite())

        // 零窗口或反转窗口 -> 安全返回 0f 且判定已过期
        val zeroWindow = PendingExhibitDeletion("rec_z", 0, "/p/z.jpg", 10_000L, 10_000L)
        val invertedWindow = PendingExhibitDeletion("rec_i", 0, "/p/i.jpg", 10_000L, 9_000L)
        assertEquals(0f, contract.computeRemainingFraction(zeroWindow, nowMs = 10_000L), 1e-5f)
        assertEquals(0f, contract.computeRemainingFraction(invertedWindow, nowMs = 9_500L), 1e-5f)
        assertTrue(contract.isExpired(zeroWindow, nowMs = 10_000L))
        assertTrue(contract.isExpired(invertedWindow, nowMs = 9_500L))
    }

    @Test
    fun computeRestoreIndexClampsSafelyAcrossBoundaries() {
        assertEquals(0, contract.computeRestoreIndex(originalIndex = 0, currentListSize = 0))
        assertEquals(0, contract.computeRestoreIndex(originalIndex = 5, currentListSize = 0))
        assertEquals(0, contract.computeRestoreIndex(originalIndex = -4, currentListSize = 3))
        assertEquals(2, contract.computeRestoreIndex(originalIndex = 2, currentListSize = 5))
        assertEquals(5, contract.computeRestoreIndex(originalIndex = 5, currentListSize = 5))
        assertEquals(5, contract.computeRestoreIndex(originalIndex = 99, currentListSize = 5))
        assertEquals(0, contract.computeRestoreIndex(originalIndex = 3, currentListSize = -2))
    }

    @Test
    fun findOrphanPhotoPathsProtectsReferencedPendingFreshAndIndexBackupFiles() {
        val nowMs = 1_700_000_000_000L
        val oldTime = nowMs - ExhibitUndoDeleteContract.DEFAULT_ORPHAN_MIN_AGE_MS - 60_000L
        val freshTime = nowMs - 2 * 60_000L // 2 分钟前，位于 10 分钟保护窗内
        val futureTime = nowMs + 60_000L // 时钟回拨/未来时间戳

        val referencedPhoto = "/app/files/photos/shot_active.jpg"
        val pendingPhoto = "/app/files/photos/shot_pending_undo.jpg"
        val freshTempPhoto = "/app/files/photos/shot_capturing.tmp"
        val futurePhoto = "/app/files/photos/shot_future.jpg"
        val missingMtimePhoto = "/app/files/photos/shot_no_mtime.jpg"
        val indexJson = "/app/files/photos/memories_index.json"
        val backupFile = "/app/files/photos/memories_index.json.bak"
        val indexTmpFile = "/app/files/photos/memories_index.json.tmp"
        val bakTmpFile = "/app/files/photos/memories_index.json.bak.tmp"
        val hiddenDotFile = "/app/files/photos/.nomedia"
        val traversalPath = "/app/files/photos/../store/secret.jpg"

        val orphanJpg = "/app/files/photos/orphan_old.jpg"
        val orphanJpegUpper = "/app/files/photos/ORPHAN_OLD.JPEG"
        val orphanPng = "/app/files/photos/orphan_old.png"
        val orphanWebp = "/app/files/photos/orphan_old.webp"
        val orphanCropTmp = "/app/files/photos/shot_aborted.jpg.crop.tmp"

        val allFiles = listOf(
            referencedPhoto,
            pendingPhoto,
            freshTempPhoto,
            futurePhoto,
            missingMtimePhoto,
            indexJson,
            backupFile,
            indexTmpFile,
            bakTmpFile,
            hiddenDotFile,
            traversalPath,
            orphanJpg,
            orphanJpg, // 重复路径应自动去重
            orphanJpegUpper,
            orphanPng,
            orphanWebp,
            orphanCropTmp,
        )

        val mtimeMap = mapOf(
            referencedPhoto to oldTime,
            pendingPhoto to oldTime,
            freshTempPhoto to freshTime,
            futurePhoto to futureTime,
            indexJson to oldTime,
            backupFile to oldTime,
            indexTmpFile to oldTime,
            bakTmpFile to oldTime,
            hiddenDotFile to oldTime,
            traversalPath to oldTime,
            orphanJpg to oldTime,
            orphanJpegUpper to oldTime,
            orphanPng to oldTime,
            orphanWebp to oldTime,
            orphanCropTmp to oldTime,
        )

        val orphans = contract.findOrphanPhotoPaths(
            allFilesInPhotosDir = allFiles,
            referencedPaths = setOf(referencedPhoto),
            pendingDeletePaths = setOf(pendingPhoto),
            fileLastModifiedMs = mtimeMap,
            nowMs = nowMs,
        )

        assertEquals(
            listOf(orphanJpg, orphanJpegUpper, orphanPng, orphanWebp, orphanCropTmp),
            orphans,
        )
        assertFalse("活跃引用文件严禁清理", referencedPhoto in orphans)
        assertFalse("撤销窗内待删文件严禁清理", pendingPhoto in orphans)
        assertFalse("10 分钟内新文件严禁清理", freshTempPhoto in orphans)
        assertFalse("时钟回拨/未来时间文件严禁清理", futurePhoto in orphans)
        assertFalse("缺失修改时间文件严禁清理", missingMtimePhoto in orphans)
        assertFalse("索引 JSON 严禁清理", indexJson in orphans)
        assertFalse(".bak 备份文件严禁清理", backupFile in orphans)
        assertFalse(".json.tmp 索引临时文件严禁清理", indexTmpFile in orphans)
        assertFalse(".bak.tmp 备份临时文件严禁清理", bakTmpFile in orphans)
        assertFalse("路径穿越文件严禁清理", traversalPath in orphans)
    }

    @Test
    fun repositoryTwoStageCommitRestoreAndPhotoStorageSweepWorkEndToEndOnDisk() {
        val tempRoot = Files.createTempDirectory("undo_delete_repo_test").toFile()
        try {
            val photosDir = File(tempRoot, "photos").apply { mkdirs() }
            val storeDir = File(tempRoot, "store").apply { mkdirs() }
            val primaryFile = File(storeDir, "memories_index.json")
            val backupFile = File(storeDir, "memories_index.json.bak")

            val photoA = File(photosDir, "shot_a.jpg").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
            val photoB = File(photosDir, "shot_b.jpg").apply { writeBytes(byteArrayOf(5, 6, 7, 8)) }
            val photoC = File(photosDir, "shot_c.jpg").apply { writeBytes(byteArrayOf(9, 10, 11, 12)) }
            val oldOrphan = File(photosDir, "orphan_stale.jpg").apply { writeBytes(byteArrayOf(13, 14)) }
            val freshOrphan = File(photosDir, "fresh_capture.tmp").apply { writeBytes(byteArrayOf(15, 16)) }
            val strayIndexJson = File(photosDir, "memories_index.json").apply { writeText("{}") }
            val strayBak = File(photosDir, "memories_index.json.bak").apply { writeText("{}") }

            val nowMs = System.currentTimeMillis()
            val staleTimestamp = nowMs - ExhibitUndoDeleteContract.DEFAULT_ORPHAN_MIN_AGE_MS - 120_000L
            oldOrphan.setLastModified(staleTimestamp)
            photoA.setLastModified(staleTimestamp)
            photoB.setLastModified(staleTimestamp)
            photoC.setLastModified(staleTimestamp)
            strayIndexJson.setLastModified(staleTimestamp)
            strayBak.setLastModified(staleTimestamp)
            freshOrphan.setLastModified(nowMs - 30_000L)

            val repo = MemoryRepository(
                prefs = FakeSharedPreferences(),
                photosDir = photosDir,
                storeFile = primaryFile,
                backupFile = backupFile,
                pruneInvalidRecordsOnLoad = true,
            )

            val recA = MemoryRecord("id_a", photoA.absolutePath, "A", "", 1000L)
            val recB = MemoryRecord("id_b", photoB.absolutePath, "B", "", 2000L)
            val recC = MemoryRecord("id_c", photoC.absolutePath, "C", "", 3000L)
            repo.save(PersistedStore(memories = listOf(recA, recB, recC)))

            // 1. 孤立文件清扫：保留活跃引用、pendingDelete、10 分钟内新文件、JSON/.bak，仅清理过期孤立图片
            val sweptCount = runBlocking {
                PhotoStorage.sweepOrphanPhotoFiles(
                    photosDir = photosDir,
                    referencedPaths = setOf(photoA.absolutePath, photoC.absolutePath),
                    pendingPaths = setOf(photoB.absolutePath),
                    nowMs = nowMs,
                )
            }
            assertEquals("应仅清扫 1 个过期孤立文件", 1, sweptCount)
            assertFalse("过期孤立图片应被删除", oldOrphan.exists())
            assertTrue("活跃照片 A 应完好保留", photoA.exists())
            assertTrue("待删撤销窗内照片 B 应完好保留", photoB.exists())
            assertTrue("活跃照片 C 应完好保留", photoC.exists())
            assertTrue("10 分钟保护窗内临时文件应完好保留", freshOrphan.exists())
            assertTrue("索引 JSON 应完好保留", strayIndexJson.exists())
            assertTrue(".bak 备份应完好保留", strayBak.exists())

            // 2. 两阶段最终提交删除 B：物理文件与原子索引同步清除
            val afterCommit = repo.commitPendingDeletion("id_b", photoB.absolutePath)
            assertEquals(listOf("id_a", "id_c"), afterCommit.memories.map { it.id })
            assertFalse("提交删除后 B 物理文件应彻底清除", photoB.exists())
            assertTrue("原子索引主文件应保持完好", primaryFile.exists() && primaryFile.length() > 0L)

            // 3. 原位撤销恢复：将新记录精准插入原索引 1
            val photoBRestored = File(photosDir, "shot_b_restored.jpg").apply { writeBytes(byteArrayOf(7, 8, 9)) }
            val restoredRecord = recB.copy(photoPath = photoBRestored.absolutePath)
            val afterRestore = repo.restoreMemoryAtIndex(restoredRecord, targetIndex = 1)
            assertEquals(listOf("id_a", "id_b", "id_c"), afterRestore.memories.map { it.id })
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun undoCapsuleColorPaletteMeetsWcagAaaContrast() {
        val capsuleBgArgb = 0xFF0A0B10.toInt()
        assertTrue(
            "撤销胶囊正文『已移出画廊』必须满足 WCAG AAA 对比度",
            ContrastTypographyContract.meetsWcagAaaNormalText(
                fgArgb = ContrastTypographyContract.GALLERY_TEXT_PRIMARY_ARGB,
                bgArgb = capsuleBgArgb,
            ),
        )
        assertTrue(
            "撤销胶囊暖金『撤销』按钮必须满足 WCAG AAA 对比度",
            ContrastTypographyContract.meetsWcagAaaNormalText(
                fgArgb = ContrastTypographyContract.BRASS_PLAQUE_TEXT_ARGB,
                bgArgb = capsuleBgArgb,
            ),
        )
    }

    @Test
    fun staticSourceAuditVerifiesWiringAndRedlineCompliance() {
        val mainActivitySrc = File("src/main/java/com/lifecamera/app/MainActivity.kt").readText()
        val gallerySrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        val detailSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").readText()
        val repoSrc = File("src/main/java/com/lifecamera/app/data/MemoryRepository.kt").readText()
        val storageSrc = File("src/main/java/com/lifecamera/app/data/PhotoStorage.kt").readText()
        val contractSrc = File("src/main/java/com/lifecamera/app/data/ExhibitUndoDeleteContract.kt").readText()

        // MainActivity 接线校验
        assertTrue(
            "MainActivity 必须接入 ExhibitUndoDeleteContract.schedulePendingDeletion",
            mainActivitySrc.contains("ExhibitUndoDeleteContract.schedulePendingDeletion("),
        )
        assertTrue(
            "MainActivity 必须接入 ExhibitUndoDeleteContract.computeRestoreIndex",
            mainActivitySrc.contains("ExhibitUndoDeleteContract.computeRestoreIndex("),
        )
        assertTrue(
            "MainActivity 必须在 ON_STOP 与 ON_DESTROY 提交待删展品",
            mainActivitySrc.contains("Lifecycle.Event.ON_STOP") &&
                mainActivitySrc.contains("Lifecycle.Event.ON_DESTROY") &&
                mainActivitySrc.contains("commitPendingDeletionNow()"),
        )
        assertTrue(
            "MainActivity 必须在首屏加载后延迟触发 PhotoStorage.sweepOrphanPhotoFiles",
            mainActivitySrc.contains("PhotoStorage.sweepOrphanPhotoFiles("),
        )

        // PhotoStorage 与 MemoryRepository 接线校验
        assertTrue(
            "PhotoStorage 必须实现 sweepOrphanPhotoFiles 并委托 ExhibitUndoDeleteContract.findOrphanPhotoPaths",
            storageSrc.contains("suspend fun sweepOrphanPhotoFiles(") &&
                storageSrc.contains("ExhibitUndoDeleteContract.findOrphanPhotoPaths(") &&
                storageSrc.contains("runSuspendCatching"),
        )
        assertTrue(
            "MemoryRepository 必须提供 commitPendingDeletionAsync 与 restoreMemoryAtIndexAsync",
            repoSrc.contains("suspend fun commitPendingDeletionAsync(") &&
                repoSrc.contains("suspend fun restoreMemoryAtIndexAsync("),
        )

        // MuseumGalleryScreen 撤销胶囊规范校验
        assertTrue(
            "MuseumGalleryScreen 必须挂载深黑磨砂撤销胶囊并包含『已移出画廊』与『撤销』",
            gallerySrc.contains("MuseumUndoDeleteCapsuleHost") &&
                gallerySrc.contains("已移出画廊") &&
                gallerySrc.contains("\"撤销\"") &&
                gallerySrc.contains("ExhibitUndoDeleteContract.computeRemainingFraction("),
        )
        assertTrue(
            "MuseumGalleryScreen 撤销按钮必须通过 minimumInteractiveComponentSize 满足 >= 48dp 热区与 TalkBack 语义",
            gallerySrc.contains("minimumInteractiveComponentSize()") &&
                gallerySrc.contains("1.5.dp") &&
                gallerySrc.contains("撤销移除"),
        )
        assertNotNull(detailSrc)

        // 红线守卫：所有新增/修改源码严禁出现禁用过渡 API、/100 或老气违禁文案
        val forbiddenTokens = listOf("fadeIn(", "fadeOut(", "Crossfade(", "/100")
        val auditedSources = mapOf(
            "ExhibitUndoDeleteContract.kt" to contractSrc,
            "MemoryRepository.kt" to repoSrc,
            "PhotoStorage.kt" to storageSrc,
            "MainActivity.kt" to mainActivitySrc,
            "MuseumGalleryScreen.kt" to gallerySrc,
            "MuseumExhibitDetailScreen.kt" to detailSrc,
        )
        for ((name, src) in auditedSources) {
            for (token in forbiddenTokens) {
                assertFalse("$name 严禁包含禁用红线标记 $token", src.contains(token))
            }
        }
    }

    private class FakeSharedPreferences : SharedPreferences {
        private val map = LinkedHashMap<String, Any?>()
        override fun getAll(): MutableMap<String, *> = LinkedHashMap(map)
        override fun getString(key: String?, defValue: String?): String? = map[key] as? String ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = defValues
        override fun getInt(key: String?, defValue: Int): Int = map[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = map[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = map[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = map[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = map.containsKey(key)
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val staged = LinkedHashMap<String, Any?>()
            private var clearAll = false
            override fun putString(key: String?, value: String?) = apply { if (key != null) staged[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = this
            override fun putInt(key: String?, value: Int) = apply { if (key != null) staged[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) staged[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) staged[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) staged[key] = value }
            override fun remove(key: String?) = apply { if (key != null) staged[key] = null }
            override fun clear() = apply { clearAll = true }
            override fun commit(): Boolean {
                if (clearAll) map.clear()
                staged.forEach { (k, v) -> if (v == null) map.remove(k) else map[k] = v }
                return true
            }
            override fun apply() {
                commit()
            }
        }
    }
}
