package com.lifecamera.app.ui.perf

/**
 * 系统内存压力分级严重度（单调递增，用于契约单调性与优先级编排）。
 */
enum class MemoryPressureSeverity(val rank: Int) {
    /** 内存充裕或非法/未知低档位：无操作，零缓存驱逐。 */
    NONE(0),

    /** 轻中度内存压力（前台 `TRIM_MEMORY_RUNNING_LOW` 等）：修剪可重建图像/预取缓存并收缩手账 LRU 水位。 */
    MODERATE(1),

    /** 高内存压力或界面退入后台（`TRIM_MEMORY_UI_HIDDEN` / `TRIM_MEMORY_BACKGROUND` 等）：释放预烘焙微水泥展墙并强释延迟窗相机。 */
    HIGH(2),

    /** 严重内存告警（`TRIM_MEMORY_RUNNING_CRITICAL` / `TRIM_MEMORY_MODERATE` / `TRIM_MEMORY_COMPLETE` / `onLowMemory`）：全域清扫全部可重建缓存。 */
    CRITICAL(3),
}

/**
 * Coil 图像内存缓存与暗房缩略图预取缓存的释放策略。
 */
enum class CoilMemoryTrimStrategy(val rank: Int) {
    /** 保持现有内存缓存不变。 */
    KEEP(0),

    /** 温和修剪非活跃缩略图与暗房预取缓存（调用 `trimMemory(level)`）。 */
    TRIM_PREFETCH_AND_HALF(1),

    /** 立即清空全部 Coil 内存缓存（调用 `clear()`）。 */
    CLEAR_ALL(2),
}

/**
 * 手账 32 项 LRU 内存缓存的释放策略（前提：严格保留未落盘脏草稿，绝不误伤创作内容）。
 */
enum class JournalLruTrimAction(val rank: Int) {
    /** 保持 32 项默认容量不驱逐。 */
    KEEP(0),

    /** 按访问顺序收缩至安全水位（仅淘汰已落盘的干净条目，绝不丢弃脏草稿）。 */
    SHRINK_TO_WATERMARK(1),

    /** 清空全部已落盘的干净 LRU 条目（若存在未落盘脏草稿则严格保留）。 */
    CLEAR_CLEAN_ENTRIES(2),
}

/**
 * 分级内存压力全域自愈执行计划（纯 Kotlin 不可变值对象，支持 JVM 单元测试）：
 *
 * 释放优先级由低代价可重建向高代价逐级推进：
 * 1. 暗房缩略图预取与 Coil 内存缓存（[shouldClearDarkroomPrefetchCache] / [coilTrimStrategy]）；
 * 2. 手账 32 项 LRU 缓存收缩至安全水位或清空干净条目（[journalCacheAction] / [journalCacheTargetCapacity]），
 *    且 [preserveDirtyJournalDrafts] 恒为 `true`，绝不丢弃未落盘脏草稿；
 * 3. `MicroCementWallTextureCache` 预烘焙展墙位图（[shouldClearMicroCementWallCache]），切回前台后后台 4 分条静默重建；
 * 4. 立即强制释放处于 320ms 延迟窗内的 CameraX 会话（[shouldForceReleaseCameraSession]）。
 */
data class MemoryTrimActionPlan(
    val normalizedTrimLevel: Int,
    val isAppForeground: Boolean,
    val severity: MemoryPressureSeverity,
    val shouldClearDarkroomPrefetchCache: Boolean,
    val coilTrimStrategy: CoilMemoryTrimStrategy,
    val shouldClearAmbientColorCache: Boolean,
    val shouldClearPhotoDimensionCache: Boolean,
    val journalCacheAction: JournalLruTrimAction,
    val journalCacheTargetCapacity: Int,
    val preserveDirtyJournalDrafts: Boolean,
    val shouldClearMicroCementWallCache: Boolean,
    val shouldForceReleaseCameraSession: Boolean,
) {
    /** 是否触发了任意级别的缓存释放或硬件强释动作。 */
    val hasAnyAction: Boolean
        get() = severity != MemoryPressureSeverity.NONE ||
            shouldClearDarkroomPrefetchCache ||
            coilTrimStrategy != CoilMemoryTrimStrategy.KEEP ||
            shouldClearAmbientColorCache ||
            shouldClearPhotoDimensionCache ||
            journalCacheAction != JournalLruTrimAction.KEEP ||
            shouldClearMicroCementWallCache ||
            shouldForceReleaseCameraSession
}

