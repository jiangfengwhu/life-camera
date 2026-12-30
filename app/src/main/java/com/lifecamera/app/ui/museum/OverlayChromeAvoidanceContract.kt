package com.lifecamera.app.ui.museum

/**
 * 首页画廊顶栏与底栏在浮层（底部上滑 Pico/Pro 相机、顶部下拉暗房抽屉）展开期间的
 * 纯物理避让与平滑收隐变换结果（供 `graphicsLayer { alpha = ...; translationY = ... }` 直接驱动）：
 * - 严禁使用 `fadeIn` / `fadeOut` / `Crossfade`；
 * - [alpha] 严格钳位在 `[0f, 1f]`；
 * - [translationYPx] 严格受限于安全边界内，绝不侵入系统状态栏或引发重叠。
 */
data class OverlayChromeTransform(
    val alpha: Float,
    val translationYPx: Float,
)

/**
 * 第 53 轮首页画廊顶栏/底栏浮层避让纯 Kotlin 契约（零 Android 依赖，支持 JVM 独立单测）：
 *
 * 1. **顶栏避让系统状态栏（零时钟重叠）**：
 *    - 底部上滑呼出 Pico 相机时，画廊顶栏（「下拉打开暗房底片库」拉手 +「人生相机 / NO.01 · 35MM / 今天还没拍照哦 ✨」）
 *      的向上位移严格受限于 `safeTopClearancePx`（严格处于 `statusBarsPadding` 之下，绝不侵入系统状态栏）；
 *    - 同时随 `cameraRevealProgress ∈ [0.08f, 0.42f]` 通过平滑三次曲线由 `1f` 丝滑收隐至 `0f`。
 * 2. **底栏避让暗房抽屉底缘（零双横杠叠影）**：
 *    - 暗房抽屉从顶部下拉展开时，当 `darkroomProgress > 0.08f`（`0.08f..0.34f` 区间），
 *      通过 `graphicsLayer { alpha; translationY }` 平滑隐退首页底部「^ 上滑拍一张～」提示条与页码指示点，
 *      确保暗房抽屉底缘拖拽条纯粹干净、零双横杠叠加。
 */
object OverlayChromeAvoidanceContract {

    /** 相机上滑触发画廊顶栏开始平滑收隐的进度起点。 */
    const val CAMERA_TOP_CHROME_FADE_START: Float = 0.08f

    /** 相机上滑时画廊顶栏完全收隐的进度终点。 */
    const val CAMERA_TOP_CHROME_FADE_END: Float = 0.42f

    /** 暗房抽屉下拉触发首页底栏（页码点与上滑提示条）开始平滑收隐的进度起点。 */
    const val DARKROOM_BOTTOM_CHROME_FADE_START: Float = 0.08f

    /** 暗房抽屉下拉时首页底栏完全收隐的进度终点。 */
    const val DARKROOM_BOTTOM_CHROME_FADE_END: Float = 0.34f

    /** 相机上滑触发首页底栏平滑收隐的进度起点。 */
    const val CAMERA_BOTTOM_CHROME_FADE_START: Float = 0.08f

    /** 相机上滑时首页底栏完全收隐的进度终点。 */
    const val CAMERA_BOTTOM_CHROME_FADE_END: Float = 0.36f

    /** 顶栏收隐阶段附加的轻柔上移阻尼比例（严格不超过 `safeTopClearancePx`）。 */
    const val TOP_CHROME_FOLLOW_DAMPING: Float = 0.28f

