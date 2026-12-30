package com.lifecamera.app.ui.camera

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * 双摄运行视图形态三态枚举（用于 `SINGLE` ↔ `PIP` ↔ `SPLIT` 无缝切换稳定窗仲裁）：
 * - [SINGLE]：单摄模式；
 * - [PIP]：双摄悬浮光学玻璃画中画模式（圆形 / 超椭圆方窗 / 胶囊）；
 * - [SPLIT]：双摄 50/50 CNC 隔断分屏模式（上下 / 左右）。
 */
enum class DualViewMode {
    SINGLE,
    PIP,
    SPLIT,
}

/**
 * 双摄模式切换与非并发机型两段式顺序拍录状态机阶段枚举：
 * - [IDLE]：空闲可拍；
 * - [MODE_STABILIZING]：`SINGLE` ↔ `PIP` ↔ `SPLIT` 切换后的 `200ms` 快门防误触稳定窗；
 * - [STAGE_ONE_PRIMARY]：非并发双摄两段式顺序拍录第一段（捕获主摄画面）；
 * - [STAGE_TWO_SWITCHING_SECONDARY]：非并发双摄两段式顺序拍录第二段（切换并捕获副摄画面）；
 * - [COMPOSITING]：主副画面离线合成阶段；
 * - [FALLBACK_SINGLE_RECOVERY]：第二段超时（`4500ms`）或副摄异常后安全回退单摄成片自愈态；
 * - [ABORTED_CLEAN_RESET]：`ON_PAUSE`/退场关闭相机或第一段超时后的立即中止与干净复位态。
 */
enum class DualCaptureHandoffPhase {
    IDLE,
    MODE_STABILIZING,
    STAGE_ONE_PRIMARY,
    STAGE_TWO_SWITCHING_SECONDARY,
    COMPOSITING,
    FALLBACK_SINGLE_RECOVERY,
    ABORTED_CLEAN_RESET,
}

/**
 * 双摄模式切换与两段式顺序拍录不可变状态快照（纯 Kotlin，JVM 可单测）。
 */
data class DualCaptureHandoffState(
    val mode: DualViewMode = DualViewMode.SINGLE,
    val phase: DualCaptureHandoffPhase = DualCaptureHandoffPhase.IDLE,
    val modeSwitchedAtMs: Long = 0L,
    val stageStartedAtMs: Long = 0L,
    val supportsHardwareConcurrent: Boolean = false,
    val primaryFrameReady: Boolean = false,
    val secondaryFrameReady: Boolean = false,
    val generation: Int = 0,
)

/**
 * 双摄模式切换与两段式顺序拍录状态机事件集合。
 */
sealed interface DualCaptureHandoffEvent {
    /** 切换双摄形态（`SINGLE` ↔ `PIP` ↔ `SPLIT`），立即开启 `200ms` 快门稳定窗并中止未完成两段式任务。 */
    data class ModeSwitched(
        val targetMode: DualViewMode,
        val nowMs: Long,
    ) : DualCaptureHandoffEvent

    /** 用户按下快门请求拍录。 */
    data class RequestShutter(
        val nowMs: Long,
        val supportsHardwareConcurrent: Boolean,
    ) : DualCaptureHandoffEvent

    /** 非并发两段式第一段（主摄）捕获结束。 */
    data class PrimaryStageCompleted(
        val nowMs: Long,
        val primarySucceeded: Boolean,
    ) : DualCaptureHandoffEvent

    /** 非并发两段式第二段（副摄）捕获结束。 */
    data class SecondaryStageCompleted(
        val nowMs: Long,
        val secondarySucceeded: Boolean,
    ) : DualCaptureHandoffEvent

    /** 主副成片合成完成。 */
    data class CompositeCompleted(
        val nowMs: Long,
    ) : DualCaptureHandoffEvent

    /** 定时看门狗心跳推进（用于驱动 `200ms` 稳定窗释放与单段 `4500ms` 超时自愈）。 */
    data class Tick(
        val nowMs: Long,
    ) : DualCaptureHandoffEvent

    /** 生命周期 `ON_PAUSE` / `ON_STOP` 或相机关闭退场，强制立即中止未完成两段式切换并安全归位。 */
    data class LifecyclePauseOrExit(
        val nowMs: Long,
    ) : DualCaptureHandoffEvent

    /** 显式复位至空闲态。 */
    data class ResetToIdle(
        val nowMs: Long,
    ) : DualCaptureHandoffEvent
}

/**
 * 双摄切换与两段式拍录状态机单步仲裁结果（纯 Kotlin 不可变输出）。
 */
data class DualCaptureHandoffDecision(
    val state: DualCaptureHandoffState,
    val canFireShutter: Boolean,
    val remainingStabilizeWindowMs: Long,
    val remainingStageTimeoutMs: Long,
    val shouldFallbackToSinglePhoto: Boolean,
    val shouldAbortAndCleanupTempBuffers: Boolean,
    val shouldReleaseShutterLock: Boolean,
    val isTwoStageInProgress: Boolean,
)

/**
 * PiP 悬浮镜框安全磁吸与禁区避让目标规格（纯 Kotlin 不可变快照，坐标原点为容器左上角，单位：px）：
 * - [targetCorner] / [targetAnchor]：仲裁后的四角磁吸象限；
 * - [targetX] / [targetY]：PiP 镜框左上角最终停靠坐标（严格满足避开顶部 HUD/挖孔与底部控制禁区）；
 * - [pipWidthPx] / [pipHeightPx]：经安全钳位后的 PiP 物理尺寸；
 * - [safeBounds]：有效安全拖拽与停靠包络；
 * - [effectiveTopExclusionPx] / [effectiveBottomExclusionPx] / [effectiveSideMarginPx]：生效后的禁区与侧边距；
 * - [normalizedX] / [normalizedY]：目标四角归一化坐标（`0f` 或 `1f`）；
 * - [isWithinSafeViewport]：是否严格位于合法容器视区内；
 * - [didAvoidTopHudZone] / [didAvoidBottomControlZone]：是否满足顶部 HUD/挖孔与底部控制区零遮挡；
 * - [clampedVelocityXPxPerSec] / [clampedVelocityYPxPerSec]：钳位后的安全甩动速度（可直接透传给弹簧 `initialVelocity`）。
 */
