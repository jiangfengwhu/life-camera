package com.lifecamera.app.data

/**
 * 大规模图库 3D 扇形卡组恒定复杂度渲染与预取窗口描述：
 * - [centerIndex]：安全钳位后的当前焦点展品索引；
 * - [visibleIndices]：严格参与 3D 组合渲染的可见索引区间（默认 `centerIndex ± 2`，至多 5 张）；
 * - [prefetchIndices]：邻近静默预取索引区间（默认 `centerIndex ± 4`，至多 9 张）；
 * - [totalCount]：当前图库展品总数（非负）。
 */
data class DeckWindowSpec(
    val centerIndex: Int,
    val visibleIndices: IntRange,
    val prefetchIndices: IntRange,
    val totalCount: Int,
)

/**
 * 设备本地磁盘剩余空间健康分级。
 */
enum class StorageHealthLevel {
    /** 空间充裕，可顺畅拍摄与导入。 */
    HEALTHY,

    /** 剩余空间低于预警线（64 MB），允许继续操作但温和提醒及时留出富余空间。 */
    LOW_WARNING,

    /** 剩余空间不足以安全完成当前写入任务，优雅拦截避免半成品或 0 字节损坏文件。 */
    CRITICAL_BLOCKED,
}

/**
 * 拍摄或相册导入前的磁盘空间预检结果。
 */
data class StoragePreflightResult(
    val level: StorageHealthLevel,
    val availableBytes: Long,
    val requiredBytes: Long,
    val canProceed: Boolean,
    val userMessage: String?,
)

/**
 * 大规模图库可扩展性、窗口化渲染与低磁盘空间防护纯 Kotlin 契约（支持 JVM 单元测试）：
 * 1. 恒定复杂度 `O(1)` 3D 卡组窗口计算：无论图库有 5 张还是 5000 张照片，同时参与 3D 组合渲染的卡片严格锁定在
 *    `activeIndex ± 2`（最多 5 张），预取窗口锁定在 `±4`，杜绝随藏品增长而线性膨胀的 Compose 重组与内存峰值；
 * 2. `O(1)` 展品 ID 索引查找映射，替代大列表线性扫描；
 * 3. 低磁盘空间三级预检与优雅中文提示，防止拍摄/批量导入中途崩溃或写出 0 字节损坏文件。
 */
object GalleryScalabilityContract {

    /** 默认 3D 扇形卡组同时参与组合渲染的左右半径（最多 2*2+1 = 5 张）。 */
    const val DEFAULT_VISIBLE_RADIUS: Int = 2

    /** 默认邻近静默预取半径（最多 2*4+1 = 9 张）。 */
    const val DEFAULT_PREFETCH_RADIUS: Int = 4

    /** 氛围光色板有界 LRU 缓存条目上限，彻底杜绝长期重度滑图下的无限内存增长。 */
    const val MAX_AURA_PALETTE_CACHE_ENTRIES: Int = 24

    /** 1 MiB 字节常量。 */
    const val BYTES_PER_MIB: Long = 1024L * 1024L

    /** 单次拍摄最低预留可用空间：24 MB。 */
    const val MIN_CAPTURE_FREE_BYTES: Long = 24L * BYTES_PER_MIB

    /** 批量导入单张照片保守预估占用：8 MB。 */
    const val BATCH_IMPORT_PER_PHOTO_BYTES: Long = 8L * BYTES_PER_MIB

    /** 批量导入基础安全缓冲空间：16 MB。 */
    const val BATCH_IMPORT_BUFFER_BYTES: Long = 16L * BYTES_PER_MIB

    /** 低磁盘空间温和预警阈值：64 MB。 */
    const val LOW_STORAGE_WARNING_BYTES: Long = 64L * BYTES_PER_MIB

    /** 空间不足阻断拍摄时的清脆年轻中文提示。 */
    const val CRITICAL_STORAGE_USER_MESSAGE: String = "设备剩余空间不足，腾出一点空间再继续拍吧"

    /** 空间不足阻断批量导入时的清脆年轻中文提示。 */
    const val CRITICAL_BATCH_IMPORT_USER_MESSAGE: String = "设备剩余空间不太够，少选几张或腾出一点空间再导入吧"