/**
 * 冷启动任务编排阶段：
 * - [FIRST_FRAME_CRITICAL]：主线程仅执行轻量 UI 挂载与窗口系统栏配置，严禁任何同步磁盘 I/O；
 * - [POST_FIRST_FRAME_BACKGROUND]：首帧渲染后立即在后台线程/协程执行的可并行预热任务；
 * - [IDLE_MAINTENANCE_IO]：首屏稳定后低优先级后台 IO 维护任务。
 */
enum class ColdStartTaskPhase {
    FIRST_FRAME_CRITICAL,
    POST_FIRST_FRAME_BACKGROUND,
    IDLE_MAINTENANCE_IO,
}

/**
 * 冷启动首帧后延后后台任务类型。
 */
enum class ColdStartTaskKind {
    /** 3 频微水泥展墙纹理后台 4 分条离线预烘焙（`Dispatchers.Default`）。 */
    MICRO_CEMENT_WALL_PREBAKE,

    /** SoundPool 机械声景异步解码与音频环境刷新（独立后台音频执行器）。 */
    SOUND_POOL_ASYNC_LOAD,

    /** CameraX `ProcessCameraProvider` 权限就绪后静默预热。 */
    CAMERA_PROVIDER_PREWARM,

    /** 过期孤立照片与残留临时文件后台清扫（`Dispatchers.IO`）。 */
    ORPHAN_TEMP_FILE_SWEEP,
}

/**
 * 单项冷启动延后后台任务编排规格。
 */
data class ColdStartDeferredTaskItem(
    val kind: ColdStartTaskKind,
    val phase: ColdStartTaskPhase,
    val delayAfterFirstFrameMs: Long,
    val dispatcherLabel: String,
    val allowOnMainThread: Boolean = false,
)

/**
 * 冷启动零主线程阻塞任务编排总计划（纯 Kotlin 不可变值对象）。
 */
data class ColdStartDeferredTaskPlan(
    val maxMainThreadColdStartBudgetMs: Long,
    val allowSyncDiskIoOnMainThread: Boolean,
    val deferredTasks: List<ColdStartDeferredTaskItem>,
)

/**
 * 写入前磁盘余量校验业务场景。
 */
enum class StorageOperationKind {
    /** 相机快门拍照落盘。 */
    PHOTO_CAPTURE,

    /** 全屏手账合成导出至相册或分享缓存。 */
    JOURNAL_EXPORT,
}

/**
 * 磁盘余量护盾评估状态。
 */
enum class StorageHeadroomStatus {
    /** 可用空间充裕（`>= 64MB`），静默放行。 */
    SUFFICIENT,

    /** 可用空间偏紧（`20MB ..< 64MB`），允许执行但给出温和中文提示。 */
    LOW_WARNING,

    /** 可用空间低于安全底线（`< 20MB` 或异常读数），安全拦截绝不写入半截损坏文件。 */
    BLOCKED_INSUFFICIENT,
}

/**
 * 拍照与手账导出前的可用磁盘余量安全校验结果（纯 Kotlin 不可变值对象）。
 */
data class StorageHeadroomSpec(
    val operation: StorageOperationKind,
    val status: StorageHeadroomStatus,
    val availableBytes: Long,
    val minRequiredBytes: Long,
    val warningThresholdBytes: Long,
    val canProceed: Boolean,
    val userMessage: String?,
)