data class DualPipMagneticSnapSpec(
    val targetCorner: PipCorner,
    val targetAnchor: PipAnchor,
    val targetX: Float,
    val targetY: Float,
    val pipWidthPx: Float,
    val pipHeightPx: Float,
    val safeBounds: PipBounds,
    val effectiveTopExclusionPx: Float,
    val effectiveBottomExclusionPx: Float,
    val effectiveSideMarginPx: Float,
    val normalizedX: Float,
    val normalizedY: Float,
    val isWithinSafeViewport: Boolean,
    val didAvoidTopHudZone: Boolean,
    val didAvoidBottomControlZone: Boolean,
    val clampedVelocityXPxPerSec: Float,
    val clampedVelocityYPxPerSec: Float,
)

/**
 * 双摄预览↔成片几何一致校验规格（纯 Kotlin 不可变归一化布局快照）：
 * - 统一表达 PiP 归一化相对矩形（`[0f..1f]`）、圆角比例与 50/50 分屏双窗/中缝隔断条归一化几何；
 * - 无论实时取景器分辨率（如 `360x480` / `1080x1440`）还是 `DualPhotoCompositor` 高清成片分辨率（如 `2048px` / `3000x4000`），
 *   相同画幅下输出的归一化几何严格一致，确保所见即所得零偏移。
 */
data class DualCompositeAspectAlignmentSpec(
    val shape: DualLayoutShape,
    val corner: PipCorner,
    val isSplit: Boolean,
    val containerAspectRatio: Float,
    val pipNormalizedRect: NormalizedRect?,
    val pipCornerRadiusFraction: Float,
    val splitPrimaryNormalizedRect: NormalizedRect?,
    val splitSecondaryNormalizedRect: NormalizedRect?,
    val splitDividerNormalizedThickness: Float,
    val splitDividerNormalizedRect: NormalizedRect?,
    val safeSideRatio: Float,
    val safeTopRatio: Float,
    val safeBottomRatio: Float,
    val isGeometryAligned: Boolean,
)

/**
 * **双摄 PiP / 50-50 分屏无缝切换、磁吸防遮挡与两段式拍录超时自愈契约**（纯 Kotlin，零 Android / Compose 运行时依赖）。
 *
 * 三大核心能力：
 * 1. **PiP 悬浮镜框安全磁吸与禁区避让（[computeSafePipSnapTarget]）**：
 *    - 结合容器尺寸、PiP 尺寸、拖拽位置、甩动速度与顶部 HUD/系统挖孔禁区、底部快门控制禁区，计算四角磁吸目标坐标；
 *    - 保证 PiP 100% 停靠安全视区内，绝不遮挡顶部滤镜滚轮/画幅按钮/系统挖孔或底部快门/闪光灯控制区；
 *    - 全量防御 `NaN` / `Infinity` / 零或负尺寸 / 极端超大禁区。
 * 2. **双摄模式切换与两段式顺序拍录超时自愈（[evaluateDualCaptureHandoff]）**：
 *    - 统一管理 `SINGLE` ↔ `PIP` ↔ `SPLIT` 切换 `200ms` 快门防误触稳定窗；
 *    - 建立不支持硬件并发双摄（`FEATURE_CAMERA_CONCURRENT` 不可用）机型的两段式顺序拍录单段 `4500ms` 超时自愈状态机
 *      （第一段超时干净复位，第二段超时安全回退单摄成片，绝不卡死快门）；
 *    - 保证 `ON_PAUSE` / 退场关闭相机立即中止未完成两段式切换并触发临时缓冲清理与干净复位。
 * 3. **双摄预览↔成片几何一致校验（[computeAlignedDualLayout] / [measurePreviewToCompositeDrift]）**：
 *    - 统一 PiP 相对宽高/四角归一化坐标与 50/50 分屏隔断条比例，确保实时预览与 `DualPhotoCompositor` 离线成片像素级所见即所得。
 */
object DualCameraSeamlessHandoffAndCompositeContract {

    /** `SINGLE` ↔ `PIP` ↔ `SPLIT` 切换后的快门防误触稳定窗（毫秒）。 */
    const val MODE_SWITCH_STABILIZE_WINDOW_MS: Long = 200L

    /** 非并发双摄两段式顺序拍录单段最大等待超时（毫秒，到期自动触发超时自愈，绝不卡死快门）。 */
    const val TWO_STAGE_SEGMENT_TIMEOUT_MS: Long = 4500L

    /** PiP 甩动速度预测默认前瞻时间（秒）。 */
    const val DEFAULT_SNAP_PROJECTION_SECONDS: Float = DualPipPhysicsContract.DEFAULT_PROJECTION_SECONDS

    /** PiP 甩动速度安全钳位上限（px/s）。 */
    const val MAX_SNAP_VELOCITY_PX_PER_SEC: Float = DualPipPhysicsContract.MAX_VELOCITY_PX_PER_SEC

    /** 成片与预览统一 PiP 安全边距归一化比例（与 `DualPhotoCompositorContract` 保持 100% 同源）。 */
    const val DEFAULT_COMPOSITE_SAFE_SIDE_RATIO: Float = 0.045f
    const val DEFAULT_COMPOSITE_SAFE_TOP_RATIO: Float = 0.055f
    const val DEFAULT_COMPOSITE_SAFE_BOTTOM_RATIO: Float = 0.065f

    /** 预览↔成片允许的最大归一化几何漂移红线（严格 `<= 0.005f`，即千分之五以内）。 */
    const val MAX_ALLOWED_NORMALIZED_DRIFT: Float = 0.005f

    /** 非法容器尺寸兜底默认参考画幅（3:4）。 */
    const val FALLBACK_CONTAINER_WIDTH_PX: Float = 1080f
    const val FALLBACK_CONTAINER_HEIGHT_PX: Float = 1440f

