package com.lifecamera.app.ui.camera

import com.lifecamera.app.ui.perf.CraftRenderTier
import kotlin.math.pow

/**
 * 镜间机械快门形态配置（区分默认基准、Pico 便携轻快与 Pro 沉稳精密）：
 * - [totalDurationMs]：完整快门瞬暗与回弹总时长（ms）；
 * - [closeDurationMs]：镜间叶片极速收合至峰值暗度的时长（ms）；
 * - [peakBlackoutAlpha]：曜石黑镜间快门瞬暗峰值透明度 `[0f, 1f]`；
 * - [minViewfinderScale]：按下快门瞬间的取景窗微压缩下限（如 `0.988f`）。
 */
data class ShutterCeremonyProfile(
    val totalDurationMs: Float,
    val closeDurationMs: Float,
    val peakBlackoutAlpha: Float,
    val minViewfinderScale: Float,
) {
    /**
     * 计算受热降级档位约束后的生效总时长（`THERMAL_GUARD` 下适度收敛以减轻合成负担）。
     */
    fun effectiveTotalDurationMs(renderTier: CraftRenderTier = CraftRenderTier.ULTRA): Float {
        val base = if (totalDurationMs.isFinite() && totalDurationMs > 1f) totalDurationMs else 130f
        return when (renderTier) {
            CraftRenderTier.THERMAL_GUARD -> base * CameraShutterCeremonyContract.THERMAL_GUARD_DURATION_SCALE
            else -> base
        }
    }

    /**
     * 计算受热降级档位约束后的生效闭合时长。
     */
    fun effectiveCloseDurationMs(renderTier: CraftRenderTier = CraftRenderTier.ULTRA): Float {
        val total = effectiveTotalDurationMs(renderTier)
        val rawClose = if (closeDurationMs.isFinite() && closeDurationMs > 1f) closeDurationMs else 35f
        val scaledClose = when (renderTier) {
            CraftRenderTier.THERMAL_GUARD -> rawClose * CameraShutterCeremonyContract.THERMAL_GUARD_DURATION_SCALE
            else -> rawClose
        }
        return scaledClose.coerceIn(1f, (total - 1f).coerceAtLeast(1f))
    }

    /**
     * 计算受热降级档位约束后的生效峰值曜石黑暗度。
     */
    fun effectivePeakBlackoutAlpha(renderTier: CraftRenderTier = CraftRenderTier.ULTRA): Float {
        val base = if (peakBlackoutAlpha.isFinite()) peakBlackoutAlpha.coerceIn(0f, 0.95f) else 0.78f
        return when (renderTier) {
            CraftRenderTier.THERMAL_GUARD -> (base * CameraShutterCeremonyContract.THERMAL_GUARD_ALPHA_SCALE).coerceIn(0f, 0.95f)
            else -> base
        }
    }

    /**
     * 计算受热降级档位约束后的生效取景微压缩下限。
     */
    fun effectiveMinViewfinderScale(renderTier: CraftRenderTier = CraftRenderTier.ULTRA): Float {
        val base = if (minViewfinderScale.isFinite()) {
            minViewfinderScale.coerceIn(CameraShutterCeremonyContract.VIEWFINDER_COMPRESSION_MIN_SCALE, 1f)
        } else {
            CameraShutterCeremonyContract.VIEWFINDER_COMPRESSION_MIN_SCALE
        }
        return when (renderTier) {
            CraftRenderTier.THERMAL_GUARD -> {
                // 热降级下保持极克制微压缩，减少额外缩放幅度但保留机械确认感
                1f - (1f - base) * CameraShutterCeremonyContract.THERMAL_GUARD_COMPRESSION_SCALE
            }
            else -> base
        }
    }
}

/**
 * 光学镜间快门反馈状态机阶段：
 * - [IDLE]：空闲就绪，允许接受新一次快门释放，快门帘全透明、取景框无压缩；
 * - [LEAF_SHUTTER_ACTIVE]：镜间快门曜石黑瞬暗与 `0.988×` 微压缩回弹播放中；
 * - [AWAITING_PERSIST]：快门瞬暗已复原，等待 CameraX 异步落盘完成（防重入锁定中）；
 * - [DUAL_STAGE_SECOND_FRAME]：双摄分时两段式第二帧抓拍进行中，禁止过早收起相机。
 */
