package com.lifecamera.app.ui.camera

import kotlin.math.abs
import kotlin.math.tanh

/**
 * 双形态相机下拉退场唯一合法归宿目标：
 * - [CLOSE_TO_GALLERY]：无论 Pico 或 Pro（`(Not Boring) Camera`），下拉关闭始终直达首页微水泥画廊，绝不退回 Pico 中间态；
 * - [SNAP_BACK]：位移与速度均未达关闭阈值，物理弹簧平滑回弹复位至当前活跃形态。
 */
enum class CameraDismissTarget {
    CLOSE_TO_GALLERY,
    SNAP_BACK,
}

/**
 * 双形态下拉退场关闭仲裁触发来源。
 */
enum class CameraDismissTriggerReason {
    NONE,
    DISPLACEMENT_THRESHOLD,
    FLICK_VELOCITY,
}

/**
 * 双形态无缝下拉退场物理实时快照（纯 Kotlin 不可变值对象，支持 JVM 单元测试）。
 *
 * @property clampedDragDownPx 经过有限值防御后的有效向下位移（`>= 0f`）
 * @property dampedProgress 经双曲正切阻尼映射后的连续退场进度（`0f..1f`）
 * @property dampedScale 跟随手指实时产生的微缩阻尼缩放（`1.0f -> 0.94f`）
 * @property topBounceOffsetPx 反向顶部过拉时的橡皮筋回弹保护偏移（`<= 0f`，正向拉动时恒为 `0f`）
 * @property shouldDismiss 松手时是否应干脆收起回微水泥画廊
 * @property target 松手归宿目标（关闭时恒为 [CameraDismissTarget.CLOSE_TO_GALLERY]，绝无中间态）
 * @property triggerReason 触发关闭的原因（位移阈值 / 速度甩滑 / 未触发）
 */
data class CameraInteractiveDismissSpec(
    val clampedDragDownPx: Float,
    val dampedProgress: Float,
    val dampedScale: Float,
    val topBounceOffsetPx: Float,
    val shouldDismiss: Boolean,
    val target: CameraDismissTarget,
    val triggerReason: CameraDismissTriggerReason,
)

/**
 * CameraX 硬件会话释放触发场景。
 */
enum class CameraReleaseTrigger {
    /** 前台正常下拉或拍后收起回微水泥画廊 */
    DISMISS_TO_GALLERY,

    /** 宿主进入 `ON_PAUSE` 暂停态 */
    LIFECYCLE_ON_PAUSE,

    /** 宿主进入 `ON_STOP` 后台不可见态 */
    LIFECYCLE_ON_STOP,

    /** 宿主销毁 `ON_DESTROY` */
    LIFECYCLE_ON_DESTROY,

    /** 系统低内存裁剪回调（`onTrimMemory` / `onLowMemory`） */
    LOW_MEMORY,

    /** 系统热降级保护档位（`THERMAL_GUARD`） */
    THERMAL_GUARD,
}

/**
 * CameraX 退场后延迟释放护盾策略：
 * - [DEFER_WITH_GRACE_WINDOW]：退场动画期间延迟短暂优雅缓冲窗后再释放，杜绝首帧同步 `unbindAll()` 阻塞主线程掉帧；
 * - [FORCE_IMMEDIATE]：后台态/低内存/热降级立即旁路缓冲窗瞬时释放，确保零电量与硬件资源泄漏；
 * - [CANCEL_AND_REUSE]：缓冲窗内用户快速重进相机，立即取消待释放任务并零延迟复用已绑定会话。
 */
enum class CameraReleaseStrategy {
    DEFER_WITH_GRACE_WINDOW,
    FORCE_IMMEDIATE,
    CANCEL_AND_REUSE,
}

