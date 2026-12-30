package com.lifecamera.app.ui.perf

import com.lifecamera.app.data.PaperJournalStorage
import com.lifecamera.app.ui.journal.PaperJournalDocument
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * 冷启动零主线程阻塞与分级内存压力全域自愈契约（[AppColdStartAndMemoryPressureContract]）单元测试：
 * 1. 验证各档位 `TRIM_MEMORY_*` 分级释放计划的单调性、幂等性与非法/未知 trim level 安全回退；
 * 2. 验证同一 trim level 下的前后台差异（后台释放不弱于前台，后台与 `UI_HIDDEN` 释放微水泥展墙并强释 CameraX）；
 * 3. 验证手账 32 项 LRU 缓存收缩/清空时的脏草稿保护不变量（契约层 + `PaperJournalStorage` 实测不驱逐未落盘脏草稿）；
 * 4. 验证拍照与手账导出前的存储余量护盾（`< 20MB` 阻断、`20MB..64MB` 预警、`>= 64MB` 放行，以及负数/异常输入全量防御）；
 * 5. 验证冷启动延后任务编排计划与源码静态守卫（主线程零同步磁盘 I/O 与全链路无感接入）。
 */
class AppColdStartAndMemoryPressureContractTest {

    @Before
    fun setUp() {
        PaperJournalStorage.clearDirtyDraftMarkers()
        PaperJournalStorage.clearMemoryCache()
    }

    @After
    fun tearDown() {
        PaperJournalStorage.clearDirtyDraftMarkers()
        PaperJournalStorage.clearMemoryCache()
    }

