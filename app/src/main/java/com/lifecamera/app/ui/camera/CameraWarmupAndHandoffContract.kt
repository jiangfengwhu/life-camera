package com.lifecamera.app.ui.camera

/**
 * 相机 `ProcessCameraProvider` 冷启动静默预热状态机阶段：
 * - [COLD]：尚未触发预热；
 * - [WARMING]：后台静默预热进行中（同阶段重复请求幂等短路）；
 * - [READY]：已预热就绪，可零等待直接复用；
 * - [FAILED_BACKOFF]：上次预热失败，进入退避冷却窗口防止高频重试风暴。
 */
enum class CameraWarmupPhase {
    COLD,
    WARMING,
    READY,
    FAILED_BACKOFF,
}

/**
 * 不可变相机预热状态快照（纯 Kotlin，支持 JVM 单元测试）。
 */
data class CameraWarmupState(
    val phase: CameraWarmupPhase = CameraWarmupPhase.COLD,
    val lastAttemptMs: Long = 0L,
    val failureCount: Int = 0,
    val hasCameraPermission: Boolean = false,
)

/**
 * 切镜与形态切换光学快门帘交接阶段：
 * - [LIVE]：正常实时取景，无遮幕；
 * - [SWITCHING_CURTAIN]：底层 Surface 重建期，以 `#010102` 纯黑光学帘遮蔽半帧拉伸与缓冲绿闪；
 * - [FIRST_FRAME_LOCKED]：已收到 `STREAMING` 首帧信号或达到兜底超时，物理阻尼平滑揭幕。
 */
enum class LensSwitchHandoffPhase {
    LIVE,
    SWITCHING_CURTAIN,
    FIRST_FRAME_LOCKED,
}

/**
 * 不可变切镜视觉交接状态快照（纯 Kotlin，支持 JVM 单元测试）。
 */
data class LensSwitchHandoffState(
    val phase: LensSwitchHandoffPhase = LensSwitchHandoffPhase.LIVE,
    val targetLensId: String = "",
    val startedAtMs: Long = 0L,
    val minCurtainMs: Long = CameraWarmupAndHandoffContract.DEFAULT_MIN_CURTAIN_MS,
    val maxCurtainTimeoutMs: Long = CameraWarmupAndHandoffContract.DEFAULT_MAX_CURTAIN_TIMEOUT_MS,
)

/**
 * 相机冷启动预热（空闲预热 + 顶部下拉意图预触发）与切镜零黑帧光学快门帘交接纯 Kotlin 契约：
 * - 严守权限边界：无相机权限或退后台时绝不触发预热，杜绝静默弹窗或异常；
 * - 严守幂等与退避：`WARMING`/`READY` 幂等跳过，`FAILED_BACKOFF` 严格执行退避时长并防御系统时钟回拨；
 * - 严守防永久黑屏：`SWITCHING_CURTAIN` 在最小稳定窗保护与 1.4s 兜底超时双重护航下平滑揭幕。
 */
object CameraWarmupAndHandoffContract {
    /** 预热失败后的默认退避冷却时长（毫秒） */
    const val DEFAULT_PREWARM_BACKOFF_MS: Long = 5_000L

    /** 首页底部上滑开启相机手势意图预触发默认进度阈值（8%） */
    const val DEFAULT_GESTURE_PREWARM_THRESHOLD: Float = 0.08f

    /** 切镜光学帘最小稳定保护窗时长（毫秒），过滤半帧拉伸与绿色缓冲闪烁 */
    const val DEFAULT_MIN_CURTAIN_MS: Long = 110L

    /** 切镜光学帘最大兜底超时时长（毫秒），防止部分机型不回调 STREAMING 导致永久黑屏 */
    const val DEFAULT_MAX_CURTAIN_TIMEOUT_MS: Long = 1_400L

    /** 光学快门帘纯黑底色（与星空画廊 `#010102` 保持一致） */
    const val CURTAIN_COLOR_HEX: Long = 0xFF010102L

    /** 光学快门帘遮蔽态目标不透明度（温和深黑，零生硬白闪） */
    const val HANDOFF_CURTAIN_ACTIVE_ALPHA: Float = 0.96f

    /**
     * 判定当前是否允许触发 `ProcessCameraProvider.getInstance(context)` 静默预热：
     * - 必须同时满足：已获相机权限、App 处于前台；
     * - `COLD` 状态立即放行；
     * - `WARMING` / `READY` 状态幂等短路返回 `false`；
     * - `FAILED_BACKOFF` 状态需满足经过时长 `>= backoffMs`，并防御系统时钟回拨与越界溢出。
     */
    fun shouldTriggerPrewarm(
        state: CameraWarmupState,
        hasCameraPermission: Boolean,
        isAppForeground: Boolean,
        nowMs: Long,
        backoffMs: Long = DEFAULT_PREWARM_BACKOFF_MS,
    ): Boolean {
        if (!hasCameraPermission || !isAppForeground) return false
        return when (state.phase) {
            CameraWarmupPhase.COLD -> true
            CameraWarmupPhase.WARMING,
            CameraWarmupPhase.READY,
            -> false
            CameraWarmupPhase.FAILED_BACKOFF -> {
                val safeBackoffMs = backoffMs.coerceAtLeast(0L)
                if (state.lastAttemptMs <= 0L) return true
                if (nowMs < state.lastAttemptMs) return false
                val elapsedMs = nowMs - state.lastAttemptMs
                elapsedMs >= safeBackoffMs
            }
        }
    }