/**
 * CameraX 延迟释放护盾决策快照（纯 Kotlin 不可变值对象，支持 JVM 单元测试）。
 *
 * @property strategy 本次生命周期决策策略
 * @property graceWindowMs 延迟释放缓冲窗时长（毫秒；强制瞬时释放或复用时为 `0L`）
 * @property shouldUnbindImmediately 是否需要立即同步调用 `unbindAll()` 释放硬件
 * @property shouldCancelPendingRelease 是否需要取消当前排队中的延迟释放任务
 * @property canReuseBoundSession 缓冲窗内重进时是否可直接复用当前活跃 CameraX 会话
 * @property scheduledAtMs 调度时间戳（单调毫秒）
 * @property deadlineMs 延迟释放截止时间戳（单调毫秒）
 */
data class CameraReleaseGraceWindowSpec(
    val strategy: CameraReleaseStrategy,
    val graceWindowMs: Long,
    val shouldUnbindImmediately: Boolean,
    val shouldCancelPendingRelease: Boolean,
    val canReuseBoundSession: Boolean,
    val scheduledAtMs: Long,
    val deadlineMs: Long,
)

/**
 * 变形态快门防误触拦截原因。
 */
enum class ShutterMorphBlockReason {
    NONE,
    CAMERA_CLOSED,
    OPEN_OR_DISMISS_IN_FLIGHT,
    MORPH_IN_PROGRESS,
    ASPECT_RATIO_SETTLING,
    DISMISS_DRAGGING,
    CAPTURE_IN_PROGRESS,
}

/**
 * 变形态快门防误触与安全发射门控结果（纯 Kotlin 不可变值对象，支持 JVM 单元测试）。
 *
 * @property canFireShutter 当前时刻是否允许安全发射快门
 * @property blockReason 被门控拦截时的具体原因（放行时为 [ShutterMorphBlockReason.NONE]）
 * @property remainingAspectSettleMs 若处于画幅切换稳定窗内，剩余需等待的稳定时长（毫秒）
 */
data class CameraShutterMorphGuardSpec(
    val canFireShutter: Boolean,
    val blockReason: ShutterMorphBlockReason,
    val remainingAspectSettleMs: Long = 0L,
)

/**
 * 相机双形态无缝退场物理与 CameraX 延迟释放零掉帧纯 Kotlin 契约（零 Android / Compose 依赖，支持 JVM 单测）：
 * 1. [computeInteractiveDismissSpec]：统一 Pico 与 Pro 下拉直接关闭回微水泥画廊的连续阻尼微缩缩放（`1.0f -> 0.94f`）、
 *    顶部回弹保护与速度/位移关闭仲裁，严守 Pro 下拉关闭唯一目标 `CLOSE_TO_GALLERY`（绝不退回 Pico 中间态），全量防御 `NaN`/`Infinity`；
 * 2. [resolveReleaseGraceWindow] / [resolveReentryDuringGraceWindow]：退场动画期间以默认 `320ms` 优雅缓冲窗延迟释放 CameraX，
 *    缓冲窗内快速重进即时取消释放并零延迟复用，`ON_PAUSE`/`ON_STOP`/低内存/热降级立即 `FORCE_IMMEDIATE` 强制瞬时释放；
 * 3. [evaluateShutterMorphGuard]：在 `Pico ↔ Pro` 变形中、展开/退场途中或画幅切换稳定窗内自动抑制半变形态快门误触。
 */
object CameraLifecycleAndDismissPhysicsContract {

    // ================= 一、双形态无缝下拉退场物理常量 =================

    /** 下拉关闭满行程时的最小微缩阻尼缩放系数（`1.0f -> 0.94f`） */
    const val MIN_DISMISS_DAMPED_SCALE: Float = 0.94f

    /** 满阻尼缩放幅度（`0.06f`） */
    const val MAX_DISMISS_SCALE_DELTA: Float = 1.0f - MIN_DISMISS_DAMPED_SCALE

    /** 下拉位移阻尼双曲正切增益 */
    const val DISMISS_RUBBER_BAND_GAIN: Float = 1.28f

    /** 顶部反向过拉橡皮筋保护最大负偏移比例（占容器高度 3.5%） */
    const val MAX_TOP_BOUNCE_RATIO: Float = 0.035f