    private fun resolveSourceFile(relativePath: String): File {
        val candidates = listOf(
            File(relativePath),
            File("app/$relativePath"),
            File("../$relativePath"),
            File("../app/$relativePath"),
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("无法定位源码文件：$relativePath（当前目录：${File(".").absolutePath}）")
    }

    private fun assertPlanNotWeakerThan(
        stronger: MemoryTrimActionPlan,
        weaker: MemoryTrimActionPlan,
        label: String,
    ) {
        assertTrue(
            "$label: severity 应单调不减 (${stronger.severity} >= ${weaker.severity})",
            stronger.severity.rank >= weaker.severity.rank,
        )
        assertTrue(
            "$label: coilTrimStrategy 应单调不减",
            stronger.coilTrimStrategy.rank >= weaker.coilTrimStrategy.rank,
        )
        assertTrue(
            "$label: journalCacheAction 应单调不减",
            stronger.journalCacheAction.rank >= weaker.journalCacheAction.rank,
        )
        assertTrue(
            "$label: journalCacheTargetCapacity 应单调不增 (${stronger.journalCacheTargetCapacity} <= ${weaker.journalCacheTargetCapacity})",
            stronger.journalCacheTargetCapacity <= weaker.journalCacheTargetCapacity,
        )
        if (weaker.shouldClearDarkroomPrefetchCache) {
            assertTrue("$label: shouldClearDarkroomPrefetchCache 不得回退", stronger.shouldClearDarkroomPrefetchCache)
        }
        if (weaker.shouldClearMicroCementWallCache) {
            assertTrue("$label: shouldClearMicroCementWallCache 不得回退", stronger.shouldClearMicroCementWallCache)
        }
        if (weaker.shouldForceReleaseCameraSession) {
            assertTrue("$label: shouldForceReleaseCameraSession 不得回退", stronger.shouldForceReleaseCameraSession)
        }
    }

    @Test
    fun runningChainMonotonicityAndIdempotencyInForegroundAndBackground() {
        val runningChain = listOf(
            AppColdStartAndMemoryPressureContract.TRIM_MEMORY_NONE,
            AppColdStartAndMemoryPressureContract.TRIM_MEMORY_RUNNING_MODERATE,
            AppColdStartAndMemoryPressureContract.TRIM_MEMORY_RUNNING_LOW,
            AppColdStartAndMemoryPressureContract.TRIM_MEMORY_RUNNING_CRITICAL,
        )

        for (isForeground in listOf(true, false)) {
            val plans = runningChain.map { level ->
                val planA = computeMemoryTrimActionPlan(level, isAppForeground = isForeground)
                val planB = computeMemoryTrimActionPlan(level, isAppForeground = isForeground)
                assertEquals("相同输入应严格幂等 (level=$level, fg=$isForeground)", planA, planB)
                assertTrue("任何档位均必须保护未落盘脏草稿", planA.preserveDirtyJournalDrafts)
                planA
            }
            for (i in 1 until plans.size) {
                assertPlanNotWeakerThan(
                    stronger = plans[i],
                    weaker = plans[i - 1],
                    label = "runningChain[${runningChain[i - 1]} -> ${runningChain[i]}] (fg=$isForeground)",
                )
            }
        }
    }

    @Test
    fun backgroundChainMonotonicityAndCriticalFullSweep() {
        val bgChain = listOf(
            AppColdStartAndMemoryPressureContract.TRIM_MEMORY_NONE,
            AppColdStartAndMemoryPressureContract.TRIM_MEMORY_UI_HIDDEN,
            AppColdStartAndMemoryPressureContract.TRIM_MEMORY_BACKGROUND,
            AppColdStartAndMemoryPressureContract.TRIM_MEMORY_MODERATE,
            AppColdStartAndMemoryPressureContract.TRIM_MEMORY_COMPLETE,
        )

        val plans = bgChain.map { level ->
            computeMemoryTrimActionPlan(level, isAppForeground = false)
        }
        for (i in 1 until plans.size) {
            assertPlanNotWeakerThan(
                stronger = plans[i],
                weaker = plans[i - 1],
                label = "bgChain[${bgChain[i - 1]} -> ${bgChain[i]}]",
            )
        }

        val criticalPlan = computeMemoryTrimActionPlan(
            trimLevel = AppColdStartAndMemoryPressureContract.TRIM_MEMORY_RUNNING_CRITICAL,
            isAppForeground = true,
            hasDirtyJournalDraft = true,
        )
        assertEquals(MemoryPressureSeverity.CRITICAL, criticalPlan.severity)
        assertEquals(CoilMemoryTrimStrategy.CLEAR_ALL, criticalPlan.coilTrimStrategy)
        assertEquals(JournalLruTrimAction.CLEAR_CLEAN_ENTRIES, criticalPlan.journalCacheAction)
        assertEquals(0, criticalPlan.journalCacheTargetCapacity)
        assertTrue(criticalPlan.shouldClearDarkroomPrefetchCache)
        assertTrue(criticalPlan.shouldClearMicroCementWallCache)
        assertTrue(criticalPlan.shouldForceReleaseCameraSession)
        assertTrue("严重内存告警下仍严守脏草稿保护不变量", criticalPlan.preserveDirtyJournalDrafts)
    }

    @Test
    fun foregroundVsBackgroundDifferencesProtectVisibleWallAndReleaseBackgroundResources() {
        val allLevels = listOf(
            AppColdStartAndMemoryPressureContract.TRIM_MEMORY_NONE,
            AppColdStartAndMemoryPressureContract.TRIM_MEMORY_RUNNING_MODERATE,
            AppColdStartAndMemoryPressureContract.TRIM_MEMORY_RUNNING_LOW,
            AppColdStartAndMemoryPressureContract.TRIM_MEMORY_RUNNING_CRITICAL,
            AppColdStartAndMemoryPressureContract.TRIM_MEMORY_UI_HIDDEN,
            AppColdStartAndMemoryPressureContract.TRIM_MEMORY_BACKGROUND,
            AppColdStartAndMemoryPressureContract.TRIM_MEMORY_MODERATE,
            AppColdStartAndMemoryPressureContract.TRIM_MEMORY_COMPLETE,
        )

        for (level in allLevels) {
            val fg = computeMemoryTrimActionPlan(level, isAppForeground = true)
            val bg = computeMemoryTrimActionPlan(level, isAppForeground = false)
            assertPlanNotWeakerThan(
                stronger = bg,
                weaker = fg,
                label = "后台应不弱于前台 (level=$level)",
            )
        }

        // 前台 RUNNING_LOW 保留正在展示的微水泥展墙纹理，后台 RUNNING_LOW 与 UI_HIDDEN 立即释放展墙纹理（回前台 4 分条静默重建）
        val fgLow = computeMemoryTrimActionPlan(
            AppColdStartAndMemoryPressureContract.TRIM_MEMORY_RUNNING_LOW,
            isAppForeground = true,
        )
        val bgLow = computeMemoryTrimActionPlan(
            AppColdStartAndMemoryPressureContract.TRIM_MEMORY_RUNNING_LOW,
            isAppForeground = false,
        )
        val uiHidden = computeMemoryTrimActionPlan(
            AppColdStartAndMemoryPressureContract.TRIM_MEMORY_UI_HIDDEN,
            isAppForeground = false,
        )

        assertFalse("前台 RUNNING_LOW 保留当前可见微水泥展墙", fgLow.shouldClearMicroCementWallCache)
        assertTrue("前台 RUNNING_LOW 应清理暗房预取并收缩手账 LRU", fgLow.shouldClearDarkroomPrefetchCache)
        assertTrue("前台 RUNNING_LOW 应强释 320ms 延迟窗内相机", fgLow.shouldForceReleaseCameraSession)
        assertEquals(
            AppColdStartAndMemoryPressureContract.MODERATE_JOURNAL_LRU_WATERMARK,
            fgLow.journalCacheTargetCapacity,
        )

        assertTrue("后台 RUNNING_LOW 应清理不可见的微水泥展墙", bgLow.shouldClearMicroCementWallCache)
        assertTrue("后台 RUNNING_LOW 手账水位应比前台更紧", bgLow.journalCacheTargetCapacity < fgLow.journalCacheTargetCapacity)

        assertTrue("TRIM_MEMORY_UI_HIDDEN 应释放预烘焙微水泥展墙", uiHidden.shouldClearMicroCementWallCache)
        assertTrue("TRIM_MEMORY_UI_HIDDEN 应强释延迟窗内 CameraX", uiHidden.shouldForceReleaseCameraSession)
        assertEquals(JournalLruTrimAction.SHRINK_TO_WATERMARK, uiHidden.journalCacheAction)
    }

    @Test
    fun invalidAndUnknownTrimLevelsFallbackSafelyWithoutThrowing() {
        for (invalid in listOf(Int.MIN_VALUE, -999, -1, 0, 1, 4)) {
            val plan = computeMemoryTrimActionPlan(invalid, isAppForeground = true)
            assertEquals(MemoryPressureSeverity.NONE, plan.severity)
            assertFalse("非法/低档位 trimLevel=$invalid 不应误驱逐缓存", plan.hasAnyAction)
            assertEquals(AppColdStartAndMemoryPressureContract.DEFAULT_JOURNAL_LRU_CAPACITY, plan.journalCacheTargetCapacity)
            assertTrue(plan.preserveDirtyJournalDrafts)
        }

        // 未知中间值与超大值确定性归一
        assertEquals(
            AppColdStartAndMemoryPressureContract.TRIM_MEMORY_RUNNING_LOW,
            AppColdStartAndMemoryPressureContract.normalizeTrimLevel(12),
        )
        assertEquals(
            AppColdStartAndMemoryPressureContract.TRIM_MEMORY_UI_HIDDEN,
            AppColdStartAndMemoryPressureContract.normalizeTrimLevel(30),
        )
        val overflowPlan = computeMemoryTrimActionPlan(Int.MAX_VALUE, isAppForeground = false)
        assertEquals(MemoryPressureSeverity.CRITICAL, overflowPlan.severity)
        assertEquals(AppColdStartAndMemoryPressureContract.TRIM_MEMORY_COMPLETE, overflowPlan.normalizedTrimLevel)
        assertTrue(overflowPlan.preserveDirtyJournalDrafts)
    }

    @Test
    fun paperJournalLruTrimNeverEvictsDirtyDraftsUnderModerateOrCriticalPressure() {
        // 写入 20 份缓存文档，将最早的 photo_0 与中间的 photo_7 标记为未落盘脏草稿
        for (i in 0 until 20) {
            val id = "photo_$i"
            val doc = PaperJournalDocument(
                photoId = id,
                updatedAtMillis = (i + 1).toLong() * 1000L,
            )
            PaperJournalStorage.putCachedDocument(id, doc)
        }
        PaperJournalStorage.markDraftDirty("photo_0")
        PaperJournalStorage.markDraftDirty("photo_7")
        assertEquals(20, PaperJournalStorage.cachedEntryCount())
        assertTrue(PaperJournalStorage.hasDirtyDrafts())

        // 1. 中度压力收缩至安全水位（12 项）：仅淘汰干净条目，两份脏草稿纹丝不动
        val fgLowPlan = computeMemoryTrimActionPlan(
            AppColdStartAndMemoryPressureContract.TRIM_MEMORY_RUNNING_LOW,
            isAppForeground = true,
            hasDirtyJournalDraft = true,
        )
        PaperJournalStorage.trimMemoryCache(
            targetMaxEntries = fgLowPlan.journalCacheTargetCapacity,
            preserveDirtyDrafts = fgLowPlan.preserveDirtyJournalDrafts,
        )
        assertEquals(12, PaperJournalStorage.cachedEntryCount())
        assertNotNull("最早的脏草稿 photo_0 绝不可被 LRU 淘汰", PaperJournalStorage.peekCachedDocument("photo_0"))
        assertNotNull("脏草稿 photo_7 绝不可被 LRU 淘汰", PaperJournalStorage.peekCachedDocument("photo_7"))

        // 2. 严重内存告警（clearMemoryCache）：全部干净条目清空，唯独未落盘脏草稿完整保留
        PaperJournalStorage.clearMemoryCache()
        assertEquals(2, PaperJournalStorage.cachedEntryCount())
        assertNotNull("严重内存告警下脏草稿 photo_0 仍必须保留", PaperJournalStorage.peekCachedDocument("photo_0"))
        assertNotNull("严重内存告警下脏草稿 photo_7 仍必须保留", PaperJournalStorage.peekCachedDocument("photo_7"))
        assertNull("已落盘干净条目应被释放", PaperJournalStorage.peekCachedDocument("photo_19"))

        // 3. 落盘完成后解除脏标记，再次清理则完全归零
        PaperJournalStorage.markDraftClean("photo_0")
        PaperJournalStorage.markDraftClean("photo_7")
        assertFalse(PaperJournalStorage.hasDirtyDrafts())
        PaperJournalStorage.clearMemoryCache()
        assertEquals(0, PaperJournalStorage.cachedEntryCount())
    }

    @Test
    fun storageHeadroomShieldBlocksUnder20MbWarnsLowAllowsHealthyAndDefendsAnomalies() {
        val mib = AppColdStartAndMemoryPressureContract.BYTES_PER_MIB

        // 1. < 20MB：拍照与手账导出均安全拦截并给出清晰中文提示
        for (bytes in listOf(0L, 1L, 5L * mib, 19L * mib, 20L * mib - 1L)) {
            val captureSpec = evaluateStorageHeadroom(bytes, StorageOperationKind.PHOTO_CAPTURE)
            assertEquals(StorageHeadroomStatus.BLOCKED_INSUFFICIENT, captureSpec.status)
            assertFalse("低于 20MB 时拍照必须安全拦截 (bytes=$bytes)", captureSpec.canProceed)
            assertTrue(
                "拍照拦截提示必须为清晰中文",
                !captureSpec.userMessage.isNullOrBlank() && captureSpec.userMessage!!.contains("20 MB"),
            )

            val exportSpec = evaluateStorageHeadroom(bytes, StorageOperationKind.JOURNAL_EXPORT)
            assertEquals(StorageHeadroomStatus.BLOCKED_INSUFFICIENT, exportSpec.status)
            assertFalse("低于 20MB 时手账导出必须安全拦截 (bytes=$bytes)", exportSpec.canProceed)
            assertTrue(
                "手账导出拦截提示必须为清晰中文",
                !exportSpec.userMessage.isNullOrBlank() && exportSpec.userMessage!!.contains("20 MB"),
            )
        }

        // 2. 边界 20MB ..< 64MB：温和预警但允许执行
        val boundary20Mb = evaluateStorageHeadroom(20L * mib, StorageOperationKind.PHOTO_CAPTURE)
        assertEquals(StorageHeadroomStatus.LOW_WARNING, boundary20Mb.status)
        assertTrue("刚好 20MB 时允许继续并温和预警", boundary20Mb.canProceed)
        assertNotNull(boundary20Mb.userMessage)

        // 3. >= 64MB：静默放行
        val healthy = evaluateStorageHeadroom(128L * mib, StorageOperationKind.JOURNAL_EXPORT)
        assertEquals(StorageHeadroomStatus.SUFFICIENT, healthy.status)
        assertTrue(healthy.canProceed)
        assertNull(healthy.userMessage)

        // 4. 负数与异常字节数全量防御（绝不崩溃、绝不放行、绝不绕过 20MB 底线）
        for (badBytes in listOf(Long.MIN_VALUE, -100L * mib, -1L)) {
            val blocked = evaluateStorageHeadroom(
                availableBytes = badBytes,
                operation = StorageOperationKind.PHOTO_CAPTURE,
                minRequiredBytes = -500L,
            )
            assertEquals(0L, blocked.availableBytes)
            assertEquals(AppColdStartAndMemoryPressureContract.MIN_SAFE_HEADROOM_BYTES, blocked.minRequiredBytes)
            assertEquals(StorageHeadroomStatus.BLOCKED_INSUFFICIENT, blocked.status)
            assertFalse("负数可用空间必须拦截", blocked.canProceed)
        }
    }

    @Test
    fun coldStartDeferredTaskPlanEnforcesZeroMainThreadDiskIoAndBackgroundStaging() {
        val standardPlan = AppColdStartAndMemoryPressureContract.computeColdStartDeferredTaskPlan()
        assertFalse("冷启动主线程严禁同步磁盘 I/O", standardPlan.allowSyncDiskIoOnMainThread)
        assertEquals(16L, standardPlan.maxMainThreadColdStartBudgetMs)
        assertEquals(4, standardPlan.deferredTasks.size)

        val kinds = standardPlan.deferredTasks.map { it.kind }.toSet()
        assertTrue(kinds.contains(ColdStartTaskKind.MICRO_CEMENT_WALL_PREBAKE))
        assertTrue(kinds.contains(ColdStartTaskKind.SOUND_POOL_ASYNC_LOAD))
        assertTrue(kinds.contains(ColdStartTaskKind.CAMERA_PROVIDER_PREWARM))
        assertTrue(kinds.contains(ColdStartTaskKind.ORPHAN_TEMP_FILE_SWEEP))
        assertTrue(
            "所有冷启动延后任务均不得在主线程同步执行",
            standardPlan.deferredTasks.none { it.allowOnMainThread },
        )

        // 低内存/热保护设备下 CameraX 预热与孤立文件清扫应更保守地错峰顺延
        val conservativePlan = AppColdStartAndMemoryPressureContract.computeColdStartDeferredTaskPlan(
            isLowRamDevice = true,
            isThermalGuard = true,
        )
        val stdOrphan = standardPlan.deferredTasks.first { it.kind == ColdStartTaskKind.ORPHAN_TEMP_FILE_SWEEP }
        val conOrphan = conservativePlan.deferredTasks.first { it.kind == ColdStartTaskKind.ORPHAN_TEMP_FILE_SWEEP }
        assertTrue(conOrphan.delayAfterFirstFrameMs > stdOrphan.delayAfterFirstFrameMs)
    }

    @Test
    fun sourceAuditColdStartZeroMainThreadSyncIoAndFullWiring() {
        val appSrc = resolveSourceFile("src/main/java/com/lifecamera/app/LifeCameraApplication.kt").readText()
        val mainSrc = resolveSourceFile("src/main/java/com/lifecamera/app/MainActivity.kt").readText()
        val storageSrc = resolveSourceFile("src/main/java/com/lifecamera/app/data/PaperJournalStorage.kt").readText()
        val exporterSrc = resolveSourceFile("src/main/java/com/lifecamera/app/ui/journal/PaperJournalExporter.kt").readText()
        val repoSrc = resolveSourceFile("src/main/java/com/lifecamera/app/data/MemoryRepository.kt").readText()

        // 1. LifeCameraApplication 接入分级内存压力自愈契约，且 onCreate 零同步磁盘 I/O
        assertTrue(
            "LifeCameraApplication 必须接入 computeMemoryTrimActionPlan",
            appSrc.contains("AppColdStartAndMemoryPressureContract.computeMemoryTrimActionPlan"),
        )
        assertTrue(
            "LifeCameraApplication 必须联动微水泥展墙缓存、手账 LRU 与 Coil 内存缓存",
            appSrc.contains("MicroCementWallTextureCache.clear()") &&
                appSrc.contains("PaperJournalStorage.trimMemoryCache(") &&
                appSrc.contains("PaperJournalStorage.clearMemoryCache()") &&
                appSrc.contains("managedImageLoader?.memoryCache"),
        )

        val appOnCreateStart = appSrc.indexOf("override fun onCreate()")
        val appOnCreateEnd = appSrc.indexOf("override fun newImageLoader()")
        assertTrue(appOnCreateStart > 0 && appOnCreateEnd > appOnCreateStart)
        val appOnCreateBody = appSrc.substring(appOnCreateStart, appOnCreateEnd)
        for (forbiddenSyncIo in listOf("readText(", "writeText(", "FileInputStream(", "FileOutputStream(", "mkdirs(", "listFiles(", "StatFs(")) {
            assertFalse(
                "LifeCameraApplication.onCreate 严禁主线程同步磁盘 I/O：$forbiddenSyncIo",
                appOnCreateBody.contains(forbiddenSyncIo),
            )
        }

        // 2. MainActivity.onCreate 零同步磁盘 I/O，且 lowMemoryCallbacks 与延后任务已接入契约
        val mainOnCreateStart = mainSrc.indexOf("override fun onCreate(")
        val mainOnCreateEnd = mainSrc.indexOf("internal object InFrameDevelopContract")
        assertTrue(mainOnCreateStart > 0 && mainOnCreateEnd > mainOnCreateStart)
        val mainOnCreateBody = mainSrc.substring(mainOnCreateStart, mainOnCreateEnd)
        for (forbiddenSyncIo in listOf("readText(", "writeText(", "FileInputStream(", "FileOutputStream(", "mkdirs(", "listFiles(", "StatFs(", "loadDocumentSync(")) {
            assertFalse(
                "MainActivity.onCreate 严禁主线程同步磁盘 I/O：$forbiddenSyncIo",
                mainOnCreateBody.contains(forbiddenSyncIo),
            )
        }
        assertTrue(
            "MainActivity lowMemoryCallbacks 必须接入 computeMemoryTrimActionPlan 联动强释 CameraX",
            mainSrc.contains("AppColdStartAndMemoryPressureContract.computeMemoryTrimActionPlan") &&
                mainSrc.contains("plan.shouldForceReleaseCameraSession"),
        )

        // 3. PaperJournalStorage 提供脏草稿保护，PaperJournalExporter 接入 20MB 余量校验，MemoryRepository.create 零同步目录创建
        assertTrue(storageSrc.contains("fun trimMemoryCache(") && storageSrc.contains("fun markDraftDirty("))
        assertTrue(exporterSrc.contains("PhotoStorage.checkStorageHeadroom("))
        val repoCreateIdx = repoSrc.indexOf("fun create(context: Context)")
        assertTrue(repoCreateIdx > 0)
        assertFalse(
            "MemoryRepository.create 不应在主线程同步触发目录 mkdirs",
            repoSrc.substring(repoCreateIdx).contains("PhotoStorage.photosDir("),
        )
    }
}