    /**
     * 迁移至预热进行中状态。
     */
    fun markWarming(
        state: CameraWarmupState,
        hasCameraPermission: Boolean,
        nowMs: Long,
    ): CameraWarmupState = state.copy(
        phase = CameraWarmupPhase.WARMING,
        lastAttemptMs = nowMs.coerceAtLeast(0L),
        hasCameraPermission = hasCameraPermission,
    )

    /**
     * 迁移至预热就绪状态。
     */
    fun markReady(
        state: CameraWarmupState,
        hasCameraPermission: Boolean,
        nowMs: Long,
    ): CameraWarmupState = state.copy(
        phase = CameraWarmupPhase.READY,
        lastAttemptMs = nowMs.coerceAtLeast(0L),
        failureCount = 0,
        hasCameraPermission = hasCameraPermission,
    )

    /**
     * 迁移至预热失败退避状态，安全递增失败计数。
     */
    fun markFailed(
        state: CameraWarmupState,
        hasCameraPermission: Boolean,
        nowMs: Long,
    ): CameraWarmupState = state.copy(
        phase = CameraWarmupPhase.FAILED_BACKOFF,
        lastAttemptMs = nowMs.coerceAtLeast(0L),
        failureCount = (state.failureCount.coerceAtLeast(0) + 1).coerceAtMost(Int.MAX_VALUE - 1),
        hasCameraPermission = hasCameraPermission,
    )

    /**
     * 预热协程被结构化取消时安全回退，避免状态永久卡死在 `WARMING`。
     */
    fun recoverFromCancellation(
        state: CameraWarmupState,
        hasCameraPermission: Boolean,
    ): CameraWarmupState = if (state.phase == CameraWarmupPhase.WARMING) {
        state.copy(
            phase = CameraWarmupPhase.COLD,
            hasCameraPermission = hasCameraPermission,
        )
    } else {
        state.copy(hasCameraPermission = hasCameraPermission)
    }

    /**
     * 判定首页顶部下拉手势进度是否达到提前唤醒相机 Provider 的意图阈值：
     * - 防御 `NaN` / 无穷大 / 负值与非正进度；
     * - 默认进度达到 `0.08f`（8%）即刻预触发，将冷启动耗时隐藏在镜头展开动效之前。
     */
    fun shouldTriggerGestureIntentPrewarm(
        pullDownProgress: Float,
        threshold: Float = DEFAULT_GESTURE_PREWARM_THRESHOLD,
    ): Boolean {
        if (!pullDownProgress.isFinite() || !threshold.isFinite()) return false
        if (pullDownProgress <= 0f) return false
        val safeThreshold = threshold.coerceIn(0.01f, 1f)
        return pullDownProgress >= safeThreshold
    }

    /**
     * 创建一次新的切镜/重建光学帘交接状态。
     */
    fun beginHandoff(
        targetLensId: String,
        nowMs: Long,
        minCurtainMs: Long = DEFAULT_MIN_CURTAIN_MS,
        maxCurtainTimeoutMs: Long = DEFAULT_MAX_CURTAIN_TIMEOUT_MS,
    ): LensSwitchHandoffState {
        val safeMin = minCurtainMs.coerceAtLeast(0L)
        val safeMax = maxCurtainTimeoutMs.coerceAtLeast(safeMin)
        return LensSwitchHandoffState(
            phase = LensSwitchHandoffPhase.SWITCHING_CURTAIN,
            targetLensId = targetLensId,
            startedAtMs = nowMs.coerceAtLeast(1L),
            minCurtainMs = safeMin,
            maxCurtainTimeoutMs = safeMax,
        )
    }

