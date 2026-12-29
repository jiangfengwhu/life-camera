package com.lifecamera.app.ui.layout

/**
 * 全应用 Edge-to-Edge 四边安全区几何（单位 dp，均为非负有限值）。
 */
data class SafeAreaInsetsDp(
    val topDp: Float,
    val bottomDp: Float,
    val startDp: Float,
    val endDp: Float,
)

/**
 * 系统底部导航栏形态分类：
 * - [NONE]：无底栏或隐藏底栏（`<= 2dp`）；
 * - [GESTURE_BAR]：全面屏手势小白条（`(2dp, 34dp]`，主流 16–24dp）；
 * - [THREE_BUTTON]：经典三键导航栏（`> 34dp`，主流 48dp）。
 */
enum class NavigationBarMode {
    NONE,
    GESTURE_BAR,
    THREE_BUTTON,
}

/**
 * 系统状态栏与导航栏外观契约：
 * - [useLightStatusBarIcons]：`true` 表示锁定浅色状态栏图标（适配纯黑 `#010102` 星空画廊，免疫系统浅色模式）；
 * - [useLightNavigationBarIcons]：`true` 表示锁定浅色导航栏图标（适配深邃底色，杜绝黑底黑字）；
 * - [isNavigationBarContrastEnforced]：`false` 表示禁止系统在三键导航栏强加半透明白/灰底条。
 */
data class SystemBarAppearance(
    val useLightStatusBarIcons: Boolean,
    val useLightNavigationBarIcons: Boolean,
    val isNavigationBarContrastEnforced: Boolean,
)

/**
 * Android 15/16 全应用 Edge-to-Edge `WindowInsets`、挖孔屏（DisplayCutout）、三键/手势导航栏与键盘合并安全区契约
 * （纯 Kotlin 无 Android Framework 依赖，支持 JVM 单元测试全覆盖）：
 * 1. 顶部安全区严格取 `max(statusBarTopDp, displayCutoutTopDp)` 再叠加合法呼吸余量，彻底避让居中挖孔、药丸灵动岛与左上打孔；
 * 2. 底部安全区严格取 `max(navigationBarBottomDp, imeBottomDp)` 再叠加合法呼吸余量，兼顾 48dp 三键导航栏零遮挡与键盘弹出防双倍叠加留白；
 * 3. 左右安全区兼容横屏/侧边打孔与曲面屏；
 * 4. 所有入参对负数、`NaN`、`Infinity` 自动安全归零并钳位至合理上限；
 * 5. 纯黑画廊默认强制锁定浅色系统栏图标并关闭导航栏对比度遮罩，完全免疫系统浅色/深色主题切换。
 */
object EdgeToEdgeInsetsContract {
    const val NONE_NAV_BAR_MAX_DP: Float = 2f
    const val GESTURE_BAR_MAX_DP: Float = 34f
    const val MAX_TOP_INSET_DP: Float = 160f
    const val MAX_BOTTOM_INSET_DP: Float = 640f
    const val MAX_HORIZONTAL_INSET_DP: Float = 180f

    /** 根据底部导航栏高度（dp）判定当前系统导航模式。 */
    fun classifyNavigationBarMode(bottomInsetDp: Float): NavigationBarMode {
        val safeBottom = sanitizeNonNegative(bottomInsetDp)
        return when {
            safeBottom <= NONE_NAV_BAR_MAX_DP -> NavigationBarMode.NONE
            safeBottom <= GESTURE_BAR_MAX_DP -> NavigationBarMode.GESTURE_BAR
            else -> NavigationBarMode.THREE_BUTTON
        }
    }

    /**
     * 计算顶部安全区高度（dp）：取 `max(statusBarTopDp, displayCutoutTopDp)` 并叠加合法 `extraClearanceDp`。
     */
    fun computeSafeTopInsetDp(
        statusBarTopDp: Float,
        displayCutoutTopDp: Float,
        extraClearanceDp: Float = 0f,
    ): Float {
        val safeStatus = sanitizeNonNegative(statusBarTopDp)
        val safeCutout = sanitizeNonNegative(displayCutoutTopDp)
        val safeExtra = sanitizeNonNegative(extraClearanceDp)
        return (maxOf(safeStatus, safeCutout) + safeExtra).coerceIn(0f, MAX_TOP_INSET_DP)
    }

