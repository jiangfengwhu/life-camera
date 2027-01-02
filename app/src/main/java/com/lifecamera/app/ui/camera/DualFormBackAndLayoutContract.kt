package com.lifecamera.app.ui.camera

import com.lifecamera.app.ui.darkroom.DarkroomBatchImportContract

/**
 * R115 双形态相机与内嵌相册分层系统返回目标：
 * - [COLLAPSE_PRO_TO_PICO]：全屏 `(Not Boring) Camera` 退回半屏 `Pico Cam`；
 * - [SWITCH_ALBUM_TO_CAMERA]：半屏内嵌相册页退回半屏 `Pico Cam` 相机页；
 * - [DISMISS_CAMERA_DRAWER]：半屏 `Pico Cam` 相机页关闭抽屉回到 3D 书架；
 * - [NONE]：相机已关闭或正在拍照锁定期，忽略返回操作。
 */
internal enum class DualFormBackTarget {
    COLLAPSE_PRO_TO_PICO,
    SWITCH_ALBUM_TO_CAMERA,
    DISMISS_CAMERA_DRAWER,
    NONE,
}

/**
 * R115 紧凑屏（如 `360dp×640dp` / 分屏）与常规屏（如 `412dp×915dp`）Pico 机身高度与取景器防挤压分配快照。
 */
internal data class CompactPicoLayoutSpec(
    val isCompactHeight: Boolean,
    val picoBudgetHeightDp: Float,
    val picoHeightRatio: Float,
    val minProtectedViewfinderSizeDp: Float,
    val proViewfinderSafeMaxHeightDp: Float,
)

/**
 * R115 相册单次 9 张上限微提示冷却节流决策结果。
 */
internal data class AlbumLimitNoticeDecision(
    val shouldShowOrRefresh: Boolean,
    val nextLastShownAtMs: Long,
    val message: String,
)

/**
 * R115 纯 Kotlin 契约（零 Android / Compose 依赖，支持 JVM 单元测试）：
 * 1. 分层系统返回 `BackHandler` 决策状态机；
 * 2. 内嵌相册保活与离屏无障碍语义隔离判定；
 * 3. 紧凑屏（`360dp×640dp` / 分屏）半屏取景器防挤压与安全高度动态分配；
 * 4. 单次 9 张上限可见微提示文案与防重复弹出冷却节流。
 */
internal object DualFormBackAndLayoutContract {

    /** 判定当前位于内嵌相册页的分页阈值（`picoPageAnim >= 0.5f`） */
    const val ALBUM_PAGE_BACK_THRESHOLD: Float = 0.5f

    /** 内嵌相册完全离屏阈值（`<= 0.005f`） */
    const val ALBUM_OFFSCREEN_THRESHOLD: Float = 0.005f

    /** Pro 展开超过此阈值时内嵌相册视作完全离屏 */
    const val ALBUM_OFFSCREEN_PRO_EXPAND_THRESHOLD: Float = 0.2f

    /** Pico 相机页完全离屏阈值（已滑至相册页或已全屏展开 Pro） */
    const val PICO_CAMERA_OFFSCREEN_THRESHOLD: Float = 0.995f

    /** 紧凑屏判定高度阈值（dp）：低于 `720dp`（如 `360dp×640dp` 或分屏）启用动态安全高度保护 */
    const val COMPACT_SCREEN_HEIGHT_THRESHOLD_DP: Float = 720f

    /** 紧凑屏插值下限参考高度（dp） */
    const val ULTRA_COMPACT_SCREEN_HEIGHT_DP: Float = 480f

    /** 常规屏默认 Pico 半屏高度占比（与既有大屏比例 100% 一致） */
    const val STANDARD_PICO_HEIGHT_RATIO: Float = 0.56f

    /** 常规屏 Pico 半屏最大占比 */
    const val STANDARD_PICO_MAX_RATIO: Float = 0.62f

    /** 紧凑屏动态扩展后的最大占比上限（严守 <= 0.76f，顶部始终保留书架呼吸透出带） */
    const val COMPACT_PICO_MAX_RATIO: Float = 0.76f

