package com.lifecamera.app.ui.museum

import kotlin.math.abs

/**
 * 首页屏幕手势热区划分（已移除顶部下拉相册入口，相册统一集成于 Pico Cam 左右切换页）。
 */
enum class RackTouchZone {
    /** 顶部 0% ~ 22%（覆盖抬头区）：仅允许水平旋转，绝不下拉呼出独立相册抽屉。 */
    TOP_ALBUM,
    /** 中部 22% ~ 84%（3D 明信片架主舞台）：方向锁区分左右旋转 / 上下滚动 / 底部边界接力相机。 */
    MIDDLE_RACK,
    /** 底部 84% ~ 100%（约底边 120dp）：向上滑无条件路由给底部 Pico Cam（支持二段上拉专业模式）。 */
    BOTTOM_CAMERA,
}

/**
 * 首页手势路由目标。
 */
enum class RackGestureRoute {
    /** 尚未超过触控阈值或仍在边界缓冲内。 */
    UNDECIDED,
    /** 驱动 3D 明信片架 360° 水平旋转 + 90° 磁吸。 */
    RACK_ROTATE_HORIZONTAL,
    /** 驱动 > 24 张明信片架流畅上下惯性滚动。 */
    RACK_SCROLL_VERTICAL,
    /** 已废弃的顶部下拉相册路由（保留枚举项以兼容旧引用，首页不再路由至此）。 */
    PULL_DOWN_ALBUM,
    /** 路由给底部上滑相机（Pico Cam / Pro Camera 二段上拉）。 */
    PULL_UP_CAMERA,
}

/**
 * 书架上下滚动 / 书架左右旋转 / 底部上滑呼出相机 / 顶部下拉呼出系统相册
 * 四向零冲突手势热区与方向锁仲裁契约（纯 Kotlin，供 `PostcardRackGestureContractTest` 严密覆盖）。
 */
object PostcardRackGestureContract {
    /** Zone 1 上界：屏幕顶部 0% ~ 22%。 */
    const val TOP_ALBUM_ZONE_END_FRACTION: Float = 0.22f

    /** Zone 2 下界：屏幕底部 84% ~ 100%。 */
    const val BOTTOM_CAMERA_ZONE_START_FRACTION: Float = 0.84f

    /** 中部热区主轴方向锁触控阈值（dp）。 */
    const val AXIS_LOCK_THRESHOLD_DP: Float = 8f

    /** 横向主导判定斜率系数：`|dx| >= |dy| * 0.9f` 即锁定为 3D 水平旋转。 */
    const val HORIZONTAL_DOMINANCE_FACTOR: Float = 0.9f

    /** 中部热区在顶/底边界（或 <= 24 张无需滚动时）继续拖拽接力至相册/相机的阈值（dp）。 */
    const val BOUNDARY_HANDOFF_THRESHOLD_DP: Float = 18f

    /** 触顶松手后防止连续快滑误拉顶部相册抽屉的冷却锁时长（毫秒，Zone 1 直接下拉不受影响）。 */
    const val TOP_EDGE_COOLDOWN_MS: Long = 220L

    /** 滚动中触顶/触底时的轻柔橡皮筋弹性过冲阻尼系数（deltaY * 0.22f）。 */
    const val OVERSCROLL_DAMPING_FACTOR: Float = 0.22f

    /** 判定架体是否处于顶部/底部边缘的像素容差（px）。 */
    const val EDGE_EPSILON_PX: Float = 1f

    /**
     * 判断当前触摸是否处于触顶冷却锁窗口内（0 <= now - lastRelease < cooldownMs）。
     */
    fun isTopEdgeCooldownActive(
        nowUptimeMs: Long,
        lastTopEdgeReleaseUptimeMs: Long,
        cooldownMs: Long = TOP_EDGE_COOLDOWN_MS,
    ): Boolean {
        if (lastTopEdgeReleaseUptimeMs <= 0L || cooldownMs <= 0L) return false
        val elapsed = nowUptimeMs - lastTopEdgeReleaseUptimeMs
        return elapsed in 0L until cooldownMs
    }

    /**
     * 计算滚动触顶/触底时的轻柔橡皮筋弹性过冲增量。
     */
    fun computeRubberBandOverscrollDelta(deltaY: Float): Float {
        if (!deltaY.isFinite()) return 0f
        return deltaY * OVERSCROLL_DAMPING_FACTOR
    }

    /**
     * 根据手指落点在屏幕高度中的归一化比例（0f..1f）判定所属热区。
     */
    fun resolveTouchZone(startYFraction: Float): RackTouchZone {
        val y = if (startYFraction.isFinite()) startYFraction.coerceIn(0f, 1f) else 0.5f
        return when {
            y <= TOP_ALBUM_ZONE_END_FRACTION -> RackTouchZone.TOP_ALBUM
            y >= BOTTOM_CAMERA_ZONE_START_FRACTION -> RackTouchZone.BOTTOM_CAMERA
            else -> RackTouchZone.MIDDLE_RACK
        }
    }

    /**
     * 判断当前照片数量是否需要明信片架纵向滚动（超过 24 张即 tierCount > 3）。
     */
    fun canRackScrollVertically(totalPhotos: Int): Boolean {
        return PostcardRackContract.computeTierCount(totalPhotos) > PostcardRackContract.DEFAULT_TIERS
    }