    /**
     * 计算相机上滑进度 `cameraRevealProgress ∈ [0f, 1f]` 下画廊顶栏的安全变换：
     * - [requestedUpwardOffsetYPx] 为画廊跟随相机的原始纵向位移（通常为负值表示上移）；
     * - [safeTopClearancePx] 为顶栏初始顶边到系统状态栏底边的可用安全余量（px，非负）；
     * - 返回的 [OverlayChromeTransform.translationYPx] 严格满足 `>= -safeTopClearancePx`，
     *   保证顶栏绝不越过状态栏下沿、与系统时钟零重叠。
     */
    fun computeTopChromeAvoidance(
        cameraRevealProgress: Float,
        requestedUpwardOffsetYPx: Float,
        safeTopClearancePx: Float,
    ): OverlayChromeTransform {
        val progress = sanitizeUnitProgress(cameraRevealProgress)
        val safeClearance = if (safeTopClearancePx.isFinite()) safeTopClearancePx.coerceAtLeast(0f) else 0f
        val safeRequestedY = if (requestedUpwardOffsetYPx.isFinite()) requestedUpwardOffsetYPx else 0f

        val alpha = when {
            progress <= CAMERA_TOP_CHROME_FADE_START -> 1f
            progress >= CAMERA_TOP_CHROME_FADE_END -> 0f
            else -> 1f - smoothstep(CAMERA_TOP_CHROME_FADE_START, CAMERA_TOP_CHROME_FADE_END, progress)
        }.coerceIn(0f, 1f)

        val clampedTranslationY = if (safeRequestedY < 0f) {
            (safeRequestedY * TOP_CHROME_FOLLOW_DAMPING).coerceIn(-safeClearance, 0f)
        } else {
            safeRequestedY.coerceAtLeast(0f)
        }

        return OverlayChromeTransform(
            alpha = alpha,
            translationYPx = clampedTranslationY,
        )
    }

    /**
     * 计算暗房抽屉下拉进度 `darkroomProgress` 与相机上滑进度 `cameraRevealProgress` 下，
     * 首页底部页码指示点与「^ 上滑拍一张～」手势提示条的平滑收隐变换：
     * - `darkroomProgress <= 0.08f` 且 `cameraRevealProgress <= 0.08f` 时恒定完全显现（`alpha = 1f`）；
     * - `darkroomProgress > 0.08f` 时在 `0.08f..0.34f` 区间平滑收隐至 `0f`，彻底杜绝暗房底缘双横杠叠影；
     * - `cameraRevealProgress > 0.08f` 时同步在 `0.08f..0.36f` 区间平滑退让。
     */
    fun computeBottomChromeAvoidance(
        darkroomProgress: Float,
        cameraRevealProgress: Float = 0f,
        maxRetreatShiftPx: Float = 0f,
    ): OverlayChromeTransform {
        val safeDarkroom = sanitizeUnitProgress(darkroomProgress)
        val safeCamera = sanitizeUnitProgress(cameraRevealProgress)
        val safeShift = if (maxRetreatShiftPx.isFinite()) maxRetreatShiftPx.coerceAtLeast(0f) else 0f

        val darkroomAlpha = when {
            safeDarkroom <= DARKROOM_BOTTOM_CHROME_FADE_START -> 1f
            safeDarkroom >= DARKROOM_BOTTOM_CHROME_FADE_END -> 0f
            else -> 1f - smoothstep(
                DARKROOM_BOTTOM_CHROME_FADE_START,
                DARKROOM_BOTTOM_CHROME_FADE_END,
                safeDarkroom,
            )
        }
        val cameraAlpha = when {
            safeCamera <= CAMERA_BOTTOM_CHROME_FADE_START -> 1f
            safeCamera >= CAMERA_BOTTOM_CHROME_FADE_END -> 0f
            else -> 1f - smoothstep(
                CAMERA_BOTTOM_CHROME_FADE_START,
                CAMERA_BOTTOM_CHROME_FADE_END,
                safeCamera,
            )
        }
        val combinedAlpha = (darkroomAlpha * cameraAlpha).coerceIn(0f, 1f)
        val retreatTranslationY = (1f - darkroomAlpha) * safeShift

        return OverlayChromeTransform(
            alpha = combinedAlpha,
            translationYPx = retreatTranslationY,
        )
    }

    private fun sanitizeUnitProgress(value: Float): Float =
        if (value.isFinite()) value.coerceIn(0f, 1f) else 0f

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val span = (edge1 - edge0).coerceAtLeast(0.0001f)
        val t = ((x - edge0) / span).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