    /** 顶部反向过拉阻尼系数 */
    const val TOP_BOUNCE_DAMPING: Float = 0.22f

    /** 慢速下拉关闭的容器高度位移比例阈值（18%） */
    const val DISMISS_DISPLACEMENT_RATIO_THRESHOLD: Float = 0.18f

    /** Pro 形态快速下甩关闭速度阈值（px/s，向下为正） */
    const val PRO_DISMISS_FLICK_VELOCITY_PX_PER_SEC: Float = 360f

    /** Pico 形态快速下甩关闭速度阈值（px/s，向下为正） */
    const val PICO_DISMISS_FLICK_VELOCITY_PX_PER_SEC: Float = 420f

    /** 明显反向上滑取消关闭的速度阈值（px/s，向上为负） */
    const val CANCEL_UPWARD_VELOCITY_PX_PER_SEC: Float = -280f

    /** 默认点击死区回退值（px） */
    const val DEFAULT_TOUCH_SLOP_PX: Float = 16f

    // ================= 二、CameraX 延迟释放护盾常量 =================

    /** 相机退场回画廊动画默认优雅延迟释放缓冲窗时长（毫秒，完整覆盖弹簧落位） */
    const val DEFAULT_RELEASE_GRACE_WINDOW_MS: Long = 320L

    /** 延迟释放缓冲窗允许的上限（毫秒，防止配置异常导致硬件长驻） */
    const val MAX_RELEASE_GRACE_WINDOW_MS: Long = 800L

    // ================= 三、变形态快门防误触门控常量 =================

    /** 相机展开进度达到该阈值后方可视为稳定可拍（避免弹出/收起半途误拍） */
    const val SHUTTER_OPEN_SETTLE_MIN_PROGRESS: Float = 0.92f

    /** Pico 稳定态上边界（`proExpandProgress <= 0.04f`） */
    const val SHUTTER_PICO_SETTLE_MAX_MORPH: Float = 0.04f

    /** Pro 稳定态下边界（`proExpandProgress >= 0.96f`） */
    const val SHUTTER_PRO_SETTLE_MIN_MORPH: Float = 0.96f

    /** 画幅比例切换后的快门稳定保护窗（毫秒），防止极速切换瞬间错画幅裁剪 */
    const val ASPECT_RATIO_SETTLE_GUARD_MS: Long = 180L