enum class ShutterCeremonyPhase {
    IDLE,
    LEAF_SHUTTER_ACTIVE,
    AWAITING_PERSIST,
    DUAL_STAGE_SECOND_FRAME,
}

/**
 * 光学镜间快门状态机输入事件。
 */
sealed interface ShutterCeremonyEvent {
    /** 用户按下并释放快门。 */
    data class TriggerShutter(
        val nowMs: Long,
        val isProMode: Boolean,
        val isDualStageCapture: Boolean = false,
        val renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
    ) : ShutterCeremonyEvent

    /** 帧节拍或超时看门狗推进。 */
    data class Tick(
        val nowMs: Long,
    ) : ShutterCeremonyEvent

    /** 双摄分时两段式：第一帧完成，进入第二帧补拍阶段。 */
    data class DualStageFirstFrameCaptured(
        val nowMs: Long,
    ) : ShutterCeremonyEvent

    /** 双摄分时两段式：第二帧补拍完成，允许后续落盘收起。 */
    data class DualStageSecondFrameCaptured(
        val nowMs: Long,
    ) : ShutterCeremonyEvent

    /** 成片成功落盘。 */
    data class CapturePersisted(
        val nowMs: Long,
    ) : ShutterCeremonyEvent

    /** 拍照异常、权限中断、生命周期停止或用户取消。 */
    data class CaptureFailedOrCancelled(
        val nowMs: Long,
    ) : ShutterCeremonyEvent
}

/**
 * 光学镜间快门反馈与异常自愈不可变状态快照：
 * - [phase]：当前快门仪式阶段；
 * - [startedAtMs]：本次快门释放启动单调时间戳（ms）；
 * - [elapsedMs]：本次快门释放已经过时长（ms）；
 * - [isProMode]：是否为 Pro 专业机身形态；
 * - [isDualStageCapture]：是否为双摄两段式拍录；
 * - [dualStageSecondFrameCompleted]：双摄两段式的第二帧是否已完成；
 * - [renderTier]：当前生效渲染热降级档位；
 * - [blackoutAlpha]：当前曜石黑镜间快门瞬暗透明度 `[0f, 1f]`；
 * - [viewfinderScale]：当前取景窗微压缩缩放倍率 `[0.988f, 1.0f]`；
 * - [canAcceptNewShutter]：当前是否允许接受新快门触发（防重入）；
 * - [canDismissCameraForDevelop]：当前是否允许收起相机进入暗房显影（双摄第二帧未完成前恒为 `false`）；
 * - [selfHealedByTimeout]：最近一次归零是否由 `8000ms` 超时自愈触发；
 * - [generation]：单调递增的快门触发世代号，用于协程副作用精准取消与同步。
 */
data class ShutterCeremonyState(
    val phase: ShutterCeremonyPhase = ShutterCeremonyPhase.IDLE,
    val startedAtMs: Long = 0L,
    val elapsedMs: Float = 0f,
    val isProMode: Boolean = false,
    val isDualStageCapture: Boolean = false,
    val dualStageSecondFrameCompleted: Boolean = false,
    val renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
    val blackoutAlpha: Float = 0f,
    val viewfinderScale: Float = 1f,
    val canAcceptNewShutter: Boolean = true,
    val canDismissCameraForDevelop: Boolean = false,
    val selfHealedByTimeout: Boolean = false,
    val generation: Long = 0L,
) {
    companion object {
        val IDLE: ShutterCeremonyState = ShutterCeremonyState()
    }
}

/**
 * 对标 Leica LUX / Halide Mark II / (Not Boring) Camera 顶级机械快门释放仪式感的纯 Kotlin 契约
 * （零 Android 硬件与 Compose 依赖，支持高速 JVM 单元测试）：
 *
 * 1. **曜石黑镜间机械快门瞬暗曲线（[computeLeafShutterBlackoutAlpha]）**：
 *    - 基准曲线全过程仅 `130ms`（`0..35ms` 极速收合至 `0.78f` 深邃曜石黑暗度、`35..130ms` 丝滑弹回 `0f`）；
 *    - 区分 `Pico`（轻巧干脆 `110ms`、峰值 `0.68f`）与 `Pro`（沉稳精密 `135ms`、峰值 `0.82f`）；
 *    - 严格零白屏闪光（[ALLOW_WHITE_SCREEN_FLASH] 恒为 `false`），保护 OLED 暗光环境下的人眼舒适度；
 *    - 全面防御负数、`NaN`、`Infinity` 耗时，越界严格归 `0f` 零像素残留。
 * 2. **取景框光学微压缩回弹（[computeViewfinderCompressionScale]）**：
 *    - 按下快门瞬间给予极克制的 `0.988×` 取景窗光学微压缩并丝滑弹回 `1.0×`（供 `graphicsLayer` 零重组驱动）。
 * 3. **确定性防重入、`8000ms` 超时自愈与双摄两段式拍录状态机（[reduceShutterCeremony]）**：
 *    - CameraX 异步落盘期间严防高频连点重入；
 *    - 拍照失败/取消即刻归零，异步卡死超过 `8000ms` 强制自愈复位至 `IDLE`（绝不黑屏卡死）；
 *    - 兼容 `THERMAL_GUARD` 热降级档位与双摄两段式拍录节奏（第二帧未完成前绝不过早收起）。
 */
