package com.lifecamera.app.ui.museum

import kotlin.math.abs

/**
 * 首页屏幕三区手势热区划分。
 */
enum class RackTouchZone {
    /** 顶部 0% ~ 22%（覆盖抬头区）：向下滑无条件路由给系统相册抽屉。 */
    TOP_ALBUM,
    /** 中部 22% ~ 84%（3D 明信片架主舞台）：方向锁区分左右旋转 / 上下滚动 / 边界接力。 */
    MIDDLE_RACK,
    /** 底部 84% ~ 100%（约底边 120dp）：向上滑无条件路由给底部相机（支持二段上拉）。 */
    BOTTOM_CAMERA,
}

/**
 * 三者零冲突手势路由目标。
 */
enum class RackGestureRoute {
    /** 尚未超过触控阈值或仍在边界缓冲内。 */
    UNDECIDED,
    /** 驱动 3D 明信片架 360° 水平旋转 + 90° 磁吸。 */
    RACK_ROTATE_HORIZONTAL,
    /** 驱动 > 24 张明信片架流畅上下惯性滚动。 */
    RACK_SCROLL_VERTICAL,
    /** 路由给顶部下拉系统相册抽屉（DarkroomContactSheetDrawer）。 */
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
     * 仲裁当前手势应归属的路由目标：
     * 1. Zone 1（顶部 `0% ~ 22%`）：向下拖超 `8.dp` 且纵向为主 → 无条件 `PULL_DOWN_ALBUM`；
     * 2. Zone 2（底部 `84% ~ 100%`）：向上拖超 `8.dp` 且纵向为主 → 无条件 `PULL_UP_CAMERA`；
     * 3. Zone 3（中部 `22% ~ 84%`）：
     *    - 未超 `8.dp` 保持 `UNDECIDED`；
     *    - `|dx| >= |dy| * 0.9f` → `RACK_ROTATE_HORIZONTAL`；
     *    - 否则纵向主导：
     *      - 若可滚动且（向下未触顶 或 向上未触底）→ `RACK_SCROLL_VERTICAL`；
     *      - 若向下且已触顶（含 <= 24 张）：累计超 `18.dp` → 接力 `PULL_DOWN_ALBUM`；
     *      - 若向上且已触底（含 <= 24 张）：累计超 `18.dp` → 接力 `PULL_UP_CAMERA`。
     */
    fun resolveGestureRoute(
        zone: RackTouchZone,
        totalDxDp: Float,
        totalDyDp: Float,
        canScrollVertically: Boolean,
        isAtTopEdge: Boolean,
        isAtBottomEdge: Boolean,
    ): RackGestureRoute {
        val absDx = abs(totalDxDp)
        val absDy = abs(totalDyDp)

        // 未超过 8dp 主轴锁定阈值前不轻易抢占点击事件
        if (absDx < AXIS_LOCK_THRESHOLD_DP && absDy < AXIS_LOCK_THRESHOLD_DP) {
            return RackGestureRoute.UNDECIDED
        }

        // Zone 1：顶部热区向下滑动无条件路由给系统相册抽屉
        if (zone == RackTouchZone.TOP_ALBUM) {
            if (totalDyDp >= AXIS_LOCK_THRESHOLD_DP && absDy >= absDx) {
                return RackGestureRoute.PULL_DOWN_ALBUM
            }
            if (absDx >= AXIS_LOCK_THRESHOLD_DP && absDx >= absDy * HORIZONTAL_DOMINANCE_FACTOR) {
                return RackGestureRoute.RACK_ROTATE_HORIZONTAL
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
            if (canScrollVertically && !isAtTopEdge) {
                return RackGestureRoute.RACK_SCROLL_VERTICAL
            }
            // 已触顶（或 <= 24 张无需滚动），继续下拉超 18dp 平滑接力系统相册抽屉
            return if (totalDyDp >= BOUNDARY_HANDOFF_THRESHOLD_DP) {
                RackGestureRoute.PULL_DOWN_ALBUM
            } else {
                RackGestureRoute.UNDECIDED
            }
        } else {
            if (canScrollVertically && !isAtBottomEdge) {
                return RackGestureRoute.RACK_SCROLL_VERTICAL
            }
            // 已触底（或 <= 24 张无需滚动），继续上拉超 18dp 平滑接力底部相机
            return if (totalDyDp <= -BOUNDARY_HANDOFF_THRESHOLD_DP) {
                RackGestureRoute.PULL_UP_CAMERA
            } else {
                RackGestureRoute.UNDECIDED
            }
        }
    }
}