    /**
     * 统一计算 Pico 与 Pro（`(Not Boring) Camera`）下拉直接关闭回微水泥画廊的连续物理映射与松手关闭仲裁：
     * - 全量防御 `NaN` / `Infinity` / 非正容器高度；
     * - 正向下拉位移平滑映射至 `dampedProgress ∈ [0f, 1f]` 与 `dampedScale ∈ [0.94f, 1.0f]`；
     * - 负向顶部过拉触发顶部回弹保护（`topBounceOffsetPx <= 0f`，`dampedScale` 锁定 `1.0f`）；
     * - 只要满足位移阈值或速度阈值（且未明显反向折返），松手目标唯一为 [CameraDismissTarget.CLOSE_TO_GALLERY]，
     *   绝不退回 Pico 中间态。
     */
    fun computeInteractiveDismissSpec(
        dragDownPx: Float,
        velocityDownPxPerSec: Float,
        containerHeightPx: Float,
        isProMode: Boolean,
        touchSlopPx: Float = DEFAULT_TOUCH_SLOP_PX,
    ): CameraInteractiveDismissSpec {
        val safeDrag = if (dragDownPx.isFinite()) dragDownPx else 0f
        val safeVelocity = if (velocityDownPxPerSec.isFinite()) velocityDownPxPerSec else 0f
        val safeHeight = if (containerHeightPx.isFinite() && containerHeightPx > 0f) containerHeightPx else 0f
        val safeTouchSlop = if (touchSlopPx.isFinite() && touchSlopPx > 0f) touchSlopPx else DEFAULT_TOUCH_SLOP_PX

        if (safeHeight <= 0f) {
            return CameraInteractiveDismissSpec(
                clampedDragDownPx = 0f,
                dampedProgress = 0f,
                dampedScale = 1.0f,
                topBounceOffsetPx = 0f,
                shouldDismiss = false,
                target = CameraDismissTarget.SNAP_BACK,
                triggerReason = CameraDismissTriggerReason.NONE,
            )
        }

        // 顶部回弹保护：手指反向上拉（dragDownPx < 0）时仅输出轻微阻尼回弹偏移，保持 1.0f 缩放不畸变
        if (safeDrag < 0f) {
            val upwardPx = abs(safeDrag)
            val maxBouncePx = safeHeight * MAX_TOP_BOUNCE_RATIO
            val normalizedUp = (upwardPx / safeHeight).coerceAtLeast(0f)
            val bounceRatio = tanh((normalizedUp * 2.4f).toDouble()).toFloat().coerceIn(0f, 1f)
            val topBounce = -(maxBouncePx * bounceRatio * (1f - (1f - TOP_BOUNCE_DAMPING) * 0.25f))
                .coerceIn(0f, maxBouncePx)
            return CameraInteractiveDismissSpec(
                clampedDragDownPx = 0f,
                dampedProgress = 0f,
                dampedScale = 1.0f,
                topBounceOffsetPx = if (topBounce.isFinite()) topBounce else 0f,
                shouldDismiss = false,
                target = CameraDismissTarget.SNAP_BACK,
                triggerReason = CameraDismissTriggerReason.NONE,
            )
        }

        val normalizedDown = (safeDrag / safeHeight).coerceAtLeast(0f)
        val rawDamped = tanh((normalizedDown * DISMISS_RUBBER_BAND_GAIN).toDouble()).toFloat()
        val dampedProgress = if (rawDamped.isFinite()) rawDamped.coerceIn(0f, 1f) else 0f
        val dampedScale = (1.0f - MAX_DISMISS_SCALE_DELTA * dampedProgress)
            .coerceIn(MIN_DISMISS_DAMPED_SCALE, 1.0f)

        val flickThreshold = if (isProMode) {
            PRO_DISMISS_FLICK_VELOCITY_PX_PER_SEC
        } else {
            PICO_DISMISS_FLICK_VELOCITY_PX_PER_SEC
        }
        val displacementThresholdPx = safeHeight * DISMISS_DISPLACEMENT_RATIO_THRESHOLD

        val triggerReason = when {
            safeDrag <= safeTouchSlop -> CameraDismissTriggerReason.NONE
            safeVelocity >= flickThreshold -> CameraDismissTriggerReason.FLICK_VELOCITY
            safeVelocity > CANCEL_UPWARD_VELOCITY_PX_PER_SEC && safeDrag >= displacementThresholdPx ->
                CameraDismissTriggerReason.DISPLACEMENT_THRESHOLD
            else -> CameraDismissTriggerReason.NONE
        }
        val shouldDismiss = triggerReason != CameraDismissTriggerReason.NONE
        val target = if (shouldDismiss) {
            CameraDismissTarget.CLOSE_TO_GALLERY
        } else {
            CameraDismissTarget.SNAP_BACK
        }

        return CameraInteractiveDismissSpec(
            clampedDragDownPx = safeDrag,
            dampedProgress = dampedProgress,
            dampedScale = dampedScale,
            topBounceOffsetPx = 0f,
            shouldDismiss = shouldDismiss,
            target = target,
            triggerReason = triggerReason,
        )
    }