object CameraShutterCeremonyContract {

    /** 深邃曜石黑镜间快门帘色值（绝不使用刺眼纯白屏闪光）。 */
    const val OBSIDIAN_BLACKOUT_COLOR_HEX: Long = 0xFF06070AL

    /** 零白屏闪光红线守卫常量：全链路严禁纯白/暖白全屏曝光闪光。 */
    const val ALLOW_WHITE_SCREEN_FLASH: Boolean = false

    /** 基准镜间快门瞬暗总时长（ms）。 */
    const val DEFAULT_TOTAL_DURATION_MS: Float = 130f

    /** 基准镜间快门极速收合时长（ms）。 */
    const val DEFAULT_CLOSE_DURATION_MS: Float = 35f

    /** 基准镜间快门峰值曜石黑暗度。 */
    const val DEFAULT_PEAK_BLACKOUT_ALPHA: Float = 0.78f

    /** Pico 随身形态镜间快门总时长（ms）：轻巧干脆。 */
    const val PICO_TOTAL_DURATION_MS: Float = 110f

    /** Pico 随身形态镜间快门收合时长（ms）。 */
    const val PICO_CLOSE_DURATION_MS: Float = 30f

    /** Pico 随身形态镜间快门峰值曜石黑暗度。 */
    const val PICO_PEAK_BLACKOUT_ALPHA: Float = 0.68f

    /** Pro 专业形态镜间快门总时长（ms）：沉稳精密。 */
    const val PRO_TOTAL_DURATION_MS: Float = 135f

    /** Pro 专业形态镜间快门收合时长（ms）。 */
    const val PRO_CLOSE_DURATION_MS: Float = 36f

    /** Pro 专业形态镜间快门峰值曜石黑暗度。 */
    const val PRO_PEAK_BLACKOUT_ALPHA: Float = 0.82f

    /** 取景窗快门微压缩最小缩放下限（极克制 0.988× 光学压感）。 */
    const val VIEWFINDER_COMPRESSION_MIN_SCALE: Float = 0.988f

    /** Pico 随身形态取景窗微压缩下限（轻盈弹性 0.990×）。 */
    const val PICO_VIEWFINDER_COMPRESSION_MIN_SCALE: Float = 0.990f

    /** 异步落盘异常超时自愈阈值（8000ms），彻底杜绝快门帘黑屏卡死。 */
    const val SELF_HEAL_TIMEOUT_MS: Long = 8_000L

    /** 零像素残留早退阈值。 */
    const val ZERO_RESIDUE_ALPHA_THRESHOLD: Float = 0.002f

    /** `THERMAL_GUARD` 热降级时长收敛系数。 */
    const val THERMAL_GUARD_DURATION_SCALE: Float = 0.85f

    /** `THERMAL_GUARD` 热降级峰值暗度收敛系数。 */
    const val THERMAL_GUARD_ALPHA_SCALE: Float = 0.82f

    /** `THERMAL_GUARD` 热降级微压缩幅度收敛系数。 */
    const val THERMAL_GUARD_COMPRESSION_SCALE: Float = 0.50f

    /** 基准镜间快门配置（130ms / 35ms 收合 / 0.78f 峰值 / 0.988× 微压）。 */
    val DEFAULT_PROFILE: ShutterCeremonyProfile = ShutterCeremonyProfile(
        totalDurationMs = DEFAULT_TOTAL_DURATION_MS,
        closeDurationMs = DEFAULT_CLOSE_DURATION_MS,
        peakBlackoutAlpha = DEFAULT_PEAK_BLACKOUT_ALPHA,
        minViewfinderScale = VIEWFINDER_COMPRESSION_MIN_SCALE,
    )