    /**
     * 计算底部安全区高度（dp）：精确取 `max(navigationBarBottomDp, imeBottomDp)` 并叠加合法 `extraClearanceDp`，
     * 杜绝输入法键盘弹出时与三键/手势导航栏产生双倍叠加留白。
     */
    fun computeSafeBottomInsetDp(
        navigationBarBottomDp: Float,
        imeBottomDp: Float = 0f,
        extraClearanceDp: Float = 0f,
    ): Float {
        val safeNavBar = sanitizeNonNegative(navigationBarBottomDp)
        val safeIme = sanitizeNonNegative(imeBottomDp)
        val safeExtra = sanitizeNonNegative(extraClearanceDp)
        return (maxOf(safeNavBar, safeIme) + safeExtra).coerceIn(0f, MAX_BOTTOM_INSET_DP)
    }

    /**
     * 计算左右安全内边距（dp）：在侧边挖孔/曲面安全区基础上保留基础呼吸边距，返回 `Pair(startDp, endDp)`。
     */
    fun computeSafeHorizontalInsetsDp(
        cutoutStartDp: Float,
        cutoutEndDp: Float,
        basePaddingDp: Float,
    ): Pair<Float, Float> {
        val safeStartCutout = sanitizeNonNegative(cutoutStartDp)
        val safeEndCutout = sanitizeNonNegative(cutoutEndDp)
        val safeBase = sanitizeNonNegative(basePaddingDp)
        val start = (safeStartCutout + safeBase).coerceIn(0f, MAX_HORIZONTAL_INSET_DP)
        val end = (safeEndCutout + safeBase).coerceIn(0f, MAX_HORIZONTAL_INSET_DP)
        return start to end
    }

    /**
     * 组合计算四边完整安全区几何 [SafeAreaInsetsDp]。
     */
    fun computeSafeAreaInsetsDp(
        statusBarTopDp: Float,
        displayCutoutTopDp: Float,
        navigationBarBottomDp: Float,
        imeBottomDp: Float = 0f,
        cutoutStartDp: Float = 0f,
        cutoutEndDp: Float = 0f,
        extraTopClearanceDp: Float = 0f,
        extraBottomClearanceDp: Float = 0f,
        baseHorizontalPaddingDp: Float = 0f,
    ): SafeAreaInsetsDp {
        val top = computeSafeTopInsetDp(
            statusBarTopDp = statusBarTopDp,
            displayCutoutTopDp = displayCutoutTopDp,
            extraClearanceDp = extraTopClearanceDp,
        )
        val bottom = computeSafeBottomInsetDp(
            navigationBarBottomDp = navigationBarBottomDp,
            imeBottomDp = imeBottomDp,
            extraClearanceDp = extraBottomClearanceDp,
        )
        val (start, end) = computeSafeHorizontalInsetsDp(
            cutoutStartDp = cutoutStartDp,
            cutoutEndDp = cutoutEndDp,
            basePaddingDp = baseHorizontalPaddingDp,
        )
        return SafeAreaInsetsDp(
            topDp = top,
            bottomDp = bottom,
            startDp = start,
            endDp = end,
        )
    }

    /**
     * 解析系统栏外观契约：
     * - 深色画廊表面（默认 `isDarkGallerySurface = true`）严格锁定 `useLightStatusBarIcons = true`、
     *   `useLightNavigationBarIcons = true`、`isNavigationBarContrastEnforced = false`，彻底免疫系统浅色模式。
     */
    fun resolveSystemBarAppearance(isDarkGallerySurface: Boolean = true): SystemBarAppearance {
        return SystemBarAppearance(
            useLightStatusBarIcons = isDarkGallerySurface,
            useLightNavigationBarIcons = isDarkGallerySurface,
            isNavigationBarContrastEnforced = false,
        )
    }

    private fun sanitizeNonNegative(value: Float): Float {
        if (!value.isFinite() || value <= 0f) return 0f
        return value
    }
}