    /**
     * 解析 CameraX 硬件会话释放策略：
     * - 当触发原因为 `ON_PAUSE` / `ON_STOP` / `ON_DESTROY` / `LOW_MEMORY` / `THERMAL_GUARD`，
     *   或应用不在前台、处于低内存或热降级态时，立即返回 [CameraReleaseStrategy.FORCE_IMMEDIATE] 旁路缓冲窗瞬时释放；
     * - 当处于前台健康态执行 [CameraReleaseTrigger.DISMISS_TO_GALLERY] 退场时，
     *   返回 [CameraReleaseStrategy.DEFER_WITH_GRACE_WINDOW]（默认 `320ms`），避免退场首帧同步 `unbindAll()` 掉帧。
     */
    fun resolveReleaseGraceWindow(
        trigger: CameraReleaseTrigger,
        isAppForeground: Boolean,
        isLowMemory: Boolean,
        isThermalGuard: Boolean,
        nowMs: Long,
        graceWindowMs: Long = DEFAULT_RELEASE_GRACE_WINDOW_MS,
    ): CameraReleaseGraceWindowSpec {
        val safeNowMs = nowMs.coerceAtLeast(0L)
        val mustForceImmediate = !isAppForeground ||
            isLowMemory ||
            isThermalGuard ||
            trigger != CameraReleaseTrigger.DISMISS_TO_GALLERY

        val safeGraceMs = graceWindowMs.coerceIn(0L, MAX_RELEASE_GRACE_WINDOW_MS)
        if (mustForceImmediate || safeGraceMs <= 0L) {
            return CameraReleaseGraceWindowSpec(
                strategy = CameraReleaseStrategy.FORCE_IMMEDIATE,
                graceWindowMs = 0L,
                shouldUnbindImmediately = true,
                shouldCancelPendingRelease = true,
                canReuseBoundSession = false,
                scheduledAtMs = safeNowMs,
                deadlineMs = safeNowMs,
            )
        }

        val deadline = if (Long.MAX_VALUE - safeNowMs < safeGraceMs) {
            Long.MAX_VALUE
        } else {
            safeNowMs + safeGraceMs
        }
        return CameraReleaseGraceWindowSpec(
            strategy = CameraReleaseStrategy.DEFER_WITH_GRACE_WINDOW,
            graceWindowMs = safeGraceMs,
            shouldUnbindImmediately = false,
            shouldCancelPendingRelease = true,
            canReuseBoundSession = false,
            scheduledAtMs = safeNowMs,
            deadlineMs = deadline,
        )
    }

    /**
     * 解析用户在缓冲窗内再次呼出相机时的重入策略：
     * - 无论是否仍在缓冲窗内，均要求立即取消待释放任务；
     * - 若当前会话仍处于已绑定状态且尚未超过缓冲窗截止时间（且无时钟回拨异常导致失效），
     *   返回 [CameraReleaseStrategy.CANCEL_AND_REUSE] 并标记 `canReuseBoundSession = true` 实现零延迟复用。
     */
    fun resolveReentryDuringGraceWindow(
        pendingSpec: CameraReleaseGraceWindowSpec?,
        hasBoundSession: Boolean,
        nowMs: Long,
    ): CameraReleaseGraceWindowSpec {
        val safeNowMs = nowMs.coerceAtLeast(0L)
        val withinWindow = pendingSpec != null &&
            pendingSpec.strategy == CameraReleaseStrategy.DEFER_WITH_GRACE_WINDOW &&
            !isGraceWindowElapsed(pendingSpec, safeNowMs)
        val canReuse = hasBoundSession && (withinWindow || pendingSpec == null)
        return CameraReleaseGraceWindowSpec(
            strategy = CameraReleaseStrategy.CANCEL_AND_REUSE,
            graceWindowMs = 0L,
            shouldUnbindImmediately = false,
            shouldCancelPendingRelease = true,
            canReuseBoundSession = canReuse,
            scheduledAtMs = safeNowMs,
            deadlineMs = safeNowMs,
        )
    }

    /**
     * 判断延迟释放缓冲窗是否已到期（防御系统时钟回拨与越界）。
     */
    fun isGraceWindowElapsed(
        spec: CameraReleaseGraceWindowSpec,
        nowMs: Long,
    ): Boolean {
        if (spec.strategy == CameraReleaseStrategy.FORCE_IMMEDIATE) return true
        if (spec.strategy == CameraReleaseStrategy.CANCEL_AND_REUSE) return false
        if (spec.graceWindowMs <= 0L) return true
        val safeNowMs = nowMs.coerceAtLeast(0L)
        if (safeNowMs < spec.scheduledAtMs) return false
        return (safeNowMs - spec.scheduledAtMs) >= spec.graceWindowMs
    }