    /** Pico 便携机身快门配置（110ms / 30ms 收合 / 0.68f 峰值 / 0.990× 微压）。 */
    val PICO_PROFILE: ShutterCeremonyProfile = ShutterCeremonyProfile(
        totalDurationMs = PICO_TOTAL_DURATION_MS,
        closeDurationMs = PICO_CLOSE_DURATION_MS,
        peakBlackoutAlpha = PICO_PEAK_BLACKOUT_ALPHA,
        minViewfinderScale = PICO_VIEWFINDER_COMPRESSION_MIN_SCALE,
    )

    /** Pro 专业机身快门配置（135ms / 36ms 收合 / 0.82f 峰值 / 0.988× 微压）。 */
    val PRO_PROFILE: ShutterCeremonyProfile = ShutterCeremonyProfile(
        totalDurationMs = PRO_TOTAL_DURATION_MS,
        closeDurationMs = PRO_CLOSE_DURATION_MS,
        peakBlackoutAlpha = PRO_PEAK_BLACKOUT_ALPHA,
        minViewfinderScale = VIEWFINDER_COMPRESSION_MIN_SCALE,
    )

    /**
     * 按当前机身形态解析镜间快门仪式配置。
     */
    fun resolveProfile(isProMode: Boolean): ShutterCeremonyProfile =
        if (isProMode) PRO_PROFILE else PICO_PROFILE

    /**
     * 计算镜间机械快门曜石黑瞬暗透明度 `[0f, peakBlackoutAlpha]`：
     * - 严格防御 `NaN` / `Infinity` / 负数耗时与 `>= totalDurationMs` 尾段（均返回精确 `0f`）；
     * - 闭合段 `(0, closeDurationMs]`：极速利落收合（幂次 `0.72f` 加速起跳），严格单调递增并在 `closeDurationMs` 精确到达峰值；
     * - 张开段 `(closeDurationMs, totalDurationMs)`：丝滑回弹释放（`(1 - v)^1.65f`），严格单调递减归 `0f`，零过冲与残留。
     */
    fun computeLeafShutterBlackoutAlpha(
        elapsedMs: Float,
        profile: ShutterCeremonyProfile = DEFAULT_PROFILE,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
    ): Float {
        if (!elapsedMs.isFinite() || elapsedMs <= 0f) return 0f
        val totalMs = profile.effectiveTotalDurationMs(renderTier)
        if (elapsedMs >= totalMs) return 0f
        val closeMs = profile.effectiveCloseDurationMs(renderTier)
        val peakAlpha = profile.effectivePeakBlackoutAlpha(renderTier)
        if (peakAlpha <= 0f) return 0f

        val alpha = if (elapsedMs <= closeMs) {
            val u = (elapsedMs / closeMs).coerceIn(0f, 1f)
            peakAlpha * u.pow(0.72f)
        } else {
            val openSpan = (totalMs - closeMs).coerceAtLeast(1f)
            val v = ((elapsedMs - closeMs) / openSpan).coerceIn(0f, 1f)
            peakAlpha * (1f - v).pow(1.65f)
        }
        return if (alpha.isFinite()) alpha.coerceIn(0f, peakAlpha) else 0f
    }

    /**
     * 便捷重载：直接按 Pico / Pro 形态计算镜间机械快门曜石黑瞬暗透明度。
     */
    fun computeLeafShutterBlackoutAlpha(
        elapsedMs: Float,
        isProMode: Boolean,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
    ): Float = computeLeafShutterBlackoutAlpha(
        elapsedMs = elapsedMs,
        profile = resolveProfile(isProMode),
        renderTier = renderTier,
    )