    /**
     * 仲裁当前手势应归属的路由目标（严格按单次触摸会话隔离）：
     * 1. Zone 1（顶部 `0% ~ 22%`）：向下拖超 `8.dp` 且纵向为主 → 无条件 `PULL_DOWN_ALBUM`（不受冷却锁影响）；
     * 2. Zone 2（底部 `84% ~ 100%`）：向上拖超 `8.dp` 且纵向为主 → 无条件 `PULL_UP_CAMERA`；
     * 3. Zone 3（中部 `22% ~ 84%`）：
     *    - 未超 `8.dp` 保持 `UNDECIDED`；
     *    - `|dx| >= |dy| * 0.9f` → `RACK_ROTATE_HORIZONTAL`；
     *    - 否则纵向主导：
     *      - 若触摸起手时未在顶部（`!startedAtTopEdge`）或未在底部（`!startedAtBottomEdge`），则整次触摸会话锁死为 `RACK_SCROLL_VERTICAL`（即使滑至触顶/触底也绝不泄漏给相册或相机）；
     *      - 若起手已在顶部但处于 220ms 触顶冷却锁内（`topEdgeCooldownActive`），向下拖动保持为架体弹性过冲（可滚动时 `RACK_SCROLL_VERTICAL`，否则 `UNDECIDED`），绝不误触发相册抽屉；
     *      - 仅当起手已触顶且未在冷却锁内，向下累计超 `18.dp` → 平滑接力 `PULL_DOWN_ALBUM`；
     *      - 仅当起手已触底，向上累计超 `18.dp` → 平滑接力 `PULL_UP_CAMERA`。
     */
    fun resolveGestureRoute(
        zone: RackTouchZone,
        totalDxDp: Float,
        totalDyDp: Float,
        canScrollVertically: Boolean,
        isAtTopEdge: Boolean,
        isAtBottomEdge: Boolean,
        startedAtTopEdge: Boolean = isAtTopEdge,
        startedAtBottomEdge: Boolean = isAtBottomEdge,
        topEdgeCooldownActive: Boolean = false,
    ): RackGestureRoute {
        val absDx = abs(totalDxDp)
        val absDy = abs(totalDyDp)

        // 未超过 8dp 主轴锁定阈值前不轻易抢占点击事件
        if (absDx < AXIS_LOCK_THRESHOLD_DP && absDy < AXIS_LOCK_THRESHOLD_DP) {
            return RackGestureRoute.UNDECIDED
        }

        // Zone 1：顶部热区不再下拉呼出独立相册抽屉，仅响应水平旋转（相册已集成到 Pico Cam 内左右切换）
        if (zone == RackTouchZone.TOP_ALBUM) {
            if (absDx >= AXIS_LOCK_THRESHOLD_DP && absDx >= absDy * HORIZONTAL_DOMINANCE_FACTOR) {
                return RackGestureRoute.RACK_ROTATE_HORIZONTAL
            }
            if (totalDyDp >= AXIS_LOCK_THRESHOLD_DP && absDy >= absDx && canScrollVertically) {
                return RackGestureRoute.RACK_SCROLL_VERTICAL
            }
            return RackGestureRoute.UNDECIDED
        }

        // Zone 2：底部热区向上滑动无条件路由给底部相机
        if (zone == RackTouchZone.BOTTOM_CAMERA) {
            if (totalDyDp <= -AXIS_LOCK_THRESHOLD_DP && absDy >= absDx) {
                return RackGestureRoute.PULL_UP_CAMERA
            }
            if (absDx >= AXIS_LOCK_THRESHOLD_DP && absDx >= absDy * HORIZONTAL_DOMINANCE_FACTOR) {
                return RackGestureRoute.RACK_ROTATE_HORIZONTAL
            }
            return RackGestureRoute.UNDECIDED
        }

        // Zone 3：中部架体交互区
        if (absDx >= absDy * HORIZONTAL_DOMINANCE_FACTOR) {
            return RackGestureRoute.RACK_ROTATE_HORIZONTAL
        }

        // 纵向主导
        val isDraggingDown = totalDyDp > 0f
        if (isDraggingDown) {
            // 首页不再存在顶部下拉相册入口：可滚动时始终归属架体纵向滚动（含顶部弹性过冲），不可滚动时保持 UNDECIDED
            return if (canScrollVertically) {
                RackGestureRoute.RACK_SCROLL_VERTICAL
            } else {
                RackGestureRoute.UNDECIDED
            }
        } else {
            // 起手时未处于底部，或当前未处于底部：整次触摸会话锁死为架体纵向滚动
            if (canScrollVertically && (!startedAtBottomEdge || !isAtBottomEdge)) {
                return RackGestureRoute.RACK_SCROLL_VERTICAL
            }
            // 起手已触底（或 <= 24 张无需滚动），继续上拉超 18dp 平滑接力底部相机
            return if (totalDyDp <= -BOUNDARY_HANDOFF_THRESHOLD_DP) {
                RackGestureRoute.PULL_UP_CAMERA
            } else {
                RackGestureRoute.UNDECIDED
            }
        }
    }
}