    /**
     * 评估当前时刻快门是否处于安全可发射态：
     * - 关闭态、正在捕获态、交互下拉退场拖拽态一律拦截；
     * - 展开/收起半途（`picoOpenProgress < 0.92f`）拦截；
     * - `Pico ↔ Pro` 变形动画半变形态（`proExpandProgress ∈ (0.04f, 0.96f)`）拦截；
     * - 画幅切换后 `180ms` 稳定窗内拦截，防止极速切换瞬间触发黑帧或错画幅裁剪；
     * - 全量防御 `NaN` / `Infinity` 与时钟回拨。
     */
    fun evaluateShutterMorphGuard(
        cameraMode: CameraFormMode,
        picoOpenProgress: Float,
        proExpandProgress: Float,
        isCapturing: Boolean,
        isInteractiveDismissDragging: Boolean,
        lastAspectChangeAtMs: Long,
        nowMs: Long,
        aspectSettleGuardMs: Long = ASPECT_RATIO_SETTLE_GUARD_MS,
    ): CameraShutterMorphGuardSpec {
        if (cameraMode == CameraFormMode.CLOSED) {
            return CameraShutterMorphGuardSpec(
                canFireShutter = false,
                blockReason = ShutterMorphBlockReason.CAMERA_CLOSED,
            )
        }
        if (isCapturing) {
            return CameraShutterMorphGuardSpec(
                canFireShutter = false,
                blockReason = ShutterMorphBlockReason.CAPTURE_IN_PROGRESS,
            )
        }
        if (isInteractiveDismissDragging) {
            return CameraShutterMorphGuardSpec(
                canFireShutter = false,
                blockReason = ShutterMorphBlockReason.DISMISS_DRAGGING,
            )
        }
        if (!picoOpenProgress.isFinite() || !proExpandProgress.isFinite()) {
            return CameraShutterMorphGuardSpec(
                canFireShutter = false,
                blockReason = ShutterMorphBlockReason.MORPH_IN_PROGRESS,
            )
        }

        val openP = picoOpenProgress.coerceIn(0f, 1.04f)
        if (openP < SHUTTER_OPEN_SETTLE_MIN_PROGRESS) {
            return CameraShutterMorphGuardSpec(
                canFireShutter = false,
                blockReason = ShutterMorphBlockReason.OPEN_OR_DISMISS_IN_FLIGHT,
            )
        }

        val morphP = proExpandProgress.coerceIn(0f, 1f)
        val isSettledPico = morphP <= SHUTTER_PICO_SETTLE_MAX_MORPH
        val isSettledPro = morphP >= SHUTTER_PRO_SETTLE_MIN_MORPH
        if (!isSettledPico && !isSettledPro) {
            return CameraShutterMorphGuardSpec(
                canFireShutter = false,
                blockReason = ShutterMorphBlockReason.MORPH_IN_PROGRESS,
            )
        }

        val safeGuardMs = aspectSettleGuardMs.coerceAtLeast(0L)
        if (lastAspectChangeAtMs > 0L && safeGuardMs > 0L) {
            val elapsedMs = if (nowMs >= lastAspectChangeAtMs) {
                nowMs - lastAspectChangeAtMs
            } else {
                // 时钟回拨时安全视作已稳定，绝不永久锁死快门
                safeGuardMs
            }
            if (elapsedMs < safeGuardMs) {
                return CameraShutterMorphGuardSpec(
                    canFireShutter = false,
                    blockReason = ShutterMorphBlockReason.ASPECT_RATIO_SETTLING,
                    remainingAspectSettleMs = (safeGuardMs - elapsedMs).coerceAtLeast(1L),
                )
            }
        }

        return CameraShutterMorphGuardSpec(
            canFireShutter = true,
            blockReason = ShutterMorphBlockReason.NONE,
            remainingAspectSettleMs = 0L,
        )
    }
}
