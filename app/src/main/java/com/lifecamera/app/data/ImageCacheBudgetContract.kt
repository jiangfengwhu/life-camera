package com.lifecamera.app.data

/**
 * 图像分层缓存与解码预算参数（按设备内存档位动态收敛，防止高像素原图引发 OOM）：
 * - [memoryCachePercent]：Coil 内存缓存占可用堆比例（严格收敛在安全区间，上限 22%）；
 * - [diskCacheMaxBytes]：独立磁盘缓存目录（`coil_image_cache`）字节上限；
 * - [maxDisplayDecodePx]：画廊 3D 卡组与展品详情页适屏解码长边像素上限。
 */
data class ImageCacheBudget(
    val memoryCachePercent: Double,
    val diskCacheMaxBytes: Long,
    val maxDisplayDecodePx: Int,
)

/**
 * 系统低内存回调（`ComponentCallbacks2.onTrimMemory` / `onLowMemory`）分级释放动作。
 */
enum class CacheTrimAction {
    /** 内存充裕或轻度前台波动，暂不主动驱逐缓存。 */
    NONE,

    /** 中度内存压力或退至后台，温和修剪非活跃内存缓存。 */
    TRIM_HALF,

    /** 严重内存告警，立即清空内存缓存并释放非必要调色板缓存以杜绝 OOM。 */
    CLEAR_MEMORY_CACHE,
}

/**
 * 第 25 轮冷启动与图像内存管线纯 Kotlin 契约（支持 JVM 单元测试直接验证）：
 * 1. 按设备 `memoryClassMb` 与 `isLowRamDevice` 动态计算 Coil 内存/磁盘缓存与适屏解码预算；
 * 2. 为首页 3D 星海卡组按距离优先顺序（`+1, -1, +2, -2`）生成邻近 ±2 展品静默预取索引；
 * 3. 将系统 `TRIM_MEMORY_*` 告警等级精准映射为分层自愈释放动作。
 */
object ImageCacheBudgetContract {

    /** 独立 Coil 磁盘缓存子目录名称。 */
    const val DISK_CACHE_DIR_NAME: String = "coil_image_cache"

    /** 冷启动防白闪纯黑背景色（与首页劳斯莱斯星空顶 `#010102` 零闪烁衔接）。 */
    const val COLD_START_BACKGROUND_HEX: String = "#010102"

    /** 默认 3D 卡组邻近静默预取半径（±2 张展品）。 */
    const val DEFAULT_PREFETCH_RADIUS: Int = 2

    /** 内存档位阈值（MB）。 */
    const val LOW_RAM_THRESHOLD_MB: Int = 192
    const val FLAGSHIP_RAM_THRESHOLD_MB: Int = 384

    /** 低内存设备（`isLowRamDevice` 或 `<= 192MB`）保守档位参数。 */
    const val LOW_RAM_MEMORY_CACHE_PERCENT: Double = 0.15
    const val LOW_RAM_DISK_CACHE_BYTES: Long = 32L * 1024L * 1024L
    const val LOW_RAM_MAX_DECODE_PX: Int = 1440

    /** 标准内存设备（`193MB..383MB`）均衡档位参数。 */
    const val STANDARD_MEMORY_CACHE_PERCENT: Double = 0.18
    const val STANDARD_DISK_CACHE_BYTES: Long = 48L * 1024L * 1024L
    const val STANDARD_MAX_DECODE_PX: Int = 1728

    /** 旗舰内存设备（`>= 384MB`）高流畅档位参数。 */
    const val FLAGSHIP_MEMORY_CACHE_PERCENT: Double = 0.22
    const val FLAGSHIP_DISK_CACHE_BYTES: Long = 64L * 1024L * 1024L
    const val FLAGSHIP_MAX_DECODE_PX: Int = 2048

    /** 与 `android.content.ComponentCallbacks2.TRIM_MEMORY_*` 对齐的纯 Kotlin 常量。 */
    const val TRIM_MEMORY_RUNNING_MODERATE: Int = 5
    const val TRIM_MEMORY_RUNNING_LOW: Int = 10
    const val TRIM_MEMORY_RUNNING_CRITICAL: Int = 15
    const val TRIM_MEMORY_UI_HIDDEN: Int = 20
    const val TRIM_MEMORY_BACKGROUND: Int = 40
    const val TRIM_MEMORY_MODERATE: Int = 60
    const val TRIM_MEMORY_COMPLETE: Int = 80

    /**
     * 根据设备堆内存档位与低内存标记计算安全分层缓存预算。
     * 对 `<= 0` 或负数异常 `memoryClassMb` 自动按低内存保守档位安全兜底。
     */
    fun computeCacheBudget(
        memoryClassMb: Int,
        isLowRamDevice: Boolean,
    ): ImageCacheBudget {
        if (isLowRamDevice || memoryClassMb <= LOW_RAM_THRESHOLD_MB) {
            return ImageCacheBudget(
                memoryCachePercent = LOW_RAM_MEMORY_CACHE_PERCENT,
                diskCacheMaxBytes = LOW_RAM_DISK_CACHE_BYTES,
                maxDisplayDecodePx = LOW_RAM_MAX_DECODE_PX,
            )
        }
        if (memoryClassMb >= FLAGSHIP_RAM_THRESHOLD_MB) {
            return ImageCacheBudget(
                memoryCachePercent = FLAGSHIP_MEMORY_CACHE_PERCENT,
                diskCacheMaxBytes = FLAGSHIP_DISK_CACHE_BYTES,
                maxDisplayDecodePx = FLAGSHIP_MAX_DECODE_PX,
            )
        }
        return ImageCacheBudget(
            memoryCachePercent = STANDARD_MEMORY_CACHE_PERCENT,
            diskCacheMaxBytes = STANDARD_DISK_CACHE_BYTES,
            maxDisplayDecodePx = STANDARD_MAX_DECODE_PX,
        )
    }

    /**
     * 按距离优先顺序（`+1, -1, +2, -2` ...）返回合法且不重复的 3D 卡组邻近预取索引列表。
     * 空画册、单张画册、越界焦点索引或非正半径均安全返回空列表。
     */
    fun computeDeckPrefetchIndices(
        currentIndex: Int,
        totalCount: Int,
        radius: Int = DEFAULT_PREFETCH_RADIUS,
    ): List<Int> {
        if (totalCount <= 1 || radius <= 0 || currentIndex !in 0 until totalCount) {
            return emptyList()
        }
        val result = ArrayList<Int>(radius * 2)
        for (distance in 1..radius) {
            val next = currentIndex + distance
            if (next in 0 until totalCount) {
                result.add(next)
            }
            val prev = currentIndex - distance
            if (prev in 0 until totalCount) {
                result.add(prev)
            }
        }
        return result
    }

    /**
     * 将系统 `onTrimMemory(level)` 内存告警等级映射为分层缓存释放动作。
     */
    fun resolveTrimMemoryAction(level: Int): CacheTrimAction = when {
        level >= TRIM_MEMORY_MODERATE || level == TRIM_MEMORY_RUNNING_CRITICAL -> {
            CacheTrimAction.CLEAR_MEMORY_CACHE
        }
        level >= TRIM_MEMORY_UI_HIDDEN || level == TRIM_MEMORY_RUNNING_LOW -> {
            CacheTrimAction.TRIM_HALF
        }
        else -> CacheTrimAction.NONE
    }
}