    /** 紧凑屏平滑递增的目标占比增量（0.56f -> 0.66f） */
    const val COMPACT_PICO_RATIO_BOOST: Float = 0.10f

    /** 顶部状态栏下方至少保留的书架透出高度（dp），避免紧凑屏半屏抽屉撞顶 */
    const val MIN_TOP_PEEK_BELOW_STATUS_BAR_DP: Float = 40f

    /** 常规屏 Pico 机身最小高度兜底（dp） */
    const val STANDARD_MIN_PICO_BUDGET_DP: Float = 330f

    /** 紧凑屏 1:1 取景器最小保护边长（dp，保证取景器清晰可用且不裁切底栏） */
    const val COMPACT_MIN_PROTECTED_VIEWFINDER_DP: Float = 144f

    /** 极端矮分屏下 Pro 取景器最小保护高度（dp） */
    const val MIN_PRO_VIEWFINDER_HEIGHT_DP: Float = 120f

    /** 常规屏 Pro 取景器默认下限高度（dp） */
    const val STANDARD_PRO_MIN_VIEWFINDER_HEIGHT_DP: Float = 220f

    /** 默认兜底屏幕高度（dp） */
    const val FALLBACK_SCREEN_HEIGHT_DP: Float = 640f

    /** 单次 9 张上限微提示中文文案 */
    const val SELECTION_LIMIT_NOTICE_TEXT: String =
        "单次最多放入 ${DarkroomBatchImportContract.MAX_BATCH_SELECTION} 张明信片"

    /** 微提示胶囊自动消隐时长（ms，约 1.8s） */
    const val SELECTION_LIMIT_NOTICE_DURATION_MS: Long = 1800L

    /** 防重复弹出的冷却节流窗口（ms） */
    const val SELECTION_LIMIT_NOTICE_COOLDOWN_MS: Long = 1200L

    /**
     * 决定系统返回键的分层退回目标：
     * 全屏 `(Not Boring) Camera` -> 半屏 `Pico Cam` -> 半屏内嵌相册退回半屏相机 -> 半屏相机关闭抽屉回到 3D 书架。
     */
    fun resolveBackTarget(
        cameraMode: CameraFormMode,
        picoPageProgress: Float,
        isCapturing: Boolean = false,
    ): DualFormBackTarget {
        if (cameraMode == CameraFormMode.CLOSED || isCapturing) {
            return DualFormBackTarget.NONE
        }
        return when (cameraMode) {
            CameraFormMode.PRO_FULLSCREEN -> DualFormBackTarget.COLLAPSE_PRO_TO_PICO
            CameraFormMode.PICO_PORTABLE -> {
                if (picoPageProgress.isFinite() && picoPageProgress >= ALBUM_PAGE_BACK_THRESHOLD) {
                    DualFormBackTarget.SWITCH_ALBUM_TO_CAMERA
                } else {
                    DualFormBackTarget.DISMISS_CAMERA_DRAWER
                }
            }
            CameraFormMode.CLOSED -> DualFormBackTarget.NONE
        }
    }

    /**
     * 判断内嵌相册页是否应保持挂载以保活滚动位置与选中集：
     * - 相机抽屉关闭（`CLOSED`）时释放；
     * - 抽屉存活期间，只要用户已访问过相册或当前正在向相册页滑动，即保持挂载（离屏停驻不销毁）。
     */
    fun shouldKeepAlbumMounted(
        cameraMode: CameraFormMode,
        hasOpenedAlbumInSession: Boolean,
        picoPageProgress: Float,
        proExpandProgress: Float,
    ): Boolean {
        if (cameraMode == CameraFormMode.CLOSED) return false
        if (hasOpenedAlbumInSession) return true
        val pageVisible = picoPageProgress.isFinite() && picoPageProgress > ALBUM_OFFSCREEN_THRESHOLD
        val proNotExpanded = proExpandProgress.isFinite() && proExpandProgress < ALBUM_OFFSCREEN_PRO_EXPAND_THRESHOLD
        return pageVisible && proNotExpanded
    }