    /**
     * 将现有双摄开关与布局形态映射为 [DualViewMode]（`SINGLE` / `PIP` / `SPLIT`）。
     */
    fun resolveDualViewMode(
        dualCameraEnabled: Boolean,
        layoutShape: DualLayoutShape,
    ): DualViewMode = when {
        !dualCameraEnabled -> DualViewMode.SINGLE
        layoutShape.isSplit -> DualViewMode.SPLIT
        else -> DualViewMode.PIP
    }

    /**
     * 轻量判定当前是否已越过 `SINGLE ↔ PIP ↔ SPLIT` 切换后的 `200ms` 快门防误触稳定窗。
     */
    fun canFireShutterAfterModeSwitch(
        modeSwitchedAtMs: Long,
        nowMs: Long,
        stabilizeWindowMs: Long = MODE_SWITCH_STABILIZE_WINDOW_MS,
    ): Boolean {
        if (modeSwitchedAtMs <= 0L) return true
        val window = stabilizeWindowMs.coerceAtLeast(0L)
        val elapsed = (nowMs - modeSwitchedAtMs).coerceAtLeast(0L)
        return elapsed >= window
    }

    /**
     * 计算 PiP 悬浮镜框安全磁吸与禁区避让目标规格：
     * - 顶部生效禁区取 `max(topHudExclusionPx, displayCutoutTopPx)`，保证绝不遮挡顶部滤镜滚轮、画幅按钮或系统挖孔；
     * - 底部生效禁区严格保护快门/闪光灯/形态条控制区；
     * - 结合拖拽当前位置与甩动速度外推仲裁四角磁吸目标；
     * - 全量防御 `NaN` / `Infinity` / 零或负容器/镜框尺寸。
     */
    fun computeSafePipSnapTarget(
        containerWidthPx: Float,
        containerHeightPx: Float,
        pipWidthPx: Float,
        pipHeightPx: Float,
        currentXPx: Float,
        currentYPx: Float,
        velocityXPxPerSec: Float,
        velocityYPxPerSec: Float,
        topHudExclusionPx: Float,
        bottomControlExclusionPx: Float,
        sideMarginPx: Float = 0f,
        displayCutoutTopPx: Float = 0f,
        projectionSeconds: Float = DEFAULT_SNAP_PROJECTION_SECONDS,
    ): DualPipMagneticSnapSpec {
        val safeW = sanitizePositiveOrZero(containerWidthPx)
        val safeH = sanitizePositiveOrZero(containerHeightPx)
        val clampedVx = sanitizeVelocity(velocityXPxPerSec)
        val clampedVy = sanitizeVelocity(velocityYPxPerSec)

        if (safeW <= 0f || safeH <= 0f) {
            val zeroBounds = PipBounds(minX = 0f, maxX = 0f, minY = 0f, maxY = 0f)
            return DualPipMagneticSnapSpec(
                targetCorner = PipCorner.TOP_END,
                targetAnchor = PipAnchor.TOP_END,
                targetX = 0f,
                targetY = 0f,
                pipWidthPx = 0f,
                pipHeightPx = 0f,
                safeBounds = zeroBounds,
                effectiveTopExclusionPx = 0f,
                effectiveBottomExclusionPx = 0f,
                effectiveSideMarginPx = 0f,
                normalizedX = PipCorner.TOP_END.normalizedX,
                normalizedY = PipCorner.TOP_END.normalizedY,
                isWithinSafeViewport = false,
                didAvoidTopHudZone = true,
                didAvoidBottomControlZone = true,
                clampedVelocityXPxPerSec = clampedVx,
                clampedVelocityYPxPerSec = clampedVy,
            )
        }

        val effectivePipW = sanitizePositiveOrZero(pipWidthPx).coerceAtMost(safeW)
        val effectivePipH = sanitizePositiveOrZero(pipHeightPx).coerceAtMost(safeH)
        val reqTop = max(
            sanitizePositiveOrZero(topHudExclusionPx),
            sanitizePositiveOrZero(displayCutoutTopPx),
        )
        val reqBottom = sanitizePositiveOrZero(bottomControlExclusionPx)
        val reqSide = sanitizePositiveOrZero(sideMarginPx)

        val safeBounds = DualPipPhysicsContract.computePipBounds(
            containerWidthPx = safeW,
            containerHeightPx = safeH,
            pipWidthPx = effectivePipW,
            pipHeightPx = effectivePipH,
            safeStartPx = reqSide,
            safeEndPx = reqSide,
            safeTopPx = reqTop,
            safeBottomPx = reqBottom,
        )

        val safeProjection = if (projectionSeconds.isFinite()) {
            projectionSeconds.coerceIn(0f, 1.0f)
        } else {
            DEFAULT_SNAP_PROJECTION_SECONDS
        }

        val targetCorner = DualPipPhysicsContract.predictSnapCorner(
            currentX = currentXPx,
            currentY = currentYPx,
            velocityXPxPerSec = clampedVx,
            velocityYPxPerSec = clampedVy,
            bounds = safeBounds,
            projectionSeconds = safeProjection,
        )
        val (targetX, targetY) = DualPipPhysicsContract.computeCornerPosition(
            corner = targetCorner,
            bounds = safeBounds,
        )

        val effectiveTopExclusion = safeBounds.minY
        val effectiveBottomExclusion = (safeH - effectivePipH - safeBounds.maxY).coerceAtLeast(0f)
        val effectiveSideMargin = safeBounds.minX

        val eps = 0.01f
        val isWithinViewport = targetX >= -eps &&
            targetY >= -eps &&
            targetX + effectivePipW <= safeW + eps &&
            targetY + effectivePipH <= safeH + eps
        val didAvoidTop = targetY + eps >= effectiveTopExclusion
        val didAvoidBottom = targetY + effectivePipH <= safeH - effectiveBottomExclusion + eps

        return DualPipMagneticSnapSpec(
            targetCorner = targetCorner,
            targetAnchor = targetCorner.toPipAnchor(),
            targetX = targetX,
            targetY = targetY,
            pipWidthPx = effectivePipW,
            pipHeightPx = effectivePipH,
            safeBounds = safeBounds,
            effectiveTopExclusionPx = effectiveTopExclusion,
            effectiveBottomExclusionPx = effectiveBottomExclusion,
            effectiveSideMarginPx = effectiveSideMargin,
            normalizedX = targetCorner.normalizedX,
            normalizedY = targetCorner.normalizedY,
            isWithinSafeViewport = isWithinViewport,
            didAvoidTopHudZone = didAvoidTop,
            didAvoidBottomControlZone = didAvoidBottom,
            clampedVelocityXPxPerSec = clampedVx,
            clampedVelocityYPxPerSec = clampedVy,
        )
    }