    /**
     * 计算按下快门瞬间的取景窗光学微压缩缩放倍率（`[minViewfinderScale, 1.0f]`）：
     * - 闭合段随叶片收合同步下压至 `0.988×`（Pro/默认）或 `0.990×`（Pico）；
     * - 张开段平滑弹性回升至 `1.0×`，全过程零过冲、零抖动，严格防御 `NaN`/`Infinity`/负数。
     */
    fun computeViewfinderCompressionScale(
        elapsedMs: Float,
        profile: ShutterCeremonyProfile = DEFAULT_PROFILE,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
    ): Float {
        if (!elapsedMs.isFinite() || elapsedMs <= 0f) return 1f
        val totalMs = profile.effectiveTotalDurationMs(renderTier)
        if (elapsedMs >= totalMs) return 1f
        val closeMs = profile.effectiveCloseDurationMs(renderTier)
        val minScale = profile.effectiveMinViewfinderScale(renderTier)
        val maxDip = (1f - minScale).coerceIn(0f, 0.02f)
        if (maxDip <= 0f) return 1f

        val dipFactor = if (elapsedMs <= closeMs) {
            val u = (elapsedMs / closeMs).coerceIn(0f, 1f)
            // 快速压入微沉感
            1f - (1f - u) * (1f - u)
        } else {
            val openSpan = (totalMs - closeMs).coerceAtLeast(1f)
            val v = ((elapsedMs - closeMs) / openSpan).coerceIn(0f, 1f)
            // 丝滑弹回 1.0×
            (1f - v).pow(1.85f)
        }
        val scale = 1f - maxDip * dipFactor.coerceIn(0f, 1f)
        return if (scale.isFinite()) scale.coerceIn(minScale, 1f) else 1f
    }

    /**
     * 便捷重载：直接按 Pico / Pro 形态计算取景窗光学微压缩倍率。
     */
    fun computeViewfinderCompressionScale(
        elapsedMs: Float,
        isProMode: Boolean,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
    ): Float = computeViewfinderCompressionScale(
        elapsedMs = elapsedMs,
        profile = resolveProfile(isProMode),
        renderTier = renderTier,
    )

    /**
     * 判断当前快门仪式是否已超过 `8000ms` 安全自愈阈值。
     */
    fun isTimedOut(
        startedAtMs: Long,
        nowMs: Long,
        timeoutMs: Long = SELF_HEAL_TIMEOUT_MS,
    ): Boolean {
        if (startedAtMs <= 0L || timeoutMs <= 0L) return false
        return (nowMs - startedAtMs) >= timeoutMs
    }