    /**
     * 判定当前切镜光学快门帘是否应立即释放揭幕：
     * - 非 `SWITCHING_CURTAIN` 阶段直接返回 `true`；
     * - 非法起始时间（`<= 0L`）立即兜底返回 `true`，杜绝永久黑屏；
     * - 达到 `maxCurtainTimeoutMs`（默认 1.4s）兜底超时，无论是否收到 `STREAMING` 均立即释放；
     * - 收到 `isStreamStreaming == true` 且满足 `minCurtainMs`（默认 110ms）最小稳定窗时立即释放；
     * - 时钟回拨（`nowMs < startedAtMs`）时安全钳位经过时长为 `0L`，绝不溢出或误判。
     */
    fun shouldReleaseHandoffCurtain(
        state: LensSwitchHandoffState,
        isStreamStreaming: Boolean,
        nowMs: Long,
    ): Boolean {
        if (state.phase != LensSwitchHandoffPhase.SWITCHING_CURTAIN) return true
        if (state.startedAtMs <= 0L) return true
        val safeMinMs = state.minCurtainMs.coerceAtLeast(0L)
        val safeMaxMs = state.maxCurtainTimeoutMs.coerceAtLeast(safeMinMs)
        val elapsedMs = if (nowMs < state.startedAtMs) 0L else (nowMs - state.startedAtMs)
        if (elapsedMs >= safeMaxMs) return true
        return isStreamStreaming && elapsedMs >= safeMinMs
    }

    /**
     * 计算当前时刻 `#010102` 光学快门帘的目标不透明度（供物理阻尼 `Animatable` 驱动，严格钳位至 `[0f, 1f]`）：
     * - `LIVE` / `FIRST_FRAME_LOCKED`：返回 `0f`；
     * - `SWITCHING_CURTAIN`：未超时且时间戳有效时保持温和深黑遮幕（`HANDOFF_CURTAIN_ACTIVE_ALPHA`），
     *   达到 `maxCurtainTimeoutMs` 兜底超时或非法时间戳时立即归零 `0f`，彻底杜绝永久黑屏。
     */
    fun computeHandoffCurtainAlpha(
        state: LensSwitchHandoffState,
        nowMs: Long,
    ): Float {
        if (state.phase != LensSwitchHandoffPhase.SWITCHING_CURTAIN) return 0f
        if (state.startedAtMs <= 0L) return 0f
        val safeMinMs = state.minCurtainMs.coerceAtLeast(0L)
        val safeMaxMs = state.maxCurtainTimeoutMs.coerceAtLeast(safeMinMs)
        val elapsedMs = if (nowMs < state.startedAtMs) 0L else (nowMs - state.startedAtMs)
        if (elapsedMs >= safeMaxMs) return 0f
        return HANDOFF_CURTAIN_ACTIVE_ALPHA.coerceIn(0f, 1f)
    }

    /**
     * 推进交接状态至首帧锁定（准备平滑揭幕）。
     */
    fun markFirstFrameLocked(state: LensSwitchHandoffState): LensSwitchHandoffState =
        state.copy(phase = LensSwitchHandoffPhase.FIRST_FRAME_LOCKED)

    /**
     * 揭幕完成后复位至正常实时取景态。
     */
    fun settleToLive(state: LensSwitchHandoffState = LensSwitchHandoffState()): LensSwitchHandoffState =
        state.copy(phase = LensSwitchHandoffPhase.LIVE, startedAtMs = 0L)

    /**
     * 判定形态切换时是否允许拉起 `#010102` 光学快门黑帘：
     * - 当从 `PICO_PORTABLE ↔ PRO_FULLSCREEN` 切换形态、或共享 `PreviewView` 已绑定且处于 `STREAMING` 实时流态时，
     *   严格返回 `false`，绝不触发任何黑屏遮罩或重绑闪烁；
     * - 仅在冷启动从关闭态进入相机且尚未收到首帧 `STREAMING` 时允许使用光学快门帘。
     */
    fun shouldTriggerModeSwitchHandoffCurtain(
        isSwitchingBetweenPicoAndPro: Boolean,
        isPreviewStreaming: Boolean,
        isSharedSurfaceBound: Boolean,
        hasCameraPermission: Boolean,
    ): Boolean {
        if (!hasCameraPermission) return false
        if (isSwitchingBetweenPicoAndPro) return false
        if (isPreviewStreaming || isSharedSurfaceBound) return false
        return true
    }

    /**
     * 判定取景器容器当前是否允许挂载 `OpticalLensTransitionShader` 离屏 `RenderEffect`：
     * - 在 `Pico ↔ Pro` 活流形态变形期（相机已展开 `picoOpenProgress >= 0.92f` 且 `proExpandProgress > 0.001f`），
     *   严格返回 `false`，确保仅平滑动画化取景框几何尺寸、圆角与位置，彻底杜绝 Android `TextureView`/`PreviewView`
     *   因离屏 `RenderEffect` 挂载/卸载或八角光圈遮罩引起的黑闪/白闪。
     */
    fun shouldApplyMorphOpticalRenderEffect(
        picoOpenProgress: Float,
        proExpandProgress: Float,
    ): Boolean {
        val openP = if (picoOpenProgress.isFinite()) picoOpenProgress.coerceIn(0f, 1f) else 0f
        val morphP = if (proExpandProgress.isFinite()) proExpandProgress.coerceIn(0f, 1f) else 0f
        if (openP >= 0.92f && morphP > 0.001f) return false
        return openP > 0.002f && openP < 0.92f && morphP <= 0.002f
    }
}