    /**
     * 双摄模式切换（`SINGLE` ↔ `PIP` ↔ `SPLIT`）与非并发双摄两段式顺序拍录超时自愈纯函数状态机。
     */
    fun evaluateDualCaptureHandoff(
        state: DualCaptureHandoffState,
        event: DualCaptureHandoffEvent,
        stabilizeWindowMs: Long = MODE_SWITCH_STABILIZE_WINDOW_MS,
        stageTimeoutMs: Long = TWO_STAGE_SEGMENT_TIMEOUT_MS,
    ): DualCaptureHandoffDecision {
        val safeStabilizeMs = stabilizeWindowMs.coerceAtLeast(0L)
        val safeTimeoutMs = stageTimeoutMs.coerceAtLeast(1L)

        return when (event) {
            is DualCaptureHandoffEvent.ModeSwitched -> {
                val now = event.nowMs.coerceAtLeast(0L)
                val wasTwoStageActive = isTwoStagePhase(state.phase)
                if (event.targetMode == state.mode && state.phase == DualCaptureHandoffPhase.IDLE) {
                    DualCaptureHandoffDecision(
                        state = state,
                        canFireShutter = true,
                        remainingStabilizeWindowMs = 0L,
                        remainingStageTimeoutMs = 0L,
                        shouldFallbackToSinglePhoto = false,
                        shouldAbortAndCleanupTempBuffers = false,
                        shouldReleaseShutterLock = false,
                        isTwoStageInProgress = false,
                    )
                } else {
                    val nextPhase = if (safeStabilizeMs > 0L) {
                        DualCaptureHandoffPhase.MODE_STABILIZING
                    } else {
                        DualCaptureHandoffPhase.IDLE
                    }
                    val nextState = state.copy(
                        mode = event.targetMode,
                        phase = nextPhase,
                        modeSwitchedAtMs = now,
                        stageStartedAtMs = 0L,
                        primaryFrameReady = false,
                        secondaryFrameReady = false,
                        generation = state.generation + 1,
                    )
                    DualCaptureHandoffDecision(
                        state = nextState,
                        canFireShutter = nextPhase == DualCaptureHandoffPhase.IDLE,
                        remainingStabilizeWindowMs = safeStabilizeMs,
                        remainingStageTimeoutMs = 0L,
                        shouldFallbackToSinglePhoto = false,
                        shouldAbortAndCleanupTempBuffers = wasTwoStageActive,
                        shouldReleaseShutterLock = wasTwoStageActive,
                        isTwoStageInProgress = false,
                    )
                }
            }

            is DualCaptureHandoffEvent.RequestShutter -> {
                val now = event.nowMs.coerceAtLeast(0L)
                // 1. 检查模式切换 200ms 防误触稳定窗
                if (state.phase == DualCaptureHandoffPhase.MODE_STABILIZING) {
                    val elapsed = (now - state.modeSwitchedAtMs).coerceAtLeast(0L)
                    if (elapsed < safeStabilizeMs) {
                        return DualCaptureHandoffDecision(
                            state = state,
                            canFireShutter = false,
                            remainingStabilizeWindowMs = safeStabilizeMs - elapsed,
                            remainingStageTimeoutMs = 0L,
                            shouldFallbackToSinglePhoto = false,
                            shouldAbortAndCleanupTempBuffers = false,
                            shouldReleaseShutterLock = false,
                            isTwoStageInProgress = false,
                        )
                    }
                }

                // 2. 若正在进行两段式拍录，先判定是否已触发 4500ms 超时自愈；未超时则防重入拦截
                if (isTwoStagePhase(state.phase)) {
                    val tickDecision = evaluateDualCaptureHandoff(
                        state = state,
                        event = DualCaptureHandoffEvent.Tick(now),
                        stabilizeWindowMs = safeStabilizeMs,
                        stageTimeoutMs = safeTimeoutMs,
                    )
                    if (isTwoStagePhase(tickDecision.state.phase)) {
                        return tickDecision.copy(canFireShutter = false)
                    }
                    return tickDecision
                }

                // 3. 单摄或真硬件并发双摄：允许立即直拍，无需进入两段式顺序状态机
                if (state.mode == DualViewMode.SINGLE || event.supportsHardwareConcurrent) {
                    val readyState = state.copy(
                        phase = DualCaptureHandoffPhase.IDLE,
                        supportsHardwareConcurrent = event.supportsHardwareConcurrent,
                        primaryFrameReady = false,
                        secondaryFrameReady = false,
                    )
                    return DualCaptureHandoffDecision(
                        state = readyState,
                        canFireShutter = true,
                        remainingStabilizeWindowMs = 0L,
                        remainingStageTimeoutMs = 0L,
                        shouldFallbackToSinglePhoto = false,
                        shouldAbortAndCleanupTempBuffers = false,
                        shouldReleaseShutterLock = false,
                        isTwoStageInProgress = false,
                    )
                }

                // 4. 非并发双摄机型（PIP / SPLIT）：启动两段式顺序拍录第一段（主摄）
                val stageOneState = state.copy(
                    phase = DualCaptureHandoffPhase.STAGE_ONE_PRIMARY,
                    stageStartedAtMs = now,
                    supportsHardwareConcurrent = false,
                    primaryFrameReady = false,
                    secondaryFrameReady = false,
                    generation = state.generation + 1,
                )
                DualCaptureHandoffDecision(
                    state = stageOneState,
                    canFireShutter = true,
                    remainingStabilizeWindowMs = 0L,
                    remainingStageTimeoutMs = safeTimeoutMs,
                    shouldFallbackToSinglePhoto = false,
                    shouldAbortAndCleanupTempBuffers = false,
                    shouldReleaseShutterLock = false,
                    isTwoStageInProgress = true,
                )
            }

            is DualCaptureHandoffEvent.PrimaryStageCompleted -> {
                val now = event.nowMs.coerceAtLeast(0L)
                if (state.phase != DualCaptureHandoffPhase.STAGE_ONE_PRIMARY) {
                    return idleOrPassiveDecision(state, now, safeStabilizeMs, safeTimeoutMs)
                }
                if (event.primarySucceeded) {
                    val stageTwoState = state.copy(
                        phase = DualCaptureHandoffPhase.STAGE_TWO_SWITCHING_SECONDARY,
                        stageStartedAtMs = now,
                        primaryFrameReady = true,
                        secondaryFrameReady = false,
                    )
                    DualCaptureHandoffDecision(
                        state = stageTwoState,
                        canFireShutter = false,
                        remainingStabilizeWindowMs = 0L,
                        remainingStageTimeoutMs = safeTimeoutMs,
                        shouldFallbackToSinglePhoto = false,
                        shouldAbortAndCleanupTempBuffers = false,
                        shouldReleaseShutterLock = false,
                        isTwoStageInProgress = true,
                    )
                } else {
                    val abortedState = state.copy(
                        phase = DualCaptureHandoffPhase.ABORTED_CLEAN_RESET,
                        stageStartedAtMs = 0L,
                        primaryFrameReady = false,
                        secondaryFrameReady = false,
                    )
                    DualCaptureHandoffDecision(
                        state = abortedState,
                        canFireShutter = true,
                        remainingStabilizeWindowMs = 0L,
                        remainingStageTimeoutMs = 0L,
                        shouldFallbackToSinglePhoto = false,
                        shouldAbortAndCleanupTempBuffers = true,
                        shouldReleaseShutterLock = true,
                        isTwoStageInProgress = false,
                    )
                }
            }

            is DualCaptureHandoffEvent.SecondaryStageCompleted -> {
                val now = event.nowMs.coerceAtLeast(0L)
                if (state.phase != DualCaptureHandoffPhase.STAGE_TWO_SWITCHING_SECONDARY) {
                    return idleOrPassiveDecision(state, now, safeStabilizeMs, safeTimeoutMs)
                }
                if (event.secondarySucceeded && state.primaryFrameReady) {
                    val compositingState = state.copy(
                        phase = DualCaptureHandoffPhase.COMPOSITING,
                        stageStartedAtMs = now,
                        secondaryFrameReady = true,
                    )
                    DualCaptureHandoffDecision(
                        state = compositingState,
                        canFireShutter = false,
                        remainingStabilizeWindowMs = 0L,
                        remainingStageTimeoutMs = safeTimeoutMs,
                        shouldFallbackToSinglePhoto = false,
                        shouldAbortAndCleanupTempBuffers = false,
                        shouldReleaseShutterLock = false,
                        isTwoStageInProgress = true,
                    )
                } else if (state.primaryFrameReady) {
                    // 第二段副摄失败但主摄已就绪：安全回退单摄成片并解锁快门
                    val fallbackState = state.copy(
                        phase = DualCaptureHandoffPhase.FALLBACK_SINGLE_RECOVERY,
                        stageStartedAtMs = 0L,
                        secondaryFrameReady = false,
                    )
                    DualCaptureHandoffDecision(
                        state = fallbackState,
                        canFireShutter = true,
                        remainingStabilizeWindowMs = 0L,
                        remainingStageTimeoutMs = 0L,
                        shouldFallbackToSinglePhoto = true,
                        shouldAbortAndCleanupTempBuffers = false,
                        shouldReleaseShutterLock = true,
                        isTwoStageInProgress = false,
                    )
                } else {
                    val abortedState = state.copy(
                        phase = DualCaptureHandoffPhase.ABORTED_CLEAN_RESET,
                        stageStartedAtMs = 0L,
                        primaryFrameReady = false,
                        secondaryFrameReady = false,
                    )
                    DualCaptureHandoffDecision(
                        state = abortedState,
                        canFireShutter = true,
                        remainingStabilizeWindowMs = 0L,
                        remainingStageTimeoutMs = 0L,
                        shouldFallbackToSinglePhoto = false,
                        shouldAbortAndCleanupTempBuffers = true,
                        shouldReleaseShutterLock = true,
                        isTwoStageInProgress = false,
                    )
                }
            }

            is DualCaptureHandoffEvent.CompositeCompleted -> {
                val idleState = state.copy(
                    phase = DualCaptureHandoffPhase.IDLE,
                    stageStartedAtMs = 0L,
                    primaryFrameReady = false,
                    secondaryFrameReady = false,
                )
                DualCaptureHandoffDecision(
                    state = idleState,
                    canFireShutter = true,
                    remainingStabilizeWindowMs = 0L,
                    remainingStageTimeoutMs = 0L,
                    shouldFallbackToSinglePhoto = false,
                    shouldAbortAndCleanupTempBuffers = false,
                    shouldReleaseShutterLock = true,
                    isTwoStageInProgress = false,
                )
            }

            is DualCaptureHandoffEvent.Tick -> {
                val now = event.nowMs.coerceAtLeast(0L)
                when (state.phase) {
                    DualCaptureHandoffPhase.MODE_STABILIZING -> {
                        val elapsed = (now - state.modeSwitchedAtMs).coerceAtLeast(0L)
                        if (elapsed >= safeStabilizeMs) {
                            val idleState = state.copy(phase = DualCaptureHandoffPhase.IDLE)
                            DualCaptureHandoffDecision(
                                state = idleState,
                                canFireShutter = true,
                                remainingStabilizeWindowMs = 0L,
                                remainingStageTimeoutMs = 0L,
                                shouldFallbackToSinglePhoto = false,
                                shouldAbortAndCleanupTempBuffers = false,
                                shouldReleaseShutterLock = false,
                                isTwoStageInProgress = false,
                            )
                        } else {
                            DualCaptureHandoffDecision(
                                state = state,
                                canFireShutter = false,
                                remainingStabilizeWindowMs = safeStabilizeMs - elapsed,
                                remainingStageTimeoutMs = 0L,
                                shouldFallbackToSinglePhoto = false,
                                shouldAbortAndCleanupTempBuffers = false,
                                shouldReleaseShutterLock = false,
                                isTwoStageInProgress = false,
                            )
                        }
                    }

                    DualCaptureHandoffPhase.STAGE_ONE_PRIMARY -> {
                        val elapsed = (now - state.stageStartedAtMs).coerceAtLeast(0L)
                        if (elapsed >= safeTimeoutMs) {
                            // 第一段主摄超时：干净复位并清理残留缓冲，绝不卡死快门
                            val resetState = state.copy(
                                phase = DualCaptureHandoffPhase.ABORTED_CLEAN_RESET,
                                stageStartedAtMs = 0L,
                                primaryFrameReady = false,
                                secondaryFrameReady = false,
                                generation = state.generation + 1,
                            )
                            DualCaptureHandoffDecision(
                                state = resetState,
                                canFireShutter = true,
                                remainingStabilizeWindowMs = 0L,
                                remainingStageTimeoutMs = 0L,
                                shouldFallbackToSinglePhoto = false,
                                shouldAbortAndCleanupTempBuffers = true,
                                shouldReleaseShutterLock = true,
                                isTwoStageInProgress = false,
                            )
                        } else {
                            DualCaptureHandoffDecision(
                                state = state,
                                canFireShutter = false,
                                remainingStabilizeWindowMs = 0L,
                                remainingStageTimeoutMs = safeTimeoutMs - elapsed,
                                shouldFallbackToSinglePhoto = false,
                                shouldAbortAndCleanupTempBuffers = false,
                                shouldReleaseShutterLock = false,
                                isTwoStageInProgress = true,
                            )
                        }
                    }

                    DualCaptureHandoffPhase.STAGE_TWO_SWITCHING_SECONDARY,
                    DualCaptureHandoffPhase.COMPOSITING,
                    -> {
                        val elapsed = (now - state.stageStartedAtMs).coerceAtLeast(0L)
                        if (elapsed >= safeTimeoutMs) {
                            if (state.primaryFrameReady) {
                                // 第二段或合成超时且主摄成片已就绪：安全回退单摄成片并解锁快门
                                val fallbackState = state.copy(
                                    phase = DualCaptureHandoffPhase.FALLBACK_SINGLE_RECOVERY,
                                    stageStartedAtMs = 0L,
                                    secondaryFrameReady = false,
                                    generation = state.generation + 1,
                                )
                                DualCaptureHandoffDecision(
                                    state = fallbackState,
                                    canFireShutter = true,
                                    remainingStabilizeWindowMs = 0L,
                                    remainingStageTimeoutMs = 0L,
                                    shouldFallbackToSinglePhoto = true,
                                    shouldAbortAndCleanupTempBuffers = false,
                                    shouldReleaseShutterLock = true,
                                    isTwoStageInProgress = false,
                                )
                            } else {
                                val resetState = state.copy(
                                    phase = DualCaptureHandoffPhase.ABORTED_CLEAN_RESET,
                                    stageStartedAtMs = 0L,
                                    primaryFrameReady = false,
                                    secondaryFrameReady = false,
                                    generation = state.generation + 1,
                                )
                                DualCaptureHandoffDecision(
                                    state = resetState,
                                    canFireShutter = true,
                                    remainingStabilizeWindowMs = 0L,
                                    remainingStageTimeoutMs = 0L,
                                    shouldFallbackToSinglePhoto = false,
                                    shouldAbortAndCleanupTempBuffers = true,
                                    shouldReleaseShutterLock = true,
                                    isTwoStageInProgress = false,
                                )
                            }
                        } else {
                            DualCaptureHandoffDecision(
                                state = state,
                                canFireShutter = false,
                                remainingStabilizeWindowMs = 0L,
                                remainingStageTimeoutMs = safeTimeoutMs - elapsed,
                                shouldFallbackToSinglePhoto = false,
                                shouldAbortAndCleanupTempBuffers = false,
                                shouldReleaseShutterLock = false,
                                isTwoStageInProgress = true,
                            )
                        }
                    }

                    DualCaptureHandoffPhase.IDLE,
                    DualCaptureHandoffPhase.FALLBACK_SINGLE_RECOVERY,
                    DualCaptureHandoffPhase.ABORTED_CLEAN_RESET,
                    -> DualCaptureHandoffDecision(
                        state = state,
                        canFireShutter = true,
                        remainingStabilizeWindowMs = 0L,
                        remainingStageTimeoutMs = 0L,
                        shouldFallbackToSinglePhoto = false,
                        shouldAbortAndCleanupTempBuffers = false,
                        shouldReleaseShutterLock = false,
                        isTwoStageInProgress = false,
                    )
                }
            }

            is DualCaptureHandoffEvent.LifecyclePauseOrExit -> {
                val hadInFlight = isTwoStagePhase(state.phase) || state.phase == DualCaptureHandoffPhase.MODE_STABILIZING
                val abortedState = state.copy(
                    phase = DualCaptureHandoffPhase.ABORTED_CLEAN_RESET,
                    stageStartedAtMs = 0L,
                    primaryFrameReady = false,
                    secondaryFrameReady = false,
                    generation = state.generation + 1,
                )
                DualCaptureHandoffDecision(
                    state = abortedState,
                    canFireShutter = false,
                    remainingStabilizeWindowMs = 0L,
                    remainingStageTimeoutMs = 0L,
                    shouldFallbackToSinglePhoto = false,
                    shouldAbortAndCleanupTempBuffers = hadInFlight || state.primaryFrameReady || state.secondaryFrameReady,
                    shouldReleaseShutterLock = true,
                    isTwoStageInProgress = false,
                )
            }

            is DualCaptureHandoffEvent.ResetToIdle -> {
                val idleState = state.copy(
                    phase = DualCaptureHandoffPhase.IDLE,
                    stageStartedAtMs = 0L,
                    primaryFrameReady = false,
                    secondaryFrameReady = false,
                )
                DualCaptureHandoffDecision(
                    state = idleState,
                    canFireShutter = true,
                    remainingStabilizeWindowMs = 0L,
                    remainingStageTimeoutMs = 0L,
                    shouldFallbackToSinglePhoto = false,
                    shouldAbortAndCleanupTempBuffers = false,
                    shouldReleaseShutterLock = true,
                    isTwoStageInProgress = false,
                )
            }
        }
    }