    /**
     * 纯函数快门仪式状态机归约器：
     * - 确定性防重入：活跃拍录期间拒绝并发快门触发（若已超过 `8000ms` 超时线则先自愈再放行）；
     * - `8000ms` 超时自愈：`Tick` 检测到超时立即归零至 `IDLE` 并置 `selfHealedByTimeout = true`；
     * - 失败/取消即刻自愈：确保拍照失败或切后台时快门帘 100% 自动复原，绝不黑屏卡死；
     * - 双摄两段式保护：`isDualStageCapture == true` 且第二帧尚未完成时，严禁置位 `canDismissCameraForDevelop`。
     */
    fun reduceShutterCeremony(
        state: ShutterCeremonyState,
        event: ShutterCeremonyEvent,
    ): ShutterCeremonyState {
        return when (event) {
            is ShutterCeremonyEvent.TriggerShutter -> {
                val canAccept = state.phase == ShutterCeremonyPhase.IDLE ||
                    isTimedOut(state.startedAtMs, event.nowMs)
                if (!canAccept) {
                    return state
                }
                val safeNow = event.nowMs.coerceAtLeast(1L)
                ShutterCeremonyState(
                    phase = ShutterCeremonyPhase.LEAF_SHUTTER_ACTIVE,
                    startedAtMs = safeNow,
                    elapsedMs = 0f,
                    isProMode = event.isProMode,
                    isDualStageCapture = event.isDualStageCapture,
                    dualStageSecondFrameCompleted = !event.isDualStageCapture,
                    renderTier = event.renderTier,
                    blackoutAlpha = 0f,
                    viewfinderScale = 1f,
                    canAcceptNewShutter = false,
                    canDismissCameraForDevelop = false,
                    selfHealedByTimeout = false,
                    generation = state.generation + 1L,
                )
            }

            is ShutterCeremonyEvent.Tick -> {
                if (state.phase == ShutterCeremonyPhase.IDLE) {
                    return state
                }
                if (isTimedOut(state.startedAtMs, event.nowMs)) {
                    return ShutterCeremonyState(
                        phase = ShutterCeremonyPhase.IDLE,
                        startedAtMs = 0L,
                        elapsedMs = 0f,
                        isProMode = state.isProMode,
                        isDualStageCapture = false,
                        dualStageSecondFrameCompleted = false,
                        renderTier = state.renderTier,
                        blackoutAlpha = 0f,
                        viewfinderScale = 1f,
                        canAcceptNewShutter = true,
                        canDismissCameraForDevelop = false,
                        selfHealedByTimeout = true,
                        generation = state.generation,
                    )
                }
                val elapsed = (event.nowMs - state.startedAtMs).coerceAtLeast(0L).toFloat()
                val profile = resolveProfile(state.isProMode)
                val totalMs = profile.effectiveTotalDurationMs(state.renderTier)
                val alpha = computeLeafShutterBlackoutAlpha(elapsed, profile, state.renderTier)
                val scale = computeViewfinderCompressionScale(elapsed, profile, state.renderTier)
                val nextPhase = when {
                    elapsed < totalMs -> ShutterCeremonyPhase.LEAF_SHUTTER_ACTIVE
                    state.isDualStageCapture && !state.dualStageSecondFrameCompleted -> {
                        ShutterCeremonyPhase.DUAL_STAGE_SECOND_FRAME
                    }
                    else -> ShutterCeremonyPhase.AWAITING_PERSIST
                }
                state.copy(
                    phase = nextPhase,
                    elapsedMs = elapsed,
                    blackoutAlpha = if (elapsed >= totalMs) 0f else alpha,
                    viewfinderScale = if (elapsed >= totalMs) 1f else scale,
                    canAcceptNewShutter = false,
                    canDismissCameraForDevelop = false,
                    selfHealedByTimeout = false,
                )
            }

            is ShutterCeremonyEvent.DualStageFirstFrameCaptured -> {
                if (state.phase == ShutterCeremonyPhase.IDLE || !state.isDualStageCapture) {
                    return state
                }
                state.copy(
                    phase = ShutterCeremonyPhase.DUAL_STAGE_SECOND_FRAME,
                    dualStageSecondFrameCompleted = false,
                    blackoutAlpha = 0f,
                    viewfinderScale = 1f,
                    canAcceptNewShutter = false,
                    canDismissCameraForDevelop = false,
                )
            }

            is ShutterCeremonyEvent.DualStageSecondFrameCaptured -> {
                if (state.phase == ShutterCeremonyPhase.IDLE || !state.isDualStageCapture) {
                    return state
                }
                state.copy(
                    phase = ShutterCeremonyPhase.AWAITING_PERSIST,
                    dualStageSecondFrameCompleted = true,
                    blackoutAlpha = 0f,
                    viewfinderScale = 1f,
                    canAcceptNewShutter = false,
                    canDismissCameraForDevelop = false,
                )
            }

            is ShutterCeremonyEvent.CapturePersisted -> {
                if (state.phase == ShutterCeremonyPhase.IDLE) {
                    return state
                }
                // 双摄两段式第二帧尚未完成时，严禁过早收起相机
                if (state.isDualStageCapture && !state.dualStageSecondFrameCompleted) {
                    return state.copy(
                        phase = ShutterCeremonyPhase.DUAL_STAGE_SECOND_FRAME,
                        blackoutAlpha = 0f,
                        viewfinderScale = 1f,
                        canAcceptNewShutter = false,
                        canDismissCameraForDevelop = false,
                    )
                }
                ShutterCeremonyState(
                    phase = ShutterCeremonyPhase.IDLE,
                    startedAtMs = 0L,
                    elapsedMs = 0f,
                    isProMode = state.isProMode,
                    isDualStageCapture = false,
                    dualStageSecondFrameCompleted = state.dualStageSecondFrameCompleted,
                    renderTier = state.renderTier,
                    blackoutAlpha = 0f,
                    viewfinderScale = 1f,
                    canAcceptNewShutter = true,
                    canDismissCameraForDevelop = true,
                    selfHealedByTimeout = false,
                    generation = state.generation,
                )
            }

            is ShutterCeremonyEvent.CaptureFailedOrCancelled -> {
                ShutterCeremonyState(
                    phase = ShutterCeremonyPhase.IDLE,
                    startedAtMs = 0L,
                    elapsedMs = 0f,
                    isProMode = state.isProMode,
                    isDualStageCapture = false,
                    dualStageSecondFrameCompleted = false,
                    renderTier = state.renderTier,
                    blackoutAlpha = 0f,
                    viewfinderScale = 1f,
                    canAcceptNewShutter = true,
                    canDismissCameraForDevelop = false,
                    selfHealedByTimeout = false,
                    generation = state.generation,
                )
            }
        }
    }
}