    /**
     * 计算恒定复杂度的 3D 卡组可见窗口与预取窗口。
     * - 空图库（`totalCount <= 0`）安全返回 `IntRange.EMPTY`；
     * - 越界或负数 `activeIndex` 自动安全钳位至 `0 until totalCount`；
     * - 负数半径自动归零，`prefetchRadius` 至少覆盖 `visibleRadius`。
     */
    fun computeDeckWindow(
        activeIndex: Int,
        totalCount: Int,
        visibleRadius: Int = DEFAULT_VISIBLE_RADIUS,
        prefetchRadius: Int = DEFAULT_PREFETCH_RADIUS,
    ): DeckWindowSpec {
        if (totalCount <= 0) {
            return DeckWindowSpec(
                centerIndex = 0,
                visibleIndices = IntRange.EMPTY,
                prefetchIndices = IntRange.EMPTY,
                totalCount = 0,
            )
        }
        val lastIndex = totalCount - 1
        val clampedCenter = activeIndex.coerceIn(0, lastIndex)
        val safeVisibleRadius = visibleRadius.coerceAtLeast(0)
        val safePrefetchRadius = prefetchRadius.coerceAtLeast(safeVisibleRadius)

        val visibleStart = (clampedCenter - safeVisibleRadius).coerceAtLeast(0)
        val visibleEnd = (clampedCenter + safeVisibleRadius).coerceAtMost(lastIndex)

        val prefetchStart = (clampedCenter - safePrefetchRadius).coerceAtLeast(0)
        val prefetchEnd = (clampedCenter + safePrefetchRadius).coerceAtMost(lastIndex)

        return DeckWindowSpec(
            centerIndex = clampedCenter,
            visibleIndices = visibleStart..visibleEnd,
            prefetchIndices = prefetchStart..prefetchEnd,
            totalCount = totalCount,
        )
    }

    /**
     * 构建不可变 `id -> index` 查找映射，供大列表 `O(1)` 索引定位。
     */
    fun buildRecordIdIndexMap(records: List<MemoryRecord>): Map<String, Int> {
        if (records.isEmpty()) return emptyMap()
        val map = LinkedHashMap<String, Int>(records.size * 2)
        for (index in records.indices) {
            val id = records[index].id
            if (id.isNotEmpty() && !map.containsKey(id)) {
                map[id] = index
            }
        }
        return map
    }

    /**
     * 基于预构建的 `id -> index` 映射执行 `O(1)` 展品索引查找，替代大列表线性扫描。
     */
    fun resolveRecordIndexById(
        idIndexMap: Map<String, Int>,
        recordId: String?,
    ): Int? {
        if (recordId.isNullOrBlank() || idIndexMap.isEmpty()) return null
        val index = idIndexMap[recordId] ?: return null
        return index.takeIf { it >= 0 }
    }

    /**
     * 按待导入照片数量动态估算所需最小可用磁盘空间：每张保守 8 MB + 16 MB 安全缓冲。
     * 对 `<= 0` 张安全返回 `0L`。
     */
    fun estimateBatchImportRequiredBytes(photoCount: Int): Long {
        if (photoCount <= 0) return 0L
        return photoCount.toLong() * BATCH_IMPORT_PER_PHOTO_BYTES + BATCH_IMPORT_BUFFER_BYTES
    }

    /**
     * 执行低磁盘空间三级预检：
     * - 对负数/异常字节数安全钳位防御（不溢出、不崩溃）；
     * - `availableBytes < requiredBytes` -> [StorageHealthLevel.CRITICAL_BLOCKED]，`canProceed = false`；
     * - `availableBytes < LOW_STORAGE_WARNING_BYTES` -> [StorageHealthLevel.LOW_WARNING]，`canProceed = true`；
     * - 其余情况 -> [StorageHealthLevel.HEALTHY]，`canProceed = true`，`userMessage = null`。
     */
    fun evaluateStoragePreflight(
        availableBytes: Long,
        requiredBytes: Long,
    ): StoragePreflightResult {
        val safeAvailable = availableBytes.coerceAtLeast(0L)
        val safeRequired = requiredBytes.coerceAtLeast(0L)

        if (safeAvailable < safeRequired) {
            return StoragePreflightResult(
                level = StorageHealthLevel.CRITICAL_BLOCKED,
                availableBytes = safeAvailable,
                requiredBytes = safeRequired,
                canProceed = false,
                userMessage = CRITICAL_STORAGE_USER_MESSAGE,
            )
        }

        if (safeAvailable < LOW_STORAGE_WARNING_BYTES) {
            return StoragePreflightResult(
                level = StorageHealthLevel.LOW_WARNING,
                availableBytes = safeAvailable,
                requiredBytes = safeRequired,
                canProceed = true,
                userMessage = "设备仅剩 ${formatMegabytesLabel(safeAvailable)} 空间，记得留出一点富余哦",
            )
        }

        return StoragePreflightResult(
            level = StorageHealthLevel.HEALTHY,
            availableBytes = safeAvailable,
            requiredBytes = safeRequired,
            canProceed = true,
            userMessage = null,
        )
    }

    /**
     * 将字节数格式化为等宽数字（`tnum`）友好的兆字节容量文案（例如 `24 MB`、`64 MB`、`0 MB`）。
     * 负数或 0 安全兜底为 `0 MB`。
     */
    fun formatMegabytesLabel(bytes: Long): String {
        val safeBytes = bytes.coerceAtLeast(0L)
        val megabytes = safeBytes / BYTES_PER_MIB
        return "$megabytes MB"
    }
}