/**
 * 冷启动零主线程阻塞与分级内存压力全域自愈纯 Kotlin 契约（零 Android 运行时依赖，支持完整 JVM 单元测试）：
 *
 * 1. **分级内存压力裁剪策略（[computeMemoryTrimActionPlan]）**：
 *    - 依据 Android `ComponentCallbacks2` trim level 与当前应用前后台状态，分级决策：
 *      ① 清理暗房缩略图预取与 Coil 内存缓存；
 *      ② 收缩手账 32 项 LRU 缓存至安全水位或清空干净条目（严守脏草稿保护不变量，绝不丢弃未落盘草稿）；
 *      ③ 清理 `MicroCementWallTextureCache` 预烘焙展墙位图（切回前台时后台 4 分条静默重建）；
 *      ④ 立即强制释放处于 `320ms` 延迟窗内的 CameraX 会话；
 *    - 严守确定性、幂等性、同链单调性、后台不弱于前台以及非法/未知 trim level 安全回退。
 *
 * 2. **冷启动零阻塞调度契约（[computeColdStartDeferredTaskPlan]）**：
 *    - 明确主线程零同步磁盘 I/O 红线，将微水泥纹理预烘焙、SoundPool 异步加载、CameraX 预热与孤立临时文件清扫
 *      全部编排至首帧渲染后的后台协程/线程池有序执行。
 *
 * 3. **磁盘空间护盾契约（[evaluateStorageHeadroom]）**：
 *    - 为拍照与手账导出提供 `< 20MB` 安全拦截与清晰现代中文提示，全量防御负数与异常字节数，杜绝写入半截损坏文件或崩溃。
 */
object AppColdStartAndMemoryPressureContract {

    // ================= 一、ComponentCallbacks2 Trim Level 纯 Kotlin 镜像常量 =================

    const val TRIM_MEMORY_NONE: Int = 0
    const val TRIM_MEMORY_RUNNING_MODERATE: Int = 5
    const val TRIM_MEMORY_RUNNING_LOW: Int = 10
    const val TRIM_MEMORY_RUNNING_CRITICAL: Int = 15
    const val TRIM_MEMORY_UI_HIDDEN: Int = 20
    const val TRIM_MEMORY_BACKGROUND: Int = 40
    const val TRIM_MEMORY_MODERATE: Int = 60
    const val TRIM_MEMORY_COMPLETE: Int = 80

    // ================= 二、手账 LRU 缓存分级安全水位常量 =================

    /** 手账内存 LRU 默认满容量（32 项）。 */
    const val DEFAULT_JOURNAL_LRU_CAPACITY: Int = 32

    /** 轻度后台或前台低内存时的保守收缩水位（保留最近 12 项）。 */
    const val MODERATE_JOURNAL_LRU_WATERMARK: Int = 12

    /** 界面不可见或后台内存压力时的紧凑安全水位（保留最近 6 项）。 */
    const val BACKGROUND_JOURNAL_LRU_WATERMARK: Int = 6

    /** 严重内存告警时干净条目目标水位（清空全部已落盘干净条目，仍严格保留脏草稿）。 */
    const val CRITICAL_JOURNAL_LRU_WATERMARK: Int = 0

    // ================= 三、冷启动零阻塞调度预算常量 =================

    /** 冷启动主线程首帧渲染预算上限（ms）。 */
    const val COLD_START_MAIN_THREAD_BUDGET_MS: Long = 16L

    /** 首帧渲染后微水泥 4 分条预烘焙后台启动延迟（ms）。 */
    const val WALL_PREBAKE_POST_FRAME_DELAY_MS: Long = 0L

    /** 首帧渲染后 SoundPool 机械声景异步加载延迟（ms）。 */
    const val SOUND_POOL_POST_FRAME_DELAY_MS: Long = 0L

    /** 首帧渲染后 CameraX 静默预热基础延迟（ms）。 */
    const val CAMERA_PREWARM_POST_FRAME_DELAY_MS: Long = 180L

    /** 低内存或热保护设备下 CameraX 静默预热顺延延迟（ms）。 */
    const val CAMERA_PREWARM_CONSERVATIVE_DELAY_MS: Long = 320L

    /** 首屏稳定后孤立临时文件与悬空照片清扫延迟（ms）。 */
    const val ORPHAN_SWEEP_POST_FRAME_DELAY_MS: Long = 2500L

