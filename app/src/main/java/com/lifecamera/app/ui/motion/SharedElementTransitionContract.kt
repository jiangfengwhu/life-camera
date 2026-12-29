package com.lifecamera.app.ui.motion

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.ui.geometry.Rect
import com.lifecamera.app.data.MemoryRecord

/**
 * 首页 3D 星海卡组 ↔ 展品详情页共享元素过渡与防连点纯 Kotlin 契约（支持 JVM 单元测试）：
 * - 统一规范共享元素唯一键（[artworkSharedKey] / [frameSharedKey]），彻底杜绝键碰撞与切换闪烁；
 * - 统一进/出物理弹簧曲线参数（无过冲高质感机械落位，严禁 `fadeIn`/`fadeOut`/`Crossfade`）；
 * - 提供 [NavigationDebounceGuard] 过渡防连点守卫（默认 320ms 窗口），杜绝双击展品卡片重复入栈或状态竞态；
 * - 提供 [resolveReturnDeckIndex] 安全归位索引解析，确保正常返回、下拉弹性返回或删除展品后 3D 卡组索引始终有效不越界。
 */
object SharedElementTransitionContract {

    /** 共享元素键前缀：相框实体外框容器。 */
    const val FRAME_KEY_PREFIX: String = "exhibit-frame-"

    /** 共享元素键前缀：内嵌摄影作品画布。 */
    const val ARTWORK_KEY_PREFIX: String = "exhibit-artwork-"

    /** 进入展品详情页物理弹簧阻尼比（接近临界阻尼，平滑落位零过冲抖动）。 */
    const val ENTER_DAMPING_RATIO: Float = 0.86f

    /** 进入展品详情页物理弹簧刚度（沉稳流畅的展厅空间飞跃手感）。 */
    const val ENTER_STIFFNESS: Float = 340f

    /** 退出详情页返回 3D 星海卡组物理弹簧阻尼比（略高阻尼，精准归巢零弹跳残影）。 */
    const val EXIT_DAMPING_RATIO: Float = 0.88f

    /** 退出详情页返回 3D 星海卡组物理弹簧刚度（略快回弹响应，顺手干脆）。 */
    const val EXIT_STIFFNESS: Float = 380f

    /** 默认导航防连点时间窗口（毫秒），防止快速双击展品引发重叠过渡竞态。 */
    const val DEFAULT_DEBOUNCE_WINDOW_MS: Long = 320L

    /** 生成稳定无碰撞的画作内窗共享元素键。 */
    fun artworkSharedKey(recordId: String): String =
        "$ARTWORK_KEY_PREFIX${normalizeRecordId(recordId)}"

    /** 生成稳定无碰撞的 3D 装裱画框外层共享元素键。 */
    fun frameSharedKey(recordId: String): String =
        "$FRAME_KEY_PREFIX${normalizeRecordId(recordId)}"

    /** 进入展品详情页共享元素边界变换物理弹簧规格。 */
    fun enterBoundsSpring(): SpringSpec<Rect> = spring(
        dampingRatio = ENTER_DAMPING_RATIO,
        stiffness = ENTER_STIFFNESS,
    )

    /** 退出详情页返回首页卡组共享元素边界变换物理弹簧规格。 */
    fun exitBoundsSpring(): SpringSpec<Rect> = spring(
        dampingRatio = EXIT_DAMPING_RATIO,
        stiffness = EXIT_STIFFNESS,
    )

    /** 按进/出方向返回统一的共享元素物理弹簧规格。 */
    fun boundsSpring(isEntering: Boolean): SpringSpec<Rect> =
        if (isEntering) enterBoundsSpring() else exitBoundsSpring()

    /**
     * 解析从详情页返回首页 3D 星海卡组时的目标索引：
     * - 空画册时严格归零 `0`；
     * - 若 [returningRecordId] 仍在 [records] 中，精确停留在同一张展品索引；
     * - 若展品已在详情页被删除或未提供 ID，则将 [fallbackIndex] 安全钳位至邻近合法区间 `0..records.lastIndex`。
     */
    fun resolveReturnDeckIndex(
        records: List<MemoryRecord>,
        returningRecordId: String?,
        fallbackIndex: Int,
    ): Int {
        if (records.isEmpty()) return 0
        if (!returningRecordId.isNullOrBlank()) {
            val matchedIndex = records.indexOfFirst { it.id == returningRecordId }
            if (matchedIndex >= 0) {
                return matchedIndex
            }
        }
        return fallbackIndex.coerceIn(0, records.lastIndex)
    }

    private fun normalizeRecordId(recordId: String): String =
        recordId.trim().ifEmpty { "unknown" }
}

/**
 * 过渡期导航防连点守卫（纯 Kotlin 可单测）：
 * 在 [windowMs] 时间窗口内拒绝重复触发导航入栈/退出，超时后自动放行。
 */
class NavigationDebounceGuard(
    val windowMs: Long = SharedElementTransitionContract.DEFAULT_DEBOUNCE_WINDOW_MS,
) {
    private var lastAcceptedMs: Long = Long.MIN_VALUE

    init {
        require(windowMs >= 0L) { "防连点窗口时长不得为负数: $windowMs" }
    }

    /**
     * 尝试获取本次导航触发权：
     * - 若距上次放行不足 [windowMs]，返回 `false` 拦截连点；
     * - 若已超过窗口或首次触发，记录 [nowMs] 并返回 `true`。
     */
    fun tryAcquire(nowMs: Long): Boolean {
        if (isLocked(nowMs)) {
            return false
        }
        lastAcceptedMs = nowMs
        return true
    }

    /** 查询在 [nowMs] 时刻是否仍处于防连点锁定窗口内（不修改内部状态）。 */
    fun isLocked(nowMs: Long): Boolean {
        if (lastAcceptedMs == Long.MIN_VALUE) return false
        val elapsed = nowMs - lastAcceptedMs
        return elapsed in 0L until windowMs
    }

    /** 重置守卫状态（例如展品被删除强制退出或重置会话时调用）。 */
    fun reset() {
        lastAcceptedMs = Long.MIN_VALUE
    }
}