    /**
     * 计算预览取景器与 `DualPhotoCompositor` 离线成片共用的统一归一化几何布局：
     * - 对于 PiP 形态（圆形 / 方窗 / 胶囊）：输出 `[0f..1f]` 空间内精确 `pipNormalizedRect` 与圆角比例；
     * - 对于 50/50 分屏形态（上下 / 左右）：输出扣除居中光学隔断条后的精确 `splitPrimaryNormalizedRect`、
     *   `splitSecondaryNormalizedRect` 与 `splitDividerNormalizedRect`；
     * - 同画幅不同分辨率（如预览 `360x480` 与成片 `3000x4000`）输出归一化几何严格等价，保证像素级所见即所得；
     * - 全量防御 `NaN` / `Infinity` / 零或负尺寸。
     */
    fun computeAlignedDualLayout(
        shape: DualLayoutShape,
        corner: PipCorner,
        containerWidth: Float,
        containerHeight: Float,
        primaryIsBack: Boolean = true,
        safeSideRatio: Float = DEFAULT_COMPOSITE_SAFE_SIDE_RATIO,
        safeTopRatio: Float = DEFAULT_COMPOSITE_SAFE_TOP_RATIO,
        safeBottomRatio: Float = DEFAULT_COMPOSITE_SAFE_BOTTOM_RATIO,
        referenceShortEdgeDp: Float = DualSplitScreenCraftContract.REFERENCE_SHORT_EDGE_DP,
        dividerDp: Float = DualSplitScreenCraftContract.DEFAULT_DIVIDER_THICKNESS_DP,
    ): DualCompositeAspectAlignmentSpec {
        val safeW = if (containerWidth.isFinite() && containerWidth > 0f) {
            containerWidth
        } else {
            FALLBACK_CONTAINER_WIDTH_PX
        }
        val safeH = if (containerHeight.isFinite() && containerHeight > 0f) {
            containerHeight
        } else {
            FALLBACK_CONTAINER_HEIGHT_PX
        }
        val aspect = safeW / safeH
        val clampedSideRatio = sanitizeRatio(safeSideRatio, DEFAULT_COMPOSITE_SAFE_SIDE_RATIO, maxValue = 0.25f)
        val clampedTopRatio = sanitizeRatio(safeTopRatio, DEFAULT_COMPOSITE_SAFE_TOP_RATIO, maxValue = 0.35f)
        val clampedBottomRatio = sanitizeRatio(safeBottomRatio, DEFAULT_COMPOSITE_SAFE_BOTTOM_RATIO, maxValue = 0.35f)

        if (shape.isSplit) {
            val isVerticalSplit = shape == DualLayoutShape.SPLIT_VERTICAL
            val safeRefDp = if (referenceShortEdgeDp.isFinite() && referenceShortEdgeDp > 1f) {
                referenceShortEdgeDp
            } else {
                DualSplitScreenCraftContract.REFERENCE_SHORT_EDGE_DP
            }
            val safeDividerDp = if (dividerDp.isFinite() && dividerDp >= 0f) {
                dividerDp
            } else {
                DualSplitScreenCraftContract.DEFAULT_DIVIDER_THICKNESS_DP
            }
            val shortEdge = min(safeW, safeH)
            val splitAxis = if (isVerticalSplit) safeH else safeW
            val seamNormalized = ((safeDividerDp / safeRefDp) * (shortEdge / splitAxis.coerceAtLeast(1f)))
                .coerceIn(0f, DualSplitScreenCraftContract.MAX_NORMALIZED_SEAM_THICKNESS)

            val (backPane, frontPane) = DualSplitScreenCraftContract.resolveSplitPanesNormalized(
                isVerticalSplit = isVerticalSplit,
                primaryIsBack = primaryIsBack,
                seamNormalizedThickness = seamNormalized,
            )
            val primaryPane = if (primaryIsBack) backPane else frontPane
            val secondaryPane = if (primaryIsBack) frontPane else backPane

            val dividerRect = if (isVerticalSplit) {
                val topEdge = min(primaryPane.bottom, secondaryPane.bottom)
                val bottomEdge = max(primaryPane.top, secondaryPane.top)
                NormalizedRect(
                    left = 0f,
                    top = topEdge.coerceIn(0f, 1f),
                    right = 1f,
                    bottom = bottomEdge.coerceIn(topEdge.coerceIn(0f, 1f), 1f),
                )
            } else {
                val leftEdge = min(primaryPane.right, secondaryPane.right)
                val rightEdge = max(primaryPane.left, secondaryPane.left)
                NormalizedRect(
                    left = leftEdge.coerceIn(0f, 1f),
                    top = 0f,
                    right = rightEdge.coerceIn(leftEdge.coerceIn(0f, 1f), 1f),
                    bottom = 1f,
                )
            }

            return DualCompositeAspectAlignmentSpec(
                shape = shape,
                corner = corner,
                isSplit = true,
                containerAspectRatio = aspect,
                pipNormalizedRect = null,
                pipCornerRadiusFraction = 0f,
                splitPrimaryNormalizedRect = primaryPane,
                splitSecondaryNormalizedRect = secondaryPane,
                splitDividerNormalizedThickness = seamNormalized,
                splitDividerNormalizedRect = dividerRect,
                safeSideRatio = clampedSideRatio,
                safeTopRatio = clampedTopRatio,
                safeBottomRatio = clampedBottomRatio,
                isGeometryAligned = true,
            )
        }

        // PiP 形态：在归一化比例空间下统一求解宽高与四角坐标，确保跨分辨率零偏移
        val targetGeometry = DualPipPhysicsContract.resolveShapeGeometry(
            shape = shape,
            containerAspectRatio = aspect,
        )
        val usableWFrac = (1f - clampedSideRatio * 2f).coerceAtLeast(0.1f)
        val usableHFrac = (1f - clampedTopRatio - clampedBottomRatio).coerceAtLeast(0.1f)
        val pipAspect = shape.pipAspectRatio.coerceAtLeast(0.1f)

        var pipWFrac = targetGeometry.widthFraction.coerceAtMost(usableWFrac * DualPipPhysicsContract.MAX_PIP_AXIS_FRACTION)
        var pipHFrac = (pipWFrac * aspect) / pipAspect
        val maxPipHFrac = usableHFrac * DualPipPhysicsContract.MAX_PIP_AXIS_FRACTION
        if (pipHFrac > maxPipHFrac) {
            pipHFrac = maxPipHFrac
            pipWFrac = (pipHFrac * pipAspect) / aspect
        }
        pipWFrac = pipWFrac.coerceIn(0.05f, 1f)
        pipHFrac = pipHFrac.coerceIn(0.05f, 1f)

        val normBounds = DualPipPhysicsContract.computePipBounds(
            containerWidthPx = 1f,
            containerHeightPx = 1f,
            pipWidthPx = pipWFrac,
            pipHeightPx = pipHFrac,
            safeStartPx = clampedSideRatio,
            safeEndPx = clampedSideRatio,
            safeTopPx = clampedTopRatio,
            safeBottomPx = clampedBottomRatio,
        )
        val (normLeft, normTop) = DualPipPhysicsContract.computeCornerPosition(
            corner = corner,
            bounds = normBounds,
        )
        val pipNormRect = NormalizedRect(
            left = normLeft.coerceIn(0f, 1f),
            top = normTop.coerceIn(0f, 1f),
            right = (normLeft + pipWFrac).coerceIn(0f, 1f),
            bottom = (normTop + pipHFrac).coerceIn(0f, 1f),
        )

        return DualCompositeAspectAlignmentSpec(
            shape = shape,
            corner = corner,
            isSplit = false,
            containerAspectRatio = aspect,
            pipNormalizedRect = pipNormRect,
            pipCornerRadiusFraction = targetGeometry.cornerRadiusFraction,
            splitPrimaryNormalizedRect = null,
            splitSecondaryNormalizedRect = null,
            splitDividerNormalizedThickness = 0f,
            splitDividerNormalizedRect = null,
            safeSideRatio = clampedSideRatio,
            safeTopRatio = clampedTopRatio,
            safeBottomRatio = clampedBottomRatio,
            isGeometryAligned = true,
        )
    }