    /** 低内存或热保护设备下孤立文件清扫顺延延迟（ms）。 */
    const val ORPHAN_SWEEP_CONSERVATIVE_DELAY_MS: Long = 4500L

    // ================= 四、磁盘可用空间护盾常量 =================

    const val BYTES_PER_MIB: Long = 1024L * 1024L

    /** 拍照与手账导出绝对安全余量底线（20 MB）。 */
    const val MIN_SAFE_HEADROOM_BYTES: Long = 20L * BYTES_PER_MIB

    /** 温和空间预警阈值（64 MB）。 */
    const val WARNING_HEADROOM_BYTES: Long = 64L * BYTES_PER_MIB

    /** 拍照被低空间拦截时的清晰中文提示。 */
    const val CAPTURE_INSUFFICIENT_STORAGE_MESSAGE: String =
        "设备可用空间不足 20 MB，已暂停拍摄以保护照片完整"

    /** 手账导出被低空间拦截时的清晰中文提示。 */
    const val JOURNAL_EXPORT_INSUFFICIENT_STORAGE_MESSAGE: String =
        "设备可用空间不足 20 MB，已暂停导出手账以防文件损坏"

    /**
     * 计算系统内存压力分级自愈执行计划：
     * - 严格防御负数、0、未知中间值及超大 trim level，绝不抛异常；
     * - 保持幂等性：相同入参恒返回完全等价的 [MemoryTrimActionPlan]；
     * - 保持单调性：
     *   - 前台运行链：`NONE(0) <= RUNNING_MODERATE(5) <= RUNNING_LOW(10) <= RUNNING_CRITICAL(15)`；
     *   - 后台驻留链：`NONE(0) <= UI_HIDDEN(20) <= BACKGROUND(40) <= MODERATE(60) <= COMPLETE(80)`；
     * - 保持前后台差异：同一 trim level 下后台释放强度不弱于前台；前台 `RUNNING_LOW` 优先保留当前可见展墙纹理避免闪白，
     *   而后台 `RUNNING_LOW` / `UI_HIDDEN` 及以上立即释放预烘焙微水泥展墙（切回前台后台 4 分条静默重建）；
     * - 脏草稿保护不变量：任何档位下 [MemoryTrimActionPlan.preserveDirtyJournalDrafts] 恒为 `true`。
     */
    fun computeMemoryTrimActionPlan(
        trimLevel: Int,
        isAppForeground: Boolean,
        hasDirtyJournalDraft: Boolean = false,
    ): MemoryTrimActionPlan {
        val normalized = normalizeTrimLevel(trimLevel)
        // 无效或低于 RUNNING_MODERATE 的未知档位安全回退为无操作
        if (normalized == TRIM_MEMORY_NONE) {
            return noOpPlan(isAppForeground = isAppForeground)
        }

        return when (normalized) {
            TRIM_MEMORY_RUNNING_MODERATE -> {
                if (isAppForeground) {
                    // 前台轻度波动：不驱逐可见缓存，维持 120fps 顺滑体验
                    noOpPlan(
                        normalizedTrimLevel = TRIM_MEMORY_RUNNING_MODERATE,
                        isAppForeground = true,
                    )
                } else {
                    // 后台轻度波动：温和清理暗房预取并收缩手账 LRU，强释延迟窗内的相机硬件
                    MemoryTrimActionPlan(
                        normalizedTrimLevel = TRIM_MEMORY_RUNNING_MODERATE,
                        isAppForeground = false,
                        severity = MemoryPressureSeverity.MODERATE,
                        shouldClearDarkroomPrefetchCache = true,
                        coilTrimStrategy = CoilMemoryTrimStrategy.TRIM_PREFETCH_AND_HALF,
                        shouldClearAmbientColorCache = false,
                        shouldClearPhotoDimensionCache = false,
                        journalCacheAction = JournalLruTrimAction.SHRINK_TO_WATERMARK,
                        journalCacheTargetCapacity = MODERATE_JOURNAL_LRU_WATERMARK,
                        preserveDirtyJournalDrafts = true,
                        shouldClearMicroCementWallCache = false,
                        shouldForceReleaseCameraSession = true,
                    )
                }
            }

            TRIM_MEMORY_RUNNING_LOW -> {
                if (isAppForeground) {
                    // 前台低内存：清理暗房缩略图预取、收缩手账 LRU 至 12 项（保脏草稿）、强释 320ms 延迟窗相机；
                    // 保留当前正在屏幕展示的微水泥展墙位图，避免前台画面抖动重建
                    MemoryTrimActionPlan(
                        normalizedTrimLevel = TRIM_MEMORY_RUNNING_LOW,
                        isAppForeground = true,
                        severity = MemoryPressureSeverity.MODERATE,
                        shouldClearDarkroomPrefetchCache = true,
                        coilTrimStrategy = CoilMemoryTrimStrategy.TRIM_PREFETCH_AND_HALF,
                        shouldClearAmbientColorCache = true,
                        shouldClearPhotoDimensionCache = false,
                        journalCacheAction = JournalLruTrimAction.SHRINK_TO_WATERMARK,
                        journalCacheTargetCapacity = MODERATE_JOURNAL_LRU_WATERMARK,
                        preserveDirtyJournalDrafts = true,
                        shouldClearMicroCementWallCache = false,
                        shouldForceReleaseCameraSession = true,
                    )
                } else {
                    // 后台低内存：界面不可见，进一步释放微水泥展墙位图并收紧手账 LRU 至 6 项
                    MemoryTrimActionPlan(
                        normalizedTrimLevel = TRIM_MEMORY_RUNNING_LOW,
                        isAppForeground = false,
                        severity = MemoryPressureSeverity.HIGH,
                        shouldClearDarkroomPrefetchCache = true,
                        coilTrimStrategy = CoilMemoryTrimStrategy.TRIM_PREFETCH_AND_HALF,
                        shouldClearAmbientColorCache = true,
                        shouldClearPhotoDimensionCache = true,
                        journalCacheAction = JournalLruTrimAction.SHRINK_TO_WATERMARK,
                        journalCacheTargetCapacity = BACKGROUND_JOURNAL_LRU_WATERMARK,
                        preserveDirtyJournalDrafts = true,
                        shouldClearMicroCementWallCache = true,
                        shouldForceReleaseCameraSession = true,
                    )
                }
            }

            TRIM_MEMORY_UI_HIDDEN -> {
                // 界面完全不可见：释放暗房预取、收缩手账 LRU 至安全水位、清理微水泥展墙位图（回前台 4 分条静默重建）、强释延迟窗相机
                MemoryTrimActionPlan(
                    normalizedTrimLevel = TRIM_MEMORY_UI_HIDDEN,
                    isAppForeground = isAppForeground,
                    severity = if (isAppForeground) MemoryPressureSeverity.MODERATE else MemoryPressureSeverity.HIGH,
                    shouldClearDarkroomPrefetchCache = true,
                    coilTrimStrategy = CoilMemoryTrimStrategy.TRIM_PREFETCH_AND_HALF,
                    shouldClearAmbientColorCache = !isAppForeground,
                    shouldClearPhotoDimensionCache = false,
                    journalCacheAction = JournalLruTrimAction.SHRINK_TO_WATERMARK,
                    journalCacheTargetCapacity = if (isAppForeground) {
                        MODERATE_JOURNAL_LRU_WATERMARK
                    } else {
                        BACKGROUND_JOURNAL_LRU_WATERMARK
                    },
                    preserveDirtyJournalDrafts = true,
                    shouldClearMicroCementWallCache = true,
                    shouldForceReleaseCameraSession = true,
                )
            }

            TRIM_MEMORY_BACKGROUND -> {
                // 进入后台 LRU 列表：清理暗房预取、氛围色、尺寸缓存与微水泥展墙，清空已落盘手账干净缓存（严格保护脏草稿）
                MemoryTrimActionPlan(
                    normalizedTrimLevel = TRIM_MEMORY_BACKGROUND,
                    isAppForeground = isAppForeground,
                    severity = MemoryPressureSeverity.HIGH,
                    shouldClearDarkroomPrefetchCache = true,
                    coilTrimStrategy = CoilMemoryTrimStrategy.TRIM_PREFETCH_AND_HALF,
                    shouldClearAmbientColorCache = true,
                    shouldClearPhotoDimensionCache = true,
                    journalCacheAction = JournalLruTrimAction.CLEAR_CLEAN_ENTRIES,
                    journalCacheTargetCapacity = if (hasDirtyJournalDraft) {
                        CRITICAL_JOURNAL_LRU_WATERMARK
                    } else {
                        CRITICAL_JOURNAL_LRU_WATERMARK
                    },
                    preserveDirtyJournalDrafts = true,
                    shouldClearMicroCementWallCache = true,
                    shouldForceReleaseCameraSession = true,
                )
            }

            TRIM_MEMORY_RUNNING_CRITICAL,
            TRIM_MEMORY_MODERATE,
            TRIM_MEMORY_COMPLETE,
            -> {
                // 严重告警：全域清扫所有可重建缓存并瞬时强释 CameraX，唯一不可触碰红线是未落盘脏草稿与原图文件
                MemoryTrimActionPlan(
                    normalizedTrimLevel = normalized,
                    isAppForeground = isAppForeground,
                    severity = MemoryPressureSeverity.CRITICAL,
                    shouldClearDarkroomPrefetchCache = true,
                    coilTrimStrategy = CoilMemoryTrimStrategy.CLEAR_ALL,
                    shouldClearAmbientColorCache = true,
                    shouldClearPhotoDimensionCache = true,
                    journalCacheAction = JournalLruTrimAction.CLEAR_CLEAN_ENTRIES,
                    journalCacheTargetCapacity = CRITICAL_JOURNAL_LRU_WATERMARK,
                    preserveDirtyJournalDrafts = true,
                    shouldClearMicroCementWallCache = true,
                    shouldForceReleaseCameraSession = true,
                )
            }

            else -> noOpPlan(isAppForeground = isAppForeground)
        }
    }