    /**
     * 判断内嵌相册页当前是否处于完全离屏态（需施加 `semantics { invisibleToUser() }`）。
     */
    fun isAlbumPageOffscreen(
        picoPageProgress: Float,
        proExpandProgress: Float,
    ): Boolean {
        if (!picoPageProgress.isFinite() || !proExpandProgress.isFinite()) return true
        return picoPageProgress <= ALBUM_OFFSCREEN_THRESHOLD ||
            proExpandProgress >= ALBUM_OFFSCREEN_PRO_EXPAND_THRESHOLD
    }

    /**
     * 判断半屏 Pico 相机控件当前是否处于完全离屏态（位于相册页或已全屏展开 Pro，需施加 `semantics { invisibleToUser() }`）。
     */
    fun isPicoCameraPageOffscreen(
        picoPageProgress: Float,
        proExpandProgress: Float,
    ): Boolean {
        val movedToAlbum = picoPageProgress.isFinite() && picoPageProgress >= PICO_CAMERA_OFFSCREEN_THRESHOLD
        val expandedToPro = proExpandProgress.isFinite() && proExpandProgress >= PICO_CAMERA_OFFSCREEN_THRESHOLD
        return movedToAlbum || expandedToPro
    }

    /**
     * 计算紧凑屏与常规屏下的 Pico 机身安全预算高度、取景器最小保护尺寸及 Pro 取景器安全最大高度：
     * - 常规屏（`screenHeightDp >= 720dp`，如 `412dp×915dp`）：严格维持既有 `56%` 视觉比例；
     * - 紧凑屏 / 分屏（`screenHeightDp < 720dp`，如 `360dp×640dp`）：动态提升半屏安全占比并按
     *   `顶部胶囊 + 保护取景器 + 间隙 + 底部 CNC 控制栏 + 底部导航栏` 反推最小安全高度，确保取景器与底栏零裁切、零重叠。
     */
    fun computeCompactPicoLayout(
        screenWidthDp: Float,
        screenHeightDp: Float,
        statusBarTopDp: Float,
        navBarBottomDp: Float,
        proAvailableBetweenDecksDp: Float = STANDARD_PRO_MIN_VIEWFINDER_HEIGHT_DP,
    ): CompactPicoLayoutSpec {
        val safeW = if (screenWidthDp.isFinite() && screenWidthDp >= 240f) {
            screenWidthDp
        } else {
            PicoChassisLayoutContract.FALLBACK_SCREEN_WIDTH_DP
        }
        val safeH = if (screenHeightDp.isFinite() && screenHeightDp >= 320f) {
            screenHeightDp
        } else {
            FALLBACK_SCREEN_HEIGHT_DP
        }
        val safeStatusBar = if (statusBarTopDp.isFinite() && statusBarTopDp >= 0f) {
            statusBarTopDp.coerceAtMost(safeH * 0.25f)
        } else {
            0f
        }
        val safeNavBar = if (navBarBottomDp.isFinite() && navBarBottomDp >= 0f) {
            navBarBottomDp.coerceAtMost(safeH * 0.25f)
        } else {
            0f
        }

        val isCompactHeight = safeH < COMPACT_SCREEN_HEIGHT_THRESHOLD_DP
        val picoBudgetHeightDp = if (!isCompactHeight) {
            val standardMax = (safeH * STANDARD_PICO_MAX_RATIO).coerceAtLeast(STANDARD_MIN_PICO_BUDGET_DP)
            (safeH * STANDARD_PICO_HEIGHT_RATIO).coerceIn(STANDARD_MIN_PICO_BUDGET_DP, standardMax)
        } else {
            val compactT = (
                (COMPACT_SCREEN_HEIGHT_THRESHOLD_DP - safeH) /
                    (COMPACT_SCREEN_HEIGHT_THRESHOLD_DP - ULTRA_COMPACT_SCREEN_HEIGHT_DP)
                ).coerceIn(0f, 1f)
            val dynamicRatio = STANDARD_PICO_HEIGHT_RATIO + compactT * COMPACT_PICO_RATIO_BOOST
            val ratioBudget = safeH * dynamicRatio

            // 紧凑屏最小非挤压总高度 = 紧凑顶栏(54) + 保护取景器(144) + 紧凑间隙(14) + 紧凑控台(68) + 底部缓冲(8) + 导航栏
            val compactChromeOverhead = PicoChassisLayoutContract.COMPACT_HEADER_HEIGHT_DP +
                PicoChassisLayoutContract.COMPACT_GAP_DP +
                PicoChassisLayoutContract.COMPACT_CONTROL_WELL_HEIGHT_DP +
                8f
            val minProtectedTotal = compactChromeOverhead + COMPACT_MIN_PROTECTED_VIEWFINDER_DP + safeNavBar
            val maxAllowedByRatio = safeH * COMPACT_PICO_MAX_RATIO
            val maxAllowedByTopPeek = (safeH - safeStatusBar - MIN_TOP_PEEK_BELOW_STATUS_BAR_DP)
                .coerceAtLeast(260f)
            val upperBound = minOf(maxAllowedByRatio, maxAllowedByTopPeek)
                .coerceAtLeast(260f)

            maxOf(ratioBudget, minProtectedTotal).coerceAtMost(upperBound)
        }

        val safeProBetween = if (proAvailableBetweenDecksDp.isFinite()) {
            proAvailableBetweenDecksDp
        } else {
            STANDARD_PRO_MIN_VIEWFINDER_HEIGHT_DP
        }
        val proViewfinderSafeMaxHeightDp = if (safeProBetween >= STANDARD_PRO_MIN_VIEWFINDER_HEIGHT_DP) {
            safeProBetween
        } else {
            safeProBetween.coerceAtLeast(MIN_PRO_VIEWFINDER_HEIGHT_DP)
        }

        val protectedVf = if (isCompactHeight) {
            minOf(COMPACT_MIN_PROTECTED_VIEWFINDER_DP, (safeW - PicoChassisLayoutContract.MIN_VIEWFINDER_SIDE_MARGIN_DP * 2f).coerceAtLeast(PicoChassisLayoutContract.MIN_VIEWFINDER_SIZE_DP))
        } else {
            PicoChassisLayoutContract.MIN_VIEWFINDER_SIZE_DP
        }

        return CompactPicoLayoutSpec(
            isCompactHeight = isCompactHeight,
            picoBudgetHeightDp = picoBudgetHeightDp,
            picoHeightRatio = (picoBudgetHeightDp / safeH).coerceIn(0f, 1f),
            minProtectedViewfinderSizeDp = protectedVf,
            proViewfinderSafeMaxHeightDp = proViewfinderSafeMaxHeightDp,
        )
    }

    /**
     * 评估单次 9 张上限微提示是否允许弹出或刷新（防止连续狂点导致提示闪烁与无障碍播报洪泛）。
     */
    fun evaluateSelectionLimitNotice(
        nowMs: Long,
        lastShownAtMs: Long,
        isNoticeCurrentlyVisible: Boolean,
    ): AlbumLimitNoticeDecision {
        val elapsed = if (lastShownAtMs >= 0L && nowMs >= lastShownAtMs) {
            nowMs - lastShownAtMs
        } else {
            SELECTION_LIMIT_NOTICE_COOLDOWN_MS
        }
        val canTrigger = !isNoticeCurrentlyVisible || elapsed >= SELECTION_LIMIT_NOTICE_COOLDOWN_MS
        return if (canTrigger) {
            AlbumLimitNoticeDecision(
                shouldShowOrRefresh = true,
                nextLastShownAtMs = nowMs,
                message = SELECTION_LIMIT_NOTICE_TEXT,
            )
        } else {
            AlbumLimitNoticeDecision(
                shouldShowOrRefresh = false,
                nextLastShownAtMs = lastShownAtMs,
                message = SELECTION_LIMIT_NOTICE_TEXT,
            )
        }
    }
}