    /**
     * 度量实时预览布局与 `DualPhotoCompositor` 离线成片布局之间的最大归一化几何偏移量（用于自动化漂移红线校验）。
     */
    fun measurePreviewToCompositeDrift(
        previewSpec: DualCompositeAspectAlignmentSpec,
        compositeSpec: DualCompositeAspectAlignmentSpec,
    ): Float {
        if (previewSpec.isSplit != compositeSpec.isSplit) return 1f
        return if (previewSpec.isSplit) {
            val p1 = previewSpec.splitPrimaryNormalizedRect ?: return 1f
            val c1 = compositeSpec.splitPrimaryNormalizedRect ?: return 1f
            val p2 = previewSpec.splitSecondaryNormalizedRect ?: return 1f
            val c2 = compositeSpec.splitSecondaryNormalizedRect ?: return 1f
            val dPrimary = maxRectDelta(p1, c1)
            val dSecondary = maxRectDelta(p2, c2)
            val dSeam = abs(previewSpec.splitDividerNormalizedThickness - compositeSpec.splitDividerNormalizedThickness)
            max(max(dPrimary, dSecondary), dSeam)
        } else {
            val pPip = previewSpec.pipNormalizedRect ?: return 1f
            val cPip = compositeSpec.pipNormalizedRect ?: return 1f
            val dRect = maxRectDelta(pPip, cPip)
            val dRadius = abs(previewSpec.pipCornerRadiusFraction - compositeSpec.pipCornerRadiusFraction)
            max(dRect, dRadius)
        }
    }