    /**
     * 将任意整数 trimLevel 安全归一化到已知 `ComponentCallbacks2` 档位：
     * - `< TRIM_MEMORY_RUNNING_MODERATE`（含负数、0、1..4）：回退为 [TRIM_MEMORY_NONE]；
     * - `5..9` -> [TRIM_MEMORY_RUNNING_MODERATE]；
     * - `10..14` -> [TRIM_MEMORY_RUNNING_LOW]；
     * - `15..19` -> [TRIM_MEMORY_RUNNING_CRITICAL]；
     * - `20..39` -> [TRIM_MEMORY_UI_HIDDEN]；
     * - `40..59` -> [TRIM_MEMORY_BACKGROUND]；
     * - `60..79` -> [TRIM_MEMORY_MODERATE]；
     * - `>= 80` -> [TRIM_MEMORY_COMPLETE]。
     */
    fun normalizeTrimLevel(rawTrimLevel: Int): Int = when {
        rawTrimLevel < TRIM_MEMORY_RUNNING_MODERATE -> TRIM_MEMORY_NONE
        rawTrimLevel < TRIM_MEMORY_RUNNING_LOW -> TRIM_MEMORY_RUNNING_MODERATE
        rawTrimLevel < TRIM_MEMORY_RUNNING_CRITICAL -> TRIM_MEMORY_RUNNING_LOW
        rawTrimLevel < TRIM_MEMORY_UI_HIDDEN -> TRIM_MEMORY_RUNNING_CRITICAL
        rawTrimLevel < TRIM_MEMORY_BACKGROUND -> TRIM_MEMORY_UI_HIDDEN
        rawTrimLevel < TRIM_MEMORY_MODERATE -> TRIM_MEMORY_BACKGROUND
        rawTrimLevel < TRIM_MEMORY_COMPLETE -> TRIM_MEMORY_MODERATE
        else -> TRIM_MEMORY_COMPLETE
    }

    /**
     * 构建冷启动首帧渲染后的延后后台任务编排计划：
     * - 主线程严禁执行同步磁盘 I/O（`allowSyncDiskIoOnMainThread = false`）；
     * - 微水泥纹理 4 分条预烘焙、SoundPool 异步加载、CameraX 静默预热与孤立文件清扫全部运行在后台线程/协程。
     */
    fun computeColdStartDeferredTaskPlan(
        isLowRamDevice: Boolean = false,
        isThermalGuard: Boolean = false,
    ): ColdStartDeferredTaskPlan {
        val conservative = isLowRamDevice || isThermalGuard
        val cameraPrewarmDelay = if (conservative) {
            CAMERA_PREWARM_CONSERVATIVE_DELAY_MS
        } else {
            CAMERA_PREWARM_POST_FRAME_DELAY_MS
        }
        val orphanSweepDelay = if (conservative) {
            ORPHAN_SWEEP_CONSERVATIVE_DELAY_MS
        } else {
            ORPHAN_SWEEP_POST_FRAME_DELAY_MS
        }
        return ColdStartDeferredTaskPlan(
            maxMainThreadColdStartBudgetMs = COLD_START_MAIN_THREAD_BUDGET_MS,
            allowSyncDiskIoOnMainThread = false,
            deferredTasks = listOf(
                ColdStartDeferredTaskItem(
                    kind = ColdStartTaskKind.MICRO_CEMENT_WALL_PREBAKE,
                    phase = ColdStartTaskPhase.POST_FIRST_FRAME_BACKGROUND,
                    delayAfterFirstFrameMs = WALL_PREBAKE_POST_FRAME_DELAY_MS,
                    dispatcherLabel = "Dispatchers.Default",
                    allowOnMainThread = false,
                ),
                ColdStartDeferredTaskItem(
                    kind = ColdStartTaskKind.SOUND_POOL_ASYNC_LOAD,
                    phase = ColdStartTaskPhase.POST_FIRST_FRAME_BACKGROUND,
                    delayAfterFirstFrameMs = SOUND_POOL_POST_FRAME_DELAY_MS,
                    dispatcherLabel = "BackgroundAudioExecutor",
                    allowOnMainThread = false,
                ),
                ColdStartDeferredTaskItem(
                    kind = ColdStartTaskKind.CAMERA_PROVIDER_PREWARM,
                    phase = ColdStartTaskPhase.POST_FIRST_FRAME_BACKGROUND,
                    delayAfterFirstFrameMs = cameraPrewarmDelay,
                    dispatcherLabel = "PostFirstFrameMainAsync",
                    allowOnMainThread = false,
                ),
                ColdStartDeferredTaskItem(
                    kind = ColdStartTaskKind.ORPHAN_TEMP_FILE_SWEEP,
                    phase = ColdStartTaskPhase.IDLE_MAINTENANCE_IO,
                    delayAfterFirstFrameMs = orphanSweepDelay,
                    dispatcherLabel = "Dispatchers.IO",
                    allowOnMainThread = false,
                ),
            ),
        )
    }