    private fun isTwoStagePhase(phase: DualCaptureHandoffPhase): Boolean =
        phase == DualCaptureHandoffPhase.STAGE_ONE_PRIMARY ||
            phase == DualCaptureHandoffPhase.STAGE_TWO_SWITCHING_SECONDARY ||
            phase == DualCaptureHandoffPhase.COMPOSITING

    private fun idleOrPassiveDecision(
        state: DualCaptureHandoffState,
        nowMs: Long,
        stabilizeWindowMs: Long,
        stageTimeoutMs: Long,
    ): DualCaptureHandoffDecision = evaluateDualCaptureHandoff(
        state = state,
        event = DualCaptureHandoffEvent.Tick(nowMs),
        stabilizeWindowMs = stabilizeWindowMs,
        stageTimeoutMs = stageTimeoutMs,
    )

    private fun maxRectDelta(a: NormalizedRect, b: NormalizedRect): Float {
        return max(
            max(abs(a.left - b.left), abs(a.top - b.top)),
            max(abs(a.right - b.right), abs(a.bottom - b.bottom)),
        )
    }

    private fun sanitizePositiveOrZero(value: Float): Float {
        return if (value.isFinite() && value > 0f) value else 0f
    }

    private fun sanitizeVelocity(value: Float): Float {
        return if (value.isFinite()) {
            value.coerceIn(-MAX_SNAP_VELOCITY_PX_PER_SEC, MAX_SNAP_VELOCITY_PX_PER_SEC)
        } else {
            0f
        }
    }

    private fun sanitizeRatio(value: Float, defaultValue: Float, maxValue: Float): Float {
        return if (value.isFinite()) {
            value.coerceIn(0f, maxValue)
        } else {
            defaultValue
        }
    }
}