    /**
     * 拍照与手账导出前的可用磁盘余量安全校验：
     * - 全量防御负数/异常字节数（负数可用空间安全归零并拦截，非正 `minRequiredBytes` 自动回退至 20 MB 底线）；
     * - `< 20 MB`（或 `< safeMinRequired`）时返回 [StorageHeadroomStatus.BLOCKED_INSUFFICIENT]（`canProceed = false`），
     *   并给出清晰的中文拦截提示，绝不写入半截损坏照片或导致崩溃；
     * - `20 MB ..< 64 MB` 时放行并附带温和空间提醒；
     * - `>= 64 MB` 时静默放行。
     */
    fun evaluateStorageHeadroom(
        availableBytes: Long,
        operation: StorageOperationKind = StorageOperationKind.PHOTO_CAPTURE,
        minRequiredBytes: Long = MIN_SAFE_HEADROOM_BYTES,
    ): StorageHeadroomSpec {
        val safeAvailable = availableBytes.coerceAtLeast(0L)
        val safeMinRequired = if (minRequiredBytes <= 0L) {
            MIN_SAFE_HEADROOM_BYTES
        } else {
            minRequiredBytes.coerceAtLeast(MIN_SAFE_HEADROOM_BYTES)
        }
        val safeWarningThreshold = WARNING_HEADROOM_BYTES.coerceAtLeast(safeMinRequired)

        if (safeAvailable < safeMinRequired) {
            val message = when (operation) {
                StorageOperationKind.PHOTO_CAPTURE -> CAPTURE_INSUFFICIENT_STORAGE_MESSAGE
                StorageOperationKind.JOURNAL_EXPORT -> JOURNAL_EXPORT_INSUFFICIENT_STORAGE_MESSAGE
            }
            return StorageHeadroomSpec(
                operation = operation,
                status = StorageHeadroomStatus.BLOCKED_INSUFFICIENT,
                availableBytes = safeAvailable,
                minRequiredBytes = safeMinRequired,
                warningThresholdBytes = safeWarningThreshold,
                canProceed = false,
                userMessage = message,
            )
        }

        if (safeAvailable < safeWarningThreshold) {
            val remainingMb = safeAvailable / BYTES_PER_MIB
            return StorageHeadroomSpec(
                operation = operation,
                status = StorageHeadroomStatus.LOW_WARNING,
                availableBytes = safeAvailable,
                minRequiredBytes = safeMinRequired,
                warningThresholdBytes = safeWarningThreshold,
                canProceed = true,
                userMessage = "设备仅剩 $remainingMb MB 可用空间，建议及时留出富余空间",
            )
        }

        return StorageHeadroomSpec(
            operation = operation,
            status = StorageHeadroomStatus.SUFFICIENT,
            availableBytes = safeAvailable,
            minRequiredBytes = safeMinRequired,
            warningThresholdBytes = safeWarningThreshold,
            canProceed = true,
            userMessage = null,
        )
    }

    private fun noOpPlan(
        normalizedTrimLevel: Int = TRIM_MEMORY_NONE,
        isAppForeground: Boolean,
    ): MemoryTrimActionPlan = MemoryTrimActionPlan(
        normalizedTrimLevel = normalizedTrimLevel,
        isAppForeground = isAppForeground,
        severity = MemoryPressureSeverity.NONE,
        shouldClearDarkroomPrefetchCache = false,
        coilTrimStrategy = CoilMemoryTrimStrategy.KEEP,
        shouldClearAmbientColorCache = false,
        shouldClearPhotoDimensionCache = false,
        journalCacheAction = JournalLruTrimAction.KEEP,
        journalCacheTargetCapacity = DEFAULT_JOURNAL_LRU_CAPACITY,
        preserveDirtyJournalDrafts = true,
        shouldClearMicroCementWallCache = false,
        shouldForceReleaseCameraSession = false,
    )
}

/** 顶层快捷契约函数，等价于 [AppColdStartAndMemoryPressureContract.computeMemoryTrimActionPlan]。 */
fun computeMemoryTrimActionPlan(
    trimLevel: Int,
    isAppForeground: Boolean,
    hasDirtyJournalDraft: Boolean = false,
): MemoryTrimActionPlan = AppColdStartAndMemoryPressureContract.computeMemoryTrimActionPlan(
    trimLevel = trimLevel,
    isAppForeground = isAppForeground,
    hasDirtyJournalDraft = hasDirtyJournalDraft,
)

/** 顶层快捷契约函数，等价于 [AppColdStartAndMemoryPressureContract.evaluateStorageHeadroom]。 */
fun evaluateStorageHeadroom(
    availableBytes: Long,
    operation: StorageOperationKind = StorageOperationKind.PHOTO_CAPTURE,
    minRequiredBytes: Long = AppColdStartAndMemoryPressureContract.MIN_SAFE_HEADROOM_BYTES,
): StorageHeadroomSpec = AppColdStartAndMemoryPressureContract.evaluateStorageHeadroom(
    availableBytes = availableBytes,
    operation = operation,
    minRequiredBytes = minRequiredBytes,
)
